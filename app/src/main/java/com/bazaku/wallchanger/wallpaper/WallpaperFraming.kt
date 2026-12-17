package com.bazaku.wallchanger.wallpaper

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.bazaku.wallchanger.data.WallpaperPosition
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal class WallpaperFraming(
    private val image: Size,
    private val frame: Size,
    position: WallpaperPosition,
) {
    private val radians = Math.toRadians(position.rotationDegrees.toDouble())
    private val cosine = cos(radians).toFloat()
    private val sine = sin(radians).toFloat()
    private val spanX = abs(cosine) * frame.width + abs(sine) * frame.height
    private val spanY = abs(sine) * frame.width + abs(cosine) * frame.height
    val scale = maxOf(spanX / image.width, spanY / image.height) * position.zoom
    private val marginX = (spanX / (2f * scale)).coerceAtMost(image.width / 2f)
    private val marginY = (spanY / (2f * scale)).coerceAtMost(image.height / 2f)
    val focal = clampFocal(Offset(position.focalX * image.width, position.focalY * image.height))
    private val center = Offset(frame.width / 2f, frame.height / 2f)

    val origin = center - rotate(focal) * scale

    fun imagePoint(point: Offset): Offset = focal + imageDelta(point - center)

    fun focalFor(anchor: Offset, point: Offset): Offset {
        val focal = clampFocal(anchor - imageDelta(point - center))
        return Offset(focal.x / image.width, focal.y / image.height)
    }

    private fun clampFocal(point: Offset) = Offset(
        point.x.coerceIn(marginX, image.width - marginX),
        point.y.coerceIn(marginY, image.height - marginY),
    )

    private fun imageDelta(delta: Offset) = Offset(
        delta.x * cosine + delta.y * sine,
        -delta.x * sine + delta.y * cosine,
    ) / scale

    private fun rotate(point: Offset) = Offset(
        point.x * cosine - point.y * sine,
        point.x * sine + point.y * cosine,
    )
}
