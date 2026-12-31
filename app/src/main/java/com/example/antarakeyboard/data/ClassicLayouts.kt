package com.example.antarakeyboard.data

import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyShape
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.RowConfig
import com.example.antarakeyboard.model.addLongPress

/**
 * Classic phone keyboard layouts: [KeyShape.CLASSIC_NUMBERS] is **Classic-1** (Samsung-like, no
 * side buttons), [KeyShape.CLASSIC] is **Classic-2** (iPhone-like, side buttons): full-width rows
 * of rounded keys with different widths (wide space, 1.5-wide Shift / ⌫ / Enter …). Both have
 * `?` (`!` on swipe up) next to the space and emoji on 123's swipe up. Both alphabets start with
 * a number row that the main app switch shows or hides (Classic-1 on, Classic-2 off by default).
 * Every row of a symbols page has as many keys as the alphabet's row in its place, and every page
 * has the alphabet's rows: with and without the number row a shape has its own pages ([pagesId]).
 * Every page has `?` (`!` on swipe up) left of the space and `.` (`,`) right of it; emoji is on the
 * swipe up of 123 / abc. The space is [SPACE_PIECES] keys: next to each other they are drawn as one
 * ([mergedKeys]).
 *
 * Their layouts, side buttons and numeric pages are stored under their own layout id
 * ([layoutId]), next to the 3 / 4 / 5 row layouts of the other shapes.
 */
object ClassicLayouts {

    /** Layout ids of the classic shapes (the other shapes use their row count 3 / 4 / 5). */
    const val LAYOUT_CLASSIC = 40
    const val LAYOUT_CLASSIC_NUMBERS = 50

    /** Width of a full row in key units (one letter key = 1). */
    const val ROW_UNITS = 10f

    /** Narrowest space key (units) when a row is full. */
    private const val MIN_SPACE_UNITS = 2f

    /** Width of a side button in a classic row (units); it is only an icon, so narrow. */
    const val SIDE_BUTTON_UNITS = 1f

    /** Storage id of a layout: the row count, or the classic shape's own id. */
    fun layoutId(shape: KeyShape, rowCount: Int): Int = when (shape) {
        KeyShape.CLASSIC -> LAYOUT_CLASSIC
        KeyShape.CLASSIC_NUMBERS -> LAYOUT_CLASSIC_NUMBERS
        else -> rowCount
    }

    /**
     * Pages ids of a classic shape's numeric layout and symbols pages in its other number-row
     * setting: Classic-2 with its number row, Classic-1 without (in their default setting the
     * pages keep the layout id).
     */
    const val PAGES_CLASSIC_NUMBER_ROW = 41
    const val PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW = 51

    /** A classic layout id or pages id. */
    fun isClassic(layoutId: Int): Boolean = layoutId == LAYOUT_CLASSIC || layoutId == LAYOUT_CLASSIC_NUMBERS ||
        layoutId == PAGES_CLASSIC_NUMBER_ROW || layoutId == PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW

    /**
     * Id the numeric layout and the symbols pages of [layoutId] are stored under: a classic shape
     * has its own pages with and without the number row ([numberRow]), each as tall as the
     * alphabet then; the other shapes keep the layout id.
     */
    fun pagesId(layoutId: Int, numberRow: Boolean): Int = when (layoutId) {
        LAYOUT_CLASSIC -> if (numberRow) PAGES_CLASSIC_NUMBER_ROW else LAYOUT_CLASSIC
        LAYOUT_CLASSIC_NUMBERS -> if (numberRow) LAYOUT_CLASSIC_NUMBERS else PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW
        else -> layoutId
    }

    /** The layout id a [pagesId] belongs to (its letters, side buttons …). */
    fun layoutIdOfPages(pagesId: Int): Int = when (pagesId) {
        PAGES_CLASSIC_NUMBER_ROW -> LAYOUT_CLASSIC
        PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW -> LAYOUT_CLASSIC_NUMBERS
        else -> pagesId
    }

    /** Every pages id of [layoutId]: both number-row settings of a classic shape. */
    fun pagesIds(layoutId: Int): List<Int> =
        listOf(pagesId(layoutId, numberRow = true), pagesId(layoutId, numberRow = false)).distinct()

