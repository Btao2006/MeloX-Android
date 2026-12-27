package com.lladlam.melox.core.music

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeLibrary
import com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeMutation
import com.lladlam.melox.core.provider.youtubemusic.YouTubeCursorPager
import com.lladlam.melox.core.provider.youtubemusic.YouTubeSessionStore
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class YouTubePrivatePlaylistMigrationTest {
    @Test fun transportFailureTextDoesNotExpireAChannelSession() {
        assertFalse(YouTubeSessionStore.isExplicitAuthFailure(java.io.IOException("timed out after 401 ms")))
        assertFalse(YouTubeSessionStore.isExplicitAuthFailure(IllegalStateException("channel 403 was not found in response")))
    }

    @Test fun workerSeesOnlyRowsAndOpaqueOperationSlots() {
        val original = JSONObject().put("summary", JSONObject().put("id", "PLfixture"))
            .put("memberIds", JSONArray(listOf("native-1", "native-2")))
        val worker = LegacyYouTubeLibrary.workerProjection("playlistDetail", original) as JSONObject
        assertFalse(worker.has("memberIds"))
        assertEquals("native-1", original.getJSONArray("memberIds").getString(0))
        val input = JSONObject().put("action", "move").put("playlist", "PLfixture")
            .put("member", "native-1").put("successor", "native-2")
        val projected = LegacyYouTubeMutation.projectedIntent(input)
        assertFalse(projected.toString().contains("native-"))
        projected.remove("action")
        val plan = JSONObject().put("operation", "move").put("payload", projected.toString())
        assertEquals("native-2", LegacyYouTubeMutation.validatedIntent(input, plan).getString("successor"))
        projected.put("member", "native-foreign")
        assertTrue(runCatching { LegacyYouTubeMutation.validatedIntent(input, plan.put("payload", projected.toString())) }.isFailure)
    }

    @Test fun legacySubpageRetainsOriginalPlaylistAndDuplicateMembership() = runBlocking {
        val legacy = MusicPlaylistSummary(MusicResourceId(MusicSource.YouTubeMusic, "VLPLfixture"), "Saved")
        val target = legacy.copy(id = LegacyYouTubeLibrary.pluginId(legacy.id), isEditable = true)
        val duplicate = MusicTrack(MusicResourceId(target.id.sourceId, "abcdefghijk"), "Song", emptyList())
        val asked = mutableListOf<Int>()
        val migrated = LegacyYouTubeLibrary.detailWindow(legacy, target, 2, 41) { p, size ->
            asked += p
            val rows = minOf(size, (82 - (p - 1) * size).coerceAtLeast(0))
            MusicPlaylistDetail(target, List(rows) { duplicate }, 82L, p * size < 82,
                memberIds = List(rows) { "member-${(p - 1) * size + it}" })
        }
        assertEquals(listOf(2, 3), asked)
        assertEquals(legacy.id, migrated.summary.id)
        assertEquals(41, migrated.tracks.size)
        assertEquals(1, migrated.tracks.map { it.id }.distinct().size)
        assertEquals("member-41", (migrated.tracks.first().providerMetadata as ProviderTrackMetadata.YouTube).setVideoId)
        assertEquals("member-81", (migrated.tracks.last().providerMetadata as ProviderTrackMetadata.YouTube).setVideoId)
        assertEquals(false, migrated.hasMore)
    }

    @Test fun missingMemberIdentityDoesNotDeduplicateAndRepeatedCursorIsNotComplete() = runBlocking {
        val pager = YouTubeCursorPager<String>(strictContinuation = true) { null }
        val first: suspend () -> YouTubeCursorPager.Batch<String> = { YouTubeCursorPager.Batch(listOf("same", "same"), "cursor") }
        val next: suspend (String) -> YouTubeCursorPager.Batch<String> = { YouTubeCursorPager.Batch(emptyList(), "cursor") }
        val page = pager.page("channel", 1, 2, first, next)
        assertEquals(listOf("same", "same"), page.items)
        assertTrue(runCatching { pager.page("channel", 2, 2, first, next) }.isFailure)
    }
}
