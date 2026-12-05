package com.fczcaster.feature.dashboard.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

// ------------------------------------------------------------------ helpers

private const val CONSOLE_FLOOR_DB = -60f

/** Linear amplitude → 0..1 position on a −60..0 dBFS scale. */
fun consoleDbFrac(linear: Float): Float {
    if (linear <= 0.000_001f) return 0f
    return ((20f * log10(linear) - CONSOLE_FLOOR_DB) / -CONSOLE_FLOOR_DB).coerceIn(0f, 1f)
}

/** Fader gain readout, e.g. "+0.0", "−6.0", "−∞". */
fun consoleGainText(linear: Float): String {
    if (linear <= 0.0005f) return "-∞"
    val db = 20f * log10(linear)
    return (if (db >= 0f) "+" else "") + "%.1f".format(db)
}

/** Peak readout in whole dBFS, "—" when silent. */
fun consolePeakText(linear: Float): String {
    if (linear <= 0.000_01f) return "—"
    return "%.0f".format(20f * log10(linear))
}

fun Modifier.consoleWell(c: ConsoleColors, border: Color = c.line, radius: Dp = 3.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return this.clip(shape).background(c.well).border(1.dp, border, shape)
}

// ------------------------------------------------------------------ keys, tags, toggles

enum class KeyStyle { PLAIN, CYAN, AMBER, LIT, RED }

@Composable
fun ConsoleKey(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: KeyStyle = KeyStyle.PLAIN,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    fontSize: TextUnit = 9.sp,
    horizontalPadding: Dp = 4.dp
) {
    val c = LocalConsoleColors.current
    val (bg, fg, br) = when (style) {
        KeyStyle.PLAIN -> Triple(c.raise, c.dim, c.line)
        KeyStyle.CYAN -> Triple(c.cyan, c.onCyan, c.cyan)
        KeyStyle.AMBER -> Triple(c.amberBg, c.amberText, c.amberBorder)
        KeyStyle.LIT -> Triple(c.lit, c.onLit, c.lit)
        KeyStyle.RED -> Triple(c.red, Color.White, c.red)
    }
    val shape = RoundedCornerShape(2.dp)
    val desc = contentDescription
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(shape)
            .background(bg)
            .border(1.dp, br, shape)
            .drawBehind {
                val h = 2.dp.toPx()
                drawRect(c.keyShadow, topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
            }
            .clickable(enabled = enabled, onClick = onClick)
            .then(if (desc != null) Modifier.semantics { this.contentDescription = desc } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
        } else {
            Text(
                text,
                style = ConsoleType.label(fontSize, FontWeight.Bold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
        }
    }
}

enum class TagStyle { OFF, CYAN, AMBER, RED }

@Composable
fun ConsoleTag(text: String, style: TagStyle, modifier: Modifier = Modifier) {
    val c = LocalConsoleColors.current
    val (bg, fg, br) = when (style) {
        TagStyle.OFF -> Triple(Color.Transparent, c.faint, c.line)
        TagStyle.CYAN -> Triple(c.cyan, c.onCyan, c.cyan)
        TagStyle.AMBER -> Triple(c.amber, Color(0xFF1A1203), c.amber)
        TagStyle.RED -> Triple(c.red, Color.White, c.red)
    }
    val shape = RoundedCornerShape(1.dp)
    Text(
        text,
        style = ConsoleType.label(8.sp, FontWeight.Bold, 0.3.sp),
        color = fg,
        maxLines = 1,
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, br, shape)
            .padding(horizontal = 2.dp, vertical = 2.dp)
    )
}

@Composable
fun ConsoleLamp(color: Color?, modifier: Modifier = Modifier, blink: Boolean = false, size: Dp = 7.dp) {
    val c = LocalConsoleColors.current
    val alpha = if (blink) {
        val t = rememberInfiniteTransition(label = "lamp")
        t.animateFloat(
            initialValue = 1f,
            targetValue = 0.15f,
            animationSpec = infiniteRepeatable(tween(450, easing = LinearEasing), RepeatMode.Reverse),
            label = "lampAlpha"
        ).value
    } else 1f
    Box(
        modifier
            .size(size)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color ?: c.ledOff)
    )
}

