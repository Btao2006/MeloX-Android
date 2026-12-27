package com.lladlam.melox.core.provider.jellyfin

import android.content.Context
import com.lladlam.melox.core.download.ReviewedDownloadRoute
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.orCompatibility
import com.lladlam.melox.core.music.provider.selectedPluginRead
import com.lladlam.melox.core.plugin.PluginLan
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.plugin.PluginPackageTrust
import com.lladlam.melox.playback.LegacyPluginPlayback
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object LegacyJellyfinSearch {
    private const val JELLYFIN_012_SHA = "f8425a680f1070c7817eb471eb823cfc2b8cd9997c841b73fed02c14ddcf5b96"
    private const val JELLYFIN_013_SHA = "d4ad98bcd0f98bcee9605facf899b2c8b28a9be19838aa8cb2978bb9e59bb71f"
    private const val JELLYFIN_014_SHA = "8db3db14eab3fe17e108b978a0c55990141a6793d06ea643cfa43b071e344b4f"
    private val reviewed = com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Jellyfin)
    private val trustedDigests = setOf(JELLYFIN_012_SHA, JELLYFIN_013_SHA, JELLYFIN_014_SHA) + reviewed
    val binding = LegacyPluginPlayback.Binding(
        MusicSource.Jellyfin, "org.melox.jellyfin", Regex("[A-Za-z0-9_-]{1,128}"),
        trustedDigests + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.catalogReads(MusicSource.Jellyfin),
        preferenceSuffix = "legacy_catalog_search",
    )

    val favorites = LegacyPluginPlayback.Binding(
        binding.legacy, "org.melox.jellyfin", Regex("[A-Za-z0-9_-]{1,128}"),
        trustedDigests = trustedDigests, preferenceSuffix = "legacy_favorite_write",
    )

    val playlistWrites = LegacyPluginPlayback.Binding(
        binding.legacy, "org.melox.jellyfin", Regex("[A-Za-z0-9_-]{1,128}"),
        trustedDigests, preferenceSuffix = "legacy_playlist_write",
    )

    val playback = LegacyPluginPlayback.Binding(
        binding.legacy, "org.melox.jellyfin", Regex("[A-Za-z0-9_-]{1,128}"),
        trustedDigests,
    )

    val downloads = LegacyPluginPlayback.Binding(
        binding.legacy, "org.melox.jellyfin", Regex("[A-Za-z0-9_-]{1,128}"),
        setOf(JELLYFIN_014_SHA) + reviewed, preferenceSuffix = "legacy_downloads",
    )

    suspend fun resolveDownload(context: Context, track: MusicTrack, quality: AudioQualityTier): ReviewedDownloadRoute? {
        if (track.id.sourceId.builtIn != downloads.legacy || !downloads.accepts(track.id.value)) return null
        downloads.initialize(context)
        if (!downloads.enabled.value) return null
        val snapshot = JellyfinSessionStore.snapshot(context) ?: return null
        val legacy = JellyfinSessionStore.decode(snapshot)
        return readScoped(context, downloads, { legacy }, MusicCapability.Download,
            sessionCurrent = { JellyfinSessionStore.snapshot(context) == snapshot }) { plugin, current ->
            val result = plugin.resolveDownload(track.copy(id = pluginId(track.id)), quality, current)
                as? PlaybackResolution.Playable ?: return@readScoped null
            if (result.credentialReference != "active") return@readScoped null
            ReviewedDownloadRoute(plugin, result, current)
        }
    }

    val lyrics = LegacyPluginPlayback.Binding(
        binding.legacy, "org.melox.jellyfin", Regex("[A-Za-z0-9_-]{1,128}"),
        setOf(JELLYFIN_014_SHA) + reviewed, preferenceSuffix = "legacy_lyrics",
    )

    internal fun hasExplicitFavoriteState(digest: String) = digest == JELLYFIN_013_SHA || digest == JELLYFIN_014_SHA || digest in reviewed

    fun isJellyfin(source: SourceId?) =
        source?.builtIn == binding.legacy || source == binding.source

    /** The same item ID can refer to different lyrics on two private libraries. */
    fun lyricsCacheScope(context: Context, id: MusicResourceId): String {
        if (!isJellyfin(id.sourceId)) return ""
        val builtIn = id.sourceId.builtIn == binding.legacy
        val legacyStamp = if (builtIn) JellyfinSessionStore.snapshot(context) else null
        if (builtIn) lyrics.initialize(context)
        val plugin = if (!builtIn || (lyrics.enabled.value && lyrics.accepts(id.value))) {
            (MeloXMusicProviders.pluginsOnly[lyrics.source] as? PluginMusicProvider)?.takeIf {
                it.supports(MusicCapability.Lyrics) && (!builtIn || lyrics.approved(it.archiveDigest))
            }
        } else null
        val lan = plugin?.let { runCatching { PluginLan(context, it.manifest).stamp() }.getOrNull() }
        return lyricsScopeFingerprint(legacyStamp, plugin?.archiveDigest, lan?.first?.toString(), lan?.second)
    }

    internal fun lyricsScopeFingerprint(legacy: String?, archive: String?, origin: String?, account: String?): String =
        PluginPackageTrust.sha256(listOf(legacy, archive, origin, account).joinToString("") {
            if (it == null) "-:" else "${it.length}:$it"
        }.toByteArray(Charsets.UTF_8))

    internal fun sameLibrary(legacy: JellyfinSession, pluginUser: String, pluginBase: String?): Boolean {
        if (!legacy.isLoggedIn || legacy.userId != pluginUser) return false
        val old = legacy.baseUrl.toHttpUrlOrNull() ?: return false
        val current = pluginBase?.toHttpUrlOrNull() ?: return false
        return old == current && old.username.isEmpty() && old.password.isEmpty() &&
            old.query == null && old.fragment == null
    }

    fun legacyId(id: MusicResourceId): MusicResourceId {
        require(id.sourceId == binding.source && binding.accepts(id.value))
        return MusicResourceId(binding.legacy, id.value)
    }

    fun pluginId(id: MusicResourceId): MusicResourceId {
        require(id.sourceId.builtIn == binding.legacy && binding.accepts(id.value))
        return MusicResourceId(binding.source, id.value)
    }

    fun legacyTrack(track: MusicTrack): MusicTrack = track.copy(
        id = legacyId(track.id),
        artists = track.artists.map { it.copy(id = it.id?.let(::legacyId)) },
        album = track.album?.let { it.copy(id = it.id?.let(::legacyId)) },
    )

    internal data class DetailWindow(val pages: IntRange, val width: Int, val skip: Int, val take: Int)

    /** Use at most three aligned wire pages, including odd legacy sizes above the wire cap. */
    internal fun detailWindow(page: Int, size: Int): DetailWindow {
        require(page > 0 && size in 1..200)
        val width = size.coerceAtMost(100)
        val start = (page - 1L) * size
        val first = start / width + 1
        val last = (start + size - 1) / width + 1
        require(last <= Int.MAX_VALUE)
        return DetailWindow(first.toInt()..last.toInt(), width, (start % width).toInt(), size)
    }

    suspend fun write(
        context: Context?,
        route: LegacyPluginPlayback.Binding,
        legacy: JellyfinSession,
        session: () -> JellyfinSession,
        capability: MusicCapability,
        sessionCurrent: ((JellyfinSession) -> Boolean)? = null,
        send: suspend (PluginMusicProvider, () -> Boolean) -> Unit,
    ): Boolean {
        if (context == null) return false
        route.initialize(context)
        if (!route.enabled.value) return false
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[route.source] as? PluginMusicProvider ?: return false
        if (!route.approved(plugin.archiveDigest) || !plugin.supports(capability)) return false
        val lan = PluginLan(context, plugin.manifest)
        val stamp = preflight { lan.stamp() } ?: return false
        if (stamp.first == null || stamp.second == null) return false
        fun isCurrent() = registry[route.source] === plugin && route.approved(plugin.archiveDigest) &&
            lan.stamp() == stamp && (sessionCurrent?.invoke(legacy) ?: (session() == legacy))
        return dispatchWrite(
            prepare = {
                val account = plugin.accountSummary(::isCurrent)
                account != null && sameLibrary(legacy, account.id, account.subtitle) && isCurrent()
            },
            send = {
                check(isCurrent()) { "Jellyfin 会话已切换" }
                send(plugin, ::isCurrent)
                check(isCurrent()) { "Jellyfin 会话已切换，请刷新确认写入结果" }
            },
        )
    }

    private suspend fun <T> preflight(action: suspend () -> T): T? = try {
        action()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    // After dispatch, a timeout or a session change may leave the server write committed.
    internal suspend fun dispatchWrite(prepare: suspend () -> Boolean, send: suspend () -> Unit): Boolean {
        if (preflight(prepare) != true) return false
        send()
        return true
    }

    /** These non-null catalog results may fall back only if the route is not selected. */
    suspend fun <T : Any> read(
        context: Context?,
        session: () -> JellyfinSession,
        capability: MusicCapability,
        fetch: suspend (PluginMusicProvider, () -> Boolean) -> T,
    ): T? {
        val app = context ?: return null
        return selectedPluginRead(app, binding, { it.supports(capability) }) { packageCurrent ->
            val nativeStamp = JellyfinSessionStore.snapshot(app)
            val legacy = session()
            check(legacy.isLoggedIn)
            val lan = PluginLan(app, manifest)
            val stamp = lan.stamp()
            check(stamp.first != null && stamp.second != null)
            fun current() = packageCurrent() && session() == legacy && JellyfinSessionStore.snapshot(app) == nativeStamp &&
                lan.stamp() == stamp
            check(current())
            val account = checkNotNull(accountSummary(::current))
            check(current() && sameLibrary(legacy, account.id, account.subtitle))
            fetch(this, ::current).also { check(current()) }
        }.orCompatibility { null }
    }

    suspend fun <T> readScoped(
        context: Context?,
        route: LegacyPluginPlayback.Binding,
        session: () -> JellyfinSession,
        capability: MusicCapability,
        sessionCurrent: ((JellyfinSession) -> Boolean)? = null,
        fetch: suspend (PluginMusicProvider, () -> Boolean) -> T,
    ): T? {
        if (context == null) return null
        route.initialize(context)
        if (!route.enabled.value) return null
        val legacy = session().takeIf { it.isLoggedIn } ?: return null
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[route.source] as? PluginMusicProvider ?: return null
        if (!route.approved(plugin.archiveDigest) || !plugin.supports(capability)) return null
        val lan = PluginLan(context, plugin.manifest)
        return try {
            val stamp = lan.stamp()
            if (stamp.first == null || stamp.second == null) return null
            fun isCurrent() = registry[route.source] === plugin && route.approved(plugin.archiveDigest) &&
                lan.stamp() == stamp && (sessionCurrent?.invoke(legacy) ?: (session() == legacy))
            val account = plugin.accountSummary(::isCurrent) ?: return null
            if (!sameLibrary(legacy, account.id, account.subtitle) || !isCurrent()) return null
            fetch(plugin, ::isCurrent).takeIf { isCurrent() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
