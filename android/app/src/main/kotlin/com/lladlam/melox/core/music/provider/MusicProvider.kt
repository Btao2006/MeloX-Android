package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicAccountSummary
import com.lladlam.melox.core.music.model.MusicAlbumDetail
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistDetail
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicHomeFeed
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicRankingSummary
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.model.PlaybackResolution
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MusicCapability {
    Search,
    Playback,
    Lyrics,
    Library,
    Playlists,
    PlaylistWrite,
    PlaylistCreate,
    PlaylistRename,
    PlaylistDelete,
    PlaylistRemoveMember,
    PlaylistReorder,
    /** 收藏/订阅第三方歌单（订阅或取消订阅）。区别于 [Favorites]（单曲收藏）。 */
    PlaylistSubscribe,
    Albums,
    Artists,
    Favorites,
    LibraryHistory,
    SubscriptionStatus,
    Comments,
    HomeRecommendations,
    DailyRecommendations,
    Rankings,
    Podcasts,
    CloudMusic,
    PrivateFm,
    HeartMode,
    ListenTogether,
    Messages,
    Recognition,
    Authentication,
    Download,
    /** Resolves a track owned by another source; only granted to explicitly declared plugins. */
    Resolver,
    /** The source can expose an existing device media index. This flag grants no OS permission. */
    IndexedLocalLibrary,
}

/**
 * A provider only declares identity/capabilities. Provider-specific product
 * features must not be forced into this interface just because NetEase has them.
 */
interface MusicProvider {
    /** Built-in providers override this; dynamic providers override [sourceId]. */
    val source: MusicSource
        get() = error("Dynamic music providers have no built-in MusicSource")
    val sourceId: SourceId
        get() = SourceId.fromBuiltIn(source)
    val displayName: String
    val capabilities: Set<MusicCapability>

    fun supports(capability: MusicCapability): Boolean = capability in capabilities
}

interface SearchCapability {
    suspend fun searchSongs(
        query: String,
        page: Int = 1,
        pageSize: Int = 30,
    ): MusicPage<MusicTrack>
}

/** Reads the first track page from the already selected provider, retaining the catalog order and identity. */
internal suspend fun MusicProvider.searchFirstTrackPage(query: String, pageSize: Int): List<MusicTrack> =
    (this as? SearchCapability)?.searchSongs(query, page = 1, pageSize = pageSize)?.items.orEmpty()

/** Optional richer search surface. Providers only implement types their API actually exposes. */
interface CatalogSearchCapability {
    suspend fun searchPlaylists(
        query: String,
        page: Int = 1,
        pageSize: Int = 30,
    ): MusicPage<MusicPlaylistSummary>

    suspend fun searchAlbums(
        query: String,
        page: Int = 1,
        pageSize: Int = 30,
    ): MusicPage<MusicAlbumSummary>

    suspend fun searchArtists(
        query: String,
        page: Int = 1,
        pageSize: Int = 30,
    ): MusicPage<MusicArtistSummary>
}

interface LyricsCapability {
    suspend fun lyrics(track: MusicTrack): LyricsDocument
}

interface PlaybackCapability {
    suspend fun resolvePlayback(
        track: MusicTrack,
        quality: AudioQualityTier,
    ): PlaybackResolution
}

/** Optional dedicated resolution for downloads. The host can also save a full progressive playback response. */
interface DownloadCapability {
    suspend fun resolveDownload(
        track: MusicTrack,
        quality: AudioQualityTier,
    ): PlaybackResolution
}

/**
 * Optional final-stage resolver that receives a track owned by another provider.
 * The host calls this only after the current source and the built-in cross-provider
 * match fail; the returned URL is still played by the normal Media3 pipeline.
 */
interface FallbackPlaybackCapability {
    suspend fun resolveFallback(
        track: MusicTrack,
        quality: AudioQualityTier,
    ): PlaybackResolution
}

/**
 * Optional account write capability for a provider's native "favorite/liked"
 * collection. Providers must only implement this when the platform exposes a
 * real authenticated write API with unambiguous semantics.
 */
interface FavoriteCapability {
    suspend fun setFavorite(
        track: MusicTrack,
        favorite: Boolean,
    )
}

/** Optional explicit state query; a write-only provider must not invent a favorite state. */
interface FavoriteStateCapability : FavoriteCapability {
    suspend fun isFavorite(track: MusicTrack): Boolean
}

interface AuthenticationCapability {
    suspend fun authenticationStatus(): com.lladlam.melox.core.music.model.MusicAuthenticationState
}

interface RankingCatalogCapability : RankingCapability {
    suspend fun rankings(page: Int = 1, pageSize: Int = 30): MusicPage<MusicRankingSummary>
}

/**
 * Optional playlist mutation surface. A provider returns only playlists for
 * which it has a reliable provider-native writable id; display/global ids must
 * never be guessed for writes.
 */
