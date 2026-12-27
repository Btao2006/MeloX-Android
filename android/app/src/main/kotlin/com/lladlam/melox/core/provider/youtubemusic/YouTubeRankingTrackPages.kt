package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicTrack

/** Unlike directory rows, positions inside a chart are not unique track IDs. */
internal class YouTubeRankingTrackPages {
    private val snapshots = YouTubeCursorPager<MusicTrack> { null }

    suspend fun page(scope: String, page: Int, size: Int, verifyScope: () -> Unit, load: suspend () -> List<MusicTrack>): MusicPage<MusicTrack> =
        snapshots.page(scope, page, size,
            first = { YouTubeCursorPager.Batch(load().also { verifyScope() }, null) },
            next = { error("native chart snapshot has no cursor") },
        ).also { verifyScope() }
}
