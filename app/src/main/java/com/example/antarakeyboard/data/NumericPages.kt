package com.example.antarakeyboard.data

import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.RowConfig

/**
 * The symbols pages: the numeric layout (page 1) has a [KeyMarkers.PAGE_1] key, every further
 * symbols page a [KeyMarkers.PAGE_2] key; both open the next page (the last one goes back to
 * the numeric layout) and show where they are, e.g. `2/3` ([pageLabel]). Pure, unit-tested.
 */
object NumericPages {

    /** Keys a numeric page must always keep (only their place may change). */
    val PROTECTED_NUMERIC = setOf("abc", "ABC", "↵", KeyMarkers.PAGE_1) + (0..9).map { it.toString() }

    /** Keys every further symbols page must always keep. */
    val PROTECTED_SYMBOLS = setOf("abc", "ABC", "↵", KeyMarkers.PAGE_2)

    /** Keys that open the next symbols page. */
    val PAGE_SWITCH = setOf(KeyMarkers.PAGE_1, KeyMarkers.PAGE_2)

    /** Most pages (the numeric layout included) a layout can have. */
    const val MAX_PAGES = 20

    /** What a page switch shows on page [index] (0 = the numeric layout) of [count]: `2/3`. */
    fun pageLabel(index: Int, count: Int): String = "${index + 1}/$count"

