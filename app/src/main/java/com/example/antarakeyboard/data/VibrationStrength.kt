package com.example.antarakeyboard.data

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * The Vibration strength slider (main app, 10 %–100 %) and what the vibrator is asked for at a
 * strength: the scale of a composed click (Android 11+ vibrators that have them), else the
 * amplitude of a short pulse, else – a vibrator that can't vary its strength – the pulse's length.
 * Pure, unit-tested.
 */
object VibrationStrength {
    const val MIN = 10
    const val MAX = 100
    const val STEP = 10
    const val DEFAULT = 50

    /** The shortest pulse a vibrator without amplitude control is asked for (ms). */
    const val MIN_PULSE_MS = 3L

    fun clamp(percent: Int): Int = percent.coerceIn(MIN, MAX)

    /** Scale (0–1) of a composed vibration; [boost] makes a feel heavier (the long press). */
    fun scale(percent: Int, boost: Float = 1f): Float = (clamp(percent) / 100f * boost).coerceIn(0f, 1f)

    /** Amplitude (1–255) of a pulse on a vibrator with amplitude control. */
    fun amplitude(percent: Int, boost: Float = 1f): Int =
        (scale(percent, boost) * 255).roundToInt().coerceIn(1, 255)

    /** Length of a pulse on a vibrator without amplitude control: [baseMs] at the default strength. */
    fun pulseMs(baseMs: Long, percent: Int): Long =
        (baseMs * clamp(percent) / DEFAULT.toFloat()).roundToLong().coerceAtLeast(MIN_PULSE_MS)
}
