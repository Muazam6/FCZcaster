package com.fczcaster.core.audio.buffer

/**
 * Frame-aligned PCM FIFO between ONE producer thread (mic / Agora / ExoPlayer tap) and the
 * mixer thread.
 *
 * Changes vs. the original:
 *  - Copies in at most two System.arraycopy chunks instead of a per-sample `%` loop, so the
 *    monitor is held for microseconds (no priority inversion against the AUDIO-priority mixer).
 *  - [readPaced] adds drift control. Producer clocks (AudioRecord, AudioTrack, Agora) never run
 *    at exactly the mixer clock. The old [read] zero-filled underruns mid-stream (crackle)
 *    and let overruns grow latency up to the full capacity (4 s mic / 10 s music) before
 *    dropping a large block. Now:
 *      * underrun   -> play what is left with a short fade-out, then re-prime (silence) until
 *                      [targetSamples] is buffered again, so there are no repeated zero-gap clicks.
 *      * slow drift -> above [highWaterSamples], drop ONE frame per read (~0.1% speed-up, inaudible)
 *                      until back near the target. Latency stays bounded at the target.
 *      * runaway    -> above 90% of capacity, trim straight to target (rare; e.g. after a GC storm).
 *
 * Overflow on write still keeps the newest audio (drops oldest), matching live-audio expectations.
 */
class PcmRingBuffer(capacitySamples: Int, private val channelCount: Int = 1) {
    private val capacity: Int = (capacitySamples - capacitySamples % channelCount.coerceAtLeast(1))
        .coerceAtLeast(channelCount.coerceAtLeast(1))
    private val buffer = ShortArray(capacity)
    private val lock = Any()

    private var writeIndex = 0
    private var readIndex = 0
    private var available = 0
    private var primed = false

    @Volatile var overrunSamples: Long = 0L
        private set
    @Volatile var underrunCount: Long = 0L
        private set
    @Volatile var driftCorrections: Long = 0L
        private set

    fun availableSamples(): Int = synchronized(lock) { available }

    fun capacitySamples(): Int = capacity

    fun write(samples: ShortArray, offset: Int, length: Int) {
        if (length <= 0) return
        synchronized(lock) {
            var srcOffset = offset
            var toWrite = length
            if (toWrite > capacity) {
                // Only the newest `capacity` samples can survive.
                val skip = toWrite - capacity
                srcOffset += skip
                toWrite = capacity
                overrunSamples += skip
            }
            val free = capacity - available
            if (toWrite > free) {
                val drop = minOf(alignUp(toWrite - free), available)
                readIndex = (readIndex + drop) % capacity
                available -= drop
                overrunSamples += drop
            }
            val first = minOf(toWrite, capacity - writeIndex)
            System.arraycopy(samples, srcOffset, buffer, writeIndex, first)
            val second = toWrite - first
            if (second > 0) System.arraycopy(samples, srcOffset + first, buffer, 0, second)
            writeIndex = (writeIndex + toWrite) % capacity
            available += toWrite
        }
    }

    /** Plain FIFO read; zero-fills any shortfall. Kept for callers that want the old behaviour. */
    fun read(destination: ShortArray, length: Int): Int = synchronized(lock) {
        val toRead = minOf(length, available)
        copyOut(destination, 0, toRead)
        if (toRead < length) destination.fill(0, toRead, length)
        toRead
    }

    /**
     * Drift-controlled read for the realtime mixer. Always fills exactly [length] samples
     * (audio or silence). Returns the number of real (non-silence) samples delivered.
     */
    fun readPaced(
        destination: ShortArray,
        length: Int,
        targetSamples: Int,
        highWaterSamples: Int
    ): Int = synchronized(lock) {
        val target = alignUp(targetSamples.coerceIn(length, capacity / 2))
        val highWater = alignUp(highWaterSamples.coerceIn(target + channelCount, capacity))

        if (!primed) {
            if (available >= target) {
                primed = true
            } else {
                destination.fill(0, 0, length)
                return 0
            }
        }

        if (available > capacity * 9 / 10) {
            val drop = alignUp(available - target)
            skip(drop)
            driftCorrections++
        } else if (available > highWater) {
            skip(channelCount) // one frame
            driftCorrections++
        }

        // Slow producer: below the low-water mark, consume one frame LESS and repeat the last
        // frame (~0.1% slow-down, inaudible). This is the mirror of the high-water skip and keeps
        // a slow clock from draining the buffer into an audible re-prime gap.
        val lowWater = length + (target - length) / 2
        if (available in length until lowWater && length > channelCount) {
            val n = length - channelCount
            copyOut(destination, 0, n)
            System.arraycopy(destination, n - channelCount, destination, n, channelCount)
            driftCorrections++
            return length
        }

        if (available >= length) {
            copyOut(destination, 0, length)
            return length
        }

        // Underrun: play the tail with a short fade so the gap does not click, then re-prime.
        val tail = alignDown(available)
        copyOut(destination, 0, tail)
        fadeOutTail(destination, tail)
        destination.fill(0, tail, length)
        primed = false
        underrunCount++
        tail
    }

    fun clear() {
        synchronized(lock) {
            writeIndex = 0
            readIndex = 0
            available = 0
            primed = false
        }
    }

    private fun copyOut(destination: ShortArray, destOffset: Int, count: Int) {
        if (count <= 0) return
        val first = minOf(count, capacity - readIndex)
        System.arraycopy(buffer, readIndex, destination, destOffset, first)
        val second = count - first
        if (second > 0) System.arraycopy(buffer, 0, destination, destOffset + first, second)
        readIndex = (readIndex + count) % capacity
        available -= count
    }

    private fun skip(count: Int) {
        val n = minOf(count, available)
        readIndex = (readIndex + n) % capacity
        available -= n
    }

    private fun fadeOutTail(destination: ShortArray, length: Int) {
        val ch = channelCount.coerceAtLeast(1)
        val frames = length / ch
        val fadeFrames = minOf(frames, FADE_FRAMES)
        if (fadeFrames <= 0) return
        val start = frames - fadeFrames
        for (f in 0 until fadeFrames) {
            val g = 1f - (f + 1).toFloat() / fadeFrames
            val base = (start + f) * ch
            for (c in 0 until ch) {
                destination[base + c] = (destination[base + c] * g).toInt().toShort()
            }
        }
    }

    private fun alignUp(samples: Int): Int {
        val ch = channelCount.coerceAtLeast(1)
        val rem = samples % ch
        return if (rem == 0) samples else samples + (ch - rem)
    }

    private fun alignDown(samples: Int): Int = samples - samples % channelCount.coerceAtLeast(1)

    companion object {
        /** ~1.5 ms at 44.1 kHz: enough to kill the click, short enough to be inaudible. */
        private const val FADE_FRAMES = 64
    }
}
