package com.lladlam.melox.ui.player

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.kyant.capsule.ContinuousRoundedRectangle
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import com.lladlam.melox.ui.glass.HeartPulseVectorIcon
import com.lladlam.melox.ui.glass.meloXScenePageDisc
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.lladlam.melox.ui.glass.MeloSfTypefaceCache
import androidx.compose.ui.res.stringResource
import com.lladlam.melox.R
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import kotlin.math.sqrt
import kotlin.math.roundToInt
import com.lladlam.melox.ui.theme.LocalMeloXFontFamily
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lladlam.melox.ui.glass.meloXLiquidButton
import com.lladlam.melox.ui.glass.MeloXPlaybackModeGlyph
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.meloXIconDrawingScale
import com.lladlam.melox.platform.MeloXVolumeKeyBridge
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.settings.MeloXVolumeControlMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToLong

internal const val MeloXNowPlayingControlsHeight = 279

/**
 * 超宽车机档专用：紧凑控件块高度 = 进度 52 + 间距 14 + 走带 70（[compact] = true）。
 * 去掉了竖屏档 / 平板档那条 42dp 音量条与 22dp 间距 —— 车机高度是瓶颈，控件块必须
 * 压到参考图那种「曲名 + 进度 + 走带」一条窄带，封面才放得下。
 * ⚠ 与 [MeloXIOSNowPlayingScene] 的左列高度预算共用这两个常量，改这里两端同步。
 */
internal const val MeloXCarHeadUnitControlsHeight = 136

/** 车机档 `ScenePageSelector` 一行 + 它前面的 3dp 间距（compact 行高 42dp）。 */
internal const val MeloXCarHeadUnitSelectorHeight = 45

/**
 * 播放器**场景内控件是否可交互**（暂停 / 上一首 / 下一首 / 音量条…）。
 *
 * 展开时，Canvas 上已经显示的控件通过对应的逻辑坐标接收点击。
 * 收起 / 拖动时继续禁用，避免缩小过程碰到暂停或音量。
 *
 * 默认 `true`：未提供时行为与原来完全一致。
 */
internal val LocalMeloXPlayerControlsEnabled =
    androidx.compose.runtime.compositionLocalOf { true }

/**
 * 水平**外扩**（outset）：让内容左右各越出父容器给定边界 [start] / [end] dp。
 *
 * 🔴 2026-12-05 背景：竖屏播放页要「歌名行 / 进度条 / 音量条」比原来的 32dp 容器更贴边，
 * 但本项目 Compose 版本的 `PaddingElement.<init>` 对**所有** padding 重载（对称 horizontal、
 * 绝对 start/end）一律 `require` 非负 ⇒ **负 padding 运行时必闪退**（真机 iQOO 连崩两次）。
 * 所以不能用 `padding(horizontal = -X)`。这个修饰符是**唯一安全**的外扩手段：
 *
 *  - 用 `Modifier.layout` 把传入的 `maxWidth` **放宽** `start + end`，`fillMaxWidth` 的子内容
 *    就真的占到更宽的盒子（不是平移、不是裁剪，是**真变宽**）；
 *  - 绘制时把内容整体左移 `start` ⇒ 左边越出 [start]、右边越出 [end]，中心仍居中；
 *  - **向父级报告原始（未放宽）宽度** ⇒ 父布局尺寸、兄弟节点位置、共享元素 morph 边界
 *    全都不被扰动（这点很关键：np-header / np-controls 的 morph 目标 bounds 保持不变）。
 *
 * ⚠ 与 padding 的区别：这不是 padding，不经过 `PaddingElement` 的非负校验，可为正。
 * 传 0（默认）⇒ 完全等价于不加，逐像素不变（横屏 / 平板 / 车机复用点全部安全）。
 */
internal fun Modifier.meloXOutsetHorizontal(start: Dp = 0.dp, end: Dp = 0.dp): Modifier =
    this.layout { measurable, constraints ->
        val startPx = start.toPx()
        val endPx = end.toPx()
        if (startPx <= 0f && endPx <= 0f) {
            // 无外扩：原样透传，逐像素不变。
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        } else {
            val extra = (startPx + endPx).roundToInt()
            val widened = constraints.copy(
                minWidth = 0,
                maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth,
            )
            val placeable = measurable.measure(widened)
            // 向父级报告原始宽度（不报告放宽后的），绘制时左移 start ⇒ 对称越出两边。
            val reportedWidth =
                if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
            layout(reportedWidth, placeable.height) {
                placeable.placeRelative(x = -startPx.roundToInt(), y = 0)
            }
        }
    }

/**
 * 动态左内缩：内缩量由 [inset] 在**布局期**求值。
 *
 * 🔴 2026-12-05 为什么不用 `padding(start = lerp(...))`：
 *   `padding` 的实参在**组合期**求值 ⇒ 只要它随动画 progress 变，就每帧重组整棵子树
 *   （违反本文件/Scene 既有「绘制期读 `.value`、不重建组合树」的契约，实测会造成明显掉帧）。
 *   这里把 State 的读取下沉到 [Modifier.layout] 的 `measure` 里：Compose 的快照系统会把
 *   「measure 期读到的 State」登记为**布局依赖**，State 变只触发**重新测量/摆放**，不重组。
 *
 * 语义等价于 `padding(start = inset())`（内容宽度 = 容器宽 − inset，内容在 inset 处起排），
 * 但内缩量可以逐帧平滑变化而零重组。默认 0.dp ⇒ 逐像素不变。
 * ⚠ [inset] 允许**负值**（负 = 内容向左越出，等价于左 outset）—— 这是本修饰符的关键能力：
 *   动画需要在「左外扩 4dp」与「左内缩 84dp」两个端点间连续插值，`padding` 做不到。
 */
internal fun Modifier.meloXDynamicStartInset(inset: () -> Dp): Modifier =
    this.layout { measurable, constraints ->
        val insetPx = inset().roundToPx()
        val inner = constraints.copy(
            minWidth = 0,
            maxWidth = if (constraints.hasBoundedWidth) {
                (constraints.maxWidth - insetPx).coerceAtLeast(0)
            } else {
                constraints.maxWidth
            },
        )
        val placeable = measurable.measure(inner)
        val reportedWidth =
            if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width + insetPx
        layout(reportedWidth, placeable.height) {
            placeable.placeRelative(insetPx, 0)
        }
    }

@Composable
internal fun MeloXNowPlayingCoreControls(
    state: MeloXPlaybackUiState,
    page: MeloXNowPlayingPage,
    onPageSelected: (MeloXNowPlayingPage) -> Unit,
    onShowQuality: () -> Unit,
    showPageSelector: Boolean = true,
    compact: Boolean = false,
    /**
     * 是否对「喇叭 / AirPlay / 列表」三类字形使用高精度矢量重绘（2026-09-30 用户要求）。
     *
     * 默认跟随 [compact]：横屏(compact=true)与竖屏 iOS 都走矢量；Classic 场景不传
     * （compact 默认 false）⇒ 保留原 SF 字形，逐像素不变。竖屏 iOS 在调用处显式传
     * `useVectorGlyphs = true`，只换字形、不动布局尺寸。
     */
    useVectorGlyphs: Boolean = compact,
    /**
     * 进度条 / 音量条的**左右对称内缩**（dp）。
     *
     * 横屏封面页用：右列其它部件左缘一律与底部三键里最左那颗按钮齐平（基准 =
     * [MeloXCompactPageSelectorHPadding]，见 `MeloXIOSNowPlayingScene` 顶部契约），
     * 但这两条 bar **不许因此偏心** —— 左右同缩 ⇒ 左缘落到基准、中心仍与暂停键同轴
     * （暂停键在满宽走带行里居中；走带行本身不缩，否则暂停键会跟着偏）。
     * 与竖屏结构同理：竖屏两条 bar 也整体在 `padding(horizontal = 32.dp)` 里，
     * 左缘与选择器按钮的 32dp 留白同基准、且中心在容器中心。
     * 竖屏传默认 0.dp ⇒ 逐像素不变。
     */
    barsInset: Dp = 0.dp,
    /**
     * 进度条 / 音量条的**左右对称外扩**（dp）—— 2026-12-05（用户 5 条调优延续）。
     *
     * 与 [barsInset] 方向相反：[barsInset] 是把两条 bar 往里收（横屏用），这个是把两条 bar
     * **往外推**、越出容器留白（竖屏用）。竖屏封面页传 4.dp ⇒ 两条 bar 从 32dp 留白外扩到
     * 28dp，与歌名行对齐；**底部三键 / 页面选择器不吃它**（仍 32dp，用户 (a) 要求）。
     * 走 [meloXOutsetHorizontal]（非负、非平移、真变宽），默认 0.dp ⇒ 逐像素不变。
     */
    barsOutset: Dp = 0.dp,
    /**
     * 竖屏档「音量条→底部三键」组的上移量（dp），通过收紧音量条上方的间距实现。
     *
     * 默认 null ⇒ 走 [volumeGap] 的既有档位（竖屏 31dp），逐像素不变。
     * iOS 竖屏调用点传 24.dp：音量条与底部三键一起上移 7dp，进度条与主控不动，
     * 底部三键下方相应留出 7dp（[MeloXNowPlayingControlsHeight] 与封面尺寸公式不变）。
     */
    volumeGapOverride: Dp? = null,
    /**
     * 超宽车机档（2026-11-07 H 轮）：把控件压成参考图那种**紧凑窄带** ——
     * 只保留进度 + 走带（+ 可选三键），跳过音量条与它的间距，并用
     * [MeloXCarHeadUnitControlsHeight] 定高。默认 false ⇒ 竖屏 / 平板 / Classic
     * 全部逐像素不变。
     */
    carHeadUnit: Boolean = false,
    /**
     * 平板双栏左列专用（2026-11-14）：垂直间距收紧到**肉眼可辨** ——
     * 进度条→三键 19→8dp、三键→音量条 31→14dp；**音量条→底部三键的 3dp 不变**。
     * 控件块总高保持 [MeloXNowPlayingControlsHeight]（279）⇒ 封面尺寸公式不变、
     * **封面自动保持原大小**（用户要求）；内部用垂直居中消化省下的 28dp ⇒
     * 控件整体中心与原来完全一致，不偏上。
     * 默认 false ⇒ 竖屏 / 车机 / Classic / 横屏封面页全部逐像素不变。
     */
    tabletLandscape: Boolean = false,
    selectorModifier: Modifier = Modifier,
    /**
     * 拖动进度条时向上层广播「预览位置」，供歌词面板在对应进度跟随滚动
     * （Apple Music 原版行为）。不传（null）则维持原行为，调用点（Classic / V2 / 横屏）
     * 都不受影响。
     */
    scrubPreviewState: MeloXScrubPreviewState? = null,
) {
    // 横屏布局把「歌词 / 播放设备 / 列表」三个按钮抽成常驻底栏，
    // 控制区本身只保留进度 + 走带 + 音量，高度相应收窄。
    // ★ 平板双栏档：间距收紧但**总高保持 279**（封面尺寸公式不变 ⇒ 封面原大小），
    //   省下的 28dp 靠 Column 内部垂直居中消化，控件整体中心不变。
    val controlsHeight = when {
        carHeadUnit -> MeloXCarHeadUnitControlsHeight +
            if (showPageSelector) MeloXCarHeadUnitSelectorHeight else 0
        showPageSelector -> MeloXNowPlayingControlsHeight
        else -> MeloXNowPlayingControlsHeight - 53
    }
    val transportGap = when {
        tabletLandscape -> 8.dp
        compact -> 14.dp
        else -> 19.dp
    }
    val volumeGap = when {
        volumeGapOverride != null -> volumeGapOverride
        tabletLandscape -> 14.dp
        compact -> 22.dp
        else -> 31.dp
    }
    val verticalArrangement = if (tabletLandscape) Arrangement.Center else
        Arrangement.Top
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(controlsHeight.dp),
        verticalArrangement = verticalArrangement,
    ) {
        // ★ 2026-12-06（用户「关音量条时底部三键位置要跟开时一样；上面的组件也下移一点」）：
        //   隐藏音量条时**顶部先补一个 volumeGap** —— 进度条 / 切歌三键整体下移「一点」；
        //   下方音量条的位置改放**等高空占位**（[MeloXVolumeBarRowHeight]）。
        //   两处之和恒等于开时的「volumeGap + 音量条高」⇒ 控件块总占位不变，
        //   底部三键（页面选择器）的绝对位置与开时**逐像素一致**。
        //   ⚠ 不要用 weight 补位（上一版做法）：Column 总高固定 279，若开态内容自然高度
        //     不足 279，weight 会把 selector 推到容器底部 ⇒ 比开时低一截（用户实测）。
        if (!carHeadUnit && !MeloXSettingsRuntime.showVolumeSlider) {
            Spacer(Modifier.height(volumeGap))
        }
        SceneProgressControl(
            state,
            onShowQuality,
            // barsOutset：竖屏外扩（越出 32dp 留白到 28dp）；barsInset：横屏内缩对齐三键。
            // 两者方向相反、不同调用点传，默认都 0 ⇒ 互不干扰、逐像素不变。
            Modifier.meloXOutsetHorizontal(start = barsOutset, end = barsOutset)
                .padding(horizontal = barsInset),
            scrubPreviewState = scrubPreviewState,
        )
        Spacer(Modifier.height(transportGap))
        SceneTransportControls(state, compact = compact)
        // ★ 车机档跳过音量条：高度预算全让给封面（见 [MeloXCarHeadUnitControlsHeight]）。
        if (!carHeadUnit) {
            if (MeloXSettingsRuntime.showVolumeSlider) {
                Spacer(Modifier.height(volumeGap))
                SceneVolumeControl(
                    state,
                    Modifier.meloXOutsetHorizontal(start = barsOutset, end = barsOutset)
                        .padding(horizontal = barsInset),
                    compact = compact,
                    useVectorGlyphs = useVectorGlyphs,
                )
            } else {
                // ★ 2026-12-06：隐藏音量条 → 等高空占位（与音量条同高 42dp），
                //   配合顶部补的 volumeGap，底部三键位置与开时逐像素一致（见 Column 头部注释）。
                Spacer(Modifier.height(MeloXVolumeBarRowHeight))
            }
        }
        if (showPageSelector) {
            Spacer(Modifier.height(3.dp))
            ScenePageSelector(
                state = state,
                page = page,
                onPageSelected = onPageSelected,
                compact = compact,
                useVectorGlyphs = useVectorGlyphs,
                modifier = selectorModifier,
            )
        }
    }
}

/**
 * 进度条 / 音量条的**常态**粗细（唯一调参入口，2026-10-18 用户要求「同步增粗」）。
 *
 * ⚠ 两条必须同值 —— 只改一条就会出现「进度条 6dp、音量条 4dp」的粗细不一，
 *   并排放在同一屏上非常明显。旧值是 4dp，在 4x 屏（density=4）上偏细，
 *   与 iOS 那种厚实感的差距肉眼可辨。
 */
internal val MeloXMediaBarThickness = 6.dp

/**
 * 进度条 / 音量条在**拖动/擦洗中**的加粗值（两条共用）。
 * 保持「常态 6 → 拖动 8」的 +2dp 增量，与旧实现（4 → 6）比例一致。
 */
internal val MeloXMediaBarThicknessActive = 8.dp

/**
 * 音量条在控件块里的行高（= [SceneVolumeControl] 内 Row 的 `.height(42.dp)`，恒定、不随
 * compact 变）。隐藏音量条时用它做**等高空占位**，保证控件块总占位与显示时完全一致
 * ⇒ 底部三键（页面选择器）的绝对位置逐像素不变（2026-12-06 用户要求）。
 */
internal val MeloXVolumeBarRowHeight = 42.dp

/** 上游 b6ecc874 改名后的同名常量（PlayerUi / NowPlayingV2 使用）。 */
internal val MeloXVolumeRowHeight = MeloXVolumeBarRowHeight

/**
 * 隐藏音量条时，控件块内容 / 标题行 / 72dp 封面缩略图的**统一下移量**（2026-12-06）。
 *
 * 值 = 竖屏 `MeloXIOSNowPlayingScene` 调用 [MeloXNowPlayingCoreControls] 时传的
 * `volumeGapOverride`（24.dp）。三处必须同值，否则标题/缩略图/控件内容错位：
 *   · 控件块：顶部补 volumeGap、音量条位置放等高空占位（见 Column）；
 *   · 标题行：translationY 叠加 `× headerAlpha`（封面态 0、顶部态 = 本值）；
 *   · 缩略图：SharedHost 的 `compactFrameTop` 加本值（维持「缩略图与标题同 top」）。
 * ⚠ 改竖屏的 volumeGapOverride 时必须同步这里。
 */
internal val MeloXHiddenVolumeBarContentShift = 24.dp

/** Clock position between media-controller polls, clamped to the known duration. */
internal fun interpolatedPlaybackPositionMs(
    anchorPositionMs: Long,
    anchorRealtimeMs: Long,
    nowRealtimeMs: Long,
    durationMs: Long,
): Long {
    val elapsed = (nowRealtimeMs - anchorRealtimeMs).coerceAtLeast(0L)
    val projected = anchorPositionMs.coerceAtLeast(0L) + elapsed
    return if (durationMs > 0L) projected.coerceAtMost(durationMs) else projected
}

