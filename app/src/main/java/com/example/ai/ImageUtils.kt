package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Memory-safe image loader for receipt bills, UPI screenshots, and reward coupon screenshots.
 * Always downsamples images to at most [MAX_DIMENSION_PX] so payloads stay crisp and well under 20MB.
 */
object ImageUtils {
    const val MAX_DIMENSION_PX = 1280

    fun scaleBitmapIfNeeded(bitmap: Bitmap, maxDim: Int = MAX_DIMENSION_PX): Pair<Bitmap, Boolean> {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDim || maxSide <= 0) return bitmap to false
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val newW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val newH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
        return scaled to (scaled !== bitmap)
    }

    suspend fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / (sampleSize * 2) >= MAX_DIMENSION_PX) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@runCatching null

            val (scaled, createdNew) = scaleBitmapIfNeeded(decoded, MAX_DIMENSION_PX)
            if (createdNew) decoded.recycle()
            scaled
        }.getOrNull()
    }
}
