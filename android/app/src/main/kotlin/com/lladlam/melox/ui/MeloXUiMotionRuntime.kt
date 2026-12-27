package com.lladlam.melox.ui

import android.os.SystemClock
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay

/**
 * 播放页「正在运动」的运行期总闸（2026-10-22）。
 *
 * ### 为什么要有它
 * 播放页有**三条**互不相干的时间线，各自在自己的 composable 里算 `isRunning`：
 *   ① 打开 / 收起播放页（`MeloXIOSNowPlayingSharedHost.transitionInFlight`）；
 *   ② 封面 / 歌词 / 队列三页互相 morph（`MeloXIOSNowPlayingScene.pageTransition`）；
 *   ③ 横竖屏切换（同一个 Scene 里的 `orientTransition`，竖横两套布局同场 300ms）。
 *
 * 但有两处「付钱方」**不在**这三条时间线的 composable 里，拿不到它们的布尔：
 *   · 流光背景网格（`MeloXFlowingLightBackdrop`，挂在 SharedHost）；
 *   · 回前台管线预热（`MeloXGlassPipelinePrewarm`，挂在 MeloXApp 根）。
 * 没有这个闸，它们只能靠各自猜时长（猜短了没覆盖，猜长了观感被削）。所以把三个布尔
 * 落成一个进程内读数，谁需要谁读。
 *
 * ### 三条硬约束（别违反）
 * 1. **只写布尔、只读布尔**：不存 fraction、不存进度、不进 `mutableStateOf`。
 *    存进度就等于把消费方拖进每帧重组 —— 本仓库已经在
 *    `SeekableTransitionState.fraction` 和 `expansionProgress` 上各踩过一次。
 *    `@Volatile` + 普通读写即可：消费方都是在自己的帧回调里取值，不需要订阅。
 * 2. **每个写者只写自己那一格**，读的时候 OR。三个写者分处三个 composable，
 *    共用一格会互相清掉（A 落定时把 B 的 true 写成 false）。
 * 3. **必须在离开组合时复位**（`DisposableEffect.onDispose`）。转屏 / 页面被移出组合时
 *    协程不会跑完，漏复位就是「背景永久降频」「预热永久不跑」这类难查的慢性病。
 */
internal object MeloXUiMotionRuntime {
    /** ① 打开 / 收起播放页的外壳转场。写者：`MeloXIOSNowPlayingSharedHost`。 */
    @Volatile
    var shellTransition: Boolean = false

    /** ② 播放页内三页互相 morph。写者：`MeloXIOSNowPlayingScene`。 */
    @Volatile
    var pageTransition: Boolean = false

    /** ③ 播放页横竖屏切换（竖横两套布局同场）。写者：`MeloXIOSNowPlayingScene`。 */
    @Volatile
    var orientationTransition: Boolean = false

    /**
     * ④ 首页歌单卡「原地展开 / 收回」的 morph。写者：`MeloXPlaylistDetailScreen`。
     *
     * ⚠ 它**不在播放页**，但付账方式和上面三条一模一样：那段 morph 每帧重绘一整页，
     *   而流光背景每 33~41ms 写一次网格位图 ⇒ 那一帧还要多付一次全页录制（`RenderNode`
     *   的 display list 被置脏）。2026-11-08 实测该 morph 掉帧尖峰 17 / 32 / 41ms
     *   （= 120Hz 下丢 1 / 4 / 5 个 vsync），用户口径「怎么卡卡的」。
     */
    @Volatile
    var cardExpand: Boolean = false

    // ── ⑤ 列表滚动「结算窗口」（2026-11-10 方案 B）──────────────────────────
    //
    // 用户口径：「歌单展开动画后**停留期**大部分时间段明显顿挫」。
    // 帧数据（framesF 后半程）：滚动/停留期帧间隔 40~53ms 一串 —— 正是流光背景
    // 每 42ms 写一次位图 → 整页 display list 置脏重录 → 出帧被锁死在 24fps 节律。
    // 冻结已覆盖动画期间（`anySurfaceMotion`），但**滚动期间**列表在动、背景仍在
    // 每 42ms 撞一次帧 —— 手指拖列表时锁帧感最明显。
    //
    // 方案：滚动期间背景**完全静止**（与动画期同一哲学、同一冻结分支），
    // 停止滚动后从静止帧无缝续播（`lastRenderNanos` 同步 ⇒ 相位不跳）。
    // 迟滞窗口 350ms：`isScrollInProgress` 在 fling 惯性段仍为 true，但最后一下
    // 减速很慢，取一个短窗口让「停止滚动」的判定干净利落，避免临界抖动。
    private const val SCROLL_SETTLE_MS = 350L

