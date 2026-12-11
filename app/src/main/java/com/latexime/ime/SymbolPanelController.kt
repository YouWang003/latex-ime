package com.latexime.ime

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 数学符号面板控制器：
 * - 左侧：固定竖栏（上部可垂直滚动 2 字分类列表 + 下部固定面板锁与返回键）；
 * - 右侧：4 列垂直滚动圆角卡片网格（[GridView] ViewHolder 复用 + 按压微缩放反馈）。
 */
class SymbolPanelController(
    private var context: Context,
    private val inflater: LayoutInflater,
    private val categoryScroll: ScrollView,
    private val categoryBar: LinearLayout,
    private val symbolGridView: GridView,
    private val btnLock: ImageView,
    private val btnReturn: TextView,
    private val onCategoryChanged: (Int) -> Unit,
    private val onToggleLock: () -> Unit,
    private val onReturn: () -> Unit,
    private val onHaptic: () -> Unit,
    private val onSymbolSelected: (SymbolKey) -> Unit,
    private val onSymbolLongPressed: ((SymbolKey) -> Boolean)? = null
) {

    companion object {
        private val TYPEFACE_MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private val TYPEFACE_NORMAL: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    var selectedCategory: Int = 0
        private set

    private var isEnglish: Boolean = LocaleHelper.isEnglish(context)
    private val adapter = SymbolGridAdapter()

    fun build(initialCategory: Int = 0, locked: Boolean = false) {
        categoryBar.removeAllViews()
        val categories = LatexSymbols.categories
        val safeIndex = initialCategory.coerceIn(0, (categories.size - 1).coerceAtLeast(0))

        categories.forEachIndexed { index, category ->
            val tab = inflater.inflate(R.layout.item_category_tab, categoryBar, false) as TextView
            tab.text = category.displayTitle(isEnglish)
            tab.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                context.resources.getDimensionPixelSize(R.dimen.symbol_category_height)
            ).also {
                if (index > 0) it.topMargin = dp(3f)
            }
            tab.setOnClickListener {
                onHaptic()
                selectCategory(index)
            }
            categoryBar.addView(tab)
        }

        symbolGridView.adapter = adapter
        btnLock.setOnClickListener {
            onHaptic()
            onToggleLock()
        }
        btnReturn.setOnClickListener {
            onHaptic()
            onReturn()
        }

        btnReturn.text = context.getString(R.string.symbol_return)
        updateLockState(locked)
        selectCategory(safeIndex, notifyListener = false)
    }

    fun selectCategory(index: Int, notifyListener: Boolean = true) {
        val categories = LatexSymbols.categories
        if (categories.isEmpty()) return
        val safeIndex = index.coerceIn(0, categories.lastIndex)
        selectedCategory = safeIndex
        if (notifyListener) {
            onCategoryChanged(safeIndex)
        }

        applyCategoryStyles()
        adapter.submit(categories[safeIndex].keys)
        symbolGridView.setSelection(0)
        scrollCategoryIntoView(safeIndex)
    }

    fun updateLockState(locked: Boolean) {
        if (locked) {
            btnLock.setBackgroundResource(R.drawable.bg_chip)
            btnLock.setImageResource(R.drawable.ic_lock_closed)
            btnLock.setColorFilter(color(R.color.chip_text))
            btnLock.contentDescription = context.getString(R.string.symbol_unlock)
        } else {
            btnLock.setBackgroundResource(R.drawable.bg_key_pill)
            btnLock.setImageResource(R.drawable.ic_lock_open)
            btnLock.setColorFilter(color(R.color.key_text_func))
            btnLock.contentDescription = context.getString(R.string.symbol_lock)
        }
    }

    fun refreshTheme(locked: Boolean) {
        applyCategoryStyles()
        updateLockState(locked)
        btnReturn.setTextColor(color(R.color.key_text_func))
        adapter.notifyDataSetChanged()
    }

    fun updateLocale(localizedContext: Context, locked: Boolean) {
        context = localizedContext
        isEnglish = LocaleHelper.isEnglish(localizedContext)
        val categories = LatexSymbols.categories
        for (i in 0 until categoryBar.childCount) {
            val tab = categoryBar.getChildAt(i) as? TextView ?: continue
            if (i < categories.size) {
                tab.text = categories[i].displayTitle(isEnglish)
            }
        }
        btnReturn.text = context.getString(R.string.symbol_return)
        updateLockState(locked)
        adapter.notifyDataSetChanged()
    }

    private fun applyCategoryStyles() {
        for (i in 0 until categoryBar.childCount) {
            val tab = categoryBar.getChildAt(i) as? TextView ?: continue
            val active = i == selectedCategory
            tab.setBackgroundResource(if (active) R.drawable.bg_chip else R.drawable.bg_tab)
            tab.setTextColor(color(if (active) R.color.chip_text else R.color.tab_text))
            tab.typeface = if (active) TYPEFACE_MEDIUM else TYPEFACE_NORMAL
        }
    }

    private fun scrollCategoryIntoView(index: Int) {
        val target = categoryBar.getChildAt(index) ?: return
        categoryScroll.post {
            val scrollH = categoryScroll.height
            if (scrollH <= 0) return@post
            val top = target.top
            val bottom = target.bottom
            val curY = categoryScroll.scrollY
            when {
                top < curY -> categoryScroll.smoothScrollTo(0, top)
                bottom > curY + scrollH -> categoryScroll.smoothScrollTo(0, bottom - scrollH)
            }
        }
    }

    private inner class SymbolGridAdapter : BaseAdapter() {

        private var items: List<SymbolKey> = emptyList()

        fun submit(next: List<SymbolKey>) {
            items = next
            notifyDataSetChanged()
        }

        override fun getCount(): Int = items.size

        override fun getItem(position: Int): SymbolKey = items[position]

        override fun getItemId(position: Int): Long = position.toLong()

        @SuppressLint("ClickableViewAccessibility")
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val cell: TextView
            if (convertView is TextView) {
                cell = convertView
            } else {
                cell = inflater.inflate(R.layout.item_symbol_key, parent, false) as TextView
                cell.setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            v.animate().cancel()
                            v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(55L).start()
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.animate().cancel()
                            v.animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
                        }
                    }
                    false
                }
                cell.setOnClickListener { v ->
                    val bound = v.tag as? SymbolKey ?: return@setOnClickListener
                    onHaptic()
                    onSymbolSelected(bound)
                }
                val longHandler = onSymbolLongPressed
                if (longHandler != null) {
                    cell.setOnLongClickListener { v ->
                        val bound = v.tag as? SymbolKey ?: return@setOnLongClickListener false
                        val handled = longHandler(bound)
                        if (handled) onHaptic()
                        handled
                    }
                } else {
                    cell.setOnLongClickListener(null)
                    cell.isLongClickable = false
                }
            }

            val key = items[position]
            val label = key.displayLabel(isEnglish)
            cell.tag = key
            cell.animate().cancel()
            cell.scaleX = 1f
            cell.scaleY = 1f
            cell.text = label
            cell.setTextColor(color(R.color.key_text))
            cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, resolveTextSizeSp(label))
            return cell
        }

        private fun resolveTextSizeSp(label: String): Float {
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (isLandscape) {
                return when {
                    label.length >= 4 -> 11f
                    label.length == 3 -> 12f
                    label.length == 2 -> 13.5f
                    else -> 15.5f
                }
            }
            return when {
                label.length >= 4 -> 12.5f
                label.length == 3 -> 13.5f
                label.length == 2 -> 15.5f
                else -> 18f
            }
        }
    }

    private fun color(id: Int): Int = context.resources.getColor(id, context.theme)

    private fun dp(value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        context.resources.displayMetrics
    ).toInt()
}
