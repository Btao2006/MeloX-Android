package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.plugin.ReviewedQQPlaylistWrite
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QQMusicMemberRemovalTest {
    private val session = QQMusicSession("uin=42; qm_keyst=test", "42", "test")
    private val directory = QQMusicPlaylistWriteBoundary.Directory("1234", 71, "42")
    private val selected = QQMusicPlaylistWriteBoundary.Member("First", 19, 0)
    private val other = QQMusicPlaylistWriteBoundary.Member("Second", 20, 1)
    private val scope = "a".repeat(64)
    private val snapshot = QQMusicPlaylistWriteBoundary.Snapshot(directory, listOf(selected, other))
    private val token = requireNotNull(snapshot.tokens(scope))[0]

    private fun directoryJson() = JSONObject().put("dissid", directory.publicId).put("dirid", directory.dirId)
        .put("ownerUin", session.uin).put("dissname", "mine")

    private fun song(row: QQMusicPlaylistWriteBoundary.Member) = JSONObject().put("mid", row.mid)
        .put("id", row.songId).put("type", row.songType)

    private fun detail(rows: List<QQMusicPlaylistWriteBoundary.Member> = snapshot.rows) = JSONObject()
        .put("dirinfo", directoryJson()).put("song_begin", 0).put("total_song_num", rows.size)
        .put("songlist", JSONArray(rows.map(::song)))

    @Test fun tokenIsBoundToAccountDirectoryAndIndividualPosition() {
        assertEquals(selected, snapshot.resolve(scope, token))
        assertThrows(IllegalStateException::class.java) { snapshot.resolve("b".repeat(64), token) }
        assertThrows(IllegalStateException::class.java) { snapshot.copy(directory = directory.copy(dirId = 72)).resolve(scope, token) }
        assertThrows(IllegalStateException::class.java) { snapshot.copy(directory = directory.copy(publicId = "1235")).resolve(scope, token) }
        assertThrows(IllegalStateException::class.java) { snapshot.resolve(scope, token.replaceFirst("q1.0.", "q1.1.")) }
        assertThrows(IllegalStateException::class.java) { snapshot.copy(rows = snapshot.rows.reversed()).resolve(scope, token) }
        assertNull(snapshot.copy(rows = listOf(selected, other.copy(mid = selected.mid))).tokens(scope))
        assertNull(snapshot.copy(rows = listOf(selected, other.copy(songId = selected.songId))).tokens(scope))
        assertNull(snapshot.copy(directory = directory.copy(dirId = 201)).tokens(scope))
    }

    @Test fun missingRowsInexactIdsAndMismatchedPageCannotProveUniqueness() {
        assertEquals(snapshot.rows, QQMusicPlaylistWriteBoundary.memberPage(detail(), directory, 0, 50).rows)
        assertThrows(IllegalStateException::class.java) {
            QQMusicPlaylistWriteBoundary.memberPage(detail().put("total_song_num", 3), directory, 0, 50)
        }
        assertThrows(IllegalStateException::class.java) {
            QQMusicPlaylistWriteBoundary.memberPage(detail().put("song_begin", 50), directory, 0, 50)
        }
        assertThrows(IllegalStateException::class.java) {
            QQMusicPlaylistWriteBoundary.memberPage(detail().put("songlist", JSONArray().put(song(selected).put("id", 19.5)))
                .put("total_song_num", 1), directory, 0, 50)
        }
        assertThrows(IllegalStateException::class.java) {
            QQMusicPlaylistWriteBoundary.memberPage(detail().put("dirinfo", directoryJson().put("ownerUin", "43")), directory, 0, 50)
        }
    }

    @Test fun hostVerifiesThePluginResultAgainstTheReturnedProof() {
        val id = directory.publicId
        val args = JSONArray().put(id).put(1).put(1)
        val proof = JSONObject().put("total", 2).put("hasMore", true)
            .put("rows", JSONArray().put(JSONObject().put("mid", selected.mid).put("member", token)))
        val track = JSONObject().put("id", selected.mid)
        val detail = JSONObject().put("summary", JSONObject().put("id", id).put("isEditable", true))
            .put("tracks", JSONObject().put("page", 1).put("pageSize", 1).put("total", 2).put("hasMore", true)
                .put("items", JSONArray().put(track)))
            .put("memberIds", JSONArray().put(token))
        assertTrue(JSONObject(ReviewedQQPlaylistWrite.verifyDetail(detail.toString(), proof, args)).has("memberIds"))
        track.put("id", other.mid)
        val mismatch = JSONObject(ReviewedQQPlaylistWrite.verifyDetail(detail.toString(), proof, args))
        assertFalse(mismatch.has("memberIds"))
        assertFalse(mismatch.getJSONObject("summary").getBoolean("isEditable"))
        assertFalse(JSONObject(ReviewedQQPlaylistWrite.verifyDetail(detail.toString(), null, args)).has("memberIds"))
        val intent = JSONObject().put("id", id).put("member", token)
        assertEquals(id to token, ReviewedQQPlaylistWrite.memberTarget(JSONArray().put(id).put(token), intent))
        assertThrows(IllegalArgumentException::class.java) {
            ReviewedQQPlaylistWrite.memberTarget(JSONArray().put("99").put(token), intent)
        }
    }

    @Test fun driftPreventsDispatchAndMissingReceiptDoesNotSendTwice() = runBlocking {
        suspend fun remove(drift: Boolean): Pair<String?, List<String>> {
            val methods = mutableListOf<String>()
            var detailReads = 0
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                val rpc = JSONObject(body).getJSONObject("req_0")
                val method = rpc.getString("method").also(methods::add)
                val data = when (method) {
                    "GetPlaylistByUin" -> JSONObject().put("uin", session.uin).put("v_playlist", JSONArray().put(directoryJson()))
                    "CgiGetDiss" -> detail(if (++detailReads == 2 && drift) snapshot.rows.reversed() else snapshot.rows)
                    "CgiGetTrackInfo" -> JSONObject().put("tracks", JSONArray().put(song(selected)))
                    "DelSonglist" -> {
                        val args = rpc.getJSONObject("param")
                        val member = args.getJSONArray("v_songInfo").getJSONObject(0)
                        assertEquals(directory.dirId, args.getInt("dirId"))
                        assertEquals(selected.songId, member.getLong("songId"))
                        assertEquals(selected.songType, member.getInt("songType"))
                        throw IOException("receipt lost")
                    }
                    else -> error("unexpected request: $method")
                }
                val response = JSONObject().put("code", 0).put("req_0", JSONObject().put("code", 0).put("data", data))
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(response.toString().toResponseBody()).build()
            }.build()
            val client = QQMusicFavoriteClient({ session }, http)
            val failure = runCatching { client.removeOwnedMember(session, directory.publicId, token, scope) { true } }.exceptionOrNull()
            return failure?.message to methods
        }
        val drifted = remove(true)
        assertEquals("CONFLICT", drifted.first)
        assertFalse("DelSonglist" in drifted.second)
        val unknown = remove(false)
        assertEquals("WRITE_OUTCOME_UNKNOWN", unknown.first)
        assertEquals(listOf("GetPlaylistByUin", "CgiGetDiss", "CgiGetTrackInfo", "CgiGetDiss", "GetPlaylistByUin", "DelSonglist"), unknown.second)
    }
}
