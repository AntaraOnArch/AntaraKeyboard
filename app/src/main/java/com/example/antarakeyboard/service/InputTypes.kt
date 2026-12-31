package com.example.antarakeyboard.service

import android.annotation.SuppressLint
import android.text.InputType
import android.view.inputmethod.EditorInfo

/** Classifies the focused editor from its [EditorInfo.inputType] (and [EditorInfo.imeOptions]). */
object InputTypes {

    fun isIncognito(info: EditorInfo?): Boolean = isIncognito(info?.imeOptions ?: 0)

    /**
     * The app asks the keyboard not to learn from this field (incognito tabs, private fields):
     * nothing it types is remembered, not even the recent emojis.
     */
    // The flag exists since Android 8; older versions never set it, so testing it there is harmless
    @SuppressLint("InlinedApi")
    fun isIncognito(imeOptions: Int): Boolean =
        imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0

    fun isPassword(info: EditorInfo?): Boolean = isPassword(info?.inputType ?: 0)

    fun prefersNumeric(info: EditorInfo?): Boolean = prefersNumeric(info?.inputType ?: 0)

    fun isPassword(inputType: Int): Boolean {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (cls) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER ->
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    fun allowsSuggestions(info: EditorInfo?): Boolean = allowsSuggestions(info?.inputType ?: 0)

    /**
     * Word suggestions only make sense in normal text: not in passwords, numbers, e-mail
     * addresses or URLs, and not where the app asks for none (TYPE_TEXT_FLAG_NO_SUGGESTIONS).
     */
    fun allowsSuggestions(inputType: Int): Boolean {
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        if (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0) return false
        if (isPassword(inputType)) return false
        return when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI -> false
            else -> true
        }
    }

    fun allowsDoubleSpacePeriod(info: EditorInfo?): Boolean = allowsDoubleSpacePeriod(info?.inputType ?: 0)

    /**
     * Double space → period only in written text: not in passwords, numbers, e-mail addresses or
     * URLs (unlike suggestions, also where the app asks for no suggestions).
     */
    fun allowsDoubleSpacePeriod(inputType: Int): Boolean {
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        if (isPassword(inputType)) return false
        return when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI -> false
            else -> true
        }
    }

    fun allowsAutoCaps(info: EditorInfo?): Boolean = allowsAutoCaps(info?.inputType ?: 0)

    /**
     * Auto-capitalization follows the field: only text that asks for capitals (of sentences, words
     * or every letter – `TYPE_TEXT_FLAG_CAP_*`), never a password. A field without a class that
     * still asks for them gets them too, as other keyboards do (Google Contacts' name field).
     */
    fun allowsAutoCaps(inputType: Int): Boolean {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls != InputType.TYPE_CLASS_TEXT && cls != InputType.TYPE_NULL) return false
        if (isPassword(inputType)) return false
        return inputType and CAP_FLAGS != 0
    }

    private const val CAP_FLAGS = InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
        InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

    fun prefersNumeric(inputType: Int): Boolean {
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME -> true
            else -> false
        }
    }
}
