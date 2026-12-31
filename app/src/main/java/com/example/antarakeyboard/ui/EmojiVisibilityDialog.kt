package com.example.antarakeyboard.ui

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.antarakeyboard.R
import com.example.antarakeyboard.data.EmojiPickerStorage
import com.example.antarakeyboard.data.EmojiVisibility
import com.example.antarakeyboard.extensions.dp
import com.example.antarakeyboard.service.EmojiCategory

/**
 * Shown emojis (Set layout → Emoji, and the main screen's button under the Antara's emoji panel
 * switch): every emoji of Antara's emoji panel by category (only what the device can draw); a tap
 * hides it from the panel (drawn faint here) or shows it again, Show all / Hide all do the whole
 * category. A category with no shown emoji gets no tab in the panel. Every change is saved at
 * once; [onChanged] marks the section for its "saved" toast.
 */
class EmojiVisibilityDialog(private val activity: Activity, private val onChanged: () -> Unit) {

    private val categories = EmojiCategory.entries.filter { it != EmojiCategory.RECENT }

    /**
     * Opens on the category at [initialCategory] (after a rotation the one shown before, the
     * section of the returned popup); [onDismiss] runs when it closes.
     */
    fun show(initialCategory: Int = 0, onDismiss: () -> Unit = {}): OpenPopup {
        val dialog = activity.popupDialog()
        var hidden = EmojiPickerStorage.getHiddenEmojis(activity)
        var current = categories.getOrElse(initialCategory) { categories.first() }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp(activity), 16.dp(activity), 16.dp(activity), 16.dp(activity))
        }
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.emoji_shown_title)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.emoji_shown_hint)
            textSize = 13f
            alpha = 0.75f
            setPadding(0, 4.dp(activity), 0, 8.dp(activity))
        })

        // Category tabs, like the panel's
        val tabsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tabsScroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabsRow)
        }
        root.addView(tabsScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 44.dp(activity)))

        val categoryTitle = TextView(activity).apply {
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 8.dp(activity), 0, 0)
        }
        root.addView(categoryTitle)
        val counter = TextView(activity).apply {
            textSize = 13f
            alpha = 0.75f
        }
        root.addView(counter)

        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val showAll = activity.mainButton(activity.getString(R.string.emoji_show_all))
        val hideAll = activity.mainButton(activity.getString(R.string.emoji_hide_all))
        actions.addView(showAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = 4.dp(activity)
        })
        actions.addView(hideAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = 4.dp(activity)
        })
        root.addView(actions, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 6.dp(activity); bottomMargin = 6.dp(activity) })

        val grid = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val gridScroll = ScrollView(activity).apply {
            addView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(gridScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (activity.usableScreenHeightPx() * GRID_HEIGHT).toInt()
        ))

        // The popup's width less its padding and frame, in cells of at least CELL_DP
        val columns = ((activity.popupWidthPx() - 40.dp(activity)) / CELL_DP.dp(activity)).coerceAtLeast(MIN_COLUMNS)
        val tabs = mutableMapOf<EmojiCategory, TextView>()
        val cells = mutableMapOf<String, TextView>()

        fun shownAlpha(emoji: String) = if (emoji in hidden) HIDDEN_ALPHA else 1f

        fun refreshTabsAndCounter() {
            val emojis = current.drawableEmojis
            counter.text = activity.getString(
                R.string.emoji_shown_count, EmojiVisibility.shown(emojis, hidden).size, emojis.size
            )
            tabs.forEach { (category, tab) ->
                // A category without a shown emoji gets no tab in the panel: faint here
                val none = EmojiVisibility.shown(category.drawableEmojis, hidden).isEmpty()
                tab.alpha = when {
                    category == current -> 1f
                    none -> HIDDEN_ALPHA
                    else -> 0.55f
                }
            }
        }

        fun save(newHidden: Set<String>) {
            hidden = newHidden
            EmojiPickerStorage.setHiddenEmojis(activity, hidden)
            onChanged()
            cells.forEach { (emoji, cell) -> cell.alpha = shownAlpha(emoji) }
            refreshTabsAndCounter()
        }

        fun showCategory(category: EmojiCategory) {
            current = category
            categoryTitle.text = activity.getString(category.nameRes)
            grid.removeAllViews()
            cells.clear()
            // The columns share the grid's width; a short last row keeps them with spacers
            val cellHeight = CELL_DP.dp(activity)
            category.drawableEmojis.chunked(columns).forEach { rowEmojis ->
                val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                rowEmojis.forEach { emoji ->
                    val cell = TextView(activity).apply {
                        text = emoji
                        textSize = 24f
                        gravity = Gravity.CENTER
                        includeFontPadding = false
                        alpha = shownAlpha(emoji)
                        setOnClickListener {
                            save(EmojiVisibility.toggled(hidden, listOf(emoji), hide = emoji !in hidden))
                        }
                    }
                    cells[emoji] = cell
                    row.addView(cell, LinearLayout.LayoutParams(0, cellHeight, 1f))
                }
                repeat(columns - rowEmojis.size) {
                    row.addView(View(activity), LinearLayout.LayoutParams(0, cellHeight, 1f))
                }
                grid.addView(row, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }
            gridScroll.scrollTo(0, 0)
            refreshTabsAndCounter()
        }

        categories.forEach { category ->
            val tab = TextView(activity).apply {
                text = category.icon
                textSize = 20f
                gravity = Gravity.CENTER
                setPadding(10.dp(activity), 0, 10.dp(activity), 0)
                contentDescription = activity.getString(category.nameRes)
                setOnClickListener { showCategory(category) }
            }
            tabs[category] = tab
            tabsRow.addView(tab, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        showAll.setOnClickListener { save(EmojiVisibility.toggled(hidden, current.drawableEmojis, hide = false)) }
        hideAll.setOnClickListener { save(EmojiVisibility.toggled(hidden, current.drawableEmojis, hide = true)) }

        showCategory(current)
        // Brought back on a later category: its tab in view
        tabs[current]?.let { tab -> tabsScroll.post { tabsScroll.scrollTo(tab.left, 0) } }
        dialog.setContentView(root)
        dialog.setOnDismissListener { onDismiss() }
        dialog.show()
        dialog.fitPopupWidth(activity)
        return OpenPopup(dialog) { categories.indexOf(current) }
    }

    private companion object {
        /** The grid's share of the usable screen height (it scrolls). */
        const val GRID_HEIGHT = 0.45f
        /** Narrowest emoji cell in dp. */
        const val CELL_DP = 44
        const val MIN_COLUMNS = 5
        /** A hidden emoji (and the tab of a category without shown ones) is drawn this faint. */
        const val HIDDEN_ALPHA = 0.22f
    }
}
