package com.example.antarakeyboard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withClip
import com.example.antarakeyboard.R
import com.example.antarakeyboard.extensions.dpF
import com.example.antarakeyboard.extensions.themeColor
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyShape
import kotlin.math.min

class KeyView @JvmOverloads constructor(
    ctx: Context,
    attrs: AttributeSet? = null
) : AppCompatTextView(ctx, attrs) {

    var shape: KeyShape = KeyShape.HEX
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var isSpecial: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            applyTextColor()
            invalidate()
        }

    var hideStroke: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** Outline color and width (px) instead of the theme's key stroke (null = theme). */
    var customStrokeColor: Int? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    var customStrokeWidthPx: Float? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var hideFill: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var manualLabelSizeSp: Float? = null

    /**
     * Key height slider factor. The drawn shape gets taller/shorter by this factor and the view
     * grows by exactly the shape's growth, so the space around the shape (row spacing) stays.
     */
    var heightStretch: Float = 1f
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    /** Box height before [heightStretch] (from onMeasure); shapes are built in this box. */
    private var baseBoxHeight = 0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var customBgColor: Int? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var triangleFlipped: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var forceSquare: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    /**
     * Places of the row this key covers: space keys next to each other are one key
     * ([com.example.antarakeyboard.model.SpaceKeys]), drawn with one outline over their places.
     */
    var spanCount: Int = 1
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    /** Gap between the covered places (negative: overlapping triangles), as in the row. */
    var spanGapPx: Float = 0f
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    var hideCompletely: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /* ───────── SPLIT KEY MODE ───────── */

    var useSplitLabels: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var mainLabel: String = ""
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var swipeUpLabel: String? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** The whole key in the lighter tint of a split key's top half (page switches: 123, abc, 1/2 …). */
    var tinted: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** A space key that shows a quiet ␣ (the shapes where a space key is as small as a letter). */
    var spaceMark: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }


    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpF(1.25f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = false
    }

    private val splitMainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        isFakeBoldText = false
    }

    private val splitSmallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        isFakeBoldText = false
    }

    private val splitBounds = android.graphics.Rect()

    // Cached paint for overlay to avoid allocation in onDraw
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // Cached path for overlay to avoid allocation in onDraw
    private val overlayPath = Path()

    private val path = Path()
    private val stretchMatrix = Matrix()

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPath = Path()

    // Theme colors for keys without their own colors (resolved once, the theme never changes)
    private val themeKeyFill = context.themeColor(R.attr.keyFill, 0xFF777777.toInt())
    private val themeKeyStroke = context.themeColor(R.attr.keyStroke, 0xFF222222.toInt())
    private val themeEnterFill = context.themeColor(R.attr.enterFill, 0xFF2E55E7.toInt())

    init {
        gravity = Gravity.CENTER
        includeFontPadding = false
        setPadding(0, 0, 0, 0)
        isAllCaps = false
        applyTextColor()
        maxLines = 1
        ellipsize = null
        setTextColor(context.themeColor(R.attr.keyText, 0xFFFFFFFF.toInt()))

        // Accessibility
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isFocusable = true
    }

    override fun setText(text: CharSequence?, type: BufferType?) {
        super.setText(text, type)
        contentDescription = getAccessibleDescription(text?.toString())
    }

    private fun getAccessibleDescription(label: String?): String {
        if (label.isNullOrEmpty()) return ""
        val res = when (label) {
            "⇧", KeyMarkers.SHIFT_ON -> R.string.a11y_shift
            "⌫" -> R.string.a11y_backspace
            "↵" -> R.string.a11y_enter
            "123", KeyMarkers.PAGE_2 -> R.string.a11y_numbers
            KeyMarkers.PAGE_1 -> R.string.a11y_more_symbols
            "ABC", "abc" -> R.string.a11y_letters
            " " -> R.string.a11y_space
            "." -> R.string.a11y_period
            "," -> R.string.a11y_comma
            "?" -> R.string.a11y_question
            "!" -> R.string.a11y_exclamation
            "@" -> R.string.a11y_at
            "#" -> R.string.a11y_hash
            "$" -> R.string.a11y_dollar
            "%" -> R.string.a11y_percent
            "&" -> R.string.a11y_ampersand
            "*" -> R.string.a11y_asterisk
            "(" -> R.string.a11y_open_paren
            ")" -> R.string.a11y_close_paren
            "-" -> R.string.a11y_minus
            "+" -> R.string.a11y_plus
            "=" -> R.string.a11y_equals
            "/" -> R.string.a11y_slash
            ":" -> R.string.a11y_colon
            ";" -> R.string.a11y_semicolon
            "'" -> R.string.a11y_apostrophe
            "\"" -> R.string.a11y_quote
            else -> return if (label.length == 1) context.getString(R.string.a11y_key, label) else label
        }
        return context.getString(res)
    }

    override fun setPressed(pressed: Boolean) {
        val changed = pressed != isPressed
        super.setPressed(pressed)
        if (changed) invalidate()
    }

    private fun applyTextColor() {
        val c = if (isSpecial) {
            context.themeColor(R.attr.enterText, 0xFFFFFFFF.toInt())
        } else {
            context.themeColor(R.attr.keyText, 0xFFFFFFFF.toInt())
        }
        setTextColor(c)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)

        var w = measuredWidth
        var h = measuredHeight

        // HEX_TALL must be allowed to stay taller than wide, otherwise the LayoutParams
        // height from MyKeyboardService has no effect.
        if (forceSquare && shape != KeyShape.HEX_TALL) {
            // A spanning key forces each of its places square, like the keys beside it
            val s = min(placeWidth(w.toFloat()).toInt(), h)
            w = if (spanCount > 1) (s * spanCount + spanGapPx * (spanCount - 1)).toInt() else s
            h = s
        }

        baseBoxHeight = h
        if (heightStretch != 1f) {
            h = (h + baseShapeHeight(placeWidth(w.toFloat()), h.toFloat()) * (heightStretch - 1f))
                .toInt().coerceAtLeast(1)
        }

        if (w != measuredWidth || h != measuredHeight) setMeasuredDimension(w, h)
    }

    private fun baseShapeHeight(w: Float, h: Float): Float = shapeHeight(shape, w, h)

    /** Width of one place of a key [w] wide ([spanCount] places, [spanGapPx] apart). */
    private fun placeWidth(w: Float): Float =
        if (spanCount > 1) (w - spanGapPx * (spanCount - 1)) / spanCount else w

    /** Shapes whose proportions are fixed: built at 100 % and stretched vertically afterward. */
    private fun stretchesByTransform(): Boolean = when (shape) {
        KeyShape.HEX, KeyShape.HEX_TALL, KeyShape.TRIANGLE -> true
        // Circle, cube and half-hexes already fill whatever box they get
        else -> false
    }

    override fun onDraw(canvas: Canvas) {
        if (hideCompletely) return

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) {
            super.onDraw(canvas)
            return
        }

        val base = customBgColor ?: if (isSpecial) themeEnterFill else themeKeyFill
        // Pressed: the key's own color a shade lighter (darker on a light key)
        val bg = if (isPressed) KeyTints.pressed(base, currentTextColor) else base

        fill.color = if (tinted && !useSplitLabels) KeyTints.tinted(bg) else bg
        stroke.color = customStrokeColor ?: themeKeyStroke
        stroke.strokeWidth = customStrokeWidthPx ?: dpF(1.25f)

        val inset = stroke.strokeWidth * 0.5f + dpF(0.75f)
        val r = w - inset
        val b = h - inset

        if (r <= inset || b <= inset) {
            super.onDraw(canvas)
            return
        }

        path.reset()
        if (heightStretch != 1f && stretchesByTransform() && baseBoxHeight > 0) {
            // Build the 100 % shape in the original box, centered, then stretch it vertically
            val cy = h * 0.5f
            val halfBase = baseBoxHeight * 0.5f - inset
            buildShapePath(path, inset, cy - halfBase, r, cy + halfBase)
            stretchMatrix.setScale(1f, heightStretch, w * 0.5f, cy)
            path.transform(stretchMatrix)
        } else {
            buildShapePath(path, inset, inset, r, b)
        }

        if (!hideFill) {
            canvas.drawPath(path, fill)
        }
        if (useSplitLabels) {
            drawTopHalfOverlay(canvas, path, inset, inset, r, b, bg)
        }

        if (!hideStroke) {
            canvas.drawPath(path, stroke)
        }

        if (useSplitLabels) {
            drawSplitLabels(canvas, inset, inset, r, b)
        } else if (spaceMark) {
            // ␣ in a shade of the space key itself, whatever the text color
            val markW = placeWidth(w) - 2f * inset
            val size = KeyIcons.keyIconSize(markW, shapeHeight(shape, markW, b - inset), dpF(KeyIcons.MAX_KEY_ICON_DP))
            KeyIcons.draw(
                canvas, KeyIcons.Kind.SPACE, (inset + r) * 0.5f, (inset + b) * 0.5f, size,
                KeyTints.mark(bg), iconPaint, iconPath
            )
        } else {
            drawDefaultLabel(canvas, inset, inset, r, b)
        }
    }


    private fun drawTopHalfOverlay(
        canvas: Canvas,
        shapePath: Path,
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        baseColor: Int
    ) {
        val h = b - t

        // Reuse cached paint - just update color (the base is already the pressed color)
        overlayPaint.color = KeyTints.tinted(baseColor)

        // Reuse cached path - reset and rebuild
        overlayPath.reset()
        overlayPath.addRect(l, t, r, t + h * 0.48f, Path.Direction.CW)

        canvas.withClip(shapePath) { drawPath(overlayPath, overlayPaint) }
    }

    private fun drawSplitLabels(
        canvas: Canvas,
        l: Float,
        t: Float,
        r: Float,
        b: Float
    ) {
        val textColor = currentTextColor
        val h = b - t
        val cx = (l + r) * 0.5f

        splitMainPaint.color = textColor
        splitSmallPaint.color = ColorUtils.setAlphaComponent(textColor, 220)

        splitMainPaint.textAlign = Paint.Align.CENTER
        splitSmallPaint.textAlign = Paint.Align.CENTER

        val mainText = mainLabel.ifBlank { text?.toString().orEmpty() }
        val baseSize = spToPx(manualLabelSizeSp ?: 14f)
        splitMainPaint.textSize = baseSize * splitScale(mainText, SPLIT_MAIN_SCALE)
        splitSmallPaint.textSize = baseSize * splitScale(swipeUpLabel.orEmpty(), SPLIT_SMALL_SCALE)
        splitMainPaint.isFakeBoldText = mainText in SPLIT_BOLD_LABELS
        splitSmallPaint.isFakeBoldText = swipeUpLabel in SPLIT_BOLD_LABELS

        // Centered on the glyph itself, so tiny marks like . and , sit where they are expected
        swipeUpLabel?.takeIf { it.isNotBlank() }?.let { txt ->
            splitSmallPaint.getTextBounds(txt, 0, txt.length, splitBounds)
            canvas.drawText(txt, cx, t + h * 0.26f - splitBounds.exactCenterY(), splitSmallPaint)
        }

        if (mainText.isNotBlank()) {
            splitMainPaint.getTextBounds(mainText, 0, mainText.length, splitBounds)
            canvas.drawText(mainText, cx, t + h * 0.66f - splitBounds.exactCenterY(), splitMainPaint)
        }
    }

    /** Size of a split label relative to the key's label size; thin marks are drawn bigger to stay visible. */
    private fun splitScale(label: String, default: Float): Float = SPLIT_LABEL_SCALES[label] ?: default

    private fun drawDefaultLabel(canvas: Canvas, l: Float, t: Float, r: Float, b: Float) {
        val label = text?.toString().orEmpty()
        if (label.isEmpty()) return

        val baseCx = (l + r) * 0.5f
        val cx = when (shape) {
            KeyShape.HEX_HALF_LEFT -> baseCx + (r - l) * 0.10f
            KeyShape.HEX_HALF_RIGHT -> baseCx - (r - l) * 0.10f
            else -> baseCx
        }
        val cy = (t + b) * 0.5f

        // Shift, ⌫, Enter …: a vector icon sized by the drawn shape
        KeyIcons.kindOf(label)?.let { kind ->
            val w = r - l
            val size = KeyIcons.keyIconSize(w, shapeHeight(shape, w, b - t), dpF(KeyIcons.MAX_KEY_ICON_DP))
            KeyIcons.draw(canvas, kind, cx, cy, size, currentTextColor, iconPaint, iconPath)
            return
        }

        textPaint.color = currentTextColor

        val sizeSp = manualLabelSizeSp ?: when {
            label.length == 1 -> if (shape == KeyShape.TRIANGLE) 14f else 15f
            label in KeyMarkers.PAGE_KEYS || KeyMarkers.isPageLabel(label) -> 13f
            else -> 12f
        }

        textPaint.textSize = spToPx(sizeSp)

        // Long labels (custom long-press text): shrink to fit, then ellipsize
        val maxW = (r - l) * 0.84f
        val fullW = textPaint.measureText(label)
        if (fullW > maxW && fullW > 0f) {
            val minPx = spToPx(MIN_LABEL_SP)
            textPaint.textSize = maxOf(minPx, textPaint.textSize * maxW / fullW)
        }
        val drawnLabel = if (textPaint.measureText(label) > maxW) {
            TextUtils.ellipsize(label, textPaint, maxW, TextUtils.TruncateAt.END).toString()
        } else {
            label
        }

        val fm = textPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f

        canvas.drawText(drawnLabel, cx, baseline, textPaint)
    }

    private fun buildShapePath(p: Path, l: Float, t: Float, r: Float, b: Float) {
        if (spanCount < 2) {
            buildShapePath(p, shape, l, t, r, b, triangleFlipped)
            return
        }
        // Every place inset like a single key, at its place in the row
        val inset = l
        val place = placeWidth(width.toFloat())
        val lefts = FloatArray(spanCount) { i -> i * (place + spanGapPx) + inset }
        val rights = FloatArray(spanCount) { i -> i * (place + spanGapPx) + place - inset }
        buildSpanPath(p, shape, lefts, rights, t, b, triangleFlipped)
    }

    private fun spToPx(sp: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)

    private fun dpF(v: Float): Float = v.dpF(resources)

    companion object {
        // Smallest size a long label shrinks to before it is ellipsized
        private const val MIN_LABEL_SP = 8f

        private const val SPLIT_MAIN_SCALE = 1f
        private const val SPLIT_SMALL_SCALE = 0.52f
        /** Split labels (main and swipe-up) that differ from the defaults above. */
        private val SPLIT_LABEL_SCALES = mapOf(
            "." to 2.0f,
            "," to 1.45f,
            "!" to 1.1f,
            "123" to 0.85f,
            "abc" to 0.85f,
            "ABC" to 0.85f,
            "😊" to 0.8f
        )
        /** Thin marks that are also drawn bold. */
        private val SPLIT_BOLD_LABELS = setOf("!")

        /** Outline of a [shape] key in the box [l], [t], [r], [b] (also side buttons and island cells). */
        fun buildShapePath(
            p: Path, shape: KeyShape, l: Float, t: Float, r: Float, b: Float, triangleFlipped: Boolean = false
        ) {
            when (shape) {
                KeyShape.HEX -> buildHex(p, l, t, r, b)
                KeyShape.HEX_TALL -> buildTallHex(p, l, t, r, b)

                KeyShape.HEX_HALF_LEFT -> buildHalfHexLeft(p, l, t, r, b)
                KeyShape.HEX_HALF_RIGHT -> buildHalfHexRight(p, l, t, r, b)
                KeyShape.TRIANGLE -> buildTriangle(p, l, t, r, b, triangleFlipped)
                KeyShape.CIRCLE -> buildCircle(p, l, t, r, b)
                KeyShape.CUBE, KeyShape.CLASSIC, KeyShape.CLASSIC_NUMBERS -> buildCubeFront(p, l, t, r, b)
            }
        }

        /**
         * One outline over several places of a row ([lefts] / [rights]: each place's box): fused
         * hexagons with their tips kept (the honeycomb still interlocks), a trapezoid of the
         * alternating triangles, a pill of circles, one long rounded square of cubes.
         */
        fun buildSpanPath(
            p: Path, shape: KeyShape, lefts: FloatArray, rights: FloatArray, t: Float, b: Float,
            firstFlipped: Boolean = false
        ) {
            val n = lefts.size
            val l = lefts.first()
            val r = rights.last()
            val w = rights.first() - l
            val h = b - t
            val cy = t + h * 0.5f
            when (shape) {
                KeyShape.HEX, KeyShape.HEX_TALL -> {
                    val rx = if (shape == KeyShape.HEX) min(w, h) * 0.48f else w * 0.48f
                    val ry = if (shape == KeyShape.HEX) rx else h * 0.48f
                    val dx = 0.8660254f * rx
                    val dy = 0.5f * ry
                    fun cx(i: Int) = (lefts[i] + rights[i]) * 0.5f
                    p.moveTo(cx(0) - dx, cy - dy)
                    for (i in 0 until n) {
                        p.lineTo(cx(i) - dx, cy - dy)
                        p.lineTo(cx(i), cy - ry)
                        p.lineTo(cx(i) + dx, cy - dy)
                    }
                    p.lineTo(cx(n - 1) + dx, cy + dy)
                    for (i in n - 1 downTo 0) {
                        p.lineTo(cx(i) + dx, cy + dy)
                        p.lineTo(cx(i), cy + ry)
                        p.lineTo(cx(i) - dx, cy + dy)
                    }
                    p.close()
                }

                KeyShape.TRIANGLE -> {
                    // Same heights as buildTriangle; the places alternate up and down
                    val triangleHeight = min(h, w * 0.4f)
                    val topY = cy - triangleHeight * 0.7f
                    val bottomY = cy + triangleHeight * 0.7f
                    val firstUp = !firstFlipped
                    val lastUp = if ((n - 1) % 2 == 0) firstUp else !firstUp
                    val firstCx = (l + rights.first()) * 0.5f
                    val lastCx = (lefts.last() + r) * 0.5f
                    p.moveTo(if (firstUp) firstCx else l, topY)
                    p.lineTo(if (lastUp) lastCx else r, topY)
                    p.lineTo(if (lastUp) r else lastCx, bottomY)
                    p.lineTo(if (firstUp) l else firstCx, bottomY)
                    p.close()
                }

                KeyShape.CIRCLE ->
                    p.addRoundRect(l, t, r, b, min(w, h) * 0.5f, h * 0.5f, Path.Direction.CW)

                KeyShape.CUBE, KeyShape.CLASSIC, KeyShape.CLASSIC_NUMBERS -> {
                    val pad = min(w, h) * 0.06f
                    val rr = min(w, h) * 0.14f
                    p.addRoundRect(l + pad, t + pad, r - pad, b - pad, rr, rr, Path.Direction.CW)
                }

                KeyShape.HEX_HALF_LEFT, KeyShape.HEX_HALF_RIGHT -> {
                    // Not used for row keys: the places side by side
                    val one = Path()
                    for (i in 0 until n) {
                        one.reset()
                        buildShapePath(one, shape, lefts[i], t, rights[i], b)
                        p.op(one, Path.Op.UNION)
                    }
                }
            }
        }

        private fun buildHex(p: Path, l: Float, t: Float, r: Float, b: Float) {
            val w = r - l
            val h = b - t
            val cx = l + w * 0.5f
            val cy = t + h * 0.5f

            val radius = min(w, h) * 0.48f
            val dx = 0.8660254f * radius
            val dy = 0.5f * radius

            p.moveTo(cx, cy - radius)
            p.lineTo(cx + dx, cy - dy)
            p.lineTo(cx + dx, cy + dy)
            p.lineTo(cx, cy + radius)
            p.lineTo(cx - dx, cy + dy)
            p.lineTo(cx - dx, cy - dy)
            p.close()
        }

        private fun buildTallHex(p: Path, l: Float, t: Float, r: Float, b: Float) {
            val w = r - l
            val h = b - t
            val cx = l + w * 0.5f
            val cy = t + h * 0.5f

            // same hex angle as buildHex, only stretched vertically
            val rx = w * 0.48f
            val ry = h * 0.48f

            val dx = 0.8660254f * rx
            val dy = 0.5f * ry

            p.reset()
            p.moveTo(cx, cy - ry)
            p.lineTo(cx + dx, cy - dy)
            p.lineTo(cx + dx, cy + dy)
            p.lineTo(cx, cy + ry)
            p.lineTo(cx - dx, cy + dy)
            p.lineTo(cx - dx, cy - dy)
            p.close()
        }

        private fun buildHalfHexLeft(p: Path, l: Float, t: Float, r: Float, b: Float) {
            val w = r - l
            val h = b - t
            val cy = t + h * 0.5f
            val insetX = w * 0.18f

            p.moveTo(r, t)
            p.lineTo(r, b)
            p.lineTo(l + insetX, b)
            p.lineTo(l, cy)
            p.lineTo(l + insetX, t)
            p.close()
        }

        private fun buildHalfHexRight(p: Path, l: Float, t: Float, r: Float, b: Float) {
            val w = r - l
            val h = b - t
            val cy = t + h * 0.5f
            val insetX = w * 0.18f

            p.moveTo(l, t)
            p.lineTo(r - insetX, t)
            p.lineTo(r, cy)
            p.lineTo(r - insetX, b)
            p.lineTo(l, b)
            p.close()
        }

        private fun buildTriangle(
            p: Path,
            l: Float,
            t: Float,
            r: Float,
            b: Float,
            flipped: Boolean
        ) {
            val width = r - l
            val height = b - t

            val centerX = (l + r) * 0.5f
            val centerY = (t + b) * 0.5f

            /*
             * The triangle uses the full width but only about 46 % of the height,
             * giving a wide base and an obtuse angle at the tip.
             */
            val triangleHeight = min(
                height,
                width * 0.4f
            )

            val topY = centerY - triangleHeight * 0.7f
            val bottomY = centerY + triangleHeight * 0.7f

            if (!flipped) {
                // tip up, wide base down
                p.moveTo(centerX, topY)
                p.lineTo(l, bottomY)
                p.lineTo(r, bottomY)
            } else {
                // wide base up, tip down
                p.moveTo(l, topY)
                p.lineTo(r, topY)
                p.lineTo(centerX, bottomY)
            }

            p.close()
        }

        private fun buildCircle(p: Path, l: Float, t: Float, r: Float, b: Float) {
            p.addOval(l, t, r, b, Path.Direction.CW)
        }

        private fun buildCubeFront(p: Path, l: Float, t: Float, r: Float, b: Float) {
            val w = r - l
            val h = b - t
            val pad = min(w, h) * 0.06f
            val rr = min(w, h) * 0.14f
            p.addRoundRect(
                l + pad,
                t + pad,
                r - pad,
                b - pad,
                rr,
                rr,
                Path.Direction.CW
            )
        }

        /** Height of the drawn [shape] inside a w×h box at 100 % (see the build* functions). */
        fun shapeHeight(shape: KeyShape, w: Float, h: Float): Float = when (shape) {
            KeyShape.HEX -> min(w, h) * 0.96f
            KeyShape.HEX_TALL -> h * 0.96f
            KeyShape.TRIANGLE -> min(h, w * 0.4f) * 1.4f
            KeyShape.CUBE, KeyShape.CLASSIC, KeyShape.CLASSIC_NUMBERS -> h - 2f * min(w, h) * 0.06f
            KeyShape.CIRCLE,
            KeyShape.HEX_HALF_LEFT,
            KeyShape.HEX_HALF_RIGHT -> h
        }
    }
}
