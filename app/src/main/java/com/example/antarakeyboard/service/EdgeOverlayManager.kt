package com.example.antarakeyboard.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.doOnNextLayout
import androidx.core.view.isEmpty
import com.example.antarakeyboard.R
import com.example.antarakeyboard.data.EdgePos
import com.example.antarakeyboard.data.EdgeSlotsStorage
import com.example.antarakeyboard.data.KeyboardPrefs
import com.example.antarakeyboard.data.PrefsManager
import com.example.antarakeyboard.extensions.dp
import com.example.antarakeyboard.extensions.dpF
import com.example.antarakeyboard.model.EdgeActionType
import com.example.antarakeyboard.model.EdgeSlot
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyShape
import com.example.antarakeyboard.ui.KeyIcons
import com.example.antarakeyboard.ui.KeyShapeDrawable
import com.example.antarakeyboard.ui.KeyTints

/**
 * Callback interface for edge button actions.
 */
/**
 * Manages edge overlay buttons (side buttons) for the keyboard.
 * Extracted from MyKeyboardService for better separation of concerns.
 */
internal class EdgeOverlayManager(
    private val context: Context,
    private val host: Host
) {
    /** What the side buttons need from the keyboard service: its views, key sizes and actions. */
    interface Host {
        val overlayLayer: FrameLayout
        /** The key rows (its children are rows only). */
        val keyboardContainer: LinearLayout
        val themedContext: Context
        /** Size of a landscape side button. */
        fun landscapeKeySizePx(): Int
        fun availableKeyboardWidthPx(): Int
        fun computeRowSizing(count: Int, availW: Int): KeySizing.RowSizing
        fun onToggleShift()
        fun onBackspaceOnce()
        fun onSendEnter()
        fun onCommitSpace()
        fun onCommitChar(char: String)
        fun onShowEmojiPicker()
        /** A side button was touched (vibration, like a key). */
        fun onSideButtonDown()
        fun onScheduleBackspaceHold()
        fun onCancelPendingBackspaceHold()
        fun isBackspaceHoldRunning(): Boolean
        fun onStopBackspaceHold()
        /** The letters type capitals now (the Shift button shows it). */
        fun isShifted(): Boolean
    }


    data class EdgeBinding(
        val visualIndex: Int,
        val side: EdgePos.Side,
        val slot: EdgeSlot
    )

    data class SideButtonTuning(
        val x: Int = 0,
        val y: Int = 0,
        val widthScale: Float = 1f,
        val heightScale: Float = 1f,
        val iconX: Int = 0,
        val iconY: Int = 0,
        val iconTextSizeSp: Float? = null
    )

    /** The overlay a layout listener waits on, and the drawing it runs then (the latest asked for). */
    private var layoutWaitView: View? = null
    private var drawAfterLayout: (() -> Unit)? = null

    /**
     * The keys have no size yet (not laid out, or the keyboard is hidden): draws once the overlay is
     * laid out instead of posting the drawing again and again, which would spin until then.
     */
    private fun drawAfterNextLayout(draw: () -> Unit) {
        val overlayLayer = host.overlayLayer
        drawAfterLayout = draw
        // A recreated input view has a new overlay; a listener on the old one never fires
        if (layoutWaitView === overlayLayer) return
        layoutWaitView = overlayLayer
        overlayLayer.doOnNextLayout { view ->
            if (layoutWaitView === view) layoutWaitView = null
            drawAfterLayout?.also { drawAfterLayout = null }?.invoke()
        }
    }

    /** How each Shift side button as drawn shows the Shift state ([refreshShiftButtons]). */
    private val shiftButtonLooks = mutableListOf<() -> Unit>()

    /** Shift (or an auto capital) changed: the Shift side buttons show it, nothing is rebuilt. */
    fun refreshShiftButtons() = shiftButtonLooks.forEach { it() }

    /* ───────── CLEAR ───────── */

    fun clearEdgeSlots() {
        // Also before a classic drawing, whose side buttons sit in its rows
        shiftButtonLooks.clear()
        val overlayLayer = host.overlayLayer
        val toRemove = mutableListOf<View>()

        for (i in 0 until overlayLayer.childCount) {
            val v = overlayLayer.getChildAt(i)
            val tag = v.tag?.toString() ?: continue

            if (
                tag.startsWith("edge_slot_") ||
                tag.startsWith("edge_icon_") ||
                tag.startsWith("landscape_side_btn_") ||
                tag.startsWith("landscape_side_bg_")
            ) {
                toRemove.add(v)
            }
        }

        toRemove.forEach { overlayLayer.removeView(it) }
    }

    /* ───────── DRAW PORTRAIT EDGE SLOTS ───────── */

    fun drawEdgeSlots() {
        val overlayLayer = host.overlayLayer
        val keyboardContainer = host.keyboardContainer

        overlayLayer.post {
            clearEdgeSlots()

            if (keyboardContainer.isEmpty()) return@post
            if (overlayLayer.width <= 0 || overlayLayer.height <= 0) {
                drawAfterNextLayout(::drawEdgeSlots)
                return@post
            }

            val liftY = when (KeyboardPrefs.getRowCount(context)) {
                5 -> 2.dp(context)
                4 -> 12.dp(context)
                else -> 6.dp(context)
            }

            val keyW = host.computeRowSizing(7, host.availableKeyboardWidthPx()).keyW
            val totalRows = keyboardContainer.childCount

            val slotW = when (totalRows) {
                3 -> (keyW * 0.70f).toInt().coerceIn(28.dp(context), 54.dp(context))
                4 -> (keyW * 0.70f).toInt().coerceIn(28.dp(context), 56.dp(context))
                else -> (keyW * 0.72f).toInt().coerceIn(30.dp(context), 58.dp(context))
            }
            // How far past the screen edge a button may reach (share of its width)
            val outsetRatio = when (totalRows) {
                5, 4 -> 0.55f
                3 -> 0.40f
                else -> 0.14f
            }
            // A button with a fill is bigger, around the same center as the bare icon
            val grow = sideFillGrow()

            val ovLoc = IntArray(2)
            overlayLayer.getLocationOnScreen(ovLoc)
            val keyRows = sideButtonKeyRows(totalRows)

            activeEdgeBindings(totalRows).forEach { binding ->
                val row = keyRows.getOrNull(binding.visualIndex)
                    ?.let { keyboardContainer.getChildAt(it) as? ViewGroup }
                    ?.takeIf { !it.isEmpty() } ?: return@forEach
                val first = row.getChildAt(0)
                val last = row.getChildAt(row.childCount - 1)

                if (first.width <= 0 || first.height <= 0 || last.width <= 0 || last.height <= 0) {
                    drawAfterNextLayout(::drawEdgeSlots)
                    return@post
                }

                val firstLoc = IntArray(2)
                val lastLoc = IntArray(2)
                first.getLocationOnScreen(firstLoc)
                last.getLocationOnScreen(lastLoc)

                val rowLeft = firstLoc[0] - ovLoc[0]
                val rowRight = lastLoc[0] - ovLoc[0] + last.width
                val baseTop = safeOverlayTop(
                    requestedTop = firstLoc[1] - ovLoc[1] - liftY,
                    childHeight = first.height
                )

                val isLeft = binding.side == EdgePos.Side.LEFT
                val tuning = portraitSideButtonTuning(totalRows, binding.visualIndex, binding.side)
                val width = (slotW * tuning.widthScale).toInt().coerceAtLeast(18.dp(context))
                val height = (first.height * tuning.heightScale).toInt().coerceAtLeast(18.dp(context))
                val left = (if (isLeft) rowLeft - width else rowRight) + tuning.x.dp(context)
                val top = baseTop + tuning.y.dp(context)
                val sideOutset = (width * outsetRatio).toInt()
                val boxW = (width * grow).toInt()
                val boxH = (height * grow).toInt()

                val btn = createSideButtonView(
                    tagName = "edge_slot_${if (isLeft) "left" else "right"}_${binding.visualIndex}",
                    slot = binding.slot,
                    tuning = tuning,
                    isLandscapeMode = false
                )
                overlayLayer.addView(
                    btn,
                    FrameLayout.LayoutParams(boxW, boxH).apply {
                        gravity = Gravity.START

                        // The user's offset applies after the clamp, so it always moves the button
                        leftMargin = left.coerceIn(
                            -sideOutset,
                            overlayLayer.width - width + sideOutset
                        ) + sideOffsetPx(binding.side, landscape = false) - (boxW - width) / 2

                        topMargin = safeOverlayTop(
                            requestedTop = top + (first.height - height) / 2,
                            childHeight = height
                        ) - (boxH - height) / 2
                    }
                )
            }
        }
    }

    /* ───────── DRAW LANDSCAPE SIDE SLOTS ───────── */

    fun drawLandscapeSideSlots() {
        val overlayLayer = host.overlayLayer
        val keyboardContainer = host.keyboardContainer

        overlayLayer.post {
            // Also when drawn again after a layout: no row gets its side buttons twice
            clearEdgeSlots()
            if (keyboardContainer.isEmpty()) return@post

            val root = keyboardContainer.getChildAt(0) as? ViewGroup ?: return@post
            if (root.childCount < 3) return@post

            val leftBlock = root.getChildAt(0) as? ViewGroup ?: return@post
            val rightBlock = root.getChildAt(2) as? ViewGroup ?: return@post

            val savedRowCount = KeyboardPrefs.getRowCount(context)
            val bindings = activeEdgeBindings(savedRowCount)

            val ovLoc = IntArray(2)
            overlayLayer.getLocationOnScreen(ovLoc)

            val keySize = host.landscapeKeySizePx()
            // A button with a fill is bigger, around the same center as the bare icon
            val grow = sideFillGrow()

            sideButtonKeyRows(leftBlock.childCount).forEachIndexed { visualIndex, rowIndex ->
                // The left half's first key and the right half's last key of the row
                val leftAnchor = (leftBlock.getChildAt(rowIndex) as? ViewGroup)
                    ?.takeIf { !it.isEmpty() }?.getChildAt(0)
                val rightAnchor = (rightBlock.getChildAt(rowIndex) as? ViewGroup)
                    ?.takeIf { !it.isEmpty() }?.let { it.getChildAt(it.childCount - 1) }

                if (leftAnchor == null || rightAnchor == null) return@forEachIndexed

                if (
                    leftAnchor.width <= 0 || leftAnchor.height <= 0 ||
                    rightAnchor.width <= 0 || rightAnchor.height <= 0
                ) {
                    drawAfterNextLayout(::drawLandscapeSideSlots)
                    return@post
                }

                for ((side, anchor) in listOf(EdgePos.Side.LEFT to leftAnchor, EdgePos.Side.RIGHT to rightAnchor)) {
                    val slot = bindings.firstOrNull { it.visualIndex == visualIndex && it.side == side }?.slot
                        ?: continue
                    val isLeft = side == EdgePos.Side.LEFT
                    val tuning = landscapeSideButtonTuning(savedRowCount, visualIndex, side)

                    val sideW = (keySize * tuning.widthScale).toInt()
                        .coerceAtLeast(14.dp(context))
                    val sideH = (anchor.height * tuning.heightScale).toInt()
                        .coerceAtLeast(18.dp(context))

                    val loc = IntArray(2)
                    anchor.getLocationOnScreen(loc)
                    val anchorLeft = loc[0] - ovLoc[0]
                    val left = (if (isLeft) anchorLeft - sideW else anchorLeft + anchor.width - sideW) +
                        tuning.x.dp(context)
                    val top = loc[1] - ovLoc[1] + tuning.y.dp(context)
                    val boxW = (sideW * grow).toInt()
                    val boxH = (sideH * grow).toInt()

                    val btn = createSideButtonView(
                        tagName = "edge_slot_${if (isLeft) "left" else "right"}_$visualIndex",
                        slot = slot,
                        tuning = tuning,
                        isLandscapeMode = true
                    )
                    overlayLayer.addView(
                        btn,
                        FrameLayout.LayoutParams(boxW, boxH).apply {
                            leftMargin = left.coerceIn(
                                if (isLeft) -sideW / 2 else 0,
                                overlayLayer.width - sideW
                            ) + sideOffsetPx(side, landscape = true) - (boxW - sideW) / 2

                            topMargin = safeOverlayTop(
                                requestedTop = top + (anchor.height - sideH) / 2,
                                childHeight = sideH
                            ) - (boxH - sideH) / 2
                        }
                    )
                }
            }
        }
    }

    /** Main app "side button positions" slider for this side and orientation, in px. */
    private fun sideOffsetPx(side: EdgePos.Side, landscape: Boolean): Int =
        KeyboardPrefs.getSideOffsetDp(context, side, landscape).dp(context)

    /* ───────── PERFORM EDGE ACTION ───────── */

    private fun performEdgeAction(slot: EdgeSlot) {
        when (slot.type) {
            EdgeActionType.SHIFT -> host.onToggleShift()
            EdgeActionType.BACKSPACE -> host.onBackspaceOnce()
            EdgeActionType.ENTER -> host.onSendEnter()
            EdgeActionType.SPACE -> host.onCommitSpace()
            EdgeActionType.CHAR -> slot.value?.let { host.onCommitChar(it) }
            EdgeActionType.EMOJI_PICKER -> host.onShowEmojiPicker()
            EdgeActionType.NONE -> Unit
        }
    }

    /* ───────── CREATE SIDE BUTTON VIEW ───────── */

    // A plain FrameLayout; the touch listener calls performClick on ACTION_UP
    @SuppressLint("ClickableViewAccessibility")
    private fun createSideButtonView(
        tagName: String,
        slot: EdgeSlot,
        tuning: SideButtonTuning,
        isLandscapeMode: Boolean,
        keySized: Boolean = false
    ): FrameLayout {
        val themedCtx = host.themedContext
        val (sideBg, sideTextColor) = sideButtonColors()
        val filled = (sideBg ushr 24) != 0
        val shape = if (keySized) KeyShape.CLASSIC else KeyboardPrefs.getShape(context)

        // FrameLayout: its key-like fill (or none), a shade of it while pressed
        val box = FrameLayout(context).apply {
            tag = tagName
            isClickable = true
            isFocusable = false
            isFocusableInTouchMode = false
            isSelected = false
        }

        // Shift, ⌫, Enter, Space as icons (like the keys); a character or 😊 as text
        val icon: View = if (KeyIcons.kindOf(sideButtonLabel(slot)) != null) {
            View(context)
        } else {
            TextView(context).apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
                textSize = tuning.iconTextSizeSp ?: if (isLandscapeMode) 13.5f else 13f
            }
        }

        // Fill, icon and its color; an active Shift: a filled arrow in the accent color
        fun applyLook() {
            val isShifted = host.isShifted()
            val label = sideButtonLabel(slot, isShifted)
            val iconColor = if (slot.type == EdgeActionType.SHIFT && isShifted) {
                edgeIconActiveColor(themedCtx)
            } else {
                sideTextColor
            }
            box.background = sideButtonBackground(sideBg, iconColor, shape)
            val iconKind = KeyIcons.kindOf(label)
            if (iconKind != null) {
                box.contentDescription = context.getString(a11yLabel(iconKind))
                // A classic side button: as big as the icon of a classic key of its height
                icon.background = if (keySized) {
                    KeyIcons.keyDrawable(iconKind, iconColor, KeyIcons.MAX_KEY_ICON_DP.dpF(context))
                } else {
                    KeyIcons.sideDrawable(iconKind, iconColor, KeyIcons.MAX_SIDE_ICON_DP.dpF(context), filled)
                }
            } else {
                (icon as TextView).text = label
                icon.setTextColor(iconColor)
            }
        }
        applyLook()
        // Shift (or an auto capital) only changes the look of a Shift button, it is not rebuilt
        if (slot.type == EdgeActionType.SHIFT) shiftButtonLooks += { applyLook() }

        icon.apply {
            translationX = tuning.iconX.dp(context).toFloat()
            translationY = tuning.iconY.dp(context).toFloat()

            isFocusable = false
            isFocusableInTouchMode = false
            isSelected = false
        }

        box.addView(
            icon,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        box.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    host.onSideButtonDown()

                    if (slot.type == EdgeActionType.BACKSPACE) {
                        host.onScheduleBackspaceHold()
                    }

                    true
                }

                MotionEvent.ACTION_UP -> {
                    view.performClick()
                    view.isPressed = false

                    if (slot.type == EdgeActionType.BACKSPACE) {
                        host.onCancelPendingBackspaceHold()

                        if (host.isBackspaceHoldRunning()) {
                            host.onStopBackspaceHold()
                        } else {
                            host.onBackspaceOnce()
                        }
                    } else {
                        performEdgeAction(slot)
                    }

                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false

                    if (slot.type == EdgeActionType.BACKSPACE) {
                        host.onCancelPendingBackspaceHold()
                        host.onStopBackspaceHold()
                    }

                    true
                }

                else -> false
            }
        }

        return box
    }

    /**
     * A side button's fill in the keys' [shape], and a shade of it while pressed; a button without
     * fill shows a rounded veil of its icon color while pressed.
     */
    private fun sideButtonBackground(fill: Int, iconColor: Int, shape: KeyShape): Drawable {
        val pressed = KeyTints.pressed(fill, iconColor)
        // Classic side buttons sit in a row: inset like the keys' outline
        val inset = if (shape.isClassic) KeyShapeDrawable.CLASSIC_INSET_DP.dpF(context) else 0f
        val (resting, pressedDrawable) = if ((fill ushr 24) == 0) {
            Color.TRANSPARENT.toDrawable() to GradientDrawable().apply {
                setColor(pressed)
                cornerRadius = PRESSED_CORNER_DP.dp(context).toFloat()
            }
        } else {
            KeyShapeDrawable(shape, fill, inset) to KeyShapeDrawable(shape, pressed, inset)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedDrawable)
            addState(intArrayOf(), resting)
        }
    }

    /**
     * How much bigger than the bare icon's box a side button with a fill is drawn (and touched),
     * around the same center: room for the key-like shape around the icon, as much as the row
     * ends of each shape leave.
     */
    private fun sideFillGrow(): Float {
        if ((sideButtonColors().first ushr 24) == 0) return 1f
        return when (KeyboardPrefs.getShape(context)) {
            KeyShape.CIRCLE -> 1.2f
            KeyShape.TRIANGLE -> 1.15f
            KeyShape.CUBE -> 1.3f
            else -> 1.6f
        }
    }

    private fun a11yLabel(kind: KeyIcons.Kind): Int = when (kind) {
        KeyIcons.Kind.SHIFT, KeyIcons.Kind.SHIFT_ON -> R.string.a11y_shift
        KeyIcons.Kind.BACKSPACE -> R.string.a11y_backspace
        KeyIcons.Kind.ENTER -> R.string.a11y_enter
        KeyIcons.Kind.SPACE -> R.string.a11y_space
        KeyIcons.Kind.CLOSE -> R.string.action_close
    }

    /**
     * Fill and icon color of the side buttons (Colors → Side buttons): with "Use theme colors" no
     * fill (the bare icon, [KeyboardPrefs.THEME_SIDE_FILL]) and the theme icon color (contrasting
     * with the keyboard background), else the custom ones (the fill may be none).
     */
    fun sideButtonColors(): Pair<Int, Int> {
        if (!KeyboardPrefs.getSideButtonsUseThemeBg(context)) {
            return KeyboardPrefs.getSideButtonsBg(context) to KeyboardPrefs.getSideButtonsTextColor(context)
        }
        return KeyboardPrefs.THEME_SIDE_FILL to themeSideIconColor()
    }

    /** The side buttons' icon color of the theme, contrasting with the keyboard background. */
    fun themeSideIconColor(): Int = KeyboardPrefs.themeSideIconColor(
        context, PrefsManager.isDarkMode(context), themeColor(host.themedContext, R.attr.edgeIconText, Color.WHITE)
    )

    /**
     * A side button beside a classic layout row (ClassicLayoutBuilder puts it at the row's end):
     * the same look and touch handling as every other side button.
     */
    fun createRowSideButton(slot: EdgeSlot, landscape: Boolean): View = createSideButtonView(
        tagName = "classic_side_${slot.index}",
        slot = slot,
        tuning = SideButtonTuning(),
        isLandscapeMode = landscape,
        keySized = true
    )

    /* ───────── HELPER FUNCTIONS ───────── */

    private fun safeOverlayTop(
        requestedTop: Int,
        childHeight: Int
    ): Int {
        val overlayLayer = host.overlayLayer
        val minTop = 2.dp(context)

        val maxTop = (
                overlayLayer.height -
                        childHeight -
                        2.dp(context)
                ).coerceAtLeast(minTop)

        return requestedTop.coerceIn(minTop, maxTop)
    }

    private fun activeEdgeBindings(totalRows: Int): List<EdgeBinding> =
        edgeBindings(totalRows, EdgeSlotsStorage.load(context))

    /**
     * Tuned place and size of a portrait side button. 3 and 4 rows put the buttons on alternate
     * sides (right, left, right …, [edgeBindings]); 5 rows have three button rows on both sides.
     */
    private fun portraitSideButtonTuning(rowCount: Int, visualIndex: Int, side: EdgePos.Side): SideButtonTuning {
        val left = side == EdgePos.Side.LEFT
        return when (rowCount) {
            5 -> SideButtonTuning(
                x = if (left) -18 else 2,
                y = (if (left) listOf(-5, -3, -1) else listOf(-2, -1, -1)).getOrElse(visualIndex) { 0 },
                widthScale = 0.48f, heightScale = 0.58f
            )
            4 -> SideButtonTuning(x = if (left) -15 else -6, y = 7, widthScale = 0.48f, heightScale = 0.48f)
            3 -> SideButtonTuning(x = if (left) -12 else -4, widthScale = 0.2f, heightScale = 0.4f)
            else -> SideButtonTuning()
        }
    }

    /** Tuned place and size of a landscape side button (beside the halves), see [portraitSideButtonTuning]. */
    private fun landscapeSideButtonTuning(rowCount: Int, visualIndex: Int, side: EdgePos.Side): SideButtonTuning {
        val left = side == EdgePos.Side.LEFT
        return when (rowCount) {
            5 -> SideButtonTuning(
                x = if (left) -14 else 17, y = if (visualIndex == 2) -4 else -5,
                widthScale = 0.55f, heightScale = 0.55f
            )
            4 -> SideButtonTuning(x = if (left) -18 else 18, y = -5, widthScale = 0.55f, heightScale = 0.55f)
            3 -> if (left) {
                SideButtonTuning(x = -17, y = -6, widthScale = 0.8f, heightScale = 0.4f, iconX = 5)
            } else {
                SideButtonTuning(x = 22, y = if (visualIndex == 0) -8 else -2, widthScale = 0.8f, heightScale = 0.4f, iconX = -3)
            }
            else -> SideButtonTuning()
        }.copy(iconTextSizeSp = 13.5f)
    }

    private fun themeColor(ctx: Context, attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        val th = ctx.theme
        return if (
            th.resolveAttribute(attr, tv, true) &&
            tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT
        ) {
            tv.data
        } else {
            fallback
        }
    }

    private fun edgeIconTextColor(ctx: Context): Int =
        themeColor(ctx, R.attr.edgeIconText, 0xFFFFFFFF.toInt())

    private fun edgeIconActiveColor(ctx: Context): Int =
        themeColor(ctx, R.attr.edgeIconTextActive, edgeIconTextColor(ctx))

    companion object {
        /** Corners of the pressed veil of a side button without background. */
        private const val PRESSED_CORNER_DP = 8

        /** Key rows that carry side buttons: all rows with 3 or 4 rows, rows 0, 2, 4 with 5. */
        fun sideButtonKeyRows(totalRows: Int): List<Int> = when {
            totalRows <= 0 -> emptyList()
            totalRows == 3 -> listOf(0, 1, 2)
            totalRows == 4 -> listOf(0, 1, 2, 3)
            totalRows == 5 -> listOf(0, 2, 4)
            else -> listOf(0, totalRows / 2, totalRows - 1).distinct()
        }

        /**
         * Which side button goes where. [EdgeBinding.visualIndex] indexes [sideButtonKeyRows].
         * 3 and 4 rows: slot i on row i, sides alternate right, left, right(, left).
         * 5 rows: slots 0/1 on the first side-button row, 2/3 on the second, 4/5 on the third,
         * each on its own stored side. Empty slots are left out.
         */
        fun edgeBindings(totalRows: Int, slots: List<EdgeSlot>): List<EdgeBinding> = when (totalRows) {
            3, 4 -> (0 until totalRows).mapNotNull { row ->
                val slot = slots.getOrNull(row)?.takeIf { it.type != EdgeActionType.NONE }
                    ?: return@mapNotNull null
                val side = if (row % 2 == 0) EdgePos.Side.RIGHT else EdgePos.Side.LEFT
                EdgeBinding(visualIndex = row, side = side, slot = slot.copy(side = side))
            }
            else -> slots
                .filter { it.type != EdgeActionType.NONE }
                .map { slot ->
                    EdgeBinding(visualIndex = (slot.index / 2).coerceIn(0, 2), side = slot.side, slot = slot)
                }
        }

        /** The symbol a side button shows (Shift in its off state). */
        fun sideButtonLabel(slot: EdgeSlot, isShifted: Boolean = false): String = when (slot.type) {
            EdgeActionType.SHIFT -> if (isShifted) KeyMarkers.SHIFT_ON else KeyMarkers.SHIFT_OFF
            EdgeActionType.BACKSPACE -> "⌫"
            EdgeActionType.ENTER -> "↵"
            EdgeActionType.SPACE -> "␣"
            EdgeActionType.CHAR -> slot.value ?: ""
            EdgeActionType.EMOJI_PICKER -> "😊"
            EdgeActionType.NONE -> ""
        }
    }
}
