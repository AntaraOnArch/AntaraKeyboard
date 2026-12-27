package com.example.antarakeyboard.ui

import com.example.antarakeyboard.extensions.blend
import com.example.antarakeyboard.extensions.luminance
import kotlin.math.roundToInt

/**
 * The state shades of a key, made from its own fill so they work with every color (theme,
 * custom, per key): the pressed key, and the lighter top half of the split keys (. ? 123) and the
 * page keys. Dark fills get lighter and light fills darker (white cannot get any lighter); a
 * see-through fill (a side button without background) gets a veil of the key's text color.
 */
object KeyTints {
    /** Fill of a key while the finger is on it; [text] is the key's text (icon) color. */
    fun pressed(fill: Int, text: Int): Int =
        if ((fill ushr 24) < SEE_THROUGH_ALPHA) (text and 0x00FFFFFF) or (VEIL_ALPHA shl 24)
        else shade(fill, PRESSED)

    /** Top half of a split key and the whole page key: a little lighter, darker on a light key. */
    fun tinted(fill: Int): Int = shade(fill, TINT)

    /** A quiet mark on a key (␣ on the space keys): its fill, much darker on a light key, lighter on a dark one. */
    fun mark(fill: Int): Int {
        val target = if (luminance(fill) > LIGHT_LUMINANCE) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        return blend(fill or 0xFF000000.toInt(), target, MARK)
    }

    private fun shade(color: Int, amount: Float): Int {
        val light = luminance(color) > LIGHT_LUMINANCE
        val target = if (light) 0 else 255
        val f = if (light) amount * DARKEN_RATIO else amount
        fun mix(shift: Int): Int {
            val c = (color shr shift) and 0xFF
            return (c + (target - c) * f).roundToInt().coerceIn(0, 255) shl shift
        }
        return (color and 0xFF000000.toInt()) or mix(16) or mix(8) or mix(0)
    }

    private const val PRESSED = 0.25f
    private const val TINT = 0.12f
    private const val MARK = 0.4f
    /** Light keys are darkened by half as much: a dark shade shows more on them. */
    private const val DARKEN_RATIO = 0.5f
    private const val LIGHT_LUMINANCE = 0.6
    private const val SEE_THROUGH_ALPHA = 0x40
    private const val VEIL_ALPHA = 0x40
}
