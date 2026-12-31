package com.example.antarakeyboard.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.MAX_LONG_PRESS_BINDINGS
import com.example.antarakeyboard.model.RowConfig
import com.example.antarakeyboard.ui.defaultFourRowKeyboardLayout
import com.example.antarakeyboard.ui.defaultFourRowNumericLayout
import com.example.antarakeyboard.ui.defaultFourRowSymbolsLayout
import com.example.antarakeyboard.ui.defaultHorizontalCenterLayout
import com.example.antarakeyboard.ui.defaultKeyboardLayout
import com.example.antarakeyboard.ui.defaultNumericLayout
import com.example.antarakeyboard.ui.defaultSymbolsLayout
import com.example.antarakeyboard.ui.defaultThreeRowKeyboardLayoutQwertz
import com.example.antarakeyboard.ui.defaultThreeRowNumericLayout
import com.example.antarakeyboard.ui.defaultThreeRowSymbolsLayout

/**
 * The layouts of every layout id ([KeyboardPrefs.getLayoutId]: 3 / 4 / 5 rows or a classic
 * shape): their defaults, the stored letters, numeric layout, further symbols pages and landscape
 * island (in `keyboard_prefs`, keys `<kind>_<id>`), and the same with the global long-press binds
 * ([GlobalLongPressStorage]) applied or saved. The numeric layout and the symbols pages take a
 * pages id ([KeyboardPrefs.getPagesId]): a classic shape has its own with and without the number
 * row ([ClassicLayouts.pagesId]), the other shapes use their layout id.
 */
object LayoutStorage {

    private val gson get() = Json.gson

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(KeyboardPrefs.PREFS_NAME, Context.MODE_PRIVATE)

    /** Prefs key of a [kind] of layout for a layout or pages id; an unknown id is taken as 3 rows. */
    private fun key(kind: String, layoutId: Int): String = kind + "_" + when (layoutId) {
        4 -> "4"
        5 -> "5"
        ClassicLayouts.LAYOUT_CLASSIC -> "classic"
        ClassicLayouts.LAYOUT_CLASSIC_NUMBERS -> "classic_numbers"
        ClassicLayouts.PAGES_CLASSIC_NUMBER_ROW -> "classic_number_row"
        ClassicLayouts.PAGES_CLASSIC_NUMBERS_NO_NUMBER_ROW -> "classic_numbers_no_number_row"
        else -> "3"
    }

    private const val ALPHABET = "alphabet_layout"
    private const val NUMERIC = "numeric_layout"
    private const val SYMBOL_PAGES = "symbol_pages"
    private const val HORIZONTAL = "horizontal_center_layout"

    /* ───────── DEFAULT LAYOUTS ───────── */

    fun defaultAlphabet(layoutId: Int): KeyboardConfig {
        if (ClassicLayouts.isClassic(layoutId)) return ClassicLayouts.defaultAlphabet()
        return when (layoutId) {
            4 -> defaultFourRowKeyboardLayout
            5 -> defaultKeyboardLayout
            else -> defaultThreeRowKeyboardLayoutQwertz
        }
    }

    /** Default numeric layout of a pages id. */
    fun defaultNumeric(pagesId: Int): KeyboardConfig {
        if (ClassicLayouts.isClassic(pagesId)) return ClassicLayouts.defaultNumeric(pagesId)
        return when (pagesId) {
            4 -> defaultFourRowNumericLayout
            5 -> defaultNumericLayout
            else -> defaultThreeRowNumericLayout
        }
    }

    /** Default further symbols pages (2/N …) of a pages id. */
    fun defaultSymbolPages(pagesId: Int): List<KeyboardConfig> {
        if (ClassicLayouts.isClassic(pagesId)) return ClassicLayouts.defaultSymbolPages(pagesId)
        return listOf(
            when (pagesId) {
                4 -> defaultFourRowSymbolsLayout
                5 -> defaultSymbolsLayout
                else -> defaultThreeRowSymbolsLayout
            }
        )
    }

    /**
     * Default of further symbols page [index] (0 = the page after the numeric layout); a page
     * the defaults don't have takes the last default page (added pages have its shape).
     */
    fun defaultSymbols(pagesId: Int, index: Int = 0): KeyboardConfig =
        defaultSymbolPages(pagesId).let { it.getOrElse(index) { _ -> it.last() } }

    /**
     * Factory long press of every page of a layout or pages id: the letters, the numeric layouts
     * and the symbols pages (with and without the number row) share the binds per key label, so a
     * key on two of them has the same binds.
     */
    private fun factoryLayout(id: Int): KeyboardConfig {
        val layoutId = ClassicLayouts.layoutIdOfPages(id)
        val pages = ClassicLayouts.pagesIds(layoutId).flatMap { listOf(defaultNumeric(it)) + defaultSymbolPages(it) }
        return KeyboardConfig(rows = (defaultAlphabet(layoutId).rows + pages.flatMap { it.rows }).toMutableList())
    }

