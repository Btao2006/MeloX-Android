package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicHomeFeed
import com.lladlam.melox.core.music.model.MusicRankingSummary
import kotlinx.coroutines.CancellationException

/** Media shelves and chart shelves use distinct native reads; never fetch an unrequested one. */
internal suspend fun readYouTubeHomeShelves(playlistLimit: Int, songLimit: Int, chartLimit: Int,
    reviewed: suspend () -> MusicHomeFeed?, media: suspend () -> MusicHomeFeed,
    charts: suspend () -> List<MusicRankingSummary>,
): MusicHomeFeed {
    if (playlistLimit <= 0 && songLimit <= 0 && chartLimit <= 0) return MusicHomeFeed()
    reviewed()?.let { return it }
    val home = if (playlistLimit > 0 || songLimit > 0) media() else MusicHomeFeed()
    val rankings = if (chartLimit <= 0) emptyList() else try {
        charts().take(chartLimit)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList() // retain native home's optional charts behavior
    }
    return MusicHomeFeed(home.recommendedPlaylists.take(playlistLimit.coerceAtLeast(0)),
        home.newSongs.take(songLimit.coerceAtLeast(0)), rankings)
}
