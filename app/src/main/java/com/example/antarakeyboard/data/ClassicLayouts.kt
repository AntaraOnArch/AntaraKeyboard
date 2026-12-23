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
 * Every row of a symbols page has as many keys as the alphabet's row in its place.
 * The space is [SPACE_PIECES] keys: next to each other they are drawn as one ([mergedKeys]).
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

    fun isClassic(layoutId: Int): Boolean =
        layoutId == LAYOUT_CLASSIC || layoutId == LAYOUT_CLASSIC_NUMBERS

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

    /*
     * The symbols pages have the alphabet's shape: as many keys per row as the alphabet's row in
     * the same place (Classic-2: Shift and ⌫ are side buttons, so its 1/2 row holds 7 keys like
     * y … m). What does not fit is on the next page.
     */

    private val numericClassic: KeyboardConfig
        get() = KeyboardConfig(
            rows = mutableListOf(
                numberRow(),
                row("-", "/", ":", ";", "(", ")", "€", "&", "@"),
                // `,` and `!` are on the swipe up of `.` and `?`
                row(KeyMarkers.PAGE_1, ".", "?", "'", "\"", "+", "%", "⌫"),
                bottomRow(listOf("abc", "😊"), listOf("_", "↵"))
            )
        ).addClassicSymbolLongPress()

    private val numericClassicNumbers: KeyboardConfig
        get() = KeyboardConfig(
            rows = mutableListOf(
                numberRow(),
                row("+", "×", "÷", "=", "/", "_", "<", ">", "[", "]"),
                row("!", "@", "#", "€", "%", "&", "*", "(", ")"),
                row(KeyMarkers.PAGE_1, "-", "'", "\"", ":", ";", ",", "$", "⌫"),
                bottomRow(listOf("abc", "😊"), listOf(".", "↵"))
            )
        ).addClassicSymbolLongPress()

    /** Classic-2 second symbols page (iPhone-like, no number row). */
    private val symbolsClassic: KeyboardConfig
        get() = KeyboardConfig(
            rows = mutableListOf(
                row("[", "]", "{", "}", "#", "^", "*", "=", "<", ">"),
                row("\\", "|", "~", "$", "£", "¥", "°", "•", "§"),
                row(KeyMarkers.PAGE_2, "„", "“", "«", "»", "–", "…", "⌫"),
                bottomRow(listOf("abc", "😊"), listOf(".", "↵"))
            )
        ).addClassicSymbolLongPress()

    /** Classic-1 second symbols page (digits on top like the first page; hidden with the number row). */
    private val symbolsClassicNumbers: KeyboardConfig
        get() = KeyboardConfig(
            rows = mutableListOf(
                numberRow(),
                row("`", "~", "\\", "|", "{", "}", "£", "¥", "¢", "°"),
                row("^", "•", "…", "§", "©", "±", "²", "³", "½"),
                row(KeyMarkers.PAGE_2, "„", "“", "«", "»", "–", "¿", "¡", "⌫"),
                bottomRow(listOf("abc", "😊"), listOf(".", "↵"))
            )
        ).addClassicSymbolLongPress()

    /** Default alphabet layout of both classic shapes (a fresh copy). */
    fun defaultAlphabet(): KeyboardConfig = alphabet()

    /** Default numeric layout (first symbols page) of a classic layout id (a fresh copy). */
    fun defaultNumeric(layoutId: Int): KeyboardConfig =
        if (layoutId == LAYOUT_CLASSIC_NUMBERS) numericClassicNumbers else numericClassic

    /** Default second symbols page of a classic layout id (a fresh copy). */
    fun defaultSymbols(layoutId: Int): KeyboardConfig =
        if (layoutId == LAYOUT_CLASSIC_NUMBERS) symbolsClassicNumbers else symbolsClassic

    /* ───────── STORED LAYOUTS ───────── */

    /**
     * A stored classic alphabet brought up to date (applied whenever one is loaded, also from a
     * saved layout or a settings backup; changes nothing once done):
     * - Classic-2 alphabets stored before it had a number row get the default one on top;
     * - `?` takes the place of the old 😊 key (emoji moved to 123's swipe up);
     * - the one space key becomes [SPACE_PIECES] pieces ([withSpacePieces]).
     * The layout is changed in place and returned.
     */
    fun normalizeAlphabet(layoutId: Int, layout: KeyboardConfig): KeyboardConfig {
        if (layoutId == LAYOUT_CLASSIC && layout.rows.size == ALPHABET_ROWS - 1) {
            layout.rows.add(0, numberRow())
        }
        val keys = layout.rows.flatMap { it.keys }
        val emoji = keys.firstOrNull { it.label == "😊" }
        if (emoji != null && keys.none { it.label == "?" }) {
            emoji.label = "?"
            emoji.longPressBindings = mutableListOf()
        }
        return withSpacePieces(layout)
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
