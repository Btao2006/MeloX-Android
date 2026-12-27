package com.lladlam.melox.core.provider.qqmusic

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.plugin.ReviewedQQPlaylistWrite
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class LegacyQQPlaylistWrite(private val context: Context?, private val session: () -> QQMusicSession) {
    private suspend fun <T> scoped(route: Binding = ReviewedQQPlaylistWrite.binding, capability: MusicCapability = MusicCapability.PlaylistWrite,
        before: QQMusicSession? = null, action: suspend PluginMusicProvider.(() -> Boolean) -> T): T? = withContext(Dispatchers.IO) {
        val app = context ?: return@withContext null
        route.initialize(app)
        if (!route.enabled.value) return@withContext null
        val expected = before ?: session()
        check(session() == expected) { "CANCELLED" }
        if (!expected.isLoggedIn) return@withContext null
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[route.source] as? PluginMusicProvider ?: return@withContext null
        if (!route.approved(plugin.archiveDigest) || !plugin.supports(capability)) return@withContext null
        val vault = PluginAccountVault(app, route.source)
        val lease = vault.lease(plugin.archiveDigest) ?: return@withContext null
        if (lease.linkedFingerprint == null || lease.policy != plugin.manifest.authentication ||
            lease.fields["uin"] != expected.uin || lease.fields["qm_keyst"] != expected.musicKey) return@withContext null
        fun current() = session() == expected && registry[route.source] === plugin && route.approved(plugin.archiveDigest) &&
            vault.sessionStamp() == lease.selectionStamp && lease.current()
        check(current()) { "CANCELLED" }
        plugin.action(::current).also { check(current()) { "CANCELLED" } }
    }

    suspend fun favoriteState(track: MusicTrack, before: QQMusicSession): Boolean? =
        scoped(LegacyQQFavorite.binding, MusicCapability.Favorites, before) { current ->
            isFavorite(track.copy(id = MusicResourceId(sourceId, track.id.value)), current)
        }

    suspend fun setFavorite(track: MusicTrack, favorite: Boolean, before: QQMusicSession): Boolean =
        scoped(LegacyQQFavorite.binding, MusicCapability.Favorites, before) { current ->
            setFavorite(track.copy(id = MusicResourceId(sourceId, track.id.value)), favorite, current)
            true
        } == true

    suspend fun writable(page: Int, size: Int): MusicPage<MusicPlaylistSummary> {
        require(page > 0 && size in 1..100) { "INVALID_ARGUMENT" }
        return scoped { current ->
            val result = writablePlaylists(page, size, current)
            result.copy(items = result.items.map { row ->
                require(row.id.sourceId == sourceId && QQMusicPlaylistWriteBoundary.acceptsPlaylist(row.id.value) && row.playlistWriteScope != null)
                row.copy(id = MusicResourceId(MusicSource.QQMusic, row.id.value), isEditable = true)
            })
        } ?: MusicPage(emptyList(), page, size, 0, false)
    }

    suspend fun append(track: MusicTrack, playlist: MusicPlaylistSummary) {
        require(track.id.sourceId.builtIn == MusicSource.QQMusic && playlist.id.sourceId.builtIn == MusicSource.QQMusic &&
            QQMusicPlaylistWriteBoundary.acceptsPlaylist(playlist.id.value) && QQMusicPlaylistWriteBoundary.acceptsTrack(track.id.value) &&
            playlist.isEditable == true && playlist.playlistWriteScope != null) { "NOT_FOUND" }
        val done = scoped { current ->
            addTrackToPlaylist(track.copy(id = MusicResourceId(sourceId, track.id.value)),
                playlist.copy(id = MusicResourceId(sourceId, playlist.id.value)), current)
            true
        }
        check(done == true) { "LOGIN_REQUIRED" }
    }

    suspend fun remove(playlist: MusicPlaylistSummary, member: String) {
        require(playlist.id.sourceId.builtIn == MusicSource.QQMusic && playlist.isEditable == true &&
            QQMusicPlaylistWriteBoundary.acceptsPlaylist(playlist.id.value) && QQMusicPlaylistWriteBoundary.acceptsMember(member)) { "NOT_FOUND" }
        val done = scoped(ReviewedQQPlaylistWrite.removal, MusicCapability.PlaylistRemoveMember) { current ->
            removePlaylistMember(playlist.copy(id = MusicResourceId(sourceId, playlist.id.value)), member, current)
            true
        }
        check(done == true) { "LOGIN_REQUIRED" }
    }
}
