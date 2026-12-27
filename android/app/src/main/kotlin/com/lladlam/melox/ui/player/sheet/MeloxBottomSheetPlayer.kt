package com.lladlam.melox.ui.player.sheet

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lladlam.melox.ui.player.sheet.BottomSheet

/**
 * melox 侧的 meilox `BottomSheet` 三槽挂载包装层（2026-11-25）。
 *
 * meilox 官方结构（Player.kt:253-265 + Renderer BottomSheet）：
 *   CompositionLocalProvider(LocalPlayerSheet provides layers) {
 *     BottomSheet(state, collapsedContent, backgroundContent, content)
 *   }
 * 三槽：
 *   · collapsedContent —— 迷你栏（meilox 挂在屏幕底部，带 sheet 手势 Modifier）
 *   · backgroundContent —— 播放背景层
 *   · content —— 全屏播放页内容
 *
 * 本包装层把 melox 已有的迷你栏 / 播放页 / 背景 widget 作为 lambda 传入，
 * 让 meilox 的 `BottomSheet`（GlasmioBottomSheetState + PlayerSheetLayers 驱动）
 * 接管开合几何、手势与逐帧 morph —— 取代上游 sharedBounds 那套。
 *
 * ✅ 2026-11-25 22:5x：转场玻璃折射层（`PlayerSheetGlassMorphRenderer`）**已启用** ——
 *   glasmio 升级到 v0.1.4 后其 API 可用（two-rate 光学阶段已降级为 null）。
 *   开合几何 / 手势 / 时长 / 圆角 / 封面 morph / 转场玻璃全部与 meilox 一致。
 */
@Composable
internal fun MeloxBottomSheetPlayer(
    state: GlasmioBottomSheetState,
    layers: PlayerSheetLayers,
    modifier: Modifier = Modifier,
    // meilox `AppleMusicPlayer.kt:404-443` 的两个定位参数（原样透传给 BottomSheet）：
    //   · collapsedDragHeight —— 收起槽盒子的**高度**（meilox 传 `MiniPlayerHeight`）；
    //   · collapsedDragOffset —— 收起槽的**额外位移**（meilox 传 `miniPlayerVerticalOffset`）。
    //   注意：迷你栏「底边距屏幕底多远」由 `state.collapsedBound` 决定，
    //   `collapsedDragHeight` 只决定盒子本身多高。两者别混。
    collapsedDragOffset: () -> androidx.compose.ui.unit.Dp = { 0.dp },
    collapsedDragHeight: androidx.compose.ui.unit.Dp = 0.dp,
    topDragHeight: androidx.compose.ui.unit.Dp = 0.dp,
    // 🔴 2026-12-09：透传给 BottomSheet —— 登录详情页 / 引导页期间压掉迷你栏本体
    //   （与底栏 chrome 语义对齐）。默认 false，不影响其它调用方与展开态播放页。
    hideMiniBar: Boolean = false,
    // meilox BottomSheet(transitionBackdrop = ...)：转场玻璃采样的 backdrop。
    transitionBackdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    onDismiss: (() -> Unit)? = null,
    onHorizontalSwipe: ((HorizontalSwipeDirection) -> Unit)? = null,
    backgroundContent: @Composable BoxScope.() -> Unit = {},
    collapsedContent: @Composable BoxScope.(Modifier) -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    // 🔴🔴🔴 2026-11-26 02:2x（研究实证：provide 作用域错位导致材质永不切换）：
    //   `LocalMiniPlayerAppearance` 必须在 **BottomSheet 内部统一 provide**，因为：
    //     · `PlayerTransitionGlass.kt:280` / `PlayerSheetRenderer.kt:687` 在 **content 分支**
    //       读取它 —— 若只 provide 在 `collapsedContent` lambda 内，它们读到的仍是 null；
    //     · null ⇒ `PlayerTransitionGlass` 走 `?: LocalGlassColors.current`，
    //       而 melox 根部以前没有全局 provide（现已在 MeloXTheme 修好），
    //       于是玻璃按库默认**浅色**渲染 ⇒「底栏会切深色、迷你栏不会」。
    //   对应 meilox `MainActivity.kt:1908-1915`：在 BottomSheetPlayer 外层 provide。
    //   值取自 `LocalGlassColors.current.isDark` —— 它现在已由 `MeloXTheme` 根同步到主题。
    androidx.compose.runtime.CompositionLocalProvider(
        LocalPlayerSheet provides layers,
        LocalMiniPlayerAppearance provides
            io.github.neoruaa.glasmio.core.LocalGlassColors.current.isDark,
    ) {
        BottomSheet(
            state = state,
            modifier = modifier,
            collapsedDragOffset = collapsedDragOffset,
            collapsedDragHeight = collapsedDragHeight,
            topDragHeight = topDragHeight,
            hideMiniBar = hideMiniBar,
            transitionBackdrop = transitionBackdrop,
            onDismiss = onDismiss,
            onHorizontalSwipe = onHorizontalSwipe,
            backgroundContent = backgroundContent,
            collapsedContent = collapsedContent,
            content = content,
        )
    }
}
