package com.bazaku.wallchanger.ui

import com.bazaku.wallchanger.data.WatchedFolder
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class FolderListScreenTest {
    @Test
    fun visibleFoldersSortsByDisplayName() {
        val folders = listOf(folder("uri-b", "Beta"), folder("uri-a", "Alpha"))

        assertEquals(
            listOf("Alpha", "Beta"),
            visibleFolders(folders, emptySet()).map { it.displayName },
        )
    }

    @Test
    fun visibleFoldersMovesEmptyFoldersToBottom() {
        val folders = listOf(folder("uri-empty", "Alpha"), folder("uri-full", "Beta"))

        assertEquals(
            listOf("Beta", "Alpha"),
            visibleFolders(folders, emptySet(), setOf("uri-empty")).map { it.displayName },
        )
    }

    @Test
    fun visibleFoldersOmitsPendingRemovals() {
        val folders = listOf(folder("uri-a", "Alpha"), folder("uri-b", "Beta"))

        assertEquals(
            listOf("Beta"),
            visibleFolders(folders, setOf("uri-a")).map { it.displayName },
        )
    }

    @Test
    fun isTopLevelFolderRoute_onlyMatchesListRoute() {
        assertEquals(true, isTopLevelFolderRoute("list"))
        assertEquals(false, isTopLevelFolderRoute("preview"))
        assertEquals(false, isTopLevelFolderRoute(null))
    }

    @Test
    fun folderListSummary_formatsFolderAndImageCounts() {
        assertEquals(
            "10 folders, 1,234 images",
            folderListSummary(10, 1234, Locale.US),
        )
    }

    private fun folder(uri: String, displayName: String) =
        WatchedFolder(uri = uri, displayName = displayName)
}