interface PlaylistWriteCapability {
    suspend fun writablePlaylists(
        page: Int = 1,
        pageSize: Int = 50,
    ): MusicPage<MusicPlaylistSummary>

    suspend fun addTrackToPlaylist(
        track: MusicTrack,
        playlist: MusicPlaylistSummary,
    )
}

/** Optional creation of a playlist in the current account. */
interface PlaylistCreateCapability {
    suspend fun createPlaylist(name: String): MusicPlaylistSummary
}

/** Optional renaming of an editable playlist. */
interface PlaylistRenameCapability {
    suspend fun renamePlaylist(playlist: MusicPlaylistSummary, name: String)
}

interface PlaylistRemoveMemberCapability {
    val allowsUniqueTrackRemovalWithoutMembers: Boolean get() = false
    suspend fun removePlaylistMember(playlist: MusicPlaylistSummary, memberId: String)
}

interface PlaylistReorderCapability {
    /** Only for legacy lists whose original API has no member IDs. Never retry a dispatched move. */
    val allowsTrackReorderWithoutMembers: Boolean get() = false
    suspend fun movePlaylistMember(playlist: MusicPlaylistSummary, memberId: String, anchorId: String, before: Boolean)
}

interface PlaylistDeleteCapability {
    suspend fun deletePlaylist(playlist: MusicPlaylistSummary)
}

/**
 * Optional subscribe/unsubscribe for a third-party playlist ("收藏歌单").
 *
 * Providers only implement this when the platform exposes a real authenticated
 * write API with unambiguous semantics (e.g. Spotify followers, Apple Music
 * library playlists, YouTube Music "save to library"). The UI shows the save
 * toggle on the playlist detail page only when this capability is present and
 * the saved state has actually been resolved ([isPlaylistSubscribed] returned).
 */
interface PlaylistSubscribeCapability {
    /** Whether the current account has saved/subscribed this playlist. */
    suspend fun isPlaylistSubscribed(playlist: MusicPlaylistSummary): Boolean

    /** Save (true) or unsave (false) this playlist for the current account. */
    suspend fun setPlaylistSubscribed(playlist: MusicPlaylistSummary, subscribed: Boolean)
}

/** Full playlist mutation surface for providers with native sync APIs. */
interface PlaylistSyncCapability : PlaylistCreateCapability, PlaylistRenameCapability {
    suspend fun removeTrackFromPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary)
    suspend fun reorderPlaylistTrack(playlist: MusicPlaylistSummary, track: MusicTrack, newIndex: Int)

    /** False when the provider can edit membership but has no delete API. */
    val canDeletePlaylists: Boolean
        get() = false

    suspend fun deletePlaylist(playlist: MusicPlaylistSummary) {
        error("这个音源不能删除歌单")
    }
}

/** Home semantic feed. Providers return only the sections they actually expose. */
interface HomeFeedCapability {
    suspend fun homeFeed(
        playlistLimit: Int = 12,
        newSongLimit: Int = 12,
        rankingLimit: Int = 8,
    ): MusicHomeFeed
}

/** Logged-in account/library data. Credentials remain private to each provider. */
interface UserLibraryCapability {
    suspend fun accountSummary(): MusicAccountSummary?

    suspend fun userPlaylists(
        page: Int = 1,
        pageSize: Int = 30,
    ): MusicPage<MusicPlaylistSummary>
}

/**
 * Extended profile-card data for the provider-aware account center.
 *
 * Every field except [id]/[nickname] is optional on purpose: providers expose
 * different amounts of public data (Bilibili has level/followers, QQ Music only
 * nickname/avatar, Apple Music nothing). The UI hides empty rows instead of
 * inventing zeros.
 */
data class ProviderAccountProfile(
    val id: String,
    val nickname: String,
    val avatarUrl: String? = null,
    val signature: String? = null,
    val backgroundUrl: String? = null,
    val level: Int? = null,
    val listenSongs: Int? = null,
    val follows: Int? = null,
    val followers: Int? = null,
    val playlistCount: Int? = null,
)

/**
 * Optional richer account surface. Kept separate from [UserLibraryCapability]
 * so a provider can list playlists without a profile card.
 */
interface AccountProfileCapability {
    suspend fun accountProfile(): ProviderAccountProfile?
}

/**
 * Saved albums and followed artists. Separate from [UserLibraryCapability]
 * because a provider can list playlists without exposing either collection.
 */
interface LibraryCollectionCapability {
    /** Legacy implementations continue to offer both collections unless they explicitly opt out. */
    val offersSavedAlbums: Boolean get() = true
    val offersFollowedArtists: Boolean get() = true
    suspend fun savedAlbums(page: Int = 1, pageSize: Int = 50): MusicPage<MusicAlbumSummary>
    suspend fun followedArtists(page: Int = 1, pageSize: Int = 50): MusicPage<MusicArtistSummary>
}

