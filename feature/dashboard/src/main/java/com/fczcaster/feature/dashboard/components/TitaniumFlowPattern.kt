package com.fczcaster.feature.dashboard.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.sin

private val AccentTeal = Color(0xFF07617E)
private val AccentCyan = Color(0xFF00A8CC)
private val AccentMint = Color(0xFF3ECFB2)
private val AccentPink = Color(0xFFFF69B4)

enum class TitaniumFlowStyle {
    Screen,
    Card,
    Drawer
}

@Composable
fun TitaniumFlowDecoration(
    modifier: Modifier = Modifier,
    style: TitaniumFlowStyle = TitaniumFlowStyle.Screen
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = remember(scheme.background) { scheme.background.luminance() < 0.45f }

    Canvas(modifier = modifier) {
        drawTitaniumFlowPattern(
            style = style,
            isDark = isDark,
            background = scheme.background,
            wash = scheme.primaryContainer,
            surface = scheme.surface,
            width = size.width,
            height = size.height
        )
    }
}

internal fun DrawScope.drawTitaniumFlowPattern(
    style: TitaniumFlowStyle,
    isDark: Boolean,
    background: Color,
    wash: Color,
    surface: Color,
    width: Float,
    height: Float
) {
    if (width <= 0f || height <= 0f) return

    when (style) {
        TitaniumFlowStyle.Drawer -> drawRect(color = surface)
        TitaniumFlowStyle.Card -> drawRect(color = surface)
        TitaniumFlowStyle.Screen -> {
            drawRect(color = background)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        background,
                        wash.copy(alpha = if (isDark) 0.28f else 0.45f)
                    ),
                    startY = 0f,
                    endY = height
                )
            )
        }
    }

    drawColorOrbs(style, isDark, width, height)

    val bandAlpha = when (style) {
        TitaniumFlowStyle.Screen -> if (isDark) 0.22f else 0.24f
        TitaniumFlowStyle.Drawer -> if (isDark) 0.18f else 0.20f
        TitaniumFlowStyle.Card -> if (isDark) 0.16f else 0.18f
    }
    val strokeScale = when (style) {
        TitaniumFlowStyle.Card -> 0.95f
        TitaniumFlowStyle.Drawer -> 1f
        TitaniumFlowStyle.Screen -> 1.05f
    }
    val bandCount = when (style) {
        TitaniumFlowStyle.Card -> 3
        else -> 4
    }

    val bandColors = listOf(AccentTeal, AccentCyan, AccentMint, AccentPink)

    rotate(degrees = -20f, pivot = Offset(width * 0.5f, height * 0.45f)) {
        repeat(bandCount) { index ->
            val fade = bandAlpha - index * 0.035f
            if (fade <= 0.05f) return@repeat
            drawOval(
                color = bandColors[index % bandColors.size].copy(alpha = fade),
                topLeft = Offset(
                    x = -width * 0.38f + index * width * 0.07f,
                    y = height * 0.06f + index * height * 0.13f
                ),
                size = Size(
                    width = width * 1.75f,
                    height = height * 0.19f + index * 6f
                ),
                style = Stroke(
                    width = (1.8f - index * 0.1f) * strokeScale,
                    cap = StrokeCap.Round
                )
            )
        }
    }

    val ribbonColors = listOf(AccentTeal, AccentCyan)
    ribbonColors.forEachIndexed { index, color ->
        drawFlowRibbon(
            width = width,
            height = height,
            color = color,
            alpha = bandAlpha * (1f - index * 0.15f),
            stroke = (1.6f - index * 0.12f) * strokeScale,
            phase = index * 1.8f
        )
    }
}

private fun DrawScope.drawColorOrbs(
    style: TitaniumFlowStyle,
    isDark: Boolean,
    width: Float,
    height: Float
) {
    val orbAlpha = when (style) {
        TitaniumFlowStyle.Card -> if (isDark) 0.12f else 0.14f
        TitaniumFlowStyle.Drawer -> if (isDark) 0.14f else 0.16f
        TitaniumFlowStyle.Screen -> if (isDark) 0.16f else 0.18f
    }
    val radiusScale = if (style == TitaniumFlowStyle.Drawer) 0.7f else 1f

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                AccentCyan.copy(alpha = orbAlpha),
                AccentMint.copy(alpha = orbAlpha * 0.4f),
                Color.Transparent
            ),
            center = Offset(width * 0.88f, height * 0.10f),
            radius = width * 0.40f * radiusScale
        ),
        radius = width * 0.40f * radiusScale,
        center = Offset(width * 0.88f, height * 0.10f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                AccentPink.copy(alpha = orbAlpha * 0.75f),
                Color.Transparent
            ),
            center = Offset(width * 0.10f, height * 0.80f),
            radius = width * 0.36f * radiusScale
        ),
        radius = width * 0.36f * radiusScale,
        center = Offset(width * 0.10f, height * 0.80f)
    )
}

private fun DrawScope.drawFlowRibbon(
    width: Float,
    height: Float,
    color: Color,
    alpha: Float,
    stroke: Float,
    phase: Float
) {
    val path = Path()
    val steps = 16
    var started = false
    for (step in 0..steps) {
        val t = step / steps.toFloat()
        val x = t * width
        val ribbon = sin((t * 2.4f + phase) * PI.toFloat()) * height * 0.045f
        val drift = height * (0.14f + phase * 0.025f) + t * height * 0.50f + ribbon
        if (!started) {
            path.moveTo(x, drift)
            started = true
        } else {
            val prevT = (step - 1) / steps.toFloat()
            val prevX = prevT * width
            val prevRibbon = sin((prevT * 2.4f + phase) * PI.toFloat()) * height * 0.045f
            val prevY = height * (0.14f + phase * 0.025f) + prevT * height * 0.50f + prevRibbon
            val cx = (prevX + x) * 0.5f
            path.quadraticTo(cx, prevY, x, drift)
        }
    }
    drawPath(
        path = path,
        color = color.copy(alpha = alpha.coerceIn(0.06f, 0.32f)),
        style = Stroke(width = stroke, cap = StrokeCap.Round)
    )
}

private fun Color.luminance(): Float =
    0.299f * red + 0.587f * green + 0.114f * blue
