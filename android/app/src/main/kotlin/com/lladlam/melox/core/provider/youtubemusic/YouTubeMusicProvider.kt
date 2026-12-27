package com.lladlam.melox.core.provider.youtubemusic

import org.json.JSONObject
import com.lladlam.melox.core.music.provider.ReviewedMediaSelection
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.music.provider.ReviewedGuestCatalog
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import android.content.Context
import android.net.Uri
import com.lladlam.melox.core.lyrics.LrcLibLyricsClient
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicAccountSummary
import com.lladlam.melox.core.music.model.MusicAlbumDetail
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistDetail
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicHomeFeed
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicRankingSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.provider.AccountProfileCapability
import com.lladlam.melox.core.music.provider.ProviderAccountProfile
import com.lladlam.melox.core.music.provider.AlbumCapability
import com.lladlam.melox.core.music.provider.ArtistCapability
import com.lladlam.melox.core.music.provider.CatalogSearchCapability
import com.lladlam.melox.core.music.provider.DownloadCapability
import com.lladlam.melox.core.music.provider.FavoriteCapability
import com.lladlam.melox.core.music.provider.HomeFeedCapability
import com.lladlam.melox.core.music.provider.LibraryCollectionCapability
import com.lladlam.melox.core.music.provider.LibrarySessionCapability
import com.lladlam.melox.core.music.provider.LyricsCapability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.PlaylistSubscribeCapability
import com.lladlam.melox.core.music.provider.PlaylistSyncCapability
import com.lladlam.melox.core.music.provider.PlaylistWriteCapability
import com.lladlam.melox.core.music.provider.RankingCatalogCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import com.lladlam.melox.core.music.provider.loadAllPlaylistTracks
import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.AlbumItem
import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.ArtistItem
import com.metrolist.innertube.models.PlaylistItem
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.YouTubeClient
import com.metrolist.innertube.models.YTItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.StreamInfo
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.atomic.AtomicBoolean

