package com.example.antarakeyboard.service

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import com.example.antarakeyboard.data.VibrationStrength

/**
 * Vibration feedback of the keyboard: one click when anything that types or acts is touched (keys,
 * side buttons, the landscape island, emojis, suggestions), a heavier one when the long-press
 * popup opens, a light tick per step of the height handle – all through the vibrator, so every
 * key feels the same, at the main app's Vibration strength ([VibrationStrength]): composed clicks
 * on Android 11+ vibrators that have them, else short pulses of that amplitude, else (a vibrator
 * that can't vary its strength) of that length. The app's Vibration switch turns it off; Android
 * files it as touch feedback, so its own touch-vibration setting applies on top.
 */
class HapticManager(context: Context) {

    /** The three feels: the pulse length at the default strength, and how much heavier they are. */
    private enum class Feel(val pulseMs: Long, val boost: Float) {
        CLICK(12L, 1f),
        HEAVY(30L, 1.5f),
        TICK(6L, 1f)
    }

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vibratorManager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    /** Android 11+ vibrator that plays the click and tick primitives (crisp at every strength). */
    private val composes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        vibrator?.areAllPrimitivesSupported(
            VibrationEffect.Composition.PRIMITIVE_CLICK,
            VibrationEffect.Composition.PRIMITIVE_TICK
        ) == true

    /** Android 8+ vibrator that sets a pulse's amplitude. */
    private val hasAmplitude = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        vibrator?.hasAmplitudeControl() == true

    private var enabled: Boolean = true
    private var strength: Int = VibrationStrength.DEFAULT

    /** The main app's Vibration switch. */
    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    /** The main app's Vibration strength slider, in percent. */
    fun setStrength(percent: Int) {
        strength = VibrationStrength.clamp(percent)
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && composes) {
            vib.vibrate(composed(feel))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // The strength is the pulse's amplitude, or its length where the amplitude is fixed
            vib.vibrate(
                if (hasAmplitude) {
                    VibrationEffect.createOneShot(feel.pulseMs, VibrationStrength.amplitude(strength, feel.boost))
                } else {
                    VibrationEffect.createOneShot(
                        VibrationStrength.pulseMs(feel.pulseMs, strength), VibrationEffect.DEFAULT_AMPLITUDE
                    )
                }
            )
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(VibrationStrength.pulseMs(feel.pulseMs, strength))
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun composed(feel: Feel): VibrationEffect {
        val primitive = if (feel == Feel.TICK) {
            VibrationEffect.Composition.PRIMITIVE_TICK
        } else {
            VibrationEffect.Composition.PRIMITIVE_CLICK
        }
        return VibrationEffect.startComposition()
            .addPrimitive(primitive, VibrationStrength.scale(strength, feel.boost))
            .compose()
    }
}
