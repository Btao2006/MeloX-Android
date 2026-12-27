package com.lladlam.melox.core.provider.spotify

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource

internal fun spotifyLikedSongsPlaylist() = MusicPlaylistSummary(
    id = MusicResourceId(MusicSource.Spotify, "liked-songs"),
    title = "Liked songs",
    isEditable = false,
)

/** A local saved-tracks row is not an upstream playlist and never consumes a paging slot. */
internal fun spotifyLibraryWithLikedSongs(page: MusicPage<MusicPlaylistSummary>): MusicPage<MusicPlaylistSummary> =
    page.copy(
        items = if (page.page == 1) listOf(spotifyLikedSongsPlaylist()) + page.items else page.items,
        total = page.total?.let { require(it in 0 until Long.MAX_VALUE); it + 1 },
    )
