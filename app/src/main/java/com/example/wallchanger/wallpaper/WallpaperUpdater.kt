package com.example.wallchanger.wallpaper

import com.example.wallchanger.data.FolderProvider

class WallpaperUpdater(
    private val folderProvider: FolderProvider,
    private val imageSource: ImageSource,
    private val wallpaperSetter: WallpaperSetter,
) {
    suspend fun updateWallpaper(): Boolean {
        val folder = pickRandom(folderProvider.getEnabledFolders()) ?: return false
        val image = pickRandom(imageSource.listImages(android.net.Uri.parse(folder.uri))) ?: return false
        return wallpaperSetter.setWallpaper(image)
    }
}
