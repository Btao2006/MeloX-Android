package com.lladlam.melox.core.provider.spotify

import com.lladlam.melox.core.music.provider.FavoriteImportRead
import com.lladlam.melox.core.music.provider.readFavoriteLease
import com.lladlam.melox.core.plugin.PluginCapability
import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object LegacySpotifySearch {
    const val DIGEST = "ff6fff0f43116d5809b1f4c582c401bc8cdfc754519ebe864f24ab5676e38c28"
    const val CATALOG_DIGEST = "a3cbf2a2c1d290a2781f0069b9b8cd52abd11be347a020288ff341ae09f0b44b"
    const val RELEASE_020 = "6cedd037a17f47cfce47a357384097d62b65b886d89e97189f7367c303babbb4"
    val reviewed = com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Spotify)
    val catalogArchives = setOf(CATALOG_DIGEST, RELEASE_020) + reviewed
    private val spotifyId = Regex("[A-Za-z0-9]{22}")
    private val searchArchives = catalogArchives + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.catalogReads(MusicSource.Spotify)
    val binding = Binding(MusicSource.Spotify, "org.melox.spotify", spotifyId, searchArchives + DIGEST, "legacy_song_search")
    val catalog = Binding(MusicSource.Spotify, "org.melox.spotify", spotifyId, searchArchives, "legacy_catalog_search")

    suspend fun search(context: Context, query: String, page: Int, size: Int): MusicPage<MusicTrack>? =
        searchPage(context, binding, MusicCapability.Search, query, page, size,
            { q, p, n, current -> searchSongs(q, p, n, current) }, ::legacyTrack)

    suspend fun playlists(context: Context, query: String, page: Int, size: Int) =
        searchPage(context, catalog, MusicCapability.Playlists, query, page, size,
            { q, p, n, current -> searchPlaylists(q, p, n, current) }) { it.copy(id = legacyId(it.id)) }

    suspend fun albums(context: Context, query: String, page: Int, size: Int) =
        searchPage(context, catalog, MusicCapability.Albums, query, page, size,
            { q, p, n, current -> searchAlbums(q, p, n, current) }) { album ->
            album.copy(id = legacyId(album.id), artists = album.artists.map { it.copy(id = it.id?.let(::legacyId)) })
        }

    suspend fun artists(context: Context, query: String, page: Int, size: Int) =
        searchPage(context, catalog, MusicCapability.Artists, query, page, size,
            { q, p, n, current -> searchArtists(q, p, n, current) }) { it.copy(id = legacyId(it.id)) }

    private suspend fun <T> searchPage(
        context: Context, route: Binding, capability: MusicCapability, query: String, page: Int, size: Int,
        read: suspend PluginMusicProvider.(String, Int, Int, () -> Boolean) -> MusicPage<T>,
        map: (T) -> T,
    ): MusicPage<T>? {
        val keyword = query.trim()
        if (keyword.length !in 1..1024 || page < 1 || size !in 1..50) return null
        return readScoped(context, route, capability) { current ->
            val result = read(keyword, page, size, current)
            result.copy(items = result.items.map(map))
        }
    }

    private data class ScopedPlugin(val plugin: PluginMusicProvider, val current: () -> Boolean)

    private suspend fun select(
        context: Context, route: Binding, capability: MusicCapability,
    ): ScopedPlugin? {
        route.initialize(context)
        if (!route.enabled.value) return null
        return try {
            val initial = SpotifySessionStore.read(context)
            if (!initial.isLoggedIn || initial.accountId.isBlank()) return null
            val registry = MeloXMusicProviders.pluginsOnly
            val plugin = registry[route.source] as? PluginMusicProvider ?: return null
            if (!route.approved(plugin.archiveDigest) || !plugin.supports(capability) ||
                !plugin.supports(MusicCapability.Library)) return null
            val vault = PluginAccountVault(context, route.source)
            val stamp = vault.sessionStamp() ?: return null
            if (stamp.substringBefore('\n').isBlank()) return null
            vault.prepareLinkedAccount(plugin.archiveDigest, plugin.manifest.authentication) {
                route.approved(plugin.archiveDigest) && registry[route.source] === plugin && vault.sessionStamp() == stamp
            }
            val legacy = SpotifySessionStore.read(context)
            check(legacy.accountId == initial.accountId && legacy.isLoggedIn)
            fun current() = route.approved(plugin.archiveDigest) && registry[route.source] === plugin &&
                vault.sessionStamp() == stamp && SpotifySessionStore.read(context) == legacy
            if (plugin.accountSummary(::current)?.id != legacy.accountId || !current()) return null
            ScopedPlugin(plugin, ::current)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    internal suspend fun favoriteImport(context: Context): FavoriteImportRead {
        val route = LegacySpotifyLibrary.favoriteImport
        route.initialize(context)
        if (!route.enabled.value) return FavoriteImportRead.NotSelected
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[route.source] as? PluginMusicProvider
            ?: return FavoriteImportRead.Failed("已选收藏插件不可用")
        if (!route.approved(plugin.archiveDigest) || PluginCapability.FavoriteTracksRead !in plugin.manifest.capabilities ||
            !plugin.supports(MusicCapability.Library)) return FavoriteImportRead.Failed("收藏插件未验收或不支持收藏读取")
        val legacy = SpotifySessionStore.read(context)
        val vault = PluginAccountVault(context, route.source)
        val stamp = vault.sessionStamp()
        if (!legacy.isLoggedIn || legacy.accountId.isBlank() || stamp.isNullOrBlank() || stamp.substringBefore('\n').isBlank())
            return FavoriteImportRead.Failed("收藏插件未关联当前账号")
        fun current() = route.approved(plugin.archiveDigest) && registry[route.source] === plugin &&
            vault.sessionStamp() == stamp && SpotifySessionStore.read(context) == legacy
        return readFavoriteLease(::current) {
            vault.prepareLinkedAccount(plugin.archiveDigest, plugin.manifest.authentication, ::current)
            check(current() && plugin.accountSummary(::current)?.id == legacy.accountId && current())
            plugin.favoriteTrackSnapshot(::current).map(::legacyTrack)
        }
    }

    internal suspend fun <T> readScoped(
        context: Context, route: Binding, capability: MusicCapability,
        read: suspend PluginMusicProvider.(() -> Boolean) -> T,
    ): T? = withContext(Dispatchers.IO) {
        val (plugin, current) = select(context, route, capability) ?: return@withContext null
        try {
            plugin.read(current).takeIf { current() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    internal suspend fun writeScoped(
        context: Context, route: Binding, capability: MusicCapability,
        write: suspend PluginMusicProvider.(() -> Boolean) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val (plugin, current) = select(context, route, capability) ?: return@withContext false
        // Once dispatched, a failure may follow a successful server-side write.
        // Propagate it so the caller cannot repeat the write using the native provider.
        plugin.write(current)
        check(current()) { "Spotify 账号或插件已切换" }
        true
    }

    internal fun legacyId(id: MusicResourceId): MusicResourceId {
        require(id.sourceId == binding.source && spotifyId.matches(id.value))
        return MusicResourceId(MusicSource.Spotify, id.value)
    }

    internal fun legacyTrack(track: MusicTrack): MusicTrack {
        return track.copy(
            id = legacyId(track.id),
            artists = track.artists.map { it.copy(id = it.id?.let(::legacyId)) },
            album = track.album?.let { album -> album.copy(id = album.id?.let(::legacyId), artworkUrl = album.artworkUrl ?: track.artworkUrl) },
            availability = if (track.availability == TrackAvailability.Unknown) TrackAvailability.Playable else track.availability,
            providerMetadata = ProviderTrackMetadata.Spotify(track.id.value, track.isrc),
            bestQuality = AudioQualityTier.High,
            bestBitrate = 320_000,
        )
    }
}
