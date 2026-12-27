package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.provider.local.*
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class LocalIndexPortTest {
    private val key = "a".repeat(64)
    private val row = LocalTrackRecord(key, "content://private-hidden", "fixture", "visible", "singer", "album",
        4000, null, 10, 1)
    private fun args(vararg v: Any) = JSONArray(v.toList())

    @Test fun listFiltersReservedPlaylistAndSlicesOnlyRequestedPage() {
        val window = LocalIndexWindow("searchPlaylists", args("needle", 2, 1))
        val groups = listOf(LocalPlaylist("a","needle first"),LocalPlaylist("melox_unified_favorites","needle system"),
            LocalPlaylist("b","irrelevant"),LocalPlaylist("c","needle last"))
        val slice = window.select(emptyList(), groups)
        assertEquals(2,slice.total)
        assertEquals("c",slice.rows.single().getString("id"))
        assertTrue(runCatching { LocalIndexWindow("playlistDetail",args("melox_unified_favorites",1,1)) }.isFailure)
    }

    @Test fun detailRetainsOriginalPositionsAndNeverProjectsContentUris() {
        val window = LocalIndexWindow("playlistDetail",args("p",1,50))
        val list = LocalPlaylist("p","title",listOf("missing",key,key))
        val slice = window.select(listOf(row),listOf(list))
        assertEquals(2,slice.total)
        assertEquals(listOf(1,2),slice.rows.map { it.getInt("position") })
        assertEquals(LocalPlaylistMembers(list).id(2),"${slice.memberStamp}:2")
        assertFalse(slice.rows.toString().contains("content://"))
        assertFalse(slice.rows.toString().contains("contentUri"))
    }

    @Test fun cursorIsHostOwnedAndCannotBeReadAfterRevocationOrBeyondOriginalPage() {
        val window = LocalIndexWindow("playlists",args(2,65))
        val many = (0..199).map { LocalPlaylist("p$it","title") }
        val slice = window.select(emptyList(),many)
        var live = true
        val port = LocalIndexPort(window.start,window.size,slice,"opaque") { live }
        assertTrue(port.expectedArguments.isEmpty())
        assertEquals(65L,port.read { true }.getLong("offset"))
        live = false
        assertTrue(runCatching { port.read { true } }.isFailure)
        val fresh = LocalIndexPort(window.start,window.size,slice,"other") { true }
        for ((offset,count) in listOf(65 to 32,97 to 32,129 to 1)) {
            val page = fresh.read { true }
            assertEquals(offset,page.getInt("offset"))
            assertEquals(count,page.getJSONArray("rows").length())
        }
        assertTrue(runCatching { fresh.read { true } }.isFailure)
    }

    @Test fun outOfRangeWindowStaysAtItsOriginalOffsetAndAlbumAliasIsEchoed() {
        val after = LocalIndexWindow("playlists",args(Int.MAX_VALUE,100))
        val port = LocalIndexPort(after.start,after.size,after.select(emptyList(),emptyList()),"opaque"){true}
        assertEquals((Int.MAX_VALUE - 1L)*100,port.read{true}.getLong("offset"))
        val alias = PluginPackageTrust.sha256("album:album".toByteArray())
        val album = LocalIndexWindow("albumDetail",args(alias,1,10)).select(listOf(row.copy(album="Album"),row),emptyList())
        assertEquals(alias,album.summary!!.getString("id"))
        assertEquals(2,album.rows.size)
    }
}
