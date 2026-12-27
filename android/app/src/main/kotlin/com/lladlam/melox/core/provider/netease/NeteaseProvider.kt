package com.lladlam.melox.core.provider.netease

import android.content.Context
import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.audio.NeteaseQualityClient
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.TrackAvailability
import com.lladlam.melox.core.music.provider.FavoriteMembershipReadCapability
import com.lladlam.melox.core.music.provider.FavoriteTracksCapability
import com.lladlam.melox.core.music.provider.LyricsCapability
import com.lladlam.melox.core.music.provider.LocalAggregationCapability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.core.network.normalizeNeteaseSongQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Compatibility adapter around the already migrated NetEase implementation.
 * NetEase-native capabilities remain in the existing Netease* clients so future
 * MeloX iOS migrations can keep their current one-to-one structure.
 */
class NeteaseProvider(
    private val cookieProvider: () -> String = { "" },
    private val httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
    private val context: Context? = null,
) : MusicProvider, com.lladlam.melox.core.music.provider.PlaylistTransferCapability, SearchCapability, LyricsCapability, PlaybackCapability, com.lladlam.melox.core.music.provider.DownloadCapability, LocalAggregationCapability, FavoriteTracksCapability, FavoriteMembershipReadCapability {
    override fun transferSignedIn() = NeteaseSessionStore.containsMusicU(cookieProvider())
    override fun bindTransfer(): com.lladlam.melox.core.music.provider.PlaylistTransfer =
        NeteasePlaylistTransfer(cookieProvider, httpClient, context)

    override val source: MusicSource = MusicSource.Netease
    override val displayName: String = source.displayName
    override val capabilities: Set<MusicCapability> = setOf(
        MusicCapability.Search,
        MusicCapability.Playback,
        MusicCapability.Lyrics,
        MusicCapability.Library,
        MusicCapability.Playlists,
        MusicCapability.Albums,
        MusicCapability.Artists,
        MusicCapability.Comments,
        MusicCapability.HomeRecommendations,
        MusicCapability.DailyRecommendations,
        MusicCapability.Rankings,
        MusicCapability.Podcasts,
        MusicCapability.CloudMusic,
        MusicCapability.PrivateFm,
        MusicCapability.HeartMode,
        MusicCapability.ListenTogether,
        MusicCapability.Messages,
        MusicCapability.Recognition,
    )

    private val searchClient = NeteaseSearchClient(
        httpClient = httpClient,
        cookieProvider = cookieProvider,
    )
    private val qualityClient = NeteaseQualityClient(
        cookieProvider = cookieProvider,
        httpClient = httpClient,
    )

    // Each provider instance owns its pagination, independent of the UI's single-page search.
    private val searchPages = NeteaseSearchPages(
        selected = { context?.let(LegacyNeteaseSearch::selection) },
        pluginSearch = LegacyNeteaseSearch::fetchTrackPage,
    )

    override suspend fun searchSongs(
        query: String,
        page: Int,
        pageSize: Int,
    ): MusicPage<MusicTrack> {
        if (page < 1) return MusicPage(emptyList(), 1, pageSize.coerceAtLeast(1), 0)
        return withContext(Dispatchers.IO) {
            searchPages.load(normalizeNeteaseSongQuery(query), page, pageSize) {
                val native = searchClient.searchSongPage(query, page, pageSize)
                val songs = searchClient.ensureArtwork(native.items, authenticated = false)
                MusicPage(songs.map { song ->
                    MusicTrack(
                        id = MusicResourceId(MusicSource.Netease, song.id.toString()),
                        title = song.name,
                        artists = song.artists.split(" / ").map(String::trim).filter(String::isNotBlank)
                            .map { MusicArtistRef(name = it) },
                        album = song.album.takeIf(String::isNotBlank)?.let { MusicAlbumRef(name = it, artworkUrl = song.artworkUrl) },
                        artworkUrl = song.artworkUrl,
                        durationMs = song.durationMs.takeIf { it > 0L },
                        availability = TrackAvailability.Playable,
                        providerMetadata = ProviderTrackMetadata.Netease(song.id),
                        bestQuality = song.bestQuality,
                        bestBitrate = song.bestBitrate,
                    )
                }, native.page, native.pageSize, native.total, native.hasMore)
            }
        }
    }

    override suspend fun lyrics(track: MusicTrack): LyricsDocument =
        searchClient.lyrics(track.requireNeteaseId())

    override suspend fun favoriteTracks(): List<MusicTrack> = withFavorites { tracks() }

    override suspend fun containsFavoriteTrack(id: MusicResourceId): Boolean {
        require(id.sourceId.builtIn == MusicSource.Netease)
        val numeric = requireNotNull(id.value.toLongOrNull()?.takeIf { it > 0L })
        return withFavorites { contains(numeric) }
    }

    private suspend fun <T> withFavorites(read: suspend NeteaseFavoriteCatalog.() -> T): T = withContext(Dispatchers.IO) {
        withNeteaseLibrarySession(cookieProvider) { currentCookie ->
            val cookie = currentCookie()
            check(NeteaseSessionStore.containsMusicU(cookie)) { "请先登录网易云音乐" }
            val user = searchClient.accountProfile(cookie).userId
            currentCookie()
            val migration = LegacyNeteaseCommunity(context, currentCookie)
            val native = NeteaseLibraryClient(currentCookie, httpClient, context)
            NeteaseFavoriteCatalog(
                pluginIds = { migration.favorites(user) },
                nativeIds = { native.likedSongIdsBlocking(user) },
                details = { ids -> currentCookie(); native.songDetailsBlocking(ids) },
            ).read()
        }
    }

    override suspend fun aggregationTracks(page: Int, pageSize: Int): MusicPage<MusicTrack> =
        withContext(Dispatchers.IO) {
            if (page > 1) return@withContext MusicPage(emptyList(), page, pageSize, 0L, false)
            val snapshot = withNeteaseLibrarySession(cookieProvider) { currentCookie ->
                val cookie = currentCookie()
                if (!NeteaseSessionStore.containsMusicU(cookie)) return@withNeteaseLibrarySession null
                val userId = try {
                    searchClient.accountProfile(cookie).userId
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return@withNeteaseLibrarySession null
                }
                currentCookie()
                NeteaseLibraryClient(currentCookie, httpClient, context).snapshot(userId)
            } ?: return@withContext MusicPage(emptyList(), page, pageSize, 0L, false)
            val songs = (snapshot.likedSongs + snapshot.recentSongs).distinctBy { it.id }
            MusicPage(
                items = songs.map { song ->
                    MusicTrack(
                        id = MusicResourceId(MusicSource.Netease, song.id.toString()),
                        title = song.name,
                        artists = song.artists.split(" / ").map(String::trim).filter(String::isNotBlank).map { MusicArtistRef(name = it) },
                        album = song.album.takeIf(String::isNotBlank)?.let { MusicAlbumRef(name = it, artworkUrl = song.artworkUrl) },
                        artworkUrl = song.artworkUrl,
                        durationMs = song.durationMs.takeIf { it > 0L },
                        providerMetadata = ProviderTrackMetadata.Netease(song.id),
                    )
                },
                page = page,
                pageSize = pageSize,
                total = songs.size.toLong(),
            )
        }

    override suspend fun resolveDownload(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution =
        withContext(Dispatchers.IO) {
            val result = qualityClient.downloadSourceBlocking(track.requireNeteaseId(), quality.toNeteaseQuality())
            PlaybackResolution.Playable(result.url, requestedQuality = quality, actualQuality = result.quality?.toTier(),
                bitrate = result.bitrate, format = result.format)
        }

    override suspend fun resolvePlayback(
        track: MusicTrack,
        quality: AudioQualityTier,
    ): PlaybackResolution = withContext(Dispatchers.IO) {
        val requested = quality.toNeteaseQuality()
        val songId = track.requireNeteaseId()
        val result = qualityClient.playbackSourceBlocking(songId, requested)
        PlaybackResolution.Playable(
            url = result.url,
            requestedQuality = quality,
            actualQuality = result.quality?.toTier(),
            bitrate = result.bitrate,
            format = result.format,
        )
    }
}

private fun MusicTrack.requireNeteaseId(): Long {
    require(id.source == MusicSource.Netease) {
        "NeteaseProvider cannot handle ${id.source.storageValue} track"
    }
    return (providerMetadata as? ProviderTrackMetadata.Netease)?.numericId
        ?: id.value.toLongOrNull()
        ?: error("invalid NetEase track id: ${id.value}")
}

private fun AudioQualityTier.toNeteaseQuality(): MusicQuality = when (this) {
    AudioQualityTier.Standard -> MusicQuality.Standard
    AudioQualityTier.High -> MusicQuality.High
    AudioQualityTier.Lossless -> MusicQuality.Lossless
    AudioQualityTier.HiResolution -> MusicQuality.HiResolution
    AudioQualityTier.Immersive -> MusicQuality.ImmersiveSurround
    AudioQualityTier.Master -> MusicQuality.UltraClearMaster
}

private fun MusicQuality.toTier(): AudioQualityTier = when (this) {
    MusicQuality.Standard -> AudioQualityTier.Standard
    MusicQuality.High -> AudioQualityTier.High
    MusicQuality.Lossless -> AudioQualityTier.Lossless
    MusicQuality.HiResolution -> AudioQualityTier.HiResolution
    MusicQuality.HighDefinitionSurround,
    MusicQuality.ImmersiveSurround,
    MusicQuality.Dolby -> AudioQualityTier.Immersive
    MusicQuality.UltraClearMaster -> AudioQualityTier.Master
}
