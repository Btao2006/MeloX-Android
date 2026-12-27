package com.lladlam.melox.core.provider.qishui

import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Carries one anonymous upstream search across fixed-size MeloX pages without exposing an upstream cursor. */
internal class QishuiGuestSearchWindow(private val clock: () -> Long) {
    data class Batch(val rawCount: Int, val rows: List<JSONObject>, val more: Boolean)
    data class Page(val rows: List<JSONObject>, val more: Boolean)
    private data class Key(val query: String, val size: Int)
    private data class Cursor(val scope: Pair<String?, Long>, val id: String, val nextOffset: Int, val seen: Set<String>,
        val pending: List<JSONObject>, val upstreamMore: Boolean, val lastIndex: Int, val last: Page, val stamp: Long)

    private val guard = Mutex()
    private val cursors = LinkedHashMap<Key, Cursor>(8, 0.75f, true)

    suspend fun page(scope: Pair<String?, Long>, query: String, page: Int, size: Int, current: () -> Boolean,
        fetch: suspend (offset: Int, searchId: String) -> Batch): Page = guard.withLock {
        require(query.isNotBlank() && query.length <= 1024 && page in 1..500 && size in 1..100) { "INVALID_ARGUMENT" }
        check(current()) { "CANCELLED" }
        val key = Key(query, size)
        val previous = if (page == 1) {
            cursors.remove(key)
            null
        } else {
            val cursor = cursors[key] ?: error("NOT_FOUND")
            check(cursor.scope == scope && clock() - cursor.stamp in 0L..300_000L) { "NOT_FOUND" }
            if (page == cursor.lastIndex) return@withLock cursor.last
            check(page == cursor.lastIndex + 1 && cursor.last.more) { "NOT_FOUND" }
            cursor
        }
        val id = previous?.id ?: UUID.randomUUID().toString()
        var nextOffset = previous?.nextOffset ?: 0
        val seen = previous?.seen.orEmpty().toMutableSet()
        val pending = previous?.pending.orEmpty().toMutableList()
        var more = previous?.upstreamMore ?: true
        // At most one upstream fetch per invocation; a fixed upstream batch may span multiple UI pages.
        if (pending.size < size && more) {
            val batch = fetch(nextOffset, id)
            check(current()) { "CANCELLED" }
            if (batch.rawCount !in 0..120 || batch.rows.size > batch.rawCount) throw IOException("汽水搜索批次不完整")
            val fresh = batch.rows.filter { seen.add(it.getString("id")) }
            if (batch.more && (fresh.isEmpty() || batch.rawCount == 0)) throw IOException("汽水搜索续页没有推进")
            pending.addAll(fresh)
            more = batch.more
            nextOffset += batch.rawCount
        }
        if (seen.size > 6000) error("NOT_FOUND")
        var bytes = 0
        val rows = pending.take(size).takeWhile { row ->
            bytes += row.toString().toByteArray(Charsets.UTF_8).size + 1
            bytes <= 72 * 1024
        }
        if (rows.isEmpty() && pending.isNotEmpty()) throw IOException("汽水搜索行过大")
        val result = Page(rows, more || rows.size < pending.size)
        check(current()) { "CANCELLED" }
        cursors[key] = Cursor(scope, id, nextOffset, seen, pending.drop(rows.size), more, page, result, clock())
        if (cursors.size > 8) cursors.remove(cursors.keys.first())
        result
    }
}
