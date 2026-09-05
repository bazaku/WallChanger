package com.example.wallchanger.wallpaper

import android.net.Uri
import com.example.wallchanger.data.FolderImageCache
import com.example.wallchanger.data.FolderImageCacheDao
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
}
