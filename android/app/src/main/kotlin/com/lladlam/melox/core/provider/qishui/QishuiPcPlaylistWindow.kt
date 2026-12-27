package com.lladlam.melox.core.provider.qishui

/**
 * Private, bounded ledger for PC compatibility playlist cursors. It has no transport,
 * auth or storage access. A refresh invalidates any response from the old run.
 */
internal class QishuiPcPlaylistWindow<K> {
    data class Request internal constructor(val page: Int, val cursor: String, val consumed: Long)
    private data class Progress(val request: Request, val visited: Set<String>)
    private val active = LinkedHashMap<K, Progress>(16, .75f, true)

    @Synchronized
    fun begin(key: K, page: Int): Request {
        require(page in 1..100) { "INVALID_ARGUMENT" }
        if (page > 1) return active[key]?.request?.takeIf { it.page == page }
            ?: error("请从汽水音乐歌单第一页刷新")
        val request = Request(1, "", 0)
        active[key] = Progress(request, emptySet())
        if (active.size > 16) active.remove(active.keys.first())
        return request
    }

    @Synchronized
    fun abort(key: K, request: Request) {
        if (active[key]?.request === request) active.remove(key)
    }

    @Synchronized
    fun finish(key: K, request: Request, rows: Int, cursor: String, hasMore: Boolean): Boolean {
        val previous = active[key]?.takeIf { it.request === request } ?: error("汽水音乐歌单已刷新")
        active.remove(key)
        if (!hasMore) return false
        check(rows > 0 && request.page < 100 && cursor.isNotBlank() && cursor.length <= 4096 &&
            cursor.none(Char::isISOControl) && cursor !in previous.visited) { "汽水音乐歌单续页无效，请刷新" }
        val next = Request(request.page + 1, cursor, request.consumed + rows)
        active[key] = Progress(next, previous.visited + cursor)
        return true
    }
}
