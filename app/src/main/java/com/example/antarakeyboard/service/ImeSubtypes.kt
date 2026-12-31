package com.example.antarakeyboard.service

import android.content.ComponentName
import android.content.Context
import com.example.antarakeyboard.data.AppLanguages

/**
 * The language Antara tells Android it types (the spell checker uses it): `res/xml/method.xml`
 * has one subtype per app language plus one without a locale for the device language. The
 * keyboard switches to the subtype of the app language in use – the device one while the app
 * follows the device (System default, so also right after installing) – whenever it opens.
 * Every subtype overrides the implicitly enabled one, so Android's keyboard settings list no
 * languages of their own: the language is chosen in one place, the app. Pure, unit-tested.
 */
object ImeSubtypes {

    /** Antara's input method id, as Android knows it. */
    fun imeId(context: Context): String =
        ComponentName(context, MyKeyboardService::class.java).flattenToShortString()

    /**
     * Index of the subtype for [selectedTag] (the chosen app language, "" = the device's) among
     * subtypes with [languageTags] ("" for the device language subtype); -1 when there is none.
     */
    fun subtypeIndex(languageTags: List<String>, selectedTag: String): Int {
        val language = AppLanguages.match(selectedTag)
        val index = if (language == null) -1 else languageTags.indexOfFirst { it.equals(language, ignoreCase = true) }
        return if (index >= 0) index else languageTags.indexOf("")
    }

    /** The subtype of the device language stands for System default: none to enable explicitly. */
    fun isDeviceLanguage(languageTag: String): Boolean = languageTag.isEmpty()
}
