package com.lladlam.melox.core.provider.qishui

import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** One revision shared by old and reviewed clients, including a write with an unknown result. */
internal class QishuiFavoriteState {
    private val epoch = AtomicLong()
    private val writes = Mutex()

    fun readEpoch(): Long = epoch.get()
    fun isCurrent(snapshot: Long): Boolean = snapshot % 2L == 0L && epoch.get() == snapshot

    suspend fun <T> write(current: () -> Boolean, send: suspend () -> T): T = writes.withLock {
        check(current()) { "CANCELLED" }
        epoch.incrementAndGet()
        try {
            send().also { check(current()) { "CANCELLED" } }
        } finally {
            epoch.incrementAndGet()
        }
    }

    class CursorWindow {
        private val visited = mutableSetOf<String>()
        fun advance(body: JSONObject, rowCount: Int): String? {
            val more = when (body.opt("has_more")) {
                true, 1, 1L -> true
                false, 0, 0L -> false
                else -> throw IOException("汽水未声明分页状态")
            }
            if (!more) return null
            val next = when (val value = body.opt("next_cursor")) {
                is String, is Int, is Long -> value.toString()
                else -> ""
            }
            if (rowCount <= 0 || next.isBlank() || next.length > 4096 || next.any(Char::isISOControl) ||
                visited.size >= 19 || !visited.add(next)) throw IOException("汽水分页不完整")
            return next
        }
    }

    companion object {
        fun requireWriteAcknowledgement(body: JSONObject, data: JSONObject?) {
            val status = listOfNotNull(body.opt("err_no"), body.opt("error_code"), data?.opt("error_code"))
            if (status.isEmpty() || status.any { it.toString().toIntOrNull() != 0 }) {
                throw IOException("汽水未确认收藏结果，请刷新后查看")
            }
        }

        fun rows(body: JSONObject, first: String, second: String): List<JSONObject> {
            val primary = body.optJSONArray(first)
            val secondary = body.optJSONArray(second)
            val list = primary?.takeIf { it.length() != 0 } ?: secondary ?: primary ?: throw IOException("汽水未返回列表")
            return List(list.length()) { index -> list.optJSONObject(index) ?: throw IOException("汽水列表成员无效") }
        }
    }
}
