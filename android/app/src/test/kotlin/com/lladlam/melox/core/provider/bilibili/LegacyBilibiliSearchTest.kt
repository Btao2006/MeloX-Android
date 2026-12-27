package com.lladlam.melox.core.provider.bilibili

import com.lladlam.melox.core.music.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LegacyBilibiliSearchTest {
    @Test fun preservesWindowOffsetsAndLegacyPlaybackIdentity() = runBlocking {
        val calls = mutableListOf<Pair<Int, Int>>()
        val result = requireNotNull(LegacyBilibiliSearch.loadPage(2, 20) { page, size ->
            calls += page to size
            val cid = page.toLong()
            val track = MusicTrack(MusicResourceId(LegacyBilibiliSearch.binding.source, "BV1234567890:$cid"), "Video", emptyList())
            MusicPage(listOf(track), page, size, hasMore = page < 7)
        })
        assertEquals(listOf(5 to 5, 6 to 5, 7 to 5), calls)
        assertFalse(result.hasMore)
        assertEquals(2, result.page)
        assertEquals(20, result.pageSize)
        assertEquals(MusicResourceId(MusicSource.Bilibili, "BV1234567890:7"), result.items.last().id)
        assertEquals(ProviderTrackMetadata.Bilibili("BV1234567890", 7), result.items.last().providerMetadata)
    }

    @Test fun unsupportedAndEntirelyFilteredWindowsFallBack() = runBlocking {
        assertNull(LegacyBilibiliSearch.loadPage(1, 49) { _, _ -> error("Unexpected plugin call") })
        assertNull(LegacyBilibiliSearch.loadPage(2, 10) { page, size -> MusicPage(emptyList(), page, size, hasMore = true) })
    }

    @Test fun mapsFolderAndSeasonIdsWithoutChangingPaginationOrEnablingEdits() {
        val source = LegacyBilibiliSearch.library.source
        val folders = listOf("7", "season:9:8").map { MusicPlaylistSummary(MusicResourceId(source, it), "Folder") }
        val page = MusicPage(folders, 2, 2, hasMore = true)
        val result = LegacyBilibiliSearch.legacyFolders(page)
        assertEquals(folders.map { MusicResourceId(MusicSource.Bilibili, it.id.value) }, result.items.map { it.id })
        assertTrue(result.items.all { it.isEditable == false })
        assertEquals(page.copy(items = result.items), result)
    }


    @Test fun folderDetailKeepsVideoOffsetsAndEveryReturnedPart() = runBlocking {
        val source = LegacyBilibiliSearch.library.source
        val folder = MusicPlaylistSummary(MusicResourceId(MusicSource.Bilibili, "season:9:8"), "Folder")
        val calls = mutableListOf<Int>()
        val detail = requireNotNull(LegacyBilibiliSearch.loadFolderDetail(folder, 2, 20) { page ->
            calls += page
            val tracks = (1..21).map { part ->
                MusicTrack(MusicResourceId(source, "BV1234567890:${page * 100 + part}"), "Part", emptyList())
            }
            MusicPlaylistDetail(folder.copy(id = MusicResourceId(source, folder.id.value)), tracks, hasMore = page < 6)
        })
        assertEquals(listOf(5, 6), calls)
        assertEquals(folder.id, detail.summary.id)
        assertEquals(42, detail.tracks.size)
        assertEquals(MusicResourceId(MusicSource.Bilibili, "BV1234567890:621"), detail.tracks.last().id)
        assertEquals(false, detail.hasMore)
        assertNull(detail.total)
        assertTrue(detail.preservesRepeatedTracks)
    }

    @Test fun folderDetailRejectsConflictingVideoCountsWithinTheRequestedWindow() = runBlocking {
        val folder = MusicPlaylistSummary(MusicResourceId(MusicSource.Bilibili, "7"), "Folder")
        val pluginId = MusicResourceId(LegacyBilibiliSearch.library.source, "7")
        val result = runCatching {
            LegacyBilibiliSearch.loadFolderDetail(folder, 1, 20) { wire ->
                MusicPlaylistDetail(folder.copy(id = pluginId, trackCount = 50 + wire), emptyList(), hasMore = true)
            }
        }
        assertEquals("CONFLICT", result.exceptionOrNull()?.message)
    }

}
