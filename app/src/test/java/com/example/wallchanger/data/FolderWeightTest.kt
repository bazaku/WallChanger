package com.example.wallchanger.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderWeightTest {
    @Test
    fun clampFolderWeight_keepsValueInRange() {
        assertEquals(1, clampFolderWeight(0))
        assertEquals(1, clampFolderWeight(1))
        assertEquals(50, clampFolderWeight(50))
        assertEquals(99, clampFolderWeight(99))
        assertEquals(99, clampFolderWeight(100))
    }
}
