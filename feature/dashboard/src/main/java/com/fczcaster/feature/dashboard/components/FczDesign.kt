package com.fczcaster.feature.dashboard.components

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AccentColor
import com.fczcaster.core.model.LightTint
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// =================================================================== tokens

/**
 * FCZcaster palette. Light is a soft tint (Ice blue by default, Sand, Lilac: never pure white),
 * dark is Slate (mid grey).
 * Every screen has one dark [display] panel as its focal point. Signal colours are functional:
 * green = safe / go, amber = headroom / ducked, red = clip / on air, cyan = active toggle.
 */
@Immutable
data class FczColors(
    val isDark: Boolean,
    val bg: Color,
    /** Bottom end of the page background wash. */
    val bg2: Color,
    val card: Color,
    val cardBorder: Color,
    val segTrack: Color,
    val raised: Color,
    val ink: Color,
    /** Labels that sit directly on the page background. */
    val soft: Color,
    val muted: Color,
    val faint: Color,
    val hairline: Color,
    val keyBorder: Color,
    val keyBg: Color,
    val navBg: Color,
    /** See-through tint of the floating footer. */
    val glass: Color,
    /** Light catching the top edge of a card or key. */
    val edge: Color,
    val track: Color,
    val knob: Color,
    val knobBorder: Color,
    val lit: Color,
    /** Side of a pressed-down main key (its thickness). */
    val litDepth: Color,
    val onLit: Color,
    val display: Color,
    val displayHi: Color,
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
    /** Shared by every theme: the black display panel, signal colours and the metal fader caps. */
    private fun build(
        dark: Boolean, bg: Long, bg2: Long, card: Long, hi: Long, hi2: Long, line: Long,
        ink: Long, soft: Long, mute: Long, acc: Long, ok: Long, well: Long, edge: Long, glass: Long
    ) = FczColors(
        isDark = dark,
        bg = Color(bg),
        bg2 = Color(bg2),
        card = Color(card),
        cardBorder = Color(line).copy(alpha = 0.55f),
        segTrack = Color(hi),
        raised = Color(hi2),
        ink = Color(ink),
        soft = Color(soft),
        muted = Color(mute),
        faint = Color(mute),
        hairline = Color(line).copy(alpha = 0.38f),
        keyBorder = Color(line),
        // Keys stand a shade above the card they sit on.
        keyBg = if (dark) Color(hi) else androidx.compose.ui.graphics.lerp(Color(card), Color.White, 0.4f),
        navBg = Color(card),
        glass = Color(glass),
        edge = Color(edge),
        track = Color(well),
        knob = Color(0xFFF7F9FB),
        knobBorder = Color(line),
        lit = Color(0xFF0A66C2),
        litDepth = Color(0xFF053F7C),
        onLit = Color(0xFFFFFFFF),
        display = Color(0xFF15171B),
        displayHi = Color(0xFF2A2E35),
        displayInk = Color(0xFFF5F6F8),
        displayDim = Color(0xFFB9BFC9),
        displayFaint = Color(0xFF8A97A5),
        displayChip = Color(0xFF30353E),
        displayChipInk = Color(0xFFD5D9DF),
        displayLine = Color(0xFF353A43),
        displayCyan = Color(0xFF7FD0FF),
        green = Color(0xFF35C480),
        greenInk = Color(0xFF06291A),
        greenSoft = if (dark) Color(0xFF2B4639) else Color(0xFFCDEBDB),
        greenText = Color(ok),
        amber = Color(0xFFFFC93C),
        amberInk = Color(0xFF3B2700),
        amberSoft = if (dark) Color(0xFF4A4127) else Color(0xFFFBE7B6),
        amberText = if (dark) Color(0xFFFFD257) else Color(0xFF694200),
        red = Color(0xFFCF2F29),
        redSoft = if (dark) Color(0xFF4F3032) else Color(0xFFF8D8D4),
        redText = if (dark) Color(0xFFFFB3AD) else Color(0xFF9E1B15),
        redDisplay = Color(0xFFFF5C50),
        cyan = Color(0xFF0A66C2),
        cyanInk = Color(0xFFFFFFFF),
        cyanText = Color(acc),
        meterGreen = Color(0xFF35C480)
    )

    val Ice = build(false, 0xFFD9E5F2, 0xFFB4C9E1, 0xFFE9F0F8, 0xFFD5E1EE, 0xFFBCCEE1, 0xFF9FB5CE,
        0xFF0F1A27, 0xFF334358, 0xFF47586D, 0xFF0A5CB0, 0xFF0B5F33, 0x240F1A27, 0xA6FFFFFF, 0x80E4EEFA)
    val Sand = build(false, 0xFFEEE3D0, 0xFFD5C3A5, 0xFFF5ECDC, 0xFFE7DAC2, 0xFFD3C2A2, 0xFFB9A580,
        0xFF1D1810, 0xFF4A4131, 0xFF605542, 0xFF0A5CB0, 0xFF0B5F33, 0x221D1810, 0x94FFFFFF, 0x80FBF1DF)
    val Lilac = build(false, 0xFFE3DDF3, 0xFFC2B7E1, 0xFFEEE9F9, 0xFFDCD4F0, 0xFFC6BBE3, 0xFFA89ACC,
        0xFF191528, 0xFF403959, 0xFF554D71, 0xFF0A56A8, 0xFF0B5F33, 0x22191528, 0x9CFFFFFF, 0x80EEE8FD)
    val Slate = build(true, 0xFF30363F, 0xFF20242A, 0xFF3A414B, 0xFF464E5A, 0xFF57606D, 0xFF282D34,
        0xFFF0F2F5, 0xFFC3C9D2, 0xFFA9B0BB, 0xFF74C4FF, 0xFF5BE39B, 0x66000000, 0x2BFFFFFF, 0x804A535F)

    /**
     * Theme palette with the user's accent on the main buttons. Blue keeps the exact sample
     * colours; signal colours (green / amber / red) never change.
     */
    fun of(tint: LightTint, dark: Boolean, accent: AccentColor): FczColors {
        val base = if (dark) Slate else when (tint) {
            LightTint.ICE -> Ice
            LightTint.SAND -> Sand
            LightTint.LILAC -> Lilac
        }
        val (main, depth, light) = when (accent) {
            AccentColor.OCEAN -> return base
            AccentColor.TEAL -> Triple(Color(0xFF07617E), Color(0xFF033B4D), Color(0xFF7FD3EA))
            AccentColor.PURPLE -> Triple(Color(0xFF6A3FA0), Color(0xFF40216A), Color(0xFFCDB2F0))
            AccentColor.CRIMSON -> Triple(Color(0xFFB8213A), Color(0xFF6F1021), Color(0xFFFFA9B4))
            AccentColor.EMERALD -> Triple(Color(0xFF18734A), Color(0xFF0C4229), Color(0xFF7FE0B0))
            AccentColor.SUNSET -> Triple(Color(0xFFA9560C), Color(0xFF663103), Color(0xFFFFC38A))
        }
        return base.copy(
            lit = main, litDepth = depth, cyan = main,
            cyanText = if (dark) light else androidx.compose.ui.graphics.lerp(main, Color.Black, 0.12f),
            displayCyan = light
        )
    }
}