@Composable
internal fun SceneProgressControl(
    state: MeloXPlaybackUiState,
    onShowQuality: () -> Unit,
    modifier: Modifier = Modifier,
// 拖动进度条时向上层广播「预览位置」，供歌词面板在对应进度跟随滚动。
    scrubPreviewState: MeloXScrubPreviewState? = null,
    // ★ 2026-10-25 同步上游 0.7.0：上游新增的开关（USB/音频输出面板里传 false）。
    showQuality: Boolean = true,
) {
    val displayedDurationMs = if (state.isInTransition && state.incomingDurationMs > 0L) {
        state.incomingDurationMs
    } else state.durationMs
    val displayedPositionMs = if (state.isInTransition) state.incomingPositionMs else state.positionMs
    // The controller clock is polled at 500/1000 ms. Interpolate between polls
    // so a slow or stale media callback cannot leave the progress bar standing
    // still while audio is playing; every real position update re-anchors it.
    var clockPositionMs by remember(state.mediaId) { mutableLongStateOf(displayedPositionMs) }
    LaunchedEffect(
        state.mediaId,
        state.isPlaying,
        state.isInTransition,
        displayedPositionMs,
        displayedDurationMs,
    ) {
        clockPositionMs = displayedPositionMs
        if (!state.isPlaying || state.isInTransition) return@LaunchedEffect
        val anchorRealtimeMs = SystemClock.elapsedRealtime()
        while (true) {
            clockPositionMs = interpolatedPlaybackPositionMs(
                anchorPositionMs = displayedPositionMs,
                anchorRealtimeMs = anchorRealtimeMs,
                nowRealtimeMs = SystemClock.elapsedRealtime(),
                durationMs = displayedDurationMs,
            )
            delay(200L)
        }
    }
    val animatedPositionMs = if (state.isInTransition) displayedPositionMs else clockPositionMs
    // ⚠ 声明顺序：localProgress 必须**先于** sourceProgress —— duration 未知时 sourceProgress
    //   用它兜底（保持当前显示进度），否则无法引用。
    var scrubbing by remember(state.mediaId) { mutableStateOf(false) }
    var localProgress by remember(state.mediaId) {
        // 初始值按 state 的原始量直接算（不能引 sourceProgress —— 它反过来依赖本值）：
        // 避免「首帧 0 → 下一帧跳到真实进度」的跳变。
        mutableFloatStateOf(
            if (state.durationMs > 0L) {
                (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            },
        )
    }
    val sourceProgress = if (displayedDurationMs > 0L) {
        (animatedPositionMs.toFloat() / displayedDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        // ★★ 2026-12-06（用户「进播放页一直最小最大抽搐 / 关了音量条也出现」）：
        //   duration 未就绪（C.TIME_UNSET，buffering 期会与实际值反复）时**保持当前显示进度**，
        //   绝不回 0 —— 旧实现回 0 ⇒ 进度条 0 ↔ 满格高频抽搐（用户误以为是音量条）。
        //   切歌归零由 remember(state.mediaId) 重置 localProgress 完成。
        localProgress
    }
    var scrubMediaId by remember(state.mediaId) { mutableStateOf<String?>(null) }
    var scrubDurationMs by remember(state.mediaId) { mutableLongStateOf(0L) }
    // ★ 统一「按压放大 + 相对拖动」：首次按下不跳值，拖动按相对位移增减。
    val sliderGesture = rememberMeloXRelativeSliderGesture()
    val trackHeight by animateDpAsState(
        // 🔴🔴 2026-11-13（用户：「进度条长按时不竖向放大，必须滑动才竖向放大」）：
        //   此前只认 `scrubbing`（由 onValueChange 置位），而 onValueChange 只在
        //   **滑动**时回调 ⇒ 长按不动（按住看/等）条不变粗，必须动手指才变粗。
        //   [meloXRelativeSliderPress] 内部已挂 `meloXSliderPressDetector`（旁听按下、
        //   写 `sliderGesture.pressed`），长按即 true ⇒ 用它并进「变粗」判据：
        //   长按 / 滑动 / 点按三种按住态都立即竖向放大，与音量条一致。
        targetValue = if (scrubbing || sliderGesture.pressed) {
            MeloXMediaBarThicknessActive
        } else {
            MeloXMediaBarThickness
        },
        animationSpec = tween(120),
        label = "scene-progress-track-height",
    )

    LaunchedEffect(sourceProgress, scrubbing) {
        if (!scrubbing) localProgress = sourceProgress
    }
    // A Slider gesture can be cancelled when the track changes or when the
    // player enters/exits a transition. Material3 does not always deliver
    // onValueChangeFinished after that cancel; without this reset `scrubbing`
    // stayed true forever and froze the bar at the last drag position.
    LaunchedEffect(state.mediaId) {
        scrubbing = false
        scrubMediaId = null
        sliderGesture.reset()
    }
    LaunchedEffect(state.isInTransition) {
        if (state.isInTransition) {
            scrubbing = false
            scrubMediaId = null
            scrubPreviewState?.clear()
            sliderGesture.reset()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Slider(
            enabled = !state.isInTransition,
            value = localProgress,
            onValueChange = { raw ->
                // 首次按下只锚定、返回 null ⇒ 进度绝不跳到手指位置。
                sliderGesture.onAbsoluteValue(raw, localProgress)?.let { v ->
                    if (!scrubbing) {
                        scrubMediaId = state.mediaId
                        scrubDurationMs = state.durationMs
                    }
                    scrubbing = true
                    localProgress = v.coerceIn(0f, 1f)
                    // 拖动时把预览位置广播给歌词面板，让歌词在对应进度跟随滚动。
                    scrubPreviewState?.update((state.durationMs * localProgress).roundToLong())
                }
            },
            onValueChangeFinished = {
                val end = sliderGesture.finish()
                // ★ 拖动 / 快速点按 / 只按住 三种收尾互斥分流：
                //   · dragged      ⇒ 提交拖动末值（原行为）
                //   · tapValue     ⇒ 快速点一下，松手时跳到该位置（与「按下不跳」共存）
                //   · 都不成立     ⇒ 按住超过点按窗口又没动，什么都不做（不触发无意义 seek）
                val tap = end.tapValue
                if (end.dragged) {
                    if (scrubMediaId == state.mediaId && scrubDurationMs > 0L) {
                        state.seekTo((scrubDurationMs * localProgress).roundToLong())
                    }
                    scrubbing = false
                    scrubMediaId = null
                    // 松手：清除预览，歌词恢复按播放进度跟随。
                    scrubPreviewState?.clear()
                } else if (tap != null && state.durationMs > 0L) {
                    localProgress = tap
                    state.seekTo((state.durationMs * tap).roundToLong())
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .meloXRelativeSliderPress(sliderGesture, enabled = !state.isInTransition),
            thumb = { Spacer(Modifier.size(0.dp)) },
            track = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeight)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.20f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(localProgress)
                            .fillMaxHeight()
                            .background(Color.White.copy(alpha = 0.96f)),
                    )
                }
            },
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
        ) {
            val shownPosition = if (scrubbing) {
                (state.durationMs * localProgress).roundToLong()
            } else {
                animatedPositionMs
            }
            Text(
                text = sceneFormatDuration(shownPosition),
                modifier = Modifier.align(Alignment.CenterStart),
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 11.sp,
                fontFamily = LocalMeloXFontFamily.current,
                fontWeight = FontWeight.Medium,
            )

            if (showQuality && MeloXSettingsRuntime.showPlayerQualityTip) {
                SceneQualityChip(
                    state = state,
                    onShowQuality = onShowQuality,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            Text(
                text = "−${sceneFormatDuration((displayedDurationMs - shownPosition).coerceAtLeast(0L))}",
                modifier = Modifier.align(Alignment.CenterEnd),
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 11.sp,
                fontFamily = LocalMeloXFontFamily.current,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SceneQualityChip(
    state: MeloXPlaybackUiState,
    onShowQuality: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val displayTitle = playbackQualityDisplay(state).chipTitle
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "scene-quality-chip-press",
    )

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .height(22.dp)
                // 材质/圆角对齐 meilox（NEORUAA/MeiloX AppleMusic 播放页）：
                // 纯色半透明填充（0x14FFFFFF ≈ 白 8%）+ ContinuousRoundedRectangle(5.dp)。
                .background(Color(0x14FFFFFF), ContinuousRoundedRectangle(5.dp))
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                ) { onShowQuality() }
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier.size(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                MeloXSymbolIcon(
                    symbol = MeloXSymbol.AutoMix,
                    modifier = Modifier.size(12.dp),
                    color = Color.White.copy(alpha = 0.86f),
                    iconSize = 14.sp,
                )
            }
            Text(
                text = displayTitle,
                color = Color.White.copy(alpha = 0.86f),
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SceneTransportControls(
    state: MeloXPlaybackUiState,
    compact: Boolean = false,
) {
    val rowHeight = if (compact) 70.dp else 82.dp
    val buttonSize = if (compact) 52.dp else 64.dp
    val sideGlyph = if (compact) 28.dp else 34.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(1f))
        SceneTransportButton(
            kind = SceneGlyphKind.Backward,
            visualSize = sideGlyph,
            size = buttonSize,
            onClick = {
                if (state.hasPrevious) state.previous() else state.seekTo(0L)
            },
        )
        Spacer(Modifier.weight(1f))
        ScenePlayPauseButton(state, compact = compact)
        Spacer(Modifier.weight(1f))
        SceneTransportButton(
            kind = SceneGlyphKind.Forward,
            visualSize = sideGlyph,
            size = buttonSize,
            onClick = state::next,
        )
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun ScenePlayPauseButton(
    state: MeloXPlaybackUiState,
    compact: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // ★ 按压反馈：Apple 是「轻微内收」，不是弹跳。
    //   旧实现 `0.86f` + `DampingRatioMediumBouncy`(ζ=0.5) 会在松手后自己弹一条
    //   ~1.07 的正弦波；它和形变缩放是**相乘**关系 ⇒ 两条弹簧叠加 = 明显抖动，
    //   这是「不够丝滑」的第二个来源。改成小幅 + 过阻尼（ζ=1，无过冲）。
    //
    // ⚠ 2026-10-23：**故意不 `by` 解包**。解包就是在组合作用域读 `.value` ⇒ 整段
    //   按压/形变动画期间**每帧重组**这个按钮（连带 `SceneCupertinoGlyph` 的
    //   Canvas + Paint + 字形度量全重建）。保留 `State<Float>`、只在绘制相位读，
    //   动画全程零重组。同理见下面 `morph.scale`。
    val pressScale = animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 1500f),
        label = "scene-play-pause-press",
    )
    val buttonSize = if (compact) 52.dp else 64.dp
    val glyphSize = if (compact) 40.dp else 48.dp

    // ★ 还原 Apple Music 播放/暂停形变：一次连续的「收缩 → 谷底换字 → 弹簧弹回」。
    //
    //   三条硬约束（数值验证得出，违反任意一条都会看出顿挫）：
    //   ① **收缩必须是一条曲线走到底**。旧实现拆成 1→0.5→0.16 两段 tween，
    //      而 (0.4,0,0.2,1) 这条 Material standard 曲线的**末速度恒为 0**
    //      （B'(1)=3(P3−P2)=(0,0)）⇒ 在 scale=0.5 处动画彻底停住、然后重新加速，
    //      谷底再停一次 ⇒ 一次 500ms 形变里塞进两次死停，观感就是「不丝滑」。
    //      现在换成末速度 ≠ 0 的曲线（末速 −2.1/s），全程单向、无中间站。
    //   ② **换字与缩放在同一帧**。旧实现在 tween 结束后才赋值改字形，而字形是
    //      普通 state、要等下一帧重组 ⇒ 换字比缩放晚一帧。现在改由动画 block
    //      在每帧回写时按当前 scale 触发，同帧生效。
    //   ③ **谷底不停顿**。弹簧 animateTo 默认继承上一段的末速度，掉头因此是
    //      连续的（实测最低点 0.215，不是先停到 0 再起步）。
    //
    //   实测（60fps 采样，115ms 收缩 + k=520 弹簧）：谷底 0.215@119ms →
    //   过冲峰 1.099@285ms → 2% 收敛于 369ms，与 prev/next 的节奏一致。
    // ★★ 2026-10-28：形变状态机已抽到 `MeloXTransportMotion.kt` 的
    //   [MeloXPlayPauseMorphController] —— **迷你栏的播放/暂停与这里共用同一份**
    //   （同一套时序、同一组 `SCENE_MORPH_*` 常数，见上方 ①②③ 三条硬约束），
    //   改一处两边一起变。本按钮只保留"自己的尺寸 / 颜色 / 按压"。
    val morph = rememberMeloXPlayPauseMorph(state.isPlaying)

    // ⚠ 2026-10-23：**不要** `by morph.scale.asState()`。
    //   在组合作用域读动画值 ⇒ 形变的每一帧都重组本按钮（连带 `SceneCupertinoGlyph`
    //   里的 Canvas / Paint / `getTextBounds` 全部重建），而按钮的绘制本身根本不需要
    //   重组 —— 这是「不够丝滑」的第一个来源。控制器把 `scale` 保留成 Animatable，
    //   只在下面的绘制相位读 `.value`。

    Box(
        modifier = Modifier
            .size(buttonSize)
            // ★ 2026-11-07（用户：「pause 放大回退时会被切掉」）：**不要**在这里 clip 圆形。
            //   形变回弹的弹簧会过冲到 ~1.099，字形按画布矩阵放大后墨迹探出这个固定
            //   `buttonSize` 的圆 ⇒ 过冲那一帧的暂停竖条上下外角 / 播放三角尖被裁掉。
            //   而这颗键 `indication = null`、又没有任何背景，clip 除了裁字形之外毫无作用。
            //   ⚠ 命中区由 `.size(buttonSize)` 决定，与 clip 无关 ⇒ 删掉不改变交互。
            .clickable(
                interactionSource = interaction,
                indication = null,
                // ⚠ 过渡期禁用（用户报障「缩小播放器里的暂停还能点」）。
                enabled = LocalMeloXPlayerControlsEnabled.current,
                onClick = {
                    morph.startMorphToggle()
                    state.togglePlayPause()
                },
            )
            // ★ 2026-10-23（用户：「缩小时他们的圆角偏小，不是原来的圆角数值」）：
            //   缩放**必须走绘制期画布变换**，不能走 `graphicsLayer`。
            //   `graphicsLayer{ scaleX/scaleY }` 是把**已经栅格化**的那一层位图降采样：
            //   SF 字形 `play.fill` / `pause.fill` 的倒角只有约 0.045 个字形宽，
            //   缩到谷底（0.22）时只剩 1~2px，再经双线性采样就被抹平成直角
            //   ⇒ 视觉上「圆角比原来的数值小」。
            //   而 `DrawScope.scale` 是**画布矩阵**：文本字形会按变换后的 device 尺寸
            //   重新做矢量光栅化，圆角严格 = 设计值 × scale，全程清晰，不会塌成直角。
            //   ⚠ 顺带把按压压缩也并进来（原来在 graphicsLayer 里）：
            //     两者相乘后一次性变换，避免「先位图缩 0.93 再位图缩 0.22」的两段采样。
            .drawWithContent {
                val s = pressScale.value * morph.scale.value
                if (s == 1f) drawContent() else scale(s) { this@drawWithContent.drawContent() }
            },
        contentAlignment = Alignment.Center,
    ) {
        SceneCupertinoGlyph(
            kind = if (morph.displayIsPlaying) SceneGlyphKind.Pause else SceneGlyphKind.Play,
            modifier = Modifier.size(glyphSize),
            color = Color.White,
        )
    }
}

@Composable
private fun SceneTransportButton(
    kind: SceneGlyphKind,
    visualSize: Dp,
    size: Dp = 64.dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // ⚠ 必须保留 State 本身（不要 `by`）：按压缩放要在**绘制期**读（`graphicsLayer` 里
    //   `pressScale.value`）。用 `by` 会把值在**组合期**展开成 Float ⇒ 按压那 0.2s 里
    //   每帧重组整颗按钮，而它只影响一层 transform，白白多一整套 composition。
    val pressScale = animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = 620f,
        ),
        label = "scene-transport-press-${kind.name}",
    )
    val forward = kind == SceneGlyphKind.Forward
    val scope = rememberCoroutineScope()

    // ★★★ Apple Music 上一首/下一首动画 —— 2026-10-21 对参考视频（5658×1080 @30fps，
    //     390 帧，next 按钮墨迹 ROI x=3962..4442 / y=359..627 = 480×268，缝位实测在
    //     墨迹宽/2 = 240）逐帧取证后重建，下面每个数字都是量出来的，不是猜的。
    //
    // ① 字形真相（**推翻了我第一版"两三角镜像"的错判**）：
    //     `forward.fill` / `backward.fill` 是**两个完全同向的实心圆角三角**（» 两个都朝右、
    //     « 两个都朝左），左三角的尖正好顶在右三角的平边上 ⇒ 整幅就是一台"传送带"，
    //     沿跳过方向每次推进**一个三角的步距**（pitch = 墨迹宽/2，实测 240/480 = 0.5）。
    //     ⇒ 不需要任何"翻转"：后三角平移到隔壁槽、新三角在原槽长大，图案自动复原。
    //
    // ② 三元素的实测时序（sv = 弹簧位置 0→1，下表 t = 帧号/12，30fps 共 12 帧 ≈ 0.4s）：
    //       t=0.00  后三角 dx=0.08 pitch；前三角 scale≈0.65 且 alpha≈0.72（**边缩边淡**）
    //       t=0.08  后三角 dx=0.30；前三角 scale≈0.19 / alpha≈0.36；左下方冒出新三角 0.30
    //       t=0.17  后三角 dx=0.56；前三角已消失；新三角 0.56
    //       t=0.25  后三角 dx=0.81；新三角 0.81
    //       t=0.33  后三角 dx=0.97；新三角 0.98      ← 图案基本复原
    //       t=0.42  后三角 dx=1.08；新三角 1.10      ← 过冲
    //       t=0.50  后三角 dx=1.12；新三角 1.12      ← 过冲峰
    //       t=0.92  后三角 dx=1.00；新三角 1.00      ← 收敛
    //     ⇒ **后三角的 dx/pitch 与新三角的 scale 是同一条曲线**（逐帧误差 <0.03）⇒ 二者
    //       由同一个弹簧驱动即可，不必分两条时间轴。
    //
    // ③ 前三角的收缩锚点：实测 f=335 前三角右缘仍钉在 522（= 它自己的 apex）、左缘退到
    //    364 ⇒ **锚在 apex**（朝跳过方向的那个尖），不是锚中心。淡出与收缩同步。
    //
    // ④ 新三角的生长锚点：实测宽度 = 241·sv、且左缘基本钉在槽的左缘（平边）⇒ **锚在平边**。
    //
    // ⑤ 过冲是**弹簧本身**（后三角 dx 冲到 1.12 pitch、新三角 scale 冲到 1.12），不是额外的
    //    整体缩放 —— 峰值帧两三角仍是各自的大小，只是位置/尺寸各自过冲。
    // ⚠ `spec`（字体度量）现在由 `MeloXChevronConveyorGlyph` 内部按字号量取 —— 本按钮
    //   不再自己持有一份，避免与共享实现里那份量两遍（两遍参数相同，纯浪费）。
    val scroll = remember { Animatable(0f) }
    // ⚠ 不要在这里 `val sv by scroll.asState()` —— 那是**组合期**读动画值，`sv` 每帧变一次
    //   就重组一次整颗按钮（`Canvas` 的 draw lambda 也跟着换新对象，绘制命令每帧重录）。
    //   弹簧只有 0.4s 但挂着 120Hz，等于凭空多跑 48 次 composition；在播放页本来就只有
    //   28~49fps 的底噪上，这点成本正好落在**起手那几帧**，表现就是「点下去先顿一下」。
    //   改为在 `Canvas` 的绘制 lambda 里读 `scroll.value`：只 invalidate 重绘，不重组。

    // ⚠ 必须在 onClick()（= 换歌）**之前**启动：换歌会让上层重组，协程最多"被打断"，
    //   而不会"根本没开始"。
    val triggerPulse: () -> Unit = {
        if (!MeloXSettingsRuntime.reduceMotion) {
            scope.launch {
                try {
                    scroll.snapTo(0f)
                    scroll.animateTo(1f, SCENE_TRANSPORT_SPRING)
                    scroll.snapTo(0f)
                } catch (e: Throwable) {
                    // 被下一次点击 / 重组取消：下一拍会 snapTo(0) 重新起手，无需补救。
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale.value
                scaleY = pressScale.value
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                // ⚠ 过渡期禁用（上一首 / 下一首）。
                enabled = LocalMeloXPlayerControlsEnabled.current,
                onClick = {
                    triggerPulse()
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        // ★★ 2026-10-28：传送带字形已抽到 `MeloXTransportMotion.kt` 的
        //   [MeloXChevronConveyorGlyph] —— **迷你栏的「下一首」与这里共用同一份实现**
        //   （同一套字体度量 / 同一条 `SCENE_TRANSPORT_SPRING` / 逐字相同的 Apple 时序，
        //    上方 ①~⑤ 条实测注释与「传送带模型」的三元素都原样搬过去了）。
        //   本按钮只保留"自己的字号与颜色"：播放页 34.sp + 白色。
        MeloXChevronConveyorGlyph(
            forward = forward,
            color = Color.White,
            // 与 `SceneCupertinoGlyph` 里 Backward/Forward 分支的 34.sp **严格同值**
            // ⇒ 静止态（sv=0）与原静态字形逐像素相同。
            textSizeSp = 34.sp,
            // ★ 绘制期读动画值（唯一正确的读法）：在 draw 阶段被登记为快照依赖
            //   ⇒ 弹簧每帧变化只让那块 Canvas 重绘，不触发上层 composition。
            scrollProvider = { scroll.value },
            fallbackSymbol = if (forward) MeloXSymbol.Next else MeloXSymbol.Previous,
            fallbackSize = visualSize,
        )
    }
}

/**
 * `backward.fill` / `forward.fill`（上一首 / 下一首的**两个实心三角**）的绘制参数。
 *
 * ⚠ 为什么播放页要自己量一次字体度量，而不是继续走 [SceneCupertinoGlyph]：
 *   原版渲染链是 `MeloXSymbolIcon(Regular, 34.sp)` → `SfGlyphIcon` → `nativeCanvas.drawText`，
 *   墨迹尺寸与位置完全由字体度量决定（`sf_pro_subset.ttf`，与 `Modifier.size()` 占位盒无关、
 *   且默认不裁剪）。要做「整幅按一个三角步距滚动」的效果，必须先知道**一个三角的步距**，
 *   而 Compose 的布局拿不到这个值 ⇒ 这里用与 `SfGlyphIcon` **逐项相同**的 `Paint`
 *   （同 typeface / 同 textSize / 同 Align.LEFT、且都不开 `ss16`）量一次墨迹 bounds：
 *     · 步距 `pitch` = 两三角之间的**真实接缝**（离屏量出来的，不是 `width/2`，见
 *       [measureChevronPitch]）—— `«` `»` 就是两个同形三角按这个步距等距排列；
 *     · 居中公式与 `SfGlyphIcon` 一字不差 ⇒ 静止态与原版**逐像素相同**。
 *
 * ⚠ 为什么要拆开而不是"整幅平移"：`»` 的两三角是**同向**的（都朝右），整幅滚一个步距后
 *   图案**会**自重合 —— 但重合只发生在**末态**；动画中段前三角要先缩到 0、新三角要从 0 长
 *   出来，所以仍必须拆成独立元素各自驱动（详见 [SceneTransportButton] 上方的 Apple 时序注释）。
 */
internal class SfChevronSpec(
    val paint: android.graphics.Paint,
    val glyph: String,
    val bounds: android.graphics.Rect,
    /**
     * 一个三角的步距（px）—— 后三角要移过的距离，也是两半之间的**真实接缝**。
     *
     * ⚠ 不是 `bounds.width() / 2`，而是离屏量出来的，见 [measureChevronPitch]。
     */
    val pitch: Float,
    /**
     * 字形拆出来的两条闭合轮廓（左三角 / 右三角）+ 精确步距。
     *
     * ⚠ 拆不出来时为 null ⇒ 退化成静态字形（见 [splitChevronHalves]）。
     */
    val halves: SfChevronHalves?,
)

@Composable
internal fun rememberSfChevronSpec(
    kind: SceneGlyphKind,
    /**
     * 量取墨迹用的字号 —— **必须与调用方静态字形的字号逐字相同**，否则静止态
     * （sv=0）与 `MeloXSymbolIcon` 渲染出来的那个 `»` / `«` 对不上。
     * 播放页默认 34.sp（与 `SceneCupertinoGlyph` 的 Backward/Forward 分支同值）；
     * 迷你栏传它自己的 `iconFontSize`（18~22sp）。
     */
    textSizeSp: TextUnit = 34.sp,
): SfChevronSpec? {
    val context = LocalContext.current
    val density = LocalDensity.current
    // `backward.fill` / `forward.fill`，与 MeloXSymbol.Previous / .Next 的 SF 名一致。
    val codePoint = when (kind) {
        SceneGlyphKind.Backward -> 0x10028A
        SceneGlyphKind.Forward -> 0x10028C
        else -> return null
    }
    // 与 `SceneCupertinoGlyph` 里 `SceneGlyphKind.Backward/Forward -> 34.sp` 严格同值
    // （迷你栏传自己的字号，见 [textSizeSp]）。
    val textSizePx = with(density) { textSizeSp.toPx() }
    return remember(context, codePoint, textSizePx) {
        val typeface = MeloSfTypefaceCache.obtain(context, FontWeight.Normal.weight)
            ?: return@remember null
        val paint = android.graphics.Paint(
            android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.SUBPIXEL_TEXT_FLAG,
        ).apply {
            // ⚠ 必须显式给白色：`android.graphics.Paint()` 默认是黑色，
            //   播放页背景也是深色 ⇒ 忘了设色整个图标会"看不见"（踩过一次）。
            this.color = android.graphics.Color.WHITE
            this.typeface = typeface
            this.textSize = textSizePx
            textAlign = android.graphics.Paint.Align.LEFT
            // ⚠ 不设 `fontFeatureSettings = "'ss16' 1"`：它只在旧的
            //   `sf_pro_subset.ttf` 上无效果（该子集没有 ss16 特性），换到完整
            //   `sf_pro_vf.ttf` 后会把符号换成「+1 放大变体」（实测 ×1.28），
            //   这里要量的是**标准尺寸**墨迹，否则 pitch 与 SfGlyphIcon 对不上。
        }
        val glyph = String(Character.toChars(codePoint))
        val bounds = android.graphics.Rect()
        paint.getTextBounds(glyph, 0, glyph.length, bounds)
        SfChevronSpec(
            paint = paint,
            glyph = glyph,
            bounds = bounds,
            pitch = measureChevronPitch(paint, glyph, bounds),
            halves = splitChevronHalves(paint, glyph),
        )
    }
}

/**
 * 一个字形拆出来的**两个三角**：各自是一条完整的闭合轮廓。
 *
 * ⚠ 为什么必须这样拆（而不是像原来那样用裁剪框切字形）：这两个字形里**两个三角在 x 上重叠**
 *   （实测 6 单位 ≈ 0.53px，左三角的平边正好压在右三角的尖上）。裁剪框只要落在能挡掉邻半
 *   平边的位置，就一定会切到本半的圆弧尖（尖的圆角半径只有 ~4px）；反过来保尖就漏平边。
 *   直接画轮廓则两头都不存在：邻半根本不参与绘制，尖端是矢量路径，谁也不会被裁。
 */
internal class SfChevronHalves(
    /** 左三角（ink 靠左的那个）。*/
    val left: Path,
    /** 右三角。*/
    val right: Path,
    /**
     * 两个三角的**中心距** = 精确步距（= 后三角要移过的距离）。
     *
     * ⚠ 与 [SfChevronSpec.pitch] 差 6 单位（0.53px @34sp）：后者是列剖面的接缝（= 平边所在列），
     *   这里用两个同形三角的**中心距**，是数学精确值 ⇒ 后三角落位没有亚像素误差，
     *   动画末态与静止态完全重合（`snapTo(0)` 不再有 0.5px 的跳）。
     */
    val pitch: Float,
)

private fun splitChevronHalves(paint: android.graphics.Paint, glyph: String): SfChevronHalves? {
    val full = android.graphics.Path()
    paint.getTextPath(glyph, 0, glyph.length, 0f, 0f, full)
    val measure = android.graphics.PathMeasure(full, false)
    val contours = ArrayList<android.graphics.Path>(2)
    do {
        val len = measure.length
        if (len > 0f) {
            // ⚠ 每条轮廓必须用**新的** Path：`asComposePath()` 是包装而非拷贝，
            //   复用同一个对象会被下一次 reset 带跑。
            val seg = android.graphics.Path()
            if (measure.getSegment(0f, len, seg, true)) {
                seg.close()
                contours += seg
            }
        }
    } while (measure.nextContour())
    if (contours.size != 2) return null
    val rects = contours.map { p ->
        android.graphics.RectF().also { p.computeBounds(it, true) }
    }
    val order = contours.indices.sortedBy { rects[it].left }
    val leftIdx = order[0]
    val rightIdx = order[1]
    val l = rects[leftIdx]
    val r = rects[rightIdx]
    val pitch = ((r.left + r.right) - (l.left + l.right)) * 0.5f
    if (pitch <= 0.5f) return null
    return SfChevronHalves(
        left = contours[leftIdx].asComposePath(),
        right = contours[rightIdx].asComposePath(),
        pitch = pitch,
    )
}

/**
 * 量出 `backward.fill` / `forward.fill` 两个三角之间的**真实接缝**（= 一个三角的步距）。
 *
 * ⚠⚠ 为什么不能直接用 `bounds.width() / 2` —— 上一版就是被它坑出「一条白竖线」的：
 *    SF 这两个字形的两个三角**并不等宽**，几何中心 ≠ 接缝。拿本机字体实测
 *    （`sf_pro_subset.ttf`，textSize = 34.sp×density×fontScale ≈ 182px）：
 *      · `forward.fill` 墨迹 [22,265] 宽 243、几何中心 143.5，而接缝在 142.5；
 *      · 真机上渲染出来的 `»` 接缝同样偏在几何中心右侧 ~1.5px。
 *    clip 只要偏 1px，静止态就会**切掉左三角的尖**：左三角墨迹停在接缝前 2px、
 *    右三角那道直立平边孤零零立着 ⇒ 用户看到的「一条白竖线」+「两个三角形不一样」。
 *    （用 OpenCV 逐帧量真机录屏确认过：接缝两侧 1081/1082 两列纯背景、右三角平边
 *     从 1083 才开始，而 `width/2` 把 clip 放在了 1081。）
 *
 * 做法：离屏渲染一次字形，按列统计墨迹高度，取**墨迹内部跳变最陡的那一列**当接缝 ——
 *   · `»`：接缝处列画像从 ~10 跳到 ~122（右三角平边立起来）
 *   · `«`：接缝处从 ~121 掉到 ~10（左三角平边到此为止）
 *   两个方向的跳变都是全场最大，且远离墨迹左右缘（边缘 0→full 的跳变要排除）。
 *   一次测量 + `remember` 缓存，开销是一张 ~200×140 的软件位图，可忽略。
 */
private fun measureChevronPitch(
    paint: android.graphics.Paint,
    glyph: String,
    bounds: android.graphics.Rect,
): Float {
    val pad = 4
    val w = bounds.width() + pad * 2
    val h = bounds.height() + pad * 2
    if (w <= pad * 2 + 2 || h <= 0) return bounds.width() / 2f
    val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    // drawText 的 x/y 是「原点 / 基线」，扣掉 bounds 偏移把墨迹左上角放到 (pad, pad)。
    canvas.drawText(glyph, pad - bounds.left.toFloat(), pad - bounds.top.toFloat(), paint)
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    bitmap.recycle()
    val profile = IntArray(w)
    for (y in 0 until h) {
        val row = y * w
        for (x in 0 until w) {
            if (pixels[row + x] ushr 24 > 32) profile[x]++
        }
    }
    // 只在墨迹内部找跳变：左右各让 3px，避开 0→full 的边缘跳变。
    var bestAbs = 0
    var seam = w * 0.5f
    var x = pad + 3
    val limit = w - pad - 3
    while (x < limit) {
        val delta = profile[x] - profile[x - 1]
        val abs = if (delta < 0) -delta else delta
        if (abs > bestAbs) {
            bestAbs = abs
            seam = x - 0.5f
        }
        x++
    }
    // seam 是画布坐标 → 换成「相对墨迹左缘」的步距。
    return (seam - pad).coerceIn(1f, (bounds.width() - 1).toFloat())
}

/**
 * 把字形里的**一个三角**（[SfChevronHalves] 的一条闭合轮廓）画出来，
 * 可再叠加平移 `dx` / 缩放 `scale`（锚点 `pivotX, pivotY`）/ 透明度 `alpha`。
 *
 * 这是 prev/next 动画唯一的入口：三个元素（后三角 / 新三角 / 前三角）全部由它画出，
 * 因此形状、大小、圆角与静止态**同源同尺寸**。
 *
 * ⚠⚠ 这里**没有任何裁剪**。这正是 2026-10-22 修「切换动画时顶点变平」的关键：
 *   旧实现用 `clipRect` 把整幅字形切成两半，而这两个三角在 x 上重叠 6 单位（0.53px），
 *   任何能挡住邻半平边的裁剪位置都会切掉本半的圆弧尖（尖的圆角半径只有 ~4px）。
 *   改成画轮廓后，尖端是矢量路径，绘制阶段不再有任何东西切过它。
 *
 * ⚠ 平移/缩放走 Compose 的 `withTransform`（进 draw 的变换矩阵），**不用**
 *   `drawIntoCanvas { nativeCanvas.translate(...) }`：后者曾经被随后的重绘状态吞掉
 *   （现象是后三角全程不动）。
 *
 * 变换链（数学上与原 `drawText` 版逐一等价）：
 *   canvas 点 = translate(originX + dx, baseline) ∘ scale(s, s, pivot)
 *   原版是 `native.scale(s, s, pivotX, size.height*0.5)` 后 `drawText(.., originX+dx)`，
 *   而 `pivotY` 取的正是墨迹垂直中心（映射到画布中心），所以两者位移完全一致。
 */
internal fun DrawScope.drawChevronHalf(
    half: Path,
    originX: Float,
    baseline: Float,
    dx: Float = 0f,
    scale: Float = 1f,
    pivotX: Float = 0f,
    pivotY: Float = 0f,
    alpha: Float = 1f,
    // ⚠ 播放页恒白；迷你栏是 `onSurface` 色 ⇒ 必须可传（默认保持原行为不变）。
    color: Color = Color.White,
) {
    if (alpha <= 0.01f || scale <= 0.01f) return
    withTransform({
        translate(originX + dx, baseline)
        if (scale != 1f) scale(scale, scale, Offset(pivotX, pivotY))
    }) {
        drawPath(path = half, color = color, alpha = alpha.coerceIn(0f, 1f))
    }
}

// ════════════════════════════════════════════════════════════════════════════
// prev / next 传送带动画的三个标定常数（2026-10-21 Apple 参考视频逐帧实测）
// ════════════════════════════════════════════════════════════════════════════

/**
 * 驱动 prev/next 动画的弹簧。
 *
 * ⚠ 为什么用弹簧而不用 tween：Apple 的过冲**不是**额外叠一层缩放，而是后三角位移 /
 *   新三角生长**本身**就在过冲 —— 实测后三角 dx 冲到 1.12 pitch、新三角 scale 冲到 1.12，
 *   两条曲线逐帧重合（误差 <0.03）。要复现这个"Q 弹"，唯一的自然表达就是让同一个
 *   欠阻尼弹簧同时驱动 dx 与 scale。
 *
 * 参数由实测反解（30fps、12 帧 = 0.4s 那一轮）：
 *   · 首次到达 1.0 在 t≈0.18s，峰值 1.12 在 t≈0.25s，回落到 1.0 在 t≈0.40s
 *     ⇒ 半周期 ≈0.22s ⇒ ωd = 2π/0.44 ≈ 14.3 rad/s
 *   · 过冲量 0.12 = e^(−ζπ/√(1−ζ²)) ⇒ ζ ≈ 0.55
 *   · ω = ωd/√(1−ζ²) ≈ 17.2 ⇒ stiffness = ω² ≈ 296 → 取 **300**
 * Compose 的 `stiffness` 就是 k（质量 1），`dampingRatio` 就是 ζ，二者可直接对应。
 *
 * ⚠ `visibilityThreshold` 必须显式给：留 null 时 `getDurationNanos` 拿不到收敛门限，
 *   动画结束时机不可控（本项目 VRR 控制器对"动画该结束却不结束"极敏感，会钉住刷新率）。
 *   取 1e-3 —— 位移分辨率 0.1% 步距 ≈ 0.24px，肉眼不可见，却能让它干净收尾。
 */
internal val SCENE_TRANSPORT_SPRING: SpringSpec<Float> = spring(
    dampingRatio = 0.55f,
    // Apple 原版整段约 0.4s（30fps 下 12 帧）。
    stiffness = 300f,
    visibilityThreshold = 1e-3f,
)

/**
 * 前三角退出过程占 `sv` 的比例。
 *
 * 实测：sv=0.30 时前三角已缩到 0.19、sv≈0.55 时归零 ⇒ 退出窗口 ≈ [0, 0.55]。
 * 后三角与新三角要到 sv≈0.97 才就位，所以前三角必须在**前半段**就让出位置。
 */
internal const val SCENE_FRONT_EXIT_SPAN = 0.55f

/**
 * prev/next 画布相对墨迹外框的放大倍数。
 *
 * 过冲峰值时后三角会探出墨迹外缘 0.12 pitch（≈墨迹宽的 6%），新三角也会探出一点；
 * ×1.30 给上下左右各留 15% 富余，尖不会被画布边界切掉。
 * （按钮本身 64dp、墨迹仅 45.5×25.5dp，放大后仍稳稳落在圆形热区里。）
 */
internal const val SCENE_GLYPH_CANVAS_SCALE = 1.30f

/** 绘制时向外多让的像素数：和 [SCENE_GLYPH_CANVAS_SCALE] 同源的冗余，双保险。 */
internal val SCENE_TRANSPORT_OVERFLOW = 24f

// ⚠⚠ 历史：这里曾有一个 `SCENE_SHARD_SEAM_SOFT_PX = 1f` 的「接缝 1px alpha 软边」，
//   配合 `drawChevronShard` 的裁剪框使用。2026-10-22 已**整段删除**，原因是它与
//   「顶点不能被削平」在原理上不可兼得 —— 那一版自己的注释就写着：
//     · 硬裁剪对不齐亚像素（实测接缝 258.5、框按整列取整到 258）⇒ 平边最亮那列被带进框里，
//       后三角平移走后没人压着，就成了一条孤立白竖线（录屏 f=1013/1015：该列 n=86、邻列 0）；
//     · 靠「把裁剪框往里缩」挡平边，缩掉的正是本三角自己的圆角尖
//       （实测离尖 1px 已高 8px、每 1px 长 2px，内缩 1.5px 就留下 9px 高的竖直切口）。
//   当时的折中是「1px 软边」，但它只能挡住 1px，而这两个三角在 x 上重叠 6 单位，
//   所以削平问题一直存在（用户 2026-10-22 再次报障「左顶点会变平」）。
//   ⇒ 现在的做法是从根上绕开：**不再切字形**，直接按轮廓画两个三角（见 [drawChevronHalf]）。

// ───────────────────────── 播放/暂停形变（ScenePlayPauseButton） ─────────────────────────

/**
 * 收缩段缓动：`cubic-bezier(0.28, 0.06, 0.55, 0.86)`。
 *
 * 三个端点约束都是量出来的，换曲线前请先算一遍：
 *   · **起手斜率 ≠ 0**（= 0.214）—— 点下去第一帧就要看得见在动。
 *     `(0.4,0,0.2,1)` 这类 Material 曲线起手斜率也是 0，会白等一帧「没反应」。
 *   · **末斜率 ≠ 0**（= 0.311 → 末速 −2.1/s）—— 这是关键。末速度为 0 的曲线会让
 *     收缩在谷底前先**停死**，再靠弹簧重新起步 ⇒ 那不是一次形变，是两次。
 *   · **全程单调**（已验证 2001 点采样无回退）—— 收缩里绝不能出现反向帧。
 */
internal val SCENE_MORPH_SHRINK_EASE = CubicBezierEasing(0.28f, 0.06f, 0.55f, 0.86f)

/** 收缩段时长（ms）。1 → 0.215 大约 7 帧@60fps，短到不拖、长到看得清「缩」。 */
internal const val SCENE_MORPH_SHRINK_MS = 115

/** 谷底缩放：明显小于一半（用户口径「缩到一半换字，接着继续缩」）。 */
internal const val SCENE_MORPH_VALLEY = 0.22f

/** 换字阈值：旧字形缩到一半时换成目标字形。 */
internal const val SCENE_MORPH_SWAP_SCALE = 0.50f

/**
 * 回弹弹簧：ζ=0.55 ⇒ 过冲 ≈1.10（与 prev/next 同一套观感），k=520。
 *
 * 为什么不用原来的 720：k 越大掉头越"折"，视觉上从 V 形弹起而不是从碗底滑出。
 * 520 时 ωd≈21，掉头处速度符号只翻转一次、无二次抖动，谷底实测 0.215（不是 0）。
 * 起步速度由 `Animatable` 从收缩段末速自动继承（−2.1/s），所以谷底不会停顿。
 */
internal val SCENE_MORPH_REBOUND: SpringSpec<Float> = spring(
    dampingRatio = 0.55f,
    stiffness = 520f,
    visibilityThreshold = 1e-3f,
)

/**
 * 连点判定窗口（ms）。略短于一整拍形变的实测收敛时间（≈370ms）：
 * 只要上一次点击的形变还没走完，这一次就算「连点」，改走浅谷底那条轻路径。
 */
internal const val SCENE_MORPH_RAPID_WINDOW_MS = 300L

/**
 * 连点时的浅谷底。**必须显著高于 [SCENE_MORPH_VALLEY]**（0.22）：
 * 连点每次都会把上一拍截断在当前 scale，若目标仍是 0.22，多按几下就单调收敛到 0.22
 * 并停在那儿 —— 正是用户报的「一直按会把按钮压到最小」。0.80 给了下界，
 * 观感是「字形在翻、按钮轻轻呼吸」，不会塌。
 */
internal const val SCENE_MORPH_RAPID_VALLEY = 0.80f

/** 连点浅谷底的下沉时长（ms）：短到只够「点一下」，不参与任何减速停留。 */
internal const val SCENE_MORPH_RAPID_DIP_MS = 60

/**
 * 连点回弹：ζ=0.78 / k=900 —— 比主回弹（ζ=0.55 / k=520）更硬更浅，
 * 只带 ~1.03 的过冲。连点时人眼看到的是字形翻转，多余的弹跳反而显吵。
 */
internal val SCENE_MORPH_RAPID_RECOVER: SpringSpec<Float> = spring(
    dampingRatio = 0.78f,
    stiffness = 900f,
    visibilityThreshold = 1e-3f,
)

/**
 * [SceneVolumeControl] 里那条"音量跟随弹簧"的物理状态：位置 / 速度。
 *
 * ⚠ 存在的唯一理由：这两个量**必须跨 `LaunchedEffect` 重启存活**。
 *   音量跟随动画的 effect key 里带了 `state.volume`，而实体音量键每来一格都会改它 ⇒
 *   effect 每次换档都重启一次。若把 pos/vel 写成 effect 的局部变量，重启即被重置
 *   （速度回到 0）⇒ 每换一档都要"先刹停、再起步" ⇒ 条就"一格一格一顿一顿"。
 *   放在这个对象里，前后相继的多个 effect 实例是在**同一个累加器**上继续推进，只前进不倒退。
 *
 * ⚠ 故意**不是** Compose state：pos/vel 是纯物理量，只在逐帧循环里被读写，
 *   不需要参与快照观察（否则每帧写一次速度就要多触发一次重组）。
 */
private class MeloXVolumeFollowState(start: Float) {
    /** 当前显示位置（0f..1f）。 */
    var position: Float = start

    /** 当前速度（单位/秒）。临界阻尼弹簧下这是**连续性**的载体，绝不能在换档时清零。 */
    var velocity: Float = 0f
}

/**
 * iOS 橡皮筋公式 `b = (1 − 1/(x·c/d + 1))·d` 里的 `c`（Apple / UIScrollView 取 **0.55**）。
 *
 * ⚠ 这里取 **1.1** 而不是 Apple 的 0.55，是为"4dp 细条 + 单按就要看得见"标定的（2026-10-07）。
 *   数值模拟（ω=16 / ζ=0.5 / release=200ms）下的单按峰值 `|position|` 与拉长量：
 *     c=0.7（Apple 量级）→ 0.48 ⇒ 6.2dp，单按几乎看不出"顶到墙"
 *     c=0.9 → 0.55 ⇒ 7.2dp｜**c=1.1 → 0.61 ⇒ 7.9dp（采用）**
 *     c=1.6 → 0.72 ⇒ 9.3dp（偏夸张，且长按时很快就顶满、丢掉"越推越硬"的渐进感）
 *   位移曲线（pull = 越界按次数，上限归一 1.0，c=1.1）：
 *     1 次 → 0.52 ｜ 2 → 0.69 ｜ 3 → 0.76 ｜ 5 → 0.85 ｜ 10 → 0.92 ｜ ∞ → 1.00（**永不到达**）
 *   ⇒ 仍是 iOS 那条"越推越硬但撞不到墙"的凹曲线，只是整体更陡、**第一下就有明确回应**。
 */
private const val IOS_RUBBER_BAND_C = 1.1f

/**
 * 抬手后延迟这么久才真正释放蓄力。
 *
 * ⚠⚠ **不能小于峰值到达时间**，否则"单按一格"根本看不见拉伸（2026-10-07 用户报障）。
 *   解析解实测：ω=16/ζ=0.5 下，从 0 冲到 target≈0.5 的**峰值出现在 ~217ms**；
 *   旧值 90ms 会在动作**爬升途中**就把 target 归零 ⇒ 观感是"顶了一下又缩回"，
 *   人眼判为"没动" ⇒ 表现为**只有一直按着（事件连发累积 pull）才看得出拉伸**。
 *   取 200ms 让峰值刚好落在释放前，单按可见时长 ~317ms（拉长 7.9dp / 变粗 3.1dp）。
 *   仍需**大于**连续快按时"抬起 → 再按下"的几十毫秒间隙，否则蓄力接不上、一抽一抽。
 */
private const val RELEASE_DELAY_MS = 200L

/**
 * 兜底释放：距上次音量键事件超过这么久还没等来 `onKeyUp`，就强制收回。
 *
 * ⚠ 必须大于**长按音量键的初始重复延迟**（系统约为 500ms，之后才每 50ms 连发），
 *   否则长按刚按下的头 0.5s 会被误判成"已抬手" ⇒ 条提前缩回再被连发推开，出现一抽。
 * ⚠ 存在的意义是防呆：万一某个 ROM 压根不投递 `onKeyUp`，条也绝不会永远卡在拉长态。
 */
private const val HOLD_FALLBACK_MS = 700L

/**
 * [SceneVolumeControl] 里"边界过冲拉长"（rubber band）的物理状态。
 *
 * `position`：0 = 常态；+1 = 向**上限侧**拉满（条向右长出去）；-1 = 向**下限侧**拉满（向左长出去）。
 *
 * ⚠ `position` 是 Compose state，这不是笔误 —— 它只在 [drawVolumeTrack] 的 `Canvas` lambda
 *   （**绘制阶段**）里被读，于是每帧只失效绘制层、**不触发重组**。
 *   ⛔⛔ 它**绝不能**在 composable 主体或 `Slider` 的 `track` **组合期插槽**里被读：
 *     那种 lambda 会被 Material3 `Slider` 缓存，绘制时执行的是上一次组合算好的常量
 *     ⇒ 拉伸量恒为首帧的 0（2026-10-07 v74 实测：条高全程 28px、max 处按 11 次宽度 Δ0）。
 *   `velocity` / `direction` 故意**不是** state：前者是纯物理量、只在帧循环里读写；
 *   后者虽是瞬时量，但**绘制期每帧都会重新读取**，不需要靠 state 通知。
 */
private class MeloXVolumeStretchState {
    var position by mutableFloatStateOf(0f)
    var velocity: Float = 0f
    var direction: Int = 1

    /**
     * **原始推力**（未做阻尼），每越界按一次 +1，抬手/超时归零。
     *
     * ⚠ 它和 [position] 的关系就是 iOS 橡皮筋公式（见调用点注释）：
     *   `位移 = pull·c / (1 + pull·c)` —— 凹函数 ⇒ **越推越硬、渐近逼近上限但永远撞不到墙**。
     *   旧实现是"固定冲量 + 硬夹到 1.0"，推两下就死死顶在满量程、速度还被清零，
     *   Apple 在 WWDC18 里把这种手感直接叫做 "hit a wall / feel broken"。
     */
    var pull: Float = 0f

    /** 抬手后的释放时刻（0 = 未排定）。用 `System.nanoTime()` 计，与 `withFrameNanos` 同源。 */
    var releaseAtNanos: Long = 0L

    /** 最近一次音量键事件的时刻：`onKeyUp` 万一不被某些 ROM 投递时，靠它超时兜底释放。 */
    var lastEventNanos: Long = 0L
}

/**
 * 边界"橡皮筋拉长"的**变形量**（单位：dp），在**绘制阶段**由 [drawVolumeTrack] 按 `s` 现算。
 *
 * ⚠⚠ 2026-10-07 用户报障「极限音量下再单点音量键也没有拉伸」——**根因是变形量算错了阶段**
 *   （v74 实测：条高全程恒定 28px、max 处按 11 次宽度 Δ0，而同期音量跟随动画完全正常）：
 *   旧实现把 `val s = abs(volumeStretch.position)` 和 `h`/`extra` 一起算在 Material3 `Slider`
 *   的 `track` **组合期**插槽里。但那个插槽产出的 lambda 会被 Slider **缓存**，绘制时执行的是
 *   「上一次组合算好的常量」⇒ `position` 每帧变化只失效绘制层，而绘制层读到的是**首帧的 0**
 *   ⇒ 拉伸量恒为 0，条永远不动。
 *   （诱因是 [MeloXVolumeStretchState.position] 的注释谎称"只在 graphicsLayer 里被读"——
 *     那是 v73 之前的实现；v74 换成 `Modifier.layout` 后读取点已变成组合期，注释没跟着改。）
 *
 *   ⇒ 正解：**绘制期现算**。`Canvas`/`drawBehind` 的 lambda 每帧重跑、在其中读 `position`
 *     只失效绘制层、不触发重组，同时每帧都能拿到最新位移。
 *
 * ⛔ 圆角必须**在绘制里自己算**（`drawRoundRect` + 半径 = 高/2），不要交给 `clip(CircleShape)`：
 *   任何非均匀缩放（`scaleX`）都会把 `CircleShape` 拉成椭圆（用户实测"圆角不对劲"），
 *   而 `CornerSize.toPx` 只返回**单一半径**、无法表达 X≠Y 的圆角 ⇒ 没有补偿 API 可走。
 *   直接按当前高度算半径 = 真正的胶囊端头，**与缩放完全无关**。
 */
private const val STRETCH_EXTRA_H = 5f
/** 边界拉长时单侧的外鼓量（dp）：`extra = s · STRETCH_EXTRA_W`。 */
private const val STRETCH_EXTRA_W = 13f

@Composable
private fun SceneVolumeControl(
    state: MeloXPlaybackUiState,
    modifier: Modifier = Modifier,
    // compact 仅决定音量条左右喇叭图标的**间距**（横屏 12dp / 竖屏 10dp）；
    // 图标盒尺寸**不再随 compact 变化**（恒为 12 / 15dp）——2026-11-03 修：横屏(compact=true)
    //   曾把喇叭盒放大到 18×24 / 36×24dp，部分机型（如 K20P 横屏走的是手机单栏路径，
    //   非双栏）音量条两侧按钮显得异常巨大；统一回退到竖屏档尺寸即可消除该观感差异。
    // useVectorGlyphs 决定喇叭是否走高精度矢量（左=无弧、右=三弧）。条体始终用**原材质**
    // （轨道 0.20 白 + 当前音量 0.82 白填充、无白边），按用户要求只加粗到与进度条相当(4dp)
    // 并去掉圆球 thumb，这一条对所有形态（竖屏 / 横屏 / Classic）全局一致。
    compact: Boolean = false,
    useVectorGlyphs: Boolean = false,
) {
    var dragging by remember { mutableStateOf(false) }
    // ★ 用于把松手时的系统音量回读丢出主线程（binder 不能挡 UI 帧）。
    val scope = rememberCoroutineScope()
    // ★ 拖动跟手值（连续量，直接来自手指位置，**不加任何动画**）。
    var dragVolume by remember { mutableFloatStateOf(state.volume) }
    // ★ 显示值 = **单一通道**（`dragVolume` 一个变量喂给 Slider）。
    //
    // ⚠⚠ 2026-10-07 用户报障「滑动音量条**偶尔**还会跳变」——根因在旧实现的这一行：
    //     `val shownVolume = if (dragging) dragVolume else easedVolume`
    //   它在**松手那一帧做了一次硬切换**：显示值从「手指的**连续**值」瞬间换成
    //   「`easedVolume` 的**量化**值」。
    //     · System 模式下系统音量是**离散档位**（maxVolume 通常 15 档 ⇒ 每格 ≈ 0.067），
    //       `changeVolume` 会把手指的连续值量化后再回写 `state.volume`；
    //     · 手指停在两档之间时，这一步瞬移最大 ≈ **6.7%** ⇒ 就是那次"跳变"；
    //     · Player 模式是连续量、无量化，永远不出现 ⇒ 也解释了为什么是"**偶尔**"。
    //   （旧注释里「松手时 easedVolume 早已收敛到 state.volume，故切回无跳变」这个推断
    //     是错的：收敛的目标本身就是量化值，跟手指位置差着最多半档。）
    //
    //   修法（已二次迭代，见下）：**不再分出第二条显示通道**，非拖拽期让 `dragVolume` 自己
    //   平滑追到 `state.volume`：
    //     · 拖拽期：`onValueChange` 直接写 `dragVolume`（1:1、零帧滞后，与原来完全一致）；
    //     · 松手：`dragging=false` 只是让下面这个 effect 重启，起点取的就是**手指松开时的
    //       当前值** ⇒ 从那里平滑滑到真实档位，**不存在切换、不可能跳**。
    //
    // ⚠⚠⚠ 2026-10-07 用户报障「**按系统音量键时音量条一格一格一顿一顿**」——
    //   根因就是上一版这里用的 `animate(..., tween(220, FastOutSlowInEasing))`：
    //     · `FastOutSlowInEasing` = cubic-bezier(0.4, 0, 0.2, 1)，**起始斜率为 0**（从静止加速）；
    //     · 音量键每来一格都会改 `state.volume` ⇒ 这个 LaunchedEffect 每格重启一次 ⇒ `animate`
    //       被取消、下一格又从**零速度**起手 ⇒ 每换一档都要「先刹停、再起步」；
    //     · 长按/连按音量键（约每 100ms 一格）时，条永远走不完一程就被打断 ⇒ 停-走-停-走，
    //       观感正是用户说的「一顿一顿」。单按一格时看着反而还行 ⇒ 也解释了这个现象只在
    //       **连续调节**时才明显。
    //   修法：把**速度本身也当作状态**（临界阻尼弹簧 ζ=1，逐帧积分）：
    //     · 换 target 时 `pos` 与 `vel` 都还在 ⇒ **速度连续**，不存在刹停 / 重新起步；
    //     · ζ=1 ⇒ 单调趋近、**无过冲**（不会越过档位再弹回来，也就不存在"弹一下再停"）；
    //     · 弹簧到位时长与距离无关 ⇒ 单按一格与长按连跳的手感一致；
    //     · 仍然只写 `dragVolume` 这一个通道，拖拽分支**一行没动**。
    //
    //   ⚠⚠ 关键细节：弹簧的 `position`/`velocity` 必须**跨 effect 重启存活**。
    //     `state.volume` 是下面 LaunchedEffect 的 key，音量键每来一格都会让 effect 重启一次；
    //     若把 pos/vel 放在 effect 的**局部变量**里，重启就得重新初始化 ⇒ 速度又被清零 ⇒
    //     等于原病没治。所以放到 [MeloXVolumeFollowState]（普通 class，**不是 Compose state**：
    //     这两个量是纯物理量、只被逐帧循环读写，不该参与快照观察，否则每帧多触发一次重组）。
    //     这样多个前后相继的 effect 实例是在**同一个累加器**上继续推进，只会前进、不会倒退。
    val volumeFollow = remember { MeloXVolumeFollowState(state.volume) }
    LaunchedEffect(state.volume, dragging) {
        // 拖拽期绝不介入：任何补间都会让条与手指脱节。
        if (dragging) {
            // 手指说了算：位置贴住手指、速度归零（松手时不该继承拖动前的残余速度）。
            volumeFollow.position = dragVolume
            volumeFollow.velocity = 0f
            return@LaunchedEffect
        }
        // ⚠ 非拖拽期 `dragVolume` 恒等于 `volumeFollow.position` ⇒ 这行是**幂等**的；
        //   真正起作用的只有「拖动 → 松手」那一帧：把起点对齐到**手指最后的位置**
        //   （拖拽期间 `state.volume` 只在跨格时变，手指停在格内时 position 会落后于手指）。
        //   速度已在拖拽分支清零，这里不动它。
        volumeFollow.position = dragVolume
        // ω = 30 rad/s ≈ Compose StiffnessHigh 一档。逐帧数值模拟（60Hz 半隐式欧拉、系统音量
        //   15 档 ⇒ 一格 6.7%）实测的取舍：
        //     ω=20：单格到位 383ms（到亚像素），长按 100ms/格时跟随滞后 0.48 格（约 9px/300px 条宽）；
        //     ω=30：单格到位 283ms，             长按跟随滞后 0.22 格（约 4px）；
        //     ω=40：单格到位 217ms，             跟随滞后 0.12 格 —— 已接近"跳"而不是"滑"。
        //   取 30：单格 ≈ 0.28s 的匀滑行程（贴近 iOS 音量 HUD 的约 0.25s），且长按连跳时
        //   只落后 1/5 格 ⇒ 既"丝滑"又不显拖沓。
        val omega = 30f
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            // 每次进入循环的第一帧按 60Hz **名义步长**积分，两个坑一次避开：
            //   · 若改成"首帧 dt=0 直接跳过"⇒ 连按音量键时每格都白丢一帧，又会残留顿挫；
            //   · 若沿用上一轮迭代的陈旧时间戳 ⇒ 从静置被唤醒时 dt 会顶到 50ms 上限，
            //     一步就跨完一整格 = 肉眼可见的"弹一下"。（参数见下一条注释）
            val dt = if (last == 0L) 1f / 60f
            else ((now - last) / 1_000_000_000.0).toFloat().coerceAtMost(0.05f)
            last = now
            val target = state.volume
            // 临界阻尼弹簧（半隐式欧拉）：a = ω²(target − pos) − 2ω·vel
            //   dt 上限 50ms ⇒ ω·dt ≤ 1 < 2，是半隐式欧拉的稳定区，掉帧时不会发散。
            volumeFollow.velocity +=
                (omega * omega * (target - volumeFollow.position) - 2f * omega * volumeFollow.velocity) * dt
            volumeFollow.position += volumeFollow.velocity * dt
            // ⚠ 到位阈值按**亚像素**取：0.001 是全量程的 0.1%，条宽 300px 时只有 0.3px ⇒
            //   最后一帧"补齐吸附"是不可见的。**不要**再收紧到 1e-4 / 1e-3（旧值）：
            //   临界阻尼的尾段是 (1+ωt)e^{-ωt} 的双指数衰减，从 0.1% 收到 0.01% 要多跑
            //   约 180ms 的空转帧 —— 而 `withFrameNanos` 会持续申请新帧，白烧的帧循环会
            //   拖住刷新率（本项目 VRR 静置回落对这点很敏感）。
            if (abs(target - volumeFollow.position) < 1e-3f && abs(volumeFollow.velocity) < 1e-2f) {
                // 到位：吸附到精确档位并**退出循环**。
                // ⚠ 必须退出 —— `withFrameNanos` 会持续申请新帧，常驻循环会钉住刷新率
                //   （本项目 VRR 控制器对"静置回落"极敏感，绝不能让空转的帧循环续期）。
                volumeFollow.position = target
                volumeFollow.velocity = 0f
                dragVolume = target
                break
            }
            // 只写这一个显示通道；coerce 只作用于显示，物理量 pos 不夹（免得撞墙粘住）。
            dragVolume = volumeFollow.position.coerceIn(0f, 1f)
        }
    }
    val shownVolume = dragVolume

    // ══ 实体音量键通道（2026-10-07 用户：「物理音量键调节时播放页音量移动**还是**不平滑」）══
    //
    // 为什么弹簧修完还是不平滑：弹簧只解决"动画本身的顿挫"，**输入侧**还卡着一条 150ms 的延迟。
    //   · vivo 上硬件音量键不发 VOLUME_CHANGED_ACTION（本仓库 2026-10-06 实测）⇒ 播放页唯一
    //     的信息源是 `MeloXPlayerUi` 里那条 150ms 轮询 ⇒ 按键后条最多等 150ms 才起步
    //     ⇒ 观感就是"先顿一下、再滑一下"。
    //   · 实体按键事件是**同步**送到 Activity 的（`MainActivity.onKeyDown` → `MeloXVolumeKeyBridge`），
    //     用它把"该刷新了"推过来，这条延迟就从「≤150ms」压到「≈1 帧」。
    //   · 顺带拿到"越界按"（顶到最大/最小后继续按）：越界按在系统侧**不留痕迹**（音量值不变），
    //     轮询永远看不见它，只有实体按键事件能识别 ⇒ 这也是"过冲拉长"能做到的前提。
    val volumeStretch = remember { MeloXVolumeStretchState() }
    // 手指一碰本条，蓄力立刻作废：否则"顶到头拉长着"的时候去拖滑块，条会一直挂在拉长态
    //   （主 effect 的 key 只有 eventTick，拖拽开始并不会让它重启）。
    //   只清 pull 就够 —— 回弹循环下一帧看到 pull=0 就会把条送回常态并自行退出。
    LaunchedEffect(dragging) {
        if (dragging) {
            volumeStretch.pull = 0f
            volumeStretch.releaseAtNanos = 0L
            volumeStretch.lastEventNanos = 0L
            // ⚠ 必须把拉长位移也清掉：主 effect 在 `dragging` 时直接 return，不会跑回弹循环，
            //   若只清 pull 不复位 position，拖动时条会一直挂在拉长态（用户之前踩过）。
            volumeStretch.position = 0f
            volumeStretch.velocity = 0f
        }
    }
    // ⚠ key **只放 eventTick**，绝不能把 `dragging` 也放进来：
    //   松手那一帧 `dragging` 会 true→false，effect 跟着重启一次；此时若音量恰好停在端点，
    //   那次"并非按键引起"的重启就会被判成越界按 ⇒ 松手瞬间凭空拉长一下。
    //   `dragging` 在块内读即可 —— effect 重启时用的就是当次组合的最新值。
    LaunchedEffect(MeloXVolumeKeyBridge.eventTick) {
        if (MeloXVolumeKeyBridge.eventTick == 0) return@LaunchedEffect
        // ⚠⚠ `dragging` 自愈（2026-10-07 用户报障「极限过冲永无拉伸」的最终根因）：
        //   本地 `dragging` 只由 `onValueChangeFinished` 复位，而那只在**用户手指**抬起时触发。
        //   转场期 `LocalMeloXPlayerControlsEnabled=false` 会让 Slider 忽略手势、手势被父层
        //   （下拉收起）截断等情形下 `onValueChangeFinished` **根本不会来** ⇒ `dragging` 永久卡 true
        //   ⇒ ① 本effect 每拍都进不了越界分支；② `LaunchedEffect(state.volume, dragging)`
        //      也永远走"拖拽期"分支、停止跟随音量 ⇒ 表现为"整体都没有 AM 动效和交互"。
        //   既然收到实体音量键就说明用户没在拖这条 ⇒ 直接自愈复位。
        if (dragging) dragging = false
        // ⚠⚠ 同一记自愈**必须连 state 层那个一起做**（2026-10-18 用户报障「横屏按音量键条
        //   完全没反应」）：`MeloXPlaybackUiState.volumeDragging` 同样只由 `onValueChangeFinished`
        //   复位，一旦手势被取消就永久卡 true ⇒ `syncSystemVolumeNow()` 恒返回 false ⇒
        //   本 effect 下面那次「即时读」读不到新值、`atEnd` 也永远不成立（音量冻在中段）
        //   ⇒ 条既不跟随也不拉伸。收到实体按键就说明手指没在本条上 ⇒ 直接复位。
        //   （`syncSystemVolumeNow()` 内部另有活跃度窗口兜底，这里只是把恢复提前到这一帧。）
        state.endVolumeDrag()
        // 手指正在拖本条 ⇒ 按键交给系统，条不参与（避免与手指位置打架）。
        // ⚠⚠ 用「本次按键是否真的改变了音量」当唯一互斥判据，**不再**用本地 `dragging`：
        //   本地 `dragging` 只由 `onValueChangeFinished` 复位，而那只在**用户手指**抬起时触发；
        //   一旦因任何原因没复位（转场期禁用、手势被父层截断、页面重建…）它会**永久卡 true**，
        //   之后每次按键都在这里 return ⇒ "过冲拉伸永远不发生"（2026-10-07 实测定位）。
        //   而"音量值真的没动"本身就是越界的定义，天然覆盖了拖拽中（拖拽时音量由手指控制，
        //   按键的增删会被下一行的 `changed` 反映出来）。
        // ⚠ 也不因 `volumeControlMode` 提前 return：越界拉长是**纯视觉反馈**，
        //   与"音量写到系统还是播放器内部"无关（两种模式下音量键都会顶住）。
        //   真正需要 System 模式的地方是 `syncSystemVolumeNow()` 内部，它自己会判。

        val bridge = MeloXVolumeKeyBridge
        val dir = bridge.lastDirection
        if (bridge.lastWasRelease) {
            // ── 抬手：排定释放 ──────────────────────────────────────────────────
            //   不立即清零，而是延后 [RELEASE_DELAY_MS] 再释放：连续快按时
            //   "抬起 → 再按下"的间隙远小于这个值 ⇒ 蓄力能接上，不会一次一抽。
            volumeStretch.releaseAtNanos = System.nanoTime() + RELEASE_DELAY_MS * 1_000_000L
        } else {
            // ── 按下 ────────────────────────────────────────────────────────────
            // ① 即时读一次系统档位，把 150ms 轮询的延迟压到 ≈1 帧。
            //    音量键的真正处理在 system_server 的 `interceptKeyBeforeQueueing`，早于事件投递给 App
            //    ⇒ 这里读到的通常就是**调完之后**的值，无需任何乐观预测。
            //    ⚠ 这是一次主线程 binder，但**每次按键仅一次**（≈0.1ms）；被禁掉的是
            //      "拖动期每像素一次 binder"，两者量级完全不同，别混为一谈。
            //    ⚠ 再补读一次兜竞态：`AudioService.adjustStreamVolume` 是 **oneway** 调用
            //      （system_server 不等待落盘就返回），理论上存在"按键事件先到 App、音量还没生效"
            //      的窗口。少了这一步，普通按键会被误判成"越界按"而凭空拉长一下。
            var changed = state.syncSystemVolumeNow()
            if (!changed) {
                withFrameNanos { }
                withFrameNanos { }
                changed = state.syncSystemVolumeNow()
            }
            if (dir != 0) volumeStretch.direction = dir
            // ② 越界按 = 音量值**真的没动**（`!changed`）+ 而且**确实停在那一端**。
            //    越界按在系统侧不留痕迹（音量值不变），只能由实体按键事件识别 ——
            //    这正是必须走 `Activity.onKeyDown` 而不能靠轮询的原因。
            //    ⚠ 端点判据用**归一化后**的 `state.volume`（两种模式都是 0..1），
            //      不要写死 1e-3f 之外的余量：vivo 的 `STREAM_MUSIC` Max 是 150（不是 15），
            //      归一化后正好 1.0，端点命中。
            val atEnd = dir != 0 &&
                (if (dir > 0) state.volume >= 1f - 1e-3f else state.volume <= 1e-3f)
            // ⚠⚠ 长按自动重复**不再累加**蓄力（2026-10-07 用户报障「长按到极限会二次拉伸」）。
            //   `repeatCount > 0` = 同一根手指还没抬，系统在自动重复发 onKeyDown。
            //   iOS 语义是**一次手势 = 一次蓄力脉冲**，与系统重复几次无关；
            //   新的蓄力必须等手指真正抬起后再按下（`repeatCount == 0`）。
            //   ⇒ 这里既不累加、也不清零：保持当前蓄力，让条维持在同一拉伸量。
            val freshPress = bridge.isFreshPress
            if (!changed && atEnd) {
                if (freshPress) {
                    // 新的按压：蓄力**吃满**一整份（不是 +1），保证「单按一格就看得见拉伸」。
                    // 旧实现 `pull += 1f` 依赖"多次累加才够大"，而单按时 iOS 橡皮筋
                    // c=1.1 只给出 0.52target ⇒ 加上释放延迟，视觉上几乎等于没动。
                    volumeStretch.pull = 1f
                }
                // 长按重复：什么都不做（维持既有拉伸量）
            } else {
                // 音量真的动了 ⇒ 不再是"顶住"状态，取消蓄力，让条收回常态。
                volumeStretch.pull = 0f
            }
            // ⚠ 只有"新手势"才取消上一次抬手排定的释放；长按重复期间保持它，
            //   否则长按中途就会因release 超时而把条拉回去（视觉上闪一下）。
            if (freshPress) volumeStretch.releaseAtNanos = 0L
        }
        volumeStretch.lastEventNanos = System.nanoTime()

        // ── 弹性跟随 + 释放判定 ─────────────────────────────────────────────────
        // 跟随**解析解**推进（不是数值积分）：
        // ⚠ 这里绝不能用半隐式欧拉那套 —— 阻尼项 `2ζω·dt` 在 ω=16~18 时已达 0.3，
        //   每帧要削掉 30% 速度，数值阻尼会把幅度吃掉一大半、还会把过程压成硬跳。
        //   （实测：同一组参数半隐式欧拉算出的峰值只有 0.046 量程 ≈ 0.6dp，肉眼完全不可见，
        //     而解析解是 1.000 —— 这是算法问题，调参救不了。）
        // ⚠ 解析解还与**帧率无关**：60Hz / 120Hz 走同一条轨迹。
        // ★ 2026-10-07 用户报障：「原版的拉伸没有这种回弹弹簧」——
        //   旧实现 ζ=0.50 是**欠阻尼**，抬手回位时会越过 0 摆到反侧、再摆回来，
        //   视觉上就是「duang 一下」的多余振荡 —— 那是弹簧玩具，不是 iOS。
        //   iOS 橡皮筋回位是**单调收敛、不越界**：等价于**临界阻尼 ζ=1**。
        val omega = 18f
        val decay = omega                 // ζ=1 ⇒ ζω = ω
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 1f / 60f
            else ((now - last) / 1_000_000_000.0).toFloat().coerceAtMost(0.05f)
            last = now
            // 释放判定（两条路，任一生效即释放）：
            //   ① 抬手后过了 [RELEASE_DELAY_MS]；
            //   ② 兜底：距上次按键事件超过 [HOLD_FALLBACK_MS] 说明这个 ROM 可能压根不投递
            //      `onKeyUp` ⇒ 宁可提前收回，也不能让条永远卡在拉长态。
            if (volumeStretch.releaseAtNanos != 0L && now >= volumeStretch.releaseAtNanos) {
                volumeStretch.pull = 0f
                volumeStretch.releaseAtNanos = 0L
            }
            if (volumeStretch.lastEventNanos != 0L &&
                now - volumeStretch.lastEventNanos > HOLD_FALLBACK_MS * 1_000_000L
            ) {
                volumeStretch.pull = 0f
                volumeStretch.releaseAtNanos = 0L
            }
            // ★ iOS 橡皮筋（UIScrollView 自 iOS 6 起的官方公式，已归一到"上限 = 1"）：
            //     b = (1 − 1/(x·c/d + 1))·d        Apple 取 c = 0.55
            //   把 x 记作 pull、d 归一成 1，公式化简为 b = pull·c/(1 + pull·c)。
            //   ⚠ 这里用 [IOS_RUBBER_BAND_C]=1.1 而非 Apple 的 0.55 —— 见该常量注释：
            //     要保证「**单按一格**就看得见拉伸」，c 必须够大（详见 2026-10-07 模拟数据）。
            //   凹函数 ⇒ **越推越硬、渐近逼近上限但永远撞不到墙**：
            //     单按 → 0.52；连按 8 次 → 0.85；∞ → 1.00（永不到达）。
            val target = volumeStretch.direction * IOS_RUBBER_BAND_C * volumeStretch.pull /
                (1f + IOS_RUBBER_BAND_C * volumeStretch.pull)
            // 带目标位置的阻尼振子：x'' = −ω²(x − target) − 2ζω·x'
            //   令 y = x − target ⇒ y'' = −ω²y − 2ζω·y'（单帧内 target 视为常数，逐帧更新）
            //   ⛔ ζ=1（临界阻尼）专用解：y(t) = (y0 + (v0 + ω·y0)·t)·e^{−ωt}
            //     这是**单调收敛、绝不过冲**的唯一解析形式；
            //     欠阻尼那个 e^{−ζωt}(y·cos ωd t + B·sin ωd t) 在 ζ=1 时 ωd→0（除零），
            //     且它本身就是"会摆回去"的振荡解 —— 与 iOS 手感相反，⛔ 勿再改回。
            val y = volumeStretch.position - target
            val vel = volumeStretch.velocity
            val e = exp(-decay * dt)
            val b = vel + decay * y                       // = v0 + ω·y0（ω=ζω）
            val yNew = (y + b * dt) * e
            val vNew = (b - decay * (y + b * dt)) * e
            volumeStretch.position = target + yNew
            volumeStretch.velocity = vNew
            // 收干净就退出：`withFrameNanos` 会持续申请新帧，常驻循环会钉住刷新率
            //   （本项目 VRR 控制器对"静置回落"极敏感，绝不能让空转的帧循环续期）。
            if (volumeStretch.pull == 0f && volumeStretch.releaseAtNanos == 0L &&
                abs(yNew) < 0.01f && abs(vNew) < 0.08f
            ) {
                volumeStretch.position = 0f
                volumeStretch.velocity = 0f
                break
            }
        }
    }

    // ══ 音量条的"膨胀"（6dp → 8dp）══════════════════════════════════════════════
    //
    // ★ 2026-10-19 用户报障「**横屏**音量条**拖动**时不会膨胀」⇒ 两条根因，两条都堵：
    //
    //  ① **必须感知"手指按上来"**，不能只认 `dragging`。
    //     `dragging` 只由 `onValueChange` 置位；一旦 Slider 的手势被别处吃掉/取消（横屏封面页
    //     外面还挂着竖直 `draggable` 的收起手势、`LocalMeloXPlayerControlsEnabled` 转场期
    //     为 false、页面在 `AnimatedContent` 里刚重建…），`onValueChange` 可能一次都不来
    //     ⇒ 条既不跟手也不膨胀。改为在 Row 上**旁听**按下/抬起（Initial pass、不消费），
    //     只要手指落在音量区上，条就立刻膨胀 —— 这也是 iOS 的语义（碰到控制条就变粗）。
    //  ② **粗细必须在绘制期求值**，不能只在 `Slider` 的 `track` 插槽里读。
    //     Material3 会把 `track` 插槽的产出缓存，插槽里读到的量只在它那次组合时求值
    //     （同 `position` 的老坑，见 `drawVolumeTrack` 的 KDOC）⇒ 动画跑到 8dp、画面还是 6dp。
    //     改成把 0..1 的动画 State 传进 `Canvas`，在**绘制 lambda 里**读 ⇒ 每帧拿最新值，
    //     且只失效绘制层、不触发重组。
    var pressing by remember { mutableStateOf(false) }
    val controlsEnabled = LocalMeloXPlayerControlsEnabled.current
    // ★ 统一「按压放大 + 相对拖动」（与 SceneProgressControl 同一份交互状态）。
    val sliderGesture = rememberMeloXRelativeSliderGesture()
    val volumeActive = dragging || pressing
    // ★ 整行（滑块 + 左右两个喇叭）**共用一份**按压弹簧：以前只缩放中间的 Slider，
    //   两侧图标纹丝不动 ⇒ 用户报障「音量条的左右两个按钮不跟随的话好怪」。
    //   缩放层挂在 Row 上，三个子元素一起放大、相对间距同步 ⇒ 不会再出现一半大一半小。
    val pressScale = rememberMeloXSliderPressScale(volumeActive)
    val thicknessFraction = animateFloatAsState(
        targetValue = if (volumeActive) 1f else 0f,
        animationSpec = tween(120),
        label = "scene-volume-thickness",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            // ★ 音量区内的**竖直**拖拽必须在本层吃掉，不能冒泡到页面级「下拉收起」
            //   （2026-10-07 用户报障，完整根因见函数注释）。
            .meloXVolumeAreaBlocksPageCollapse()
            // ★ "手指按在音量区上" = 膨胀判据。只**旁听**（Initial pass、不消费任何事件）
            //   ⇒ Slider 照常拿手势、点击/拖动/无障碍全不受影响。
            //   ⚠ key 用 `controlsEnabled`：转场期控件禁用时不该膨胀，且 key 变化会让本
            //      协程重启 —— `finally` 会把 `pressing` 复位，不会卡住。
            .pointerInput(controlsEnabled) {
                if (!controlsEnabled) return@pointerInput
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                            // 整行都是「按下区」（含两侧喇叭）⇒ 由这一层统一锚定手势起点，
                            // Slider 内部不再重复监听（见下面 `.meloXSliderPressDetector` 的说明）。
                            sliderGesture.reset()
                            pressing = true
                            // 跟踪这根手指直到抬起/取消。
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                            }
                            pressing = false
                        }
                    }
                } finally {
                    // ⚠ `finally` 必须有：组合被取消 / key 变化时协程直接死掉，
                    //   没有它 `pressing` 会永久卡在 true（本项目踩过的布尔卡死坑）。
                    pressing = false
                }
            }
            // ★ 整行一体缩放（滑块 + 左右喇叭）：只改绘制、不动布局与命中测试，
            //   静息 s==1f 直接透传 ⇒ 静止态逐像素不变。
            .meloXSliderPressVisual(pressScale),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 10.dp),
    ) {
        SceneCupertinoGlyph(
            kind = SceneGlyphKind.SpeakerLow,
            useVectorGlyphs = useVectorGlyphs,
            // 喇叭盒尺寸恒定（12dp），不随 compact 放大——横屏 compact=true 时
            // 若放大到 18×24dp 会让音量条两侧按钮显得异常巨大（见本函数顶部注释）。
            modifier = Modifier.size(12.dp),
            color = Color.White.copy(alpha = 0.62f),
        )

        Slider(
            value = shownVolume,
            // ⚠ 过渡期禁用（用户报障「缩小播放器里的音量还能点/拖」）。
            enabled = LocalMeloXPlayerControlsEnabled.current,
            onValueChange = { raw ->
                // 首次按下只锚定、返回 null ⇒ 音量绝不跳到手指位置。
                sliderGesture.onAbsoluteValue(raw, shownVolume)?.let { v ->
                    // beginVolumeDrag：拖动期间抑制系统音量回灌（广播 + 轮询），
                    // 否则系统回读的**跳格**值会与手指**连续**位置打架 ⇒ 抽搐。
                    state.beginVolumeDrag()
                    dragging = true
                    dragVolume = v.coerceIn(0f, 1f)
                    state.changeVolume(dragVolume)
                }
            },
            onValueChangeFinished = {
                val end = sliderGesture.finish()
                val tap = end.tapValue
                when {
                    // 拖动结束：解除抑制，让轮询/广播重新接管（对齐到系统真实档位）。
                    end.dragged -> {
                        dragging = false
                        state.endVolumeDrag()
                        // 松手瞬间取一次权威值，让滑块精确落在真实系统档位上（不靠估算）。
                        // ⚠ 走 Dispatchers.Default 异步：这里是同步 binder（getStreamVolume），
                        //   跑在主线程会与拖动末帧抢时间 ⇒ 掉帧闪一下。
                        scope.launch(Dispatchers.Default) { state.syncSystemVolume() }
                    }
                    // ★ 快速点一下：直接跳到该音量（与「按下不跳、拖动相对」共存）。
                    //   `changeVolume` 内部自己处理档位量化与「只在跨格时下发」，
                    //   显示侧由下面那条跟随弹簧滑过去，不会瞬移。
                    tap != null -> state.changeVolume(tap.coerceIn(0f, 1f))
                    // 只按住又没动（超过点按窗口）：什么都不做，begin/end 严格成对。
                }
            },
            modifier = Modifier
                .weight(1f)
                .height(32.dp)
                // ⚠ 只旁听、不缩放：缩放已由外层 Row 统一负责，这里再缩放会叠成 1.21 倍。
                .meloXSliderPressDetector(sliderGesture, enabled = controlsEnabled),
            thumb = { Spacer(Modifier.size(0.dp)) },
            track = {
                // ⚠ 绘制节点必须比"最粗的条"**大出 STRETCH_EXTRA_H 的一圈**（上下各留一份），
                //   否则 `barH = baseH + 2·STRETCH_EXTRA_H·s` 会超出本节点边界 ⇒ 被父层裁掉
                //   ⇒ 又变成"拉伸量算对了但看不见"（v76 实测：条高恒定、Δ0）。
                // ★ 2026-10-19：高度改成**常量**（按最粗档取），不再跟着 `dragging` 动画
                //   —— 粗细改由绘制层读 [thicknessFraction] 现算（理由见上面那两条根因）。
                //   节点固定 18dp、条恒居中 ⇒ 变粗不会带动其它元素位移。
                Box(
                    modifier = Modifier
                        // ⚠⚠⚠ 这里**绝对不能**加 `padding(horizontal = STRETCH_EXTRA_W)`。
                        //   2026-10-07 连续两次踩坑：
                        //   ① 加了 padding（为了给拉伸留富余）→ 常态条被硬缩窄 2·13 = 26dp，
                        //      用户报障「AM 的音量条有这么短吗」；
                        //   ② 只在绘制侧把那份 13dp 补回来、padding 留着 → 整条**右移 13dp**，
                        //      用户报障「音量条偏右」。
                        //   正确解：**节点保持 Slider 全宽**（不 padding），富余靠"画到节点外"
                        //   实现 —— 纵向富余必须留（画高会被裁），横向不需要：Canvas / Slider
                        //   都不裁剪超出自身边界的绘制（拉伸一直是这样工作的，见下）。
                        //   常态 `s=0` ⇒ 条 = [0, 节点全宽] = Slider 全宽，与 AM 一致。
                        .fillMaxWidth()
                        .height(MeloXMediaBarThicknessActive + STRETCH_EXTRA_H.dp * 2f),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // ⚠ 在**绘制 lambda 里**读动画 State（不是组合期）：
                        //   `track` 插槽会被 Slider 缓存，组合期读到的粗细会冻住
                        //   ⇒ 动画跑到 8dp、画面还停在 6dp（用户报的"拖动不膨胀"）。
                        val normalPx = MeloXMediaBarThickness.toPx()
                        val activePx = MeloXMediaBarThicknessActive.toPx()
                        val baseH = normalPx + (activePx - normalPx) * thicknessFraction.value
                        drawVolumeTrack(
                            position = volumeStretch.position,
                            direction = volumeStretch.direction,
                            fillFraction = shownVolume,
                            baseH = baseH,
                            extraH = STRETCH_EXTRA_H.dp,
                            extraW = STRETCH_EXTRA_W.dp,
                        )
                    }
                }
            },
        )

        SceneCupertinoGlyph(
            kind = SceneGlyphKind.SpeakerHigh,
            useVectorGlyphs = useVectorGlyphs,
            // 喇叭盒尺寸恒定（15dp），不随 compact 放大——与左侧 SpeakerLow 同口径。
            modifier = Modifier.size(15.dp),
            color = Color.White.copy(alpha = 0.62f),
        )
    }
}

