package com.example.antarakeyboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class EmojiVisibilityTest {

    private val smileys = listOf("😀", "😃", "😄")
    private val animals = listOf("🐱", "🐶")

    @Test
    fun hiddenEmojisAreLeftOut() {
        assertEquals(listOf("😀", "😄"), EmojiVisibility.shown(smileys, setOf("😃", "🐱")))
        // Nothing hidden: the list as it is
        assertSame(smileys, EmojiVisibility.shown(smileys, emptySet()))
    }

    @Test
    fun aCategoryWithoutShownEmojisHasNoTab() {
        val categories = listOf("smileys" to smileys, "animals" to animals, "empty" to emptyList())
        assertEquals(listOf("smileys", "animals"), EmojiVisibility.shownCategories(categories, emptySet()))
        assertEquals(listOf("animals"), EmojiVisibility.shownCategories(categories, smileys.toSet()))
        // One shown emoji keeps the tab
        assertEquals(listOf("smileys", "animals"), EmojiVisibility.shownCategories(categories, setOf("😀", "😃")))
    }

    @Test
    fun showAllAndHideAllChangeOnlyTheirCategory() {
        val hidden = EmojiVisibility.toggled(setOf("🐱"), smileys, hide = true)
        assertEquals(setOf("🐱") + smileys, hidden)
        assertEquals(setOf("🐱"), EmojiVisibility.toggled(hidden, smileys, hide = false))
    }
}
