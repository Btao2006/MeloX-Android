package com.lladlam.melox.core.provider.spotify

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding

internal object LegacySpotifyDetails {
    private const val LikedSongs = "liked-songs"
    val binding = Binding(MusicSource.Spotify, "org.melox.spotify", Regex("[A-Za-z0-9]{22}|liked-songs"),
        LegacySpotifySearch.catalogArchives, "legacy_catalog_details")

    suspend fun playlist(context: Context, original: MusicPlaylistSummary, page: Int, size: Int) =
        detail(context, original.id, page, size, MusicCapability.Playlists) { id, current ->
            val result = playlistDetail(original.copy(id = id), page, size, current)
            val reviewed = archiveDigest in LegacySpotifySearch.reviewed
            val summary = result.summary.copy(id = original.id, isEditable = if (reviewed) result.summary.isEditable else original.isEditable)
            LegacySpotifyLibrary.members.initialize(context)
            val members = result.memberIds?.takeIf { summary.isEditable == true &&
                LegacySpotifyLibrary.members.approved(archiveDigest) && it.size == result.tracks.size }
            result.copy(summary = if (id.value == LikedSongs) summary.copy(title = "Liked songs") else summary,
                tracks = result.tracks.map(LegacySpotifySearch::legacyTrack), memberIds = members)
        }

    suspend fun album(context: Context, original: MusicAlbumSummary, page: Int, size: Int) =
        detail(context, original.id, page, size, MusicCapability.Albums) { id, current ->
            val result = albumDetail(original.copy(id = id), page, size, current)
            result.copy(summary = result.summary.copy(id = original.id, artists = result.summary.artists.map { artist ->
                artist.copy(id = artist.id?.let(LegacySpotifySearch::legacyId))
            }), tracks = result.tracks.map(LegacySpotifySearch::legacyTrack))
        }

    suspend fun artist(context: Context, original: MusicArtistSummary, page: Int, size: Int) =
        detail(context, original.id, page, size, MusicCapability.Artists) { id, current ->
            val result = artistDetail(original.copy(id = id), page, size, current)
            result.copy(summary = result.summary.copy(id = original.id), tracks = result.tracks.map(LegacySpotifySearch::legacyTrack))
        }

    private suspend fun <T> detail(
        context: Context, id: MusicResourceId, page: Int, size: Int, capability: MusicCapability,
        read: suspend PluginMusicProvider.(MusicResourceId, () -> Boolean) -> T,
    ): T? {
        if (id.sourceId.builtIn != MusicSource.Spotify || !binding.accepts(id.value) || page < 1 || size !in 1..50) return null
        if (id.value == LikedSongs && capability != MusicCapability.Playlists) return null
        return LegacySpotifySearch.readScoped(context, binding, capability) { current ->
            read(MusicResourceId(binding.source, id.value), current)
        }
    }
}
