package com.example.wallchanger.ui

import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.example.wallchanger.data.WallpaperPosition
import kotlin.math.roundToInt

internal data class WallpaperPositionAlignment(
    val position: WallpaperPosition,
) : Alignment {
    override fun align(size: IntSize, space: IntSize, layoutDirection: LayoutDirection): IntOffset {
        val focal = position.clamped()
        val xOverflow = (size.width - space.width).coerceAtLeast(0)
        val yOverflow = (size.height - space.height).coerceAtLeast(0)
        val x = (space.width / 2f - focal.focalX * size.width)
            .roundToInt()
            .coerceIn(-xOverflow, 0)
        val y = (space.height / 2f - focal.focalY * size.height)
            .roundToInt()
            .coerceIn(-yOverflow, 0)
        return IntOffset(x, y)
    }
}

internal fun WallpaperPosition.draggedBy(
    dragAmount: Offset,
    viewport: IntSize,
): WallpaperPosition = copy(
    focalX = (focalX - dragAmount.x / viewport.width.coerceAtLeast(1)).coerceIn(0f, 1f),
    focalY = (focalY - dragAmount.y / viewport.height.coerceAtLeast(1)).coerceIn(0f, 1f),
)
