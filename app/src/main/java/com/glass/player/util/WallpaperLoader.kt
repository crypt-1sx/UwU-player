package com.glass.player.util

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object WallpaperLoader {

    /**
     * Fetches the current system wallpaper as a [Bitmap].
     * Returns null if permission is denied or the wallpaper cannot be retrieved.
     *
     * Always called from a coroutine; runs on IO internally.
     */
    suspend fun getWallpaperBitmap(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        return@withContext try {
            val wm = WallpaperManager.getInstance(context)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val drawable = wm.getDrawable(WallpaperManager.FLAG_SYSTEM)
                (drawable as? BitmapDrawable)?.bitmap ?: drawableToBitmap(drawable)
            } else {
                val drawable = wm.drawable
                (drawable as? BitmapDrawable)?.bitmap ?: drawableToBitmap(drawable)
            }
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Fallback: rasterise an arbitrary Drawable into a Bitmap.
     *
     * FIX #1: Cap the canvas size at 1080×1920 so we never allocate a multi-MB
     * bitmap for wallpapers that report absurdly large intrinsic dimensions.
     * The Haze blur and the palette extractor both work on downsampled copies,
     * so full resolution here is wasted RAM.
     */
    private fun drawableToBitmap(drawable: android.graphics.drawable.Drawable?): Bitmap? {
        drawable ?: return null
        val w = drawable.intrinsicWidth.coerceIn(1, 1080)
        val h = drawable.intrinsicHeight.coerceIn(1, 1920)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(canvas)
        return bmp
    }

    /**
     * Down-samples a bitmap for performance when used as a blur source or
     * as a background image in Compose.
     *
     * FIX #2: Use Bitmap.Config.RGB_565 for the background bitmap when the source
     * has no meaningful alpha channel (wallpapers never do). RGB_565 uses exactly
     * half the RAM of ARGB_8888 with no visible quality difference at blur levels.
     *
     * Default scale of 0.2 → a 1080×1920 original becomes 216×384 ≈ 166 KB (RGB_565)
     * instead of 8.3 MB (ARGB_8888 at full res).
     */
    fun downsample(bitmap: Bitmap, scaleFactor: Float = 0.2f): Bitmap {
        val w = (bitmap.width  * scaleFactor).toInt().coerceAtLeast(1)
        val h = (bitmap.height * scaleFactor).toInt().coerceAtLeast(1)

        // createScaledBitmap returns a new ARGB_8888 bitmap by default. We then
        // convert it to RGB_565 to halve the footprint.
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true /* filter */)

        return try {
            val rgb565 = scaled.copy(Bitmap.Config.RGB_565, false)
            if (rgb565 != null && rgb565 !== scaled) scaled.recycle()
            rgb565 ?: scaled
        } catch (_: Exception) {
            scaled  // fall back to ARGB_8888 if copy fails
        }
    }
}
