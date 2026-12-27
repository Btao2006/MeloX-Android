package com.lladlam.melox.ui.search

import android.content.Context
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences
import org.json.JSONArray
import java.util.Locale

/**
 * 搜索历史持久化 —— 逻辑 1:1 对齐 meilox `SearchHistory.kt`（NEORUAA/MeiloX）：
 *   · 去重（忽略大小写）头插、上限 [MAX_SEARCH_HISTORY] 条
 *   · 解析容错：坏 JSON / 非字符串元素一律丢弃
 * 存储换成 MeloX 现成的 [MeloXSettingsPreferences]（SharedPreferences + org.json），
 * 不引入 DataStore 新依赖（MeloX 当前没有 DataStore）。
 */
private const val KEY_SEARCH_HISTORY = "search.history"
private const val MAX_SEARCH_HISTORY = 20

internal fun decodeSearchHistory(value: String?): List<String> = runCatching {
    if (value.isNullOrBlank()) return@runCatching emptyList()
    val array = JSONArray(value)
    buildList {
        for (i in 0 until array.length()) {
            // 只接受真正的字符串元素（对齐 meilox isJsonPrimitive/isString 过滤，跳过数字/对象）
            val raw = array.opt(i) as? String ?: continue
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            add(trimmed)
        }
    }.distinctBy { it.lowercase(Locale.ROOT) }.take(MAX_SEARCH_HISTORY)
}.getOrDefault(emptyList())

internal fun updatedSearchHistory(history: List<String>, query: String): List<String> {
    val keyword = query.trim()
    if (keyword.isEmpty()) return history
    return (listOf(keyword) + history.filterNot { it.equals(keyword, ignoreCase = true) })
        .take(MAX_SEARCH_HISTORY)
}

internal fun encodeSearchHistory(history: List<String>): String {
    val array = JSONArray()
    history.forEach(array::put)
    return array.toString()
}

internal object SearchHistoryStore {
    fun load(context: Context): List<String> =
        decodeSearchHistory(MeloXSettingsPreferences.string(context, KEY_SEARCH_HISTORY))

    fun record(context: Context, query: String) {
        if (query.isBlank()) return
        val updated = updatedSearchHistory(load(context), query)
        MeloXSettingsPreferences.setString(context, KEY_SEARCH_HISTORY, encodeSearchHistory(updated))
    }

    fun remove(context: Context, query: String) {
        val updated = load(context).filterNot { it.equals(query, ignoreCase = true) }
        MeloXSettingsPreferences.setString(context, KEY_SEARCH_HISTORY, encodeSearchHistory(updated))
    }

    fun clear(context: Context) {
        MeloXSettingsPreferences.setString(context, KEY_SEARCH_HISTORY, "")
    }
}
