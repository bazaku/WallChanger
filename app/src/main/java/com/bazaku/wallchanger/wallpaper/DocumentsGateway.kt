package com.bazaku.wallchanger.wallpaper

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException

data class DocumentMeta(
    val displayName: String,
    val mimeType: String,
    val modifiedAtMs: Long? = null,
)

interface DocumentsGateway {
    fun authority(uri: Uri): String?
    fun childDisplayNames(treeUri: Uri): Set<String>

    /** Metadata for every child of [treeUri], keyed by document URI string. */
    fun childMeta(treeUri: Uri): Map<String, DocumentMeta>
    fun documentMeta(documentUri: Uri): DocumentMeta?
    fun moveDocument(sourceDocument: Uri, sourceParent: Uri, destParent: Uri): Uri?
    fun renameDocument(documentUri: Uri, displayName: String): Uri?
    fun createDocument(parentTree: Uri, mimeType: String, displayName: String): Uri?
    fun copyBytes(source: Uri, dest: Uri): Boolean
    fun deleteDocument(documentUri: Uri): Boolean
}

class AndroidDocumentsGateway(private val context: Context) : DocumentsGateway {
    private val resolver get() = context.contentResolver

    private fun treeDocumentUri(treeUri: Uri): Uri {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
    }

    override fun authority(uri: Uri): String? = uri.authority

    override fun childDisplayNames(treeUri: Uri): Set<String> {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val names = mutableSetOf<String>()
        resolver.query(
            childrenUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val index = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                cursor.getString(index)?.let { names += it }
            }
        }
        return names
    }

    override fun childMeta(treeUri: Uri): Map<String, DocumentMeta> {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val metaByUri = mutableMapOf<String, DocumentMeta>()
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val childId = cursor.getString(idIndex) ?: continue
                val name = cursor.getString(nameIndex) ?: continue
                val mime = cursor.getString(mimeIndex) ?: "image/*"
                val modifiedAtMs = if (modifiedIndex >= 0 && !cursor.isNull(modifiedIndex)) {
                    cursor.getLong(modifiedIndex)
                } else {
                    null
                }
                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                metaByUri[childUri.toString()] = DocumentMeta(name, mime, modifiedAtMs)
            }
        }
        return metaByUri
    }

    override fun documentMeta(documentUri: Uri): DocumentMeta? {
        resolver.query(
            documentUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val name = cursor.getString(nameIndex) ?: return null
            val mime = cursor.getString(mimeIndex) ?: "image/*"
            val modifiedAtMs = if (modifiedIndex >= 0 && !cursor.isNull(modifiedIndex)) {
                cursor.getLong(modifiedIndex)
            } else {
                null
            }
            return DocumentMeta(name, mime, modifiedAtMs)
        }
        return null
    }

    override fun moveDocument(sourceDocument: Uri, sourceParent: Uri, destParent: Uri): Uri? {
        return try {
            DocumentsContract.moveDocument(
                resolver,
                sourceDocument,
                treeDocumentUri(sourceParent),
                treeDocumentUri(destParent),
            )
        } catch (e: SecurityException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override fun renameDocument(documentUri: Uri, displayName: String): Uri? {
        return try {
            DocumentsContract.renameDocument(resolver, documentUri, displayName)
        } catch (e: SecurityException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override fun createDocument(parentTree: Uri, mimeType: String, displayName: String): Uri? {
        return try {
            DocumentsContract.createDocument(
                resolver,
                treeDocumentUri(parentTree),
                mimeType,
                displayName,
            )
        } catch (e: SecurityException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override fun copyBytes(source: Uri, dest: Uri): Boolean {
        return try {
            resolver.openInputStream(source)?.use { input ->
                resolver.openOutputStream(dest)?.use { output ->
                    input.copyTo(output)
                    true
                }
            } ?: false
        } catch (e: SecurityException) {
            throw e
        } catch (_: IOException) {
            false
        }
    }

    override fun deleteDocument(documentUri: Uri): Boolean {
        return try {
            DocumentsContract.deleteDocument(resolver, documentUri)
        } catch (e: SecurityException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}
