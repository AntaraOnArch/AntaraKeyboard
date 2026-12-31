package com.example.antarakeyboard.data

/**
 * Which emojis and categories Antara's emoji panel shows (Set layout → Emoji → Shown emojis):
 * every emoji that is not hidden, and a tab for each category with at least one shown emoji.
 * Pure, unit-tested.
 */
object EmojiVisibility {

    /** The emojis of [emojis] that are shown. */
    fun shown(emojis: List<String>, hidden: Set<String>): List<String> =
        if (hidden.isEmpty()) emojis else emojis.filter { it !in hidden }

    /** The categories that keep their tab (at least one shown emoji), in their order. */
    fun <C> shownCategories(categories: List<Pair<C, List<String>>>, hidden: Set<String>): List<C> =
        categories.filter { (_, emojis) -> emojis.any { it !in hidden } }.map { it.first }

    /** [hidden] with [emojis] hidden ([hide] true) or shown again. */
    fun toggled(hidden: Set<String>, emojis: Collection<String>, hide: Boolean): Set<String> =
        if (hide) hidden + emojis else hidden - emojis.toSet()
}