/** Provided once by the app theme; every screen reads it. */
val LocalFcz = staticCompositionLocalOf { FczPalettes.Ice }

/** The palette of the current theme (kept as a function so every screen can stay as it is). */
@Composable
@ReadOnlyComposable
fun fczColorsForTheme(): FczColors = LocalFcz.current

/** Text styles: condensed headings/labels (Barlow Condensed), Barlow for text, steady-width numerals. */
object FczType {
    fun heading(size: TextUnit = 34.sp) =
        TextStyle(fontFamily = ConsoleType.Cond, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = (size.value * 1.06f).sp)

    fun label(size: TextUnit = 12.sp, tracking: TextUnit = 0.sp, weight: FontWeight = FontWeight.Bold) =
        TextStyle(fontFamily = ConsoleType.Cond, fontWeight = weight, fontSize = size, lineHeight = (size.value * 1.1f).sp,
            letterSpacing = (tracking.value * 0.2f).sp)

    fun num(size: TextUnit = 11.sp, weight: FontWeight = FontWeight.Medium) =
        TextStyle(
            fontFamily = ConsoleType.Text,
            fontWeight = weight,
            fontSize = size,
            lineHeight = (size.value * 1.15f).sp,
            fontFeatureSettings = "tnum"
        )

    fun body(size: TextUnit = 14.sp, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = ConsoleType.Text, fontWeight = weight, fontSize = size, lineHeight = (size.value * 1.35f).sp)
}

// =================================================================== helpers

fun fczGainDb(linear: Float): String {
    if (linear <= 0.0005f) return "-∞ dB"
    val db = 20f * log10(linear)
    return (if (db >= 0f) "+" else "") + "%.1f dB".format(db)
}

