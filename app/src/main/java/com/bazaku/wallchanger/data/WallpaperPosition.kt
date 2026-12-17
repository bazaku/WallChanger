package com.bazaku.wallchanger.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "wallpaper_positions",
    indices = [Index(value = ["folderUri"])],
)
data class WallpaperPosition(
    @PrimaryKey val imageUri: String,
    val folderUri: String,
    val focalX: Float = DEFAULT_FOCAL,
    val focalY: Float = DEFAULT_FOCAL,
    @ColumnInfo(defaultValue = "1") val zoom: Float = 1f,
    @ColumnInfo(defaultValue = "0") val rotationDegrees: Float = 0f,
) {
    val isTransformed: Boolean get() = zoom != 1f || rotationDegrees != 0f

    fun clamped(): WallpaperPosition = copy(
        focalX = focalX.coerceIn(0f, 1f),
        focalY = focalY.coerceIn(0f, 1f),
        zoom = zoom.coerceIn(1f, 8f),
        rotationDegrees = rotationDegrees % 360f,
    )

    companion object {
        const val DEFAULT_FOCAL = 0.5f

        fun centered(imageUri: String = "", folderUri: String = "") = WallpaperPosition(
            imageUri = imageUri,
            folderUri = folderUri,
        )
    }
}
