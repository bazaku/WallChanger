package com.example.wallchanger.wallpaper

import android.net.Uri
import com.example.wallchanger.data.uniqueDisplayName
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class FakeDocumentsGateway : DocumentsGateway {
    var destNames = mutableSetOf<String>()
    var meta: DocumentMeta? = DocumentMeta("photo.jpg", "image/jpeg")
    var moveResult: Uri? = Uri.parse("content://com.dest/moved")
    var moveThrows: Exception? = null
    var createdUri: Uri = Uri.parse("content://com.dest/created")
    var copySucceeds = true
    var deleteSourceSucceeds = true
    val moveCalls = mutableListOf<Uri>()
    val createNames = mutableListOf<String>()
    val deleted = mutableListOf<Uri>()
    var metaByUri: Map<String, DocumentMeta?>? = null

    override fun authority(uri: Uri): String? = uri.authority

    override fun childDisplayNames(treeUri: Uri): Set<String> = destNames.toSet()

    override fun documentMeta(documentUri: Uri): DocumentMeta? {
        val mapped = metaByUri
        return if (mapped != null) mapped[documentUri.toString()] else meta
    }

    override fun moveDocument(sourceDocument: Uri, sourceParent: Uri, destParent: Uri): Uri? {
        moveThrows?.let { throw it }
        moveCalls += sourceDocument
        return moveResult
    }

    override fun createDocument(parentTree: Uri, mimeType: String, displayName: String): Uri? {
        createNames += displayName
        destNames += displayName
        return createdUri
    }

    override fun copyBytes(source: Uri, dest: Uri): Boolean = copySucceeds

    override fun deleteDocument(documentUri: Uri): Boolean {
        deleted += documentUri
        return if (documentUri == createdUri) true else deleteSourceSucceeds
    }
}

private class RecordingImageSource : ImageSource {
    val rebuilt = mutableListOf<String>()
    override fun listImages(folderUri: Uri) = emptyList<Uri>()
    override suspend fun getCachedImages(folderUri: Uri) = emptyList<Uri>()
    override suspend fun pickRandomImage(folderUri: Uri) = null
    override suspend fun rebuildCache(folderUri: Uri): List<Uri> {
        rebuilt += folderUri.toString()
        return emptyList()
    }
}

@RunWith(RobolectricTestRunner::class)
class ImageMoverTest {
    private val sourceFolder = Uri.parse("content://com.src/tree/src")
    private val destFolder = Uri.parse("content://com.dest/tree/dest")
    private val photo = Uri.parse("content://com.src/document/photo")

    private fun mover(
        documents: FakeDocumentsGateway,
        imageSource: RecordingImageSource = RecordingImageSource(),
        store: LastWallpaperStore = LastWallpaperStore(RuntimeEnvironment.getApplication()),
    ) = ImageMover(documents, imageSource, store) to imageSource

    @Test
    fun move_sameAuthorityAndFreeName_usesMoveDocument() = runBlocking {
        val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
        val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
        val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
        val documents = FakeDocumentsGateway()
        val (mover, images) = mover(documents)

        val result = mover.move(listOf(image), source, dest)

        assertEquals(listOf(image), documents.moveCalls)
        assertTrue(documents.createNames.isEmpty())
        assertEquals(MoveOutcome.MOVED, result.items.single().outcome)
        assertEquals(setOf(source.toString(), dest.toString()), images.rebuilt.toSet())
    }

    @Test
    fun move_differentAuthority_skipsMoveDocument_usesCopyDelete() = runBlocking {
        val documents = FakeDocumentsGateway()
        val (mover, _) = mover(documents)

        val result = mover.move(listOf(photo), sourceFolder, destFolder)

        assertTrue(documents.moveCalls.isEmpty())
        assertEquals(listOf("photo.jpg"), documents.createNames)
        assertEquals(listOf(photo), documents.deleted)
        assertEquals(MoveOutcome.MOVED, result.items.single().outcome)
        assertEquals(documents.createdUri, result.items.single().destUri)
    }

    @Test
    fun move_nameCollision_usesCopyDeleteWithPhoto1() = runBlocking {
        val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
        val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
        val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
        val documents = FakeDocumentsGateway().apply { destNames.add("photo.jpg") }
        val (mover, _) = mover(documents)

        mover.move(listOf(image), source, dest)

        assertTrue(documents.moveCalls.isEmpty())
        assertEquals(listOf("photo (1).jpg"), documents.createNames)
        assertEquals("photo (1).jpg", uniqueDisplayName("photo.jpg", setOf("photo.jpg")))
    }

    @Test
    fun move_copyFails_doesNotDeleteSource_deletesIncompleteDest() = runBlocking {
        val documents = FakeDocumentsGateway().apply { copySucceeds = false }
        val (mover, _) = mover(documents)

        val result = mover.move(listOf(photo), sourceFolder, destFolder)

        assertFalse(documents.deleted.contains(photo))
        assertEquals(listOf(documents.createdUri), documents.deleted)
        assertEquals(MoveOutcome.FAILED, result.items.single().outcome)
        assertEquals(MoveFailReason.IO, result.items.single().failReason)
    }

    @Test
    fun move_deleteSourceFailsAfterCopy_isLeftoverDuplicate() = runBlocking {
        val documents = FakeDocumentsGateway().apply { deleteSourceSucceeds = false }
        val (mover, _) = mover(documents)

        val result = mover.move(listOf(photo), sourceFolder, destFolder)

        assertEquals(MoveOutcome.LEFTOVER_DUPLICATE, result.items.single().outcome)
        assertEquals(documents.createdUri, result.items.single().destUri)
    }

    @Test
    fun move_rebuildsSourceAndDestCaches() = runBlocking {
        val documents = FakeDocumentsGateway()
        val (mover, images) = mover(documents)

        mover.move(listOf(photo), sourceFolder, destFolder)

        assertEquals(listOf(sourceFolder.toString(), destFolder.toString()), images.rebuilt)
    }

    @Test
    fun move_updatesLastWallpaperOnlyForMatchingUri() = runBlocking {
        val other = Uri.parse("content://com.src/document/other")
        val documents = FakeDocumentsGateway()
        documents.metaByUri = mapOf(
            photo.toString() to DocumentMeta("photo.jpg", "image/jpeg"),
            other.toString() to DocumentMeta("other.jpg", "image/jpeg"),
        )
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        store.set(photo, sourceFolder.toString())
        val (mover, _) = mover(documents, store = store)

        mover.move(listOf(photo, other), sourceFolder, destFolder)

        assertEquals(documents.createdUri, store.get())
        assertEquals(destFolder.toString(), store.getFolderUri())
    }

    @Test
    fun move_oneFailureDoesNotAbortBatch() = runBlocking {
        val other = Uri.parse("content://com.src/document/other")
        val documents = FakeDocumentsGateway()
        documents.metaByUri = mapOf(
            photo.toString() to null,
            other.toString() to DocumentMeta("other.jpg", "image/jpeg"),
        )
        val (mover, _) = mover(documents)

        val result = mover.move(listOf(photo, other), sourceFolder, destFolder)

        assertEquals(2, result.items.size)
        assertEquals(MoveOutcome.FAILED, result.items[0].outcome)
        assertEquals(MoveOutcome.MOVED, result.items[1].outcome)
    }
}
