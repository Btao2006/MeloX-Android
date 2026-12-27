package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.SourceId
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Return only a complete, still-authorized snapshot. No retries, writes or fallback are done here. */
internal suspend fun collectPluginFavoriteTracks(
    source: SourceId,
    current: () -> Boolean,
    load: suspend (Int, Int) -> MusicPage<MusicTrack>,
): List<MusicTrack> {
    val size = 100
    val tracks = mutableListOf<MusicTrack>()
    val seen = hashSetOf<String>()
    var total: Long? = null
    for (page in 1..100) {
        currentCoroutineContext().ensureActive()
        check(current()) { "CANCELLED" }
        val next = load(page, size)
        currentCoroutineContext().ensureActive()
        check(current()) { "CANCELLED" }
        require(next.page == page && next.pageSize == size && next.items.size <= size) { "INVALID_ARGUMENT" }
        val claimed = next.total
        require(claimed == null || claimed in 0..10_000L && (total == null || total == claimed)) { "INVALID_ARGUMENT" }
        total = claimed ?: total
        val after = tracks.size + next.items.size
        total?.let {
            require(after.toLong() <= it && next.hasMore == (after.toLong() < it)) { "INVALID_ARGUMENT" }
        }
        require(!next.hasMore || next.items.size == size) { "INVALID_ARGUMENT" }
        for (track in next.items) {
            require(track.id.sourceId == source && seen.add(track.id.value)) { "INVALID_ARGUMENT" }
            // The projection will be persisted by a future caller; no remote URI is safe by default.
            tracks += track.copy(artworkUrl = null, album = track.album?.copy(artworkUrl = null))
        }
        if (!next.hasMore) return tracks
    }
    error("INVALID_ARGUMENT")
}
