package com.bazaku.wallchanger.wallpaper

import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.sqrt

enum class WallpaperLightDetectionArea(val label: String) {
    ENTIRE_IMAGE("Entire image"),
    TOP_QUARTER("Quarter top"),
}

data class WallpaperLuminanceInfo(
    val average: Double,
    val sampledPixelCount: Int,
    val sampledWidth: Int,
    val sampledHeight: Int,
    val area: WallpaperLightDetectionArea = WallpaperLightDetectionArea.ENTIRE_IMAGE,
)

internal fun calculateRelativeLuminance(argb: Int): Double {
    fun linearize(component: Int): Double {
        val srgb = component / 255.0
        return if (srgb <= 0.04045) {
            srgb / 12.92
        } else {
            ((srgb + 0.055) / 1.055).pow(2.4)
        }
    }

    return 0.2126 * linearize((argb shr 16) and 0xFF) +
        0.7152 * linearize((argb shr 8) and 0xFF) +
        0.0722 * linearize(argb and 0xFF)
}

internal fun calculateAverageRelativeLuminance(pixels: IntArray): Double? {
    if (pixels.isEmpty()) return null
    return pixels.sumOf(::calculateRelativeLuminance) / pixels.size
}

internal fun calculateSampledBitmapLuminance(
    bitmap: Bitmap,
    maxSampledPixelCount: Int = 4096,
    area: WallpaperLightDetectionArea = WallpaperLightDetectionArea.ENTIRE_IMAGE,
): WallpaperLuminanceInfo? {
    if (bitmap.width <= 0 || bitmap.height <= 0) return null

    val sampleHeight = when (area) {
        WallpaperLightDetectionArea.ENTIRE_IMAGE -> bitmap.height
        WallpaperLightDetectionArea.TOP_QUARTER -> (bitmap.height / 4).coerceAtLeast(1)
    }
    val stride = ceil(
        sqrt(bitmap.width.toDouble() * sampleHeight / maxSampledPixelCount),
    ).toInt().coerceAtLeast(1)
    val row = IntArray(bitmap.width)
    var luminanceSum = 0.0
    var sampledPixelCount = 0

    var y = 0
    while (y < sampleHeight) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        var x = 0
        while (x < bitmap.width) {
            luminanceSum += calculateRelativeLuminance(row[x])
            sampledPixelCount++
            x += stride
        }
        y += stride
    }

    return WallpaperLuminanceInfo(
        average = luminanceSum / sampledPixelCount,
        sampledPixelCount = sampledPixelCount,
        sampledWidth = (bitmap.width + stride - 1) / stride,
        sampledHeight = (sampleHeight + stride - 1) / stride,
        area = area,
    )
}
