package com.example.wallchanger.wallpaper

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
    fun lightOnlyDim_requiresLuminanceAtLeastPointSeven() {
        assertTrue(shouldApplyWallpaperDim(true, 0.7f))
        assertTrue(shouldApplyWallpaperDim(true, 0.9f))
        assertFalse(shouldApplyWallpaperDim(true, 0.69f))
        assertFalse(shouldApplyWallpaperDim(true, null))
    }
}
