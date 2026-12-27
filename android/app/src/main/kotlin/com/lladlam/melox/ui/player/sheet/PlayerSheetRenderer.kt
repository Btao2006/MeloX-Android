package com.lladlam.melox.ui.player.sheet


import android.view.MotionEvent
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.RoundedCorner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import com.lladlam.melox.ui.settings.material
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lladlam.melox.ui.player.meloXPortraitCoverEdgeFade
import com.lladlam.melox.ui.player.VideoArtworkFrame
import com.lladlam.melox.ui.player.drawVideoArtwork
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.capsule.Continuity
import com.kyant.capsule.continuities.G1Continuity
import io.github.neoruaa.glasmio.glass.GlassPressHighlight
import io.github.neoruaa.glasmio.glass.clipGlassShape
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.core.LocalGlassColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal val LocalPlayerSheet = staticCompositionLocalOf<PlayerSheetLayers?> { null }

@Stable
internal class PlayerSheetLayers(
    val state: GlasmioBottomSheetState,
    val miniHost: GraphicsLayer,
    val miniContent: GraphicsLayer,
    val miniTrailingContent: GraphicsLayer,
    val fullContent: GraphicsLayer,
    private val scope: CoroutineScope,
) {
    // ✅ 2026-11-25 阶段2b：meilox `PlayerSheetRenderer.kt:115` 的
    //   `val trackSwipe = PlayerTrackSwipeState(scope)` 已补回。
    //   之前移植时因缺 `MeiloxTrackSwipeState` 而移除了横滑切歌；现在该类已在
    //   `ui/player/meilox/MeiloxMiniPlayerTrackSwipe.kt` 逐字移植，
    //   迷你栏和全屏封面共用同一份手势状态（与 meilox 一致）。
    val trackSwipe = com.lladlam.melox.ui.player.meilox.MeiloxTrackSwipeState(scope)
    private val motionPath = PlayerSheetMotionPath(state.isExpanded)
    // 转场期「提前画好缓存」标记。
    //   fullContent 平时每帧 record（live=true），转场期等于每帧重建整页 display list
    //   （trace：93 FillRectOp + 42 TextureOp + 16 AtlasTextOp / 帧）。开关开启后，
    //   转场期只在第一帧 record，之后复用该纹理 ⇒ 每帧只剩一次 drawLayer。
    //   转场结束（isTransitioning=false）时复位，保证下次转场重新录一帧最新内容。
    var fullContentFrozen by mutableStateOf(false)
    // Written only by the renderer, read only at DOWN. No frame-by-frame recomposition.
    var inputFrame: PlayerInputFrame? = null
    var interactingDuringOpen by mutableStateOf(false)
    // 🔬 2026-12-03：「转场是否真的在动」的锚点。用**上一帧的几何**做比较，
    //   而不是 `progress ∈ (0.01,0.99)` —— 实测后者在真实转场里几乎不成立
    //   （探针：22 次 record 里只有 5 次 inFlight=true），导致 freeze 开关本来就没生效。
    //   ⚠ 故意用普通 var（非 mutableState）：这两项只在绘制期读写，
    //   写成 State 会每帧触发重组。
    internal var motionAnchorProgress: Float = Float.NaN
    internal var motionAnchorBounds: Rect = Rect.Zero
    var coverSwipeEnabled by mutableStateOf(false)
    var metadataSwipeActive by mutableStateOf(false)
    private var hostDensity by mutableStateOf(1f)
    private var closingDrag by mutableStateOf(false)
    private val sink = PlayerSheetSink()
    private val release = PlayerSheetRelease()
    /**
     * 背景页（首页后退页）过冲放大通道 —— 2026-12-17 用户方案① +「上拉到一半甩回去也要」。
     *
     * **单一持有者**：两条关闭路径各 `kick()` 一次、共用这一个 `Animatable`：
     *   · 路径 A「从完整播放页下拉」→ [endDrag]；
     *   · 路径 B「上拉迷你栏到一半后甩回」→ [playSink]。
     * ⚠ 不进外壳几何（只被 `MeloXApp` 背景页 graphicsLayer 乘一个 scale 增量消费）。
     */
    private val pageOvershoot = PlayerPageOvershoot()
    private var releaseJob: Job? = null

    fun expand() {
        if (state.isDragging || state.isExpanded || (state.targetAnchor == expandedAnchor && state.progress > 0f)) return
        cancelReleaseForInterrupt()
        state.expand(playerSheetSpring())
    }

    // The title composable can leave composition during collapse. Finish on the
    // sheet's scope, and discard the destination if the user takes control again.
    private var navigation: Job? = null
    fun collapseThenNavigate(open: () -> Unit) {
        if (!state.isExpanded || navigation?.isActive == true) return
        collapse()
        navigation = scope.launch {
            if (state.awaitDetailHandoff { isTransitioning }) open()
        }
    }

    fun collapse() {
        if (state.isDragging || state.targetAnchor != expandedAnchor) return
        cancelReleaseForInterrupt()
        state.collapse(playerSheetSpring())
    }

    /** 基线行为：**只有**从完全展开态起拖才做关闭准备（上拉打开路径原样不动）。 */
    fun beginClosingDrag() {
        if (!state.isExpanded) return
        closingDrag = true
        trailingAnchor.anchorsRight(1f)
        motionPath.reset(true, state.progress)
    }

    fun endDrag(velocityY: Float) {
        if (!closingDrag) return
        val start = motionFrame
        val returning = state.targetAnchor == expandedAnchor
        // 🔴🔴🔴 2026-11-28 00:1x（用户：「折射范围变了，大概就是两边往里面缩一下」）
        //
        //   症状精确对应**几何不一致**，不是材质差异：
        //   原来收起方向的目标取 `sourceContainer`，而它在拖拽途中仍会混入
        //   「按下瞬间冻结的矩形」—— `openingBounds` 用 `playerMiniTransitionBounds`
        //   在 `destination` 与 `opening`（`frozenContainer` / `openingPressedContainer`
        //   的按压变形矩形）之间按 `originWeight` 插值，而 `originWeight` 在 progress>0 时
        //   是正的 ⇒ 得到的外壳比真实迷你栏**宽 / 高**。
        //   收敛结束那一帧 `updateFrozenBounds` 清掉 `frozenContainer`，`sourceContainer`
        //   退回 `miniBounds`（真实迷你栏，更窄）；同时 `active` 翻 false、底栏真玻璃接管
        //   ⇒ 玻璃整体**从宽缩到窄**，肉眼就是「两边往里面缩一下」。
        //
        //   修法：收起方向的收敛目标直接用**已经落定的迷你栏几何** `miniBounds`
        //   （= 底栏那份真玻璃自己上报的矩形），让转场玻璃的最后一帧与它完全重合。
        //   ⚠ `miniBounds` 还没测量到（首帧/relocate）时回退到 `sourceContainer`，
        //     否则会收敛到一个空矩形。
        //   ⚠ 只改**收起方向**；打开方向仍用 `hostBounds`（全屏端），不受影响。
        val settledSource = if (miniBounds.isUsable()) miniBounds else sourceContainer
        val target = if (returning) hostBounds else settledSource
        closingDrag = false
        // 🔴 2026-12-17：`endDrag` 由手势收尾 / 预测返回驱动，可能晚于页面离开组合 ——
        //   此时 `scope` 已 forget，裸 `launch` 会抛 ForgottenCoroutineScopeException。
        //   走 `launchIfActive`：没启动时 `release.start` 保持 null ⇒ `release.frame` 为 null
        //   ⇒ `cachedMotionFrame` 自动回落到 `motionPath.frame(state.progress)`，几何不会卡半途。
        releaseJob = scope.launchIfActive(start = CoroutineStart.UNDISPATCHED) {
            release.settle(start, target, returning, velocityY, owner = scope)
        }
        // 背景页过冲（路径 A：从完整播放页下拉甩关闭）。
        //   `returning = true` 是「甩回去落回展开」，不是关闭 ⇒ 不鼓。
        if (!returning) pageOvershoot.kick(scope, velocityY)
    }

    /**
     * 迷你栏「下沉」：只给外壳矩形叠一个向下的位移，**不接管**关闭动画。
     * 由「上拉迷你栏 → 中途下拉 → 松手」调用；幅度 ∝ 松手速度。
     *
     * 🔴 2026-12-17 用户：「我想要上拉到一半，用力甩回去，背景也有过冲」。
     *   这条路径**进不到** `PlayerSheetRelease`（`endDrag` 开头 `if (!closingDrag) return`，
     *   而 `closingDrag` 只在 `beginClosingDrag()` 里置位、那里又 `if (!state.isExpanded) return`），
     *   ⇒ 背景页过冲必须在**这里**也踢一脚，否则只有「从完整播放页下拉」看得到。
     *   `velocityY` 正 = 向下 = 朝收起方向甩回。
     */
    fun playSink(velocityY: Float) {
        sink.play(scope, velocityY)
        pageOvershoot.kick(scope, velocityY)
    }

    /**
     * 页面离开组合时的统一收尾（`rememberPlayerSheetLayers` 的 `onDispose`）。
     *
     * 🔴 2026-12-17 加固：原来只 `releaseJob?.cancel()`，漏了 sink / pageOvershoot 两条通道。
     *   `rememberCoroutineScope()` 的 scope 在离开组合时**整体取消** ⇒ 它们的协程死在半途；
     *   而 `release` 的 `start` 不清则 `frame` 继续返回半途几何、`cachedMotionFrame` 优先采用它
     *   （`Renderer` 里 `release.frame?.takeIf {…} ?: motionPath.frame(…)`）⇒ 外壳卡在中间形状。
     *   ⇒ 三条通道一起收：**先翻状态位、再 cancel**（cancel 后 snapTo 会抛 CancellationException）。
     */
    fun dispose() {
        sink.reset()
        pageOvershoot.reset()
        releaseJob?.cancel()
        releaseJob = null
        release.reset()
    }

    // Continue a released drag from its visible bounds, easing out its offset at either endpoint.
    private var interruptedFrame by mutableStateOf<PlayerSheetMotionFrame?>(null)

    fun cancelReleaseForInterrupt() {
        val current = release.frame
        cancelClosingChannels()
        if (current != null && current.morphProgress > 0f && current.morphProgress < 1f) {
            // Transfer the visible size (not the old finger position) into the new motion.
            interruptedFrame = current
            state.snapTo(state.collapsedBound + (state.expandedBound - state.collapsedBound) * current.morphProgress)
        }
    }

    fun cancelClosingChannels() {
        sink.reset()
        pageOvershoot.reset()
        releaseJob?.cancel()
        releaseJob = null
        release.reset()
    }

    private fun baseMotionFrame(progress: Float, closing: Boolean) = PlayerSheetMotionFrame(
        playerContainerRect(sourceContainer, hostBounds, progress), progress,
    )
    private var motionGeometryVersion by mutableIntStateOf(0)
    private val cachedMotionFrame = derivedStateOf(structuralEqualityPolicy()) {
        motionGeometryVersion
        val base = if (closingDrag) {
            playerClosingDragFrame(hostBounds, state.progress,
                (state.expandedBound.value - state.collapsedBound.value) * hostDensity)
        } else {
            // 🔴🔴 2026-12-14（用户：「从迷你栏退出后，不定时机点击迷你栏执行打开动画，
            //   有打开动画，而是卡住一下，然后没有动画直接跳变到播放页」）：
            //
            //   `PlayerSheetRelease.frame` 的几何**完全由它自己的两根弹簧决定，不读
            //   `state.progress`**；而 `settle()` 的 finally 只把 `isRunning` 置 false，
            //   **不清 `start`** ⇒ 回弹落定后 `frame` 依然非 null，`release.frame ?:`
            //   这个 `?:` 分支就永远轮不到 `motionPath`。
            //
            //   关闭方向的回弹（returning=false）朝 miniBounds 收敛、morphProgress→0；
            //   若用户在它还没落定（约 650ms 窗口）时点迷你栏打开，`state` 正常展开，
            //   但几何仍被 release 拽向迷你栏、转场 alpha 恒 0 ⇒ 画面「卡住」；
            //   等 release 被 `updateFrozenBounds` 里的 reset 清掉，progress 已≈1
            //   ⇒ 一帧跳到全屏。
            //
            //   ⇒ 关闭方向的 release 只在 sheet 仍朝关闭目标时才拥有几何。
            //     目标一翻回 expanded，立刻把所有权交还 `motionPath`（由 value 驱动）。
            //     `returning=true`（展开态下拉后弹回）本身就是朝 hostBounds 收敛，
            //     与打开同向，照旧采用 ⇒ 基线纵向回弹 ζ=0.9 一个字不动。
            val released = release.frame?.takeIf {
                release.returning || state.targetAnchor != expandedAnchor
            }
            released ?: run {
                val p = state.progress
                val normal = motionPath.frame(p, ::baseMotionFrame)
                val anchor = interruptedFrame
                if (anchor == null) normal else {
                    val at = anchor.morphProgress
                    val weight = if (p < at) p / at else (1f - p) / (1f - at)
                    normal + (anchor - baseMotionFrame(at, false)) * weight.coerceIn(0f, 1f)
                }
            }
        }
        // 过冲形变已整体删除（meilox 的 state 不产生越界几何）。
        // 外壳几何只有两个来源：`PlayerSheetRelease`（松手回弹，仅 top 纵向位置有 ζ=0.9 回弹）
        // 与 `motionPath.frame(...)`（跟手插值）。不再叠任何额外的 translate / 拉伸，
        // 否则尺寸、折射参考、玻璃 footprint 会在同一帧一起变 ⇒ 「膨胀放大」。
        //
        // 唯一的例外是[下沉]通道：只在「上拉迷你栏 → 中途下拉 → 松手」时非零，
        // 整体下移 + 下缘拉长，衰减到 0 后与基线完全一致（不参与任何关闭曲线）。
        if (sink.isActive) {
            val shift = sink.offset.y
            val skirt = sink.skirtExtra
            if (shift > 0.5f || skirt > 0.5f) {
                android.util.Log.i(
                    "MeloXSink",
                    "FRAME shift=$shift skirt=$skirt sinkActive=${sink.isActive} " +
                        "stateTrans=${state.isTransitioning} releaseRun=${release.isRunning} " +
                        "layersTrans=$isTransitioning",
                )
            }
            PlayerSheetMotionFrame(
                Rect(base.bounds.left, base.bounds.top + shift, base.bounds.right,
                    base.bounds.bottom + shift + skirt),
                base.morphProgress,
            )
        } else base
    }


    // 🔴 2026-11-27：原 `overdragStretch`（内容纵向拉伸比例）已删除 ——
    //   用户明确「迷你栏上的东西不要跟着下沉」：橡皮筋只扩外壳，栏内内容原位不动，
    //   外壳被拽开的那一截露出的是材质本身。Canvas 里因此恢复成原始的
    //   `scale(miniScaleX, miniScaleY)`。

    private val motionFrame get() = cachedMotionFrame.value
    val fixedSizeContent get() = hostBounds.width > hostBounds.height
    val backgroundOffset get() = if (fixedSizeContent) {
        playerFullContentRect(containerBounds, hostBounds).topLeft - hostBounds.topLeft
    } else motionOffset
    val motionProgress get() = motionFrame.morphProgress
    val containerBounds get() = motionFrame.bounds
    /**
     * 背景页过冲外扩（2026-11-28）。
     *
     * 用户口径：「背景页当前只会回到原位，我想让它会往外扩一点，跟迷你栏下沉绑定」。
     *
     * 与迷你栏下沉**同一条时间线、同一个速度输入**：直接复用 [sink] 的 drop/skirt 实时值，
     * 不另起弹簧、不另设触发条件 —— 下沉在跑，背景就同步往外扩；下沉归零，背景就归位。
     * 只在收缩态（迷你栏那一端）外扩，展开过程中不扩，避免全屏页在拖拽期被撑大。
     */
    val backgroundOvershoot: Float get() = if (!sink.isActive) 0f else {
        // 外壳已经整体下沉 drop、下缘再拉长 skirt；背景把这两截一起算成外扩量，
        // 并额外补一点横向外扩，让它看起来是「整块往外鼓」而不是只往下垂。
        (sink.offset.y + sink.skirtExtra) * PlayerBackgroundOvershootGain
    }
    /**
     * 背景页（**首页后退页**，不是面板内背景）的过冲放大增量 —— 2026-12-17 方案①。
     *
     * 与 [backgroundOvershoot]（面板内模糊背景的外扩裁剪）是**两条独立通道**：
     *   · 本条由 `PlayerSheetRelease.bgPulse` 驱动（从完整播放页用力下拉松手）；
     *   · 只被 `MeloXApp` 背景页的 graphicsLayer 消费，且那层**只在设置「转场时背景
     *     缩小下沉」打开时挂载** ⇒ 开关关时天然不生效（用户选定方案①的语义）。
     *   · **不进入**外壳 morph/top ⇒ 不会重现 11-28 的「膨胀放大」。
     */
    val backgroundPageOvershoot: Float get() = pageOvershoot.value
    /**
     * 背景页过冲是否正在跑 —— 供 `MeloXApp` 的 `bgVisible` 判定用。
     *
     * ⚠ 必需：`bgVisible = active || expanded || sinkRunning`。路径 B（上拉一半甩回）
     *   跑起来时 `sink` 可能已经先收敛（它 ~600ms、过冲 ~480ms，量级接近但不同拍），
     *   一旦 `sinkRunning` 先翻 false 而过冲还没归零，背景层 alpha 会被掐成 0
     *   ⇒ 过冲「扩了但看不见」（11-28 踩过同一个坑）。
     */
    val pageOvershootRunning: Boolean get() = pageOvershoot.running
    /** 横向外扩：只有纵向位移的 [PlayerBackgroundOvershootLateral] 倍，保持鼓胀感。 */
    val backgroundOvershootLateral: Float get() = backgroundOvershoot * PlayerBackgroundOvershootLateral
    /** 下沉是否正在跑（供背景可见性判定用；与 `isTransitioning` 解耦，收缩态也成立）。 */
    val sinkRunning: Boolean get() = sink.isActive
    val motionOffset get(): Offset {
        val frame = motionFrame
        val linear = playerContainerRect(sourceContainer, hostBounds, frame.morphProgress)
        return Offset(0f, frame.bounds.top - linear.top)
    }
    /** 是否处于**收起方向**（供背景层尾段渐隐判定；与 `containerCornerRadius` 同一个标志）。 */
    val closingDirection: Boolean get() = motionPath.closing

    fun containerCornerRadius(screenRadius: Float): Float {
        // ★★★ 2026-12-14（用户口径**反转**，取代 12-11 十九修）：
        //   用户原话：「下拉播放页时，没有第一时间变成圆角，而是保持了一段距离直角才变」。
        //
        //   旧口径（12-11「下拉时圆角不要变，保持直角」）其实叠了两道延迟：
        //     ① 拖动期 `beginClosingDrag()` 之后 `cachedMotionFrame` 走 `playerClosingDragFrame`，
        //        它把 `morphProgress` **钉在 1**（外壳只整体平移、不下缩）⇒ 本函数读
        //        `morphProgress` 恒得 1 ⇒ `radius` 恒 0 ⇒ **手指拖的整段都是直角**；
        //     ② 松手后 `portraitCornerFreezeWeight` 把 progress 1→0.4 的圆角压成 0→1 倍
        //        ⇒ 还要再拖过 60% 行程圆角才长满。
        //   两条合起来 = 用户看到的「保持了一段距离直角才变」。
        //
        //   新口径（12-15 定稿）：圆角跟**真实进度** `state.progress` 走 —— 拖动期逐帧
        //   跟手、不会被钉在 1；回弹期也一路保持满，直到 progress = 1（完全铺满）那一帧
        //   才归零变直角（[playerCornerReleaseRamp] 的阶跃门控）。
        //     progress < 1 → 满（读作「一动就圆」，且回弹时不会「逐渐变直」）；
        //     progress = 1 → 0（全屏必须直角，否则四角露背景）。
        //   ⇒ 用户 12-15 原话：「我想要的是完全铺满屏幕才瞬间变直角」。
        //
        //   ⚠ 不再按 `portraitCoverOwnedByHost` 分流：那条记忆位管的是「封面由谁绘制 +
        //     渐隐带不动」，与外壳圆角无关；非沉浸路径的同一延迟也一并按新口径修掉。
        val p = state.progress
        val curve = if (motionPath.closing && isTransitioning) {
            playerClosingCornerRadius(sourceContainer.height / 2f, screenRadius, p)
        } else {
            playerContainerCornerRadius(sourceContainer.height / 2f, screenRadius, p)
        }
        return curve * playerCornerReleaseRamp(p)
    }

    // 🔴 2026-11-28（「快速下拉撞到最小收缩态没有下沉」的**根因**）：
    //   原来这里只有 `state.isTransitioning || release.isRunning`，没有 sink。
    //   而「上拉迷你栏 → 中途下拉」这条路径**故意**不走 `release`（不接管关闭动画），
    //   于是 state 动画一结束、release 又从未启动 ⇒ isTransitioning 立刻false
    //   ⇒ `active` 为 false ⇒ 转场渲染器停止绘制 ⇒ 下沉那几帧根本没画出来。
    //   甩得越快，撞到收缩态越早，这道门关得越快 ⇒ 表现成「快速下拉没有下沉」。
    //   ⇒ 把 `sink.isActive` 也算进转场，让下沉期间外壳继续由转场渲染器绘制。
    private val transitioning = derivedStateOf {
        state.isTransitioning || release.isRunning || sink.isActive
    }
    val isTransitioning get() = transitioning.value
    /**
     * 🔴🔴 2026-12-07 R82（用户关键线索）：**不含 sink 的严格转场判据**，口径 = meilox
     * （`PlayerSheetRenderer.kt:194` 的 `state.isTransitioning || release.isRunning`）。
     *
     * 背景：`transitioning` 上面为了「快速下拉撞到收缩态也有下沉」多算了 `sink.isActive`。
     * 但迷你栏把它当 `cancelPressFeedback` 用（`GlassSurface` 内 `interactiveHighlight.cancelPress()`），
     * 于是**整个按压/下沉期间**迷你栏的「按压缩放」（`applyGlassDragScale`：44dp 高 ⇒ lift 4dp
     * ≈ **9%**）被取消，缩回 1.0；而转场层画的玻璃从来不带这个 scale（两边都没有
     * `applyGlassDragScale`）⇒ 两块玻璃的**尺寸差最多 9%** ⇒ 折射采样范围不同 ⇒
     * 用户看到的「缩放大小不一样、折射效果不一样」的跳变。
     *
     * meilox 没有 `sink.isActive` 这一项，按压期间 `isTransitioning` 为 false ⇒ 缩放保留
     * ⇒ 与静态一致 ⇒ 不跳。这里把「取消按压缩放」的判据单独拆出来，两边需求都保住：
     *   · 下沉仍由 [isTransitioning] 驱动（转场渲染器继续画）；
     *   · 按压缩放只在**真正转场**时取消。
     */
    val isTransitioningStrict: Boolean get() = state.isTransitioning || release.isRunning
    var hostBounds by mutableStateOf(Rect.Zero)
        private set
    var miniBounds by mutableStateOf(Rect.Zero)
    var miniContentBounds by mutableStateOf(Rect.Zero)
    var miniTrailingBounds by mutableStateOf(Rect.Zero)
    var miniArtworkBounds by mutableStateOf(Rect.Zero)
    // meilox `com.ljyh.mei.constants.MiniPlayerArtworkCornerRadius`（迷你栏封面圆角，Dp）。
    // melox 侧无此常量；取 8.dp 等效值（迷你栏 48dp 高、封面约 40dp 见方时的常规圆角）。
    var miniArtworkCornerRadius by mutableStateOf(8.dp)
    var fullArtworkBounds by mutableStateOf(Rect.Zero)
    var fullArtworkLayoutSize by mutableStateOf(IntSize.Zero)
    var fullArtworkGeometry by mutableStateOf<(() -> PlayerArtworkGeometry)?>(null)
    var artworkPlaybackScale by mutableStateOf<(() -> Float)?>(null)
    var artworkCornerRadius by mutableStateOf<() -> Dp>({ 12.dp })
    var artworkShadowElevation by mutableStateOf<() -> Dp>({ 16.dp })
    var artworkBackgroundColor by mutableStateOf(Color.Transparent)
    var artworkSourceAvailable by mutableStateOf(false)
    var resolvedCover by mutableStateOf<ResolvedPlayerCover?>(null)
    var videoFrame by mutableStateOf<VideoArtworkFrame?>(null)
    var sharedArtworkEnabled by mutableStateOf(true)
    var portraitFade by mutableStateOf(0f)
    // ★★★ 2026-12-11 十九修（用户口径）：「下拉时，圆角不要变，保持直角；
    //   渐隐带不要动，给一种冻结感」。
    //
    //   `portraitFrozen` = **冻结带**：沉浸封面已经完整放大过，且仍在满开那一段行程里
    //   （progress > 0.90，即下拉前 10%），且本次推进**还没有确定走向收起**
    //   （`targetAnchor != collapsedAnchor` ⇒ 松手仍可能回弹）。
    //
    //   冻结期内（见上方 `containerCornerRadius` 与 init 内 ownership 分支）：
    //     · 外壳圆角恒 0（直角，不卡片化）；
    //     · 封面**继续由宿主绘制**（不交还 overlay）⇒ 上下渐隐带 `meloXPortraitCoverEdgeFade`
    //       一直挂着，不会一拉就消失；
    //     · 宿主侧 `portraitImmersiveP` 钉 1（见 SharedHost 同名注释）⇒ 封面不缩、只跟手下移。
    //
    //   ⚠ 为什么必须限在「前 10% + 未确定收起」这段窄窗口（而不是整段下拉）：
    //     overlay 的飞行几何 = `lerp(满宽, 迷你, 1-exp)`，与宿主的「满宽」在 exp→1 时才逐像素相等。
    //     交还时机离满开越远，交还瞬间的几何差越大（≈ (1-exp) × 0.79 × 满宽）。
    //     · exp > 0.90 交还 ⇒ 差 < 8%，且此时手指在动、眼睛跟手，几乎看不出来；
    //     · 若一路冻结到 exp=0.5 才交还 ⇒ 差 ≈ 40%，就是用户反复报的「跳变到小的」。
    //     ⇒ 10% 是「冻结感」与「交还零跳变」的折中；⛔ 不要再往上/往下随手调，
    //       调大必现交还跳变，调小则 8% 的下拉都盖不住（用户实测的下拉幅度就是 8%）。
    //
    //   ⚠ 由 renderer 自己派生（单一真相源）：宿主只**读**（`sheetLayers.immersiveFrozen`）
    //     用来钉 p / 钉渐隐强度。⛔ 不要让宿主回写这个位（跨模块回写 + snapshotFlow 异步
    //     ⇒ 会出现「宿主已解冻、renderer 还持有封面」的一帧小封面闪烁）。
    private val portraitFrozenState = derivedStateOf(structuralEqualityPolicy()) {
        portraitCoverOwnedByHost &&
            state.progress > 0.90f &&
            state.targetAnchor != collapsedAnchor
    }
    val immersiveFrozen: Boolean get() = portraitFrozenState.value
    var circularArtwork by mutableStateOf(false)
    var miniLayoutCoordinates: LayoutCoordinates? = null
    private var frozenMiniContent: Rect? = null
    private var frozenMiniArtwork: Rect? = null
    private var frozenContainer: Rect? = null
    private var miniPressedBounds = Rect.Zero
    private var openingPressedContainer: Rect? = null
    private val pressRelease = PlayerPressRelease()
    private val pressLight = PlayerPressLight(scope)
    private val pressFraction get() = pressRelease.fraction(state.progress)
    private var pressHighlightSize = Size.Zero

    private var miniPressHighlight = GlassPressHighlight()
    val transitionPressHighlight get() = pressLight.current(state.progress, transitionPressHighlightBounds)
    val transitionPressHighlightBounds get() = playerPressHighlightRect(
        pressHighlightSize,
        containerBounds,
    )
    // ✅ 2026-12-08 R86：R84 的「稳态基准钉 miniBounds」已按用户要求撤回
    //   （实测无效：操作后白带内外差始终 -16px，改前改后逐像素一致）。
    //   现状 = meilox 原文：基准就是 `(frozenContainer ?: sourceContainer).size`。
    val transitionPressLayoutSize get() = (frozenContainer ?: sourceContainer).size
    val collapsedPressHighlight get() =
        if (state.isCollapsed && pressLight.hasCapture) transitionPressHighlight else null

    fun updatePressHighlightPointer(rootPosition: Offset) = pressLight.updatePointer(rootPosition)

    fun updateMiniPressHighlight(bounds: Rect, highlight: GlassPressHighlight) {
        if (!isTransitioning) {
            if (highlight.progress > 0f && pressLight.hasCapture) pressLight.clear()
            // ✅ 2026-12-08 R86：R85 的「press 归零后把 miniPressedBounds 规范成 layout 矩形」
            //   已按用户要求撤回 —— 实测无效（操作后白带内外差仍 -16px，与改前逐像素一致）。
            //   现状 = 原样存 `GlassSurface` 上报的视觉矩形。
            miniPressedBounds = bounds
            miniPressHighlight = highlight
        }
    }

    var miniContentCoordinates: LayoutCoordinates? = null
    var miniTrailingCoordinates: LayoutCoordinates? = null
    var miniArtworkCoordinates: LayoutCoordinates? = null
    var fullArtworkCoordinates: LayoutCoordinates? = null
    val sourceMiniContent get() = openingBounds(
        frozenMiniContent,
        miniLayoutBounds(miniContentCoordinates) ?: miniContentBounds,
    )
    val miniScaleX get() = sourceMiniContent.width / miniContent.size.width.coerceAtLeast(1)
    val miniScaleY get() = sourceMiniContent.height / miniContent.size.height.coerceAtLeast(1)
    private var frozenMiniTrailing: Rect? = null
    val sourceMiniTrailing get() = openingBounds(
        frozenMiniTrailing,
        miniLayoutBounds(miniTrailingCoordinates) ?: miniTrailingBounds,
    )
    val miniTrailingScaleX get() = sourceMiniTrailing.width / miniTrailingContent.size.width.coerceAtLeast(1)
    val miniTrailingScaleY get() = sourceMiniTrailing.height / miniTrailingContent.size.height.coerceAtLeast(1)
    private var frozenTargetArtwork by mutableStateOf<PlayerArtworkGeometry?>(null)
    private val recordedTransitionLayers = PlayerSheetCaptures<GraphicsLayer>()
    private var transitionCaptureActive = false
    private val trailingAnchor = PlayerMiniTrailingAnchor()

    fun trailingAnchorsRight() = trailingAnchor.anchorsRight(state.progress)

    // 🔴🔴🔴 2026-11-27 21:5x（**超出 meilox 的修复**：用户拍板方案 B）
    //
    //   问题（真机逐帧实测，meilox 与 fork 都有）：
    //     收敛期 `updateFrozenBounds` 在 `state.isCollapsed` 时把 `frozenContainer` 置 null
    //     （见该函数 L40x 的说明），于是 `sourceContainer` 退化为直接用 `miniBounds`。
    //     而 `miniBounds` 由迷你栏的 `onGloballyPositioned` 写入 —— 迷你栏本体在转场期
    //     被 `recordPlayerContent(…){ !active && !expanded }` 隐藏绘制、且位置由
    //     `miniAnchor` 驱动，重新参与布局到 `onGloballyPositioned` 回调之间存在**至少一帧**
    //     的空窗 ⇒ `sourceContainer.isUsable()` 为 false
    //     ⇒ `transitionGeometryReady` 翻 false
    //     ⇒ `(active || collapsed) && transitionGeometryReady` 不成立
    //     ⇒ **整层转场玻璃被卸载**，画面只剩位移没有玻璃。
    //     实测证据：
    //       · fork `verify/rf6.mp4`：f243–f246 迷你栏区域锐度恒为 **0.1**（完全无纹理），
    //         而同期 fullDiff 高达 3.8~9.6（画面仍在动）⇒ 玻璃真空期。
    //       · meilox `verify/meilox1.mp4`：1.63–1.84s 内锐度在 **3.2 ↔ 291.9** 之间
    //         至少 3 次归零再重启 ⇒ **meilox 也有这个缺陷**，且更剧烈。
    //   ⇒ meilox 只解决了「玻璃层卸载重建」那一半（`(active || collapsed)` 常驻），
    //     没解决「收敛期玻璃消失」这一半。本处是**超出 meilox 的增强**（用户已拍板）。
    //
    //   修法：给 `sourceContainer` 加「最后一次已知可用值」的兜底缓存 ——
    //     读到时若算出的矩形不可用，就返回上一次可用的那个，而不是把不可用值透传出去。
    //     ⇒ `transitionGeometryReady` 不再因为测量空窗而翻转；
    //     ⇒ 玻璃层在整个收敛期连续存在，不会有真空帧。
    //   ⚠ 缓存**不在 getter 里写**（getter 必须无副作用，否则 Compose 快照读会不一致），
    //     而是在几何真实更新处（`reportMiniBounds` / `updateHost`）主动记录。
    private var lastUsableSourceContainer: Rect? = null
    private var lastUsableSourceHost: Rect = Rect.Zero

    val sourceContainer: Rect
        get() {
            val computed = openingBounds(frozenContainer, miniBounds)
            if (computed.isUsable()) return computed
            // 不可用：回退到同一 hostBounds 下最后一次真实测量到的可用矩形。
            val cached = lastUsableSourceContainer
            return if (cached != null && lastUsableSourceHost == hostBounds) cached else computed
        }

    /** 迷你栏上报自身几何时同步刷新兜底缓存（见上方 `sourceContainer` 的说明）。 */
    fun reportMiniBounds(bounds: Rect) {
        miniBounds = bounds
        // 用与 getter 相同的算法算一次「当前生效的 source」，可用就记为缓存。
        val effective = openingBounds(frozenContainer, bounds)
        if (effective.isUsable()) {
            lastUsableSourceContainer = effective
            lastUsableSourceHost = hostBounds
        }
    }
    val sourceArtwork get() = openingBounds(
        frozenMiniArtwork,
        miniLayoutBounds(miniArtworkCoordinates) ?: miniArtworkBounds,
    )
    private val targetArtworkGeometry get() = frozenTargetArtwork ?: playerArtworkTargetGeometry(
        fullArtworkGeometry?.invoke(),
        hostBounds,
        artworkPlaybackScale?.invoke(),
    ) {
        PlayerArtworkGeometry(fullArtworkCoordinates.visualBounds() ?: fullArtworkBounds, fullArtworkLayoutSize)
    }
    val targetArtwork get() = targetArtworkGeometry.bounds
    val targetArtworkLayoutSize get() = targetArtworkGeometry.layoutSize
    val targetArtworkOpacity get() = targetArtworkGeometry.opacity
    val targetArtworkClipBounds get() = targetArtworkGeometry.clipBounds
    // ★★ 2026-12-10 十修 → 十一修：竖屏打开方向**提前交还封面**（progress ≥ 0.999）。
    //   十修原来是「瞬时判据」，只能覆盖打开方向；十一修已升级成带记忆的
    //   `portraitCoverOwnedByHost`（见下），打开 / 下拉 / 回弹三条路径统一走它。
    //   ⛔ 不要再单独加回一个只看瞬时 progress 的判据：拖拽第一帧就失效。
    // ★★★ 2026-12-10 十一修：竖屏「播放页已完全展开」记忆位。
    //   用户报：「下拉时，渐隐不消失，圆角不回归」。
    //   探针实证（K20 / MELOX-GEO）：拖拽**第一帧** `sharesArtwork` 就翻 true ⇒ 封面被 overlay 的
    //   **冻结满宽图层**接管（宿主 alpha=0）；宿主 `p` 明明已经从 1 回落到 0（探针 anim=0.99→0），
    //   屏幕上一帧都看不见 ⇒ 用户看到的是那张冻结的「满宽 + 直角 + 上下渐隐」图跟着 sheet 走。
    //   ⇒ 一旦竖屏播放页到过 `progress ≥ 0.999`，封面就**归宿主绘制**，直到 sheet 真正收起
    //     （`progress ≤ 0.05`）才复位，下次打开重新交给 overlay 做飞行转场。
    //   ⛔ 不要改成只看瞬时 `progress`：拖拽 1dp 就 < 0.999，会立刻被 overlay 重新接管，缺陷原样复现。
    //   ⛔ 也不要改成看 `targetAnchor`：拖拽一开始锚点就翻 collapsed，同样失效。
    private var portraitCoverOwnedByHost by mutableStateOf(false)
    // ★★ 2026-12-10 十四修：追踪 progress 峰值，用于区分「真关闭」与「顶部回弹」。
    //   关闭方向必须交还 overlay 全程连续 morph（见 init 内说明）；峰值回落即判关闭。
    private var portraitProgressPeak = 0f

    init {
        scope.launch {
            androidx.compose.runtime.snapshotFlow { state.progress }.collect { p ->
                if (hostBounds.height <= hostBounds.width) {
                    // 横屏：用户已认可的观感，一律走 overlay 原口径。
                    portraitCoverOwnedByHost = false
                } else {
                    // ★★★ 2026-12-11 十九修（用户口径）：「下拉时圆角不要变，保持直角；
                    //   渐隐带不要动，给一种冻结感」。
                    //   ⚠ 2026-12-14：「圆角不要变」这半句已被用户反转（下拉要立刻出圆角，
                    //      见 `containerCornerRadius`）。本条现在只剩两层语义 ——
                    //      「冻结带内封面由宿主持有 + 渐隐带不动」，别再按直角口径改圆角。
                    //   冻结带内（`immersiveFrozen`，定义见上方 `portraitFrozenState`）**继续
                    //   由宿主持有封面**，不交还 overlay —— 否则 overlay 不经过宿主的
                    //   `meloXPortraitCoverEdgeFade` ⇒ 一拉渐隐带就整条消失（用户报的点）。
                    //   冻结带外（下拉 >10% 或已确定收起）恢复下方原判据
                    //   （十七修：closeDir + 峰值回落 2% → 交还 overlay 一镜到底）。
                    if (immersiveFrozen) {
                        portraitCoverOwnedByHost = true
                    } else {
                        // 竖屏：峰值为本回合 progress 最高点（每次接近满开时刷新）。
                        if (p >= portraitProgressPeak || p >= 0.999f) portraitProgressPeak = p
                        when {
                            // 到达/接近满开 ⇒ host 接管（十/十一修：打开方向提前交还，避免落定跳变）。
                            p >= 0.999f -> portraitCoverOwnedByHost = true
                            // ★ 十四修：从峰值明显回落 = 真关闭 ⇒ 立即交还 overlay，让它**全程**
                            //   连续 morph 回迷你栏（恢复 cc0955f1~1 一镜到底）。阈值 0.02 滤掉顶部
                            //   微抖：临界阻尼末段在 0.999 附近有 <0.7dp 抖动，不触发交还。
                            //   真关闭时 progress 一路跌到底，overlay 从满宽目标连续插值到迷你 ⇒
                            //   ownership 全程不切换 ⇒ 无淡出 / 无断点 / 无闪。
                            // ★★ 2026-12-11 十七修：加 `closingDirection` 约束——本判据**只对关闭方向**
                            //   生效。原先只看峰值回落，打开方向（上拉→松手→回弹到全屏）途中 progress
                            //   临时回落 >0.02 会被误判成「真关闭」⇒ 封面交还 overlay 跳变到小图。
                            // ★★★ 2026-12-11 十八修：真相在**宿主的记忆位复位**（见
                            //   MeloXIOSNowPlayingSharedHost.kt 同名注释），此处判据恢复十七修版本。
                            //   探针实证（KX / MX18＋MX18H）：下拉 8% 松手回弹时，本判据在 2% 处把封面
                            //   交还 overlay（这是十四修要的一镜到底，**保持**）；问题出在十二修随后
                            //   清了记忆位 ⇒ 回弹落定重播 480ms 放大。修在记忆位那侧，不在这里。
                            portraitCoverOwnedByHost &&
                                closingDirection &&
                                portraitProgressPeak - p > 0.02f -> portraitCoverOwnedByHost = false
                            // 兜底：极小 progress（理论上面已交 overlay）确保复位。
                            p <= 0.05f -> portraitCoverOwnedByHost = false
                        }
                    }
                }
            }
        }
    }

    // Ownership only changes when eligibility changes. Its geometry may read the
    // press-release progress, but endpoint display lists need no per-frame invalidation.
    private val artworkOwnership = derivedStateOf(structuralEqualityPolicy()) {
        isTransitioning && (portraitFade > 0f || !portraitCoverOwnedByHost) && playerSharesArtwork(
            true, sharedArtworkEnabled, artworkSourceAvailable,
            sourceArtwork, targetArtwork, hostBounds,
        )
    }
    val sharesArtwork get() = artworkOwnership.value

    fun flyingArtworkBounds(progress: Float): Rect {
        val artwork = playerContainerAnchoredArtworkRect(sourceArtwork, targetArtwork, sourceContainer, hostBounds, progress)
        return (if (portraitFade > 0f) playerImmersiveFlightRect(artwork, progress) else artwork)
            .translate(motionOffset)
    }

    private fun openingBounds(capturedBounds: Rect?, currentBounds: Rect): Rect = playerMiniTransitionBounds(
        capturedBounds ?: currentBounds,
        frozenContainer,
        openingPressedContainer,
        currentBounds,
        pressFraction,
        state.progress,
    )

    // Both coordinates are inside the same press-transformed glass layer. Relative
    // coordinates cancel that transform; layout sizes never include its scale.
    fun miniLayoutBounds(child: LayoutCoordinates?, container: Rect = miniBounds): Rect? {
        val layout = miniLayoutCoordinates ?: return null
        if (!layout.isAttached || child == null || !child.isAttached) return null
        val offset = layout.localPositionOf(child, Offset.Zero)
        val scaleX = container.width / layout.size.width.coerceAtLeast(1)
        val scaleY = container.height / layout.size.height.coerceAtLeast(1)
        return Rect(
            container.topLeft + Offset(offset.x * scaleX, offset.y * scaleY),
            Size(child.size.width * scaleX, child.size.height * scaleY),
        )
    }

    /** Capture the live pressed geometry before either gesture owner resets its layer. */
    fun prepareTransition() {
        if (frozenContainer != null || !miniBounds.isUsable()) return
        val visualContainer = miniLayoutCoordinates.visualBounds()
        val rawContainer = playerMiniLayoutRect(
            visualContainer,
            miniPressedBounds,
            miniLayoutCoordinates?.size ?: IntSize(miniBounds.width.roundToInt(), miniBounds.height.roundToInt()),
            miniBounds,
        )
        frozenMiniContent = miniLayoutBounds(miniContentCoordinates, rawContainer) ?: miniContentBounds
        frozenMiniTrailing = miniLayoutBounds(miniTrailingCoordinates, rawContainer) ?: miniTrailingBounds
        frozenMiniArtwork = miniLayoutBounds(miniArtworkCoordinates, rawContainer) ?: miniArtworkBounds
        frozenContainer = rawContainer
        openingPressedContainer = if (miniPressedBounds.isUsable()) {
            visualContainer ?: miniPressedBounds.translate(rawContainer.topLeft)
        } else null
        pressRelease.reset()
        pressHighlightSize = (openingPressedContainer ?: rawContainer).size
        pressLight.capture(miniPressHighlight)
        motionGeometryVersion++
    }

    fun releasePressHighlight() = pressLight.release(state.progress, transitionPressHighlightBounds)

    fun updateHost(bounds: Rect, density: Float = 1f) {
        hostDensity = density
        if (bounds == hostBounds) return
        hostBounds = bounds
        // 屏幕/窗口尺寸变了 ⇒ 之前的兜底矩形作废（坐标系已不同）。
        lastUsableSourceContainer = null
        lastUsableSourceHost = Rect.Zero
        frozenContainer = null
        openingPressedContainer = null
        frozenTargetArtwork = null
        frozenMiniContent = null
        frozenMiniTrailing = null
        frozenMiniArtwork = null
    }

    fun updateFrozenBounds() {
        if (!isTransitioning || !state.acceptsPlayerInput) {
            inputFrame = null
            interactingDuringOpen = false
        }
        if (!isTransitioning) {
            closingDrag = false
            interruptedFrame = null
            release.reset()
            motionPath.reset(state.isExpanded, state.progress)
            if (transitionCaptureActive) motionGeometryVersion++
            transitionCaptureActive = false
            trailingAnchor.reset()
            recordedTransitionLayers.clear()
            if (state.isExpanded) {
                pressLight.clear()
                miniPressHighlight = GlassPressHighlight()
                miniPressedBounds = Rect.Zero
                openingPressedContainer = null
            }
            frozenTargetArtwork = null
            // Retain the opening capture only for continuity during an early reversal.
            // A full-player return uses the settled mini-player layout directly.
            if (state.isCollapsed || state.isDismissed) {
                frozenContainer = null
                openingPressedContainer = null
                frozenMiniContent = null
                frozenMiniTrailing = null
                frozenMiniArtwork = null
            }
            pressRelease.reset()
            if (state.isExpanded) pressRelease.update(1f)
        } else {
            if (!transitionCaptureActive) {
                fullContentFrozen = false
                transitionCaptureActive = true
                recordedTransitionLayers.clear()
            }
            pressRelease.update(state.progress)
            prepareTransition()
            val target = targetArtworkGeometry
            if (frozenTargetArtwork == null && target.bounds.isUsable()) {
                frozenTargetArtwork = target
            }
        }
    }

    fun shouldCapture(layer: GraphicsLayer): Boolean =
        // Lyrics keep updating in the full foreground; mini snapshots retain ownership.
        isTransitioning && recordedTransitionLayers.shouldCapture(layer, sharesArtwork, live = layer === fullContent)

    fun updateTransitionFrame() {
        pressRelease.update(state.progress)
    }

    fun markCaptured(layer: GraphicsLayer) {
        recordedTransitionLayers.markCaptured(layer, sharesArtwork)
    }

}

