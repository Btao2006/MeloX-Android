package com.lladlam.melox.ui.search

import com.lladlam.melox.core.network.originalArtwork
import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.plugin.PluginUiEntries
import com.lladlam.melox.ui.state.rememberRetainedPageState

import com.lladlam.melox.ui.layout.LocalMeloXListDetail
import com.lladlam.melox.ui.layout.rememberMeloXDetailSelection
import com.lladlam.melox.ui.library.MeloXProviderArtistDetailScreen

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.lladlam.melox.core.network.thumbnailArtwork
import com.lladlam.melox.R
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.download.MeloXProviderDownloadStore
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.AlbumCapability
import com.lladlam.melox.core.music.provider.ArtistCapability
import com.lladlam.melox.core.music.provider.CatalogSearchCapability
import com.lladlam.melox.core.music.provider.HomeFeedCapability
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.loadAllPlaylistTracks
import com.lladlam.melox.core.music.provider.loadAllAlbumTracks
import com.lladlam.melox.core.music.provider.loadAllArtistTracks
import com.lladlam.melox.core.music.provider.MusicProviderSelectionStore
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.provider.UnifiedMusicService
import com.lladlam.melox.core.network.MeloXSearchKind
import com.lladlam.melox.core.network.NeteaseFavoriteSync
import com.lladlam.melox.core.network.MeloXSearchMediaItem
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.core.provider.netease.LegacyNeteaseSearch
import com.lladlam.melox.core.provider.netease.neteaseSearchPageWithNativeFallback
import com.lladlam.melox.core.network.NeteaseMusicOperationsClient
import com.lladlam.melox.core.network.NeteaseUniversalSearchClient
import com.lladlam.melox.playback.PlaybackCommands
import com.lladlam.melox.playback.ProviderPlaybackCommands
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.animation.MeloXMotion
import com.lladlam.melox.ui.animation.MeloXPageSpec
import com.lladlam.melox.ui.animation.MeloXPageBoundsTransform
import com.lladlam.melox.ui.MeloXInterruptiblePage
import com.lladlam.melox.ui.animation.meloXSettledMillis
import com.lladlam.melox.ui.meloXPageRecede
import com.lladlam.melox.ui.account.MeloXAccountActivity
import com.lladlam.melox.ui.collection.MeloXCollectionDetailActivity
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.MeloXTopBlurPlainLift
import com.lladlam.melox.ui.glass.MeloXShapes
import com.lladlam.melox.ui.glass.MeloXTypography
import com.lladlam.melox.ui.glass.meloXContentSurface
import com.lladlam.melox.ui.glass.MeloXIosTopBar
import com.lladlam.melox.ui.glass.MeloXActionIcon
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXSystemColors
import com.lladlam.melox.ui.glass.meloXScrollEdgeContentFade
import com.lladlam.melox.ui.glass.meloXTopFadeBackdrop
import com.lladlam.melox.ui.glass.rememberMeloXHeaderCollapse
import com.lladlam.melox.ui.glass.rememberMeloXHeaderScrollEdge
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition
import io.github.neoruaa.glasmio.glass.progressiveBlurBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSwipeActionsState
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import com.lladlam.melox.ui.glass.glasmio.MeloXGlasmioSearchField
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import androidx.compose.ui.text.input.TextFieldValue
import com.lladlam.melox.ui.glass.MeloXSwipeAction
import com.lladlam.melox.ui.podcast.MeloXPodcastScreen
import com.lladlam.melox.ui.library.MeloXUnifiedPlaylistDetailScreen
import com.lladlam.melox.ui.library.MeloXUnifiedProviderAlbumDetailScreen
import com.lladlam.melox.core.music.provider.MeloXLegacyUiBridge
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.meloXEdgeOverscrollHaptic
import com.lladlam.melox.ui.settings.MeloXSwipeFullAction
import com.lladlam.melox.ui.player.MeloXSongActionsOverlay
import com.lladlam.melox.ui.layout.rememberMeloXWindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchBackAction { ClearOverlay, ClearQuery, SwitchToHome }

data class MeloXSearchLaunch(val query: String, val kind: MeloXSearchKind, val nonce: Long = System.nanoTime())
object MeloXSearchLaunchBus {
    var request by mutableStateOf<MeloXSearchLaunch?>(null)
        private set
    fun post(query: String, kind: MeloXSearchKind) { request = MeloXSearchLaunch(query, kind) }
    fun consume(request: MeloXSearchLaunch) { if (this.request == request) this.request = null }
}

private val SearchAccent = MeloXSystemColors.Blue

// 详情覆盖层过渡的收尾余量：动画时长之外再留一点，等 sharedElement 的 overlay
// 层真正收干净，再解锁并放开卡片。给少了会在切换瞬间看到 overlay 残影。
private const val OverlayTransitionSettleMillis = 60L
// 整页子页推入的收尾余量（2026-10-09）。推入弹簧是 ζ=1、k=800（ω≈28.3）⇒ 1px 收敛
// ≈0.27~0.34s、标称 350ms；再留 80ms 确保「组合真页面」发生在动画**完全落定之后**，
// 不会和最后几帧抢 UI 线程。⚠ 走 `meloXSettledMillis` ⇒ 自动跟随系统动画缩放。
private const val SubPageComposeSettleMillis = 80L
// Preserve provider query keys when the display language changes.
private val SearchCategories = linkedMapOf(
    "排行榜" to R.string.browse_music_charts,
    "播客" to R.string.browse_music_podcasts,
    "华语" to R.string.browse_music_mandarin,
    "欧美" to R.string.browse_music_western,
    "日语" to R.string.browse_music_japanese,
    "韩语" to R.string.browse_music_korean,
    "粤语" to R.string.browse_music_cantonese,
    "流行" to R.string.browse_music_pop,
    "摇滚" to R.string.browse_music_rock,
    "民谣" to R.string.browse_music_folk,
    "电子" to R.string.browse_music_electronic,
    "说唱" to R.string.browse_music_rap,
    "R&B/Soul" to R.string.browse_music_rbsoul,
    "古典" to R.string.browse_music_classical,
    "ACG" to R.string.browse_music_acg,
    "影视原声" to R.string.browse_music_scores,
    "学习" to R.string.browse_music_study,
    "工作" to R.string.browse_music_work,
    "放松" to R.string.browse_music_relax,
    "夜晚" to R.string.browse_music_night,
)

@Composable
private fun categoryLabel(key: String): String =
    SearchCategories[key]?.let { stringResource(it) } ?: key

private sealed interface ProviderSearchDestination {
    val source: com.lladlam.melox.core.music.model.SourceId
    val key: String
    val kind: MeloXSearchKind
    val title: String
    val subtitle: String
    val artworkUrl: String?

    data class Playlist(val value: MusicPlaylistSummary) : ProviderSearchDestination {
        override val source = value.id.sourceId
        override val key = "playlist:${source.value}:${value.id.value}"
        override val kind = MeloXSearchKind.Playlists
        override val title = value.title
        override val subtitle = value.creatorName.orEmpty()
        override val artworkUrl = value.artworkUrl
    }

    data class Album(val value: MusicAlbumSummary) : ProviderSearchDestination {
        override val source = value.id.sourceId
        override val key = "album:${source.value}:${value.id.value}"
        override val kind = MeloXSearchKind.Albums
        override val title = value.title
        override val subtitle = value.artists.joinToString(" / ") { it.name }
        override val artworkUrl = value.artworkUrl
    }

    data class Artist(val value: MusicArtistSummary) : ProviderSearchDestination {
        override val source = value.id.sourceId
        override val key = "artist:${source.value}:${value.id.value}"
        override val kind = MeloXSearchKind.Artists
        override val title = value.name
        override val subtitle = buildList {
            value.songCount?.let { add("$it 首歌曲") }
            value.albumCount?.let { add("$it 张专辑") }
        }.joinToString(" · ")
        override val artworkUrl = value.artworkUrl
    }
}

private sealed interface SearchDetailDestination {
    val key: String
    val kind: MeloXSearchKind
    val title: String
    val subtitle: String
    val artworkUrl: String?

    data class Netease(val value: MeloXSearchMediaItem) : SearchDetailDestination {
        override val key = "netease:${value.kind}:${value.id}"
        override val kind = value.kind
        override val title = value.title
        override val subtitle = value.subtitle
        override val artworkUrl = value.artworkUrl
    }

    data class Provider(val value: ProviderSearchDestination) : SearchDetailDestination {
        override val key = value.key
        override val kind = value.kind
        override val title = value.title
        override val subtitle = value.subtitle
        override val artworkUrl = value.artworkUrl
    }
}

/**
 * 有没有可 morph 的 hero 封面 —— 决定这个目的地走「带一镜到底的详情覆盖层」还是
 * 「整页子页面」。
 *
 * 网易云专辑/歌手/播客根本不会走到这里（它们在 `SearchMediaResults` 里直接
 * `MeloXCollectionDetailActivity.launch`，是另一个 Activity）；provider 歌手详情
 * 只有标题 + 歌曲列表、没有 hero，所以归到整页子页面。
 */
private fun SearchDetailDestination.hasHeroOverlay(): Boolean = when (this) {
    is SearchDetailDestination.Netease -> value.kind == MeloXSearchKind.Playlists
    is SearchDetailDestination.Provider ->
        value is ProviderSearchDestination.Playlist || value is ProviderSearchDestination.Album
}

/**
 * 搜索页的「整页子页面」：从搜索主页推进去、返回时退回。它们没有可 morph 的 hero，
 * 走整页推入（`meloXPageEnter`/`meloXPageExit` + 自绘不透明背板），不用共享元素。
 *
 * ⚠ 这里的 `title`/`destination` 是**内容**，打开时写入、返回时不清 —— 可见性由
 * `subPageOpen` 实时推导。两边共用一个 state 的话，返回瞬间内容会先变空，子页面
 * 直接消失、退场动画什么都画不出来（和详情覆盖层同一个坑）。
 */
private sealed interface SearchSubPage {
    data object Podcast : SearchSubPage

    data class Category(val title: String) : SearchSubPage

    data class Detail(val destination: SearchDetailDestination) : SearchSubPage
}

