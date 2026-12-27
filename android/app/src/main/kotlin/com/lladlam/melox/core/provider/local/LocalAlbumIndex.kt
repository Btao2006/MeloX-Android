package com.lladlam.melox.core.provider.local

/** Read-only album projection of the existing local index. Track order and keys belong to the index. */
internal class LocalAlbumGroup(val title: String, val id: String, private val ids: Set<String>,
    val tracks: List<LocalTrackRecord>, val artists: List<String>) {
    fun accepts(requestedId: String) = requestedId in ids
}

internal fun localAlbumGroups(tracks: List<LocalTrackRecord>, idOfTitle: (String) -> String): List<LocalAlbumGroup> {
    return tracks.mapNotNull { track ->
        (track.recognizedAlbum ?: track.album).trim().takeIf { it.isNotEmpty() }?.let { it to track }
    }.groupBy { it.first.lowercase() }.toSortedMap().values.map { rows ->
        // Previously the first row supplied the ID. Keep those IDs resolvable after a reordered scan.
        val titles = rows.map { it.first }.toSortedSet()
        val ids = titles.map(idOfTitle)
        val records = rows.map { it.second }
        val artists = records.map { (it.recognizedArtist ?: it.artist).trim() }
            .filter { it.isNotEmpty() }.distinct().take(16)
        LocalAlbumGroup(titles.first(), ids.first(), ids.toSet(), records, artists)
    }
}
