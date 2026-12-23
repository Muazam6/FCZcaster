package com.fczcaster.feature.dashboard.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// =================================================================== motion tokens

/** False when the user turned animations off, or the phone has animations disabled. */
val LocalFczMotion = staticCompositionLocalOf { true }

/** Room a page must leave at the bottom so its last item clears the floating footer. */
val LocalFczNavSpace = compositionLocalOf { 0.dp }

/** Overshoots a little, then settles: cards, keys, switches. */
val FczSpringEasing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

/** Fast start, soft landing: page turns. */
val FczOutEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** Springy 0..1 follower; jumps straight to the target when animations are off. */
@Composable
fun fczSpringTo(target: Float, damping: Float = 0.52f, stiffness: Float = 320f, label: String = "spring"): androidx.compose.runtime.State<Float> =
    animateFloatAsState(
        target,
        if (LocalFczMotion.current) spring(dampingRatio = damping, stiffness = stiffness) else snap(),
        label = label
    )

// =================================================================== page entrance

/** One per page visit. Hands out positions so cards arrive one after another, only while the page opens. */
class FczEntrance {
    private val born = SystemClock.uptimeMillis()
    private var count = 0
    fun next(): Int = if (SystemClock.uptimeMillis() - born > 700L || count > 16) -1 else count++
}

val LocalFczEntrance = compositionLocalOf<FczEntrance?> { null }

/** Starts a fresh entrance whenever [key] changes (page opened, playlist opened, tab switched). */
@Composable
fun FczEntranceScope(key: Any?, content: @Composable () -> Unit) {
    val entrance = remember(key) { FczEntrance() }
    CompositionLocalProvider(LocalFczEntrance provides entrance, content = content)
}

/** Card rises, grows and springs into place. [fromSide] slides in from the right instead (list rows). */
@Composable
fun Modifier.fczEnter(fromSide: Boolean = false): Modifier {
    val entrance = LocalFczEntrance.current
    val motion = LocalFczMotion.current
    val index = remember(entrance) { if (!motion || entrance == null) -1 else entrance.next() }
    if (index < 0) return this
    val a = remember(entrance) { Animatable(0f) }
    LaunchedEffect(entrance) {
        delay((if (fromSide) 120L else 80L) + min(index, 10) * (if (fromSide) 34L else 48L))
        a.animateTo(1f, tween(if (fromSide) 440 else 540, easing = FczSpringEasing))
    }
    return this.graphicsLayer {
        val v = a.value
        if (fromSide) {
            translationX = (1f - v) * 60.dp.toPx()
        } else {
            translationY = (1f - v) * 54.dp.toPx()
            val s = 0.93f + 0.07f * v
            scaleX = s
            scaleY = s
        }
        alpha = (v * 2.2f).coerceIn(0f, 1f)
    }
}

// =================================================================== surfaces

/** Soft diagonal colour wash behind every page. */
fun Modifier.fczPageBackground(c: FczColors): Modifier =
    background(Brush.linearGradient(listOf(c.bg, c.bg2), start = Offset.Zero, end = Offset(600f, Float.POSITIVE_INFINITY)))

/** Light on the top edge, line at the bottom: gives a flat card its thickness. */
fun Modifier.fczEdge(c: FczColors, radius: Dp): Modifier = drawWithContent {
    drawContent()
    val r = radius.toPx()
    val w = 1.dp.toPx()
    drawLine(
        Brush.horizontalGradient(0f to Color.Transparent, 0.12f to c.edge, 0.88f to c.edge, 1f to Color.Transparent),
        Offset(r * 0.4f, w / 2f), Offset(size.width - r * 0.4f, w / 2f), w
    )
}

// =================================================================== 3D key

/** Light running along the rim of a key: bright on top, gone at the bottom. Follows round corners. */
internal fun DrawScope.drawKeyRim(at: Offset, box: Size, r: CornerRadius, light: Color) {
    val w = 1.dp.toPx()
    drawRoundRect(
        Brush.verticalGradient(listOf(light, light.copy(alpha = light.alpha * 0.12f)), at.y, at.y + box.height),
        Offset(at.x + w / 2f, at.y + w / 2f), Size(box.width - w, box.height - w),
        CornerRadius((r.x - w / 2f).coerceAtLeast(0f)), style = Stroke(w)
    )
}

/**
 * A key with real thickness: the face sits [depth] above its base and travels down when pressed,
 * then springs back. The size given by [modifier] includes the thickness.
 */
