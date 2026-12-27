package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.plugin.*
import org.junit.Assert.*
import org.junit.Test

class NeteaseChartPlaylistsTest {
    private val source = requireNotNull(SourceId.parse("plugin:org.melox.netease"))
    private fun item(value: String, title: String): RankingSnapshotItem {
        val id = MusicResourceId(source, value)
        return RankingSnapshotItem(MusicRankingSummary(id, title),
            MusicPlaylistSummary(id, title, artworkUrl = "opaque-art", creatorName = "发布者",
                creatorId = "9223372036854775807", trackCount = 12, playCount = 42L,
                description = "说明", collectionType = 5, isSubscribed = false))
    }

    @Test fun preservesDuplicateEntriesAndFullPlaylistMetadataWithoutOrdinaryRankingFallback() {
        val two = listOf(item("93", "A"), item("93", "also A"))
        val rows = completeNeteaseChartPlaylists(RankingSnapshotDecode.Complete(two), source)
        assertEquals(listOf("A", "also A"), rows.map { it.name })
        assertEquals(listOf(93L, 93L), rows.map { it.id })
        with(rows.first()) {
            assertEquals("opaque-art", coverUrl)
            assertEquals("发布者", creatorName)
            assertEquals(Long.MAX_VALUE, creatorUserId)
            assertEquals(42L, playCount)
            assertEquals(12, trackCount)
            assertEquals(5, specialType)
            assertEquals(false, subscribed)
        }
    }

    @Test fun distinguishesNoChartsFromUnavailableMalformedOrUnprojected() {
        assertTrue(completeNeteaseChartPlaylists(RankingSnapshotDecode.Complete(emptyList()), source).isEmpty())
        for (bad in listOf(RankingSnapshotDecode.Invalid, RankingSnapshotDecode.Absent,
                RankingSnapshotDecode.Complete(listOf(item("93","A").copy(playlist = null))),
                RankingSnapshotDecode.Complete(listOf(item("03","A"))))) {
            assertTrue(runCatching { completeNeteaseChartPlaylists(bad, source) }.isFailure)
        }
    }
}
