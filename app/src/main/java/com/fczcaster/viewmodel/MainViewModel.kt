package com.fczcaster.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fczcaster.core.data.preferences.ThemeAppearanceCache
import com.fczcaster.core.domain.repository.BroadcastRepository
import com.fczcaster.core.domain.repository.LogRepository
import com.fczcaster.core.domain.repository.MusicRepository
import com.fczcaster.core.domain.repository.SettingsRepository
import com.fczcaster.core.domain.usecase.ConnectStreamUseCase
import com.fczcaster.core.domain.usecase.DisconnectStreamUseCase
import com.fczcaster.core.domain.usecase.UpdateMixerLevelsUseCase
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.AudioMeterLevels
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.GuestCallPhase
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.MixerChannelLevels
import com.fczcaster.core.model.MusicBrowserUiState
import com.fczcaster.core.model.MusicLibraryState
import com.fczcaster.core.model.MusicPlayerSettings
import com.fczcaster.core.model.PlaybackState
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.model.StreamStatus
import com.fczcaster.core.model.ShowRecordingState
import com.fczcaster.core.model.ServerProfile
import com.fczcaster.core.model.ThemeMode
import com.fczcaster.core.model.Track
import com.fczcaster.guestcall.GuestCallController
import com.fczcaster.service.BroadcastForegroundService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val broadcastRepository: BroadcastRepository,
    private val musicRepository: MusicRepository,
    private val logRepository: LogRepository,
    private val connectStreamUseCase: ConnectStreamUseCase,
    private val disconnectStreamUseCase: DisconnectStreamUseCase,
    private val updateMixerLevelsUseCase: UpdateMixerLevelsUseCase,
    private val guestCallController: GuestCallController
) : ViewModel() {
    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            ThemeAppearanceCache.initialAppSettings(context)
        )

    private val _streamConfigDraft = MutableStateFlow(StreamConfig())
    val streamConfigDraft: StateFlow<StreamConfig> = _streamConfigDraft.asStateFlow()

    private val _credentialsSavedMessage = MutableStateFlow<String?>(null)
    val credentialsSavedMessage: StateFlow<String?> = _credentialsSavedMessage.asStateFlow()

    private val _connectionTestMessage = MutableStateFlow<String?>(null)
    val connectionTestMessage: StateFlow<String?> = _connectionTestMessage.asStateFlow()

    private val _connectionTestRunning = MutableStateFlow(false)
    val connectionTestRunning: StateFlow<Boolean> = _connectionTestRunning.asStateFlow()

    /** 0 = Stream, 1 = Music — survives Settings / Mixer / drawer until process death. */
    private val _homeTab = MutableStateFlow(0)
    val homeTab: StateFlow<Int> = _homeTab.asStateFlow()

    /** Music library sub-navigation (playlist open, search, select mode). */
    private val _musicBrowserUi = MutableStateFlow(MusicBrowserUiState())
    val musicBrowserUi: StateFlow<MusicBrowserUiState> = _musicBrowserUi.asStateFlow()

    /** Guest Call card expanded on Home — default collapsed until user opens it. */
    private val _guestCallExpanded = MutableStateFlow(false)
    val guestCallExpanded: StateFlow<Boolean> = _guestCallExpanded.asStateFlow()

    val streamStatus: StateFlow<StreamStatus> = broadcastRepository.streamStatus
    val connectionStatus: StateFlow<ConnectionStatus> = broadcastRepository.connectionStatus
    val meterLevels: StateFlow<AudioMeterLevels> = broadcastRepository.meterLevels
    val playbackState: StateFlow<PlaybackState> = musicRepository.playbackState
    val libraryState: StateFlow<MusicLibraryState> = musicRepository.libraryState
    val recordingState: StateFlow<ShowRecordingState> = broadcastRepository.recordingState
    val logs = logRepository.logs
    val guestCallState = guestCallController.state

    fun setHomeTab(tab: Int) {
        _homeTab.value = tab.coerceIn(0, 1)
    }

    fun setGuestCallExpanded(expanded: Boolean) {
        _guestCallExpanded.value = expanded
    }

    fun toggleGuestCallExpanded() {
        _guestCallExpanded.value = !_guestCallExpanded.value
    }

    fun updateMusicBrowserUi(transform: (MusicBrowserUiState) -> MusicBrowserUiState) {
        _musicBrowserUi.update(transform)
    }

    fun setMusicBrowserUi(state: MusicBrowserUiState) {
        _musicBrowserUi.value = state
    }

    init {
        viewModelScope.launch {
            val loaded = settingsRepository.settings.first()
            // Always start with mic off; user turns it on when ready.
            if (loaded.micSettings.enabled || loaded.micSettings.muted || loaded.micSettings.pushToTalk) {
                settingsRepository.updateMicSettings(
                    loaded.micSettings.copy(enabled = false, muted = false, pushToTalk = false)
                )
            }
            _streamConfigDraft.value = settingsRepository.settings.first().streamConfig
            // First run with profiles: turn the existing server into the "Main" profile.
            val current = settingsRepository.settings.first()
            if (current.serverProfiles.isEmpty()) {
                val main = ServerProfile.from(newProfileId(), "Main", current.streamConfig)
                settingsRepository.saveSettings(
                    current.copy(serverProfiles = listOf(main), activeProfileId = main.id)
                )
            }
            broadcastRepository.startAudioMonitoring()
        }
        viewModelScope.launch {
            settingsRepository.settings.map { it.musicSettings }.distinctUntilChanged()
                .collect { musicSettings ->
                    musicRepository.updatePlayerSettings(musicSettings)
                }
        }
        viewModelScope.launch {
            settingsRepository.settings.map { it.mixerLevels }.distinctUntilChanged()
                .collect { levels ->
                    broadcastRepository.updateMixerLevels(levels)
                }
        }
        viewModelScope.launch {
            settingsRepository.settings.map { it.micSettings }.distinctUntilChanged()
                .collect { micSettings ->
                    broadcastRepository.updateMicSettings(
                        micSettings.copy(pushToTalk = false, muted = false)
                    )
                }
        }
        // Music-only playback (no live stream, no guest call) previously ran with no
        // foreground service — Android would deprioritize/kill the process after a
        // couple of minutes in the background, which looked like the app "just stops".
        // Keep the foreground service alive for as long as a track is actively playing,
        // in addition to the existing stream/guest-call cases.
        viewModelScope.launch {
            combine(
                musicRepository.playbackState.map { it.isPlaying }.distinctUntilChanged(),
                broadcastRepository.connectionStatus,
                guestCallController.state.map { it.phase }.distinctUntilChanged(),
                broadcastRepository.recordingState.map { it.isRecording }.distinctUntilChanged()
            ) { musicPlaying, connStatus, guestPhase, recording ->
                val guestActive = guestPhase == GuestCallPhase.WAITING ||
                    guestPhase == GuestCallPhase.CONNECTED ||
                    guestPhase == GuestCallPhase.CREATING ||
                    guestPhase == GuestCallPhase.ENDING
                musicPlaying || connStatus != ConnectionStatus.OFFLINE || guestActive || recording
            }.distinctUntilChanged().collectLatest { needsForegroundService ->
                // The player reports "not playing" for a moment between two songs. Stopping right
                // away meant a restart from the background, which Android 12+ refuses, so music
                // died after one song with the screen off. collectLatest cancels this wait.
                if (!needsForegroundService) delay(SERVICE_STOP_DELAY_MS)
                try {
                    if (needsForegroundService) {
                        BroadcastForegroundService.start(context)
                    } else {
                        BroadcastForegroundService.stop(context)
                    }
                } catch (e: Exception) {
                    android.util.Log.e("MainViewModel", "Foreground service sync failed", e)
                }
            }
        }
    }

    fun connect() {
        viewModelScope.launch {
            val draft = _streamConfigDraft.value.sanitized()
            val saved = settingsRepository.settings.first().streamConfig.sanitized()
            // Connection/Broadcast fields come from the in-memory draft when host is set;
            // Stream Settings (bitrate, sample rate, encoder, channels, buffer, reconnect)
            // always come from DataStore so Settings-screen choices survive disconnect/reconnect.
            val base = if (draft.host.isNotBlank()) draft else saved
            val connectConfig = base.copy(
                bitrate = saved.bitrate,
                sampleRate = saved.sampleRate,
                channels = saved.channels,
                encoderType = saved.encoderType,
                autoReconnect = saved.autoReconnect,
                bufferSizeMs = saved.bufferSizeMs,
                sendTrackMetadata = saved.sendTrackMetadata,
                recordingFormat = saved.recordingFormat,
                // Recording options live on the Stream quality screen (saved settings).
                showRecordingEnabled = saved.showRecordingEnabled,
                showRecordingFolderUri = saved.showRecordingFolderUri
            )
            if (connectConfig.host.isBlank()) {
                android.widget.Toast.makeText(
                    context,
                    "Enter server host in Broadcast Settings first",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            if (connectConfig.password.isBlank()) {
                android.widget.Toast.makeText(
                    context,
                    "Enter stream password in Broadcast Settings first",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            settingsRepository.updateStreamConfig(connectConfig)
            _streamConfigDraft.value = connectConfig
            try {
                // Handshake first — do not block Connect behind foreground-service startup.
                connectStreamUseCase(connectConfig)
            } catch (e: Exception) {
                android.util.Log.e("MainViewModel", "Connect failed", e)
                android.widget.Toast.makeText(
                    context,
                    e.message ?: "Connection failed",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            try {
                BroadcastForegroundService.start(context)
            } catch (e: Exception) {
                android.util.Log.e("MainViewModel", "Foreground service start failed", e)
            }
        }
    }

    fun testConnection() {
        viewModelScope.launch {
            val config = _streamConfigDraft.value.sanitized()
            if (config.host.isBlank()) {
                _connectionTestMessage.value = "Failed: Host / IP is empty"
                return@launch
            }
            if (config.password.isBlank()) {
                _connectionTestMessage.value = "Failed: Password is empty"
                return@launch
            }
            _connectionTestRunning.value = true
            _connectionTestMessage.value = "Testing ${config.host}:${config.port}…"
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.fczcaster.core.streaming.StreamConnectionProbe.test(config)
            }
            _connectionTestMessage.value = result.fold(
                onSuccess = { it },
                onFailure = { "Failed: ${it.message ?: "unknown error"}" }
            )
            _connectionTestRunning.value = false
        }
    }

    fun clearConnectionTestMessage() {
        _connectionTestMessage.value = null
    }

    /** True while leaving the app must not end anything (on air, guest call, recording, music). */
    fun isSessionBusy(): Boolean =
        streamStatus.value.connectionStatus != ConnectionStatus.OFFLINE ||
            playbackState.value.isPlaying ||
            recordingState.value.isRecording ||
            guestCallController.isSessionActive()

    fun disconnect() {
        viewModelScope.launch {
            disconnectStreamUseCase()
            if (guestCallController.isSessionActive()) {
                BroadcastForegroundService.refresh(context)
            } else {
                BroadcastForegroundService.stop(context)
            }
        }
    }

    fun updateStreamConfigDraft(config: StreamConfig) {
        _streamConfigDraft.value = config
        _credentialsSavedMessage.value = null
        _connectionTestMessage.value = null
    }

    fun reloadStreamConfigFromSettings() {
        viewModelScope.launch {
            _streamConfigDraft.value = settingsRepository.settings.first().streamConfig
            _credentialsSavedMessage.value = null
        }
    }

    fun saveConnectionCredentials() {
        viewModelScope.launch {
            val config = _streamConfigDraft.value.sanitized()
            settingsRepository.updateStreamConfig(config)
            _streamConfigDraft.value = settingsRepository.settings.first().streamConfig
            _credentialsSavedMessage.value = "Settings saved"
        }
    }

    /** Persists Broadcast Settings draft + Guest Call URL in one Save Settings action. */
    fun saveBroadcastSettings(guestCallApiBaseUrl: String) {
        viewModelScope.launch {
            val config = _streamConfigDraft.value.sanitized()
            settingsRepository.updateStreamConfig(config)
            settingsRepository.updateGuestCallApiBaseUrl(guestCallApiBaseUrl)
            _streamConfigDraft.value = settingsRepository.settings.first().streamConfig
            _credentialsSavedMessage.value = "Settings saved"
        }
    }

    fun updateGuestCallApiBaseUrl(url: String) {
        viewModelScope.launch {
            settingsRepository.updateGuestCallApiBaseUrl(url)
            _credentialsSavedMessage.value = "Settings saved"
        }
    }

    fun inviteGuest() = guestCallController.inviteGuest()

    fun endGuestCall() = guestCallController.endCall()

    fun toggleGuestMute() {
        val muted = !guestCallController.state.value.guestMuted
        guestCallController.setGuestMuted(muted)
    }

    fun toggleHostMuteToGuest() {
        val muted = !guestCallController.state.value.hostMutedToGuest
        guestCallController.setHostMutedToGuest(muted)
    }

    fun setGuestVolume(volume: Float) = guestCallController.setGuestVolume(volume)

    fun clearCredentialsSavedMessage() {
        _credentialsSavedMessage.value = null
    }

    fun updateMicSettings(micSettings: MicSettings) {
        viewModelScope.launch {
            val sanitized = micSettings.copy(pushToTalk = false, muted = false)
            settingsRepository.updateMicSettings(sanitized)
            broadcastRepository.updateMicSettings(sanitized)
        }
    }

    fun setMusicVolumeLive(volume: Float) {
        val music = settings.value.musicSettings.copy(volume = volume)
        musicRepository.updatePlayerSettings(music)
        broadcastRepository.updateMixerLevels(
            settings.value.mixerLevels.copy(musicVolume = volume)
        )
    }

    fun setMicGainLive(gain: Float) {
        broadcastRepository.updateMicGain(gain)
    }

    /** Persist gain without losing current mic enabled/processing flags. */
    fun commitMicGain(gain: Float) {
        viewModelScope.launch {
            val current = settingsRepository.settings.first().micSettings
            val updated = current.copy(
                gain = gain.coerceIn(0f, 2f),
                pushToTalk = false,
                muted = false
            )
            settingsRepository.updateMicSettings(updated)
            broadcastRepository.updateMicSettings(updated)
        }
    }

    fun toggleMusicPlayback() {
        if (playbackState.value.isPlaying) {
            pauseMusic()
        } else {
            playMusic()
        }
    }

    fun updateMusicSettings(settings: MusicPlayerSettings) {
        viewModelScope.launch {
            settingsRepository.updateMusicSettings(settings)
            musicRepository.updatePlayerSettings(settings)
            val mixerLevels = settingsRepository.settings.first().mixerLevels.copy(
                musicVolume = settings.volume,
                musicMuted = settings.muted
            )
            updateMixerLevelsUseCase(mixerLevels)
        }
    }

    fun updateMixerLevels(levels: MixerChannelLevels) {
        viewModelScope.launch {
            updateMixerLevelsUseCase(levels)
            val currentMusic = settingsRepository.settings.first().musicSettings
            if (currentMusic.volume != levels.musicVolume || currentMusic.muted != levels.musicMuted) {
                val synced = currentMusic.copy(
                    volume = levels.musicVolume,
                    muted = levels.musicMuted
                )
                settingsRepository.updateMusicSettings(synced)
                musicRepository.updatePlayerSettings(synced)
            }
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.updateThemeMode(mode) }
    }

    /** Adds hand-picked songs to the library (safe on air). */
    fun addSongs(uris: List<String>) {
        viewModelScope.launch {
            val r = musicRepository.addSongs(uris)
            val text = when {
                r.overLimit > 0 -> "Added ${r.added}. ${r.overLimit} left out: Android's limit is reached. " +
                    "Remove songs you don't need, then add more."
                r.added > 0 -> "Added ${r.added} ${if (r.added == 1) "song" else "songs"}"
                r.duplicates > 0 -> "Already in your library"
                else -> "Couldn't add those files"
            }
            android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun playMusic() = musicRepository.play()
    fun pauseMusic() = musicRepository.pause()
    fun stopMusic() = musicRepository.stop()
    fun nextTrack() = musicRepository.next()
    fun previousTrack() = musicRepository.previous()
    fun seekMusic(positionMs: Long) = musicRepository.seekTo(positionMs)
    fun seekMusicBy(deltaMs: Long) = musicRepository.seekBy(deltaMs)

    fun playTrack(track: Track) {
        viewModelScope.launch { musicRepository.playTrack(track) }
    }

    fun playTracksInOrder(tracks: List<Track>, startIndex: Int) {
        viewModelScope.launch { musicRepository.playTracksInOrder(tracks, startIndex = startIndex) }
    }

    fun reorderLibrary(trackIds: List<Long>) {
        viewModelScope.launch { musicRepository.reorderLibrary(trackIds) }
    }

    fun queueTrack(track: Track) {
        viewModelScope.launch { musicRepository.addToQueue(track) }
    }

    fun removeTrack(track: Track) {
        viewModelScope.launch { musicRepository.removeTrack(track) }
    }

    fun removeAllTracks() {
        viewModelScope.launch { musicRepository.removeAllTracks() }
    }

    fun createPlaylist(name: String, trackIds: List<Long>) {
        viewModelScope.launch { musicRepository.createPlaylist(name, trackIds) }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch { musicRepository.deletePlaylist(id) }
    }

    fun playPlaylist(playlistId: Long, startTrack: Track? = null, startIndex: Int? = null) {
        viewModelScope.launch { musicRepository.playPlaylist(playlistId, startTrack, startIndex) }
    }

    fun updatePlaylistTracks(playlistId: Long, trackIds: List<Long>) {
        viewModelScope.launch { musicRepository.updatePlaylistTracks(playlistId, trackIds) }
    }

    fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>) {
        viewModelScope.launch { musicRepository.addTracksToPlaylist(playlistId, trackIds) }
    }

    fun clearLogs() = logRepository.clear()

    fun saveSettings(appSettings: AppSettings) {
        viewModelScope.launch {
            settingsRepository.saveSettings(appSettings)
            // Keep Connection draft credentials, but sync Stream Settings quality fields
            // so a later Connect cannot overwrite them with a stale draft.
            val s = appSettings.streamConfig
            _streamConfigDraft.update { d ->
                d.copy(
                    bitrate = s.bitrate,
                    sampleRate = s.sampleRate,
                    channels = s.channels,
                    encoderType = s.encoderType,
                    autoReconnect = s.autoReconnect,
                    bufferSizeMs = s.bufferSizeMs,
                    sendTrackMetadata = s.sendTrackMetadata,
                    recordingFormat = s.recordingFormat,
                    showRecordingEnabled = s.showRecordingEnabled,
                    showRecordingFolderUri = s.showRecordingFolderUri
                )
            }
        }
    }

    // ------------------------------------------------------------ server profiles

    private fun newProfileId(): String = "p" + System.currentTimeMillis().toString(36)

    /** Load a saved server into the draft and make it the active server. */
    fun selectServerProfile(id: String) {
        viewModelScope.launch {
            val cur = settingsRepository.settings.first()
            val profile = cur.serverProfiles.firstOrNull { it.id == id } ?: return@launch
            val nextConfig = profile.applyTo(cur.streamConfig)
            settingsRepository.saveSettings(cur.copy(streamConfig = nextConfig, activeProfileId = id))
            _streamConfigDraft.value = profile.applyTo(_streamConfigDraft.value)
            _connectionTestMessage.value = null
            _credentialsSavedMessage.value = null
        }
    }

    /** Save the draft into the active profile (renaming it) and make it the live config. */
    fun saveServerProfile(name: String, guestCallApiBaseUrl: String, onSaved: (String) -> Unit = {}) {
        viewModelScope.launch {
            val cur = settingsRepository.settings.first()
            val draft = _streamConfigDraft.value.sanitized()
            val id = cur.activeProfileId.ifBlank { newProfileId() }
            val profile = ServerProfile.from(id, name.trim().ifBlank { "Server" }, draft)
            val list = if (cur.serverProfiles.any { it.id == id }) {
                cur.serverProfiles.map { if (it.id == id) profile else it }
            } else {
                cur.serverProfiles + profile
            }
            settingsRepository.saveSettings(
                cur.copy(
                    // The station name is on the same form but is not part of a profile.
                    streamConfig = profile.applyTo(cur.streamConfig).copy(streamName = draft.streamName),
                    serverProfiles = list,
                    activeProfileId = id,
                    guestCallApiBaseUrl = guestCallApiBaseUrl.trim()
                )
            )
            _streamConfigDraft.value = profile.applyTo(_streamConfigDraft.value)
            _credentialsSavedMessage.value = null
            _connectionTestMessage.value = null
            onSaved(profile.name)
        }
    }

    /** New profile starting from the current draft; becomes the active profile. */
    fun addServerProfile() {
        viewModelScope.launch {
            val cur = settingsRepository.settings.first()
            val profile = ServerProfile.from(
                newProfileId(),
                "Server ${cur.serverProfiles.size + 1}",
                _streamConfigDraft.value.copy(host = "", password = "")
            )
            settingsRepository.saveSettings(
                cur.copy(
                    // Keep the live config in step with the active profile. It still pointed at the
                    // previous server, so GO LIVE went to the old server under the new name.
                    streamConfig = profile.applyTo(cur.streamConfig),
                    serverProfiles = cur.serverProfiles + profile,
                    activeProfileId = profile.id
                )
            )
            _streamConfigDraft.value = profile.applyTo(_streamConfigDraft.value)
            _connectionTestMessage.value = null
        }
    }

    fun deleteServerProfile(id: String) {
        viewModelScope.launch {
            val cur = settingsRepository.settings.first()
            if (cur.serverProfiles.size <= 1) return@launch
            val remaining = cur.serverProfiles.filterNot { it.id == id }
            val nextActive = if (cur.activeProfileId == id) remaining.first() else {
                remaining.firstOrNull { it.id == cur.activeProfileId } ?: remaining.first()
            }
            settingsRepository.saveSettings(
                cur.copy(
                    serverProfiles = remaining,
                    activeProfileId = nextActive.id,
                    streamConfig = nextActive.applyTo(cur.streamConfig)
                )
            )
            _streamConfigDraft.value = nextActive.applyTo(_streamConfigDraft.value)
        }
    }

    // ------------------------------------------------------------ guests

    fun setGuestParticipantMuted(uid: Int, muted: Boolean) =
        guestCallController.setGuestParticipantMuted(uid, muted)

    fun removeGuest(uid: Int) = guestCallController.removeGuest(uid)

    /** Manual REC button on the dashboard (independent of the auto-record setting). */
    fun toggleRecording() {
        viewModelScope.launch {
            if (broadcastRepository.recordingState.value.isRecording) {
                broadcastRepository.stopShowRecording()
            } else {
                broadcastRepository.startShowRecording()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        guestCallController.endCall()
        musicRepository.release()
    }

    private companion object {
        const val SERVICE_STOP_DELAY_MS = 4_000L
    }
}
