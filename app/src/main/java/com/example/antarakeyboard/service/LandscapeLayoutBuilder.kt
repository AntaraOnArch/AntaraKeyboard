package com.example.antarakeyboard.service

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.isNotEmpty
import com.example.antarakeyboard.data.KeyboardPrefs
import com.example.antarakeyboard.data.LayoutStorage
import com.example.antarakeyboard.extensions.dp
import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyShape
import com.example.antarakeyboard.model.RowConfig
import com.example.antarakeyboard.model.SpaceKeys
import com.example.antarakeyboard.ui.KeyView
import kotlin.math.roundToInt

/**
 * Which letter keys go to the left and right half of each landscape row (pure, unit-tested).
 * The split points are fixed per row count; edge ghosts (keys moved to a side button) are skipped.
 */
internal object LandscapeSplit {

    /** Rows 1, 3, 5 counted from 1 (index 0, 2, 4): the "odd" rows of the honeycomb. */
    fun isOddNumberedRow(rowIndex: Int): Boolean = rowIndex % 2 == 0

    fun leftKeys(rowKeys: List<KeyConfig>, rowIndex: Int, rowCount: Int): List<KeyConfig> {
        val visible = visible(rowKeys)
        if (rowCount == 3) {
            return when (rowIndex) {
                1 -> visible.take(5)
                else -> visible.take(6)
            }
        }
        return visible.take(sideCount(visible, rowIndex, rowCount))
    }

    fun rightKeys(rowKeys: List<KeyConfig>, rowIndex: Int, rowCount: Int): List<KeyConfig> {
        val visible = visible(rowKeys)
        val start = rightStart(rowKeys, rowIndex, rowCount)
        if (rowCount == 3) {
            return when (rowIndex) {
                0, 2 -> visible.drop(start).take(5)
                1 -> visible.drop(start).take(6)
                else -> visible.drop(start)
            }
        }
        return visible.drop(start)
    }

    /**
     * Place of the right half's first key among the row's keys (edge ghosts skipped): triangles
     * alternate up and down by it, as if the row were not split.
     */
    fun rightStart(rowKeys: List<KeyConfig>, rowIndex: Int, rowCount: Int): Int {
        val visible = visible(rowKeys)
        if (rowCount == 3) return (if (rowIndex == 1) 5 else 6).coerceAtMost(visible.size)
        return (visible.size - sideCount(visible, rowIndex, rowCount)).coerceAtLeast(0)
    }

    private fun visible(rowKeys: List<KeyConfig>) =
        rowKeys.filterNot { it.longPressBindings.contains(KeyMarkers.EDGE_GHOST) }

    /** 4 and 5 rows: 3 keys on rows 1, 3, 5 and 4 on the others; 4-row rows 1 and 3 with ≥ 8 keys get 4. */
    private fun sideCount(visible: List<KeyConfig>, rowIndex: Int, rowCount: Int): Int =
        if (rowCount == 4 && rowIndex in setOf(0, 2) && visible.size >= 8) 4
        else if (isOddNumberedRow(rowIndex)) 3 else 4
}

/**
 * Landscape layout: the letter rows split into a left and a right half with the Horizontal
 * "island" (center symbols) between them. Sizes and offsets are tuned per row count and shape.
 */
