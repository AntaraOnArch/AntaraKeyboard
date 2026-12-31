package com.example.antarakeyboard.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.antarakeyboard.model.EdgeSlot
import com.example.antarakeyboard.model.KeyShape
import com.example.antarakeyboard.model.KeyboardConfig
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Storage for saved user layouts (keyboard configuration + colors).
 * Allows users to restore their layouts after accidental reset.
 */
object SavedLayoutStorage {

    const val PREFS_NAME = "saved_layouts_prefs"
    private const val KEY_SAVED_LAYOUTS = "saved_layouts"
    private const val MAX_SAVED_LAYOUTS = 5

    private val gson get() = Json.gson

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Represents a complete saved layout configuration
     */
    data class SavedLayout(
        val id: Long = System.currentTimeMillis(),
        val name: String,
        val timestamp: Long = System.currentTimeMillis(),
        // Layout data
        val rowCount: Int,
        val keyShape: String,
        val alphabetLayoutJson: String,
        val numericLayoutJson: String,
        val horizontalCenterLayoutJson: String,
        val edgeSlotsJson: String,
        // Color data
        val keyFill: Int,
        val keyText: Int,
        val backgroundColor: Int,
        val backgroundUseTheme: Boolean,
        val space1Bg: Int,
        val space2Bg: Int,
        val spaceLinked: Boolean,
        val enterBg: Int,
        val enterIcon: Int,
        val sideBg: Int,
        val sideText: Int,
        val sideUseTheme: Boolean,
        // Key height and row spacing sliders. Nullable: layouts saved before these existed
        // have no value (Gson leaves them null) and keep the current slider values on restore.
        val keyScale: Float? = null,
        val rowSpacingDp: Int? = null,
        // False when only theme default colors were in use: the entry is a layout without
        // colors. Null in entries saved before this flag existed (they have colors).
        val hasColors: Boolean? = null,
        // Side button position sliders (dp); null in layouts saved before they existed
        val sideOffsetLeftDp: Int? = null,
        val sideOffsetLeftLandscapeDp: Int? = null,
        val sideOffsetRightDp: Int? = null,
        val sideOffsetRightLandscapeDp: Int? = null,
        // Symbols pages after the numeric layout (JSON list); null in layouts saved before they
        // existed (the current ones then stay)
        val symbolPagesJson: String? = null,
        // Landscape key height; null in layouts saved before it had its own (keyScale was both)
        val keyScaleLandscape: Float? = null,
        // Where the numeric layout and symbols pages belong (a classic shape has pages with and
        // without the number row, ClassicLayouts.pagesId); null in layouts saved before: the layout id
        val pagesId: Int? = null
    ) {
        /** Whether the color fields hold colors worth restoring. */
        val includesColors: Boolean get() = hasColors != false
    }

