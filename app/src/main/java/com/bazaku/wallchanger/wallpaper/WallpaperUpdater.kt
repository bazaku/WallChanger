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
            folderReadOrNull { imageSource.hasCachedImages(Uri.parse(folder.uri)) } == true
        }.toMutableList()
        while (foldersWithImages.isNotEmpty()) {
            val folder = pickWeighted(foldersWithImages, random) { it.weight } ?: break
            val imageUri = folderReadOrNull { imageSource.pickRandomImage(Uri.parse(folder.uri)) }
            if (imageUri != null) return@withContext WallpaperPick(imageUri, folder.uri)
            foldersWithImages.remove(folder)
        }
        null
    }
}
