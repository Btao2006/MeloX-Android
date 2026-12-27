package com.lladlam.melox.core.provider.kuwo

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.provider.cappedPluginPageWindow

/** Details are ordered by upstream position; completeness may not be inferred from distinct tracks. */
internal suspend fun readKuwoLinkedPlaylistDetail(
    row: MusicPlaylistSummary,
    target: MusicPlaylistSummary,
    page: Int,
    size: Int,
    fetch: suspend (Int, Int) -> MusicPlaylistDetail,
): MusicPlaylistDetail {
    var summary = row
    var first = true
    val window = cappedPluginPageWindow(page, size, 100) { wire, width ->
        val part = fetch(wire, width)
        require(part.summary.id == target.id)
        if (first) {
            summary = row.copy(title = part.summary.title, artworkUrl = part.summary.artworkUrl ?: row.artworkUrl,
                creatorName = part.summary.creatorName ?: row.creatorName,
                trackCount = part.summary.trackCount ?: row.trackCount, description = part.summary.description ?: row.description,
                playCount = part.summary.playCount ?: row.playCount)
            first = false
        }
        MusicPage(part.tracks, wire, width, part.total, requireNotNull(part.hasMore))
    }
    return MusicPlaylistDetail(summary, window.items, window.total, window.hasMore, preservesRepeatedTracks = true)
}
