package com.bazaku.wallchanger.wallpaper

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.bazaku.wallchanger.data.FolderImageCache
import com.bazaku.wallchanger.data.FolderImageCacheDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDown() {
        refreshScope.cancel()
    }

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
        val source = DocumentFileImageSource(
            RuntimeEnvironment.getApplication(), dao, refreshScope = refreshScope,
        )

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
        val source = DocumentFileImageSource(
            RuntimeEnvironment.getApplication(), dao, refreshScope = refreshScope,
        )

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
        val source = DocumentFileImageSource(
            RuntimeEnvironment.getApplication(), dao, refreshScope = refreshScope,
        )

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
        val source = DocumentFileImageSource(
            RuntimeEnvironment.getApplication(), dao, refreshScope = refreshScope,
        )

        assertEquals(
            listOf(ImageEntry(first, 100L), ImageEntry(second, 200L)),
            source.getCachedImageEntries(folderUri),
        )
    }

    @Test
    fun staleReads_shareOneBackgroundRefresh_andExplicitRebuildJoinsIt() = runBlocking {
        val folderUri = Uri.parse(
            "content://com.android.externalstorage.documents/tree/primary%3AStale",
        )
        val oldImage = Uri.parse("content://tree/stale/old")
        val dao = FakeFolderImageCacheDao()
        dao.put(
            FolderImageCache(
                folderUri = folderUri.toString(),
                imageUris = oldImage.toString(),
                cachedAtMs = 1L,
            ),
        )
        val scanStarted = CountDownLatch(1)
        val releaseScan = CountDownLatch(1)
        val scanFinished = CountDownLatch(1)
        val scanCount = AtomicInteger()
        val context = blockingQueryContext {
            scanCount.incrementAndGet()
            scanStarted.countDown()
            releaseScan.await()
            scanFinished.countDown()
            null
        }
        val source = DocumentFileImageSource(context, dao, refreshScope = refreshScope)

        assertEquals(listOf(oldImage), source.getCachedImages(folderUri))
        assertEquals(listOf(oldImage), source.getCachedImages(folderUri))
        assertTrue(scanStarted.await(1, TimeUnit.SECONDS))

        val rebuilt = async { source.rebuildCache(folderUri) }
        yield()
        assertTrue(!rebuilt.isCompleted)
        releaseScan.countDown()

        assertEquals(emptyList<Uri>(), rebuilt.await())
        assertTrue(scanFinished.await(1, TimeUnit.SECONDS))
        assertEquals(1, scanCount.get())
    }

    @Test
    fun missingCache_concurrentRebuilds_shareOneScan() = runBlocking {
        val folderUri = Uri.parse(
            "content://com.android.externalstorage.documents/tree/primary%3AMissing",
        )
        val dao = FakeFolderImageCacheDao()
        val scanStarted = CountDownLatch(1)
        val releaseScan = CountDownLatch(1)
        val scanCount = AtomicInteger()
        val context = blockingQueryContext {
            scanCount.incrementAndGet()
            scanStarted.countDown()
            releaseScan.await()
            null
        }
        val source = DocumentFileImageSource(context, dao, refreshScope = refreshScope)

        val first = async { source.rebuildCache(folderUri) }
        yield()
        assertTrue(scanStarted.await(1, TimeUnit.SECONDS))
        val second = async { source.rebuildCache(folderUri) }
        yield()
        assertTrue(!second.isCompleted)
        releaseScan.countDown()

        assertEquals(emptyList<Uri>(), first.await())
        assertEquals(emptyList<Uri>(), second.await())
        assertEquals(1, scanCount.get())
    }

    @Test
    fun failedRefresh_isRemovedSoLaterRebuildRetries() = runBlocking {
        val folderUri = Uri.parse(
            "content://com.android.externalstorage.documents/tree/primary%3ARetry",
        )
        val dao = FakeFolderImageCacheDao()
        val scanCount = AtomicInteger()
        val context = blockingQueryContext {
            if (scanCount.incrementAndGet() == 1) {
                throw IllegalStateException("scan failed")
            }
            null
        }
        val source = DocumentFileImageSource(context, dao, refreshScope = refreshScope)

        assertTrue(runCatching { source.rebuildCache(folderUri) }.isFailure)
        assertEquals(emptyList<Uri>(), source.rebuildCache(folderUri))
        assertEquals(2, scanCount.get())
    }

    private fun blockingQueryContext(query: () -> Unit): Context {
        val context = mock(Context::class.java)
        val resolver = mock(ContentResolver::class.java)
        `when`(context.contentResolver).thenReturn(resolver)
        `when`(resolver.query(any(), any(), isNull(), isNull(), isNull())).thenAnswer {
            query()
            null
        }
        return context
    }
}
