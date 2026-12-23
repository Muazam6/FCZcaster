package com.fczcaster.ui.theme

import android.app.Activity
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.fczcaster.core.model.AccentColor
import com.fczcaster.core.model.LightTint
import com.fczcaster.core.model.ThemeMode
import com.fczcaster.feature.dashboard.components.FczColors
import com.fczcaster.feature.dashboard.components.FczPalettes
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczMotion
import com.fczcaster.feature.dashboard.components.LocalFczTicker
import com.fczcaster.feature.dashboard.components.rememberFczTicker

/** Menus and dialogs. */
private val FCZShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

/** Material colours (menus, dialogs, text fields) taken from the FCZ palette, so nothing looks foreign. */
private fun schemeFrom(c: FczColors): ColorScheme {
    val base = if (c.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.cyanText,
        onPrimary = if (c.isDark) c.display else Color.White,
        primaryContainer = c.segTrack,
        onPrimaryContainer = c.ink,
        secondary = c.lit,
        onSecondary = c.onLit,
        secondaryContainer = c.raised,
        onSecondaryContainer = c.ink,
        tertiary = c.cyanText,
        background = c.bg,
        onBackground = c.ink,
        surface = c.card,
        onSurface = c.ink,
        surfaceVariant = c.segTrack,
        onSurfaceVariant = c.muted,
        surfaceContainerLowest = c.card,
        surfaceContainerLow = c.card,
        surfaceContainer = c.card,
        surfaceContainerHigh = c.card,
        surfaceContainerHighest = c.segTrack,
        outline = c.keyBorder,
        outlineVariant = c.cardBorder,
        error = c.redText,
        onError = if (c.isDark) c.display else Color.White
    )
}

@Composable
fun FCZCasterTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    accentColor: AccentColor = AccentColor.OCEAN,
    lightTint: LightTint = LightTint.ICE,
    animations: Boolean = true,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = remember(accentColor, lightTint, darkTheme) { FczPalettes.of(lightTint, darkTheme, accentColor) }
    val colorScheme = remember(colors) { schemeFrom(colors) }

    // "Remove animations" in the phone's accessibility settings wins over the app switch.
    val context = LocalContext.current
    val motion = remember(animations) {
        animations && Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }

    val ticker = rememberFczTicker()
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            // Do NOT set statusBarColor / navigationBarColor — those APIs are deprecated
            // for edge-to-edge (Play Console flags them). Bars stay transparent via
            // enableEdgeToEdge(); the TopAppBar / Scaffold draw behind the status bar.
            val window = (view.context as Activity).window
            val insets = WindowCompat.getInsetsController(window, view)
            // Top bar uses the surface colour now, so status icons follow the theme.
            // No white strip behind the phone's own buttons; pages fade out there instead.
            window.isNavigationBarContrastEnforced = false
            insets.isAppearanceLightStatusBars = !darkTheme
            insets.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FCZTypography,
        shapes = FCZShapes
    ) {
        CompositionLocalProvider(LocalFcz provides colors, LocalFczMotion provides motion, LocalFczTicker provides ticker, content = content)
    }
}
