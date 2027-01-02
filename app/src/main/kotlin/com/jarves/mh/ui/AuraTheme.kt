package com.jarves.mh.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Pure OLED black & white iOS design system (120Hz zero-jank).
 */
internal object AuraPalette {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF101012)
    val SurfaceElevated = Color(0xFF18181B)
    val SurfacePill = Color(0xFF242428)
    val Hairline = Color(0x26FFFFFF)
    val Ink = Color(0xFFFFFFFF)
    val Muted = Color(0xFF98989F)
    val Subtle = Color(0xFF636366)
    val Accent = Color(0xFFFFFFFF)
    val AccentInk = Color(0xFF000000)
}

private val AuraDarkScheme = darkColorScheme(
    primary = AuraPalette.Accent,
    onPrimary = AuraPalette.AccentInk,
    background = AuraPalette.Bg,
    onBackground = AuraPalette.Ink,
    surface = AuraPalette.Surface,
    onSurface = AuraPalette.Ink,
    surfaceVariant = AuraPalette.SurfaceElevated,
    onSurfaceVariant = AuraPalette.Muted,
    outline = AuraPalette.Hairline,
    outlineVariant = AuraPalette.Hairline,
)

@Composable
internal fun AuraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AuraDarkScheme, content = content)
}

internal fun Modifier.auraPress(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "aura-scale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (!enabled) 0.42f else if (pressed) 0.86f else 1f
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

@Composable
internal fun AuraCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = true,
    cornerRadius: Dp = 20.dp,
    padding: Dp = 16.dp,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val tapMod = if (onClick != null) Modifier.auraPress(onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .then(tapMod)
            .clip(shape)
            .background(if (elevated) AuraPalette.SurfaceElevated else AuraPalette.Surface)
            .border(
                width = if (highlighted) 1.dp else 0.7.dp,
                color = if (highlighted) Color.White.copy(alpha = 0.55f) else AuraPalette.Hairline,
                shape = shape,
            )
            .padding(padding),
        content = content,
    )
}

@Composable
internal fun AuraPillButton(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 44.dp,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .auraPress(enabled = enabled, onClick = onClick)
            .clip(CircleShape)
            .background(if (primary) AuraPalette.Accent else AuraPalette.SurfacePill)
            .border(
                width = 0.7.dp,
                color = if (primary) Color.White else AuraPalette.Hairline,
                shape = CircleShape,
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(vertical = ((height.value - 18f) / 2f).coerceAtLeast(8f).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            leading?.invoke()
            Text(
                text = label,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (primary) AuraPalette.AccentInk else AuraPalette.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun AuraChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .auraPress(enabled = enabled, pressedScale = 0.95f, onClick = onClick)
            .clip(CircleShape)
            .background(if (selected) Color.White else AuraPalette.SurfacePill)
            .border(0.7.dp, if (selected) Color.White else AuraPalette.Hairline, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.Black else AuraPalette.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
