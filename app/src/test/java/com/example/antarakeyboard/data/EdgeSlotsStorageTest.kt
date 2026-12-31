package com.example.antarakeyboard.data

import com.example.antarakeyboard.model.EdgeActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeSlotsStorageTest {

    @Test
    fun slotCountFollowsRowCount() {
        assertEquals(3, EdgeSlotsStorage.defaultSlots(3).size)
        assertEquals(4, EdgeSlotsStorage.defaultSlots(4).size)
        assertEquals(6, EdgeSlotsStorage.defaultSlots(5).size)
    }

    @Test
    fun unknownRowCountFallsBackToFiveRows() {
        assertEquals(6, EdgeSlotsStorage.defaultSlots(7).size)
    }

    @Test
    fun defaultsContainShiftAndBackspaceOnce() {
        listOf(3, 4, 5).forEach { rows ->
            val types = EdgeSlotsStorage.defaultSlots(rows).map { it.type }
            assertEquals(1, types.count { it == EdgeActionType.SHIFT })
            assertEquals(1, types.count { it == EdgeActionType.BACKSPACE })
        }
    }

    @Test
    fun indicesAreSequential() {
        listOf(3, 4, 5).forEach { rows ->
            val slots = EdgeSlotsStorage.defaultSlots(rows)
            assertTrue(slots.map { it.index } == slots.indices.toList())
        }
    }

    @Test
    fun shapesOfOneRowCountShareTheirSideButtons() {
        // Classic-2 has the 5-row places (left and right beside 3 rows) and shares that set
        assertEquals(EdgeSlotsStorage.keyForRowCount(5), EdgeSlotsStorage.keyForRowCount(ClassicLayouts.LAYOUT_CLASSIC))
        // ... but until it is changed Classic-2 keeps Shift and ⌫ beside its third row
        val classic = EdgeSlotsStorage.defaultSlots(ClassicLayouts.LAYOUT_CLASSIC)
        assertEquals(EdgeActionType.SHIFT, classic[4].type)
        assertEquals(EdgeActionType.BACKSPACE, classic[5].type)
        assertEquals(EdgeSlotsStorage.defaultSlots(5).map { it.side }, classic.map { it.side })
        assertEquals(6, EdgeSlotsStorage.slotCountForRowCount(ClassicLayouts.LAYOUT_CLASSIC))
        // Classic-1 has none and never touches the 5-row set
        assertEquals(0, EdgeSlotsStorage.slotCountForRowCount(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS))
        assertTrue(EdgeSlotsStorage.keyForRowCount(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS) != EdgeSlotsStorage.keyForRowCount(5))
    }
}
