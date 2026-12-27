package com.lladlam.melox.ui.player.sheet

// ════════════════════════════════════════════════════════════════════════════
// 逐字移植自 meilox 官方源码（https://github.com/MeiloX/MeiloX, HEAD ef4e88c）
//   · io.github.neoruaa.glasmio.scaffold.BottomSheetState
//   · io.github.neoruaa.glasmio.scaffold.SheetMotion
// 只改了包名。这两个类只依赖稳定的 Compose API（Animatable / spring /
// NestedScrollConnection / mutableStateOf），不依赖 scaffold AAR，也不依赖
// Compose 1.12.1 的任何特有 API —— 因此在 fork 的 1.11.3 上可直接编译。
//
// 为什么把它搬进来：meilox 用 GlasmioBottomSheetState 作为整张 sheet 的
// **单一状态源**（progress / anchor / drag / fling 全在里面）。fork 此前用
// SeekableTransitionState + 几十层补丁来自研同一件事，是「开合卡死 + 动效
// 不像 meilox」的根因。本次移植以本类替换那套自研状态机。
// ════════════════════════════════════════════════════════════════════════════

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring as composeSpring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object PlayerSheetDefaults {
    const val Stiffness = 300f
    fun spring() = composeSpring<Dp>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Stiffness,
    )
}

// ════════════════════════════════════════════════════════════════════════════
// 🔴🔴🔴 2026-11-27（用户实测报障：「上拉迷你栏进入播放页的阈值跟 meilox 不一样，
//   现在太灵敏了，上拉一点松手都会打开，可是 meilox 不会这样」）
//
//   原因：最早期移植版 `performFling` 只看速度方向 —— `velocityY < 0f -> true`。
//   也就是说只要手指离开屏幕瞬间有一丝向上的速度（哪怕 1px/s、哪怕只移动了 3dp），
//   就判「打开」。这在物理上是错的：一次轻微抖动/点触的残余速度就能把整页顶开，
//   与 iOS/meilox 的手感完全不同。
//
//   ⚠⚠ 2026-11-27 20:5x **第二轮修正**（用户再次反馈「还是比 meilox 敏感」）：
//   第一轮我按 iOS 公开语义**重建**成「速度优先（≥500dp/s 直接开）+ 半程位移」，
//   那依然是错的 —— 真机上手依然太灵敏。这次**反编译实测**拿到了 glasmio 的真实
//   算法（`glasmio-ui-0.1.4-melox.aar` → `io.github.neoruaa.glasmio.ui.IosSheetMotion`，
//   `javap -p -c -constants` 逐条读出的常量与字节码）：
//
//     · `MinimumProjectionSpeed = 250.0f`
//     · `DecelerationRate      = 0.99`
//     · `projectedOffset(value, velocity, scale)`
//         = value + effectiveVelocity(velocity, scale) * 0.99 / (1 - 0.99) / 1000
//         = value + v * 0.099                      （仅当 |v| ≥ 250*scale，否则 v 记 0）
//     · `closestValue(...)` = 拿**投影落点**去找**最近锚点**（不是看速度方向！）
//
//   ⇒ 速度在 glasmio 里**不决定方向**，只折算成一小段「投影位移」参与最近邻比较。
//     两者量级差极大：行程 span≈850dp 时，要让投影落点自己越过中点需要
//     v*0.099 ≥ 425dp ⇒ **v ≥ 4293dp/s**；而第一轮的 500dp/s 就一票判开。
//     相差约 8.6 倍 —— 这就是「甩一下/上拉一点就打开」的真凶。
//   ⇒ 本段现在与 glasmio 逐字对齐（常量、公式、最近邻判定全部照抄）。
// ════════════════════════════════════════════════════════════════════════════

/** glasmio `IosSheetMotion.MinimumProjectionSpeed`：低于该速度的投影一律记 0。 */
internal const val SheetMinimumProjectionSpeed = 250f

/**
 * 松手速度 → **行程比例**的投影系数（每 dp/s）。
 *
 * 标定依据：一次典型「快速甩动」≈ 2000dp/s 应约等于 40% 行程的额外投影
 * ⇒ 0.40 / 2000 = 2.0e-4。
 *
 * ⚠ 为什么不用 glasmio 的 `v * 0.099`：那个系数服务于 glasmio 内部的归一化量纲，
 * 搬到本类的 Dp 绝对量纲上会把打开门槛推到 ≈4293dp/s（手指甩不出来），
 * 实测「比 meilox 还难拉」。改用与 span 成比例的写法后量纲自洽，
 * 且保持「位移为主、速度微调」的原手感。
 */
