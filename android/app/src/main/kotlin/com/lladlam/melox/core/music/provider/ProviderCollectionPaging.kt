package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicAlbumDetail
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicArtistDetail
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.provider.qqmusic.QQMusicPlaylistWriteBoundary

internal suspend fun ArtistCapability.loadAllArtistTracks(artist: MusicArtistSummary, pageSize: Int = 100): MusicArtistDetail {
    val size = catalogTrackPageSize(artist.id, pageSize)
    if (this is ScopedCatalogTrackCollectionCapability) return artistCollection(artist, size)
    return collectArtistTracks(size) { page -> artistDetail(artist, page, size) }
}

internal suspend fun collectArtistTracks(
    size: Int, load: suspend (Int) -> MusicArtistDetail,
): MusicArtistDetail {
    val first = load(1)
    val tracks = loadAllMusicPages(key = { it.id }) { page ->
        val detail = if (page == 1) first else load(page)
        val result = MusicPage(detail.tracks, page, size, total = detail.totalTracks ?: detail.summary.songCount)
        detail.hasMore?.let { result.copy(hasMore = it) } ?: result
    }
    return first.copy(tracks = tracks)
}

internal suspend fun AlbumCapability.loadAllAlbumTracks(album: MusicAlbumSummary, pageSize: Int = 150): MusicAlbumDetail {
    val size = catalogTrackPageSize(album.id, pageSize)
    if (this is ScopedCatalogTrackCollectionCapability) return albumCollection(album, size)
    return collectAlbumTracks(size) { page -> albumDetail(album, page, size) }
}

internal suspend fun collectAlbumTracks(
    size: Int, load: suspend (Int) -> MusicAlbumDetail,
): MusicAlbumDetail {
    val first = load(1)
    val tracks = loadAllMusicPages(key = { it.id }) { page ->
        val detail = if (page == 1) first else load(page)
        val result = MusicPage(detail.tracks, page, size, total = detail.totalTracks ?: detail.summary.trackCount)
        detail.hasMore?.let { result.copy(hasMore = it) } ?: result
    }
    return first.copy(tracks = tracks)
}

/** Respect hasMore, preserve source-qualified identities, stop APIs that repeat page one. */
internal suspend fun <T, K> loadAllMusicPages(
    key: (T) -> K,
    allowEmptyPages: Boolean = false,
    load: suspend (Int) -> MusicPage<T>,
): List<T> {
    val values = LinkedHashMap<K, T>()
    for (page in 1..100) {
        val next = load(page)
        val before = values.size
        next.items.forEach { values.putIfAbsent(key(it), it) }
        if (!next.hasMore) break
        if (next.items.isEmpty() && allowEmptyPages) continue
        if (values.size == before) break
    }
    return values.values.toList()
}

/** Loads all available pages without assuming a provider's first-page limit is the total. */
suspend fun PlaylistCapability.loadAllPlaylistTracks(
    playlist: MusicPlaylistSummary,
    pageSize: Int = 200,
): MusicPlaylistDetail {
    val size = collectionPageSize(playlist.id, pageSize)
    if (this is ScopedPlaylistCollectionCapability) return playlistCollection(playlist, size)
    return collectPlaylistPages(playlist) { page -> playlistDetail(playlist, page, size) }
}

internal suspend fun collectPlaylistPages(
    playlist: MusicPlaylistSummary,
    load: suspend (Int) -> MusicPlaylistDetail,
): MusicPlaylistDetail {
    val first = load(1)
    val tracks = first.tracks.toMutableList()
    val qq = playlist.id.sourceId.builtIn == MusicSource.QQMusic
    var members = first.memberIds?.takeIf { it.size == tracks.size }?.toMutableList()
    val seenMembers = members?.toHashSet()
    val qqKey = if (qq) members?.firstOrNull()?.let { QQMusicPlaylistWriteBoundary.snapshotKey(it, 0) } else null
    var target = maxOf(
        first.total ?: 0L,
        first.summary.trackCount?.toLong() ?: 0L,
        tracks.size.toLong(),
    )
    var page = 2
    var hasMore = first.hasMore
    while ((hasMore ?: (tracks.size < target)) && page <= 100) {
        val before = tracks.size
        val next = load(page)
        hasMore = next.hasMore
        target = maxOf(target, next.total ?: 0L, next.summary.trackCount?.toLong() ?: 0L)
        val accumulatedMembers = members
        if (qq && first.preservesRepeatedTracks) {
            require(next.preservesRepeatedTracks && next.summary.id == first.summary.id && next.hasMore != null)
            val ids = next.memberIds
            if (accumulatedMembers != null && qqKey != null && next.summary.isEditable == true && ids != null &&
                ids.size == next.tracks.size && ids.withIndex().all { (i, id) -> QQMusicPlaylistWriteBoundary.snapshotKey(id, before.toLong() + i) == qqKey }) {
                accumulatedMembers += ids
            } else members = null
            tracks += next.tracks
        } else if (accumulatedMembers != null && seenMembers != null) {
            val nextMembers = next.memberIds
            if (nextMembers == null && next.tracks.isEmpty()) break
            require(nextMembers != null && nextMembers.size == next.tracks.size) { "inconsistent playlist member IDs" }
            next.tracks.forEachIndexed { index, track ->
                val member = nextMembers[index]
                if (seenMembers.add(member)) {
                    tracks += track
                    accumulatedMembers += member
                }
            }
        } else if (first.preservesRepeatedTracks) {
            require(next.preservesRepeatedTracks && next.summary.id == first.summary.id && next.hasMore != null)
            tracks += next.tracks
        } else {
            tracks += next.tracks
            val distinct = tracks.distinctBy {
                val membership = (it.providerMetadata as? ProviderTrackMetadata.YouTube)?.setVideoId
                membership?.let { setId -> "${it.id.sourceId.value}:member:$setId" } ?: it.id.toString()
            }
            tracks.clear()
            tracks += distinct
        }
        if ((tracks.size == before || next.tracks.isEmpty()) && hasMore != true) break
        page++
    }
    if (qq && (hasMore == true || members?.size != tracks.size || qqKey == null || first.summary.isEditable != true ||
            (first.total != null && first.total != tracks.size.toLong()))) members = null
    return first.copy(
        summary = first.summary.copy(trackCount = tracks.size, isEditable = if (qq) members != null else first.summary.isEditable),
        tracks = tracks,
        total = maxOf(first.total ?: 0L, tracks.size.toLong()).takeIf { it > 0L },
        hasMore = hasMore,
        memberIds = members,
    )
}

private fun collectionPageSize(id: MusicResourceId, requested: Int): Int =
    when (id.sourceId.builtIn) {
        MusicSource.Spotify -> requested.coerceIn(1, 50)
        null -> requested.coerceIn(1, 100)
        else -> requested
    }

// Both Jellyfin album/artist transports cap the server page at 100. Use the
// same size when inferring continuation from a response without a total.
private fun catalogTrackPageSize(id: MusicResourceId, requested: Int): Int =
    if (id.sourceId.builtIn == MusicSource.Jellyfin) requested.coerceIn(1, 100)
    else collectionPageSize(id, requested)