/** Linear amplitude → 0..1 on a −60..0 dBFS scale. */
fun fczMeterFrac(linear: Float): Float {
    if (!(linear > 0.000_001f)) return 0f // also catches NaN from a broken audio frame
    return ((20f * log10(linear) + 60f) / 60f).coerceIn(0f, 1f)
}

/** A finite number, or 0. Rounding NaN crashes. */
fun fczSafe(v: Float): Float = if (v.isFinite()) v else 0f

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

/** Top-level screen title ("Library", "Mixer"…), with optional action buttons on the right. */
@Composable
fun FczTitleBar(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val c = LocalFcz.current
    Row(
        modifier.fillMaxWidth().fczEnter().padding(top = 8.dp).height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = FczType.heading(29.sp), color = c.ink, modifier = Modifier.weight(1f), maxLines = 1)
        actions()
    }
}

/** Sub-screen header with a back button ("Broadcast server", "About"…). */
@Composable
fun FczBackBar(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val c = LocalFcz.current
    Row(
        modifier.fillMaxWidth().fczEnter().padding(top = 8.dp).height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FczIconButton(FczIcons.Back, "Back", onBack)
        Text(title, style = FczType.heading(26.sp), color = c.ink, modifier = Modifier.weight(1f), maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** Raised card: light on its top edge, soft shadow under it, springs in when the page opens. */
@Composable
fun FczCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(10.dp),
    radius: Dp = 20.dp,
    border: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalFcz.current
    Column(
        modifier.fczEnter().fczSurface(c, radius, border).padding(padding),
        content = content
    )
}

/** The raised card look without the layout, for rows and lists. */
fun Modifier.fczSurface(c: FczColors, radius: Dp = 20.dp, border: Color? = null): Modifier {
    val shape = RoundedCornerShape(radius)
    val shade = Color(0xFF16171A).copy(alpha = if (c.isDark) 0.7f else 0.4f)
    return this
        .shadow(5.dp, shape, ambientColor = shade, spotColor = shade)
        .clip(shape)
        .background(c.card)
        .border(if (border != null) 2.dp else 1.dp, border ?: c.cardBorder.copy(alpha = c.cardBorder.alpha * 0.5f), shape)
        .fczEdge(c, radius)
}

/** The black "instrument display" panel, lit from the left. One per screen. */
@Composable
fun FczDisplay(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(12.dp),
    radius: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalFcz.current
    Column(
        modifier.fczEnter().fczDisplaySurface(c, radius).padding(padding),
        content = content
    )
}

fun Modifier.fczDisplaySurface(c: FczColors, radius: Dp = 20.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .shadow(8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.6f), spotColor = Color.Black.copy(alpha = 0.6f))
        .clip(shape)
        .background(Brush.linearGradient(listOf(c.displayHi, c.display)))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.03f))), shape)
}

@Composable
fun FczLabel(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    val c = LocalFcz.current
    Text(text, style = FczType.label(16.sp), color = color ?: c.soft, maxLines = 1, modifier = modifier)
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

/** Status pill (Live, Ducked, 2 in call…). Hops when its text changes. */
@Composable
fun FczChip(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    val motion = LocalFczMotion.current
    val pop = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(text) {
        if (first[0]) {
            first[0] = false
        } else if (motion) {
            pop.snapTo(0.6f)
            pop.animateTo(1f, tween(420, easing = FczSpringEasing))
        }
    }
    Text(
        text,
        style = FczType.label(12.5.sp),
        color = fg,
        maxLines = 1,
        modifier = modifier
            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
            .clip(CircleShape).background(bg).padding(horizontal = 8.dp, vertical = 2.5.dp)
    )
}

// =================================================================== controls

/** Small square 3D key with an icon. */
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
    FczKey(
        onClick, modifier.size(width = 36.dp, height = 38.dp),
        face = if (filled) c.lit else c.keyBg, side = if (filled) c.litDepth else c.keyBorder,
        enabled = enabled, contentDescription = contentDescription
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) c.onLit else c.ink, modifier = Modifier.size(18.dp))
    }
}

