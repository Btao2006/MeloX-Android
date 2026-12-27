package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.plugin.ReviewedQishuiSearch
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QishuiGuestSearchWindowTest {
    private fun row(id: Int) = JSONObject().put("id", id.toString())
    private fun ids(page: QishuiGuestSearchWindow.Page) = page.rows.map { it.getString("id") }

    @Test fun fixedUpstreamBatchesDoNotDropTracksOrReuseAnOffset() = runBlocking {
        val window = QishuiGuestSearchWindow { 1L }
        val calls = mutableListOf<Pair<Int, String>>()
        suspend fun request(index: Int) = window.page(null to 1L, "汽水", index, 2, { true }) { offset, id ->
            calls += offset to id
            when (offset) {
                0 -> QishuiGuestSearchWindow.Batch(4, listOf(row(11), row(12), row(13), row(14)), true)
                4 -> QishuiGuestSearchWindow.Batch(3, listOf(row(14), row(15), row(16)), false)
                else -> error("unexpected offset")
            }
        }
        assertEquals(listOf("11", "12"), ids(request(1)))
        assertEquals(listOf("13", "14"), ids(request(2)))
        assertEquals(listOf("13", "14"), ids(request(2)))
        val last = request(3)
        assertEquals(listOf("15", "16"), ids(last))
        assertFalse(last.more)
        assertEquals(listOf(0, 4), calls.map { it.first })
        assertEquals(1, calls.map { it.second }.distinct().size)
    }

    @Test fun invalidOrLateContinuationIsNotCommitted() = runBlocking {
        var now = 0L
        var current = true
        val window = QishuiGuestSearchWindow { now }
        val scope = null to 3L
        window.page(scope, "keyword", 1, 1, { current }) { _, _ -> QishuiGuestSearchWindow.Batch(1, listOf(row(11)), true) }
        val repeated = runCatching {
            window.page(scope, "keyword", 2, 1, { current }) { _, _ -> QishuiGuestSearchWindow.Batch(1, listOf(row(11)), true) }
        }
        assertTrue(repeated.exceptionOrNull() is IOException)
        val switched = runCatching {
            window.page(scope, "keyword", 2, 1, { current }) { _, _ ->
                current = false
                QishuiGuestSearchWindow.Batch(1, listOf(row(12)), false)
            }
        }
        assertEquals("CANCELLED", switched.exceptionOrNull()?.message)
        current = true
        assertEquals("NOT_FOUND", runCatching {
            window.page(null to 4L, "keyword", 2, 1, { current }) { _, _ -> error("do not fetch") }
        }.exceptionOrNull()?.message)
        now = 300_001L
        assertEquals("NOT_FOUND", runCatching {
            window.page(scope, "keyword", 2, 1, { current }) { _, _ -> error("do not fetch") }
        }.exceptionOrNull()?.message)
    }

    @Test fun providerRequestAndProjectionNeverCarryCredentialsOrOpaqueCursors() {
        assertEquals(ReviewedQishuiSearch.Request("key", 2, 11), ReviewedQishuiSearch.request(JSONArray().put(" key ").put(2).put(11)))
        assertThrows(IllegalArgumentException::class.java) { ReviewedQishuiSearch.request(JSONArray().put("key").put(2).put(11).put("override")) }
        val body = JSONObject("""{"next_cursor":"hidden-cursor","result_groups":[{"id":"tracks","has_more":true,"data":[
            {"entity":{"track":{"base_info":{"id":"9007199254740993","name":"歌曲","duration_ms":3000},
            "related_info":{"artist_links":[{"name":"歌手","id":"50","ticket":"secret"}]},
            "display_info":{"cover":{"uri":"test-image"},"lyric_info":{"content":"private"}},
            "commerce_info":{"quality_map":{"LOSSLESS":{"url":"not-exposed"}}},"player_info":{"url":"not-exposed"}}}},
            {"entity":{"album":{}}}
        ]}]}""")
        val batch = ReviewedQishuiSearch.project(body, true)
        assertEquals(2, batch.rawCount)
        assertTrue(batch.more)
        val row = batch.rows.single()
        assertEquals("9007199254740993", row.getString("id"))
        assertEquals("lossless", row.getJSONArray("qualityKeys").getString(0))
        assertEquals("https://p3.douyinpic.com/aweme/720x720/test-image.jpeg", row.getString("artworkUrl"))
        assertFalse(ReviewedQishuiSearch.project(body, false).rows.single().has("artworkUrl"))
        val encoded = row.toString()
        for (secret in listOf("hidden-cursor", "ticket", "secret", "private", "not-exposed")) assertFalse(encoded.contains(secret))
        assertThrows(IOException::class.java) { ReviewedQishuiSearch.project(JSONObject(), true) }
    }
}
