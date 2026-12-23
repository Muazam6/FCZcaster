package com.fczcaster.feature.dashboard.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.fczcaster.feature.dashboard.R

/**
 * Broadcast-console colour tokens. Two palettes:
 *  - [ConsolePalettes.Light]  "Aluminium": warm light-grey faceplate, dark LED meter windows (default).
 *  - [ConsolePalettes.Slate]  mid-grey slate panel (the "dark" option — deliberately not black).
 * Signal colours are functional only: green = safe level, amber = headroom warning,
 * red = clip / ON AIR, cyan = an active hardware toggle.
 */
@Immutable
data class ConsoleColors(
    val isDark: Boolean,
    val base: Color,
    val well: Color,
    val line: Color,
    val raise: Color,
    val field: Color,
    val ink: Color,
    val dim: Color,
    val faint: Color,
    val strong: Color,
    val green: Color,
    val amber: Color,
    val red: Color,
    val cyan: Color,
    /** Cyan used as text — darkened on the light panel so it stays readable. */
    val cyanText: Color,
    val cyanBorder: Color,
    val onCyan: Color,
    /** "Lit" key (selected segment, playing): black key on light, white key on slate. */
    val lit: Color,
    val onLit: Color,
    val meterTrack: Color,
    val track2: Color,
    val rail: Color,
    val capTop: Color,
    val capBottom: Color,
    val capLine: Color,
    val capShadow: Color,
    val keyShadow: Color,
    val masterBorder: Color,
    val amberText: Color,
    val amberBorder: Color,
    val amberBg: Color,
    val ledOff: Color,
    val holdTick: Color,
    val goBorder: Color,
    val goStripeA: Color,
    val goStripeB: Color,
    val goText: Color,
    val stopBorder: Color,
    val stopStripeA: Color,
    val stopStripeB: Color,
    val alertBg: Color,
    val alertText: Color
)

object ConsolePalettes {
    val Light = ConsoleColors(
        isDark = false,
        base = Color(0xFFECECE8),
        well = Color(0xFFE3E3DE),
        line = Color(0xFFC6C8C1),
        raise = Color(0xFFF7F7F4),
        field = Color(0xFFF7F7F4),
        ink = Color(0xFF1B1C1E),
        dim = Color(0xFF5E6268),
        faint = Color(0xFF9EA1A5),
        strong = Color(0xFF141517),
        green = Color(0xFF1EBF66),
        amber = Color(0xFFE39B0F),
        red = Color(0xFFE2261C),
        cyan = Color(0xFF25C3D9),
        cyanText = Color(0xFF0A8293),
        cyanBorder = Color(0xFF86CBD5),
        onCyan = Color(0xFF03252A),
        lit = Color(0xFF1C1D20),
        onLit = Color(0xFFF4F4F1),
        meterTrack = Color(0xFF232528),
        track2 = Color(0xFFC9CBC4),
        rail = Color(0xFF2A2C30),
        capTop = Color(0xFFFCFCFA),
        capBottom = Color(0xFFD5D5D0),
        capLine = Color(0xFF1B1C1E),
        capShadow = Color(0x4D000000),
        keyShadow = Color(0x21000000),
        masterBorder = Color(0xFFD8B2AC),
        amberText = Color(0xFF8E5C00),
        amberBorder = Color(0xFFE2BB6A),
        amberBg = Color(0xFFFAEED2),
        ledOff = Color(0xFFC1C3BD),
        holdTick = Color(0xFFF4F4F1),
        goBorder = Color(0xFF9AD0AE),
        goStripeA = Color(0xFFE7F1E9),
        goStripeB = Color(0xFFDEEAE1),
        goText = Color(0xFF12864A),
        stopBorder = Color(0xFFE5A19B),
        stopStripeA = Color(0xFFFAE6E3),
        stopStripeB = Color(0xFFF4DCD9),
        alertBg = Color(0xFFFBE9E7),
        alertText = Color(0xFFA1231B)
    )

    val Slate = ConsoleColors(
        isDark = true,
        base = Color(0xFF2C3139),
        well = Color(0xFF343A43),
        line = Color(0xFF48505B),
        raise = Color(0xFF3D444E),
        field = Color(0xFF262A31),
        ink = Color(0xFFE7EAEE),
        dim = Color(0xFFA3AAB5),
        faint = Color(0xFF737B87),
        strong = Color(0xFFF5F7FA),
        green = Color(0xFF34D67F),
        amber = Color(0xFFF4B840),
        red = Color(0xFFF2392F),
        cyan = Color(0xFF57DCEB),
        cyanText = Color(0xFF6FE3F0),
        cyanBorder = Color(0xFF3E8A93),
        onCyan = Color(0xFF062226),
        lit = Color(0xFFF2F4F7),
        onLit = Color(0xFF1B1E23),
        meterTrack = Color(0xFF1A1D22),
        track2 = Color(0xFF22262C),
        rail = Color(0xFF1A1D22),
        capTop = Color(0xFF5C646F),
        capBottom = Color(0xFF3C434C),
        capLine = Color(0xFFF5F7FA),
        capShadow = Color(0x80000000),
        keyShadow = Color(0x47000000),
        masterBorder = Color(0xFF6A4A4A),
        amberText = Color(0xFFF4B840),
        amberBorder = Color(0xFF7A6232),
        amberBg = Color(0xFF3F3A2E),
        ledOff = Color(0xFF555D68),
        holdTick = Color(0xFFF5F7FA),
        goBorder = Color(0xFF3F6B52),
        goStripeA = Color(0xFF2F3A35),
        goStripeB = Color(0xFF2B342F),
        goText = Color(0xFF4BE08E),
        stopBorder = Color(0xFF7A3B37),
        stopStripeA = Color(0xFF3E2E2F),
        stopStripeB = Color(0xFF382A2B),
        alertBg = Color(0xFF3E2E2F),
        alertText = Color(0xFFFFB3AD)
    )
}

val LocalConsoleColors = staticCompositionLocalOf { ConsolePalettes.Light }

/** Picks the console palette from the active Material scheme (Light theme → Light, Dark theme → Slate). */
@Composable
@ReadOnlyComposable
fun consoleColorsForTheme(): ConsoleColors =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) ConsolePalettes.Slate else ConsolePalettes.Light

/** Condensed labels + tabular monospace numerals (numbers never jitter while updating). */
object ConsoleType {
    val Cond = FontFamily(
        Font(R.font.barlow_condensed_medium, FontWeight.Medium),
        Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
        Font(R.font.barlow_condensed_bold, FontWeight.Bold)
    )
    val Text = FontFamily(
        Font(R.font.barlow_regular, FontWeight.Normal),
        Font(R.font.barlow_medium, FontWeight.Medium),
        Font(R.font.barlow_semibold, FontWeight.SemiBold),
        Font(R.font.barlow_bold, FontWeight.Bold)
    )
    val Mono = FontFamily(
        Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(R.font.jetbrains_mono_medium, FontWeight.Medium)
    )

    fun label(
        size: TextUnit = 9.sp,
        weight: FontWeight = FontWeight.SemiBold,
        tracking: TextUnit = 0.8.sp
    ) = TextStyle(
        fontFamily = Cond,
        fontWeight = weight,
        fontSize = size,
        lineHeight = size,
        letterSpacing = tracking
    )

    fun num(size: TextUnit = 11.sp, weight: FontWeight = FontWeight.Medium) = TextStyle(
        fontFamily = Mono,
        fontWeight = weight,
        fontSize = size,
        lineHeight = size,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum"
    )
}