/** Optional read-only data surface used by local aggregation analysis. */
interface LocalAggregationCapability {
    suspend fun aggregationTracks(page: Int = 1, pageSize: Int = 100): MusicPage<MusicTrack>
}

/** Read-only playlist surface shared by provider-specific Experience UIs. */
interface PlaylistCapability {
    suspend fun playlistDetail(
        playlist: MusicPlaylistSummary,
        page: Int = 1,
        pageSize: Int = 100,
    ): MusicPlaylistDetail
}

/** For libraries where every page of a collection must use the same session and transport. */
interface ScopedPlaylistCollectionCapability : PlaylistCapability {
    suspend fun playlistCollection(playlist: MusicPlaylistSummary, pageSize: Int): MusicPlaylistDetail
}

/** Providers that offer a browsable playlist catalog in addition to details. */
interface PlaylistCatalogCapability : PlaylistCapability {
    suspend fun playlists(page: Int = 1, pageSize: Int = 30): MusicPage<MusicPlaylistSummary>
}

/** Rankings are not forced into playlist semantics even if a provider implements them similarly. */
interface RankingCapability {
    suspend fun rankingTracks(
        ranking: MusicRankingSummary,
        page: Int = 1,
        pageSize: Int = 100,
    ): MusicPage<MusicTrack>
}

interface AlbumCapability {
    suspend fun albumDetail(
        album: MusicAlbumSummary,
        page: Int = 1,
        pageSize: Int = 100,
    ): MusicAlbumDetail
}

interface ArtistCapability {
    suspend fun artistDetail(
        artist: MusicArtistSummary,
        page: Int = 1,
        pageSize: Int = 100,
    ): MusicArtistDetail
}

/** Old catalog details whose track pages must stay on the same library and transport. */
interface ScopedCatalogTrackCollectionCapability : AlbumCapability, ArtistCapability {
    suspend fun albumCollection(album: MusicAlbumSummary, pageSize: Int): MusicAlbumDetail
    suspend fun artistCollection(artist: MusicArtistSummary, pageSize: Int): MusicArtistDetail
}

/** Small registry used by repositories and the provider-aware UI layer. */
class MusicProviderRegistry(
    providers: Iterable<MusicProvider>,
    private val dynamic: DynamicMusicProviders = DynamicMusicProviders(),
    private val awaitDynamicReady: () -> Unit = {},
    private val playbackCacheScopes: Map<SourceId, () -> PlaybackCacheScope> = emptyMap(),
    factories: Map<MusicSource, () -> MusicProvider> = emptyMap(),
) {
    private val providersBySource = buildMap<SourceId, Lazy<MusicProvider>> {
        for (provider in providers) {
            val id = provider.sourceId
            require(id.builtIn != null) { "static provider needs a built-in source id" }
            require(put(id, lazyOf(provider)) == null) { "duplicate music provider source: ${id.value}" }
        }
        for ((source, factory) in factories) {
            val id = SourceId.fromBuiltIn(source)
            require(id !in this) { "duplicate music provider source: ${id.value}" }
            put(id, lazy {
                factory().also { require(it.sourceId == id) { "provider identity mismatch: ${id.value}" } }
            })
        }
    }

    val providers: List<MusicProvider>
        get() = providersBySource.values.map { it.value }

    /** The caller supplies its own legacy identity. Do not instantiate an excluded provider or
     * promote dynamic sources into legacy cross-source matching without explicitly selecting one. */
    internal fun compatibilityAlternatives(excluded: MusicSource): List<MusicProvider> =
        providersBySource.filterKeys { it.builtIn != excluded }.values.map { it.value }

    operator fun get(source: MusicSource): MusicProvider? = get(SourceId.fromBuiltIn(source))

    /** Unknown identities are unavailable, never mapped to a default provider. */
    operator fun get(source: SourceId): MusicProvider? = providersBySource[source]?.value ?: dynamic[source]

    internal fun providerLifetimes() = dynamic.providerLifetimes()

    fun playbackCacheKey(source: SourceId): String = playbackCacheScopes[source]?.invoke()?.key.orEmpty()

    val generation: Long get() = dynamic.generation
    val changes: StateFlow<Long> get() = dynamic.changes
    fun awaitPluginRestore() = awaitDynamicReady()

    fun registerDynamic(provider: MusicProvider, enabled: Boolean = true) = dynamic.register(provider, enabled)

    fun setDynamicEnabled(source: SourceId, enabled: Boolean): Boolean = dynamic.setEnabled(source, enabled)

    fun unregisterDynamic(source: SourceId): Boolean = dynamic.unregister(source)

    fun replaceDynamic(provider: MusicProvider) = dynamic.replace(provider)

    /** Dynamic entries only; legacy callers of [providers] still see built-ins. */
    fun enabledDynamicProviders(): List<MusicProvider> = dynamic.enabledProviders()

    fun require(source: MusicSource): MusicProvider =
        require(SourceId.fromBuiltIn(source))

    fun require(source: SourceId): MusicProvider =
        get(source) ?: error("Music provider ${source.value} is not registered")
}