@Composable
fun SearchScreen(
    source: MusicSource = MusicSource.Netease,
    backClearSignal: MutableState<SearchBackAction> = remember { mutableStateOf(SearchBackAction.SwitchToHome) },
    onSearchBackState: (SearchBackAction) -> Unit = {},
    onSearchExit: () -> Unit = {},
    onOpenRecognition: () -> Unit = {},
    pluginSourceId: String? = null,
    /**
     * 🔴 2026-12-14（用户：「进入搜索页不隐藏，一定是要点击搜索框才隐藏，点击搜索框的 x 后，
     *   回到一级界面，然后又出现」）：搜索框**输入态**上报（= 本页 `searchActive`）。
     *
     *   横屏顶部 tab 栏的可见性**不能**用 `selectedTab == Search` 判断 —— 点顶部搜索图标
     *   只是进到搜索页的一级界面（大标题 + 推荐），tab 必须留着；只有**点搜索框**进入输入态
     *   才隐藏；点框右侧 ×（清空 ⇒ `searchActive=false`）回一级后 tab 再淡回来。
     *   默认空实现 ⇒ 其它调用点逐像素不变。
     */
    onSearchFieldActiveChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    // 🔴 搜索页键盘避让：adjustNothing —— 键盘弹起/收起都不 resize 页面，
    //   否则退出二级收键盘那一帧整页被顶上去、下面内容跳（用户：「界面乱动」）。
    //   只在搜索页组合期间生效，离开即恢复 RESIZE，其它页面输入框不受影响。
    DisposableEffect(context) {
        val activity = generateSequence(context) { ctx ->
            when (ctx) {
                is android.app.Activity -> null
                is android.content.ContextWrapper -> ctx.baseContext
                else -> null
            }
        }.filterIsInstance<android.app.Activity>().firstOrNull()
        val window = activity?.window
        window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        onDispose {
            window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val songClient by remember(appContext) { lazy { NeteaseSearchClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) }) } }
    val universal by remember(appContext) { lazy { NeteaseUniversalSearchClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) }, context = appContext) } }
    val library by remember(appContext) { lazy { NeteaseLibraryClient({ NeteaseSessionStore.readCookie(appContext) }, context = appContext.applicationContext) } }
    val operations by remember(appContext) { lazy { NeteaseMusicOperationsClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) }, context = appContext.applicationContext) } }
    val providerRegistry = remember(appContext, pluginSourceId) {
        if (pluginSourceId == null) MeloXMusicProviders.create(appContext) else MeloXMusicProviders.pluginsOnly
    }
    val selectedPlugin = pluginSourceId
    val pluginGeneration by providerRegistry.changes.collectAsState()
    val pluginProvider = remember(selectedPlugin, pluginGeneration, providerRegistry) {
        selectedPlugin?.let(com.lladlam.melox.core.music.model.SourceId::parse)?.let { providerRegistry[it] }
    }
    val currentProvider = remember(source, selectedPlugin, providerRegistry) {
        if (selectedPlugin == null) providerRegistry[source] else null
    }
    val providerSongSearch = currentProvider as? SearchCapability
    val providerCatalog = currentProvider as? CatalogSearchCapability
    val providerHome = currentProvider as? HomeFeedCapability
    val unifiedService = remember(providerRegistry) { UnifiedMusicService(providerRegistry) }
    val unifiedEnabled = MusicProviderSelectionStore.unifiedEnabled(appContext)
    val unifiedSources = MusicProviderSelectionStore.unifiedSourceIds(appContext)

    val availableKinds = remember(source, providerCatalog, selectedPlugin) {
        if (selectedPlugin != null) listOf(MeloXSearchKind.Songs)
        else if (source == MusicSource.Netease) {
            MeloXSearchKind.entries.filter { it != MeloXSearchKind.Podcasts || MeloXSettingsRuntime.podcastsEnabled }
        } else {
            buildList {
                add(MeloXSearchKind.Songs)
                if (providerCatalog != null) {
                    add(MeloXSearchKind.Playlists)
                    add(MeloXSearchKind.Albums)
                    add(MeloXSearchKind.Artists)
                }
            }
        }
    }

    // 搜索框回到页面内（顶部一体框）后，本页就是唯一真源 —— 不需要镜像任何外部 holder。
    var query by rememberSaveable(source.name, selectedPlugin) { mutableStateOf("") }
    var queryField by rememberSaveable(source.name, selectedPlugin, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(""))
    }
    var searchActive by rememberSaveable(source.name, selectedPlugin) { mutableStateOf(false) }
    // 🔴 2026-12-14（用户：「进入搜索页不隐藏，一定是要点击搜索框才隐藏，点击搜索框的 x 后，
    //   回到一级界面，然后又出现」）：把**搜索框输入态**上报给宿主 —— 横屏顶部 tab 栏
    //   只看这一个信号淡出/淡回，不再看 `selectedTab`。
    //   · `searchActive=true` 只在「点框」时置（`onActiveChange`）⇒ 进搜索页本身不隐藏；
    //   · 点 ×（`onClose`）会置 false 并清空 query ⇒ 回到一级界面 ⇒ tab 淡回来。
    //   ⚠ 卸载（切走 tab / 转场移除本页）时补一次 false：否则宿主一直以为框还开着，
    //     顶部 tab 栏就再也不出现了。
    //   用 SideEffect（apply 阶段）而不是 LaunchedEffect：与 searchActive 同帧上报，
    //   点框那一帧 tab 就开始淡出，不会先闪一帧；同值写入不会引起重组。
    SideEffect { onSearchFieldActiveChange(searchActive) }
    DisposableEffect(Unit) { onDispose { onSearchFieldActiveChange(false) } }
    // 🔴 一级↔二级内容淡入（2026-12-12 修「点框时一级页面抽搐」）：
    //   ⛔ 旧写法让 contentActive 滞后 searchActive 110ms（先淡出→再切→淡入），
    //      但 header 的大标题/框看 titleHidden（跟着 searchActive 立即变）
    //      ⇒ 那 110ms 里 header 已收起、一级列表还在画、整层还在淡出 ⇒ 三件不同步 = 抽搐。
    //   ✅ 现在 contentActive 立即跟 searchActive（与 header 同拍），只做一次淡入：
    //      切到新内容那帧 alpha 从 0 起，150ms 淡到 1。没有"先淡出"，不抽搐。
    // 🔴 2026-12-10 晚：大标题只在浏览空态出现；激活/结果态收起（搜索框落到标题位）。
    val titleHidden = searchActive || query.isNotBlank()
    val searchMorph = remember { Animatable(0f) }
    var contentActive by remember(source.name, selectedPlugin) { mutableStateOf(searchActive) }
    LaunchedEffect(searchActive) {
        // 🔴 2026-12-12（用户：「还能再丝滑一点」用户录屏逐帧量：内容第1帧就切成历史，
        //   但框还在用 260ms 慢慢升 ⇒ 下面是二级、上面是一级框位 = 散架）。
        //   改为：纯进/退二级（query 空）时，等 searchMorph **实际位移**越过中点才切内容，
        //   框先动、内容在运动中跟上 ⇒ 一镜到底。按位移不按时间（曲线是快出的，按时估会偏）。
        //   ⛔ 不做 alpha 淡入：本页内容层同时是 contentBackdrop 录制源，半透明会采到空白 ⇒ 变灰。
        if (query.isNotBlank()) {
            // 结果态：query 非空 ⇒ titleHidden 锁 true、morph 停在 1 不会动
            //（提交搜索出结果 / 结果页重新点框）⇒ 内容必须立即跟 searchActive，不能等 morph。
            if (contentActive != searchActive) contentActive = searchActive
        } else {
            snapshotFlow { searchMorph.value }
                .first { v -> if (searchActive) v >= 0.5f else v <= 0.5f }
            if (contentActive != searchActive) contentActive = searchActive
        }
    }
    // 位置唯一驱动：morph 0（一级）↔ 1（二级）。
    //   🔴 2026-12-12 换曲线：原 spring(1.2 / 800) 是**过阻尼**，实测（用户录屏逐帧量）框
    //   从 349 爬到 218 用了 0.51s，其中后 0.3s 每帧只挪 1~2px —— 观感就是"升到一半卡住"。
    //   改用 260ms 快出缓收（easeOutExpo 风格）：前 60ms 走完 1/3，立刻有反馈、无长尾。
    //   ⚠ 必须和 animatedTitleHeight 用**同一个 easing 实例**，否则两条动画起跑/收尾不同拍。
    //   🔴 2026-12-12 再修「起步直接跳到上面一部分」：上一版用了 easeOutExpo(0.16,1,0.3,1)，
    //   它在 t=16ms（第一帧）就输出 ~33% 位移 ⇒ 105dp 里瞬间窜 35dp，看起来就是"先跳一截再慢慢升"。
    //   换成 Material 标准 FastOutSlowIn(0.4,0,0.2,1)：第一帧仅 ~4%，起步平滑加速、收尾减速，不跳。
    val searchMoveEasing = remember { CubicBezierEasing(0.4f, 0f, 0.2f, 1f) }
    LaunchedEffect(titleHidden) {
        searchMorph.animateTo(
            targetValue = if (titleHidden) 1f else 0f,
            animationSpec = tween(durationMillis = 260, easing = searchMoveEasing),
        )
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // 搜索框已回到本页顶部（一级 header 随列表滚 / 二级固定条），本页是唯一真源。

    // 搜索历史（meilox SearchHistory 口径，持久化到 MeloX 自己的 SharedPreferences）。
    var searchHistory by remember { mutableStateOf(SearchHistoryStore.load(context)) }
    fun recordHistory(keyword: String) {
        if (keyword.isNotBlank()) {
            SearchHistoryStore.record(context, keyword)
            searchHistory = SearchHistoryStore.load(context)
        }
    }
    // 候选：对齐 meilox fallback —— 无 suggest 专用 API，用 searchSongs 前几条标题当候选。
    val suggestionProvider = if (selectedPlugin == null) currentProvider else pluginProvider
    var searchSuggestions by remember(source, selectedPlugin, suggestionProvider, pluginGeneration, query) {
        mutableStateOf<List<String>>(emptyList())
    }
    LaunchedEffect(query, searchActive, suggestionProvider, pluginGeneration) {
        val keyword = query.trim()
        val target = suggestionProvider
        val capability = target?.takeIf {
            it.supports(com.lladlam.melox.core.music.provider.MusicCapability.Search)
        } as? SearchCapability
        if (!searchActive || keyword.isEmpty() || capability == null) {
            searchSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        searchCatch("搜索失败") { capability.searchSongs(keyword, pageSize = 8).items.map { it.title }.distinct().take(8) }
            .onSuccess {
                if (query.trim() == keyword && searchActive && (selectedPlugin == null || target != null &&
                        providerRegistry.generation == pluginGeneration && providerRegistry[target.sourceId] === target)) searchSuggestions = it
            }
            .onFailure { searchSuggestions = emptyList() }
    }

    val neteaseSearchBinding = LegacyNeteaseSearch.binding
    remember(appContext) { neteaseSearchBinding.initialize(appContext) }
    val neteasePluginSearchEnabled by neteaseSearchBinding.enabled.collectAsState()
    var searchTrigger by rememberSaveable(source.name) { mutableIntStateOf(0) }
    var skipSearchDebounce by rememberSaveable(source.name) { mutableStateOf(false) }
    var kind by rememberSaveable(source.name) { mutableStateOf(MeloXSearchKind.Songs) }
    val linkedSongId = remember(query, selectedPlugin, source) {
        if (selectedPlugin == null && source == MusicSource.Netease) parseSongLink(query.trim()) else null
    }
    val songRoute = submittedSongSearchRoute(source, selectedPlugin != null, unifiedEnabled, unifiedSources, linkedSongId != null)
    // Never briefly display a prior whitelist's retained rows after changing participants.
    val songScope = unifiedSources.takeIf { songRoute == SubmittedSongSearchRoute.ExactWhitelist }
    val scopeGeneration = if (songScope != null) pluginGeneration else 0L
    var songs by rememberRetainedPageState(source) { mutableStateOf<List<SearchSong>>(emptyList()) }
    var providerSongs by rememberRetainedPageState(source, songRoute, songScope, scopeGeneration) { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var providerPlaylists by rememberRetainedPageState(source) { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var providerAlbums by rememberRetainedPageState(source) { mutableStateOf<List<MusicAlbumSummary>>(emptyList()) }
    var providerArtists by rememberRetainedPageState(source) { mutableStateOf<List<MusicArtistSummary>>(emptyList()) }
    var providerRecommendations by rememberRetainedPageState(source) { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var unifiedFailures by remember(source, songRoute, songScope, scopeGeneration) { mutableStateOf<List<UnifiedMusicService.SearchFailure>>(emptyList()) }
    var providerSearchPage by rememberRetainedPageState(source, kind, query, unifiedSources, selectedPlugin) { mutableStateOf(1) }
    var providerSearchHasMore by rememberRetainedPageState(source, kind, query, songRoute, songScope, scopeGeneration) { mutableStateOf(false) }
    var media by rememberRetainedPageState(source) { mutableStateOf<List<MeloXSearchMediaItem>>(emptyList()) }
    var recommendations by rememberRetainedPageState(source) { mutableStateOf<List<NeteasePlaylistSummary>>(emptyList()) }
    var categoryTitle by rememberSaveable(source) { mutableStateOf<String?>(null) }
    var categoryPlaylists by rememberRetainedPageState(source) { mutableStateOf<List<NeteasePlaylistSummary>>(emptyList()) }
    var selectedDetail by rememberRetainedPageState(source) { mutableStateOf<SearchDetailDestination?>(null) }
    // 详情覆盖层的内容与可见性必须拆成两个 state：返回时只关 selectedDetail，
    // overlayDetail 一直保留到退出过渡跑完。否则返回瞬间 let 取到空、详情子树被
    // 立刻拆掉，共享元素封面就只有进入、没有返回。
    var overlayDetail by remember(source) { mutableStateOf(selectedDetail) }
    // 卡片可见性直接用 `selectedDetail?.key` 驱动，与详情 hero 的 visible 完全同步
    // （进入即退出、返回即进入），确保 sharedElement 两端同时处于过渡、能一镜到底配对。
    // ⚠ 不再用 busy/排队串行化：`MeloXInterruptiblePage` 已支持在途改向（弹簧继承值与速度），
    //   退出途中再点卡直接改向即可 —— 排队会把点击压到 ~350ms 后才响应（＝「退出后不能立刻点击」）。
    // 整页子页面（分类页 / 播客页 / 没有 hero 的详情页）的**内容**：同样的道理，
    // 打开时写入、返回时不清，可见性由 subPageOpen 实时推导。
    var subPageContent by rememberRetainedPageState(source) { mutableStateOf<SearchSubPage?>(null) }
    val detailBackProgress = remember { Animatable(0f) }
    var podcastDiscovery by rememberSaveable(source) { mutableStateOf(false) }
    var loading by remember(source) { mutableStateOf(false) }
    var error by remember(source) { mutableStateOf<String?>(null) }
    var selectedActionSong by rememberRetainedPageState(source) { mutableStateOf<SearchSong?>(null) }
    val launchRequest = MeloXSearchLaunchBus.request
    var loadedSearch by rememberRetainedPageState(source) { mutableStateOf<List<Any?>?>(null) }

    val visibleSongs = songs
    val visibleProviderSongs = providerSongs

    // 🔴 2026-12-10 晚（用户：「一级界面大标题上滑正常缩小」「二级上滑不要标题居中」）：
    //   折叠行为按状态分开 —— **一级（浏览态 titleHidden=false）保留**大标题上滑缩小
    //   + 顶部小标题接管（浏览器态本来就是这套，不能焊死）；
    //   **二级（激活/结果态 titleHidden=true）**标题整体收起，滚动折叠一律不启用
    //   （否则结果页上滑又冒出居中「搜索」）。
    val listState = rememberLazyListState()
    // 🔴 2026-12-12（用户：「结果页上滑回一级，一级界面也被上滑了」）：
    //   一级浏览态与结果态原本共用同一个 listState ⇒ 结果页滑到哪，回一级就停在哪。
    //   结果页改用独立 state，两态滚动位置互不干扰。
    val resultListState = rememberLazyListState()
    val searchCollapse = rememberMeloXHeaderCollapse(listState)

    LaunchedEffect(source, availableKinds) {
        if (kind !in availableKinds) kind = MeloXSearchKind.Songs
    }

    LaunchedEffect(launchRequest, source, selectedPlugin) {
        launchRequest?.let { request ->
            query = request.query
            queryField = TextFieldValue(request.query)
            searchActive = false
            skipSearchDebounce = selectedPlugin == null
            searchTrigger += 1
            kind = request.kind.takeIf { it in availableKinds } ?: MeloXSearchKind.Songs
            MeloXSearchLaunchBus.consume(request)
        }
    }

    LaunchedEffect(source, selectedPlugin) {
        if (selectedPlugin != null) return@LaunchedEffect
        if (recommendations.isNotEmpty() || providerRecommendations.isNotEmpty()) return@LaunchedEffect
        if (source == MusicSource.Netease) {
            searchCatch("推荐加载失败") { library.explorePlaylists("推荐歌单", 10) }
                .onSuccess { recommendations = it }
        } else {
            searchCatch("推荐加载失败") {
                withContext(Dispatchers.IO) {
                    providerHome?.homeFeed(playlistLimit = 10, newSongLimit = 0, rankingLimit = 0)
                }
            }.onSuccess { providerRecommendations = it?.recommendedPlaylists.orEmpty() }
        }
    }

    LaunchedEffect(query, kind, source, unifiedEnabled, unifiedSources, searchTrigger, selectedPlugin, providerSearchPage, pluginGeneration, neteasePluginSearchEnabled, searchActive) {
        // 🔴 搜索激活态（输入中/历史/候选）绝不自动搜 —— 只在用户提交（×搜索键/点候选/点历史，
        //   它们置 searchActive=false 且 searchTrigger+=1）后才跑，避免「键入随意内容即自动搜索」。
        if (searchActive) {
            // 🔴 2026-12-18：上一轮可能在 `loading = true` 之后被取消（每敲一个字取消一轮），
            //   若这里直接 return，`loading` 会永久停在 true ⇒ 退出输入态后结果区一直转圈。
            //   早退路径必须自己把 loading 收干净（取消 ≠ 仍在加载）。
            loading = false
            return@LaunchedEffect
        }
        val requestKey = listOf(query, kind, source, unifiedEnabled, unifiedSources, searchTrigger, selectedPlugin, providerSearchPage, pluginGeneration, neteasePluginSearchEnabled)
        if (loadedSearch == requestKey) {
            loading = false
            return@LaunchedEffect
        }
        providerSearchHasMore = false
        if (songRoute == SubmittedSongSearchRoute.PluginBrowser) {
            loading = false
            return@LaunchedEffect
        }
        val keyword = query.trim()
        if (keyword.isBlank()) {
            songs = emptyList()
            providerSongs = emptyList()
            providerPlaylists = emptyList()
            providerAlbums = emptyList()
            providerArtists = emptyList()
            unifiedFailures = emptyList()
            media = emptyList()
            error = null
            loading = false
            return@LaunchedEffect
        }
        if (!skipSearchDebounce) delay(1500)
        skipSearchDebounce = false
        loading = true
        error = null

        val linkedId = linkedSongId
        if (linkedId != null) {
            providerSongs = emptyList()
            unifiedFailures = emptyList()
            searchCatch("无法读取歌曲链接") { universal.songDetail(linkedId) }
                .onSuccess {
                    songs = listOfNotNull(it)
                    media = emptyList()
                    kind = MeloXSearchKind.Songs
                }
                .onFailure { error = it.message ?: "无法读取歌曲链接" }
            loading = false
            if (error == null) loadedSearch = requestKey
            return@LaunchedEffect
        }

        // 🔴🔴 2026-12-18（根治，不是改文案）：本 effect 以 `query` 为 key ⇒ **每敲一个字**
        //   都会取消上一轮。取消时 `withContext(Dispatchers.IO)` 抛的是
        //   `LeftCompositionCancellationException`（message = "The coroutine scope left the
        //   composition"）。以前每个分支各自 `runCatching` + `error = it.message`，于是
        //   「被取消」被当成「搜索失败」渲染，还把英文异常串原样上屏。
        //   现在**所有**请求一律走 `searchCatch(...)`：
        //     · `CancellationException` 原样抛出（取消 ≠ 失败）；
        //     · 其它异常已由 `SearchErrorText` 分类成中文，`error = it.message` 即可上屏。
        //   ⇒ 新增分支也必须用 `searchCatch`，禁止再写裸 `runCatching`。
        when (kind) {
            MeloXSearchKind.Songs -> {
                media = emptyList()
                providerPlaylists = emptyList()
                providerAlbums = emptyList()
                providerArtists = emptyList()
                if (songRoute == SubmittedSongSearchRoute.ExactWhitelist) {
                    songs = emptyList()
                    searchCatch("搜索失败") {
                        withContext(Dispatchers.IO) {
                            unifiedService.searchSourceIds(
                                query = keyword,
                                sources = unifiedSources,
                                page = providerSearchPage,
                                pageSizePerProvider = 25,
                            )
                        }
                    }.onSuccess { result ->
                        providerSongs = result.aggregated.mapNotNull { it.recommendation?.track }.ifEmpty { result.tracks }
                        unifiedFailures = result.failures
                        providerSearchHasMore = result.pages.values.any { it.hasMore }
                    }.onFailure { failure ->
                        providerSongs = emptyList()
                        unifiedFailures = emptyList()
                        error = failure.message ?: "搜索失败"
                    }
                } else if (songRoute == SubmittedSongSearchRoute.NeteaseRows) {
                    providerSongs = emptyList()
                    unifiedFailures = emptyList()
                    searchCatch("搜索失败") {
                        neteaseSearchPageWithNativeFallback(
                            pluginPage = LegacyNeteaseSearch.search(appContext, keyword, 1, 20),
                            nativeSearch = { songClient.searchSongPage(keyword, page = 1, limit = 30) },
                            nativeArtwork = { songClient.ensureArtwork(it) },
                        ).items
                    }.onSuccess { songs = it }
                        .onFailure { error = it.message ?: "搜索失败" }
                } else {
                    songs = emptyList()
                    unifiedFailures = emptyList()
                    val capability = providerSongSearch
                    if (capability == null) {
                        providerSongs = emptyList()
                        error = "${source.displayName} 当前没有歌曲搜索能力"
                    } else {
                        searchCatch("搜索失败") {
                            withContext(Dispatchers.IO) { capability.searchSongs(keyword, page = providerSearchPage, pageSize = 50) }
                        }.onSuccess { providerSongs = it.items; providerSearchHasMore = it.hasMore }
                            .onFailure { error = it.message ?: "搜索失败" }
                    }
                }
            }

            MeloXSearchKind.Playlists -> {
                songs = emptyList(); providerSongs = emptyList(); media = emptyList(); unifiedFailures = emptyList()
                if (source == MusicSource.Netease) {
                    searchCatch("搜索失败") { universal.searchMedia(keyword, kind) }
                        .onSuccess { media = it }
                        .onFailure { error = it.message ?: "搜索失败" }
                } else {
                    val capability = providerCatalog
                    if (capability == null || currentProvider !is PlaylistCapability) error = "${source.displayName} 当前没有可用的歌单详情能力"
                    else searchCatch("搜索失败") {
                        withContext(Dispatchers.IO) { capability.searchPlaylists(keyword, page = 1, pageSize = 40).items }
                    }.onSuccess { providerPlaylists = it }
                        .onFailure { error = it.message ?: "搜索失败" }
                }
            }

            MeloXSearchKind.Albums -> {
                songs = emptyList(); providerSongs = emptyList(); media = emptyList(); unifiedFailures = emptyList()
                if (source == MusicSource.Netease) {
                    searchCatch("搜索失败") { universal.searchMedia(keyword, kind) }
                        .onSuccess { media = it }
                        .onFailure { error = it.message ?: "搜索失败" }
                } else {
                    val capability = providerCatalog
                    if (capability == null || currentProvider !is AlbumCapability) error = "${source.displayName} 当前没有可用的专辑详情能力"
                    else searchCatch("搜索失败") {
                        withContext(Dispatchers.IO) { capability.searchAlbums(keyword, page = 1, pageSize = 40).items }
                    }.onSuccess { providerAlbums = it }
                        .onFailure { error = it.message ?: "搜索失败" }
                }
            }

            MeloXSearchKind.Artists -> {
                songs = emptyList(); providerSongs = emptyList(); media = emptyList(); unifiedFailures = emptyList()
                if (source == MusicSource.Netease) {
                    searchCatch("搜索失败") { universal.searchMedia(keyword, kind) }
                        .onSuccess { media = it }
                        .onFailure { error = it.message ?: "搜索失败" }
                } else {
                    val capability = providerCatalog
                    if (capability == null || currentProvider !is ArtistCapability) error = "${source.displayName} 当前没有可用的歌手详情能力"
                    else searchCatch("搜索失败") {
                        withContext(Dispatchers.IO) { capability.searchArtists(keyword, page = 1, pageSize = 40).items }
                    }.onSuccess { providerArtists = it }
                        .onFailure { error = it.message ?: "搜索失败" }
                }
            }

            else -> {
                providerSongs = emptyList(); unifiedFailures = emptyList()
                if (source != MusicSource.Netease) {
                    media = emptyList()
                    error = "${source.displayName} 不提供${kind.title}搜索"
                } else {
                    searchCatch("搜索失败") { universal.searchMedia(keyword, kind) }
                        .onSuccess { media = it; songs = emptyList() }
                        .onFailure { error = it.message ?: "搜索失败" }
                }
            }
        }
        if (error == null) loadedSearch = requestKey
        loading = false
    }

    // 走「右侧滑入覆盖层」的详情：封面能从搜索结果卡片一镜到底接进详情 hero 的那几类。
    // 网易云专辑/歌手/播客打开的是另一个 Activity（共享元素不能跨 Activity 配对），
    // provider 歌手详情没有 hero 封面 —— 都不在此列，改走下面的整页子页面层。
    val overlayDestination = selectedDetail?.takeIf { it.hasHeroOverlay() }
    // 整页子页面是否展开（实时可见性；内容在 subPageContent 那一侧保留）。
    val subPageOpen = podcastDiscovery ||
        (categoryTitle != null) ||
        (selectedDetail != null && overlayDestination == null)
    // 手势返回走完后位移停在 1（页面已在屏外）。下一次进入必须归零，
    // 否则新页面会带着满位移进来、永远停在屏幕右侧外面。
    LaunchedEffect(overlayDestination) {
        if (overlayDestination != null) detailBackProgress.snapTo(0f)
    }
    // ── 「推入动画期间不组合重子页面」闸门（2026-10-09，修「搜索-浏览类别-播客」一顿一顿）──
    //
    // ⚠⚠ 根因：推入动画与子页面首屏**抢同一个 UI 线程**。动画期间本轮的目标帧率是 120fps
    //   （8.3ms/帧预算），只要有一项重活落在动画窗口里，
    //   帧就掉到 16.7ms+ 并被读成顿挫。播客首屏恰好带三样重的**脚手架**：
    //     ① 自己一层**嵌套** `SharedTransitionLayout`（本页已在外层 search 的 STL 里，
    //        再套一层 = 每帧多跑一次 lookahead）；
    //     ② `PullToRefreshBox`（含它自己的无限进度指示器）；
    //     ③ `PodcastLoadingState` 的 `CircularProgressIndicator`（又一条无限动画）。
    //   ⇒ 三者一起在推入那几帧被组合，就是用户看到的「一顿一顿」。
    //   ⚠ 2026-09-26 那次只延后了**网络请求**（`MeloXPodcastScreen(deferLoadMillis=…)`），
    //     **没有延后组合**，所以这条至今还在 —— 现在补的正是「组合」这一半。
    //
    // 对照：同一路径的「排行榜」（`SearchCategoryPage`）**不卡**，因为它只有一个 Column + 列表
    // （loading 也只是个 spinner），没有嵌套 STL / PTR。这是本判断最直接的旁证。
    //
    // ⛔⛔ **不能**对「有 hero 参与推入」的子页做这件事：分类页（`SearchCategoryPage`）与
    //   详情覆盖层里的共享元素必须**全程在场**，晚组合一步就配不上对、morph 直接断。
    //   所以只对「推入里没有任何 sharedElement 两端」的子页（播客页 / provider 歌手详情）开闸。
    //
    // ⚠ 关页时**不**复位：退场动画期间必须继续画真页面，复位会把它换成占位、滑出去时闪一下。
    //   复位交给下一次打开（`subPageOpen` 变 true 时先置 false）。
    var subPageComposed by remember(source) { mutableStateOf(false) }
    LaunchedEffect(subPageOpen) {
        if (subPageOpen) {
            subPageComposed = false
            delay(meloXSettledMillis(MeloXMotion.PageEnterMillis, SubPageComposeSettleMillis))
            subPageComposed = true
        }
    }
    // 打开详情时可见性（selectedDetail）与内容（overlayDetail）同时写入。
    // 返回只清 selectedDetail，内容留到退出过渡跑完再自然 dispose。
    val onDetailSelected = rememberMeloXDetailSelection()
    fun applyDetail(destination: SearchDetailDestination) {
        onDetailSelected()
        selectedDetail = destination
        overlayDetail = destination
        // 没有 hero 的详情（provider 歌手）落在整页子页面层，内容同样要留到退场结束。
        if (!destination.hasHeroOverlay()) subPageContent = SearchSubPage.Detail(destination)
    }
    // ⚠ 立即执行、不排队：退场途中再点卡由 MeloXInterruptiblePage 的弹簧在途改向
    //   （继承当前位移与速度），点下去即响应 —— 这正是「退出后能立刻点击」。
    //   直接执行旧过渡会被取消，但那是弹簧改向该做的事（位置/速度双连续，无卡死态）。
    fun openDetail(destination: SearchDetailDestination) = applyDetail(destination)
    // 详情覆盖层的内容生命周期：只做「退场跑完再释放 overlayDetail」——
    // 退场期间详情子树仍在组合，封面才有机会一镜到底 morph 回结果卡片。
    // 途中再打开会让 overlayDestination 立刻变非空 ⇒ 本 effect 取消重启，内容不被清、直接续上。
    LaunchedEffect(overlayDestination) {
        if (overlayDestination == null && overlayDetail != null) {
            delay(meloXSettledMillis(MeloXMotion.PageExitMillis, OverlayTransitionSettleMillis))
            overlayDetail = null
        }
    }
    // The host-level BackHandler always wins over the system back button, so the
    // search page reports its current back action to the host through
    // onSearchBackState. The host reads it inside its own BackHandler and either
    // clears the query/overlay (via backClearSignal) or switches to the home
    // page. The search page never writes backClearSignal itself, otherwise
    // reacting to an overlay would clear the overlay and loop forever.
    LaunchedEffect(query, podcastDiscovery, selectedDetail, categoryTitle, overlayDestination) {
        onSearchBackState(
            when {
                overlayDestination != null || podcastDiscovery || selectedDetail != null || categoryTitle != null ->
                    SearchBackAction.ClearOverlay
                query.isNotBlank() -> SearchBackAction.ClearQuery
                else -> SearchBackAction.SwitchToHome
            },
        )
    }
    var backActionConsumed by remember { mutableStateOf(SearchBackAction.SwitchToHome) }
    LaunchedEffect(backClearSignal.value, backActionConsumed) {
        val action = backClearSignal.value
        if (action == SearchBackAction.SwitchToHome || action == backActionConsumed) return@LaunchedEffect
        backActionConsumed = action
        when (action) {
            SearchBackAction.ClearOverlay -> {
                podcastDiscovery = false
                selectedDetail = null
                categoryTitle = null
                // ⚠ 这里**不清** categoryPlaylists：分类页要留着列表才播得完退场动画，
                // 下次打开会先 loading=true 再覆盖，不会闪到旧数据。
                error = null
            }
            SearchBackAction.ClearQuery -> {
                query = ""
                skipSearchDebounce = false
                searchTrigger += 1
            }
            SearchBackAction.SwitchToHome -> Unit
        }
        backClearSignal.value = SearchBackAction.SwitchToHome
    }
    PredictiveBackHandler(enabled = overlayDestination != null) {
        try {
            it.collect { event -> detailBackProgress.snapTo(event.progress) }
            // 先启动退出过渡：此刻位移仍停在手势落点上，封面从这里一镜到底
            // morph 回结果卡片，剩余位移随后收尾。不能在关闭详情之后 snapTo(0f)：
            // 那会在页面已经在屏外时把位移瞬间归零，满屏不透明的详情页会闪回
            // 屏幕正中再滑出去。
            selectedDetail = null
            detailBackProgress.animateTo(1f, tween(160))
        } catch (_: CancellationException) {
            detailBackProgress.animateTo(0f, tween(160))
        }
    }
    BackHandler(enabled = overlayDestination == null && (podcastDiscovery || selectedDetail != null || categoryTitle != null)) {
        when {
            podcastDiscovery -> podcastDiscovery = false
            selectedDetail != null -> selectedDetail = null
            // 只关可见性；categoryPlaylists 留给退场动画用（下次打开先 loading=true 再覆盖）。
            else -> categoryTitle = null
        }
    }

    // 顶层提供共享元素作用域：下面的结果卡片与右侧滑入的详情 hero 都在它里面，
    // 封面才能从卡片位置一镜到底 morph 到详情。
    SharedTransitionLayout(Modifier.fillMaxSize()) {
    val searchSharedScope = this
    Box(Modifier.fillMaxSize()) {
        // 搜索主页层。整页子页面推进来时**下沉 + 压暗 + 左移视差**（iOS 纵深），退回时反向复位。
        // ⚠ 有 hero 的详情（overlayDestination）打开时 subPageOpen 仍为 false ⇒ 主页保持静止；
        //   那是共享元素 morph 的必要条件（旧页一动、封面就错位），详见 [meloXPageRecede]。
        // ⚠⚠ **绝不能写 `by`**：委托会在组合作用域取 `State.value` ⇒ 搜索主页（含折叠头、
        //   分类行、结果列表）在整段推入/退回里**每帧重组**，真机读成掉帧。保留 State 对象、
        //   在 `meloXPageRecede { … }` 的 lambda 里读 `.value`，读取才落在 graphicsLayer
        //   阶段（只失效图层，不重组）。详见 [meloXPageRecede]。
        // ⚠ 时长/缓动**必须与推入页完全一致**：子页层已改为 `AnimatedContent` +
        //   `meloXPagePushSpec()`（ζ=1、k=800 临界阻尼弹簧），主页退让用**同一条**弹簧才严格互补
        //   （「子页滑出 (1→0)」与「主页回位 (…→0)」同曲线）；任何一侧换了参数，两页之间那条缝会忽宽忽窄。
        // ⚠ 统一走 `MeloXPageSpec`（同一条弹簧的 Float 通道）：被打断时弹簧继承当前速度
        //   ⇒ 主页平滑反转，无瞬移。旧版「snap 到起点再重放」会把主页从半路瞬移，正是顿挫来源，已废。
        val homeRecede = remember { Animatable(if (subPageOpen) 1f else 0f) }
        LaunchedEffect(subPageOpen) {
            val target = if (subPageOpen) 1f else 0f
            if (homeRecede.value == target) return@LaunchedEffect // 首帧 / 已到位：不重播
            homeRecede.animateTo(target, MeloXPageSpec)
        }
        // ⚠ 主页被整页子页盖住（已下沉）时，它的卡片**不能再占用共享元素 key** —— 否则会与
        //   子页/详情里的同名卡片构成**重复 shared key**，morph 的起点会错位（`SearchCardVisibility`
        //   正是靠 `destinationKey != selectedKey` 让被选中那张卡进入 exit 过渡）。
        val homeSelectedKey = if (subPageOpen) null else selectedDetail?.key
        AnimatedVisibility(
            // 旧页始终在场，退让交给 [meloXPageRecede]（不再走 enter/exit 的淡出）。
            visible = true,
            modifier = Modifier
                .fillMaxSize()
                .meloXPageRecede { homeRecede.value }
                // 被覆盖时屏蔽主页的无障碍节点（与设置列表同款），否则读屏会同时读出两层。
                .then(if (subPageOpen && !LocalMeloXListDetail.current) Modifier.clearAndSetSemantics { } else Modifier),
        ) {
                // 🔴 2026-11-15 晚（用户：「取消搜索页的大标题缩小，然后也套上渐进模糊」）：
                //   标题已固定（不折叠），这里补**渐进模糊玻璃**：录制层包主页内容、
                //   玻璃 overlay 盖顶部，滚动由 listState 连续 edge 驱动。
                val searchStatusBarTop = rememberMeloXStableStatusBarHeight()
                val searchEdge = rememberMeloXHeaderScrollEdge(listState)
                val searchBackdrop = rememberGlasmioLayerBackdrop()
                val window = rememberMeloXWindowInfo()
                val titleBlockHeight = 97.dp
                // 一级 header 里那根搜索框的采样层：只画页面底色（纯兜底 —— 该状态恒不画玻璃）。
                // ⛔ 一级的搜索框物理上在录制层 searchBackdrop **内部**，绝不能采样 searchBackdrop
                //   （采样含自己的层 ⇒ 渲染树成环 ⇒ RenderThread 栈溢出 SIGSEGV，已实测过）。
                val barBackdrop = rememberGlasmioLayerBackdrop()
                // 内容录制层：只录「固定条下面的列表内容」，不含搜索框自身。
                // 固定条在页面录制层外面 ⇒ 可以安全采样它；带 trackBackdropPosition ⇒ 采样坐标对得上，
                // glasmio 液态折射才真的有东西可折（否则只采到一片空白 ⇒ 看着像没加载）。
                val contentBackdrop = rememberGlasmioLayerBackdrop()
                val searchEnterScope = rememberCoroutineScope()
                val searchControlHeight = 48.dp
                val scopesHeight = 68.dp
                // 🔴🔴 2026-12-18（用户：「切到其他分类显示没有找到内容，可分类栏消失了，切不回去，一直卡在这」）：
                //   分类栏是**导航**——全页唯一能切换 `kind` 的入口，绝不能因为「当前分类没内容」就消失。
                //   旧判据两处致命：
                //     ① `hasResults = songs.isNotEmpty() || providerSongs.isNotEmpty()` 只统计**歌曲**列表，
                //        切到歌单/专辑/歌手（结果落在 providerPlaylists/Albums/Artists、或 media）时它仍是 false；
                //     ② 又把 `!loading && hasResults` 一起要求 ⇒ 空结果 / 出错 / 加载中一律不显示。
                //   两者叠加 ⇒ 只要切到一个「没有内容」的分类，栏就被掐掉，而栏是唯一入口 ⇒ 永久卡死。
                //   新判据只回答「现在是不是二级结果态、且第一轮搜索有没有回来」：
                //     · 刚进二级、第一轮还在加载 ⇒ 不显示（保留原有「结果出来才出现」的入场观感）；
                //     · 之后只要完成过一轮（`loadedSearch` 非空）或已出错 ⇒ 恒显示，
                //       切换分类的 loading 期也不再隐藏（否则那 1.5s 里同样切不回去）。
                val showScopes = titleHidden && !searchActive && selectedPlugin == null &&
                    (loadedSearch != null || error != null)
                val fixedTopHeight = searchStatusBarTop + 18.dp + searchControlHeight +
                    if (showScopes) scopesHeight else 0.dp

                // 搜索框块（唯一实现）。[@fieldBackdrop] 决定采样哪一层：
                //   · 一级 header → barBackdrop（纯底色兜底，防成环）
                //   · 二级固定条 → searchBackdrop（固定条在录制层**外面**，整页内容随便采 ⇒
                //     glasmio 液态折射真的加载出来，圆 × 按压放大也不会采到图层外发黑）
                val searchBarBlock: @Composable (Backdrop, Modifier, Float) -> Unit = { fieldBackdrop, barModifier, barMorph ->
                    // 🔴 二级框是「新组合」出来的：showCloseButton 若一上来就是 true，
                    //   AnimatedVisibility 首次组合直接显示终态 ⇒ 没有 × 滑出 / 输入区缩短动画。
                    //   先 false、下一帧再打开 ⇒ 触发 glasmio 原版 300ms expand 动画（一镜到底）。
                    var closeReady by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) { closeReady = true }
                    CompositionLocalProvider(
                        LocalGlassColors provides defaultGlassColors(isMeloXDarkTheme()),
                    ) {
                        MeloXGlasmioSearchField(
                            query = queryField,
                            onQueryChange = { queryField = it; query = it.text },
                            active = searchActive,
                            onActiveChange = { active ->
                                if (active && !searchActive) {
                                    searchEnterScope.launch { listState.scrollToItem(0) }
                                }
                                searchActive = active
                            },
                            onClose = {
                                queryField = TextFieldValue("")
                                query = ""
                                searchActive = false
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            },
                            placeholder = stringResource(R.string.tab_search),
                            closeContentDescription = stringResource(R.string.search_clear),
                            onSearch = { input ->
                                val keyword = input.trim()
                                if (keyword.isNotBlank()) {
                                    recordHistory(keyword)
                                    query = keyword
                                    queryField = TextFieldValue(keyword)
                                    skipSearchDebounce = true
                                    searchTrigger += 1
                                }
                                searchActive = false
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            },
                            // 提交搜索后关闭键不消失（用户：「搜索后右边的圆 × 一直存在」）。
                            // closeReady 首帧 false → 下一帧 true ⇒ × 滑出 + 输入区缩短动画能播出来。
                            showCloseButton = titleHidden && closeReady,
                            // 🔴 2026-12-11（用户：「我要的液态搜索框呢 / 那个劣质搜索框还在」）：
                            //   底部这根是唯一搜索框，必须**恒为 glasmio 液态玻璃**。
                            //   原写法 `searchActive || titleHidden` 在浏览态两者皆 false
                            //   ⇒ 退化成纯色轨道胶囊（就是那个"劣质框"）。
                            materialActive = true,
                            // 🔴 二级固定框是新组合出来的，跳过材质 0→1 淡入、出场即液态，
                            //   避免先显示纯色胶囊 300ms（用户：「框先变灰再变回液态」）。
                            materialInstant = true,
                            // 球→条：p=0 时放大镜居中（和那颗球一致），长开后滑到左侧常规位。
                            morphProgress = barMorph,
                            backdrop = fieldBackdrop,
                            modifier = barModifier,
                        )
                    }
                }
                Box(Modifier.fillMaxSize()) {
                    // 录制层（官方结构：链上只挂 layerBackdrop + track；fade 在内部子层 ——
                    //   同链会让 Offscreen 与录制互为引用 ⇒ libhwui 渲染树环栈溢出）。
                    Box(
                        Modifier
                            .fillMaxSize()
                            .glasmioLayerBackdrop(searchBackdrop)
                            .glasmioTrackBackdropPosition(searchBackdrop),
                    ) {
                    // 🔴 2026-11-16：录制层内不透明实底（官方 GlasmioPageBody 结构）——
                    //   模糊采样有实底才真糊，避免「白纱漏东西」。普通 background 不成环。
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                    // 前景内容渐隐（录制层内部子层，官方 GlasmioPageBody 结构）。
                    // 🔴 2026-12-10 晚（用户：「结果页上滑还是有残留的渐进模糊，去掉」）：
                    //   二级（激活/结果）不再套内容区滚动渐隐 —— 固定条已自带半透明背板，
                    //   再叠一层 edge fade 会让结果列表顶部一直"发糊"。
                    Box(
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (titleHidden) Modifier
                                else Modifier.meloXScrollEdgeContentFade(searchEdge, searchStatusBarTop),
                            ),
                    ) {
                // 🔴 2026-11-16（用户：「搜索页上方有不透明块，无法显示内容」）：
                //   ⛔ 外层不能 padding(top=statusBar) —— 会把 LazyColumn 可视区压到状态栏
                //   下方，内容滚到顶也填不满状态栏区，录制层采样空 ⇒ 顶部露实底白块。
                //   正解（同发现页）：列表全高，避让走 header 首个 spacer，内容可滚穿顶部供采样。
                Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (window.supportsTwoPane) window.gutter else 0.dp),
                ) {
        // 🔴 2026-12-10 晚（用户：「一级搜索页的搜索框怎么焊死了」）：
        //   标题 + 搜索框回到**滚动列表 header**（一级随内容滚、上滑大标题缩小），
        //   只有进二级时才靠标题高度塌缩把它们推到标题位 —— 始终一根搜索框、无 overlay：
        //   · 一级：标题 + 搜索框在 header 里随列表滚（原行为，不焊死）
        //   · 二级（激活 / 结果）：标题高度 0 + 淡出 ⇒ 搜索框落到标题位；内容换历史 / 候选
        //   · × ：清词 + 失焦 ⇒ 标题升回
        //   🔴 与 searchMorph 同一条 260ms 快出缓收曲线（同一个 easing 实例）⇒ 标题收起
        //   与框上升严格同拍，不会再出现"标题已经没了、框还在半路"的错位。
        val titleCollapseSpec = remember(searchMoveEasing) {
            tween<Dp>(durationMillis = 260, easing = searchMoveEasing)
        }
        val animatedTitleHeight by animateDpAsState(
            targetValue = if (titleHidden) 0.dp else titleBlockHeight,
            animationSpec = titleCollapseSpec,
            label = "searchTitleCollapse",
        )
        // 一级 header 里的搜索框：底色兜底层（barBackdrop）+ 搜索框，一块随列表滚。
        // （二级固定条用的是上方 searchBarBlock(searchBackdrop)，采样整页录制层。）
        val levelOneSearchBar: @Composable () -> Unit = {
            Box(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .matchParentSize()
                        .glasmioLayerBackdrop(barBackdrop),
                ) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                }
                CompositionLocalProvider(
                    LocalGlassColors provides defaultGlassColors(isMeloXDarkTheme()),
                ) {
                    MeloXGlasmioSearchField(
                        query = queryField,
                        onQueryChange = { queryField = it; query = it.text },
                        active = searchActive,
                        onActiveChange = { active ->
                            if (active && !searchActive) {
                                searchEnterScope.launch { listState.scrollToItem(0) }
                            }
                            searchActive = active
                        },
                        onClose = {
                            queryField = TextFieldValue("")
                            query = ""
                            searchActive = false
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        },
                        placeholder = stringResource(R.string.tab_search),
                        closeContentDescription = stringResource(R.string.search_clear),
                        onSearch = { input ->
                            val keyword = input.trim()
                            if (keyword.isNotBlank()) {
                                recordHistory(keyword)
                                query = keyword
                                queryField = TextFieldValue(keyword)
                                skipSearchDebounce = true
                                searchTrigger += 1
                            }
                            searchActive = false
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        },
                        // 提交搜索后关闭键不消失（用户：「搜索后右边的圆 × 一直存在」）。
                        showCloseButton = titleHidden,
                        // 一级也开液态玻璃 ⇒ 与二级材质一致，点击进去只有标题塌缩 + 上移、
                        // 材质不突变 ⇒ 一镜到底。一级采纯底色 barBackdrop（在录制层内不能采真实内容，会成环）。
                        materialActive = true,
                        backdrop = barBackdrop,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }

        // 各内容分支共用的列表 header：
        //   一级（浏览） = 大标题 + 搜索框（随列表滚，上滑标题缩小）；
        //   二级（激活/结果） = 只有 provider 行（搜索框 + 分类栏已固定在页面顶部 overlay 里）。
        val searchHeaderBody: @Composable () -> Unit = {
            // 🔴 大标题**不再**包 `if (!titleHidden)`：那会让 97dp 在一帧内从组合里消失，
            //   header 高度瞬降 ⇒ 列表内容猛地上跳（用户：「背景突然上移」）。
            //   现在始终组合，高度交给 animatedTitleHeight（spring 97→0，与 searchMorph 同参数），
            //   alpha 随 morph 淡出 ⇒ 标题连续收起、内容连续上移、框连续升起，三者同拍。
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(animatedTitleHeight)
                    .clipToBounds()
                    .graphicsLayer { alpha = 1f - searchMorph.value.coerceIn(0f, 1f) },
            ) {
                MeloXIosTopBar(
                    title = stringResource(R.string.tab_search),
                    collapseProgress = searchCollapse,
                )
            }
            // 🔴 二级→一级不跳的关键：**一级框高度恒定占位**（48dp，下面内容不会被顶跳），
            //   只用 alpha 阶跃切换可见性：morph=1（二级）透明 ⇒ 只看见顶部那根下降的二级框，
            //   不会两条；morph=0（一级）显现，正好与降到底的二级框重合 ⇒ 无缝交接。
            //   阶跃（不是渐变）避免中间态两个半透明框同时可见。
            //   这 48dp 同时就是二级态给顶部固定条让出的 reserve ⇒ header 总高
            //   一级 18+97+48、二级 18+0+48，全程连续，不再需要单独的 reserve 项。
            val levelOneAlpha = if (searchMorph.value <= 0.001f) 1f else 0f
            Box(Modifier.graphicsLayer { alpha = levelOneAlpha }) {
                levelOneSearchBar()
            }

        }
        // 内容 header：一级避让状态栏；二级让出整个悬浮固定区的高度（搜索框 + 分类栏），
        // 这样列表内容从固定区下方开始、滚上去能钻进固定区背后（半透明 ⇒ 透得过去）。
        val searchHeader: @Composable () -> Unit = {
            // 🔴 二级态那 48dp「框位」留白**不在这里补**了 —— 一级框在 header body 里
            //   已经是恒定 48dp 占位，两者同时存在会重复、把内容顶下去 48dp
            //   （morph=1 时总高会变成 18+48+48=114 而非 66）。这里只留结果页分类栏的让位。
            Spacer(Modifier.height(searchStatusBarTop + 18.dp + (if (showScopes) scopesHeight else 0.dp)))
            searchHeaderBody()
        }

        Box(Modifier.weight(1f)) {
            // 内容录制层：只录列表内容（不含搜索框自身）+ 实底，带位置跟踪 ——
            //   固定条采样它，液态折射才有真实画面可折、坐标也对得上。
            // 🔴 内容层始终保持**不透明**：它同时是 contentBackdrop 的录制源，
            //   半透明会污染采样（液态框变纯色灰）。淡入淡出已撤（见 LaunchedEffect）。
            Box(
                Modifier
                    .fillMaxSize()
                    .glasmioLayerBackdrop(contentBackdrop)
                    .glasmioTrackBackdropPosition(contentBackdrop),
            ) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
            when {
                // 🔴 激活态：浏览内容整棵不组合（不留旧界面），只显示历史（空词）/ 候选（有词），
                //   直接在固定搜索框下方。搜索框未提交前，主搜索 LaunchedEffect 已跳过（见下）。
                contentActive -> SearchActiveContent(
                    query = query,
                    header = searchHeader,
                    history = searchHistory,
                    suggestions = searchSuggestions,
                    onHistoryClick = { word ->
                        query = word
                        queryField = TextFieldValue(word)
                        recordHistory(word)
                        skipSearchDebounce = true
                        searchTrigger += 1
                        searchActive = false
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    },
                    onHistoryRemove = { word ->
                        SearchHistoryStore.remove(context, word)
                        searchHistory = SearchHistoryStore.load(context)
                    },
                    onHistoryClear = {
                        SearchHistoryStore.clear(context)
                        searchHistory = emptyList()
                    },
                    onSuggestionClick = { word ->
                        query = word
                        queryField = TextFieldValue(word)
                        recordHistory(word)
                        skipSearchDebounce = true
                        searchTrigger += 1
                        searchActive = false
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    },
                )
                selectedPlugin != null -> PluginSearchResults(providerRegistry, selectedPlugin, query, pluginGeneration, header = searchHeader)
                query.isBlank() && source == MusicSource.Netease -> SearchDiscovery(
                    state = listState,
                    header = searchHeader,
                    recommendations = recommendations,
                    onPlaylist = { openDetail(SearchDetailDestination.Netease(it.asSearchItem())) },
                    sharedTransitionScope = searchSharedScope,
                     selectedKey = homeSelectedKey,
                     onCategory = { category ->
                         onDetailSelected()
                        if (category == "播客") {
                            subPageContent = SearchSubPage.Podcast
                            podcastDiscovery = true
                        } else {
                            subPageContent = SearchSubPage.Category(category)
                            categoryTitle = category
                            loading = true; error = null
                            scope.launch {
                                searchCatch("类别加载失败") { library.explorePlaylists(category, 50) }
                                    .onSuccess { categoryPlaylists = it }
                                    .onFailure { error = it.message ?: "类别加载失败" }
                                loading = false
                            }
                        }
                    },
                )
                query.isBlank() -> ProviderSearchDiscovery(
                    state = listState,
                    header = searchHeader,
                    source = source,
                    recommendations = providerRecommendations,
                    onPlaylist = { openDetail(SearchDetailDestination.Provider(ProviderSearchDestination.Playlist(it))) },
                    sharedTransitionScope = searchSharedScope,
                    selectedKey = homeSelectedKey,
                )
                // 🔴 2026-12-18：歌曲分类（unified 或非网易云）的加载态改由 ProviderSearchSongResults
                //   内的「缓存圆弧」承接（用户：加载要有缓存过冲），这里排除它，避免全局 spinner 抢走。
                loading && !(kind == MeloXSearchKind.Songs && songRoute.showsProviderRows) -> LazyColumn(state = resultListState, modifier = Modifier.fillMaxSize()) {
                    item(key = "search_header") { searchHeader() }
                    item { Box(Modifier.fillMaxWidth().padding(top = 120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = SearchAccent) } }
                }
                error != null -> LazyColumn(state = resultListState, modifier = Modifier.fillMaxSize()) {
                    item(key = "search_header") { searchHeader() }
                    item { Box(Modifier.fillMaxWidth().padding(top = 120.dp), contentAlignment = Alignment.Center) { Text(error.orEmpty(), color = MaterialTheme.colorScheme.error) } }
                }
                kind == MeloXSearchKind.Songs && songRoute.showsProviderRows -> Box(
                    Modifier.fillMaxSize().padding(top = fixedTopHeight),
                ) { ProviderSearchSongResults(
                    state = resultListState,
                    // 结果态：搜索框 + 分类栏由顶部悬浮固定条提供（唯一一根，header 不再重复渲染）。
                    // 列表用**外层 padding** 裁在固定条下方（不是 contentPadding）：内容永不进入
                    // 固定条区域，第一首滚到顶也不会被半透明框压住 —— 对齐网易云。
                    header = null,
                    topInset = 0.dp,
                    // 分页移到结果列表末尾：原先固定在顶部会把标题/搜索框顶出可视区。
                    footer = {
                        if (providerSearchPage > 1 || providerSearchHasMore) {
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    enabled = providerSearchPage > 1,
                                    onClick = {
                                        providerSearchPage--
                                        scope.launch { resultListState.scrollToItem(0) }
                                    },
                                ) { Text(stringResource(R.string.search_previous_page)) }
                                Text(stringResource(R.string.search_page_number, providerSearchPage), style = MaterialTheme.typography.labelLarge)
                                TextButton(
                                    enabled = providerSearchHasMore,
                                    onClick = {
                                        providerSearchPage++
                                        scope.launch { resultListState.scrollToItem(0) }
                                    },
                                ) { Text(stringResource(R.string.search_next_page)) }
                            }
                        }
                    },
                    values = visibleProviderSongs,
                    failures = unifiedFailures,
                    showSource = unifiedEnabled,
                    // 🔴 2026-12-18：加载中且无结果 → 显示缓存圆弧；空结果 → 下拉歌曲区重新搜索。
                    loading = loading,
                    onRefresh = {
                        skipSearchDebounce = true
                        searchTrigger += 1
                    },
                    onPlay = { index ->
                        ProviderPlaybackCommands.playQueueAt(
                            context = context,
                            tracks = visibleProviderSongs,
                            selectedIndex = index,
                            onFailure = { failure -> error = failure.message ?: "播放失败" },
                        )
                    },
                ) }
                kind == MeloXSearchKind.Songs -> SearchSongResults(
                    state = resultListState,
                    header = searchHeader,
                    values = visibleSongs,
                    onPlay = { song -> PlaybackCommands.playQueue(context, visibleSongs, song.id) },
                    onMore = { selectedActionSong = it },
                    onLike = { song ->
                        // ★ 2026-11-29 收藏丢库修复：走 NeteaseFavoriteSync（应用级协程 + 补写队列），
                        //   不再挂在本界面 scope 上被取消。
                        com.lladlam.melox.core.network.NeteaseFavoriteSync.submit(
                            cookie = NeteaseSessionStore.readCookie(appContext),
                            songId = song.id,
                            liked = true,
                            queueOffline = true,
                        )
                    },
                )
                source != MusicSource.Netease && kind == MeloXSearchKind.Playlists -> ProviderSearchMediaResults(
                    state = resultListState,
                    header = searchHeader,
                    values = providerPlaylists.map { ProviderSearchDestination.Playlist(it) },
                    onOpen = { openDetail(SearchDetailDestination.Provider(it)) },
                    sharedTransitionScope = searchSharedScope,
                    selectedKey = homeSelectedKey,
                )
                source != MusicSource.Netease && kind == MeloXSearchKind.Albums -> ProviderSearchMediaResults(
                    state = resultListState,
                    header = searchHeader,
                    values = providerAlbums.map { ProviderSearchDestination.Album(it) },
                    onOpen = { openDetail(SearchDetailDestination.Provider(it)) },
                    sharedTransitionScope = searchSharedScope,
                    selectedKey = homeSelectedKey,
                )
                source != MusicSource.Netease && kind == MeloXSearchKind.Artists -> ProviderSearchMediaResults(
                    state = resultListState,
                    header = searchHeader,
                    values = providerArtists.map { ProviderSearchDestination.Artist(it) },
                    onOpen = { openDetail(SearchDetailDestination.Provider(it)) },
                )
                else -> SearchMediaResults(
                    state = resultListState,
                    header = searchHeader,
                    values = media,
                    onOpen = { item ->
                        when (item.kind) {
                            MeloXSearchKind.Albums, MeloXSearchKind.Artists, MeloXSearchKind.Podcasts -> MeloXCollectionDetailActivity.launch(context, item)
                            MeloXSearchKind.Users -> MeloXAccountActivity.launch(context, item.id)
                            else -> openDetail(SearchDetailDestination.Netease(item))
                        }
                    },
                    sharedTransitionScope = searchSharedScope,
                    selectedKey = homeSelectedKey,
                )
                }
            }
        }
            }
                    } // 前景渐隐内部层闭合（官方结构）
                    } // 录制层 Box 闭合
                    // 🔴 2026-12-10 深夜（用户三条）：① 固定条原来那层白色半透明背板 = 「一层白纱」，
                    //   删掉；只在搜索框**上方**（状态栏一带）留普通模糊。
                    //   ② 搜索框的 glasmio 液态材质没加载；③ 圆 × 按压放大时上下出现黑线。
                    //   ②③ 同一根因：固定条此前放在录制层 searchBackdrop **内部**，只能采样一小块
                    //   纯色假层（真采样整页会成环 ⇒ RenderThread 栈溢出），液态折射没有内容可折
                    //   （看着像"没加载"），圆钮放大 4dp 就采到假层边界外 ⇒ 上下发黑。
                    //   修法：固定条搬到录制层**外面**（它本来就该浮在最上层），直接采样整页
                    //   searchBackdrop —— 有真内容 ⇒ 液态加载；图层覆盖全屏 ⇒ 放大不再采到界外。
                    // 🔴 退出动画：titleHidden 变 false 后不能立刻移除二级框，否则 × 的缩回动画
                    //   来不及播（和展开时同一问题，反过来）。等 morph 归零（spring 动画走完）再移除，
                    //   期间二级框 translationY 随 morph 从顶位降回原位、zIndex 2 盖在一级框上，
                    //   视觉连续 ⇒ 恢复也有一镜到底动画。
                    if (titleHidden || searchMorph.value > 0f) {
                        // ① 渐进模糊带：从搜索框上方扩到「框 + 分类栏」整段（用户：「范围大概是分类栏那边」）。
                        //   只作用于二级/结果页固定条，不碰一级搜索页的内容列表。
                        // 🔴 2026-12-15（用户：「还有一条横线穿过搜索框」）：
                        //   带底此前被 Plain 档收到搜索框内部，框外露出一条整屏硬线。
                        //   两个数必须用同一个变量：
                        //     · 节点高 = 基准 + blurTail + [MeloXTopBlurPlainLift]
                        //     · plainTail = blurTail
                        //   ⇒ Plain 档带底 = 节点高 − blurTail − lift = **基准**（框底/栏底）；
                        //     Progressive 档带底 = 基准 + blurTail + lift（多出的一截正好把半径收到 0）。
                        //   ⛔ 不要把 tail 和 plainTail 分开写死：之前 tail=12 / plainTail=24 差 12dp，
                        //     再叠 8dp lift ⇒ 带底比框底高 20dp，就是那条线。
                        val blurTail = if (showScopes) 24.dp else 0.dp
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .height(
                                    searchStatusBarTop + 10.dp + searchControlHeight +
                                        (if (showScopes) scopesHeight else 0.dp) +
                                        blurTail + MeloXTopBlurPlainLift,
                                ),
                        ) {
                            if (showScopes) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .meloXTopFadeBackdrop(
                                            backdrop = searchBackdrop,
                                            progress = 1f,
                                            tint = MaterialTheme.colorScheme.background,
                                            // 与节点高里的 blurTail 同一个值；普通档会连 lift 一起裁掉。
                                            plainTail = blurTail,
                                        ),
                                )
                            } else {
                                // 🔴 2026-12-15（用户：「横线下移了，但是还在」）：
                                //   输入态背景本来就是纯色，模糊没有内容可糊，只会在带底
                                //   留下一条整屏硬边（框外 x=10/1050 可见、框内被框盖住 ⇒
                                //   读作「一条横线穿过搜索框」）。带越短底边残留模糊越强，
                                //   首页那条带高 96dp 所以看不出来。
                                //   ⇒ 输入态直接画**纯色背板**：观感与模糊完全一致（底下就是纯色），
                                //     硬边消失；结果态（列表会在带下滚动）仍然走模糊。
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background),
                                )
                            }
                        }
                        Column(
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .zIndex(2f)
                                // 🔴 2026-12-18（用户：「点分类栏和歌曲之间的空隙会进入搜索框」）：
                                //   固定条这一列内部有留白（分类栏上下各 12dp、列表裁剪位比条底多出的
                                //   那截），这些位置原本没有可点击节点 ⇒ 点击**穿透**到下面的页面，
                                //   命中搜索框的 `clickable { onActiveChange(true) }` 而弹键盘。
                                //   这里吞掉落在固定条空白处的点击：子节点（框 / 分类栏）先消费，
                                //   只有没被子节点接住的空白才会走到这里 ⇒ 不改变既有交互。
                                .pointerInput(Unit) { detectTapGestures(onTap = { }) }
                                .padding(horizontal = if (window.supportsTwoPane) window.gutter else 0.dp),
                        ) {
                            // 二级固定条：标题塌缩后搜索框落到标题位，采样整页录制层（液态折射有真内容）。
                            //   morph=1f：这根框始终是整条，不做球→条 morph。
                            // 🔴 退出（二级→一级）：用 translationY 让这根框从顶部**降回一级框原位**，
                            //   与 header 里那根重合后才撤掉 ⇒ 全程一条框、不会两条分离。
                            //   进二级反向：从一级位升到顶部。漏掉这段会变成瞬间跳变 + 两条框并存。
                            // 🔴 二级/结果页固定条上移 8dp（18→10），一级搜索页的 Spacer 在 searchHeader 里、不受影响。
                            Spacer(Modifier.height(searchStatusBarTop + 10.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        // 🔴 2026-12-12 修「退出后框停一下再下移跳变」：
                                        //   二级固定条上移了 8dp（留白 18→10），但一级框仍在 statusBar+18dp+97dp。
                                        //   落点必须补上这 8dp（97+8=105），否则二级框降到 107dp 停住、
                                        //   撤掉后一级框在 115dp 出现 ⇒ 下移 8dp 跳变。
                                        //   现在降到 115dp 与一级框重合，交接无跳；进入时从 115dp 升起也连续。
                                        translationY =
                                            (1f - searchMorph.value.coerceIn(0f, 1f)) *
                                                (titleBlockHeight + 8.dp).toPx()
                                    },
                            ) {
                                searchBarBlock(
                                    contentBackdrop,
                                    Modifier.padding(horizontal = 20.dp),
                                    1f,
                                )
                            }
                            // 分类栏：二级结果态的**导航**（唯一切换入口），判据见上方 `showScopes` ——
                            // 一旦第一轮搜索回来就恒显示，空结果 / 出错 / 切换分类的 loading 期都不隐藏。
                            if (showScopes) {
                                SearchScopes(
                                    kind = kind,
                                    availableKinds = availableKinds,
                                    onKind = { kind = it },
                                    backdrop = contentBackdrop,
                                )
                            }
                        }
                    }
                    // 🔴 玻璃 overlay / 折叠小标题：**只在二级以下（一级浏览态）**组合。
                    //   一级保持原样（11-15 对齐 glasmio 那版）：玻璃带 = statusBar + 96dp，
                    //   滚动时渐进模糊（顶部最强 → 40dp 内归零）+ 居中折叠小标题淡入接管大标题。
                    //   二级（激活/结果）的固定条自己就是半透明背板，再叠模糊/居中标题
                    //   就是"残留发糊 + 又冒出居中搜索"（用户两次点名要删）。
                    if (!titleHidden) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .height(searchStatusBarTop + 96.dp),
                        ) {
                            if (searchEdge > 0f) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        // 🔴 2026-11-16（用户：「渐进模糊不对，参考 meilox / glasmio」）：
                                        //   材质 = glasmio 官方渐进模糊（顶部最强→底部归零），
                                        //   渐显仍走 searchEdge（跟手连续值）。
                                        .meloXTopFadeBackdrop(
                                            backdrop = searchBackdrop,
                                            progress = searchEdge,
                                            tint = MaterialTheme.colorScheme.background,
                                            // 带高 = 状态栏 + 96dp；普通档裁到搜索框底
                                            // （状态栏 + 10 + 48），尾巴 38dp 不画。
                                            plainTail = 38.dp,
                                        ),
                                )
                            }
                            // 🔴 2026-12-13：横屏关分屏 ⇒ 顶部由 tab 胶囊栏接管，
                            //   折叠小标题不画（与大标题同一口径）。
                            if (!com.lladlam.melox.ui.glass.meloXLandscapeHidesRootTitle()) {
                                Text(
                                    text = stringResource(R.string.tab_search),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .graphicsLayer {
                                            val p = searchCollapse.coerceIn(0f, 1f)
                                            alpha = p
                                            val scale = .92f + .08f * p
                                            scaleX = scale
                                            scaleY = scale
                                        }
                                        .padding(top = searchStatusBarTop + 14.dp),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                    }
                } // 主页内容外层 Box 闭合
        }
        // 整页子页面层：分类页（浏览类别 → 排行榜等）/ 播客页 / 没有 hero 的详情页（provider 歌手）。
        // 这几类没有可 morph 的 hero 封面，走「整页推入」：自带不透明背板 + 从右侧满宽滑入
        // 盖住主页，主页同步向左视差退让；退回时反向滑出。和「设置 → 详情页」同一套动作。
        // ⚠ 背板必须在这里自己画：MeloX 的页面本身都是透明底、不透明背板只在 MeloXApp 根部
        //   画一次；不补背板，整页滑入的全程会把下层列表透出来，观感是撕裂而不是推入。
        // 内容取 subPageContent（返回时不清），退场动画期间才有东西可画。
        MeloXInterruptiblePage(
            visible = subPageOpen,
            onBack = {
                when {
                    podcastDiscovery -> podcastDiscovery = false
                    selectedDetail != null -> selectedDetail = null
                    else -> categoryTitle = null
                }
            },
            retreatProgress = { 0f },
            modifier = Modifier.fillMaxSize().zIndex(1f),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
            when (val page = subPageContent) {
                // ⚠ 组合**本身**推到推入落定之后（见 `subPageComposed`）⇒ 动画窗口里只剩轻量占位：
                //   嵌套 STL / PullToRefreshBox / 无限进度动画 / 列表 / 图片解码全都不进动画帧。
                //   因此这里不再需要 `deferLoadMillis` —— 那是「已组合但先不拉数据」的半套补救，
                //   治不了「组合本身占 UI 线程」这一半。
                SearchSubPage.Podcast -> if (subPageComposed) MeloXPodcastScreen(
                    // 推入层 Box 自己不吃状态栏（兄弟子页都各自在内部 statusBarsPadding），
                    // 播客首页这里也必须让出，否则大标题会顶进状态栏。
                    applyStatusBarPadding = true,
                ) else MeloXSubPagePlaceholder()
                is SearchSubPage.Category -> SearchCategoryPage(
                    title = page.title,
                    values = categoryPlaylists,
                    loading = loading,
                    error = error,
                    onBack = { categoryTitle = null; error = null },
                    onPlaylist = { openDetail(SearchDetailDestination.Netease(it.asSearchItem())) },
                    sharedTransitionScope = searchSharedScope,
                    selectedKey = selectedDetail?.key,
                )
                // provider 歌手详情同样「推入里没有 sharedElement 两端」⇒ 同样可以晚组合。
                is SearchSubPage.Detail -> if (subPageComposed) SearchCollectionDetail(
                    destination = page.destination,
                    universal = universal,
                    library = library,
                    providerRegistry = providerRegistry,
                    onBack = { selectedDetail = null },
                ) else MeloXSubPagePlaceholder()
                null -> Unit
            }
            }
        }
        // 详情覆盖层。zIndex 要压在整页子页面层之上（从分类页点歌单时两层同时在场）。
        // visible 只由 selectedDetail 驱动，内容取 overlayDetail（返回时不清），
        // 于是退出过渡期间详情子树仍在组合里，封面才有机会一镜到底 morph 回结果卡片。
        MeloXInterruptiblePage(
            visible = overlayDestination != null,
            onBack = { selectedDetail = null },
            retreatProgress = { detailBackProgress.value },
            modifier = Modifier.fillMaxSize().zIndex(2f),
        ) {
            val detailVisibilityScope = this
            overlayDetail?.let { destination ->
                SearchCollectionDetail(
                    destination = destination,
                    universal = universal,
                    library = library,
                    providerRegistry = providerRegistry,
                    onBack = { selectedDetail = null },
                    sharedTransitionScope = searchSharedScope,
                    animatedVisibilityScope = detailVisibilityScope,
                    artworkSharedKey = searchArtworkSharedKey(destination),
                )
            }
        }
    }
    } // SharedTransitionLayout
    selectedActionSong?.let { song ->
        MeloXSongActionsOverlay(
            song = song,
            queue = visibleSongs,
            visible = true,
            onDismiss = { selectedActionSong = null },
        )
    }
}

