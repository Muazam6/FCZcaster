package com.fczcaster

import android.content.pm.PackageManager
import android.content.Intent
import android.Manifest
import android.widget.Toast
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import com.fczcaster.feature.dashboard.components.OnAirBadge
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fczcaster.R
import com.fczcaster.core.model.AudioMeterLevels
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.GuestCallPhase
import com.fczcaster.feature.dashboard.StudioActions
import com.fczcaster.feature.dashboard.StudioScreen
import com.fczcaster.feature.dashboard.components.FczBottomNav
import com.fczcaster.feature.dashboard.components.FczTab
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.ui.screens.SetupScreen
import com.fczcaster.feature.dashboard.DashboardUiState
import com.fczcaster.feature.mixer.MixerScreen
import com.fczcaster.feature.music.MusicLibraryScreen
import com.fczcaster.feature.settings.ConnectionScreen
import com.fczcaster.feature.settings.SettingsScreen
import com.fczcaster.feature.settings.ThemeScreen
import com.fczcaster.ui.screens.AboutScreen
import com.fczcaster.ui.screens.HelpScreen
import com.fczcaster.feature.dashboard.components.TitaniumFlowDecoration
import com.fczcaster.feature.dashboard.components.TitaniumFlowStyle
import com.fczcaster.core.data.preferences.ThemeAppearanceCache
import com.fczcaster.core.domain.repository.SettingsRepository
import com.fczcaster.guestcall.GuestCallController
import com.fczcaster.ui.components.AppScreenContainer
import com.fczcaster.ui.theme.FCZCasterTheme
import com.fczcaster.viewmodel.MainViewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var guestCallController: GuestCallController
    @Inject lateinit var settingsRepository: SettingsRepository

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val callback = folderUriCallback
        folderUriCallback = null
        if (uri == null) {
            Toast.makeText(this, "Folder not selected", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        }
        callback?.invoke(uri.toString()) ?: Toast.makeText(
            this,
            "Could not read folder — try again",
            Toast.LENGTH_SHORT
        ).show()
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
        file.outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
        if (out !== square) out.recycle()
        if (square !== src) square.recycle()
        src.recycle()
        file.absolutePath
    } catch (e: Exception) {
        null
    }

    private var folderUriCallback: ((String) -> Unit)? = null
    private var recordingFolderCallback: ((String) -> Unit)? = null

    fun pickMusicFolder(onUri: (String) -> Unit) {
        folderUriCallback = onUri
        window.decorView.post {
            try {
                folderPicker.launch(null)
            } catch (e: Exception) {
                folderUriCallback = null
                Toast.makeText(
                    this,
                    "Could not open folder picker on this device",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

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
                    loaded.accentColor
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
            val musicPermissions = remember {
                buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.READ_MEDIA_AUDIO)
                    } else {
                        add(Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                }
            }
            var pendingConnect by remember { mutableStateOf(false) }
            var pendingMicEnable by remember { mutableStateOf(false) }
            var pendingInviteGuest by remember { mutableStateOf(false) }
            var pendingMusicScan by remember { mutableStateOf(false) }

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
            val musicPermissionState = rememberMultiplePermissionsState(musicPermissions) { results ->
                val storageOk = results.values.any { it } || hasStoragePermission()
                if (pendingMusicScan) {
                    pendingMusicScan = false
                    if (storageOk) {
                        // Scan must always target a selected folder — never the whole phone.
                        if (libraryState.musicFolderUri.isNullOrBlank()) {
                            pickMusicFolder { viewModel.scanMusic(it) }
                        } else {
                            viewModel.scanMusic("")
                        }
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Music / storage permission is required to scan songs",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            val navController = rememberNavController()
            val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
            val musicBrowserUi by viewModel.musicBrowserUi.collectAsStateWithLifecycle()
            val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
            val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()
            val guestCallState by viewModel.guestCallState.collectAsStateWithLifecycle()
            val topLevel = setOf("home", "library", "mixer", "setup")

            fun goTab(route: String) {
                navController.navigate(route) {
                    popUpTo("home") { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            BackHandler {
                when {
                    currentRoute == "library" && musicBrowserUi.showAddToPlaylistDialog -> {
                        viewModel.updateMusicBrowserUi { it.copy(showAddToPlaylistDialog = false) }
                    }
                    currentRoute == "library" && musicBrowserUi.openPlaylistId != null -> {
                        viewModel.updateMusicBrowserUi {
                            it.copy(openPlaylistId = null, selectMode = false, selectedKeys = emptySet())
                        }
                    }
                    currentRoute == "library" && musicBrowserUi.selectMode -> {
                        viewModel.updateMusicBrowserUi { it.copy(selectMode = false, selectedKeys = emptySet()) }
                    }
                    currentRoute != null && currentRoute !in topLevel -> navController.popBackStack()
                    currentRoute != null && currentRoute != "home" -> goTab("home")
                    else -> finish()
                }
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

            FCZCasterTheme(themeMode = settings.themeMode, accentColor = settings.accentColor) {
                val fcz = fczColorsForTheme()
                // Compact UI: draw everything ~8% smaller on phones so screens don't feel zoomed in.
                val baseDensity = LocalDensity.current
                val screenWidthDp = LocalConfiguration.current.screenWidthDp
                val compactDensity = remember(baseDensity, screenWidthDp) {
                    val k = if (screenWidthDp <= 480) 0.92f else 1f
                    Density(baseDensity.density * k, baseDensity.fontScale)
                }
                CompositionLocalProvider(LocalDensity provides compactDensity) {
                Scaffold(
                        containerColor = fcz.bg,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            if (currentRoute == null || currentRoute in topLevel) {
                                CompositionLocalProvider(LocalFcz provides fcz) {
                                    FczBottomNav(
                                        selected = when (currentRoute) {
                                            "library" -> FczTab.LIBRARY
                                            "mixer" -> FczTab.MIXER
                                            "setup" -> FczTab.SETUP
                                            else -> FczTab.LIVE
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
                                        liveDot = connectionStatus == ConnectionStatus.LIVE,
                                        air = connectionStatus,
                                        onGoLive = studioActions.onConnect,
                                        onEnd = studioActions.onDisconnect
                                    )
                                }
                            }
                        }
                    ) { padding ->
                        AppScreenContainer(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                                .windowInsetsPadding(WindowInsets.statusBars)
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = "home",
                                modifier = Modifier.fillMaxSize()
                            ) {
                                composable("home") {
                                    val meters by viewModel.meterLevels.collectAsStateWithLifecycle()
                                    val activeProfile = settings.serverProfiles.firstOrNull { it.id == settings.activeProfileId }
                                    StudioScreen(
                                        state = DashboardUiState(
                                            streamStatus = streamStatus,
                                            connectionStatus = connectionStatus,
                                            micSettings = settings.micSettings,
                                            musicSettings = settings.musicSettings,
                                            meterLevels = meters,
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
                                        actions = studioActions
                                    )
                                }
                                composable("library") {
                                    val scanWithPermissions = {
                                        if (!hasStoragePermission()) {
                                            pendingMusicScan = true
                                            musicPermissionState.launchMultiplePermissionRequest()
                                        } else if (libraryState.musicFolderUri.isNullOrBlank()) {
                                            // Scan must always target a selected folder — never the whole phone.
                                            pickMusicFolder { viewModel.scanMusic(it) }
                                        } else {
                                            viewModel.scanMusic("")
                                        }
                                    }
                                    MusicLibraryScreen(
                                        state = libraryState,
                                        isPlaying = playbackState.isPlaying,
                                        browser = musicBrowserUi,
                                        onBrowserChange = viewModel::setMusicBrowserUi,
                                        onScanDevice = scanWithPermissions,
                                        onSelectFolder = { pickMusicFolder { viewModel.scanMusic(it) } },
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
                                        nowPlayingTitle = playbackState.title,
                                        nowPlayingFraction = if (playbackState.durationMs > 0) {
                                            playbackState.positionMs.toFloat() / playbackState.durationMs
                                        } else 0f,
                                        isLive = connectionStatus == ConnectionStatus.LIVE,
                                        onTogglePlayPause = viewModel::toggleMusicPlayback,
                                        onReorderLibrary = viewModel::reorderLibrary
                                    )
                                }
                                composable("music") {
                                    LaunchedEffect(Unit) { goTab("library") }
                                }
                                composable("mixer") {
                                    val meters by viewModel.meterLevels.collectAsStateWithLifecycle()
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
                                        onGuestMuteToggle = viewModel::toggleGuestMute
                                    )
                                }
                                composable("setup") {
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
                                        }
                                    )
                                }
                                composable("connection") {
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
                                        onSaveProfile = { name -> viewModel.saveServerProfile(name, guestUrlDraft) },
                                        locked = connectionStatus != ConnectionStatus.OFFLINE,
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("settings") {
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
                                composable("theme") {
                                    ThemeScreen(
                                        settings = settings,
                                        onSettingsChange = viewModel::saveSettings,
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("help") {
                                    HelpScreen(onBack = { navController.popBackStack() })
                                }
                                composable("about") {
                                    AboutScreen(onBack = { navController.popBackStack() })
                                }
                            }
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

    private fun hasStoragePermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
}
