package com.latexime.ime

import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView

/**
 * 常用公式历史记录与收藏夹面板控制器（基于原生 [ListView] + ViewHolder 复用，保留滚动位置）。
 */
class HistoryPanelController(
    private var context: Context,
    private val inflater: LayoutInflater,
    private val btnAll: TextView,
    private val btnFav: TextView,
    private val btnClear: TextView,
    private val btnLock: ImageView,
    private val historyListView: ListView,
    private val historyEmpty: TextView,
    private val onToggleLock: () -> Unit,
    private val onHaptic: () -> Unit,
    private val onFormulaPicked: (String) -> Unit
) {

    companion object {
        private val TYPEFACE_MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private val TYPEFACE_NORMAL: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    var showFavoritesOnly: Boolean = false
        private set

    private val adapter = HistoryAdapter()

    fun bind(initialFavoritesOnly: Boolean = false, locked: Boolean = true) {
        showFavoritesOnly = initialFavoritesOnly
        historyListView.adapter = adapter
        btnAll.setOnClickListener {
            onHaptic()
            if (showFavoritesOnly) {
                showFavoritesOnly = false
                refresh(resetScroll = true)
            }
        }
        btnFav.setOnClickListener {
            onHaptic()
            if (!showFavoritesOnly) {
                showFavoritesOnly = true
                refresh(resetScroll = true)
            }
        }
        btnClear.setOnClickListener {
            onHaptic()
            FormulaHistoryStore.clearRecent(context)
            refresh(resetScroll = true)
        }
        btnLock.setOnClickListener {
            onHaptic()
            onToggleLock()
        }
        applyLocalizedTexts()
        updateLockState(locked)
        refresh(resetScroll = true)
    }

    fun updateLockState(locked: Boolean) {
        if (locked) {
            btnLock.setBackgroundResource(R.drawable.bg_chip)
            btnLock.setImageResource(R.drawable.ic_lock_closed)
            btnLock.setColorFilter(color(R.color.chip_text))
            btnLock.contentDescription = context.getString(R.string.history_unlock)
        } else {
            btnLock.setBackgroundResource(R.drawable.bg_key_pill)
            btnLock.setImageResource(R.drawable.ic_lock_open)
            btnLock.setColorFilter(color(R.color.key_text_func))
            btnLock.contentDescription = context.getString(R.string.history_lock)
        }
    }

    fun refreshTheme(locked: Boolean) {
        updateLockState(locked)
        styleFilterTab(btnAll, !showFavoritesOnly)
        styleFilterTab(btnFav, showFavoritesOnly)
        btnClear.setTextColor(color(R.color.key_text_danger))
        historyEmpty.setTextColor(color(R.color.hint_text))
        adapter.notifyDataSetChanged()
    }

    fun updateLocale(localizedContext: Context, locked: Boolean) {
        context = localizedContext
        applyLocalizedTexts()
        updateLockState(locked)
        refresh(resetScroll = false)
    }

    private fun applyLocalizedTexts() {
        btnAll.text = context.getString(R.string.history_filter_all)
        btnFav.text = context.getString(R.string.history_filter_fav)
        btnClear.text = context.getString(R.string.history_clear)
    }

    fun refresh(resetScroll: Boolean = false) {
        styleFilterTab(btnAll, !showFavoritesOnly)
        styleFilterTab(btnFav, showFavoritesOnly)
        btnClear.visibility = if (showFavoritesOnly) View.INVISIBLE else View.VISIBLE

        val favorites = FormulaHistoryStore.getFavorites(context)
        val favSet = favorites.toHashSet()
        val items = if (showFavoritesOnly) favorites else FormulaHistoryStore.getRecent(context)

        adapter.submit(items, favSet)
        if (items.isEmpty()) {
            historyListView.visibility = View.GONE
            historyEmpty.visibility = View.VISIBLE
            historyEmpty.text = context.getString(
                if (showFavoritesOnly) R.string.history_empty_fav else R.string.history_empty_recent
            )
            return
        }

        historyListView.visibility = View.VISIBLE
        historyEmpty.visibility = View.GONE
        if (resetScroll) {
            historyListView.setSelection(0)
        }
    }

    private class RowHolder(
        val txtFormula: TextView,
        val btnStar: ImageView,
        val btnDelete: ImageView
    ) {
        var boundFormula: String = ""
    }

    private inner class HistoryAdapter : BaseAdapter() {

        private var items: List<String> = emptyList()
        private var favSet: Set<String> = emptySet()

        fun submit(nextItems: List<String>, nextFavs: Set<String>) {
            items = nextItems
            favSet = nextFavs
            notifyDataSetChanged()
        }

        override fun getCount(): Int = items.size

        override fun getItem(position: Int): String = items[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row: View
            val holder: RowHolder
            if (convertView != null) {
                row = convertView
                holder = row.tag as RowHolder
            } else {
                row = inflater.inflate(R.layout.item_history_row, parent, false)
                val txtFormula = row.findViewById<TextView>(R.id.txtFormula)
                val btnStar = row.findViewById<ImageView>(R.id.btnFav)
                val btnDel = row.findViewById<ImageView>(R.id.btnDelete)
                holder = RowHolder(txtFormula, btnStar, btnDel)
                row.tag = holder

                txtFormula.setOnClickListener {
                    val formula = holder.boundFormula
                    if (formula.isNotEmpty()) {
                        onHaptic()
                        onFormulaPicked(formula)
                    }
                }
                btnStar.setOnClickListener {
                    val formula = holder.boundFormula
                    if (formula.isNotEmpty()) {
                        onHaptic()
                        FormulaHistoryStore.toggleFavorite(context, formula)
                        refresh(resetScroll = false)
                    }
                }
                btnDel.setOnClickListener {
                    val formula = holder.boundFormula
                    if (formula.isNotEmpty()) {
                        onHaptic()
                        if (showFavoritesOnly) {
                            FormulaHistoryStore.toggleFavorite(context, formula)
                        } else {
                            FormulaHistoryStore.removeRecent(context, formula)
                        }
                        refresh(resetScroll = false)
                    }
                }
            }

            val formula = items[position]
            val isFav = favSet.contains(formula)
            holder.boundFormula = formula
            holder.txtFormula.text = formula
            holder.txtFormula.setTextColor(color(R.color.key_text))
            holder.btnStar.setImageResource(
                if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline
            )
            holder.btnStar.contentDescription = context.getString(R.string.history_filter_fav)
            holder.btnDelete.contentDescription = context.getString(R.string.btn_clear)
            holder.btnStar.setColorFilter(
                color(if (isFav) R.color.accent else R.color.hint_text)
            )
            holder.btnDelete.setColorFilter(color(R.color.hint_text))
            return row
        }
    }

    private fun styleFilterTab(tab: TextView, active: Boolean) {
        tab.setBackgroundResource(if (active) R.drawable.bg_tab_active else R.drawable.bg_tab)
        tab.setTextColor(color(if (active) R.color.tab_active_text else R.color.tab_text))
        tab.typeface = if (active) TYPEFACE_MEDIUM else TYPEFACE_NORMAL
    }

    private fun color(id: Int): Int = context.resources.getColor(id, context.theme)
}
