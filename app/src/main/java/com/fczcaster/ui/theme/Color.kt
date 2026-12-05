package com.fczcaster.ui.theme

import androidx.compose.ui.graphics.Color
import com.fczcaster.core.model.AccentColor

/** Brand palette — FCZCaster mobile broadcast studio (default Teal accent) */
val FCZTeal = Color(0xFF07617E)
val FCZTealDark = Color(0xFF054E63)
val FCZTealLight = Color(0xFF4A9BB0)
val FCZTealContainer = Color(0xFFD6EEF4)
val FCZWhite = Color(0xFFFFFFFF)
val FCZBackground = Color(0xFFF5F8FA)
val FCZSurfaceVariant = Color(0xFFE8F0F3)
val FCZOnSurface = Color(0xFF1C2B33)

/**
 * A palette "seed" — four tonal stops used to derive a full Material3 color scheme.
 * Keeping this tiny and precomputed avoids any runtime color-science work (cheap on CPU/RAM).
 */
data class AccentPalette(
    val base: Color,
    val dark: Color,
    val light: Color,
    val container: Color
)

private val TealPalette = AccentPalette(FCZTeal, FCZTealDark, FCZTealLight, FCZTealContainer)
private val OceanPalette = AccentPalette(
    base = Color(0xFF1565C0),
    dark = Color(0xFF0D47A1),
    light = Color(0xFF5C9CE6),
    container = Color(0xFFD6E4F7)
)
private val PurplePalette = AccentPalette(
    base = Color(0xFF6A3FA0),
    dark = Color(0xFF4A2570),
    light = Color(0xFFA47FD1),
    container = Color(0xFFEAE0F7)
)
private val CrimsonPalette = AccentPalette(
    base = Color(0xFFC62839),
    dark = Color(0xFF8E1B28),
    light = Color(0xFFE36B78),
    container = Color(0xFFFBDDE0)
)
private val EmeraldPalette = AccentPalette(
    base = Color(0xFF1E8A5A),
    dark = Color(0xFF136640),
    light = Color(0xFF5CC499),
    container = Color(0xFFD9F2E4)
)
private val SunsetPalette = AccentPalette(
    base = Color(0xFFD9791D),
    dark = Color(0xFFA85A10),
    light = Color(0xFFF0AA5E),
    container = Color(0xFFFCE8D2)
)

fun AccentColor.palette(): AccentPalette = when (this) {
    AccentColor.TEAL -> TealPalette
    AccentColor.OCEAN -> OceanPalette
    AccentColor.PURPLE -> PurplePalette
    AccentColor.CRIMSON -> CrimsonPalette
    AccentColor.EMERALD -> EmeraldPalette
    AccentColor.SUNSET -> SunsetPalette
}

/** Display label shown in the theme picker. */
fun AccentColor.label(): String = when (this) {
    AccentColor.TEAL -> "Teal"
    AccentColor.OCEAN -> "Ocean"
    AccentColor.PURPLE -> "Purple"
    AccentColor.CRIMSON -> "Crimson"
    AccentColor.EMERALD -> "Emerald"
    AccentColor.SUNSET -> "Sunset"
}

/** Swatch color shown in the theme picker (matches the accent's light-theme primary). */
fun AccentColor.swatch(): Color = palette().base
