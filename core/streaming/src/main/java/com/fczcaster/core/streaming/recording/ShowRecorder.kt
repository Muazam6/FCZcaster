package com.fczcaster.core.streaming.recording

import android.os.Process
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.Bitrate
import com.fczcaster.core.model.RecordingFormat
import com.fczcaster.core.model.SampleRate
import com.fczcaster.core.streaming.encoder.AacEncoder
import com.fczcaster.core.streaming.encoder.RecordingMp3Encoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Local show recorder fed from the MIXER (PCM), not from the stream encoder.
 *
 * Why (bug in the original): it recorded the encoded stream bytes, and StreamingEngine only
 * encodes while the status is LIVE. So the backup recording stopped exactly when the network
 * dropped, which is the one moment a backup exists for. It also used trySend into a
 * 32-slot channel, so a slow SD card silently dropped chunks. And with AAC selected it
 * wrote ADTS AAC into a file named ".mp3".
 *
 * Now:
 *  - it keeps recording through network drops (needs AudioMixerEngine.setRecordingLive(true))
 *  - MP3 (default) uses [RecordingMp3Encoder], which shares nothing with the live stream. Never
 *    use LAME here: it has one encoder per process, so the recording would silence the stream
 *  - AAC_ADTS uses its own MediaCodec instance. ADTS is self-framing, so a recording
 *    cut short by a crash or battery death still plays to the last second (no header to fix).
 *  - WAV writes a streaming header and patches the sizes every 10 s and on stop when the output
 *    is seekable (FileOutputStream / "rw" ParcelFileDescriptor)
 *  - the recorder has its own thread and a fixed frame pool; disk stalls drop the oldest frames,
 *    and the count is exposed in [droppedFrames]
 */
class ShowRecorder {
    private class PcmFrame(var data: ShortArray = ShortArray(0), var length: Int = 0)

    private val freeFrames = ArrayBlockingQueue<PcmFrame>(POOL_FRAMES)
    private val readyFrames = ArrayBlockingQueue<PcmFrame>(POOL_FRAMES)
    private val active = AtomicBoolean(false)
    private val dropped = AtomicLong(0)

    @Volatile private var thread: Thread? = null
    private var sink: OutputStream? = null
    private var rawOutput: OutputStream? = null
    private var outputPath: String? = null
    private var format = RecordingFormat.MP3
    private var sampleRateHz = 44100
    private var channelCount = 2
    private var bitrate = Bitrate.KBPS_128
    @Volatile private var pcmBytesWritten = 0L

    val isRecording: Boolean get() = active.get()
    val droppedFrames: Long get() = dropped.get()

    init {
        repeat(POOL_FRAMES) { freeFrames.offer(PcmFrame()) }
    }

    /** File extension and MIME type the caller should use when creating the output document. */
    fun fileExtension(format: RecordingFormat): String = when (format) {
        RecordingFormat.MP3 -> "mp3"
        RecordingFormat.AAC_ADTS -> "aac"
        RecordingFormat.WAV -> "wav"
    }

    fun mimeType(format: RecordingFormat): String = when (format) {
        RecordingFormat.MP3 -> "audio/mpeg"
        RecordingFormat.AAC_ADTS -> "audio/aac"
        RecordingFormat.WAV -> "audio/wav"
    }

    fun start(
        output: OutputStream,
        displayPath: String,
        format: RecordingFormat,
        sampleRate: Int,
        channels: Int,
        bitrate: Bitrate
    ) {
        if (active.get()) return
        this.format = format
        this.sampleRateHz = sampleRate
        this.channelCount = channels
        this.bitrate = bitrate
        rawOutput = output
        sink = BufferedOutputStream(output, 64 * 1024)
        outputPath = displayPath
        pcmBytesWritten = 0
        dropped.set(0)
        while (true) { freeFrames.offer(readyFrames.poll() ?: break) }
        active.set(true)
        val writer = Thread(::writerLoop, "FCZ-Recorder")
        thread = writer
        writer.start()
        AppLogger.i(TAG, "Recording $format ${sampleRate}Hz/${channels}ch -> $displayPath")
    }

    /** Mixer listener (mix thread). Non-blocking; no allocation in steady state. */
    fun feedPcm(pcm: ShortArray, length: Int) {
        if (!active.get() || length <= 0) return
        val frame = freeFrames.poll() ?: readyFrames.poll()?.also { dropped.incrementAndGet() } ?: return
        if (frame.data.size < length) frame.data = ShortArray(length)
        System.arraycopy(pcm, 0, frame.data, 0, length)
        frame.length = length
        if (!readyFrames.offer(frame)) freeFrames.offer(frame)
    }