/** Shared by the UI and playback registries; no provider is persisted here. */
class DynamicMusicProviders {
    private val lock = Any()
    @Volatile private var entries: Map<SourceId, Entry> = emptyMap()
    @Volatile var generation: Long = 0
        private set
    private val changesState = MutableStateFlow(0L)
    val changes: StateFlow<Long> = changesState.asStateFlow()

    private data class Entry(val provider: MusicProvider, val enabled: Boolean)

    operator fun get(source: SourceId): MusicProvider? = entries[source]?.takeIf { it.enabled }?.provider

    internal class ProviderLifetimes(
        private val generation: Long,
        private val entry: (SourceId) -> Any?,
    ) {
        fun unchanged(source: SourceId, newer: ProviderLifetimes): Boolean =
            if (source.builtIn != null) generation == newer.generation else entry(source) === newer.entry(source)
    }

    internal fun providerLifetimes() = synchronized(lock) {
        val snapshot = entries
        // A built-in can delegate to a legacy plugin. Without a per-route lease,
        // conservatively invalidate its result on any dynamic registry change.
        ProviderLifetimes(generation) { source -> snapshot[source] }
    }

    /** Atomically swaps an already enabled provider without a transient missing-source window. */
    fun replace(provider: MusicProvider) = synchronized(lock) {
        validate(provider)
        val old = entries[provider.sourceId] ?: error("plugin provider is not registered")
        entries = entries + (provider.sourceId to old.copy(provider = provider))
        generation++
        changesState.value = generation
    }

    private fun validate(provider: MusicProvider) {
        val id = provider.sourceId
        require(id.value.startsWith("plugin:") && id.builtIn == null) { "dynamic provider needs a plugin source id" }
        for (capability in provider.capabilities) {
            val implemented = when (capability) {
                MusicCapability.Search -> provider is SearchCapability
                MusicCapability.Playback -> provider is PlaybackCapability
                MusicCapability.Download -> provider is DownloadCapability
                MusicCapability.Playlists -> provider is PlaylistCapability
                MusicCapability.Albums -> provider is AlbumCapability
                MusicCapability.Artists -> provider is ArtistCapability
                MusicCapability.Rankings -> provider is RankingCapability
                MusicCapability.HomeRecommendations -> provider is HomeFeedCapability
                MusicCapability.Library -> provider is UserLibraryCapability
                MusicCapability.LibraryHistory -> provider is LibraryHistoryCapability
                MusicCapability.SubscriptionStatus -> provider is SubscriptionStatusCapability
                MusicCapability.Comments -> provider is CommunityCapability
                MusicCapability.DailyRecommendations, MusicCapability.PrivateFm, MusicCapability.HeartMode -> provider is RecommendationCapability
                MusicCapability.Favorites -> provider is FavoriteCapability
                MusicCapability.Lyrics -> provider is LyricsCapability
                MusicCapability.Resolver -> provider is FallbackPlaybackCapability
                MusicCapability.PlaylistWrite -> provider is PlaylistWriteCapability
                MusicCapability.PlaylistCreate -> provider is PlaylistCreateCapability
                MusicCapability.PlaylistRename -> provider is PlaylistRenameCapability
                MusicCapability.PlaylistDelete -> provider is PlaylistDeleteCapability
                MusicCapability.PlaylistRemoveMember -> provider is PlaylistRemoveMemberCapability
                MusicCapability.PlaylistReorder -> provider is PlaylistReorderCapability
                else -> true
            }
            require(implemented) { "missing $capability capability" }
        }
    }

    /** Register an unused plugin identity. */
    fun register(provider: MusicProvider, enabled: Boolean = true) = synchronized(lock) {
        validate(provider)
        val id = provider.sourceId
        require(id !in entries) { "duplicate dynamic provider source: ${id.value}" }
        entries = entries + (id to Entry(provider, enabled))
        generation++
        changesState.value = generation
    }

    fun setEnabled(source: SourceId, enabled: Boolean): Boolean = synchronized(lock) {
        val old = entries[source] ?: return@synchronized false
        if (old.enabled != enabled) {
            entries = entries + (source to old.copy(enabled = enabled))
            generation++
            changesState.value = generation
        }
        true
    }

    fun unregister(source: SourceId): Boolean = synchronized(lock) {
        if (source !in entries) return@synchronized false
        entries = entries - source
        generation++
        changesState.value = generation
        true
    }

    fun enabledProviders(): List<MusicProvider> = entries.values.filter { it.enabled }.map { it.provider }
}
