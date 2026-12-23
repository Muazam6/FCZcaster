package com.fczcaster.feature.dashboard

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.AudioMeterLevels
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.model.GuestCallPhase
import com.fczcaster.core.model.GuestParticipant
import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.SongTitleState
import com.fczcaster.feature.dashboard.components.FczAlbumArt
import com.fczcaster.feature.dashboard.components.FczButton
import com.fczcaster.feature.dashboard.components.FczButtonStyle
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczChip
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczEntranceScope
import com.fczcaster.feature.dashboard.components.FczFaderH
import com.fczcaster.feature.dashboard.components.FczHairline
import com.fczcaster.feature.dashboard.components.FczIconButton
import com.fczcaster.feature.dashboard.components.FczIcons
import com.fczcaster.feature.dashboard.components.FczKey
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczLogoMark
import com.fczcaster.feature.dashboard.components.FczPlayingBars
import com.fczcaster.feature.dashboard.components.FczRoundKey
import com.fczcaster.feature.dashboard.components.FczSound
import com.fczcaster.feature.dashboard.components.FczSoundRing
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczMotion
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.fczClock
import com.fczcaster.feature.dashboard.components.fczDisplaySurface
import com.fczcaster.feature.dashboard.components.fczEnter
import com.fczcaster.feature.dashboard.components.fczGainDb
import com.fczcaster.feature.dashboard.components.fczMinSec
import com.fczcaster.feature.dashboard.components.fczPress
import com.fczcaster.feature.dashboard.components.fczSpringTo
import com.fczcaster.feature.dashboard.components.fczSafe
import com.fczcaster.feature.dashboard.components.fczSurface
import com.fczcaster.feature.dashboard.components.rememberFczSound
import com.fczcaster.feature.dashboard.components.rememberPresenterPhoto
import java.lang.Math.floorMod
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** 0..1 perceptual level (Agora guest volume) → linear amplitude for the dB meters. */
private fun fracToLinear(f: Float): Float = if (f <= 0.001f) 0f else 10f.pow((f * 60f - 60f) / 20f)

/**
 * LIVE tab: the studio. Everything fits one screen above the floating footer: the sound ring takes
 * whatever height is left, so the Guest and Master cards are always fully visible. It only scrolls
 * when the phone is too short even for the smallest ring (or uses very large text).
 *
 * [meters] is read while drawing, so the fast level updates never rebuild the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    state: DashboardUiState,
    actions: StudioActions,
    modifier: Modifier = Modifier,
    meters: () -> AudioMeterLevels = { state.meterLevels },
    onOpenPlayer: () -> Unit = {},
    startWithGuests: Boolean = false
) {
    val c = LocalFcz.current
    var showGuestSheet by remember { mutableStateOf(startWithGuests) }
    val sound = rememberFczSound(meters)
    val alert by remember(state.streamStatus, state.connectionStatus) { derivedStateOf { studioAlert(state, meters()) } }
    // Short phones: skip Up next so the channel cards stay on screen.
    val showUpNext = LocalConfiguration.current.screenHeightDp >= 720

    BoxWithConstraints(modifier.fillMaxSize()) {
        val room = maxHeight - LocalFczNavSpace.current
        FitColumn(
            room = room,
            gap = 8.dp,
            heroMin = 128.dp,
            heroMax = 400.dp,
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(bottom = LocalFczNavSpace.current)
        ) {
            StudioHeader(state)
            Column(Modifier.padding(horizontal = 14.dp)) { alert?.let { (text, critical) -> AlertLine(text, critical) } }
            LiveHero(state, sound, Modifier.layoutId("hero").padding(horizontal = 14.dp))
            NowPlayingCard(state, actions, onOpenPlayer, showNext = !showUpNext, Modifier.padding(horizontal = 14.dp))
            if (showUpNext) UpNextList(state, actions) else Spacer(Modifier)
            ChannelGrid(state, actions, meters, onOpenGuests = { showGuestSheet = true }, Modifier.padding(horizontal = 14.dp))
        }
    }

    if (showGuestSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showGuestSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = c.bg,
            contentColor = c.ink,
            dragHandle = { FczSheetHandle() }
        ) {
            FczEntranceScope(Unit) { GuestCallSheet(state, actions, onClose = { showGuestSheet = false }) }
        }
    }
}

/** Column where the item tagged "hero" gets the height the others leave over. Empty items take no gap. */
@Composable
private fun FitColumn(room: Dp, gap: Dp, heroMin: Dp, heroMax: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { items, limits ->
        val free = limits.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val placed = arrayOfNulls<Placeable>(items.size)
        val spacing = gap.roundToPx()
        var used = 0
        var heroAt = -1
        items.forEachIndexed { i, item ->
            if (item.layoutId == "hero") heroAt = i
            else item.measure(free).also { placed[i] = it; if (it.height > 0) used += it.height + spacing }
        }
        if (heroAt >= 0) {
            val h = (room.roundToPx() - used).coerceIn(heroMin.roundToPx(), heroMax.roundToPx())
            placed[heroAt] = items[heroAt].measure(free.copy(minHeight = h, maxHeight = h))
            used += h + spacing
        }
        layout(limits.maxWidth, maxOf(used - spacing, 0)) {
            var y = 0
            placed.forEach { p ->
                if (p != null && p.height > 0) {
                    p.placeRelative(0, y)
                    y += p.height + spacing
                }
            }
        }
    }
}

