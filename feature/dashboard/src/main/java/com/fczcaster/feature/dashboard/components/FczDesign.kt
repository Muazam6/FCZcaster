package com.fczcaster.feature.dashboard.components

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

// =================================================================== tokens

/**
 * FCZcaster "Broadcast Instrument" palette. Light (warm off-white, default) and Slate (mid grey).
 * Every screen has one dark [display] panel as its focal point. Signal colours are functional:
 * green = safe / go, amber = headroom / ducked, red = clip / on air, cyan = active toggle.
 */
@Immutable
data class FczColors(
    val isDark: Boolean,
    val bg: Color,
    val card: Color,
    val cardBorder: Color,
    val segTrack: Color,
    val ink: Color,
    val muted: Color,
    val faint: Color,
    val hairline: Color,
    val keyBorder: Color,
    val keyBg: Color,
    val navBg: Color,
    val track: Color,
    val knob: Color,
    val knobBorder: Color,
    val lit: Color,
    val onLit: Color,
    val display: Color,
    val displayInk: Color,
    val displayDim: Color,
    val displayFaint: Color,
    val displayChip: Color,
    val displayChipInk: Color,
    val displayLine: Color,
    val displayCyan: Color,
    val green: Color,
    val greenInk: Color,
    val greenSoft: Color,
    val greenText: Color,
    val amber: Color,
    val amberInk: Color,
    val amberSoft: Color,
    val amberText: Color,
    val red: Color,
    val redSoft: Color,
    val redText: Color,
    val redDisplay: Color,
    val cyan: Color,
    val cyanInk: Color,
    val cyanText: Color,
    val meterGreen: Color
)

object FczPalettes {
    val Light = FczColors(
        isDark = false,
        bg = Color(0xFFF2F1EC),
        card = Color(0xFFFFFFFF),
        cardBorder = Color(0xFFE2E0D8),
        segTrack = Color(0xFFE8E7E1),
        ink = Color(0xFF16171A),
        muted = Color(0xFF5C6068),
        faint = Color(0xFF6E727A),
        hairline = Color(0xFFF0EEE8),
        keyBorder = Color(0xFFD7D5CD),
        keyBg = Color(0xFFFFFFFF),
        navBg = Color(0xFFFAFAF7),
        track = Color(0xFFE6E4DD),
        knob = Color(0xFFFFFFFF),
        knobBorder = Color(0xFFC9C7BF),
        lit = Color(0xFF16171A),
        onLit = Color(0xFFFFFFFF),
        display = Color(0xFF15171B),
        displayInk = Color(0xFFF5F6F8),
        displayDim = Color(0xFF9AA0AA),
        displayFaint = Color(0xFF4A4F58),
        displayChip = Color(0xFF23262C),
        displayChipInk = Color(0xFFC9CDD3),
        displayLine = Color(0xFF262A31),
        displayCyan = Color(0xFF4FD8E8),
        green = Color(0xFF34D17E),
        greenInk = Color(0xFF0B2A18),
        greenSoft = Color(0xFFE2F5EA),
        greenText = Color(0xFF0E6B3A),
        amber = Color(0xFFF5B83D),
        amberInk = Color(0xFF2A1A00),
        amberSoft = Color(0xFFFDF0D5),
        amberText = Color(0xFF7A4E00),
        red = Color(0xFFE0332B),
        redSoft = Color(0xFFFFF1EF),
        redText = Color(0xFFB4231C),
        redDisplay = Color(0xFFFF4A3D),
        cyan = Color(0xFF12A9BD),
        cyanInk = Color(0xFF04252A),
        cyanText = Color(0xFF0A6F7D),
        meterGreen = Color(0xFF1EBF66)
    )

    val Slate = FczColors(
        isDark = true,
        bg = Color(0xFF2B3038),
        card = Color(0xFF343A43),
        cardBorder = Color(0xFF48505B),
        segTrack = Color(0xFF262A31),
        ink = Color(0xFFECEFF3),
        muted = Color(0xFFAAB1BC),
        faint = Color(0xFF9AA1AC),
        hairline = Color(0xFF3D444E),
        keyBorder = Color(0xFF5A626E),
        keyBg = Color(0xFF3D444E),
        navBg = Color(0xFF262A31),
        track = Color(0xFF48505B),
        knob = Color(0xFF6A727E),
        knobBorder = Color(0xFF8A929E),
        lit = Color(0xFFF2F4F7),
        onLit = Color(0xFF1B1E23),
        display = Color(0xFF1B1E23),
        displayInk = Color(0xFFF5F6F8),
        displayDim = Color(0xFF9AA0AA),
        displayFaint = Color(0xFF4A4F58),
        displayChip = Color(0xFF2A2E35),
        displayChipInk = Color(0xFFC9CDD3),
        displayLine = Color(0xFF2E3238),
        displayCyan = Color(0xFF4FD8E8),
        green = Color(0xFF34D17E),
        greenInk = Color(0xFF0B2A18),
        greenSoft = Color(0xFF2F3A35),
        greenText = Color(0xFF4BE08E),
        amber = Color(0xFFF5B83D),
        amberInk = Color(0xFF2A1A00),
        amberSoft = Color(0xFF3F3A2E),
        amberText = Color(0xFFF4B840),
        red = Color(0xFFF2392F),
        redSoft = Color(0xFF3E2E2F),
        redText = Color(0xFFFFB3AD),
        redDisplay = Color(0xFFFF4A3D),
        cyan = Color(0xFF12A9BD),
        cyanInk = Color(0xFF04252A),
        cyanText = Color(0xFF6FE3F0),
        meterGreen = Color(0xFF34D67F)
    )
}

