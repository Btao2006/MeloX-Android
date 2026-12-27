package com.lladlam.melox.ui.layout

import android.content.res.Resources
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * **稳定**的状态栏高度（dp）：与系统栏当前隐/显无关，沉浸切换时不会跳。
 *
 * 用途：给需要**自己**加顶部 padding 的地方取稳定值（尤其是 `statusBarsPadding()` 被消费掉、
 * 或手动读 insets 的页面）。
 *
 * ⚠⚠ **取数走 Compose 的 `WindowInsets.statusBars`（可见值），不走 ViewCompat 的
 * `getInsetsIgnoringVisibility`**：实测本机上后者在背景页那条链路**恒读到 0**
 * （缓存一次都没被写入 ⇒ innerPadding 恒 0 ⇒ 内容贴顶，真机症状：歌单页按钮顶到最上面）。
 * 而 Compose 这条链路实测是准的 —— 改动前各页面靠 `statusBarsPadding()` 定位一直正确。
 *
 * 🔴🔴 2026-11-29（用户：「页面外观选择 Apple Music 后，有时顶部间距没有，上滑后缩小标题
 *   顶到摄像头」）——**根因：本函数没有任何下限**，两条来源都可能给出 0：
 *   ① 全新组合时首读 `WindowInsets.statusBars` 还没下发 ⇒ `raw = 0`；
 *   ② 缓存原来是 `remember`（跟 composition 走）⇒ 初值就是那次首读的 0，
 *      且切外观 / 转场 / 子树重建都会**新建一份**缓存 ⇒ 又从 0 起算。
 *   两者同时为 0 就返回 0；此后只有 insets「发生变化」才会重组纠正，
 *   系统侧不再派发时就是**永久 0** —— 这正是「有时」而不是「每次」的来源。
 *   （同源历史：`memory/2026-10-17.md` 20:3x「歌单页顶部按钮偶发顶到状态栏」，
 *     同一个函数、同一根因；当时的 dimen 兜底在本实现里丢了。）
 *
 * 三级兜底（11-29 定稿）：
 *  1. `raw > 0` ⇒ 用实时值，并把 px 写入**跨组合**缓存；
 *  2. `raw == 0` ⇒ 用模块级缓存的**上一次真实值**（沉浸 / 隐藏期间位置不变）；
 *  3. 缓存也为 0（冷启首帧 / 刚重建）⇒ 读框架 dimen `status_bar_height`
 *     （`Resources.getSystem().getIdentifier`，按名取资源不涉 @hide API）；
 *     px ≤ 0 再兜 24dp。**保证首帧必有不贴顶的安全高度**，真实 insets 到位后自动覆盖。
 *
 * ⚠ 缓存放**模块级**、且存 **px**（不是 dp）：① 跨 composition 存活，新页面在「0 窗口」
 *   里组合时也能拿到真实高度；② 存 px 则换字号 / 显示大小（density 变化）后换算仍正确。
 *   只写 `> 0` 的值，**绝不把已拿到的有效值回退成 0**（同 `MeloXPlayerInsetCache` 纪律）。
 *
 * ⚠ 缓存用**普通对象**而非 `mutableStateOf`：避免在 composition 期间写 state 触发重组
 * （本项目已踩过「每帧写 state ⇒ 反复重组」）。
 *
 * ⚠ 手动读（`asPaddingValues()`）**不受** `Modifier.consumeWindowInsets` 约束，
 *   所以在已消费的子树里也能读到真实原始值 —— 这正是它能兜住的原因。
 */
@Composable
fun rememberMeloXStableStatusBarHeight(): Dp {
    val raw = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current
    if (raw > 0.dp) {
        MeloXStatusBarTopCache.topPx = with(density) { raw.roundToPx() }
        return raw
    }
    val cachedPx = MeloXStatusBarTopCache.topPx
    val stablePx = if (cachedPx > 0) cachedPx else meloXSystemStatusBarHeightPx(density)
    return with(density) { stablePx.toDp() }
}

/**
 * 跨 composition 的状态栏高度缓存（**px**）。
 *
 * ⚠ 与播放页 `MeloXPlayerInsetCache` 同一条纪律：只写 > 0，隐藏 / 沉浸期间保留上一次真实值。
 *   页面级 `remember` 重建（切外观、转场、转屏）不会把它清掉。
 */
private object MeloXStatusBarTopCache {
    var topPx: Int = 0
}

/**
 * 框架 `status_bar_height`（px）—— 仅在「实时值 0 且缓存 0」的冷启首帧使用。
 *
 * 按资源名取 `android` 包的 dimen：不需要 `android.R.dimen`（该资源是 @hide），
 * 也不涉及 hidden API。取不到时退 24dp（手势机型状态栏高度的保守下限）。
 */
@Suppress("DiscouragedApi")
private fun meloXSystemStatusBarHeightPx(density: Density): Int {
    val res = runCatching { Resources.getSystem() }.getOrNull() ?: return with(density) { 24.dp.roundToPx() }
    val id = runCatching { res.getIdentifier("status_bar_height", "dimen", "android") }.getOrDefault(0)
    val px = if (id != 0) runCatching { res.getDimensionPixelSize(id) }.getOrDefault(0) else 0
    if (px > 0) return px
    return with(density) { 24.dp.roundToPx() }
}
