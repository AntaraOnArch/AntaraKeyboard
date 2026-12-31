package com.example.antarakeyboard.service

import android.content.Context
import android.icu.text.BreakIterator
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import android.view.ViewConfiguration
import com.example.antarakeyboard.extensions.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Manages delete/restore swipe gestures and backspace hold functionality.
 * Extracted from MyKeyboardService for better separation of concerns.
 */
class DeleteRestoreManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val host: Host
) {
    /** What the manager needs from the keyboard service. */
    interface Host {
        /** The input connection of the current field (null while there is none). */
        val inputConnection: InputConnection?
    }

    private companion object {
        // Long enough for the longest emoji ZWJ sequences
        const val GRAPHEME_LOOKBEHIND = 32
    }

    private var deleteRepeatJob: Job? = null
    private var restoreRepeatJob: Job? = null
    private var backspaceHoldJob: Job? = null
    private var backspaceStartHoldJob: Job? = null

    private var deleteRepeatMs: Long = 120L
    private var restoreRepeatMs: Long = 120L
    private var backspaceHoldMs: Long = 90L

    private var lastDeletedText: String = ""
    private val currentDeleteBatch = StringBuilder()
    private var restoreProgressIndex: Int = 0

    /**
     * False in password fields: what is deleted there is not kept, so a swipe right can never
     * bring it back (in that field or in another one).
     */
    var keepsDeletedText = true
        set(value) {
            field = value
            if (!value) {
                currentDeleteBatch.clear()
                clearRestoreBuffer()
            }
        }

    private var isDeleteGestureActive = false
    private var isRestoreGestureActive = false
    private var isBackspaceHoldActive = false

    /* ───────── DELETE BATCH ───────── */

    private fun beginDeleteBatch() {
        currentDeleteBatch.clear()
    }

    private fun appendDeletedChar(ch: String) {
        if (keepsDeletedText) currentDeleteBatch.insert(0, ch)
    }

    private fun finishDeleteBatch() {
        val result = currentDeleteBatch.toString()
        if (result.isNotEmpty()) {
            lastDeletedText = result
            restoreProgressIndex = 0
        }
    }

    /** Forgets the deleted text: something else was typed, or the input moved to another field. */
    fun clearRestoreBuffer() {
        lastDeletedText = ""
        restoreProgressIndex = 0
    }

    /* ───────── SWIPE REPEAT DELAYS ───────── */

    private fun swipeRepeatDelay(absDx: Float): Long {
        return when {
            absDx > 170.dp(context) -> 25L
            absDx > 140.dp(context) -> 40L
            absDx > 110.dp(context) -> 55L
            absDx > 80.dp(context) -> 75L
            absDx > 60.dp(context) -> 95L
            else -> 120L
        }
    }

    private fun restoreRepeatDelay(absDx: Float): Long {
        return when {
            absDx > 170.dp(context) -> 14L
            absDx > 140.dp(context) -> 24L
            absDx > 110.dp(context) -> 36L
            absDx > 80.dp(context) -> 50L
            absDx > 60.dp(context) -> 68L
            else -> 90L
        }
    }

    /* ───────── DELETE/RESTORE ONE CHAR ───────── */

    /**
     * Deletes the selection if there is one, otherwise one user-perceived character
     * (grapheme cluster: emoji, flags, letters with combining marks stay whole).
     * Returns false when there was nothing known to delete.
     */
    private fun deleteOneForSwipe(): Boolean {
        val ic = host.inputConnection ?: return false

        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            appendDeletedChar(selected.toString())
            ic.commitText("", 1)
            return true
        }

        val before = ic.getTextBeforeCursor(GRAPHEME_LOOKBEHIND, 0)?.toString().orEmpty()
        if (before.isEmpty()) return false

        val last = lastGrapheme(before)
        appendDeletedChar(last)
        ic.deleteSurroundingText(last.length, 0)
        return true
    }

    private fun restoreOneForSwipe() {
        val ic = host.inputConnection ?: return
        if (lastDeletedText.isEmpty()) return
        if (restoreProgressIndex >= lastDeletedText.length) return

        val end = nextGraphemeEnd(lastDeletedText, restoreProgressIndex)
        ic.commitText(lastDeletedText.substring(restoreProgressIndex, end), 1)
        restoreProgressIndex = end

        if (restoreProgressIndex >= lastDeletedText.length) {
            lastDeletedText = ""
            restoreProgressIndex = 0
        }
    }

    /* ───────── SWIPE DELETE ───────── */

    fun startSwipeDelete(absDx: Float) {
        stopSwipeRestore()
        deleteRepeatMs = swipeRepeatDelay(absDx)

        if (!isDeleteGestureActive) {
            isDeleteGestureActive = true
            beginDeleteBatch()
        }

        if (deleteRepeatJob != null) return

        deleteOneForSwipe()
        deleteRepeatJob = scope.launch {
            while (isActive) {
                delay(deleteRepeatMs.milliseconds)
                deleteOneForSwipe()
            }
        }
    }

    fun updateSwipeDelete(absDx: Float) {
        deleteRepeatMs = swipeRepeatDelay(absDx)
    }

    fun stopSwipeDelete() {
        deleteRepeatJob?.cancel()
        deleteRepeatJob = null

        if (isDeleteGestureActive) {
            finishDeleteBatch()
            isDeleteGestureActive = false
        }
    }

    /* ───────── SWIPE RESTORE ───────── */

    fun startSwipeRestore(absDx: Float) {
        stopSwipeDelete()
        restoreRepeatMs = restoreRepeatDelay(absDx)

        if (!isRestoreGestureActive) {
            isRestoreGestureActive = true
        }

        if (restoreRepeatJob != null) return

        restoreOneForSwipe()
        restoreRepeatJob = scope.launch {
            while (isActive) {
                delay(restoreRepeatMs.milliseconds)
                restoreOneForSwipe()
            }
        }
    }

    fun updateSwipeRestore(absDx: Float) {
        restoreRepeatMs = restoreRepeatDelay(absDx)
    }

    fun stopSwipeRestore() {
        restoreRepeatJob?.cancel()
        restoreRepeatJob = null
        isRestoreGestureActive = false
    }

    /* ───────── BACKSPACE HOLD ───────── */

    fun startBackspaceHold() {
        cancelPendingBackspaceHold()

        if (!isBackspaceHoldActive) {
            isBackspaceHoldActive = true
            beginDeleteBatch()
        }

        if (backspaceHoldJob != null) return

        // First delete immediately when hold starts
        deleteOneForSwipe()
        backspaceHoldJob = scope.launch {
            while (isActive) {
                delay(backspaceHoldMs.milliseconds)
                deleteOneForSwipe()
            }
        }
    }

    fun isBackspaceHoldRunning(): Boolean {
        return isBackspaceHoldActive
    }

    fun stopBackspaceHold() {
        cancelPendingBackspaceHold()

        backspaceHoldJob?.cancel()
        backspaceHoldJob = null

        if (isBackspaceHoldActive) {
            finishDeleteBatch()
            isBackspaceHoldActive = false
        }
    }

    fun scheduleBackspaceHold() {
        cancelPendingBackspaceHold()

        backspaceStartHoldJob = scope.launch {
            delay(ViewConfiguration.getLongPressTimeout().milliseconds)
            startBackspaceHold()
        }
    }

    fun cancelPendingBackspaceHold() {
        backspaceStartHoldJob?.cancel()
        backspaceStartHoldJob = null
    }

    fun backspaceOnce() {
        beginDeleteBatch()
        if (!deleteOneForSwipe()) {
            // Editors that don't expose their text (e.g. terminals) still get a DEL key
            host.inputConnection?.let { ic ->
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            }
        }
        finishDeleteBatch()
    }

    /* ───────── GRAPHEMES ───────── */

    private fun lastGrapheme(text: String): String {
        val it = BreakIterator.getCharacterInstance()
        it.setText(text)
        val start = it.preceding(text.length).takeIf { pos -> pos != BreakIterator.DONE } ?: 0
        return text.substring(start)
    }

    private fun nextGraphemeEnd(text: String, from: Int): Int {
        val it = BreakIterator.getCharacterInstance()
        it.setText(text)
        val end = it.following(from)
        return if (end == BreakIterator.DONE) text.length else end
    }

    /* ───────── RESET ───────── */

    /**
     * Stops every gesture (the keyboard hides). The deleted text stays for this field, with the
     * restore position: what was already brought back is not typed a second time.
     */
    fun resetState() {
        stopSwipeDelete()
        stopSwipeRestore()
        stopBackspaceHold()
        currentDeleteBatch.clear()
        isDeleteGestureActive = false
        isRestoreGestureActive = false
        isBackspaceHoldActive = false
    }
}
