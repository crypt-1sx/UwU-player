package com.glass.player.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.glass.player.ui.theme.GlassColors

@Composable
fun GlassProgressSlider(
    progress: Float,           // 0f..1f
    accentColor: Color,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    var isDragging   by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(progress) }

    // Keep dragProgress in sync with external progress when not dragging
    LaunchedEffect(progress) {
        if (!isDragging) {
            dragProgress = progress
        }
    }

    val displayProgress = if (isDragging) dragProgress else progress

    // Thumb scale spring animation on drag
    val thumbScale by animateFloatAsState(
        targetValue   = if (isDragging) 1.5f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness    = Spring.StiffnessMedium,
        ),
        label = "thumb_scale",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onGloballyPositioned { coords ->
                trackWidthPx = coords.size.width.toFloat()
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (trackWidthPx > 0f) {
                        val fraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                        onSeek(fraction)
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart  = { 
                        isDragging = true
                    },
                    onDragEnd    = {
                        isDragging = false
                        onSeek(dragProgress)
                    },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, _ ->
                        if (trackWidthPx > 0f) {
                            dragProgress = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                        }
                    }
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Track background
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .align(Alignment.Center)
                .clip(RoundedCornerShape(2.dp))
                .background(GlassColors.trackBackground)
        )

        // Filled portion with gradient
        val filledFraction = displayProgress.coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxWidth(filledFraction)
                .height(4.dp)
                .align(Alignment.CenterStart)
                .clip(RoundedCornerShape(2.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.6f),
                            accentColor,
                        )
                    )
                )
        )

        // Thumb dot - optimized with graphicsLayer for zero-lag movement
        Box(
            modifier = Modifier
                .size(14.dp)
                .graphicsLayer {
                    translationX = (trackWidthPx * filledFraction) - (size.width / 2)
                    scaleX = thumbScale
                    scaleY = thumbScale
                }
                .shadow(4.dp, CircleShape)
                .background(accentColor, CircleShape)
        )
    }
}
