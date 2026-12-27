package com.lladlam.melox.ui.discovery

import com.lladlam.melox.ui.state.rememberRetainedPageState
import com.lladlam.melox.ui.glass.MeloXGlassHeaderScrim
import com.lladlam.melox.ui.glass.MeloXNestedPageBus
import com.lladlam.melox.ui.glass.MeloXGlassHeaderScrimBlurExtension
import com.lladlam.melox.ui.glass.meloXScrollEdgeContentFade
import com.lladlam.melox.ui.glass.meloXTopFadeBackdrop
import com.lladlam.melox.ui.glass.rememberMeloXHeaderCollapse
import com.lladlam.melox.ui.glass.rememberMeloXHeaderScrollEdge
import io.github.neoruaa.glasmio.glass.progressiveBlurBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition

import com.lladlam.melox.ui.layout.LocalMeloXListDetail
import com.lladlam.melox.ui.layout.rememberMeloXDetailSelection
import com.lladlam.melox.core.music.provider.loadAllMusicPages

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import org.json.JSONObject
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.lladlam.melox.core.network.thumbnailArtwork
import com.lladlam.melox.core.account.NeteaseAccountProfile
import com.lladlam.melox.R
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.account.rememberNeteaseSessionStore
import com.lladlam.melox.core.library.NeteaseHomeContent
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.MeloXUiMotionRuntime
import com.lladlam.melox.ui.glass.MeloXPinnedListPage
import com.lladlam.melox.core.library.NeteaseLibraryCache
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicAccountSummary
import com.lladlam.melox.core.music.model.MusicHomeFeed
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicRankingSummary
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.PlaylistCatalogCapability
import com.lladlam.melox.core.music.provider.RankingCatalogCapability
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.HomeFeedCapability
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MeloXLegacyUiBridge
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.RankingCapability
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import com.lladlam.melox.core.recommendation.LocalRecommendationStore
import com.lladlam.melox.playback.PlaybackCommands
import com.lladlam.melox.playback.ProviderPlaybackCommands
import com.lladlam.melox.ui.animation.MeloXMotion
import com.lladlam.melox.ui.animation.boundsInRootUnclipped
import com.lladlam.melox.ui.animation.MeloXPageBoundsTransform
import com.lladlam.melox.ui.animation.MeloXPageSpec
import com.lladlam.melox.ui.MeloXInterruptiblePage
import com.lladlam.melox.ui.MeloXSlideShapeCache
import com.lladlam.melox.ui.meloXQuantizedScale
import com.lladlam.melox.ui.animation.cardExpandSpecMillis
import com.lladlam.melox.ui.animation.meloXFallbackReturnSpec
import com.lladlam.melox.ui.animation.meloXReturnCornerSpec
import com.lladlam.melox.ui.animation.meloXPageCornerSpec
import com.lladlam.melox.ui.animation.meloXSettledMillis
import com.lladlam.melox.ui.account.MeloXAccountActivity
import com.lladlam.melox.ui.account.ProviderAccountHomeScreen
import com.lladlam.melox.ui.collection.MeloXCollectionDetailActivity
import com.lladlam.melox.ui.glass.MeloXActionIcon
import com.lladlam.melox.ui.glass.MeloXGlassCard
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.MeloXShapes
import com.lladlam.melox.ui.glass.MeloXSystemColors
import com.lladlam.melox.ui.glass.MeloXTypography
import com.lladlam.melox.ui.glass.meloXContentSurface
import com.lladlam.melox.ui.glass.meloXGlassSurface
import com.lladlam.melox.ui.glass.MeloXIosTopBar
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXSymbolVariant
import com.lladlam.melox.ui.library.MeloXDetailPalette
import com.lladlam.melox.ui.library.MeloXDetailPaletteProvider
import com.lladlam.melox.ui.player.MeloXFlowingLightBackdrop
import com.lladlam.melox.ui.podcast.MeloXPodcastScreen
import com.lladlam.melox.ui.library.MeloXUnifiedPlaylistDetailScreen
import com.lladlam.melox.ui.library.MeloXUnifiedSongListDetailScreen
import com.lladlam.melox.ui.settings.MeloXPageAppearance
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.animation.MeloXFallbackCardFrame
import com.lladlam.melox.ui.animation.meloXFallbackCardFrame
import com.lladlam.melox.ui.sonify.SonifyHomeCardContent
import com.lladlam.melox.ui.sonify.SonifyHomeCollection
import com.lladlam.melox.ui.sonify.SonifyHomePage
import com.lladlam.melox.ui.sonify.SonifyHomePodcast
import com.lladlam.melox.ui.sonify.SonifyHomeRecommendationStore
import com.lladlam.melox.ui.sonify.SonifyHomeSection
import com.lladlam.melox.ui.sonify.toMusicTrack
import com.lladlam.melox.ui.sonify.toSearchSong
import com.lladlam.melox.ui.meloXEdgeOverscrollHaptic
import com.lladlam.melox.ui.meloXPageRecede
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import com.lladlam.melox.ui.layout.rememberMeloXWindowInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collect

private val Accent = Color(0xFFFF3147)
// The keys are also used by the provider and cache. Translate only the visible labels.
private val categoryLabels = linkedMapOf(
    "推荐歌单" to R.string.home_cat_for_you_short,
    "排行榜" to R.string.home_cat_charts,
    "精品歌单" to R.string.home_cat_picks_short,
    "播客" to R.string.home_cat_podcasts,
    "全部" to R.string.home_cat_all,
    "华语" to R.string.home_cat_chinese,
    "欧美" to R.string.home_cat_western,
    "流行" to R.string.home_cat_pop,
    "摇滚" to R.string.home_cat_rock,
    "民谣" to R.string.home_cat_folk,
    "电子" to R.string.home_cat_electronic,
    "轻音乐" to R.string.home_cat_easy,
    "影视原声" to R.string.home_cat_soundtrack,
    "ACG" to R.string.home_cat_acg,
)
private val Categories = categoryLabels.keys.toList()

@Composable
private fun exploreLabel(key: String): String =
    categoryLabels[key]?.let { stringResource(it) } ?: key

// 发现页可折叠头部：上滑时大标题缩小、整体压缩，标签行随头部高度收缩自然上移吸顶。
// 防透出：背景恒为页面底色（不透明），内容滚动进入头部区域时始终被盖住，绝不透出。
// 防抽搐：① 折叠进度直接由网格自身 firstVisibleItemScrollOffset 驱动（与 MeloXPinnedListPage
//        同款，不依赖嵌套滚动连接，杜绝头部与内容错位），越过首屏后强制保持折叠、不回弹；
//        ② 标题字号固定、仅用 graphicsLayer 缩放（绘制期，不触发文字重排版）。
private val ExploreHeaderTopInsetExpanded = 18.dp
private val ExploreHeaderTopInsetCollapsed = 10.dp
private val ExploreTitleBlockExpanded = 62.dp
private val ExploreTitleBlockCollapsed = 38.dp
private val ExploreTitleGapExpanded = 16.dp
private val ExploreTitleGapCollapsed = 8.dp
private val ExploreTabsBlock = 66.dp // 38 按钮 + 上下各 14 的 LazyRow 内边距
private val EXPLORE_HEADER_EXPANDED =
    ExploreHeaderTopInsetExpanded + ExploreTitleBlockExpanded + ExploreTitleGapExpanded + ExploreTabsBlock
private val EXPLORE_HEADER_COLLAPSED =
    ExploreHeaderTopInsetCollapsed + ExploreTitleBlockCollapsed + ExploreTitleGapCollapsed + ExploreTabsBlock
// 折叠行程（滚动距离）：越大折叠越「绵」，与标题/标签的视觉缩放解耦。
private val EXPLORE_COLLAPSE_SCROLL = 120.dp

// 首页/发现页覆盖层过渡的收尾余量：动画时长之外再留一点，等 sharedElement 的
// overlay 层真正收干净，再解锁并放开卡片。给少了会在切换瞬间看到 overlay 残影。
private const val DiscoveryOverlaySettleMillis = 60L

/** Home cards animate/press via navigation and haptics; disable the rectangular ripple. */
private object HomeNoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun hashCode(): Int = 0
    override fun equals(other: Any?): Boolean = other === this
}

internal sealed interface DiscoveryTrack {
    val key: String
    val title: String
    val artist: String
    val artworkUrl: String?

    data class Netease(val song: SearchSong) : DiscoveryTrack {
        override val key: String = "netease:${song.id}"
        override val title: String = song.name
        override val artist: String = song.artists
        override val artworkUrl: String? = song.artworkUrl
    }

    data class Provider(val track: MusicTrack) : DiscoveryTrack {
        override val key: String = "${track.id.sourceId.value}:${track.id.value}"
        override val title: String = track.title
        override val artist: String = track.artistText
        override val artworkUrl: String? = track.artworkUrl
    }
}

internal sealed interface DiscoveryCollection {
    val key: String
    val title: String
    val artworkUrl: String?
    val creatorName: String
    val playCount: Long
    val description: String?

    data class Netease(val playlist: NeteasePlaylistSummary) : DiscoveryCollection {
        override val key: String = "netease-playlist:${playlist.id}"
        override val title: String = playlist.name
        override val artworkUrl: String? = playlist.coverUrl
        override val creatorName: String = playlist.creatorName
        override val playCount: Long = playlist.playCount
        override val description: String? = playlist.description
    }

    data class ProviderPlaylist(val playlist: MusicPlaylistSummary) : DiscoveryCollection {
        override val key: String = "${playlist.id.sourceId.value}-playlist:${playlist.id.value}"
        override val title: String = playlist.title
        override val artworkUrl: String? = playlist.artworkUrl
        override val creatorName: String = playlist.creatorName.orEmpty()
        override val playCount: Long = playlist.playCount ?: 0L
        override val description: String? = playlist.description
    }

    data class ProviderRanking(val ranking: MusicRankingSummary) : DiscoveryCollection {
        override val key: String = "${ranking.id.sourceId.value}-ranking:${ranking.id.value}"
        override val title: String = ranking.title
        override val artworkUrl: String? = ranking.artworkUrl
        override val creatorName: String = ranking.id.sourceId.displayName
        override val playCount: Long = 0L
        override val description: String? = ranking.subtitle
    }
}


/** Serializes only NetEase cards; provider collections are not persisted. */
private fun encodeDiscoveryCollection(collection: DiscoveryCollection?): String? =
    (collection as? DiscoveryCollection.Netease)?.playlist?.let { playlist ->
        JSONObject()
            .put("id", playlist.id)
            .put("name", playlist.name)
            .put("cover", playlist.coverUrl.orEmpty())
            .put("count", playlist.trackCount)
            .put("creator", playlist.creatorName)
            .put("playCount", playlist.playCount)
            .put("description", playlist.description.orEmpty())
            .toString()
    }

private fun decodeDiscoveryCollection(raw: String?): DiscoveryCollection? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val value = JSONObject(raw)
        DiscoveryCollection.Netease(
            NeteasePlaylistSummary(
                id = value.getLong("id"),
                name = value.optString("name", "歌单"),
                coverUrl = value.optString("cover").takeIf(String::isNotBlank),
                trackCount = value.optInt("count"),
                creatorName = value.optString("creator"),
                playCount = value.optLong("playCount"),
                description = value.optString("description").takeIf(String::isNotBlank),
            ),
        )
    }.getOrNull()
}

/** Restores a NetEase playlist card after activity/process recreation. */
private val DiscoveryCollectionSaver: Saver<DiscoveryCollection?, String> = Saver(
    save = { encodeDiscoveryCollection(it) },
    restore = { decodeDiscoveryCollection(it) },
)

private const val LastCollectionKey = "home_last_collection"
private const val LastCollectionAtKey = "home_last_collection_at"
private const val LastCollectionTtlMs = 30L * 60L * 1000L

private fun rememberLastCollection(context: android.content.Context, collection: DiscoveryCollection?) {
    val prefs = context.applicationContext.getSharedPreferences("melox_app_settings", android.content.Context.MODE_PRIVATE)
    val encoded = encodeDiscoveryCollection(collection)
    if (encoded == null) {
        prefs.edit().remove(LastCollectionKey).remove(LastCollectionAtKey).apply()
    } else {
        prefs.edit()
            .putString(LastCollectionKey, encoded)
            .putLong(LastCollectionAtKey, System.currentTimeMillis())
            .apply()
    }
}

private fun restoreLastCollection(context: android.content.Context): DiscoveryCollection? {
    val prefs = context.applicationContext.getSharedPreferences("melox_app_settings", android.content.Context.MODE_PRIVATE)
    val savedAt = prefs.getLong(LastCollectionAtKey, 0L)
    if (savedAt <= 0L || System.currentTimeMillis() - savedAt > LastCollectionTtlMs) {
        prefs.edit().remove(LastCollectionKey).remove(LastCollectionAtKey).apply()
        return null
    }
    return decodeDiscoveryCollection(prefs.getString(LastCollectionKey, null))
}

internal data class HomeAccountUi(
    val name: String,
    val avatarUrl: String?,
    val subtitle: String,
    val onClick: (() -> Unit)? = null,
)

internal sealed interface HomeBlock {
    data object QuickActions : HomeBlock
    data class Collections(
        val title: String,
        val trailing: String,
        val values: List<DiscoveryCollection>,
    ) : HomeBlock
    data class Tracks(
        val title: String,
        val trailing: String,
        val values: List<DiscoveryTrack>,
    ) : HomeBlock
    data class Podcasts(val values: List<com.lladlam.melox.core.library.NeteaseHomePodcast>) : HomeBlock
}

@Composable
fun MeloXHomeScreen(
    source: MusicSource = MusicSource.Netease,
    onOpenTool: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    if (source == MusicSource.Netease) {
        NeteaseHomeDataScreen(onOpenTool, onOpenSettings)
    } else {
        ProviderHomeDataScreen(SourceId.fromBuiltIn(source), onOpenTool, onOpenSettings)
    }
}

