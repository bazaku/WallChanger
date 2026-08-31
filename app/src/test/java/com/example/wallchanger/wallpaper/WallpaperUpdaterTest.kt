package com.example.wallchanger.wallpaper

import android.net.Uri
import com.example.wallchanger.data.FolderProvider
import com.example.wallchanger.data.WatchedFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner

private class FakeFolderProvider(private val enabled: List<WatchedFolder>) : FolderProvider {
    override fun observeFolders(): Flow<List<WatchedFolder>> = flowOf(enabled)
    override suspend fun getEnabledFolders(): List<WatchedFolder> = enabled
}

private class FakeImageSource(private val imagesByFolder: Map<String, List<Uri>>) : ImageSource {
    override fun listImages(folderUri: Uri): List<Uri> =
        imagesByFolder[folderUri.toString()].orEmpty()
}

private class FakeWallpaperSetter(private val succeeds: Boolean = true) : WallpaperSetter {
    var lastImageUri: Uri? = null

    override fun setWallpaper(imageUri: Uri): Boolean {
        lastImageUri = imageUri
        return succeeds
    }
}

@RunWith(RobolectricTestRunner::class)
class WallpaperUpdaterTest {
    private fun mockUri(value: String): Uri {
        val uri = mock(Uri::class.java)
        `when`(uri.toString()).thenReturn(value)
        return uri
    }

    @Test
    fun updateWallpaper_noEnabledFolders_returnsFalse() = runBlocking {
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(emptyList()),
            imageSource = FakeImageSource(emptyMap()),
            wallpaperSetter = FakeWallpaperSetter(),
        )

        val result = updater.updateWallpaper()

        assertFalse(result)
    }

    @Test
    fun updateWallpaper_enabledFolderHasNoImages_returnsFalse() = runBlocking {
        val folderUri = "content://folder-a"
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(
                listOf(WatchedFolder(uri = folderUri, displayName = "A", enabled = true)),
            ),
            imageSource = FakeImageSource(mapOf(folderUri to emptyList())),
            wallpaperSetter = FakeWallpaperSetter(),
        )

        val result = updater.updateWallpaper()

        assertFalse(result)
    }

    @Test
    fun updateWallpaper_enabledFolderWithImages_setsWallpaperFromThatFolder() = runBlocking {
        val folderUri = "content://folder-a"
        val imageUri = mockUri("content://folder-a/img1.jpg")
        val setter = FakeWallpaperSetter()
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(
                listOf(WatchedFolder(uri = folderUri, displayName = "A", enabled = true)),
            ),
            imageSource = FakeImageSource(mapOf(folderUri to listOf(imageUri))),
            wallpaperSetter = setter,
        )

        val result = updater.updateWallpaper()

        assertTrue(result)
        assertTrue(setter.lastImageUri === imageUri)
    }
}
