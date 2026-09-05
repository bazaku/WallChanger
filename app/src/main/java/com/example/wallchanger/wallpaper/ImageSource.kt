package com.example.wallchanger.wallpaper

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.wallchanger.data.FolderImageCache
import com.example.wallchanger.data.FolderImageCacheDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ThreadLocalRandom

interface ImageSource {
    fun listImages(folderUri: Uri): List<Uri>
    suspend fun getCachedImages(folderUri: Uri): List<Uri>
    suspend fun pickRandomImage(folderUri: Uri): Uri?
    suspend fun rebuildCache(folderUri: Uri): List<Uri>
}

class DocumentFileImageSource(
    private val context: Context,
    private val cacheDao: FolderImageCacheDao,
) : ImageSource {
    companion object {
        private const val CACHE_TTL_MS = 12 * 60 * 60 * 1000L
        private const val URI_DELIMITER = "\n"
        private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    override fun listImages(folderUri: Uri): List<Uri> {
        val result = mutableListOf<Uri>()
        forEachImage(folderUri) { result.add(it) }
        return result
    }

    override suspend fun getCachedImages(folderUri: Uri): List<Uri> {
        val cached = cacheDao.get(folderUri.toString())
        return if (cached != null) {
            if (System.currentTimeMillis() - cached.cachedAtMs >= CACHE_TTL_MS) {
                backgroundScope.launch { refreshCache(folderUri) }
            }
            decode(cached.imageUris)
        } else {
            refreshCache(folderUri)
        }
    }

    override suspend fun pickRandomImage(folderUri: Uri): Uri? {
        val images = getCachedImages(folderUri)
        return if (images.isEmpty()) null else images[ThreadLocalRandom.current().nextInt(images.size)]
    }

    override suspend fun rebuildCache(folderUri: Uri): List<Uri> = refreshCache(folderUri)

    private suspend fun refreshCache(folderUri: Uri): List<Uri> {
        val images = listImages(folderUri)
        cacheDao.put(FolderImageCache(folderUri.toString(), encode(images), System.currentTimeMillis()))
        return images
    }

    private fun encode(images: List<Uri>): String = images.joinToString(URI_DELIMITER)

    private fun decode(encoded: String): List<Uri> =
        if (encoded.isEmpty()) emptyList() else encoded.split(URI_DELIMITER).map(Uri::parse)

    private inline fun forEachImage(folderUri: Uri, action: (Uri) -> Unit) {
        val docId = DocumentsContract.getTreeDocumentId(folderUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folderUri, docId)
        context.contentResolver.query(
            childrenUri,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE),
            null, null, null,
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val mimeType = cursor.getString(mimeIndex)
                if (mimeType?.startsWith("image/") == true) {
                    val childId = cursor.getString(idIndex)
                    action(DocumentsContract.buildDocumentUriUsingTree(folderUri, childId))
                }
            }
        }
    }
}
