package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.TrackAvailability

// The approved account-matched plugin can supply favorite membership. Song details
// still use the existing host reader; a successful empty plugin list needs no requests.
internal class NeteaseFavoriteCatalog(
    private val pluginIds: suspend () -> List<Long>?,
    private val nativeIds: () -> List<Long>,
    private val details: (List<Long>) -> List<SearchSong>,
) {
    private suspend fun ids(): List<Long> = pluginIds() ?: nativeIds()

    suspend fun tracks(): List<MusicTrack> =
        ids().chunked(100).flatMap(details).map(SearchSong::toLegacyNeteaseFavorite)

    suspend fun contains(songId: Long): Boolean {
        require(songId > 0L)
        return songId in ids()
    }
}

internal fun SearchSong.toLegacyNeteaseFavorite(): MusicTrack = MusicTrack(
    id = MusicResourceId(MusicSource.Netease, id.toString()),
    title = name,
    artists = artists.split(" / ")
        .map(String::trim)
        .filter(String::isNotBlank)
        .map { MusicArtistRef(name = it) }
        .ifEmpty { listOf(MusicArtistRef(name = "未知歌手")) },
    album = album.takeIf(String::isNotBlank)?.let {
        MusicAlbumRef(name = it, artworkUrl = artworkUrl)
    },
    artworkUrl = artworkUrl,
    durationMs = durationMs.takeIf { it > 0L },
    availability = TrackAvailability.Playable,
    providerMetadata = ProviderTrackMetadata.Netease(id),
    bestQuality = bestQuality,
    bestBitrate = bestBitrate,
)
