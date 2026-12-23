package com.fczcaster.ui.components

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.fczcaster.feature.dashboard.components.FczEntranceScope
import com.fczcaster.feature.dashboard.components.FczOutEasing
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczMotion
import com.fczcaster.feature.dashboard.components.WindowWidthClass
import com.fczcaster.feature.dashboard.components.contentMaxWidthDp
import com.fczcaster.feature.dashboard.components.fczPageBackground
import com.fczcaster.feature.dashboard.components.rememberWindowWidthClass

/** How the current page change moves. Decided from the two routes, so Back gestures get it right too. */
@Stable
class PageMotion {
    var kind = Kind.TAB
        private set
    var direction = 1f
        private set

    enum class Kind { TAB, PUSH, POP }

    fun decide(from: String?, to: String?) {
        val a = TABS.indexOf(from)
        val b = TABS.indexOf(to)
        kind = when {
            a >= 0 && b >= 0 -> Kind.TAB
            b >= 0 -> Kind.POP
            else -> Kind.PUSH
        }
        direction = if (b >= a) 1f else -1f
    }

    companion object {
        val TABS = listOf("home", "library", "mixer", "setup")
    }
}

/**
 * One page: background, status bar room, tablet width, and its 3D move.
 * Tabs turn like the sides of a cube; setup pages slide in over a page that steps back.
 */
@Composable
fun AnimatedContentScope.FczPageFrame(motion: PageMotion, content: @Composable () -> Unit) {
    val c = LocalFcz.current
    val moving = LocalFczMotion.current
    // 1 = off to the entering side, 0 = in place, -1 = gone. Keeps the old page alive until it is out.
    val at by transition.animateFloat(
        transitionSpec = { tween(if (moving) 480 else 140, easing = FczOutEasing) }, label = "page"
    ) { state ->
        when (state) {
            EnterExitState.PreEnter -> 1f
            EnterExitState.Visible -> 0f
            EnterExitState.PostExit -> -1f
        }
    }
    val widthClass = rememberWindowWidthClass()
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val p = at
            if (p == 0f) return@graphicsLayer
            if (!moving) {
                alpha = 1f - kotlin.math.abs(p)
                return@graphicsLayer
            }
            cameraDistance = 15f * density
            when (motion.kind) {
                PageMotion.Kind.TAB -> {
                    val x = p * motion.direction
                    transformOrigin = TransformOrigin(if (x > 0f) 0f else 1f, 0.45f)
                    translationX = x * size.width
                    rotationY = x * 68f
                    alpha = 1f - 0.45f * kotlin.math.abs(p)
                }
                else -> {
                    val over = if (motion.kind == PageMotion.Kind.PUSH) p > 0f else p < 0f
                    val d = kotlin.math.abs(p)
                    if (over) {
                        translationX = d * size.width * 1.05f
                        rotationY = -24f * d
                    } else {
                        val s = 1f - 0.19f * d
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.65f * d
                    }
                }
            }
        }.fczPageBackground(c).windowInsetsPadding(WindowInsets.statusBars).imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        val wide = widthClass == WindowWidthClass.MEDIUM || widthClass == WindowWidthClass.EXPANDED
        // Tablets / foldables: a centred column instead of stretched panels.
        Box(if (wide) Modifier.widthIn(max = widthClass.contentMaxWidthDp().dp).fillMaxWidth() else Modifier.fillMaxSize()) {
            FczEntranceScope(Unit, content)
        }
        // Scrolling text fades out behind the phone's own buttons, so both stay readable.
        val bar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        if (bar > 24.dp) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bar + 14.dp)
                .background(Brush.verticalGradient(0f to c.bg2.copy(alpha = 0f), 0.45f to c.bg2.copy(alpha = 0.94f)))
        )
    }
}