/**
 * 画音量条本体（轨道底色 + 已填充段），**在绘制阶段**按 [position] 现算"过冲拉伸"的变形。
 *
 * ★ 为什么必须放在绘制阶段（而不是 `Slider` 的 `track` 组合插槽里）：
 *   Material3 `Slider` 会把 `track` 插槽产出的 lambda **缓存**；写在插槽里的量只在
 *   **组合期**求值一次，绘制时用的是那次的结果。`position` 是每帧变化的 state，
 *   在组合期读它 ⇒ 拿到的是**首帧的 0** ⇒ 拉伸永远不发生（v74 实测：条高恒定 28px、
 *   max 处连按 11 次宽度 Δ0）。放进 `Canvas` 的绘制 lambda 后每帧重跑、每帧拿最新值，
 *   且只失效绘制层、不触发重组。
 *
 * ★ 圆角为什么自己算：半径直接取 `高/2`（胶囊形），**与任何缩放无关** ⇒ 永远真圆。
 *   走 `clip(CircleShape)` + 非均匀 `scaleX` 会被拉成椭圆（用户实测"圆角不对劲"），
 *   而 `CornerSize.toPx` 只返回单一半径、无法表达 X≠Y 的圆角，没有补偿 API。
 *
 * @param position 拉伸位移（0=常态，±1=拉满），由橡皮筋公式 damped 得到。
 * @param direction ≥0 顶上限（向右长出去）、<0 顶下限（向左长出去）。
 * @param fillFraction 已填充比例（0..1，单通道显示值）。
 * @param baseH 常态条高（px）。**由调用点在绘制 lambda 内现算**（含拖动膨胀 6→8dp 的插值），
 *   不能再从 `size.height` 反推 —— 布局尺寸会被 `Slider` 的插槽缓存冻住。
 * @param extraH 拉满时的**额外高度**（dp）。
 * @param extraW 拉满时单侧的**额外宽度**（dp）。
 */
