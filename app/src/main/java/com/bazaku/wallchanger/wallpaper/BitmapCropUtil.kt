package com.bazaku.wallchanger.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Size
import com.bazaku.wallchanger.data.WallpaperPosition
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

            val orientation = context.contentResolver.openInputStream(imageUri)?.use { input ->
                try {
                    ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                } catch (_: IOException) {
                    ExifInterface.ORIENTATION_NORMAL
                }
            } ?: ExifInterface.ORIENTATION_NORMAL
            val transform = orientationTransform(orientation)
            if (position != null && position.isTransformed) {
                return decodeTransformed(
                    context, imageUri, bounds.outWidth, bounds.outHeight,
                    reqWidth, reqHeight, position.clamped(), transform,
                )
            }
            val cropRect = rawCropRect(
                bounds.outWidth, bounds.outHeight, reqWidth, reqHeight,
                position ?: WallpaperPosition.centered(), transform,
            )
            val swapsAxes = orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270
            val cropWidth = if (swapsAxes) cropRect.height() else cropRect.width()
            val cropHeight = if (swapsAxes) cropRect.width() else cropRect.height()
            val options = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(cropWidth, cropHeight, reqWidth, reqHeight)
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

            val oriented = Bitmap.createBitmap(cropped, 0, 0, cropped.width, cropped.height, transform, true)
            if (oriented !== cropped) cropped.recycle()
            if (oriented.width == reqWidth && oriented.height == reqHeight) return oriented
            val scaled = Bitmap.createScaledBitmap(oriented, reqWidth, reqHeight, true)
            oriented.recycle()
            scaled
        } catch (e: IOException) {
            Log.w(TAG, "Failed to decode $imageUri", e)
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid image or document URI $imageUri", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "Lost permission for $imageUri", e)
            null
        }
    }

    private fun decodeTransformed(
        context: Context,
        imageUri: Uri,
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int,
        position: WallpaperPosition,
        orientation: Matrix,
    ): Bitmap? {
        val oriented = RectF(0f, 0f, width.toFloat(), height.toFloat())
        orientation.mapRect(oriented)
        val framing = WallpaperFraming(
            Size(oriented.width(), oriented.height()),
            Size(reqWidth.toFloat(), reqHeight.toFloat()),
            position,
        )
        val toFrame = Matrix(orientation).apply {
            postTranslate(-oriented.left, -oriented.top)
            postScale(framing.scale, framing.scale)
            postRotate(position.rotationDegrees)
            postTranslate(framing.origin.x, framing.origin.y)
        }

        // Decode only the source region that can contribute to the visible frame.
        val inverse = Matrix()
        if (!toFrame.invert(inverse)) return null
        val visible = RectF(0f, 0f, reqWidth.toFloat(), reqHeight.toFloat())
        inverse.mapRect(visible)
        val region = Rect()
        visible.roundOut(region)
        if (!region.intersect(0, 0, width, height)) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (inSampleSize * 2f * framing.scale <= 1f) inSampleSize *= 2
        }
        val decoded = context.contentResolver.openFileDescriptor(imageUri, "r")?.use { pfd ->
            val decoder = BitmapRegionDecoder.newInstance(pfd.fileDescriptor, false) ?: return null
            try {
                decoder.decodeRegion(region, options)
            } finally {
                decoder.recycle()
            }
        } ?: return null
        try {
            val matrix = Matrix(toFrame).apply {
                preTranslate(region.left.toFloat(), region.top.toFloat())
                preScale(region.width().toFloat() / decoded.width, region.height().toFloat() / decoded.height)
            }
            return Bitmap.createBitmap(reqWidth, reqHeight, Bitmap.Config.ARGB_8888).also { bitmap ->
                Canvas(bitmap).drawBitmap(decoded, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
            }
        } finally {
            decoded.recycle()
        }
    }

    internal fun rawCropRect(
        rawWidth: Int,
        rawHeight: Int,
        reqWidth: Int,
        reqHeight: Int,
        position: WallpaperPosition,
        transform: Matrix,
    ): Rect {
        val orientedBounds = RectF(0f, 0f, rawWidth.toFloat(), rawHeight.toFloat())
        transform.mapRect(orientedBounds)
        val orientedCrop = cropRectForPosition(
            orientedBounds.width().roundToInt(), orientedBounds.height().roundToInt(),
            reqWidth, reqHeight, position,
        )
        val inverse = Matrix()
        transform.invert(inverse)
        val rawCrop = RectF(orientedCrop).apply {
            offset(orientedBounds.left, orientedBounds.top)
        }
        inverse.mapRect(rawCrop)
        return Rect().also(rawCrop::round)
    }

    internal fun orientationTransform(orientation: Int): Matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                setScale(1f, -1f)
                postRotate(90f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                setScale(-1f, 1f)
                postRotate(90f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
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
