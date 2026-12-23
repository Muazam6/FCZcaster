package com.fczcaster

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.AudioMeterLevels
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.GuestCallPhase
import com.fczcaster.core.model.GuestCallUiState
import com.fczcaster.core.model.GuestParticipant
import com.fczcaster.core.model.LightTint
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.MusicBrowserUiState
import com.fczcaster.core.model.MusicLibraryState
import com.fczcaster.core.model.MusicPlayerSettings
import com.fczcaster.core.model.PlaybackState
import com.fczcaster.core.model.Playlist
import com.fczcaster.core.model.ServerProfile
import com.fczcaster.core.model.ShowRecordingState
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.core.model.StreamStatus
import com.fczcaster.core.model.ThemeMode
import com.fczcaster.core.model.Track
import com.fczcaster.feature.dashboard.DashboardUiState
import com.fczcaster.feature.dashboard.FczMiniPlayer
import com.fczcaster.feature.dashboard.FczPlayerSheet
import com.fczcaster.feature.dashboard.StudioActions
import com.fczcaster.feature.dashboard.StudioScreen
import com.fczcaster.feature.dashboard.components.FczBottomNav
import com.fczcaster.feature.dashboard.components.FczTab
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.fczBackdropSource
import com.fczcaster.feature.dashboard.components.rememberFczBackdrop
import com.fczcaster.feature.mixer.MixerScreen
import com.fczcaster.feature.music.MusicLibraryScreen
import com.fczcaster.feature.settings.ConnectionScreen
import com.fczcaster.feature.settings.SettingsScreen
import com.fczcaster.feature.settings.ThemeScreen
import com.fczcaster.ui.components.FczPageFrame
import com.fczcaster.ui.components.PageMotion
import com.fczcaster.ui.screens.AboutScreen
import com.fczcaster.ui.screens.HelpScreen
import com.fczcaster.ui.screens.SetupScreen
import com.fczcaster.ui.theme.FCZCasterTheme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

/**
 * Shows one page with invented data: `am start -n …/com.fczcaster.DemoActivity --es scene live_air`.
 * Used to photograph every state and to catch crashes. Nothing here touches the real player or stream.
 */
class DemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val scene = intent.getStringExtra("scene") ?: "live_ready"
        setContent { Demo(scene) }
    }

    private val songs = listOf(
        "Night Signal" to "Aria Blue", "Rooftop Rain" to "The Paper Kites Club", "City Lights" to "Zane & Mira",
        "Slow Orbit" to "Moonrakers", "Coffee at Midnight" to "Sara Noor", "Paper Planes Home" to "Kite Season",
        "Velvet Static" to "Neon Parrots", "Last Bus Song" to "Adrian Dale", "Golden Hour Drive" to "Coastline", "Echo Park" to "Luna Reyes"
    ).mapIndexed { i, (t, a) -> Track(i + 1L, t, a, durationMs = 184_000L + i * 13_000L, uri = "demo://song/$i") }

    private fun meters(live: Boolean): AudioMeterLevels {
        val t = SystemClock.uptimeMillis() / 1000f
        val beat = 1f - (t * 1.9f) % 1f
        val music = 0.10f + 0.16f * beat * beat
        val voice = if (live) 0.10f * abs(sin(t * 5f) * sin(t * 1.3f)) else 0f
        return AudioMeterLevels(
            micRms = voice, micPeak = voice * 2f, musicRms = music, musicPeak = music * 1.9f, masterRms = music + voice * 0.4f,
            masterPeak = 0.66f, masterTruePeak = 0.7f, masterPeakHold = 0.74f, musicDuckMultiplier = 1f
        )
    }

    @androidx.compose.runtime.Composable
    private fun Demo(scene: String) {
        val live = scene in setOf("live_air", "live_guests", "live_weak", "mixer", "setup", "player", "slate_air", "error_air")
        val air = if (scene == "live_connecting") ConnectionStatus.CONNECTING else if (live) ConnectionStatus.LIVE else ConnectionStatus.OFFLINE
        var uptime by remember { mutableLongStateOf(2_537_000L) }
        LaunchedEffect(Unit) { while (true) { delay(1000); uptime += 1000 } }
        var volume by remember { mutableFloatStateOf(1f) }
        val stream = StreamConfig(host = "radio.example.com", port = 8000, mountPoint = "/live", username = "source", password = "demo")
        val profile = ServerProfile.from("main", "Main server", stream)
        var settings by remember {
            mutableStateOf(
                AppSettings(
                    themeMode = if (scene.startsWith("slate")) ThemeMode.DARK else ThemeMode.LIGHT,
                    lightTint = if (scene.startsWith("sand")) LightTint.SAND else if (scene.startsWith("lilac")) LightTint.LILAC else LightTint.ICE,
                    streamConfig = stream, serverProfiles = listOf(profile, ServerProfile.from("b", "Weekend show", stream.copy(port = 8010))),
                    activeProfileId = "main", presenterName = "DJ Alex", micSettings = MicSettings(enabled = live)
                )
            )
        }
        val now = if (scene == "live_empty") PlaybackState() else if (scene == "player")
            PlaybackState(isPlaying = true, positionMs = 81_000, durationMs = songs[2].durationMs, title = songs[2].title, artist = songs[2].artist) else
            PlaybackState(isPlaying = true, positionMs = 64_000, durationMs = songs[0].durationMs, title = songs[0].title, artist = songs[0].artist)
        val library = MusicLibraryState(
            tracks = songs, queue = songs, currentTrack = songs[0], currentQueueIndex = 0, upcomingTracks = songs.drop(1),
            playlists = listOf(
                Playlist(1, "Friday Night Show", listOf(1, 3, 7, 4, 2)), Playlist(2, "Slow and Soft", listOf(4, 5, 8, 6)),
                Playlist(3, "Requests", listOf(3, 6, 2, 5, 9)), Playlist(4, "Openers", listOf(7, 1, 10, 2))
            )
        )
        val guests = if (scene == "live_guests") GuestCallUiState(
            phase = GuestCallPhase.CONNECTED, inviteCode = "K7Q2", inviteUrl = "https://example.com/guest?code=K7Q2", guestCount = 3, guestLevel = 0.6f,
            guests = listOf(
                GuestParticipant(2001, "Emma", System.currentTimeMillis() - 400_000, level = 0.7f),
                GuestParticipant(2002, "Lucas from Madrid", System.currentTimeMillis() - 200_000, level = 0f),
                GuestParticipant(2003, "Aisha", System.currentTimeMillis() - 90_000, muted = true)
            )
        ) else GuestCallUiState()
        val status = StreamStatus(
            connectionStatus = air, uptimeMillis = uptime, uploadKbps = 128, bytesSent = uptime * 16L,
            songTitle = if (scene == "live_weak") com.fczcaster.core.model.SongTitleState.REFUSED else if (live) com.fczcaster.core.model.SongTitleState.SHOWN else com.fczcaster.core.model.SongTitleState.IDLE,
            bufferHealthPercent = if (scene == "live_weak") 22 else 100,
            errorMessage = if (scene == "error_air") "Connection lost. 100% of retries used, trying again" else null
        )
        val none = {}
        val actions = StudioActions(
            {}, {}, {}, {}, {}, {}, none, none, none, {}, none, none, none, none, none, none, none, none, { volume = it }, { _, _ -> }, {}, {}
        )
        val tab = when {
            scene.startsWith("library") || scene.startsWith("playlist") -> FczTab.LIBRARY
            scene == "mixer" -> FczTab.MIXER
            scene == "setup" -> FczTab.SETUP
            scene in setOf("theme", "server", "quality", "help", "about") -> null
            else -> FczTab.LIVE
        }
        FCZCasterTheme(settings.themeMode, settings.accentColor, settings.lightTint, settings.animations) {
            val c = LocalFcz.current
            val base = LocalDensity.current
            val width = LocalConfiguration.current.screenWidthDp
            val k = if (width in 300..480) width / 392f else 1f
            CompositionLocalProvider(LocalDensity provides Density(base.density * k, base.fontScale)) {
                val bar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val backdrop = rememberFczBackdrop()
                val motion = remember { PageMotion() }
                val mini = tab != null && tab != FczTab.LIVE
                CompositionLocalProvider(LocalFczNavSpace provides bar + if (mini) 148.dp else if (tab == FczTab.LIVE) 88.dp else 14.dp) {
                    Box(Modifier.fillMaxSize().background(c.bg2)) {
                        Box(Modifier.fillMaxSize().fczBackdropSource(backdrop)) {
                            AnimatedContent(scene, label = "demo") { page ->
                                FczPageFrame(motion) {
                                    when {
                                        tab == FczTab.LIBRARY -> MusicLibraryScreen(
                                            state = library, isPlaying = true,
                                            browser = MusicBrowserUiState(
                                                libraryTab = if (page == "library_playlists") 1 else 0,
                                                openPlaylistId = if (page == "playlist") 1L else null,
                                                selectMode = page == "library_select",
                                                selectedKeys = if (page == "library_select") setOf("id:2", "id:4") else emptySet()
                                            ),
                                            onBrowserChange = {}, onTrackClick = {}, onPlayTracksInOrder = { _, _ -> }, onRemoveTrack = {},
                                            onRemoveAllTracks = {}, onCreatePlaylist = { _, _ -> }, onDeletePlaylist = {},
                                            onPlayPlaylist = { _, _, _ -> }, onAddTracksToPlaylist = { _, _ -> },
                                            onAddTracksToExistingPlaylist = { _, _ -> }
                                        )
                                        tab == FczTab.MIXER -> MixerScreen(
                                            levels = settings.mixerLevels, meters = { meters(true) }, onLevelsChange = { settings = settings.copy(mixerLevels = it) },
                                            micEnabled = true, live = true, isRecording = true, recordShows = true
                                        )
                                        tab == FczTab.SETUP -> SetupScreen(settings, BuildConfig.VERSION_NAME.removeSuffix("-debug"), null, {}, live = true)
                                        page == "theme" -> ThemeScreen(settings, { settings = it })
                                        page == "server" -> ConnectionScreen(stream, null, {}, profiles = settings.serverProfiles, activeProfileId = "main",
                                            guestCallApiBaseUrl = "https://example.com/guests/")
                                        page == "quality" -> SettingsScreen(settings, { settings = it })
                                        page == "help" -> HelpScreen()
                                        page == "about" -> AboutScreen()
                                        else -> StudioScreen(
                                            DashboardUiState(
                                                streamStatus = status, connectionStatus = air, micSettings = settings.micSettings,
                                                musicSettings = MusicPlayerSettings(volume = volume), playbackState = now,
                                                recordingState = ShowRecordingState(isRecording = page == "live_guests", elapsedMs = uptime),
                                                guestCall = guests, streamConfig = stream, profileName = "Main server",
                                                currentTrackUri = if (page == "live_empty") "" else songs[0].uri,
                                                upNext = if (page == "live_empty") emptyList() else songs.drop(1).take(3),
                                                presenterName = if (page == "live_empty") "" else "DJ Alex",
                                                appVersion = BuildConfig.VERSION_NAME.removeSuffix("-debug")
                                            ),
                                            actions, meters = { if (page == "live_empty") AudioMeterLevels() else meters(live) },
                                            startWithGuests = page == "live_guests"
                                        )
                                    }
                                }
                            }
                        }
                        if (mini) FczMiniPlayer(now.title, now.artist, songs[0].uri, null, 0.35f, true, false, {}, {},
                            Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = bar + 88.dp))
                        if (tab != null) FczBottomNav(tab, {}, backdrop,
                            Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = bar + 10.dp), air)
                    }
                    if (scene == "player") FczPlayerSheet(now, MusicPlayerSettings(volume = volume), songs, 2, songs[2].uri, actions, {}, {})
                }
            }
        }
    }
}
