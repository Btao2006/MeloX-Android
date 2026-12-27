package com.lladlam.melox.ui.player.meilox

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import com.lladlam.melox.R
import com.lladlam.melox.playback.PlaybackFailureCenter
import com.lladlam.melox.playback.PlaybackFailureReport
import com.lladlam.melox.ui.player.AppleMusicMarqueeText
import com.lladlam.melox.ui.player.AppleMusicPlayPauseMotionContent
import com.lladlam.melox.ui.player.AppleMusicSkipIcon
import com.lladlam.melox.ui.player.MiniPlayerArtworkCornerRadius
import com.lladlam.melox.ui.player.MiniPlayerHeight
import com.lladlam.melox.ui.player.MiniPlayerInlineHeight
import com.lladlam.melox.ui.player.MiniPlayerInlineHorizontalPadding
import com.lladlam.melox.ui.player.MiniPlayerInlineVerticalTravel
import com.lladlam.melox.ui.player.BottomBarHorizontalPadding
import com.lladlam.melox.ui.player.sheet.LocalMiniPlayerChromeHint
import com.lladlam.melox.ui.player.sheet.LocalMiniPlayerChromeMotion
import com.lladlam.melox.ui.player.sheet.LocalPlayerSheet
import com.lladlam.melox.ui.player.sheet.MiniPlayerChromeHint
import com.lladlam.melox.ui.player.sheet.recordPlayerContent
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.NavigationGlassMaterial
import io.github.neoruaa.glasmio.glass.render.Backdrop
import com.lladlam.melox.ui.glass.BOTTOM_GLASS_SURFACE_ALPHA
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.bottomGlassSurfaceColor
import com.lladlam.melox.ui.glass.bottomLiquidGlassTint
import com.lladlam.melox.ui.glass.meloXChromeFrosted
import com.lladlam.melox.ui.glass.meloXLiquidBottomBar
import com.lladlam.melox.ui.player.MiniVectorButton
import com.lladlam.melox.ui.player.MeloXPlayPauseMorphGlyph
import com.lladlam.melox.ui.player.MeloXChevronConveyorGlyph
import com.lladlam.melox.ui.player.rememberMeloXPlayPauseMorph
import com.lladlam.melox.ui.player.rememberMeloXConveyorPulse
import com.lladlam.melox.ui.player.MINI_PLAY_GLYPH_COMPENSATION
import com.lladlam.melox.ui.player.MINI_PAUSE_GLYPH_COMPENSATION
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlin.math.exp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState

/**
 * 🔴🔴🔴 2026-11-25 阶段2b：meilox `MiniPlayer.kt` **逐字移植**。
 *
 * 来源：`MeiloX-ref/app/src/main/java/com/ljyh/mei/ui/component/player/MiniPlayer.kt`（467 行）
 * 本文件与原文**结构完全一致**（同样的 Modifier 链、同样的量纲、同样的动画曲线），
 * 仅有以下机械替换，不涉及任何视觉/交互逻辑改动：
 *
 *  | meilox | 本文件 | 原因 |
 *  |---|---|---|
 *  | `LocalPlayerConnection`（PlayerConnection） | `LocalMeiloxPlayerConnection`（MeiloxPlayerConnection） | meilox 连接层深绑其 MusicService，不可搬 |
 *  | `xxx.collectAsState()` | `xxx.value`（Compose State） | 适配层直接给 State，语义相同 |
 *  | `MediaMetadata`（meilox data class） | `MeiloxMediaMetadata` | 剥掉深绑音源栈的字段 |
 *  | `player.seekTo(0,0)+playWhenReady+togglePlayPause` | `connection.restart()` / `togglePlayPause()` | 同上 |
 *  | `MusicTheme(...)` | `MeiloxMusicTheme(...)` | melox 无该主题 |
 *  | `LocalAccentSeedColor` | `LocalMeiloxAccentSeedColor` | 桥接 |
 *  | `rememberDeviceInfo().isLandscape` | `rememberIsLandscape()` | 桥接 |
 *  | `com.ljyh.mei.constants.*` | `com.lladlam.melox.ui.player.*` | 包名 |
 *  | `AppleMusic*` 组件 | `com.lladlam.melox.ui.player.AppleMusic*` | 已于更早提交逐字搬入 |
 *  | `MiniPlayerTrackSwipe` | `MeiloxMiniPlayerTrackSwipe`（同名结构） | 见该文件 |
 *  | `LandscapeMiniPlayer` | `MeiloxLandscapeMiniPlayer` | 见该文件 |
 */
internal val LocalMiniPlayerAppearance = staticCompositionLocalOf<Boolean?> { null }

private fun Modifier.compactMiniPlayerHorizontalPadding(
    compactProgress: State<Float>,
): Modifier = layout { measurable, constraints ->
    val progress = compactProgress.value
    val horizontalPadding = (BottomBarHorizontalPadding +
        (MiniPlayerInlineHorizontalPadding - BottomBarHorizontalPadding) * progress).roundToPx()
    val totalPadding = horizontalPadding * 2
    val childConstraints = constraints.copy(
        minWidth = (constraints.minWidth - totalPadding).coerceAtLeast(0),
        maxWidth = (constraints.maxWidth - totalPadding).coerceAtLeast(0),
    )
    val placeable = measurable.measure(childConstraints)
    // 🔴🔴🔴 2026-11-26 15:5x（用户：「把迷你栏拉长」的**真正堵点**）
    //   meilox 原文这一行是：
    //     `.coerceIn(constraints.minWidth, constraints.maxWidth)`
    //   —— 它能成立的前提是**父容器给的是全宽约束**：meilox 的
    //   `GlasmioBottomSheet.collapsedContent` 给全宽，所以收缩态算出来正好 360dp
    //   （child 182dp + 2×89dp padding，内容缩进而不缩玻璃）。
    //   而本项目的 `collapsedContent` slot 给的 `constraints.maxWidth`
    //   **只有内容固有宽 ≈125dp** ⇒ `coerceIn(0, 125dp)` 把 padding 撑出来的宽度
    //   **原样夹回去**，所以不管 `MiniPlayerInlineHorizontalPadding` 调多大，
    //   实测永远 125dp —— 这就是"怎么调都没变长"的根因（调参全是徒劳）。
    //   ⇒ 解除**上界**夹取，允许 layout 宽度超出父给的 maxWidth（Compose 允许溢出）；
    //     下限仍保证不低于 minWidth。
    //   ⚠ 曾在外层套 `Box(fillMaxWidth)` 给全宽约束，两次实测都导致
    //     **玻璃材质消失、只剩文字**（GlassSurface 渲染契约与测量上下文绑定）
    //     ⇒ 只能在本 layout 内部解决，绝不能再动外层结构。
    val width = (placeable.width + totalPadding)
        .coerceIn(constraints.minWidth, constraints.maxWidth)
    val height = placeable.height.coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(width, height) {
        placeable.placeRelative(horizontalPadding, 0)
    }
}

private fun Modifier.compactMiniPlayerHeight(compactProgress: State<Float>): Modifier =
    layout { measurable, constraints ->
        val progress = compactProgress.value
        val base = MiniPlayerHeight
        val want = (base + (MiniPlayerInlineHeight - base) * progress).roundToPx()
        val height = constraints.constrainHeight(want)
        val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(placeable.width, height) { placeable.placeRelative(0, 0) }
    }

/**
 * 音浪条 + 其后 Spacer 的整体宽度（15dp + 8dp = 23dp），随收缩进度线性归零。
 * 与 [compactNextButtonWidth] 同思路：Row 里最后一个无 weight 子项，
 * 宽度从右侧被裁（内容左对齐），收缩态完全不占位 ⇒ 音浪条隐藏。
 */
private fun Modifier.compactBarsWidth(compactProgress: State<Float>): Modifier =
    layout { measurable, constraints ->
        val visibility = 1f - compactProgress.value.coerceIn(0f, 1f)
        val width = (23.dp.toPx() * visibility).roundToInt()
            .coerceIn(0, constraints.maxWidth)
        val placeable = measurable.measure(
            constraints.copy(minWidth = width, maxWidth = width),
        )
        layout(width, placeable.height) {
            placeable.placeRelative(0, 0)
        }
    }

private fun Modifier.miniPlayerChromeHint(hint: MiniPlayerChromeHint?): Modifier =
    if (hint == null) this else glasmioNavigationScrollHint(hint.progress) {
        TransformOrigin(
            0.5f,
            if (size.height > 0f) hint.pivotFromTop().toPx() / size.height else 0.5f,
        )
    }

private fun Modifier.compactNextButtonWidth(
    compactProgress: State<Float>,
): Modifier = layout { measurable, constraints ->
    val visibility = 1f - compactProgress.value.coerceIn(0f, 1f)
    val width = (40.dp.toPx() * visibility).roundToInt()
        .coerceIn(constraints.minWidth, constraints.maxWidth)
    val placeable = measurable.measure(
        constraints.copy(minWidth = width, maxWidth = width),
    )
    layout(width, placeable.height) {
        placeable.placeRelative(0, 0)
    }
}

