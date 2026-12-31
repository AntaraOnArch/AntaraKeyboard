package com.example.antarakeyboard.service

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import com.example.antarakeyboard.extensions.dp
import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyShape
import com.example.antarakeyboard.model.KeyboardConfig
import com.example.antarakeyboard.model.SpaceKeys
import com.example.antarakeyboard.ui.KeyView

/**
 * Portrait rows of the hexagon, triangle, circle and cube shapes: every row's keys at the tuned
 * size ([Host.computeRowSizing]), hexagon rows of 3 and 4 interlocked as a honeycomb (every
 * second row shifted by half a key), triangles alternating up and down, and the tuned per-shape
 * row shifts and overlaps; the Row spacing slider adds between rows. Space keys next to each
 * other are one key over their places ([SpaceKeys]). Landscape and the classic
 * shapes have their own builders.
 */
internal class PortraitLayoutBuilder(
    private val context: Context,
    private val host: Host
) {
    /** What the builder needs from the keyboard service. */
    interface Host {
        val keyboardContainer: LinearLayout
        val currentShape: KeyShape
        /** The active layout (alphabet or a symbols page, with edge keys applied). */
        val currentConfig: KeyboardConfig
        /** Row count of the layout (3 / 4 / 5). */
        val rowCount: Int
        fun availableWidthPx(): Int
        fun computeRowSizing(count: Int, availW: Int): KeySizing.RowSizing
        fun rowSpacingPx(): Int
        fun createKey(key: KeyConfig): KeyView
        /** Colors special keys; returns the next space index. */
        fun applySpecialKeyColors(kv: KeyView, key: KeyConfig, spaceIndex: Int): Int
    }

    private val Int.px get() = dp(context)

    private val KeyShape.isHex
        get() = this == KeyShape.HEX || this == KeyShape.HEX_TALL ||
            this == KeyShape.HEX_HALF_LEFT || this == KeyShape.HEX_HALF_RIGHT

    /** Adds the rows of the active layout to the keyboard container. */
    fun build() {
        val cfg = host.currentConfig
        var spaceIndex = 0
        var rowIndex = 0
        (listOf(cfg.specialLeft).filter { it.isNotEmpty() } + cfg.rows.map { it.keys } +
            listOf(cfg.specialRight).filter { it.isNotEmpty() }).forEach { keys ->
            spaceIndex = buildRow(keys, rowIndex, spaceIndex)
            rowIndex++
        }
    }

    /** One row; [rowIndex] counts every row given to the container. Returns the next space index. */
    private fun buildRow(keys: List<KeyConfig>, rowIndex: Int, firstSpaceIndex: Int): Int {
        val rowKeys = keys.filterNot { key -> key.longPressBindings.contains(KeyMarkers.EDGE_GHOST) }
        if (rowKeys.isEmpty()) return firstSpaceIndex

        val sizing = host.computeRowSizing(rowKeys.size, host.availableWidthPx())
        val rows = host.rowCount
        val shape = host.currentShape

        val vPad = when {
            shape == KeyShape.TRIANGLE -> 0
            shape.isHex -> if (rows == 3) 3.px else 1.px
            else -> 2.px
        }

        val honeycomb = shape.isHex && (rows == 3 || rows == 4)
        val honeycombShift = when {
            !honeycomb -> 0
            rows == 3 -> (sizing.keyW * 0.42f).toInt()
            else -> (sizing.keyW * 0.50f).toInt()
        }
        val shiftedRow = honeycomb && rowIndex % 2 == 1

        val leftPad = when (rows) {
            4 -> if (shiftedRow) {
                (sizing.outerPadPx + honeycombShift - 6.px).coerceAtLeast(0)
            } else {
                (sizing.outerPadPx - 6.px).coerceAtLeast(0)
            }

            3 -> if (shiftedRow) {
                (sizing.outerPadPx + honeycombShift - 6.px).coerceAtLeast(0)
            } else {
                (sizing.outerPadPx - 12.px).coerceAtLeast(0)
            }

            else -> sizing.outerPadPx
        }

        val unshiftedHoneycombRow = honeycomb && !shiftedRow
        val rightPad = when (rows) {
            4 -> if (unshiftedHoneycombRow) {
                sizing.outerPadPx + honeycombShift + 2.px
            } else {
                sizing.outerPadPx + 2.px
            }

            3 -> if (unshiftedHoneycombRow) {
                (sizing.outerPadPx + honeycombShift - 10.px).coerceAtLeast(0)
            } else {
                (sizing.outerPadPx - 12.px).coerceAtLeast(0)
            }

            else -> sizing.outerPadPx
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            setPadding(leftPad, vPad, rightPad, vPad)
            clipToPadding = false
            clipChildren = false
            translationX = rowShiftPx(shape, rows, rowIndex).toFloat()
        }

        var spaceIndex = firstSpaceIndex
        val step = sizing.gapPx - sizing.triOverlapX
        // Space keys next to each other are one key over their places
        SpaceKeys.runs(rowKeys.map { it.label }).forEach { run ->
            val i = run.first
            val places = run.last - run.first + 1
            val key = SpaceKeys.merged(rowKeys.slice(run))
            val kv = host.createKey(key)
            if (kv.shape == KeyShape.TRIANGLE) {
                kv.triangleFlipped = (rowIndex + i) % 2 == 1
            }
            kv.spanCount = places
            kv.spanGapPx = step.toFloat()
            spaceIndex = host.applySpecialKeyColors(kv, key, spaceIndex)

            row.addView(kv, LinearLayout.LayoutParams(sizing.keyW * places + step * (places - 1), sizing.keyH).apply {
                if (i > 0) leftMargin = step
            })
        }

        val lpRow = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        if (rowIndex > 0) {
            lpRow.topMargin = when {
                shape.isHex -> -sizing.overlapPx
                shape == KeyShape.TRIANGLE -> when (rows) {
                    3 -> -(6.px)    // 3-row: rows a little closer
                    4 -> -(12.px)   // 4-row: rows closer together
                    5 -> -(12.px)   // 5-row: a little closer still
                    else -> 1.px
                }
                else -> 0
            } + host.rowSpacingPx()  // row spacing slider (0 = tuned default)
        }

        host.keyboardContainer.addView(row, lpRow)
        return spaceIndex
    }

    /** Tuned sideways shift of a row: triangles and (3 / 4 rows) cubes and circles alternate. */
    private fun rowShiftPx(shape: KeyShape, rows: Int, rowIndex: Int): Int {
        val triangle = shape == KeyShape.TRIANGLE
        val cubeOrCircle = shape == KeyShape.CUBE || shape == KeyShape.CIRCLE
        // Cube / circle: odd rows left, even rows right (3 and 4 rows)
        val cubeCircleShift = if (rowIndex % 2 == 0) -(5.px) else 10.px

        return when (rows) {
            5 -> if (triangle) {
                when (rowIndex) {
                    0, 2, 4 -> -(14.px) // rows 1, 3 and 5 to the left
                    1, 3 -> 7.px        // rows 2 and 4 to the right
                    else -> 0
                }
            } else 0

            4 -> when {
                // rows 1 and 3 to the left, 2 and 4 to the right
                triangle -> if (rowIndex % 2 == 0) -(9.px) else 20.px
                cubeOrCircle -> cubeCircleShift
                else -> 0
            }

            3 -> when {
                triangle -> when (rowIndex) {
                    0, 2 -> -(4.px)   // rows 1 and 3 to the left
                    1 -> 18.px        // row 2 to the right
                    else -> 0
                }
                cubeOrCircle -> cubeCircleShift
                else -> 0
            }

            else -> 0
        }
    }
}
