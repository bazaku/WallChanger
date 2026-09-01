package com.example.wallchanger.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import java.io.IOException

class SystemWallpaperSetter(private val context: Context) : WallpaperSetter {
    override fun setWallpaper(imageUri: Uri): Boolean {
        return try {
            val displayMetrics = context.resources.displayMetrics
            val bitmap = decodeCroppedBitmap(imageUri, displayMetrics.widthPixels, displayMetrics.heightPixels)
                ?: return false
            WallpaperManager.getInstance(context).setBitmap(
                bitmap,
                null,
                true,
                WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK,
            )
            bitmap.recycle()
            true
        } catch (e: IOException) {
            Log.w(TAG, "Failed to set wallpaper from $imageUri", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Lost permission for $imageUri", e)
            false
        }
    }

    private fun decodeCroppedBitmap(imageUri: Uri, reqWidth: Int, reqHeight: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val opened = context.contentResolver.openInputStream(imageUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
            true
        }
        if (opened != true || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val cropRect = centerFillCropRect(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(cropRect.width(), cropRect.height(), reqWidth, reqHeight)
        }
        val cropped = context.contentResolver.openInputStream(imageUri)?.use { input ->
            val decoder = BitmapRegionDecoder.newInstance(input) ?: return null
            try {
                decoder.decodeRegion(cropRect, options)
            } finally {
                decoder.recycle()
            }
        } ?: return null

        if (cropped.width == reqWidth && cropped.height == reqHeight) return cropped
        val scaled = Bitmap.createScaledBitmap(cropped, reqWidth, reqHeight, true)
        cropped.recycle()
        return scaled
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        while (width / (inSampleSize * 2) >= reqWidth && height / (inSampleSize * 2) >= reqHeight) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun centerFillCropRect(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Rect {
        val targetAspect = reqWidth.toFloat() / reqHeight
        val imageAspect = width.toFloat() / height

        return if (imageAspect > targetAspect) {
            val cropWidth = (height * targetAspect).toInt()
            val left = (width - cropWidth) / 2
            Rect(left, 0, left + cropWidth, height)
        } else {
            val cropHeight = (width / targetAspect).toInt()
            val top = (height - cropHeight) / 2
            Rect(0, top, width, top + cropHeight)
        }
    }

    private companion object {
        const val TAG = "SystemWallpaperSetter"
    }
}

interface WallpaperSetter {
    fun setWallpaper(imageUri: Uri): Boolean
}