private fun DrawScope.drawVolumeTrack(
    position: Float,
    direction: Int,
    fillFraction: Float,
    baseH: Float,
    extraH: Dp,
    extraW: Dp,
) {
    val s = abs(position)
    // 常态高度由**调用点在绘制 lambda 里**算好传进来（含拖动膨胀的 6→8dp 插值）。
    //   ⚠ 不要改回 `size.height - 2·extraH`：那样粗细只能跟着**布局**走，
    //     而 `Slider` 的 `track` 插槽产出会被缓存 ⇒ 拖动时粗细永远停在首帧的 6dp。
    val barBaseH = baseH.coerceAtLeast(1f)
    val extraHPx = extraH.toPx() * s
    val extraWPx = extraW.toPx() * s
    // 变粗：以**中心**为轴上下对称增厚（不改变行的中心线，避免与喇叭图标错位）。
    val barH = barBaseH + extraHPx
    val top = (size.height - barH) / 2f
    val radius = CornerRadius(barH / 2f, barH / 2f)
    // 变长：整条（含底色）单侧外鼓；顶上限向右、顶下限向左。
    //   ⚠⚠⚠ 2026-10-07 连续两次踩坑，务必读注释再改：
    //   ① 调用点**不能**加 `padding(horizontal = STRETCH_EXTRA_W)` 来"留富余"——
    //      常态下那条 padding 生效 ⇒ 条被缩窄 26dp（「AM 的音量条有这么短吗」）。
    //   ② 也**不能**在绘制侧把 padding 补回来（`left = slackW`）——
    //      节点已经窄了 26dp，再右移 13dp 只会让整条偏右（「音量条偏右」）。
    //   ⇒ 正解：节点宽 = Slider 全宽（不padding）；拉伸时单侧外鼓到**节点之外**，
    //      Canvas 与 Slider 都不裁剪越界绘制（纵向同理：上面那圈 extraH 只是布局富余）。
    val left = if (direction >= 0) 0f else -extraWPx
    val totalW = size.width + extraWPx
    // ① 轨道底色（整条拉伸后的胶囊）
    drawRoundRect(
        color = Color.White.copy(alpha = 0.20f),
        topLeft = Offset(left, top),
        size = Size(totalW, barH),
        cornerRadius = radius,
    )
    // ② 已填充段：宽度按同一比例缩放（拉伸时填充也一起变长），左端与底色同侧对齐。
    // 🔴🔴 2026-11-12（定稿，用户原话）：
    //   「按理说，填充段右边在未碰终点前，右边都是直角，左边跟容器一样」——
    //   正确形态 = **左端永远与轨道容器同形的半圆头（半径 = barH/2，与容器左端半圆
    //   同心同径）**；**右端在未满格前是直角平切**；仅当填充推进进轨道尾端的圆弧区
    //   （接近满格）右端才平滑长成圆角（否则满格直角把轨道尾弧「切」掉，第一轮反馈）。
    //
    //   💡 问题根因（第三轮实测定位）：左端圆角半径**不能随 fillW 缩小**。先前
    //   `rl = min(barH/2, fillW/2)` 在低音量（fillW < barH）时把圆角压到 fillW/2，
    //   白色段变成「宽 ≈ fillW、高 = barH」的**细竖条**，从轨道左端半圆弧里突出来、
    //   突破容器边界 —— 这正是用户看到的「立起来了」。容器左端的半圆（圆心
    //   left+barH/2、半径 barH/2）是**固定几何**，填充段左端必须复刻它，而不是
    //   按自己的宽度重算一个更小的圆角。
    //
    //   ⇒ 两个形态，衔接无跳变（fillW == barH 时几何连续）：
    //   ① fillW < barH（窄于一个条高）：手工 path 画「左端半圆（半径 barH/2）+
    //      右端平切」，半圆超出右边界的那部分用 [clipRect] 裁到 fillW —— 可见形状 =
    //      「容器左端圆弧内侧被涂白」，永远贴容器、永不立起；
    //   ② fillW ≥ barH：左端圆头半径固定 barH/2（addRoundRect 不 clamp，因半宽
    //      ≥ barH/2），右端平切，尾段右端 0→barH/2 平滑过渡。
    //   ⚠⚠⚠ ② 仍必须走「一个子路径」实现（勿退回两段拼法）：那两种拼法会在
    //   `[left+r, left+2r]` 互压出白斑 / 接缝裂成圆点+矩形条（2026-10-07 两轮踩坑）。
    val frac = fillFraction.coerceIn(0f, 1f)
    val fillW = (totalW * frac).coerceAtLeast(0f)
    if (fillW > 0f) {
        val white = Color.White.copy(alpha = 0.82f)
        if (fillW < barH) {
            // ① 低音量：左端 = 容器同源半圆（半径 barH/2，圆心 left+barH/2 处），
            //    右端平切；可见宽度 = fillW（半圆越界部分裁掉）。
            val r = barH / 2f
            val path = Path().apply {
                moveTo(left + r, top)
                // 左端半圆：从顶部切点顺时针过左端到顶部切点（圆心 left+r, cy）。
                arcTo(
                    Rect(left, top, left + barH, top + barH),
                    startAngleDegrees = 270f, sweepAngleDegrees = -180f, forceMoveTo = false,
                )
                lineTo(left + fillW, top + barH)
                lineTo(left + fillW, top)
                close()
            }
            clipRect(left, top, left + fillW, top + barH) {
                drawPath(path, white)
            }
        } else {
            // ② 主路径：左端圆头半径固定 = barH/2（fillW ≥ barH ⇒ 半宽 ≥ barH/2，
            //    addRoundRect 不会把半径压小）。
            val rl = barH / 2f
            // 右端：仅当已推进进轨道尾端圆弧区（剩余 < 一个圆角半径）时圆角，0→barH/2 平滑过渡。
            val tailOverlap = ((fillW - (totalW - barH / 2f)) / (barH / 2f)).coerceIn(0f, 1f)
            val rr = barH / 2f * tailOverlap
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = Rect(left, top, left + fillW, top + barH),
                        topLeft = CornerRadius(rl, rl),
                        topRight = CornerRadius(rr, rr),
                        bottomRight = CornerRadius(rr, rr),
                        bottomLeft = CornerRadius(rl, rl),
                    ),
                )
            }
            drawPath(path, white)
        }
    }
}