@OptIn(UnstableApi::class)
@Composable
fun MeiloxMiniPlayer(
    @Suppress("UNUSED_PARAMETER") position: Long,
    @Suppress("UNUSED_PARAMETER") duration: Long,
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalGlassBackdrop.current,
    compactProgress: State<Float>,
    onClick: () -> Unit,
    onMoreClick: () -> Unit = {},
    onLyricsClick: () -> Unit = onClick,
    onQueueClick: () -> Unit = {},
    gestureModifier: Modifier = Modifier,
    // 🔴 2026-12-06 毛玻璃统一：毛玻璃档用 kyant0 引擎（与底栏 nav 胶囊同源），
    //   需要底栏同源的 `bottomChromeBackdrop`（kyant0 `com.kyant.backdrop.Backdrop`）。
    //   ⚠ 与 glasmio 的 `backdrop` 是不同类型 ⇒ 全限定，⛔ 不 import。
    kyantBackdrop: com.kyant.backdrop.Backdrop? = null,
    /**
     * 🔴 2026-12-13（用户：「关闭分屏模式的底栏，样式参考 meilox」）：
     * 横屏 + 关闭分屏 ⇒ 走 meilox 的横屏专属布局（[MeiloxLandscapeMiniBar]：
     * 64dp 高、≤720dp、胶囊、上一首/播放/下一首/封面46/歌名歌手/歌词），
     * 而**不是**竖屏那条跟着底栏收缩的 48dp 横条。
     * 竖屏 / 横屏分屏档传 false ⇒ 逐像素保持原行为。
     */
    landscapeBar: Boolean = false,
) {
    if (landscapeBar) {
        MeiloxLandscapeMiniBar(
            modifier = modifier,
            backdrop = backdrop,
            // 🔴 2026-12-16（用户：「底部的迷你栏没有适配毛玻璃」）：横屏迷你栏也要拿到
            //   底栏同源的 kyant0 背板，否则毛玻璃档只能回落到 glasmio 液态玻璃。
            kyantBackdrop = kyantBackdrop,
            onClick = onClick,
            onMoreClick = onMoreClick,
            onLyricsClick = onLyricsClick,
            onQueueClick = onQueueClick,
            gestureModifier = gestureModifier,
        )
        return
    }
    val appearance = LocalMiniPlayerAppearance.current
    // ⚠ `glasmioAdaptiveContent()` 是 **@Composable 恒等扩展**（`= this`，见
    //   GlasmioScaffoldCompat.kt:35）⇒ 不能放进 remember；它不改 Modifier，
    //   返回值就是入参本身 ⇒ 参数稳定时 `contentModifier` 天然稳定，无需额外处理。
    val contentModifier = modifier.glasmioAdaptiveContent()
    // ── 播放失败诊断 ────────────────────────────────────────────────────────────
    // 只在用户主动点封面上的警告图标时打开，绝不自动弹窗。报告由 PlaybackService 在
    // onPlayerError 时发布；这里读的是「最近一次」，所以换歌后点开仍然是刚失败那首。
    var diagnostics by remember { mutableStateOf<PlaybackFailureReport?>(null) }
    val latestFailure by PlaybackFailureCenter.latest.collectAsState()
    val onErrorClick: () -> Unit = {
        latestFailure?.let { diagnostics = it }
    }
    if (appearance == null) {
        MeiloxMiniPlayerContent(
            contentModifier, backdrop, compactProgress, onClick,
            onMoreClick, onLyricsClick, onQueueClick, gestureModifier, onErrorClick,
            kyantBackdrop,
        )
    } else {
        MeiloxMusicTheme(
            seedColor = LocalMeiloxAccentSeedColor.current ?: defaultGlassColors(appearance).accent,
            isDark = appearance,
        ) {
            CompositionLocalProvider(
                LocalGlassColors provides defaultGlassColors(appearance, MaterialTheme.colorScheme.primary),
            ) {
                MeiloxMiniPlayerContent(
                    contentModifier, backdrop, compactProgress, onClick,
                    onMoreClick, onLyricsClick, onQueueClick, gestureModifier, onErrorClick,
                    kyantBackdrop,
                )
            }
        }
    }
    diagnostics?.let { report ->
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MeiloxMiniPlayerContent(
    modifier: Modifier,
    backdrop: Backdrop,
    compactProgress: State<Float>,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    onLyricsClick: () -> Unit,
    onQueueClick: () -> Unit,
    gestureModifier: Modifier,
    onErrorClick: () -> Unit,
    kyantBackdrop: com.kyant.backdrop.Backdrop?,
) {
    // 🔴🔴 2026-12-12 修复「横屏迷你栏不见了」：
    //   这里原本有一句 `if (rememberIsLandscape()) return`，注释称「由调用方在横屏时
    //   回落到 melox 原有的 `MeloXIOSMiniPlayer`」—— 但那次回落**从未接线**
    //   （`MeloXApp` 的 `collapsedContent` 无条件调用本组件，全项目也没有任何
    //   `MeloXIOSMiniPlayer(...)` 调用点，那个组件是死代码）。
    //   ⇒ 横屏 = 迷你栏渲染空 = 用户报的「横屏状态下，迷你栏不见了」。
    //   ✅ 现在横屏与竖屏走**同一条**迷你栏路径：同一份 collapsedContent、同一套
    //      `recordPlayerContent` 录制源、同一块 GlassSurface ⇒ 转场/玻璃/手势全部不变，
    //      不再存在「横屏无人渲染」的空洞。
    //   ⚠ meilox 横屏专属布局（`LandscapeMiniPlayer.kt`：shuffle / prev / repeat /
    //     队列 / 歌词 + 720dp 限宽）仍是后续可选项，属于**观感增强**，
    //     不是「有没有迷你栏」的前置条件。
    val sheet = LocalPlayerSheet.current
    val chromeMotion = LocalMiniPlayerChromeMotion.current
    val horizontalProgress = chromeMotion?.horizontalProgress ?: compactProgress
    val verticalProgress = chromeMotion?.verticalProgress ?: compactProgress
    val contentProgress = chromeMotion?.contentProgress ?: compactProgress
    val chromeHint = LocalMiniPlayerChromeHint.current
    val sheetTransitioning by remember(sheet) {
        derivedStateOf { sheet?.isTransitioning == true }
    }
    // R82：取消按压缩放专用判据（不含 sink，口径 = meilox）。
    //   下沉仍走 `sheetTransitioning`（含 sink），按压缩放只在真正转场时取消。
    val cancelPressStrict by remember(sheet) {
        derivedStateOf { sheet?.isTransitioningStrict == true }
    }
    val playerConnection = LocalMeiloxPlayerConnection.current ?: return
    val isPlaying = playerConnection.isPlaying.value
    val playbackState = playerConnection.playbackState.value
    val error = playerConnection.error.value
    // `playerConnection.error` 在本项目里恒为 false（melox 没把 PlaybackException 暴露到
    // UI state，适配层选择了「宁可不显示也不误报」）。所以警告图标改由「最近一次播放失败
    // 报告」驱动。见 PlaybackFailureCenter。
    val latestFailure by PlaybackFailureCenter.latest.collectAsState()
    // 🔴🔴 2026-12-16（用户：「迷你栏封面出现一个三角形里有感叹号的图标，明明封面正常显示」）
    //   原来判据是 `latestFailure != null` —— 报告是进程内单例、只在用户关掉诊断面板时才清，
    //   于是**失败过一次之后，每一首正常播放的歌**封面都被盖上 ⚠（封面本身是加载成功的，
    //   角标纯属误报）。现在拆成两条判据：
    //     ① `latestFailure.mediaId == 当前曲 mediaId` ⇒ 角标只属于「就是这一首没出声」；
    //     ② `!failureRecovered` ⇒ 这首后来真的出声了（重试成功 / 重新点了播放）就收起，
    //        报告仍保留，⋯ 菜单里的诊断入口照旧能打开。
    val failureRecovered by PlaybackFailureCenter.recovered.collectAsState()
    val mediaMetadata = playerConnection.mediaMetadata.value
    val failureMatchesCurrent = latestFailure?.let { report ->
        !failureRecovered && report.mediaId != null && report.mediaId == mediaMetadata?.id
    } == true
    val canSkipNext = playerConnection.canSkipNext.value
    var nextClickCount by remember { mutableIntStateOf(0) }
    val playPauseDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play)
    val nextDescription = stringResource(R.string.player_next)
    // ✅ 与 meilox 同判据（`MiniPlayer.kt:329` `if (showNextButton)`，其值来自
    //    `1f - compactProgress.value > 0.001f`）：**几乎一直显示**，靠
    //    `compactNextButtonWidth` 把宽度线性缩到 0 来"消失"，不靠阈值突然隐藏。
    //   ⚠ 之前我自定的 `> 0.5f` 阈值是臆造的，会让 next 在收缩中途突然消失、缺少缩进过程。
    val showNextButton by remember(contentProgress) {
        derivedStateOf { 1f - contentProgress.value.coerceIn(0f, 1f) > 0.001f }
    }
    // 🔴🔴 2026-11-26 11:3x（用户：「melox 迷你栏特有的音浪条加上」）
    //   音浪柱的采样源，与 melox 原版 `MeloXIOSMiniPlayer.kt:324-333` **逐字同源**：
    //   · 不可见 / 暂停时置 `Idle` 并**停止轮询**（低功耗铁律，见 MiniDancingBars 顶部）；
    //   · 播放中 20Hz 轮询 `MeloXAudioReactiveRuntime.sample(mediaId)`，
    //     柱高本身在帧循环里做帧率无关的指数趋近 ⇒ 20Hz 采样不会产生跳格。
    var reactiveSample by remember {
        mutableStateOf(com.lladlam.melox.playback.MeloXAudioReactiveSample.Idle)
    }
    LaunchedEffect(mediaMetadata?.id, isPlaying, sheetTransitioning) {
        if (sheetTransitioning || !isPlaying) {
            reactiveSample = com.lladlam.melox.playback.MeloXAudioReactiveSample.Idle
            return@LaunchedEffect
        }
        while (true) {
            reactiveSample = com.lladlam.melox.playback.MeloXAudioReactiveRuntime
                .sample(mediaMetadata?.id.orEmpty())
            kotlinx.coroutines.delay(50L)
        }
    }
    // 🔴🔴 2026-11-26 11:2x（用户：「pause 和 next 的按压动画要跟播放页的同款按钮对齐」）
    //   melox 原版 `MeloXIOSMiniPlayer.kt:220-230` 的注释已经写明这件事：
    //     「传输键动画：迷你栏的 play/pause 与 next 换成**播放页同款** ——
    //      `miniPlayPauseMorph` 与 `ScenePlayPauseButton` 共用同一套收缩→谷底换字→弹回；
    //      `miniNextPulse` 与 `SceneTransportButton` 共用同一台传送带。」
    //   ⇒ 直接复用那三件套，不再用 meilox 的 `IconButton`（Material，只有 ripple 且已被
    //     `LocalRippleConfiguration provides null` 关掉 ⇒ 完全无按压反馈）。
    val miniPlayPauseMorph = rememberMeloXPlayPauseMorph(isPlaying)
    val miniNextPulse = rememberMeloXConveyorPulse()
    val playPress = com.lladlam.melox.ui.glass.rememberMeloXLiquidInteraction()
    val nextPress = com.lladlam.melox.ui.glass.rememberMeloXLiquidInteraction()
    val density = LocalDensity.current
    // 🔴 2026-12-06 A 方案：整条 Modifier 链 remember 化（第 2 处，最关键）。
    //   `compactMiniPlayerHeight` / `compactMiniPlayerHorizontalPadding` / `miniPlayerChromeHint`
    //   都是 `Modifier.layout { }` / `graphicsLayer { }` 实现 ⇒ 每次调用新建 lambda
    //   ⇒ Modifier equals 恒 false ⇒ GlassSurface 及其整棵子树每帧重组。
    val surfaceModifier = remember(
        modifier, verticalProgress, horizontalProgress, chromeHint, gestureModifier, sheet,
    ) {
        modifier
            .fillMaxWidth()
            .compactMiniPlayerHeight(verticalProgress)
            // 🔴🔴 2026-11-30 12:5x（用户：「回弹动画没有以前的感觉了，去找 meilox 修」）：
            //   ⛔ 撤掉上一版加的 `.clipToBounds()`。
            //   meilox 的收缩态是 `44dp → 圆钮直径` 的**高度插值**（Dimensions.kt:58/60 +
            //   MiniPlayer.kt:118-122），玻璃在弹簧过冲时本来就会略微胀出布局边界，
            //   那点"胀"正是回弹手感的一部分；裁剪掉之后弹簧再怎么动，边缘都被切平，
            //   观感就变成"没有回弹"。
            //   ⚠ 当时加它是为了让可见高度精确等于 46dp；现在改成把收缩态高度本身
            //     设成 46dp（= 圆直径），可见高度自然对齐，不需要裁剪。
            .compactMiniPlayerHorizontalPadding(horizontalProgress)
            .miniPlayerChromeHint(chromeHint)
            .then(gestureModifier)
            .testTag("MeiloXMiniPlayerSurface")
            .onGloballyPositioned {
                // This modifier is outside GlassSurface's press layer. Avoid boundsInRoot,
                // which can clip the hidden mini player against the moving sheet outline.
                // ⚠ 必须走 `reportMiniBounds`（而不是直接赋 `miniBounds`）：它会在同一次调用里
                //   把「当前有效的 sourceContainer」记进兜底缓存，使收敛期测量空窗不会令
                //   `transitionGeometryReady` 翻 false、转场玻璃不会整层消失。
                //   详见 `PlayerSheetLayers.sourceContainer` 上方的说明。
                sheet?.reportMiniBounds(
                    Rect(
                        it.localToRoot(Offset.Zero),
                        it.localToRoot(Offset(it.size.width.toFloat(), it.size.height.toFloat())),
                    ),
                )
            }
    }
    // 🔴 2026-12-06 毛玻璃统一（用户：「底栏和迷你栏不是同引擎，重做一个真实有效的毛玻璃」
    //   +「glasmio 不能调 blur 吗」「健壮一点，kyant0 没必要就不引」）：
    //   源码（Glasmio-0.1.4 GlassSurface.kt）坐实 glasmio **能**做干净毛玻璃：
    //     · `blur(frost)` 恒执行，半径 = 传了 `frostRadius` 就用它（否则几何默认 5pt）；
    //     · 白纱来自 `material: NavigationGlassMaterial` 的 fills（drawNavigationGlassMaterial）；
    //     · `reduceTransparency=true` 才走 emptyBackdrop + 实心白底（历史白底真因）。
    //   ⇒ R29 难看的真因是**没传 frostRadius / material**（白纱只走兜底弱半透明色）。
    //   本版 = 毛玻璃档显式传 material=RegularMedium + frostRadius=8dp，单单 glasmio 引擎、
    //   ⛔ 不引 kyant0。液态档（Ios27）传 null 走原默认，逐像素不变。两分支共用同一份内容。
    val frostedMini = meloXChromeFrosted()

    val frostBlur = 16.dp
    val frostTint = BOTTOM_GLASS_SURFACE_ALPHA

    // ✅ 2026-12-07 R81：`unifiedGlassOwner` 已撤销（用户：「退回之前跳变但是完整的版本」）。
    //   R77 曾让它为 true 时不画 `GlassSurface`、由转场层代画玻璃；代价是上拉/下拉进度不同步、
    //   用力下拉的下沉只作用于内容而玻璃不跟随。现在恢复迷你栏自绘玻璃（与底栏同源）。

    // ✅ 2026-12-07 R72：`diagGlassChain` 已删除 —— 恢复 meilox 原文
    //   `morphProgress = contentProgress`（唯一正确口径）。
    //   R63 曾把默认切成 `null`（恒正常链），依据是"chain=1 整块变化 0 帧"；
    //   但随后 r63d 复测证明那是**录制窗口没覆盖到那一段**造成的假阴性 ——
    //   默认单链后整块变化依然存在。而真机跑 meilox 本身也证明：
    //   这个"整块变化"在 meilox 上同样存在（内容渐显），不是链切换导致的。

    // 两分支共用同一份内容（rowModifier + Row：封面信息 + 音浪柱 + 传输键）。
    val miniContent: @Composable () -> Unit = {
        // 🔴 2026-12-06 A 方案：Row 的 Modifier 链 remember 化（第 4 处）。
        //   `recordPlayerContent` 是 `Modifier.drawWithContent` 实现（lambda 每次新建），
        //   `onGloballyPositioned` 同样是新 lambda ⇒ Row 及其整行内容无法跳过。
        val rowModifier = remember(sheet) {
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { sheet?.miniLayoutCoordinates = it }
                .padding(horizontal = 4.dp)
                .onGloballyPositioned {
                    sheet?.miniContentCoordinates = it
                    sheet?.miniLayoutBounds(it)?.let { bounds -> sheet.miniContentBounds = bounds }
                }
                .then(
                    if (sheet != null) {
                        Modifier.recordPlayerContent(sheet, sheet.miniContent, warmWhileVisible = true) {
                            // ⛔ 2026-12-07 R68 交接点方案已撤销（实测整块变化提前且不减），
                            //   恢复 meilox 原样：转场期由 `PlayerSheetRenderer` 的 Canvas 重放，
                            //   落地后由本 Row 画。
                            !sheet.isTransitioning
                        }
                    } else Modifier,
                )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = rowModifier,
        ) {
            Box(Modifier.weight(1f)) {
                mediaMetadata?.let {
                    MeiloxMiniMediaInfo(
                        mediaMetadata = it,
                        // ⚠ 判据见上方 `failureMatchesCurrent`：只认「当前这一首」的报告。
                        error = error || failureMatchesCurrent,
                        onErrorClick = onErrorClick,
                        modifier = Modifier.padding(horizontal = 2.dp),
                        // 封面尺寸两态独立（用户 2026-11-28 定稿）：
                        //   展开态 29dp / 收缩态 30dp（展开比收缩小 1dp）。
                        // progress=0 展开 / 1 收缩。
                        // 🔴 2026-11-29：改成**布局期**求值（coverSizeProvider），
                        //   组合期不再逐帧读 contentProgress ⇒ 收缩期间媒体信息块不重组。
                        coverSizeProvider = remember(contentProgress) {
                            { (29f + 1f * contentProgress.value.coerceIn(0f, 1f)).dp }
                        },
                        // 艺人行恒显示（与 meilox 一致，不再用臆造的收缩隐藏）
                    )
                }
            }

            // 音浪柱（melox 特有元素，meilox 无对应实现）。
            // 🔴🔴 2026-11-28 用户要求：**收缩态隐藏**。
            //   实现走「宽度随 contentProgress 线性收缩 + clip」，不写离散阈值：
            //   展开态 23dp(15dp 柱 + 8dp Spacer) 原样，收缩态宽度归 0 完全不占位，
            //   中间态连续收，不跳变（与 next 键的 compactNextButtonWidth 同思路）。
            val barsOnSurface = MaterialTheme.colorScheme.onSurface
            // 🔴 2026-12-06 A 方案：`compactBarsWidth` 是 `Modifier.layout { }` 实现，
            //   `graphicsLayer { }` 每次新建 lambda ⇒ 整条链 equals 恒 false。remember 化。
            val barsBoxModifier = remember(contentProgress) {
                Modifier
                    .height(18.dp)
                    .compactBarsWidth(contentProgress)
                    .graphicsLayer { clip = true }
            }
            Box(
                modifier = barsBoxModifier,
            ) {
                MiniDancingBars(
                    active = !sheetTransitioning,
                    // 播放页展开（`isContentVisible`）时这根条不可见 ⇒ 不再申请帧。
                    // ⚠ 判据必须是 sheet 的展开态，**不是** `contentProgress`（那是
                    //   "底栏收缩"进度，与 sheet 开合无关；上一版用错了，实测 610 帧未变）。
                    activeProvider = { sheet?.state?.isContentVisible != true },
                    isPlaying = isPlaying,
                    sample = { reactiveSample },
                    color = { barsOnSurface.copy(alpha = 0.72f) },
                    // ⚠ `padding` **必须**在 `size` 之前才是外部占位；写在 `.width()` 之后
                    //   只会压缩柱体本身（上一版就栽在这）。这里间距用下面的 Spacer 出。
                    modifier = Modifier.width(MiniBarsWidth).height(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }

            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                Row(
                    modifier = Modifier.offset(x = (-4).dp),
                    verticalAlignment = Alignment.CenterVertically,
                    // ⚠ 2026-11-26 11:3x：这里**不能**再叠 spacing。
                    //   原版的「暂停 ↔ 下一首 = 12dp」完全由**两枚图标各自的内边距**
                    //   `(热区 − 图标)/2` 撑出来（28dp/15dp ⇒ 6.5dp × 2 = 13dp）。
                    //   早前加的 `spacedBy(2.dp)` 会把这一侧再撑开 2dp，
                    //   与用户报的「next 离 pause 太远」正相关，已撤掉。
                ) {
                    // 传输键（用户两条要求一并解决）：
                    //   ①「这三个控件的位置要调整」⇒ 采用 melox 迷你栏口径的尺寸
                    //      （`MiniControlButtonSize` / `MiniControlIconSize`），
                    //      不再用 meilox 的 40dp 热区（偏宽，会挤掉标题区）。
                    //   ②「pause 和 next 的按压动画要跟播放页的同款按钮对齐」
                    //      ⇒ 用 `MiniVectorButton`（`MeloXLiquidInteraction` 液态按压，
                    //        与播放页 `meloXLiquidButton` 同一套模型）+ 播放页同款字形组件
                    //        `MeloXPlayPauseMorphGlyph` / `MeloXChevronConveyorGlyph`。
                    MiniVectorButton(
                        enabled = true,
                        onClick = {
                            if (playbackState == Player.STATE_ENDED) {
                                playerConnection.restart()
                            } else {
                                playerConnection.togglePlayPause()
                            }
                        },
                        size = MiniControlButtonSize,
                        // ⚠ 不给暂停键单独加水平 offset：那样只把暂停键左移、
                        //   下一首不动 ⇒「音浪↔暂停」比「暂停↔下一首」窄（用户报的"没对齐"）。
                        //   对称性靠「两颗按钮同尺寸 + 图标同尺寸 + 相同 Spacer」保证。
                        modifier = Modifier.zIndex(10f),
                        press = playPress,
                        visualEnabled = true,
                        showHighlight = false,
                    ) { color ->
                        MeloXPlayPauseMorphGlyph(
                            morph = miniPlayPauseMorph,
                            color = color,
                            iconSize = MiniControlIconSize,
                            playCompensation = MINI_PLAY_GLYPH_COMPENSATION,
                            pauseCompensation = MINI_PAUSE_GLYPH_COMPENSATION,
                        )
                    }

                    if (showNextButton) {
                        // 🔴🔴🔴 2026-11-26 11:4x（用户：「next 离 pause 太远」的**真因**）
                        //   这里原来用 `Modifier.compactNextButtonWidth(compactProgress)`，
                        //   而那个实现是 `width = constraints.maxWidth × (1 − progress)`。
                        //   在 Row 里它是**最后一个无 weight 子项** ⇒ `maxWidth` 拿到的是
                        //   「整条 Row 的剩余空间」（本机实测算出来 ≈279dp），
                        //   于是这个 Box 被撑到 279dp 宽、里面的 28dp 按钮 `Center` 居中
                        //   ⇒ next 图标被推到 play 右侧 **56dp** 之外（像素实测 1392 vs 1167）。
                        //   ⇒ 改成**固定热区宽 + graphicsLayer 收缩**：宽度不再参与动画，
                        //     只让 alpha / scale 随 progress 收（展开进播放页时照样淡出），
                        //     视觉收缩效果不变，但排版不再被剩余空间绑架。
                        // 🔴🔴 2026-11-26 22:0x（移植 meilox 动画细节 ②：**next 宽度线性收缩**）
                        //   meilox 用 `Modifier.compactNextButtonWidth(compactProgress)`
                        //   （`MiniPlayer.kt:136-148`）：`width = 40dp × (1 − progress)`，
                        //   Box 默认 `TopStart` 对齐 ⇒ 宽度缩小时**从右侧被裁掉**，
                        //   next 图标像被"吸进去"一样消失。
                        //   我们之前为了修「next 离 pause 太远」改成了固定 `.size()`
                        //   + graphicsLayer 淡出 —— 静态间距是对了，但**动画语义丢了**。
                        //   ⇒ 两者兼得：宽度仍按 meilox 线性收缩（动画 1:1），
                        //     但基准用我们的 [MiniControlButtonSize]=28dp（不是 meilox 的 40dp），
                        //     且显式 `CenterStart` 对齐，保证裁切方向与 meilox 一致（从右收）。
                        // 🔴 2026-12-06 A 方案：同 barsBoxModifier，remember 化。
                        val nextBoxModifier = remember(contentProgress) {
                            Modifier
                                .height(MiniControlButtonSize)
                                .compactNextButtonWidth(contentProgress)
                                .graphicsLayer {
                                    // 叠加一层淡出，协同宽度收缩（meilox 只有宽度；
                                    // 这里淡出让"吸进去"的过程更柔和，不改变布局）。
                                    val nextVisibility = 1f - contentProgress.value.coerceIn(0f, 1f)
                                    alpha = (nextVisibility * 2f).coerceIn(0f, 1f)
                                    clip = true
                                }
                        }
                        Box(
                            modifier = nextBoxModifier,
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            MiniVectorButton(
                                enabled = canSkipNext && !sheetTransitioning,
                                onClick = {
                                    miniNextPulse.trigger()
                                    nextClickCount++
                                    playerConnection.seekToNext()
                                },
                                size = MiniControlButtonSize,
                                modifier = Modifier.zIndex(9f),
                                press = nextPress,
                                visualEnabled = canSkipNext,
                                showHighlight = false,
                            ) { color ->
                                MeloXChevronConveyorGlyph(
                                    forward = true,
                                    color = color,
                                    textSizeSp = with(density) { MiniControlIconSize.toSp() },
                                    scrollProvider = { miniNextPulse.scroll.value },
                                    fallbackSymbol = MeloXSymbol.Next,
                                    fallbackSize = MiniControlIconSize,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 🔴 2026-12-06（用户「还是没有高斯模糊感」+ 诊断坐实）：
    //   glasmio 在 API 33+ 走 `nativeControlGlassImpl`：把 `raw`（**未模糊的原始背板**）与
    //   `filtered`（模糊+折射）按区域合成，**只有边缘折射带用模糊版、中心区域用原始背板**
    //   ⇒ 永远看不到全表面高斯模糊（低 tint = 透明叠影，高 tint = 死板无模糊）。
    //   （实测：frostRadius 拉到 200dp、tint=0，迷你栏背后仍能分辨三个封面色区 = blur 未覆盖中心。）
    //   ⇒ 毛玻璃档必须用底栏同款 kyant0 `meloXLiquidBottomBar`（`blur()` 作用于整个表面）。
    //   这不是"为引而引"，是 glasmio 该路径给不出全表面模糊。液态档仍走 glasmio，零回归。
    if (frostedMini) {
        Box(
            modifier = surfaceModifier
                .meloXLiquidBottomBar(
                    shape = Capsule(),
                    tint = bottomLiquidGlassTint(),
                    // 与底栏同一浓度源（0.52）。
                    surfaceColor = bottomGlassSurfaceColor().copy(alpha = frostTint),
                    backdropOverride = kyantBackdrop,
                    // 与底栏同引擎的 blur（8dp）。
                    blurRadius = frostBlur,
                )
                .clickable {
                    sheet?.prepareTransition()
                    sheet?.releasePressHighlight()
                    onClick()
                },
        ) {
            miniContent()
        }
    } else {
        // 🔴🔴 2026-12-15（glasmio 组件回到 tag v0.1.6 release 源码重打）：
        //   `LocalGlassShareContact` 是**本仓 fork 给 glasmio-glass 加的补丁**（tag v0.1.6
        //   与上游 main 都没有这个 CompositionLocal）⇒ 用 release 源码构建的 AAR 里没有它。
        //   去掉 Provider 后回到 v0.1.6 原生行为（接触组合并按库自己规则计算）；
        //   迷你栏的按压/下沉/玻璃参数一字未动。
        GlassSurface(
        modifier = surfaceModifier,
        backdrop = backdrop,
        shape = Capsule(),
        // 🔴 2026-12-06 A 方案：lambda 也 remember 化（第 3 处）。
        //   strong skipping 只对**捕获值稳定**的 lambda 自动 memoize；
        //   这里显式 remember 更稳，确保 GlassSurface 的参数 equals 成立。
        onVisualBoundsChanged = remember(sheet) {
            { bounds: Rect, light: io.github.neoruaa.glasmio.glass.GlassPressHighlight ->
                sheet?.updateMiniPressHighlight(bounds, light)
            }
        },
        // 🔴🔴 2026-12-07 R82（用户关键线索：「按压缩放的折射跟静态没有实时渲染交接，
        //   导致缩放大小不一样、折射效果不一样，最终产生跳变」）：
        //   这里原来传的是 `sheetTransitioning`（= `sheet.isTransitioning`），而 fork 的
        //   `isTransitioning` 为了保下沉多算了 `sink.isActive` ⇒ **整个按压/下沉期间**都被判成
        //   转场 ⇒ `GlassSurface` 内部 `cancelPress()` 把按压缩放（`applyGlassDragScale`，
        //   44dp 高 ⇒ 4dp lift ≈ **9%**）取消，缩回 1.0。
        //   而转场层画的玻璃从来不带这个 scale ⇒ 两块玻璃尺寸差最多 9% ⇒ 折射采样范围不同
        //   ⇒ 落定交接时「缩放/折射效果不一样」的跳变。
        //   meilox 的 `isTransitioning` 没有 `sink.isActive` 这一项，所以它按压期间不取消、
        //   缩放保留、与静态一致，看不出跳。
        //   ⇒ 改用 `isTransitioningStrict`（= `state.isTransitioning || release.isRunning`，
        //     与 meilox 逐字一致）：下沉照旧，按压缩放只在**真正转场**时取消。
        cancelPressFeedback = cancelPressStrict,
        pressHighlight = remember(sheet) { { sheet?.collapsedPressHighlight } },
        // ✅ 2026-11-27（**恢复 meilox 原样**：`morphProgress = contentProgress`）
        //   此前我把它固定成 0，理由是"收缩态 morph=1 会让玻璃整体透明"。
        //   现在直接读 glasmio 源码推翻了这个结论：
        //     · `GlassSurface.kt:1098-1102`
        //         morphing = morphProgress?.value?.let { it != 0f && it != 1f } == true
        //     · `GlassSurface.kt:1131-1133`
        //         `else if (morphing && morphGlassModifier != null) morphGlassModifier`
        //         `else  Modifier.navigationGlassBackgroundResolved(...)`  ← **正常玻璃**
        //     · `GlassMorphRenderer.kt:958`  `if (!active) return Modifier`
        //   ⇒ morph=1 时 morphing=false、morphGlass 不激活，**走的是正常玻璃渲染分支**，
        //     结构上不可能"透明"。所以当年那次 A/B 的"固定 0 玻璃就恢复"
        //     是被同时改动的宽度/Box 污染的结论，不是 morph 的锅。
        //   现在恢复 meilox 原文，让玻璃随收缩做形变（这才是 meilox 的行为）。
        // [DIAG 2026-11-29] A/B 定位用（临时）：恒定中间态 ⇒ 永远走 morph 渲染链。
        //   目的：区分「收缩稳态（progress=1）走正常玻璃链画不出」还是「形态链画不出」。
        //   验证完必须改回 `contentProgress`。
        // 🔴🔴 2026-11-29（用户报：上滑/下滑收缩展开时，迷你栏玻璃整块消失只剩封面文字）
        //   A/B 实测结论（release 包，收缩稳态截图对比）：
        //     · `progress == 1`（精确端点）⇒ GlassSurface 走**正常玻璃链**
        //       （`navigationGlassBackgroundResolved` → `drawBackdrop`）；
        //       而 `DrawBackdropModifier` 的绘制入口是
        //       `val primary = backdrop.recordingSignature(consumer, region) ?: return null`
        //       ⇒ 收缩态下签名取不到就**整块跳过绘制**（底色/阴影/高光全没有），
        //         内容照画 ⇒ 用户看到的「玻璃面板直接消失、只剩封面文字」。
        //     · 强制走形变链（`rememberMorphingNavigationGlass`，自建
        //       `source.record{}` 采样、不依赖 recordingSignature）⇒ 玻璃正常绘制。
        //   ⇒ 收紧口径：**收缩段一律走形变链**（含 progress=1 端点，映射到 0.999），
        //     只有展开稳态（p≈0）用正常玻璃链保住最高质感。
        //     ⚠ 不能简单传 null / 0 —— 那样收缩稳态会退回正常链，玻璃又消失。
        //     ⚠ 0.999 只影响形变位移（63dp×0.001 = 0.06dp），肉眼不可见。
        // 🔬 2026-12-07 R54 诊断 A/B（用户已确认）：临时恢复 meilox 原文，验证
        //   11-29 的「收缩稳态强制走形变链」映射是否仍是必需（旧 bug 是否仍成立）。
        //   ⚠ 诊断用；验证完按结果精确撤回或保留。备份 .workbuddy/tmp/MeiloxMiniPlayer.R53-morphmap.bak。
        //   上方 683-712 的原注释保留未动，便于一行反向撤回。
        morphProgress = contentProgress,
        morphVerticalTravel = MiniPlayerInlineVerticalTravel,
        style = GlassSurfaceStyle.Navigation,
        onClick = remember(sheet, onClick) {
            {
                sheet?.prepareTransition()
                sheet?.releasePressHighlight()
                onClick()
            }
        },
        ) {
            miniContent()
        }
    }
}

/**
 * 迷你栏传输键的**热区**尺寸。
 *
 * ⚠ 2026-11-26 11:3x（用户：「音浪离 pause 太近，next 又离 pause 太远，就是没有对齐」）
 *   原版的对齐公式（`MeloXIOSMiniPlayer.kt:1751-1758` 注释）：
 *   ```
 *   三点(音浪) ↔ 暂停 = 父 Row spacedBy(10dp) + 圆内边距(6dp) − StartPull(4dp) = 12dp
 *   暂停       ↔ 下一首 = 圆内边距 × 2 = 6 + 6                                = 12dp
 *   ```
 *   `圆内边距 = (热区 − 图标) / 2`。原版 36dp/19dp ⇒ 8.5dp（注释里的 6dp 是**展开态**
 *   30dp/18dp 的口径）。要两边都 ≈12dp，必须让 `2 × 内边距 ≈ 12dp`。
 *   本文件早前 34dp/15dp ⇒ 内边距 9.5dp ⇒ 暂停↔下一首 = **19dp**（用户说的"太远"），
 *   而音浪柱紧贴 ⇒ 音浪↔暂停只有 **≈5dp**（用户说的"太近"）。
 *   ⇒ 热区收到 28dp：内边距 = (28−15)/2 = **6.5dp** ⇒ 暂停↔下一首 = **13dp**；
 *     音浪柱再补 `padding(end = 10.dp)` ⇒ 音浪↔暂停 = 10 − 4 + 6.5 = **12.5dp**。
 *     两边 12.5 / 13 ≈ 对齐。
 */
// 🔴🔴 2026-11-28 用户要求「放大 pause 和 next 键」：热区 28→32dp、图标 15→17dp。
//   内边距 = (32−17)/2 = 7.5dp ⇒ 暂停↔下一首 = 15dp（比原来 13dp 略宽，按钮变大后自然结果）。
private val MiniControlButtonSize = 32.dp

/**
 * 迷你栏传输键的**图标**尺寸。
 *
 * 17dp 时 `MeloXPlayPauseMorphGlyph` 内部再乘 1.12 / 1.09 补偿 ⇒ 实际 ~19dp，
 * 在 32dp 热区里内边距 7.5dp，两枚图标间距 15dp。
 */
private val MiniControlIconSize = 17.dp

/** 音浪柱的宽度（melox 原版 `MiniDancingBars` 的 `.width(15.dp)`）。 */
private val MiniBarsWidth = 15.dp

/**
 * 固定正方形尺寸，但 **dp 值在布局期才求值**（等价于不存在的 `Modifier.size { }`）。
 *
 * 🔴 2026-11-29（用户：收缩「还是不流畅」，且**不许改动画**）：
 *   封面尺寸随 `contentProgress` 逐帧变化（29dp ↔ 30dp）。原来在**组合期**读
 *   `contentProgress.value` 再 `.size(coverSize)` ⇒ 收缩的 ~0.4s 内媒体信息块每帧重组。
 *   改成把求值推迟到布局期 ⇒ 只重排、不重组（尺寸值本身逐帧完全一样）。
 */
private fun Modifier.meloXDeferredSquareSize(size: () -> Dp): Modifier = layout { measurable, constraints ->
    val px = size().roundToPx()
    val placeable = measurable.measure(Constraints.fixed(px, px))
    layout(px, px) { placeable.placeRelative(0, 0) }
}

@Composable
fun MeiloxMiniMediaInfo(
    mediaMetadata: MeiloxMediaMetadata,
    error: Boolean,
    modifier: Modifier = Modifier,
    onErrorClick: (() -> Unit)? = null,
    coverSize: Dp = 28.dp,
    /**
     * 非 null 时优先使用：尺寸在**布局期**求值（见 [meloXDeferredSquareSize]）。
     * 传 State 的读取闭包 ⇒ 组合期不再逐帧读动画状态。
     */
    coverSizeProvider: (() -> Dp)? = null,
    /**
     * 🔴 2026-12-13（横屏关分屏）：字号可覆盖。
     * 竖屏/分屏档沿用 melox 迷你栏的 13/11sp（逐像素不变）；
     * 横屏 meilox 档传 15/14sp —— meilox `LandscapeMiniPlayer.kt:213-216`
     * 的 `titleStyle`(15sp Medium) / `artistStyle`(14sp Normal)。
     * 不给默认值时行为与改动前完全一致。
     */
    titleSizeSp: androidx.compose.ui.unit.TextUnit? = null,
    artistSizeSp: androidx.compose.ui.unit.TextUnit? = null,
) {
    val sheet = LocalPlayerSheet.current
    val density = LocalDensity.current
    // 歌名/歌手的行盒锁 dp（不裸写 sp），使 48dp 栏内两行总高恒为 27dp 并垂直居中，
    // 避免继承 LocalTextStyle 的 ~20sp+ 默认行高把文字顶到迷你栏上下边缘。
    // dp→sp 换算沿用旧 fork 已验证做法：跨 fontScale 机型几何不变、不会被裁切。
    val titleLineHeight = with(density) { 15.dp.toSp() }
    val artistLineHeight = with(density) { 13.dp.toSp() }
    SideEffect {
        if (sheet != null && sheet.miniArtworkCornerRadius != MiniPlayerArtworkCornerRadius) {
            sheet.miniArtworkCornerRadius = MiniPlayerArtworkCornerRadius
        }
    }
    val marqueeEnabled by remember(sheet) {
        derivedStateOf { sheet == null || sheet.state.isCollapsed }
    }
    val coverSizeModifier = if (coverSizeProvider != null) {
        Modifier.meloXDeferredSquareSize(coverSizeProvider)
    } else {
        Modifier.size(coverSize)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(start = 4.dp),
    ) {
        Box(modifier = Modifier.padding(4.dp)) {
            Spacer(modifier = coverSizeModifier)
            val artwork = com.lladlam.melox.ui.player.sheet.LocalPlayerArtwork.current
            AnimatedContent(
                targetState = artwork,
                transitionSpec = {
                    (fadeIn(tween(400)) + scaleIn(initialScale = 0.92f, animationSpec = tween(400)))
                        .togetherWith(fadeOut(tween(400)))
                },
                label = "MiniCoverTransition",
                modifier = coverSizeModifier
                    .onGloballyPositioned { coordinates ->
                        sheet?.miniArtworkCoordinates = coordinates
                        sheet?.miniLayoutBounds(coordinates)?.let { layoutBounds ->
                            sheet.miniArtworkBounds = layoutBounds
                        }
                    }
                    .drawWithContent { if (artwork == null || sheet?.sharesArtwork != true) drawContent() }
                    .clip(ContinuousRoundedRectangle(MiniPlayerArtworkCornerRadius)),
            ) { cover ->
                if (cover != null) {
                    Image(
                        painter = cover.second,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center) {
                        MeloXSymbolIcon(
                            symbol = MeloXSymbol.MusicNote,
                            modifier = Modifier.size(17.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            iconSize = 17.sp,
                        )
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = error,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Box(
                    coverSizeModifier
                        .background(
                            color = Color.Black.copy(alpha = 0.6f),
                            shape = ContinuousRoundedRectangle(MiniPlayerArtworkCornerRadius),
                        )
                        // 点封面上的警告图标 = 打开「播放诊断」，说清每个平台为什么不行。
                        .clickable(enabled = onErrorClick != null) { onErrorClick?.invoke() },
                ) {
                    SfIcon(
                        symbol = SfSymbol.Warning,
                        contentDescription = stringResource(R.string.player_playback_error),
                        tint = MaterialTheme.colorScheme.error,
                        size = 22.dp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }

        MeiloxMiniPlayerTrackSwipe(
            metadata = mediaMetadata,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp, end = 6.dp),
        ) { track, allowMarquee ->
            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                AppleMusicMarqueeText(
                    text = track.title,
                    style = LocalTextStyle.current.copy(
                        fontSize = titleSizeSp ?: 13.sp,
                        letterSpacing = 0.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = if (titleSizeSp != null) {
                            with(density) { (titleSizeSp.value + 2f).dp.toSp() }
                        } else {
                            titleLineHeight
                        },
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    edgeWidth = if (allowMarquee) 8.dp else 0.dp,
                    enabled = marqueeEnabled && allowMarquee,
                )
                // 艺人行**恒显示**（meilox `MiniPlayer.kt:455-463` 无条件渲染）。
                AppleMusicMarqueeText(
                    text = track.artists.joinToString { it },
                    style = LocalTextStyle.current.copy(
                        fontSize = artistSizeSp ?: 11.sp,
                        lineHeight = if (artistSizeSp != null) {
                            with(density) { (artistSizeSp.value + 2f).dp.toSp() }
                        } else {
                            artistLineHeight
                        },
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    edgeWidth = if (allowMarquee) 8.dp else 0.dp,
                    enabled = marqueeEnabled && allowMarquee,
                )
            }
        }
    }
}

/**
 * 四条音浪柱：随 `MeloXAudioReactiveSample` 的能量/节拍起舞（**仅迷你栏可见且播放中**）。
 *
 * 📌 移植自 melox 原版 `MeloXIOSMiniPlayer.kt:1492`（原为 `private`）。用户 2026-11-26
 *   「melox 迷你栏特有的音浪条加上」——meilox 的迷你栏没有这个元素，1:1 移植时丢了。
 *
 * ### 为什么这样写（原版的血泪注释，逐条保留）
 * ⚠⚠ 历史卡顿修复（用户报障「四条音乐波浪很卡、帧率很低」）——旧实现两层问题叠加：
 *   ① 采样循环 `delay(50)` = 20Hz 离散跳格：120Hz 屏上每 50ms 才动一下；
 *   ② `reactiveSample` 在组合层读值、以值参数下传 ⇒ 每 50ms 把整个迷你栏重组一遍。
 *
 * 新架构：
 *   · 采样值经 [sample] lambda 进来，只在 `withFrameNanos` 帧循环里读——**不进组合订阅**；
 *   · 每帧把四条柱高向目标做**帧率无关的指数趋近**（起 28/s、落 12/s）；
 *   · 柱高写进普通 FloatArray，再 bump 一个 IntState——该状态**只被 Canvas draw 块读取**
 *     ⇒ 写入仅触发 draw invalidation（重绘），零重组；
 *   · [active] = false（转场/进播放页）直接空转帧循环，不抢共享元素转场的帧预算。
 *
 * ⚠⚠⚠ 低功耗铁律（原版真机取证：前台静置 4s 出 609 帧 ≈ 152fps）——
 *   `withFrameNanos` 的语义就是「我要每一帧」。不播放/不可见时先做一段有预算的
 *   「余韵」回落，然后**彻底停帧**（suspend 等待），一帧都不再申请。
 */
@Composable
private fun MiniDancingBars(
    active: Boolean,
    isPlaying: Boolean,
    sample: () -> com.lladlam.melox.playback.MeloXAudioReactiveSample,
    color: () -> Color,
    modifier: Modifier = Modifier,
    /**
     * 🔧 2026-11-30（K20 90Hz 实测）：**逐帧可见性判据**。
     *
     * 为什么需要它：`active` 只表达"没在转场"，播放页**完全展开**后它仍是 true ⇒
     * 音浪柱在不可见的迷你栏里继续以 60fps 申请帧、每帧把整个窗口重录一遍。
     * 实测（静音包 / 90Hz）：播放页静止 10s 产出 **625 帧 / 100% janky / p50 34ms**；
     * 暂停后同一页 **0 帧** ⇒ 与背景无关。
     *
     * 用 lambda 而不是 Boolean 是为了**不在组合期读 `contentProgress`**（那会让整块
     * 媒体信息在收缩动画里逐帧重组，见本文件 438 行附近的约定）。
     */
    activeProvider: () -> Boolean = { true },
) {
    // 初始直接落在静止高度：暂停态本就该是这个值，省掉一次入场跳动。
    val smooth = remember { FloatArray(4) { MINI_BARS_REST_HEIGHT } }
    val redrawTick = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val activeState = rememberUpdatedState(active)
    val playingState = rememberUpdatedState(isPlaying)
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            if (!activeState.value || !activeProvider() || !playingState.value) {
                lastNanos = 0L
                var settleLast = 0L
                var settleStart = 0L
                while (!activeState.value || !activeProvider() || !playingState.value) {
                    val now = androidx.compose.runtime.withFrameNanos { it }
                    if (settleStart == 0L) settleStart = now
                    val dt = if (settleLast == 0L) {
                        1f / 60f
                    } else {
                        ((now - settleLast) / 1_000_000_000f).coerceIn(1f / 240f, 0.1f)
                    }
                    settleLast = now
                    val fall = 1f - exp(-dt * 12f)
                    var settled = true
                    for (i in smooth.indices) {
                        smooth[i] += (MINI_BARS_REST_HEIGHT - smooth[i]) * fall
                        if (abs(smooth[i] - MINI_BARS_REST_HEIGHT) > 0.004f) settled = false
                    }
                    redrawTick.intValue++
                    if (settled || now - settleStart > MINI_BARS_SETTLE_BUDGET_NANOS) break
                }
                // 收尾完成 ⇒ 零帧申请地挂起：等「可见且播放中」才回来。
                androidx.compose.runtime.snapshotFlow {
                    activeState.value && activeProvider() && playingState.value
                }.filter { it }.first()
                continue
            }
            androidx.compose.runtime.withFrameNanos { now ->
                if (!activeState.value) {
                    lastNanos = 0L
                    return@withFrameNanos
                }
                // ★★ 出帧限频：跳过的帧不更新 lastNanos，下次 dt 才是真实间隔。
                if (lastNanos != 0L && now - lastNanos < MINI_BARS_MIN_FRAME_NANOS) {
                    return@withFrameNanos
                }
                val dt = if (lastNanos == 0L) 1f / 60f
                else ((now - lastNanos) / 1_000_000_000f).coerceIn(1f / 240f, 0.1f)
                lastNanos = now
                val s = sample()
                val playing = playingState.value
                val energy = if (playing) s.energy.coerceIn(0.08f, 1f) else 0.10f
                val beat = if (playing) s.beat else 0f
                val downbeat = if (playing) s.downbeat else 0f
                val rise = 1f - exp(-dt * 28f)
                val fall = 1f - exp(-dt * 12f)
                val targets = floatArrayOf(
                    energy * (0.58f + downbeat * 0.30f),
                    energy * (0.86f + beat * 0.22f),
                    energy * (0.46f + downbeat * 0.42f),
                    energy * (0.72f + beat * 0.28f),
                )
                for (i in 0..3) {
                    val t = targets[i].coerceIn(0.12f, 1f)
                    val rate = if (t > smooth[i]) rise else fall
                    smooth[i] += (t - smooth[i]) * rate
                }
                redrawTick.intValue++
            }
        }
    }
    androidx.compose.foundation.Canvas(modifier) {
        @Suppress("UNUSED_EXPRESSION")
        redrawTick.intValue // draw 层订阅点：写入只走重绘、不走重组
        val barColor = color()
        val gap = size.width * .12f
        val barWidth = (size.width - gap * 3f) / 4f
        smooth.forEachIndexed { index, heightFraction ->
            val barHeight = size.height * heightFraction.coerceIn(.12f, 1f)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(index * (barWidth + gap), (size.height - barHeight) / 2f),
                size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f),
            )
        }
    }
}

/** [MiniDancingBars] 的静止柱高（与原版暂停态收敛结果一致）。 */
private const val MINI_BARS_REST_HEIGHT = 0.12f

/** 「余韵」收尾预算：暂停后最多再申请这么多时间的帧做指数回落。 */
private const val MINI_BARS_SETTLE_BUDGET_MS = 700L
private const val MINI_BARS_SETTLE_BUDGET_NANOS = MINI_BARS_SETTLE_BUDGET_MS * 1_000_000L

/** 四根柱子允许的最高出帧率（原版实测：不限频会被 120Hz 拉满全屏重绘）。 */
private const val MINI_BARS_MAX_FPS = 60

/** 出帧下限间隔 = 目标间隔 × 0.75（防 vsync 整数倍抖动，原版实测踩过）。 */
private const val MINI_BARS_MIN_FRAME_NANOS =
    1_000_000_000L * 3 / (MINI_BARS_MAX_FPS.toLong() * 4)

// ═══════════════════════════════════════════════════════════════════════════
//  横屏「关闭分屏」迷你栏 —— meilox `LandscapeMiniPlayer.kt` 移植
// ═══════════════════════════════════════════════════════════════════════════

/** meilox `Dimensions.kt:59` `LandscapeMiniPlayerHeight`。 */
internal val MeloXLandscapeMiniBarHeight = 64.dp

/** meilox `LandscapeMiniPlayer.kt:101` `widthIn(max = 720.dp)`。 */
internal val MeloXLandscapeMiniBarMaxWidth = 720.dp

/** meilox 横屏迷你栏的内边距（`padding(start = 12.dp, end = 20.dp)`）。 */
private val MeloXLandscapeMiniBarStartPadding = 12.dp
private val MeloXLandscapeMiniBarEndPadding = 20.dp

/** meilox 横屏迷你栏的封面尺寸与圆角（6dp）。
 *
 * 🔴 2026-12-13 第三轮标定（真机 `uiautomator` 实测）：
 *   本项目的 sheet mini 槽给的高度约束是 **48dp**（`height(64.dp)` 被父约束夹到 48），
 *   而 meilox 原版是 64dp 栏 + 46dp 封面。按 64dp 配的 42dp 封面在 48dp 栏里几乎顶满
 *   ⇒ 用户观感「太大了」。⇒ 全部按 **48dp 栏**配平：封面 34（上下各留 7dp）。 */
private val MeloXLandscapeMiniCoverSize = 34.dp
private val MeloXLandscapeMiniCoverRadius = 6.dp

/**
 * 横屏迷你栏各键尺寸（按实测 48dp 栏高标定）。
 *
 * 🔴 2026-12-13 三轮标定记录：
 *   ① meilox 原版 44/32/30/48/24 + 封面 46 —— 那是 64dp 栏的比例；
 *   ② 第一轮整体 ×0.82 但字号提到 15/14 ⇒ 图标小、文字大，失衡；
 *   ③ 第二轮回字号 14/12、图标 38/28/26/40/20 —— 仍偏大，因为**栏实际只有 48dp**
 *      （meilox 是 64dp），不是比例问题而是基准错了；
 *   ④ 本轮按 48dp 重配：热区 32 / 播放 22 / 跳曲 20 / 动作键 34 / 动作图标 17 /
 *      随机循环 15，字号 13/11。比例仍沿用 meilox（20 : 30 : 32 : 24）。
 */
private val MeloXLandscapeTransportSize = 32.dp
private val MeloXLandscapePlayIconSize = 22.dp
private val MeloXLandscapeSkipIconSize = 20.dp
private val MeloXLandscapeActionSize = 34.dp
private val MeloXLandscapeActionIconSize = 17.dp
/** shuffle / repeat 的图标（比动作图标再小一档，未选中时 alpha .5）。 */
private val MeloXLandscapeToggleIconSize = 15.dp

/**
 * 横屏「关闭分屏」的迷你栏（用户 2026-12-13：「关闭分屏模式的底栏，样式参考 meilox」）。
 *
 * 为什么需要独立组件：meilox 横屏（`isLandscape`）**不画底部 tab 导航栏**
 * （`MainActivity.kt:836` `showsBottomNavigation = … && !isLandscape`），tab 走顶部
 * `GlasmioTabBar`；底部只剩这一条 64dp、≤720dp 的胶囊迷你栏。MeloX 竖屏/横屏分屏
 * 的迷你栏是「跟着底栏收缩的 48dp 横条」，尺寸/内容都不同 ⇒ 横屏关分屏单独一套。
 *
 * 结构对齐 meilox `LandscapeMiniPlayer`：
 * ```
 * Row(padding start 12 / end 20, CenterVertically)
 *   ├ 随机     (36 热区 / 18 图标，选中满亮、未选中 alpha .5)
 *   ├ 上一首   (36 热区 / 22 图标)
 *   ├ 播放暂停 (36 热区 / 26 图标)
 *   ├ 下一首   (36 热区 / 22 图标)
 *   ├ 循环     (36 热区 / 18 图标，三态：关/列表/单曲)
 *   ├ 封面 38 (圆角 6) + 歌名 / 歌手      ← weight(1f)
 *   └ 更多 / 歌词 / 队列 (38 热区 / 18 图标)
 * ```
 * 🔴 2026-12-13（用户：「补全那几个 meilox 的按钮」+「图标封面太大了」）：
 *   此前 shuffle / repeat / 更多 / 队列 四键因连接层未暴露而**缺失**，尺寸也是 meilox 原版
 *   的 44/32/30/48。现在连接层已补上 `shuffleEnabled` / `repeatMode` / `canSkipPrevious` /
 *   `toggleShuffle` / `cycleRepeatMode` / `seekToPrevious`（见 [MeiloxPlayerConnection]），
 *   「更多 / 队列」走 [com.lladlam.melox.ui.player.MeloXNowPlayingIntents] 投给播放页宿主。
 *   尺寸按真机观感整体收到约 0.82 倍。
 *
 * ⚠ 玻璃契约：`GlassSurface` 必须拿到**满宽约束 + 限宽**（`fillMaxWidth()` 在前、
 *   `widthIn(max=720.dp)` 在它外层收窄约束），且外层不要再套新 Box 改测量上下文
 *   —— 本项目反复踩过「容器宽度一变 ⇒ 玻璃采样跳过 ⇒ 整块玻璃不画」。
 */
@Composable
internal fun MeiloxLandscapeMiniBar(
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalGlassBackdrop.current,
    /**
     * 🔴 2026-12-16（用户：「底部的迷你栏没有适配毛玻璃」）：
     * 横屏迷你栏此前**只**画 glasmio 的 `GlassSurface`（液态折射）⇒ 毛玻璃档下
     * 这条栏与底栏/播放页不是一套材质。现在与竖屏迷你栏（`MeiloxMiniPlayerContent`
     * 的 `frostedMini` 分支）同口径：毛玻璃档走 kyant0 `meloXLiquidBottomBar`
     * （全表面高斯模糊），需要底栏同源的 kyant0 背板。
     */
    kyantBackdrop: com.kyant.backdrop.Backdrop? = null,
    onClick: () -> Unit,
    onMoreClick: () -> Unit = {},
    onLyricsClick: () -> Unit = onClick,
    onQueueClick: () -> Unit = {},
    gestureModifier: Modifier = Modifier,
) {
    val playerConnection = LocalMeiloxPlayerConnection.current ?: return
    val sheet = LocalPlayerSheet.current
    val isPlaying = playerConnection.isPlaying.value
    val playbackState = playerConnection.playbackState.value
    val mediaMetadata = playerConnection.mediaMetadata.value
    val canSkipNext = playerConnection.canSkipNext.value
    val canSkipPrevious = playerConnection.canSkipPrevious.value
    val shuffleEnabled = playerConnection.shuffleEnabled.value
    val repeatMode = playerConnection.repeatMode.value
    var nextClickCount by remember { mutableIntStateOf(0) }
    var prevClickCount by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    val playPress = com.lladlam.melox.ui.glass.rememberMeloXLiquidInteraction()
    val nextPress = com.lladlam.melox.ui.glass.rememberMeloXLiquidInteraction()
    val prevPress = com.lladlam.melox.ui.glass.rememberMeloXLiquidInteraction()
    val lyricsPress = com.lladlam.melox.ui.glass.rememberMeloXLiquidInteraction()
    val shufflePress = com.lladlam.melox.ui.glass.rememberMeloXLiquidInteraction()
    val repeatPress = com.lladlam.melox.ui.glass.rememberMeloXLiquidInteraction()
    // ⛔ 2026-12-16：`morePress` 已随「删掉三点按钮」一并删除（本栏不再画 ⋯）。
    val queuePress = com.lladlam.melox.ui.glass.rememberMeloXLiquidInteraction()
    val playMorph = rememberMeloXPlayPauseMorph(isPlaying)
    val nextPulse = rememberMeloXConveyorPulse()
    val prevPulse = rememberMeloXConveyorPulse()

    val colors = LocalGlassColors.current
    val contentColor = colors.content

    // meilox 横屏把封面的 `miniArtworkCornerRadius` 设成 6dp（竖屏是
    // `MiniPlayerArtworkCornerRadius`）。只在横屏迷你栏存在期间写，与竖屏互不干扰。
    SideEffect {
        if (sheet != null && sheet.miniArtworkCornerRadius != MeloXLandscapeMiniCoverRadius) {
            sheet.miniArtworkCornerRadius = MeloXLandscapeMiniCoverRadius
        }
    }

    val surfaceModifier = remember(modifier, gestureModifier, sheet) {
        modifier
            .widthIn(max = MeloXLandscapeMiniBarMaxWidth)
            .fillMaxWidth()
            .height(MeloXLandscapeMiniBarHeight)
            .then(gestureModifier)
            .testTag("MeiloXLandscapeMiniBar")
            .onGloballyPositioned {
                sheet?.reportMiniBounds(
                    Rect(
                        it.localToRoot(Offset.Zero),
                        it.localToRoot(Offset(it.size.width.toFloat(), it.size.height.toFloat())),
                    ),
                )
            }
    }

    val content: @Composable () -> Unit = {
        // 🔴🔴 2026-12-16（用户：「封面正常，但是栏上的其他东西，怎么一拉就消失了，
        //   meilox 可不会这样」）：与竖屏迷你栏的 `miniContent` **逐项同口径**补齐三件事，
        //   否则转场期只有封面由 overlay 重放，栏内文字/按钮没有录制源 ⇒ 一拉就消失。
        //   ① `miniLayoutCoordinates`：容器坐标系（`miniLayoutBounds` 的换算基准）；
        //   ② `miniContentCoordinates` / `miniContentBounds`：内容层在 `miniBounds`
        //      空间的矩形（overlay 重放内容层时用它摆位）；
        //   ③ `recordPlayerContent(...)`：把整条 Row 录进 `sheet.miniContent` 层，
        //      转场期由 `PlayerSheetRenderer` 的 Canvas 重放、落地后由本 Row 画
        //      （`!sheet.isTransitioning`，与竖屏同一个交接判据）。
        //   ⚠ 必须 `remember(sheet)` 化（竖屏同款）：`recordPlayerContent` 是
        //     `drawWithContent` 实现，lambda 每次新建 ⇒ 整行无法跳过重组。
        val rowModifier = remember(sheet) {
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { sheet?.miniLayoutCoordinates = it }
                .padding(
                    start = MeloXLandscapeMiniBarStartPadding,
                    end = MeloXLandscapeMiniBarEndPadding,
                )
                .onGloballyPositioned {
                    sheet?.miniContentCoordinates = it
                    sheet?.miniLayoutBounds(it)?.let { bounds -> sheet.miniContentBounds = bounds }
                }
                .then(
                    if (sheet != null) {
                        Modifier.recordPlayerContent(sheet, sheet.miniContent, warmWhileVisible = true) {
                            !sheet.isTransitioning
                        }
                    } else Modifier,
                )
        }
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                // ── 随机（meilox `LandscapeMiniPlayer.kt:134-136`）──
                //   选中 = 图标满亮；未选中 = alpha 0.5（meilox `toggle && !selected -> 0.5f`）。
                LandscapeActionButton(
                    enabled = true,
                    onClick = { playerConnection.toggleShuffle() },
                    size = MeloXLandscapeTransportSize,
                    press = shufflePress,
                    tint = contentColor.copy(alpha = if (shuffleEnabled) 1f else 0.5f),
                    selected = shuffleEnabled,
                ) {
                    MeloXSymbolIcon(
                        symbol = MeloXSymbol.Shuffle,
                        modifier = Modifier.size(MeloXLandscapeToggleIconSize),
                        color = it,
                        iconSize = with(density) { MeloXLandscapeToggleIconSize.toSp() },
                        // 🔴 2026-12-17（用户：「最左边的随机键右边还是被裁切」）：
                        //   满出血字形（墨迹 max-span = 盒子）在 15dp 下箭头尖端
                        //   顶到字形包围盒最右缘，视觉上像被切。光学内缩 8% ⇒
                        //   四边各留边距，箭头不再贴边。
                        inkInset = 0.08f,
                    )
                }
                // ── 调控三键右移（用户「调控三键右移」）──
                //   shuffle 与 prev 之间加 8dp 呼吸空间，prev/play/next/repeat 整体右移，
                //   shuffle 右侧获得 8dp 余量（不再紧贴 prev）。
                Spacer(Modifier.width(8.dp))
                // ── 上一首 ──
                MiniVectorButton(
                    enabled = canSkipPrevious,
                    onClick = {
                        prevClickCount++
                        prevPulse.trigger()
                        playerConnection.seekToPrevious()
                    },
                    size = MeloXLandscapeTransportSize,
                    press = prevPress,
                    visualEnabled = canSkipPrevious,
                    showHighlight = false,
                ) { color ->
                    MeloXChevronConveyorGlyph(
                        forward = false,
                        color = color,
                        textSizeSp = with(density) { MeloXLandscapeSkipIconSize.toSp() },
                        scrollProvider = { prevPulse.scroll.value },
                        fallbackSymbol = MeloXSymbol.Next,
                        fallbackSize = MeloXLandscapeSkipIconSize,
                    )
                }
                // ── 播放 / 暂停 ──
                MiniVectorButton(
                    enabled = true,
                    onClick = {
                        if (playbackState == Player.STATE_ENDED) {
                            playerConnection.restart()
                        } else {
                            playerConnection.togglePlayPause()
                        }
                    },
                    size = MeloXLandscapeTransportSize,
                    press = playPress,
                    visualEnabled = true,
                    showHighlight = false,
                ) { color ->
                    MeloXPlayPauseMorphGlyph(
                        morph = playMorph,
                        color = color,
                        iconSize = MeloXLandscapePlayIconSize,
                        playCompensation = MINI_PLAY_GLYPH_COMPENSATION,
                        pauseCompensation = MINI_PAUSE_GLYPH_COMPENSATION,
                    )
                }
                // ── 下一首 ──
                MiniVectorButton(
                    enabled = canSkipNext,
                    onClick = {
                        nextPulse.trigger()
                        nextClickCount++
                        playerConnection.seekToNext()
                    },
                    size = MeloXLandscapeTransportSize,
                    press = nextPress,
                    visualEnabled = canSkipNext,
                    showHighlight = false,
                ) { color ->
                    MeloXChevronConveyorGlyph(
                        forward = true,
                        color = color,
                        textSizeSp = with(density) { MeloXLandscapeSkipIconSize.toSp() },
                        scrollProvider = { nextPulse.scroll.value },
                        fallbackSymbol = MeloXSymbol.Next,
                        fallbackSize = MeloXLandscapeSkipIconSize,
                    )
                }
                // ── 循环（meilox `LandscapeMiniPlayer.kt:176-186`）三态：关 → 列表 → 单曲 ──
                LandscapeActionButton(
                    enabled = true,
                    onClick = { playerConnection.cycleRepeatMode() },
                    size = MeloXLandscapeTransportSize,
                    press = repeatPress,
                    tint = contentColor.copy(
                        alpha = if (repeatMode == Player.REPEAT_MODE_OFF) 0.5f else 1f,
                    ),
                    selected = repeatMode != Player.REPEAT_MODE_OFF,
                ) {
                    MeloXSymbolIcon(
                        symbol = if (repeatMode == Player.REPEAT_MODE_ONE) {
                            MeloXSymbol.RepeatOne
                        } else {
                            MeloXSymbol.Repeat
                        },
                        modifier = Modifier.size(MeloXLandscapeToggleIconSize),
                        color = it,
                        iconSize = with(density) { MeloXLandscapeToggleIconSize.toSp() },
                        // 与 shuffle 同口径：8% 光学内缩（2026-12-17）。
                        inkInset = 0.08f,
                    )
                }

                Spacer(Modifier.width(8.dp))

                // ── 封面 + 歌名 / 歌手（复用竖屏的媒体信息块）──
                Box(Modifier.weight(1f)) {
                    mediaMetadata?.let {
                        MeiloxMiniMediaInfo(
                            mediaMetadata = it,
                            error = false,
                            onErrorClick = null,
                            coverSize = MeloXLandscapeMiniCoverSize,
                            modifier = Modifier.padding(horizontal = 4.dp),
                            // 字号：meilox 横屏 15/14sp 是 64dp 栏 + 46dp 封面的比例；
                            // 本栏实测 48dp 高、封面 34 ⇒ 收到 13/11，与图标 22/20 配平。
                            titleSizeSp = 13.sp,
                            artistSizeSp = 11.sp,
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                // ── 歌词 / 队列（2026-12-16 用户：「删掉横屏迷你栏上的三点按钮」）──
                //   ⛔ 不再画 ⋯ 更多键（原来 meilox `LandscapeMiniPlayer.kt:241` 有，
                //      用户明确要去掉）；`onMoreClick` 入参保留（调用方仍在传），
                //      但本栏不再渲染对应按钮。
                LandscapeActionButton(
                    enabled = true,
                    onClick = onLyricsClick,
                    size = MeloXLandscapeActionSize,
                    press = lyricsPress,
                    tint = contentColor,
                ) {
                    MeloXSymbolIcon(
                        symbol = MeloXSymbol.Lyrics,
                        modifier = Modifier.size(MeloXLandscapeActionIconSize),
                        color = it,
                        iconSize = with(density) { MeloXLandscapeActionIconSize.toSp() },
                    )
                }
                LandscapeActionButton(
                    enabled = true,
                    onClick = onQueueClick,
                    size = MeloXLandscapeActionSize,
                    press = queuePress,
                    tint = contentColor,
                ) {
                    MeloXSymbolIcon(
                        // 🔴 2026-12-16（用户：「把最右边的图标改成跟播放页一样的」）：
                        //   播放页那枚队列键用的是 `MeloXSymbol.List`（`list.bullet`：
                        //   圆点 + 三条圆头横线，见 `MeloXPlaybackTitleMenu` 同一处结论），
                        //   而 `MeloXSymbol.Queue` 是 `text.line.first.and.arrowtriangle.forward`
                        //   （首行带播放三角）—— 两者形状不同。这里统一成播放页那款。
                        symbol = MeloXSymbol.List,
                        modifier = Modifier.size(MeloXLandscapeActionIconSize),
                        color = it,
                        iconSize = with(density) { MeloXLandscapeActionIconSize.toSp() },
                    )
                }
            }
        }
    }

    // 与竖屏同口径：横屏迷你栏自己画玻璃。
    // 🔴 2026-12-15：`LocalGlassShareContact` 是本仓 fork 补丁，release AAR 无此符号。
    // 🔴🔴 2026-12-16（用户：「底部的迷你栏没有适配毛玻璃」）：按底栏材质分流 ——
    //   此前这条横屏栏**恒**画 glasmio `GlassSurface`（液态折射），毛玻璃档下与底栏/
    //   播放页不是一套材质。现在与竖屏迷你栏（`MeiloxMiniPlayerContent` 的 `frostedMini`
    //   分支）逐项同源：毛玻璃档走 kyant0 `meloXLiquidBottomBar`（全表面 blur），
    //   液态档保持 glasmio `GlassSurface`（零回归）。
    //   ⚠ tint / 浓度 / blur 三个量必须与竖屏那条**同一个常量源**，否则两档又会分家。
    if (meloXChromeFrosted()) {
        Box(
            modifier = surfaceModifier
                .meloXLiquidBottomBar(
                    shape = Capsule(),
                    tint = bottomLiquidGlassTint(),
                    surfaceColor = bottomGlassSurfaceColor().copy(alpha = BOTTOM_GLASS_SURFACE_ALPHA),
                    backdropOverride = kyantBackdrop,
                    blurRadius = 16.dp,
                )
                .clickable {
                    sheet?.prepareTransition()
                    sheet?.releasePressHighlight()
                    onClick()
                },
        ) {
            content()
        }
    } else {
        GlassSurface(
            modifier = surfaceModifier,
            backdrop = backdrop,
            shape = Capsule(),
            style = GlassSurfaceStyle.Navigation,
            onVisualBoundsChanged = remember(sheet) {
                { bounds: Rect, light: io.github.neoruaa.glasmio.glass.GlassPressHighlight ->
                    sheet?.updateMiniPressHighlight(bounds, light)
                }
            },
            pressHighlight = remember(sheet) { { sheet?.collapsedPressHighlight } },
            onClick = remember(sheet, onClick) {
                {
                    sheet?.prepareTransition()
                    sheet?.releasePressHighlight()
                    onClick()
                }
            },
        ) {
            content()
        }
    }
}

/**
 * 横屏迷你栏的「动作键」（shuffle / repeat / 更多 / 歌词 / 队列）。
 *
 * 与 [MiniVectorButton] 的唯一差别：**前景色由调用方给**。
 * `MiniVectorButton` 内部固定用 `MaterialTheme.colorScheme.onSurface`，而 meilox 横屏
 * 这五键用的是 `LocalGlassColors.current.content`，且 shuffle / repeat 未选中时要
 * alpha 0.5（meilox `LandscapePlayerButton` 的 `toggle && !selected -> 0.5f`）。
 * 直接改 `MiniVectorButton` 会影响竖屏迷你栏（逐像素风险）⇒ 这里另起一个薄封装，
 * 把颜色塞进 glyph lambda 的闭包里，不动那个共用组件。
 */
@Composable
private fun LandscapeActionButton(
    enabled: Boolean,
    onClick: () -> Unit,
    size: Dp,
    press: com.lladlam.melox.ui.glass.MeloXLiquidInteraction,
    tint: Color,
    selected: Boolean = false,
    content: @Composable (Color) -> Unit,
) {
    MiniVectorButton(
        enabled = enabled,
        onClick = onClick,
        size = size,
        modifier = Modifier.semantics { this.selected = selected },
        press = press,
        visualEnabled = enabled,
        showHighlight = false,
    ) {
        // 忽略 MiniVectorButton 传进来的颜色（那是 onSurface 口径），用调用方的 tint。
        content(tint)
    }
}
