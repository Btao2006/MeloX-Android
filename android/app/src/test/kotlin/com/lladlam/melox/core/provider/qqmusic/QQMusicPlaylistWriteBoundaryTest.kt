package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.plugin.ReviewedQQPlaylistWrite
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QQMusicPlaylistWriteBoundaryTest {
    private val source = "plugin:org.melox.qqmusic"
    private val id = "9007199254740993"
    private val mid = "GoodSongMID"
    private val uin = "42"
    private fun row(id: String, folder: Int, owner: String = uin) = JSONObject().put("dissid",id)
        .put("dirid",folder).put("creator",JSONObject().put("uin",owner)).put("dissname","名称")
    private fun library(vararg rows: JSONObject) = JSONObject().put("uin",uin).put("v_playlist",JSONArray(rows.toList()))
    private fun track() = JSONObject().put("source",source).put("id",mid)

    @Test fun acceptsOnlyUniquelyOwnedDirectoriesAndNeverUsesTheFavoritesFolder() {
        val owned = row(id,71)
        val foreign = row("32",72,"43")
        val favorite = row("33",201)
        val unproven = row("34",74).apply { remove("creator") }
        val readOnly = row("35",75).put("is_editable",false)
        val result = QQMusicPlaylistWriteBoundary.ownedRows(library(owned,foreign,favorite,unproven,readOnly),uin)
        assertEquals(listOf(QQMusicPlaylistWriteBoundary.Directory(id,71,uin)),result.map { it.directory })
        assertTrue(QQMusicPlaylistWriteBoundary.ownedRows(library(owned,row("40",71,"43")),uin).isEmpty())
        assertThrows(IllegalStateException::class.java) { QQMusicPlaylistWriteBoundary.ownedRows(library(owned),"43") }
    }

    @Test fun appendAndFavoriteIntentCannotChangeMethodResourceOrDirectory() {
        val append = JSONArray().put(track()).put(id)
        val plan = JSONObject().put("id",id).put("song",mid)
        assertEquals(id to mid,ReviewedQQPlaylistWrite.target(source,append,plan))
        assertThrows(IllegalArgumentException::class.java) { ReviewedQQPlaylistWrite.target(source,append,JSONObject(plan.toString()).put("dirId",201)) }
        assertThrows(IllegalArgumentException::class.java) { ReviewedQQPlaylistWrite.target(source,append,JSONObject(plan.toString()).put("song","Other")) }
        val args = JSONArray().put(track()).put(false)
        val intent = JSONObject().put("song",mid).put("favorite",false)
        assertEquals(mid to false,ReviewedQQPlaylistWrite.favoriteTarget(source,"setFavorite",args,intent))
        assertThrows(IllegalArgumentException::class.java) { ReviewedQQPlaylistWrite.favoriteTarget(source,"setFavorite",args,intent.put("favorite",true)) }
        assertNotEquals(ReviewedQQPlaylistWrite.rowScope("token-scope",id),ReviewedQQPlaylistWrite.rowScope("token-scope","51"))
    }

    @Test fun uncertainWriteInvalidatesOldFavoriteReadsAcrossBothClients() = runBlocking {
        val cache = QQMusicFavoriteIndex()
        val before = cache.readEpoch()
        cache.publish("account", before, 10, setOf(mid))
        assertEquals(setOf(mid), cache.snapshot("account", before, 11))
        var dispatches = 0
        val write = runCatching {
            cache.write({ true }) {
                dispatches++
                assertFalse(cache.isCurrent(before))
                assertNull(cache.snapshot("account", before, 12))
                throw IOException("lost receipt")
            }
        }
        assertTrue(write.exceptionOrNull() is IOException)
        assertEquals(1, dispatches)
        assertFalse(cache.isCurrent(before))
        cache.publish("account", before, 13, setOf(mid))
        assertNull(cache.snapshot("account", cache.readEpoch(), 14))
    }

    @Test fun onlyACompleteExactFavoritesWindowCanReportMembership() {
        val directory = QQMusicPlaylistWriteBoundary.favoriteDirectory(library(row(id,201)),uin)
        val payload = JSONObject().put("dirinfo",row(id,201)).put("total_song_num",1)
            .put("songlist",JSONArray().put(JSONObject().put("mid",mid)))
        assertEquals(listOf(mid),QQMusicPlaylistWriteBoundary.likedPage(payload,directory,0,50).mids)
        assertThrows(IllegalStateException::class.java) { QQMusicPlaylistWriteBoundary.likedPage(payload.put("total_song_num",51),directory,0,50) }
        assertThrows(IllegalStateException::class.java) { QQMusicPlaylistWriteBoundary.likedPage(payload.put("dirinfo",row("33",201)),directory,0,50) }
        assertThrows(IOException::class.java) { QQMusicPlaylistWriteBoundary.confirmWrite(JSONObject()) }
        assertThrows(IOException::class.java) { QQMusicPlaylistWriteBoundary.confirmWrite(JSONObject().put("retCode",0).put("code",-5)) }
        QQMusicPlaylistWriteBoundary.confirmWrite(JSONObject().put("retCode",0))
    }
}
