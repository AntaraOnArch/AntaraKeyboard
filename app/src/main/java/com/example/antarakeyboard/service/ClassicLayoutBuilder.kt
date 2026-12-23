package com.example.antarakeyboard.service

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.example.antarakeyboard.data.ClassicLayouts
import com.example.antarakeyboard.data.EdgePos
import com.example.antarakeyboard.data.NumericPages
import com.example.antarakeyboard.extensions.dp
import com.example.antarakeyboard.model.EdgeSlot
import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyShape
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.RowConfig
import com.example.antarakeyboard.ui.KeyView
import kotlin.math.roundToInt

/**
 * Classic layouts ([KeyShape.CLASSIC], [KeyShape.CLASSIC_NUMBERS]) in both orientations:
 * full-width rows, centered, every key as wide as the default layout's key in its place
 * ([ClassicLayouts.slotLabels], [ClassicLayouts.keyWidths]), space pieces next to each other
 * drawn as one space key ([ClassicLayouts.mergedKeys]), and every page as tall as the alphabet
 * ([ClassicLayouts.pageKeyHeight]).
 * Side buttons sit at the ends of their row (same look as on the other shapes: no key, just the
 * icon), so the row makes room for them; the keys get narrower rather than buttons over the edge.
 */
internal class ClassicLayoutBuilder(
    private val context: Context,
    private val host: Host
) {
    /** What the builder needs from the keyboard service. */
    interface Host {
        val keyboardContainer: LinearLayout
        val currentShape: KeyShape
        /** Rows of the active layout (alphabet or numeric, with edge keys applied). */
        val currentRows: List<RowConfig>
        val landscape: Boolean
        fun availableWidthPx(): Int
        /** Key height slider factor (1 = default). */
        fun keyHeightFactor(): Float
        fun rowSpacingPx(): Int
        /** Side buttons of the layout that are not empty. */
        fun sideSlots(): List<EdgeSlot>
        /** Shown row of the first letter row: 1 when a number row is shown above it. */
        fun sideSlotRowOffset(): Int
        /** Default layout of the shown page, rows as shown: a key is as wide as its key there. */
        fun slotLayout(): KeyboardConfig?
        /** Rows the alphabet shows; every page is drawn as tall as the alphabet. */
        fun alphabetRowCount(): Int
        fun createKey(key: KeyConfig): KeyView
        /** Colors special keys; returns the next space index. */
        fun applySpecialKeyColors(kv: KeyView, key: KeyConfig, spaceIndex: Int): Int
        /** Side button colors with a thin outline on a key (Shift / ⌫ inside a row). */
        fun styleAsSideButton(kv: KeyView)
        /** A side button view, looking and acting like every other side button. */
        fun createSideButton(slot: EdgeSlot): View
    }

    private class Line(
        val keys: List<KeyConfig>,
        /** Labels that give the keys their widths (the default layout's keys in their places). */
        val widthLabels: List<String>,
        val left: EdgeSlot?,
        val right: EdgeSlot?
    )

    fun build() {
        val shape = host.currentShape
        val slots = host.sideSlots()
        val rowOffset = host.sideSlotRowOffset()
        fun slot(row: Int, side: EdgePos.Side) =
            slots.firstOrNull { ClassicLayouts.sideSlotRow(it.index, rowOffset) == row && it.side == side }

        // A width belongs to the place: a swapped space or letter takes the width of its new place
        val placeLabels = ClassicLayouts.slotLabels(
            host.currentRows.map { row -> row.keys.map { it.label } },
            host.slotLayout()
        )
        val lines = host.currentRows.mapIndexed { rowIndex, row ->
            // Shift / ⌫ on a side button leave a placeholder in the row that takes no room
            val kept = row.keys.indices.filterNot { row.keys[it].longPressBindings.contains(KeyMarkers.EDGE_GHOST) }
            Line(
                kept.map { row.keys[it] },
                kept.map { placeLabels[rowIndex][it] },
                slot(rowIndex, EdgePos.Side.LEFT),
                slot(rowIndex, EdgePos.Side.RIGHT)
            )
        }
        // The widest row sets the key size; the space's place stretches every row to the full width
        val (units, widths) = ClassicLayouts.layoutWidths(shape, lines.map { line ->
            ClassicLayouts.RowSpec(
                line.widthLabels,
                listOfNotNull(line.left, line.right).size * ClassicLayouts.SIDE_BUTTON_UNITS
            )
        })
        val unitPx = host.availableWidthPx() / units
        val baseHeightDp = if (host.landscape) LANDSCAPE_KEY_HEIGHT_DP else PORTRAIT_KEY_HEIGHT_DP
        val rowGap = ROW_GAP_DP.dp(context) + host.rowSpacingPx()
        // A numeric page with more (or fewer) rows than the alphabet gets shorter (taller) keys
        val keyH = ClassicLayouts.pageKeyHeight(
            (baseHeightDp.dp(context) * host.keyHeightFactor()).roundToInt(),
            rowGap,
            host.alphabetRowCount(),
            lines.size
        )

        var spaceIndex = 0
        lines.forEachIndexed { rowIndex, line ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_HORIZONTAL
                clipChildren = false
                clipToPadding = false
            }

            fun add(kv: KeyView, widthUnits: Float) {
                row.addView(kv, LinearLayout.LayoutParams((unitPx * widthUnits).roundToInt(), keyH))
            }

            fun addSide(slot: EdgeSlot) {
                row.addView(
                    host.createSideButton(slot),
                    LinearLayout.LayoutParams((unitPx * ClassicLayouts.SIDE_BUTTON_UNITS).roundToInt(), keyH)
                )
            }

            line.left?.let(::addSide)
            ClassicLayouts.mergedKeys(line.keys.map { it.label }, widths[rowIndex]).forEach { (i, width) ->
                val key = line.keys[i]
                val kv = prepare(host.createKey(key), key)
                spaceIndex = host.applySpecialKeyColors(kv, key, spaceIndex)
                // Shift and ⌫ in the row look like side buttons, outlined so the key stays visible;
                // Classic-1's page switch sits in Shift's place and looks like it
                if (key.label in SIDE_LOOK_LABELS ||
                    (shape == KeyShape.CLASSIC_NUMBERS && key.label in NumericPages.PAGE_SWITCH)
                ) {
                    kv.tinted = false
                    host.styleAsSideButton(kv)
                }
                add(kv, width)
            }
            line.right?.let(::addSide)

            host.keyboardContainer.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (rowIndex > 0) topMargin = rowGap
                }
            )
        }
    }

    /**
     * Classic keys fill their box: no square forcing, the slider sets the height itself.
     * The thin Shift arrow is drawn bigger, as on a side button.
     */
    private fun prepare(kv: KeyView, key: KeyConfig): KeyView = kv.apply {
        forceSquare = false
        heightStretch = 1f
        if (key.label == "⇧") textSize = if (host.landscape) SHIFT_TEXT_SP_LANDSCAPE else SHIFT_TEXT_SP
    }

    private companion object {
        const val PORTRAIT_KEY_HEIGHT_DP = 50
        const val LANDSCAPE_KEY_HEIGHT_DP = 40
        /** Extra space between rows; the rounded keys already leave a small gap. */
        const val ROW_GAP_DP = 2
        val SIDE_LOOK_LABELS = setOf("⇧", "⌫")
        const val SHIFT_TEXT_SP = 22f
        const val SHIFT_TEXT_SP_LANDSCAPE = 18f
    }
}
