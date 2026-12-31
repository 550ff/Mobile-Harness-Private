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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Pure OLED black & white iOS-inspired design tokens.
 * Zero blue tint, zero heavy per-frame blur — crisp grouped cards, hairline rims,
 * high-contrast alabaster pills, and 120Hz spring press physics.
 */
internal object ForgeGlass {
    val Bg = Color(0xFF000000)
    val DrawerBg = Color(0xFF0B0B0D)
    val SheetBg = Color(0xFF141416)
    val GlassLow = Color(0xFF0E0E10)
    val GlassMid = Color(0xFF141416)
    val GlassHigh = Color(0xFF1C1C1E)
    val RimTop = Color(0x28FFFFFF)
    val RimBottom = Color(0x0CFFFFFF)
    val Hairline = Color(0xFF242426)
    val Ink = Color(0xFFFFFFFF)
    val Muted = Color(0xFF8E8E93)
    val Subtle = Color(0xFF636366)
    val Pearl = Color(0xFFFFFFFF)
    val PearlBottom = Color(0xFFEBEBF0)
    val PearlInk = Color(0xFF000000)
    val Green = Color(0xFFFFFFFF)
    val Amber = Color(0xFFA1A1A6)
    val Red = Color(0xFFD1D1D6)
}

internal val IdeBg = ForgeGlass.Bg
internal val IdeSurface = ForgeGlass.SheetBg
internal val IdeSurfaceElevated = ForgeGlass.GlassHigh
internal val IdeBorder = ForgeGlass.Hairline
internal val IdeText = ForgeGlass.Ink
internal val IdeMuted = ForgeGlass.Muted
internal val IdeGreen = ForgeGlass.Green
internal val IdeRed = ForgeGlass.Red

/** Pure OLED black backdrop with a whisper-subtle neutral white overhead light. */
@Composable
internal fun ForgeGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ForgeGlass.Bg)
            .drawWithCache {
                val glow = Brush.radialGradient(
                    colors = listOf(Color(0x12FFFFFF), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.04f),
                    radius = size.maxDimension * 0.52f,
                )
                onDrawBehind { drawRect(brush = glow) }
            },
    ) {
        content()
    }
}

/** 120Hz spring press feedback using graphicsLayer only (zero relayout). */
internal fun Modifier.glassPress(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "bw-scale",
    )
    val alpha by animateFloatAsState(
        targetValue = when {
            !enabled -> 0.4f
            pressed -> 0.84f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "bw-alpha",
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

/** Crisp iOS grouped obsidian surface with subtle hairline rim. */
@Composable
internal fun GlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    elevated: Boolean = false,
    accentRim: Color? = null,
    contentPadding: Dp = 15.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val fill = if (elevated) ForgeGlass.GlassHigh else ForgeGlass.GlassMid
    val borderColor = accentRim?.copy(alpha = 0.45f) ?: ForgeGlass.Hairline
    val tapMod = if (onClick != null) Modifier.glassPress(onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .then(tapMod)
            .clip(shape)
            .background(fill)
            .border(width = 0.8.dp, color = borderColor, shape = shape)
            .padding(contentPadding),
        content = content,
    )
}

/** Pure white primary or charcoal secondary iOS capsule pill button. */
@Composable
internal fun GlassActionPill(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 44.dp,
    cornerRadius: Dp = 22.dp,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val fill = if (primary) ForgeGlass.Pearl else ForgeGlass.GlassHigh
    val borderColor = if (primary) Color.White else ForgeGlass.Hairline
    Box(
        modifier = modifier
            .glassPress(enabled = enabled, onClick = onClick)
            .clip(shape)
            .background(fill)
            .border(width = 0.8.dp, color = borderColor, shape = shape)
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
                letterSpacing = (-0.15).sp,
                color = if (primary) ForgeGlass.PearlInk else ForgeGlass.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Crisp monochrome pill chip / segment tab. */
@Composable
internal fun GlassChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    Box(
        modifier = modifier
            .glassPress(pressedScale = 0.96f, onClick = onClick)
            .clip(shape)
            .background(if (selected) ForgeGlass.Pearl else Color(0xFF1C1C1E))
            .border(
                width = 0.7.dp,
                color = if (selected) Color.White else ForgeGlass.Hairline,
                shape = shape,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            dotColor?.let { color ->
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(if (selected) ForgeGlass.PearlInk else color))
            }
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) ForgeGlass.PearlInk else ForgeGlass.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