    /**
     * Numeric layouts stored before the second page existed, by layout id, where the new
     * default is more than one key apart (the others get [KeyMarkers.PAGE_1] in place of `~`
     * or the old Shift key, which is exactly their new default).
     */
    private val LEGACY_NUMERIC: Map<Int, List<List<List<String>>>> = mapOf(
        5 to listOf(
            listOf(
                listOf("~", "1", "2", "3", "4", "<"),
                listOf("€", "+", "5", "6", "7", "(", ")"),
                listOf(".", " ", "8", "9", " ", "?"),
                listOf(">", "-", "_", "0", "*", "/", "!"),
                listOf("&", "%", "@", "#", "abc", "↵")
            )
        ),
        ClassicLayouts.LAYOUT_CLASSIC_NUMBERS to listOf(
            listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                listOf("+", "×", "÷", "=", "/", "_", "<", ">", "[", "]"),
                listOf("!", "@", "#", "€", "%", "^", "&", "*", "(", ")"),
                listOf("-", "'", "\"", ":", ";", "$", "?", "~", "⌫"),
                listOf("abc", "😊", " ", ".", "↵")
            ),
            listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                listOf("+", "×", "÷", "=", "/", "_", "<", ">", "[", "]"),
                listOf("!", "@", "#", "€", "%", "^", "&", "*", "(", ")"),
                listOf(KeyMarkers.PAGE_1, "-", "'", "\"", ":", ";", ",", "$", "⌫"),
                listOf("abc", "😊", " ", ".", "↵")
            )
        ),
        // Classic-2 before its rows had the alphabet's key counts (Shift or 1/2 in Shift's place)
        ClassicLayouts.LAYOUT_CLASSIC to listOf("⇧", KeyMarkers.PAGE_1).map { switch ->
            listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                listOf("-", "/", ":", ";", "(", ")", "€", "&", "@", "\""),
                listOf(switch, ".", "?", "*", "+", "'", "#", "%", "⌫"),
                listOf("abc", "😊", " ", "_", "↵")
            )
        }
    )

    /**
     * A stored numeric layout brought up to date (applied whenever one is loaded, also from a
     * saved layout or a backup; changes nothing once done). An untouched old default becomes
     * [newDefault]. Otherwise it gets the page switch ([withPageSwitch]) and, on a classic
     * shape, the space pieces ([ClassicLayouts.withSpacePieces]). Changed in place and returned.
     */
    fun upgradeNumeric(layoutId: Int, layout: KeyboardConfig, newDefault: () -> KeyboardConfig): KeyboardConfig {
        val labels = layout.rows.map { row -> row.keys.map { it.label } }
        if (LEGACY_NUMERIC[layoutId].orEmpty().any { it == labels }) return newDefault()
        withPageSwitch(layout)
        return if (ClassicLayouts.isClassic(layoutId)) ClassicLayouts.withSpacePieces(layout) else layout
    }

    /** A stored further symbols page brought up to date (classic: the space pieces). */
    fun upgradeSymbols(layoutId: Int, layout: KeyboardConfig): KeyboardConfig =
        if (ClassicLayouts.isClassic(layoutId)) ClassicLayouts.withSpacePieces(layout) else layout

    /**
     * A numeric layout without the page switch gets it: [KeyMarkers.PAGE_1] takes the place of
     * the old Shift key, of `~` (on the second page now), of an empty slot or of the first
     * symbol of the last row, so the row keeps its key count. Changed in place and returned.
     */
    fun withPageSwitch(layout: KeyboardConfig): KeyboardConfig {
        val keys = layout.rows.flatMap { it.keys }
        if (keys.any { it.label == KeyMarkers.PAGE_1 }) return layout
        val target = keys.firstOrNull { it.label == "⇧" }
            ?: keys.firstOrNull { it.label == "~" }
            ?: keys.firstOrNull { isEmptySlot(it) }
            ?: layout.rows.lastOrNull()?.keys?.firstOrNull { isFreeSymbol(it) }
            ?: keys.firstOrNull { isFreeSymbol(it) }
        if (target != null) {
            target.label = KeyMarkers.PAGE_1
            target.longPressBindings = mutableListOf()
        } else {
            (layout.rows.lastOrNull()?.keys ?: return layout).add(KeyConfig(KeyMarkers.PAGE_1))
        }
        return layout
    }

    /**
     * Rows a page shows on a keyboard whose alphabet has [alphabetRows] rows, as row indices of
     * [rows] per shown page. A page with no more rows than the alphabet shows them all. A taller
     * one (a classic page with the number row switched off): a further page ([first] false)
     * first leaves out a top row of digits (its number row, like the alphabet); if it is still
     * too tall it is shown as several pages that all keep its top row and its last two rows
     * (page switch and space row) and share its middle rows – the ones nearest the page switch
     * on the first of them, the rows right under the top row move to the next.
     */
    fun visibleRows(rows: List<List<String>>, alphabetRows: Int, first: Boolean): List<List<Int>> {
        var indices = rows.indices.toList()
        if (indices.size <= alphabetRows) return listOf(indices)
        if (!first && isDigitRow(rows[0])) {
            indices = indices.drop(1)
            if (indices.size <= alphabetRows) return listOf(indices)
        }
        val fits = alphabetRows - FRAME_ROWS
        if (fits < 1) return listOf(indices)
        val top = indices.first()
        val bottom = indices.takeLast(FRAME_ROWS - 1)
        val middle = indices.subList(1, indices.size - (FRAME_ROWS - 1))
        return middle.reversed().chunked(fits).map { part -> listOf(top) + part.reversed() + bottom }
    }

    /** Rows every shown part of a split page keeps: the top row and the last two. */
    private const val FRAME_ROWS = 3

    /** [page] with only the rows at [indices]; keys are shared, not copied. */
    fun slice(page: KeyboardConfig, indices: List<Int>): KeyboardConfig = page.copy(
        rows = indices.mapNotNull { page.rows.getOrNull(it) }.toMutableList()
    )

    /**
     * A new symbols page shaped like [template] (the last page): its page switch, letters/Enter,
     * space, Shift, ⌫, 😊 and `.` keys and a top row of digits (its number row) stay where they
     * are, every other place gets the next symbol of [pool] that no page has yet ([used]), or
     * stays empty once they are all used.
     */
    fun newPage(template: KeyboardConfig, used: Set<String>, pool: List<String>): KeyboardConfig {
        val free = pool.filter { it !in used }.distinct().iterator()
        return KeyboardConfig(
            rows = template.rows.mapIndexed { r, row ->
                val numberRow = r == 0 && isDigitRow(row.keys.map { it.label })
                RowConfig(row.keys.map { key ->
                    when {
                        numberRow || key.label in KEPT_ON_NEW_PAGE -> KeyConfig(key.label)
                        free.hasNext() -> KeyConfig(free.next())
                        else -> KeyConfig("", mutableListOf(KeyMarkers.USER_EMPTY))
                    }
                }.toMutableList())
            }.toMutableList()
        )
    }

    private val KEPT_ON_NEW_PAGE = PROTECTED_SYMBOLS + setOf(" ", "⇧", "⌫", "😊", ".")

    /** A row of digits only: a page's number row. */
    private fun isDigitRow(row: List<String>) = row.isNotEmpty() && row.all { it.length == 1 && it[0].isDigit() }

    private fun isEmptySlot(key: KeyConfig) =
        key.label.isEmpty() && key.longPressBindings.contains(KeyMarkers.USER_EMPTY)

    /** A key that may give its place to the page switch: not protected, no space, no control. */
    private fun isFreeSymbol(key: KeyConfig) =
        key.label.isNotBlank() && key.label !in PROTECTED_NUMERIC &&
            key.label !in setOf("⇧", "⌫", "😊", "123") && !key.label.startsWith("__")
}
