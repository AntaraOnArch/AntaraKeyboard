package com.example.antarakeyboard.service

import com.example.antarakeyboard.data.AppLanguages
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class ImeSubtypesTest {

    /** Language tags of the subtypes in method.xml ("" for the device language one), in order. */
    private fun declaredTags(): List<String> {
        val xml = File("src/main/res/xml/method.xml").readText()
        return Regex("<subtype(.*?)/>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { subtype ->
            Regex("android:languageTag=\"([^\"]*)\"").find(subtype.groupValues[1])?.groupValues?.get(1).orEmpty()
        }.toList()
    }

    @Test
    fun everyAppLanguageHasItsSubtype() {
        // The device language first (System default, and right after installing), then one per language
        assertEquals(listOf("") + AppLanguages.TAGS, declaredTags())
    }

    @Test
    fun theAppLanguageInUsePicksItsSubtype() {
        val tags = declaredTags()
        assertEquals(tags.indexOf("hr"), ImeSubtypes.subtypeIndex(tags, "hr"))
        assertEquals(tags.indexOf("sr-Latn"), ImeSubtypes.subtypeIndex(tags, "sr-Latn-RS"))
        assertEquals(tags.indexOf("de"), ImeSubtypes.subtypeIndex(tags, "de-AT"))
        // System default, or a language without a translation: the device language subtype
        assertEquals(0, ImeSubtypes.subtypeIndex(tags, ""))
        assertEquals(0, ImeSubtypes.subtypeIndex(tags, "ja"))
        assertEquals(-1, ImeSubtypes.subtypeIndex(listOf("hr"), "de"))
    }
}
