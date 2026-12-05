package com.fczcaster.feature.dashboard.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Coarse screen-width buckets used to adapt layouts across phones, foldables and tablets
 * without pulling in a full WindowSizeClass dependency. Cheap: reads configuration once
 * per composition and is remembered per width value.
 */
enum class WindowWidthClass {
    /** Narrow phones — stack content vertically, avoid side-by-side columns. */
    NARROW,
    /** Typical phones (~360dp–599dp) — the layouts this app was designed around. */
    COMPACT,
    /** Large phones / unfolded foldables / small tablets. */
    MEDIUM,
    /** Tablets, Chromebooks, landscape tablets. */
    EXPANDED
}

@Composable
fun rememberWindowWidthClass(): WindowWidthClass {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return remember(widthDp) {
        when {
            widthDp < 360 -> WindowWidthClass.NARROW
            widthDp < 600 -> WindowWidthClass.COMPACT
            widthDp < 840 -> WindowWidthClass.MEDIUM
            else -> WindowWidthClass.EXPANDED
        }
    }
}

/** Max content width applied on large screens so controls don't stretch awkwardly wide. */
fun WindowWidthClass.contentMaxWidthDp(): Int = when (this) {
    WindowWidthClass.NARROW, WindowWidthClass.COMPACT -> Int.MAX_VALUE
    WindowWidthClass.MEDIUM -> 720
    WindowWidthClass.EXPANDED -> 840
}