val LocalFcz = staticCompositionLocalOf { FczPalettes.Light }

/** Light Material theme → Light palette; dark (Slate) Material theme → Slate palette. */
@Composable
@ReadOnlyComposable
fun fczColorsForTheme(): FczColors =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) FczPalettes.Slate else FczPalettes.Light

/** Text styles: condensed headings/labels (Barlow Condensed), mono tabular numerals, sans body. */
object FczType {
    fun heading(size: TextUnit = 34.sp) =
        TextStyle(fontFamily = ConsoleType.Cond, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size, letterSpacing = 0.2.sp)

    fun label(size: TextUnit = 12.sp, tracking: TextUnit = 1.6.sp, weight: FontWeight = FontWeight.Bold) =
        TextStyle(fontFamily = ConsoleType.Cond, fontWeight = weight, fontSize = size, lineHeight = size, letterSpacing = tracking)

    fun num(size: TextUnit = 11.sp, weight: FontWeight = FontWeight.Normal) =
        TextStyle(
            fontFamily = ConsoleType.Mono,
            fontWeight = weight,
            fontSize = size,
            lineHeight = size,
            letterSpacing = (-0.2).sp,
            fontFeatureSettings = "tnum"
        )

    fun body(size: TextUnit = 14.sp, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontWeight = weight, fontSize = size, lineHeight = (size.value * 1.35f).sp)
}

// =================================================================== helpers

fun fczGainDb(linear: Float): String {
    if (linear <= 0.0005f) return "-∞ dB"
    val db = 20f * log10(linear)
    return (if (db >= 0f) "+" else "") + "%.1f dB".format(db)
}

/** Linear amplitude → 0..1 on a −60..0 dBFS scale. */
fun fczMeterFrac(linear: Float): Float {
    if (linear <= 0.000_001f) return 0f
    return ((20f * log10(linear) + 60f) / 60f).coerceIn(0f, 1f)
}

fun fczClock(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return "%02d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
}

fun fczMinSec(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(s / 60, s % 60)
}

/** Stable tile colour for a track without artwork. */
fun fczArtColor(seed: String): Color {
    val palette = listOf(
        Color(0xFFB5503F), Color(0xFF4C5562), Color(0xFF6A4FA3), Color(0xFF3C7A55),
        Color(0xFF2F5E8C), Color(0xFF9A6A1F), Color(0xFF0A6F7D), Color(0xFF8C3F6B)
    )
    return palette[abs(seed.hashCode()) % palette.size]
}

// =================================================================== surfaces

/** Full-screen page: warm background, 16 dp sides, fixed header, optional scrolling body. */
@Composable
fun FczPage(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalFcz.current
    Column(
        modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

/** Top-level screen title ("Library", "Mixer"…), with optional action buttons on the right. */
@Composable
fun FczTitleBar(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val c = LocalFcz.current
    Row(
        modifier.fillMaxWidth().padding(top = 8.dp).height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = FczType.heading(26.sp), color = c.ink, modifier = Modifier.weight(1f), maxLines = 1)
        actions()
    }
}

/** Sub-screen header with a back button ("Broadcast server", "About"…). */
@Composable
fun FczBackBar(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val c = LocalFcz.current
    Row(
        modifier.fillMaxWidth().padding(top = 8.dp).height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FczIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Text(title, style = FczType.heading(22.sp), color = c.ink, modifier = Modifier.weight(1f), maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** White rounded card with a hairline border. */
@Composable
fun FczCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(10.dp),
    radius: Dp = 14.dp,
    border: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalFcz.current
    val shape = RoundedCornerShape(radius)
    Column(
        modifier
            .clip(shape)
            .background(c.card)
            .border(1.dp, border ?: c.cardBorder, shape)
            .padding(padding),
        content = content
    )
}

/** The dark "instrument display" panel: faint scanlines, deep shadow. One per screen. */
@Composable
fun FczDisplay(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(12.dp),
    radius: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalFcz.current
    val shape = RoundedCornerShape(radius)
    Column(
        modifier
            .shadow(6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
            .clip(shape)
            .background(c.display)
            .drawBehind {
                val step = 4.dp.toPx()
                var y = 0f
                while (y < size.height) {
                    drawRect(Color.White.copy(alpha = 0.025f), topLeft = Offset(0f, y), size = GeoSize(size.width, 1f))
                    y += step
                }
            }
            .padding(padding),
        content = content
    )
}

@Composable
fun FczLabel(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    val c = LocalFcz.current
    Text(text.uppercase(), style = FczType.label(11.sp, 1.4.sp), color = color ?: c.muted, maxLines = 1, modifier = modifier)
}

/** Small mono chip inside the display panel. */
@Composable
fun FczDisplayChip(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    val c = LocalFcz.current
    Row(
        modifier.clip(RoundedCornerShape(6.dp)).background(c.displayChip).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(text, style = FczType.num(11.sp), color = c.displayChipInk, maxLines = 1)
        trailing()
    }
}

/** Status chip (LIVE, DUCKED, 2 / 5…). */
@Composable
fun FczChip(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = FczType.label(11.sp, 1.sp),
        color = fg,
        maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 7.dp, vertical = 4.dp)
    )
}

// =================================================================== controls

/** 38×38 outlined square icon button. */
@Composable
fun FczIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true
) {
    val c = LocalFcz.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .size(38.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(if (filled) c.lit else c.keyBg)
            .border(1.5.dp, if (filled) c.lit else c.keyBorder, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) c.onLit else c.ink, modifier = Modifier.size(18.dp))
    }
}

