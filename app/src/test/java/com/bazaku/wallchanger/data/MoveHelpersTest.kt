package com.bazaku.wallchanger.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MoveHelpersTest {
    @Test
    fun uniqueDisplayName_returnsRequestedWhenFree() {
        assertEquals("photo.jpg", uniqueDisplayName("photo.jpg", setOf("other.png")))
    }

    @Test
    fun uniqueDisplayName_appendsIncrementOnCollision() {
        assertEquals(
            "photo (1).jpg",
            uniqueDisplayName("photo.jpg", setOf("photo.jpg")),
        )
        assertEquals(
            "photo (2).jpg",
            uniqueDisplayName("photo.jpg", setOf("photo.jpg", "photo (1).jpg")),
        )
    }

    @Test
    fun moveDestinations_excludesSource_includesDisabled_sortedByName() {
        val source = WatchedFolder("content://src", "Src", enabled = true)
        val disabled = WatchedFolder("content://z", "Zed", enabled = false)
        val other = WatchedFolder("content://a", "Alpha", enabled = true)
        val dest = moveDestinations(listOf(source, disabled, other), source.uri)
        assertEquals(listOf("Alpha", "Zed"), dest.map { it.displayName })
        assertFalse(dest.any { it.uri == source.uri })
        assertTrue(dest.any { !it.enabled })
    }

    @Test
    fun treeDocumentIdsMatch_sameDocumentId_true() {
        val a = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        val b = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        assertTrue(treeDocumentIdsMatch(a, b))
    }

    @Test
    fun treeDocumentIdsMatch_sameIdFromDifferentProvider_false() {
        val expected = Uri.parse("content://provider-a/tree/photos")
        val picked = Uri.parse("content://provider-b/tree/photos")
        assertFalse(treeDocumentIdsMatch(expected, picked))
    }

    @Test
    fun treeDocumentIdsMatch_differentDocumentId_false() {
        val a = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APics")
        val b = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AOther")
        assertFalse(treeDocumentIdsMatch(a, b))
    }

    @Test
    fun regrantPrompt_includesDisplayName() {
        assertEquals(
            "WallChanger needs write access to Pics. Re-select that folder.",
            regrantPrompt("Pics"),
        )
    }

    @Test
    fun regrantActionLabel_includesDisplayName() {
        assertEquals("Re-select Pics", regrantActionLabel("Pics"))
    }

    @Test
    fun moveResultMessage_formatsCounts() {
        assertEquals("Moved 3 images", moveResultMessage(moved = 3, failed = 0, leftover = 0))
        assertEquals("Moved 2 of 3. 1 failed.", moveResultMessage(moved = 2, failed = 1, leftover = 0))
        assertEquals(
            "Moved 1 of 2. 1 is in both folders.",
            moveResultMessage(moved = 1, failed = 0, leftover = 1),
        )
    }
}
