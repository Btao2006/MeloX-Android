package com.lladlam.melox.ui.player.sheet


import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize

/**
 * 组合作用域上的**安全 launch**：作用域已离开组合时直接返回 null，绝不抛。
 *
 * 为什么必须有它：`rememberCoroutineScope()` 的 scope 一旦离场，
 *   · `launch` 会**同步**抛 `ForgottenCoroutineScopeException`
 *     （message = "rememberCoroutineScope left the composition"）；
 *   · 已在跑的协程则带着 `LeftCompositionCancellationException`
 *     （message = "The coroutine scope left the composition"）从 `finally` 里冒出来。
 * 本包的这些启动点（松手收尾 / 手势 finally / 播放回调）**都不在组合代码里**，
 * 抛出去就是主线程未捕获异常 = 崩溃。
 *
 * ⚠ 作用域的取消与这里的 `launch` 都发生在主线程 ⇒ 判活与启动之间没有竞态窗口。
 * ⚠ 调用方要自己处理「没启动」的语义（状态位/几何落位），不能假设协程一定跑。
 */
internal fun CoroutineScope.launchIfActive(
    start: CoroutineStart = CoroutineStart.DEFAULT,
    block: suspend CoroutineScope.() -> Unit,
): Job? = if (isActive) launch(start = start, block = block) else null

internal const val PlayerSheetStiffness = 300f
internal const val PlayerBackgroundHandoffEnd = 0.99f
internal const val PlayerMiniContentFadeEnd = 0.8f
internal const val PlayerPressHighlightFadeEnd = PlayerBackgroundHandoffEnd
internal const val PlayerContentAppearStart = 0.3f
internal const val PlayerContentAppearEnd = 0.9f
internal const val PlayerReleasePositionDamping = 0.9f

// Leave the mini bar toward the centre, then grow into the full-width endpoint.
// The same path runs backwards on interruption; no second resize after handoff.
internal fun playerImmersiveFlightRect(bounds: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    if (p == 0f || p == 1f) return bounds
    val arc = 4f * p * (1f - p)
    val inset = bounds.width * 0.09f * arc
    val drift = bounds.width * 0.12f * arc * (1f - p)
    return Rect(bounds.left + inset + drift, bounds.top + inset,
        bounds.right - inset + drift, bounds.bottom - inset)
}

internal fun playerPortraitFlightFade(progress: Float): Float =
    sheetBlend((progress - 0.3f) / 0.65f)

internal fun playerArtworkDetailAlpha(progress: Float): Float = sheetBlend((progress - .10f) / .67f)

internal fun miniGlassHandoff(progress: Float): Float = 1f - sheetBlend(progress / .085f)

private fun sheetBlend(value: Float): Float {
    val p = value.coerceIn(0f, 1f)
    return p * p * (3f - 2f * p)
}
// 迷你栏下沉（2026-11-28，**独立通道**，只在「上拉迷你栏 → 中途下拉 → 松手」时叠加）。
// 不参与 morph/top，不参与 state，不改任何关闭曲线 ⇒ 不会把别的下拉变成完整页关闭动画。
// 幅度 ∝ 松手速度，不设下限（拉回原位再松手 ≈ 0 ⇒ 直接收回）。
internal const val PlayerSinkDamping = 0.5f
internal const val PlayerSinkStiffness = 260f
internal const val PlayerSinkVelocityRef = 2600f
// 速度力度曲线（**连续**，不是硬阈值）：
//   ≤ Floor       ⇒ 力度 0     （慢速松手 = 直接收回，不下沉）
//   ≥ Full        ⇒ 力度 1     （快速松手 = 满幅下沉）
//   两者之间线性爬升 ⇒ 不会出现「幅度突然归零」的硬停。
internal const val PlayerSinkVelocityFloor = 250f
internal const val PlayerSinkVelocityFull = 1400f
internal const val PlayerSinkSkirtGain = 0.62f   // ≈24dp peak at ref speed
internal const val PlayerSinkDropGain = 0.21f    // ≈8dp peak at ref speed
// 背景页过冲：与下沉共用同一条时间线（直接读 sink 的实时值），不另起弹簧。
// Gain 是「外扩 px / 外壳纵向位移 px」，>1 表示背景比外壳鼓得更多。
internal const val PlayerBackgroundOvershootGain = 0.55f
// 横向外扩相对纵向的倍数，保持「整块往外鼓」而不是只往下垂。
internal const val PlayerBackgroundOvershootLateral = 0.45f
/**
 * 「从完整播放页用力下拉松手」时背景页的过冲放大幅度（2026-12-17 方案①）。
 *
 * 含义：`bgPulse` 满幅（=1）时背景页缩放额外放大 2.5%（≈ 屏幕宽 360dp × 2.5% ≈ 9dp/边）。
 * 只被 `MeloXApp` 的背景页 graphicsLayer 消费，**不进外壳几何**。
 */
