package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.plugin.PluginPackageTrust
import java.io.IOException
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/** Public playlist IDs and account-local directory IDs are different namespaces. */
internal object QQMusicPlaylistWriteBoundary {
    private val publicId = Regex("[1-9][0-9]{0,18}")
    private val songMid = Regex("[A-Za-z0-9]{1,40}")
    data class Directory(val publicId: String, val dirId: Int, val owner: String)
    data class Row(val directory: Directory, val title: String, val count: Int?)

    fun acceptsPlaylist(id: String) = publicId.matches(id) && id.toLongOrNull() != null
    fun acceptsTrack(mid: String) = songMid.matches(mid)

    private fun stringId(value: Any?): String? = when (value) {
        is String, is Int, is Long -> value.toString().takeIf(::acceptsPlaylist)
        else -> null
    }
    private fun flag(value: Any?) = when (value) {
        true, 1, 1L, "1", "true" -> true
        false, 0, 0L, "0", "false" -> false
        else -> null
    }

    private fun playlistId(row: JSONObject, vararg keys: String): String? {
        return keys.filter { row.has(it) && !row.isNull(it) && row.opt(it).toString() != "0" }
            .map { stringId(row.opt(it)) ?: return null }.distinct().singleOrNull()
    }

    private fun owners(row: JSONObject): List<Any> = listOfNotNull(row.opt("ownerUin"), row.opt("creatorUin"),
        row.opt("hostuin"), row.opt("uin"), row.optJSONObject("creator")?.opt("uin")).filterNot { it == JSONObject.NULL }

    private fun declaredOwner(data: JSONObject, uin: String) {
        require(acceptsPlaylist(uin)) { "AUTH_EXPIRED" }
        if (data.has("uin") && !data.isNull("uin")) check(stringId(data.opt("uin")) == uin) { "AUTH_EXPIRED" }
    }

    fun favoriteDirectory(data: JSONObject, uin: String): Directory {
        declaredOwner(data, uin)
        val entries = data.optJSONArray("v_playlist") ?: throw IOException("QQ 音乐私库响应缺少歌单列表")
        require(entries.length() <= 10_000) { "INVALID_ARGUMENT" }
        val rows = (0 until entries.length()).mapNotNull(entries::optJSONObject).filter { row ->
            listOf("dirid", "dirId").any { stringId(row.opt(it)) == QQ_LIKED_DIRECTORY_ID.toString() }
        }
        val row = rows.singleOrNull() ?: error("NOT_FOUND")
        check(playlistId(row, "dirid", "dirId") == QQ_LIKED_DIRECTORY_ID.toString() && owners(row).all { stringId(it) == uin }) { "CONFLICT" }
        val id = playlistId(row, "dissid", "disstid", "tid") ?: error("NOT_FOUND")
        return Directory(id, QQ_LIKED_DIRECTORY_ID, uin)
    }

    private fun exactLong(raw: Any?): Long? = when (raw) {
        is Int -> raw.toLong()
        is Long -> raw
        is String -> raw.toLongOrNull()?.takeIf { it.toString() == raw }
        else -> null
    }

    private fun window(data: JSONObject, directory: Directory, offset: Long, limit: Int): Pair<Long, org.json.JSONArray> {
        declaredOwner(data, directory.owner)
        require(offset >= 0 && limit > 0)
        val info = data.optJSONObject("dirinfo") ?: error("CONFLICT")
        check(playlistId(info, "dissid", "disstid", "tid", "id") == directory.publicId &&
            owners(info).all { stringId(it) == directory.owner }) { "CONFLICT" }
        if (info.has("dirid") || info.has("dirId")) {
            check(playlistId(info, "dirid", "dirId") == directory.dirId.toString()) { "CONFLICT" }
        }
        if (data.has("song_begin")) check(exactLong(data.opt("song_begin")) == offset) { "CONFLICT" }
        val total = exactLong(data.opt("total_song_num"))?.takeIf { it >= 0 } ?: error("CONFLICT")
        val songs = data.optJSONArray("songlist") ?: error("CONFLICT")
        check(songs.length().toLong() == (total - offset).coerceIn(0L, limit.toLong())) { "CONFLICT" }
        return total to songs
    }

    private fun mids(song: JSONObject) = listOfNotNull(
        song.optStringId("mid"), song.optJSONObject("mid")?.optStringId("song"),
        song.optStringId("songmid"), song.optStringId("songMid"),
    ).distinct()

    private fun JSONObject.optStringId(key: String) = opt(key) as? String

    data class LikedPage(val total: Long, val mids: List<String>)
    fun likedPage(data: JSONObject, directory: Directory, offset: Long, limit: Int): LikedPage {
        val (total, songs) = window(data, directory, offset, limit)
        return LikedPage(total, List(songs.length()) { index ->
            mids(songs.getJSONObject(index)).singleOrNull()?.takeIf(::acceptsTrack) ?: error("CONFLICT")
        })
    }

    data class Member(val mid: String, val songId: Long, val songType: Int)
    data class MemberPage(val total: Long, val rows: List<Member>)
    const val MAX_MEMBERS = 250
    private val memberToken = Regex("q1\\.(0|[1-9][0-9]{0,2})\\.([a-f0-9]{64})\\.([a-f0-9]{64})")
    fun acceptsMember(token: String) = memberToken.matches(token)
    fun snapshotKey(token: String, index: Long): String? = memberToken.matchEntire(token)?.let { match ->
        match.groupValues[2].takeIf { match.groupValues[1].toLong() == index }
    }

