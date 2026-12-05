package com.fczcaster.core.audio.dsp

import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Stereo-linked look-ahead peak limiter for the master bus. Allocation-free after construction.
 *
 * Replaces AudioMath.softLimit(), which was a static per-sample waveshaper, not a limiter:
 *   softLimit(x) = 0.95 + e/(1+4e)  (e = |x| - 0.95)
 * It tends to 1.20 as e grows, so any input over about 1.15 still went through the hard clip
 * at the Short conversion. Every sample over 0.95 was bent instantly, which adds odd-harmonic
 * distortion to loud music and voice instead of just turning the level down.
 *
 * This limiter:
 *  - looks [lookaheadMs] ahead (sliding-window max, O(1) amortised per frame) so gain reduction
 *    is already in place when the peak arrives, and peaks never reach the clipper
 *  - attack completes within the look-ahead (5 time constants, <1% residual); release is
 *    program-friendly ([releaseMs]); both channels share one gain so the stereo image holds
 *  - [ceilingDb] defaults to -1 dBFS, which leaves headroom for MP3/AAC decoder
 *    inter-sample overs on listeners' devices
 *  - a final safety clamp catches the sub-1% attack residual, counted in [safetyClampCount]
 *
 * Latency: lookahead (2 ms default). Works on normalized float interleaved audio (-1..1).
 */
class BroadcastLimiter(
    sampleRate: Int,
    private val channelCount: Int,
    ceilingDb: Float = -1f,
    lookaheadMs: Float = 2f,
    releaseMs: Float = 120f
) {
    private val ceiling: Float = 10f.pow(ceilingDb / 20f)
    private val lookahead: Int = max(1, (sampleRate * lookaheadMs / 1000f).toInt())

    // Delay line holding `lookahead` frames.
    private val delay = FloatArray(lookahead * channelCount)
    private var delayPos = 0

    // Monotonic deque for sliding-window max over the last (lookahead + 1) frame peaks.
    private val windowLen = lookahead + 1
    private val dqCap = windowLen + 1
    private val dqTime = LongArray(dqCap)
    private val dqVal = FloatArray(dqCap)
    private var dqHead = 0
    private var dqSize = 0
    private var frameClock = 0L

    private val attackCoef = exp(-5.0 / lookahead).toFloat()
    private val releaseCoef = exp(-1.0 / (sampleRate * releaseMs / 1000f)).toFloat()
    private var envelope = 1f

    /** Lowest gain applied during the last [process] call (1.0 = no limiting). */
    var blockMinGain: Float = 1f
        private set
    var safetyClampCount: Long = 0L
        private set

    val latencyFrames: Int get() = lookahead

    val gainReductionDb: Float
        get() = if (blockMinGain >= 0.9999f) 0f else -20f * log10(blockMinGain.coerceAtLeast(1e-6f))

    fun reset() {
        delay.fill(0f)
        delayPos = 0
        dqHead = 0
        dqSize = 0
        frameClock = 0L
        envelope = 1f
        blockMinGain = 1f
    }

    /** In-place. [buffer] is interleaved, [frames] frames long. */
    fun process(buffer: FloatArray, frames: Int) {
        val ch = channelCount
        var minGain = 1f
        var i = 0
        for (f in 0 until frames) {
            // 1. Peak of the incoming frame (linked across channels).
            var peak = 0f
            for (c in 0 until ch) {
                val a = kotlin.math.abs(buffer[i + c])
                if (a > peak) peak = a
            }
            pushPeak(peak)
            val windowMax = dqVal[dqHead]

            // 2. Required gain and envelope.
            val required = if (windowMax > ceiling) ceiling / windowMax else 1f
            envelope = if (required < envelope) {
                required + (envelope - required) * attackCoef
            } else {
                required + (envelope - required) * releaseCoef
            }
            if (envelope < minGain) minGain = envelope

            // 3. Swap the incoming frame with the delayed one, apply gain to the delayed frame.
            val d = delayPos * ch
            for (c in 0 until ch) {
                val incoming = buffer[i + c]
                var out = delay[d + c] * envelope
                if (out > ceiling) {
                    out = ceiling; safetyClampCount++
                } else if (out < -ceiling) {
                    out = -ceiling; safetyClampCount++
                }
                buffer[i + c] = out
                delay[d + c] = incoming
            }
            delayPos++
            if (delayPos == lookahead) delayPos = 0
            i += ch
        }
        blockMinGain = minGain
    }

    private fun pushPeak(value: Float) {
        val t = frameClock++
        // Drop smaller-or-equal values from the tail.
        while (dqSize > 0) {
            val tail = (dqHead + dqSize - 1) % dqCap
            if (dqVal[tail] <= value) dqSize-- else break
        }
        val slot = (dqHead + dqSize) % dqCap
        dqTime[slot] = t
        dqVal[slot] = value
        dqSize++
        // Expire values older than the window.
        val oldest = t - windowLen + 1
        while (dqSize > 0 && dqTime[dqHead] < oldest) {
            dqHead = (dqHead + 1) % dqCap
            dqSize--
        }
    }
}
