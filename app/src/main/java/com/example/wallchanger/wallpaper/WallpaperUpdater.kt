package com.example.wallchanger.wallpaper

import com.example.wallchanger.data.FolderProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class WallpaperUpdater(
    private val folderProvider: FolderProvider,
    private val imageSource: ImageSource,
    private val wallpaperSetter: WallpaperSetter,
    private val lastWallpaperStore: LastWallpaperStore,
) {
    suspend fun updateWallpaper(): Boolean = withContext(Dispatchers.IO) {
        val folder = pickRandom(folderProvider.getEnabledFolders()) ?: return@withContext false
        val image = pickRandom(imageSource.listImages(android.net.Uri.parse(folder.uri))) ?: return@withContext false
        val success = wallpaperSetter.setWallpaper(image)
        if (success) lastWallpaperStore.set(image)
        success
    }
}
