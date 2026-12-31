package com.example.antarakeyboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VibrationStrengthTest {

    @Test
    fun theDefaultStrengthKeepsThePulseLengths() {
        // A vibrator without amplitude control feels the same as before the slider existed
        assertEquals(12L, VibrationStrength.pulseMs(12L, VibrationStrength.DEFAULT))
        assertEquals(30L, VibrationStrength.pulseMs(30L, VibrationStrength.DEFAULT))
        assertEquals(6L, VibrationStrength.pulseMs(6L, VibrationStrength.DEFAULT))
    }

    @Test
    fun aStrongerSettingVibratesMoreOnEveryVibrator() {
        for (percent in VibrationStrength.MIN until VibrationStrength.MAX step VibrationStrength.STEP) {
            val stronger = percent + VibrationStrength.STEP
            assertTrue(VibrationStrength.scale(stronger) > VibrationStrength.scale(percent))
            assertTrue(VibrationStrength.amplitude(stronger) > VibrationStrength.amplitude(percent))
            assertTrue(VibrationStrength.pulseMs(12L, stronger) > VibrationStrength.pulseMs(12L, percent))
        }
    }

    @Test
    fun valuesStayInWhatTheVibratorAccepts() {
        assertEquals(1f, VibrationStrength.scale(VibrationStrength.MAX, boost = 1.5f), 0f)
        assertEquals(255, VibrationStrength.amplitude(VibrationStrength.MAX, boost = 1.5f))
        assertTrue(VibrationStrength.amplitude(VibrationStrength.MIN) >= 1)
        assertEquals(VibrationStrength.MIN_PULSE_MS, VibrationStrength.pulseMs(6L, VibrationStrength.MIN))
        // A stored value outside the slider (an old or edited backup) is taken as its nearest end
        assertEquals(VibrationStrength.MAX, VibrationStrength.clamp(400))
        assertEquals(VibrationStrength.MIN, VibrationStrength.clamp(-5))
    }

    @Test
    fun theLongPressIsHeavierThanAClick() {
        val percent = VibrationStrength.DEFAULT
        assertTrue(VibrationStrength.scale(percent, boost = 1.5f) > VibrationStrength.scale(percent))
        assertTrue(VibrationStrength.amplitude(percent, boost = 1.5f) > VibrationStrength.amplitude(percent))
    }
}