internal const val PlayerBackgroundPageOvershootScale = 0.025f
/** 背景页过冲弹簧的阻尼：欠阻尼 ⇒ 鼓出去再收回（比下沉的 0.5 稍紧，避免晃）。 */
internal const val PlayerBackgroundPageOvershootDamping = 0.55f
/** 触发下限：低于此速度直接不鼓（慢速松手读作「没甩」）。与下沉用同一口径。 */
internal const val PlayerBackgroundPageOvershootVelocityFloor = 250f
internal const val PlayerBackgroundPageOvershootVelocityFull = 1400f
/**
 * 把「力度 0..1」换算成弹簧初速（单位：过冲量的倍数/秒）。
 *
 * `bgPulse` 从 0 出发、靠初速冲出峰值：ζ=0.55 / stiffness=300 时 **v0=1 的峰值只有 0.0361**
 * ⇒ 要「力度 1 ⇒ 峰值 1（满幅）」，初速必须 ≈1/0.0361 = 27.7。
 * （解析解：ω=17.32、ω_d=14.47、t_peak=68.3ms、残差 1% 约 483ms。）
 */
internal const val PlayerBackgroundPageOvershootImpulse = 27.7f
/**
 * 背景页过冲的**看门狗上限**（2026-12-17 用户：「加固动画机制，不想出现动画丢失」）。
 *
 * 正常收敛 ~480ms。给到 1.2s 是为了「无论协程因为什么原因不收敛，最多 1.2s 必然归零」——
 * 超时后 `withTimeoutOrNull` 返回 null，`finally` 把 `running` 翻 false ⇒ `value` 读 0。
 * ⚠ 不是调参旋钮，别为了「弹久一点」改它；弹的时长由 ζ/stiffness 决定。
 */
internal const val PlayerPageOvershootWatchdogMillis = 1_200L

internal fun playerSheetSpring() = spring<Dp>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = PlayerSheetStiffness,
)

internal fun GlasmioBottomSheetState.syncPlaybackVisibility(hasCurrentMediaItem: Boolean) {
    // Restoration can finish before dismissal settles. Reverse its target instead
    // of waiting for isDismissed, while preserving expansion and user gestures.
    if (hasCurrentMediaItem) {
        if (targetAnchor == dismissedAnchor) collapseSoft()
    } else if (targetAnchor != dismissedAnchor) {
        dismiss()
    }
}

internal fun easeInCubic(value: Float): Float = value.coerceIn(0f, 1f).let { it * it * it }
internal fun easeOutCubic(value: Float): Float = 1f - easeInCubic(1f - value)
internal fun playerBackgroundAlpha(progress: Float) = sheetBlend(progress / PlayerBackgroundHandoffEnd)

/**
 * 转场玻璃的**投影强度**（0..1）。
 *
 * 🔴🔴 2026-12-07 R48（真机逐帧亮度 + 投影消融 A/B 定案）：
 *   旧口径 = `1 - playerBackgroundAlpha(p)`，收起方向 p→0 时回到 **满强度 1.0**。
 *   而落定后的迷你栏**本身就有投影**（`GlassSurface` 的 navigation 阴影）。
 *   ⇒ 整条尾部（p 0.114→0，弹簧实测 460ms）是「两层投影叠加」，
 *     转场层一停画，这份满强度投影**在一帧内消失** = 端点跳变。
 *   实测（红米 K20 Pro，收起末段逐帧亮度）：右端点单帧跃升 **+75.07**；
 *   关掉投影后降到 **+32.00**（-57%）。
 *   投影 blur 15dp、横向外扩 ~41px，在迷你栏**左右两个圆端**外扩最宽
 *   ⇒ 正是用户描述的「左右两个端点范围变化最明显」。
 *
 *   修法：在 [0.02, 0.15] 区间做 smoothstep 斜坡，p→0 时把投影平滑收到 0，
 *   把落定后的阴影**完全让给迷你栏自己的那份**。p≥0.15 时与原行为逐像素一致
 *   （展开主段、展开落定态都不受影响）。
 */
internal fun playerTransitionShadowAlpha(progress: Float): Float {
    val base = 1f - playerBackgroundAlpha(progress)
    val t = ((progress - 0.02f) / (0.15f - 0.02f)).coerceIn(0f, 1f)
    val ramp = t * t * (3f - 2f * t)
    return base * ramp
}

internal fun playerPressHighlightAlpha(progress: Float) = 1f - easeOutCubic(progress / PlayerPressHighlightFadeEnd)
internal fun playerPressHighlightRect(sourceSize: Size, container: Rect) = Rect(container.topLeft, sourceSize)
internal fun playerMiniContentAlpha(progress: Float) = 1f - easeOutCubic(progress / PlayerMiniContentFadeEnd)
internal fun playerContentAlpha(progress: Float) = sheetBlend(
    (progress - PlayerContentAppearStart) / (PlayerContentAppearEnd - PlayerContentAppearStart),
)

internal fun playerCoverSwipeStartsInside(
    enabled: Boolean,
    position: Offset,
    artwork: Rect,
    clip: Rect?,
    opacity: Float,
): Boolean = enabled && opacity > 0f && !artwork.isEmpty && artwork.contains(position) &&
    (clip == null || clip.contains(position))

