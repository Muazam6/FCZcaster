package com.fczcaster.feature.dashboard

import com.fczcaster.core.model.AudioMeterLevels
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.GuestCallUiState
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.MixerChannelLevels
import com.fczcaster.core.model.MusicPlayerSettings
import com.fczcaster.core.model.PlaybackState
import com.fczcaster.core.model.ShowRecordingState
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.model.StreamStatus

/** Everything the Studio (LIVE tab) shows. Built in MainActivity from the ViewModel flows. */
data class DashboardUiState(
    val streamStatus: StreamStatus = StreamStatus(),
    val connectionStatus: ConnectionStatus = ConnectionStatus.OFFLINE,
    val micSettings: MicSettings = MicSettings(),
    val musicSettings: MusicPlayerSettings = MusicPlayerSettings(),
    val meterLevels: AudioMeterLevels = AudioMeterLevels(),
    val playbackState: PlaybackState = PlaybackState(),
    val upcomingTracks: List<String> = emptyList(),
    val recordingState: ShowRecordingState = ShowRecordingState(),
    val guestCall: GuestCallUiState = GuestCallUiState(),
    val mixerLevels: MixerChannelLevels = MixerChannelLevels(),
    val streamConfig: StreamConfig = StreamConfig(),
    /** Name of the active server profile ("Main", "FCZ Backup"…). */
    val profileName: String = "",
    /** Content URI of the loaded track (for cover art). */
    val currentTrackUri: String = "",
    /** The next few tracks in the play queue (shown under the player). */
    val upNext: List<com.fczcaster.core.model.Track> = emptyList(),
    /** RJ / DJ name and photo (set in Setup). */
    val presenterName: String = "",
    val presenterPhotoPath: String = "",
    /** App version shown under the logo, e.g. "2.0.0". */
    val appVersion: String = ""
)

/** Studio callbacks — wired to MainViewModel in MainActivity. */
class StudioActions(
    val onMicSettingsChange: (MicSettings) -> Unit,
    val onMicGainLive: (Float) -> Unit,
    val onMicGainFinished: (Float) -> Unit,
    val onMusicSettingsChange: (MusicPlayerSettings) -> Unit,
    val onMusicVolumeLive: (Float) -> Unit,
    val onMixerLevelsChange: (MixerChannelLevels) -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onNext: () -> Unit,
    val onPrevious: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onConnect: () -> Unit,
    val onDisconnect: () -> Unit,
    val onToggleRecording: () -> Unit,
    val onInviteGuest: () -> Unit,
    val onShareInvite: () -> Unit,
    val onMuteAllGuests: () -> Unit,
    val onMuteHostToGuest: () -> Unit,
    val onEndGuestCall: () -> Unit,
    val onGuestVolume: (Float) -> Unit,
    val onGuestMuted: (uid: Int, muted: Boolean) -> Unit,
    val onRemoveGuest: (uid: Int) -> Unit,
    /** Play the up-next track at this offset (0 = the very next one). */
    val onPlayUpNext: (offset: Int) -> Unit = {}
)