@Composable
private fun NeteaseHomeDataScreen(
    onOpenTool: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val onDetailSelected = rememberMeloXDetailSelection()
    val hostContext = LocalContext.current
    val context = LocalContext.current.applicationContext
    val cache = remember(context) { NeteaseLibraryCache(context) }
    val client by remember(context) {
        lazy { NeteaseLibraryClient({ NeteaseSessionStore.readCookie(context) }, context = context.applicationContext) }
    }
    val scope = rememberCoroutineScope()
    val session = rememberNeteaseSessionStore()
    var content by rememberRetainedPageState(session.cookie, MeloXSettingsRuntime.musicArea, MeloXSettingsRuntime.podcastsEnabled) { mutableStateOf<NeteaseHomeContent?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedCollection by rememberSaveable(stateSaver = DiscoveryCollectionSaver) { mutableStateOf(restoreLastCollection(context)) }
    // 内容与可见性分开持有：返回时只把 selectedCollection 置空（让列表卡片重新进入过渡），
    // overlayCollection 保留，退出过渡期间详情仍被组合 → 封面才能一镜到底地 morph 回卡片。
    var overlayCollection by remember { mutableStateOf<DiscoveryCollection?>(null) }
    // Activity/process recreation restores selectedCollection; the transient
    // overlay content must be repopulated or the detail would render nothing.
    LaunchedEffect(selectedCollection) {
        if (selectedCollection != null && overlayCollection == null) {
            overlayCollection = selectedCollection
        }
        rememberLastCollection(context, selectedCollection)
    }
    var songList by rememberSaveable(stateSaver = HomeSongListSaver) { mutableStateOf<HomeSongList?>(null) }
    // 「每日推荐 / 热歌榜 / 私人雷达」歌单页的内容持有物。与 selectedCollection 同理：
    // 可见性看 songList（返回时置空，让底下首页复位），内容另存 overlaySongList、返回时不清。
    // 两边共用一个 state 的话，返回瞬间 content lambda 取到的是 null，AnimatedVisibility
    // 的退场过渡在演一个空壳 ⇒ 观感就是「没有返回动画」。
    var overlaySongList by remember { mutableStateOf<HomeSongList?>(null) }
    LaunchedEffect(songList) {
        if (songList != null && overlaySongList == null) overlaySongList = songList
    }
    var activeAction by remember { mutableStateOf<String?>(null) }
    // Reopening a loaded quick action (daily/ranked/radar) must not depend on a
    // second upstream request: the first request may be rate-limited by NetEase.
    var quickActionCache by rememberRetainedPageState(session.cookie) { mutableStateOf<Map<String, List<SearchSong>>>(emptyMap()) }
    var localRecommendations by rememberRetainedPageState { mutableStateOf(emptyList<com.lladlam.melox.core.recommendation.LocalRecommendationItem>()) }
    var localCandidates by rememberRetainedPageState { mutableStateOf(emptyList<MusicTrack>()) }
    val homeCacheKey = "${session.cookie.hashCode()}_${MeloXSettingsRuntime.musicArea}_${MeloXSettingsRuntime.podcastsEnabled}"

    // A request running during recreation was cancelled; the restored skeleton
    // must not stay "loaded but empty" forever.
    var restoredSongListRetry by remember { mutableStateOf(false) }
    LaunchedEffect(songList) {
        val list = songList ?: return@LaunchedEffect
        if (restoredSongListRetry || list.loading || list.error != null || list.songs.isNotEmpty()) return@LaunchedEffect
        restoredSongListRetry = true
        val action = list.title
        if (action !in HomeSongListActions) return@LaunchedEffect
        songList = list.copy(loading = true)
        scope.launch {
            val songs = runCatching {
                when (action) {
                    "每日推荐" -> client.dailyRecommendedSongs()
                    "热歌榜" -> client.hotSongs()
                    "私人雷达" -> {
                        val uid = session.profile?.userId ?: throw IllegalStateException("请先登录网易云音乐")
                        val radar = client.snapshot(uid).playlists.firstOrNull { it.name.contains("雷达") }
                            ?: throw IllegalStateException("当前账号没有可用的私人雷达")
                        client.playlistDetail(radar.id).songs
                    }
                    else -> emptyList()
                }
            }.getOrElse { emptyList() }
            val current = songList ?: return@launch
            val updated = if (songs.isEmpty()) {
                current.copy(loading = false)
            } else {
                current.copy(loading = false, songs = songs, subtitle = "网易云音乐 · ${songs.size} 首歌曲")
            }
            songList = updated
            overlaySongList = updated
            if (songs.isNotEmpty()) quickActionCache = quickActionCache + (action to songs)
        }
    }

    fun refresh(forceServer: Boolean = false) {
        if (refreshing) return
        scope.launch {
            refreshing = true
            runCatching {
                if (session.isLoggedIn && session.profile == null) session.refreshProfile(force = true)
                withContext(Dispatchers.IO) {
                    client.homeContent(
                        area = MeloXSettingsRuntime.musicArea,
                        userId = session.profile?.userId,
                        podcastsEnabled = MeloXSettingsRuntime.podcastsEnabled,
                        refresh = forceServer,
                    )
                }
            }.onSuccess {
                content = it
                cache.saveHomeContent(homeCacheKey, it)
                error = null
            }.onFailure { error = it.message ?: "首页加载失败" }
            refreshing = false
        }
    }

    LaunchedEffect(homeCacheKey) {
        val localData = withContext(Dispatchers.IO) {
            LocalRecommendationStore.readRecommendations(context) to
                LocalRecommendationStore.readCandidateTracks(context)
        }
        localRecommendations = localData.first
        localCandidates = localData.second
        if (content == null) content = cache.loadHomeContent(homeCacheKey)
        if (session.isLoggedIn) session.refreshProfile()
        if (content == null || NeteaseLibraryCache.beginHomeColdStartRefresh(homeCacheKey, cache.cacheDir)) refresh(false)
    }

    val blocks = content?.let { value ->
        buildList<HomeBlock> {
            if (localRecommendations.isNotEmpty()) {
                val orderedCandidates = localRecommendations.mapNotNull { recommendation ->
                    localCandidates.firstOrNull { candidate ->
                        candidate.title == recommendation.title && candidate.artistText == recommendation.artist
                    }?.let { DiscoveryTrack.Provider(it) }
                }
                if (orderedCandidates.isNotEmpty()) add(HomeBlock.Tracks(stringResource(R.string.home_for_you_melox), stringResource(R.string.home_local_algorithm), orderedCandidates))
            }
            MeloXSettingsRuntime.homeSectionOrder.forEach { section ->
                when (section) {
                    "QuickActions" -> if (MeloXSettingsRuntime.homeQuickActionsEnabled) add(HomeBlock.QuickActions)
                    "Playlists" -> if (MeloXSettingsRuntime.homePlaylistsEnabled && value.playlists.isNotEmpty()) {
                        add(HomeBlock.Collections(stringResource(R.string.home_action_daily), stringResource(R.string.home_pull_to_refresh), value.playlists.map { DiscoveryCollection.Netease(it) }))
                    }
                    "NewSongs" -> if (MeloXSettingsRuntime.homeNewSongsEnabled && value.newSongs.isNotEmpty()) {
                        add(HomeBlock.Tracks(stringResource(R.string.home_for_you), stringResource(R.string.home_new_songs), value.newSongs.map { DiscoveryTrack.Netease(it) }))
                    }
                }
            }
            if (value.recentlyTrending.isNotEmpty()) add(HomeBlock.Tracks(stringResource(R.string.home_recent_trending), stringResource(R.string.home_from_netease_home), value.recentlyTrending.map { DiscoveryTrack.Netease(it) }))
            if (value.tailoredSongs.isNotEmpty()) add(HomeBlock.Tracks(stringResource(R.string.home_based_on_taste), stringResource(R.string.home_personalized), value.tailoredSongs.map { DiscoveryTrack.Netease(it) }))
            if (value.chartPlaylists.isNotEmpty()) add(HomeBlock.Collections(stringResource(R.string.home_action_charts), stringResource(R.string.home_netease_charts), value.chartPlaylists.map { DiscoveryCollection.Netease(it) }))
            if (value.radarPlaylists.isNotEmpty()) add(HomeBlock.Collections(stringResource(R.string.home_action_radar), stringResource(R.string.home_your_radar), value.radarPlaylists.map { DiscoveryCollection.Netease(it) }))
            if (value.personalPlaylists.isNotEmpty()) add(HomeBlock.Collections(stringResource(R.string.home_my_playlists), stringResource(R.string.home_kept_for_you), value.personalPlaylists.map { DiscoveryCollection.Netease(it) }))
            if (value.regionalSongs.isNotEmpty()) add(HomeBlock.Tracks("${MeloXSettingsRuntime.musicArea}最近热门", stringResource(R.string.home_area_picks), value.regionalSongs.map { DiscoveryTrack.Netease(it) }))
            if (value.roamingSongs.isNotEmpty()) add(HomeBlock.Tracks("私人漫游", stringResource(R.string.home_explore_more), value.roamingSongs.map { DiscoveryTrack.Netease(it) }))
            if (value.similarSongs.isNotEmpty()) add(HomeBlock.Tracks("相似歌曲", stringResource(R.string.home_from_now_playing), value.similarSongs.map { DiscoveryTrack.Netease(it) }))
            if (
                value.podcasts.isNotEmpty() &&
                MeloXSettingsRuntime.podcastsEnabled &&
                MeloXSettingsRuntime.podcastsHomePlacement
            ) add(HomeBlock.Podcasts(value.podcasts))
        }
    }

    val account = session.profile?.let { profile ->
        HomeAccountUi(
            name = profile.nickname.takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) } ?: stringResource(R.string.home_netease_user),
            avatarUrl = profile.avatarUrl,
            subtitle = profile.signature
                ?.takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
                ?: stringResource(R.string.home_profile_subtitle),
            onClick = { MeloXAccountActivity.launch(hostContext, profile.userId) },
        )
    }

    SharedTransitionLayout(Modifier.fillMaxSize()) {
        val sharedScope = this

        // 详情页 hero 的封面位图是否已经可以画。**展开动画等它**（见下面 expansionState）：
        // 详情页是点开才组合的，hero 的 AsyncImage 要走一次异步解码；不等就会出现
        // 「点下去先变一块灰、再长出页面」——用户 2026-11-08：「不是从那个地方展开」。
        // 点卡时清零，hero 图就绪（成功/失败）后置 true。
        var detailArtworkReady by remember { mutableStateOf(false) }

        // ── 首页歌单卡「展开成全屏」的唯一驱动源（Apple Music 式，2026-11-08）────────
        // 0 = 还贴在首页上的那张卡；1 = 已经铺满全屏。
        //   · 源卡（CollectionCard）把封面矩形报给 host，详情根自己用 `graphicsLayer`
        //     从这个矩形补间到整屏（不再走 sharedBounds，见详情页里那段注释）；
        //   · 圆角三段（用户 2026-11-08 定）：14dp → 线性放大 → 过半切系统屏幕圆角
        //     → 铺平结束立刻直角。全部在详情页的 layer 阶段算，本 host 不参与。
        // ⚠ 时间规格必须用 meloXPageCornerSpec()：与 boundsTransform **逐字同源**
        //   （同一条 meloXPageMillis() + 同一个私有 MeloXPageEasing）。换 Material 的
        //   FastOutSlowInEasing 会让「圆角抹平」和「边界长大」不同拍，像两条动画。
        // 2026-12-16：详情页**封面已滚出可见区**时走降级路径（整页缩小 + 交叉淡化），
        // 这时要立刻把源卡放出来，否则淡化期间那块是空的、只能等动画结束才 pop。
        // ⚠ 声明必须在 `expansionState` 之前：降级收回要按它切换时长规格（见下）。
        var revealSourceCard by remember { mutableStateOf(false) }
        // ⚠⚠ **保持 State（不要 `by` 展开成 Float）**：详情页的圆角裁剪在 Draw 阶段读它，
        //   一旦在这里读值就会把整个首页 host 拖进「每帧重组」，展开首帧必掉。
        val expansionState = animateFloatAsState(
            // ⚠ 目标是「选中 **且** 详情 hero 的封面已经能画」才置 1。
            //   否则动画会在详情页还在解封面位图时先跑起来 —— 开头几帧窗口里是占位灰块，
            //   看起来就不是「从那张卡展开」。等图就位 ⇒ 第一帧画面 = 源卡本身。
            targetValue = if (selectedCollection != null && detailArtworkReady) 1f else 0f,
            // 2026-12-17「回退，只保留过冲」：展开仍 330ms tween（已验收，别动）；
            //   两条收回（普通 330 / 无封面降级 450）回到 tween 时长，只把曲线换成
            //   「尾段过冲」（[MeloXReturnOvershootEasing]，≈1.5% 的 settle 余韵）——
            //   不要 spring 的时长/手感。
            animationSpec = when {
                selectedCollection != null -> meloXPageCornerSpec()   // 展开：无过冲
                revealSourceCard -> meloXFallbackReturnSpec()          // 降级收回：450 + 过冲
                else -> meloXReturnCornerSpec()                        // 普通收回：330 + 过冲
            },
            label = "home-collection-expansion",
        )
        // 保底：图挂了 / 没有封面 / 回调没来 —— 最多等 [MeloXExpandArtworkWaitMillis] 就照常开始，
        // 绝不把页面锁在 0（那是「点了没反应」，比一次占位灰更糟）。
        LaunchedEffect(selectedCollection) {
            if (selectedCollection != null && !detailArtworkReady) {
                delay(MeloXExpandArtworkWaitMillis)
                detailArtworkReady = true
            }
        }
        // 源卡只给**常量**起始圆角：它在 350ms 内 alpha→0，圆角变化肉眼不可见；
        // 换成逐帧 Dp 会让 LazyColumn 里每张卡都重组，得不偿失。
        // 🔴 2026-12-16：AM（Sonify）外观的首页卡是 150dp 方图 + 7dp 圆角 ⇒ 起始圆角
        //   必须跟着换，否则 e=0 那一帧窗口比卡片「更圆」，读起来是卡片形状跳了一下。
        val homeCardCorner = if (MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify) {
            MeloXSonifyCardCornerDp.dp
        } else {
            MeloXHomeCardCornerDp.dp
        }
        // 点击那一刻被点卡片的**封面矩形**（root 坐标）—— 详情页展开动画的起点。
        // 只在点击时写一次（同帧与 selectedCollection 一起生效），不参与逐帧动画。
        var cardStartBounds by remember { mutableStateOf(Rect.Zero) }
        // 2026-12-17：点击那一刻被点卡片的**整卡矩形**（root 坐标）—— 降级收回时
        // 「源卡接回」飞行归位的终点（落定帧与首页卡逐像素对齐）。
        var cardHomeBounds by remember { mutableStateOf(Rect.Zero) }
        // 宿主根原点 / 尺寸（飞行源卡层定位用；同帧只写一次，不参与逐帧动画）。
        var hostOrigin by remember { mutableStateOf(Offset.Zero) }
        var hostSize by remember { mutableStateOf(IntSize.Zero) }
        // 「展开窗口已经离开源卡」——动画进行中把源卡自己的封面藏掉，否则会同时出现两份同样的
        // 封面（窗口一份、原位一份）。⚠ 用 `derivedStateOf` 收敛成布尔：直接读
        // `expansionState.value` 会把整个首页 host 拖进每帧重组（见上面那行注释）。
        // 门限 0.001：`e = 0` 那帧窗口正好盖在源卡上，此刻切换看不出；收回时最后同样看不出。
        val expandWindowAway by remember {
            derivedStateOf { expansionState.value > 0.001f }
        }
        // 被提起来的那张卡的 key。点击时写入、动画结束清空 —— 不能跟着 `selectedCollection`
        // 走（返回时它立刻为 null，收回途中源卡封面会提前回来 = 两张同图）。
        var expandArtworkKey by remember { mutableStateOf<String?>(null) }
        // 收回到位（progress 回 0）才释放；此刻窗口正好落回源卡矩形，切换看不出来。
        LaunchedEffect(expandWindowAway) {
            if (!expandWindowAway) {
                expandArtworkKey = null
                revealSourceCard = false
            }
        }
        // 2026-12-17（用户：「文字就在原地，参与的只有卡片」）：
        //   · 首页那张卡在动画期间**只隐藏封面**（`artworkHidden`），文字（标题/副标题/播放量）
        //     全程常驻原位、alpha 恒 1 —— 不隐藏、不淡入、不跟随；
        //   · 判据统一：动画在跑（窗口不在原位，`expandWindowAway`）就隐藏首页封面 ——
        //     展开窗口飞离 / 降级收回飞行两条路共用；落定（`expandWindowAway=false`）同一帧恢复。
        val sourceArtworkHiddenKey =
            if (expandWindowAway && expandArtworkKey != null) expandArtworkKey else null

        // 覆盖层内容生命周期：只做「退场跑完再释放 overlayCollection」——
        // 退场期间详情子树仍在组合，封面才有机会一镜到底 morph 回卡片。
        // ⚠ 不再上锁/排队：退出途中再点卡会让 selectedCollection 立刻变非空 ⇒ 本 effect 被
        //   取消重启，内容不被清、直接续上；滑动改向由 MeloXInterruptiblePage 的弹簧接管。
        LaunchedEffect(selectedCollection) {
            if (selectedCollection == null && overlayCollection != null) {
                // 🔴 等收回补间**真的跑完**再释放内容 —— 不要用固定时长去猜（2026-11-09）。
                //   旧写法是 `delay(meloXSettledMillis(PageExitMillis, 60))`：这条 delay 用
                //   协程里的 `MotionDurationScale` 折算，而 Compose 补间走的是动画自己的
                //   scale，两者并不保证同一个值。实测（logcat MXFLASH）delay 到点时补间
                //   还剩 73ms ⇒ 窗口先被摘掉、源卡封面却还藏着 ⇒ 落定后整整 4 帧空白，
                //   用户口径就是「返回时会闪一下」（22fps 录屏 rc3/098~101）。
                //   `expandWindowAway` 是收回进度的派生布尔：它变 false = 窗口已经收敛回
                //   源卡矩形，同一帧源卡封面也恢复（见上面 `sourceArtworkHiddenKey`），
                //   再留一点让重组落定，卸载就一定发生在恢复之后。
                //   ⚠ 必须有超时兜底：任何原因让它停在 true（补间被取消等）都不能把内容锁死。
                withTimeoutOrNull(1_500L) {
                    snapshotFlow { expandWindowAway }.first { !it }
                }
                delay(DiscoveryOverlaySettleMillis)
                overlayCollection = null
            }
        }
        // 歌单页退场跑完再释放内容，理由同 overlayCollection。
        LaunchedEffect(songList) {
            if (songList == null && overlaySongList != null) {
                // songList 走整页 push（MeloXPageSpec，350ms），不是卡片展开那条曲线 ⇒ 保持原时长。
                delay(meloXSettledMillis(MeloXMotion.PageExitMillis, DiscoveryOverlaySettleMillis))
                overlaySongList = null
            }
        }
        // ⚠ **hero push 时旧页也左移让出 1/3**（2026-10-02）：与推入页走同一条弹簧
        //   （[meloXPagePushSpec] / [MeloXPageSpec] 同参数）⇒ 两页严格互补，
        //   观感与「无 hero 的整页推入」完全一致，区别只是多了一个封面 morph。
        //   ⚠ 旧页位移必须走 [meloXPageRecede] 的**布局期** place：共享元素 morph 的 bounds
        //     取自 lookahead 布局坐标，走 graphicsLayer 的话封面不跟随、半路与卡片脱开。
        val homeRecede = remember { Animatable(0f) }
        // ⚠ 2026-11-08：**只有列表页（songList）**才让旧页左移。
        //   歌单卡片现在是「原地长大铺满全屏」（sharedBounds）：旧页若同时左移，
        //   卡片的**源矩形每帧都在变** ⇒ 展开落点一路漂，读成「一边长大一边往左滑」。
        //   卡片展开期间首页必须**完全不动**，展开才是唯一的一条动效。
        //   （2026-10-18 那条「列表页也要左移」的修复保留：songList 仍走老路径。）
        val homeCollectionOpen = songList != null
        LaunchedEffect(homeCollectionOpen) {
            val target = if (homeCollectionOpen) 1f else 0f
            if (homeRecede.value == target) return@LaunchedEffect // 首帧 / 已到位：不重播
            homeRecede.animateTo(target, MeloXPageSpec)
        }
        // ── 背景页下沉：`e = 0` 是首页原样，`e = 1` 是退到后面一层 ────────────────────
        // 卡片封面被「拎起来」铺满全屏的同时，首页整层缩小 + 起圆角 + 下移，四周露出舞台底。
        // 全部是 `e`（= 详情页展开补间）的**纯函数**，见 [MeloXBackgroundSinkScale] 的说明。
        val backdropShape = remember { MeloXSlideShapeCache() }
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    hostOrigin = it.positionInRoot()
                    hostSize = it.size
                },
        ) {
        Box(
        Modifier
            .fillMaxSize()
            .meloXPageRecede { homeRecede.value }
            .graphicsLayer {
                // ⚠ 三条硬约束：
                // ① 只在这里读 `expansionState.value`（layer 阶段）—— 在这里读**不会**触发
                //    重组，写成 `val e = expansionState.value` 放到 composable 体内就会把
                //    整个首页 host 拖进每帧重组（展开首帧必掉）。
                // ② 每个属性**无条件**写：`graphicsLayer` 的 scope 是持久的，上一次展开留下
                //    的 `clip / shape / translationY` 不显式复位就会一直挂着。
                // ③ 形状必须走 [MeloXSlideShapeCache]：`MeloSmoothCornerShape` 没实现
                //    `equals`，每帧 new 一个会让 RenderNode 每帧重建 outline + 重栅格化裁剪。
                val e = expansionState.value
                val sunk = 1f - MeloXBackgroundSinkScale * e
                scaleX = sunk
                scaleY = sunk
                translationY = MeloXBackgroundSinkDrop.toPx() * e
                // 圆角在头 80% 长满（smoothstep 收尾），之后只缩不圆：
                // 中段「1400px 高的页配 4dp 圆角」比首尾都生硬。
                val t = (e / MeloXBackgroundSinkCornerSpan).coerceIn(0f, 1f)
                val cornerPx = MeloXBackgroundSinkCorner.toPx() * (t * t * (3f - 2f * t))
                clip = cornerPx > 0.5f
                if (clip) shape = backdropShape.of(cornerPx, meloXQuantizedScale(sunk))
            },
        ) {
        CompositionLocalProvider(LocalIndication provides HomeNoIndication) {
        MeloXHomeLayout(
            source = MusicSource.Netease,
            account = account,
            blocks = blocks,
            refreshing = refreshing,
            error = error,
            onRefresh = { refresh(true) },
            onOpenSettings = onOpenSettings,
            activeAction = activeAction,
            onQuickAction = quickAction@ { action ->
                when (action) {
                    "听歌识曲" -> {
                        onOpenTool("Recognition")
                        return@quickAction
                    }
                    "私信" -> {
                        onOpenTool("Messages")
                        return@quickAction
                    }
                    "播客" -> {
                        onOpenTool("Podcasts")
                        return@quickAction
                    }
                    "下载" -> {
                        onOpenTool("Downloads")
                        return@quickAction
                    }
                    "云盘" -> {
                        onOpenTool("Cloud")
                        return@quickAction
                    }
                }
                activeAction = action
                // ⚠ 2026-10-17「秒进」：列表类 action（每日推荐 / 热歌榜 / 私人雷达）
                //   **先把页面骨架推上去**，网络请求在页面里跑。原先是等 `client.*`
                //   返回才推页 ⇒ 点下去没反应、要等一次网络往返才进得去（用户报障：
                //   「点击要刷新过一会儿才进去」）。与歌单卡片「点下去即响应」同口径。
                if (action in HomeSongListActions) {
                    val pending = HomeSongList(
                        title = action,
                        subtitle = "网易云音乐",
                        artworkUrl = null,
                        songs = emptyList(),
                        loading = true,
                    )
                    onDetailSelected()
                    songList = pending
                    overlaySongList = pending
                }
                scope.launch {
                    quickActionCache[action]?.takeIf(List<SearchSong>::isNotEmpty)?.let { songs ->
                        if (action in HomeSongListActions) {
                            val list = HomeSongList(
                                title = action,
                                subtitle = "网易云音乐 · ${songs.size} 首歌曲",
                                artworkUrl = songs.firstOrNull()?.artworkUrl,
                                songs = songs,
                            )
                            onDetailSelected()
                            songList = list
                            overlaySongList = list
                        } else {
                            songs.firstOrNull()?.let {
                                PlaybackCommands.playQueue(context, songs, it.id, heartMode = action == "心动模式")
                            }
                        }
                        activeAction = null
                        return@launch
                    }
                    runCatching {
                        when (action) {
                            "每日推荐" -> client.dailyRecommendedSongs()
                            "热歌榜" -> client.hotSongs()
                            "私人漫游" -> client.personalFm(explore = true)
                            "私人雷达" -> {
                                val uid = session.profile?.userId ?: throw IllegalStateException("请先登录网易云音乐")
                                val snapshot = client.snapshot(uid)
                                val radar = snapshot.playlists.firstOrNull { it.name.contains("雷达") }
                                    ?: throw IllegalStateException("当前账号没有可用的私人雷达")
                                client.playlistDetail(radar.id).songs
                            }
                            "相似歌曲" -> PlaybackCommands.currentSongId()?.let { client.similarSongsBlocking(it) }
                                ?: throw IllegalStateException("请先播放一首歌曲")
                            "心动模式" -> {
                                val userId = session.profile?.userId ?: throw IllegalStateException("请先登录网易云音乐")
                                val snapshot = client.snapshot(userId)
                                val seed = snapshot.likedSongs.randomOrNull() ?: throw IllegalStateException("收藏歌曲为空")
                                val playlistId = snapshot.likedPlaylistId ?: throw IllegalStateException("没有找到“我喜欢的音乐”歌单")
                                client.intelligenceModeSongs(seed.id, playlistId)
                            }
                            else -> emptyList()
                        }
                    }.onSuccess { songs ->
                        if (songs.isNotEmpty()) quickActionCache = quickActionCache + (action to songs)
                        if (action in HomeSongListActions) {
                            // 已推入页面但结果是空的：把转圈换成提示，别停在那里。
                            val list = if (songs.isNotEmpty()) {
                                HomeSongList(
                                    title = action,
                                    subtitle = "网易云音乐 · ${songs.size} 首歌曲",
                                    artworkUrl = songs.firstOrNull()?.artworkUrl,
                                    songs = songs,
                                )
                            } else {
                                HomeSongList(
                                    title = action,
                                    subtitle = "网易云音乐",
                                    artworkUrl = null,
                                    songs = emptyList(),
                                    error = "没有可播放的推荐歌曲",
                                )
                            }
                            songList = list
                            overlaySongList = list
                        } else {
                            songs.firstOrNull()?.let {
                                PlaybackCommands.playQueue(context, songs, it.id, heartMode = action == "心动模式")
                            } ?: run { error = "没有可播放的推荐歌曲" }
                        }
                    }.onFailure { err ->
                        val message = err.message ?: "$action 加载失败"
                        if (action in HomeSongListActions) {
                            // 页面已经推上去了 ⇒ 错误显示在页内，不再退回首页弹提示。
                            val failed = HomeSongList(
                                title = action,
                                subtitle = "网易云音乐",
                                artworkUrl = null,
                                songs = emptyList(),
                                error = message,
                            )
                            songList = failed
                            overlaySongList = failed
                        } else {
                            error = message
                        }
                    }
                    activeAction = null
                }
            },
            onCollection = {
                onDetailSelected()
                // 每张卡都要重新等自己的 hero 封面就位（见 detailArtworkReady 的说明）。
                detailArtworkReady = false
                // 立即写入，不排队：退场途中再点卡时由 MeloXInterruptiblePage 的弹簧在途改向
                // （继承当前位移与速度），点下去即响应 —— 这正是「退出后能立刻点击」。
                selectedCollection = it
                overlayCollection = it
                // 记下「是哪张卡的封面被提起来了」。⚠ 不能用 `selectedCollection` 现算：
                // 返回时 `onBack` 会**立刻**把它清空，而收回动画还要跑一段 —— 那一瞬源卡
                // 封面就会重新出现，屏幕上又变成两张同图（实测 frame 173）。
                // 这里只在点击时写、动画结束（progress 回 0）时清，才盖住整段收回。
                expandArtworkKey = it.key
                revealSourceCard = false
                //   与播放页的 tap-open 区分（card-open = 卡片展开，全屏详情无播放器外壳）。
            },
            selectedCollectionKey = selectedCollection?.key,
            sharedTransitionScope = sharedScope,
            cardCorner = homeCardCorner,
            onCardBounds = { _, rect -> cardStartBounds = rect },
            onCardRect = { _, rect -> cardHomeBounds = rect },
            sourceArtworkHiddenKey = sourceArtworkHiddenKey,
            // 2026-12-17：文字常驻、只飞封面 ⇒ 不再整卡隐藏 / 文字淡入（其余参数默认 null）。
        )
        }
        } // Box: 下沉的首页本体
        } // Box: 下沉舞台（舞台底 + 首页本体）
        // 被 hero 推入页盖住的旧页（退让 1/3 屏宽）

        // 首页留在底下。⚠ 打开歌单**不再**「从右侧滑入」：整页位移会与「卡片原地长大」
        // 叠成两条动效。enterSlide=false ⇒ 页面直接以整屏矩形就位，缩放/圆角全部由详情页
        // 自己的 graphicsLayer 按 collectionExpansion 补间（预见式返回手势仍走 progress 通道）。
        HomeOverlayPage(
            shown = selectedCollection != null,
            enterSlide = false,
            // ⚠ 返回同步清空「隐藏集合」：卡片立即可见 ⇒ morph 落点有目标（不破坏一镜到底）。
            //   注意：只清在真实返回时；并行连点（A→B）走 onCollection 累加、不在此清，故旧卡片不闪回。
            onBack = {
                //   与播放页的 tap-close 区分（card-close = 卡片收回，全屏详情无播放器外壳）。
                selectedCollection = null
            },
        ) {
            overlayCollection?.let { collection ->
                DiscoveryCollectionDetail(
                    collection = collection,
                    onBack = {
                        //   （PredictiveBackHandler 的上层 onBack 也会走这里，双保险）。
                        selectedCollection = null
                    },
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = this,
                    artworkSharedKey = discoveryCollectionArtworkSharedKey(collection),
                    cardExpandCorner = homeCardCorner,
                    // 捕获的是 State 本身 ⇒ 详情页在 layer 阶段读到逐帧值，不触发重组。
                    cardExpandProgress = { expansionState.value },
                    cardExpandStartBounds = cardStartBounds.takeIf { it.width > 0f },
                    // hero 封面一能画就放行动画：第一帧画面 = 源卡本身，不会先闪占位灰。
                    onExpandArtworkReady = { detailArtworkReady = true },
                    // 封面滚走 ⇒ 降级路径；立刻放出源卡，交叉淡化才有「渐显」。
                    onExpandFallbackChanged = { revealSourceCard = it },
                )
            }
        }
        HomeOverlayPage(
            shown = songList != null,
            onBack = { songList = null },
        ) {
            // 取 overlaySongList（返回时不清）：退场过渡期间详情仍被组合，那一滑才有东西可画。
            overlaySongList?.let { list ->
                HomeSongListDetail(list = list, onBack = { songList = null })
            }
        }

        // ── 2026-12-17：降级收回的「源卡接回」飞行层 ──────────────────────────
        // 只在「歌单页已上滑到封面滚走 + 按返回」的降级路径出现：
        //   · 首页列表里那张卡从这里起**整张隐藏**（见 sourceCardHidden*），屏幕上看不到
        //     「首页已经摆着一张、再飞回来一张」；
        //   · e 降到 MeloXFallbackCardRevealE 时，源卡贴着收缩窗口顶边出现（放大 1.28×），
        //     跟着窗口继续缩小，之后矩形连续插值回首页原格；
        //   · e = 0 矩形与首页卡精确重合，revealSourceCard 变 false 的同帧把真卡放回来
        //     （飞卡卸载 / 真卡恢复读的是同一个状态 ⇒ 同帧切换零跳变）。
        // 几何全部在 [meloXFallbackCardFrame] 里，逐帧只在 layer 阶段读状态 ⇒ 零重组。
        val flyingActive by remember {
            derivedStateOf { revealSourceCard && selectedCollection == null }
        }
        if (flyingActive) {
            overlayCollection?.let { collection ->
                val density = LocalDensity.current
                val flyingFrame = remember { MeloXFallbackCardFrame() }
                val flyingCardW = with(density) { cardHomeBounds.width.toDp() }
                val flyingCardH = with(density) { cardHomeBounds.height.toDp() }
                Box(Modifier.fillMaxSize().zIndex(2f)) {
                    Box(
                        Modifier
                            .size(flyingCardW, flyingCardH)
                            .graphicsLayer {
                                meloXFallbackCardFrame(
                                    out = flyingFrame,
                                    e = expansionState.value,
                                    start = cardStartBounds,
                                    home = cardHomeBounds,
                                    rootWidth = hostSize.width.toFloat(),
                                )
                                alpha = flyingFrame.alpha
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = flyingFrame.scale
                                scaleY = flyingFrame.scale
                                translationX = flyingFrame.left - hostOrigin.x
                                translationY = flyingFrame.top - hostOrigin.y
                            },
                    ) {
                        if (MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify) {
                            SonifyHomeCardContent(
                                title = collection.title,
                                subtitle = collection.creatorName
                                    .takeIf { it.isNotBlank() }
                                    ?: collection.description.orEmpty(),
                                artworkUrl = collection.artworkUrl,
                                // 2026-12-17：飞行途中只画封面，文字等落定后淡入。
                                textAlphaProvider = { 0f },
                            )
                        } else {
                            CollectionCard(
                                value = collection,
                                modifier = Modifier,
                                onClick = {},
                                cardCorner = homeCardCorner,
                                // 同上：飞行途中不画标题 / 播放量。
                                textAlphaProvider = { 0f },
                            )
                        }
                    }
                }
            }
        }
    }
}

