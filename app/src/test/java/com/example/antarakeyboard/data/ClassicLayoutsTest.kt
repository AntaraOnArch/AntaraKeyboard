package com.example.antarakeyboard.data

import com.example.antarakeyboard.model.EdgeActionType
import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyShape
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.RowConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicLayoutsTest {

    private val ids = listOf(ClassicLayouts.LAYOUT_CLASSIC, ClassicLayouts.LAYOUT_CLASSIC_NUMBERS)
    private val shapes = mapOf(
        ClassicLayouts.LAYOUT_CLASSIC to KeyShape.CLASSIC,
        ClassicLayouts.LAYOUT_CLASSIC_NUMBERS to KeyShape.CLASSIC_NUMBERS
    )
    private val alphabet = ('a'..'z').map { it.toString() }

    private fun labels(layout: KeyboardConfig) = layout.rows.map { row -> row.keys.map { it.label } }

    @Test
    fun layoutIdFollowsShape() {
        assertEquals(ClassicLayouts.LAYOUT_CLASSIC, ClassicLayouts.layoutId(KeyShape.CLASSIC, 3))
        assertEquals(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS, ClassicLayouts.layoutId(KeyShape.CLASSIC_NUMBERS, 5))
        assertEquals(4, ClassicLayouts.layoutId(KeyShape.HEX, 4))
        assertEquals(ClassicLayouts.ALPHABET_ROWS, ClassicLayouts.defaultAlphabet().rows.size)
    }

    /** Every pages id of both classic shapes: with and without the number row. */
    private val pagesIds = ids.flatMap { ClassicLayouts.pagesIds(it) }

    private fun pagesOf(pagesId: Int) =
        listOf(ClassicLayouts.defaultNumeric(pagesId)) + ClassicLayouts.defaultSymbolPages(pagesId)

    private fun shapeOf(pagesId: Int) = shapes.getValue(ClassicLayouts.layoutIdOfPages(pagesId))

    @Test
    fun defaultRowsFitOneRowWidth() {
        pagesIds.forEach { id ->
            (listOf(ClassicLayouts.defaultAlphabet()) + pagesOf(id)).forEach { layout ->
                labels(layout).forEach { row ->
                    val sum = ClassicLayouts.keyWidths(shapeOf(id), row).sum()
                    assertTrue("$id $row = $sum", sum <= ClassicLayouts.ROW_UNITS + 0.001f)
                    // A row with the space key fills the whole width
                    if (" " in row) assertEquals(ClassicLayouts.ROW_UNITS, sum, 0.001f)
                }
            }
        }
    }

    @Test
    fun everyShapeHasPagesWithAndWithoutTheNumberRow() {
        assertEquals(
            listOf(ClassicLayouts.PAGES_CLASSIC_NUMBER_ROW, ClassicLayouts.LAYOUT_CLASSIC),
            ClassicLayouts.pagesIds(ClassicLayouts.LAYOUT_CLASSIC)
        )
        assertEquals(
            listOf(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS, ClassicLayouts.PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW),
            ClassicLayouts.pagesIds(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS)
        )
        // The other shapes keep their row count, whatever the switch says
        assertEquals(4, ClassicLayouts.pagesId(4, numberRow = true))
        assertEquals(listOf(5), ClassicLayouts.pagesIds(5))
        pagesIds.forEach { id ->
            assertEquals(id, ClassicLayouts.pagesId(ClassicLayouts.layoutIdOfPages(id), ClassicLayouts.hasNumberRow(id)))
            assertTrue("$id", ClassicLayouts.isClassic(id))
            // Every page as tall as the alphabet it is shown with
            val rows = if (ClassicLayouts.hasNumberRow(id)) ClassicLayouts.ALPHABET_ROWS else ClassicLayouts.ALPHABET_ROWS - 1
            pagesOf(id).forEach { assertEquals("$id ${labels(it)}", rows, it.rows.size) }
        }
    }

    @Test
    fun everyPageHasQuestionMarkAndPeriodNextToTheSpace() {
        val space = List(ClassicLayouts.SPACE_PIECES) { " " }
        assertEquals(listOf("123", "?") + space + listOf(".", "↵"), labels(ClassicLayouts.defaultAlphabet()).last())
        pagesIds.forEach { id ->
            pagesOf(id).forEach { page ->
                assertEquals("$id", listOf("abc", "?") + space + listOf(".", "↵"), labels(page).last())
                // Emoji is on abc's swipe up, no page has a 😊 key
                assertTrue("$id", labels(page).flatten().none { it == "😊" })
            }
        }
    }

    @Test
    fun aPageSetHasEverySymbolOnce() {
        // The controls, ? and . (every bottom row) and the digits (every top row) aside
        val shared = setOf("?", ".", " ", "↵", "⌫", "abc", KeyMarkers.PAGE_1, KeyMarkers.PAGE_2) + (0..9).map { it.toString() }
        pagesIds.forEach { id ->
            val symbols = pagesOf(id).flatMap { labels(it).flatten() }.filter { it !in shared }
            assertEquals("$id ${symbols.groupBy { it }.filter { it.value.size > 1 }.keys}", symbols.size, symbols.toSet().size)
        }
    }

    @Test
    fun nothingIsLostWithTheOtherNumberRowSetting() {
        fun symbols(id: Int) = pagesOf(id).flatMap { labels(it).flatten() }.toSet()
        // Classic-1 without its number row has every symbol it has with it (and more on 2/3) …
        val classic1 = symbols(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS)
        val classic1NoRow = symbols(ClassicLayouts.PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW)
        assertTrue("${classic1 - classic1NoRow}", classic1NoRow.containsAll(classic1))
        assertEquals(3, pagesOf(ClassicLayouts.PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW).size)
        // … and Classic-2 with its number row every one it has without it
        val classic2 = symbols(ClassicLayouts.LAYOUT_CLASSIC)
        val classic2Row = symbols(ClassicLayouts.PAGES_CLASSIC_NUMBER_ROW)
        assertTrue("${classic2 - classic2Row}", classic2Row.containsAll(classic2))
    }

    @Test
    fun spaceTakesWhatIsLeftButNeverLessThanTwo() {
        val widths = ClassicLayouts.keyWidths(KeyShape.CLASSIC, listOf("123", "😊", " ", ".", "↵"))
        assertEquals(listOf(1.25f, 1.25f, 4.5f, 1f, 2f), widths)
        val crowded = ClassicLayouts.keyWidths(KeyShape.CLASSIC, List(10) { "a" } + " ")
        assertEquals(2f, crowded.last(), 0.001f)
        // Side buttons take their room from the space
        val withSides = ClassicLayouts.keyWidths(KeyShape.CLASSIC, listOf("123", " ", "↵"), sideUnits = 3f)
        assertEquals(10f - 3f - 1.25f - 2f, withSides[1], 0.001f)
    }

    @Test
    fun spaceStretchesEveryRowToTheWidestRow() {
        // Ten letters with a side button on both ends make the keyboard 12 units wide
        val (units, widths) = ClassicLayouts.layoutWidths(
            KeyShape.CLASSIC,
            listOf(
                ClassicLayouts.RowSpec(List(10) { "a" }, sideUnits = 2f),
                ClassicLayouts.RowSpec(listOf("123", "😊", " ", ".", "↵"))
            )
        )
        assertEquals(12f, units, 0.001f)
        assertEquals(10f, widths[0].sum(), 0.001f)
        assertEquals(12f, widths[1].sum(), 0.001f)
        // Without side buttons the keyboard stays 10 units wide
        assertEquals(10f, ClassicLayouts.layoutWidths(KeyShape.CLASSIC, listOf(ClassicLayouts.RowSpec(List(10) { "a" }))).first, 0.001f)
    }

    @Test
    fun alphabetHasEveryLetterAndTheSpecialKeys() {
        val keys = labels(ClassicLayouts.defaultAlphabet()).flatten()
        assertEquals(alphabet, keys.filter { it.length == 1 && it[0] in 'a'..'z' }.sorted())
        listOf("⇧", "⌫", "123", " ", ".", "↵").forEach { assertTrue(it, it in keys) }
        // It starts with the number row (shown or hidden by the main app switch)
        assertEquals((1..9).map { it.toString() } + "0", labels(ClassicLayouts.defaultAlphabet()).first())
        // ? next to the space (emoji on 123's swipe up), the space in four pieces
        assertEquals(
            listOf("123", "?") + List(ClassicLayouts.SPACE_PIECES) { " " } + listOf(".", "↵"),
            labels(ClassicLayouts.defaultAlphabet()).last()
        )
    }

    @Test
    fun symbolsPagesHaveTheAlphabetsShape() {
        // As many keys per row as the alphabet's row in the same place (Classic-2: Shift and ⌫
        // are side buttons there, so they take no place in the rows)
        val sideLabels = mapOf(ClassicLayouts.LAYOUT_CLASSIC to setOf("⇧", "⌫"), ClassicLayouts.LAYOUT_CLASSIC_NUMBERS to emptySet())
        pagesIds.forEach { id ->
            val side = sideLabels.getValue(ClassicLayouts.layoutIdOfPages(id))
            fun shape(layout: KeyboardConfig) = labels(layout).map { row -> row.count { it !in side } }
            val alphabet = ClassicLayouts.visibleAlphabet(ClassicLayouts.defaultAlphabet(), ClassicLayouts.hasNumberRow(id))
            pagesOf(id).forEach { page -> assertEquals("$id ${labels(page)}", shape(alphabet), shape(page)) }
        }
    }

    @Test
    fun numericPagesHaveTheProtectedKeysOnce() {
        val protected = listOf("abc", "↵", KeyMarkers.PAGE_1) + (0..9).map { it.toString() }
        pagesIds.forEach { id ->
            val numeric = labels(ClassicLayouts.defaultNumeric(id))
            val keys = numeric.flatten()
            protected.forEach { assertEquals("$id $it", 1, keys.count { k -> k == it }) }
            // ⌫ is a key (Classic-1 has no side buttons); the digits are on top
            assertTrue("⌫" in keys)
            assertEquals((1..9).map { it.toString() } + "0", numeric.first())
            // The page switch starts the row with ⌫ (Shift's place), the same row on every page
            val switchRow = numeric.indexOfFirst { "⌫" in it }
            assertEquals(KeyMarkers.PAGE_1, numeric[switchRow][0])
            ClassicLayouts.defaultSymbolPages(id).forEach { page ->
                val symbols = labels(page).flatten()
                listOf("abc", "↵", KeyMarkers.PAGE_2, "⌫").forEach { assertEquals("$id $it", 1, symbols.count { k -> k == it }) }
                assertEquals(KeyMarkers.PAGE_2, labels(page)[switchRow][0])
                // Every further page brings symbols the numeric layout doesn't have
                val new = symbols.filter { it.length == 1 && !it[0].isDigit() && it != " " && it !in keys }
                assertTrue("$id $new", new.size >= 20)
            }
        }
    }

    @Test
    fun periodCarriesItsFactoryLongPress() {
        val period = ClassicLayouts.defaultAlphabet().rows.flatMap { it.keys }.first { it.label == "." }
        assertEquals(ClassicLayouts.PERIOD_LONG_PRESS, period.longPressBindings)
    }

    @Test
    fun aSwappedKeyTakesTheWidthOfItsNewPlace() {
        // A space piece swapped with v: the piece is one letter wide, v takes the piece's width
        val layout = ClassicLayouts.defaultAlphabet()
        val rows = labels(layout).map { it.toMutableList() }
        val (r1, c1) = 3 to rows[3].indexOf("v")
        val (r2, c2) = 4 to rows[4].indexOf(" ")
        rows[r1][c1] = " "
        rows[r2][c2] = "v"
        val places = ClassicLayouts.slotLabels(rows, layout)
        assertEquals(labels(layout), places)
        val (units, widths) = ClassicLayouts.layoutWidths(
            KeyShape.CLASSIC_NUMBERS, places.map { ClassicLayouts.RowSpec(it) }
        )
        // Nothing grows wider than a row, so the keys keep their size
        assertEquals(ClassicLayouts.ROW_UNITS, units, 0.001f)
        assertEquals(1f, widths[r1][c1], 0.001f)
        assertEquals(5f / ClassicLayouts.SPACE_PIECES, widths[r2][c2], 0.001f)
        // The other three pieces still make one space key
        val drawn = ClassicLayouts.mergedKeys(rows[r2], widths[r2])
        assertEquals(listOf(0 to 1.5f, 1 to 1f, 2 to 1.25f, 3 to 3.75f, 6 to 1f, 7 to 1.5f), drawn)
        // A row with another key count than the default keeps its own labels
        assertEquals(listOf("a", " "), ClassicLayouts.slotLabels(listOf(listOf("a", " ")), layout)[0])
        assertEquals(rows, ClassicLayouts.slotLabels(rows, null))
    }

    @Test
    fun everyPageIsAsTallAsTheAlphabet() {
        val keyH = 131
        val gap = 5
        fun height(rows: Int, h: Int) = rows * h + (rows - 1) * gap
        // Five numeric rows under a four-row alphabet get shorter keys, four under five taller ones
        listOf(4 to 5, 5 to 4, 4 to 4).forEach { (alphabet, rows) ->
            val h = ClassicLayouts.pageKeyHeight(keyH, gap, alphabet, rows)
            assertTrue("$alphabet/$rows", height(alphabet, keyH) - height(rows, h) in 0 until rows)
        }
        assertEquals(keyH, ClassicLayouts.pageKeyHeight(keyH, gap, 5, 5))
    }

    private fun layout(vararg rows: List<String>) = KeyboardConfig(
        rows.map { row -> RowConfig(row.map { KeyConfig(it) }.toMutableList()) }.toMutableList()
    )

    private val oldBottom = listOf("123", "😊", " ", ".", "↵")
    private val letterRows = listOf(
        listOf("q", "w", "e", "r", "t", "z", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("⇧", "y", "x", "c", "v", "b", "n", "m", "⌫")
    )

    @Test
    fun storedClassicAlphabetsAreBroughtUpToDate() {
        val default = labels(ClassicLayouts.defaultAlphabet())
        // Classic-2 as first stored: no number row, 😊 key, one space key
        val old = layout(*(letterRows + listOf(oldBottom)).toTypedArray())
        val updated = ClassicLayouts.normalizeAlphabet(ClassicLayouts.LAYOUT_CLASSIC, old)
        assertEquals(default, labels(updated))
        // Classic-1: ? in place of the old 😊 key, wherever it was moved
        val withEmoji = layout(*(listOf(default[0]) + letterRows + listOf(oldBottom)).toTypedArray()).apply {
            // 😊 swapped with q by the user
            rows[4].keys[1].label = "q"
            rows[1].keys[0].label = "😊"
        }
        val normalized = ClassicLayouts.normalizeAlphabet(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS, withEmoji)
        assertEquals("?", normalized.rows[1].keys[0].label)
        assertTrue(labels(normalized).flatten().none { it == "😊" })
        // Done once: an up-to-date layout stays as it is
        ids.forEach { id ->
            assertEquals(default, labels(ClassicLayouts.normalizeAlphabet(id, ClassicLayouts.defaultAlphabet())))
        }
        assertEquals(default, labels(ClassicLayouts.normalizeAlphabet(ClassicLayouts.LAYOUT_CLASSIC, updated)))
    }

    @Test
    fun theOneSpaceKeyBecomesFourPieces() {
        // In its old place: four pieces next to each other
        val bottom = ClassicLayouts.withSpacePieces(layout(oldBottom)).rows[0].keys.map { it.label }
        assertEquals(listOf("123", "😊", " ", " ", " ", " ", ".", "↵"), bottom)
        // Moved among the letters it stays one piece; the other three go to the space's old place
        val moved = ClassicLayouts.withSpacePieces(layout(listOf("c", " ", "b"), listOf("123", "?", "v", ".", "↵")))
        assertEquals(
            listOf(listOf("c", " ", "b"), listOf("123", "?", "v", " ", " ", " ", ".", "↵")),
            labels(moved)
        )
        // Another bottom row: next to the space; already in pieces: unchanged
        assertEquals(listOf(listOf("a", " ", " ", " ", " ", "b")), labels(ClassicLayouts.withSpacePieces(layout(listOf("a", " ", "b")))))
        val pieces = layout(listOf("a", " ", "b", " "))
        assertEquals(labels(pieces), labels(ClassicLayouts.withSpacePieces(pieces)))
    }

    @Test
    fun spacePiecesNextToEachOtherAreOneKey() {
        val labels = listOf("a", " ", " ", "b", " ", " ", " ")
        val widths = listOf(1f, 0.5f, 0.5f, 1f, 1f, 1f, 1f)
        assertEquals(listOf(0 to 1f, 1 to 1f, 3 to 1f, 4 to 3f), ClassicLayouts.mergedKeys(labels, widths))
        assertEquals(listOf(0 to 2f), ClassicLayouts.mergedKeys(listOf("a"), listOf(2f)))
    }

    @Test
    fun numberRowOffLeavesOutTheFirstAlphabetRow() {
        val shown = ClassicLayouts.visibleAlphabet(ClassicLayouts.defaultAlphabet(), numberRow = false)
        assertEquals(4, shown.rows.size)
        assertEquals("q", shown.rows[0].keys[0].label)
        assertEquals(5, ClassicLayouts.visibleAlphabet(ClassicLayouts.defaultAlphabet(), numberRow = true).rows.size)
    }

    @Test
    fun storedPagesGetTheQuestionMarkInPlaceOfTheEmojiKey() {
        val old = layout(listOf("1", "2"), listOf("abc", "😊", " ", ".", "↵"))
        assertEquals(listOf("abc", "?", " ", ".", "↵"), labels(ClassicLayouts.withQuestionMark(old)).last())
        // A page with its own ? keeps its 😊 key (it has no abc swipe up then)
        val withQuestionMark = layout(listOf("?", "2"), listOf("abc", "😊", " ", ".", "↵"))
        assertEquals(labels(withQuestionMark), labels(ClassicLayouts.withQuestionMark(withQuestionMark)))
    }

    @Test
    fun sideButtonPlacesAreAlwaysKept() {
        // Classic-2: the three rows under the number row hold two places each, Classic-1 none
        assertEquals(0..2, ClassicLayouts.sideButtonRows(ClassicLayouts.LAYOUT_CLASSIC, 0))
        assertEquals(1..3, ClassicLayouts.sideButtonRows(ClassicLayouts.LAYOUT_CLASSIC, 1))
        assertTrue(ClassicLayouts.sideButtonRows(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS, 1).isEmpty())
        assertEquals(1, ClassicLayouts.sideSlotRowOffset(ClassicLayouts.ALPHABET_ROWS))
        assertEquals(0, ClassicLayouts.sideSlotRowOffset(ClassicLayouts.ALPHABET_ROWS - 1))
        // The keys keep their size whatever the side buttons are: room for both on every such row
        listOf(true, false).forEach { numberRow ->
            val alphabet = ClassicLayouts.visibleAlphabet(ClassicLayouts.defaultAlphabet(), numberRow)
            val sideRows = ClassicLayouts.sideButtonRows(
                ClassicLayouts.LAYOUT_CLASSIC, ClassicLayouts.sideSlotRowOffset(alphabet.rows.size)
            )
            val (units, _) = ClassicLayouts.layoutWidths(KeyShape.CLASSIC, labels(alphabet).mapIndexed { i, row ->
                ClassicLayouts.RowSpec(row.filter { it != "⇧" && it != "⌫" }, if (i in sideRows) 2 * ClassicLayouts.SIDE_BUTTON_UNITS else 0f)
            })
            // Ten letters and two side button places
            assertEquals(12f, units, 0.001f)
        }
    }

    @Test
    fun sideButtonsOnlyOnTheClassicLayout() {
        val slots = EdgeSlotsStorage.defaultSlots(ClassicLayouts.LAYOUT_CLASSIC)
        assertEquals(6, slots.size)
        assertEquals(EdgeActionType.SHIFT, slots[4].type)
        assertEquals(EdgeActionType.BACKSPACE, slots[5].type)
        assertEquals(2, ClassicLayouts.sideSlotRow(4))
        // Below a shown number row
        assertEquals(3, ClassicLayouts.sideSlotRow(4, rowOffset = 1))
        assertEquals(0, EdgeSlotsStorage.slotCountForRowCount(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS))
        assertTrue(EdgeSlotsStorage.defaultSlots(ClassicLayouts.LAYOUT_CLASSIC_NUMBERS).isEmpty())
    }

    @Test
    fun presetsKeepEveryLetterAndSpecialKey() {
        val default = ClassicLayouts.defaultAlphabet()
        val specials = labels(default).flatten().filterNot { it.length == 1 && it[0] in 'a'..'z' }
        LayoutPresets.ALL.forEach { preset ->
            val keys = labels(LayoutPresets.apply(default, preset)).flatten()
            assertEquals(preset.name, alphabet, keys.filter { it.length == 1 && it[0] in 'a'..'z' }.sorted())
            assertEquals(preset.name, specials, keys.filterNot { it.length == 1 && it[0] in 'a'..'z' })
        }
    }
}
