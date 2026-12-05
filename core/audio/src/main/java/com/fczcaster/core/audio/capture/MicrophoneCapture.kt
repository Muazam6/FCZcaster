package com.fczcaster.core.audio.capture

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import com.fczcaster.core.audio.dsp.StreamingResampler
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.MicSourceMode
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.atomic.AtomicReference

/**
 * Microphone capture on a dedicated URGENT_AUDIO thread.
 *
 * Fixes vs. the original:
 *  1. Blocking AudioRecord.read() no longer runs inside a Dispatchers.Default coroutine. It used
 *     to occupy one of the few CPU-sized pool threads that the mixer and the rest of the app
 *     share, and it ran at default priority, so it got preempted under UI load.
 *  2. Negative read() results (ERROR_DEAD_OBJECT after a route change, mic stolen by a call,
 *     USB unplug) made the old loop spin at 100% CPU forever, delivering nothing. Now the
 *     AudioRecord is closed and re-opened with backoff, which is how hot-swap recovers.
 *  3. stop() used to release the AudioRecord while another thread could still be inside
 *     read(). Now the capture thread owns the AudioRecord for its whole life. stop() only calls
 *     AudioRecord.stop() (documented to unblock read) and joins the thread.
 *  4. The audio source follows [MicSourceMode] (MIC / VOICE_RECOGNITION / UNPROCESSED) instead
 *     of always using MIC with NS+AEC forced on.
 *  5. Input hot-swap: an AudioDeviceCallback re-opens on USB / wired / BT input changes, and
 *     honours [MicSettings.preferredInputDeviceId].
 *  6. An AudioRecordingCallback exposes [isSilencedByOs], so the UI can show "mic taken by
 *     phone call" instead of broadcasting silence without any warning.
 *  7. Speech capture is mono and upmixed to the mixer layout. Stereo phone "MIC" capture is two
 *     differently-voiced capsules, which sounds phasey on voice. RAW mode keeps stereo for line
 *     inputs.
 *
 * [onPcmData] receives samples already at the mixer rate and channel count. The array is
 * reused, so consumers must copy (PcmRingBuffer.write does).
 */
