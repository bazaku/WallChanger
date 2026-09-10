package com.example.wallchanger.ui

import androidx.compose.ui.BiasAlignment
import com.example.wallchanger.data.WatchedFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderRowTest {
    @Test
    fun folderRowImageAlignment_positionsCropAt25PercentFromTop() {
        assertEquals(
            BiasAlignment(0f, -0.5f),
            folderRowImageAlignment(),
        )
    }

    @Test
    fun folderRowTitle_includesImageCount() {
        assertEquals(
            "Vacation (${formatImageCount(99)})",
            folderRowTitle(WatchedFolder(uri = "a", displayName = "Vacation"), 99),
        )
    }

    @Test
    fun formatImageCount_usesGroupingSeparators() {
        assertEquals("1,234", formatImageCount(1234, java.util.Locale.US))
    }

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

    @Test
    fun isCurrentWallpaperFolder_matchesStoredFolderUri() {
        assertEquals(
            true,
            isCurrentWallpaperFolder("content://folders/a", "content://folders/a"),
        )
        assertEquals(
            false,
            isCurrentWallpaperFolder("content://folders/a", "content://folders/b"),
        )
        assertEquals(false, isCurrentWallpaperFolder("content://folders/a", null))
    }
}