/** Keep the page rigid until the user releases the drag. */
internal fun playerClosingDragFrame(host: Rect, progress: Float, travel: Float) = PlayerSheetMotionFrame(
    host.translate(Offset(0f, (1f - progress.coerceIn(0f, 1f)) * travel)), 1f,
)

/**
 * 松手回弹帧 —— **逐字保持基线**（从播放页下拉关闭本来就有的那点纵向拉伸）。
 * 用户明确要求：这一种情形「改怎么样就怎么样」，不许掺任何新东西。
 */
internal fun playerReleaseFrame(
    start: PlayerSheetMotionFrame,
    target: Rect,
    returning: Boolean,
    remaining: Float,
    top: Float,
): PlayerSheetMotionFrame {
    val fraction = remaining.coerceIn(0f, 1f)
    val bounds = playerContainerRect(target, start.bounds, fraction)
    return PlayerSheetMotionFrame(
        bounds.translate(Offset(0f, top - bounds.top)),
        mix(if (returning) 1f else 0f, start.morphProgress, fraction),
    )
}

/**
 * 迷你栏「下沉」——**完全独立**的一条通道，不参与任何关闭动画。
 *
 * 只做一件事：把当帧的外壳矩形整体往下推 `drop`，并让下边缘再多 `skirt`。
 * 它不改 morph/top、不改 state、不改关闭曲线 ⇒ 不会把任意下拉变成
 * 「播放页完整下拉」那套动画（之前的错误就是把它塞进了 [PlayerSheetRelease]）。
 * 由「上拉迷你栏 → 中途下拉 → 松手」触发，幅度 ∝ 松手速度；归零后无任何残留。
 */
internal class PlayerSheetSink {
    private val drop = Animatable(0f)
    private val skirt = Animatable(0f)
    private var job: Job? = null
    private var scope: CoroutineScope? = null
    var isActive by mutableStateOf(false)
        private set

    /** 当前应叠加到外壳矩形上的 (整颗下移, 下缘额外拉长)，单位 px。 */
    val offset: Offset get() = Offset(0f, drop.value)
    val skirtExtra: Float get() = skirt.value

    fun play(owner: CoroutineScope, velocityY: Float) {
        // 🔴 2026-12-17 加固：scope 已取消时直接放弃 —— 否则 `launch` 一行不执行、
        //   `isActive` 却已置 true（finally 永不执行）⇒ 下沉量恒被算进外壳几何。
        if (!owner.isActive) return
        scope = owner
        val speed = kotlin.math.abs(velocityY).coerceAtMost(PlayerSinkVelocityRef * 1.6f)
        // 判据是**速度**，不是松手位置（2026-11-28 用户口径）。
        // ⛔ 不能用硬阈值：`speed <= 阈值 ⇒ return` 会让幅度在边界上从满幅直接跳到 0，
        //    表现就是「有时硬生生停住」。改成从 [PlayerSinkVelocityFloor] 到
        //    [PlayerSinkVelocityFull] 连续爬升的力度，阈值以下自然衰减到 0，无跳变。
        val strength = ((speed - PlayerSinkVelocityFloor) /
            (PlayerSinkVelocityFull - PlayerSinkVelocityFloor)).coerceIn(0f, 1f)
        android.util.Log.i("MeloXSink", "PLAY vy=$velocityY speed=$speed strength=$strength")
        if (strength <= 0f) return
        job?.cancel()
        job = owner.launch(start = CoroutineStart.UNDISPATCHED) {
            // 与 `PlayerPageOvershoot` 同一条加固：状态在协程体内置位，
            // 协程不启动就不会留下 true（UNDISPATCHED 会同步跑到这里，语义不变）。
            // ⚠ 必须写 `this@PlayerSheetSink`：本文件 import 了 `kotlinx.coroutines.isActive`
            //   （给 `owner.isActive` 用），它在协程体内会**遮蔽**同名成员属性 ⇒
            //   裸写 `isActive = true` 被解析成给扩展属性赋值 = 「val cannot be reassigned」。
            this@PlayerSheetSink.isActive = true
            drop.snapTo(0f)
            skirt.snapTo(0f)
            try {
                coroutineScope {
                    launch {
                        drop.animateTo(0f, spring(
                            dampingRatio = PlayerSinkDamping,
                            stiffness = PlayerSinkStiffness,
                            visibilityThreshold = 0.1f,
                        ), initialVelocity = speed * strength * PlayerSinkDropGain)
                    }
                    launch {
                        skirt.animateTo(0f, spring(
                            dampingRatio = PlayerSinkDamping,
                            stiffness = PlayerSinkStiffness,
                            visibilityThreshold = 0.1f,
                        ), initialVelocity = speed * strength * PlayerSinkSkirtGain)
                    }
                }
            } finally {
                // ⚠ 同 `PlayerPageOvershoot`：cancel 后不能在这里 snapTo（会抛
                //   CancellationException、把 isActive 留在 true）。先翻状态；
                //   `offset` / `skirtExtra` 只在 `isActive` 为真时被消费（见 `motionFrame`）。
                this@PlayerSheetSink.isActive = false
            }
        }
    }