/** Round 3D key (previous, next, play…). */
@Composable
fun FczRoundKey(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    main: Boolean = false,
    tint: Color? = null,
    spinIcon: Boolean = false
) {
    val c = LocalFcz.current
    val motion = LocalFczMotion.current
    // Play ↔ pause: the new icon twists in.
    val turn = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(icon) {
        if (first[0]) {
            first[0] = false
        } else if (motion && spinIcon) {
            turn.snapTo(0f)
            turn.animateTo(1f, tween(480, easing = FczSpringEasing))
        }
    }
    FczKey(
        onClick, modifier.size(width = size, height = size + 3.dp),
        face = if (main) c.lit else c.keyBg, side = if (main) c.litDepth else c.keyBorder,
        radius = size / 2, contentDescription = contentDescription
    ) {
        Icon(
            icon, contentDescription = null, tint = tint ?: if (main) c.onLit else c.ink,
            modifier = Modifier.size(size * 0.5f).graphicsLayer {
                rotationZ = -90f * (1f - turn.value)
                val k = 0.3f + 0.7f * turn.value
                scaleX = k
                scaleY = k
            }
        )
    }
}

enum class FczButtonStyle { LIT, OUTLINE, GREEN, RED, CYAN, AMBER }

/** 3D key with text. Heights are capped so no button gets bulky. */
@Composable
fun FczButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: FczButtonStyle = FczButtonStyle.LIT,
    enabled: Boolean = true,
    height: Dp = 40.dp,
    fontSize: TextUnit = 14.sp,
    icon: ImageVector? = null
) {
    val c = LocalFcz.current
    val (bg, fg, side) = when (style) {
        FczButtonStyle.LIT, FczButtonStyle.CYAN -> Triple(c.lit, c.onLit, c.litDepth)
        FczButtonStyle.OUTLINE -> Triple(c.keyBg, c.ink, c.keyBorder)
        FczButtonStyle.GREEN -> Triple(c.green, c.greenInk, Color(0xFF1C8353))
        FczButtonStyle.RED, FczButtonStyle.AMBER -> Triple(c.red, Color.White, Color(0xFF86170F))
    }
    val h = height.coerceAtMost(42.dp)
    val small = h < 34.dp
    FczKey(
        onClick, modifier.height(h), face = bg, side = side,
        radius = if (small) 9.dp else 12.dp, depth = if (small) 2.dp else 3.dp, enabled = enabled
    ) {
        Row(
            Modifier.padding(horizontal = if (small) 10.dp else 14.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
            Text(
                text, style = FczType.body((fontSize.value.coerceIn(12.5f, 14.5f)).sp, FontWeight.Bold), color = fg, maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Segmented control with a raised pill that slides between the choices. */
@Composable
fun <T> FczSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    enabled: Boolean = true,
    fontSize: TextUnit = 13.sp
) {
    val c = LocalFcz.current
    val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val at = fczSpringTo(index.toFloat(), damping = 0.62f, stiffness = 340f, label = "segment")
    Row(
        modifier
            .fczEnter()
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(13.dp))
            .background(c.track)
            .drawBehind {
                val pad = 3.dp.toPx()
                val w = (size.width - pad * 2f) / options.size
                val r = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx())
                val x = pad + w * at.value
                val box = GeoSize(w, size.height - pad * 2f)
                drawRoundRect(Color.Black.copy(alpha = 0.16f), Offset(x, pad + 1.5.dp.toPx()), box, r)
                drawRoundRect(if (c.isDark) c.raised else c.card, Offset(x, pad), box, r)
                drawLine(c.edge, Offset(x + r.x, pad + 0.5.dp.toPx()), Offset(x + w - r.x, pad + 0.5.dp.toPx()), 1.dp.toPx())
            }
            .padding(3.dp)
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(height.coerceAtMost(44.dp) - 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = enabled, role = Role.Tab) { onSelect(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label, style = FczType.body(fontSize, if (on) FontWeight.Bold else FontWeight.SemiBold),
                    color = if (on) c.ink else c.soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

/** Switch with a springy white ball; green when on. */
@Composable
fun FczSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
              contentDescription: String? = null) {
    val c = LocalFcz.current
    val desc = contentDescription
    val at = fczSpringTo(if (checked) 1f else 0f, damping = 0.55f, stiffness = 420f, label = "switch")
    val on = Color(0xFF1B8A56)
    val off = if (c.isDark) c.raised else c.keyBorder
    Box(
        modifier
            .size(width = 48.dp, height = 28.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .semantics {
                if (desc != null) this.contentDescription = desc
                toggleableState = androidx.compose.ui.state.ToggleableState(checked)
            }
            .drawBehind {
                val v = at.value
                drawRect(androidx.compose.ui.graphics.lerp(off, on, v.coerceIn(0f, 1f)))
                val r = size.height / 2f - 3.dp.toPx()
                val x = size.height / 2f + (size.width - size.height) * v
                drawCircle(Color.Black.copy(alpha = 0.25f), r, Offset(x, size.height / 2f + 1.5.dp.toPx()))
                drawCircle(Color.White, r, Offset(x, size.height / 2f))
            }
    )
}

/** Card row: title + note on the left, switch on the right. */
@Composable
fun FczSwitchRow(title: String, note: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit, showDivider: Boolean,
                 enabled: Boolean = true) {
    val c = LocalFcz.current
    Column {
        if (showDivider) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (note == null) 44.dp else 52.dp).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = FczType.body(14.sp, FontWeight.Bold), color = c.ink)
                if (note != null) Text(note, style = FczType.body(12.sp), color = c.muted, maxLines = 2)
            }
            FczSwitch(checked, onCheckedChange, enabled = enabled, contentDescription = title)
        }
    }
}

/** Setup-style navigation row: coloured icon tile, title, subtitle, chevron. Leans right when touched. */
@Composable
fun FczNavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit, showDivider: Boolean, tile: Color? = null) {
    val c = LocalFcz.current
    Column {
        if (showDivider) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
        Row(
            Modifier.fillMaxWidth().fczPress(onClick, scale = 1f, slide = 8.dp).heightIn(min = 54.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FczTile(icon, tile ?: c.lit)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, style = FczType.body(14.5.sp, FontWeight.Bold), color = c.ink, maxLines = 1)
                Text(subtitle, style = FczType.body(12.sp), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(FczIcons.Forward, contentDescription = null, tint = c.muted, modifier = Modifier.size(20.dp))
        }
    }
}

/** Coloured 3D icon tile used in Setup and How to use. */
@Composable
fun FczTile(icon: ImageVector, color: Color, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Box(
        modifier.size(size).drawBehind {
            val r = androidx.compose.ui.geometry.CornerRadius(this.size.width * 0.31f)
            val d = 2.dp.toPx()
            drawRoundRect(androidx.compose.ui.graphics.lerp(color, Color.Black, 0.45f), Offset(0f, d), GeoSize(this.size.width, this.size.height - d), r)
            drawRoundRect(
                Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(color, Color.White, 0.16f), color)),
                Offset.Zero, GeoSize(this.size.width, this.size.height - d), r
            )
        }.padding(bottom = 2.dp),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f)) }
}

