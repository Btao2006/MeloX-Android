package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QishuiReadOnlyHttpTest {
    private val account = QishuiSession(sessionId = "fixture", userId = "A")
    private val playlist = MusicPlaylistSummary(MusicResourceId(MusicSource.Qishui, "123"), "Fixture")

    @Test fun pcPlaylistPreservesRepeatedTracksAndShortPagePositions() = runBlocking {
        val cursors = mutableListOf<String>()
        val api = QishuiApiClient({ account }, fixture { read ->
            assertEquals("/luna/playlist/detail", read.url.encodedPath)
            val payload = Buffer().also { read.body!!.writeTo(it) }
            val cursor = JSONObject(payload.readUtf8()).optString("cursor")
            cursors += cursor
            if (cursor == "") page(listOf("100", "100"), "page-2", true)
            else page(listOf("100"), "", false)
        })
        val first = api.playlist(playlist, 1, 25)
        val second = api.playlist(playlist, 2, 25)
        assertEquals(listOf("", "page-2"), cursors)
        assertEquals(List(3) { MusicResourceId(MusicSource.Qishui, "100") }, (first.tracks + second.tracks).map { it.id })
        assertEquals(3L, second.total)
        assertTrue(first.preservesRepeatedTracks)
        assertFalse(second.hasMore!!)
    }

    @Test fun oldAccountResponseCannotPublishAContinuationOnNewAccount() = runBlocking {
        var current = account
        var requests = 0
        val api = QishuiApiClient({ current }, fixture {
            requests++
            current = account.copy(userId = "B", sessionId = "fixture-B")
            page(listOf("100"), "do-not-reuse", true)
        })
        assertTrue(runCatching { api.playlist(playlist, 1, 25) }.exceptionOrNull() is IllegalStateException)
        assertTrue(runCatching { api.playlist(playlist, 2, 25) }.exceptionOrNull() is IllegalStateException)
        assertEquals(1, requests)
    }

    @Test fun anonymousHomeKeepsFirstMetadataInWireOrderBeforeApplyingLimit() = runBlocking {
        val body = requireNotNull(javaClass.getResource("/qishui_guest_home_grouped_fixture.json")).readText()
        var requests = 0
        val api = QishuiApiClient({ QishuiSession() }, fixture { request ->
            requests++
            assertEquals("/luna/discover/mix", request.url.encodedPath)
            assertEquals("POST", request.method)
            assertNull(request.header("Cookie"))
            val sent = Buffer().also { request.body!!.writeTo(it) }
            assertEquals(2, JSONObject(sent.readUtf8()).getInt("count"))
            body
        })

        val feed = api.home(2)
        assertEquals(1, requests)
        assertEquals(listOf("9223372036854775807", "205"), feed.recommendedPlaylists.map { it.id.value })
        assertTrue(feed.recommendedPlaylists.all { it.id.sourceId.builtIn == MusicSource.Qishui && it.isEditable == false })
        val original = feed.recommendedPlaylists.first()
        assertEquals("First metadata", original.title)
        assertEquals("Original description", original.description)
        assertEquals("https://p3.douyinpic.com/aweme/720x720/fixture-home.jpeg", original.artworkUrl)
        assertEquals(0, original.trackCount)
        assertEquals(7, feed.recommendedPlaylists[1].trackCount)
        assertTrue(feed.newSongs.isEmpty())
        assertTrue(feed.rankings.isEmpty())
    }

    @Test fun anonymousHomeTreatsAnEmptyRecommendationSetAsEmptyRatherThanASyntheticResult() = runBlocking {
        var requests = 0
        val api = QishuiApiClient({ QishuiSession() }, fixture {
            requests++
            """{"inner_block":[{},{"resources":[]}]}"""
        })
        val feed = api.home(8)
        assertEquals(1, requests)
        assertTrue(feed.recommendedPlaylists.isEmpty())
        assertTrue(feed.newSongs.isEmpty())
        assertTrue(feed.rankings.isEmpty())
    }

    private fun fixture(response: (Request) -> String) = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(response(request).toResponseBody()).build()
    }.build()

    private fun page(trackIds: List<String>, cursor: String, more: Boolean): String = JSONObject()
        .put("next_cursor", cursor).put("has_more", more)
        .put("media_resources", JSONArray(trackIds.map { JSONObject().put("id", it).put("name", "Fixture $it") }))
        .toString()
}
