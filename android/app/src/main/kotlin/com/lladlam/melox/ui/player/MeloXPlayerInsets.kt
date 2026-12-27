package com.lladlam.melox.ui.player

import android.view.View
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.lladlam.melox.BuildConfig
import com.lladlam.melox.ui.layout.rememberMeloXWindowInfo
import kotlinx.coroutines.delay

/**
 * 播放页安全区 inset 的**跨注销缓存**（px）。
 *
 * ⚠ 为什么必须是模块级、而不是 `remember`：
 *   `MeloXIOSNowPlayingScene` 的竖屏 / 横屏两套布局是**同一条** `orientTransition`
 *   （`MeloXIOSNowPlayingSharedHost` 里 `updateTransition(isLandscape)`）下的两个
 *   `Transition.AnimatedVisibility`。转屏时旧布局 `exit` 跑完即被 **dispose**，
 *   里面所有 `remember`（含下面两个 padding 助手的 inset 状态）全部丢失；转回竖屏时
 *   竖屏子树是**全新组合**，只能重新向系统要一次 inset。
 *
 *   而转屏后最初若干帧 `ViewCompat.getRootWindowInsets(view)` 仍是**旧方向的值**
 *   （横屏：状态栏被沉浸藏掉 ⇒ top = 0；手势条在侧边 ⇒ navigationBars.bottom = 0），
 *   要等下一次 inset 派发才更新 ⇒ 那一小段时间里顶部 / 底部 padding **双双为 0**：
 *     · 顶部曲名行 / 收藏 / 更多**顶上去了**（少一整条状态栏高）；
 *     · 底部走带 + 三键**掉到屏幕最底**（少一整条导航栏高）。
 *   随后 inset 到位，两端再各自「归位」——即用户报的
 *   「转竖屏时顶部歌名和按钮下移归位、底部三按钮偏下再上移归位」（2026-10-08）。
 *
 *   ⇒ 缓存**上一次在竖屏窗口下读到的真实值**，让重建后的第一帧就有正确 padding，
 *     整段转屏不再有位移。（与 [meloXPlayerStatusBarsPadding] 里「首帧同步读真实值、
 *     不要从 0 起跳」是同源修复 —— 那次只覆盖了「进播放页挂载」这条路径，
 *     没覆盖「转屏导致子树重建」。）
 *
 * ⚠ 只在**窗口是竖的**（`height >= width`）且读到 > 0 时写入：横屏档这两条 inset 本来就
 *   按契约恒 0（见两个助手的 KDOC），把横屏读数写进来只会污染竖屏取值。
 */
internal object MeloXPlayerInsetCache {
    var statusBarTopPx: Int = 0
    var navigationBarBottomPx: Int = 0
}

/** 真实状态栏高度（忽略可见性 —— vivo 沉浸后连这个都可能清零，取 max 由调用方负责）。 */
private fun meloXLiveStatusBarTopPx(view: View): Int =
    ViewCompat.getRootWindowInsets(view)
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())
        ?.top ?: 0

/**
 * 当前内容区**顶部实际让位的像素高度**（= `meloXPlayerStatusBarsPadding()` 真正 apply 的量）。
 *
 * 供需要「反向抵消」的调用方使用：竖屏沉浸封面要把顶边贴到物理屏幕顶，就必须把这一条
 * 减回去。⚠ 不能自己读 `WindowInsets.statusBars`（Compose 通道在 content 层可能被清零，
 * 实测 vivo 上读数为 0），必须走这里同一条取数链（平台 Insets API + 挖孔 + 缓存兜底）。
 */
internal fun meloXPlayerAppliedStatusBarTopPx(view: View): Int {
    val compat = ViewCompat.getRootWindowInsets(view)
    val live = compat
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())
        ?.top ?: 0
    val cutout = compat
        ?.getInsets(WindowInsetsCompat.Type.displayCutout())
        ?.top ?: 0
    return maxOf(live, cutout, MeloXPlayerInsetCache.statusBarTopPx)
}

