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
    fun visibleFoldersOmitsPendingRemovals() {
        val folders = listOf(folder("uri-a", "Alpha"), folder("uri-b", "Beta"))

        assertEquals(
            listOf("Beta"),
            visibleFolders(folders, setOf("uri-a")).map { it.displayName },
        )
    }

    private fun folder(uri: String, displayName: String) =
        WatchedFolder(uri = uri, displayName = displayName)
}