/**
 * ★★ 2026-10-07 用户报障：「播放页音量调节的**上下**区域会触发下滑收起播放页」。
 *
 * 根因是**这次手势没人接**：
 *   ① 音量条本身是**水平** `Slider`（`draggable(orientation = Horizontal)`），对竖直位移
 *      一概不消费；而 Row 高 42dp、Slider 只有 32dp ⇒ 条体**正上方 / 正下方各 5dp**
 *      纯属空白，连 Slider 的命中区都进不去。
 *   ② 整页「下拉收起」的 `draggable(orientation = Vertical)` 挂在**高得多的祖先**上
 *      （`MeloXIOSNowPlayingSharedHost` 的全屏 Box —— 该处注释写的是「竖屏保留整屏下拉收起」）。
 *   ⇒ 手指在这片区域**竖着**划时，位移无人消费，一路冒泡到那个祖先，播放页被收起。
 *
 * 修法：在音量控件这一层就把**竖直**拖拽吃掉，让页面级手势收不到。
 *   ① **不消费 down** —— Slider 要靠 down 才进入拖拽 / 点按设值，吞了它整条就废了。
 *   ② **只消费「已判定为竖直」之后的位移**；且一旦发现这次手势已被**更深的节点**接管
 *      （`isConsumed`，即水平 Slider 已经吃掉位移）就立刻让位 ⇒ 水平调音量逐像素不变。
 *   ③ 本节点是页面级 `draggable` 的**后代**，而 `Main` pass 的派发顺序是**叶 → 根**
 *      （见 `MeloXIOSNowPlayingSharedHost` 里对 `Initial` / `Main` 方向的论述）⇒ 这里先
 *      消费，上层那台 `draggable` 的 slop 判定随即作废，下拉收起根本不会启动。
 *
 * ⚠ 判据用「竖向位移 > touchSlop **且** 竖向 > 横向」，与系统 Slider 的取向锁定同义：
 *   用户想横划调音量时横向占优 ⇒ 本函数永不介入。
 * ⚠ 这不是「干掉下拉手势」——它只覆盖音量控件这一条 42dp 的区域；页面其余部分
 *   （封面 / 空白）照旧下拉即收起。
 */
