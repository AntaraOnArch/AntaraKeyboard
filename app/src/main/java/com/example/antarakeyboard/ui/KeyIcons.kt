package com.example.antarakeyboard.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.model.KeyShape
import kotlin.math.min

/**
 * Vector icons of the function keys, drawn in code on a 24-unit grid: Shift (outlined when off,
 * filled when on), Backspace, Enter, Space and Close. Every key shape, size and color gets the
 * same crisp icon – keys, side buttons, the editors, the emoji panel, the tutorial – where the
 * Unicode arrows were tiny and looked different in every font.
 */
object KeyIcons {
    enum class Kind { SHIFT, SHIFT_ON, BACKSPACE, ENTER, SPACE, CLOSE }

    /** Largest icon on a key (classic keys are big), in dp. */
    const val MAX_KEY_ICON_DP = 24f
    /** Largest icon of a side button beside the rows, in dp. */
    const val MAX_SIDE_ICON_DP = 20f

    /** The icon drawn instead of [label], or null for a label drawn as text. */
    fun kindOf(label: String): Kind? = when (label) {
        KeyMarkers.SHIFT_OFF -> Kind.SHIFT
        KeyMarkers.SHIFT_ON -> Kind.SHIFT_ON
        "⌫" -> Kind.BACKSPACE
        "↵" -> Kind.ENTER
        "␣" -> Kind.SPACE
        "✕" -> Kind.CLOSE
        else -> null
    }

    /**
     * Icon size (px) on a key [w] wide whose drawn shape is [shapeH] tall: the same for every key
     * of a row however wide it is (Shift, ⌫, Enter, a classic side button), at most [maxPx].
     */
    fun keyIconSize(w: Float, shapeH: Float, maxPx: Float): Float =
        min(shapeH * KEY_HEIGHT_RATIO, w * KEY_WIDTH_RATIO).coerceAtMost(maxPx)

    /**
     * Icon size (px) of a side button beside the rows, [w] × [h] px big, at most [maxPx]; [filled]:
     * it sits inside the button's key-like fill.
     */
    fun sideIconSize(w: Float, h: Float, maxPx: Float, filled: Boolean = false): Float =
        (min(w, h) * if (filled) SIDE_FILLED_RATIO else SIDE_RATIO).coerceAtMost(maxPx)

    /** [kind] as a drawable sized like on a key of the drawable's size (a classic side button). */
    fun keyDrawable(kind: Kind, color: Int, maxPx: Float) = KeyIconDrawable(kind, color) { w, h ->
        keyIconSize(w.toFloat(), KeyView.shapeHeight(KeyShape.CLASSIC, w.toFloat(), h.toFloat()), maxPx)
    }

    /** [kind] as a drawable sized like on a side button beside the rows ([filled]: inside its fill). */
    fun sideDrawable(kind: Kind, color: Int, maxPx: Float, filled: Boolean) = KeyIconDrawable(kind, color) { w, h ->
        sideIconSize(w.toFloat(), h.toFloat(), maxPx, filled)
    }

    /** Draws [kind] [size] px square, centered at ([cx], [cy]), in [color]. */
    fun draw(canvas: Canvas, kind: Kind, cx: Float, cy: Float, size: Float, color: Int, paint: Paint, path: Path) {
        val u = size / GRID
        val x0 = cx - size / 2f
        val y0 = cy - size / 2f
        fun moveTo(x: Float, y: Float) = path.moveTo(x0 + x * u, y0 + y * u)
        fun lineTo(x: Float, y: Float) = path.lineTo(x0 + x * u, y0 + y * u)

        path.reset()
        when (kind) {
            Kind.SHIFT, Kind.SHIFT_ON -> {
                moveTo(12f, 3.5f); lineTo(20.5f, 12f); lineTo(15.5f, 12f); lineTo(15.5f, 20f)
                lineTo(8.5f, 20f); lineTo(8.5f, 12f); lineTo(3.5f, 12f); path.close()
            }
            Kind.BACKSPACE -> {
                moveTo(2.5f, 12f); lineTo(7.5f, 5.5f); lineTo(21.5f, 5.5f); lineTo(21.5f, 18.5f)
                lineTo(7.5f, 18.5f); path.close()
                moveTo(11f, 9f); lineTo(17f, 15f)
                moveTo(17f, 9f); lineTo(11f, 15f)
            }
            Kind.ENTER -> {
                moveTo(19f, 6f); lineTo(19f, 13f); lineTo(5.5f, 13f)
                moveTo(9.5f, 9f); lineTo(5.5f, 13f); lineTo(9.5f, 17f)
            }
            Kind.SPACE -> {
                moveTo(4f, 11f); lineTo(4f, 16f); lineTo(20f, 16f); lineTo(20f, 11f)
            }
            Kind.CLOSE -> {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }

        paint.color = color
        paint.style = if (kind == Kind.SHIFT_ON) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        paint.strokeWidth = STROKE * u
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawPath(path, paint)
    }

    private const val GRID = 24f
    private const val STROKE = 2f
    private const val KEY_HEIGHT_RATIO = 0.52f
    private const val KEY_WIDTH_RATIO = 0.6f
    private const val SIDE_RATIO = 0.8f
    private const val SIDE_FILLED_RATIO = 0.6f
}

/** A [KeyIcons] icon as a drawable, centered in its bounds, [sizeFor] (width, height) px big. */
class KeyIconDrawable(
    private val kind: KeyIcons.Kind,
    color: Int,
    private val sizeFor: (w: Int, h: Int) -> Float
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var alphaValue = 255

    var color: Int = color
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val size = sizeFor(b.width(), b.height())
        if (size <= 0f) return
        val a = (color ushr 24) * alphaValue / 255
        KeyIcons.draw(
            canvas, kind, b.exactCenterX(), b.exactCenterY(), size,
            (color and 0x00FFFFFF) or (a shl 24), paint, path
        )
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
