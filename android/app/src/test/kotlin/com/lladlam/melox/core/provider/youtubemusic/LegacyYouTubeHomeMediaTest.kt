package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicHomeFeed
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.AlbumItem
import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.ArtistItem
import com.metrolist.innertube.models.PlaylistItem
import com.metrolist.innertube.models.SongItem
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

class LegacyYouTubeHomeMediaTest {
    private fun id(value: String) = MusicResourceId(MusicSource.YouTubeMusic, value)
    private fun playlist(value: String) = MusicPlaylistSummary(id(value), value)
    private fun track(value: String) = MusicTrack(id(value), value, emptyList())
    private fun batch(cursor: String?, playlists: List<MusicPlaylistSummary> = emptyList(),
        tracks: List<MusicTrack> = emptyList(),
    ) = YouTubeHomeMediaPage(playlists, tracks, cursor)

    @Test fun nativeRowsProjectTheOldCollectionAndSongIdentities() {
        val liked = PlaylistItem(LIKED_SONGS_PLAYLIST_ID, "Liked", Artist("Owner", null),
            "12 songs", "liked.jpg", null, null, null, isEditable = true)
        val album = AlbumItem("MPREfixture", "PLfixture", title = "Album",
            artists = listOf(Artist("A", "UCa"), Artist("B", null)), thumbnail = "album.jpg")
        val song = SongItem("fixtureSong", "Song", listOf(Artist("A", "UCa")),
            album = Album("Album", "MPREfixture"), duration = 61, thumbnail = "song.jpg", setVideoId = "member")
        val ignored = ArtistItem("UCa", "A", "artist.jpg", shuffleEndpoint = null, radioEndpoint = null)
        val result = projectYouTubeHomeMedia(sequenceOf(ignored, liked, song, album), "opaque")
        assertEquals("opaque", result.continuation)
        assertEquals(listOf(id("LM"), id("PLfixture")), result.playlists.map { it.id })
        assertFalse(result.playlists[0].isEditable!!)
        assertEquals(12, result.playlists[0].trackCount)
        assertEquals("Owner", result.playlists[0].creatorName)
        assertEquals("A, B", result.playlists[1].creatorName)
        assertEquals("album.jpg", result.playlists[1].artworkUrl)
        val projected = result.tracks.single()
        assertEquals(id("fixtureSong"), projected.id)
        assertEquals(id("MPREfixture"), projected.album?.id)
        assertEquals(id("UCa"), projected.artists.single().id)
        assertEquals(61_000L, projected.durationMs)
        assertEquals(ProviderTrackMetadata.YouTube(videoId = "fixtureSong", setVideoId = "member"), projected.providerMetadata)
    }

    @Test fun orderedFirstWinsUntilBothDistinctShelfLimitsAreSatisfied() = runBlocking {
        val calls = mutableListOf<String?>()
        val firstPlaylist = playlist("same")
        val firstTrack = track("same")
        val reader = LegacyYouTubeHomeMedia({ calls += "prepare" }) { cursor ->
            calls += cursor
            Result.success(when (cursor) {
                null -> batch("page2", listOf(firstPlaylist, firstPlaylist.copy(title = "repeat")), listOf(firstTrack))
                "page2" -> batch("page3", listOf(playlist("P2"), firstPlaylist.copy(title = "later")), listOf(firstTrack.copy(title = "later")))
                "page3" -> batch("unrequested", tracks = listOf(track("S2"), track("S3")))
                else -> error("unexpected read $cursor")
            })
        }
        val actual = readYouTubeHomeShelves(2, 2, 0, { null }, { reader.read(2, 2) }) {
            error("chart not requested")
        }
        assertEquals(MusicHomeFeed(listOf(firstPlaylist, playlist("P2")), listOf(firstTrack, track("S2"))), actual)
        assertEquals(listOf("prepare", null, "page2", "page3"), calls)
    }

    @Test fun repeatedTokensAndEightContinuationBudgetKeepTheFirstCollectedRows() = runBlocking {
        val seen = mutableListOf<String?>()
        val initial = playlist("P")
        val repeated = LegacyYouTubeHomeMedia({}) { cursor ->
            seen += cursor
            Result.success(if (cursor == null) batch("repeat", listOf(initial)) else batch("repeat"))
        }
        assertEquals(listOf(initial), repeated.read(5, 0).recommendedPlaylists)
        assertEquals(listOf(null, "repeat"), seen)

        seen.clear()
        val capped = LegacyYouTubeHomeMedia({}) { cursor ->
            seen += cursor
            val next = (cursor?.toInt() ?: 0) + 1
            Result.success(batch(next.toString()))
        }
        assertEquals(MusicHomeFeed(), capped.read(1, 1))
        assertEquals(listOf(null) + (1..8).map(Int::toString), seen)
    }

    @Test fun firstFailurePropagatesButContinuationFailureKeepsPartialResult() = runBlocking {
        val offline = IOException("fixture failure")
        val first = LegacyYouTubeHomeMedia({}) { Result.failure(offline) }
        assertSame(offline, runCatching { first.read(2, 0) }.exceptionOrNull())
        val calls = mutableListOf<String?>()
        val initial = playlist("P")
        val later = LegacyYouTubeHomeMedia({}) { cursor ->
            calls += cursor
            if (cursor == null) Result.success(batch("tail", listOf(initial))) else Result.failure(offline)
        }
        assertEquals(listOf(initial), later.read(2, 0).recommendedPlaylists)
        assertEquals(listOf(null, "tail"), calls)
    }

    @Test fun cancellationFromEitherReadIsNotTreatedAsPartialSuccess() = runBlocking {
        val cancel = CancellationException("fixture cancelled")
        for (cancelInitial in listOf(true, false)) {
            val calls = mutableListOf<String?>()
            val reader = LegacyYouTubeHomeMedia({}) { cursor ->
                calls += cursor
                if (cancelInitial || cursor != null) Result.failure(cancel)
                else Result.success(batch("tail", listOf(playlist("P"))))
            }
            assertSame(cancel, runCatching { reader.read(2, 0) }.exceptionOrNull())
            assertEquals(if (cancelInitial) listOf(null) else listOf(null, "tail"), calls)
        }
    }
}
