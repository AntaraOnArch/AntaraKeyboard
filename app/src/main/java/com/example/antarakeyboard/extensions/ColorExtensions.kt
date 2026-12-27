package com.example.antarakeyboard.extensions

import kotlin.math.pow
import kotlin.math.roundToInt

/** [from] mixed with [to] by [ratio] (0 = [from], 1 = [to]), every channel including the alpha. */
fun blend(from: Int, to: Int, ratio: Float): Int {
    fun mix(shift: Int): Int {
        val a = (from shr shift) and 0xFF
        val b = (to shr shift) and 0xFF
        return (a + (b - a) * ratio).roundToInt().coerceIn(0, 255) shl shift
    }
    return mix(24) or mix(16) or mix(8) or mix(0)
}

/** Relative luminance (WCAG) of an ARGB color, 0 (black) … 1 (white); the alpha is ignored. */
fun luminance(color: Int): Double {
    fun channel(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel((color shr 16) and 0xFF) +
        0.7152 * channel((color shr 8) and 0xFF) +
        0.0722 * channel(color and 0xFF)
}
