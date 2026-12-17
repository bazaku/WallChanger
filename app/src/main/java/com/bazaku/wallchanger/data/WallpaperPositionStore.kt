package com.bazaku.wallchanger.data

import android.net.Uri
import kotlinx.coroutines.flow.Flow

class WallpaperPositionStore(
    private val dao: WallpaperPositionDao,
) {
    suspend fun get(imageUri: Uri): WallpaperPosition? = dao.get(imageUri.toString())?.clamped()

    fun observe(imageUri: Uri): Flow<WallpaperPosition?> = dao.observe(imageUri.toString())

    fun observeForFolder(folderUri: Uri): Flow<List<WallpaperPosition>> =
        dao.observeForFolder(folderUri.toString())

    suspend fun save(imageUri: Uri, folderUri: Uri, focalX: Float, focalY: Float, zoom: Float = 1f, rotationDegrees: Float = 0f) {
        dao.upsert(
            WallpaperPosition(
                imageUri = imageUri.toString(),
                folderUri = folderUri.toString(),
                focalX = focalX,
                focalY = focalY,
                zoom = zoom,
                rotationDegrees = rotationDegrees,
            ).clamped(),
        )
    }

    suspend fun migrate(sourceUri: Uri, destinationUri: Uri, destinationFolder: Uri) {
        val position = dao.get(sourceUri.toString()) ?: return
        dao.delete(sourceUri.toString())
        dao.upsert(
            position.copy(
                imageUri = destinationUri.toString(),
                folderUri = destinationFolder.toString(),
            ),
        )
    }

    suspend fun moveFolder(sourceFolder: Uri, destinationFolder: Uri) {
        dao.moveFolder(sourceFolder.toString(), destinationFolder.toString())
    }

    suspend fun deleteFolder(folderUri: Uri) {
        dao.deleteForFolder(folderUri.toString())
    }

    suspend fun prune(folderUri: Uri) = dao.deleteMissingFromImageCache(folderUri.toString())
}
