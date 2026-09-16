package com.example.wallchanger.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WallpaperDebugInfoTest {
    @Test
    fun relativeLuminance_blackIsZero() {
        assertEquals(0.0, calculateRelativeLuminance(0xFF000000.toInt()), 0.0001)
    }

    @Test
    fun relativeLuminance_whiteIsOne() {
        assertEquals(1.0, calculateRelativeLuminance(0xFFFFFFFF.toInt()), 0.0001)
    }

    @Test
    fun averageRelativeLuminance_averagesSampledPixels() {
        assertEquals(
            0.5,
            calculateAverageRelativeLuminance(
                intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
            )!!,
            0.0001,
        )
    }

    @Test
    fun averageRelativeLuminance_emptyPixelsIsUnavailable() {
        assertNull(calculateAverageRelativeLuminance(IntArray(0)))
    }
}
