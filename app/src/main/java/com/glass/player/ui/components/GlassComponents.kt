package com.glass.player.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glass.player.ui.theme.GlassColors
import com.glass.player.ui.theme.GlassElevation
import com.glass.player.ui.theme.GlassShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.HazeMaterials
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquid

// ─────────────────────────────────────────────
//  GlassCard — Frosted card surface
// ─────────────────────────────────────────────
@OptIn(dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi::class)
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = GlassShapes.cardRadius,
    accentTint: Color = Color.Transparent,
    elevation: Dp = GlassElevation.card,
    isOpaque: Boolean = false,
    containerColor: Color = Color.White,
    hazeState: HazeState? = null,
    liquidState: LiquidState? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    // Combined modifier approach to allow mixing effects (Liquid + Haze)
    val cardModifier = modifier
        .clip(shape)
        .then(
            if (liquidState != null && !isOpaque) {
                Modifier.liquid(liquidState) {
                    this.shape = shape
                    this.tint = accentTint.copy(alpha = 0.07f)
                    this.refraction = 0f
                    this.curve = 0f
                    this.dispersion = 0f
                    this.edge = 0f
                    this.frost = 25.dp
                }
            } else Modifier
        )
        .then(
            if (hazeState != null && !isOpaque) {
                Modifier.hazeEffect(state = hazeState, style = HazeMaterials.ultraThin())
                    .background(accentTint.copy(alpha = 0.15f), shape)
            } else Modifier
        )
        .then(
            if (isOpaque || (liquidState == null && hazeState == null)) {
                Modifier
                    .shadow(
                        elevation = elevation,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = 0.5f),
                        spotColor = Color.Black.copy(alpha = 0.4f),
                    )
                    .background(
                        if (isOpaque) containerColor else Color(0x22FFFFFF),
                        shape = shape
                    )
            } else Modifier
        )
        .border(
            width = 1.dp,
            brush = GlassCardBorderBrush,
            shape = shape,
        )
        .background(accentTint.copy(alpha = if (isOpaque) 0.1f else 0.05f), shape)

    Box(modifier = cardModifier, content = content)
}

// Stable constants — allocated once, never re-created during composition.
private val GlassCardGradientEnd   = Offset(x = 400f, y = 250f)
private val GlassCardBorderBrush   = Brush.verticalGradient(
    colors = listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.1f))
)

// ─────────────────────────────────────────────
//  GlassIconButton — Unified Glass Design
// ─────────────────────────────────────────────
@OptIn(dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi::class)
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    prominent: Boolean = false,
    accentColor: Color = GlassColors.accentDefault,
    containerTint: Color = Color.White,
    glowColor: Color = Color.Transparent,
    shape: Shape = RoundedCornerShape(GlassShapes.cardRadius),
    hazeState: HazeState? = null,
    liquidState: LiquidState? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness    = Spring.StiffnessMedium,
        ),
        label = "button_scale"
    )

    // FIX #3: graphicsLayer is read inside a lambda — Compose skips re-drawing the
    // subtree when only `scale` changes (only graphicsLayer re-runs). This is the
    // correct pattern for hardware-accelerated transforms.
    val containerModifier = if (liquidState != null) {
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .liquid(liquidState) {
                this.shape = shape
                this.tint = if (prominent) accentColor.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.005f)
                this.refraction = 0f
                this.curve = 0f
                this.dispersion = 0f
                this.edge = 0f
                this.frost = 25.dp
            }
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
    } else if (hazeState != null) {
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .hazeEffect(state = hazeState, style = HazeMaterials.ultraThin())
            .background(if (prominent) accentColor.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.05f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
    } else {
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (prominent) accentColor.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.08f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
    }

    // FIX #4: The glow drawBehind is only attached when glowColor is non-transparent,
    // avoiding an extra Canvas draw call on every non-glowing button.
    val finalModifier = if (glowColor != Color.Transparent) {
        val glowAlpha = glowColor.copy(alpha = 0.25f)
        val glowRadiusExtra = 12f
        containerModifier.drawBehind {
            drawCircle(
                color  = glowAlpha,
                radius = (size.toPx() / 2) + glowRadiusExtra,
            )
        }
    } else containerModifier

    Box(modifier = finalModifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true, color = Color.White),
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

// ─────────────────────────────────────────────
//  GlassDivider — Thin luminous separator
// ─────────────────────────────────────────────
@Composable
fun GlassDivider(
    modifier: Modifier = Modifier,
    accentColor: Color = Color.White,
) {
    // FIX #6: Compute the brush as a derived value so it only rebuilds when accentColor
    // actually changes — not on every parent recomposition.
    val brush = remember(accentColor) {
        Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                accentColor.copy(alpha = 0.3f),
                accentColor.copy(alpha = 0.3f),
                Color.Transparent,
            )
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(brush)
    )
}

// ─────────────────────────────────────────────
//  GlassEqualizer — Animated feedback
// ─────────────────────────────────────────────
@Composable
fun GlassEqualizer(
    isPlaying: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    // FIX #7: The InfiniteTransition and all child animations are created once with
    // `remember`. When `isPlaying` flips to false we simply stop reading the animated
    // values (using the static 4f fallback), but the transition itself keeps running
    // off-screen — this avoids the jank of stopping/restarting InfiniteRepeatables,
    // which causes a visible hitch on some devices.
    val infiniteTransition = rememberInfiniteTransition(label = "eq")

    val heights = (0..3).map { i ->
        val phase = i * 0.2f
        infiniteTransition.animateFloat(
            initialValue = 4f,
            targetValue  = 14f,
            animationSpec = infiniteRepeatable(
                animation   = tween(400 + (i * 80), easing = FastOutSlowInEasing),
                repeatMode  = RepeatMode.Reverse,
                initialStartOffset = StartOffset((phase * 400).toInt()),
            ),
            label = "bar_$i"
        )
    }

    Row(
        modifier             = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment    = Alignment.Bottom,
    ) {
        heights.forEach { barH ->
            val height = if (isPlaying) barH.value else 4f
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(height.dp)
                    .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                    .background(accentColor.copy(alpha = 0.8f))
            )
        }
    }
}
