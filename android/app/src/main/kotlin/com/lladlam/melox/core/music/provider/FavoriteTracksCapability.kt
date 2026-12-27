package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicTrack

/** Read the active account's favorite tracks without guessing a playlist by title. */
interface FavoriteTracksCapability {
    suspend fun favoriteTracks(): List<MusicTrack>
}

/** Prefer the account's own collection. An empty result or error is not a reason to guess. */
internal suspend fun MusicProvider.favoriteTracksForImport(): List<MusicTrack> {
    if (this is FavoriteTracksCapability) return favoriteTracks()
    val library = this as? UserLibraryCapability ?: error("$displayName 当前不提供个人音乐库")
    val playlists = this as? PlaylistCapability ?: error("$displayName 当前不提供歌单读取")
    val candidates = loadAllMusicPages(key = { it.id }) { page -> library.userPlaylists(page = page, pageSize = 100) }
    val liked = candidates.firstOrNull { isLikedPlaylist(it.title) }
        ?: error("未找到「我喜欢」或「Liked songs」歌单")
    return playlists.loadAllPlaylistTracks(liked, pageSize = 200).tracks
}

private fun isLikedPlaylist(title: String): Boolean {
    val value = title.trim().lowercase()
    return value in setOf(
        "我喜欢",
        "我喜欢的音乐",
        "喜欢的音乐",
        "我的喜欢",
        "我的收藏",
        "liked songs",
        "liked",
        "favorites",
        "favourites",
        "my favorites",
        "favorite songs",
    ) || value.contains("liked songs") || value.contains("我喜欢的音乐")
}
