package com.example.antarakeyboard.data

import android.content.Context
import androidx.core.content.edit
import com.example.antarakeyboard.model.EdgeActionType
import com.example.antarakeyboard.model.EdgeSlot
import org.json.JSONArray
import org.json.JSONObject

object EdgeSlotsStorage {
    const val SP_NAME = "edge_slots"

    /*
     * rowCount below is the layout id (KeyboardPrefs.getLayoutId): 3 / 4 / 5 or a classic shape.
     * Side buttons belong to the row count, not the shape: hexagon, triangle, circle and cube of
     * one row count share one set, and Classic-2 shares the 5-row set (both have 6 places, left
     * and right beside 3 rows). Classic-1 has none. While the shared set was never changed every
     * shape shows its own default ([defaultSlots]: Classic-2 has Shift and ⌫ beside its third row).
     */
    internal fun keyForRowCount(rowCount: Int): String {
        return when (normalizeRowCount(rowCount)) {
            3 -> "edge_slots_config_3"
            4 -> "edge_slots_config_4"
            ClassicLayouts.LAYOUT_CLASSIC_NUMBERS -> "edge_slots_config_classic_numbers"
            else -> KEY_5
        }
    }

    private const val KEY_5 = "edge_slots_config_5"

    /** Classic-2's own set before it shared the 5-row one; taken over while 5 rows have none. */
    private const val LEGACY_CLASSIC_KEY = "edge_slots_config_classic"

    /**
     * Set once the sets saved before they were shared are cleaned up: one equal to its defaults
     * (the old Reset layout wrote them) was never changed, so it is forgotten and every shape
     * sharing it shows its own default again.
     */
    private const val SHARED_SETS_MIGRATED = "edge_slots_shared_v1"