enum class FczButtonStyle { LIT, OUTLINE, GREEN, RED, CYAN, AMBER }

/** Condensed uppercase button. */
@Composable
fun FczButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: FczButtonStyle = FczButtonStyle.LIT,
    enabled: Boolean = true,
    height: Dp = 42.dp,
    fontSize: TextUnit = 14.sp,
    icon: ImageVector? = null
) {
    val c = LocalFcz.current
    val (bg, fg, br) = when (style) {
        FczButtonStyle.LIT -> Triple(c.lit, c.onLit, c.lit)
        FczButtonStyle.OUTLINE -> Triple(c.keyBg, c.ink, c.keyBorder)
        FczButtonStyle.GREEN -> Triple(c.green, c.greenInk, c.green)
        FczButtonStyle.RED -> Triple(c.red, Color.White, c.red)
        FczButtonStyle.CYAN -> Triple(c.cyan, c.cyanInk, c.cyan)
        FczButtonStyle.AMBER -> Triple(c.amberSoft, c.amberText, c.amber)
    }
    val shape = RoundedCornerShape(if (height >= 40.dp) 12.dp else 9.dp)
    Row(
        modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(bg)
            .border(1.5.dp, br, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        Text(text.uppercase(), style = FczType.label(fontSize, 1.sp), color = fg, maxLines = 1)
    }
}

/** Pill segmented control (ALL TRACKS / PLAYLISTS, MP3 / AAC…). */
@Composable
fun <T> FczSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 34.dp,
    enabled: Boolean = true,
    fontSize: TextUnit = 13.sp
) {
    val c = LocalFcz.current
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(13.dp))
            .background(c.segTrack)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(height - 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (on) c.lit else Color.Transparent)
                    .clickable(enabled = enabled, role = Role.Tab) { onSelect(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(label.uppercase(), style = FczType.label(fontSize, 0.8.sp), color = if (on) c.onLit else c.muted, maxLines = 1)
            }
        }
    }
}

/** 46×28 switch: dark track + green knob when on. */
@Composable
fun FczSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
              contentDescription: String? = null) {
    val c = LocalFcz.current
    val desc = contentDescription
    Box(
        modifier
            .size(width = 40.dp, height = 24.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (checked) c.lit else c.keyBorder)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .then(if (desc != null) Modifier.semantics { this.contentDescription = desc } else Modifier)
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(Modifier.size(18.dp).clip(CircleShape).background(if (checked) c.green else Color.White))
    }
}

/** Card row: title + note on the left, switch on the right. */
@Composable
fun FczSwitchRow(title: String, note: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit, showDivider: Boolean,
                 enabled: Boolean = true) {
    val c = LocalFcz.current
    Column {
        if (showDivider) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
        Row(
            Modifier.fillMaxWidth().height(if (note == null) 42.dp else 50.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = FczType.body(13.sp, FontWeight.SemiBold), color = c.ink)
                if (note != null) Text(note, style = FczType.body(11.sp), color = c.muted, maxLines = 2)
            }
            FczSwitch(checked, onCheckedChange, enabled = enabled, contentDescription = title)
        }
    }
}

/** Setup-style navigation row: icon tile, title, subtitle, chevron. */
@Composable
fun FczNavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit, showDivider: Boolean) {
    val c = LocalFcz.current
    Column {
        if (showDivider) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
        Row(
            Modifier.fillMaxWidth().height(50.dp).clickable(role = Role.Button, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(c.bg),
                contentAlignment = Alignment.Center
            ) { Icon(icon, contentDescription = null, tint = c.ink, modifier = Modifier.size(16.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = FczType.body(14.sp, FontWeight.SemiBold), color = c.ink, maxLines = 1)
                Text(subtitle, style = FczType.body(11.sp), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(20.dp))
        }
    }
}

/** Labelled text field (white, 46 dp, mono text). */
@Composable
fun FczField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    password: Boolean = false,
    numeric: Boolean = false,
    placeholder: String = "",
    trailing: @Composable (() -> Unit)? = null
) {
    val c = LocalFcz.current
    val shape = RoundedCornerShape(10.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label.uppercase(), style = FczType.label(11.sp, 1.3.sp), color = c.muted, maxLines = 1)
        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .alpha(if (enabled) 1f else 0.55f)
                .clip(shape)
                .background(c.card)
                .border(1.dp, c.cardBorder, shape)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = FczType.num(13.sp), color = c.faint, maxLines = 1)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = FczType.num(13.sp).copy(color = c.ink),
                    cursorBrush = SolidColor(c.cyanText),
                    visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = when {
                            numeric -> KeyboardType.Number
                            password -> KeyboardType.Password
                            else -> KeyboardType.Uri
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            trailing?.invoke()
        }
    }
}

