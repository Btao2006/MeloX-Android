package com.lladlam.melox.core.provider.qishui

import android.content.Context
import com.lladlam.melox.core.music.model.MusicHomeFeed
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class LegacyQishuiHome(private val context: Context, private val session: () -> QishuiSession) {
    suspend fun load(limit: Int): MusicHomeFeed? = withContext(Dispatchers.IO) {
        binding.initialize(context)
        if (!binding.enabled.value || limit !in 1..50) return@withContext null
        val snapshot = session()
        if (snapshot.isLoggedIn) return@withContext null
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[binding.source] as? PluginMusicProvider ?: return@withContext null
        fun current() = binding.approved(plugin.archiveDigest) && registry[binding.source] === plugin && session() == snapshot
        if (!plugin.supports(MusicCapability.HomeRecommendations) || !current()) return@withContext null
        try {
            val result = plugin.homeFeed(limit, 0, 0, ::current)
            val playlists = result.recommendedPlaylists.map { playlist ->
                require(playlist.id.sourceId == binding.source && binding.accepts(playlist.id.value))
                playlist.copy(id = MusicResourceId(MusicSource.Qishui, playlist.id.value), isEditable = false)
            }
            MusicHomeFeed(recommendedPlaylists = playlists).takeIf { playlists.isNotEmpty() && current() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        val binding = Binding(MusicSource.Qishui, "org.melox.qishui", Regex("[1-9][0-9]{0,31}"),
            setOf(LegacyQishuiSearch.PLAYBACK_DIGEST) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Qishui), "legacy_guest_home")
    }
}