@Composable
private fun PluginSearchResults(
    registry: com.lladlam.melox.core.music.provider.MusicProviderRegistry,
    sourceValue: String,
    query: String,
    generation: Long,
    header: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val state = rememberLazyListState()
    PluginCatalogBrowser(registry, sourceValue, query, generation, header = header,
        onOpenServices = { com.lladlam.melox.ui.provider.MeloXProviderServicesActivity.launch(context) }) { tracks, isPlaylist ->
        ProviderSearchSongResults(
            state = state,
            values = tracks,
            failures = emptyList(),
            showSource = true,
            locatePlaying = isPlaylist,
            onPlay = { index -> ProviderPlaybackCommands.playQueueAt(context, tracks, index) },
        )
    }
}

/**
 * 结果卡片封面与详情 hero 共用的配对 key。带前缀是为了避免同一作用域内撞 key
 * （「热门推荐」与结果列表可能含同一个歌单）。key 直接复用
 * [SearchDetailDestination.key]，于是「点了哪张卡」和「详情开到哪个目的地」
 * 必然算出同一个 key。
 */
private const val SearchArtworkKeyPrefix = "search-collection-artwork-"

private fun searchArtworkSharedKey(destination: SearchDetailDestination): String =
    SearchArtworkKeyPrefix + destination.key