// =================================================================== faders & meters

/**
 * Horizontal fader (4 dp track, 18 dp knob). Relative drag so the knob never jumps.
 * Position uses an audio taper: p = sqrt(value / maxValue). Double-tap = unity (0 dB).
 */
@Composable
fun FczFaderH(
    value: Float,
    maxValue: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val c = LocalFcz.current
    var local by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(value) { if (!dragging) local = value }
    val onChange by rememberUpdatedState(onValueChange)
    val onFinish by rememberUpdatedState(onValueChangeFinished)
    val p = sqrt((local / maxValue).coerceIn(0f, 1f))
    val desc = contentDescription
    BoxWithConstraints(
        modifier
            .height(28.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .then(if (desc != null) Modifier.semantics { this.contentDescription = desc } else Modifier)
            .pointerInput(maxValue, enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false; onFinish(local) },
                    onDragCancel = { dragging = false; onFinish(local) },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        val travel = (size.width - 18.dp.toPx()).coerceAtLeast(1f)
                        val cur = sqrt((local / maxValue).coerceIn(0f, 1f))
                        val np = (cur + dx / travel).coerceIn(0f, 1f)
                        local = maxValue * np * np
                        onChange(local)
                    }
                )
            }
            .pointerInput(maxValue, enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onDoubleTap = {
                    local = 1f.coerceAtMost(maxValue)
                    onChange(local)
                    onFinish(local)
                })
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val travel = maxWidth - 18.dp
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.track))
        Box(Modifier.width(travel * p + 9.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.ink))
        Box(
            Modifier
                .offset(x = travel * p)
                .size(18.dp)
                .shadow(2.dp, RoundedCornerShape(6.dp))
                .clip(RoundedCornerShape(6.dp))
                .background(c.knob)
                .border(1.dp, c.knobBorder, RoundedCornerShape(6.dp))
        )
    }
}

/** Vertical fader for the Mixer (30×18 cap, 4 dp track). */
@Composable
fun FczFaderV(
    value: Float,
    maxValue: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    capLine: Color? = null,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val c = LocalFcz.current
    var local by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(value) { if (!dragging) local = value }
    val onChange by rememberUpdatedState(onValueChange)
    val onFinish by rememberUpdatedState(onValueChangeFinished)
    val p = sqrt((local / maxValue).coerceIn(0f, 1f))
    val desc = contentDescription
    BoxWithConstraints(
        modifier
            .width(32.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .then(if (desc != null) Modifier.semantics { this.contentDescription = desc } else Modifier)
            .pointerInput(maxValue, enabled) {
                if (!enabled) return@pointerInput
                detectVerticalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false; onFinish(local) },
                    onDragCancel = { dragging = false; onFinish(local) },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        val travel = (size.height - 18.dp.toPx()).coerceAtLeast(1f)
                        val cur = sqrt((local / maxValue).coerceIn(0f, 1f))
                        val np = (cur - dy / travel).coerceIn(0f, 1f)
                        local = maxValue * np * np
                        onChange(local)
                    }
                )
            }
            .pointerInput(maxValue, enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onDoubleTap = {
                    local = 1f.coerceAtMost(maxValue)
                    onChange(local)
                    onFinish(local)
                })
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        val travel = maxHeight - 18.dp
        Box(Modifier.width(4.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(c.track))
        Box(Modifier.width(4.dp).height(travel * p + 9.dp).clip(RoundedCornerShape(2.dp)).background(c.ink))
        Box(
            Modifier
                .offset(y = -(travel * p))
                .size(width = 30.dp, height = 18.dp)
                .shadow(3.dp, RoundedCornerShape(5.dp))
                .clip(RoundedCornerShape(5.dp))
                .background(c.knob)
                .border(1.dp, c.knobBorder, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(width = 18.dp, height = 2.dp).background(capLine ?: c.ink))
        }
    }
}

/** Segmented horizontal LED meter for the dark display (green → amber past −18 dB, red past −6). */
@Composable
fun FczDisplayMeter(level: Float, peakHold: Float, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val c = LocalFcz.current
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(2.dp))
            .background(c.displayChip)
            .drawBehind {
                val f = fczMeterFrac(level)
                val w = size.width
                val seg = 4.dp.toPx()
                val gap = 1.dp.toPx()
                var x = 0f
                while (x < w * f) {
                    val pos = x / w
                    val col = when {
                        pos > 0.9f -> c.redDisplay
                        pos > 0.7f -> c.amber
                        else -> c.green
                    }
                    drawRect(col, topLeft = Offset(x, 0f), size = GeoSize(minOf(seg, w * f - x), size.height))
                    x += seg + gap
                }
                val hf = fczMeterFrac(peakHold)
                if (hf > 0.02f) {
                    drawRect(
                        if (hf > 0.7f) c.amber else c.displayInk,
                        topLeft = Offset(w * hf - 1.dp.toPx(), 0f),
                        size = GeoSize(2.dp.toPx(), size.height)
                    )
                }
            }
    )
}

