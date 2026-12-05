package com.fczcaster.core.audio.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Copies PCM for the broadcast mixer while passing audio through to the device speaker.
 *
 * Important: this runs on ExoPlayer's audio thread. Allocating a new DirectByteBuffer /
 * ShortArray on every [queueInput] caused GC pauses → AudioTrack underruns that DJs heard
 * as glitches/"shor" in tracks (especially with Mic Off, when the only audio path is ExoPlayer).
 * Buffers are now reused / double-buffered per Media3's getOutput lifetime rules.
 */
@UnstableApi
class PcmTapAudioProcessor : AudioProcessor {
    private var inputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var outputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var buffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false
    var onPcmTap: ((ShortArray, Int) -> Unit)? = null

    // Double-buffer so ExoPlayer can still be reading the previous getOutput() while we fill the next.
    private var outputA: ByteBuffer = EMPTY_DIRECT
    private var outputB: ByteBuffer = EMPTY_DIRECT
    private var useOutputA = true
    private var tapShorts = ShortArray(0)

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        this.inputAudioFormat = inputAudioFormat
        outputAudioFormat = inputAudioFormat
        return outputAudioFormat
    }

    override fun isActive(): Boolean = inputAudioFormat != AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        inputEnded = false
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) {
            buffer = AudioProcessor.EMPTY_BUFFER
            return
        }

        tapPcm(inputBuffer.asReadOnlyBuffer(), remaining)

        val out = nextOutputBuffer(remaining, inputBuffer.order())
        out.clear()
        out.limit(out.capacity())
        out.put(inputBuffer)
        out.flip()
        buffer = out
    }

    private fun nextOutputBuffer(minCapacity: Int, order: ByteOrder): ByteBuffer {
        val current = if (useOutputA) outputA else outputB
        val ready = if (current.capacity() >= minCapacity) {
            current.order(order)
            current
        } else {
            ByteBuffer.allocateDirect(minCapacity).order(order).also {
                if (useOutputA) outputA = it else outputB = it
            }
        }
        useOutputA = !useOutputA
        return ready
    }

    private fun tapPcm(inputBuffer: ByteBuffer, remaining: Int) {
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                val shortCount = remaining / 2
                if (tapShorts.size < shortCount) {
                    tapShorts = ShortArray(shortCount)
                }
                val duplicate = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                duplicate.asShortBuffer().get(tapShorts, 0, shortCount)
                onPcmTap?.invoke(tapShorts, shortCount)
            }
            C.ENCODING_PCM_FLOAT -> {
                val floatCount = remaining / 4
                if (tapShorts.size < floatCount) {
                    tapShorts = ShortArray(floatCount)
                }
                val duplicate = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                val floatBuffer = duplicate.asFloatBuffer()
                for (i in 0 until floatCount) {
                    val sample = floatBuffer.get()
                    tapShorts[i] = (sample.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                }
                onPcmTap?.invoke(tapShorts, floatCount)
            }
        }
    }

    override fun queueEndOfStream() {
        inputEnded = true
        buffer = AudioProcessor.EMPTY_BUFFER
    }

    override fun getOutput(): ByteBuffer {
        val output = buffer
        buffer = AudioProcessor.EMPTY_BUFFER
        return output
    }

    override fun isEnded(): Boolean = inputEnded && buffer === AudioProcessor.EMPTY_BUFFER

    override fun flush() {
        buffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
    }

    override fun reset() {
        inputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
        outputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
        buffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        outputA = EMPTY_DIRECT
        outputB = EMPTY_DIRECT
        useOutputA = true
        tapShorts = ShortArray(0)
    }

    companion object {
        private val EMPTY_DIRECT: ByteBuffer =
            ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }
}
