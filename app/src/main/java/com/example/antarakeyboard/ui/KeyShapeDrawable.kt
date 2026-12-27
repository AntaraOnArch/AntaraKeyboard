package com.example.antarakeyboard.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import com.example.antarakeyboard.model.KeyShape
import kotlin.math.min

/**
 * A key's shape filled with [color], for what looks like a key without being a [KeyView] (the
 * side buttons): the same outline as the keys ([KeyView.buildShapePath]). Hexagons and circles
 * keep their proportions in the middle of the bounds; triangles get a rounded square (a lone
 * triangle beside the rows looks lost); classic keys fill the bounds like their neighbors.
 */
class KeyShapeDrawable(
    private val shape: KeyShape,
    color: Int,
    /** Space around the shape, like the keys' stroke inset (px). */
    private val insetPx: Float
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width() - 2 * insetPx
        val h = b.height() - 2 * insetPx
        if (w <= 0f || h <= 0f) return
        val drawn = when (shape) {
            KeyShape.TRIANGLE -> KeyShape.CUBE
            KeyShape.HEX_TALL, KeyShape.HEX_HALF_LEFT, KeyShape.HEX_HALF_RIGHT -> KeyShape.HEX
            else -> shape
        }
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        // Classic keys fill their box; the other shapes sit in a square in the middle
        val (halfW, halfH) = if (drawn == KeyShape.CLASSIC || drawn == KeyShape.CLASSIC_NUMBERS) {
            w / 2f to h / 2f
        } else {
            val side = min(w, h) / 2f
            side to side
        }
        path.reset()
        KeyView.buildShapePath(path, drawn, cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** Space around a classic key's fill in its box, like [KeyView]'s outline inset (dp). */
        const val CLASSIC_INSET_DP = 1.375f
    }
}