    /** 新的手势接管：立刻清掉，避免残留位移与跟手打架。 */
    fun reset() {
        job?.cancel()
        job = null
        // ⚠ 先翻状态再借协程归位：`isActive = false` 之后 `offset` / `skirtExtra`
        //   已不再被 `motionFrame` 消费 ⇒ 即使归位协程没跑成，屏幕上也读不到残留值。
        isActive = false
        val owner = scope ?: return
        if (!owner.isActive) return
        owner.launch(start = CoroutineStart.UNDISPATCHED) {
            drop.snapTo(0f)
            skirt.snapTo(0f)
        }
    }
}

/**
 * 基线（`morph` 尺寸 ζ=1 + `top` 纵向 ζ=[PlayerReleasePositionDamping]）**逐字保持原样**，
 * 那是「从播放页下拉关闭」本来就有的一次纵向拉伸，用户要求不要动它。
 * 下沉由 [PlayerSheetSink] 独立负责，**不进入**这里。
 */
internal class PlayerSheetRelease {
    private val morph = Animatable(1f)
    private val top = Animatable(0f)
    /**
     * `settle()` 时记住的 owner scope —— 只给 [reset] 归位两根弹簧用
     * （`Animatable.snapTo` 是 suspend，非 suspend 的 `reset()` 只能借协程调）。
     */
    private var scope: CoroutineScope? = null
    private var start by mutableStateOf<PlayerSheetMotionFrame?>(null)
    private var target = Rect.Zero
    /**
     * 本次回弹是「落回展开」还是「落回收起」。
     *
     * 🔴 2026-12-14：改为对外只读暴露 —— `PlayerSheetLayers.cachedMotionFrame` 需要按
     * 方向决定是否继续采用 [frame]。关闭方向的回弹（`returning=false`）朝迷你栏几何
     * 收敛、与 `state.progress` 无关；一旦 sheet 目标翻回展开（点击迷你栏打断关闭），
     * 它若继续持有几何，外壳会卡在迷你栏形状直到 `reset()` ⇒ 「卡一下再跳变」。
     */
    var returning = false
        private set
    var isRunning by mutableStateOf(false)
        private set
    val frame: PlayerSheetMotionFrame? get() = start?.let {
        playerReleaseFrame(it, target, returning, morph.value, top.value)
    }

    suspend fun settle(
        start: PlayerSheetMotionFrame,
        target: Rect,
        returning: Boolean,
        velocityY: Float,
        // 归位用（`reset()` 是非 suspend，只能借协程调 snapTo）。
        owner: CoroutineScope? = null,
    ) {
        if (owner != null) scope = owner
        this.target = target
        this.returning = returning
        morph.snapTo(1f)
        top.snapTo(start.bounds.top)
        this.start = start
        isRunning = true
        try {
            coroutineScope {
                launch {
                    morph.animateTo(0f, spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = PlayerSheetStiffness,
                        visibilityThreshold = 0.0001f,
                    ))
                }
                launch {
                    top.animateTo(target.top, spring(
                        dampingRatio = if (returning) Spring.DampingRatioNoBouncy else PlayerReleasePositionDamping,
                        stiffness = PlayerSheetStiffness,
                        visibilityThreshold = 0.1f,
                    ), initialVelocity = velocityY)
                }
            }
        } finally {
            isRunning = false
        }
    }

    /**
     * 清空 [start]（⇒ [frame] 返回 null，几何所有权交还 `motionPath`），
     * 并把两根弹簧**归位到静止值**（`morph = 1`、`top = 0`）。
     *
     * 🔴 2026-12-17 加固：原来只清 `start`，`morph`/`top` 停在半途值。
     *   那条路径靠「下一次 `settle()` 会 `snapTo` 覆盖」兜着 —— 是**脆弱**而非已坏，
     *   但只要将来有人加一条「reset 后直接读弹簧」的路径，就会拿到半途几何。
     *   现在把它变成结构性保证：reset 之后不可能读到半途值。
     */
    fun reset() {
        // ⚠ `updateFrozenBounds()` 由 `SideEffect` 驱动 = **每次重组都会调**。
        //   没有残留时直接返回：否则每次重组都白起一个协程做无意义的 snapTo。
        if (start == null) return
        start = null
        // ⚠ `snapTo` 是 suspend ⇒ 借 [scope] 起一个协程。scope 已死（dispose）时
        //   跳过：此时整个 layers 正在销毁，没有读者了，残留值不会呈现到屏幕上。
        val owner = scope ?: return
        if (!owner.isActive) return
        owner.launch(start = CoroutineStart.UNDISPATCHED) {
            morph.snapTo(1f)
            top.snapTo(0f)
        }
    }
}

