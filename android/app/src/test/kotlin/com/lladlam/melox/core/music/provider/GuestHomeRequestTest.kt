package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GuestHomeRequestTest {
    private val plugin = requireNotNull(SourceId.parse("plugin:org.melox.qqmusic"))
    private val legacy = SourceId.fromBuiltIn(MusicSource.QQMusic)
    private val native = feed(legacy, "native")
    private val reviewed = feed(plugin, "new")

    private fun feed(source: SourceId, prefix: String) = MusicHomeFeed(
        recommendedPlaylists = listOf(MusicPlaylistSummary(MusicResourceId(source, "${prefix}1"), "$prefix playlist")),
        newSongs = listOf(MusicTrack(MusicResourceId(source, "${prefix}2"), "$prefix song", emptyList())),
        rankings = listOf(MusicRankingSummary(MusicResourceId(source, "${prefix}3"), "$prefix ranking")),
    )

    @Test fun completeReviewedSectionsAreProjectedAndKeepTheRequestedWindowWithoutReadingNative() = runBlocking {
        val request = GuestHomeRequest(12, 9, 5)
        val projected = feed(legacy, "new")
        val selected = request.select(reviewed = { limits ->
            assertEquals(request, limits)
            limits.projectReviewed(reviewed, true) {
                assertSame(reviewed, it)
                projected
            }
        }, native = { error("Native must not be used when every requested section is present") })
        assertSame(projected, selected)
    }

    @Test fun aMissingRequestedSectionDiscardsAllReviewedRowsWithoutProjectionOrMixing() = runBlocking {
        val request = GuestHomeRequest(2, 3, 4)
        for (partial in listOf(reviewed.copy(recommendedPlaylists = emptyList()),
            reviewed.copy(newSongs = emptyList()), reviewed.copy(rankings = emptyList()))) {
            var fallbacks = 0
            val selected = request.select(reviewed = {
                it.projectReviewed(partial, true) { error("Partial feed must never be projected") }
            }, native = {
                assertEquals(request, it)
                fallbacks++
                native
            })
            assertSame(native, selected)
            assertEquals(1, fallbacks)
        }
    }

    @Test fun zeroLimitsDoNotDemandRowsAndOtherRoutesRetainPermissiveBehavior() = runBlocking {
        val charts = reviewed.copy(recommendedPlaylists = emptyList(), newSongs = emptyList())
        assertSame(charts, GuestHomeRequest(0, 0, 7).projectReviewed(charts, true) { it })
        assertSame(charts, GuestHomeRequest(6, 4, 7).projectReviewed(charts, false) { it })
        val empty = MusicHomeFeed()
        assertSame(empty, GuestHomeRequest(0, 0, 0).select(
            reviewed = { it.projectReviewed(empty, true) { result -> result } },
            native = { error("No requested sections were missing") },
        ))
    }

    @Test fun reviewedFailuresPropagateWithoutReadingNative() {
        val request = GuestHomeRequest(1, 1, 1)
        val cancelled = CancellationException("fixture cancelled")
        val limited = IllegalStateException("RATE_LIMITED")
        for (failure in listOf(cancelled, limited)) {
            val observed = assertThrows(failure.javaClass) {
                runBlocking { request.select(reviewed = { throw failure }, native = { error("Unexpected fallback") }) }
            }
            assertSame(failure, observed)
        }
    }
}
