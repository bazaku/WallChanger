package com.bazaku.wallchanger.wallpaper

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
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
import java.util.concurrent.ThreadLocalRandom

interface ImageSource {
    fun listImages(folderUri: Uri): List<Uri>
    suspend fun getCachedImages(folderUri: Uri): List<Uri>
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
        addedToDest: List<Uri>,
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
        private const val URI_DELIMITER = "\n"
        private const val UNKNOWN_MODIFIED_AT = "-1"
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

    override suspend fun getCachedImageEntries(folderUri: Uri): List<ImageEntry> {
        val cached = cacheDao.get(folderUri.toString())
        return if (cached != null) {
            val entries = decodeEntries(cached)
            val needsRefresh =
                System.currentTimeMillis() - cached.cachedAtMs >= CACHE_TTL_MS ||
                    (entries.isNotEmpty() && cached.imageModifiedAtMs.isBlank())
            if (needsRefresh) {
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
            entries
        } else {
            refreshCache(folderUri)
        }
    }

    override suspend fun pickRandomImage(folderUri: Uri): Uri? {
        val images = getCachedImages(folderUri)
        return if (images.isEmpty()) null else images[ThreadLocalRandom.current().nextInt(images.size)]
    }

    override suspend fun rebuildCache(folderUri: Uri): List<Uri> =
        rebuildCacheEntries(folderUri).map(ImageEntry::uri)

    override suspend fun rebuildCacheEntries(folderUri: Uri): List<ImageEntry> =
        refreshCache(folderUri)

    override suspend fun applyMovedUris(
        sourceFolder: Uri,
        destFolder: Uri,
        removedFromSource: List<Uri>,
        addedToDest: List<Uri>,
    ) {
        patchOrRebuild(sourceFolder, remove = removedFromSource, add = emptyList())
        patchOrRebuild(destFolder, remove = emptyList(), add = addedToDest)
    }

    private suspend fun patchOrRebuild(folderUri: Uri, remove: List<Uri>, add: List<Uri>) {
        folderLock(folderUri).withLock {
            val cached = cacheDao.get(folderUri.toString())
            if (cached == null) {
                // The lock also waits for an already-running refresh. If none exists, perform
                // the missing-cache rebuild while holding the same lock as normal refreshes.
                refreshEntriesUnderLock(folderUri)
                return@withLock
            }
            val next = decodeEntries(cached).toMutableList()
            val removeSet = remove.map { it.toString() }.toSet()
            next.removeAll { it.uri.toString() in removeSet }
            for (uri in add) {
                if (next.none { it.uri.toString() == uri.toString() }) {
                    next += ImageEntry(uri, modifiedAtMs = null)
                }
            }
            cacheDao.put(
                FolderImageCache(
                    folderUri.toString(),
                    encodeEntries(next),
                    System.currentTimeMillis(),
                    encodeModifiedAt(next),
                ),
            )
        }
    }

    private suspend fun refreshCache(folderUri: Uri): List<ImageEntry> {
        return startRefresh(folderUri).await()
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
        cacheDao.put(
            FolderImageCache(
                folderUri = folderUri.toString(),
                imageUris = encodeEntries(images),
                cachedAtMs = System.currentTimeMillis(),
                imageModifiedAtMs = encodeModifiedAt(images),
            ),
        )
        wallpaperPositionStore?.prune(folderUri, images.map(ImageEntry::uri))
        return images
    }

    private fun folderLock(folderUri: Uri): Mutex =
        folderLocks.getOrPut(folderUri.toString()) { Mutex() }

    private fun encodeEntries(images: List<ImageEntry>): String =
        images.joinToString(URI_DELIMITER) { it.uri.toString() }

    private fun decode(encoded: String): List<Uri> =
        if (encoded.isEmpty()) emptyList() else encoded.split(URI_DELIMITER).map(Uri::parse)

    private fun decodeEntries(cache: FolderImageCache): List<ImageEntry> {
        val uris = decode(cache.imageUris)
        val modifiedAtMs = if (cache.imageModifiedAtMs.isBlank()) {
            emptyList()
        } else {
            cache.imageModifiedAtMs.split(URI_DELIMITER).map { value ->
                value.toLongOrNull()?.takeUnless { it == UNKNOWN_MODIFIED_AT.toLong() }
            }
        }
        return uris.mapIndexed { index, uri -> ImageEntry(uri, modifiedAtMs.getOrNull(index)) }
    }

    private fun encodeModifiedAt(images: List<ImageEntry>): String =
        images.joinToString(URI_DELIMITER) { it.modifiedAtMs?.toString() ?: UNKNOWN_MODIFIED_AT }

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
