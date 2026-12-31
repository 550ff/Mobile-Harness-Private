package com.jarves.mh.ui

import android.os.Build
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
import androidx.compose.ui.draw.blur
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
 * Classic obsidian-and-frosted-glass design tokens.
 * Optimized for 120Hz Android GPUs: real hardware blur runs ONLY on static ambient orbs
 * behind the content; scrolling cards use lightweight translucent layers + hairline specular rims.
 */
internal object ForgeGlass {
    val Bg = Color(0xFF07080B)
    val DrawerBg = Color(0xEB0F1117)
    val SheetBg = Color(0xF0111319)
    val GlassLow = Color(0x6B151821)
    val GlassMid = Color(0x8C191D28)
    val GlassHigh = Color(0xA8202533)
    val RimTop = Color(0x3DFFFFFF)
    val RimBottom = Color(0x0AFFFFFF)
    val Hairline = Color(0x1FFFFFFF)
    val Ink = Color(0xFFF4F5F8)
    val Muted = Color(0xFF989EAE)
    val Subtle = Color(0xFF676D7C)
    val Pearl = Color(0xFFF4F5F8)
    val PearlBottom = Color(0xFFDDE0E8)
    val PearlInk = Color(0xFF090A0D)
    val Green = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Red = Color(0xFFF87171)
}

internal val IdeBg = ForgeGlass.Bg
internal val IdeSurface = ForgeGlass.SheetBg
internal val IdeSurfaceElevated = ForgeGlass.GlassMid
internal val IdeBorder = ForgeGlass.Hairline
internal val IdeText = ForgeGlass.Ink
internal val IdeMuted = ForgeGlass.Muted
internal val IdeGreen = ForgeGlass.Green
internal val IdeRed = ForgeGlass.Red

/** Cached static glass backdrop with soft ambient moonlight orbs (zero per-frame gradient churn). */
@Composable
internal fun ForgeGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val orbMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(72.dp)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ForgeGlass.Bg),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(orbMod)
                .drawWithCache {
                    val topOrb = Brush.radialGradient(
                        colors = listOf(Color(0x28A7C0E8), Color(0x0A5E7196), Color.Transparent),
                        center = Offset(size.width * 0.22f, size.height * 0.08f),
                        radius = size.maxDimension * 0.46f,
                    )
                    val bottomOrb = Brush.radialGradient(
                        colors = listOf(Color(0x1FE0E4F0), Color(0x06646C80), Color.Transparent),
                        center = Offset(size.width * 0.86f, size.height * 0.86f),
                        radius = size.maxDimension * 0.42f,
                    )
                    onDrawBehind {
                        drawRect(brush = topOrb)
                        drawRect(brush = bottomOrb)
                    }
                },
        )
        content()
    }
}

/** Tactile spring press scale using graphicsLayer (zero relayout jitter). */
internal fun Modifier.glassPress(
    enabled: Boolean = true,
    pressedScale: Float = 0.972f,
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
        label = "glass-scale",
    )
    val alpha by animateFloatAsState(
        targetValue = when {
            !enabled -> 0.45f
            pressed -> 0.88f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "glass-alpha",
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

/** Translucent frosted panel with top-lit specular glass rim — fast even inside LazyColumn. */
@Composable
internal fun GlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    elevated: Boolean = false,
    accentRim: Color? = null,
    contentPadding: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val fillBrush = remember(elevated) {
        if (elevated) {
            Brush.verticalGradient(listOf(Color(0xAD222736), Color(0x8A151923)))
        } else {
            Brush.verticalGradient(listOf(Color(0x8A1B1F2B), Color(0x6612151D)))
        }
    }
    val borderBrush = remember(accentRim) {
        if (accentRim != null) {
            Brush.verticalGradient(listOf(accentRim.copy(alpha = 0.58f), accentRim.copy(alpha = 0.16f)))
        } else {
            Brush.verticalGradient(listOf(ForgeGlass.RimTop, ForgeGlass.RimBottom))
        }
    }
    val tapMod = if (onClick != null) Modifier.glassPress(onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .then(tapMod)
            .clip(shape)
            .background(fillBrush)
            .border(width = 0.8.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content,
    )
}

/** Crisp classic alabaster or frosted secondary action button. */
@Composable
internal fun GlassActionPill(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 42.dp,
    cornerRadius: Dp = 13.dp,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val fill = remember(primary) {
        if (primary) {
            Brush.verticalGradient(listOf(ForgeGlass.Pearl, ForgeGlass.PearlBottom))
        } else {
            Brush.verticalGradient(listOf(Color(0x961F2432), Color(0x73141720)))
        }
    }
    val borderBrush = remember(primary) {
        if (primary) {
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.25f)))
        } else {
            Brush.verticalGradient(listOf(ForgeGlass.RimTop, ForgeGlass.RimBottom))
        }
    }
    Box(
        modifier = modifier
            .glassPress(enabled = enabled, onClick = onClick)
            .clip(shape)
            .background(fill)
            .border(width = 0.8.dp, brush = borderBrush, shape = shape)
            .padding(horizontal = 14.dp)
            .let { if (height > 0.dp) it else it },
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
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.1).sp,
                color = if (primary) ForgeGlass.PearlInk else ForgeGlass.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun GlassChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .glassPress(pressedScale = 0.96f, onClick = onClick)
            .clip(shape)
            .background(if (selected) ForgeGlass.Pearl else Color(0x73181C26))
            .border(
                width = 0.8.dp,
                color = if (selected) Color.White else ForgeGlass.Hairline,
                shape = shape,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            dotColor?.let { color ->
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
            }
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) ForgeGlass.PearlInk else ForgeGlass.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
