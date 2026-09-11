package com.example.wallchanger.wallpaper

import android.graphics.Rect
import com.example.wallchanger.data.WallpaperPosition
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BitmapCropUtilTest {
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