internal class LandscapeLayoutBuilder(
    private val context: Context,
    private val host: Host
) {
    /** What the builder needs from the keyboard service. */
    interface Host {
        val keyboardContainer: LinearLayout
        val themedContext: Context
        val currentShape: KeyShape
        /** Rows of the active layout (alphabet or numeric, with edge keys applied). */
        val currentRows: List<RowConfig>
        fun effectiveShape(): KeyShape
        fun keyHeightStretch(): Float
        /** Sizing of the widest portrait row (landscape triangles copy its box and overlap). */
        fun portraitRowSizing(): KeySizing.RowSizing
        /** Drawn shape height of the portrait keys at 100 % on the key height slider. */
        fun portraitBaseShapeHeightPx(): Float
        fun rowSpacingPx(): Int
        fun createKey(key: KeyConfig): KeyView
        fun keyColors(label: String?): Pair<Int, Int>
        /** Colors special keys; returns the next space index (left / right space). */
        fun applySpecialKeyColors(kv: KeyView, key: KeyConfig, spaceIndex: Int): Int
        fun hidePopups()
        /** Vibration of a touched island symbol (the same click as a key). */
        fun keyFeedback()
        /** Fill of the island's cells ([com.example.antarakeyboard.data.KeyboardPrefs.resolveQuietFill]). */
        fun quietFill(): Int
        fun commitText(text: String)
    }

    private var spaceIndex = 0

    /**
     * Triangles copy the portrait width, tip overlap and up/down alternation; their box is only
     * as tall as the drawn triangle, so no empty space is left above, between or below the rows.
     */
    private fun portraitTriangles(): Boolean = host.currentShape == KeyShape.TRIANGLE

    private fun keyGapPx(): Int = when (host.effectiveShape()) {
        KeyShape.TRIANGLE -> if (portraitTriangles()) -host.portraitRowSizing().triOverlapX else 0
        KeyShape.CIRCLE -> 2.dp(context)
        KeyShape.CUBE -> 2.dp(context)
        else -> 2.dp(context)
    }

    fun build() {
        spaceIndex = 0
        val savedRowCount = KeyboardPrefs.getRowCount(context)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                when (savedRowCount) {
                    3 -> 2.dp(context)
                    5 -> 10.dp(context)
                    else -> 8.dp(context)
                },
                when (savedRowCount) {
                    4 -> 0.dp(context)
                    else -> 4.dp(context)
                },
                when (savedRowCount) {
                    3 -> 4.dp(context)
                    5 -> 6.dp(context)
                    else -> 8.dp(context)
                },
                4.dp(context)
            )
            clipChildren = false
            clipToPadding = false
        }

        val leftContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                2.2f
            ).apply {
                if (savedRowCount == 5) {
                    leftMargin = 14.dp(context)
                }
            }
        }

        val centerContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = if (savedRowCount == 3) -(16.dp(context)) else 8.dp(context)
                rightMargin = if (savedRowCount == 3) 30.dp(context) else 8.dp(context)
            }
        }

        val rightContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false

            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                if (savedRowCount == 3) 1.9f else 2.2f
            ).apply {
                when (savedRowCount) {
                    3 -> {
                        leftMargin = -(24.dp(context))
                        rightMargin = 0.dp(context)
                    }

                    5 -> {
                        leftMargin = 0.dp(context)
                        rightMargin = 14.dp(context)
                    }
                }
            }
        }

        root.addView(leftContainer)
        root.addView(centerContainer)
        root.addView(rightContainer)

        host.keyboardContainer.addView(
            root,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        buildLeftLetters(leftContainer)
        buildCenter(centerContainer)
        buildRightLetters(rightContainer)
    }
    /** A cell of the island: a quiet rounded square behind the symbol, pressed like a key. */
    private fun createCenterTextKey(label: String): KeyView {
        return KeyView(host.themedContext).apply {
            text = label
            isAllCaps = false

            shape = KeyShape.CUBE
            hideStroke = true
            customBgColor = host.quietFill()
            forceSquare = false

            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(0, 0, 0, 0)

            minWidth = 0
            minimumWidth = 0
            manualLabelSizeSp = 22f

            setTextColor(host.keyColors(label).second)

            // center keys have no split label and no swipe-up alternate
            useSplitLabels = false
            mainLabel = ""
            swipeUpLabel = null

            isClickable = true
            isLongClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
            isSelected = false
            highlightColor = Color.TRANSPARENT
            setTextIsSelectable(false)

            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        host.hidePopups()
                        host.keyFeedback()
                        true
                    }

                    MotionEvent.ACTION_UP -> {
                        v.performClick()
                        v.isPressed = false
                        v.isSelected = false
                        v.clearFocus()

                        host.commitText(label)
                        true
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        v.isSelected = false
                        v.clearFocus()
                        true
                    }

                    else -> true
                }
            }
        }
    }
    /**
     * Landscape row overlap (used as a negative top margin). Hexagon rows overlap more as their
     * tips grow with the key height slider; the row spacing slider adds space between rows.
     */
    private fun rowOverlapScaled(keySize: Int): Int {
        val base = rowOverlapPx(keySize)
        val overlap = when (host.currentShape) {
            KeyShape.HEX, KeyShape.HEX_TALL, KeyShape.HEX_HALF_LEFT, KeyShape.HEX_HALF_RIGHT ->
                KeyScale.honeycombOverlap(base, keySize * 0.96f, host.keyHeightStretch())
            else -> base
        }
        return overlap - host.rowSpacingPx()
    }

    /**
     * Width of a letter key. Circles get the portrait key height (a circle, not an ellipse),
     * 4/5-row cubes a square front as tall as in portrait, triangles the portrait width;
     * the height then follows the portrait keys through the height stretch.
     */
    fun keySizePx(): Int {
        val rows = KeyboardPrefs.getRowCount(context)
        return when {
            host.currentShape == KeyShape.CIRCLE ->
                host.portraitBaseShapeHeightPx().roundToInt()
            host.currentShape == KeyShape.CUBE && rows >= 4 ->
                (host.portraitBaseShapeHeightPx() / CUBE_FRONT_FILL).roundToInt()
            portraitTriangles() -> host.portraitRowSizing().keyW
            else -> sideButtonSizePx()
        }
    }

    /** Height of the letter key box before the height stretch. */
    fun keyBoxHeightPx(): Int =
        if (portraitTriangles()) (keySizePx() * TRIANGLE_HEIGHT_RATIO).roundToInt() else keySizePx()

    /** Tuned landscape key size; the side buttons keep it. */
    fun sideButtonSizePx(): Int {
        val savedRowCount = KeyboardPrefs.getRowCount(context)

        return when (host.currentShape) {
            KeyShape.HEX,
            KeyShape.HEX_TALL,
            KeyShape.HEX_HALF_LEFT,
            KeyShape.HEX_HALF_RIGHT -> {
                when (savedRowCount) {
                    3 -> 33.dp(context)
                    4 -> 38.dp(context)
                    5 -> 36.dp(context)
                    else -> 42.dp(context)
                }
            }

            KeyShape.TRIANGLE -> {
                when (savedRowCount) {
                    3 -> 32.dp(context)
                    5 -> 34.dp(context)
                    else -> 40.dp(context)
                }
            }

            KeyShape.CIRCLE -> {
                when (savedRowCount) {
                    3 -> 32.dp(context)
                    5 -> 34.dp(context)
                    else -> 38.dp(context)
                }
            }

            KeyShape.CUBE, KeyShape.CLASSIC, KeyShape.CLASSIC_NUMBERS -> {
                when (savedRowCount) {
                    3 -> 31.dp(context)
                    5 -> 33.dp(context)
                    else -> 35.dp(context)
                }
            }
        }
    }
    private fun rowOverlapPx(keySize: Int): Int {
        val savedRowCount = KeyboardPrefs.getRowCount(context)

        return when (host.currentShape) {
            KeyShape.HEX,
            KeyShape.HEX_TALL,
            KeyShape.HEX_HALF_LEFT,
            KeyShape.HEX_HALF_RIGHT -> {
                when (savedRowCount) {
                    5 -> 9.dp(context)
                    4 -> 4.dp(context) // less overlap = rows further apart
                    else -> (keySize * 0.25f).toInt()
                }
            }

            KeyShape.TRIANGLE -> when {
                portraitTriangles() -> -(TRIANGLE_ROW_GAP_DP.dp(context))
                savedRowCount == 5 -> 3.dp(context)
                else -> (keySize * 0.18f).toInt()
            }

            KeyShape.CIRCLE -> if (savedRowCount == 5) 5.dp(context) else 4.dp(context)
            KeyShape.CUBE, KeyShape.CLASSIC, KeyShape.CLASSIC_NUMBERS -> {
                when (savedRowCount) {
                    3 -> -(2.dp(context))
                    5 -> 5.dp(context)
                    else -> 4.dp(context)
                }
            }
        }
    }
    private fun buildLeftLetters(container: LinearLayout) {
        val rowCount = KeyboardPrefs.getRowCount(context)
        val dims = halfRowDims()
        val baseLeftInset = when (rowCount) {
            3 -> 18.dp(context)    // all 3 rows right of the side button
            4 -> 12.dp(context)
            else -> 0
        }
        // 3 rows: only row 2 a bit further right, for centering
        val middleRowExtraRight = if (rowCount == 3) 9.dp(context) else 0

        host.currentRows.forEachIndexed { rowIndex, row ->
            val keys = LandscapeSplit.leftKeys(row.keys, rowIndex, rowCount)
            if (keys.isEmpty()) return@forEachIndexed

            val rowLp = dims.rowParams(rowIndex).apply {
                leftMargin = when {
                    // 3-row: rows 1 and 3 keep the honeycomb, but all move a little right
                    rowCount == 3 && rowIndex in setOf(0, 2) -> -(dims.halfStep / 2) + baseLeftInset

                    // 3-row: row 2 goes right + extra centering
                    rowCount == 3 -> baseLeftInset + middleRowExtraRight

                    rowCount == 4 && rowIndex in setOf(0, 2) -> -dims.halfStep + baseLeftInset
                    rowCount == 4 -> baseLeftInset

                    LandscapeSplit.isOddNumberedRow(rowIndex) -> dims.halfStep

                    else -> 0
                }
            }
            container.addView(halfRow(keys, rowIndex, startIndex = 0, Gravity.START, dims), rowLp)
        }
    }

    private fun buildRightLetters(container: LinearLayout) {
        val rowCount = KeyboardPrefs.getRowCount(context)
        val dims = halfRowDims()
        // 3 rows: all right rows left of the side button
        val baseRightInset = if (rowCount == 3) 14.dp(context) else 0

        host.currentRows.forEachIndexed { rowIndex, row ->
            val keys = LandscapeSplit.rightKeys(row.keys, rowIndex, rowCount)
            if (keys.isEmpty()) return@forEachIndexed

            val rowLp = dims.rowParams(rowIndex).apply {
                rightMargin = when {
                    // 3-row: all 3 rows to the left, on top of the honeycomb shift
                    rowCount == 3 && LandscapeSplit.isOddNumberedRow(rowIndex) -> dims.halfStep + baseRightInset
                    rowCount == 3 -> baseRightInset
                    LandscapeSplit.isOddNumberedRow(rowIndex) -> dims.halfStep
                    else -> 0
                }
            }
            val start = LandscapeSplit.rightStart(row.keys, rowIndex, rowCount)
            container.addView(halfRow(keys, rowIndex, start, Gravity.END, dims), rowLp)
        }
    }

    /** Sizes every half row of one drawing shares. */
    private inner class HalfRowDims(val keySize: Int, val keyGap: Int, val keyBoxH: Int) {
        /** Overlapping triangles step by their width minus the overlap. */
        val halfStep = ((keySize + minOf(keyGap, 0)) / 2f).toInt()
        private val rowOverlap = rowOverlapScaled(keySize)

        /** Rows after the first overlap the one above. */
        fun rowParams(rowIndex: Int) = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            if (rowIndex > 0) topMargin = -rowOverlap
        }
    }

    private fun halfRowDims() = HalfRowDims(keySizePx(), keyGapPx(), keyBoxHeightPx())

    /**
     * One half of a letter row. [startIndex] is the first key's place in the whole row, so the
     * triangles alternate up and down as if the row were not split.
     */
    private fun halfRow(
        keys: List<KeyConfig>, rowIndex: Int, startIndex: Int, gravity: Int, dims: HalfRowDims
    ): LinearLayout {
        val rowLayout = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            this.gravity = gravity or Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        // Space keys next to each other are one key over their places
        SpaceKeys.runs(keys.map { it.label }).forEach { run ->
            val i = run.first
            val places = run.last - run.first + 1
            val key = SpaceKeys.merged(keys.slice(run))
            val kv = host.createKey(key)
            spaceIndex = host.applySpecialKeyColors(kv, key, spaceIndex)

            if (kv.shape == KeyShape.TRIANGLE) {
                // 4/5 rows alternate like portrait (row index included), so the tips interlock
                val rowFlip = if (portraitTriangles()) rowIndex else 0
                kv.triangleFlipped = ((rowFlip + startIndex + i) % 2 == 1)
            }
            kv.spanCount = places
            kv.spanGapPx = dims.keyGap.toFloat()

            rowLayout.addView(kv, LinearLayout.LayoutParams(dims.keySize * places + dims.keyGap * (places - 1), dims.keyBoxH).apply {
                if (i > 0) leftMargin = dims.keyGap
            })
        }
        return rowLayout
    }

    private fun buildCenter(container: LinearLayout) {
        val savedRowCount = KeyboardPrefs.getRowCount(context)

        val cfg = LayoutStorage.loadHorizontal(
            context,
            savedRowCount
        )

        // Show every row of the Horizontal (center island) editor
        val centerRows = cfg.rows

        val keySize = when (savedRowCount) {
            3 -> 25.dp(context)
            4 -> 27.dp(context)
            5 -> 28.dp(context)
            else -> 28.dp(context)
        }

        val rowGap = when (savedRowCount) {
            3 -> 4.dp(context)
            4 -> 5.dp(context)
            5 -> 6.dp(context)
            else -> 6.dp(context)
        }

        centerRows.forEach { rowConfig ->
            val rowKeys = rowConfig.keys.filter { key ->
                key.label.isNotBlank() &&
                        !key.longPressBindings.contains("__USER_EMPTY__") &&
                        !key.longPressBindings.contains(KeyMarkers.EDGE_GHOST)
            }

            if (rowKeys.isEmpty()) return@forEach

            val rowLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                clipChildren = false
                clipToPadding = false
            }

            rowKeys.forEachIndexed { i, key ->
                // The text in the regular key colors (createCenterTextKey), on the quiet fill
                val kv = createCenterTextKey(key.label)

                val lp = LinearLayout.LayoutParams(
                    keySize,
                    keySize
                ).apply {
                    if (i > 0) leftMargin = 4.dp(context)
                }

                rowLayout.addView(kv, lp)
            }

            val rowLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (container.isNotEmpty()) topMargin = rowGap
            }

            container.addView(rowLayout, rowLp)
        }
    }

    private companion object {
        /** A cube front is inset 6 % on each side of its box (KeyView.buildCubeFront). */
        const val CUBE_FRONT_FILL = 0.88f

        /** A triangle is 0.4 × 1.4 of its width tall (KeyView.buildTriangle). */
        const val TRIANGLE_HEIGHT_RATIO = 0.56f

        /** Gap between landscape triangle rows. */
        const val TRIANGLE_ROW_GAP_DP = 3
    }
}
