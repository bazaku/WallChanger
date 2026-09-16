package com.example.wallchanger.wallpaper

const val LIGHT_WALLPAPER_LUMINANCE_THRESHOLD = 0.45f

fun shouldApplyWallpaperDim(
    dimOnlyOnLightWallpaper: Boolean,
    overallLuminance: Float?,
): Boolean {
    if (!dimOnlyOnLightWallpaper) return true
    return overallLuminance?.let {
        it >= LIGHT_WALLPAPER_LUMINANCE_THRESHOLD
    } == true
}
