package com.example.antarakeyboard.ui

import com.example.antarakeyboard.extensions.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyTintsTest {

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val darkKey = 0xFF3E3E3E.toInt()
    private val lightKey = 0xFFFFFFFF.toInt()
    private val enter = 0xFF2E55E7.toInt()

    @Test
    fun aPressedDarkKeyGetsLighter() {
        val pressed = KeyTints.pressed(darkKey, white)
        assertTrue(luminance(pressed) > luminance(darkKey))
        assertTrue(luminance(KeyTints.pressed(enter, white)) > luminance(enter))
    }

    @Test
    fun aPressedLightKeyGetsDarker() {
        // White cannot get any lighter
        val pressed = KeyTints.pressed(lightKey, black)
        assertTrue(luminance(pressed) < luminance(lightKey))
    }

    @Test
    fun aKeyWithoutFillGetsAVeilOfItsTextColor() {
        val pressed = KeyTints.pressed(0x00000000, white)
        assertEquals(0xFFFFFF, pressed and 0xFFFFFF)
        assertTrue((pressed ushr 24) in 1..0xFE)
    }

    @Test
    fun theTopHalfOfASplitKeyStandsOutOnDarkAndLightKeys() {
        assertTrue(luminance(KeyTints.tinted(darkKey)) > luminance(darkKey))
        assertTrue(luminance(KeyTints.tinted(lightKey)) < luminance(lightKey))
    }

    @Test
    fun shadesKeepTheKeysAlpha() {
        val halfSeeThrough = 0x803E3E3E.toInt()
        assertEquals(0x80, KeyTints.pressed(halfSeeThrough, white) ushr 24)
        assertEquals(0x80, KeyTints.tinted(halfSeeThrough) ushr 24)
    }
}
