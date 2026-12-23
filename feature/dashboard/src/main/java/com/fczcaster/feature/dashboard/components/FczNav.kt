package com.fczcaster.feature.dashboard.components

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.ConnectionStatus
import kotlinx.coroutines.delay

enum class FczTab(val label: String, val icon: ImageVector) {
    LIVE("Live", FczIcons.Radio),
    LIBRARY("Library", FczIcons.Music),
    MIXER("Mixer", FczIcons.Mixer),
    SETUP("Setup", FczIcons.Setup)
}

// =================================================================== glass backdrop

/**
 * Keeps a live picture of the pages so the footer can show them blurred behind its glass.
 * Blur needs Android 12+; older phones get a denser see-through tint instead.
 */
@Stable
class FczBackdrop(val layer: GraphicsLayer) {
    internal val tick = mutableIntStateOf(0)

    /** Attach to the page area: whenever something scrolls, the glass refreshes in the same frame. */
    val scrollWatcher = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            tick.intValue++
            return Offset.Zero
        }
    }

    companion object {
        val canBlur: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    }
}

@Composable
fun rememberFczBackdrop(): FczBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { FczBackdrop(layer) }
}

/** Records the pages into [backdrop] while drawing them normally. */
fun Modifier.fczBackdropSource(backdrop: FczBackdrop): Modifier = drawWithContent {
    backdrop.layer.record { this@drawWithContent.drawContent() }
    drawLayer(backdrop.layer)
}

@Composable
private fun Modifier.fczGlass(backdrop: FczBackdrop, c: FczColors, blurNow: () -> Boolean): Modifier {
    val blurred = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val shape = RoundedCornerShape(24.dp)
    return this
        .onGloballyPositioned { origin = it.positionInRoot() }
        .shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = 0.55f), spotColor = Color.Black.copy(alpha = 0.55f))
        .clip(shape)
        .drawBehind {
            backdrop.tick.intValue
            if (FczBackdrop.canBlur && blurNow()) {
                val r = 15.dp.toPx()
                blurred.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                blurred.record { translate(-origin.x, -origin.y) { drawLayer(backdrop.layer) } }
                drawRect(c.bg2)
                drawLayer(blurred)
                drawRect(c.glass)
            } else if (FczBackdrop.canBlur) {
                drawRect(lerp(c.bg, c.bg2, 0.85f))
                drawRect(c.glass)
            } else {
                drawRect(c.glass.copy(alpha = 0.9f))
            }
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (c.isDark) 0.10f else 0.25f), Color.White.copy(alpha = 0.03f))))
        }
        .border(1.dp, Brush.verticalGradient(listOf(c.edge, Color.White.copy(alpha = 0.12f))), shape)
}

// =================================================================== footer

/**
 * Floating glass footer: Live · Library · [ GO LIVE coin ] · Mixer · Setup.
 * Off air: tap the coin to go live. On air or connecting: tap asks before ending.
 */
@Composable
fun FczBottomNav(
    selected: FczTab?,
    onSelect: (FczTab) -> Unit,
    backdrop: FczBackdrop,
    modifier: Modifier = Modifier,
    air: ConnectionStatus = ConnectionStatus.OFFLINE,
    onGoLive: () -> Unit = {},
    onEnd: () -> Unit = {}
) {
    val c = LocalFcz.current
    var confirmEnd by remember { mutableStateOf(false) }
    var turning by remember { mutableStateOf(true) }
    // Keep the glass in step while a page turns, then refresh it now and then for quiet changes.
    if (FczBackdrop.canBlur) LaunchedEffect(selected, backdrop) {
        turning = true
        val start = withFrameNanos { it }
        while (withFrameNanos { it } - start < 750_000_000L) backdrop.tick.intValue++
        turning = false
        // Live never scrolls behind the footer, so its glass can rest: blurring is costly for the phone.
        while (selected != FczTab.LIVE) {
            delay(450)
            backdrop.tick.intValue++
        }
    }
    Box(modifier.fillMaxWidth().height(74.dp), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().height(60.dp).fczGlass(backdrop, c) { turning || selected != FczTab.LIVE })
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            FczTab.entries.forEachIndexed { index, tab ->
                if (index == 2) Spacer(Modifier.width(74.dp))
                NavKey(tab, tab == selected, { onSelect(tab) }, Modifier.weight(1f))
            }
        }
        AirCoin(
            air = air,
            onClick = { if (air == ConnectionStatus.OFFLINE) onGoLive() else confirmEnd = true },
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
    if (confirmEnd) {
        val live = air == ConnectionStatus.LIVE
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            containerColor = c.card,
            titleContentColor = c.ink,
            textContentColor = c.soft,
            shape = RoundedCornerShape(24.dp),
            title = { Text(if (live) "End the show?" else "Stop connecting?", style = FczType.heading(26.sp)) },
            text = {
                Text(if (live) "Listeners will be disconnected." else "You are not on air yet.", style = FczType.body(15.sp))
            },
            confirmButton = {
                FczButton(if (live) "End show" else "Stop", { confirmEnd = false; onEnd() }, style = FczButtonStyle.RED)
            },
            dismissButton = { FczButton("Keep going", { confirmEnd = false }, style = FczButtonStyle.OUTLINE) }
        )
    }
}

