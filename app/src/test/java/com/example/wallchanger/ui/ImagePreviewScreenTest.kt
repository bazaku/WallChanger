package com.example.wallchanger.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ImagePreviewScreenTest {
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
    fun updateDraggedSelection_selectsUri() {
        val uri = "image-1"

        assertEquals(setOf(uri), updateDraggedSelection(emptySet(), uri, select = true))
    }

    @Test
    fun updateDraggedSelection_deselectsUri() {
        val uri = "image-1"

        assertEquals(emptySet<String>(), updateDraggedSelection(setOf(uri), uri, select = false))
    }
}
