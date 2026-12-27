/*
 * Sonify large-title page scaffold (GPL-3.0), adapted for MeloX.
 *
 * Upstream: yos/music/player/ui/widgets/basic/Title.kt (master @ 209e1aa).
 * The structure, collapse animation, Mochi index bar hookup, overscroll and
 * title bar are preserved. Two upstream integrations are intentionally
 * MeloX-native:
 *   - titlebar buttons use MeloX's Material icon set instead of Sonify drawables;
 *   - the liquid-glass button swaps in a stable translucent circle so it can
 *     live inside the recorded page layer without self-sampling recursion.
 */
package com.lladlam.melox.ui.sonify

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInCirc
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop as GlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import com.lladlam.melox.ui.glass.MeloXGlassHeaderScrimBlurExtension
import com.lladlam.melox.ui.glass.MeloXGlassHeaderScrimToolbarHeight
import com.lladlam.melox.ui.glass.meloXTopBarHeight
import com.lladlam.melox.ui.glass.meloXTopFadeBackdrop
import com.lladlam.melox.ui.glass.glasmio.MeloXChromeIconButton
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.lladlam.melox.ui.glass.LocalMeloXBackdrop
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import kotlinx.coroutines.launch

/**
 * Page background behind the transparent list. The titlebar blur samples this
 * colour as its seed, so it must match the page's actual background.
 */
val LocalTitlePageColor = compositionLocalOf<Color?> { null }

/** Optional extracted-colour tint for the glass titlebar buttons. */
val LocalTitleBarAccentTint = compositionLocalOf<Color?> { null }

/** Page recording layer exposed to glass consumers. */
val LocalTitlePageBackdrop = compositionLocalOf<GlasmioLayerBackdrop?> { null }

@Stable
class TitleOverlaySlot {
    internal val content = mutableStateOf<(@Composable () -> Unit)?>(null)
}

@Stable
class TitleOverlayHost {
    internal val slots = mutableStateMapOf<Any, TitleOverlaySlot>()

    fun set(key: Any, content: @Composable () -> Unit) {
        val slot = slots[key] ?: TitleOverlaySlot().also { slots[key] = it }
        slot.content.value = content
    }

    fun remove(key: Any) {
        slots.remove(key)
    }
}

val LocalTitleOverlayHost = compositionLocalOf<TitleOverlayHost?> { null }

@Composable
internal fun TitleOverlayHostSlot(host: TitleOverlayHost) {
    Box(Modifier.fillMaxSize()) {
        host.slots.forEach { (slotKey, slot) ->
            key(slotKey) { slot.content.value?.invoke() }
        }
    }
}

@Composable
private fun titlePageColor(): Color {
    val fallback = LocalTitlePageColor.current ?: (Color.White withNight Color.Black)
    return LocalPageGradient.current?.averageColor(fallback) ?: fallback
}

/**
 * Recording layer used by the titlebar. [pageColorOverride] lets detail pages
 * create it before providing LocalTitlePageColor.
 */
@Composable
fun rememberTitleBackdrop(
    pageColorOverride: Color? = null,
    blit: Boolean = false,
    gradient: PageGradient? = null,
): GlasmioLayerBackdrop {
    val pageColor = pageColorOverride
        ?: LocalTitlePageColor.current
        ?: (Color.White withNight Color.Black)
    // 🔴 2026-12-13（用户：「全部统一成渐进模糊和普通模糊，不要再留其他多余的实现」）：
    //   sonify 页背板从 kyant `rememberLayerBackdrop()` 换成 glasmio 同名录制 ——
    //   顶栏材质跑主体系 `meloXTopFadeBackdrop`（glasmio 引擎），背板必须同引擎。
    //   底色仍由调用方在录制层**内部**画（见 `.background(pageColor)`）。
    return rememberGlasmioLayerBackdrop()
}

