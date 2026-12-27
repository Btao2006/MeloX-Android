package com.lladlam.melox.ui.player

import com.lladlam.melox.core.network.originalArtwork
import androidx.activity.compose.BackHandler
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.Image
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.lladlam.melox.BuildConfig
import com.lladlam.melox.ui.MeloXSlideShapeCache
import com.lladlam.melox.ui.MeloXUiMotionRuntime
import com.lladlam.melox.ui.glass.LocalMeloXBackdrop
import com.lladlam.melox.ui.glass.LocalMeloXGlasmioCaptureRequests
import com.lladlam.melox.ui.glass.LocalPlayerGlassSnapshot
import com.lladlam.melox.ui.glass.LocalPlayerGlasmioBackdrop
import com.lladlam.melox.ui.glass.MeloXGlasmioCaptureRequests
import com.lladlam.melox.ui.glass.rememberPlayerGlassFeed
import com.lladlam.melox.ui.glass.rememberGlasmioLiveFrame
import io.github.neoruaa.glasmio.glass.render.backdrops.conditionalLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.rememberCrossWindowBackdrop
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.settings.MeloXPlayerBackgroundMode
import com.lladlam.melox.ui.settings.MeloXPlayerShell
import com.lladlam.melox.ui.settings.MeloXScreenAwakeMode
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences
import com.lladlam.melox.ui.layout.rememberMeloXWindowInfo
import com.lladlam.melox.core.network.MeloXSearchKind
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.material3.MaterialTheme
import com.lladlam.melox.ui.player.sheet.LocalPlayerSheet
import com.lladlam.melox.ui.player.sheet.acceptsPlayerInput
import com.lladlam.melox.ui.player.sheet.playerArtwork
import com.lladlam.melox.ui.player.sheet.rememberPlayerScreenCornerRadius

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MeloXIOSNowPlayingSharedHost(
    state: MeloXPlaybackUiState,
    onDismiss: () -> Unit,
    onNavigateSearch: (String, MeloXSearchKind) -> Unit = { _, _ -> },
    // ⚠ 三方合并遗留（2026-10-11）：上游 3f877ea 在此新增了 `onNavigateAlbum` /
    //   `onNavigateArtist`（播放页 ⋯ 菜单跳专辑 / 歌手），但本地侧**从来没有这条链路**
    //   —— `MeloXNowPlayingActionsSheet` 与下游 `NeteaseSongActionsOverlay` 都不带这两个
    //   参数，且 `MeloXPlaybackUiState` 也没有 `albumId` / `artistId`。
    //   ⇒ 完整采纳需要**连锁合并** ActionsSheet + SongActionsOverlay + UI state，
    //   会继续扩散，故本轮**整体退回本地 API**，该上游特性单独记为待办（见 PR 说明）。
    onOpenPlaybackSettings: () -> Unit,
    onLocalMetadataChanged: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    /**
     * 开合进度（0=收起，1=展开）——**单一状态源**，由 `MeloXApp` 传 `playerSheetState.progress`。
     *
     * 🔴🔴🔴 2026-11-27 重构：此前本宿主用
     * `animatedVisibilityScope.transition.animateFloat(...)` 取进度，那是
     * **第二个状态源**（`SeekableTransitionState`）的派生值；而上滑手势只驱动
     * `GlasmioBottomSheetState` ⇒ 该值停在 0 ⇒ 内容透明、展开完才显示（真机多次实证）。
     * meilox 只有 sheet 一个状态源（源码里没有 SeekableTransitionState 参与开合），
     * 所以这里改为显式接收 sheet 进度。`animatedVisibilityScope` 仅保留给
     * `sharedElement/sharedBounds` 的 API 需求，**不参与**任何进度计算。
     */
    openProgress: () -> Float,
    /**
     * 🔴🔴🔴 2026-11-27 重构：**单一状态源** —— sheet 的完整状态。
     *
     * 此前本宿主还接收 `closingIntent` / `transitionTargetOpen` 两个布尔（它们镜像
     * 已删除的 `SeekableTransitionState` 第二状态源），用于下沉/坐平/封面 sink 方向判据。
     * 现在方向一律从 sheet 单源派生：
     *   · 收起方向 = `sheetState.targetAnchor == collapsedAnchor`（`collapse/expand` 在
     *     `settle()` 里翻锚点；拖拽期 `snapTo`/`beginDrag` 不动锚点 ⇒ 「确定走向收起」
     *     的时机与原 `closingIntent` 逐字一致，见函数体顶部派生注释）。
     *   · 拖拽期行为由 `sheetState.isDragging` / `isTransitioning` 表达。
     * 默认 null ⇒ 其它调用点行为不变。
     */
    sheetState: com.lladlam.melox.ui.player.sheet.GlasmioBottomSheetState? = null,
    // ⚠ 由 MeloXApp 层传入（2026-09-30）：封面背景背板声明在更外层，以便迷你栏也能
    //   采样它做关闭过渡的交叉淡入。本函数只负责「录制」它。
    playerControlBackdrop: LayerBackdrop,
    onArtworkPageChanged: (Boolean) -> Unit = {},
    // 🔴🔴🔴 2026-11-25（用户：「开始搭动画吧」+ 最初报障「下拉播放页时不应该有上边缘
    //   也跟着往下缩，正常时整个卡片往下」）：
    //
    //   **几何交给 meilox `BottomSheet`（`PlayerSheetRenderer`）接管**。
    //
    //   为什么需要这个开关：本宿主原来的壳体几何走 `sharedBounds` +
    //   `ResizeMode.RemeasureToBounds`（见下方 `sharedShellModifier`）——
    //   `RemeasureToBounds` 的语义是「每帧按插值矩形**重新测量并重排内容**」。
    //   播放页从全屏收到迷你栏矩形时，上沿下移、下沿上移，且整页文字/封面被压缩重排
    //   ⇒ 用户看到的「上边缘也跟着往下缩」「动画不对」。
    //   meilox 的做法不是重排：`BottomSheet` 把内容放在一个**底边固定、高度收缩**的
    //   盒子里 clip 掉上沿，内容自身不参与收缩测量。
    //
    //   本开关为 true 时：
    //     · 不再挂 `sharedBounds`（跳过 RemeasureToBounds）；
    //     · 宿主保持 `fillMaxSize()` 原始尺寸不动 ⇒ 内容不缩放、不淡出、不重排
    //       （进度一律读 sheet 单源的 `openProgress()`，不再依赖 AV transition 停在 Entered）；
    //     · 收缩几何完全由外层 `MeloxBottomSheetPlayer`（meilox BottomSheet 三槽）负责。
    //
    //   🔴🔴🔴 2026-11-27 现状补充：播放页宿主的 `AnimatedVisibility` 已改成**常驻**
    //   （`visible = true`，meilox 口径：content 永远组合），因此即便本开关为 false，
    //   `sharedBounds` 的 morph 也不会再启动（AV transition 恒 Entered）——
    //   实测 `BoundsTransform` 0 次调用，外壳几何改由 `PlayerSheetRenderer` 发布。
    //   所以本开关的实际差异已经退化为「是否挂 sharedBounds 节点」；真正的几何来源
    //   恒为 meilox `BottomSheet`。封面的 `sharedElement` 飞行由 renderer 的
    //   `motionProgress` 驱动（它不依赖壳矩形）。
    //
    //   ⚠ 默认 false ⇒ 其它调用点行为完全不变（可回退）。
    shellGeometryFromSheet: Boolean = false,
) {
    // 🔴🔴🔴 2026-11-27 **重构：单一状态源** —— 方向全部从 `sheetState` 派生。
    //   此前本宿主接收 `closingIntent` / `transitionTargetOpen` 两个布尔参数（它们镜像
    //   已删除的 `SeekableTransitionState` 第二状态源），用于下沉 / 坐平 / 封面 sink 方向
    //   判据。现在 `closingIntent` = `sheetState.targetAnchor == collapsedAnchor`：
    //   · `collapse()/collapseSoft()`（closePlayer / 手势 settle 收起 / hasMedia 空快照
    //     兜底）会 `settle(collapsedAnchor)` ⇒ targetAnchor 翻到 collapsed ⇒ 方向确定；
    //   · `expand()`（openPlayer / intent 打开 / settle 回弹）⇒ targetAnchor == expanded；
    //   · **拖拽期 targetAnchor 不变**（onSeekCollapse 只 `snapTo(value)`，`beginDrag` 不
    //     改锚点）⇒ 与旧语义完全一致：拖拽阶段永不判定为「确定收起」（下沉不提前触发，
    //     松手回弹也不误触发）—— 这正是 2026-10-06 用户报障「下拉一点松手抽搐」的
    //     判据纪律，单源化后逐字保留。
    //   ⛔ 不直接用 `!isExpanded`：`isExpanded` 读 `value==expandedBound && !isDragging &&
    //     targetAnchor==expandedAnchor`，拖拽中 isDragging=true 会让它翻 false ⇒ 拖拽即
    //     被判「收起」⇒ 提前下沉（老 bug 复现）。
    //   sheetState 为 null（未传入）⇒ 旧参数默认值语义 `false`（不沉）。
    //
    //   ⛔ 必须经 `derivedStateOf` 提供：`targetAnchor` 是组合期裸读会订阅的 snapshot state，
    //     直接读会让整个宿主每帧重组。derived 只在 targetAnchor **翻转**时通知 ⇒ 零重组。
    val sheetClosingState = remember(sheetState) {
        derivedStateOf {
            sheetState != null &&
                sheetState.targetAnchor == com.lladlam.melox.ui.player.sheet.collapsedAnchor
        }
    }
    val closingIntent by sheetClosingState
    // 🔴🔴🔴 2026-11-27（宿主常驻化的配套修复）：本宿主的 `BackHandler` 必须自己门控。
    //
    //   重构前宿主只在「播放页挂载期间」组合（`AnimatedVisibility(visible = { value -> value })`
    //   由 SeekableTransitionState 驱动）⇒ 收起完成即整棵卸载 ⇒ 那个 BackHandler 天然只在
    //   播放页存在时生效。
    //   现在改成 meilox 口径的**常驻组合**（`visible = true`）⇒ BackHandler 会一直存在；
    //   而 Compose 的内层 BackHandler 会**先消费**事件（根级 `MeloXApp` 那个收不到）⇒
    //   迷你栏态 / 无播放时按返回键被本宿主吃掉，根级的「再按一次退出」永远不会触发。
    //   真机复现：收起态连按两次返回，App 不退出。
    //   ⇒ enabled 追加「播放页当前可见/可交互」（`isContentVisible`：展开或转场中）。
    //     收起完成 ⇒ false ⇒ 返回键交回根级；打开/拖拽/转场 ⇒ true ⇒ 播放页自己接管。
    //   ⚠ 必须经 `derivedStateOf`：`isContentVisible` 内部读 `value`（逐帧在变），
    //     组合期裸读会把整个宿主拖成每帧重组。derived 只在**布尔翻转**时通知。
    //   ⚠ `sheetState == null`（未接入 sheet 的其它调用点）⇒ 保持旧行为（恒启用）。
    val sheetContentVisibleState = remember(sheetState) {
        derivedStateOf { sheetState?.isContentVisible ?: true }
    }
    // A track transition updates the content inside the existing player. It must
    // not recreate the page/gesture state or send the shared element back to its
    // MiniPlayer bounds while the full-screen player is still open.
    val context = LocalContext.current.applicationContext
    // 🔬 重组探针：本宿主 scope 每次重组打一条（SideEffect 仅在成功重组后跑）。
    androidx.compose.runtime.SideEffect {
    }
    val rememberPlayerPage = MeloXSettingsPreferences.boolean(context, "playback_remember_page", true)
    var page by androidx.compose.runtime.saveable.rememberSaveable(rememberPlayerPage) {
        mutableStateOf(
            if (rememberPlayerPage) runCatching {
                MeloXNowPlayingPage.valueOf(
                    MeloXSettingsPreferences.string(context, "playback_last_page", MeloXNowPlayingPage.Artwork.name),
                )
            }.getOrDefault(MeloXNowPlayingPage.Artwork) else MeloXNowPlayingPage.Artwork,
        )
    }
    var transitionSourcePage by remember {
        mutableStateOf(MeloXNowPlayingPage.Artwork)
    }
    // 🔴🔴 2026-12-16（用户：「歌词按钮和队列按钮，点击会进入对应的页」）：
    //   横屏迷你栏的「歌词 / 队列」两键不在本宿主的组合子树里（它在 sheet 的
    //   collapsedContent），只能走 `MeloXNowPlayingIntents` 这个意图口 ——
    //   2026-12-13 建了它但**宿主侧一直没消费**（`consumePage()` 全仓 0 调用），
    //   ⇒ 迷你栏点了只打开封面页。这里补上消费：
    //     · 迷你栏侧顺序是「先 requestPage 再 openPlayer」⇒ 宿主首次组合时
    //       `pendingPage` 已在 ⇒ 直接以目标页呈现，不会先闪一下封面页；
    //     · 已经在播放页时点迷你栏（被 sheet 盖住）也走同一条路径。
    LaunchedEffect(MeloXNowPlayingIntents.pendingPage) {
        MeloXNowPlayingIntents.consumePage()?.let { requested ->
            if (requested != page) page = requested
        }
    }
    var showActions by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }
    // ⋯ 菜单「一起听徽标」打开路径（`openedFromTogetherBadge`）不经 `showActions`，
    // 其可见性由菜单回调上报（见 `MeloXNowPlayingActionsSheet` 的
    // `onEffectiveVisibleChange`）。宿主据此判断整屏背板捕获有没有消费者。
    var actionsOverlayVisible by remember { mutableStateOf(false) }
    var showLandscapeSkyline by remember { mutableStateOf(false) }
    var lyricsInterfaceHidden by remember { mutableStateOf(false) }
    val window = rememberMeloXWindowInfo()
    val isLandscape = window.isLandscape
    // ★ 平板横屏双栏（官方 WindowSizeClass 语义：宽 / 高都「非 Compact」= 宽 ≥ 600dp 且高 ≥ 480dp；
    //   2026-10-24 由写死像素门槛升级为尺寸分级；高度门槛才是手机拦路虎）。
    //   手机 / 竖屏恒 false ⇒ 下面所有新分支不进。
    val twoPane = window.supportsPlayerTwoPane
    // ★ 统一主时间线：整条 orientation Transition 同时驱动封面（位置/尺寸）与场景层
    // （竖/横淡入淡出），转屏时「封面滑移 + 场景淡变」在**同一条 spring** 上连续发生 =
    // 真正的一镜到底。此前封面用独立 animateDpAsState(tween)、场景用独立 AnimatedContent(tween)，
    // 两套时钟各跑各的，读起来是「封面挪位 + 旧布局淡出 + 新布局淡入」三件事叠加 = 用户判「不及预期」。
    // ★★ 2026-10-22 第四轮：转屏主时间线的**起跑闸**（用户：「横竖屏切换动画百分百卡顿」）。
    //
    //   实测（FrameMetrics + atrace，第 3 段）：转屏最坏帧 `Choreographer#doFrame` 646ms，
    //   其中 `animation` 相位 362ms、RenderThread `Drawing 3168x1440` 291ms、
    //   `postComposition` 206ms；而**同一动作换到空闲时刻**最坏只有 61.5ms
    //   （`Compose:recompose` 0.84ms、`measureAndLayout` 2.0ms）。
    //   ⇒ 瓶颈不是重组/布局，而是「本层 300ms 动画的起跑帧和系统重配置那一帧撞在一起」。
    //
    //   做法：`isLandscape` 翻过来之后先让 [ORIENT_SETTLE_FRAMES] 帧再起跑。
    //   代价：旧布局在新尺寸上多停 ~17ms（120Hz 两帧），肉眼不可辨；
    //   换来的：整段 fade + 封面滑移不再与系统重配置抢帧。
    //   ⚠ 这是**观感类**改动，下一次实测若无改善就整段回退（把常量改成 0 即可，
    //     不需要动任何别的代码）。
    var orientTarget by remember { mutableStateOf(isLandscape) }
    LaunchedEffect(isLandscape) {
        if (isLandscape == orientTarget) return@LaunchedEffect
        repeat(ORIENT_SETTLE_FRAMES) { withFrameNanos { } }
        orientTarget = isLandscape
    }
    // ★ 2026-10-25（修「横转竖后马上收起 ⇒ 控件异常地往右下角飞」）：收起**一发生**
    //   （🔴🔴🔴 2026-11-27 重构：原信号是 `transitionTargetOpen` 镜像 —— 现在是
    //   sheet 唯一源的 `closingIntent` = `targetAnchor == collapsedAnchor`，
    //   翻转即「确定走向收起」，与旧语义逐字一致）
    //   就把 `orientTarget` 立即钉到当前设备朝向，**跳过 [ORIENT_SETTLE_FRAMES] 着陆缓冲**。
    //   否则「刚转完屏就收起」时 orientTarget 可能仍停在旧朝向 ⇒ 场景以旧朝向布局为可见目标、
    //   封面几何也按旧朝向算 ⇒ 收起 morph 作用在错误布局的控件上（横屏左列 → 迷你栏）= 往右下角飞。
    LaunchedEffect(closingIntent) {
        if (closingIntent && orientTarget != isLandscape) orientTarget = isLandscape
    }
    val orientTransition = updateTransition(targetState = orientTarget, label = "now-playing-orient")
    // ★ 2026-10-25（用户批准）：**横竖屏形变进行中禁止退出**。窗口 = 那条 spring（约 0.3s），
    //   代价很小，却能彻底消除「转屏 + 收起」两条 morph 抢同一个 `np-controls` 共享元素键
    //   ⇒ 控件飞向右下角 / 凭空消失 / 重进后迟迟不回 这一整类问题（共享元素生命周期不可控）。
    //   只读离散的 `isRunning`（起步 / 落定各翻一次），不是逐帧值。
    val orientationBusy = orientTransition.isRunning
    // ★★ 平板双栏「玩家卡片居中 ⇄ 左右分栏」的**单一时钟**（2026-10-07）。
    //   状态定义：**双栏 + `page == Artwork`**（= 还没选歌词 / 队列，即"封面态"）⇒ 左列整块
    //   移到**屏幕正中**、右列整个不画；点歌词 / 队列（`page != Artwork`）⇒ 反向回左列、
    //   右列淡入。手机 / 竖屏 `twoPane == false` ⇒ 恒 0，逐像素不变。
    //   ⚠⚠ 这**一个**值必须同时喂给场景层（Row 的 `offset`）与持久封面层（`centerXFrac`）：
    //     两处各跑一份动画，哪怕 spec 逐字相同，只要起跑帧差一帧，封面就会与左列占位错开
    //     （本仓库铁律：封面落点单点真源）。
    val columnCenter = remember { Animatable(0f) }
    // ★ H 轮（2026-11-07 按参考图重做）：车机档**没有封面态 / 控制条页**，左列
    //   「封面 + 控件」整块恒在最左、右列大字歌词常驻 ⇒ 恒不位移。
    //   平板双栏仍保留原「封面态玩家卡片居中」语义，逐像素不变。
    val columnCenterTarget =
        if (twoPane && !window.ultrawidePlayer && page == MeloXNowPlayingPage.Artwork) 1f else 0f
    // ⚠⚠ 转屏 / **进入横屏必须瞬时归位，绝不滑**：转屏本身已经是一整段 spring 主时间线，
    //   再叠一段「歌词右移 360ms」就会被读成「转横屏时先有一段歌词右移」
    //   （用户报障 2026-10-07：*常规页面转横屏会有一段歌词右移，正确应该是直接在中间*）。
    //   只有**横屏内的用户切页**（点歌词 / 队列）才走动画。
    LaunchedEffect(twoPane) { columnCenter.snapTo(columnCenterTarget) }
    LaunchedEffect(page) {
        columnCenter.animateTo(
            targetValue = columnCenterTarget,
            // 与场景层「天际内容淡出」同一条几何时长（设置项只影响几何，内容层吃 spring）。
            animationSpec = tween(meloXPlayerTweenDurationMillis(), easing = FastOutSlowInEasing),
        )
    }
    // ⚠⚠⚠ 必须**以 lambda 下传**，不能在 host 里读 `columnCenter.value`：它是每帧变化的状态，
    //   在外层读一次就等于每帧重组整个 host + 场景（本仓库铁律：每帧状态只能在叶子消费点读）。
    val columnCenterProgress: () -> Float = { columnCenter.value }
    val scope = rememberCoroutineScope()
    val hostView = LocalView.current
    LaunchedEffect(isLandscape) {
        if (!isLandscape) showLandscapeSkyline = false else lyricsInterfaceHidden = false
    }
    LaunchedEffect(page) {
        onArtworkPageChanged(page == MeloXNowPlayingPage.Artwork)
    }
    // ★ 天际「此刻可呈现」= 有一枚可用的封面源（持久封面本体）。**唯一**判据见
    //   [meloXSkylineCanRender]：歌词页恒可、平板双栏的**封面态**也可（封面停在屏幕正中、
    //   天际开启期间不产生任何布局位移）、队列页不可。手机 / 竖屏恒等价于 `page == Lyrics`。
    val skylineVisible = isLandscape && showLandscapeSkyline && meloXSkylineCanRender(page, twoPane)
    // ★ 平板双栏里 ⋯「更多」→「天际歌词」的动作（2026-10-07）。
    //   队列页没有封面源 ⇒ 先把页面切到歌词页；**列心目标两页都是 0**（见上面的
    //   `columnCenterTarget`：只有封面态才是 1）⇒ 这次切页**不产生任何位移**，
    //   持久封面原地不动，morph 起点稳定。封面态则**故意不动 page** —— 让它直接从
    //   屏幕正中飞进天际，省掉一段会和 morph 抢位置的"左列滑回分栏"动画。
    val openLandscapeSkyline: () -> Unit = {
        showActions = false
        showQuality = false
        if (page == MeloXNowPlayingPage.Queue) {
            transitionSourcePage = page
            page = MeloXNowPlayingPage.Lyrics
            if (rememberPlayerPage) {
                MeloXSettingsPreferences.setString(context, "playback_last_page", MeloXNowPlayingPage.Lyrics.name)
            }
        }
        showLandscapeSkyline = true
    }
    DisposableEffect(
        MeloXSettingsRuntime.screenAwakeMode,
        MeloXSettingsRuntime.skylineKeepsScreenAwake,
        page,
        lyricsInterfaceHidden,
        skylineVisible,
    ) {
        val previous = hostView.keepScreenOn
        hostView.keepScreenOn = (skylineVisible && MeloXSettingsRuntime.skylineKeepsScreenAwake) || when (MeloXSettingsRuntime.screenAwakeMode) {
            MeloXScreenAwakeMode.Disabled -> false
            MeloXScreenAwakeMode.Player -> true
            MeloXScreenAwakeMode.Lyrics -> page == MeloXNowPlayingPage.Lyrics
            MeloXScreenAwakeMode.HiddenLyricsInterface ->
                page == MeloXNowPlayingPage.Lyrics && lyricsInterfaceHidden
        }
        onDispose { hostView.keepScreenOn = previous }
    }

    // Two distinct scenes avoid recursive glass sampling:
    // controls sample the flowing-light player scene; the actions overlay samples
    // the fully composed Now Playing scene from outside that recording layer.
    // ⚠ `playerControlBackdrop` 由 MeloXApp 层传入（见函数签名），本处只录制、不创建。
    val actionsBackdrop = rememberLayerBackdrop()

    // ★ 2026-12-13（适配上游 0.8.0）：播放页自己也是 Glasmio 玻璃的采样宿主。
    //   现状：`LocalPlayerGlasmioBackdrop` / `LocalMeloXGlasmioCaptureRequests` 全仓
    //   只有 `MeloXGlasmioPageBackdropHost` 一处 provides，而那个宿主**没有任何调用点** ——
    //   也就是说这套背板基建一直没接线。后果：播放页里打开的玻璃弹层（音质浮层、
    //   音频输出面板、玻璃 SelectionMenu、MeloXGlassSheet）都只能落到它们各自的
    //   `fallbackBackdrop`，采样到的是播放页**背后那一层页面**（首页 / 资料库），
    //   而不是播放页本身 ⇒ 玻璃里透出的画面跟眼睛看到的不一致。
    //   ⚠ 与上游的差别：上游无条件录制播放页；这里按 `MeloXGlasmioCaptureRequests.count > 0`
    //     门控（与 `MeloXGlasmioPageBackdropHost` 同一口径），没有玻璃消费者时一点都不录，
    //     避免把一次 18MB/帧级别的整屏捕获常驻挂在最热的播放页上。
    //   ⚠ 两条背板并存、互不替代：`actionsBackdrop` 给 Compose 原生玻璃（kyant）用，
    //     这一份给 Glasmio 玻璃用。
    val glasmioPlayerBackdrop = rememberGlasmioLayerBackdrop(rememberGraphicsLayer())
    val sceneCaptureRequests = remember { MeloXGlasmioCaptureRequests() }
    var actionsBackdropNeeded by remember { mutableStateOf(false) }
    // 🔴🔴 2026-12-15（1:1 对照 `MeloXGlasmioPageBackdropHost`）：
    //   那个「正常出玻璃」的宿主有三条我们播放页缺的录制时机：
    //     ① 进页面先录两帧当底片（warmingUp）
    //     ② 手指按下时顺手录一帧（touching）—— 点歌名/⋯ 的那一刻图层里已有画面
    //     ③ 帧号只在这段录制窗口内推进，而不是恒活
    //   我们原来只在「菜单已展开」后才开始录 ⇒ 弹窗第一次采样拿到空/旧纹理，
    //   玻璃退化成一块不透明灰板，怎么调材质参数都不生效。
    var glasmioWarmingUp by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        glasmioWarmingUp = false
    }
    val glasmioCapturing = actionsBackdropNeeded || glasmioWarmingUp || sceneCaptureRequests.count > 0
    val glasmioPlayerFrame = rememberGlasmioLiveFrame(glasmioCapturing)

    // 🔴🔴 2026-12-15（修「菜单是灰板」，真机品红探针实证）：
    //   播放页整屏录制层跨窗口重放时**只带出矢量内容**，封面图与背景流光/模糊层全丢
    //   （录到的图层几乎全透明）⇒ 玻璃没有东西可采，只能输出一块中性灰。
    //   库自带的拍平手段 `rememberDetachedSharedGlassBackdrop` 要求 SDK≥34，本机 33。
    //   ⇒ 自己在源窗口拍平：菜单打开（capturing 变 true）时用 PixelCopy 取整窗像素，
    //     交给弹窗里的 `MeloXSnapshotBackdrop` 当背板。
    val playerGlassSnapshot = rememberPlayerGlassFeed(
        active = sheetContentVisibleState.value && (showActions || showQuality || sceneCaptureRequests.count > 0),
    )

    // ⚠ 2026-10-02 回归上游原版：必须用 `meloXPlayerLinearFloatSpec()`（= FastOutSlowInEasing）。
    //   本地原先是 `MeloXIOSExpandEasing`（CubicBezier 0.32/0.72/0/1，decelerate：起步猛、
    //   然后一路慢飘）。它与迷你栏侧的 master 不是同一条曲线 ⇒ 两端不同拍。
    //   现在迷你栏文件已整体回归上游，两端统一为官方 FastOutSlowInEasing。
    // ⚠⚠⚠ 2026-10-06 修「轻微下拉松手后进度先反向」—— 用户报「播放页轻微下拉下沉
    //   （抽搐一下再往上）」。真机探针实测定量（`P` 行，一次「下拉一点松手」）：
    //     t=209836 p=0.942 （settle 事件 t=209846）
    //     t=209868 p=0.894  ← 开始**反向下降**
    //     t=209943 p=0.777  ← 最低（75ms 内向"关闭"方向跑了 16.5%）
    //     t=209958 p=0.788  ← 才回升
    //     t=210527 p=0.999  ← 584ms 后到位
    //   ⇒ 那记"先掉下去再上来"就是用户看到的下沉。
    //
    //   根因：`AnimatedVisibility` 的 `EnterExitState` 在回弹**头几帧**仍停在退场侧。
    //   字节码实证（`animation` 1.10.3 的 `AnimatedEnterExitImpl`）：它每帧会
    //   `Transition.getTargetState()` 与 `Transition.getCurrentState()` **各求值一次**
    //   `visible` lambda；而 `SeekableTransitionState` 在回弹全程 `currentState` 仍是
    //   收起侧（探针 `E settle+f0..5 cs=false ts=true` 连续 6 帧为证）⇒ 离散状态机在
    //   回弹头几帧给出"退场"⇒ 旧写法 `if (visibility == Visible) 1f else 0f` 的目标值
    //   瞬间变 **0f** ⇒ 进度先往关闭方向跑。
    //
    //   ⛔⛔ **v4（`fraction` 直算）已回滚（2026-10-06，用户报「一点击播放键就卡住」）**：
    //     当时的写法是 `MeloXPlayerAppleEasing(fraction)` 直接算，思路本身没错
    //     （`SeekableTransitionState.fraction` 确实是权威位置、单调无漂移），**但错在读取位置** ——
    //     `fraction` 必须在 `MeloXApp` 的**根组合体**里读才能当参数传进来，而它**每帧变化**
    //     ⇒ **整个 App**（底栏 / 列表 / 歌词 / 播放器）都订阅了转场动画的每一帧 ⇒
    //     一次状态变更（如点播放键）即进入"全树每帧重组" ⇒ **直接卡死**。
    //   ⛔ **铁律：严禁在任何"外层 / 根"composable 里读 `SeekableTransitionState.fraction`。**
    //     若将来仍要直算，必须用 `() -> Float` lambda 把读取**限制在 host 内部**（范围小、代价可测），
    //     绝不可以用值参数把它抬到根部。
    //   ⇒ 当前回到 v3 写法：`animateFloat` + `transitionTargetOpen`。
    // ⚠⚠⚠ 2026-10-11 修「打开瞬间迷你栏封面圆角变大 / 封面变小」——**实证根因**：
    //   原写法 `{ _ -> if (transitionTargetOpen) 1f else 0f }` 把 lambda 的**目标状态参数**
    //   丢掉了，而 `animateFloat` 的 **initialValue 也是用这同一个 lambda 求的**
    //   （Compose 取初值时把 `transition.currentState` 传进去）。
    //   打开时 [transitionTargetOpen] 早在内容组合**之前**就被 `openPlayer` 写成 `true`，
    //   于是 initial == target == 1f ⇒ 动画被判「已完成」⇒ **不参与 `SeekableTransitionState`
    //   的 seek** ⇒ 打开全程 `expansionProgress` 恒 1.0（探针实证：
    //   `P t=30981 p=1000`，其后 400ms 内纹丝不动，直到收起才开始降 998→983→…→45）。
    //   连带两处直接依赖它的判据同时失效：
    //     · `targetRadius = lerpDp(6.dp, 12.dp, expansionProgress)` ⇒ 打开第一帧就跳到
    //       12dp（迷你栏封面本该是 6dp）⇒ 用户看到的「圆角变大」；
    //     · `morphFreeze = expansionProgress in (0.01, 0.99)` ⇒ 判据永不成立 ⇒ 封面尺寸
    //       退化成 `lerpDp(full, 72.dp, pageFrameProgress)` ⇒ 用户看到的「封面变小」。
    //   ⇒ 改用 `Segment.targetState` 语义：打开时 `currentState` 仍是 PreEnter ⇒ 初值 0f、
    //     目标 1f ⇒ 动画真的被创建、真的跟随 seek；关闭时反之。
    //   ⛔ 为什么**不能**读 `currentState`（v2 的踩法）：回弹全程它停在 PostExit
    //     （探针 `E settle+f0..5 cs=false ts=true` 连续 6 帧）⇒ 目标恒 0f ⇒ 动画继续朝 0 跑
    //     ⇒ 那记「先掉 16.5% 再回升」的下沉抽搐。
    // ⚠⚠⚠ 2026-10-22 动画流畅度（**本文件最核心的一条纪律，改前必读**）：
    //
    //   ⛔ **不许用 `by` 解包**，也**不许在本 composable 体内读 `.value`**。
    //
    //   这里是 1853 行的 SharedHost 顶层。`animateFloat` 返回的是 `State<Float>`，
    //   一旦 `by` 解包并在组合体里读，本 restartable scope 就**每帧失效** ⇒
    //   整棵播放页（外壳 / 场景 / 歌词 / 队列 / 封面）在转场 360ms × 90Hz ≈ **32 帧里
    //   全部重组 32 次**，每帧还要重跑 measure/layout。这就是「打开播放页偶尔卡一下」
    //   的结构性根因 —— 不是曲线问题，也不是时长问题。
    //
    //   ⇒ 三类读法，各走各的路（与仓库里的铁律「禁根 composable 读
    //     `SeekableTransitionState.fraction` 下传」同源，这里只是当年没一起改掉）：
    //     · **视觉量**（alpha/圆角/scale）：在 `graphicsLayer{}` / `drawBehind{}` 里读
    //       `expansionProgressState.value` ⇒ 只失效重绘，**0 次重组**
    //     · **行为判据**（是否过渡中 / 是否播放 / 是否落定）：`derivedStateOf` 收成
    //       离散 State —— 结果只在**阈值穿越**时通知，转场全程只变 2~3 次
    //     · **真需要组合期标量的**：只在叶子组件里读，绝不在这个作用域里读
    //
    //   ⚠ 别担心 `derivedStateOf` 有延迟：它是**同步重算**的，读 `.value` 拿到的永远是
    //     当前值；只是「结果没变就不通知读取者」。所以 `transitionInFlight` 这种判据
    //     既不会晚一帧，也不会每帧重组。
    val expansionProgressState: androidx.compose.runtime.State<Float> =
        androidx.compose.runtime.remember(openProgress) {
            androidx.compose.runtime.derivedStateOf {
                // 🔴🔴🔴 2026-11-27：**必须过滤 NaN/Inf**。`state.progress` 是
                //   `(value - collapsedBound) / (expandedBound - collapsedBound)`，
                //   在 sheet 的 bounds 尚未测量的首帧里分母为 0 ⇒ NaN；`coerceIn` 对 NaN
                //   不做任何事（NaN 比较恒 false，会原样返回）。这个 NaN 一旦流进下面的
                //   圆角 / 尺寸计算，就会在 `roundToInt()` 处抛
                //   `IllegalArgumentException: Cannot round NaN value`（真机/模拟器实测
                //   启动即崩，堆栈落在 `kotlin.math.MathKt` + 语义/命中测试节点）。
                //   语义上 NaN 只可能出现在「未测量」，等价于收起态 ⇒ 取 0f。
                val p = openProgress()
                if (!p.isFinite()) 0f else p.coerceIn(0f, 1f)
            }
        }
    // Let the shared artwork establish the transition first. The background
    // and scene then take over on the same master timeline, which prevents a
    // black first frame from winning the z-order over MiniPlay.
    // ⚠ 2026-10-02 回归上游常量 `1f`（用户报障：本地打开时「迷你栏直接消失、播放页
    //   背景很突兀」，关闭时「渐隐一路降到完全消失」；官方两者都不会）。
    //   本地原先是 `1f - smoothStep(1 - expansionProgress, 0.58f, 1.0f)`，只想在收起方向
    //   末段淡出；但它成立的前提是 iOS 曲线（p 起步就冲高 ⇒ 打开方向恒为 1）。换成官方
    //   FastOutSlowInEasing 后前提失效，实测**打开方向前 120ms backdropAlpha 恒为 0**
    //   ⇒ 播放页背景全黑、之后突然亮起；关闭方向会一路降到 0 = 背景完全消失。
    //   官方注释已说明：背板必须从第一帧合成，延迟 alpha 会让共享容器在展开前半程显示黑面。
    // 🔴🔴 2026-11-02 最终定案：回到恒 `1f`，**任何方向的进度淡出都不再允许**。
    //   中途曾改成 `smoothStep(p, 0.02→0.42)`、又压到 `0.00→0.14`，两次都被用户否决
    //   （「渐隐的效果很差」「这种显隐对观感的牺牲太大了」）—— 那是在用整页观感去补
    //   一个**背板对象不统一**的缺陷。现在跳色改在源头解决：
    //   `MeloXIOSMiniPlayer(glassBackdrop = bottomChromeBackdrop)`，overlay 副本与稳态
    //   节点采同一个 Backdrop 对象 ⇒ 「换源」事件不存在 ⇒ 本层无需渐变。
    //   完整推导见下方 `backdropAlpha` 的 kdoc。
    // ── 视觉量：只做成「绘制期求值的 provider」，组合期一个数都不算 ──────────────
    //   `isolationEnabled` 是设置项（只在用户改设置时变），留在组合期读没问题；
    //   进度的部分一律进 lambda（原实现 `smoothStep(expansionProgress, …)` 写在组合体里，
    //   是整树每帧重组的直接来源之一）。
    val isolationEnabled = MeloXSettingsRuntime.playerBackgroundIsolationEnabled
    val isolationAlphaProvider = remember(isolationEnabled, expansionProgressState) {
        { if (isolationEnabled) smoothStep(expansionProgressState.value, 0.34f, 0.82f) else 0f }
    }
    // ★★ 2026-10-31 修「收回后半段，黑体/流光与迷你栏不够贴合、沿轮廓露出一圈」。
    //   只动**兜底黑这一层**，`backdropAlpha` 恒 1f 绝不动 ⇒ 流光/封面/背景观感一点不损。
    //   根因：本层兜底黑原本 `drawRect(Color.Black, alpha = 1f)` **无条件全程铺满**。外壳
    //   fillMaxSize + clip(shellShape) 在 morph 期压到迷你胶囊附近时，这层不透明黑仍以
    //   alpha=1 怼在胶囊轮廓**外侧**（跟随外壳矩形容差、不与胶囊贴死）⇒ 收回后半段
    //   胶囊四周露出一圈黑色兜底 = 用户看到的「黑体不贴合」。**播放中**则是同一层黑
    //   铺在流光之下；由于流光自己随 `shellExpandedEnough`（>0.72f）门控，收回早期就关了，
    //   于是露出的主要是那层黑，颜色判别“暂停黑 / 播放稍淡”都源自它。
    //   上游 `.dev.up`（从不闪）只在隔离窗口画黑 `if (isolationAlpha > 0f)
    //   background(Black.copy(alpha = isolationAlpha))`，`isolationAlpha = smoothStep(p, 0.34→0.82)`
    //   ⇒ collapse 尾部 (p<0.34) 已完全消失，胶囊四周没有不透明黑。
    //   ⇒ 对齐上游：兜底黑改用**同一条**隔离曲线 `smoothStep(p, 0.34→0.82)` 沿收回方向淡出。
    //   不强依赖 `isolationEnabled` 设置（它在用户关隔离时恒 0）：兜底黑的职责是「展开/旋转期
    //   盖住首页」，天然只该在展开态不透明；收回后半段 p<0.34 淡没正合其语义，且只有这层。
    //   `drawRect` 本身无条件保留（alpha=0 空操作，零成本）。
    //   ⛔ 别把它跟 v12 那次错误混同：v12 是连 `backdropAlpha`（流光/封面）一起淡掉，把背景
    //   砍没、观感废了；本改**只**淡兜底黑，正是上游结构，二者绝不同等。
    // ★ 真正的 lambda 见下方 `hostExitingState` 声明之后：黑兜底淡出**只门控在收起方向**。
    //   此处不提前声明，是因为它需要读 `closingIntent` 的 live State，而该 State 在下方才建立。
    // 🔴🔴🔴 2026-11-27 重构（**收起动画单一驱动源**）：此处原有
    //   `latestCollapseProgress` + `seekJob`/`settleJob` 的 DisposableEffect 清理 ——
    //   它们只服务于本宿主自研的下拉手势（`seekCollapseBy` / `settleFromCurrent`）。
    //   那套手势与 meilox `PlayerSheetRenderer.sheetGestures`（`dispatchRawDelta` +
    //   `performFling`）**同时挂在同一个 `GlasmioBottomSheetState` 上**，是两条时间线：
    //   松手时一边 `performFling → settle(spring)`、另一边 `onSettleCollapse →
    //   collapse(spring)`，收起的起手/末段互相打断 ⇒ 用户报的「下拉收起的收起动画不太对」。
    //   meilox 源码里**没有** `onSeekCollapse`/`seekCollapseBy`/`gestureCollapseProgress`
    //   这套东西（已逐文件核对：sheet 内只有 `state.dispatchRawDelta` + `state.performFling`
    //   ⇒ `settle()`），所以整套删除，开合手势只由 meilox 那一份驱动。
    val latestPage = rememberUpdatedState(page)
    // 圆角走 [meloXPlayerShellCornerDp]（唯一曲线）：迷你端 24dp → 涨到**系统圆角**
    // （峰值由 rememberMeloXDisplayCornerPx() 取真值，与后方页面**同一个数**），
    // 然后等主时间线**完全跑完**才坐平成直角。必须由同一条 master 时间线驱动，
    // 手势 seekTo 时才不会与外壳 morph 错拍。
    // 🔴🔴🔴 2026-11-27：`rememberMeloXDisplayCornerPx()` 在某些机型/早期帧可能取不到
    //   （返回 0 或 NaN）⇒ `shellPeakDp` 非有限 ⇒ 圆角链全 NaN ⇒ `toPx()` 抛
    //   「Cannot round NaN value」。这里统一兜底成 meilox 的常量峰值（46dp）。
    val shellPeakDp = with(LocalDensity.current) {
        val px = rememberMeloXDisplayCornerPx()
        val dp = if (px.isFinite()) px.toDp().value else Float.NaN
        if (dp.isFinite() && dp > 0f) dp else MeloXPlayerPeakCornerDp
    }
    // 外壳圆角形状的**实例缓存**（按半径命中，见 `MeloXSlideShapeCache` 的长注释）。
    // ⚠ 只在绘制期（`graphicsLayer` 的 lambda）里用，故意不是快照状态。
    val shellShapeCache = remember { MeloXSlideShapeCache() }
    // ⚠⚠ 2026-10-03 修「圆角变直的时机太前了，还处于动画尾端就变了」（用户报障）。
    //   旧实现把坐平挂在 `meloXPlayerShellCornerDp` 的 `p∈[0.99,1.0]` 窗口上，但 `p` 是
    //   FastOutSlowInEasing **缓动之后**的值：`p=0.99` 落在时间轴 **0.95T ≈ 342ms**
    //   （全程 360ms）⇒ 动画还差 ~18ms 收尾，圆角就已开始坐平 = 用户看到的「尾端就变」。
    //
    // ⚠⚠⚠ 2026-10-03 第二次改（用户报障：「在某些界面，比如歌单，应该表现为直角（没有任何
    //   动画进程），但是异常表现为了屏幕圆角」）：坐平判据改成**只读外壳自己的主时间线终值**。
    //   `expansionProgress` 的 tween 只有在**它自己跑完那一刻**才会等于 `1f`（缓动之后的值在
    //   t=0.999 时 ≈0.99999，不会提前触顶）⇒「动画完全结束才坐平」由构造保证 —— 这正是用户
    //   那句「应该是动画完全结束才变」的字面定义，比任何间接信号都直接。
    //   ⚠ 真机读数（临时 debug 覆盖层，四条进入路径实测）：`p=1.0 flat=1.0 r=0dp
    //     cs=Vis ts=Vis seek=false` —— 点迷你栏 / 手势 seek+settle / 冷启 intent（含从亮色
    //     歌单页打开）全都落在这上面。所以这一条**不是**在修「坐平不触发」，只是把判据钉在
    //     最直白的定义上（原先用 transition 状态机是间接的，还要依赖 `SeekableTransitionState`
    //     的 seek 语义）。⚠ 该读数已删除，别再靠它验收。
    //   「亮色歌单页四角发黑」的真正来源是**页面级裁剪**（`meloXPageSlideGeometry` 的
    //     `clip` 恒开），已在那里修掉，见该文件。
    //   再叠一个 140ms 的平滑量只为避免末帧硬跳：动画期间 `flattenAlpha` 恒 0 ⇒ 圆角
    //   严格等于旧表达式（**不违反**「直接用 p、不做重映射/系数」那条跟手约定）。
    // ⚠⚠⚠ 2026-10-03 第三次改：判据从 `expansionProgress >= 1f` 换成**过渡状态机**。
    //   起因：主曲线为了iOS 丝滑改成了**带过冲**的 `(0.25, 1.15, 0.75, 1)`
    //   （见 `MeloXPlayerAppleEasing`），而 `p >= 1f` 这个判据问的是「p 到 1 了吗」——
    //   过冲曲线在 `u ≈ 0.71`（墙钟约 189ms / 267ms）就**向上穿过 1.0**，
    //   判据提前为真 ⇒ 圆角提前 **77ms** 开始坐平（B 档更早 120ms）。
    //   那些像素变化已经回来了 ⇒ 圆角提前坐平 = 用户报障过的「尾端就变」。
    //
    //   ⇒ 改问「**过渡跑完了吗**」：`currentState == targetState == Visible`。
    //   这个判据与 `p` 的数值、easing 形状、过冲幅度**完全无关** ⇒ 换任何曲线都稳。
    //
    // ⚠ 讽刺的是这个判据**曾经用过**，后被换成 `p >= 1f`，当时理由是「它间接、
    //   依赖 `SeekableTransitionState` 的 seek 语义」。现在教训正好反过来：
    //   `p >= 1f` 恰恰是**依赖 easing 数值**的那个 —— 今天换带过冲的曲线它就崩。
    //   ⇒ 判据应当依赖**动画是否结束**这个事实，而不是**进度条的数值**。
    //
    // ⚠⚠ **代价：坐平触发点从 `u≈0.55` 变成 `u=1.0`，四条进入路径必须重跑真机验证**
    //   （点迷你栏 / 手势 seek+settle / 手势塌陷后重开 / 冷启 `ACTION_OPEN_NOW_PLAYING`）。
    //   `Transition.isSeeking` 是**属性**不是函数（写 `isSeeking()` 编译不过）。
    // ⚠⚠⚠ 2026-10-26 修用户报障「打开动画圆角有时丢失 / 有时还没完全贴合就变成直角」——
    //   **真机逐帧记录**（8 次开合）：
    //     · 内容层 `p`（`expansionProgress`）到 1000 在 t=3553；
    //     · **同一时刻** bounds 几何线性进度只有 **937/1000**（≈99.4% 位置，外壳还差 ~18px）；
    //     · `transition.isRunning` 直到 t=3942 才为 false。
    //   ⇒ 旧判据 `p >= 1f` 在几何还差十几 px 时就打开坐平闸门，140ms 后圆角已是直角
    //     （比几何真正贴合早 ~190ms）= 用户看到的那一帧。
    //   根因：master fraction 走的是 **spring**（`playerOpenFractionSpec()` →
    //     `playerSettleMasterSpec()`，ζ=1、stiffness 由设置时长反解），而几何 bounds 走
    //     `tween(360, linear)` + `MeloXPlayerAppleEasing` ⇒ **两条时间线不同源**：
    //     spring 数值 ~320ms 就到顶，tween 要 ~685ms 才到 998。
    //   ⇒ 坐平必须等 **transition 彻底静止**（几何动画也结束），不能只看 `p`。
    //   ⚠ 不退回 `currentState == targetState` 单判据：2026-10-21 曾因 seek 中途漏触发
    //     （用户报「圆角不变直」），故保留「主时间线已跑完」作为附加必要条件，两者同时成立才坐平。
    //   ⚠ `p` 用 `>= 0.999f` 而不是 `>= 1f`：它经过 AppleEasing 归一化，浮点上不保证精确 1.0，
    //     严格比较会让坐平永不触发（正是 10-21 那个 bug 的形态）。
    // 🔴🔴🔴 2026-11-27 重构（单一状态源）：原判据读 `animatedVisibilityScope.transition`
    //   （`targetState == Visible && !isRunning`，第二状态源的镜像）。宿主已改为
    //   `AnimatedVisibility(visible={true})` 常驻 —— transition 永远停在 Visible、
    //   `isRunning` 恒 false ⇒ 那两项**恒真**，判据实际上只剩「主时间线跑完」。
    //   ⇒ 直接单源化：`expansionProgress >= 0.999f`（外壳完全贴合）**且 sheet 已落定**
    //   （targetAnchor == expandedAnchor 且不再转场）。AV 的 transition 彻底不参与计算；
    //   `EnterExitState` 的 import 也不再需要。
    //   ⚠ 保留 `>= 0.999f` 而非 `>= 1f`：p 经 AppleEasing 归一化，浮点上不保证精确 1.0。
    val shellSettledByState by remember(expansionProgressState, sheetState) {
        derivedStateOf {
            expansionProgressState.value >= 0.999f &&
                (sheetState == null ||
                    (sheetState.targetAnchor == com.lladlam.melox.ui.player.sheet.expandedAnchor &&
                        !sheetState.isTransitioning))
        }
    }
    // ⚠⚠⚠ 2026-10-06：坐平 / **取消坐平**——方向分离，且取消坐平是**瞬时**的。
    //   用户口径（两次澄清后）：
    //   · 「铺满动画**完整结束**后**马上**变直角」 ⇒ 打开方向 = `shellSettledOpen` 触发，
    //     仍保留 140ms 的平滑收口（避免末帧硬跳）。
    //   · 「返回动画是**直角从动画开始瞬间就变屏幕圆角**，**而不是有变化过程**」
    //     ⇒ 关闭/拖拽方向必须 **`snapTo`（瞬时）**，不能给任何渐变时长。
    //   ⚠ 上一版给的是 40ms 渐变（为了让峰值出现），**仍然是"变化过程"**，被否。
    //   ⚠ 机制上为什么瞬时是对的：`cornerRadius = shellCornerDp(expansionProgress) × (1 − flattenAlpha)`，
    //     关闭**第一帧** `expansionProgress` 仍是 1（= 系统圆角档）⇒ 只要立刻把 `flattenAlpha`
    //     归 0，圆角**当帧就是系统圆角峰值**，随后随收缩自然落到迷你栏的 24dp
    //     ⇒ 正是用户要的「直角 → 瞬间系统圆角 → 变小」。
    //     反之若给 40~140ms 渐变，等 `flattenAlpha` 放开时 `expansionProgress` 已掉到 0.14~0.5
    //     （< RiseStart 0.50）⇒ 圆角直接落到 24dp，**峰值从未出现**（用户最初报的 bug）。
    val flattenAnim = remember { Animatable(if (shellSettledByState) 1f else 0f) }
    val portraitImmersiveActivated =
        !isLandscape && !twoPane &&
            MeloXSettingsRuntime.portraitFullscreenCoverEnabled &&
            MeloXSettingsRuntime.playerBackgroundMode != MeloXPlayerBackgroundMode.CustomImage
    LaunchedEffect(shellSettledByState, portraitImmersiveActivated) {
        if (portraitImmersiveActivated || !shellSettledByState) {
            flattenAnim.snapTo(if (shellSettledByState) 1f else 0f)
        } else {
            flattenAnim.animateTo(1f, tween(MeloXPlayerCornerFlattenMillis, easing = FastOutSlowInEasing))
        }
    }
    // ⚠⚠ 2026-10-22：`cornerRadius` / `shellShape` **不再在组合期求值**。
    //
    //   旧实现是 `val cornerRadius = (shellCornerDp(expansionProgress) * (1 - flattenAlpha)).dp`
    //   + `MeloSmoothCornerShape(cornerRadius.toPx())`，然后 `.clip(shellShape)` ——
    //   这两行让**整个 1853 行的宿主**每帧重组（圆角还叠了 `flattenAnim` 这条 140ms 动画，
    //   即转场结束后还要再重组 12 帧）。
    //
    //   现在整条链挪到消费点的 `graphicsLayer { clip = true; shape = … }` 里（见下方外壳 Box）：
    //   `GraphicsLayerScope` 本身就是 `Density`，`.dp.toPx()` 直接用；`shape` 每帧赋**新实例**
    //   ⇒ RenderNode 的 clipPath 每帧照常更新（⛔ 别改成"身份恒定的 Shape"：
    //   `RenderNodeLayer` 是比对 shape 相等性来决定要不要重设 clipPath 的，
    //   同一实例会被判「没变」⇒ 圆角会真的停在第一帧不动）。
    //   ⛔ 也不许把 `flattenAnim.value` 提到组合期 —— 它同样每帧在变。
    // ★ 关闭尾段「下沉 → 回弹」由**共享元素 bounds 几何**提供（见
    //   `meloXPlayerSharedBoundsTransform`）：host 侧与迷你栏侧**必须用同一个
    //   `sinkPeakPx`**，两个 overlay 才会沉同样的量、封面不错位。
    val sinkPeakPx = with(LocalDensity.current) { MeloXPlayerSinkPeakDp.dp.toPx() }
    // 关闭方向判定（本次推进**确定**走向收起）。外壳 / 封面 / 迷你栏三处必须逐字同义。
    // ⚠⚠⚠ 2026-10-06：判据**只认 `closingIntent`**，不再用
    //   `transition.targetState == PostExit` 兜底 —— 手势**拖拽**期间
    //   `MeloXApp.onSeekCollapse` 会 `seekTo(targetState = false)`，`targetState`
    //   立刻变 `PostExit`，但**那并不代表本次一定会走到完全收起**（松手可能回弹）。
    //   用它兜底 ⇒ 手指一拖过 f=0.62 就提前把下沉施加出来，松手回弹时下沉被瞬间撤销
    //   ⇒ 用户报障「下拉一点松手后，播放器会下沉抽搐一下再往上」「半程取消还会下沉」。
    //   而 `closingIntent` 的语义正是「本次推进确定走向收起」。
    // 🔴🔴🔴 2026-11-27 重构：方向信号从 `sheetState.targetAnchor == collapsedAnchor`
    //   （`sheetClosingState`）单源派生 —— `settle()` 才翻锚点，拖拽期 `snapTo`/`beginDrag`
    //   不动锚点 ⇒ 「确定走向收起」的时机与原 `closingIntent` 逐字一致（见顶部派生注释）。
    //   🔴 上面「seekTo(targetState=false)」的旧文档已随第二状态源一起失效：现在拖拽只
    //   `snapTo(value)`，根本不改方向，判据天然不误触发。
    val hostExitingState = sheetClosingState
    // ★★ 2026-10-31（接 v13 后续）：黑兜底淡出**只在「收起方向」生效**，展开/已展开方向恒不透明。
    //   背景：v13 把 `drawRect(Black)` 的 alpha 改成双向 `smoothStep(p, 0.34→0.82)`——
    //     收起方向确实让黑在 p<0.34 淡没、不再沿迷你胶囊轮廓露一圈（修原 bug）；
    //     但**打开方向**也跟着被这条曲线削了：p∈(0.34,0.82) 期间黑以中段 alpha 提前半透，
    //     首页从外壳圆角处漏进来，被读成「展开态多余的弧线闪烁」（用户 v13 后新报障）。
    //   ⇒ 展开/已展开方向恒 = 不透明黑（正是 v13 之前、也对齐上游 `.dev.up`「盖住首页防漏」语义），
    //     只让**收起方向**沿用隔离曲线淡出。一次只动这一处，黑兜底的职责不变、流光/封面不受影响。
    //   `hostExitingState` 是 `closingIntent` 的 live State（每次组合更新 `.value`），在 draw 期读取即
    //   当前方向，且不引入重组；lambda 用 `remember(expansionProgressState, hostExitingState)` 持有引用，
    //   读 `.value` 永远取最新方向。
    // ★★★ 2026-11-02（第二次）：上界 0.82 → **0.44**，修「四个角都有动态背景颜色的弧线在闪」。
    //
    //   真因是**两层同时变透明的空窗**，不是形状不匹配：
    //     · 迷你玻璃 `alpha = 1 - smoothStep(p, 0.44, 0.52)`（见 `miniSurfaceAlphaProvider`）
    //     · 本层黑兜底 `alpha = smoothStep(p, 0.34, 0.82)`
    //   原窗口下 p=0.44 时：玻璃 ≈1.0（好）但黑兜底只有 `smoothStep(0.44,0.34,0.82)≈0.15`；
    //   p=0.48 玻璃 ≈0.5、黑兜底 ≈0.23 ⇒ 合成不透明度 ≈0.62，剩下 38% 是**主页动态背景**。
    //   玻璃轮廓的四角曲率最大，透出来的背景在那里最扎眼 ⇒ 用户报的
    //   「四个角都有动态背景颜色的弧线在圆角那闪」。
    //   （这也解释了为什么它从"两个底角"变成"四个角"：以前只有下沉段两底角错位，
    //     现在是整条轮廓一圈都在漏。）
    //
    //   ⇒ 把上界压到 0.44：`p ≥ 0.44` 时黑兜底**恒不透明**，正好完整覆盖玻璃的淡出区间；
    //     `p < 0.44` 时玻璃 alpha 恒 1（不淡出）⇒ 任意时刻至少有一层完全不透明，
    //     结构上不存在"背景透出来"的时刻。
    //   ⚠ 零观感代价：`p ≥ 0.44` 这一段外壳内部被彩色背景层（`backdropAlpha` 恒 1）
    //     完整盖住，黑兜底透不透明都看不见；而"不再沿迷你胶囊轮廓露黑"的原始目的
    //     只需要 `p < 0.44` 时黑=0（玻璃此时不透明地盖着它），语义不变。
    // ★★★ 2026-11-03（第十九轮）：**淡出窗口从 (0.34,0.44) 拉宽到 (0.02,0.34)**。
    //
    //   现场（正常速度退出录屏 `_exit/v18.mp4`，1080x2376，逐帧像素实证）：
    //     · 帧 8 → 帧 9：屏幕上部采样点 (540,300) **一帧之内**从 `0,0,0`（播放页纯黑）
    //       跳到 `199,198,201`（主界面白）⇒ 整块外壳在同一帧内变透明；
    //     · 整屏均值 34.9 → 81.9 → 97.9 → **178.3**，其中 97.9→178.3 这一跳（+80，
    //       同段其它帧只有 +6~8）就是用户报的「从播放页退出时闪一下」。
    //   真因：本层是 fork 2026-10-31 为「收起后半段黑体不贴迷你胶囊」加的黑兜底，
    //   但窗口只有 `p ∈ [0.34, 0.44]`（10% 进度）。退出时 p 从 1 掉到 0，这段在缓动
    //   尾部只占 1~2 帧 ⇒ 黑 alpha 在 1~2 帧内从 1 掉到 0，而外壳此刻仍是大矩形
    //   （播放页内容还在原地）⇒ 整块面板一帧内变透明、露出主界面 = 「闪」。
    //   ⇒ 下界压到 0.02、上界压到 0.34：不透明段延长到 p=0.34（外壳已明显收缩），
    //     淡出段拉宽到 32% 进度（≈10 帧@60fps），任意一帧都不会「整块突透明」。
    //   ⚠ 下界 0.02 与迷你玻璃 `1 - smoothStep(p, 0.02, 0.48)` 的下界**同值**：
    //     p<0.02 时玻璃 alpha 已 =1，黑正好在该点消失，交接不留空窗。
    //
    // ★★★ 2026-11-03 02:0x：**保持 (0.02, 0.34)，不要再往前推**。
    //   本轮试过 (0.50, 0.78)，方向错：那一区间外壳还是全屏，黑兜底一淡，暂停态整屏会
    //   从纯黑变成模糊封面 ⇒ 关闭前段「中途变亮」。
    //   「四角露播放页底色」已由外壳末段让位（`MeloXShellGeom.tailAlpha` + 内容层
    //   `graphicsLayer`）从根上解决：暂停黑与播放彩色一视同仁，那圈镶边整体让给迷你栏。
    val blackFallbackAlphaProvider = remember(expansionProgressState, hostExitingState) {
        {
            if (hostExitingState.value) {
                smoothStep(expansionProgressState.value, 0.02f, 0.34f)
            } else {
                1f
            }
        }
    }
    /**
     * **播放页彩色背景层（流光 / 模糊封面 / 歌词封面）的 alpha** —— 恒 `1f`。
     *
     * 🔴🔴 2026-11-02 最终定案：**不再按进度淡出**。曾经为了掩盖「迷你栏玻璃换源跳色」
     *   把它做成 `smoothStep(p, 0.02, 0.42)`（后来压到 `0.00 → 0.14`），用户两次否决：
     *   「渐隐的效果很差」「这种显隐对观感的牺牲太大了」。
     *
     *   ### 为什么淡出是错的方向
     *   换色的真正原因是**采样对象不是同一个 Backdrop**：
     *   · 稳态迷你栏在底栏子树里，`MeloXApp` 把 `LocalMeloXBackdrop` 显式 provide 成
     *     `bottomChromeBackdrop`（录的是主页 recede 页）；
     *   · 转场期迷你栏那一份被渲进**共享元素 overlay**（`SharedTransitionLayout` 下的
     *     独立 subcomposition）⇒ `LocalMeloXBackdrop` 退回外层 `pageBackdrop`
     *     ⇒ 转场一结束就换源，实测一帧内 ΔR≈86。
     *   ⇒ 拿「整页背景按进度变透明」去补一个**对象不统一**的缺陷，代价是整段收起的观感，
     *     属于用错药。
     *
     *   ### 现在的解
     *   `MeloXIOSMiniPlayer(glassBackdrop = bottomChromeBackdrop)` 直接把稳态那份背板喂进
     *   玻璃材质（见 `meloXLiquidBottomBar(backdropOverride = …)`）：overlay 副本与稳态
     *   节点是同一次 composable 调用，参数天然一致 ⇒ 逐帧采同一份内容，
     *   **「换源」这个事件在结构上不存在**，所以本层回到恒 `1f`、画面与从未改过时逐像素一致。
     *
     *   ⛔ 别再把它改成任何形式的进度淡出 —— 也不会再需要：跳色已在上游（背板对象）解决。
     *   ⛔ 也别删掉本字段：`.graphicsLayer { alpha = backdropAlpha }` 的离屏合成是既有
     *     绘制结构的一部分，改动会牵动背景层的混合结果。
     */
    val backdropAlpha = 1f
    val sinkBoundsTransform = remember(sinkPeakPx) {
        // ★ 2026-10-29 修复：宿主侧的外壳 morph（另一端是迷你栏）。与迷你栏侧一起构成
        //   「外壳」这一对 morph ⇒ **必须显式**发布每帧 bounds 给底部 chrome 覆盖判据
        //   （`MeloXShellGeom.record` 曾被漏掉 ⇒ 整条遮挡门控失效 ⇒ 18.25MB/帧白付）。
        //   ⚠ 下面（`artworkSinkPeakPx` 那处）的**封面** morph 绝不能被当成外壳，保持默认 false。
        meloXPlayerSharedBoundsTransform(
            sinkPeakPx = sinkPeakPx,
            publishShellGeom = true,
            // 🔴🔴🔴 2026-11-27：方向判据是 sheet 唯一源（`targetAnchor == collapsedAnchor`）。
            //   ⚠ 历史：此处曾写「用 AnimatedVisibility targetState 兜底」——宿主改成
            //     常驻 `visible = true` 后 AV 恒 Entered，那个兜底**已不存在**；同时
            //     `sharedBounds` 的 BoundsTransform 也不再执行（外壳几何改由
            //     `PlayerSheetRenderer` 发布给 `MeloXShellGeom`，见那里注释）。
            sinkEnabled = { hostExitingState.value },
        )
    }
    val sharedShellModifier = if (shellGeometryFromSheet) {
        // 几何由外层 meilox `BottomSheet` 负责：本宿主不参与 sharedBounds morph，
        // 保持 fillMaxSize 原始尺寸 ⇒ 内容不重排、不缩放（详见参数处说明）。
        Modifier
    } else with(sharedTransitionScope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key = sharedPlayerShellKey()),
            animatedVisibilityScope = animatedVisibilityScope,
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            boundsTransform = sinkBoundsTransform,
            // 🔴🔴 2026-10-29 08:3x：回退 `ScaleToBounds` → 仍用 `RemeasureToBounds`。
            //   `ScaleToBounds(Crop)` 虽省去每帧重测，但它是「满屏布局整块矩阵缩放」——
            //   圆角半径同比缩到≈0（打开/回收的迷你态看到直角）、满屏深色背景被裁成小方块
            //   （迷你栏四周直角黑框）。这是矩阵缩放圆角的固有缺陷，无法在外层简单补 clip 修复。
            //   ⇒ 回到 0.7.0 的 `RemeasureToBounds`：每帧按当前插值尺寸重排、圆角按当前尺寸重裁，
            //      圆角永远正确。后半段掉帧改从「减少每帧重排开销」方向另治（见下方内容 alpha /
            //      graphicsLayer 每帧 lambda，以及后续 on-device gfxinfo 量化），不再动 resizeMode。
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }

    // NowPlaying owns the player-level Back handler. Child modal overlays are
    // composed later and temporarily disable this handler, so Back always unwinds
    // the topmost visual layer before the player itself is dismissed.
    // 🔴 2026-11-27：必须再叠加 `sheetContentVisibleState` —— 宿主已常驻组合，
    //   否则收起态下本 handler 会把系统返回整段吃掉（见该 State 定义处注释）。
    BackHandler(enabled = !showActions && !showQuality && sheetContentVisibleState.value) {
        if (showLandscapeSkyline) {
            showLandscapeSkyline = false
            return@BackHandler
        }
        // ★ 2026-10-25：转屏形变未结束先不退出（见 `orientationBusy`）。
        if (orientTransition.isRunning) return@BackHandler
        onDismiss()
    }

    // ★ 2026-10-23：保留 State **本体**（`transitionInFlightState`），另解包一个 `by` 版本。
    //   本体要下传给 Scene → 歌词面板，让面板在自己的内部读 `.value`；
    //   中间层（Scene）**只转发引用、不读值** ⇒ 不会因此多重组一次。
    //   用途：开/闭播放页的 morph 期间把歌词逐行模糊降到 0（见 `MeloXIOSLyricsPanel`
    //   的 `shellTransitioning` 注释——真机实测模糊是歌词页 jank 的第一大头）。
    // 🔴🔴🔴 2026-11-27（`openProgress` 换成 renderer 的 `motionProgress` 之后必须补的一项）：
    //   `motionProgress` 在**拖拽期恒为 1f**（`playerClosingDragFrame` 的语义：页面刚性下沉、
    //   morph 不前进，只被外壳裁切）⇒ 只看 `p < 0.999f` 会把「正在拖拽」误判成「不在转场」
    //   ⇒ 拖拽中控件重新可点、拦截闸门失效（正是用户报过的「缩小成迷你栏的瞬间点击」那类残留）。
    //   ⇒ 追加 sheet/renderer 自己的转场事实：`sheetState.isTransitioning`
    //     （拖拽中 `isDragging=true`、松手后 release/spring 仍在跑 ⇒ 恒 true）。
    //   ⚠ 必须经 `derivedStateOf`：`isTransitioning` 内部读 `value`（逐帧），组合期裸读会每帧重组。
    val sheetTransitioningState = remember(sheetState) {
        derivedStateOf { sheetState?.isTransitioning ?: false }
    }
    // ★★ 2026-12-10 十五修：sheet 开/关转场进行中锁死横竖屏，防「转场未结束就转屏」导致封面错位。
    //   见 `MeloXSheetTransitionOrientationLock` 的文档注释（病根 / 做法 / 局限）。
    //   方向取 `window.isLandscape`（即时值，288 行）：锁的语义 = 冻结在进入转场那一刻的当前朝向。
    MeloXSheetTransitionOrientationLock(
        transitioning = sheetTransitioningState.value,
        landscape = window.isLandscape,
    )
    val transitionInFlightRaw = remember(expansionProgressState, sheetTransitioningState, sheetState) {
        derivedStateOf {
            if (sheetState != null) {
                // ★ 2026-11-29（修「退出后迷你栏不能立刻点开」+ 背景稳态被冻结）：
                //   sheet 是单一状态源，`isTransitioning` 已覆盖展开 / 收起 / 拖拽 / 松手弹簧，
                //   且**收起稳态**（value == collapsedBound）为 false。
                //   ⚠ 不能再用 `progress < 0.999` 兜底：收起稳态 progress = 0，会让本标志恒 true
                //     ⇒ 背景会被 `shellTransition` 永久冻结。
                sheetTransitioningState.value
            } else {
                expansionProgressState.value < 0.999f
            }
        }
    }
    // ★ 2026-11-06：**正式生效的优化**（真机 A/B 验证，见 SPEC-open-jank-2026-11-06.md §5.5）。
    //   实测依据（真机 atrace）：`p` 跨过 0.999 的那一帧，`transitionInFlight` 由 true 翻 false，
    //   `LocalMeloXPlayerControlsEnabled` 随之由 false 翻 true ⇒ 整棵场景控件树重组 + display list
    //   重录（`Record View#draw()` 12.78ms），后续几帧主线程阻塞在 `postAndWait`，掉 5–6 帧 ——
    //   这正是「展开动画最后一顿」。把翻转推迟 120ms（画面已静止），同样的掉帧不再可感知。
    //   ⚠ 语义完全不变：false→true（开始过渡）**立即**生效，只有 true→false 被推迟，
    //     所以收起方向、手势拦截、控件禁用都比原来更保守，不会漏拦。
    val transitionInFlightState =
        if (MELOX_SETTLE_HOLD_MS == 0L) transitionInFlightRaw
        else rememberDelayedFalse(transitionInFlightRaw, MELOX_SETTLE_HOLD_MS)
    val transitionInFlight by transitionInFlightState
    // ★ 2026-10-24 修「塌缩时控件飞向右下角」：播放页**正在关闭**（朝 Hidden 收拢且未落定）
    //   这一段时间，强制把横竖屏过渡视为已落定（见 Scene 里 `closingPlayer`）。
    //   否则塌缩（expansionProgress 1→0，可用尺寸在缩）与 orientTransition 的横竖屏交叉
    //   淡变同框跑：np-controls 在「竖屏底栏矩形」与「横屏左列矩形」之间插值，而被插值的
    //   约束正跟着塌缩在缩 ⇒ 拿到错误目标矩形 ⇒ 控件被甩到右下角、底栏留空（同时漏首页）。
    //   判定精确限定在「关闭方向」（`targetState == Hidden`），打开方向绝不受影响。
    // 🔴🔴🔴 2026-11-27 重构：原判据读 `transitionTargetOpen`（镜像第二状态源）——
    //   现在 `closingPlayer` 直接在 sheet 收起方向派生（`!isExpanded`，同上方
    //   `closingIntent` 的口径）。sheet 推进收起的第一帧 `targetAnchor` 就翻到
    //   collapsed ⇒ 方向立即成立，不依赖任何外部提前镜像。
    val closingPlayerState = sheetClosingState
    // ★ 2026-10-22：把「外壳正在动」写进运行期总闸，供两处**不在本函数里**的付钱方读取：
    //   ① 流光背景网格（同文件下方 `MeloXFlowingLightBackdrop`）—— 运动期降频；
    //   ② 回前台管线预热（MeloXApp 根）—— 运动期不挂预热块，避免和动画抢 RenderThread。
    //   只写布尔（首尾各一次），不读 `expansionProgress` 的任何连续值。
    //   ⚠ 播放页收起 / 转屏时本函数可能整棵被移出组合，协程不会跑完 ⇒ 必须显式复位，
    //     否则背景会永久停在降频档、预热永久不跑（见 `MeloXUiMotionRuntime` 第 3 条约束）。
    LaunchedEffect(transitionInFlight) {
        if (transitionInFlight) {
            MeloXUiMotionRuntime.shellTransition = true
        } else {
            MeloXUiMotionRuntime.shellTransition = false
        }
    }
    DisposableEffect(Unit) {
        onDispose { MeloXUiMotionRuntime.shellTransition = false }
    }
    // ⚠ 2026-10-22：另外两条**阈值穿越型**判据，同样收成离散 State。
    //   它们原本是在组合体里对 `expansionProgress` 直接比较 ⇒ 每帧重算 + 每帧重组
    //   （`isPlaying` 还会一路下传进背景/歌词，波及面很大）。
    //   语义一字未改：> 0.72f / >= 0.98f 与原文完全相同。
    val shellExpandedEnough by remember(expansionProgressState) {
        derivedStateOf { expansionProgressState.value > 0.72f }
    }
    val shellFullyExpanded by remember(expansionProgressState) {
        derivedStateOf { expansionProgressState.value >= 0.98f }
    }
    // ⚠ 2026-10-22：下传给 `SharedArtworkDestination` 的必须是 **lambda**，不能是解包后的 Float。
    //   在这里（SharedHost 的 scope）读 `.value` 会让整棵宿主重新变成每帧重组 ——
    //   前面所有下沉白费。改为把「怎么读」传下去，让封面那个**自己的** scope 去读
    //   （它本来就因为 `orientTransition` 每帧重组，范围仅限自身，见该函数内注释）。
    val expansionProgressProvider: () -> Float = remember(expansionProgressState) {
        { expansionProgressState.value }
    }
    val interactivePlayer = sheetState?.acceptsPlayerInput ?: !transitionInFlight
    // ★★★ 2026-10-15（打开播放页流畅度）：**常驻重层延后组合**。
    //
    // 事实：`MeloXIOSNowPlayingScene` 里「歌词」与「队列」两棵子树是**常驻**的（页面切换靠
    // 各自的 alpha/offset 做交叉淡入，见 scene 里那两个 Box）。封面页（打开播放页时的
    // 初始页）它们的 alpha 恒 0 ⇒ **一个像素都看不见**，但 `graphicsLayer{alpha=0}` 不会让
    // Compose 跳过子树：两棵子树照常参与**组合 / 测量 / 布局 / 绘制**。而它们恰好是本页最重
    // 的两块 —— 歌词是一整个 `LazyColumn`（`LazyLayoutCacheWindow(ahead=720dp, behind=240dp)`
    // ⇒ 视口外还多组合若干行）+ 逐字 `Canvas`；队列是一整个列表。
    //
    // 于是「打开播放页」这条 360ms 的 morph 时间线上，每一帧都在为**看不见的内容**付电。
    //
    // ⇒ 把它们的**首次组合**推到展开动画落定之后（`expansionProgress` 到 1）。
    //   · 为什么用 latch（单向置真）：收起方向 `transitionInFlight` 会重新变 true，
    //     若直接拿它当判据，下拉返回时歌词会在**手势中途凭空消失**（用户报障过的那类事故）。
    //   · 落定后立刻组合 ⇒ 用户之后滑到歌词/队列页时**早已就绪**，不会把卡顿转移到切页。
    //   · 场景侧还留了「当前页不是封面页 ⇒ 立刻组合」的旁路（冷启动直接进歌词页等），
    //     所以这条只影响「封面页的展开动画」这一种情形。
    //
    //   ★ 2026-10-22：拆成**两级**。原来歌词树和队列树在同一帧一起建，两棵 LazyColumn
    //     的 measure/layout 叠在一起 ⇒ morph 落定那一帧出现一次顿挫（用户：「掉帧卡顿感」
    //     最明显的那一下）。现在落定后第 1 帧只建歌词，让出一帧再建队列（+11ms）。
    //     用户在 11ms 内不可能切到队列页，「不转移卡顿」的前提依然成立。
    var residentLayersReady by remember { mutableStateOf(false) }
    var residentQueueLayersReady by remember { mutableStateOf(false) }
    // 🔴🔴🔴 2026-11-29（用户：「迷你栏进入播放页的歌词页卡顿，在老迷你栏动画底层就一直存在」）
    //
    //   上面这套 `transitionInFlight → residentLayersReady` 有个**结构性缺口**：
    //   `residentLayersReady` 只在「展开动画**落定之后**」才置真 ⇒ 它预热的是**下一次**展开。
    //   而 **App 冷启动后停在全屏播放页、用户从迷你栏第一次展开时**，latch 还是 false
    //   ⇒ 歌词 LazyColumn 是在 **morph 进行中**才首次组合的：首次测量 + 布局 + 逐行
    //   Canvas/BlurMaskFilter 构建 + 首次提交 display list + 首次上传字体纹理，
    //   全部压在与整页缩放（GPU 重采样）同一帧上 ⇒ 那一下就是用户报的卡顿。
    //   「第二次正常」正是这个 one-way latch 的特征。
    //
    //   meilox 没有这个问题：它的歌词是**真实节点、常驻在场景树里**（`PlayerLyricsView`
    //   随 `Crossfade` 一起组合），展开时早已预热完毕，所以丝滑。
    //   ⇒ fork 要等价，必须在**收起态（迷你栏）空闲时**就把两棵树组合出来并栅格化一次，
    //     而不是等展开结束。判据用「外壳完全收起且不在过渡中」——此时屏幕上是迷你栏，
    //     播放页宿主 content alpha=0，预热不会改变任何可见像素。
    //
    //   ⚠ 只置真不置假：与上方 latch 同口径，避免下拉返回时歌词在**手势中途**凭空消失
    //     （那是用户报过的事故）。预热一旦完成就永久就绪。
    //   ⚠ 必须让出若干帧再置真：让首帧（迷你栏本体）先画出去，再把预热成本摊到后续帧。
    //   ⚠ 收起判定走 `derivedStateOf`（**不裸读** `expansionProgressState.value`）：
    //     本文件 453-459 行的铁律 —— 组合期裸读逐帧状态会每帧重组根作用域。
    //     用 derivedStateOf 收成离散布尔后，转场全程只在「是否完全收起」翻越时才通知。
    val shellIdleCollapsedState = remember(expansionProgressState, transitionInFlightState) {
        derivedStateOf {
            !transitionInFlightState.value && expansionProgressState.value <= 0.001f
        }
    }
    // ⚠ key 必须是**值**而不是 `State` 对象：
    //    `derivedStateOf` 每次重组都返回同一个实例 ⇒ 拿对象当 key 会让本 effect
    //    只启动一次；若那一次正好在过渡中（`!idle`），它会立刻 return 且**永不重试**，
    //    预热彻底失效。用值做 key ⇒ 每次「是否完全收起」翻越都重新评估。
    //    读值发生在 LaunchedEffect 的 key 位置（非组合体），不会像裸读那样每帧重组。
    val shellIdleCollapsed by shellIdleCollapsedState
    LaunchedEffect(shellIdleCollapsed) {
        if (!shellIdleCollapsed || residentLayersReady) return@LaunchedEffect
        // 迷你栏先稳稳画出去，再把歌词树的首次组合摊到后续帧。
        repeat(MELOX_COLLAPSED_PREWARM_GRACE_FRAMES) { withFrameNanos { } }
        residentLayersReady = true
        // 同上方两级策略：队列树再让一帧，两笔成本不落在同一帧。
        withFrameNanos { }
        residentQueueLayersReady = true
    }
    LaunchedEffect(transitionInFlight) {
        if (!transitionInFlight) {
            // ★ 2026-10-24：落定后让出若干帧（`MELOX_RESIDENT_LAYERS_SETTLE_GRACE_FRAMES`），
            // 把歌词 / 队列层的**首次组合 + 首次栅格化**整体推到静止态（封面页 idle），
            // 避免与 morph 尾帧抢帧 / 帧序竞态导致「第一次展开偶尔不丝滑、第二次正常」
            // （第二次因 one-way latch + alpha=0 跳过绘制而不再付费）。见常量注释。
            // 期间若用户又收起（`transitionInFlight` 翻回 true）本 effect 取消、不会误置真；
            // 切到歌词 / 队列页的 `!artworkVisible` 旁路仍即时组合，宽限期内也照常。
            val graceFrames = MELOX_RESIDENT_LAYERS_SETTLE_GRACE_FRAMES
            repeat(graceFrames) { withFrameNanos { } }
            residentLayersReady = true
            // 等这一帧真正画出去再建第二棵树，两笔成本不会落在同一帧。
            withFrameNanos { }
            residentQueueLayersReady = true
        }
    }

    // ★ 2026-12-17 转屏稳定性（用户：「转屏还能更流畅、更稳定、不出 bug 吗」→「先做 ad」）：
    //   播放页 inset 的**唯一驱动点** —— 状态栏 / 导航栏 / 挖孔左 / 挖孔右 四值同帧更新，
    //   子树里所有 inset Modifier 与封面避让都从 `LocalMeloXPlayerInsets` 读 ⇒ 转屏时
    //   不会再出现「顶部已归位、底部还差一帧」「挖孔残留」。
    val playerInsetsSnapshot = rememberMeloXPlayerInsetsSnapshot()
    // ★★ B（2026-12-17，用户「加上b看看」）：转屏期间按**目标方向**给预期值，不等系统派发。
    //   · 目标横屏：沉浸强制 ⇒ 顶部 / 底部恒 0（横屏规则），立即生效，不等系统派发；
    //   · 目标竖屏：实际读数可能仍是横屏的 0 ⇒ 用 [MeloXPlayerInsetCache]（上次竖屏真实值）兜底；
    //   · **cutout 不预读**：挖孔旋转后落左还是右取决于旋转方向，无法可靠推断 ⇒ 保持实际值，
    //     由 16ms 轮询补齐（配合 `hasCutout = isLandscape && …` 保证竖屏不误避让）。
    val orientAnimatingForInsets = orientTransition.currentState != orientTransition.targetState
    val effectiveInsets = if (orientAnimatingForInsets) {
        if (orientTarget) {
            playerInsetsSnapshot.copy(statusBarTopPx = 0, navBottomPx = 0)
        } else {
            playerInsetsSnapshot.copy(
                statusBarTopPx = playerInsetsSnapshot.statusBarTopPx.takeIf { it > 0 }
                    ?: MeloXPlayerInsetCache.statusBarTopPx,
                navBottomPx = playerInsetsSnapshot.navBottomPx.takeIf { it > 0 }
                    ?: MeloXPlayerInsetCache.navigationBarBottomPx,
            )
        }
    } else {
        playerInsetsSnapshot
    }
    CompositionLocalProvider(LocalMeloXPlayerInsets provides effectiveInsets) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        // 🔴🔴🔴 2026-11-27 重构（**收起手势只由 meilox 驱动**）：
        //   此处原有本宿主自研的一整套下拉收起手势 —— `dragRangePx` / `seekCollapseBy` /
        //   `beginCollapseDrag` / `settleFromCurrent` / `dragState` /
        //   `alternatePageCollapseConnection` / `alternateGrabberDragModifier`。
        //   它们的落点分别是 `onSeekCollapse(fraction)`（→ `snapTo`）与
        //   `onSettleCollapse(collapse)`（→ `collapse/expand(spring)`）。
        //
        //   ⛔ 问题：meilox `PlayerSheetRenderer.sheetGestures` 已经挂在同一批节点上
        //   （`collapsedContent` / 内容 Box / 顶部拖拽区 / 圆角裁剪层，四处逐字移植），
        //   它用 `state.dispatchRawDelta(...)` + `state.performFling(...)` 直接驱动
        //   `GlasmioBottomSheetState` ⇒ `settle(collapsedAnchor, spring)`。
        //   两套同时启用 = **同一个 state 两条时间线**：松手瞬间一边走 `performFling`
        //   的 settle，另一边走 `onSettleCollapse` 的 collapse/expand，起手与末段互相
        //   打断 ⇒ 用户报的「下拉收起的收起动画不太对」。
        //
        //   ✅ meilox 源码里**没有**这套东西（已逐文件核对 `component/sheet/*`：手势只有
        //   `sheetGestures` 一份；`LyricScreen` 的 `nestedScrollConnection` 只做控件显隐，
        //   `PlayerQueueTopOverscroll` 只做列表顶部橡皮筋，都与收起无关）。
        //   ⇒ 整套删除，开合手势（含歌词页 / 队列页从顶部下拉）统一由 meilox `sheetGestures` 接管。
        //   ⚠ `grabberDragModifier` 仍在 Scene 形参上，但现在恒传 `Modifier`（不再挂 draggable）。


        // ★ 2026-10-25：整屏背板捕获按**消费者门控**挂载。`actionsBackdrop`（本函数内
        //   `rememberLayerBackdrop()`）的唯一消费者是 ⋯ 菜单与音质浮层（见下方
        //   `CompositionLocalProvider(LocalMeloXBackdrop provides actionsBackdrop)`，
        //   其注释「the actions overlay samples the fully composed Now Playing scene
        //   from outside that recording layer」）——两者都关着时（**整个开合 morph
        //   全程**）没有任何东西采样这块纹理，但 `LayerBackdropNode.draw` 是无条件重录
        //   （kyant 库反编译确认）：morph 期整棵子树每帧失效 ⇒ 每帧整屏重录+重传。
        //   atrace 实测（tmp/morph/morph3.trace，V2505A 1440x3168）：morph 期该捕获
        //   每帧上传 18.25MB，是 morph 期纹理上传的最大单项（morph 16~33MB/帧
        //   vs 播放页静止 0.01MB/帧 vs 首页 3.3MB/帧）。
        //   ⚠ 关断后留 Grace：浮层退场动画（ModalBottomSheet / MeloXGlassDialog，
        //   ~200-350ms）期间玻璃仍在采样背板，不能当场摘捕获。
        //   ⚠ 判据只在开/关两帧翻转 ⇒ 不引入每帧重组（与 `miniSurfaceVisible` 同套路）。
        // 🔴🔴 2026-12-14（用户：「点击歌名 / 三点菜单呼出的菜单还是没有 glasmio 液态材质」）：
        //   录制层原来只按 `showActions / showQuality / actionsOverlayVisible` 挂载 ——
        //   那三个都只覆盖**右下角 ⋯ 的 actions sheet**。歌名菜单（`MeloXPlaybackTitleMenu`）
        //   是场景内自己维护的 `expanded`，宿主完全不知道 ⇒ 菜单打开时录制层根本没挂，
        //   玻璃采样到空纹理 ⇒ 只剩一块半透明纯色卡片（真机截图已证实：无折射、无色晕）。
        //   ⇒ 把 `sceneCaptureRequests.count`（`MeloXGlasmioCaptureWhile` 打的计数，
        //     现在两个菜单在展开期间都会 +1）并进判据：任何一个玻璃菜单/弹层在等录制，
        //     录制层就挂上。
        LaunchedEffect(showActions, showQuality, actionsOverlayVisible, sceneCaptureRequests.count) {
            if (showActions || showQuality || actionsOverlayVisible || sceneCaptureRequests.count > 0) {
                actionsBackdropNeeded = true
            } else {
                delay(ACTIONS_BACKDROP_EXIT_GRACE_MS)
                actionsBackdropNeeded = false
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    // 🔴 2026-12-15：glasmio 菜单展开期间不再叠 kyant 的 layerBackdrop。
                    //   本仓正常出玻璃的 MeloXGlasmioPageBackdropHost 一个节点上只挂一层；
                    //   这里两层 layer 同挂会让 glasmio 那层采到被前一层处理过的低清纹理
                    //   （真机就是灰板 + 马赛克块）。菜单展开时 actions sheet 不会同时出现。
                    if (actionsBackdropNeeded && sceneCaptureRequests.count == 0) {
                        Modifier.layerBackdrop(actionsBackdrop)
                    } else Modifier,
                )
                .then(
                    if (glasmioCapturing) {
                        Modifier
                            // ★ 2026-12-13：与上游 485997fc 对齐——两份录制层挂在
                            //   同一个分支里（只在这里需要取样）。上游用的
                            //   `glasmioLayerBackdrop` 在本仓库锁的 glasmio 版本里
                            //   不存在；库源码里它与
                            //   `conditionalLayerBackdrop(backdrop, true, Unspecified, false)`
                            //   走同一条 LayerBackdropElement（captureEnabled=true /
                            //   reuseContent=false），故用后者表达同一语义。
                            //   曾把这一条常驻挂在根 Box 上 ⇒ 启动 2s 内 RenderThread
                            //   native SIGSEGV（hwui prepareTreeImpl 递归 500+ 层）。
                            .conditionalLayerBackdrop(
                                glasmioPlayerBackdrop,
                                true,
                                Dp.Unspecified,
                                false,
                            )
                    } else {
                        Modifier
                    },
                )
                // ⚠⚠ 2026-12-15（「玻璃白色和灰色不透明」）：
                //   位置登记从上面那个「只在需要录制时才挂」的分支里**移出来常驻**。
                //   glasmio 的 `GlasmioBackdropHost` 是常驻 `trackBackdropPosition` 的，
                //   菜单弹出的当帧就已经有坐标；我们原来跟着录制开关一起挂 ⇒ 弹出当帧
                //   还没登记 ⇒ 弹窗里采样矩形落空，玻璃退化成一块纯色板。
                //   只登记位置、不录制像素，开销可忽略。
                .trackBackdropPosition(glasmioPlayerBackdrop, glasmioPlayerFrame),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(sharedShellModifier)
                    // 外壳与页面用**同一个形状函数**（平滑圆角／Lamé 超椭圆）—— 正圆弧在直边处
                    // 曲率跳变，就是用户说的「圆弧的过渡很生硬」的来源。
                    // ⚠ 2026-10-22：`graphicsLayer { shape = …; clip = true }` 与原来的
                    //   `Modifier.clip(shellShape)` **完全同义**（`clip()` 内部实现就是
                    //   `graphicsLayer(shape = shape, clip = true)`），唯一区别是**求值挪到
                    //   绘制相位** ⇒ 每帧只更新图层属性，不再重组整棵宿主。
                    // ⚠⚠ 形状必须走 `MeloXSlideShapeCache`（不是每次 new）：`MeloSmoothCornerShape`
                    //   没实现 equals（引用相等），每帧喂新实例会让 `RenderNode.setOutline`
                    //   每帧重设 + 裁剪层每帧重栅格化 —— 这正是 `MeloXPageTransitions.kt` 里
                    //   已经踩过并写了缓存的坑（那份注释还点名「播放页打开时外壳 morph 与
                    //   后方页面退让同时跑，漏掉的那一边照样每帧喂新 shape」）。
                    //   缓存按半径命中 ⇒ 半径不变时 outline 一次都不重建；半径变（动画中）
                    //   也只重建那么多次，与逐帧新建相比是数量级差异。
                    // ⚠ `flattenAnim.value` 也必须在这里读（它同样每帧在变）。
                    .graphicsLayer {
                        // ⚠⚠⚠ 2026-10-24 修「动画末端圆角偶尔没跟屏幕贴合（提前变直）」：
                        //   坐平乘子 `(1 - flattenAnim)` 的生效时机原本只取决于
                        //   `shellSettledByState`（过渡状态机 settle / `p>=1` 兜底）的翻转，
                        //   而它与「主时间线真正渲染到 p=1 那一帧」之间**存在帧序竞态**：
                        //   · `shellSettledByState` 可能在 p 仍 < 1 的最后一帧之前一帧就翻真；
                        //   · 或重组合时 `flattenAnim` 被 `remember { Animatable(if (shellSettledByState) 1f else 0f) }`
                        //     初始化成 1f（已坐平），而本次又处于展开过程 ⇒ 整段打开动画圆角都被乘到 0。
                        //   两种情况下，打开动画末端的圆角都会**提前变成直角**（不贴合屏幕）。
                        //
                        //   ⇒ 把坐平乘子的生效**直接门控在「本帧 p 真正 >= 1」**：
                        //      `p < 1` 时强制 flatten 部分为 0 ⇒ 圆角严格 = `meloXPlayerShellCornerDp(p)`，
                        //      在 p→1 时取到系统屏幕圆角峰值（贴合屏幕），绝不会被提前坐平；
                        //      `p >= 1`（主时间线已跑完）才允许 `flattenAnim` 介入，给出原设计的 140ms
                        //      平滑收口到直角。
                        //   该闸门只读 `expansionProgressState.value` 与 `flattenAnim.value` 这两个本就在
                        //    graphicsLayer lambda 内读取的值（不违反「组合期禁读动画值」那条性能铁律）。
                        //   关闭方向不受影响：关闭第一帧 p 仍 =1 但 `flattenAnim` 已被 `snapTo(0)`，
                        //   乘子 = (1 - 0) = 1 ⇒ 圆角当帧就是系统圆角峰值，随后随收缩落到 24dp（原语义不变）。
                        val p = expansionProgressState.value
                        // ★★ 2026-12-09 五修撤回：圆角坐平**不再**绑 exp（四修让它转场一开始就
                        //   变直角，用户否决）。回到 `flattenAnim`：由 `flattenFollowsImmersive`
                        //   （exp≥0.96，转场视觉落定）触发，与封面放大同 420ms/FastOutSlowIn
                        //   ⇒ 转场期间圆角完整保留，落定后收圆角与放大同步、起步有速度不卡。
                        val flattenRaw = flattenAnim.value
                        // ⚠ 与 `shellSettledByState` 同一阈值（0.999f，不是严格 1f）：
                        //   这条闸门只是「flatten 未启动前先别让它生效」的保险，
                        //   `flattenAnim` 现在只在 transition 彻底静止后才涨（见 §坐平判据）。
                        // ★★ 2026-11-01 定案（第四版，演进表见 `MeloXPlayerTransitionSpec` 常量处）：
                        //   **两个方向共用**几何律 `min(屏角, 矩形高/2)`，**`closing` 判据已删除**。
                        //   ④ 的真因：手势拖拽收起时 `MeloXApp` 刻意把 `playerClosingIntent` 写
                        //   `false`（内容层要跟手），直到**松手 settle 那一帧**才翻 true ⇒ 外壳圆角
                        //   会从「打开窗口」的中间值（p=0.6 时 ≈31.7dp）**瞬间跳到**几何律的 46dp
                        //   —— 正是用户报的「肉眼看不到、但有一瞬在闪」。
                        //   ⚠ 必须用 `MeloXShellGeom.bounds`（sharedBounds 每帧落下的**真值矩形**），
                        //     不能用本节点 `size`：迷你玻璃那层用的是它自己的 shapeSize，
                        //     二者同等于这个 bounds 矩形 ⇒ 两层逐帧同形。
                        //   ⚠ 陈旧值防护：`bounds` / `progress` 是**普通字段且永不清空**，上一轮收起
                        //     结束后会留成迷你栏矩形。若本帧 `p` 与几何进度差得远（典型：点按关闭的
                        //     第一帧 p=1、而遗留矩形只有 48dp 高）⇒ 判为陈旧、传 NaN，让函数回退到
                        //     进度窗口（p≈1 ⇒ 屏角），避免全屏四角被算成 24dp 闪一帧。
                        // ★★★ 2026-11-02 定案（探针 MXFIT 逐帧实证，替换旧的
                        //   `MeloXShellGeom.bounds` + `geomFresh` 口径）：
                        //
                        //   旧口径的两个致命点（真机/模拟器都实测到）：
                        //   ① `geomFresh = abs(MeloXShellGeom.progress - p) <= 0.2` **几乎恒 false**。
                        //      `record()` 由**两侧** overlay 副本各自调用（迷你栏侧 + 播放页侧），
                        //      而两侧的 `p` 是**互补的**（关闭时一侧 0.90、另一侧 0.10）——
                        //      最后写入者是谁就留谁的值 ⇒ 与本帧 `p` 永远差 ~0.8 ⇒ 判陈旧。
                        //      实测整段关闭动画 `geomFresh=false`、`halfHDp=NaN`，外壳圆角被
                        //      兜底窗口一路钉在 `24dp`；而玻璃走几何律 `min(屏角, min(w,h)/2)`
                        //      （p=0.10 时 = 63.6dp）⇒ 外壳 24dp / 玻璃 63.6dp，
                        //      外壳的直角块从玻璃四角探出 ⇒ 用户报的「左右斜上方两条弧线」。
                        //   ② 即便 `geomFresh` 侥幸为 true，`bounds` 也可能滞后一帧（共享元素
                        //      remeasure 与本节点 graphicsLayer 求值次序不定）。
                        //
                        //   ⇒ 直接用**本层 `size`**：`GraphicsLayerScope.size` 就是外壳这一刻
                        //     被 `RemeasureToBounds` 测出来的真实矩形，与玻璃那层
                        //     （现在也是 `fillMaxSize`）**同帧同值**，不存在进度口径问题，
                        //     也不存在陈旧值问题（上一轮遗留的 `bounds` 与本帧 size 无关）。
                        //   ⚠ 必须与玻璃那边 `MeloXPlayerGlassShape.createOutline` 的
                        //     `min(peakPx, min(w,h)/2)` **同值**：本函数取 `min(peak, 高/2)`，
                        //     因为 morph 期恒有 `高 < 宽` ⇒ 两者都等于 `min(peak, 高/2)`。
                        //   ⚠ 不要改回 `MeloXShellGeom.bounds`：那个字段是**全局单槽**，
                        //     被两条互补动画线同时写，天然不适合当半径来源（它只适合
                        //     `MeloXChromeOcclusion` 那种「大范围遮挡」判定，误差容忍度高）。
                        val shellRectH = size.height
                        val halfHDp = if (shellRectH > 0f) shellRectH.toDp().value / 2f else Float.NaN
                        // ★★ 2026-12-09：竖屏沉浸激活时，坐平的生效门**不再钉在 p≥0.999** ——
                        //   它要与封面放大同起（p≥0.90 起跑、700ms 同曲线，见 `flattenStart`）。
                        //   p < 0.90 时 `flattenAnim` 还没启动、`flattenRaw == 0` ⇒ 乘子恒为 1，
                        //   圆角仍严格等于 `meloXPlayerShellCornerDp(p)`（不提前坐平）。
                        //   （横屏 / 开关关 / 自定义图片 ⇒ `portraitImmersiveActivated == false`
                        //     ⇒ 逐字退回旧的 `p >= 0.999f` 口径。）
                        val flattenLive =
                            if (portraitImmersiveActivated) smoothStep(p, 0.85f, 1f) else if (p >= 0.999f) flattenRaw else 0f
                        val radiusDp = meloXPlayerShellCornerDp(
                            p,
                            shellPeakDp,
                            rectHalfHeightDp = halfHDp,
                        ) * (1f - flattenLive)
                        // 🔴🔴🔴 2026-11-27：`toPx()` 内部走 `roundToInt()`，NaN 会抛
                        //   `IllegalArgumentException: Cannot round NaN value`（实测启动即崩）。
                        //   `radiusDp` 的每一环都可能出 NaN（`p` 未测量、`shellPeakDp` 取不到
                        //   系统圆角、`halfHDp` 高度为 0 时故意置 NaN），故这里做最后一道闸：
                        //   非有限值一律按直角（0）处理，绝不把 NaN 送进 `toPx()`。
                        val safeRadiusPx = if (radiusDp.isFinite()) radiusDp.dp.toPx() else 0f
                        shape = shellShapeCache.of(safeRadiusPx, 1f)
                        clip = true
                    }
                    // 🔴🔴🔴 2026-11-27：这里原先还挂 `.nestedScroll(alternatePageCollapseConnection)`
                    //   + `.draggable(dragState, onDragStarted = beginCollapseDrag, onDragStopped =
                    //   settleFromCurrent)` —— 见本 Box 开头的重构说明，整套已删除。
                    //   现在整页（含歌词/队列）的下拉收起由 meilox `sheetGestures` 独家接管。
                ) {


                CompositionLocalProvider(
                    LocalMeloXBackdrop provides playerControlBackdrop,
                    // 🔴 2026-12-14（用户：「播放页点击歌名和三点菜单呼出的菜单适配 glasmio
                    //   液态材质」）：场景内的**歌名菜单**（`MeloXPlaybackTitleMenu`）也要能
                    //   采到播放页这份整屏录制层 —— 它原来只 provide 在下方 actions sheet
                    //   那一层（L~1499），歌名菜单组合在场景内 ⇒ 拿不到 ⇒ 退回底色画布 ⇒
                    //   真机是纯白卡片。这里与 actions sheet 同源 provide（同一对象）。
                    LocalPlayerGlasmioBackdrop provides glasmioPlayerBackdrop,
                    LocalPlayerGlassSnapshot provides playerGlassSnapshot,
                    // 🔴 2026-12-15（真机实证）：1:1 照抄本仓**已验证可用**的
                    //   `MeloXGlasmioPageBackdropHost:102/106` 口径 ——
                    //   `LocalGlassBackdrop` 给跨窗口摊平层、`LocalBlurBackdrop` 给**原始层**。
                    //   菜单/弹层类读的是 `LocalBlurBackdrop`（`GlasmioMenu` 的默认参数），
                    //   拿原始层时库内部自己再包 `rememberStationaryBackdrop` 做窗口换算；
                    //   我们原来在调用点先包一层 CrossWindow 再给出去 ⇒ 坐标被换算了两次，
                    //   采样矩形整体偏移 + 低清 ⇒ 真机就是「阶梯状灰块」。
                    LocalGlassBackdrop provides rememberCrossWindowBackdrop(glasmioPlayerBackdrop),
                    LocalBlurBackdrop provides glasmioPlayerBackdrop,
                    LocalMeloXGlasmioCaptureRequests provides sceneCaptureRequests,
                    // 开启中的真实控件仍然可用；收起方向由外层宿主让出命中。
                    LocalMeloXPlayerControlsEnabled provides interactivePlayer,
                ) {
                    // ★★ 2026-10-26：收起方向内容淡出的**分母** —— 窗口高度（px）。
                    //   外壳是 `fillMaxSize`，所以「本帧 size.height / 窗口高度」就是
                    //   外壳当前高度比。取不到（0）时退化成 1f ⇒ 该帧按「未收缩」处理。
                    val shellFullHeightPx = LocalWindowInfo.current.containerSize.height.toFloat()
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // ⚠ 2026-10-22：`fullPlayerAlpha` 不再在组合期算，
                            //   改在绘制相位读 —— 与原来同一个 smoothStep、同一组阈值。
                            // ★★ 2026-10-26（scale 模式）：阈值改到 0.30→0.72（见
                            //   `MeloXShellContentFade*`）。原来的 0.04→0.52 是给
                            //   `RemeasureToBounds` 配的 —— 那种模式下内容在小盒子里**重排**，
                            //   早早淡入不会有形变；换成 `ScaleToBounds` 后整页被等比压扁，
                            //   p≈0.3 时容器只有 50% 高、内容已 54% 不透明 ⇒ 会看到"文字被拉扁"。
                            //   `MeloXShellScaleMorph=false` 时本行逐字回到历史阈值。
                            .graphicsLayer {
                                // 🔴🔴🔴 2026-11-27（**对齐 meilox 单一状态源**）：
                                //   meilox 的 content slot 根 Box 是**裸的** `graphicsLayer()`
                                //   （AppleMusicPlayer.kt:447），**没有任何**基于开合进度的 alpha 门控。
                                //   开合动画期间内容的可见性 100% 由 renderer 的
                                //   「录制 fullContent + Canvas 用 playerContentAlpha(p) 回放」控制
                                //   （PlayerSheetRenderer.kt:795-862，p = layers.motionProgress = sheet progress）。
                                //   我们此前这条 `smoothStep(expansionProgressState, 0.04, 0.52)` 是
                                //   **自研冗余门控**，且吃的是第二状态源 playerTransitionState：
                                //   上滑手势只驱动 sheet ⇒ expansionProgress 停在 0 ⇒ 内容 alpha=0
                                //   ⇒ 动画期间透明、展开完才显示（真机实证）。
                                //   ⇒ 去掉：content 自身不淡入，交给 renderer 统一回放，
                                //     与 meilox 逐字一致。
                                alpha = 1f
                            },
                    ) {
                        if (MeloXSettingsRuntime.playerShell == MeloXPlayerShell.Classic) {
                            MeloXClassicNowPlayingScene(
                                state = state,
                                page = page,
                                onPageChanged = { destination ->
                                    transitionSourcePage = page
                                    page = destination
                                },
                                onDismiss = { if (!orientTransition.isRunning) onDismiss() },
                                onShowActions = { showActions = true },
                                onShowQuality = { showQuality = true },
                            )
                        } else MeloXIOSNowPlayingScene(
                            state = state,
                            page = page,
                            transitionSourcePage = transitionSourcePage,
                            // ★ 2026-10-25：转屏形变未结束时忽略退出（点小白条 / 抓手同源）。
                            onDismiss = { if (!orientTransition.isRunning) onDismiss() },
                            onPageChanged = { destination ->
                                showLandscapeSkyline = false
                                if (destination != page) {
                                    transitionSourcePage = page
                                    page = destination
                                    if (rememberPlayerPage) {
                                        MeloXSettingsPreferences.setString(context, "playback_last_page", destination.name)
                                    }
                                }
                            },
                            onShowActions = {
                                showQuality = false
                                showActions = true
                            },
                            onShowQuality = {
                                showActions = false
                                showQuality = true
                            },
                            showLandscapeSkyline = showLandscapeSkyline,
                            onShowLandscapeSkyline = { showLandscapeSkyline = true },
                            onHideLandscapeSkyline = { showLandscapeSkyline = false },
                            onLyricsInterfaceHiddenChange = { lyricsInterfaceHidden = it },
                            // 🔴🔴🔴 2026-11-27：原传 `alternateGrabberDragModifier`（本宿主自研
                            //   的 grabber draggable ⇒ `onSeekCollapse`/`onSettleCollapse`）。
                            //   与 meilox `sheetGestures` 双写同一 state ⇒ 收起动画两条时间线。
                            //   meilox 里 grabber 没有独立手势：横屏收起也走 `sheetGestures`
                            //   （挂在 `topDragHeight` 的顶部拖拽区 + 圆角裁剪层）。
                            //   ⇒ 恒传 `Modifier`，把手势交回 meilox 唯一一份。
                            grabberDragModifier = Modifier,
                            lyricsActive = page == MeloXNowPlayingPage.Lyrics &&
                                shellFullyExpanded &&
                                !showLandscapeSkyline,
                            // ★ 常驻重层（歌词/队列）的首帧组合推到展开动画落定之后，见上方 latch 注释。
                            residentLayersReady = residentLayersReady,
                            residentQueueLayersReady = residentQueueLayersReady,
                            orientTransition = orientTransition,
                            columnCenterProgress = columnCenterProgress,
                            // ★ 开 / 闭播放页的 morph 判据（离散 State）：让 Scene 把底栏玻璃、
                            //   四键胶囊、歌词逐行模糊在运动期间降档，落定自动恢复。
                            shellTransitioning = transitionInFlightState,
                            // ★ 塌缩（关闭）方向判定：塌缩期间强制横竖屏过渡落定、关掉 np-controls
                            //   旋转形变，见 Scene 内 `closingPlayer` 用法与本条修复说明。
                            closingPlayer = closingPlayerState,
                            sharedTransitionScope = sharedTransitionScope,
                        )
                    }
                }

            }
        }

        // Keep the artwork outside the player surface's clip and stacking
        // layer so the shared flight remains above the expanding backdrop.
        if (MeloXSettingsRuntime.playerShell != MeloXPlayerShell.Classic) {
                SharedArtworkDestination(
                    state = state,
                    page = page,
                    onArtworkTap = {
                        transitionSourcePage = page
                        page = if (page == MeloXNowPlayingPage.Artwork) MeloXNowPlayingPage.Lyrics else MeloXNowPlayingPage.Artwork
                        if (rememberPlayerPage) {
                            MeloXSettingsPreferences.setString(context, "playback_last_page", page.name)
                        }
                    },
                    expansionProgress = expansionProgressProvider,
                    hidden = showLandscapeSkyline,
                    // ⚠ 只在「播放页已完全展开（不在转场/收起途中）」才接管封面手势。
                    gesturesEnabled = interactivePlayer && !showLandscapeSkyline,
                    orientTransition = orientTransition,
                    columnCenterProgress = columnCenterProgress,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    closingIntent = closingIntent,
                )
        }

        CompositionLocalProvider(
            LocalMeloXBackdrop provides actionsBackdrop,
            // ★ 2026-12-13（适配上游 0.8.0）：把播放页这一层背板交给播放页内的
            //   Glasmio 玻璃弹层采样（音质浮层 / 输出面板 / SelectionMenu / GlassSheet）。
            //   同时给一份**独立的**捕获计数：这些弹层的 `MeloXGlasmioCaptureWhile`
            //   会把请求加到这一份上 ⇒ 驱动的是「播放页录制」，而不是外层页面级宿主 ——
            //   后者根本没挂载，计数若落在它上面就等于没录。
            LocalPlayerGlasmioBackdrop provides glasmioPlayerBackdrop,
            LocalPlayerGlassSnapshot provides playerGlassSnapshot,
            // 🔴 2026-12-15（真机实证）：1:1 照抄本仓**已验证可用**的
            //   `MeloXGlasmioPageBackdropHost:102/106` 口径 ——
            //   `LocalGlassBackdrop` 给跨窗口摊平层、`LocalBlurBackdrop` 给**原始层**。
            //   菜单/弹层类读的是 `LocalBlurBackdrop`（`GlasmioMenu` 的默认参数），
            //   拿原始层时库内部自己再包 `rememberStationaryBackdrop` 做窗口换算；
            //   我们原来在调用点先包一层 CrossWindow 再给出去 ⇒ 坐标被换算了两次，
            //   采样矩形整体偏移 + 低清 ⇒ 真机就是「阶梯状灰块」。
            LocalGlassBackdrop provides rememberCrossWindowBackdrop(glasmioPlayerBackdrop),
            LocalBlurBackdrop provides glasmioPlayerBackdrop,
            LocalMeloXGlasmioCaptureRequests provides sceneCaptureRequests,
        ) {
            MeloXNowPlayingActionsSheet(
                state = state,
                visible = showActions,
                onEffectiveVisibleChange = { actionsOverlayVisible = it },
                onDismiss = { showActions = false },
                onCollapsePlayer = onDismiss,
                onNavigateSearch = onNavigateSearch,
                onLocalMetadataChanged = onLocalMetadataChanged,
                // ★ 只有**平板双栏**才把「天际歌词」挂进 ⋯ 更多：手机横屏的天际入口仍是右列
                //   曲名栏上那枚字形按钮（`LandscapeSongHeader`），竖屏则从来进不去天际。
                //   ⚠ 这里**不看** `MeloXSettingsRuntime.skylineEnabled`：那个开关的语义是
                //   「横屏**自动**启用」（进歌词页就自动进天际），手动点菜单位置属于显式意图，
                //   关掉自动时更应该给一条手动通道，否则平板双栏就彻底没有天际入口了。
                onShowSkyline = if (twoPane) openLandscapeSkyline else null,
            )
            MeloXQualitySelectionOverlay(
                state = state,
                visible = showQuality,
                onDismiss = { showQuality = false },
                onOpenPlaybackSettings = onOpenPlaybackSettings,
            )
        }
    }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedArtworkDestination(
    state: MeloXPlaybackUiState,
    page: MeloXNowPlayingPage,
    // ⚠ 2026-10-22：与下方 `columnCenterProgress` 同一条纪律 —— **每帧状态一律走 `() -> Float`**。
    //   原来这里是值传参，调用方（1853 行的 SharedHost）为了算出这个 Float 必须每帧重组，
    //   于是整棵播放页跟着重组 32 次。改成 lambda 后：host 只在转场起止重组，
    //   每帧读值发生在**本函数自己的 scope**（它本来就因 `orientTransition` 每帧重组，
    //   范围仅限封面这一块）。
    onArtworkTap: () -> Unit,
    expansionProgress: () -> Float,
    hidden: Boolean = false,
    gesturesEnabled: Boolean = false,
    orientTransition: Transition<Boolean>,
    // 双栏「玩家卡片居中」进度 0→1（0 = 左右分栏，1 = 左列滑到屏幕正中）。
    // ⚠ 由外层 host **单一计算后透传**（见那里的长注释）；手机 / 竖屏恒 0，逐像素不变。
    // ⚠ 用 `() -> Float` 而不是值：这是每帧状态，值传参会把**调用方**（host）每帧重组。
    columnCenterProgress: () -> Float = { 0f },
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    // 由外层 host 透传：`MeloXApp` 在动画起跑前写下的方向 intent（详见那里注释）。
    closingIntent: Boolean = false,
) {
    var transitionAnimationEligible by remember { mutableStateOf(false) }
    var previousTransitionActive by remember { mutableStateOf(false) }
    LaunchedEffect(state.isInTransition, page, MeloXSettingsRuntime.transitionUiEnabled) {
        if (state.isInTransition && !previousTransitionActive) {
            transitionAnimationEligible =
                page == MeloXNowPlayingPage.Artwork && MeloXSettingsRuntime.transitionUiEnabled
        } else if (state.isInTransition && page != MeloXNowPlayingPage.Artwork) {
            transitionAnimationEligible = false
        } else if (!state.isInTransition) {
            transitionAnimationEligible = false
        }
        previousTransitionActive = state.isInTransition
    }
    val window = rememberMeloXWindowInfo()
    // ★★ Fix3（时钟同步）：封面本地 `isLandscape` 改走与场景层**完全相同**的
    //   `orientTransition.targetState`，不再用 `window.isLandscape`（即时翻转）。
    //   原因：窗口一旋转，`window.isLandscape` 立刻翻，但场景的几何 `orientProgress`
    //   要等 `ORIENT_SETTLE_FRAMES` 起跑闸才起跑（晚 ~2 帧）；这 2 帧里封面的分页逻辑
    //   （`pageFrameProgress`/`destPageFrame`/padding/手势/天际源）已按横屏算、几何还竖屏
    //   ⇒ "容器已横、进度仍竖" 错位，歌词页还会 "72dp 缩略图硬跳大封面"。
    //   两者共用同一个 `orientTransition` 实例（Scene 与封面同参传入）⇒ targetState 严格同帧，
    //   封面与场景在同一时钟上连续变形 = 真正一镜到底。`twoPane` 仍走 `window`，不受影响。
    val isLandscape = orientTransition.targetState
    // ★ 平板横屏双栏（2026-10-07）：左列封面下方还要放「曲名/艺人行 + 控制条」整块，
    //   封面必须随之上抬（整块在列内居中 ⇒ 封面中心 = 下边距 + 封面高 / 2）。
    //   ⚠ 判据走 `window.supportsPlayerTwoPane`（官方 WindowSizeClass 语义：宽 / 高都「非
    //   Compact」= 宽 ≥ 600dp 且高 ≥ 480dp；2026-10-24 由写死像素门槛升级为尺寸分级），
    //   手机横屏 792×360dp 不满足 ⇒ 恒 false，本文件对其逐像素不变。
    val twoPane = window.supportsPlayerTwoPane
    // Upstream keeps one artwork alive and animates its frame for 0.48s when
    // switching between artwork and alternate pages.
    val headerProgress by animateFloatAsState(
        targetValue = if (page == MeloXNowPlayingPage.Artwork) 0f else 1f,
        animationSpec = tween(
            // ★ 2026-12-05（用户「封面移动学 meilox」）：封面图片缩放进度**不再**硬编码 480
            //   （墙钟 480×系统缩放 1.35 = 648ms），改用 meloXPlayerTweenDurationMillis()
            //   （墙钟=设置时长，默认 360ms）——与 Scene 的标题飞行 / 封面页容器同拍，
            //   封面+标题+封面页内容单一时钟（meilox 单一 fraction 逻辑）。
            //   之前封面 648ms、标题 360ms ⇒ 封面到了标题还在爬（用户报「封面移动不理想」）。
            durationMillis = meloXPlayerTweenDurationMillis(),
            easing = FastOutSlowInEasing,
        ),
        label = "persistent-artwork-page-frame",
    )

    val playbackScale by animateFloatAsState(
        targetValue = if (MeloXSettingsRuntime.reduceMotion || !MeloXSettingsRuntime.artworkMotionEnabled || state.isPlaying) 1f else 0.74f,
        animationSpec = if (state.isPlaying) {
            spring(
                dampingRatio = 0.70f,
                stiffness = 280f,
                visibilityThreshold = 0.001f,
            )
        } else {
            spring(
                dampingRatio = 0.94f,
                stiffness = 360f,
                visibilityThreshold = 0.001f,
            )
        },
        label = "shared-artwork-playback-scale",
    )
    // ★★ 切歌回弹：换歌那一帧，封面从「缩小 + 半透明」弹回原样，取代原来的硬切
    //    （用户反馈「切歌时专辑封面太生硬」）。
    //    ⚠ 三条纪律：
    //    1. 只认 `mediaId`、**不认** `artworkUrl`：封面 url 会被异步回填（Lx 补封面 / 本地扫描），
    //       那是同一首歌的加载，弹一下会被误读成换歌。
    //    2. 「开始播放 / 停止播放」（mediaId 的 null 那一侧）**不弹**：那时播放器本身正在展开
    //       或收起，再叠一层缩放会跟展开动画打架。
    //    3. 「减弱动效」或关闭「封面动效」⇒ 恒 1，原样直切。
    //    ⚠ 读取放在 `graphicsLayer` lambda 里（与 `phaseProvider = { animatable.value }` 同源）：
    //       composition 里直接读 Animatable.value 不订阅快照。
    val switchBounce = remember { Animatable(1f) }
    val switchBounceSeen = remember { ArtworkSwitchBounceSeen() }
    LaunchedEffect(state.mediaId) {
        val previous = switchBounceSeen.mediaId
        val current = state.mediaId
        switchBounceSeen.mediaId = current
        if (previous == null || current == null) return@LaunchedEffect
        if (MeloXSettingsRuntime.reduceMotion || !MeloXSettingsRuntime.artworkMotionEnabled) {
            return@LaunchedEffect
        }
        switchBounce.snapTo(0f)
        // ★★ 2026-12-05（用户：「沉浸式封面切换音乐不要弹跳，有合适的过渡动画就行」）：
        //   沉浸态用 **tween（无过冲）** 的干净交叉淡入；普通态保持原 spring 回弹（逐像素不变）。
        val immersiveSwitch = isLandscape && !twoPane &&
            MeloXSettingsRuntime.landscapeFullscreenCoverEnabled &&
            MeloXSettingsRuntime.playerBackgroundMode != MeloXPlayerBackgroundMode.CustomImage
        switchBounce.animateTo(
            targetValue = 1f,
            animationSpec = if (immersiveSwitch) {
                tween(durationMillis = 420, easing = FastOutSlowInEasing)
            } else {
                spring(
                    dampingRatio = MeloXArtworkSwitchBounceDamping,
                    stiffness = MeloXArtworkSwitchBounceStiffness,
                    visibilityThreshold = 0.001f,
                )
            },
        )
    }

    // ★★ 横屏封面手势（用户要求）：双击 = 播放/暂停，左滑 = 下一首，右滑 = 上一首。
    //   ⚠ 接管范围收得很紧，三条纪律：
    //    1. **竖屏根本不挂** pointerInput：竖屏封面那块区域属于页面级手势（下拉收起等），
    //       多一层手势会改变命中/消费行为，风险远大于收益。
    //    2. 只消费**水平**位移（`dragging` 判定用 `dx`）：竖直方向不消费 ⇒ 下拉收起不受影响。
    //    3. 未展开 / 转场中 / 覆盖层显示时 `enabled=false` ⇒ 手势直接放行（不消费事件）。
    val artworkGesturesEnabled = rememberUpdatedState(gesturesEnabled && !hidden)
    val latestArtworkTap = rememberUpdatedState(onArtworkTap)
    val artworkDrag = remember { Animatable(0f) }
    val artworkGestureScope = rememberCoroutineScope()
    val artworkMaxDragPx = with(LocalDensity.current) { MeloXArtworkSwipeMaxDrag.toPx() }
    val artworkThresholdPx = with(LocalDensity.current) { MeloXArtworkSwipeThreshold.toPx() }
    val artworkGestureModifier = if (isLandscape || MeloXSettingsRuntime.artworkTapLyrics || MeloXSettingsRuntime.artworkSwipeTracks) {
        Modifier.pointerInput(artworkMaxDragPx, artworkThresholdPx, isLandscape, MeloXSettingsRuntime.artworkTapLyrics, MeloXSettingsRuntime.artworkSwipeTracks, page) {
            meloXArtworkGestures(
                enabled = { artworkGesturesEnabled.value },
                swipeEnabled = MeloXSettingsRuntime.artworkSwipeTracks && page == MeloXNowPlayingPage.Artwork || isLandscape && !MeloXSettingsRuntime.artworkSwipeTracks,
                thresholdPx = artworkThresholdPx,
                maxDragPx = artworkMaxDragPx,
                onDragDelta = { delta ->
                    artworkGestureScope.launch {
                        artworkDrag.snapTo(
                            (artworkDrag.value + delta * MeloXArtworkSwipeDamping)
                                .coerceIn(-artworkMaxDragPx, artworkMaxDragPx),
                        )
                    }
                },
                onRelease = { dragged ->
                    artworkGestureScope.launch {
                        artworkDrag.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                        )
                    }
                    when {
                        // 左滑（位移为负）→ 下一首；右滑 → 上一首（与 mini 播放器一致）。
                        dragged <= -artworkThresholdPx -> state.next()
                        dragged >= artworkThresholdPx -> state.previousTrack()
                    }
                },
                onDoubleTap = { state.togglePlayPause() },
                onTap = if (MeloXSettingsRuntime.artworkTapLyrics && page != MeloXNowPlayingPage.Queue) {
                    { latestArtworkTap.value() }
                } else null,
            )
        }
    } else {
        Modifier
    }

    // ★ 阴影强度（模糊副本的 alpha）：AM 的阴影会随播放态轻微呼吸 —— 播放中略强、暂停略收。
    //   旧实现这里是 `elevation = 26.dp / 14.dp` 喂给平台 `.shadow()`；平台 elevation 阴影
    //   在 vivo/iQOO 上几乎不可见且不可控（RenderNode 离屏缓存 + 厂商 ambient/spot 差异），
    //   已于 2026-10-07 换成「封面自身的模糊副本」，这个动画保留下来驱动副本的 alpha。
    val artworkShadowStrength by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.86f,
        animationSpec = spring(
            dampingRatio = 0.92f,
            stiffness = 320f,
        ),
        label = "shared-artwork-shadow",
    )

    val pageFrameProgress = if (isLandscape) 0f else headerProgress
    // ★★ 2026-11-03（第 32 轮）：**暂停缩放的「退出保持」**——修「退出时封面先放大回
    //   播放中尺寸，再做退出动画」。
    //
    //   现象（用户报障）：「横屏暂停时封面是小的，可是退出时他会放大到播放中的大封面
    //   再进行动画」。
    //   根因：`fullScreenScaleBlend = smoothStep(expansionProgress(), .30f, .88f)` 本来只是
    //   「展开途中别把封面二次缩小」的闸门（展开时封面从迷你尺寸飞出，若同时叠加暂停缩小
    //   会变成 0.74×0.74）。但它在**收起方向也会从 1 掉到 0** ⇒ 代入
    //   `effectiveScale = 1 + (playbackScale-1) * blend` 后，暂停缩小（0.74）被逐步还原成
    //   1.0 ⇒ 封面在退出前半段先「长回全尺寸」，然后才跟着外壳缩。
    //   正解：**收起方向把 blend 锁死在 1**，让 `effectiveScale` 全程等于 `playbackScale`。
    //   终点天然对齐、不会在交接处弹跳：迷你栏封面自己也有**同一套**暂停缩小
    //   （`MeloXIOSMiniPlayer.kt` 的同一个 0.74 判据），所以「保持小尺寸飞回去」= 到达即吻合。
    //
    //   ⚠ 判据**不能只靠 `closingIntent`**：手势拖拽收起时 `MeloXApp` 刻意把它写成 false
    //     （内容层要跟手，见 `MeloXShellGeom` 处那段注释），松手 settle 那帧才翻 true。
    //     所以这里用「展开进度**本帧在下降**」判方向，并对整段收起**锁存**——单帧 delta≈0
    //     （动画暂停/掉帧）时不会误清锁存。
    //   ⚠ 用普通数组而不是 snapshot state：它每帧在组合里更新，**绝不能触发重组**
    //     （`ArtworkSwitchBounceSeen` 是同一种用法）。下标 0 = 上一帧进度，1 = 锁存标志。
    val artworkScaleHold = remember { floatArrayOf(-1f, 0f) }
    val expansionNow = expansionProgress()
    val closingNow = expansionNow < artworkScaleHold[0] - 1e-4f || closingIntent
    if (closingNow) {
        artworkScaleHold[1] = 1f
    } else if (expansionNow >= 0.999f) {
        // 重新展开到落定 ⇒ 解除锁存，下次展开仍走原来的渐进闸门。
        artworkScaleHold[1] = 0f
    }
    artworkScaleHold[0] = expansionNow
    val fullScreenScaleBlend = if (artworkScaleHold[1] > 0.5f) {
        1f
    } else {
        smoothStep(expansionNow, 0.30f, 0.88f)
    }
    val effectiveScale = 1f +
        (playbackScale - 1f) * fullScreenScaleBlend * (1f - pageFrameProgress)
    // ★★ 关闭方向把封面「测量尺寸」钉到视觉尺寸 —— 修「横屏暂停下拉关闭，小封面突然变大成大封面」。
    //   根因：`sharedElement` 的 morph 源矩形 = 节点**测量**尺寸（= `targetSize`），内层
    //   `graphicsLayer` 缩放（暂停态 0.74）不进入测量 ⇒ morph 起飞瞬间源矩形是满布局尺寸 ⇒
    //   暂停态那枚 0.74 的小封面会瞬间弹回满尺寸再缩下去（用户报「小封面突然变大成大封面，再拿
    //   这个大封面 morph 回去」）。正确行为：morph 源 = 视觉小封面（= 0.74×targetSize）。
    //   修法：把 `effectiveScale` 从「内层 graphicsLayer 缩放」搬到「盒子测量尺寸」，内层只留
    //   bounce ⇒ 测量尺寸 = 视觉尺寸；且 `盒子尺寸 × 内层 scale` 恒 ≡ 旧 `targetSize × effectiveScale`
    //   （量不变，打开方向逐像素等价）。
    //   ⚠ 仅 `closingNow` 锁存时（`artworkScaleHold[1] > 0.5f`）才搬：关闭途中 `effectiveScale`
    //     恒 0.74 ⇒ 盒子尺寸恒定、不引入逐帧重测；打开方向盒子仍 = `targetSize`，旧行为不变。
    //   ⚠ 内层 clip 半径同步按 `artworkBoxScale` 同比补偿（见下方 `plainArtworkClip`）⇒
    //     可见圆角逐像素不变（否则盒子缩小会让圆角被稀释成更小半径）。
    //   ⚠ 沉浸落定态（横屏单栏）会按 `immersiveP` 把这两个值插值到 1（见下方）= 全屏贴边
    //     的封面不该被「暂停缩小 0.74」或「关闭方向缩放」二次缩小（真机日志实测 boxScale=0.74
    //     把 716dp 缩成 530dp + 93dp 偏移 ⇒ 封面缩小偏上）。其余方向继续用 Base 值，逐像素不变。
    val artworkBoxScaleBase = if (artworkScaleHold[1] > 0.5f) effectiveScale else 1f
    // ★ 内层 transform 的缩放基准与盒子**互补**：关闭方向已把 `effectiveScale` 搬到盒子
    //   测量尺寸（morph 源 = 视觉小封面），内层就只留 `bounce`；打开/原地方向盒子仍是
    //   `targetSize`，`effectiveScale` 必须**留在内层**，否则暂停缩小丢失 ⇒ 封面停在满尺寸
    //   （即「暂停态被放大」，本仓 2026-11-07 报障）。两种方向视觉缩放恒 = `effectiveScale ×
    //   bounce`、与改动前逐像素等价；盒子 `×` 内层 `×` 乘积不变 ⇒ 不双重叠加、不开销。
    val artworkInnerScaleBase = if (artworkScaleHold[1] > 0.5f) 1f else effectiveScale

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .meloXPlayerStatusBarsPadding()
            // ★ 2026-12-05 去掉 `meloXPlayerDisplayCutoutPadding()`（用户口径：
            //   「天际歌词没有封面，可以去除相关的东西」+「封面要突破摄像头的限制」）。
            //   那段 padding 是给「左侧大封面 / 右侧信息栏」整体避让挖孔的；
            //   现在横屏沉浸封面本来就要铺到摄像头下方，天际歌词页又没有封面
            //   ⇒ 整段避让逻辑失去意义。
            //
            // ★★ 2026-12-09（用户：「偏左，右边有空隙」）——**竖屏不再给容器加水平 padding**。
            //   根因实测（探针）：`requiredSize` 已把封面测成 1440×1440px（360dp，= 屏宽）且
            //   `x = -24dp`，但屏幕像素扫描发现封面只画到 **336dp**（= 512 内容区右边界
            //   24+312）—— 越过内容区的部分被上层裁掉了。任何「越界绘制」方案都不可靠。
            //   ⇒ 改成**容器满屏宽**，把 24dp 边距下放给内容自己：
            //     · 非沉浸封面 `portraitSize = maxWidth − 48dp`（仍是 312dp，居中 ⇒ 位置逐像素不变）
            //     · 沉浸封面 `targetSize = maxWidth`、`x = 0` ⇒ 天然铺满、永远在约束内、无裁无夹
            //   ⚠ 本容器里的直接子节点只有封面组与 `TransitionOverlay`（后者用绝对坐标定位），
            //     所以去掉 padding 不会让别的元素丢边距。
            .padding(horizontal = if (isLandscape) 20.dp else 0.dp),
    ) {
        val contentTop = 30.dp
        // ⚠ 非封面页（歌词/列表）那枚 72dp 缩略图的纵向落点，必须等于**场景层**内容区
        //   top = `meloXPlayerStatusBarsPadding` + `SceneGrabber` 高（当前 22dp）。
        //   缩略图与场景 header 行同为 72dp ⇒ 同 top 即天然对齐（缩略图与歌名/按钮同一条水平带）。
        //   之前沿用 `contentTop(30dp)` ⇒ 缩略图比 header 行低 8dp（grabber 由 30dp 改到 22dp 的遗留）。
        //   ⚠ 改 `SceneGrabber` 高度时**必须同步这里**。
        // ★ 2026-12-06（用户「关音量条时标题也要下移一点」）：标题行在关音量条时整体下移
        //   [MeloXHiddenVolumeBarContentShift]（见 Scene 侧 translationY 的 titleDropPx）——
        //   缩略图必须**同步**下移同量，才能维持「缩略图与 header 行同 top（72dp 同高）」的对齐。
        //   开音量条时移位 0 ⇒ 与旧行为逐像素一致。
        val volumeBarHiddenDrop =
            if (MeloXSettingsRuntime.showVolumeSlider) 0.dp else MeloXHiddenVolumeBarContentShift
        val compactFrameTop = 32.dp + volumeBarHiddenDrop
        val portraitContentHeight = (maxHeight - contentTop - MeloXNowPlayingControlsHeight.dp)
            .coerceAtLeast(1.dp)
        // ★ 统一主时间线：封面尺寸/位置由**同一条 orientation Transition** 驱动
        // （与场景层共用 `orientTransition`）。转屏时封面与场景在同一 spring 上连续变形，
        // 不再是「封面独立 tween + 场景独立 tween」两套时钟。
        // ★★ 2026-12-09：容器水平 padding 已归零（见 BoxWithConstraints 顶部注释），
        //   24dp 视觉边距改由这里让出 ⇒ 非沉浸封面仍 = 312dp 且居中（位置逐像素不变）。
        val portraitSize = minOf(
            if (isLandscape) maxWidth else (maxWidth - 48.dp).coerceAtLeast(1.dp),
            portraitContentHeight - 80.dp,
        ).coerceAtLeast(1.dp)
        // ⚠ 横屏封面边长必须与场景层（主布局 + 天际 clip 源尺寸）**同一份**计算 ⇒ 抽到
        //   `meloXLandscapeArtworkSize` 单点维护（平板双栏要在同一公式里扣掉左列控制区）。
        val landscapeSize = meloXLandscapeArtworkSize(
            maxWidth,
            maxHeight,
            twoPane,
            window.ultrawidePlayer,
        )
        // ⚠ 竖屏几何快照必须**先于**图片请求声明（下面只用它兜底，不在本段写）。
        //   真正的锁存发生在本函数末尾、确认容器已是竖形之后。
        val portraitGeom = remember { PortraitArtworkGeom() }
        // 图片请求尺寸按「目标方向终值」取（不随动画每帧重取，避免转屏途中反复重载）。
        // ⚠⚠ 竖屏侧必须用**已锁存的** `portraitGeom.size`兜底，不能直接用本帧的 `portraitSize`：
        //   转屏起手那一帧 `BoxWithConstraints` 的约束可能**还是横屏的**，
        //   此时 `portraitSize = min(横屏宽, (横屏高 − 30 − 279) − 92)` 是负数 ⇒ 被
        //   `coerceAtLeast(1.dp)` 兜成 **1.dp** ⇒ 会真的发一个 1px 的图片请求，
        //   下一帧约束更新后再发正常尺寸 ⇒ 中途重载一次 = 转屏起手一记闪动。
        //   `portraitGeom.size` 只在「容器确实是竖的」时才被写入（见下方），恒为良好值。
        val fullArtworkSizeTarget = if (orientTransition.targetState) {
            landscapeSize
        } else {
            maxOf(portraitSize, portraitGeom.size)
        }
        // ★ Fix2：图片请求尺寸跨方向恒定（取两方向静止终值的较大者），转屏不再重建 ImageRequest
        //   ⇒ 本体 + 阴影副本两处 AsyncImage 零重载（去掉起手那一记解码 / 状态变更顿挫）。
        //   `baseEdge` 仍用 `fullArtworkSizeTarget`（终点边长）保持逐像素等价，两者用途分开。
        // ★ 2026-12-09（竖屏沉浸 v3）：沉浸态封面要满宽 1:1（= 内容宽 + 48dp），比常规竖屏
        //   封面大一档 ⇒ 请求尺寸必须跟上，否则 345dp 的解码位图被拉到 393dp 显示 = 发虚。
        //   ⚠ 只放宽**请求**尺寸；`fullArtworkSizeTarget`（阴影 baseEdge / 冻结基准）不能动，
        //     否则非沉浸态的阴影几何会跟着变。
        val fullArtworkRequestSizeDp = maxOf(
            portraitGeom.size,
            landscapeSize,
            if (MeloXSettingsRuntime.portraitFullscreenCoverEnabled) maxWidth else 0.dp,
        )
        val context = LocalContext.current
        val density = LocalDensity.current.density
        // ★ 2026-10-23（转屏卡顿主因之二，atrace 定位）：请求尺寸**量化到 64px 步长**。
        //   转屏期 `portraitGeom.size` 是**逐帧刷新**的快照（非 state，专门为了不触发重组），
        //   于是 `px = dp × density` 每帧都不同 ⇒ `remember(..., fullArtworkSizePx)` 每帧
        //   重建 `ImageRequest` ⇒ Coil 每帧重发请求 + 重解码 + 重算亮度
        //   ⇒ 两下转屏共 26~28 次 `RenderProxy#copyHWBitmapInto readback`
        //   （HARDWARE 位图像素回读，p50 7.4~8.8ms，最坏 90ms，且抢主窗口的 GPU）。
        //   量化后每 64px 才重建一次。请求本来就是 `Precision.INEXACT`、显示又是
        //   `ContentScale.Crop`，±64px 的解码目标差不可见；且**向上取整**保证永不小于显示
        //   尺寸（不会变糊）。
        val fullArtworkSizePx =
            ((fullArtworkRequestSizePx(fullArtworkRequestSizeDp.value, density) + 63) / 64) * 64
        val fullArtworkModel = remember(context, state.artworkUrl, fullArtworkSizePx) {
            state.artworkUrl?.takeIf(String::isNotBlank)?.let { artworkUrl ->
                ImageRequest.Builder(context)
                    .data(originalArtwork(artworkUrl))
                    .size(fullArtworkSizePx, fullArtworkSizePx)
                    .precision(Precision.INEXACT)
                    .build()
            }
        }
        // ★★ 2026-10-26（修「静止久了点 next 卡第一下」）：**预取下一首封面**。
        //
        //   实测（atrace，暂停态点 next，1440×3168@120Hz）点击后：
        //     · 第 1 帧主线程 16.29ms（animation 5.93 + traversal 10.31，其中 Record 7.22）；
        //     · 同时另一线程在解码 1216×1216 封面 **40.60ms**（副层再并行解一遍 38.17ms）；
        //     · 帧间隔 34.7ms（丢 4 帧），之后又有一帧 15.72ms —— 那是**解码完成的
        //       `onState` 回调**触发的第二记整窗重录（Compose 单 RenderNode：任何失效都
        //       重录 1440×3168 全屏，跟"改了多少"无关）。
        //   ⇒ 点击瞬间没有一帧是干净的：既在等解码，又在重录两遍。
        //
        //   预取后切歌时 Coil 内存命中：解码归零，且封面在**第一帧就 Success**
        //   ⇒ 第二记独立重录被合并掉。请求参数与 [fullArtworkModel] **逐项相同**
        //   （url / size / precision）—— 差一项就是另一个内存缓存 key，等于没预取。
        //
        //   ⚠ 只预取 next，不做 prev：反向会让常驻解码位图翻倍（每张 1216²≈5.9MB），
        //     而用户点 prev 的频次远低于 next。
        LaunchedEffect(state.nextArtworkUrl, fullArtworkSizePx) {
            val nextUrl = state.nextArtworkUrl?.takeIf(String::isNotBlank) ?: return@LaunchedEffect
            if (nextUrl == state.artworkUrl) return@LaunchedEffect
            SingletonImageLoader.get(context).enqueue(
                ImageRequest.Builder(context)
                    .data(originalArtwork(nextUrl))
                    .size(fullArtworkSizePx, fullArtworkSizePx)
                    .precision(Precision.INEXACT)
                    .build(),
            )
        }
        val artworkFooterHeight = 78.dp
        // ★ 竖屏**封面单独**上移量（用户反馈"封面太靠下"）。⚠ 只影响封面：歌名栏保持原位，
        //   所以**不要**在 `ArtworkDetailsWithoutArtwork` 里加等高 Spacer（那会把歌名栏一起顶上去）。
        val portraitY = (
            contentTop +
                (portraitContentHeight - portraitSize - artworkFooterHeight) -
                MeloXPortraitArtworkRaise
            ).coerceAtLeast(0.dp)

        // ★★ 位置改用「容器比例(center fraction)」表达，不用绝对 dp：转屏瞬间容器尺寸会突变，
        //   同一个 x/y 数字进入新容器后含义就变了 ⇒ 封面会先"跳"到错的位置再滑 = "不是直接飞入目标位"。
        //   竖屏封面水平居中(0.5)、横屏在左列中心(0.43÷2 = 0.215)；纵向中心比例实时锁存
        //   （横屏容器里算不出竖屏那一份，必须在竖屏时记下）。
        // ⚠ 竖屏几何用**非 state 快照**保存：在 composition 里写 `mutableStateOf` 会触发反复
        //   重组（弹簧每帧都在动）⇒ 封面抖动。非 state 写入不触发任何失效；Compose 跳过本
        //   scope 时自动保留上一份竖屏值，正是我们要的。
        //   （`portraitGeom` 本身已在图片请求那段声明，此处只做写入。）
        // ⚠⚠ 锁存条件是「**容器真的是竖的**」（`maxHeight > maxWidth`），**不能只看 `!isLandscape`**。
        //   两者不是同一时刻更新的：`isLandscape` 来自 `LocalWindowInfo.containerSize`
        //   （配置变更回调那一刻就翻），而 `BoxWithConstraints` 的 maxWidth/maxHeight 要等
        //   **下一次 measure** 才换成新值 ⇒ 中间存在一个 1 帧窗口：
        //   `isLandscape == false` 但容器约束**还是横屏的**。
        //   那一帧里 `portraitContentHeight = 横屏高 − 30 − 279` 已经是负数 ⇒
        //   `portraitSize = min(横屏宽, 负数 − 92)` 被 `coerceAtLeast(1.dp)` 兜成 **1.dp**，
        //   一旦写进锁存，封面就是**从 1dp 起飞**（整段动画尺寸全错）。
        //   真机上肉眼是否可见取决于「配置回调」与「measure」谁先谁后（不确定），
        //   而修掉它的代价只有半个 if —— 没有理由赌。
        if (maxHeight.value > maxWidth.value) {
            portraitGeom.size = portraitSize
            portraitGeom.centerYFrac = ((portraitY + portraitSize / 2).value / maxHeight.value)
                .coerceIn(0f, 1f)
        }
        // ⚠ 曲线选型（2026-10-09）：
        //   LinearEasing 匀速——无加减速，机械、硬；
        //   FastOutSlowInEasing 两头慢中间快——减速段被误判为卡顿；
        //   LinearOutSlowInEasing 匀速开始→减速结束——前 40% 才入速，飞入感弱；
        //   CubicBezierEasing(0.16,1,0.3,1)——前 16% 时间即冲到 100% 速度，
        //   后 70% 柔和减速落定。既有强启动感（飞），又不硬。
        // ⚠ 曲线选型（2026-10-23 改）：原 `CubicBezierEasing(0.16,1,0.3,1)` 是**强减速**——
        //   起手瞬间冲到满速（弹射感）、之后 70% 的时长慢爬到终点（拖尾），落点虽准但
        //   "前冲后拖"读起来就是生硬 / 不优雅。换成 **对称缓入缓出** `(0.33,0,0.2,1)`：
        //   起步零速度（不起跳）、中段最快、落定零速度（不拖尾）= 丝滑的"滑入滑出"。
        //   ⚠ 仍固定 300ms：与系统旋转动画同时起止，布局淡入淡出也走同一条主轴时钟，
        //     两者融合成一次运动（改时长会脱离系统旋转 ⇒ 封面比窗口晚停 = 更不丝滑）。
        // ★ Fix1（修「转屏封面百分百顿挫」根因）：orientProgress 等纯视觉量**只在绘制期读**，
        //   组合期不订阅 ⇒ BoxWithConstraints 不再每帧 re-subcompose / measure / place / 重录。
        //   曲线与场景层共用（对称缓入缓出 300ms）。
        val orientProgressState = orientTransition.animateFloat(
            transitionSpec = {
                tween(300, easing = CubicBezierEasing(0.33f, 0f, 0.2f, 1f))
            },
            label = "shared-artwork-orient-progress",
        ) { landscape -> if (landscape) 1f else 0f }

        // 横屏左列中心 0.215 随 columnCenterProgress 滑到屏幕中心 0.5（与场景层 Row 同解）。
        // ★ H 轮超宽车机档：恒左对齐，落点 = padding + 边长/2
        //   （[meloXUltrawideArtworkCenterXFrac]），**不再叠加任何居中位移** ——
        //   车机已改成「左列整块播放器 + 右列大字歌词常驻」，没有封面态可居中。
        val landscapeCenterXFracOf = {
            if (twoPane && window.ultrawidePlayer) {
                meloXUltrawideArtworkCenterXFrac(maxWidth, maxHeight)
            } else {
                0.215f + (0.5f - 0.215f) * columnCenterProgress()
            }
        }
        // 横屏纵向目标：手机/竖屏恒 0.5；★ H 轮车机档左列是「封面 + 下方控件块」
        //   整体垂直居中 ⇒ 封面中心不再是 0.5H，走 [meloXUltrawideArtworkCenterYFrac]
        //   （与 Scene 左列 Arrangement.Center 同解，否则封面会压在曲名行上）。
        val landscapeCenterYFracTarget = when {
            twoPane && window.ultrawidePlayer ->
                meloXUltrawideArtworkCenterYFrac(maxWidth, maxHeight)
            twoPane -> meloXTabletLandscapeArtworkCenterYFrac(maxWidth, maxHeight)
            else -> 0.5f
        }

        // ★ 冻结几何：布局只认「目标方向静止终值」，转屏途中恒定 ⇒ 零 measure/place。
        val frozenEdge = fullArtworkSizeTarget
        // 转屏进行中 且 不在开合 morph 中 ⇒ 冻结几何 + transform（morph 期 72dp↔全屏真在变，冻了错位）。
        val morphFreeze = expansionProgress().let { it > 0.01f && it < 0.99f }
        val orientationAnimating = orientTransition.currentState != orientTransition.targetState
        val orientationFrozen = orientationAnimating && !morphFreeze
        val endCenterXFrac = if (orientTransition.targetState) landscapeCenterXFracOf() else 0.5f
        val endCenterYFrac =
            if (orientTransition.targetState) landscapeCenterYFracTarget else portraitGeom.centerYFrac
        // ★★ 2026-12-17 通用挖孔避让（用户：「按机型来，而不是按 iqoo，我要通用修复规则，
        //   同时不影响全屏封面」+「静态修复」+「切换横屏落定偏左、然后右移」）：
        //   横屏**普通封面**左右缘必须落在挖孔内侧。⚠ **静止位（capX）与转屏冻结位（frozenX）
        //   必须走同一套 clamp** —— 否则转屏落定时封面停在未避让的偏左位、转屏结束再右移
        //   （用户 iQOO 实测「落定是偏左，然后会右移」）。
        //   读系统 `displayCutout`（任何机型通用）；**无挖孔（竖屏 / 升降式）⇒ 完全不 clamp**
        //   ⇒ 逐像素零影响（2026-12-17 回归教训：`+4dp` 写死会让竖屏右偏 4dp）。
        val playerInsets = LocalMeloXPlayerInsets.current
        val cutoutLeftDp = with(LocalDensity.current) { playerInsets.cutoutLeftPx.toDp() }
        val cutoutRightDp = with(LocalDensity.current) { playerInsets.cutoutRightPx.toDp() }
        // ⚠ **竖屏强制不 clamp**（`isLandscape &&`）：竖屏挖孔在顶部，left/right 本就该是 0；
        //   即使转屏瞬间残留横屏读数（left=142），也绝不进入避让分支（用户 2026-12-17：
        //   「iqoo竖屏右偏」）。
        val hasCutout = isLandscape && (cutoutLeftDp > 0.dp || cutoutRightDp > 0.dp)
        // ⚠ `capX` / `frozenX` 都相对**内容区**（容器已扣 20dp 水平 padding），而 cutout
        //   相对**屏幕** ⇒ 减掉 padding，再留 4dp 光学间距，不贴死挖孔边。
        val cutoutContentPadDp = if (isLandscape) 20.dp else 0.dp
        fun clampPlainX(x: Dp, size: Dp): Dp {
            if (!hasCutout) return x
            val min = (cutoutLeftDp - cutoutContentPadDp + 4.dp).coerceAtLeast(0.dp)
            val max = (
                maxWidth - (cutoutRightDp - cutoutContentPadDp).coerceAtLeast(0.dp) - size
                ).coerceAtLeast(min)
            return x.coerceIn(min, max)
        }
        val frozenX = clampPlainX(
            (maxWidth * endCenterXFrac - frozenEdge / 2f).coerceAtLeast(0.dp),
            frozenEdge,
        )
        val frozenY = (maxHeight * endCenterYFrac - frozenEdge / 2f).coerceAtLeast(0.dp)

        // ★★ 2026-12-05 横屏沉浸（用户口径 v2）：
        //   「cap 封面转沉浸式加上符合逻辑、丝滑的过渡动画」+「分隔线太明显，AM 是渐变延伸」。
        //   ⇒ 不再用「cap 卡片消失 + 背景层另一张 overlay 出现」的硬切，改为**同一张封面自己变形**：
        //     从 cap 几何（正方形 landscapeSize、左列居中）平滑长大到沉浸几何
        //     （正方形、高 = 屏高、贴左上），同时圆角 → 0、阴影 → 0、右缘渐隐浮现。
        //   480ms FastOutSlowIn，与 AM 的展开节奏一致。
        //   ⚠ 转屏途中 `immersiveP` 强制 0 ⇒ 几何走原冻结/插值路径，转屏动画逐像素不变。
        //   ⚠ 判据与背景层/隐藏门控同源：自定义背景（用户显式选图）时不抢。
        //   ★ 2026-12-12：横屏「全屏封面」改为可关（`landscapeFullscreenCoverEnabled`，默认关）。
        //     关 ⇒ 横屏封面不走一镜到底放大，退回普通封面样式；系统栏沉浸不受影响（选 B）。
        val immersiveTarget = isLandscape && !twoPane && !orientationAnimating &&
            MeloXSettingsRuntime.landscapeFullscreenCoverEnabled &&
            MeloXSettingsRuntime.playerBackgroundMode != MeloXPlayerBackgroundMode.CustomImage
        val immersiveProgressState = animateFloatAsState(
            targetValue = if (immersiveTarget) 1f else 0f,
            animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            label = "immersiveCoverMorph",
        )
        // Fullscreen is a layout choice, not a second animation after the sheet lands.
        // Keep this endpoint measured even when the mini player or flight overlay owns the pixels.
        val portraitImmersiveEnabled = MeloXSettingsRuntime.portraitFullscreenCoverEnabled &&
            MeloXSettingsRuntime.playerBackgroundMode != MeloXPlayerBackgroundMode.CustomImage
        val portraitImmersiveGate = !isLandscape && !twoPane && !orientationAnimating &&
            portraitImmersiveEnabled
        val immersiveP = if (orientationFrozen || !isLandscape) 0f else immersiveProgressState.value
        val portraitImmersiveP = if (portraitImmersiveGate) 1f else 0f
        val immersiveBlend = maxOf(immersiveP, portraitImmersiveP)
        // 沉浸态：暂停缩小 / 关闭方向缩放在贴边封面上必须归 1（与几何同一进度插值 ⇒ 无跳变）。
        val artworkBoxScale = artworkBoxScaleBase + (1f - artworkBoxScaleBase) * immersiveBlend
        val artworkInnerScale = artworkInnerScaleBase + (1f - artworkInnerScaleBase) * immersiveBlend

        // ★ 转屏 transform（绘制期）：以 frozenEdge 为基准**关于中心缩放**，位移把中心送到逐帧
        //   目标中心。静止态 p=0/1 ⇒ s=1、translation=0，与旧 layout 逐像素等价。所有逐帧视觉量
        //   （orientProgress / columnCenterProgress / flightIntensity）只在 lambda 内读。
        // ★★ 2026-10-23 修「转屏进竖屏歌词页：封面先画成屏幕正中的大图、转屏结束才跳到左上角 72dp」：
        //   冻结几何这条快路径只插值了「横屏左列大封面 ⇄ 竖屏**居中**大封面」，把
        //   `pageFrameProgress`（竖屏非封面页 = 1 ⇒ 左上角 72dp 缩略图）整段**绕过了**
        //   （见上方 targetSize/targetX/targetY 的 `if (orientationFrozen)` 分支）。
        //   于是转屏那 300ms 里封面一直是"封面页姿态"，等 `orientationFrozen` 翻 false 的
        //   那一帧 layout 才切到 72dp ⇒ 用户看到的就是「中间一个大封面，然后（硬跳）到左上角」。
        //   ⇒ 修法：**竖屏端几何本身**按 pageFrame 混到 72dp 左上角，再与横屏端按 p 插值。
        //   · `pf` 只在绘制期读（`headerProgress` 是 State）⇒ 不触发重组 / 不重录；
        //   · `pf = pfPortrait × (1 − p)`：p=1 是横屏（横屏任何页都是左列大封面，pageFrame 恒 0），
        //     p=0 才是竖屏（取页面对应的终值）⇒ 横→竖 是「左列大封面 → 左上角缩略图」
        //     **一次飞到位**，竖→横 是反向，全程只有一段运动；
        //   · p 落到 0/1 时与静止 layout 的 lerpDp(.., 72.dp, pageFrameProgress) 逐像素等价
        //     ⇒ 落定零跳变。
        // ★ 转屏期封面缩放由下方 `orientTransform` 的 `scaleX/Y = s` 统一驱动；
        //   封面与阴影的 clip 角用固定 `targetRadius`，视觉圆角 = `targetRadius × s`，
        //   与盒子缩放同源（同一个 `s`），无需任何旁路快照 / 补偿字段。
        val orientTransform = Modifier.graphicsLayer {
            val p = orientProgressState.value
            val pfPortrait = if (page == MeloXNowPlayingPage.Artwork) 0f else headerProgress
            val pf = pfPortrait * (1f - p)
            // 竖屏端（p=0 侧）：缩略图落点必须与 layout 静止态同源（top = compactFrameTop、边长 72dp、
            // 左边距 32dp ⇒ 中心 x = 32 + 36 = 68dp），否则收敛点会差 32dp = 转屏落定一记横跳。
            // ★ 2026-12-09 与 capX 的 `32.dp` 同步改（见上方 capX 注释）。
            val portraitEdge = lerpDp(portraitGeom.size, 72.dp, pf)
            val portraitCx = lerpDp(maxWidth * 0.5f, 68.dp, pf)
            val portraitCy = lerpDp(maxHeight * portraitGeom.centerYFrac, compactFrameTop + 36.dp, pf)
            val basePx = frozenEdge.toPx().coerceAtLeast(1f)
            val edgePx = (portraitEdge + (landscapeSize - portraitEdge) * p).toPx()
            val flightIntensity = meloXFlightHump(p) * (1f - pageFrameProgress)
            val flightLiftScale = 1f + 0.09f * flightIntensity
            val s = (edgePx / basePx * flightLiftScale).coerceAtLeast(0.0001f)
            // ★ 2026-11-07 修「转屏中途封面圆角跳变」：旧方案把本帧 s 交给 clip 做 1/s 补偿
            //   （`meloXCompensatedCornerShape`）⇒ 依赖普通字段 `orientationScaleHolder.scale` 与
            //   此处 `scaleX/Y = s` 帧间同步，但嵌套 graphicsLayer 合成时序差导致失步、视觉圆角
            //   中途跳变（k20p 实证）。现改为：clip 用固定 `targetRadius`，缩放完全交给下方
            //   `scaleX/Y = s` 统一驱动 ⇒ 视觉圆角 = `targetRadius × s`，角与盒子缩放同源
            //   （同一个 `s`），严格同步、零跳变。封面与阴影共用此机制、共用固定角。
            scaleX = s
            scaleY = s
            val cxPx = (portraitCx + (maxWidth * landscapeCenterXFracOf() - portraitCx) * p).toPx()
            val cyPx = (portraitCy + (maxHeight * landscapeCenterYFracTarget - portraitCy) * p).toPx()
            translationX = cxPx - maxWidth.toPx() * endCenterXFrac
            translationY = cyPx - maxHeight.toPx() * endCenterYFrac - 6.dp.toPx() * flightIntensity
        }

        // ★ 修「歌词页打开时封面先到正中、展开完才跳左上角」：morph 期间封面必须停在**目标页**
        //   的静止位，而不是无条件钉死全屏居中。
        //   · 封面页（Artwork）：静止位 = 全屏居中 ⇒ destPageFrame = 0；
        //   · 歌词 / 队列页（竖屏）：静止位 = 左上角 72dp 缩略图 ⇒ destPageFrame = 1。
        //   morph 期间用 destPageFrame 取代 live pageFrameProgress，封面直接以目标页姿态进场
        //   （mini → 72dp 左上角 一镜到底）；morph 结束瞬间 live pageFrameProgress 已等于该值
        //   （page 打开前已从 playback_last_page 还原、headerProgress 到位），故无边界跳变。
        //   ⚠ 顺带根治早先「打开瞬间封面变小」：封面页打开时若 headerProgress 残留非 0，旧实现
        //   （morph 期间不钉死）会让封面以 72dp 姿态进场；钉死到目标页位即一并消除。
        //   ⚠ 仅在 morph（expansionProgress ∈ (0.01,0.99)）期间生效；收起 / 页间滑动
        //   （exp >= 0.99）仍走 live pageFrameProgress，切页滑动观感不变。
        //   ⚠ 横屏 / 平板双栏：歌词页仍是左列大封面（pageFrameProgress 恒 0，见本函数 997 行），
        //   destPageFrame 必须随之恒 0，否则会引入横屏「先 72dp 再跳全屏」新跳变。
        val destPageFrame = if (page == MeloXNowPlayingPage.Artwork || isLandscape) 0f else 1f
        val effectivePageFrame = if (morphFreeze) destPageFrame else pageFrameProgress
        // ★★ 竖屏沉浸**几何**进度：非封面页（歌词 / 队列）封面要缩成左上角 72dp 缩略图
        //   ⇒ 必须按 `effectivePageFrame` 归零，否则歌词页会顶着一张满宽大封面
        //   （横屏无此问题：那边歌词页仍是左列大封面，`pageFrameProgress` 恒 0）。
        //   页间滑动时它随 headerProgress 连续回落 ⇒ 大封面 ↔ 缩略图是渐变，不是硬切。
        val portraitImmersiveGeomP = portraitImmersiveP * (1f - effectivePageFrame)
        // ★ live 布局（morph / 静止态）：仅当 orientationFrozen==false 才在组合期读
        //   `orientProgressState.value`；纯转屏期间不读 ⇒ 不触发每帧重组。
        val orientProgressVal = if (orientationFrozen) 0f else orientProgressState.value
        val fullArtworkSize = portraitGeom.size + (landscapeSize - portraitGeom.size) * orientProgressVal
        val centerXFrac = 0.5f + (landscapeCenterXFracOf() - 0.5f) * orientProgressVal
        val centerYFrac =
            portraitGeom.centerYFrac + (landscapeCenterYFracTarget - portraitGeom.centerYFrac) * orientProgressVal
        val fullX = (maxWidth * centerXFrac - fullArtworkSize / 2f).coerceAtLeast(0.dp)
        val fullY = (maxHeight * centerYFrac - fullArtworkSize / 2f).coerceAtLeast(0.dp)
        // ★ 静止态几何（cap / 原口径）。沉浸变形以它为**起点**，转屏冻结期仍直接用它。
        val capSize = if (orientationFrozen) frozenEdge else lerpDp(fullArtworkSize, 72.dp, effectivePageFrame)
        // ★ 2026-12-09 修「切页后封面缩略图贴屏幕左边缘」：`effectivePageFrame` 端的落点必须
        //   与歌词页 / 队列页正文（标题行 / 列表）的 `.padding(horizontal = 32.dp)` 对齐。
        //   以前容器有 `padding(horizontal = 24.dp)` 时，x=0 还落在屏幕 24dp 处勉强能看；
        //   竖屏沉浸把该 padding 归零后，x=0 = 贴屏幕左边缘（UI 树实测 bounds x0=0）。
        //   改为 32.dp ⇒ 缩略图左边距与正文 32dp 一致（实测目标 x0≈88px=32dp）。
        // 普通封面静止位：与转屏冻结位 `frozenX` 共用 [clampPlainX]（见上方 cutout 定义处注释）。
        val capX = if (orientationFrozen) frozenX else {
            clampPlainX(lerpDp(fullX, 32.dp, effectivePageFrame), capSize)
        }
        val capY = if (orientationFrozen) frozenY else lerpDp(fullY, compactFrameTop, effectivePageFrame)
        // ★★ 沉浸几何：正方形、高 = 屏高（360dp 屏高 ⇒ 360dp 宽 ⇒ 716 宽屏上占 50.3% = 左半区）、
        //   贴左上（x=0 / y=0，上下贴边）。`immersiveP` 从 0 长到 1 ⇒ 封面**同一张图**平滑长大
        //   并滑到左边缘（无第二张图、无交叉淡入、无双影）。
        val targetSize = lerpDp(
            lerpDp(capSize, maxHeight, immersiveP),
            // ★★ 2026-12-09：容器已经是满屏宽 ⇒ 终点直接取 `maxWidth`（= 屏宽），
            //   节点永远落在约束内 ⇒ 不会再被上层裁掉右侧 24dp。
            maxWidth,
            portraitImmersiveGeomP,
        )
        val immersiveXTarget = if (isLandscape) -20.dp else 0.dp
        // ★★ 竖屏沉浸几何（2026-12-09 v3，用户效果图：网易云「心动」页）：
        //   满宽 1:1、**贴屏顶**、左右贴边。
        //   · 宽 = `maxWidth + 48dp`（内容区扣掉了左右各 24dp 的 horizontal padding），
        //     x = −24dp 反向抵消 ⇒ 左右贴到物理屏幕边。
        //   · y = −顶部安全区高度：内容区已被 `meloXPlayerStatusBarsPadding()` 整体下移了一条
        //     状态栏，反向抵消后封面顶边贴屏幕顶（网易云截图正是如此，状态栏图标压在封面上）。
        //   ⚠ 取数用 `max(statusBars, displayCutout)`：竖屏若开了「沉浸式播放」，状态栏被
        //     `hide()` ⇒ `statusBars` 读数可能是 0（vivo 连 ignoringVisibility 都清零），
        //     但**挖孔区不清**（实测 frame 高 142px）⇒ 用挖孔高兜底，封面仍贴到屏幕顶。
        // ★★ 2026-12-09 修「封面顶部一条硬切」：**Compose 的 insets 通道在本子树里读数是 0**。
        //   实测探针（落定态）：`inset=0.0dp` —— 即 `WindowInsets.statusBars.getTop()` 与
        //   `WindowInsets.displayCutout.getTop()` 都是 0（vivo 在 content 层把这两条通道清零）。
        //   于是 `-statusBarInsetDp` 等于没减 ⇒ 封面顶边停在**内容区顶**（= 状态栏下沿），
        //   与上方状态栏形成一条水平硬线（用户："上面没有过渡，很明显的硬切"）。
        //   ⇒ 改用与 `meloXPlayerStatusBarsPadding()` **完全同一条取数链**（平台 Insets API +
        //     `MeloXPlayerInsetCache` 兜底）：那正是内容区**实际被下移的量**，反向抵消后
        //     封面顶边才真正贴到物理屏幕顶（状态栏图标压在封面上，网易云/AM 口径）。
        val hostView = LocalView.current
        val statusBarInsetDp = with(LocalDensity.current) {
            meloXPlayerAppliedStatusBarTopPx(hostView).toDp()
        }
        val targetX = lerpDp(
            lerpDp(capX, immersiveXTarget, immersiveP),
            // ★★ 2026-12-09：容器左边界已在屏幕边 ⇒ 沉浸终点 x = 0（不再 −24dp 越界）。
            0.dp,
            portraitImmersiveGeomP,
        )
        val targetY = lerpDp(
            lerpDp(capY, 0.dp, immersiveP),
            // ★★ 2026-12-09（用户拍板「下移到状态栏下方 + 加顶部渐隐」，随后又「再下移」）：
            //   内容区已经被 `meloXPlayerStatusBarsPadding()` 下移了一条状态栏
            //   ⇒ 基线取 0（= 内容区顶 = 状态栏下沿），再追加
            //   [MeloXPortraitImmersiveTopDrop] 的额外下移量。
            //   顶部那一条硬边由 `meloXPortraitCoverEdgeFade` 的顶部淡入消掉。
            MeloXPortraitImmersiveTopDrop,
            portraitImmersiveGeomP,
        )
        // ★ 圆角从迷你侧 6dp 连续长到 12dp。封面 sharedElement 带
        //   `renderInOverlayDuringTransition = true` ⇒ 过渡期间由本函数这份副本渲染，
        //   源侧 clip 不参与。
        //
        //   ⚠⚠ 这里**必须直接用 `expansionProgress`，不做任何重映射/系数**
        //     （用户连续报障：23:19「值对了但还是突变」、23:25「手拖下滑圆角是直接变的」）。
        //     踩过的两条弯路，都源于试图"补偿"几何与 master 的时长差：
        //       ① 叠 `smoothStep` 二次缓动 → p 本身已是 S 曲线，中段被压得更急
        //          （每 30ms 增量 1.324 → 1.768dp），适得其反；
        //       ② 乘 `360/300 = 1.2` 对齐几何 → 只对**点击**（经 transitionSpec 缓动）
        //          有效；**手拖**是 `seekTo` 线性跟手、不过缓动，×1.2 立刻被 clamp
        //          ⇒ 拖前 17~40% 行程圆角冻在 12dp 不动、之后突降 = 「直接变」。
        //
        //   ⇒ 根治：已把 `MeloXArtworkBoundsTransform` 的时长从 300ms 改成与 master
        //     相同的 `meloXPlayerTransitionDurationMillis`（见该文件注释），
        //     **几何与圆角同源同速** ⇒ 这里直接用 `p` 即严格同步。
        //     同时点击路径与手拖路径**共用同一个表达式**，切换时零跳变。
        val baseTargetRadius = lerpDp(6.dp, 12.dp, expansionProgress().coerceIn(0f, 1f))
        // ★★ 2026-12-05 沉浸态圆角 = **播放页展开圆角（系统屏幕圆角）**，不是 0。
        //   用户口径：「封面在下拉横屏时，要符合播放页的圆角，而不是一直直角」。
        //   读数与 `PlayerSheetRenderer.expandedCornerRadius` 同源（同一个
        //   `rememberPlayerScreenCornerRadius`），`hostBounds` 只作 remember key ⇒ 传 Zero。
        //   与几何同一进度插值（immersiveP）⇒ 变形途中圆角连续变化，无跳变。
        val screenCornerPx = rememberPlayerScreenCornerRadius(Rect.Zero)
        val screenCornerDp = with(LocalDensity.current) { screenCornerPx.toDp() }
        // Radius and edge fade must use the same geometry as the artwork.
        val portraitRadiusP = portraitImmersiveGeomP
        val targetRadius = lerpDp(
            lerpDp(baseTargetRadius, screenCornerDp, immersiveP),
            // ★ 竖屏沉浸 = 0：满宽贴顶的封面不设圆角（屏幕四角由播放页外层 clip 负责），
            //   网易云截图里封面底边也是直边 —— 它是靠延伸带渐隐，不是靠圆角收口。
            0.dp,
            portraitRadiusP,
        )
        // ★ 转屏期圆角处理：冻结几何期间外层 `orientTransform` 统一缩放盒子，clip 用固定
        //   `targetRadius × artworkBoxScale`，视觉圆角 = `targetRadius × s`（角随盒子同源缩放、零跳变）。
        //   非转屏期同样走 `plainArtworkClip` ⇒ 与旧行为逐像素等价。
        //   ⚠ 本体与阴影层**共用这一个 Shape**：两者在冻结态的 layout 边长都是 `frozenEdge`
        //     （阴影的 `base` == `baseEdge` == `fullArtworkSizeTarget`），同一 Shape 给出的半径一致
        //     ⇒ 不会再出现「本体圆了、方形阴影还露直角黑边」。
        // ★ 关闭方向盒子缩到 `targetSize * artworkBoxScale`、内层不再缩放，可见圆角会被
        //   稀释（旧 = `targetRadius × effectiveScale`）。按 `artworkBoxScale` 同比补偿 clip 半径
        //   ⇒ 屏幕上圆角逐像素不变（打开方向 `artworkBoxScale=1` ⇒ 等同旧）。
        val plainArtworkClip = remember(targetRadius, artworkBoxScale, immersiveP) {
            val r = targetRadius * artworkBoxScale
            // ★★ 2026-12-05（用户：「封面右边不要有圆角」）：沉浸态**右边两个角过渡到直角**。
            //   右边是渐隐区（`meloXImmersiveCoverFade`），圆角会切出一条可见的圆弧边界，
            //   破坏「化进模糊延伸带」的连续感；左边贴屏则保留圆角（跟随播放页/屏幕圆角）。
            //   用 Absolute 版本（topLeft/bottomLeft 不随 RTL 翻转 ⇒ 物理左边恒为贴屏侧）。
            val rEnd = r * (1f - immersiveP)
            AbsoluteRoundedCornerShape(
                topLeft = r,
                bottomLeft = r,
                topRight = rEnd,
                bottomRight = rEnd,
            )
        }
        // ★ 转屏冻结期**不再做 1/s 圆角补偿**（旧 `meloXCompensatedCornerShape`）：
        //   补偿依赖普通字段 `orientationScaleHolder.scale` 与外层 `orientTransform` 的
        //   `scaleX/Y = s` 帧间同步，但嵌套 `graphicsLayer` 的合成时序差导致二者失步 ⇒
        //   视觉圆角在转屏中途跳变（k20p 实证：中段圆角近乎直角、稳定后恢复）。
        //   固定角 + 外层统一缩放后，视觉圆角 = `targetRadius × s`，角与盒子缩放**同源**
        //   （同一个 `s`），严格同步、零跳变；角随封面等比缩放，观感自然（同迷你栏）。
        val artworkClipModifier = Modifier.clip(plainArtworkClip)
        // ⚠ 必须与外壳 / 迷你栏侧用**同一个** `sinkPeakPx`（同一个下沉量），
        //   否则封面那个独立 overlay 会与外壳沉不同的量 ⇒ 封面在栏内错位。
        val artworkSinkPeakPx = with(LocalDensity.current) { MeloXPlayerSinkPeakDp.dp.toPx() }
        // ⚠ 与外壳同一条纪律：方向走 lambda、实例 key 不含方向（手势越阈值不重建）。
        //   ⚠⚠ 判据必须与外壳**逐字同义**（只认 `closingIntent`，不含 `targetState` 兜底，
        //   原因见上方 `isHostExiting` 的 2026-10-06 说明）—— 外壳与封面必须**同时沉 /
        //   同时不沉**，否则封面会在迷你栏内错位。
        val artworkSinkEnabledState = rememberUpdatedState(closingIntent)
        val artworkBoundsTransform = remember(artworkSinkPeakPx) {
            // ⚠ 这是**封面** morph，不是外壳 ⇒ `publishShellGeom` 保持默认 false。
            //   若它发布 bounds，覆盖判据的坐标系自检会每帧失败并 `reset()`
            //   （2026-10-26 实测 351 次翻转的根因就是这里）。
            meloXPlayerSharedBoundsTransform(
                sinkPeakPx = artworkSinkPeakPx,
                // ★ 2026-10-28 22:0x：同 host 外壳侧，用 `targetState == PostExit` 兜底抗首帧竞态
                //   （封面 morph 与外壳共用方向，否则封面会与外壳错拍）。
                sinkEnabled = { artworkSinkEnabledState.value },
            )
        }
        val sharedArtworkModifier = with(sharedTransitionScope) {
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(
                    key = sharedPlayerArtworkKey(state.mediaId),
                ),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = artworkBoundsTransform,
                renderInOverlayDuringTransition = true,
                zIndexInOverlay = 100f,
            )
        }
        // ★★ 天际歌词「一镜到底」源端（2026-10-06 修「双封面」）：横屏歌词页把**持久封面自己**
        //   注册为 `np-skyline-artwork` 源 —— 天际目标层（场景里 132dp）进入/退出时，封面从
        //   左列大封面直接飞入/飞回天际中央。不再需要场景层自绘等位副本（那种副本与持久封面
        //   同帧叠画 = 用户报障的「动画封面盖在一张一模一样的静态封面上」，转屏进横屏歌词同理）。
        //   ⚠ 只在横屏歌词页注册：竖屏时本节点是 72dp 缩略图、队列/封面页没有天际目标，
        //   注册了也只是 inert；且避免在 mini-morph（mini key）之外无谓常驻第二个 key。
        //   ⚠ 本节点的 `graphicsLayer{alpha}` 会被 overlay 飞行副本继承（hidden 瞬时 0 会把
        //   飞行中的封面一起变透明）⇒ alpha 已上移到外层包装 Box（见下方渲染结构）——
        //   祖先 alpha 不作用于 overlay 副本，原地隐藏与实心飞行两者兼得。
        // ⚠ 判据必须与场景侧（天际层可见性 / 内容淡出）**逐字同源** —— 走
        //   [meloXSkylineCanRender]，别写死 `page == Lyrics`：否则平板双栏从封面态
        //   开天际时**没有源**，封面会凭空出现而不是飞过去。
        val skylineSourceModifier = if (isLandscape && meloXSkylineCanRender(page, twoPane)) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    sharedContentState = rememberSharedContentState("np-skyline-artwork"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    // ★ 显式 tween（Apple easing + 设置时长）：默认 boundsTransform 是渐近
                    //   弹簧（~480ms 才稳），与两端 AV 的 360ms 淡入淡出脱拍 ⇒ 飞行拖尾 +
                    //   交接硬切 = 用户报的「没有一镜到底感」。
                    boundsTransform = MeloXSkylineArtworkBoundsTransform,
                    renderInOverlayDuringTransition = true,
                    zIndexInOverlay = 100f,
                    // ★ 圆角插值：`sharedElement` 不插值两端 clip 圆角，12dp（本端全展开态）
                    //   ⇄ 20dp（天际 132dp 端）会在飞行起止瞬切 = 用户报的「圆角速变」。
                    //   OverlayClip 每帧按当前 bounds 宽度反推进度、连续 lerp 圆角。
                    clipInOverlayDuringTransition = meloXSkylineArtworkOverlayClip(
                        sourceRadius = targetRadius,
                        targetRadius = 20.dp,
                        sourceSize = landscapeSize,
                        targetSize = 132.dp,
                    ),
                )
            }
        } else {
            Modifier
        }

        // ★ alpha 必须挂在共享元素节点的**祖先**上（2026-10-06）：overlay 飞行副本只重放
        //   节点自身的绘制——节点自有 `graphicsLayer{alpha=0}` 会把「飞行中的共享元素」
        //   一起变透明（天际 morph 会整段消失）；祖先 alpha 不作用于 overlay 副本 ⇒
        //   「原地隐藏」与「飞行实心」兼得。手势/命中不受 alpha 影响（gesturesEnabled
        //   在调用点已单独门控 skyline）。内层 Box 的 offset/size 仍是共享元素边界，
        //   坐标系与外层 fillMaxSize 同原点 ⇒ 位置不变。

        // ★★★ 封面本体与阴影层**共用**的这一份 transform。
        // 抽出来的唯一理由：阴影层是独立子节点，若本体自己带 layer、阴影不带，
        // 本体一缩/一移/一淡就与阴影脱节 ⇒ 露馅（用户 2026-10-07 报障）。
        // ⚠ 用 `remember` 之外不可缓存 —— 里面读的是每帧变化的 spring 值，必须每帧重算。
        // ★ Fix1：飞行驼峰（flightLiftScale / flightIntensity）已上移到 `orientTransform`
        //   （绘制期，关于中心缩放 + 上抬），由它统一施加到本体与阴影，两者严格同步。
        //   ⚠ 此处绝不可再叠飞行：否则转屏时「内层 flight + 外层 orient」双重缩放，封面会
        //     放大过头 / 上抬错位，与场景层脱节。
        val artworkTransform = Modifier.graphicsLayer {
            val bounce = switchBounce.value
            // 0 → 起点（缩小 + 半透明），1 → 原样；弹簧过冲段 bounce > 1 ⇒ 略微放大。
            val baseBounceScale = MeloXArtworkSwitchBounceScaleFrom +
                (1f - MeloXArtworkSwitchBounceScaleFrom) * bounce
            // ★★ 2026-12-05（用户：「沉浸式封面切换音乐不要弹跳，有合适的过渡动画就行」）：
            //   沉浸态把「缩放回弹」插值到 1（**完全不缩放**），只保留透明度过渡
            //   ⇒ 切歌读作「旧图淡出、新图淡入」，不是「弹一下」。
            // ⚠⚠ 2026-12-09（用户：「全屏封面切歌不要有普通封面的弹跳动画」）：
            //   这里原来用 `immersiveP`（**横屏**专用）⇒ 竖屏沉浸态 `immersiveP == 0`，
            //   切歌照样走普通封面的缩放回弹。必须用 `immersiveBlend`（两方向取 max）。
            val bounceScale = baseBounceScale + (1f - baseBounceScale) * immersiveBlend
                // ★ `effectiveScale` 在关闭方向已搬到盒子「测量尺寸」（见 `artworkBoxScale` 注释），
            //   此处内层只乘 `artworkInnerScale`（关闭=1、打开=effectiveScale）⇒ 视觉缩放恒 =
            //   `effectiveScale × bounce`、与改动前逐像素等价；且不与盒子缩放双重叠加。
            val s = artworkInnerScale * bounceScale
            scaleX = s
            scaleY = s
            // alpha 只在前 40% 行程回到 1：把硬切磨柔，不是淡入淡出。
            val baseAlpha = MeloXArtworkSwitchBounceAlphaFrom +
                (1f - MeloXArtworkSwitchBounceAlphaFrom) *
                (bounce / MeloXArtworkSwitchBounceAlphaSpan).coerceAtMost(1f)
            // 沉浸态：从**全透明**线性淡入（配合外层 tween，无过冲）⇒ 干净的交叉淡入。
            val immersiveAlpha = bounce.coerceIn(0f, 1f)
            alpha = baseAlpha + (immersiveAlpha - baseAlpha) * immersiveBlend
            translationX = artworkDrag.value
            translationY = 0f
        }

        // 🔴 2026-11-27（一镜到底）：`LocalPlayerSheet` 只能在**组合期**读取
        //   （`graphicsLayer` / `drawWithContent` 的 lambda 不是 @Composable）。
        //   与迷你栏 `MeiloxMiniPlayer.kt:582` 同款：composable 里取一次，绘制期只用它。
        val sheetLayers = LocalPlayerSheet.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // 🔴 2026-11-27（一镜到底）：`sharesArtwork == true` 时，**整个封面组**
                    //   （`meloXArtworkShadowLayer` 阴影层 + `Artwork` 本体）都必须让位。
                    //
                    //   为什么必须在这一层拦：`Modifier.playerArtwork` 的 `drawWithContent`
                    //   只能管住它**自己所在节点**（`Artwork` 外层 Box）的绘制，
                    //   而阴影层 `meloXArtworkShadowLayer` 是它的**兄弟节点**，不在管辖内。
                    //   真机实测（诊断日志 `shares=true` 且所有几何门控全通过）：
                    //   中间帧同时出现「大而模糊的方块（阴影层+本体）」与
                    //   「小而清晰的方块（overlay 插值绘制）」⇒ 两层封面叠加 = 双影。
                    //   ⇒ 共享封面期间整组 alpha=0，由 overlay 独占绘制唯一一张。
                    //
                    //   ⚠ 不能用 `alpha=0` 的方式「不画」几何：`playerArtwork` 的
                    //   `onGloballyPositioned` 仍会执行，`fullArtworkCoordinates` 照常上报，
                    //   overlay 的目标端几何不受影响（这正是本方案能成立的前提）。
                    val sharing = sheetLayers?.sharesArtwork == true
                    // ★★ 2026-12-05 沉浸 v2：不再隐藏 cap 卡片 —— 它**本体就是**沉浸封面
                    //   （几何由上方 `immersiveP` 插值驱动到左半区正方形），无需第二张图。
                    //
                    // ★★ 2026-12-09（二次逆向修正）：竖屏全屏封面**保持小封面可见**。
                    //   网易云「全屏背景」的真实结构是「**模糊**封面背景 + 清晰封面本体」
                    //   （`PlayerCustomBackgroundView` 先 `IImage.blur(bitmap, 50|100)` 再铺满，
                    //   清晰封面永远叠在上面）⇒ 不存在双封面问题，也不该淡出。
                    //   （第一版按播客页口径加过 0.55→0.98 淡出，已回滚。）
                    alpha = when {
                        sharing -> 0f
                        hidden || transitionAnimationEligible -> 0f
                        else -> 1f
                    }
                },
        ) {
            // ★★ 2026-10-24（用户报障：从迷你栏打开播放页时，封面外圈套着一大块模糊影，
            //   只在封面页出现、只在开页动画途中，落定后正常）。
            //   根因：下面 `meloXArtworkShadowLayer` 的 `edge`（决定 blur 半径与外扩 pad 的
            //   几何基准）传的是 **`targetSize`**，而开页 morph 期封面本体被 sharedBounds
            //   **`RemeasureToBounds` 重新测量成了小尺寸** ⇒ 本体小、阴影的外扩量/模糊半径
            //   仍是满尺寸 ⇒ 小封面外圈套一大块模糊影（真机录像：模糊块比封面大一圈、上溢
            //   到页面顶部圆角处）。
            //   ⇒ morph 期把**实测布局边长**喂给 `edge`：阴影层的冻结机制（`baseEdge` +
            //     `graphicsLayer{scale}`）会按 `edge/baseEdge` 等比缩放，几何随之对齐，
            //     且**不重栅格**。静止态实测边长 == `targetSize` ⇒ 逐像素等价；
            //     转屏仍走 `frozenEdge`（那条口径不变）。
        // ★ 关闭方向把封面「测量尺寸」钉到视觉尺寸（见上方 `artworkBoxScale` 注释）：
        //   盒子尺寸 × 居中补偿偏移 = 旧 `targetSize` 的**中心**，内层只留 bounce ⇒ 测量矩形
        //   = 视觉小封面，morph 源不再瞬间弹回满尺寸。打开方向 `artworkBoxScale=1` ⇒
        //   偏移为 0、尺寸 = `targetSize`，等同旧行为。
        val artworkBoxSize = targetSize * artworkBoxScale
        val artworkBoxOffset = (targetSize - artworkBoxSize) / 2f
        // ★★★ 2026-12-11 十九修（用户口径：「渐隐带不要动，给一种冻结感」）：
        //   冻结带（`PlayerSheetRenderer.immersiveFrozen`：沉浸封面已放大过 + 下拉幅度 ≤10% +
        //   本次推进还没确定收起）内，**渐隐强度钉 1**，不跟着 `portraitImmersiveGeomP` 衰减。
        //
        //   真凶链：下拉 2% 时 renderer 把封面交还 overlay（十七修一镜到底，保持）⇒
        //   宿主的封面 `alpha=0` ⇒ 屏幕上是 overlay 那张**没有挂 `meloXPortraitCoverEdgeFade`
        //   的冻结副本** ⇒ 用户一下拉就看到「上下渐隐带整条消失」（实测截图确认）。
        //   ⇒ 十九修让 renderer 在冻结带内**继续持有封面**（宿主自绘 ⇒ 渐隐带在），
        //     并且强度不跟几何走 ⇒ 观感是「边缘化进背景的那层带子冻住了，只有整页在跟手下移」。
        //
        //   ⚠ 只读 renderer 的派生位，⛔ 不要在这里回写（跨模块回写会有 1 帧错位）。
        //   ⚠ `LocalPlayerSheet.current` 必须在**组合期**读（与 `sheetLayers` 同理）。
        //   ⚠ 必须再叠一层几何门控（`geom > 0.03`）：切到歌词/队列页时 `effectivePageFrame`
        //     把 geom 压到 0，封面退成 72dp 缩略图 —— 那种节点上钉「强度 1 + 必挂」会把
        //     缩略图四边吃掉。冻结只对**封面页的满宽封面**有意义。
        val portraitFrozen = LocalPlayerSheet.current?.immersiveFrozen == true &&
            portraitImmersiveGeomP > 0.03f
        // ★★ 2026-12-09：上下渐隐的**强度**（只在过渡末段 0.88→1 长出来）。
        //   `CompositingStrategy.Offscreen` + DstIn 是一次全尺寸离屏合成，全程挂着太贵。
        val portraitEdgeFade =
            if (portraitFrozen) 1f else smoothStep(portraitImmersiveGeomP, 0.88f, 1f)
        // ★★ 2026-12-09 二次修正（用户：「卡一下」）：**挂载时机 ≠ 强度曲线**。
        //   层是「挂上 / 摘掉」时创建、销毁 RenderNode 的 —— 如果等到 0.88 才挂，
        //   那一刻正好落在放大动画的**速度峰值附近**（700ms 曲线在 300ms 处已 79%），
        //   一次全尺寸离屏合成的创建 = 掉一帧，而速度峰值处的掉帧最刺眼。
        //   ⇒ 挂载阈值提前到 0.03（≈ 前 100ms，位移 < 3% 的"呼吸段"）：层在几乎静止时
        //     建好，之后全程存在 ⇒ 动画主体段没有任何创建/销毁。
        //   `MOUNT_EPS` 让强度在 0~0.88 期间保持一个极小值（顶部 0.1%、底部 99.9% 的位置
        //   才开始淡）—— 像素上和"完全不淡"没有区别，但能让 `meloXPortraitCoverEdgeFade`
        //   内部的早退判据成立、层真正挂上去。
        // ★ 十九修：冻结带内**必挂**（否则强度被钉成 1、层却因为几何衰减被摘掉 = 渐隐带闪断）。
        val portraitEdgeFadeMounted = portraitFrozen || portraitImmersiveGeomP > 0.03f
        Box(
            modifier = Modifier
                .offset(x = targetX + artworkBoxOffset, y = targetY + artworkBoxOffset)
                // ★★ 2026-12-09（用户：「封面靠左，没有水平铺满」）—— 修法演进，别退回旧路：
                //   ① 一版试过 `requiredSize` 越界绘制（当时容器有 `padding(horizontal=24dp)`）：
                //      布局报 1440px（360dp）正确，但屏幕扫描封面右边界只到 336dp
                //      ⇒ **越过内容区的部分被上层裁掉**，`requiredSize` 不可靠。
                //   ② 现方案（正解）：**容器水平 padding 竖屏已归零**
                //      （`BoxWithConstraints` 顶部 `if (isLandscape) 20.dp else 0.dp`），
                //      24dp 视觉边距下放给内容（`portraitSize = maxWidth - 48.dp`）。
                //      ⇒ 沉浸终点 `targetSize = maxWidth`、`targetX = 0`，
                //        节点**永远落在父约束内** ⇒ 既不被夹、也不被裁。
                //   ⚠ 所以这里用 `size` 是对的；改回 `requiredSize` 只会带回 ① 的问题。
                .size(artworkBoxSize)
                .then(skylineSourceModifier)
                .then(sharedArtworkModifier)
                // ★ Fix1：转屏冻结几何时挂 `orientTransform`（在 sharedArtworkModifier **之后**、
                //   内层），由它做逐帧缩放/位移；sharedElement 边界保持冻结尺寸，morph 期
                //   orientationFrozen=false 不挂 ⇒ 飞行/缩放与场景层严格同步、不脱节。
                .then(if (orientationFrozen) orientTransform else Modifier)
                .then(artworkGestureModifier)
                // ★★ 沉浸态右缘渐隐（用户口径：「AM 是渐变延伸」）：宽度 42% 之后开始淡出、
                //   到右边界完全透明 ⇒ 封面颜色平滑延伸进右半区的流光，没有可见分隔线。
                //   强度 = immersiveP（随形变动画一起浮现，不是落定瞬间贴上一张蒙版）。
                //   `progress≈0` 时整条 modifier 不挂 ⇒ 非沉浸方向零开销、逐像素等价。
                .then(
                    if (immersiveP > 0.001f) {
                        Modifier.meloXImmersiveCoverFade(immersiveP) {
                            1f - (sheetLayers?.videoFrame?.reveal?.invoke() ?: 0f)
                        }
                    } else {
                        Modifier
                    },
                )
                // ★★ 2026-12-09 竖屏沉浸 v5（对齐 ArchiveTune 的 stageFadeMask）：
                //   封面本体**自己在底部化开**（最后 ~74dp 淡到 0），下面由镜像延伸带接上来。
                //   不加这一层，封面底边始终是一条硬边 —— 用户说的「没有那种感觉」。
                .then(
                    // ★★ 2026-12-09（用户：「过渡有点卡顿不丝滑」+ 随后「卡一下」）：
                    //   · 强度只在末段（0.88→1）长出来 ⇒ 主体段零 DstIn 绘制成本；
                    //   · 但**层本身**在 0.03 就挂上（见 `portraitEdgeFadeMounted` 注释）
                    //     ⇒ 不会在速度峰值处新建离屏合成掉帧。
                    if (portraitEdgeFadeMounted) {
                        Modifier.meloXPortraitCoverEdgeFade(maxOf(portraitEdgeFade, 0.01f))
                    } else {
                        Modifier
                    }
                ),
            ) {
                // 开合 morph / 下拉手势期把装饰性模糊副本按**进度**淡入淡出（见下方 `strength` 注释）。
                // ★ 2026-10-24 第二版：不再用 `animateFloatAsState`（时间动画），改成**纯进度函数**
                //   在绘制期读（`strengthScale` provider）。原因：时间动画与手指脱钩 ——
                //   下滑跟手时页体立刻缩、模糊影却要等 260ms 才退；松手回弹时同理，
                //   用户报「下滑再松手时，模糊消失和出现也很突兀难看」。
                //   改成 p 的函数后：手到哪模糊就到哪（跟手），且**零重组**。
                //★★★ 阴影与本体**必须共用同一份 transform**（2026-10-07 修「封面下面放缩略图，
                //   一旦封面变小或移动就会露馅」）。
                //   踩过的坑：阴影层原本是**独立子节点**，而本体的
                //   `liftScale`（effectiveScale × flightLiftScale × bounceScale）、切歌 alpha、
                //   `translationX/Y` 全挂在 `Artwork` **内部**的 graphicsLayer 上
                //   ⇒ 切歌回弹 / 转屏主角飞行 / 拖拽时本体动、阴影不动 ⇒ 直接露馅。
                //✅ 正解：抽一份 `artworkTransform`，本体与阴影层**都挂它**。
                //   · 两者尺寸/中心一致（同为 fillMaxSize / matchParentSize）
                //     ⇒ 同一个 layer 变换对二者产生完全相同的位移与缩放。
                //   · `alpha` 也在这份里 ⇒ 切歌淡入时阴影同步淡入，不会残留。
                //   · overlay 飞行副本会重放整个 sharedElement 子树，阴影层与本体一起被重放
                //     ⇒ 相对关系不变、不会重复或错位。
                // ⚠ 阴影层**不再自带 lift**：本体抬起时阴影必须跟着抬，
                //   「阴影留在原地」这种拟物偏移在跟随架构下就是错的（那正是露馅的来源）。
                meloXArtworkShadowLayer(
                    url = state.artworkUrl,
                    // ★ 2026-10-25：副层**自加载**（与本体同一 `model`，Coil 缓存命中、各自
                    //   持有有效引用）。⚠ 不要传本体抽出的位图 —— 池化位图长期持有会被回收，
                    //   画出来是黑的（详见函数形参注释）。
                    model = fullArtworkModel,
                    // 稳态 = 1；切页 / 转屏途中按 pageFrameProgress 淡出；
                    // 「播放中」比「暂停」略强，与 AM 的呼吸感一致。
                    //
                    // ★★ 2026-10-24 修「歌词/队列页封面缩到左上角 72dp 后，四角有明显阴影」：
                    //   真机截图复现：缩略图四周一圈暗晕、四角最重（就是本阴影副本）。
                    //   旧系数 `(1 - pageFrameProgress * 0.8f)` 在缩略图态还剩 0.2 强度，而 halo 的
                    //   blur / pad 按 2.5% / 1.6× 随边长**等比**缩小 ⇒ 相对观感与全尺寸封面一样重，
                    //   在深色播放页背景上读作「四角一圈黑影」。AM 口径：这份同色模糊副本是
                    //   **大封面**的立体感；header 行的 72dp 缩略图是平的（ShadowImageView 的
                    //   blurredImageView 只属于大图场景）。
                    //   ⇒ 改为 smoothstep 淡出：pageFrame ≥ 0.95（缩略图落定）强度归零，
                    //     封面缩小过程里平滑消退（非突变）；封面页（pageFrame = 0）淡出系数 = 1
                    //     ⇒ 与旧值逐像素等价；横屏 pageFrameProgress 恒 0 ⇒ 不受影响。
                    // ★★ 2026-10-24（用户报障：从迷你栏**打开**播放页时，小封面外圈铺着
                    //   一大块放大模糊的封面，上溢到页面顶部；只在封面页、只在开页动画途中、
                    //   落定后正常）。
                    //   试过让 `edge` 跟随实测边长（见下方 `edge` 参数），**实测无效**：
                    //   这一层的渲染矩形由自己的 `edge + 2*pad` 决定，而 morph 期封面本体
                    //   是被 sharedBounds 缩放/重测的 —— 两套几何不同源，改 `edge` 拿不到
                    //   那个"当前可见尺寸"。
                    //   ⇒ 改为**在开合 morph 期间淡出这份装饰性副本**（它只是大封面的
                    //     立体感 / AM 的 blurredImageView），落定后再淡回来。
                    //   ⚠⚠ 第一版写成 `if (morphFreeze) 0f` 硬切，用户当场否掉：
                    //     「出现模糊有点突兀，不够优雅」—— 落定那一帧模糊影凭空冒出。
                    //     ⇒ 必须**缓入**：`animateFloatAsState` + 260ms FastOutSlowIn 过渡，
                    //       morph 结束时模糊是从 0 慢慢长回满强度的，读作封面逐渐有了立体感。
                    //   ⚠ 判据仍是**离散** `morphFreeze`（p∈(0.01,0.99)，全程只翻两次）；
                    //     只有动画自身的 260ms 过渡会重组这一小棵子树（开/合各一次），
                    //     不在组合期读逐帧动画值。静止态系数恒 1 ⇒ 与改前逐像素一致。
                    // ★ 上游口径：模糊影强度 = `fullScreenScaleBlend`（≈ expansionProgress 在
                    //   0.30→0.88 的 smoothStep）×（1 − 封面页占比 × 0.8）× 播放/暂停强度。
                    //   `fullScreenScaleBlend` 由本体共用 ⇒ 模糊层与封面**严格同步**缩放/淡入，
                    //   全程跟随 sharedElement 飞行（不冻结、不额外淡出），即上游打开动画
                    //   「同色模糊副本跟手放大」的观感。
                    strength = fullScreenScaleBlend *
                        (1f - pageFrameProgress * 0.8f) *
                        artworkShadowStrength *
                        // 沉浸态贴边封面不留外圈模糊影（会读作「暗边」）。
                        // ★★ 2026-12-09（用户：「过渡有点卡顿不丝滑」）：**必须在过渡早期就归零**。
                        //   这层的 blur 半径按 `edge = targetSize` 算，而 targetSize 在沉浸过渡里
                        //   **每帧都在变** ⇒ 每帧重建一次全尺寸 RenderEffect（360dp 图的高斯），
                        //   是这段动画最贵的一笔。改成 `smoothStep(immersiveBlend, 0, 0.12)`：
                        //   p 超过 0.12 强度恒 0 ⇒ 动画主体段（0.12→1）零高斯成本；
                        //   0→0.12 的淡出仍是连续的，不会「啪」一下消失。
                        (1f - smoothStep(immersiveBlend, 0f, 0.12f)),
                    // ★ 开合 morph 期间提前组合 ⇒ 图像 / 亮度在窗口打开前就绪，消除「进入动画时模糊闪烁」。
                    preload = morphFreeze,
                    transform = artworkTransform,
                    // ★ Fix1：转屏冻结时阴影几何也钉死在 `frozenEdge`（== fullArtworkSizeTarget），
                    //   由外层 orientTransform 统一缩放；仅 morph 期（orientationFrozen=false）
                    //   走 live `targetSize` 跟踪 72dp↔全屏。
                    // ★ 2026-10-24：morph 期用**实测边长**，否则阴影会比本体大一圈（见上方
                    //   `liveArtworkEdgePx` 注释）。静止态实测边长 == `targetSize` ⇒ 等价。
                    // ★ 2026-10-25（修「进入动画时封面旁模糊闪烁」）：`edge` 原先只在
                    //   `morphFreeze`（p∈(0.01,0.99)）期间用实测边长、p 一过 0.99 就切回
                    //   `targetSize`。而这个「切源」的帧恰好落在 `strengthScale` 刚升满
                    //   （p=0.99 ⇒ 模糊影满强度）那一帧 —— 只要此刻实测边长与 `targetSize`
                    //   还差一点点，满强度的模糊影就会瞬间缩/张一下，肉眼就是「闪烁」。
                    //   ⇒ 只要量到过实测边长就一直用它（静止态实测边长 == `targetSize`，
                    //     逐像素等价），彻底消除这个切源动作。
                    // ★ 上游口径：模糊层几何基准恒为封面静止边长。
                    //   视觉缩放/位移全部走 `artworkTransform`（与本体同一份），
                    //   严格跟随 sharedElement 飞行 morph；不再用实测布局边长
                    //   （会让 morph 期模糊层比封面大很多 —— 用户复报）。
                    // ★ 关闭方向盒子已缩到 `targetSize * artworkBoxScale`，阴影几何须同缩
                    //   否则模糊层会比封面大一圈（关闭瞬间露出大光晕）。打开方向
                    //   `artworkBoxScale=1` ⇒ 等同旧 `targetSize`。
                    // ★★ 2026-12-09（用户：「过渡有点卡顿不丝滑」）：`edge` 决定模糊层的
                    //   布局边长（`edge + 2*pad`）与 RenderEffect 尺寸 —— 它原来跟着
                    //   `targetSize` 每帧变 ⇒ 过渡期间**每帧重建一次全尺寸高斯**。
                    //   阴影在沉浸过渡里本来就淡到 0（见下方 strength 的 smoothStep 0→0.12），
                    //   ⇒ 一旦进入沉浸就用**非沉浸边长**（`capSize`）钉住，模糊层尺寸不再抖动。
                    //   p 很小的时候二者只差几个 dp、且强度正在快速归零，观感无差。
                    edge = (
                        if (orientationFrozen) {
                            frozenEdge
                        } else if (immersiveBlend > 0.001f) {
                            capSize
                        } else {
                            targetSize
                        }
                        ) * artworkBoxScale,
                    // ★ 冻结基准 = **目标方向的静止封面边长**（不随动画每帧变，只在转屏翻向时
                    //   变一次）。静止态 `targetSize == 它` ⇒ s = 1 ⇒ 逐像素等价。
                    baseEdge = fullArtworkSizeTarget,
                    // ★ 冻结判据（2026-10-22 修正）：
                    //   旧 `effectivePageFrame < 0.5f` 只在**封面页**冻结，歌词/队列页
                    //   （pageFrameProgress=1）转屏时 `freezeEligible=false` ⇒ 阴影每帧重栅格 +
                    //   重建 RenderEffect ≈ +1ms/帧 —— 正是「转屏封面移动卡顿」残余来源之一。
                    //   ✅ 新判据：页面处于**稳定态**（不在 morph 中）即冻结（任意方向、任意页，
                    //   含歌词页稳定态与 72dp 缩略图态——缩略图态几何补偿后逐像素等价，见函数体），
                    //   仅「歌词/队列页 morph（72dp↔全屏）」期间放开跟踪（那一段封面尺寸真在变）。
                    //   封面页 morph 仍走旧逻辑冻结（effectivePageFrame<0.5），避免 sharedElement
                    //   飞行与阴影脱节。净效果：转屏全程（无论停在哪一页）阴影恒定，不再逐帧重栅格。
                    freezeEligible = !morphFreeze || effectivePageFrame < 0.5f,
                    cornerRadius = targetRadius,
                    // ★ 阴影圆角不再做 1/s 补偿（同封面）：固定 `targetRadius`，由外层统一缩放，
                    //   视觉角 = `targetRadius × s`，与封面严格同源、零跳变；直角黑边问题已由
                    //   2026-11-06 回退补偿缩放壳解决，与此无关。
                )
                Artwork(
                    url = state.artworkUrl,
                    model = fullArtworkModel,
                    shareDetail = true,
                    videoLayer = {
                        val mvEnabled = MeloXSettingsRuntime.bilibiliMvEnabled
                        val fullscreen = portraitImmersiveGate || immersiveTarget
                        LaunchedEffect(mvEnabled, fullscreen) {
                            android.util.Log.i("MeloXMv", "enabled=$mvEnabled fullscreen=$fullscreen")
                        }
                        if (mvEnabled && fullscreen) {
                            val open by remember(sheetLayers) {
                                androidx.compose.runtime.derivedStateOf { sheetLayers?.state?.isExpanded == true }
                            }
                            BilibiliVideoCover(state, open && !hidden && !closingIntent && !state.isInTransition,
                                page == MeloXNowPlayingPage.Artwork, pageOpenness = { 1f - effectivePageFrame })
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .then(artworkTransform)
                        // 🆕 2026-11-27（用户：「接线迷你栏的封面到播放页的封面一镜到底，
                        //   具体实现参考 meilox」）：
                        //   meilox 的一镜到底**不是** Compose `sharedElement`，而是
                        //   `PlayerSheetArtworkOverlay`（renderer 里逐帧插值绘制一张封面）
                        //   + 两端各自挂 `Modifier.playerArtwork(...)`：
                        //     · 本端上报 `fullArtworkCoordinates/Bounds/LayoutSize`（转场目标几何）；
                        //     · `sharesArtwork == true` 时**两端都不画自己的封面**（本修饰符末尾
                        //       的 drawWithContent 负责），改由 overlay 画那一张 ⇒ 真正的一镜到底。
                        //   ⚠ 位置放在 `artworkTransform`（缩放/位移/阴影）**之后**、
                        //     `artworkClipModifier` **之前**：这样上报的几何是变换后的视觉矩形，
                        //     与迷你栏侧 `miniArtworkBounds`（也是视觉矩形）同空间。
                        .then(
                            Modifier.playerArtwork(
                                cornerRadius = { targetRadius },
                                // ★★ 2026-12-05 沉浸态**禁用共享封面**（`sharesArtwork=false`）。
                                //   用户口径：「下拉时，保留渐隐效果，现在一拉渐隐效果就没有了」。
                                //   根因：`sharesArtwork = isTransitioning && ...` ⇒ 下拉收起一开始，
                                //   本组 alpha=0、封面改由 `PlayerSheetArtworkOverlay` 插值绘制，
                                //   而 overlay 不经过本文件的 `meloXImmersiveCoverFade` ⇒ 渐隐消失。
                                //   ⇒ 沉浸态（`immersiveTarget`，离散判据，不随下拉每帧翻转）禁止共享，
                                //   封面始终由本组自绘 ⇒ 渐隐在开合全程保留。
                                //   ⚠ 横屏沉浸时播放页全屏覆盖迷你栏 ⇒ 两端不双画，无重影。
                                shared = !immersiveTarget,
                                portraitFade = portraitEdgeFade,
                                shadowElevation = { 16.dp * artworkShadowStrength },
                                // ⛔⛔ 2026-11-27（用户：「目标封面大小不对，暂停时打开的封面
                                //   比真实封面要小，等动画完成会发生跳变」）：
                                //   **绝对不能传 `playbackScale`。**
                                //
                                //   原因：`playerArtworkTargetGeometry` 在有 `playbackScale` 时会把
                                //   目标矩形重算成 `layoutSize × playbackScale`（`PlayerSheetMotion.kt:285`），
                                //   它假设「布局尺寸是满尺寸、0.74 只在 graphicsLayer 上」——
                                //   那是 **meilox** 的结构。本 fork 早已把暂停缩小搬到**盒子测量尺寸**
                                //   （见 L1539-1557 `artworkBoxScale` / `artworkInnerScale` 的分工），
                                //   于是会**双缩**：
                                //     · 暂停态打开：`artworkScaleHold` 锁存要到展开 0.999 才清，
                                //       整段打开动画 `box = 0.74×target`、`layoutSize` 就是 0.74×target，
                                //       再乘 0.74 ⇒ 目标只剩 **0.55×target**，明显比真封面小；
                                //       动画完成瞬间锁存清除、盒子回到满尺寸 ⇒ 真封面变大 ⇒ **跳变**。
                                //     · 收起方向：盒子同样带 0.74 ⇒ 同样偏小。
                                //   ⇒ 不传时走 `measuredGeometry()`，直接采用
                                //     `fullArtworkCoordinates.visualBounds()`（**真实视觉矩形**）
                                //     + 节点尺寸，两个方向都与真封面逐像素一致，天然零跳变。
                                //   ⚠ 圆角/阴影仍正确：`targetArtworkLayoutSize` 同步跟随节点尺寸，
                                //     overlay 内 `target.width / logicalTargetWidth` 与
                                //     `visualScaleX` 互相抵消（已按两条分支手算核对）。
                                // meilox `AppleMusicPlayer.kt:829` 传它是因为那边缩放留在 graphicsLayer；
                                // fork 结构不同 ⇒ 不能照抄这个参数。
                                // backgroundColor 见下：meilox 口径，防止 painter 为空时漏透明洞。
                                backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        )
                        .then(artworkClipModifier),
                )
            }
        }

        // Transition overlay: dual cover slide animation
        if (state.isInTransition && transitionAnimationEligible) {
            TransitionOverlay(
                state = state,
                // ★ 竖屏沉浸态：封面本体已经是满宽 1:1 ⇒ 切歌「分屏交叉淡化」的几何必须同宽，
                //   否则那一瞬会看到一张 345dp 的小封面与本体的 393dp 错位。
                fullArtworkSize = if (portraitImmersiveGeomP > 0.001f) targetSize else fullArtworkSize,
                targetX = targetX,
                targetY = targetY,
                targetRadius = targetRadius,
            )
        }
    }
}

internal fun fullArtworkRequestSizePx(fullArtworkSizeDp: Float, density: Float): Int =
    (fullArtworkSizeDp * density).roundToInt().coerceAtLeast(1)

/**
 * 竖屏封面几何的**非 state 快照**（写它不触发重组，避免弹簧每帧重组导致的抖动）。
 * 仅存竖屏时才更新；横屏期间保留上一份竖屏值，作为转屏动画的"出发点"。
 */
/**
 * 竖屏**封面**的上移量（歌名栏不动，只抬封面）。
 *
 * 调参历史（真机量测，播放态）：
 * - `0.dp`  ⇒ 封面顶 ≈139dp（几乎贴住歌名栏）→ 用户「封面太靠下」
 * - `60.dp` ⇒ 封面顶 ≈79dp（离 grabber 仅 38dp）→ 用户「封面太靠上」
 * - `30.dp` ⇒ 封面顶 ≈109dp（上方 68dp / 与歌名间隙 ~36dp）—— 取中间值
 *
 * ⚠ 只作用于 `SharedArtworkDestination` 的 portraitY：**歌名栏保持原位**（用户明确要求歌名栏
 * 不跟着上移），所以 `ArtworkDetailsWithoutArtwork` 里**不能**再加等高的 Spacer。
 */
internal val MeloXPortraitArtworkRaise = 36.dp

/**
 * 竖屏沉浸封面在「状态栏下沿」基线之上的**额外下移量**。
 *
 * 基线 = 内容区顶（`meloXPlayerStatusBarsPadding()` 之后 = 状态栏下沿）。
 * 调参记录（真机）：
 * - `0.dp`  ⇒ 封面顶边紧贴状态栏下沿 → 用户「沉浸封面下移」
 * - `32.dp` ⇒ 状态栏下方留一条背景呼吸带，封面视觉重心下移（当前取值）
 * ⚠ 顶部由 `meloXPortraitCoverEdgeFade` 的 12% 渐入接住，不会出现硬边。
 */
internal val MeloXPortraitImmersiveTopDrop = 32.dp

/**
 * 竖屏「普通封面 → 全屏沉浸封面」放大动画的缓动曲线（700ms）。
 *
 * ## 为什么不能用 `FastOutSlowInEasing`
 * 它 = `cubic-bezier(0.4, 0, 0.2, 1)`，**起步斜率 = 0.4/0.2 = 2.0** ⇒ 第一帧就是全速。
 * 这条曲线的前提是"前面没有别的运动"；而这里的放大是**接在开页转场后面**的，
 * 前面那段（临界阻尼弹簧）末段几乎静止 ⇒ 「静止 + 突然全速」= 用户说的
 * 「卡一下，然后马上执行放大动画，一点都不优雅」。
 *
 * ## 这条曲线的四个控制点各管什么
 * `cubic-bezier(0.62, 0.02, 0.18, 1)`
 * - `x1 = 0.62`（时间轴前段拉长）⇒ 前 150ms 只走 3~11%：读作"落定后的自然呼吸"，
 *   而不是"憋着不动"。这是取代「死时间」的关键 —— 它在**动**，只是慢。
 * - `y1 = 0.02`（**非 0** 的初速，斜率 = 0.02/0.62 ≈ 0.032）⇒ 绝不出现"完全静止"的
 *   那几帧；若取 y1 = 0 会得到标准 ease-in（起步斜率为 0），又回到"憋一下"。
 * - `x2 = 0.18 / y2 = 1`（末段短而平）⇒ 收口利落，不会拖一条长尾。
 * - `y2 = 1` 保证**单调不过冲** ⇒ 与"切歌不许弹跳"的口径一致，也不会让
 *   上下渐隐的强度（`smoothStep(geomP, 0.88, 1)`）抖动。
 *
 * ## 实测节奏（700ms × 该曲线）
 * | 时间 | 进度 |
 * |---|---|
 * | 70ms | ~2% |
 * | 150ms | ~11% |
 * | 240ms | ~40% |
 * | 300ms | ~79% |
 * | 440ms | ~97% |
 * | 700ms | 100% |
 */
internal val MeloXPortraitImmersiveEasing = CubicBezierEasing(0.62f, 0.02f, 0.18f, 1f)

/**
 * ★ 封面立体感 = **封面图自身的模糊副本**（Apple Music 口径），不是黑色暗影。
 *
 * ## 原版是什么样（2026-10-07 从 git HEAD 抽出来核对过）
 * 原版只有**一层**平台 elevation shadow：
 * `.shadow(elevation = shadowElevation * fullScreenScaleBlend * (1 - pageFrameProgress*0.55) + flightLiftShadow,
 *   shape = RoundedCornerShape(targetRadius), clip = false,
 *   ambientColor = Black 0.28, spotColor = Black 0.28)`，
 * 其中 `shadowElevation = animateDpAsState(if (isPlaying) 26.dp else 14.dp, spring ζ=0.92 k=320)`。
 * ⛔ 别再叠这层：它是纯黑投影，和下面的同色副本是两种不同的影，叠起来必然发脏。
 * 它的 spring 呼吸动画保留下来，改成驱动副本的 alpha（见`artworkShadowStrength`）。
 *
 * ## ★★ 架构铁律：阴影与本体必须共用同一份 transform
 * 阴影层是本体的**兄弟子节点**。若本体自己带 `graphicsLayer`（缩放/位移/alpha）而阴影不带，
 * 那么切歌回弹、转屏「主角飞行」、横向拖拽时**本体动、阴影不动**⇒ 直接露馅
 * （用户报障：「封面下面放缩略图，一旦封面变小或移动就会露馅」）。
 * ✅ 正解：调用点抽一份 `artworkTransform`（含 `liftScale`、切歌 alpha、`translationX/Y`），
 *   本体与阴影层**都**挂它；阴影层内部只保留自己的 alpha / 压暗 colorFilter。
 * ⛔ 因此阴影层**不允许**再有任何独立位移——包括原版的 `flightLiftShadow`（已删）。
 *   「本体抬起时阴影相对下沉」这类拟物偏移，在跟随架构下就是露馅本身。
 *
 * ## 证据（社区两个独立复刻，口径完全一致）
 * - `olddonkey/ShadowImageView`（README 自述 "A apple music cover picture shadow style
 *   image library"）：模糊的是 **`blurImageLayer.contents = image.cgImage`（同一张封面）**，
 *   `blurRadius` 默认 **3**（注释明确「2 or 3 for most cases」，**不要调大**），
 *   `blurredImageView.alpha = shadowAlpha`，`sendSubview(toBack:)` 垫在本体下面。
 * - `PierrePerrin/ShadowView`（PPMusicImageShadow，"imitates in real time the shadow
 *   blurred effect of iOS Music App"）：同一思路。
 *
 * ⇒ AM 的观感来自「一层和封面**同色**、很轻的高斯模糊副本」，**不是**一圈黑色。
 *
 * ## 源码真实 pipeline（照 ShadowImageView.swift，不用猜）
 * 1. `containerLayer.frame = realImageSize * 1.4`（透明容器，比图大 40%）；
 * 2. `blurImageLayer.frame = (0.2·w, 0.2·h, realImageSize)` —— **图在容器里居中、
 *    尺寸等于原图大小**，按 `imageCornerRaidus` 裁圆角；
 * 3. `containerImage.resized(withPercentage: 0.2)` —— **整张容器缩到 20%**；
 * 4. 对这张 20% 小图做 `CIGaussianBlur(radius = 3)`；
 * 5. 结果塞进 `blurredImageView`（frame = `realImageSize * 1.4`，居中，`alpha = shadowAlpha`）。
 *
 * 关键换算：blur 半径 3 作用在 **0.2× 尺寸**的图上，再放大 5 倍回到 1.4× 容器
 * ⇒ 等效到本体边长 = 3 / 0.2 / 1.4 ≈ **1.07%** ⇒ AM 是**极窄的一圈淡晕**。
 *
 * ## 前三版为什么都不对（用户三次报障）
 * - **v87**：`BlurMaskFilter` 画一圈**外扩 20dp 的黑色**圆角矩形，**同时**留着原elevation
 *   shadow ⇒ **三层黑叠在一起**，生硬发脏。
 * - **v92**：换成模糊副本，但①**压暗过头**（自己加 RGB × 0.42，源码里**零 colorFilter**
 *   —— `shadowColor`/`shadowSaturation` 是**另一个库** PierrePerrin/ShadowView 的参数）
 *   ②**把图本身放大 1.22×**（源码放大的是**容器**，图该保持原尺寸）⇒ 深色封面糊成黑边。
 * - **v93**：去掉了压暗，但加了 `scale = 1/1.4` —— **副本被缩得比本体还小**，
 *   被本体完全盖住 ⇒ 露出的量≈0，等于没有阴影。
 *
 * ## 现在的做法
 * 副本**原尺寸**居中（和本体一样大）→ blur（半径 = 边长 × 2.5%，比源码 1.07% 略宽
 * 让真机上看得出）→ 只设 alpha。露在本体外的就是 blur 自然溢出的一圈。
 * ⚠ blur 的 RenderEffect **裁到所在 layer 边界** ⇒ 承载 blur 的节点每边要留
 *   `blurRadius × 1.6` 的余量，否则溢出被裁成硬边（v87 的教训）。
 * ⚠ 边长必须在**外层 wrapper**（`matchParentSize`）上量：在副本自己身上量会自反馈放大。
 *
 * ⛔ `Modifier.blur` 在 API < 31 是 no-op（`minSdk 26`），那时会退化成一圈生硬的
 *   封面边 ⇒ 低版本整个阴影层不画。
 */
@Composable
private fun BoxScope.meloXArtworkShadowLayer(
    url: String?,
    // ★ 2026-10-25：**自加载**（`model ?: url`，与上游一致）。⚠ 不要改成「复用本体的位图」：
    //   Coil `result.image.bitmap` 是**池化位图**，抽出来由本层长期持有后会被回收 ⇒ 画出来是黑
    //   （2026-10-25 实测：封面外圈光晕由泛白变黑）。自加载让 Coil 按 request 缓存命中同一份
    //   解码（与本体不重复算），又由本层这份 painter 持有有效引用。`preload` 让它在 morph 期
    //   提前组合、在淡入窗口打开前就开始加载（防「进动画时模糊闪」的那一份仍有效）。
    model: Any?,
    strength: Float,
    // ★★ 2026-10-25（修「进入动画时封面旁模糊闪烁」）：开合 morph 期间**提前组合**这份
    //   装饰副本 —— 即使此刻 `strength`（alpha）还是 0。否则它要等 alpha 越过 0.004
    //   （开页 ~p 0.32）才首次组合，其 AsyncImage 与「平均亮度」采样都要到那时才开始，
    //   图像 / 压暗量有可能在模糊影淡入窗口（p∈[0.90,0.99]）**打开之后**才到达 ⇒ 读作
    //   进入动画里的一记闪烁 / 爆闪。提前组合后，图像与亮度在窗口打开前就已就绪。
    //   非 morph 期（静止 / 歌词页 72dp 缩略图）仍按原 `alpha` 门槛跳过组合，零额外开销。
    preload: Boolean = false,
    // ★ 与本体共用的 transform（见调用点）：保证阴影和封面永远同步缩放/位移/淡入。
    //   ⛔ 不要在这里再加任何独立位移或缩放，那会让两者脱节。
    transform: Modifier,
    // ★ 封面边长，**由调用点直接传入**（2026-10-07 修「转屏末帧抖一下」）。
    //
    //   旧实现用 `onSizeChanged` 测：`mutableFloatStateOf` 的写入发生在**布局之后**，
    //   下一次重组才生效 ⇒ 转屏途中每一帧封面都在变尺寸，而阴影的 `edge`/`blurRadius`/
    //   `pad` 永远慢**一帧**。弹簧收尾时相邻两帧的尺寸差本来已经很小，慢一帧等于把
    //   差值放大到肉眼可辨 ⇒ 阴影的模糊半径与外扩量在末帧「跳」一下再归位，
    //   读作封面抖动（本体其实没动，抖的是套在它外面那圈影）。
    //
    //   ⚠ 与本体的尺寸同源（`Box.size(targetSize)` + 副本 `fillMaxSize()`），
    //   且不含自反馈（副本尺寸依赖 edge，但 edge 来自外部常量，不依赖副本自身测量）
    //   ⇒ 直接传值在几何上等价，却把「慢一帧」彻底消除。
    edge: Dp,
    // ★★ 冻结基准边长（2026-10-23，修「转屏封面百分百顿挫」）。
    //
    //   实测（atrace 逐帧，36 帧转屏 / 22 个 drawLayer）：**只有封面这一块方层每帧变尺寸**
    //   （1267→1261→1256→…→1204，步长 1~6px），其余 21 层全程恒定。按「方层是否变化」分组：
    //   变化帧 Drawing 5.85ms / flush 2.31ms，未变帧 4.81ms / 1.75ms
    //   ⇒ 阴影层每帧重栅格 + 重算 RenderEffect ≈ **+1.0ms/帧**（8.33ms 预算的 12%，
    //   正好把一帧推过 60Hz 的 16.67ms 线 ⇒ 滑到 3 个 vsync = 用户看到的顿挫）。
    //
    //   根因：`edge` 由 `fullArtworkSize` 每帧线性插值驱动，而 `blurRadius = edge * 2.5%`
    //   与节点边长 `edge + 2*pad` **同时**每帧改 ⇒ RenderEffect 每帧重建 + 整层重栅格。
    //
    //   修法（数学等价）：模糊半径与节点边长都是 `edge` 的**线性函数** ⇒ 把内层几何钉死在
    //   基准边长 `baseEdge`，外层用 `graphicsLayer{scale}` 缩放补偿：
    //     s·blur(base) = blur(edge) ✓   s·(base+2pad) = edge+2pad ✓   s·base = edge ✓
    //   ⇒ 整个过程阴影层**永不重栅格**，退化成一枚被 GPU 缩放的静态贴图。
    //   ⚠ `baseEdge` 传「目标方向的静止封面边长」（`fullArtworkSizeTarget`，Dp）⇒ 静止态
    //     s 恰好 = 1，**逐像素等价**（不只是近似）。
    //   ⚠ 转屏途中 `baseEdge` 会随方向翻一次（1 次重栅格，落在系统重配置那一帧上）。
    //   ⚠ 开合 morph 阶段收益为 0 —— 那里 `strength`（alpha）本身每帧在动，父层无论如何
    //     都要重算模糊。本条只针对「alpha 恒定」的转屏。
    baseEdge: Dp,
    // ★★ 是否允许冻结（2026-10-23 修「冻结实测没生效」）。
    //   旧门限 `edge >= restEdge*0.72` 依赖 `restEdge`（= `fullArtworkSizeTarget`，又依赖
    //   `portraitGeom.size` 这份快照）。若转屏起手那帧容器还是横屏、或 App 从横屏冷启，
    //   `portraitGeom.size` 没锁存好（甚至还是初值 0.dp）⇒ `restEdge` 退化 ⇒ 门限判错 ⇒
    //   冻结整段失效 ⇒ 阴影层每帧重栅格（atrace 实测 1382→1322→…，+1ms/帧 = 顿挫）。
    //   改用**直接判据**：封面接近全尺寸（`effectivePageFrame` 小）时必冻结；缩略图态
    //   （歌词/队列页 72dp，`effectivePageFrame→1`）必不冻结（否则大模糊层缩到 17.6%，
    //   栅格面积 ~20× = 性能倒退）。这个值不依赖任何快照，恒正确。
    freezeEligible: Boolean,
    cornerRadius: Dp,
) {
    val alpha = strength.coerceIn(0f, 1f)
    // ⚠ `Modifier.blur` 走 RenderEffect，只在 API 31+ 生效；本机 minSdk 26。
    //   低版本上模糊是 no-op ⇒ 副本会退化成一圈**生硬的封面边**（比没有更丑），
    //   所以那种情况下整个阴影层直接不画。
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    if ((alpha <= 0.004f && !preload) || !supported) return

    // ★ 裁剪：固定 `cornerRadius`，缩放由外层统一驱动 ⇒ 本体与阴影的视觉圆角恒同源同值。
    val clipModifier = Modifier.clip(RoundedCornerShape(cornerRadius))

    // ★★ 2026-11-06：**回到上游几何** —— 不做「冻结基准 + 外层缩放补偿」。
    //
    //   为什么必须去掉（真机取证，arc=81 把模糊半径放大 8 倍仍**完全看不见**）：
    //   补偿缩放壳是一层 `graphicsLayer{scale}` ⇒ 一个尺寸=父约束（封面边长）的
    //   离屏 RenderNode；而 blur 节点（`base + 2*pad`，比封面大一圈）是它的子节点。
    //   子节点画到 RenderNode 边界之外的部分，**在合成时被直接丢弃**
    //   ⇒ 整圈模糊溢出 100% 被裁掉，只剩被封面本体完全盖住的中心 ⇒ 立体感彻底消失。
    //   （这正是本文件 §「graphicsLayer{alpha} 不能挂最外层」同一条铁律。）
    //
    //   上游没有这层：blur 节点自己就是 `edge + 2*pad` 尺寸的 RenderEffect 层，
    //   `Unbounded` 让它把模糊画在自己的边界内 ⇒ 溢出完整可见。
    //
    //   ⚠ 转屏冻结（`baseEdge` / `freezeEligible`）因此失效：那是纯性能优化
    //     （省 ~1ms/帧），与「看得见立体感」冲突时以后者为准。
    val base = edge

    val blurRadius = base * MeloXArtworkShadowBlurRatio
    // blur 的渲染结果会被**裁到 blur 所在节点自身的边界**（RenderEffect 是 layer 级），
    // 所以承载 blur 的节点必须比本体大出 pad，否则溢出部分会被裁成硬边。
    val pad = blurRadius * MeloXArtworkShadowPadFactor

    // ★ 封面平均亮度（0=纯黑 1=纯白），由副本的 `onState` 异步采样写入。
    //   切歌时必须重置，否则会用上一张封面的亮度去压暗新封面。
    //   ⚠ 只以 `url` 为 key：`model` 是 `ImageRequest` 实例，转屏期尺寸快照逐帧变 ⇒
    //     `remember(model, url)` 会**每帧重置成 0f**（压暗量跟着抖），而这跟封面本身无关。
    var coverLuma by remember(url) { mutableFloatStateOf(0f) }
    // ★ 亮度来源：[ArtworkDynamicPalette.luma]（封面软件位图的面积平均，与从 Coil 位图
    //   采样数学等价）。2026-11-06 按用户要求**回到上游口径**：压暗锚点 = 封面自身亮度，
    //   不再锚「封面背后的背景亮度」。
    //   ⚠ 不要改回 `onState` 里读 `result.image.bitmap`：Coil 交来的是 HARDWARE 位图，
    //     读像素要 `copy(ARGB_8888)` ⇒ 一次同步 GPU→CPU 回读（实测 12.7ms + 抢 RT 10.85ms）。
    val shadowContext = LocalContext.current
    LaunchedEffect(url) {
        if (url == null) return@LaunchedEffect
        val palette = ArtworkDynamicPaletteProvider.paletteFor(shadowContext, url)
        if (abs(palette.luma - coverLuma) > 0.02f) coverLuma = palette.luma
    }
    // ★ 压暗 colorFilter 按值缓存（2026-10-15 性能排查）：
    //   `graphicsLayer` 的 lambda **每帧**都会执行，而压暗系数 `dim` 只随 `coverLuma`
    //   （切歌时异步写入，一首歌最多几跳）变化 ⇒ 每帧重建 `ColorMatrix`（FloatArray(20)）
    //   + `ColorFilter` 是纯浪费。dim 不变即复用**同一实例** ⇒ 零分配，数学逐值相同。
    val dimFilterCache = remember { MeloXDimColorFilterCache() }
    // 亮度 → 压暗系数（**上游口径**）：暗封面完全不压（保持「其他颜色还行」），
    // 白封面压到 [MeloXArtworkShadowWhiteDim] ⇒ 读成「影」而不是一圈发光白环。
    fun coverDimFactor(luma: Float): Float =
        1f - (1f - MeloXArtworkShadowWhiteDim) *
            smoothStep(luma, MeloXArtworkShadowDimStartLuma, MeloXArtworkShadowDimFullLuma)

    Box(
        modifier = Modifier
            // ★ 上游机制：承载层 `fillMaxSize()` 跟随封面 Box（cover Box 尺寸=封面边长），
            //   模糊节点 (`edge + 2*pad`) 比它大一圈的溢出由 `Unbounded` 画满自身层边界
            //   ⇒ 完整可见。视觉缩放/位移全部走 `transform`（与本体同一份）⇒ 严格跟随 morph。
            //   ⚠ 不要用 `requiredSize` 自定尺寸：那会脱离封面 Box、不再跟随，且 `edge` 在
            //     morph 期被实测布局边长扰乱 ⇒ 模糊层比封面大很多（用户复报，2026-11-06）。
            .fillMaxSize()
            .then(transform),
        contentAlignment = Alignment.Center,
    ) {
        // ★ 2026-11-06：上游结构 —— blur 节点自己就是最外层（尺寸 `edge + 2*pad`）。
        //   `Unbounded` 让模糊画满自己的层边界，溢出（pad）随后在父层完整可见。
        //   ⚠ 不要再往它外面套带 `graphicsLayer` 的壳：那会创建一层尺寸=封面边长的
        //     RenderNode，把 pad 那圈溢出裁掉（真机实测：整圈模糊会 100% 消失）。
        Box(
            modifier = Modifier
                .size(width = edge + pad * 2f, height = edge + pad * 2f)
                .blur(blurRadius, BlurredEdgeTreatment.Unbounded),
            contentAlignment = Alignment.Center,
        ) {
                // ★★ 2026-10-25（修「封面外圈光晕变黑」）：**回到自加载**。上一版改成复用本体
                //   传下来的 Coil `result.image.bitmap` —— 那是**池化位图**，被抽出来长期持有
                //   后会被回收 ⇒ 画出来是黑的。改回副层自己 AsyncImage：本层这份 painter
                //   持有的引用在显示期间有效。
                //   ⚠ 这段原注释写着「Coil 按 request 缓存命中同一份解码（与本体不重复算）」，
                //     2026-10-26 atrace 实测**该说法不成立** ⇒ 已按实测改写（见下条）。
                // ★★ 2026-11-06：**回到上游取图** —— 副层直接用本体同一个 `model`
                //   （同一个 Coil 请求，缓存命中，不另造 `ImageRequest`）。
                //   历史：2026-10-26 为省解码曾改成 384px 的独立请求；用户 2026-11-06
                //   反馈打开动画的立体模糊"效果不好"，而真机显影测试（模糊半径 ×8）
                //   却完全看不到这层 —— 独立请求是首要嫌疑，一并回退。
                AsyncImage(
                    model = model ?: originalArtwork(url),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    // ★★ 2026-10-26（修「预取后第一帧反而更长」）：**不再从这个位图采样亮度**。
                    //   Coil 交来的是 **HARDWARE** 位图（像素在 GPU 里），要读它必须
                    //   `copy(ARGB_8888)` ⇒ `RenderProxy#copyHWBitmapInto readback`：
                    //   一次**同步 GPU→CPU 回读**，实测 12.69ms，同时 RenderThread 侧
                    //   `copyImageInto` 再抢 10.85ms 同一块 GPU。而且这笔开销**与像素量无关**
                    //   —— 384×384 一样要 ~12ms（等一次 GPU 往返的固定代价）。
                    //   预取把封面提前到第一帧 Success 后，回读正好砸在点击帧上 ⇒
                    //   doFrame 16.3 → 26.1ms（比不预取还糟），这就是它的来源。
                    //   亮度改由 [ArtworkDynamicPalette.luma] 白送（同一张封面的软件位图，
                    //   面积平均 ⇒ 与原来 1216px 采样数学等价），见上方 `LaunchedEffect(url)`。
                    modifier = Modifier
                        // ★ 副本**原尺寸**，和本体一样大（源码里先缩到 20% 模糊、再放大 5 倍，
                        //   净尺寸不变 ⇒ `blurredImageView` 里那张图和本体同尺寸居中）。
                        //   ⛔ 别再乘任何 scale：缩到比本体小会被本体完全盖住 ⇒ 一点影都看不见。
                        // ★ 上游：副本与封面**同尺寸** `size(edge)`（preferred，居中于模糊节点）。
                        //   外层 `matchParentSize` 跟随封面，模糊节点 = `edge + 2*pad`，故 `size(edge)`
                        //   取满模糊节点 ⇒ 副本与封面严格同尺寸、随 morph 同步缩放。
                        .size(edge)
                        .graphicsLayer {
                            // ⚠ 这里**只放副本自身的 alpha**（强度），位移/缩放一律走外层
                            //   `transform` —— 与本体同一份 ⇒ 永远同步。
                            this.alpha = alpha
                            // ★★ 2026-10-25：压暗系数 = 背景亮度 / 封面亮度（锚背景，不锚封面）。
                            //   背景是封面派生色时 ≈1 ⇒ 白封面出白环（AM 同色副本观感）；
                            //   背景远暗于封面时锚不动，退到下限 [MeloXArtworkShadowWhiteDim]
                            //   ⇒ 仍是「影」而不是眩光白环。取动画值避免就绪帧硬跳。
                            val dim = coverDimFactor(coverLuma)
                            if (dim < 0.999f) {
                                // ⚠ 只压亮度、**不降饱和**：RGB 同乘一个正数在 HSL 里只改 L、
                                //   不改 H/S ⇒ 色相与饱和度比例**天然完整保留**。
                                //   所以不需要饱和度矩阵（也不需要 `postConcat`/`timesAssign`，
                                //   纯对角阵一步到位）。上一版额外降饱和纯属多余，纯灰反而显脏。
                                // ★ 矩阵经 [MeloXDimColorFilterCache] 按 dim 缓存：dim 不变时
                                //   复用同一实例，不再每帧分配（零观感变化，见上方声明处）。
                                colorFilter = dimFilterCache.forDim(dim)
                            }
                        }
                        .then(clipModifier),
                )
        }
    }
}

/**
 * 压暗 colorFilter 的**按值缓存**（draw 期安全：纯字段读写，不触发重组/重绘调度）。
 *
 * 为什么需要：阴影副本的 `graphicsLayer` lambda 每帧执行，但压暗系数 `dim` 只随
 * 封面平均亮度（切歌时异步采样，一首歌最多几跳）变化。原实现每帧
 * `ColorMatrix()` + `ColorFilter.colorMatrix()` 各分配一次 —— 打开动画
 * 360ms × 120Hz ≈ 43 次无谓分配，且新实例还会让 RenderNode 每帧重设 paint。
 * 缓存后 dim 不变即复用同一实例：数学逐值相同 ⇒ **零观感变化**，纯省分配。
 *
 * ⚠ 之所以不走 `remember(dim)`：调用点在 `graphicsLayer` lambda（draw 期）里，
 *   不能调 composable API；且按值比较比按 key 重组更便宜（ dim 不变时连
 *   recomposition 都不触发）。
 */
private class MeloXDimColorFilterCache {
    private var key: Float = Float.NaN
    private var cached: ColorFilter? = null

    fun forDim(dim: Float): ColorFilter {
        val existing = cached
        if (existing != null && key == dim) return existing
        val created = ColorFilter.colorMatrix(
            ColorMatrix().apply { setToScale(dim, dim, dim, 1f) },
        )
        key = dim
        cached = created
        return created
    }
}

/**
 * 模糊半径 / 封面边长。
 *
 * 源码：`resized(0.2)` 后 `CIGaussianBlur(radius = 3)`，blur 半径作用在**0.2× 尺寸**的图上，
 * 放大 5 倍回到 1.4× 容器 ⇒ 等效到本体边长 = 3 / 0.2 / 1.4 ≈ **1.07%**。
 * 这里取 2.5%：比源码略大一点，让真机上"看得出有影"，但仍属于**窄边**。
 * ⛔ 别调大：AM 的观感是"极窄的一圈淡晕"，一旦放宽就变成明显的彩色光圈（前三版栽在这）。
 */
private const val MeloXArtworkShadowBlurRatio = 0.025f

/**
 * blur 承载节点的每边余量 = blur 半径 × 本系数。
 * RenderEffect 裁到自身 layer 边界 ⇒ 余量不足会把模糊溢出裁成硬边（v87 的教训）。
 */
private const val MeloXArtworkShadowPadFactor = 1.6f

/** 开始压暗的平均亮度（0~1）。低于此值完全不压（上游口径：暗封面保持原样）。 */
private const val MeloXArtworkShadowDimStartLuma = 0.55f
/** 压到满的亮度。白色封面 ≈0.92 ⇒ 完全落在这之上。 */
private const val MeloXArtworkShadowDimFullLuma = 0.88f

/**
 * **白封面的压暗系数**（1 = 不压，0.34 = 压到约三分之一亮度）。
 *
 * AM 的阴影是同色模糊副本且 `shadowAlpha = 1`（零 colorFilter），成立前提是
 * **AM 播放页背景是封面的浅色模糊版** ⇒ 白色副本融在同色浅背景里。MeloX 的背景
 * 一旦比封面暗，同一个副本在白色封面上就是一圈**发光的白环**（用户报障「一到白色
 * 就很碍眼」）⇒ 只对亮封面压暗，暗封面完全不压（保持「其他颜色还行」）。
 *
 * ⚠ 2026-11-06 按用户要求**回到上游口径**：压暗只看封面自身亮度，不再锚背景亮度。
 *   （2026-10-25 曾改成「背景亮度 / 封面亮度」，副作用是暗封面的立体感被压到几乎看不见。）
 */
private const val MeloXArtworkShadowWhiteDim = 0.34f

/**
 * 阴影副层的**解码边长**（px），2026-10-26。
 *
 * 副层只做 `blur(边长 × 2.5%)` 后当光晕用 —— 模糊半径是全尺寸封面的 2.5%，
 * 也就是**高频细节在渲染前就被整片抹掉**，源图分辨率再高也换不回一个像素的清晰度。
 * 但实测（atrace，暂停态切歌）：本体 1216×1216 解码 40.6ms、副层**另起一个线程再解一遍
 * 38.2ms**（Coil 没去重，两次 decode 时间戳几乎完全重叠），外加两张 5.9MB 的
 * `CreateImage` Vulkan 纹理 —— 全部白烧在一个"糊到看不清"的图层上。
 *
 * 384 ⇒ 面积是 1216 的 10%，解码落在 3~4ms，纹理 0.6MB。
 * ⚠ 不要再往上调：副层在屏幕上的边长是封面边长（≈1216px），放大 3.2× 全靠 GPU 双线性，
 *   而它**紧接着就被 blur**，放大引入的软化会被模糊吞掉，肉眼不可辨。
 */
private const val MeloXArtworkShadowDecodePx = 384

/**
 * ⋯ 菜单 / 音质浮层关断后，整屏背板捕获（`actionsBackdrop`）延迟摘除的 Grace 时长。
 *
 * 浮层退场动画（ModalBottomSheet / MeloXGlassDialog 自带 ~200-350ms 淡出+缩放）期间
 * 玻璃面板仍在采样这块背板 ⇒ 必须等退场画完再摘，否则退场中的玻璃会 sampled 到
 * 空背板（丢模糊、可见跳变）。
 */
private const val ACTIONS_BACKDROP_EXIT_GRACE_MS = 450L

/**
 * 切歌回弹的**起点缩放**（1 = 不弹）。
 *
 * 观感核算：起点 0.90、弹簧 ζ=0.42 ⇒ 过冲峰值 ≈ 1.023（幅度 10% 的行程上过冲 ~2.3%），
 * stiffness 480 ⇒ 收尾 ≈ 0.45s。想「更弹」就压低这个值或降 ζ（ζ 越小过冲越大），
 * **别动 stiffness**（只影响快慢）。
 */
private const val MeloXArtworkSwitchBounceScaleFrom = 0.90f
/** 回弹期封面的起点透明度：只用来把硬切磨柔，**不是**淡入淡出 ⇒ 取值不宜太低。 */
private const val MeloXArtworkSwitchBounceAlphaFrom = 0.55f
/** alpha 回到 1 所占的行程比例（越小越快恢复不透明）。 */
private const val MeloXArtworkSwitchBounceAlphaSpan = 0.4f
private const val MeloXArtworkSwitchBounceDamping = 0.42f
private const val MeloXArtworkSwitchBounceStiffness = 480f

/** 切歌回弹的「上一首」记录。**非 state**：写它不该触发重组。 */
private class ArtworkSwitchBounceSeen {
    var mediaId: String? = null
}

/** 横屏封面横滑的**跟手阻尼**（1 = 完全跟手；<1 让封面比手指慢一点，手感更"重"）。 */
private const val MeloXArtworkSwipeDamping = 0.55f
/** 横滑跟手位移的上限（封面最多被拖走多少）。 */
private val MeloXArtworkSwipeMaxDrag = 88.dp
/** 判定「切歌」的横滑阈值：低于它只回弹归位，不切歌。 */
private val MeloXArtworkSwipeThreshold = 44.dp
/** 双击判定窗口（ms）。 */
private const val MeloXArtworkDoubleTapTimeoutMillis = 320L

/**
 * 转屏主时间线起跑前让出的帧数（2026-10-22 第四轮）。
 *
 * 实测转屏最坏一帧 `Choreographer#doFrame` 646ms（`animation` 相位 362ms、
 * RenderThread `Drawing 3168x1440` 291ms），而同一动作在空闲时刻最坏只有 61.5ms ⇒
 * 本层 300ms 动画的**起跑帧**正好压在同一批系统重配置工作上。
 * 让 2 帧即可越过那道尖峰：`withFrameNanos` 等的是下一次帧回调，而重配置那一帧
 * 本身要 300ms 才结束。
 *
 * ⚠ 0 = 完全恢复原时序（回退开关，不需要改任何别的地方）。
 */
private const val ORIENT_SETTLE_FRAMES = 2

/**
 * 常驻重层（歌词 / 队列）在展开落定后、真正参与组合前的「宽限帧数」（2026-10-24）。
 *
 * 原逻辑：`transitionInFlight` 一翻 false（即 `expansionProgress` 跑到 0.999、morph 落定那一帧）
 * 就立刻置 `residentLayersReady = true`，歌词层随之**首次组合 + 预热首次栅格化**（含模糊 shader
 * 编译、逐字 Canvas、边缘渐隐），这一笔偶发压在 morph 尾帧的 GPU 负载上 ⇒ 用户报的
 * 「第一次展开偶尔不丝滑、第二次正常」（第二次 `residentLayersReady` / `warmupDone` 已是
 * one-way latch 真值，且 alpha=0 时 Skia 整棵跳过绘制 ⇒ 不再付费）。
 *
 * ⇒ 落定后让出若干帧，把首次组合 + 首次栅格化整体推到**静止态（封面页 idle）**，
 * 绝不与 morph 尾帧抢帧、也不存在帧序竞态 ⇒ 偶发的那一帧掉帧消失。
 * ⚠ `!artworkVisible` 旁路已保证：用户若在宽限期内切到歌词 / 队列页，会立刻组合，
 *   本宽限只影响「停在封面页 idle」的情形，不影响切页就绪。
 * ⚠ 0 = 完全恢复旧时序（回退开关，不需改别处）。
 */
private const val MELOX_RESIDENT_LAYERS_SETTLE_GRACE_FRAMES = 6

/**
 * 「收起态（迷你栏）空闲预热」的宽限帧数（2026-11-29）。
 *
 * 背景：`residentLayersReady` 原先只在**展开落定后**置真 ⇒ 预热的是下一次展开。
 * App 冷启动后第一次从迷你栏展开时歌词树才首次组合，与 morph 抢同一帧 =
 * 用户报的「迷你栏进入播放页歌词页卡顿」（老迷你栏动画底层一直存在）。
 *
 * ⇒ 新增「收起态空闲即预热」通道（见 `shellIdleCollapsed` 那段）。
 *   本常量是它让出的帧数：先把迷你栏本体（首帧）稳稳定画出去，
 *   再把歌词树的首次组合 + 首次栅格化摊到后续帧。取 4 帧（@60Hz ≈ 66ms），
 *   足够让首帧提交完成，又远早于用户可能开始的展开手势。
 * ⚠ 0 = 立即预热（等同无宽限）。
 */
private const val MELOX_COLLAPSED_PREWARM_GRACE_FRAMES = 4

/**
 * 「播放页落定」这个布尔（`transitionInFlight`）的 **true→false 延迟**（毫秒）。
 *
 * ⚠⚠ **2026-11-06 16:xx 定论：默认值已回退为 0（无效）。**
 *  当初的 framestats 交替 A/B（`rt>16.6` 3.74%→2.09%、p99 34.5→23.0）**是噪声** ——
 *  同一台机器上连续 4 批的批间漂移（4.89%↔2.06%）比处置差异还大。改用「落定那一帧的
 *  atrace 切片」直接判：`arc 0`（延迟 120ms）与 `arc 97`（不延迟）的
 *  `Record View#draw()` 重录**都落在 tap+716~791ms**，逐帧结构完全一致 ⇒
 *  这 120ms 从未移动过那个尖峰，`LocalMeloXPlayerControlsEnabled` 也不是它的成因
 *  （`arc 94` 恒 true 同样无效）。
 *
 * 保留开关只为可复现历史对照：`arc 96` = 250ms、`arc 97` = 0。
 */
private const val MELOX_SETTLE_HOLD_MS = 0L

/**
 * 横屏封面的手势识别：**双击** 与 **横滑** 走同一个 [awaitEachGesture] 循环。
 *
 * ⚠ 为什么不用 `detectTapGestures` + `detectHorizontalDragGestures` 两个 `pointerInput`：
 *   同一节点上先挂的那个会先拿到事件，一旦它消费了 down，后面的 drag 检测器就再也
 *   收不到这次手势（`awaitFirstDown` 默认要求未消费）⇒ 双击与横滑二选一失效。
 *
 * - 位移超过 `viewConfiguration.touchSlop` 才进入拖动（之后才消费事件）⇒ 轻点/竖直滑动不受影响；
 * - 松手时按**累计水平位移**判方向：≤ −阈值 ⇒ 下一首，≥ +阈值 ⇒ 上一首，否则只归位；
 * - 双击窗口内第二次轻点 ⇒ [onDoubleTap]（播放/暂停）。
 */
private suspend fun PointerInputScope.meloXArtworkGestures(
    enabled: () -> Boolean,
    swipeEnabled: Boolean,
    thresholdPx: Float,
    maxDragPx: Float,
    onDragDelta: (Float) -> Unit,
    onRelease: (Float) -> Unit,
    onDoubleTap: () -> Unit,
    onTap: (() -> Unit)?,
) {
    var lastTapUptime = 0L
    awaitEachGesture {
        val down = awaitFirstDown()
        // 未启用：本次手势完全不参与（不消费 ⇒ 事件照常传给下层）。
        if (!enabled()) return@awaitEachGesture
        var dragged = 0f
        var verticalDrag = 0f
        var dragging = false
        val pointerId = down.id
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
            if (!change.pressed) {
                if (!dragging && abs(dragged) <= viewConfiguration.touchSlop && abs(verticalDrag) <= viewConfiguration.touchSlop && !change.isConsumed) {
                    if (onTap != null) {
                        change.consume()
                        onTap()
                        break
                    }
                    val elapsed = change.uptimeMillis - lastTapUptime
                    if (elapsed in 1..MeloXArtworkDoubleTapTimeoutMillis) {
                        lastTapUptime = 0L
                        change.consume()
                        onDoubleTap()
                    } else {
                        lastTapUptime = change.uptimeMillis
                    }
                }
                break
            }
            val dx = change.position.x - change.previousPosition.x
            dragged += dx
            verticalDrag += change.position.y - change.previousPosition.y
            if (swipeEnabled && !dragging && abs(dragged) > viewConfiguration.touchSlop && abs(dragged) > abs(verticalDrag)) dragging = true
            if (dragging) {
                change.consume()
                // 越界后的多余位移不再叠加，避免"拖到底还能继续拖"的橡皮筋错觉。
                if ((dragged <= maxDragPx && dragged >= -maxDragPx) || dragged * dx < 0f) {
                    onDragDelta(dx)
                }
            }
        }
        if (dragging) onRelease(dragged)
    }
}

