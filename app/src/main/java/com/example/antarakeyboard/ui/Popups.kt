package com.example.antarakeyboard.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.Window
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.antarakeyboard.R
import com.example.antarakeyboard.extensions.dp
import com.example.antarakeyboard.extensions.dpF

/**
 * Sizing shared by every popup of the app. A popup is as wide as [POPUP_WIDTH_FRACTION] of the
 * **usable** screen width: the window minus the system bars and the display cutout. In landscape
 * the navigation bar sits at a side (three-button navigation) and the camera cutout at the other,
 * and a dialog window is laid out between them – a width taken from the full screen width would
 * push the popup under the navigation bar.
 */
const val POPUP_WIDTH_FRACTION = 0.92f

/** Insets of the system bars and the display cutout around this activity's window (zero until it is attached). */
fun Activity.systemInsets(): Insets =
    ViewCompat.getRootWindowInsets(window.decorView)
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        ?: Insets.NONE

/** Width of the screen between the system bars / cutout (what a dialog window can really use). */
fun Activity.usableScreenWidthPx(): Int {
    val insets = systemInsets()
    val full = window.decorView.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
    return (full - insets.left - insets.right).coerceAtLeast(1)
}

/** Height of the screen between the status and navigation bars. */
fun Activity.usableScreenHeightPx(): Int {
    val insets = systemInsets()
    val full = window.decorView.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
    return (full - insets.top - insets.bottom).coerceAtLeast(1)
}

/** Width every popup gets ([fraction] of the usable screen width). */
fun Activity.popupWidthPx(fraction: Float = POPUP_WIDTH_FRACTION): Int =
    (usableScreenWidthPx() * fraction).toInt()

/** The activity a context wraps (the editors get the activity as their context), if any. */
private fun Context.activity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Same as [Activity.popupWidthPx] for a context that wraps an activity. */
fun Context.popupWidthPx(fraction: Float = POPUP_WIDTH_FRACTION): Int =
    activity()?.popupWidthPx(fraction) ?: (resources.displayMetrics.widthPixels * fraction).toInt()

/** Same as [Activity.usableScreenHeightPx] for a context that wraps an activity. */
fun Context.usableScreenHeightPx(): Int =
    activity()?.usableScreenHeightPx() ?: resources.displayMetrics.heightPixels

/** Gives the popup window the uniform width (call after `show()`); the height follows its content. */
/**
 * A popup without a title bar: the frame, the dimmed and blurred screen around it come from the
 * activity's dialog theme (AntaraPopup), so every popup starts here.
 */
fun Context.popupDialog(): Dialog = Dialog(this).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }

fun Dialog.fitPopupWidth(activity: Activity, fraction: Float = POPUP_WIDTH_FRACTION) {
    window?.setLayout(activity.popupWidthPx(fraction), ViewGroup.LayoutParams.WRAP_CONTENT)
}

/**
 * A popup that is open on a screen, so the screen can bring it back after a rotation (a plain
 * [Dialog] dies with its activity): its window and the section it shows (0 for popups without one).
 */
class OpenPopup(val dialog: Dialog, val section: () -> Int = { 0 })

/* ───────── controls built in code, in the main screen's look ───────── */

/** Adapter of the main screen dropdowns, so every dropdown looks the same (closed item and open list). */
fun Context.mainSpinnerAdapter(items: List<String>): ArrayAdapter<String> =
    ArrayAdapter(this, R.layout.main_spinner_item, items).apply {
        setDropDownViewResource(R.layout.main_spinner_dropdown_item)
    }

/** A dropdown built in code with the main screen's look (`MainSpinner`); add it with its own layout params. */
fun Context.mainSpinner(parent: ViewGroup? = null): Spinner =
    LayoutInflater.from(this).inflate(R.layout.view_main_spinner, parent, false) as Spinner

/** A button built in code with the main screen's rounded look (`MainRoundedButton`). */
fun Context.mainButton(text: CharSequence? = null, parent: ViewGroup? = null): Button =
    (LayoutInflater.from(this).inflate(R.layout.view_main_button, parent, false) as Button).apply {
        if (text != null) this.text = text
    }

/** Rounded swatch for a color button: [color] inside the main button's border, so dark colors stay visible on a dark popup. */
fun Context.swatchBackground(color: Int): Drawable = GradientDrawable().apply {
    cornerRadius = 12f.dpF(this@swatchBackground)
    setColor(color)
    setStroke(1.dp(this@swatchBackground), ContextCompat.getColor(this@swatchBackground, R.color.main_button_border))
}
