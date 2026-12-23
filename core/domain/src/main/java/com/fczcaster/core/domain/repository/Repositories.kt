package com.fczcaster.core.domain.repository

import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.AudioMeterLevels
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.MixerChannelLevels
import com.fczcaster.core.model.MusicLibraryState
import com.fczcaster.core.model.MusicPlayerSettings
import com.fczcaster.core.model.PlaybackState
import com.fczcaster.core.model.Playlist
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.model.StreamStatus
import com.fczcaster.core.model.ThemeMode
import com.fczcaster.core.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun saveSettings(settings: AppSettings)
    suspend fun updateStreamConfig(config: StreamConfig)
    suspend fun updateThemeMode(mode: ThemeMode)
    suspend fun updateMicSettings(settings: MicSettings)
    suspend fun updateMusicSettings(settings: MusicPlayerSettings)
    suspend fun updateMixerLevels(levels: MixerChannelLevels)
    suspend fun updateGuestCallApiBaseUrl(url: String)
    suspend fun saveMusicFolderUri(uri: String?)
    val musicFolderUri: Flow<String?>
}

interface MusicRepository {
    val libraryState: StateFlow<MusicLibraryState>
    val playbackState: StateFlow<PlaybackState>
    suspend fun scanStorage(folderUri: String)
    /**
     * Quiet check for songs that appeared since the last look (e.g. downloaded during a show).
     * Never touches playback. Returns the titles it added.
     */
    suspend fun findNewSongs(): List<String>
    /** Add single songs chosen in the system file picker. */
    suspend fun addSongs(uris: List<String>): com.fczcaster.core.model.AddSongsResult
    suspend fun setQueue(tracks: List<Track>, startIndex: Int = 0)
    suspend fun playTrack(track: Track)
    /** Play tracks in the given display order, starting at [startIndex] (or [startTrack]). */
    suspend fun playTracksInOrder(tracks: List<Track>, startTrack: Track? = null, startIndex: Int? = null)
    suspend fun addToQueue(track: Track)
    suspend fun removeTrack(track: Track)
    suspend fun removeAllTracks()
    suspend fun createPlaylist(name: String, trackIds: List<Long>): Long
    suspend fun deletePlaylist(id: Long)
    suspend fun updatePlaylistTracks(playlistId: Long, trackIds: List<Long>)

    /** Save a custom order for the All tracks list (track ids, top to bottom). */
    suspend fun reorderLibrary(trackIds: List<Long>)
    suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>)
    suspend fun playPlaylist(playlistId: Long, startTrack: Track? = null, startIndex: Int? = null)
    suspend fun playTrackFromLibrary(track: Track)
    fun play()
    fun pause()
    fun stop()
    fun previous()
    fun next()
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)
    fun updatePlayerSettings(settings: MusicPlayerSettings)
    fun release()
}

interface BroadcastRepository {
    val streamStatus: StateFlow<StreamStatus>
    val meterLevels: StateFlow<AudioMeterLevels>
    val connectionStatus: StateFlow<ConnectionStatus>
    suspend fun connect(config: StreamConfig)
    suspend fun disconnect()
    /** Starts the local mixer for mic/music VU monitoring without connecting to a stream. */
    suspend fun startAudioMonitoring()
    fun updateMicSettings(settings: MicSettings)
    fun updateMicGain(gain: Float)
    fun updateMixerLevels(levels: MixerChannelLevels)
    /** Feed guest-call PCM into the mixer (same rate/channels as stream config). */
    fun writeGuestPcm(samples: ShortArray, offset: Int, length: Int)
    fun setGuestMix(volume: Float, muted: Boolean)
    fun clearGuestPcm()
    /** During guest call Agora owns mic; feed record frames for VU/stream. */
    fun writeMicPcm(samples: ShortArray, offset: Int, length: Int)
    fun setAgoraOwnsMic(enabled: Boolean)
    fun setGuestCallCapture(enabled: Boolean)
    fun micCaptureSampleRate(): Int
    fun isMicCaptureRunning(): Boolean
    fun mixerSampleRate(): Int
    fun mixerChannelCount(): Int
    val recordingState: StateFlow<com.fczcaster.core.model.ShowRecordingState>
    suspend fun startShowRecording()
    suspend fun stopShowRecording()
}

interface LogRepository {
    val logs: StateFlow<List<com.fczcaster.core.model.LogEntry>>
    fun clear()
}
