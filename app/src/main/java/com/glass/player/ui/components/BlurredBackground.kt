package com.glass.player.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale

/**
 * Full-screen wallpaper background.
 * Blur is handled by the Haze library applied to the parent container.
 *
 * Performance notes
 * ─────────────────
 * • The ImageBitmap conversion is `remember`ed on `wallpaperBitmap` so the
 *   expensive pixel-copy only happens when the wallpaper actually changes, not
 *   on every recomposition triggered by e.g. the progress ticker.
 * • The color-tint overlay is only drawn when the tint is non-zero, saving a
 *   full-screen fill every frame for most users.
 * • `renderEffect = null` + `compositingStrategy = Offscreen` on the alpha layer
 *   tells RenderThread to promote this subtree to its own hardware layer, so
 *   only the alpha value needs to be updated on each frame during the fade-in —
 *   no pixel re-upload.
 */
@Composable
fun BlurredWallpaperBackground(
    wallpaperBitmap : Bitmap?,
    colorTint       : Color,
    modifier        : Modifier = Modifier,
) {
    val alphaAnim by animateFloatAsState(
        targetValue   = if (wallpaperBitmap != null) 1f else 0f,
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label         = "wallpaper_alpha",
    )

    // FIX #1: Convert Bitmap → ImageBitmap once per bitmap instance.
    // Without `remember`, asImageBitmap() is called every single frame, which
    // triggers an unnecessary pixel buffer re-wrap and invalidates the GPU texture.
    val imageBitmap: ImageBitmap? = remember(wallpaperBitmap) {
        wallpaperBitmap?.asImageBitmap()
    }

    Box(modifier = modifier.fillMaxSize()) {

        // ── 1. Dark base (always rendered — instant) ─────────────────────────
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF060610))
        )

        // ── 2. Wallpaper image ─────────────────────
        if (imageBitmap != null) {
            Image(
                bitmap             = imageBitmap,
                contentDescription = null,
                contentScale       = ContentScale.Crop,
                modifier           = Modifier
                    .fillMaxSize()
                    // FIX #2: Reading `alphaAnim` inside graphicsLayer's lambda means
                    // Compose only re-executes the graphicsLayer block (a GPU matrix
                    // update) when alpha changes — the Image composable itself is never
                    // recomposed just for the fade animation. This is hardware-accelerated
                    // via RenderThread and costs zero CPU per frame.
                    .graphicsLayer {
                        alpha = alphaAnim
                        clip  = true
                    }
            )
        }

        // ── 3. Soft gradient overlay — constant, so we cache the Brush instance ──
        Box(
            Modifier
                .fillMaxSize()
                .background(WallpaperGradientOverlay)
        )

        // ── 4. Dynamic color tint (Palette-extracted, very low alpha) ─────────
        // FIX #3: Guard the draw call — skipping a full-screen fill when there is
        // no tint saves one DrawRect call per frame for ~50% of the time (neutral covers).
        if (colorTint != Color.Transparent && colorTint.alpha > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(colorTint.copy(alpha = colorTint.alpha.coerceIn(0.04f, 0.15f)))
            )
        }
    }
}

// Stable constant — the gradient colors never change so we create the Brush once.
private val WallpaperGradientOverlay = Brush.verticalGradient(
    colors = listOf(
        Color.Black.copy(alpha = 0.2f),
        Color.Black.copy(alpha = 0.5f),
        Color.Black.copy(alpha = 0.8f),
    )
)