/**
 * 转屏「主角飞行」驼峰：**`sin(πp)`**（原版观感，保留）。
 *
 * ## 曾经的两次误诊（写下来别再走回头路）
 *
 * ### 误诊①曾以为 `sin(πp)` 的端点斜率 ±π 是抖动根因 ⇒ 换成 `sin²(πp)`
 * **错。** 抖动真正的根因是弹簧的 `visibilityThreshold` 默认 0.01 太大：
 * `orientProgress` 还差 1%（≈1.6dp）就被判定结束并**直接吸附**⇒ 那 1.6dp 是硬跳。
 * 把阈值收紧到 `1e-4`（见 `transitionSpec`）后，末帧的 `|dp/dt| ~ 1e-4·ω`，
 * 端点斜率的实际贡献 = `6dp × π × 1e-4 × ω ≈ 0.0002dp` ⇒ **完全可以忽略**。
 * 也就是说：**阈值修好之后，`sin` 本身就不抖了**，②是多余且有害的改动。
 *
 * ### 误诊 ② `sin²` 端点斜率确实为 0，但**观感被削**
 * `sin²` 在 (0,1) 内处处 ≤ `sin`（只在中点相等）⇒ p=0.25/0.75 抬升0.707→0.5、
 * 均值 0.637→0.5 ⇒ 起飞/落地前的「引带」消失、中段只剩窄鼓包
 * ⇒ 用户反馈「不抖了，但动画变难看」。**修数学不能修掉观感。**
 *
 * ## 唯一的保留修改：去掉 `coerceIn(0, 1)`
 * 弹簧（ζ=0.82）过冲到 p ≈ ±0.016。clamp 会把 `d/dp = ±π` **硬压成 0** ⇒ 过冲段
 * 制造一个二阶折点（封面「刹一下又弹回来」）。
 * 不clamp 时 `sin(πp)` 在 0 附近线性 ⇒ 过冲段输出仅 −0.05，对应缩小 0.45% /
 * 上移 0.3dp，**连续且肉眼不可见**，比 clamp 的折点好。
 *
 * @param orientProgress 可能过冲的 0~1 插值分数（**未 clamp**）
 * @return 中段峰值 1，两端 0
 */
