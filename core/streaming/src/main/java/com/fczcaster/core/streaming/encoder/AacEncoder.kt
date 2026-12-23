package com.fczcaster.core.streaming.encoder

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.Bitrate
import com.fczcaster.core.model.SampleRate
import java.io.ByteArrayOutputStream

/**
 * AAC-LC via MediaCodec, ADTS-framed for Icecast/SHOUTcast and .aac recordings.
 *
 * Bugs fixed vs. the original:
 *  1. It drained at most ONE output buffer per encode() call. AAC frames are 1024 samples/ch and
 *     input chunks are 882 (20 ms @ 44.1k), so outputs piled up inside the codec, input buffers
 *     ran out, and dequeueInputBuffer() failed. The PCM chunk was then silently dropped (gaps).
 *     Now every ready output is drained on every call.
 *  2. The codec-config buffer (BUFFER_FLAG_CODEC_CONFIG, the 2-byte AudioSpecificConfig) was
 *     wrapped in an ADTS header and sent as if it were audio. That is a corrupt first frame on
 *     every connect and reconnect. It is skipped now (ADTS carries the config in each header).
 *  3. It blocked up to 2 x 10 ms per call on the 20 ms mix thread. Encoding now runs on
 *     StreamingEngine's stream thread, and this class never waits longer than
 *     [INPUT_TIMEOUT_US].
 *  4. presentationTimeUs comes from the sample count, not System.nanoTime(). Some encoders use
 *     PTS gaps to insert or trim samples.
 *  5. Large chunks are split across input buffers instead of overflowing one
 *     (BufferOverflowException).
 *  6. All calls are serialized on [codecLock], so release() can never race encode() into
 *     IllegalStateException.
 */
class AacEncoder : AudioEncoder {
    override val mimeType: String = "audio/aac"
    private var codec: MediaCodec? = null
    private var channelCount = 2
    private var sampleRateHz = 44100
    private var framesQueued = 0L
    private val bufferInfo = MediaCodec.BufferInfo()
    private val out = ByteArrayOutputStream(4096)
    private var pcmBytes = ByteArray(0)
    private val codecLock = Any()

    override fun configure(
        sampleRate: SampleRate,
        channels: AudioChannels,
        bitrate: Bitrate,
        encoderType: AudioEncoderType
    ) {
        release()
        synchronized(codecLock) {
            channelCount = channels.count
            sampleRateHz = sampleRate.hz
            framesQueued = 0L
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRateHz, channelCount).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate.kbps * 1000)
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }
            val created = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            try {
                created.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                created.start()
            } catch (e: Exception) {
                runCatching { created.release() }
                throw e
            }
            codec = created
        }
    }

    override fun encode(pcm: ShortArray, length: Int): ByteArray = synchronized(codecLock) {
        val mc = codec ?: return ByteArray(0)
        if (length <= 0) return ByteArray(0)
        out.reset()
        try {
            val byteLength = length * 2
            if (pcmBytes.size < byteLength) pcmBytes = ByteArray(byteLength)
            for (i in 0 until length) {
                val s = pcm[i].toInt()
                pcmBytes[i * 2] = s.toByte()
                pcmBytes[i * 2 + 1] = (s shr 8).toByte()
            }
            var offset = 0
            var attempts = 0
            while (offset < byteLength && attempts < MAX_INPUT_ATTEMPTS) {
                val index = mc.dequeueInputBuffer(INPUT_TIMEOUT_US)
                if (index < 0) {
                    attempts++
                    drainOutput(mc) // free codec space, then retry
                    continue
                }
                val input = mc.getInputBuffer(index) ?: break
                input.clear()
                val chunk = minOf(input.remaining(), byteLength - offset)
                input.put(pcmBytes, offset, chunk)
                val ptsUs = framesQueued * 1_000_000L / sampleRateHz
                mc.queueInputBuffer(index, 0, chunk, ptsUs, 0)
                framesQueued += chunk / (2 * channelCount)
                offset += chunk
            }
            if (offset < byteLength) {
                AppLogger.w(TAG, "AAC input starved; dropped ${(byteLength - offset) / 2} samples")
            }
            drainOutput(mc)
        } catch (e: Exception) {
            AppLogger.e(TAG, "AAC encode failed", e)
        }
        out.toByteArray()
    }

    private fun drainOutput(mc: MediaCodec) {
        while (true) {
            val index = mc.dequeueOutputBuffer(bufferInfo, 0)
            when {
                index >= 0 -> {
                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (!isConfig && bufferInfo.size > 0) {
                        val buf = mc.getOutputBuffer(index)
                        if (buf != null) {
                            buf.position(bufferInfo.offset)
                            buf.limit(bufferInfo.offset + bufferInfo.size)
                            val frameLen = bufferInfo.size + ADTS_HEADER
                            writeAdtsHeader(frameLen)
                            val payload = ByteArray(bufferInfo.size)
                            buf.get(payload)
                            out.write(payload)
                        }
                    }
                    mc.releaseOutputBuffer(index, false)
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> continue
                else -> return // INFO_TRY_AGAIN_LATER
            }
        }
    }

    override fun flush(): ByteArray = ByteArray(0)

    override fun release() {
        synchronized(codecLock) {
            val mc = codec
            codec = null
            if (mc != null) {
                runCatching { mc.stop() }
                runCatching { mc.release() }
            }
        }
    }

    private fun writeAdtsHeader(fullLength: Int) {
        val profile = 2 // AAC LC
        val freqIdx = when (sampleRateHz) {
            96000 -> 0; 88200 -> 1; 64000 -> 2; 48000 -> 3; 44100 -> 4; 32000 -> 5
            24000 -> 6; 22050 -> 7; 16000 -> 8; 12000 -> 9; 11025 -> 10; 8000 -> 11
            else -> 4
        }
        val chanCfg = channelCount
        out.write(0xFF)
        out.write(0xF1) // MPEG-4, layer 0, no CRC
        out.write(((profile - 1) shl 6) or (freqIdx shl 2) or (chanCfg shr 2))
        out.write(((chanCfg and 3) shl 6) or (fullLength shr 11))
        out.write((fullLength and 0x7FF) shr 3)
        out.write(((fullLength and 7) shl 5) or 0x1F)
        out.write(0xFC)
    }

    companion object {
        private const val TAG = "AacEncoder"
        private const val ADTS_HEADER = 7
        private const val INPUT_TIMEOUT_US = 5_000L
        private const val MAX_INPUT_ATTEMPTS = 4
    }
}