    /* ───────── GENERIC JSON SAVE / LOAD ───────── */

    private fun save(context: Context, key: String, layout: KeyboardConfig) {
        prefs(context).edit { putString(key, gson.toJson(layout)) }
    }

    private fun load(context: Context, key: String, fallback: KeyboardConfig): KeyboardConfig {
        val json = prefs(context).getString(key, null)
        // A fresh copy: the default layouts of the other shapes are shared objects
        val parsed = json?.takeIf { it.isNotBlank() }?.let {
            runCatching { gson.fromJson(it, KeyboardConfig::class.java) }.getOrNull()
        }
        return parsed ?: copyOf(fallback)
    }

    private fun copyOf(layout: KeyboardConfig): KeyboardConfig =
        gson.fromJson(gson.toJson(layout), KeyboardConfig::class.java)

    /** True when [key] holds a stored layout (not the default). */
    private fun hasStored(context: Context, key: String): Boolean =
        !prefs(context).getString(key, null).isNullOrBlank()

    private fun clear(context: Context, key: String) {
        prefs(context).edit { remove(key) }
    }

    /* ───────── ALPHABET ───────── */

    fun saveAlphabet(context: Context, layoutId: Int, layout: KeyboardConfig) =
        save(context, key(ALPHABET, layoutId), layout)

    fun loadAlphabet(context: Context, layoutId: Int): KeyboardConfig {
        val layout = load(context, key(ALPHABET, layoutId), defaultAlphabet(layoutId))
        // Layouts stored by older versions are brought up to date (classic number row, ? key)
        return ClassicLayouts.normalizeAlphabet(layoutId, layout)
    }

    fun clearAlphabet(context: Context, layoutId: Int) = clear(context, key(ALPHABET, layoutId))

    /* ───────── NUMERIC ───────── */

    fun saveNumeric(context: Context, pagesId: Int, layout: KeyboardConfig) =
        save(context, key(NUMERIC, pagesId), layout)

    fun loadNumeric(context: Context, pagesId: Int): KeyboardConfig {
        val key = key(NUMERIC, pagesId)
        val fallback = defaultNumeric(pagesId)
        val layout = load(context, key, fallback)
        // Layouts stored by older versions get the page switch (and the classic space pieces)
        if (!hasStored(context, key)) return layout
        return NumericPages.upgradeNumeric(pagesId, layout) { copyOf(fallback) }
    }

    fun clearNumeric(context: Context, pagesId: Int) = clear(context, key(NUMERIC, pagesId))

    /* ───────── FURTHER SYMBOLS PAGES (2/N …) ───────── */

    /** The symbols pages after the numeric layout (at least one), as stored or the default pages. */
    fun loadSymbolPages(context: Context, pagesId: Int): MutableList<KeyboardConfig> {
        val stored = prefs(context).getString(key(SYMBOL_PAGES, pagesId), null)?.takeIf { it.isNotBlank() }?.let {
            runCatching { gson.fromJson(it, Array<KeyboardConfig>::class.java)?.toList() }.getOrNull()
        }.orEmpty().filterNotNull()
        if (stored.isEmpty()) return defaultSymbolPages(pagesId).map(::copyOf).toMutableList()
        // Pages stored by older versions are brought up to date (classic space pieces, ? and .)
        return stored.mapIndexed { i, page ->
            NumericPages.upgradeSymbols(pagesId, page) { copyOf(defaultSymbols(pagesId, i)) }
        }.toMutableList()
    }

    fun saveSymbolPages(context: Context, pagesId: Int, pages: List<KeyboardConfig>) {
        prefs(context).edit { putString(key(SYMBOL_PAGES, pagesId), gson.toJson(pages)) }
    }

    fun clearSymbolPages(context: Context, pagesId: Int) = clear(context, key(SYMBOL_PAGES, pagesId))

    /** JSON of the stored symbols pages (saved layouts keep them as they are). */
    fun symbolPagesJson(context: Context, pagesId: Int): String = gson.toJson(loadSymbolPages(context, pagesId))

    /** Restores [json] from [symbolPagesJson]; a single page (an older saved layout) is taken too. */
    fun restoreSymbolPagesJson(context: Context, pagesId: Int, json: String) {
        val pages = runCatching { gson.fromJson(json, Array<KeyboardConfig>::class.java)?.toList() }.getOrNull()
            ?: runCatching { listOfNotNull(gson.fromJson(json, KeyboardConfig::class.java)) }.getOrNull()
        if (!pages.isNullOrEmpty()) saveSymbolPages(context, pagesId, pages.filterNotNull())
    }

