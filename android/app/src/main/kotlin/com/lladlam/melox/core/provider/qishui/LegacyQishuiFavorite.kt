package com.lladlam.melox.core.provider.qishui

import android.content.Context
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.plugin.ReviewedQishuiMedia

/** Old track IDs remain unchanged; once selected, a reviewed write never falls back to native dispatch. */
internal object LegacyQishuiFavorite {
    suspend fun <T> use(context: Context?, track: MusicTrack, current: () -> Boolean,
        action: suspend PluginMusicProvider.(MusicTrack, () -> Boolean) -> T): T? {
        val app = context ?: return null
        val binding = LegacyCarAdapter.favorites
        binding.initialize(app)
        if (!binding.enabled.value || !binding.accepts(track.id.value)) return null
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[binding.source] as? PluginMusicProvider ?: return null
        if (!binding.approved(plugin.archiveDigest) || !ReviewedQishuiMedia.authorized(plugin.manifest, plugin.archiveDigest) ||
            PluginCapability.Favorites !in plugin.manifest.capabilities) return null
        fun pinned() = current() && registry[binding.source] === plugin && binding.approved(plugin.archiveDigest)
        check(pinned()) { "CANCELLED" }
        val projected = MusicTrack(MusicResourceId(binding.source, track.id.value), track.title, emptyList())
        return plugin.action(projected, ::pinned).also { check(pinned()) { "CANCELLED" } }
    }

    fun pin(context: Context?, before: QishuiSession, session: () -> QishuiSession): () -> Boolean {
        val vault = context?.let { PluginAccountVault(it, LegacyCarAdapter.favorites.source) }
        val revision = QishuiSessionStore.carRevision()
        val stamp = vault?.sessionStamp()
        return {
            val selected = vault?.selected()
            session() == before && QishuiSessionStore.carRevision() == revision && vault?.sessionStamp() == stamp &&
                ReviewedQishuiMedia.acceptsTicket(selected, before.ticket, before.userId, before.ticketExpiresAt, System.currentTimeMillis())
        }
    }
}
