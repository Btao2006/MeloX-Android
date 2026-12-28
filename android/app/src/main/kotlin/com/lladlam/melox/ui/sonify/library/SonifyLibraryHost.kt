/*
 * Sonify library navigation host (GPL-3.0), adapted for MeloX.
 *
 * This is the replacement for Sonify's NavHost + LibraryObject route table.
 * It keeps a small in-memory page stack so every Sonify library row opens a
 * Sonify page and Back returns to the Sonify hub, never to the MeloX segmented
 * library UI.
 *
 * Data sources are MeloX-only:
 *   NeteaseLibrarySnapshot / NeteaseLibraryClient / NeteaseCollectionDetailsClient
 *   NeteaseMusicOperationsClient
 *   MusicProvider, PlaylistCapability, AlbumCapability, ArtistCapability,
 *   PlaylistSyncCapability, MeloXUnifiedFavorites
 *   PlaybackCommands
 */
package com.lladlam.melox.ui.sonify.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalContext
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.download.MeloXDownloadStore
import com.lladlam.melox.core.download.MeloXProviderDownloadStore
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.library.NeteaseLibrarySnapshot
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.AlbumCapability
import com.lladlam.melox.core.music.provider.ArtistCapability
import com.lladlam.melox.core.music.provider.MeloXLegacyUiBridge
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MeloXUnifiedFavorites
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.PlaylistSyncCapability
import com.lladlam.melox.core.music.provider.loadAllAlbumTracks
import com.lladlam.melox.core.music.provider.loadAllArtistTracks
import com.lladlam.melox.core.music.provider.loadAllPlaylistTracks
import com.lladlam.melox.core.network.NeteaseCollectionDetailsClient
import com.lladlam.melox.core.network.NeteaseMusicOperationsClient
import com.lladlam.melox.playback.PlaybackCommands
import com.lladlam.melox.ui.animation.meloXPageCornerSpec
import com.lladlam.melox.ui.animation.meloXPageEnter
import com.lladlam.melox.ui.animation.meloXPageExit
import com.lladlam.melox.ui.glass.LocalMeloXIconScale
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.library.MeloXUnifiedAlbumDetailScreen
import com.lladlam.melox.ui.library.MeloXUnifiedPlaylistDetailScreen
import com.lladlam.melox.ui.library.MeloXUnifiedSongListDetailScreen
import com.lladlam.melox.ui.player.MeloXSongActionsOverlay
import com.lladlam.melox.ui.sonify.SonifyLibraryEntry
import com.lladlam.melox.ui.sonify.SonifyLibraryPage
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 展开起始圆角：列表卡封面圆角（歌单行 4dp / 在线歌单行 3.5dp / 专辑格 7dp）—— 取 4dp。 */
private val SonifyCardExpandCorner = 4.dp

/** 详情 hero 封面位图最长等待（ms）：图挂了也不能把页面锁在 0（同弥乐首页的保底口径）。 */
private const val MeloXExpandArtworkWaitMillis = 200L

/** 展开期间基础页下沉：缩小 9% + 起 22dp 圆角 + 下移 10dp（与弥乐首页同一组常量）。 */
private const val SonifyBackgroundSinkScale = 0.09f
private val SonifyBackgroundSinkDrop = 10.dp
private val SonifyBackgroundSinkCorner = 22.dp
private const val SonifyBackgroundSinkCornerSpan = 0.80f

