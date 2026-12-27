package com.lladlam.melox.core.music

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LinkedPluginLibrary
import com.lladlam.melox.core.provider.qqmusic.LegacyQQMusicCatalog
import com.lladlam.melox.core.music.provider.LinkedLibrarySources
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LinkedPrivatePlaylistWindowTest {
    private val plugin = requireNotNull(SourceId.parse("plugin:org.melox.qqmusic"))
    private val legacy = MusicPlaylistSummary(MusicResourceId(MusicSource.QQMusic, "7"), "Saved")
    private val target = legacy.copy(id = MusicResourceId(plugin, "7"))

    @Test fun onlyRegisteredSourcesMayReframeLinkedTracksAndOnlyQqCarriesWriteProof() {
        val all=LinkedLibrarySources.all
        assertEquals(setOf(MusicSource.QQMusic,MusicSource.Kuwo,MusicSource.Kugou,MusicSource.KugouLite),all.map{it.source}.toSet())
        assertEquals(listOf(MusicSource.QQMusic),all.filter{it.memberProof!=null}.map{it.source})
        assertEquals(setOf(MusicSource.Kugou,MusicSource.KugouLite),all.filter{it.requirePrivateScope}.map{it.source}.toSet())
        assertEquals(listOf(MusicSource.Kuwo),all.filter{it.allowUnavailableLeaseFallback}.map{it.source})
        for(src in listOf(MusicSource.Kugou,MusicSource.KugouLite)) {
            val pol=requireNotNull(LinkedLibrarySources[src])
            val hash="a".repeat(32)
            val base=MusicTrack(MusicResourceId(pol.binding.source,hash),"Track",listOf(MusicArtistRef(name="Artist")),albumTrackId="75")
            val mapped=pol.track(base)
            assertEquals(MusicResourceId(src,hash),mapped.id)
            assertEquals(ProviderTrackMetadata.Kugou(hash,75L,null),mapped.providerMetadata)
            assertNull(mapped.albumTrackId)
            assertThrows(IllegalArgumentException::class.java){pol.track(base.copy(id=MusicResourceId(pol.binding.source,"bad")))}
        }
    }

    @Test fun oddPageSizesKeepOffsetsDuplicateTracksAndMediaMid() = runBlocking {
        val requested = mutableListOf<Int>()
        val source = (0..65).map { index ->
            MusicTrack(MusicResourceId(plugin, if (index in 31..32) "Duplicate" else "track$index"), "Song $index",
                listOf(MusicArtistRef(name = "Artist")), albumTrackId = "media$index")
        }
        val detail = LinkedPluginLibrary.detailWindow(legacy, target, 2, 31, 30) { page, width ->
            requested.add(page)
            MusicPlaylistDetail(target, source.drop((page - 1) * width).take(width), source.size.toLong(),
                hasMore = page * width < source.size)
        }
        assertEquals(listOf(2, 3), requested)
        assertEquals("Song 31", detail.tracks.first().title)
        assertEquals("Song 61", detail.tracks.last().title)
        assertEquals(legacy.id, detail.summary.id)
        assertEquals(2, detail.tracks.count { it.id.value == "Duplicate" })
        assertTrue(detail.preservesRepeatedTracks)
        assertEquals(true, detail.hasMore)
        val mapped = LegacyQQMusicCatalog.legacyTrack(detail.tracks.first())
        assertEquals(MusicResourceId(MusicSource.QQMusic, "Duplicate"), mapped.id)
        assertEquals("media31", (mapped.providerMetadata as ProviderTrackMetadata.QQMusic).mediaMid)
    }

    @Test fun anotherPlaylistOrSparseContinuationCannotShiftTheWindow() = runBlocking {
        val foreign = target.copy(id = MusicResourceId(plugin, "8"))
        assertTrue(runCatching { LinkedPluginLibrary.detailWindow(legacy, target, 1, 31, 30) { _, _ ->
            MusicPlaylistDetail(foreign, emptyList(), 0, false)
        } }.isFailure)
        assertTrue(runCatching { LinkedPluginLibrary.detailWindow(legacy, target, 1, 31, 30) { _, _ ->
            MusicPlaylistDetail(target, emptyList(), 100, true)
        } }.isFailure)
    }

    @Test fun joinedQqWindowKeepsOnlyMemberProofsFromOneOrderedSnapshot() = runBlocking {
        val source = (0..65).map { index ->
            MusicTrack(MusicResourceId(plugin, "track$index"), "Song $index", listOf(MusicArtistRef(name = "Artist")))
        }
        fun token(index: Int, hash: Char) = "q1.$index.${hash.toString().repeat(64)}.${"c".repeat(64)}"
        suspend fun fetch(mixed: Boolean) = LinkedPluginLibrary.detailWindow(legacy, target, 2, 31, 30) { page, width ->
            val offset = (page - 1) * width
            val tracks = source.drop(offset).take(width)
            MusicPlaylistDetail(target.copy(isEditable = true), tracks, source.size.toLong(), hasMore = offset + width < source.size,
                memberIds = tracks.indices.map { token(offset + it, if (mixed && page == 3) 'b' else 'a') })
        }
        val stable = fetch(false)
        assertTrue(stable.summary.isEditable == true)
        assertEquals((31..61).map { token(it, 'a') }, stable.memberIds)
        val mixed = fetch(true)
        assertFalse(mixed.summary.isEditable == true)
        assertNull(mixed.memberIds)
        assertEquals(stable.tracks, mixed.tracks)
    }
}
