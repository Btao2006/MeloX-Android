package com.lladlam.melox.core.provider.kugou

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding

/** Never retry a worker mutation through the native writer. Native listid is not global_collection_id. */
internal class LegacyKugouWriter(private val context: Context?, private val source: MusicSource,
    private val session: () -> KugouSession) {
    companion object {
        private fun route(source: MusicSource, suffix: String) = Binding(source, "org.melox.$suffix",
            Regex("[1-9][0-9]{0,18}"), ReviewedMigrationPackages.approved(source), "legacy_playlist_append")
        val routes = listOf(route(MusicSource.Kugou, "kugou"), route(MusicSource.KugouLite, "kugou-lite"))
    }
    private suspend fun <T : Any> scoped(before: KugouSession,
        action: suspend PluginMusicProvider.(Binding, () -> Boolean) -> T): T? {
        val app = context ?: return null
        val route = routes.single { it.legacy == source }
        route.initialize(app)
        if (!route.enabled.value) return null
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[route.source] as? PluginMusicProvider ?: return null
        if (!route.approved(plugin.archiveDigest)) return null
        check(plugin.supports(MusicCapability.PlaylistWrite) && before.isLoggedIn &&
            before.platform.isLite == (source == MusicSource.KugouLite))
        val vault = PluginAccountVault(app, route.source)
        val lease = checkNotNull(vault.lease(plugin.archiveDigest)) { "请重新关联酷狗账号" }
        check(lease.linkedFingerprint != null && lease.policy == plugin.manifest.authentication &&
            lease.fields["userid"] == before.userId.toString() && lease.fields["token"] == before.token &&
            lease.fields["mid"] == before.mid && lease.fields["dfid"] == before.dfid.ifBlank { "-" })
        fun current() = registry[route.source] === plugin && route.approved(plugin.archiveDigest) &&
            vault.sessionStamp() == lease.selectionStamp && lease.current() && session() == before
        check(current())
        return plugin.action(route, ::current).also { check(current()) { "账号或插件已更换，请刷新歌单" } }
    }
    suspend fun writable(before: KugouSession, page: Int, size: Int) = scoped(before) { route, guard ->
        val result = writablePlaylists(page, size, guard)
        result.copy(items = result.items.map {
            require(it.isEditable == true && it.id.sourceId == route.source && route.accepts(it.id.value))
            it.copy(id = MusicResourceId(source, it.id.value))
        })
    }
    suspend fun append(before: KugouSession, track: MusicTrack, playlist: MusicPlaylistSummary) = scoped(before) { route, guard ->
        require(track.id.sourceId.builtIn == source && playlist.id.sourceId.builtIn == source && route.accepts(playlist.id.value))
        require(playlist.isEditable != false && track.id.value.matches(Regex("[a-fA-F0-9]{32}")))
        val meta = track.providerMetadata as? ProviderTrackMetadata.Kugou
        require(meta == null || track.id.value.equals(meta.hash, ignoreCase = true))
        val albumId = meta?.albumId ?: track.album?.id?.takeIf { it.sourceId.builtIn == source }?.value
        val mapped = track.copy(id = MusicResourceId(route.source, track.id.value),
            album = track.album?.copy(id = albumId?.let { MusicResourceId(route.source, it) }),
            albumTrackId = meta?.albumAudioId?.takeIf { it > 0 }?.toString())
        addTrackToPlaylist(mapped, playlist.copy(id = MusicResourceId(route.source, playlist.id.value), isEditable = true), guard)
        true
    } == true
}