/**
 * 背景页（**首页后退页**）「往外鼓」的过冲通道 —— 2026-12-17 用户方案①。
 *
 * ### 为什么是独立类（不挂在 `PlayerSheetRelease` 里）
 * 用户 2026-12-17：「我想要上拉到一半，用力甩回去，背景也有过冲」。
 * 那一步走的是 **`PlayerSheetSink`**（外壳下移 + 下缘拉长），**根本进不到
 * `PlayerSheetRelease`**（`endDrag` 开头 `if (!closingDrag) return`，而 `closingDrag`
 * 只在 `beginClosingDrag()` 里置位、那里又 `if (!state.isExpanded) return`）。
 * ⇒ 过冲量若留在 release 里，只有「从完整播放页下拉」那条路看得到。
 * ⇒ 提成独立类、由 `PlayerSheetLayers` 单一持有，两条路径各 `kick()` 一次，
 *   共用同一个 `Animatable`（不会出现两套弹簧抢同一份几何）。
 *
 * ### 为什么安全
 * · **不进外壳几何**：只被 `MeloXApp` 背景页的 graphicsLayer 消费（乘一个 scale 增量），
 *   外壳仍是 `morph`(ζ=1) + `top`(ζ=0.9) 两根弹簧 ⇒ 不可能重现 11-28 的「膨胀放大」。
 * · **跟设置开关走**：消费那层只在 `recedeEnabled` 打开时才挂载 ⇒ 开关关时天然不生效。
 * · **打断即归零**：[value] 用 [running] 门控；被 cancel 时协程停在半路的值不会残留。
 */
internal class PlayerPageOvershoot {
    private val pulse = Animatable(0f)
    private var job: Job? = null
    private var scope: CoroutineScope? = null
    /**
     * 代数计数器：每次 [kick] / [reset] 自增，协程收尾时只认「自己那一代」。
     *
     * ⚠ 为什么不用 `job === self`：`launch(start = UNDISPATCHED)` 的协程体在
     *   `launch` **返回之前**就同步执行了，此刻 `job` 字段还没被赋上新值（仍是旧 job
     *   或 null）⇒ 若协程体同步跑完，收尾判断会误判、`running` 停在 true。
     */
    private var epoch = 0
    var running by mutableStateOf(false)
        private set

    /** 当前过冲量（0..1，1 = 满幅 = `PlayerBackgroundPageOvershootScale`）。 */
    val value: Float get() = if (running) pulse.value else 0f

    /**
     * 松手时踢一脚。`velocityY` = 松手速度（px/s，正 = 向下 = 朝收起方向）。
     * 力度按速度 250→1400 线性爬升（与下沉通道同一口径，无硬阈值跳变）。
     */
    fun kick(owner: CoroutineScope, velocityY: Float) {
        // 🔴 2026-12-17 加固①：scope 已经取消（页面离开组合 / `dispose`）时直接放弃。
        //   否则下面 `owner.launch` 不会执行任何一行 ⇒ 若在 launch 前先置 `running = true`，
        //   它会**永远停在 true**（finally 永不执行）⇒ 背景页永久放大。
        if (!owner.isActive) return
        val speed = kotlin.math.abs(velocityY)
        val strength = ((speed - PlayerBackgroundPageOvershootVelocityFloor) /
            (PlayerBackgroundPageOvershootVelocityFull -
                PlayerBackgroundPageOvershootVelocityFloor)).coerceIn(0f, 1f)
        if (strength <= 0f) return
        scope = owner
        job?.cancel()
        // ⚠ 代数必须在 `launch` **之前**自增：UNDISPATCHED 会在 launch 返回前就跑协程体，
        //   若在体内自增，收尾判断与新一轮 kick 的顺序就不可控了。
        val myEpoch = ++epoch
        job = owner.launch(start = CoroutineStart.UNDISPATCHED) {
            // 🔴 加固②：`running = true` 移进协程体内（`UNDISPATCHED` 会同步执行到这里，
            //   语义与原来「launch 前赋值」完全一致），但**不会**在协程不启动时留下 true。
            running = true
            pulse.snapTo(0f)
            try {
                // 🔴 加固④：看门狗。任何原因（未来新增的 await / 被外部 suspend 挂住）
                //   让协程不收敛，最多 1.2s 就强制归零，背景页不会永久放大。
                //   正常收敛 ~480ms，远小于这个上限 ⇒ 正常路径不受影响。
                withTimeoutOrNull(PlayerPageOvershootWatchdogMillis) {
                    pulse.animateTo(0f, spring(
                        dampingRatio = PlayerBackgroundPageOvershootDamping,
                        stiffness = PlayerSheetStiffness,
                        // 阈值 0.01（= 满幅 1% ≈ 缩放 0.025%）：肉眼早已看不出，
                        // 但把收敛压到 ~480ms，不超过 morph 那根 ζ=1 弹簧（~650ms）。
                        visibilityThreshold = 0.01f,
                    ), initialVelocity = strength * PlayerBackgroundPageOvershootImpulse)
                }
            } finally {
                // 🔴 加固③：这里**不能**调 `pulse.snapTo(0f)`。协程被 cancel 后
                //   `snapTo` 会立刻抛 CancellationException ⇒ 后面的 `running = false`
                //   永远不执行 ⇒ 反而制造出「永久放大」。先翻状态是唯一安全的顺序。
                //   pulse 的残值不会被读到：[value] 用 `running` 门控；下一次 kick
                //   开头也会 `snapTo(0f)` 清掉。
                if (epoch == myEpoch) running = false
            }
        }
    }

