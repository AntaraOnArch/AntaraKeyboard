package com.example.antarakeyboard.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.KeyShape
import com.example.antarakeyboard.model.MAX_LONG_PRESS_BINDINGS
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
import com.google.gson.Gson
import kotlin.math.pow

object KeyboardPrefs {

    const val PREFS_NAME = "keyboard_prefs"

    private const val KEY_SHAPE = "key_shape"
    // 5: per-language Latin letters, Cyrillic scripts bind only their special letters
    private const val LONG_PRESS_DEFAULTS_VERSION = 6
    private const val KEY_LONG_PRESS_DEFAULTS_LANGUAGE = "long_press_defaults_language"
    private const val KEY_LONG_PRESS_DEFAULTS_VERSION = "long_press_defaults_version"

    // Each row count has its own alphabet layout key
    private const val KEY_ALPHABET_LAYOUT_3 = "alphabet_layout_3"
    private const val KEY_ALPHABET_LAYOUT_4 = "alphabet_layout_4"
    private const val KEY_ALPHABET_LAYOUT_5 = "alphabet_layout_5"

    // Each row count has its own numeric layout key
    private const val KEY_NUMERIC_LAYOUT_3 = "numeric_layout_3"
    private const val KEY_NUMERIC_LAYOUT_4 = "numeric_layout_4"
    private const val KEY_NUMERIC_LAYOUT_5 = "numeric_layout_5"

    // Horizontal center layout keys
    private const val KEY_HORIZONTAL_CENTER_LAYOUT_3 = "horizontal_center_layout_3"
    private const val KEY_HORIZONTAL_CENTER_LAYOUT_4 = "horizontal_center_layout_4"
    private const val KEY_HORIZONTAL_CENTER_LAYOUT_5 = "horizontal_center_layout_5"


    private const val SPACE_LINKED = "space_linked"
    private const val SPACE1_BG = "space1_bg"
    private const val SPACE2_BG = "space2_bg"

    private const val ENTER_BG = "enter_bg"
    private const val ENTER_ICON = "enter_icon"

    private const val KEY_ROW_COUNT = "row_count"

    private const val KEY_SELECTED_LONG_PRESS_PRESET = "selected_long_press_preset"

    private val gson = Gson()

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /* ───────── KEY SIZE ───────── */

    private const val KEY_SCALE = "key_scale"

    /** Key size factor from the main app slider (1.0 = default size). */
    fun getKeyScale(context: Context): Float =
        prefs(context).getFloat(KEY_SCALE, 1f)

    fun setKeyScale(context: Context, scale: Float) {
        prefs(context).edit { putFloat(KEY_SCALE, scale) }
    }

    /* ───────── ROW SPACING ───────── */

    private const val KEY_ROW_SPACING_DP = "row_spacing_dp"

    /** Extra vertical space between rows in dp from the main app slider (0 = default). */
    fun getRowSpacingDp(context: Context): Int =
        prefs(context).getInt(KEY_ROW_SPACING_DP, 0)

    fun setRowSpacingDp(context: Context, dp: Int) {
        prefs(context).edit { putInt(KEY_ROW_SPACING_DP, dp) }
    }

    /* ───────── SIDE BUTTON OFFSETS ───────── */

    const val SIDE_OFFSET_MIN_DP = -12
    const val SIDE_OFFSET_MAX_DP = 12

    private fun sideOffsetKey(side: EdgePos.Side, landscape: Boolean): String =
        "side_offset_${side.name.lowercase()}${if (landscape) "_landscape" else ""}_dp"

    /**
     * Horizontal shift of the left or right side buttons in dp (positive = to the right,
     * 0 = default position), per orientation; set in the main app for rounded screen edges.
     */
    fun getSideOffsetDp(context: Context, side: EdgePos.Side, landscape: Boolean): Int =
        prefs(context).getInt(sideOffsetKey(side, landscape), 0)
            .coerceIn(SIDE_OFFSET_MIN_DP, SIDE_OFFSET_MAX_DP)

    fun setSideOffsetDp(context: Context, side: EdgePos.Side, landscape: Boolean, dp: Int) {
        prefs(context).edit { putInt(sideOffsetKey(side, landscape), dp) }
    }

    /** Key height, row spacing and side button positions back to their defaults (Reset layout / Reset all). */
    fun resetKeySizing(context: Context) {
        prefs(context).edit {
            remove(KEY_SCALE)
            remove(KEY_ROW_SPACING_DP)
            for (side in EdgePos.Side.entries) {
                remove(sideOffsetKey(side, landscape = false))
                remove(sideOffsetKey(side, landscape = true))
            }
        }
    }

    /* ───────── SHAPE ───────── */

    fun getShape(context: Context): KeyShape {
        val sp = prefs(context)
        val name = sp.getString(KEY_SHAPE, null) ?: return defaultShape(sp)
        return runCatching { KeyShape.valueOf(name) }.getOrDefault(defaultShape(sp))
    }

    /**
     * Shape of a keyboard nobody chose one for: Classic-1 on a new install; an install from
     * before (it has run [ensureDefaultLongPress]) keeps the hexagons it always had.
     */
    private fun defaultShape(sp: SharedPreferences): KeyShape =
        if (sp.contains(KEY_LONG_PRESS_DEFAULTS_VERSION)) KeyShape.HEX else KeyShape.CLASSIC_NUMBERS

    /** Stores the shape in use if none was chosen yet, so it stays when the defaults change. */
    private fun pinShape(context: Context) {
        if (!prefs(context).contains(KEY_SHAPE)) setShape(context, getShape(context))
    }

    fun setShape(context: Context, shape: KeyShape) {
        prefs(context).edit { putString(KEY_SHAPE, shape.name) }
    }

    /* ───────── ROW COUNT ───────── */

    fun getRowCount(context: Context): Int =
        prefs(context).getInt(KEY_ROW_COUNT, 3)

    fun setRowCount(context: Context, rowCount: Int) {
        prefs(context).edit { putInt(KEY_ROW_COUNT, rowCount) }
    }