// ------------------------------------------------------------------ header & alerts

@Composable
private fun StudioHeader(state: DashboardUiState) {
    val c = LocalFcz.current
    Row(
        Modifier.fillMaxWidth().fczEnter().padding(start = 14.dp, end = 14.dp, top = 6.dp).height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        FczLogoMark(height = 38.dp)
        Column(Modifier.weight(1f)) {
            Text("FCZcaster", style = FczType.heading(24.sp), color = c.ink, maxLines = 1)
            Text(
                listOf(if (state.appVersion.isNotBlank()) "v${state.appVersion}" else "", state.profileName.ifBlank { "Studio" })
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = FczType.body(11.sp, FontWeight.Medium), color = c.soft, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        AirPill(state.connectionStatus)
    }
}

@Composable
private fun AirPill(status: ConnectionStatus) {
    val c = LocalFcz.current
    val (bg, fg) = when (status) {
        ConnectionStatus.LIVE -> c.red to Color.White
        ConnectionStatus.CONNECTING -> c.amber to c.amberInk
        ConnectionStatus.OFFLINE -> c.raised to c.soft
    }
    FczChip(
        when (status) {
            ConnectionStatus.LIVE -> "On air"
            ConnectionStatus.CONNECTING -> "Connecting"
            ConnectionStatus.OFFLINE -> "Off air"
        }, bg, fg
    )
}

private fun studioAlert(state: DashboardUiState, m: AudioMeterLevels): Pair<String, Boolean>? {
    val err = state.streamStatus.errorMessage
    return when {
        m.micSilencedByOs -> "Mic taken by a phone call or another app. No voice on air." to true
        !err.isNullOrBlank() -> err.orEmpty() to (state.connectionStatus != ConnectionStatus.CONNECTING)
        m.limiterGainReductionDb > 6f -> "Limiter working hard. Lower the mic or music." to false
        else -> null
    }
}

@Composable
private fun AlertLine(text: String, critical: Boolean) {
    val c = LocalFcz.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (critical) c.redSoft else c.amberSoft)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (critical) c.red else c.amber))
        Text(text, style = FczType.body(13.sp, FontWeight.SemiBold), color = if (critical) c.redText else c.amberText)
    }
}

// ------------------------------------------------------------------ live hero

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
            caps == null -> "No internet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Cable"
            else -> "Online"
        }
    } catch (_: Exception) {
        "Network ?"
    }
    return DeviceStatus(battery, network)
}