@Composable
internal fun SonifyLibraryHost(
    source: MusicSource?,
    pluginEntries: List<SonifyLibraryEntry>? = null,
    pluginId: com.lladlam.melox.core.music.model.SourceId? = null,
    extraEntries: List<SonifyLibraryEntry> = emptyList(),
    session: NeteaseSessionStore,
    snapshot: NeteaseLibrarySnapshot?,
    providerAlbums: List<MusicAlbumSummary>,
    providerArtists: List<MusicArtistSummary>,
    loading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val detailsClient = remember(appContext) {
        NeteaseCollectionDetailsClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) })
    }
    val libraryClient = remember(appContext) {
        NeteaseLibraryClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) }, context = appContext.applicationContext)
    }
    val operationsClient = remember(appContext) {
        NeteaseMusicOperationsClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) }, context = appContext.applicationContext)
    }
    val provider = remember(source, appContext) {
        if (source == null || source == MusicSource.Netease) null else runCatching {
            MeloXMusicProviders.create(appContext).require(source)
        }.getOrNull()
    }
    val playlistCapability = provider as? PlaylistCapability
    val albumCapability = provider as? AlbumCapability
    val artistCapability = provider as? ArtistCapability
    val playlistSync = provider as? PlaylistSyncCapability

    val stack = remember { mutableStateListOf<SonifyLibraryRoute>(SonifyLibraryRoute.Hub) }
    var navForward by remember { mutableStateOf(true) }

    // ── 2026-12-16：AM（Sonify）外观「点封面 → 详情页」的一镜到底展开 ──────────────
    //   与弥乐外观首页**同一套几何**（`ui/animation/MeloXCardExpand.kt`）：
    //   窗口 = lerp(源卡封面矩形 → 整屏)，封面由整页等比缩放锚定，铺平后直角。
    //   详情页 = 覆盖层（不参与 AnimatedContent 的滑动），底下的列表页**保持组合**、
    //   只做「缩小 + 起圆角 + 下移」的下沉（与首页同一口径，全部是 e 的纯函数）。
    var expandStartBounds by remember { mutableStateOf(Rect.Zero) }
    var expandKey by remember { mutableStateOf<String?>(null) }
    // 2026-12-16：详情页封面滚出可见区时走降级路径（整页缩小 + 交叉淡化），
    // 此刻要把源卡放出来，淡化才有「渐显」。
    var revealSourceCard by remember { mutableStateOf(false) }
    var detailArtworkReady by remember { mutableStateOf(false) }
    var closingDetail by remember { mutableStateOf(false) }

    fun push(route: SonifyLibraryRoute) {
        navForward = true
        stack.add(route)
    }
    /** 列表卡点开详情：记下**这张卡封面**的矩形当展开起点，再入栈。 */
    fun pushCardExpand(route: SonifyLibraryRoute, key: String, bounds: Rect) {
        detailArtworkReady = false
        closingDetail = false
        revealSourceCard = false
        expandKey = key
        expandStartBounds = bounds
        push(route)
    }
    fun pop() {
        if (stack.size <= 1) return
        val top = stack.last()
        if (top.isCardExpandDetail) {
            // 覆盖层详情：先跑收回动画，落定后再真正出栈（见下方 closingDetail 的 effect）。
            // ⚠ 不能立即 removeAt —— 那会让覆盖层瞬间消失、底下露出列表（用户口径「闪一下」）。
            if (!closingDetail) closingDetail = true
            return
        }
        navForward = false
        stack.removeAt(stack.lastIndex)
    }
    BackHandler(enabled = stack.size > 1) { pop() }

    var selectedSong by remember { mutableStateOf<SearchSong?>(null) }
    var selectedQueue by remember { mutableStateOf<List<SearchSong>>(emptyList()) }

    var dailySongs by remember { mutableStateOf<List<SearchSong>>(emptyList()) }
    var dailyLoading by remember { mutableStateOf(false) }
    var dailyError by remember { mutableStateOf<String?>(null) }

    var neteaseAlbums by remember { mutableStateOf<List<com.lladlam.melox.core.network.MeloXAlbumSummary>?>(null) }
    var neteaseAlbumsLoading by remember { mutableStateOf(false) }
    var neteaseAlbumsError by remember { mutableStateOf<String?>(null) }

    var neteaseArtists by remember { mutableStateOf<List<MusicArtistSummary>?>(null) }
    var neteaseArtistsLoading by remember { mutableStateOf(false) }
    var neteaseArtistsError by remember { mutableStateOf<String?>(null) }

    val current = stack.last()
    LaunchedEffect(current) {
        when (current) {
            SonifyLibraryRoute.DailyRecommendations -> {
                if (dailySongs.isNotEmpty() || dailyLoading) return@LaunchedEffect
                dailyLoading = true
                runCatching { libraryClient.dailyRecommendedSongs() }
                    .onSuccess {
                        dailySongs = it
                        dailyError = null
                    }
                    .onFailure { dailyError = it.message ?: "每日推荐加载失败" }
                dailyLoading = false
            }

            SonifyLibraryRoute.CollectedAlbums -> {
                if (source != MusicSource.Netease || neteaseAlbums != null || neteaseAlbumsLoading) return@LaunchedEffect
                neteaseAlbumsLoading = true
                runCatching { detailsClient.savedAlbums() }
                    .onSuccess {
                        neteaseAlbums = it
                        neteaseAlbumsError = null
                    }
                    .onFailure { neteaseAlbumsError = it.message ?: "收藏专辑加载失败" }
                neteaseAlbumsLoading = false
            }

            SonifyLibraryRoute.OnlineArtists -> {
                if (source != MusicSource.Netease || neteaseArtists != null || neteaseArtistsLoading) return@LaunchedEffect
                neteaseArtistsLoading = true
                runCatching { detailsClient.followedArtists() }
                    .onSuccess {
                        neteaseArtists = it
                        neteaseArtistsError = null
                    }
                    .onFailure { neteaseArtistsError = it.message ?: "关注艺人加载失败" }
                neteaseArtistsLoading = false
            }

            else -> Unit
        }
    }

    val likedSongs = snapshot?.likedSongs.orEmpty()
    val downloadStore = remember(appContext) { MeloXDownloadStore.get(appContext) }
    val providerDownloads = remember(appContext) { MeloXProviderDownloadStore.get(appContext) }
    val downloadedSongs = downloadStore.downloads.map { it.song }
    val downloadedPlaylists = downloadStore.downloadedPlaylists
    val activeDownloadCount = downloadStore.activeDownloads.size +
        downloadStore.pausedDownloads.size +
        providerDownloads.activeDownloads.size +
        providerDownloads.downloadErrors.size
    val localAlbums = remember(downloadedSongs) { buildSonifyLocalAlbums(downloadedSongs) }
    val localArtists = remember(downloadedSongs) { buildSonifyLocalArtists(downloadedSongs) }
    val unifiedFavoriteTracks = remember(MeloXUnifiedFavorites.revision, appContext) {
        if (MeloXUnifiedFavorites.enabled(appContext)) {
            MeloXUnifiedFavorites.tracks(appContext).map(MeloXLegacyUiBridge::track)
        } else emptyList()
    }
    val localPlaylistTargets: List<SonifyPlaylistTarget> = remember(downloadedPlaylists) {
        downloadedPlaylists.map { downloaded ->
            SonifyPlaylistTarget(
                summary = NeteasePlaylistSummary(
                    id = downloaded.playlist.id,
                    name = downloaded.playlist.name,
                    coverUrl = downloaded.playlist.artworkUrl,
                    trackCount = downloaded.songs.size,
                    creatorName = "本地下载",
                ),
                providedSongs = downloaded.songs.map { it.song },
            )
        }
    }
    val playlistTargets = remember(snapshot, likedSongs) {
        buildSonifyPlaylistTargets(snapshot, likedSongs)
            .filterNot { it.summary.isMeloXLocal }
    }
    val onlineArtistTargets: List<SonifyArtistTarget> = remember(source, providerArtists, neteaseArtists) {
        if (source == MusicSource.Netease) {
            neteaseArtists.orEmpty().map { artist ->
                SonifyArtistTarget(
                    name = artist.name,
                    artworkUrl = artist.artworkUrl,
                    neteaseArtistId = artist.id.value.toLongOrNull(),
                )
            }
        } else {
            providerArtists.map { it.asSonifyTarget() }
        }
    }
    val collectedAlbumCards: List<SonifyAlbumCard> = remember(source, providerAlbums, neteaseAlbums) {
        if (source == MusicSource.Netease) {
            neteaseAlbums.orEmpty().map { album ->
                SonifyAlbumCard(
                    title = album.name,
                    artistText = album.artistText,
                    artworkUrl = album.artworkUrl,
                    songCount = 0,
                    target = album.asSonifyTarget(),
                )
            }
        } else {
            providerAlbums.map { album ->
                SonifyAlbumCard(
                    title = album.title,
                    artistText = album.artists.joinToString(" / ") { it.name },
                    artworkUrl = album.artworkUrl,
                    songCount = album.trackCount?.toInt() ?: 0,
                    target = album.asSonifyTarget(),
                )
            }
        }
    }

    val pageBackground = MaterialTheme.colorScheme.background
    // 覆盖层详情路由（Playlist / Album）。为 null ⇒ 普通页面栈，行为与改动前一致。
    val detailRoute = current.takeIf { it.isCardExpandDetail }
    // 底下那一页：详情在栈顶时取它的前一项（**保持组合**，展开期间做下沉）。
    val baseRoute = if (detailRoute != null && stack.size >= 2) stack[stack.lastIndex - 1] else current
    // 展开驱动：1 = 已铺满，0 = 还贴在列表卡上。只在 layer / 绘制阶段读 ⇒ 不触发重组。
    val expandProgress = animateFloatAsState(
        targetValue = if (detailRoute != null && !closingDetail && detailArtworkReady) 1f else 0f,
        animationSpec = meloXPageCornerSpec(),
        label = "sonify-card-expand",
    )
    // 保底：hero 封面位图迟迟不来（加载失败 / 没封面 / 回调丢了）也绝不能让页面卡在 0。
    LaunchedEffect(detailRoute) {
        if (detailRoute != null && !detailArtworkReady) {
            delay(MeloXExpandArtworkWaitMillis)
            detailArtworkReady = true
        }
    }
    // 「窗口已经离开源卡」：动画期间把源卡封面藏掉（否则屏幕上两份同样的封面）。
    val expandAway by remember { derivedStateOf { expandProgress.value > 0.001f } }
    LaunchedEffect(expandAway) { if (!expandAway) expandKey = null }
    // 收回动画落定后再出栈：此刻窗口正好落回源卡矩形，切换看不出来。
    LaunchedEffect(closingDetail) {
        if (!closingDetail) return@LaunchedEffect
        withTimeoutOrNull(1_200L) {
            snapshotFlow { expandProgress.value }.first { it <= 0.001f }
        }
        closingDetail = false
        if (stack.size > 1 && stack.last().isCardExpandDetail) {
            navForward = false
            stack.removeAt(stack.lastIndex)
        }
    }
    // 路由 → 页面内容。抽成 lambda 是为了让「基础页」与「覆盖层详情」共用同一份渲染代码。
    val routeContent: @Composable (SonifyLibraryRoute) -> Unit = { route ->
        CompositionLocalProvider(
            LocalMeloXIconScale provides if (route == SonifyLibraryRoute.Hub) 1f else 0.85f,
        ) {
            when (route) {
        SonifyLibraryRoute.Hub -> {
            val localEntries = buildList {
                if (downloadedSongs.isNotEmpty()) add(
                    SonifyLibraryEntry("歌曲", icon = MeloXSymbol.MusicNote) {
                        push(
                            SonifyLibraryRoute.Songs(
                                title = "歌曲",
                                songs = downloadedSongs,
                                emptyText = "还没有下载的歌曲",
                            ),
                        )
                    },
                )
                if (localAlbums.isNotEmpty()) add(
                    SonifyLibraryEntry("专辑", icon = MeloXSymbol.MusicNote) {
                        push(SonifyLibraryRoute.LocalAlbums)
                    },
                )
                if (localArtists.isNotEmpty()) add(
                    SonifyLibraryEntry("艺人", icon = MeloXSymbol.Person) {
                        push(SonifyLibraryRoute.LocalArtists)
                    },
                )
                if (localPlaylistTargets.isNotEmpty()) add(
                    SonifyLibraryEntry("播放列表", icon = MeloXSymbol.List) {
                        push(SonifyLibraryRoute.LocalPlaylists)
                    },
                )
                if (activeDownloadCount > 0) add(
                    SonifyLibraryEntry(
                        label = "下载",
                        subtitle = "$activeDownloadCount 首正在下载",
                        icon = MeloXSymbol.Download,
                    ) {
                        push(SonifyLibraryRoute.DownloadProgress)
                    },
                )
            }
            val meloxEntries = buildList {
                if (unifiedFavoriteTracks.isNotEmpty()) {
                    val summary = MeloXUnifiedFavorites.playlistSummary(appContext)
                    val target = SonifyPlaylistTarget(
                        summary = NeteasePlaylistSummary(
                            id = MeloXUnifiedFavorites.LegacyPlaylistId,
                            name = "我喜欢",
                            coverUrl = summary?.artworkUrl,
                            trackCount = unifiedFavoriteTracks.size,
                            creatorName = "弥乐",
                            providerPlaylist = summary,
                            isMeloXLocal = true,
                        ),
                        providedSongs = unifiedFavoriteTracks,
                    )
                    add(
                        SonifyLibraryEntry(
                            label = "我喜欢",
                            icon = MeloXSymbol.Heart,
                        ) {
                            push(SonifyLibraryRoute.Playlist(target))
                        },
                    )
                }
            }
            val onlineEntries = buildList {
                add(
                    SonifyLibraryEntry("在线艺人", icon = MeloXSymbol.Person) {
                        push(SonifyLibraryRoute.OnlineArtists)
                    },
                )
                add(
                    SonifyLibraryEntry("我的在线歌单", icon = MeloXSymbol.List) {
                        push(SonifyLibraryRoute.OnlinePlaylists)
                    },
                )
                if (source == MusicSource.Netease) {
                    add(
                        SonifyLibraryEntry("每日推荐", icon = MeloXSymbol.Calendar) {
                            push(SonifyLibraryRoute.DailyRecommendations)
                        },
                    )
                }
                add(
                    SonifyLibraryEntry("专辑", icon = MeloXSymbol.MusicNote) {
                        push(SonifyLibraryRoute.CollectedAlbums)
                    },
                )
                // 音乐画廊：MeloX has no dedicated gallery destination. It is
                // deliberately omitted instead of shipping a dead row or
                // falling back to the MeloX library/player scaffold.
            }
            SonifyLibraryPage(
                localEntries = localEntries,
                onlineEntries = pluginEntries ?: onlineEntries,
                pluginId = pluginId,
                showLocal = downloadedSongs.isNotEmpty(),
                meloxEntries = meloxEntries + extraEntries,
                onOpenSettings = onOpenSettings ?: {},
            )
        }

        is SonifyLibraryRoute.Songs -> SonifyNormalMusicPage(
            title = route.title,
            songs = route.songs,
            emptyText = route.emptyText,
            loading = loading && route.songs.isEmpty(),
            error = errorMessage.takeIf { route.songs.isEmpty() },
            onBack = { pop() },
            onPlay = { queue, index ->
                val song = queue.getOrNull(index) ?: return@SonifyNormalMusicPage
                PlaybackCommands.playQueue(context, queue, song.id)
            },
            onMore = { song, queue ->
                selectedSong = song
                selectedQueue = queue
            },
            onRefresh = onRefresh,
            refreshing = loading,
            onRetry = onRefresh,
        )

        SonifyLibraryRoute.DailyRecommendations -> SonifyNormalMusicPage(
            title = "每日推荐",
            songs = dailySongs,
            emptyText = "今日暂无推荐",
            loading = dailyLoading,
            error = dailyError,
            onBack = { pop() },
            onPlay = { queue, index ->
                val song = queue.getOrNull(index) ?: return@SonifyNormalMusicPage
                PlaybackCommands.playQueue(context, queue, song.id)
            },
            onMore = { song, queue ->
                selectedSong = song
                selectedQueue = queue
            },
            onRefresh = {
                scope.launch {
                    dailyLoading = true
                    dailyError = null
                    runCatching { libraryClient.dailyRecommendedSongs() }
                        .onSuccess { dailySongs = it }
                        .onFailure { dailyError = it.message ?: "每日推荐加载失败" }
                    dailyLoading = false
                }
            },
            refreshing = dailyLoading,
            onRetry = {
                dailySongs = emptyList()
                dailyError = null
                scope.launch {
                    dailyLoading = true
                    runCatching { libraryClient.dailyRecommendedSongs() }
                        .onSuccess { dailySongs = it }
                        .onFailure { dailyError = it.message ?: "每日推荐加载失败" }
                    dailyLoading = false
                }
            },
        )

        SonifyLibraryRoute.LocalAlbums -> SonifyLocalAlbumsPage(
            albums = localAlbums,
            onBack = { pop() },
            onOpenAlbum = { push(SonifyLibraryRoute.Album(it)) },
            onOpenAlbumWithBounds = { target, rect ->
                pushCardExpand(SonifyLibraryRoute.Album(target), target.expandKey(), rect)
            },
            sourceArtworkHiddenKey = if (revealSourceCard) null else expandKey,
            onRefresh = onRefresh,
            refreshing = loading,
            loading = loading && snapshot == null,
            error = errorMessage.takeIf { snapshot == null },
        )

        SonifyLibraryRoute.CollectedAlbums -> SonifyCollectedAlbumsPage(
            albums = collectedAlbumCards,
            onBack = { pop() },
            onOpenAlbum = { push(SonifyLibraryRoute.Album(it)) },
            onOpenAlbumWithBounds = { target, rect ->
                pushCardExpand(SonifyLibraryRoute.Album(target), target.expandKey(), rect)
            },
            sourceArtworkHiddenKey = if (revealSourceCard) null else expandKey,
            onRefresh = {
                if (source == MusicSource.Netease) {
                    neteaseAlbums = null
                    neteaseAlbumsError = null
                    scope.launch {
                        neteaseAlbumsLoading = true
                        runCatching { detailsClient.savedAlbums() }
                            .onSuccess { neteaseAlbums = it }
                            .onFailure { neteaseAlbumsError = it.message ?: "收藏专辑加载失败" }
                        neteaseAlbumsLoading = false
                    }
                } else {
                    onRefresh()
                }
            },
            refreshing = if (source == MusicSource.Netease) neteaseAlbumsLoading else loading,
            loading = if (source == MusicSource.Netease) neteaseAlbumsLoading else loading && providerAlbums.isEmpty(),
            error = if (source == MusicSource.Netease) neteaseAlbumsError else errorMessage.takeIf { providerAlbums.isEmpty() },
        )

        is SonifyLibraryRoute.Album -> {
            val target = route.target
            var loadedProviderSongs by remember(target) {
                mutableStateOf<List<SearchSong>?>(target.localSongs.takeIf { it.isNotEmpty() })
            }
            LaunchedEffect(target) {
                if (target.neteaseAlbumId == null && target.localSongs.isEmpty() && loadedProviderSongs == null) {
                    loadSonifyAlbum(
                        target = target,
                        detailsClient = detailsClient,
                        albumCapability = albumCapability,
                    ).onSuccess { loadedProviderSongs = it.songs }
                }
            }
            when {
                target.neteaseAlbumId != null -> MeloXUnifiedAlbumDetailScreen(
                    albumId = target.neteaseAlbumId,
                    onBack = { pop() },
                    cardExpandCorner = SonifyCardExpandCorner,
                    cardExpandProgress = { expandProgress.value },
                    cardExpandStartBounds = expandStartBounds.takeIf { it.width > 0f },
                    onExpandArtworkReady = { detailArtworkReady = true },
                        onExpandFallbackChanged = { revealSourceCard = it },
                )
                else -> {
                    val songs = loadedProviderSongs.orEmpty()
                    MeloXUnifiedSongListDetailScreen(
                        playlist = NeteasePlaylistSummary(
                            id = -target.title.hashCode().toLong().let { if (it == 0L) -1L else it },
                            name = target.title,
                            coverUrl = target.artworkUrl,
                            trackCount = songs.size,
                            creatorName = target.artistText,
                        ),
                        songs = songs,
                        onBack = { pop() },
                        source = target.providerAlbum?.id?.sourceId?.builtIn,
                        cardExpandCorner = SonifyCardExpandCorner,
                        cardExpandProgress = { expandProgress.value },
                        cardExpandStartBounds = expandStartBounds.takeIf { it.width > 0f },
                        onExpandArtworkReady = { detailArtworkReady = true },
                        onExpandFallbackChanged = { revealSourceCard = it },
                    )
                }
            }
        }

        SonifyLibraryRoute.LocalArtists -> SonifyLocalArtistsPage(
            artists = localArtists,
            onBack = { pop() },
            onOpenSongs = { artist ->
                push(
                    SonifyLibraryRoute.Songs(
                        title = artist.name,
                        songs = artist.songs,
                        emptyText = "这位艺人还没有本地歌曲",
                    ),
                )
            },
            onRefresh = onRefresh,
            refreshing = loading,
        )

        SonifyLibraryRoute.OnlineArtists -> SonifyOnlineArtistsPage(
            artists = onlineArtistTargets,
            onBack = { pop() },
            onOpenArtist = { push(SonifyLibraryRoute.Artist(it)) },
            onRefresh = {
                if (source == MusicSource.Netease) {
                    neteaseArtists = null
                    neteaseArtistsError = null
                    scope.launch {
                        neteaseArtistsLoading = true
                        runCatching { detailsClient.followedArtists() }
                            .onSuccess { neteaseArtists = it }
                            .onFailure { neteaseArtistsError = it.message ?: "关注艺人加载失败" }
                        neteaseArtistsLoading = false
                    }
                } else {
                    onRefresh()
                }
            },
            refreshing = if (source == MusicSource.Netease) neteaseArtistsLoading else loading,
            loading = if (source == MusicSource.Netease) neteaseArtistsLoading else loading && providerArtists.isEmpty(),
            error = if (source == MusicSource.Netease) neteaseArtistsError else errorMessage.takeIf { providerArtists.isEmpty() },
        )

        is SonifyLibraryRoute.Artist -> SonifyArtistPage(
            target = route.target,
            onBack = { pop() },
            onPlay = { queue, index ->
                val song = queue.getOrNull(index) ?: return@SonifyArtistPage
                PlaybackCommands.playQueue(context, queue, song.id)
            },
            onMoreSong = { song, queue ->
                selectedSong = song
                selectedQueue = queue
            },
            onOpenAlbum = { album -> push(SonifyLibraryRoute.Album(album.asSonifyTarget())) },
            loadArtist = {
                loadSonifyArtist(
                    target = route.target,
                    detailsClient = detailsClient,
                    artistCapability = artistCapability,
                )
            },
            setFollowed = if (source == MusicSource.Netease && route.target.neteaseArtistId != null) {
                { followed -> runCatching { detailsClient.setArtistFollowed(route.target.neteaseArtistId, followed) } }
            } else {
                null
            },
        )

        SonifyLibraryRoute.DownloadProgress -> SonifyDownloadProgressPage(
            downloads = downloadStore,
            providerDownloads = providerDownloads,
            onBack = { pop() },
        )

        SonifyLibraryRoute.LocalPlaylists -> SonifyPlaylistsPage(
            playlists = localPlaylistTargets,
            onBack = { pop() },
            onOpenPlaylist = { target -> push(SonifyLibraryRoute.Playlist(target)) },
            onOpenPlaylistWithBounds = { target, rect ->
                pushCardExpand(SonifyLibraryRoute.Playlist(target), target.expandKey(), rect)
            },
            sourceArtworkHiddenKey = if (revealSourceCard) null else expandKey,
        )

        SonifyLibraryRoute.Playlists -> SonifyPlaylistsPage(
            playlists = playlistTargets,
            onBack = { pop() },
            onOpenPlaylist = { target -> push(SonifyLibraryRoute.Playlist(target)) },
            onRefresh = onRefresh,
            refreshing = loading,
            loading = loading && snapshot == null,
            error = errorMessage.takeIf { snapshot == null },
            onOpenPlaylistWithBounds = { target, rect ->
                pushCardExpand(SonifyLibraryRoute.Playlist(target), target.expandKey(), rect)
            },
            sourceArtworkHiddenKey = if (revealSourceCard) null else expandKey,
        )

        SonifyLibraryRoute.OnlinePlaylists -> SonifyOnlinePlaylistsPage(
            playlists = playlistTargets,
            onBack = { pop() },
            onOpenPlaylist = { target -> push(SonifyLibraryRoute.Playlist(target)) },
            onOpenPlaylistWithBounds = { target, rect ->
                pushCardExpand(SonifyLibraryRoute.Playlist(target), target.expandKey(), rect)
            },
            sourceArtworkHiddenKey = if (revealSourceCard) null else expandKey,
            onRefresh = onRefresh,
            refreshing = loading,
            loading = loading && snapshot == null,
            error = errorMessage.takeIf { snapshot == null },
            canCreate = source == MusicSource.Netease || playlistSync != null,
            onCreate = when {
                source == MusicSource.Netease -> { name ->
                    runCatching {
                        operationsClient.createPlaylist(name = name, privatePlaylist = false)
                        onRefresh()
                    }
                }

                playlistSync != null -> { name ->
                    runCatching {
                        playlistSync.createPlaylist(name)
                        onRefresh()
                    }
                }

                else -> null
            },
            canDelete = { target ->
                target.summary.id > 0 &&
                    !target.summary.isMeloXLocal &&
                    !target.isLikedSongs &&
                    target.summary.specialType != 5 &&
                    target.summary.id != snapshot?.likedPlaylistId &&
                    (
                        (
                            source == MusicSource.Netease &&
                                (
                                    target.summary.creatorUserId == null ||
                                        target.summary.creatorUserId == session.profile?.userId
                                    )
                            ) ||
                            (playlistSync?.canDeletePlaylists == true &&
                                target.summary.providerPlaylist != null)
                        )
            },
            onDelete = { target ->
                runCatching {
                    if (source == MusicSource.Netease) {
                        val userId = session.profile?.userId
                        val creator = target.summary.creatorUserId
                        if (userId == null || creator == null || creator == userId) {
                            operationsClient.deletePlaylist(target.summary.id)
                        } else {
                            operationsClient.setPlaylistSubscribed(target.summary.id, false)
                        }
                    } else {
                        val summary = target.summary.providerPlaylist
                        val sync = playlistSync
                        if (summary == null || sync == null) error("这个音源不能删除歌单")
                        sync.deletePlaylist(summary)
                    }
                    onRefresh()
                }
            },
        )

        is SonifyLibraryRoute.Playlist -> {
            val provided = route.target.providedSongs
            if (provided != null) {
                MeloXUnifiedSongListDetailScreen(
                    playlist = route.target.summary,
                    songs = provided,
                    onBack = { pop() },
                    source = if (route.target.summary.isMeloXLocal) null else MusicSource.Local,
                    cardExpandCorner = SonifyCardExpandCorner,
                    cardExpandProgress = { expandProgress.value },
                    cardExpandStartBounds = expandStartBounds.takeIf { it.width > 0f },
                    onExpandArtworkReady = { detailArtworkReady = true },
                        onExpandFallbackChanged = { revealSourceCard = it },
                )
            } else {
                MeloXUnifiedPlaylistDetailScreen(
                    playlist = route.target.summary,
                    onBack = { pop() },
                    cardExpandCorner = SonifyCardExpandCorner,
                    cardExpandProgress = { expandProgress.value },
                    cardExpandStartBounds = expandStartBounds.takeIf { it.width > 0f },
                    onExpandArtworkReady = { detailArtworkReady = true },
                        onExpandFallbackChanged = { revealSourceCard = it },
                )
            }
        }

        SonifyLibraryRoute.FavoriteSongs -> SonifyFavoriteSongsPage(
            songs = likedSongs,
            onBack = { pop() },
            onPlay = { queue, index ->
                val song = queue.getOrNull(index) ?: return@SonifyFavoriteSongsPage
                PlaybackCommands.playQueue(context, queue, song.id)
            },
            onMore = { song, queue ->
                selectedSong = song
                selectedQueue = queue
            },
            onRefresh = onRefresh,
            refreshing = loading,
            loading = loading && likedSongs.isEmpty(),
            error = errorMessage.takeIf { likedSongs.isEmpty() },
            onRetry = onRefresh,
        )
                }
        }
    }

    // ── 基础层 + 详情覆盖层（2026-12-16 卡片展开）────────────────────────────
    Box(Modifier.fillMaxSize()) {
        // 基础层：展开期间整层下沉（缩小 + 起圆角 + 下移），四周露出页面底色。
        // ⚠ 只在 layer 阶段读 expandProgress ⇒ 展开全程零重组。
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val e = expandProgress.value
                    val sunk = 1f - SonifyBackgroundSinkScale * e
                    scaleX = sunk
                    scaleY = sunk
                    translationY = SonifyBackgroundSinkDrop.toPx() * e
                    // 🔴 2026-12-16（K20 实测优化）：下沉页的圆角从 `MeloSmoothCornerShape`
                    //   （Lamé 超椭圆**路径**）换成 `RoundedCornerShape`（正圆弧）。
                    //   两者在 22dp 半径下肉眼几乎无差；但路径蒙版每帧要重建一次全屏
                    //   1080×2340 的抗锯齿裁剪，正圆弧走 Skia 的解析快路径。
                    //   实测（K20 release / 毛玻璃档）：RenderThread 29.3 → 25.5ms、
                    //   整帧中位数 60.8 → 30~34ms；而同一页**静止滚动**本来就是 22ms
                    //   ⇒ 这笔裁剪已不是主要成本。
                    //   半径量化到 4px 台阶：同一台阶内 Shape 值相等 ⇒ 不重设 outline。
                    //   ⚠ 必须无条件复位：本 layer 持久，残留的 clip 会让落定后一直带着圆角。
                    val t = (e / SonifyBackgroundSinkCornerSpan).coerceIn(0f, 1f)
                    val cornerPx = SonifyBackgroundSinkCorner.toPx() * (t * t * (3f - 2f * t))
                    val quantized = (cornerPx / 4f).roundToInt() * 4f
                    clip = quantized > 0.5f
                    shape = if (quantized > 0.5f) {
                        RoundedCornerShape(Dp(quantized / density))
                    } else {
                        RectangleShape
                    }
                },
        ) {
            AnimatedContent(
                targetState = baseRoute,
                transitionSpec = {
                    if (navForward) {
                        (meloXPageEnter(veilColor = pageBackground) togetherWith
                            meloXPageExit(toRight = false)).using(null)
                    } else {
                        (meloXPageEnter(fromRight = false, veilColor = pageBackground) togetherWith
                            meloXPageExit(toRight = true)).using(null)
                    }
                },
                label = "SonifyLibraryPage",
            ) { route -> routeContent(route) }
        }
        // 详情覆盖层：窗口裁剪 + 封面锚点等比缩放都在详情页自己的 `graphicsLayer` 里，
        // 这一层只负责盖在基础层之上。
        detailRoute?.let { route ->
            Box(Modifier.fillMaxSize().zIndex(1f)) { routeContent(route) }
        }
    }

    selectedSong?.let { song ->
        MeloXSongActionsOverlay(
            song = song,
            queue = selectedQueue.ifEmpty { listOf(song) },
            visible = true,
            onDismiss = { selectedSong = null },
        )
    }
}

