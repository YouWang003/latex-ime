package com.latexime.ime

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * 常用公式历史记录与收藏夹存储（基于 SharedPreferences + JSON）。
 */
object FormulaHistoryStore {

    private const val FILE = "latex_ime_history"
    private const val KEY_RECENT = "recent_formulas"
    private const val KEY_FAVORITES = "favorite_formulas"

    private const val MAX_RECENT = 30
    private const val MAX_FAVORITES = 50

    private fun sp(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getRecent(ctx: Context): List<String> = readList(sp(ctx), KEY_RECENT)

    fun getFavorites(ctx: Context): List<String> = readList(sp(ctx), KEY_FAVORITES)

    fun isFavorite(ctx: Context, formula: String): Boolean =
        getFavorites(ctx).contains(formula)

    fun addRecent(ctx: Context, formula: String) {
        val trimmed = formula.trim()
        if (trimmed.isEmpty()) return
        val list = getRecent(ctx).toMutableList()
        list.remove(trimmed)
        list.add(0, trimmed)
        while (list.size > MAX_RECENT) {
            list.removeAt(list.lastIndex)
        }
        writeList(sp(ctx), KEY_RECENT, list)
    }

    /** 切换收藏状态；返回操作后是否处于已收藏状态。 */
    fun toggleFavorite(ctx: Context, formula: String): Boolean {
        val trimmed = formula.trim()
        if (trimmed.isEmpty()) return false
        val list = getFavorites(ctx).toMutableList()
        val existed = list.remove(trimmed)
        if (!existed) {
            list.add(0, trimmed)
            while (list.size > MAX_FAVORITES) {
                list.removeAt(list.lastIndex)
            }
        }
        writeList(sp(ctx), KEY_FAVORITES, list)
        return !existed
    }

    fun removeRecent(ctx: Context, formula: String) {
        val list = getRecent(ctx).toMutableList()
        if (list.remove(formula)) {
            writeList(sp(ctx), KEY_RECENT, list)
        }
    }

    fun clearRecent(ctx: Context) {
        sp(ctx).edit().remove(KEY_RECENT).apply()
    }

    private fun readList(prefs: SharedPreferences, key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optString(i)
                if (!item.isNullOrBlank()) {
                    result.add(item)
                }
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun writeList(prefs: SharedPreferences, key: String, list: List<String>) {
        val arr = JSONArray()
        for (item in list) {
            arr.put(item)
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}
