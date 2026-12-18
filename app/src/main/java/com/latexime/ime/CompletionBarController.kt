package com.latexime.ime

import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * LaTeX 命令自动补全栏控制器：
 * - 维护主动拼写门控状态 [isActive]；
 * - 复用候选项 Chip 视图并缓存字体，避免每次按键重复膨胀与销毁子视图。
 */
class CompletionBarController(
    private var context: Context,
    private val inflater: LayoutInflater,
    private val row: View,
    private val scroll: HorizontalScrollView,
    private val bar: LinearLayout,
    private val onHaptic: () -> Unit,
    private val onPickItem: (LatexCompleter.CompletionItem, IntRange) -> Unit
) {

    companion object {
        private val TYPEFACE_MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private val TYPEFACE_NORMAL: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    var isActive: Boolean = false

    private var currentRange: IntRange? = null
    private var lastPrefix: String? = null

    fun updateLocale(localizedContext: Context) {
        context = localizedContext
    }

    fun dismiss(): Boolean {
        val had = isActive
        isActive = false
        currentRange = null
        lastPrefix = null
        row.visibility = View.GONE
        return had
    }

    fun update(panelMode: PanelStateController.PanelMode, buffer: LatexBuffer) {
        if (!isActive || panelMode != PanelStateController.PanelMode.LETTERS) {
            currentRange = null
            lastPrefix = null
            row.visibility = View.GONE
            return
        }

        val cmdRange = buffer.currentCommandRange()
        val prefix = if (cmdRange != null) buffer.text.substring(cmdRange) else null
        val suggestions = if (prefix != null) LatexCompleter.suggest(prefix) else emptyList()

        if (cmdRange == null || prefix == null || suggestions.isEmpty()) {
            isActive = false
            currentRange = null
            lastPrefix = null
            row.visibility = View.GONE
            return
        }

        currentRange = cmdRange
        if (row.visibility == View.VISIBLE && prefix == lastPrefix) {
            return
        }
        lastPrefix = prefix

        while (bar.childCount < suggestions.size) {
            val chip = inflater.inflate(R.layout.item_completion_chip, bar, false) as TextView
            chip.setOnClickListener { v ->
                val item = v.tag as? LatexCompleter.CompletionItem ?: return@setOnClickListener
                val range = currentRange ?: return@setOnClickListener
                onHaptic()
                isActive = false
                lastPrefix = null
                onPickItem(item, range)
            }
            bar.addView(chip)
        }

        val primaryColor = color(R.color.chip_primary_text)
        val normalColor = color(R.color.chip_text)

        for (i in 0 until bar.childCount) {
            val chip = bar.getChildAt(i) as? TextView ?: continue
            if (i < suggestions.size) {
                val item = suggestions[i]
                val isPrimary = i == 0
                chip.visibility = View.VISIBLE
                chip.tag = item
                chip.text = item.label
                chip.setBackgroundResource(if (isPrimary) R.drawable.bg_chip_primary else R.drawable.bg_chip)
                chip.setTextColor(if (isPrimary) primaryColor else normalColor)
                chip.typeface = if (isPrimary) TYPEFACE_MEDIUM else TYPEFACE_NORMAL
            } else {
                chip.visibility = View.GONE
                chip.tag = null
            }
        }

        row.visibility = View.VISIBLE
        scroll.scrollTo(0, 0)
    }

    fun refreshTheme() {
        if (row.visibility != View.VISIBLE) return
        val primaryColor = color(R.color.chip_primary_text)
        val normalColor = color(R.color.chip_text)
        for (i in 0 until bar.childCount) {
            val chip = bar.getChildAt(i) as? TextView ?: continue
            if (chip.visibility != View.VISIBLE) continue
            val isPrimary = i == 0
            chip.setBackgroundResource(if (isPrimary) R.drawable.bg_chip_primary else R.drawable.bg_chip)
            chip.setTextColor(if (isPrimary) primaryColor else normalColor)
        }
    }

    private fun color(id: Int): Int = context.resources.getColor(id, context.theme)
}
