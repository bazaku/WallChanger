package com.example.wallchanger.wallpaper

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

interface ImageSource {
    fun listImages(folderUri: Uri): List<Uri>
    fun pickRandomImage(folderUri: Uri): Uri?
}

class DocumentFileImageSource(private val context: Context) : ImageSource {
    override fun listImages(folderUri: Uri): List<Uri> {
        val result = mutableListOf<Uri>()
        forEachImage(folderUri) { result.add(it) }
        return result
    }

    override fun pickRandomImage(folderUri: Uri): Uri? {
        var picked: Uri? = null
        var count = 0
        forEachImage(folderUri) { uri ->
            count++
            if (java.util.concurrent.ThreadLocalRandom.current().nextInt(count) == 0) {
                picked = uri
            }
        }
        return picked
    }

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