    /**
     * Id the current layouts, side buttons and numeric page are stored under: the row count
     * (3 / 4 / 5), or a classic shape's own id ([ClassicLayouts.layoutId]). The layout functions
     * below take this id as their `rowCount`.
     */
    fun getLayoutId(context: Context): Int =
        ClassicLayouts.layoutId(getShape(context), getRowCount(context))

    /** Alphabet rows actually shown: the classic shapes have a fixed row count (minus a hidden number row). */
    fun getVisibleRowCount(context: Context): Int {
        val shape = getShape(context)
        if (!shape.isClassic) return getRowCount(context)
        return ClassicLayouts.ALPHABET_ROWS - if (hidesNumberRow(context)) 1 else 0
    }

    // Classic-1 (CLASSIC_NUMBERS) keeps the key it had when it was the only one with a number row
    private const val KEY_CLASSIC_NUMBER_ROW = "classic_number_row"
    private const val KEY_CLASSIC2_NUMBER_ROW = "classic2_number_row"

    /** A classic shape shows its number row (main app switch: Classic-1 on, Classic-2 off by default). */
    fun isNumberRowEnabled(context: Context, shape: KeyShape): Boolean = when (shape) {
        KeyShape.CLASSIC_NUMBERS -> prefs(context).getBoolean(KEY_CLASSIC_NUMBER_ROW, true)
        KeyShape.CLASSIC -> prefs(context).getBoolean(KEY_CLASSIC2_NUMBER_ROW, false)
        else -> false
    }

    fun setNumberRowEnabled(context: Context, shape: KeyShape, enabled: Boolean) {
        val key = when (shape) {
            KeyShape.CLASSIC_NUMBERS -> KEY_CLASSIC_NUMBER_ROW
            KeyShape.CLASSIC -> KEY_CLASSIC2_NUMBER_ROW
            else -> return
        }
        prefs(context).edit { putBoolean(key, enabled) }
    }

    /** The keyboard leaves out the first alphabet row (a classic shape with its number row off). */
    fun hidesNumberRow(context: Context): Boolean =
        getShape(context).let { it.isClassic && !isNumberRowEnabled(context, it) }

    /* ───────── DEFAULT LAYOUTS ───────── */

    fun defaultAlphabetLayoutForRowCount(rowCount: Int): KeyboardConfig {
        if (ClassicLayouts.isClassic(rowCount)) return ClassicLayouts.defaultAlphabet()
        return when (rowCount) {
            3 -> defaultThreeRowKeyboardLayoutQwertz
            4 -> defaultFourRowKeyboardLayout
            5 -> defaultKeyboardLayout
            else -> defaultThreeRowKeyboardLayoutQwertz
        }
    }

    fun defaultNumericLayoutForRowCount(rowCount: Int): KeyboardConfig {
        if (ClassicLayouts.isClassic(rowCount)) return ClassicLayouts.defaultNumeric(rowCount)
        return when (rowCount) {
            3 -> defaultThreeRowNumericLayout
            4 -> defaultFourRowNumericLayout
            5 -> defaultNumericLayout
            else -> defaultThreeRowNumericLayout
        }
    }

    /** Default second symbols page (2/2) of a layout id; added pages take its shape. */
    fun defaultSymbolsLayoutForRowCount(rowCount: Int): KeyboardConfig {
        if (ClassicLayouts.isClassic(rowCount)) return ClassicLayouts.defaultSymbols(rowCount)
        return when (rowCount) {
            3 -> defaultThreeRowSymbolsLayout
            4 -> defaultFourRowSymbolsLayout
            5 -> defaultSymbolsLayout
            else -> defaultThreeRowSymbolsLayout
        }
    }

    /**
     * Factory long press of all symbols pages: they share the numeric binds (per key label),
     * so a symbol on two pages has the same binds on both.
     */
    private fun numericFactoryLayout(rowCount: Int): KeyboardConfig = KeyboardConfig(
        rows = (defaultNumericLayoutForRowCount(rowCount).rows + defaultSymbolsLayoutForRowCount(rowCount).rows)
            .toMutableList()
    )

    /* ───────── GENERIC JSON SAVE / LOAD ───────── */

    private fun saveLayoutWithKey(
        context: Context,
        key: String,
        layout: KeyboardConfig
    ) {
        prefs(context).edit { putString(key, gson.toJson(layout)) }
    }