/** Root-space child bounds already contain the Backdrop graphics-layer transform. */
private fun LayoutCoordinates?.visualBounds(): Rect? {
    if (this == null || !isAttached) return null
    return Rect(localToRoot(Offset.Zero), localToRoot(Offset(size.width.toFloat(), size.height.toFloat())))
}

@Composable
internal fun rememberPlayerSheetLayers(state: GlasmioBottomSheetState): PlayerSheetLayers {
    val scope = rememberCoroutineScope()
    val miniHost = rememberGraphicsLayer()
    val mini = rememberGraphicsLayer()
    val miniTrailing = rememberGraphicsLayer()
    val full = rememberGraphicsLayer()
    val layers = remember(state, miniHost, mini, miniTrailing, full, scope) {
        PlayerSheetLayers(state, miniHost, mini, miniTrailing, full, scope)
    }
    DisposableEffect(layers) { onDispose { layers.dispose() } }
    return layers
}

/** Always draw live at rest. Recording is only a source for the shared transition. */
internal fun Modifier.recordPlayerContent(
    layers: PlayerSheetLayers,
    layer: GraphicsLayer,
    warmWhileVisible: Boolean = false,
    warmWhileHidden: Boolean = false,
    freezeDuringTransition: Boolean = false,
    drawInPlace: () -> Boolean,
): Modifier = drawWithContent {
    val visible = drawInPlace()
    // 转场期「提前画好缓存」：fullContent 的 shouldCapture 恒 true（live=true），
    //   转场期每帧都重建整页 display list。开启后：转场第一帧录一次，之后 `frozenSkip`
    //   跳过重录，只靠外层 `drawLayer(fullContent)` 复用纹理。转场结束复位，下次重新录。
    val isFull = layer === layers.fullContent
    // 🔬 2026-12-03（修 inFlight 判据）：用 progress 区间判据实测不成立（22 次 record 只有
    //   5 次 inFlight=true），改为**几何是否逐帧变化**：容器矩形或 morphProgress
    //   与上一帧不同 ⇒ 真正在动。这两个值本来就每帧都读（绘制期），比较成本可忽略。
    val geoBounds = layers.containerBounds
    val geoProgress = layers.motionProgress
    val geometryMoved = layers.motionAnchorProgress.isNaN() ||
        layers.motionAnchorProgress != geoProgress ||
        layers.motionAnchorBounds != geoBounds
    layers.motionAnchorProgress = geoProgress
    layers.motionAnchorBounds = geoBounds
    val moving = geometryMoved || layers.isTransitioning
    if (freezeDuringTransition && isFull && !moving) {
        layers.fullContentFrozen = false
    }
    // Keep the fast recorded path until the first real interaction; then the user's
    // press highlight, pause state and slider feedback must be visible immediately.
    val frozenSkip = freezeDuringTransition && isFull && moving && !layers.interactingDuringOpen &&
        layers.fullContentFrozen && layer.size.width > 0
    if (!frozenSkip && ((warmWhileVisible && visible) ||
            (warmWhileHidden && !visible && !layers.isTransitioning) || layers.shouldCapture(layer))) {
        // 🔬 临时探针（MeloXRecAudit）：谁在什么时候以多大尺寸重新录制。
        layer.record { this@drawWithContent.drawContent() }
        layers.markCaptured(layer)
        if (freezeDuringTransition && isFull) layers.fullContentFrozen = true
    }
    if (visible) {
        if (warmWhileVisible) {
            // The mini player and its first moving frame use the same current display list.
            layer.alpha = 1f
            drawLayer(layer)
        } else {
            drawContent()
        }
    }
}

