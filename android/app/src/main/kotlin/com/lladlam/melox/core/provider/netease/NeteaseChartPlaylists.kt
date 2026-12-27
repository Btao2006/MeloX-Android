package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.plugin.RankingSnapshotDecode

/** The existing chart screen consumes the complete, ordered playlist roster, not the standard
 * ranking page. Preserve duplicate rows and explicit empty snapshots; never invent playlists. */
internal fun completeNeteaseChartPlaylists(snapshot: RankingSnapshotDecode, source: SourceId): List<NeteasePlaylistSummary> {
    val complete = snapshot as? RankingSnapshotDecode.Complete ?: error("榜单不完整，请刷新")
    fun positiveId(raw: String) = requireNotNull(raw.toLongOrNull()?.takeIf { it > 0 && it.toString() == raw })
    return complete.items.map { item ->
        val row = requireNotNull(item.playlist)
        require(row.id == item.ranking.id && row.id.sourceId == source)
        NeteasePlaylistSummary(positiveId(row.id.value), row.title, row.artworkUrl, requireNotNull(row.trackCount),
            row.collectionType, row.creatorName.orEmpty(), row.creatorId?.let(::positiveId), requireNotNull(row.playCount),
            row.description, row.isSubscribed)
    }
}