@Composable
fun Title(
    title: String,
    subTitle: String? = null,
    onBack: (() -> Unit)? = null,
    rightIcon: ImageVector? = null,
    onRightIcon: (() -> Unit)? = null,
    rightBarIcon: @Composable (RowScope.() -> Unit)? = null,
    bottomPadding: Dp = 134.dp,
    extraTopPadding: Dp = 0.dp,
    topRightIcon: ImageVector? = null,
    onTopRightIcon: (() -> Unit)? = null,
    titleHorizontalPadding: Dp = 20.dp,
    revealIndex: Int? = null,
    listState: LazyListState = rememberLazyListState(),
    onRefresh: (() -> Unit)? = null,
    refreshing: Boolean = false,
    indexBarLabels: List<String> = emptyList(),
    onIndexSelect: ((Int) -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val collapse = rememberTitleCollapse(listState, extraTopPadding)
    val showIndexBar = indexBarLabels.isNotEmpty() && onIndexSelect != null
    val effectiveRightBarIcon: @Composable (RowScope.() -> Unit)? =
        rightBarIcon ?: if (topRightIcon != null && onTopRightIcon != null) {
            { TitleBarIcon(icon = topRightIcon, onBack = onTopRightIcon) }
        } else null

    val pageColor = titlePageColor()
    val titleBackdrop = rememberTitleBackdrop()
    // 🔴 2026-12-13（用户：「材质选择了毛玻璃，返回按钮的模糊度好像没有跟随」）：
    //   毛玻璃档的顶栏圆钮走 `meloXGlassSurface` 的 frosted 分支，采样的是 **kyant**
    //   的 `LocalMeloXBackdrop`。本页背板换成 glasmio 之后 kyant 这份就只剩 App 根
    //   那个「纯底色空 Box」⇒ 圆钮采到一片纯色，糊出来等于没糊。
    //   ⇒ 列表层同时再录一份 kyant 背板，只给毛玻璃档圆钮用（液态档读 `titleBackdrop`）。
    val pageBackdrop = rememberLayerBackdrop()
    val overlayHost = remember { TitleOverlayHost() }

    CompositionLocalProvider(
        LocalTitlePageBackdrop provides titleBackdrop,
        LocalTitleOverlayHost provides overlayHost,
        LocalMeloXBackdrop provides pageBackdrop,
    ) {
        Box(Modifier.fillMaxSize().background(pageColor)) {
            val listContent: @Composable () -> Unit = {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .glasmioLayerBackdrop(titleBackdrop)
                        .glasmioTrackBackdropPosition(titleBackdrop)
                        // 毛玻璃档圆钮的采样源（见上方 `pageBackdrop` 注释）。
                        .layerBackdrop(pageBackdrop)
                        .background(pageColor)
                        .titleCollapseTouchTracker(collapse)
                        .overScrollVertical(),
                    flingBehavior = rememberOverscrollFlingBehavior { listState },
                    contentPadding = PaddingValues(
                        top = MeloXGlassHeaderScrimToolbarHeight + extraTopPadding,
                        end = if (showIndexBar) 18.dp else 0.dp,
                    ),
                ) {
                    item("title") {
                        Column {
                            Spacer(modifier = Modifier.sonifyStatusBarsHeight())
                            TitleItem(
                                title = title,
                                subTitle = subTitle,
                                rightIcon = rightIcon,
                                onRightIcon = onRightIcon,
                                alpha = collapse.largeTitleAlpha,
                                titleHorizontalPadding = titleHorizontalPadding,
                            )
                        }
                    }
                    content()
                    item("navbar") {
                        Spacer(modifier = Modifier.sonifyNavigationBarsHeight(bottomPadding))
                    }
                }
            }

            if (onRefresh != null) {
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) { listContent() }
            } else {
                listContent()
            }

            TitleBar(
                title = title,
                onBack = onBack,
                showSmallTitle = collapse.showSmallTitle,
                backdrop = titleBackdrop,
                barBackgroundVisible = collapse.showBarBackground,
                rightBarIcon = effectiveRightBarIcon,
            )

            if (showIndexBar) {
                MochiIndexBar(
                    labels = indexBarLabels,
                    onSelect = onIndexSelect!!,
                    onDragActiveChange = { active -> collapse.touchActive.value = active },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .sonifyStatusBarsPadding()
                        .sonifyNavigationBarsPadding()
                        .padding(top = MeloXGlassHeaderScrimToolbarHeight, bottom = 110.dp, end = 20.dp),
                )
            }

            TitleOverlayHostSlot(overlayHost)
        }
    }
}

