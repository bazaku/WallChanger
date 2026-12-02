package com.bazaku.wallchanger.wallpaper

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.bazaku.wallchanger.data.FolderImage
import com.bazaku.wallchanger.data.FolderImageCache
import com.bazaku.wallchanger.data.FolderImageCacheDao
import com.bazaku.wallchanger.data.WallpaperPositionStore
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

private fun sortCachedImageEntries(
    entries: List<ImageEntry>,
    newestFirst: Boolean,
): List<ImageEntry> = entries.sortedWith { left, right ->
    val dateComparison = when {
        left.modifiedAtMs == null && right.modifiedAtMs == null -> 0
        left.modifiedAtMs == null -> 1
        right.modifiedAtMs == null -> -1
        newestFirst -> right.modifiedAtMs.compareTo(left.modifiedAtMs)
        else -> left.modifiedAtMs.compareTo(right.modifiedAtMs)
    }
    if (dateComparison != 0) dateComparison
    else left.uri.toString().compareTo(right.uri.toString())
}

interface ImageSource {
    fun listImages(folderUri: Uri): List<Uri>
    suspend fun getCachedImages(folderUri: Uri): List<Uri>
    suspend fun getCachedImageCount(folderUri: Uri): Int = getCachedImages(folderUri).size
    suspend fun hasCachedImages(folderUri: Uri): Boolean
    suspend fun getCachedImageEntries(folderUri: Uri): List<ImageEntry> =
        getCachedImages(folderUri).map { ImageEntry(it, null) }
    suspend fun getCachedImageIndex(
        folderUri: Uri,
        imageUri: Uri,
        newestFirst: Boolean,
    ): Int? = sortCachedImageEntries(getCachedImageEntries(folderUri), newestFirst)
        .indexOfFirst { it.uri == imageUri }
        .takeIf { it >= 0 }
    fun observePagedImageEntries(
        folderUri: Uri,
        newestFirst: Boolean,
        initialIndex: Int = 0,
    ): Flow<PagingData<ImageEntry>> = flow {
        emit(PagingData.from(sortCachedImageEntries(getCachedImageEntries(folderUri), newestFirst)))
    }
    suspend fun getCachedCoverImageEntry(folderUri: Uri): ImageEntry? =
        newestImageEntry(getCachedImageEntries(folderUri))
    suspend fun pickRandomImage(folderUri: Uri): Uri?
    suspend fun rebuildCache(folderUri: Uri): List<Uri>
    suspend fun refreshCachedImages(folderUri: Uri) {
        rebuildCache(folderUri)
    }
    suspend fun rebuildCacheEntries(folderUri: Uri): List<ImageEntry> =
        rebuildCache(folderUri).map { ImageEntry(it, null) }
    suspend fun applyMovedUris(
        sourceFolder: Uri,
        destFolder: Uri,
        removedFromSource: List<Uri>,
        addedToSource: List<ImageEntry>,
        addedToDest: List<ImageEntry>,
    )
}

data class ImageEntry(
    val uri: Uri,
    val modifiedAtMs: Long?,
)

internal fun newestImageEntry(entries: List<ImageEntry>): ImageEntry? =
    entries.maxWithOrNull(
        compareBy<ImageEntry> { it.modifiedAtMs ?: Long.MIN_VALUE }
            .thenBy { it.uri.toString() },
    )

