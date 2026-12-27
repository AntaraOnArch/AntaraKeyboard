package com.example.antarakeyboard.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.antarakeyboard.R
import com.example.antarakeyboard.data.OpenSourceLicenses
import com.example.antarakeyboard.extensions.dp

/**
 * About popup: app name, version, privacy statement and the open-source licenses
 * ([OpenSourceLicenses.ENTRIES]); an entry opens its full license text from `assets/licenses/`.
 */
class AboutDialog(private val activity: Activity) {

    fun show(): Dialog {
        val dialog = activity.popupDialog()
        val pad = 16.dp(activity)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(activity.getColor(R.color.main_app_bg))
        }

        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.app_name)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.about_version, appVersionName())
            alpha = 0.75f
            setPadding(0, 2.dp(activity), 0, pad)
        })
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.about_privacy)
            textSize = 15f
            setPadding(0, 0, 0, pad)
        })
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.about_licenses)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.about_licenses_hint)
            alpha = 0.75f
            setPadding(0, 2.dp(activity), 0, 8.dp(activity))
        })

        OpenSourceLicenses.ENTRIES.forEach { entry ->
            root.addView(activity.mainButton("${entry.name}\n${entry.licenseName}").apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnClickListener { showLicense(entry) }
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 4.dp(activity) })
        }

        // Scrolls only when the screen is too short (wrap content like every popup)
        dialog.setContentView(ScrollView(activity).apply { addView(root) })
        dialog.show()
        dialog.fitPopupWidth(activity)
        return dialog
    }

    /** Full license text of one component (from assets/licenses/). */
    // Text built from data (names, key labels, color values), not from UI strings
    @SuppressLint("SetTextI18n")
    private fun showLicense(entry: OpenSourceLicenses.Entry) {
        val dialog = activity.popupDialog()
        val pad = 16.dp(activity)
        val licenseText = runCatching {
            activity.assets.open("licenses/${entry.licenseAsset}").bufferedReader().use { it.readText() }
        }.getOrDefault(entry.licenseName)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(activity.getColor(R.color.main_app_bg))
        }
        root.addView(TextView(activity).apply {
            text = entry.name
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(activity).apply {
            text = "${entry.copyright}\n${entry.url}"
            alpha = 0.75f
            setTextIsSelectable(true)
            setPadding(0, 4.dp(activity), 0, pad)
        })
        root.addView(TextView(activity).apply {
            text = licenseText
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        })
        root.addView(activity.mainButton(activity.getString(R.string.action_close)).apply {
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.END; topMargin = pad })

        dialog.setContentView(ScrollView(activity).apply { addView(root) })
        dialog.show()
        dialog.fitPopupWidth(activity)
    }

    private fun appVersionName(): String = runCatching {
        val pm = activity.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(activity.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(activity.packageName, 0)
        }
        info.versionName
    }.getOrNull().orEmpty()
}
