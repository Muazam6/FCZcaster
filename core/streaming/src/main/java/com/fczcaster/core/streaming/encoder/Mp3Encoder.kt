package com.fczcaster.core.streaming.encoder

import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.Bitrate
import com.fczcaster.core.model.SampleRate
import com.naman14.androidlame.AndroidLame
import com.naman14.androidlame.LameBuilder

/**
 * MP3 via LAME (androidlame).
 *
 * Crash fix (Play Console: SIGSEGV in libandroidlame.so `encode`): the androidlame JNI layer keeps
 * ONE static native encoder state for the whole process, not one per AndroidLame object. A
 * per-instance lock therefore did not protect it: closing one encoder (e.g. on reconnect /
 * disconnect) could free the shared state while another instance was still encoding into it.
 *
 * Now every native call goes through one process-wide [NATIVE_LOCK], and only the instance that
 * currently OWNS the native state ([owner]) may encode, flush or close it. A stale instance is a
 * safe no-op instead of touching freed memory.
 */
class Mp3Encoder : AudioEncoder {
    override val mimeType: String = "audio/mpeg"
    private var androidLame: AndroidLame? = null
    private var channelCount = 2

    // Pre-allocated buffers — reused every encode() call to avoid ~50 Hz GC pressure.
    private var mp3Buffer = ByteArray(0)
    private var leftBuf = ShortArray(0)
    private var rightBuf = ShortArray(0)

    override fun configure(
        sampleRate: SampleRate,
        channels: AudioChannels,
        bitrate: Bitrate,
        encoderType: AudioEncoderType
    ) {
        synchronized(NATIVE_LOCK) {
            // Tear down whoever holds the shared native state first (this or a previous encoder).
            owner?.closeNativeLocked()
            closeNativeLocked()

            channelCount = channels.count
            val builder = LameBuilder()
                .setInSampleRate(sampleRate.hz)
                .setOutChannels(channelCount)
                .setOutBitrate(bitrate.kbps)
                .setOutSampleRate(sampleRate.hz)
                // JSTEREO: same bitrate, better quality than plain STEREO for typical program material.
                .setMode(if (channelCount == 1) LameBuilder.Mode.MONO else LameBuilder.Mode.JSTEREO)
                .setQuality(2)
            androidLame = try {
                AndroidLame(builder)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "LAME init failed", t)
                null
            }
            owner = if (androidLame != null) this else null
            // Fail loudly: without this the app showed LIVE while sending nothing.
            if (androidLame == null) {
                throw IllegalStateException("MP3 encoder could not start — try AAC in Stream quality")
            }

            // frame = sampleRate/50 Hz * channels; allow up to 2x for safety
            val maxFrame = sampleRate.hz / 50 * channels.count * 2
            val maxSamplesPerCh = maxFrame / channels.count
            mp3Buffer = ByteArray((7200 + maxFrame * 1.25).toInt())
            if (channels.count > 1) {
                leftBuf = ShortArray(maxSamplesPerCh)
                rightBuf = ShortArray(maxSamplesPerCh)
            }
        }
    }

    override fun encode(pcm: ShortArray, length: Int): ByteArray = synchronized(NATIVE_LOCK) {
        val lame = androidLame ?: return ByteArray(0)
        if (owner !== this) return ByteArray(0) // native state belongs to another encoder now
        if (length <= 0 || channelCount <= 0 || length > pcm.size) return ByteArray(0)
        val samplesPerChannel = length / channelCount
        if (samplesPerChannel <= 0) return ByteArray(0)
        return try {
            // LAME worst case: 1.25 * samples + 7200 bytes.
            val needed = (7200 + samplesPerChannel * channelCount * 1.25).toInt()
            if (mp3Buffer.size < needed) mp3Buffer = ByteArray(needed)
            val encoded = if (channelCount == 1) {
                lame.encode(pcm, pcm, samplesPerChannel, mp3Buffer)
            } else {
                if (leftBuf.size < samplesPerChannel) {
                    leftBuf = ShortArray(samplesPerChannel)
                    rightBuf = ShortArray(samplesPerChannel)
                }
                for (i in 0 until samplesPerChannel) {
                    leftBuf[i] = pcm[i * 2]
                    rightBuf[i] = pcm[i * 2 + 1]
                }
                lame.encode(leftBuf, rightBuf, samplesPerChannel, mp3Buffer)
            }
            if (encoded <= 0) ByteArray(0) else mp3Buffer.copyOf(minOf(encoded, mp3Buffer.size))
        } catch (t: Throwable) {
            AppLogger.e(TAG, "LAME encode failed", t)
            ByteArray(0)
        }
    }

    override fun flush(): ByteArray = synchronized(NATIVE_LOCK) {
        val lame = androidLame ?: return ByteArray(0)
        if (owner !== this) return ByteArray(0)
        return try {
            val buffer = ByteArray(7200)
            val flushed = lame.flush(buffer)
            if (flushed <= 0) ByteArray(0) else buffer.copyOf(minOf(flushed, buffer.size))
        } catch (t: Throwable) {
            AppLogger.e(TAG, "LAME flush failed", t)
            ByteArray(0)
        }
    }

    override fun release() {
        synchronized(NATIVE_LOCK) { closeNativeLocked() }
    }

    /** Caller holds [NATIVE_LOCK]. Closes the native state only if this instance owns it. */
    private fun closeNativeLocked() {
        val lame = androidLame
        androidLame = null
        if (lame == null) return
        if (owner === this) {
            try {
                lame.close() // frees the shared native lame_global_flags
            } catch (_: Throwable) {
            }
            owner = null
        }
        // Not the owner: the native state was already replaced by a newer encoder — never close it.
    }

    companion object {
        private const val TAG = "Mp3Encoder"

        /** One lock for every native LAME call in the process (the JNI state is shared). */
        private val NATIVE_LOCK = Any()

        /** The encoder instance whose configure() created the current native state. */
        private var owner: Mp3Encoder? = null
    }
}