/** Labelled text field: a pressed-in well that gets a coloured edge while you type. */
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
    val shape = RoundedCornerShape(12.dp)
    var focused by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = FczType.body(12.sp, FontWeight.Medium), color = c.soft, maxLines = 1)
        Row(
            Modifier
                .fillMaxWidth()
                .height(42.dp)
                .alpha(if (enabled) 1f else 0.55f)
                .clip(shape)
                .background(c.track)
                .border(2.dp, if (focused) c.cyanText else Color.Transparent, shape)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = FczType.body(14.5.sp), color = c.muted, maxLines = 1)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = FczType.body(14.5.sp, FontWeight.Medium).copy(color = c.ink),
                    cursorBrush = SolidColor(c.cyanText),
                    visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = when {
                            numeric -> KeyboardType.Number
                            password -> KeyboardType.Password
                            else -> KeyboardType.Uri
                        }
                    ),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                )
            }
            trailing?.invoke()
        }
    }
}

// =================================================================== faders & meters

/**
 * Horizontal fader with a metal knob. With [level] the groove lights up with the live sound level,
 * otherwise it fills up to the knob. Relative drag so the knob never jumps.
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
    contentDescription: String? = null,
    level: (() -> Float)? = null
) {
    val c = LocalFcz.current
    var local by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(value) { if (!dragging) local = value }
    val onChange by rememberUpdatedState(onValueChange)
    val onFinish by rememberUpdatedState(onValueChangeFinished)
    val lift = fczSpringTo(if (dragging) 1f else 0f, damping = 0.5f, stiffness = 500f, label = "knob")
    val desc = contentDescription
    Box(
        modifier
            .height(26.dp)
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
            }
            .drawBehind {
                val p = sqrt((local / maxValue).coerceIn(0f, 1f))
                val kw = 18.dp.toPx()
                val gh = 8.dp.toPx()
                val top = (size.height - gh) / 2f
                val r = androidx.compose.ui.geometry.CornerRadius(gh / 2f)
                drawRoundRect(c.track, Offset(0f, top), GeoSize(size.width, gh), r)
                if (level != null) {
                    val f = fczMeterFrac(level())
                    if (f > 0.01f) {
                        clipRect(right = size.width * f) {
                            drawRoundRect(
                                Brush.horizontalGradient(0f to c.green, 0.62f to c.green, 0.8f to c.amber, 1f to Color(0xFFF2413B), endX = size.width),
                                Offset(0f, top), GeoSize(size.width, gh), r
                            )
                        }
                    }
                } else {
                    drawRoundRect(c.lit, Offset(0f, top), GeoSize(kw / 2f + (size.width - kw) * p, gh), r)
                }
                drawKnob(Offset((size.width - kw) * p, 0f), GeoSize(kw, size.height - 2.dp.toPx()), lift.value, vertical = false)
            }
    )
}

/** Brushed-metal cap with a glowing blue line. */
private fun DrawScope.drawKnob(at: Offset, box: GeoSize, lift: Float, vertical: Boolean, line: Color = Color(0xFF0A66C2)) {
    val r = androidx.compose.ui.geometry.CornerRadius(minOf(box.width, box.height) * 0.3f)
    val grow = 1f + 0.08f * lift
    scale(grow, grow, Offset(at.x + box.width / 2f, at.y + box.height / 2f)) {
        val s = (2.5f + 2f * lift).dp.toPx()
        drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(at.x - 1.dp.toPx(), at.y + s), GeoSize(box.width + 2.dp.toPx(), box.height), r)
        drawRoundRect(Color.Black.copy(alpha = 0.26f), Offset(at.x, at.y + s * 0.6f), box, r)
        val metal = listOf(Color(0xFFFDFEFF), Color(0xFFD3D7DD), Color(0xFFA3A9B3))
        drawRoundRect(
            if (vertical) Brush.verticalGradient(metal, at.y, at.y + box.height) else Brush.horizontalGradient(metal, at.x, at.x + box.width),
            at, box, r
        )
        val w = 2.dp.toPx()
        if (vertical) {
            val y = at.y + box.height / 2f - w / 2f
            drawRect(line.copy(alpha = 0.3f), Offset(at.x, y - w), GeoSize(box.width, w * 3f))
            drawRect(line, Offset(at.x, y), GeoSize(box.width, w))
        } else {
            val x = at.x + box.width / 2f - w / 2f
            drawRect(line.copy(alpha = 0.25f), Offset(x - w * 0.7f, at.y + 5.dp.toPx()), GeoSize(w * 2.4f, box.height - 10.dp.toPx()))
            drawRect(line, Offset(x, at.y + 5.dp.toPx()), GeoSize(w, box.height - 10.dp.toPx()))
        }
    }
}