    /**
     * Adds a symbols page after the last one (shaped like it, filled with symbols no page has yet,
     * [NumericPages.newPage]) and returns its index, or null when there are [NumericPages.MAX_PAGES].
     */
    fun addSymbolPage(context: Context, pagesId: Int, pool: List<String>): Int? {
        val pages = loadSymbolPages(context, pagesId)
        if (pages.size + 1 >= NumericPages.MAX_PAGES) return null
        val used = (listOf(loadNumeric(context, pagesId)) + pages)
            .flatMap { page -> page.rows.flatMap { row -> row.keys.map { it.label } } }
            .toSet()
        pages.add(NumericPages.newPage(pages.last(), used, pool))
        saveSymbolPages(context, pagesId, pages)
        return pages.lastIndex
    }

    /** Removes the symbols page at [index]; the last one left stays. */
    fun removeSymbolPage(context: Context, pagesId: Int, index: Int) {
        val pages = loadSymbolPages(context, pagesId)
        if (pages.size <= 1 || index !in pages.indices) return
        pages.removeAt(index)
        saveSymbolPages(context, pagesId, pages)
    }

    /* ───────── LANDSCAPE ISLAND (HORIZONTAL) ───────── */

    fun saveHorizontal(context: Context, layoutId: Int, layout: KeyboardConfig) =
        save(context, key(HORIZONTAL, layoutId), layout)

    fun loadHorizontal(context: Context, layoutId: Int): KeyboardConfig =
        load(context, key(HORIZONTAL, layoutId), defaultHorizontalCenterLayout)

    fun clearHorizontal(context: Context, layoutId: Int) = clear(context, key(HORIZONTAL, layoutId))

    /* ───────── WITH THE GLOBAL LONG-PRESS BINDS ───────── */

    /** The letters with the global long-press binds applied. */
    fun loadAlphabetWithBinds(context: Context, layoutId: Int): KeyboardConfig =
        GlobalLongPressStorage.applyBindsToLayout(context, loadAlphabet(context, layoutId), factoryLayout(layoutId))

    /** The numeric layout of a pages id with the global long-press binds applied. */
    fun loadNumericWithBinds(context: Context, pagesId: Int): KeyboardConfig =
        GlobalLongPressStorage.applyBindsToLayout(context, loadNumeric(context, pagesId), factoryLayout(pagesId))

    /** The further symbols pages of a pages id with the global long-press binds applied. */
    fun loadSymbolPagesWithBinds(context: Context, pagesId: Int): List<KeyboardConfig> {
        val factory = factoryLayout(pagesId)
        return loadSymbolPages(context, pagesId).map { GlobalLongPressStorage.applyBindsToLayout(context, it, factory) }
    }

    /** Long-press binds a key labelled [label] gets on the pages of a layout or pages id (global, else factory). */
    fun bindsForLabel(context: Context, layoutId: Int, label: String): List<String> {
        val key = KeyboardConfig(rows = mutableListOf(RowConfig(mutableListOf(KeyConfig(label)))))
        return GlobalLongPressStorage.applyBindsToLayout(context, key, factoryLayout(layoutId))
            .rows.first().keys.first().longPressBindings
    }

    /**
     * The default letters of [layoutId] with the letters of [preset] (see [LayoutPresets]) and the
     * global long-press binds. A preset's letters without a key of their own (Neo2 ä ö ü ß) are
     * added to the global binds of their base letter first. Not saved: the editor saves it.
     */
    fun alphabetWithPreset(context: Context, layoutId: Int, preset: LayoutPresets.Preset): KeyboardConfig {
        if (preset.extraLongPress.isNotEmpty()) {
            val binds = GlobalLongPressStorage.loadBinds(context).toMutableMap()
            preset.extraLongPress.forEach { (key, letters) ->
                val current = binds[key].orEmpty()
                val added = letters.filter { it !in current }
                if (added.isNotEmpty() && current.size + added.size <= MAX_LONG_PRESS_BINDINGS) {
                    binds[key] = current + added
                }
            }
            GlobalLongPressStorage.saveBinds(context, binds)
        }
        val default = defaultAlphabet(layoutId)
        return GlobalLongPressStorage.applyBindsToLayout(context, LayoutPresets.apply(default, preset), factoryLayout(layoutId))
    }

    /** Saves the letters and merges their binds into the global binds. */
    fun saveAlphabetWithBinds(context: Context, layoutId: Int, layout: KeyboardConfig) {
        saveAlphabet(context, layoutId, layout)
        GlobalLongPressStorage.extractAndSaveBinds(context, layout)
    }

    /** Saves the numeric layout and merges its binds into the global binds. */
    fun saveNumericWithBinds(context: Context, pagesId: Int, layout: KeyboardConfig) {
        saveNumeric(context, pagesId, layout)
        GlobalLongPressStorage.extractAndSaveBinds(context, layout)
    }

    /** Saves the symbols page at [index] and merges its binds into the global binds. */
    fun saveSymbolPageWithBinds(context: Context, pagesId: Int, index: Int, layout: KeyboardConfig) {
        val pages = loadSymbolPages(context, pagesId)
        if (index !in pages.indices) return
        pages[index] = layout
        saveSymbolPages(context, pagesId, pages)
        GlobalLongPressStorage.extractAndSaveBinds(context, layout)
    }
}