private fun buildSonifyLocalAlbums(songs: List<SearchSong>): List<SonifyLocalAlbum> =
    songs.groupBy { song ->
        song.albumId?.let { "id:$it" } ?: "name:${song.album.ifBlank { "未知专辑" }}"
    }.map { (_, grouped) ->
        val first = grouped.first()
        SonifyLocalAlbum(
            name = first.album.ifBlank { "未知专辑" },
            artistText = first.artists.ifBlank { "未知歌手" },
            artworkUrl = grouped.firstNotNullOfOrNull { it.artworkUrl },
            songs = grouped,
        )
    }.sortedBy { it.name.lowercase() }

private fun buildSonifyLocalArtists(songs: List<SearchSong>): List<SonifyLocalArtist> =
    songs.groupBy { song ->
        song.artists.substringBefore(" / ").ifBlank { "未知歌手" }
    }.map { (name, grouped) ->
        SonifyLocalArtist(
            name = name,
            artworkUrl = grouped.firstNotNullOfOrNull { it.artworkUrl },
            songs = grouped,
            neteaseArtistId = grouped.firstNotNullOfOrNull { it.artistId },
        )
    }.sortedBy { it.name.lowercase() }

private fun buildSonifyPlaylistTargets(
    snapshot: NeteaseLibrarySnapshot?,
    likedSongs: List<SearchSong>,
): List<SonifyPlaylistTarget> {
    if (snapshot == null) return emptyList()
    val existingLiked = snapshot.playlists.firstOrNull { it.id == snapshot.likedPlaylistId }
        ?: snapshot.playlists.firstOrNull { it.specialType == 5 }
    val syntheticLiked = if (
        existingLiked == null &&
        (likedSongs.isNotEmpty() || snapshot.likedPlaylistId != null)
    ) {
        NeteasePlaylistSummary(
            id = snapshot.likedPlaylistId ?: -1L,
            name = "我喜欢的音乐",
            coverUrl = likedSongs.firstNotNullOfOrNull { it.artworkUrl },
            trackCount = likedSongs.size,
            specialType = 5,
            creatorName = "网易云音乐",
        )
    } else {
        null
    }
    val likedSummary = existingLiked ?: syntheticLiked
    val likedTarget = likedSummary?.let { summary ->
        SonifyPlaylistTarget(
            summary = summary.copy(
                trackCount = summary.trackCount.takeIf { it > 0 } ?: likedSongs.size,
            ),
            providedSongs = likedSongs,
            isLikedSongs = true,
        )
    }
    val rest = snapshot.playlists
        .filterNot { likedSummary != null && it.id == likedSummary.id }
        .map { SonifyPlaylistTarget(summary = it) }
    return listOfNotNull(likedTarget) + rest
}

