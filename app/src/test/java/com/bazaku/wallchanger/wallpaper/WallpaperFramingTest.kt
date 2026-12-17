package com.bazaku.wallchanger.wallpaper

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.bazaku.wallchanger.data.WallpaperPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperFramingTest {
    @Test
    fun rotatedFrameStaysCoveredAtMinimumZoomAndEdgeFocalPoint() {
        val image = Size(600f, 200f)
        val frame = Size(120f, 240f)
        val position = WallpaperPosition.centered().copy(focalX = 0f, focalY = 1f, rotationDegrees = 37f)
        val framing = WallpaperFraming(image, frame, position)
        for (x in listOf(0f, frame.width)) {
            for (y in listOf(0f, frame.height)) {
                val source = framing.imagePoint(Offset(x, y))
                assertTrue(source.x in -0.001f..(image.width + 0.001f))
                assertTrue(source.y in -0.001f..(image.height + 0.001f))
            }
        }
    }

    @Test
    fun simultaneousPanZoomAndRotationKeepTheImagePointUnderTheFingers() {
        val image = Size(300f, 300f)
        val frame = Size(100f, 100f)
        val start = WallpaperPosition.centered()
        val anchor = WallpaperFraming(image, frame, start).imagePoint(Offset(56f, 40f))
        val end = start.copy(zoom = 2f, rotationDegrees = 30f)
        val fingers = Offset(62f, 44f)
        val focal = WallpaperFraming(image, frame, end).focalFor(anchor, fingers)
        val result = WallpaperFraming(image, frame, end.copy(focalX = focal.x, focalY = focal.y)).imagePoint(fingers)
        assertEquals(anchor.x, result.x, 0.001f)
        assertEquals(anchor.y, result.y, 0.001f)
    }
}