@Composable
fun TitleWithLazyVerticalGrid(
    title: String,
    subTitle: String? = null,
    onBack: (() -> Unit)? = null,
    rightIcon: ImageVector? = null,
    onRightIcon: (() -> Unit)? = null,
    rightBarIcon: @Composable (RowScope.() -> Unit)? = null,
    minItemSize: Dp = 100.dp,
    extraTopPadding: Dp = 0.dp,
    topRightIcon: ImageVector? = null,
    onTopRightIcon: (() -> Unit)? = null,
    gridState: LazyGridState = rememberLazyGridState(),
    onRefresh: (() -> Unit)? = null,
    refreshing: Boolean = false,
    indexBarLabels: List<String> = emptyList(),
    onIndexSelect: ((Int) -> Unit)? = null,
    content: LazyGridScope.() -> Unit,
) {
    val collapse = rememberTitleCollapse(gridState, extraTopPadding)
    val showIndexBar = indexBarLabels.isNotEmpty() && onIndexSelect != null
    val effectiveRightBarIcon: @Composable (RowScope.() -> Unit)? =
        rightBarIcon ?: if (topRightIcon != null && onTopRightIcon != null) {
            { TitleBarIcon(icon = topRightIcon, onBack = onTopRightIcon) }
        } else null
    val pageColor = titlePageColor()
    val titleBackdrop = rememberTitleBackdrop()
    val overlayHost = remember { TitleOverlayHost() }

    CompositionLocalProvider(
        LocalTitlePageBackdrop provides titleBackdrop,
        LocalTitleOverlayHost provides overlayHost,
    ) {
        Box(Modifier.fillMaxSize().background(pageColor)) {
            val gridContent: @Composable () -> Unit = {
                LazyVerticalGrid(
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .glasmioLayerBackdrop(titleBackdrop)
                        .glasmioTrackBackdropPosition(titleBackdrop)
                        .background(pageColor)
                        .titleCollapseTouchTracker(collapse)
                        .overScrollVertical(),
                    flingBehavior = rememberOverscrollFlingBehavior { gridState },
                    columns = GridCells.Adaptive(minSize = minItemSize),
                    horizontalArrangement = Arrangement.spacedBy(15.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(
                        start = 18.dp,
                        end = if (showIndexBar) 24.dp else 18.dp,
                        top = MeloXGlassHeaderScrimToolbarHeight + extraTopPadding,
                    ),
                ) {
                    item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            Spacer(modifier = Modifier.sonifyStatusBarsHeight())
                            TitleItem(
                                title = title,
                                subTitle = subTitle,
                                rightIcon = rightIcon,
                                onRightIcon = onRightIcon,
                                alpha = collapse.largeTitleAlpha,
                                grid = true,
                            )
                        }
                    }
                    content()
                    item("navbar", span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(modifier = Modifier.sonifyNavigationBarsHeight(134.dp))
                    }
                }
            }
            if (onRefresh != null) {
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) { gridContent() }
            } else {
                gridContent()
            }
            TitleBar(
                title = title,
                onBack = onBack,
                showSmallTitle = collapse.showSmallTitle,
                backdrop = titleBackdrop,
                barBackgroundVisible = collapse.showBarBackground,
                rightBarIcon = effectiveRightBarIcon,
            )
            if (showIndexBar) {
                MochiIndexBar(
                    labels = indexBarLabels,
                    onSelect = onIndexSelect!!,
                    onDragActiveChange = { active -> collapse.touchActive.value = active },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .sonifyStatusBarsPadding()
                        .sonifyNavigationBarsPadding()
                        .padding(top = MeloXGlassHeaderScrimToolbarHeight, bottom = 110.dp, end = 20.dp),
                )
            }
            TitleOverlayHostSlot(overlayHost)
        }
    }
}

class TitleCollapseState(
    val largeTitleAlpha: State<Float>,
    val showBarBackground: State<Boolean>,
    val showSmallTitle: State<Boolean>,
    internal val touchActive: MutableState<Boolean> = mutableStateOf(false),
)

fun Modifier.titleCollapseTouchTracker(state: TitleCollapseState): Modifier =
    pointerInput(state) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            state.touchActive.value = true
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.all { !it.pressed }) break
            }
            state.touchActive.value = false
        }
    }

@Composable
fun rememberTitleCollapse(state: LazyListState, extraTopPadding: Dp = 0.dp): TitleCollapseState =
    rememberTitleCollapseImpl(
        scrollable = state,
        firstItemInfo = {
            state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
                ?.let { Pair(it.offset, it.size) }
        },
        isLayoutReady = { state.layoutInfo.totalItemsCount > 0 },
        extraTopPadding = extraTopPadding,
    )