@Composable
internal fun Modifier.playerArtwork(
    cornerRadius: () -> Dp = { 12.dp },
    circle: Boolean = false,
    shared: Boolean = true,
    portraitFade: Float = 0f,
    shadowElevation: () -> Dp = { 16.dp },
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    geometry: (() -> PlayerArtworkGeometry)? = null,
    playbackScale: (() -> Float)? = null,
): Modifier {
    val layers = LocalPlayerSheet.current ?: return this
    SideEffect {
        layers.sharedArtworkEnabled = shared
        layers.portraitFade = portraitFade
        layers.artworkCornerRadius = cornerRadius
        layers.circularArtwork = circle
        layers.artworkShadowElevation = shadowElevation
        layers.artworkBackgroundColor = backgroundColor
        layers.fullArtworkGeometry = geometry
        layers.artworkPlaybackScale = playbackScale
    }
    DisposableEffect(layers) {
        onDispose {
            layers.portraitFade = 0f
            layers.fullArtworkGeometry = null
            layers.artworkPlaybackScale = null
            layers.fullArtworkCoordinates = null
            layers.fullArtworkBounds = Rect.Zero
            layers.fullArtworkLayoutSize = IntSize.Zero
        }
    }
    return onGloballyPositioned {
        layers.fullArtworkCoordinates = it
        // Preserve the full size and offscreen position of a paged-out cover.
        layers.fullArtworkBounds = it.visualBounds() ?: Rect.Zero
        layers.fullArtworkLayoutSize = it.size
    }
        .drawWithContent {
            // The resident Image owns the painter independently of this draw callback.
            // Endpoint drawing never records a second copy for the shared artwork.
            if (!shared || !layers.sharesArtwork) drawContent()
        }
}