private fun Modifier.meloXVolumeAreaBlocksPageCollapse(): Modifier = this.pointerInput(Unit) {
    // ⚠ touchSlop 在 PointerInputScope 上取（`AwaitPointerEventScope` 未必暴露它）。
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var engaged = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            // 更深的子节点（水平 Slider）已经接管这次手势 ⇒ 让位，一个位移都不消费。
            if (change.isConsumed) return@awaitEachGesture
            if (!engaged) {
                val dy = change.position.y - down.position.y
                val dx = change.position.x - down.position.x
                if (abs(dy) > slop && abs(dy) > abs(dx)) engaged = true
            }
            if (engaged) change.consume()
            if (!change.pressed) break
        }
    }
}

/**
 * 横屏底栏三键（[ScenePageSelector] 的 `compact` 形态）的左右留白。
 *
 * ★ 这一份同时是**横屏右列其它部件的左缘基准**（2026-09-30 用户要求）：除三键外的部件
 *   （曲名栏 / 歌词 / 队列）左缘一律与三键里**最左那颗按钮的左缘**齐平 —— 也就是选中态
 *   那圈圆形底板的左缘。派生差值见 `MeloXIOSNowPlayingScene` 的
 *   `MeloXLandscapeLyricsStartInset`。调用点不要再写死 18.dp。
 */
internal val MeloXCompactPageSelectorHPadding = 18.dp

@Composable
internal fun ScenePageSelector(
    state: MeloXPlaybackUiState,
    page: MeloXNowPlayingPage,
    onPageSelected: (MeloXNowPlayingPage) -> Unit,
    compact: Boolean = false,
    // ★ 默认跟随 compact：横屏底栏（compact=true）直接调用本函数时也能自动拿到矢量字形，
    //   不必每个 call site 都显式传 true；显式传参仍优先。竖屏 / Classic 走 false（原 SF 字形）。
    useVectorGlyphs: Boolean = compact,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val rowHeight = if (compact) 42.dp else 50.dp
    val hPadding = if (compact) MeloXCompactPageSelectorHPadding else 32.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(rowHeight)
            .padding(horizontal = hPadding)
            // ★ 2026-12-05（用户「底部三键（歌词页那三个）上移一点点，其他不动」）：
            //   只移动页面选择器三键（歌词 / 播放设备 / 队列），不占布局空间 ⇒ 进度条/
            //   音量条/播放三键全部不动。用 offset（视觉偏移）而非调行高 —— 后者在
            //   Column Top 排列下会把控件块一起推走，违背「其他不动」。
            //   ⚠ 只作用于竖屏（非 compact）：横屏（compact）未要求，逐像素不变。
            .offset(y = if (compact) 0.dp else (-4).dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScenePageButton(
            kind = SceneGlyphKind.Lyrics,
            selected = page == MeloXNowPlayingPage.Lyrics,
            enabled = true,
            compact = compact,
            useVectorGlyphs = useVectorGlyphs,
            onClick = { onPageSelected(MeloXNowPlayingPage.Lyrics) },
        )

        // ★ 2026-12-05（用户要求「连接耳机生效」+「图标底部还有耳机名」）：
        //   state.headphoneName != null 时中间按钮换成 AirPods 图标 + 底部耳机名。
        //   竖屏 + 横屏底栏都生效（用户追加「横屏也生效」）；
        //   Classic（无 AirPods 矢量）保持原 AirPlay 图标，逐像素不变。
        val headphoneLabel = if (!useVectorGlyphs) null else state.headphoneName
        ScenePageButton(
            kind = if (headphoneLabel != null) SceneGlyphKind.AirPods else SceneGlyphKind.AirPlay,
            selected = state.showOutputPicker,
            enabled = true,
            compact = compact,
            useVectorGlyphs = useVectorGlyphs,
            label = headphoneLabel,
            onClick = { state.showOutputPicker = true },
        )

        Box {
            ScenePageButton(
                kind = SceneGlyphKind.Queue,
                selected = page == MeloXNowPlayingPage.Queue,
                enabled = true,
                compact = compact,
                useVectorGlyphs = useVectorGlyphs,
                onClick = { onPageSelected(MeloXNowPlayingPage.Queue) },
            )

            // ★ 右上角徽标：本体图标 + 当前「歌单播放形式」（2026-09-30 用户要求）——
            //   随机=shuffle 箭头、单曲循环=循环箭头内叠「1」、列表循环=裸循环箭头、
            //   无尽播放=双环 ∞、心动模式=实心心形（2026-10-18 用户要求补上：此前这两个
            //   模式不出徽标，开启后播放页无任何标识）。
            //   深色圆底 + 亮色图形（对比截图）。仍只在「不在列表页且有非默认模式」时出现。
            //   多模式同开时只画一个，优先级：随机 > 心动 > 无尽播放 > 循环
            //   （心动档位下 autoplay 保持开启，心动语义更强画 ♥；无尽=队列永不完结，
            //   对循环语义是覆盖，故排在循环前）。
            if (
                page != MeloXNowPlayingPage.Queue &&
                (
                    state.shuffleEnabled ||
                        state.repeatMode != 0 ||
                        state.autoplayEnabled ||
                        state.heartModeEnabled
                    )
            ) {
                // 基座直径较原值缩 5%（20→19dp / 18→17.1dp），2026-10-17 用户要求**再**收
                // 5%（×0.95 ⇒ 0.9025），并整体朝右上挪 1.5dp，让徽标与列表按钮本体的
                // 图标/触控气泡脱开、不再相贴（2026-10-15 用户要求）。
                val badgeSize = (if (compact) 18.dp else 20.dp) * SCENE_BADGE_SCALE
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 1.5.dp, y = (-1.5).dp)
                        .size(badgeSize)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center,
                ) {
                    ScenePlaybackModeBadge(
                        shuffle = state.shuffleEnabled,
                        heart = state.heartModeEnabled,
                        autoplay = state.autoplayEnabled,
                        repeatMode = state.repeatMode,
                        size = badgeSize * 0.72f,
                        modifier = Modifier,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }
        }
    }
}


/**
 * 队列按钮右上角「歌单播放形式」徽标的直径缩放。
 *
 * 基准直径：竖屏 20.dp / 横屏 18.dp —— 横屏**列表图标更小**（22 → 18.dp），基准本身就
 * 按这个比例收了一档（0.9），所以横屏不要再另外写死数值，跟着基准走即可。
 *
 * ★ 2026-10-17 用户要求**再**收 5%：线上（0.6.5）已经是 ×0.95 ⇒ 本次再 ×0.95
 *   = **0.9025** ⇒ 竖屏 18.05.dp、横屏 16.25.dp。
 */
private const val SCENE_BADGE_SCALE = 0.9025f

/**
 * 当前歌单播放形式的徽标图形：随机 = 交叉箭头；心动模式 = 心形轮廓 + ECG 线；
 * 无尽播放 = 双环 ∞；循环 = 带箭头的开环；单曲循环 = 同一环 + 右上角的「1」。
 *
 * 随机/无尽/循环字形统一在 [com.lladlam.melox.ui.glass.MeloXPlaybackModeGlyph]（1:1 复刻
 * SF Symbols 真实轮廓，实现见 `ui/glass/MeloXSymbol.kt`）—— 与队列面板顶部模式开关
 * 里的「列表循环 / 单曲循环」图标共用同一份几何（用户 2026-10-15 要求两处「同款」）。
 *
 * ★ 心动模式例外：直接复用 [com.lladlam.melox.ui.glass.HeartPulseVectorIcon] ——
 *   与队列面板无尽播放按钮的 ♥ 档图标**逐像素同源**（心形轮廓 + 贯穿 ECG 线），
 *   2026-10-18 用户明确要求「徽标跟页面四个按钮里的心动模式一样」。
 *
 * 五者只画一个，优先级 [shuffle] > [heart] > [autoplay] > [repeatMode]：
 * 心动档位下 autoplay 保持开启（续播是心动的底层行为），心动语义更强画 ♥；
 * 无尽播放意味着队列永不完结，对循环语义是覆盖，所以排在循环前
 * （2026-10-18 用户要求补无尽/心动徽标）。
 */
@Composable
private fun ScenePlaybackModeBadge(
    shuffle: Boolean,
    heart: Boolean,
    autoplay: Boolean,
    repeatMode: Int,
    size: Dp,
    modifier: Modifier,
    color: Color,
) {
    // 心动模式走队列按钮同款手绘（心形 + ECG 线），其余走 SF ink path 字形。
    if (heart) {
        HeartPulseVectorIcon(
            modifier = modifier.size(size),
            color = color,
            contentDescription = null,
        )
        return
    }
    val symbol = when {
        shuffle -> MeloXSymbol.Shuffle
        autoplay -> MeloXSymbol.Infinity
        repeatMode == 1 -> MeloXSymbol.RepeatOne
        else -> MeloXSymbol.Repeat
    }
    MeloXPlaybackModeGlyph(
        symbol = symbol,
        size = size,
        modifier = modifier.meloXIconDrawingScale(),
        color = color,
    )
}

@Composable
private fun ScenePageButton(
    kind: SceneGlyphKind,
    selected: Boolean,
    enabled: Boolean,
    compact: Boolean = false,
    useVectorGlyphs: Boolean = false,
    // ★ 2026-12-05（用户要求「图标底部还有耳机名」）：非空时按钮改 Column ——
    //   图标略缩 + 底部一行 8sp 耳机名。null 时保持原「居中单图标」布局逐像素不变。
    label: String? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = 650f,
        ),
        label = "scene-page-button-press-${kind.name}",
    )
    val selectionScale by animateFloatAsState(
        targetValue = if (selected) 1.04f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "scene-page-button-selected-${kind.name}",
    )
    val buttonSize = if (compact) 40.dp else 48.dp
    val glyphSize = if (compact) 18.dp else 22.dp
    // ★ 圆盘比按钮本体小一圈（2026-10-01 用户反馈「圆太大」）。按钮本体仍是热区，
    //   只有可见的玻璃圆盘收小；图标按 buttonSize 居中，与圆盘同心。
    val discSize = buttonSize * 0.8f

    Box(
        modifier = Modifier
            .size(buttonSize)
            .graphicsLayer {
                val s = pressScale * selectionScale
                scaleX = s
                scaleY = s
            }
            // ★ 2026-12-05（用户反馈「字被切了」）：带耳机名的按钮不能套 CircleShape 裁剪 ——
            //   文字画在按钮底部，圆形边缘会把它裁成弧形/限制宽度。无 label 的按钮保持
            //   原圆形裁剪，逐像素不变（图标 22dp 居中、不接触边缘，去掉裁剪也不会有视觉差）。
            .then(if (label == null) Modifier.clip(CircleShape) else Modifier)
            .semantics {
                contentDescription = when (kind) {
                    SceneGlyphKind.Lyrics -> "歌词"
                    SceneGlyphKind.AirPlay -> "播放设备"
                    SceneGlyphKind.AirPods -> "播放设备"
                    SceneGlyphKind.Queue -> "接下来播放"
                    else -> kind.name
                }
            }
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // ★★ 选中态「白色高斯模糊圆盘 + 镂空图标」（2026-10-04 用户要求，2026-10-05 扩到 Queue）：
        //   圆盘 = 白色高斯模糊玻璃（kyant0 vibrancy + blur），深浅主题统一白色盘。
        //   歌词按钮选中态：用 SF 字形轮廓（quote.bubble，U+10032E）在白色纱上挖洞
        //   （ClipOp.Difference），洞形状 = 原歌词图标，透出其下模糊背景 ⇒ 真镂空、
        //   且图标形状与原字形逐像素一致（用户要求「图标跟原来一样」）。
        //   队列（歌单列表，最右按钮）选中态：用与矢量 Queue 字形完全一致的几何挖洞，
        //   同样真镂空（2026-10-05 用户要求「最右按钮也镂空」）。
        //   其余按钮（AirPlay 等不可选中）选中态：白盘 + 深色反色图标（保证在白盘上可见）。
        val context = LocalContext.current
        val density = LocalDensity.current
        val lyricsHolePath = remember(context, density, glyphSize, discSize) {
            // 2026-10-14 卡顿修复：改走进程级缓存（MeloSfTypefaceCache），
            // 播放页展开首帧不再重复同步加载 sf_pro_subset。
            val tf = MeloSfTypefaceCache.obtain(context, android.graphics.Typeface.NORMAL)
            if (tf == null) {
                null
            } else {
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = tf
                    textSize = with(density) { glyphSize.toPx() }
                    textAlign = android.graphics.Paint.Align.LEFT
                    // ⚠ 同 rememberSfChevronSpec：ss16 在完整 sf_pro_vf 上是
                    //   「+1 放大变体」（×1.28），会让镂空图标的墨迹与
                    //   SceneCupertinoGlyph 的 24.sp 矢量几何对不上。
                }
                val g = String(Character.toChars(0x10032E))
                val b = android.graphics.Rect()
                p.getTextBounds(g, 0, g.length, b)
                val discPx = with(density) { discSize.toPx() }
                val cx = discPx / 2f - (b.left + b.right) / 2f
                val base = discPx / 2f - (b.top + b.bottom) / 2f
                val ap = android.graphics.Path()
                p.getTextPath(g, 0, g.length, cx, base, ap)
                ap.asComposePath()
            }
        }
        // 队列（歌单列表，最右按钮）选中态「镂空图标」：用与 [SceneCupertinoGlyph]
        // 中 Queue 矢量字形**完全相同**的归一化几何（圆点 + 粗圆头横线，list.bullet
        // 样式）在白色纱上挖洞，透出模糊背景 ⇒ 与歌词按钮一致的「真镂空」
        // （2026-10-05 用户要求）。holePath 须位于圆盘坐标系（0..discPx）、与字形
        // 同心，否则镂空位置会与未选中时的实色字形错位。
        val queueHolePath = remember(density, glyphSize, discSize) {
            val glyphPx = with(density) { glyphSize.toPx() }
            val discPx = with(density) { discSize.toPx() }
            val off = (discPx - glyphPx) / 2f
            val lineStroke = 0.11f * glyphPx
            val dotR = lineStroke * 0.62f
            val halfStroke = lineStroke / 2f
            val barX1 = off + 0.30f * glyphPx
            val barX2 = off + 0.92f * glyphPx
            val p = Path()
            listOf(0.22f, 0.50f, 0.78f).forEach { yn ->
                val cy = off + yn * glyphPx
                p.addOval(
                    Rect(
                        left = off + 0.10f * glyphPx - dotR,
                        top = cy - dotR,
                        right = off + 0.10f * glyphPx + dotR,
                        bottom = cy + dotR,
                    ),
                )
                p.addRect(Rect(left = barX1, top = cy - halfStroke, right = barX2, bottom = cy + halfStroke))
                p.addOval(Rect(left = barX1 - halfStroke, top = cy - halfStroke, right = barX1 + halfStroke, bottom = cy + halfStroke))
                p.addOval(Rect(left = barX2 - halfStroke, top = cy - halfStroke, right = barX2 + halfStroke, bottom = cy + halfStroke))
            }
            p
        }
        if (selected) {
            Box(
                Modifier
                    .size(discSize)
                    .meloXScenePageDisc(
                        surfaceColor = Color.White.copy(alpha = 0.85f),
                        holePath = when (kind) {
                            SceneGlyphKind.Lyrics -> lyricsHolePath
                            SceneGlyphKind.Queue -> queueHolePath
                            else -> null
                        },
                    )
                    // 上游边框原值白 alpha 0.22 叠在 0.85 半透明白盘上几乎看不出（≈不可见）；
                    // 提亮到 0.9 才能在白盘外缘看到一圈白描边（宽度仍取上游 0.6dp）。
                    .border(0.6.dp, Color.White.copy(alpha = 0.9f), CircleShape),
            )
        }
        val glyphColor = when {
            !enabled -> Color.White.copy(alpha = 0.26f)
            selected -> Color.Black.copy(alpha = 0.82f) // 白盘上深色图标
            else -> Color.White.copy(alpha = 0.72f)
        }
        if (!(selected && (kind == SceneGlyphKind.Lyrics || kind == SceneGlyphKind.Queue))) {
            // ★ 2026-12-05（用户要求）：
            //   ①「图标大小和位置跟左右对齐，文字单独往下一行」—— 图标固定居中的 glyphSize 盒
            //     （与左右按钮完全同尺寸同位置）；耳机名 align(BottomCenter) 贴在按钮内底部，
            //     **不参与图标定位**（上一版用 Column 把图标+文字整体居中，导致图标中心偏移）。
            //   ②「外放和耳机图标切换之间要有过渡动画，不是跳变」—— kind/label 一起作为
            //     targetState，切换时淡入淡出 + 轻微缩放；content 统一包进 buttonSize 盒
            //     ⇒ AnimatedContent 尺寸恒定、无测量抖动。
            AnimatedContent(
                targetState = kind to label,
                transitionSpec = {
                    (
                        fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            scaleIn(
                                initialScale = 0.86f,
                                animationSpec = tween(240, easing = FastOutSlowInEasing),
                            )
                        ).togetherWith(fadeOut(tween(140)))
                },
                contentAlignment = Alignment.Center,
                label = "scene-page-glyph-transition",
            ) { (targetKind, targetLabel) ->
                Box(
                    modifier = Modifier.size(buttonSize),
                    contentAlignment = Alignment.Center,
                ) {
                    SceneCupertinoGlyph(
                        kind = targetKind,
                        useVectorGlyphs = useVectorGlyphs,
                        compact = compact,
                        modifier = Modifier.size(glyphSize),
                        color = glyphColor,
                    )
                    // 选中态（含耳机 AirPods+耳机名）：点击打开输出选择器后隐藏耳机名，
                    // 只留白盘 + 图标，避免文字与选中态圆盘重叠。
                    if (targetLabel != null && !selected) {
                        Text(
                            text = targetLabel,
                            color = glyphColor.copy(alpha = 0.86f),
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            // 宽度上限 112dp：中间按钮两侧空隙远大于此（SpaceBetween 间距
                            // >100dp），文字溢出 buttonSize 盒不会与两侧按钮重叠；超长才省略。
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                // ★ 2026-12-06（用户「耳机名都独立成行了，宽度应该不限」）：
                                //   去掉原来的 112dp 上限 —— `wrapContentWidth(unbounded = true)`
                                //   让 Text 突破 Box(buttonSize) 的父级约束、按内容自然宽度单行
                                //   排布，可向按钮两侧自由溢出（中间按钮两侧空隙 >100dp 足够）。
                                //   maxLines=1 + ellipsis 只作极端兜底（真正超出屏幕时）。
                                .wrapContentWidth(unbounded = true),
                        )
                    }
                }
            }
        }
    }
}

internal enum class SceneGlyphKind {
    Backward,
    Forward,
    Play,
    Pause,
    SpeakerLow,
    SpeakerHigh,
    Lyrics,
    AirPlay,
    /**
     * 已连接耳机时替换中间按钮的 AirPlay 图标（2026-12-05 用户要求）。
     *
     * 矢量来自用户截图的**像素取证**：marching-squares 提轮廓 → DP 简化(ε=0.8)
     * → Catmull-Rom 贝塞尔，重绘 mask 对原图 IoU **0.984**、边界平均偏差 **0.23px**
     * （亚像素；ε 再减小无提升，瓶颈是原图 JPEG 抗锯齿噪声）。几何见 [MeloXAirPodsShapes]。
     */
    AirPods,
    Queue,
    Waveform,
}

/** 改用内置矢量重绘的字形集合（其余仍走 SF 字体字形）。 */
private val VECTOR_GLYPHS = setOf(
    SceneGlyphKind.SpeakerLow,
    SceneGlyphKind.SpeakerHigh,
    SceneGlyphKind.AirPlay,
    SceneGlyphKind.AirPods,
    SceneGlyphKind.Queue,
)

// ─────────────────────────────────────────────────────────────────────────────
// AirPods 图标（2026-12-05 用户第二版截图 IMG_20261205_222615，要求「按照这个重绘」）
//
// 像素取证流程（可复现）：
//   1. 截图二值化（灰度阈值 128）→ 白色图标 bbox 1065×798 px
//   2. marching-squares 提轮廓 → **6 个外轮廓 + 4 个孔洞**
//      （第二版柄与头部之间有真实缝隙、是独立连通域，与第一版「大头+柄连体」不同）：
//        左耳头 + 传感器孔、右耳头 + 传感器孔、
//        左耳塞圆 + 斜孔、右耳塞圆 + 斜孔、
//        左柄、右柄（独立）
//   3. Douglas-Peucker（ε=0.8px）+ Catmull-Rom → cubic 贝塞尔
//   4. 归一化到 0..1 盒（宽高比 = 1065:798 ≈ 1.3346，见 [MeloXAirPodsInkAspect]）
//
// 精度实测：用本数据重绘 mask 对原图 mask 比对 —— IoU = **0.986**、
//   差异像素 0.63%（边界亚像素级；ε 再减小无提升，瓶颈是原图抗锯齿噪声）。
//   ⚠ 不要再加大 ε / 换成圆+矩形近似：耳塞斜孔、柄顶缺口会被磨平，
//     用户明确拒绝低精度近似。
// ─────────────────────────────────────────────────────────────────────────────

