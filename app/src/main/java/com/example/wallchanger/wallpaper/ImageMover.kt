package com.example.wallchanger.wallpaper

import android.net.Uri
import android.provider.DocumentsContract
import com.example.wallchanger.data.WallpaperPositionStore
import com.example.wallchanger.data.uniqueDisplayName
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.isActive

enum class MoveOutcome { MOVED, FAILED, LEFTOVER_DUPLICATE }

enum class MoveFailReason {
    MISSING_WRITE,
    DEST_UNAVAILABLE,
    IO,
}

data class MoveItemResult(
    val sourceUri: Uri,
    val destUri: Uri?,
    val outcome: MoveOutcome,
    val message: String,
    val failReason: MoveFailReason? = null,
    val writeFolder: Uri? = null,
)

data class MoveBatchResult(val items: List<MoveItemResult>) {
    val movedCount: Int get() = items.count { it.outcome == MoveOutcome.MOVED }
    val failedCount: Int get() = items.count { it.outcome == MoveOutcome.FAILED }
    val leftoverCount: Int get() = items.count { it.outcome == MoveOutcome.LEFTOVER_DUPLICATE }
}

class ImageMover(
    private val documents: DocumentsGateway,
    private val imageSource: ImageSource,
    private val lastWallpaperStore: LastWallpaperStore,
    private val wallpaperPositionStore: WallpaperPositionStore? = null,
) {
    suspend fun move(
        images: List<Uri>,
        sourceFolder: Uri,
        destFolder: Uri,
    ): MoveBatchResult {
        val items = ArrayList<MoveItemResult>(images.size)
        // Both listings scan a whole folder, so they are read once per batch rather
        // than once per image. A null result means the listing failed; moveOne then
        // falls back to per-image reads so the failure still surfaces per item.
        val destNames = listOrNull { documents.childDisplayNames(destFolder).toMutableSet() }
        val sourceMeta = listOrNull { documents.childMeta(sourceFolder) }.orEmpty()
        for (image in images) {
            if (!coroutineContext.isActive) break
            items += moveOne(image, sourceFolder, destFolder, sourceMeta, destNames)
        }
        for (item in items) {
            val destUri = item.destUri ?: continue
            if (item.outcome == MoveOutcome.FAILED) continue
            if (lastWallpaperStore.get()?.toString() == item.sourceUri.toString()) {
                lastWallpaperStore.set(destUri, destFolder.toString())
            }
            if (item.outcome == MoveOutcome.MOVED) {
                wallpaperPositionStore?.migrate(
                    item.sourceUri,
                    canonicalDestinationUri(destUri, destFolder),
                    destFolder,
                )
            }
        }
        imageSource.rebuildCache(sourceFolder)
        imageSource.rebuildCache(destFolder)
        return MoveBatchResult(items)
    }

    private fun canonicalDestinationUri(destinationUri: Uri, destinationFolder: Uri): Uri =
        runCatching {
            DocumentsContract.buildDocumentUriUsingTree(
                destinationFolder,
                DocumentsContract.getDocumentId(destinationUri),
            )
        }.getOrDefault(destinationUri)

    private inline fun <T> listOrNull(block: () -> T): T? =
        try {
            block()
        } catch (_: Exception) {
            null
        }

    private fun moveOne(
        image: Uri,
        sourceFolder: Uri,
        destFolder: Uri,
        sourceMeta: Map<String, DocumentMeta>,
        destNames: MutableSet<String>?,
    ): MoveItemResult {
        return try {
            moveOneUnchecked(image, sourceFolder, destFolder, sourceMeta, destNames)
        } catch (e: SecurityException) {
            MoveItemResult(
                sourceUri = image,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = e.message ?: "Missing write access",
                failReason = MoveFailReason.MISSING_WRITE,
                writeFolder = sourceFolder,
            )
        } catch (e: Exception) {
            MoveItemResult(
                sourceUri = image,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = e.message ?: "Move failed",
                failReason = MoveFailReason.IO,
            )
        }
    }

    private fun moveOneUnchecked(
        image: Uri,
        sourceFolder: Uri,
        destFolder: Uri,
        sourceMeta: Map<String, DocumentMeta>,
        destNames: MutableSet<String>?,
    ): MoveItemResult {
        val meta = sourceMeta[image.toString()]
            ?: documents.documentMeta(image)
            ?: return MoveItemResult(
                sourceUri = image,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = "Could not read file",
                failReason = MoveFailReason.IO,
            )
        val taken = destNames ?: documents.childDisplayNames(destFolder)
        val chosen = uniqueDisplayName(meta.displayName, taken)
        // Reserved even when this item fails: burning a suffix is harmless, whereas
        // releasing a name the provider kept would let the next item collide.
        destNames?.add(chosen)
        val renameRequired = chosen != meta.displayName
        val sourceAuth = documents.authority(image)
        val destAuth = documents.authority(destFolder)
        val sameAuthority = sourceAuth != null && sourceAuth == destAuth
        var document = image
        if (sameAuthority) {
            if (renameRequired) {
                val renamed = documents.renameDocument(image, chosen)
                if (renamed != null) {
                    document = renamed
                }
            }
            val canMove = !renameRequired || document != image
            if (canMove) {
                val moved = documents.moveDocument(document, sourceFolder, destFolder)
                if (moved != null) {
                    return MoveItemResult(
                        sourceUri = image,
                        destUri = moved,
                        outcome = MoveOutcome.MOVED,
                        message = "Moved",
                    )
                }
                if (document != image) {
                    val restored = documents.renameDocument(document, meta.displayName)
                    document = restored ?: document
                }
            }
        }
        return copyDelete(document, destFolder, meta, chosen)
    }

    private fun copyDelete(
        image: Uri,
        destFolder: Uri,
        meta: DocumentMeta,
        chosen: String,
    ): MoveItemResult {
        val created = try {
            documents.createDocument(destFolder, meta.mimeType, chosen)
        } catch (_: SecurityException) {
            return MoveItemResult(
                sourceUri = image,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = "Missing write access",
                failReason = MoveFailReason.MISSING_WRITE,
                writeFolder = destFolder,
            )
        } ?: return MoveItemResult(
            sourceUri = image,
            destUri = null,
            outcome = MoveOutcome.FAILED,
            message = "Could not create file in destination",
            failReason = MoveFailReason.DEST_UNAVAILABLE,
        )
        val copied = try {
            documents.copyBytes(image, created)
        } catch (_: SecurityException) {
            documents.deleteDocument(created)
            return MoveItemResult(
                sourceUri = image,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = "Missing write access",
                failReason = MoveFailReason.MISSING_WRITE,
                writeFolder = destFolder,
            )
        }
        if (!copied) {
            documents.deleteDocument(created)
            return MoveItemResult(
                sourceUri = image,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = "Could not copy file",
                failReason = MoveFailReason.IO,
            )
        }
        val deleted = try {
            documents.deleteDocument(image)
        } catch (_: SecurityException) {
            return MoveItemResult(
                sourceUri = image,
                destUri = created,
                outcome = MoveOutcome.LEFTOVER_DUPLICATE,
                message = "Copied but source could not be deleted",
            )
        }
        if (!deleted) {
            return MoveItemResult(
                sourceUri = image,
                destUri = created,
                outcome = MoveOutcome.LEFTOVER_DUPLICATE,
                message = "Copied but source could not be deleted",
            )
        }
        return MoveItemResult(
            sourceUri = image,
            destUri = created,
            outcome = MoveOutcome.MOVED,
            message = "Moved",
        )
    }
}