@Composable
private fun Modifier.observePressHighlight(layers: PlayerSheetLayers): Modifier {
    val coordinates = remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onGloballyPositioned { coordinates.value = it }
        .pointerInput(layers) {
            // Observe consumed moves on the existing hit path without claiming the page.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var pointer = down.id
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == pointer } ?: break
                        coordinates.value?.takeIf { it.isAttached }?.let {
                            layers.updatePressHighlightPointer(it.localToRoot(change.position))
                        }
                        val next = event.changes.firstOrNull { it.pressed } ?: break
                        if (!change.pressed) pointer = next.id
                    } while (true)
                } finally {
                    layers.releasePressHighlight()
                }
            }
        }
}

// Opening is not a dismiss gesture. Only the area outside the visible content
// needs a custom drag recognizer. Inside, dispatch to the actual player controls.
internal class OpeningTouch(
    private val layers: PlayerSheetLayers,
    private val view: android.view.View,
) {
    private val config = android.view.ViewConfiguration.get(view.context)
    private val slop = config.scaledTouchSlop.toFloat()
    private val limit = config.scaledMaximumFlingVelocity.toFloat()
    private val state get() = layers.state
    val opening get() = state.acceptsPlayerInput && (!state.isExpanded || layers.isTransitioning || layers.inputFrame != null)
    private val origin = IntArray(2)
    // A single offset for the entire stream: never let spring motion become finger
    // motion or shift the UP off a button. Preserve physical drag distances/velocity.
    var playerOffset: Offset? = null
        private set
    private var tracker: android.view.VelocityTracker? = null
    private var x = 0f
    private var y = 0f
    private var last = 0f
    private var drag = false
    private var blocked = false

    fun cancel() {
        playerOffset = null
        tracker?.recycle()
        tracker = null
        if (drag && state.isDragging) {
            state.cancelDrag()
            layers.endDrag(0f)
        }
        drag = false
    }

    fun dispatch(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            cancel()
            if (!opening) return false
            view.getLocationInWindow(origin)
            playerOffset = layers.inputFrame?.pressOffset(Offset(e.x - origin[0], e.y - origin[1]))
            if (playerOffset != null) {
                layers.interactingDuringOpen = true
                android.util.Log.i("MeloXSheet", "opening: route=player p=${layers.motionProgress}")
                return false
            }
            tracker = android.view.VelocityTracker.obtain()
            x = e.x
            y = e.y
            last = y
            blocked = false
            android.util.Log.i("MeloXSheet", "opening: route=uncovered p=${layers.motionProgress}")
        }
        val velocity = tracker ?: return false
        velocity.addMovement(e)
        if (e.pointerCount > 1 || (!drag && state.targetAnchor != expandedAnchor)) blocked = true
        val dy = e.y - y
        val dx = e.x - x
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (!blocked) {
                if (!drag && kotlin.math.abs(dy) > maxOf(slop, kotlin.math.abs(dx)) && (!state.isExpanded || dy > 0)) {
                    layers.cancelReleaseForInterrupt()
                    layers.prepareTransition()
                    layers.beginClosingDrag()
                    state.beginDrag()
                    drag = true
                    last = y + kotlin.math.sign(dy) * slop
                }
                if (drag && state.isDragging) {
                    state.dispatchRawDelta(e.y - last)
                    last = e.y
                }
            }
            MotionEvent.ACTION_CANCEL -> cancel()
            MotionEvent.ACTION_UP -> {
                if (!blocked && drag && state.isDragging) {
                    velocity.computeCurrentVelocity(1000, limit)
                    layers.releasePressHighlight()
                    state.performFling(-velocity.yVelocity, null)
                    layers.endDrag(velocity.yVelocity)
                    drag = false
                }
                cancel()
            }
        }
        return true
    }
}

