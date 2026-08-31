package com.example.wallchanger.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import java.io.IOException

class SystemWallpaperSetter(private val context: Context) : WallpaperSetter {
    override fun setWallpaper(imageUri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(imageUri)?.use { input ->
                val bytes = input.readBytes()
                val sampled = decodeSampled(bytes) ?: return@use false
                WallpaperManager.getInstance(context).setStream(
                    sampled,
                    null,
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

    private fun decodeSampled(bytes: ByteArray): java.io.InputStream? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)

        val displayMetrics = context.resources.displayMetrics
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > displayMetrics.widthPixels * 2 ||
            bounds.outHeight / sampleSize > displayMetrics.heightPixels * 2
        ) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val output = java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, output)
        return java.io.ByteArrayInputStream(output.toByteArray())
    }

    private companion object {
        const val TAG = "SystemWallpaperSetter"
    }
}

interface WallpaperSetter {
    fun setWallpaper(imageUri: Uri): Boolean
}