class MicrophoneCapture(
    context: Context,
    private val sampleRate: Int,
    private val channelCount: Int
) {
    private val audioManager: AudioManager =
        context.applicationContext.getSystemService(AudioManager::class.java)
    private val settingsRef = AtomicReference(MicSettings())
    private val lifecycleLock = Any()

    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile private var reopenRequested = false
    @Volatile private var effectsDirty = false
    @Volatile private var activeRecord: AudioRecord? = null

    // Effects are only touched from the capture thread.
    private var noiseSuppressor: NoiseSuppressor? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var agc: AutomaticGainControl? = null

    @Volatile var captureSampleRate: Int = sampleRate
        private set
    @Volatile var isSilencedByOs: Boolean = false
        private set
    @Volatile var currentDeviceName: String = ""
        private set
    @Volatile var restartCount: Int = 0
        private set

    var onPcmData: ((ShortArray, Int) -> Unit)? = null
    /** Called (capture thread) with the routed input's product name after each (re)open. */
    var onRouteChanged: ((String) -> Unit)? = null

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (addedDevices.any { it.isSource && it.isExternalInput() }) requestReopen("input added")
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            if (removedDevices.any { it.isSource && it.isExternalInput() }) requestReopen("input removed")
        }
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            val session = activeRecord?.audioSessionId ?: return
            val mine = configs.firstOrNull { it.clientAudioSessionId == session }
            val silenced = mine?.isClientSilenced == true
            if (silenced != isSilencedByOs) {
                isSilencedByOs = silenced
                AppLogger.w(TAG, if (silenced) "Mic silenced by OS (call / higher-priority app)" else "Mic un-silenced")
            }
        }
    }

    fun updateSettings(settings: MicSettings) {
        val previous = settingsRef.getAndSet(settings)
        val reopen = previous.sourceMode != settings.sourceMode ||
            previous.preferredInputDeviceId != settings.preferredInputDeviceId
        val effectsChanged = previous.noiseReduction != settings.noiseReduction ||
            previous.echoCancellation != settings.echoCancellation ||
            previous.automaticGainControl != settings.automaticGainControl
        if (reopen) requestReopen("source/device changed") else if (effectsChanged) effectsDirty = true
    }

    fun isRunning(): Boolean = running && thread?.isAlive == true

    /** [scope] is unused (kept for call-site compatibility); capture owns a real thread. */
    @Suppress("UNUSED_PARAMETER")
    fun start(scope: CoroutineScope? = null) {
        synchronized(lifecycleLock) {
            if (running) return
            running = true
            reopenRequested = false
            audioManager.registerAudioDeviceCallback(deviceCallback, null)
            audioManager.registerAudioRecordingCallback(recordingCallback, null)
            thread = Thread(::captureLoop, "FCZ-MicCapture").apply { start() }
        }
    }

    fun stop() {
        val t: Thread?
        synchronized(lifecycleLock) {
            if (!running) return
            running = false
            t = thread
            thread = null
            runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
            runCatching { audioManager.unregisterAudioRecordingCallback(recordingCallback) }
        }
        // AudioRecord.stop() makes a blocked read() return; release happens on the capture thread.
        activeRecord?.let { runCatching { it.stop() } }
        t?.join(STOP_JOIN_MS)
        isSilencedByOs = false
        AppLogger.i(TAG, "Microphone capture stopped")
    }

    private fun requestReopen(reason: String) {
        if (!running) return
        AppLogger.i(TAG, "Re-open requested: $reason")
        reopenRequested = true
        // Unblock a pending read so the loop sees the flag within ~10 ms.
        activeRecord?.let { runCatching { it.stop() } }
    }

    // ---------------------------------------------------------------- capture thread

    private class Plan(
        val rate: Int,
        val captureChannels: Int,
        val readBuffer: ShortArray,
        val resampler: StreamingResampler
    )

    private fun captureLoop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        } catch (_: Exception) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        }
        var record: AudioRecord? = null
        var plan: Plan? = null
        var backoffMs = INITIAL_BACKOFF_MS
        try {
            while (running) {
                if (record == null || plan == null || reopenRequested) {
                    reopenRequested = false
                    closeRecord(record)
                    record = null
                    val opened = openRecord()
                    if (opened == null) {
                        sleepQuietly(backoffMs)
                        backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
                        continue
                    }
                    val newRecord = opened.first
                    val newPlan = opened.second
                    activeRecord = newRecord
                    applyEffects(newRecord)
                    effectsDirty = false
                    try {
                        newRecord.startRecording()
                    } catch (e: IllegalStateException) {
                        AppLogger.e(TAG, "startRecording failed", e)
                    }
                    if (newRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                        // Mic busy (e.g. in a call on OEMs that do not allow concurrent capture).
                        AppLogger.w(TAG, "AudioRecord did not enter RECORDING; retrying")
                        closeRecord(newRecord)
                        sleepQuietly(backoffMs)
                        backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
                        continue
                    }
                    record = newRecord
                    plan = newPlan
                    backoffMs = INITIAL_BACKOFF_MS
                    captureSampleRate = newPlan.rate
                    val name = newRecord.routedDevice?.productName?.toString().orEmpty()
                    currentDeviceName = name
                    onRouteChanged?.invoke(name)
                    AppLogger.i(TAG, "Capture open: ${newPlan.rate} Hz, ${newPlan.captureChannels} ch, device='$name'")
                }

                val rec = record ?: continue
                val p = plan ?: continue
                if (effectsDirty) {
                    effectsDirty = false
                    applyEffects(rec)
                }

                val n = rec.read(p.readBuffer, 0, p.readBuffer.size, AudioRecord.READ_BLOCKING)
                when {
                    n > 0 -> deliver(p, n)
                    n == 0 -> Unit // stop() or reopen in progress
                    else -> {
                        if (!running || reopenRequested) continue
                        AppLogger.w(TAG, "AudioRecord.read error $n (${readErrorName(n)}); re-opening")
                        restartCount++
                        closeRecord(rec)
                        record = null
                        sleepQuietly(RESTART_DELAY_MS)
                    }
                }
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Capture loop crashed", t)
        } finally {
            closeRecord(record)
            activeRecord = null
        }
    }

    private fun deliver(plan: Plan, length: Int) {
        val sink = onPcmData ?: return
        if (plan.resampler.isPassthrough) {
            sink(plan.readBuffer, length)
        } else {
            val out = plan.resampler.process(plan.readBuffer, length)
            if (out > 0) sink(plan.resampler.output, out)
        }
    }

    private fun openRecord(): Pair<AudioRecord, Plan>? {
        val settings = settingsRef.get()
        val source = resolveSource(settings.sourceMode)
        val captureChannels = if (settings.sourceMode == MicSourceMode.RAW && channelCount == 2) 2 else 1
        val mask = if (captureChannels == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
        // Ask for the mixer rate first: AudioFlinger's resampler is far better than ours.
        for (rate in listOf(sampleRate, 48000, 44100).distinct()) {
            val minBuffer = AudioRecord.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuffer <= 0) continue
            val bufferBytes = maxOf(minBuffer * 2, rate * captureChannels * 2 / 10) // >= 100 ms
            val record = try {
                AudioRecord.Builder()
                    .setAudioSource(source)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(mask)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .build()
            } catch (e: Exception) { // SecurityException (no permission), UnsupportedOperation
                AppLogger.e(TAG, "AudioRecord build failed at $rate Hz", e)
                null
            } ?: continue
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { record.release() }
                continue
            }
            preferredDevice(settings.preferredInputDeviceId)?.let { record.setPreferredDevice(it) }
            val readSamples = (rate / 100) * captureChannels // 10 ms
            val resampler = StreamingResampler(captureChannels, channelCount).apply {
                configure(rate, sampleRate)
            }
            if (rate != sampleRate) {
                AppLogger.w(TAG, "Mic opened at $rate Hz; resampling to mixer $sampleRate Hz")
            }
            return record to Plan(rate, captureChannels, ShortArray(readSamples), resampler)
        }
        AppLogger.e(TAG, "AudioRecord failed at all sample rates (source=$source)")
        return null
    }

    private fun resolveSource(mode: MicSourceMode): Int = when (mode) {
        MicSourceMode.VOICE -> MediaRecorder.AudioSource.MIC
        MicSourceMode.STUDIO -> MediaRecorder.AudioSource.VOICE_RECOGNITION
        MicSourceMode.RAW -> {
            val unprocessed = audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)
            if (unprocessed == "true") MediaRecorder.AudioSource.UNPROCESSED
            else MediaRecorder.AudioSource.VOICE_RECOGNITION
        }
    }

    private fun preferredDevice(id: Int): AudioDeviceInfo? {
        if (id == 0) return null
        return audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.id == id }
    }

    private fun applyEffects(record: AudioRecord) {
        releaseEffects()
        val settings = settingsRef.get()
        if (settings.sourceMode != MicSourceMode.VOICE) return // flat path: never add platform DSP
        val session = record.audioSessionId
        if (settings.noiseReduction && NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(session)?.apply { enabled = true }
        }
        if (settings.echoCancellation && AcousticEchoCanceler.isAvailable()) {
            echoCanceler = AcousticEchoCanceler.create(session)?.apply { enabled = true }
        }
        if (settings.automaticGainControl && AutomaticGainControl.isAvailable()) {
            agc = AutomaticGainControl.create(session)?.apply { enabled = true }
        }
    }

    private fun releaseEffects() {
        runCatching { noiseSuppressor?.release() }
        runCatching { echoCanceler?.release() }
        runCatching { agc?.release() }
        noiseSuppressor = null
        echoCanceler = null
        agc = null
    }

    private fun closeRecord(record: AudioRecord?) {
        releaseEffects()
        if (record == null) return
        if (activeRecord === record) activeRecord = null
        runCatching {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
        }
        runCatching { record.release() }
    }

    private fun AudioDeviceInfo.isExternalInput(): Boolean = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET -> true
        else -> false
    }

    private fun readErrorName(code: Int): String = when (code) {
        AudioRecord.ERROR_INVALID_OPERATION -> "INVALID_OPERATION"
        AudioRecord.ERROR_BAD_VALUE -> "BAD_VALUE"
        AudioRecord.ERROR_DEAD_OBJECT -> "DEAD_OBJECT"
        AudioRecord.ERROR -> "ERROR"
        else -> "code $code"
    }

    private fun sleepQuietly(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
        }
    }

    companion object {
        private const val TAG = "MicrophoneCapture"
        private const val STOP_JOIN_MS = 500L
        private const val INITIAL_BACKOFF_MS = 50L
        private const val MAX_BACKOFF_MS = 2_000L
        private const val RESTART_DELAY_MS = 100L
    }
}