/** Thin bar meter for light cards (channel cards). */
@Composable
fun FczMiniMeter(level: Float, modifier: Modifier = Modifier, color: Color? = null) {
    val c = LocalFcz.current
    val f = fczMeterFrac(level)
    Box(modifier.height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.segTrack)) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(f)
                .background(color ?: if (f > 0.9f) c.red else if (f > 0.7f) c.amber else c.meterGreen)
        )
    }
}

/** Vertical LED meter in a dark window (Mixer strips). */
@Composable
fun FczMeterV(level: Float, modifier: Modifier = Modifier, active: Boolean = true) {
    val c = LocalFcz.current
    Box(
        modifier
            .width(8.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xFF1C1E22))
            .drawBehind {
                if (!active) return@drawBehind
                val f = fczMeterFrac(level)
                val h = size.height
                val seg = 3.dp.toPx()
                val gap = 1.dp.toPx()
                var y = h
                while (y > h * (1f - f)) {
                    val pos = 1f - y / h
                    val col = when {
                        pos > 0.9f -> c.redDisplay
                        pos > 0.7f -> c.amber
                        else -> c.green
                    }
                    val top = maxOf(y - seg, h * (1f - f))
                    drawRect(col, topLeft = Offset(0f, top), size = GeoSize(size.width, y - top))
                    y -= seg + gap
                }
            }
    )
}

// =================================================================== slide to confirm

enum class FczSlideKind { GO, END }

/**
 * Slide-to-confirm transport. GO: green handle slides right. END: red handle slides left.
 * Fires only when dragged past 85 %; release earlier and it springs back.
 */
@Composable
fun FczSlideToConfirm(
    title: String,
    subtitle: String,
    kind: FczSlideKind,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val c = LocalFcz.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val confirm by rememberUpdatedState(onConfirm)
    val density = LocalDensity.current
    val trackBg = if (kind == FczSlideKind.GO) c.display else Color(0xFF2A1513)
    val handle = if (kind == FczSlideKind.GO) c.green else c.redDisplay
    val titleColor = if (kind == FczSlideKind.GO) Color(0xFFE8EAED) else Color(0xFFFFB3AD)
    val subColor = if (kind == FczSlideKind.GO) Color(0xFF8A909A) else Color(0xFFC98E89)
    BoxWithConstraints(
        modifier
            .height(50.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(14.dp))
            .background(trackBg)
            .semantics {
                this.contentDescription = "$title. $subtitle"
                role = Role.Button
            }
    ) {
        val handlePx = with(density) { 42.dp.toPx() }
        val padPx = with(density) { 4.dp.toPx() }
        val travelPx = (constraints.maxWidth - handlePx - padPx * 2).coerceAtLeast(1f)
        val f = progress.value
        Row(
            Modifier.fillMaxSize().padding(start = if (kind == FczSlideKind.GO) 56.dp else 14.dp, end = if (kind == FczSlideKind.GO) 10.dp else 56.dp)
                .alpha(1f - f * 0.8f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title.uppercase(), style = FczType.label(15.sp, 1.4.sp), color = titleColor, maxLines = 1)
                Text(subtitle, style = FczType.num(10.sp), color = subColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val x = if (kind == FczSlideKind.GO) padPx + travelPx * f else padPx + travelPx * (1f - f)
        Box(
            Modifier
                .offset { IntOffset(x.roundToInt(), padPx.roundToInt()) }
                .size(42.dp)
                .shadow(6.dp, RoundedCornerShape(11.dp), ambientColor = handle, spotColor = handle)
                .clip(RoundedCornerShape(11.dp))
                .background(handle)
                .pointerInput(kind, enabled, travelPx) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (progress.value >= 0.85f) {
                                    progress.animateTo(1f, tween(80))
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    confirm()
                                    progress.snapTo(0f)
                                } else {
                                    progress.animateTo(0f, tween(220))
                                }
                            }
                        },
                        onDragCancel = { scope.launch { progress.animateTo(0f, tween(220)) } },
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            val delta = if (kind == FczSlideKind.GO) dx else -dx
                            scope.launch { progress.snapTo((progress.value + delta / travelPx).coerceIn(0f, 1f)) }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (kind == FczSlideKind.GO) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = c.greenInk, modifier = Modifier.size(22.dp))
            } else {
                Box(Modifier.size(13.dp).clip(RoundedCornerShape(3.dp)).background(Color.White))
            }
        }
    }
}

// =================================================================== album art

private object FczArtCache {
    /** Capped by bytes (12 MB), not by count, so big embedded covers can't balloon memory. */
    val images = object : LruCache<String, ImageBitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    val missing: MutableSet<String> = ConcurrentHashMap.newKeySet()
}