/** 3D tab key: tilted back while idle; flips over, rises and turns blue when chosen. */
@Composable
private fun NavKey(tab: FczTab, on: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = LocalFcz.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val f = fczSpringTo(if (on) 1f else 0f, damping = 0.55f, stiffness = 190f, label = "tab")
    val p = fczSpringTo(if (pressed) 1f else 0f, damping = 0.45f, stiffness = 900f, label = "tabDown")
    Box(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
            .semantics {
                contentDescription = tab.label
                selected = on
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(width = 40.dp, height = 41.dp)
                .graphicsLayer {
                    cameraDistance = 5f * density
                    rotationX = 16f * (1f - f.value) + 360f * f.value
                    translationY = (-4f * f.value + 2.5f * p.value).dp.toPx()
                    val s = 1f + 0.06f * f.value
                    scaleX = s
                    scaleY = s
                }
                .drawBehind { drawTabKey(f, p, c) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                tab.icon, contentDescription = null, tint = lerp(c.soft, Color.White, f.value.coerceIn(0f, 1f)),
                modifier = Modifier.padding(bottom = 3.dp).size(20.dp)
            )
        }
    }
}

private fun DrawScope.drawTabKey(on: State<Float>, press: State<Float>, c: FczColors) {
    val f = on.value.coerceIn(0f, 1f)
    val d = (3f + 1.5f * f) * (1f - 0.8f * press.value.coerceIn(0f, 1f))
    val r = CornerRadius(13.dp.toPx())
    val face = Size(size.width, size.height - 3.dp.toPx())
    drawRoundRect(lerp(Color.Black.copy(alpha = 0.17f), c.litDepth, f), Offset(0f, d.dp.toPx()), face, r)
    val glassTop = Color.White.copy(alpha = if (c.isDark) 0.22f else 0.42f)
    val glassLow = Color.White.copy(alpha = if (c.isDark) 0.08f else 0.14f)
    if (f < 1f) {
        // Solid base first, so the key's side doesn't shine through its glass face.
        drawRoundRect(lerp(c.bg, c.bg2, 0.5f).copy(alpha = 1f - f), Offset.Zero, face, r)
        drawRoundRect(Brush.verticalGradient(listOf(glassTop, glassLow)), Offset.Zero, face, r, alpha = 1f - f)
    }
    if (f > 0f) drawRoundRect(
        Brush.linearGradient(listOf(lerp(c.lit, Color(0xFF6CC4FF), 0.62f), c.lit), Offset.Zero, Offset(size.width * 0.5f, size.height * 0.9f)),
        Offset.Zero, face, r, alpha = f
    )
    drawKeyRim(Offset.Zero, face, r, Color.White.copy(alpha = if (c.isDark) 0.22f else 0.7f))
}

