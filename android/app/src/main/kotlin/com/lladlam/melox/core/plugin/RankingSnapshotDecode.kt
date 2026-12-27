package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicRankingSummary

/** A successful decode checks shape, not archive trust or upstream completeness. */
internal sealed interface RankingSnapshotDecode {
    data object Absent : RankingSnapshotDecode
    data object Invalid : RankingSnapshotDecode
    data class Complete(val items: List<RankingSnapshotItem>) : RankingSnapshotDecode
}

/** A ranking does not have to be backed by a playlist. Any supplied projection is read-only. */
internal data class RankingSnapshotItem(val ranking: MusicRankingSummary, val playlist: MusicPlaylistSummary?)
