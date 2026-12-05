package com.fczcaster.feature.dashboard.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.fczcaster.core.model.ConnectionStatus
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object FczControls {
    val ButtonHeight = 36.dp
    val ButtonPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
    val SliderHeight = 28.dp
    val ThumbSize = 14.dp
    val TrackHeight = 3.dp
    val KnobSize = 64.dp
    val CompactKnobSize = 72.dp
    val VerticalVuHeight = 140.dp
    val VerticalVuWidth = 16.dp
}

private const val KNOB_ARC_START = 135f
private const val KNOB_ARC_SWEEP = 270f

private fun knobFraction(value: Float, range: ClosedFloatingPointRange<Float>): Float =
    ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)

private fun knobAngleForValue(value: Float, range: ClosedFloatingPointRange<Float>): Float =
    KNOB_ARC_START + knobFraction(value, range) * KNOB_ARC_SWEEP

private fun knobTouchAngle(center: Offset, position: Offset): Float {
    val dx = position.x - center.x
    val dy = position.y - center.y
    return (Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 360f) % 360f
}

/** Shortest signed angle delta in degrees, range (-180, 180]. */
private fun shortestAngleDelta(from: Float, to: Float): Float {
    var delta = to - from
    while (delta > 180f) delta -= 360f
    while (delta < -180f) delta += 360f
    return delta
}

private fun formatKnobValue(value: Float, range: ClosedFloatingPointRange<Float>): String =
    if (range.endInclusive <= 1f) {
        "${(knobFraction(value, range) * 100).toInt()}%"
    } else {
        "×%.1f".format(value)
    }

