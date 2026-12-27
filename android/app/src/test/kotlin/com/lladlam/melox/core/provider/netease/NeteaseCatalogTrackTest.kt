package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.model.TrackAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class NeteaseCatalogTrackTest {
    private val source = requireNotNull(SourceId.parse("plugin:org.melox.netease"))
    private val ids = Regex("[1-9][0-9]{0,18}")
    private fun pluginId(id: String) = MusicResourceId(source, id)
    private fun legacyId(id: String) = MusicResourceId(MusicSource.Netease, id)
    private val track = MusicTrack(pluginId("43"), "song", listOf(
        MusicArtistRef(pluginId("42"), "A / B"), MusicArtistRef(pluginId("41"), "guest"),
    ), album = MusicAlbumRef(pluginId("40"), "album", "cover"),
        availability = TrackAvailability.RegionRestricted, isrc = "GBABC2400001",
        persistenceExtras = "foreign", albumTrackId = "foreign-slot")

    @Test fun preservesEveryCatalogReferenceAndDoesNotPromoteRestrictedTracks() {
        val result = legacyNeteaseCatalogTrack(track, source, ids::matches)
        assertEquals(legacyId("43"), result.id)
        assertEquals(ProviderTrackMetadata.Netease(43), result.providerMetadata)
        assertEquals(listOf(MusicArtistRef(legacyId("42"), "A / B"), MusicArtistRef(legacyId("41"), "guest")), result.artists)
        assertEquals(MusicAlbumRef(legacyId("40"), "album", "cover"), result.album)
        assertEquals(TrackAvailability.RegionRestricted, result.availability)
        assertEquals(track.isrc, result.isrc)
        assertNull(result.persistenceExtras)
        assertNull(result.albumTrackId)
    }

    @Test fun rejectsForeignOrOverflowingReferencesEvenOnASecondaryArtist() {
        for (invalid in listOf(legacyId("12"), pluginId("9223372036854775808"))) {
            val invalidTrack = track.copy(artists = track.artists + MusicArtistRef(invalid, "bad"))
            assertThrows(IllegalArgumentException::class.java) { legacyNeteaseCatalogTrack(invalidTrack, source, ids::matches) }
        }
    }
}
