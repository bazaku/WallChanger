package com.example.wallchanger.ui

import com.example.wallchanger.data.WatchedFolder
import org.junit.Assert.assertEquals
import org.junit.Test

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

    private fun folder(uri: String, displayName: String) =
        WatchedFolder(uri = uri, displayName = displayName)
}