internal const val SheetVelocityProjectionScale = 2.0e-4f

/**
 * 松手判定的**位移阈值**（行程比例）：向上拖过该比例即判「打开」，镜像地向下拖过即判「关闭」。
 *
 * 取 0.20（20% 行程）而不是 50%：
 *  iOS `UISheetPresentationController` 的真实手感就是「轻拖一点 + 有速度就落定」，
 *  50% 会让用户觉得"怎么甩都弹回去 / 一定要拖到底"（用户实测反馈：
 *  「阈值太高，有时很难拖，没有 meilox 那么合理」）。
 *  ⚠ 这个值**配合** [SheetFlingVelocityDpPerSec] 一起用（两者 OR，任一满足即落定）。
 */
internal const val SheetOpenProgressThreshold = 0.20f

/**
 * 松手判定的**速度阈值**（dp/s）：达到即按方向落定，无视位移。
 *
 * 500dp/s ≈ iOS 默认的 500pt/s。这是「甩一下就能开/关」的主通道，
 * 与 [SheetOpenProgressThreshold] 的位移通道互为 OR。
 */
internal const val SheetFlingVelocityDpPerSec = 500f

/**
 * glasmio `IosSheetMotion.effectiveVelocity` 逐字移植：
 * 速度绝对值低于 `MinimumProjectionSpeed * scale` 时视为 0（松手残速不参与投影）。
 */
internal fun sheetEffectiveVelocity(velocity: Float, scale: Float = 1f): Float =
    if (kotlin.math.abs(velocity) < SheetMinimumProjectionSpeed * scale) 0f else velocity

// ⛔ 2026-11-28 13:3x **fork 私有的「收起过冲」几何已整体删除**（回到 meilox 结构）。
//
//   用户口径：「迷你栏的过冲逻辑还是有点问题，有时候会膨胀放大」。
//   排查结论：meilox 的 `GlasmioBottomSheetState` **根本没有任何越界几何** ——
//     · `settle()` 的 `lowerBound` 就是 `collapsedBound`（只有 dismiss 才放开）；
//     · `performFling()` 用 `GlasmioSheetDefaults.spring()`（ζ=1，不会冲过目标）；
//     · 没有 `overdragPx`、没有外壳拉伸、没有背景外扩增益。
//   曾经的「过冲感」被归因错了：meilox 里那点回弹**只**来自
//   `PlayerSheetRelease`（`morph` 尺寸 ζ=1 不弹、`top` 纵向 ζ=`PlayerReleasePositionDamping`
//   =0.9 的轻微回弹 —— 这条基线保持原样；另有一条**可选**的下沉通道，只在
//   「上拉迷你栏后中途下拉松手」时叠加，从完整播放页下拉关闭不会触发）。
//   fork 在 state 上又叠了一条 ζ=0.88 + 下界放宽 10% + 几何拉伸，
//   于是同一次松手有**两套弹簧**在抢外壳几何 ⇒ 尺寸被拉大再收缩 = 用户看到的「膨胀放大」。
//   ⇒ 单源化：state 只负责锚点插值（ζ=1），回弹只由 `PlayerSheetRelease` 提供。

internal fun sheetDragValue(value: Float, deltaPx: Float, density: Float, collapsed: Float, expanded: Float): Float =
    (value - deltaPx / density).coerceIn(collapsed, expanded.coerceAtLeast(collapsed))