@Composable
internal fun Modifier.sheetGestures(
    state: GlasmioBottomSheetState,
    layers: PlayerSheetLayers,
    onHorizontalSwipe: ((HorizontalSwipeDirection) -> Unit)?,
): Modifier {
    // ⛔ 2026-11-25 移植说明：meilox 此函数前半段是**封面左右滑动切歌**
    //   （依赖 `LocalPlayerConnection` / `PlayerTrackSwipeState` / `mediaMetadata`），
    //   属 meilox 业务栈，melox 侧不存在 ⇒ **整段移除**。
    //   保留下方的**竖直开合手势**（slop 认领 + dispatchRawDelta + performFling），
    //   那是迷你栏/播放页开合动画的核心，与 meilox 逐字一致。
    //   @param onHorizontalSwipe 保留形参以维持 `BottomSheet` 签名一致，此处不消费。
    @Suppress("UNUSED_PARAMETER")
    val hapticsUnused = LocalHapticFeedback.current
    return observePressHighlight(layers)
        .pointerInput(state, layers.metadataSwipeActive) {
    if (layers.metadataSwipeActive) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.isConsumed) return@awaitEachGesture
        awaitPointerEvent(PointerEventPass.Main)
        var firstDelta = 0f
        val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
            // A horizontal child keeps events available to native glass feedback.
            // Claim vertical slop only while the sheet still owns this gesture.
            //
            // 🔴🔴🔴 2026-11-28 02:1x（用户要求 2：「进入播放页期间任意时间段都能打断且不卡顿」）
            //
            //   原来这里是 `if (!metadataSwipeActive && !layers.isTransitioning)`：
            //   **转场中（开合动画播放期间）不认领手势** ⇒ 动画播放时按下拖动完全没反应，
            //   必须等动画播完才能操作，这就是「中途打断不了」的直接原因。
            //   ⇒ 去掉 `!layers.isTransitioning`：转场期也认领，随后
            //     `state.beginDrag()` 会 `motionJob?.cancel()` 把正在跑的弹簧动画就地取消，
            //     并从**当前** `value` 接管 ⇒ 任意时刻按下即接管，无跳变、无卡顿。
            //   ⚠ 不会吞掉迷你栏上的点击：本回调只在**越过 touch slop** 时才
            //     `change.consume()`；未越过 slop 的点击照常落到下层的播放/下一首按钮
            //     （此前实测过的「点击失效」是把整个 pointerInput 放到更低 z 序造成的，
            //      与这里的 slop 门控无关）。
            if (!layers.metadataSwipeActive) {
                // 🔴🔴🔴 2026-12-16（用户：「播放页上滑，页面也跟着上滑露出背景，关掉播放页面上滑」）：
                //   展开稳态下**只认下拉**（关闭方向）。上滑一律不认领。
                //
                //   为什么会「页面跟手上移 + 底部露出底栏」：一旦认领（`change.consume()`），
                //   下面就会 `beginClosingDrag()` + `prepareTransition()` + `state.beginDrag()`，
                //   `isTransitioning` 立刻变 true ⇒ 播放页离开「展开稳态」⇒
                //   `MeloXChromeOcclusionGate` 的底栏零绘制掐除失效 ⇒ 底栏从下面画出来，
                //   而 sheet 的 `value` 被 `sheetDragValue` 夹在 expandedBound ⇒ 内容不动、
                //   只有底部多出一截底栏 ⇒ 观感就是「页面跟着上滑，露出背景」。松手
                //   `performFling` 落回 expanded ⇒ 底栏又被掐掉 = 「回弹」。
                //
                //   ⇒ 不 consume 时 `awaitVerticalTouchSlopOrCancellation` 会继续等待
                //     （它每帧都会回调、只有 consume 才算认领），最终 ACTION_UP 返回 null ⇒
                //     `return@awaitEachGesture`，全程零副作用：不 beginDrag、不进转场态、
                //     底栏不动、页面不动。
                //   ⚠ 只拦**展开态 + 上滑**（`overSlop < 0`）。下拉关闭、迷你栏上拉打开、
                //     转场期打断这三条路径一个字不变。
                if (!(state.isExpanded && overSlop < 0f)) {
                    firstDelta = overSlop
                    change.consume()
                }
            }
        } ?: return@awaitEachGesture
        val tracker = VelocityTracker()
        tracker.addPointerInputChange(start)
        // 打断正在播放的松手回弹（`PlayerSheetRelease` 自己跑 morph/top 两根弹簧，
        // 与 state 的动画并行）。不取消的话，它会在后台继续把几何推向旧目标，
        // 与用户刚拖出来的 value 打架 ⇒ 表现为"打断后卡一手/回弹异常"。
        layers.cancelReleaseForInterrupt()
        layers.prepareTransition()
        val dragStartedExpanded = state.isExpanded
        layers.beginClosingDrag()
        state.beginDrag()
        state.dispatchRawDelta(firstDelta)
        var completed = false
        try {
            val released = verticalDrag(start.id) { change ->
                tracker.addPointerInputChange(change)
                state.dispatchRawDelta(change.positionChange().y)
                change.consume()
            }
            if (released) {
                completed = true
                layers.releasePressHighlight()
                val velocityY = tracker.calculateVelocity().y
                val preTarget = state.targetAnchor
                state.performFling(-velocityY, null)
                layers.endDrag(velocityY)
                // 🔬 探针：看清触发条件每一环的真实值
                android.util.Log.i(
                    "MeloXSink",
                    "RELEASE vy=$velocityY startedExpanded=$dragStartedExpanded " +
                        "preTarget=$preTarget postTarget=${state.targetAnchor} " +
                        "progress=${state.progress} expandedAnchor=$expandedAnchor",
                )
                // 「上拉迷你栏 → 中途下拉 → 松手」：只给下沉，不接管关闭动画。
                // 用**起手时**的状态判定（不是松手时）：从迷你栏起拉、最后落回关闭方向的，
                // 就是这条路径；从完整播放页起拖的关闭不触发 ⇒ 那条路径一个字都不变。
                if (!dragStartedExpanded && state.targetAnchor != expandedAnchor && velocityY > 0f) {
                    layers.playSink(velocityY)
                }
            }
        } finally {
            if (!completed) {
                layers.releasePressHighlight()
                state.cancelDrag()
                layers.endDrag(0f)
            }
        }
    }
}

}

/** Clip hidden controls' hit testing as well as their drawing; consuming a down is too late
 * to pass it to a sibling page underneath the player. Existing drag streams stay attached.
 */
@Composable
private fun Modifier.clipPlayerRecordingHost(
    layers: PlayerSheetLayers,
    expandedCornerRadius: Float,
    logicalPlayerInput: Boolean = false,
): Modifier {
    val origin = remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin.value = it.positionInRoot() }
        .graphicsLayer {
            // Canvas already clips the drawn frame. An opening press was hit-tested
            // against it in window space; don't clip its mapped local coordinates again.
            clip = layers.isTransitioning && !logicalPlayerInput
            if (clip) {
                val bounds = layers.containerBounds
                    .translate(-origin.value)
                val radius = layers.containerCornerRadius(expandedCornerRadius)
                // The visible shell keeps its continuous corners in the tiled Canvas.
                // A native rounded outline avoids a full-screen path mask while keeping
                // hidden controls from intercepting touches in the exposed page corners.
                shape = object : Shape {
                    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
                        Outline.Rounded(RoundRect(bounds, CornerRadius(radius)))
                }
            }
        }
}

private class PlayerHitShape(private val bounds: Rect, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        if (bounds.isEmpty) return Outline.Rectangle(Rect.Zero)
        val outline = ContinuousRoundedRectangle(with(density) { radius.toDp() })
            .createOutline(bounds.size, layoutDirection, density)
        return Outline.Generic(Path().apply {
            when (outline) {
                is Outline.Rectangle -> addRect(outline.rect)
                is Outline.Rounded -> addRoundRect(outline.roundRect)
                is Outline.Generic -> addPath(outline.path)
            }
            translate(bounds.topLeft)
        })
    }
}

/** Clip the retained mesh background to the moving player shell. */
private fun Modifier.clipPlayerBackground(
    layers: PlayerSheetLayers,
    expandedCornerRadius: Float,
    translateContent: Boolean = true,
): Modifier = graphicsLayer {
    // Bound the full-screen background layer to the visible shell during motion.
    // The tiled draw clip below keeps the exact corners without a full-screen path mask.
    val offset = if (translateContent) layers.backgroundOffset else Offset.Zero
    translationX = offset.x
    translationY = offset.y
    // 下沉期间也必须裁剪（否则外扩矩形不生效，背景按全屏画）。`isTransitioning` 已含
    // `sink.isActive`，这里显式 || 一次，避免 derivedStateOf 时序导致的漏帧。
    clip = layers.isTransitioning || layers.sinkRunning
    if (clip) {
        val bounds = layers.backgroundClipBounds()
            .translate(-layers.hostBounds.topLeft - offset)
        shape = object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
                Outline.Rectangle(bounds)
        }
    }
}.drawWithCache {
    if (!layers.isTransitioning && !layers.sinkRunning) {
        onDrawWithContent { drawContent() }
    } else {
        val offset = if (translateContent) layers.backgroundOffset else Offset.Zero
        val bounds = layers.backgroundClipBounds()
            .translate(-layers.hostBounds.topLeft - offset)
        val radius = layers.containerCornerRadius(expandedCornerRadius)
        val shape = ContinuousRoundedRectangle(radius.toDp())
        val outline = PlayerHitShape(bounds, radius).createOutline(size, layoutDirection, this)
        val path = (outline as? Outline.Generic)?.path
        onDrawWithContent {
            if (path != null) {
                clipGlassShape(bounds, radius, shape, path) { this@onDrawWithContent.drawContent() }
            }
        }
    }
}

/**
 * 背景页的裁剪矩形 = 外壳矩形 + 过冲外扩（[PlayerSheetLayers.backgroundOvershoot]）。
 * 外扩量与迷你栏下沉共用同一条时间线，下沉归零时这里自然回到 [PlayerSheetLayers.containerBounds]。
 */
private fun PlayerSheetLayers.backgroundClipBounds(): Rect {
    val outer = backgroundOvershoot
    if (outer <= 0f) return containerBounds
    val lateral = backgroundOvershootLateral
    if (outer > 0.5f) {
        android.util.Log.i("MeloXSink", "BG overshoot=$outer lateral=$lateral")
    }
    return Rect(
        containerBounds.left - lateral,
        containerBounds.top - lateral,
        containerBounds.right + lateral,
        containerBounds.bottom + outer,
    )
}