@Composable
fun rememberTitleCollapse(state: LazyGridState, extraTopPadding: Dp = 0.dp): TitleCollapseState =
    rememberTitleCollapseImpl(
        scrollable = state,
        firstItemInfo = {
            state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
                ?.let { Pair(it.offset.y, it.size.height) }
        },
        isLayoutReady = { state.layoutInfo.totalItemsCount > 0 },
        extraTopPadding = extraTopPadding,
    )

@Composable
private fun rememberTitleCollapseImpl(
    scrollable: ScrollableState,
    firstItemInfo: () -> Pair<Int, Int>?,
    isLayoutReady: () -> Boolean,
    extraTopPadding: Dp,
): TitleCollapseState {
    val density = LocalDensity.current
    val statusPx = rawStatusBarsTopPx()
    val extraPx = with(density) { extraTopPadding.roundToPx() }
    val currentFirstItem by rememberUpdatedState(firstItemInfo)
    val currentLayoutReady by rememberUpdatedState(isLayoutReady)
    val touchActive = remember { mutableStateOf(false) }

    val states = remember(scrollable, extraPx, statusPx) {
        val uiState = derivedStateOf {
            calculateTitleCollapse(
                firstItemInfo = currentFirstItem(),
                isLayoutReady = currentLayoutReady(),
                extraPx = extraPx,
                statusPx = statusPx,
            )
        }
        Triple(
            derivedStateOf { uiState.value.alpha },
            derivedStateOf { uiState.value.bar },
            derivedStateOf { uiState.value.small },
        )
    }
    val largeTitleAlpha = states.first
    val showBarBackground = states.second
    val showSmallTitle = states.third

    LaunchedEffect(scrollable, extraPx, statusPx) {
        var snapJob: Job? = null
        var snapTarget = Float.NaN
        val fingerDown = touchActive

        fun evaluate() {
            val info = currentFirstItem()
            if (info == null) {
                snapJob?.cancel(); snapJob = null; snapTarget = Float.NaN
                return
            }
            val zone = (extraPx + info.second - statusPx).coerceAtLeast(1)
            val raw = -info.first.toFloat() / zone
            if (raw <= 0.005f || raw >= 1f) {
                snapJob?.cancel(); snapJob = null; snapTarget = Float.NaN
                return
            }
            val target = if (raw < 0.5f) 0f else -zone.toFloat()
            if (snapJob != null && snapTarget == target) return
            snapJob?.cancel()
            snapTarget = target
            snapJob = launch {
                try {
                    val start = info.first.toFloat()
                    val duration = 180_000_000L
                    var t = withFrameNanos { it }
                    val t0 = t
                    var last = start
                    while (t - t0 < duration) {
                        t = withFrameNanos { it }
                        val p = ((t - t0).toFloat() / duration).coerceIn(0f, 1f)
                        val eased = 1f - (1f - p) * (1f - p) * (1f - p)
                        val pos = start + (target - start) * eased
                        scrollable.dispatchRawDelta(last - pos)
                        last = pos
                    }
                    scrollable.dispatchRawDelta(last - target)
                } finally {
                    snapTarget = Float.NaN
                }
            }
        }

        var stable: Job? = null
        launch {
            snapshotFlow { currentFirstItem()?.first }
                .collect {
                    stable?.cancel()
                    stable = launch {
                        delay(50)
                        if (!fingerDown.value) evaluate()
                    }
                }
        }
        snapshotFlow { scrollable.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (!scrolling) evaluate()
            }
    }
    return TitleCollapseState(largeTitleAlpha, showBarBackground, showSmallTitle, touchActive)
}

private data class TitleCollapseValues(val alpha: Float, val bar: Boolean, val small: Boolean)

/**
 * Geometry: the first item = status-bar spacer + large title. Once its bottom
 * crosses the titlebar lower edge the large title dissolves; when it is fully
 * gone the small title is shown.
 */
private fun calculateTitleCollapse(
    firstItemInfo: Pair<Int, Int>?,
    isLayoutReady: Boolean,
    extraPx: Int,
    statusPx: Int,
): TitleCollapseValues {
    val info = firstItemInfo
    if (!isLayoutReady || info == null) return TitleCollapseValues(1f, false, false)
    val (offset, size) = info
    val zone = (extraPx + size - statusPx).coerceAtLeast(1)
    val raw = (-offset.toFloat() / zone).coerceIn(0f, 1f)
    val alpha = (1f - raw).coerceIn(0f, 1f)
    val bar = offset < 0
    val small = raw >= 1f
    return TitleCollapseValues(alpha, bar, small)
}

