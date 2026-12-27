package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicHomeFeed

/** Request and result travel together, whether served by the reviewed catalog or the legacy source. */
internal data class GuestHomeRequest(val playlistLimit: Int, val newSongLimit: Int, val rankingLimit: Int) {
    fun projectReviewed(
        result: MusicHomeFeed,
        requireRequestedSections: Boolean,
        project: (MusicHomeFeed) -> MusicHomeFeed,
    ): MusicHomeFeed? {
        if (requireRequestedSections &&
            ((playlistLimit != 0 && result.recommendedPlaylists.isEmpty()) ||
                (newSongLimit != 0 && result.newSongs.isEmpty()) ||
                (rankingLimit != 0 && result.rankings.isEmpty()))
        ) return null
        return project(result)
    }

    /** A declined reviewed result selects the full native feed; errors still belong to the reader. */
    suspend fun select(
        reviewed: suspend (GuestHomeRequest) -> MusicHomeFeed?,
        native: suspend (GuestHomeRequest) -> MusicHomeFeed,
    ): MusicHomeFeed = reviewed(this) ?: native(this)
}