    /** Pages of [pagesId] show the number row: they have as many rows as the alphabet with it. */
    fun hasNumberRow(pagesId: Int): Boolean =
        pagesId == PAGES_CLASSIC_NUMBER_ROW || pagesId == LAYOUT_CLASSIC_NUMBERS

    /** Rows of a classic alphabet, its number row included. */
    const val ALPHABET_ROWS = 5

    /** Space keys of a classic page; each can be moved on its own. */
    const val SPACE_PIECES = 4

    /**
     * Width of every key of a row in units. Space keys share what is left of [rowUnits]
     * (at least [MIN_SPACE_UNITS] together); every other key has a fixed width by its label.
     * [sideUnits] is taken by side buttons. The keyboard passes the labels of the default
     * layout's keys in the same places ([slotLabels]), so a width belongs to the place.
     */
    fun keyWidths(
        shape: KeyShape,
        labels: List<String>,
        sideUnits: Float = 0f,
        rowUnits: Float = ROW_UNITS
    ): List<Float> {
        val fixed = labels.map { if (it == " ") 0f else fixedWidth(shape, it) }
        val spaces = labels.count { it == " " }
        if (spaces == 0) return fixed
        val space = maxOf(MIN_SPACE_UNITS, rowUnits - sideUnits - fixed.sum()) / spaces
        return labels.mapIndexed { i, label -> if (label == " ") space else fixed[i] }
    }

    /**
     * Widths follow the place, not the key: each key is as wide as the key the default layout
     * ([slots]) has in its place, so swapping two keys swaps only what they type and every row
     * keeps its shape. A space moved among the letters is one letter wide, the letter in the
     * space's place stretches. A row with another key count than the default's keeps its own
     * labels.
     */
    fun slotLabels(rows: List<List<String>>, slots: KeyboardConfig?): List<List<String>> =
        rows.mapIndexed { i, row ->
            slots?.rows?.getOrNull(i)?.keys?.map { it.label }?.takeIf { it.size == row.size } ?: row
        }

    /**
     * The keys a row draws: space keys next to each other become one wide space key. Returns the
     * index of each drawn key's first key and its width (the widths of the keys it covers).
     */
    fun mergedKeys(labels: List<String>, widths: List<Float>): List<Pair<Int, Float>> {
        val drawn = mutableListOf<Pair<Int, Float>>()
        labels.indices.forEach { i ->
            if (labels[i] == " " && i > 0 && labels[i - 1] == " ") {
                val (first, width) = drawn.removeAt(drawn.lastIndex)
                drawn.add(first to width + widths[i])
            } else {
                drawn.add(i to widths[i])
            }
        }
        return drawn
    }

    /** One row to lay out: its key labels and the units its side buttons take. */
    data class RowSpec(val labels: List<String>, val sideUnits: Float = 0f)

    /**
     * Widths of all rows of a keyboard, plus the keyboard width in units (at least [ROW_UNITS]):
     * the widest row decides it (e.g. ten letters plus two side buttons = 12), and the space key
     * of every row stretches so that row reaches from edge to edge too.
     */
    fun layoutWidths(shape: KeyShape, rows: List<RowSpec>): Pair<Float, List<List<Float>>> {
        val units = maxOf(
            ROW_UNITS,
            rows.maxOfOrNull { keyWidths(shape, it.labels, it.sideUnits).sum() + it.sideUnits } ?: 0f
        )
        return units to rows.map { keyWidths(shape, it.labels, it.sideUnits, units) }
    }

    private fun fixedWidth(shape: KeyShape, label: String): Float = when (label) {
        "⇧", "⌫" -> 1.5f
        "↵" -> if (shape == KeyShape.CLASSIC) 2f else 1.5f
        "123", "abc", "ABC" -> if (shape == KeyShape.CLASSIC) 1.25f else 1.5f
        // In Shift's place; Classic-2 has Shift on a side button beside it, so one key wide
        KeyMarkers.PAGE_1, KeyMarkers.PAGE_2 -> if (shape == KeyShape.CLASSIC) 1f else 1.5f
        "😊" -> if (shape == KeyShape.CLASSIC) 1.25f else 1f
        else -> 1f
    }