private suspend fun loadSonifyAlbum(
    target: SonifyAlbumTarget,
    detailsClient: NeteaseCollectionDetailsClient,
    albumCapability: AlbumCapability?,
): Result<SonifyAlbumData> = runCatching {
    val neteaseId = target.neteaseAlbumId
    when {
        neteaseId != null -> {
            val detail = detailsClient.albumDetail(neteaseId)
            SonifyAlbumData(
                title = detail.album.name,
                artistText = detail.album.artistText,
                artworkUrl = detail.album.artworkUrl ?: target.artworkUrl,
                description = detail.description,
                songs = detail.songs,
                subscribed = detail.subscribed,
            )
        }

        target.providerAlbum != null -> {
            val capability = albumCapability ?: error("这个音源没有专辑详情能力")
            val detail = capability.loadAllAlbumTracks(target.providerAlbum)
            SonifyAlbumData(
                title = detail.summary.title,
                artistText = detail.summary.artists.joinToString(" / ") { it.name },
                artworkUrl = detail.summary.artworkUrl,
                description = null,
                songs = detail.tracks.map(MeloXLegacyUiBridge::track),
            )
        }

        target.localSongs.isNotEmpty() -> SonifyAlbumData(
            title = target.title,
            artistText = target.artistText,
            artworkUrl = target.artworkUrl,
            description = null,
            songs = target.localSongs,
        )

        else -> error("专辑不可用")
    }
}