/**
 * 播放器区域「底部系统栏让位」的真实像素高度（**带兜底链**）。
 *
 * 取数顺序（**只在读到 0 时才往下退**，正常机型第一条就命中 ⇒ 行为与旧版逐像素相同）：
 * ① `navigationBars`（忽略可见性）—— 竖屏 / 三键导航的正解；
 * ② `mandatorySystemGestures.bottom` —— 手势导航：vivo **关掉小白条后** `navigationBars`
 *    通道被系统归 0（实测：白条开 bottom=72px、关后清 0），但手势区高度**与小白条显隐无关**
 *    （恒定 72px），由这条给出抬升 ⇒ 白条开 / 关两态底部间距一致、不贴底；
 * ③ `systemGestures.bottom` —— ② 也被清零时的同源退路；
 * ④ 全为 0 ⇒ 用 `navigation_bar_height`（android 系统 dimen，`getIdentifier` 读资源不涉
 *    hidden API）兜底，并**钳到 24dp**（手势条带宽实际上限），硬下限 12dp：宁可稍高一点
 *    也绝不贴底，等权威 inset 到位后轮询会覆盖成真值。
 *
 * ⚠ 与主界面底栏 chrome（`MeloXApp.stableNavigationBarsPadding` 的
 * `meloXStableNavigationBottomPx`）**同源同口径**（2026-11-23 用户：「关小白条后播放页
 * 底部按钮靠下、整页靠下」——主界面早踩过同坑，播放页此前未同步）。
 */
internal fun meloXPlayerNavigationBottomPx(view: View): Int {
    val nav = ViewCompat.getRootWindowInsets(view)
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars())
        ?.bottom ?: 0
    if (nav > 0) return nav
    val insets = ViewCompat.getRootWindowInsets(view)
    val mandatory = insets
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.mandatorySystemGestures())
        ?.bottom ?: 0
    if (mandatory > 0) return mandatory
    val gesture = insets
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemGestures())
        ?.bottom ?: 0
    if (gesture > 0) return gesture
    val res = view.resources
    val id = res.getIdentifier("navigation_bar_height", "dimen", "android")
    val fromRes = if (id != 0) res.getDimensionPixelSize(id) else 0
    val capped = fromRes.coerceAtMost((24 * res.displayMetrics.density).toInt())
    val floor = (12 * res.displayMetrics.density).toInt()
    return maxOf(capped, floor)
}

/** 当前 app 窗口是否竖着（`height >= width`）—— 决定 inset 读数能否写进 [MeloXPlayerInsetCache]。 */
private fun meloXIsPortraitWindow(view: View): Boolean = view.height >= view.width

/**
 * Player-area status-bar padding that keeps content in a stable position and independent of
 * whether the system status bar is currently visible (immersive) or not.
 *
 * Normal `statusBarsPadding()` collapses when the status bar is hidden, causing the cover and
 * song info to jump. This helper never uses the visibility-dependent inset: in portrait it uses
 * the *stable* (ignoring-visibility) height; in landscape it is zero (see below).
 *
 * ⚠ 横屏与竖屏规则**不同**：
 * - **横屏**（`isLandscape`）＝ `MeloXImmersivePlaybackEffect` **无条件强制沉浸**（`systemBars`
 *   恒被 `hide()`），且挖孔在**侧边**（不在顶部）⇒ 顶部**零留白**、内容满幅顶到最上，与沉浸前
 *   观感一致；恒藏 ⇒ 取 0 也**不会**随开关/转屏跳。
 * - **竖屏**＝稳定值（忽略可见性）：竖屏顶部是**挖孔区**，内容必须避开，故保留稳定高度；
 *   且该值与 `hide()/show()` 无关 ⇒ 切沉浸无位移。**不再**按 `immersivePlaybackEnabled`
 *   回退到可见式（回退＝可见 inset 归 0、恢复时弹回 ⇒ 上下跳）。
 */
fun Modifier.meloXPlayerStatusBarsPadding(): Modifier = composed {
    // ★★ 2026-12-17 转屏稳定性（用户：「转屏还能更流畅、更稳定、不出 bug 吗」→「先做 ad」）：
    //   改为读**播放页共享快照**（[rememberMeloXPlayerInsetsSnapshot] 在 SharedHost 根部
    //   一次轮询，状态栏 / 导航栏 / 挖孔左 / 挖孔右 **四值同帧**更新）。
    //   旧实现本 Modifier 自己 `DisposableEffect` 注册监听，而导航栏 / 挖孔各自 16~50ms 轮询
    //   ⇒ 转屏时三者不在同一帧更新，表现就是「顶部已归位、底部还差一帧」「挖孔残留」。
    //   横屏规则不变（恒 0）；竖屏口径不变（稳定值 = max(忽略可见性 statusBars, 挖孔顶, 缓存)）。
    val isLandscape = rememberMeloXWindowInfo().isLandscape
    val insets = LocalMeloXPlayerInsets.current
    val top = if (isLandscape) 0.dp else with(LocalDensity.current) { insets.statusBarTopPx.toDp() }
    padding(top = top)
}

