package com.lladlam.melox.core.provider.kugou

import com.lladlam.melox.core.music.provider.ReviewedGuestCatalog
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import android.content.Context
import com.lladlam.melox.core.music.provider.LinkedPluginLibrary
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
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.provider.AccountProfileCapability
import com.lladlam.melox.core.music.provider.ProviderAccountProfile
import com.lladlam.melox.core.music.provider.AlbumCapability
import com.lladlam.melox.core.music.provider.ArtistCapability
import com.lladlam.melox.core.music.provider.CatalogSearchCapability
import com.lladlam.melox.core.music.provider.HomeFeedCapability
import com.lladlam.melox.core.music.provider.LyricsCapability
import com.lladlam.melox.core.music.provider.LocalAggregationCapability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.PlaylistWriteCapability
import com.lladlam.melox.core.music.provider.RankingCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import okhttp3.OkHttpClient

class KugouProvider(
    private val sessionProvider: () -> KugouSession,
    httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
    private val context: Context? = null,
) : MusicProvider,
    SearchCapability,
    CatalogSearchCapability,
    LyricsCapability,
    PlaybackCapability,
    HomeFeedCapability,
    UserLibraryCapability,
    AccountProfileCapability,
    PlaylistCapability,
    PlaylistWriteCapability,
    RankingCapability,
    AlbumCapability,
    ArtistCapability,
    LocalAggregationCapability {
    override val source: MusicSource = MusicSource.Kugou
    override val displayName: String = source.displayName
    override val capabilities: Set<MusicCapability> = setOf(
        MusicCapability.Search,
        MusicCapability.Playback,
        MusicCapability.Lyrics,
        MusicCapability.Library,
        MusicCapability.Playlists,
        MusicCapability.PlaylistWrite,
        MusicCapability.Albums,
        MusicCapability.Artists,
        MusicCapability.HomeRecommendations,
        MusicCapability.Rankings,
    )

    private val api = KugouApiClient(
        context = context,
        sessionProvider = sessionProvider,
        httpClient = httpClient,
    )
    private val lyrics = KugouLyricsClient(
        sessionProvider = sessionProvider,
        httpClient = httpClient,
    )
    private val discovery = KugouDiscoveryClient(
        sessionProvider = sessionProvider,
        httpClient = httpClient,
    )
    private val playlists = KugouPlaylistClient(
        sessionProvider = sessionProvider,
        httpClient = httpClient,
    )
    private val playlistWrites = KugouPlaylistWriteClient(
        context = context,
        sessionProvider = sessionProvider,
        httpClient = httpClient,
    )
    private val rankings = KugouRankingClient(
        sessionProvider = sessionProvider,
        httpClient = httpClient,
    )
    private val catalog = KugouCatalogClient(
        sessionProvider = sessionProvider,
        httpClient = httpClient,
    )

    private val guestCatalog = ReviewedGuestCatalog(context, ReviewedMigrationPackages.standard, {
        sessionProvider().takeIf { !it.isLoggedIn && it.token.isBlank() && it.userId == 0L }
    }) { LegacyKugouSearch.legacyTrack(LegacyKugouSearch.standard, it) }

    private val guestSongs = LegacyKugouSearch.GuestReader(context, LegacyKugouSearch.standard, sessionProvider)

    override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> =
        guestSongs.search(query, page, pageSize) { api.searchSongs(query, page, pageSize) }

    override suspend fun searchPlaylists(
        query: String,
        page: Int,
        pageSize: Int,
    ): MusicPage<MusicPlaylistSummary> =
        guestCatalog.playlists(query, page, pageSize) ?: catalog.searchPlaylists(query, page, pageSize)

    override suspend fun searchAlbums(
        query: String,
        page: Int,
        pageSize: Int,
    ): MusicPage<MusicAlbumSummary> =
        guestCatalog.albums(query, page, pageSize) ?: catalog.searchAlbums(query, page, pageSize)

    override suspend fun searchArtists(
        query: String,
        page: Int,
        pageSize: Int,
    ): MusicPage<MusicArtistSummary> =
        guestCatalog.artists(query, page, pageSize) ?: catalog.searchArtists(query, page, pageSize)

    override suspend fun lyrics(track: MusicTrack): LyricsDocument = lyrics.lyrics(track)

    override suspend fun resolvePlayback(
        track: MusicTrack,
        quality: AudioQualityTier,
    ): PlaybackResolution = api.resolvePlayback(track, quality)

    override suspend fun homeFeed(
        playlistLimit: Int,
        newSongLimit: Int,
        rankingLimit: Int,
    ): MusicHomeFeed = guestCatalog.home(playlistLimit, newSongLimit, rankingLimit)
        ?: discovery.homeFeed(playlistLimit, newSongLimit, rankingLimit)

    private fun accountAt(expected: KugouSession): String? = expected.userId.toString()
        .takeIf { expected.isLoggedIn && sessionProvider() == expected }

    override suspend fun accountSummary(): MusicAccountSummary? {
        val expected = sessionProvider()
        if (!expected.isLoggedIn) return null
        val linked = LinkedPluginLibrary.account(context, source, { KugouLinkedIdentity.matchesKugouGrant(source, expected, it) }) { accountAt(expected) }
        val existing = discovery.accountSummary(expected) ?: return null
        return existing.copy(displayName = linked?.displayName ?: existing.displayName, avatarUrl = linked?.avatarUrl)
    }

    /**
     * 酷狗没有公开的「用户详情/头像」接口（要 /service/user/detail + 签名，逆向风险高），
     * 这里用已有的 accountSummary 提供昵称（"酷狗用户 <id>" / VIP 档）与 ID，头像留空。
     */
    override suspend fun accountProfile(): ProviderAccountProfile? =
        accountSummary()?.let { ProviderAccountProfile(it.id, it.displayName, it.avatarUrl) }

    override suspend fun userPlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        userPlaylistsAt(sessionProvider(), page, pageSize)

    private suspend fun userPlaylistsAt(expected: KugouSession, page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> {
        val library = LinkedPluginLibrary.playlists(context, source, page, pageSize,
            { KugouLinkedIdentity.matchesKugouGrant(source, expected, it) }) { accountAt(expected) }
            ?: discovery.userPlaylists(page, pageSize, expected)
        check(sessionProvider() == expected) { "酷狗账号已切换，请刷新" }
        val scope = KugouLinkedIdentity.kugouScope(source, expected)
        return library.copy(items = library.items.map { it.copy(privateLibraryScope = scope) })
    }

    override suspend fun aggregationTracks(page: Int, pageSize: Int): MusicPage<MusicTrack> {
        val expected = sessionProvider()
        val collections = userPlaylistsAt(expected, page = 1, pageSize = 20).items
        val tracks = collections.flatMap { playlist ->
            check(sessionProvider() == expected) { "酷狗账号已切换，请刷新" }
            try { playlistDetailAt(playlist, page = 1, pageSize = pageSize, expected = expected).tracks }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { emptyList() }
        }.distinctBy { it.id.value }
        check(sessionProvider() == expected) { "酷狗账号已切换，请刷新" }
        return MusicPage(tracks, page, pageSize, tracks.size.toLong())
    }

    override suspend fun playlistDetail(
        playlist: MusicPlaylistSummary,
        page: Int,
        pageSize: Int,
    ): MusicPlaylistDetail = playlistDetailAt(playlist, page, pageSize, sessionProvider())

    private suspend fun playlistDetailAt(playlist: MusicPlaylistSummary, page: Int, pageSize: Int, expected: KugouSession): MusicPlaylistDetail {
        val scope = playlist.privateLibraryScope
        if (scope == null) return guestCatalog.playlistDetail(playlist, page, pageSize)
            ?: playlists.detail(playlist, page, pageSize, expected)
        check(accountAt(expected) != null && scope == KugouLinkedIdentity.kugouScope(source, expected)) { "酷狗账号已切换，请刷新歌单" }
        return LinkedPluginLibrary.detail(context, playlist, page, pageSize,
            { KugouLinkedIdentity.matchesKugouGrant(source, expected, it) }) { accountAt(expected) }
            ?: playlists.detail(playlist, page, pageSize, expected)
    }

    override suspend fun writablePlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        playlistWrites.writablePlaylists(page, pageSize)

    override suspend fun addTrackToPlaylist(
        track: MusicTrack,
        playlist: MusicPlaylistSummary,
    ) {
        playlistWrites.addTrackToPlaylist(track, playlist)
    }

    override suspend fun rankingTracks(
        ranking: MusicRankingSummary,
        page: Int,
        pageSize: Int,
    ): MusicPage<MusicTrack> =
        guestCatalog.rankingTracks(ranking, page, pageSize) ?: rankings.tracks(ranking, page, pageSize)

    override suspend fun albumDetail(
        album: MusicAlbumSummary,
        page: Int,
        pageSize: Int,
    ): MusicAlbumDetail =
        guestCatalog.albumDetail(album, page, pageSize) ?: catalog.albumDetail(album, page, pageSize)

    override suspend fun artistDetail(
        artist: MusicArtistSummary,
        page: Int,
        pageSize: Int,
    ): MusicArtistDetail =
        guestCatalog.artistDetail(artist, page, pageSize) ?: catalog.artistDetail(artist, page, pageSize)
}
