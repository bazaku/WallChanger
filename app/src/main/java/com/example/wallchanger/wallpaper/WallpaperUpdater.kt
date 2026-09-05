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
        val folder = pickWeighted(folderProvider.getEligibleFolders()) { it.weight }
            ?: return@withContext null
        imageSource.pickRandomImage(Uri.parse(folder.uri))
    }
}
