package com.bazaku.wallchanger.wallpaper

import android.net.Uri
import com.bazaku.wallchanger.data.FolderProvider
import com.bazaku.wallchanger.data.WatchedFolder
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner

private class FakeFolderProvider(private val enabled: List<WatchedFolder>) : FolderProvider {
    override fun observeFolders(): Flow<List<WatchedFolder>> = flowOf(enabled)
    override suspend fun getEnabledFolders(): List<WatchedFolder> = enabled
    override suspend fun getEligibleFolders(): List<WatchedFolder> = enabled
}

private class FakeImageSource(private val imagesByFolder: Map<String, List<Uri>>) : ImageSource {
    override fun listImages(folderUri: Uri): List<Uri> =
        imagesByFolder[folderUri.toString()].orEmpty()

    override suspend fun getCachedImages(folderUri: Uri): List<Uri> = listImages(folderUri)

    override suspend fun hasCachedImages(folderUri: Uri): Boolean =
        imagesByFolder[folderUri.toString()].orEmpty().isNotEmpty()

    override suspend fun pickRandomImage(folderUri: Uri): Uri? =
        listImages(folderUri).let { if (it.isEmpty()) null else it.random() }

    override suspend fun rebuildCache(folderUri: Uri): List<Uri> = listImages(folderUri)

    override suspend fun applyMovedUris(
        sourceFolder: Uri,
        destFolder: Uri,
        removedFromSource: List<Uri>,
        addedToSource: List<ImageEntry>,
        addedToDest: List<ImageEntry>,
    ) = Unit
}

private class FirstItemRandom : Random() {
    override fun nextBits(bitCount: Int): Int = 0
}

@RunWith(RobolectricTestRunner::class)
class WallpaperUpdaterTest {
    private fun mockUri(value: String): Uri {
        val uri = mock(Uri::class.java)
        `when`(uri.toString()).thenReturn(value)
        return uri
    }

    @Test
    fun pickNext_continuesAfterAnUnreadableCachedImage() = runBlocking {
        val broken = "content://broken"
        val healthy = "content://healthy"
        val badImage = Uri.parse("content://broken/bad")
        val goodImage = Uri.parse("content://healthy/good")
        val updater = WallpaperUpdater(
            FakeFolderProvider(listOf(WatchedFolder(broken, "Broken"), WatchedFolder(healthy, "Healthy"))),
            FakeImageSource(mapOf(broken to listOf(badImage), healthy to listOf(goodImage))),
            FirstItemRandom(),
        )

        assertEquals(goodImage, updater.pickNext { it.imageUri.takeUnless { uri -> uri == badImage } })
    }

    @Test
    fun pickNext_skipsFolderWhenItsProviderFails() = runBlocking {
        val broken = "content://unavailable"
        val healthy = "content://healthy"
        val image = Uri.parse("content://healthy/photo")
        val imageSource = object : ImageSource by FakeImageSource(mapOf(healthy to listOf(image))) {
            override suspend fun hasCachedImages(folderUri: Uri): Boolean {
                if (folderUri.toString() == broken) throw SecurityException("Grant revoked")
                return true
            }
        }
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(listOf(
                WatchedFolder(uri = broken, displayName = "Unavailable", enabled = true),
                WatchedFolder(uri = healthy, displayName = "Healthy", enabled = true),
            )),
            imageSource = imageSource,
        )

        assertEquals(WallpaperPick(image, healthy), updater.pickNext())
    }

    @Test
    fun pickNext_noEnabledFolders_returnsNull() = runBlocking {
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(emptyList()),
            imageSource = FakeImageSource(emptyMap()),
        )

        assertNull(updater.pickNext())
    }

    @Test
    fun pickNext_enabledFolderHasNoImages_returnsNull() = runBlocking {
        val folderUri = "content://folder-a"
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(
                listOf(WatchedFolder(uri = folderUri, displayName = "A", enabled = true)),
            ),
            imageSource = FakeImageSource(mapOf(folderUri to emptyList())),
        )

        assertNull(updater.pickNext())
    }

    @Test
    fun pickNext_folderWithNoImagesIsExcludedFromRandomPool() = runBlocking {
        val emptyFolderUri = "content://folder-empty"
        val populatedFolderUri = "content://folder-populated"
        val imageUri = mockUri("content://folder-populated/img1.jpg")
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(
                listOf(
                    WatchedFolder(uri = emptyFolderUri, displayName = "Empty", enabled = true),
                    WatchedFolder(uri = populatedFolderUri, displayName = "Populated", enabled = true),
                ),
            ),
            imageSource = FakeImageSource(
                mapOf(
                    emptyFolderUri to emptyList(),
                    populatedFolderUri to listOf(imageUri),
                ),
            ),
            random = FirstItemRandom(),
        )

        val result = updater.pickNext()

        assertEquals(populatedFolderUri, result?.folderUri)
        assertTrue(result?.imageUri === imageUri)
    }

    @Test
    fun pickNext_enabledFolderWithImages_returnsAnImageFromThatFolder() = runBlocking {
        val folderUri = "content://folder-a"
        val imageUri = mockUri("content://folder-a/img1.jpg")
        val updater = WallpaperUpdater(
            folderProvider = FakeFolderProvider(
                listOf(WatchedFolder(uri = folderUri, displayName = "A", enabled = true)),
            ),
            imageSource = FakeImageSource(mapOf(folderUri to listOf(imageUri))),
        )

        val result = updater.pickNext()

        assertTrue(result!!.imageUri === imageUri)
        assertEquals(folderUri, result.folderUri)
    }
}