/**
 * Display-cutout（挖孔摄像头）水平内边距 —— 让播放器**内容**（左侧大封面 / 右侧信息栏）
 * 避开摄像头挖孔区域，**背景仍保持满屏**（本 Modifier 只加在内容容器上，不碰背板）。
 *
 * - 竖屏：挖孔在顶部状态栏区域，`displayCutout` 的 left/right 读数为 0 ⇒ 本 Modifier 无副作用。
 * - 横屏：挖孔落在某一侧短边，left/right 之一 > 0 ⇒ 内容自动内缩，不挡摄像头。
 * - 若系统本身对横屏做了 letterbox（挖孔区被排到内容区之外），left/right 同为 0 ⇒ 也不会多缩。
 *
 * ⚠ 不注册 insets 监听（`ViewCompat.setOnApplyWindowInsetsListener` 是**覆盖式**的，
 *   再注册一个会顶掉 [meloXPlayerStatusBarsPadding] 里那个）——改用**轮询到拿到为止**，
 *   并在转屏（`screenWidthDp/screenHeightDp` 变化）后重新读取。
 */
fun Modifier.meloXPlayerDisplayCutoutPadding(): Modifier = composed {
    val view = LocalView.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    var leftPx by remember(view, configuration.screenWidthDp, configuration.screenHeightDp) {
        mutableIntStateOf(0)
    }
    var rightPx by remember(view, configuration.screenWidthDp, configuration.screenHeightDp) {
        mutableIntStateOf(0)
    }
    LaunchedEffect(view, configuration.screenWidthDp, configuration.screenHeightDp) {
        repeat(20) {
            val cutout = ViewCompat.getRootWindowInsets(view)
                ?.getInsets(WindowInsetsCompat.Type.displayCutout())
            if (cutout != null && (cutout.left > 0 || cutout.right > 0)) {
                leftPx = cutout.left
                rightPx = cutout.right
                return@LaunchedEffect
            }
            delay(50L)
        }
    }
    // 转屏时挖孔 inset 从 0 跳到非零会让「居中」内容横向跳一格 = 抽搐。
    // 用 animateIntAsState 把这次跳变摊平成 ~200ms 滑动，眼睛看到的是顺移而非抖动。
    val leftAnim by animateIntAsState(
        targetValue = leftPx,
        animationSpec = tween(durationMillis = 200),
        label = "cutoutLeft",
    )
    val rightAnim by animateIntAsState(
        targetValue = rightPx,
        animationSpec = tween(durationMillis = 200),
        label = "cutoutRight",
    )
    padding(
        start = with(density) { leftAnim.toDp() },
        end = with(density) { rightAnim.toDp() },
    )
}

/**
 * 播放器区域**稳定**的底部导航栏内边距（忽略可见性）。
 *
 * 与 [meloXPlayerStatusBarsPadding] 同源：横屏 [WindowInsetsCompat.Type.systemBars] 被 `hide()`
 * 时，普通 `navigationBarsPadding()` 的可见 inset 归 0 ⇒ 底部控件（对齐 BottomCenter）与 Column
 * 底沿塌下来，转屏 / 切换沉浸开关就整页上下跳。改用忽略可见性的真实高度让底部 padding 恒定。
 *
 * 取数路径与 MeloXApp 里底栏 chrome 用的 `stableNavigationBarsPadding` 一致，保证「页面内容」
 * 与「底部 chrome」的底沿基准相同，不会出现内容与底栏互相错位。
 *
 * ⚠ 与 [meloXPlayerStatusBarsPadding] 同规则：**横屏恒为 0**（横屏强制沉浸 + `systemBars`
 *   恒藏 ⇒ 底栏满幅），竖屏用稳定值（竖屏只藏 `statusBars`，导航栏恒可见 ⇒ 稳定值恒等于真实值）。
 *
 * ⚠ **关掉小白条（手势导航提示条）后** vivo 会把 `navigationBars` inset 归 0 ⇒ 底部按钮
 *   直接贴屏幕底（2026-11-23 用户报障）。取数走 [meloXPlayerNavigationBottomPx] 的
 *   兜底链（`navigationBars` → `mandatorySystemGestures` → `systemGestures` → dimen
 *   12dp 下限），与主界面底栏 chrome 同源 ⇒ 白条开 / 关两态底部间距一致。
 *
 * ⚠ **不注册** `setOnApplyWindowInsetsListener`（覆盖式，会顶掉 [meloXPlayerStatusBarsPadding]
 *   里那个），改轮询到拿到为止；转屏后按 screenWidthDp/screenHeightDp 重新读取。
 */
