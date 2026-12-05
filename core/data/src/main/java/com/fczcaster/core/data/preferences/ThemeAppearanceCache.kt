package com.fczcaster.core.data.preferences

import android.content.Context
import com.fczcaster.core.model.AccentColor
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.ThemeMode

/**
 * Synchronous snapshot of theme/accent so cold start can paint the user's last colors
 * immediately — DataStore is async and otherwise flashes the default Teal/Light first.
 */
object ThemeAppearanceCache {
    private const val PREFS = "fcz_theme_appearance"
    private const val KEY_MODE = "theme_mode"
    private const val KEY_ACCENT = "accent_color"

    fun read(context: Context): Pair<ThemeMode, AccentColor> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val mode = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_MODE, null) ?: ThemeMode.LIGHT.name)
        }.getOrDefault(ThemeMode.LIGHT)
        val accent = runCatching {
            AccentColor.valueOf(prefs.getString(KEY_ACCENT, null) ?: AccentColor.TEAL.name)
        }.getOrDefault(AccentColor.TEAL)
        return mode to accent
    }

    /** Minimal [AppSettings] used as StateFlow initial value before DataStore emits. */
    fun initialAppSettings(context: Context): AppSettings {
        val (mode, accent) = read(context)
        return AppSettings(themeMode = mode, accentColor = accent)
    }

    fun write(context: Context, themeMode: ThemeMode, accentColor: AccentColor) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, themeMode.name)
            .putString(KEY_ACCENT, accentColor.name)
            .apply()
    }
}
