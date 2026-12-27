package com.lladlam.melox.core.provider.kuwo

import com.lladlam.melox.core.music.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class KuwoLinkedPlaylistDetailTest {
    private val plugin = requireNotNull(SourceId.parse("plugin:org.melox.kuwo"))
    private val legacy = MusicPlaylistSummary(MusicResourceId(MusicSource.Kuwo, "original"), "Old title",
        description = "Keep if unavailable", creatorName = "Existing creator")
    private val target = legacy.copy(id = MusicResourceId(plugin, legacy.id.value))
    private val detail = target.copy(title = "Current title", description = null, artworkUrl = "https://example.com/album.png")
    private val tracks = (0 until 260).map {
        // A repeated track straddles a wire boundary.
        val id = if (it in 198..202) "7" else (it + 20).toString()
        MusicTrack(MusicResourceId(plugin, id), "Song $id", emptyList())
    }

    @Test fun windowsPreserveDuplicatePositionsAndLegacySummaryIdentity() = runBlocking {
        val result = readKuwoLinkedPlaylistDetail(legacy, target, 2, 101) { wire, size ->
            val start = (wire - 1) * size
            MusicPlaylistDetail(detail, tracks.drop(start).take(size), tracks.size.toLong(), start + size < tracks.size)
        }
        assertEquals(tracks.subList(101, 202), result.tracks)
        assertEquals(4, result.tracks.count { it.id.value == "7" })
        assertEquals(legacy.id, result.summary.id)
        assertEquals(legacy.description, result.summary.description)
        assertEquals(detail.title, result.summary.title)
        assertEquals(detail.artworkUrl, result.summary.artworkUrl)
        assertTrue(result.hasMore == true)
        assertTrue(result.preservesRepeatedTracks)
    }

    @Test fun rejectsAnEarlyTerminalPageWithKnownTotal() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                readKuwoLinkedPlaylistDetail(legacy, target, 1, 101) { _, _ ->
                    MusicPlaylistDetail(detail, tracks.take(33), 260, false)
                }
            }
        }
    }

    @Test fun pagesPastTheEndAreEmptyButNotInvalid() = runBlocking {
        val result = readKuwoLinkedPlaylistDetail(legacy, target, 4, 101) { _, _ ->
            MusicPlaylistDetail(detail, emptyList(), 260, false)
        }
        assertTrue(result.tracks.isEmpty())
        assertEquals(260L, result.total)
        assertEquals(false, result.hasMore)
    }
}