    /** 新手势接管 / 打开方向接管：立刻归零，避免残留放大。 */
    fun reset() {
        job?.cancel()
        job = null
        // ⚠ 自增代数：让被 cancel 的旧协程在 finally 里看到 `epoch != myEpoch` ⇒
        //   不会把我们刚设的 `running = false` 再翻一次（翻也没害，但语义要干净）。
        epoch++
        running = false
        val owner = scope ?: return
        if (!owner.isActive) return
        owner.launch(start = CoroutineStart.UNDISPATCHED) { pulse.snapTo(0f) }
    }
}

internal fun playerContainerRect(source: Rect, target: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    return Rect(
        mix(source.left, target.left, p), mix(source.top, target.top, p),
        mix(source.right, target.right, p), mix(source.bottom, target.bottom, p),
    )
}

/** Landscape pages retain their layout size while the shell reveals or crops them. */
internal fun playerFullContentRect(container: Rect, host: Rect): Rect {
    val scale = if (host.width > host.height) 1f else container.width / host.width.coerceAtLeast(1f)
    return Rect(container.topLeft, Size(host.width * scale, host.height * scale))
}

// The transition Canvas draws a full-size page translated and (portrait only) scaled
// inside a clipped shell. The Compose controls still live at their final coordinates.
// Keep the *drawn* frame, not the next animation tick, for hit testing a new DOWN.
internal class PlayerInputFrame(
    val host: Rect,
    val shell: Rect,
    val content: Rect,
    val artwork: Rect? = null,
    val artworkTarget: Rect? = null,
) {
    fun pressOffset(point: Offset): Offset? {
        if (!host.isUsable() || !shell.contains(point) || !content.isUsable() || !content.contains(point)) return null
        val onCover = artwork != null && artwork.contains(point) && artworkTarget?.isUsable() == true
        val from = if (onCover) requireNotNull(artwork) else content
        val to = if (onCover) requireNotNull(artworkTarget) else host
        val logical = Offset(
            to.left + (point.x - from.left) * to.width / from.width,
            to.top + (point.y - from.top) * to.height / from.height,
        )
        return if (host.contains(logical)) logical - point else null
    }
}

// Animation work (lyrics, background etc.) can remain throttled. Input ownership
// depends on where the sheet is going, not whether the spring has completely stopped.
internal val GlasmioBottomSheetState.acceptsPlayerInput: Boolean
    get() = targetAnchor == expandedAnchor && !isDragging

internal data class PlayerSheetMotionFrame(val bounds: Rect, val morphProgress: Float) {
    operator fun plus(other: PlayerSheetMotionFrame) = PlayerSheetMotionFrame(
        Rect(bounds.left + other.bounds.left, bounds.top + other.bounds.top,
            bounds.right + other.bounds.right, bounds.bottom + other.bounds.bottom),
        morphProgress + other.morphProgress,
    )
    operator fun minus(other: PlayerSheetMotionFrame) = this + other * -1f
    operator fun times(scale: Float) = PlayerSheetMotionFrame(
        Rect(bounds.left * scale, bounds.top * scale, bounds.right * scale, bounds.bottom * scale),
        morphProgress * scale,
    )
}

/**
 * 外壳几何的方向（打开 / 关闭），只用于圆角曲线选择。
 *
 * 2026-11-30（用户：「关闭动画中点击迷你栏，要能打断返回动画、按当前进度反向执行进入动画」）：
 *   原实现**只在 progress 精确到达端点（1f / 0f）后才翻转方向**。关闭动画进行到一半
 *   （progress≈0.4、closing=true）被点迷你栏打断、`state.expand()` 让 progress 回升时，
 *   `closing` 仍卡在 true ⇒ 圆角一直按「关闭」曲线算（从全屏 0 圆角插值回迷你栏胶囊圆角），
 *   肉眼就是「背景页缩小」，而且后续 `closing` 一直不翻 ⇒ 再次打开时动画按关闭口径走、
 *   看起来「动画消失」。
 *
 *   ⇒ 改为**监测 progress 的实际移动方向**：上升=打开、下降=关闭，方向一旦反转立刻翻转
 *   [closing]，不再等端点。这样中途打断能在同一帧切回正确曲线。
 *
 *   ⚠ 防抖：spring 在端点附近会有亚像素级反向抖动（0.999→0.998→0.999）。若用纯符号判断，
 *   这些抖动会把方向反复翻转 ⇒ 圆角抖。用 [DirectionEpsilon] 死区滤掉：只有一帧内变化
 *   超过该阈值才认作真实方向变更。阈值远小于任何肉眼可辨的圆角变化，翻转延迟至多一帧、
 *   且发生在 progress 几乎没动时，观感零差。
 *   ⚠ 端点逻辑不单独保留：它是 delta 方向的特例（从 1f 下降=delta<0），用 delta 已覆盖；
 *   两条并存反而会在「构造函数 initialized 端点 + 首帧」时重复翻转。
 */
