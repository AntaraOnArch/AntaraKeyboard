package com.example.antarakeyboard.service

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Key height and row spacing sliders (main app) and the keyboard's height handle.
 *
 * Key height changes only the drawn key height ([com.example.antarakeyboard.ui.KeyView.heightStretch]); key widths and the
 * spacing between keys and rows stay as tuned. Row spacing adds (or removes) vertical space
 * between rows and touches nothing else.
 */
object KeyScale {
    const val MIN = 0.6f
    const val MAX = 1.5f
    const val DEFAULT = 1f

    /** 3-row portrait triangles are drawn this much taller at 100 % on the slider. */
    const val THREE_ROW_TRIANGLE_DEFAULT = 1.5f

    /** 3-row cubes are drawn this much taller at 100 % on the slider (easier to hit). */
    const val THREE_ROW_CUBE_DEFAULT = 1.2f

    /** Row spacing slider range in dp (0 = tuned default). */
    const val ROW_SPACING_MIN_DP = -8
    const val ROW_SPACING_MAX_DP = 16

    fun clamp(requested: Float): Float = requested.coerceIn(MIN, MAX)

    fun clampRowSpacing(dp: Int): Int = dp.coerceIn(ROW_SPACING_MIN_DP, ROW_SPACING_MAX_DP)

    /**
     * Honeycomb row overlap for hexagons of height [hexHeight] (at 100 %) stretched by [stretch].
     * A hexagon tip is a quarter of its height; the overlap grows by exactly the tip growth,
     * so neighboring rows stay interlocked with the same gap.
     */
    fun honeycombOverlap(baseOverlap: Int, hexHeight: Float, stretch: Float): Int =
        (baseOverlap + hexHeight * 0.25f * (stretch - 1f)).roundToInt()

    /** Steps of the key height slider and the height handle (5 %). */
    const val STEP = 0.05f

    /** [scale] on the slider's 5 % steps, within its range. */
    fun snap(scale: Float): Float = clamp((scale / STEP).roundToInt() * STEP)

    /**
     * Key height for the height handle dragged so the keyboard would be [targetPx] tall. The
     * keyboard height grows linearly with the key height (only the drawn keys stretch), by
     * [pxPerScale] for 1.0, from [startPx] at [startScale]. Stays at [current] until the finger
     * is well past the middle between two steps, so a trembling finger doesn't flip between them.
     */
    fun handleScale(targetPx: Float, startPx: Float, startScale: Float, pxPerScale: Float, current: Float): Float {
        val wanted = startScale + (targetPx - startPx) / pxPerScale
        return if (abs(wanted - current) < STEP * HANDLE_HYSTERESIS) current else snap(wanted)
    }

    /**
     * Keyboard height per 1.0 of key height, measured from two drawn heights; [guess] while both
     * are the same key height, or when the keyboard stopped growing (it is capped at a share of
     * the screen), so the handle never jumps.
     */
    fun pxPerScale(startScale: Float, startPx: Float, scale: Float, px: Float, guess: Float): Float {
        if (abs(scale - startScale) < STEP / 2) return guess
        val measured = (px - startPx) / (scale - startScale)
        return if (measured > guess / 4) measured else guess
    }

    private const val HANDLE_HYSTERESIS = 0.7f
}
