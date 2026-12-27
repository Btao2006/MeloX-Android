package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.provider.local.LocalIndexWindow
import org.json.JSONArray
import org.json.JSONObject

/** A fresh opaque generation labels a single sealed invocation, not an account or filesystem. */
internal class LocalIndexPort(private val start: Long, private val width: Int, private val slice: LocalIndexWindow.Slice,
    private val generation: String, private val active: () -> Boolean) : CatalogBoundRead {
    private var consumed = 0
    private var exhausted = false
    override val expectedArguments: Map<String, Any> = emptyMap()
    override fun isCurrent() = active()
    @Synchronized override fun read(current: () -> Boolean): JSONObject {
        check(!exhausted && current() && active()) { "CANCELLED" }
        val offset = start + consumed
        val limit = minOf(32, width - consumed)
        val rows = slice.rows.drop(consumed).take(limit)
        val result = JSONObject().put("generation", generation).put("offset", offset).put("total", slice.total)
            .put("rows", JSONArray(rows)).apply {
                slice.summary?.let { put("summary", it) }
                slice.memberStamp?.let { put("memberStamp", it) }
            }
        consumed += limit
        exhausted = consumed >= width || start + consumed >= slice.total
        check(current() && active()) { "CANCELLED" }
        return result
    }
}
