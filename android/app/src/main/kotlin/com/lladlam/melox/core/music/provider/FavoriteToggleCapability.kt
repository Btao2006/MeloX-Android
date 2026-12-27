package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicTrack

/**
 * Optional provider-owned favorite interaction. The provider keeps its account/ownership
 * guard through the read and the one write, using the same authorization as setFavorite.
 * Implementing this type does not grant a plugin the Favorites permission.
 */
interface FavoriteToggleCapability : FavoriteCapability {
    suspend fun toggleFavorite(track: MusicTrack): Boolean
}

/** Dispatch once. A failed scoped interaction must not retry through the legacy write path. */
internal suspend fun FavoriteCapability.toggleSystemControlFavorite(
    track: MusicTrack,
    metadataFavorite: () -> Boolean,
): Boolean {
    if (this is FavoriteToggleCapability) return toggleFavorite(track)
    val liked = if (this is FavoriteStateCapability) isFavorite(track) else metadataFavorite()
    return (!liked).also { setFavorite(track, it) }
}
