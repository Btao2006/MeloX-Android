package com.lladlam.melox.ui

import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.plugin.PluginUiEntries
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.activity.compose.BackHandler
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import kotlin.math.PI
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.State
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
// ── 底部 chrome 明暗切换（2026-09-25）─────────────────────────────────
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.lerp
// ★ 底栏亮度采样源（2026-10-19）：录制层 + 换取采样源用的 provider。
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.runtime.SideEffect
import com.lladlam.melox.ui.glass.BottomBarToneTheme
import com.lladlam.melox.ui.glass.LocalBottomBarLuminanceLayer
import com.lladlam.melox.ui.glass.LocalBottomBarTone
import com.lladlam.melox.ui.glass.bottomBarTone
import com.lladlam.melox.ui.glass.darkness
import com.lladlam.melox.ui.glass.meloXGlassSurface
import com.lladlam.melox.ui.glass.glasmio.LocalGlasmioBackdrop
import com.lladlam.melox.ui.glass.glasmio.rememberGlasmioScrollHint
import com.lladlam.melox.ui.glass.recordLuminanceSource
import com.lladlam.melox.ui.glass.glasmio.MeloXChromeHorizontalMargin
import com.lladlam.melox.ui.glass.glasmio.MeloXGlasmioGlassPanel
import com.lladlam.melox.ui.glass.glasmio.MeloXGlasmioOfficialChrome
import com.lladlam.melox.ui.glass.glasmio.MeloXTopTabBar
import com.lladlam.melox.ui.glass.glasmio.MeloXNavCompactHeight
import com.lladlam.melox.ui.glass.glasmio.MeloXNavExpandedHeight
import com.lladlam.melox.ui.glass.glasmio.glasmioNavigationScrollHint
import com.lladlam.melox.ui.glass.glasmio.meloXGlasmioNavSpring
import com.lladlam.melox.ui.glass.glasmio.toGlasmioAppearance
import com.lladlam.melox.ui.glass.rememberBottomBarToneState
import com.lladlam.melox.ui.glass.LocalMeloXChromeFrosted
import com.lladlam.melox.ui.glass.meloXChromeFrosted
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.zIndex
import com.lladlam.melox.core.account.rememberNeteaseSessionStore
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.BuildConfig
import com.lladlam.melox.core.MeloXVersion
import com.lladlam.melox.R
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.MusicProviderSelectionStore
import com.lladlam.melox.ui.account.MeloXAccountActivity
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.lladlam.melox.ui.library.LibraryScreen
import com.lladlam.melox.ui.library.MeloXOfflineDownloadsScreen
import com.lladlam.melox.core.provider.kugou.KugouLiteDailyCheckIn
import com.lladlam.melox.ui.legal.MELOX_LEGAL_VERSION
import com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigConsent
import com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigSource
import com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigRuntime
import com.lladlam.melox.core.remoteconfig.MeloXRemoteNotice
import com.lladlam.melox.core.remoteconfig.MeloXRemoteNoticeStore
import com.lladlam.melox.ui.legal.MeloXRemoteNoticeDialog
import com.lladlam.melox.ui.messages.MeloXMessagesActivity
import com.lladlam.melox.ui.podcast.MeloXPodcastScreen
import com.lladlam.melox.ui.cloud.MeloXCloudMusicScreen
import com.lladlam.melox.ui.discovery.MeloXExploreScreen
import com.lladlam.melox.ui.discovery.MeloXHomeScreen
import com.lladlam.melox.ui.glass.LocalMeloXBackdrop
import com.lladlam.melox.ui.glass.MeloXNestedPageBus
import com.lladlam.melox.ui.glass.MeloXGlassPipelinePrewarm
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXSymbolVariant
import com.lladlam.melox.ui.theme.meloXAccent
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import com.lladlam.melox.ui.animation.MeloXSprings
import com.lladlam.melox.ui.animation.NavExpandLeftShare
import com.lladlam.melox.ui.animation.meloXContentEnter
import com.lladlam.melox.ui.animation.meloXContentExit
import com.lladlam.melox.ui.animation.MeloXPlayerRecede
import com.lladlam.melox.ui.animation.meloXPageEnter
import com.lladlam.melox.ui.animation.meloXPageExit
import com.lladlam.melox.ui.animation.MeloXSystemScale
import com.lladlam.melox.ui.animation.sprungFrac
import com.lladlam.melox.ui.glass.BOTTOM_GLASS_SURFACE_ALPHA
import com.lladlam.melox.ui.glass.bottomGlassFallbackColor
import com.lladlam.melox.ui.glass.bottomGlassSurfaceColor
import com.lladlam.melox.ui.glass.bottomLiquidGlassTint
import com.lladlam.melox.ui.glass.finiteOrZero
import com.lladlam.melox.ui.glass.meloXLiquidBottomBar
import com.lladlam.melox.ui.glass.meloXLiquidCaptureLayer
import com.lladlam.melox.ui.glass.meloXLiquidTabSelection
import com.lladlam.melox.ui.glass.meloXGlassBackdrop
import com.lladlam.melox.ui.glass.publicdemo.PublicDampedDragAnimation
import com.lladlam.melox.ui.glass.publicdemo.PublicInteractiveHighlight
import com.lladlam.melox.ui.layout.rememberMeloXWindowInfo
import com.lladlam.melox.ui.layout.MeloXDetailPageOwner
import com.lladlam.melox.ui.layout.MeloXDetailPaneState
import com.lladlam.melox.ui.layout.MeloXListDetailLayout
import com.lladlam.melox.ui.layout.MeloXPositionedChrome
import com.lladlam.melox.ui.settings.meloXChromeScrollCoupled
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.animateContentSize
import com.lladlam.melox.ui.layout.meloXUsesListDetail
import androidx.compose.ui.platform.LocalWindowInfo
import com.lladlam.melox.ui.player.MeloXImmersivePlaybackEffect
import com.lladlam.melox.ui.player.MiniPlayerInlineVerticalTravel
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.lladlam.melox.ui.player.MeloXIOSMiniPlayer
import com.lladlam.melox.ui.player.sheet.PlayerClosingInput
import com.lladlam.melox.ui.player.sheet.passesClosingInput
import com.lladlam.melox.ui.player.sheet.PlayerBackgroundPageOvershootScale
import com.lladlam.melox.ui.player.sheet.rememberMiniPlayerChromeMotion
import com.lladlam.melox.ui.player.sheet.sheetGestures
import com.lladlam.melox.ui.player.sheet.syncPlaybackVisibility

import com.lladlam.melox.ui.player.MeloXProviderLyricsLoader
import com.lladlam.melox.ui.player.MeloXIOSNowPlayingSharedHost
import com.lladlam.melox.ui.player.MeloXFlowingLightBackdropPrewarm
import com.lladlam.melox.ui.settings.MeloXPageAppearance
import com.lladlam.melox.ui.settings.MeloXPlayerBackgroundMode
import com.lladlam.melox.ui.player.meloXPlayerRecedeSpec
import com.lladlam.melox.ui.player.meloXPlayerTweenDurationMillis
import com.lladlam.melox.ui.player.rememberMeloXDisplayCornerPx
import com.lladlam.melox.ui.player.rememberMeloXDisplayCornerInfo
import com.lladlam.melox.ui.player.MeloXSmoothCorner
import com.lladlam.melox.ui.player.MeloXPlayerRecedeCompatFallbackDp
import com.lladlam.melox.ui.player.meloXPlayerTransitionDurationMillis
import com.lladlam.melox.ui.player.rememberMeloXPlaybackUiState
import com.lladlam.melox.ui.player.MeloXAudioOutputDialog
import com.lladlam.melox.ui.player.MeloXChromeOcclusionGate
import com.lladlam.melox.ui.player.meloXChromeRecedeLayer
import com.lladlam.melox.ui.player.meloXRecedeFractionOf
import com.lladlam.melox.ui.player.meloXRecedeScaleX
import com.lladlam.melox.ui.player.meloXRecedeScaleY
import com.lladlam.melox.ui.player.meloXRecedeSinkPx
import com.lladlam.melox.ui.player.MeloXShellGeom
import com.lladlam.melox.ui.provider.ProviderExploreScreen
import com.lladlam.melox.ui.provider.ProviderHomeScreen
import com.lladlam.melox.ui.provider.ProviderLibraryScreen
import com.lladlam.melox.ui.provider.ProviderSettingsHub
import com.lladlam.melox.ui.provider.ProviderSearchScreen
import com.lladlam.melox.ui.recognition.MeloXRecognitionOverlay
import com.lladlam.melox.ui.provider.MeloXProviderServicesActivity
import com.lladlam.melox.ui.search.SearchScreen
import com.lladlam.melox.ui.search.MeloXSearchLaunchBus
import com.lladlam.melox.ui.settings.MeloXSettingsDetailActivity
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.settings.MeloXBottomBarMaterial
import com.lladlam.melox.ui.settings.material
import com.lladlam.melox.core.network.MeloXSearchKind
import com.lladlam.melox.core.network.NeteaseClipboardLink
import com.lladlam.melox.core.network.NeteaseClipboardTarget
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.update.MeloXForcedUpdate
import com.lladlam.melox.core.update.MeloXRelease
import com.lladlam.melox.core.update.MeloXUpdateClient
import com.lladlam.melox.playback.PlaybackCommands
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

enum class AppTab(@StringRes val titleRes: Int) {
    Home(R.string.tab_home),
    Explore(R.string.tab_explore),
    Library(R.string.tab_library),
    Podcasts(R.string.tab_podcasts),
    Downloads(R.string.tab_downloads),
    Cloud(R.string.tab_cloud),
    Settings(R.string.tab_settings),
    Search(R.string.tab_search),
}

/**
 * port/glasmio 实验开关：true ⇒ 底部 chrome 整体改走 Glasmio 官方底栏
 * （见 MeloXBottomChrome 开头的分支）。置 false 可一键回到旧的 MeloX 液态三层底栏实现做对照。
 * ⚠ 用 val 而非 const val：const 会被内联，编译器会对 return 之后的旧实现报
 *   unreachable code，刷一屏警告。
 *
 * 🔴 2026-11-11 修正：**「设置 → 外观 → 底栏与迷你栏材质」不再切换实现**。
 *   三档只改 Glasmio 的材质开关（折射 / 背板采样），见
 *   `MeloXBottomBarMaterial.toGlasmioAppearance()`。原因：融球、水珠、按压放大、
 *   上滑收缩都挂在 Glasmio 组件树上，换实现等于丢掉用户要的「其他全要 glas 的效果」。
 */
private val MeloXUseGlasmioOfficialChrome = true

// Some providers and user configurations have no Home tab. Back must reach
// a visible root instead of repeatedly switching to a hidden tab.
internal fun rootBackTab(visibleTabs: List<AppTab>): AppTab =
    if (AppTab.Home in visibleTabs) AppTab.Home else visibleTabs.firstOrNull() ?: AppTab.Settings

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MeloXApp(
    touchHost: com.lladlam.melox.MainActivity? = null,
    openNowPlayingRequest: Int = 0,
    openRecognitionRequest: Int = 0,
    clipboardLinkRequest: String? = null,
    onClipboardLinkConsumed: () -> Unit = {},
    playbackConnectionEnabled: Boolean = true,
) {
    val hostContext = LocalContext.current
    DisposableEffect(hostContext) {
        val hostId = System.identityHashCode(hostContext)
        if (com.lladlam.melox.BuildConfig.DEBUG) {
            android.util.Log.i("MeloXLifecycle", "MeloXApp mounted host=$hostId")
        }
        onDispose {
            if (com.lladlam.melox.BuildConfig.DEBUG) {
                android.util.Log.i("MeloXLifecycle", "MeloXApp disposed host=$hostId")
            }
        }
    }
    val context = hostContext.applicationContext
    val detailPaneState = (hostContext as? MeloXDetailPageOwner)?.detailPaneState
        ?: remember { MeloXDetailPaneState() }
    // ★ 2026-10-27：判据从 `LocalWindowInfo.current.containerSize` 改为 `LocalConfiguration`
    //   （**必须**与 `MeloXListDetailLayout` 内同名函数同源）。转屏时 containerSize 由
    //   WindowManager metrics 异步回填、可能晚 1~2 帧，而布局约束当帧生效 ⇒ 会出现
    //   「页面已分栏、底栏仍按整屏宽铺开」的一帧 —— 用户报的「竖转横底栏长变短」。
    //   推导见 `meloXUsesListDetail(Configuration)` 的 kdoc。
    val windowConfiguration = LocalConfiguration.current
    val listDetailMode = meloXUsesListDetail(windowConfiguration, MeloXSettingsRuntime.splitScreenEnabled)
    // 🔴🔴 2026-12-13（用户：「横屏关掉上滑收缩机制」）：
    //   横屏（含横屏分屏双栏）**一律不触发滚动收缩**。横屏的底栏是 dock（顶/底）或侧栏结构，
    //   收缩态会把胶囊 morph 成圆球、并把迷你栏顶着走 —— 这套动画在双栏里没有落点，
    //   反而是本轮「侧栏 / 顶栏 / 迷你栏落位」一串 bug 的共同源头
    //   （收缩进度既拖着 sheet 的迷你栏下沉，又把胶囊的容器高度算错）。
    //   ⇒ 与「关闭自动收缩」共用同一个闸门：命中即强制展开、滚动不再累积 progress。
    //   ⚠ 判据与 `meloXUsesListDetail` 同源（Configuration），转屏当帧即生效。
    val landscapeNow = windowConfiguration.screenWidthDp > windowConfiguration.screenHeightDp
    val tabBarCollapseDisabled =
        MeloXSettingsRuntime.disableAutomaticTabBarShrink || landscapeNow
    var selectedSource by remember {
        mutableStateOf(MusicProviderSelectionStore.selectedSource(context))
    }
    val sourceSelectionRevision by MusicProviderSelectionStore.changes.collectAsState()
    var selectedSourceId by remember { mutableStateOf(MusicProviderSelectionStore.selectedSourceId(context)) }
    LaunchedEffect(sourceSelectionRevision) {
        selectedSourceId = MusicProviderSelectionStore.selectedSourceId(context)
        selectedSourceId.builtIn?.let { selectedSource = it }
    }
    val initialTab = remember(context) {
        // The explicitly selected launch page wins over the last-used tab.
        runCatching { AppTab.valueOf(MeloXSettingsRuntime.defaultTab) }
            .getOrDefault(AppTab.Home)
    }
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    var recognitionVisible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openRecognitionRequest) {
        if (openRecognitionRequest > 0) recognitionVisible = true
    }
    fun launchNeteaseLogin(returnTab: AppTab) {
        detailPaneState.openLogin(hostContext) { selectedTab = returnTab }
    }
    var tabBarMinimized by rememberSaveable { mutableStateOf(false) }
    // 🔴 2026-12-14（用户：「进入搜索页不隐藏，一定是要点击搜索框才隐藏，点击搜索框的 x 后，
    //   回到一级界面，然后又出现」）：横屏顶部 tab 栏的可见性判据 = **搜索框输入态**。
    //   ⛔ 不是 `selectedTab == AppTab.Search`：点顶部搜索图标只是进搜索页的一级界面
    //      （大标题 + 热门推荐），tab 必须留着；点框进入输入态才隐藏；点 × 回一级再淡回来。
    //   由 `SearchScreen.onSearchFieldActiveChange` 上报（值就是它的 `searchActive`）。
    var searchFieldActive by remember { mutableStateOf(false) }
    // ★ 2026-11-11（port/glasmio #4）：Glasmio 连续收缩进度（0→1 跟随滚动距离），
    //   取代 MeloX 原版 ±18px 二值翻转。hint 直接喂给底栏 morph 做"滑多少缩多少"。
    //   ★ 用 `tabBarCompactProgressState` 暴露 State 本身（而非 `by` 解包），以便把**连续**
    //     进度当作 State<Float> 透传给底栏 morph（滑多少缩多少），而不是布尔弹簧。
    val tabBarCompactProgressState = remember { mutableFloatStateOf(0f) }
    var tabBarCompactProgress by tabBarCompactProgressState
    // ★★★ 2026-11-22（任务2：收缩/展开动画丝滑度对齐 meilox）——
    //   meilox `MeiloXNavigationScrollState.compactAnimation` = animateFloatAsState(
    //     target = compactTarget ? 1 : 0, spring(ζ=.8, response=.3, threshold=.0001))
    //   底栏 morph 吃的是**这个弹簧目标值**，而不是裸的跟手 progress —— 有一条独立的目标弹簧
    //   把滚动离散端点平滑成 morph，才是 meilox 那种"脆落位 + 微过冲"的丝滑观感。
    //   MeloX 之前底栏直接吃裸 tabBarCompactProgressState（滚动增量直写、无弹簧）⇒ 卡顿生硬。
    //   ⇒ 新增目标弹簧状态；底栏 L1716 改吃它（下方 [compactAnimationState]）。
    val compactAnimationState = animateFloatAsState(
        targetValue = if (tabBarMinimized) 1f else 0f,
        animationSpec = spring<Float>(
            dampingRatio = 0.8f,
            stiffness = ((2.0 * PI / 0.3f) * (2.0 * PI / 0.3f)).toFloat(),
            visibilityThreshold = 0.0001f,
        ),
        label = "MeloXNavigationCompact",
    )
    // ★ 手指是否还在屏幕上（meilox `MeiloXNavigationScrollState.isTracking` 同义）。
    //   由 `tabBarMinimizeConnection` 的 onPreScroll 置 true、onPreFling/onPostFling 置 false，
    //   只喂给下方滚动提示的弹簧档位，不在组合期被读。
    val isTrackingScrollState = remember { mutableStateOf(false) }
    // 滚动提示：source = 收缩弹簧目标值，tracking = 手指是否按住。
    // 🔴🔴🔴 2026-12-09（用户：「轻微上拉时迷你栏/底栏的缩小动画不对，且两栏不同步」）：
    //   本函数的返回值此前被丢弃 ⇒ 底栏 scrollHintProgress 传的是**裸** tabBarCompactProgressState
    //   （逐帧跟手、无弹簧），而迷你栏又自己套了一层 animateFloatAsState 弹簧 ⇒ 两条不同曲线，
    //   轻微上拉时缩小幅度/时序对不上。meilox 两栏吃同一个 `navigationScroll.scrollHintProgress`
    //   （已弹簧）⇒ 天然同步。⇒ 这里接住共享 State，底栏与迷你栏都消费它（下方两处改动）。
    // 🔴🔴🔴 2026-12-09 修正（用户：「上拉页面的轻微缩小消失了」回归）：
    //   source 此前误传 compactAnimationState —— 那是 `if(tabBarMinimized) 1f else 0f` 的
    //   **布尔目标弹簧**，静止时恒 0/1，`rememberGlasmioScrollHint` 内 `interior = v>0 && v<1`
    //   几乎永不成立 ⇒ hint 恒 0 ⇒ 5% 缩小整段消失。
    //   meilox `MeiloXNavigationScrollState.kt:270` 的 scrollHint source 是**连续滚动进度**
    //   `state.progress`（跟手 0→1），compactAnimation 才吃布尔 compactTarget —— 两者是两条独立
    //   时钟。⇒ 这里 source 改回裸连续进度 tabBarCompactProgressState，缩小恢复、两栏仍同源。
    val sharedScrollHint = rememberGlasmioScrollHint(tabBarCompactProgressState, isTrackingScrollState)
    var scrollAccumulator by remember { mutableFloatStateOf(0f) }
    // ★ 2026-11-22（对齐 meilox MeiloXNavigationScrollState.reverseDistancePx）：
    //   底栏/迷你栏 compact 收缩后，**下滑必须累积够一段距离**才能展开；
    //   防止"刚收缩、手指顺势下滑"就立刻展开（用户报的问题）。
    //   meilox 原文：compactTarget 时 `reverseDistancePx = (reverseDistancePx - signedDelta).coerceAtLeast(0)`，
    //   `>= activeDistancePx(64dp)` 才 setEndpoint(compact=false)。这里 signedDelta = -consumed.y，
    //   故下滑(delta<0)时 reverseDistancePx 增长。
    var compactReverseDistancePx by remember { mutableFloatStateOf(0f) }
    val haptics = LocalHapticFeedback.current
    // 底栏 tab / 搜索键 / 收缩态展开：选中类触感（轻 tick）。
    val tabHaptic = meloXHaptic()
    // 🔴 2026-11-13（「点击搜索键后点击首页 tab 无响应」）：搜索页搜索框持有 IME，
    //   切走时不先收起，键盘落下的 `adjustResize` 会再推一次布局、底栏瞬时下移，
    //   第一下点击被那次重排吃掉。控制器只能在组合期取（onSelect 是非组合 lambda）。
    val chromeKeyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // 同一根因的第二道兜底：Compose 的软键盘控制器只发 hide()，焦点还留在搜索框上；
    //   若系统 IME 动画没等 hide 完成就把底栏重排回来，第一击仍可能被吞。取根 view
    //   在组合期引用，切 tab 时把窗口内焦点让给根（`clearFocus` 由 `focusable` 窗外的
    //   系统行为补位，两处都做、互不依赖）。
    val chromeRootView = LocalView.current
    LaunchedEffect(tabBarMinimized) {
        if (com.lladlam.melox.ui.settings.MeloXSettingsRuntime.hapticFeedbackEnabled)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    LaunchedEffect(MeloXSettingsRuntime.disableAutomaticTabBarShrink, landscapeNow) {
        if (tabBarCollapseDisabled) { tabBarMinimized = false; tabBarCompactProgress = 0f }
    }
    // ★ 2026-11-11（port/glasmio #4）：外部强制展开（点圆球 / 切 tab / 换路由）时，
    //   把连续收缩进度一并清零，避免 bar 卡在半缩状态。
    LaunchedEffect(tabBarMinimized) {
        if (!tabBarMinimized) tabBarCompactProgress = 0f
    }
    var libraryModalVisible by remember { mutableStateOf(false) }
    var onboardingLoginRequested by rememberSaveable { mutableStateOf(false) }
    var onboardingPage by rememberSaveable {
        mutableStateOf(
            if (MeloXSettingsPreferences.boolean(context, "onboarding_completed", false)
            ) -1 else 0,
        )
    }
    var appearancePickerVisible by rememberSaveable {
        mutableStateOf(
            MeloXSettingsPreferences.boolean(context, "onboarding_completed", false) &&
                !MeloXSettingsPreferences.boolean(context, "appearance_picker_completed", false),
        )
    }
    val forcedUpdate by MeloXForcedUpdate.release.collectAsState()
    val remoteConfigStatus by MeloXRemoteConfigRuntime.status.collectAsState()
    val forceSecurityUpdates = remoteConfigStatus.source == MeloXRemoteConfigSource.VerifiedRemote &&
        MeloXRemoteConfigConsent.enabled(context) &&
        remoteConfigStatus.config.securityUpdate.enabled
    var pendingRemoteNotice by remember { mutableStateOf<MeloXRemoteNotice?>(null) }
    var cloudControlChoicePending by remember {
        mutableStateOf(!MeloXRemoteConfigConsent.choiceMade(context))
    }
    LaunchedEffect(remoteConfigStatus, cloudControlChoicePending) {
        pendingRemoteNotice = remoteConfigStatus.config.notice?.takeIf {
            !cloudControlChoicePending &&
                MeloXRemoteConfigConsent.enabled(context) &&
                remoteConfigStatus.source == MeloXRemoteConfigSource.VerifiedRemote &&
                MeloXRemoteNoticeStore.shouldShow(context, it)
        }
    }
    LaunchedEffect(Unit) {
        if (MeloXSettingsPreferences.boolean(context, "onboarding_completed", false)) {
            // Daily reward/VIP refresh is not needed for the first frame. Move it
            // past the cold-start window so it cannot compete with composition
            // and the first network requests.
            delay(1_500L)
            withContext(Dispatchers.IO) {
                runCatching { KugouLiteDailyCheckIn.run(context) }
            }
        }
    }
    var heartModeLaunchAttempted by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        selectedSourceId = MusicProviderSelectionStore.selectedSourceId(context)
        val persistedSource = MusicProviderSelectionStore.selectedSource(context)
        if (persistedSource != selectedSource) {
            selectedSource = persistedSource
            tabBarMinimized = false
            libraryModalVisible = false
            heartModeLaunchAttempted = false
        }
    }
    val playbackState = rememberMeloXPlaybackUiState(connectionEnabled = playbackConnectionEnabled)
    // 🔬 重组探针：MeloXApp **根 scope** 每次重组打一条。若转场期每帧都打 ⇒ 根在逐帧重组
    //   （读了某个逐帧进度）⇒ 整棵 App 树（含 content 槽→SharedHost）被拖着重跑 = 卡顿根源。
    //   若根不打而 content-lambda/shared-host 打 ⇒ 驱动源在 sheet 层。见 recordRecomp。
    androidx.compose.runtime.SideEffect {
    }
    // 🔴🔴🔴 2026-11-25 15:4x（用户：「底层保留 melox，把 meilox 的迷你栏+播放页整个搬过来」）
    //   meilox 的**单一 sheet 状态源** —— 官方真值 MainActivity.kt:826：
    //     rememberGlasmioBottomSheetState(dismissedBound=0.dp, collapsedBound=mini, expandedBound=max)
    //   progress / anchor / drag / fling 全在这一个对象里，取代 fork 自研的
    //   SeekableTransitionState + 几十层补丁。这是本次「整体搬 meilox」的地基。
    //   ⚠ initialAnchor 必须显式 collapsedAnchor（meilox 默认 dismissed = 无播放内容态）。
    // 🔴 折叠屏 / 车机 / 分屏：`LocalConfiguration.screenHeightDp` 在配置尚未刷新的一帧里
    //   可能是旧值（转屏、窗口模式切换首帧），拿它当 `expandedBound` 会让展开态高度短一截。
    //   优先读窗口真实高度；拿不到（containerSize 为 0，首帧常见）再退回 Configuration。
    val sheetDensity = androidx.compose.ui.platform.LocalDensity.current
    val sheetWindowHeightPx = LocalWindowInfo.current.containerSize.height
    val sheetScreenHeight: Dp = if (sheetWindowHeightPx > 0) {
        with(sheetDensity) { sheetWindowHeightPx.toDp() }
    } else {
        Dp(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.toFloat())
    }
    // 🔴🔴🔴 2026-11-25（真机截图 `verify/new_home.png` 实证：迷你栏被甩到屏幕最底部、
    //   被底栏压住且被裁切）：
    //   `collapsedBound` **必须包含底栏预留高度**，不能只给迷你栏高度。
    //   依据（meilox `MainActivity.kt:806-813`）：
    //     collapsedBound = collapsedBottomReservation + miniPlayerHeight
    //   `PlayerSheetRenderer` 里收起态的落位公式是
    //     offset.y = expandedBound − miniAnchor(≈collapsedBound)
    //   ⇒ collapsedBound 同时是「迷你栏底边距屏幕底的距离」。
    //   只给 48dp 就等于把迷你栏贴到屏幕最底（被底栏盖住）。
    // 🔴🔴🔴 2026-12-10（换机破根因 · 对齐 meilox `MainActivity.kt:774/850-857`）：
    //   meilox 的 `collapsedBottomReservation = 真实系统底部inset + NavigationBarHeight − margin`，
    //   吃设备 inset ⇒ 换机不破。fork 此前把这里写死 `96.dp`（= 恰好某台机的 inset 凑数），
    //   其它机型（inset 不同）就偏 —— 这是「收缩态又偏上/换机露馅」的根。
    //   ⚠ 但"照抄 meilox 公式"这一步 2026-12-10 17:5x 实测翻车（见下），说明 fork 的 dock
    //     与 mini 锚点之间还差着 fork 独有的项（chrome 内 8dp padding + 收缩上抬 7dp 等），
    //     公式必须把这部分一起吸收，不能只搬 inset 项。
    // 🔴🔴🔴 2026-12-10 17:5x（用户：「两台机子上都极度偏下」）：
    //   上一版 `reservation = inset + MeloXNavExpandedHeight − MeloXNavBarBottomMargin`
    //   = `inset + 54` **实测翻车**，先把实测值记在这里（dumpsys window 量的）：
    //     · iQOO V2505A：navigationBars frame [0,3096][1440,3168] = **72px**，density 640 ⇒ **18dp**
    //     · Redmi K20 Pro：**没有 navigationBars InsetsSource**（MIUI 手势导航不注入 nav inset）⇒ **0dp**
    //   ⇒ 实际算成 iQOO 72dp / Redmi 54dp，比原 96dp 分别下移 24dp / 42dp = 「极度偏下」。
    //   ⇒ 先回 96dp 基线止血（iQOO 已由用户判定对齐的那版）。
    //   ⚠ 96dp 同样是"某台机凑出来的数"；设备无关的解不是换公式，而是**量 dock 真实顶边**
    //     （`onNavBounds` 已上报 navRect）。本版先只打诊断日志，不参与布局。
    val sheetInsetView = androidx.compose.ui.platform.LocalView.current
    var sheetNavBottomPx by remember(sheetInsetView) {
        androidx.compose.runtime.mutableIntStateOf(meloXStableNavigationBottomPx(sheetInsetView))
    }
    LaunchedEffect(sheetInsetView) {
        while (true) {
            val raw = meloXNavigationBarsBottomPx(sheetInsetView)
            val px = if (raw > 0) raw else meloXStableNavigationBottomPx(sheetInsetView)
            if (px > 0 && px != sheetNavBottomPx) sheetNavBottomPx = px
            kotlinx.coroutines.delay(if (raw > 0) 500L else 80L)
        }
    }
    // 🔴🔴 2026-12-13（用户：「其他模式还会出现，如选择右上」）：顶部档迷你栏贴顶用。
    //   顶部档（mini=TopLeft/TopRight）迷你栏应贴在**屏幕顶部**，而 sheet 的
    //   collapsedContent 宿主是按底部模型（`expandedBound - miniAnchor`）算 y 的，
    //   直接用会把它画到屏幕中下部（用户看到"抬高/悬空"）。
    //   ⇒ 取真实状态栏高度（忽略可见性，与 `stableStatusBarsInsets` 同源但
    //     **不注册 listener**，避免与它互踩），换算成顶部贴顶基线。
    var sheetStatusBarTopPx by remember(sheetInsetView) {
        androidx.compose.runtime.mutableIntStateOf(
            androidx.core.view.ViewCompat.getRootWindowInsets(sheetInsetView)
                ?.getInsetsIgnoringVisibility(
                    androidx.core.view.WindowInsetsCompat.Type.statusBars(),
                )?.top ?: 0,
        )
    }
    LaunchedEffect(sheetInsetView) {
        while (true) {
            val raw = androidx.core.view.ViewCompat.getRootWindowInsets(sheetInsetView)
                ?.getInsetsIgnoringVisibility(
                    androidx.core.view.WindowInsetsCompat.Type.statusBars(),
                )?.top ?: 0
            if (raw > 0 && raw != sheetStatusBarTopPx) sheetStatusBarTopPx = raw
            kotlinx.coroutines.delay(if (raw > 0) 500L else 80L)
        }
    }
    // 🔴🔴🔴 2026-12-10 18:0x（**用探针实测矩形反推**，不是试数字）：
    //   两台机 `MeloxMiniProbe` 实测（reservation=96 时）：
    //     iQOO  : inset 72px/4.0=18dp → navTop(距屏幕底)=88.00dp, mini底距底=100dp ⇒ gap 12.0dp
    //     Redmi : inset raw=0→兜底 44px/2.75=16dp → navTop=86.18dp, mini底距底=100dp ⇒ gap 13.8dp
    //   ⇒ 唯一随设备变的量就是 **dock 用的那个 inset**（与 `stableNavigationBarsPadding()`
    //     同源），mini 相对它的 gap 应恒为 12dp。展开态：
    //       navTop = inset + chromeBottomPadding(8) + MeloXNavExpandedHeight(62)
    //       mini底  = reservation + 4（mini 内部净偏移，两台实测都是 4dp）
    //     ⇒ reservation = navTop + 12 − 4 = inset + 78
    //        = inset + MeloXNavBarBottomMargin(8) + MeloXNavExpandedHeight(62) + 8.dp
    //   代入验证：iQOO 18+78 = **96**（= 用户判定对齐的现值，零变化）；
    //            Redmi 16+78 = **94**（比 96 下移 2dp，正好补掉那 1.8dp 偏上）。
    //   ⚠ 之前写成 `inset + 54`（把 8 当成"减"而不是"加"）⇒ 全局少 24dp = 极度偏下。
    // 🔴🔴 2026-12-13（用户：「关闭分屏模式的底栏，样式参考 meilox」+「间距没算好」）：
    //   **横屏 + 关闭分屏**时底部没有 tab 胶囊（tab 在顶部），迷你栏是 meilox 那条
    //   64dp 胶囊 ⇒ 收起态锚点不该再按「迷你栏 + 底栏」叠放模型留 78dp。
    //   真机标定（K20，2340×1080，实测像素）：
    //     · 保留 78dp 占位 ⇒ 内容底边距屏底 53dp（悬空）
    //     · 靠 `collapsedDragOffset` 补 40~45dp ⇒ 在 39dp / 4dp 之间**跳变**（锚点吸附，
    //       不是连续量，不可用）
    //   ⇒ 正确做法是直接改 `collapsedBound`（连续量）：reservation 从 94dp 收到 31dp
    //     （31 = 贴底间距 8dp + 盒子 110dp 与内容 64dp 的居中差 23dp）。
    //   ⚠ 判据用 `LocalWindowInfo`（与 `windowSizePx` 同源），⛔ 不用 Configuration
    //     —— 转屏期 Configuration 会晚 1~2 帧，那一帧会把锚点算错。
    val sheetLandscapeNoSplit = !MeloXSettingsRuntime.splitScreenEnabled &&
        androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.let {
            it.width > it.height
        }
    val sheetBottomReservation = with(sheetDensity) { sheetNavBottomPx.toDp() } +
        if (sheetLandscapeNoSplit) {
            // 真机标定（K20 横屏，像素实测）：附加 +5dp ⇒ 玻璃底边距屏底 **21dp**；
            //   目标 meilox 贴底间距 8dp ⇒ 附加量 = 5 − (21−8) = **−8dp**
            //   （= 在系统手势条 inset 之上再收 8dp，玻璃正好落在 inset 外沿上方 8dp）。
            (-8).dp
        } else {
            com.lladlam.melox.ui.glass.glasmio.MeloXNavExpandedHeight +
                com.lladlam.melox.ui.glass.glasmio.MeloXNavBarBottomMargin +
                8.dp
        }
    // 🔴🔴 2026-12-13（用户：「其他模式还会出现，如选择右上」）：顶部档迷你栏贴顶基线
    //   = 状态栏高度 + chrome 内边距（与顶部导航胶囊同基线）。
    val sheetTopReservation: androidx.compose.ui.unit.Dp =
        with(sheetDensity) { sheetStatusBarTopPx.toDp() } +
            com.lladlam.melox.ui.glass.glasmio.MeloXNavBarBottomMargin
    // 🔴🔴🔴 2026-12-09（用户：「第一次安装没有音乐播放，迷你栏应隐藏，点歌才出来，对齐 meilox」）：
    //   meilox `MainActivity.kt:870` 不传 initialAnchor ⇒ 默认 dismissedAnchor（无播放内容态），
    //   再靠 `syncPlaybackVisibility(player.currentMediaItem != null)` 在有歌时 collapseSoft 弹出。
    //   fork 此前写死 collapsedAnchor ⇒ 冷启动即使无歌，sheet 也停在收起态、迷你栏直接挂载显示。
    //   ⇒ 改回 dismissedAnchor（与 meilox 同源）；下面 LaunchedEffect(hasMedia) 接上
    //     syncPlaybackVisibility 负责有歌时弹出，恢复队列也会被它带出来（跟随 meilox）。
    val playerSheetState = com.lladlam.melox.ui.player.sheet.rememberGlasmioBottomSheetState(
        dismissedBound = 0.dp,
        collapsedBound = com.lladlam.melox.ui.player.MeloXMiniPlayerHeight + sheetBottomReservation,
        expandedBound = sheetScreenHeight,
        initialAnchor = com.lladlam.melox.ui.player.sheet.dismissedAnchor,
    )
    // 🔴🔴🔴 2026-12-09（用户：「恢复队列的迷你栏弹出动画还是没修好」，对齐 meilox）：
    //   meilox MainActivity:1063 用 Player.Listener 在 EVENT_MEDIA_ITEM_TRANSITION / 绑定首帧
    //   直接调 state.syncPlaybackVisibility(player.currentMediaItem != null)，绕过重组链。
    //   fork 此前只有 LaunchedEffect(hasMedia)（UI 快照重组，冷启动慢 1.4s 撞卡顿 ⇒ 跳变）。
    //   ⇒ 在 state 的 onEvents 里挂直驱回调；syncPlaybackVisibility 内部判 targetAnchor，
    //     不打断展开态/手势，与 hasMedia 那条 LaunchedEffect 并存不冲突（幂等）。
    DisposableEffect(playbackState, playerSheetState) {
        playbackState.onPlaybackVisibilityChanged = { hasItem ->
            playerSheetState.syncPlaybackVisibility(hasItem)
        }
        onDispose { playbackState.onPlaybackVisibilityChanged = null }
    }
    // meilox `PlayerSheetLayers`：sheet 的四块 GraphicsLayer（miniHost / mini /
    // miniTrailing / full）+ 逐帧 motionFrame。BottomSheet 三槽的绘制核心。
    val playerSheetLayers = com.lladlam.melox.ui.player.sheet.rememberPlayerSheetLayers(playerSheetState)
    // 🔴🔴🔴 2026-11-27 **重构：单一状态源**
    //   meilox 只有 `GlasmioBottomSheetState` 一个开合状态源（研究已确认：
    //   源码里**没有** SeekableTransitionState 参与播放页开合）。
    //   本文件此前并存 `playerTransitionState`（SeekableTransitionState）+ `playerSheetState`，
    //   只在 4 个显式回调点双写 ⇒ 上滑手势只驱动 sheet、transition 不跟
    //   ⇒ 内容透明 / 后方页不缩放 / 展开完才出画面（真机多次实证）。
    //   ⇒ 现在所有"开合进度"统一由 `playerOpenProgress` 提供（= sheet progress，0=收起 1=展开）。
    //     用 derivedStateOf 包装：绘制期读、不触发重组。
    // 迷你栏是否该显示（有内容 + sheet 未完全收起）。绘制期读、不触发重组。
    val miniBarVisibleState: State<Boolean> = remember(playbackState, playerSheetState) {
        derivedStateOf { playbackState.hasMedia && !playerSheetState.isDismissed }
    }
    val playerOpenProgressState = remember(playerSheetState) {
        derivedStateOf { playerSheetState.progress.coerceIn(0f, 1f) }
    }
    // ⛔ 2026-12-04 实测**否决**「改成 lambda」方案（A/B 各 3 轮，均 AOT）：
    //   改 lambda 后 `drawWithContent` 每帧读 State ⇒ 每帧失效 ⇒ **全屏 1080×2340 重绘**，
    //   RenderThread `Drawing` 每帧 40ms（稳态），>33ms 帧数 4→8~10。虽然 animation 峰值
    //   46.8→40.2ms，但代价是稳态更差，净亏。恢复 `by`（值捕获，draw 只在必要时重绘）。
    val playerRootFraction by playerOpenProgressState

    // ★★ 上游 0.7.5：「播放页完全覆盖时，整页停止绘制」（省底页 replay）。判据下沉到
    //   `AnimatedContent` 的 draw lambda 里在**绘制期**读 `playerRootFraction`（见该处）。
    //
    //   🔴🔴 2026-11-23 根因修复（.fork release 冷启动上滑打开播放页后整屏黑屏冻结）：
    //   上游原实现用 `derivedStateOf { playerRootFraction >= 1f }` 的布尔去**增删**
    //   `Modifier.drawWithContent{}` 节点：命中一次后节点被插入、吞掉 AnimatedContent
    //   子树绘制，`playerRootFraction` 回落时节点移除但子树不再恢复绘制 —— 与本地 11-13
    //   定案删掉的是同一个坑。冷启动时 service 重连让 `hasMedia` 抖动触发 `snapTo(false)`
    //   正好踩中该时序 ⇒ 屏幕只剩脱离 AnimatedContent 的迷你栏缩略图 + 底栏，全黑。
    //
    //   ✅ 修法：**modifier 节点恒定**，把「是否跳过绘制」下沉到 draw lambda 内、绘制期
    //   直接读 `playerRootFraction`（每帧重绘、不重组，本项目既有绘制期读值模式）。
    //   节点不再增删 ⇒ 根除冻结；进度一回落下一帧底页自动恢复；「铺满不画底页」的
    //   省 replay 意图原样保留（不是砍功能、不是补缝）。
    //   ⚠ 判据不能用 `targetState`：收起刚启动时 target 已翻 false 但外壳还铺满，
    //     用 target 会提前把底页画出来（虽然被盖住看不见，但白付一整页 replay）。

    // Prewarm the flowing-light backdrop while the player is closed. A track can
    // be selected without ever opening the shell; computing palette + first mesh
    // then would otherwise land inside the open transition and fight it for the
    // main thread. The store keeps the result for the later expansion.
    LaunchedEffect(playbackState.mediaId, playbackState.artworkUrl, playbackState.isPlaying) {
        if (MeloXSettingsRuntime.playerBackgroundMode != MeloXPlayerBackgroundMode.FlowingLight) return@LaunchedEffect
        MeloXFlowingLightBackdropPrewarm.prewarm(
            context = context,
            artworkUrl = playbackState.artworkUrl,
            isPlaying = playbackState.isPlaying,
            outgoingArtworkUrl = playbackState.outgoingArtworkUrl
                .takeIf { playbackState.isInTransition && !playbackState.transitionHandedOff },
            incomingArtworkUrl = playbackState.incomingArtworkUrl
                .takeIf { playbackState.isInTransition && !playbackState.transitionHandedOff },
        )
    }

    // ⛔ 2026-11-18 21:2x：**播放器下沉双拍触感已整体删除**（下沉视觉撤销，触感是同源残留）。
    //   原来这里有 `playerSpringThumpEngage`（Confirm，松手瞬间「啪」）与
    //   `playerSpringThumpLand`（LongPress，弹簧落定「咚」）两个 val，被
    //   `closePlayer()` 与 `onSettleCollapse()` 的两条下沉路径共用。
    //   用户口径：「下沉可以去掉」→「还有代码残留，松手时会抽搐」⇒ 两处调用 + 本定义一并删除。
    //   ⚠ 恢复下沉时，此处与那两处调用点都要加回来（`rememberSpringThump` 本身仍保留，底栏在用）。
    // ★ 打开播放页的触感 = **连续双拍**（2026-10-15 第二轮定案）。
    //
    // 原版的「双拍」真身：**`MeloXIOSLyricsPanel` 首次挂载**时，列表边沿观察者
    //   `snapshotFlow{ canScrollForward to canScrollBackward }` 对**两个条件各震一记**
    //   `LongPress`；挂载瞬间列表停在 (0,0)、两者皆 `false` ⇒ **同一帧连发两记**
    //   ⇒ 系统顺序播放出两下 = 用户听到的「双拍」。
    //   面板在旧口径下于**转场开始**就组合 ⇒ 这两下恰好落在点击瞬间；
    //   2026-10-15「常驻重层延后组合」把面板首帧组合推到转场结束 ⇒ 整体后移
    //   ⇒ 用户报「点击瞬间有、性能版打开完之后才有」。
    //
    // ⚠⚠ 修法要点（踩过两次）：
    //   原版这两下是**紧挨着**的（同帧 / 相隔一两帧，用户听成「连续的」），
    //   **不是**「点击一拍 + 展开落定一拍」——落定在数百毫秒之后，用户会直接判成「不连续」。
    //   ⇒ 这里显式复刻：两记 `LongPress` 都钉在**点击帧**、只隔约 60ms，
    //     不再依赖歌词面板的挂载时机与它的条件个数。力度沿用 `LongPress`（与原版一致，不改成 Confirm）。
    //   误触发已在 `MeloXIOSLyricsPanel` 侧去掉（初值 `true`→`null`、跳过首次发射），保证不叠成三下。
    val playerOpenThump = rememberSpringThump(HapticFeedbackType.LongPress)

    // 下沉进度（0 静止 / 1 完全沉下）。**只在 draw 期调用**（graphicsLayer /
    // drawBehind / drawWithContent 的 lambda 里读 playerRootFraction）⇒ 每帧只重绘，
    // 不重组 MeloXApp 这棵大树、也不重排页面。
    // ⚠ **线性映射，不再套 smoothStep**（2026-09-28 三次定档）：套窗口会让下沉提前
    //   14% 停住、而外壳还在动 ⇒ 用户报障「没有跟动画同步」。线性 + [ScaleStart]=0 /
    //   [ScaleEnd]=1 时 f ≡ playerRootFraction，与外壳 morph 是**同一条** master 曲线。
    //   ⚠ 关闭方向的过冲回弹现在由同一条 master spec（iOS 回弹曲线）直接给出，f 会略为负。
    // ⛔ 2026-11-28 13:3x **背景页「橡皮筋外扩」已撤销**（回到 meilox 口径）。
    //   它唯一的数据源是 `playerSheetState.overdragPx`，而 meilox 的 state 从不越界
    //   （`sheetDragValue` clamp + ζ=1 弹簧 + `lowerBound = collapsedBound`）⇒ 该值恒 0。
    //   保留一个恒 0 的外扩增益只会掩盖几何真相，所以删掉整条链路。
    val recedeMasterFraction: () -> Float = {
        if (MeloXSettingsRuntime.reduceMotion) {
            0f
        } else {
            // ★★★ 2026-11-18 23:5x（用户：「跟背景页下沉没有联动好」）：
            //   **手势接管时改读真实几何**（`MeloXShellGeom.visualFraction`）。
            //   原因：下拉拖拽是「全屏尺寸恒定 + 整体平移」——形态进度锁在 1，只有位置在动，
            //   而旧写法读的是 `SeekableTransitionState` 的分数 ⇒ 把页面拖下半屏，背景**纹丝不动**；
            //   松手收敛同理（位置/形态是两条独立 Animatable，与 transition 不同源）。
            //   ⚠ 程序路径（点击开/关）下 `visualFraction` **恒等于** `playerRootFraction`
            //     （外面就是 `lerp(mini, host, p)` 的 `top`）⇒ 缓动曲线一个字没变，这点已核对。
            //   ⚠ NaN = 无宿主 ⇒ 退回旧口径。⛔ 不能用 `>=0`：关闭 release 的微过冲
            //     会给出合法的小负值（真机实测 -0.0001），旧判据把它当无宿主后回退
            //     到 playerRootFraction≈0.78 ⇒ 背景瞬间缩小一档（用户复现多次）。
            val visual = MeloXShellGeom.visualFraction
            val base = if (visual.isNaN()) playerRootFraction else visual
            val span = (MeloXPlayerRecede.ScaleEnd - MeloXPlayerRecede.ScaleStart)
                .takeIf { it > 0f } ?: 1f
                    // ⚠ 只裁上界（1）：关闭过冲时 f<0（页面缩放 >1、被屏裁掉）必须放行，正是回弹来源。
            // 🔴 2026-11-27 定案：**过冲不进 f**。
            //   试过把 `overdragShare` 从 f 里减掉（f<0 ⇒ sx>1 ⇒ 页面外扩），但它同时驱动
            //   底部 chrome（`meloXChromeRecedeLayer(recedeFraction)`）与下沉位移 ⇒ 底栏会一起
            //   被放大，观感是「整块 UI 弹了一下」而不是「背景页往外扩」。
            //   ⇒ f 只负责正常的下沉/缩放；橡皮筋的「往外扩」在下面背景页自己的
            //     graphicsLayer 里用独立增益叠加（chrome 不受影响）。
            ((base - MeloXPlayerRecede.ScaleStart) / span).coerceAtMost(1f)
    }
    }
    var playerArtworkPageUsesScale by remember { mutableStateOf(false) }
    // ── 系统屏幕圆角（Apple Music 口径，2026-09-28 十次定档）────────────────
    //   页面与播放器外壳**共用同一个值**（`rememberMeloXDisplayCornerInfo()`，内部轮询到
    //   真取到为止）。用户要求「再次确认获取系统圆角」⇒ debug 包在屏幕上打读数
    //   （runtime = WindowInsets 原始读数，used = 实际渲染采用值），release 不打。
    //   真值参考（iQOO 15）：`dumpsys window` 的 `mRoundedCorners radius=184`（四角同值）。
    val density = LocalDensity.current
    val displayCorner = rememberMeloXDisplayCornerInfo()
    val displayCornerPx = displayCorner.usedPx
    // ★★ 2026-10-26（打开动画性能，B 方案）：「外壳是否已完全盖住底部 chrome」的唯一判定器。
    //   读者见 `MeloXChromeOcclusion.kt` 文件头：外壳把底栏整块压在下面时，底栏那批液态玻璃
    //   仍在每帧整屏采样背板 + 跑 blur/lens，`bottomChromeBackdrop` 录制点也仍在每帧整屏重录
    //   （18.25MB/帧上传）—— 全部为零可见收益的支出。
    //   ⚠ 判据是**几何**的（外壳真实 bounds vs chrome 玻璃面），不是进度阈值：
    //     外壳起点随底栏设置变（竖屏 / 横屏 / 双栏 / 侧栏 / 内联迷你栏），写死阈值必然在
    //     某种配置下早判 ⇒ 玻璃先关掉、外壳还没盖上去 ⇒ 露馅。
    val chromeOcclusion = remember {
        MeloXChromeOcclusionGate()
    }
    // ★★ 2026-10-26 第二次实测修正：**判据的驱动点必须是 bounds 每帧求值处**。
    //   原来挂在「画黑底那个 Box」的 `drawBehind` 上（靠它每帧读 `recedeFraction()` 失效），
    //   真机实测**整段转场只跑了 2 次**（mxdiag 里 `chromeOcclProbe` 只有 2 行）⇒ 闸门
    //   既翻不早、收起方向也一次都没翻回 false（靠 `reset()` 兜到最后）。
    //   ⇒ 改为由 `MeloXShellGeom.record()`（`sharedBounds` 每帧求 bounds 的唯一位置）直接
    //     回调。那里是**确定性每帧**的，与任何绘制/失效优化无关。
    //   ⚠ 代价：`evaluate()` 在 layout 期写 `occluded`（翻 true 时触发一次重组）。
    //     一次开合最多 2 次，可接受；稳态不动 ⇒ 零开销。
    DisposableEffect(chromeOcclusion) {
        MeloXShellGeom.onFrame = { chromeOcclusion.evaluate() }
        onDispose { MeloXShellGeom.onFrame = null }
    }
    val windowSizePx = LocalWindowInfo.current.containerSize
    SideEffect {
        // 幂等写普通字段（不是 State）：窗口尺寸 / density / 系统圆角都只在配置变化时变。
        // 放在 `SideEffect` 而不是组合体里，是为了不与「组合期禁副作用」那条纪律打架 ——
        // 这三行本来就只影响绘制期判据，不参与任何布局/内容。
        chromeOcclusion.windowSize = windowSizePx
        chromeOcclusion.density = density.density
        chromeOcclusion.peakCornerPx = displayCornerPx
    }
    val playerScope = rememberCoroutineScope()
    // 🔴 2026-11-25：自研 `MeloXPlayerSheetMotionState`（1200 行补丁层）已删除。
    //   播放页开合/拖拽/松手全部改由 meilox 单一状态源 `playerSheetState` +
    //   `PlayerSheetLayers`（ui/player/sheet/）驱动，与 meilox 逐字同源。
    // ★ 2026-10-15 配套「转场可打断」：**关闭落定那记「咚」的待发任务**。
    //   关闭若被新的主状态变更打断，这条延迟任务**必须撤销** ——
    //   否则它会带着旧计时在**打开途中**炸出一记无主的「咚」（听感上就是打开时莫名多了一下）。
    var playerSettleThumpJob by remember { mutableStateOf<Job?>(null) }
    // ⚠⚠⚠ 2026-10-04 修「下沉回弹偶尔消失」的历史注释：此前用 `playerClosingIntent`
    //   标记「本次主状态推进方向」（早于动画启动写、供 BoundsTransform 方向判据）。
    //   🔴🔴🔴 2026-11-27 **重构：单一状态源** —— 上述 `playerTransitionJob` /
    //   `playerClosingIntent` / `playerTransitionTargetOpen` 全部删除（它们只服务于
    //   `SeekableTransitionState` 那个已废弃的第二状态源）。方向不再需要提前镜像：
    //   开合全由 `playerSheetState.targetAnchor`（sheet 单一状态源）表达，
    //   任何一起转场都能在任意帧从 sheet 读到确定方向。
    // ⚠ 必须在**每个**主状态变更点都写（openPlayer / closePlayer / intent 打开 /
    //     手势 seek 收起 / 手势释放 settle），漏一处就会留一条漏回弹的路径。
    val clipboardTarget = remember(clipboardLinkRequest, selectedSourceId) {
        if (selectedSourceId.builtIn == MusicSource.Netease) {
            clipboardLinkRequest?.let(NeteaseClipboardLink::parse)
        } else {
            null
        }
    }
    val openPlayer: () -> Unit = {
        if (playbackState.hasMedia) {
            // 帧取证锚点：「点击这一刻」到 `shell-start`（转场真正起跑）的差
            // = 用户感知的启动延迟。1600ms 后自动落盘（整段动画 ~700ms + 余量）。
            // ★ 打开触感 = **连续双拍**（复刻原版「歌词面板首次挂载时同帧连发两记 LongPress」）：
            //   两记都钉在**点击瞬间**、只隔约 60ms —— ⚠ 不是「拍 1 在点击、拍 2 在落定」。
            //   说明见上方 `playerOpenThump` 声明处。
            //   60ms = 干净的双击节奏（≲20ms 会被听成一记，间隔过大则成「不连续」）。
            playerOpenThump()                     // 双拍 ①
            playerScope.launch {
                kotlinx.coroutines.delay(60L)
                playerOpenThump()                 // 双拍 ②（紧接，连续）
            }
            // ★ 转场可打断：本次是「打开」（含关闭途中被点按抢回）⇒ 撤销关闭那条尚未发出的
            //   落定「咚」，避免它在打开途中多震一记。
            playerSettleThumpJob?.cancel()
            playerSettleThumpJob = null
            // 🔴🔴 2026-12-14：**打开方向必须先撤销上一轮关闭留下的两条通道**。
            //   `PlayerSheetRelease`（松手回弹，~650ms）的几何由它自己的弹簧决定、
            //   不读 `state.progress`，且回弹落定后 `start` 仍非 null ⇒ `release.frame`
            //   继续非 null。若不清掉，本次展开的几何/转场 alpha 仍被拽向迷你栏
            //   ⇒ 「卡住一下，然后没有动画直接跳变到播放页」。
            //   `PlayerSheetSink` 同理（下沉位移朝下，与展开相反）。
            playerSheetLayers.expand()
        }
    }
    val closePlayer: () -> Unit = {
        // 🔴🔴 2026-11-18 21:2x（用户：「下沉可以去掉」+「还有代码残留，松手时会抽搐」）：
        //   **双拍下沉触感整体删除**。它是「下沉回弹」的配套反馈
        //   （拍 1 `Confirm` = 激活下沉、拍 2 `LongPress` = 弹簧落定，间隔一个设置时长），
        //   下沉视觉撤销后这两记震动就是纯残留 —— 用户感受到的「松手抽搐」
        //   正是这一对（啪 + 咚）。
        //   ⚠ 只清残留 job、不再派发新拍。恢复下沉时把两行 `playerSpringThump*()` 加回来。
        playerSettleThumpJob?.cancel()
        playerSettleThumpJob = null
        // ✅ 单一状态源：只驱动 sheet（meilox 口径，`PlayerSheetRenderer.kt:128-130`）
        playerSheetLayers.collapse()
    }
    // ★ 帧率：播放页转场（morph）**全程锁定高刷**（2026-10-16 修「120-60-120」）。
    //   症状：点开 / 收起播放页，帧率 120→60→120，中段掉到 60Hz。
    //   根因（已定位）：morph 在 `SharedTransitionLayout` 的 overlay 里飞行，主 decor
    //   那段不合成，面板会把 `setFrameRate(120)` 请求丢回 60Hz；而 `applyIntent` 有
    //   「意图不变则不下发」早退 —— 意图一直 High ⇒ 早退把重钉请求吞了，轮询再也钉不回去，
    //   只能等意图先掉 Low 再回 High 才重新生效 ⇒ 120-60-120。
    //   修法：转场进行中（`currentState != targetState`）置控制器级
    //   `playerTransitionActive=true` —— 强制 `desiredIntent=High` 且**绕过早退**每 tick
    //   重发 `setFrameRate(120)`；落定即关，交回常规判据。循环内每拍重断言 true，
    //   抗「快速重开导致旧 effect finally 把标志误关」的竞态。
    //   ⚠ 只读布尔 `currentState/targetState`，**绝不读 `.fraction`**（根 composable
    //   读 fraction 会触发全树重组抖动 —— 见文件头铁律）。
    val neteaseSession = rememberNeteaseSessionStore()
    // ⚠ 2026-10-16：登录是在**独立 Activity**（`MeloXNeteaseLoginActivity`）里完成的，
    //   它只把 cookie 写进加密存储；而这里的 store 实例只在构造时读过一次 cookie ⇒ 登录
    //   返回后设置页的账号卡仍显示「登录」，要等进程重启才刷新。回到前台时把持久化的
    //   cookie 拉回（幂等），账号状态随即由 `LaunchedEffect(neteaseSession.cookie)` 补拉资料。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        neteaseSession.reloadFromStorage()
    }
    val rootPageState = rememberSaveableStateHolder()
    // Page glass samples a stable background layer. The page itself is
    // recorded separately for the bottom chrome, so neither layer samples
    // its own controls and HWUI never enters a recursive RenderNode graph.
    val pageBackdrop = rememberLayerBackdrop()
    val bottomChromeBackdrop = rememberLayerBackdrop()
    // ══ 亮度采样源图层（2026-10-19，换掉 PixelCopy）══════════════════════════
    //   由 glasmio 录制节点（recede 外层 Box 的 drawWithContent）在绘制时**顺手**录一份
    //   等比缩到 96px 宽的内容，采样循环再 `toImageBitmap()` 读回算均值。
    //   ⚠ 声明提前到 backdrop 区：录制节点（MeloXApp 的 recede Box）在
    //   `LocalBottomBarLuminanceLayer` 的 CompositionLocalProvider 之外，直接闭包引用。
    //   （旧引擎是导航胶囊 onDrawBackdrop 里录；glasmio 路径改由录制节点统一录，
    //   内容同样「不含玻璃自己」⇒ 采样口径一致。）
    val bottomBarLuminanceLayer = rememberGraphicsLayer()
    // 🔴 2026-11-15（上滑收缩卡顿修复）：亮度录制的节流时钟。绘制期写普通字段
    //   （非 snapshot state），避免写 state 触发重组。100ms 节流 ≈ 采样周期 120ms。
    val lastLuminanceRecordMs = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    // port/glasmio：Glasmio 自己的录制。⛔ 不能用 kyant0 的 Backdrop 适配，
    // 否则 Glasmio 拿不到 BackdropEffectScopeImpl、静默退回灰色降级材质。
    val glasmioChromeBackdrop =
        io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop()
    // ⚠ 全屏播放器「封面背景」背板（2026-09-30）：声明在 MeloXApp 层，由
    //   MeloXIOSNowPlayingSharedHost 录制（其内 .layerBackdrop 节点）、供迷你栏采样。
    //   关闭播放页时迷你栏玻璃按 expansionProgress 在「封面背板 ↔ 主页背板」间交叉淡入，
    //   消除关闭末帧「封面色 → 液态玻璃」硬切。详见 MeloXIOSMiniPlayer。
    val playerControlBackdrop = rememberLayerBackdrop()

    LaunchedEffect(playbackConnectionEnabled, forceSecurityUpdates) {
        if (!playbackConnectionEnabled) return@LaunchedEffect
        if (!forceSecurityUpdates) MeloXForcedUpdate.clear()
        val autoCheck = MeloXSettingsPreferences.boolean(context, "update_auto_check", true)
        if (!forceSecurityUpdates && !autoCheck) return@LaunchedEffect
        val now = System.currentTimeMillis()
        val last = MeloXSettingsPreferences.string(context, "update_last_check_ms", "0").toLongOrNull() ?: 0L
        if (!forceSecurityUpdates && now - last < 24L * 60L * 60L * 1000L) return@LaunchedEffect
        val client = MeloXUpdateClient(context)
        runCatching { client.latestStableRelease() }.getOrNull()?.let { release ->
            MeloXSettingsPreferences.setString(context, "update_last_check_ms", now.toString())
            // 🔴 2026-12-13（用户：「去除更新弹窗」）：**不再弹普通版本更新提示**。
            //   此前查到新版本就 `availableUpdate = release`，首页一开就被「发现 MeloX x.y.z」
            //   弹窗打断（真机每次冷启动都出现）。现在只保留**安全强制更新**这一条通道
            //   （由远端配置 `securityUpdate.enabled` + `release.securityCritical` 双闸门控制，
            //   默认关闭 ⇒ 常规使用完全不打扰）。
            // 比较时带上本机 BUILD_REV，同一版本线的重发包不会误判。
            //   ⛔ 仍然不设 `availableUpdate`（fork 明令不弹普通更新）。
            if (client.isNewerThanInstalled(release.version) &&
                forceSecurityUpdates && release.securityCritical
            ) {
                MeloXForcedUpdate.require(release)
            }
        }
    }

    val currentListDetailMode by rememberUpdatedState(listDetailMode)
    // 🔴 2026-12-13：滚动连接对象是 `remember` 出来的（捕获值会陈旧）⇒ 横屏闸门
    //   必须走 `rememberUpdatedState`，转屏后**同一个连接实例**也能立刻读到新值。
    val currentLandscapeNoCollapse by rememberUpdatedState(landscapeNow)
    val chromeConfiguration = "$listDetailMode:${MeloXSettingsRuntime.splitNavigationPosition.name}:" +
        "${MeloXSettingsRuntime.splitMiniPlayerPosition.name}:${MeloXSettingsRuntime.disableAutomaticTabBarShrink}"
    var previousChromeConfiguration by rememberSaveable { mutableStateOf(chromeConfiguration) }
    LaunchedEffect(chromeConfiguration) {
        if (previousChromeConfiguration != chromeConfiguration) {
            tabBarMinimized = false
            scrollAccumulator = 0f
        }
        previousChromeConfiguration = chromeConfiguration
    }
    // ★ 2026-11-11（port/glasmio #4）：Glasmio 连续收缩驱动。
    //   取代 MeloX 原版 ±18px 二值翻转：向下滚累积 progress（滑满 64dp 即全缩），
    //   向上滚回展；先走 96dp 最小滚动区间做激活门槛，避免顶部抖动。
    //   progress 直接作为 hint 喂给底栏 morph ⇒ "滑多少缩多少、快滑快缩、慢滑慢缩"。
    val tabBarMinimizeConnection = remember(density) {
        object : NestedScrollConnection {
            val activeDistancePx = with(density) { 64.dp.toPx() }
            val minimumRangePx = activeDistancePx * 1.5f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // 手指/惯性开始推力 ⇒ 标记「正在滚动」，滚动提示切到跟手档位。
                isTrackingScrollState.value = true
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (MeloXSettingsRuntime.disableAutomaticTabBarShrink || currentLandscapeNoCollapse ||
                    !meloXChromeScrollCoupled(
                        currentListDetailMode, MeloXSettingsRuntime.splitNavigationPosition, MeloXSettingsRuntime.splitMiniPlayerPosition,
                    )) {
                    tabBarMinimized = false
                    tabBarCompactProgress = 0f
                    scrollAccumulator = 0f
                    return Offset.Zero
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (MeloXSettingsRuntime.disableAutomaticTabBarShrink || currentLandscapeNoCollapse ||
                    !meloXChromeScrollCoupled(
                        currentListDetailMode, MeloXSettingsRuntime.splitNavigationPosition, MeloXSettingsRuntime.splitMiniPlayerPosition,
                    )) {
                    tabBarMinimized = false
                    tabBarCompactProgress = 0f
                    scrollAccumulator = 0f
                    return Offset.Zero
                }
                // 🔴🔴 2026-11-11 第十二轮（用户：「上滑缩小的感觉还是跟 glasmio 不一样」）
                //   1:1 复刻 `GlasmioNavigationScrollState.advance()` 的语义：
                //   · **双向连续**：progress += signedDelta / 64dp（正缩负展），不是先攒
                //     96dp 门槛再动 —— 那个门槛让前 96dp 完全没有反馈，手感发死。
                //   · **达 1 即锁死**（Glasmio: `progress == 1 ⇒ isCompact = true; phase = Inactive`），
                //     锁定后继续滚不再变化；反向则直接回 0 展开（`setEndpoint(compact=false)`）。
                //   · 连续值只喂「5% 跟手缩放」，胶囊→圆球的 morph 由布尔端点走 .3s 弹簧
                //     —— 两条时钟分开，才是 Gla 那种"跟手微缩 + 到点脆落位"的观感。
                val delta = -consumed.y
                if (delta > 0f) {
                    if (!tabBarMinimized) {
                        tabBarCompactProgress =
                            (tabBarCompactProgress + delta / activeDistancePx).coerceIn(0f, 1f)
                        if (tabBarCompactProgress >= 1f) {
                            tabBarMinimized = true
                            compactReverseDistancePx = 0f  // 刚收缩：反向累积从 0 起
                        }
                    }
                    // 上滑（继续收）会抵消已累积的反向距离（meilox `reverseDistancePx - signedDelta`）
                    compactReverseDistancePx = (compactReverseDistancePx - delta).coerceAtLeast(0f)
                } else if (delta < 0f) {
                    if (tabBarMinimized) {
                        // 🔴🔴 2026-11-22（对齐 meilox：刚收缩不能马上展开）——
                        //   旧代码：`if(tabBarMinimized){展开}` —— 收缩后任意下滑立刻展开。
                        //   meilox 原文（MeiloXNavigationScrollState.advance L187-195）：
                        //   compactTarget 时累积 `reverseDistancePx`，**≥ activeDistancePx(64dp)**
                        //   才 `setEndpoint(compact=false)` 展开。
                        //   ⇒ 下滑累积够 64dp 才展开；期间 tabBarCompactProgress 不动（保持全缩）。
                        compactReverseDistancePx = (compactReverseDistancePx - delta).coerceAtLeast(0f)
                        if (compactReverseDistancePx >= activeDistancePx) {
                            tabBarMinimized = false
                            tabBarCompactProgress = 0f
                            compactReverseDistancePx = 0f
                        }
                    } else {
                        tabBarCompactProgress =
                            (tabBarCompactProgress + delta / activeDistancePx).coerceIn(0f, 1f)
                    }
                }
                return Offset.Zero
            }

            // 🔴🔴 2026-11-21 02:0x（底栏缩小松手不恢复 —— 对齐 meilox
            //   `MeiloXNavigationScrollState.onPreFling/onPostFling` + `finishGesture`）：
            //   原来只有 onPreScroll/onPostScroll，**缺 fling 收敛** ⇒ 向上滚一点松手后
            //   `tabBarCompactProgress` 卡在 (0,1) 的中间值、底栏保持缩小不回弹。
            //   meilox 语义：松手（fling 起/止）时按端点收敛——progress 到 1 才锁缩小，
            //   否则回 0 展开（`setEndpoint(floor(progress) == 1f)`）。
            //   · onPreFling：无惯性（available.y==0，纯松手）立即收敛；有惯性交给 onPostFling。
            //   · onPostFling：惯性滚动结束后收敛。
            override suspend fun onPreFling(available: Velocity): Velocity {
                // 松手：不再跟手（提示回到落位档）。
                isTrackingScrollState.value = false
                if (available.y == 0f) settleCompactEndpoint()
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                isTrackingScrollState.value = false
                settleCompactEndpoint()
                return Velocity.Zero
            }

            private fun settleCompactEndpoint() {
                // 已锁死（tabBarMinimized，progress 曾到 1）⇒ 保持缩小；否则回 0 展开。
                // 与 meilox `finishGesture()` 的 `setEndpoint(floor(progress) == 1f)` 同语义。
                if (!tabBarMinimized && tabBarCompactProgress > 0f) {
                    tabBarCompactProgress = 0f
                }
            }
        }
    }

    // 🔴 收缩进度的兜底清零：`tabBarMinimized` 没翻转、但 progress 卡在 (0,1) 中间值时
    //   （快速滑动被 fling 打断 / 外部重置），没有任何回调会来收尾 ⇒ 底栏永久半缩。
    //   snapshotFlow 盯「是否在滚动 + 是否已收缩 + 进度」，停手 150ms 后仍卡着就清零。
    LaunchedEffect(Unit) {
        snapshotFlow {
            Triple(isTrackingScrollState.value, tabBarMinimized, tabBarCompactProgress)
        }.collectLatest { (tracking, minimized, progress) ->
            if (!tracking && !minimized && progress > 0f) {
                delay(150L)
                tabBarCompactProgress = 0f
            }
        }
    }
    LaunchedEffect(openNowPlayingRequest, playbackState.hasMedia) {
        if (openNowPlayingRequest > 0 && playbackState.hasMedia) {
            // ★ 转场可打断：同 `openPlayer` —— 撤销关闭那条待发的落定「咚」。
            playerSettleThumpJob?.cancel()
            playerSettleThumpJob = null
            // 🔴 2026-12-14：与 `openPlayer` 同一条口径 —— 展开前无条件撤销上一轮
            //   关闭遗留的回弹（`PlayerSheetRelease`）与下沉（`PlayerSheetSink`）。
            playerSheetLayers.expand()
        }
    }

    LaunchedEffect(clipboardLinkRequest, clipboardTarget, selectedSourceId) {
        if (clipboardLinkRequest != null && clipboardTarget == null) onClipboardLinkConsumed()
    }

    var hasConnectedMedia by remember { mutableStateOf(false) }
    // 🔴 2026-11-23 根因修复（.fork release 冷启动上滑打开播放页后灰壳冻结）：
    //   service 重连的「空 UI 快照」会让 hasMedia 抖动 false；旧逻辑在此无条件
    //   `snapTo(false)`，正好踩中它自己注释警告的场景——把用户正在打开/已展开的
    //   播放页强行拉回收起态。
    //   🔴🔴🔴 2026-11-27 **重构：单一状态源** —— 判据改为读 sheet：
    //   `isContentVisible`（= isExpanded || isTransitioning，meilox MainActivity
    //   同款判据）。空快照只有在用户**并未**在打开/已展开播放页时才收 sheet
    //   （`.collapse`，与 meilox L1062 同一语义）。sheet 单源，不存在"两条进度脱钩"。
    val playerOpenIntentLatest = rememberUpdatedState {
        playerSheetState.isContentVisible
    }
    LaunchedEffect(playbackState.hasMedia) {
        if (playbackState.hasMedia) {
            hasConnectedMedia = true
            // 🔴 2026-12-09 对齐 meilox `syncPlaybackVisibility`：有歌且 sheet 处于 dismissed
            //   （冷启动恢复队列 / 首次点歌）⇒ collapseSoft 把迷你栏弹出来。函数内部会判
            //   targetAnchor，不打断展开态与用户手势。
            playerSheetState.syncPlaybackVisibility(true)
        } else if (hasConnectedMedia && !playerOpenIntentLatest.value()) {
            // Initial service reconnection has an empty UI snapshot. It must not
            // close a restored player before the real queue/metadata arrives.
            // 🔴 2026-12-09：这里**必须保持 collapseSoft，不能改 dismiss**。
            //   hasMedia 是 UI 快照，冷启动恢复队列会 false→true→(空快照)false→true 抖动；
            //   若在抖动 false 时 dismiss，会把刚 collapseSoft 弹出的动画打断、value 拉回
            //   屏幕外 ⇒ 迷你栏「跳变」而非滑入（用户实测回归）。
            //   保护：弹出动画期 isTransitioning=true ⇒ playerOpenIntentLatest.value()=true
            //   ⇒ 不进此分支，动画不被打断；首次冷启动 hasConnectedMedia=false 同样不进。
            //   首次无歌隐藏由 initialAnchor=dismissedAnchor 保证（无需在此 dismiss）。
            playerSheetState.collapseSoft()
        }
    }

    LaunchedEffect(
        playbackState.currentIndex,
        playbackState.queue.map { it.mediaId },
        MeloXSettingsRuntime.automaticLyricSelectionEnabled,
    ) {
        if (playbackState.hasMedia) {
            MeloXProviderLyricsLoader.preloadQueue(context, playbackState, count = 2)
        }
    }

    LaunchedEffect(neteaseSession.cookie, playbackConnectionEnabled, selectedSourceId) {
        if (selectedSourceId.builtIn == MusicSource.Netease && playbackConnectionEnabled && neteaseSession.isLoggedIn) {
            neteaseSession.refreshProfile()
        }
    }

    LaunchedEffect(
        selectedSourceId,
        neteaseSession.cookie,
        onboardingPage,
        MeloXSettingsRuntime.startsHeartModeOnLaunch,
        playbackState.hasMedia,
        playbackState.controllerReady,
        playbackConnectionEnabled,
    ) {
        // 等控制器同步完恢复的曲目，再决定是否自动开启心动模式。
        if (!playbackConnectionEnabled || !playbackState.controllerReady ||
            selectedSourceId.builtIn != MusicSource.Netease || heartModeLaunchAttempted ||
            onboardingPage >= 0 || playbackState.hasMedia ||
            !MeloXSettingsRuntime.startsHeartModeOnLaunch || !neteaseSession.isLoggedIn
        ) return@LaunchedEffect
        heartModeLaunchAttempted = true
        if (neteaseSession.profile == null) neteaseSession.refreshProfile(force = true)
        val userId = neteaseSession.profile?.userId ?: return@LaunchedEffect
        val client = NeteaseLibraryClient(cookieProvider = { NeteaseSessionStore.readCookie(context) }, context = context.applicationContext)
        val songs = runCatching {
            val snapshot = client.snapshot(userId)
            val seed = snapshot.likedSongs.randomOrNull() ?: error("收藏歌曲为空")
            val playlistId = snapshot.likedPlaylistId ?: error("没有找到“我喜欢的音乐”歌单")
            client.intelligenceModeSongs(seed.id, playlistId)
        }.getOrNull().orEmpty()
        // 等待推荐结果期间，用户可能已经开始播放，避免覆盖刚建立的队列。
        if (MusicProviderSelectionStore.selectedSourceId(context).builtIn == MusicSource.Netease &&
            playbackState.controllerReady && !playbackState.hasMedia && songs.isNotEmpty()) {
            PlaybackCommands.playAll(context, songs, heartMode = true)
        }
    }

    var previousSelectedTab by rememberSaveable { mutableStateOf(selectedTab) }
    LaunchedEffect(selectedTab) {
        if (previousSelectedTab != selectedTab) {
            tabBarMinimized = false
            scrollAccumulator = 0f
        }
        previousSelectedTab = selectedTab
        if (selectedTab != AppTab.Library) libraryModalVisible = false
        if (MeloXSettingsRuntime.rememberLastTab) {
            MeloXSettingsPreferences.setString(context, "general_last_tab", selectedTab.name)
        }
    }

    val visibleRootTabs = (if (selectedSourceId.builtIn == MusicSource.Bilibili) {
        listOf(AppTab.Library, AppTab.Settings)
    } else MeloXSettingsRuntime.tabOrder.mapNotNull { runCatching { AppTab.valueOf(it) }.getOrNull() })
        .filter {
            when (it) {
                AppTab.Home -> MeloXSettingsRuntime.homeTabEnabled
                AppTab.Explore -> MeloXSettingsRuntime.exploreTabEnabled
                AppTab.Library -> MeloXSettingsRuntime.libraryTabEnabled
                AppTab.Podcasts -> selectedSourceId.builtIn != null && MeloXSettingsRuntime.podcastsEnabled && MeloXSettingsRuntime.podcastsTabPlacement
                AppTab.Downloads -> MeloXSettingsRuntime.downloadsEnabled && MeloXSettingsRuntime.downloadsTabPlacement
                AppTab.Cloud -> selectedSourceId.builtIn != null && MeloXSettingsRuntime.cloudMusicEnabled && MeloXSettingsRuntime.cloudTabPlacement
                AppTab.Settings -> true
                AppTab.Search -> false
            }
        }.let { if (AppTab.Settings in it) it else it + AppTab.Settings }
    val backTab = rootBackTab(visibleRootTabs)
    LaunchedEffect(visibleRootTabs, selectedTab) {
        if (selectedTab !in visibleRootTabs && selectedTab != AppTab.Search) {
            selectedTab = visibleRootTabs.first()
        }
    }
    val pendingSearchRequest = MeloXSearchLaunchBus.request
    LaunchedEffect(pendingSearchRequest) {
        if (pendingSearchRequest != null && selectedTab != AppTab.Search) {
            detailPaneState.clearPages()
            selectedTab = AppTab.Search
        }
    }

    val activity = touchHost ?: androidx.activity.compose.LocalActivity.current as? com.lladlam.melox.MainActivity
    DisposableEffect(activity, playerSheetLayers, sheetInsetView) {
        val handler = com.lladlam.melox.ui.player.sheet.OpeningTouch(playerSheetLayers, sheetInsetView)
        activity?.openingTouch = handler
        onDispose {
            if (activity?.openingTouch === handler) activity.openingTouch = null
            handler.cancel()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            // ★ 2026-10-26（打开动画性能 B 方案）：覆盖判据把「外壳 bounds 空间」直接当成
            //   窗口空间来用（`sharedBounds` 的 bounds 是相对本布局根的）。这只有在根
            //   **贴窗口原点**时才成立 —— edge-to-edge 全屏下就是，但分屏 / 画中画 /
            //   刘海补偿一旦让根产生偏移，两套坐标就错位 ⇒ 判据可能多算一截覆盖。
            //   ⇒ 每个布局周期实测一次；不是 (0,0) 就把整条闸门关掉（宁可不省，不许露馅）。
            .onGloballyPositioned { coords ->
                val origin = coords.positionInWindow()
                chromeOcclusion.originVerified = origin.x == 0f && origin.y == 0f
            },
    ) {
      // This is intentionally a small, stable source layer. It gives every
      // page control the same optical backdrop without recording the control
      // into the layer it samples.
      Box(
          modifier = Modifier
              .fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .layerBackdrop(pageBackdrop),
      )
      CompositionLocalProvider(
        *buildList {
          add(LocalMeloXBackdrop provides pageBackdrop)
          // port/glasmio：整棵 App 内容树（页面内容 + 底部 chrome）共用同一份 Glasmio
          //   录制背板 ⇒ 资料库分段条这类「页面内控件」也能直接拿到，不必各自重建录制节点。
          add(LocalGlasmioBackdrop provides glasmioChromeBackdrop)
          // 上游 b6ecc874：播放状态下发给整棵页面树（迷你栏 / 卡片高亮读它）。
          add(com.lladlam.melox.ui.player.LocalMeloXPlaybackState provides playbackState)
        }.toTypedArray(),
      ) {
        CompositionLocalProvider(LocalMeloXBackdrop provides playerControlBackdrop) {
            MeloXAudioOutputDialog(
                visible = playbackState.showOutputPicker,
                onDismiss = { playbackState.showOutputPicker = false },
                state = playbackState,
            )
        }
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            val sharedScope = this
            // 🔴🔴🔴 2026-11-27 **重构：单一状态源** —— `fullPlayerVisible` 改由 sheet 派生
            //   （此前 = `playerTransitionState.currentState || targetState`，第二状态源的
            //   离散布尔）。sheet 是唯一开合状态源，这里与 meilox `MainActivity.kt:910`
            //   `derivedStateOf { isContentVisible }` 同口径。
            // 🔴🔴 2026-12-06 R26：`isContentVisible` 内部读**逐帧** `Animatable value`
            //   （`isExpanded`/`isTransitioning` 都是裸 getter）。在组合期裸读它，Compose 的
            //   失效判据是「这个 scope 读过这个 state」，**不是「结果值变了」** ⇒ 开合动画
            //   每帧 `value` 变 ⇒ 本 scope（= SharedTransitionLayout 内容 lambda，1144→2240+
            //   包住整个应用 UI）逐帧失效 ⇒ 里面所有调用点每帧重新求值 ⇒ `content` 槽的
            //   lambda 每次都是新实例（参数不稳定）⇒ SharedHost（3096 行）不跳过、逐帧重组。
            //   这就是 `anim` 7~11ms vs meilox 1.1ms 的主成本来源。
            //   meilox `MainActivity.kt:954` 同位置本来就是
            //     `derivedStateOf { playerBottomSheetState.isContentVisible }`
            //   （上面注释一直写着"同口径"，但实现漏了这层）。derived 只在**布尔翻转**时
            //   向下游通知：开合期间 `isContentVisible` 恒 true ⇒ 结果不翻转 ⇒ 0 次重组。
            val closingInput = remember(playerSheetLayers) { PlayerClosingInput() }
            val passPlayerInput by remember(playerSheetLayers) {
                derivedStateOf {
                    closingInput.active(playerSheetState.passesClosingInput(playerSheetLayers.isTransitioningStrict))
                }
            }
            val fullPlayerVisible by remember(playerSheetState, playbackState) {
                derivedStateOf {
                    playbackState.hasMedia && playerSheetState.isContentVisible
                }
            }
            // 🔴 2026-12-06 R26：`isCollapsed` 同样是裸 getter（`relocating || value == collapsedBound
            //   && !isDragging && targetAnchor == collapsedAnchor`）⇒ 组合期读它会订阅逐帧 `value`。
            //   下面 `onHorizontalSwipe` 的 `if (isCollapsed) null else {…}` 就在参数列表里求值，
            //   属于本 scope ⇒ 又是一条逐帧失效链。包 derived 后只在「收起 ⇄ 非收起」翻转时通知；
            //   手势 lambda 一并 remember，保证翻转时下游参数也是稳定实例。
            val sheetCollapsedForSwipe by remember(playerSheetState) {
                derivedStateOf { playerSheetState.isCollapsed }
            }
            val stableHorizontalSwipe:
                (com.lladlam.melox.ui.player.sheet.HorizontalSwipeDirection) -> Unit =
                remember(playbackState) {
                    { dir ->
                        when (dir) {
                            com.lladlam.melox.ui.player.sheet.HorizontalSwipeDirection.Left ->
                                playbackState.next()
                            com.lladlam.melox.ui.player.sheet.HorizontalSwipeDirection.Right ->
                                playbackState.previous()
                        }
                    }
                }
            // 🔴🔴 2026-11-21（迷你栏收缩曲线对标 meilox）：三通道 chromeMotion **上提到
            //   SharedTransitionLayout 层**创建（原插在下方 miniPlayer slot 内，chrome 层拿不到）。
            //   · 目的：`MeloXGlasmioOfficialChrome` 迷你栏落位（`-miniLift`）要改吃
            //     `verticalProgress`（两段弹簧：中间 ζ=.72/.36 → 50ms 延迟 → 终态 ζ=.76/.42），
            //     替代原来的底栏同源单弹簧 `continuousCompact`（ζ=.8/response=.3）。
            //     落位曲线与底栏脱钩 = meilox 手感的根源差异（详见 chrome 层 L693 处注释）。
            //   · 依赖（`tabBarMinimized`/`sheetHostMounted`）都在本作用域，key 不变；
            //     miniPlayer lambda 与 `MeloXBottomChrome` 参数共用这一份实例。
            //   · 口径对应 meilox MainActivity L835-839：
            //     compact = navigationScroll.compactTarget（fork = tabBarMinimized），
            //     playerVisible = sheet.isContentVisible（fork = sheetHostMounted），
            //     centerTravel = MiniPlayerInlineVerticalTravel = 62dp/2 + 8dp + 48dp/2 = **63dp**
            //     （Glasmio NavigationBarSurfaceHeight=62 / CompactBottomControlSize=48 实测）。
            //     （centerTravel 决定短行程特判阈值 `|Δv| × travel ≤ 15px`：写小会让该走
            //     两段弹簧的情况误走单弹簧 ⇒ 收缩一下子到位、没有 meilox 的错落感。）
            // 🔴 2026-11-25：改用 meilox 同源的 `MiniPlayerChromeMotion`
            //   （fork 版 `MeloXMiniPlayerChromeMotion` 是它的逐字拷贝，现已删除）。
            // 🔴🔴🔴 2026-11-26 23:0x（**打开动画对齐 meilox**：改回 sheet 重载）
            //   之前这里用的是 `playerVisible = sheetHostMounted` 那个重载，两者语义**不同**：
            //     · meilox `MainActivity.kt:854-858`
            //         `rememberMiniPlayerChromeMotion(compact = shouldCompactMiniPlayer,
            //                                         sheet = playerBottomSheetState, …)`
            //       内部 `playerVisible = sheet.isContentVisible`
            //       而 `isContentVisible = isExpanded || isTransitioning`
            //       ⇒ **转场第一帧就为 true**，于是 `update()` 立即走
            //         `snapTo(target)` 分支（三通道瞬到目标，迷你栏当场交位）。
            //     · 本项目 `sheetHostMounted` 是 `DisposableEffect` 的 mount/unmount
            //       ⇒ 转场**早期仍是 false**，`update()` 走**动画分支**，
            //         迷你栏在打开过程中还在慢慢变形 ⇒ 打开动画不对。
            //   ⇒ 改回传 `sheet`，与 meilox 同源、同语义。
            val miniChromeMotion = rememberMiniPlayerChromeMotion(
                compact = tabBarMinimized,
                sheet = playerSheetState,
                centerTravel = 63.dp,
            )
            // 🔴🔴🔴 2026-11-27（移植 meilox 动画细节：**5% 跟手缩放提示**）
            //   meilox `MainActivity.kt:874-887` 给迷你栏提供 `MiniPlayerChromeHint`，
            //   而 `MiniPlayer.kt:128-134` 把它接到 `glasmioNavigationScrollHint`：
            //     `scale = 1f − 0.05f × progress`
            //   ⚠ 关键细节（我此前理解错）：这 5% **不是持续缩放**，而是**拖拽中间态**的提示。
            //     底栏的同一套逻辑在 `MeloXGlasmioOfficialChrome.kt:624-631`：
            //       `interior = target > .001f && target < .999f`
            //       `hintProgress = animateFloatAsState(if (interior) target else 0f, spring)`
            //     ⇒ 落定（target 到 0 或 1）后 hint 弹簧回 0、缩放回 1.0。
            //     所以静止的收缩态迷你栏**是原尺寸**，只有滑动过程中才缩 5%。
            // 🔴🔴🔴 2026-12-09（对齐 meilox）：进度源改为**与底栏同一个** `sharedScrollHint`
            //   （= rememberGlasmioScrollHint(compactAnimationState, isTrackingScrollState) 的返回值，
    //   已含 ζ=.8 / response 三档 .1/.3/.5 的弹簧）。此前这里另套 animateFloatAsState
            //   （只有两档 .1/.3、且 source 是裸 tabBarCompactProgressState）⇒ 两栏曲线不同步。
            //   meilox 两栏都吃 navigationScroll.scrollHintProgress，形态完全同源。
            // pivot 取迷你栏自身中心（高 48dp ⇒ 24dp）。meilox 的 `pivotFromTop` 表达式
            // 最终也是把 transform origin 落在迷你栏垂直中心，故等价。
            val miniPlayerChromeHint = remember(sharedScrollHint) {
                com.lladlam.melox.ui.player.sheet.MiniPlayerChromeHint(
                    sharedScrollHint,
                ) { 24.dp }
            }
            // 🔴 2026-11-25 阶段2b/2c：meilox 视觉层的**数据适配器**。
            //   meilox 的 `PlayerConnection` 深绑它自己的 MusicService（不可搬），
            //   这里用 melox 的 `MeloXPlaybackUiState` 实现 meilox UI 只需要的成员。
            val meiloxPlayerConnection =
                com.lladlam.melox.ui.player.meilox.rememberMeiloxPlayerConnection(playbackState)
            // ★ 2026-10-26 功耗：把「播放页/输出面板是否可见」写回 state，只用于给系统音量
            //   轮询选周期（60ms / 500ms）。这里是**唯一**写者。
            //   · 用 `LaunchedEffect` 而不是 `SideEffect`：两个 key 都是**离散布尔**，
            //     key 变化才写一次；`SideEffect` 每趟重组都会跑（本页重组很频繁）。
            //   · ⛔ 不读 `fraction`（根作用域读逐帧量会全树重组）。
            LaunchedEffect(fullPlayerVisible, playbackState.showOutputPicker) {
                playbackState.playerVisible =
                    fullPlayerVisible || playbackState.showOutputPicker
            }
            // ★ 2026-10-26（打开动画性能 B 方案）：**兜底复位**。
            //   判据的主要驱动是上面兄弟 Box 的 `drawBehind`（转场期每帧调 `evaluate()`）。
            //   若某次转场里最后几帧没跑到（比如这一帧整体没有被绘制：熄屏 / 后台 / 被上层
            //   对话框完全遮挡），`occluded` 可能残留 true ⇒ 底栏玻璃永久停在"不透明实心"档，
            //   那就是事故。
            //   ⇒ 播放页**真的不可见**时无条件复位。时机安全：`fullPlayerVisible` 要等
            //     `currentState` 与 `targetState` 都离开 Visible 才为 false —— 也就是外壳
            //     已经整块消失之后，此刻底栏本来就该恢复玻璃。
            LaunchedEffect(fullPlayerVisible) {
                if (!fullPlayerVisible) {
                    chromeOcclusion.reset()
                    // ★ 2026-12-13（适配上游 0.8.0）：外壳已不可见但 sheet 仍停在展开锚点 ⇒
                    //   value 有残值，页面会按「半开」绘制。硬对齐到 dismissed。
                    //   ⚠ 上游这里调 `playerTransitionState.snapTo(false)`（SeekableTransitionState），
                    //     fork 的 `GlasmioBottomSheetState.snapTo()` 收 Dp，且有过「无条件 snap
                    //     把正在打开的播放页拉回收起」的事故（2026-11-23）⇒ 必须带状态判据。
                    if (playerSheetState.targetAnchor == com.lladlam.melox.ui.player.sheet.expandedAnchor &&
                        !playerSheetState.isDragging
                    ) {
                        runCatching { playerSheetState.snapTo(playerSheetState.dismissedBound) }
                    }
                    return@LaunchedEffect
                }
                // ★ 看门狗（语义同上游）：状态说「播放页可见」，但 1.5s 内 progress 一直贴 0
                //   ⇒ 外壳实际是空的、后面页面却已退让 ⇒ 只剩底栏 + mini 播放器。
                //   ⚠ 加 `isDragging` 跳过：用户手在屏幕上时绝不动手（上游没有这层保护）。
                val startedAt = android.os.SystemClock.uptimeMillis()
                while (true) {
                    kotlinx.coroutines.delay(250)
                    if (!fullPlayerVisible || playerSheetState.isDismissed) return@LaunchedEffect
                    if (playerSheetState.isDragging || playerSheetState.progress > 0.02f) return@LaunchedEffect
                    if (android.os.SystemClock.uptimeMillis() - startedAt >= 1_500L) {
                        android.util.Log.w(
                            "MeloXPlayer",
                            "player shell visible but progress stuck at 0; snapping closed",
                        )
                        runCatching { playerSheetState.snapTo(playerSheetState.dismissedBound) }
                        return@LaunchedEffect
                    }
                }
            }

            // ── 下沉进度（2026-09-29 改用 iOS 曲线，外壳与背景同拍）──────────────
            //   打开 / 拖拽跟手 / 关闭：**全部吃同一条 master 时间线**
            //   （`meloXPlayerRecedeSpec`：打开 = iOS present 曲线，关闭 = iOS 回弹曲线
            //   easeOutBack）。⇒ 播放器外壳 morph 与后方页面下沉**严格同拍**，关闭过冲
            //   （进度短暂为负、页面缩放 >1 被屏裁掉）也由同一条 spec 自然给出，不再用
            //   单独弹簧（那会让外壳与背景在关闭方向不同步）。
            //   ⚠ 这里**不能 coerce 到 [0,1]**：关闭过冲时 f 略小于 0（见
            //     `recedeMasterFraction`），裁掉即可，正是「页面往边缘扩的过冲回弹」。
            // 🔬 2026-12-08 R107/R111：背景页「缩小 + 下沉」总开关。
            //   **默认关**，用户可在设置页「转场时背景缩小下沉」打开（`recedeEnabled`，
            //   读 Compose state ⇒ 切换后立即重组生效，不需要重启）。
            //   ⚠ 关掉必须把整条链一起停，只把 f 恒置 0 是「看不见但成本照付」：
            //     ① 页面 `graphicsLayer`（每帧缩放/位移/圆角/clip + shape 缓存）——整块不挂；
            //     ② 底部 chrome 的 `meloXChromeRecedeLayer`（每帧让整棵 chrome 子树重绘）——不挂；
            //     ③ 背板录制节点的 `playerOpenProgressState` 读取（每帧整屏重录，18.25MB/帧）——不读；
            //     ④ 下沉压暗 scrim（每帧整屏混合）——不挂；
            //     ⑤ 外层黑色舞台（每帧整屏填充）——改为只铺一次主题背景色。
            val recedeDisabled = !MeloXSettingsRuntime.recedeEnabled
            val recedeFraction: () -> Float = {
                // ⚠ 与 rebuild 逐字一致：reduceMotion ? 0 : recedeMasterFraction()
                if (recedeDisabled || MeloXSettingsRuntime.reduceMotion) {
                    0f
                } else if (playerSheetState.isDismissed) {
                    // ★ 2026-12-13（适配上游 0.8.0）：外壳已经彻底关闭（value 贴底 且
                    //   目标锚点也是 dismissed）时，页面的下沉量必须是 0。
                    //   否则一旦 `visualFraction` 还留着关闭末端的残值，页面就停在
                    //   「缩小 + 变暗」的中间态 —— 真机上就是「只剩底栏 + mini 播放器，
                    //   内容整片黑」。该分支只在转场彻底结束后生效，不影响开合动画的任何一帧。
                    //   ⚠ 与 `recedeDisabled` 分开判：那个是用户开关，这个是状态兜底。
                    0f
                } else {
                    recedeMasterFraction()
                }
            }
            // ⚠ 退让层的圆角**必须走实例缓存**，不能每帧 `MeloSmoothCornerShape(...)`：
            //   `graphicsLayer` 的 lambda **每帧执行**，而该 Shape 没实现 `equals`
            //   ⇒ 每帧喂进去的都是"新"形状 ⇒ `RenderNode.setOutline` 按引用判等必然标脏
            //   ⇒ 这一层全屏的路径裁剪每帧重建重栅格化（`MeloXPageTransitions` 里
            //   `MeloXSlideShapeCache` 的注释给的是同一套论证，这里只是把它补到
            //   当时没覆盖到的调用点上）。本处是 **sx ≠ sy** 的分轴缩放 ⇒ 用 `ofXY`。
            val recedeShapeCache = remember { MeloXSlideShapeCache() }

            // 横屏播放器默认沉浸：隐藏状态栏 + 底部导航小白条（systemBars）；
            // 竖屏只藏顶栏（statusBars），且仍走「沉浸式播放」设置开关，底栏保持可见。
            val playerWindow = rememberMeloXWindowInfo()
            MeloXImmersivePlaybackEffect(
                enabled = fullPlayerVisible &&
                    (MeloXSettingsRuntime.immersivePlaybackEnabled || playerWindow.isLandscape),
                type = if (playerWindow.isLandscape) {
                    WindowInsetsCompat.Type.systemBars()
                } else {
                    WindowInsetsCompat.Type.statusBars()
                },
            )

            // ── 后页面下沉（Apple Music 口径，2026-09-28 三次定档）──────────────
            //   ① 下沉舞台：页面缩小后露出的外圈**必须是黑色**（用户报障：「我要的是下沉
            //      的背景页外面是黑色而不是白色」）。浅色主题下铺 `colorScheme.background`
            //      （白）会让整块下沉根本读不出来 —— 白页缩在白底上等于没动。
            //      做法：先铺主题背景色（静止时零观感变化），再按下沉进度把黑压上去，
            //      且**快速到位**（smoothStep t:0→0.35 就全黑）—— 空隙刚开始露出来时
            //      它就已经是黑的了，不会看到「灰→黑」的过渡灰边。
            //   ② 页面向中心缩小 + 下沉，四角浮出与播放器**同一条曲线**的系统圆角，
            //      再压暗一档。全部只走 draw 期（drawBehind / graphicsLayer），
            //      每帧只重绘、不重组、不重排。
            //   ⚠ 只缩页面层，不缩底部 chrome —— chrome 里挂着 MiniPlayer 的
            //     sharedBounds 源，祖先缩放会把 morph 几何带歪。
            val recedeBackdropColor = MaterialTheme.colorScheme.background
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        if (recedeDisabled) {
                            // 无下沉 ⇒ 页面恒满屏、外圈永远不可见。只铺一次主题背景色
                            // （防切 tab 的淡入淡出透黑），不读任何进度 ⇒ 转场期本节点不失效。
                            drawRect(recedeBackdropColor)
                            return@drawBehind
                        }
                        val t = recedeFraction()
                        // ⚠ **页面外侧全程纯黑**（用户报障：「背景页最靠近屏幕时，边缘会变白，
                        //   正确应该是背景页外面全程是黑的」）。
                        //   之前是 `lerp(背景色, 黑, smoothStep(t, 0, 0.35))` —— 前 35% 其实是
                        //   「半黑的浅色」，而页面刚离开满屏那一刻露出的缝正是这一段 ⇒ 发白。
                        //   现在只在**完全没有下沉**时铺主题背景色（此刻页面满屏、舞台不可见，
                        //   免得切换 tab 时 AnimatedContent 的淡入淡出透出黑底），
                        //   一旦 t>0 立刻切纯黑。
                        // ★ 2026-10-24 修「转屏时下半区漏出首页」：只要**全屏播放页可见**
                        //   （打开 / 转屏 / 塌缩全程，`fullPlayerVisible`），退让层外圈强制纯黑，
                        //   不再依赖 recede 进度是否恰好到位。转屏瞬间 recede 进度可能有 1 帧抖动，
                        //   或退让页与播放页的 `BoxWithConstraints` 约束存在 1 帧错位，会让本该是
                        //   黑的外圈短暂露出首页内容。把判据从「recede 进度」扩到「播放页可见」，
                        //   从根上堵死透出首页的路径。无播放页时（`!fullPlayerVisible`）仍走原逻辑
                        //   （铺主题背景色，避免切 tab 透出黑底）。
                        drawRect(if (t <= 0.0005f && !fullPlayerVisible) recedeBackdropColor else Color.Black)
                        // ⚠ 覆盖判据**不在这里求值**（2026-10-26 第二次实测）：本条绘制链的
                        //   失效时机与 bounds 动画不同源 —— 真机实测整段转场它只跑了 2 次
                        //   （于是闸门既不提前、收起方向也从不翻回 false）。
                        //   现在由 `MeloXShellGeom.record()` 每帧回调驱动，见
                        //   `chromeOcclusion` 上方 `DisposableEffect` 的说明。
                    },
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (libraryModalVisible && selectedTab == AppTab.Library && !fullPlayerVisible) 15f else 0f)
                    // ══ 底栏玻璃背板的**录制点**（2026-09-30 六次修，本轮定档）══════════════
                    //   `bottomChromeBackdrop` 只给底栏胶囊 / 迷你栏 / 搜索键 / 水珠采样。
                    //   录制节点（`Modifier.layerBackdrop`）就是**这个 Box**，
                    //   且**必须**挂在 recede `graphicsLayer` **之前**（= 外层）。
                    //
                    //   ── 唯一不变式（记住这一条就够）─────────────────────────────────
                    //   录制内容所在的**空间** 必须 = 采样映射所在的**空间**。
                    //   采样映射由 `LayerBackdrop.drawBackdrop` 给出（反编译 2.0.0）：
                    //     `p = layerCoordinates.localPositionOf(drawingCoords, Zero)`
                    //     → `translate(-p.x, -p.y)` → `drawLayer(graphicsLayer)`
                    //   也就是「把录制节点的本地原点摆回它在屏幕上的物理位置」。
                    //   而 `recordLayer(...)` 录进去的，是 `drawContent()` 在该节点
                    //   **本地空间**里的绘制结果。
                    //   ⇒ 只有让录制点坐在所有变换的**外面**，本地空间才等于屏幕空间，
                    //     「录到的内容」与「采样查表的位置」才指向同一张图。
                    //
                    //   ── 挂在里面（旧做法：挂在 Scaffold 上）为什么会**渲染内容跳变** ──
                    //   `graphicsLayer` 的缩放/圆角/裁切只作用在**它自己的 RenderNode** 上，
                    //   节点本地空间的绘制结果**不含**这个变换：
                    //     · 录制内容 = **未缩放**的页面；
                    //     · 而 `p` 一旦沿路穿过 recede 层，描述的就是**屏幕上**的位置。
                    //   ⇒ 玻璃显示的永远是「未缩放页面」的一个切片，与它背后真实（缩放过的）
                    //     画面错开，错位量 ∝ 当前 recede 进度（底栏离屏幕中心 ~1400px，
                    //     f=1 时纵向差 50~70px、横向在屏幕左右缘可达 80px）。
                    //   ⇒ 而**录制何时刷新**只取决于该 draw 节点是否失效 ⇒ 与进度无关。
                    //     每次刷新都会把玻璃内容从「上一次刷新的错位切片」切成「这一次的」，
                    //     于是表现为**内容整体跳变**（用户报障线：「不是颜色问题…是渲染的内容跳变」）。
                    //   真机 60fps 逐帧取证（`fix1.mp4`，3 次开合循环）× 观感一致：
                    //     · 跳变只发生在**有结构的区域** —— 底栏下缘 y≈2940~3066、
                    //       横向 x89~518 与 x1168~1327（首页胶囊 / 搜索键，背后压着页面大字），
                    //       而 x519~1167（平滑区）与胶囊上半**逐像素为 0**；
                    //     · 同一帧内**几何完全没动**（平移搜索 best dx=dy=0）、
                    //       红/白前景峰值不变、平滑区亮度不变
                    //     ⇒ 铁证：不是底栏自身的材质/高光/几何在动（那样四个 tab 会一起动），
                    //       而是**玻璃采样到的背板内容**在动。
                    //     · 时刻：关闭动画结束（f481）后 ~5 帧（f486，t≈8.11s）——
                    //       即 `fullPlayerVisible` 翻转引发全量重绘、录制终于刷新那一帧。
                    //   ⇒ 与用户现场口径一致：「信息在底栏的上下边缘会出现跳变渲染，
                    //     在底栏的中间就没事」—— 中间背后是平滑区，错位看不出来。
                    //
                    //   ── 修法 ──────────────────────────────────────────────────────────
                    //   把录制点搬到 recede `graphicsLayer` **外面**（本 Box）。
                    //   此时 `p` 的计算路径上**不再有任何变换层**（recede 层在录制点内侧，
                    //   与玻璃是兄弟子树）⇒ 采样空间 ≡ 屏幕空间 ≡ 录制空间。
                    //   ⇒ 录制内容 = 屏幕上**真实看到的合成画面**，玻璃在任何进度、任何刷新
                    //     时机采到的都与背后画面逐帧一致 —— **内容跳变在结构上不可能发生**
                    //     （刷新从"事件"退化成"无观感差异的幂等操作"）。
                    //   附带修好三个老毛病：
                    //     ① 底栏 chrome 在**这个 Box 之外**（depth 与 recede Box 平级）
                    //        ⇒ 录制内容**不再包含玻璃自己**，去掉「玻璃采样含自身」的自反馈；
                    //     ② 页面压暗 scrim 在**这个 Box 之内** ⇒ 玻璃能正确显示转场中
                    //        压暗过的页面（以前录不到，玻璃偏亮）；
                    //     ③ 同一个 backdrop **只此一处**录制点（Scaffold 上那份已删）——
                    //        `LayerBackdropNode.onGloballyPositioned` 是**无条件覆盖**
                    //        `layerCoordinates`，挂两处 = 竞态。
                    //   ⚠ `drawBehind { recedeFraction() }` 在最外层：转场期间进度每帧变
                    //     ⇒ 这条 draw 链每帧失效 ⇒ 外层重跑 ⇒ 每帧重新 `recordLayer`
                    //     （静止时进度不变 ⇒ 不失效 ⇒ 零额外开销）。
                    //   ⚠ 透明边：f 较大时缩放后的页面盖不满屏（左右各 ~62px 空隙），
                    //     那一段录成透明 —— 但此时底栏已被不透明的全屏播放器完全盖住，
                    //     且 f 越小空隙越小，故无可见回归。
                    //   ★★ 2026-10-26（打开动画性能 B 方案）：在「外壳已经把底部 chrome
                    //     整块不透明盖住」期间**停止逐帧强制重录**。
                    //     · 判据 `occluded` 是**离散 State**（只在穿越时翻转）⇒ 覆盖期本块
                    //       不再读到会变的量 ⇒ 不再失效 ⇒ 录制**冻结**。
                    //       此时录制的内容（页面 + 压暗）被外壳整块压住，一个像素都看不见，
                    //       但每帧仍要付一次整屏离屏重绘 + 18.25MB 纹理上传（真机实测口径）。
                    //     · 未覆盖时照旧读 `recedeFraction()` ⇒ 保持原来的每帧重录，
                    //       玻璃显示的就是当帧真画面，观感一字不变。
                    //     · ⚠ 两条必须一起停（见 `LocalMeloXBackdrop provides` 的门控）：
                    //       只冻结录制而底栏玻璃还在采样，会看到**陈旧内容**；
                    //       只停玻璃而录制还在重录，则白付一次整屏 recordLayer。
                    //     · ⚠ 解冻不靠轮询：`occluded` 翻转 ⇒ 本块失效一次 ⇒ 当帧就读到新值
                    //       走另一条分支（draw 期读 State 会注册快照观察）。反向（退出播放页）
                    //       由上面兄弟 Box 的 `drawBehind` 里每帧驱动的 `evaluate()` 保证
                    //       —— 那里读 `recedeFraction()`，转场期每帧都跑。
                    .drawBehind {
                        if (recedeDisabled) {
                            // 无下沉 ⇒ 背板内容在转场期恒定，**不再逐帧重录**（原 18.25MB/帧）。
                            // 只留 `occluded` 这个离散 State 作为「盖住 / 揭开」的失效源。
                            @Suppress("UNUSED_EXPRESSION")
                            chromeOcclusion.occluded.value
                            return@drawBehind
                        }
                        // 🔴 2026-12-08 R95：给背板录制**两个确定性刷新源**（旧实现读
                        //   `recedeFraction()` 的普通 Float，一次时序错位就会把缩小 1% 的
                        //   画面冻结进纹理）。
                        //   ① 绘制期读 State ⇒ f 每帧变都失效；落定 f=0 那一次必然重录。
                        //   ② `settleTick`（到达终点矩形时 +1，稳态不增）⇒ 兜底必再录一帧。
                        @Suppress("UNUSED_EXPRESSION")
                        MeloXShellGeom.settleTick
                        if (!chromeOcclusion.occluded.value) {
                            meloXRecedeFractionOf(playerOpenProgressState.value)
                        }
                    }
                    // ══ glasmio 路径的亮度采样录制（2026-11-15 恢复变色）══════════════
                    //   旧引擎在导航胶囊的 `onDrawBackdrop` 里录亮度层；glasmio 材质不经过
                    //   那条路径 ⇒ 换 glasmio 后 `luminanceLayer` 恒空、变色永不触发。
                    //   这里在**录制节点（recede 外层）**补一份：画完本节点内容后，把
                    //   drawContent 的结果**顺手**录进 96px 缩略层（复用 recordLuminanceSource，
                    //   CPU 只多一条 record 指令、GPU 多一个 96px 小 layer —— 与旧引擎同量级）。
                    //   ⚠ 内容与 glasmioChromeBackdrop 同源（都是本节点背后内容）、不含玻璃自己。
                    .drawWithContent {
                        drawContent()
                        // 🔴🔴 2026-11-15 卡顿修复：原实现每帧把**整页**再画一遍录进缩略层
                        //   （上滑收缩动画期每帧双画整屏 ⇒ 用户实测卡顿）。
                        //   ⇒ ① 只录**底栏区域窄带**（clip 掉上部，光栅化只处理带内像素）；
                        //     ② **节流**：距上次录制 < 100ms 就跳过（与采样周期 120ms 对齐）。
                        val nowMs = android.os.SystemClock.uptimeMillis()
                        val lastMs = lastLuminanceRecordMs.get()
                        if (nowMs - lastMs >= 100L && lastLuminanceRecordMs.compareAndSet(lastMs, nowMs)) {
                            val contentScope = this
                            bottomBarLuminanceLayer.recordLuminanceSource(
                                contentScope, layoutDirection, size,
                            ) {
                                // 缩略层坐标：底栏区域 ≈ 底部 40%（底栏 48dp + 上缘余量）
                                val bandTop = this.size.height * 0.55f
                                clipRect(top = bandTop, bottom = this.size.height) {
                                    contentScope.drawContent()
                                }
                            }
                        }
                    }
                    .layerBackdrop(bottomChromeBackdrop)
                    // port/glasmio：同一节点再给 Glasmio 录一份。
                    //   trackBackdropPosition 是官方 GlasmioNavigationScaffold 的配套项，
                    //   把录制节点的窗口坐标同步给背板，采样时才能取到正确的内容区域。
                    // ✅ 2026-12-08 R88：R87 曾把这两行移到 `.graphicsLayer{recede}` 之后
                    //   （meilox `MainActivity.kt:1300-1302` 同序），真机实测**无效**——
                    //   按压过迷你栏之后，玻璃内白带相对玻璃外仍偏 -16px（改前改后同值）。
                    //   ⇒ 已撤回原样。根因不在录制层级，而在 glasmio 的采样缓存：
                    //     `DrawBackdropModifier.sourceSignature()` 只描述几何，不含
                    //     `graphicsLayer` 的按压缩放 ⇒ 缩放变化不会让采样来源失效。
                    .then(
                        Modifier
                            .glasmioLayerBackdrop(glasmioChromeBackdrop)
                            .glasmioTrackBackdropPosition(glasmioChromeBackdrop)
                    )
                    .then(
                        // 🔬 2026-12-08 R107：关掉下沉时整块不挂载 —— 不留 RenderNode、
                        //   不留每帧 lambda、不留 shape/clip 的逐帧重算。
                        if (recedeDisabled) {
                            Modifier
                        } else {
                            Modifier.graphicsLayer {
                                // 🔴 2026-12-08 R90：**先订阅一个真正的 Compose 状态**。
                                //   原因：`recedeFraction()` 里读的 `MeloXShellGeom.visualFraction`
                                //   是普通变量（不是 `mutableStateOf`）⇒ 读它**不会订阅**，
                                //   于是 `f` 变化不会让本层失效。页面静止时这个 lambda 就再也
                                //   不执行 ⇒ 上面那个「写回恒等」也永远跑不到。
                                //   外壳落定时 `occluded` 必然翻转一次（盖住 → 揭开），
                                //   用它当触发器，保证本层在 `f` 归零后**至少再执行一次**。
                                @Suppress("UNUSED_EXPRESSION")
                                chromeOcclusion.occluded.value
                                // 🔴 2026-12-08 R95：**绘制期读 State**（不是 `recedeFraction()` 里
                                //   那个组合期捕获的普通 Float）—— 只有读 State 才会建立订阅，
                                //   f 归零才必然让本图层再更新一次、把恒等写回跑出去。
                                val f = meloXRecedeFractionOf(playerOpenProgressState.value)
                                // 🔴🔴 2026-12-08 R90（用户：「还是会内缩，还是缓存了缩小的背景图」）：
                                //   **本层缺 `f == 0` 的恒等写回**，这是内缩的真正来源。
                                //   证据（同帧对照，真机读数）：
                                //     · 冷启动稳态：`src=1080x2340 con=1014x121 m0=1.0`   ← 正确
                                //     · 按压→开播放页→收起后：同一节点 `m0=0.9690` 且永不恢复
                                //     · 同一时刻 `GlasmioPress: p=0.0 sx=1.0 sy=1.0`（按压层干净）
                                //       `MeloXRecede: f=0.0 scale=1.0`（chrome 层已写回）
                                //   机制：`graphicsLayer` 的 lambda **只在重绘时执行**。转场末尾本层
                                //   最后执行时 `f≈0.18`（`1−0.17×0.18 = 0.969`）；落定后页面静止
                                //   （`drawBehind` 的 occlusion 闸门还刻意不读 `f`）⇒ 不再重绘
                                //   ⇒ RenderNode 上永久留着 0.969 的缩放。
                                //   玻璃按这个缩放采样、按布局尺寸绘制 ⇒ 玻璃内背景被压小 3%
                                //   （≈ 实测白带内外差 8~16px）；再走一次转场页面重绘才写回 1
                                //   ⇒ 正是用户说的「上拉→收缩→再展开，此时才正常」。
                                //   修法：与 `meloXChromeRecedeLayer` 逐字同款 —— **显式写回恒等**，
                                //   不依赖「lambda 还会再跑」这个并不成立的前提。
                                // 🔴🔴 2026-12-17（用户：「用力下拉，玻璃下拉延伸时，背景有过冲」
                                //   +「是背景页过冲放大」+ 方案①「过冲跟设置开关走」）：
                                //   松手回弹期间让背景页额外放大一点点（`PlayerSheetRelease.bgPulse`）。
                                //   · **独立通道**：不读写 `f` ⇒ chrome / scrim / 外壳几何全部不受影响，
                                //     结构上不可能重现 11-28「整块 UI 弹一下」那个坑。
                                //   · **天然跟开关走**：本层只挂在 `recedeDisabled == false` 的分支里，
                                //     开关关时整块不挂载 ⇒ 过冲为零，与改前逐像素一致。
                                //   · 门控 `isRunning`（在 `backgroundOvershoot` getter 里）⇒ 打断即归零。
                                val overshoot = playerSheetLayers.backgroundPageOvershoot
                                if (f == 0f && overshoot == 0f) {
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationY = 0f
                                    return@graphicsLayer
                                }
                                // ★ 2026-10-26：缩放的**唯一实现**搬到了 `MeloXChromeRecede.kt`
                                //   （`meloXRecedeScaleX/Y`），因为底部 chrome 现在也要跟着缩
                                //   （用户口径「底栏跟着背景页一起下沉缩小、相对位置不变」）。
                                //   两处必须逐字同参，否则底栏会相对背景页漂移 ⇒ 公式只能有一个出处。
                                // ⚠ 过冲**只乘在本层**（背景页），不加进 `meloXRecedeScaleX` ——
                                //   那个函数还被 chrome 层共用，加进去底栏会跟着放大。
                                val boost = 1f + overshoot * PlayerBackgroundPageOvershootScale
                                val sx = meloXRecedeScaleX(f) * boost
                                // 纵向比例默认由横向内缩反推：只有**可见内缩在 x/y 上相等**，
                                // 与屏幕同心/相切的圆弧才能同时贴住上下左右四条边、黑边才等宽。
                                // ⚠ 这里的「等宽」只管**缩放**：上下等宽随后被 PageSinkDp 的**平移**
                                //    刻意打破（AM 下沉口径，见 MeloXMotion 文档）——平移不改圆弧贴合，
                                //    两者不矛盾，别看到上下不等宽就回来"修"这里。
                                // ⚠ `PageScaleYOverride > 0` 时改用它：加大纵向内缩 ⇒ 底边额外上移
                                //    （用户报障「背景下沉的底部几乎不上移」），且 `PageSinkDp` 一行未动。
                                val sy = meloXRecedeScaleY(f, size.width, size.height) * boost
                                // ⛔ 2026-11-28 13:3x 背景页「橡皮筋外扩」已删除（那是叠在 f 里的
                                //   全宽外扩，会连带 chrome）。现在的过冲走上面独立的 `boost`，
                                //   只作用于本层、只在松手回弹的 ~480ms 内非零。
                                scaleX = sx
                                scaleY = sy
                                // 向下沉降（AM 口径）：与缩放读**同一个** f ⇒ 与卡片推进严格同拍。
                                translationY = meloXRecedeSinkPx(f, size.height, sy)
                                // 🔬 2026-10-27 取证对照：与底部 chrome 那层同款落盘（tag 不同）。
                                //   两条 `size` 相等 ⇒ 两层缩放中心都在屏幕中心 ⇒ 底栏与背景页
                                //   的相对位置全程恒定。
                                // 圆角 = **系统屏幕圆角**（全程恒定、不收），且用**平滑圆角**
                                // （Lamé 超椭圆、连续曲率）而不是正圆弧 —— 后者曲率在直边处跳变，
                                // 肉眼就是「圆弧生硬」。分轴补偿保证可见半径在 x/y 上都是 displayCornerPx。
                                // ⚠ 缩放先吸附到 1/64 步长（= ±1.6px @184px，肉眼不可辨）再进缓存：
                                //   否则 sx/sy 每帧都是新值，缓存永远 miss，等于没加。
                                shape = recedeShapeCache.ofXY(
                                    displayCornerPx,
                                    //   ⚠ 圆角按当前 scale 分轴补偿 ⇒ 这里必须与上面的 scaleX/scaleY 同参。
                                    meloXQuantizedScale(sx),
                                    meloXQuantizedScale(sy),
                                )
                                clip = f > 0.0005f
                            }
                        },
                    )
                    // ✅ 2026-12-08 R88：R87 在这里重复挂过一次 glasmio 背板（想让它录「未缩放」
                    //   的内容），实测无效 ⇒ 已删除，恢复原数量（每个 backdrop 只有一个录制点）。
            ) {
            // ⚠⚠ 2026-09-29：**不再消费 status bar inset**，让每屏内容真正铺到 y=0
            //   （状态栏下直接透出页面内容，而不是那 46dp 的纯背景「白条」）。
            //
            // 改法说明：
            //   旧做法 `contentWindowInsets = recedeStableStatusInsets` 让 Scaffold 给**整个**
            //   子树顶推 46dp，各屏自己画的背景/渐变/hero 图起于 y=46dp，上方那 46dp 只剩
            //   Scaffold 的 containerColor（纯页背景色）—— 视觉上就是「状态栏处一条白/黑遮罩带」。
            //   现在：
            //     1. `contentWindowInsets = WindowInsets()`  ⇒ 壳**不加**顶部 padding；
            //     2. 不再 `consumeWindowInsets` 状态栏 ⇒ 各屏自己的 `statusBarsPadding()`
            //        重新拿到真实值，只垫它自己的文字/控件，而**背景（fillMaxSize + background）
            //        顶到 y=0**，内容从状态栏底下穿出来。
            //   净位移不变：原来「壳垫 46dp + 子级 padding 被吃成 0」= 46dp；
            //   现在「壳垫 0 + 子级 padding 46dp」= 46dp ⇒ 文字控件位置不回归，只多出背景露出。
            //
            // ⚠ 回归风险：任何**根节点没有** `statusBarsPadding()` 的屏幕，其内容会直接顶到
            //   y=0、撞进状态栏图标。改完需逐屏验收（tab 页 + overlay）。
            // ⚠ 底栏背板录制节点**不在这里**（2026-09-30 六次修定档）：
            //   `bottomChromeBackdrop` 的录制点已搬到**外层 recede Box** 上
            //   （见上方 `Box(...)` 处的长注释）。这里只剩"页面本体"，
            //   所以 Scaffold 上**不再挂** `layerBackdrop` / `drawBehind{recedeFraction()}`。
            //   ⚠ 千万**不要**同一个 backdrop 挂两处 `Modifier.layerBackdrop`：
            //     `LayerBackdropNode.onGloballyPositioned` 会 `setLayerCoordinates$backdrop(coordinates)`
            //     无条件覆盖 —— 谁最后被定位谁生效（Compose 的定位回调顺序不保证），
            //     等于把「录制点在哪一层」变成了竞态 ⇒ 采样原点会在两处之间跳。
            Scaffold(
                modifier = Modifier
                    .fillMaxSize(),
                contentWindowInsets = WindowInsets(),
                // ⚠ **不能改成 `Color.Transparent`**（2026-10-19 回退）：
                //   这层 fills 也在 `bottomChromeBackdrop` 的**录制内容**里（recede Box 的
                //   `Modifier.layerBackdrop` 包着整个 Scaffold）。底栏玻璃采样的是那个
                //   录制层，少一层不透明底色 ⇒ 该区域在采样层里是**透明**的 ⇒
                //   玻璃只剩 52% 涂层，看起来就是「半透明」。
                //   （当初想省一次全屏填充降 overdraw，但 `debug.hwui.overdraw` 实测
                //     改成透明后仍是 3 层 —— 收益为零，风险实打实，所以退回。）
                containerColor = MaterialTheme.colorScheme.background,
                ) { innerPadding ->
                    Box(Modifier.fillMaxSize().padding(innerPadding)) {
                    MeloXListDetailLayout(
                        state = detailPaneState,
                        session = neteaseSession,
                        hasMiniPlayer = playbackState.hasMedia,
                        primaryModifier = Modifier.nestedScroll(tabBarMinimizeConnection),
                        onSourceSelected = { source ->
                            selectedSource = source
                            MusicProviderSelectionStore.setSelectedSource(context, source)
                            libraryModalVisible = false
                            heartModeLaunchAttempted = false
                        },
                    ) {
                    // fork: 搜索页返回态（上游 18fa0d04 删了这套，fork SearchScreen 仍依赖）
                    val searchTabBackClear = remember { mutableStateOf(com.lladlam.melox.ui.search.SearchBackAction.SwitchToHome) }
                    var searchTabAction by remember { mutableStateOf(com.lladlam.melox.ui.search.SearchBackAction.SwitchToHome) }
                    // ⚠ 覆盖层优先于切 tab：覆盖层（听歌识曲 / 私信 / 云控同意 / 更新 / 剪贴板）
                    // 可在任意 tab 上打开。原写法先判 `selectedTab != AppTab.Home`，于是浮在非主页
                    // 上的覆盖层第一次返回被「切回主页」吞掉、第二次才关 —— 用户感知即「退两次、
                    // 且直接跳了两级（tab + 覆盖层）」。改为先关覆盖层，再处理切 tab / 退出确认。
                    val anyOverlayVisible = recognitionVisible ||
                        cloudControlChoicePending || forcedUpdate != null ||
                        clipboardTarget != null
                    val exitConfirmThresholdMs = 2_000L
                    var pendingExitAtMs by remember { mutableStateOf(0L) }
                    // 🔴 2026-12-04：播放页展开时，系统返回（侧滑 / 金刚键）应先**收起播放页**，
                    //   而不是弹「再按一次退出」并退出应用。此前实测：展开播放页按 1 次返回纹丝不动，
                    //   连按 2 次直接退到桌面 —— 根因就是这个外层退出 handler 抢在 BottomSheet 内
                    //   `layers::collapse` 之前处理了返回事件。
                    //   ⇒ 播放页非收起稳态时禁用本 handler，把返回让给播放页自己的预测返回处理。
                    //   主页 / 其它 tab 行为完全不变（`playerSheetState` 在收起锚点时为 collapsed）。
                    val playerSheetOccludesBack by remember {
                        derivedStateOf {
                            !playerSheetState.isCollapsed || playerSheetState.isTransitioning
                        }
                    }
                    BackHandler(enabled = !playerSheetOccludesBack) {
                        // A critical security update cannot be dismissed with Back.
                        if (forcedUpdate != null) return@BackHandler
                        if (anyOverlayVisible) {
                            // 覆盖层优先关闭，不被切 tab 抢走返回事件。
                            when {
                                recognitionVisible -> recognitionVisible = false
                                cloudControlChoicePending -> cloudControlChoicePending = false
                                clipboardTarget != null -> onClipboardLinkConsumed()
                            }
                            return@BackHandler
                        }
                        if (selectedTab != backTab) {
                            // fork: 搜索页返回先清输入态，再按一次才切根 tab。
                            if (selectedTab == AppTab.Search &&
                                searchTabAction != com.lladlam.melox.ui.search.SearchBackAction.SwitchToHome
                            ) {
                                searchTabBackClear.value = searchTabAction
                                return@BackHandler
                            }
                            tabBarMinimized = false
                            selectedTab = backTab
                            return@BackHandler
                        }
                        val now = System.currentTimeMillis()
                        if (now - pendingExitAtMs < exitConfirmThresholdMs) {
                            (hostContext as? Activity)?.finish()
                        } else {
                            pendingExitAtMs = now
                            Toast.makeText(hostContext, hostContext.getString(R.string.app_exit_confirm), Toast.LENGTH_SHORT).show()
                        }
                    }
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            // 🔴🔴 2026-12-11 二次修正（用户：「还是搜索圆消失，然后搜索框出现」）：
                            //   上一版把搜索页改成**硬入**（EnterTransition.None）是想让框别跟着淡，
                            //   但那是框还在页面里时的解法。框搬到宿主最外层之后，硬入反而制造了
                            //   新的断裂：页面一帧变黑 ⇒ 坞的玻璃采样到的背景从「首页内容」瞬间变成
                            //   「纯黑」⇒ 同一个玻璃**颜色跳变**，看上去仍是「圆没了、另一个框冒出来」。
                            //   正解是回到淡入：背景是渐变的，玻璃折射的颜色也就平滑过渡；
                            //   而坞不在 AnimatedContent 里，几何拉伸完全不受这层 alpha 影响。
                            meloXContentEnter() togetherWith meloXContentExit()
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            // ★★ 上游 0.7.5：「播放页完全覆盖时，整页停止绘制」（省底页 replay）。
                            //   🔴 2026-11-23 根因修复：节点恒定（不再用布尔增删 drawWithContent），
                            //   绘制期读 `playerRootFraction` 决定是否画。理由见该文件
                            //   `playerRootFraction` 定义处的注释。每帧只重绘、不重组。
                            .drawWithContent {
                                if (playerRootFraction < 1f) drawContent()
                            },
                        label = "melox-page-transition",
                    ) { tab ->
                    rootPageState.SaveableStateProvider(tab.name) { when (tab) {
                         AppTab.Search -> if (selectedSourceId.builtIn == null) androidx.compose.runtime.key(selectedSourceId) {
                             SearchScreen(
                                 source = selectedSource,
                                 pluginSourceId = selectedSourceId.value,
                                 backClearSignal = searchTabBackClear,
                                 onSearchBackState = { searchTabAction = it },
                                 onSearchExit = {
                                     detailPaneState.clearPages()
                                     tabBarMinimized = false
                                     selectedTab = backTab
                                 },
                                 onSearchFieldActiveChange = { active ->
                                     if (selectedTab == AppTab.Search) searchFieldActive = active
                                 },
                             )
                         }
                         else if (selectedSource == MusicSource.Netease) SearchScreen(
                             backClearSignal = searchTabBackClear,
                             onSearchBackState = { searchTabAction = it },
                              onSearchExit = {
                                  detailPaneState.clearPages()
                                 tabBarMinimized = false
                                 selectedTab = backTab
                             },
                             onOpenRecognition = { recognitionVisible = true },
                             onSearchFieldActiveChange = { active ->
                                 if (selectedTab == AppTab.Search) searchFieldActive = active
                             },
                         ) else ProviderSearchScreen(selectedSource)
                         AppTab.Home -> if (selectedSourceId.builtIn == null) com.lladlam.melox.ui.provider.PluginSourcePage(selectedSourceId, com.lladlam.melox.core.music.provider.PluginCatalogSurface.Home,
                            onOpenSettings = { selectedTab = AppTab.Settings },
                            onOpenTool = { route -> if (route == "Recognition") recognitionVisible = true else detailPaneState.openTool(route) },
                         ) else MeloXHomeScreen(
                            source = selectedSource,
                            onOpenTool = { route ->
                                when (route) {
                                     "Podcasts", "Downloads", "Cloud" -> detailPaneState.openTool(route)
                                     else -> {
                                         when (route) {
                                             "Recognition" -> recognitionVisible = true
                                             "Messages" -> MeloXMessagesActivity.launch(hostContext)
                                             else -> MeloXSettingsDetailActivity.launch(hostContext, route, selectedSource)
                                         }
                                     }
                                 }
                            },
                            onOpenSettings = { selectedTab = AppTab.Settings },
                        )
                         AppTab.Explore -> if (selectedSourceId.builtIn == null) com.lladlam.melox.ui.provider.PluginSourcePage(selectedSourceId, com.lladlam.melox.core.music.provider.PluginCatalogSurface.Explore) else if (selectedSource == MusicSource.Netease) MeloXExploreScreen() else ProviderExploreScreen(selectedSource)
                         AppTab.Library -> if (selectedSourceId.builtIn == null) com.lladlam.melox.ui.provider.PluginSourcePage(selectedSourceId, com.lladlam.melox.core.music.provider.PluginCatalogSurface.Library, onOpenSettings = { selectedTab = AppTab.Settings }) else if (selectedSource == MusicSource.Netease) {
                            LibraryScreen(
                                session = neteaseSession,
                                playlistBackEnabled = !fullPlayerVisible && !libraryModalVisible,
                                onModalVisibilityChanged = { libraryModalVisible = it },
                            onLogin = { launchNeteaseLogin(AppTab.Library) },
                            onOpenSettings = { selectedTab = AppTab.Settings },
                            onOpenPlayer = openPlayer,
                            )
                        } else {
                            ProviderLibraryScreen(selectedSource)
                        }
                        AppTab.Podcasts -> MeloXPodcastScreen(applyStatusBarPadding = true)
                        AppTab.Downloads -> MeloXOfflineDownloadsScreen()
                        AppTab.Cloud -> MeloXCloudMusicScreen()
                         AppTab.Settings -> ProviderSettingsHub(
                             currentSource = selectedSource,
                             currentSourceId = selectedSourceId,
                             onSourceSelected = { source ->
                                 detailPaneState.clearPages()
                                 selectedSource = source
                                MusicProviderSelectionStore.setSelectedSource(context, source)
                                tabBarMinimized = false
                                libraryModalVisible = false
                                heartModeLaunchAttempted = false
                                // Provider switching changes only the backing data source.
                                // Stay on the current Settings route and preserve all MeloX settings UI/state.
                            },
                            neteaseSession = neteaseSession,
                            onNeteaseLogin = { launchNeteaseLogin(AppTab.Settings) },
                            onOpenAccount = {
                                neteaseSession.profile?.userId?.let { userId ->
                                    MeloXAccountActivity.launch(hostContext, userId)
                                } ?: run {
                                    launchNeteaseLogin(AppTab.Settings)
                                }
                            },
                            onOpenServices = { MeloXProviderServicesActivity.launch(hostContext) },
                             onOpenMessages = { MeloXMessagesActivity.launch(hostContext) },
                         )
                     } }
                     }
                    }
                 }
            }
                // 下沉时的压暗层：只罩住被缩小的页面本身，底部 chrome 与播放器不受影响。
                // 与缩放窗口同源（同一条 recedeFraction），保证「缩多少 = 暗多少」。
                // 🔬 2026-12-08 R107：关掉下沉时整层不挂载 —— 否则仍是每帧一次整屏混合。
                if (!recedeDisabled) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .drawBehind {
                                if (MeloXSettingsRuntime.reduceMotion) return@drawBehind
                                val t = playerOpenProgressState.value
                                if (t <= 0f) return@drawBehind
                                val alpha = MeloXPlayerRecede.PageScrimAlpha * t
                                drawRect(Color.Black.copy(alpha = alpha))
                            },
                    )
                }
            }

            // ══ 底部 chrome 明暗切换状态（2026-09-25）════════════════════════════
            // ══ 底部 chrome 明暗切换状态（2026-09-25）════════════════════════════
            //   `isMeloXDarkTheme()` **只能在这里读一次**，作为打底值；之后全部走 `bottomBarTone`。
            val systemDark = isMeloXDarkTheme()
            val toneState = rememberBottomBarToneState(
                systemDark,
                paused = fullPlayerVisible,
                lockDarkInDarkMode = MeloXSettingsRuntime.bottomBarLockDarkInDarkMode,
            )
            DisposableEffect(toneState) {
                onDispose { toneState.release() }
            }
            val bottomBarTone = toneState.darkness(systemDark)

            // `SideEffect` 而不是在循环里读 CompositionLocal：采样循环活在协程里，
            // 拿不到 Composable 作用域；这里在每次成功组合后把最新层交过去。
            // ⚠ `bottomBarLuminanceLayer` 本体声明在 backdrop 区（recede 录制节点闭包引用），
            //   这里只负责把引用交给采样循环。
            SideEffect { toneState.luminanceLayer = bottomBarLuminanceLayer }

            // ★★ 2026-10-27（第三次修「竖转横底栏长变短」）：底栏的 split 判据改走
            //   **布局真值**（`meloXUsesListDetail(Constraints)`），不再用配置口径。
            //   机理：转屏时「窗口 resize」与「配置派发」是两条独立的主线程消息，谁先到
            //   不保证。只要判据比约束晚，就会出现若干帧「窗口已经横屏、split 还是 false」
            //   ⇒ `MeloXPositionedChrome` 走非分栏分支（`minWidth = maxWidth = 整屏宽`）
            //   ⇒ 胶囊铺满全屏（长），下一帧才收成半屏（短）—— 用户报的那一下；因为跨了
            //   多帧，所以是「一个过程」而不是一闪。
            //   `MeloXListDetailLayout` 同样改走 `BoxWithConstraints` 的约束 ⇒ 两侧都是
            //   **本次 measure 的输入**，同帧同源，跨帧在结构上不可能。
            //   ⚠ 用 `BoxWithConstraints` 而不是 `Box`：subcompose 在 measure 阶段执行，
            //     内容在同一帧就拿到新约束（`onSizeChanged` / State 回填都晚一帧）。
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    // ⛔ 2026-11-08：**没有**把「首页卡片展开的下沉进度」并进来（试过，已撤）。
                    //   机理：`meloXChromeRecedeLayer` 的每一帧变化都会让 chrome 子树重绘，
                    //   而底栏玻璃的背板录制节点（外层 Box 的 `layerBackdrop`）就在它外面 ——
                    //   逐帧重录 = 每帧一次全屏离屏重绘 + 纹理上传（项目实测口径 18.25MB/帧，
                    //   见上方「打开动画性能 B 方案」那段）。真机实测：并入后卡片展开的
                    //   掉帧从「偶发 25ms」恶化到「p95 41ms、每段 10+ 帧超标」。
                    //   代价只是左下 home 键会擦出沉下去的圆角页边 ~16px（1440 下），
                    //   而底栏本来就是浮在内容之上的独立玻璃层 —— 这个取舍是划算的。
                    .then(
                        // 🔬 2026-12-08 R107：关掉下沉时不给 chrome 挂变换层 ——
                        //   否则它每帧读进度、让整棵 chrome 子树重绘（底栏玻璃也在里面）。
                        if (recedeDisabled) Modifier else Modifier.meloXChromeRecedeLayer(playerOpenProgressState),
                    ),
            ) {
                val chromeSplit = meloXUsesListDetail(constraints, MeloXSettingsRuntime.splitScreenEnabled)
                // 🔴 2026-12-13：与 `chromeSplit` **同帧同源**的横屏真值（本次 measure 的约束）。
                //   给 `MeloXBottomChrome` 判「横屏 + 关分屏」的连体模式用 —— 那里原来自己读
                //   `LocalConfiguration`，转屏期间会与约束口径错帧 ⇒ 底栏玻璃消失（见参数 kdoc）。
                val chromeLandscape = constraints.hasBoundedWidth && constraints.hasBoundedHeight &&
                    constraints.maxWidth > constraints.maxHeight
                // ⚠ 闸门也必须用**同一个** `chromeSplit`（不是 `listDetailMode`）：否则转屏那
                //   几帧里底栏会被整体卸载再重挂，等于凭空闪一下。
                val pageKeepsChrome = detailPaneState.pages.isNotEmpty() &&
                    detailPaneState.pages.all { page ->
                        val name = page.intent.component?.className
                        name == "com.lladlam.melox.ui.collection.MeloXCollectionDetailActivity" ||
                            name == "com.lladlam.melox.ui.song.MeloXSongWikiActivity"
                    }
                if (detailPaneState.pages.isEmpty() || chromeSplit || pageKeepsChrome) CompositionLocalProvider(
                // ⚠ 底栏玻璃**恒**采样 bottomChromeBackdrop（底栏 / 迷你栏 / 搜索键 / 水珠统一）。
                //   它的录制节点在**外层 recede Box** 上（`graphicsLayer` 之外，唯一一处平行层）：
                //   **恒定挂载 + 每帧跟着转场进度重录**
                //   （`drawBehind { recedeFraction() }` 在 `layerBackdrop` 外层强制失效）。
                //   ★ 两个都不能省：① 绝不按条件卸载 —— 录制节点 detach 后 kyant0
                //     `drawBackdrop` 会**直接 return 什么都不画**（反编译确认），玻璃只剩底色
                //     = 半透明；② 光挂着也不行 —— 祖先 graphicsLayer 只改变换时子树不重绘，
                //     录制内容会冻结成旧快照。完整推导见 recede Box 处注释。
                LocalMeloXBackdrop provides bottomChromeBackdrop,
                // ── 底部 chrome 明暗切换（2026-09-25）─────────────────────────────
                //   Apple 口径：navbars / tabbars 属于「会按背后内容在明暗之间整体翻转」
                //   那一档（WWDC25 Session 219 @15:16）。用户拍板：**系统主题打底 +
                //   同时真实采样底栏背后像素** 覆盖。
                //   ⚠ 必须**整个底部 chrome 共用同一个 d**（nav / 搜索键 / 播放栏 /
                //   水珠 / 前景字形全部在内），否则会出现「底栏亮、搜索键暗」的碎裂感。
                LocalBottomBarTone provides bottomBarTone,
                LocalBottomBarLuminanceLayer provides bottomBarLuminanceLayer,
            ) {
                // ══ 明暗两种模式的底栏互相切换（方案 A，2026-09-25 用户选定）══════════
                //   整棵子树改用「LightColors ↔ DarkColors 插值出来的配色」重builder一个
                //   MaterialTheme。 ⇒ 所有读 `MaterialTheme.colorScheme.*` 的组件自动跟着过渡，
                //   **不需要**在底栏里手写任何颜色端点。
                //   ⚠ `isMeloXDarkTheme()` 也是读 `colorScheme.background.luminance()`，
                //     所以 subtree 里的布尔判定同样会平滑地跟着翻。
                BottomBarToneTheme(darkness = bottomBarTone) {
                // port/glasmio：注入 Glasmio 的录制背板供 GlassSurface 采样。
                // ★ 2026-11-11（两档材质真分引擎）：
                //   Ios27 ⇒ Glasmio 引擎（`MeloXBottomChrome` 内部分流走 glasmio）；
                //   Frosted（含旧存档 Liquid）⇒ 原 MeloX 引擎，靠这个局部覆盖强制毛玻璃，
                //   **不改全局 `frostedGlassEnabled`**（那个只管其它玻璃面板）。
                // 🔴 2026-12-10（回归 meilox 结构）：迷你栏回到 sheet 的 collapsedContent，
                //   chrome 不再需要 `LocalPlayerSheet` / `LocalPlayerArtwork` / connection /
                //   motion / hint 的额外 provide（sheet 内部自带同值 provide，meilox 亦然）。
                //   这里只保留底栏材质引擎分流所需的原两项。
                CompositionLocalProvider(
                    LocalGlasmioBackdrop provides glasmioChromeBackdrop,
                    LocalMeloXChromeFrosted provides
                        (MeloXSettingsRuntime.bottomBarMaterial.material == MeloXBottomBarMaterial.Frosted),
                ) {
                // ★★ 2026-10-26（用户口径）：**底栏跟着背景页一起下沉 + 缩小，相对位置不变**。
                //   外层 `BoxWithConstraints` 满屏 ⇒ `graphicsLayer` 绕**屏幕中心**缩放，
                //   与背景页那层同一个中心（详见 `MeloXChromeRecede.kt`）。
                // ★ tab 切换的统一入口：底部胶囊栏与横屏顶部 tab 栏**共用同一份语义**
                //   （触感 + 先收键盘 + 当帧翻转主状态 + 清理副产品），
                //   ⛔ 不允许两处各写一份，否则「横屏点 tab 没反应 / 键盘不收」这类分叉必然出现。
                val onTabSelect: (AppTab) -> Unit = { tab ->
                    // ★ tab 点击触感（2026-10-06）：原先是 `meloXSelectionHaptic`（SegmentTick，最轻），
                    //   用户反馈太弱 → 先换 Confirm（中等）仍嫌弱 → 换 LongPress（最重可用类型），
                    //   明确强感、与收起落定的落定拍同款力度。只在 tab 真正切换时响
                    //   （维持展开态的重复点击不响、与 tabBarMinimized 变化的 LongPress 不叠加成双 buzz）。
                    val switching = tab != selectedTab
                    if (switching) tabHaptic(HapticFeedbackType.LongPress)
                    if (switching) {
                        // 🔴🔴 2026-11-13（用户复报：「点击搜索页 y 后，底栏首页点了没反应）：
                        //   两害取其轻，最终顺序如下。
                        //   ① `hide()` 必须**最先**：键盘弹着时点击坐标已被 IME 顶得错位，
                        //      不先收起，切完后底栏重排、点仍旧无效；
                        //   ② 主状态（selectedTab / minimized）紧跟 hide 同步翻转 ——
                        //      不在 hide 后等任何协程/下一帧，页面与底栏**当帧**就动；
                        //   ③ clearFocus / clearPages / recognitionVisible 是副产品清理，
                        //      全部后置，绝不阻塞前两步的用户可见响应。
                        chromeKeyboardController?.hide()
                        tabBarMinimized = false
                        selectedTab = tab
                        // 切 tab 时输入态一律复位（离开搜索页后顶部 tab 栏必须能重新出现；
                        // `SearchScreen` 卸载时也会补报 false，这里是双保险）。
                        searchFieldActive = false
                        if (tab != AppTab.Search) chromeRootView.clearFocus()
                        detailPaneState.clearPages()
                        recognitionVisible = false
                    } else {
                        // 重复点击同一 tab：维持展开态（原语义不变）。
                        tabBarMinimized = false
                    }
                }
                // 🔴🔴 2026-12-13（用户：「关闭分屏模式的底栏，样式参考 meilox」）：
                //   meilox 横屏（`!isLandscape` 才画底部导航）⇒ tab 挪到**顶部**胶囊标签栏，
                //   底部只剩 sheet 那条 64dp 迷你栏。
                //   ⚠ 位置让状态栏（沉浸态忽略可见性，不会跳变）；宽度上限 560dp 居中。
                if (chromeLandscape && !chromeSplit) {
                    // 🔴 2026-12-14（用户：「底部 tab 再上移一点，且，在点击搜索框后，隐藏」
                    //   —— 澄清后指**横屏顶部**这条 tab 胶囊）：
                    //   ① 上移：顶部留白从 `MeloXNavBarBottomMargin`(8dp) 换成
                    //      `MeloXTopTabBarTopGap`(2dp) —— 只动顶部，不连带底栏/迷你栏。
                    //   ② 搜索**输入态**（点搜索框 ⇒ `searchFieldActive`）整条淡出：
                    //      meilox 横屏搜索是独立全屏页，顶部不挂 tab 栏；留着会压住
                    //      搜索页自己的输入框。用 AnimatedVisibility 淡出而非硬切，避免闪跳。
                    //      ⛔ 判据不是 `selectedTab == Search`（2026-12-14 用户纠正：
                    //      「进入搜索页不隐藏，一定是要点击搜索框才隐藏」）—— 进搜索页一级界面
                    //      （大标题 + 推荐）时 tab 要留着；点框右侧 × 回一级后 tab 再淡回来。
                    //   ③ 二级页（2026-12-14 用户：「进入歌单页和其他有返回按钮的界面，
                    //      顶部 tab 也该隐藏」）：`detailPaneState.pages` 非空即「有返回键的
                    //      子页」——歌单页 / 歌曲百科 / 设置详情 / 插件页全走这条通道
                    //      （同一判据已被上面 `pageKeepsChrome` 用来决定底部 chrome 去留）。
                    //      ⚠ 底部 chrome 在歌单页是**保留**的（迷你栏继续播），只有顶部 tab 收。
                    //   ⚠ 卸载时必须清 `chromeOcclusion.searchRect`（与侧栏分支同口径）：
                    //     残留矩形会让遮挡判定拿一个已经不存在的搜索键去比。
                    //   ④ 页面内子页（歌单详情）：`MeloXNestedPageBus`（见其 KDoc）。
                    //      歌单页是页面内组件，不进 `detailPaneState.pages`（日志实测 pages=0）。
                    AnimatedVisibility(
                        visible = !searchFieldActive &&
                            detailPaneState.pages.isEmpty() &&
                            !MeloXNestedPageBus.hasNestedPage,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(stableStatusBarsInsets())
                            .padding(
                                top = com.lladlam.melox.ui.glass.glasmio.MeloXTopTabBarTopGap,
                                start = MeloXChromeHorizontalMargin,
                                end = MeloXChromeHorizontalMargin,
                            ),
                    ) {
                        DisposableEffect(Unit) {
                            onDispose { chromeOcclusion.searchRect = null }
                        }
                        // 🔴🔴 2026-12-16（用户：「是你没有给分屏模式关的顶栏和迷你栏适配
                        //   毛玻璃材质导致的」）：按底栏材质分流。
                        //   这条顶部槽是 2026-12-13 按 meilox 横屏加的，当时**只有**液态档实现
                        //   （`MeloXTopTabBar` 内部是库的 `GlasmioTabBar`，材质恒为折射液态）
                        //   ⇒ 毛玻璃档下顶栏材质与底栏/迷你栏不是一套。现在：
                        //     · Ios27  ⇒ 原 `MeloXTopTabBar`（逐像素不变）；
                        //     · Frosted ⇒ `MeloXTopTabBarFrosted`（`meloXGlassSurface` 毛玻璃，
                        //       尺寸/选中态/搜索键语义与液态版逐项对齐）。
                        //   ⚠ 两个分支的 `searchRect` 上报必须一致，否则遮挡门控会拿旧矩形比。
                        // 🔴 2026-12-16（用户：「我的意思是拖拽指示器滑动，跟液态玻璃模式
                        //   那个差不多，只不过限定在 Android13 以下能用的设计」）：
                        //   横滑切换（上一条试做）已撤 —— 手势交给 `MeloXTopTabBarFrosted`
                        //   内部的**可拖拽指示器**处理（纯几何 + 触摸，不依赖 API 33+ 的
                        //   lens/折射 ⇒ 低版本同样生效）。
                        if (MeloXSettingsRuntime.bottomBarMaterial.material ==
                            MeloXBottomBarMaterial.Ios27
                        ) {
                            MeloXTopTabBar(
                                selectedTab = selectedTab,
                                visibleRootTabs = visibleRootTabs,
                                onSelect = onTabSelect,
                                backdrop = glasmioChromeBackdrop,
                                onSearchBoundsChanged = { chromeOcclusion.searchRect = it },
                            )
                        } else {
                            MeloXTopTabBarFrosted(
                                selectedTab = selectedTab,
                                visibleRootTabs = visibleRootTabs,
                                onSelect = onTabSelect,
                                onSearchBoundsChanged = { chromeOcclusion.searchRect = it },
                            )
                        }
                    }
                }
                MeloXBottomChrome(
                    selectedTab = selectedTab,
                    source = selectedSource,
                    onSelect = onTabSelect,
                    hasMedia = playbackState.hasMedia,
                    minimized = tabBarMinimized,
                    // ★ 2026-11-22（任务2 丝滑度）：底栏 morph 改吃 [compactAnimationState]
                    //   —— meilox 的 compactAnimation 目标弹簧（ζ=.8/response=.3/微过冲），
                    //   替代裸的滚动增量值（直写无弹簧⇒卡顿）。tabBarCompactProgress 仅用于
                    //   状态机内部（是否达端点、reverse 累积），不再直接驱动 morph。
                    compactProgress = compactAnimationState,
                    // 🔴🔴 2026-11-21（迷你栏落位曲线对标 meilox）：迷你栏落位专用进度 =
                    //   chromeMotion 的 verticalProgress（两段弹簧：横向先缩 → 50ms 延迟 →
                    //   纵向后缩）。底栏胶囊 morph 仍吃上一个参数 `compactProgress`（ζ=.8 /
                    //   response=.3 单弹簧），迷你栏由此与底栏**脱钩** ⇒ meilox 手感。
                    //   ⚠ 传的是 `State<Float>` 引用（`verticalProgress`），不在组合期求值；
                    //   只有 chrome 层绘制期的读者会订阅它 ⇒ 不会给本层增加额外的逐帧重组。
                    miniLiftProgress = miniChromeMotion.verticalProgress,
                    // 🔴🔴 2026-11-21（迷你栏三通道对齐 meilox）：横向/高度切片与落位一样
                    //   全部改吃 chromeMotion 三通道（horizontal 先缩、vertical 后缩 + lift），
                    //   与迷你栏内容同拍。⚠ 都是 `State<Float>` 引用，不在组合期求值。
                    miniHProgress = miniChromeMotion.horizontalProgress,
                    miniVProgress = miniChromeMotion.verticalProgress,
                    // ★★★ 2026-11-22（任务2 丝滑度最后一块：meilox 双时钟的"跟手提示"时钟）——
                    //   MeloXGlasmioOfficialChrome 内部已有完整 hint 实现（L624-631：
                    //   interior 时 response=.1 跟手、落定 response=.3 收回，映射成整体 5% 缩放），
                    //   但 **scrollHintProgress 参数从未接线** ⇒ 一直 fallback 到 compactProgress
                    //   （现在是弹簧目标值，interior 时几乎恒 0/1）⇒ 跟手反馈失效 = "卡顿发死"。
                    // 🔴🔴🔴 2026-12-09（对齐 meilox、两栏同步）：此前这里传**裸**滚动值
                    //   tabBarCompactProgressState（无弹簧），而迷你栏另套弹簧 ⇒ 两栏缩小不同步。
                    //   改为传共享的 sharedScrollHint（已弹簧、同 tracking 三档），与迷你栏
                    //   吃同一条曲线；上面 compactProgress 仍吃目标弹簧（脆落位），meilox 双时钟保留。
                    scrollHintProgress = sharedScrollHint,
                    visibleRootTabs = visibleRootTabs,
                    split = chromeSplit,
                    landscape = chromeLandscape,
                    // ⚠ 2026-10-19：这里**不再**用 `onGloballyPositioned` 把底栏矩形喂给采样器 ——
                    //   换源后采的是导航胶囊自己录下的背板图层，不需要知道窗口坐标
                    //   （原来那套「底栏上沿往上 8dp 的带子」就是为绕开 PixelCopy 抓到的
                    //   自身玻璃才存在的）。
                    modifier = Modifier
                        .align(if (chromeSplit) Alignment.BottomStart else Alignment.BottomCenter)
                        .then(if (chromeSplit) Modifier.fillMaxSize() else Modifier.fillMaxWidth()),
                    // ★ 2026-10-26（打开动画性能 B 方案）：见 `MeloXChromeOcclusion.kt`。
                    chromeOcclusion = chromeOcclusion,
                    // 点收缩态圆球 ⇒ 展开胶囊，不改选中 tab（官方 onExpand 语义）。
                    onExpand = { tabBarMinimized = false },
                    miniPlayer = { compactProgress ->
                        // 🔴🔴🔴 2026-11-27 重构：原先这里是 `playerTransition.AnimatedVisibility`
                        //   （visible={true} + Enter/Exit.None）纯空壳 —— 它挂的 `SeekableTransitionState`
                        //   是已废弃的第二状态源。迷你栏已改为常驻（转场期由 sheet 的
                        //   `miniChromeAlpha` 淡出），这里只需一个 Box（保留退场语义注释）。
                        // 🔴🔴 2026-11-19（用户：「上拉时歌手和歌名应该是慢慢渐隐，不是直接消失；
                            //   未完成往下回拉也要倒着显示」）：
                            //   **整条 alpha=0 的硬门控已撤掉**。它让文字瞬间消失、返回时又要等 p→0
                            //   才出现。现在的分工与 meilox 一致：
                            //   · 迷你栏内容层由自己录进 `miniContentLayer`（转场期不在原位绘制）；
                            //   · sheet 宿主在**玻璃之上**按 `1-easeOutCubic(p/0.8)` 回放 ⇒ 连续、
                            //     可回拉反向；封面由 overlay 独占（迷你栏不画封面）。
                            //   ⚠ 外层**不能**挂 alpha=0 的图形层：HWUI 对 alpha==0 会整棵跳过绘制，
                            //     那样 `miniContentLayer.record` 就停更了（内容会冻结在首帧）。
                            // 🔴🔴 2026-11-21（迷你栏收缩曲线对标 meilox）：三通道 motion **上提**到
                            //   SharedTransitionLayout 层创建（见 L1090 后），chrome 层的迷你栏落位
                            //   要吃它的 `verticalProgress` 两段弹簧。这里**复用同一份实例**：
                            //   · `MeloXIOSMiniPlayer` 内三通道（内边距/控件/高度）继续用它；
                            //   · chrome 层落位 `-miniLift` 也用它（同一根曲线，morph 期间手势
                            //     打断、方向反转全部同源连续）——不再有"底栏弹簧 & 迷你栏弹簧"
                            //     两套时钟打架。
                            // 🔴🔴🔴 2026-12-10（迷你栏并入底栏 embed 槽 · 真根修第二步）：
                            //   这个 `miniPlayer` lambda 原是**空壳 Box**（真实迷你栏在下方 sheet 的
                            //   collapsedContent）。现在把真实 `MeiloxMiniPlayer` 搬进这里 —— 它经
                            //   `MeloXGlasmioOfficialChrome` 的 embedMini 分支（`.align(BottomStart)`）
                            //   与底栏 dock **同容器**布局，从根上消除「mini 与两圆不同容器 → 跨设备错位」。
                            //   依赖三件套已就绪：① `LocalPlayerSheet`/`LocalMiniPlayerAppearance` 已提升到
                            //     sheet+chrome 公共外层（本文件上方 provider）；② 所有闭包变量
                            //     （backdrop/hitRect/openPlayer/miniChromeMotion/meiloxPlayerConnection）
                            //     都声明在本 lambda 之前，可直接捕获；③ 转场录制链靠 `LocalPlayerSheet`
                            //     在 embed 内继续 `recordPlayerContent`。
                            //   ⚠ 本步只验材质：embed 落位语义（79↔8dp 抬升）与 sheet sink 不同，落位
                            //     可能不对，**先不管**；sheet collapsedContent 那份已用 hideMiniBar 压掉，
                            //     避免 embed/sheet 双份重叠干扰材质判读。
                            // 🔴🔴 2026-12-10（回归 meilox 结构）：真实迷你栏**留在下方 sheet 的
                            //   collapsedContent**（meilox `MainActivity.kt:2083` 注释亦写明
                            //   "MiniPlayer is rendered by BottomSheetPlayer's collapsed content"）。
                            //   本 lambda 只是 chrome 侧的占位空壳。之前把真实 MeiloxMiniPlayer 搬进
                            //   chrome embed 是自研，破坏了 sheet 自身的玻璃 morph（上拉时玻璃不跟），
                            //   已撤销。对齐改由 sheet 的 `collapsedDragOffset`（meilox 公式）负责。
                            // 🔴🔴 2026-12-13（用户：「迷你栏的侧边没有补全」）：
                            //   迷你栏位置选 **Left / Right**（`vertical == 0`，侧栏档）时，
                            //   它不是横条而是**贴边的竖柱**（与导航侧栏同一套语义）。
                            //   横条那一份在 sheet 的 collapsedContent 里只有横向形态 ⇒
                            //   侧栏档一直被画成横跨半屏的横条、还压住导航竖柱底部。
                            //   ⇒ 这里渲染竖排迷你栏：落位由 `MeloXPositionedChrome` 的
                            //     rail 几何负责（约束成 72dp 宽、贴该侧边缘、垂直居中，
                            //     同侧有导航竖柱时自动内缩一个 railWidth）。
                            //   ⇒ 同时用 `hideMiniBar` 压掉 sheet 那份横条，避免两条并存。
                            //   ⚠ 仅「导航也在侧栏」时启用：dock 档（nav 在顶/底）的 chrome
                            //     是横向胶囊，没有承载竖柱的槽位，那里保持原有横条行为。
                            val miniSideRailNow = MeloXSettingsRuntime.splitScreenEnabled &&
                                windowSizePx.width > windowSizePx.height &&
                                MeloXSettingsRuntime.splitNavigationPosition.isSideRail &&
                                MeloXSettingsRuntime.splitMiniPlayerPosition.isSideRail
                            if (miniSideRailNow && playbackState.hasMedia) {
                                val meta = meiloxPlayerConnection.mediaMetadata.value
                                MeloXSideMiniRail(
                                    canOpen = !passPlayerInput,
                                    artworkUrl = playbackState.artworkUrl,
                                    title = meta?.title.orEmpty(),
                                    artist = meta?.artists?.joinToString(" / ").orEmpty(),
                                    isPlaying = meiloxPlayerConnection.isPlaying.value,
                                    onClick = openPlayer,
                                    onTogglePlay = { meiloxPlayerConnection.togglePlayPause() },
                                    onNext = { meiloxPlayerConnection.seekToNext() },
                                )
                            } else {
                                Box(Modifier) { }
                            }
                    },
                )
                } // glasmio LocalGlasmioBackdrop
                } // BottomBarToneTheme
                } // LocalMeloXBackdrop
            }

            // 「听歌识曲」就地弹层：与私信同一层，但不切 tab —— 关闭即退回打开它的页面。
            // 它是一整页（自绘不透明背板），所以走满宽推入/弹出；纯淡入淡出在这层读起来
            // 就是「啪一下换掉了」，等于没有动画。
            AnimatedVisibility(
                visible = recognitionVisible,
                enter = meloXPageEnter(veilColor = MaterialTheme.colorScheme.background),
                exit = meloXPageExit(),
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(if (listDetailMode) 0.5f else 1f)
                    .align(Alignment.TopEnd)
                    .zIndex(15f),
            ) {
                Box(
                    Modifier.fillMaxSize().meloXPageSlideGeometry(
                        settled = transition.currentState == transition.targetState,
                    ),
                ) {
                    BackHandler { recognitionVisible = false }
                    MeloXRecognitionOverlay(onBack = { recognitionVisible = false })
                }
            }

            // ✅✅✅ 2026-11-25 22:5x —— **meilox BottomSheet 三槽正式接线**（第二次，这次具备前置条件）。
            //
            //   21:15 曾整体回退，原因是缺 `PlayerTransitionGlass` + `PlayerSheetGlassMorphRenderer`
            //   这一整层「录制画面重放」，导致：迷你栏玻璃被 48dp 盒子裁掉 / 松手瞬关 / 拖动黑屏。
            //
            //   22:25 已把 glasmio 升级到 v0.1.4 并重打 4 个本地 AAR（`melox-glasmio-upgrade-v014`），
            //   22:45 已把两个渲染器移植进 `ui/player/sheet/`（two-rate 光学阶段降级为 null）。
            //   现在 meilox 的自洽闭环完整了：
            //     `recordPlayerContent(fullContent, warmWhileHidden=true)` 先把画面录进 layers，
            //     content 的 alpha 归零后由 `PlayerTransitionGlass` 在 sheet 的 Canvas 里重放 ⇒
            //     收起过程始终有画面，不再瞬关/黑屏。
            // 🔴🔴🔴 2026-11-27（用户：「迷你栏封面到播放页封面一镜到底，必须按 meilox 方法」）
            //
            //   **必须在这里（sheet 三槽之外）统一 provide**，这与 meilox `Player.kt:253-264` 一致：
            //     CompositionLocalProvider(
            //         LocalPlayerSheet provides sheetLayers,
            //         LocalPlayerArtwork provides artwork,      ← 三端共用同一个 painter
            //         …
            //     ) { Box(fillMaxSize){ 播放页; PlayerSheetArtworkOverlay(sheetLayers) } }
            //
            //   ⚠⚠ 此前 `LocalPlayerArtwork` 只 provide 在 `collapsedContent` lambda **内部**，
            //   于是只有迷你栏自己读得到；`content`（播放页封面）与 `PlayerSheetArtworkOverlay`
            //   读到的都是 null ⇒ overlay 第一行 `if (painter == null) return` 直接退出，
            //   一镜到底**在任何配置下都不可能生效**。这是本次修复的关键前置。
            //
            //   pinned 口径：三端（迷你栏 / 播放页 / overlay）必须拿到**同一份**
            //   `Pair<url, Painter>`，否则 `sharesArtwork` 的 `artworkSourceAvailable`
            //   与 overlay 的实际绘制会分叉。
            com.lladlam.melox.ui.player.meilox.ProvideMeiloxArtwork(playbackState.artworkUrl, playerSheetLayers) {
                // meilox `Player.kt:265` 同构：Box 包住「sheet + overlay」，两者是兄弟。
                androidx.compose.foundation.layout.Box(
                    (if (passPlayerInput) closingInput.outer else Modifier)
                        .fillMaxSize().zIndex(if (fullPlayerVisible) 20f else 0f),
                ) {
                // 🔴🔴 2026-12-12（用户：「选左，放在左半屏；选右，放在右半屏。底栏也这样修复」）：
                //   横屏分屏时**可见的迷你栏其实是 sheet 的 collapsedContent 画的那一份**
                //   （底栏 chrome 的 miniPlayer lambda 只是空壳，见下方 `Box(Modifier) { }`）。
                //   它的宿主 Box 原来只有 height + TopCenter ⇒ 宽度被内容 fillMaxWidth
                //   撑成整屏 ⇒ 底栏怎么收窄都带不动它（用户报「还是横跨一整条」）。
                //   ⇒ 按「迷你栏位置设置」把它约束成**半个屏幕宽**并贴对应半屏：
                //     选左 = 左半屏（右侧留半屏宽）、选右 = 右半屏（左侧留半屏宽）。
                //   竖屏（非分屏）与侧栏档保持两边 0 ⇒ 逐像素不变。
                val splitDockMiniWidth: androidx.compose.ui.unit.Dp
                val splitDockMiniSideStart: androidx.compose.ui.unit.Dp
                val splitDockMiniSideEnd: androidx.compose.ui.unit.Dp
                // ⚠ 判据必须用**容器真实尺寸**（与底栏 `chromeSplit` 同源），不能用
                //   `listDetailMode`（Configuration 口径）：转屏时 Configuration 可能晚 1~2 帧
                //   才回填，那一帧会漏判 ⇒ 迷你栏仍是整屏宽居中（实测截图复现）。
                // 🔴🔴 2026-12-13（用户：「补全侧边的实现」）：把判据拆成两层 ——
                //   `splitChromeNow` = 只要横屏分屏就成立（**含侧栏档**），
                //   `splitDockNow`  = 仅 dock 档（nav 不在侧边）。
                //   侧栏档此前落在 `else` 分支（两边 padding 恒 0）⇒ 迷你栏横跨整屏、
                //   压在 72dp 侧栏胶囊上（真机截图实证）。半屏收窄对两种档位同义：
                //   选左 = 左半屏、选右 = 右半屏。
                // 🔴🔴 2026-12-13（用户：「关闭分屏模式的底栏，样式参考 meilox」）：
                //   **横屏 + 关闭分屏**（meilox 的横屏形态）：
                //     · 底部没有 tab 导航胶囊（tab 挪到顶部 `GlasmioTabBar`）
                //     · 迷你栏 = meilox `LandscapeMiniPlayer`（64dp 高、≤720dp、居中贴底）
                //   ⚠ 判据与 `splitChromeNow` 同源（窗口真实尺寸 + 同一个设置开关），
                //     转屏那一帧不会出现「分屏真值 + 非分屏真值」矛盾组合。
                val landscapeUnifiedNow = !MeloXSettingsRuntime.splitScreenEnabled &&
                    windowSizePx.width > windowSizePx.height
                val splitChromeNow = MeloXSettingsRuntime.splitScreenEnabled &&
                    windowSizePx.width > windowSizePx.height
                val splitSideRailNow = splitChromeNow &&
                    MeloXSettingsRuntime.splitNavigationPosition.isSideRail
                val splitDockNow = splitChromeNow &&
                    !MeloXSettingsRuntime.splitNavigationPosition.isSideRail
                if (splitChromeNow) {
                    splitDockMiniWidth = if (windowSizePx.width > 0) {
                        with(density) { (windowSizePx.width / 2).toDp() }
                    } else {
                        windowConfiguration.screenWidthDp.dp / 2
                    }
                    // 贴左 = 右侧留半个屏宽；贴右 = 左侧留半个屏宽。
                    // ⚠ 用 padding（改约束）而不是给宿主加 width —— 后者实测玻璃不画。
                    if (MeloXSettingsRuntime.splitMiniPlayerPosition.right) {
                        splitDockMiniSideStart = splitDockMiniWidth
                        splitDockMiniSideEnd = 0.dp
                    } else {
                        splitDockMiniSideStart = 0.dp
                        splitDockMiniSideEnd = splitDockMiniWidth
                    }
                } else {
                    splitDockMiniWidth = androidx.compose.ui.unit.Dp.Unspecified
                    splitDockMiniSideStart = 0.dp
                    splitDockMiniSideEnd = 0.dp
                }
                // 🔴 2026-12-13（用户：「关闭分屏模式的底栏，样式参考 meilox」）：
                //   横屏关分屏的迷你栏 = meilox `LandscapeMiniPlayer`：**限宽 720dp 居中**。
                //   实现必须走 padding（左右各留 (屏宽/2 − 360dp)）：给宿主加 width 会改变
                //   测量上下文 ⇒ `GlassSurface` 的玻璃采样整块跳过（本项目头号玻璃陷阱）。
                val landscapeBarSidePad: androidx.compose.ui.unit.Dp = if (landscapeUnifiedNow) {
                    val screenHalf = if (windowSizePx.width > 0) {
                        with(density) { (windowSizePx.width / 2).toDp() }
                    } else {
                        windowConfiguration.screenWidthDp.dp / 2
                    }
                    (screenHalf -
                        com.lladlam.melox.ui.player.meilox.MeloXLandscapeMiniBarMaxWidth / 2)
                        .coerceAtLeast(0.dp)
                } else {
                    0.dp
                }
                // 🔴 2026-12-12（用户：「当一左一右时，迷你栏要跟底栏对齐」）：
                //   横屏 dock 档 + 导航与迷你栏**不同边** ⇒ 两者各占半屏、并排落在屏幕底部，
                //   此时迷你栏必须与底栏**同一条底线**（见 `collapsedDragOffset` 的满额下沉）。
                //   同边（coupled）仍保持「叠在底栏上方」的旧行为，逐像素不变。
                // 🔴🔴 2026-12-13（用户：「当在同一侧，但一个在上，一个在下时，不要触发收缩」）：
                //   ⛔ 判据必须**按左右边（right）**区分，不能再用 `!=`（位置全等）。
                //   位置全等会把「同一侧但一个在上一个在下」（如 nav=BottomLeft + mini=TopLeft）
                //   误判成"不同边"，触发满额下沉 ⇒ 迷你栏被硬拉到底部与底栏对齐（= 收缩 bug）。
                //   「一左一右对齐」只适用于**左右分列**（right 不同），故用 `right !=`。
                val splitDockMiniOpposite = splitDockNow &&
                    MeloXSettingsRuntime.splitNavigationPosition.vertical == 1 &&
                    MeloXSettingsRuntime.splitNavigationPosition.right !=
                    MeloXSettingsRuntime.splitMiniPlayerPosition.right
                // 🔴🔴 2026-12-13（用户：「当在同一侧，但一个在上，一个在下时，不要触发收缩」）：
                //   同一侧（right 相同）但一个在上一个在下（vertical 不同）：迷你栏与底栏
                //   **物理分离**（一个贴顶、一个贴底），底栏收缩不该拖迷你栏下沉 ⇒
                //   让 `collapsedDragOffset` 完全不触发收缩下沉（sinkFraction = 0f）。
                val splitDockMiniSameSideSplit = splitDockNow &&
                    MeloXSettingsRuntime.splitNavigationPosition.right ==
                    MeloXSettingsRuntime.splitMiniPlayerPosition.right &&
                    MeloXSettingsRuntime.splitNavigationPosition.vertical !=
                    MeloXSettingsRuntime.splitMiniPlayerPosition.vertical
                // 🔴🔴 2026-12-13（用户：「迷你栏的侧边没有补全」）：
                //   迷你栏与导航**都在侧栏档**（Left / Right）⇒ 迷你栏由 chrome 层的
                //   竖排迷你栏（`MeloXSideMiniRail`）独占渲染，sheet 里这份横条必须压掉，
                //   否则同一屏出现两条迷你栏。判据与 `miniPlayer` lambda 里那个
                //   `miniSideRailNow` 完全同源（窗口真实尺寸 + 两个位置设置）。
                val miniSideRailNow = splitChromeNow &&
                    MeloXSettingsRuntime.splitNavigationPosition.isSideRail &&
                    MeloXSettingsRuntime.splitMiniPlayerPosition.isSideRail
                // A separate hit target behind the player, above the whole outgoing page.
                // Not clipped, scaled or translated with the moving glass. Also catches
                // gaps between controls after the animation has handed off to live views.
                if (passPlayerInput) {
                    Box(Modifier.fillMaxSize().zIndex(22f).then(closingInput.shield))
                } else if (fullPlayerVisible) {
                    Box(Modifier.fillMaxSize().zIndex(19f).pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    })
                }
                com.lladlam.melox.ui.player.sheet.MeloxBottomSheetPlayer(
                    state = playerSheetState,
                    layers = playerSheetLayers,
                    modifier = Modifier.fillMaxSize().zIndex(20f),
                    // 🔴 2026-12-09（用户：「引导界面点登录网易云后，登录界面会出现迷你栏」）：
                    //   迷你栏走 sheet 的 collapsedContent（独立于底栏 chrome 闸门），显示判据
                    //   `hasMedia && !isDismissed`。引导流程 finishOnboarding() 把 onboardingPage
                    //   置 -1 并立即 launchNeteaseLogin() ⇒ 主 UI 开始渲染，而 hasMedia 被 Service
                    //   的 restorePersistedQueue（冷启动恢复上次队列）填成 true ⇒ 迷你栏在登录页
                    //   露出来，底栏却因登录页不在 pageKeepsChrome 白名单而不出现。
                    //   ⇒ 登录详情页打开 OR 引导页期间压掉迷你栏本体，与底栏行为对齐。
                    //   ⚠ 只压迷你栏本体（collapsedContent），不碰展开态播放页 / 底栏 chrome。
                    // 🔴 2026-12-10（材质验证期 · 临时）：迷你栏已搬进底栏 embed 槽，这里**临时强制
                    //   true** 压掉 sheet collapsedContent 那份，让 embed mini 独占显示、排除双份重叠
                    //   干扰材质判读。验证 embed 玻璃材质 OK 后，按「转场如何接线」的决定回填本判据。
                    //   ⚠ 副作用：sheet mini 不组合 ⇒ miniContent 转场录制源暂空 ⇒ 打开播放页转场
                    //     会黑屏/丢画面 —— 这是本步**已知且接受**的代价，专测 embed 静态材质。
                    hideMiniBar = onboardingPage >= 0 || (miniSideRailNow && playbackState.hasMedia) || detailPaneState.pages.any { page ->
                        page.intent.component?.className ==
                            "com.lladlam.melox.ui.account.MeloXNeteaseLoginActivity"
                    },
                    // 🔴 2026-12-12：横屏 dock 档迷你栏占半屏 + 按设置贴左/贴右 —— 通过
                    //   collapsedContent 里迷你栏自身的 padding 实现（见 `splitDockMiniSide*`）。
                    // 🔴🔴 2026-11-26 01:2x（稳态与转场兼得的最终方案）：
                    //   盒子高度 = 迷你栏 48dp + 上下各 31dp 余量（110dp）。
                    //   为什么不是 meilox 的 48dp：meilox 的收起槽只放**纯内容**（玻璃由
                    //   `PlayerTransitionGlass` 统一提供）；而 melox 的 `MeiloxMiniPlayer` **自带
                    //   `GlassSurface`**，它的高光/外扩阴影需要额外空间，48dp 盒子会把它裁掉
                    //   ⇒ 之前迷你栏「发白/发平/控件变淡」正是这个原因。
                    //   放大后：迷你栏自带玻璃可完整绘制 ⇒ 材质与底栏同源（同一个 GlassSurface
                    //   + 同一个 backdrop）✓；`miniContent` 也有内容可录 ⇒ 转场不丢画面 ✓。
                    //   ⚠ `collapsedDragOffset` 实测微调：-(110-48) 时内容底边仍低 14dp（压住底栏），
                    collapsedDragHeight = com.lladlam.melox.ui.player.MeloXMiniPlayerHeight,
                    // 🔴🔴 2026-11-26 14:0x（**实拍 meilox 之后**才定下的机制）
                    //   前面的两版都错，如实记录：
                    //     · 第一版：`tabBarCompactProgressState × 63dp` —— 用了**跟手**进度
                    //       ⇒ 用户一眼看出「机制不对，迷你栏不是页面跟手下移」；
                    //     · 第二版：整个撤成 `0.dp` —— 也错，meilox 收缩态**确实下沉**
                    //       （录屏 `com.neoruaa.meilox` 逐帧可见：迷你栏与底栏左右两个圆钮
                    //        落在**同一条水平线**上，三者拼成一条收缩态底栏）。
                    //   ⇒ 正确做法：**下沉要做，但驱动必须是弹簧**，不是滚动跟手量。
                    //     `miniChromeMotion.verticalProgress` 正是那根弹簧 ——
                    //     它由 `compact = tabBarMinimized`（布尔端点）经
                    //     `MiniPlayerChromeChannel.animateTo(spring)` 驱动，与底栏 morph
                    //     的 `compactAnimationState` 同参数（ζ=0.8, 2π/0.3），所以两栏同步落位。
                    //   ⚠ 用 `.value` 而不是 `by`：这个 lambda 只在布局期求值，零重组。
                    collapsedDragOffset = {
                        // ★★★ 2026-11-26 15:3x（最终定案）
                        //   ⛔ 禁止跟手（`tabBarCompactProgressState`）—— 用户两次明令。
                        //   ✅ 用 `miniChromeMotion.verticalProgress`：meilox 同一根弹簧通道，
                        //      与迷你栏宽度（horizontalProgress）、内容（contentProgress）同源。
                        //   下沉量标定（真机实测，历史）：
                        //     · 63dp（meilox `MiniPlayerInlineVerticalTravel`）→ 中心比圆钮**高** ~17dp
                        //     · 80dp → 中心比圆钮**低** ~5dp（用户反馈「偏下了」）
                        //     ⇒ 原取 **71dp**（63 + 8），目标两者中心对齐。
                        //   🔴 2026-11-28（底栏 morph 改「垂直中心固定」）：
                        //     底栏/迷你栏收缩态整体上移 8dp（chrome 根容器补偿），录制源必须
                        //     同源上移才不脱节 ⇒ 71 − 8 = **63dp**。此处 offset 正值是往下推，
                        //     上移即减小，故取 63 而非 79。
                        //   🔴 2026-12-10（用户：「加固迷你栏收缩态与两圆对齐，别换机就破」）：
                        //     ⛔ 不再写死 `* 63f`，改用公式化的 [MiniPlayerInlineVerticalTravel]
                        //     （`MeiloxMiniPlayerDims.kt`：`62/2 + 8 + 44 − 48/2` = 63dp，全部项引用
                        //     `MeloXNavExpandedHeight`/`MeloXNavBarBottomMargin`/圆钮直径真源）。
                        //     代入库值与 63dp **完全相等**，但改圆钮/展开高时下沉量
                        //     **自动联动重算**，垂直中心对齐换机不破。slot 期望 Dp ⇒ 直接
                        //     `travel * progress`（Dp × Float，此顺序无重载歧义）。
                        val sinkTravel = MiniPlayerInlineVerticalTravel
                        // 🔴🔴 2026-12-12（用户：「当一左一右时，迷你栏要跟底栏对齐」）：
                        //   底栏与迷你栏**各占半屏**时（横屏 dock 档 + 两者不同边），迷你栏不再
                        //   叠在底栏上方 ⇒ 它的「抬高 63dp 悬空」就变成了孤零零飘在半空、
                        //   与另一侧的底栏**不在同一条底线上**。
                        //   ⇒ 直接吃到满额下沉量 [sinkTravel]（= 收缩态与两圆对齐的同一标定值，
                        //     真机验证过「63dp 严格对齐」），让迷你栏落到与底栏**同一条底线**。
                        //   ⚠ 用 max 语义而不是相加：收缩态本身已吃 `verticalProgress → 1`，
                        //     再叠加会双重下沉、把迷你栏压进系统手势条。
                        val sinkFraction = when {
                            // 🔴 2026-12-13（用户：「关闭分屏模式的底栏，样式参考 meilox」）：
                            //   横屏关分屏 ⇒ 底部**没有 tab 导航胶囊**（tab 在顶部），
                            //   收起态锚点已按 meilox 贴底重算（见 `sheetBottomReservation`
                            //   的 `sheetLandscapeNoSplit` 分支）⇒ 这里**不再额外下沉**
                            //   （sink=0），否则会把 64dp 胶囊压出屏幕下沿。
                            landscapeUnifiedNow -> 0f
                            // 🔴🔴 2026-12-13（用户：「补全侧边的实现」）：
                            //   侧栏档（nav 在左/右边缘）⇒ 底栏是一条**竖柱**，迷你栏不可能
                            //   叠在它上方 ⇒ 水平迷你栏一律落到底部贴底（与 dock 档的
                            //   "底栏不在它正下方"同一口径）。迷你栏自身选顶部档（Top*）
                            //   时由下面的 `miniTopAnchor` 负责，这里不下沉。
                            splitSideRailNow &&
                                MeloXSettingsRuntime.splitMiniPlayerPosition.vertical != -1 -> 1f
                            // 🔴🔴 2026-12-13（用户：「当在同一侧，但一个在上，一个在下时，
                            //   不要触发收缩」+「下面那个栏过渡抬高，你要优化」
                            //   +「其他模式还会出现，如选择右上」）：
                            //   **迷你栏在底部档（vertical==1）且底栏不在它正下方**
                            //   （nav != mini）⇒ 迷你栏就该落到底部贴底。
                            //   ⛔ 不能停在「展开态叠放底栏」的悬空位（比贴底高 63dp，
                            //   用户看到的就是"下面那个栏被抬高/悬空在屏幕中间"）。
                            //   本判据一次性覆盖所有"底栏不在迷你栏下方"的组合：
                            //     · 一左一右（BottomLeft + BottomRight）
                            //     · 同侧一上一下（TopLeft + BottomLeft）
                            //     · 对角（TopRight + BottomLeft / BottomRight + TopLeft …）
                            //   ⇒ 恒定满额下沉，且**不随收缩弹簧变化**（不走 verticalProgress）
                            //     ⇒ 收缩态也不触发下沉动画，迷你栏稳定贴底。
                            splitDockNow &&
                                MeloXSettingsRuntime.splitMiniPlayerPosition.vertical == 1 &&
                                MeloXSettingsRuntime.splitNavigationPosition !=
                                MeloXSettingsRuntime.splitMiniPlayerPosition -> 1f
                            // 同边叠放（coupled，nav==mini）：吃收缩弹簧，逐像素保持旧行为。
                            else -> miniChromeMotion.verticalProgress.value.coerceIn(0f, 1f)
                        }
                        // 一左一右时再补 [SplitBottomDockMiniAlignExtra]：满额下沉 63dp 只对齐
                        // 「收缩态两圆」，而底栏胶囊（48dp）玻璃底边还要低 11dp（真机实测）。
                        // 🔴🔴 2026-12-13（用户：「其他模式还会出现，如选择右上」）：
                        //   顶部档（mini=TopLeft/TopRight）迷你栏应**贴顶**，而 sheet 的
                        //   collapsedContent 宿主是按底部模型算 y 的。sheet 内部 offset y =
                        //     (expandedBound - collapsedBound) + collapsedDragOffset
                        //   ⇒ 要把它锚到顶部（y = sheetTopReservation），
                        //     collapsedDragOffset = sheetTopReservation − (expandedBound − collapsedBound)。
                        //   ⚠ expandedBound = sheetScreenHeight，collapsedBound =
                        //     MeloXMiniPlayerHeight + sheetBottomReservation（与下方 state 创建同源）。
                        val miniTopAnchor = splitChromeNow &&
                            MeloXSettingsRuntime.splitMiniPlayerPosition.vertical == -1 &&
                            (MeloXSettingsRuntime.splitNavigationPosition !=
                                MeloXSettingsRuntime.splitMiniPlayerPosition || splitSideRailNow)
                        if (miniTopAnchor) {
                            sheetTopReservation - (
                                sheetScreenHeight - (
                                    com.lladlam.melox.ui.player.MeloXMiniPlayerHeight +
                                        sheetBottomReservation
                                    )
                                )
                        } else {
                            // 🔴🔴 2026-12-13（用户：「间距没算好，下面那个栏沉底了」）：
                            //   ⛔ 不要再在这里补「底栏占位」或任何 dp 常量 —— 实测
                            //   `collapsedDragOffset` 在这条路径上不是连续量（40dp→底距 39dp、
                            //   45dp→底距 4dp，中间跳变 = 锚点吸附）。
                            //   ✅ 贴底改由 `sheetBottomReservation` 的横屏分支直接标定
                            //   （见 `sheetLandscapeNoSplit`），此处保持 0。
                            sinkTravel * sinkFraction +
                                if (splitDockMiniOpposite) SplitBottomDockMiniAlignExtra else 0.dp
                        }
                    },
                    // 转场玻璃采样的底图（melox 的 chrome backdrop）。
                    transitionBackdrop = glasmioChromeBackdrop,
                    onDismiss = closePlayer,
                    // 全屏态左右滑切歌（meilox `onHorizontalSwipe` 语义；收起态不接管）。
                    // ⚠ 判据用上面的 `sheetCollapsedForSwipe`（derived），⛔ 不要改回裸读
                    //   `playerSheetState.isCollapsed` —— 那会让本 scope 逐帧重组。
                    onHorizontalSwipe = if (sheetCollapsedForSwipe) null else stableHorizontalSwipe,
                    // 🔴🔴🔴 2026-11-27（**交接特性**：标题要的"明显看到交接到播放页背景"）
                    //   meilox 把播放页背景放在 `backgroundContent`（画在转场玻璃之上、content 之下），
                    //   其 alpha = `playerBackgroundAlpha(sheet.motionProgress)` = easeInCubic(p/0.99)
                    //   （`FluidBackground.kt:78` + `PlayerSheetMotion.kt:45`）
                    //   ⇒ **从 p=0 就开始淡入**，把转场玻璃逐帧交接给播放页背景。
                    //   我们原来这里的 `backgroundContent = { }` 是空的，背景挤在 content 内，
                    //   只能跟 `playerContentAlpha`（p≥0.3 起）⇒ 转场前半段只有灰玻璃罩首页。
                    //   ⚠ 背景层已**整块**搬到 `MeloXPlayerBackgroundLayer`（含黑兜底/layerBackdrop），
                    //     不能只搬视觉分支，否则 layerBackdrop 录到黑底、迷你栏玻璃变黑。
                    backgroundContent = {
                        val auditCtx = androidx.compose.ui.platform.LocalContext.current
                        val layers = com.lladlam.melox.ui.player.sheet.LocalPlayerSheet.current
                        if (layers != null) {
                            androidx.compose.foundation.layout.Box(
                                androidx.compose.ui.Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        // 绘制期读，零重组（meilox `FluidBackground.kt:78` 同款）。
                                        alpha = com.lladlam.melox.ui.player.sheet.playerBackgroundAlpha(
                                            layers.motionProgress.coerceIn(0f, 1f),
                                        )
                                        // ★★★ 2026-12-03 13:2x **对齐 meilox（默认开启）**：
                                        //   meilox `FluidBackground.kt:78` / `:284` 两处背景层用的就是
                                        //   `compositingStrategy = ModulateAlpha` + `alpha = playerBackgroundAlpha(p)`，
                                        //   注释原话：「Presentation fades outside the recording so glass
                                        //   samples the full mesh.」
                                        //   我们原来只写 alpha（走离屏 saveLayer）⇒ 本层的父显示列表会被
                                        //   玻璃背板按 7 块 tile 各画一遍 ⇒ 每帧 7 条
                                        //   `alpha caused saveLayer 1080x2340`（一次转场 ~50 张全屏离屏纹理，
                                        //   实测逐帧 atrace + 本层自报确认）。meilox 转场同类离屏层是 0 张。
                                        //   ⇒ 改成 meilox 的写法，既去掉那 7 张/帧，也与它的观感逐帧对齐
                                        //     （半开态两边都能看到首页内容透出，见 tmp/mlx_half.png vs hs_mod1.png）。
                                            compositingStrategy =
                                                androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                                    },
                            ) {
                                com.lladlam.melox.ui.player.MeloXPlayerBackgroundLayer(
                                    state = playbackState,
                                    page = com.lladlam.melox.ui.player.MeloXNowPlayingPage.Artwork,
                                    progress = { layers.motionProgress },
                                    backdrop = playerControlBackdrop,
                                )
                            }
                        }
                    },
                    // 🔴🔴🔴 2026-11-26 02:2x（对齐 meilox 的最终方案）：
                    //   meilox `MainActivity.kt:1908-1915` 在 `BottomSheetPlayer` 外层 provide 了
                    //     `LocalGlassBackdrop provides backdrop`
                    //     `LocalMiniPlayerAppearance provides pageDarkAppearance`
                    //   我们此前缺 `LocalMiniPlayerAppearance`（为 null）⇒ `PlayerTransitionGlass`
                    //   走 `LocalGlassColors.current`（melox 配色）而非 meilox 的 `defaultGlassColors`
                    //   ⇒ **这就是「材质跟底栏不一样」的真正根源**（不是双层玻璃、不是盒子裁剪）。
                    //   ⇒ 迷你栏回到 collapsedContent（保住转场），并在这里 provide
                    //     `LocalMiniPlayerAppearance`，让迷你栏与转场玻璃都用 meilox 配色。
                    collapsedContent = { gestures ->
                        // 🔴 2026-11-26 02:2x（研究实证后简化）：
                        //   明暗由两处**根修**统一负责，这里不再自己 provide 明暗：
                        //     ① `MeloXTheme.kt:194` 根部 provide `LocalGlassColors`
                        //        = `defaultGlassColors(darkTheme, primary)`（等价 meilox MainActivity:653）；
                        //     ② `MeloxBottomSheetPlayer.kt` 内统一 provide
                        //        `LocalMiniPlayerAppearance = LocalGlassColors.current.isDark`，
                        //        覆盖 `PlayerTransitionGlass` / `PlayerSheetRenderer` 的读取点。
                        //   ⚠ 这里**只能** provide meilox 包那份 `LocalMiniPlayerAppearance`
                        //     （`MeiloxMiniPlayer.kt:107` 与 `PlayerSheetLocals.kt:28` 是两个不同的
                        //      局部变量，迷你栏本体读前者）——之前 provide 错了 local，
                        //      所以 `appearance == null` 分支永远成立、既不切主题也不切配色。
                        androidx.compose.runtime.CompositionLocalProvider(
                            com.lladlam.melox.ui.player.meilox.LocalMiniPlayerAppearance provides
                                io.github.neoruaa.glasmio.core.LocalGlassColors.current.isDark,
                            // 🔴🔴🔴 2026-11-26 14:5x（**实拍 meilox + 逐帧测量**后修正机制）
                            //   ⛔ 这里曾经 provide `LocalMiniPlayerChromeMotion provides miniChromeMotion`，
                            //      而 `miniChromeMotion` 的 `compact` 入参是**布尔** `tabBarMinimized`。
                            //      真机实测的后果：滚动时**底栏收缩了、迷你栏没反应** ——
                            //      因为底栏吃的是 `tabBarCompactProgress`（跟手连续值，`MeloXApp`
                            //      L357），而迷你栏吃的是另一条布尔端点弹簧，两者**不同源**。
                            //      实测数据：收缩态胶囊宽 125dp、内部 padding 恒 0
                            //      （`horizontalProgress` 一直是 0）⇒ 宽度变化全是"内容变少"的假象。
                            //   ⇒ 机制上**必须同源**：不 provide chromeMotion（它退化为 null），
                            //     让 `MeiloxMiniPlayer` 内部三个 progress 全部回退到入参
                            //     `compactProgress=tabBarCompactProgressState` —— 与底栏同一根曲线、
                            //     同一个滚动进度，滚动多少缩多少。
                            //   ⚠ `MeiloxMiniPlayer` 的读法是
                            //      `chromeMotion?.horizontalProgress ?: compactProgress`，
                            // ★★★ 2026-11-26 15:3x（**最终定案：完全复刻 meilox 链路**）
                            //   meilox 的收缩进度来源（源码追踪 + 实拍录屏双向确认）：
                            //     `MainActivity.kt:1919  compactMiniPlayerProgress = motion.contentProgress`
                            //     `MainActivity.kt:854   motion = rememberMiniPlayerChromeMotion(
                            //                               compact = shouldCompactMiniPlayer, …)`
                            //   ⇒ 收缩进度 = `MiniPlayerChromeMotion.contentProgress`，
                            //     由**布尔端点**（`shouldCompactMiniPlayer` ≡ 本项目 `tabBarMinimized`）
                            //     经 .3s 弹簧驱动 —— **不是滚动跟手量**（用户两次明令禁止跟手）。
                            //   ⇒ 必须 provide `LocalMiniPlayerChromeMotion`：组件内部三个 progress
                            //     全走 `chromeMotion?.xProgress ?: 入参`，provide 后才真正生效。
                            com.lladlam.melox.ui.player.sheet.LocalMiniPlayerChromeMotion provides miniChromeMotion,
                            com.lladlam.melox.ui.player.sheet.LocalMiniPlayerChromeHint provides miniPlayerChromeHint,
                            com.lladlam.melox.ui.player.meilox.LocalMeiloxPlayerConnection provides meiloxPlayerConnection,
                            // ⛔ 2026-11-27：`LocalPlayerArtwork` 已上移到 `MeloxBottomSheetPlayer`
                            //   **外层**统一 provide（见该调用点上方注释）。此处不能再 provide 一次：
                            //   · 这里的作用域只覆盖迷你栏 ⇒ 播放页封面与 overlay 读不到（一镜到底失效）；
                            //   · 而且会形成两个不同的 `Pair` 实例，令三端 painter 分叉。
                        ) {
                            // ⛔⛔ 2026-11-26 15:5x **第二次撤销 Box 方案（已彻底证伪）**：
                            //   两次实测（只 fillMaxWidth / fillMaxWidth+height）结果相同：
                            //   收缩态**玻璃材质消失，只剩文字叠在列表背景上**。
                            //   ⇒ 结论：不能在外层套任何新 Box 改变 `GlassSurface` 的测量上下文，
                            //     它的 backdrop 采样/渲染契约与测量上下文绑定。
                            //   ⇒ 宽度问题改在 `compactMiniPlayerHorizontalPadding` 内部解决
                            //     （解除 `coerceIn(maxWidth)` 对 padding 撑宽的夹取）。
                            com.lladlam.melox.ui.player.meilox.MeiloxMiniPlayer(
                                position = 0L,
                                duration = 0L,
                                // 🔴🔴🔴 2026-12-09 修正（**基础边距回归"与底栏同源"**）
                                //   本项目（melox）的拓扑与 meilox 不同：meilox 把基础边距放在
                                //   组件内的 `BottomBarHorizontalPadding`（=底栏同一个值）；
                                //   本项目则放在**外层**这一行 padding，组件内
                                //   `BottomBarHorizontalPadding` 必须为 0（见 MeiloxMiniPlayerDims.kt，
                                //   重复加会叠成 2×margin、迷你栏比底栏窄一圈）。
                                //   ⇒ 外层这里**不能再写死 dp**：之前写死 12.dp，是
                                //     `MeloXChromeHorizontalMargin` 还是 12 时代的旧值残留；
                                //     底栏已改 16dp 后，迷你栏外层仍 12dp ⇒ 比底栏长 2×4=8dp。
                                //   ⇒ 改成直接引用 `MeloXChromeHorizontalMargin`，与底栏永久同源：
                                //       展开态迷你栏宽 = 360 − 2×margin（== 底栏宽度）
                                //       收缩态圆-栏间距随 margin 平移不变（两侧恒对称）
                                modifier = Modifier
                                    // 🔴 2026-12-12（用户：「选左，放在左半屏；选右，放在右半屏」）：
                                    //   横屏 dock 档把迷你栏限制在对应半屏 —— 用 padding 收窄
                                    //   约束（贴左 = 右侧留半屏宽，贴右反之），不新增外层 Box、
                                    //   不改宿主 width（那两件事都会让 GlassSurface 不画玻璃）。
                                    //   竖屏 / 非 dock 档两边恒 0 ⇒ 逐像素不变。
                                    .padding(
                                        start = if (landscapeUnifiedNow) {
                                            landscapeBarSidePad
                                        } else {
                                            splitDockMiniSideStart
                                        },
                                        end = if (landscapeUnifiedNow) {
                                            landscapeBarSidePad
                                        } else {
                                            splitDockMiniSideEnd
                                        },
                                    )
                                    // 🔴 2026-12-13（meilox 横屏）：边距由 meilox 组件内部
                                    //   （start 12 / end 20）负责 ⇒ 外层归 0，⛔ 不能叠加
                                    //   （叠了会比 meilox 窄 2×margin，且 720dp 限宽失真）。
                                    .padding(
                                        horizontal = if (landscapeUnifiedNow) 0.dp
                                        else MeloXChromeHorizontalMargin,
                                    ),
                                backdrop = glasmioChromeBackdrop,
                                // 🔴 2026-12-06 毛玻璃档用 kyant0 引擎（与底栏 nav 胶囊同源），
                                //   喂底栏同一背板 `bottomChromeBackdrop` ⇒ 全表面高斯模糊 + 同款白纱。
                                kyantBackdrop = bottomChromeBackdrop,
                                // ★ 2026-11-26 15:3x：这个入参现在只是 **fallback**
                                //   （provide 了 `LocalMiniPlayerChromeMotion`，组件内部会优先读
                                //     `chromeMotion.contentProgress`）。保持「播放页展开 ⇒ 1」的语义
                                //   即可，不要再用它承载滚动进度。
                                // 🔴 2026-12-06 修复（正确性优化，但**不是** 30fps 的主因）：
                                //   `GlasmioBottomSheetState.isExpanded` 的 getter 是
                                //     `value == expandedBound && !isDragging && targetAnchor == expandedAnchor`
                                //   —— 内部直接读逐帧 `Animatable value`。在**组合期**调用它
                                //   = 订阅整条动画时间线：动画期每帧 `value` 变 ⇒ 本 scope 失效重组。
                                //   改用 derivedStateOf：内部照旧读 value，但**只在布尔结果翻转时**
                                //   才向下游通知。
                                //   ⚠ 实测结论（2026-12-06 EXP-R24）：改这一处**没有**消掉 content 槽
                                //   的逐帧重组（7→43 与改前一致），逐帧重组的驱动源另在他处（待查）。
                                //   保留本改动是因为它本身正确（避免组合期订阅逐帧 Animatable）。
                                compactProgress = androidx.compose.runtime.remember(playerSheetState) {
                                    androidx.compose.runtime.derivedStateOf {
                                        if (playerSheetState.isExpanded) 1f else 0f
                                    }
                                },
                                onClick = openPlayer,
                                onMoreClick = {},
                                // 🔴🔴 2026-12-16（用户：「歌词按钮和队列按钮，点击会进入对应的页」）：
                                //   打开播放页并把 page 落到对应子页。
                                //   ⚠ 顺序必须**先 requestPage 再 openPlayer**：播放页首次组合时
                                //     宿主消费意图 ⇒ 直接以目标页打开；反过来会先以 Artwork 打开、
                                //     再切一次页（肉眼一闪）。
                                //   ⚠ 通道是 `MeloXNowPlayingIntents`（2026-12-13 为这条迷你栏建的
                                //     意图口），宿主侧在本轮补上消费（`MeloXIOSNowPlayingSharedHost`）。
                                onLyricsClick = {
                                    com.lladlam.melox.ui.player.MeloXNowPlayingIntents.requestPage(
                                        com.lladlam.melox.ui.player.MeloXNowPlayingPage.Lyrics,
                                    )
                                    openPlayer()
                                },
                                onQueueClick = {
                                    com.lladlam.melox.ui.player.MeloXNowPlayingIntents.requestPage(
                                        com.lladlam.melox.ui.player.MeloXNowPlayingPage.Queue,
                                    )
                                    openPlayer()
                                },
                                gestureModifier = gestures,
                                // 🔴 2026-12-13（用户：「关闭分屏模式的底栏，样式参考 meilox」）：
                                //   横屏关分屏 ⇒ meilox 横屏专属迷你栏（64dp / ≤720dp /
                                //   上一首·播放·下一首·封面46·歌名歌手·歌词）。
                                landscapeBar = landscapeUnifiedNow,
                            )
                        }
                    },
                    content = {
                // 🔬 重组探针：content 槽最外层 scope（AnimatedVisibility 之前）。与槽内
                //   `content-lambda`（AnimatedVisibility 之后）二分：两者同步逐帧 ⇒ 整槽被父级
                //   （sheet 的 BoxWithConstraints）拖着重跑；仅 content-lambda 打 ⇒ AnimatedVisibility
                androidx.compose.runtime.SideEffect {
                }
                // 🔴🔴🔴 2026-11-27 重构（**单一状态源**）：原先是
                // `playerTransition.AnimatedVisibility(visible = { value -> value })` ——
                // 由废弃的 `SeekableTransitionState.currentState` 决定「播放页宿主是否组合」。
                // meilox 的口径：`BottomSheet` 的 content **永远组合**（开着不卸载），
                // 画不画由 `PlayerSheetRenderer` 的 recorder/replay 决定
                // （`layers.motionProgress` → alpha=0 时不绘制）。这里对齐：
                // 可见性恒 true，宿主常驻 composition ⇒ 收起/展开不再经 AV 卸载重挂，
                // sharedElement 的动画 scope 仍在（`AnimatedVisibilityScope` 只服务 API）。
                // ⚠ 这里在 `SharedTransitionScope` 作用域内 ⇒ 解析到的是
                //   `SharedTransitionScope.AnimatedVisibility(visible: Boolean, …)`
                //   （`visible: () -> Boolean` 的 lambda 重载并不存在于此作用域，写 lambda 编译不过）。
                AnimatedVisibility(
                    visible = true,
                    enter = EnterTransition.None,
                    exit = ExitTransition.None,
                    modifier = Modifier.fillMaxSize().zIndex(20f),
                ) {
                    val fullPlayerAnimatedVisibilityScope = this
                    // 🔬 重组探针：content 槽（AnimatedVisibility 内容 scope）每次重组打一条。
                    //   若转场期每帧都打 ⇒ 父级（本 content lambda 所在 scope）在逐帧重组并拖累宿主；
                    androidx.compose.runtime.SideEffect {
                    }
                    // ★★★ 2026-11-18 23:0x：**播放页转场宿主换成自绘 sheet 容器**
                    //   （meilox `PlayerSheetRenderer` 移植）。几何/缩放/圆角/alpha 全部
                    //   在 layout / draw 期求值 ⇒ 播放页子树零重组。
                    // ★★★ 2026-11-24（route b 落地）：宿主已迁入 SharedHost（meilox `BottomSheet`
                        //   同构），App 不再挂 MeloXPlayerSheetHost / BoxWithConstraints / 点按 Box，
                        //   只把 3 项几何/进度真值直传 SharedHost（下方 `sheetProgress` /
                        //   `screenCornerPx` / `glassBackdrop`）。
                        // 🔴 2026-12-06 B 方案：SharedHost 的 lambda 参数 remember 化。
                        //   strong skipping 只对**捕获值稳定**的 lambda 自动 memoize；下面这几个
                        //   都捕获了可变状态（selectedTab / selectedSource / playerArtworkPageUsesScale）
                        //   ⇒ 每次 content 槽执行都会产生新实例 ⇒ SharedHost 参数 equals 不成立
                        //   ⇒ 整棵宿主（主函数 1278 行）每帧重组（实测 anim 3~5ms/帧）。
                        val stableNavigateSearch: (String, MeloXSearchKind) -> Unit =
                            androidx.compose.runtime.remember(
                                selectedSourceId, selectedTab, detailPaneState, closePlayer,
                            ) {
                                { query, kind ->
                                    detailPaneState.clearPages()
                                    if (selectedSourceId.builtIn == null || selectedSourceId.builtIn == MusicSource.Netease) {
                                        MeloXSearchLaunchBus.post(query, kind)
                                    }
                                    selectedTab = AppTab.Search
                                    closePlayer()
                                }
                            }
                        val stableOpenPlaybackSettings: () -> Unit =
                            androidx.compose.runtime.remember(
                                selectedTab, selectedSource, hostContext, closePlayer,
                            ) {
                                {
                                    selectedTab = AppTab.Settings
                                    closePlayer()
                                    MeloXSettingsDetailActivity.launch(hostContext, "Playback", selectedSource)
                                }
                            }
                        val stableLocalMetadataChanged: () -> Unit =
                            androidx.compose.runtime.remember(playbackState) {
                                { playbackState.refreshCurrentLocalMetadata() }
                            }
                        val stableArtworkPageChanged: (Boolean) -> Unit =
                            androidx.compose.runtime.remember {
                                { playerArtworkPageUsesScale = it }
                            }
                        // ⚠ 这个也必须 remember：每次 content 槽执行都会新建实例，
                        //   同样会让 SharedHost 的参数 equals 不成立。
                        val stableOpenProgress: () -> Float =
                            androidx.compose.runtime.remember(playerSheetState) {
                                {
                                    if (playerSheetState.isDragging) 1f
                                    else playerSheetState.progress
                                }
                            }
                        // 🔴 R123（2026-12-08 实测否决）：R122 的「转场期内容降采样」已删除。
                        //   0.75 vs 1.0 四轮交替：lost 15.25 vs 15.0、max 66.3 vs 66.3
                        //   ⇒ **零收益**；而且外包一层 `Box + drawWithContent` 让基线本身
                        //   从 max 49.7/lost 9.8 退化到 max 66.3/lost 15.0 ⇒ 结构改动有成本。
                        //   结论：RT 的 26–45ms 不在「内容填充像素量」上，降采样这条路作废。
                        MeloXIOSNowPlayingSharedHost(
                            state = playbackState,
                            onDismiss = closePlayer,
                            onNavigateSearch = stableNavigateSearch,
                            onOpenPlaybackSettings = stableOpenPlaybackSettings,
                            onLocalMetadataChanged = stableLocalMetadataChanged,
                            // 🔴🔴🔴 2026-11-27 重构（**收起手势只由 meilox 驱动**）：
                            //   原先这里还接收 `onSeekCollapse(fraction)` / `onSettleCollapse(collapse)`
                            //   两个回调（宿主自研下拉手势的落点，分别 `snapTo` 与 `collapse/expand`）。
                            //   meilox 的 `PlayerSheetRenderer.sheetGestures` 已用
                            //   `state.dispatchRawDelta` + `state.performFling` 独家驱动同一个
                            //   `GlasmioBottomSheetState` ⇒ 两套同时存在 = 同一 state 两条时间线，
                            //   松手时互抢（用户报「下拉收起的收起动画不太对」）⇒ 两个回调整体删除。

                            sharedTransitionScope = sharedScope,
                            animatedVisibilityScope = fullPlayerAnimatedVisibilityScope,
                            playerControlBackdrop = playerControlBackdrop,
                            // 🔴🔴🔴 2026-11-27 **重构：单一状态源** —— sheetState 是唯一开合状态。
                            // 🔴🔴🔴 2026-11-27 **重构：单一状态源** —— sheetState 是唯一开合状态。
                            //   宿主内部不再接收 `closingIntent`/`transitionTargetOpen`（第二状态源
                            //   镜像），全部改由 sheet 单源派生：
                            //     · 收起方向   = `sheetState.targetAnchor == collapsedAnchor`
                            //     · 进度       = `openProgress` lambda（见下）
                            //   `animatedVisibilityScope` 仅保留给 sharedElement/sharedBounds。
                            //
                            // 🔴🔴🔴 2026-11-27（**修「下拉收起被看成缩小成迷你栏」**）：
                            //   拖拽期进度必须钉 1f —— meilox `playerClosingDragFrame(...)` 的
                            //   `morphProgress` 恒为 1f：页面**刚性下沉**、不缩、内容不淡出，
                            //   只被外壳裁切。「缩小成迷你栏」（`playerContainerRect` 那条）
                            //   只在点击退出 / 松手落定时才该出现。
                            //   而 `state.progress` 在拖拽期就随手指下降 ⇒ 宿主内容层按它淡出、
                            //   圆角按它坐平，视觉上就成了「越拖越像迷你栏」。
                            //   ⇒ 拖拽期给 1f；松手后（`isDragging=false`）回到 `state.progress`，
                            //   由 sheet 的 spring 收敛到迷你栏。
                            //   ⚠ 不用 renderer 的 `motionProgress`：那是绘制期（Canvas draw）写入的
                            //   `derivedStateOf`，在宿主组合期读会跨阶段读取 ⇒ 失效循环/卡死。
                            //   `isDragging` 是普通快照状态，组合期读安全。
                            sheetState = playerSheetState,
                            openProgress = stableOpenProgress,
                            // ⛔⛔ 2026-10-06 已回滚：这里曾传 `playerTransitionState.fraction` 给 host
                            //   让 `expansionProgress` 直算 —— **在根组合体读 `fraction` = 整个 App 订阅
                            //   转场动画的每一帧** ⇒ 一次点击即"全树每帧重组" ⇒ **App 卡死**（用户报
                            //   「一点击播放键就卡住」）。**严禁在此处（或任何外层 composable）读
                            //   `SeekableTransitionState.fraction`**；如确需直算，用 `() -> Float`
                            //   lambda 把读取限制在 host 内部。
                            onArtworkPageChanged = stableArtworkPageChanged,
                        )
                    }  // 闭合播放页 AnimatedVisibility
                },  // content
            )  // MeloxBottomSheetPlayer
            // 🔴🔴🔴 2026-11-27（用户：「封面一上拉就消失，出现的不是迷你栏那个」）            //
            //   **必须放在这里 —— sheet 的兄弟节点，不能在 `content` 槽里。**
            //   原因（读 `BottomSheet` 源码确认）：`content` 槽被包在
            //     `Box(graphicsLayer { alpha = if(active||expanded) 1f else 0f; clip = !visible })`
            //     + `clipPlayerRecordingHost(...)` 之内
            //   ⇒ 放进去的 overlay 会继承「收起态 alpha=0」「录制裁切」「content 的坐标变换」
            //   三重门控，结果就是：一上拉封面先**消失**（被 alpha/clip 掐掉），
            //   再冒出来的那张位置/尺寸都不对（在错坐标系里算的）——正是用户看到的现象。
            //
            //   meilox 的原始结构（`Player.kt:265-312`）：
            //     Box(Modifier.fillMaxSize()) {
            //         when (playerStyle) { …播放页… }
            //         PlayerSheetArtworkOverlay(sheetLayers)   ← 兄弟、排在最后
            //     }
            //   它和播放页同级、在 sheet 的**变形/裁切之外**，只受 `sharesArtwork` 门控。
            //   ⇒ 这里用同一个 Box 包住「sheet + overlay」，完全对齐 meilox。
                // ⚠⚠ 必须 `zIndex(21f)` > sheet 的 `zIndex(20f)`：
                //   fork 给 `MeloxBottomSheetPlayer` 加了 `zIndex(20f)`（meilox 没有这个），
                //   而 Compose 同级子节点按 zIndex 排序 ⇒ overlay 若用默认 0 会被
                //   **压在 sheet 底下**，症状正是：两端封面都已被 `sharesArtwork` 抑制，
                //   中间那张却看不见 ⇒ 「封面一上拉就消失，出现的不是迷你栏那个」。
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxSize().zIndex(21f),
                ) {
                    com.lladlam.melox.ui.player.sheet.PlayerSheetArtworkOverlay(playerSheetLayers)
                }
                }  // Box(fillMaxSize) = meilox Player.kt 的 Box
            }  // ProvideMeiloxArtwork

        }

        // 网易云登录已改为独立 Activity（MeloXNeteaseLoginActivity），走系统原生转场，
        // 与「设置 → 详情」这类页面完全一致；此处不再内嵌覆盖层。
        // 全局弹窗独立于左右栏导航，保持覆盖整个窗口。

        clipboardTarget?.let { target ->
            MeloXAppDialog(
                title = stringResource(R.string.app_clipboard_title),
                message = if (target is NeteaseClipboardTarget.Song) {
                    stringResource(R.string.app_clipboard_song)
                } else {
                    stringResource(R.string.app_clipboard_playlist)
                },
                onDismiss = onClipboardLinkConsumed,
                onConfirm = {
                    onClipboardLinkConsumed()
                    playerScope.launch {
                        val client = NeteaseLibraryClient(cookieProvider = { NeteaseSessionStore.readCookie(context) }, context = context.applicationContext)
                        val songs = withContext(Dispatchers.IO) {
                            runCatching {
                                when (target) {
                                    is NeteaseClipboardTarget.Song -> client.songDetailsBlocking(listOf(target.id))
                                    is NeteaseClipboardTarget.Playlist -> client.playlistDetailBlocking(target.id).songs
                                }
                            }.getOrDefault(emptyList())
                        }
                        PlaybackCommands.playAll(context, songs)
                    }
                },
            )
        }
        if (onboardingPage >= 0) {
            fun finishOnboarding() {
                MeloXSettingsPreferences.setBoolean(context, "onboarding_completed", true)
                onboardingPage = -1
                if (!MeloXSettingsPreferences.boolean(context, "appearance_picker_completed", false)) {
                    appearancePickerVisible = true
                }
                if (onboardingLoginRequested) launchNeteaseLogin(AppTab.Settings)
            }
            when (onboardingPage) {
                2 -> MeloXOnboardingLegalPage(
                    onAgree = {
                        MeloXSettingsPreferences.setString(context, "legal_consent_version", MELOX_LEGAL_VERSION)
                        MeloXSettingsPreferences.setLong(context, "legal_consent_at", System.currentTimeMillis())
                        if (cloudControlChoicePending) onboardingPage = 3 else finishOnboarding()
                    },
                    onDecline = { (hostContext as? Activity)?.finish() },
                    onOpenProject = {
                        runCatching {
                            hostContext.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/MeloX-Third/MeloX-Android")),
                            )
                        }
                    },
                )
                0 -> MeloXOnboardingWelcomePage(
                    onContinue = { onboardingPage = 1 },
                    onLicenses = {
                        runCatching {
                            hostContext.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/MeloX-Third/MeloX-Android/blob/main/README.md#credits"),
                                ),
                            )
                        }
                    },
                )
                1 -> MeloXOnboardingAccountPage(
                    isLoggedIn = neteaseSession.isLoggedIn,
                    nickname = neteaseSession.profile?.nickname,
                    avatarUrl = neteaseSession.profile?.avatarUrl,
                    onLogin = {
                        onboardingLoginRequested = true
                        onboardingPage = 2
                    },
                    onFinish = {
                        onboardingLoginRequested = false
                        onboardingPage = 2
                    },
                )
                else -> MeloXOnboardingCloudPage(
                    onReject = {
                        MeloXRemoteConfigConsent.reject(context)
                        playerScope.launch { MeloXRemoteConfigRuntime.clearCache(context) }
                        cloudControlChoicePending = false
                        finishOnboarding()
                    },
                    onAccept = {
                        MeloXRemoteConfigConsent.accept(context)
                        MeloXRemoteConfigRuntime.initializeAndRefresh(context, BuildConfig.VERSION_CODE, force = true)
                        cloudControlChoicePending = false
                        finishOnboarding()
                    },
                )
            }
        }
        if (onboardingPage < 0 && !cloudControlChoicePending && forcedUpdate == null && appearancePickerVisible) {
            fun selectAppearance(appearance: MeloXPageAppearance) {
                MeloXSettingsPreferences.setString(context, "page_appearance", appearance.name)
                MeloXSettingsRuntime.pageAppearance = appearance
                MeloXSettingsPreferences.setBoolean(context, "appearance_picker_completed", true)
                appearancePickerVisible = false
            }
            MeloXAppearancePickerPage(
                onSelectMeloX = { selectAppearance(MeloXPageAppearance.MeloX) },
                onSelectAppleMusic = { selectAppearance(MeloXPageAppearance.Sonify) },
            )
        }
        if (onboardingPage < 0 && cloudControlChoicePending) {
            MeloXOnboardingCloudPage(
                onReject = {
                    MeloXRemoteConfigConsent.reject(context)
                    playerScope.launch { MeloXRemoteConfigRuntime.clearCache(context) }
                    cloudControlChoicePending = false
                },
                onAccept = {
                    MeloXRemoteConfigConsent.accept(context)
                    MeloXRemoteConfigRuntime.initializeAndRefresh(context, BuildConfig.VERSION_CODE, force = true)
                    cloudControlChoicePending = false
                },
            )
        }
        // 🔴 2026-12-13（用户：「去除更新弹窗」）：普通版本更新弹窗已移除，
        //   只剩下面这条**安全强制更新**（`forcedUpdate`，默认不触发）。
        forcedUpdate?.takeIf {
            onboardingPage < 0 && !cloudControlChoicePending &&
                !appearancePickerVisible && pendingRemoteNotice == null
        }?.let { release ->
            MeloXUpdateDialog(
                release = release,
                downloadAvailable = release.apkUrl != null,
                forced = true,
                securityMessage = remoteConfigStatus.config.securityUpdate.message,
                onLater = {},
                onConfirm = {
                    playerScope.launch {
                        // Forced updates always use the complete APK, never a delta patch.
                        openUpdateTarget(context, release)
                    }
                },
            )
        }
        pendingRemoteNotice?.takeIf {
            onboardingPage < 0 && !cloudControlChoicePending && !appearancePickerVisible
        }?.let { notice ->
            LaunchedEffect(notice.id, notice.frequency) {
                MeloXRemoteNoticeStore.markShown(context, notice)
            }
            MeloXRemoteNoticeDialog(
                notice = notice,
                onAcknowledge = { pendingRemoteNotice = null },
            )
        }
        // ── 冷启动管线预热（2026-10-19）────────────────────────────────────────
        //   清数据冷启动后**第一次**开播放页会掉 1~3 帧，真凶是 Adreno 驱动在
        //   RenderThread 上同步编译新 pipeline（日志：142 次 `Pipeline create failed`，
        //   UI 线程 lateness p50 0.25ms 完全无辜）。这里在首屏落定后用一小块不可见
        //   玻璃把最贵的那几族 pipeline 提前编掉。详见 `MeloXGlassPipelinePrewarm`。
        //   ⚠ 放在兄弟序列**最后** = z 序最上：HWUI 不做遮挡剔除，但不必赌。
        MeloXGlassPipelinePrewarm()
        // ── 冷启动播放页 pipeline 预热（2026-12-06 第 21 轮）─────────────────────
        //   真冷启动后**第一次**展开播放页，RenderThread 同步编译 26 个 Skia pipeline
        //   / 约 192ms（单个最大 16.9ms）= 用户感知的「第一次开播放页卡一下」。
        //   实测第 2/3 次展开 0 个 / 0ms ⇒ 只要在用户看不到的时候真实渲染一次就永久消除。
        //   ⚠ 画假内容的预热（alpha 0.01 / alpha 1 / 主帧直绘 / AGSL 专项）试了 4 种
        //     全部无效：这 26 个变体由播放页特有的绘制栈产生，无法复刻。
        //   ⇒ 这里用遮罩盖住、程序化真实展开→收起一次。详见 `MeloXPlayerSheetColdPrewarm`。
        // 🔴🔴🔴 2026-12-09 合并遮罩：shader 预热 + 队列恢复统一由本函数覆盖，
        //   三个条件（队列落定 / 预热跑完 / 取色延迟）都完成才揭开，时长事件驱动非固定。
        com.lladlam.melox.ui.player.MeloXPlayerSheetColdPrewarm(
            sheetState = playerSheetState,
            hasMedia = playbackState.hasMedia,
        )
        // ★ 2026-12-13（适配上游 0.8.0）：不能用 `BuildConfig.DEBUG` —— debugPerf 是
        //   `isDebuggable = false` 的优化版，DEBUG 恒为 false，于是「设置里打开浮层却
        //   什么都不显示」。`PERF_OVERLAY` 只在 debug / debugPerf 两个变体里置 true。
        if (BuildConfig.PERF_OVERLAY && MeloXSettingsRuntime.performanceOverlayEnabled) {
            MeloXPerformanceOverlay()
        }
      }
    }
}

/**
 * 弹窗动作按钮的最小宽度。内容自适应宽度时用它保底，让「取消/确定」这类两字标签
 * 仍然看起来是一对等宽按钮，而不是缩成两个小圆点。
 *
 * ⚠ 2026-09-26 由 112dp 缩到 96dp：320dp 屏上「稍后再说 / 登录网易云音乐」这对
 *   组合内容宽度约 250dp（7 字 CJK ≈ 105dp），加 10dp 间距后总宽 250dp；
 *   若按钮保底 112dp，Row 就超出内容区（320−40−36=244dp）⇒ Text 被迫换行。
 *   缩到 96dp 之后总宽 222dp 稳落进 244dp，两个按钮各自再按内容撑开，视觉不变。
 */
private val DialogActionButtonMinWidth = 96.dp

@Composable
private fun MeloXAppDialog(
    title: String,
    message: String,
    dismissLabel: String = stringResource(R.string.action_cancel),
    confirmLabel: String = stringResource(R.string.app_confirm),
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    MeloXAlertDialog(visible = true, onDismiss = onDismiss, title = title) { close ->
        Text(
            message,
            modifier = Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.64f),
        )
        // ⚠ 不能平分：平分后每个按钮只有 ~129dp（内容区 97dp），6 个 CJK 字的标签
        //   （「登录网易云音乐」17sp ≈ 102dp）会被挤成两行。改为按各自文字自适应宽度、
        //   整组居中，widthIn 只保底 —— 「取消/确定」「稍后/下载 APK」这类短标签仍是等宽。
        // ⚠ 2026-09-26 追加跨设备防护：Text 强制单行 + Ellipsis。不同 CJK 字体
        //   （Noto Sans CJK vs PingFang SC vs 厂商字）对同一字符串的 em 宽度可能差 5~8%，
        //   保底宽度再紧就会换行。单行 + 溢出省略号是**跨字体一致**的降级 ——
        //   比「悄悄换两行、把 Row 撑高、破坏面板高度」的默认行为可预测得多。
        Row(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 18.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            MeloXGlassButton(
                onClick = { close(onDismiss) },
                modifier = Modifier.widthIn(min = DialogActionButtonMinWidth),
                style = MeloXGlassButtonStyle.Plain,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) { Text(dismissLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.width(10.dp))
            MeloXGlassButton(
                onClick = { close(onConfirm) },
                modifier = Modifier.widthIn(min = DialogActionButtonMinWidth),
                style = MeloXGlassButtonStyle.BorderedProminent,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) { Text(confirmLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/**
 * Resolve the preferred GitHub route, then open it with an explicit
 * NEW_TASK. The old code swallowed ActivityNotFoundException, which looked
 * exactly like "the button does nothing" on some OEM launchers.
 */
private suspend fun openUpdateTarget(context: android.content.Context, release: MeloXRelease) {
    val target = withTimeoutOrNull(10_000) {
        runCatching { MeloXUpdateClient(context).downloadUrl(release) }.getOrNull()
    } ?: release.apkUrl ?: release.pageUrl
    fun launch(url: String): Boolean = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)
    var launched = launch(target)
    if (!launched && target != release.pageUrl) {
        launched = launch(release.pageUrl)
    }
    if (!launched) {
        Toast.makeText(context, "无法打开下载链接，请在浏览器访问 ${release.pageUrl}", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun MeloXUpdateDialog(
    release: MeloXRelease,
    downloadAvailable: Boolean,
    forced: Boolean,
    securityMessage: String?,
    onLater: () -> Unit,
    onConfirm: () -> Unit,
) {
    // Capped to the safe drawing area: a long release note scrolls inside the
    // panel instead of pushing the buttons off screen.
    MeloXAlertDialog(
        visible = true,
        dismissEnabled = !forced,
        onDismiss = onLater,
        title = if (forced) "必须更新" else stringResource(R.string.app_update_found, release.version),
        maxHeightFraction = 0.92f,
    ) { close ->
        if (forced) {
            Text(
                securityMessage?.takeIf(String::isNotBlank)
                    ?: "此版本包含严重安全问题，必须更新后才能继续使用。",
                modifier = Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.error,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(top = 10.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (release.name.isNotBlank()) {
                Text(
                    release.name,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (release.notes.isNotBlank()) {
                Text(
                    release.notes,
                    modifier = Modifier.padding(top = if (release.name.isNotBlank()) 8.dp else 0.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .64f),
                    lineHeight = 21.sp,
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            if (!forced) {
                MeloXGlassButton(
                    onClick = { close(onLater) },
                    modifier = Modifier.widthIn(min = DialogActionButtonMinWidth),
                    style = MeloXGlassButtonStyle.Plain,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) { Text(stringResource(R.string.app_update_later), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.width(10.dp))
            }
            MeloXGlassButton(
                onClick = { if (forced) onConfirm() else close(onConfirm) },
                modifier = Modifier.widthIn(min = DialogActionButtonMinWidth),
                style = MeloXGlassButtonStyle.BorderedProminent,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    if (downloadAvailable) {
                        if (forced) "下载完整 APK" else stringResource(R.string.app_update_download)
                    } else stringResource(R.string.app_update_view),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MeloXSectionShell(
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 48.dp),
    ) {
        Text(
            text = title,
            fontSize = 36.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = subtitle,
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
        )
    }
}

/**
 * 展开态下底栏 nav 胶囊的高度与搜索键边长 —— 同一个设计基准（360dp 屏）。
 * 收缩态对应 [ChromeCompactSize]。两处必须同源，否则展开态会出现
 * 「胶囊比邻居高一截」的错位。
 *
 * 🔴 2026-12-13（用户：「弄底栏的上滑动效，还有距离屏幕的边距，按照液态玻璃模式来对齐」）：
 *   57dp → **直接引用液态档的 [MeloXNavExpandedHeight]**（62dp）。
 *   之前两档各写一个数（毛玻璃 57/46、液态 62/48），切换材质时底栏会整体长高/缩矮 5dp，
 *   收缩圆也大小不一。现在**同源引用**，改一处两档一起动。
 *   ⚠ 62dp 是 glasmio 库的官方高度（也是它 `scaleY` 恒为 1 的前提），不是随手调的。
 */
private val ChromeExpandedSize = MeloXNavExpandedHeight

/**
 * 收缩态下底栏 nav 胶囊的高度与搜索键边长。
 *
 * ⚠ 这两个常量只服务**老引擎底栏**（本文件 2973 行的 `navHeight` 弹簧等）。
 *   竖屏 glasmio 底栏（`MeloXGlasmioOfficialChrome`，2752 行调用）**不传**
 *   `expandedHeight`/`compactSize`，用的是组件自己的默认
 *   `MeloXNavExpandedHeight=62dp` / `MeloXNavCompactHeight=48dp`。
 *
 * 🔴 2026-12-13（用户：「上滑动效 + 距屏幕边距按液态玻璃模式对齐」）：
 *   46dp → **直接引用液态档的 [MeloXNavCompactHeight]**（48dp）⇒ 收缩圆两档等大，
 *   上滑收缩后的落点形态（直径、中心抬升量）也完全一致。
 *   ⚠ 老引擎的 `dropStage` 容器终点仍写 56dp（= 48 + 8dp 呼吸），别跟着改成 48。
 */
private val ChromeCompactSize = MeloXNavCompactHeight

/**
 * 横屏双栏「底部档」（左下/右下）时 nav 胶囊的固定高度 —— **等于迷你栏高度**。
 *
 * 2026-10-20 用户指令：横屏分栏、底栏位置选左下/右下（`vertical==1`）时，把导航胶囊
 * 高度**减到跟迷你播放栏一样**（迷你栏非竖向高 = 48dp，见 `MeloXIOSMiniPlayer` 的
 * `miniHeight = if (vertical) … else 48.dp`），随后两者**垂直中心重合**。
 * `MeloXPositionedChrome` 的「中心线对齐」已按胶囊中心为共同中心摆迷你栏（两者都停在
 * 底部那档）；这里把胶囊高度也压到同一 48dp ⇒ 胶囊中心与迷你栏中心**完全重合**。
 *
 * ⚠ 只作用于「横屏 + 分栏 + 底部档」这一种几何：单栏竖屏、顶部/侧栏档位的
 *   [ChromeExpandedSize]/[ChromeCompactSize] 弹簧一律不动。
 */
private val SplitBottomDockChromeHeight = 48.dp

/**
 * 🔴 2026-12-12（用户：「当一左一右时，迷你栏要跟底栏对齐」）：
 * 横屏 dock 档「导航与迷你栏不同边」时，迷你栏底边与底栏胶囊底边的**实测差值**。
 *
 * 真机标定（K20 / 2340×1080 / 440dpi，截图逐像素测玻璃边界）：
 *   · 底栏胶囊（`SplitBottomDockChromeHeight`=48dp）：y 882..1014，底 1014
 *   · 迷你栏玻璃：y 863..984，底 984（此时已吃满 [MiniPlayerInlineVerticalTravel]=63dp 下沉）
 *   ⇒ 差 30px = 10.9dp ≈ 11dp。
 * ⚠ 只在「不同边」时叠加（同边仍叠在底栏上方，逐像素不变）。改底栏高度/圆钮直径/
 *   迷你栏高度任一项都要重测本值 —— 它是**两个独立组件的玻璃底边差**，没有公式可推。
 */
private val SplitBottomDockMiniAlignExtra = 11.dp


/**
 * ⚠ **2026-12-12 作废**：横屏 dock 档不再用 330dp 窄栏 —— 用户拍板
 *   「选左，放在左半屏；选右，放在右半屏。底栏也这样修复」，dock 与迷你栏都改为
 *   **各占自己那半屏**（`chromeHalf = maxWidth / 2` + padding 收窄，见
 *   [MeloXBottomChrome] 的 dock 分支）。原常量 330dp 已删除，保留此墓碑阻止后人
 *   重新引入「窄栏 + 往中缝靠」的旧口径。
 */

/**
 * ⚠ **2026-09-25 一笔勾销**：本常量（及其自研「实心着色胶囊」Layer 2 方案）已随
 *   旧的整套三层实现一并被 Glasmio 底栏整体替换 —— Layer 2 现在是一块
 *   **真玻璃**（`meloXLiquidCaptureLayer`），不再是本项目自创的着色胶囊。
 *   保留此墓碑仅为阻止后来者重新发明它。
 */

@Composable
private fun MeloXBottomChrome(
    selectedTab: AppTab,
    source: MusicSource,
    onSelect: (AppTab) -> Unit,
    hasMedia: Boolean,
    minimized: Boolean,
    /** ★ 2026-11-11（port/glasmio #4）：连续收缩进度 State（0→1 跟随滚动距离）。
     *  null ⇒ 退回旧版布尔弹簧（按 `minimized` 翻转）。glasmio 底栏直接用它驱动 morph
     *  ⇒ "滑多少缩多少、快滑快缩、慢滑慢缩"。 */
    compactProgress: State<Float>? = null,
    /** 🔴🔴 2026-11-21（迷你栏落位曲线对标 meilox）：迷你栏**落位**专用进度。
     *  底栏胶囊 morph 仍吃 [compactProgress]（ζ=.8/response=.3 单弹簧），迷你栏的
     *  `-miniLift`（75dp→0）改吃这个两段弹簧值（`MeloXMiniPlayerChromeMotion.verticalProgress`：
     *  横向先缩 → 50ms 延迟 → 纵向后缩，与底栏脱钩 ⇒ meilox 手感）。
     *  null ⇒ 退回原行为（与底栏同源 `compactProgress`）。 */
    miniLiftProgress: State<Float>? = null,
    /** 🔴🔴 2026-11-21（迷你栏三通道对齐 meilox）：迷你栏**横向切片**专用进度
     *  （chromeMotion `horizontalProgress`：收缩先走、展开延迟 50ms 后开）。
     *  与 [miniLiftProgress] 解耦：只驱动宽/x 切片，让切片与迷你栏内容的横向内边距
     *  （内容自己读同通道）同拍。null ⇒ 退回 [compactProgress]。 */
    miniHProgress: State<Float>? = null,
    /** 🔴🔴 2026-11-21（迷你栏三通道对齐 meilox）：迷你栏**高度**专用进度
     *  （chromeMotion `verticalProgress`：与 [miniLiftProgress] 同通道：横向先缩 →
     *  50ms 延迟 → 纵向后缩）。只驱动高切片（meilox `compactMiniPlayerHeight` 同口径）。
     *  null ⇒ 退回 [compactProgress]。 */
    miniVProgress: State<Float>? = null,
    /** ★ 2026-11-22（meilox 双时钟的"跟手提示"）：裸连续滚动进度，驱动底栏 5% 跟手缩放。
     *  与 compactProgress（目标弹簧、脆落位）分工：前者跟手、后者落位。null ⇒ 退回 compactProgress。 */
    scrollHintProgress: State<Float>? = null,
    visibleRootTabs: List<AppTab>,
    split: Boolean = false,
    /**
     * 🔴🔴 2026-12-13（用户：「有时候横屏切竖屏，竖屏的底栏消失」）：**横屏布局真值**。
     *
     * 此前「横屏 + 关分屏」的连体模式（`unified`）是**自己**用
     * `LocalConfiguration.current.screenWidthDp > screenHeightDp` 判的 —— 与 [split]
     * 的**约束口径不同源**。真机 ROTDBG 实证（K20，横→竖）：
     * ```
     * chrome split=false layout=1080x2340 cfg=850x357 win=2340x1080   ← 约束已竖、配置还横
     * bottomChrome split=false unified=true                            ← 非法组合
     * ```
     * `split` 来自本次 measure 的 `constraints`（当帧真值），配置派发却是另一条主线程
     * 消息、可能早/晚若干帧 ⇒ 转屏期间必然出现「约束已竖屏 + unified 仍 true」这种
     * 不可能存在的组合：底栏走连体分支、容器被 `.width(300/540dp)` 钉死 ⇒
     * ① 竖屏下变成贴左的窄条（像"底栏缩没了"）；
     * ② 改容器 `width` 恰好踩中本项目反复记录的**玻璃陷阱**（容器非满宽 ⇒
     *    `recordingSignature` 取不到 ⇒ `drawBackdrop` 整块跳过）⇒ **玻璃整块消失**，
     *    只剩图标浮在内容上 —— 用户看到的就是「底栏消失」。
     *
     * ⇒ 由调用方用**同一个** `constraints` 算好传进来，与 [split] 同帧同源：
     *   `split = 分屏开关 && landscape`、`unified = !split && landscape`
     *   ⇒ 两者结构上不可能再矛盾。
     */
    landscape: Boolean = false,
    navigationModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    /**
     * 底部 chrome 玻璃面的覆盖门控（2026-10-26，打开动画性能 B 方案）。
     *
     * 本函数只做两件事：
     *  ① 把 nav 胶囊 / 搜索键两个玻璃面的**窗口矩形**写进门控（普通字段，不触发重组）；
     *  ② 门控判定「外壳已完全盖住」时，把 `LocalMeloXBackdrop` 换成 `null` —— 于是
     *     `meloXGlassAvailable()` 为 false、`meloXGlassBackdrop()` 返回 null，每个材质
     *     函数走各自写好的**不透明** `background(stableSurface, shape)` 回落分支，
     *     `drawBackdrop`（整屏纹理采样 + blur/lens AGSL）一次都不跑。
     * ⚠ 只包 nav / 搜索键 / L2 / L3，**不包迷你栏**：迷你栏有自己的 `miniSurfaceVisible`
     *   闸门，且它是 sharedBounds 的源，不值得在这里多牵一条依赖。
     */
    chromeOcclusion: MeloXChromeOcclusionGate,
    miniPlayer: @Composable (compactProgress: Float) -> Unit,
    onExpand: () -> Unit = {},
) {
    // ═══════════════════════════════════════════════════════════════════════════
    //  port/glasmio（2026-11-11）：整体换 Glasmio 官方底栏。
    //  用户口径：「把 gla 的液态移植过来」「底栏特性全都弄过来吧，上滑缩小，
    //  靠近融球」「图标还是采用 melox 的」。
    //  旧的 MeloX 液态三层实现完整保留在下方（便于逐像素对照 / 回退），但本分支
    //  恒走官方实现：胶囊↔圆球 morph 由官方弹簧驱动，nav 胶囊与 trailing 搜索球
    //  在 BottomNavigationContact 的共享 SDF 场里合成一条液态轮廓（靠近融球），
    //  图标则由 MeloX 自己的 sf_pro_vf 字体注入 LocalGlasmioSymbolTypeface。
    // ═══════════════════════════════════════════════════════════════════════════
    // ★ 2026-11-11（三档材质真分引擎）：只有 Ios27 走 Glasmio；
    //   Frosted（含旧存档 Liquid）落到下方的**原 MeloX 底栏引擎**（毛玻璃），
    //   由调用处的 `LocalMeloXChromeFrosted` 决定它是 liquid 还是 frosted。
    // 🔴 2026-11-14（用户：「横屏都走 glasmio」）：取消 `!split` 闸门 ——
    //   竖屏走一体组件（原行为）；横屏 dock 档（nav 非侧栏）也走 glasmio，由
    //   `MeloXPositionedChrome` 外层限定半屏区域、迷你栏同边内嵌/不同边外摆
    //   （`embedMini` / `externalMiniRect`，见组件签名）；侧栏档结构保留竖排、
    //   材质在 `MeloXVerticalNavigation` 内换 glasmio 玻璃。
    val glasmioActive = MeloXUseGlasmioOfficialChrome &&
        MeloXSettingsRuntime.bottomBarMaterial.material == MeloXBottomBarMaterial.Ios27
    if (glasmioActive) {
        // 🔴 2026-11-15（unified 连体）：横屏 + 关分屏（`!split`）时
        //   「迷你栏 + 胶囊（搜索并入）+ 搜索」连成一条 48dp 液态玻璃。
        //   ⚠ `split` 是布局真值（横屏分栏），关分屏设置后为 false ⇒ 走竖屏分支，
        //   但**窗口仍是横的**（宽 > 高）⇒ 判据 = `!split && 横屏`。
        // 🔴🔴 2026-12-13（「横屏切竖屏底栏消失」根治）：判据必须与 `split` 同源
        //   （调用方用同一个 `constraints` 算出的 `landscape`），⛔ 不再自己读
        //   `LocalConfiguration` —— 详见参数 kdoc 里那段 ROTDBG 实证。
        val unified = !split && landscape
        // unify 模式下的高度 = 分屏档 48dp；竖屏用组件自己的 62↔48。
        // 🔴🔴 2026-12-02：⛔ 不要写字面量 —— 之前这里硬编码 `else 46.dp` 把
        //   组件的 48dp 默认值覆盖掉，导致「收缩圆调大」改了半天没生效
        //   （真机几何日志实测 compactSize=46dp）。统一引用组件常量。
        val unifiedExpandedHeight =
            if (unified) SplitBottomDockChromeHeight else MeloXNavExpandedHeight
        val unifiedCompactSize =
            if (unified) SplitBottomDockChromeHeight else MeloXNavCompactHeight
        if (!split) {
            // 🔴🔴 2026-12-13（用户：「关闭分屏模式的底栏，样式参考 meilox」）：
            //   meilox 横屏**不画底部 tab 导航栏**
            //   （`MainActivity.kt:836` `showsBottomNavigation = … && !isLandscape`），
            //   tab 走顶部 `GlasmioTabBar`，底部只剩 sheet 那条 64dp 迷你栏
            //   ⇒ 本分支在横屏关分屏时**不渲染任何底栏**（tab 栏由调用处顶部槽负责）。
            if (landscape) return
            MeloXGlasmioOfficialChrome(
                selectedTab = selectedTab,
                visibleRootTabs = visibleRootTabs,
                onSelect = onSelect,
                onExpand = onExpand,
                minimized = minimized,
                compactProgress = compactProgress,
                // 🔴🔴 2026-11-21（迷你栏落位曲线对标 meilox）：迷你栏落位改吃
                //   chromeMotion 的 verticalProgress 两段弹簧（横向先缩→50ms→纵向后缩），
                //   不再与底栏胶囊共用同一根单弹簧（详见 chrome 层 L693 注释）。
                miniLiftProgress = miniLiftProgress,
                // 🔴🔴 2026-11-21（迷你栏三通道对齐 meilox）：横向切片吃 horizontalProgress、
                //   高度切片吃 verticalProgress，与迷你栏内容的三通道同拍。
                //   ⚠ 传 State 引用不在组合期求值；只有切片层绘制期读者订阅，不增加重组。
                miniHProgress = miniHProgress,
                miniVProgress = miniVProgress,
                scrollHintProgress = scrollHintProgress,
                hasMedia = hasMedia,
                backdrop = LocalGlasmioBackdrop.current,
                onNavBounds = { chromeOcclusion.navRect = it },
                onSearchBounds = { chromeOcclusion.searchRect = it },
                miniPlayer = miniPlayer,
                // 🔴🔴 2026-11-15（用户：「有时候底栏迷你栏会丢间距，直接沉到了系统小白条」）：
                //   本分支 `glasmioActive && !split`（横屏关分屏 unified + 竖屏 Ios27）
                //   直接 return，此前**完全没挂** stableNavigationBarsPadding；而分屏分支
                //   （下方 BoxWithConstraints）与竖屏老引擎（Column）都挂了 ⇒ 只有这条
                //   路径会丢掉系统手势条 inset，实测条底距屏底只剩组件自带 8dp。
                //   ⚠ 调用处 modifier 只有 align/fillMaxWidth，无 inset ⇒ 不会重复叠加。
                modifier = modifier.then(Modifier.stableNavigationBarsPadding()),
                // 🔴 2026-11-15（unified 连体）：横屏 + 关分屏 ⇒ 迷你栏/胶囊/搜索
                //   连成一条，高度 = 分屏档 48dp；竖屏不传 ⇒ 组件默认 62↔46。
                unified = unified,
                expandedHeight = unifiedExpandedHeight,
                compactSize = unifiedCompactSize,
                // 🔴 2026-11-14（MeloX fork）：搜索态收缩占位点击 → 回首页（对齐旧引擎
                //   「收缩态占位房子=首页」的心智模型）。非搜索态收缩点击仍是展开胶囊。
                onCompactPlaceholderClick = {
                    if (selectedTab == AppTab.Search) {
                        onSelect(AppTab.Home)
                    }
                },
            )
            return
        }
        // ── 横屏 dock 档（nav 在左/右半屏的顶或底，非侧栏）──
        val navPos = MeloXSettingsRuntime.splitNavigationPosition
        if (!navPos.isSideRail) {
            val miniPos = MeloXSettingsRuntime.splitMiniPlayerPosition
            val coupledNow = meloXChromeScrollCoupled(split, navPos, miniPos)
            // 🔴🔴 2026-12-12（用户：「设置项里还有其他位置的，也适配一下」）：
            //   同一个下拉里还有 **TopLeft / TopRight**（`vertical = -1`）。它们与 Bottom*
            //   一样是「横条 + 半屏」，只是贴在**顶部**；旧代码只判了 `!isSideRail` ⇒
            //   Top* 被当成 Bottom*、永远画在屏幕底部（用户看到的就是这个 bug）。
            //   ⇒ 这里抽一个 `navTop`，只影响 ①锚点（Top 还是 Bottom）②系统栏 inset
            //   （顶部让状态栏 / 底部让手势条），其余半屏 padding / 尺寸 / 玻璃全同源。
            val navTop = navPos.vertical < 0
            // 🔴🔴 2026-11-14 崩溃修复（用户：「横屏点外观闪退」）：
            //   ⛔ 不要用 `MeloXPositionedChrome` 包 glasmio chrome —— 它内部
            //   的 `Box(Modifier.clipToBounds())` + 自定义 Layout 插在「backdrop
            //   录制节点（外层 recede Box）」与「玻璃采样者」之间 ⇒ HWUI
            //   RenderNode 父链成环 ⇒ RenderThread `computeTransformImpl`
            //   无限递归、栈溢出 SIGSEGV（真机两次 512 帧实证）。
            //   ⇒ 改成**与竖屏同构**的普通 Box 兄弟摆位：chrome 直接组合在
            //   录制节点之下（无 clipToBounds、无自定义 Layout），迷你栏
            //   不同边时作为兄弟 Box 平级摆放。液态玻璃/融球/morph 全部保留。
            // 迷你栏窗口矩形（不同边时喂回融球桥，同边由组件内嵌不需要）。
            // 🔴 2026-12-01：融球桥已整体删除 ⇒ 这个矩形无消费者，连带采集回调一起移除。
            BoxWithConstraints(
                modifier
                    .fillMaxSize()
                    // 🔴 2026-11-14（用户：「横屏底栏突破靠底部间距 / 都碰到屏幕小白条了」）：
                    //   横屏 dock 档的底距必须把**系统手势条**让出来。用
                    //   `stableNavigationBarsPadding()`（= navigationBars 忽略可见性 +
                    //   手势区兜底，见其 KDOC）取真实值，再叠 chrome 内部的 8dp。
                    //   ⛔ 不要再用「手测一个固定 dp 补回来」——真机横屏
                    //   `navigationBars` 实测 72px = 18dp，固定值必然对不上其它机型/旋向。
                    // 🔴 2026-12-12：顶部档（TopLeft/TopRight）改为让**状态栏**：
                    //   用 `stableStatusBarsInsets()`（与 recede 背景页同源：忽略可见性、
                    //   沉浸时不会跳变），否则横条会压到状态栏时间/电量上。
                    .then(
                        if (navTop) {
                            Modifier.windowInsetsPadding(stableStatusBarsInsets())
                        } else {
                            Modifier.stableNavigationBarsPadding()
                        },
                    ),
            ) {
                // 历史（已作废，仅留档）：2026-11-15 曾是「不同边时 dock / 迷你栏各收窄到
                //   330dp 并在所在半屏内水平居中、往中缝靠」；该口径已于 2026-12-12 被下面
                //   的「各占自己那半屏」取代。
                // 🔴🔴 2026-12-12（用户：「选左，放在左半屏；选右，放在右半屏。底栏也这样修复」）：
                //   **底栏与迷你栏都只占自己那半屏**（各半屏宽，不再 330dp 窄栏、不再往中缝靠）。
                //   ⚠⚠ 落地方式只能是 **padding**，⛔ 不能改容器 `width`：实测（K20）把 `width`
                //   直接改成半屏后，底栏胶囊的玻璃整块消失、只剩图标浮在内容上 —— 宽度参与
                //   玻璃的采样区域/测量上下文计算，容器一旦不是「满宽」，`recordingSignature`
                //   取不到 ⇒ `drawBackdrop` 整块跳过（本项目踩过多次的玻璃陷阱，见
                //   `MeloXGlasmioOfficialChrome.kt` 顶部契约注释）。padding 只缩内容约束、
                //   容器仍是满宽 ⇒ 采样正常、玻璃照画。
                //   贴左 ⇒ 右侧留出半屏；贴右 ⇒ 左侧留出半屏。同边/不同边同一口径。
                val chromeHalf = maxWidth / 2
                val chromePadStart = if (navPos.right) chromeHalf else 0.dp
                val chromePadEnd = if (navPos.right) 0.dp else chromeHalf
                Box(
                    Modifier
                        // 🔴 2026-12-12：顶部档贴顶、底部档贴底（只换锚点，尺寸/半屏不变）。
                        .align(if (navTop) Alignment.TopStart else Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = chromePadStart, end = chromePadEnd),
                ) {
                    MeloXGlasmioOfficialChrome(
                        selectedTab = selectedTab,
                        visibleRootTabs = visibleRootTabs,
                        onSelect = onSelect,
                        onExpand = onExpand,
                        minimized = minimized,
                        compactProgress = compactProgress,
                        // 🔴🔴 2026-11-21（迷你栏落位曲线对标 meilox）：dock 档迷你栏
                        //   落位同改吃 chromeMotion verticalProgress 两段弹簧。
                        miniLiftProgress = miniLiftProgress,
                        // 🔴🔴 2026-11-21（迷你栏三通道对齐 meilox）：横向/高度切片
                        //   吃 horizontal/vertical 通道，与迷你栏内容同拍（同边 dock 档）。
                        miniHProgress = miniHProgress,
                        miniVProgress = miniVProgress,
                        scrollHintProgress = scrollHintProgress,
                        hasMedia = hasMedia,
                        backdrop = LocalGlasmioBackdrop.current,
                        onNavBounds = { chromeOcclusion.navRect = it },
                        onSearchBounds = { chromeOcclusion.searchRect = it },
                        miniPlayer = miniPlayer,
                        modifier = Modifier,
                        // 🔴 2026-11-15（用户：「横屏底栏高度缩到跟迷你栏一样，且跟迷你栏
                        //   对齐，液态参数也跟着调整」）：dock 档与迷你栏同高 ——
                        //   `expandedHeight = compactSize = SplitBottomDockChromeHeight(48dp)`。
                        //   · 库 `GlasmioNavigationBar` 整条几何链以 expandedHeight 为基准
                        //     （morph / compactInset / flexHeight / hidden source），
                        //     48dp ⇒ 无 62dp 基准的错位/拉伸，液态随高度等比缩放；
                        //   · 展开=收缩=48dp：dock 恒定同高，迷你栏（MeloXMiniPlayerHeight=48dp）
                        //     底边与它对齐；
                        //   · 竖屏/同边路径不传 ⇒ 默认 62↔46，逐像素不变。
                        compactSize = SplitBottomDockChromeHeight,
                        expandedHeight = SplitBottomDockChromeHeight,
                        // 🔴🔴 2026-12-12（用户：「横屏的底栏的 tab 文字被裁切了，修复方法
                        //   可以是隐藏文字，只留图标，然后图标调整好位置」）：
                        //   dock 档 48dp ⇒ 内容区 40dp，图标 20 + 间距 3 + 文字行高 12 +
                        //   底部 5 = 40 恰好卡满；真机字号 metrics 只要略大就裁成半截字
                        //   （K20 实测）。⇒ 直接不画文字：文字位折叠为 0 高、图标顶距归零
                        //   ⇒ 库内 Column 的 Arrangement.Center 把图标居中；tab 槽等分，
                        //   图标位置均匀。⛔ 不要靠「再压缩图标」治：图标只会越来越小。
                        showLabels = false,
                        // 同边：迷你栏内嵌；不同边：外层摆位。
                        // 🔴🔴 2026-12-13（用户：「在上面底栏的位置没有调整」）：
                        //   **顶部档（navTop）不再内嵌迷你栏**。原因：`ChromeBottomCoupled`
                        //   在 `embedMini=true` 时会给胶囊**上方**留一个「透明死区」
                        //   （`height(miniLiftP + miniHeight)` ≈ 74dp），把胶囊整个顶到
                        //   chrome 底部（K20 实测 dock 从应有的 96px 被顶到 300px，
                        //   TOPDEBUG 佐证：dockBox 高 154px→360px）。死区/内嵌壳是为
                        //   **底部档**（迷你栏叠在胶囊上方）设计的；顶部档可见迷你栏由
                        //   sheet 的 collapsedContent 绘制（chrome 内嵌是空壳），
                        //   不需要这块死区 ⇒ 关掉内嵌，chrome 只剩胶囊、贴顶（96px）。
                        embedMini = coupledNow && !navTop,
                        onCompactPlaceholderClick = {
                            if (selectedTab == AppTab.Search) {
                                onSelect(AppTab.Home)
                            }
                        },
                    )
                }
                // 不同边：迷你栏作为兄弟 Box 在另一侧独立摆放（无 Layout 包装，
                //   与竖屏同构 ⇒ 不触发渲染树环），窗口矩形喂给融球桥连颈。
                if (!coupledNow && hasMedia) {
                    // 🔴 2026-12-12（用户：「选左，放在左半屏；选右，放在右半屏」）：
                    //   迷你栏与 dock 同口径 —— 占**自己那半屏**（padding 收窄，⛔ 不改 width）。
                    //   贴右 ⇒ 左侧留出半屏；贴左 ⇒ 右侧留出半屏。高度由 miniPlayer 内部
                    //   48dp 决定，底边 bottom=8dp 与 dock 胶囊**同一条基线**。
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(
                                start = if (miniPos.right) chromeHalf else 8.dp,
                                end = if (miniPos.right) 8.dp else chromeHalf,
                                top = 2.dp,
                                // 🔴 2026-11-14：底边 2dp → 8dp，与左侧 nav 胶囊**同一条基线**
                                //   （chrome 容器自带 8dp 内边距 ⇒ 胶囊底沿同样距容器底 8dp）。
                                //   旧值 2dp 让迷你栏比胶囊低 6dp、几乎贴住系统手势条
                                //   （真机实测差距 24px，用户：「跑到下面去了」）。
                                bottom = 8.dp,
                            ),
                    ) { miniPlayer(0f) }
                }
            }
            return
        }
        // 侧栏档：不 return，落到下方老引擎竖排结构（`MeloXVerticalNavigation`），
        // 材质在该函数内按 Ios27 换 glasmio 玻璃面板。
    }
    // 🔴🔴 2026-12-16（用户：「横屏 + 关闭分屏，不该出现这个底栏」）：
    //   「横屏关分屏 ⇒ 不画底部导航栏（tab 挪到顶部）」这条闸门此前**只写在 glasmio 分支**
    //   （上方 `if (!split) { if (landscape) return }`）。毛玻璃档走的是本处老引擎 ⇒
    //   横屏 + 关分屏时仍把**竖屏 Column 底栏**画出来（4 图标胶囊 + 搜索圆 + 迷你栏重叠），
    //   与顶部的 `MeloXTopTabBar` 同时出现 = 用户看到的「多出一条底栏」。
    //   判据与 glasmio 分支同源：`landscape` 由调用方用同一个 `constraints` 算出（见参数 kdoc），
    //   ⛔ 不要在这里自己读 `LocalConfiguration`（转屏期会与 `split` 错帧）。
    //   ⚠ 侧栏档（`split && isSideRail`）不受影响：那时 `split=true`，本行不成立。
    if (!split && landscape) return
    val tabsBackdrop = rememberLayerBackdrop()
    val dockScope = rememberCoroutineScope()
    val coupled = meloXChromeScrollCoupled(split, MeloXSettingsRuntime.splitNavigationPosition, MeloXSettingsRuntime.splitMiniPlayerPosition)
    val inlineMini = !split || (coupled && !MeloXSettingsRuntime.splitNavigationPosition.isSideRail)
    val rawProgress by animateFloatAsState(
        targetValue = if (minimized && coupled) 1f else 0f,
        // 🔴🔴 2026-12-13（用户：「弄底栏的上滑动效…按照液态玻璃模式来对齐」）：
        //   展开/收缩两个方向原来各给一条弹簧（bounce .245 / .300、stiffness 250，
        //   峰值过冲 2.68% / 4.60%），而液态档走的是 UIKit 的 ζ=.8 / response=.3
        //   （过冲 1.5%）⇒ 同一个上滑手势，两档「弹」的程度不一样。
        //   ⇒ 直接吃液态档那**同一条**弹簧（`meloXGlasmioNavSpring`，单一真相源）。
        //   ⚠ 外扩量随之从 6.02dp 降到约 2dp：液态档本来就是这个落点，
        //     `NavExpandLeftShare` 的偏右分配仍成立，不需要重算（过冲变小只是更收敛）。
        //   ⛔ 不要再改回 `BottomBarCollapseSpec` / `BottomBarExpandSpec` —— 那是旧口径，
        //     改回就两档又分家了（这两个 spec 仍留给其它调用点）。
        animationSpec = meloXGlasmioNavSpring(),
        label = "melox-tab-minimize-progress",
    )

    // ★ 底栏弹簧触感 —— **双拍节奏**（2026-10-06 优化）：
    //   不改强度，改「表现形式」。单记 LongPress 太单调，改成两拍：
    //     · 拍 1（按下瞬间，`Confirm` 中等）："啪"——确认已激活、开始运动；
    //     · 拍 2（弹簧落定，「LongPress」最重）："咚"——重重落定。
    //   两拍形成「激活 → 落定」的弹簧回弹节奏，交互反馈明显更立体。
    //   弹簧 stiffness=250 ⇒ response≈0.4s，落定约在切换后 450~500ms。
    //   延迟量 = 99% 落定时间 ≈ 6.2 / ω = 6.2 / √250 ≈ 392ms，取 450ms 留余量。
    //   ⚠ 快速来回切换时：新一轮 `LaunchedEffect` 启动会把上一轮的 450ms 延迟取消，
    //     故只有最终静止态的那一记落定会响，不会叠出双落定。
    val springHapticEngage = rememberSpringThump(HapticFeedbackType.Confirm)
    val springHapticLand = rememberSpringThump(HapticFeedbackType.LongPress)
    LaunchedEffect(minimized) {
        springHapticEngage()          // 拍 1：按下瞬间「啪」——激活
        kotlinx.coroutines.delay(450L) // 等弹簧落定
        springHapticLand()            // 拍 2：重重「咚」——落定
    }
    // 语义值（alpha / 图层门控 / 选中态判定）必须夹在 [0,1]，否则负 alpha 会炸。
    val progress = rawProgress.coerceIn(0f, 1f)

    // 几何值 = 弹簧本身（带符号限幅）。两侧对称、不过任何窗口 —— 详见 sprungFrac 注释：
    // 旧的窗口 [0.20,1.00] 在展开方向把几何钉死在弹簧峰值速度处，随后空转 246ms。
    val bounceFrac = sprungFrac(rawProgress)

    // 🔴🔴 2026-12-13（用户：「弄底栏的上滑动效，还有距离屏幕的边距，按照液态玻璃模式来对齐」）：
    //   下面两个量是液态档上滑动效里**毛玻璃档缺的两件**，补齐后两档手感才逐项相等：
    //   ① **中心抬升**：展开 62dp / 收缩 48dp 都贴容器底 ⇒ 两态垂直中心差 (62−48)/2 = 7dp。
    //      液态档收缩时把整块 chrome 上抬这 7dp（`bottomBarCenterLiftPx`），圆心才同高；
    //      毛玻璃档此前没有这步 ⇒ 收缩圆比展开态「沉」了 7dp，看起来像往下掉。
    //      ⚠ 用实参常量算（现在两档同源），⛔ 不要写死 7dp。
    //   ② **跟手提示**：滚动中整体 5% 缩放（`glasmioNavigationScrollHint`，弹簧三档
    //      response .3 / .1 / .5）。`scrollHintProgress` 之前只喂了 glasmio 分支，
    //      老引擎从未接线 ⇒ 轻微上拉时「缩得发死」。
    //      ⚠ 传的是 State 引用，在绘制期读 ⇒ 滚动不触发本层重组。
    val centerLift = (ChromeExpandedSize - ChromeCompactSize) / 2 * progress
    val hintProgress: State<Float> =
        scrollHintProgress ?: compactProgress ?: remember { mutableFloatStateOf(0f) }

    val labelStage = smoothStep(progress, 0.00f, 0.32f)   // alpha 用，保持夹住
    val dropStage = smoothStep(progress, 0.78f, 1.00f)    // 容器高度，不参与过冲

    // 横屏分栏「底部档」**且与迷你栏不同边**（如 nav 左下 / 迷你栏右下）：
    //   nav 胶囊高度固定压到 [SplitBottomDockChromeHeight]=48dp，与迷你栏同高，
    //   两者由 `MeloXPositionedChrome` 的「中心线对齐」摆成垂直中心重合。
    // ⚠ 2026-10-20 用户裁定：**同边时（nav 与迷你栏同在左下/右下）逻辑必须跟竖屏完全一样** ——
    //   那时走的是 inline 路径（`inlineMini=true`，迷你栏坐在胶囊上方、66dp lift），
    //   胶囊照旧 57↔46dp 弹簧、不缩、不特殊处理。
    //   ⇒ 这里必须额外要求「与迷你栏不同边」，只把独立摆放那一档压到 48dp。
    // 其它档位/单栏仍走 57↔46 的弹簧（展开↔收缩）。
    val splitBottomDock = split &&
        !MeloXSettingsRuntime.splitNavigationPosition.isSideRail &&
        MeloXSettingsRuntime.splitNavigationPosition.vertical == 1 &&
        !coupled
    val navHeight = lerpDpBouncy(
        if (splitBottomDock) SplitBottomDockChromeHeight else ChromeExpandedSize,
        if (splitBottomDock) SplitBottomDockChromeHeight else ChromeCompactSize,
        bounceFrac,
    )
    // ⚠ f 的**负方向**才是「展开外扩」（f=0 是展开稳态、f=1 是收缩稳态）。
    // 这里只夹下界：搜索键右对齐，若跟着外扩会吃掉与 nav 之间的固有间隙，
    // 而它自身的外扩量只有 0.9dp、肉眼不可见 —— 整段间隙留给 nav 的过冲更划算。
    // ★ 横屏分栏「底部档」时 nav 胶囊已被压到 [SplitBottomDockChromeHeight]=48dp
    //   （见下面 navHeight 的分支），搜索键必须**跟着一起缩到同一 48dp**，
    //   否则会出现「底栏矮了、搜索键还是 46~57dp」的比例失调（用户 2026-10-20 报障）。
    val searchSize = if (splitBottomDock) {
        SplitBottomDockChromeHeight
    } else {
        lerpDpBouncy(ChromeExpandedSize, ChromeCompactSize, bounceFrac.coerceAtLeast(0f))
    }
    val mediaReveal by animateFloatAsState(
        targetValue = if (hasMedia && inlineMini) 1f else 0f,
        // 下方是 miniLift × mediaReveal 的纯乘子，不经过 lerpDp 的夹取，
        // 所以过冲天然可见 —— 播放栏出现时会先"弹过"再落位。
        animationSpec = spring(
            dampingRatio = MeloXSprings.dampingRatio(MeloXSprings.MiniPlayerRevealBounce),
            stiffness = MeloXSprings.MiniPlayerRevealStiffness,
        ),
        label = "melox-mini-player-reveal",
    )
    // 收缩态容器高度（动画目标）。
    // ⚠ 横屏分栏「底部档且与迷你栏不同边」时 nav 胶囊被钉成
    //   [SplitBottomDockChromeHeight]=48dp（见下面 navHeight 分支），而外层 Column 还有
    //   top/bottom 各 4dp 的 padding（L1753-1756，上下对称）。
    //   `meloXChromeOffsets` 的中心线对齐是按 **navigation Box 的中心**摆迷你栏的 ⇒
    //   必须让「Box 中心 == 胶囊中心」，否则迷你栏会与胶囊错开。
    //   padding 上下各 4dp 已对称，所以只要内容区高度 == 胶囊高度(48dp) 即重合
    //   ⇒ `chromeHeight` 直接取 48dp，**不要**再 +8dp（那会让 Box 中心比胶囊中心高 4dp，
    //   表现为「迷你栏比胶囊高 4dp」—— 2026-10-20 用户报障「没有垂直中心对齐」）。
    //   收缩动画终点（`dropStage`=1）同步取 48dp ⇒ 两态都不错位。
    val expandedChromeHeight by animateDpAsState(
        targetValue = when {
            splitBottomDock -> SplitBottomDockChromeHeight
            hasMedia && inlineMini -> 124.dp
            else -> 64.dp
        },
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 360f),
        label = "melox-chrome-height",
    )
    val chromeHeight = if (splitBottomDock) {
        SplitBottomDockChromeHeight
    } else {
        lerpDp(expandedChromeHeight, 56.dp, dropStage)
    }
    val labelAlpha = 1f - labelStage
    val expandedLayerAlpha = 1f - smoothStep(progress, 0.43f, 0.72f)
    val compactLayerAlpha = smoothStep(progress, 0.52f, 0.82f)

    MeloXPositionedChrome(
        split = split,
        hasMedia = hasMedia && !inlineMini,
        coupledProgress = if (coupled) progress else 0f,
        navigationPosition = MeloXSettingsRuntime.splitNavigationPosition,
        miniPlayerPosition = MeloXSettingsRuntime.splitMiniPlayerPosition,
        modifier = modifier
            .then(if (split) Modifier.stableNavigationBarsPadding() else Modifier)
            // 🔴🔴 2026-12-13（用户：「补全侧边的实现」）：侧栏档的**纵向避让**。
            //   侧栏胶囊是按 `meloXChromeOffsets` 在「整条可用高度」里**垂直居中**的
            //   （vertical == 0 档），而迷你栏在横屏分屏时落在同一半屏的**底部**
            //   （sheet collapsedContent，水平条 48dp）⇒ 竖柱底部的「搜索」项会被
            //   迷你栏压住（真机截图：竖柱 97..955px、迷你栏 950..1050px）。
            //   ⇒ 同半屏且有迷你栏时，把 Layout 的可用高度**底部让出 48+8dp**：
            //     `meloXChromeOffsets` 的中心随之抬高 ⇒ 竖柱整条上移，与迷你栏不再重叠。
            //   ⚠ 只在「nav 侧栏 + 迷你栏是同半屏的水平条」时生效，其它档位 padding=0
            //     ⇒ 逐像素不变。
            .padding(
                bottom = if (split &&
                    MeloXSettingsRuntime.splitNavigationPosition.isSideRail &&
                    hasMedia &&
                    // 🔴 2026-12-13：迷你栏**也在侧栏档**时两根竖柱是**并排**的
                    //   （`meloXChromeArea` 自动内缩），底部不再有横条压住竖柱
                    //   ⇒ 不再让出 56dp，否则竖柱会被无谓地抬高一截。
                    !MeloXSettingsRuntime.splitMiniPlayerPosition.isSideRail &&
                    MeloXSettingsRuntime.splitMiniPlayerPosition.right ==
                    MeloXSettingsRuntime.splitNavigationPosition.right
                ) {
                    com.lladlam.melox.ui.player.MeloXMiniPlayerHeight + 8.dp
                } else {
                    0.dp
                },
            ),
        miniPlayer = {
            Box(
                Modifier
                    .fillMaxWidth()
                    // ★ 双栏且迷你栏不在侧栏时，**外缘留白必须与 nav 那一侧同口径**：
                    //   `meloXChromeArea` 里 nav 的左/右缘取 `safeLeft/safeRight`
                    //   （= `gap` 8dp，见 MeloXPositionedChrome 的 controlConstraints）。
                    //   这里原来写死 12dp ⇒ 迷你栏距屏幕外缘 12dp、nav 距屏幕外缘 8dp，
  //   差 4dp，读起来就是「迷你栏比底栏长一截 / 两边不等距」（用户 2026-10-20 报障）。
                    //   ⇒ 统一取 8dp（= `gap`），两侧外间距完全相等。
                    .padding(
                        horizontal = if (MeloXSettingsRuntime.splitMiniPlayerPosition.isSideRail) 4.dp else 8.dp,
                        // 与左侧底栏同口径：双栏时下沿只留 2dp（贴底），单栏仍是 8dp。
                        vertical = if (split) 2.dp else 8.dp,
                    ),
            ) { miniPlayer(if (coupled) progress else 0f) }
        },
    ) {
    // ★★ 2026-10-26（打开动画性能 B 方案）：底部 chrome 的**玻璃材质总闸**。
    //   外壳把底栏整块不透明盖住期间，这里把 `LocalMeloXBackdrop` 换成 null ⇒
    //   `meloXGlassAvailable()` 为 false ⇒ `meloXGlassBackdrop()` 返回 null ⇒
    //   每个材质函数走各自写好的 `background(stableSurface, shape)` 回落分支
    //   （`compositeOver` 出来的**完全不透明**色，不是半透明），`drawBackdrop`、
    //   blur/lens 的 AGSL、整屏背板纹理采样**一次都不跑**。
    //   · `occluded` 是离散 State（一次开合最多翻 2 次）⇒ 重组最多 2 次，不逐帧。
    //   · 观感：这些面此刻 100% 被外壳压住，看不见 —— 判据严格到「外壳比底栏
    //     多盖住 4dp」才允许停（见 `MeloXChromeOcclusionGate` 的四道保险）。
    //   · ⚠ 只包这一层（nav / L2 / L3 / 搜索键）。迷你栏走它自己的 `miniSurfaceVisible`
    //     闸门，不在这里多牵依赖。
    val chromeGlassBackdrop =
        if (chromeOcclusion.occluded.value) null else LocalMeloXBackdrop.current
    CompositionLocalProvider(LocalMeloXBackdrop provides chromeGlassBackdrop) {
    if (split && MeloXSettingsRuntime.splitNavigationPosition.isSideRail) {
        // ⚠ 2026-10-26：**侧栏档没有走下面那套 nav 胶囊 / 搜索键**，所以本帧不会有人
        //   上报矩形 —— 若不在这里清空，`navRect` 会残留「上一次竖屏布局」的值，
        //   判据就会拿一个早已不存在的矩形去比 ⇒ 可能误判「已覆盖」而把玻璃停掉。
        //   用 `SideEffect`（apply 阶段）而不是组合体直写：本分支切进来时它先清空，
        //   切出去时下面 `onGloballyPositioned`（layout 阶段，晚于 apply）再写新值 ——
        //   同一帧内顺序天然正确。
        SideEffect {
            chromeOcclusion.navRect = null
            chromeOcclusion.searchRect = null
        }
        MeloXVerticalNavigation(selectedTab, source, visibleRootTabs, onSelect, navigationModifier, if (coupled) progress else 0f, hasMedia && coupled)
    } else {
    Column(
        modifier = navigationModifier
            .fillMaxWidth()
            // ⚠ 用 ViewCompat 稳定取数，不用 `navigationBarsPadding()`：edge-to-edge 后
            //   这条 Compose insets 链在本机读到 0，胶囊会直接压到系统手势条上（见
            //   stableNavigationBarsPadding 的说明）。
            .then(if (split) Modifier else Modifier.stableNavigationBarsPadding())
            // Mei keeps the 64dp navigation capsule 8dp above the gesture
            // inset, giving the dock the same breathing room as iOS.
            // ★ 双栏下沿再压：单栏仍是 8dp；双栏时几何侧已把下沿留白缩到 4dp
            //   （`SplitChromeBottomMargin`），这里同步收到 4dp ⇒ 合计 8dp，
            //   比原来的 16dp 更贴底（用户 2026-10-18「还可以再靠近底部一点」）。
            // ★ 双栏上下对称 4dp：`meloXChromeOffsets` 的**中心线对齐**是按两个 Box 的
            //   中心算的，只有上下内边距对称时「Box 中心」才等于「胶囊/迷你栏的视觉中心」。
            .padding(
                top = if (split) 4.dp else 0.dp,
                bottom = if (split) 4.dp else 8.dp,
            ),
    ) {
        PluginUiEntries(PluginUiSlot.Navigation, modifier = Modifier.align(Alignment.End),
            compact = true, entryLabel = "插件页面")
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(chromeHeight),
        ) {
            // Issue #94: the transparent gaps between the dock, search button and
            // mini player were click-through to the page underneath. Keep one
            // blocker behind the controls so those gaps consume taps, while the
            // controls (later siblings, drawn on top) keep their own handlers.
            Box(
                Modifier.matchParentSize().pointerInput(Unit) {
                    detectTapGestures { }
                },
            )
            // 🔴🔴 2026-12-13（用户：「距离屏幕的边距，按照液态玻璃模式来对齐」）：
            //   12dp → 直接引用液态档的 [MeloXChromeHorizontalMargin]（20dp）。
            //   之前两档左右边距不同（毛玻璃 12dp / 液态 20dp），切换材质时底栏宽度会跳 16dp；
            //   现在同源 ⇒ 胶囊宽度、迷你栏宽度、搜索键右缘三处一起对齐（它们都由本值推导）。
            //   ⚠ 本值同时决定 `expandedNavWidth` / `compactMiniWrapperWidth` / `miniWrapperX`，
            //     改一处全动，⛔ 不要在其中任一处再写死数字。
            val horizontalMargin = MeloXChromeHorizontalMargin
            // ⚠⚠ 2026-10-26 用户口径：**收缩态那两个圆必须等大** ——
            //   右圆 = 搜索键，收缩态 `searchSize` = [ChromeCompactSize] = 46dp（46×46 正圆）；
            //   左圆 = nav 胶囊，收缩态高度本来就是 [ChromeCompactSize] = 46dp，
            //   所以只要把**收缩宽度**也取同一个常量，左圆就变成 46×46，与右圆逐像素等大
            //   （两者 shape 都是 Capsule，正方形上即为正圆）。
            //   ⚠ 旧值 48.dp 是「nav 比搜索键宽 2dp」的历史遗留 —— 它同时也是「迷你栏离
            //   右圆更远」（左缝 8dp / 右缝 10dp）的成因之一，别再改回去。
            //   ⚠ 只影响收缩态宽度：展开态走 `expandedNavWidth`，与这里无关。
            val compactSize = ChromeCompactSize
            // nav 胶囊右缘 ↔ 搜索键左缘的固有间隙（展开态）。
            // 官方截图实测 = **10px = 7.12dp**（rim 峰法：nav 右缘 472 → 搜索键左缘 483，
            // 阈值 140~205 全区间稳定），取 7dp。旧值 12dp 是「先加大缝好让过冲有地方去」的临时口径。
            // ⚠ 这个缝同时是展开方向弹簧的约束：它定出右缘可用外扩 = 7 − 3（视觉余量）= 4dp，
            //   再按 NavExpandLeftShare(左1:右2) 反推出总外扩 6dp 与 BottomBarExpandBounce 0.245。
            //   改这个值必须回头重算那个常数。
            val searchGap = 7.dp
            val compactGap = 8.dp
            val expandedNavWidth =
                maxWidth - horizontalMargin * 2 - searchGap - ChromeExpandedSize
            // 宽度就是弹簧本身：lerpDpBouncy 不夹取，展开方向 f<0 会让胶囊长到
            // 272 + 6.02 = 278.02dp —— **不需要按预算压缩、也不需要限幅**，因为展开那条
            // 弹簧（BottomBarExpandBounce）本来就是照着这点余地定出来的。
            val navWidth = lerpDpBouncy(expandedNavWidth, compactSize, bounceFrac)
            // 外扩 = 胶囊变大，多出来的宽度往哪边落由 NavExpandLeftShare 决定：
            // 现取 **左 1 : 右 2（偏右）** —— 右侧固有缝只有 7dp，那点余量必须花在
            // 「朝搜索键弹过去」这个方向上；左侧是 12dp 屏幕边距、没有邻居，让出 2dp 很安全。
            // 代价：nav 中心在峰值轻微右漂 1dp（148 → 149），这是「右边弹得更多」的必然结果，
            // 不是 bug —— 想消除就只能回到 1/2 等分，而那正是被否掉的「对称」。
            // 收缩方向 f>0 宽度不超稳态，coerceAtLeast(0.dp) 让越界量归零 → 退回纯边距，
            // 也就是收缩天然是**左锚定**（左缘恒 12dp、右缘 284 → 60dp）。
            // 旧的「先喂右边、余量给左边」+「等比压缩」两层都被这一行替掉了。
            val navOffsetX = horizontalMargin -
                (navWidth - expandedNavWidth).coerceAtLeast(0.dp) * NavExpandLeftShare
            val navShape = Capsule()
            val primaryTabs = visibleRootTabs.map { it to it.rootGlyph() }

            // ⚠⚠ 2026-10-26 修「收缩态迷你栏离右圆比离左圆远」——
            //   收缩态一行三件套 = 【左圆 | 迷你栏 | 右圆】，两个圆是**两个不同的东西**：
            //     · 左圆 = nav 胶囊收缩态，宽度 = `compactSize`；
            //     · 右圆 = 搜索键，宽度 = `compactSearchSize`（收缩态 = [ChromeCompactSize]）。
            //   两者现在**已同为 46dp**（用户要求等大），但这里**仍分别引用**而不是写
            //   `compactSize * 2`：旧写法假设「两边都是 48dp」，而搜索键只有 46dp ⇒ 迷你栏
            //   右缘少算 2dp ⇒ 左缝 8dp / 右缝 10dp。真机像素实证（360dp 宽 / density 4，
            //   y 取底栏中心行）：左圆右缘 240px → 迷你栏左缘 272px = **32px(8dp)**，
            //   迷你栏右缘 1168px → 右圆左缘 1208px = **40px(10dp)**。
            //   分别扣 ⇒ 两个缝都精确等于 `compactGap`(8dp)，且任一侧尺寸再变也不会回归。
            //   ⚠ `splitBottomDock` 档搜索键被钉到 `SplitBottomDockChromeHeight`(48dp)，
            //     但那一档 `inlineMini=false` ⇒ 本段（含 `miniWrapperWidth`）根本不执行，
            //     故这里不必分支。
            val compactSearchSize = ChromeCompactSize
            val desiredCompactMiniVisibleWidth =
                (maxWidth - horizontalMargin * 2 - compactSize - compactSearchSize - compactGap * 2)
                    .coerceAtLeast(80.dp)
            val compactMiniWrapperWidth = desiredCompactMiniVisibleWidth
            val compactMiniWrapperX = horizontalMargin + compactSize + compactGap
            val miniWrapperWidth = lerpDpBouncy(maxWidth - horizontalMargin * 2, compactMiniWrapperWidth, bounceFrac)
            val miniWrapperX = lerpDpBouncy(horizontalMargin, compactMiniWrapperX, bounceFrac)
            // ⚠ 这里**不能**给 `splitBottomDock`（分栏 + 底部档 + 不同边）开特例：
            //   那一档 `inlineMini=false`，本 Box 整段不执行（迷你栏由 `MeloXPositionedChrome`
            //   独立摆放并按中心线对齐）。而同边时 `splitBottomDock` 已为 false
            //   ⇒ 75↔0 的 lift 一律保持原语义，与竖屏完全一致（2026-10-20 用户裁定）。
            // 🔴 2026-11-13（用户：「迷你栏位置调上一点，现在太靠底栏了，间距跟之前
            //   kyant0 版本一样」）：66 → 75dp（kyant0 时代 72dp + 3dp 下移 = 75dp），
            //   与 glasmio 分支 `MeloXMiniLift`（75dp）同值，两档材质观感一致。
            val miniLift = lerpDpBouncy(75.dp, 0.dp, bounceFrac) * mediaReveal
            // 收缩态下播放栏需与两侧底栏按钮/搜索键共中心线。
            // 实测播放栏整体比按钮高 1dp（top/bottom 各差 4px），
            // 这里随收缩进度补一个 1dp 下移，把两者垂直中心压平。
            val miniCenterAlignNudge = lerpDpBouncy(0.dp, 1.dp, bounceFrac) * mediaReveal

            if (hasMedia && inlineMini) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(
                            x = miniWrapperX,
                            // 🔴 2026-12-13（对齐液态档）：收缩态迷你栏与两圆**同一个容器**
                            //   上抬 7dp（液态档整块 chrome 抬升时迷你栏一起走）。
                            //   ⚠ 漏掉 ⇒ 收缩后迷你栏比两圆低 7dp，「同一容器结构对齐」就破了。
                            y = -miniLift + miniCenterAlignNudge - centerLift,
                        )
                        .width(miniWrapperWidth),
                ) {
                    miniPlayer(progress)
                }

                // 收缩态三件套的「靠近融球」由官方 BottomNavigationContact（SDF 场）统一合成，
                // 不再在这里用几何细颈补。官方 chrome 已开启时本段不执行。
            }

            // ════════════════════════════════════════════════════════════════════════
            //  MeloX 液态三层底栏结构（原值，**不再自创**）：
            //    L1 可见面板   : height = maxHeight(= navHeight)
            //                    + padding(horizontal = 10dp)
            //                    + vibrancy + blur(8dp) + lens(24dp·aspectScale, 24dp)
            //                    + layerBlock { scaleX = 1; scaleY = 1 }   ← 不随按压缩放
            //                    + Highlight(0.55·2·rim) / InnerShadow / Shadow
            //                    + onDrawSurface = drawRect(containerColor)
            //    L2 隐形捕获层 : height = DropletHeight = **navHeight − 8dp**
            //                    + padding(horizontal = 10dp)
            //                    + 同一套 vibrancy/blur/lens 但 **H、A 都 ×p**
            //                    + highlight ×p；**无 shadow / innerShadow**
            //                    + onDrawSurface = drawRect(containerColor)
            //                    + 内含**同一份 tab 内容**（图标用 accent 色染）
            //    L3 水珠       : height = DropletHeight（**与 L2 等高**）
            //                    width  = tabWidth × 1.15 + 2dp
            //                    + lens(8.4dp·p, 11.8dp·p, chromatic)   // 10/14 × 47/56
            //                    + Highlight/Shadow/InnerShadow(8dp·p) 全部 ×p
            //                    + layerBlock { scaleX = damped.scaleX; … 速度修正 }
            //                      ← **挂 dampedDragAnimation.modifier ⇒ 缩放真的生效**
            //                    + onDrawSurface = 0.22 黑/白 ×(1−p) + 0.03 黑 ×p
            //    ⇒ 源码 L101-102 的恒等式：
            //       「水珠 = Layer 2 高度，且都小于 Layer 1，让水珠边缘恰好触及 Layer 2 边界」
            //
            //  ⚠ 本项目的两处**保留差异**（用户口径优先）：
            //    ① 指示器颜色 = 黑/白（MeloX 用户拍板「指示器是黑白，不是蓝色」）。
            //    ② 选中 tab 图标用红色（MeloX 既有主题口径）。
            // ════════════════════════════════════════════════════════════════════════
            // ⚠ 这里**不能再读 `isMeloXDarkTheme()`** —— 必须接同一个 `LocalBottomBarTone`，
            //   否则在 d 处于中间态时，容器色 / 指示器色会与别层的进度脱节。
            val tone = bottomBarTone()
            val frostedGlass = meloXChromeFrosted()
            // containerColor = 0xFAFAFA/0x121212 @ 0.35
            val containerColor = lerp(
                Color(0xFFFAFAFA).copy(0.35f),
                Color(0xFF121212).copy(0.35f),
                tone,
            )
            // 指示器本体涂层（黑白）。2026-10-02 定档：**黑白分档**——
            //   浅色（黑涂层）0.18（用户定档；黑涂层直接封顶内容红明度，终色 R = 1−a = 0.82）；
            //   深色（白涂层）0.25（用户终定：0.3 回试后改回 0.25；A/B 结论白侧 0.25 更优）。
            // 与 accentColor 联动：终色 = (1−a)×源 + a×涂层；源色纯红 ⇒
            //   黑涂层下极限红 0xFFD10000；白涂层 0.25 下终色 = 0xFFFF4000（R=1, G=0.25）。
            val selectionTint = lerp(
                // 🔴 2026-11-10 对齐 Glasmio：实测它的选中胶囊只比底栏暗 **11 级**
                //   （230 vs 241，≈ Black 4.5%），而 MeloX 原为 Black 18%
                //   （实测 197 vs 235，暗 38 级）—— 太重，看起来像一块灰补丁，
                //   而不是"浮起的一小片玻璃"。浅色降到 0.05。
                //   深色维持白 0.25：深色面上提亮比压暗更接近原生选中态。
                Color.Black.copy(0.05f),
                Color.White.copy(0.25f),
                tone,
            )


            BoxWithConstraints(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = navOffsetX, y = 0.dp)
                    // 🔴🔴 2026-12-13（对齐液态档上滑动效）：收缩时整块上抬
                    //   (展开 62 − 收缩 48)/2 = 7dp ⇒ 两态垂直中心同高（见 `centerLift`）。
                    //   ⚠ 必须用 lambda 版 offset（Dp 版不能叠在 x 偏移上算 px），
                    //     与上面的 `offset(x = …)` 串联累加。
                    .offset { IntOffset(0, -centerLift.roundToPx()) }
                    // 🔴🔴 2026-12-13（对齐液态档上滑动效）：滚动中整体 5% 缩放（跟手提示）。
                    //   支点与液态档同源：距顶 9dp（meilox `navPivot` 的同一口径），
                    //   ⇒ 缩放时底边不动、只往上收，与胶囊贴底/抬升的几何自洽。
                    .then(
                        Modifier.glasmioNavigationScrollHint(hintProgress) {
                            TransformOrigin(
                                0.5f,
                                if (size.height > 0f) {
                                    (9f.dp.toPx() / size.height).coerceIn(0f, 1f)
                                } else 0.5f,
                            )
                        },
                    )
                    .width(navWidth)
                    .height(navHeight)
                    // ★ 2026-10-26（打开动画性能 B 方案）：把 **nav 胶囊玻璃面的窗口矩形**
                    //   交给覆盖门控。写的是普通字段（不是 State）⇒ 转场/收缩期这个回调
                    //   每帧都触发（navWidth 是弹簧），但零重组、零失效，只有一次赋值。
                    //   ⚠ 上报的是**这个 Box**（= 玻璃面的真实矩形），不是整个底栏容器：
                    //     容器是 fillMaxWidth，左下角永远落在系统屏幕圆角外面，拿它判会让
                    //     闸门恒为 false、白做。
                    .onGloballyPositioned { chromeOcclusion.navRect = it.boundsInWindow() },
                contentAlignment = Alignment.CenterStart,
            ) {
                val density = LocalDensity.current
                val tabCount = primaryTabs.size.coerceAtLeast(1)

                // tabWidth = (maxWidth − 20dp) / n（= 两侧 10dp padding）
                val tabWidth = (maxWidth - 20.dp) / tabCount
                val tabWidthPx = with(density) { tabWidth.toPx() }

                // ★ 核心恒等式：水珠与 Layer 2 **等高**，两者都比 Layer 1 矮 8dp
                //   （L1=55dp / L2=DropletHeight=47dp / L3=47dp）
                val dropletHeight = (navHeight - 8.dp).coerceAtLeast(1.dp)
                // 🔴 2026-10-27 横屏修（用户报「横屏长按指示器折射范围错了、折进 tab」）：
                //   折射深度必须按**实际水珠/胶囊高度**换算，而不是写死竖屏的绝对值。
                //   竖屏展开 49dp ⇒ 1f（逐像素不变）；横屏 splitBottomDock 40dp ⇒ 40/49≈0.816。
                //   ⛔ 不转换 ⇒ 24dp/10dp 的绝对深度套到更矮的胶囊上 ⇒ 相对过深 ⇒ 长按时
                //   整条折射带折进 tab 内、只剩被放大的图标内容。
                val pressLensHeightRatio = (dropletHeight.value / 49f).coerceIn(0.5f, 1.2f)
                // ⚠ `dropletWidth` 必须夹取，`dropletHeight` 同理（上面已夹）。
                //   `navWidth` 是**不夹取的弹簧**（见 `lerpDpBouncy` 的注释），收缩/回弹过冲的
                //   某一帧会跌破 `compactSize`(48dp)；而 `tabWidth = (navWidth − 20dp)/tabCount`
                //   在 navWidth < 20dp 时变负 ⇒ `dropletWidth` 跟着变 0 / 负。
                //   水珠是 `drawBackdrop` 节点，0 或负尺寸会让 `GraphicsLayer.record()` 拿到
                //   空/非法尺寸并在 draw 阶段直接抛（不在任何 try/catch 内）。
                //   你 vivo（360dp 宽 / 固定 4 tab）过冲后仍为正所以没触发；
                //   **窄屏（320~340dp）、折叠屏外屏、开「显示大小」放大**的机型会。
                //   夹到 1.dp 只在退化帧生效，正常区间数值完全不变。
                // ★ 边缘 tab（value=0 / value=tabCount−1）时水珠左/右缘必须离胶囊外缘
                //   至少 `capsuleEdgeInset`。水珠中心在 value=0 处 = `edgePadding + 0.5·tabWidth`
                //   （edgePadding=10dp 是 tab 行内边距，见 L1807 的 translationX 起点）：
                //     dropletLeft = edgePadding + 0.5·tabWidth − dropletWidth/2 ≥ capsuleEdgeInset
                //   ⇒ dropletWidth ≤ tabWidth + 2·(edgePadding − capsuleEdgeInset)。
                //   `capsuleEdgeInset = 4.dp` 刻意 = 上下 inset（水珠与 L2 等高 = navHeight − 8dp，
                //   在 CenterStart 的 Box 里垂直居中 ⇒ 上下各 4dp），保证**左右不比上下少**。
                //   正常 4 tab 竖屏 tabWidth≈63dp，1.15×公式(≈74dp) 远小于上限(≈75dp) 不触发；
                //   **只有 tab 少(2 tab)或横屏 tabWidth 变大时 1.15×公式才超上限**，此时夹到上限
                //   ⇒ 边缘水珠恰离胶囊缘 4dp（与上下一致），不再溢出（修复真机「横屏/2-tab 指示器超长」）。
                //   `coerceAtMost` 只在水珠本就会溢出时收缩，正常区间数值恒等、观感零变化。
                val capsuleEdgeInset = 4.dp
                val edgePadding = 10.dp
                val dropletWidth = (tabWidth * 1.15f + 2.dp)
                    .coerceAtMost(tabWidth + (edgePadding - capsuleEdgeInset) * 2f)
                    .coerceAtLeast(1.dp)

                val selectedIndex = primaryTabs.indexOfFirst { it.first == selectedTab }
                val dockExpanded = progress < 0.56f
                val currentProgress by rememberUpdatedState(progress)
                val currentSelectedTab by rememberUpdatedState(selectedTab)
                val currentPrimaryTabs by rememberUpdatedState(primaryTabs)
                val currentTabWidthPx by rememberUpdatedState(tabWidthPx)
                val currentOnSelect by rememberUpdatedState(onSelect)
                // ⚠ **必须走 rememberUpdatedState**（2026-09-25 修 bug）。
                //   `dampedDock` 是 `remember(tabCount)` —— 只有 tab 数变化才会重建，
                //   所以它内部所有 lambda 会在**首次组合**时把当时的局部值**捕获死**。
                //   `selectedIndex` 若不是 State 包装，`onDragStopped` 里那句
                //   `if (target != selectedIndex)` 就永远在跟「App 启动时的选中下标」比：
                //   启动在首页(0) ⇒ 拖动指示器回首页时 `0 != 0` 为假 ⇒ **不触发切换**
                //   （真机症状：「拖到首页 tab 没反应，只有点击才行」）。
                val currentSelectedIndex by rememberUpdatedState(selectedIndex)
                val currentDropletWidthPx by rememberUpdatedState(with(density) { dropletWidth.toPx() })

                // 面板 recoil：拖动时整条面板轻微反向偏移
                val panelOffsetAnim = remember { Animatable(0f) }
                val panelOffset by remember(density) {
                    derivedStateOf {
                        val fraction = (panelOffsetAnim.value / constraints.maxWidth)
                            .coerceIn(-1f, 1f)
                        val sign = if (fraction >= 0f) 1f else -1f
                        with(density) {
                            4.dp.toPx() * sign * EaseOut.transform(abs(fraction))
                        }
                    }
                }

                val dampedDock = remember(tabCount) {
                    PublicDampedDragAnimation(
                        animationScope = dockScope,
                        initialValue = selectedIndex.coerceAtLeast(0).toFloat(),
                        valueRange = 0f..(tabCount - 1).toFloat(),
                        visibilityThreshold = 0.001f,
                        initialScale = 1f,
                        // pressedScale = 78/56
                        pressedScale = 78f / 56f,
                        onTap = { position ->
                            // ⚠ position.x 是**水珠局部**坐标（手势挂在 L3 水珠 Box 上，
                            //   宽仅 ~1.15 个 tab）。旧算法把它当面板坐标直接除 tabWidthPx
                            //   ⇒ 恒落在 0/1 ⇒ 「点水珠盖着的 tab 必跳首页」。
                            //   换算：水珠中心当前停在 value 格，落点 = value + 局部位移/tabWidth。
                            val index = (value +
                                (position.x - currentDropletWidthPx / 2f) /
                                currentTabWidthPx.coerceAtLeast(1f))
                                .roundToInt()
                                .coerceIn(0, tabCount - 1)
                            if (currentProgress < 0.56f) {
                                currentOnSelect(currentPrimaryTabs[index].first)
                            } else if (currentProgress >= 0.68f) {
                                currentOnSelect(currentSelectedTab)
                            }
                        },
                        onDragStopped = {
                            val target = targetValue.roundToInt().coerceIn(0, tabCount - 1)
                            animateToValue(target.toFloat())
                            // ⚠ 用 `currentSelectedIndex`（rememberUpdatedState）而不是捕获死的
                            //   `selectedIndex` —— 见上面 currentSelectedIndex 的长注释。
                            if (target != currentSelectedIndex) {
                                currentOnSelect(currentPrimaryTabs[target].first)
                            }
                            dockScope.launch {
                                panelOffsetAnim.animateTo(
                                    0f,
                                    spring(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = 0.5f),
                                )
                            }
                        },
                        onDrag = { _, dragAmount ->
                            updateValue(
                                (targetValue + dragAmount.x / currentTabWidthPx.coerceAtLeast(1f))
                                    .coerceIn(0f, (tabCount - 1).toFloat()),
                            )
                            dockScope.launch {
                                panelOffsetAnim.snapTo(panelOffsetAnim.value + dragAmount.x)
                            }
                        },
                    )
                }
                // 「呼出」判定：上一个选中是搜索 ⇒ 这次是从搜索返回，水珠要 Q 弹落格
                // （animateToValueBouncy 带过冲）；普通 tab 切换/拖拽回位仍走临界阻尼。
                var prevSelectedTab by remember { mutableStateOf(selectedTab) }
                LaunchedEffect(selectedIndex, dockExpanded, selectedTab) {
                    if (dockExpanded && selectedIndex >= 0) {
                        if (prevSelectedTab == AppTab.Search && selectedTab != AppTab.Search) {
                            dampedDock.animateToValueBouncy(selectedIndex.toFloat())
                        } else {
                            dampedDock.animateToValue(selectedIndex.toFloat())
                        }
                    }
                    prevSelectedTab = selectedTab
                }
                val dockHighlight = remember(dockScope, dampedDock) {
                    PublicInteractiveHighlight(
                        animationScope = dockScope,
                        position = { size, _ ->
                            // 落点 = (value + 0.5) × tabWidthPx + panelOffset
                            Offset(
                                (dampedDock.value + 0.5f) * currentTabWidthPx + panelOffset,
                                size.height / 2f,
                            )
                        },
                    )
                }

                // 🔴 2026-11-28（puff 移植，对齐 glasmio demo 0.1.4 的 q 弹）：
                //   demo 水珠的「横向拉伸→过冲回弹」不是弹簧 scaleX、也不是 velocity，
                //   而是独立的 platterPuff（UIKit platter 抬升量）：
                //     isPressed → platterPuff 0→1（press 阻尼 .625 欠阻尼 ⇒ 过冲）
                //     panelPressScale = 1 + puffLiftPoints × platterPuff / flexLongDimension
                //   形变基数从 dampedDock.scaleX 换成 panelPressScale。
                val platterPuff = remember { Animatable(0f, 0.001f) }
                val puffFlexLong = with(density) {
                    maxOf(maxWidth.toPx(), navHeight.toPx()) / density.density
                }
                val puffFlexShort = with(density) {
                    minOf(maxWidth.toPx(), navHeight.toPx()) / density.density
                }
                val puffSizeProgress = if (puffFlexLong < 120f) 0f
                    else ((puffFlexShort - 44f) / 116f).coerceIn(0f, 1f)
                val puffSpringProgress = if (puffFlexLong < 120f) 0f
                    else ((puffFlexLong - 44f) / 116f).coerceIn(0f, 1f)
                val puffLiftPoints = 16f - 12f * puffSizeProgress
                val puffPressSpring = spring<Float>(
                    dampingRatio = 0.625f,
                    stiffness = (4.0 * PI * PI /
                        (0.262 + (0.314 - 0.262) * puffSpringProgress).let { it * it }).toFloat(),
                    visibilityThreshold = 0.001f,
                )
                val puffReleaseSpring = spring<Float>(
                    dampingRatio = lerp(0.375f, 0.6f, puffSpringProgress),
                    stiffness = (4.0 * PI * PI /
                        (0.4 + (0.36 - 0.4) * puffSpringProgress).let { it * it }).toFloat(),
                    visibilityThreshold = 0.001f,
                )
                LaunchedEffect(dockHighlight.isPressed.value, puffPressSpring, puffReleaseSpring) {
                    val pressed = dockHighlight.isPressed.value
                    platterPuff.animateTo(
                        if (pressed) 1f else 0f,
                        if (pressed) puffPressSpring else puffReleaseSpring,
                    )
                }
                val panelPressScale = {
                    1f + puffLiftPoints * platterPuff.value / puffFlexLong.coerceAtLeast(1f)
                }
                // 🔴 2026-11-28（对齐 demo q 弹）：点击 tab 的 puff 脉冲。
                //   demo 的 press()→select→release() 是 press 尚未跑完就被 release 打断，
                //   欠阻尼 release 从峰值附近回冲 ⇒ 到位那一下「过冲收缩再回弹」。
                //   ⚠ 只挂展开态 RootTabButton.onClick；拖拽落格走 onDragStopped，不经过这里，
                //     与 3326 行的 isPressed 按压链物理分离，不会双重驱动。
                val puffClickPulse = {
                    dockScope.launch { platterPuff.animateTo(1f, puffPressSpring) }
                    dockScope.launch {
                        // 让 press 先涨到接近峰值（press response≈0.27s）再打断。
                        kotlinx.coroutines.delay(120L)
                        platterPuff.animateTo(0f, puffReleaseSpring)
                    }
                }

                val tabsBackdrop = rememberLayerBackdrop()
                // L2 的 tab 缩放（按压时图标放大 1.2×，只作用于捕获层内容）
                val tabScale: () -> Float = { lerp(1f, 1.2f, dampedDock.pressProgress) }
                // 参考：`accentColor = if (isDarkTheme) TabAccentDark else TabAccentLight`。
                // MeloX 保留自己的口径 —— 强调色 = 主题红（与选中 tab / 收缩态圆心标一致）。
                // 2026-10-02 终版：**极限红方案**（用户拍板「不要求 iOS 红，红色够明显即可，
                // 暗红也没关系」）。源色 = 纯红 0xFFFF0000，G/B 归零 ⇒ 混色后饱和度最大：
                //   浅色（黑涂层 0.18）: 终色 = 0.82×(1,0,0) = **0xFFD10000** —— 深红、饱和度拉满。
                //   深色（白涂层 0.25）: 终色 = 0xFFFF4000 —— 比 0.3 档（0xFFFF4D4D）更纯。
                // ⚠ 与 selectionTint 的 alpha 绑定（终色 = (1−a)×源 + a×涂层）。
                // 「涂料下沉」试验（tint 搬进捕获层、真机无差异）已回退。
                // 只影响 L2 捕获层（水珠透出的红）；毛玻璃模式 / 收缩态圆心标仍用
                // meloXAccent()。
                val accentColor = if (MeloXSettingsRuntime.accentHex.isEmpty()) Color(0xFFFF0000) else meloXAccent()

                // ══ Layer 1：可见面板 ════════════════════════════════
                // ⚠ **收缩态必须把 tab 行淡出**（2026-09-25 修 bug）：
                //   `navWidth` 会从展开 272dp 弹簧到 `compactSize` 48dp，而本 Row 里是
                //   `primaryTabs.forEach { RootTabButton(weight(1f)) }` —— 4 个 tab 在
                //   48dp − 20dp(padding) = 28dp 里各分 7dp，24dp 图标互相重叠、挤出容器，
                //   真机表现为**左侧一个糊成一团的畸形图标**（截图 tmp/mx_col2_bar.png）。
                //   ⇒ 用既有的 `expandedLayerAlpha`（progress 0.43→0.72 之间淡出）把
                //     **图标那层**隐去，收缩态改由下面的 compact 层渲染单个圆心标。
                //   ⚠ 淡出必须只作用在**内容**上，不能连 `meloXLiquidBottomBar` 一起淡 ——
                //     面板玻璃在收缩全程都得在（否则收缩中胶囊会闪一下消失）。
                // ── 2026-11-11（两档）：nav 胶囊材质 —— Frosted 档走**原 MeloX 引擎**
                //   （kyant0 `meloXLiquidBottomBar`，`LocalMeloXChromeFrosted=true` 时内部
                //   走 frosted 分支：blur(8dp) 不折射，且 backdrop==null 时回落实心底色，
                //   安卓 13 以下 / 低端机可用）。Ios27 档不经过本段（在 `MeloXBottomChrome`
                //   顶部已分流去 `MeloXGlasmioOfficialChrome`）。
                Box(
                    modifier = Modifier
                        .graphicsLayer { translationX = panelOffset }
                        .then(dockHighlight.modifier)
                        .height(navHeight)
                        .fillMaxWidth(),
                ) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .meloXLiquidBottomBar(
                                shape = navShape,
                                tint = bottomLiquidGlassTint(),
                                surfaceColor = bottomGlassSurfaceColor(),
                                pressProgress = dampedDock.pressProgress,
                                luminanceLayer = LocalBottomBarLuminanceLayer.current,
                                // 🔴 2026-11-13（用户：「横屏分屏模式底栏只有毛玻璃，没有液态」）：
                                //   旧引擎底栏默认 `lensRadius = 24dp`。横屏分屏底部 dock 档
                                //   （`splitBottomDock`）胶囊被钉到 48dp 高 ⇒ 24dp ≡ 半高，
                                //   kyant0 的 `lens` 折射球面在「整个胶囊」上展开、AGSL 采样环
                                //   贴边 → 观感退化成 blur 毛玻璃（与 2026-11-02 迷你栏收缩态
                                //   同一个机理）。⇒ 按档位把折射半径压到半高以内：48dp 档取
                                //   8dp（迷你栏同款），正常 57↔46dp 档维持默认 24dp 不变。
                                lensRadius = if (splitBottomDock) 8.dp else 24.dp,
                                refractionHeight = if (splitBottomDock) 8.dp else 24.dp,
                            ),
                    )
                    // port/glasmio：选中水珠**保留 MeloX 原版 kyant0 实现**。
                    //   ⛔ 用户明确否定「给水珠也加一层 Glasmio Clear 玻璃」；水珠不是
                    //   独立玻璃面，删掉它反而让 tab 图标像浮在底栏上。
                    val indicatorAlpha by animateFloatAsState(
                        targetValue = if (dockExpanded && selectedTab != AppTab.Search) 1f else 0f,
                        animationSpec = spring(stiffness = 180f, dampingRatio = 0.7f),
                        label = "melox-indicator-alpha",
                    )
                    if (indicatorAlpha > 0.001f && !frostedGlass) {
                        Box(
                            modifier = Modifier
                                .graphicsLayer {
                                    translationX = with(density) { 10.dp.toPx() } +
                                        (dampedDock.value + 0.5f) * tabWidthPx -
                                        size.width / 2f +
                                        panelOffset
                                    alpha = indicatorAlpha
                                }
                                .padding(horizontal = 10.dp)
                                .then(dockHighlight.gestureModifier)
                                .then(dampedDock.modifier)
                                .meloXLiquidTabSelection(
                                    shape = Capsule(),
                                    selected = true,
                                    tint = selectionTint,
                                    panelBackdrop = tabsBackdrop,
                                    pressProgress = dampedDock.pressProgress,
                                    dropletHeight = dropletHeight,
                                    lensDepthScale = if (splitBottomDock) 0.7f else 1f,
                                    layerBlock = {
                                        // 🔴 2026-11-28（puff 移植，对齐 demo 0.1.4 q 弹）：
                                        //   形变基数 = platterPuff 派生的 panelPressScale（不是
                                        //   dampedDock.scaleX 弹簧）—— press 阻尼 .625 过冲 ⇒
                                        //   水珠横向鼓大再回弹，即 demo 那一下 q 弹。
                                        //   velocity 除法照 demo 叠加（拖拽时非零，点击时 0）。
                                        val panel = panelPressScale().finiteOrZero()
                                        val velocity = (dampedDock.velocity / 10f).finiteOrZero()
                                        scaleX = (panel / (1f - (velocity * 0.75f).coerceIn(-0.2f, 0.2f))).finiteOrZero()
                                        scaleY = (panel * (1f - (velocity * 0.25f).coerceIn(-0.2f, 0.2f))).finiteOrZero()
                                    },
                                )
                                .height(dropletHeight)
                                .width(dropletWidth),
                            contentAlignment = Alignment.Center,
                        ) {
                        }
                    }
                    // 内容层：随收缩进度淡出（不含面板材质）
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = expandedLayerAlpha }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        primaryTabs.forEach { (tab, glyph) ->
                            RootTabButton(
                                title = tab.titleFor(source),
                                glyph = glyph,
                                // 可见面板的图标**永远用未激活色**，
                                // 强调色只来自 L2 捕获层透出（`colorFilterTint = null` ⇒
                                // 这里的 `selected` 已无着色作用，仅用于关掉点击后的 shape 语义）。
                                selected = false,
                                // ⚠ **毛玻璃模式的红色唯一来源**：毛玻璃下 L3 水珠整段不挂
                                //   （见下面 `if (indicatorAlpha > 0.001f && !frostedGlass)`），
                                //   L2 那张「全染强调色」的捕获层也就无从被采样 ⇒ 强调色彻底失去出口，
                                //   选中 tab 会退化成和未选中完全一样。⇒ 让 L1 自己上色。
                                //   与 `selected` 解耦的原因见 `RootTabButton` 的参数注释。
                                // port/glasmio：常态水珠不再采样 L2 捕获层染红 ⇒
                                //   选中红由 L1 图标直接给（毛玻璃模式口径不变）。
                                selectedTint = tab == selectedTab,
                                contentColor = if (tab == selectedTab) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f) else null,
                                labelAlpha = labelAlpha,
                                interactive = dockExpanded,
                                compactMetrics = splitBottomDock,
                                onClick = {
                                    puffClickPulse()
                                    onSelect(tab)
                                },
                            )
                        }
                    }
                }

                // ══ 收缩态圆心标（MeloX 既有惯例：末位 tab 居中的等价物）════
                //   收缩后胶囊只剩 48dp 宽，4 个 tab 放不下 ⇒ 只留**当前选中 tab**的图标，
                //   居中、红色、25dp。`expandedLayerAlpha`/`compactLayerAlpha` 是一条交叉淡入
                //   淡出（0.43~0.72 淡出旧层 / 0.52~0.82 淡入新层），中间有重叠区，避免闪空。
                if (compactLayerAlpha > 0.001f) {
                    // ⚠ 收缩态「当前选中」图标：选中搜索时搜索键是独立的右侧按钮，
                    //   左侧收缩胶囊没有搜索格可显示 ⇒ 默认回落首页房子图标（与上面
                    //   「选搜索时左侧指示器消失」同一个语义：搜索不算左侧 nav 的一员）。
                    //   选搜索时图标**不着红色**——红色是「左侧 nav 当前选中」的语义，
                    //   回落的房子只是占位，用未激活色（与右侧搜索键未选中态同口径）。
                    val compactGlyph =
                        if (selectedTab == AppTab.Search) RootGlyph.Home else selectedTab.rootGlyph()
                    // ⚠ 收缩态点击展开（2026-09-25 修 bug）：
                    //   展开的手势只挂在 L3 水珠上（dampedDock.modifier @ L1404），而水珠在收缩态
                    //   被定位到胶囊最左缘（(value+0.5)*tabWidth，tabWidth 仅 7dp），并不在用户看到的
                    //   居中红图标下方；L2 捕获层又 alpha(0f) 铺满整条并 onClick={} 拦截 ⇒
                    //   点中间的「左边按钮」命中不到展开手势，无法展开。
                    //   ⇒ 让收缩态这块居中红图标本身可点：zIndex 抬到最上层（盖过 L2/L3），
                    //      **仅在收缩态**（compactLayerAlpha>0.5f）挂 clickable 调 onSelect(selectedTab)
                    //     （onSelect 在调用方会把 tabBarMinimized=false ⇒ 展开）。
                    //   ⚠ 展开态不挂 clickable，否则会抢掉 L1 tab 的点击 / 水珠拖拽。
                    // 🔴🔴 2026-11-13（用户：「点击搜索页后，底栏首页点了没反应，回不到首页」）：
                    //   搜索页时收缩胶囊显示的是**占位房子**（`compactGlyph` = Home，因为搜索
                    //   不是左侧 nav 的一员）。但旧逻辑点它 = `onSelect(AppTab.Search)` ——
                    //   switching=false，只把底栏展开、**页面不切**。用户看到房子以为能回首页，
                    //   连点几下都「没反应」。
                    //   ⇒ 选中搜索时的占位房子点击直接回首页（房子=首页的心智模型）；
                    //     非搜索选中态的缩写图标仍走「点它=展开当前 tab」原语义。
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = compactLayerAlpha }
                            .zIndex(2f)
                            .then(
                                if (compactLayerAlpha > 0.5f) {
                                    Modifier.clickable {
                                        if (selectedTab == AppTab.Search) {
                                            onSelect(AppTab.Home)
                                        } else {
                                            onSelect(selectedTab)
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        RootGlyphIcon(
                            glyph = compactGlyph,
                            modifier = Modifier.size(25.dp),
                            color = if (selectedTab == AppTab.Search) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                meloXAccent()
                            },
                            selected = selectedTab != AppTab.Search,
                        )
                    }
                }

                // ══ Layer 2：隐形捕获层（**一块真玻璃**）══════════
                CompositionLocalProvider(LocalGlassTabScale provides tabScale) {
                    Row(
                        modifier = Modifier
                            .clearAndSetSemantics { }
                            .alpha(0f)
                            .layerBackdrop(tabsBackdrop)
                            .graphicsLayer { translationX = panelOffset }
                            .meloXLiquidCaptureLayer(
                                shape = Capsule(),
                                surfaceColor = bottomGlassSurfaceColor(),
                                pressProgress = dampedDock.pressProgress,
                                // 🔴 横屏修：按实际胶囊高度换算折射深度（竖屏=1f 不变）。
                                lensScale = pressLensHeightRatio,
                            )
                            .then(dockHighlight.modifier)
                            .height(dropletHeight)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        primaryTabs.forEach { (tab, glyph) ->
                            RootTabButton(
                                title = tab.titleFor(source),
                                glyph = glyph,
                                // ⚠ 捕获层里 `selected` 必须传 false、改用 colorFilterTint ——
                                //   见 RootTabButton 里 colorFilterTint 的长注释。
                                //   传 true 会让「只有选中格有色」，水珠划过别的格就没有变色效果。
                                selected = false,
                                labelAlpha = labelAlpha,
                                interactive = false,
                                // 必须与 L1 可见面板同源，否则水珠采样出来的那一格
                                // 图标/字号与旁边面板不一致（像素级错位）。
                                compactMetrics = splitBottomDock,
                                // 「划过才变色」的核心逻辑：
                                //   整层 tab 全染强调色（层 alpha=0 看不见），
                                //   水珠一采样 ⇒ 只把它盖住那一格"照"出来。
                                colorFilterTint = accentColor,
                                onClick = {},
                            )
                        }
                    }
                }

                // ══ Layer 3：水珠指示器（**缩放真的生效**）════════
                // alpha 走弹簧（不是二值开关），退出搜索时同步淡出
                // ⚠ 选中搜索键时左侧指示器消失：搜索不在 primaryTabs 里、没有对应水珠格，
                //   仍挂着会停在上一格导致「选中态错位」。所以选搜索时 target 直接归 0。
            }

            val searchContentDescription = stringResource(R.string.tab_search)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = -horizontalMargin, y = 0.dp)
                    // 🔴🔴 2026-12-13（对齐液态档上滑动效）：与左侧胶囊**同一条**中心抬升
                    //   + 同一条 5% 跟手缩放（液态档里 nav 与搜索球在同一个包裹层里，
                    //   两者本来就是一起动；这里分别挂同源参数才等价）。
                    //   ⚠ 漏掉任一侧 ⇒ 收缩后两圆一高一低。
                    .offset { IntOffset(0, -centerLift.roundToPx()) }
                    .then(
                        Modifier.glasmioNavigationScrollHint(hintProgress) {
                            TransformOrigin(
                                0.5f,
                                if (size.height > 0f) {
                                    (9f.dp.toPx() / size.height).coerceIn(0f, 1f)
                                } else 0.5f,
                            )
                        },
                    )
                    .size(searchSize)
                    // ★ 2026-10-26（打开动画性能 B 方案）：搜索键玻璃面的窗口矩形。
                    .onGloballyPositioned { chromeOcclusion.searchRect = it.boundsInWindow() }
                    // ★ 2026-11-11（两档）：Frosted 档与 nav 胶囊同源 ——
                    //   ⛔ 不再叠 Glasmio 面板（`LocalMeloXChromeFrosted=true` 时
                    //   `meloXLiquidBottomBar` 内部自动走 frosted blur 分支）。
                    .meloXLiquidBottomBar(
                        shape = Capsule(),
                        tint = bottomLiquidGlassTint(),
                        surfaceColor = bottomGlassSurfaceColor(),
                        refractionHeight = lerpDp(10.dp, 8.dp, bounceFrac),
                        // 🔴 2026-11-13（「横屏分屏只有毛玻璃」）：搜索键在 splitBottomDock
                        //   档被钉到 48dp ⇒ 默认 lens 24dp ≡ 半高 ⇒ 折射退化成 blur。
                        //   与 nav 胶囊同源修正（见 navShape 那处注释）。
                        lensRadius = if (splitBottomDock) 8.dp else 24.dp,
                    )
                    .clickable(role = Role.Button) { onSelect(AppTab.Search) }
                    .semantics {
                        contentDescription = searchContentDescription
                    },
                contentAlignment = Alignment.Center,
            ) {
                RootGlyphIcon(
                    glyph = RootGlyph.Search,
                    // ⚠ 图标跟着按键一起缩：splitBottomDock 下按键被钉到 48dp，
                    //   仍用 28dp 会显得按键里塞满（那是 57dp 按键的比例）。
                    //   28/57 ≈ 26/48 ⇒ 取 26dp 留出呼吸感。
                    modifier = Modifier.size(
                        if (splitBottomDock) 26.dp else lerpDp(28.dp, 27.dp, bounceFrac)
                    ),
                    // ⚠ 搜索键的字形同样不能写死 —— 它读的是同一个被插值的 scheme。
                    color = if (selectedTab == AppTab.Search) {
                        meloXAccent()
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    selected = selectedTab == AppTab.Search,
                )
            }
        }
    }
    }
    }
}

}

@Composable
private fun MeloXVerticalNavigation(
    selectedTab: AppTab,
    source: MusicSource,
    tabs: List<AppTab>,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
    compactProgress: Float = 0f,
    reserveMiniSlot: Boolean = false,
) {
    Box(
        modifier
            .fillMaxWidth()
            .animateContentSize().padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        // ★ 2026-11-11（两档）：Frosted 档侧栏导航与底栏 nav 同源 ——
        //   ⛔ 不再叠 Glasmio 面板（`LocalMeloXChromeFrosted=true` 时内部自动走
        //   frosted blur 分支；backdrop==null 时回落实心底色，低端机可用）。
        // 🔴 2026-11-14（用户：「横屏都走 glasmio」）：Ios27 档侧栏导航也换
        //   glasmio 玻璃面板（液态玻璃材质；柱状布局 + 内容不变，只是玻璃质感
        //   从 kyant0 折射换成 glasmio 光学，与竖屏/横屏 dock 完全同源）。
        val glasmioSide = MeloXSettingsRuntime.bottomBarMaterial.material == MeloXBottomBarMaterial.Ios27 &&
            LocalGlasmioBackdrop.current != null
        if (glasmioSide) {
            // 🔴🔴 2026-12-13（用户：「补全侧边的实现」）：侧栏整条**量成 0 高**的真因。
            //   `MeloXGlasmioGlassPanel` 的内容槽被塞进 `GlassSurface(Modifier.matchParentSize())`
            //   的 content slot，而 `matchParentSize` 的子项**不参与父 Box 测量**
            //   ⇒ 父 Box 没有任何尺寸来源 ⇒ 面板量到 0×0，只剩外层 padding 的 16dp。
            //   真机 SIDEDBG 实证：`verticalNav size=198 x 44`（= 72dp 宽、16dp 高），
            //   侧栏因此整条不可见（屏幕上只剩左缘一条 198×44 的细线）。
            //   ⇒ 由调用方**显式给高度**：每项 56dp + 上下 8dp。超出可用高度时
            //     `height()` 仍会被父约束夹住，内容在 `verticalNavContent` 内部滚动。
            val railItems = if (compactProgress > 0.5f) 2 else tabs.size + 1
            MeloXGlasmioGlassPanel(
                shape = Capsule(),
                containerColor = bottomGlassSurfaceColor(),
                modifier = Modifier.fillMaxWidth().height(56.dp * railItems + 16.dp),
                appearance = MeloXSettingsRuntime.bottomBarMaterial.toGlasmioAppearance(),
            ) { verticalNavContent(compactProgress, selectedTab, source, tabs, onSelect, reserveMiniSlot) }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .meloXLiquidBottomBar(
                        shape = Capsule(),
                        tint = bottomLiquidGlassTint(),
                        surfaceColor = bottomGlassSurfaceColor(),
                        luminanceLayer = LocalBottomBarLuminanceLayer.current,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { verticalNavContent(compactProgress, selectedTab, source, tabs, onSelect, reserveMiniSlot) }
        }
    }
}

/**
 * 侧栏档迷你栏（迷你栏位置 = Left / Right）的高度。
 *
 * ⚠ 必须与原版 `MeloXIOSMiniPlayer(vertical = true)` 同口径：**236dp**
 *   （`MeloXIOSMiniPlayer.kt` 的 `miniHeight = if (vertical) lerpDp(236.dp, 48.dp, compact)`）。
 *   竖排内容：封面 40 + 标题两行 + 歌手一行 + 播放键 40 + 下一首 40，项间距 6dp。
 *   ⛔ 别为了"好看"自行缩短 —— 用户明确对比过「比原版短」。
 */
private val MeloXSideMiniRailHeight = 236.dp

/**
 * 侧栏档的**竖排迷你栏**（用户 2026-12-13：「迷你栏的侧边没有补全」）。
 *
 * 为什么需要它：迷你栏位置的 `Left` / `Right` 是 `vertical == 0` 的**侧栏档**，
 * 语义与导航侧栏一致 —— 一条贴边的竖柱。而 glasmio 迁移后，真实迷你栏被搬进了
 * sheet 的 `collapsedContent`（只有「横向条」这一种形态），于是侧栏档的迷你栏
 * 仍被画成横跨半屏的横条、还压在导航竖柱底部（真机截图实证）。
 *
 * 落位交给 `MeloXPositionedChrome`：它对 `position.isSideRail` 的槽位会把子项
 * 约束成 `railWidth`（72dp）宽、摆在该侧边缘并垂直居中；同侧还有导航竖柱时
 * 由 `meloXChromeArea` 自动**内缩一个 railWidth** ⇒ 两根竖柱并排、互不重叠。
 * ⇒ 本组件只管**竖排内容与玻璃**，不自己算坐标。
 *
 * ⚠ 玻璃契约（本项目踩过多次）：面板必须**显式给高度**。`MeloXGlasmioGlassPanel`
 *   的内容槽挂在 `matchParentSize()` 上，不参与父 Box 测量 ⇒ 不给高度就量成 0×0。
 */
@Composable
private fun MeloXSideMiniRail(
    canOpen: Boolean,
    artworkUrl: String?,
    title: String,
    artist: String,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glasmioSide = MeloXSettingsRuntime.bottomBarMaterial.material == MeloXBottomBarMaterial.Ios27 &&
        LocalGlasmioBackdrop.current != null
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            // ── 封面 + 标题 + 歌手（整块点击 = 打开播放页，与横向迷你栏同语义）──
            val artwork = com.lladlam.melox.ui.player.meilox.rememberMeiloxArtwork(artworkUrl)
            Column(
                Modifier.fillMaxWidth().clickable(enabled = canOpen, role = Role.Button, onClick = onClick),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(com.kyant.capsule.ContinuousRoundedRectangle(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (artwork != null) {
                        Image(
                            painter = artwork.second,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        // 无封面时给一块主题色兜底 + 音符，避免出现一个空洞。
                        Box(
                            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            MeloXSymbolIcon(
                                symbol = MeloXSymbol.MusicNote,
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                iconSize = 20.sp,
                            )
                        }
                    }
                }
                Text(
                    text = title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // ── 播放 / 暂停 ──
            Box(
                Modifier
                    .size(40.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .clickable(role = Role.Button, onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                MeloXSymbolIcon(
                    symbol = if (isPlaying) MeloXSymbol.Pause else MeloXSymbol.Play,
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    iconSize = 20.sp,
                )
            }
            // ── 下一首 ──
            Box(
                Modifier
                    .size(40.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .clickable(role = Role.Button, onClick = onNext),
                contentAlignment = Alignment.Center,
            ) {
                MeloXSymbolIcon(
                    symbol = MeloXSymbol.Next,
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    iconSize = 20.sp,
                )
            }
        }
    }
    if (glasmioSide) {
        MeloXGlasmioGlassPanel(
            shape = Capsule(),
            containerColor = bottomGlassSurfaceColor(),
            modifier = modifier.fillMaxWidth().height(MeloXSideMiniRailHeight),
            appearance = MeloXSettingsRuntime.bottomBarMaterial.toGlasmioAppearance(),
        ) { content() }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .height(MeloXSideMiniRailHeight)
                .meloXLiquidBottomBar(
                    shape = Capsule(),
                    tint = bottomLiquidGlassTint(),
                    surfaceColor = bottomGlassSurfaceColor(),
                ),
        ) { content() }
    }
}

/** 侧栏导航的竖排内容（图标 + 文字 + 滚动，材质由调用方决定）。 */
@Composable
private fun verticalNavContent(
    compactProgress: Float,
    selectedTab: AppTab,
    source: MusicSource,
    tabs: List<AppTab>,
    onSelect: (AppTab) -> Unit,
    reserveMiniSlot: Boolean,
) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PluginUiEntries(PluginUiSlot.Navigation, compact = true, entryLabel = "扩展")
        (if (compactProgress > .5f) listOf(
            if (selectedTab == AppTab.Search) tabs.firstOrNull() ?: AppTab.Settings else selectedTab,
            AppTab.Search,
        ) else tabs + AppTab.Search).distinct().forEach { tab ->
            if (tab == AppTab.Search && compactProgress > .5f && reserveMiniSlot) Spacer(Modifier.height(56.dp))
            val active = tab == selectedTab
            val color = if (active) meloXAccent() else MaterialTheme.colorScheme.onSurface
            Column(
                Modifier.fillMaxWidth().height(56.dp)
                    .semantics { selected = active }
                    .clickable(role = Role.Tab, onClick = { onSelect(tab) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                RootGlyphIcon(tab.rootGlyph(), Modifier.size(24.dp), color, selected = active)
                Text(tab.titleFor(source), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = color)
            }
        }
    }
}

@Composable
private fun RowScope.RootTabButton(
    title: String,
    glyph: RootGlyph,
    selected: Boolean,
    // ⚠ **只上强调色，不动字形/语义** —— 专给「毛玻璃模式下没有水珠指示器」用。
    //   为什么不直接复用 `selected`：`selected` 是**三件事捆在一起**的开关 ——
    //     ① `desiredForeground` 的强调红；② `RootGlyphIcon` 的 Fill/Regular 字形；
    //     ③ 语义 `selected`。
    //   而液态模式透过水珠看到的那张图来自 **L2 捕获层**，那里是恒 `selected = false`
    //   ⇒ 折射出来的是 **Regular 轮廓 + 强调红 + SemiBold 标签**。
    //   若毛玻璃模式直接传 `selected = true`，字形会跳成 Fill ⇒ 同一个 tab 在两种
    //   模式下的**图标形状**都对不上（「毛玻璃模式的房子是实心的，玻璃模式是空心的」）。
    //   ⇒ 拆出这个参数，让毛玻璃模式与液态模式的观感逐项相等。
    selectedTint: Boolean = false,
    labelAlpha: Float,
    // 原先这里有个 `dark: Boolean` 且完全没人用。改成「整棵子树插值配色」后，
    // 前景直接读 `colorScheme.onSurface` 就会跟着动 ⇒ 该参数连调用点一并删掉。
    interactive: Boolean = true,
    // ⚠ **「指示器划过才变色」的全部机关就在这一个参数**（`colorFilterTint`）：
    //   非 null ⇒ 该 tab 无条件用这个颜色（`selected` 被无视），用于 **L2 隐形捕获层**，
    //   把整层 tab 都染成强调色；层本身 `alpha(0f)` 看不见，**只有水珠采样到的那一格会被"照"出来**
    //   ⇒ 水珠移到哪，哪格就亮成强调色 —— 不需要任何逐 tab 动画。
    //   L1 可见面板传 null ⇒ `selected` 生效（MeloX 保留红色口径）。
    colorFilterTint: Color? = null,
    // 2026-10-02 新增：iOS 风格「感知对比度增强」的内容颜色补偿。
    //   非 null 时覆盖默认的 `onSurface.copy(0.78f)`，用于 L1 可见面板的选中 tab。
    //   优先级低于 `colorFilterTint`（L2 捕获层）和 `selectedTint`（毛玻璃模式），
    //   所以只在 L1 选中 tab 且算法激活时生效。
    contentColor: Color? = null,
    // 横屏分栏「底部档」时 nav 胶囊只有 48dp 高（SplitBottomDockChromeHeight），
    // 图标/字号若仍用 57dp 胶囊的比例（24dp 图标 + 11sp 文字）会在竖向挤爆。
    // true ⇒ 图标 20（占位盒 + iconSize 同值）、字号 10sp、上下 padding 2dp，
    // 与 48dp 高度成比例。
    compactMetrics: Boolean = false,
    onClick: () -> Unit,
) {
    val desiredForeground = when {
        colorFilterTint != null -> colorFilterTint
        // `selectedTint`（毛玻璃模式的强调色）与 `selected` 同色、同动画路径。
        selected || selectedTint -> meloXAccent()
        // 算法补偿色：iOS 风格「内容穿透指示器」的可读性补偿。
        contentColor != null -> contentColor
        // 回到 `colorScheme.onSurface` —— 外层 `BottomBarToneTheme` 已经把整套配色
        // 插值过，这个读值自己就会跟着动，**不需要**再在这里写端点。
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
    }
    val foreground by animateColorAsState(
        targetValue = desiredForeground,
        // ⚠ 2026-11-07 修「底栏变色慢」：原 `spring(0.84, 480)` 刚度太低，
        //   切 tab 时颜色从灰缓"爬"到红、还带轻微过冲，肉眼觉得迟钝。
        //   ⇒ 抬到临界阻尼 + 高刚度（与 MeloXNowPlayingCoreControls 快速变色
        //   口径  spring(1.0, 1500) 同档），颜色瞬时跟手，无颜色过冲晃动。
        animationSpec = spring(dampingRatio = 1f, stiffness = 1200f),
        label = "melox-tab-foreground",
    )
    // `GlassTabItem(scaleOverride = tabScale)` 的等价物：
    // Layer 2 捕获层里的 tab 内容随按压放大（1 → 1.2×），只影响**被水珠折射的那张图**。
    // 可见面板（Layer 1）不提供 LocalGlassTabScale ⇒ 默认恒 1f，不受影响。
    val tabScale = LocalGlassTabScale.current()
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = tabScale
                scaleY = tabScale
            }
            // ⚠ 2026-10-27 修「横屏分栏底部档时 tab 文字被截断」：
            //   48dp 胶囊（`SplitBottomDockChromeHeight`）里上下各 4dp padding 只剩 40dp，
            //   而「21dp 图标 + 12sp 行高」= 33dp 已经顶到边——真机放大图能看到
            //   齿轮图标上缘、选中 tab 文字下沿各被裁 1~2px（用户报「设置文字被截断」）。
            //   ⇒ compact 档把上下 padding 收到 2dp（省 4dp），给内容留出真实余量。
            //   竖屏（非 compact）仍是 4dp，观感零变化。
            .padding(horizontal = 4.dp, vertical = if (compactMetrics) 2.dp else 4.dp)
            .then(
                if (interactive) Modifier
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Tab,
                        onClick = onClick,
                    )
                    .semantics {
                        contentDescription = title
                        role = Role.Tab
                        this.selected = selected
                    }
                else Modifier.clearAndSetSemantics { },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // ★ 2026-10-27：占位盒与 `iconSize` 必须**同一个数**（见上方 kdoc）。
        // 2026-11-06：竖屏档 24 → 22sp，底栏四图标整体缩小一点点（用户要求），
        //   占位盒 + iconSize 仍同值，口径统一不变。
        val glyphSize = if (compactMetrics) 20.sp else 22.sp
        RootGlyphIcon(
            glyph = glyph,
            // 底栏所有 tab 现在都走 `MeloXSymbolIcon`（Home 已于 2026-10-25 迁入它的
            // 矢量分支，见 `MeloXSymbol.Home`），**不再有绕过统一口径的特例**。
            //   · Settings / Home：品牌矢量，内部用 `meloXVectorRenderSize(iconSize)`
            //     ⇒ 绘制盒由 `iconSize` 推导（占位盒再与之相交，两者同值 ⇒ 等价）。
            //   · 其余 tab：SF 字形，按 `iconSize`(sp) 渲染，**不受占位盒约束**
            //     （Canvas 不裁剪，墨迹直接溢出）。
            // ⇒ 统一给 20/24（占位盒 + iconSize 同值）。旧版单独给 Home 23.6dp 的补偿，
            //   前提是全局 0.83 还在（23.6 × 0.825 ≈ 19.5dp 去对齐当时的 Library）；
            //   0.83 撤销后两者同比放大，该补偿已无意义并删除。
            modifier = Modifier.size(glyphSize.value.dp),
            // ⚠⚠ 2026-10-27 修「横屏底栏 tab 图标没优化、大到顶文字」：
            //   上一版只把**占位盒**压到 20dp，却漏了 [MeloXSymbolIcon] 的
            //   `iconSize`（默认 24.sp）⇒
            //     · SF 字形那 4~5 个 tab：`SfGlyphIcon` 的 `textSize` 仍按 24sp 算，
            //       墨迹 ≈ 23~24dp 画在 20dp 的 Canvas 里，**Canvas 不裁剪** ⇒ 上下各
            //       溢出 1.5~2dp，正好顶到下面 10sp 的文字 —— 就是用户看到的「顶」；
            //     · Home / Settings 走矢量分支，盒子由 `iconSize` 推导 ⇒ 真缩到 20dp。
            //   ⇒ 同一行出现「矢量 20dp / 字形 24dp」两种尺寸，且字形偏大。
            //   现在 `iconSize` 与占位盒同值 ⇒ 6 条绘制路径一起缩，口径统一。
            iconSize = glyphSize,
            color = foreground,
            selected = selected,
        )
        // compact 档再给图标/文字之间留 2dp 呼吸（48dp 胶囊里实测仍有余量：
        // 2dp padding + 20dp 图标 + 2dp + 11sp 行高 ≈ 35dp < 48dp）。
        if (compactMetrics) {
            Spacer(Modifier.height(2.dp))
        }
        Text(
            text = title,
            modifier = Modifier.graphicsLayer { alpha = labelAlpha },
            fontSize = if (compactMetrics) 10.sp else 11.sp,
            lineHeight = if (compactMetrics) 11.sp else 13.sp,
            // `colorFilterTint != null` 也算「强调」→ SemiBold
            // ⚠ `selectedTint` 也算：液态模式下透过水珠看到的标签就是 SemiBold
            //   （L2 恒 `colorFilterTint != null`）⇒ 毛玻璃模式必须同字重，否则
            //   「切到毛玻璃标签变细」。
            fontWeight = if (selected || selectedTint || colorFilterTint != null) {
                FontWeight.SemiBold
            } else {
                FontWeight.Medium
            },
            color = foreground,
        )
    }
}

private enum class RootGlyph { Home, Explore, Library, Podcasts, Downloads, Cloud, Settings, Search }

@Composable
@Suppress("UNUSED_PARAMETER")
private fun AppTab.titleFor(source: MusicSource): String = stringResource(titleRes)

private fun AppTab.rootGlyph(): RootGlyph = when (this) {
    AppTab.Home -> RootGlyph.Home
    AppTab.Explore -> RootGlyph.Explore
    AppTab.Library -> RootGlyph.Library
    AppTab.Podcasts -> RootGlyph.Podcasts
    AppTab.Downloads -> RootGlyph.Downloads
    AppTab.Cloud -> RootGlyph.Cloud
    AppTab.Settings -> RootGlyph.Settings
    AppTab.Search -> RootGlyph.Search
}

@Composable
private fun RootGlyphIcon(
    glyph: RootGlyph,
    modifier: Modifier,
    color: Color,
    // ⚠ 2026-10-27：这是**墨迹字号**，不是占位盒尺寸。
    //   · SF 字形：按它算 `textSize` ⇒ 墨迹 = 本值 × ink_h/em，**与占位盒无关**。
    //   · 矢量（Home/Settings/…）：绘制盒由它推导（[meloXVectorRenderSize]）。
    //   ⇒ 调用方想改图标大小，**两个都要给**（同值），只改 modifier 对 SF 字形无效。
    iconSize: TextUnit = 24.sp,
    selected: Boolean = false,
) {
    MeloXSymbolIcon(
        symbol = when (glyph) {
            RootGlyph.Home -> MeloXSymbol.Home
            RootGlyph.Explore -> MeloXSymbol.Explore
            RootGlyph.Library -> MeloXSymbol.Library
            RootGlyph.Podcasts -> MeloXSymbol.RadioWaves
            RootGlyph.Downloads -> MeloXSymbol.Download
            RootGlyph.Cloud -> MeloXSymbol.Cloud
            RootGlyph.Settings -> MeloXSymbol.Settings
            RootGlyph.Search -> MeloXSymbol.Search
        },
        modifier = modifier,
        color = color,
        iconSize = iconSize,
        variant = if (selected) MeloXSymbolVariant.Fill else MeloXSymbolVariant.Regular,
    )
}


// ── 转场期底栏玻璃「录制降频」（2026-10-26 **已整体回退**）──────────────────────
// 用户 10:35 口径：「**改底栏帧率之前，完全是正常和符合我心意的**」⇒ 连同当天所有
// 播放器动画改动一起回退。**本轮不再保留任何降频代码**（tick / derivedStateOf /
// 切 draw 失效源的常量全部删除），`drawBehind` 恢复成逐帧读 `recedeFraction()`。
//
// 情报留档（以后要重做请重新设计，别照抄，尤其**别和动画改动混在同一个包里验证**）：
// · 录制点是 recede Box 上的 `layerBackdrop`（`graphicsLayer` 之外，唯一一处平行层）；
//   转场期靠 `drawBehind { recedeFraction() }` 每帧强制失效 ⇒ 每帧整屏 `recordLayer`
//   + **18.25MB** 纹理上传，是 morph 期 RenderThread `issue` 13~17ms 的最大一块。
// · 当时做法：把失效源换成 16ms 低频 tick ⇒ 上传降到 ≈9.1MB/帧、玻璃滞后 ≤16ms；
//   录制节点**永不 detach**（detach 后 kyant `drawBackdrop` 直接 return ⇒ 玻璃只剩
//   底色 = 半透明，用户明令不许再出现）⇒ 结构上不可能半透明。
// · ⚠ 副作用未定论：帧率提升本身可能让人**主观觉得动画变快**（更顺 = 更快）。
//   这就是为什么它必须单独出一个包验证，不能和 master 曲线改动一起上。


private fun smoothStep(value: Float, start: Float, end: Float): Float {
    if (end <= start) return if (value >= end) 1f else 0f
    val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun lerpDp(start: Dp, end: Dp, progress: Float): Dp =
    (start.value + (end.value - start.value) * progress.coerceIn(0f, 1f)).dp

/**
 * 与 [lerpDp] 相同，但**不夹** fraction —— 专供带过冲的几何。
 *
 * ⚠ 必须用这个版本，否则弹簧的过冲会在最后一步被 [lerpDp] 吃掉，Q 弹永远看不见。
 * fraction 由 [sprungFrac] 产出，已限幅，不会把布局撑爆；但**外扩方向**是否安全
 * 取决于该几何周围有没有邻居 —— 现在这件事交给**弹簧参数自己**，不再做事后压缩：
 * nav 展开方向的越界量由 `MeloXSprings.BottomBarExpandBounce` 定死在 6.02dp
 * （右预算 4dp + 左侧让出 2dp），再按 `NavExpandLeftShare` 落到两端；
 * 收缩方向由 0.30 那条管着（10.30dp，四周没有邻居）。
 */
private fun lerpDpBouncy(start: Dp, end: Dp, fraction: Float): Dp =
    (start.value + (end.value - start.value) * fraction).dp

/**
 * 让 Layer 2（隐形捕获层）里的
 * tab 内容在按压时整体放大（`lerp(1f, 1.2f, pressProgress)`）。
 *
 * ⚠ 它**只影响捕获层的背板内容**（= 被水珠折射的那张图），不影响可见面板 ——
 * 所以「按压时图标放大」这件事在本项目只表现为折射内容的呼吸感。
 */
private val LocalGlassTabScale: ProvidableCompositionLocal<() -> Float> =
    staticCompositionLocalOf { { 1f } }

/**
 * 恒定的 status bar 高度 [WindowInsets]，**不受系统栏 hide/show 影响**。
 *
 * ⚠ 为什么不用 `WindowInsets.statusBars.ignoringVisibility()`：Compose 的
 * `ignoringVisibility()` 扩展在当前 BOM 版本里不可用（unresolved reference）。
 * 这里改用 Android ViewCompat 取 `getInsetsIgnoringVisibility` 的真实高度，
 * 与 [com.lladlam.melox.ui.player.meloXPlayerStatusBarsPadding] 同一取数路径。
 *
 * 用途：给 recede 背景页 Scaffold 当 `contentWindowInsets`。沉浸播放时状态栏
 * 被 `hide()`，可见 inset 归 0，普通 `statusBars` 会塌陷、返回时弹回真实高度
 * ⇒ 背景页顶部跳变（抽搐）。用本函数返回稳定高度让 padding 恒定；调用方再用
 * `consumeWindowInsets(WindowInsets.statusBars)` 让子级拿到的 statusBars 归零，
 * 避免它们的 `statusBarsPadding()` 在这份稳定 padding 之上重复叠加。
 */
@Composable
private fun stableStatusBarsInsets(): WindowInsets {
    val view = LocalView.current
    val density = LocalDensity.current
    var stableTopPx by remember { mutableIntStateOf(0) }

    // ⚠ 缓存**只在拿到 >0 的值时写入**，隐藏期间保留上一次真实高度（真正的稳定）。
    //   部分 ROM 在 `hide(statusBars)` 后连 `getInsetsIgnoringVisibility` 也返 0 ⇒ 照单写入
    //   会让 padding 随显隐 0↔真实高度跳，退出沉浸时页面下移。
    //   ⚠⚠**不要用 `insets.isVisible(statusBars)` 当守卫**：vivo 上它可能恒为 false（或首帧
    //   insets 尚未派发），加了就导致缓存**一次都没被写入**、恒为 0 ⇒ 内容顶到状态栏底下
    //   （真机症状：歌单页按钮顶到最上面）。只看 `v > 0` 即可：隐藏时自然为 0、保持旧值。
    DisposableEffect(view) {
        ViewCompat.getRootWindowInsets(view)?.let { insets ->
            val v = maxOf(
                insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top,
                insets.getInsets(WindowInsetsCompat.Type.statusBars()).top,
            )
            if (v > 0) stableTopPx = v
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val v = maxOf(
                insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top,
                insets.getInsets(WindowInsetsCompat.Type.statusBars()).top,
            )
            if (v > 0) stableTopPx = v
            insets
        }
        onDispose {
            ViewCompat.setOnApplyWindowInsetsListener(view, null)
        }
    }

    return remember(stableTopPx, density) {
        WindowInsets(0.dp, with(density) { stableTopPx.toDp() }, 0.dp, 0.dp)
    }
}

/**
 * 底部 chrome 的**稳定**底部内边距：走 ViewCompat 直接读 `navigationBars` 的
 * **忽略可见性**真实高度，而不是用 `Modifier.navigationBarsPadding()`。
 *
 * 为什么（2026-09-29 真机回归）：edge-to-edge（`setDecorFitsSystemWindows(false)`）之后
 * content frame 铺满整屏，底栏胶囊的抬高就**全靠** Compose 的 `navigationBars` inset。
 * 真机 iQOO 15 竖屏实测底栏内容底沿 = 屏底 − 8dp，正好少了 72px = 导航栏高度
 * ⇒ 这条传播链读到 0，胶囊直接压到系统手势条（小白条）上。
 *
 * 改用与 [stableStatusBarsInsets] 同源的取数路径（`getRootWindowInsets` +
 * `getInsetsIgnoringVisibility`）：既不依赖 insets 传播链，也不会随系统栏 hide/show 跳变。
 *
 * ⚠ **不注册** `setOnApplyWindowInsetsListener`（它是**覆盖式**的，会和
 *   [stableStatusBarsInsets] / [meloXPlayerStatusBarsPadding] 互踩），改为轮询到拿到为止；
 *   转屏后按 screenWidthDp/screenHeightDp 重新读取。
 */
@Composable
private fun Modifier.stableNavigationBarsPadding(): Modifier = composed {
    val view = LocalView.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    var navBottomPx by remember(view, configuration.screenWidthDp, configuration.screenHeightDp) {
        mutableIntStateOf(meloXStableNavigationBottomPx(view))
    }
    LaunchedEffect(view, configuration.screenWidthDp, configuration.screenHeightDp) {
        // 🔴🔴 2026-11-14（用户：「横竖屏切换后**偶发**」）：
        //   转屏后最初若干帧 `getRootWindowInsets` 拿到的还是旧方向的值 / 干脆是 0
        //   （同源记录见 `MeloXPlayerInsets` 的 KDOC）。旧实现「读到 0 就只再试 1 秒、
        //   之后永不重读」⇒ 一旦那 1 秒窗口里全是 0，这条 padding 就**永久定在 0**，
        //   表现为「偶发地底栏贴住小白条，不重启好不了」。
        //   现在的规则：
        //   ① 兜底链保证**第一帧就不是 0**（手势区/系统 dimen），先顶上；
        //   ② 每 80ms 复查，**只认 `navigationBars` 自己的非 0 值**（权威值），
        //      它一旦到位就覆盖兜底估值并收工 —— 允许从估值**变小**成真值；
        //   ③ 权威值最多盯 ~10s（转屏 + 窗口重建够用），退出后不再轮询。
        // 🔴🔴 2026-11-15（用户：「有时候底栏迷你栏会丢间距」）：
        //   旧版 `repeat(120)` ≈10s 后**永久停止复查** —— 若这段窗口里系统栏
        //   因为沉浸/键盘/转屏一直上报 0（或后来又变成 0），padding 就锁死在 0，
        //   不重启好不了。改成：收敛后仍低频复查（500ms），只要值变化就自愈；
        //   且**绝不把已拿到的有效值往 0 回退**（只在权威值/兜底值非 0 时更新）。
        var settled = false
        while (true) {
            val raw = meloXNavigationBarsBottomPx(view)
            val px = if (raw > 0) raw else meloXStableNavigationBottomPx(view)
            if (px > 0 && px != navBottomPx) navBottomPx = px
            settled = raw > 0
            delay(if (settled) 500L else 80L)
        }
    }
    Modifier.padding(bottom = with(density) { navBottomPx.toDp() })
}

/**
 * 「底部系统栏让位」的真实像素高度，供 [stableNavigationBarsPadding] 使用。
 *
 * 取数顺序（**只在读到 0 时才往下退**，竖屏正常机型第一条就命中 ⇒ 行为与旧版逐像素相同）：
 * ① `navigationBars`（忽略可见性）—— 竖屏 / 三键导航的正解；
 * ② `mandatorySystemGestures.bottom` —— 横屏手势导航：vivo 把底边手势条从
 *    `navigationBars` 里摘出去（该通道报 0），但手势区仍在，这条会给出手势带高度；
 * ③ `systemGestures.bottom` —— ② 也被系统清零时的同源退路；
 * ④ 全为 0 ⇒ 用 `navigation_bar_height`（android 系统 dimen，`getIdentifier`
 *    读资源不涉 hidden API）兜底，并**钳到 24dp**：手势条带宽度的实际上限，
 *    避免三键导航的 48dp 被误用在手势导航机上。
 *
 * ⚠ 2026-11-14 为什么要有 ②③④（用户：「横竖屏切换后**偶发**碰到屏幕小白条」）：
 *   转屏后最初若干帧 `getRootWindowInsets` 可能给 0 / 旧方向的值（同源记录见
 *   `MeloXPlayerInsets`），而旧实现读到 0 就再无兜底 ⇒ 偶发贴底且不重启不恢复。
 *   这里补齐后，胶囊底沿 = 白条上沿 + chrome 自带 8dp，且第一帧就不会是 0。
 *
 * ⚠ 只有 ① 为 0 时才打一行日志（`MeloXChromeInset`），用来在真机上确认到底命中哪一条。
 */
private fun meloXStableNavigationBottomPx(view: android.view.View): Int {
    val nav = meloXNavigationBarsBottomPx(view)
    if (nav > 0) return nav
    // ⚠ 这里**不再提前 return 0**（`getRootWindowInsets` 为 null = 根 view 还没 attach，
    //   正是转屏/重建首帧的常态）⇒ 一律走到最后那条资源兜底，保证「第一帧就非 0」。
    val insets = ViewCompat.getRootWindowInsets(view)
    val mandatory = insets
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.mandatorySystemGestures())?.bottom ?: 0
    if (mandatory > 0) {
        meloXLogChromeInset("nav=0 -> mandatorySystemGestures.bottom=$mandatory px", mandatory)
        return mandatory
    }
    val gesture = insets
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemGestures())?.bottom ?: 0
    if (gesture > 0) {
        meloXLogChromeInset("nav=0 mandatory=0 -> systemGestures.bottom=$gesture px", gesture)
        return gesture
    }
    val res = view.resources
    val id = res.getIdentifier("navigation_bar_height", "dimen", "android")
    val fromRes = if (id != 0) res.getDimensionPixelSize(id) else 0
    val capped = fromRes.coerceAtMost((24 * res.displayMetrics.density).toInt())
    // 🔴 2026-11-15：连系统 dimen 都拿不到时**不能返回 0**（0 ⇒ 胶囊直接压在小白条上）。
    //   手势导航条的真实高度上限 24dp，取其一半 12dp 作为硬下限：宁可稍高一点，
    //   也绝不贴底；等权威 nav inset 到位后轮询会立刻覆盖成真值。
    val floor = (12 * res.displayMetrics.density).toInt()
    val safe = maxOf(capped, floor)
    meloXLogChromeInset("all insets 0 -> navigation_bar_height=$fromRes px, use $safe px", safe)
    return safe
}

/**
 * 兜底取值的日志节流：轮询每 80ms 读一次，若逐次打印会把 logcat 刷满
 * （实测每次转屏 120 行），这里只在**取值发生变化**时落一行。
 */
private var meloXLastChromeInsetLog = Int.MIN_VALUE
private fun meloXLogChromeInset(msg: String, px: Int) {
    if (px == meloXLastChromeInsetLog) return
    meloXLastChromeInsetLog = px
    Log.i("MeloXChromeInset", msg)
}

/**
 * 只读 `navigationBars`（忽略可见性）的**原始**底高，0 表示「还没拿到 / 不可信」。
 * 与 [meloXStableNavigationBottomPx] 分开是为了让轮询能区分「兜底估值」和「权威值」：
 * 权威值到位后要能**覆盖**估值（哪怕更小），而估值只能顶班、不能当作已收敛。
 */
private fun meloXNavigationBarsBottomPx(view: android.view.View): Int =
    ViewCompat.getRootWindowInsets(view)
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars())
        ?.bottom ?: 0

/**
 * 横屏「关闭分屏」（unified）顶部 tab 栏 —— **毛玻璃档**实现（2026-12-16）。
 *
 * ### 为什么需要它
 * 2026-12-13 按 meilox 做的「横屏关分屏 ⇒ tab 挪到顶部」只写了 **Ios27（glasmio 液态）**
 * 一档：顶部槽直接调 `MeloXTopTabBar`（内部是库的 `GlasmioTabBar`，材质恒为液态折射）。
 * 用户 2026-12-16 复现并指出：**毛玻璃档没有对应实现** —— 顶栏仍是液态材质，
 * 而底部老引擎又缺「横屏关分屏不画底栏」的闸门 ⇒ 横屏关分屏时同时出现
 * 「顶部液态 tab 栏」+「底部竖屏 4 图标底栏」，即用户报的「顶栏 tab / 底栏错乱」。
 *
 * ### 形态（与 glasmio 版逐项对齐，只换材质）
 * · 宽度上限 560dp（meilox `topBarPreferredWidth = min(560.dp, …)`），高度 44dp；
 * · 选中态 = 胶囊 pill（surface 实色）+ 强调色图标/文字；未选中 = 62% onSurface；
 * · 尾部独立搜索圆（36dp）—— 与 glasmio 版 `searchKey` 同语义（搜索不在 items 里）；
 * · 玻璃走 `meloXGlassSurface` 的毛玻璃分支（`frostedBlurRadius` / `frostedSaturation`
 *   取顶栏那组常量，与 `MeloXGlasmioBackButton` 毛玻璃档同源）。
 *
 * ⚠ 搜索键矩形必须上报给 `chromeOcclusion.searchRect`（与 glasmio 版同一用途），
 *   否则播放页打开动画的遮挡门控会拿一个不存在的搜索键去比。
 */
@Composable
private fun MeloXTopTabBarFrosted(
    selectedTab: AppTab,
    visibleRootTabs: List<AppTab>,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
    onSearchBoundsChanged: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
) {
    val tabs = visibleRootTabs.filter { it != AppTab.Search }
    val accent = meloXAccent()
    val onSurface = MaterialTheme.colorScheme.onSurface
    val idleColor = onSurface.copy(alpha = 0.62f)
    val pillColor = MaterialTheme.colorScheme.surface
    val density = LocalDensity.current
    // 🔴🔴 2026-12-16（用户：「我的意思是拖拽指示器滑动，跟液态玻璃模式那个差不多，
    //   只不过限定在 Android13 以下能用的设计」）：
    //   **可拖拽指示器** —— 按住胶囊横向拖，指示器跟手走；松手吸附到最近的 tab 并切换。
    //   与液态档（`MeloXBottomChrome` 的 `dampedDock` / 水珠）同一套心智，但**纯几何**：
    //   只有 offset/width 两个布局量 + `detectHorizontalDragGestures`，
    //   不依赖 API 33+ 的 lens/折射 ⇒ Android 13 以下照样生效。
    //   ⚠ 松手不做弹簧/回弹（用户明确「不用带动效」）：`dragOffset` 直接归零，
    //     指示器落到新 tab 的原位。
    // ⚠ 用 px 不用 Dp：`onGloballyPositioned` 给 px、拖拽量也是 px，
    //   全程不换单位 ⇒ 不会因取整出现 1~2px 错位。
    val tabRects = remember { mutableStateListOf<androidx.compose.ui.geometry.Rect>() }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    Row(
        modifier = modifier
            .widthIn(max = MeloXTopTabBarFrostedWidth)
            // 🔴🔴 2026-12-16（用户：「明显顶栏长的不一样，长度，字号都不一样」）：
            //   **不要铺满** —— 库的 `GlasmioTabBarDefaults.preferredWidth()` 是
            //   `ContentPadding×2 + Σ(每个 tab 的自然宽)`（内容宽，不是 560dp）；
            //   560dp 只是 `widthIn(max=…)` 的上限。之前这里 `fillMaxWidth()`
            //   ⇒ 量到胶囊 544dp，而 glasmio 版只有 **325dp**（真机像素实测 893px@2.75x）。
            .height(MeloXTopTabBarFrostedHeight)
            .meloXGlassSurface(
                shape = com.lladlam.melox.ui.glass.MeloXShapes.capsule,
                material = com.lladlam.melox.ui.glass.MeloXGlassMaterial.Regular,
                surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.62f),
                frostedBlurRadius = com.lladlam.melox.ui.glass.MeloXTopBlurPlainRadiusKyant,
                frostedSaturation = com.lladlam.melox.ui.glass.MeloXTopBlurPlainSaturation,
            )
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.fillMaxHeight()) {
            // ── 指示器（画在文字**之下**，与 glasmio 版层次一致）──
            // 宽度 = 当前选中 tab 的宽（各 tab 文字宽不同 ⇒ 指示器宽度不等），
            // 位置 = 该 tab 的 left + 拖拽位移。拖拽期只重绘不重组（offset 是 lambda 版）。
            val selectedIndex = tabs.indexOf(selectedTab)
            if (selectedIndex >= 0 && tabRects.size == tabs.size) {
                val rect = tabRects[selectedIndex]
                Box(
                    Modifier
                        .offset { IntOffset((rect.left + dragOffset).roundToInt(), 0) }
                        .width(with(density) { rect.width.toDp() })
                        .fillMaxHeight()
                        .padding(vertical = 4.dp)
                        .clip(com.lladlam.melox.ui.glass.MeloXShapes.capsule)
                        .background(pillColor),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .pointerInput(tabs, selectedTab) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragOffset = 0f },
                            // 松手落点：取「指示器中心」最近的那个 tab，然后 `dragOffset` 归零
                            // （指示器直接落到新 tab 原位，无弹簧/无回弹 —— 用户明确不要动效）。
                            // ⚠ 必须用**同一个** px 坐标系：`tabRects` 相对 tabs Row，指示器也在其中。
                            onDragEnd = {
                                val from = tabs.indexOf(selectedTab)
                                if (from >= 0 && tabRects.size == tabs.size) {
                                    val center = tabRects[from].left + tabRects[from].width / 2f + dragOffset
                                    val target = tabRects.indices.minByOrNull { index ->
                                        abs(tabRects[index].left + tabRects[index].width / 2f - center)
                                    }
                                    dragOffset = 0f
                                    if (target != null && target != from) onSelect(tabs[target])
                                } else {
                                    dragOffset = 0f
                                }
                            },
                            onDragCancel = { dragOffset = 0f },
                        ) { _, dragAmount ->
                            dragOffset += dragAmount
                        }
                    },
            ) {
                tabs.forEachIndexed { index, tab ->
                    val selected = tab == selectedTab
                    Box(
                        modifier = Modifier
                            // ⛔ 不用 `weight(1f)`：那是「在固定宽度里均分」，而 glasmio 版是
                            //   **内容自然宽**（每个 tab = 文字宽 + 左右内边距）。见上方宽度注释。
                            .fillMaxHeight()
                            .padding(vertical = 4.dp)
                            .clip(com.lladlam.melox.ui.glass.MeloXShapes.capsule)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                role = Role.Tab,
                            ) { onSelect(tab) }
                            .onGloballyPositioned { coords ->
                                val rect = coords.boundsInParent()
                                while (tabRects.size <= index) {
                                    tabRects.add(androidx.compose.ui.geometry.Rect.Zero)
                                }
                                tabRects[index] = rect
                            }
                            // 每 tab 的左右内边距：量到 glasmio 版 tab 宽 ≈ 66dp（2 字 31dp + 2×16dp）。
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 🔴 2026-12-16（用户：「顶部 tab 有毛玻璃了，但是多了图标，我要的是
                        //   除了材质，其他都一样」）：**只保留文字**。
                        //   glasmio 版（`GlasmioTabBar`）的 tab 就是纯文字 + 选中 pill，
                        //   本组件是它的材质替身 ⇒ 结构必须逐项相同，⛔ 不要再加图标。
                        // 🔴 2026-12-16（「字号也不一样」）：真机量 glasmio 版「首页」字块
                        //   86×44px@2.75x（≈31×16dp）⇒ 对应 17sp / Medium（iOS tab 标准字号），
                        //   而 `labelLarge` 是 14sp ⇒ 之前明显偏小。
                        Text(
                            text = stringResource(tab.titleRes),
                            color = if (selected) accent else idleColor,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .padding(start = 2.dp, end = 2.dp)
                // 库常量 `GlasmioTabBarDefaults.ActionWidth = 54dp` / `IndicatorHeight = 36dp`。
                .size(width = 54.dp, height = 36.dp)
                .clip(com.lladlam.melox.ui.glass.MeloXShapes.capsule)
                // ⚠ 不加任何底色/描边：glasmio 版的搜索键就是**裸图标**（无独立圆底），
                //   本组件只换材质，⛔ 不要在这里加一层背景。
                .onGloballyPositioned { onSearchBoundsChanged?.invoke(it.boundsInWindow()) }
                .clickable(
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                ) { onSelect(AppTab.Search) },
            contentAlignment = Alignment.Center,
        ) {
            RootGlyphIcon(
                glyph = RootGlyph.Search,
                modifier = Modifier.size(16.dp),
                color = idleColor,
                iconSize = 16.sp,
            )
        }
    }
}

/** 毛玻璃档顶部 tab 栏的宽度上限 / 高度（与 glasmio 版 `MeloXTopTabBarMaxWidth` / 44dp 同口径）。 */
private val MeloXTopTabBarFrostedWidth = 560.dp
private val MeloXTopTabBarFrostedHeight = 44.dp
