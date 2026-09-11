package com.example.wallchanger.wallpaper

import android.net.Uri
import com.example.wallchanger.data.FolderImageCache
import com.example.wallchanger.data.FolderImageCacheDao
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class FakeFolderImageCacheDao : FolderImageCacheDao {
    private val store = mutableMapOf<String, FolderImageCache>()

    override suspend fun get(folderUri: String): FolderImageCache? = store[folderUri]

    override suspend fun put(cache: FolderImageCache) {
        store[cache.folderUri] = cache
    }

    override suspend fun delete(folderUri: String) {
        store.remove(folderUri)
    }
}

@RunWith(RobolectricTestRunner::class)
class DocumentFileImageSourceTest {
    @Test
    fun rebuildCache_overwritesFreshCachedUris() = runBlocking {
        val folderUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        val dao = FakeFolderImageCacheDao()
        dao.put(
            FolderImageCache(
                folderUri = folderUri.toString(),
                imageUris = "content://old-image",
                cachedAtMs = System.currentTimeMillis(),
            ),
        )
        val source = DocumentFileImageSource(RuntimeEnvironment.getApplication(), dao)

        val rebuilt = source.rebuildCache(folderUri)

        assertEquals(emptyList<Uri>(), rebuilt)
        assertEquals("", dao.get(folderUri.toString())!!.imageUris)
        assertNotEquals("content://old-image", source.getCachedImages(folderUri).joinToString("\n") { it.toString() })
    }

    @Test
    fun applyMovedUris_patchesExistingRowsWithoutClearingDest() = runBlocking {
        val sourceFolder = Uri.parse("content://tree/src")
        val destFolder = Uri.parse("content://tree/dest")
        val keep = Uri.parse("content://tree/src/keep")
        val gone = Uri.parse("content://tree/src/gone")
        val destKeep = Uri.parse("content://tree/dest/keep")
        val destNew = Uri.parse("content://tree/dest/new")
        val dao = FakeFolderImageCacheDao()
        dao.put(
            FolderImageCache(
                sourceFolder.toString(),
                listOf(keep, gone).joinToString("\n") { it.toString() },
                cachedAtMs = 1L,
            ),
        )
        dao.put(
            FolderImageCache(
                destFolder.toString(),
                destKeep.toString(),
                cachedAtMs = 1L,
            ),
        )
        val source = DocumentFileImageSource(RuntimeEnvironment.getApplication(), dao)

        source.applyMovedUris(
            sourceFolder = sourceFolder,
            destFolder = destFolder,
            removedFromSource = listOf(gone),
            addedToDest = listOf(destNew),
        )

        assertEquals(
            listOf(keep),
            source.getCachedImages(sourceFolder),
        )
        assertEquals(
            listOf(destKeep, destNew),
            source.getCachedImages(destFolder),
        )
        assertTrue(dao.get(sourceFolder.toString())!!.cachedAtMs > 1L)
        assertTrue(dao.get(destFolder.toString())!!.cachedAtMs > 1L)
    }

    @Test
    fun applyMovedUris_missingDestRow_rebuildsDest() = runBlocking {
        val sourceFolder = Uri.parse("content://tree/src")
        val destFolder = Uri.parse(
            "content://com.android.externalstorage.documents/tree/primary%3ADest",
        )
        val dao = FakeFolderImageCacheDao()
        dao.put(
            FolderImageCache(sourceFolder.toString(), "content://tree/src/a", 1L),
        )
        val source = DocumentFileImageSource(RuntimeEnvironment.getApplication(), dao)

        source.applyMovedUris(
            sourceFolder = sourceFolder,
            destFolder = destFolder,
            removedFromSource = emptyList(),
            addedToDest = listOf(Uri.parse("content://tree/dest/new")),
        )

        assertEquals("", dao.get(destFolder.toString())!!.imageUris)
    }

    @Test
    fun getCachedImageEntries_readsCachedModifiedTimes() = runBlocking {
        val folderUri = Uri.parse("content://tree/folder")
        val first = Uri.parse("content://tree/folder/first")
        val second = Uri.parse("content://tree/folder/second")
        val dao = FakeFolderImageCacheDao()
        dao.put(
            FolderImageCache(
                folderUri = folderUri.toString(),
                imageUris = listOf(first, second).joinToString("\n") { it.toString() },
                cachedAtMs = System.currentTimeMillis(),
                imageModifiedAtMs = "100\n200",
            ),
        )
        val source = DocumentFileImageSource(RuntimeEnvironment.getApplication(), dao)

        assertEquals(
            listOf(ImageEntry(first, 100L), ImageEntry(second, 200L)),
            source.getCachedImageEntries(folderUri),
        )
    }
}