@Composable
fun CircularKnobSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    label: String? = null,
    knobSize: Dp = FczControls.KnobSize,
    vertical: Boolean = false
) {
    var localValue by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    var lastAngle by remember { mutableFloatStateOf(Float.NaN) }
    LaunchedEffect(value) {
        if (!dragging && kotlin.math.abs(localValue - value) > 0.001f) {
            localValue = value
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    val trackBg = MaterialTheme.colorScheme.surfaceVariant
    val knobSizePx = with(LocalDensity.current) { knobSize.toPx() }
    val stroke = with(LocalDensity.current) { 5.dp.toPx() }
    val thumbRadius = with(LocalDensity.current) { 7.dp.toPx() }
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                return if (dragging) available else Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                return if (dragging) available else Velocity.Zero
            }
        }
    }

    val knob: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .size(knobSize)
                .nestedScroll(nestedScrollConnection)
                .pointerInput(valueRange) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            val center = Offset(knobSizePx / 2f, knobSizePx / 2f)
                            lastAngle = knobTouchAngle(center, offset)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val center = Offset(knobSizePx / 2f, knobSizePx / 2f)
                            val angle = knobTouchAngle(center, change.position)
                            if (!lastAngle.isNaN()) {
                                val delta = shortestAngleDelta(lastAngle, angle)
                                val span = valueRange.endInclusive - valueRange.start
                                val next = (localValue + delta / KNOB_ARC_SWEEP * span)
                                    .coerceIn(valueRange.start, valueRange.endInclusive)
                                localValue = next
                                onValueChange(next)
                            }
                            lastAngle = angle
                        },
                        onDragEnd = {
                            dragging = false
                            lastAngle = Float.NaN
                            onValueChangeFinished(
                                localValue.coerceIn(valueRange.start, valueRange.endInclusive)
                            )
                        },
                        onDragCancel = {
                            dragging = false
                            lastAngle = Float.NaN
                            onValueChangeFinished(
                                localValue.coerceIn(valueRange.start, valueRange.endInclusive)
                            )
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(knobSize)) {
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(stroke / 2f, stroke / 2f)
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f - stroke

                drawArc(
                    color = trackBg,
                    startAngle = KNOB_ARC_START,
                    sweepAngle = KNOB_ARC_SWEEP,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = primary,
                    startAngle = KNOB_ARC_START,
                    sweepAngle = KNOB_ARC_SWEEP * knobFraction(localValue, valueRange),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                val angleRad = Math.toRadians(knobAngleForValue(localValue, valueRange).toDouble())
                val thumbCenter = Offset(
                    center.x + radius * cos(angleRad).toFloat(),
                    center.y + radius * sin(angleRad).toFloat()
                )
                drawCircle(color = primary, radius = thumbRadius, center = thumbCenter)
                drawCircle(
                    color = Color.White,
                    radius = thumbRadius * 0.45f,
                    center = thumbCenter
                )
            }
            Text(
                text = formatKnobValue(localValue, valueRange),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }

    if (vertical) {
        Column(
            modifier = modifier.padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (label != null) {
                Text(label, style = MaterialTheme.typography.labelMedium)
                Text(
                    formatKnobValue(localValue, valueRange),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            knob()
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (label != null) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelMedium)
                    Text(
                        formatKnobValue(localValue, valueRange),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            knob()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmoothSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    label: String? = null
) {
    var localValue by remember { mutableFloatStateOf(value) }
    LaunchedEffect(value) {
        if (kotlin.math.abs(localValue - value) > 0.001f) {
            localValue = value
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    val colors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
    )
    Column(modifier = modifier.padding(vertical = 2.dp)) {
        if (label != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium)
                Text(
                    if (valueRange.endInclusive <= 1f) {
                        "${(localValue * 100).toInt()}%"
                    } else {
                        "×%.1f".format(localValue)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Slider(
            value = localValue,
            onValueChange = {
                localValue = it
                onValueChange(it)
            },
            onValueChangeFinished = { onValueChangeFinished(localValue) },
            valueRange = valueRange,
            modifier = Modifier
                .fillMaxWidth()
                .height(FczControls.SliderHeight),
            interactionSource = interactionSource,
            colors = colors,
            thumb = {
                SliderDefaults.Thumb(
                    interactionSource = interactionSource,
                    modifier = Modifier.size(FczControls.ThumbSize),
                    colors = colors
                )
            },
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    modifier = Modifier.height(FczControls.TrackHeight),
                    colors = colors
                )
            }
        )
    }
}

@Composable
fun CompactSwitchRow(
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(FczControls.ButtonHeight),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            enabled = enabled,
            modifier = Modifier.scale(0.82f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

@Composable
fun VuMeterBar(label: String, rms: Float, peak: Float, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(top = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(
                "${(peak * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .padding(top = 4.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(rms.coerceIn(0f, 1f))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                            )
                        )
                    )
            )
        }
    }
}

@Composable
fun VerticalVuMeter(
    label: String,
    rms: Float,
    peak: Float,
    modifier: Modifier = Modifier,
    meterHeight: Dp = FczControls.VerticalVuHeight,
    meterWidth: Dp = FczControls.VerticalVuWidth
) {
    val level = rms.coerceIn(0f, 1f)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "${(peak * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            modifier = Modifier
                .width(meterWidth)
                .height(meterHeight)
                .clip(RoundedCornerShape(meterWidth / 2))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(level)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    )
            )
        }
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun StatusBadge(status: ConnectionStatus) {
    val (text, color) = when (status) {
        ConnectionStatus.OFFLINE -> "Offline" to Color(0xFF9E9E9E)
        ConnectionStatus.CONNECTING -> "Connecting" to Color(0xFFE6A817)
        ConnectionStatus.LIVE -> "Live" to MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // One small infinite transition, only while genuinely live — same lightweight
        // pattern as RecordingBlinkDot, negligible CPU cost.
        if (status == ConnectionStatus.LIVE) {
            val transition = rememberInfiniteTransition(label = "livePulse")
            val pulse by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(900),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "livePulseAlpha"
            )
            Box(
                Modifier
                    .size(6.dp)
                    .alpha(pulse)
                    .clip(CircleShape)
                    .background(color)
            )
        }
        Text(text = text, color = color, style = MaterialTheme.typography.labelMedium)
    }
}

fun formatUptime(millis: Long): String {
    val seconds = (millis / 1000) % 60
    val minutes = (millis / (1000 * 60)) % 60
    val hours = millis / (1000 * 60 * 60)
    return "%02d:%02d:%02d".format(hours, minutes, seconds)
}

fun formatPlaybackTime(millis: Long): String {
    if (millis <= 0L) return "0:00"
    val totalSec = millis / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%d:%02d".format(min, sec)
}