    fun memberPage(data: JSONObject, directory: Directory, offset: Long, limit: Int): MemberPage {
        val (total, songs) = window(data, directory, offset, limit)
        check(directory.dirId != QQ_LIKED_DIRECTORY_ID && total <= MAX_MEMBERS) { "CONFLICT" }
        return MemberPage(total, List(songs.length()) { index -> member(songs.getJSONObject(index)) })
    }

    fun member(song: JSONObject): Member {
        val mid = mids(song).singleOrNull()?.takeIf(::acceptsTrack) ?: error("CONFLICT")
        fun number(vararg keys: String): Long = keys.filter(song::has).map {
            exactLong(song.opt(it)) ?: error("CONFLICT")
        }.distinct().singleOrNull() ?: error("CONFLICT")
        val id = number("id", "songid", "songId")
        val type = number("type", "songtype", "songType")
        check(id > 0 && type in 0L..Int.MAX_VALUE.toLong()) { "CONFLICT" }
        return Member(mid, id, type.toInt())
    }

    data class Snapshot(val directory: Directory, val rows: List<Member>) {
        private fun digest(scope: String): String = PluginPackageTrust.sha256(buildString {
            append(scope).append('\n').append(directory.owner).append('\n')
            append(directory.publicId).append('\n').append(directory.dirId).append('\n')
            for (row in rows) append(row.mid).append(':').append(row.songId).append(':').append(row.songType).append('\n')
        }.toByteArray())

        // DelSonglist takes a song identity, never a playlist position. Do not offer it
        // for an ambiguous playlist, even where the matching rows have different types.
        private fun unambiguous() = directory.dirId != QQ_LIKED_DIRECTORY_ID && rows.size <= MAX_MEMBERS &&
            rows.map { it.mid }.toSet().size == rows.size && rows.map { it.songId }.toSet().size == rows.size

        fun tokens(scope: String): List<String>? {
            if (!unambiguous()) return null
            val hash = digest(scope)
            return rows.indices.map { tokenAt(scope, hash, it) }
        }

        private fun tokenAt(scope: String, hash: String, index: Int): String {
            val tag = Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(scope.toByteArray(), "HmacSHA256"))
                doFinal("qq-member-v1\n$hash\n$index".toByteArray()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
            }
            return "q1.$index.$hash.$tag"
        }

        fun resolve(scope: String, token: String): Member {
            val match = memberToken.matchEntire(token) ?: error("INVALID_ARGUMENT")
            val index = match.groupValues[1].toInt()
            check(unambiguous() && index in rows.indices && tokenAt(scope, digest(scope), index) == token) { "CONFLICT" }
            return rows.getOrNull(index) ?: error("CONFLICT")
        }
    }

    fun ownedRows(data: JSONObject, uin: String): List<Row> {
        declaredOwner(data, uin)
        val entries = data.optJSONArray("v_playlist") ?: throw IOException("QQ 音乐私库响应缺少歌单列表")
        require(entries.length() <= 10_000) { "INVALID_ARGUMENT" }
        val rawRows = (0 until entries.length()).mapNotNull(entries::optJSONObject)
        val publicCounts = rawRows.flatMap { row -> listOf("dissid", "disstid", "tid").mapNotNull { stringId(row.opt(it)) }.distinct() }
            .groupingBy { it }.eachCount()
        val directoryCounts = rawRows.flatMap { row -> listOf("dirid", "dirId").mapNotNull { stringId(row.opt(it))?.toIntOrNull() }.distinct() }
            .groupingBy { it }.eachCount()
        val rows = rawRows.mapNotNull { row ->
            val id = playlistId(row, "dissid", "disstid", "tid") ?: return@mapNotNull null
            val dir = playlistId(row, "dirid", "dirId")?.toIntOrNull()?.takeUnless { it == QQ_LIKED_DIRECTORY_ID } ?: return@mapNotNull null
            val owners = owners(row)
            if (owners.isEmpty() || owners.any { stringId(it) != uin }) return@mapNotNull null
            if (listOf("isEditable", "is_editable", "canEdit", "isOwner", "is_owner").any { flag(row.opt(it)) == false } ||
                listOf("isCollect", "is_collect", "isSystem", "is_system").any { flag(row.opt(it)) == true }) return@mapNotNull null
            val title = listOf("dissname", "title", "name", "dirName").firstNotNullOfOrNull { key ->
                (row.opt(key) as? String)?.trim()?.take(512)?.takeIf(String::isNotBlank)
            } ?: return@mapNotNull null
            val count = (row.opt("song_count") ?: row.opt("songnum"))?.toString()?.toIntOrNull()?.takeIf { it >= 0 }
            Row(Directory(id, dir, uin), title, count)
        }
        return rows.filter { publicCounts[it.directory.publicId] == 1 && directoryCounts[it.directory.dirId] == 1 }
    }

    fun confirmWrite(data: JSONObject) {
        val codes = listOf("retCode", "retcode", "code").mapNotNull { key -> data.opt(key)?.toString() }
        val parsed = codes.map { it.toIntOrNull() ?: throw IOException("WRITE_OUTCOME_UNKNOWN") }
        val receipt = parsed.distinct().singleOrNull() ?: throw IOException("WRITE_OUTCOME_UNKNOWN")
        if (receipt != 0) throw IOException("CONFLICT")
    }
}
