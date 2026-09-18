package com.bazaku.wallchanger.wallpaper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperDimTest {
    @Test
    fun unrestrictedDim_appliesRegardlessOfLuminance() {
        assertTrue(shouldApplyWallpaperDim(false, null))
        assertTrue(shouldApplyWallpaperDim(false, 0f))
    }

    @Test
    fun lightOnlyDim_requiresLuminanceAtLeastThreshold() {
        assertTrue(shouldApplyWallpaperDim(true, LIGHT_WALLPAPER_LUMINANCE_THRESHOLD))
        assertTrue(shouldApplyWallpaperDim(true, 0.9f))
        assertFalse(
            shouldApplyWallpaperDim(true, LIGHT_WALLPAPER_LUMINANCE_THRESHOLD - 0.01f),
        )
        assertFalse(shouldApplyWallpaperDim(true, null))
    }
}