private val HomeSongListActions = setOf("每日推荐", "热歌榜", "私人雷达")

/**
 * 卡片展开时**背景页下沉**的幅度（2026-11-09，用户要求「像 Apple Music / orange 那样」）。
 *
 * 语义是「层级」而不是「位移」：卡片那张封面被拎起来铺满全屏，首页整层退到后面——
 * 缩小 9%、四角起 22dp 圆角、向下让 10dp，四周露出更暗的舞台底。
 *
 * ⚠⚠ 这就是**不在**播放页那条 sink 上的原因（用户 11-09 明确「不要直接套播放页的那个」）：
 *   播放页的 sink 是「整页向下位移 + 迷你栏跟随 + 自己一套弹簧常数 + 首帧竞态兜底」，
 *   它有自己的时间轴（[MeloXPlayerCloseSpringK] 那一族）。卡片展开这边所有几何都由
 *   详情页的 `e = expansionState` 驱动，背景若再挂一条弹簧，两条曲线不可能同拍 ——
 *   观感就是「卡片已经铺平了，首页还在缩」，比不做还糟。
 *   所以这里**全部是 `e` 的纯函数**：无弹簧、无 delay、无自己的状态。
 *
 * 缩小 9% 而不是 iOS 那种 8%：本项目首页卡片本身就贴边（横向列表首卡 246dp 起于 20dp），
 * 缩更多会让第一张卡右半截直接出画，读成「页面被挤小」而不是「页面退后一层」。
 */
private const val MeloXBackgroundSinkScale = 0.09f

/** 背景页下沉的纵向位移。缩小是**居中**的（上下各露一半），再补一点向下 ⇒ 顶边露得多、通读成「沉下去」。 */
private val MeloXBackgroundSinkDrop = 10.dp

/** 背景页下沉后四角的半径。走 `MeloSmoothCornerShape` 同族，与迷你栏 / 播放页外壳曲率一致。 */
private val MeloXBackgroundSinkCorner = 22.dp

/** 圆角生长的进度段：`e` 前 80% 就把圆角长满（smoothstep 收尾），之后只缩不圆 ——
 *  免得中段「大页配小圆角」显得生硬。
 *
 *  ⚠ 0.45 → 0.80（2026-11-09 用户第 5 条诉求）：原 0.45 宽 smoothstep 的速率峰值
 *  （1.5/0.45 ≈ 3.3/s）是前景圆角通道（1.5/0.80 ≈ 1.9/s）的 ~1.8 倍，两层「变圆」
 *  节奏错拍 ⇒ 展开中段背景已定、前景还在长。拉到 0.80 后两通道速率峰同量级，且与
 *  背景页自身「全程线性缩小/下沉」同拍 —— 背景圆角依旧从 `e = 0` 就开始动，没有新顿挫。 */
private const val MeloXBackgroundSinkCornerSpan = 0.80f

@Composable
private fun HomeOverlayPage(
    shown: Boolean,
    onBack: () -> Unit,
    // false = 页面自身不做「从右侧推入」，让位给「卡片展开成全屏」（sharedBounds）。
    // 默认 true，其余调用方（每日推荐 / 热歌榜等）行为不变。
    enterSlide: Boolean = true,
    // 以 receiver 暴露 AnimatedVisibilityScope，让内部详情页能把封面
    // 接到同一个 SharedTransitionLayout 里的列表卡片上（一镜到底）。
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val progress = remember { Animatable(0f) }
    // 手势返回走完后 progress 停在 1（页面已滑出屏外）。下一次进入必须归零，
    // 否则新页面会带着满位移进来、永远停在屏幕右侧外面。
    LaunchedEffect(shown) { if (shown) progress.snapTo(0f) }
    // 详情叠在首页上。普通返回和预见式返回都先关掉它，
    // 滑开时露出底下的首页，而不是灰色底或「再按一次退出」。
    // ⚠ 普通返回键交给 MeloXInterruptiblePage 接管（onBack）：它在「退出途中」也保持启用并
    //   吞掉事件，避免连点穿透把页面连锁关掉。手势路径仍走下面的 PredictiveBackHandler。
    PredictiveBackHandler(enabled = shown) {
        try {
            it.collect { event -> progress.snapTo(event.progress) }
            // 先启动退出过渡：此刻位移仍在手势落点上，封面从这里一镜到底
            // morph 回列表卡片，剩余位移随后收尾。
            // 不能在 onBack() 之后 snapTo(0f)：那会在页面已经在屏外时把位移
            // 瞬间归零，整页闪回屏幕正中再滑出。
            onBack()
            progress.animateTo(1f, tween(160))
        } catch (_: CancellationException) {
            progress.animateTo(0f, tween(160))
        }
    }
    MeloXInterruptiblePage(
        visible = shown,
        retreatProgress = { progress.value },
        onBack = onBack,
        enterSlide = enterSlide,
        modifier = Modifier.fillMaxSize().zIndex(if (shown) 1f else 0f),
    ) {
        content()
    }
}

private data class HomeSongList(
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val songs: List<SearchSong>,
    // ⚠ 内容还在路上（或失败）时只画页面骨架：标题 + 返回栏 + 中间的转圈 / 错误。
    //   与 `MeloXAccountActivity` 的加载态同款写法 —— 背景、状态栏避让、返回键都现成，
    //   这样点「每日推荐 / 热歌榜 / 私人雷达」是**页面先进来**，内容随后填充。
    val loading: Boolean = false,
    val error: String? = null,
)

private fun encodeHomeSongList(list: HomeSongList?): String? {
    if (list == null) return null
    return runCatching {
        JSONObject()
            .put("title", list.title)
            .put("subtitle", list.subtitle)
            .put("artworkUrl", list.artworkUrl.orEmpty())
            .put("loading", list.loading)
            .put("error", list.error.orEmpty())
            .put("songs", org.json.JSONArray().apply {
                list.songs.forEach { song ->
                    put(JSONObject()
                        .put("id", song.id)
                        .put("name", song.name)
                        .put("artists", song.artists)
                        .put("album", song.album)
                        .put("albumId", song.albumId ?: -1L)
                        .put("artistId", song.artistId ?: -1L)
                        .put("artworkUrl", song.artworkUrl.orEmpty())
                        .put("durationMs", song.durationMs))
                }
            })
            .toString()
    }.getOrNull()
}

private fun decodeHomeSongList(raw: String?): HomeSongList? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val value = JSONObject(raw)
        val songs = value.optJSONArray("songs") ?: org.json.JSONArray()
        HomeSongList(
            title = value.optString("title"),
            subtitle = value.optString("subtitle"),
            artworkUrl = value.optString("artworkUrl").takeIf(String::isNotBlank),
            loading = value.optBoolean("loading", false),
            error = value.optString("error").takeIf(String::isNotBlank),
            songs = buildList {
                for (index in 0 until songs.length()) {
                    val song = songs.optJSONObject(index) ?: continue
                    add(SearchSong(
                        id = song.optLong("id"),
                        name = song.optString("name"),
                        artists = song.optString("artists"),
                        album = song.optString("album"),
                        albumId = song.optLong("albumId", -1L).takeIf { it > 0L },
                        artistId = song.optLong("artistId", -1L).takeIf { it > 0L },
                        artworkUrl = song.optString("artworkUrl").takeIf(String::isNotBlank),
                        durationMs = song.optLong("durationMs"),
                    ))
                }
            },
        )
    }.getOrNull()
}

private val HomeSongListSaver: Saver<HomeSongList?, String> = Saver(
    save = { encodeHomeSongList(it) },
    restore = { decodeHomeSongList(it) },
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun HomeSongListDetail(
    list: HomeSongList,
    onBack: () -> Unit,
) {
    // ⚠ 内容还在路上（或失败）时只画页面骨架：标题 + 返回栏 + 中间的转圈 / 错误。
    //   与 `MeloXAccountActivity` 的加载态同款写法 —— 背景、状态栏避让、返回键都现成，
    //   这样点「每日推荐 / 热歌榜 / 私人雷达」是**页面先进来**，内容随后填充。
    if (list.loading || list.error != null) {
        MeloXPinnedListPage(
            title = list.title,
            onNavigateBack = onBack,
            bottomPadding = MeloXBottomContentClearance,
        ) {
            item(key = "home-song-list-state") {
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (list.loading) {
                        CircularProgressIndicator()
                    } else {
                        Text(
                            list.error.orEmpty(),
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
                            fontSize = 15.sp,
                        )
                    }
                }
            }
        }
        return
    }
    val playlist = remember(list.title, list.artworkUrl, list.songs.size) {
        NeteasePlaylistSummary(
            id = -(list.title.hashCode().toLong() and 0x7fff_ffffL) - 1L,
            name = list.title,
            coverUrl = list.artworkUrl,
            trackCount = list.songs.size,
            creatorName = list.subtitle,
        )
    }
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = playlist,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (
                    fadeIn(
                        animationSpec = tween(
                            durationMillis = MeloXMotion.ContentEnterMillis,
                            easing = FastOutSlowInEasing,
                        ),
                    ) togetherWith fadeOut(
                        animationSpec = tween(
                            durationMillis = MeloXMotion.ContentExitMillis,
                            easing = FastOutSlowInEasing,
                        ),
                    )
                ).apply { targetContentZIndex = 2f }
            },
            label = "home-song-list-detail",
        ) { target ->
            AnimatedVisibility(visible = true) {
                MeloXUnifiedSongListDetailScreen(
                    playlist = target,
                    songs = list.songs,
                    onBack = onBack,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this,
                )
            }
        }
    }
}