/** Vertical fader for the Mixer: black slot, metal cap. */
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
    val lift = fczSpringTo(if (dragging) 1f else 0f, damping = 0.5f, stiffness = 500f, label = "cap")
    val desc = contentDescription
    Box(
        modifier
            .width(38.dp)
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
                        val travel = (size.height - 38.dp.toPx()).coerceAtLeast(1f)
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
            }
            .drawBehind {
                val p = sqrt((local / maxValue).coerceIn(0f, 1f))
                val capH = 38.dp.toPx()
                val capW = 32.dp.toPx()
                val sw = 6.dp.toPx()
                val r = androidx.compose.ui.geometry.CornerRadius(sw / 2f)
                val x = (size.width - sw) / 2f
                drawRoundRect(Color(0xFF15171B), Offset(x, 0f), GeoSize(sw, size.height), r)
                drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(x + sw - 1.dp.toPx(), 2.dp.toPx()), GeoSize(1.dp.toPx(), size.height - 4.dp.toPx()), r)
                val travel = size.height - capH
                // Notch at 0 dB, where a double-tap lands.
                val unity = sqrt((1f / maxValue).coerceIn(0f, 1f))
                val uy = travel * (1f - unity) + capH / 2f
                drawRect(c.keyBorder, Offset(0f, uy), GeoSize(x - 3.dp.toPx(), 1.5.dp.toPx()))
                drawRect(c.keyBorder, Offset(x + sw + 3.dp.toPx(), uy), GeoSize(x - 3.dp.toPx(), 1.5.dp.toPx()))
                drawKnob(Offset((size.width - capW) / 2f, travel * (1f - p)), GeoSize(capW, capH - 3.dp.toPx()), lift.value,
                    vertical = true, line = capLine ?: Color(0xFF0A66C2))
            }
    )
}