/** The black stage: sound ring on top, presenter, status and show clock underneath. */
@Composable
private fun LiveHero(state: DashboardUiState, sound: FczSound, modifier: Modifier = Modifier) {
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
    val live = state.connectionStatus == ConnectionStatus.LIVE
    val connecting = state.connectionStatus == ConnectionStatus.CONNECTING
    val rec = state.recordingState
    val mount = when {
        cfg.host.isBlank() -> "No server set"
        cfg.serverType == ServerType.ICECAST -> cfg.mountPoint
        else -> "Stream ${cfg.shoutcastStreamId}"
    }
    val photo = rememberPresenterPhoto(state.presenterPhotoPath)
    val initial = remember(state.presenterName) {
        state.presenterName.trim().replace(Regex("^(rj|dj)\\s+", RegexOption.IGNORE_CASE), "").firstOrNull()?.uppercase() ?: "R"
    }
    // Bright flash when the show starts, and the ring gets a knock.
    val motion = LocalFczMotion.current
    val flash = remember { Animatable(0f) }
    val wasLive = remember { booleanArrayOf(live) }
    LaunchedEffect(live) {
        if (live && !wasLive[0] && motion) {
            sound.knock()
            flash.snapTo(0.55f)
            flash.animateTo(0f, tween(700))
        }
        wasLive[0] = live
    }

    Column(modifier.fczEnter().fczDisplaySurface(c, 20.dp)) {
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .drawBehind {
                    drawRect(Brush.radialGradient(0f to Color(0xFF253443), 0.75f to Color(0xFF15171B),
                        center = Offset(size.width / 2f, size.height * 1.2f), radius = size.width * 0.75f))
                }
                .drawWithContent {
                    drawContent()
                    if (flash.value > 0f) drawRect(Color.White, alpha = flash.value)
                }
        ) {
            FczSoundRing(sound, state.connectionStatus, photo, initial, micOn = state.micSettings.enabled && !state.mixerLevels.micMuted)
            OnAirSign(live, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 11.dp))
            Column(
                Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 11.dp).widthIn(max = 150.dp),
                horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(mount, style = FczType.body(12.sp, FontWeight.SemiBold), color = c.displayCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Silent while it works; only a refusal needs the presenter's attention.
                if (s.songTitle == SongTitleState.REFUSED) FczChip("Song names refused", c.amber, c.amberInk)
                if (rec.isRecording) FczChip("Rec ${fczMinSec(rec.elapsedMs)}", Color(0xFF5A1D1B), Color(0xFFFFB4AC))
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(c.displayHi, c.display))).padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    state.presenterName.ifBlank { "Your name" }, style = FczType.heading(22.sp),
                    color = if (state.presenterName.isBlank()) c.displayDim else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                // One line: what matters most right now. Trouble (battery, network, buffer) wins over details.
                val warn = when {
                    device.network == "No internet" -> "No internet connection"
                    device.battery in 0..15 -> "Battery low: ${device.battery}%"
                    live && s.bufferHealthPercent < 50 -> "Weak connection, buffer ${s.bufferHealthPercent.coerceIn(0, 100)}%"
                    else -> null
                }
                Text(
                    warn ?: when {
                        live -> "On air · ${s.uploadKbps} kbps · ${oneDecimal(s.bytesSent / 1_000_000f)} MB"
                        connecting -> "Connecting to server"
                        state.presenterName.isBlank() -> "Add your name and photo in Setup"
                        else -> "Ready · ${if (cfg.encoderType == AudioEncoderType.MP3) "MP3" else "AAC"} ${cfg.bitrate.kbps} kbps · ${device.network}"
                    },
                    style = FczType.num(13.sp, FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (warn != null) c.amber else c.displayDim
                )
            }
            RollingClock(if (live) s.uptimeMillis else 0L, if (live) Color.White else Color(0xFF7D97A8))
        }
    }
}

/** Plain number text. Never build a format pattern out of live text: a stray % in it crashes. */
private fun oneDecimal(v: Float): String = "%.1f".format(v)

/** The red sign drops in from above when the show starts. */
@Composable
private fun OnAirSign(live: Boolean, modifier: Modifier) {
    val c = LocalFcz.current
    val drop = fczSpringTo(if (live) 1f else 0f, damping = 0.5f, stiffness = 170f, label = "sign")
    Row(
        modifier
            .graphicsLayer {
                translationY = -70.dp.toPx() * (1f - drop.value)
                alpha = if (drop.value < 0.02f) 0f else 1f
            }
            .shadow(12.dp, CircleShape, ambientColor = c.redDisplay, spotColor = c.redDisplay)
            .clip(CircleShape).background(c.red).padding(start = 10.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White))
        Text("ON AIR", style = FczType.label(15.sp), color = Color.White)
    }
}

