package com.fczcaster.feature.dashboard.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AudioMeterLevels
import com.fczcaster.core.model.ConnectionStatus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val BANDS = 24
private const val ROWS = 16

/**
 * Turns the live meter levels into movement. The bars follow the real loudness of the mix; the
 * wobble between neighbouring bars is decoration (the app doesn't analyse frequencies).
 */
class FczSound {
    val bands = FloatArray(BANDS)
    var kick = 0f; private set
    var talk = 0f; private set
    var music = 0f; private set
    var time = 0f; private set
    var angle = 0f
    var spin = 0f
    var hop = 0f; private set
    val shocks = ArrayList<Float>(4)

    /** Bumped once per drawn frame; canvases read it so only they redraw. */
    internal val frame = mutableIntStateOf(0)
    internal val history = Array(ROWS) { FloatArray(BANDS) }
    internal val wave = FloatArray(40)
    internal var sinceRow = 0f
    private var lastMusic = 0f
    private val dotX = FloatArray(26) { pseudo(it * 3 + 1) }
    private val dotY = FloatArray(26) { pseudo(it * 7 + 2) }
    private val dotS = FloatArray(26) { 0.3f + 0.7f * pseudo(it * 5 + 3) }

    /** Being played with right now: worth drawing at full speed. */
    val touched: Boolean get() = abs(spin) > 0.4f || shocks.isNotEmpty() || hop > 0f

    fun knock() {
        shocks.add(0f)
        hop = 1f
    }

    fun step(dt: Float, m: AudioMeterLevels, motion: Boolean) {
        time += dt
        // Loudness on a dB scale: about -45 dBFS reads as nothing, -6 dBFS as full.
        val loud = ((fczMeterFrac(m.musicRms) - 0.25f) / 0.65f).coerceIn(0f, 1f)
        val peak = fczSafe(m.musicPeak)
        val rise = peak - lastMusic
        lastMusic += (peak - lastMusic) * ease(dt, 10f)
        kick = max(kick * exp(-dt * 5f), (rise * 2.6f).coerceIn(0f, 1f) * loud)
        music += (loud - music) * ease(dt, 16f)
        val voice = ((fczMeterFrac(m.micRms) - 0.3f) / 0.55f).coerceIn(0f, 1f)
        talk += (voice - talk) * ease(dt, 20f)
        for (i in 0 until BANDS) {
            val n = 0.5f + 0.5f * sin(time * (3f + i * 0.43f) + i * 1.9f)
            val target = min(1f, loud * ((if (i < 6) kick * 0.6f else 0.12f) + n * (0.80f - i * 0.017f)))
            bands[i] += (target - bands[i]) * ease(dt, if (target > bands[i]) 26f else 8f)
        }
        spin *= exp(-dt * 2f)
        angle += (if (motion) dt * (0.18f + kick * 0.35f) else 0f) + spin * dt
        hop = max(0f, hop - dt * 1.5f)
        for (i in shocks.indices.reversed()) {
            val q = shocks[i] + dt * 1.3f
            if (q >= 1f) shocks.removeAt(i) else shocks[i] = q
        }
        if (motion) for (i in dotY.indices) {
            dotY[i] -= dt * (0.03f + music * 0.16f) * dotS[i]
            if (dotY[i] < 0f) {
                dotY[i] = 1f
                dotX[i] = pseudo((time * 1000f).toInt() + i * 31)
            }
        }
        sinceRow += dt / 0.055f
        if (sinceRow >= 1f) {
            sinceRow -= sinceRow.toInt()
            val gain = min(1f, fczMeterFrac(m.masterRms) * 1.15f)
            val row = history[ROWS - 1]
            for (r in ROWS - 1 downTo 1) history[r] = history[r - 1]
            for (i in 0 until BANDS) row[i] = max(bands[i], talk * (0.35f + 0.65f * abs(sin(i * 1.3f + time * 9f)))) * gain
            history[0] = row
            wave.copyInto(wave, 0, 1)
            wave[wave.size - 1] = ((fczMeterFrac(m.masterRms) - 0.25f) / 0.7f).coerceIn(0f, 1f)
        }
    }

