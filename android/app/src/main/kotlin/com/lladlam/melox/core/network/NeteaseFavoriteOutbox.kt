package com.lladlam.melox.core.network

import android.content.Context
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.plugin.PluginPackageTrust
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class FavoriteIntent(
    val owner: String, val song: Long, val liked: Boolean,
    val revision: String = UUID.randomUUID().toString(), val pending: Boolean = false,
) {
    val key get() = owner to song
    init { require(owner.matches(Regex("[0-9a-f]{64}")) && song > 0 && revision.isNotBlank()) }
}

/** Only a committed queued -> pending transition permits transport. Pending is never replayed. */
internal class FavoriteJournal(private val read: () -> String, private val persist: (String) -> Boolean) {
    private fun rows(): List<FavoriteIntent> {
        val array = JSONArray(read())
        return List(array.length()) { i ->
            val row = array.getJSONObject(i)
            FavoriteIntent(row.get("owner") as String, row.getLong("id"), row.get("liked") as Boolean,
                row.get("revision") as String, row.get("pending") as Boolean)
        }.also { list -> check(list.distinctBy { it.key }.size == list.size) }
    }
    private fun save(items: List<FavoriteIntent>) {
        val array = JSONArray()
        items.forEach { item -> array.put(JSONObject().put("owner", item.owner).put("id", item.song)
            .put("liked", item.liked).put("revision", item.revision).put("pending", item.pending)) }
        check(persist(array.toString())) { "无法安全保存收藏状态" }
    }
    @Synchronized fun put(item: FavoriteIntent) {
        require(!item.pending)
        val other = rows().filterNot { it.key == item.key }
        check(other.size < 500) { "收藏队列已满，请刷新音乐库" }
        save(other + item)
    }
    @Synchronized fun select(owner: String, pending: Boolean) = rows().filter { it.owner == owner && it.pending == pending }
    @Synchronized fun contains(item: FavoriteIntent) = item in rows()
    @Synchronized fun dispatch(item: FavoriteIntent) {
        val all = rows()
        check(!item.pending && item in all) { "收藏操作已更新" }
        save(all.map { if (it == item) it.copy(pending = true) else it })
    }
    @Synchronized fun clear(items: Set<FavoriteIntent>) {
        if (items.isEmpty()) return
        val all = rows()
        val remaining = all.filterNot(items::contains)
        if (remaining.size != all.size) save(remaining)
    }
    fun reconcile(snapshot: List<FavoriteIntent>, ids: Set<Long>) =
        clear(snapshot.filter { it.pending && (it.song in ids) == it.liked }.toSet())
}

object NeteaseFavoriteOutbox {
    @Volatile internal var journal: FavoriteJournal? = null
        private set
    internal fun owner(cookie: String): String? = NeteaseSessionStore.parseCookie(cookie)["MUSIC_U"]
        ?.takeIf(String::isNotBlank)?.let { PluginPackageTrust.sha256(it.toByteArray()) }

    fun install(context: Context) {
        val app = context.applicationContext
        // The original 'queue' has no provenance. Preserve it without assigning it to the next login.
        val prefs = app.getSharedPreferences("melox_netease_favorite_outbox", Context.MODE_PRIVATE)
        journal = FavoriteJournal({ prefs.getString("scoped_v2", null) ?: "[]" },
            { prefs.edit().putString("scoped_v2", it).commit() })
        NeteaseFavoriteSync.install(app)
    }
}
