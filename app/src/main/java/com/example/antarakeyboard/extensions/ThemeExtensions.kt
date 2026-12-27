package com.example.antarakeyboard.extensions

import android.app.Activity
import android.content.Context
import androidx.core.view.WindowCompat
import com.example.antarakeyboard.data.PrefsManager

/**
 * Status and navigation bar icons dark on the app's light theme and light on its dark one: the
 * screens draw behind the bars, and the app's theme is its own setting, not the system's.
 */
fun Activity.matchSystemBarIcons() {
    val light = !PrefsManager.isDarkMode(this)
    WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = light
        isAppearanceLightNavigationBars = light
    }
}

/** Color of theme attribute [attr], or [fallback] when the theme does not define it as a color. */
fun Context.themeColor(attr: Int, fallback: Int): Int {
    val tv = android.util.TypedValue()
    return if (
        theme.resolveAttribute(attr, tv, true) &&
        tv.type in android.util.TypedValue.TYPE_FIRST_COLOR_INT..
        android.util.TypedValue.TYPE_LAST_COLOR_INT
    ) {
        tv.data
    } else {
        fallback
    }
}