@Composable
fun BottomSheet(
    state: GlasmioBottomSheetState,
    modifier: Modifier = Modifier,
    collapsedDragOffset: () -> Dp = { 0.dp },
    collapsedDragHeight: Dp = 0.dp,
    topDragHeight: Dp = 0.dp,
    // 🔴 2026-12-09（用户：「引导界面点登录网易云后，登录界面会出现迷你栏」）：
    //   迷你栏实体（collapsedContent）原本只由 `!dismissed || onDismiss == null` 门控，
    //   与底栏 chrome 是两条独立渲染路径。引导流程 finishOnboarding() 把 onboardingPage
    //   置 -1 并立即 launchNeteaseLogin() ⇒ 主 UI 开始渲染，登录详情页盖在上面，而
    //   hasMedia 被 Service 的 restorePersistedQueue（冷启动恢复上次队列）填成 true ⇒
    //   迷你栏跟着露出来，底栏却因为登录页不在 pageKeepsChrome 白名单而不出现 ——
    //   两条路径行为不一致。⇒ 加本参数：调用方在「登录详情页打开 OR 引导页期间」置 true，
    //   迷你栏实体不挂载，与底栏语义对齐。默认 false，不影响其它调用方与展开态播放页。
    hideMiniBar: Boolean = false,
    // 🔴🔴 2026-12-12（用户：「选左，放在左半屏；选右，放在右半屏。底栏也这样修复」）：
    //   横屏分屏 + 底栏在底部档时，迷你栏由本函数这个 collapsedContent 宿主 Box 绘制。
    //   ⚠ **不能**把宽度/对齐加在这个宿主 Box 上：实测（K20 截图）玻璃整块消失、
    //     只剩文字浮在列表上 —— 与 `MeiloxMiniPlayer` 内记录的 GlassSurface
    //     「测量上下文改变 ⇒ 玻璃不画」是同一个陷阱。
    //   ⇒ 宽度/贴边改由调用方在 collapsedContent 里挂到迷你栏**自己的 modifier** 上
    //     （BoxScope 内 `align` + `width`，不新增 Box）。
    // ✅ 2026-11-25 22:5x：`transitionBackdrop` 已**恢复** —— glasmio 升级到 v0.1.4 后
    //   转场玻璃渲染层可以编译了（见 `PlayerSheetGlassMorphRenderer.kt` 的降级说明）。
    transitionBackdrop: Backdrop,
    onDismiss: (() -> Unit)? = null,
    onHorizontalSwipe: ((HorizontalSwipeDirection) -> Unit)? = null,
    backgroundContent: @Composable BoxScope.() -> Unit = {},
    collapsedContent: @Composable BoxScope.(Modifier) -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val layers = checkNotNull(LocalPlayerSheet.current)
    // meilox `rememberDeviceInfo().isLandscape`；melox 侧直接用 LocalConfiguration 判断。
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // 🔴🔴🔴 2026-11-27（**迷你栏上拉跟手 + 橡皮筋的前提**）：
    //   原先 `active` 只在 `layers.isTransitioning`（转场中）为真 ⇒ 收起稳态（迷你栏）
    //   时**根本没有 input surface**，`sheetGestures` 不在树里 ⇒ 在迷你栏上慢速上拉
    //   完全没反应，只能靠迷你栏自身的 clickable「点一下打开」（用户会感觉不到跟手）。
    //   meilox 的迷你栏是真实内容节点、一直挂着 `collapsedContent(Modifier.sheetGestures(...))`，
    //   而 fork 常驻宿主后 `collapsedContent` 降级成纯录制源（不参与命中测试）。
    //   ⇒ 让手势层在「非展开稳态」也存在（= 收起 / 转场中），尺寸仍跟随
    //     `layers.containerBounds`（收起态就是迷你栏矩形），所以命中的正是迷你栏本体。
    //   ⚠ 不会吞掉迷你栏上的点击：`sheetGestures` 只在**越过 touch slop** 时才
    //     `change.consume()`，点击（未达 slop）不消费，照常落到下层的播放/下一首按钮。
    // 🔬 重组探针：BottomSheet 主 scope 每次重组打一条。若转场期每帧都打 ⇒ sheet 主 scope
    //   在逐帧重组并重跑 content lambda（拖累 SharedHost）；若不打而 content-lambda/shared-host
    androidx.compose.runtime.SideEffect {
    }
    val active by remember(layers) { derivedStateOf { layers.isTransitioning } }
    // 🔴🔴🔴 2026-11-27（**迷你栏上拉跟手 + 橡皮筋的前提**）：
    //   原先 input surface 只在 `active`（= 转场中）时存在 ⇒ 收起稳态（迷你栏）**完全没有
    //   手势层**，在迷你栏上慢速上拉毫无反应，只能靠迷你栏自身 clickable「点一下打开」
    //   （用户会感觉不到跟手，橡皮筋也无从体验）。
    //   meilox 的迷你栏是真实内容节点、一直挂着 `collapsedContent(Modifier.sheetGestures(...))`；
    //   fork 常驻宿主后 `collapsedContent` 降级成纯录制源、不参与命中测试 ⇒ 少了这一层。
    //   ⇒ 只放宽 **input surface** 的判据到「非展开稳态」（收起 / 转场中），
    //     `active` 本身保持严格（它同时门控 Canvas 重放与转场玻璃，放宽会双影/多画）。
    //   ⚠ 不会吞掉迷你栏上的点击：`sheetGestures` 只在**越过 touch slop** 时才 consume，
    //     未达 slop 的点击照常落到下层的播放 / 下一首 / 展开点击。
    val playerInput by remember(state) { derivedStateOf { state.acceptsPlayerInput } }
    val expanded by remember(layers) { derivedStateOf { state.isExpanded && !layers.isTransitioning } }
    val collapsed by remember(state) { derivedStateOf { state.isCollapsed } }
    val dismissed by remember(state) { derivedStateOf { state.isDismissed } }
    // The hidden mini host stays at the collapsed anchor through normal player
    // motion. Preserve live relocation/dismiss offsets without placing it every frame.
    val miniAnchor by remember(state) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (state.progress == 0f && !state.isDragging) state.value else state.collapsedBound
        }
    }
    val transitionGeometryReady by remember(layers) {
        derivedStateOf { layers.hostBounds.isUsable() && layers.sourceContainer.isUsable() }
    }
    val materialDark = LocalMiniPlayerAppearance.current ?: LocalGlassColors.current.isDark
    // ✅ 2026-11-25 22:5x **恢复 meilox 的转场玻璃渲染层**（原本因 glasmio 缺 API 被降级跳过）。
    //   详见 `PlayerSheetGlassMorphRenderer.kt` 顶部说明：two-rate 光学阶段是 meilox 私有 API，
    //   已降级为恒 null；其余（native material / highlight / 折射 / 阴影）与 meilox 一致。
    val transitionGlassRenderer = rememberPlayerTransitionGlassRenderer(
        backdrop = transitionBackdrop,
        active = active && transitionGeometryReady,
        isDark = materialDark,
    )
    val expandedCornerRadius = rememberPlayerScreenCornerRadius(layers.hostBounds)
    SideEffect { layers.updateFrozenBounds() }
    // ✅ 2026-12-08 R86：R84 加的「转场一翻 false 就补清冻结基准」（LaunchedEffect）已按用户
    //   要求撤回 —— 实测无效（操作后白带内外差仍 -16px，与改前逐像素一致）。
    //   现状 = 只保留原有 `SideEffect`（每次重组跑一次），与 meilox 同构。

    // 🔴 2026-12-04：系统返回手势（侧滑 / 金刚键）收起播放页 + 跟手可打断。
    //   与手指上滑关闭走**同一条路径**（`beginClosingDrag` / `state.beginDrag` / `dispatchRawDelta`
    //   / `performFling`），保证视觉、打断、回弹与既有手势逐字一致，不新造动画。
    //   · 手机系统返回（Android 14+ 预测返回）→ 侧滑跟手把 sheet 从展开拉回收起；
    //   · 手势提交 → performFling 收起；中途取消 → cancelDrag 回弹；
    //   · 金刚键 / 无预测返回的按键 → 普通 BackHandler 走 layers::collapse。
    //   MeloXApp 的外层退出 handler 已在播放页非收起态让路（见 MeloXApp L1537），
    //   因此这里的返回不会再被「再按一次退出」抢走。
    var backInProgress by remember { mutableStateOf(false) }
    val hostDensityForBack = LocalDensity.current.density
    // 🔴🔴 2026-12-15（用户：艺人页里进播放页，第一下系统返回先退艺人页、第二下才收播放页）：
    //
    //   根因 = `OnBackPressedDispatcher` **按注册顺序逆序派发**（后 add 的 callback 先收事件），
    //   而 Compose 的 `BackHandler` / `PredictiveBackHandler` 的 `DisposableEffect`
    //   key 只有 `dispatcher + lifecycleOwner` —— `enabled` 走 `SideEffect { isEnabled }`
    //   **不重排**。于是顺序永远等于「首次组合顺序」：
    //   · 本宿主（`MeloXIOSNowPlayingSharedHost` → 这里）常驻组合，注册位置在整棵页面树**之前**；
    //   · 内嵌页容器（`MeloXListDetailLayout.AdaptiveActivityPage`）的 `PredictiveBackHandler`
    //     在 `shown` false→true 换 AnimatedContent 内容时**重新注册** ⇒ 被 append 到 dispatcher
    //     末尾 ⇒ 页面反而抢在播放页前面。
    //   ⇒ 真机表现：页面（艺人页）＋ 播放页叠着时，第一次返回被页面吃掉。
    //
    //   修法：播放页每次「展开」后把这三个返回处理**重建一次**（`key(epoch)`），
    //   迫使它们重新 `addCallback` 到 dispatcher 末尾 ⇒ 展开的播放页永远压在当前页之上先收返回。
    //   ⚠ 只在 `expanded` 变 true 时递增：收起态**不抢**，否则迷你栏态会把根级
    //     「再按一次退出」整段吃掉（2026-11-27 那个老 bug 会复现）。
    //   ⚠ 用 `expanded` 而不是 `!collapsed`：转场中 `expanded` 还是 false，
    //     不会在手势中途重建回调。
    var backHandlerEpoch by remember { mutableIntStateOf(0) }
    LaunchedEffect(expanded) {
        if (expanded) backHandlerEpoch++
    }
    key(backHandlerEpoch) {
        PredictiveBackHandler(enabled = expanded && !backInProgress) { events ->
            backInProgress = true
            // 与 `sheetGestures` 起手完全一致：取消松手回弹 + 准备转场 + 接管外壳几何。
            layers.cancelReleaseForInterrupt()
            layers.prepareTransition()
            layers.beginClosingDrag()
            state.beginDrag()
            var lastApplied = state.progress
            try {
                events.collect { event ->
                    // event.progress: 0→1（手势提交方向）。sheet.progress 1=展开、0=收起。
                    // 目标 progress = 1 - event.progress；用增量喂给既有拖拽路径。
                    val target = 1f - event.progress.coerceIn(0f, 1f)
                    val deltaProgress = target - lastApplied
                    lastApplied = target
                    val spanPx = (state.expandedBound.value - state.collapsedBound.value) * hostDensityForBack
                    state.dispatchRawDelta(-deltaProgress * spanPx)
                }
                // 手势提交：按接近收起的速度收尾，复用既有 fling 收起路径。
                val velocityY = 1200f
                state.performFling(-velocityY, null)
                layers.endDrag(velocityY)
            } catch (_: CancellationException) {
                // 手势中途取消：回弹到展开（与手指拖到一半松手回弹同一条路径）。
                state.cancelDrag()
                layers.endDrag(0f)
            } finally {
                backInProgress = false
            }
        }
        // 预测返回进行中吞掉返回事件；非进行中走普通收起。
        BackHandler(enabled = backInProgress) { }
        BackHandler(enabled = !backInProgress && (active || (!collapsed && !dismissed)), onBack = layers::collapse)
    }

    val hostDensity = LocalDensity.current.density
    Box(modifier.fillMaxSize().onGloballyPositioned { layers.updateHost(it.boundsInRoot(), hostDensity) }) {
        // 🔴 2026-12-09：`hideMiniBar` 优先门控——登录详情页 / 引导页期间迷你栏实体不挂载
        //   （与底栏 chrome 语义对齐，见签名处注释）。`hideMiniBar` 只压迷你栏本体，
        //   不影响 `content`（展开态播放页）与转场玻璃。
        if (!hideMiniBar && (!dismissed || onDismiss == null)) {
            // ⛔ 2026-11-27 23:5x **交叉淡化方案已撤销**（用户实测：「交接感太明显了」）。
            //   试过的做法：在收起末段让转场玻璃 alpha 1→0、底栏迷你栏 alpha 0→1，
            //   两层在窗口内同时可见 ⇒ 玻璃来源渐变。
            //   实测问题：两层同时绘制会出现**双影 + 亮度叠加**，比硬切更容易被看见
            //   —— 硬切是"一瞬间换掉"，交叉淡化是"持续几百毫秒的两层重影"。
            //   ⇒ 恢复硬切（= meilox 原样）。
            //   剩余的"收尾一瞬间玻璃质感变化"是**两条玻璃管线不同**的固有效果
            //   （转场 = `renderScale 0.5` 降采样 morph 采样器 + 固定 `blurRadius 5.dp`；
            //    底栏 = glasmio 原生全分辨率 `GlassSurface`）；meilox 同样存在。
            //   要彻底消除只能统一玻璃来源，那会推翻"迷你栏用底栏原生玻璃"的既定口径。
            //
            // 🔴🔴 2026-12-07 R64（用户选定「统一玻璃来源」，本条注释以上口径已被推翻）：
            //   改为**一条管线**：转场玻璃层常驻绘制（收缩稳态也画），且**画在迷你栏内容之下**。
            //   迷你栏那一侧不再自绘玻璃（见 `MeiloxMiniPlayer` 的 `unifiedGlassOwner` 分支）。
            //   依据（真机 60fps 三组消融，见 `PlayerTransitionGlass` 的 `unifiedGlassOwner` kdoc）：
            //     整块变化只在"转场层停画"那一帧出现，关掉转场层 ⇒ 0 帧整块变化。
            // ✅ 2026-12-07 R72：`unifiedGlassOwner` 已删除 ——
            //   实测（K20 跑 meilox 本身）证明本层在稳态绘制既非必要也无法与迷你栏材质对齐
            //   （转场层比底栏亮 13 级，且在其 Canvas 内叠色压不暗）。
            //   现在与 meilox 同构：稳态不画（只 `prepare`/`warmUpOnce` 预热），
            //   稳态玻璃由 `collapsedContent` 里迷你栏自己的 `GlassSurface` 负责。
            Box(
                Modifier.align(Alignment.TopCenter)
                    .height(if (collapsedDragHeight > 0.dp) collapsedDragHeight else state.collapsedBound)
                    .offset {
                        IntOffset(0, (state.expandedBound - miniAnchor + collapsedDragOffset()).roundToPx())
                    }
                    .clipPlayerRecordingHost(layers, expandedCornerRadius)
                    .then(if (active || expanded) Modifier.clearAndSetSemantics { } else Modifier)
                    // 🔴🔴🔴 2026-12-09（用户：「迷你栏还是跳变出现」）：还原 meilox 原文。
                    //   根因不在本判据，而在 GlasmioBottomSheetState.isTransitioning 被 fork 多加
                    //   了 `|| value < collapsedBound - 0.5.dp`（已还原）。判据回到原版后，
                    //   dismissed→collapsed 期间 active=false ⇒ 本体逐帧绘制 ⇒ 丝滑上移。
                    // While transitioning the mini row is drawn by the shared canvas.
                    // Bring back only its real glass under that row before settling.
                    .graphicsLayer {
                        alpha = if (active) miniGlassHandoff(layers.motionProgress) else 1f
                    }
                    .recordPlayerContent(layers, layers.miniHost) {
                        !expanded && (!active || layers.motionProgress < .085f)
                    },
            ) {
                // Bind input to the glass itself so its empty margins stay transparent
                // to navigation hits without clipping press deformation or shadows.
                collapsedContent(Modifier.sheetGestures(state, layers, onHorizontalSwipe))
            }
            // ✅ 2026-12-07 R81：**顺序恢复 meilox 原文**（转场玻璃层画在 `collapsedContent`
            //   之后 = 之上）。R77–R80 的统一玻璃来源（本层在稳态也画、并置于迷你栏之下）
            //   已被用户撤销：它虽然消掉了交接跳变，但让上拉/下拉时玻璃进度与文字不同步、
            //   且用力下拉的额外下沉只有文字与控件跟随、玻璃不跟随。
            //   ⇒ 回到 meilox 同构：本层只在 `active` 期绘制，稳态玻璃由迷你栏 `GlassSurface` 负责。
            if ((active || collapsed) && transitionGeometryReady) {
                PlayerTransitionGlass(
                    layers = layers,
                    renderer = transitionGlassRenderer,
                    expandedCornerRadius = expandedCornerRadius,
                    active = active,
                )
            }
        }
        // ✅ 2026-11-25 22:5x：**恢复** meilox 的转场玻璃层（原为 `if (false)` 占位）。
        //   Draw transition glass below the mesh background. The background's alpha reveals
        //   this glass during motion without tinting the fully expanded player background.
        //   ⚠ 这正是修复「收起到迷你栏时只剩空玻璃壳 / 播放页 alpha=0 瞬关」的关键一层：
        //     它把录制的画面在 sheet 自己的 Canvas 里重放出来，所以 content 即使不可见，
        //     转场过程依然有画面。
        // 🔴🔴 2026-11-26 01:0x（最终定案，经两轮真机反证）：
        //   本层**只在真正转场时（active）绘制**。原因链：
        //   ① 迷你栏最终**移回底栏 slot**（melox 原生位置）—— 那里它自带完整玻璃，
        //      且用的是与底栏同源的渲染路径 ⇒ 材质/宽度/控件与底栏 100% 一致（用户诉求 1/2/3）。
        //   ② `collapsedContent` 只留**录制源**（不显示），供转场期 `miniContent` 重放。
        //   ③ 若在收起稳态也画本层，会与底栏 slot 的迷你栏**重叠**成一团
        //      （已验证：`verify/fix_home.png` 里玻璃消失、`verify/v_collapsed.png` 里材质发白）。
        //   ⇒ 稳态玻璃由迷你栏自己负责；本层只负责转场期的折射 + 内容重放。
        // 🔴 2026-11-27（用户：「修复迷你栏有时候在返回时，玻璃折射效果跳变」）：
        //   原条件 `(active || collapsed) && transitionGeometryReady` 与 meilox 逐字一致，
        //   但**本 fork 的稳态玻璃已经不由这一层负责**：
        //     · meilox：`collapsedContent` 是真实迷你栏节点 ⇒ 玻璃由它画，
        //       本层在 collapsed 期只跑 `renderer.prepare(...)`（不可见的热身）。
        //     · fork：`collapsedContent` 已降级成纯录制源（不参与绘制），稳态玻璃由
        //       **底栏 slot 里的迷你栏**自己画（见上面 `recordPlayerContent` 的注释）。
        //   ⇒ 于是 collapsed 期有两套玻璃逻辑并存：底栏那份真玻璃 + 本层每帧 `prepare`。
        //     而 `transitionGeometryReady` 依赖 `sourceContainer.isUsable()`，
        //     它在结束时序里会短暂翻转 ⇒ 本 Canvas 时有时无、渲染器内部状态被反复重置
        //     ⇒ 用户看到的「返回时玻璃折射跳变」。
        //   ⇒ fork 里**只在真正转场期**挂这一层（与本文档 L786-793 早已声明的设计一致）。
        //     稳态预热交给底栏 slot 的迷你栏本身，不需要这里再 prepare 一遍。
        //
        // 🔴🔴🔴 2026-11-27 17:5x（**推翻上面这条"只在转场期挂"的结论 —— 它才是
        //   「迷你栏返回时玻璃折射跳变一直存在」的真正根因**）：
        //   用户复述：「这个问题一直存在，只不过你之前没修好」。真机实测 + 逐帧数据
        //   （`verify/rf2.mp4`，720x1584 录屏，逐帧锐度/亮度/diff）显示收敛期存在
        //   **交替帧跳变**：f212(0.19 平静) / f215(9.16 剧变) 这种「一帧静一帧动」的
        //   锯齿，一直持续到弹簧彻底落定（≈3.55s）才消失。
        //
        //   机制（三条链，缺一不可）：
        //     ① `isTransitioning` 的判据带 0.5dp 容差
        //        （`GlasmioBottomSheetState.isTransitioning`：`value > collapsedBound ||
        //        value < collapsedBound - 0.5.dp`）。当时收起方向用了 ζ=0.88 的欠阻尼
        //        spring，收敛期 `value` 会在 `collapsedBound` 附近来回穿越那 0.5dp
        //        ⇒ **`active` 逐帧翻转**。
        //        ⛔ 2026-11-28 13:3x：欠阻尼已随「fork 私有过冲几何」一起删除，
        //        现在两侧都是 ζ=1，`value` 不再越过 collapsedBound ⇒ 该翻转源已消失；
        //        但下面的「永不卸载」口径仍然要保留（兼容 release 弹簧与打断路径）。
        //     ② 本层若被 `active &&` 门控 ⇒ 每翻一次就**整棵 Composable 卸载/重挂**：
        //        卸载触发 `rememberPlayerSheetGlassMorphRenderer` 的
        //        `DisposableEffect(renderer) { onDispose { renderer.release() } }`
        //        ⇒ 5 个 GraphicsLayer(source/refracted/material/atlasProducer/atlasBacking)
        //        全部释放；重挂时又把 `DisposableEffect(renderer, active)` 里的
        //        `renderer.invalidateRecording()` 跑一遍 ⇒ 录制缓存清空
        //        ⇒ **每轮重建的首帧都是冷启动的折射/模糊采样** = 肉眼可见的折射跳变。
        //     ③ `!active && !expanded` 又同时门控着 miniHost 的可见性
        //        ⇒ 交替帧在「转场玻璃回放」与「底栏真玻璃」之间来回切 ⇒ 跳变更明显。
        //
        //   meilox 的条件是 `(active || collapsed) && transitionGeometryReady`：**永不卸载**，
        //   `active` 只控制内部 `if (active) draw() else renderer.prepare(...)`
        //   （见 `PlayerTransitionGlass.kt` L331-332）⇒ renderer 的 GraphicsLayer 生命周期
        //   完整跨越整次开合，折射采样始终有热历史。
        //   ⚠ 之前担心「collapsed 期也挂会与底栏迷你栏重叠」是**误判**：`prepare()`
        //     （`PlayerTransitionGlass.kt` L111-124）只往 `preparation` layer 里录制、
        //     **不提交任何像素到屏幕** ⇒ 不会重叠。当年那次"重叠成一团"是把
        //     **下方重放 Canvas**（L870 附近，没有 active 保护）的条件也一起放宽造成的双影，
        //     两处内部保护完全不同，必须分开对待：
        //       · 本层：`(active || collapsed)` —— 永不卸载，collapsed 期只热身
        //       · 重放 Canvas：`active` —— 保持严格，否则双影
        //   ⇒ 逐字恢复 meilox 口径（同时消除 `active` 翻转带来的卸载重建）。
        // 2026-11-30 23:4x：此处原有「全屏诊断 Canvas」（`alpha=0.01f`，无条件每帧绘制）
        //   只为 `MeloXGlassGate` 日志服务。它是一层常驻全屏绘制，meilox 没有这一层，
        //   属于纯开销 ⇒ 已删除。以后要逐帧取证请用 `SideEffect`/快照或在 `active`
        //   分支内临时加，不要再挂常驻 Canvas。
        // Place both endpoints before takeover so the first drag does not own their
        // initial layout and display-list preparation. Hidden mesh frames stay stopped.
        // 🔴🔴 2026-12-07 R73（用户：收起时「玻璃透的背景往中间缩」，发生在**落定后的瞬间**）：
        //   本 Box 被 `clipPlayerBackground` 裁在**面板轮廓内**，而 alpha 在 `active` 期间恒为 1
        //   ⇒ 整个收起过程，面板里显示的是**播放页的模糊封面**；
        //   落定帧 `active` 翻 false，alpha 一步 **1 → 0**
        //   ⇒ 面板内那块背景整块消失，露出下层转场玻璃（折射的是首页）
        //   ⇒ 观感就是「玻璃里的背景突然换了尺度 / 往中间缩了一下」。
        //   真机对照（r73 逐帧 106→119）：f114 仍是播放页大封面，f115 一帧换成首页暖色，
        //   与 alpha 由 1 翻 0 的那一帧完全重合。
        //   修法：**只在收起方向的最后 13%**（p 0.15→0，smoothstep）让背景随进度渐隐，
        //   与下层玻璃的显现连续；p≥0.15 与**展开方向逐像素不变**（仍恒 1，与 meilox 一致）。
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    // 2026-11-28：下沉期间背景**必须**可见 —— 收缩态下 `active` 已为 false，
                    // 原来 alpha 会是 0，背景整块不画，外扩再多也看不见（「没扩」的根因）。
                    val bgVisible = active || expanded || layers.sinkRunning ||
                        layers.pageOvershootRunning
                    // Both directions already use the same playerBackgroundAlpha in MeloXApp.
                    alpha = if (bgVisible) 1f else 0f
                }
                .clipPlayerBackground(layers, expandedCornerRadius)
                .clearAndSetSemantics { },
        ) {
            backgroundContent()
        }
        run {
            // 🔴🔴🔴 2026-12-16（用户：「meilox 怎么降低成本的，看看她的再给答案」）：
            //   **默认改为开启**。这正是 meilox 的原生机制：
            //     · meilox `recordPlayerContent(…, warmWhileHidden = true)` 在**收起时**就把
            //       `fullContent` 录成一张 `GraphicsLayer`；
            //     · 转场期它只 `drawLayer(layers.fullContent)`（一个 TextureOp），**不重画整页**。
            //   melox 的 `shouldCapture(fullContent)` 是 `live = true`（恒真）⇒ 转场期每帧
            //   重录整棵播放页子树（13 个离屏层 + 85 FillRect + 68 TextureOp），这才是
            //   转场 ~40fps 的主因，不是 shader 编译（预热 A/B 已证伪）。
            //
            //   真机 A/B（K20 Pro 1080x2340 / release .fork / 同一入口连测）：
            //     基线（每帧重录 + 转场期内容层 blur）：94.1% janky / p50 40ms / p90 61 / p99 101
            //     冻结 fullContent                   ：14.7% janky / **p50 12ms** / p90 40 / p99 48
            //     关转场期内容层 blur                ：21.3% janky / p50 25ms / p90 42 / p99 89
            //     两个都开                        ：16.6% janky / p50 23ms / p90 34 / p99 53
            //   ⇒ 冻结是最大收益（p50 40→12ms）。
            //
            //   冻结后转场期内容层是「一张纹理 + 外部 withTransform(缩放/位移)」，
            //     与 meilox 完全同构；封面走共享元素单独 morph（`playerArtwork` 不画进
            //     fullContent），不受影响。
            val visible = active || expanded
            // 🔴🔴 2026-12-06 R27 毛玻璃档（与 `PlayerTransitionGlass` 同源判定）：
            //   转场期给**内容层**加模糊，配合玻璃层的雾面 tint 合成毛玻璃。
            //   视觉 = 隔着毛玻璃看播放页；液态档（Ios27）完全不走这里。
            //   ⚠ 只在 `!expanded`（转场中/收起态）生效：展开落定后内容必须恢复清晰。
            //   ⚠ `Modifier.blur` 在 API<31 无效但不会崩，视觉退化为「无模糊 + 雾面」。
            // 🔴 2026-12-07 R42 回滚 R40：R40+R41 用户判定「没解决跳变，还把液态玻璃上拉变透明」。
            //   全部回滚到 R39 基线 —— 液态档恢复原内容 blur，毛玻璃档转场逻辑回到 R39。
            val frostedTransitionContent = run {
                val m = com.lladlam.melox.ui.settings.MeloXSettingsRuntime.bottomBarMaterial
                m == com.lladlam.melox.ui.settings.MeloXBottomBarMaterial.Frosted ||
                    m == com.lladlam.melox.ui.settings.MeloXBottomBarMaterial.Liquid
            }
            Box(
                Modifier.fillMaxSize()
                    // 🔴 2026-12-06 R27 毛玻璃档：转场期内容层模糊（判定见上）。
                    //   放在 graphicsLayer **之前**：先模糊再套 alpha/clip，避免裁切边缘发虚。
                    //   展开落定（expanded=true）⇒ 自动撤掉，内容恢复清晰。
                    .then(
                        if (frostedTransitionContent && !expanded) {
                            // 🔴 2026-12-06 R38（用户「转场偏高透、和落定跳变」）：
                            //   转场期内容层 blur 半径**对齐落定后背景的 38dp**
                            //   （`MeloXBlurredBackdrop` = `.blur(38.dp)`），让转场→落定
                            //   的模糊强度连续、不跳变。原来 20dp 偏弱 ⇒ 转场期比落定通透。
                            Modifier.blur(38.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                        } else {
                            Modifier
                        },
                    )
                    .graphicsLayer {
                        alpha = if (visible) 1f else 0f
                        clip = !visible
                        if (!visible) {
                            // Alpha alone leaves pointer targets active. An empty outline
                            // excludes the placed endpoint from hit testing while warming it.
                            shape = PlayerHitShape(Rect.Zero, 0f)
                        }
                    },
            ) {
                // 🔬 2026-12-04：content 宿主由 `BoxWithConstraints` 改普通 `Box`。
                //   实测（五探针）content 槽在 morph 期每帧重组（content-slot/content-lambda/
                //   shared-host 各 ~11 次/2 转场，远多于 sheet-scope 的 6 次）。BoxWithConstraints
                //   会在 constraints 变化时**重跑整个 content**，而 morph 期它收到的 constraints
                //   逐帧微变（父级布局随 containerBounds 动）⇒ 每帧重跑整棵播放页内容 = 卡顿根源。
                //   content lambda 内**从不消费** maxWidth/maxHeight（已核实）⇒ 换普通 Box 语义等价，
                //   但不再因 constraints 微变重跑 content。meilox 同位置也用 BoxWithConstraints，
                //   但其 constraints 恒定故无此问题；fork 因外层布局差异逐帧变。
                Box(
                    Modifier.fillMaxSize()
                        .clipPlayerRecordingHost(layers, expandedCornerRadius, logicalPlayerInput = playerInput)
                        .sheetGestures(state, layers, onHorizontalSwipe)
                        .then(if (!playerInput) Modifier.clearAndSetSemantics { } else Modifier)
                        .recordPlayerContent(
                            layers, layers.fullContent,
                            warmWhileHidden = true,
                            freezeDuringTransition = true,
                        ) { expanded },
                    content = content,
                )
            }
        }
        if (expanded && topDragHeight > 0.dp) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(topDragHeight)
                    .sheetGestures(state, layers, onHorizontalSwipe)
                    .clearAndSetSemantics { },
            )
        }
        // 🔴🔴🔴 2026-11-26 11:0x（真机实测：迷你栏文字/图标「双影」的**根因**）
        //   meilox 原文此处是 `if (active && transitionGeometryReady)`（只录转场的
        //   Canvas 只在 `active` 期绘制）。本文件此前被误改成 `(active || collapsed)`
        //   —— 与上面 L732 `PlayerTransitionGlass` 的调用条件用了同一套判断。
        //   但两者的**内部保护不同**：
        //     · `PlayerTransitionGlass` 内部有 `if (active) draw()`（L331）兜住，
        //       所以 `collapsed` 传进去也不会真画 ⇒ 多一个分支无害；
        //     · **本 Canvas 没有 active 保护**，`collapsed` 时 miniAlpha = 1
        //       ⇒ 会真的 `drawLayer(layers.miniContent)` 再画一遍；
        //       而迷你栏自己的 `Row` 已经用 `recordPlayerContent(…, warmWhileVisible=true)`
        //       每帧 `drawLayer(miniContent)` 画过一次 ⇒ **同一内容画两遍 = 双影**。
        //   ⇒ 恢复 meilox 的 `active` 条件（真机实测双影消失）。
        if (active && transitionGeometryReady) {
            Canvas(
                Modifier.fillMaxSize().then(
                    if (landscape) Modifier.clipPlayerBackground(layers, expandedCornerRadius, translateContent = false)
                    else Modifier,
                ),
            ) {
                val p = layers.motionProgress
                val trailingAnchorsRight = if (landscape) layers.trailingAnchorsRight() else false
                val globalBounds = layers.containerBounds
                // 🔴🔴🔴 2026-11-27 重构（**单一状态源**）：外壳每帧真实几何的发布点迁到这里。
                //
                //   原唯一写者是 `MeloXPlayerSinkBoundsSpec.valueAt`（`sharedBounds` 的
                //   `BoundsTransform`）。本次重构把播放页宿主的 `AnimatedVisibility` 改成
                //   常驻（`visible = true`，meilox 口径：content 永远组合）后，AV 的
                //   transition 恒停在 Entered ⇒ `sharedBounds` 的 morph 不再启动 ⇒
                //   `BoundsTransform` **一次都不被调用**（真机实测 probe 0 行）。
                //   ⇒ `MeloXShellGeom` 断流 ⇒ `MeloXChromeOcclusionGate.evaluate()` 从不执行
                //   ⇒ 底栏遮挡门控失效（转场期每帧整屏 recordLayer + 18.25MB 纹理上传）。
                //
                //   现在改由**本 Canvas 的 draw 体**发布：它由 meilox `PlayerSheetRenderer`
                //   的 `motionProgress` 驱动（= sheet 唯一状态源的派生），转场期逐帧执行，
                //   与外壳绘制**同一个矩形、同一个进度** ⇒ 门控拿到的仍是真值。
                //   ⚠ 只写普通字段 + 已有的 `occluded` State（一次开合最多 2 次重组），
                //     不引入任何新的每帧重组。
                //   ⚠ `target` 恒传 `hostBounds`（全屏端）：`record` 的 `span` 取
                //     `initial ∪ target` = 迷你 ∪ 全屏 = 整个窗口 ⇒ 门控的坐标系自检照旧成立。
                com.lladlam.melox.ui.player.MeloXShellGeom.record(
                    bounds = globalBounds,
                    initial = layers.sourceContainer,
                    target = layers.hostBounds,
                    progress = p,
                    sinkFraction = 0f,
                )
                val bounds = globalBounds.translate(-layers.hostBounds.topLeft)
                // This snapshot contains inset controls, not the visible shell. The shell
                // and mesh background retain their continuous corner clip separately.
                // Replaying the text/icon display lists in seven corner tiles multiplies
                // command preparation even when a tile contains no visible controls.
                clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
                    val miniAlpha = playerMiniContentAlpha(p)
                    // ⛔⛔ 2026-12-07 R68 **已撤销**（实测更糟）：
                    //   曾把内容交接点钉在 p=0.12（本 Canvas 只画 `p>0.12`，Row 从 `p≤0.12` 接管）。
                    //   真机逐帧：整块变化从「4 帧、mean 32~49」变成「4 帧、mean 39~49 且提前到 f110」，
                    //   原因：`playerMiniContentAlpha(0.12)` 只有 ≈0.67，Row 一接管就是 alpha=1
                    //   ⇒ 半透明 → 不透明 的一次阶跃，比原来的换手更明显。
                    //   ⇒ 恢复 meilox 原样：Canvas 一直重放到 `active` 结束，alpha 连续渐入到 1。
                    if (miniAlpha > 0f && layers.miniContent.size.width > 0) {
                        layers.miniContent.alpha = miniAlpha
                        val offset = playerMiniContentOrigin(
                            layers.sourceMiniContent, layers.sourceContainer,
                            globalBounds,
                        ) - layers.hostBounds.topLeft
                        withTransform({
                            // Overshoot moves the complete capsule. Do not scale or leave
                            // the content behind while its optical container translates.
                            translate(offset.x, offset.y)
                            scale(layers.miniScaleX, layers.miniScaleY, Offset.Zero)
                        }) { drawLayer(layers.miniContent) }
                    }
                    if (landscape && miniAlpha > 0f && layers.miniTrailingContent.size.width > 0) {
                        layers.miniTrailingContent.alpha = miniAlpha
                        val source = layers.sourceMiniTrailing
                        val origin = playerMiniTrailingOrigin(
                            source, layers.sourceContainer, globalBounds,
                            rightAnchored = trailingAnchorsRight,
                        ) - layers.hostBounds.topLeft
                        withTransform({
                            translate(origin.x, origin.y)
                            scale(layers.miniTrailingScaleX, layers.miniTrailingScaleY, Offset.Zero)
                        }) { drawLayer(layers.miniTrailingContent) }
                    }

                    val fullAlpha = playerContentAlpha(p)
                    if (fullAlpha > 0f && layers.fullContent.size.width > 0) {
                        val contentBounds = playerFullContentRect(globalBounds, layers.hostBounds)
                        layers.inputFrame = if (playerInput) PlayerInputFrame(
                            layers.hostBounds, globalBounds, contentBounds,
                            if (layers.sharesArtwork) layers.flyingArtworkBounds(p) else null,
                            if (layers.sharesArtwork) layers.targetArtwork else null,
                        ) else null
                        layers.fullContent.compositingStrategy = CompositingStrategy.ModulateAlpha
                        layers.fullContent.alpha = fullAlpha
                        withTransform({
                            translate(bounds.left, bounds.top)
                            val contentScale = if (layers.fixedSizeContent) 1f
                                else contentBounds.width / size.width.coerceAtLeast(1f)
                            scale(contentScale, contentScale, Offset.Zero)
                        }) { drawLayer(layers.fullContent) }
                    } else layers.inputFrame = null
                }
            }
        }
        // Never place a gesture target above the opening controls or the closing page.
        // The original stream remains with the sheet that started the drag.
        if (state.isDragging) {
            Box(Modifier
                .layout { measurable, constraints ->
                    val bounds = layers.containerBounds.translate(-layers.hostBounds.topLeft)
                    val placeable = measurable.measure(Constraints.fixed(
                        bounds.width.roundToInt().coerceAtLeast(0),
                        bounds.height.roundToInt().coerceAtLeast(0),
                    ))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(bounds.left.roundToInt(), bounds.top.roundToInt())
                    }
                }
                .graphicsLayer {
                    clip = true
                    shape = ContinuousRoundedRectangle(layers.containerCornerRadius(expandedCornerRadius).toDp())
                }
                .sheetGestures(state, layers, null)
                .clearAndSetSemantics { })
        }
        // ⛔ 2026-11-27：此处**不要**再放 `PlayerSheetArtworkOverlay(layers)`。
        //   meilox 的唯一调用点是 `Player.kt:311` —— 播放页内容的**兄弟节点**，
        //   位于 App 层同一个 `CompositionLocalProvider(LocalPlayerArtwork …)` 内。
        //   fork 的对应位置是 `MeloXApp.kt` 的 sheet `content` 槽末尾
        //   （已在那里接线）。若在此处再调一次，会画出**第二张**封面。
    }
}