/**
 * 一条闭合轮廓：`[x0,y0,x1,y1,...]`，坐标已归一化到 0..1（x 按 597 宽、y 按 413 高）。
 * [holes] 与外轮廓同盒；Path 以 EvenOdd 填充 ⇒ 孔洞透出底层背景（不是画底色）。
 */
private class MeloXAirPodsShape(
    val outer: FloatArray,
    val holes: List<FloatArray> = emptyList(),
)

private val MeloXAirPodsShapes: List<MeloXAirPodsShape> = listOf(
    // shape 0: outer 64 pts, 1 hole(s)
    MeloXAirPodsShape(
        outer = floatArrayOf(
            0.2817f, 0.0000f, 0.2807f, 0.0006f, 0.2601f, 0.0031f, 0.2366f, 0.0106f, 0.2009f, 0.0282f, 0.1859f, 0.0382f,
            0.1728f, 0.0483f, 0.1437f, 0.0758f, 0.1286f, 0.0934f, 0.1094f, 0.1216f, 0.1333f, 0.1222f, 0.1343f, 0.1234f,
            0.1437f, 0.1234f, 0.1587f, 0.1272f, 0.1803f, 0.1360f, 0.2019f, 0.1485f, 0.2263f, 0.1686f, 0.2460f, 0.1898f,
            0.2671f, 0.2193f, 0.2803f, 0.2431f, 0.2878f, 0.2594f, 0.3000f, 0.2932f, 0.3085f, 0.3296f, 0.3113f, 0.3484f,
            0.3122f, 0.3672f, 0.3131f, 0.3684f, 0.3131f, 0.4173f, 0.3122f, 0.4185f, 0.3103f, 0.4449f, 0.3019f, 0.4837f,
            0.2925f, 0.5088f, 0.2873f, 0.5207f, 0.3033f, 0.5144f, 0.3192f, 0.5056f, 0.3399f, 0.4906f, 0.3418f, 0.4906f,
            0.3559f, 0.4793f, 0.3765f, 0.4605f, 0.3925f, 0.4430f, 0.4164f, 0.4123f, 0.4277f, 0.3947f, 0.4399f, 0.3722f,
            0.4502f, 0.3484f, 0.4587f, 0.3233f, 0.4653f, 0.2970f, 0.4699f, 0.2657f, 0.4699f, 0.2556f, 0.4709f, 0.2544f,
            0.4709f, 0.2093f, 0.4643f, 0.1642f, 0.4559f, 0.1328f, 0.4484f, 0.1128f, 0.4361f, 0.0877f, 0.4277f, 0.0739f,
            0.4141f, 0.0558f, 0.3981f, 0.0395f, 0.3812f, 0.0257f, 0.3793f, 0.0257f, 0.3775f, 0.0232f, 0.3653f, 0.0157f,
            0.3493f, 0.0081f, 0.3296f, 0.0019f, 0.3145f, 0.0006f, 0.3136f, 0.0000f,
        ),
        holes = listOf(
            floatArrayOf(
                0.3610f, 0.1040f, 0.3737f, 0.1034f, 0.3869f, 0.1109f, 0.3958f, 0.1228f, 0.4014f, 0.1378f, 0.4014f, 0.1579f,
                0.3995f, 0.1654f, 0.3948f, 0.1754f, 0.3822f, 0.1898f, 0.3765f, 0.1936f, 0.3709f, 0.1949f, 0.3700f, 0.1961f,
                0.3578f, 0.1961f, 0.3455f, 0.1898f, 0.3357f, 0.1767f, 0.3310f, 0.1616f, 0.3310f, 0.1429f, 0.3376f, 0.1241f,
                0.3493f, 0.1096f,
            ),
        ),
    ),
    // shape 1: outer 58 pts, 1 hole(s)
    MeloXAirPodsShape(
        outer = floatArrayOf(
            0.6864f, 0.0000f, 0.6855f, 0.0006f, 0.6761f, 0.0006f, 0.6751f, 0.0019f, 0.6639f, 0.0031f, 0.6441f, 0.0094f,
            0.6197f, 0.0219f, 0.6075f, 0.0307f, 0.5925f, 0.0445f, 0.5831f, 0.0545f, 0.5667f, 0.0764f, 0.5545f, 0.0977f,
            0.5460f, 0.1165f, 0.5376f, 0.1416f, 0.5310f, 0.1679f, 0.5263f, 0.2005f, 0.5253f, 0.2469f, 0.5263f, 0.2481f,
            0.5272f, 0.2669f, 0.5310f, 0.2907f, 0.5423f, 0.3333f, 0.5573f, 0.3697f, 0.5770f, 0.4035f, 0.6009f, 0.4355f,
            0.6131f, 0.4492f, 0.6366f, 0.4718f, 0.6620f, 0.4919f, 0.6845f, 0.5069f, 0.7127f, 0.5207f, 0.7000f, 0.4887f,
            0.6915f, 0.4549f, 0.6878f, 0.4311f, 0.6878f, 0.4223f, 0.6868f, 0.4210f, 0.6859f, 0.3897f, 0.6868f, 0.3885f,
            0.6878f, 0.3571f, 0.6925f, 0.3246f, 0.7009f, 0.2907f, 0.7122f, 0.2594f, 0.7216f, 0.2394f, 0.7347f, 0.2168f,
            0.7512f, 0.1936f, 0.7765f, 0.1660f, 0.7934f, 0.1523f, 0.8085f, 0.1422f, 0.8329f, 0.1297f, 0.8554f, 0.1234f,
            0.8840f, 0.1216f, 0.8573f, 0.0846f, 0.8451f, 0.0708f, 0.8207f, 0.0483f, 0.7972f, 0.0307f, 0.7718f, 0.0169f,
            0.7418f, 0.0056f, 0.7268f, 0.0019f, 0.7089f, 0.0006f, 0.7080f, 0.0000f,
        ),
        holes = listOf(
            floatArrayOf(
                0.6239f, 0.1040f, 0.6376f, 0.1034f, 0.6488f, 0.1084f, 0.6545f, 0.1134f, 0.6615f, 0.1228f, 0.6671f, 0.1366f,
                0.6681f, 0.1516f, 0.6690f, 0.1529f, 0.6681f, 0.1541f, 0.6681f, 0.1629f, 0.6634f, 0.1767f, 0.6535f, 0.1898f,
                0.6488f, 0.1936f, 0.6422f, 0.1961f, 0.6282f, 0.1961f, 0.6178f, 0.1911f, 0.6122f, 0.1861f, 0.6024f, 0.1729f,
                0.5977f, 0.1592f, 0.5967f, 0.1441f, 0.6005f, 0.1278f, 0.6103f, 0.1122f, 0.6160f, 0.1071f,
            ),
        ),
    ),
    // shape 2: outer 52 pts, 1 hole(s)
    MeloXAirPodsShape(
        outer = floatArrayOf(
            0.8845f, 0.1711f, 0.8836f, 0.1723f, 0.8723f, 0.1723f, 0.8714f, 0.1736f, 0.8601f, 0.1748f, 0.8488f, 0.1786f,
            0.8310f, 0.1873f, 0.8094f, 0.2024f, 0.7944f, 0.2162f, 0.7812f, 0.2312f, 0.7648f, 0.2544f, 0.7470f, 0.2895f,
            0.7347f, 0.3258f, 0.7282f, 0.3597f, 0.7282f, 0.3672f, 0.7263f, 0.3772f, 0.7263f, 0.4198f, 0.7272f, 0.4210f,
            0.7282f, 0.4373f, 0.7366f, 0.4737f, 0.7441f, 0.4937f, 0.7498f, 0.5050f, 0.7700f, 0.5345f, 0.7887f, 0.5520f,
            0.8028f, 0.5608f, 0.8141f, 0.5658f, 0.8263f, 0.5696f, 0.8413f, 0.5708f, 0.8657f, 0.5696f, 0.8911f, 0.5608f,
            0.9042f, 0.5520f, 0.9061f, 0.5520f, 0.9174f, 0.5432f, 0.9399f, 0.5207f, 0.9629f, 0.4862f, 0.9751f, 0.4612f,
            0.9873f, 0.4261f, 0.9892f, 0.4160f, 0.9911f, 0.4123f, 0.9967f, 0.3822f, 0.9967f, 0.3747f, 0.9986f, 0.3647f,
            0.9986f, 0.3484f, 0.9995f, 0.3471f, 0.9977f, 0.3108f, 0.9901f, 0.2744f, 0.9761f, 0.2381f, 0.9714f, 0.2293f,
            0.9568f, 0.2087f, 0.9371f, 0.1898f, 0.9127f, 0.1761f, 0.8976f, 0.1723f,
        ),
        holes = listOf(
            floatArrayOf(
                0.9047f, 0.3208f, 0.9099f, 0.3202f, 0.9174f, 0.3239f, 0.9263f, 0.3358f, 0.9291f, 0.3484f, 0.9291f, 0.3609f,
                0.9272f, 0.3709f, 0.9235f, 0.3847f, 0.9160f, 0.4048f, 0.9000f, 0.4336f, 0.8948f, 0.4405f, 0.8854f, 0.4492f,
                0.8798f, 0.4517f, 0.8751f, 0.4517f, 0.8695f, 0.4517f, 0.8610f, 0.4467f, 0.8540f, 0.4373f, 0.8512f, 0.4286f,
                0.8512f, 0.4210f, 0.8502f, 0.4198f, 0.8521f, 0.4035f, 0.8568f, 0.3872f, 0.8634f, 0.3709f, 0.8784f, 0.3434f,
                0.8873f, 0.3315f, 0.8939f, 0.3252f, 0.9005f, 0.3214f,
            ),
        ),
    ),
    // shape 3: outer 49 pts, 1 hole(s)
    MeloXAirPodsShape(
        outer = floatArrayOf(
            0.1014f, 0.1723f, 0.0761f, 0.1811f, 0.0639f, 0.1886f, 0.0516f, 0.1986f, 0.0432f, 0.2074f, 0.0305f, 0.2243f,
            0.0174f, 0.2494f, 0.0061f, 0.2832f, 0.0005f, 0.3208f, -0.0005f, 0.3459f, 0.0005f, 0.3471f, 0.0014f, 0.3734f,
            0.0042f, 0.3935f, 0.0127f, 0.4286f, 0.0211f, 0.4511f, 0.0211f, 0.4536f, 0.0277f, 0.4687f, 0.0474f, 0.5038f,
            0.0610f, 0.5219f, 0.0704f, 0.5320f, 0.0873f, 0.5470f, 0.1070f, 0.5595f, 0.1183f, 0.5645f, 0.1352f, 0.5696f,
            0.1437f, 0.5696f, 0.1446f, 0.5708f, 0.1728f, 0.5696f, 0.1897f, 0.5645f, 0.2000f, 0.5595f, 0.2150f, 0.5495f,
            0.2235f, 0.5420f, 0.2418f, 0.5201f, 0.2559f, 0.4950f, 0.2671f, 0.4637f, 0.2737f, 0.4311f, 0.2756f, 0.3922f,
            0.2747f, 0.3910f, 0.2747f, 0.3747f, 0.2737f, 0.3734f, 0.2718f, 0.3534f, 0.2634f, 0.3183f, 0.2512f, 0.2857f,
            0.2315f, 0.2494f, 0.2160f, 0.2287f, 0.2047f, 0.2162f, 0.1850f, 0.1986f, 0.1699f, 0.1886f, 0.1530f, 0.1798f,
            0.1258f, 0.1723f,
        ),
        holes = listOf(
            floatArrayOf(
                0.0878f, 0.3208f, 0.0977f, 0.3214f, 0.1089f, 0.3302f, 0.1207f, 0.3459f, 0.1272f, 0.3571f, 0.1385f, 0.3810f,
                0.1432f, 0.3947f, 0.1469f, 0.4135f, 0.1469f, 0.4261f, 0.1451f, 0.4336f, 0.1390f, 0.4442f, 0.1352f, 0.4480f,
                0.1277f, 0.4517f, 0.1155f, 0.4505f, 0.1052f, 0.4430f, 0.0887f, 0.4198f, 0.0737f, 0.3847f, 0.0681f, 0.3622f,
                0.0681f, 0.3459f, 0.0709f, 0.3358f, 0.0770f, 0.3264f, 0.0817f, 0.3227f,
            ),
        ),
    ),
    // shape 4: outer 23 pts, 0 hole(s)
    MeloXAirPodsShape(
        outer = floatArrayOf(
            0.3399f, 0.5483f, 0.3296f, 0.5570f, 0.3014f, 0.5758f, 0.2629f, 0.5959f, 0.2601f, 0.5959f, 0.2422f, 0.6046f,
            0.2235f, 0.6109f, 0.2038f, 0.6147f, 0.2028f, 0.6159f, 0.1962f, 0.6159f, 0.1948f, 0.6178f, 0.1948f, 0.9411f,
            0.1995f, 0.9599f, 0.2061f, 0.9737f, 0.2103f, 0.9793f, 0.2207f, 0.9906f, 0.2376f, 0.9994f, 0.2958f, 0.9994f,
            0.3080f, 0.9944f, 0.3221f, 0.9818f, 0.3310f, 0.9687f, 0.3376f, 0.9524f, 0.3404f, 0.9361f,
        ),
    ),
    // shape 5: outer 20 pts, 0 hole(s)
    MeloXAirPodsShape(
        outer = floatArrayOf(
            0.6582f, 0.5495f, 0.6577f, 0.9386f, 0.6606f, 0.9536f, 0.6653f, 0.9662f, 0.6751f, 0.9818f, 0.6873f, 0.9931f,
            0.7014f, 0.9994f, 0.7596f, 0.9994f, 0.7737f, 0.9931f, 0.7883f, 0.9787f, 0.7967f, 0.9649f, 0.8024f, 0.9486f,
            0.8042f, 0.9373f, 0.8042f, 0.6178f, 0.8019f, 0.6159f, 0.7897f, 0.6147f, 0.7718f, 0.6084f, 0.7681f, 0.6084f,
            0.7221f, 0.5896f, 0.6948f, 0.5746f,
        ),
    ),
)

/**
 * AirPods 图标盒宽高比（= 第二版截图墨迹 1065:798 ≈ 1.3346）。
 * 绘制按「**高度撑满** + 水平居中」等比缩放 —— 与左右按钮图标同高对齐（用户要求），
 * 宽度自然溢出 glyphSize 盒（中间按钮两侧空隙远大于溢出量，不会重叠）。
 */
private const val MeloXAirPodsInkAspect = 1065f / 798f

/** 耳塞圆（speaker）在 [MeloXAirPodsShapes] 中的下标：2、3（0/1 = 头、4/5 = 柄）。 */
private val MeloXAirPodsBudShapeIndices = setOf(2, 3)

/**
 * [MeloXAirPodsShapes] → 单条 Path（Catmull-Rom 转 cubic 贝塞尔）。
 * [onlyBud] = true 只构建两个耳塞圆（画时 alpha 更低），false 构建头 + 柄。
 * fillType = EvenOdd ⇒ 孔洞环自动挖空（透背景）。
 */
private fun buildMeloXAirPodsGlyphPath(onlyBud: Boolean): Path {
    val path = Path()
    path.fillType = PathFillType.EvenOdd
    MeloXAirPodsShapes.forEachIndexed { index, shape ->
        if ((index in MeloXAirPodsBudShapeIndices) != onlyBud) return@forEachIndexed
        appendMeloXCatmullRing(path, shape.outer)
        shape.holes.forEach { hole -> appendMeloXCatmullRing(path, hole) }
    }
    return path
}

/** 闭合 Catmull-Rom 点环 → Path 的 moveTo + cubicTo 序列。 */
private fun appendMeloXCatmullRing(path: Path, pts: FloatArray) {
    val n = pts.size / 2
    if (n < 3) return
    fun ix(i: Int): Float = pts[Math.floorMod(i, n) * 2]
    fun iy(i: Int): Float = pts[Math.floorMod(i, n) * 2 + 1]
    path.moveTo(ix(0), iy(0))
    for (i in 0 until n) {
        val p0x = ix(i - 1); val p0y = iy(i - 1)
        val p1x = ix(i); val p1y = iy(i)
        val p2x = ix(i + 1); val p2y = iy(i + 1)
        val p3x = ix(i + 2); val p3y = iy(i + 2)
        path.cubicTo(
            p1x + (p2x - p0x) / 6f, p1y + (p2y - p0y) / 6f,
            p2x - (p3x - p1x) / 6f, p2y - (p3y - p1y) / 6f,
            p2x, p2y,
        )
    }
    path.close()
}

/** 头 + 柄（进程级只构建一次，每帧绘制只做 canvas 变换）。 */
private val MeloXAirPodsBodyPath: Path by lazy(LazyThreadSafetyMode.NONE) {
    buildMeloXAirPodsGlyphPath(onlyBud = false)
}

/**
 * 两个耳塞圆。绘制时 alpha 比头/柄低一档 ⇒「耳塞圈稍微透一点」
 * （2026-12-06 用户要求；0.85 = 比主体透 15%）。
 */
private val MeloXAirPodsBudPath: Path by lazy(LazyThreadSafetyMode.NONE) {
    buildMeloXAirPodsGlyphPath(onlyBud = true)
}

/**
 * 音量图标的**字体真轮廓**墨迹路径（2026-09-30 用户要求按参考截图高精度矢量还原）。
 * 横屏 / 竖屏 iOS 共用，Classic 仍走 SF 字形。
 *
 * 来源：`sf_pro_subset.ttf` 的 `speaker.wave.2.fill`（U+1002A7，glyph `uni1002A7.medium`，
 * upm 2048）用 fontTools 逐轮廓抽取（脚本 `tmp/extract_speaker.py`）——喇叭体与弧1、弧2
 * 直接取字体轮廓；弧3 由弧2 按同族几何外推（关于喇叭竖直中线 y=721 放大 1.32，左缘
 * 与弧2 的间隙取弧1→弧2 的实际间距 104 units）。坐标已归一化：**高度 = 1**、y 向下
 * （屏幕系），原点在各自墨迹 bbox 左上角；绘制时按 Canvas 高度等比缩放、水平居中。
 * 右图标墨迹宽高比 1.5016，左图标（仅喇叭体）0.6752。
 */
private val SpeakerLowInkPath: Path = Path().apply {
    moveTo(0.611f, 1.0f)
    quadraticTo(0.611f, 1.0f, 0.591f, 1.0f)
    quadraticTo(0.574f, 0.991f, 0.556f, 0.983f)
    quadraticTo(0.546f, 0.974f, 0.537f, 0.964f)
    lineTo(0.295f, 0.735f)
    quadraticTo(0.29f, 0.73f, 0.281f, 0.73f)
    lineTo(0.118f, 0.73f)
    quadraticTo(0.118f, 0.73f, 0.061f, 0.73f)
    quadraticTo(0.031f, 0.699f, 0.0f, 0.668f)
    quadraticTo(0.0f, 0.637f, 0.0f, 0.606f)
    lineTo(0.0f, 0.395f)
    quadraticTo(0.0f, 0.395f, 0.0f, 0.334f)
    quadraticTo(0.031f, 0.302f, 0.061f, 0.271f)
    quadraticTo(0.09f, 0.271f, 0.118f, 0.271f)
    lineTo(0.281f, 0.271f)
    quadraticTo(0.29f, 0.271f, 0.295f, 0.266f)
    lineTo(0.537f, 0.039f)
    quadraticTo(0.537f, 0.039f, 0.559f, 0.019f)
    quadraticTo(0.575f, 0.009f, 0.59f, 0.0f)
    quadraticTo(0.6f, 0.0f, 0.61f, 0.0f)
    quadraticTo(0.61f, 0.0f, 0.639f, 0.0f)
    quadraticTo(0.657f, 0.02f, 0.675f, 0.039f)
    quadraticTo(0.675f, 0.053f, 0.675f, 0.067f)
    lineTo(0.675f, 0.937f)
    quadraticTo(0.675f, 0.937f, 0.675f, 0.964f)
    quadraticTo(0.657f, 0.982f, 0.639f, 1.0f)
    quadraticTo(0.625f, 1.0f, 0.611f, 1.0f)
    close()
}