private fun meloXFlightHump(orientProgress: Float): Float =
    sin(PI * orientProgress.toDouble()).toFloat()

private class PortraitArtworkGeom {
    var size: androidx.compose.ui.unit.Dp = 0.dp
    var centerYFrac: Float = 0.5f
}


private fun lerpDp(start: androidx.compose.ui.unit.Dp, end: androidx.compose.ui.unit.Dp, fraction: Float) =
    start + (end - start) * fraction.coerceIn(0f, 1f)

private fun smoothStep(value: Float, start: Float, end: Float): Float {
    if (end <= start) return if (value >= end) 1f else 0f
    val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
private fun TransitionOverlay(
    state: MeloXPlaybackUiState,
    fullArtworkSize: androidx.compose.ui.unit.Dp,
    targetX: androidx.compose.ui.unit.Dp,
    targetY: androidx.compose.ui.unit.Dp,
    targetRadius: androidx.compose.ui.unit.Dp,
) {
    val exitProgress by animateFloatAsState(
        targetValue = if (state.transitionHandedOff) 1f else 0f,
        animationSpec = tween(
            durationMillis = 620,
            easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f),
        ),
        label = "automix-cover-handoff",
    )
    val entryFraction = (state.transitionProgress / 0.28f).coerceIn(0f, 1f)
    // Pronounced ease-out-back: covers separate quickly, overshoot slightly,
    // then settle into the symmetric paired layout.
    val split = easeOutBack(entryFraction)
    val gap = 16.dp
    val pairedSize = (fullArtworkSize - gap) / 2f
    val outgoingSize = lerp(fullArtworkSize, pairedSize, split)
    val outgoingX = targetX - (pairedSize + gap) * exitProgress
    val outgoingY = targetY + (fullArtworkSize - outgoingSize) / 2f
    val incomingSize = lerp(pairedSize, fullArtworkSize, exitProgress)
    val incomingPairedX = targetX + pairedSize + gap
    val incomingX = lerp(
        targetX + fullArtworkSize + gap,
        incomingPairedX,
        split,
    ).let { pairedX -> lerp(pairedX, targetX, exitProgress) }
    val incomingY = targetY + (fullArtworkSize - incomingSize) / 2f

    if (exitProgress < 0.999f) {
        Box(
            modifier = Modifier
                .offset(x = outgoingX, y = outgoingY)
                .size(outgoingSize)
                .clip(RoundedCornerShape(targetRadius))
                .graphicsLayer { alpha = 1f - exitProgress },
        ) {
            Artwork(
                fullCover = true,
                url = state.outgoingArtworkUrl ?: state.artworkUrl,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (split > 0.01f) {
        Box(
            modifier = Modifier
                .offset(x = incomingX, y = incomingY)
                .size(incomingSize)
                .clip(RoundedCornerShape(targetRadius)),
        ) {
            Artwork(
                fullCover = true,
                url = state.incomingArtworkUrl,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun easeOutBack(value: Float): Float {
    val t = value.coerceIn(0f, 1f) - 1f
    val overshoot = 1.24f
    return (1f + (overshoot + 1f) * t * t * t + overshoot * t * t)
        .coerceIn(0f, 1.08f)
}

/**
 * 把一个 `State<Boolean>` 的 **true→false 翻转推迟 [holdMs] 毫秒**（false→true 立即生效）。
 *
 * 用途见 `transitionInFlightState` 处注释：`p` 跨过 0.999 的那一帧会让整棵控件树重组 +
 * 重录 display list，而那正是展开动画的最后一帧。把翻转挪到画面静止之后，同样的掉帧
 * 就不再表现为「顿一下」。
 *
 * ⚠ 期间若源重新变 true，本次 `LaunchedEffect` 被取消 ⇒ 不会误置 false（收起方向安全）。
 */
@Composable
private fun rememberDelayedFalse(src: State<Boolean>, holdMs: Long): State<Boolean> {
    val out = remember { mutableStateOf(src.value) }
    LaunchedEffect(src.value) {
        if (src.value) {
            out.value = true
        } else {
            delay(holdMs)
            out.value = false
        }
    }
    return out
}


/**
 * 播放页**背景层**（流光 / 模糊封面 / 歌词封面 / 自定义图 + 黑兜底 + 隔离 + layerBackdrop）。
 *
 * 🔴 2026-11-27 从 [MeloXIOSNowPlayingSharedHost] 的 content 里**整块**提出，
 * 由 `MeloXApp` 传给 `BottomSheetPlayer.backgroundContent`。
 *
 * 为什么必须放在 backgroundContent（meilox 原始架构）：
 *   · meilox `AppleMusicPlayer.kt:422-430` 把 `FluidBackground` 放在 backgroundContent，
 *     renderer 里它画在**转场玻璃之上、content 之下**（PlayerSheetRenderer.kt:769-778）；
 *   · `FluidBackground.kt:78` 的 alpha = `playerBackgroundAlpha(sheet.motionProgress)`
 *     = `easeInCubic(p / 0.99)`（PlayerSheetMotion.kt:45）
 *     ⇒ **从 p=0 就开始淡入**，把转场玻璃逐帧**交接**给播放页背景；
 *   · 留在 content 里则只能跟 `playerContentAlpha`（p≥0.3 才起，p≥0.9 才满）
 *     ⇒ 转场前半段只剩灰玻璃罩在首页上，「交接」特性完全看不到（真机实测）。
 *
 * ⚠ 必须**整块**搬（含黑兜底 / 隔离 / layerBackdrop / tailAlpha）：
 *   上一轮只搬了视觉分支、把背景 Box 留在 content 里，导致
 *   `.layerBackdrop(playerControlBackdrop)` 录到的是黑底 ⇒ 迷你栏玻璃采样变黑（稳态被破坏）。
 */
@Composable
internal fun MeloXPlayerBackgroundLayer(
    state: MeloXPlaybackUiState,
    page: MeloXNowPlayingPage,
    /** 绘制期读取的开合进度（0=收起，1=展开），由调用方乘 playerBackgroundAlpha。 */
    progress: () -> Float,
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
) {
    // 🔴🔴🔴 2026-11-29（用户：「不止歌词页，播放页和队列页的流畅度也没好到哪去」）
    //
    //   根因：下面这三行原本在**组合期**裸读 `progress()`：
    //     val shellExpandedEnough = progress() > 0.72f
    //     val transitionInFlight = progress() < 0.999f
    //     val isolationAlpha = smoothStep(progress(), 0.34f, 0.82f)
    //
    //   调用方传的是 `progress = { layers.motionProgress }`（`MeloXApp.kt:1900`），
    //   `motionProgress` 在整个迷你栏 ↔ 播放页 morph 期间**每帧都变** ⇒ 本 composable
    //   逐帧重组。而它的子树是**整块背景**：`AsyncImage`（最多 3 层）× `.blur(...)`
    //   全屏高斯 + `.layerBackdrop(backdrop)`。重组会把背景层的 display list 一起失效，
    //   连带 RenderEffect 高斯重新光栅化 —— 文件内 220-224 行实测过单层 ≈4ms，
    //   三层就是 12ms，直接吃掉 11.07ms 的帧预算。
    //   这也解释了**为什么三页一起卡**：这一层是播放页 / 歌词 / 队列共用的背景。
    //
    //   本文件 453-459 行早已立了铁律：视觉量在 `graphicsLayer`/`drawBehind` 里读，
    //   行为判据用 `derivedStateOf` 收成离散 State（只在**阈值穿越**时通知）。
    //   这个函数当时漏掉了，现在补齐：
    //     · `isolationAlpha` → 挪进 `drawBehind`（那里本来就在用，见下方黑兜底）；
    //     · 两个布尔 → `derivedStateOf`，转场全程只变 2 次（0.72 / 0.999 各一次）。
    val progressState = rememberUpdatedState(progress)
    // ★★ 2026-11-30：帧指标监听挂在**背景宿主**上，而不是流光 composable 里 ——
    //   自动降级一旦触发，流光就换成了静态模糊封面（见下方分支），那条 composable 不再组合；
    //   监听若挂在它里面就再也不会被挂上（新 Window / Activity 重建后失效）。
    //   宿主每帧都在，挂这里最稳；`attach` 内部按 Window 身份去重。
    val hostContext = androidx.compose.ui.platform.LocalContext.current
    val hostRefreshRate = androidx.compose.ui.platform.LocalView.current.display
        ?.refreshRate?.takeIf { it > 1f } ?: 60f
    androidx.compose.runtime.DisposableEffect(hostContext) {
        var ctx: android.content.Context? = hostContext
        var activity: android.app.Activity? = null
        while (ctx != null && activity == null) {
            if (ctx is android.app.Activity) activity = ctx
            ctx = (ctx as? android.content.ContextWrapper)?.baseContext
        }
        MeloXBackdropMotion.attach(activity?.window, hostRefreshRate)
        // 采样门槛：这层真的可见（播放页展开）才算「这台机器撑不撑得住流光」，
        // 迷你栏/首页态（alpha≈0）的偶发慢帧不算（见 `MeloXBackdropMotion.sheetProgress`）。
        MeloXBackdropMotion.sheetProgress = { progressState.value() }
        onDispose { }
    }
    val shellExpandedEnoughState = remember {
        derivedStateOf { progressState.value() > 0.72f }
    }
    val transitionInFlightState = remember {
        derivedStateOf { progressState.value() < 0.999f }
    }
    val shellExpandedEnough by shellExpandedEnoughState
    val transitionInFlight by transitionInFlightState
    val isolationEnabled = MeloXSettingsRuntime.playerBackgroundIsolationEnabled
    // ★★ 2026-12-05 沉浸 v2：横屏沉浸已改由**封面本体**承担（几何/圆角/阴影/右缘渐隐全部
    //   按 `immersiveP` 就地变形，见封面 section），背景层不再叠任何封面 overlay
    //   ⇒ 下面各背景分支（流光 / 模糊 / 自定义）**一行未改**，照常铺满整屏，
    //   右半区看到的就是它们。
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // 兜底不透明黑：正常态被背景完全盖住；转场期提供不透明底层。
                drawRect(Color.Black, alpha = 1f)
                // 隔离暗化：绘制期读 progress，零重组（原在组合期算，见上方 2026-11-29 说明）。
                if (isolationEnabled) {
                    val a = smoothStep(progressState.value(), 0.34f, 0.82f)
                    if (a > 0f) drawRect(Color.Black, alpha = a)
                }
            }
            .layerBackdrop(backdrop),
    ) {
        // ★★ 2026-12-09 竖屏沉浸 v6（用户：「你把我的流光背景弄没了」）：
        //   背景分支**完全不动**（流光 / 歌词云雾 / 自定义图片照旧由用户设置决定），
        //   竖屏沉浸只由「封面本体 + 底边渐隐」承担 ⇒ 封面底部化开之后，
        //   露出来的就是用户原本的背景（流光）。
        //   ⚠ v3~v5 把整条背景替换成「模糊封面 + 镜像延伸带」= 直接把流光盖掉，
        //     用户一眼看出「流光没了」⇒ 整段删除，不再在背景层插任何竖屏分支。
        if (
            page == MeloXNowPlayingPage.Lyrics &&
            MeloXSettingsRuntime.playerBackgroundMode == MeloXPlayerBackgroundMode.AppleLyrics
        ) {
            MeloXLyricsArtworkBackdrop(
                artworkUrl = state.artworkUrl,
                isPlaying = state.isPlaying && shellExpandedEnough,
                planeOverride = if (transitionInFlight) 1 else null,
            )
        } else if (MeloXSettingsRuntime.playerBackgroundMode == MeloXPlayerBackgroundMode.FlowingLight) {
            // ★★ 2026-11-30（方案 A+D，K20 Pro 实测驱动）：这台机器撑不住「主界面 + 全屏流光」。
            //
            //   实测（release / R8）：流光层在 Adreno 640 上 **即使完全静止**（只出首帧 +
            //   换歌 600ms 过渡）也让页面稳定产出 66fps、p50 34ms —— 因为只要这一层存在，
            //   背景子树每帧都在被重录；而把它整块去掉（或换成**静态模糊封面**）时，
            //   同一页面 8 秒里 **0 帧 / 0% janky**。四种「画得更便宜」的优化全部无效，
            //   见 `ANALYSIS-k20-perf.md` §四。
            //   ⇒ 低端机直接换成 App 本来就有的「模糊封面」背景：观感仍在同一色系（封面本身），
            //     但它是一次性光栅，稳态零重绘、零帧申请。高端机保持流光不动。
            if (MeloXBackdropMotion.animated) {
                // ★★ 2026-12-10 冷启动竖屏「背景蓝紫锁死」修复：
                //   冷启动首组合 state.artworkUrl=null，backdrop 内部绘制状态（currentColors
                //   初值=Fallback 蓝、hasRenderedOnce、meshRecordCache 纹理）随之钉在 Fallback；
                //   ~300ms 后 url 到位、取色成功、targetPalette 变真色，但同一实例里的这些
                //   remember 状态（key 只有 meshWidth/Height，不含 url）不会重建 ⇒ 屏幕停在蓝紫。
                //   横竖屏切换会重建 composition ⇒ 这些状态复位 ⇒ 才正常（用户实证）。
                //   ⇒ 用 key 把「url 首次从 null→非 null」这一刻做成组合边界：强制整个 backdrop
                //   重建一次，等于自动做了一次「横竖屏切换」的复位，钉死的 Fallback 蓝被清掉。
                //   key 用 `== null` 布尔：只在 null↔非null 边界翻转，换歌（非null→非null）不重建，
                //   不干扰原有换歌 600ms 平滑过渡。
                androidx.compose.runtime.key(state.artworkUrl == null) {
                    MeloXFlowingLightBackdrop(
                        mediaId = state.mediaId,
                        artworkUrl = state.artworkUrl,
                        isPlaying = state.isPlaying,
                        mixProgress = { state.transitionProgress },
                        mixOutgoingArtworkUrl = state.outgoingArtworkUrl
                            .takeIf { state.isInTransition && !state.transitionHandedOff },
                        mixIncomingArtworkUrl = state.incomingArtworkUrl
                            .takeIf { state.isInTransition && !state.transitionHandedOff },
                    )
                }
            } else {
                // 🔴🔴 2026-11-30 13:2x（用户纠正：「流光在 K20 上不行，不是好用三层歌词背景
                //   和静态模糊吗，你为什么要直接改流光背景」）：
                //   之前这里换成 64px 无模糊的廉价图（`cheap = true`），等于把流光**整个换掉**，
                //   观感很差，也不符合既定降级口径。
                //   ⇒ 改成**静态模糊**：复用歌词页那套 `MeloXLyricsArtworkBackdrop` 的材质
                //     （384px 取样 + LOD 降采样的高斯 + 饱和度提升），但
                //     · `planeOverride = 1`：只挂 1 层（三层在 K20 实测 p50 32ms / 57% janky，仍不够）
                //     · `isPlaying = false`：**不推进 24fps 时钟** ⇒ 一次性光栅，稳态零重绘、零帧申请
                //   观感仍是"封面云雾"（不是色块），性能等同静态图。
                MeloXLyricsArtworkBackdrop(
                    artworkUrl = state.artworkUrl,
                    isPlaying = false,
                    planeOverride = 1,
                )
            }
        } else if (MeloXSettingsRuntime.playerBackgroundMode == MeloXPlayerBackgroundMode.CustomImage) {
            MeloXCustomImageBackdrop(
                path = MeloXSettingsRuntime.customBackgroundPath,
                artworkUrl = state.artworkUrl,
            )
        } else {
            MeloXBlurredArtworkBackdrop(state.artworkUrl)
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val pp = progress()
                        val a = if (pp < 0.25f) (0.25f - pp) / 0.25f * 0.10f else 0f
                        if (a > 0f) drawRect(Color.White, alpha = a)
                    },
            )
        }

        // ★★ 2026-12-05 横屏沉浸封面的**右侧模糊延伸带**（用户口径：
        //   「am 原版更像是右边还有模糊封面延伸带，而不是直接渐变」）。
        //   在所有背景分支**之上**叠一段同源模糊封面（屏幕左 → 屏高×1.25 宽，右缘渐隐），
        //   于是右侧的过渡是「封面 → 模糊封面 → 流光」三层同源，而不是一条 alpha 渐变。
        //   · 仅横屏；封面本体由 SharedHost 自绘并盖在它上面 ⇒ 只有伸出封面右缘那段可见。
        //   · 用户显式选自定义背景（CustomImage）时不抢。
        //   ★★ 2026-12-05 补（用户：「横屏时不要直接出现模糊和渐变延伸，要有过程」）：
        //     ① 淡入淡出 480ms（转横屏渐显、转竖屏渐隐）；
        //     ② **alpha 只在 `graphicsLayer` 里读**（绘制期）⇒ 背景层零重组
        //        （本文件铁律：背景层每帧重组 = 多层高斯重栅格 → 掉帧）；
        //     ③ 淡出期间保持组合（`bandAlive`），否则转竖屏时模糊带会瞬间消失。
        //   ★ 2026-12-12：横屏「全屏封面」可关（landscapeFullscreenCoverEnabled，默认关）。
        //     关 ⇒ 不出模糊延伸带，横屏背景只剩用户原本的背景层。
        val immersiveBandWanted = rememberMeloXWindowInfo().isLandscape &&
            MeloXSettingsRuntime.landscapeFullscreenCoverEnabled &&
            MeloXSettingsRuntime.playerBackgroundMode != MeloXPlayerBackgroundMode.CustomImage
        var immersiveBandAlive by remember { mutableStateOf(false) }
        LaunchedEffect(immersiveBandWanted) {
            if (immersiveBandWanted) {
                immersiveBandAlive = true
            } else {
                delay(520L)
                immersiveBandAlive = false
            }
        }
        if (immersiveBandAlive) {
            val bandAlpha = animateFloatAsState(
                targetValue = if (immersiveBandWanted) 1f else 0f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                label = "immersiveBlurBandAlpha",
            )
            Box(
                modifier = Modifier.graphicsLayer { alpha = bandAlpha.value },
            ) {
                MeloXImmersiveCoverBlurBand(artworkUrl = state.artworkUrl)
            }
        }

    }
}