/** The centre coin: green GO LIVE on one side, red END on the other. Flips when the show starts or ends. */
@Composable
private fun AirCoin(air: ConnectionStatus, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val live = air == ConnectionStatus.LIVE
    val linking = air == ConnectionStatus.CONNECTING
    val motion = LocalFczMotion.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val p = fczSpringTo(if (pressed) 1f else 0f, damping = 0.45f, stiffness = 900f, label = "coinDown")
    val turn = fczSpringTo(if (live) 180f else 0f, damping = 0.5f, stiffness = 90f, label = "coin")
    Box(
        modifier
            .size(64.dp)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = when (air) {
                    ConnectionStatus.OFFLINE -> "Go live"
                    ConnectionStatus.CONNECTING -> "Connecting. Tap to cancel"
                    ConnectionStatus.LIVE -> "On air. Tap to end the show"
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (live && motion) AirWaves()
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    cameraDistance = 9f * density
                    rotationY = turn.value
                    translationY = 3.dp.toPx() * p.value
                }
                .drawBehind {
                    val back = turn.value > 90f
                    val r = size.minDimension / 2f
                    val face = if (back) listOf(Color(0xFFFF9A8F), Color(0xFFEF3B35), Color(0xFFB81D1F))
                    else listOf(Color(0xFF86F0BB), Color(0xFF35C480), Color(0xFF1F9C60))
                    val side = if (back) Color(0xFF7C1012) else Color(0xFF14663F)
                    drawCircle(Color.Black.copy(alpha = 0.12f), r * 1.02f, Offset(r, r + 6.dp.toPx()))
                    drawCircle(side, r - 1.dp.toPx(), Offset(r, r + 4.dp.toPx() * (1f - 0.7f * p.value)))
                    // The back face is mirrored by the flip, so its light spot is mirrored too.
                    val lx = if (back) 0.65f else 0.35f
                    drawCircle(
                        Brush.radialGradient(0f to face[0], 0.45f to face[1], 1f to face[2], center = Offset(size.width * lx, size.height * 0.25f), radius = r * 1.75f),
                        r, Offset(r, r)
                    )
                    drawCircle(Color.White.copy(alpha = 0.45f), r - 1.5.dp.toPx(), Offset(r, r), style = Stroke(3.dp.toPx()))
                },
            contentAlignment = Alignment.Center
        ) {
            CoinFace(front = true, turn = turn)
            CoinFace(front = false, turn = turn)
        }
        if (linking) CoinSpinner(motion)
    }
}

@Composable
private fun CoinFace(front: Boolean, turn: State<Float>) {
    val ink = if (front) Color(0xFF06291A) else Color.White
    Column(
        Modifier.graphicsLayer {
            alpha = if ((turn.value <= 90f) == front) 1f else 0f
            rotationY = if (front) 0f else 180f
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        if (front) {
            Canvas(Modifier.size(20.dp)) {
                val o = Offset(size.width / 2f, size.height / 2f)
                drawCircle(ink, size.width * 0.12f, o)
                floatArrayOf(0.29f, 0.46f).forEach { k ->
                    val r = size.width * k
                    val at = Offset(o.x - r, o.y - r)
                    val box = Size(r * 2f, r * 2f)
                    val st = Stroke(size.width * 0.1f, cap = StrokeCap.Round)
                    drawArc(ink, 135f, 90f, false, at, box, style = st)
                    drawArc(ink, -45f, 90f, false, at, box, style = st)
                }
            }
        } else {
            Icon(FczIcons.Stop, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        }
        Text(if (front) "GO LIVE" else "END", style = FczType.label(11.5.sp, weight = FontWeight.Bold), color = ink, maxLines = 1)
    }
}

@Composable
private fun AirWaves() {
    val ticker = fczTicking()
    Canvas(Modifier.size(64.dp)) {
        for (i in 0..1) {
            val v = ticker.loop(2100, i * 0.5f)
            drawCircle(Color(0xFFEF3B35).copy(alpha = 0.7f * (1f - v)), size.minDimension / 2f * (0.85f + v * 0.75f), style = Stroke(3.dp.toPx()))
        }
    }
}

@Composable
private fun CoinSpinner(motion: Boolean) {
    val turn = if (motion) {
        val t = rememberInfiniteTransition(label = "link")
        t.animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart), label = "spin")
    } else {
        null
    }
    Canvas(Modifier.size(70.dp)) {
        val w = 4.dp.toPx()
        drawArc(
            Color(0xFFFFC93C), (turn?.value ?: 0f) - 90f, 150f, false, Offset(w / 2f, w / 2f), Size(size.width - w, size.height - w),
            style = Stroke(w, cap = StrokeCap.Round)
        )
    }
}
