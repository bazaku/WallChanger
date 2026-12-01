package com.bazaku.wallchanger.wallpaper

import android.net.Uri
import android.provider.DocumentsContract
import com.bazaku.wallchanger.data.WallpaperPositionStore
import com.bazaku.wallchanger.data.uniqueDisplayName
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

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
    val remainingSourceUri: Uri? = null,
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
        val sourceMeta = listOrNull { documents.childMeta(sourceFolder) }
            .orEmpty()
            .toMutableMap()
        for (image in images) {
            if (!coroutineContext.isActive) break
            items += moveOne(image, sourceFolder, destFolder, sourceMeta, destNames)
        }
        if (items.isNotEmpty()) withContext(NonCancellable) {
            for (item in items) {
                if (item.outcome == MoveOutcome.FAILED) {
                    val remainingSourceUri = item.remainingSourceUri ?: continue
                    if (lastWallpaperStore.get()?.toString() == item.sourceUri.toString()) {
                        lastWallpaperStore.set(remainingSourceUri, sourceFolder.toString())
                    }
                    wallpaperPositionStore?.migrate(
                        item.sourceUri,
                        canonicalFolderDocumentUri(remainingSourceUri, sourceFolder),
                        sourceFolder,
                    )
                    continue
                }
                val destUri = item.destUri ?: continue
                if (lastWallpaperStore.get()?.toString() == item.sourceUri.toString()) {
                    lastWallpaperStore.set(canonicalFolderDocumentUri(destUri, destFolder), destFolder.toString())
                }
                if (item.outcome == MoveOutcome.MOVED) {
                    wallpaperPositionStore?.migrate(
                        item.sourceUri,
                        canonicalFolderDocumentUri(destUri, destFolder),
                        destFolder,
                    )
                } else if (item.remainingSourceUri != null) {
                    wallpaperPositionStore?.migrate(
                        item.sourceUri,
                        canonicalFolderDocumentUri(item.remainingSourceUri, sourceFolder),
                        sourceFolder,
                    )
                }
            }
            val sourceUriReplacements = items.filter {
                it.remainingSourceUri != null && it.remainingSourceUri != it.sourceUri
            }
            imageSource.applyMovedUris(
                sourceFolder = sourceFolder,
                destFolder = destFolder,
                removedFromSource = items
                    .filter { it.outcome == MoveOutcome.MOVED }
                    .map(MoveItemResult::sourceUri) + sourceUriReplacements.map(MoveItemResult::sourceUri),
                addedToSource = sourceUriReplacements.mapNotNull { item ->
                    item.remainingSourceUri?.let { uri ->
                        ImageEntry(
                            uri = canonicalFolderDocumentUri(uri, sourceFolder),
                            modifiedAtMs = sourceMeta[item.sourceUri.toString()]?.modifiedAtMs,
                        )
                    }
                },
                addedToDest = items
                    .filter {
                        it.outcome == MoveOutcome.MOVED ||
                            it.outcome == MoveOutcome.LEFTOVER_DUPLICATE
                    }
                    .mapNotNull { item ->
                        val destUri = item.destUri ?: return@mapNotNull null
                        ImageEntry(
                            uri = canonicalFolderDocumentUri(destUri, destFolder),
                            modifiedAtMs = sourceMeta[item.sourceUri.toString()]?.modifiedAtMs,
                        )
                    },
            )
        }
        return MoveBatchResult(items)
    }

    private fun canonicalFolderDocumentUri(documentUri: Uri, folderUri: Uri): Uri =
        runCatching {
            DocumentsContract.buildDocumentUriUsingTree(
                folderUri,
                DocumentsContract.getDocumentId(documentUri),
            )
        }.getOrDefault(documentUri)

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
        sourceMeta: MutableMap<String, DocumentMeta>,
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
        sourceMeta: MutableMap<String, DocumentMeta>,
        destNames: MutableSet<String>?,
    ): MoveItemResult {
        val meta = sourceMeta[image.toString()]
            ?: documents.documentMeta(image)?.also { sourceMeta[image.toString()] = it }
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
                val moved = try {
                    documents.moveDocument(document, sourceFolder, destFolder)
                } catch (e: SecurityException) {
                    return MoveItemResult(
                        sourceUri = image,
                        destUri = null,
                        outcome = MoveOutcome.FAILED,
                        message = e.message ?: "Missing write access",
                        failReason = MoveFailReason.MISSING_WRITE,
                        writeFolder = sourceFolder,
                        remainingSourceUri = document.takeIf { it != image },
                    )
                } catch (e: Exception) {
                    return MoveItemResult(
                        sourceUri = image,
                        destUri = null,
                        outcome = MoveOutcome.FAILED,
                        message = e.message ?: "Move failed",
                        failReason = MoveFailReason.IO,
                        remainingSourceUri = document.takeIf { it != image },
                    )
                }
                if (moved != null) {
                    return MoveItemResult(
                        sourceUri = image,
                        destUri = moved,
                        outcome = MoveOutcome.MOVED,
                        message = "Moved",
                    )
                }
                if (document != image) {
                    val restored = try {
                        documents.renameDocument(document, meta.displayName)
                    } catch (e: SecurityException) {
                        return MoveItemResult(
                            sourceUri = image,
                            destUri = null,
                            outcome = MoveOutcome.FAILED,
                            message = e.message ?: "Missing write access",
                            failReason = MoveFailReason.MISSING_WRITE,
                            writeFolder = sourceFolder,
                            remainingSourceUri = document,
                        )
                    } catch (e: Exception) {
                        return MoveItemResult(
                            sourceUri = image,
                            destUri = null,
                            outcome = MoveOutcome.FAILED,
                            message = e.message ?: "Move failed",
                            failReason = MoveFailReason.IO,
                            remainingSourceUri = document,
                        )
                    }
                    document = restored ?: document
                }
            }
        }
        return copyDelete(image, document, destFolder, meta, chosen)
    }

    private fun copyDelete(
        sourceUri: Uri,
        image: Uri,
        destFolder: Uri,
        meta: DocumentMeta,
        chosen: String,
    ): MoveItemResult {
        val created = try {
            documents.createDocument(destFolder, meta.mimeType, chosen)
        } catch (_: SecurityException) {
            return MoveItemResult(
                sourceUri = sourceUri,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = "Missing write access",
                failReason = MoveFailReason.MISSING_WRITE,
                writeFolder = destFolder,
                remainingSourceUri = image.takeIf { it != sourceUri },
            )
        } ?: return MoveItemResult(
            sourceUri = sourceUri,
            destUri = null,
            outcome = MoveOutcome.FAILED,
            message = "Could not create file in destination",
            failReason = MoveFailReason.DEST_UNAVAILABLE,
            remainingSourceUri = image.takeIf { it != sourceUri },
        )
        val copied = try {
            documents.copyBytes(image, created)
        } catch (_: SecurityException) {
            documents.deleteDocument(created)
            return MoveItemResult(
                sourceUri = sourceUri,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = "Missing write access",
                failReason = MoveFailReason.MISSING_WRITE,
                writeFolder = destFolder,
                remainingSourceUri = image.takeIf { it != sourceUri },
            )
        }
        if (!copied) {
            documents.deleteDocument(created)
            return MoveItemResult(
                sourceUri = sourceUri,
                destUri = null,
                outcome = MoveOutcome.FAILED,
                message = "Could not copy file",
                failReason = MoveFailReason.IO,
                remainingSourceUri = image.takeIf { it != sourceUri },
            )
        }
        val deleted = try {
            documents.deleteDocument(image)
        } catch (_: SecurityException) {
            return MoveItemResult(
                sourceUri = sourceUri,
                destUri = created,
                outcome = MoveOutcome.LEFTOVER_DUPLICATE,
                message = "Copied but source could not be deleted",
                remainingSourceUri = image.takeIf { it != sourceUri },
            )
        }
        if (!deleted) {
            return MoveItemResult(
                sourceUri = sourceUri,
                destUri = created,
                outcome = MoveOutcome.LEFTOVER_DUPLICATE,
                message = "Copied but source could not be deleted",
                remainingSourceUri = image.takeIf { it != sourceUri },
            )
        }
        return MoveItemResult(
            sourceUri = sourceUri,
            destUri = created,
            outcome = MoveOutcome.MOVED,
            message = "Moved",
        )
    }
}
