package com.bazaku.wallchanger.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bazaku.wallchanger.data.WallpaperPosition
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WallpaperGestureTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun twoFingersZoomAndRotateTogether() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("gesture", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(android.graphics.Color.RED)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            var position by mutableStateOf(WallpaperPosition.centered())
            compose.setContent {
                FramedWallpaperImage(
                    imageUri = Uri.fromFile(file),
                    position = position,
                    modifier = Modifier.size(200.dp).testTag("wallpaper"),
                    onPositionChange = { update -> position = update(position) },
                )
            }
            val image = compose.onNodeWithTag("wallpaper")
            compose.waitUntil(5_000) { image.captureToImage().toPixelMap()[5, 5] == Color.Red }

            image.performTouchInput {
                val radius = width / 5f
                down(0, center - Offset(radius, 0f))
                down(1, center + Offset(radius, 0f))
                updatePointerTo(0, center - Offset(radius * 1.3f, radius * 0.8f))
                updatePointerTo(1, center + Offset(radius * 1.3f, radius * 0.8f))
                move()
                up(0)
                up(1)
            }

            compose.runOnIdle {
                assertTrue(position.zoom > 1.4f)
                assertTrue(position.rotationDegrees > 20f)
            }
            assertTrue(image.captureToImage().toPixelMap()[5, 5] == Color.Red)
        } finally {
            bitmap.recycle()
            file.delete()
        }
    }
}
