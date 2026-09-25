package com.bazaku.wallchanger.ui

import android.net.Uri
import com.bazaku.wallchanger.wallpaper.ImageEntry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ImageListScreenTest {
    @Test
    fun phoneAspectRatioUsesCurrentDisplayDimensions() {
        assertEquals(0.45f, phoneAspectRatio(screenWidthDp = 360, screenHeightDp = 800), 0.001f)
    }

    @Test
    fun moveActionEnabled_falseWhenEmpty() {
        assertEquals(false, moveActionEnabled(0))
    }

    @Test
    fun moveActionEnabled_trueWhenSelectionNonEmpty() {
        assertEquals(true, moveActionEnabled(2))
    }

    @Test
    fun confirmMoveTitle_includesCountAndDestName() {
        assertEquals("Move 3 images to Cats?", confirmMoveTitle(3, "Cats"))
    }

    @Test
    fun confirmDeleteTitle_usesCorrectSingularAndPlural() {
        assertEquals("Delete 1 image?", confirmDeleteTitle(1))
        assertEquals("Delete 3 images?", confirmDeleteTitle(3))
    }

    @Test
    fun deleteResultMessage_reportsPartialFailures() {
        assertEquals("Deleted 2 of 3. 1 failed.", deleteResultMessage(deleted = 2, failed = 1))
    }

    @Test
    fun updateDraggedSelection_selectsUri() {
        val uri = "image-1"

        assertEquals(setOf(uri), updateDraggedSelection(emptySet(), uri, select = true))
    }

    @Test
    fun updateDraggedSelection_deselectsUri() {
        val uri = "image-1"

        assertEquals(emptySet<String>(), updateDraggedSelection(setOf(uri), uri, select = false))
    }

    @Test
    fun updateDraggedSelection_keepsEarlierPageSelectionWhenSelectingLaterPageUri() {
        val firstPageUri = Uri.parse("content://images/page-1")
        val laterPageUri = Uri.parse("content://images/page-20")
        val selectedFromEarlierPage = updateDraggedSelection(
            emptySet(),
            firstPageUri,
            select = true,
        )

        assertEquals(
            setOf(firstPageUri, laterPageUri),
            updateDraggedSelection(selectedFromEarlierPage, laterPageUri, select = true),
        )
    }

    @Test
    fun sortImageEntries_newestFirst_putsUnknownDatesLast() {
        val entries = listOf(
            ImageEntry(Uri.parse("content://image/old"), 100L),
            ImageEntry(Uri.parse("content://image/unknown"), null),
            ImageEntry(Uri.parse("content://image/new"), 300L),
        )

        assertEquals(
            listOf("content://image/new", "content://image/old", "content://image/unknown"),
            sortImageEntries(entries, ImageSortOrder.NEWEST_FIRST).map { it.uri.toString() },
        )
    }

    @Test
    fun sortImageEntries_oldestFirst_putsUnknownDatesLast() {
        val entries = listOf(
            ImageEntry(Uri.parse("content://image/old"), 100L),
            ImageEntry(Uri.parse("content://image/unknown"), null),
            ImageEntry(Uri.parse("content://image/new"), 300L),
        )

        assertEquals(
            listOf("content://image/old", "content://image/new", "content://image/unknown"),
            sortImageEntries(entries, ImageSortOrder.OLDEST_FIRST).map { it.uri.toString() },
        )
    }

    @Test
    fun imageSortOrderToggled_switchesBetweenNewestAndOldest() {
        assertEquals(ImageSortOrder.OLDEST_FIRST, ImageSortOrder.NEWEST_FIRST.toggled())
        assertEquals(ImageSortOrder.NEWEST_FIRST, ImageSortOrder.OLDEST_FIRST.toggled())
    }
}
