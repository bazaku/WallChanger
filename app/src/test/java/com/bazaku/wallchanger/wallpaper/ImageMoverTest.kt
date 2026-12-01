package com.bazaku.wallchanger.wallpaper

import android.net.Uri
import com.bazaku.wallchanger.data.WallpaperPosition
import com.bazaku.wallchanger.data.WallpaperPositionDao
import com.bazaku.wallchanger.data.WallpaperPositionStore
import com.bazaku.wallchanger.data.uniqueDisplayName
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class FakeDocumentsGateway : DocumentsGateway {
    var destNames = mutableSetOf<String>()
    var meta: DocumentMeta? = DocumentMeta("photo.jpg", "image/jpeg")
    var moveResult: Uri? = Uri.parse("content://com.dest/moved")
    var onMove: () -> Unit = {}
    var moveThrows: Exception? = null
    var createdUri: Uri = Uri.parse("content://com.dest/created")
    var copySucceeds = true
    var deleteSourceSucceeds = true
    val moveCalls = mutableListOf<Uri>()
    val createNames = mutableListOf<String>()
    val deleted = mutableListOf<Uri>()
    var metaByUri: Map<String, DocumentMeta?>? = null
    var childMetaByUri: Map<String, DocumentMeta> = emptyMap()
    var childDisplayNamesThrows: Exception? = null
    var childDisplayNamesCalls = 0
    var documentMetaCalls = 0
    var renameResult: Uri? = Uri.parse("content://com.android.externalstorage.documents/document/renamed")
    var restoreResult: Uri? = null
    var renameThrows: Exception? = null
    val renameCalls = mutableListOf<Pair<Uri, String>>()

    override fun authority(uri: Uri): String? = uri.authority

    override fun childDisplayNames(treeUri: Uri): Set<String> {
        childDisplayNamesCalls++
        childDisplayNamesThrows?.let { throw it }
        return destNames.toSet()
    }

    override fun childMeta(treeUri: Uri): Map<String, DocumentMeta> = childMetaByUri

    override fun documentMeta(documentUri: Uri): DocumentMeta? {
        documentMetaCalls++
        val mapped = metaByUri
        return if (mapped != null) mapped[documentUri.toString()] else meta
    }

    override fun moveDocument(sourceDocument: Uri, sourceParent: Uri, destParent: Uri): Uri? {
        moveThrows?.let { throw it }
        moveCalls += sourceDocument
        onMove()
        return moveResult
    }

    override fun renameDocument(documentUri: Uri, displayName: String): Uri? {
        renameThrows?.let { throw it }
        renameCalls += documentUri to displayName
        if (renameCalls.size > 1) return restoreResult ?: documentUri
        return renameResult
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
    val patches = mutableListOf<MovedUrisPatch>()
    override fun listImages(folderUri: Uri) = emptyList<Uri>()
    override suspend fun getCachedImages(folderUri: Uri) = emptyList<Uri>()
    override suspend fun hasCachedImages(folderUri: Uri) = false
    override suspend fun pickRandomImage(folderUri: Uri) = null
    override suspend fun rebuildCache(folderUri: Uri): List<Uri> {
        rebuilt += folderUri.toString()
        return emptyList()
    }

    override suspend fun applyMovedUris(
        sourceFolder: Uri,
        destFolder: Uri,
        removedFromSource: List<Uri>,
        addedToSource: List<ImageEntry>,
        addedToDest: List<ImageEntry>,
    ) {
        coroutineContext.ensureActive()
        patches += MovedUrisPatch(
            sourceFolder.toString(),
            destFolder.toString(),
            removedFromSource,
            addedToDest,
            addedToSource,
        )
    }
}

private class FakeWallpaperPositionDao : WallpaperPositionDao {
    private val positions = mutableMapOf<String, WallpaperPosition>()

    override suspend fun get(imageUri: String): WallpaperPosition? = positions[imageUri]

    override fun observe(imageUri: String): Flow<WallpaperPosition?> = flowOf(positions[imageUri])

    override fun observeForFolder(folderUri: String): Flow<List<WallpaperPosition>> =
        flowOf(positions.values.filter { it.folderUri == folderUri })

    override suspend fun upsert(position: WallpaperPosition) {
        positions[position.imageUri] = position
    }

    override suspend fun delete(imageUri: String) {
        positions.remove(imageUri)
    }

    override suspend fun deleteForFolder(folderUri: String) {
        positions.entries.removeIf { it.value.folderUri == folderUri }
    }

    override suspend fun moveFolder(sourceFolderUri: String, destinationFolderUri: String) {
        positions.replaceAll { _, position ->
            if (position.folderUri == sourceFolderUri) {
                position.copy(folderUri = destinationFolderUri)
            } else {
                position
            }
        }
    }

    override suspend fun deleteMissingFromImageCache(folderUri: String) = Unit
}

private data class MovedUrisPatch(
    val sourceFolder: String,
    val destFolder: String,
    val removedFromSource: List<Uri>,
    val addedToDest: List<ImageEntry>,
    val addedToSource: List<ImageEntry> = emptyList(),
)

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
        val (mover, _) = mover(documents)

        val result = mover.move(listOf(image), source, dest)

        assertEquals(listOf(image), documents.moveCalls)
        assertTrue(documents.createNames.isEmpty())
        assertEquals(MoveOutcome.MOVED, result.items.single().outcome)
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
    fun move_sameAuthorityNameCollision_renamesThenMoves() = runBlocking {
        val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
        val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
        val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
        val renamed = Uri.parse("content://com.android.externalstorage.documents/document/renamed")
        val documents = FakeDocumentsGateway().apply {
            destNames.add("photo.jpg")
            renameResult = renamed
            moveResult = Uri.parse("content://com.android.externalstorage.documents/document/moved")
        }
        val (mover, _) = mover(documents)

        val result = mover.move(listOf(image), source, dest)

        assertEquals(listOf(image to "photo (1).jpg"), documents.renameCalls)
        assertEquals(listOf(renamed), documents.moveCalls)
        assertTrue(documents.createNames.isEmpty())
        assertEquals(MoveOutcome.MOVED, result.items.single().outcome)
        assertEquals(documents.moveResult, result.items.single().destUri)
    }

    @Test
    fun move_differentAuthorityNameCollision_doesNotRename_usesCopyDelete() = runBlocking {
        val documents = FakeDocumentsGateway().apply { destNames.add("photo.jpg") }
        val (mover, _) = mover(documents)

        mover.move(listOf(photo), sourceFolder, destFolder)

        assertTrue(documents.renameCalls.isEmpty())
        assertTrue(documents.moveCalls.isEmpty())
        assertEquals(listOf("photo (1).jpg"), documents.createNames)
        assertEquals("photo (1).jpg", uniqueDisplayName("photo.jpg", setOf("photo.jpg")))
    }

    @Test
    fun move_renameReturnsNull_copyDeletesOriginal() = runBlocking {
        val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
        val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
        val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
        val documents = FakeDocumentsGateway().apply {
            destNames.add("photo.jpg")
            renameResult = null
        }
        val (mover, _) = mover(documents)

        mover.move(listOf(image), source, dest)

        assertEquals(listOf(image to "photo (1).jpg"), documents.renameCalls)
        assertTrue(documents.moveCalls.isEmpty())
        assertEquals(listOf("photo (1).jpg"), documents.createNames)
        assertTrue(documents.deleted.contains(image))
    }

    @Test
    fun move_renameOkMoveFails_renamesBackThenCopyDeletesOriginal() = runBlocking {
        val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
        val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
        val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
        val renamed = Uri.parse("content://com.android.externalstorage.documents/document/renamed")
        val documents = FakeDocumentsGateway().apply {
            destNames.add("photo.jpg")
            renameResult = renamed
            restoreResult = image
            moveResult = null
        }
        val (mover, _) = mover(documents)

        mover.move(listOf(image), source, dest)

        assertEquals(
            listOf(image to "photo (1).jpg", renamed to "photo.jpg"),
            documents.renameCalls,
        )
        assertEquals(listOf(renamed), documents.moveCalls)
        assertEquals(listOf("photo (1).jpg"), documents.createNames)
        assertTrue(documents.deleted.contains(image))
    }

    @Test
    fun move_renameRestoreFailsAndDeleteFails_replacesSourceCacheUri() = runBlocking {
        val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
        val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
        val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
        val renamed = Uri.parse("content://com.android.externalstorage.documents/document/renamed")
        val created = Uri.parse("content://com.android.externalstorage.documents/document/created")
        val documents = FakeDocumentsGateway().apply {
            destNames.add("photo.jpg")
            renameResult = renamed
            moveResult = null
            createdUri = created
            deleteSourceSucceeds = false
            meta = DocumentMeta("photo.jpg", "image/jpeg", modifiedAtMs = 456L)
        }
        val images = RecordingImageSource()
        val positionStore = WallpaperPositionStore(FakeWallpaperPositionDao())
        positionStore.save(image, source, 0.3f, 0.7f)
        val mover = ImageMover(
            documents,
            images,
            LastWallpaperStore(RuntimeEnvironment.getApplication()),
            positionStore,
        )

        val result = mover.move(listOf(image), source, dest)

        assertEquals(MoveOutcome.LEFTOVER_DUPLICATE, result.items.single().outcome)
        assertEquals(image, result.items.single().sourceUri)
        assertEquals(renamed, result.items.single().remainingSourceUri)
        assertEquals(
            listOf(
                MovedUrisPatch(
                    sourceFolder = source.toString(),
                    destFolder = dest.toString(),
                    removedFromSource = listOf(image),
                    addedToDest = listOf(
                        ImageEntry(
                            Uri.parse("content://com.android.externalstorage.documents/tree/dest/document/created"),
                            456L,
                        ),
                    ),
                    addedToSource = listOf(
                        ImageEntry(
                            Uri.parse("content://com.android.externalstorage.documents/tree/src/document/renamed"),
                            456L,
                        ),
                    ),
                ),
            ),
            images.patches,
        )
        assertNull(positionStore.get(image))
        assertEquals(
            0.3f,
            positionStore.get(
                Uri.parse("content://com.android.externalstorage.documents/tree/src/document/renamed"),
            )!!.focalX,
        )
        assertEquals(
            0.7f,
            positionStore.get(
                Uri.parse("content://com.android.externalstorage.documents/tree/src/document/renamed"),
            )!!.focalY,
        )
    }

    @Test
    fun move_permissionFailureAfterRename_rekeysRemainingSource() = runBlocking {
        val source = Uri.parse("content://com.android.externalstorage.documents/tree/src")
        val dest = Uri.parse("content://com.android.externalstorage.documents/tree/dest")
        val image = Uri.parse("content://com.android.externalstorage.documents/document/photo")
        val renamed = Uri.parse("content://com.android.externalstorage.documents/document/renamed")
        val documents = FakeDocumentsGateway().apply {
            destNames.add("photo.jpg")
            renameResult = renamed
            moveThrows = SecurityException("write access was revoked")
            meta = DocumentMeta("photo.jpg", "image/jpeg", modifiedAtMs = 789L)
        }
        val images = RecordingImageSource()
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication()).apply {
            set(image, source.toString())
        }
        val mover = ImageMover(documents, images, store)

        val result = mover.move(listOf(image), source, dest)

        assertEquals(MoveOutcome.FAILED, result.items.single().outcome)
        assertEquals(MoveFailReason.MISSING_WRITE, result.items.single().failReason)
        assertEquals(renamed, result.items.single().remainingSourceUri)
        assertEquals(renamed, store.get())
        assertEquals(
            listOf(
                MovedUrisPatch(
                    sourceFolder = source.toString(),
                    destFolder = dest.toString(),
                    removedFromSource = listOf(image),
                    addedToDest = emptyList(),
                    addedToSource = listOf(
                        ImageEntry(
                            Uri.parse("content://com.android.externalstorage.documents/tree/src/document/renamed"),
                            789L,
                        ),
                    ),
                ),
            ),
            images.patches,
        )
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
    fun move_patchesMovedUriAndCarriesItsTimestamp() = runBlocking {
        val destUri = Uri.parse("content://com.dest/document/created")
        val cachedDestUri = Uri.parse("content://com.dest/tree/dest/document/created")
        val documents = FakeDocumentsGateway().apply {
            createdUri = destUri
            meta = DocumentMeta("photo.jpg", "image/jpeg", modifiedAtMs = 123L)
        }
        val (mover, images) = mover(documents)

        mover.move(listOf(photo), sourceFolder, destFolder)

        assertTrue(images.rebuilt.isEmpty())
        assertEquals(
            listOf(
                MovedUrisPatch(
                    sourceFolder.toString(),
                    destFolder.toString(),
                    removedFromSource = listOf(photo),
                    addedToDest = listOf(ImageEntry(cachedDestUri, 123L)),
                ),
            ),
            images.patches,
        )
    }

    @Test
    fun move_leftoverDuplicatePatchesDestinationButKeepsSource() = runBlocking {
        val destUri = Uri.parse("content://com.dest/created")
        val documents = FakeDocumentsGateway().apply {
            createdUri = destUri
            deleteSourceSucceeds = false
        }
        val (mover, images) = mover(documents)

        mover.move(listOf(photo), sourceFolder, destFolder)

        assertTrue(images.rebuilt.isEmpty())
        assertEquals(
            listOf(
                MovedUrisPatch(
                    sourceFolder.toString(),
                    destFolder.toString(),
                    removedFromSource = emptyList(),
                    addedToDest = listOf(ImageEntry(destUri, null)),
                ),
            ),
            images.patches,
        )
    }

    @Test
    fun move_failedDoesNotChangeCachedUris() = runBlocking {
        val documents = FakeDocumentsGateway().apply { copySucceeds = false }
        val (mover, images) = mover(documents)

        val result = mover.move(listOf(photo), sourceFolder, destFolder)

        assertEquals(MoveOutcome.FAILED, result.items.single().outcome)
        assertTrue(images.rebuilt.isEmpty())
        assertEquals(
            listOf(
                MovedUrisPatch(
                    sourceFolder.toString(),
                    destFolder.toString(),
                    removedFromSource = emptyList(),
                    addedToDest = emptyList(),
                ),
            ),
            images.patches,
        )
    }

    @Test
    fun move_updatesLastWallpaperOnlyForMatchingUri() = runBlocking {
        val other = Uri.parse("content://com.src/document/other")
        val documents = FakeDocumentsGateway()
        documents.metaByUri = mapOf(
            photo.toString() to DocumentMeta("photo.jpg", "image/jpeg", 10L),
            other.toString() to DocumentMeta("other.jpg", "image/jpeg", 20L),
        )
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        store.set(photo, sourceFolder.toString())
        val (mover, _) = mover(documents, store = store)

        mover.move(listOf(photo, other), sourceFolder, destFolder)

        assertEquals(documents.createdUri, store.get())
        assertEquals(destFolder.toString(), store.getFolderUri())
    }

    @Test
    fun move_migratesPositionAndCurrentWallpaperToDestinationTree() = runBlocking {
        val source = Uri.parse("content://com.src/tree/source")
        val dest = Uri.parse("content://com.src/tree/dest")
        val image = Uri.parse("content://com.src/tree/source/document/photo")
        val providerReturned = Uri.parse("content://com.src/tree/source/document/photo")
        val expected = Uri.parse("content://com.src/tree/dest/document/photo")
        val documents = FakeDocumentsGateway().apply {
            moveResult = providerReturned
        }
        val positionStore = WallpaperPositionStore(FakeWallpaperPositionDao())
        positionStore.save(image, source, 0.2f, 0.8f)
        val store = LastWallpaperStore(RuntimeEnvironment.getApplication())
        store.set(image, source.toString())
        val mover = ImageMover(
            documents,
            RecordingImageSource(),
            store,
            positionStore,
        )

        mover.move(listOf(image), source, dest)

        assertEquals(expected, store.get())
        assertEquals(null, positionStore.get(image))
        assertEquals(0.2f, positionStore.get(expected)!!.focalX)
        assertEquals(0.8f, positionStore.get(expected)!!.focalY)
    }

    @Test
    fun cancellation_recordsCompletedMoveAndSkipsRemainingImages() = runBlocking {
        val source = Uri.parse("content://com.src/tree/source")
        val dest = Uri.parse("content://com.src/tree/dest")
        val first = Uri.parse("content://com.src/tree/source/document/first")
        val second = Uri.parse("content://com.src/tree/source/document/second")
        val documents = FakeDocumentsGateway()
        val (mover, images) = mover(documents)
        val job = launch(start = CoroutineStart.LAZY) {
            documents.onMove = { cancel() }
            mover.move(listOf(first, second), source, dest)
        }

        job.join()

        assertTrue(job.isCancelled)
        assertEquals(listOf(first), documents.moveCalls)
        assertEquals(listOf(first), images.patches.single().removedFromSource)
    }

    @Test
    fun move_listsDestinationOnlyOncePerBatch() = runBlocking {
        val images = List(3) { Uri.parse("content://com.src/document/photo$it") }
        val documents = FakeDocumentsGateway()
        documents.metaByUri = images.associate { it.toString() to DocumentMeta("p.jpg", "image/jpeg") }
        val (mover, _) = mover(documents)

        mover.move(images, sourceFolder, destFolder)

        assertEquals(1, documents.childDisplayNamesCalls)
    }

    @Test
    fun move_batchedSourceMeta_avoidsPerImageMetaQueries() = runBlocking {
        val images = List(3) { Uri.parse("content://com.src/document/photo$it") }
        val documents = FakeDocumentsGateway()
        documents.childMetaByUri = images.associate {
            it.toString() to DocumentMeta("${it.lastPathSegment}.jpg", "image/jpeg")
        }
        val (mover, _) = mover(documents)

        val result = mover.move(images, sourceFolder, destFolder)

        assertEquals(0, documents.documentMetaCalls)
        assertEquals(listOf("photo0.jpg", "photo1.jpg", "photo2.jpg"), documents.createNames)
        assertEquals(3, result.movedCount)
    }

    @Test
    fun move_duplicateNamesWithinBatch_stillGetUniqueNames() = runBlocking {
        val first = Uri.parse("content://com.src/document/a")
        val second = Uri.parse("content://com.src/document/b")
        val documents = FakeDocumentsGateway()
        documents.childMetaByUri = mapOf(
            first.toString() to DocumentMeta("photo.jpg", "image/jpeg"),
            second.toString() to DocumentMeta("photo.jpg", "image/jpeg"),
        )
        val (mover, _) = mover(documents)

        mover.move(listOf(first, second), sourceFolder, destFolder)

        assertEquals(listOf("photo.jpg", "photo (1).jpg"), documents.createNames)
    }

    @Test
    fun move_destinationListingFails_reportsMissingWriteWithoutCrashing() = runBlocking {
        val documents = FakeDocumentsGateway()
        documents.childDisplayNamesThrows = SecurityException("no access")
        val (mover, _) = mover(documents)

        val result = mover.move(listOf(photo), sourceFolder, destFolder)

        assertEquals(MoveOutcome.FAILED, result.items.single().outcome)
        assertEquals(MoveFailReason.MISSING_WRITE, result.items.single().failReason)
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
