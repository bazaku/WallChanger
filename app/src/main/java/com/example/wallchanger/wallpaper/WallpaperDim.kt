package com.example.wallchanger.wallpaper

const val LIGHT_WALLPAPER_LUMINANCE_THRESHOLD = 0.5f

fun shouldApplyWallpaperDim(
    dimOnlyOnLightWallpaper: Boolean,
    primaryColorLuminance: Float?,
): Boolean {
    if (!dimOnlyOnLightWallpaper) return true
    return primaryColorLuminance?.let {
        it >= LIGHT_WALLPAPER_LUMINANCE_THRESHOLD
    } == true
}