private val SpeakerHighInkPath: Path = Path().apply {
    moveTo(0.579f, 0.975f)
    quadraticTo(0.579f, 0.975f, 0.56f, 0.975f)
    quadraticTo(0.543f, 0.967f, 0.527f, 0.959f)
    quadraticTo(0.518f, 0.95f, 0.508f, 0.941f)
    lineTo(0.28f, 0.724f)
    quadraticTo(0.274f, 0.719f, 0.266f, 0.719f)
    lineTo(0.112f, 0.719f)
    quadraticTo(0.112f, 0.719f, 0.058f, 0.719f)
    quadraticTo(0.029f, 0.69f, 0.0f, 0.66f)
    quadraticTo(0.0f, 0.631f, 0.0f, 0.601f)
    lineTo(0.0f, 0.402f)
    quadraticTo(0.0f, 0.402f, 0.0f, 0.344f)
    quadraticTo(0.029f, 0.314f, 0.058f, 0.284f)
    quadraticTo(0.085f, 0.284f, 0.112f, 0.284f)
    lineTo(0.266f, 0.284f)
    quadraticTo(0.274f, 0.284f, 0.28f, 0.279f)
    lineTo(0.508f, 0.065f)
    quadraticTo(0.508f, 0.065f, 0.529f, 0.045f)
    quadraticTo(0.544f, 0.036f, 0.559f, 0.028f)
    quadraticTo(0.568f, 0.028f, 0.578f, 0.028f)
    quadraticTo(0.578f, 0.028f, 0.605f, 0.028f)
    quadraticTo(0.622f, 0.046f, 0.639f, 0.065f)
    quadraticTo(0.639f, 0.078f, 0.639f, 0.091f)
    lineTo(0.639f, 0.914f)
    quadraticTo(0.639f, 0.914f, 0.639f, 0.94f)
    quadraticTo(0.623f, 0.957f, 0.606f, 0.975f)
    quadraticTo(0.592f, 0.975f, 0.579f, 0.975f)
    moveTo(0.831f, 0.729f)
    quadraticTo(0.831f, 0.729f, 0.815f, 0.718f)
    quadraticTo(0.813f, 0.7f, 0.811f, 0.683f)
    quadraticTo(0.817f, 0.674f, 0.823f, 0.665f)
    quadraticTo(0.823f, 0.665f, 0.846f, 0.633f)
    quadraticTo(0.859f, 0.59f, 0.872f, 0.547f)
    quadraticTo(0.872f, 0.524f, 0.872f, 0.501f)
    quadraticTo(0.872f, 0.501f, 0.872f, 0.454f)
    quadraticTo(0.859f, 0.411f, 0.847f, 0.368f)
    quadraticTo(0.835f, 0.352f, 0.823f, 0.336f)
    quadraticTo(0.823f, 0.336f, 0.81f, 0.319f)
    quadraticTo(0.813f, 0.301f, 0.815f, 0.283f)
    quadraticTo(0.823f, 0.277f, 0.831f, 0.272f)
    quadraticTo(0.831f, 0.272f, 0.845f, 0.262f)
    quadraticTo(0.862f, 0.265f, 0.878f, 0.269f)
    quadraticTo(0.884f, 0.276f, 0.889f, 0.284f)
    quadraticTo(0.889f, 0.284f, 0.92f, 0.325f)
    quadraticTo(0.938f, 0.382f, 0.955f, 0.439f)
    quadraticTo(0.955f, 0.47f, 0.955f, 0.501f)
    quadraticTo(0.955f, 0.501f, 0.955f, 0.562f)
    quadraticTo(0.938f, 0.619f, 0.92f, 0.676f)
    quadraticTo(0.905f, 0.696f, 0.889f, 0.717f)
    quadraticTo(0.889f, 0.717f, 0.878f, 0.732f)
    quadraticTo(0.862f, 0.735f, 0.845f, 0.738f)
    quadraticTo(0.838f, 0.734f, 0.831f, 0.729f)
    moveTo(1.03f, 0.869f)
    quadraticTo(1.03f, 0.869f, 1.016f, 0.859f)
    quadraticTo(1.014f, 0.842f, 1.012f, 0.825f)
    quadraticTo(1.017f, 0.817f, 1.023f, 0.809f)
    quadraticTo(1.023f, 0.809f, 1.066f, 0.746f)
    quadraticTo(1.091f, 0.666f, 1.115f, 0.586f)
    quadraticTo(1.115f, 0.543f, 1.115f, 0.501f)
    quadraticTo(1.115f, 0.501f, 1.115f, 0.415f)
    quadraticTo(1.091f, 0.335f, 1.067f, 0.255f)
    quadraticTo(1.045f, 0.223f, 1.023f, 0.192f)
    quadraticTo(1.023f, 0.192f, 1.011f, 0.176f)
    quadraticTo(1.013f, 0.159f, 1.016f, 0.142f)
    quadraticTo(1.023f, 0.137f, 1.03f, 0.132f)
    quadraticTo(1.03f, 0.132f, 1.045f, 0.121f)
    quadraticTo(1.062f, 0.125f, 1.079f, 0.128f)
    quadraticTo(1.084f, 0.136f, 1.089f, 0.143f)
    quadraticTo(1.089f, 0.143f, 1.141f, 0.213f)
    quadraticTo(1.17f, 0.307f, 1.198f, 0.401f)
    quadraticTo(1.198f, 0.451f, 1.198f, 0.501f)
    quadraticTo(1.198f, 0.501f, 1.198f, 0.6f)
    quadraticTo(1.17f, 0.693f, 1.141f, 0.787f)
    quadraticTo(1.115f, 0.822f, 1.089f, 0.858f)
    quadraticTo(1.089f, 0.858f, 1.079f, 0.873f)
    quadraticTo(1.062f, 0.876f, 1.045f, 0.879f)
    quadraticTo(1.038f, 0.874f, 1.03f, 0.869f)
    moveTo(1.28f, 0.987f)
    quadraticTo(1.28f, 0.987f, 1.261f, 0.974f)
    quadraticTo(1.258f, 0.951f, 1.255f, 0.929f)
    quadraticTo(1.262f, 0.918f, 1.27f, 0.907f)
    quadraticTo(1.27f, 0.907f, 1.327f, 0.824f)
    quadraticTo(1.359f, 0.719f, 1.392f, 0.614f)
    quadraticTo(1.392f, 0.557f, 1.392f, 0.5f)
    quadraticTo(1.392f, 0.5f, 1.392f, 0.387f)
    quadraticTo(1.36f, 0.281f, 1.328f, 0.176f)
    quadraticTo(1.299f, 0.135f, 1.27f, 0.094f)
    quadraticTo(1.27f, 0.094f, 1.254f, 0.072f)
    quadraticTo(1.257f, 0.049f, 1.261f, 0.027f)
    quadraticTo(1.27f, 0.02f, 1.28f, 0.013f)
    quadraticTo(1.28f, 0.013f, 1.3f, 0.0f)
    quadraticTo(1.322f, 0.004f, 1.344f, 0.009f)
    quadraticTo(1.351f, 0.019f, 1.358f, 0.029f)
    quadraticTo(1.358f, 0.029f, 1.426f, 0.121f)
    quadraticTo(1.464f, 0.245f, 1.502f, 0.369f)
    quadraticTo(1.502f, 0.435f, 1.502f, 0.5f)
    quadraticTo(1.502f, 0.5f, 1.502f, 0.631f)
    quadraticTo(1.464f, 0.755f, 1.426f, 0.878f)
    quadraticTo(1.392f, 0.925f, 1.358f, 0.972f)
    quadraticTo(1.358f, 0.972f, 1.344f, 0.992f)
    quadraticTo(1.322f, 0.996f, 1.3f, 1.0f)
    quadraticTo(1.29f, 0.994f, 1.28f, 0.987f)
    close()
}

@Composable
private fun SceneCupertinoGlyph(
    kind: SceneGlyphKind,
    modifier: Modifier,
    color: Color,
    // ★ 高精度矢量重绘（2026-09-30 用户要求参照截图）：喇叭=实心无弧线 / 三条弧线、
    //   AirPlay=三条同心弧（平切端帽）+底部实心三角、列表=圆点+粗圆线。由 [useVectorGlyphs] 控制：
    //   横屏 / 竖屏 iOS 走矢量；Classic 走原 SF 字形 / 原 Canvas，逐像素不变。
    useVectorGlyphs: Boolean = false,
    // ★ compact（横屏底栏）下 SF 字形必须按 box 收尺寸：Lyrics 不在 VECTOR_GLYPHS，
    //   走 MeloXSymbolIcon 时按 iconSize(sp) 画、无视 Modifier.size，默认 22.sp 墨迹
    //   ~23dp 远大于 18dp 圆框 ⇒ 比两侧矢量按钮（AirPlay/Queue）明显大。横屏把 Lyrics
    //   收到 18.sp（墨迹≈18.8dp，与圆框同比例，与竖屏 22sp/22dp 一致），竖屏/Classic 不变。
    compact: Boolean = false,
) {
    if (useVectorGlyphs && kind in VECTOR_GLYPHS) {
        Canvas(modifier = modifier.meloXIconDrawingScale()) {
            val w = size.width
            val h = size.height
            when (kind) {
                SceneGlyphKind.SpeakerLow, SceneGlyphKind.SpeakerHigh -> {
                    // 字体真轮廓（见 [SpeakerLowInkPath] 注释）：按 Canvas 高度等比缩放、
                    // 水平居中；宽度不足时按宽度适配。填充走 nonZero（字形无孔，全实体）。
                    val low = kind == SceneGlyphKind.SpeakerLow
                    val ink = if (low) SpeakerLowInkPath else SpeakerHighInkPath
                    val aspect = if (low) 0.6752f else 1.5016f
                    val s = minOf(size.width / aspect, size.height)
                    val dx = (size.width - aspect * s) / 2f
                    val dy = (size.height - s) / 2f
                    // asAndroidPath 返回的是底层实例，transform 会原地改 ⇒ 先拷贝再变换。
                    val transformed = android.graphics.Path(ink.asAndroidPath()).apply {
                        transform(android.graphics.Matrix().apply {
                            postScale(s, s)
                            postTranslate(dx, dy)
                        })
                    }
                    drawPath(transformed.asComposePath(), color)
                }

                SceneGlyphKind.AirPlay -> {
                    // 三条同心弧 + 底部实心三角（2026-09-30 高精度重绘，几何像素取证自参考图）。
                    // 归一化到墨迹高 H=431px（墨迹宽高比 1.0348）：圆心 (0.5162, 0.5244)，
                    // 外圆与墨迹顶/左右缘相切；三弧中线半径 0.4838/0.3376/0.1937、线宽 0.0789
                    // （环间隙≈线宽的 0.83 倍）；弧端被「与三角边平行」的斜线统一裁切
                    // （斜边斜率 0.844，偏距=环间隙）⇒ 平切端帽 + 每弧终止角不同
                    // （135.3°/133.4°/128.5°，自正上方顺时针量）。三角尖伸入内环黑心，
                    // 尖/底角圆角 18/20px（quadraticBezier 倒角）。
                    val inkAspect = 1.0348f
                    val s = minOf(w / inkAspect, h)
                    val dx = (w - inkAspect * s) / 2f
                    val dy = (h - s) / 2f
                    fun px(nx: Float) = dx + nx * s
                    fun py(ny: Float) = dy + ny * s
                    val cx = px(0.51624f)
                    val cy = py(0.52436f)
                    val ringStroke = 0.0789f * s
                    listOf(
                        0.48376f to 135.33f,
                        0.33759f to 133.37f,
                        0.19374f to 128.52f,
                    ).forEach { (rm, thetaEnd) ->
                        drawArc(
                            color = color,
                            startAngle = 270f - thetaEnd,
                            sweepAngle = 2f * thetaEnd,
                            useCenter = false,
                            topLeft = Offset(cx - rm * s, cy - rm * s),
                            size = Size(2f * rm * s, 2f * rm * s),
                            style = Stroke(width = ringStroke, cap = StrokeCap.Butt),
                        )
                    }
                    // 实心三角（尖角圆滑，quadratic 倒角；坐标同上归一化系）。
                    val tri = Path().apply {
                        moveTo(px(0.54818f), py(0.60629f))   // 尖右切点
                        lineTo(px(0.85325f), py(0.96775f))   // 右底角斜边切点
                        quadraticTo(
                            px(0.87852f), py(0.99768f),      // 右底角（尖）
                            px(0.83935f), py(0.99768f),
                        )
                        lineTo(px(0.19313f), py(0.99768f))   // 底边
                        quadraticTo(
                            px(0.15397f), py(0.99768f),      // 左底角（尖）
                            px(0.17923f), py(0.96775f),
                        )
                        lineTo(px(0.48430f), py(0.60629f))   // 尖左切点
                        quadraticTo(
                            px(0.51624f), py(0.56845f),      // 尖顶（尖）
                            px(0.54818f), py(0.60629f),
                        )
                        close()
                    }
                    drawPath(tri, color)
                }

                SceneGlyphKind.AirPods -> {
                    // 用户第二版截图高精度矢量（像素取证 IoU 0.986，见 [MeloXAirPodsShapes]）。
                    // ★ 2026-12-05（用户反馈「图标被拉直了，瘦瘦的」→ 实测是绘制数学错误）：
                    //   数据是**非均匀归一化** —— x∈0..1 对应原图宽 1065px，y∈0..1 对应高 798px。
                    //   因此绘制**必须按宽高比分别缩放**：x 缩放 = sy × 1.3346，y 缩放 = sy。
                    //   ⛔ 不要写成 scale(s, s)：那会把 29.4dp 宽的图标压成 22dp 正方形
                    //     （宽度压缩 25%，视觉上就是「瘦」/「拉直」）。
                    // ★ 2026-12-05 二调（用户「图标大小需要调整，目前大了点」）：
                    //   高度取盒子 0.9（竖屏 19.8dp / 横屏 16.2dp），垂直居中 ⇒ 中心位置
                    //   仍与左右图标对齐，只是整体略小一圈（面积接近 22dp 方图标的视觉平衡）。
                    val sy = h * 0.9f
                    val sx = sy * MeloXAirPodsInkAspect
                    val dx = (w - sx) / 2f
                    val dy = (h - sy) / 2f
                    withTransform({
                        translate(dx, dy)
                        scale(sx, sy, pivot = Offset.Zero)
                    }) {
                        drawPath(MeloXAirPodsBodyPath, color)
                        // ★ 2026-12-06（用户「耳塞的两个耳塞圈稍微透一点」→ 追加「再透一点」）：
                        //   耳塞圆单独用 0.75×alpha 绘制，比头/柄明显淡一档（首版 0.85 不够透）。
                        drawPath(MeloXAirPodsBudPath, color.copy(alpha = color.alpha * 0.75f))
                    }
                }

                SceneGlyphKind.Queue -> {
                    // 列表：圆点 + 粗圆头横线（list.bullet 样式）。
                    val lineStroke = 0.11f * h
                    listOf(0.22f, 0.50f, 0.78f).forEach { y ->
                        drawCircle(
                            color = color,
                            radius = lineStroke * 0.62f,
                            center = Offset(w * 0.10f, h * y),
                        )
                        drawLine(
                            color = color,
                            start = Offset(w * 0.30f, h * y),
                            end = Offset(w * 0.92f, h * y),
                            strokeWidth = lineStroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // VECTOR_GLYPHS 只含上面四种；其余分支走字体字形，这里不会命中。
                else -> {}
            }
        }
        return
    }
    val sfSymbol = when (kind) {
        SceneGlyphKind.Backward -> MeloXSymbol.Previous
        SceneGlyphKind.Forward -> MeloXSymbol.Next
        SceneGlyphKind.Play -> MeloXSymbol.Play
        SceneGlyphKind.Pause -> MeloXSymbol.Pause
        SceneGlyphKind.SpeakerLow -> MeloXSymbol.Volume
        SceneGlyphKind.SpeakerHigh -> MeloXSymbol.Volume
        SceneGlyphKind.Queue -> MeloXSymbol.Queue
        SceneGlyphKind.Lyrics -> MeloXSymbol.Lyrics
        SceneGlyphKind.Waveform -> MeloXSymbol.AutoMix
        else -> null
    }
    if (sfSymbol != null) {
        MeloXSymbolIcon(
            symbol = sfSymbol,
            modifier = modifier,
            color = color,
            variant = if (kind == SceneGlyphKind.Play || kind == SceneGlyphKind.Pause) {
                com.lladlam.melox.ui.glass.MeloXSymbolVariant.Fill
            } else {
                com.lladlam.melox.ui.glass.MeloXSymbolVariant.Regular
            },
            iconSize = when (kind) {
                // ★★ 2026-10-25：回到 48.sp。
                //   曾一度改成 58.sp 去"补偿播放键偏小"，但那是在
                //   `MeloXSymbolIcon` **还没有按字形墨迹归一**的前提下做的单点补丁。
                //   现在归一化已在入口统一处理（`MeloXSymbolIcon` 的
                //   `meloXInkFittedIconSize`）：play.fill 的 ink_h/em = 0.827、
                //   forward.fill 的 0.767，两者会被自动拉到同一墨迹高度。
                //   ⇒ 这里保持原始设计字号，**不要**再手改数字补偿 ——
                //     否则与归一相乘（58 × 1.19 = 68.7sp）会明显过大。
                SceneGlyphKind.Play, SceneGlyphKind.Pause -> 48.sp
                SceneGlyphKind.Backward, SceneGlyphKind.Forward -> 34.sp
                SceneGlyphKind.Queue, SceneGlyphKind.Waveform -> 22.sp
                // ★ 横屏(compact)圆框=18dp，SF 字形按 iconSize 画不收 box ⇒ 22.sp 墨迹~23dp
                //   比两侧矢量按钮大；收到 18.sp（墨迹≈18.8dp，与圆框同比例，等于竖屏 22sp/22dp）。
                SceneGlyphKind.Lyrics -> if (compact) 18.sp else 22.sp
                else -> 18.sp
            },
        )
        return
    }
    Canvas(modifier = modifier.meloXIconDrawingScale()) {
        val w = size.width
        val h = size.height
        val min = size.minDimension
        val stroke = (min * 0.085f).coerceAtLeast(1.35f)

        when (kind) {
            SceneGlyphKind.Play -> {
                val p = Path().apply {
                    moveTo(w * 0.28f, h * 0.13f)
                    quadraticTo(w * 0.22f, h * 0.10f, w * 0.22f, h * 0.22f)
                    lineTo(w * 0.22f, h * 0.78f)
                    quadraticTo(w * 0.22f, h * 0.90f, w * 0.30f, h * 0.86f)
                    lineTo(w * 0.82f, h * 0.56f)
                    quadraticTo(w * 0.91f, h * 0.50f, w * 0.82f, h * 0.44f)
                    close()
                }
                drawPath(p, color)
            }

            SceneGlyphKind.Pause -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.24f, h * 0.10f),
                    size = Size(w * 0.18f, h * 0.80f),
                    cornerRadius = CornerRadius(w * 0.045f),
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.58f, h * 0.10f),
                    size = Size(w * 0.18f, h * 0.80f),
                    cornerRadius = CornerRadius(w * 0.045f),
                )
            }

            SceneGlyphKind.Backward,
            SceneGlyphKind.Forward -> {
                val forward = kind == SceneGlyphKind.Forward
                fun triangle(x0: Float, x1: Float) {
                    val p = Path()
                    if (forward) {
                        p.moveTo(x0, h * 0.17f)
                        p.lineTo(x1, h * 0.50f)
                        p.lineTo(x0, h * 0.83f)
                    } else {
                        p.moveTo(x1, h * 0.17f)
                        p.lineTo(x0, h * 0.50f)
                        p.lineTo(x1, h * 0.83f)
                    }
                    p.close()
                    drawPath(p, color)
                }
                triangle(w * 0.10f, w * 0.50f)
                triangle(w * 0.45f, w * 0.88f)
            }

            SceneGlyphKind.SpeakerLow,
            SceneGlyphKind.SpeakerHigh -> {
                val speaker = Path().apply {
                    moveTo(w * 0.08f, h * 0.41f)
                    lineTo(w * 0.29f, h * 0.41f)
                    lineTo(w * 0.54f, h * 0.22f)
                    quadraticTo(w * 0.58f, h * 0.19f, w * 0.58f, h * 0.27f)
                    lineTo(w * 0.58f, h * 0.73f)
                    quadraticTo(w * 0.58f, h * 0.81f, w * 0.54f, h * 0.78f)
                    lineTo(w * 0.29f, h * 0.59f)
                    lineTo(w * 0.08f, h * 0.59f)
                    close()
                }
                drawPath(speaker, color)

                if (kind == SceneGlyphKind.SpeakerHigh) {
                    drawArc(
                        color = color,
                        startAngle = -46f,
                        sweepAngle = 92f,
                        useCenter = false,
                        topLeft = Offset(w * 0.45f, h * 0.30f),
                        size = Size(w * 0.30f, h * 0.40f),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = color,
                        startAngle = -48f,
                        sweepAngle = 96f,
                        useCenter = false,
                        topLeft = Offset(w * 0.43f, h * 0.14f),
                        size = Size(w * 0.52f, h * 0.72f),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }

            SceneGlyphKind.Lyrics -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.07f, h * 0.09f),
                    size = Size(w * 0.86f, h * 0.70f),
                    cornerRadius = CornerRadius(w * 0.18f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                val tail = Path().apply {
                    moveTo(w * 0.61f, h * 0.78f)
                    lineTo(w * 0.52f, h * 0.93f)
                    lineTo(w * 0.72f, h * 0.79f)
                }
                drawPath(tail, color, style = Stroke(width = stroke, cap = StrokeCap.Round))

                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.28f, h * 0.31f),
                    size = Size(w * 0.10f, h * 0.18f),
                    cornerRadius = CornerRadius(w * 0.03f),
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.53f, h * 0.31f),
                    size = Size(w * 0.10f, h * 0.18f),
                    cornerRadius = CornerRadius(w * 0.03f),
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.28f, h * 0.49f),
                    end = Offset(w * 0.23f, h * 0.58f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.53f, h * 0.49f),
                    end = Offset(w * 0.48f, h * 0.58f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }

            // Classic（无矢量）兜底：AirPods 只在竖屏 iOS 矢量路径出现；万一被
            // 非矢量路径命中（useVectorGlyphs=false），画 AirPlay 同款，避免空白按钮。
            SceneGlyphKind.AirPlay, SceneGlyphKind.AirPods -> {
                drawArc(
                    color = color,
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(w * 0.08f, h * 0.02f),
                    size = Size(w * 0.84f, h * 0.72f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = color,
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(w * 0.24f, h * 0.18f),
                    size = Size(w * 0.52f, h * 0.44f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                val output = Path().apply {
                    moveTo(w * 0.50f, h * 0.50f)
                    lineTo(w * 0.78f, h * 0.92f)
                    lineTo(w * 0.22f, h * 0.92f)
                    close()
                }
                drawPath(output, color)
            }

            SceneGlyphKind.Queue -> {
                listOf(0.27f, 0.50f, 0.73f).forEach { y ->
                    drawCircle(
                        color = color,
                        radius = stroke * 0.72f,
                        center = Offset(w * 0.17f, h * y),
                    )
                    drawLine(
                        color = color,
                        start = Offset(w * 0.33f, h * y),
                        end = Offset(w * 0.88f, h * y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }

            SceneGlyphKind.Waveform -> {
                val xs = listOf(0.18f, 0.38f, 0.60f, 0.82f)
                val heights = listOf(0.36f, 0.72f, 0.55f, 0.30f)
                xs.zip(heights).forEach { (x, fraction) ->
                    val half = h * fraction * 0.5f
                    drawLine(
                        color = color,
                        start = Offset(w * x, h * 0.5f - half),
                        end = Offset(w * x, h * 0.5f + half),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

private fun sceneFormatDuration(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1_000L
    return "%d:%02d".format(seconds / 60L, seconds % 60L)
}
