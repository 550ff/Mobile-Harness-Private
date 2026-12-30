package com.jarves.mh.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure OLED black & white architectural depth primitives:
 * ambient radial light, subtle dot field, hairline specular borders,
 * and smooth animated progress rings.
 */
@Composable
internal fun AmbientDepthBackground(
    modifier: Modifier = Modifier,
    lightCenterFractionY: Float = 0.08f,
    intensity: Float = 0.11f,
    showDots: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize().background(Color(0xFF000000))) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * lightCenterFractionY)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = intensity),
                        Color.White.copy(alpha = intensity * 0.35f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = size.maxDimension * 0.62f,
                ),
            )
            // Secondary subtle bottom rim light for vertical depth.
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = intensity * 0.28f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 1.05f),
                    radius = size.maxDimension * 0.45f,
                ),
            )
            if (showDots) {
                val step = 32.dp.toPx()
                val dotRadius = 0.9.dp.toPx()
                var y = step / 2f
                while (y < size.height) {
                    var x = step / 2f
                    while (x < size.width) {
                        val fade = (1f - (y / size.height) * 0.85f).coerceIn(0.08f, 1f)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.045f * fade),
                            radius = dotRadius,
                            center = Offset(x, y),
                        )
                        x += step
                    }
                    y += step
                }
            }
        }
        content()
    }
}

/** Layered obsidian surface with top-lit specular gradient border for crisp visual depth. */
@Composable
internal fun DepthCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    elevated: Boolean = false,
    highlighted: Boolean = false,
    contentPadding: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val bgTop = when {
        highlighted -> Color(0xFF1A1A1A)
        elevated -> Color(0xFF131313)
        else -> Color(0xFF0E0E0E)
    }
    val bgBottom = when {
        highlighted -> Color(0xFF0D0D0D)
        elevated -> Color(0xFF0A0A0A)
        else -> Color(0xFF070707)
    }
    val borderTop = if (highlighted) 0.52f else if (elevated) 0.24f else 0.16f
    val borderBottom = if (highlighted) 0.14f else 0.04f

    Column(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = borderTop),
                        Color.White.copy(alpha = borderBottom),
                    ),
                ),
                shape = shape,
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/** Crisp monochrome emblem with soft breathing ambient rings. */
@Composable
internal fun ForgeOrbEmblem(
    size: Dp = 112.dp,
    pulse: Boolean = true,
) {
    val infinite = rememberInfiniteTransition(label = "forge-orb")
    val breath by infinite.animateFloat(
        initialValue = 0.06f,
        targetValue = 0.20f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breath",
    )
    val ringAlpha = if (pulse) breath else 0.12f

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val r = this.size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = ringAlpha), Color.Transparent),
                    center = c,
                    radius = r,
                ),
                radius = r,
                center = c,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = r * 0.86f,
                center = c,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.28f),
                radius = r * 0.64f,
                center = c,
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        Box(
            modifier = Modifier
                .size(size * 0.44f)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFD8D8D8)))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "F",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.23f).sp,
                color = Color(0xFF000000),
            )
        }
    }
}

/** High-depth radial progress ring with glowing sweep head for downloads and setup. */
@Composable
internal fun RadialProgressOrb(
    progress: Float,
    stageLabel: String,
    indeterminate: Boolean = false,
    size: Dp = 176.dp,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "radial-progress",
    )
    val infinite = rememberInfiniteTransition(label = "radial-spin")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spin",
    )

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 5.dp.toPx()
            val inset = strokeWidth * 2.2f
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = arcSize.minDimension / 2f

            // Ambient core glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.09f), Color.Transparent),
                    center = center,
                    radius = this.size.minDimension / 2f,
                ),
            )
            // Outer hairline track
            drawArc(
                color = Color.White.copy(alpha = 0.09f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            // Active sweep arc
            val startAngle = if (indeterminate) spin else -90f
            val sweep = if (indeterminate) 92f else (animatedProgress * 360f).coerceAtLeast(4f)
            drawArc(
                color = Color.White,
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            // Glowing tip bead
            val tipRad = ((startAngle + sweep) * PI / 180.0)
            val tipOffset = Offset(
                x = center.x + (radius * cos(tipRad)).toFloat(),
                y = center.y + (radius * sin(tipRad)).toFloat(),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.32f),
                radius = strokeWidth * 1.9f,
                center = tipOffset,
            )
            drawCircle(
                color = Color.White,
                radius = strokeWidth * 0.72f,
                center = tipOffset,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (indeterminate) "···" else "${(animatedProgress * 100f).toInt()}%",
                fontFamily = FontFamily.Monospace,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = (-1).sp,
            )
            Text(
                text = stageLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.6.sp,
                color = Color(0xFF8C8C8C),
            )
        }
    }
}

@Composable
internal fun MonoStatusDot(
    active: Boolean,
    pulse: Boolean = false,
    size: Dp = 6.dp,
) {
    val infinite = rememberInfiniteTransition(label = "dot")
    val alpha by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dot-alpha",
    )
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                if (active) Color.White.copy(alpha = if (pulse) alpha else 1f)
                else Color(0xFF4A4A4A),
            ),
    )
}
