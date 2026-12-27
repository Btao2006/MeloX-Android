package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistMigrationTest {
    private val original = MusicTrack(
        MusicResourceId(MusicSource.Netease, "1"), "Track",
        listOf(MusicArtistRef(name = "Artist")), durationMs = 180_000, isrc = "ISRC1",
    )
    private val candidate = original.copy(id = MusicResourceId(MusicSource.Spotify, "2"))

    @Test
    fun exactIsrcWinsOverSimilarMetadata() {
        val metadataMatch = candidate.copy(isrc = null)
        val isrcMatch = candidate.copy(title = "Translated title")
        assertEquals(isrcMatch, migrationMatch(original, listOf(metadataMatch, isrcMatch)))
    }

    @Test
    fun skipsLengthMismatchAndDifferentArtistOrIsrc() {
        assertNull(migrationMatch(original, listOf(
            candidate.copy(isrc = null, durationMs = 210_000),
            candidate.copy(isrc = null, artists = listOf(MusicArtistRef(name = "Cover Artist"))),
            candidate.copy(isrc = "ISRC2"),
        )))
    }
}
