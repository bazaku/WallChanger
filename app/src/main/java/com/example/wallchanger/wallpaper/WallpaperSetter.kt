package com.example.wallchanger.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import java.io.IOException

class SystemWallpaperSetter(private val context: Context) : WallpaperSetter {
    override fun setWallpaper(imageUri: Uri): Boolean {
        return try {
            val cropHint = context.contentResolver.openInputStream(imageUri)?.use { input ->
                centerFillCropHint(input)
            } ?: return false
            context.contentResolver.openInputStream(imageUri)?.use { input ->
                WallpaperManager.getInstance(context).setStream(
                    input,
                    cropHint,
                    true,
                    WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK,
                )
                true
            } ?: false
        } catch (e: IOException) {
            Log.w(TAG, "Failed to set wallpaper from $imageUri", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Lost permission for $imageUri", e)
            false
        }
    }

    private fun centerFillCropHint(input: java.io.InputStream): Rect? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(input, null, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null

        val displayMetrics = context.resources.displayMetrics
        val targetAspect = displayMetrics.widthPixels.toFloat() / displayMetrics.heightPixels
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