@Composable
fun ConsoleToggle(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val c = LocalConsoleColors.current
    val shape = RoundedCornerShape(2.dp)
    Row(
        modifier
            .height(22.dp)
            .alpha(if (enabled) 1f else 0.32f)
            .clip(shape)
            .background(c.raise)
            .border(1.dp, c.line, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(if (checked) c.cyan else c.ledOff))
        Text(
            label,
            style = ConsoleType.label(10.sp, FontWeight.Bold, 0.6.sp),
            color = if (checked) c.strong else c.dim,
            maxLines = 1
        )
    }
}

@Composable
fun <T> ConsoleSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    segmentPadding: Dp = 7.dp
) {
    val c = LocalConsoleColors.current
    val shape = RoundedCornerShape(2.dp)
    Row(
        modifier
            .height(22.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(shape)
            .background(c.field)
            .border(1.dp, c.line, shape)
    ) {
        options.forEachIndexed { i, (value, label) ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
            val on = value == selected
            Box(
                Modifier
                    .fillMaxHeight()
                    .background(if (on) c.lit else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(value) }
                    .padding(horizontal = segmentPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    style = ConsoleType.label(10.sp, FontWeight.Bold, 0.5.sp),
                    color = if (on) c.onLit else c.dim,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun ConsoleChip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val c = LocalConsoleColors.current
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier
            .height(18.dp)
            .clip(shape)
            .background(c.raise)
            .border(1.dp, if (on) c.cyanBorder else c.line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = ConsoleType.label(9.sp, FontWeight.Bold, 0.7.sp),
            color = if (on) c.cyanText else c.dim,
            maxLines = 1
        )
    }
}

@Composable
fun ConsoleLabel(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    val c = LocalConsoleColors.current
    Text(text.uppercase(), style = ConsoleType.label(), color = color ?: c.dim, maxLines = 1, modifier = modifier)
}

// ------------------------------------------------------------------ meters

/**
 * Vertical segmented peak/RMS meter on a −60..0 dBFS scale.
 * Zones: green below −18, amber −18..−6, red above −6. Optional peak-hold tick.
 */
@Composable
fun ConsoleMeter(
    rms: Float,
    peak: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
    hold: Float = 0f
) {
    val c = LocalConsoleColors.current
    Canvas(modifier.clip(RoundedCornerShape(1.dp))) {
        val w = size.width
        val h = size.height
        drawRect(c.meterTrack)
        if (active) {
            val brush = Brush.verticalGradient(
                0f to c.red, 0.1f to c.red,
                0.1f to c.amber, 0.3f to c.amber,
                0.3f to c.green, 1f to c.green,
                startY = 0f, endY = h
            )
            val pk = consoleDbFrac(peak) * h
            if (pk > 0f) drawRect(brush, topLeft = Offset(0f, h - pk), size = Size(w, pk), alpha = 0.38f)
            val rm = consoleDbFrac(rms) * h
            if (rm > 0f) drawRect(brush, topLeft = Offset(0f, h - rm), size = Size(w, rm))
        }
        // LED segment gaps
        val step = 3.dp.toPx()
        val gap = 1.dp.toPx().coerceAtLeast(1f)
        var y = h - step
        while (y > 0f) {
            drawRect(c.meterTrack, topLeft = Offset(0f, y), size = Size(w, gap))
            y -= step
        }
        if (active) {
            val hf = consoleDbFrac(hold)
            if (hf > 0.02f) {
                val tick = 2.dp.toPx()
                val col = when {
                    hf > 0.9f -> c.red
                    hf > 0.7f -> c.amber
                    else -> c.holdTick
                }
                drawRect(col, topLeft = Offset(0f, (h - hf * h - tick / 2f).coerceAtLeast(0f)), size = Size(w, tick))
            }
        }
    }
}

/** Limiter gain-reduction bar, grows downward from the top (0..12 dB). */
@Composable
fun ConsoleGainReductionBar(grDb: Float, modifier: Modifier = Modifier) {
    val c = LocalConsoleColors.current
    Canvas(modifier.clip(RoundedCornerShape(1.dp))) {
        drawRect(c.meterTrack)
        val f = (grDb / 12f).coerceIn(0f, 1f)
        if (f > 0f) drawRect(if (grDb > 6f) c.red else c.amber, size = Size(size.width, size.height * f))
    }
}

/** dB labels for the meters, aligned to the same −60..0 scale. */
@Composable
fun ConsoleMeterScale(modifier: Modifier = Modifier) {
    val c = LocalConsoleColors.current
    BoxWithConstraints(modifier) {
        val h = maxHeight
        val ticks = listOf(0, -6, -12, -18, -24, -30, -40, -50, -60)
        val minor = setOf(-6, -24, -40, -50)
        val minor2 = setOf(-12, -30)
        ticks.forEach { d ->
            val show = when {
                d in minor && h < 170.dp -> false
                d in minor2 && h < 110.dp -> false
                else -> true
            }
            if (show) {
                val frac = (d + 60) / 60f
                Text(
                    if (d == 0) "0" else "${-d}",
                    style = ConsoleType.num(8.sp, FontWeight.Medium),
                    color = c.faint,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(y = h * (1f - frac) - 4.dp)
                        .padding(end = 2.dp)
                )
            }
        }
    }
}

// ------------------------------------------------------------------ fader

/**
 * Slim vertical fader (20×11 dp cap, 2 dp rail). Relative drag — the cap never jumps
 * under your finger, which matters mid-show. Double-tap snaps to unity (0 dB).
 * Position uses an audio taper: p = sqrt(value / maxValue).
 */
@Composable
fun ConsoleFader(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    maxValue: Float,
    modifier: Modifier = Modifier,
    capLineColor: Color? = null,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val c = LocalConsoleColors.current
    var local by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(value) { if (!dragging) local = value }
    val onChange by rememberUpdatedState(onValueChange)
    val onFinish by rememberUpdatedState(onValueChangeFinished)
    val lineColor = capLineColor ?: c.capLine
    val desc = contentDescription

    Canvas(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .then(if (desc != null) Modifier.semantics { this.contentDescription = desc } else Modifier)
            .pointerInput(maxValue, enabled) {
                if (!enabled) return@pointerInput
                detectVerticalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false; onFinish(local) },
                    onDragCancel = { dragging = false; onFinish(local) },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        val capH = 11.dp.toPx()
                        val travel = (size.height - capH).coerceAtLeast(1f)
                        val p = sqrt((local / maxValue).coerceIn(0f, 1f))
                        val np = (p - dy / travel).coerceIn(0f, 1f)
                        local = maxValue * np * np
                        onChange(local)
                    }
                )
            }
            .pointerInput(maxValue, enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onDoubleTap = {
                    local = 1f.coerceAtMost(maxValue)
                    onChange(local)
                    onFinish(local)
                })
            }
    ) {
        val w = size.width
        val h = size.height
        val capH = 11.dp.toPx()
        val capW = 20.dp.toPx().coerceAtMost(w)
        val travel = (h - capH).coerceAtLeast(1f)
        val cx = w / 2f
        // rail
        val railW = 2.dp.toPx()
        drawRoundRect(
            c.rail,
            topLeft = Offset(cx - railW / 2f, 0f),
            size = Size(railW, h),
            cornerRadius = CornerRadius(railW, railW)
        )
        // unity tick
        val pu = sqrt((1f / maxValue).coerceIn(0f, 1f))
        val uy = (1f - pu) * travel + capH / 2f
        val tickW = 10.dp.toPx()
        drawRect(c.faint, topLeft = Offset(cx - tickW / 2f, uy), size = Size(tickW, 1.dp.toPx().coerceAtLeast(1f)))
        // cap
        val p = sqrt((local / maxValue).coerceIn(0f, 1f))
        val y = (1f - p) * travel
        val x = cx - capW / 2f
        val r = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        drawRoundRect(c.capShadow, topLeft = Offset(x, y + 1.5.dp.toPx()), size = Size(capW, capH), cornerRadius = r)
        drawRoundRect(
            Brush.verticalGradient(listOf(c.capTop, c.capBottom, c.capTop), startY = y, endY = y + capH),
            topLeft = Offset(x, y),
            size = Size(capW, capH),
            cornerRadius = r
        )
        val lh = 1.5.dp.toPx()
        drawRect(lineColor, topLeft = Offset(x + 2.dp.toPx(), y + capH / 2f - lh / 2f), size = Size(capW - 4.dp.toPx(), lh))
    }
}

