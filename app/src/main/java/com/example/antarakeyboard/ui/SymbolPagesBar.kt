package com.example.antarakeyboard.ui

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.example.antarakeyboard.R
import com.example.antarakeyboard.data.NumericPages
import com.example.antarakeyboard.extensions.dp

/**
 * Browses the symbols pages in the editors: `‹ 2/3 ›`, the numeric layout is page 1 like on the
 * keyboard's page switch; plus Add page / Delete page where pages can be edited ([onAdd] /
 * [onDelete] not null). [onShow] and [onDelete] get the page's index, 0 = the numeric layout.
 */
class SymbolPagesBar(
    private val context: Context,
    private val onShow: (index: Int) -> Unit,
    private val onAdd: (() -> Unit)? = null,
    private val onDelete: ((index: Int) -> Unit)? = null
) {
    val view = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private val prev = context.mainButton("‹")
    private val next = context.mainButton("›")
    private val label = TextView(context).apply {
        textSize = 16f
        gravity = Gravity.CENTER
    }
    private val add = context.mainButton(context.getString(R.string.symbols_page_add))
    private val delete = context.mainButton(context.getString(R.string.symbols_page_delete))

    private var index = 0
    private var count = 1

    init {
        val nav = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        prev.contentDescription = context.getString(R.string.symbols_page_previous)
        next.contentDescription = context.getString(R.string.symbols_page_next)
        prev.setOnClickListener { if (index > 0) onShow(index - 1) }
        next.setOnClickListener { if (index < count - 1) onShow(index + 1) }
        nav.addView(prev, LinearLayout.LayoutParams(48.dp(context), ViewGroup.LayoutParams.WRAP_CONTENT))
        nav.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        nav.addView(next, LinearLayout.LayoutParams(48.dp(context), ViewGroup.LayoutParams.WRAP_CONTENT))
        view.addView(nav)

        if (onAdd != null && onDelete != null) {
            val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            add.setOnClickListener { onAdd.invoke() }
            delete.setOnClickListener { onDelete.invoke(index) }
            actions.addView(add, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 4.dp(context)
            })
            actions.addView(delete, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 4.dp(context)
            })
            view.addView(actions, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 4.dp(context) })
        }
    }

    /**
     * Shows page [shown] (0 = the numeric layout) of [pages] pages. The numeric layout can't be
     * deleted, and one further page always stays.
     */
    fun update(shown: Int, pages: Int) {
        index = shown
        count = pages
        label.text = NumericPages.pageLabel(shown, pages)
        prev.isEnabled = shown > 0
        next.isEnabled = shown < pages - 1
        prev.alpha = if (prev.isEnabled) 1f else 0.4f
        next.alpha = if (next.isEnabled) 1f else 0.4f
        add.isEnabled = pages < NumericPages.MAX_PAGES
        delete.isEnabled = shown > 0 && pages > 2
        add.alpha = if (add.isEnabled) 1f else 0.4f
        delete.alpha = if (delete.isEnabled) 1f else 0.4f
    }
}
