package com.example.antarakeyboard.service

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import com.example.antarakeyboard.data.KeyboardPrefs
import com.example.antarakeyboard.data.LongPressPresets
import com.example.antarakeyboard.data.NumericPages
import com.example.antarakeyboard.extensions.dp
import com.example.antarakeyboard.model.KeyConfig
import com.example.antarakeyboard.model.KeyMarkers
import com.example.antarakeyboard.service.input.KeyInputController
import com.example.antarakeyboard.ui.KeyView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

/**
 * Touch handling of one key: long press popup (slide to choose; capitals after a swipe up or
 * above the popup), swipe up on `.` `?` `123` / `abc` and the page switch, the dual-space hold, Shift /
 * emoji / next symbols page on release; taps and horizontal swipes go to [KeyInputController].
 */
class KeyTouchListener(
    private val context: Context,
    private val key: KeyView,
    private val keyConfig: KeyConfig,
    private val host: Host
) : View.OnTouchListener {

    interface Host {
        val serviceScope: CoroutineScope
        val inputController: KeyInputController
        val hapticManager: HapticManager
        val keyPreviewManager: KeyPreviewManager
        val longPressPopupManager: LongPressPopupManager
        /** Both space keys are held (dual-space language picker), so a move is no swipe. */
        val bothSpacesHeld: Boolean
        /** The letters type capitals now (Shift, an auto capital): the long-press letters do too. */
        fun lettersInCapitals(): Boolean
        fun hideLongPressPopup()
        fun hideEmojiPopup()
        /** [capitals]: the popup shows (and types) its letters as capitals. */
        fun showLongPressPopup(anchor: View, chars: List<String>, capitals: Boolean)
        fun moveLpSelection(dx: Int, dy: Int)
        fun showEmojiPicker()
        fun handleDualSpaceDown(key: KeyConfig)
        /** True when the release belonged to the dual-space hold and must not type a space. */
        fun handleDualSpaceUpOrCancel(key: KeyConfig): Boolean
        /** A swipe started on a space key: holding it no longer opens the language picker. */
        fun cancelLanguageHold()
        fun stopSwipeGestures()
        fun toggleShift()
        /** The page switch: the next symbols page ([step] 1) or the one before (-1). */
        fun switchSymbolPage(step: Int)
        /** Types [text] exactly as it is (long-press character, `,` / `!` on a swipe up). */
        fun commitText(text: String)
    }

    private val label = keyConfig.label
    private val nonBindable = setOf("⇧", "⌫", "↵", " ", "😊") + KeyMarkers.PAGE_KEYS
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private var longPressTriggered = false
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    /** The long press popup opened with capitals (the letters type them, or after a swipe up). */
    private var popupCapitals = false
    private val step = 18.dp(key)
    /** A swipe up this long types its character, capital or opens its page (as on release, [KeyInputController]). */
    private val swipeUpThreshold = KeyInputController.SWIPE_UP_DP.dp(key)
    private var handledBySwipeUp = false
    private var longPressJob: Job? = null

    override fun onTouch(v: View, e: MotionEvent): Boolean {
        return when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = e.rawX
                startY = e.rawY
                lastX = e.rawX
                lastY = e.rawY
                popupCapitals = false
                longPressTriggered = false
                handledBySwipeUp = false
                host.hideLongPressPopup()
                host.hideEmojiPopup()

                // Vibration on key press (every key, the same click)
                host.hapticManager.onKeyDown()

                // Key preview: what the key shows (its letter in the selected script, a capital)
                host.keyPreviewManager.show(v, label, (v as TextView).text?.toString().orEmpty())

                if (label == " ") {
                    host.handleDualSpaceDown(keyConfig)
                }

                longPressJob?.cancel()
                if (label !in nonBindable) {
                    longPressJob = host.serviceScope.launch {
                        delay(longPressTimeout.milliseconds)
                        // Latin keyboard: Latin letters only; Cyrillic keyboard: Cyrillic only
                        val binds = LongPressPresets.visibleFor(
                            KeyboardPrefs.getSelectedLongPressPreset(context),
                            keyConfig.longPressBindings
                        )
                        if (binds.isNotEmpty()) {
                            longPressTriggered = true
                            // Capitals while the letters type them, or swiped up and then held (Č, Ć …)
                            val dy = lastY - startY
                            popupCapitals = host.lettersInCapitals() ||
                                (dy < -swipeUpThreshold && abs(dy) > abs(lastX - startX))
                            host.keyPreviewManager.hide()
                            host.hapticManager.onLongPress()
                            host.showLongPressPopup(key, binds, popupCapitals)
                            host.longPressPopupManager.resetSelection()
                            // The selection moves from where the finger is now
                            startX = lastX
                            startY = lastY
                        }
                    }
                }

                host.inputController.handleTouch(v, label, e)
                true
            }

            MotionEvent.ACTION_MOVE -> {
                lastX = e.rawX
                lastY = e.rawY
                val dx = e.rawX - startX
                val dy = e.rawY - startY
                val absDx = abs(dx)
                val absDy = abs(dy)

                // A running delete/restore swipe owns the gesture: no swipe-up shortcuts
                val horizontalSwipe = host.inputController.isHorizontalSwipeActive(v as TextView)

                // 123 / abc swipe-up => emoji, where the key shows 😊 (4/5-row alphabet and classic
                // symbols pages without a 😊 key)
                if (!longPressTriggered &&
                    !handledBySwipeUp &&
                    !horizontalSwipe &&
                    label in KeyMarkers.PAGE_KEYS &&
                    (v as? KeyView)?.swipeUpLabel == "😊" &&
                    dy < -swipeUpThreshold &&
                    absDy > absDx
                ) {
                    handledBySwipeUp = true
                    longPressJob?.cancel()
                    host.hideLongPressPopup()
                    host.keyPreviewManager.hide()
                    host.showEmojiPicker()
                    v.isPressed = false
                    return true
                }

                // Page switch swipe-up => the symbols page before
                if (!longPressTriggered &&
                    !handledBySwipeUp &&
                    !horizontalSwipe &&
                    label in NumericPages.PAGE_SWITCH &&
                    dy < -swipeUpThreshold &&
                    absDy > absDx
                ) {
                    handledBySwipeUp = true
                    host.keyPreviewManager.hide()
                    host.switchSymbolPage(-1)
                    v.isPressed = false
                    return true
                }

                // . swipe-up => ,
                // ? swipe-up => !
                if (!longPressTriggered &&
                    !handledBySwipeUp &&
                    !horizontalSwipe &&
                    (label == "." || label == "?") &&
                    (v as? KeyView)?.useSplitLabels == true &&
                    dy < -swipeUpThreshold &&
                    absDy > absDx
                ) {
                    val swipeText = v.swipeUpLabel

                    if (!swipeText.isNullOrBlank()) {
                        handledBySwipeUp = true
                        longPressJob?.cancel()
                        host.hideLongPressPopup()
                        host.commitText(swipeText)
                        v.isPressed = false
                        return true
                    }
                }

                if (!longPressTriggered && KeyInputController.isSidewaysSwipe(absDx, absDy, key.resources)) {
                    longPressJob?.cancel()
                    host.hideLongPressPopup()
                }

                if (longPressTriggered) {
                    // Above the popup, like a swipe up on a key: capitals; back on it: as opened
                    host.longPressPopupManager.setCapitals(
                        popupCapitals || host.longPressPopupManager.isAbovePopup(e.rawY)
                    )
                    if (absDx > absDy && absDx > step) {
                        host.moveLpSelection(if (dx > 0) 1 else -1, 0)
                        startX = e.rawX
                        startY = e.rawY
                    } else if (absDy > step) {
                        host.moveLpSelection(0, if (dy > 0) 1 else -1)
                        startX = e.rawX
                        startY = e.rawY
                    } else if (host.longPressPopupManager.getLpRects().isNotEmpty()) {
                        val rx = e.rawX.toInt()
                        val ry = e.rawY.toInt()
                        val newIdx = host.longPressPopupManager.getLpRects().indexOfFirst { it.contains(rx, ry) }
                        if (newIdx != -1 && newIdx != host.longPressPopupManager.getSelectedIndex()) {
                            host.longPressPopupManager.setSelectedIndex(newIdx)
                        }
                    }
                }

                // Skip swipe gestures when long press popup is active, and while both space
                // keys are held (dual-space script/language picker) – that is no swipe
                if (!longPressTriggered && !host.bothSpacesHeld) {
                    host.inputController.handleTouch(v, label, e)
                    // Deleting with a swipe on the (only) space key is no language hold
                    if (label == " " && host.inputController.isHorizontalSwipeActive(v)) host.cancelLanguageHold()
                }
                true
            }

            MotionEvent.ACTION_UP -> {
                // Hide key preview
                host.keyPreviewManager.hide()

                if (label == " " && host.handleDualSpaceUpOrCancel(keyConfig)) {
                    host.stopSwipeGestures()
                    v.isPressed = false
                    v.isSelected = false
                    v.clearFocus()
                    longPressJob?.cancel()
                    return true
                }

                if (handledBySwipeUp) {
                    host.stopSwipeGestures()
                    v.isPressed = false
                    v.isSelected = false
                    v.clearFocus()
                    longPressJob?.cancel()
                    return true
                }

                v.performClick()
                v.isSelected = false
                v.clearFocus()
                longPressJob?.cancel()

                if (longPressTriggered) {
                    host.longPressPopupManager.getSelectedChar()?.let { ch ->
                        host.commitText(ch)
                    }
                    host.hideLongPressPopup()
                    v.isPressed = false
                    true
                } else {
                    when (label) {
                        "⇧" -> {
                            v.isPressed = false
                            host.toggleShift()
                            true
                        }

                        "😊" -> {
                            v.isPressed = false
                            host.showEmojiPicker()
                            true
                        }

                        // A swipe that started here only ends; the label (2/3 …) is never typed
                        KeyMarkers.PAGE_1, KeyMarkers.PAGE_2 -> {
                            if (host.inputController.isHorizontalSwipeActive(v as TextView)) {
                                host.inputController.handleTouch(v, label, e)
                            } else {
                                v.isPressed = false
                                host.switchSymbolPage(1)
                            }
                            true
                        }

                        else -> {
                            host.inputController.handleTouch(v as TextView, label, e)
                            true
                        }
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                // Hide key preview
                host.keyPreviewManager.hide()

                if (label == " ") {
                    host.handleDualSpaceUpOrCancel(keyConfig)
                }

                handledBySwipeUp = false
                longPressJob?.cancel()

                if (longPressTriggered) {
                    host.hideLongPressPopup()
                }

                v.isPressed = false
                v.isSelected = false
                v.clearFocus()

                // Skip swipe cleanup when long press popup was shown
                if (!longPressTriggered) {
                    host.inputController.handleTouch(v as TextView, label, e)
                }
                true
            }

            else -> false
        }
    }
}
