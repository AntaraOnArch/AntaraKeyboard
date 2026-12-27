package com.example.antarakeyboard.data

import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.RowConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class GlobalLongPressStorageTest {

    private fun layout(vararg keys: Pair<String, List<String>>) = KeyboardConfig(
        rows = mutableListOf(RowConfig(keys.map { (label, binds) -> KeyConfig(label, binds.toMutableList()) }.toMutableList())),
        specialLeft = mutableListOf(),
        specialRight = mutableListOf()
    )

    private fun KeyboardConfig.binds(label: String) = rows.flatMap { it.keys }.first { it.label == label }.longPressBindings

    @Test
    fun staleSnapshotInStoredLayoutIsIgnored() {
        // Stored layout still has Czech á on a; the Croatian global binds have nothing there
        val stored = layout("a" to listOf("á"), "c" to listOf("č"), "." to emptyList())
        val factory = layout("a" to emptyList(), "c" to emptyList(), "." to listOf(",", ":"))
        val global = mapOf("c" to listOf("č", "ć"))

        val result = GlobalLongPressStorage.applyBindsToLayout(stored, global, factory)
        assertEquals(emptyList<String>(), result.binds("a"))
        assertEquals(listOf("č", "ć"), result.binds("c"))
        assertEquals("missing key gets the factory binds", listOf(",", ":"), result.binds("."))
    }

    @Test
    fun explicitlyClearedKeyStaysEmpty() {
        val factory = layout("." to listOf(",", ":"))
        val result = GlobalLongPressStorage.applyBindsToLayout(layout("." to emptyList()), mapOf("." to emptyList()), factory)
        assertEquals(emptyList<String>(), result.binds("."))
    }

    @Test
    fun markersOnBlankKeysAreKept() {
        val stored = layout(" " to listOf(KeyMarkers.SPACE_LEFT), "" to listOf(KeyMarkers.USER_EMPTY))
        val result = GlobalLongPressStorage.applyBindsToLayout(stored, mapOf("a" to listOf("á")), layout())
        assertEquals(listOf(KeyMarkers.SPACE_LEFT), result.binds(" "))
        assertEquals(listOf(KeyMarkers.USER_EMPTY), result.binds(""))
    }

    @Test
    fun extractKeepsEmptyKeysAndSkipsBlankLabels() {
        val extracted = GlobalLongPressStorage.extractBindsFromLayout(
            layout("a" to emptyList(), "c" to listOf("č"), " " to listOf(KeyMarkers.SPACE_LEFT))
        )
        assertEquals(mapOf("a" to emptyList(), "c" to listOf("č")), extracted)
    }

    @Test
    fun mergeDefaultsKeepsKeysTheUserCleared() {
        val merged = LongPressPresets.mergeDefaults(
            current = mapOf("." to emptyList(), "c" to listOf("č", "ć")),
            oldDefaults = mapOf("c" to listOf("č", "ć")),
            newDefaults = mapOf("a" to listOf("á"))
        )
        assertEquals(mapOf("." to emptyList(), "a" to listOf("á")), merged)
    }

    @Test
    fun theOldNumericBindsJoinTheLetters() {
        // ? had its own binds on the numeric layout: they join the letters' ones, nothing is lost
        val merged = GlobalLongPressStorage.mergeBinds(
            alphabet = mapOf("?" to listOf("!", "("), "c" to listOf("č"), "." to emptyList()),
            numeric = mapOf("?" to listOf("(", "¿"), "1" to listOf("¹"), "." to listOf("…"))
        )
        assertEquals(
            mapOf("?" to listOf("!", "(", "¿"), "c" to listOf("č"), "." to listOf("…"), "1" to listOf("¹")),
            merged
        )
    }

    @Test
    fun aLabelOnSeveralPagesGetsTheFactoryBindsOfTheFirstThatHasAny() {
        val factory = layout("." to emptyList(), "?" to listOf("!"), "." to listOf(",", ":"))
        val result = GlobalLongPressStorage.applyBindsToLayout(layout("." to emptyList()), emptyMap(), factory)
        assertEquals(listOf(",", ":"), result.binds("."))
    }

    @Test
    fun keysOnTheLettersAndTheSymbolsPagesHaveTheSameFactoryBinds() {
        listOf(3, 4, 5, ClassicLayouts.LAYOUT_CLASSIC, ClassicLayouts.LAYOUT_CLASSIC_NUMBERS).forEach { id ->
            val pages = listOf(
                LayoutStorage.defaultAlphabet(id),
                LayoutStorage.defaultNumeric(id),
                LayoutStorage.defaultSymbols(id)
            ).map { GlobalLongPressStorage.extractBindsFromLayout(it).filterValues { binds -> binds.isNotEmpty() } }
            pages.forEach { page ->
                pages.forEach { other ->
                    page.keys.intersect(other.keys).forEach { label -> assertEquals("$id $label", page[label], other[label]) }
                }
            }
        }
    }
}