internal class ResolvedPlayerCover(
    val url: String,
    val painter: androidx.compose.ui.graphics.painter.Painter,
    val readiness: () -> Float,
)

@Composable
internal fun PlayerSheetArtworkOverlay(layers: PlayerSheetLayers) {
    val artwork = LocalPlayerArtwork.current
    val painter = artwork?.second
    SideEffect { layers.artworkSourceAvailable = painter != null }
    DisposableEffect(layers) {
        onDispose { layers.artworkSourceAvailable = false }
    }
    if (painter == null) return

    // A stable, non-zero image host exists before the first transition frame.
    // Thumbnail and full cover are reused here without another network request.
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .drawWithContent {
                if (!layers.sharesArtwork) {
                    drawContent()
                    return@drawWithContent
                }
                val targetClip = layers.targetArtworkClipBounds
                if (targetClip != null) {
                    val clip = playerArtworkClipRect(targetClip, layers.hostBounds, layers.motionProgress)
                        .translate(layers.motionOffset)
                    clipRect(clip.left, clip.top, clip.right, clip.bottom) {
                        this@drawWithContent.drawContent()
                    }
                } else drawContent()
            }
            .clearAndSetSemantics { },
    ) {
        // Native shadows must use the same logical outline size as the live endpoint.
        val density = LocalDensity.current
        val layoutSize by remember(layers) {
            derivedStateOf(structuralEqualityPolicy()) { layers.targetArtworkLayoutSize }
        }
        val imageWidth = if (layoutSize.width > 0) with(density) { layoutSize.width.toDp() } else minOf(maxWidth, maxHeight)
        val imageHeight = if (layoutSize.height > 0) with(density) { layoutSize.height.toDp() } else imageWidth
        Box(
            modifier = Modifier.size(imageWidth, imageHeight)
                .graphicsLayer {
                    if (!layers.sharesArtwork) {
                        alpha = 0f
                        shadowElevation = 0f
                        return@graphicsLayer
                    }
                    val progress = layers.motionProgress
                    alpha = playerArtworkOpacity(layers.targetArtworkOpacity, progress)
                    val target = layers.targetArtwork
                    val bounds = layers.flyingArtworkBounds(progress).translate(-layers.hostBounds.topLeft)
                    val imageWidth = size.width.coerceAtLeast(1f)
                    val logicalTargetWidth = layers.targetArtworkLayoutSize.width.coerceAtLeast(1)
                    val visualScaleX = bounds.width / imageWidth
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = visualScaleX
                    scaleY = bounds.height / size.height.coerceAtLeast(1f)
                    translationX = bounds.left
                    translationY = bounds.top
                    val sourceRadius = layers.miniArtworkCornerRadius.toPx()
                    val targetRadius = if (layers.circularArtwork) target.width / 2f else
                        layers.artworkCornerRadius().toPx() * target.width / logicalTargetWidth
                    val radius = mix(sourceRadius, targetRadius, progress) /
                        visualScaleX.coerceAtLeast(0.001f)
                    val continuity = if (layers.circularArtwork) {
                        if (progress == 1f) G1Continuity else
                            Continuity.Default.lerp(G1Continuity, progress.toDouble())
                    } else Continuity.Default
                    shape = ContinuousRoundedRectangle(radius.toDp(), continuity = continuity)
                    clip = true
                    shadowElevation = layers.artworkShadowElevation().toPx() * progress *
                        imageWidth / logicalTargetWidth * (1f - layers.portraitFade)
                }
                .then(
                    if (layers.portraitFade > 0f && layers.sharesArtwork) {
                        Modifier.meloXPortraitCoverEdgeFade {
                            layers.portraitFade * playerPortraitFlightFade(layers.motionProgress)
                        }
                    } else Modifier,
                )
                .drawBehind {
                    // Loading/error painters can be empty. Preserve the endpoint's
                    // surface frame instead of depending on a capture to fill it.
                    drawRect(layers.artworkBackgroundColor)
            },
        ) {
            Image(
                painter = painter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Use the player's already decoded full image. Blend on the same clipped
            // geometry in both directions; a late network result also fades in.
            val detail = layers.resolvedCover
            if (detail != null && detail.url == artwork.first) {
                Image(
                    painter = detail.painter,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        alpha = playerArtworkDetailAlpha(layers.motionProgress) * detail.readiness()
                    },
                )
            }
            // Once the shared layer owns the cover the resident node is hidden.
            // Continue the very same video fade here, above the already loaded still.
            Canvas(Modifier.fillMaxSize()) {
                val video = layers.videoFrame
                if (layers.sharesArtwork && video != null && video.url == artwork.first) {
                    drawVideoArtwork(video, layers.motionProgress)
                }
            }
            AutoMixIncomingArtwork { layers.motionProgress }
        }
    }
}

