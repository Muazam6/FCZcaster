package com.fczcaster.feature.dashboard

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.GuestCallPhase
import com.fczcaster.core.model.GuestParticipant
import com.fczcaster.core.model.RepeatMode
import com.fczcaster.core.model.ServerType
import com.fczcaster.feature.dashboard.components.FczAlbumArt
import com.fczcaster.feature.dashboard.components.FczAvatar
import com.fczcaster.feature.dashboard.components.FczButton
import com.fczcaster.feature.dashboard.components.FczButtonStyle
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczChip
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczDisplayChip
import com.fczcaster.feature.dashboard.components.FczDisplayMeter
import com.fczcaster.feature.dashboard.components.FczFaderH
import com.fczcaster.feature.dashboard.components.FczHairline
import com.fczcaster.feature.dashboard.components.FczIconButton
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczLogoMark
import com.fczcaster.feature.dashboard.components.FczPakistanFlag
import com.fczcaster.feature.dashboard.components.FczSeekBar
import com.fczcaster.feature.dashboard.components.FczMiniMeter
import com.fczcaster.feature.dashboard.components.FczSlideKind
import com.fczcaster.feature.dashboard.components.FczSlideToConfirm
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczClock
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczGainDb
import com.fczcaster.feature.dashboard.components.fczMinSec
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow

/** 0..1 perceptual level (Agora guest volume) → linear amplitude for the dB meters. */
private fun fracToLinear(f: Float): Float = if (f <= 0.001f) 0f else 10f.pow((f * 60f - 60f) / 20f)

