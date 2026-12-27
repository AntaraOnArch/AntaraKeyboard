package com.example.antarakeyboard.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyboardConfig
import com.google.gson.reflect.TypeToken

/**
 * The long-press binds of every key, per key label: one map for the letters, the numeric layout
 * and every symbols page, so a key on several of them (`?`, `.`, the digits of a number row) has
 * the same binds everywhere.
 */
object GlobalLongPressStorage {

    const val PREFS_NAME = "global_lp_prefs"
    // The name is from when it held only the alphabet's keys (older versions and backups read it)
    private const val KEY_BINDS = "global_alphabet_binds"
    /** The numeric and symbols keys had a map of their own before; merged into [KEY_BINDS] on load. */
    private const val KEY_LEGACY_NUMERIC_BINDS = "global_numeric_binds"

    private val gson get() = Json.gson

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveBinds(context: Context, binds: Map<String, List<String>>) {
        prefs(context).edit { putString(KEY_BINDS, gson.toJson(binds)) }
    }

    fun loadBinds(context: Context): Map<String, List<String>> {
        val sp = prefs(context)
        // Also after importing an older backup
        if (sp.contains(KEY_LEGACY_NUMERIC_BINDS)) {
            val merged = mergeBinds(parse(sp.getString(KEY_BINDS, null)), parse(sp.getString(KEY_LEGACY_NUMERIC_BINDS, null)))
            sp.edit {
                putString(KEY_BINDS, gson.toJson(merged))
                remove(KEY_LEGACY_NUMERIC_BINDS)
            }
            return merged
        }
        return parse(sp.getString(KEY_BINDS, null))
    }

    private fun parse(json: String?): Map<String, List<String>> {
        if (json.isNullOrBlank()) return emptyMap()
        val type = object : TypeToken<Map<String, List<String>>>() {}.type
        return runCatching { gson.fromJson<Map<String, List<String>>>(json, type) }.getOrNull().orEmpty()
    }

    /**
     * The alphabet's and the numeric keys' old maps as one: a label in both keeps the alphabet's
     * binds followed by the numeric ones it didn't have, so nothing bound is lost.
     */
    internal fun mergeBinds(
        alphabet: Map<String, List<String>>,
        numeric: Map<String, List<String>>
    ): Map<String, List<String>> = (alphabet.keys + numeric.keys).associateWith { label ->
        (alphabet[label].orEmpty() + numeric[label].orEmpty()).distinct()
    }

    /**
     * Saves the binds of every key in [layout] into the global binds. Keys that are not in this
     * layout (other row counts and pages have other keys) keep their binds; a key whose binds
     * were all removed is stored with an empty list, so it doesn't fall back to the factory binds.
     */
    fun extractAndSaveBinds(context: Context, layout: KeyboardConfig) {
        saveBinds(context, loadBinds(context) + extractBindsFromLayout(layout))
    }

    internal fun extractBindsFromLayout(layout: KeyboardConfig): Map<String, List<String>> =
        (layout.rows.flatMap { it.keys } + layout.specialLeft + layout.specialRight)
            .filter { it.label.isNotBlank() }
            .associate { it.label to it.longPressBindings.toList() }

    /**
     * Applies the global binds to [layout]; [factory] holds the default keys of the same layout
     * id (letters, numeric and symbols pages) whose binds a key never bound gets.
     */
    fun applyBindsToLayout(context: Context, layout: KeyboardConfig, factory: KeyboardConfig): KeyboardConfig {
        val sp = prefs(context)
        if (!sp.contains(KEY_BINDS) && !sp.contains(KEY_LEGACY_NUMERIC_BINDS)) return layout
        return applyBindsToLayout(layout, loadBinds(context), factory)
    }

    /**
     * The global binds are the only truth. A key missing from them gets the factory binds of
     * [factory] (e.g. `" , : ;` on `.`; a label on several of its pages: the first that has
     * any), never the snapshot stored inside [layout], which can still hold letters of a
     * previously used language.
     */
    internal fun applyBindsToLayout(
        layout: KeyboardConfig,
        binds: Map<String, List<String>>,
        factory: KeyboardConfig
    ): KeyboardConfig {
        val factoryBinds = factoryBindsOf(factory)
        fun withBinds(key: KeyConfig) =
            if (key.label.isBlank()) key
            else key.copy(
                longPressBindings = (binds[key.label] ?: factoryBinds[key.label]).orEmpty().toMutableList()
            )

        return layout.copy(
            rows = layout.rows.map { row ->
                row.copy(keys = row.keys.map(::withBinds).toMutableList())
            }.toMutableList(),
            specialLeft = layout.specialLeft.map(::withBinds).toMutableList(),
            specialRight = layout.specialRight.map(::withBinds).toMutableList()
        )
    }

    /** Factory binds per label: the first key of [factory] with that label that has any. */
    private fun factoryBindsOf(factory: KeyboardConfig): Map<String, List<String>> {
        val binds = mutableMapOf<String, List<String>>()
        (factory.rows.flatMap { it.keys } + factory.specialLeft + factory.specialRight).forEach { key ->
            if (key.label.isNotBlank() && binds[key.label].isNullOrEmpty()) binds[key.label] = key.longPressBindings.toList()
        }
        return binds
    }
}
