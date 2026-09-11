package com.example.wallchanger.wallpaper

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.wallchanger.data.FolderImageCache
import com.example.wallchanger.data.FolderImageCacheDao
import com.example.wallchanger.data.WallpaperPositionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
) : ImageSource {
    companion object {
        private const val CACHE_TTL_MS = 12 * 60 * 60 * 1000L
        private const val URI_DELIMITER = "\n"
        private const val UNKNOWN_MODIFIED_AT = "-1"
        private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    override fun listImages(folderUri: Uri): List<Uri> {
        return listImageEntries(folderUri).map(ImageEntry::uri)
    }

    override suspend fun getCachedImages(folderUri: Uri): List<Uri> {
        return getCachedImageEntries(folderUri).map(ImageEntry::uri)
    }

    override suspend fun getCachedImageEntries(folderUri: Uri): List<ImageEntry> {
        val cached = cacheDao.get(folderUri.toString())
        return if (cached != null) {
            if (System.currentTimeMillis() - cached.cachedAtMs >= CACHE_TTL_MS) {
                backgroundScope.launch { refreshCache(folderUri) }
            }
            val entries = decodeEntries(cached)
            if (entries.isNotEmpty() && cached.imageModifiedAtMs.isBlank()) {
                refreshCache(folderUri)
            } else {
                entries
            }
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
        val cached = cacheDao.get(folderUri.toString())
        if (cached == null) {
            rebuildCache(folderUri)
            return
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

    private suspend fun refreshCache(folderUri: Uri): List<ImageEntry> {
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
