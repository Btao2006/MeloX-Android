package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import org.json.JSONArray
import org.json.JSONObject

/** Read-only projection into the existing QQ library ID namespace. */
internal object QQMusicPlaylistTracks {
    fun parse(item: JSONObject): MusicTrack? {
        // optString("mid") also stringifies objects. A nested MID belongs to the song,
        // not to its file, and must name the same legacy record as a flat MID.
        val mids = listOf(item.opt("mid"), item.optJSONObject("mid")?.opt("song"),
            item.opt("songmid"), item.opt("songMid")).filterIsInstance<String>()
            .filter(String::isNotBlank).distinct()
        require(mids.size <= 1) { "QQ 音乐歌曲标识冲突，请刷新" }
        val songMid = mids.singleOrNull() ?: return null
        val title = qqPlaylistText(item, "name", "title", "songname").ifBlank { "未知歌曲" }
        val singers = item.optJSONArray("singer") ?: item.optJSONArray("singers") ?: JSONArray()
        val artists = buildList {
            for (index in 0 until singers.length()) {
                val singer = singers.optJSONObject(index) ?: continue
                val name = qqPlaylistText(singer, "name", "title")
                if (name.isBlank()) continue
                val mid = singer.optString("mid").takeIf(String::isNotBlank)
                add(MusicArtistRef(id = mid?.let { MusicResourceId(MusicSource.QQMusic, it) }, name = name))
            }
        }.ifEmpty { listOf(MusicArtistRef(name = "未知歌手")) }
        val album = item.optJSONObject("album")
        val albumMid = album?.optString("mid").orEmpty().ifBlank { item.optString("albummid") }
        val albumName = album?.let { qqPlaylistText(it, "name", "title") }.orEmpty().ifBlank { item.optString("albumname") }
        val artwork = albumMid.takeIf(String::isNotBlank)?.let {
            "https://y.qq.com/music/photo_new/T002R300x300M000${it}.jpg?max_age=2592000"
        }
        val mediaMid = item.optJSONObject("file")?.optString("media_mid").orEmpty()
            .ifBlank { item.optString("media_mid") }
            .takeIf(String::isNotBlank)
        return MusicTrack(
            id = MusicResourceId(MusicSource.QQMusic, songMid),
            title = title,
            artists = artists,
            album = albumName.takeIf(String::isNotBlank)?.let {
                MusicAlbumRef(
                    id = albumMid.takeIf(String::isNotBlank)?.let { value -> MusicResourceId(MusicSource.QQMusic, value) },
                    name = it,
                    artworkUrl = artwork,
                )
            },
            artworkUrl = artwork,
            durationMs = qqPlaylistNumber(item, "interval", "duration").takeIf { it > 0 }?.times(1_000L),
            providerMetadata = ProviderTrackMetadata.QQMusic(
                songMid = songMid,
                mediaMid = mediaMid,
                numericSongId = qqPlaylistNumber(item, "id", "songid").takeIf { it > 0 },
            ),
        )
    }
}

internal fun qqPlaylistText(value: JSONObject, vararg keys: String): String =
    keys.asSequence().map(value::optString).firstOrNull(String::isNotBlank).orEmpty()

internal fun qqPlaylistNumber(value: JSONObject, vararg keys: String): Long =
    keys.asSequence().mapNotNull { key ->
        when (val raw = value.opt(key)) {
            is Number -> raw.toLong()
            is String -> raw.toLongOrNull()
            else -> null
        }
    }.firstOrNull() ?: -1L
