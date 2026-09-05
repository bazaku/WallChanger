package com.example.wallchanger.wallpaper

import android.net.Uri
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
) {
    suspend fun move(
        images: List<Uri>,
        sourceFolder: Uri,
        destFolder: Uri,
    ): MoveBatchResult {
        val items = ArrayList<MoveItemResult>(images.size)
        for (image in images) {
            if (!coroutineContext.isActive) break
            items += moveOne(image, sourceFolder, destFolder)
        }
        imageSource.rebuildCache(sourceFolder)
        imageSource.rebuildCache(destFolder)
        for (item in items) {
            val destUri = item.destUri ?: continue
            if (item.outcome == MoveOutcome.FAILED) continue
            if (lastWallpaperStore.get()?.toString() == item.sourceUri.toString()) {
                lastWallpaperStore.set(destUri, destFolder.toString())
            }
        }
        return MoveBatchResult(items)
    }

    private fun moveOne(image: Uri, sourceFolder: Uri, destFolder: Uri): MoveItemResult {
        return try {
            moveOneUnchecked(image, sourceFolder, destFolder)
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

    private fun moveOneUnchecked(image: Uri, sourceFolder: Uri, destFolder: Uri): MoveItemResult {
        val meta = documents.documentMeta(image)
            ?: return MoveItemResult(
                sourceUri = image,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = "Could not read file",
                failReason = MoveFailReason.IO,
            )
        val chosen = uniqueDisplayName(meta.displayName, documents.childDisplayNames(destFolder))
        val renameRequired = chosen != meta.displayName
        val sourceAuth = documents.authority(image)
        val destAuth = documents.authority(destFolder)
        val sameAuthority = sourceAuth != null && sourceAuth == destAuth
        if (!renameRequired && sameAuthority) {
            val moved = documents.moveDocument(image, sourceFolder, destFolder)
            if (moved != null) {
                return MoveItemResult(
                    sourceUri = image,
                    destUri = moved,
                    outcome = MoveOutcome.MOVED,
                    message = "Moved",
                )
            }
        }
        return copyDelete(image, destFolder, meta, chosen)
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
