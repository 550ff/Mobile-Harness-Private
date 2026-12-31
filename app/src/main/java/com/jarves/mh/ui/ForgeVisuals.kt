package com.jarves.mh.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * iOS-style tactile spring press feedback — scales down gently on touch and springs back.
 */
internal fun Modifier.iosSpringClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "ios-scale",
    )
    val alpha by animateFloatAsState(
        targetValue = when {
            !enabled -> 0.45f
            pressed -> 0.86f
            else -> 1f
        },
        animationSpec = tween(durationMillis = 120),
        label = "ios-alpha",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/**
 * Pure OLED black canvas with soft overhead ambient spotlight for iOS-style depth.
 */
@Composable
internal fun AmbientDepthBackground(
    modifier: Modifier = Modifier,
    lightCenterFractionY: Float = 0.06f,
    intensity: Float = 0.10f,
    showDots: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize().background(Color(0xFF000000))) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * lightCenterFractionY)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = intensity),
                        Color.White.copy(alpha = intensity * 0.30f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = size.maxDimension * 0.65f,
                ),
            )
            if (showDots) {
                val step = 36.dp.toPx()
                val dotRadius = 0.85.dp.toPx()
                var y = step / 2f
                while (y < size.height) {
                    var x = step / 2f
                    while (x < size.width) {
                        val fade = (1f - (y / size.height) * 0.85f).coerceIn(0.06f, 1f)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.035f * fade),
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

/**
 * iOS 18-inspired grouped obsidian surface with top-lit specular hairline rim and optional spring press.
 */
@Composable
internal fun DepthCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    elevated: Boolean = false,
    highlighted: Boolean = false,
    contentPadding: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val bgTop = when {
        highlighted -> Color(0xFF1F1F22)
        elevated -> Color(0xFF161618)
        else -> Color(0xFF111113)
    }
    val bgBottom = when {
        highlighted -> Color(0xFF121214)
        elevated -> Color(0xFF0C0C0E)
        else -> Color(0xFF09090B)
    }
    val borderTop = when {
        highlighted -> 0.42f
        elevated -> 0.18f
        else -> 0.12f
    }
    val borderBottom = if (highlighted) 0.12f else 0.03f

    val interactiveMod = if (onClick != null) {
        Modifier.iosSpringClick(onClick = onClick)
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .then(interactiveMod)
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
            .padding(contentPadding),
        content = content,
    )
}

/** Full-pill high-contrast white iOS primary button with spring bounce. */
@Composable
internal fun IosPrimaryPill(
    label: String,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(height)
            .iosSpringClick(enabled = enabled, onClick = onClick)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFFFFFFF), Color(0xFFEAEAEF)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 20.dp),
        ) {
            leading?.invoke()
            Text(
                text = label,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                color = Color(0xFF000000),
                maxLines = 1,
            )
        }
    }
}

/** Full-pill obsidian secondary iOS button with hairline rim and spring bounce. */
@Composable
internal fun IosSecondaryPill(
    label: String,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(height)
            .iosSpringClick(enabled = enabled, onClick = onClick)
            .clip(CircleShape)
            .background(Color(0xFF1C1C1E))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.05f)),
                ),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 18.dp),
        ) {
            leading?.invoke()
            Text(
                text = label,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = Color(0xFFFFFFFF),
                maxLines = 1,
            )
        }
    }
}

/** Crisp monochrome emblem with soft breathing ambient rings. */
@Composable
internal fun ForgeOrbEmblem(
    size: Dp = 118.dp,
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
                color = Color.White.copy(alpha = 0.10f),
                radius = r * 0.88f,
                center = c,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.24f),
                radius = r * 0.66f,
                center = c,
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        Box(
            modifier = Modifier
                .size(size * 0.46f)
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFDCDCE2)))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "F",
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.26f).sp,
                color = Color(0xFF000000),
            )
        }
    }
}

/** Giant iOS-smooth radial progress ring with 46sp percentage readout. */
@Composable
internal fun RadialProgressOrb(
    progress: Float,
    stageLabel: String,
    indeterminate: Boolean = false,
    size: Dp = 216.dp,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "radial-progress",
    )
    val infinite = rememberInfiniteTransition(label = "radial-spin")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spin",
    )

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 7.dp.toPx()
            val inset = strokeWidth * 2.2f
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = arcSize.minDimension / 2f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                    center = center,
                    radius = this.size.minDimension / 2f,
                ),
            )
            drawArc(
                color = Color.White.copy(alpha = 0.10f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            val startAngle = if (indeterminate) spin else -90f
            val sweep = if (indeterminate) 96f else (animatedProgress * 360f).coerceAtLeast(5f)
            drawArc(
                color = Color.White,
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            val tipRad = ((startAngle + sweep) * PI / 180.0)
            val tipOffset = Offset(
                x = center.x + (radius * cos(tipRad)).toFloat(),
                y = center.y + (radius * sin(tipRad)).toFloat(),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.30f),
                radius = strokeWidth * 1.85f,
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
                fontSize = 46.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = (-1.5).sp,
            )
            Text(
                text = stageLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.6.sp,
                color = Color(0xFF8E8E93),
            )
        }
    }
}

@Composable
internal fun MonoStatusDot(
    active: Boolean,
    pulse: Boolean = false,
    size: Dp = 8.dp,
) {
    val infinite = rememberInfiniteTransition(label = "dot")
    val alpha by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dot-alpha",
    )
    val baseColor by animateColorAsState(
        targetValue = if (active) Color.White else Color(0xFF48484A),
        animationSpec = tween(220),
        label = "dot-color",
    )
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(baseColor.copy(alpha = if (active && pulse) alpha else 1f)),
    )
}
