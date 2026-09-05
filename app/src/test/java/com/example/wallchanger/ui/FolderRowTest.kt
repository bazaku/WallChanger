package com.example.wallchanger.ui

import com.example.wallchanger.data.WatchedFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderRowTest {
    @Test
    fun folderWeightLabel_hiddenWhenDefault() {
        assertNull(folderWeightLabel(WatchedFolder(uri = "a", displayName = "A", weight = 1)))
    }

    @Test
    fun folderWeightLabel_shownWhenGreaterThanOne() {
        assertEquals(
            "Weight 3",
            folderWeightLabel(WatchedFolder(uri = "a", displayName = "A", weight = 3)),
        )
    }
}
