package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicRankingSummary

/** Page the same chart shelves as the native home, without fetching the home feed itself. */
internal class YouTubeRankingDirectory {
    private val snapshots = YouTubeCursorPager<MusicRankingSummary> { it.id.value }

    suspend fun page(scope: String, page: Int, size: Int,
        reviewed: suspend () -> MusicPage<MusicRankingSummary>?,
        native: suspend () -> List<MusicRankingSummary>,
    ): MusicPage<MusicRankingSummary> {
        require(page in 1..100 && size in 1..100)
        return reviewed() ?: snapshots.page(scope, page, size,
            first = { YouTubeCursorPager.Batch(native(), null) },
            next = { error("native chart snapshot has no cursor") },
        )
    }
}