private suspend fun loadSonifyPlaylist(
    target: SonifyPlaylistTarget,
    libraryClient: NeteaseLibraryClient,
    playlistCapability: PlaylistCapability?,
    likedSongs: List<SearchSong>,
    context: android.content.Context,
): Result<SonifyPlaylistData> = runCatching {
    if (target.isLikedSongs) {
        return@runCatching SonifyPlaylistData(
            name = target.summary.name,
            artworkUrl =
                target.summary.coverUrl ?: (target.providedSongs ?: likedSongs).firstNotNullOfOrNull { it.artworkUrl },
            description = target.summary.description,
            songs = target.providedSongs ?: likedSongs,
            creatorName = target.summary.creatorName,
        )
    }
    if (target.summary.isMeloXLocal) {
        return@runCatching SonifyPlaylistData(
            name = target.summary.name,
            artworkUrl = target.summary.coverUrl,
            description = target.summary.description,
            songs = MeloXUnifiedFavorites.tracks(context).map(MeloXLegacyUiBridge::track),
            creatorName = target.summary.creatorName,
        )
    }
    val providerPlaylist = target.summary.providerPlaylist
    if (providerPlaylist != null) {
        val capability = playlistCapability ?: error("这个音源没有歌单详情能力")
        val detail = capability.loadAllPlaylistTracks(providerPlaylist)
        return@runCatching SonifyPlaylistData(
            name = detail.summary.title,
            artworkUrl = detail.summary.artworkUrl ?: target.summary.coverUrl,
            description = detail.summary.description ?: target.summary.description,
            songs = detail.tracks.map(MeloXLegacyUiBridge::track),
            creatorName = detail.summary.creatorName,
        )
    }
    if (target.summary.id <= 0L) error("歌单不可用")
    val detail = libraryClient.playlistDetail(target.summary.id)
    SonifyPlaylistData(
        name = detail.summary.name,
        artworkUrl = detail.summary.coverUrl,
        description = detail.summary.description,
        songs = detail.songs,
        creatorName = detail.summary.creatorName,
        subscribed = detail.summary.subscribed,
    )
}

