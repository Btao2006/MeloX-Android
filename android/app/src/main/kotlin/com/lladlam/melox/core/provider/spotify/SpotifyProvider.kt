package com.lladlam.melox.core.provider.spotify

import com.lladlam.melox.core.music.provider.ReviewedMediaSelection
import android.content.Context
import com.lladlam.melox.core.lyrics.LrcLibLyricsClient
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicAccountSummary
import com.lladlam.melox.core.music.model.MusicAlbumDetail
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistDetail
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.provider.AccountProfileCapability
import com.lladlam.melox.core.music.provider.ProviderAccountProfile
import com.lladlam.melox.core.music.provider.AlbumCapability
import com.lladlam.melox.core.music.provider.ArtistCapability
import com.lladlam.melox.core.music.provider.CatalogSearchCapability
import com.lladlam.melox.core.music.provider.DownloadCapability
import com.lladlam.melox.core.music.provider.FavoriteCapability
import com.lladlam.melox.core.music.provider.LibraryCollectionCapability
import com.lladlam.melox.core.music.provider.LyricsCapability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.PlaybackTrackMatcher
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.PlaylistSubscribeCapability
import com.lladlam.melox.core.music.provider.PlaylistSyncCapability
import com.lladlam.melox.core.music.provider.PlaylistWriteCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import android.net.Uri
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient

/**
 * Spotify provider. Metadata still comes from the official Web API; real
 * playback now goes through [SpotifyLibrespotPlayback] (librespot-java) over
 * Spotify's Access Point, because the Web API has no streaming endpoint.
 */
