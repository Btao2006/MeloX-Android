package com.lladlam.melox.core.provider.spotify

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding

internal object LegacySpotifyLibrary {
    private fun route(key: String) = Binding(MusicSource.Spotify, "org.melox.spotify",
        Regex("[A-Za-z0-9]{22}"), setOf(LegacySpotifySearch.RELEASE_020) + LegacySpotifySearch.reviewed, key)
    val library = route("legacy_library")
    val favoriteImport = Binding(MusicSource.Spotify, "org.melox.spotify", Regex("[A-Za-z0-9]{22}"),
        LegacySpotifySearch.reviewed, "legacy_favorite_import")
    val edits = route("legacy_playlist_edits")

    // The old library prepends the virtual row outside the Spotify page window.
    // The plugin's userPlaylists consumes a slot, so request ordinary playlists instead.
    internal fun legacyPage(page: MusicPage<MusicPlaylistSummary>): MusicPage<MusicPlaylistSummary> =
        spotifyLibraryWithLikedSongs(page.copy(items = page.items.map {
            it.copy(id = LegacySpotifySearch.legacyId(it.id), isEditable = null)
        }))

    suspend fun playlists(context: Context, page: Int, size: Int): MusicPage<MusicPlaylistSummary>? {
        if (page < 1 || size !in 1..50) return null
        return LegacySpotifySearch.readScoped(context, library, MusicCapability.Playlists) { current ->
            legacyPage(playlists(page, size, current))
        }
    }

    suspend fun albums(context: Context, page: Int, size: Int): MusicPage<MusicAlbumSummary>? {
        if (page < 1 || size !in 1..50) return null
        return LegacySpotifySearch.readScoped(context, library, MusicCapability.Library) { current ->
            val result = savedAlbums(page, size, current)
            result.copy(items = result.items.map { album ->
                album.copy(id = LegacySpotifySearch.legacyId(album.id), artists = album.artists.map {
                    it.copy(id = it.id?.let(LegacySpotifySearch::legacyId))
                })
            })
        }
    }

    val members = Binding(MusicSource.Spotify, "org.melox.spotify", Regex("[A-Za-z0-9]{22}"),
        LegacySpotifySearch.reviewed, "legacy_playlist_members")

    suspend fun writable(context: Context, page: Int, size: Int): MusicPage<MusicPlaylistSummary>? {
        if (page < 1 || size !in 1..50) return null
        return LegacySpotifySearch.readScoped(context, edits, MusicCapability.PlaylistWrite) { guard ->
            require(archiveDigest in LegacySpotifySearch.reviewed)
            val result = writablePlaylists(page, size, guard)
            require(result.total != null)
            result.copy(items = result.items.map { it.copy(id = LegacySpotifySearch.legacyId(it.id)) })
        }
    }

    suspend fun artists(context: Context, page: Int, size: Int): MusicPage<MusicArtistSummary>? {
        if (page < 1 || size !in 1..50) return null
        return LegacySpotifySearch.readScoped(context, library, MusicCapability.Library) { guard ->
            require(archiveDigest in LegacySpotifySearch.reviewed)
            val result = followedArtists(page, size, guard)
            result.copy(items = result.items.map { it.copy(id = LegacySpotifySearch.legacyId(it.id)) })
        }
    }

    suspend fun unfollow(context: Context, row: MusicPlaylistSummary): Boolean {
        val target = target(row) ?: return false
        return LegacySpotifySearch.writeScoped(context, members, MusicCapability.PlaylistDelete) { guard ->
            deletePlaylist(target, guard)
        }
    }

    suspend fun remove(context: Context, row: MusicPlaylistSummary, member: String) {
        val target = requireNotNull(target(row))
        check(LegacySpotifySearch.writeScoped(context, members, MusicCapability.PlaylistRemoveMember) { guard ->
            removePlaylistMember(target, member, guard)
        }) { "Spotify 插件或账号已变更，请刷新歌单" }
    }

    suspend fun move(context: Context, row: MusicPlaylistSummary, member: String, anchor: String, before: Boolean) {
        val target = requireNotNull(target(row))
        check(LegacySpotifySearch.writeScoped(context, members, MusicCapability.PlaylistReorder) { guard ->
            movePlaylistMember(target, member, anchor, before, guard)
        }) { "Spotify 插件或账号已变更，请刷新歌单" }
    }

    suspend fun create(context: Context, name: String): MusicPlaylistSummary? {
        if (name.isBlank() || name.length > 1024) return null
        var created: MusicPlaylistSummary? = null
        val sent = LegacySpotifySearch.writeScoped(context, edits, MusicCapability.PlaylistCreate) { current ->
            val result = createPlaylist(name, current)
            created = result.copy(id = LegacySpotifySearch.legacyId(result.id))
        }
        return if (sent) checkNotNull(created) else null
    }

    internal fun target(row: MusicPlaylistSummary): MusicPlaylistSummary? {
        if (row.id.sourceId.builtIn != edits.legacy || !edits.accepts(row.id.value) || row.isEditable != true) return null
        return row.copy(id = MusicResourceId(edits.source, row.id.value))
    }

    suspend fun append(context: Context, track: MusicTrack, row: MusicPlaylistSummary): Boolean {
        val target = target(row) ?: return false
        if (track.id.sourceId.builtIn != edits.legacy || !edits.accepts(track.id.value)) return false
        val mapped = track.copy(id = MusicResourceId(edits.source, track.id.value))
        return LegacySpotifySearch.writeScoped(context, edits, MusicCapability.PlaylistWrite) { current ->
            addTrackToPlaylist(mapped, target, current)
        }
    }

    suspend fun rename(context: Context, row: MusicPlaylistSummary, name: String): Boolean {
        val target = target(row) ?: return false
        if (name.isBlank() || name.length > 1024) return false
        return LegacySpotifySearch.writeScoped(context, edits, MusicCapability.PlaylistRename) { current ->
            renamePlaylist(target, name, current)
        }
    }
}
