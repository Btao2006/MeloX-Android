package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicRankingSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack

/** A native chart row projects tracks lazily so its directory preview does not decode its tail. */
internal data class YouTubeChartShelf(val title: String, val tracks: Sequence<MusicTrack>)

/** Temporary native fallback; directory, home and detail consume domain models only. */
internal class LegacyYouTubeChartCatalog(private val load: suspend () -> List<YouTubeChartShelf>) {
    suspend fun summaries(): List<MusicRankingSummary> = load().mapNotNull { shelf ->
        val preview = shelf.tracks.take(3).toList()
        if (preview.isEmpty()) null else MusicRankingSummary(
            id = MusicResourceId(MusicSource.YouTubeMusic, shelf.title),
            title = shelf.title,
            artworkUrl = preview.first().artworkUrl,
            previewTracks = preview,
        )
    }

    suspend fun tracks(title: String, verifyScope: () -> Unit): List<MusicTrack> {
        val shelf = load().firstOrNull { it.title == title }
            ?: error("这个榜单已经不在 YouTube Music 的排行里")
        verifyScope()
        return shelf.tracks.toList()
    }
}