class SpotifyProvider(
    context: Context,
    clientId: String,
    httpClient: OkHttpClient,
    private val playbackProviders: () -> List<MusicProvider>,
) : com.lladlam.melox.core.music.provider.PlaylistTransferDestination, MusicProvider, SearchCapability, CatalogSearchCapability, PlaybackCapability, DownloadCapability,
    com.lladlam.melox.core.music.provider.LeasedFavoriteImports, FavoriteCapability, UserLibraryCapability, AccountProfileCapability, PlaylistCapability, PlaylistWriteCapability,
    AlbumCapability, ArtistCapability, LyricsCapability,
    LibraryCollectionCapability, PlaylistSyncCapability, PlaylistSubscribeCapability,
    com.lladlam.melox.core.music.provider.PlaylistRemoveMemberCapability,
    com.lladlam.melox.core.music.provider.PlaylistReorderCapability {
    override fun bindDestination(stillSelected: () -> Boolean): com.lladlam.melox.core.music.provider.TransferWriter? {
        val route = LegacySpotifyLibrary.edits
        route.initialize(appContext)
        if (route.enabled.value) return null
        val before = SpotifySessionStore.read(appContext)
        if (!before.isLoggedIn || before.accountId.isBlank() || before.needsRefresh()) return null
        val active = { stillSelected() && !route.enabled.value && SpotifySessionStore.read(appContext) == before && !before.needsRefresh() }
        return com.lladlam.melox.core.music.provider.guardedTransferWriter(active,
            { name -> api.createPlaylist(name, before) },
            { track, destination -> api.addTrackToPlaylist(track, destination, before) })
    }

    override suspend fun selectedFavoriteImport() = LegacySpotifySearch.favoriteImport(appContext)

    override val allowsUniqueTrackRemovalWithoutMembers = true
    override suspend fun removePlaylistMember(playlist: MusicPlaylistSummary, memberId: String) =
        LegacySpotifyLibrary.remove(appContext, playlist, memberId)
    override val allowsTrackReorderWithoutMembers = true
    override suspend fun movePlaylistMember(playlist: MusicPlaylistSummary, memberId: String, anchorId: String, before: Boolean) =
        LegacySpotifyLibrary.move(appContext, playlist, memberId, anchorId, before)

    private val appContext = context.applicationContext
    private val api = SpotifyApiClient(context, clientId, httpClient)
    private val librespot = SpotifyLibrespotPlayback.get(appContext, clientId)
    private val lyricsClient = LrcLibLyricsClient(httpClient)
    private val oauth = SpotifyOAuth(appContext, clientId, httpClient)

    override val source = MusicSource.Spotify
    override val displayName = source.displayName
    override val capabilities = setOf(
        MusicCapability.Search,
        MusicCapability.Playback,
        MusicCapability.Lyrics,
        MusicCapability.Library,
        MusicCapability.Playlists,
        MusicCapability.PlaylistWrite,
        MusicCapability.PlaylistSubscribe,
        MusicCapability.Albums,
        MusicCapability.Artists,
        MusicCapability.Favorites,
    )

    override suspend fun searchSongs(query: String, page: Int, pageSize: Int) =
        LegacySpotifySearch.search(appContext, query, page, pageSize) ?: api.searchSongs(query, page, pageSize)
    override suspend fun searchPlaylists(query: String, page: Int, pageSize: Int) =
        LegacySpotifySearch.playlists(appContext, query, page, pageSize) ?: api.searchPlaylists(query, page, pageSize)
    override suspend fun searchAlbums(query: String, page: Int, pageSize: Int) =
        LegacySpotifySearch.albums(appContext, query, page, pageSize) ?: api.searchAlbums(query, page, pageSize)
    override suspend fun searchArtists(query: String, page: Int, pageSize: Int) =
        LegacySpotifySearch.artists(appContext, query, page, pageSize) ?: api.searchArtists(query, page, pageSize)
    override suspend fun accountProfile(): ProviderAccountProfile? = api.accountProfile()

    override suspend fun accountSummary(): MusicAccountSummary? = api.accountSummary()
    override suspend fun userPlaylists(page: Int, pageSize: Int) =
        LegacySpotifyLibrary.playlists(appContext, page, pageSize) ?: api.userPlaylists(page, pageSize)
    override suspend fun writablePlaylists(page: Int, pageSize: Int) =
        LegacySpotifyLibrary.writable(appContext, page, pageSize) ?: api.writablePlaylists(page, pageSize)
    override suspend fun playlistDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int): MusicPlaylistDetail =
        LegacySpotifyDetails.playlist(appContext, playlist, page, pageSize) ?: api.playlistDetail(playlist, page, pageSize)
    override suspend fun albumDetail(album: MusicAlbumSummary, page: Int, pageSize: Int): MusicAlbumDetail =
        LegacySpotifyDetails.album(appContext, album, page, pageSize) ?: api.albumDetail(album, page, pageSize)
    override suspend fun artistDetail(artist: MusicArtistSummary, page: Int, pageSize: Int): MusicArtistDetail =
        LegacySpotifyDetails.artist(appContext, artist, page, pageSize) ?: api.artistDetail(artist, page, pageSize)
    override suspend fun lyrics(track: MusicTrack): LyricsDocument {
        require(track.id.source == source)
        return lyricsClient.lyrics(
            title = track.title,
            artist = track.artists.firstOrNull()?.name.orEmpty(),
            durationMs = track.durationMs ?: 0L,
        )
    }

    override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) {
        if (!LegacySpotifyFavorites.setFavorite(appContext, track, favorite)) api.setFavorite(track, favorite)
    }
    override suspend fun addTrackToPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) {
        if (!LegacySpotifyLibrary.append(appContext, track, playlist)) api.addTrackToPlaylist(track, playlist)
    }

    override suspend fun isPlaylistSubscribed(playlist: MusicPlaylistSummary): Boolean {
        require(playlist.id.source == source)
        return api.isPlaylistSubscribed(playlist)
    }

    override suspend fun setPlaylistSubscribed(playlist: MusicPlaylistSummary, subscribed: Boolean) {
        require(playlist.id.source == source)
        api.setPlaylistSubscribed(playlist, subscribed)
    }

    override suspend fun savedAlbums(page: Int, pageSize: Int) =
        LegacySpotifyLibrary.albums(appContext, page, pageSize) ?: api.savedAlbums(page, pageSize)
    override suspend fun followedArtists(page: Int, pageSize: Int) =
        LegacySpotifyLibrary.artists(appContext, page, pageSize) ?: api.followedArtists(page, pageSize)

    override suspend fun createPlaylist(name: String) =
        LegacySpotifyLibrary.create(appContext, name) ?: api.createPlaylist(name)

    override suspend fun renamePlaylist(playlist: MusicPlaylistSummary, name: String) {
        require(playlist.id.source == source)
        if (!LegacySpotifyLibrary.rename(appContext, playlist, name)) api.renamePlaylist(playlist, name)
    }

    override val canDeletePlaylists = true

    override suspend fun deletePlaylist(playlist: MusicPlaylistSummary) {
        require(playlist.id.source == source)
        if (!LegacySpotifyLibrary.unfollow(appContext, playlist)) api.deletePlaylist(playlist)
    }

    override suspend fun removeTrackFromPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) {
        require(track.id.source == source && playlist.id.source == source)
        api.removeTrackFromPlaylist(track, playlist)
    }

    override suspend fun reorderPlaylistTrack(playlist: MusicPlaylistSummary, track: MusicTrack, newIndex: Int) {
        require(playlist.id.source == source && track.id.source == source)
        api.reorderPlaylistTrack(playlist, track, newIndex)
    }

    /**
     * Close the live librespot session and drop the stored credentials of the
     * previous account. Called on logout / account change.
     */
    fun invalidatePlaybackSession() {
        librespot.invalidate()
    }

    private suspend fun reviewedMedia(track: MusicTrack, quality: AudioQualityTier, download: Boolean): PlaybackResolution.Playable? {
        val gate = com.lladlam.melox.core.plugin.ReviewedSpotifyMedia.binding
        if (track.id.sourceId.builtIn != source || !gate.accepts(track.id.value) ||
            track.availability in setOf(com.lladlam.melox.core.music.model.TrackAvailability.PreviewOnly,
                com.lladlam.melox.core.music.model.TrackAvailability.Unavailable)) return null
        val before = SpotifySessionStore.read(appContext)
        if (before.accountId.isBlank()) return null
        val result = LegacySpotifySearch.readScoped(appContext, gate,
            if (download) MusicCapability.Download else MusicCapability.Playback) { current ->
            val mapped = track.copy(id = MusicResourceId(gate.source, track.id.value))
            if (download) resolveDownload(mapped, quality, current) else resolvePlayback(mapped, quality, current)
        }
        check(SpotifySessionStore.read(appContext).accountId == before.accountId) { "Spotify 账号已切换" }
        val playable = result as? PlaybackResolution.Playable ?: return null
        return playable.takeIf { it.nativeSpotifyFile != null && it.nativeMediaCurrent?.invoke() == true }
    }

    /**
     * Real Spotify playback through librespot. Falls back to the existing
     * cross-source matching only when the Access Point is unavailable.
     */
    override suspend fun resolvePlayback(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution =
        coroutineScope {
            if (track.id.sourceId.builtIn != MusicSource.Spotify) {
                return@coroutineScope PlaybackResolution.Unavailable("Spotify provider 只能解析 Spotify 曲目")
            }
            reviewedMedia(track, quality, download = false)?.let { return@coroutineScope it }
            val raw = SpotifySessionStore.read(appContext)
            if (!raw.isLoggedIn) {
                return@coroutineScope PlaybackResolution.LoginRequired
            }
            val spSession = try { api.verifiedPlaybackSession(raw) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { return@coroutineScope PlaybackResolution.LoginRequired }
            fun same() = SpotifySessionStore.read(appContext) == spSession
            // Ensure the librespot session is connected.
            runCatching { librespot.connect(spSession) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            check(same()) { "Spotify 账号已变更" }
            if (librespot.isConnected) {
                val result = runCatching {
                    librespot.resolveToFile(track.id.value, spSession).getOrThrow()
                }
                result.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
                check(same()) { "Spotify 账号已变更" }
                result.onSuccess { file ->
                    return@coroutineScope mediaFile(file, quality, ::same)
                }
            }
            // Fallback: match against other sources.
            resolveFallback(track, quality, ::same).also { check(same()) }
        }

    override suspend fun resolveDownload(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution {
        if (track.id.sourceId.builtIn != MusicSource.Spotify) {
            return PlaybackResolution.Unavailable("Spotify provider 只能下载 Spotify 曲目")
        }
        reviewedMedia(track, quality, download = true)?.let { return it }
        val before = SpotifySessionStore.read(appContext)
        if (!before.isLoggedIn) return PlaybackResolution.LoginRequired
        // Unverified queued tasks must not adopt whichever account signs in before retry.
        val session = try { api.ensureFresh(before).also { check(it.accountId.isNotBlank()) } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { return PlaybackResolution.LoginRequired }
        val file = runCatching {
            librespot.connect(session)
            librespot.resolveToFile(track.id.value, session).getOrThrow()
        }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException) throw it
            return PlaybackResolution.Unavailable(it.message ?: "Spotify 下载失败")
        }
        check(SpotifySessionStore.read(appContext) == session) { "Spotify 账号已切换，请重新下载" }
        val result = mediaFile(file, quality) { SpotifySessionStore.read(appContext) == session }
        return if (result.actualQuality != null && result.format != null) result
        else PlaybackResolution.Unavailable("无法确认 Spotify 文件的实际编码或音质")
    }

    private suspend fun mediaFile(file: java.io.File, quality: AudioQualityTier, current: () -> Boolean): PlaybackResolution.Playable =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            fun accessible() = current() && file.isFile && file.length() > 0L
            check(accessible()) { "Spotify 账号已切换" }
            val facts = SpotifyMediaFacts.read(file)
            check(accessible()) { "Spotify 账号已切换" }
            PlaybackResolution.Playable(Uri.fromFile(file).toString(), requestedQuality = quality,
                actualQuality = facts.tier, format = facts.format, bitrate = facts.bitrate, nativeMediaCurrent = ::accessible)
        }

    private suspend fun resolveFallback(track: MusicTrack, quality: AudioQualityTier, current: () -> Boolean): PlaybackResolution {
        if (track.title.isBlank() || track.artists.isEmpty()) {
            return PlaybackResolution.Unavailable("Spotify fallback 缺少曲目标题或艺人信息")
        }
        val query = "${track.title} ${track.artists.first().name}"
        val providers = playbackProviders().filter {
            it.sourceId.builtIn != null && it.sourceId.builtIn != MusicSource.Spotify && it is SearchCapability && it is PlaybackCapability
        }
        val candidates = coroutineScope {
            providers.map { provider ->
                async {
                    val search = provider as? SearchCapability ?: return@async emptyList<MusicTrack>()
                    try { search.searchSongs(query, 1, 10).items }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { emptyList() }
                }
            }
        }.awaitAll().flatten()
        val ranked = PlaybackTrackMatcher.rank(track, candidates, excludedSource = MusicSource.Spotify)
        val ordered = ReviewedMediaSelection.order(appContext, MusicSource.Spotify, quality, ranked, current) {
            ReviewedMediaSelection.Choice(score = it.score,
                priority = if (it.candidate.availability == com.lladlam.melox.core.music.model.TrackAvailability.PreviewOnly) 1 else 0)
        }
        var preview: PlaybackResolution.Preview? = null
        for (match in ordered) {
            check(current())
            val provider = providers.firstOrNull { it.sourceId == match.candidate.id.sourceId }
            val playback = provider as? PlaybackCapability ?: continue
            val resolution = try { playback.resolvePlayback(match.candidate, quality) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { continue }
            when (resolution) {
                is PlaybackResolution.Playable -> if (resolution.nativeMediaCurrent?.invoke() != false)
                    return resolution.copy(nativeMediaCurrent = { current() && resolution.nativeMediaCurrent?.invoke() != false })
                is PlaybackResolution.Preview -> if (preview == null && resolution.nativeMediaCurrent?.invoke() != false)
                    preview = resolution.copy(nativeMediaCurrent = { current() && resolution.nativeMediaCurrent?.invoke() != false })
                else -> Unit
            }
        }
        return preview ?: PlaybackResolution.Unavailable("未找到可可靠匹配的非 Spotify 音源")
    }
}