    /**
     * Key height that keeps every page as tall as the alphabet: [rows] rows of keys with [gapPx]
     * between them fill the height of [alphabetRows] rows of [keyHeightPx] (a numeric page with
     * more rows gets shorter keys, one with fewer rows taller keys).
     */
    fun pageKeyHeight(keyHeightPx: Int, gapPx: Int, alphabetRows: Int, rows: Int): Int {
        if (rows <= 0 || alphabetRows <= 0 || rows == alphabetRows) return keyHeightPx
        val total = alphabetRows * keyHeightPx + (alphabetRows - 1) * gapPx
        return ((total - (rows - 1) * gapPx).toFloat() / rows).toInt().coerceAtLeast(1)
    }

    /* ───────── SIDE BUTTONS ───────── */

    /** Number of side button slots: two per letter row on [KeyShape.CLASSIC] (Classic-2), none on Classic-1. */
    fun sideSlotCount(layoutId: Int): Int = if (layoutId == LAYOUT_CLASSIC) 6 else 0

    /**
     * Shown row of a side button slot: slots 0/1 sit on the first letter row, 2/3 on the second,
     * 4/5 on the third (even = left); [rowOffset] is 1 when a number row is shown above them.
     */
    fun sideSlotRow(index: Int, rowOffset: Int = 0): Int = index / 2 + rowOffset

    /**
     * Row offset of the side buttons on a page of [rows] rows: a page as tall as the alphabet with
     * its number row ([ALPHABET_ROWS]) has a number row on top, the buttons sit beside the rows under it.
     */
    fun sideSlotRowOffset(rows: Int): Int = if (rows >= ALPHABET_ROWS) 1 else 0

    /**
     * Rows that have side button places: two per row ([sideSlotCount]), from [rowOffset] on. They
     * always keep room for both buttons, set or not, so no key changes its size when a side button
     * is added or removed.
     */
    fun sideButtonRows(layoutId: Int, rowOffset: Int): IntRange {
        val rows = sideSlotCount(layoutId) / 2
        return if (rows == 0) IntRange.EMPTY else rowOffset until rowOffset + rows
    }

    /* ───────── DEFAULT LAYOUTS ───────── */

    private fun row(vararg labels: String) =
        RowConfig(labels.map { KeyConfig(it) }.toMutableList())

