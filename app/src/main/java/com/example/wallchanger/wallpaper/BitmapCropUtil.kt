package com.example.wallchanger.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import com.example.wallchanger.data.WallpaperPosition
import java.io.IOException
import kotlin.math.roundToInt

object BitmapCropUtil {
    private const val TAG = "BitmapCropUtil"

    fun decodeCroppedBitmap(
        context: Context,
        imageUri: Uri,
        reqWidth: Int,
        reqHeight: Int,
        position: WallpaperPosition? = null,
    ): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val opened = context.contentResolver.openInputStream(imageUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
                true
            }
            if (opened != true || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val cropRect = cropRectForPosition(
                bounds.outWidth,
                bounds.outHeight,
                reqWidth,
                reqHeight,
                position ?: WallpaperPosition.centered(),
            )
            val options = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(cropRect.width(), cropRect.height(), reqWidth, reqHeight)
            }
            val cropped = context.contentResolver.openFileDescriptor(imageUri, "r")?.use { pfd ->
                // FileDescriptor overload works since API 1 (minSdk 26); InputStream needs API 31
                val decoder = BitmapRegionDecoder.newInstance(pfd.fileDescriptor, false) ?: return null
                try {
                    decoder.decodeRegion(cropRect, options)
                } finally {
                    decoder.recycle()
                }
            } ?: return null

            if (cropped.width == reqWidth && cropped.height == reqHeight) return cropped
            val scaled = Bitmap.createScaledBitmap(cropped, reqWidth, reqHeight, true)
            cropped.recycle()
            scaled
        } catch (e: IOException) {
            Log.w(TAG, "Failed to decode $imageUri", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "Lost permission for $imageUri", e)
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        while (width / (inSampleSize * 2) >= reqWidth && height / (inSampleSize * 2) >= reqHeight) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    internal fun cropRectForPosition(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int,
        position: WallpaperPosition,
    ): Rect {
        val targetAspect = reqWidth.toFloat() / reqHeight
        val imageAspect = width.toFloat() / height
        val focalX = position.focalX.coerceIn(0f, 1f)
        val focalY = position.focalY.coerceIn(0f, 1f)

        return if (imageAspect > targetAspect) {
            val cropWidth = (height * targetAspect).toInt()
            val left = (focalX * width - cropWidth / 2f)
                .roundToInt()
                .coerceIn(0, width - cropWidth)
            Rect(left, 0, left + cropWidth, height)
        } else {
            val cropHeight = (width / targetAspect).toInt()
            val top = (focalY * height - cropHeight / 2f)
                .roundToInt()
                .coerceIn(0, height - cropHeight)
            Rect(0, top, width, top + cropHeight)
        }
    }
}
