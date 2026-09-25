package com.bazaku.wallchanger.wallpaper

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.bazaku.wallchanger.data.FolderImage
import com.bazaku.wallchanger.data.FolderImageCache
import com.bazaku.wallchanger.data.FolderImageCacheDao
import com.bazaku.wallchanger.data.WallpaperPositionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

interface ImageSource {
    fun listImages(folderUri: Uri): List<Uri>
    suspend fun getCachedImages(folderUri: Uri): List<Uri>
    suspend fun hasCachedImages(folderUri: Uri): Boolean
    suspend fun getCachedImageEntries(folderUri: Uri): List<ImageEntry> =
        getCachedImages(folderUri).map { ImageEntry(it, null) }
    suspend fun pickRandomImage(folderUri: Uri): Uri?
    suspend fun rebuildCache(folderUri: Uri): List<Uri>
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

class DocumentFileImageSource(
    private val context: Context,
    private val cacheDao: FolderImageCacheDao,
    private val wallpaperPositionStore: WallpaperPositionStore? = null,
    private val refreshScope: CoroutineScope,
) : ImageSource {
    companion object {
        private const val CACHE_TTL_MS = 12 * 60 * 60 * 1000L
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

    override suspend fun hasCachedImages(folderUri: Uri): Boolean {
        val folder = folderUri.toString()
        val cached = cacheDao.get(folder) ?: return refreshCache(folderUri).isNotEmpty()
        val hasImages = cacheDao.hasImages(folder)
        val needsRefresh =
            System.currentTimeMillis() - cached.cachedAtMs >= CACHE_TTL_MS ||
                (hasImages && !cached.imageMetadataComplete)
        if (needsRefresh) {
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
            val needsRefresh =
                System.currentTimeMillis() - cached.cachedAtMs >= CACHE_TTL_MS ||
                    (entries.isNotEmpty() && !cached.imageMetadataComplete)
            if (needsRefresh) {
                refreshInBackground(folderUri)
            }
            entries
        } else {
            refreshCache(folderUri)
        }
    }

    override suspend fun pickRandomImage(folderUri: Uri): Uri? {
        val cached = cacheDao.get(folderUri.toString())
        if (cached == null) {
            val images = refreshCache(folderUri)
            return images.randomOrNull()?.uri
        }
        val entries = cacheDao.pickRandomImage(folderUri.toString())
        val needsRefresh =
            System.currentTimeMillis() - cached.cachedAtMs >= CACHE_TTL_MS ||
                (!cached.imageMetadataComplete && entries != null)
        if (needsRefresh) {
            refreshInBackground(folderUri)
        }
        return entries?.let(Uri::parse)
    }

    override suspend fun rebuildCache(folderUri: Uri): List<Uri> =
        rebuildCacheEntries(folderUri).map(ImageEntry::uri)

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
                refreshEntriesUnderLock(folderUri)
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
        return images
    }

    private fun folderLock(folderUri: Uri): Mutex =
        folderLocks.getOrPut(folderUri.toString()) { Mutex() }

    private fun listImageEntries(folderUri: Uri): List<ImageEntry> {
        val result = mutableListOf<ImageEntry>()
        val docId = DocumentsContract.getTreeDocumentId(folderUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folderUri, docId)
        context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null, null, null,
        )?.use { cursor ->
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