@Composable
fun rememberAlpha(state: LazyListState): State<Float> = remember("BaseTitle_alpha") {
    derivedStateOf {
        val currentOffsetY = state.layoutInfo.visibleItemsInfo.find { it.index == 0 }?.offset ?: -1
        val height = state.layoutInfo.visibleItemsInfo.find { it.index == 0 }?.size ?: -1
        when {
            currentOffsetY + height <= 0 -> 0f
            else -> (1f + ((currentOffsetY.toFloat() / height) * 1.8f)).coerceAtLeast(0f)
        }
    }
}

@Composable
fun rememberShowSmallTitle(alpha: State<Float>, state: LazyListState): State<Boolean> =
    remember("BaseTitle_showSmallTitle") {
        derivedStateOf { alpha.value <= 0f && state.layoutInfo.visibleItemsInfo.isNotEmpty() }
    }

@Composable
fun TitleBarIcon(
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onBack: (() -> Unit)? = null,
    contentColor: Color? = null,
) {
    if (icon == null) return
    Box(
        modifier = modifier
            .padding(end = 10.dp)
            .size(38.dp)
            .background(
                (Color.White withNight Color(0xFF1C1C1E)).copy(alpha = 0.28f),
                CircleShape,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onBack?.invoke() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = contentColor ?: MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Sonify titlebar: progressive blur material, back button, small title and
 * optional right-side actions. The blur is drawn with MeloX's kyant backdrop
 * artifact, which is API-compatible with the upstream material.
 */
@Composable
fun TitleBar(
    title: String,
    onBack: (() -> Unit)?,
    rightBarIcon: @Composable (RowScope.() -> Unit)? = null,
    showSmallTitle: State<Boolean>,
    backdrop: GlasmioLayerBackdrop,
    barBackgroundVisible: State<Boolean>? = null,
    backIconTint: Color? = null,
) {
    val barVisible = barBackgroundVisible ?: showSmallTitle
    val pageColor = titlePageColor()
    // 🔴 2026-12-13（用户：「模糊高度，和按钮图标大小，位置等细节还没有跟其他页
    //   统一，优化一下」）：
    //   本 bar 原来是「状态栏 + 54dp 条 + 5dp 内边距」，玻璃带却按主体系口径撑到
    //   `状态栏 + 62 + 34` ⇒ 普通档把尾巴裁掉后（裁到状态栏 + 62），玻璃比条**多出
    //   8dp**，条下面挂一道糊边 —— 这正是「模糊高度对不上」。同时圆钮 42dp /
    //   ArrowBack 18dp / 左边距 16dp 与二级页（44dp 圆钮 + ChevronLeft 24dp +
    //   20dp 边距 + 62dp 条）也不是一套。
    //   ⇒ 条高、边距、圆钮直径、图标字号、小标题字号全部对齐 `MeloXPinnedListPage`：
    //     玻璃带 = 条高 + 34dp 衰减尾巴，普通档裁到条底后与条**逐像素齐平**。
    val statusBarDp = rememberMeloXStableStatusBarHeight()
    val bandHeight = statusBarDp + MeloXGlassHeaderScrimToolbarHeight +
        MeloXGlassHeaderScrimBlurExtension
    Box(Modifier.fillMaxWidth().height(bandHeight)) {
        AnimatedVisibility(
            visible = barVisible.value,
            modifier = Modifier.matchParentSize(),
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(120)),
        ) {
            Box(
                Modifier
                    // 🔴 2026-12-13（用户：「真正给这个页面应用上渐进模糊和普通模糊」）：
                    //   删掉 sonify 自写那套（渐进 = 32-tap AGSL / 普通 = kyant
                    //   `drawPlainBackdrop`），直接调主体系统一入口 —— 与首页、
                    //   二级页、艺人页同一条渲染管线，只按全局档位切换。
                    .meloXTopFadeBackdrop(
                        backdrop = backdrop,
                        progress = 1f,
                        tint = pageColor,
                        plainTail = MeloXGlassHeaderScrimBlurExtension,
                    )
                    .fillMaxSize(),
            )
        }

        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = statusBarDp)
                // 行高按档位取：普通档 54dp（带底上收 8dp）⇒ 圆钮与小标题一起上移 4dp。
                .height(meloXTopBarHeight()),
        ) {
            if (onBack != null) {
                Box(Modifier.align(Alignment.CenterStart).padding(start = 20.dp)) {
                    // 与二级页 / 艺人页同源的双档圆钮（液态 glasmio / 毛玻璃 MeloX），
                    // 直径取库 token（44dp），图标 = 全 App 一致的 ChevronLeft 24dp。
                    MeloXChromeIconButton(
                        onClick = onBack,
                        glassBackdrop = backdrop,
                        // 🔴 2026-12-16（用户：「浅色模式是黑色，深色模式是浅色」）：
                        //   原来落到 `MaterialTheme.colorScheme.onSurface` —— 但详情页会按
                        //   封面取色在内部再套一层深色 scheme，浅色主题下这个 onSurface
                        //   也是白的（红米实测返回键仍白）⇒ 改用 **App 级**判据。
                        tint = backIconTint ?: if (com.lladlam.melox.ui.theme.meloXAppAppearanceIsDark()) {
                            Color.White
                        } else {
                            Color.Black
                        },
                    ) {
                        MeloXSymbolIcon(
                            symbol = MeloXSymbol.ChevronLeft,
                            modifier = Modifier.size(24.dp),
                            color = LocalContentColor.current,
                            contentDescription = "返回",
                        )
                    }
                }
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 70.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                AnimatedVisibility(
                    visible = showSmallTitle.value,
                    enter = fadeIn(animationSpec = tween(120, easing = EaseOut)) +
                        expandVertically(
                            expandFrom = Alignment.Top,
                            clip = false,
                            animationSpec = tween(120, easing = EaseOut),
                        ),
                    exit = fadeOut(animationSpec = tween(120, easing = EaseInCirc)) +
                        shrinkVertically(
                            shrinkTowards = Alignment.Top,
                            clip = false,
                            animationSpec = tween(120, easing = EaseInCirc),
                        ),
                ) {
                    // 与二级页小标题同档：17sp SemiBold（原来 18.5sp Bold）。
                    Text(text = title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (rightBarIcon != null) {
                Row(
                    Modifier.fillMaxSize().padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    rightBarIcon()
                }
            }
        }
        // 🔴 2026-12-13（用户：「sonify 的分隔线也加上，不过分隔线要比它细」）：
        //   原来这里是 1dp / 12% 的独立 Spacer 线。现在**普通模糊档**的线由顶栏材质
        //   自己画（`meloXTopFadeBackdrop` 的 onDrawSurface，0.5dp），这里再画会双线；
        //   **渐进模糊档**底部本来就收到 0，加硬线会破掉渐隐。
        //   ⇒ 线的存在与否交给材质。
    }
}

@Composable
private fun TitleItem(
    title: String,
    subTitle: String?,
    rightIcon: ImageVector?,
    onRightIcon: (() -> Unit)?,
    alpha: State<Float>,
    grid: Boolean = false,
    titleHorizontalPadding: Dp = 20.dp,
) {
    Row(
        Modifier
            .padding(horizontal = if (grid) 0.dp else titleHorizontalPadding)
            .padding(bottom = if (grid) 0.dp else 12.dp, top = 8.dp)
            .alpha(alpha.value),
    ) {
        Column(Modifier.fillMaxWidth().weight(1f)) {
            Text(
                text = title,
                fontSize = 35.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 40.sp,
            )
            if (subTitle != null) {
                Text(
                    text = subTitle,
                    modifier = Modifier.alpha(0.5f).padding(horizontal = 2.5.dp),
                )
            }
        }
        if (rightIcon != null) {
            Column(
                Modifier.fillMaxHeight().align(Alignment.CenterVertically),
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clickable(
                            enabled = onRightIcon != null,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onRightIcon ?: {},
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = rightIcon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
fun rememberIndexScrollOffsetPx(): Int = rawStatusBarsTopPx()

suspend fun LazyListState.scrollToIndexedItem(itemIndex: Int, topBarHeightPx: Int) {
    val safeIndex = itemIndex.coerceAtLeast(0)
    if (safeIndex == 0) scrollToItem(0) else scrollToItem(safeIndex, scrollOffset = -topBarHeightPx)
}

suspend fun LazyGridState.scrollToIndexedItem(itemIndex: Int, topBarHeightPx: Int) {
    val safeIndex = itemIndex.coerceAtLeast(0)
    if (safeIndex == 0) scrollToItem(0) else scrollToItem(safeIndex, scrollOffset = -topBarHeightPx)
}
