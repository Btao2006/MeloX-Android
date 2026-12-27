package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.music.provider.UnifiedFavoritesPlaylistId
import com.lladlam.melox.core.plugin.PluginPackageTrust
import org.json.JSONArray
import org.json.JSONObject

/** Bounds and query originate from the outer invocation. The worker never supplies an offset. */
internal class LocalIndexWindow(val method: String, arguments: JSONArray) {
    val kind: String
    val detail = method.endsWith("Detail")
    val key: String
    val start: Long
    val size: Int

    init {
        kind = when (method) {
            "playlists", "writablePlaylists", "searchPlaylists", "playlistDetail" -> "playlist"
            "searchAlbums", "albumDetail" -> "album"
            "searchArtists", "artistDetail" -> "artist"
            else -> error("UNSUPPORTED_OPERATION")
        }
        val plain = method == "playlists" || method == "writablePlaylists"
        require(arguments.length() == if (plain) 2 else 3)
        key = if (plain) "" else (arguments.get(0) as? String ?: error("INVALID_ARGUMENT"))
        if (detail) require(if (kind == "playlist") allowedList(key) else hashKey.matches(key))
        else require(key.length <= 1024)
        fun number(index: Int): Int {
            val n = arguments.get(index)
            require(n is Int || n is Long)
            return (n as Number).toLong().also { require(it in 1L..Int.MAX_VALUE.toLong()) }.toInt()
        }
        size = number(arguments.length() - 1).also { require(it <= 100) }
        start = (number(arguments.length() - 2) - 1L) * size
    }

    data class Slice(val total: Int, val rows: List<JSONObject>, val summary: JSONObject? = null, val memberStamp: String? = null)

    fun select(tracks: List<LocalTrackRecord>, playlists: List<LocalPlaylist>): Slice {
        fun <T> slice(input: List<T>, summary: JSONObject? = null, stamp: String? = null, project: (T) -> JSONObject): Slice {
            val from = minOf(start, input.size.toLong()).toInt()
            val to = minOf(start + size, input.size.toLong()).toInt()
            return Slice(input.size, input.subList(from, to).map(project), summary, stamp)
        }
        fun summary(id: String, name: String, count: Int) = JSONObject().put("id", id).put("name", name).put("count", count)
        fun matches(text: String) = text.contains(key.trim(), ignoreCase = true)
        return when (kind) {
            "playlist" -> {
                val lists = playlists.filter { allowedList(it.id) }
                if (!detail) slice(lists.filter { matches(it.name) }) {
                    summary(it.id, it.name.take(4096), it.trackKeys.size)
                } else {
                    val list = lists.singleOrNull { it.id == key } ?: error("NOT_FOUND")
                    val index = tracks.associateBy { it.fileKey }
                    val rows = list.trackKeys.mapIndexedNotNull { i, k -> index[k]?.let { i to it } }
                    slice(rows, summary(list.id, list.name.take(4096), rows.size), LocalPlaylistMembers(list).stamp) {
                        track(it.second).put("position", it.first)
                    }
                }
            }
            "album" -> {
                val groups = localAlbumGroups(tracks) { id("album", it) }
                fun album(group: LocalAlbumGroup, requested: String) = summary(requested, group.title.take(4096), group.tracks.size)
                    .put("artists", JSONArray(group.artists.map { it.take(512) }))
                if (!detail) slice(groups.filter { matches(it.title) || it.artists.any(::matches) }) { album(it, it.id) }
                else {
                    val group = groups.singleOrNull { it.accepts(key) } ?: error("NOT_FOUND")
                    slice(group.tracks, album(group, key), project = ::track)
                }
            }
            else -> {
                val groups = linkedMapOf<String, MutableList<LocalTrackRecord>>()
                tracks.forEach { row ->
                    val raw = (row.recognizedArtist ?: row.artist).trim().ifBlank { "未知歌手" }
                    raw.split(artistSeparator).map(String::trim).filter(String::isNotEmpty).ifEmpty { listOf("未知歌手") }
                        .forEach { groups.getOrPut(it) { mutableListOf() }.add(row) }
                }
                val sorted = groups.entries.sortedBy { it.key.lowercase() }
                fun artist(row: Map.Entry<String, List<LocalTrackRecord>>) =
                    summary(id("artist", row.key), row.key.take(512), row.value.size).apply {
                        val count = row.value.mapNotNull { (it.recognizedAlbum ?: it.album).trim().takeIf(String::isNotEmpty) }.distinct().size
                        if (count > 0) put("albumCount", count)
                    }
                if (!detail) slice(sorted.filter { matches(it.key) }, project = ::artist)
                else {
                    val row = sorted.singleOrNull { id("artist", it.key) == key } ?: error("NOT_FOUND")
                    slice(row.value, artist(row), project = ::track)
                }
            }
        }
    }

    companion object {
        private val hashKey = Regex("[a-f0-9]{64}")
        private val listKey = Regex("[a-zA-Z0-9_-]{1,128}")
        private val artistSeparator = Regex("\\s*(?:/|、|&|,|;|；)\\s*")
        private fun allowedList(value: String) = listKey.matches(value) && value != UnifiedFavoritesPlaylistId
        private fun id(kind: String, name: String) = PluginPackageTrust.sha256("$kind:$name".toByteArray(Charsets.UTF_8))
        private fun track(row: LocalTrackRecord): JSONObject {
            require(hashKey.matches(row.fileKey))
            return JSONObject().put("fileKey", row.fileKey)
                .put("title", (row.recognizedTitle ?: row.title).ifBlank { row.displayName }.ifBlank { "未知歌曲" }.take(512))
                .put("artist", (row.recognizedArtist ?: row.artist).ifBlank { "未知歌手" }.take(256))
                .apply {
                    (row.recognizedAlbum ?: row.album).takeIf(String::isNotBlank)?.let { put("album", it.take(256)) }
                    row.durationMs.takeIf { it in 1..86_400_000 }?.let { put("durationMs", it) }
                }
        }
    }
}
