package com.bazaku.wallchanger.wallpaper

import android.graphics.Rect
import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import com.bazaku.wallchanger.data.WallpaperPosition
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class BitmapCropUtilTest {
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun rotatedJpeg_usesFocalPointInDisplayCoordinates() {
        val jpeg = requireNotNull(javaClass.getResourceAsStream("/rotate-90.jpg")).use { it.readBytes() }
        val orientation = ExifInterface(jpeg.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)
        assertEquals(ExifInterface.ORIENTATION_ROTATE_90, orientation)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        val transform = BitmapCropUtil.orientationTransform(orientation)
        val position = WallpaperPosition.centered()
        assertEquals(Rect(0, 0, 32, 32), BitmapCropUtil.rawCropRect(
            bounds.outWidth, bounds.outHeight, 32, 32, position.copy(focalY = 0f), transform,
        ))
        assertEquals(Rect(32, 0, 64, 32), BitmapCropUtil.rawCropRect(
            bounds.outWidth, bounds.outHeight, 32, 32, position.copy(focalY = 1f), transform,
        ))
    }

    @Test
    fun cropRectForPosition_clampsWideImageToEdges() {
        assertEquals(
            Rect(0, 0, 1000, 1000),
            BitmapCropUtil.cropRectForPosition(
                width = 2000,
                height = 1000,
                reqWidth = 1000,
                reqHeight = 1000,
                position = WallpaperPosition.centered().copy(focalX = 0f),
            ),
        )
        assertEquals(
            Rect(1000, 0, 2000, 1000),
            BitmapCropUtil.cropRectForPosition(
                width = 2000,
                height = 1000,
                reqWidth = 1000,
                reqHeight = 1000,
                position = WallpaperPosition.centered().copy(focalX = 1f),
            ),
        )
    }

    @Test
    fun cropRectForPosition_clampsTallImageToEdges() {
        assertEquals(
            Rect(0, 0, 1000, 1000),
            BitmapCropUtil.cropRectForPosition(
                width = 1000,
                height = 2000,
                reqWidth = 1000,
                reqHeight = 1000,
                position = WallpaperPosition.centered().copy(focalY = 0f),
            ),
        )
        assertEquals(
            Rect(0, 1000, 1000, 2000),
            BitmapCropUtil.cropRectForPosition(
                width = 1000,
                height = 2000,
                reqWidth = 1000,
                reqHeight = 1000,
                position = WallpaperPosition.centered().copy(focalY = 1f),
            ),
        )
    }
}