class DocumentFileImageSource(
    private val context: Context,
    private val cacheDao: FolderImageCacheDao,
    private val wallpaperPositionStore: WallpaperPositionStore? = null,
    private val refreshScope: CoroutineScope,
) : ImageSource {
    companion object {
        private const val CACHE_TTL_MS = 12 * 60 * 60 * 1000L
        private const val PAGE_SIZE = 60
    }

    private val refreshes = mutableMapOf<String, Deferred<List<ImageEntry>>>()
    private val refreshesLock = Any()
    private val folderLocks = ConcurrentHashMap<String, Mutex>()

    override fun listImages(folderUri: Uri): List<Uri> {
        return listImageEntries(folderUri).map(ImageEntry::uri)
    }

    override suspend fun getCachedImages(folderUri: Uri): List<Uri> {
        return getCachedImageEntries(folderUri).map(ImageEntry::uri)
    }

    override suspend fun getCachedImageCount(folderUri: Uri): Int {
        val folder = folderUri.toString()
        val cached = cacheDao.get(folder) ?: return refreshCache(folderUri).size
        val count = cacheDao.countImages(folder)
        if (needsRefresh(cached, count > 0)) {
            refreshInBackground(folderUri)
        }
        return count
    }

    override suspend fun hasCachedImages(folderUri: Uri): Boolean {
        val folder = folderUri.toString()
        val cached = cacheDao.get(folder) ?: return refreshCache(folderUri).isNotEmpty()
        val hasImages = cacheDao.hasImages(folder)
        if (needsRefresh(cached, hasImages)) {
            refreshInBackground(folderUri)
        }
        return hasImages
    }

    override suspend fun getCachedImageEntries(folderUri: Uri): List<ImageEntry> {
        val cached = cacheDao.get(folderUri.toString())
        return if (cached != null) {
            val entries = cacheDao.getImages(folderUri.toString()).map { image ->
                ImageEntry(Uri.parse(image.imageUri), image.modifiedAtMs)
            }
            if (needsRefresh(cached, entries.isNotEmpty())) {
                refreshInBackground(folderUri)
            }
            entries
        } else {
            refreshCache(folderUri)
        }
    }

    override suspend fun getCachedImageIndex(
        folderUri: Uri,
        imageUri: Uri,
        newestFirst: Boolean,
    ): Int? {
        val folder = folderUri.toString()
        val cached = cacheDao.get(folder)
        if (cached == null) {
            folderReadOrNull { refreshCache(folderUri) }
        } else if (needsRefresh(cached, cacheDao.hasImages(folder))) {
            refreshInBackground(folderUri)
        }
        return cacheDao.getImageIndex(folder, imageUri.toString(), newestFirst)
    }

    override fun observePagedImageEntries(
        folderUri: Uri,
        newestFirst: Boolean,
        initialIndex: Int,
    ): Flow<PagingData<ImageEntry>> = flow {
        val folder = folderUri.toString()
        val cached = cacheDao.get(folder)
        if (cached == null) {
            folderReadOrNull { refreshCache(folderUri) }
        } else if (needsRefresh(cached, cacheDao.hasImages(folder))) {
            refreshInBackground(folderUri)
        }

        emitAll(
            Pager(
                config = PagingConfig(
                    pageSize = PAGE_SIZE,
                    initialLoadSize = PAGE_SIZE,
                    prefetchDistance = PAGE_SIZE / 2,
                    maxSize = PAGE_SIZE * 5,
                    enablePlaceholders = true,
                ),
                initialKey = initialIndex.coerceAtLeast(0),
                pagingSourceFactory = { cacheDao.pageImages(folder, newestFirst) },
            ).flow.map { page ->
                page.map { image -> ImageEntry(Uri.parse(image.imageUri), image.modifiedAtMs) }
            },
        )
    }

    override suspend fun getCachedCoverImageEntry(folderUri: Uri): ImageEntry? {
        val folder = folderUri.toString()
        val cached = cacheDao.get(folder) ?: return newestImageEntry(refreshCache(folderUri))
        val image = cacheDao.getNewestImage(folder)
        if (needsRefresh(cached, image != null)) {
            refreshInBackground(folderUri)
        }
        return image?.let { ImageEntry(Uri.parse(it.imageUri), it.modifiedAtMs) }
    }

    override suspend fun pickRandomImage(folderUri: Uri): Uri? {
        val cached = cacheDao.get(folderUri.toString())
        if (cached == null) {
            val images = refreshCache(folderUri)
            return images.randomOrNull()?.uri
        }
        val entries = cacheDao.pickRandomImage(folderUri.toString())
        if (needsRefresh(cached, entries != null)) {
            refreshInBackground(folderUri)
        }
        return entries?.let(Uri::parse)
    }

    override suspend fun rebuildCache(folderUri: Uri): List<Uri> =
        rebuildCacheEntries(folderUri).map(ImageEntry::uri)

    override suspend fun refreshCachedImages(folderUri: Uri) {
        refreshCache(folderUri)
    }

    override suspend fun rebuildCacheEntries(folderUri: Uri): List<ImageEntry> =
        refreshCache(folderUri)

    override suspend fun applyMovedUris(
        sourceFolder: Uri,
        destFolder: Uri,
        removedFromSource: List<Uri>,
        addedToSource: List<ImageEntry>,
        addedToDest: List<ImageEntry>,
    ) {
        patchOrRebuild(sourceFolder, remove = removedFromSource, add = addedToSource)
        patchOrRebuild(destFolder, remove = emptyList(), add = addedToDest)
    }

    private suspend fun patchOrRebuild(folderUri: Uri, remove: List<Uri>, add: List<ImageEntry>) {
        folderLock(folderUri).withLock {
            val cached = cacheDao.get(folderUri.toString())
            if (cached == null) {
                // The lock also waits for an already-running refresh. If none exists, perform
                // the missing-cache rebuild while holding the same lock as normal refreshes.
                // Keep an unavailable folder uncached so a later read can retry the scan.
                val images = folderReadOrNull { listImageEntries(folderUri) } ?: return@withLock
                replaceCacheUnderLock(folderUri, images)
                return@withLock
            }
            val folder = folderUri.toString()
            val removeUris = remove.map(Uri::toString)
            if (removeUris.isNotEmpty()) {
                cacheDao.deleteImages(folder, removeUris)
            }
            if (add.isNotEmpty()) {
                cacheDao.putImages(
                    add.map { entry ->
                        FolderImage(folder, entry.uri.toString(), entry.modifiedAtMs)
                    },
                )
            }
            if (removeUris.isNotEmpty() || add.isNotEmpty()) {
                cacheDao.put(cached.copy(cachedAtMs = System.currentTimeMillis()))
            }
        }
    }

    private suspend fun refreshCache(folderUri: Uri): List<ImageEntry> {
        return startRefresh(folderUri).await()
    }

    private fun needsRefresh(cache: FolderImageCache, hasImages: Boolean): Boolean =
        System.currentTimeMillis() - cache.cachedAtMs >= CACHE_TTL_MS ||
            (hasImages && !cache.imageMetadataComplete)

    private fun refreshInBackground(folderUri: Uri) {
        val refresh = startRefresh(folderUri)
        refreshScope.launch {
            try {
                refresh.await()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Keep serving the stale cache. A later read can retry the refresh.
            }
        }
    }

    private fun startRefresh(folderUri: Uri): Deferred<List<ImageEntry>> {
        val key = folderUri.toString()
        synchronized(refreshesLock) {
            refreshes[key]?.let { return it }
            lateinit var refresh: Deferred<List<ImageEntry>>
            refresh = refreshScope.async(start = CoroutineStart.LAZY) {
                try {
                    folderLock(folderUri).withLock {
                        refreshEntriesUnderLock(folderUri)
                    }
                } finally {
                    synchronized(refreshesLock) {
                        if (refreshes[key] === refresh) {
                            refreshes.remove(key)
                        }
                    }
                }
            }
            refreshes[key] = refresh
            if (!refresh.start()) {
                refreshes.remove(key)
            }
            return refresh
        }
    }

    private suspend fun refreshEntriesUnderLock(folderUri: Uri): List<ImageEntry> {
        val images = listImageEntries(folderUri)
        replaceCacheUnderLock(folderUri, images)
        return images
    }

    private suspend fun replaceCacheUnderLock(folderUri: Uri, images: List<ImageEntry>) {
        cacheDao.replaceImages(
            folderUri.toString(),
            images.map { image ->
                FolderImage(folderUri.toString(), image.uri.toString(), image.modifiedAtMs)
            },
        )
        cacheDao.put(
            FolderImageCache(
                folderUri = folderUri.toString(),
                cachedAtMs = System.currentTimeMillis(),
            ),
        )
        wallpaperPositionStore?.prune(folderUri)
    }

    private fun folderLock(folderUri: Uri): Mutex =
        folderLocks.getOrPut(folderUri.toString()) { Mutex() }

    private fun listImageEntries(folderUri: Uri): List<ImageEntry> {
        val result = mutableListOf<ImageEntry>()
        val docId = DocumentsContract.getTreeDocumentId(folderUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folderUri, docId)
        val cursor = context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null, null, null,
        ) ?: throw java.io.IOException("Folder provider returned no cursor")
        cursor.use {
            val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val mimeType = cursor.getString(mimeIndex)
                if (mimeType?.startsWith("image/") == true) {
                    val childId = cursor.getString(idIndex)
                    val modifiedAtMs = if (modifiedIndex >= 0 && !cursor.isNull(modifiedIndex)) {
                        cursor.getLong(modifiedIndex)
                    } else {
                        null
                    }
                    result += ImageEntry(
                        uri = DocumentsContract.buildDocumentUriUsingTree(folderUri, childId),
                        modifiedAtMs = modifiedAtMs,
                    )
                }
            }
        }
        return result
    }
}

internal inline fun <T> folderReadOrNull(read: () -> T): T? =
    try {
        read()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