private fun searchArtworkSharedKey(destinationKey: String): String =
    SearchArtworkKeyPrefix + destinationKey

/**
 * 把结果卡片封面挂到宿主顶层的 SharedTransitionLayout 上，使搜索页打开歌单/专辑时
 * 封面能从卡片位置一镜到底 morph 到详情 hero。scope 为空（未接入共享元素的场景）
 * 时原样返回，不影响常规渲染。
 */
@Composable
@OptIn(ExperimentalSharedTransitionApi::class)
private fun Modifier.meloXSearchSharedArtwork(
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    key: String,
): Modifier {
    if (LocalMeloXListDetail.current || sharedTransitionScope == null || animatedVisibilityScope == null) return this
    return with(sharedTransitionScope) {
        this@meloXSearchSharedArtwork.sharedElement(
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

/**
 * 被点选中的那张卡必须真的进入 exit 过渡，共享元素才会配对：
 * 恒可见（`AnimatedVisibility(visible = true)`）是配不上的。
 */
@Composable
private fun SearchCardVisibility(
    destinationKey: String,
    selectedKey: String?,
    modifier: Modifier = Modifier,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = LocalMeloXListDetail.current || destinationKey != selectedKey,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = modifier,
        label = "search-card-$destinationKey",
        content = content,
    )
}

@Composable
private fun MeloXSearchKind.localizedTitle() = stringResource(when (this) {
    MeloXSearchKind.Songs -> R.string.library_page_songs
    MeloXSearchKind.Albums -> R.string.library_browse_albums
    MeloXSearchKind.Artists -> R.string.library_browse_artists
    MeloXSearchKind.Playlists -> R.string.library_page_playlists
    MeloXSearchKind.Podcasts -> R.string.library_page_podcasts
    MeloXSearchKind.Users -> R.string.search_users
})

@Composable
private fun SearchScopes(
    kind: MeloXSearchKind,
    availableKinds: List<MeloXSearchKind>,
    onKind: (MeloXSearchKind) -> Unit,
    backdrop: Backdrop,
) {
    // 🔴 2026-12-15（用户：「分类栏换成 glasmio 的 segmented control」，高 36dp、间距实机再调）：
    //   ⛔ 不再手画胶囊玻璃 —— 整块交给库的 `GlasmioSegmentedControl`，标签 13sp/maxLines=1
    //   （中文两字，6 格时每格约 53dp，不截断），选中指示块可按住拖动跨格。
    //   🔴 背板**必须显式传**页面 contentBackdrop：库的参数默认值读 `LocalGlassBackdrop`，
    //      宿主没 provide 时拿到空背板 ⇒ 长按指示块按色彩矩阵算出异常黑/白
    //      （设置页 2026-12-12 踩过，见 MeloXMaterialSettingsPage 的注释）。
    val items = availableKinds.map { it to it.localizedTitle() }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val widest = items.maxOfOrNull { (_, label) ->
        measurer.measure(label, style = androidx.compose.ui.text.TextStyle(
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold
        )).size.width
    } ?: 0
    val cellWidth = with(LocalDensity.current) { widest.toDp() + 18.dp }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        val controlWidth = maxOf(maxWidth, cellWidth * items.size)
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            GlasmioSegmentedControl(
                items = items,
                selected = kind,
                onSelected = onKind,
                backdrop = backdrop,
                modifier = Modifier.width(controlWidth),
                height = 36.dp,
            )
        }
    }
}

