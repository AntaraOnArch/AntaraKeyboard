package com.example.antarakeyboard.model

object KeyMarkers {
    const val EDGE_GHOST = "__EDGE_GHOST__"
    const val USER_EMPTY = "__USER_EMPTY__"

    const val SPACE_LEFT = "__SPACE_LEFT__"
    const val SPACE_RIGHT = "__SPACE_RIGHT__"

    /** Shift label: outlined arrow when off, filled arrow when on (U+FE0E keeps it text, not emoji). */
    const val SHIFT_OFF = "⇧"
    const val SHIFT_ON = "⬆\uFE0E"

    /**
     * Symbols page switch, stored on the numeric layout (PAGE_1) and on every further symbols page
     * (PAGE_2); it opens the next page and is drawn as where it is, e.g. `2/3`.
     */
    const val PAGE_1 = "1/2"
    const val PAGE_2 = "2/2"

    /** Keys that switch between the alphabet and the numeric pages. */
    val PAGE_KEYS = setOf("123", "ABC", "abc", PAGE_1, PAGE_2)

    private val PAGE_LABEL = Regex("""\d+/\d+""")

    /** What a page switch shows (`2/3`). */
    fun isPageLabel(text: String): Boolean = PAGE_LABEL.matches(text)
}