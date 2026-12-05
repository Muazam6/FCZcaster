package com.fczcaster.feature.dashboard.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.ConnectionStatus
import kotlin.math.log10

/** Fixed broadcast semantics colours: identical in every accent/theme so ON AIR always reads as ON AIR. */
object StudioColors {
    val OnAir = Color(0xFFFF3B30)
    val OnAirDim = Color(0xFF5A1612)
    val Connecting = Color(0xFFFFB020)
    val Live = Color(0xFF30D158)
    val MeterGreen = Color(0xFF30D158)
    val MeterAmber = Color(0xFFFFC233)
    val MeterRed = Color(0xFFFF453A)
    val MeterOff = Color(0x1FFFFFFF)
}

// ---------------------------------------------------------------- containers

/** Flat studio panel: tonal surface + hairline outline, no decorative artwork. */
@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Icon(
                            icon, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    SectionLabel(title, Modifier.weight(1f))
                    trailing()
                }
            }
            content()
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1
    )
}

// ---------------------------------------------------------------- status

@Composable
fun OnAirBadge(status: ConnectionStatus, modifier: Modifier = Modifier, large: Boolean = false) {
    val transition = rememberInfiniteTransition(label = "onAir")
    val pulse by transition.animateFloat(
        initialValue = 1f, targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse"
    )
    val (label, bg, fg) = when (status) {
        ConnectionStatus.LIVE -> Triple("ON AIR", StudioColors.OnAir, Color.White)
        ConnectionStatus.CONNECTING -> Triple("CONNECTING", StudioColors.Connecting.copy(alpha = 0.18f), StudioColors.Connecting)
        ConnectionStatus.OFFLINE -> Triple("OFF AIR", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = if (large) 14.dp else 10.dp, vertical = if (large) 7.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(if (large) 9.dp else 7.dp)
                .alpha(if (status == ConnectionStatus.OFFLINE) 1f else pulse)
                .clip(CircleShape)
                .background(fg)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            color = fg,
            style = (if (large) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelSmall)
                .copy(fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        )
    }
}

@Composable
fun BlinkingDot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    val transition = rememberInfiniteTransition(label = "blink")
    val a by transition.animateFloat(1f, 0.2f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Box(modifier.size(size).alpha(a).clip(CircleShape).background(color))
}

/** Compact telemetry tile: big monospaced value, small caption. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, accent: Color? = null) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
            color = accent ?: MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Clip
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/** Full-width warning strip (mic silenced by a call, errors, reconnecting…). */
@Composable
fun AlertStrip(text: String, color: Color, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, color = color, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

// ---------------------------------------------------------------- meters

private const val METER_FLOOR_DB = -60f

/** Linear amplitude (0..1+) to 0..1 meter position on a -60..0 dBFS scale. */
fun meterPosition(linear: Float): Float {
    if (linear <= 0.000_001f) return 0f
    val db = 20f * log10(linear)
    return ((db - METER_FLOOR_DB) / -METER_FLOOR_DB).coerceIn(0f, 1f)
}

fun linearToDbText(linear: Float): String {
    if (linear <= 0.000_01f) return "-inf"
    val db = 20f * log10(linear)
    return if (db <= -59.5f) "-inf" else "%.1f".format(db)
}

private fun segmentColor(position: Float): Color = when {
    position >= 1f - 6f / 60f -> StudioColors.MeterRed      // > -6 dBFS
    position >= 1f - 18f / 60f -> StudioColors.MeterAmber   // -18..-6 dBFS
    else -> StudioColors.MeterGreen
}

/**
 * Segmented LED meter on a dBFS scale (-60..0). [rms] lights the segments, [peak] draws a bright
 * tick, [hold] draws a held tick. Horizontal by default; set [vertical] for channel strips.
 */
@Composable
fun LedMeter(
    rms: Float,
    peak: Float,
    modifier: Modifier = Modifier,
    hold: Float = 0f,
    vertical: Boolean = false,
    segments: Int = 30
) {
    val off = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val level = meterPosition(rms)
    val peakPos = meterPosition(peak)
    val holdPos = meterPosition(hold)
    Canvas(modifier.semantics { contentDescription = "Level ${linearToDbText(peak)} dBFS" }) {
        val gap = 2.dp.toPx()
        val n = segments
        val length = if (vertical) size.height else size.width
        val thickness = if (vertical) size.width else size.height
        val seg = (length - gap * (n - 1)) / n
        for (i in 0 until n) {
            val segStart = i.toFloat() / n
            val lit = segStart < level
            val color = if (lit) segmentColor(segStart) else off
            val along = i * (seg + gap)
            if (vertical) {
                drawRoundRect(color, Offset(0f, length - along - seg), Size(thickness, seg), CornerRadius(1.5.dp.toPx()))
            } else {
                drawRoundRect(color, Offset(along, 0f), Size(seg, thickness), CornerRadius(1.5.dp.toPx()))
            }
        }
        fun tick(pos: Float, alpha: Float) {
            if (pos <= 0f) return
            val idx = (pos * n).toInt().coerceIn(0, n - 1)
            val along = idx * (seg + gap)
            val c = segmentColor(idx.toFloat() / n).copy(alpha = alpha)
            if (vertical) drawRect(c, Offset(0f, length - along - seg), Size(thickness, seg))
            else drawRect(c, Offset(along, 0f), Size(seg, thickness))
        }
        tick(holdPos, 0.85f)
        tick(peakPos, 1f)
    }
}

/** dB scale captions for a horizontal LedMeter. */
@Composable
fun MeterScale(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("-60", "-40", "-24", "-18", "-12", "-6", "0").forEach {
            Text(it, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
    }
}

/** Labelled meter row: name, meter, numeric peak. */
@Composable
fun MeterRow(label: String, rms: Float, peak: Float, modifier: Modifier = Modifier, hold: Float = 0f) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp), maxLines = 1)
        LedMeter(rms, peak, Modifier.weight(1f).height(10.dp), hold = hold)
        Text(
            linearToDbText(peak),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = if (peak >= 0.89f) StudioColors.MeterRed else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(44.dp).padding(start = 8.dp), maxLines = 1
        )
    }
}