private fun loadAlbumArt(context: Context, uri: String, albumArtUri: String?, sizePx: Int): ImageBitmap? {
    if (!albumArtUri.isNullOrBlank()) {
        try {
            val bmp = context.contentResolver.loadThumbnail(Uri.parse(albumArtUri), Size(sizePx, sizePx), null)
            return bmp.asImageBitmap()
        } catch (_: Exception) {
        }
    }
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(context, Uri.parse(uri))
        val bytes = r.embeddedPicture ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= sizePx && bounds.outHeight / (sample * 2) >= sizePx) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scaled = if (decoded.width > sizePx || decoded.height > sizePx) {
            val k = sizePx.toFloat() / maxOf(decoded.width, decoded.height)
            android.graphics.Bitmap.createScaledBitmap(decoded, (decoded.width * k).toInt().coerceAtLeast(1),
                (decoded.height * k).toInt().coerceAtLeast(1), true).also { if (it !== decoded) decoded.recycle() }
        } else decoded
        scaled.asImageBitmap()
    } catch (_: Exception) {
        null
    } finally {
        try {
            r.release()
        } catch (_: Exception) {
        }
    }
}

/** Embedded cover art for a track (cached), or null while loading / when the file has none. */
@Composable
fun rememberAlbumArt(uri: String, albumArtUri: String? = null, sizePx: Int = 160): ImageBitmap? {
    val context = LocalContext.current
    val key = albumArtUri ?: uri
    val art by produceState(initialValue = FczArtCache.images.get(key), key) {
        if (value != null || key.isBlank() || key in FczArtCache.missing) return@produceState
        val loaded = withContext(Dispatchers.IO) { loadAlbumArt(context, uri, albumArtUri, sizePx) }
        if (loaded != null) {
            FczArtCache.images.put(key, loaded)
            value = loaded
        } else {
            FczArtCache.missing.add(key)
        }
    }
    return art
}

/** Square cover tile: real artwork when the file has it, otherwise a coloured tile with a note icon. */
@Composable
fun FczAlbumArt(
    uri: String,
    title: String,
    modifier: Modifier = Modifier,
    albumArtUri: String? = null,
    size: Dp = 40.dp,
    radius: Dp = 10.dp,
    overlay: @Composable (() -> Unit)? = null
) {
    val art = rememberAlbumArt(uri, albumArtUri)
    Box(
        modifier.size(size).clip(RoundedCornerShape(radius)).background(fczArtColor(title.ifBlank { uri })),
        contentAlignment = Alignment.Center
    ) {
        if (art != null) {
            Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (overlay == null) {
            Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.75f),
                modifier = Modifier.size(size * 0.42f))
        }
        if (overlay != null) {
            if (art != null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
            overlay()
        }
    }
}

/** Equaliser bars for the playing track: bounce while [animate] is true, rest low when paused. */
@Composable
fun FczPlayingBars(modifier: Modifier = Modifier, color: Color? = null, animate: Boolean = true, height: Dp = 14.dp) {
    val c = LocalFcz.current
    val col = color ?: c.green
    // Paused bars are static: no infinite animation running (saves CPU/battery while idle).
    val fractions: List<Float> = if (animate) animatedBarFractions() else listOf(0.35f, 0.6f, 0.25f, 0.45f)
    Row(modifier.height(height), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        fractions.forEach { f ->
            Box(Modifier.width(3.dp).fillMaxHeight(f).clip(RoundedCornerShape(1.dp)).background(col))
        }
    }
}

@Composable
private fun animatedBarFractions(): List<Float> {
    val transition = rememberInfiniteTransition(label = "bars")
    return listOf(520, 380, 610, 450).mapIndexed { i, d ->
        transition.animateFloat(
            initialValue = 0.2f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(d, delayMillis = i * 70, easing = LinearEasing), AnimRepeatMode.Reverse),
            label = "bar$i"
        ).value
    }
}

/** Formats a track length; unknown lengths show "--:--" instead of a misleading 00:00. */
fun fczDur(ms: Long): String = if (ms <= 0L) "--:--" else fczMinSec(ms)

// =================================================================== seek bar

/**
 * Track seek bar: 32 dp touch height, 4 dp track, 14 dp thumb. Drag or tap anywhere to seek;
 * the thumb follows the finger and the seek is sent on release.
 */
@Composable
fun FczSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onDisplay: Boolean = false
) {
    val c = LocalFcz.current
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val dur by rememberUpdatedState(durationMs)
    val frac = dragFrac ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val trackCol = if (onDisplay) c.displayChip else c.track
    val fillCol = if (onDisplay) c.displayInk else c.ink
    BoxWithConstraints(
        modifier
            .height(32.dp)
            .semantics { this.contentDescription = "Seek" }
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    if (dur > 0 && size.width > 0) seek(((o.x / size.width).coerceIn(0f, 1f) * dur).toLong())
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> if (dur > 0) dragFrac = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragFrac?.let { f -> if (dur > 0) seek((f * dur).toLong()) }
                        dragFrac = null
                    },
                    onDragCancel = { dragFrac = null },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        val cur = dragFrac ?: return@detectHorizontalDragGestures
                        dragFrac = (cur + dx / size.width).coerceIn(0f, 1f)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val w = maxWidth
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(trackCol))
        Box(Modifier.width(w * frac).height(4.dp).clip(RoundedCornerShape(2.dp)).background(fillCol))
        val thumb = if (dragFrac != null) 18.dp else 14.dp
        Box(
            Modifier
                .offset(x = (w * frac - thumb / 2).coerceIn(0.dp, w - thumb))
                .size(thumb)
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(fillCol)
        )
    }
}

// =================================================================== brand