@Composable
private fun SearchDiscovery(
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
    recommendations: List<NeteasePlaylistSummary>,
    onPlaylist: (NeteasePlaylistSummary) -> Unit,
    onCategory: (String) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    selectedKey: String? = null,
) {
    val window = rememberMeloXWindowInfo()
    val categoryColumns = window.gridColumns.coerceIn(2, 4)
    LazyColumn(
        state = state,
        // 触顶/触底橡胶回弹触感。
        modifier = Modifier.fillMaxSize().meloXEdgeOverscrollHaptic(state),
        contentPadding = PaddingValues(bottom = MeloXBottomContentClearance),
    ) {
        header?.let { h -> item(key = "search_header") { h() } }
        if (recommendations.isNotEmpty()) {
            item { Text(stringResource(R.string.search_trending), modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 12.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(recommendations, key = { it.id }) { p ->
                        val destinationKey = SearchDetailDestination.Netease(p.asSearchItem()).key
                        SearchCardVisibility(
                            destinationKey = destinationKey,
                            selectedKey = selectedKey,
                            modifier = Modifier.animateItem(),
                        ) {
                            val cardVisibilityScope = this
                            Column(
                                Modifier
                                    .width(160.dp)
                                    .clickable {
                                        onPlaylist(p)
                                    },
                            ) {
                                // 封面单独包一层 Box 承载 sharedElement：size/clip 放在
                                // sharedElement 之后，阴影之类的外部效果严禁进这条链。
                                Box(
                                    Modifier
                                        .meloXSearchSharedArtwork(
                                            sharedTransitionScope = sharedTransitionScope,
                                            animatedVisibilityScope = cardVisibilityScope,
                                            key = searchArtworkSharedKey(destinationKey),
                                        )
                                        .size(160.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                ) {
                                    AsyncImage(thumbnailArtwork(p.coverUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                                Text(p.name, modifier = Modifier.padding(top = 7.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
        item { Text(stringResource(R.string.search_browse), modifier = Modifier.padding(start = 20.dp, top = 26.dp, bottom = 12.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        items(SearchCategories.keys.filter { it != "播客" || MeloXSettingsRuntime.podcastsEnabled }.chunked(categoryColumns)) { pair ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { category -> SearchCategoryCard(category, Modifier.weight(1f)) { onCategory(category) } }
                repeat(categoryColumns - pair.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ProviderSearchDiscovery(
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
    source: MusicSource,
    recommendations: List<MusicPlaylistSummary>,
    onPlaylist: (MusicPlaylistSummary) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    selectedKey: String? = null,
) {
    LazyColumn(
        state = state,
        // 触顶/触底橡胶回弹触感。
        modifier = Modifier.fillMaxSize().meloXEdgeOverscrollHaptic(state),
        contentPadding = PaddingValues(bottom = MeloXBottomContentClearance),
    ) {
        header?.let { h -> item(key = "search_header") { h() } }
        if (recommendations.isNotEmpty()) {
            item { Text(stringResource(R.string.search_trending), modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 12.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(recommendations, key = { "${it.id.sourceId.value}:${it.id.value}" }) { p ->
                        val destinationKey = SearchDetailDestination.Provider(ProviderSearchDestination.Playlist(p)).key
                        SearchCardVisibility(
                            destinationKey = destinationKey,
                            selectedKey = selectedKey,
                            modifier = Modifier.animateItem(),
                        ) {
                            val cardVisibilityScope = this
                            Column(Modifier.width(160.dp).clickable { onPlaylist(p) }) {
                                Box(
                                    Modifier
                                        .meloXSearchSharedArtwork(
                                            sharedTransitionScope = sharedTransitionScope,
                                            animatedVisibilityScope = cardVisibilityScope,
                                            key = searchArtworkSharedKey(destinationKey),
                                        )
                                        .size(160.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                ) {
                                    AsyncImage(thumbnailArtwork(p.artworkUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                                Text(p.title, modifier = Modifier.padding(top = 7.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.search_source_hint, source.displayName), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
            }
        }
    }
}

@Composable
private fun SearchCategoryCard(title: String, modifier: Modifier, onClick: () -> Unit) {
    val tint = when (title.hashCode().mod(5)) {
        0 -> Color(0xFFB84029); 1 -> Color(0xFF6543D9); 2 -> Color(0xFF08786D); 3 -> Color(0xFFC42565); else -> Color(0xFF2463C9)
    }
    Box(
        modifier
            .heightIn(min = 96.dp)
            .clip(MeloXShapes.compact)
            .background(tint)
            .clickable(onClick = onClick)
            .padding(14.dp),
        contentAlignment = Alignment.BottomStart,
    ) { Text(categoryLabel(title), color = Color.White, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold) }
}

/**
 * 歌曲区「缓存圆弧」：环形进度从 0 充到 1，末端带**弹簧过冲**（越过满圈再回弹），
 * 而不是 0→100 直跳（用户：加载要有缓存过冲，而不是什么都没有直接跳变）。
 * 充电期间循环：充满稍停后从头再充，模拟持续缓存。
 */
@Composable
private fun MeloXCacheArc(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    strokeWidth: Dp = 3.dp,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            progress.animateTo(
                1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            delay(420)
            progress.snapTo(0f)
        }
    }
    // Canvas 的 draw 块不是 @Composable，MaterialTheme 必须在外面读好再传进去。
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val arcColor = SearchAccent
    Canvas(modifier = modifier.size(size)) {
        val stroke = strokeWidth.toPx()
        val inset = stroke / 2
        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
        // 底环：满圈浅色轨道。
        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        // 进度弧：过冲时 sweep>360 画满圈（越过 100%），回弹时露出缺口，即「缓存过冲」。
        val sweep = 360f * progress.value.coerceAtLeast(0f)
        drawArc(
            color = arcColor,
            startAngle = -90f,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

@Composable
internal fun ProviderSearchSongResults(
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    /** 顶部固定条（搜索框 + 分类栏）占位：结果态列表整体下移，第一首不会被悬浮条压住。 */
    topInset: Dp = 0.dp,
    values: List<MusicTrack>,
    failures: List<UnifiedMusicService.SearchFailure>,
    showSource: Boolean,
    /** 本分类正在请求且尚无结果：显示圆弧，而不是一片空白（加载完再出内容）。 */
    loading: Boolean = false,
    /** 空结果时下拉重新搜索。 */
    onRefresh: (() -> Unit)? = null,
    locatePlaying: Boolean = false,
    onPlay: (Int) -> Unit,
) {
    val context = LocalContext.current
    val providerDownloads = remember(context) { MeloXProviderDownloadStore.get(context) }
    val providers = remember(context) { MeloXMusicProviders.create(context) }
    var actionTrack by remember { mutableStateOf<MusicTrack?>(null) }
    val playback = com.lladlam.melox.ui.player.LocalMeloXPlaybackState.current
    val playing = if (locatePlaying) playback?.mediaId?.let(com.lladlam.melox.playback.PlaybackTrackIdentity::decode) else null
    val occurrence = playback?.originalQueueIndex
    val playingIndex = remember(values, playing, occurrence) {
        if (playing == null) -1 else occurrence?.takeIf { values.getOrNull(it)?.id == playing }
            ?: values.indexOfFirst { it.id == playing }
    }
    val scope = rememberCoroutineScope()
    val swipeState = rememberSearchSwipeState(state)
    val listContent: @Composable () -> Unit = {
        LazyColumn(
            state = state,
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = topInset,
            bottom = MeloXBottomContentClearance,
        ),
    ) {
        if (playingIndex >= 0) {
            stickyHeader(key = "locate-playing") {
                Surface {
                    TextButton(onClick = {
                        scope.launch { state.scrollToItem(playingIndex + 1 + if (failures.isEmpty()) 0 else 1) }
                    }) { Text(stringResource(R.string.library_locate_playing)) }
                }
            }
        }
        // 结果页的标题栏 + 搜索框：此前漏渲染，导致整页顶部空白/搜索框不可见。
        header?.let { h -> item(key = "search_header") { h() } }
        if (failures.isNotEmpty()) {
            item {
                Text(
                    failures.joinToString("；") { "${it.sourceId.displayName}：${it.message}" },
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
        if (values.isEmpty()) {
            if (loading) {
                // 🔴 2026-12-18（用户：加载要有缓存过冲，而不是什么都没有直接跳变）：
                //   请求中且尚无结果 → 显示缓存圆弧（0→100 带弹簧过冲），不再空着/直跳内容。
                item(key = "search_cache_arc") {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) { MeloXCacheArc() }
                }
            } else {
                item { SearchEmptyInline(stringResource(R.string.search_no_songs)) }
            }
        } else {
            itemsIndexed(values, key = { index, track -> "provider:$index:${track.id.sourceId.value}:${track.id.value}" }) { index, track ->
                val canPlay = track.id.sourceId.builtIn != null || providerDownloads.isDownloaded(track.id) ||
                    providers[track.id.sourceId]?.supports(com.lladlam.melox.core.music.provider.MusicCapability.Playback) == true
                SearchSwipeSongRow(
                    swipeState = swipeState,
                    song = MeloXLegacyUiBridge.track(track),
                    canPlay = canPlay,
                    isCurrent = index == playingIndex,
                    onPlay = { onPlay(index) },
                    onMore = { actionTrack = track },
                    endAction = if (MeloXProviderDownloadStore.canDownload(providers, track.id.sourceId)) MeloXSwipeAction(stringResource(R.string.search_download_local), MeloXSymbol.Download, Color(0xFF0EA5E9)) {
                        providerDownloads.start(track)
                    } else null,
                    sourceLabel = track.id.sourceId.displayName.takeIf { showSource },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f))
            }
        }
        // 分页控件放在结果末尾（原在页面顶部，挤压标题/搜索框）。
        footer?.let { f -> item(key = "search_pager") { f() } }
        }
    }
    // 🔴 2026-12-18（用户：当没有结果时，可以下拉歌曲区进行刷新）：
    //   空结果才包 PullToRefreshBox —— 有结果时列表本就滚动，不误吞下拉手势。
    if (values.isEmpty() && onRefresh != null) {
        PullToRefreshBox(
            isRefreshing = loading,
            onRefresh = { onRefresh() },
            modifier = Modifier.fillMaxSize(),
        ) { listContent() }
    } else {
        listContent()
    }
    actionTrack?.let { track ->
        MeloXSongActionsOverlay(
            song = MeloXLegacyUiBridge.track(track),
            queue = values.map(MeloXLegacyUiBridge::track),
            visible = true,
            onDismiss = { actionTrack = null },
        )
    }
}

@Composable
private fun ProviderSearchMediaResults(
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
    values: List<ProviderSearchDestination>,
    onOpen: (ProviderSearchDestination) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    selectedKey: String? = null,
) {
    if (values.isEmpty()) {
        // 空态也要保留 header（搜索框），否则搜索框在空结果时消失、相对位置又变了。
        LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
            header?.let { h -> item(key = "search_header") { h() } }
            item { SearchEmpty(stringResource(R.string.search_no_results)) }
        }
        return
    }
    LazyColumn(
        state = state,
        // 触顶/触底橡胶回弹触感。
        modifier = Modifier.meloXEdgeOverscrollHaptic(state),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = MeloXBottomContentClearance),
    ) {
        header?.let { h -> item(key = "search_header") { h() } }
        items(values, key = ProviderSearchDestination::key) { item ->
            val artworkShape = if (item.kind == MeloXSearchKind.Artists) CircleShape else RoundedCornerShape(8.dp)
            SearchCardVisibility(
                destinationKey = item.key,
                selectedKey = selectedKey,
                modifier = Modifier.animateItem(),
            ) {
                val cardVisibilityScope = this
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(item) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .meloXSearchSharedArtwork(
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = cardVisibilityScope,
                                key = searchArtworkSharedKey(item.key),
                            )
                            .size(54.dp)
                            .clip(artworkShape),
                    ) {
                        AsyncImage(thumbnailArtwork(item.artworkUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp)
                        Text(
                            item.subtitle.ifBlank { item.kind.localizedTitle() },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f),
                            fontSize = 13.sp,
                        )
                    }
                    MeloXActionIcon("›", Modifier.size(18.dp), MaterialTheme.colorScheme.onSurface.copy(alpha = .3f))
                }
            }
        }
    }
}

@Composable
private fun SearchSongResults(
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
    values: List<SearchSong>,
    onPlay: (SearchSong) -> Unit,
    onMore: (SearchSong) -> Unit,
    onLike: (SearchSong) -> Unit,
) {
    if (values.isEmpty()) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
            header?.let { h -> item(key = "search_header") { h() } }
            item { SearchEmpty(stringResource(R.string.search_no_songs)) }
        }
        return
    }
    val swipeState = rememberSearchSwipeState(state)
    LazyColumn(
        state = state,
        // 触顶/触底橡胶回弹触感。
        modifier = Modifier.meloXEdgeOverscrollHaptic(state),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = MeloXBottomContentClearance),
    ) {
        header?.let { h -> item(key = "search_header") { h() } }
        items(values, key = { it.id }) { song ->
            SearchSwipeSongRow(
                swipeState = swipeState,
                song = song,
                onPlay = { onPlay(song) },
                onMore = { onMore(song) },
                endAction = MeloXSwipeAction(stringResource(R.string.artist_add_library), MeloXSymbol.Heart, Color(0xFFFF3B30)) { onLike(song) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f))
        }
    }
}

@Composable
private fun SearchSwipeSongRow(
    swipeState: GlasmioSwipeActionsState?,
    song: SearchSong,
    onPlay: () -> Unit,
    onMore: (() -> Unit)?,
    endAction: MeloXSwipeAction?,
    sourceLabel: String? = null,
    isCurrent: Boolean = false,
    canPlay: Boolean = true,
) {
    val context = LocalContext.current
    SearchResultSwipeActions(
        state = swipeState,
        startActions = if (canPlay) listOf(
            MeloXSwipeAction(stringResource(R.string.player_play_next), MeloXSymbol.Next, Color(0xFF8E5AF7)) { PlaybackCommands.playNext(context, song) },
            MeloXSwipeAction(stringResource(R.string.artist_play_later), MeloXSymbol.Queue, Color(0xFFFF9F0A)) { PlaybackCommands.addToQueue(context, song) },
        ) else emptyList(),
        endActions = listOfNotNull(endAction),
        startFullSwipeActionIndex = if (MeloXSettingsRuntime.swipeFullAction == MeloXSwipeFullAction.AddToQueue) 1 else 0,
        onClick = {
            if (canPlay) onPlay() else com.lladlam.melox.playback.MeloXPlaybackNotice.show(
                context, com.lladlam.melox.playback.MeloXPlaybackNotice.NO_SOURCE,
            )
        },
        onLongClick = onMore,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(thumbnailArtwork(song.artworkUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(song.name, color = if (isCurrent) com.lladlam.melox.ui.theme.meloXAccent() else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text(
                    buildList {
                        // Source first, then the artist: aggregation picks one
                        // source per identical song, so the choice must be
                        // visible before the artist rather than after it.
                        sourceLabel?.let(::add)
                        add(song.artists)
                        song.album.takeIf(String::isNotBlank)?.let(::add)
                    }.joinToString(" · "),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f),
                )
            }
        }
    }
}

@Composable
private fun SearchMediaResults(
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
    values: List<MeloXSearchMediaItem>,
    onOpen: (MeloXSearchMediaItem) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    selectedKey: String? = null,
) {
    if (values.isEmpty()) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
            header?.let { h -> item(key = "search_header") { h() } }
            item { SearchEmpty(stringResource(R.string.search_no_results)) }
        }
        return
    }
    // 播客行内直接短路 launch（OneShot），需要 Activity context。
    val context = LocalContext.current
    LazyColumn(
        state = state,
        // 触顶/触底橡胶回弹触感。
        modifier = Modifier.meloXEdgeOverscrollHaptic(state),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = MeloXBottomContentClearance),
    ) {
        header?.let { h -> item(key = "search_header") { h() } }
        items(values, key = { "${it.kind}-${it.id}" }) { item ->
            val destinationKey = SearchDetailDestination.Netease(item).key
            val artworkShape = if (item.kind == MeloXSearchKind.Artists || item.kind == MeloXSearchKind.Users) CircleShape else RoundedCornerShape(8.dp)
            SearchCardVisibility(
                destinationKey = destinationKey,
                selectedKey = selectedKey,
                modifier = Modifier.animateItem(),
            ) {
                val cardVisibilityScope = this
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(item) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .meloXSearchSharedArtwork(
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = cardVisibilityScope,
                                key = searchArtworkSharedKey(destinationKey),
                            )
                            .size(54.dp)
                            .clip(artworkShape),
                    ) {
                        AsyncImage(thumbnailArtwork(item.artworkUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp)
                        Text(item.subtitle.ifBlank { if (item.trackCount > 0) stringResource(R.string.search_song_count_short, item.trackCount) else item.kind.localizedTitle() }, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f), fontSize = 13.sp)
                    }
                    MeloXActionIcon("›", Modifier.size(18.dp), MaterialTheme.colorScheme.onSurface.copy(alpha = .3f))
                }
            }
        }
    }
}

/**
 * **整页子页在「推入动画期间」的轻量占位。**
 *
 * ### 为什么需要它（2026-10-09，修「搜索-浏览类别-播客」一顿一顿）
 * 推入动画的目标帧率是 120fps（8.3ms/帧预算）——
 * 任何重脚手架只要落在动画窗口里就会把帧顶到 16.7ms+，读成顿挫。而播客首屏自带
 * **嵌套 `SharedTransitionLayout` + `PullToRefreshBox` + 无限进度动画**，一组合就占住 UI 线程。
 * 占位里**只有**一个（宿主已画的）背板 + 一个进度指示器 ⇒ 逐帧成本可忽略。
 * 推入落定后由真页面替换（判据见 `SearchScreen` 的 `subPageComposed`）。
 *
 * ⛔ 只给「推入期间没有任何 sharedElement 两端」的子页用 —— 分类页 / 详情覆盖层必须全程在场，
 *   晚组合一步共享元素就配不上对、morph 直接断。
 */
@Composable
private fun MeloXSubPagePlaceholder() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = SearchAccent)
    }
}

@Composable
private fun SearchCategoryPage(
    title: String,
    values: List<NeteasePlaylistSummary>,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onPlaylist: (NeteasePlaylistSummary) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    selectedKey: String? = null,
) {
    Column(Modifier.fillMaxSize().padding(top = rememberMeloXStableStatusBarHeight()).padding(top = 16.dp)) {
        SearchDetailHeader(categoryLabel(title), onBack)
        when {
            title == "播客" -> SearchEmpty(stringResource(R.string.search_podcast_hint))
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null -> SearchEmpty(stringResource(R.string.search_category_failed))
            values.isEmpty() -> SearchEmpty(stringResource(R.string.melox_state_empty))
            else -> LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = MeloXBottomContentClearance)) {
                items(values, key = { it.id }) { p ->
                    val destinationKey = SearchDetailDestination.Netease(p.asSearchItem()).key
                    SearchCardVisibility(
                        destinationKey = destinationKey,
                        selectedKey = selectedKey,
                        modifier = Modifier.animateItem(),
                    ) {
                        val cardVisibilityScope = this
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPlaylist(p) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .meloXSearchSharedArtwork(
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedVisibilityScope = cardVisibilityScope,
                                        key = searchArtworkSharedKey(destinationKey),
                                    )
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(9.dp)),
                            ) {
                                AsyncImage(thumbnailArtwork(p.coverUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.search_song_count_short, p.trackCount), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchCollectionDetail(
    destination: SearchDetailDestination,
    universal: NeteaseUniversalSearchClient,
    library: NeteaseLibraryClient,
    providerRegistry: com.lladlam.melox.core.music.provider.MusicProviderRegistry,
    onBack: () -> Unit,
    // 覆盖层打开时把宿主的共享元素作用域与配对 key 透传给详情 hero，封面才能
    // 从结果卡片一镜到底 morph 进来/回去。不传则保持「自建作用域 + 淡入」。
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    artworkSharedKey: String? = null,
) {
    when (destination) {
        is SearchDetailDestination.Netease -> if (destination.value.kind == MeloXSearchKind.Playlists) {
            val value = destination.value
            MeloXUnifiedPlaylistDetailScreen(
                playlist = com.lladlam.melox.core.library.NeteasePlaylistSummary(
                    id = value.id,
                    name = value.title,
                    coverUrl = value.artworkUrl,
                    trackCount = value.trackCount,
                    creatorName = value.subtitle,
                ),
                onBack = onBack,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                artworkSharedKey = artworkSharedKey,
            )
            return
        }
        is SearchDetailDestination.Provider -> {
            val value = destination.value
            if (value is ProviderSearchDestination.Playlist) {
                MeloXUnifiedPlaylistDetailScreen(
                    playlist = MeloXLegacyUiBridge.playlist(value.value),
                    onBack = onBack,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    artworkSharedKey = artworkSharedKey,
                )
                return
            }
            if (value is ProviderSearchDestination.Album) {
                MeloXUnifiedProviderAlbumDetailScreen(
                    album = value.value,
                    onBack = onBack,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    artworkSharedKey = artworkSharedKey,
                )
                return
            }
            if (value is ProviderSearchDestination.Artist) {
                MeloXProviderArtistDetailScreen(artist = value.value, onBack = onBack)
                return
            }
        }
    }
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val operations by remember(appContext) { lazy { NeteaseMusicOperationsClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) }, context = appContext.applicationContext) } }
    var songs by remember(destination.key) { mutableStateOf<List<SearchSong>>(emptyList()) }
    var providerTracks by remember(destination.key) { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var loading by remember(destination.key) { mutableStateOf(true) }
    var error by remember(destination.key) { mutableStateOf<String?>(null) }
    var selectedActionSong by remember(destination.key) { mutableStateOf<SearchSong?>(null) }

    LaunchedEffect(destination.key) {
        loading = true
        error = null
        searchCatch("内容加载失败") {
            withContext(Dispatchers.IO) {
                when (destination) {
                    is SearchDetailDestination.Netease -> {
                        val item = destination.value
                        val values = if (item.kind == MeloXSearchKind.Playlists) {
                            library.playlistDetail(item.id).songs
                        } else {
                            universal.collectionSongs(item)
                        }
                        values to emptyList<MusicTrack>()
                    }
                    is SearchDetailDestination.Provider -> {
                        val item = destination.value
                        val provider = providerRegistry[item.source] ?: error("音源已禁用或卸载：${item.source.value}")
                        val tracks = when (item) {
                            is ProviderSearchDestination.Playlist -> {
                                val capability = provider as? PlaylistCapability
                                    ?: throw IllegalStateException("${item.source.displayName} 当前不提供歌单详情")
                                capability.loadAllPlaylistTracks(item.value, pageSize = 200).tracks
                            }
                            is ProviderSearchDestination.Album -> {
                                val capability = provider as? AlbumCapability
                                    ?: throw IllegalStateException("${item.source.displayName} 当前不提供专辑详情")
                                capability.loadAllAlbumTracks(item.value).tracks
                            }
                            is ProviderSearchDestination.Artist -> {
                                val capability = provider as? ArtistCapability
                                    ?: throw IllegalStateException("${item.source.displayName} 当前不提供歌手详情")
                                capability.loadAllArtistTracks(item.value).tracks
                            }
                        }
                        emptyList<SearchSong>() to tracks
                    }
                }
            }
        }.onSuccess { (neteaseSongs, commonTracks) ->
            songs = neteaseSongs
            providerTracks = commonTracks
        }.onFailure { error = it.message ?: "内容加载失败" }
        loading = false
    }

    Column(Modifier.fillMaxSize().padding(top = rememberMeloXStableStatusBarHeight()).padding(top = 16.dp)) {
        SearchDetailHeader(destination.title, onBack)
        val listState = rememberLazyListState()
        val swipeState = rememberSearchSwipeState(listState)
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = MeloXBottomContentClearance)) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AsyncImage(
                        when (destination.kind) {
                            MeloXSearchKind.Albums, MeloXSearchKind.Playlists -> originalArtwork(destination.artworkUrl)
                            else -> thumbnailArtwork(destination.artworkUrl)
                        },
                        null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(210.dp).clip(if (destination.kind == MeloXSearchKind.Artists) CircleShape else RoundedCornerShape(15.dp)),
                    )
                    Text(
                        destination.title,
                        modifier = Modifier.padding(top = 16.dp),
                        fontSize = 23.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (destination.subtitle.isNotBlank()) {
                        Text(destination.subtitle, modifier = Modifier.padding(top = 5.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                    }
                    val hasTracks = songs.isNotEmpty() || providerTracks.isNotEmpty()
                    if (hasTracks) {
                        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SearchPlayButton(stringResource(R.string.search_shuffle)) {
                                if (providerTracks.isNotEmpty()) {
                                    val shuffled = providerTracks.shuffled()
                                    shuffled.firstOrNull()?.let { ProviderPlaybackCommands.playQueue(context, shuffled, it.id) }
                                } else {
                                    val shuffled = songs.shuffled()
                                    shuffled.firstOrNull()?.let { PlaybackCommands.playQueue(context, shuffled, it.id) }
                                }
                            }
                            SearchPlayButton(stringResource(R.string.action_play)) {
                                if (providerTracks.isNotEmpty()) {
                                    providerTracks.firstOrNull()?.let { ProviderPlaybackCommands.playQueue(context, providerTracks, it.id) }
                                } else {
                                    songs.firstOrNull()?.let { PlaybackCommands.playQueue(context, songs, it.id) }
                                }
                            }
                        }
                    }
                }
            }
            when {
                loading -> item { Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                error != null -> item { Text(error.orEmpty(), color = MaterialTheme.colorScheme.error) }
                providerTracks.isNotEmpty() -> items(providerTracks, key = { "detail:${it.id.sourceId.value}:${it.id.value}" }) { track ->
                    SearchSwipeSongRow(
                        swipeState = swipeState,
                        song = MeloXLegacyUiBridge.track(track),
                        onPlay = { ProviderPlaybackCommands.playQueue(context, providerTracks, track.id) },
                        onMore = { selectedActionSong = MeloXLegacyUiBridge.track(track) },
                        endAction = if (MeloXProviderDownloadStore.canDownload(providerRegistry, track.id.sourceId)) {
                            MeloXSwipeAction(stringResource(R.string.search_download_local), MeloXSymbol.Download, Color(0xFF0EA5E9)) {
                                MeloXProviderDownloadStore.get(context).start(track)
                            }
                        } else null,
                        sourceLabel = track.id.sourceId.displayName,
                    )
                }
                else -> items(songs, key = { it.id }) { song ->
                    SearchSwipeSongRow(
                        swipeState = swipeState,
                        song = song,
                        onPlay = { PlaybackCommands.playQueue(context, songs, song.id) },
                        onMore = { selectedActionSong = song },
                        endAction = MeloXSwipeAction(stringResource(R.string.artist_add_library), MeloXSymbol.Heart, Color(0xFFFF3B30)) {
                            // ★ 2026-11-29 收藏丢库修复：走 NeteaseFavoriteSync（应用级协程 + 补写队列）。
                            com.lladlam.melox.core.network.NeteaseFavoriteSync.submit(
                                cookie = NeteaseSessionStore.readCookie(appContext),
                                songId = song.id,
                                liked = true,
                                queueOffline = true,
                            )
                        },
                    )
                }
            }
        }
    }
    selectedActionSong?.let { song ->
        MeloXSongActionsOverlay(
            song = song,
            queue = songs,
            visible = true,
            onDismiss = { selectedActionSong = null },
        )
    }
}

@Composable
private fun SearchDetailHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        MeloXGlassButton(
            onClick = onBack,
            modifier = Modifier.size(44.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(11.dp),
        ) {
            MeloXSymbolIcon(MeloXSymbol.ChevronLeft, Modifier.fillMaxSize(), MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f), style = MeloXTypography.title2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SearchPlayButton(title: String, onClick: () -> Unit) {
    MeloXGlassButton(
        onClick = onClick,
        modifier = Modifier.height(44.dp).width(120.dp),
        style = MeloXGlassButtonStyle.BorderedProminent,
        shape = MeloXShapes.capsule,
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        Text(title, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun SearchEmpty(message: String) {
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f))
    }
}

@Composable
private fun SearchEmptyInline(message: String) {
    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f))
    }
}

private fun parseSongLink(value: String): Long? {
    val patterns = listOf(Regex("[?&]id=(\\d+)"), Regex("/song/(\\d+)"))
    return patterns.firstNotNullOfOrNull { it.find(value)?.groupValues?.getOrNull(1)?.toLongOrNull() }
}

private fun NeteasePlaylistSummary.asSearchItem() = MeloXSearchMediaItem(
    id = id,
    kind = MeloXSearchKind.Playlists,
    title = name,
    subtitle = creatorName,
    artworkUrl = coverUrl,
    trackCount = trackCount,
)


/**
 * 历史区「逐行浮现」：首次组合时 alpha 0→1 + 上移 12dp→0，带 per-row 起始延迟（index*30ms）。
 * 🔴 只作用于内容区**内部子元素**（历史标题/每一行），不动整块内容层 —— 整块层是
 *   contentBackdrop 录制源，半透明会采到空白 ⇒ 液态框变灰（见 contentActive 注释）。
 *   子元素半透明不影响 backdrop 采样（采样源是外层不透明 Box）。
 * ⛔ 用 remember{false} 而非 rememberSaveable：LazyColumn 回收滚出屏的 item 后再滚回来
 *   会重新播放浮现 —— 这是有意的（每次进入视野都轻轻浮现），且 state 不进 Saveable registry。
 */
@Composable
private fun Modifier.searchStaggerIn(index: Int): Modifier {
    var played by remember { mutableStateOf(false) }
    val alpha = remember { Animatable(if (played) 1f else 0f) }
    val translationY = remember { Animatable(if (played) 0f else 12f) }
    LaunchedEffect(Unit) {
        if (!played) {
            val startDelay = (index.coerceAtLeast(0) * 30L).coerceAtMost(240L)
            if (startDelay > 0) delay(startDelay)
            launch { alpha.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
            launch { translationY.animateTo(0f, tween(260, easing = FastOutSlowInEasing)) }
            played = true
        }
    }
    return graphicsLayer {
        this.alpha = alpha.value
        this.translationY = translationY.value
    }
}

/**
 * 搜索激活态内容区 —— 直接在固定搜索框下方，与浏览内容互斥（同一 when 分支）：
 *   空 query → 历史记录（meilox 样式，可删/可清）；非空 → 候选（searchSongs 的歌名）。
 * 不新建 overlay、不留旧界面，标题塌缩+内容切换都在同一页面完成（一镜到底）。
 */
@Composable
private fun SearchActiveContent(
    query: String,
    header: @Composable () -> Unit = {},
    history: List<String>,
    suggestions: List<String>,
    onHistoryClick: (String) -> Unit,
    onHistoryRemove: (String) -> Unit,
    onHistoryClear: () -> Unit,
    onSuggestionClick: (String) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "search_header") { header() }
        if (query.isBlank()) {
            if (history.isNotEmpty()) {
                item(key = "history_header") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .searchStaggerIn(0)
                            .padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.search_history_title),
                            modifier = Modifier.weight(1f),
                            style = MeloXTypography.title2,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            stringResource(R.string.search_history_clear),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 14.sp,
                            modifier = Modifier.clickable(interactionSource = null, indication = null, onClick = onHistoryClear).padding(8.dp),
                        )
                    }
                }
                itemsIndexed(history, key = { _, it -> "history:$it" }) { idx, word ->
                    Box(Modifier.searchStaggerIn(idx + 1)) {
                        SearchSuggestionRow(text = word, isHistory = true, onClick = { onHistoryClick(word) }, onTrailing = { onHistoryRemove(word) })
                    }
                }
            } else {
                item(key = "history_empty") {
                    Text(
                        stringResource(R.string.search_history_empty),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .4f),
                        fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 24.dp),
                    )
                }
            }
        } else {
            items(suggestions, key = { "suggest:$it" }) { word ->
                SearchSuggestionRow(text = word, isHistory = false, onClick = { onSuggestionClick(word) })
            }
        }
    }
}

/** 历史/候选行 —— meilox `SuggestionItem` 样式：历史=时钟+删除×，候选=放大镜，箭头填入。 */
@Composable
private fun SearchSuggestionRow(
    text: String,
    isHistory: Boolean,
    onClick: () -> Unit,
    onTrailing: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 20.dp),
    ) {
        MeloXSymbolIcon(
            symbol = if (isHistory) MeloXSymbol.Clock else MeloXSymbol.Search,
            modifier = Modifier.size(20.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .45f),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (onTrailing != null) {
            Box(
                Modifier.size(44.dp).clickable(interactionSource = null, indication = null, onClick = onTrailing),
                contentAlignment = Alignment.Center,
            ) {
                MeloXSymbolIcon(
                    symbol = MeloXSymbol.Xmark,
                    modifier = Modifier.size(16.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .45f),
                )
            }
        } else {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                MeloXSymbolIcon(
                    symbol = MeloXSymbol.ArrowUp,
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .45f),
                )
            }
        }
    }
}

/**
 * 🔴 2026-12-11 新方案：点底栏搜索键，底栏搜索球展开成顶部搜索框的 morph 覆盖层。
 *
 * 从 [fromRect]（底栏球窗口矩形）插值到目标搜索框矩形：
 *   · 起点 = 球矩形（约 48dp 直径的圆）
 *   · 终点 = 顶部标准搜索框：x=20dp、y=状态栏+18+97dp（标题原位）、宽=屏宽-40dp、高=48dp
 * 宽度从球直径放大到标准宽、高度保持 48dp（用户：「高度一致，长度标准」），
 * 圆角从球形（半径=高/2）到胶囊（同样半径=高/2，天然一致）。
 * 动画走完由调用方撤掉本层、露出真搜索框（两者终态重合 ⇒ 无跳变）。
 */
@Composable
private fun SearchEnterMorph(
    progress: () -> Float,
    fromRect: Rect,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val window = rememberMeloXWindowInfo()
    val statusBarTop = rememberMeloXStableStatusBarHeight()
    val colors = LocalGlassColors.current
    BoxWithConstraints(modifier) {
        val screenW = maxWidth
        val p = progress().coerceIn(0f, 1f)
        // 目标矩形（dp）：顶部标准搜索框位置
        val targetX = 20.dp
        val targetY = statusBarTop + 18.dp + 97.dp
        val targetW = screenW - 40.dp
        val targetH = 48.dp
        // 起点矩形：窗口坐标 px → dp
        val startX = with(density) { fromRect.left.toDp() }
        val startY = with(density) { fromRect.top.toDp() }
        val startW = with(density) { fromRect.width.toDp() }.coerceAtLeast(1.dp)
        val startH = with(density) { fromRect.height.toDp() }.coerceAtLeast(1.dp)
        // 插值（easeOut）
        val e = 1f - (1f - p) * (1f - p)
        val x = startX + (targetX - startX) * e
        val y = startY + (targetY - startY) * e
        val w = startW + (targetW - startW) * e
        val h = startH + (targetH - startH) * e
        Box(
            Modifier
                .offset(x = x, y = y)
                .size(width = w, height = h)
                .background(
                    colors.segmentedControlBackground,
                    RoundedCornerShape(50),
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Spacer(Modifier.width(11.dp))
                MeloXSymbolIcon(
                    symbol = MeloXSymbol.Search,
                    modifier = Modifier.size(20.dp),
                    color = colors.content,
                )
                androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
                if (p > 0.35f) {
                    Text(
                        placeholder,
                        color = colors.tertiaryContent,
                        fontSize = 17.sp,
                        modifier = Modifier.graphicsLayer { alpha = (p - 0.35f) / 0.65f },
                    )
                }
            }
        }
    }
}

/**
 * 🔴 2026-12-11：底部液态搜索框（由底栏搜索圆**原地展开**而来）。
 *
 * 为什么单独拆一个 composable：
 *   · 宽度必须**真的逐帧变**（球径 → 整条），不能拿缩放冒充。Compose 里只有
 *     「组成期读动画值」才会逐帧重组并重新测量；在 `Modifier.layout{}` 的测量块里读
 *     `Animatable.value` 不会触发重新测量 ⇒ 宽度只会从起点直接跳到终点（没有动画）。
 *   · 拆出来后每帧只重组这一小块（3~4 个节点），搜索页其余部分零影响。
 *
 * 几何全部来自底栏**真实矩形**，零手写 dp：
 *   · 起点 = [startBall]（进入那帧的搜索球，收缩前的球体，宽 = 球径）
 *   · 目标 = [searchAnchor] 的右缘/顶/高 + [navAnchor] 推出的导航球右缘
 *     ⚠ 实测 nav 的 Box 收缩态仍占整条胶囊宽（右缘≈屏幕右缘），所以「导航球右缘」
 *       要用 `nav.left + 球径` 推；球是正圆 ⇒ 球径 = 搜索球高度。
 */
@Composable
private fun MeloXBottomSearchBar(
    startBall: Rect?,
    searchAnchor: () -> Rect?,
    navAnchor: () -> Rect?,
    navFallback: Rect?,
    progress: () -> Float,
    gapPx: Float,
    modifier: Modifier = Modifier,
    content: @Composable (Float) -> Unit,
) {
    // ⚠ 组成期读：这行让本 composable 逐帧重组 ⇒ 宽度/位置真的跟着弹簧走。
    // 🔴🔴 2026-12-11（用户：「反向是框逐渐变成一个圆」）：**不能**再写
    //   `if (playing) progress() else 1f`。那行会在收缩动画归零后把 p 硬钉回 1
    //   ⇒ 框缩成圆的那一瞬间又弹回整条（logcat 实测 `p=0.000` 后紧跟 `p=1.000` 的鬼影）。
    //   直接读动画值即可：冷启动无进入动画时 `enterMorph` 的初值本来就是 1（见其构造），
    //   所以"稳定态"与"动画态"天然同一口径。
    val p = progress().coerceIn(0f, 1f)
    val density = LocalDensity.current
    // 目标：底栏那一行的实时几何（左缘=bar 左边距、右缘=bar 右缘、高=胶囊行高）。
    val nav = navAnchor() ?: navFallback
    // ⚠ 搜索态那颗球只占槽位、不渲染 ⇒ `searchRect` 可能是 null（冷启动直接进搜索页时）。
    //   此时按几何反推球的矩形：球贴在底栏右缘、直径 = 胶囊行高（正圆，真机值，非写死）。
    val derivedBall = nav?.let {
        Rect(it.right - it.height, it.top, it.right, it.top + it.height)
    }
    // 🔴🔴 2026-12-11（用户：「反过来框逐渐变成一个圆」）：起点**必须实时**从底栏推，
    //   不能优先用进入时的快照。原因：底栏在进/出搜索页时自己也在 62dp↔46dp 收缩，
    //   球的真实矩形每一帧都在变。
    //   · 用快照 ⇒ p→0 时框缩回的是「进入前那颗 62dp 球」的老位置，
    //     而此刻底栏已经收成 46dp、且球根本不在那儿 ⇒ 反向收进一片空气，再做硬切。
    //   · 用实时 ⇒ p=0 那一帧框的矩形 == 此刻球的矩形（同右缘、同直径），
    //     宿主切页后球以**同一矩形**渲染 ⇒ 两个方向都是同一个东西在变。
    //   `searchAnchor()` / [startBall] 只作为底栏矩形缺失时的兜底。
    val start = derivedBall ?: searchAnchor() ?: startBall ?: return
    val rowH = nav?.height ?: start.height
    val targetLeft = ((nav?.left ?: start.left) + rowH + gapPx).coerceAtMost(start.left)
    val targetRight = (nav?.right ?: start.right).coerceAtLeast(start.right)
    val targetW = (targetRight - targetLeft).coerceAtLeast(start.width)
    val targetTop = nav?.top ?: start.top
    val left = start.left + (targetLeft - start.left) * p
    val width = start.width + (targetW - start.width) * p
    val top = start.top + (targetTop - start.top) * p
    val height = start.height + (rowH - start.height) * p
    if (MeloXDockTrace) {
        // 逐帧打点（默认关）：验证「宽度连续插值」而不是跳变。排查时把常量改 true，
        // `adb logcat -s MeloXDock:D` 即可看到 p / left / width / ball / nav 的每一帧真值。
        //  ⚠ 不要常开：每帧一次字符串格式化会吃掉渲染预算。
        android.util.Log.d(
            "MeloXDock",
            "p=${"%.3f".format(p)} left=${left.toInt()} w=${width.toInt()} top=${top.toInt()} h=${height.toInt()} " +
                "ball=${start.left.toInt()}..${start.right.toInt()} nav=${nav?.left?.toInt()}..${nav?.right?.toInt()}",
        )
    }
    Box(modifier) {
        Box(
            Modifier
                .offset(x = with(density) { left.toDp() }, y = with(density) { top.toDp() })
                .width(with(density) { width.toDp() })
                .height(with(density) { height.toDp() }),
        ) {
            content(p)
        }
    }
}

/** 底部搜索框 morph 的逐帧打点开关（见 MeloXBottomSearchBar）。排查时改 true。 */
private const val MeloXDockTrace = false
