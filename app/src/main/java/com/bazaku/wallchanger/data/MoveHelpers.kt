package com.bazaku.wallchanger.data

import android.net.Uri
import android.provider.DocumentsContract

fun uniqueDisplayName(requested: String, existing: Set<String>): String {
    if (requested !in existing) return requested
    val dot = requested.lastIndexOf('.')
    val base = if (dot > 0) requested.substring(0, dot) else requested
    val ext = if (dot > 0) requested.substring(dot) else ""
    var n = 1
    while (true) {
        val candidate = "$base ($n)$ext"
        if (candidate !in existing) return candidate
        n++
    }
}

fun moveDestinations(folders: List<WatchedFolder>, sourceFolderUri: String): List<WatchedFolder> =
    folders.filter { it.uri != sourceFolderUri }.sortedBy { it.displayName }

fun treeDocumentIdsMatch(expectedTree: Uri, pickedTree: Uri): Boolean =
    try {
        expectedTree.authority != null && expectedTree.authority == pickedTree.authority &&
            DocumentsContract.getTreeDocumentId(expectedTree) == DocumentsContract.getTreeDocumentId(pickedTree)
    } catch (_: Exception) {
        false
    }

fun moveResultMessage(moved: Int, failed: Int, leftover: Int): String {
    val total = moved + failed + leftover
    return when {
        failed == 0 && leftover == 0 -> "Moved $moved images"
        leftover > 0 && failed == 0 ->
            "Moved $moved of $total. $leftover is in both folders."
        leftover > 0 ->
            "Moved $moved of $total. $failed failed. $leftover is in both folders."
        else -> "Moved $moved of $total. $failed failed."
    }
}

internal fun regrantPrompt(displayName: String) =
    "WallChanger needs write access to $displayName. Re-select that folder."

internal fun regrantActionLabel(displayName: String) = "Re-select $displayName"