internal class PlayerSheetMotionPath(initiallyClosing: Boolean) {
    companion object {
        /** 一帧内 progress 变化小于此值视为抖动，不判方向（见类注释）。 */
        private const val DirectionEpsilon = 0.001f
    }

    var closing = initiallyClosing
        private set
    private var previousProgress: Float? = null

    fun reset(closing: Boolean, progress: Float) {
        this.closing = closing
        previousProgress = progress.coerceIn(0f, 1f)
    }

    fun frame(progress: Float, base: (Float, Boolean) -> PlayerSheetMotionFrame): PlayerSheetMotionFrame {
        val p = progress.coerceIn(0f, 1f)
        val previous = previousProgress
        if (previous != null) {
            val delta = p - previous
            // delta>0 = 正在打开（progress 上升）；delta<0 = 正在关闭。
            // 与当前 closing 不符 ⇒ 方向被中途打断反转，立刻翻过来。
            if (delta > DirectionEpsilon && closing) {
                closing = false
            } else if (delta < -DirectionEpsilon && !closing) {
                closing = true
            }
        }
        previousProgress = p
        return base(p, closing)
    }
}

internal fun playerClosingCornerRadius(source: Float, screen: Float, progress: Float): Float =
    mix(source, screen, progress.coerceIn(0f, 1f))

/** Preserve the measured leading and top insets as the container moves. */
internal fun playerMiniContentOrigin(
    content: Rect,
    sourceContainer: Rect,
    container: Rect,
): Offset = Offset(
    content.left + container.left - sourceContainer.left,
    content.top + container.top - sourceContainer.top,
)

internal fun playerMiniTrailingOrigin(
    content: Rect,
    sourceContainer: Rect,
    container: Rect,
    rightAnchored: Boolean,
): Offset = Offset(
    if (rightAnchored) container.right - (sourceContainer.right - content.left)
        else container.left + content.left - sourceContainer.left,
    container.top + content.top - sourceContainer.top,
)

internal class PlayerMiniTrailingAnchor {
    private var opening: Boolean? = null

    fun anchorsRight(startProgress: Float): Boolean =
        opening ?: (startProgress < 0.5f).also { opening = it }

    fun reset() { opening = null }
}

internal fun playerContainerCornerRadius(source: Float, target: Float, progress: Float): Float =
    if (progress >= 1f) 0f else mix(source, target, progress.coerceAtLeast(0f))

internal fun playerArtworkRect(source: Rect, target: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    val centerX = mix(source.center.x, target.center.x, easeOutCubic(p))
    val centerY = mix(source.center.y, target.center.y, mix(easeInCubic(p), p, 0.4f))
    val scale = mix(1f, target.width / source.width.coerceAtLeast(1f), p)
    val width = source.width * scale
    val height = mix(source.height, target.height, p)
    return Rect(centerX - width / 2, centerY - height / 2, centerX + width / 2, centerY + height / 2)
}

internal fun playerContainerAnchoredArtworkRect(
    source: Rect,
    target: Rect,
    sourceContainer: Rect,
    targetContainer: Rect,
    progress: Float,
): Rect {
    val p = progress.coerceIn(0f, 1f)
    val artwork = playerArtworkRect(source, target, p)
    val container = playerContainerRect(sourceContainer, targetContainer, p)
    val left = container.left + mix(
        source.left - sourceContainer.left,
        target.left - targetContainer.left,
        p,
    )
    val top = container.top + mix(
        source.top - sourceContainer.top,
        target.top - targetContainer.top,
        p,
    )
    return Rect(left, top, left + artwork.width, top + artwork.height)
}

internal fun playerDragOpens(velocityY: Float, lastDeltaY: Float, originOpen: Boolean): Boolean = when {
    velocityY < 0f -> true
    velocityY > 0f -> false
    lastDeltaY < 0f -> true
    lastDeltaY > 0f -> false
    else -> originOpen
}

internal fun playerDragValue(value: Float, deltaPx: Float, density: Float, collapsed: Float, expanded: Float): Float =
    (value - deltaPx / density).coerceIn(collapsed, expanded.coerceAtLeast(collapsed))

internal fun Rect.isUsable() = width > 0f && height > 0f

internal data class PlayerArtworkGeometry(
    val bounds: Rect,
    val layoutSize: IntSize,
    val opacity: Float = 1f,
    val clipBounds: Rect? = null,
)

/** The mini-player stays opaque while an offscreen expanded endpoint can disappear. */
internal fun playerArtworkOpacity(targetOpacity: Float, progress: Float): Float =
    mix(1f, targetOpacity.coerceIn(0f, 1f), progress.coerceIn(0f, 1f))