/** FCZ (FriendChatZone) mark, redrawn as a crisp vector: blue framed "FCZ" with chat bubbles. */
@Composable
fun FczLogoMark(modifier: Modifier = Modifier, height: Dp = 34.dp) {
    val blue = Color(0xFF0D7BE6)
    val sky = Color(0xFF39B6F5)
    val c = LocalFcz.current
    Box(modifier.size(width = height * 1.45f, height = height), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val sw = h * 0.07f
            val left = w * 0.12f
            val top = h * 0.14f
            drawRoundRect(
                color = if (c.isDark) Color(0xFF13243A) else Color(0xFFEAF6FE),
                topLeft = Offset(left, top),
                size = GeoSize(w - left * 2, h - top * 2),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.16f)
            )
            drawRoundRect(
                color = sky,
                topLeft = Offset(left, top),
                size = GeoSize(w - left * 2, h - top * 2),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.16f),
                style = Stroke(sw)
            )
            // chat bubble top-left
            val bw = w * 0.30f
            val bh = h * 0.30f
            drawRoundRect(sky, topLeft = Offset(0f, 0f), size = GeoSize(bw, bh),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bh * 0.3f))
            val tail = Path().apply {
                moveTo(bw * 0.25f, bh * 0.95f); lineTo(bw * 0.22f, bh * 1.35f); lineTo(bw * 0.55f, bh * 0.95f); close()
            }
            drawPath(tail, sky)
            for (k in 0..2) drawCircle(Color.White, radius = bh * 0.09f, center = Offset(bw * (0.28f + k * 0.22f), bh * 0.5f))
            // chat bubble bottom-right
            val bx = w - bw * 0.85f
            val by = h - bh
            drawRoundRect(blue, topLeft = Offset(bx, by), size = GeoSize(bw * 0.85f, bh),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bh * 0.3f))
            val tail2 = Path().apply {
                moveTo(bx + bw * 0.55f, by + bh * 0.05f); lineTo(bx + bw * 0.65f, by - bh * 0.35f); lineTo(bx + bw * 0.30f, by + bh * 0.05f); close()
            }
            drawPath(tail2, blue)
        }
        Text(
            "FCZ",
            style = TextStyle(
                fontFamily = ConsoleType.Cond, fontWeight = FontWeight.Bold,
                fontSize = (height.value * 0.50f).sp, lineHeight = (height.value * 0.50f).sp, letterSpacing = 0.5.sp
            ),
            color = if (c.isDark) Color(0xFF6CC8FA) else blue,
            textAlign = TextAlign.Center
        )
    }
}

/** Small Pakistan flag (3:2): white hoist, green field, crescent and star. */
@Composable
fun FczPakistanFlag(modifier: Modifier = Modifier, width: Dp = 18.dp) {
    Canvas(modifier.size(width = width, height = width * (2f / 3f)).clip(RoundedCornerShape(2.dp))) {
        val w = size.width
        val h = size.height
        val green = Color(0xFF01411C)
        drawRect(green)
        drawRect(Color.White, size = GeoSize(w * 0.25f, h))
        val cx = w * 0.625f
        val cy = h * 0.5f
        drawCircle(Color.White, radius = h * 0.31f, center = Offset(cx, cy))
        drawCircle(green, radius = h * 0.27f, center = Offset(cx + h * 0.08f, cy - h * 0.07f))
        // five-point star in the crescent mouth
        val sx = cx + h * 0.15f
        val sy = cy - h * 0.13f
        val ro = h * 0.11f
        val ri = ro * 0.42f
        val star = Path()
        for (k in 0 until 10) {
            val r = if (k % 2 == 0) ro else ri
            val a = Math.toRadians((-90.0 + 36.0 * k) - 30.0)
            val x = sx + (r * kotlin.math.cos(a)).toFloat()
            val y = sy + (r * kotlin.math.sin(a)).toFloat()
            if (k == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        drawPath(star, Color.White)
    }
}

// =================================================================== bottom navigation

enum class FczTab(val label: String, val icon: ImageVector) {
    LIVE("Live", Icons.Default.GraphicEq),
    LIBRARY("Library", Icons.Default.LibraryMusic),
    MIXER("Mixer", Icons.Default.Tune),
    SETUP("Setup", Icons.Default.Settings)
}

/**
 * Icon-only bottom bar: LIVE · LIBRARY · [ big GO LIVE / END button ] · MIXER · SETUP.
 * Offline: tap the centre button to go live. On air / connecting: tap asks before ending.
 */
@Composable
fun FczBottomNav(
    selected: FczTab?,
    onSelect: (FczTab) -> Unit,
    modifier: Modifier = Modifier,
    liveDot: Boolean = false,
    air: com.fczcaster.core.model.ConnectionStatus = com.fczcaster.core.model.ConnectionStatus.OFFLINE,
    onGoLive: () -> Unit = {},
    onEnd: () -> Unit = {}
) {
    val c = LocalFcz.current
    var confirmEnd by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().background(c.navBg)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.cardBorder))
            Row(Modifier.fillMaxWidth().navigationBarsPadding().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                val tabs = FczTab.entries
                tabs.forEachIndexed { index, tab ->
                    if (index == 2) Spacer(Modifier.width(76.dp))
                    NavTabIcon(tab, tab == selected, tab == FczTab.LIVE && liveDot, { onSelect(tab) }, Modifier.weight(1f))
                }
            }
        }
        AirButton(
            air = air,
            onClick = {
                if (air == com.fczcaster.core.model.ConnectionStatus.OFFLINE) onGoLive() else confirmEnd = true
            },
            modifier = Modifier.align(Alignment.TopCenter).offset(y = (-20).dp)
        )
    }
    if (confirmEnd) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = {
                Text(if (air == com.fczcaster.core.model.ConnectionStatus.LIVE) "End the show?" else "Cancel connecting?")
            },
            text = { Text("Listeners will be disconnected from the stream.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { confirmEnd = false; onEnd() }) {
                    Text(if (air == com.fczcaster.core.model.ConnectionStatus.LIVE) "End show" else "Stop", color = c.red)
                }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmEnd = false }) { Text("Keep going") } }
        )
    }
}

