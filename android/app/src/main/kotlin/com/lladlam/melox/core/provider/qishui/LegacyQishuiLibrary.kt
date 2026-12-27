package com.lladlam.melox.core.provider.qishui

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object LegacyQishuiLibrary {
    val binding = Binding(MusicSource.Qishui, "org.melox.qishui", Regex("[1-9][0-9]{0,31}"),
        ReviewedMigrationPackages.approved(MusicSource.Qishui), "legacy_pc_library")
    fun eligible(session: QishuiSession) = session.ticket.isBlank() && session.sessionId.isNotBlank() && session.userId.isNotBlank()

    private suspend fun <T> read(context: Context?, session: () -> QishuiSession,
        fetch: suspend PluginMusicProvider.(MusicAccountSummary, () -> Boolean) -> T): SelectedCatalogRead<T> {
        val app = context ?: return SelectedCatalogRead.NotSelected
        binding.initialize(app)
        if (!binding.enabled.value) return SelectedCatalogRead.NotSelected
        return withContext(Dispatchers.IO) {
            val legacy = session()
            // This switch only governs PC sessions. A car ticket retains its own route.
            if (legacy.ticket.isNotBlank()) return@withContext SelectedCatalogRead.NotSelected
            if (!eligible(legacy)) return@withContext SelectedCatalogRead.Failed
            val registry = MeloXMusicProviders.pluginsOnly
            val plugin = registry[binding.source] as? PluginMusicProvider ?: return@withContext SelectedCatalogRead.Failed
            if (!binding.approved(plugin.archiveDigest) || !plugin.supports(MusicCapability.Library))
                return@withContext SelectedCatalogRead.Failed
            val vault = PluginAccountVault(app, binding.source)
            val stamp = vault.sessionStamp() ?: return@withContext SelectedCatalogRead.Failed
            val lease = vault.lease(plugin.archiveDigest) ?: return@withContext SelectedCatalogRead.Failed
            if (lease.linkedFingerprint == null || lease.policy != plugin.manifest.authentication || lease.token != legacy.sessionId)
                return@withContext SelectedCatalogRead.Failed
            fun current() = lease.current() && legacy == session() && registry[binding.source] === plugin &&
                binding.approved(plugin.archiveDigest) && vault.sessionStamp() == stamp
            selectedCatalogRead(::current) {
                val profile = checkNotNull(plugin.accountSummary(::current))
                check(current() && profile.id == legacy.userId)
                plugin.fetch(profile, ::current)
            }
        }
    }
    suspend fun account(context: Context?, session: () -> QishuiSession) = read(context, session) { profile, _ ->
        MusicAccountSummary(binding.legacy, profile.id, profile.displayName, subtitle = profile.subtitle)
    }
    suspend fun playlists(context: Context?, session: () -> QishuiSession, page: Int, size: Int): SelectedCatalogRead<MusicPage<MusicPlaylistSummary>> {
        require(page >= 1 && size in 1..100) { "INVALID_ARGUMENT" }
        return read(context, session) { _, guard ->
            val result = userPlaylists(page, size, guard)
            result.copy(items = result.items.map { row ->
                require(row.id.sourceId == binding.source && binding.accepts(row.id.value))
                row.copy(id = MusicResourceId(binding.legacy, row.id.value), isEditable = null)
            })
        }
    }
}
