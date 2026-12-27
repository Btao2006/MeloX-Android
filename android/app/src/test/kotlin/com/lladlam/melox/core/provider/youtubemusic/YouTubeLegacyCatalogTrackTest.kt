package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.model.TrackAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLegacyCatalogTrackTest {
    private val plugin = requireNotNull(SourceId.parse("plugin:org.melox.youtube-music"))
    private val video = Regex("[A-Za-z0-9_-]{11}")
    private val row = MusicTrack(MusicResourceId(plugin, "abcdefghijk"), "song", emptyList())

    @Test fun unknownAndRestrictedStatesAreNeverAdvertisedAsPlayable() {
        for (state in TrackAvailability.entries) {
            val mapped = legacyYouTubeCatalogTrack(row.copy(availability = state), plugin, video::matches)
            assertEquals(state, mapped.availability)
            assertNull(mapped.bestQuality)
            assertNull(mapped.bestBitrate)
            assertEquals(MusicResourceId(MusicSource.YouTubeMusic, "abcdefghijk"), mapped.id)
            assertEquals(ProviderTrackMetadata.YouTube("abcdefghijk"), mapped.providerMetadata)
        }
    }

    @Test fun reportsOnlyTheTierAndBitrateActuallyReturnedByTheCatalog() {
        val mapped = legacyYouTubeCatalogTrack(
            row.copy(bestQuality = AudioQualityTier.Standard, bestBitrate = 128000), plugin, video::matches)
        assertEquals(AudioQualityTier.Standard, mapped.bestQuality)
        assertEquals(128000, mapped.bestBitrate)
    }
}
