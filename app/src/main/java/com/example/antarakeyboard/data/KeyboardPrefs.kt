package com.example.antarakeyboard.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.antarakeyboard.extensions.blend
import com.example.antarakeyboard.extensions.luminance
import com.example.antarakeyboard.model.KeyShape

/**
 * The settings in `keyboard_prefs`: key height, row spacing, side button positions, shape, row
 * count and number row, colors (keys, space, Enter, side buttons, background, theme defaults),
 * RGB themes, the switches and the default long-press letters of the language. The layouts kept in
 * the same file are [LayoutStorage]'s.
 */
object KeyboardPrefs {

    const val PREFS_NAME = "keyboard_prefs"

    private const val KEY_SHAPE = "key_shape"
    // 5: per-language Latin letters, Cyrillic scripts bind only their special letters
    private const val LONG_PRESS_DEFAULTS_VERSION = 6
    private const val KEY_LONG_PRESS_DEFAULTS_LANGUAGE = "long_press_defaults_language"
    private const val KEY_LONG_PRESS_DEFAULTS_VERSION = "long_press_defaults_version"

    private const val SPACE_LINKED = "space_linked"
    private const val SPACE1_BG = "space1_bg"
    private const val SPACE2_BG = "space2_bg"

    private const val ENTER_BG = "enter_bg"
    private const val ENTER_ICON = "enter_icon"

    private const val KEY_ROW_COUNT = "row_count"

    private const val KEY_SELECTED_LONG_PRESS_PRESET = "selected_long_press_preset"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /* ───────── KEY SIZE ───────── */

    private const val KEY_SCALE = "key_scale"
    private const val KEY_SCALE_LANDSCAPE = "key_scale_landscape"

    /**
     * Key height factor of portrait or [landscape] (1.0 = default), from the main app sliders or
     * the keyboard's height handle. Landscape uses the portrait value until it has its own (both
     * orientations shared `key_scale` before).
     */
    fun getKeyScale(context: Context, landscape: Boolean): Float {
        val sp = prefs(context)
        val portrait = sp.getFloat(KEY_SCALE, 1f)
        return if (landscape) sp.getFloat(KEY_SCALE_LANDSCAPE, portrait) else portrait
    }

    fun setKeyScale(context: Context, landscape: Boolean, scale: Float) {
        val sp = prefs(context)
        // Landscape keeps the height it had while it followed portrait
        val inherited = getKeyScale(context, landscape = true)
        sp.edit {
            if (!landscape && !sp.contains(KEY_SCALE_LANDSCAPE)) putFloat(KEY_SCALE_LANDSCAPE, inherited)
            putFloat(if (landscape) KEY_SCALE_LANDSCAPE else KEY_SCALE, scale)
        }
    }

    /** Prefs keys of the key height (the main app follows changes made on the keyboard). */
    val KEY_SCALE_KEYS = setOf(KEY_SCALE, KEY_SCALE_LANDSCAPE)

    fun registerListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).registerOnSharedPreferenceChangeListener(listener)

    fun unregisterListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)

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
            remove(KEY_SCALE_LANDSCAPE)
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

    /**
     * Id the numeric layout and the symbols pages in use are stored under: the layout id, but a
     * classic shape has its own pages with and without the number row ([ClassicLayouts.pagesId]).
     */
    fun getPagesId(context: Context): Int =
        ClassicLayouts.pagesId(getLayoutId(context), isNumberRowEnabled(context, getShape(context)))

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

    /** Side buttons with the theme colors have no fill: the bare icon on the keyboard background. */
    const val THEME_SIDE_FILL = 0x00000000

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

    /**
     * Fill of the quiet keys – side buttons with the theme colors, the cells of the landscape
     * island: the keys' color sunk into the keyboard background, so they stand back from the keys.
     * An animated (RGB) background counts as the theme background it is drawn over.
     */
    fun resolveQuietFill(context: Context, isDark: Boolean): Int {
        val bg = if (isAnyRgbModeEnabled(context)) getThemeDefaultsForMode(context, isDark).keyboardBg
        else resolveKeyboardBackground(context, isDark)
        return quietFill(bg, resolveKeyColors(context, isDark).first)
    }

    /**
     * [resolveQuietFill] of given colors (also the saved layouts' preview). Light keys go further
     * toward the background: a light background is close to white, a quarter of the way would not show.
     */
    fun quietFill(background: Int, keyFill: Int): Int =
        blend(background, keyFill, if (luminance(keyFill) > 0.6) QUIET_LIGHT_RATIO else QUIET_RATIO)

    private const val QUIET_RATIO = 0.75f
    private const val QUIET_LIGHT_RATIO = 0.5f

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

    /** Forgets every key's own colors (Reset colors): of all pages and layouts, colors are not per layout. */
    fun clearAllKeyIndividualColors(context: Context) {
        val sp = prefs(context)
        val keys = sp.all.keys.filter { it.startsWith(KEY_INDIVIDUAL_COLORS_PREFIX) }
        sp.edit { keys.forEach { remove(it) } }
    }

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

    /* ───────── LONG PRESS DEFAULTS ───────── */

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

        GlobalLongPressStorage.saveBinds(
            context,
            LongPressPresets.mergeDefaults(GlobalLongPressStorage.loadBinds(context), oldDefaults, newDefaults)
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

        GlobalLongPressStorage.saveBinds(
            context,
            LongPressPresets.mergeDefaults(GlobalLongPressStorage.loadBinds(context), oldDefaults, newDefaults)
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

    /* ───────── AUTO-CAPITALIZATION ───────── */

    private const val KEY_AUTO_CAPS = "auto_capitalization"

    /** A capital where the field asks for one, e.g. at a sentence start (off by default). */
    fun isAutoCapsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_CAPS, false)

    fun setAutoCapsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_AUTO_CAPS, enabled) }
    }

    /* ───────── VIBRATION ───────── */

    private const val KEY_VIBRATION_ENABLED = "vibration_enabled"
    private const val KEY_VIBRATION_STRENGTH = "vibration_strength"

    fun isVibrationEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VIBRATION_ENABLED, true)

    fun setVibrationEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_VIBRATION_ENABLED, enabled) }
    }

    /** Vibration strength slider, in percent ([VibrationStrength]). */
    fun getVibrationStrength(context: Context): Int = VibrationStrength.clamp(
        prefs(context).getInt(KEY_VIBRATION_STRENGTH, VibrationStrength.DEFAULT)
    )

    fun setVibrationStrength(context: Context, percent: Int) {
        prefs(context).edit { putInt(KEY_VIBRATION_STRENGTH, VibrationStrength.clamp(percent)) }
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
        // Light mode: white keys on a light gray background, so the keys stand out
        const val LIGHT_KEY_FILL = 0xFFFFFFFF.toInt()
        const val LIGHT_KEY_TEXT = 0xFF000000.toInt()
        const val LIGHT_SPACE_FILL = 0xFFD3CAC8.toInt()
        const val LIGHT_KEYBOARD_BG = 0xFFE5E6EA.toInt()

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