fun Modifier.meloXPlayerNavigationBarsPadding(): Modifier = composed {
    // ★★ 2026-12-17：改为读播放页共享快照（与状态栏 / 挖孔**四值同帧**），
    //   见 [rememberMeloXPlayerInsetsSnapshot]。横屏恒 0；竖屏取兜底链
    //   （navigationBars → mandatorySystemGestures → systemGestures → dimen 12dp 下限）。
    val isLandscape = rememberMeloXWindowInfo().isLandscape
    val insets = LocalMeloXPlayerInsets.current
    val bottom = if (isLandscape) 0.dp else with(LocalDensity.current) { insets.navBottomPx.toDp() }
    padding(bottom = bottom)
}

/**
 * 播放页一次读取的 inset 快照（px）。**四值同帧更新** —— 转屏时不会出现
 * 「顶部已归位、底部还差一帧」「挖孔残留」这类时序不一致（2026-12-17 用户要求「转屏更稳定」）。
 */
@Immutable
internal data class MeloXPlayerInsetsSnapshot(
    val statusBarTopPx: Int = 0,
    val navBottomPx: Int = 0,
    val cutoutLeftPx: Int = 0,
    val cutoutRightPx: Int = 0,
)

/**
 * 快照的注入通道：`MeloXIOSNowPlayingSharedHost` 根部 `CompositionLocalProvider` 提供一次，
 * 子树里所有 inset Modifier / 读取点都用它 ⇒ **同一个值、同一帧**。
 *
 * ⚠ 用 CompositionLocal 而不是模块级单例：Provider 的值第一帧就有（子树同帧可用）；
 *   模块级 `mutableStateOf` 要等 `SideEffect` 才写入，首帧 padding=0 ⇒ 归位跳变。
 */
internal val LocalMeloXPlayerInsets = compositionLocalOf { MeloXPlayerInsetsSnapshot() }

/**
 * 播放页 inset 的**唯一驱动点**（在 `MeloXIOSNowPlayingSharedHost` 根部调用一次）。
 *
 * - 首帧**同步读**作为初值（子树同一帧组合即可用，不会「先 0 再跳」）；
 * - `setOnApplyWindowInsetsListener` **只在这里注册一次**（旧实现由状态栏 Modifier 注册，
 *   导航栏 / 挖孔各自 16~50ms 轮询 ⇒ 三者不同帧，转屏时错位）；
 * - 16ms 轮询兜底 480ms（部分 ROM 沉浸态不派发 insets）；
 * - 竖屏时把值喂给 [MeloXPlayerInsetCache]（转屏重建首帧兜底）。
 */
@Composable
internal fun rememberMeloXPlayerInsetsSnapshot(): MeloXPlayerInsetsSnapshot {
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    fun read(): MeloXPlayerInsetsSnapshot {
        val cutout = ViewCompat.getRootWindowInsets(view)
            ?.getInsets(WindowInsetsCompat.Type.displayCutout())
        return MeloXPlayerInsetsSnapshot(
            statusBarTopPx = meloXPlayerAppliedStatusBarTopPx(view),
            navBottomPx = meloXPlayerNavigationBottomPx(view),
            cutoutLeftPx = cutout?.left ?: 0,
            cutoutRightPx = cutout?.right ?: 0,
        )
    }
    fun feedCache(next: MeloXPlayerInsetsSnapshot) {
        if (!meloXIsPortraitWindow(view)) return
        if (next.statusBarTopPx > 0) MeloXPlayerInsetCache.statusBarTopPx = next.statusBarTopPx
        if (next.navBottomPx > 0) MeloXPlayerInsetCache.navigationBarBottomPx = next.navBottomPx
    }
    var snapshot by remember(view, configuration.screenWidthDp, configuration.screenHeightDp) {
        mutableStateOf(read().also(::feedCache))
    }
    DisposableEffect(view) {
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val next = read()
            if (next != snapshot) {
                snapshot = next
                feedCache(next)
            }
            insets
        }
        onDispose { ViewCompat.setOnApplyWindowInsetsListener(view, null) }
    }
    LaunchedEffect(view, configuration.screenWidthDp, configuration.screenHeightDp) {
        repeat(30) {
            val next = read()
            if (next != snapshot) {
                snapshot = next
                feedCache(next)
            }
            delay(16L)
        }
    }
    return snapshot
}