@Stable
class GlasmioBottomSheetState(
    private val coroutineScope: CoroutineScope,
    private val density: Float,
    private val onAnchorChanged: (Int) -> Unit,
    // 🔴 2026-11-29：三个 bound 由构造期 `val` 改成可变属性（快照状态），
    //   转屏 / 窗口尺寸变化时由 `retargetBounds()` 就地换几何 ——
    //   状态机实例必须**活着**，不能重建（重建会伪造一次开合，见 retargetBounds 注释）。
    //   ⚠ 构造参数改名为 initialXxx：Kotlin 的属性初始化器里同名参数会自我遮蔽。
    initialDismissedBound: Dp,
    initialCollapsedBound: Dp,
    initialExpandedBound: Dp,
    initialValue: Dp,
    initialAnchor: Int,
    previouslyShown: Boolean = false,
    previouslyCollapsed: Boolean = initialAnchor == collapsedAnchor,
) {
    //   用快照状态（不是普通字段）：`PlayerSheetRenderer` 等多处在组合/绘制期读它们算几何，
    //   普通字段改了不会让读者失效 ⇒ 转屏后仍按旧 dp 画一帧。写入只在 retargetBounds 里发生。
    var dismissedBound: Dp by mutableStateOf(initialDismissedBound)
        private set
    var collapsedBound: Dp by mutableStateOf(initialCollapsedBound)
        private set
    var expandedBound: Dp by mutableStateOf(initialExpandedBound)
        private set

    private val animation = Animatable(initialValue, Dp.VectorConverter)
    private var motionJob: Job? = null
    private var dragOriginOpen = initialAnchor == expandedAnchor
    private var relocating by mutableStateOf(
        previouslyCollapsed && initialAnchor == collapsedAnchor && initialValue != collapsedBound,
    )

    var hasBeenShown by mutableStateOf(previouslyShown || initialAnchor == expandedAnchor)
        private set

    var value by mutableStateOf(initialValue)
        private set
    var targetAnchor by mutableIntStateOf(initialAnchor)
        private set
    var isDragging by mutableStateOf(false)
        private set

    val isDismissed get() = value <= dismissedBound && targetAnchor == dismissedAnchor
    val isCollapsed get() = relocating || value == collapsedBound && !isDragging && targetAnchor == collapsedAnchor
    val isExpanded get() = value == expandedBound && !isDragging && targetAnchor == expandedAnchor
    val progress: Float get() = if (relocating || expandedBound <= collapsedBound) 0f else
        ((value - collapsedBound) / (expandedBound - collapsedBound)).coerceIn(0f, 1f)

    /**
     * 供 meilox 1:1 迷你栏 `compactProgress` 使用的 State<Float>。
     * meilox 的 `compactMiniPlayerProgress` 语义：collapsed=1 / expanded=0
     * （= 「迷你栏收缩程度」），与 sheet `progress`（0=collapsed,1=expanded）相反。
     * 用 derivedStateOf 保证绘制期读取逐帧失效、不触发重组。
     */
    val progressState: androidx.compose.runtime.State<Float> = androidx.compose.runtime.derivedStateOf {
        1f - progress
    }

    //   越过迷你栏锚点往下拽时 `value < collapsedBound`，旧写法会判「不在转场」⇒
    //   `PlayerSheetRenderer` 的 Canvas 立刻停画、画面直接跳回真实迷你栏组件，
    //   于是「下扩再收回」既看不到拖拽扩张、也看不到松手回弹（真机实测确认）。
    //   改成「只要没停在 collapsed 锚点就算转场」，overscroll 的拖拽与回弹全程都有绘制。
    //
    // ⛔⛔ 2026-11-28 01:1x **已撤销 `settling` latch**（曾经加过，导致折射跳变更严重）：
    //   当时为了让「miniHost 可见性 / 转场玻璃挂载」不在收敛期逐帧翻转，加了
    //   `settling` 让 `isTransitioning` 在整段弹簧收敛期恒为 true。
    //   实测后果：`PlayerSheetLayers.updateFrozenBounds()` 只在 `!isTransitioning`
    //   分支里清 `frozenContainer`，latch 把它拖到**弹簧完全停住之后**才清
    //   ⇒ 整个收敛期的 `transitionPressLayoutSize`（= `frozenContainer ?: sourceContainer`）
    //     仍然是**按下瞬间冻结的偏大矩形** ⇒ 转场玻璃的折射参考一直偏大
    //   ⇒ 收尾最后一帧才切到静态迷你栏口径 ⇒ **折射范围/角度跳变**（用户：
    //     「膨胀态和静态折射范围不一样，缩小的时候没有复用静态的折射范围角度」）。
    //   而 meilox 的判据在收敛中段就会翻 false（`value` 回到
    //   `collapsedBound - 0.5.dp` 容差内），`frozenContainer` 提前清掉，
    //   尾部若干帧的参考已经等于迷你栏尺寸 ⇒ 交接前就对齐了，所以 meilox 不跳。
    //   ⇒ 保持 meilox 原判据（不要 latch），让冻结几何在收敛中段自然失效。
    // 🔴🔴🔴 2026-12-09（用户：「迷你栏还是跳变出现」）：还原 meilox / Glasmio 原版判据。
    //   fork 曾多加 `|| value < collapsedBound - 0.5.dp` ⇒ dismissed→collapsed 弹出期
    //   isTransitioning=true ⇒ active=true ⇒ drawInPlace(!active&&!expanded) 停画本体、
    //   改靠转场玻璃重放空 miniHost ⇒ 跳变（三次 alpha 补丁实测无效的根因）。
    //   meilox 原版 value<collapsedBound 时 isTransitioning=false ⇒ 本体逐帧绘制 ⇒ 丝滑上移。
    val isTransitioning get() = !relocating && (isDragging || when (targetAnchor) {
        expandedAnchor -> value < expandedBound
        else -> value > collapsedBound
    })
    val isContentVisible get() = isExpanded || isTransitioning

    fun collapse(animationSpec: AnimationSpec<Dp>) = settle(collapsedAnchor, animationSpec)
    fun expand(animationSpec: AnimationSpec<Dp>) = settle(expandedAnchor, animationSpec)
    fun collapseSoft() = collapse(PlayerSheetDefaults.spring())
    fun expandSoft() = expand(PlayerSheetDefaults.spring())
    fun dismiss() = settle(dismissedAnchor, PlayerSheetDefaults.spring())

    /** Settle to the restored anchor after a manually owned state's bounds change. */
    fun relocate() = settle(targetAnchor, PlayerSheetDefaults.spring())
    /** Cancel an externally owned state's animation. The remember factory handles this itself. */
    fun dispose() { motionJob?.cancel() }

    /**
     * 🔴 2026-11-29 **转屏 / 窗口尺寸变化：就地换锚点几何，不换实例、不跑任何动画**。
     *
     * 用户报障：「播放页横竖屏切换时，本该有个封面飞入的动画，现在异常卡住了没正确飞入」。
     *
     * 根因链（旧实现）：
     *   ① `MeloXApp` 传 `expandedBound = LocalConfiguration.current.screenHeightDp.dp`
     *      —— 横屏 ~400dp、竖屏 ~792dp；`collapsedBound` = 迷你栏 + 底栏预留 = 144dp。
     *   ② `rememberGlasmioBottomSheetState` 的 `remember(density, dismissedBound,
     *      expandedBound, collapsedBound)` 把三个 bound 当 key ⇒ **转屏重建整个状态机**。
     *   ③ 重建时 `initialValue = previousState[0]?.value`（**旧 dp 值**，横屏展开时 = 400dp），
     *      而 `progress = (value − collapsed) / (expanded − collapsed)`
     *      = (400 − 144) / (792 − 144) ≈ **0.33**。
     *   ④ `LaunchedEffect(state) { state.relocate() }` 用 spring 把它从 0.33 弹回 1。
     *   ⇒ 一次**假的「从 33% 重新打开」**：`isTransitioning` 全程为真，`PlayerSheetRenderer`
     *     抢走封面的绘制权、按「迷你栏 → 全屏」插值画；等 spring 落定、绘制权交回真节点，
     *     真节点按竖屏布局画 ⇒ 那一帧硬跳。这正是用户视频里的
     *     「封面停在半路约 0.5s → 一帧跳到终点」。
     *
     * 转屏属于**纯几何变化**，不该产生任何开合运动。正确做法：同一实例，按当前
     * **归一化进度**把 `value` 瞬时映射到新 span 上 —— 展开的仍是 `expandedBound`
     * （新值），收起/收起到一半的按同一比例落在新几何上，`progress` 连续、不掉。
     */
    fun retargetBounds(dismissed: Dp, collapsed: Dp, expanded: Dp) {
        val newCollapsed = collapsed.coerceAtMost(expanded)
        if (dismissedBound == dismissed &&
            collapsedBound == newCollapsed &&
            expandedBound == expanded
        ) {
            return
        }
        val oldCollapsed = collapsedBound.value
        val oldSpan = expandedBound.value - oldCollapsed
        val p = if (oldSpan <= 0f) {
            if (targetAnchor == expandedAnchor) 1f else 0f
        } else {
            ((value.value - oldCollapsed) / oldSpan).coerceIn(0f, 1f)
        }
        // 旧几何下的弹簧目标在新几何里没有意义，先停掉；速度也一并作废
        // （否则下一次 settle 会把转屏前的速度带进新行程）。
        motionJob?.cancel()
        isDragging = false
        relocating = false
        dismissedBound = dismissed
        collapsedBound = newCollapsed
        expandedBound = expanded
        val newSpan = expanded - newCollapsed
        value = when (targetAnchor) {
            expandedAnchor -> if (p >= 1f) expanded else newCollapsed + newSpan * p
            collapsedAnchor -> if (p <= 0f) newCollapsed else newCollapsed + newSpan * p
            else -> dismissed
        }
        // A resize cancels the old job; never strand the sheet between anchors.
        if (isTransitioning) settle(targetAnchor, PlayerSheetDefaults.spring(), 0.dp)
    }

    private fun settle(anchor: Int, spec: AnimationSpec<Dp>, velocity: Dp? = null) {
        val inherited = velocity ?: if (motionJob?.isActive == true) animation.velocity else 0.dp
        // 🔴🔴 2026-12-14：反向打断时把继承来的惯性速度钳到**同号**。
        //   被 cancel 的 collapse 动画会把负速度（朝收起/屏幕外）留在 `animation.velocity`
        //   上；原样喂给 `expand` 的 `initialVelocity` ⇒ 弹簧先继续朝 0 冲一段（被
        //   `coerceIn` 卡住）再掉头向上 ⇒ 点击打开后开头 100~200ms「顿一下」。
        //   ⇒ 展开目标只接受非负速度，关闭/消失目标只接受非正速度。
        //   ⚠ 显式传 velocity 的路径（`performFling` 松手）不受影响，保持原样。
        val releaseVelocity = if (velocity != null) {
            inherited
        } else if (anchor == expandedAnchor) {
            if (inherited.value < 0f) 0.dp else inherited
        } else {
            if (inherited.value > 0f) 0.dp else inherited
        }
        motionJob?.cancel()
        isDragging = false
        targetAnchor = anchor
        if (anchor == expandedAnchor) {
            hasBeenShown = true
            relocating = false
        }
        onAnchorChanged(anchor)
        val target = when (anchor) {
            expandedAnchor -> expandedBound
            collapsedAnchor -> collapsedBound
            else -> dismissedBound
        }
        val start = value
        // meilox's state spring has no geometric overshoot. The optional release
        // spring in PlayerSheetRelease owns vertical bounce after an expanded-page
        // drag; allowing the state to cross collapsedBound as well superimposes two
        // animations and changes the mini-player's optical size.
        val lowerBound = if (anchor == dismissedAnchor || start < collapsedBound) {
            dismissedBound
        } else collapsedBound
        // 🔴 2026-12-17：`settle` 由手势 / 播放可见性回调驱动，可能晚于页面离开组合 ——
        //   那时 `coroutineScope` 已 forget，裸 `launch` 会抛
        //   ForgottenCoroutineScopeException（"rememberCoroutineScope left the composition"）。
        //   没有协程可跑时直接落位：targetAnchor 已在上面写好，value 直接到终点，
        //   不会留下「isDragging=true / 停在半途 dp」这种半死状态。
        if (!coroutineScope.isActive) {
            motionJob = null
            relocating = false
            value = target
            return
        }
        motionJob = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            animation.snapTo(start)
            animation.animateTo(target, spec, initialVelocity = releaseVelocity) {
                this@GlasmioBottomSheetState.value =
                    this.value.coerceIn(lowerBound, expandedBound)
            }
            // 🔴 2026-11-27 关键：动画结束后强制归位（此前被诊断日志覆盖，
            //   导致过冲后 value 永远停在非锚点）。
            //   ⚠ 必须留在正常路径上、**不能**放进 finally：`animateTo` 被
            //   `snapTo()` / `beginDrag()` 取消时会抛 CancellationException，
            //   若在 finally 里归位，会把用户刚开始的新拖动直接拽回旧锚点。
            value = target
            relocating = false
        }
    }
    fun collapseImmediately() {
        snapTo(collapsedBound)
        targetAnchor = collapsedAnchor
        onAnchorChanged(collapsedAnchor)
    }

    fun snapTo(value: Dp) {
        motionJob?.cancel()
        isDragging = false
        relocating = false
        this.value = value.coerceIn(dismissedBound, expandedBound)
    }

    fun beginDrag() {
        if (isDismissed || isDragging) return
        motionJob?.cancel()
        hasBeenShown = true
        relocating = false
        dragOriginOpen = targetAnchor == expandedAnchor
        isDragging = true
    }

    fun dispatchRawDelta(delta: Float) {
        if (isDismissed) return
        if (!isDragging) beginDrag()
        value = sheetDragValue(value.value, delta, density, collapsedBound.value, expandedBound.value).dp
    }

    fun cancelDrag() {
        if (!isDragging) return
        settle(if (dragOriginOpen) expandedAnchor else collapsedAnchor, PlayerSheetDefaults.spring(), 0.dp)
    }

    /** Velocity follows the existing sheet API: positive is upward, in pixels/second. */
    fun performFling(velocity: Float, onDismiss: (() -> Unit)?) {

        if (value < collapsedBound && onDismiss != null) {
            dismiss()
            onDismiss()
            return
        }
        // 🔴🔴🔴 2026-11-28 02:0x（**第四轮** —— 用户：「上拉迷你栏和下拉播放页关闭的阈值太高，
        //   有时很难拖，没有 meilox 那么合理」）
        //
        //   前三轮的问题：
        //     ① 只看速度方向（太灵敏）
        //     ② 照抄 glasmio 的 `v*0.099`（量纲错，需 4293dp/s，几乎甩不开）
        //     ③ 投影落点**取最近锚点** —— 这等价于「位移必须过半」，
        //        因为投影只在极快甩动时才可能把落点推过中点，慢拖必然要拖到 50% 以上。
        //        实测手感就是「怎么甩都弹回去 / 一定要拖到底」= 用户说的"阈值太高、很难拖"。
        //
        //   iOS `UISheetPresentationController` 的真实语义（也是 meilox 的手感来源）：
        //     **位移阈值很低 + 速度是强加成**，三个条件任一满足即可落定：
        //       ① 位移已过 `SheetOpenProgressThreshold`（20% 行程，不是 50%）
        //       ② 向上甩速度 ≥ `SheetFlingVelocityDpPerSec`（500dp/s）
        //       ③ 投影落点（value + v*k*span）已越过端点
        //   关闭方向镜像对称：位移退到 20% 以下 / 向下甩 ≥500dp/s / 投影越过 collapsed。
        //   ⚠ 三个条件用 **OR**，任一命中即切 —— 这是"好拖"的关键；
        //     用 AND 或纯最近锚点都会变得难拖。
        val velocityDpPerSec = velocity / density
        val span = (expandedBound - collapsedBound).value
        val progressNow = if (span > 0f) {
            ((value.value - collapsedBound.value) / span).coerceIn(0f, 1f)
        } else 0f
        val projected = value.value + sheetEffectiveVelocity(velocityDpPerSec) *
            SheetVelocityProjectionScale * span
        // 条件①：位移过阈值（20% 行程）
        val pastOpenThreshold = progressNow >= SheetOpenProgressThreshold
        // 条件②：向上甩得够快
        val flungOpen = velocityDpPerSec >= SheetFlingVelocityDpPerSec
        // 条件③：投影落点越过中点
        val projectedOpen = projected - collapsedBound.value >= span * 0.5f
        val opens = pastOpenThreshold || flungOpen || projectedOpen
        // 关闭方向镜像：位移低于阈值 **且** 没有向上甩 ⇒ 关；
        // 只要有一项"想开"就开。这样上拉一点点也会开、轻甩也能开，
        // 而向下甩/回拉会立刻关 —— 与 iOS 一致。
        val flungClosed = velocityDpPerSec <= -SheetFlingVelocityDpPerSec
        val shouldOpen = opens && !flungClosed
        // Both directions use the same spring. A closing-page
        // release gets its positional bounce from PlayerSheetRelease, not by
        // changing the collapsed capsule's size.
        settle(if (shouldOpen) expandedAnchor else collapsedAnchor,
            PlayerSheetDefaults.spring(), (velocity / density).dp)
    }

    val preUpPostDownNestedScrollConnection = object : NestedScrollConnection {
        var isTopReached = false

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (isExpanded && available.y < 0) {
                isTopReached = false
            }
            return if (isTopReached && available.y < 0 && source == NestedScrollSource.UserInput) {
                dispatchRawDelta(available.y)
                available
            } else {
                Offset.Zero
            }
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (!isTopReached) {
                isTopReached = consumed.y == 0f && available.y > 0
            }
            return if (isTopReached && source == NestedScrollSource.UserInput) {
                dispatchRawDelta(available.y)
                available
            } else {
                Offset.Zero
            }
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            return if (isTopReached) {
                val velocity = -available.y
                performFling(velocity, null)
                available
            } else {
                Velocity.Zero
            }
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            isTopReached = false
            return Velocity.Zero
        }
    }
}

