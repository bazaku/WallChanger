package com.example.wallchanger.wallpaper

import kotlin.random.Random
import org.junit.Assert.assertEquals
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

    @Test
    fun pickWeighted_emptyList_returnsNull() {
        val result = pickWeighted(emptyList<String>(), Random(0)) { 1 }

        assertNull(result)
    }

    @Test
    fun pickWeighted_equalWeights_picksByDraw() {
        val items = listOf("a", "b")

        val result = pickWeighted(items, Random(0)) { 1 }

        assertTrue(result in items)
    }

    @Test
    fun pickWeighted_higherWeight_isChosenWhenDrawLandsInItsRange() {
        data class Item(val name: String, val weight: Int)
        val light = Item("light", 1)
        val heavy = Item("heavy", 2)

        // total = 3; ticket 1 is in heavy's range [1, 3)
        val result = pickWeighted(listOf(light, heavy), FixedRandom(1)) { it.weight }

        assertEquals("heavy", result?.name)
    }

    @Test
    fun pickWeighted_treatsNonPositiveWeightAsOne() {
        val items = listOf("only")

        val result = pickWeighted(items, Random(0)) { 0 }

        assertEquals("only", result)
    }
}

private class FixedRandom(private val value: Int) : Random() {
    override fun nextBits(bitCount: Int): Int = 0
    override fun nextInt(until: Int): Int = value
}
