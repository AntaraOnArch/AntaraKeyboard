package com.example.antarakeyboard.data

import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.RowConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NumericPagesTest {

    private val ids = listOf(3, 4, 5, ClassicLayouts.LAYOUT_CLASSIC, ClassicLayouts.LAYOUT_CLASSIC_NUMBERS)

    private fun labels(layout: KeyboardConfig) = layout.rows.map { row -> row.keys.map { it.label } }

    private fun layout(vararg rows: List<String>) =
        KeyboardConfig(rows.map { row -> RowConfig(row.map { KeyConfig(it) }.toMutableList()) }.toMutableList())

    private fun upToDate(id: Int, stored: KeyboardConfig) =
        NumericPages.upgradeNumeric(id, stored) { KeyboardPrefs.defaultNumericLayoutForRowCount(id) }

    @Test
    fun everyNumericPageOpensTheSecondOne() {
        ids.forEach { id ->
            val numeric = labels(KeyboardPrefs.defaultNumericLayoutForRowCount(id)).flatten()
            assertEquals("$id", 1, numeric.count { it == KeyMarkers.PAGE_1 })
            NumericPages.PROTECTED_NUMERIC.filter { it != "ABC" }.forEach { assertTrue("$id $it", it in numeric) }
            val symbols = KeyboardPrefs.defaultSymbolsLayoutForRowCount(id)
            NumericPages.PROTECTED_SYMBOLS.filter { it != "ABC" }.forEach {
                assertEquals("$id $it", 1, labels(symbols).flatten().count { k -> k == it })
            }
        }
    }

    @Test
    fun secondPageHasTheShapeOfTheFirst() {
        // The other shapes: the same keys per row, 2/2 where 1/2 is, spaces, abc and Enter in place
        listOf(3, 4, 5).forEach { id ->
            val numeric = labels(KeyboardPrefs.defaultNumericLayoutForRowCount(id))
            val symbols = labels(KeyboardPrefs.defaultSymbolsLayoutForRowCount(id))
            assertEquals("$id", numeric.map { it.size }, symbols.map { it.size })
            numeric.forEachIndexed { r, row ->
                row.forEachIndexed { c, label ->
                    val other = symbols[r][c]
                    when (label) {
                        KeyMarkers.PAGE_1 -> assertEquals(KeyMarkers.PAGE_2, other)
                        " ", "abc", "↵" -> assertEquals("$id $r/$c", label, other)
                        else -> assertTrue("$id $r/$c $other", other !in setOf(" ", "abc", "↵", KeyMarkers.PAGE_2))
                    }
                }
            }
            // Symbols only, none of them already on the first page
            val first = numeric.flatten().toSet()
            val repeated = symbols.flatten().filter { it in first && it !in setOf(" ", "abc", "↵") }
            assertTrue("$id $repeated", repeated.isEmpty())
        }
    }

    @Test
    fun theOldDefaultBecomesTheNewOne() {
        val old5 = layout(
            listOf("~", "1", "2", "3", "4", "<"),
            listOf("€", "+", "5", "6", "7", "(", ")"),
            listOf(".", " ", "8", "9", " ", "?"),
            listOf(">", "-", "_", "0", "*", "/", "!"),
            listOf("&", "%", "@", "#", "abc", "↵")
        )
        assertEquals(labels(KeyboardPrefs.defaultNumericLayoutForRowCount(5)), labels(upToDate(5, old5)))
        val oldClassic1 = layout(
            (1..9).map { it.toString() } + "0",
            listOf("+", "×", "÷", "=", "/", "_", "<", ">", "[", "]"),
            listOf("!", "@", "#", "€", "%", "^", "&", "*", "(", ")"),
            listOf("-", "'", "\"", ":", ";", "$", "?", "~", "⌫"),
            listOf("abc", "😊", " ", ".", "↵")
        )
        val id = ClassicLayouts.LAYOUT_CLASSIC_NUMBERS
        assertEquals(labels(KeyboardPrefs.defaultNumericLayoutForRowCount(id)), labels(upToDate(id, oldClassic1)))
        // Classic-2 before its rows had the alphabet's key counts, with Shift or with 1/2
        listOf("⇧", KeyMarkers.PAGE_1).forEach { switch ->
            val oldClassic2 = layout(
                (1..9).map { it.toString() } + "0",
                listOf("-", "/", ":", ";", "(", ")", "€", "&", "@", "\""),
                listOf(switch, ".", "?", "*", "+", "'", "#", "%", "⌫"),
                listOf("abc", "😊", " ", "_", "↵")
            )
            val classic2 = ClassicLayouts.LAYOUT_CLASSIC
            assertEquals(labels(KeyboardPrefs.defaultNumericLayoutForRowCount(classic2)), labels(upToDate(classic2, oldClassic2)))
        }
    }

    @Test
    fun aChangedLayoutGetsThePageSwitchInPlaceOfAnotherKey() {
        // The old Shift key; a classic layout also gets its space pieces
        val classic2 = layout(listOf("⇧", "1", "+"), listOf("abc", " ", "↵"))
        assertEquals(
            listOf(listOf(KeyMarkers.PAGE_1, "1", "+"), listOf("abc", " ", " ", " ", " ", "↵")),
            labels(upToDate(ClassicLayouts.LAYOUT_CLASSIC, classic2))
        )
        // ~ is on the second page now
        val withTilde = layout(listOf("1", "~", "+"), listOf("abc", "↵"))
        assertEquals(listOf(listOf("1", KeyMarkers.PAGE_1, "+"), listOf("abc", "↵")), labels(upToDate(4, withTilde)))
        // An empty slot, else the first symbol of the last row; protected keys never go
        val empty = layout(listOf("1", "", "+"), listOf("abc", "↵")).apply {
            rows[0].keys[1].longPressBindings = mutableListOf(KeyMarkers.USER_EMPTY)
        }
        assertEquals(KeyMarkers.PAGE_1, upToDate(4, empty).rows[0].keys[1].label)
        val full = layout(listOf("1", "+"), listOf("abc", "2", "%", "↵"))
        assertEquals(listOf("abc", "2", KeyMarkers.PAGE_1, "↵"), labels(upToDate(4, full))[1])
        // Already up to date: untouched
        val current = KeyboardPrefs.defaultNumericLayoutForRowCount(3)
        assertSame(current, upToDate(3, current))
    }

    @Test
    fun thePageSwitchShowsWhereItIs() {
        assertEquals("1/2", NumericPages.pageLabel(0, 2))
        assertEquals("3/5", NumericPages.pageLabel(2, 5))
        assertTrue(KeyMarkers.isPageLabel("12/20"))
        assertTrue(!KeyMarkers.isPageLabel("1/a") && !KeyMarkers.isPageLabel("/"))
    }

    @Test
    fun aPageTallerThanTheAlphabetIsShownAsSeveral() {
        val classic1 = ClassicLayouts.LAYOUT_CLASSIC_NUMBERS
        val numeric = labels(ClassicLayouts.defaultNumeric(classic1))
        val symbols = labels(ClassicLayouts.defaultSymbols(classic1))
        // Number row on: as they are
        assertEquals(listOf(listOf(0, 1, 2, 3, 4)), NumericPages.visibleRows(numeric, 5, first = true))
        // Number row off: digits and the last two rows on both, the row under the digits moves on
        assertEquals(listOf(listOf(0, 2, 3, 4), listOf(0, 1, 3, 4)), NumericPages.visibleRows(numeric, 4, first = true))
        // A further page leaves out its number row instead
        assertEquals(listOf(listOf(1, 2, 3, 4)), NumericPages.visibleRows(symbols, 4, first = false))
        // ... unless its top row is no number row
        val changed = symbols.toMutableList().apply { this[0] = listOf("1", "@") }
        assertEquals(listOf(listOf(0, 2, 3, 4), listOf(0, 1, 3, 4)), NumericPages.visibleRows(changed, 4, first = false))
        // Every shown page of Classic-1 is as tall as its alphabet; one key per place
        listOf(numeric to true, symbols to false).forEach { (page, first) ->
            NumericPages.visibleRows(page, 4, first).forEach { rows -> assertEquals(4, rows.size) }
        }
        // Not taller: untouched (the other shapes)
        assertEquals(listOf(listOf(0, 1)), NumericPages.visibleRows(listOf(listOf("1"), listOf("abc")), Int.MAX_VALUE, first = true))
    }

    @Test
    fun aNewPageKeepsTheControlsAndBringsNewSymbols() {
        val template = layout(
            listOf("[", "]", "{"),
            listOf(KeyMarkers.PAGE_2, "„", "⌫"),
            listOf("abc", " ", " ", ".", "↵")
        )
        val page = NumericPages.newPage(template, used = setOf("€", "$", "."), pool = listOf("€", "$", "£", "¥", "¢", "£"))
        assertEquals(
            listOf(
                listOf("£", "¥", "¢"),
                listOf(KeyMarkers.PAGE_2, "", "⌫"),
                listOf("abc", " ", " ", ".", "↵")
            ),
            labels(page)
        )
        // Places left over are empty slots
        assertTrue(page.rows[1].keys[1].longPressBindings.contains(KeyMarkers.USER_EMPTY))
        // A number row on top stays (it hides with the alphabet's number row)
        val withDigits = layout(listOf("1", "2"), listOf("[", KeyMarkers.PAGE_2), listOf("abc", " ", "↵"))
        assertEquals(
            listOf(listOf("1", "2"), listOf("£", KeyMarkers.PAGE_2), listOf("abc", " ", "↵")),
            labels(NumericPages.newPage(withDigits, emptySet(), listOf("£")))
        )
    }
}