/** Square-compatible YouTube Music backend: InnerTube catalogue, NewPipe streams. */
class YouTubeMusicProvider(
    context: Context,
    private val httpClient: okhttp3.OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
) : com.lladlam.melox.core.music.provider.PlaylistTransferDestination, MusicProvider, SearchCapability, CatalogSearchCapability, PlaybackCapability,
    DownloadCapability, FavoriteCapability, UserLibraryCapability, AccountProfileCapability, PlaylistCapability, PlaylistWriteCapability,
    AlbumCapability, ArtistCapability, HomeFeedCapability, LyricsCapability, RankingCatalogCapability,
    LibraryCollectionCapability, LibrarySessionCapability, PlaylistSyncCapability, PlaylistSubscribeCapability {
    private val appContext = context.applicationContext
    private val session: YouTubeSession
        get() = YouTubeSessionStore.read(appContext)

    init {
        YouTubeSessionStore.apply(appContext)
    }

    override val librarySessionRevision = YouTubeSessionStore.revision
    override val source = MusicSource.YouTubeMusic
    override val displayName = source.displayName
    override val capabilities = setOf(
        MusicCapability.Search,
        MusicCapability.Playback,
        MusicCapability.Lyrics,
        MusicCapability.Library,
        MusicCapability.Favorites,
        MusicCapability.Rankings,
        MusicCapability.Playlists,
        MusicCapability.PlaylistWrite,
        MusicCapability.PlaylistSubscribe,
        MusicCapability.Albums,
        MusicCapability.Artists,
        MusicCapability.HomeRecommendations,
    )

    private val newPipeInitialised = AtomicBoolean(false)
    private val lyricsClient = LrcLibLyricsClient(httpClient)
    private val catalogPager = YouTubeCursorPager<YTItem> { "${it.javaClass.simpleName}:${it.id}" }
    private val playlistPager = YouTubeCursorPager<SongItem>(strictContinuation = true) { it.setVideoId?.takeIf(String::isNotBlank) }
    private val playlistSummaries = java.util.concurrent.ConcurrentHashMap<String, MusicPlaylistSummary>()

    private val mutationGeneration = java.util.concurrent.atomic.AtomicLong()
    private fun requestKey(value: String): String =
        "$value:${mutationGeneration.get()}:${YouTubeSessionStore.authFingerprint(appContext)}:${appContext.resources.configuration.locales[0].toLanguageTag()}"

    private val legacySearch = LegacyYouTubeSearch(appContext)
    private val legacyHomeMedia = legacyYouTubeHomeMedia { YouTubeSessionStore.apply(appContext) }
    private val legacyCharts = legacyYouTubeCharts { YouTubeSessionStore.apply(appContext) }

    private val guestCatalog = ReviewedGuestCatalog(appContext, ReviewedMigrationPackages.youtube, {
        if (YouTubeSessionStore.read(appContext).isLoggedIn) null else Triple(YouTubeSessionStore.revision.value,
            YouTubeSessionStore.authFingerprint(appContext), appContext.resources.configuration.locales[0].toLanguageTag())
    }, com.lladlam.melox.core.music.provider.GuestCatalogContract(
        acceptsRankingKey = { id -> id.isNotBlank() && id.length <= 512 && id.none { it.isISOControl() } },
        requireRequestedHomeSections = true, strictOperations = setOf("playlists", "artists", "albums"),
    )) { LegacyYouTubeSearch.legacyTrack(it) }

    override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> =
        legacySearch.search(query, page, pageSize) {
            search(query, page, pageSize, YouTube.SearchFilter.FILTER_SONG) { item -> (item as? SongItem)?.toMusicTrack() }
        }

    override suspend fun searchPlaylists(query: String, page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        guestCatalog.playlists(query, page, pageSize) ?:
        search(query, page, pageSize, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST) { item ->
            (item as? PlaylistItem)?.toPlaylistSummary()
        }

    override suspend fun searchAlbums(query: String, page: Int, pageSize: Int): MusicPage<MusicAlbumSummary> =
        guestCatalog.albums(query, page, pageSize) ?:
        search(query, page, pageSize, YouTube.SearchFilter.FILTER_ALBUM) { item ->
            (item as? AlbumItem)?.toAlbumSummary()
        }

    override suspend fun searchArtists(query: String, page: Int, pageSize: Int): MusicPage<MusicArtistSummary> =
        guestCatalog.artists(query, page, pageSize) ?:
        search(query, page, pageSize, YouTube.SearchFilter.FILTER_ARTIST) { item ->
            (item as? ArtistItem)?.toArtistSummary()
        }

    override suspend fun accountProfile(): ProviderAccountProfile? = withContext(Dispatchers.IO) {
        val activeSession = YouTubeSessionStore.apply(appContext)
        if (!activeSession.isLoggedIn) return@withContext null
        ProviderAccountProfile(
            id = activeSession.pageId.ifBlank { activeSession.dataSyncId }.ifBlank { "youtube" },
            nickname = activeSession.accountName.ifBlank { "YouTube Music" },
        )
    }

    // Legacy account caches are keyed by the original channel identity, never by a plugin projection.
    override suspend fun accountSummary(): MusicAccountSummary? = rawAccountSummary()

    private suspend fun rawAccountSummary(): MusicAccountSummary? = withContext(Dispatchers.IO) {
        val activeSession = YouTubeSessionStore.apply(appContext)
        if (!activeSession.isLoggedIn) return@withContext null
        // account_menu supplies display metadata, not library authorization.
        // Its failure used to turn a saved login into a misleading login prompt
        // and prevented the authenticated library request from running at all.
        // Like Square, use the saved account here and validate with library().
        MusicAccountSummary(
            source = source,
            id = activeSession.pageId.ifBlank { activeSession.dataSyncId }.ifBlank { "youtube" },
            displayName = activeSession.accountName.ifBlank { "YouTube Music" },
        )
    }

    private val privateLists = YouTubePrivateListPages<PluginMusicProvider>()
    private val playlistDetails = YouTubePrivateListPages<PluginMusicProvider>(maxPluginWidth = 200)

    private suspend fun <T : Any> readChannelCatalog(shelf: String, page: Int, size: Int,
        native: suspend (YouTubeSessionStore.CatalogPin) -> T,
        routes: YouTubePrivateListPages<PluginMusicProvider> = privateLists,
        reviewed: suspend PluginMusicProvider.(() -> Boolean) -> T,
    ): T = withContext(Dispatchers.IO) {
        val pin = YouTubeSessionStore.catalogPin(appContext)
        // Raw credentials stay in the active call; only non-secret revisions/locale are retained.
        fun scope(): YouTubePrivateListScope {
            check(YouTubeSessionStore.current(appContext, pin)) { "YouTube Music 频道已切换，请刷新" }
            return YouTubePrivateListScope(pin.revision, pin.expired, mutationGeneration.get(),
                appContext.resources.configuration.locales[0].toLanguageTag())
        }
        routes.read(shelf, page, size, ::scope, { LegacyYouTubeLibrary.selected(appContext, pin) },
            native = { native(pin) },
            reviewed = { selected, current ->
                LegacyYouTubeLibrary.read(appContext, pin, selected) { guard -> reviewed(this) { current() && guard() } }
            },
        )
    }

    override suspend fun userPlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        readChannelCatalog("playlists", page, pageSize, { rawUserPlaylists(page, pageSize, it) }) { guard ->
            val result = reviewedLegacyYouTubePlaylists(page, pageSize, guard)
            result.copy(items = result.items.map { it.copy(id = LegacyYouTubeLibrary.legacy(it.id)) })
        }

    internal suspend fun rawUserPlaylists(page: Int, pageSize: Int,
        pin: YouTubeSessionStore.CatalogPin = YouTubeSessionStore.catalogPin(appContext), current: () -> Boolean = { true }): MusicPage<MusicPlaylistSummary> =
        libraryPage(page, pageSize, LIKED_PLAYLISTS_BROWSE_ID, includeLiked = true, pin = pin, current = current) {
            (it as? PlaylistItem)?.toPlaylistSummary()
        }

    override suspend fun writablePlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        libraryPage(page, pageSize, LIKED_PLAYLISTS_BROWSE_ID, writableOnly = true) {
            (it as? PlaylistItem)?.toPlaylistSummary()
        }

    private suspend fun <T> mutate(input: JSONObject, before: YouTubeSession = session,
        action: suspend (JSONObject) -> T): T = withContext(Dispatchers.IO) {
        check(before.isLoggedIn) { "请先登录 YouTube Music" }
        try {
            LegacyYouTubeMutation.dispatch(appContext, before, input, action)
        } finally {
            // Even an ambiguous response may have changed the server-side collection.
            playlistSummaries.clear()
            mutationGeneration.incrementAndGet()
        }
    }

    private fun edit(action: String, playlist: MusicPlaylistSummary): JSONObject {
        require(playlist.id.source == source)
        val id = LegacyYouTubeLibrary.playlistId(playlist.id.value)
        check(playlist.isEditable != false && id != LIKED_SONGS_PLAYLIST_ID) {
            "这个 YouTube 歌单不可编辑"
        }
        return JSONObject().put("action", action).put("playlist", id)
    }
    override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) {
        require(track.id.source == source)
        mutate(JSONObject().put("action", "favorite").put("song", track.id.value).put("value", favorite)) {
            YouTube.likeVideo(it.getString("song"), it.getBoolean("value")).getOrThrow()
        }
    }
    override suspend fun addTrackToPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) {
        require(track.id.source == source && playlist.id.source == source)
        if (LegacyYouTubeLibrary.playlistId(playlist.id.value) == LIKED_SONGS_PLAYLIST_ID) return setFavorite(track, true)
        mutate(edit("append", playlist).put("song", track.id.value)) {
            YouTube.addToPlaylist(it.getString("playlist"), it.getString("song")).getOrThrow()
        }
    }

    override suspend fun savedAlbums(page: Int, pageSize: Int): MusicPage<MusicAlbumSummary> =
        readChannelCatalog("albums", page, pageSize, { rawAlbums(page, pageSize, it) }) { guard ->
            val result = savedAlbums(page, pageSize, guard)
            result.copy(items = result.items.map { row -> row.copy(id = LegacyYouTubeLibrary.legacy(row.id), artists = row.artists.map {
                it.copy(id = it.id?.let(LegacyYouTubeLibrary::legacy))
            }) })
        }

    internal suspend fun rawAlbums(page: Int, pageSize: Int,
        pin: YouTubeSessionStore.CatalogPin = YouTubeSessionStore.catalogPin(appContext), current: () -> Boolean = { true }): MusicPage<MusicAlbumSummary> =
        libraryPage(page, pageSize, SAVED_ALBUMS_BROWSE_ID, pin = pin, current = current) { (it as? AlbumItem)?.toAlbumSummary() }

    override suspend fun followedArtists(page: Int, pageSize: Int): MusicPage<MusicArtistSummary> =
        readChannelCatalog("artists", page, pageSize, { rawArtists(page, pageSize, it) }) { guard ->
            val result = followedArtists(page, pageSize, guard)
            result.copy(items = result.items.map { it.copy(id = LegacyYouTubeLibrary.legacy(it.id)) })
        }

    internal suspend fun rawArtists(page: Int, pageSize: Int,
        pin: YouTubeSessionStore.CatalogPin = YouTubeSessionStore.catalogPin(appContext), current: () -> Boolean = { true }): MusicPage<MusicArtistSummary> =
        libraryPage(page, pageSize, FOLLOWED_ARTISTS_BROWSE_ID, pin = pin, current = current) { (it as? ArtistItem)?.toArtistSummary() }

    override fun bindDestination(stillSelected: () -> Boolean): com.lladlam.melox.core.music.provider.TransferWriter? {
        val before = YouTubeSessionStore.read(appContext)
        if (!before.isLoggedIn) return null
        val generation = YouTubeSessionStore.revision.value
        val active = { stillSelected() && YouTubeSessionStore.revision.value == generation && YouTubeSessionStore.read(appContext) == before }
        return com.lladlam.melox.core.music.provider.guardedTransferWriter(active, { title ->
            mutate(JSONObject().put("action", "create").put("name", title.ifBlank { "New playlist" }), before) {
                check(active())
                val id = YouTube.createPlaylist(it.getString("name"))
                require(id.isNotBlank() && id != LIKED_SONGS_PLAYLIST_ID)
                MusicPlaylistSummary(MusicResourceId(source, id), it.getString("name"), isEditable = true)
            }
        }, { track, destination ->
            require(track.id.sourceId.builtIn == source && destination.id.sourceId.builtIn == source)
            mutate(edit("append", destination).put("song", track.id.value), before) {
                check(active())
                YouTube.addToPlaylist(it.getString("playlist"), it.getString("song")).getOrThrow()
                Unit
            }
        })
    }

    override suspend fun createPlaylist(name: String): MusicPlaylistSummary =
        mutate(JSONObject().put("action", "create").put("name", name.ifBlank { "New playlist" })) {
            val title = it.getString("name")
            val id = YouTube.createPlaylist(title)
            require(id.isNotBlank() && id != LIKED_SONGS_PLAYLIST_ID)
            MusicPlaylistSummary(MusicResourceId(source, id), title, isEditable = true)
        }

    override suspend fun renamePlaylist(playlist: MusicPlaylistSummary, name: String) {
        require(name.isNotBlank())
        mutate(edit("rename", playlist).put("name", name)) {
            YouTube.renamePlaylist(it.getString("playlist"), it.getString("name")).getOrThrow()
        }
    }

    private fun member(track: MusicTrack): String {
        val meta = track.providerMetadata as? ProviderTrackMetadata.YouTube
        require(track.id.source == source && meta?.videoId == track.id.value)
        return meta?.setVideoId?.takeIf(String::isNotBlank) ?: error("缺少 YouTube 歌单成员标识，请刷新")
    }

    override suspend fun removeTrackFromPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) {
        require(track.id.source == source && playlist.id.source == source)
        if (LegacyYouTubeLibrary.playlistId(playlist.id.value) == LIKED_SONGS_PLAYLIST_ID) return setFavorite(track, false)
        val before = session
        check(before.isLoggedIn) { "请先登录 YouTube Music" }
        val target = member(track)
        val input = edit("remove", playlist).put("song", track.id.value).put("member", target)
        val all = loadAllPlaylistTracks(playlist)
        check(session == before && all.summary.isEditable == true && all.tracks.count {
            it.id == track.id && (it.providerMetadata as? ProviderTrackMetadata.YouTube)?.setVideoId == target
        } == 1) { "歌单成员或频道已变化，请刷新" }
        mutate(input, before) {
            YouTube.removeFromPlaylist(it.getString("playlist"), it.getString("song"), it.getString("member")).getOrThrow()
        }
    }

    override suspend fun reorderPlaylistTrack(playlist: MusicPlaylistSummary, track: MusicTrack, newIndex: Int) {
        val before = session
        check(before.isLoggedIn)
        val input = edit("move", playlist)
        val moving = member(track)
        val all = loadAllPlaylistTracks(playlist)
        check(before == session && all.hasMore == false && all.summary.isEditable == true) { "歌单未完整加载或账号已切换" }
        val members = all.tracks.map(::member)
        val index = members.indexOf(moving)
        require(index >= 0 && all.tracks[index].id == track.id && members.distinct().size == members.size)
        require(newIndex in members.indices)
        if (index == newIndex) return
        val rest = members.toMutableList().also { it.removeAt(index) }
        input.put("member", moving)
        rest.getOrNull(newIndex)?.let { input.put("successor", it) }
        mutate(input, before) {
            YouTube.moveSongPlaylist(it.getString("playlist"), it.getString("member"), it.opt("successor") as? String).getOrThrow()
        }
    }

    override val canDeletePlaylists = true
    override suspend fun deletePlaylist(playlist: MusicPlaylistSummary) {
        val input = edit("delete", playlist)
        val before = session
        check(before.isLoggedIn)
        val latest = playlistDetail(playlist, 1, 1).summary
        check(latest.id == playlist.id && latest.isEditable == true && before == session) { "当前频道无法删除此歌单" }
        mutate(input, before) { YouTube.deletePlaylist(it.getString("playlist")).getOrThrow() }
    }

    private val rankingDirectory = YouTubeRankingDirectory()
    private val rankingTrackPages = YouTubeRankingTrackPages()

    override suspend fun rankings(page: Int, pageSize: Int): MusicPage<MusicRankingSummary> = withContext(Dispatchers.IO) {
        val scope = requestKey("rankings:$pageSize")
        rankingDirectory.page(scope, page, pageSize,
            reviewed = { guestCatalog.rankings(page, pageSize) },
            native = {
                val rows = legacyCharts.summaries()
                check(requestKey("rankings:$pageSize") == scope) { "YouTube Music 榜单已变更，请刷新" }
                rows
            },
        )
    }

    override suspend fun rankingTracks(
        ranking: MusicRankingSummary,
        page: Int,
        pageSize: Int,
    ): MusicPage<MusicTrack> = withContext(Dispatchers.IO) {
        require(ranking.id.source == source)
        guestCatalog.rankingTracks(ranking, page, pageSize)?.let { return@withContext it }
        val key = "ranking-tracks:${ranking.id.value}:$pageSize"
        val scope = requestKey(key)
        fun verifyScope() = check(requestKey(key) == scope) { "YouTube Music 榜单已变更，请刷新" }
        rankingTrackPages.page(scope, page, pageSize, ::verifyScope) {
            legacyCharts.tracks(ranking.id.value, ::verifyScope)
        }
    }

    override suspend fun playlistDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int): MusicPlaylistDetail {
        require(playlist.id.sourceId.builtIn == source)
        return readChannelCatalog("detail:${playlist.id.value}", page, pageSize,
            native = { pin ->
                val guest = if (!pin.session.isLoggedIn) guestCatalog.playlistDetail(playlist, page, pageSize) else null
                guest ?: rawPlaylistDetail(playlist, page, pageSize, pin)
            }, routes = playlistDetails,
        ) { guard ->
            val target = playlist.copy(id = LegacyYouTubeLibrary.pluginId(playlist.id))
            LegacyYouTubeLibrary.detailWindow(playlist, target, page, pageSize) { p, n ->
                reviewedLegacyYouTubeDetail(target, p, n, guard)
            }
        }
    }

    internal suspend fun rawPlaylistDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int,
        pin: YouTubeSessionStore.CatalogPin, current: () -> Boolean = { true }): MusicPlaylistDetail = withContext(Dispatchers.IO) {
        val requested = playlist.id.value
        require(playlist.id.sourceId.builtIn == source && LegacyYouTubeLibrary.binding.accepts(requested))
        val normalized = LegacyYouTubeLibrary.playlistId(requested)
        val key = requestKey("playlist:$requested:${pin.revision}")
        fun verify() = check(current() && YouTubeSessionStore.current(appContext, pin) && key == requestKey("playlist:$requested:${pin.revision}")) {
            "YouTube Music 频道或歌单已变更，请刷新"
        }
        val result = YouTubeSessionStore.catalog(appContext, pin, current) { channel ->
            playlistPager.page(key, page, pageSize, first = {
                verify()
                val initial = channel.playlist(normalized).getOrThrow()
                verify()
                require(LegacyYouTubeLibrary.playlistId(initial.playlist.id) == normalized && initial.playlist.title.isNotBlank()) {
                    "当前频道未返回可用的 YouTube Music 歌单"
                }
                if (playlistSummaries.size >= 24) playlistSummaries.clear()
                playlistSummaries[key] = initial.playlist.toPlaylistSummary().copy(id = playlist.id,
                    description = initial.playlist.description?.takeIf(String::isNotBlank),
                    isEditable = initial.playlist.isEditable && normalized != LIKED_SONGS_PLAYLIST_ID)
                YouTubeCursorPager.Batch(initial.songs, initial.songsContinuation ?: initial.continuation)
            }, next = { cursor ->
                verify()
                val more = channel.playlistContinuation(cursor).getOrThrow()
                verify()
                YouTubeCursorPager.Batch(more.songs, more.continuation)
            })
        }
        verify()
        val summary = playlistSummaries[key] ?: playlist.copy(isEditable = false)
        MusicPlaylistDetail(summary, result.items.map { it.toMusicTrack() }, result.total, result.hasMore,
            preservesRepeatedTracks = true)
    }

    override suspend fun isPlaylistSubscribed(playlist: MusicPlaylistSummary): Boolean =
        withContext(Dispatchers.IO) {
            require(playlist.id.source == source)
            YouTubeSessionStore.apply(appContext)
            YouTube.isPlaylistSaved(playlist.id.value).getOrElse { throw it }
        }

    override suspend fun setPlaylistSubscribed(playlist: MusicPlaylistSummary, subscribed: Boolean) {
        require(playlist.id.source == source)
        require(playlist.id.value.removePrefix("VL") != LIKED_SONGS_PLAYLIST_ID)
        val input = JSONObject().put("action", "subscribe").put("playlist", playlist.id.value).put("value", subscribed)
        mutate(input) { check(YouTube.savePlaylist(it.getString("playlist"), it.getBoolean("value")).getOrThrow()) }
    }

    override suspend fun albumDetail(
        album: MusicAlbumSummary,
        page: Int,
        pageSize: Int,
    ): MusicAlbumDetail = withContext(Dispatchers.IO) {
        guestCatalog.fullAlbum(album)?.let { return@withContext it }
        val result = YouTube.album(album.id.value).getOrThrow()
        val tracks = result.songs.map { it.toMusicTrack() }
        MusicAlbumDetail(result.album.toAlbumSummary(), tracks, tracks.size.toLong())
    }

    override suspend fun artistDetail(
        artist: MusicArtistSummary,
        page: Int,
        pageSize: Int,
    ): MusicArtistDetail = withContext(Dispatchers.IO) {
        guestCatalog.fullArtist(artist)?.let { return@withContext it }
        val result = YouTube.artist(artist.id.value).getOrThrow()
        val tracks = result.sections.flatMap { it.items }.filterIsInstance<SongItem>().map { it.toMusicTrack() }
        MusicArtistDetail(result.artist.toArtistSummary(), tracks, tracks.size.toLong())
    }

    /**
     * YouTube Music's own home, folded into the three shelves the home screen draws.
     *
     * Playlists and albums become the collection row, songs become the track row,
     * and the charts page becomes the ranking row.
     */
    override suspend fun homeFeed(
        playlistLimit: Int,
        newSongLimit: Int,
        rankingLimit: Int,
    ): MusicHomeFeed = withContext(Dispatchers.IO) {
        readYouTubeHomeShelves(playlistLimit, newSongLimit, rankingLimit,
            reviewed = { guestCatalog.home(playlistLimit, newSongLimit, rankingLimit) },
            media = { legacyHomeMedia.read(playlistLimit, newSongLimit) },
            charts = legacyCharts::summaries,
        )
    }

    override suspend fun lyrics(track: MusicTrack): LyricsDocument {
        require(track.id.source == source)
        return lyricsClient.lyrics(
            title = track.title,
            artist = track.artists.firstOrNull()?.name.orEmpty(),
            durationMs = track.durationMs ?: 0L,
        )
    }

    override suspend fun resolvePlayback(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution {
        require(track.id.source == source) { "YouTubeMusicProvider cannot handle ${track.id.source}" }
        return withContext(Dispatchers.IO) {
            runCatching {
                ensureNewPipe()
                val before = session
                val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=${track.id.value}")
                val streams = info.audioStreams.filter { it.content.isNotBlank() }
                // YouTube only serves lossy audio, so never report the requested
                // Lossless/Hi-Res tier as if it had been delivered. Pick the stream
                // closest to the requested data rate and report its real tier.
                val targetBitrate = when (quality) {
                    AudioQualityTier.Standard -> 128
                    AudioQualityTier.High -> 256
                    else -> Int.MAX_VALUE
                }
                val safe = streams.filter { it.content.startsWith("https://", true) }
                    .sortedBy { if (it.averageBitrate <= 0) Long.MAX_VALUE else kotlin.math.abs(it.averageBitrate.toLong() - targetBitrate) }
                val stream = ReviewedMediaSelection.order(appContext, source, quality, safe, { session == before }) {
                    ReviewedMediaSelection.Choice(if (it.averageBitrate >= 256) AudioQualityTier.High else AudioQualityTier.Standard,
                        it.averageBitrate.coerceIn(0, 2_000_000) * 1_000, it.format?.suffix.orEmpty())
                }.firstOrNull() ?: error("YouTube Music 无可用音频流")
                check(session == before) { "YouTube Music 账号已切换" }
                val actualQuality = when {
                    stream.averageBitrate >= 256 -> AudioQualityTier.High
                    else -> AudioQualityTier.Standard
                }
                PlaybackResolution.Playable(
                    url = stream.content,
                    requestedQuality = quality,
                    actualQuality = actualQuality,
                    bitrate = stream.averageBitrate.takeIf { it > 0 }?.times(1_000),
                    format = stream.format?.suffix,
                    expiresAtEpochMs = System.currentTimeMillis() + STREAM_URL_TTL_MS,
                )
            }.getOrElse {
                if (it is CancellationException) throw it
                PlaybackResolution.Unavailable(it.message ?: "YouTube Music 播放失败")
            }
        }
    }

    override suspend fun resolveDownload(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution =
        resolvePlayback(track, quality)

    private suspend fun <T> libraryPage(
        page: Int,
        pageSize: Int,
        browseId: String,
        includeLiked: Boolean = false,
        writableOnly: Boolean = false,
        pin: YouTubeSessionStore.CatalogPin = YouTubeSessionStore.catalogPin(appContext),
        current: () -> Boolean = { true },
        map: (YTItem) -> T?,
    ): MusicPage<T> = withContext(Dispatchers.IO) {
        check(current() && YouTubeSessionStore.current(appContext, pin)) { "YouTube Music 频道已变更" }
        if (!pin.session.isLoggedIn) return@withContext MusicPage(emptyList(), page, pageSize, 0)
        fun select(items: List<YTItem>) = (if (writableOnly) {
            items.filter { it is PlaylistItem && it.isEditable && it.id != LIKED_SONGS_PLAYLIST_ID }
        } else items).filter { map(it) != null }
        val resource = "library:$browseId:$writableOnly:$includeLiked:${pin.revision}"
        val libraryKey = requestKey(resource)
        fun verify() = check(current() && YouTubeSessionStore.current(appContext, pin) && libraryKey == requestKey(resource)) {
            "YouTube Music 频道已变更"
        }
        val result = YouTubeSessionStore.catalog(appContext, pin, current) { channel ->
            catalogPager.page(libraryKey, page, pageSize, first = {
                verify()
                val initial = channel.library(browseId).getOrThrow()
                verify()
                val liked = if (includeLiked && initial.items.none { it.id == LIKED_SONGS_PLAYLIST_ID }) {
                    listOf(PlaylistItem(id = LIKED_SONGS_PLAYLIST_ID, title = "Liked songs", author = null, songCountText = null, thumbnail = null, playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null))
                } else emptyList()
                YouTubeCursorPager.Batch(liked + select(initial.items), initial.continuation)
            }, next = { cursor ->
                verify()
                val more = channel.libraryContinuation(cursor).getOrThrow()
                verify()
                YouTubeCursorPager.Batch(select(more.items), more.continuation)
            })
        }
        verify()
        MusicPage(result.items.mapNotNull(map), page, pageSize, result.total, result.hasMore)
    }

    private suspend fun <T> search(
        query: String,
        page: Int,
        pageSize: Int,
        filter: YouTube.SearchFilter,
        map: (YTItem) -> T?,
    ): MusicPage<T> = withContext(Dispatchers.IO) {
        YouTubeSessionStore.apply(appContext)
        val result = catalogPager.page(requestKey("search:${query.trim()}:$filter"), page, pageSize, first = {
            val initial = YouTube.search(query.trim(), filter).getOrThrow()
            YouTubeCursorPager.Batch(initial.items, initial.continuation)
        }, next = { cursor ->
            val more = YouTube.searchContinuation(cursor).getOrThrow()
            YouTubeCursorPager.Batch(more.items, more.continuation)
        })
        MusicPage(result.items.mapNotNull(map), page, pageSize, result.total, result.hasMore)
    }

    private fun ensureNewPipe() {
        if (newPipeInitialised.get()) return
        synchronized(this) {
            if (newPipeInitialised.get()) return
            NewPipe.init(NewPipeDownloader(httpClient), Localization.DEFAULT)
            newPipeInitialised.set(true)
        }
    }

    private fun AlbumItem.toAlbumSummary() = MusicAlbumSummary(
        id = MusicResourceId(source, browseId),
        title = title,
        artworkUrl = thumbnail,
        artists = artists.orEmpty().map { MusicArtistRef(it.id?.let { id -> MusicResourceId(source, id) }, it.name) },
        releaseDate = year?.toString(),
    )

    private fun ArtistItem.toArtistSummary() = MusicArtistSummary(
        id = MusicResourceId(source, id),
        name = title,
        artworkUrl = thumbnail,
    )

    private fun Artist.toArtistSummary() = MusicArtistSummary(
        id = MusicResourceId(source, id ?: name),
        name = name,
    )

    companion object {
        private const val LIKED_PLAYLISTS_BROWSE_ID = "FEmusic_liked_playlists"
        private const val SAVED_ALBUMS_BROWSE_ID = "FEmusic_liked_albums"
        private const val FOLLOWED_ARTISTS_BROWSE_ID = "FEmusic_library_corpus_track_artists"
        private const val STREAM_URL_TTL_MS = 90 * 60 * 1_000L
    }
}

private class NewPipeDownloader(private val http: okhttp3.OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val builder = okhttp3.Request.Builder()
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            .url(request.url())
            .addHeader("User-Agent", USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        http.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) throw ReCaptchaException("YouTube rate limited", request.url())
            return Response(response.code, response.message, response.headers.toMultimap(), response.body?.string(), response.request.url.toString())
        }
    }

    companion object {
        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36"
    }
}
