package com.bazaku.wallchanger.wallpaper

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.bazaku.wallchanger.data.WallpaperPosition
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class BitmapCropRenderingTest {
    @Test
    fun transformedCropRotatesTheSourceAndFillsTheFrame() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("framing", ".png", context.cacheDir)
        val source = Bitmap.createBitmap(160, 80, Bitmap.Config.ARGB_8888)
        try {
            for (y in 0 until source.height) {
                for (x in 0 until source.width) {
                    source.setPixel(x, y, if (x < 80) Color.RED else Color.BLUE)
                }
            }
            file.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val position = WallpaperPosition.centered().copy(zoom = 1.5f, rotationDegrees = 90f)
            val result = requireNotNull(BitmapCropUtil.decodeCroppedBitmap(
                context, Uri.fromFile(file), 80, 80, position,
            ))
            try {
                assertEquals(Color.RED, result.getPixel(0, 0))
                assertEquals(Color.RED, result.getPixel(79, 0))
                assertEquals(Color.BLUE, result.getPixel(0, 79))
                assertEquals(Color.BLUE, result.getPixel(79, 79))
            } finally {
                result.recycle()
            }
        } finally {
            source.recycle()
            file.delete()
        }
    }
}