private suspend fun loadSonifyArtist(
    target: SonifyArtistTarget,
    detailsClient: NeteaseCollectionDetailsClient,
    artistCapability: ArtistCapability?,
): Result<SonifyArtistData> = runCatching {
    val neteaseId = target.neteaseArtistId
    if (neteaseId != null) {
        val artist = detailsClient.artistDetail(neteaseId)
        val songs = buildList {
            var offset = 0
            while (offset < 500) {
                val page = detailsClient.artistSongs(neteaseId, 100, offset)
                if (page.isEmpty()) break
                addAll(page)
                if (page.size < 100) break
                offset += page.size
            }
        }
        val allSongs = if (songs.isNotEmpty()) songs else artist.hotSongs
        return@runCatching SonifyArtistData(
            artist = artist,
            allSongs = allSongs,
            canFollow = true,
        )
    }
    val summary = target.providerArtist
    if (summary != null) {
        val capability = artistCapability ?: error("这个音源没有歌手详情能力")
        val detail = capability.loadAllArtistTracks(summary)
        val songs = detail.tracks.map(MeloXLegacyUiBridge::track)
        return@runCatching SonifyArtistData(
            artist = com.lladlam.melox.core.network.MeloXArtistDetail(
                id = summary.id.value.hashCode().toLong(),
                name = detail.summary.name,
                artworkUrl = detail.summary.artworkUrl,
                coverUrl = detail.summary.artworkUrl,
                aliases = emptyList(),
                description = detail.summary.description,
                musicSize = detail.totalTracks?.toInt() ?: songs.size,
                albumSize = detail.summary.albumCount?.toInt() ?: 0,
                mvSize = 0,
                followed = null,
                hotSongs = songs.take(20),
                albums = emptyList(),
            ),
            allSongs = songs,
            canFollow = false,
        )
    }
    error("歌手数据不可用")
}
