package com.example.antarakeyboard.service

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi

/**
 * Vibration feedback of the keyboard: one click when anything that types or acts is touched (keys,
 * side buttons, the landscape island, emojis, suggestions), a heavier one when the long-press
 * popup opens, a light tick per step of the height handle – all through the vibrator, so every
 * key feels the same. The app's Vibration switch turns it off; Android files it as touch feedback,
 * so its own touch-vibration setting applies on top.
 */
class HapticManager(context: Context) {

    /** The three feels; [fallbackMs] is the plain vibration before Android 10's predefined effects. */
    private enum class Feel(val fallbackMs: Long) { CLICK(12L), HEAVY(30L), TICK(6L) }

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vibratorManager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var enabled: Boolean = true

    /** The main app's Vibration switch. */
    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    /** A key, side button, island symbol, emoji or suggestion was touched. */
    fun onKeyDown() = play(Feel.CLICK)

    /** The long-press popup opened. */
    fun onLongPress() = play(Feel.HEAVY)

    /** One step of the height handle. */
    fun onTick() = play(Feel.TICK)

    private fun play(feel: Feel) {
        if (!enabled) return
        val vib = vibrator ?: return
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                vib.vibrate(VibrationEffect.createPredefined(predefined(feel)))
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                vib.vibrate(VibrationEffect.createOneShot(feel.fallbackMs, VibrationEffect.DEFAULT_AMPLITUDE))
            else -> {
                @Suppress("DEPRECATION")
                vib.vibrate(feel.fallbackMs)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun predefined(feel: Feel): Int = when (feel) {
        Feel.CLICK -> VibrationEffect.EFFECT_CLICK
        Feel.HEAVY -> VibrationEffect.EFFECT_HEAVY_CLICK
        Feel.TICK -> VibrationEffect.EFFECT_TICK
    }
}
