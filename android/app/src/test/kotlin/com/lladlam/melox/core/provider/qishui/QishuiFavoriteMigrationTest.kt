package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.plugin.ReviewedQishuiLibrary
import com.lladlam.melox.core.plugin.ReviewedQishuiLyrics
import com.lladlam.melox.core.plugin.ReviewedQishuiMedia
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QishuiFavoriteMigrationTest {
    private val source = "plugin:org.melox.qishui"
    private val id = "9007199254740993"

    @Test fun bindsPlanToTheOriginalSourceTrackAndAction() {
        val track = JSONObject().put("source", source).put("id", id)
        val plan = JSONObject().put("id", id).put("favorite", false)
        val args = JSONArray().put(track).put(false)
        assertEquals(id to false, ReviewedQishuiLibrary.favoriteTarget(source, "setFavorite", args, plan))
        assertEquals(id to null, ReviewedQishuiLibrary.favoriteTarget(source, "isFavorite", JSONArray().put(track), null))
        for (bad in listOf(JSONObject(plan.toString()).put("id", "24"), JSONObject(plan.toString()).put("favorite", true),
            JSONObject(plan.toString()).put("favorite", "false"), JSONObject(plan.toString()).put("owner", "24"),
            JSONObject(plan.toString()).put("payload", "{}"))) {
            assertThrows(IllegalArgumentException::class.java) { ReviewedQishuiLibrary.favoriteTarget(source, "setFavorite", args, bad) }
        }
        assertThrows(IllegalArgumentException::class.java) { ReviewedQishuiLibrary.favoriteTarget("plugin:other", "setFavorite", args, plan) }
        val (path, body) = LegacyCarAdapter.fixedFavorite(id, false)
        assertEquals("/media/cancel/collect/", path)
        assertEquals(1, body.length())
        assertEquals(id, body.getJSONArray("media").getJSONObject(0).getString("id"))
        assertFalse(ReviewedQishuiMedia.acceptsTicket("selected-pc", "car-test", "42", 200, 100))
    }

    @Test fun anonymousCarLyricReadsOnlyTheOriginallyInvokedTrack() {
        val args = JSONArray().put(JSONObject().put("source", source).put("id", id))
        assertEquals(id, ReviewedQishuiLyrics.trackId(args, source))
        assertThrows(IllegalArgumentException::class.java) { ReviewedQishuiLyrics.trackId(args, "plugin:other") }
        assertThrows(IllegalArgumentException::class.java) { ReviewedQishuiLyrics.trackId(args.put(id), source) }
    }

    @Test fun unknownResultInvalidatesExistingCacheWithoutSendingAgain() {
        runBlocking {
            val state = QishuiFavoriteState()
            val old = state.readEpoch()
            var dispatches = 0
            val result = runCatching {
                state.write({ true }) {
                    assertFalse(state.isCurrent(old))
                    assertFalse(state.isCurrent(state.readEpoch()))
                    dispatches++
                    throw IOException("response lost")
                }
            }
            assertTrue(result.exceptionOrNull() is IOException)
            assertEquals(1, dispatches)
            assertFalse(state.isCurrent(old))
            val refreshed = state.readEpoch()
            assertTrue(state.isCurrent(refreshed))
            assertTrue(runCatching { state.write({ false }) { dispatches++ } }.isFailure)
            assertEquals(1, dispatches)
            assertTrue(state.isCurrent(refreshed))
            var current = true
            assertTrue(runCatching { state.write({ current }) { dispatches++; current = false } }.isFailure)
            assertEquals(2, dispatches)
            assertFalse(state.isCurrent(refreshed))
        }
    }

    @Test fun unconfirmedWriteDoesNotCountAsSuccess() {
        QishuiFavoriteState.requireWriteAcknowledgement(JSONObject().put("err_no", 0), null)
        assertThrows(IOException::class.java) { QishuiFavoriteState.requireWriteAcknowledgement(JSONObject(), null) }
        assertThrows(IOException::class.java) {
            QishuiFavoriteState.requireWriteAcknowledgement(JSONObject().put("err_no", 0), JSONObject().put("error_code", 2))
        }
    }

    @Test fun missingOrCyclicPagesAreNotACompleteFavoriteList() {
        fun more(cursor: String) = JSONObject().put("has_more", true).put("next_cursor", cursor)
        val pages = QishuiFavoriteState.CursorWindow()
        assertEquals("one", pages.advance(more("one"), 1))
        assertEquals("two", pages.advance(more("two"), 1))
        assertThrows(IOException::class.java) { pages.advance(more("one"), 1) }
        assertThrows(IOException::class.java) { pages.advance(more(""), 1) }
        assertThrows(IOException::class.java) { pages.advance(JSONObject(), 1) }
        assertThrows(IOException::class.java) { QishuiFavoriteState.rows(JSONObject(), "rows", "items") }
        assertThrows(IOException::class.java) { pages.advance(more("three"), 0) }
        assertNull(pages.advance(JSONObject().put("has_more", false), 0))
    }
}
