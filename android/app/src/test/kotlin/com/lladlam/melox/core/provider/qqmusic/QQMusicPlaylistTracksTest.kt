package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QQMusicPlaylistTracksTest {
    private fun track(json: String) = QQMusicPlaylistTracks.parse(JSONObject(json))

    @Test fun existingFlatAndNestedIdsPointAtSameLegacyTrackWithoutMergingOccurrences() {
        val tracks = listOf("""{"mid":"abc123"}""", """{"mid":{"song":"abc123"},"songmid":"abc123"}""",
            """{"songMid":"abc123"}""").map { requireNotNull(track(it)) }
        assertEquals(List(3) { MusicResourceId(MusicSource.QQMusic, "abc123") }, tracks.map { it.id })
    }

    @Test fun fileAndNumericIdentitiesStaySeparateFromTheSongIdentity() {
        val row = requireNotNull(track("""{"mid":{"song":"abc123"},"file":{"media_mid":"file456"},"id":17}"""))
        assertEquals(ProviderTrackMetadata.QQMusic("abc123", "file456", 17L), row.providerMetadata)
        assertNull(track("""{"mid":{"other":"file456"},"id":17}"""))
        assertNull(track("""{"mid":null}"""))
    }

    @Test fun contradictorySongAliasesAreNotPublishedAsOneTrack() {
        assertThrows(IllegalArgumentException::class.java) {
            track("""{"mid":{"song":"abc123"},"songmid":"other"}""")
        }
    }
}
