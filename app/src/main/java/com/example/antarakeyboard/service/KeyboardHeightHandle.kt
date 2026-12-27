package com.example.antarakeyboard.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The small grip at the top of the keyboard (a rounded outline with two dots). Dragging it up or
 * down changes the key height of the orientation in use – the main app's Key height sliders – in
 * their 5 % steps, saved and drawn while the finger moves; meanwhile it shows the value. Only
 * touches near the grip are taken, the rest of its strip passes them on (background swipes).
 */
@SuppressLint("ViewConstructor")
class KeyboardHeightHandle(context: Context, private val host: Host) : View(context) {

    interface Host {
        /** Saves [scale] as the key height of the orientation in use and redraws the keyboard. */
        fun applyKeyScale(scale: Float)
        /** Key height of the last finished redraw and the keyboard height it gave (px). */
        fun drawnHeight(): Pair<Float, Int>
        /** Height of the key rows (px): the first guess of how fast the keyboard grows. */
        fun rowsHeightPx(): Int
        /** The slider label of the orientation in use, e.g. "Key height: 115%". */
        fun label(percent: Int): String
        fun color(): Int
        fun onDragStart()
        fun onStep()
    }

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
    }
    private val grip = RectF()

    private var dragging = false
    private var startRawY = 0f
    private var startScale = KeyScale.DEFAULT
    private var startPx = 0
    private var guess = 1f
    private var current = KeyScale.DEFAULT

    override fun onDraw(canvas: Canvas) {
        val color = host.color()
        val cx = width / 2f
        val cy = height / 2f
        if (dragging) {
            text.color = color
            canvas.drawText(host.label(percent(current)), cx, cy - (text.ascent() + text.descent()) / 2, text)
            return
        }
        val faded = ColorUtils.setAlphaComponent(color, 0x99)
        outline.color = faded
        dot.color = faded
        val halfW = dp(GRIP_WIDTH_DP / 2)
        val halfH = dp(GRIP_HEIGHT_DP / 2)
        grip.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        canvas.drawRoundRect(grip, halfH, halfH, outline)
        canvas.drawCircle(cx - dp(DOT_OFFSET_DP), cy, dp(DOT_RADIUS_DP), dot)
        canvas.drawCircle(cx + dp(DOT_OFFSET_DP), cy, dp(DOT_RADIUS_DP), dot)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val (scale, px) = host.drawnHeight()
                if (abs(e.x - width / 2f) > dp(TOUCH_HALF_WIDTH_DP) || px <= 0) return false
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                startRawY = e.rawY
                startScale = scale
                startPx = px
                current = scale
                guess = (host.rowsHeightPx() / scale).coerceAtLeast(dp(MIN_GUESS_DP))
                host.onDragStart()
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val (scale, px) = host.drawnHeight()
                val pxPerScale = KeyScale.pxPerScale(startScale, startPx.toFloat(), scale, px.toFloat(), guess)
                // The keyboard's top edge follows the finger: up = taller
                val target = startPx + (startRawY - e.rawY)
                val next = KeyScale.handleScale(target, startPx.toFloat(), startScale, pxPerScale, current)
                if (next != current) {
                    current = next
                    host.applyKeyScale(next)
                    host.onStep()
                    invalidate()
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                dragging = false
                contentDescription = host.label(percent(current))
                invalidate()
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
            }

            else -> return dragging
        }
        return true
    }

    // Dragging is the only action; the click is reported for accessibility
    override fun performClick(): Boolean = super.performClick()

    private fun percent(scale: Float) = (scale * 100).roundToInt()

    companion object {
        /** Height of the handle's strip at the top of the keyboard. */
        const val STRIP_DP = 16

        private const val GRIP_WIDTH_DP = 22f
        private const val GRIP_HEIGHT_DP = 9f
        private const val DOT_OFFSET_DP = 3.5f
        private const val DOT_RADIUS_DP = 1.4f
        private const val TOUCH_HALF_WIDTH_DP = 40f
        private const val MIN_GUESS_DP = 50f
    }
}