@Composable
fun FczKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    face: Brush,
    side: Color,
    radius: Dp = 11.dp,
    depth: Dp = 3.dp,
    enabled: Boolean = true,
    role: Role = Role.Button,
    contentDescription: String? = null,
    edge: Color = Color.White.copy(alpha = if (LocalFcz.current.isDark) 0.2f else 0.55f),
    content: @Composable BoxScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val down = fczSpringTo(if (pressed) 1f else 0f, damping = 0.42f, stiffness = 900f, label = "key")
    val desc = contentDescription
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.42f)
            .drawBehind {
                val d = depth.toPx()
                val y = d * down.value.coerceIn(-0.35f, 1f)
                val faceSize = Size(size.width, size.height - d)
                val r = CornerRadius(radius.toPx().coerceAtMost(min(faceSize.width, faceSize.height) / 2f))
                drawRoundRect(side, topLeft = Offset(0f, d), size = faceSize, cornerRadius = r)
                drawRoundRect(face, topLeft = Offset(0f, y), size = faceSize, cornerRadius = r)
                drawKeyRim(Offset(0f, y), faceSize, r, edge)
            }
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
            .then(if (desc != null) Modifier.semantics { this.contentDescription = desc } else Modifier)
            .padding(bottom = depth)
            .offset { IntOffset(0, (depth.toPx() * down.value.coerceIn(-0.35f, 1f)).roundToInt()) },
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
fun FczKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    face: Color,
    side: Color,
    radius: Dp = 11.dp,
    depth: Dp = 3.dp,
    enabled: Boolean = true,
    role: Role = Role.Button,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit
) = FczKey(
    onClick, modifier, remember(face) { SolidColor(face) }, side, radius, depth, enabled, role, contentDescription,
    content = content
)

/** Any tappable card or row: sinks slightly under the finger and springs back. */
@Composable
fun Modifier.fczPress(
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role = Role.Button,
    scale: Float = 0.96f,
    slide: Dp = 0.dp
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val p = fczSpringTo(if (pressed) 1f else 0f, damping = 0.45f, stiffness = 600f, label = "press")
    return this
        .graphicsLayer {
            val s = 1f - (1f - scale) * p.value
            scaleX = s
            scaleY = s
            translationX = slide.toPx() * p.value
        }
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
}

// =================================================================== theme reveal

/**
 * Theme change as a circle growing from the finger: keeps a picture of the old look on top and
 * opens a hole in it. If a picture can't be taken, the theme simply changes.
 */
class FczThemeReveal(private val scope: CoroutineScope, private val layer: GraphicsLayer) {
    internal var old by mutableStateOf<ImageBitmap?>(null)
    internal var center = Offset.Zero
    internal val progress = Animatable(0f)

    fun change(at: Offset, motion: Boolean, apply: () -> Unit) {
        if (!motion || old != null) {
            apply()
            return
        }
        scope.launch {
            val picture = try {
                if (layer.size.width > 0) layer.toImageBitmap() else null
            } catch (_: Exception) {
                null
            }
            if (picture == null) {
                apply()
                return@launch
            }
            try {
                center = at
                progress.snapTo(0f)
                old = picture
                apply()
                // The new colours arrive once the setting is stored; start opening right after.
                delay(90)
                withFrameNanos { }
                progress.animateTo(1f, tween(620, easing = CubicBezierEasing(0.45f, 0f, 0.2f, 1f)))
            } finally {
                old = null
            }
        }
    }
}

val LocalFczReveal = staticCompositionLocalOf<FczThemeReveal?> { null }

@Composable
fun rememberFczThemeReveal(layer: GraphicsLayer): FczThemeReveal {
    val scope = rememberCoroutineScope()
    return remember(layer) { FczThemeReveal(scope, layer) }
}

/** Draws the old look with a growing hole over whatever this modifier is attached to. */
fun Modifier.fczRevealOverlay(reveal: FczThemeReveal): Modifier = drawWithContent {
    drawContent()
    val picture = reveal.old ?: return@drawWithContent
    val at = reveal.center
    val far = hypot(max(at.x, size.width - at.x), max(at.y, size.height - at.y))
    val r = far * reveal.progress.value
    val hole = Path().apply { addOval(Rect(at.x - r, at.y - r, at.x + r, at.y + r)) }
    clipPath(hole, ClipOp.Difference) { drawImage(picture) }
}