    internal fun DrawScope.drawDots(color: Color) {
        for (i in dotX.indices) {
            drawCircle(
                color.copy(alpha = (dotS[i] * 0.5f * sin(dotY[i] * PI.toFloat())).coerceIn(0f, 1f)),
                radius = dotS[i] * 1.7.dp.toPx(), center = Offset(dotX[i] * size.width, dotY[i] * size.height)
            )
        }
    }

    private fun ease(dt: Float, k: Float) = 1f - exp(-dt * k)

    private fun pseudo(n: Int): Float {
        val x = sin(n * 12.9898) * 43758.5453
        return (x - kotlin.math.floor(x)).toFloat()
    }
}

/** Steps the sound graphics on the shared clock; about 12 times a second with animations off. */
@Composable
fun rememberFczSound(meters: () -> AudioMeterLevels): FczSound {
    val sound = remember { FczSound() }
    val read by rememberUpdatedState(meters)
    val motion = LocalFczMotion.current
    val ticker = LocalFczTicker.current
    DisposableEffect(ticker, motion) {
        var last = 0L
        val step: (Long) -> Boolean = { now ->
            if (last == 0L) last = now
            val elapsed = now - last
            if (motion || elapsed >= 80_000_000L) {
                last = now
                sound.step(min(0.1f, elapsed / 1_000_000_000f), read(), motion)
                sound.frame.intValue++
            }
            motion && sound.touched
        }
        ticker.add(step)
        onDispose { ticker.remove(step) }
    }
    return sound
}

// =================================================================== the sound ring

/** Brushes and paths that don't change between frames. */
private class RingPaint {
    var key = ""
    lateinit var orb: Brush
    lateinit var glow: Brush
    lateinit var shade: Brush
    val circle = Path()
}

/**
 * Live hero: a tilted ring of bars around a ball with the presenter's photo (or first letter).
 * Blue off air, amber while connecting, red with rolling waves on air. Drag to spin, tap to bounce.
 */
@Composable
fun FczSoundRing(
    sound: FczSound,
    air: ConnectionStatus,
    photo: ImageBitmap?,
    initial: String,
    micOn: Boolean,
    modifier: Modifier = Modifier
) {
    val motion = LocalFczMotion.current
    val measurer = rememberTextMeasurer(1)
    val letter = remember(initial) {
        measurer.measure(initial, FczType.heading(39.sp).copy(color = Color.White))
    }
    val paint = remember { RingPaint() }
    Canvas(
        modifier
            .fillMaxSize()
            .semantics { contentDescription = "Sound ring" }
            .pointerInput(Unit) { detectTapGestures { sound.knock() } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dx ->
                    change.consume()
                    val turn = dx / density
                    sound.angle += turn * 0.008f
                    sound.spin = (turn * 0.32f).coerceIn(-9f, 9f)
                }
            }
    ) {
        sound.frame.intValue
        drawRing(sound, air, photo, letter, micOn, motion, paint)
    }
}