/**
 * 播放页展开态圆角（= 系统屏幕圆角，px）。
 *
 * ★ 2026-12-05 从 `private` 放开为 `internal`：横屏沉浸封面要「符合播放页的圆角」
 *   （用户：「封面在下拉横屏时，要符合播放页的圆角，而不是一直直角」）
 *   ⇒ `MeloXIOSNowPlayingSharedHost` 复用同一份读数，两处圆角同源。
 */
@Composable
internal fun rememberPlayerScreenCornerRadius(hostBounds: Rect): Float {
    val context = LocalContext.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    return remember(context, view, hostBounds, configuration.screenWidthDp, configuration.screenHeightDp) {
        val activity = context.playerActivity()
        if (activity == null || activity.isInMultiWindowMode || activity.isInPictureInPictureMode) {
            0f
        } else {
            val current = activity.windowManager.currentWindowMetrics.bounds
            val maximum = activity.windowManager.maximumWindowMetrics.bounds
            if (current.width() < maximum.width() || current.height() < maximum.height()) {
                0f
            } else {
                val insets = view.rootWindowInsets
                listOf(
                    RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
                    RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT,
                ).mapNotNull { insets?.getRoundedCorner(it)?.radius }.maxOrNull()?.toFloat() ?: 0f
            }
        }
    }
}

internal tailrec fun Context.playerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.playerActivity()
    else -> null
}

/**
 * ★★★ 2026-12-15：外壳圆角的**满开门控**（0 = 直角，1 = 完全按关闭曲线）。
 *
 * 口径演进（三次都是用户原话，别再互相推翻）：
 *   · 12-11「下拉时圆角不要变，保持直角」⇒ `portraitCornerFreezeWeight` 压满开前 60% 行程；
 *   · 12-14「下拉没有第一时间变成圆角，保持了一段距离直角才变」⇒ 删掉压制，圆角跟真实进度；
 *   · 12-15「回弹铺满时能看到圆角逐渐变直，我想要完全铺满屏幕才瞬间变直角」⇒ 删掉 12-14
 *     那版 1.5% 行程的渐变，改成**阶跃**。
 *
 * 于是：
 *   · [progress] < 1（下拉 / 拖动 / 回弹途中）→ 1f ⇒ 圆角全程满，不会「逐渐变直」；
 *   · [progress] = 1（完全铺满那一帧）        → 0f ⇒ 瞬间变直角（全屏必须直角）。
 *
 * ⚠ 这是**有意**的硬切，不是漏了平滑：用户要的就是「铺满才瞬间变直角」。四个角在
 *   落定那一帧一起归零，视觉上被落定动作本身盖住。
 *
 * @param progress 外壳真实进度（1 = 播放页满开，0 = 已收成迷你栏）。
 */
internal fun playerCornerReleaseRamp(progress: Float): Float =
    if (progress >= 1f) 0f else 1f

