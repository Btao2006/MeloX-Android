package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.TrackAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTrackMatcherTest {
    private fun track(
        source: MusicSource,
        title: String = "A Song",
        artist: String = "The Artist",
        duration: Long? = 200_000L,
        availability: TrackAvailability = TrackAvailability.Playable,
    ) = MusicTrack(
        MusicResourceId(source, "$source-$title-$artist"),
        title,
        listOf(MusicArtistRef(name = artist)),
        durationMs = duration,
        availability = availability,
    )

    private fun rank(source: MusicTrack, candidates: List<MusicTrack>) =
        PlaybackTrackMatcher.rank(source, candidates, excludedSource = MusicSource.Spotify)

    private fun score(source: MusicTrack, candidate: MusicTrack) =
        PlaybackTrackMatcher.score(source, candidate, excludedSource = MusicSource.Spotify)

    @Test
    fun exactPlayableMatchScoresAndWins() {
        val source = track(MusicSource.Spotify)
        val exact = track(MusicSource.QQMusic)
        val close = track(MusicSource.Netease, duration = 201_500L)
        val ranked = rank(source, listOf(close, exact))
        assertEquals(exact.id, ranked.first().candidate.id)
        assertTrue(ranked.first().score > ranked.last().score)
    }

    @Test
    fun exactMatchesUseAggregationSourcePriority() {
        val source = track(MusicSource.Spotify)
        val netease = track(MusicSource.Netease)
        val qqMusic = track(MusicSource.QQMusic)
        val ranked = rank(source, listOf(netease, qqMusic))
        assertEquals(qqMusic.id, ranked.first().candidate.id)
    }

    @Test fun rejectsWrongTitle() = assertNull(
        score(track(MusicSource.Spotify), track(MusicSource.Netease, title = "Another Song")),
    )

    @Test fun rejectsWrongArtist() = assertNull(
        score(track(MusicSource.Spotify), track(MusicSource.Netease, artist = "Wrong Artist")),
    )

    @Test
    fun rejectsCandidateThatOnlySharesAFeaturedArtist() {
        val source = track(MusicSource.Spotify).copy(
            artists = listOf(MusicArtistRef(name = "The Artist"), MusicArtistRef(name = "Guest")),
        )
        val candidate = track(MusicSource.Netease, artist = "Guest")
        assertNull(score(source, candidate))
    }

    @Test fun rejectsLargeDurationDifference() = assertNull(
        score(track(MusicSource.Spotify), track(MusicSource.Netease, duration = 210_000L)),
    )

    @Test fun excludesSpotifyToPreventRecursion() = assertTrue(
        rank(track(MusicSource.Spotify), listOf(track(MusicSource.Spotify))).isEmpty(),
    )

    @Test
    fun rankingRejectsLowConfidenceNearDurationBoundary() {
        val source = track(MusicSource.Spotify)
        val candidate = track(MusicSource.Netease, duration = 202_900L)
        assertTrue(rank(source, listOf(candidate)).isEmpty())
    }

    @Test
    fun rejectsMissingArtistsAndMissingCandidateDurationWhenSourceIsTimed() {
        val source = track(MusicSource.Netease)
        val candidate = track(MusicSource.QQMusic)
        assertNull(score(source, candidate.copy(artists = emptyList())))
        assertNull(score(source.copy(artists = emptyList()), candidate))
        assertNull(score(source, candidate.copy(durationMs = null)))
        assertTrue(score(source.copy(durationMs = null), candidate.copy(durationMs = null)) != null)
    }

    @Test
    fun hostChoosesWhichBuiltInIdentityCannotBeRetried() {
        val source = track(MusicSource.Jellyfin)
        val qq = track(MusicSource.QQMusic)
        val spotify = track(MusicSource.Spotify)
        assertEquals(
            listOf(spotify.id),
            PlaybackTrackMatcher.rank(source, listOf(qq, spotify), excludedSource = MusicSource.QQMusic)
                .map { it.candidate.id },
        )
    }

    @Test
    fun excludesPreviewsAndPreservesOriginalOrderOfEqualScores() {
        val source = track(MusicSource.Netease)
        val preview = track(MusicSource.QQMusic, availability = TrackAvailability.PreviewOnly)
        val first = track(MusicSource.Local)
        val second = track(MusicSource.Jellyfin)
        assertEquals(listOf(first.id, second.id), rank(source, listOf(preview, first, second)).map { it.candidate.id })
    }

    @Test
    fun honorsRecordingCodesAlreadyStoredInMetadataWithoutDependingOnSpotifyImplementation() {
        val source = track(MusicSource.Spotify).copy(providerMetadata = ProviderTrackMetadata.Spotify("source", isrc = "ab123"))
        val match = track(MusicSource.Netease).copy(providerMetadata = ProviderTrackMetadata.Spotify("imported", isrc = "AB123"))
        val wrong = match.copy(providerMetadata = ProviderTrackMetadata.Spotify("imported", isrc = "X999"))
        assertTrue(score(source, match) != null)
        assertNull(score(source, wrong))
    }

    @Test fun genericIsrcCannotIntroduceOrOverrideHistoricalVeto() {
        val source = track(MusicSource.Spotify).copy(isrc = "generic-a",
            providerMetadata = ProviderTrackMetadata.Spotify("native", "ab123"))
        val plain = track(MusicSource.Netease).copy(isrc = "generic-b")
        assertTrue(score(source, plain) != null)
        assertTrue(score(source.copy(providerMetadata = ProviderTrackMetadata.Empty), plain) != null)
        val imported = plain.copy(isrc = "generic-a", providerMetadata = ProviderTrackMetadata.Spotify("old", "zz123"))
        assertNull(score(source, imported))
        // Historical blank evidence was distinct from absent evidence; do not normalize it away.
        assertNull(score(source, plain.copy(providerMetadata = ProviderTrackMetadata.Spotify("old", ""))))
        assertTrue(score(source, plain.copy(providerMetadata = ProviderTrackMetadata.Spotify("old", null))) != null)
    }
}
