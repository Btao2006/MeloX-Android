package com.lladlam.melox.core.provider.spotify

import android.content.Context
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding

internal object LegacySpotifyFavorites {
    val binding = Binding(MusicSource.Spotify, "org.melox.spotify", Regex("[A-Za-z0-9]{22}"),
        LegacySpotifySearch.catalogArchives, "legacy_favorites")

    suspend fun setFavorite(context: Context, track: MusicTrack, favorite: Boolean): Boolean {
        if (track.id.source != MusicSource.Spotify || !binding.accepts(track.id.value)) return false
        val mapped = track.copy(id = MusicResourceId(binding.source, track.id.value))
        return LegacySpotifySearch.writeScoped(context, binding, MusicCapability.Favorites) { current ->
            setFavorite(mapped, favorite, current)
        }
    }
}