    /**
     * Get all saved layouts
     */
    fun getSavedLayouts(context: Context): List<SavedLayout> {
        val json = prefs(context).getString(KEY_SAVED_LAYOUTS, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SavedLayout>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Saves the current layout; [includeColors] false marks the entry as layout only
     * (its color fields are then just the drawn theme colors, never applied).
     */
    fun saveCurrentLayout(context: Context, name: String, includeColors: Boolean = true): SavedLayout {
        val rowCount = KeyboardPrefs.getRowCount(context)
        // A classic shape keeps its layouts under its own id (the row count stays the other shapes')
        val layoutId = KeyboardPrefs.getLayoutId(context)
        // The pages in use: a classic shape's with or without the number row
        val pagesId = KeyboardPrefs.getPagesId(context)
        // Store the colors as they are drawn (theme or custom), so a restore looks the same
        val isDark = PrefsManager.isDarkMode(context)
        val (keyFill, keyText) = KeyboardPrefs.resolveKeyColors(context, isDark)
        val (space1, space2) = KeyboardPrefs.resolveSpaceColors(context, isDark)

        val savedLayout = SavedLayout(
            name = name,
            rowCount = rowCount,
            keyShape = KeyboardPrefs.getShape(context).name,
            alphabetLayoutJson = gson.toJson(LayoutStorage.loadAlphabet(context, layoutId)),
            numericLayoutJson = gson.toJson(LayoutStorage.loadNumeric(context, pagesId)),
            horizontalCenterLayoutJson = gson.toJson(LayoutStorage.loadHorizontal(context, layoutId)),
            edgeSlotsJson = gson.toJson(EdgeSlotsStorage.load(context)),
            keyFill = keyFill,
            keyText = keyText,
            // Dark / Light / Transparent are stored as their resolved color
            backgroundColor = KeyboardPrefs.resolveKeyboardBackground(context, PrefsManager.isDarkMode(context)),
            backgroundUseTheme = KeyboardPrefs.getBackgroundUseTheme(context),
            space1Bg = space1,
            space2Bg = space2,
            spaceLinked = space1 == space2,
            enterBg = KeyboardPrefs.getEnterBg(context),
            enterIcon = KeyboardPrefs.getEnterIcon(context),
            sideBg = KeyboardPrefs.getSideButtonsBg(context),
            sideText = KeyboardPrefs.getSideButtonsTextColor(context),
            sideUseTheme = KeyboardPrefs.getSideButtonsUseThemeBg(context),
            keyScale = KeyboardPrefs.getKeyScale(context, landscape = false),
            rowSpacingDp = KeyboardPrefs.getRowSpacingDp(context),
            hasColors = includeColors,
            sideOffsetLeftDp = KeyboardPrefs.getSideOffsetDp(context, EdgePos.Side.LEFT, landscape = false),
            sideOffsetLeftLandscapeDp = KeyboardPrefs.getSideOffsetDp(context, EdgePos.Side.LEFT, landscape = true),
            sideOffsetRightDp = KeyboardPrefs.getSideOffsetDp(context, EdgePos.Side.RIGHT, landscape = false),
            sideOffsetRightLandscapeDp = KeyboardPrefs.getSideOffsetDp(context, EdgePos.Side.RIGHT, landscape = true),
            symbolPagesJson = LayoutStorage.symbolPagesJson(context, pagesId),
            keyScaleLandscape = KeyboardPrefs.getKeyScale(context, landscape = true),
            pagesId = pagesId
        )

        addLayout(context, savedLayout)
        return savedLayout
    }

    /** Puts [savedLayout] first in the list, keeping at most [MAX_SAVED_LAYOUTS]. */
    fun addLayout(context: Context, savedLayout: SavedLayout) {
        val layouts = getSavedLayouts(context).toMutableList()

        // Add new layout at the beginning
        layouts.add(0, savedLayout)

        // Keep only last MAX_SAVED_LAYOUTS
        while (layouts.size > MAX_SAVED_LAYOUTS) {
            layouts.removeAt(layouts.lastIndex)
        }

        prefs(context).edit { putString(KEY_SAVED_LAYOUTS, gson.toJson(layouts)) }
    }

    /**
     * Restores the layout of [savedLayout] (rows, shape, letters, all symbols pages, horizontal,
     * side buttons, key height, row spacing); [withColors] also applies its colors, if it has any.
     */
    fun restoreLayout(context: Context, savedLayout: SavedLayout, withColors: Boolean) {
        // Restore row count and shape
        KeyboardPrefs.setRowCount(context, savedLayout.rowCount)
        val shape = KeyShape.valueOf(savedLayout.keyShape)
        KeyboardPrefs.setShape(context, shape)
        val layoutId = ClassicLayouts.layoutId(shape, savedLayout.rowCount)
        // The pages go back where they were saved from (with or without the number row)
        val pagesId = savedLayout.pagesId?.takeIf { ClassicLayouts.layoutIdOfPages(it) == layoutId } ?: layoutId

        // Restore layouts
        val alphabetLayout: KeyboardConfig = gson.fromJson(
            savedLayout.alphabetLayoutJson,
            KeyboardConfig::class.java
        )
        val numericLayout: KeyboardConfig = gson.fromJson(
            savedLayout.numericLayoutJson,
            KeyboardConfig::class.java
        )
        val horizontalCenterLayout: KeyboardConfig = gson.fromJson(
            savedLayout.horizontalCenterLayoutJson,
            KeyboardConfig::class.java
        )

        LayoutStorage.saveAlphabet(context, layoutId, alphabetLayout)
        LayoutStorage.saveNumeric(context, pagesId, numericLayout)
        LayoutStorage.saveHorizontal(context, layoutId, horizontalCenterLayout)
        savedLayout.symbolPagesJson?.let { LayoutStorage.restoreSymbolPagesJson(context, pagesId, it) }

        // Key height and row spacing sliders (absent in layouts saved before they existed)
        savedLayout.keyScale?.let { KeyboardPrefs.setKeyScale(context, landscape = false, it) }
        (savedLayout.keyScaleLandscape ?: savedLayout.keyScale)?.let {
            KeyboardPrefs.setKeyScale(context, landscape = true, it)
        }
        savedLayout.rowSpacingDp?.let { KeyboardPrefs.setRowSpacingDp(context, it) }
        savedLayout.sideOffsetLeftDp?.let { KeyboardPrefs.setSideOffsetDp(context, EdgePos.Side.LEFT, false, it) }
        savedLayout.sideOffsetLeftLandscapeDp?.let { KeyboardPrefs.setSideOffsetDp(context, EdgePos.Side.LEFT, true, it) }
        savedLayout.sideOffsetRightDp?.let { KeyboardPrefs.setSideOffsetDp(context, EdgePos.Side.RIGHT, false, it) }
        savedLayout.sideOffsetRightLandscapeDp?.let { KeyboardPrefs.setSideOffsetDp(context, EdgePos.Side.RIGHT, true, it) }

        // Restore edge slots
        val edgeSlotsType = object : TypeToken<List<EdgeSlot>>() {}.type
        val edgeSlots: List<EdgeSlot> = gson.fromJson(savedLayout.edgeSlotsJson, edgeSlotsType)
        EdgeSlotsStorage.save(context, edgeSlots)

        if (withColors) applyColors(context, savedLayout)
    }

    /** Applies only the colors of a saved layout to the keyboard (layout and shape stay as they are). */
    fun applyColors(context: Context, savedLayout: SavedLayout) {
        if (!savedLayout.includesColors) return
        KeyboardPrefs.setKeysColors(context, savedLayout.keyFill, savedLayout.keyText, true)
        KeyboardPrefs.setBackgroundColor(context, savedLayout.backgroundColor, savedLayout.backgroundUseTheme)
        KeyboardPrefs.setSpaceColors(context, savedLayout.space1Bg, savedLayout.space2Bg, savedLayout.spaceLinked)
        KeyboardPrefs.setEnterColors(context, savedLayout.enterBg, savedLayout.enterIcon)
        KeyboardPrefs.setSideButtonsColors(context, savedLayout.sideBg, savedLayout.sideText, savedLayout.sideUseTheme)
    }

    /**
     * Delete a saved layout by ID
     */
    fun deleteLayout(context: Context, layoutId: Long) {
        val layouts = getSavedLayouts(context).toMutableList()
        layouts.removeAll { it.id == layoutId }
        prefs(context).edit { putString(KEY_SAVED_LAYOUTS, gson.toJson(layouts)) }
    }

    /**
     * Rename a saved layout
     */
    fun renameLayout(context: Context, layoutId: Long, newName: String) {
        val layouts = getSavedLayouts(context).toMutableList()
        val index = layouts.indexOfFirst { it.id == layoutId }
        if (index >= 0) {
            layouts[index] = layouts[index].copy(name = newName)
            prefs(context).edit { putString(KEY_SAVED_LAYOUTS, gson.toJson(layouts)) }
        }
    }

    /**
     * Update colors of a saved layout
     */
    fun updateLayoutColors(
        context: Context,
        layoutId: Long,
        keyFill: Int,
        keyText: Int,
        spaceBg: Int,
        enterBg: Int,
        enterIcon: Int,
        backgroundColor: Int
    ) {
        val layouts = getSavedLayouts(context).toMutableList()
        val index = layouts.indexOfFirst { it.id == layoutId }
        if (index >= 0) {
            layouts[index] = layouts[index].copy(
                keyFill = keyFill,
                keyText = keyText,
                space1Bg = spaceBg,
                space2Bg = spaceBg,
                enterBg = enterBg,
                enterIcon = enterIcon,
                backgroundColor = backgroundColor,
                // Edited colors are colors worth keeping
                hasColors = true
            )
            prefs(context).edit { putString(KEY_SAVED_LAYOUTS, gson.toJson(layouts)) }
        }
    }

    /**
     * Format timestamp for display
     */
    fun formatTimestamp(timestamp: Long): String {
        // Date/time order and separators follow the device locale
        val format = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
        return format.format(java.util.Date(timestamp))
    }
}
