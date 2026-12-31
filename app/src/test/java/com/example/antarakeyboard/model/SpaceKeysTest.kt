package com.example.antarakeyboard.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceKeysTest {

    @Test
    fun spacesNextToEachOtherAreOneKey() {
        assertEquals(
            listOf(0..0, 1..2, 3..3, 4..6),
            SpaceKeys.runs(listOf("b", " ", " ", "n", " ", " ", " "))
        )
    }

    @Test
    fun spacesApartStaySeparateKeys() {
        assertEquals(
            listOf(0..0, 1..1, 2..2, 3..3, 4..4, 5..5),
            SpaceKeys.runs(listOf(".", " ", "f", "h", " ", "?"))
        )
        assertEquals(emptyList<IntRange>(), SpaceKeys.runs(emptyList()))
    }

    @Test
    fun mergedSpaceCarriesBothMarkers() {
        val cfg = KeyboardConfig(
            rows = mutableListOf(RowConfig(mutableListOf(KeyConfig("b"), KeyConfig(" "), KeyConfig(" "))))
        ).ensureSpaceMarkers()
        val key = SpaceKeys.merged(cfg.rows[0].keys.subList(1, 3))
        assertEquals(" ", key.label)
        assertTrue(key.isSpaceLeftMarked())
        assertTrue(key.isSpaceRightMarked())
    }

    @Test
    fun singleKeyIsKeptAsIs() {
        val key = KeyConfig("a", mutableListOf("á"))
        assertSame(key, SpaceKeys.merged(listOf(key)))
    }
}
