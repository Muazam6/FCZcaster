package com.fczcaster.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.fczcaster.core.model.AccentColor
import com.fczcaster.core.model.ThemeMode

/** Tight hardware radii — no bubbly cards. */
private val FCZShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

private fun buildLightScheme(palette: AccentPalette): ColorScheme = lightColorScheme(
    primary = palette.base,
    onPrimary = FCZWhite,
    primaryContainer = palette.container,
    onPrimaryContainer = palette.dark,
    secondary = palette.light,
    onSecondary = FCZWhite,
    secondaryContainer = palette.container,
    onSecondaryContainer = palette.dark,
    tertiary = palette.dark,
    onTertiary = FCZWhite,
    // "Aluminium" console light (default theme): warm light-grey panel, recessed wells.
    background = Color(0xFFF2F1EC),
    onBackground = Color(0xFF16171A),
    surface = Color(0xFFF2F1EC),
    onSurface = Color(0xFF16171A),
    surfaceVariant = Color(0xFFE8E7E1),
    onSurfaceVariant = Color(0xFF5C6068),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAF7),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF7F6F2),
    surfaceContainerHighest = Color(0xFFEFEEE9),
    outline = Color(0xFF9A9EA5),
    outlineVariant = Color(0xFFE2E0D8),
    error = Color(0xFFB3261E),
    onError = FCZWhite
)

/**
 * "Slate" console dark: mid-grey slate panels (deliberately not black), accent only on
 * interactive elements. Broadcast status colours live in StudioColors / ConsoleColors.
 */
private fun buildDarkScheme(palette: AccentPalette): ColorScheme = darkColorScheme(
    primary = palette.light,
    onPrimary = Color(0xFF071014),
    primaryContainer = mixColors(Color(0xFF343A43), palette.base, 0.45f),
    onPrimaryContainer = Color(0xFFF2F6F9),
    secondary = palette.base,
    onSecondary = FCZWhite,
    secondaryContainer = Color(0xFF3D444E),
    onSecondaryContainer = palette.light,
    tertiary = palette.base,
    onTertiary = FCZWhite,
    background = Color(0xFF2B3038),
    onBackground = Color(0xFFECEFF3),
    surface = Color(0xFF2B3038),
    onSurface = Color(0xFFECEFF3),
    surfaceVariant = Color(0xFF343A43),
    onSurfaceVariant = Color(0xFFA3AAB5),
    surfaceContainerLowest = Color(0xFF262A31),
    surfaceContainerLow = Color(0xFF30353D),
    surfaceContainer = Color(0xFF343A43),
    surfaceContainerHigh = Color(0xFF3D444E),
    surfaceContainerHighest = Color(0xFF48505B),
    outline = Color(0xFF737B87),
    outlineVariant = Color(0xFF48505B),
    error = Color(0xFFFF6B60),
    onError = Color(0xFF3A0703),
    errorContainer = Color(0xFF5C1510),
    onErrorContainer = Color(0xFFFFDAD6)
)

/** Cheap linear blend — no ColorMatrix / no allocations beyond the result Color. */
private fun mixColors(a: Color, b: Color, bWeight: Float): Color {
    val t = bWeight.coerceIn(0f, 1f)
    val u = 1f - t
    return Color(
        red = a.red * u + b.red * t,
        green = a.green * u + b.green * t,
        blue = a.blue * u + b.blue * t,
        alpha = 1f
    )
}

@Composable
fun FCZCasterTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    accentColor: AccentColor = AccentColor.TEAL,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    // Cheap color math only (no bitmaps/allocations beyond a handful of Color objects),
    // remembered per accent+brightness so switching tabs never recomputes this.
    val colorScheme = remember(accentColor, darkTheme) {
        val palette = accentColor.palette()
        if (darkTheme) buildDarkScheme(palette) else buildLightScheme(palette)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            // Do NOT set statusBarColor / navigationBarColor — those APIs are deprecated
            // for edge-to-edge (Play Console flags them). Bars stay transparent via
            // enableEdgeToEdge(); the TopAppBar / Scaffold draw behind the status bar.
            val window = (view.context as Activity).window
            val insets = WindowCompat.getInsetsController(window, view)
            // Top bar uses the surface colour now, so status icons follow the theme.
            insets.isAppearanceLightStatusBars = !darkTheme
            insets.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FCZTypography,
        shapes = FCZShapes,
        content = content
    )
}