private fun DrawScope.drawRing(
    s: FczSound, air: ConnectionStatus, photo: ImageBitmap?, letter: TextLayoutResult, micOn: Boolean, motion: Boolean, paint: RingPaint
) {
    val d = density
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val k = (h / d / 206f).coerceIn(0.5f, 1.25f)
    val cx = w / 2f
    val cy = h * 0.655f
    val ring = min(170f * d, min(w * 0.42f, h * 1.15f))
    val live = air == ConnectionStatus.LIVE
    val linking = air == ConnectionStatus.CONNECTING
    val main = if (live) Color(0xFFFF5C50) else if (linking) Color(0xFFFFBE46) else Color(0xFF39B6F5)
    val hot = if (live) Color(0xFFFFBE78) else if (linking) Color(0xFFFFE696) else Color(0xFF78EBEB)
    val ball = 39f * k * d
    val key = "$air ${w.toInt()} ${h.toInt()}"
    if (paint.key != key) {
        paint.key = key
        paint.glow = Brush.radialGradient(listOf(main, main.copy(alpha = 0f)), Offset.Zero, 150f * d)
        val o = if (live) listOf(Color(0xFFFFC4B8), Color(0xFFEF3B35), Color(0xFF8F1416))
        else if (linking) listOf(Color(0xFFFFF0C4), Color(0xFFF5B83D), Color(0xFFA86400))
        else listOf(Color(0xFFD4F1FF), Color(0xFF1E8DF0), Color(0xFF073F7E))
        paint.orb = Brush.radialGradient(0f to o[0], 0.45f to o[1], 1f to o[2], center = Offset(-ball * 0.35f, -ball * 0.45f), radius = ball * 1.35f)
        // Darkens and tints a photo towards its rim, so it looks like part of the ball.
        paint.shade = Brush.radialGradient(0f to Color.Transparent, 0.55f to Color.Transparent, 1f to o[2].copy(alpha = 0.85f),
            center = Offset(-ball * 0.15f, -ball * 0.2f), radius = ball * 1.15f)
        paint.circle.reset()
        paint.circle.addOval(Rect(-ball, -ball, ball, ball))
    }
    val by = h * 0.4f + (if (motion) sin(s.time * 1.5f) * 3f * d else 0f) - sin(s.hop * PI.toFloat()) * 22f * k * d - s.kick * 3f * d
    val grow = 1f + s.talk * 0.16f + s.kick * 0.035f

    translate(cx, by) {
        drawCircle(paint.glow, radius = 150f * d, center = Offset.Zero, alpha = (0.3f + s.kick * 0.18f + s.talk * 0.2f).coerceAtMost(1f))
    }
    with(s) { drawDots(hot) }

    fun wave(q: Float, reach: Float, color: Color, width: Float) {
        val rx = ring * reach
        val ry = rx * 0.3f
        if (q in 0f..1f && rx > 0f) drawOval(color, Offset(cx - rx, cy - ry), Size(rx * 2f, ry * 2f), style = Stroke(width))
    }
    if (live && motion) for (i in 0..2) {
        val q = (s.time * 0.42f + i / 3f) % 1f
        wave(q, 0.5f + q * 1.1f, main.copy(alpha = (1f - q) * 0.55f), 2f * d)
    }
    s.shocks.forEach { q -> wave(q, q * 1.5f, Color.White.copy(alpha = 1f - q), 5f * (1f - q) * d + 0.5f) }

    val n = 76
    fun half(front: Boolean) {
        for (i in 0 until n) {
            val a = i / n.toFloat() * 2f * PI.toFloat() + s.angle
            val z = sin(a)
            if ((z >= 0f) != front) continue
            val x = cx + ring * cos(a)
            val y = cy + ring * 0.3f * z
            val sc = 0.72f + 0.28f * z
            val b = s.bands[((BANDS - 1) * abs(1f - 2f * ((i / n.toFloat() * 2f) % 1f))).roundToInt()]
            val v = (4f + b * 50f + s.talk * 14f) * sc * k * d
            val alpha = 0.3f + 0.7f * (z + 1f) / 2f
            val sw = 5.2f * sc * d * min(1f, k * 1.15f)
            drawLine(main.copy(alpha = alpha * 0.16f), Offset(x, y + 4f * d), Offset(x, y + 4f * d + v * 0.38f), sw, StrokeCap.Round)
            drawLine((if (b > 0.5f) hot else main).copy(alpha = alpha), Offset(x, y), Offset(x, y - v), sw, StrokeCap.Round)
        }
    }
    half(false)
    drawOval(Color.Black.copy(alpha = 0.4f), Offset(cx - ball * 0.9f, cy - 4f * d), Size(ball * 1.8f, 16f * d * k))

    translate(cx, by) {
        scale(grow, grow, Offset.Zero) {
            drawCircle(paint.orb, radius = ball, center = Offset.Zero)
            if (photo != null) {
                val side = min(photo.width, photo.height)
                val r = (ball * 0.9f)
                scale(0.9f, 0.9f, Offset.Zero) {
                    clipPath(paint.circle) {
                        drawImage(
                            photo,
                            srcOffset = IntOffset((photo.width - side) / 2, (photo.height - side) / 2),
                            srcSize = IntSize(side, side),
                            dstOffset = IntOffset(-ball.roundToInt(), -ball.roundToInt()),
                            dstSize = IntSize((ball * 2).roundToInt(), (ball * 2).roundToInt())
                        )
                    }
                }
                drawCircle(paint.shade, radius = r, center = Offset.Zero)
            } else {
                val f = ball / (39f * d)
                scale(f, f, Offset.Zero) {
                    drawText(letter, topLeft = Offset(-letter.size.width / 2f, -letter.size.height / 2f))
                }
            }
            rotate(-29f, Offset(-ball * 0.3f, -ball * 0.56f)) {
                drawOval(
                    Color.White.copy(alpha = if (photo != null) 0.2f else 0.35f),
                    Offset(-ball * 0.66f, -ball * 0.73f), Size(ball * 0.72f, ball * 0.34f)
                )
            }
        }
        if (micOn) {
            drawCircle(
                Color.White.copy(alpha = (0.35f + s.talk * 0.6f).coerceAtMost(1f)),
                radius = ball * grow + (6f + s.talk * 10f) * d, center = Offset.Zero, style = Stroke(3f * d)
            )
        }
    }
    half(true)
}