@Composable
internal fun ProviderHomeDataScreen(
    source: SourceId,
    onOpenTool: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val onDetailSelected = rememberMeloXDetailSelection()
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val registry = remember(source) { MeloXMusicProviders.create(context) }
    val provider = registry[source] ?: return
    val home = provider as? HomeFeedCapability
    val library = (provider as? UserLibraryCapability)?.takeIf { provider.supports(MusicCapability.Library) }
    var feed by rememberRetainedPageState(source) { mutableStateOf<MusicHomeFeed?>(null) }
    var account by rememberRetainedPageState(source) { mutableStateOf<MusicAccountSummary?>(null) }
    var accountCenterOpen by remember(source) { mutableStateOf(false) }
    var refreshing by remember(source) { mutableStateOf(false) }
    var error by remember(source) { mutableStateOf<String?>(null) }
    var selectedCollection by rememberRetainedPageState(source) { mutableStateOf<DiscoveryCollection?>(null) }
    // 内容与可见性分开持有（与网易云首页同款）：返回时只把 selectedCollection 置空，
    // overlayCollection 保留到退场过渡跑完，否则退场期间 content lambda 已取到 null，
    // 那个过渡在演一个空壳 ⇒「没有返回动画」。
    var overlayCollection by remember(source) { mutableStateOf(selectedCollection) }

    // ── 2026-12-17 用户：「能做全做，跟网易云一模一样」────────────────────────
    //   其他音源（QQ / 酷狗 / 汽水…）的首页歌单卡此前**没有**卡片展开：只挂了
    //   sharedElement 飞封面，点开是「整页推入」。这里逐字补齐网易云首页那套
    //   （`NeteaseHomeDataScreen` 588-668 行的 host 状态 + 975-1036 行的飞行卡层）。
    //   ⚠ 一行曲线/时长都不新造：全部复用 `meloXPageCornerSpec` / `meloXReturnCornerSpec` /
    //     `meloXFallbackReturnSpec`，与网易云同源同拍。
    var detailArtworkReady by remember { mutableStateOf(false) }
    // ⚠ 声明必须在 `expansionState` 之前：降级收回要按它切换时长规格。
    var revealSourceCard by remember { mutableStateOf(false) }
    // ⚠⚠ 保持 State（不要 `by` 展开成 Float）：详情页的圆角裁剪在 Draw 阶段读它，
    //   在这里读值会把整个首页 host 拖进每帧重组。
    val expansionState = animateFloatAsState(
        // 选中 **且** hero 封面能画才置 1，否则开头几帧是占位灰块。
        targetValue = if (selectedCollection != null && detailArtworkReady) 1f else 0f,
        animationSpec = when {
            selectedCollection != null -> meloXPageCornerSpec()   // 展开：无过冲
            revealSourceCard -> meloXFallbackReturnSpec()          // 降级收回：450 + 过冲
            else -> meloXReturnCornerSpec()                        // 普通收回：330 + 过冲
        },
        label = "provider-home-collection-expansion",
    )
    // 保底：图挂了 / 回调没来，最多等一个常量就照常开始（绝不把页面锁在 0）。
    LaunchedEffect(selectedCollection) {
        if (selectedCollection != null && !detailArtworkReady) {
            delay(MeloXExpandArtworkWaitMillis)
            detailArtworkReady = true
        }
    }
    // 起始圆角与网易云首页同一口径（AM 14dp / Sonify 7dp），否则 e=0 那帧卡片形状会跳。
    val homeCardCorner = if (MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify) {
        MeloXSonifyCardCornerDp.dp
    } else {
        MeloXHomeCardCornerDp.dp
    }
    // 点击那一刻被点卡片的封面矩形 / 整卡矩形（root 坐标）：展开起点 / 飞行归位终点。
    var cardStartBounds by remember { mutableStateOf(Rect.Zero) }
    var cardHomeBounds by remember { mutableStateOf(Rect.Zero) }
    // 宿主根原点 / 尺寸（飞行源卡层定位用）。
    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    // 「展开窗口已离开源卡」：动画期间藏掉源卡封面，否则屏幕上两份同图。
    //   ⚠ 用 `derivedStateOf` 收敛成布尔：直接读 `expansionState.value` 会每帧重组。
    val expandWindowAway by remember {
        derivedStateOf { expansionState.value > 0.001f }
    }
    // 被提起来的那张卡的 key：点击时写、动画结束（progress 回 0）清。
    //   ⚠ 不能跟着 `selectedCollection` 现算 —— 返回时它立刻为 null，源卡封面会提前回来。
    var expandArtworkKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(expandWindowAway) {
        if (!expandWindowAway) {
            expandArtworkKey = null
            revealSourceCard = false
        }
    }
    val sourceArtworkHiddenKey =
        if (expandWindowAway && expandArtworkKey != null) expandArtworkKey else null
    // 背景页下沉的圆角形状缓存：`MeloSmoothCornerShape` 没实现 `equals`，每帧 new 一个
    // 会让 RenderNode 每帧重建 outline + 重栅格化裁剪（网易云首页同款，见其 721 行）。
    val backdropShape = remember { MeloXSlideShapeCache() }

    fun refresh() {
        if (refreshing || home == null) return
        scope.launch {
            refreshing = true
            runCatching {
                withContext(Dispatchers.IO) {
                    provider.catalogFeed(home, 12, 16, 10)
                }
            }.onSuccess { feedResult ->
                feed = feedResult
                error = null
            }.onFailure { error = it.message ?: "首页加载失败" }
            refreshing = false
        }
    }

    LaunchedEffect(source, library) {
        if (library != null) account = withContext(Dispatchers.IO) { runCatching { library.accountSummary() }.getOrNull() }
    }
    LaunchedEffect(source) { if (feed == null) refresh() }

    // 退场过渡跑完再释放歌单页内容（理由见 overlayCollection）。
    LaunchedEffect(selectedCollection) {
        if (selectedCollection == null && overlayCollection != null) {
            // 🔴 2026-12-17：与网易云首页逐字同款 —— 不再用固定延时去猜时长。
            //   旧写法 `delay(meloXSettledMillis(cardExpandSpecMillis(), …))` 是**猜**：
            //   协程的 MotionDurationScale 与动画自己的 scale 不保证同一个值，实测会早 73ms
            //   ⇒ 窗口先被摘掉、源卡封面还藏着 ⇒ 落定后 4 帧空白（用户报「返回时闪一下」）。
            //   `expandWindowAway` 是收回进度的派生布尔：它变 false = 窗口已收敛回源卡矩形，
            //   同一帧源卡封面也恢复 ⇒ 卸载必然发生在恢复之后。
            //   ⚠ 必须有超时兜底：任何原因让它停在 true 都不能把内容锁死。
            withTimeoutOrNull(1_500L) {
                snapshotFlow { expandWindowAway }.first { !it }
            }
            delay(DiscoveryOverlaySettleMillis)
            overlayCollection = null
        }
    }

    val blocks = feed?.let { value ->
        buildList<HomeBlock> {
            if (provider is PlaylistCapability && value.recommendedPlaylists.isNotEmpty()) {
                add(HomeBlock.Collections(if (source.builtIn == null) "推荐歌单" else stringResource(R.string.home_action_daily), provider.displayName, value.recommendedPlaylists.map { DiscoveryCollection.ProviderPlaylist(it) }))
            }
            if (value.newSongs.isNotEmpty()) {
                add(HomeBlock.Tracks(stringResource(R.string.home_for_you), stringResource(R.string.home_new_songs), value.newSongs.map { DiscoveryTrack.Provider(it) }))
            }
            if (provider is RankingCapability && value.rankings.isNotEmpty()) {
                add(HomeBlock.Collections(stringResource(R.string.home_action_charts), provider.displayName, value.rankings.map { DiscoveryCollection.ProviderRanking(it) }))
            }
        }
    }
    val accountUi = account?.let {
        HomeAccountUi(
            name = it.displayName,
            avatarUrl = it.avatarUrl,
            onClick = { accountCenterOpen = true },
            // Some providers serialize a missing subtitle as the literal string "null".
            // Keep that transport detail out of the UI and show a useful source label.
            subtitle = it.subtitle
                ?.takeUnless { value -> value.isBlank() || value.equals("null", ignoreCase = true) }
                ?: provider.displayName,
        )
    }

    // ⚠ 2026-10-16：与 [NeteaseHomeDataScreen] 对齐。此前 provider（QQ / 酷狗…）首页**没有**
    //   顶层 [SharedTransitionLayout]，也没把作用域透传给卡片与详情 ⇒ 卡片不注册 sharedElement、
    //   详情不注册配对元素 ⇒ 打开歌单 / 排行榜时**一镜到底 morph 完全消失**
    //   （用户报障：「音乐服务选 QQ 时 morph 一镜到底动画消失」）。补齐同一套接线。
    // 用户中心整页让位：内部是 LazyColumn，嵌进首页滚动容器会被量到无限高度。
    if (accountCenterOpen) {
        ProviderAccountHomeScreen(
            sourceId = source,
            onBack = { accountCenterOpen = false },
        )
        return
    }

    SharedTransitionLayout(Modifier.fillMaxSize()) {
        val sharedScope = this
        // ⚠ hero push 时旧页也左移让出 1/3（与网易云首页 / 发现页同款）：与推入页走同一条弹簧
        //   （[MeloXPageSpec]），两页严格互补。旧页位移必须走 [meloXPageRecede]
        //   的**布局期** place：共享元素 morph 的 bounds 取自 lookahead 布局坐标，
        //   走 graphicsLayer 封面不跟随、半路与卡片脱开。
        val homeRecede = remember { Animatable(0f) }
        // 🔴 2026-12-17：与网易云首页同口径 —— **卡片展开期间首页必须完全不动**。
        //   原来这里是 `selectedCollection != null`，会让首页一边左移一边被卡片长大覆盖
        //   ⇒ 源矩形每帧都在变、展开落点一路漂，读成「一边长大一边往左滑」。
        //   网易云那边只对「列表页 songList」左移（见 `NeteaseHomeDataScreen` 的
        //   `homeCollectionOpen = songList != null`）；其他音源首页没有列表页子路由，
        //   所以恒不左移。
        val homeCollectionOpen = false
        LaunchedEffect(homeCollectionOpen) {
            val target = if (homeCollectionOpen) 1f else 0f
            if (homeRecede.value == target) return@LaunchedEffect
            homeRecede.animateTo(target, MeloXPageSpec)
        }
        Box(
            Modifier
                .fillMaxSize()
                // 宿主根原点 / 尺寸：飞行源卡层按它把 root 坐标换算成本层坐标。
                .onGloballyPositioned {
                    hostOrigin = it.positionInRoot()
                    hostSize = it.size
                },
        ) {
        Box(
        Modifier
            .fillMaxSize()
            .meloXPageRecede { homeRecede.value }
            .graphicsLayer {
                // 背景页下沉：与网易云首页逐字同款，全部是 `e` 的**纯函数**（无弹簧、无 delay）。
                // ⚠ 只在 layer 阶段读 `expansionState.value` —— 在 composable 体内读会把
                //   整个 host 拖进每帧重组（展开首帧必掉）。
                // ⚠ 每个属性无条件写：`graphicsLayer` 的 scope 是持久的，不复位会一直挂着。
                val e = expansionState.value
                val sunk = 1f - MeloXBackgroundSinkScale * e
                scaleX = sunk
                scaleY = sunk
                translationY = MeloXBackgroundSinkDrop.toPx() * e
                val t = (e / MeloXBackgroundSinkCornerSpan).coerceIn(0f, 1f)
                val cornerPx = MeloXBackgroundSinkCorner.toPx() * (t * t * (3f - 2f * t))
                clip = cornerPx > 0.5f
                if (clip) shape = backdropShape.of(cornerPx, meloXQuantizedScale(sunk))
            },
        ) {
            MeloXHomeLayout(
                source = source.builtIn,
                sourceId = source,
                sourceName = provider.displayName,
                account = accountUi,
                blocks = blocks,
                refreshing = refreshing,
                error = if (home == null) "${provider.displayName} 暂未提供首页数据" else error,
                onRefresh = ::refresh,
                onOpenSettings = onOpenSettings,
                activeAction = null,
                onQuickAction = { action ->
                    when (action) {
                        "听歌识曲" -> onOpenTool("Recognition")
                        "私信" -> onOpenTool("Messages")
                        "播客" -> onOpenTool("Podcasts")
                        "下载" -> onOpenTool("Downloads")
                        "云盘" -> onOpenTool("Cloud")
                    }
                },
                onCollection = {
                    onDetailSelected()
                    // 每张卡都要重新等自己的 hero 封面就位。
                    detailArtworkReady = false
                    selectedCollection = it
                    overlayCollection = it
                    // 记下「哪张卡的封面被提起来了」：只在点击时写、动画结束才清 ——
                    // 不能用 `selectedCollection` 现算（返回时它立刻为 null ⇒ 源卡封面提前回来）。
                    expandArtworkKey = it.key
                    revealSourceCard = false
                },
                selectedCollectionKey = selectedCollection?.key,
                sharedTransitionScope = sharedScope,
                cardCorner = homeCardCorner,
                onCardBounds = { _, rect -> cardStartBounds = rect },
                onCardRect = { _, rect -> cardHomeBounds = rect },
                sourceArtworkHiddenKey = sourceArtworkHiddenKey,
                // 文字常驻、只飞封面 ⇒ sourceCardHidden* / cardTextAlpha* 保持 null（同网易云）。
            )
        } // Box: 下沉的首页本体
        } // Box: 宿主根（origin/size 测量）
        // 卡片展开：详情页以「原地长大」的窗口几何就位，不再叠加整页左移。
        HomeOverlayPage(
            shown = selectedCollection != null,
            enterSlide = false,
            onBack = { selectedCollection = null },
        ) {
            // 取 overlayCollection（返回时不清），退场过渡期间详情仍被组合。
            overlayCollection?.let { collection ->
                DiscoveryCollectionDetail(
                    collection = collection,
                    onBack = { selectedCollection = null },
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = this,
                    artworkSharedKey = discoveryCollectionArtworkSharedKey(collection),
                    cardExpandCorner = homeCardCorner,
                    // 捕获的是 State 本身 ⇒ 详情页在 layer 阶段读逐帧值，不触发重组。
                    cardExpandProgress = { expansionState.value },
                    cardExpandStartBounds = cardStartBounds.takeIf { it.width > 0f },
                    onExpandArtworkReady = { detailArtworkReady = true },
                    onExpandFallbackChanged = { revealSourceCard = it },
                )
            }
        }
        // ── 降级收回的「源卡接回」飞行层（与网易云首页 975-1036 行逐字同款）─────
        // 只在「歌单页已上滑到封面滚走 + 按返回」时出现：源卡贴着收缩窗口顶边出现、
        // 跟着窗口继续缩小，之后矩形连续插值回首页原格；e = 0 时与真卡精确重合。
        // 几何全部在 [meloXFallbackCardFrame] 里，逐帧只在 layer 阶段读状态 ⇒ 零重组。
        val flyingActive by remember {
            derivedStateOf { revealSourceCard && selectedCollection == null }
        }
        if (flyingActive) {
            overlayCollection?.let { collection ->
                val density = LocalDensity.current
                val flyingFrame = remember { MeloXFallbackCardFrame() }
                val flyingCardW = with(density) { cardHomeBounds.width.toDp() }
                val flyingCardH = with(density) { cardHomeBounds.height.toDp() }
                Box(Modifier.fillMaxSize().zIndex(2f)) {
                    Box(
                        Modifier
                            .size(flyingCardW, flyingCardH)
                            .graphicsLayer {
                                meloXFallbackCardFrame(
                                    out = flyingFrame,
                                    e = expansionState.value,
                                    start = cardStartBounds,
                                    home = cardHomeBounds,
                                    rootWidth = hostSize.width.toFloat(),
                                )
                                alpha = flyingFrame.alpha
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = flyingFrame.scale
                                scaleY = flyingFrame.scale
                                translationX = flyingFrame.left - hostOrigin.x
                                translationY = flyingFrame.top - hostOrigin.y
                            },
                    ) {
                        // 🔴🔴 2026-12-18（用户：「非网易云的 AppleMusic 外观下会出现这种跳动」+ 录屏）：
                        //   飞行卡**必须按外观分支**，与网易云首页（975-1036 行）逐字同款。
                        //   原来这里无条件画 `CollectionCard`（弥乐样式：灰底方盒 + 封面内缩 8dp +
                        //   下方留出标题/播放量区）⇒ AM 外观下飞行途中是一只「灰盒子」，
                        //   而首页真卡是**纯封面无盒子**（`SonifyHomeCardContent`，7dp 圆角、
                        //   无内边距）⇒ 落定那一帧盒子消失、封面从 14dp 圆角跳成 7dp、
                        //   内缩 8dp 的封面又弹回贴边 —— 录屏里读作「卡片突然跳一下」。
                        //   `coverOffsetX/Y` 在 Sonify 下本来就是 0（封面铺满整卡），
                        //   所以只要飞行卡本身也用 Sonify 内容，途中与落点就全程同形。
                        if (MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify) {
                            SonifyHomeCardContent(
                                title = collection.title,
                                subtitle = collection.creatorName
                                    .takeIf { it.isNotBlank() }
                                    ?: collection.description.orEmpty(),
                                artworkUrl = collection.artworkUrl,
                                // 飞行途中只画封面，文字等落定后淡入。
                                textAlphaProvider = { 0f },
                            )
                        } else {
                            CollectionCard(
                                value = collection,
                                modifier = Modifier,
                                onClick = {},
                                cardCorner = homeCardCorner,
                                // 同上：飞行途中不画标题 / 播放量。
                                textAlphaProvider = { 0f },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MeloXHomeLayout(
    source: MusicSource?,
    sourceId: SourceId = SourceId.fromBuiltIn(requireNotNull(source)),
    sourceName: String = sourceId.displayName,
    account: HomeAccountUi?,
    blocks: List<HomeBlock>?,
    refreshing: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    activeAction: String?,
    onQuickAction: (String) -> Unit,
    onCollection: (DiscoveryCollection) -> Unit,
    // 当前打开的 collection key。被打开的那张卡片必须「退出」，否则
    // sharedElement 没有 enter/exit 可配对，封面不会 morph（官方范式）。
    selectedCollectionKey: String? = null,
    // 由 host 顶层 SharedTransitionLayout 传入；为空时卡片不做共享元素。
    sharedTransitionScope: SharedTransitionScope? = null,
    // 卡片展开的**起始圆角**（常量 14dp）。源卡在 350ms 内 alpha→0，逐帧圆角看不见，
    // 所以这里给常量（换来 host 零重组）；逐帧圆角只在详情页的 layer 阶段按
    // `cardExpandProgress` 计算。
    cardCorner: Dp? = null,
    // 点击那一刻把「这张卡封面的屏幕矩形」报给 host，详情页用它当展开起点。
    onCardBounds: ((DiscoveryCollection, Rect) -> Unit)? = null,
    // 2026-12-17：点击那一刻把「这张卡**整卡**的屏幕矩形」报给 host ——
    // 降级收回（封面滚走按返回）时源卡飞行归位的终点（落定帧与首页卡逐像素对齐）。
    onCardRect: ((DiscoveryCollection, Rect) -> Unit)? = null,
    // 展开/收回动画期间要**藏掉封面的那张卡**（= 正在展开的那张）。
    // 见 `CollectionCard(artworkHidden)` 的说明：窗口已经飞离原位，源卡若还画着同一张图，
    // 屏幕上就会同时出现两份一模一样的封面。
    sourceArtworkHiddenKey: String? = null,
    // 2026-12-17 降级收回：正在「飞回首页」的源卡 key + **整张卡隐藏**判据
    // （不只是封面；layer 阶段读，不逐帧重组）。见 host `sourceCardHiddenProvider`。
    sourceCardHiddenKey: String? = null,
    sourceCardHidden: (() -> Boolean)? = null,
    // 2026-12-17：降级收回飞行期间文字不画、落定后淡入的那张卡的 key + alpha 提供器
    // （layer 阶段读 ⇒ 淡入不重组）。
    cardTextAlphaKey: String? = null,
    cardTextAlphaProvider: (() -> Float)? = null,
    // 上游 0.7.5：sonify 头部「设置」入口。
    onOpenSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val sonifyAppearance = MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify
    if (sonifyAppearance) {
        val homeBlocks = blocks.orEmpty()
        val registry = remember(context) { MeloXMusicProviders.create(context) }
        var localLibraryTracks by remember(registry) { mutableStateOf(emptyList<com.lladlam.melox.core.music.model.MusicTrack>()) }
        LaunchedEffect(registry) {
            localLibraryTracks = withContext(Dispatchers.IO) { localHomeTracks(registry) }
        }
        // Sonify's Home card shuffles the available library. In MeloX the
        // available library is the active source's Home tracks plus any local
        // tracks, so the card works for NetEase/QQ/KuGou/YouTube too.
        val sourceHomeTracks = remember(homeBlocks) {
            homeBlocks.filterIsInstance<HomeBlock.Tracks>()
                .flatMap { block -> block.values.mapNotNull { it.toMusicTrack() } }
        }
        val recommendationCandidates = remember(sourceHomeTracks, localLibraryTracks) {
            (sourceHomeTracks + localLibraryTracks).distinctBy { it.id }
        }
        LaunchedEffect(sourceId, recommendationCandidates) {
            if (blocks != null && recommendationCandidates.isNotEmpty()) {
                if (source != null) SonifyHomeRecommendationStore.ensure(source.name, recommendationCandidates)
            }
        }
        val recommendedTracks = if (source == null) sourceHomeTracks else SonifyHomeRecommendationStore.tracks
        val sections = buildList {
            if (recommendedTracks.isNotEmpty()) {
                val queue = recommendedTracks.map { DiscoveryTrack.Provider(it) }
                add(
                    SonifyHomeSection.Recommend(
                        title = "为你推荐",
                        subtitle = "来自${sourceName}",
                        tracks = recommendedTracks,
                        onPlay = { clicked, _ ->
                            queue.firstOrNull { it.track.id == clicked.id }?.let { selected ->
                                playDiscoveryQueue(context, queue, selected)
                            }
                        },
                    ),
                )
            }
            homeBlocks.forEach { block ->
                when (block) {
                    is HomeBlock.Tracks -> if (block.values.isNotEmpty()) {
                        add(
                            SonifyHomeSection.Songs(
                                title = block.title,
                                songs = block.values.map { it.toSearchSong() },
                                onPlay = { index ->
                                    block.values.getOrNull(index)?.let { track ->
                                        playDiscoveryQueue(context, block.values, track)
                                    }
                                },
                            ),
                        )
                    }

                    is HomeBlock.Collections -> if (block.values.isNotEmpty()) {
                        add(
                            SonifyHomeSection.Collections(
                                title = block.title,
                                items = block.values.map { collection ->
                                    SonifyHomeCollection(
                                        key = collection.key,
                                        title = collection.title,
                                        subtitle = collection.creatorName
                                            .takeIf { it.isNotBlank() }
                                            ?: collection.description.orEmpty(),
                                        artworkUrl = collection.artworkUrl,
                                        // 2026-12-16：AM 外观也走「点封面 → 卡片展开铺满」
                                        // —— 卡片把封面/整卡矩形报给 host，详情页拿它当展开起点、
                                        // 降级收回时拿整卡矩形当源卡归位终点。
                                        onClick = { artworkBounds, cardBounds ->
                                            onCardBounds?.invoke(collection, artworkBounds)
                                            onCardRect?.invoke(collection, cardBounds)
                                            onCollection(collection)
                                        },
                                    )
                                },
                            ),
                        )
                    }

                    is HomeBlock.Podcasts -> if (block.values.isNotEmpty()) {
                        add(
                            SonifyHomeSection.Podcasts(
                                title = "播客",
                                items = block.values.map { podcast ->
                                    SonifyHomePodcast(
                                        key = "podcast-${podcast.programId ?: podcast.id}",
                                        title = podcast.name,
                                        artworkUrl = podcast.artworkUrl,
                                        onClick = {
                                            podcast.programId?.let {
                                                MeloXCollectionDetailActivity.launchPodcastProgram(context, it)
                                            } ?: MeloXCollectionDetailActivity.launchPodcast(context, podcast.id)
                                        },
                                    )
                                },
                            ),
                        )
                    }

                    HomeBlock.QuickActions -> Unit
                }
            }
        }
        SonifyHomePage(
            sections = sections,
            statusContent = if (source == null) ({
                com.lladlam.melox.ui.plugin.PluginUiEntries(com.lladlam.melox.core.plugin.PluginUiSlot.Home, owner = sourceId, groupedRows = true)
                if (sections.isEmpty()) Text(if (refreshing) "加载中…" else (error ?: "暂无推荐") + " · 点击重试",
                    Modifier.clickable { onRefresh() }.padding(20.dp))
            }) else null,
            refreshing = refreshing,
            onRefresh = onRefresh,
            accountContent = { account?.let { HomeAccountButton(it) } },
            // 2026-12-16：与弥乐外观首页同一套展开动画 —— 正在展开的那张卡不画封面。
            sourceArtworkHiddenKey = sourceArtworkHiddenKey,
            // 2026-12-17：降级收回的源卡接回 —— 飞行期间整张隐藏首页里那张卡；
            // 文字另外走 alpha 通道：飞行不画、落定淡入。
            sourceCardHiddenKey = sourceCardHiddenKey,
            sourceCardHidden = sourceCardHidden,
            cardTextAlphaKey = cardTextAlphaKey,
            cardTextAlphaProvider = cardTextAlphaProvider,
        )
        return
    }
    val exploreListState = rememberLazyListState()
    // ⚠ 2026-09-29：状态栏避让从「容器 `statusBarsPadding()`」改成「滚动容器的顶部
    //   contentPadding」。原来 padding 打在 LazyColumn 的 modifier 上 ⇒ 列表视口
    //   被压到状态栏下缘(41dp)，滚动时内容在 y=41dp 处被裁掉、**永远进不了状态栏/挖孔区域**。
    //   改成 contentPadding 后：静止态首项位置不变（18+41），滚动时内容从状态栏底下穿出。
    val statusBarTop = rememberMeloXStableStatusBarHeight()
    // 🔴 2026-11-15（渐进模糊折叠版）：大标题→小标题断点弹簧 + 顶部渐进模糊玻璃。
    //  `collapseProgress` 弹簧驱动标题折叠（0/1，滚动中零重组）；`scrollEdgeProgress`
    //  连续 0..1 驱动玻璃模糊强度（绘制期）。两套并行，互不干扰。
    val headerCollapse = rememberMeloXHeaderCollapse(exploreListState)
    val headerEdge = rememberMeloXHeaderScrollEdge(exploreListState)
    // 页面自建 glasmio 录制层：scrim 玻璃采样**页面自身**（不含 scrim/标题栏），
    // 避免采样宿主整树时把玻璃自己录进去（自反馈叠影）。
    val headerBackdrop = rememberGlasmioLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
    Box(
        Modifier
            .fillMaxSize()
            .glasmioLayerBackdrop(headerBackdrop)
            .glasmioTrackBackdropPosition(headerBackdrop),
    ) {
    // 🔴 2026-11-16（用户：「渐变模糊要真模糊，不是漏东西的白纱」）：
    //   对齐官方 GlasmioPageBody —— 不透明底色必须是录制层的**直接子层**，
    //   采样源才有实底（否则 fade 淡化到 25% 的内容叠透明背景 ⇒ 模糊出白纱漏底）。
    //   普通 background（非 backdrop modifier），不在录制链上 ⇒ 不成环。
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    // 🔴🔥 2026-11-15 晚四轮（用户：「禁止头疼砍头」+ libhwui 渲染树环根因）：
    //   前景内容渐隐按官方 GlasmioPageBody 结构放录制层**内部**（录制链上只挂
    //   layerBackdrop+track，fade 的 Offscreen 离屏层不能与录制节点同链 ——
    //   否则互为引用 ⇒ computeTransformImpl 无限递归栈溢出，音乐库闪退实锤）。
    Box(
        Modifier
            .fillMaxSize()
            .meloXScrollEdgeContentFade(headerEdge, statusBarTop),
    ) {
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        if (blocks == null) {
            EmptyOrLoading(refreshing, error, onRefresh)
        } else {
            LazyColumn(
                state = exploreListState,
                // 触顶/触底橡胶回弹触感。
                modifier = Modifier
                    .fillMaxSize()
                    .meloXEdgeOverscrollHaptic(exploreListState),
                contentPadding = PaddingValues(
                    // 🔴 2026-12-13（用户：「横屏模式…是上移页面，跳到中间的小标题」）：
                    //   横屏关分屏时大标题不画，页面整体上移到顶部 tab 胶囊栏下沿
                    //   （`meloXRootPageTopInset` 内部判横屏；竖屏仍 18dp / sonify 10dp 不变）。
                    top = com.lladlam.melox.ui.glass.meloXRootPageTopInset(statusBarTop) -
                        if (sonifyAppearance) 8.dp else 0.dp,
                    bottom = 146.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(if (sonifyAppearance) 26.dp else 22.dp),
            ) {
                item {
                    // 🔴 2026-12-13：横屏关分屏 ⇒ 大标题整块不画（含 sonify 的 40sp 问候语），
                    //   页面内容直接接到顶部 tab 胶囊栏下面。
                    if (com.lladlam.melox.ui.glass.meloXLandscapeHidesRootTitle()) return@item
                    val greeting = rememberHomeGreeting()
                    if (sonifyAppearance) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = greeting,
                                fontSize = 40.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-1.2).sp,
                            )
                            Spacer(Modifier.weight(1f))
                            account?.let { HomeAccountButton(it) }
                        }
                    } else {
                        MeloXIosTopBar(
                            title = greeting,
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            actions = {
                                account?.let { HomeAccountButton(it) }
                            },
                            // 折叠进度：上滑时大标题缩小滚走（与顶栏小标题淡入互补）。
                            // 🔴 2026-11-15：`collapseProgress` 是断点弹簧（滚动期间恒 0/1），
                            //   四页统一的渐进模糊头部结构。
                            collapseProgress = headerCollapse,
                        )
                    }
                }
                blocks.forEach { block ->
                    when (block) {
                        HomeBlock.QuickActions -> item { source?.let { HomeQuickActions(it, activeAction, onQuickAction) } }
                        is HomeBlock.Collections -> {
                            item { SectionTitle(block.title, block.trailing, Modifier.padding(horizontal = if (sonifyAppearance) 24.dp else 20.dp), large = sonifyAppearance) }
                            item {
                                CollectionRow(
                                    values = block.values,
                                    onSelect = onCollection,
                                    selectedCollectionKey = selectedCollectionKey,
                                    sharedTransitionScope = sharedTransitionScope,
                                    cardCorner = cardCorner,
                                    onCardBounds = onCardBounds,
                                    sourceArtworkHiddenKey = sourceArtworkHiddenKey,
                                    onCardRect = onCardRect,
                                    sourceCardHiddenKey = sourceCardHiddenKey,
                                    sourceCardHidden = sourceCardHidden,
                                    cardTextAlphaKey = cardTextAlphaKey,
                                    cardTextAlphaProvider = cardTextAlphaProvider,
                                    large = sonifyAppearance,
                                )
                            }
                        }
                        is HomeBlock.Tracks -> {
                            item { SectionTitle(block.title, block.trailing, Modifier.padding(horizontal = if (sonifyAppearance) 24.dp else 20.dp), large = sonifyAppearance) }
                            item { ThreeLineSongCarousel(block.values) { track -> playDiscoveryQueue(context, block.values, track) } }
                        }
                        is HomeBlock.Podcasts -> item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(block.values, key = { "podcast-${it.programId ?: it.id}" }) { podcast ->
                                    Column(
                                        Modifier.width(150.dp)
                                            .clickable {
                                                podcast.programId?.let { MeloXCollectionDetailActivity.launchPodcastProgram(context, it) }
                                                    ?: MeloXCollectionDetailActivity.launchPodcast(context, podcast.id)
                                            },
                                    ) {
                                        AsyncImage(
                                            thumbnailArtwork(podcast.artworkUrl),
                                            null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(150.dp).clip(RoundedCornerShape(14.dp)),
                                        )
                                        Text(
                                            podcast.name,
                                            Modifier.padding(top = 6.dp),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (blocks.isEmpty() && error == null) {
                    item { Text("${sourceName} 当前没有返回可展示内容", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onBackground.copy(alpha = .5f)) }
                }
                error?.let { message -> item { Text(message, Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error, fontSize = 13.sp) } }
            }
        }
    }
    } // 前景渐隐内部层 Box 闭合（官方结构）
    } // 页面录制层 Box 闭合（防自反馈）
        // 🔴 2026-11-15（渐进模糊折叠版）：悬浮顶栏（玻璃 scrim + 折叠小标题）。
        //  高度 = statusBar + 62dp 工具栏 + 34dp 模糊延伸；title 与列表首项大标题同名，
        //  actions 沿用原首页账号按钮（收进 scrim 后仍可点）。
        MeloXGlassHeaderScrim(
            title = stringResource(R.string.tab_home),
            backdrop = headerBackdrop,
            collapseProgress = headerCollapse,
            blurProgress = headerEdge,
            modifier = Modifier.align(Alignment.TopCenter),
            actions = {
                account?.let { HomeAccountButton(it) }
            },
        )
    }
}

@Composable
private fun HomeAccountButton(account: HomeAccountUi) {
    val accountDescription = stringResource(R.string.accessibility_account)
    Box(
        modifier = Modifier
            .size(42.dp)
            .meloXGlassSurface(
                shape = CircleShape,
                tint = MeloXSystemColors.Red.copy(alpha = 0.12f),
                surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.18f),
            )
            .semantics {
                contentDescription = accountDescription
                role = Role.Button
            }
            .clickable(enabled = account.onClick != null, onClick = { account.onClick?.invoke() }),
        contentAlignment = Alignment.Center,
    ) {
        if (account.avatarUrl.isNullOrBlank()) {
            MeloXSymbolIcon(
                MeloXSymbol.Person,
                Modifier.size(25.dp),
                MeloXSystemColors.Red,
                MeloXSymbolVariant.Fill,
            )
        } else {
            AsyncImage(
                account.avatarUrl,
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        }
    }
}

private data class HomeQuickAction(
    val key: String,
    val title: String,
    val eyebrow: String,
    val subtitle: String,
    val symbol: MeloXSymbol,
    val colors: List<Color>,
)

@Composable
internal fun HomeQuickActions(source: MusicSource, active: String?, perform: (String) -> Unit) {
    val actions = buildList {
        if (source == MusicSource.Netease) {
            add(HomeQuickAction("每日推荐", stringResource(R.string.home_action_daily), stringResource(R.string.home_eyebrow_daily), stringResource(R.string.home_subtitle_daily), MeloXSymbol.Calendar, listOf(Color(0xFFFF5B8A), Color(0xFFFF3147))))
            add(HomeQuickAction("热歌榜", stringResource(R.string.home_action_hot), stringResource(R.string.home_eyebrow_hot), stringResource(R.string.home_subtitle_hot), MeloXSymbol.Flame, listOf(Color(0xFFFFA14A), Color(0xFFFF5A36))))
            add(HomeQuickAction("心动模式", stringResource(R.string.home_action_heart), stringResource(R.string.home_eyebrow_heart), stringResource(R.string.home_subtitle_heart), MeloXSymbol.HeartPulse, listOf(Color(0xFFFF6EAC), Color(0xFF9B5DE5))))
            add(HomeQuickAction("私人雷达", stringResource(R.string.home_action_radar), stringResource(R.string.home_eyebrow_radar), stringResource(R.string.home_subtitle_radar), MeloXSymbol.RadioWaves, listOf(Color(0xFF6B7BFF), Color(0xFF8C52FF))))
            add(HomeQuickAction("私人漫游", stringResource(R.string.home_action_roam), stringResource(R.string.home_eyebrow_roam), stringResource(R.string.home_subtitle_roam), MeloXSymbol.Walk, listOf(Color(0xFF26C6DA), Color(0xFF4285F4))))
            add(HomeQuickAction("相似歌曲", stringResource(R.string.home_action_similar), stringResource(R.string.home_eyebrow_similar), stringResource(R.string.home_subtitle_similar), MeloXSymbol.List, listOf(Color(0xFF58C9A3), Color(0xFF159D9A))))
        }
        add(HomeQuickAction("听歌识曲", stringResource(R.string.home_action_recognize), stringResource(R.string.home_eyebrow_recognize), stringResource(R.string.home_subtitle_recognize), MeloXSymbol.Microphone, listOf(Color(0xFF7B61FF), Color(0xFF36C5F0))))
        if (source == MusicSource.Netease) add(HomeQuickAction("私信", stringResource(R.string.home_action_messages), stringResource(R.string.home_eyebrow_messages), stringResource(R.string.home_subtitle_messages), MeloXSymbol.Mail, listOf(Color(0xFFFF6B8B), Color(0xFFFF3B30))))
        if (source == MusicSource.Netease && MeloXSettingsRuntime.podcastsEnabled && MeloXSettingsRuntime.podcastsHomePlacement) {
            add(HomeQuickAction("播客", stringResource(R.string.home_action_podcasts), stringResource(R.string.home_eyebrow_podcasts), stringResource(R.string.home_subtitle_podcasts), MeloXSymbol.RadioWaves, listOf(Color(0xFF8B5CF6), Color(0xFFEC4899))))
        }
        if (MeloXSettingsRuntime.downloadsEnabled && MeloXSettingsRuntime.downloadsHomePlacement) {
            add(HomeQuickAction("下载", stringResource(R.string.home_action_downloads), stringResource(R.string.home_eyebrow_downloads), stringResource(R.string.home_subtitle_downloads), MeloXSymbol.Download, listOf(Color(0xFF0EA5E9), Color(0xFF14B8A6))))
        }
        if (source == MusicSource.Netease && MeloXSettingsRuntime.cloudMusicEnabled && MeloXSettingsRuntime.cloudHomePlacement) {
            add(HomeQuickAction("云盘", stringResource(R.string.home_action_cloud), stringResource(R.string.home_eyebrow_cloud), stringResource(R.string.home_subtitle_cloud), MeloXSymbol.Storage, listOf(Color(0xFF64748B), Color(0xFF6366F1))))
        }
    }
    if (actions.isEmpty()) return
    val pages = actions.chunked(2)
    val pagerState = rememberPagerState(pageCount = { pages.size })
    // Two half-width cards per page; the pager snaps as one magnetic group so
    // a swipe never rests on a half-visible tile.
    HorizontalPager(
        state = pagerState,
        // Left edge follows the normal 20dp gutter; the right side keeps a
        // 44dp peek of the next pair so the carousel reads as swipeable.
        contentPadding = PaddingValues(start = 20.dp, end = 44.dp),
        pageSpacing = 12.dp,
    ) { page ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            pages[page].forEach { action ->
                HomeQuickActionCard(
                    action = action,
                    active = active,
                    perform = perform,
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(2 - pages[page].size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun HomeQuickActionCard(
    action: HomeQuickAction,
    active: String?,
    perform: (String) -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier = modifier.clickable(enabled = active == null) { perform(action.key) },
    ) {
        Text(action.eyebrow.uppercase(), color = MaterialTheme.colorScheme.onBackground.copy(alpha = .55f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(action.title, modifier = Modifier.padding(top = 2.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(action.subtitle, modifier = Modifier.padding(top = 1.dp), color = MaterialTheme.colorScheme.onBackground.copy(alpha = .52f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .aspectRatio(1.25f)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(action.colors)),
            contentAlignment = Alignment.Center,
        ) {
            MeloXSymbolIcon(
                symbol = action.symbol,
                modifier = Modifier.fillMaxSize(),
                color = Color.White.copy(alpha = .24f),
                iconSize = 48.sp,
            )
            Text(action.title, modifier = Modifier.align(Alignment.BottomStart).padding(14.dp), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (active == action.key) {
                CircularProgressIndicator(Modifier.size(40.dp), color = Color.White, strokeWidth = 3.dp)
            }
        }
    }
}

@Composable
fun MeloXExploreScreen(source: MusicSource = MusicSource.Netease) {
    if (source == MusicSource.Netease) {
        val session = rememberNeteaseSessionStore()
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
            session.reloadFromStorage()
        }
        val cookie = session.cookie
        val recommendationKey = remember(cookie) {
            NeteaseLibraryCache.exploreKey("推荐歌单", NeteaseSessionStore.parseCookie(cookie)["MUSIC_U"].orEmpty())
        }
        // 切号时同时丢弃分类区块、已打开的详情和仍在等待的请求。
        androidx.compose.runtime.key(recommendationKey) { NeteaseExploreDataScreen(cookie, recommendationKey) }
    } else {
        ProviderExploreDataScreen(SourceId.fromBuiltIn(source))
    }
}

@Composable
private fun NeteaseExploreDataScreen(cookie: String, recommendationKey: String) {
    val onDetailSelected = rememberMeloXDetailSelection()
    val context = LocalContext.current.applicationContext
    val cache = remember(context) { NeteaseLibraryCache(context) }
    val sonify = MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify
    val visibleCategories = Categories.filter { item ->
        (item != "精品歌单" || MeloXSettingsRuntime.showHighQualityPlaylists) &&
            (item != "播客" || MeloXSettingsRuntime.podcastsEnabled)
    }
    var category by rememberSaveable { mutableStateOf(visibleCategories.first()) }
    var collections by rememberRetainedPageState(category, recommendationKey) { mutableStateOf<List<DiscoveryCollection>>(emptyList()) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshGeneration by remember(category, sonify) { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedCollection by rememberSaveable(stateSaver = DiscoveryCollectionSaver) { mutableStateOf<DiscoveryCollection?>(null) }
    // 见 NeteaseHomeDataScreen：内容保留到退出过渡结束，返回时封面才能 morph 回卡片。
    var overlayCollection by remember { mutableStateOf(selectedCollection) }

    suspend fun load(
        category: String,
        forceRefresh: Boolean = false,
        showCached: ((List<NeteasePlaylistSummary>) -> Unit)? = null,
    ): List<NeteasePlaylistSummary> {
        val key = if (category == "推荐歌单") recommendationKey else category
        if (showCached != null) cache.loadExplore(key)?.let(showCached)
        return cache.loadOrRefreshExplore(key, forceRefresh) {
            NeteaseLibraryClient({ cookie }).explorePlaylists(category)
        }
    }

    LaunchedEffect(category, refreshGeneration, sonify) {
        if (sonify) return@LaunchedEffect
        val requested = category
        if (category == "播客") {
            refreshing = false
            return@LaunchedEffect
        }
        error = null
        refreshing = true
        try {
            val playlists = load(requested, forceRefresh = refreshGeneration > 0) { cached ->
                collections = cached.map { DiscoveryCollection.Netease(it) }
            }
            collections = playlists.map { DiscoveryCollection.Netease(it) }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            error = failure.message ?: "发现页加载失败"
        } finally {
            refreshing = false
        }
    }

    SharedTransitionLayout(Modifier.fillMaxSize()) {
        val sharedScope = this
        // ── 2026-12-16：AM（Sonify）外观发现页也走「点卡片 → 铺满全屏」──────────────
        //   与首页 / 资料库**同一套几何**（`ui/animation/MeloXCardExpand.kt`）：
        //   窗口 = lerp(整卡矩形 → 整屏)，详情页自己按 hero 封面锚定等比缩放。
        //   ⚠ 发现页的卡是 300:356 长方卡 ⇒ 起点矩形传**整卡**尺寸，
        //     hero 一侧由详情页回报，公式不用改（窗口本来就与封面解耦）。
        val exploreSonify = MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify
        var detailArtworkReady by remember { mutableStateOf(false) }
        // 点击那一刻被点卡片的屏幕矩形（root 坐标）。
        var cardStartBounds by remember { mutableStateOf(Rect.Zero) }
        // 2026-12-17：整卡矩形（降级收回飞行归位的终点）。
        var exploreCardHomeBounds by remember { mutableStateOf(Rect.Zero) }
        // 宿主根原点 / 尺寸（飞行源卡层定位用）。
        var hostOrigin by remember { mutableStateOf(Offset.Zero) }
        var hostSize by remember { mutableStateOf(IntSize.Zero) }
        // 发现页起始圆角：**按被点卡片的真实圆角**（网格 hero 28dp / 普通卡 14dp 不同；
        //   Sonify 外观的 ExploreHeroCard 是 16dp）。默认值只用于「还没点过」的初值。
        //   ⚠ 传错会在 e=0 那一帧看到形状跳一下 —— 用户报的「跳动」之一。
        var exploreCardCorner by remember(exploreSonify) {
            mutableStateOf(
                if (exploreSonify) MeloXSonifyExploreCardCornerDp.dp else MeloXHeroCardCornerDp,
            )
        }
        // 同首页：降级路径时立刻放出源卡（交叉淡化要有「渐显」）。
        // ⚠ 声明必须在下面 `exploreExpansion` 之前：animationSpec 要读它决定收回曲线。
        var exploreRevealSourceCard by remember { mutableStateOf(false) }
        val exploreExpansion = animateFloatAsState(
            targetValue = if (selectedCollection != null && detailArtworkReady) 1f else 0f,
            // 🔴 2026-12-17：补成与首页同款三态 —— 原来恒用 `meloXPageCornerSpec()`
            //   ⇒ 收回方向也是展开曲线（无尾段过冲），与首页/其他音源不一致。
            animationSpec = when {
                selectedCollection != null -> meloXPageCornerSpec()   // 展开：无过冲
                exploreRevealSourceCard -> meloXFallbackReturnSpec()   // 降级收回：450 + 过冲
                else -> meloXReturnCornerSpec()                        // 普通收回：330 + 过冲
            },
            label = "explore-card-expansion",
        )
        // 保底：hero 位图迟迟不来也绝不把页面锁在 0（同首页口径）。
        LaunchedEffect(selectedCollection) {
            if (selectedCollection != null && !detailArtworkReady) {
                delay(MeloXExpandArtworkWaitMillis)
                detailArtworkReady = true
            }
        }
        val exploreWindowAway by remember { derivedStateOf { exploreExpansion.value > 0.001f } }
        var exploreArtworkKey by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(exploreWindowAway) {
            if (!exploreWindowAway) {
                exploreArtworkKey = null
                exploreRevealSourceCard = false
            }
        }
        val exploreHiddenKey =
            if (exploreWindowAway && !exploreRevealSourceCard) exploreArtworkKey else null

        // 覆盖层内容生命周期：同 NeteaseHomeDataScreen，只做「退场跑完再释放内容」。
        LaunchedEffect(selectedCollection) {
            if (selectedCollection == null && overlayCollection != null) {
                // 展开型入口要等补间**真的跑完**（见首页同名注释：固定 delay 会闪）。
                if (exploreSonify) {
                    withTimeoutOrNull(1_500L) {
                        snapshotFlow { exploreWindowAway }.first { !it }
                    }
                }
                delay(DiscoveryOverlaySettleMillis)
                overlayCollection = null
            }
        }
        // ⚠ hero push 时旧页也左移让出 1/3（与首页同款，2026-10-02）：与推入页走同一条弹簧
        //   （[MeloXPageSpec]），两页严格互补，观感与「无 hero 的整页推入」一致，
        //   区别只是多一个封面 morph。旧页位移走 [meloXPageRecede] 的**布局期** place：
        //   共享元素 morph 的 bounds 取自 lookahead 布局坐标，走 graphicsLayer 封面不跟随、半路脱开。
        val exploreRecede = remember { Animatable(0f) }
        // 🔴 2026-12-17：卡片展开期间**发现页完全不动**（与首页同口径）。
        //   原来跟着 `selectedCollection != null` 左移，会与「原地长大」叠成两条动效，
        //   且源矩形每帧在变 ⇒ 展开落点一路漂。现在两个外观都走卡片展开 ⇒ 恒不左移。
        val exploreCollectionOpen = false
        LaunchedEffect(exploreCollectionOpen) {
            val target = if (exploreCollectionOpen) 1f else 0f
            if (exploreRecede.value == target) return@LaunchedEffect
            exploreRecede.animateTo(target, MeloXPageSpec)
        }
        if (MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify) {
            SonifyExploreFeed(
                categories = visibleCategories.filterNot { it == "播客" },
                load = { load(it).map { row -> DiscoveryCollection.Netease(row) } },
                onCollection = {
                    onDetailSelected()
                    selectedCollection = it
                    overlayCollection = it
                },
                // 2026-12-16：与首页同一套卡片展开（正在展开的那张卡不画封面）。
                sourceArtworkHiddenKey = exploreHiddenKey,
                onCardBounds = { collection, rect ->
                    detailArtworkReady = false
                    exploreArtworkKey = collection.key
                    exploreRevealSourceCard = false
                    cardStartBounds = rect
                    // 2026-12-17：Sonify 发现页的大卡「展开起点」本来就是**整卡**矩形
                    //   （见 `ExploreHeroCard` 的 300:356 长卡），所以飞行归位终点同值，
                    //   不需要再走一条独立的 onCardRect 通道。
                    exploreCardHomeBounds = rect
                },
            )
        } else {
            MeloXExploreLayout(
                modifier = Modifier.fillMaxSize().meloXPageRecede { exploreRecede.value },
                categories = visibleCategories,
                category = category,
                onCategory = { category = it },
                collections = collections,
                refreshing = refreshing,
                error = error,
                onRefresh = { if (!refreshing) refreshGeneration++ },
                showPodcast = category == "播客",
                onCollection = {
                    onDetailSelected()
                    // 每张卡都要重新等自己的 hero 封面就位。
                    detailArtworkReady = false
                    // 立即写入，不排队：退场途中再点卡时由 MeloXInterruptiblePage 的弹簧在途改向
                    // （继承当前位移与速度），点下去即响应 —— 这正是「退出后能立刻点击」。
                    selectedCollection = it
                    overlayCollection = it
                    exploreArtworkKey = it.key
                    exploreRevealSourceCard = false
                },
                selectedCollectionKey = selectedCollection?.key,
                sharedTransitionScope = sharedScope,
                // 🔴 2026-12-17 用户：「能做全做，跟网易云一模一样」——
                //   AM 外观发现页也接卡片展开（此前只有 Sonify 外观有）。
                // ⚠ 这里传的是**普通网格卡的视觉圆角**（14dp）：它在 `CollectionCard` 里
                //   同时决定封面形状 ⇒ 必须等于卡片默认值，否则会改掉卡片外观。
                //   真正的「展开起始圆角」走 onCardCorner 按卡上报（hero 28 / 普通 14）。
                cardCorner = MeloXGridCardCornerDp,
                onCardBounds = { _, rect -> cardStartBounds = rect },
                onCardRect = { _, rect -> exploreCardHomeBounds = rect },
                onCardCorner = { _, corner -> exploreCardCorner = corner },
                sourceArtworkHiddenKey = exploreHiddenKey,
            )
        }
        HomeOverlayPage(
            shown = selectedCollection != null,
            // 2026-12-17：两个外观都走卡片展开 ⇒ 详情一律以「原地长大」的窗口几何就位，
            // 不再叠加整页左移（位移会与「原地长大」叠成两条动效）。
            enterSlide = false,
            // ⚠ 返回同步清空「隐藏集合」：卡片立即可见 ⇒ morph 落点有目标（不破坏一镜到底）。
            onBack = { selectedCollection = null },
        ) {
            overlayCollection?.let { collection ->
                DiscoveryCollectionDetail(
                    collection = collection,
                    onBack = { selectedCollection = null },
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = this,
                    artworkSharedKey = discoveryCollectionArtworkSharedKey(collection),
                    // 2026-12-17：AM 外观发现页也走卡片展开（此前只有 Sonify 有）。
                    cardExpandCorner = exploreCardCorner,
                    cardExpandProgress = { exploreExpansion.value },
                    cardExpandStartBounds = cardStartBounds.takeIf { it.width > 0f },
                    onExpandArtworkReady = { detailArtworkReady = true },
                    onExpandFallbackChanged = { exploreRevealSourceCard = it },
                )
            }
        }
    }
}

/** AM 外观发现页大卡的圆角（`ExploreHeroCard` 里的 16dp）。 */
private const val MeloXSonifyExploreCardCornerDp = 16f

/**
 * 网格 hero 卡的真实视觉圆角（= `MeloXShapes.largeCard` 的 28dp）。
 * ⚠ 必须与那里保持一致：展开动画 e=0 那一帧窗口圆角取的就是这个值，
 *   不一致会在第一帧看到形状跳一下。
 */
private val MeloXHeroCardCornerDp = 28.dp

/** 网格普通卡的真实视觉圆角（`CollectionCard` 的 `RoundedCornerShape(14.dp)`）。 */
private val MeloXGridCardCornerDp = 14.dp

@Composable
internal fun ProviderExploreDataScreen(source: SourceId) {
    val onDetailSelected = rememberMeloXDetailSelection()
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val provider = remember(context) { MeloXMusicProviders.create(context) }[source] ?: return
    val home = provider as? HomeFeedCapability
    val pluginRails = source.builtIn == null && MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify
    var feed by rememberRetainedPageState(source) { mutableStateOf<MusicHomeFeed?>(null) }
    var category by rememberSaveable(source.value) { mutableStateOf("推荐歌单") }
    var refreshing by remember(source) { mutableStateOf(false) }
    var error by remember(source) { mutableStateOf<String?>(null) }
    var selectedCollection by rememberRetainedPageState(source) { mutableStateOf<DiscoveryCollection?>(null) }
    // 内容与可见性分开持有（与网易云首页同款）：返回时只把 selectedCollection 置空，
    // overlayCollection 保留到退场过渡跑完，否则退场期间 content lambda 已取到 null，
    // 那个过渡在演一个空壳 ⇒「没有返回动画」。
    var overlayCollection by remember(source) { mutableStateOf(selectedCollection) }

    // ── 2026-12-17 用户：「能做全做，跟网易云一模一样」────────────────────────
    //   其他音源发现页此前也没有卡片展开（只挂 sharedElement 飞封面）。补齐同一套。
    var detailArtworkReady by remember { mutableStateOf(false) }
    var revealSourceCard by remember { mutableStateOf(false) }
    // ⚠⚠ 保持 State（不 `by` 展开）：详情页的圆角裁剪在 Draw 阶段读它。
    val expansionState = animateFloatAsState(
        targetValue = if (selectedCollection != null && detailArtworkReady) 1f else 0f,
        animationSpec = when {
            selectedCollection != null -> meloXPageCornerSpec()
            revealSourceCard -> meloXFallbackReturnSpec()
            else -> meloXReturnCornerSpec()
        },
        label = "provider-explore-collection-expansion",
    )
    LaunchedEffect(selectedCollection) {
        if (selectedCollection != null && !detailArtworkReady) {
            delay(MeloXExpandArtworkWaitMillis)
            detailArtworkReady = true
        }
    }
    // 发现页起始圆角：**按被点卡片的真实圆角**上报（网格 hero 28dp / 普通卡 14dp）。
    //   ⚠ 之前这里写死 16dp 是错的：hero 卡视觉是 `MeloXShapes.largeCard`（28dp）
    //     ⇒ e=0 那一帧窗口比卡片更小圆角，读起来是形状跳一下（用户报的「跳动」）。
    var exploreCardCorner by remember {
        mutableStateOf(
            if (MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify) {
                MeloXSonifyCardCornerDp.dp
            } else {
                MeloXHeroCardCornerDp
            },
        )
    }
    var cardStartBounds by remember { mutableStateOf(Rect.Zero) }
    var cardHomeBounds by remember { mutableStateOf(Rect.Zero) }
    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    val expandWindowAway by remember {
        derivedStateOf { expansionState.value > 0.001f }
    }
    var expandArtworkKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(expandWindowAway) {
        if (!expandWindowAway) {
            expandArtworkKey = null
            revealSourceCard = false
        }
    }
    val sourceArtworkHiddenKey =
        if (expandWindowAway && expandArtworkKey != null) expandArtworkKey else null
    val exploreBackdropShape = remember { MeloXSlideShapeCache() }

    fun refresh() {
        if (refreshing || home == null) return
        scope.launch {
            refreshing = true
            runCatching {
                withContext(Dispatchers.IO) { provider.catalogFeed(home, 40, 0, 30) }
            }.onSuccess {
                feed = it
                error = null
                if (category == "推荐歌单" && it.recommendedPlaylists.isEmpty() && it.rankings.isNotEmpty()) category = "排行榜"
            }.onFailure { error = it.message ?: "发现页加载失败" }
            refreshing = false
        }
    }

    LaunchedEffect(source, pluginRails) { if (!pluginRails && feed == null) refresh() }

    // 退场过渡跑完再释放歌单页内容（理由见 overlayCollection）。
    LaunchedEffect(selectedCollection) {
        if (selectedCollection == null && overlayCollection != null) {
            // 🔴 2026-12-17：与网易云首页逐字同款 —— 不用固定延时去猜时长。
            //   `expandWindowAway` 变 false = 窗口已收敛回源卡矩形，同一帧源卡封面也恢复
            //   ⇒ 卸载必然发生在恢复之后。超时兜底防内容锁死。
            withTimeoutOrNull(1_500L) {
                snapshotFlow { expandWindowAway }.first { !it }
            }
            delay(DiscoveryOverlaySettleMillis)
            overlayCollection = null
        }
    }

    val categories = buildList {
        add("推荐歌单")
        if (feed?.rankings?.isNotEmpty() == true) add("排行榜")
    }
    val collections = when (category) {
        "排行榜" -> feed?.rankings.orEmpty().map { DiscoveryCollection.ProviderRanking(it) }
        else -> feed?.recommendedPlaylists.orEmpty().map { DiscoveryCollection.ProviderPlaylist(it) }
    }

    SharedTransitionLayout(Modifier.fillMaxSize()) {
        val sharedScope = this
        // ⚠ hero push 时旧页也左移让出 1/3（与首页/发现同款）：与推入页走同一条弹簧
        //   （[MeloXPageSpec]），两页严格互补，观感与「无 hero 的整页推入」一致，
        //   区别只是多一个封面 morph。旧页位移走 [meloXPageRecede] 的**布局期** place：
        //   共享元素 morph 的 bounds 取自 lookahead 布局坐标，走 graphicsLayer 封面不跟随、半路脱开。
        val providerRecede = remember { Animatable(0f) }
        // 🔴 2026-12-17：与网易云首页同口径 —— **卡片展开期间首页完全不动**。
        //   原来这里是 `selectedCollection != null`，会让首页一边左移一边被卡片长大覆盖
        //   ⇒ 源矩形每帧都在变、展开落点一路漂。其他音源发现页没有列表页子路由 ⇒ 恒不左移。
        val providerCollectionOpen = false
        LaunchedEffect(providerCollectionOpen) {
            val target = if (providerCollectionOpen) 1f else 0f
            if (providerRecede.value == target) return@LaunchedEffect
            providerRecede.animateTo(target, MeloXPageSpec)
        }
        Box(
            Modifier
                .fillMaxSize()
                // 宿主根原点 / 尺寸：飞行源卡层按它把 root 坐标换算成本层坐标。
                .onGloballyPositioned {
                    hostOrigin = it.positionInRoot()
                    hostSize = it.size
                },
        ) {
        Box(
            Modifier
                .fillMaxSize()
                .meloXPageRecede { providerRecede.value }
                .graphicsLayer {
                    // 背景页下沉：与首页逐字同款，全部是 `e` 的纯函数。
                    val e = expansionState.value
                    val sunk = 1f - MeloXBackgroundSinkScale * e
                    scaleX = sunk
                    scaleY = sunk
                    translationY = MeloXBackgroundSinkDrop.toPx() * e
                    val t = (e / MeloXBackgroundSinkCornerSpan).coerceIn(0f, 1f)
                    val cornerPx = MeloXBackgroundSinkCorner.toPx() * (t * t * (3f - 2f * t))
                    clip = cornerPx > 0.5f
                    if (clip) shape = exploreBackdropShape.of(cornerPx, meloXQuantizedScale(sunk))
                },
        ) {
        if (pluginRails) {
            val rails = buildList {
                if (provider.supports(MusicCapability.HomeRecommendations)) add("推荐歌单")
                if (provider.supports(MusicCapability.Rankings)) add("排行榜")
                if (provider.supports(MusicCapability.Playlists)) add("精选歌单")
            }
            SonifyExploreFeed(
                categories = rails,
                plugin = source,
                load = { name -> withContext(Dispatchers.IO) {
                    when (name) {
                        "排行榜" -> (provider as RankingCatalogCapability).rankings(1, 30).items.map { DiscoveryCollection.ProviderRanking(it) }
                        "精选歌单" -> (provider as PlaylistCatalogCapability).playlists(1, 30).items.map { DiscoveryCollection.ProviderPlaylist(it) }
                        else -> requireNotNull(home).homeFeed(30, 0, 0).recommendedPlaylists.map { DiscoveryCollection.ProviderPlaylist(it) }
                    }
                } },
                onCollection = {
                    onDetailSelected()
                    detailArtworkReady = false
                    selectedCollection = it
                    overlayCollection = it
                    expandArtworkKey = it.key
                    revealSourceCard = false
                },
                sourceArtworkHiddenKey = sourceArtworkHiddenKey,
                onCardBounds = { _, rect -> cardStartBounds = rect; cardHomeBounds = rect },
            )
        } else MeloXExploreLayout(
            modifier = Modifier.fillMaxSize(),
            categories = categories,
            category = category,
            onCategory = { category = it },
            collections = collections,
            refreshing = refreshing,
            error = if (home == null) "${source.displayName} 暂未提供发现数据" else error,
            onRefresh = ::refresh,
            showPodcast = false,
            onCollection = {
                onDetailSelected()
                // 每张卡都要重新等自己的 hero 封面就位。
                detailArtworkReady = false
                selectedCollection = it
                overlayCollection = it
                expandArtworkKey = it.key
                revealSourceCard = false
            },
            // ⚠ 2026-10-16：此前 provider 发现页**漏传** selectedCollectionKey ⇒ 被打开的那张卡片
            //   永远 `visible = true`（不「退出」）⇒ sharedElement 少了一端、封面不会一镜到底
            //   morph（网易云发现页一直传着，见 NeteaseExploreScreen）。补齐成同一套。
            selectedCollectionKey = selectedCollection?.key,
            sharedTransitionScope = sharedScope,
            // 🔴 2026-12-17：卡片展开（与首页同一套，卡片网格内部记录并上报矩形）。
            // ⚠ `cardCorner` 在 `CollectionCard` 里同时决定卡片自身形状 ⇒ 必须传普通卡的
            //   默认圆角（14dp）；展开起始圆角走 onCardCorner 按卡上报。
            cardCorner = MeloXGridCardCornerDp,
            onCardBounds = { _, rect -> cardStartBounds = rect },
            onCardRect = { _, rect -> cardHomeBounds = rect },
            onCardCorner = { _, corner -> exploreCardCorner = corner },
            sourceArtworkHiddenKey = sourceArtworkHiddenKey,
        )
        } // Box: 下沉的发现页本体
        } // Box: 宿主根（origin/size 测量）
        // 卡片展开：详情页以「原地长大」的窗口几何就位，不再叠加整页左移。
        HomeOverlayPage(
            shown = selectedCollection != null,
            enterSlide = false,
            onBack = { selectedCollection = null },
        ) {
            // 取 overlayCollection（返回时不清），退场过渡期间详情仍被组合。
            overlayCollection?.let { collection ->
                DiscoveryCollectionDetail(
                    collection = collection,
                    onBack = { selectedCollection = null },
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = this,
                    artworkSharedKey = discoveryCollectionArtworkSharedKey(collection),
                    cardExpandCorner = exploreCardCorner,
                    cardExpandProgress = { expansionState.value },
                    cardExpandStartBounds = cardStartBounds.takeIf { it.width > 0f },
                    onExpandArtworkReady = { detailArtworkReady = true },
                    onExpandFallbackChanged = { revealSourceCard = it },
                )
            }
        }
        // ── 降级收回的「源卡接回」飞行层（与网易云首页同款）─────────────────
        val flyingActive by remember {
            derivedStateOf { revealSourceCard && selectedCollection == null }
        }
        if (flyingActive) {
            overlayCollection?.let { collection ->
                val density = LocalDensity.current
                val flyingFrame = remember { MeloXFallbackCardFrame() }
                val flyingCardW = with(density) { cardHomeBounds.width.toDp() }
                val flyingCardH = with(density) { cardHomeBounds.height.toDp() }
                Box(Modifier.fillMaxSize().zIndex(2f)) {
                    Box(
                        Modifier
                            .size(flyingCardW, flyingCardH)
                            .graphicsLayer {
                                meloXFallbackCardFrame(
                                    out = flyingFrame,
                                    e = expansionState.value,
                                    start = cardStartBounds,
                                    home = cardHomeBounds,
                                    rootWidth = hostSize.width.toFloat(),
                                )
                                alpha = flyingFrame.alpha
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = flyingFrame.scale
                                scaleY = flyingFrame.scale
                                translationX = flyingFrame.left - hostOrigin.x
                                translationY = flyingFrame.top - hostOrigin.y
                            },
                    ) {
                        CollectionCard(
                            value = collection,
                            modifier = Modifier,
                            onClick = {},
                            cardCorner = exploreCardCorner,
                            textAlphaProvider = { 0f },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MeloXExploreLayout(
    categories: List<String>,
    category: String,
    onCategory: (String) -> Unit,
    collections: List<DiscoveryCollection>,
    refreshing: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    showPodcast: Boolean,
    onCollection: (DiscoveryCollection) -> Unit,
    selectedCollectionKey: String? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    modifier: Modifier = Modifier,
    // 🔴 2026-12-17：卡片展开的参数链（其他音源发现页用；网易云走 SonifyExploreFeed 或
    //   不传 = 旧行为）。全默认 null ⇒ 既有调用点行为逐像素不变。
    cardCorner: Dp? = null,
    onCardBounds: ((DiscoveryCollection, Rect) -> Unit)? = null,
    onCardRect: ((DiscoveryCollection, Rect) -> Unit)? = null,
    sourceArtworkHiddenKey: String? = null,
    /** 点击时上报该卡**真实**视觉圆角（网格里 hero 28dp / 普通 14dp 不同）。 */
    onCardCorner: ((DiscoveryCollection, Dp) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val collapseDistancePx = with(density) { EXPLORE_COLLAPSE_SCROLL.toPx() }
    // 折叠进度直接由网格自身的滚动状态驱动（与 MeloXPinnedListPage 同款，最稳）：
    // 首屏内随 firstVisibleItemScrollOffset 从 0→1 收缩；越过首屏（index>0）后强制保持
    // 折叠态，绝不回弹，也不会因嵌套滚动错位导致头部与内容脱节而透出内容。
    val gridState = rememberLazyGridState()
    // 🔴🔥 2026-11-15 晚二轮（用户：「发现页大标题动画跟 glasmio 同步」）：
    //   折叠驱动从「120dp 连续线性」换成 glasmio 原版**断点弹簧**：
    //   上滑越过 56dp 一次 spring 收到折叠态（ζ.75/k228.125），回落 24dp 以下才展开。
    //   滚动期间不跟手 ⇒ 标题节点零重组（只有越过断点那 ~0.4s 弹簧动画重组一次）。
    val exploreCollapse = rememberMeloXHeaderCollapse(gridState)
    // ⚠⚠ 这里**故意不**在主体组合期 `by` 展开成 Float 到处读（2026-10-19 修「滚动顿挫」）：
    //   折叠进度在弹簧动画期间每帧变，主体读它 ⇒ 整块网格每帧重组。
    //   `rememberUpdatedState` 只在「值变化」时更新引用，消费点（头部/指示器）各自订阅：
    //   ① `ExploreCollapsingHeader` 内部（布局收缩本来就要每帧测量）；
    //   ② 下拉刷新指示器的 `offset { }`（绘制期读，不触发重组）。
    //   ⚠ showPodcast 分支不折叠（标题恒展开）。
    val collapseState = rememberUpdatedState(if (showPodcast) 0f else exploreCollapse)
    // 指示器状态提到这一层：网格分支要自绘指示器并把它整体下移一个头部高度。
    val refreshState = rememberPullToRefreshState()

    // ⚠ 稳定值：可见式 `statusBarsPadding()` 在沉浸 `hide()`/`show()` 时会 0↔真实高度跳
    //   ⇒ 发现页整页跟着上下移。改吃稳定值 ⇒ 位置恒定。
    val exploreStatusBarTop = rememberMeloXStableStatusBarHeight()
    // 🔴 2026-11-15（渐进模糊折叠版）：页面自建 glasmio 录制层 —— 头部玻璃采样
    //   **网格内容**（头部是兄弟节点，不在录制树内 ⇒ 无自反馈）。
    val exploreBackdrop = rememberGlasmioLayerBackdrop()
    // 🔴🔥 2026-11-15 晚（用户：「渐进模糊不对」）：模糊/fade 必须用 glasmio 原版的
    //   **56dp 连续边沿**（offset/56，跟手、不随断点跳），不是 120dp 折叠进度
    //   （那是头部几何，行程长 ⇒ 模糊来得慢、断点处还会跳变）。
    val exploreEdge = rememberMeloXHeaderScrollEdge(gridState)
    // 🔴 2026-11-15 晚三轮（用户：「进发现页状态栏变成了白块」）：
    //   根因 = 外层 `padding(top=statusBar)` 把整页压在状态栏之下，状态栏区域
    //   一直透宿主背景（白）；折叠后头部收缩 + 背景层渐隐 ⇒ 白块显形。
    //   修法 = 外层不再让状态栏，头部**延伸到状态栏之上**（盖住状态栏区域）：
    //   ① 外层 Box 去掉 padding(top)；
    //   ② 内容区 Box 自己 padding(top)（视口仍从状态栏下开始，加载/网格不变）；
    //   ③ ExploreCollapsingHeader 接收 statusBarHeight，总高从屏幕顶算。
    // 🔴🔥 2026-11-15 晚三轮（用户：「发现渐进模糊排除推荐/排行榜那列」）：
    //   fade/模糊带从「头部全高 162dp」收窄到 glasmio 原版 **statusBar + 62dp** ——
    //   网格第一行（推荐歌单/排行榜卡片）不再被淡出/模糊，保持锐利。
    Box(modifier.fillMaxSize()) {
        // 内容滚动区：顶部预留 EXPANDED 高度，使首屏内容从头部之下开始。
        // 录制层（官方结构：链上只挂 layerBackdrop + track；fade 在内部子层 ——
        // 同链会让 Offscreen 与录制互为引用 ⇒ libhwui 渲染树环栈溢出）。
        // 🔴 2026-11-15 晚（用户：「发现页上面还是白色，没有进入渐进模糊显示」）：
        //   ⛔ 录制层**不能** padding(top=statusBar) —— 那样状态栏区域采不到内容，
        //   玻璃在该区域取样为空（透明/露底）。官方 GlasmioPageBody 录制层就是
        //   整屏 fillMaxSize，状态栏区域由背景层 + 滚动内容填充（headerTop 只是
        //   fade 遮罩的参数，不裁录制范围）。
        Box(
            Modifier
                .fillMaxSize()
                .glasmioLayerBackdrop(exploreBackdrop)
                .glasmioTrackBackdropPosition(exploreBackdrop),
        ) {
        // 🔴 2026-11-16：录制层内不透明实底（官方 GlasmioPageBody 结构）——
        //   模糊采样才有实底，避免「白纱漏东西」。
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        // 前景内容渐隐（录制层内部子层；headerTop=0 因为内容 Box 已 padding 下移，
        //   fade 带 = statusBar+62dp 原版，列表首行推荐/排行榜不参与淡出）。
        Box(
            Modifier
                .fillMaxSize()
                .meloXScrollEdgeContentFade(exploreEdge, exploreStatusBarTop)
                .padding(top = if (showPodcast) EXPLORE_HEADER_EXPANDED else 0.dp),
        ) {
            if (showPodcast) {
                MeloXPodcastScreen()
            } else {
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                    state = refreshState,
                    // ⚠默认指示器画在 PullToRefreshBox 的「顶边」：IndicatorBox 的
                    // translationY 从 -40dp 滑到 0，即全程贴在容器上沿。而本页顶部是一块
                    // 不透明的折叠头部覆盖层（zIndex 1f）。网格分支不像播客分支那样给内容
                    // 留 EXPLORE_HEADER_EXPANDED 顶内边距（网格靠 contentPadding 让内容从
                    // 头部下方开始），于是指示器被头部整块盖住 —— 下拉时屏幕上看不到任何
                    // 反馈（内容本身也不位移），用户只能读成「下拉没刷新」。
                    // 对策：整体下移一个头部高度，让它从头部下缘滑出来。
                    // ⚠ 必须在 `offset { }` 的绘制期 lambda 里读折叠进度：写
                    //   `.offset(y = headerHeight)` 会把每帧变化的 Dp 带进**组合期**，
                    //   指示器（进而整个 PullToRefreshBox / 网格）又要每帧重组。
                    indicator = {
                        PullToRefreshDefaults.Indicator(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset {
                                    // 🔴 2026-11-16 凌晨：头部总高恒 EXPANDED（不再几何
                                    //   收缩）⇒ 指示器固定下移一个**恒定**头部高度即可
                                    //   （= statusBar + EXPANDED，与 contentTopPadding 同理，
                                    //   ⛔ 光 EXPANDED 会差一个状态栏高度、错位 41dp）。
                                    IntOffset(0, (exploreStatusBarTop + EXPLORE_HEADER_EXPANDED).roundToPx())
                                },
                            state = refreshState,
                            isRefreshing = refreshing,
                        )
                    },
                ) {
                    if (collections.isEmpty()) {
                        EmptyOrLoading(refreshing, error, onRefresh)
                    } else {
                        CollectionGrid(
                            values = collections,
                            onSelect = onCollection,
                            selectedCollectionKey = selectedCollectionKey,
                            sharedTransitionScope = sharedTransitionScope,
                            state = gridState,
                            // 🔴 2026-12-17：卡片展开参数链（默认 null ⇒ 旧行为不变）。
                            cardCorner = cardCorner,
                            onCardBounds = onCardBounds,
                            onCardRect = onCardRect,
                            sourceArtworkHiddenKey = sourceArtworkHiddenKey,
                            onCardCorner = onCardCorner,
                            // 🔴 2026-11-16（用户：「其他四个页的标题高度都不一致，统一成首页的」）：
                            //   大标题 + 分类栏在网格头部 ⇒ 网格顶 padding 只给 statusBar + 18dp
                            //   （首页 LazyColumn contentPadding top=18dp，五页统一）。
                            // 横屏关分屏：大标题不画，网格上移到顶部 tab 胶囊栏下沿。
                            contentTopPadding = com.lladlam.melox.ui.glass.meloXRootPageTopInset(
                                exploreStatusBarTop,
                            ),
                            header = {
                                item(key = "explore-large-title", span = { GridItemSpan(maxLineSpan) }) {
                                    // 🔴 统一成首页同款 MeloXIosTopBar（字号 34sp/41sp、块高≈97dp、
                                    //   alpha/scale/blur/offset 同一条链）—— 不再各页自定义漂移。
                                    //   ⚠ contentPadding=0：grid 本身已有 contentPadding start=gutter(20dp)，
                                    //     再内缩会让标题与分类栏/卡片错位（设置页同款写法）。
                                    MeloXIosTopBar(
                                        title = stringResource(R.string.tab_explore),
                                        contentPadding = PaddingValues(horizontal = 0.dp),
                                        collapseProgress = exploreCollapse,
                                    )
                                }
                                item(key = "explore-categories", span = { GridItemSpan(maxLineSpan) }) {
                                    LazyRow(
                                        // 🔴 2026-11-16（用户：「发现页大标题位置不对」）：
                                        //   grid contentPadding(start=gutter) 已内缩 20dp，
                                        //   header item 内不要再加水平 padding（否则双重叠加
                                        //   = 40dp，分类按钮与卡片网格错位 20dp）。改 0 ⇒ 与卡片对齐。
                                        contentPadding = PaddingValues(horizontal = 0.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        items(categories) { item ->
                                            MeloXGlassButton(
                                                onClick = { onCategory(item) },
                                                modifier = Modifier.height(38.dp),
                                                style = if (category == item) {
                                                    com.lladlam.melox.ui.glass.MeloXGlassButtonStyle.BorderedProminent
                                                } else {
                                                    com.lladlam.melox.ui.glass.MeloXGlassButtonStyle.Bordered
                                                },
                                                tint = if (category == item) Accent else Color.Unspecified,
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            ) {
                                                Text(
                                                    text = exploreLabel(item),
                                                    color = if (category == item) Color.White else MaterialTheme.colorScheme.onBackground,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        } // 前景渐隐内部层闭合（官方结构）

        // 🔴 2026-11-16（用户：「发现页的分类栏不再固定显示，而是可以被上滑消失」）：
        //   网格分支：大标题 + 分类栏已移入网格头部（随内容滚走），顶部只留
        //   **窄玻璃 scrim**（statusBar+62+34，官方 GlasmioPageBody 结构）+
        //   折叠小标题。播客分支仍用旧固定头部（子页需要分类切换入口）。
        if (showPodcast) {
            ExploreCollapsingHeader(
                title = stringResource(R.string.tab_explore),
                categories = categories,
                category = category,
                onCategory = onCategory,
                collapse = { collapseState.value },
                backdrop = exploreBackdrop,
                blurProgress = exploreEdge,
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(1f),
            )
        } else {
            MeloXGlassHeaderScrim(
                title = stringResource(R.string.tab_explore),
                backdrop = exploreBackdrop,
                // scrim 自身只订阅（父作用域不因每帧折叠进度重组）。
                collapseProgress = collapseState.value,
                blurProgress = exploreEdge,
                modifier = Modifier.align(Alignment.TopCenter).zIndex(1f),
            )
        }
    }
}

@Composable
private fun ExploreCollapsingHeader(
    title: String,
    categories: List<String>,
    category: String,
    onCategory: (String) -> Unit,
    // ⚠ 传 `() -> Float` 而不是 `Float`：折叠进度每帧变化，用值参数会让**调用方**
    //   （ExploreScreen 主体，含整块网格）每帧重组。这里订阅、这里重组 ——
    //   代价只剩这个头部自身（标题 + 分类行），且高度收缩本来就必须每帧测量。
    collapse: () -> Float,
    modifier: Modifier = Modifier,
    // 🔴 2026-11-15（渐进模糊折叠版）：页面自建录制层。非 null 时头部背景用
    //   **渐进模糊玻璃**（顶部最强、向下渐弱到 0）替代原不透明纯色；为 null 保持原行为。
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop? = null,
    // 🔴 2026-11-15 晚：玻璃模糊的**连续边沿进度**（offset/56，跟手）。
    blurProgress: Float = 0f,
) {
    val collapse = collapse()
    // 🔴 2026-11-15 晚三轮（用户：「进发现页状态栏变成了白块」）：
    //   头部从**屏幕顶**开始算高（+ 状态栏），背景层 fillMaxSize 才能盖住状态栏区域
    //   （否则外层已去掉 padding ⇒ 状态栏透宿主白底 = 白块）。
    val headerStatusBarTop = rememberMeloXStableStatusBarHeight()
    // 🔴 2026-11-15 晚：玻璃模糊走**连续边沿**（跟手、不随断点跳）；几何折叠仍走 collapse。
    val blur = blurProgress.coerceIn(0f, 1f)
    // 🔴🔴 2026-11-16 凌晨（用户：「发现页的推荐那一栏，下面会有白块」）：
    //   根因 = 头部总高随折叠收缩 `lerp(EXPLORE_HEADER_EXPANDED→COLLAPSED)`，
    //   而网格 `contentTopPadding` 永远给 EXPANDED(162dp) ⇒ 折叠后头部底边
    //   （122dp）与网格顶（162dp）之间露出 40dp 页面裸背景 = 固定屏幕上的白带
    //   （真机截图 y≈588-652 全宽纯白、滚动不消失、紧贴标签行下方，实锤）。
    //   官方 glasmio（GlasmioPinnedListPage）顶栏**恒定高度**、大标题在列表
    //   内部滚走（alpha/scale/blur 绘制期动画），任何时刻头底=内容顶 ⇒ 无白缝。
    //   ⇒ 头部总高固定 EXPANDED，折叠只驱动标题的绘制期动画，几何不再收缩。
    val totalHeight = headerStatusBarTop + EXPLORE_HEADER_EXPANDED
    Box(
        modifier
            .fillMaxWidth()
            .height(totalHeight)
            .zIndex(1f),
    ) {
        // 背景层（绝对定位，不占布局位）。
        // 🔴🔥 2026-11-15 晚五轮（用户：「发现页上面还是白色的，没有进入渐进模糊
        //   显示内容的样子」→ 21:12 修完后又报「推荐那一栏下面有白块」）：
        //   旧一版：`fillMaxSize()` 全屏不透明背景常驻 ⇒ 覆盖层整高（含标签行
        //   下方的 padding、头部底边）全部被刷成纯白 ⇒ 滚动后内容从标签行下方
        //   穿过时，露出整条白色水平带（真机逐帧截图 y≈588-652 / 972-1120 全宽
        //   纯白、不随内容滚动，实锤为覆盖层内部）。
        //   旧二版：`alpha = 1f - collapse`（断点弹簧，滚动 56dp 内恒 0 ⇒ 恒全白）。
        //   正解（官方 GlasmioPageBody 结构）：**不设全高不透明底**——
        //     ① 玻璃带（statusBar+18+62+16）内各自带底：玻璃下层盖「不透明底
        //        随 blur 连续渐隐」→ 玻璃渐显（滚动即见，不靠断点）；
        //     ② 标签行 LazyRow 自带不透明背景（下方内容永透不出，锐利）；
        //     ③ 玻璃带与标签行之间的间隙 = 头部自身内容（标题文字区）——
        //        上方玻璃渐隐、头部高度收缩时自然被内容区透出衔接，无白缝。
        if (backdrop != null && blur > 0f) {
            // 🔴🔴 2026-11-16 早（用户：「还是不行，还是存在」+ 真机像素实锤）：
            //   白块 = **标签行 LazyRow 的纯色 background**（#F7F7FA，截图 y=548-812
            //   全宽 180/180 全白、上下都是模糊玻璃/卡片图 ⇒ 中间一条纯色带）。
            //   根因：玻璃带只盖到 statusBar+18+62+16（标题区下沿），标签行 66dp 在
            //   它外面、靠自己的 `background(colorScheme.background)` 兜底 ⇒ 滚动后
            //   一条纯色带夹在模糊玻璃与卡片之间 = 白块。
            //   正解（官方 GlasmioPageBody）：玻璃带盖**整个头部**（含标签行），
            //   shader 强度按头部高度归一化 —— 标题区强模糊、标签行处已衰减到 ~0
            //   （弱模糊），内容轮廓淡淡透出，**任何滚动位置都不存在纯色带**。
            //   同时满足「推荐/排行榜那列（卡片）不被模糊」：卡片在头部底边之下。
            val glassHeight = headerStatusBarTop + EXPLORE_HEADER_EXPANDED
            // 不透明底随 blur 连续渐隐（展开态=纯底色；滚动后=透明露玻璃）。
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(glassHeight)
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 1f - blur)),
            )
            // 玻璃比头部多 34dp 延伸（官方 GlasmioPageBody 语义：模糊在延伸区
            // 衰减到 0）。⇒ 标签行仍处于模糊范围内（弱模糊、按钮可读），
            // 头部底边以下 34dp 内模糊自然渐隐，无生硬分界。
            // 🔴 2026-11-16（用户：「渐进模糊不对，参考设置页二级菜单」）：
            //   材质 = 二级菜单同款（blur10 + TopFade 顶部遮罩 + 底色 76% 混入），
            //   渐显仍走 blur（跟手连续值），与下方不透明底渐隐互补。
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(glassHeight + MeloXGlassHeaderScrimBlurExtension)
                    // 🔴 2026-11-16 四轮（用户：「渐进模糊还是不对，你自己想办法还原吧」）：
                    //   还原 = glasmio 官方原样 `progressiveBlurBackdrop`（meilox 的
                    //   GlasmioPageBody 同款）：顶部 42% 高度内满强度模糊 → 带底归零。
                    .meloXTopFadeBackdrop(
                        backdrop = backdrop,
                        progress = blur,
                        tint = MaterialTheme.colorScheme.background,
                    ),
            )
        }
        // 🔴 2026-11-15 晚三轮（用户：「发现小标题要居中」）：折叠小标题**独立**
        //   浮在头部顶部、水平居中（不跟大标题同位）。随折叠淡入，与大标题互补。
        Text(
            text = title,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    val p = collapse.coerceIn(0f, 1f)
                    alpha = p
                    val scale = .92f + .08f * p
                    scaleX = scale
                    scaleY = scale
                }
                .padding(top = headerStatusBarTop + 20.dp),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Column(Modifier.fillMaxSize()) {
            // 🔴 2026-11-16 凌晨：头部总高固定 EXPANDED ⇒ 内部几何全部固定不收缩
            //   （收缩会造成头部底边与网格顶之间露白缝）。折叠只驱动标题绘制期动画。
            Spacer(Modifier.height(headerStatusBarTop + ExploreHeaderTopInsetExpanded))
        // 标题块：高度固定（不随折叠收缩）；glasmio 原版大标题公式（上移 + 淡出 +
        // 化开，**不缩成小字**）—— alpha 1→0、scale 1→0.96、blur(6dp×p)、offset(-10dp×p)。
        Box(
            Modifier
                .height(ExploreTitleBlockExpanded)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = title,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // includeFontPadding=false + 显式 lineHeight：让字形盒子紧贴可见字形，
                // 消除 Compose 默认字体度量把「发现」下缘（descender）吃掉的裁切。
                lineHeight = 44.sp,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                modifier = Modifier
                    .graphicsLayer {
                        alpha = 1f - collapse
                        val scale = 1f - 0.04f * collapse
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    // 🔴 2026-11-16：1:1 对齐 glasmio 官方 IosPinnedListPage.kt:292-294。
                    //   ① offset 固定不随 collapse 移动 —— 之前 ×collapse 让标题在
                    //      折叠/展开时上下窜 10dp，正是「下滑回来标题被切了还原一样」。
                    //      （此处容器为固定高 62dp + CenterStart，用 0 保持展开态位置；
                    //       首页 MeloXIosTopBar 无此容器，故用官方的 -10dp。）
                    //   ② padding 必须在 blur 内层，blur 才采样得到留白、边缘不被裁。
                    .blur(6.dp * collapse)
                    .offset(y = 0.dp)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(ExploreTitleGapExpanded))
        // 标签行：固定位置（头部总高恒 EXPANDED，标签行恒在标题下方，不吸顶移动）。
        // 🔴🔴 2026-11-16 早（用户：「还是不行，还是存在」+ 真机像素实锤）：
        //   ⛔ 这里**不能**挂 `background(colorScheme.background)` —— 浅色主题下
        //   #F7F7FA 就是一条纯白带（截图 y=548-812 全宽 180/180 全白实锤），
        //   滚动后它夹在模糊玻璃与卡片图之间 = 用户反复报的「推荐那一栏下面白块」。
        //   正解：标签行**透明**，由上面的玻璃带（已扩展到整个头部）提供材质；
        //   玻璃 shader 在标签行处已衰减到 ~0 ⇒ 内容轮廓淡淡透出，无纯色带。
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(categories) { item ->
                MeloXGlassButton(
                    onClick = { onCategory(item) },
                    modifier = Modifier.height(38.dp),
                    style = if (category == item) {
                        com.lladlam.melox.ui.glass.MeloXGlassButtonStyle.BorderedProminent
                    } else {
                        com.lladlam.melox.ui.glass.MeloXGlassButtonStyle.Bordered
                    },
                    tint = if (category == item) Accent else Color.Unspecified,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = exploreLabel(item),
                        color = if (category == item) Color.White else MaterialTheme.colorScheme.onBackground,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun LargeTitle(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier,
    // Match iOS largeTitle metrics instead of letting the CJK fallback
    // overpower the content below it.
    style = MeloXTypography.largeTitle,
    color = MaterialTheme.colorScheme.onBackground,
)

@Composable
private fun SectionTitle(
    title: String,
    trailing: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) = Row(
    modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
) {
    if (large) {
        Text(title, fontSize = 23.sp, fontWeight = FontWeight.Bold)
    } else {
        Text(title, style = MeloXTypography.title2)
    }
    Text(trailing, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .42f), fontSize = 13.sp)
}

/**
 * 让「当前打开的那张卡片」退出 —— 这是 sharedElement 能配对的硬前提。
 * 其余卡片恒可见（首次组合不播动画），只有被点开的那张有 exit，
 * 封面才会从卡片位置连续地 morph 到详情 hero（官方 AnimatedVisibility 范式）。
 */
/**
 * 卡片 exit 过渡的**总时长**（2026-10-02 用户报「退出来时找不到共享元素」「位置偶尔会变化」）。
 *
 * ⚠⚠⚠ **必须远长于 hero morph 的 350ms**：`AnimatedVisibility` 在 exit 结束的那一刻会把内容
 * **从组合中移除**。若 exit 与 morph 同期结束，退出时那张卡片是**重新组合**出来的 ——
 * 布局要等一帧才确定 ⇒ sharedElement 的目标 bounds 在第一帧是错的 ⇒ 既找不到共享元素，
 * 位置也会漂一下。这两个症状是**同一个原因**。
 *
 * 手法：alpha 用 [keyframesSpec] 在前 350ms 就降到 0（**观感不变**），只把 transition 的
 * 总时长撑到本值 ⇒ 卡片在这段时间里始终留在组合中，morph 的两端都不会缺。
 */
private const val MeloXCardExitHoldMillis = 1200

@Composable
private fun DiscoveryCardVisibility(
    collection: DiscoveryCollection,
    selectedCollectionKey: String? = null,
    modifier: Modifier = Modifier,
    // true ⇒ 本卡**不参与**「打开详情就隐藏」的那套显隐动画（首页「卡片展开成全屏」入口专用）。
    //   **为什么**：那条路没有任何 flying/sharedElement，卡片是被**几何**遮住的 ——
    //   详情页窗口在 e=0 时正好等于卡片矩形，之后一路变大。既然看它不见，就没有理由先把它
    //   淡出：淡出会在两端的交接帧留下「卡片已经没了 / 页面还没到位」的空档，
    //   而且返回时卡片要从空白里重新淡回来，读起来就不是「收回那张卡」。
    //   保持在场 ⇒ 展开第一帧、收回最后一帧都是那张真实卡片。
    keepVisible: Boolean = false,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = keepVisible || LocalMeloXListDetail.current ||
            collection.key != selectedCollectionKey,
        // ⚠⚠ **`enter` 必须是 `None`；`exit` 必须与 hero morph 同拍**
        //   （用户反复报「一个卡片没完全退出时点击另一个卡片打开，会残留上一个卡片」，试过
        //   `fadeIn` —— **没修复**，因为只要 enter 带任何动画就还会露半透明旧卡片）。
        //   · 为什么 None：sharedElement 的 morph 窗口由**详情端**的 exit 过渡提供
        //     （两端只要有一端在 transition 里就 morph），不依赖卡片端自己的 enter 时长；卡片端只要
        //     「就地出现」即可（= iOS 行为），也不需要任何手势 / 点击锁（用户明确「最好不是阉割并行手势」）。
        //   · ⚠ 旧卡片「并行连点 A→B」残留的根因：可见性由单值 `selectedCollection?.key` 驱动，
        //     切到 B 后 `collection.key != B.key` 让 A 误判「回来」⇒ 就地瞬现、露在新页后面。
        //     enter=None 已消掉「半透明旧卡」，但瞬间不透明旧卡仍在 —— 这是已知次要现象，暂不额外处理
        //     （曾试过「隐藏集合累加」「延迟清标志」两种方案，前者仍停留过久、后者引入变黑+断 morph，均撤销）。
        //   · ⚠⚠ `exit` 绝不能留默认弹簧：名义时长（≈400ms、实际收敛不可控）与 morph 的
        //     `tween(350ms)` **不同拍** ⇒ 卡片会在封面飞回来之前就被 dispose、失去 morph 目标 ⇒
        //     封面停半空 / 落点与卡片错开。统一成同拍 tween，exit 结束那一刻 morph 正好精确到位。
        //   ⚠ 首次组合本来就不播 enter ⇒ 首帧观感不变；打开方向走 exit，观感不变。
        enter = EnterTransition.None,
        // ⚠⚠ exit 的**总时长** = [MeloXCardExitHoldMillis]（1200ms），远超 morph 的 350ms ——
        //   目的不是让动画变慢，而是让卡片在 morph 全程都留在组合里（理由见该常量 KDoc）。
        //   alpha 用 keyframes 在前 350ms 就收完 ⇒ **观感与之前完全一致**；scaleOut 同样 350ms。
        exit = fadeOut(
            tween(
                durationMillis = MeloXCardExitHoldMillis,
                // ⚠ alpha 在前 350ms（= 1200 × 0.2917）内**按原曲线**收完，之后恒为 0 ——
                //   观感与 350ms 版本逐帧一致；多出来的 850ms 只是为了把 transition 的总时长
                //   撑住，让卡片留在组合中（`keyframesSpec` 在本项目 Compose 版本不可用，
                //   `fadeOut` 也没有 `keyframes` 参数，故用自定义 Easing 等效实现）。
                easing = Easing { f ->
                    FastOutSlowInEasing.transform((f / 0.2917f).coerceAtMost(1f))
                },
            ),
        ) + scaleOut(tween(MeloXMotion.PageTransitionMillis)),
        modifier = modifier,
        label = "discovery-card-${collection.key}",
        content = content,
    )
}

@Composable
private fun CollectionRow(
    values: List<DiscoveryCollection>,
    onSelect: (DiscoveryCollection) -> Unit,
    selectedCollectionKey: String? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    cardCorner: Dp? = null,
    // 点击瞬间把「这张卡封面的屏幕矩形」报给 host —— 详情页用它当展开动画的起点。
    onCardBounds: ((DiscoveryCollection, Rect) -> Unit)? = null,
    // 见 `MeloXHomeLayout` 同名参数：正在展开的那张卡在动画期间不画封面。
    sourceArtworkHiddenKey: String? = null,
    // 2026-12-17：点击瞬间把「这张卡**整卡**的屏幕矩形」报给 host（源卡归位终点）；
    // 降级收回飞行期间整张卡隐藏（见 `MeloXHomeLayout(sourceCardHidden*)`）。
    onCardRect: ((DiscoveryCollection, Rect) -> Unit)? = null,
    sourceCardHiddenKey: String? = null,
    sourceCardHidden: (() -> Boolean)? = null,
    // 2026-12-17：文字（标题 / 播放量）在降级飞行期间不画、落定后淡入。
    cardTextAlphaKey: String? = null,
    cardTextAlphaProvider: (() -> Float)? = null,
    // 上游 0.7.5：sonify 外观下的大卡尺寸。
    large: Boolean = false,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = if (large) 24.dp else 20.dp),
        horizontalArrangement = Arrangement.spacedBy(if (large) 16.dp else 14.dp),
    ) {
            itemsIndexed(values, key = { _, value -> value.key }) { index, collection ->
                // 这张卡封面当前的屏幕矩形：`onGloballyPositioned` 在每次布局后刷新，
                // 点击时直接取（与卡片动画无关，不受 exit 影响）。
                var artworkBounds by remember(collection.key) { mutableStateOf(Rect.Zero) }
                // 2026-12-17：整卡容器矩形（飞行源卡归位的终点）。
                var cardBounds by remember(collection.key) { mutableStateOf(Rect.Zero) }
                // ⚠⚠⚠ 占位尺寸（宽 + 高）必须打在 `AnimatedVisibility` **外面这一层**（空的 `Box`），
            //   不能只挂在 `CollectionCard` 内容上：exit 结束、内容 dispose 后，挂在**内容**上的
            //   尺寸会跟着消失 ⇒ 该 item 宽/高塌成 0 ⇒ 后面卡片左移、anchor 跳变、下方 section
            //   上移一个卡片高（用户报「退出时卡片右移」「从右往左第三张退出时跑到最右去了」
            //   「下方内容跳一下」）。打在包裹层上，占位就与**内容生命周期解耦**：dispose 后该
            //   item 仍占 174×254dp（254 = 8 内边距 + 174 封面 + 7 + 19×2 两行标题 + 3 + 14 播放量
            //   + 8 内边距，即两行标题时也够、播放量不再溢出；详见 `CollectionCard`）。⚠ 宽按首卡 246
            //   / 其余 174 区分（与旧布局一致）；高用固定 254 占位，不**硬填** `CollectionCard` 的
            //   内容高度（标题 `maxLines=2` 行数不固定，硬填会裁字）。
            val cardWidth = when {
                large -> 278.dp
                index == 0 -> 246.dp
                else -> 174.dp
            }
            val cardHeight = if (large) 320.dp else 254.dp
            Box(
                Modifier
                    .animateItem()
                    .size(cardWidth, cardHeight)
                    .onGloballyPositioned { cardBounds = it.boundsInRootUnclipped() },
            ) {
                DiscoveryCardVisibility(
                    collection = collection,
                    selectedCollectionKey = selectedCollectionKey,
                    modifier = Modifier.size(cardWidth, cardHeight),
                    // 只有首页「卡片展开」这一路（cardCorner != null）保持卡片在场：
                    // 它没有 flying 封面，卡片全程被详情页窗口按几何遮住，不需要淡出。
                    keepVisible = cardCorner != null,
                ) {
                        CollectionCard(
                            value = collection,
                            modifier = Modifier,
                            onClick = {
                                onCardBounds?.invoke(collection, artworkBounds)
                                onCardRect?.invoke(collection, cardBounds)
                                onSelect(collection)
                            },
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = this,
                            cardCorner = cardCorner,
                            onArtworkBounds = if (cardCorner != null) {
                                { artworkBounds = it }
                            } else {
                                null
                            },
                            artworkHidden = sourceArtworkHiddenKey != null &&
                                collection.key == sourceArtworkHiddenKey,
                            cardHiddenProvider = if (
                                sourceCardHidden != null && collection.key == sourceCardHiddenKey
                            ) {
                                sourceCardHidden
                            } else {
                                null
                            },
                            textAlphaProvider = if (
                                cardTextAlphaProvider != null && collection.key == cardTextAlphaKey
                            ) {
                                cardTextAlphaProvider
                            } else {
                                null
                            },
                            large = large,
                        )
                }
            }
        }
    }
}

@Composable
private fun ThreeLineSongCarousel(values: List<DiscoveryTrack>, onSelect: (DiscoveryTrack) -> Unit) {
    val window = rememberMeloXWindowInfo()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(values.chunked(3), key = { group -> group.joinToString("-") { it.key } }) { group ->
            Column(
                modifier = Modifier.width(if (window.supportsTwoPane) 390.dp else 320.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                group.forEach { track -> SongRow(track) { onSelect(track) } }
            }
        }
    }
}

@Composable
private fun CollectionGrid(
    values: List<DiscoveryCollection>,
    onSelect: (DiscoveryCollection) -> Unit,
    selectedCollectionKey: String? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    state: LazyGridState = rememberLazyGridState(),
    contentTopPadding: Dp = 0.dp,
    // 🔴 2026-11-16（用户：「发现页的分类栏不再固定显示，而是可以被上滑消失」）：
    //   大标题 + 分类栏改为**列表头部 item**（随内容滚走），不再做固定覆盖层。
    //   官方 glasmio GlasmioPinnedListPage 同构（大标题在列表内滚 + 顶部窄 scrim）。
    header: (androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit)? = null,
    // 🔴 2026-12-17：卡片展开参数链（其他音源发现页用）。全默认 null ⇒ 既有调用点行为不变。
    cardCorner: Dp? = null,
    onCardBounds: ((DiscoveryCollection, Rect) -> Unit)? = null,
    onCardRect: ((DiscoveryCollection, Rect) -> Unit)? = null,
    sourceArtworkHiddenKey: String? = null,
    /**
     * 点击时把**这张卡封面的真实圆角**报给 host。
     *
     * ⚠ 为什么必须上报而不是共用 `cardCorner`：网格里 hero 卡是
     *   `MeloXShapes.largeCard`（28dp）、普通卡是 14dp —— 一个值套不到两种卡。
     *   传错的话 e=0 那一帧窗口圆角 ≠ 卡片圆角，读起来是形状跳了一下。
     */
    onCardCorner: ((DiscoveryCollection, Dp) -> Unit)? = null,
) {
    val window = rememberMeloXWindowInfo()
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Fixed(window.gridColumns),
        contentPadding = PaddingValues(start = window.gutter, end = window.gutter, top = contentTopPadding, bottom = 146.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        header?.invoke(this)
        values.firstOrNull()?.let { hero ->
            item(key = "hero-${hero.key}", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                // 封面 / 整卡矩形：`onGloballyPositioned` 每次布局后刷新，点击时直接取。
                var heroArtworkBounds by remember(hero.key) { mutableStateOf(Rect.Zero) }
                var heroCardBounds by remember(hero.key) { mutableStateOf(Rect.Zero) }
                // ⚠ 同 `CollectionRow`：占位高度打在 `AnimatedVisibility` 外面的 `Box` 上，
                //   避免 exit dispose 后该 item 高度塌成 0、整排 section 上移。231dp 与标准卡一致。
                Box(
                    Modifier.animateItem().fillMaxWidth().height(231.dp)
                        .onGloballyPositioned { heroCardBounds = it.boundsInRootUnclipped() },
                ) {
                    DiscoveryCardVisibility(
                        collection = hero,
                        selectedCollectionKey = selectedCollectionKey,
                        modifier = Modifier.fillMaxWidth().height(231.dp),
                        // 卡片展开那一路保持卡片在场（没有 flying 封面，全程被窗口按几何遮住）。
                        keepVisible = cardCorner != null,
                    ) {
                        HeroCollectionCard(
                            value = hero,
                            onClick = {
                                onCardBounds?.invoke(hero, heroArtworkBounds)
                                onCardRect?.invoke(hero, heroCardBounds)
                                // hero 卡视觉圆角恒为 `MeloXShapes.largeCard`（28dp）。
                                onCardCorner?.invoke(hero, MeloXHeroCardCornerDp)
                                onSelect(hero)
                            },
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = this,
                            cardCorner = cardCorner,
                            onArtworkBounds = if (cardCorner != null) {
                                { heroArtworkBounds = it }
                            } else {
                                null
                            },
                            artworkHidden = sourceArtworkHiddenKey != null &&
                                hero.key == sourceArtworkHiddenKey,
                        )
                    }
                }
            }
        }
        items(values.drop(1), key = DiscoveryCollection::key) { collection ->
            var gridArtworkBounds by remember(collection.key) { mutableStateOf(Rect.Zero) }
            var gridCardBounds by remember(collection.key) { mutableStateOf(Rect.Zero) }
            // ⚠ 同 `CollectionRow`：占位高度打在 `AnimatedVisibility` 外面的 `Box` 上，
            //   exit dispose 后该 item 仍占 254dp，下方 section 不再上跳（详见 `CollectionRow` 注释）。
                Box(
                    Modifier.animateItem().fillMaxWidth().height(254.dp)
                        .onGloballyPositioned { gridCardBounds = it.boundsInRootUnclipped() },
                ) {
                DiscoveryCardVisibility(
                    collection = collection,
                    selectedCollectionKey = selectedCollectionKey,
                    modifier = Modifier.fillMaxWidth().height(254.dp),
                    keepVisible = cardCorner != null,
                ) {
                    CollectionCard(
                            value = collection,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                onCardBounds?.invoke(collection, gridArtworkBounds)
                                onCardRect?.invoke(collection, gridCardBounds)
                                // 网格普通卡的视觉圆角 = `RoundedCornerShape(14.dp)`。
                                onCardCorner?.invoke(collection, MeloXGridCardCornerDp)
                                onSelect(collection)
                            },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = this,
                        cardCorner = cardCorner,
                        onArtworkBounds = if (cardCorner != null) {
                            { gridArtworkBounds = it }
                        } else {
                            null
                        },
                        artworkHidden = sourceArtworkHiddenKey != null &&
                            collection.key == sourceArtworkHiddenKey,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroCollectionCard(
    value: DiscoveryCollection,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    // 🔴 2026-12-17：与 `CollectionCard` 同款三件套（卡片展开入口用）。
    //   非 null = 走「卡片展开成全屏」：本卡不挂共享元素，封面就是普通图；
    //   整页 morph 由详情页按 `onArtworkBounds` 报上来的封面矩形自己做。
    //   null = 老路径（sharedElement 只飞封面），既有调用点行为不变。
    cardCorner: Dp? = null,
    onArtworkBounds: ((Rect) -> Unit)? = null,
    artworkHidden: Boolean = false,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(if (rememberMeloXWindowInfo().supportsTwoPane) 2.9f else 1.75f)
            .clip(MeloXShapes.largeCard)
            .clickable(onClick = onClick),
    ) {
        // 🔴🔴 2026-11-16 凌晨（用户：「发现页的推荐那一栏，下面会有白块」，静态根治）：
        //   ⛔ hero 此前**没有占位底**：封面 AsyncImage 加载中/失败时区域 = 透明，
        //   ⇒ 露页面白底（浅色主题）= 真机白带实锤（历次截图白带全部落在
        //   「头部底边 533px 之下、hero 卡 533-1140px 区间内」，vision 两次确认
        //   「hero 的图没画出来：白 + 底部黑渐变」）。
        //   不透明占位底**常驻**：加载中/失败时显示主题 surfaceVariant（浅色=浅灰，
        //   深色=深灰），封面加载成功后完全盖住它。永远不再露纯白。
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        AsyncImage(
            thumbnailArtwork(value.artworkUrl),
            null,
            contentScale = ContentScale.Crop,
            // 🔴 同步修 hero 卡：外层 Box 的 largeCard 圆角不随共享子树进 overlay，
            //   给内层 AsyncImage 自身也挂一份 clip，飞行/落定时都带圆角（与长卡片同修法）。
            modifier = Modifier
                .then(
                    // 卡片展开入口：不挂共享元素（整页 morph 由详情页自己做），
                    // 改为把封面的 root 矩形报给 host 当展开起点。
                    if (cardCorner == null) {
                        Modifier.meloXDiscoverySharedArtwork(
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            key = discoveryCollectionArtworkSharedKey(value),
                        )
                    } else if (onArtworkBounds != null) {
                        Modifier.onGloballyPositioned { onArtworkBounds(it.boundsInRootUnclipped()) }
                    } else {
                        Modifier
                    },
                )
                .fillMaxSize()
                .clip(MeloXShapes.largeCard)
                // 展开/收回动画期间藏掉封面，避免屏幕上出现两份同图。
                .graphicsLayer { alpha = if (artworkHidden) 0f else 1f },
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .82f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            Text(stringResource(R.string.home_featured_this_week), color = Color.White.copy(alpha = .72f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(value.title, color = Color.White, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            (value.description ?: value.creatorName).takeIf(String::isNotBlank)?.let { Text(it, color = Color.White.copy(alpha = .72f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun CollectionCard(
    value: DiscoveryCollection,
    modifier: Modifier,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    // 非 null = 「卡片展开成全屏」入口（首页）：本卡不再挂共享元素，封面就是普通图；
    // 整页 morph 由详情页按 `onArtworkBounds` 报上来的封面矩形自己做（见
    // `MeloXPlaylistDetailScreen` 的 cardExpandStartBounds）。
    // null = 老路径（sharedElement 只飞封面），发现页/搜索保持原样。
    cardCorner: Dp? = null,
    // 封面的屏幕矩形（root 坐标）—— 卡片展开动画的起点。只在 cardCorner != null 时使用。
    onArtworkBounds: ((Rect) -> Unit)? = null,
    /**
     * 动画期间**不画封面**（只留一块同形状的占位面）。
     *
     * 为什么需要：首页「卡片展开成全屏」这条路，展开窗口（详情页封面）从**源卡封面矩形**
     * 原位长到 hero。窗口一离开原位，源卡上那张同样的封面就露出来了 ⇒ 屏幕上同时有两份
     * 一模一样的封面在动，一眼穿帮（2026-11-09 录屏实测）。
     * 藏掉源卡封面、留一块圆角占位，读起来才是「这张封面从卡里被提起来」。
     * ⚠ 只在**展开/收回动画进行中**为 true；`e = 0` 那帧窗口正好盖住占位面，看不见切换。
     */
    artworkHidden: Boolean = false,
    // 2026-12-17：降级收回飞行源卡期间**整张卡隐藏**（不是只藏封面）—— 避免屏幕上
    // 同时出现「首页原位一张 + 飞行一张」两个源卡；e=0 矩形重合的同帧放回。
    // ⚠ 在 layer 阶段读，不触发重组。
    cardHiddenProvider: (() -> Boolean)? = null,
    // 2026-12-17：文字块（标题 + 播放量）的不透明度 —— 降级收回飞行途中为 0，
    //   落定后淡入；layer 阶段读 ⇒ 淡入不重组。
    textAlphaProvider: (() -> Float)? = null,
    // 上游 0.7.5：sonify 外观下的大卡尺寸。
    large: Boolean = false,
) {
    Column(
        modifier
            .graphicsLayer {
                alpha = if (cardHiddenProvider?.invoke() == true) 0f else 1f
            }
            .clickable(onClick = onClick)
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(8.dp),
    ) {
        val artworkShape = RoundedCornerShape(cardCorner ?: if (large) 20.dp else 14.dp)
        // Keep the card visually complete while remote artwork is loading.
        // Without a stable surface, the fixed image slot becomes a blank hole
        // and the title appears detached from its card on slower networks.
        // 🔴 2026-10-16 修「返回时直角再变圆角」：原本 `sharedElement` + `clip` 都挂在外层 Box 上，
        //   飞行/落定期间 `renderInOverlayDuringTransition` 把共享内容画进 overlay，外层 Box 的
        //   clip 不随共享子树进 overlay ⇒ 一镜到底过程中封面是直角，落定才变圆角。
        //   照 LibraryScreen（推荐歌单 morph 正常）的写法：把 `sharedElement` + `clip` 都挪到
        //   内层 `AsyncImage` 自身上，共享元素飞行时也带圆角，消除直角帧。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (large) 228.dp else 174.dp)
                .then(
                    if (onArtworkBounds != null) {
                        // ⚠ 必须用「不裁剪」的矩形：这张卡在横向列表里可能只露一半，
                        //   `boundsInRoot()` 会把露到屏幕外的那半截裁掉 ⇒ 展开锚点错位。
                        //   见 `boundsInRootUnclipped` 的 KDoc。
                        Modifier.onGloballyPositioned { onArtworkBounds(it.boundsInRootUnclipped()) }
                    } else {
                        Modifier
                    },
                ),
        ) {
            // 展开入口（cardCorner != null）不挂共享元素：整页 morph 由详情页自己做，
            // 两端都挂共享元素会变成「封面飞 + 整页缩放」两条动效叠在一起。
            val artworkModifier = if (cardCorner == null) {
                Modifier.meloXDiscoverySharedArtwork(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    key = discoveryCollectionArtworkSharedKey(value),
                )
            } else {
                Modifier
            }
            // 🔴 占位底与封面**都必须常驻组合**（2026-11-09，修「返回时闪一下」）。
            //   旧写法是 `if (artworkHidden) 占位面 else AsyncImage`：切回 `AsyncImage`
            //   那一帧等价于**重新创建**它 ⇒ Coil 要重新取图 + 重新上传纹理，
            //   返回落定后实测有 **2 帧**整块空白（录屏 rc/093、094，第 095 帧才恢复封面）。
            //   现在占位底永远垫在下面、封面只切换**合成 alpha** ⇒ 位图与纹理全程在位，
            //   alpha 回 1 的那一帧立刻就有画面。
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(artworkShape)
                    // 🔴 2026-11-16 凌晨（用户：「推荐那一栏下面有白块」静态根治）：
                    //   原 `.07` 半透明底在浅色主题下 ≈ 纯白 ≠ 主题卡片色，多卡同时在
                    //   加载/失败时连成白带（真机白带 y=548-616/748-944 全宽实锤，
                    //   vision 确认「hero 图没画出来 = 白 + 底部黑字」）。
                    //   改**不透明 surfaceVariant**：加载中/失败显示主题灰，封面就位后盖住。
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            AsyncImage(
                thumbnailArtwork(value.artworkUrl),
                null,
                contentScale = ContentScale.Crop,
                modifier = artworkModifier
                    .fillMaxSize()
                    .then(
                        if (cardCorner == null) {
                            // 发现页 / 搜索页的 sharedElement 一镜到底：逐字保持原写法。
                            Modifier.clip(artworkShape)
                        } else {
                            // 首页卡片展开路径：圆角与「隐藏」合成在**同一个** layer 上
                            // （`Modifier.clip` 本身就是 clip=true 的 graphicsLayer，
                            //  再叠一个 alpha layer 是白多一层）。
                            Modifier.graphicsLayer {
                                alpha = if (artworkHidden) 0f else 1f
                                shape = artworkShape
                                clip = true
                            }
                        },
                    ),
            )
        }
        // 标题 + 播放量占满封面下的剩余高度：播放量用 `weight` 钉在卡片底部，
        // 标题最多两行（超出在自身内省略号）。这样两行标题时播放量也不会溢出到卡片外、
        // 被下一行卡片盖住（修复「播放量行下半被裁切」）。外层格子高度已从 231 提到
        // 254，给两行标题 + 播放量留出整块空间，内容不再超出格子。
        Column(
            Modifier
                .weight(1f)
                .graphicsLayer { alpha = textAlphaProvider?.invoke() ?: 1f },
        ) {
            Text(
                value.title,
                modifier = Modifier.padding(top = 7.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontSize = if (large) 17.sp else 15.sp,
                lineHeight = if (large) 22.sp else 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            if (MeloXSettingsRuntime.showPlaylistPlayCount && value.playCount > 0L) {
                Text(
                    "${compactCount(value.playCount)} 次播放",
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .42f),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
    }
}

private fun discoveryCollectionArtworkSharedKey(collection: DiscoveryCollection): String =
    "discovery-collection-artwork-${collection.key}"

/**
 * 首页歌单卡「展开成全屏」的**起始**圆角（列表里那张卡的封面圆角）。
 *
 * 源卡一端只用到这个常量（它在 350ms 内 alpha→0，逐帧圆角肉眼看不见）；
 * 详情根按 `cardExpandProgress` 走三段规则（见 `MeloXPlaylistDetailScreen` 的 morph 注释）：
 * ① 起点 = 本值；② 上半程**线性放大**到系统屏幕圆角；③ 过半后保持系统圆角，
 * 铺平结束那一帧**立刻直角**。所以本值只决定「起飞的样子」，不再参与后续插值。
 */
private const val MeloXHomeCardCornerDp = 14f

/** AM（Sonify）外观首页歌单卡封面的圆角（`SonifyCollectionCard` 里的 7dp）。 */
private const val MeloXSonifyCardCornerDp = 7f

/**
 * 「等详情页 hero 封面就位」的**最长**等待（ms）。
 *
 * 展开动画要等 hero 的封面位图能画了再开始（否则开头几帧是占位灰），但绝不能无限等：
 * 封面加载失败 / 没有封面 / 回调丢失时，最多等这么久就照常开始。
 * 正常情况是内存缓存命中，1~2 帧就有结果，这个上限实际碰不到。
 */
private const val MeloXExpandArtworkWaitMillis = 200L

/**
 * 把列表卡片封面挂到宿主顶层的 SharedTransitionLayout 上，使首页/发现页
 * 打开歌单时封面能从卡片位置一镜到底地 morph 到详情 hero。
 * key 带 [DiscoveryCollection.key] 前缀：同一个首页里不同 block 可能含
 * 同一歌单，裸 id 会在同一作用域内撞 key。
 * scope 为空（尚未接入共享元素的宿主）时原样返回，不影响常规渲染。
 */
@Composable
@OptIn(ExperimentalSharedTransitionApi::class)
private fun Modifier.meloXDiscoverySharedArtwork(
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    key: String,
): Modifier {
    if (LocalMeloXListDetail.current || sharedTransitionScope == null || animatedVisibilityScope == null) return this
    return with(sharedTransitionScope) {
        this@meloXDiscoverySharedArtwork.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedVisibilityScope,
            // ⚠ 必须显式传：默认是渐近弹簧，会「追动靶」并在整页滑入结束的瞬间被硬切补齐
            //   —— 用户报的「最后一帧横移调整位置」。见 [MeloXPageBoundsTransform] 的完整推导。
            boundsTransform = MeloXPageBoundsTransform,
            // 过渡期间封面留在共享 overlay 层，避免被列表/详情的裁剪吃掉。
            renderInOverlayDuringTransition = true,
            zIndexInOverlay = 1f,
        )
    }
}

private fun compactCount(value: Long): String = when {
    value >= 100_000_000L -> "%.1f亿".format(value / 100_000_000.0)
    value >= 10_000L -> "%.1f万".format(value / 10_000.0)
    else -> value.toString()
}

@Composable
private fun SongRow(
    song: DiscoveryTrack,
    // ⚠ 2026-10-16：可选前景色。默认 null ⇒ 标题沿用 `LocalContentColor`、副标题沿用
    //   `MaterialTheme.colorScheme.onBackground`，**与改动前逐像素一致**（其余调用点零影响）。
    //   只有铺了 artwork 驱动背景的排行榜详情才传 `foreground`，保证亮 / 暗背景下都可读。
    contentColor: Color? = null,
    onClick: () -> Unit,
) {
    val artworkShape = RoundedCornerShape(9.dp)
    val titleColor = contentColor ?: Color.Unspecified
    val subtitleColor = (contentColor ?: MaterialTheme.colorScheme.onBackground).copy(alpha = .48f)
    Row(
        Modifier
            .fillMaxWidth()
            .height(66.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(artworkShape),
        ) {
            AsyncImage(thumbnailArtwork(song.artworkUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, color = titleColor)
            Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = subtitleColor, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DiscoveryCollectionDetail(
    collection: DiscoveryCollection,
    onBack: () -> Unit,
    // 由首页/发现页 host 透传：与列表卡片处于同一 SharedTransitionLayout
    // 作用域、并用同一个 key，才能把封面一镜到底地 morph 到详情 hero。
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    artworkSharedKey: String? = null,
    // 首页「卡片展开成全屏」的起始圆角；非 null ⇒ 详情根走 sharedBounds（不滑入）。
    // 发现页 / 搜索等其他入口不传，保持原来的「封面飞行 + 整页推入」。
    cardExpandCorner: Dp? = null,
    // 展开进度 0→1，只在详情页的 layer 更新阶段被读取（不给则视为已完成）。
    cardExpandProgress: () -> Float = { 1f },
    // 源卡封面的屏幕矩形（root 坐标）—— 展开动画的起点。
    cardExpandStartBounds: Rect? = null,
    // hero 封面位图就绪 —— host 收到后才让展开进度从 0 开始走（否则开头几帧是占位灰）。
    onExpandArtworkReady: (() -> Unit)? = null,
    // 降级路径开关（返回时封面已滚出可见区）⇒ host 要把源卡封面放出来做交叉淡化。
    onExpandFallbackChanged: ((Boolean) -> Unit)? = null,
) {
    // 🔴 2026-12-14（用户：「进入歌单页和其他有返回按钮的界面，顶部 tab 也该隐藏」）：
    //   首页 / 发现页点卡片进来的详情（歌单 / 每日推荐 / 热歌榜 / 私人雷达…）都是
    //   **页面内组件**，不进 `detailPaneState.pages` ⇒ 横屏顶部 tab 栏要靠这条计数通道
    //   才知道「现在停在带返回键的子页」。本函数只在详情打开期间组合，离开即 exit。
    DisposableEffect(Unit) {
        MeloXNestedPageBus.enter()
        onDispose { MeloXNestedPageBus.exit() }
    }
    when (collection) {
        is DiscoveryCollection.Netease -> {
            MeloXUnifiedPlaylistDetailScreen(
                playlist = collection.playlist,
                onBack = onBack,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                artworkSharedKey = artworkSharedKey,
                cardExpandCorner = cardExpandCorner,
                cardExpandProgress = cardExpandProgress,
                cardExpandStartBounds = cardExpandStartBounds,
                onExpandArtworkReady = onExpandArtworkReady,
                onExpandFallbackChanged = onExpandFallbackChanged,
            )
            return
        }
        is DiscoveryCollection.ProviderPlaylist -> {
            MeloXUnifiedPlaylistDetailScreen(
                playlist = MeloXLegacyUiBridge.playlist(collection.playlist),
                onBack = onBack,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                artworkSharedKey = artworkSharedKey,
                cardExpandCorner = cardExpandCorner,
                cardExpandProgress = cardExpandProgress,
                cardExpandStartBounds = cardExpandStartBounds,
                onExpandArtworkReady = onExpandArtworkReady,
                onExpandFallbackChanged = onExpandFallbackChanged,
            )
            return
        }
        is DiscoveryCollection.ProviderRanking -> Unit
    }
    val context = LocalContext.current.applicationContext
    var refreshVersion by rememberSaveable(collection.key) { mutableStateOf(0) }
    var tracks by rememberRetainedPageState(collection.key, refreshVersion) { mutableStateOf<List<DiscoveryTrack>?>(null) }
    var error by remember(collection.key) { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)

    // ⚠ 2026-10-16：排行榜详情此前是「裸 LazyColumn」—— **整页没有任何背景**。
    //   2026-12-18 起整条裸列表已删除（改为始终走统一详情页，背景/可读性层/展开几何
    //   全部由 `MeloXPlaylistDetailScreen` 负责）⇒ 原来这里的 palette / foreground
    //   两个变量随之失去消费者，一并移除。
    LaunchedEffect(collection.key, refreshVersion) {
        if (tracks != null) return@LaunchedEffect
        tracks = null
        error = null

        runCatching {
            withContext(Dispatchers.IO) {
                val ranking = (collection as DiscoveryCollection.ProviderRanking).ranking
                val provider = MeloXMusicProviders.create(context)[ranking.id.sourceId] ?: error("音源不可用：${ranking.id.sourceId.value}")
                val capability = provider as? RankingCapability
                    ?: throw IllegalStateException("${ranking.id.sourceId.displayName} 当前不提供排行榜详情")
                loadAllMusicPages(key = { it.id }) { page ->
                    capability.rankingTracks(ranking, page = page, pageSize = 150)
                }.map { DiscoveryTrack.Provider(it) }
            }
        }.onSuccess { tracks = it }
            .onFailure { error = it.message ?: "内容加载失败" }
    }

    // 🔴🔴 2026-12-18：排行榜**始终**走统一详情页（原来 `tracks?.let{…}` 只在加载完才走，
    //   加载期间落到下面的裸 `LazyColumn` —— 那条路没有窗口几何，而 host 侧已经开启卡片展开
    //   ⇒ 加载期整屏直出、随后才缩回卡片再长大 = 用户报的「跳动」）。
    //   现在加载期也交给统一详情页（`songs` 传空），几何/圆角/封面锚点全部由那一套负责，
    //   与歌单详情逐像素同源；`providedSongs` 为空时它自己就是加载态。
    run {
        val ranking = (collection as DiscoveryCollection.ProviderRanking).ranking
        MeloXUnifiedSongListDetailScreen(
            playlist = NeteasePlaylistSummary(
                id = ranking.id.hashCode().toLong(),
                name = collection.title,
                coverUrl = collection.artworkUrl,
                creatorName = collection.creatorName,
                description = collection.description,
                trackCount = tracks?.size ?: 0,
            ),
            songs = tracks.orEmpty()
                .mapNotNull { (it as? DiscoveryTrack.Provider)?.track }
                .map(MeloXLegacyUiBridge::track),
            onBack = onBack,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            artworkSharedKey = artworkSharedKey ?: discoveryCollectionArtworkSharedKey(collection),
            source = ranking.id.sourceId.builtIn,
            onRefresh = { refreshVersion++ },
            // 🔴 2026-12-18（用户：「qq音乐和其他音乐的排行榜进入会丢失动画」）：
            //   根因就在这里 —— host 侧（首页/发现页）已经开启了卡片展开
            //   （卡片藏封面 + 背景页缩小 + 等 hero 就绪），但排行榜这条详情**没接**
            //   展开参数 ⇒ 详情页不会画窗口几何、也不会回调 `onExpandArtworkReady`
            //   ⇒ 表现为「背景缩了、窗口没长」的跳动 + 进入动画丢失。
            //   参数链在 `MeloXUnifiedSongListDetailScreen` 里早已具备（透传给
            //   `MeloXPlaylistDetailScreen`），只是这里漏传。
            cardExpandCorner = cardExpandCorner,
            cardExpandProgress = cardExpandProgress,
            cardExpandStartBounds = cardExpandStartBounds,
            onExpandArtworkReady = onExpandArtworkReady,
            onExpandFallbackChanged = onExpandFallbackChanged,
        )
        return
    }

}

private fun playDiscoveryQueue(
    context: android.content.Context,
    tracks: List<DiscoveryTrack>,
    selected: DiscoveryTrack,
) {
    when (selected) {
        is DiscoveryTrack.Netease -> {
            val songs = tracks.mapNotNull { (it as? DiscoveryTrack.Netease)?.song }
            PlaybackCommands.playQueue(context, songs, selected.song.id)
        }
        is DiscoveryTrack.Provider -> {
            val providerTracks = tracks.mapNotNull { (it as? DiscoveryTrack.Provider)?.track }
            ProviderPlaybackCommands.playQueue(context, providerTracks, selected.track.id)
        }
    }
}

@Composable
private fun EmptyOrLoading(loading: Boolean, error: String?, onRetry: () -> Unit) {
    // ⚠必须用「可滚动的」LazyColumn，不能是纯 Box：PullToRefreshBox 只能从子滚动容器的
    // overscroll 里拿到下拉手势，纯 Box 完全不可滚动 ⇒ 空态/失败态下拉彻底失效，用户
    // 连「拉一下重试」都做不到（看起来就是「下拉没反应」）。内容不足一屏时 LazyColumn
    // 仍会把多余的滚动量交给父级，所以这只是恢复可下拉性，视觉与原来一致（居中）。
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            if (loading) CircularProgressIndicator(color = Accent)
            else Column(
                modifier = Modifier.padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(if (error == null) R.string.melox_state_empty else R.string.message_load_failed),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .72f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                if (error != null) {
                    androidx.compose.material3.TextButton(onClick = onRetry) {
                        Text(stringResource(R.string.account_retry))
                    }
                }
            }
        }
    }
}

private suspend fun MusicProvider.catalogFeed(home: HomeFeedCapability, lists: Int, songs: Int, charts: Int): MusicHomeFeed {
    if (sourceId.builtIn != null || supports(MusicCapability.HomeRecommendations)) return home.homeFeed(lists, songs, charts)
    return MusicHomeFeed(
        recommendedPlaylists = if (supports(MusicCapability.Playlists)) (this as PlaylistCatalogCapability).playlists(1, lists).items else emptyList(),
        rankings = if (supports(MusicCapability.Rankings)) (this as RankingCatalogCapability).rankings(1, charts).items else emptyList(),
    )
}