// ---------------------------------------------------------------- controls

/**
 * Hardware-style fader. Vertical drag (or horizontal when [vertical] = false) adjusts the value;
 * double-tap resets to [defaultValue] (unity). Calls [onValueChangeFinished] on release.
 */
@Composable
fun Fader(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..2f,
    defaultValue: Float = 1f,
    vertical: Boolean = true,
    enabled: Boolean = true,
    onValueChangeFinished: (Float) -> Unit = {}
) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val cap = MaterialTheme.colorScheme.onSurface
    val span = valueRange.endInclusive - valueRange.start
    val latestValue by rememberUpdatedState(value)
    val latestChange by rememberUpdatedState(onValueChange)
    val latestFinished by rememberUpdatedState(onValueChangeFinished)
    var dragValue by remember { mutableFloatStateOf(value) }
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val unityFraction = ((defaultValue - valueRange.start) / span).coerceIn(0f, 1f)

    Canvas(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .pointerInput(enabled, vertical) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { dragValue = latestValue },
                    onDragEnd = { latestFinished(dragValue) },
                    onDragCancel = { latestFinished(dragValue) }
                ) { change, drag ->
                    change.consume()
                    val length = if (vertical) size.height else size.width
                    val delta = (if (vertical) -drag.y else drag.x) / length * span
                    dragValue = (dragValue + delta).coerceIn(valueRange.start, valueRange.endInclusive)
                    latestChange(dragValue)
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onDoubleTap = {
                    latestChange(defaultValue)
                    latestFinished(defaultValue)
                })
            }
    ) {
        val trackW = 6.dp.toPx()
        val capLong = 34.dp.toPx()
        val capShort = 16.dp.toPx()
        if (vertical) {
            val cx = size.width / 2f
            val usable = size.height - capShort
            val top = capShort / 2f
            drawRoundRect(track, Offset(cx - trackW / 2, top), Size(trackW, usable), CornerRadius(trackW))
            val y = top + usable * (1f - fraction)
            drawRoundRect(primary, Offset(cx - trackW / 2, y), Size(trackW, top + usable - y), CornerRadius(trackW))
            // unity mark
            val uy = top + usable * (1f - unityFraction)
            drawLine(cap.copy(alpha = 0.35f), Offset(cx - capLong / 2, uy), Offset(cx - trackW, uy), 1.dp.toPx())
            drawLine(cap.copy(alpha = 0.35f), Offset(cx + trackW, uy), Offset(cx + capLong / 2, uy), 1.dp.toPx())
            // cap
            drawRoundRect(cap, Offset(cx - capLong / 2, y - capShort / 2), Size(capLong, capShort), CornerRadius(4.dp.toPx()))
            drawLine(primary, Offset(cx - capLong / 2 + 4.dp.toPx(), y), Offset(cx + capLong / 2 - 4.dp.toPx(), y), 2.dp.toPx())
        } else {
            val cy = size.height / 2f
            val usable = size.width - capShort
            val left = capShort / 2f
            drawRoundRect(track, Offset(left, cy - trackW / 2), Size(usable, trackW), CornerRadius(trackW))
            val x = left + usable * fraction
            drawRoundRect(primary, Offset(left, cy - trackW / 2), Size(x - left, trackW), CornerRadius(trackW))
            val ux = left + usable * unityFraction
            drawLine(cap.copy(alpha = 0.35f), Offset(ux, cy - capLong / 2), Offset(ux, cy - trackW), 1.dp.toPx())
            drawRoundRect(cap, Offset(x - capShort / 2, cy - capLong / 2), Size(capShort, capLong), CornerRadius(4.dp.toPx()))
            drawLine(primary, Offset(x, cy - capLong / 2 + 4.dp.toPx()), Offset(x, cy + capLong / 2 - 4.dp.toPx()), 2.dp.toPx())
        }
    }
}