/** Show time; every digit is a small wheel that rolls forward. */
@Composable
private fun RollingClock(ms: Long, color: Color) {
    val text = fczClock(ms)
    val measurer = rememberTextMeasurer(16)
    val style = FczType.heading(27.sp)
    val digits = remember { Array(10) { measurer.measure("$it", style) } }
    val colon = remember { measurer.measure(":", style) }
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "Show time $text" }) {
        text.forEachIndexed { i, ch ->
            if (ch == ':') Canvas(Modifier.size(width = 8.dp, height = 31.dp)) {
                drawText(colon, color, Offset((size.width - colon.size.width) / 2f, (size.height - colon.size.height) / 2f))
            } else key(i) { DigitWheel(ch - '0', digits, color) }
        }
    }
}

@Composable
private fun DigitWheel(digit: Int, digits: Array<TextLayoutResult>, color: Color) {
    val motion = LocalFczMotion.current
    val at = remember { Animatable(digit.toFloat()) }
    LaunchedEffect(digit) {
        val shown = floorMod(at.value.roundToInt(), 10)
        val target = at.value.roundToInt() + floorMod(digit - shown, 10)
        if (motion) at.animateTo(target.toFloat(), spring(dampingRatio = 0.6f, stiffness = 180f)) else at.snapTo(target.toFloat())
        at.snapTo(digit.toFloat())
    }
    Canvas(Modifier.size(width = 13.5.dp, height = 31.dp).clipToBounds()) {
        val base = floor(at.value).toInt()
        val part = at.value - base
        for (k in 0..1) {
            val t = digits[floorMod(base + k, 10)]
            drawText(t, color, Offset((size.width - t.size.width) / 2f, (size.height - t.size.height) / 2f + (k - part) * size.height))
        }
    }
}

// ------------------------------------------------------------------ now playing