    private fun migrateSharedSets(ctx: Context) {
        val sp = ctx.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE)
        if (sp.getBoolean(SHARED_SETS_MIGRATED, false)) return
        sp.edit {
            listOf(3, 4, 5).forEach { rows ->
                val key = keyForRowCount(rows)
                val stored = sp.getString(key, null)?.let { parse(it, rows) }
                if (stored == defaultSlots(rows)) remove(key)
            }
            putBoolean(SHARED_SETS_MIGRATED, true)
        }
    }

    private fun normalizeRowCount(rowCount: Int): Int {
        return when (rowCount) {
            // Classic-2 is a 5-row set (same places), Classic-1 has no side buttons
            ClassicLayouts.LAYOUT_CLASSIC -> 5
            3, 4, 5, ClassicLayouts.LAYOUT_CLASSIC_NUMBERS -> rowCount
            else -> 5
        }
    }

    /** Number of side button slots of a layout id. */
    fun slotCountForRowCount(rowCount: Int): Int {
        val id = normalizeRowCount(rowCount)
        if (id == ClassicLayouts.LAYOUT_CLASSIC_NUMBERS) return 0
        return when (id) {
            3 -> 3
            4 -> 4
            else -> 6
        }
    }

    private fun fixedSideForIndex(rowCount: Int, index: Int): EdgePos.Side {
        return when (normalizeRowCount(rowCount)) {
            4 -> when (index) {
                0 -> EdgePos.Side.RIGHT   // row 1
                1 -> EdgePos.Side.LEFT    // row 2
                2 -> EdgePos.Side.RIGHT   // row 3
                else -> EdgePos.Side.LEFT // row 4
            }

            3 -> when (index) {
                0 -> EdgePos.Side.LEFT
                1 -> EdgePos.Side.RIGHT
                else -> EdgePos.Side.LEFT
            }

            else -> if (index % 2 == 0) EdgePos.Side.LEFT else EdgePos.Side.RIGHT
        }
    }

    fun defaultSlots(rowCount: Int): List<EdgeSlot> {
        if (rowCount == ClassicLayouts.LAYOUT_CLASSIC) {
            // Shift and ⌫ beside the third row, like a phone keyboard
            return (0 until 6).map { index ->
                val type = when (index) {
                    4 -> EdgeActionType.SHIFT
                    5 -> EdgeActionType.BACKSPACE
                    else -> EdgeActionType.NONE
                }
                EdgeSlot(index, fixedSideForIndex(rowCount, index), type)
            }
        }
        return when (normalizeRowCount(rowCount)) {
            ClassicLayouts.LAYOUT_CLASSIC_NUMBERS -> emptyList()

            3 -> listOf(
                // preview-safe defaults while 3-row is not finished yet
                EdgeSlot(0, EdgePos.Side.LEFT, EdgeActionType.BACKSPACE),
                EdgeSlot(1, EdgePos.Side.RIGHT, EdgeActionType.SHIFT),
                EdgeSlot(2, EdgePos.Side.LEFT, EdgeActionType.NONE),
            )

            4 -> listOf(
                EdgeSlot(0, EdgePos.Side.RIGHT, EdgeActionType.BACKSPACE),
                EdgeSlot(1, EdgePos.Side.LEFT, EdgeActionType.SHIFT),
                EdgeSlot(2, EdgePos.Side.RIGHT, EdgeActionType.NONE),
                EdgeSlot(3, EdgePos.Side.LEFT, EdgeActionType.NONE),
            )

            else -> listOf(
                EdgeSlot(0, EdgePos.Side.LEFT, EdgeActionType.SHIFT),
                EdgeSlot(1, EdgePos.Side.RIGHT, EdgeActionType.BACKSPACE),
                EdgeSlot(2, EdgePos.Side.LEFT, EdgeActionType.NONE),
                EdgeSlot(3, EdgePos.Side.RIGHT, EdgeActionType.NONE),
                EdgeSlot(4, EdgePos.Side.LEFT, EdgeActionType.NONE),
                EdgeSlot(5, EdgePos.Side.RIGHT, EdgeActionType.NONE),
            )
        }
    }

    fun load(ctx: Context): List<EdgeSlot> {
        migrateSharedSets(ctx)
        val layoutId = KeyboardPrefs.getLayoutId(ctx)
        val key = keyForRowCount(layoutId)

        val sp = ctx.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE)
        val json = sp.getString(key, null)
            ?: sp.getString(LEGACY_CLASSIC_KEY, null)?.takeIf { key == KEY_5 }
            ?: return defaultSlots(layoutId)
        return parse(json, layoutId) ?: defaultSlots(layoutId)
    }

    /** Stored slots of a set, or null when they are broken or not as many as the set has. */
    private fun parse(json: String, layoutId: Int): List<EdgeSlot>? {
        val rowCount = normalizeRowCount(layoutId)
        val expectedCount = slotCountForRowCount(rowCount)
        return try {
            val arr = JSONArray(json)
            val out = mutableListOf<EdgeSlot>()

            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val index = o.optInt("index", -1)
                val type = EdgeActionType.valueOf(o.getString("type"))
                val value = if (o.has("value") && !o.isNull("value")) {
                    o.getString("value")
                } else {
                    null
                }

                if (index !in 0 until expectedCount) continue

                out.add(
                    EdgeSlot(
                        index = index,
                        side = fixedSideForIndex(rowCount, index),
                        type = type,
                        value = value
                    )
                )
            }

            if (out.size != expectedCount) null else out.sortedBy { it.index }
        } catch (_: Throwable) {
            null
        }
    }

    fun save(ctx: Context, slots: List<EdgeSlot>) {
        migrateSharedSets(ctx)
        val layoutId = KeyboardPrefs.getLayoutId(ctx)
        val rowCount = normalizeRowCount(layoutId)
        val key = keyForRowCount(rowCount)
        val expectedCount = slotCountForRowCount(rowCount)

        val normalized = if (slots.size == expectedCount) {
            slots
        } else {
            defaultSlots(layoutId)
        }.sortedBy { it.index }
            .mapIndexed { index, slot ->
                slot.copy(
                    index = index,
                    side = fixedSideForIndex(rowCount, index)
                )
            }

        val arr = JSONArray()
        normalized.forEach { slot ->
            val o = JSONObject()
            o.put("index", slot.index)
            o.put("side", slot.side.name)
            o.put("type", slot.type.name)
            if (slot.value != null) {
                o.put("value", slot.value)
            } else {
                o.put("value", JSONObject.NULL)
            }
            arr.put(o)
        }

        ctx.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE)
            .edit {
                putString(key, arr.toString())
                // The 5-row set has taken Classic-2's old one over
                if (key == KEY_5) remove(LEGACY_CLASSIC_KEY)
            }
    }

    /** Back to the defaults: the set is forgotten, so every shape sharing it shows its own default. */
    fun reset(ctx: Context) {
        val key = keyForRowCount(KeyboardPrefs.getLayoutId(ctx))
        ctx.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE).edit {
            remove(key)
            if (key == KEY_5) remove(LEGACY_CLASSIC_KEY)
        }
    }

}