// ------------------------------------------------------------------ hold-to-confirm transport

enum class HoldKind { GO, STOP, BUSY }

private data class HoldLook(val border: Color, val stripeA: Color, val stripeB: Color, val fill: Color, val text: Color)

/**
 * Guarded transport bar: the action fires only after holding for [durationMs].
 * Letting go early cancels — prevents an accidental mid-show tap from ending the broadcast.
 */
@Composable
fun ConsoleHoldBar(
    title: String,
    subtitle: String,
    kind: HoldKind,
    durationMs: Int,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalConsoleColors.current
    val haptic = LocalHapticFeedback.current
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val confirm by rememberUpdatedState(onConfirm)
    val look = when (kind) {
        HoldKind.GO -> HoldLook(c.goBorder, c.goStripeA, c.goStripeB, c.green, c.goText)
        HoldKind.STOP -> HoldLook(c.stopBorder, c.stopStripeA, c.stopStripeB, c.red, c.red)
        HoldKind.BUSY -> HoldLook(c.amberBorder, c.amberBg, c.amberBg, c.amber, c.amberText)
    }
    val border = look.border
    val stripeA = look.stripeA
    val stripeB = look.stripeB
    val fill = look.fill
    val text = look.text
    val holding = progress.value > 0.02f
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier
            .clip(shape)
            .background(stripeA)
            .drawBehind {
                // diagonal hazard stripes
                val step = 16.dp.toPx()
                val sw = 8.dp.toPx()
                var x = -size.height
                while (x < size.width + size.height) {
                    drawLine(stripeB, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = sw)
                    x += step
                }
                val f = progress.value
                if (f > 0f) drawRect(fill, size = Size(size.width * f, size.height))
            }
            .border(1.dp, border, shape)
            .pointerInput(kind, durationMs) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        progress.snapTo(0f)
                        progress.animateTo(1f, tween(durationMs, easing = LinearEasing))
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        confirm()
                        progress.snapTo(0f)
                    }
                    tryAwaitRelease()
                    if (job.isActive) {
                        job.cancel()
                        scope.launch { progress.animateTo(0f, tween(160)) }
                    }
                })
            }
            .semantics { this.contentDescription = "$title, $subtitle" }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = ConsoleType.label(15.sp, FontWeight.Bold, 2.sp),
                color = if (holding) Color.White else text,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Text(
                subtitle,
                style = ConsoleType.num(10.sp, FontWeight.Normal).copy(lineHeight = 13.sp),
                color = if (holding) Color.White else c.dim,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

// ------------------------------------------------------------------ small layout bits

@Composable
fun ConsoleHairline(modifier: Modifier = Modifier) {
    val c = LocalConsoleColors.current
    Box(modifier.fillMaxWidth().height(1.dp).background(c.line))
}

@Composable
fun ConsoleTeleCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    bar: Float? = null,
    barColor: Color? = null
) {
    val c = LocalConsoleColors.current
    Box(modifier.fillMaxHeight().background(c.well)) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            ConsoleLabel(label)
            Text(value, style = ConsoleType.num(11.sp), color = valueColor ?: c.ink, maxLines = 1, overflow = TextOverflow.Clip)
        }
        if (bar != null) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(bar.coerceIn(0f, 1f))
                    .height(2.dp)
                    .background(barColor ?: c.green)
            )
        }
    }
}