    /** 滚动结算窗口截止时刻（`elapsedRealtime`，与 `foregroundSettling` 同模式）。 */
    @Volatile
    private var scrollActiveUntilElapsed = 0L

    /**
     * 任何「需要冻结流光背景」的列表滚动中（首页歌单详情 / 发现页详情 / 歌词面板）。
     *
     * ⚠ 写者推荐走 [observeScrollForBackdropNudge]（轮询观测，见下）。
     *   本函数本身是纯时间戳写入：每次被调用都延后结算窗口 350ms，
     *   窗口自过期，没有「谁负责清标志」的慢性病。
     */
    fun markScrollActive() {
        scrollActiveUntilElapsed = SystemClock.elapsedRealtime() + SCROLL_SETTLE_MS
    }

    /** 是否还在滚动结算窗口内（读时间戳，不需要任何订阅/重组）。 */
    val scrollActive: Boolean
        get() = SystemClock.elapsedRealtime() < scrollActiveUntilElapsed

    /**
     * 滚动冻结门控（Composable）：给它一个滚动状态，滚动期间按帧刷新
     * [markScrollActive] 的时间戳窗口；组件离开组合自动停。
     *
     * ⚠ 观察用「轮询」而不是 `snapshotFlow`：`isScrollInProgress` 在滚动/惯性
     *   期间持续为 true，值不变化 ⇒ `snapshotFlow` 只在 0→1 时发射一次，
     *   之后窗口会自己过期、背景中途恢复重绘。这里用 100ms 轮询持续续窗口。
     */
    @Composable
    fun observeScrollForBackdropNudge(scrollState: ScrollableState?) {
        val latestScrollState by rememberUpdatedState(scrollState)
        LaunchedEffect(scrollState) {
            while (true) {
                if (latestScrollState?.isScrollInProgress == true) {
                    markScrollActive()
                }
                delay(SCROLL_POLL_MS)
            }
        }
    }

    /** 滚动观察轮询周期（100ms ≪ 350ms 窗口，保证窗口连续）。 */
    private const val SCROLL_POLL_MS = 100L

    /** 三条时间线只要有一条在跑，就算「播放页正在运动」。 */
    val anyPlayerMotion: Boolean
        get() = shellTransition || pageTransition || orientationTransition

    /**
     * 「任何需要让付钱方降档的整页运动」= 播放页三条时间线 **或** 卡片展开 morph。
     *
     * ⚠ 与 [anyPlayerMotion] 分开而不是并进去：玻璃管线预热（`MeloXGlassPipelinePrewarm`）
     *   那条必须只认播放页 —— 详情页里没有玻璃，把它拖进延后窗口纯属白等。
     */
    val anySurfaceMotion: Boolean
        get() = anyPlayerMotion || cardExpand

    // ── 回前台「结算窗口」（2026-10-22 第四轮）────────────────────────────────
    //
    // 用户口径：「退后台一段时间，打开迷你栏动画直接卡炸，第二次不卡」。
    // 实测（第 3 段 FrameMetrics）：回前台后的那段窗口 115 帧 / 79fps / 掉 45 帧，
    // 其中一帧 `commandIssue` 89.55ms；紧随其后的 `shell-transition` 是 121fps 掉 0。
    // ⇒ 坏的不是动画，是**回前台这一小段时间里别的东西在抢**：流光网格每帧重算、
    //   管线预热块（回前台 500ms 后画 120ms 的玻璃 + 驱动同步编译）。
    //
    // 所以开一个 1.5s 的「结算窗口」：这段时间里两个付钱方主动退到最低档，
    // 把帧让给用户真正要看的那一下（点迷你栏 → 展开播放页）。
    // ⚠ 这不是猜时长：窗口**只覆盖回前台后的第一小段**，过了就自动失效，
    //   而且消费方都是「降档」不是「冻结」，最长错过一帧网格更新。

    /** 结算窗口长度。实测坏窗口 1~1.4s，取 1.5s 整段盖住。 */
    private const val FOREGROUND_SETTLE_MS = 1_500L

    /** 结算窗口截止时刻（`elapsedRealtime`，含深睡，不会像 `uptimeMillis` 那样睡过去不算）。 */
    @Volatile
    private var settleUntilElapsed = 0L

    /**
     * 由 `MeloXAppVisibility` 在「本次启动来自一次真实的退后台」时调用。
     *
     * ⚠ 只由那**一个**写者调用：三个运动布尔已各有写者，这里再多人写就会互相截断。
     */
    fun markForegroundReturn() {
        settleUntilElapsed = SystemClock.elapsedRealtime() + FOREGROUND_SETTLE_MS
    }

    /** 是否还在回前台结算窗口内（读的是时间，不需要任何订阅/重组）。 */
    val foregroundSettling: Boolean
        get() = SystemClock.elapsedRealtime() < settleUntilElapsed
}
