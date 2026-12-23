package com.fczcaster

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fczcaster.core.data.preferences.ThemeAppearanceCache
import com.fczcaster.core.domain.repository.SettingsRepository
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.GuestCallPhase
import com.fczcaster.feature.dashboard.DashboardUiState
import com.fczcaster.feature.dashboard.FczMiniPlayer
import com.fczcaster.feature.dashboard.FczPlayerSheet
import com.fczcaster.feature.dashboard.StudioActions
import com.fczcaster.feature.dashboard.StudioScreen
import com.fczcaster.feature.dashboard.components.FczBottomNav
import com.fczcaster.feature.dashboard.components.FczTab
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.LocalFczReveal
import com.fczcaster.feature.dashboard.components.fczBackdropSource
import com.fczcaster.feature.dashboard.components.fczRevealOverlay
import com.fczcaster.feature.dashboard.components.fczSpringTo
import com.fczcaster.feature.dashboard.components.rememberFczBackdrop
import com.fczcaster.feature.dashboard.components.rememberFczThemeReveal
import com.fczcaster.feature.mixer.MixerScreen
import com.fczcaster.feature.music.MusicLibraryScreen
import com.fczcaster.feature.settings.ConnectionScreen
import com.fczcaster.feature.settings.SettingsScreen
import com.fczcaster.feature.settings.ThemeScreen
import com.fczcaster.guestcall.GuestCallController
import com.fczcaster.ui.components.FczPageFrame
import com.fczcaster.ui.components.PageMotion
import com.fczcaster.ui.screens.AboutScreen
import com.fczcaster.ui.screens.HelpScreen
import com.fczcaster.ui.screens.SetupScreen
import com.fczcaster.ui.theme.FCZCasterTheme
import com.fczcaster.viewmodel.MainViewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var guestCallController: GuestCallController
    @Inject lateinit var settingsRepository: SettingsRepository

    /** Single songs. No storage permission needed: the system picker grants access per file. */
    private val songPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val callback = songsCallback
        songsCallback = null
        if (uris.isNotEmpty()) callback?.invoke(uris.map { it.toString() })
    }
    private var songsCallback: ((List<String>) -> Unit)? = null

    fun pickSongs(onUris: (List<String>) -> Unit) {
        songsCallback = onUris
        try {
            songPicker.launch(arrayOf("audio/*", "application/ogg"))
        } catch (e: Exception) {
            songsCallback = null
            Toast.makeText(this, "Could not open the song picker on this device", Toast.LENGTH_LONG).show()
        }
    }

    private val recordingFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val callback = recordingFolderCallback
        recordingFolderCallback = null
        if (uri == null) {
            Toast.makeText(this, "Folder not selected", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        }
        callback?.invoke(uri.toString()) ?: Toast.makeText(
            this,
            "Could not use folder — try again",
            Toast.LENGTH_SHORT
        ).show()
    }

    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val callback = photoCallback
        photoCallback = null
        if (uri != null) callback?.invoke(uri)
    }
    private var photoCallback: ((android.net.Uri) -> Unit)? = null

    fun pickPresenterPhoto(onUri: (android.net.Uri) -> Unit) {
        photoCallback = onUri
        try {
            photoPicker.launch("image/*")
        } catch (e: Exception) {
            photoCallback = null
            Toast.makeText(this, "Could not open the photo picker", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Copies the chosen photo into app storage as a small square JPEG (no permission needed later,
     * survives the original being deleted). Returns the new file path, or null on failure.
     */
    private fun savePresenterPhoto(uri: android.net.Uri): String? = try {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 512 && bounds.outHeight / (sample * 2) >= 512) sample *= 2
        val src = contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IllegalStateException("decode failed")
        val side = minOf(src.width, src.height)
        val square = android.graphics.Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = android.graphics.Bitmap.createScaledBitmap(square, 320, 320, true)
        val dir = java.io.File(filesDir, "presenter").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = java.io.File(dir, "photo_${System.currentTimeMillis()}.jpg")
        // Phone cameras store photos sideways plus a rotation tag; apply it or the picture lies down.
        val degrees = photoRotation(uri)
        val upright = if (degrees == 0f) out else android.graphics.Bitmap.createBitmap(
            out, 0, 0, out.width, out.height, android.graphics.Matrix().apply { postRotate(degrees) }, true
        )
        file.outputStream().use { upright.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
        if (out !== square) out.recycle()
        if (square !== src) square.recycle()
        src.recycle()
        file.absolutePath
    } catch (e: Exception) {
        null
    }

    private fun photoRotation(uri: android.net.Uri): Float = runCatching {
        val orientation = contentResolver.openInputStream(uri)?.use {
            android.media.ExifInterface(it).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL
            )
        }
        when (orientation) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)

    private var recordingFolderCallback: ((String) -> Unit)? = null

    fun pickRecordingFolder(onUri: (String) -> Unit) {
        recordingFolderCallback = onUri
        window.decorView.post {
            try {
                recordingFolderPicker.launch(null)
            } catch (e: Exception) {
                recordingFolderCallback = null
                Toast.makeText(
                    this,
                    "Could not open folder picker on this device",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        guestCallController.onAppForegrounded()
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Seed sync theme cache from DataStore before first Compose frame so the UI
        // never flashes default Teal/Light before the user's saved appearance loads.
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(400L) {
                val loaded = settingsRepository.settings.first()
                ThemeAppearanceCache.write(
                    this@MainActivity,
                    loaded.themeMode,
                    loaded.accentColor,
                    loaded.lightTint
                )
            }
        }
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = hiltViewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val streamConfigDraft by viewModel.streamConfigDraft.collectAsStateWithLifecycle()
            val streamStatus by viewModel.streamStatus.collectAsStateWithLifecycle()
            val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
            val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
            val credentialsSavedMessage by viewModel.credentialsSavedMessage.collectAsStateWithLifecycle()
            val connectionTestMessage by viewModel.connectionTestMessage.collectAsStateWithLifecycle()
            val connectionTestRunning by viewModel.connectionTestRunning.collectAsStateWithLifecycle()

            // Connect needs mic (+ notifications on Android 13+). Music storage is separate.
            val connectPermissions = remember {
                buildList {
                    add(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            var pendingConnect by remember { mutableStateOf(false) }
            var pendingMicEnable by remember { mutableStateOf(false) }
            var pendingInviteGuest by remember { mutableStateOf(false) }
            val connectPermissionState = rememberMultiplePermissionsState(connectPermissions) { results ->
                val micOk = results[Manifest.permission.RECORD_AUDIO] == true || hasMicPermission()
                when {
                    pendingConnect -> {
                        pendingConnect = false
                        if (micOk) {
                            viewModel.connect()
                        } else {
                            Toast.makeText(
                                this@MainActivity,
                                "Microphone permission is required to Connect",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    pendingInviteGuest -> {
                        pendingInviteGuest = false
                        if (micOk) {
                            viewModel.inviteGuest()
                        } else {
                            Toast.makeText(
                                this@MainActivity,
                                "Microphone permission is required for Guest Call",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    pendingMicEnable -> {
                        pendingMicEnable = false
                        if (micOk) {
                            val current = viewModel.settings.value.micSettings
                            viewModel.updateMicSettings(
                                current.copy(enabled = true, muted = false, pushToTalk = false)
                            )
                        } else {
                            Toast.makeText(
                                this@MainActivity,
                                "Microphone permission is required for Mic On",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
            val navController = rememberNavController()
            val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
            val musicBrowserUi by viewModel.musicBrowserUi.collectAsStateWithLifecycle()
            val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
            val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()
            val guestCallState by viewModel.guestCallState.collectAsStateWithLifecycle()
            val topLevel = PageMotion.TABS
            // Read only while drawing, so the 20+ level updates a second never rebuild a screen.
            val meterState = viewModel.meterLevels.collectAsStateWithLifecycle()
            val meters = remember(meterState) { { meterState.value } }
            var showPlayer by remember { mutableStateOf(false) }

            fun goTab(route: String) {
                navController.navigate(route) {
                    popUpTo("home") { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            // On air, Back on the Live page must only hide the app, like Home does: finish() destroys the
            // player and ends the guest call. (Other pages: the NavHost steps back by itself.)
            BackHandler(enabled = currentRoute == null || currentRoute == "home") {
                if (viewModel.isSessionBusy()) moveTaskToBack(true) else finish()
            }

            val connectWithPermissions: () -> Unit = remember(viewModel, connectPermissionState) {
                {
                    val needsMic = !hasMicPermission()
                    val needsNotification =
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()
                    if (needsMic || needsNotification) {
                        pendingConnect = true
                        connectPermissionState.launchMultiplePermissionRequest()
                    } else {
                        viewModel.connect()
                    }
                }
            }

            val photoScope = rememberCoroutineScope()
            val studioActions = remember(viewModel, connectPermissionState) {
                StudioActions(
                    onMicSettingsChange = { next ->
                        if (next.enabled && !hasMicPermission()) {
                            pendingMicEnable = true
                            connectPermissionState.launchMultiplePermissionRequest()
                        } else {
                            viewModel.updateMicSettings(next)
                        }
                    },
                    onMicGainLive = viewModel::setMicGainLive,
                    onMicGainFinished = viewModel::commitMicGain,
                    onMusicSettingsChange = viewModel::updateMusicSettings,
                    onMusicVolumeLive = viewModel::setMusicVolumeLive,
                    onMixerLevelsChange = viewModel::updateMixerLevels,
                    onTogglePlayPause = viewModel::toggleMusicPlayback,
                    onNext = viewModel::nextTrack,
                    onPrevious = viewModel::previousTrack,
                    onSeek = viewModel::seekMusic,
                    onConnect = connectWithPermissions,
                    onDisconnect = viewModel::disconnect,
                    onToggleRecording = viewModel::toggleRecording,
                    onInviteGuest = {
                        if (!hasMicPermission()) {
                            pendingInviteGuest = true
                            connectPermissionState.launchMultiplePermissionRequest()
                        } else {
                            viewModel.inviteGuest()
                        }
                    },
                    onShareInvite = {
                        val url = viewModel.guestCallState.value.inviteUrl
                        if (url.isNotBlank()) {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Join my FCZCaster guest call: $url")
                            }
                            startActivity(Intent.createChooser(share, "Share guest invite"))
                        }
                    },
                    onMuteAllGuests = viewModel::toggleGuestMute,
                    onMuteHostToGuest = viewModel::toggleHostMuteToGuest,
                    onEndGuestCall = viewModel::endGuestCall,
                    onGuestVolume = viewModel::setGuestVolume,
                    onGuestMuted = viewModel::setGuestParticipantMuted,
                    onRemoveGuest = viewModel::removeGuest,
                    onPlayUpNext = { offset ->
                        val lib = viewModel.libraryState.value
                        val index = lib.currentQueueIndex + 1 + offset
                        val playlistId = lib.activePlaylistId
                        if (playlistId != null) viewModel.playPlaylist(playlistId, null, index)
                        else if (index in lib.queue.indices) viewModel.playTracksInOrder(lib.queue, index)
                    }
                )
            }

            FCZCasterTheme(
                themeMode = settings.themeMode, accentColor = settings.accentColor,
                lightTint = settings.lightTint, animations = settings.animations
            ) {
                val fcz = LocalFcz.current
                // Every phone gets the same layout as the approved design: 392 units wide, scaled to fit.
                val baseDensity = LocalDensity.current
                val screenWidthDp = LocalConfiguration.current.screenWidthDp
                val compactDensity = remember(baseDensity, screenWidthDp) {
                    val k = if (screenWidthDp in 300..480) screenWidthDp / 392f else 1f
                    Density(baseDensity.density * k, baseDensity.fontScale)
                }
                CompositionLocalProvider(LocalDensity provides compactDensity) {
                    val backdrop = rememberFczBackdrop()
                    val reveal = rememberFczThemeReveal(backdrop.layer)
                    val pageMotion = remember { PageMotion() }
                    val onTab = currentRoute == null || currentRoute in topLevel
                    val gestureBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    // The footer sinks out of sight on setup pages and springs back on the tabs.
                    val footer = fczSpringTo(if (onTab) 1f else 0f, damping = 0.68f, stiffness = 260f, label = "footer")
                    val footerShown by remember { derivedStateOf { footer.value > 0.01f } }
                    val miniShown = playbackState.title.isNotBlank() && !(currentRoute == "library" && musicBrowserUi.selectMode)
                    val mini = fczSpringTo(if (miniShown && onTab && currentRoute != null && currentRoute != "home") 1f else 0f,
                        damping = 0.66f, stiffness = 210f, label = "mini")
                    val miniVisible by remember { derivedStateOf { mini.value > 0.01f } }
                    CompositionLocalProvider(
                        LocalFczReveal provides reveal
                    ) {
                    Box(Modifier.fillMaxSize().background(fcz.bg2).fczRevealOverlay(reveal)) {
                        Box(Modifier.fillMaxSize().nestedScroll(backdrop.scrollWatcher).fczBackdropSource(backdrop)) {
                            NavHost(
                                navController = navController,
                                startDestination = "home",
                                modifier = Modifier.fillMaxSize(),
                                // The 3D page moves live in FczPageFrame; here we only note where we go.
                                enterTransition = {
                                    pageMotion.decide(initialState.destination.route, targetState.destination.route)
                                    EnterTransition.None
                                },
                                exitTransition = { ExitTransition.None },
                                popEnterTransition = {
                                    pageMotion.decide(initialState.destination.route, targetState.destination.route)
                                    EnterTransition.None
                                },
                                popExitTransition = { ExitTransition.None }
                            ) {
                                // Room for the floating footer on tabs, just the gesture bar on setup pages.
                                fun page(route: String, content: @Composable () -> Unit) = composable(route) {
                                    CompositionLocalProvider(
                                        LocalFczNavSpace provides when {
                                            route == "home" -> gestureBar + 88.dp
                                            route in topLevel -> gestureBar + if (miniShown) 148.dp else 88.dp
                                            else -> gestureBar + 14.dp
                                        }
                                    ) { FczPageFrame(pageMotion, content) }
                                }
                                page("home") {
                                    val activeProfile = settings.serverProfiles.firstOrNull { it.id == settings.activeProfileId }
                                    StudioScreen(
                                        state = DashboardUiState(
                                            streamStatus = streamStatus,
                                            connectionStatus = connectionStatus,
                                            micSettings = settings.micSettings,
                                            musicSettings = settings.musicSettings,
                                            playbackState = playbackState,
                                            upcomingTracks = libraryState.upcomingTracks.map { it.title },
                                            recordingState = recordingState,
                                            guestCall = guestCallState,
                                            mixerLevels = settings.mixerLevels,
                                            streamConfig = settings.streamConfig,
                                            profileName = activeProfile?.name.orEmpty(),
                                            currentTrackUri = libraryState.currentTrack?.uri.orEmpty(),
                                            upNext = libraryState.upcomingTracks.take(3),
                                            presenterName = settings.presenterName.trim(),
                                            presenterPhotoPath = settings.presenterPhotoPath,
                                            appVersion = BuildConfig.VERSION_NAME.replace("-debug", "", ignoreCase = true)
                                        ),
                                        actions = studioActions,
                                        meters = meters,
                                        onOpenPlayer = { showPlayer = true }
                                    )
                                }
                                page("library") {
                                    // Back first closes what is open inside the Library, then leaves it.
                                    BackHandler(
                                        enabled = musicBrowserUi.showAddToPlaylistDialog || musicBrowserUi.openPlaylistId != null ||
                                            musicBrowserUi.selectMode
                                    ) {
                                        viewModel.updateMusicBrowserUi {
                                            when {
                                                it.showAddToPlaylistDialog -> it.copy(showAddToPlaylistDialog = false)
                                                it.openPlaylistId != null ->
                                                    it.copy(openPlaylistId = null, selectMode = false, selectedKeys = emptySet())
                                                else -> it.copy(selectMode = false, selectedKeys = emptySet())
                                            }
                                        }
                                    }
                                    MusicLibraryScreen(
                                        state = libraryState,
                                        isPlaying = playbackState.isPlaying,
                                        browser = musicBrowserUi,
                                        onBrowserChange = viewModel::setMusicBrowserUi,
                                        onTrackClick = viewModel::queueTrack,
                                        onPlayTracksInOrder = viewModel::playTracksInOrder,
                                        onRemoveTrack = viewModel::removeTrack,
                                        onRemoveAllTracks = viewModel::removeAllTracks,
                                        onCreatePlaylist = viewModel::createPlaylist,
                                        onDeletePlaylist = viewModel::deletePlaylist,
                                        onPlayPlaylist = { id, track, index -> viewModel.playPlaylist(id, track, index) },
                                        onAddTracksToPlaylist = viewModel::updatePlaylistTracks,
                                        onAddTracksToExistingPlaylist = viewModel::addTracksToPlaylist,
                                        modifier = Modifier.fillMaxSize(),
                                        onReorderLibrary = viewModel::reorderLibrary,
                                        onAddSongs = { pickSongs { viewModel.addSongs(it) } }
                                    )
                                }
                                composable("music") {
                                    LaunchedEffect(Unit) { goTab("library") }
                                }
                                page("mixer") {
                                    val g = guestCallState
                                    val guestActive = g.phase == GuestCallPhase.CONNECTED || g.phase == GuestCallPhase.WAITING
                                    MixerScreen(
                                        levels = settings.mixerLevels,
                                        meters = meters,
                                        duckMusicWhenSpeaking = settings.micSettings.duckMusicWhenSpeaking,
                                        onLevelsChange = viewModel::updateMixerLevels,
                                        onDuckMusicChange = { enabled ->
                                            viewModel.updateMicSettings(settings.micSettings.copy(duckMusicWhenSpeaking = enabled))
                                        },
                                        micEnabled = settings.micSettings.enabled,
                                        micSourceMode = settings.micSettings.sourceMode,
                                        highPassHz = settings.micSettings.highPassHz,
                                        onMicSourceModeChange = { mode ->
                                            viewModel.updateMicSettings(settings.micSettings.copy(sourceMode = mode))
                                        },
                                        onHighPassChange = { hz ->
                                            viewModel.updateMicSettings(settings.micSettings.copy(highPassHz = hz))
                                        },
                                        guestVolume = g.guestVolume,
                                        guestMuted = g.guestMuted,
                                        guestLevel = g.guestLevel,
                                        guestActive = guestActive,
                                        guestCountLabel = if (g.phase == GuestCallPhase.CONNECTED) "${g.guestCount}/${g.maxGuests}" else "WAIT",
                                        onGuestVolume = viewModel::setGuestVolume,
                                        onGuestMuteToggle = viewModel::toggleGuestMute,
                                        live = connectionStatus == ConnectionStatus.LIVE,
                                        isRecording = recordingState.isRecording,
                                        recordShows = settings.streamConfig.showRecordingEnabled,
                                        onRecordShowsChange = { on ->
                                            val cur = viewModel.settings.value
                                            viewModel.saveSettings(cur.copy(streamConfig = cur.streamConfig.copy(showRecordingEnabled = on)))
                                        }
                                    )
                                }
                                page("setup") {
                                    SetupScreen(
                                        settings = settings,
                                        versionName = BuildConfig.VERSION_NAME.replace("-debug", "", ignoreCase = true),
                                        lastTestMessage = connectionTestMessage,
                                        onOpen = { route -> navController.navigate(route) { launchSingleTop = true } },
                                        onPickPresenterPhoto = {
                                            pickPresenterPhoto { uri ->
                                                photoScope.launch(Dispatchers.IO) {
                                                    val path = savePresenterPhoto(uri)
                                                    if (path != null) {
                                                        viewModel.saveSettings(viewModel.settings.value.copy(presenterPhotoPath = path))
                                                    } else {
                                                        runOnUiThread {
                                                            Toast.makeText(this@MainActivity, "Couldn't use that photo", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        onPresenterNameChange = { name ->
                                            viewModel.saveSettings(viewModel.settings.value.copy(presenterName = name))
                                        },
                                        live = connectionStatus == ConnectionStatus.LIVE
                                    )
                                }
                                page("connection") {
                                    LaunchedEffect(Unit) { viewModel.reloadStreamConfigFromSettings() }
                                    var guestUrlDraft by remember(settings.guestCallApiBaseUrl) {
                                        mutableStateOf(settings.guestCallApiBaseUrl)
                                    }
                                    ConnectionScreen(
                                        streamConfig = streamConfigDraft,
                                        savedMessage = credentialsSavedMessage,
                                        onConfigChange = viewModel::updateStreamConfigDraft,
                                        onTestConnection = viewModel::testConnection,
                                        testRunning = connectionTestRunning,
                                        testMessage = connectionTestMessage,
                                        guestCallApiBaseUrl = guestUrlDraft,
                                        onGuestCallApiBaseUrlChange = { guestUrlDraft = it },
                                        profiles = settings.serverProfiles,
                                        activeProfileId = settings.activeProfileId,
                                        onSelectProfile = viewModel::selectServerProfile,
                                        onAddProfile = viewModel::addServerProfile,
                                        onDeleteProfile = viewModel::deleteServerProfile,
                                        onSaveProfile = { name ->
                                            viewModel.saveServerProfile(name, guestUrlDraft) { saved ->
                                                Toast.makeText(this@MainActivity, "Saved: $saved", Toast.LENGTH_SHORT).show()
                                                // Only close this page: a double tap must not close Setup too.
                                                if (navController.currentDestination?.route == "connection") navController.popBackStack()
                                            }
                                        },
                                        locked = connectionStatus != ConnectionStatus.OFFLINE,
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                page("settings") {
                                    SettingsScreen(
                                        settings = settings,
                                        onSettingsChange = viewModel::saveSettings,
                                        onBack = { navController.popBackStack() },
                                        onSelectRecordingFolder = {
                                            pickRecordingFolder { uri ->
                                                val cur = viewModel.settings.value
                                                viewModel.saveSettings(
                                                    cur.copy(streamConfig = cur.streamConfig.copy(showRecordingFolderUri = uri))
                                                )
                                            }
                                        },
                                        locked = connectionStatus != ConnectionStatus.OFFLINE
                                    )
                                }
                                page("theme") {
                                    ThemeScreen(
                                        settings = settings,
                                        onSettingsChange = viewModel::saveSettings,
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                page("help") {
                                    HelpScreen(onBack = { navController.popBackStack() })
                                }
                                page("about") {
                                    AboutScreen(onBack = { navController.popBackStack() })
                                }
                            }
                        }
                        if (miniVisible) {
                            FczMiniPlayer(
                                title = playbackState.title,
                                artist = playbackState.artist,
                                uri = libraryState.currentTrack?.uri.orEmpty(),
                                albumArtUri = playbackState.albumArtUri,
                                fraction = if (playbackState.durationMs > 0) playbackState.positionMs.toFloat() / playbackState.durationMs else 0f,
                                isPlaying = playbackState.isPlaying,
                                isLive = false,
                                onTogglePlayPause = viewModel::toggleMusicPlayback,
                                onOpen = { showPlayer = true },
                                modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp)
                                    .graphicsLayer { translationY = (1f - mini.value) * (210.dp + gestureBar).toPx() }
                                    .padding(start = 14.dp, end = 14.dp, bottom = gestureBar + 88.dp)
                            )
                        }
                        if (footerShown) {
                            FczBottomNav(
                                selected = when (currentRoute) {
                                    "library" -> FczTab.LIBRARY
                                    "mixer" -> FczTab.MIXER
                                    "setup" -> FczTab.SETUP
                                    "home", null -> FczTab.LIVE
                                    else -> FczTab.SETUP
                                },
                                onSelect = { tab ->
                                    goTab(
                                        when (tab) {
                                            FczTab.LIVE -> "home"
                                            FczTab.LIBRARY -> "library"
                                            FczTab.MIXER -> "mixer"
                                            FczTab.SETUP -> "setup"
                                        }
                                    )
                                },
                                backdrop = backdrop,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .widthIn(max = 480.dp)
                                    .graphicsLayer { translationY = (1f - footer.value) * (110.dp + gestureBar).toPx() }
                                    .padding(start = 14.dp, end = 14.dp, bottom = gestureBar + 10.dp),
                                air = connectionStatus,
                                onGoLive = studioActions.onConnect,
                                onEnd = studioActions.onDisconnect
                            )
                        }
                    }
                    if (showPlayer) {
                        FczPlayerSheet(
                            playback = playbackState,
                            music = settings.musicSettings,
                            queue = libraryState.queue,
                            queueIndex = libraryState.currentQueueIndex,
                            currentUri = libraryState.currentTrack?.uri.orEmpty(),
                            actions = studioActions,
                            onOpenLibrary = { showPlayer = false; goTab("library") },
                            onDismiss = { showPlayer = false }
                        )
                    }
                    }
                }
            }
        }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
}