@Composable
private fun NowPlayingCard(state: DashboardUiState, actions: StudioActions, onOpenPlayer: () -> Unit, showNext: Boolean, modifier: Modifier) {
    val c = LocalFcz.current
    val pb = state.playbackState
    val motion = LocalFczMotion.current
    // New track: the cover flips over.
    val flip = remember { Animatable(0f) }
    val shown = remember { arrayOf(state.currentTrackUri) }
    LaunchedEffect(state.currentTrackUri) {
        if (shown[0] != state.currentTrackUri && motion) {
            flip.snapTo(-180f)
            flip.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 110f))
        }
        shown[0] = state.currentTrackUri
    }
    FczCard(modifier.fillMaxWidth(), padding = PaddingValues(start = 11.dp, end = 11.dp, top = 9.dp, bottom = 9.dp)) {
        Row(
            Modifier.fillMaxWidth().fczPress(onOpenPlayer, scale = 0.98f).semantics { contentDescription = "Open player" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            FczAlbumArt(
                state.currentTrackUri, pb.title, albumArtUri = pb.albumArtUri, size = 46.dp, radius = 12.dp,
                modifier = Modifier.graphicsLayer {
                    cameraDistance = 6f * density
                    rotationY = flip.value
                    val k = 1f - 0.25f * kotlin.math.abs(flip.value) / 180f
                    scaleX = k
                    scaleY = k
                }.shadow(5.dp, RoundedCornerShape(12.dp))
            )
            Column(Modifier.weight(1f)) {
                Text(pb.title.ifBlank { "No track loaded" }, style = FczType.heading(22.sp), color = c.ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                val next = if (showNext && !state.musicSettings.shuffle) state.upNext.firstOrNull()?.title.orEmpty() else ""
                Text(
                    pb.artist.ifBlank { if (pb.title.isBlank()) "Pick music in the Library" else "Unknown artist" } +
                        if (next.isNotBlank()) " · Next: $next" else "",
                    style = FczType.body(13.sp), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (pb.title.isNotBlank()) FczPlayingBars(color = c.ink, animate = pb.isPlaying, height = 16.dp)
        }
        SeekLine(pb, actions.onSeek)
        PlayerKeys(pb.isPlaying, state.musicSettings, actions, playSize = 46.dp) {
            FczRoundKey(FczIcons.Music, "Open player", onOpenPlayer)
        }
    }
}

/** What plays next, as a row you can swipe. Tap one to play it now. */
@Composable
private fun UpNextList(state: DashboardUiState, actions: StudioActions) {
    val c = LocalFcz.current
    if (state.playbackState.title.isBlank()) return
    if (state.musicSettings.shuffle || state.upNext.isEmpty()) {
        Text(
            if (state.musicSettings.shuffle) "Up next: shuffle picks at random" else "Up next: end of queue. Add songs in the Library.",
            style = FczType.body(12.5.sp, FontWeight.Medium), color = c.soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 18.dp)
        )
        return
    }
    Row(
        Modifier.fillMaxWidth().fczEnter().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        state.upNext.forEachIndexed { i, t ->
            Row(
                Modifier.width(166.dp).fczPress({ actions.onPlayUpNext(i) }, scale = 0.94f).fczSurface(c, 14.dp)
                    .semantics { contentDescription = "Play ${t.title} now" }.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FczAlbumArt(t.uri, t.title, albumArtUri = t.albumArtUri, size = 42.dp, radius = 10.dp)
                Column(Modifier.weight(1f)) {
                    Text(if (i == 0) "Next" else "Then", style = FczType.body(13.sp), color = c.muted, maxLines = 1)
                    Text(t.title, style = FczType.body(14.sp, FontWeight.Bold), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ channels

private data class ChipLook(val text: String, val bg: Color, val fg: Color)

@Composable
private fun ChannelGrid(
    state: DashboardUiState, actions: StudioActions, meters: () -> AudioMeterLevels, onOpenGuests: () -> Unit, modifier: Modifier = Modifier
) {
    val c = LocalFcz.current
    val mic = state.micSettings
    val music = state.musicSettings
    val lv = state.mixerLevels
    val g = state.guestCall
    val guestActive = g.phase == GuestCallPhase.CONNECTED || g.phase == GuestCallPhase.WAITING ||
        g.phase == GuestCallPhase.CREATING
    val ducked by remember { derivedStateOf { meters().musicDuckMultiplier < 0.95f } }
    val clipping by remember { derivedStateOf { meters().clipping } }
    val limiting by remember { derivedStateOf { (fczSafe(meters().limiterGainReductionDb) * 2f).roundToInt() / 2f } }
    val idle = ChipLook("", c.segTrack, c.soft)
    val lit = ChipLook("", c.lit, c.onLit)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChannelCard(
                name = "Mic",
                chip = if (mic.enabled) lit.copy(text = "Live") else idle.copy(text = "Off"),
                level = { if (mic.enabled && !lv.micMuted) meters().micRms else 0f },
                value = mic.gain, maxValue = 2f,
                onLive = actions.onMicGainLive, onFinished = actions.onMicGainFinished,
                action = if (mic.enabled) "Mic off" else "Mic on",
                actionStyle = if (mic.enabled) FczButtonStyle.LIT else FczButtonStyle.OUTLINE,
                onAction = { actions.onMicSettingsChange(mic.copy(enabled = !mic.enabled, muted = false, pushToTalk = false)) },
                modifier = Modifier.weight(1f), lit = mic.enabled && !lv.micMuted
            )
            ChannelCard(
                name = "Music",
                chip = when {
                    music.muted -> ChipLook("Muted", c.amberSoft, c.amberText)
                    ducked -> ChipLook("Ducked", c.amber, c.amberInk)
                    state.playbackState.isPlaying -> lit.copy(text = "Playing")
                    else -> idle.copy(text = "Paused")
                },
                level = { if (music.muted) 0f else meters().musicRms },
                value = music.volume, maxValue = 1f,
                onLive = actions.onMusicVolumeLive,
                onFinished = { v -> actions.onMusicSettingsChange(music.copy(volume = v)) },
                action = if (music.muted) "Unmute" else "Mute",
                actionStyle = if (music.muted) FczButtonStyle.RED else FczButtonStyle.OUTLINE,
                onAction = { actions.onMusicSettingsChange(music.copy(muted = !music.muted)) },
                modifier = Modifier.weight(1f), lit = state.playbackState.isPlaying && !music.muted
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChannelCard(
                name = "Guest",
                chip = when (g.phase) {
                    GuestCallPhase.CONNECTED -> lit.copy(text = "${g.guestCount} of ${g.maxGuests}")
                    GuestCallPhase.WAITING, GuestCallPhase.CREATING -> ChipLook("Waiting", c.amberSoft, c.amberText)
                    GuestCallPhase.ERROR -> ChipLook("Error", c.redSoft, c.redText)
                    else -> idle.copy(text = "Idle")
                },
                level = { if (g.guestMuted) 0f else fracToLinear(g.guestLevel) },
                value = g.guestVolume, maxValue = 2f,
                onLive = actions.onGuestVolume, onFinished = actions.onGuestVolume,
                faderEnabled = guestActive,
                action = if (guestActive) "Room" else "Invite",
                actionStyle = if (guestActive) FczButtonStyle.LIT else FczButtonStyle.OUTLINE,
                onAction = {
                    if (!guestActive) actions.onInviteGuest()
                    onOpenGuests()
                },
                modifier = Modifier.weight(1f), lit = g.phase == GuestCallPhase.CONNECTED && !g.guestMuted
            )
            ChannelCard(
                name = "Master",
                chip = when {
                    clipping -> ChipLook("Too loud", c.red, Color.White)
                    limiting > 0.3f -> ChipLook("−${oneDecimal(limiting)} dB", c.amberSoft, c.amberText)
                    lv.clipProtection -> idle.copy(text = "Limiter on")
                    else -> idle.copy(text = "No limit")
                },
                level = { meters().masterRms },
                value = lv.masterVolume, maxValue = 1.5f,
                onLive = { v -> actions.onMixerLevelsChange(lv.copy(masterVolume = v)) },
                onFinished = { v -> actions.onMixerLevelsChange(lv.copy(masterVolume = v)) },
                action = "Limiter",
                actionStyle = if (lv.clipProtection) FczButtonStyle.LIT else FczButtonStyle.OUTLINE,
                onAction = { actions.onMixerLevelsChange(lv.copy(clipProtection = !lv.clipProtection)) },
                modifier = Modifier.weight(1f), lit = state.connectionStatus == ConnectionStatus.LIVE
            )
        }
    }
}

@Composable
private fun ChannelCard(
    name: String,
    chip: ChipLook,
    level: () -> Float,
    value: Float,
    maxValue: Float,
    onLive: (Float) -> Unit,
    onFinished: (Float) -> Unit,
    action: String,
    actionStyle: FczButtonStyle,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    faderEnabled: Boolean = true,
    /** Blue outline: this channel is on the air mix right now. */
    lit: Boolean = false
) {
    val c = LocalFcz.current
    FczCard(modifier, padding = PaddingValues(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 8.dp),
        border = if (lit) (if (c.lit == Color(0xFF0A66C2)) Color(0xFF1E8DF0) else c.lit) else null) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = FczType.heading(17.sp), color = c.ink, maxLines = 1, modifier = Modifier.weight(1f))
            FczChip(chip.text, chip.bg, chip.fg)
        }
        Spacer(Modifier.height(3.dp))
        FczFaderH(value, maxValue, onLive, onFinished, Modifier.fillMaxWidth(), enabled = faderEnabled,
            contentDescription = "$name level", level = level)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(fczGainDb(value), style = FczType.num(12.5.sp), color = c.muted, modifier = Modifier.weight(1f), maxLines = 1)
            FczButton(action, onAction, style = actionStyle, height = 29.dp, fontSize = 12.5.sp)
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
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Guest call", style = FczType.heading(26.sp), color = c.ink)
            when (g.phase) {
                GuestCallPhase.CONNECTED -> StatusChip("Connected", c.greenSoft, c.greenText, c.meterGreen)
                GuestCallPhase.WAITING -> StatusChip("Waiting", c.amberSoft, c.amberText, c.amber)
                GuestCallPhase.CREATING -> StatusChip("Creating", c.amberSoft, c.amberText, c.amber)
                GuestCallPhase.ERROR -> StatusChip("Error", c.redSoft, c.redText, c.red)
                else -> Unit
            }
            Spacer(Modifier.weight(1f))
            FczIconButton(FczIcons.Close, "Close", onClose)
        }

        if (g.phase == GuestCallPhase.IDLE || g.phase == GuestCallPhase.ERROR || g.phase == GuestCallPhase.ENDING) {
            Text(
                g.error ?: "Invite up to ${g.maxGuests} guests with a link. They join from any browser, no app needed.",
                style = FczType.body(14.sp), color = if (g.phase == GuestCallPhase.ERROR) c.redText else c.muted
            )
            FczButton("Create room & invite", actions.onInviteGuest, Modifier.fillMaxWidth(), style = FczButtonStyle.GREEN,
                height = 52.dp, enabled = g.phase != GuestCallPhase.ENDING)
            return@Column
        }

        FczDisplay(Modifier.fillMaxWidth(), radius = 18.dp) {
            Text("Room code", style = FczType.body(13.sp), color = c.displayDim)
            Text(g.inviteCode.ifBlank { "· · ·" }, style = FczType.heading(36.sp).copy(letterSpacing = 2.sp),
                color = c.displayInk)
            if (g.inviteUrl.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(g.inviteUrl.removePrefix("https://").removePrefix("http://"), style = FczType.num(11.sp),
                    color = c.displayCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FczButton("Share invite", actions.onShareInvite, Modifier.weight(1f), style = FczButtonStyle.GREEN,
                    height = 44.dp, icon = FczIcons.Share, enabled = g.inviteUrl.isNotBlank())
                FczKey(
                    { clipboard.setText(AnnotatedString(g.inviteUrl)) }, Modifier.width(92.dp).height(42.dp),
                    face = Color(0xFF3A404A), side = Color(0xFF050607), radius = 12.dp, enabled = g.inviteUrl.isNotBlank()
                ) { Text("Copy", style = FczType.body(14.sp, FontWeight.Bold), color = Color.White) }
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
                title = "Mute guests",
                note = if (g.guestMuted) "All muted" else "Guests are on air",
                on = g.guestMuted,
                icon = if (g.guestMuted) FczIcons.SpeakerOff else FczIcons.Speaker,
                onClick = actions.onMuteAllGuests,
                modifier = Modifier.weight(1f)
            )
            ToggleTile(
                title = "Talkback",
                note = if (g.hostMutedToGuest) "They can't hear you" else "They hear you",
                on = !g.hostMutedToGuest,
                icon = if (g.hostMutedToGuest) FczIcons.MicOff else FczIcons.Mic,
                onClick = actions.onMuteHostToGuest,
                modifier = Modifier.weight(1f)
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Level", style = FczType.body(14.sp, FontWeight.Bold), color = c.ink, modifier = Modifier.width(46.dp))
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
        Modifier.fillMaxWidth().fczEnter(fromSide = true).height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // A green ring swells around the guest who is talking.
        val voice = fczSpringTo(if (guest.muted || allMuted) 0f else guest.level.coerceIn(0f, 1f), damping = 0.7f, stiffness = 400f)
        Box(
            Modifier.size(38.dp).drawBehind {
                val v = voice.value.coerceIn(0f, 1f)
                if (v > 0.05f) drawCircle(c.green, size.minDimension / 2f * (1.08f + v * 0.3f), style = Stroke(3.dp.toPx()), alpha = 0.9f)
            }.clip(CircleShape).background(
                if (guest.muted) Brush.linearGradient(listOf(c.raised, c.keyBorder))
                else Brush.linearGradient(listOf(Color(0xFF39B6F5), Color(0xFF0A66C2)))
            ),
            contentAlignment = Alignment.Center
        ) { Text(initials, style = FczType.heading(17.sp), color = if (guest.muted) c.ink else Color.White) }
        Column(Modifier.weight(1f)) {
            Text(guest.name, style = FczType.body(15.sp, FontWeight.Bold), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(note, style = FczType.body(12.sp), color = if (guest.muted) c.amberText else c.muted, maxLines = 1)
        }
        LevelBars(if (guest.muted || allMuted) 0f else guest.level)
        FczIconButton(if (guest.muted) FczIcons.MicOff else FczIcons.Mic,
            if (guest.muted) "Unmute ${guest.name}" else "Mute ${guest.name}", onToggleMute, filled = guest.muted)
        FczKey(onRemove, Modifier.size(width = 36.dp, height = 38.dp), face = c.red, side = Color(0xFF86170F),
            contentDescription = "Remove ${guest.name}") {
            Icon(FczIcons.PersonRemove, null, tint = Color.White, modifier = Modifier.size(18.dp))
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
    FczKey(
        onClick, modifier.height(52.dp), face = if (on) c.lit else c.keyBg, side = if (on) c.litDepth else c.keyBorder, radius = 14.dp
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(icon, null, tint = if (on) c.onLit else c.ink, modifier = Modifier.size(19.dp))
            Column {
                Text(title, style = FczType.body(13.5.sp, FontWeight.Bold), color = if (on) c.onLit else c.ink, maxLines = 1)
                Text(note, style = FczType.body(11.5.sp), color = if (on) c.onLit.copy(alpha = 0.85f) else c.muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
