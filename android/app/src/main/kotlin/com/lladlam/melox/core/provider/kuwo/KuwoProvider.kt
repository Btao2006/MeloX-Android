package com.lladlam.melox.core.provider.kuwo

import android.content.Context
import com.lladlam.melox.core.music.provider.LinkedPluginLibrary
import com.lladlam.melox.core.music.provider.ReviewedGuestCatalog
import com.lladlam.melox.core.music.provider.PinnedCatalogWindow
import com.lladlam.melox.core.music.provider.cappedPluginPageWindow
import com.lladlam.melox.core.audio.MediaStreamDurationProbe
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicAccountSummary
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.provider.AccountProfileCapability
import com.lladlam.melox.core.music.provider.ProviderAccountProfile
import com.lladlam.melox.core.music.provider.LyricsCapability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.TrackAvailability
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.playback.LegacyPluginPlayback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

class KuwoProvider(
    context: Context,
    private val sessionProvider: () -> KuwoSession = { KuwoSession("", "", "") },
    httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
) : MusicProvider,
    SearchCapability,
    PlaybackCapability,
    LyricsCapability,
    UserLibraryCapability,
    AccountProfileCapability,
    PlaylistCapability {
    override val source: MusicSource = MusicSource.Kuwo
    override val displayName: String = source.displayName
    override val capabilities: Set<MusicCapability> = setOf(
        MusicCapability.Search,
        MusicCapability.Playback,
        MusicCapability.Lyrics,
        MusicCapability.Library,
        MusicCapability.Playlists,
    )

    private val appContext = context.applicationContext
    private val api = KuwoApiClient(httpClient, appContext, MediaStreamDurationProbe(context, httpClient).let { probe -> { url, headers -> probe.durationMs(url, headers) } })
    private val playlists = KuwoPlaylistClient(sessionProvider, httpClient)
    private val lyricsClient = KuwoLyricsClient(httpClient)

    // The search endpoint is public, independently of the old login and the private library pin.
    private val guestSearch = ReviewedGuestCatalog(appContext, legacySearch, { Unit },
        com.lladlam.melox.core.music.provider.GuestCatalogContract(songWidth = 50, propagateRateLimit = { true }), ::legacyTrack)

    override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> {
        val keyword = query.trim()
        val index = page.coerceAtLeast(1)
        val size = pageSize.coerceIn(1, 200)
        if (keyword.isBlank()) return MusicPage(emptyList(), index, size, 0)
        return guestSearch.songs(keyword, index, size) ?: withContext(Dispatchers.IO) {
            if (size <= 50) api.searchSongs(keyword, index, size)
            else cappedPluginPageWindow(index, size, 50) { p, n -> api.searchSongs(keyword, p, n) }
        }
    }

    private fun legacyTrack(track: MusicTrack): MusicTrack {
        fun legacyId(id: MusicResourceId): MusicResourceId {
            require(id.sourceId == legacySearch.source && legacySearch.accepts(id.value))
            return MusicResourceId(source, id.value)
        }
        val id = legacyId(track.id)
        return track.copy(
            id = id,
            artists = track.artists.map { it.copy(id = it.id?.let(::legacyId)) },
            album = track.album?.let { it.copy(id = it.id?.let(::legacyId), artworkUrl = track.artworkUrl) },
            availability = TrackAvailability.Playable,
            providerMetadata = ProviderTrackMetadata.Kuwo(requireNotNull(id.value.toLongOrNull())),
        )
    }

    override suspend fun resolvePlayback(
        track: MusicTrack,
        quality: AudioQualityTier,
    ): PlaybackResolution = api.resolvePlayback(track, quality)

    override suspend fun lyrics(track: MusicTrack): LyricsDocument = lyricsClient.lyrics(track)

    override suspend fun accountProfile(): ProviderAccountProfile? =
        accountSummary()?.let { ProviderAccountProfile(it.id, it.displayName, it.avatarUrl) }

    private fun accountAt(expected: KuwoSession): String? = expected.userId.takeIf { expected.isLoggedIn && sessionProvider() == expected }
    private fun matchesGrant(expected: KuwoSession, fields: Map<String, String>) =
        expected.isLoggedIn && fields["uid"] == expected.userId && fields["loginSid"] == expected.token

    override suspend fun accountSummary(): MusicAccountSummary? {
        val expected = sessionProvider()
        if (!expected.isLoggedIn) return null
        val linked = LinkedPluginLibrary.account(appContext, source, { matchesGrant(expected, it) }) { accountAt(expected) }
        check(sessionProvider() == expected) { "酷我账号已切换，请刷新" }
        return MusicAccountSummary(source, expected.userId, expected.nickname.ifBlank { linked?.displayName ?: "酷我用户" },
            avatarUrl = linked?.avatarUrl, subtitle = "手机号登录")
    }

    private data class LinkedCatalogPin(val plugin: PluginMusicProvider, val stamp: String) {
        fun matches(candidate: PluginMusicProvider, selection: String?) = candidate === plugin && selection == stamp
    }
    private val privateCatalog = PinnedCatalogWindow<KuwoSession, LinkedCatalogPin>()

    private fun linkedCatalogPlugin(): LinkedCatalogPin? {
        val expected = sessionProvider()
        if (!expected.isLoggedIn) return null
        val route = LinkedPluginLibrary.routes.single { it.legacy == source }
        route.initialize(appContext)
        val plugin = (MeloXMusicProviders.pluginsOnly[route.source] as? PluginMusicProvider)?.takeIf {
            route.approved(it.archiveDigest) && it.supports(MusicCapability.Library)
        } ?: return null
        val vault = PluginAccountVault(appContext, route.source)
        return try {
            val lease = vault.lease(plugin.archiveDigest) ?: return null
            val stamp = lease.selectionStamp ?: return null
            if (lease.linkedFingerprint == null || lease.policy != plugin.manifest.authentication ||
                lease.account.accountId != expected.userId || !matchesGrant(expected, lease.fields) || !lease.current() ||
                lease.expiresAt?.let { it <= System.currentTimeMillis() } == true || stamp != vault.sessionStamp()) return null
            LinkedCatalogPin(plugin, stamp)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // An unreadable linked slot is unavailable, not permission to use another plugin account.
            null
        }
    }

    override suspend fun userPlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        privateCatalog.load(null, page, pageSize, sessionProvider, ::linkedCatalogPlugin,
            native = { expected -> playlists.userPlaylists(page, pageSize, expected) }) { expected, pin ->
            LinkedPluginLibrary.playlists(appContext, source, page, pageSize, { matchesGrant(expected, it) }, pin::matches) { accountAt(expected) }
        }
    }

    override suspend fun playlistDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int): MusicPlaylistDetail = withContext(Dispatchers.IO) {
        require(playlist.id.sourceId.builtIn == source)
        privateCatalog.load(playlist.id.value, page, pageSize, sessionProvider, ::linkedCatalogPlugin,
            native = { expected -> playlists.detail(playlist, page, pageSize, expected) }) { expected, pin ->
            LinkedPluginLibrary.detail(appContext, playlist, page, pageSize, { matchesGrant(expected, it) }, pin::matches) { accountAt(expected) }
        }
    }

    internal companion object {
        val legacySearch = LegacyPluginPlayback.Binding(
            MusicSource.Kuwo, "org.melox.kuwo", Regex("[1-9][0-9]{0,18}"),
            setOf("b8f7c78b0201e88a9e2b85931286afe789e907bedb504862907d348067e44141") + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.catalogReads(MusicSource.Kuwo), preferenceSuffix = "legacy_search",
        )
    }
}