/** Segmented horizontal LED meter for the dark display (green → amber past −18 dB, red past −6). */
@Composable
fun FczDisplayMeter(level: () -> Float, peakHold: () -> Float, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val c = LocalFcz.current
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(2.dp))
            .background(c.displayChip)
            .drawBehind {
                val f = fczMeterFrac(level())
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
                val hf = fczMeterFrac(peakHold())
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

/** Thin bar meter for light cards. */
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
fun FczMeterV(level: () -> Float, modifier: Modifier = Modifier, active: Boolean = true) {
    val c = LocalFcz.current
    Box(
        modifier
            .width(9.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (LocalFcz.current.isDark) Color(0xFF20242A) else c.raised)
            .drawBehind {
                if (!active) return@drawBehind
                val f = fczMeterFrac(level())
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
    val key = if (sizePx <= 160) (albumArtUri ?: uri) else "$sizePx:${albumArtUri ?: uri}"
    val art by produceState(initialValue = FczArtCache.images.get(key), key) {
        if (value != null || uri.isBlank() || key in FczArtCache.missing) return@produceState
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
    val art = rememberAlbumArt(uri, albumArtUri, sizePx = if (size > 100.dp) 512 else 160)
    val pattern = remember(title, uri) { FczCoverPattern.of(title.ifBlank { uri }) }
    Box(
        modifier.size(size).clip(RoundedCornerShape(radius)).drawBehind { if (art == null) with(pattern) { draw() } },
        contentAlignment = Alignment.Center
    ) {
        if (art != null) {
            Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (overlay != null) {
            Box(Modifier.fillMaxSize().background(Color(0xFF07121B).copy(alpha = 0.55f)))
            overlay()
        }
    }
}

/** Colourful generated cover for songs without artwork: sunrise, stripes or rainbow. Same song, same cover. */
private class FczCoverPattern(private val main: Color, private val deep: Color, private val kind: Int) {
    fun DrawScope.draw() {
        val w = size.width
        val h = size.height
        when (kind) {
            0 -> {
                drawRect(Brush.verticalGradient(listOf(deep, main)))
                val o = Offset(w * 0.68f, h * 0.30f)
                drawCircle(main, w * 0.33f, o)
                drawCircle(Color.White, w * 0.09f, o)
            }
            1 -> {
                drawRect(deep)
                val band = w * 0.19f
                clipRect {
                    rotate(-60f) {
                        var x = -w
                        while (x < w * 2f) {
                            drawRect(main, Offset(x, -h), GeoSize(band, h * 3f))
                            x += band * 2f
                        }
                    }
                }
            }
            else -> {
                drawRect(deep)
                val o = Offset(w / 2f, h)
                drawCircle(main, w * 0.78f, o)
                drawCircle(deep, w * 0.60f, o)
                drawCircle(main, w * 0.42f, o)
                drawCircle(deep, w * 0.24f, o)
            }
        }
    }

    companion object {
        private val colours = listOf(
            0xFF1E8DF0 to 0xFF15171B, 0xFFF0437A to 0xFF5B1846, 0xFFFFC93C to 0xFFC2571A, 0xFF7A5CFF to 0xFF1B1C52,
            0xFFD9824A to 0xFF4A2212, 0xFF35C480 to 0xFF0C4A3A, 0xFFFF7A59 to 0xFF7A1239, 0xFF5FC7E8 to 0xFF24476B
        )

        fun of(seed: String): FczCoverPattern {
            val n = seed.hashCode() and 0x7FFFFFFF
            val (main, deep) = colours[n % colours.size]
            return FczCoverPattern(Color(main), Color(deep), (n / colours.size) % 3)
        }
    }
}

/** Equaliser bars for the playing track: bounce while [animate] is true, rest low when paused. */
@Composable
fun FczPlayingBars(modifier: Modifier = Modifier, color: Color? = null, animate: Boolean = true, height: Dp = 14.dp) {
    val c = LocalFcz.current
    val col = color ?: c.green
    val moving = animate && LocalFczMotion.current
    // Paused bars are static: no endless animation running (saves battery while idle).
    val ticker = if (moving) fczTicking() else null
    Canvas(modifier.size(width = 18.dp, height = height)) {
        val w = 3.dp.toPx()
        val gap = 2.dp.toPx()
        for (i in 0 until 4) {
            val f = if (ticker == null) RESTING_BARS[i]
            else 0.2f + 0.8f * abs(1f - 2f * ticker.loop(BAR_SPEEDS[i] * 2, i * 0.17f))
            val h = size.height * f
            drawRoundRect(col, Offset(i * (w + gap), size.height - h), GeoSize(w, h), androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()))
        }
    }
}

private val RESTING_BARS = floatArrayOf(0.35f, 0.6f, 0.25f, 0.45f)
private val BAR_SPEEDS = intArrayOf(520, 380, 610, 450)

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
    onDisplay: Boolean = false,
    /** Follows the finger before release (for settings that show their value). */
    onPreview: (Long) -> Unit = {}
) {
    val c = LocalFcz.current
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val preview by rememberUpdatedState(onPreview)
    val dur by rememberUpdatedState(durationMs)
    val frac = dragFrac ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val trackCol = if (onDisplay) c.displayChip else c.track
    val hold = fczSpringTo(if (dragFrac != null) 1f else 0f, damping = 0.45f, stiffness = 500f, label = "thumb")
    val thumbEdge = if (c.lit == Color(0xFF0A66C2)) Color(0xFF1E8DF0) else c.lit
    Box(
        modifier
            .height(28.dp)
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
                        val f = (cur + dx / size.width).coerceIn(0f, 1f)
                        dragFrac = f
                        preview((f * dur).toLong())
                    }
                )
            }
            .drawBehind {
                val h = 5.dp.toPx()
                val top = (size.height - h) / 2f
                val r = androidx.compose.ui.geometry.CornerRadius(h / 2f)
                val x = size.width * frac
                drawRoundRect(trackCol, Offset(0f, top), GeoSize(size.width, h), r)
                if (x > h) drawRoundRect(
                    Brush.horizontalGradient(listOf(c.lit, androidx.compose.ui.graphics.lerp(thumbEdge, Color.White, 0.25f)), 0f, x.coerceAtLeast(1f)),
                    Offset(0f, top), GeoSize(x, h), r
                )
                val tr = 8.dp.toPx() * (1f + 0.5f * hold.value)
                val at = Offset(x.coerceIn(tr, (size.width - tr).coerceAtLeast(tr)), size.height / 2f)
                drawCircle(Color.Black.copy(alpha = 0.24f), tr, at.copy(y = at.y + 1.5.dp.toPx()))
                drawCircle(Color.White, tr, at)
                drawCircle(thumbEdge, tr - 2.dp.toPx(), at, style = Stroke(4.dp.toPx() * 0.9f))
            }
    )
}

