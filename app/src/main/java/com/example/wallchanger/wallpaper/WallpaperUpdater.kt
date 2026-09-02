package com.example.wallchanger.wallpaper

import android.net.Uri
import com.example.wallchanger.data.FolderProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class WallpaperUpdater(
    private val folderProvider: FolderProvider,
    private val imageSource: ImageSource,
) {
    suspend fun pickNext(): Uri? = withContext(Dispatchers.IO) {
        val folder = pickRandom(folderProvider.getEligibleFolders()) ?: return@withContext null
        pickRandom(imageSource.listImages(Uri.parse(folder.uri)))
    }
}
