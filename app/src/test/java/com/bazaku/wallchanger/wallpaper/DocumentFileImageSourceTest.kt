package com.bazaku.wallchanger.wallpaper

import android.content.ContentResolver
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import androidx.paging.PagingSource
import com.bazaku.wallchanger.data.FolderImageCache
import com.bazaku.wallchanger.data.FolderImageCacheDao
import com.bazaku.wallchanger.data.FolderImage
import com.bazaku.wallchanger.data.WallpaperPositionDao
import com.bazaku.wallchanger.data.WallpaperPositionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private class FakeFolderImageCacheDao : FolderImageCacheDao {
    private val store = mutableMapOf<String, FolderImageCache>()
    private val images = mutableMapOf<String, MutableList<FolderImage>>()
    var imageRowsRead: Int = 0
        private set

    override suspend fun get(folderUri: String): FolderImageCache? = store[folderUri]

    override suspend fun put(cache: FolderImageCache) {
        store[cache.folderUri] = cache
    }

    override suspend fun getImages(folderUri: String): List<FolderImage> {
        imageRowsRead += 1
        return images[folderUri].orEmpty()
    }

    override suspend fun getImageIndex(folderUri: String, imageUri: String, newestFirst: Boolean): Int? = null

    override fun pageImages(folderUri: String, newestFirst: Boolean): PagingSource<Int, FolderImage> =
        error("Paging is not used by the fake image DAO")

    override suspend fun countImages(folderUri: String): Int = images[folderUri].orEmpty().size

    override suspend fun getNewestImage(folderUri: String): FolderImage? =
        newestImageEntry(
            images[folderUri].orEmpty().map { image ->
                ImageEntry(Uri.parse(image.imageUri), image.modifiedAtMs)
            },
        )?.let { entry ->
            FolderImage(folderUri, entry.uri.toString(), entry.modifiedAtMs)
        }

    override suspend fun hasImages(folderUri: String): Boolean =
        images[folderUri].orEmpty().isNotEmpty()

    override suspend fun pickRandomImage(folderUri: String): String? = images[folderUri].orEmpty().randomOrNull()?.imageUri

    override suspend fun putImages(images: List<FolderImage>) {
        for (image in images) {
            val folderImages = this.images.getOrPut(image.folderUri) { mutableListOf() }
            folderImages.removeAll { it.imageUri == image.imageUri }
            folderImages += image
        }
    }

    override suspend fun deleteImages(folderUri: String) {
        images.remove(folderUri)
    }

    override suspend fun deleteImages(folderUri: String, imageUris: List<String>) {
        images[folderUri]?.removeAll { it.imageUri in imageUris }
    }

    override suspend fun moveImagesInternal(sourceFolderUri: String, destinationFolderUri: String) {
        val moved = images.remove(sourceFolderUri).orEmpty().map {
            it.copy(folderUri = destinationFolderUri)
        }
        images[destinationFolderUri] = moved.toMutableList()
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
    fun hasCachedImages_checksPresenceWithoutLoadingImageRows() = runBlocking {
        val populatedFolder = Uri.parse("content://tree/populated")
        val emptyFolder = Uri.parse("content://tree/empty")
        val dao = FakeFolderImageCacheDao()
        dao.put(FolderImageCache(populatedFolder.toString(), System.currentTimeMillis()))
        dao.putImages(listOf(FolderImage(populatedFolder.toString(), "content://image/one", null)))
        dao.put(FolderImageCache(emptyFolder.toString(), System.currentTimeMillis()))
        val source = DocumentFileImageSource(
            RuntimeEnvironment.getApplication(), dao, refreshScope = refreshScope,
        )

        assertTrue(source.hasCachedImages(populatedFolder))
        assertFalse(source.hasCachedImages(emptyFolder))
        assertEquals(0, dao.imageRowsRead)
    }

    @Test
    fun cachedSummaryQueries_returnCountAndNewestEntryWithoutLoadingRows() = runBlocking {
        val populatedFolder = Uri.parse("content://tree/populated-summary")
        val emptyFolder = Uri.parse("content://tree/empty-summary")
        val newest = ImageEntry(Uri.parse("content://images/newest"), 300L)
        val dao = FakeFolderImageCacheDao()
        dao.put(FolderImageCache(populatedFolder.toString(), System.currentTimeMillis()))
        dao.put(
            FolderImageCache(
                emptyFolder.toString(),
                System.currentTimeMillis(),
            ),
        )
        dao.putImages(
            listOf(
                FolderImage(populatedFolder.toString(), "content://images/oldest", 100L),
                FolderImage(populatedFolder.toString(), "content://images/unknown", null),
                FolderImage(populatedFolder.toString(), newest.uri.toString(), newest.modifiedAtMs),
            ),
        )
        val source = DocumentFileImageSource(
            RuntimeEnvironment.getApplication(), dao, refreshScope = refreshScope,
        )

        assertEquals(3, source.getCachedImageCount(populatedFolder))
        assertEquals(newest, source.getCachedCoverImageEntry(populatedFolder))
        assertEquals(0, source.getCachedImageCount(emptyFolder))
        assertEquals(null, source.getCachedCoverImageEntry(emptyFolder))
        assertEquals(0, dao.imageRowsRead)
    }

    @Test
    fun summaryQueries_missingCacheRebuildBeforeReturningValues() = runBlocking {
        val folderUri = Uri.parse(
            "content://com.android.externalstorage.documents/tree/primary%3ASummaryMissing",
        )
        val scanCount = AtomicInteger()
        val dao = FakeFolderImageCacheDao()
        val source = DocumentFileImageSource(
            blockingQueryContext { scanCount.incrementAndGet() },
            dao,
            refreshScope = refreshScope,
        )

        assertEquals(0, source.getCachedImageCount(folderUri))
        assertEquals(null, source.getCachedCoverImageEntry(folderUri))
        assertEquals(1, scanCount.get())
        assertEquals(0, dao.imageRowsRead)
    }

    @Test
    fun rebuildCache_overwritesFreshCachedUris() = runBlocking {
        val folderUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        val dao = FakeFolderImageCacheDao()
        dao.put(
            FolderImageCache(
                folderUri = folderUri.toString(),
                cachedAtMs = System.currentTimeMillis(),
            ),
        )
        dao.putImages(listOf(FolderImage(folderUri.toString(), "content://old-image", null)))
        val source = DocumentFileImageSource(
            blockingQueryContext {}, dao, refreshScope = refreshScope,
        )

        val rebuilt = source.rebuildCache(folderUri)

        assertEquals(emptyList<Uri>(), rebuilt)
        assertTrue(dao.getImages(folderUri.toString()).isEmpty())
        assertNotEquals("content://old-image", source.getCachedImages(folderUri).joinToString("\n") { it.toString() })
    }

    @Test
    fun applyMovedUris_patchesExistingRowsWithoutClearingDest() = runBlocking {
        val sourceFolder = Uri.parse("content://tree/src")
        val destFolder = Uri.parse("content://tree/dest")
        val keep = Uri.parse("content://tree/src/keep")
        val gone = Uri.parse("content://tree/src/gone")
        val renamed = Uri.parse("content://tree/src/renamed")
        val destKeep = Uri.parse("content://tree/dest/keep")
        val destNew = Uri.parse("content://tree/dest/new")
        val dao = FakeFolderImageCacheDao()
        dao.put(
            FolderImageCache(
                sourceFolder.toString(),
                cachedAtMs = 1L,
            ),
        )
        dao.putImages(
            listOf(
                FolderImage(sourceFolder.toString(), keep.toString(), null),
                FolderImage(sourceFolder.toString(), gone.toString(), null),
            ),
        )
        dao.put(
            FolderImageCache(
                destFolder.toString(),
                cachedAtMs = 1L,
            ),
        )
        dao.putImages(listOf(FolderImage(destFolder.toString(), destKeep.toString(), null)))
        val source = DocumentFileImageSource(
            RuntimeEnvironment.getApplication(), dao, refreshScope = refreshScope,
        )

        source.applyMovedUris(
            sourceFolder = sourceFolder,
            destFolder = destFolder,
            removedFromSource = listOf(gone),
            addedToSource = listOf(ImageEntry(renamed, 250L)),
            addedToDest = listOf(ImageEntry(destNew, 300L)),
        )

        assertEquals(
            listOf(keep, renamed),
            source.getCachedImages(sourceFolder),
        )
        assertEquals(
            listOf(destKeep, destNew),
            source.getCachedImages(destFolder),
        )
        assertTrue(dao.get(sourceFolder.toString())!!.cachedAtMs > 1L)
        assertTrue(dao.get(destFolder.toString())!!.cachedAtMs > 1L)
        assertEquals(
            300L,
            dao.getImages(destFolder.toString())
                .single { it.imageUri == destNew.toString() }
                .modifiedAtMs,
        )
        assertEquals(
            250L,
            dao.getImages(sourceFolder.toString())
                .single { it.imageUri == renamed.toString() }
                .modifiedAtMs,
        )
    }

    @Test
    fun applyMovedUris_emptyPatchLeavesExistingCachesUnchanged() = runBlocking {
        val sourceFolder = Uri.parse("content://tree/src")
        val destFolder = Uri.parse("content://tree/dest")
        val sourceImage = Uri.parse("content://tree/src/image")
        val destImage = Uri.parse("content://tree/dest/image")
        val dao = FakeFolderImageCacheDao()
        dao.put(FolderImageCache(sourceFolder.toString(), cachedAtMs = 1L))
        dao.putImages(listOf(FolderImage(sourceFolder.toString(), sourceImage.toString(), 10L)))
        dao.put(FolderImageCache(destFolder.toString(), cachedAtMs = 2L))
        dao.putImages(listOf(FolderImage(destFolder.toString(), destImage.toString(), 20L)))
        val source = DocumentFileImageSource(
            RuntimeEnvironment.getApplication(), dao, refreshScope = refreshScope,
        )
        val sourceRowsBefore = dao.getImages(sourceFolder.toString())
        val destRowsBefore = dao.getImages(destFolder.toString())

        source.applyMovedUris(
            sourceFolder = sourceFolder,
            destFolder = destFolder,
            removedFromSource = emptyList(),
            addedToSource = emptyList(),
            addedToDest = emptyList(),
        )

        assertEquals(sourceRowsBefore, dao.getImages(sourceFolder.toString()))
        assertEquals(destRowsBefore, dao.getImages(destFolder.toString()))
        assertEquals(1L, dao.get(sourceFolder.toString())!!.cachedAtMs)
        assertEquals(2L, dao.get(destFolder.toString())!!.cachedAtMs)
    }

    @Test
    fun applyMovedUris_failedSourceScanStillPatchesCachedDestination() = runBlocking {
        val from = Uri.parse("content://provider/tree/source")
        val to = Uri.parse("content://provider/tree/destination")
        val oldImage = Uri.parse("content://provider/tree/source/document/one")
        val newImage = Uri.parse("content://provider/tree/destination/document/one")
        val dao = FakeFolderImageCacheDao()
        dao.put(FolderImageCache(to.toString(), cachedAtMs = 1L))
        val source = DocumentFileImageSource(
            blockingQueryContext(nullResult = true) {}, dao, refreshScope = refreshScope,
        )

        source.applyMovedUris(from, to, listOf(oldImage), emptyList(), listOf(ImageEntry(newImage, 7L)))

        assertEquals(null, dao.get(from.toString()))
        assertEquals(listOf(FolderImage(to.toString(), newImage.toString(), 7L)), dao.getImages(to.toString()))
    }

    @Test
    fun applyMovedUris_missingDestRow_rebuildsDest() = runBlocking {
        val sourceFolder = Uri.parse("content://tree/src")
        val destFolder = Uri.parse(
            "content://com.android.externalstorage.documents/tree/primary%3ADest",
        )
        val dao = FakeFolderImageCacheDao()
        dao.put(
            FolderImageCache(sourceFolder.toString(), 1L),
        )
        dao.putImages(listOf(FolderImage(sourceFolder.toString(), "content://tree/src/a", null)))
        val source = DocumentFileImageSource(
            blockingQueryContext {}, dao, refreshScope = refreshScope,
        )

        source.applyMovedUris(
            sourceFolder = sourceFolder,
            destFolder = destFolder,
            removedFromSource = emptyList(),
            addedToSource = emptyList(),
            addedToDest = listOf(ImageEntry(Uri.parse("content://tree/dest/new"), 300L)),
        )

        assertTrue(dao.getImages(destFolder.toString()).isEmpty())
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
                cachedAtMs = System.currentTimeMillis(),
            ),
        )
        dao.putImages(
            listOf(
                FolderImage(folderUri.toString(), first.toString(), 100L),
                FolderImage(folderUri.toString(), second.toString(), 200L),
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
    fun staleSummaryReads_shareOneBackgroundRefresh_andExplicitRebuildJoinsIt() = runBlocking {
        val folderUri = Uri.parse(
            "content://com.android.externalstorage.documents/tree/primary%3AStale",
        )
        val oldImage = Uri.parse("content://tree/stale/old")
        val dao = FakeFolderImageCacheDao()
        dao.put(
            FolderImageCache(
                folderUri = folderUri.toString(),
                cachedAtMs = 1L,
            ),
        )
        dao.putImages(listOf(FolderImage(folderUri.toString(), oldImage.toString(), null)))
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

        assertEquals(1, source.getCachedImageCount(folderUri))
        assertEquals(ImageEntry(oldImage, null), source.getCachedCoverImageEntry(folderUri))
        assertEquals(1, source.getCachedImageCount(folderUri))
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

    @Test
    fun getCachedImageIndex_returnsNoIndexWhenTheInitialScanFails() = runBlocking {
        val folder = Uri.parse("content://provider/tree/photos")
        val image = Uri.parse("content://provider/tree/photos/document/one")
        val dao = FakeFolderImageCacheDao()
        val source = DocumentFileImageSource(
            blockingQueryContext(nullResult = true) {}, dao, refreshScope = refreshScope,
        )

        assertEquals(null, source.getCachedImageIndex(folder, image, newestFirst = true))
        assertEquals(null, dao.get(folder.toString()))
    }

    @Test
    fun nullQuery_preservesCachedImagesAndDoesNotPrunePositions() = runBlocking {
        val folder = Uri.parse("content://provider/tree/photos")
        val cache = FolderImageCache(folder.toString(), 1L)
        val image = FolderImage(folder.toString(), "content://provider/tree/photos/document/one", 2L)
        val dao = FakeFolderImageCacheDao()
        dao.put(cache)
        dao.putImages(listOf(image))
        val positions = mock(WallpaperPositionDao::class.java)
        val source = DocumentFileImageSource(
            blockingQueryContext(nullResult = true) {}, dao,
            wallpaperPositionStore = WallpaperPositionStore(positions),
            refreshScope = refreshScope,
        )

        assertTrue(runCatching { source.rebuildCache(folder) }.exceptionOrNull() is java.io.IOException)
        assertEquals(cache, dao.get(folder.toString()))
        assertEquals(listOf(image), dao.getImages(folder.toString()))
        verifyNoInteractions(positions)
    }

    private fun blockingQueryContext(nullResult: Boolean = false, query: () -> Unit): Context {
        val context = mock(Context::class.java)
        val resolver = mock(ContentResolver::class.java)
        `when`(context.contentResolver).thenReturn(resolver)
        `when`(resolver.query(any(), any(), isNull(), isNull(), isNull())).thenAnswer {
            query()
            if (nullResult) null else MatrixCursor(emptyArray())
        }
        return context
    }
}