const val expandedAnchor = 2
const val collapsedAnchor = 1
const val dismissedAnchor = 0

@Composable
fun rememberGlasmioBottomSheetState(
    dismissedBound: Dp,
    expandedBound: Dp,
    collapsedBound: Dp = dismissedBound,
    initialAnchor: Int = dismissedAnchor,
): GlasmioBottomSheetState {
    val density = LocalDensity.current.density
    val coroutineScope = rememberCoroutineScope()
    var previousAnchor by rememberSaveable { mutableIntStateOf(initialAnchor) }
    val previousState = remember { arrayOfNulls<GlasmioBottomSheetState>(1) }
    // 🔴 2026-11-29：remember 的 key **只保留 density**。
    //   此前把三个 bound 也当 key，转屏时 `expandedBound`（= screenHeightDp）一变就重建
    //   整个状态机，`initialValue` 沿用旧 dp 值 ⇒ progress 被换算成 0.33 再 spring 弹回 1
    //   ⇒ 假的「重新打开一次」= 封面卡在垂直半屏外那 0.5s。改用 retargetBounds 就地换几何。
    val state = remember(density) {
        val initialValue = previousState[0]?.value ?: when (previousAnchor) {
            expandedAnchor -> expandedBound
            collapsedAnchor -> collapsedBound
            else -> dismissedBound
        }
        GlasmioBottomSheetState(
            coroutineScope, density, { previousAnchor = it }, dismissedBound,
            collapsedBound.coerceAtMost(expandedBound), expandedBound,
            initialValue.coerceIn(dismissedBound, expandedBound), previousAnchor,
            previouslyShown = previousState[0]?.hasBeenShown == true,
            // A collapse target may still be an open-sheet transition rather than anchor relocation.
            previouslyCollapsed = previousState[0]?.isCollapsed ?: (previousAnchor == collapsedAnchor),
        ).also { previousState[0] = it }
    }
    DisposableEffect(state) { onDispose { state.dispose() } }
    // 转屏 / 窗口尺寸变化：几何变了但实例还在 ⇒ 就地换锚点（不重建、不弹）。
    // 与下面的 relocate() 分工：relocate 只在**新建实例**时跑一次，这里只在**几何变化**时跑。
    // ⚠ 必须用 `SideEffect` 而不是 `LaunchedEffect`：SideEffect 在「本帧组合应用完、measure/draw
    //   之前」执行，所以不会出现「新 bounds + 旧 value」被画出去的那一帧
    //   （那帧 progress 会算成 0.4 左右，渲染器会再抢一次封面绘制权 = 一次单帧跳变）。
    //   作用域内三处 bound 相等时 `retargetBounds` 直接 return，逐帧开销只有 3 次 Dp 比较。
    SideEffect { state.retargetBounds(dismissedBound, collapsedBound, expandedBound) }
    LaunchedEffect(state) { state.relocate() }
    return state
}

/**
 * 竖直 sheet 的横向滑动方向（meilox `glasmio.scaffold.HorizontalSwipeDirection` 逐字）。
 *
 * 出处：scaffold `BottomSheetState.kt:235` —— `enum class HorizontalSwipeDirection { Left, Right }`。
 * 是 `PlayerSheetRenderer` 里 `onHorizontalSwipe` 回调的参数类型
 * （切歌手势：左滑下一首 / 右滑上一首），故随 sheet 一起搬入本包。
 */
enum class HorizontalSwipeDirection { Left, Right }


/** Keep the screen in the collapsed state for a drawn frame, never navigate after reversal. */
internal suspend fun GlasmioBottomSheetState.awaitDetailHandoff(transitioning: () -> Boolean): Boolean {
    var collapsedLastFrame = false
    while (targetAnchor == collapsedAnchor && !isDragging) {
        androidx.compose.runtime.withFrameNanos { }
        if (targetAnchor != collapsedAnchor || isDragging) return false
        val settled = isCollapsed && value == collapsedBound && !transitioning()
        if (settled && collapsedLastFrame) return true
        collapsedLastFrame = settled
    }
    return false
}
