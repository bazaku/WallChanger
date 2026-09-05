package com.example.wallchanger.wallpaper

import android.net.Uri
import com.example.wallchanger.data.FolderProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class WallpaperPick(
    val imageUri: Uri,
    val folderUri: String,
)

class WallpaperUpdater(
    private val folderProvider: FolderProvider,
    private val imageSource: ImageSource,
) {
    suspend fun pickNext(): WallpaperPick? = withContext(Dispatchers.IO) {
        val folder = pickWeighted(folderProvider.getEligibleFolders()) { it.weight }
            ?: return@withContext null
        val imageUri = imageSource.pickRandomImage(Uri.parse(folder.uri))
            ?: return@withContext null
        WallpaperPick(imageUri = imageUri, folderUri = folder.uri)
    }
}