@Composable
private fun NavTabIcon(tab: FczTab, on: Boolean, dot: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = LocalFcz.current
    Box(
        modifier
            .fillMaxHeight()
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.contentDescription = tab.label },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(width = 48.dp, height = 32.dp).clip(RoundedCornerShape(10.dp))
                .background(if (on) c.segTrack else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Box {
                Icon(tab.icon, contentDescription = null, tint = if (on) c.ink else c.faint, modifier = Modifier.size(22.dp))
                if (dot) {
                    Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(8.dp)
                            .clip(CircleShape).background(c.red)
                    )
                }
            }
        }
    }
}

/** The big round centre button: green GO (offline), amber while linking, red stop when on air. */
@Composable
private fun AirButton(air: com.fczcaster.core.model.ConnectionStatus, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalFcz.current
    val (fill, desc) = when (air) {
        com.fczcaster.core.model.ConnectionStatus.OFFLINE -> c.green to "Go live"
        com.fczcaster.core.model.ConnectionStatus.CONNECTING -> c.amber to "Connecting. Tap to cancel"
        com.fczcaster.core.model.ConnectionStatus.LIVE -> c.red to "On air. Tap to end the show"
    }
    Box(
        modifier
            .size(66.dp)
            .clip(CircleShape)
            .background(c.navBg)
            .padding(5.dp)
            .shadow(8.dp, CircleShape, ambientColor = fill, spotColor = fill)
            .clip(CircleShape)
            .background(fill)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        when (air) {
            com.fczcaster.core.model.ConnectionStatus.OFFLINE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(22.dp)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val sw = size.width * 0.1f
                    drawCircle(c.greenInk, radius = size.width * 0.12f, center = Offset(cx, cy))
                    listOf(0.30f, 0.47f).forEach { r ->
                        val rad = size.width * r
                        val tl = Offset(cx - rad, cy - rad)
                        val sz = GeoSize(rad * 2, rad * 2)
                        drawArc(c.greenInk, 135f, 90f, false, topLeft = tl, size = sz,
                            style = Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        drawArc(c.greenInk, -45f, 90f, false, topLeft = tl, size = sz,
                            style = Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                }
                Text("GO LIVE", style = FczType.label(9.sp, 0.8.sp), color = c.greenInk)
            }
            com.fczcaster.core.model.ConnectionStatus.CONNECTING -> androidx.compose.material3.CircularProgressIndicator(
                Modifier.size(24.dp), color = c.amberInk, strokeWidth = 3.dp
            )
            com.fczcaster.core.model.ConnectionStatus.LIVE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(16.dp).clip(RoundedCornerShape(3.dp)).background(Color.White))
                Spacer(Modifier.height(3.dp))
                Text("END", style = FczType.label(9.sp, 0.8.sp), color = Color.White)
            }
        }
    }
}

/**
 * Round presenter photo loaded from a file in app storage (cached by path); initials when
 * there's no photo yet. A new photo is saved under a new file name, so the cache never shows a stale one.
 */
@Composable
fun FczAvatar(photoPath: String, name: String, modifier: Modifier = Modifier, size: Dp = 52.dp, ring: Color? = null) {
    val c = LocalFcz.current
    val px = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(64)
    val photo by produceState<ImageBitmap?>(initialValue = FczArtCache.images.get("avatar:$photoPath"), photoPath) {
        if (value != null || photoPath.isBlank()) return@produceState
        val loaded = withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(photoPath, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
                BitmapFactory.decodeFile(photoPath, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
        if (loaded != null) FczArtCache.images.put("avatar:$photoPath", loaded)
        value = loaded
    }
    val initials = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "RJ" }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(fczArtColor(name.ifBlank { "RJ" }))
            .then(if (ring != null) Modifier.border(2.dp, ring, CircleShape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        val img = photo
        if (img != null) {
            Image(img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(initials, style = FczType.label((size.value * 0.36f).sp, 0.5.sp), color = Color.White)
        }
    }
}

/** Divider used inside cards. */
@Composable
fun FczHairline(modifier: Modifier = Modifier) {
    val c = LocalFcz.current
    Box(modifier.fillMaxWidth().height(1.dp).background(c.hairline))
}

@Composable
fun FczSpacer(height: Dp) = Spacer(Modifier.height(height))
