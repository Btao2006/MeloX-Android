package com.lladlam.melox.core.download

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.CancellationException

/** Only transport changes; the task, downloaded track and lyrics keep their original identities. */
internal data class ReviewedDownloadRoute(
    val provider: PluginMusicProvider,
    val resolution: PlaybackResolution.Playable,
    val current: () -> Boolean,
)

internal object ReviewedMediaRoutes {
    private fun binding(source: MusicSource, suffix: String, pattern: String) = Binding(source, "org.melox.$suffix",
        Regex(pattern), ReviewedMigrationPackages.approved(source), "legacy_downloads")
    val bindings = listOf(
        binding(MusicSource.Netease, "netease", "[1-9][0-9]{0,18}"),
        binding(MusicSource.QQMusic, "qqmusic", "[A-Za-z0-9]{1,64}"),
        binding(MusicSource.Kugou, "kugou", "[A-Fa-f0-9]{32}"),
        binding(MusicSource.KugouLite, "kugou-lite", "[A-Fa-f0-9]{32}"),
        binding(MusicSource.Kuwo, "kuwo", "[1-9][0-9]{0,19}"),
        binding(MusicSource.Qishui, "qishui", "[1-9][0-9]{0,31}"),
        binding(MusicSource.Bilibili, "bilibili", "BV[A-Za-z0-9]{10}:[1-9][0-9]{0,15}"),
    )

    internal fun mapped(route: Binding, track: MusicTrack): MusicTrack? {
        if (route.legacy != track.id.sourceId.builtIn || !route.accepts(track.id.value) ||
            track.availability != TrackAvailability.Playable && track.availability != TrackAvailability.Unknown) return null
        val extra = when (val meta = track.providerMetadata) {
            is ProviderTrackMetadata.QQMusic -> {
                if (route.legacy != MusicSource.QQMusic || meta.songMid != track.id.value) return null
                meta.mediaMid?.takeIf(route::accepts)
            }
            is ProviderTrackMetadata.Kugou -> {
                if (route.legacy !in setOf(MusicSource.Kugou, MusicSource.KugouLite) || !track.id.value.equals(meta.hash, true)) return null
                meta.albumAudioId?.takeIf { it > 0 }?.toString()
            }
            is ProviderTrackMetadata.Bilibili -> {
                if (route.legacy != MusicSource.Bilibili || track.id.value != "${meta.bvid}:${meta.cid}") return null
                null
            }
            else -> null
        }
        return track.copy(id = MusicResourceId(route.source, track.id.value), albumTrackId = extra)
    }

    /** Stable task identity, not an authorization grant. Never persist raw session data. */
    fun taskScope(context: Context, source: MusicSource): String? {
        val route = bindings.firstOrNull { it.legacy == source }
        val stamp = legacyProviderCatalog.reviewedMediaAccount(context, source)?.captureTaskStamp?.invoke() ?: return null
        route?.initialize(context)
        val selected = if (route != null && route.enabled.value) PluginAccountVault(context, route.source).sessionStamp().orEmpty() else ""
        return stamp(selected)
    }

    suspend fun resolve(context: Context, track: MusicTrack, quality: AudioQualityTier,
        playback: Binding? = null): ReviewedDownloadRoute? {
        val route = playback ?: bindings.firstOrNull { it.legacy == track.id.sourceId.builtIn } ?: return null
        route.initialize(context)
        if (!route.enabled.value) return null
        val item = mapped(route, track) ?: return null
        val registry = MeloXMusicProviders.create(context)
        val plugin = registry[route.source] as? PluginMusicProvider ?: return null
        val operation = if (playback != null) MusicCapability.Playback else MusicCapability.Download
        if (!route.approved(plugin.archiveDigest) || !plugin.supports(operation)) return null
        val vault = PluginAccountVault(context, route.source)
        val stamp = vault.sessionStamp()
        val identity = legacyProviderCatalog.reviewedMediaAccount(context, route.legacy) ?: return null
        val sameAccount = bindMediaAccountGuard(
            hasSelection = !stamp?.substringBefore('\n').isNullOrBlank(), unlinked = identity.bindUnlinked,
            lease = { vault.lease(plugin.archiveDigest)?.takeIf {
                it.linkedFingerprint != null && it.policy == plugin.manifest.authentication
            } },
            current = { it.current() }, matches = identity.matchesLinked,
        ) ?: return null
        if (!sameAccount()) return null
        fun current() = registry[route.source] === plugin && route.approved(plugin.archiveDigest) &&
            vault.sessionStamp() == stamp && sameAccount()
        val result = try {
            if (playback == null) plugin.resolveDownload(item, quality, ::current)
            else plugin.resolvePlayback(item, quality, ::current)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            check(current()) { "DOWNLOAD_ACCOUNT_CHANGED" }
            return null
        }
        check(current()) { "DOWNLOAD_ACCOUNT_CHANGED" }
        if (result !is PlaybackResolution.Playable || result.credentialReference != null || result.requestedQuality != quality) return null
        val actual = result.actualQuality ?: return null
        if (actual.ordinal > quality.ordinal || result.expiresAtEpochMs?.let { it <= System.currentTimeMillis() } == true) return null
        return ReviewedDownloadRoute(plugin, result) { current() && result.nativeMediaCurrent?.invoke() != false }
    }
}
