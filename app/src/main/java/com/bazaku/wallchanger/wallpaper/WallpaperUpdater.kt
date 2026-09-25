package com.bazaku.wallchanger.wallpaper

import android.net.Uri
import com.bazaku.wallchanger.data.FolderProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

data class WallpaperPick(
    val imageUri: Uri,
    val folderUri: String,
)

class WallpaperUpdater(
    private val folderProvider: FolderProvider,
    private val imageSource: ImageSource,
    private val random: Random = Random.Default,
) {
    suspend fun pickNext(): WallpaperPick? = withContext(Dispatchers.IO) {
        val foldersWithImages = folderProvider.getEligibleFolders().filter { folder ->
            imageSource.hasCachedImages(Uri.parse(folder.uri))
        }
        val folder = pickWeighted(foldersWithImages, random) { it.weight }
            ?: return@withContext null
        val imageUri = imageSource.pickRandomImage(Uri.parse(folder.uri))
            ?: return@withContext null
        WallpaperPick(imageUri = imageUri, folderUri = folder.uri)
    }
}
