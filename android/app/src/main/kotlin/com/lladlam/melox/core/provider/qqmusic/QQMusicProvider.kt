package com.lladlam.melox.core.provider.qqmusic

import android.content.Context
import com.lladlam.melox.core.music.provider.LinkedPluginLibrary
import com.lladlam.melox.core.lyrics.withoutPlaceholderLyrics

import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.lyrics.withoutPlaceholderLyrics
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
import com.lladlam.melox.core.music.provider.FavoriteStateCapability
import com.lladlam.melox.core.music.provider.FavoriteToggleCapability
import com.lladlam.melox.core.music.provider.GuestHomeRequest
import com.lladlam.melox.core.music.provider.HomeFeedCapability
import com.lladlam.melox.core.music.provider.LyricsCapability
import com.lladlam.melox.core.music.provider.LocalAggregationCapability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.PlaylistWriteCapability
import com.lladlam.melox.core.music.provider.PlaylistRemoveMemberCapability
import com.lladlam.melox.core.music.provider.RankingCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import okhttp3.OkHttpClient

class QQMusicProvider(
    private val sessionProvider: () -> QQMusicSession = { QQMusicSession("", "", "") },
    httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
    saveRefreshedSession: ((QQMusicSession, QQMusicSession) -> Boolean)? = null,
    private val context: Context? = null,
) : MusicProvider,
    SearchCapability,
    CatalogSearchCapability,
    LyricsCapability,
    PlaybackCapability,
    FavoriteStateCapability,
    FavoriteToggleCapability,
    HomeFeedCapability,
    UserLibraryCapability,
    AccountProfileCapability,
    PlaylistCapability,
    PlaylistWriteCapability,
    PlaylistRemoveMemberCapability,
    RankingCapability,
    AlbumCapability,
    ArtistCapability,
    LocalAggregationCapability {
    override val source: MusicSource = MusicSource.QQMusic
    override val displayName: String = source.displayName
    override val capabilities: Set<MusicCapability> = setOf(
        MusicCapability.Search,
        MusicCapability.Playback,
        MusicCapability.Lyrics,
        MusicCapability.Library,
        MusicCapability.Playlists,
        MusicCapability.PlaylistWrite,
        MusicCapability.PlaylistRemoveMember,
        MusicCapability.Albums,
        MusicCapability.Artists,
        MusicCapability.Favorites,
        MusicCapability.HomeRecommendations,
        MusicCapability.Rankings,
    )

    private val authenticatedClient = if (saveRefreshedSession == null) httpClient else {
        httpClient.newBuilder().addInterceptor(
            QQMusicCredentialInterceptor(httpClient, sessionProvider, saveRefreshedSession),
        ).build()
    }

    private val api = QQMusicApiClient(
        sessionProvider = sessionProvider,
        httpClient = authenticatedClient,
    )
    private val richLyrics = QQMusicRichLyricsClient(
        sessionProvider = sessionProvider,
        httpClient = authenticatedClient,
    )
    private val playback = QQMusicPlaybackVkeyClient(
        sessionProvider = sessionProvider,
        httpClient = authenticatedClient,
    )
    private val playlistWrite = LegacyQQPlaylistWrite(context, sessionProvider)

    private val favorites = QQMusicFavoriteClient(
        context = context,
        sessionProvider = sessionProvider,
        httpClient = authenticatedClient,
    )
    private val playlists = QQMusicPlaylistClient(
        sessionProvider = sessionProvider,
        httpClient = authenticatedClient,
    )
    private val rankings = QQMusicRankingClient(
        sessionProvider = sessionProvider,
        httpClient = authenticatedClient,
    )
    private val catalog = QQMusicCatalogClient(
        sessionProvider = sessionProvider,
        httpClient = authenticatedClient,
    )

    private val guestCatalog = com.lladlam.melox.core.music.provider.ReviewedGuestCatalog(
        context, com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.qq,
        { sessionProvider().takeIf { it.cookie.isBlank() && it.musicKey.isBlank() } },
        com.lladlam.melox.core.music.provider.GuestCatalogContract(songWidth = 20, searchWidth = 20, detailWidth = 30,
            requireRequestedHomeSections = true, strictOperations = setOf("home")), LegacyQQMusicCatalog::legacyTrack,
    )

    override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> =
        guestCatalog.songs(query, page, pageSize) ?: catalog.searchTracks(query, page, pageSize)

    override suspend fun searchPlaylists(query: String, page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        LegacyQQMusicCatalog.search(context, MusicCapability.Playlists, page, pageSize,
            fetch = { provider, index, size -> provider.searchPlaylists(query, index, size) },
            remap = { row, legacyId -> row.copy(id = legacyId(row.id), isEditable = null) },
        ) ?: catalog.searchPlaylists(query, page, pageSize)

    override suspend fun searchAlbums(query: String, page: Int, pageSize: Int): MusicPage<MusicAlbumSummary> =
        LegacyQQMusicCatalog.search(context, MusicCapability.Albums, page, pageSize,
            fetch = { provider, index, size -> provider.searchAlbums(query, index, size) },
            remap = { row, legacyId ->
                row.copy(id = legacyId(row.id), artists = row.artists.map { it.copy(id = it.id?.let(legacyId)) })
            },
        ) ?: catalog.searchAlbums(query, page, pageSize)

    override suspend fun searchArtists(query: String, page: Int, pageSize: Int): MusicPage<MusicArtistSummary> =
        LegacyQQMusicCatalog.search(context, MusicCapability.Artists, page, pageSize,
            fetch = { provider, index, size -> provider.searchArtists(query, index, size) },
            remap = { row, legacyId -> row.copy(id = legacyId(row.id)) },
        ) ?: catalog.searchArtists(query, page, pageSize)

    override suspend fun lyrics(track: MusicTrack): LyricsDocument {
        val rich = runCatching { richLyrics.lyrics(track) }
            .onFailure {
                android.util.Log.w("MeloXLyricsAuto", "QQ QRC unavailable mid=${track.id.value}: ${it.message}")
            }.getOrNull()
            ?: return api.lyrics(track).withoutPlaceholderLyrics()
        val needsTranslation = rich.lines.none { !it.translation.isNullOrBlank() }
        val needsRomanization = rich.lines.none { !it.romanization.isNullOrBlank() }
        if (!needsTranslation && !needsRomanization) return rich
        // QQ 的 trans/roma 只服务外语歌曲：实测《红尘客栈》四个 profile 的 trans/roma
        // 长度都是 0，中文歌这次 legacy 往返必然空手而归，却要白等一整个 round-trip。
        if (isChineseLyric(rich)) return rich

        // QQ occasionally serves genuine QRC timing while the rich translation
        // field is empty. The ordinary lyric endpoint can still contain the
        // translation. Keep the QRC syllable timeline and only fill missing
        // annotations from the line-timed response.
        val fallback = runCatching { api.lyrics(track) }.getOrNull() ?: return rich
        return mergeFallbackAnnotations(rich, fallback)
    }

    /**
     * 歌词正文是否以中文为主（CJK 表意文字多于其他字母）。
     *
     * 中文歌在 QQ 侧没有翻译/音译数据，[lyrics] 里那次 legacy 合并可以直接跳过。
     */
    private fun isChineseLyric(document: LyricsDocument): Boolean {
        var cjk = 0
        var otherLetters = 0
        for (line in document.lines) {
            for (character in line.text) {
                when {
                    character.code in CJK_UNIFIED_IDEOGRAPHS || character.code in CJK_EXTENSION_A -> cjk++
                    character.isLetter() -> otherLetters++
                }
            }
        }
        return cjk > 0 && cjk > otherLetters
    }

    override suspend fun resolvePlayback(
        track: MusicTrack,
        quality: AudioQualityTier,
    ): PlaybackResolution = playback.resolve(track, quality)

    override suspend fun writablePlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        playlistWrite.writable(page, pageSize)

    override suspend fun addTrackToPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) = playlistWrite.append(track, playlist)

    override suspend fun removePlaylistMember(playlist: MusicPlaylistSummary, memberId: String) = playlistWrite.remove(playlist, memberId)

    override suspend fun isFavorite(track: MusicTrack): Boolean = favoriteAt(track, sessionProvider())

    private suspend fun favoriteAt(track: MusicTrack, before: QQMusicSession): Boolean {
        require(track.id.sourceId.builtIn == source)
        return playlistWrite.favoriteState(track, before) ?: favorites.isFavorite(track, before)
    }

    override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) = setFavoriteAt(track, favorite, sessionProvider())

    private suspend fun setFavoriteAt(track: MusicTrack, favorite: Boolean, before: QQMusicSession) {
        require(track.id.sourceId.builtIn == source)
        if (!playlistWrite.setFavorite(track, favorite, before)) {
            check(sessionProvider() == before) { "CANCELLED" }
            favorites.setFavorite(track, favorite, before)
        }
    }

    override suspend fun toggleFavorite(track: MusicTrack): Boolean {
        val before = sessionProvider()
        val desired = !favoriteAt(track, before)
        setFavoriteAt(track, desired, before)
        check(sessionProvider() == before) { "CANCELLED" }
        return desired
    }

    override suspend fun homeFeed(
        playlistLimit: Int,
        newSongLimit: Int,
        rankingLimit: Int,
    ): MusicHomeFeed = GuestHomeRequest(playlistLimit, newSongLimit, rankingLimit).select(guestCatalog::home) {
        api.homeFeed(it.playlistLimit, it.newSongLimit, it.rankingLimit)
    }

    override suspend fun accountProfile(): ProviderAccountProfile? = try {
        accountSummary()?.let { ProviderAccountProfile(it.id, it.displayName, it.avatarUrl) }
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (_: Exception) { null }

    private fun accountAt(expected: QQMusicSession): String? = expected.uin.takeIf { expected.isLoggedIn && sessionProvider() == expected }
    private fun matchesGrant(expected: QQMusicSession, fields: Map<String, String>) =
        expected.isLoggedIn && fields["uin"] == expected.uin && fields["qm_keyst"] == expected.musicKey

    override suspend fun accountSummary(): MusicAccountSummary? {
        val expected = sessionProvider()
        val linked = LinkedPluginLibrary.account(context, source, { matchesGrant(expected, it) }) { accountAt(expected) }
        if (linked?.avatarUrl != null) return linked
        // Historical servers may omit the artwork in the scoped response; keep the native profile fallback.
        return api.accountSummary(expected)?.let { if (linked == null) it else it.copy(displayName = linked.displayName) }
    }

    override suspend fun userPlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        userPlaylistsAt(sessionProvider(), page, pageSize)

    private suspend fun userPlaylistsAt(expected: QQMusicSession, page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        qqMusicLibraryRead(expected, sessionProvider,
            linked = { LinkedPluginLibrary.playlists(context, source, page, pageSize,
                { matchesGrant(expected, it) }) { accountAt(expected) } },
            fallback = { api.userPlaylists(page, pageSize, expected) },
        )

    override suspend fun aggregationTracks(page: Int, pageSize: Int): MusicPage<MusicTrack> {
        val before = sessionProvider()
        val collections = userPlaylistsAt(before, page = 1, pageSize = 20).items
        val tracks = collections.flatMap { playlist ->
            try { playlistDetailAt(before, playlist, page = 1, pageSize = pageSize).tracks }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                check(sessionProvider() == before) { "QQ 音乐账号已切换，请刷新" }
                emptyList()
            }
        }.distinctBy { it.id.value }
        check(sessionProvider() == before) { "QQ 音乐账号已切换，请刷新" }
        return MusicPage(tracks, page, pageSize, tracks.size.toLong())
    }

    override suspend fun playlistDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int): MusicPlaylistDetail =
        playlistDetailAt(sessionProvider(), playlist, page, pageSize)

    private suspend fun playlistDetailAt(expected: QQMusicSession, playlist: MusicPlaylistSummary,
        page: Int, pageSize: Int): MusicPlaylistDetail {
        require(playlist.id.sourceId.builtIn == source)
        return qqMusicLibraryRead(expected, sessionProvider,
            linked = { LinkedPluginLibrary.detail(context, playlist, page, pageSize,
                { matchesGrant(expected, it) }) { accountAt(expected) } },
            fallback = {
                val guest = if (expected.cookie.isBlank() && expected.musicKey.isBlank()) {
                    guestCatalog.playlistDetail(playlist, page, pageSize)
                } else null
                check(sessionProvider() == expected) { "QQ 音乐账号已切换，请刷新" }
                guest ?: playlists.detail(playlist, page, pageSize, expected)
            },
        )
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

    private fun mergeFallbackAnnotations(
        rich: LyricsDocument,
        fallback: LyricsDocument,
    ): LyricsDocument {
        if (fallback.lines.isEmpty()) return rich
        return rich.copy(
            lines = rich.lines.map { line ->
                val annotation = fallback.lines
                    .minByOrNull { candidate -> kotlin.math.abs(candidate.timeMs - line.timeMs) }
                    ?.takeIf { candidate -> kotlin.math.abs(candidate.timeMs - line.timeMs) <= AnnotationToleranceMs }
                line.copy(
                    translation = line.translation
                        ?: annotation?.translation?.takeIf(String::isNotBlank),
                    romanization = line.romanization
                        ?: annotation?.romanization?.takeIf(String::isNotBlank),
                    romanizationSyllables = line.romanizationSyllables.ifEmpty {
                        annotation?.romanizationSyllables.orEmpty()
                    },
                )
            },
        )
    }

    private companion object {
        const val AnnotationToleranceMs = 1_500L

        /** CJK 统一表意文字（基本区 + 扩展 A）。 */
        val CJK_UNIFIED_IDEOGRAPHS = 0x4E00..0x9FFF
        val CJK_EXTENSION_A = 0x3400..0x4DBF
    }
}
