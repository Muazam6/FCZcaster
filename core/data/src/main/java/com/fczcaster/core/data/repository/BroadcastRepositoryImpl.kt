package com.fczcaster.core.data.repository

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import com.fczcaster.core.audio.mixer.AudioMixerEngine
import com.fczcaster.core.audio.music.MusicPlayerEngine
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.domain.repository.BroadcastRepository
import com.fczcaster.core.domain.repository.SettingsRepository
import com.fczcaster.core.model.AudioMeterLevels
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.MixerChannelLevels
import com.fczcaster.core.model.ShowRecordingState
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.model.StreamStatus
import com.fczcaster.core.streaming.StreamingEngine
import com.fczcaster.core.streaming.protocol.StreamMetadataUpdater
import com.fczcaster.core.streaming.recording.ShowRecorder
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.combine
import com.fczcaster.core.model.SongTitleState
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BroadcastRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streamingEngine: StreamingEngine,
    private val musicPlayerEngine: MusicPlayerEngine,
    private val settingsRepository: SettingsRepository
) : BroadcastRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var mixerEngine: AudioMixerEngine? = null
    private val mixerMutex = Mutex()
    private var currentConfig: StreamConfig? = null
    private var meterJob: Job? = null

    private val showRecorder = ShowRecorder()
    /** Recorder is fed mixed PCM, so it keeps recording while the network is down. */
    private val recorderPcmTap: (ShortArray, Int) -> Unit = { pcm, length ->
        showRecorder.feedPcm(pcm, length)
    }
    private var metadataJob: Job? = null
    private var recordingFile: File? = null
    private var recordingTimerJob: Job? = null
    private var autoRecordJob: Job? = null
    private var mixerStreamAttached = false
    private val _recordingState = MutableStateFlow(ShowRecordingState())
    override val recordingState: StateFlow<ShowRecordingState> = _recordingState.asStateFlow()

    override val streamStatus: StateFlow<StreamStatus> = streamingEngine.streamStatus

    override val connectionStatus: StateFlow<ConnectionStatus> = streamingEngine.streamStatus
        .map { it.connectionStatus }
        .stateIn(scope, SharingStarted.Eagerly, ConnectionStatus.OFFLINE)

    private val _meterLevels = MutableStateFlow(AudioMeterLevels())
    override val meterLevels: StateFlow<AudioMeterLevels> = _meterLevels.asStateFlow()

    /**
     * FIX (critical): the original returned any existing mixer regardless of format. The mixer
     * is first created for VU monitoring at app start (44.1k stereo by default). If the user
     * then picked 48 kHz or mono and pressed Connect, the encoder was configured for the new
     * format but kept receiving 44.1k stereo PCM, so the stream played at the wrong pitch and
     * speed (mono: double speed). The mixer is now rebuilt whenever rate or channels change,
     * and the music tap is switched to the same format.
     */
    private suspend fun ensureMixer(config: StreamConfig, attachToStream: Boolean): AudioMixerEngine =
        // Serialized: app start, Mic On, guest call and Connect can all ask at the same moment.
        // Two callers used to create two mixers, with one left running and stealing music audio.
        mixerMutex.withLock { ensureMixerLocked(config, attachToStream) }

    private suspend fun ensureMixerLocked(config: StreamConfig, attachToStream: Boolean): AudioMixerEngine = withContext(Dispatchers.IO) {
        mixerEngine?.let { existing ->
            val formatMatches = existing.mixerSampleRate() == config.sampleRate.hz &&
                existing.mixerChannelCount() == config.channels.count
            if (formatMatches) {
                if (attachToStream && !mixerStreamAttached) {
                    streamingEngine.attachMixer(existing, scope)
                    mixerStreamAttached = true
                }
                return@withContext existing
            }
            AppLogger.i(TAG, "Audio format changed -> rebuilding mixer at ${config.sampleRate.hz}Hz/${config.channels.count}ch")
            existing.removeOnMixedPcmListener(recorderPcmTap)
            existing.stop()
            mixerEngine = null
            mixerStreamAttached = false
        }

        musicPlayerEngine.setBroadcastFormat(config.sampleRate.hz, config.channels.count)
        val engine = AudioMixerEngine(
            context = context,
            sampleRate = config.sampleRate.hz,
            channelCount = config.channels.count,
            musicPlayerEngine = musicPlayerEngine
        )
        mixerEngine = engine
        if (showRecorder.isRecording) {
            engine.addOnMixedPcmListener(recorderPcmTap)
            engine.setRecordingLive(true)
        }
        if (attachToStream) {
            streamingEngine.attachMixer(engine, scope)
            mixerStreamAttached = true
        }

        val appSettings = settingsRepository.settings.first()
        engine.updateMixerLevels(
            appSettings.mixerLevels.copy(
                musicVolume = appSettings.musicSettings.volume,
                musicMuted = appSettings.musicSettings.muted
            )
        )
        engine.start(scope)
        engine.updateMicSettings(appSettings.micSettings.copy(pushToTalk = false, muted = false))

        meterJob?.cancel()
        meterJob = scope.launch {
            engine.meterLevels.collect { levels ->
                _meterLevels.value = levels
            }
        }
        engine
    }

    override suspend fun startAudioMonitoring() {
        val config = currentConfig ?: settingsRepository.settings.first().streamConfig
        ensureMixer(config, attachToStream = false)
        AppLogger.i(TAG, "Audio monitoring mixer started")
    }

    override suspend fun connect(config: StreamConfig) {
        currentConfig = config
        try {
            ensureMixer(config, attachToStream = true)
        } catch (e: Exception) {
            AppLogger.e(TAG, "Mixer start failed during connect", e)
            // Still attempt the server handshake — VU can recover later.
        }
        streamingEngine.connect(config)
        startMetadataSync(config)
        autoRecordJob?.cancel()
        if (config.showRecordingEnabled) {
            autoRecordJob = scope.launch(Dispatchers.IO) {
                try {
                    streamingEngine.streamStatus.first { it.connectionStatus == ConnectionStatus.LIVE }
                    delay(400)
                    val activeConfig = currentConfig
                    if (activeConfig?.showRecordingEnabled == true && !showRecorder.isRecording) {
                        startShowRecording()
                    }
                } catch (e: Exception) {
                    AppLogger.e(TAG, "Auto record failed (stream stays live)", e)
                }
            }
        }
        AppLogger.i(TAG, "Broadcast connect requested")
    }

    /**
     * Sends "Artist - Title" on every song change while live. Waits 2 s first, so skipping through
     * songs doesn't hammer the server. Sent again after a reconnect (the server forgets the title),
     * and the "Send song titles" switch works during a show.
     */
    private fun startMetadataSync(config: StreamConfig) {
        metadataJob?.cancel()
        val updater = StreamMetadataUpdater()
        metadataJob = scope.launch {
            val songs = musicPlayerEngine.playbackState
                .map { s ->
                    if (!s.isPlaying) null
                    else listOf(s.artist, s.title)
                        .filter { it.isNotBlank() && !it.equals("<unknown>", true) && !it.equals("Unknown artist", true) }
                        .joinToString(" - ")
                }
                .filterNotNull()
            val connection = streamingEngine.streamStatus.map { it.connectionStatus to it.reconnectCount }
            val wanted = settingsRepository.settings.map { it.streamConfig.sendTrackMetadata }
            combine(songs, connection, wanted) { title, link, on -> Triple(title, link, on) }
                .distinctUntilChanged()
                .collectLatest { (title, link, on) ->
                    if (link.first != ConnectionStatus.LIVE) return@collectLatest
                    if (!on || title.isBlank()) {
                        streamingEngine.setSongTitleState(SongTitleState.IDLE)
                        return@collectLatest
                    }
                    delay(2_000)
                    streamingEngine.setSongTitleState(SongTitleState.SENDING)
                    for (attempt in 1..3) {
                        val result = try {
                            updater.update(currentConfig ?: config, streamingEngine.sourcePort(), title)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AppLogger.w(TAG, "Song title failed: ${e.message}")
                            SongTitleState.REFUSED
                        }
                        streamingEngine.setSongTitleState(result)
                        if (result != SongTitleState.REFUSED) break
                        delay(15_000L * attempt) // a busy server, or the stream was not registered yet
                    }
                }
        }
    }

    override suspend fun disconnect() {
        metadataJob?.cancel()
        metadataJob = null
        autoRecordJob?.cancel()
        autoRecordJob = null
        if (showRecorder.isRecording) {
            stopShowRecording()
        }
        streamingEngine.disconnect()
        // Keep mixer running so mic/music VU still work offline.
        mixerStreamAttached = false
        AppLogger.i(TAG, "Broadcast disconnected (monitoring mixer kept)")
    }

    override suspend fun startShowRecording() {
        if (showRecorder.isRecording) return
        if (mixerEngine == null) {
            val config = currentConfig ?: settingsRepository.settings.first().streamConfig
            ensureMixer(config, attachToStream = false)
        }
        if (mixerEngine == null) {
            AppLogger.w(TAG, "Cannot start recording: mixer not running")
            return
        }
        val config = currentConfig ?: settingsRepository.settings.first().streamConfig
        val mixer = mixerEngine ?: return
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "show_$stamp"
        val output = withContext(Dispatchers.IO) { openRecordingOutput(config, fileName) }
            ?: run {
                AppLogger.w(TAG, "Could not open recording output")
                return
            }
        showRecorder.start(
            output = output.first,
            displayPath = output.second,
            format = config.recordingFormat,
            sampleRate = mixer.mixerSampleRate(),
            channels = mixer.mixerChannelCount(),
            bitrate = config.bitrate
        )
        mixer.addOnMixedPcmListener(recorderPcmTap)
        mixer.setRecordingLive(true) // keep the 50 Hz mix cadence even if the stream drops
        val startedAt = System.currentTimeMillis()
        _recordingState.value = ShowRecordingState(isRecording = true, filePath = output.second)
        recordingTimerJob?.cancel()
        recordingTimerJob = scope.launch {
            while (isActive && showRecorder.isRecording) {
                val elapsed = System.currentTimeMillis() - startedAt
                _recordingState.value = _recordingState.value.copy(elapsedMs = elapsed)
                delay(1000)
            }
            // stopShowRecording() cancels this job first, so getting here means the writer gave up
            // by itself (storage full, card removed, no encoder). Clear REC so it can be restarted.
            if (isActive && _recordingState.value.isRecording) {
                mixer.removeOnMixedPcmListener(recorderPcmTap)
                mixer.setRecordingLive(false)
                _recordingState.value = ShowRecordingState(isRecording = false, lastSavedPath = output.second)
                AppLogger.e(TAG, "Show recording stopped early — check free storage. File: ${output.second}")
            }
        }
        AppLogger.i(TAG, "Show recording started: ${output.second}")
    }

    private fun openRecordingOutput(config: StreamConfig, fileName: String): Pair<OutputStream, String>? {
        val ext = showRecorder.fileExtension(config.recordingFormat)
        val mime = showRecorder.mimeType(config.recordingFormat)
        val folderUri = config.showRecordingFolderUri.trim()
        if (folderUri.startsWith("content://")) {
            val tree = DocumentFile.fromTreeUri(context, Uri.parse(folderUri))
                ?: return defaultRecordingOutput(fileName, ext)
            val doc = tree.createFile(mime, fileName) ?: return defaultRecordingOutput(fileName, ext)
            // "rw" file descriptor -> seekable FileOutputStream, so WAV headers can be patched.
            val pfd = runCatching { context.contentResolver.openFileDescriptor(doc.uri, "rw") }.getOrNull()
            val stream: OutputStream = pfd?.let { android.os.ParcelFileDescriptor.AutoCloseOutputStream(it) }
                ?: context.contentResolver.openOutputStream(doc.uri)
                ?: return defaultRecordingOutput(fileName, ext)
            return stream to (doc.name ?: "$fileName.$ext")
        }
        return defaultRecordingOutput(fileName, ext)
    }

    private fun defaultRecordingOutput(fileName: String, ext: String): Pair<OutputStream, String> {
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MUSIC),
            "FCZCaster/Recordings"
        )
        dir.mkdirs()
        val file = File(dir, "$fileName.$ext")
        recordingFile = file
        return FileOutputStream(file) to file.absolutePath
    }

    override suspend fun stopShowRecording() {
        if (!showRecorder.isRecording) return
        mixerEngine?.removeOnMixedPcmListener(recorderPcmTap)
        mixerEngine?.setRecordingLive(false)
        recordingTimerJob?.cancel()
        recordingTimerJob = null
        val path = showRecorder.stopAsync()
        _recordingState.value = ShowRecordingState(
            isRecording = false,
            lastSavedPath = path
        )
        recordingFile = null
        AppLogger.i(TAG, "Show recording saved: $path")
    }

    override fun updateMicSettings(settings: MicSettings) {
        val sanitized = settings.copy(pushToTalk = false, muted = false)
        mixerEngine?.updateMicSettings(sanitized)
        if (mixerEngine == null && sanitized.enabled) {
            scope.launch {
                startAudioMonitoring()
                mixerEngine?.updateMicSettings(sanitized)
            }
        }
    }

    override fun updateMicGain(gain: Float) {
        mixerEngine?.updateMicGain(gain)
    }

    override fun updateMixerLevels(levels: MixerChannelLevels) {
        mixerEngine?.updateMixerLevels(levels)
    }

    override fun writeGuestPcm(samples: ShortArray, offset: Int, length: Int) {
        mixerEngine?.writeGuestPcm(samples, offset, length)
    }

    override fun setGuestMix(volume: Float, muted: Boolean) {
        mixerEngine?.setGuestMix(volume, muted)
    }

    override fun clearGuestPcm() {
        mixerEngine?.clearGuestPcm()
    }

    override fun writeMicPcm(samples: ShortArray, offset: Int, length: Int) {
        mixerEngine?.writeMicPcm(samples, offset, length)
    }

    override fun setAgoraOwnsMic(enabled: Boolean) {
        mixerEngine?.setAgoraOwnsMic(enabled)
        if (enabled && mixerEngine == null) {
            scope.launch {
                startAudioMonitoring()
                mixerEngine?.setAgoraOwnsMic(true)
            }
        }
    }

    override fun setGuestCallCapture(enabled: Boolean) {
        mixerEngine?.setGuestCallCapture(enabled)
        if (enabled && mixerEngine == null) {
            scope.launch {
                startAudioMonitoring()
                mixerEngine?.setGuestCallCapture(true)
            }
        }
    }

    override fun micCaptureSampleRate(): Int =
        mixerEngine?.micCaptureSampleRate() ?: 44100

    override fun isMicCaptureRunning(): Boolean =
        mixerEngine?.isMicCaptureRunning() == true

    override fun mixerSampleRate(): Int =
        mixerEngine?.mixerSampleRate() ?: 44100

    override fun mixerChannelCount(): Int =
        mixerEngine?.mixerChannelCount() ?: 2

    companion object {
        private const val TAG = "BroadcastRepository"
    }
}