    private fun loadLayoutWithKey(
        context: Context,
        key: String,
        fallback: KeyboardConfig
    ): KeyboardConfig {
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
    private fun hasStoredLayout(context: Context, key: String): Boolean =
        !prefs(context).getString(key, null).isNullOrBlank()

    /* ───────── ALPHABET LAYOUT ───────── */

    private fun alphabetLayoutKeyForRowCount(rowCount: Int): String {
        return when (rowCount) {
            3 -> KEY_ALPHABET_LAYOUT_3
            4 -> KEY_ALPHABET_LAYOUT_4
            5 -> KEY_ALPHABET_LAYOUT_5
            ClassicLayouts.LAYOUT_CLASSIC -> "alphabet_layout_classic"
            ClassicLayouts.LAYOUT_CLASSIC_NUMBERS -> "alphabet_layout_classic_numbers"
            else -> KEY_ALPHABET_LAYOUT_3
        }
    }

    fun saveAlphabetLayoutForRowCount(
        context: Context,
        rowCount: Int,
        config: KeyboardConfig
    ) {
        val key = alphabetLayoutKeyForRowCount(rowCount)
        saveLayoutWithKey(context, key, config)
    }

    fun loadAlphabetLayoutForRowCount(
        context: Context,
        rowCount: Int
    ): KeyboardConfig {
        val key = alphabetLayoutKeyForRowCount(rowCount)
        val fallback = defaultAlphabetLayoutForRowCount(rowCount)
        // Layouts stored by older versions are brought up to date (classic number row, ? key)
        return ClassicLayouts.normalizeAlphabet(rowCount, loadLayoutWithKey(context, key, fallback))
    }

    fun clearAlphabetLayoutForRowCount(context: Context, rowCount: Int) {
        val key = alphabetLayoutKeyForRowCount(rowCount)
        prefs(context).edit { remove(key) }
    }


    /* ───────── NUMERIC LAYOUT ───────── */

    private fun numericLayoutKeyForRowCount(rowCount: Int): String {
        return when (rowCount) {
            3 -> KEY_NUMERIC_LAYOUT_3
            4 -> KEY_NUMERIC_LAYOUT_4
            5 -> KEY_NUMERIC_LAYOUT_5
            ClassicLayouts.LAYOUT_CLASSIC -> "numeric_layout_classic"
            ClassicLayouts.LAYOUT_CLASSIC_NUMBERS -> "numeric_layout_classic_numbers"
            else -> KEY_NUMERIC_LAYOUT_3
        }
    }

    fun saveNumericLayoutForRowCount(
        context: Context,
        rowCount: Int,
        config: KeyboardConfig
    ) {
        val key = numericLayoutKeyForRowCount(rowCount)
        saveLayoutWithKey(context, key, config)
    }

    fun loadNumericLayoutForRowCount(
        context: Context,
        rowCount: Int
    ): KeyboardConfig {
        val key = numericLayoutKeyForRowCount(rowCount)
        val fallback = defaultNumericLayoutForRowCount(rowCount)
        val layout = loadLayoutWithKey(context, key, fallback)
        // Layouts stored by older versions get the page switch (and the classic space pieces)
        if (!hasStoredLayout(context, key)) return layout
        return NumericPages.upgradeNumeric(rowCount, layout) { copyOf(fallback) }
    }

    fun clearNumericLayoutForRowCount(context: Context, rowCount: Int) {
        val key = numericLayoutKeyForRowCount(rowCount)
        prefs(context).edit { remove(key) }
    }

    /* ───────── FURTHER SYMBOLS PAGES (2/N …) ───────── */

    private fun symbolPagesKey(layoutId: Int): String = when (layoutId) {
        3, 4, 5 -> "symbol_pages_$layoutId"
        ClassicLayouts.LAYOUT_CLASSIC -> "symbol_pages_classic"
        ClassicLayouts.LAYOUT_CLASSIC_NUMBERS -> "symbol_pages_classic_numbers"
        else -> "symbol_pages_3"
    }

    /** The symbols pages after the numeric layout (at least one), as stored or the default page. */
    fun loadSymbolPages(context: Context, layoutId: Int): MutableList<KeyboardConfig> {
        val stored = prefs(context).getString(symbolPagesKey(layoutId), null)?.takeIf { it.isNotBlank() }?.let {
            runCatching { gson.fromJson(it, Array<KeyboardConfig>::class.java)?.toList() }.getOrNull()
        }.orEmpty().filterNotNull()
        if (stored.isEmpty()) return mutableListOf(copyOf(defaultSymbolsLayoutForRowCount(layoutId)))
        // Pages stored by older versions are brought up to date (classic space pieces)
        return stored.map { NumericPages.upgradeSymbols(layoutId, it) }.toMutableList()
    }

    fun saveSymbolPages(context: Context, layoutId: Int, pages: List<KeyboardConfig>) {
        prefs(context).edit { putString(symbolPagesKey(layoutId), gson.toJson(pages)) }
    }

    fun clearSymbolPages(context: Context, layoutId: Int) {
        prefs(context).edit { remove(symbolPagesKey(layoutId)) }
    }

    /** JSON of the stored symbols pages (saved layouts keep them as they are). */
    fun symbolPagesJson(context: Context, layoutId: Int): String = gson.toJson(loadSymbolPages(context, layoutId))

    /** Restores [json] from [symbolPagesJson]; a single page (an older saved layout) is taken too. */
    fun restoreSymbolPagesJson(context: Context, layoutId: Int, json: String) {
        val pages = runCatching { gson.fromJson(json, Array<KeyboardConfig>::class.java)?.toList() }.getOrNull()
            ?: runCatching { listOfNotNull(gson.fromJson(json, KeyboardConfig::class.java)) }.getOrNull()
        if (!pages.isNullOrEmpty()) saveSymbolPages(context, layoutId, pages.filterNotNull())
    }

    /**
     * Adds a symbols page after the last one (shaped like it, filled with symbols no page has yet,
     * [NumericPages.newPage]) and returns its index, or null when there are [NumericPages.MAX_PAGES].
     */
    fun addSymbolPage(context: Context, layoutId: Int, pool: List<String>): Int? {
        val pages = loadSymbolPages(context, layoutId)
        if (pages.size + 1 >= NumericPages.MAX_PAGES) return null
        val used = (listOf(loadNumericLayoutForRowCount(context, layoutId)) + pages)
            .flatMap { page -> page.rows.flatMap { row -> row.keys.map { it.label } } }
            .toSet()
        pages.add(NumericPages.newPage(pages.last(), used, pool))
        saveSymbolPages(context, layoutId, pages)
        return pages.lastIndex
    }

    /** Removes the symbols page at [index]; the last one left stays. */
    fun removeSymbolPage(context: Context, layoutId: Int, index: Int) {
        val pages = loadSymbolPages(context, layoutId)
        if (pages.size <= 1 || index !in pages.indices) return
        pages.removeAt(index)
        saveSymbolPages(context, layoutId, pages)
    }

    /* ───────── HORIZONTAL CENTER LAYOUT ───────── */

    private fun horizontalCenterLayoutKeyForRowCount(rowCount: Int): String {
        return when (rowCount) {
            3 -> KEY_HORIZONTAL_CENTER_LAYOUT_3
            4 -> KEY_HORIZONTAL_CENTER_LAYOUT_4
            5 -> KEY_HORIZONTAL_CENTER_LAYOUT_5
            ClassicLayouts.LAYOUT_CLASSIC -> "horizontal_center_layout_classic"
            ClassicLayouts.LAYOUT_CLASSIC_NUMBERS -> "horizontal_center_layout_classic_numbers"
            else -> KEY_HORIZONTAL_CENTER_LAYOUT_3
        }
    }

    fun saveHorizontalCenterLayoutForRowCount(
        context: Context,
        rowCount: Int,
        config: KeyboardConfig
    ) {
        val key = horizontalCenterLayoutKeyForRowCount(rowCount)
        saveLayoutWithKey(context, key, config)
    }

    fun loadHorizontalCenterLayoutForRowCount(
        context: Context,
        rowCount: Int
    ): KeyboardConfig {
        val key = horizontalCenterLayoutKeyForRowCount(rowCount)
        return loadLayoutWithKey(context, key, defaultHorizontalCenterLayout)
    }

    fun clearHorizontalCenterLayoutForRowCount(context: Context, rowCount: Int) {
        val key = horizontalCenterLayoutKeyForRowCount(rowCount)
        prefs(context).edit { remove(key) }
    }

    /* ───────── SPACE COLORS ───────── */

    fun isSpaceLinked(context: Context): Boolean =
        prefs(context).getBoolean(SPACE_LINKED, true)

    fun getSpace1Bg(context: Context): Int =
        prefs(context).getInt(SPACE1_BG, 0xFF3E3E3E.toInt())

    fun getSpace2Bg(context: Context): Int =
        prefs(context).getInt(SPACE2_BG, 0xFF3E3E3E.toInt())

    /** Sets explicit space colors (and stops following the theme). */
    fun setSpaceColors(context: Context, c1: Int, c2: Int, linked: Boolean) {
        prefs(context).edit {
            putInt(SPACE1_BG, c1)
            putInt(SPACE2_BG, c2)
            putBoolean(SPACE_LINKED, linked)
            putBoolean(SPACE_USE_THEME, false)
        }
    }

    private const val SPACE_USE_THEME = "space_use_theme"

    /**
     * Whether the space keys use the theme's space fill (Colors → Space → "Use theme colors").
     * Installs from before this setting followed the keys' "use theme" flag, so that stays the default.
     */
    fun getSpaceUseTheme(context: Context): Boolean =
        prefs(context).getBoolean(SPACE_USE_THEME, getKeysUseTheme(context))

    fun setSpaceUseTheme(context: Context, useTheme: Boolean) {
        prefs(context).edit { putBoolean(SPACE_USE_THEME, useTheme) }
    }

    /* ───────── SIDE BUTTONS COLORS ───────── */
    private const val SIDE_BUTTONS_USE_THEME_BG = "side_buttons_use_theme_bg"
    private const val SIDE_BUTTONS_BG = "side_buttons_bg"
    private const val SIDE_BUTTONS_TEXT_COLOR = "side_buttons_text_color"

    fun getSideButtonsUseThemeBg(context: Context): Boolean =
        prefs(context).getBoolean(SIDE_BUTTONS_USE_THEME_BG, true)

    fun getSideButtonsBg(context: Context): Int =
        prefs(context).getInt(SIDE_BUTTONS_BG, 0xFF3E3E3E.toInt())

    fun getSideButtonsTextColor(context: Context): Int =
        prefs(context).getInt(SIDE_BUTTONS_TEXT_COLOR, 0xFFFFFFFF.toInt())

    fun setSideButtonsColors(context: Context, bg: Int, textColor: Int, useThemeBg: Boolean) {
        prefs(context).edit {
            putInt(SIDE_BUTTONS_BG, bg)
            putInt(SIDE_BUTTONS_TEXT_COLOR, textColor)
            putBoolean(SIDE_BUTTONS_USE_THEME_BG, useThemeBg)
        }
    }

    /* ───────── KEYS COLORS ───────── */
    private const val KEYS_ALL_SAME_COLOR = "keys_all_same_color"
    private const val KEYS_USE_THEME = "keys_use_theme"
    private const val KEYS_BG = "keys_bg"
    private const val KEYS_TEXT_COLOR = "keys_text_color"

    fun getKeysAllSameColor(context: Context): Boolean =
        prefs(context).getBoolean(KEYS_ALL_SAME_COLOR, true)

    fun getKeysUseTheme(context: Context): Boolean =
        prefs(context).getBoolean(KEYS_USE_THEME, true)

    fun getKeysBg(context: Context): Int =
        prefs(context).getInt(KEYS_BG, 0xFF3E3E3E.toInt())

    fun getKeysTextColor(context: Context): Int =
        prefs(context).getInt(KEYS_TEXT_COLOR, 0xFFFFFFFF.toInt())

    fun setKeysColors(context: Context, bg: Int, textColor: Int, allSame: Boolean, useTheme: Boolean = false) {
        prefs(context).edit {
            putInt(KEYS_BG, bg)
            putInt(KEYS_TEXT_COLOR, textColor)
            putBoolean(KEYS_ALL_SAME_COLOR, allSame)
            putBoolean(KEYS_USE_THEME, useTheme)
        }
    }

    /* ───────── RESOLVED COLORS (single source for every place that draws keys) ───────── */

    /**
     * Colors a regular key is drawn with: theme defaults, the "all keys same color" colors, or
     * the key's own colors (per-key mode; keys without own colors use the theme defaults).
     * [label] is the key label for per-key colors (letters are stored lowercase).
     * @return (fill, text)
     */
    fun resolveKeyColors(context: Context, isDark: Boolean, label: String? = null): Pair<Int, Int> {
        val theme = getThemeDefaultsForMode(context, isDark)
        if (getKeysUseTheme(context)) return theme.keyFill to theme.keyText
        if (getKeysAllSameColor(context)) return getKeysBg(context) to getKeysTextColor(context)
        val lookup = label?.let { if (it.length == 1 && it[0].isLetter()) it.lowercase() else it }
        return lookup?.let { getKeyIndividualColors(context, it) } ?: (theme.keyFill to theme.keyText)
    }

    /** Fill of the (left, right) space key as drawn. */
    fun resolveSpaceColors(context: Context, isDark: Boolean): Pair<Int, Int> {
        if (getSpaceUseTheme(context)) {
            val fill = getThemeDefaultsForMode(context, isDark).spaceFill
            return fill to fill
        }
        val c1 = getSpace1Bg(context)
        return c1 to (if (isSpaceLinked(context)) c1 else getSpace2Bg(context))
    }

    /* ───────── BACKGROUND COLOR ───────── */
    private const val BACKGROUND_USE_THEME = "background_use_theme"
    private const val BACKGROUND_COLOR = "background_color"

    /* ───────── INDIVIDUAL KEY COLORS ───────── */
    private const val KEY_INDIVIDUAL_COLORS_PREFIX = "key_individual_"

    fun getKeyIndividualColors(context: Context, keyLabel: String): Pair<Int, Int>? {
        val bg = prefs(context).getInt("${KEY_INDIVIDUAL_COLORS_PREFIX}${keyLabel}_bg", 0)
        val text = prefs(context).getInt("${KEY_INDIVIDUAL_COLORS_PREFIX}${keyLabel}_text", 0)
        return if (bg != 0 && text != 0) Pair(bg, text) else null
    }

    fun setKeyIndividualColors(context: Context, keyLabel: String, bg: Int, textColor: Int) {
        prefs(context).edit {
            putInt("${KEY_INDIVIDUAL_COLORS_PREFIX}${keyLabel}_bg", bg)
            putInt("${KEY_INDIVIDUAL_COLORS_PREFIX}${keyLabel}_text", textColor)
        }
    }

    fun clearKeyIndividualColors(context: Context, keyLabel: String) {
        prefs(context).edit {
            remove("${KEY_INDIVIDUAL_COLORS_PREFIX}${keyLabel}_bg")
            remove("${KEY_INDIVIDUAL_COLORS_PREFIX}${keyLabel}_text")
        }
    }

    fun getBackgroundUseTheme(context: Context): Boolean =
        prefs(context).getBoolean(BACKGROUND_USE_THEME, true)

    fun getBackgroundColor(context: Context): Int =
        prefs(context).getInt(BACKGROUND_COLOR, 0xFF1A1A1A.toInt())

    fun setBackgroundColor(context: Context, color: Int, useTheme: Boolean) {
        prefs(context).edit {
            putInt(BACKGROUND_COLOR, color)
            putBoolean(BACKGROUND_USE_THEME, useTheme)
            putString(BACKGROUND_MODE, (if (useTheme) BackgroundMode.THEME else BackgroundMode.CUSTOM).name)
        }
    }

    /** Keyboard background source chosen in Colors → Background. */
    enum class BackgroundMode { THEME, DARK, LIGHT, CUSTOM, TRANSPARENT }

    private const val BACKGROUND_MODE = "background_mode"

    fun getBackgroundMode(context: Context): BackgroundMode {
        val stored = prefs(context).getString(BACKGROUND_MODE, null)
            ?.let { name -> runCatching { BackgroundMode.valueOf(name) }.getOrNull() }
        // Older installs only have the use-theme flag
        return stored ?: if (getBackgroundUseTheme(context)) BackgroundMode.THEME else BackgroundMode.CUSTOM
    }

    fun setBackgroundMode(context: Context, mode: BackgroundMode) {
        prefs(context).edit {
            putString(BACKGROUND_MODE, mode.name)
            putBoolean(BACKGROUND_USE_THEME, mode == BackgroundMode.THEME)
        }
    }

    /** The color the keyboard background is drawn with (transparent for [BackgroundMode.TRANSPARENT]). */
    fun resolveKeyboardBackground(context: Context, isDark: Boolean): Int =
        when (getBackgroundMode(context)) {
            BackgroundMode.THEME -> getThemeDefaultsForMode(context, isDark).keyboardBg
            BackgroundMode.DARK -> getThemeDarkKeyboardBg(context)
            BackgroundMode.LIGHT -> getThemeLightKeyboardBg(context)
            BackgroundMode.CUSTOM -> getBackgroundColor(context)
            BackgroundMode.TRANSPARENT -> 0x00000000
        }

    /**
     * Side button icon color while the side buttons use the theme: the theme's icon color
     * ([themeIcon]), turned dark on a light keyboard background and light on a dark one, so the
     * icons never disappear when the background and the Light/Dark theme don't match.
     * Transparent and RGB backgrounds keep the theme color.
     */
    fun themeSideIconColor(context: Context, isDark: Boolean, themeIcon: Int): Int {
        if (isAnyRgbModeEnabled(context)) return themeIcon
        val bg = resolveKeyboardBackground(context, isDark)
        return contrastingIconColor(bg, themeIcon)
    }

    /** [icon] if it stands out on [bg], otherwise black on a light or white on a dark background. */
    internal fun contrastingIconColor(bg: Int, icon: Int): Int {
        if ((bg ushr 24) == 0) return icon
        val bgLight = luminance(bg) > 0.5
        val iconLight = luminance(icon) > 0.5
        return when {
            bgLight && iconLight -> 0xFF000000.toInt()
            !bgLight && !iconLight -> 0xFFFFFFFF.toInt()
            else -> icon
        }
    }

    // Relative luminance (WCAG) of an ARGB color, 0 (black) … 1 (white)
    private fun luminance(color: Int): Double {
        fun channel(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel((color shr 16) and 0xFF) +
            0.7152 * channel((color shr 8) and 0xFF) +
            0.0722 * channel(color and 0xFF)
    }

    /**
     * True when the keyboard shows plain theme colors (what Reset colors sets): keys, space and
     * side buttons use the theme, background by theme, default Enter colors. Such colors are not
     * worth keeping in a backup or as "Last custom colors" – the theme brings them back anyway.
     */
    fun colorsAreThemeDefaults(context: Context): Boolean =
        getKeysUseTheme(context) &&
            getSpaceUseTheme(context) &&
            getSideButtonsUseThemeBg(context) &&
            getBackgroundMode(context) == BackgroundMode.THEME &&
            getEnterBg(context) == DEFAULT_ENTER_BG &&
            getEnterIcon(context) == DEFAULT_ENTER_ICON

    /* ───────── ENTER COLORS ───────── */

    // Same as R.color.special_fill / special_text (what Reset colors sets)
    private const val DEFAULT_ENTER_BG = 0xFF2E55E7.toInt()
    private const val DEFAULT_ENTER_ICON = 0xFFFFFFFF.toInt()

    fun getEnterBg(context: Context): Int =
        prefs(context).getInt(ENTER_BG, DEFAULT_ENTER_BG)

    fun getEnterIcon(context: Context): Int =
        prefs(context).getInt(ENTER_ICON, DEFAULT_ENTER_ICON)

    fun setEnterColors(context: Context, bg: Int, icon: Int) {
        prefs(context).edit {
            putInt(ENTER_BG, bg)
            putInt(ENTER_ICON, icon)
        }
    }

    /* ───────── GLOBAL BINDS INTEGRATION ───────── */

    /**
     * Loads the alphabet layout with the global long-press binds applied.
     */
    fun loadAlphabetLayoutWithGlobalBinds(context: Context, rowCount: Int): KeyboardConfig {
        val baseLayout = loadAlphabetLayoutForRowCount(context, rowCount)
        return GlobalLongPressStorage.applyAlphabetBindsToLayout(
            context, baseLayout, defaultAlphabetLayoutForRowCount(rowCount)
        )
    }

    /**
     * Loads the numeric layout with the global long-press binds applied.
     */
    fun loadNumericLayoutWithGlobalBinds(context: Context, rowCount: Int): KeyboardConfig {
        val baseLayout = loadNumericLayoutForRowCount(context, rowCount)
        return GlobalLongPressStorage.applyNumericBindsToLayout(
            context, baseLayout, numericFactoryLayout(rowCount)
        )
    }

    /** Loads the further symbols pages with the global (numeric) long-press binds applied. */
    fun loadSymbolPagesWithGlobalBinds(context: Context, rowCount: Int): List<KeyboardConfig> {
        val factory = numericFactoryLayout(rowCount)
        return loadSymbolPages(context, rowCount).map {
            GlobalLongPressStorage.applyNumericBindsToLayout(context, it, factory)
        }
    }

    /**
     * The default alphabet layout of [rowCount] with the letters of [preset] (see [LayoutPresets])
     * and the global long-press binds. A preset's letters without a key of their own (Neo2 ä ö ü ß)
     * are added to the global binds of their base letter first. Not saved: the editor saves it.
     */
    fun alphabetLayoutWithPreset(context: Context, rowCount: Int, preset: LayoutPresets.Preset): KeyboardConfig {
        if (preset.extraLongPress.isNotEmpty()) {
            val binds = GlobalLongPressStorage.loadAlphabetBinds(context).toMutableMap()
            preset.extraLongPress.forEach { (key, letters) ->
                val current = binds[key].orEmpty()
                val added = letters.filter { it !in current }
                if (added.isNotEmpty() && current.size + added.size <= MAX_LONG_PRESS_BINDINGS) {
                    binds[key] = current + added
                }
            }
            GlobalLongPressStorage.saveAlphabetBinds(context, binds)
        }
        val default = defaultAlphabetLayoutForRowCount(rowCount)
        return GlobalLongPressStorage.applyAlphabetBindsToLayout(context, LayoutPresets.apply(default, preset), default)
    }

    /**
     * Saves the alphabet layout and merges its binds into the global binds.
     */
    fun saveAlphabetLayoutWithGlobalBinds(context: Context, rowCount: Int, layout: KeyboardConfig) {
        saveAlphabetLayoutForRowCount(context, rowCount, layout)
        GlobalLongPressStorage.extractAndSaveAlphabetBinds(context, layout)
    }

    /**
     * Saves the numeric layout and merges its binds into the global binds.
     */
    fun saveNumericLayoutWithGlobalBinds(context: Context, rowCount: Int, layout: KeyboardConfig) {
        saveNumericLayoutForRowCount(context, rowCount, layout)
        GlobalLongPressStorage.extractAndSaveNumericBinds(context, layout)
    }

    /** Saves the symbols page at [index] and merges its binds into the global numeric binds. */
    fun saveSymbolPageWithGlobalBinds(context: Context, rowCount: Int, index: Int, layout: KeyboardConfig) {
        val pages = loadSymbolPages(context, rowCount)
        if (index !in pages.indices) return
        pages[index] = layout
        saveSymbolPages(context, rowCount, pages)
        GlobalLongPressStorage.extractAndSaveNumericBinds(context, layout)
    }

    fun getSelectedLongPressPreset(context: Context): String {
        return prefs(context).getString(
            KEY_SELECTED_LONG_PRESS_PRESET,
            LongPressPresets.PRESET_SYSTEM
        ) ?: LongPressPresets.PRESET_SYSTEM
    }

    /** App language, or the device language when the app follows the system. */
    fun languageTag(context: Context): String = AppLanguageSettings.effectiveTag(context)

    /**
     * Switches the keyboard script (dual-space picker). Only the default long-press letters
     * change; everything the user bound themselves stays.
     */
    fun applyLongPressPreset(context: Context, presetId: String) {
        val sp = prefs(context)
        val language = languageTag(context)
        val oldDefaults = LongPressPresets.defaultsFor(
            getSelectedLongPressPreset(context),
            sp.getString(KEY_LONG_PRESS_DEFAULTS_LANGUAGE, null) ?: language
        )
        val newDefaults = LongPressPresets.defaultsFor(presetId, language)

        GlobalLongPressStorage.saveAlphabetBinds(
            context,
            LongPressPresets.mergeDefaults(GlobalLongPressStorage.loadAlphabetBinds(context), oldDefaults, newDefaults)
        )

        sp.edit {
            putString(KEY_SELECTED_LONG_PRESS_PRESET, presetId)
            putString(KEY_LONG_PRESS_DEFAULTS_LANGUAGE, language)
            putInt(KEY_LONG_PRESS_DEFAULTS_VERSION, LONG_PRESS_DEFAULTS_VERSION)
            remove("long_press_defaults_initialized")
        }
    }

    /**
     * Keeps the default long-press letters in sync (called whenever the keyboard opens):
     * - first run / older defaults version: old defaults are removed, the new ones added
     *   (v6: fuller per-language lists, own Belarusian script);
     * - app/device language changed: the keyboard gets that language's script and letters.
     * User-added bindings are always kept.
     */
    fun ensureDefaultLongPress(context: Context) {
        // Before the defaults version is written: a new install keeps its default shape
        pinShape(context)
        val sp = prefs(context)
        val preset = getSelectedLongPressPreset(context)
        val language = languageTag(context)
        val storedLanguage = sp.getString(KEY_LONG_PRESS_DEFAULTS_LANGUAGE, null)
        val version = sp.getInt(KEY_LONG_PRESS_DEFAULTS_VERSION, 0)

        if (version >= LONG_PRESS_DEFAULTS_VERSION && storedLanguage == language) return

        // Before v5 the script was picked separately and stays; since then it follows the
        // language, so a changed language (e.g. in Android settings) also brings its script
        val newPreset = if (version < 5) preset else AppLanguages.scriptPresetFor(language)
        val oldDefaults: Map<String, Collection<String>> =
            if (version < 5) LongPressPresets.withUppercaseSets(LegacyLongPressPresets.allDefaults())
            else LongPressPresets.defaultsFor(preset, storedLanguage ?: language)
        val newDefaults = LongPressPresets.defaultsFor(newPreset, language)

        GlobalLongPressStorage.saveAlphabetBinds(
            context,
            LongPressPresets.mergeDefaults(GlobalLongPressStorage.loadAlphabetBinds(context), oldDefaults, newDefaults)
        )

        sp.edit {
            putString(KEY_SELECTED_LONG_PRESS_PRESET, newPreset)
            putString(KEY_LONG_PRESS_DEFAULTS_LANGUAGE, language)
            putInt(KEY_LONG_PRESS_DEFAULTS_VERSION, LONG_PRESS_DEFAULTS_VERSION)
            remove("long_press_defaults_initialized")
        }
    }

    /* ───────── WORD SUGGESTIONS ───────── */

    private const val KEY_SUGGESTIONS_ENABLED = "suggestions_enabled"

    /** Word suggestion strip above the keyboard (off by default). */
    fun isSuggestionsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SUGGESTIONS_ENABLED, false)

    fun setSuggestionsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_SUGGESTIONS_ENABLED, enabled) }
    }

    /* ───────── DOUBLE SPACE PERIOD ───────── */

    private const val KEY_DOUBLE_SPACE_PERIOD = "double_space_period"

    /** Two spaces after a word type ". " (off by default). */
    fun isDoubleSpacePeriodEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DOUBLE_SPACE_PERIOD, false)

    fun setDoubleSpacePeriodEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_DOUBLE_SPACE_PERIOD, enabled) }
    }

    /* ───────── VIBRATION ───────── */

    private const val KEY_VIBRATION_ENABLED = "vibration_enabled"

    fun isVibrationEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VIBRATION_ENABLED, true)

    fun setVibrationEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_VIBRATION_ENABLED, enabled) }
    }

    /* ───────── THEME DEFAULTS ───────── */
    // Custom default colors for light and dark mode themes

    private const val THEME_DEFAULTS_CUSTOM = "theme_defaults_custom"

    // Light mode defaults
    private const val THEME_LIGHT_KEY_FILL = "theme_light_key_fill"
    private const val THEME_LIGHT_KEY_TEXT = "theme_light_key_text"
    private const val THEME_LIGHT_SPACE_FILL = "theme_light_space_fill"
    private const val THEME_LIGHT_KEYBOARD_BG = "theme_light_keyboard_bg"

    // Dark mode defaults
    private const val THEME_DARK_KEY_FILL = "theme_dark_key_fill"
    private const val THEME_DARK_KEY_TEXT = "theme_dark_key_text"
    private const val THEME_DARK_SPACE_FILL = "theme_dark_space_fill"
    private const val THEME_DARK_KEYBOARD_BG = "theme_dark_keyboard_bg"

    // Factory defaults
    object FactoryDefaults {
        // Light mode
        const val LIGHT_KEY_FILL = 0xFFF0F0F0.toInt()
        const val LIGHT_KEY_TEXT = 0xFF000000.toInt()
        const val LIGHT_SPACE_FILL = 0xFFD3CAC8.toInt()
        const val LIGHT_KEYBOARD_BG = 0xFFFFFFFF.toInt()

        // Dark mode
        const val DARK_KEY_FILL = 0xFF3E3E3E.toInt()
        const val DARK_KEY_TEXT = 0xFFFFFFFF.toInt()
        const val DARK_SPACE_FILL = 0xFFF5E7E4.toInt()
        const val DARK_KEYBOARD_BG = 0xFF000000.toInt()
    }

    // Light mode getters
    fun getThemeLightKeyFill(context: Context): Int =
        prefs(context).getInt(THEME_LIGHT_KEY_FILL, FactoryDefaults.LIGHT_KEY_FILL)

    fun getThemeLightKeyText(context: Context): Int =
        prefs(context).getInt(THEME_LIGHT_KEY_TEXT, FactoryDefaults.LIGHT_KEY_TEXT)

    fun getThemeLightSpaceFill(context: Context): Int =
        prefs(context).getInt(THEME_LIGHT_SPACE_FILL, FactoryDefaults.LIGHT_SPACE_FILL)

    fun getThemeLightKeyboardBg(context: Context): Int =
        prefs(context).getInt(THEME_LIGHT_KEYBOARD_BG, FactoryDefaults.LIGHT_KEYBOARD_BG)

    // Dark mode getters
    fun getThemeDarkKeyFill(context: Context): Int =
        prefs(context).getInt(THEME_DARK_KEY_FILL, FactoryDefaults.DARK_KEY_FILL)

    fun getThemeDarkKeyText(context: Context): Int =
        prefs(context).getInt(THEME_DARK_KEY_TEXT, FactoryDefaults.DARK_KEY_TEXT)

    fun getThemeDarkSpaceFill(context: Context): Int =
        prefs(context).getInt(THEME_DARK_SPACE_FILL, FactoryDefaults.DARK_SPACE_FILL)

    fun getThemeDarkKeyboardBg(context: Context): Int =
        prefs(context).getInt(THEME_DARK_KEYBOARD_BG, FactoryDefaults.DARK_KEYBOARD_BG)

    // Setters
    fun setThemeLightDefaults(context: Context, keyFill: Int, keyText: Int, spaceFill: Int, keyboardBg: Int) {
        prefs(context).edit {
            putInt(THEME_LIGHT_KEY_FILL, keyFill)
            putInt(THEME_LIGHT_KEY_TEXT, keyText)
            putInt(THEME_LIGHT_SPACE_FILL, spaceFill)
            putInt(THEME_LIGHT_KEYBOARD_BG, keyboardBg)
            putBoolean(THEME_DEFAULTS_CUSTOM, true)
        }
    }

    fun setThemeDarkDefaults(context: Context, keyFill: Int, keyText: Int, spaceFill: Int, keyboardBg: Int) {
        prefs(context).edit {
            putInt(THEME_DARK_KEY_FILL, keyFill)
            putInt(THEME_DARK_KEY_TEXT, keyText)
            putInt(THEME_DARK_SPACE_FILL, spaceFill)
            putInt(THEME_DARK_KEYBOARD_BG, keyboardBg)
            putBoolean(THEME_DEFAULTS_CUSTOM, true)
        }
    }

    fun resetThemeDefaultsToFactory(context: Context) {
        prefs(context).edit {
            remove(THEME_LIGHT_KEY_FILL)
            remove(THEME_LIGHT_KEY_TEXT)
            remove(THEME_LIGHT_SPACE_FILL)
            remove(THEME_LIGHT_KEYBOARD_BG)
            remove(THEME_DARK_KEY_FILL)
            remove(THEME_DARK_KEY_TEXT)
            remove(THEME_DARK_SPACE_FILL)
            remove(THEME_DARK_KEYBOARD_BG)
            remove(THEME_DEFAULTS_CUSTOM)
        }
    }

    // Convenience method to get colors for current mode
    fun getThemeDefaultsForMode(context: Context, isDark: Boolean): ThemeColors {
        return if (isDark) {
            ThemeColors(
                keyFill = getThemeDarkKeyFill(context),
                keyText = getThemeDarkKeyText(context),
                spaceFill = getThemeDarkSpaceFill(context),
                keyboardBg = getThemeDarkKeyboardBg(context)
            )
        } else {
            ThemeColors(
                keyFill = getThemeLightKeyFill(context),
                keyText = getThemeLightKeyText(context),
                spaceFill = getThemeLightSpaceFill(context),
                keyboardBg = getThemeLightKeyboardBg(context)
            )
        }
    }

    data class ThemeColors(
        val keyFill: Int,
        val keyText: Int,
        val spaceFill: Int,
        val keyboardBg: Int
    )

    /* ───────── RGB SMOOTH ───────── */

    private const val RGB_SMOOTH_ENABLED = "rgb_rainbow_enabled"  // Keep old key for compatibility
    private const val RGB_SMOOTH_SPEED = "rgb_rainbow_speed"
    private const val RGB_SMOOTH_SATURATION = "rgb_rainbow_saturation"
    private const val RGB_SMOOTH_BRIGHTNESS = "rgb_rainbow_brightness"

    // Speed is in milliseconds for full cycle (360 degrees of hue)
    const val RGB_SPEED_MIN = 2000      // 2 seconds - very fast
    const val RGB_SPEED_MAX = 60000     // 60 seconds - very slow
    const val RGB_SPEED_DEFAULT = 10000 // 10 seconds - medium

    fun isRgbSmoothEnabled(context: Context): Boolean =
        prefs(context).getBoolean(RGB_SMOOTH_ENABLED, false)

    fun setRgbSmoothEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(RGB_SMOOTH_ENABLED, enabled) }
    }

    fun getRgbSmoothSpeed(context: Context): Int =
        prefs(context).getInt(RGB_SMOOTH_SPEED, RGB_SPEED_DEFAULT)

    fun setRgbSmoothSpeed(context: Context, speedMs: Int) {
        prefs(context).edit { putInt(RGB_SMOOTH_SPEED, speedMs.coerceIn(RGB_SPEED_MIN, RGB_SPEED_MAX)) }
    }

    fun getRgbSmoothSaturation(context: Context): Float =
        prefs(context).getFloat(RGB_SMOOTH_SATURATION, 0.7f)

    fun setRgbSmoothSaturation(context: Context, saturation: Float) {
        prefs(context).edit { putFloat(RGB_SMOOTH_SATURATION, saturation.coerceIn(0.1f, 1.0f)) }
    }

    fun getRgbSmoothBrightness(context: Context): Float =
        prefs(context).getFloat(RGB_SMOOTH_BRIGHTNESS, 0.3f)

    fun setRgbSmoothBrightness(context: Context, brightness: Float) {
        prefs(context).edit { putFloat(RGB_SMOOTH_BRIGHTNESS, brightness.coerceIn(0.1f, 1.0f)) }
    }

    /* ───────── RGB WILD ───────── */

    private const val RGB_WILD_ENABLED = "rgb_wild_enabled"
    private const val RGB_WILD_SPEED = "rgb_wild_speed"
    private const val RGB_WILD_SATURATION = "rgb_wild_saturation"
    private const val RGB_WILD_BRIGHTNESS = "rgb_wild_brightness"

    // Wild mode speed - much faster!
    const val RGB_WILD_SPEED_MIN = 50       // 50ms - insane
    const val RGB_WILD_SPEED_MAX = 1000     // 1 second - chill wild
    const val RGB_WILD_SPEED_DEFAULT = 200  // 200ms - aggressive

    fun isRgbWildEnabled(context: Context): Boolean =
        prefs(context).getBoolean(RGB_WILD_ENABLED, false)

    fun setRgbWildEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(RGB_WILD_ENABLED, enabled) }
    }

    fun getRgbWildSpeed(context: Context): Int =
        prefs(context).getInt(RGB_WILD_SPEED, RGB_WILD_SPEED_DEFAULT)

    fun setRgbWildSpeed(context: Context, speedMs: Int) {
        prefs(context).edit {
            putInt(RGB_WILD_SPEED, speedMs.coerceIn(RGB_WILD_SPEED_MIN, RGB_WILD_SPEED_MAX))
        }
    }

    fun getRgbWildSaturation(context: Context): Float =
        prefs(context).getFloat(RGB_WILD_SATURATION, 1.0f)

    fun setRgbWildSaturation(context: Context, saturation: Float) {
        prefs(context).edit { putFloat(RGB_WILD_SATURATION, saturation.coerceIn(0.3f, 1.0f)) }
    }

    fun getRgbWildBrightness(context: Context): Float =
        prefs(context).getFloat(RGB_WILD_BRIGHTNESS, 0.8f)

    fun setRgbWildBrightness(context: Context, brightness: Float) {
        prefs(context).edit { putFloat(RGB_WILD_BRIGHTNESS, brightness.coerceIn(0.3f, 1.0f)) }
    }

    // Helper to check if any RGB mode is active
    fun isAnyRgbModeEnabled(context: Context): Boolean =
        isRgbSmoothEnabled(context) || isRgbWildEnabled(context)
}