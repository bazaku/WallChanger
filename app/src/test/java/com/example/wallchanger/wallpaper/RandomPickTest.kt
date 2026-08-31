package com.example.wallchanger.wallpaper

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomPickTest {
    @Test
    fun pickRandom_emptyList_returnsNull() {
        val result = pickRandom(emptyList<String>())

        assertNull(result)
    }

    @Test
    fun pickRandom_singleItem_returnsThatItem() {
        val result = pickRandom(listOf("only"))

        assertTrue(result == "only")
    }

    @Test
    fun pickRandom_multipleItems_returnsMember() {
        val items = listOf("a", "b", "c")

        val result = pickRandom(items)

        assertTrue(result in items)
    }
}
