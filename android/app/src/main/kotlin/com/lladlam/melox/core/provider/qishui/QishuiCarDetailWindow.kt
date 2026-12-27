package com.lladlam.melox.core.provider.qishui

import org.json.JSONObject

/** Native-only cursor ledger. A new first page replaces the window; late replies cannot publish into it. */
internal class QishuiCarDetailWindow {
    data class Request internal constructor(val cursor: String, val page: Int)
    private data class Progress(val request: Request, val visited: Set<String>, val declaredTotal: Long?)
    private val windows = LinkedHashMap<String, Progress>(16, 0.75f, true)

    @Synchronized
    fun begin(key: String, page: Int): Request {
        require(page in 1..100) { "INVALID_ARGUMENT" }
        if (page > 1) return windows[key]?.request?.takeIf { it.page == page } ?: error("CONFLICT")
        val request = Request("", 1)
        windows[key] = Progress(request, emptySet(), null)
        if (windows.size > 16) windows.remove(windows.keys.first())
        return request
    }

    @Synchronized
    fun abort(key: String, request: Request) {
        if (windows[key]?.request === request) windows.remove(key)
    }

    @Synchronized
    fun finish(key: String, request: Request, body: JSONObject, rowCount: Int, declaredTotal: Long?): Boolean {
        val state = windows[key]?.takeIf { it.request === request } ?: error("CONFLICT")
        // An invalid response must not leave a replayable continuation.
        windows.remove(key)
        check(declaredTotal == null || state.declaredTotal == null || declaredTotal == state.declaredTotal) { "CONFLICT" }
        val more = when (body.opt("has_more")) {
            true, 1, 1L -> true
            false, 0, 0L -> false
            else -> error("CONFLICT")
        }
        if (!more) return false
        val cursor = when (val raw = body.opt("next_cursor")) {
            is String, is Int, is Long -> raw.toString()
            else -> error("CONFLICT")
        }
        check(rowCount > 0 && request.page < 100 && cursor.isNotBlank() && cursor.length <= 4096 &&
            cursor.none(Char::isISOControl) && cursor !in state.visited) { "CONFLICT" }
        windows[key] = Progress(Request(cursor, request.page + 1), state.visited + cursor, declaredTotal ?: state.declaredTotal)
        return true
    }
}
