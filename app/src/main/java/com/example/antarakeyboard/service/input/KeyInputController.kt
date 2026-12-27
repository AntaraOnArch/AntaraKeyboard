package com.example.antarakeyboard.service.input

import android.content.res.Resources
import android.view.MotionEvent
import android.widget.TextView
import com.example.antarakeyboard.extensions.dp
import kotlin.math.abs

/**
 * Taps and horizontal delete / restore swipes of the keys, and the swipe up on release (capital
 * letter, `,` on `.`, `!` on `?`). Works with the key's own label, never with the text it shows
 * (a Cyrillic or Greek letter, a page number), so the service types it in the selected script.
 */
class KeyInputController(private val host: Host) {

    /** The service as this controller needs it. */
    interface Host {
        val resources: Resources
        fun scheduleBackspaceHold()
        fun cancelPendingBackspaceHold()
        fun stopBackspaceHold()
        fun isBackspaceHoldRunning(): Boolean
        fun backspaceOnce()
        fun startSwipeDelete(absDx: Float)
        fun updateSwipeDelete(absDx: Float)
        fun stopSwipeDelete()
        fun startSwipeRestore(absDx: Float)
        fun updateSwipeRestore(absDx: Float)
        fun stopSwipeRestore()
        fun toggleShift()
        fun sendEnter()
        /** Types a key's [label] (case, script, 123 / abc). */
        fun commitText(label: String)
        /** Types [text] exactly as it is. */
        fun commitExactText(text: String)
        /** Types the capital of the letter key [label] in the selected script. */
        fun commitCapital(label: String)
    }

    companion object {
        /** A move this far up types the swipe-up character (also on the move, KeyTouchListener). */
        const val SWIPE_UP_DP = 24
        /** A move this far sideways is a delete / restore swipe. */
        const val SWIPE_SIDEWAYS_DP = 20
        /** … if it is also this much more sideways than up or down. */
        private const val SWIPE_SIDEWAYS_RATIO = 1.05f

        /** A move [absDx] sideways and [absDy] up or down is a delete / restore swipe (keys, background). */
        fun isSidewaysSwipe(absDx: Float, absDy: Float, resources: Resources): Boolean =
            absDx > SWIPE_SIDEWAYS_DP.dp(resources) && absDx > absDy * SWIPE_SIDEWAYS_RATIO
    }

    /**
     * Gesture state per key. With several fingers down (e.g. both space keys) every key has its
     * own start point; a shared one made the first finger look like a long swipe → deletion.
     */
    private class Gesture {
        var downX = 0f
        var downY = 0f
        var horizontalSwipeActive = false
        var swipeMode: SwipeMode? = null
    }

    private val gestures = java.util.WeakHashMap<TextView, Gesture>()

    private enum class SwipeMode {
        DELETE, RESTORE
    }

    /** True while a horizontal delete/restore swipe started on [view] is running. */
    fun isHorizontalSwipeActive(view: TextView): Boolean = gestures[view]?.horizontalSwipeActive == true

    /** Forgets all gestures (the service stops the delete/restore jobs itself). */
    fun reset() {
        gestures.clear()
    }

    /** One touch event of the key [view] whose layout label is [label]. */
    fun handleTouch(view: TextView, label: String, event: MotionEvent): Boolean {
        val g = gestures.getOrPut(view) { Gesture() }

        when (event.actionMasked) {

            /* ───────── DOWN ───────── */

            MotionEvent.ACTION_DOWN -> {
                g.downX = event.rawX
                g.downY = event.rawY
                g.horizontalSwipeActive = false
                g.swipeMode = null

                view.isPressed = true

                if (label == "⌫") {
                    host.scheduleBackspaceHold()
                }

                return true
            }

            /* ───────── MOVE ───────── */

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - g.downX
                val dy = event.rawY - g.downY
                val absDx = abs(dx)
                val absDy = abs(dy)

                val horizontalIntent = isSidewaysSwipe(absDx, absDy, host.resources)

                if (horizontalIntent) {
                    if (!g.horizontalSwipeActive) {
                        g.horizontalSwipeActive = true
                        view.isPressed = false

                        if (label == "⌫") {
                            host.cancelPendingBackspaceHold()
                            host.stopBackspaceHold()
                        }
                    }

                    if (dx < 0f) {
                        if (g.swipeMode != SwipeMode.DELETE) {
                            g.swipeMode = SwipeMode.DELETE
                            host.startSwipeDelete(absDx)
                        } else {
                            host.updateSwipeDelete(absDx)
                        }
                    } else {
                        if (g.swipeMode != SwipeMode.RESTORE) {
                            g.swipeMode = SwipeMode.RESTORE
                            host.startSwipeRestore(absDx)
                        } else {
                            host.updateSwipeRestore(absDx)
                        }
                    }
                }

                return true
            }

            /* ───────── UP ───────── */

            MotionEvent.ACTION_UP -> {
                host.stopSwipeDelete()
                host.stopSwipeRestore()

                if (label == "⌫") {
                    host.cancelPendingBackspaceHold()

                    if (host.isBackspaceHoldRunning()) {
                        host.stopBackspaceHold()
                        view.isPressed = false
                        return true
                    }

                    if (g.horizontalSwipeActive) {
                        g.horizontalSwipeActive = false
                        g.swipeMode = null
                        view.isPressed = false
                        return true
                    }

                    host.backspaceOnce()

                    view.isPressed = false
                    return true
                }

                if (g.horizontalSwipeActive) {
                    g.horizontalSwipeActive = false
                    g.swipeMode = null
                    view.isPressed = false
                    return true
                }

                val dx = event.rawX - g.downX
                val dy = event.rawY - g.downY
                val absDx = abs(dx)
                val absDy = abs(dy)

                // A quick flick may end before a move reached the threshold (KeyTouchListener)
                if (dy < -(SWIPE_UP_DP.dp(host.resources)) && absDy > absDx) {
                    when {
                        label == "." -> {
                            host.commitExactText(",")
                            view.isPressed = false
                            return true
                        }

                        label == "?" -> {
                            host.commitExactText("!")
                            view.isPressed = false
                            return true
                        }

                        label.length == 1 && label[0].isLetter() -> {
                            host.commitCapital(label)
                            view.isPressed = false
                            return true
                        }
                    }
                }

                when (label) {
                    "⇧" -> host.toggleShift()
                    "↵" -> host.sendEnter()
                    else -> host.commitText(label)
                }

                view.isPressed = false
                return true
            }

            /* ───────── CANCEL ───────── */

            MotionEvent.ACTION_CANCEL -> {
                host.stopSwipeDelete()
                host.stopSwipeRestore()

                if (label == "⌫") {
                    host.cancelPendingBackspaceHold()
                    host.stopBackspaceHold()
                }

                g.horizontalSwipeActive = false
                g.swipeMode = null

                view.isPressed = false
                return true
            }
        }

        return false
    }
}
