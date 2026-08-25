package com.glass.player.util

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ColorExtractor {

    data class ExtractedPalette(
        val dominant: Color,
        val vibrant: Color,
        val muted: Color,
        val accent: Color,          // best single accent for tint
        val accentSurface: Color,   // very low-alpha overlay for surfaces
    )

    private val defaultPalette = ExtractedPalette(
        dominant      = Color(0xFF1A1A1A), // Dark Gray
        vibrant       = Color(0xFF444444), // Gray from the note
        muted         = Color(0xFF101010), // Almost black
        accent        = Color(0xFF888888), // Medium Gray for highlight
        accentSurface = Color(0x25888888),
    )

    suspend fun extractFromBitmap(bitmap: Bitmap): ExtractedPalette =
        withContext(Dispatchers.Default) {
            try {
                // FIX #1: Reduce the maximum color count from the Palette default (16) to 8.
                // The Palette algorithm runs in O(n * maxColors) time; halving maxColors
                // cuts CPU time roughly in half with no perceptible quality difference for
                // simple accent-extraction use cases like ours.
                val palette = Palette.from(bitmap)
                    .maximumColorCount(8)
                    .generate()

                val dominantInt = palette.getDominantColor(defaultPalette.dominant.toArgb())
                
                // Try Vibrant, then Muted, then Dominant
                val selectedColorInt = palette.getVibrantColor(
                    palette.getMutedColor(dominantInt)
                )

                var accentC = Color(selectedColorInt)

                // HSV-based vibrancy boost
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(accentC.toArgb(), hsv)

                // NEW: Detection for grayscale/monochrome images (all black, grey, or white)
                // If saturation (hsv[1]) is extremely low, fallback to default theme
                if (hsv[1] < 0.08f) {
                    return@withContext defaultPalette
                }

                // If too desaturated but not grey, boost it
                if (hsv[1] < 0.35f) {
                    hsv[1] = 0.7f
                }
                // If too dark, brighten it
                if (hsv[2] < 0.4f) {
                    hsv[2] = 0.8f
                }
                // If too bright, dim slightly for readability
                if (hsv[2] > 0.95f) {
                    hsv[2] = 0.9f
                }

                accentC = Color(android.graphics.Color.HSVToColor(hsv))

                ExtractedPalette(
                    dominant      = Color(dominantInt),
                    vibrant       = Color(selectedColorInt),
                    muted         = Color(palette.getMutedColor(dominantInt)),
                    accent        = accentC,
                    accentSurface = accentC.copy(alpha = 0.18f),
                )
            } catch (e: Exception) {
                defaultPalette
            }
        }

    suspend fun extractFromBitmapOrDefault(bitmap: Bitmap?): ExtractedPalette =
        if (bitmap != null) extractFromBitmap(bitmap) else defaultPalette
}