/**
 * LIVE tab — the studio. Fixed transport at the bottom, everything above scrolls on short phones.
 * Matches the "Studio · Ready / On air" canvas artboards.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(state: DashboardUiState, actions: StudioActions, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        var showGuestSheet by remember { mutableStateOf(false) }

        Column(modifier.fillMaxSize().background(c.bg)) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioHeader(state)
                studioAlert(state)?.let { (text, critical) -> AlertLine(text, critical) }
                HeroDisplay(state)
                NowPlayingCard(state, actions)
                // Short phones: skip Up next so the channel strips stay on screen.
                if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 720) {
                    UpNextList(state, actions)
                }
                ChannelGrid(state, actions, onOpenGuests = { showGuestSheet = true })
                Spacer(Modifier.height(6.dp))
            }
        }

        if (showGuestSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showGuestSheet = false },
                sheetState = sheetState,
                containerColor = c.card,
                dragHandle = {
                    Box(Modifier.padding(top = 10.dp, bottom = 4.dp).size(width = 40.dp, height = 5.dp)
                        .clip(RoundedCornerShape(3.dp)).background(c.keyBorder))
                }
            ) {
                GuestCallSheet(state, actions, onClose = { showGuestSheet = false })
            }
        }
    }
}

// ------------------------------------------------------------------ header & alerts

@Composable
private fun BroadcastMark(size: Int = 20, color: Color) {
    Canvas(Modifier.size(size.dp)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val sw = this.size.width * 0.09f
        drawCircle(color, radius = this.size.width * 0.11f, center = Offset(cx, cy))
        listOf(0.30f, 0.46f).forEach { r ->
            val rad = this.size.width * r
            drawArc(color, 135f, 90f, false, topLeft = Offset(cx - rad, cy - rad),
                size = androidx.compose.ui.geometry.Size(rad * 2, rad * 2), style = Stroke(sw, cap = StrokeCap.Round))
            drawArc(color, -45f, 90f, false, topLeft = Offset(cx - rad, cy - rad),
                size = androidx.compose.ui.geometry.Size(rad * 2, rad * 2), style = Stroke(sw, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun StudioHeader(state: DashboardUiState) {
    val c = LocalFcz.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FczLogoMark(height = 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("FCZcaster", style = FczType.heading(19.sp), color = c.ink)
                FczPakistanFlag(width = 16.dp)
            }
            Text((if (state.appVersion.isNotBlank()) "v${state.appVersion} · " else "") + "Studio" +
                    if (state.profileName.isNotBlank()) " · ${state.profileName}" else "",
                style = FczType.body(10.sp, FontWeight.Medium), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AirPill(state.connectionStatus)
    }
}

@Composable
private fun AirPill(status: ConnectionStatus) {
    val c = LocalFcz.current
    val shape = RoundedCornerShape(8.dp)
    val (bg, fg, border) = when (status) {
        ConnectionStatus.LIVE -> Triple(c.red, Color.White, c.red)
        ConnectionStatus.CONNECTING -> Triple(c.amberSoft, c.amberText, c.amber)
        ConnectionStatus.OFFLINE -> Triple(Color.Transparent, c.muted, c.keyBorder)
    }
    Row(
        Modifier.height(26.dp).clip(shape).background(bg).border(1.5.dp, border, shape).padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(
            when (status) {
                ConnectionStatus.LIVE -> Color.White
                ConnectionStatus.CONNECTING -> c.amber
                ConnectionStatus.OFFLINE -> c.keyBorder
            }
        ))
        Text(
            when (status) {
                ConnectionStatus.LIVE -> "ON AIR"
                ConnectionStatus.CONNECTING -> "LINKING"
                ConnectionStatus.OFFLINE -> "OFF AIR"
            },
            style = FczType.label(12.sp, 1.2.sp), color = fg
        )
    }
}

private fun studioAlert(state: DashboardUiState): Pair<String, Boolean>? {
    val m = state.meterLevels
    val err = state.streamStatus.errorMessage
    return when {
        m.micSilencedByOs -> "Mic taken by a phone call or another app — no voice on air" to true
        !err.isNullOrBlank() -> err.orEmpty() to (state.connectionStatus != ConnectionStatus.CONNECTING)
        m.limiterGainReductionDb > 6f -> "Limiter working hard (−%.1f dB) — lower mic or music".format(m.limiterGainReductionDb) to false
        else -> null
    }
}

@Composable
private fun AlertLine(text: String, critical: Boolean) {
    val c = LocalFcz.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (critical) c.redSoft else c.amberSoft)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (critical) c.red else c.amber))
        Text(text, style = FczType.body(12.sp, FontWeight.Medium), color = if (critical) c.redText else c.amberText)
    }
}

// ------------------------------------------------------------------ hero display

private data class DeviceStatus(val battery: Int, val network: String)

private fun readDeviceStatus(context: Context): DeviceStatus {
    val battery = try {
        context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
    } catch (_: Exception) {
        -1
    }
    val network = try {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        when {
            caps == null -> "NO NET"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "LTE"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH"
            else -> "NET"
        }
    } catch (_: Exception) {
        "—"
    }
    return DeviceStatus(battery, network)
}

@Composable
private fun HeroDisplay(state: DashboardUiState) {
    val c = LocalFcz.current
    val context = LocalContext.current
    var device by remember { mutableStateOf(readDeviceStatus(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000L)
            device = readDeviceStatus(context)
        }
    }
    val cfg = state.streamConfig
    val s = state.streamStatus
    val m = state.meterLevels
    val live = state.connectionStatus == ConnectionStatus.LIVE
    val connecting = state.connectionStatus == ConnectionStatus.CONNECTING
    val rec = state.recordingState
    val mount = when {
        cfg.host.isBlank() -> "NO SERVER"
        cfg.serverType == ServerType.ICECAST -> cfg.mountPoint + " · ICE"
        else -> "SID ${cfg.shoutcastStreamId} · SC2"
    }
    val sr = if (cfg.sampleRate.hz % 1000 == 0) "${cfg.sampleRate.hz / 1000}" else "%.1f".format(cfg.sampleRate.hz / 1000f)

    FczDisplay(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        radius = 14.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FczAvatar(state.presenterPhotoPath, state.presenterName, size = 50.dp,
                ring = if (live) c.redDisplay else if (connecting) c.amber else c.displayChip)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    state.presenterName.ifBlank { "Your RJ name" },
                    style = FczType.heading(20.sp),
                    color = if (state.presenterName.isBlank()) c.displayDim else c.displayInk,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (live) Box(Modifier.size(6.dp).clip(CircleShape).background(c.redDisplay))
                    Text(
                        when {
                            live -> "ON AIR"
                            connecting -> "CONNECTING…"
                            state.presenterName.isBlank() -> "SET NAME & PHOTO IN SETUP"
                            else -> "READY TO BROADCAST"
                        },
                        style = FczType.label(11.sp, 1.4.sp),
                        color = when {
                            live -> Color(0xFFFF6A5F)
                            connecting -> c.amber
                            else -> c.displayDim
                        },
                        maxLines = 1
                    )
                    if (rec.isRecording) {
                        Text("· REC ${fczClock(rec.elapsedMs)}", style = FczType.label(11.sp, 1.2.sp), color = Color(0xFFFF6A5F), maxLines = 1)
                    }
                }
            }
            Text(mount, style = FczType.num(10.sp), color = c.displayCyan, maxLines = 1)
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.displayLine))
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (live) fczClock(s.uptimeMillis) else "00:00:00",
                style = FczType.num(30.sp, FontWeight.Medium).copy(letterSpacing = (-0.5).sp),
                color = if (live) c.displayInk else c.displayFaint
            )
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (live) {
                    val buf = s.bufferHealthPercent.coerceIn(0, 100)
                    FczDisplayChip("↑ ${s.uploadKbps} kbps")
                    FczDisplayChip("BUF $buf%") {
                        Box(Modifier.size(width = 16.dp, height = 4.dp).clip(RoundedCornerShape(2.dp))
                            .background(if (buf < 50) c.redDisplay else if (buf < 80) c.amber else c.green))
                    }
                } else {
                    FczDisplayChip("${if (cfg.encoderType == AudioEncoderType.MP3) "MP3" else "AAC"} ${cfg.bitrate.kbps}k")
                    FczDisplayChip("$sr kHz · ${if (cfg.channels == AudioChannels.STEREO) "ST" else "MO"}")
                }
            }
        }
        Text(
            device.network + (if (device.battery >= 0) " · ${device.battery}%" else "") +
                (if (live) " · %.1f MB sent".format(s.bytesSent / 1_000_000f) else if (cfg.host.isNotBlank()) " · ${cfg.host}" else ""),
            style = FczType.num(9.sp),
            color = if (device.battery in 0..15) c.amber else c.displayDim,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (live && cfg.sendTrackMetadata && state.playbackState.title.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ICY", style = FczType.label(10.sp, 1.2.sp), color = c.displayCyan)
                val pb = state.playbackState
                Text(
                    if (pb.artist.isNotBlank()) "${pb.artist} - ${pb.title}" else pb.title,
                    style = FczType.num(10.sp), color = c.displayChipInk, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ------------------------------------------------------------------ now playing

private enum class PlayMode { OFF, ONE, ALL, SHUFFLE }

@Composable
private fun NowPlayingCard(state: DashboardUiState, actions: StudioActions) {
    val c = LocalFcz.current
    val pb = state.playbackState
    val music = state.musicSettings
    val mode = when {
        music.shuffle -> PlayMode.SHUFFLE
        music.repeatMode == RepeatMode.ONE -> PlayMode.ONE
        music.repeatMode == RepeatMode.ALL -> PlayMode.ALL
        else -> PlayMode.OFF
    }
    fun nextMode() {
        val next = when (mode) {
            PlayMode.OFF -> music.copy(repeatMode = RepeatMode.ONE, shuffle = false)
            PlayMode.ONE -> music.copy(repeatMode = RepeatMode.ALL, shuffle = false)
            PlayMode.ALL -> music.copy(repeatMode = RepeatMode.ALL, shuffle = true)
            PlayMode.SHUFFLE -> music.copy(repeatMode = RepeatMode.OFF, shuffle = false)
        }
        actions.onMusicSettingsChange(next)
    }
    FczCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val playingOverlay: (@Composable () -> Unit)? = if (pb.isPlaying) {
                { com.fczcaster.feature.dashboard.components.FczPlayingBars(color = Color.White) }
            } else {
                null
            }
            FczAlbumArt(state.currentTrackUri, pb.title, albumArtUri = pb.albumArtUri, size = 46.dp, radius = 10.dp,
                overlay = playingOverlay)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(pb.title.ifBlank { "No track loaded" }, style = FczType.body(14.sp, FontWeight.SemiBold), color = c.ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(pb.artist.ifBlank { "Pick music in the Library tab" }, style = FczType.body(11.sp), color = c.muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val modeOn = mode != PlayMode.OFF
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (modeOn) c.lit else Color.Transparent)
                    .clickable(role = Role.Button) { nextMode() }
                    .semantics {
                        contentDescription = when (mode) {
                            PlayMode.OFF -> "Repeat off"
                            PlayMode.ONE -> "Repeat this track"
                            PlayMode.ALL -> "Repeat all"
                            PlayMode.SHUFFLE -> "Shuffle"
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    when (mode) {
                        PlayMode.ONE -> Icons.Default.RepeatOne
                        PlayMode.SHUFFLE -> Icons.Default.Shuffle
                        else -> Icons.Default.Repeat
                    },
                    null,
                    tint = if (modeOn) c.displayCyan else c.faint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        FczSeekBar(pb.positionMs, pb.durationMs, actions.onSeek, Modifier.fillMaxWidth().padding(top = 2.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(fczMinSec(pb.positionMs), style = FczType.num(10.sp), color = c.muted, modifier = Modifier.width(44.dp))
            Spacer(Modifier.weight(1f))
            PlainIcon(Icons.Default.SkipPrevious, "Previous track", actions.onPrevious)
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(c.lit)
                    .clickable(role = Role.Button, onClick = actions.onTogglePlayPause)
                    .semantics { contentDescription = if (pb.isPlaying) "Pause" else "Play" },
                contentAlignment = Alignment.Center
            ) {
                Icon(if (pb.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = c.onLit,
                    modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(6.dp))
            PlainIcon(Icons.Default.SkipNext, "Next track", actions.onNext)
            Spacer(Modifier.weight(1f))
            Text(if (pb.durationMs > 0) fczMinSec(pb.durationMs) else "--:--", style = FczType.num(10.sp), color = c.muted,
                modifier = Modifier.width(44.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

@Composable
private fun UpNextList(state: DashboardUiState, actions: StudioActions) {
    val c = LocalFcz.current
    if (state.playbackState.title.isBlank()) return
    val shuffle = state.musicSettings.shuffle
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 2.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            FczLabel("Up next", Modifier.weight(1f))
            if (shuffle) Text("SHUFFLE · RANDOM ORDER", style = FczType.label(10.sp, 1.sp), color = c.cyanText)
        }
        if (shuffle || state.upNext.isEmpty()) {
            Text(
                if (shuffle) "Shuffle picks the next track at random." else "End of queue — add tracks from the Library.",
                style = FczType.body(11.sp), color = c.muted, modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
            )
            return@Column
        }
        FczCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
            state.upNext.forEachIndexed { i, t ->
                if (i > 0) FczHairline()
                Row(
                    Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button) { actions.onPlayUpNext(i) }
                        .semantics { contentDescription = "Play ${t.title} now" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("%d".format(i + 1), style = FczType.num(10.sp), color = c.faint, modifier = Modifier.width(12.dp))
                    FczAlbumArt(t.uri, t.title, albumArtUri = t.albumArtUri, size = 30.dp, radius = 6.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(t.title, style = FczType.body(12.sp, FontWeight.SemiBold), color = c.ink, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(t.artist.ifBlank { "Unknown artist" }, style = FczType.body(10.sp), color = c.muted, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    Text(com.fczcaster.feature.dashboard.components.fczDur(t.durationMs), style = FczType.num(10.sp), color = c.muted)
                    Icon(Icons.Default.PlayArrow, null, tint = c.faint, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun PlainIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    val c = LocalFcz.current
    Box(
        Modifier.size(width = 40.dp, height = 42.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = c.ink, modifier = Modifier.size(24.dp)) }
}

// ------------------------------------------------------------------ channels

private data class ChipLook(val text: String, val bg: Color, val fg: Color)

@Composable
private fun ChannelGrid(state: DashboardUiState, actions: StudioActions, onOpenGuests: () -> Unit) {
    val c = LocalFcz.current
    val m = state.meterLevels
    val mic = state.micSettings
    val music = state.musicSettings
    val lv = state.mixerLevels
    val g = state.guestCall
    val guestActive = g.phase == GuestCallPhase.CONNECTED || g.phase == GuestCallPhase.WAITING ||
        g.phase == GuestCallPhase.CREATING
    val gr = m.limiterGainReductionDb

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChannelCard(
                name = "MIC",
                chip = if (mic.enabled) ChipLook("LIVE", c.cyan, c.cyanInk) else ChipLook("OFF", c.segTrack, c.muted),
                level = if (mic.enabled && !lv.micMuted) m.micRms else 0f,
                value = mic.gain, maxValue = 2f,
                onLive = actions.onMicGainLive, onFinished = actions.onMicGainFinished,
                action = if (mic.enabled) "MIC OFF" else "MIC ON",
                actionStyle = if (mic.enabled) FczButtonStyle.LIT else FczButtonStyle.OUTLINE,
                onAction = { actions.onMicSettingsChange(mic.copy(enabled = !mic.enabled, muted = false, pushToTalk = false)) },
                modifier = Modifier.weight(1f)
            )
            ChannelCard(
                name = "MUSIC",
                chip = when {
                    music.muted -> ChipLook("MUTED", c.amberSoft, c.amberText)
                    m.musicDuckMultiplier < 0.95f -> ChipLook("DUCKED", c.amber, c.amberInk)
                    state.playbackState.isPlaying -> ChipLook("PLAY", c.segTrack, c.muted)
                    else -> ChipLook("PAUSE", c.segTrack, c.muted)
                },
                level = if (music.muted) 0f else m.musicRms,
                value = music.volume, maxValue = 1f,
                onLive = actions.onMusicVolumeLive,
                onFinished = { v -> actions.onMusicSettingsChange(music.copy(volume = v)) },
                action = if (music.muted) "UNMUTE" else "MUTE",
                actionStyle = if (music.muted) FczButtonStyle.AMBER else FczButtonStyle.OUTLINE,
                onAction = { actions.onMusicSettingsChange(music.copy(muted = !music.muted)) },
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChannelCard(
                name = "GUEST",
                chip = when (g.phase) {
                    GuestCallPhase.CONNECTED -> ChipLook("${g.guestCount} / ${g.maxGuests}", c.cyan, c.cyanInk)
                    GuestCallPhase.WAITING, GuestCallPhase.CREATING -> ChipLook("WAITING", c.amberSoft, c.amberText)
                    GuestCallPhase.ERROR -> ChipLook("ERROR", c.redSoft, c.redText)
                    else -> ChipLook("IDLE", c.segTrack, c.muted)
                },
                level = if (g.guestMuted) 0f else fracToLinear(g.guestLevel),
                value = g.guestVolume, maxValue = 2f,
                onLive = actions.onGuestVolume, onFinished = actions.onGuestVolume,
                faderEnabled = guestActive,
                action = if (guestActive) "ROOM" else "INVITE",
                actionStyle = if (guestActive) FczButtonStyle.LIT else FczButtonStyle.OUTLINE,
                onAction = {
                    if (!guestActive) actions.onInviteGuest()
                    onOpenGuests()
                },
                modifier = Modifier.weight(1f)
            )
            ChannelCard(
                name = "MASTER",
                chip = when {
                    m.clipping -> ChipLook("CLIP", c.red, Color.White)
                    gr > 0.3f -> ChipLook("GR -%.1f".format(gr), c.amberSoft, c.amberText)
                    lv.clipProtection -> ChipLook("LIM", c.segTrack, c.muted)
                    else -> ChipLook("NO LIM", c.segTrack, c.muted)
                },
                level = m.masterRms,
                value = lv.masterVolume, maxValue = 1.5f,
                onLive = { v -> actions.onMixerLevelsChange(lv.copy(masterVolume = v)) },
                onFinished = { v -> actions.onMixerLevelsChange(lv.copy(masterVolume = v)) },
                action = "LIMIT",
                actionStyle = if (lv.clipProtection) FczButtonStyle.LIT else FczButtonStyle.OUTLINE,
                onAction = { actions.onMixerLevelsChange(lv.copy(clipProtection = !lv.clipProtection)) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ChannelCard(
    name: String,
    chip: ChipLook,
    level: Float,
    value: Float,
    maxValue: Float,
    onLive: (Float) -> Unit,
    onFinished: (Float) -> Unit,
    action: String,
    actionStyle: FczButtonStyle,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    faderEnabled: Boolean = true
) {
    val c = LocalFcz.current
    FczCard(modifier, radius = 14.dp, padding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = FczType.label(15.sp, 0.6.sp), color = c.ink, modifier = Modifier.weight(1f))
            FczChip(chip.text, chip.bg, chip.fg)
        }
        Spacer(Modifier.height(8.dp))
        FczMiniMeter(level, Modifier.fillMaxWidth())
        Spacer(Modifier.height(4.dp))
        FczFaderH(value, maxValue, onLive, onFinished, Modifier.fillMaxWidth(), enabled = faderEnabled,
            contentDescription = "$name level")
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(fczGainDb(value), style = FczType.num(11.sp), color = c.ink, modifier = Modifier.weight(1f), maxLines = 1)
            FczButton(action, onAction, style = actionStyle, height = 28.dp, fontSize = 12.sp)
        }
    }
}

// ------------------------------------------------------------------ transport

@Composable
private fun TransportRow(state: DashboardUiState, actions: StudioActions, modifier: Modifier = Modifier) {
    val c = LocalFcz.current
    val rec = state.recordingState
    val cfg = state.streamConfig
    val shape = RoundedCornerShape(14.dp)
    Row(modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier
                .width(56.dp)
                .fillMaxHeight()
                .clip(shape)
                .background(if (rec.isRecording) c.redSoft else c.keyBg)
                .border(1.5.dp, if (rec.isRecording) c.red else c.keyBorder, shape)
                .clickable(role = Role.Button, onClick = actions.onToggleRecording)
                .semantics { contentDescription = if (rec.isRecording) "Stop recording" else "Start recording" },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
        ) {
            Box(
                Modifier.size(12.dp).clip(CircleShape)
                    .background(if (rec.isRecording) c.red else Color.Transparent)
                    .border(2.dp, c.red, CircleShape)
            )
            Text(
                if (rec.isRecording) fczMinSec(rec.elapsedMs) else "REC",
                style = if (rec.isRecording) FczType.num(10.sp) else FczType.label(12.sp, 1.2.sp),
                color = if (rec.isRecording) c.redText else c.ink
            )
        }
        // Go live / end now lives in the big centre button of the bottom bar.
        val live = state.connectionStatus == ConnectionStatus.LIVE
        val connecting = state.connectionStatus == ConnectionStatus.CONNECTING
        val info = RoundedCornerShape(14.dp)
        Column(
            Modifier.weight(1f).fillMaxHeight().clip(info)
                .background(if (live) c.redSoft else c.card)
                .border(1.dp, if (live) c.red.copy(alpha = 0.4f) else c.cardBorder, info)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Text(
                when {
                    live -> "ON AIR · ${fczClock(state.streamStatus.uptimeMillis)}"
                    connecting -> "CONNECTING…"
                    else -> "READY · TAP GO LIVE BELOW"
                },
                style = FczType.label(12.sp, 1.2.sp),
                color = when {
                    live -> c.redText
                    connecting -> c.amberText
                    else -> c.ink
                },
                maxLines = 1
            )
            Text(
                state.profileName.ifBlank { cfg.host.ifBlank { "No server set" } } +
                    " · ${if (cfg.encoderType == AudioEncoderType.MP3) "MP3" else "AAC"} ${cfg.bitrate.kbps}k",
                style = FczType.num(10.sp), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ------------------------------------------------------------------ guest call sheet

@Composable
private fun GuestCallSheet(state: DashboardUiState, actions: StudioActions, onClose: () -> Unit) {
    val c = LocalFcz.current
    val g = state.guestCall
    val clipboard = LocalClipboardManager.current
    var confirmRemove by remember { mutableStateOf<GuestParticipant?>(null) }
    val active = g.phase == GuestCallPhase.WAITING || g.phase == GuestCallPhase.CONNECTED

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Guest call", style = FczType.heading(22.sp), color = c.ink)
            when (g.phase) {
                GuestCallPhase.CONNECTED -> StatusChip("CONNECTED", c.greenSoft, c.greenText, c.meterGreen)
                GuestCallPhase.WAITING -> StatusChip("WAITING", c.amberSoft, c.amberText, c.amber)
                GuestCallPhase.CREATING -> StatusChip("CREATING", c.amberSoft, c.amberText, c.amber)
                GuestCallPhase.ERROR -> StatusChip("ERROR", c.redSoft, c.redText, c.red)
                else -> Unit
            }
            Spacer(Modifier.weight(1f))
            FczIconButton(Icons.Default.Close, "Close", onClose)
        }

        if (g.phase == GuestCallPhase.IDLE || g.phase == GuestCallPhase.ERROR || g.phase == GuestCallPhase.ENDING) {
            Text(
                g.error ?: "Invite up to ${g.maxGuests} guests with a link. They join from any browser — no app needed.",
                style = FczType.body(14.sp), color = if (g.phase == GuestCallPhase.ERROR) c.redText else c.muted
            )
            FczButton("Create room & invite", actions.onInviteGuest, Modifier.fillMaxWidth(), style = FczButtonStyle.GREEN,
                height = 52.dp, enabled = g.phase != GuestCallPhase.ENDING)
            return@Column
        }

        FczDisplay(Modifier.fillMaxWidth(), radius = 18.dp) {
            Text("ROOM CODE", style = FczType.label(12.sp, 1.8.sp), color = c.displayDim)
            Spacer(Modifier.height(10.dp))
            Text(g.inviteCode.ifBlank { "· · ·" }, style = FczType.num(28.sp, FontWeight.Medium).copy(letterSpacing = 4.sp),
                color = c.displayInk)
            if (g.inviteUrl.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(g.inviteUrl.removePrefix("https://").removePrefix("http://"), style = FczType.num(11.sp),
                    color = c.displayCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FczButton("Share invite", actions.onShareInvite, Modifier.weight(1f), style = FczButtonStyle.GREEN,
                    height = 44.dp, icon = Icons.Default.Share, enabled = g.inviteUrl.isNotBlank())
                Box(
                    Modifier.width(96.dp).height(44.dp).clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, Color(0xFF3A3F47), RoundedCornerShape(12.dp))
                        .clickable(enabled = g.inviteUrl.isNotBlank(), role = Role.Button) {
                            clipboard.setText(AnnotatedString(g.inviteUrl))
                        },
                    contentAlignment = Alignment.Center
                ) { Text("COPY", style = FczType.label(15.sp, 1.sp), color = Color(0xFFE8EAED)) }
            }
        }

        Column {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                FczLabel("In the room", Modifier.weight(1f))
                Text("${g.guests.size} of ${g.maxGuests}", style = FczType.num(11.sp), color = c.muted)
            }
            if (g.guests.isEmpty()) {
                FczHairline()
                Text("Waiting for guests to open the link…", style = FczType.body(13.sp), color = c.muted,
                    modifier = Modifier.padding(vertical = 16.dp))
            }
            g.guests.forEach { guest ->
                FczHairline()
                GuestRow(
                    guest = guest,
                    allMuted = g.guestMuted,
                    onToggleMute = { actions.onGuestMuted(guest.uid, !guest.muted) },
                    onRemove = { confirmRemove = guest }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToggleTile(
                title = "MUTE GUESTS",
                note = if (g.guestMuted) "All muted" else "Off · on air",
                on = g.guestMuted,
                icon = if (g.guestMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                onClick = actions.onMuteAllGuests,
                modifier = Modifier.weight(1f)
            )
            ToggleTile(
                title = "TALKBACK",
                note = if (g.hostMutedToGuest) "They can't hear you" else "They hear you",
                on = !g.hostMutedToGuest,
                icon = if (g.hostMutedToGuest) Icons.Default.MicOff else Icons.Default.Mic,
                onClick = actions.onMuteHostToGuest,
                modifier = Modifier.weight(1f)
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("LEVEL", style = FczType.label(13.sp, 1.2.sp), color = c.muted, modifier = Modifier.width(54.dp))
            FczFaderH(g.guestVolume, 2f, actions.onGuestVolume, actions.onGuestVolume, Modifier.weight(1f),
                enabled = active, contentDescription = "Guest level")
            Text(fczGainDb(g.guestVolume), style = FczType.num(12.sp), color = c.ink, modifier = Modifier.width(64.dp))
        }

        if (g.message.isNotBlank()) {
            Text(g.message, style = FczType.body(12.sp), color = c.muted)
        }

        FczButton("End call", actions.onEndGuestCall, Modifier.fillMaxWidth(), style = FczButtonStyle.RED, height = 52.dp,
            fontSize = 17.sp, enabled = g.phase != GuestCallPhase.ENDING && g.phase != GuestCallPhase.CREATING)
    }

    confirmRemove?.let { guest ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove ${guest.name}?") },
            text = { Text("They will be disconnected from the call and can't rejoin this room.") },
            confirmButton = {
                TextButton(onClick = {
                    actions.onRemoveGuest(guest.uid)
                    confirmRemove = null
                }) { Text("Remove", color = c.red) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun StatusChip(text: String, bg: Color, fg: Color, dot: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(7.dp)).background(bg).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Text(text, style = FczType.label(12.sp, 1.2.sp), color = fg)
    }
}

private val joinFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

@Composable
private fun GuestRow(guest: GuestParticipant, allMuted: Boolean, onToggleMute: () -> Unit, onRemove: () -> Unit) {
    val c = LocalFcz.current
    val initials = guest.name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
        .ifBlank { "G" }
    val speaking = guest.level > 0.08f && !guest.muted && !allMuted
    val note = buildString {
        if (guest.joinedAtMs > 0) append("Joined ${joinFormat.format(Date(guest.joinedAtMs))} · ")
        append(
            when {
                !guest.connected -> "connecting"
                guest.muted -> "muted by you"
                speaking -> "speaking"
                else -> "listening"
            }
        )
    }
    Row(
        Modifier.fillMaxWidth().height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(if (guest.muted) c.segTrack else Color(0xFFDDF3F6)),
            contentAlignment = Alignment.Center
        ) {
            Text(initials, style = FczType.label(16.sp, 0.sp), color = if (guest.muted) c.muted else Color(0xFF0A6F7D))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(guest.name, style = FczType.body(14.sp, FontWeight.SemiBold), color = c.ink, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(note, style = FczType.body(12.sp), color = if (guest.muted) c.amberText else c.muted, maxLines = 1)
        }
        LevelBars(if (guest.muted || allMuted) 0f else guest.level)
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(11.dp))
                .background(if (guest.muted) c.amberSoft else c.bg)
                .clickable(role = Role.Button, onClick = onToggleMute)
                .semantics { contentDescription = if (guest.muted) "Unmute ${guest.name}" else "Mute ${guest.name}" },
            contentAlignment = Alignment.Center
        ) {
            Icon(if (guest.muted) Icons.Default.MicOff else Icons.Default.Mic, null,
                tint = if (guest.muted) c.amberText else c.ink, modifier = Modifier.size(19.dp))
        }
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(c.redSoft)
                .clickable(role = Role.Button, onClick = onRemove)
                .semantics { contentDescription = "Remove ${guest.name}" },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.PersonRemove, null, tint = c.redText, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun LevelBars(level: Float) {
    val c = LocalFcz.current
    val bars = listOf(0.45f, 1f, 0.65f, 0.85f)
    Row(Modifier.height(18.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEach { k ->
            val h = (3f + 15f * (level * k).coerceIn(0f, 1f) * 1.6f).coerceAtMost(18f)
            Box(Modifier.width(3.dp).height(h.dp).clip(RoundedCornerShape(1.dp))
                .background(if (level > 0.02f) c.meterGreen else c.keyBorder))
        }
    }
}

@Composable
private fun ToggleTile(
    title: String,
    note: String,
    on: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalFcz.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .height(48.dp)
            .clip(shape)
            .background(if (on) c.lit else c.keyBg)
            .border(1.5.dp, if (on) c.lit else c.keyBorder, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, null, tint = if (on) c.displayCyan else c.ink, modifier = Modifier.size(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = FczType.label(13.sp, 0.6.sp), color = if (on) c.onLit else c.ink, maxLines = 1)
            Text(note, style = FczType.body(11.sp), color = if (on) Color(0xFFB9BEC6) else c.muted, maxLines = 1)
        }
    }
}