    suspend fun stopAsync(): String? = withContext(Dispatchers.IO) {
        if (!active.getAndSet(false)) return@withContext null
        thread?.join(3_000)
        thread = null
        val path = outputPath
        outputPath = null
        sink = null
        rawOutput = null
        AppLogger.i(TAG, "Recording saved: $path (dropped=${dropped.get()} frames)")
        path
    }

    private fun writerLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE)
        val out = sink ?: return
        val aac = if (format == RecordingFormat.AAC_ADTS) AacEncoder() else null
        var mp3: RecordingMp3Encoder? = null
        var byteScratch = ByteArray(0)
        var lastHeaderPatch = System.currentTimeMillis()
        try {
            // Inside the try: a phone without a free AAC encoder must fail the recording, not
            // crash the app in the middle of a show.
            aac?.configure(
                SampleRate.fromHz(sampleRateHz),
                if (channelCount == 1) AudioChannels.MONO else AudioChannels.STEREO,
                bitrate,
                AudioEncoderType.AAC
            )
            if (format == RecordingFormat.MP3) {
                val least = if (channelCount == 1) MP3_MIN_MONO_KBPS else MP3_MIN_STEREO_KBPS
                mp3 = RecordingMp3Encoder(sampleRateHz, channelCount, maxOf(bitrate.kbps, least))
            }
            if (format == RecordingFormat.WAV) out.write(wavHeader(UNKNOWN_SIZE, UNKNOWN_SIZE))
            // Keep draining after stop until the queue is empty, so the tail is not lost.
            while (active.get() || readyFrames.isNotEmpty()) {
                val frame = readyFrames.poll(100, TimeUnit.MILLISECONDS) ?: continue
                try {
                    val mp3Encoder = mp3
                    if (mp3Encoder != null) {
                        val encoded = mp3Encoder.encode(frame.data, frame.length)
                        if (encoded.isNotEmpty()) out.write(encoded)
                    } else if (aac != null) {
                        val encoded = aac.encode(frame.data, frame.length)
                        if (encoded.isNotEmpty()) out.write(encoded)
                    } else {
                        val n = frame.length * 2
                        if (byteScratch.size < n) byteScratch = ByteArray(n)
                        for (i in 0 until frame.length) {
                            val s = frame.data[i].toInt()
                            byteScratch[i * 2] = s.toByte()
                            byteScratch[i * 2 + 1] = (s shr 8).toByte()
                        }
                        out.write(byteScratch, 0, n)
                        pcmBytesWritten += n
                    }
                } finally {
                    freeFrames.offer(frame)
                }
                if (format == RecordingFormat.WAV && System.currentTimeMillis() - lastHeaderPatch > HEADER_PATCH_MS) {
                    out.flush()
                    patchWavHeader()
                    lastHeaderPatch = System.currentTimeMillis()
                }
            }
            mp3?.let { out.write(it.finish()) }
            out.flush()
            if (format == RecordingFormat.WAV) patchWavHeader()
        } catch (e: Exception) {
            AppLogger.e(TAG, "Recorder write failed", e)
        } finally {
            // Storage full / card removed: report "not recording" instead of a dead REC light.
            if (thread === Thread.currentThread()) active.set(false)
            aac?.release()
            runCatching { out.flush() }
            runCatching { out.close() }
        }
    }

    private fun patchWavHeader() {
        val channel: FileChannel = (rawOutput as? FileOutputStream)?.channel ?: return
        try {
            val dataSize = pcmBytesWritten.coerceAtMost(UNKNOWN_SIZE)
            val riffSize = (dataSize + 36).coerceAtMost(UNKNOWN_SIZE)
            val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(0, riffSize.toInt()); buf.rewind(); channel.write(buf, 4)
            buf.putInt(0, dataSize.toInt()); buf.rewind(); channel.write(buf, 40)
        } catch (e: Exception) {
            // Non-seekable SAF provider: header keeps the "unknown size" marker; most players cope.
            AppLogger.w(TAG, "WAV header patch skipped: ${e.message}")
        }
    }

    private fun wavHeader(riffSize: Long, dataSize: Long): ByteArray {
        val byteRate = sampleRateHz * channelCount * 2
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(riffSize.toInt()); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(channelCount.toShort())
            putInt(sampleRateHz); putInt(byteRate); putShort((channelCount * 2).toShort()); putShort(16)
            put("data".toByteArray()); putInt(dataSize.toInt())
        }.array()
    }

    companion object {
        private const val TAG = "ShowRecorder"
        private const val MP3_MIN_STEREO_KBPS = 192
        private const val MP3_MIN_MONO_KBPS = 128
        /** 2.5 s of 20 ms frames: absorbs SD-card / FUSE stalls. */
        private const val POOL_FRAMES = 128
        private const val HEADER_PATCH_MS = 10_000L
        private const val UNKNOWN_SIZE = 0xFFFFFFFFL
    }
}