// =================================================================== brand

/** The FCZcaster mark: a studio headset around FCZ. Same drawing as the app icon. */
@Composable
fun FczLogoMark(modifier: Modifier = Modifier, height: Dp = 34.dp) {
    Image(androidx.compose.ui.res.painterResource(com.fczcaster.feature.dashboard.R.drawable.fcz_mark), contentDescription = null,
        modifier = modifier.size(height))
}

// =================================================================== presenter photo

/**
 * Round presenter photo loaded from a file in app storage (cached by path); initials when
 * there's no photo yet. A new photo is saved under a new file name, so the cache never shows a stale one.
 */
@Composable
fun FczAvatar(photoPath: String, name: String, modifier: Modifier = Modifier, size: Dp = 52.dp, ring: Color? = null) {
    val px = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(64)
    val photo = rememberPresenterPhoto(photoPath, px)
    val initials = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "RJ" }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFF39B6F5), Color(0xFF0A66C2))))
            .then(if (ring != null) Modifier.border(2.dp, ring, CircleShape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (photo != null) {
            Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(initials, style = FczType.label((size.value * 0.36f).sp, 0.5.sp), color = Color.White)
        }
    }
}

/** Presenter photo from app storage (cached), or null while loading / when none is set. */
@Composable
fun rememberPresenterPhoto(photoPath: String, px: Int = 240): ImageBitmap? {
    val photo by produceState<ImageBitmap?>(initialValue = FczArtCache.images.get("avatar:$photoPath"), photoPath) {
        value = FczArtCache.images.get("avatar:$photoPath")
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
    return photo
}

/** Divider used inside cards. */
@Composable
fun FczHairline(modifier: Modifier = Modifier) {
    val c = LocalFcz.current
    Box(modifier.fillMaxWidth().height(1.dp).background(c.hairline))
}

@Composable
fun FczSpacer(height: Dp) = Spacer(Modifier.height(height))
