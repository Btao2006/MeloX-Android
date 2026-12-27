package com.lladlam.melox.core.provider.bilibili

import com.lladlam.melox.core.music.model.*
import org.junit.Assert.*
import org.junit.Test

class BilibiliLegacyCatalogTrackTest {
    private val plugin = requireNotNull(SourceId.parse("plugin:org.melox.bilibili"))
    private fun part(value: String = "BV1234567890:7") =
        MusicTrack(MusicResourceId(plugin, value), "Fixture", emptyList())

    @Test fun aLegacyRowRetainsEachExplicitAvailabilityIncludingPreviewAndUnavailable() {
        for (status in TrackAvailability.entries) {
            val row = part().copy(availability = status)
            val result = BilibiliLegacyCatalogTrack.project(row, plugin)
            assertEquals(status, result.availability)
            assertEquals(MusicResourceId(MusicSource.Bilibili, row.id.value), result.id)
            assertEquals(ProviderTrackMetadata.Bilibili("BV1234567890", 7), result.providerMetadata)
        }
    }

    @Test fun reportedQualityIsNotReplacedAndMissingQualityStaysUnknown() {
        val row = part().copy(bestQuality = AudioQualityTier.Standard, bestBitrate = 96000)
        val reported = BilibiliLegacyCatalogTrack.project(row, plugin)
        assertEquals(AudioQualityTier.Standard, reported.bestQuality)
        assertEquals(96000, reported.bestBitrate)
        val unknown = BilibiliLegacyCatalogTrack.project(part(), plugin)
        assertNull(unknown.bestQuality)
        assertNull(unknown.bestBitrate)
    }

    @Test fun onlyAnExpectedPluginTrackAndCanonicalPartIdCanBecomeALegacyRecord() {
        assertThrows(IllegalArgumentException::class.java) {
            BilibiliLegacyCatalogTrack.project(part().copy(id = MusicResourceId(MusicSource.Local, "BV1234567890:7")), plugin)
        }
        for (bad in listOf("BV1234567890", "BV1234567890:0", "BV1234567890:07", "BVwrong:123")) {
            assertThrows(IllegalArgumentException::class.java) { BilibiliLegacyCatalogTrack.project(part(bad), plugin) }
        }
    }
}