/** Gain value as dB text for a linear fader (1.0 = 0 dB). */
fun gainDbText(linear: Float): String {
    if (linear <= 0.0001f) return "-inf dB"
    val db = 20f * log10(linear)
    return (if (db >= 0) "+" else "") + "%.1f dB".format(db)
}

/** Big latching button (MIC, REC…). Lit colour when [active]. */
@Composable
fun LatchButton(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = StudioColors.OnAir,
    enabled: Boolean = true
) {
    val bg by animateColorAsState(
        if (active) activeColor else MaterialTheme.colorScheme.surfaceContainerHighest, label = "latchBg"
    )
    val fg = if (active) Color.White else MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Segmented single-choice control. */
@Composable
fun <T> ChoiceRow(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                label = { Text(label(option), maxLines = 1, style = MaterialTheme.typography.labelMedium) }
            )
        }
    }
}

/** Settings row with title, optional description and a switch. */
@Composable
fun SwitchSetting(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true
) {
    Row(
        modifier.fillMaxWidth().clickable(enabled = enabled) { onCheckedChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/** Title + description stacked above a control (choice rows, sliders). */
@Composable
fun SettingBlock(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        content()
    }
}

/** Vertical channel strip: name, meter + fader, dB readout, mute. */
@Composable
fun ChannelStrip(
    name: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    rms: Float,
    peak: Float,
    muted: Boolean,
    onMuteChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..2f,
    defaultValue: Float = 1f,
    hold: Float = 0f,
    onValueChangeFinished: (Float) -> Unit = {},
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(name.uppercase(), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp),
            fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            LedMeter(rms, peak, Modifier.width(8.dp).fillMaxHeight(), hold = hold, vertical = true, segments = 24)
            Spacer(Modifier.width(6.dp))
            Fader(
                value = value,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                valueRange = valueRange,
                defaultValue = defaultValue,
                modifier = Modifier.width(44.dp).fillMaxHeight()
            )
        }
        Text(gainDbText(value), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        val muteBg = if (muted) StudioColors.MeterAmber else MaterialTheme.colorScheme.surfaceContainerHighest
        Box(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(muteBg)
                .clickable { onMuteChange(!muted) },
            contentAlignment = Alignment.Center
        ) {
            Text("MUTE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                color = if (muted) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