// =================================================================== mixer landscape

/** The last second of sound as rolling hills: the newest line is at the front. */
@Composable
fun FczSoundLandscape(sound: FczSound, live: Boolean, modifier: Modifier = Modifier) {
    val path = remember { Path() }
    Canvas(modifier) {
        sound.frame.intValue
        val d = density
        val w = size.width
        val h = size.height
        val top = if (live) Color(0xFFFFBE78) else Color(0xFF8CF0EB)
        val low = if (live) Color(0xFFEF3B35) else Color(0xFF1E8DF0)
        val pts = 35
        for (r in ROWS - 1 downTo 0) {
            val p = 1f / (1f + (r + sound.sinceRow.coerceIn(0f, 1f)) * 0.15f)
            val y = 20f * d + (h - 28f * d) * p * 0.98f
            val hw = w * 0.56f * p
            val alpha = 1f - r / (ROWS + 2f)
            val row = sound.history[r]
            path.rewind()
            path.moveTo(w / 2f - hw, y)
            var px = w / 2f - hw
            var py = y
            for (i in 0 until pts) {
                val b = row[(abs(pts / 2 - i) * (BANDS - 1f) / (pts / 2)).roundToInt()] * sin((i + 1f) / (pts + 1f) * PI.toFloat())
                val x = w / 2f - hw + hw * 2f * (i + 0.5f) / pts
                val yy = y - b * h * 0.55f * p
                path.quadraticTo(px, py, (px + x) / 2f, (py + yy) / 2f)
                px = x
                py = yy
            }
            path.lineTo(w / 2f + hw, y)
            drawPath(path, Color(0xFF15171B))
            drawPath(
                path,
                Brush.verticalGradient(listOf(top.copy(alpha = alpha), low.copy(alpha = alpha)), y - h * 0.45f * p, y),
                style = Stroke((0.8f + 1.6f * p) * d)
            )
        }
    }
}

/** Small rolling waveform of the output (recording row). Flat and grey while nothing is recorded. */
@Composable
fun FczWaveform(sound: FczSound, active: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        sound.frame.intValue
        val n = sound.wave.size
        val pad = 8.dp.toPx()
        val step = (size.width - pad * 2f) / n
        for (i in 0 until n) {
            val v = if (active) sound.wave[i] else 0.03f
            val bar = max(2.dp.toPx(), v * size.height * 0.8f)
            drawRect(
                if (active) Color(0xFFFF5C50) else Color(0xFF6D747F),
                Offset(pad + i * step, (size.height - bar) / 2f), Size(max(1f, step * 0.62f), bar)
            )
        }
    }
}