    private fun numberRow() = row("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    /** Factory long press of `.` and `?`. */
    private fun KeyboardConfig.addClassicSymbolLongPress() = apply {
        PERIOD_LONG_PRESS.forEach { addLongPress(".", it) }
        listOf("!", "(", ")", "{", "}", "[", "]").forEach { addLongPress("?", it) }
    }

    /** Long press of `.` in the classic layouts. */
    val PERIOD_LONG_PRESS = listOf("?", "!", "\"", ",", ":", ";")

    /** A bottom row: [left] keys, the space pieces, [right] keys. */
    private fun bottomRow(left: List<String>, right: List<String>) =
        row(*(left + List(SPACE_PIECES) { " " } + right).toTypedArray())

    /** The bottom row of every symbols page: like the alphabet's, abc in place of 123. */
    private fun pagesBottomRow() = bottomRow(listOf("abc", "?"), listOf(".", "↵"))

    /** Both alphabets: `?` (`!` on swipe up) next to the space, emoji on a swipe up of 123. */
    private fun alphabet() = KeyboardConfig(
        rows = mutableListOf(
            numberRow(),
            row("q", "w", "e", "r", "t", "z", "u", "i", "o", "p"),
            row("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            row("⇧", "y", "x", "c", "v", "b", "n", "m", "⌫"),
            bottomRow(listOf("123", "?"), listOf(".", "↵"))
        )
    ).addClassicSymbolLongPress()

    private fun page(vararg rows: RowConfig) = KeyboardConfig(rows = rows.toMutableList()).addClassicSymbolLongPress()

    /*
     * The symbols pages have the alphabet's shape: as many keys per row as the alphabet's row in
     * the same place (Classic-2: Shift and ⌫ are side buttons, so its 1/2 row holds 7 keys like
     * y … m), and as many rows as the alphabet shows. What does not fit is on the next page.
     * `,` and `!` are on the swipe up of `.` and `?`, emoji on abc's.
     */

    /** Classic-2 numeric layout without the number row (iPhone-like). */
    private fun numericClassic() = page(
        numberRow(),
        row("-", "/", ":", ";", "(", ")", "€", "&", "@"),
        row(KeyMarkers.PAGE_1, "_", "'", "\"", "+", "%", "*", "⌫"),
        pagesBottomRow()
    )

    /** Classic-2 second symbols page without the number row. */
    private fun symbolsClassic() = page(
        row("[", "]", "{", "}", "#", "^", "`", "=", "<", ">"),
        row("\\", "|", "~", "$", "£", "¥", "°", "•", "§"),
        row(KeyMarkers.PAGE_2, "„", "“", "«", "»", "–", "…", "⌫"),
        pagesBottomRow()
    )

    /** Classic-2 with the number row: one row more on every page (digits on top of page 2). */
    private fun numericClassicNumberRow() = page(
        numberRow(),
        row("×", "÷", "±", "√", "½", "²", "³", "©", "®", "™"),
        row("-", "/", ":", ";", "(", ")", "€", "&", "@"),
        row(KeyMarkers.PAGE_1, "_", "'", "\"", "+", "%", "*", "⌫"),
        pagesBottomRow()
    )

    private fun symbolsClassicNumberRow() = page(
        numberRow(),
        row("[", "]", "{", "}", "#", "^", "`", "=", "<", ">"),
        row("\\", "|", "~", "$", "£", "¥", "°", "•", "§"),
        row(KeyMarkers.PAGE_2, "„", "“", "«", "»", "–", "…", "⌫"),
        pagesBottomRow()
    )

    /** Classic-1 numeric layout with the number row (Samsung-like). */
    private fun numericClassicNumbers() = page(
        numberRow(),
        row("+", "×", "÷", "=", "/", "_", "<", ">", "[", "]"),
        row("!", "@", "#", "€", "%", "&", "*", "(", ")"),
        row(KeyMarkers.PAGE_1, "-", "'", "\"", ":", ";", ",", "$", "⌫"),
        pagesBottomRow()
    )

    /** Classic-1 second symbols page with the number row (digits on top like the first page). */
    private fun symbolsClassicNumbers() = page(
        numberRow(),
        row("`", "~", "\\", "|", "{", "}", "£", "¥", "¢", "°"),
        row("^", "•", "…", "§", "©", "±", "²", "³", "½"),
        row(KeyMarkers.PAGE_2, "„", "“", "«", "»", "–", "¿", "¡", "⌫"),
        pagesBottomRow()
    )

    /*
     * Classic-1 without the number row: the same symbols on pages one row shorter, so the row
     * under the digits gets a page of its own (2/3) with symbols the other pages don't have.
     */
    private fun numericClassicNumbersNoNumberRow() = page(
        numberRow(),
        row("!", "@", "#", "€", "%", "&", "*", "(", ")"),
        row(KeyMarkers.PAGE_1, "-", "'", "\"", ":", ";", ",", "$", "⌫"),
        pagesBottomRow()
    )

    private fun symbolsClassicNumbersNoNumberRow() = listOf(
        page(
            row("+", "×", "÷", "=", "/", "_", "<", ">", "[", "]"),
            row("≠", "≈", "≤", "≥", "√", "∞", "‰", "¼", "¾"),
            row(KeyMarkers.PAGE_2, "‘", "’", "”", "—", "®", "™", "✓", "⌫"),
            pagesBottomRow()
        ),
        page(
            row("`", "~", "\\", "|", "{", "}", "£", "¥", "¢", "°"),
            row("^", "•", "…", "§", "©", "±", "²", "³", "½"),
            row(KeyMarkers.PAGE_2, "„", "“", "«", "»", "–", "¿", "¡", "⌫"),
            pagesBottomRow()
        )
    )

    /** Default alphabet layout of both classic shapes (a fresh copy). */
    fun defaultAlphabet(): KeyboardConfig = alphabet()

    /** Default numeric layout (first symbols page) of a classic pages id ([pagesId]; a fresh copy). */
    fun defaultNumeric(pagesId: Int): KeyboardConfig = when (pagesId) {
        PAGES_CLASSIC_NUMBER_ROW -> numericClassicNumberRow()
        LAYOUT_CLASSIC_NUMBERS -> numericClassicNumbers()
        PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW -> numericClassicNumbersNoNumberRow()
        else -> numericClassic()
    }

    /** Default further symbols pages (2/N …) of a classic pages id (fresh copies). */
    fun defaultSymbolPages(pagesId: Int): List<KeyboardConfig> = when (pagesId) {
        PAGES_CLASSIC_NUMBER_ROW -> listOf(symbolsClassicNumberRow())
        LAYOUT_CLASSIC_NUMBERS -> listOf(symbolsClassicNumbers())
        PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW -> symbolsClassicNumbersNoNumberRow()
        else -> listOf(symbolsClassic())
    }

    /* ───────── STORED LAYOUTS ───────── */

    /**
     * A stored classic alphabet brought up to date (applied whenever one is loaded, also from a
     * saved layout or a settings backup; changes nothing once done):
     * - Classic-2 alphabets stored before it had a number row get the default one on top;
     * - `?` takes the place of the old 😊 key (emoji moved to 123's swipe up, [withQuestionMark]);
     * - the one space key becomes [SPACE_PIECES] pieces ([withSpacePieces]).
     * The layout is changed in place and returned.
     */
    fun normalizeAlphabet(layoutId: Int, layout: KeyboardConfig): KeyboardConfig {
        if (layoutId == LAYOUT_CLASSIC && layout.rows.size == ALPHABET_ROWS - 1) {
            layout.rows.add(0, numberRow())
        }
        withQuestionMark(layout)
        return withSpacePieces(layout)
    }

    /**
     * A page stored when it had a 😊 key (emoji is on the swipe up of 123 / abc now): `?` takes
     * the place of the 😊 key, wherever it was moved, unless the page has a `?` already. Changed
     * in place and returned.
     */
    fun withQuestionMark(layout: KeyboardConfig): KeyboardConfig {
        val keys = layout.rows.flatMap { it.keys }
        val emoji = keys.firstOrNull { it.label == "😊" }
        if (emoji != null && keys.none { it.label == "?" }) {
            emoji.label = "?"
            emoji.longPressBindings = mutableListOf()
        }
        return layout
    }

    /**
     * A page stored with one space key gets the other [SPACE_PIECES] - 1 pieces: in the old
     * default's space place (the bottom row of five keys, third key) right after the key that is
     * there now, so a space moved among the letters stays one piece and the bottom row keeps the
     * default's key count; otherwise right after the space. Changed in place and returned.
     */
    fun withSpacePieces(layout: KeyboardConfig): KeyboardConfig {
        val spaces = layout.rows.flatMap { it.keys }.filter { it.label == " " }
        if (spaces.size != 1) return layout
        val bottom = layout.rows.lastOrNull()?.keys ?: return layout
        val (row, at) = if (bottom.size == OLD_BOTTOM_KEYS) {
            bottom to OLD_SPACE_INDEX + 1
        } else {
            val row = layout.rows.first { r -> r.keys.any { it === spaces[0] } }.keys
            row to row.indexOfFirst { it === spaces[0] } + 1
        }
        repeat(SPACE_PIECES - 1) { row.add(at, KeyConfig(" ")) }
        return layout
    }

    /** The bottom row before the space had pieces: `123 😊 space . ↵`. */
    private const val OLD_BOTTOM_KEYS = 5
    private const val OLD_SPACE_INDEX = 2

    /** The rows a classic alphabet shows: its number row ([numberRow] false) is left out. */
    fun visibleAlphabet(layout: KeyboardConfig, numberRow: Boolean): KeyboardConfig {
        if (!numberRow && layout.rows.size > 1) layout.rows.removeAt(0)
        return layout
    }
}
