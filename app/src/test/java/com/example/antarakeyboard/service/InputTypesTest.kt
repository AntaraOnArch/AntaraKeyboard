package com.example.antarakeyboard.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputTypesTest {

    private val text = InputType.TYPE_CLASS_TEXT
    private val number = InputType.TYPE_CLASS_NUMBER

    @Test
    fun passwordVariationsAreDetected() {
        assertTrue(InputTypes.isPassword(text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(InputTypes.isPassword(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertTrue(InputTypes.isPassword(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(InputTypes.isPassword(number or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
    }

    @Test
    fun regularFieldsAreNotPasswords() {
        assertFalse(InputTypes.isPassword(text))
        assertFalse(InputTypes.isPassword(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertFalse(InputTypes.isPassword(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertFalse(InputTypes.isPassword(number))
        assertFalse(InputTypes.isPassword(InputType.TYPE_NULL))
    }

    @Test
    fun autoCapsFollowsTheFieldsCapitalsFlags() {
        assertTrue(InputTypes.allowsAutoCaps(text or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES))
        assertTrue(InputTypes.allowsAutoCaps(text or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME))
        assertTrue(InputTypes.allowsAutoCaps(text or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS))
        // No class, but the flags ask for capitals (Google Contacts' name field)
        assertTrue(InputTypes.allowsAutoCaps(InputType.TYPE_TEXT_VARIATION_PERSON_NAME or InputType.TYPE_TEXT_FLAG_CAP_WORDS))
        // The field doesn't ask for capitals, or must never get them
        assertFalse(InputTypes.allowsAutoCaps(text))
        assertFalse(InputTypes.allowsAutoCaps(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertFalse(InputTypes.allowsAutoCaps(text or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertFalse(InputTypes.allowsAutoCaps(number))
        assertFalse(InputTypes.allowsAutoCaps(InputType.TYPE_NULL))
    }

    @Test
    fun incognitoFieldsAreDetected() {
        val noLearning = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        assertTrue(InputTypes.isIncognito(noLearning))
        assertTrue(InputTypes.isIncognito(EditorInfo.IME_ACTION_GO or noLearning))
        assertFalse(InputTypes.isIncognito(EditorInfo.IME_ACTION_GO))
        assertFalse(InputTypes.isIncognito(EditorInfo.IME_FLAG_NO_EXTRACT_UI))
        assertFalse(InputTypes.isIncognito(0))
    }

    @Test
    fun numericClassesPreferNumericLayout() {
        assertTrue(InputTypes.prefersNumeric(number))
        assertTrue(InputTypes.prefersNumeric(number or InputType.TYPE_NUMBER_FLAG_DECIMAL))
        assertTrue(InputTypes.prefersNumeric(InputType.TYPE_CLASS_PHONE))
        assertTrue(InputTypes.prefersNumeric(InputType.TYPE_CLASS_DATETIME))
        assertFalse(InputTypes.prefersNumeric(text))
        assertFalse(InputTypes.prefersNumeric(InputType.TYPE_NULL))
    }
}