/** Expand the viewport continuously as the shared cover returns to the mini-player. */
internal fun playerArtworkClipRect(targetClip: Rect, host: Rect, progress: Float): Rect =
    playerContainerRect(host, targetClip, progress).translate(-host.topLeft)

internal fun playerArtworkTargetGeometry(
    explicitGeometry: PlayerArtworkGeometry?,
    host: Rect,
    playbackScale: Float? = null,
    measuredGeometry: () -> PlayerArtworkGeometry,
): PlayerArtworkGeometry = explicitGeometry?.let {
    // Explicit visual bounds are host-local; logical image size is never visual size.
    it.copy(
        bounds = it.bounds.translate(host.topLeft),
        clipBounds = it.clipBounds?.translate(host.topLeft),
    )
} ?: measuredGeometry().let { measured ->
    if (playbackScale == null || !measured.bounds.isUsable() ||
        measured.layoutSize.width <= 0 || measured.layoutSize.height <= 0
    ) return@let measured
    // Hidden layer transforms may retain an old playback scale; the center is stable.
    val halfWidth = measured.layoutSize.width * playbackScale / 2f
    val halfHeight = measured.layoutSize.height * playbackScale / 2f
    val center = measured.bounds.center
    measured.copy(bounds = Rect(
        center.x - halfWidth, center.y - halfHeight,
        center.x + halfWidth, center.y + halfHeight,
    ))
}

internal fun playerSharesArtwork(
    transitioning: Boolean,
    enabled: Boolean,
    sourceAvailable: Boolean,
    source: Rect,
    target: Rect,
    host: Rect,
): Boolean = transitioning && enabled && sourceAvailable &&
    source.isUsable() && target.isUsable() && host.isUsable()

internal fun mix(start: Float, end: Float, progress: Float) = start + (end - start) * progress


internal class PlayerPressRelease {
    private var previousProgress = 0f
    private var remaining = 1f

    /**
     * meilox 原文如此：**没有** `progress <= 0f → 0f` 的特例。
     *
     * 之前加那个特例是为了「避免收敛到 collapsed 时复活 opening 矩形」，
     * 但它会让 fraction 在 `progress` 跨过 0 的那一帧**阶跃**到 0
     * ⇒ `openingBounds` 从「按下冻结矩形 → 真实迷你栏」瞬间切换
     * ⇒ 转场玻璃的折射参考尺寸跳变（用户反复报的「折射跳变」）。
     * 而正常衰减 `remaining * (progress / previousProgress)` 本身就
     * 随 progress → 0 连续趋零，不需要特例。
     */
    fun fraction(progress: Float): Float = if (previousProgress > 0f) {
        remaining * (progress / previousProgress).coerceIn(0f, 1f)
    } else remaining

    fun update(progress: Float) {
        remaining = fraction(progress)
        previousProgress = progress
    }

    fun reset() {
        previousProgress = 0f
        remaining = 1f
    }
}

internal fun playerUntransformRect(rect: Rect, visual: Rect, layout: Rect): Rect {
    if (!visual.isUsable()) return rect
    return Rect(
        layout.left + (rect.left - visual.left) * layout.width / visual.width,
        layout.top + (rect.top - visual.top) * layout.height / visual.height,
        layout.left + (rect.right - visual.left) * layout.width / visual.width,
        layout.top + (rect.bottom - visual.top) * layout.height / visual.height,
    )
}

/** Return directly to the settled layout, retaining continuity for an interrupted opening. */
internal fun playerMiniTransitionBounds(
    capturedBounds: Rect,
    capturedContainer: Rect?,
    pressedContainer: Rect?,
    currentBounds: Rect,
    openingFraction: Float,
    progress: Float,
): Rect {
    if (capturedContainer == null) return currentBounds
    val opening = pressedContainer?.let {
        playerUntransformRect(capturedBounds, capturedContainer, it)
    } ?: capturedBounds
    val destination = currentBounds.takeIf { it.isUsable() } ?: capturedBounds
    val p = progress.coerceIn(0f, 1f)
    // The shell already interpolates this endpoint toward the full player by p.
    // Remove that interpolation from the remaining opening fraction: a full-player
    // return uses only the final destination, while an early reversal stays continuous.
    val originWeight = if (p < 1f) ((openingFraction - p) / (1f - p)).coerceIn(0f, 1f) else 0f
    return playerContainerRect(destination, opening, originWeight)
}

internal fun playerMiniLayoutRect(
    visualContainer: Rect?,
    localPressedBounds: Rect,
    layoutSize: IntSize,
    fallback: Rect,
): Rect = if (visualContainer?.isUsable() == true && localPressedBounds.isUsable() &&
    layoutSize.width > 0 && layoutSize.height > 0
) {
    playerUntransformRect(
        Rect(0f, 0f, layoutSize.width.toFloat(), layoutSize.height.toFloat()),
        localPressedBounds,
        visualContainer,
    )
} else fallback
