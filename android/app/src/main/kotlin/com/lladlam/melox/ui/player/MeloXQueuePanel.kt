package com.lladlam.melox.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.media3.common.Player
import com.lladlam.melox.R
import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.MeloXUiMotionRuntime
import com.lladlam.melox.ui.glass.HeartPulseVectorIcon
import com.lladlam.melox.ui.glass.MeloXPlaybackModeGlyph
import com.lladlam.melox.ui.glass.MeloXShapes
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.meloXBackdropBlur
import com.lladlam.melox.ui.meloXEdgeOverscrollHaptic
import com.lladlam.melox.ui.meloXHaptic
import com.lladlam.melox.ui.plugin.PluginUiEntries
import kotlin.math.min
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import sh.calvin.reorderable.DragGestureDetector
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MeloXQueuePanel(
    state: MeloXPlaybackUiState,
    modifier: Modifier = Modifier,
    showSongHeader: Boolean = true,
    interactive: Boolean = true,
    // 用户与队列页发生交互（点模式按钮 / 点行 / 拖动列表 / 点空白处）时通知调用方。
    // 竖屏场景用它唤出**底部播放控件条**（暂停 / 上一首 / 下一首 + 页面选择器）——
    // 那条在歌词页与队列页静置自动隐藏（同歌词页沉浸口径），交互一次就回来。
    onInteract: () -> Unit = {},
    /**
     * 顶部四个模式按钮（随机 / 循环 / 无尽·心动 / 自动过渡）是否可见。
     *
     * ★ 横屏（手机横屏 / 平板横屏）采用**与歌词页同款**的自动显隐机制：
     * 调用方把 [MeloXNowPlayingScene] 里那条 `showsLyricsControls` 状态传进来 ——
     * 进入队列页 3 秒无操作后它会被自动置 false（沉浸口径，与底部三键浮层共用
     * 同一份计时器与 `setLyricsControlsVisible(true)` 唤醒逻辑），于是四个按钮随
     * 底部控件条一起淡出，列表顺势铺满整屏；手指点行 / 下拉滑 / 点按钮时又被唤回。
     * 竖屏恒为 true（按钮常驻，不占多少纵向空间，且竖屏没有"每屏歌太少"的痛点）。
     */
    modeControlsVisible: Boolean = true,
    compact: Boolean = false,
    // ★ 上下边缘渐隐（2026-10-19 四轮，改为**歌词页同款**）：
    //   与 `MeloXIOSLyricsPanel` 的 `edgeFadeTop / edgeFadeBottom / edgeFadeBottomTerminal`
    //   一一对应、同一套实现（见下方 `queueEdgeFade`）。默认值只在横屏 / 平板等
    //   "没有常驻控件面板"的调用点生效 ⇒ 那些地方不传即行为不变。
    fadeTop: Dp = QueueListTopFade,
    fadeBottom: Dp = QueueListBottomFade,
    // 渐隐归零点与拖动视口底沿都对齐控件面板顶边；动画时不重建拖动状态。
    fadeBottomTerminal: Dp = 0.dp,
) {
    val density = LocalDensity.current
    val currentEntry = state.queue.getOrNull(state.currentIndex)
    val history = remember(state.queue, state.currentIndex) { state.queue.take(state.currentIndex.coerceAtLeast(0)) }
    val (manualQueue, continuing) = remember(state.queue, state.currentIndex) {
        val future = if (currentEntry == null) emptyList() else state.queue.drop(state.currentIndex + 1)
        future.partition { it.origin == MeloXQueueOrigin.Manual }
    }
    val listState = rememberLazyListState()
    val haptic = meloXHaptic()
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        if (interactive && state.moveQueueItem(from.key, to.key)) {
            haptic(HapticFeedbackType.SegmentFrequentTick)
        }
    }
    var dragOrigin by remember { mutableStateOf<MeloXQueueOrigin?>(null) }
    val activeOrigin = if (reorder.isAnyItemDragging) dragOrigin else null
    val dragChanged: (MeloXQueueOrigin?) -> Unit = { origin ->
        dragOrigin = origin
        haptic(if (origin == null) HapticFeedbackType.GestureEnd else HapticFeedbackType.GestureThresholdActivate)
    }
    // ⚠ 2026-11-10（方案 B）：队列页滚动期间冻结流光背景（`scrollActive`）。
    MeloXUiMotionRuntime.observeScrollForBackdropNudge(listState)
    val historyItemCount = if (history.isEmpty()) 0 else history.size + 1

    LaunchedEffect(state.mediaId, historyItemCount) {
        runCatching { listState.scrollToItem(historyItemCount) }
    }

    // 唤出底部控件条（暂停 / 上一首 / 下一首那条）的手势**只有一种：手指向下滑**。
    // ⚠ 只挂 nestedScroll 不够：真机实测队列页拖动列表唤不出控件条
    //   （`onPreScroll` 在原地点被吞，没派发到这条连接）⇒ 改在指针层自己判位移。
    //   仍走 Initial pass 旁听、**不消费**任何事件 ⇒ 列表照常滚动、行照常点击、
    //   长按拖拽调序全不受影响。
    val latestInteract = rememberUpdatedState(onInteract)

    val topFadePx = with(density) { fadeTop.toPx() }
    val bottomFadePx = with(density) { fadeBottom.toPx() }
    val fadeTerminalPx = with(density) { fadeBottomTerminal.toPx() }
    val hasEdgeFade = topFadePx > 0f || bottomFadePx > 0f || fadeTerminalPx > 0f

    Column(modifier = modifier.fillMaxSize()) {
        if (interactive && modeControlsVisible) {
            PluginUiEntries(PluginUiSlot.Queue, resource = state.mediaId?.let(com.lladlam.melox.playback.PlaybackTrackIdentity::decode), compact = true)
        }
        if (showSongHeader && currentEntry != null) {
            QueueSongHeaderSurface(currentEntry)
        }

        // 四个独立胶囊直接叠在播放器流光上，不再采样或压暗整条背景。
        if (modeControlsVisible) {
            QueueModeControlsSurface(
                state = state,
                interactive = interactive,
                onInteract = onInteract,
                compact = compact,
                modifier = Modifier.padding(top = if (compact) 0.dp else 16.dp, bottom = if (compact) 0.dp else 10.dp),
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // 手势（2026-10-18 用户口径）：**只有手指向下滑**才唤出底部控件条，
                // 上滑 / 点按都不唤出。实现上仍走 Initial pass 旁听、不消费任何事件
                // ⇒ 列表照常滚动、行照常点击、长按拖拽调序全不受影响。
                .pointerInput(interactive, reorder) {
                    if (!interactive) return@pointerInput
                    val threshold = QueueRevealDragThreshold.toPx()
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val originY = down.position.y
                            var revealed = false
                            // 跟踪这一根手指，位移**向下**超过阈值才唤出；抬起即结束。
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                if (!revealed && !reorder.isAnyItemDragging && change.position.y - originY >= threshold) {
                                    revealed = true
                                    latestInteract.value.invoke()
                                }
                            }
                        }
                    }
                },
        ) {
            // ★⚠ 渐隐遮罩挂在**包一层 Box** 上、不直接挂在 LazyColumn 上（2026-10-19 定稿）：
            //   歌词页（`MeloXIOSLyricsPanel`）的边缘渐隐是真机验证有效的，它的挂法 =
            //   `Box { LazyColumn }`、fade 挂在 Box；队列页此前直接挂在 LazyColumn 本体上，
            //   真机实测（23:25 截图像素测量）**底带完全没画出来**——「Rendezvous」标题
            //   白字亮度直到切断线都保持 100%（y=1740 亮像素 1435 个，与中部完整行同级），
            //   行被视口一刀切断。这是歌词页与队列页之间唯一的结构差异，照抄有效的那份。
            //
            // ★ 渐隐本身也已换成歌词页那一套（单条归一化线性渐变 + 归零点），取代此前
            //   「两条独立渐隐带 · 顶线性 / 底三次方」的拼法 —— 详见 `queueEdgeFade`。
            //   `rememberSnapFlingBehavior` 与 `snapToBottomRowEdge()` 都已删除：吸附只能
            //   让静止态"不留残行"，代价是每次松手都跳一下（用户：「硬切方案视觉上不好看」）。
            //   渐隐接管后，行切在哪都无所谓，它自己会溶解在带子里。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 顶/底渐隐：Offscreen 是必需的 —— `BlendMode.DstIn` 只对离屏图层内部
                    // 有意义，否则会把父级画布（含页面背景）一并挖空。
                    .graphicsLayer {
                        if (hasEdgeFade) compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .queueEdgeFade(topFadePx, bottomFadePx, fadeTerminalPx),
            ) {
                LazyColumn(
                    state = listState,
                    userScrollEnabled = interactive,
                    modifier = Modifier
                        .fillMaxSize()
                        // Keep the actual drag/auto-scroll edge above the controls. The parent
                        // still fades over the full screen, independently of the list viewport.
                        .padding(bottom = fadeBottomTerminal)
                        .meloXEdgeOverscrollHaptic(listState),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (history.isNotEmpty()) {
                        item(key = "history-title") { QueueSectionTitle(stringResource(R.string.settings_section_history), subdued = true) }
                        items(history, key = { "history-${it.entryId}" }) { entry ->
                            QueueRow(entry, state, interactive, onInteract)
                        }
                    }

                    if (manualQueue.isNotEmpty()) {
                        item(key = "manual-title") { QueueSectionTitle(stringResource(R.string.queue_manual_title)) }
                        upcomingRows(manualQueue, state, interactive, onInteract, listState, reorder, activeOrigin, dragChanged)
                    }

                    item(key = "continue-title") { QueueSectionTitle(stringResource(R.string.queue_continue_title)) }
                    if (continuing.isEmpty()) {
                        item(key = "continue-empty") {
                            Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                                Text("没有待播放歌曲", color = Color.White.copy(alpha = .55f), fontSize = 15.sp)
                            }
                        }
                    } else {
                        upcomingRows(continuing, state, interactive, onInteract, listState, reorder, activeOrigin, dragChanged)
                    }
                }
            }
        }
    }
}

/**
 * 列表顶/底沿渐隐：内容在抵达视口边缘之前淡成透明，取代硬裁
 * （等价 Apple Music 的 container edge fade）。
 *
 * ★ 2026-10-19 四轮：**整段换成歌词页同款**（与 `MeloXIOSLyricsPanel.lyricsEdgeFade`
 *   同一套实现），不再是「两条独立渐隐带、顶线性 / 底三次方」的拼法。三点实质差别：
 *   ① **单条归一化渐变**画满整个视口（`0 → topStop → bottomStop → bottomEnd → 1f`），
 *      中间一段是纯不透明。原来两条各自 `drawRect`，带子内沿处斜率突变，肉眼就是
 *      一条"带的边"；单条渐变天然连续，看不出带子在哪开始。
 *   ② **线性**，不是三次方。三次方在前 1/3 就把 alpha 压到 12.5%，真机上读作
 *      「一大块空白」；线性让行一直保持足够不透明度、只在末段溶解 —— 这才是
 *      Apple Music 的观感，也是歌词页一直用的曲线。
 *   ③ **归零点可上移**（`bottomTerminalPx`）：内容可以在视口底之前就淡完。竖屏据此
 *      把归零点钉在底部控件面板顶沿，列表滚动范围也止于此处。
 *
 * ⚠ 只能与 `CompositingStrategy.Offscreen` 配对使用（调用点已设），否则
 *   `BlendMode.DstIn` 会落到父级画布上、把整屏（含背景）一并挖空。
 *
 * @param topFadePx 顶部渐隐带高度：0 = 视口顶，topFadePx = 完全显形处。
 * @param bottomFadePx 底部渐隐带高度（自**归零点**往上量）。
 * @param bottomTerminalPx 归零点距视口底的距离（0 = 归零点即视口底）。该点以下恒透明。
 */
private fun Modifier.queueEdgeFade(
    topFadePx: Float,
    bottomFadePx: Float,
    bottomTerminalPx: Float = 0f,
): Modifier = drawWithContent {
    drawContent()
    if (topFadePx <= 0f && bottomFadePx <= 0f && bottomTerminalPx <= 0f) return@drawWithContent
    val h = size.height
    if (h <= 0f) return@drawWithContent
    val topStop = (topFadePx / h).coerceIn(0f, 1f)
    // ⚠ 歌词页那边把 bottomEnd 下限钳在 .52（保证中间留一段不透明）。队列不能照抄这个
    //   下限：归零点最高可以到"控件面板顶沿"，短视口下 1 − terminal/h 本就可能小于 .5，
    //   硬钳成 .52 会把归零点画到比面板顶还高的位置（内容提前消失）。改成只保证色标
    //   单调递增即可。
    val bottomEnd = if (bottomTerminalPx > 0f) {
        (1f - bottomTerminalPx / h).coerceIn(0f, 1f)
    } else {
        1f
    }
    val bottomStop = (bottomEnd - bottomFadePx / h).coerceIn(min(topStop, bottomEnd), bottomEnd)
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Transparent,
            topStop to Color.Black,
            bottomStop to Color.Black,
            bottomEnd to Color.Transparent,
            1f to Color.Transparent,
        ),
        blendMode = BlendMode.DstIn,
    )
}

@Composable
private fun QueueSongHeaderSurface(entry: MeloXQueueEntry) {
    val shape = RoundedCornerShape(22.dp)
    // ★ 2026-11-29：传给 Coil 的目标解码尺寸（见 `Artwork` 的注释）。
    val density = LocalDensity.current
    val thumbSize = remember(density) { with(density) { IntSize(56.dp.roundToPx(), 56.dp.roundToPx()) } }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(shape)
            .meloXBackdropBlur(
                shape = shape,
                blurRadius = 20.dp,
                surfaceColor = Color.Black.copy(alpha = .10f),
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Artwork(
            entry.artworkUrl,
            Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)),
            targetSizePx = thumbSize,
        )
        Column(Modifier.weight(1f)) {
            Text(entry.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.artist, color = Color.White.copy(alpha = .62f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun QueueModeControlsSurface(
    state: MeloXPlaybackUiState,
    interactive: Boolean,
    onInteract: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // 长按不松手 = 气泡显示当前档位的简略介绍（随状态变化），松手即消失。
        QueueModeButton(
            MeloXSymbol.Shuffle,
            state.shuffleEnabled,
            enabled = interactive,
            hint = if (state.shuffleEnabled) "随机播放已开：歌单乱序播放" else "随机播放已关：按歌单顺序播放",
            onClick = state::toggleShuffle,
            onInteract = onInteract,
            modifier = Modifier.weight(1f),
            compact = compact,
        )
        QueueModeButton(
            if (state.repeatMode == Player.REPEAT_MODE_ONE) MeloXSymbol.RepeatOne else MeloXSymbol.Repeat,
            state.repeatMode != Player.REPEAT_MODE_OFF,
            enabled = interactive,
            hint = when (state.repeatMode) {
                Player.REPEAT_MODE_ONE -> "单曲循环：反复播放当前歌曲"
                Player.REPEAT_MODE_ALL -> "列表循环：播完歌单从头再放"
                else -> "循环已关：播完歌单即停"
            },
            onClick = state::cycleRepeatMode,
            onInteract = onInteract,
            modifier = Modifier.weight(1f),
            compact = compact,
        )
        // 无尽播放按钮：仅在网易云提供「心动模式」档，非网易云退化为二态
        // （关 → 无尽播放(∞) → 关），不出现心动档。图标随状态切换：
        // 心动模式显 HeartPulse，其余显 Infinity；selected 覆盖两种「开」语义；
        // 长按气泡说明当前档位与下一步去向。自动过渡是独立按钮（见下），不参与本循环。
        val heartModeAvailable = state.heartModeAvailable
        QueueModeButton(
            if (heartModeAvailable && state.heartModeEnabled) MeloXSymbol.HeartPulse else MeloXSymbol.Infinity,
            if (heartModeAvailable) state.autoplayEnabled || state.heartModeEnabled else state.autoplayEnabled,
            enabled = interactive && !state.heartModeLoading,
            hint = when {
                state.heartModeLoading -> "正在向网易云索取心动推荐…"
                heartModeAvailable && state.heartModeEnabled -> "心动模式已开：队列已换成心动推荐（再次点击关闭）"
                state.autoplayEnabled ->
                    if (heartModeAvailable) "无尽播放已开：播完自动续播相似歌曲（再次点击切换心动模式）"
                    else "无尽播放已开：播完自动续播相似歌曲（再次点击关闭）"
                else ->
                    if (heartModeAvailable) "播放模式已关：点击开启无尽播放，再点切换心动模式"
                    else "播放模式已关：点击开启无尽播放"
            },
            onClick = state::cyclePlayMode,
            onInteract = onInteract,
            modifier = Modifier.weight(1f),
            compact = compact,
            loading = state.heartModeLoading,
        )
        QueueModeButton(
            MeloXSymbol.AutoMix,
            state.autoMixEnabled,
            enabled = interactive,
            hint = if (state.autoMixEnabled) "自动过渡已开：歌曲间平滑衔接、智能重排队列" else "自动过渡已关：按队列顺序播放",
            onClick = state::toggleAutoMix,
            onInteract = onInteract,
            modifier = Modifier.weight(1f),
            compact = compact,
        )
    }
}

@Composable
private fun QueueSectionTitle(title: String, subdued: Boolean = false) {
    Text(
        title,
        color = Color.White.copy(alpha = if (subdued) .62f else 1f),
        fontSize = if (subdued) 18.sp else 22.sp,
        fontWeight = FontWeight.Bold,
        // ⚠ top 8dp（2026-10-19 从 16dp 收窄）：标题上沿与模式区之间的空隙，加上顶渐隐带
        //   曾达 24dp+，用户报「四个按钮下面有很大空间」。分区标题本身有字号留白，8dp 够分。
        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
    )
}

// Reorderable schedules moves on the composition scope and discards pending moves
// after UP. For a short fling the entire drag can arrive before that scope runs.
// Keep its normal animation/auto-scroll and reconcile only a real release, never CANCEL.
private fun queueDragDetector(
    delegate: DragGestureDetector,
    key: String,
    state: MeloXPlaybackUiState,
    list: LazyListState,
    reorder: ReorderableLazyListState,
) = DragGestureDetector { start, end, cancel, drag ->
    val input = this
    coroutineScope {
        var initial = emptyList<MeloXQueueEntry>()
        var current = -1
        var slot = -1
        var center = 0f
        with(delegate) {
            input.detect(
                onDragStart = { position ->
                    initial = state.queue
                    current = state.currentIndex
                    val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
                    slot = item?.index ?: -1
                    center = if (item != null) item.offset + item.size / 2f else 0f
                    start(position)
                },
                onDrag = { change, delta ->
                    center += delta.y
                    drag(change, delta)
                },
                onDragCancel = cancel,
                onDragEnd = {
                    val target = list.layoutInfo.visibleItemsInfo.firstOrNull {
                        center >= it.offset && center < it.offset + it.size
                    }
                    // If DOWN and UP shared a frame, let Reorderable's queued start run first.
                    if (reorder.isAnyItemDragging) end() else launch { end() }
                    if (slot >= 0 && target != null && target.key != key && current == state.currentIndex) {
                        queueDropTarget(initial, state.queue, current, key, target.index - slot)
                            ?.let { state.moveQueueItem(key, it) }
                    }
                },
            )
        }
    }
}

private fun LazyListScope.upcomingRows(
    entries: List<MeloXQueueEntry>,
    state: MeloXPlaybackUiState,
    interactive: Boolean,
    onInteract: () -> Unit,
    listState: LazyListState,
    reorder: ReorderableLazyListState,
    activeOrigin: MeloXQueueOrigin?,
    dragChanged: (MeloXQueueOrigin?) -> Unit,
) {
    itemsIndexed(entries, key = { _, entry -> entry.rowKey }) { index, entry ->
        val enabled = interactive && (activeOrigin == null || activeOrigin == entry.origin)
        ReorderableItem(reorder, entry.rowKey, enabled = enabled) { dragging ->
            val start: (Offset) -> Unit = { dragChanged(entry.origin) }
            val stop = { dragChanged(null) }
            fun detector(delegate: DragGestureDetector) =
                queueDragDetector(delegate, entry.rowKey, state, listState, reorder)
            val label = stringResource(R.string.queue_reorder_song, entry.title)
            val up = stringResource(R.string.player_move_up)
            val down = stringResource(R.string.player_move_down)
            QueueRow(
                entry, state, interactive, onInteract,
                dragging = dragging,
                body = Modifier.draggableHandle(
                    enabled, onDragStarted = start, onDragStopped = stop,
                    dragGestureDetector = detector(DragGestureDetector.LongPress),
                ),
                handle = Modifier
                    .size(48.dp)
                    .draggableHandle(
                        enabled, onDragStarted = start, onDragStopped = stop,
                        dragGestureDetector = detector(DragGestureDetector.Press),
                    )
                    .semantics {
                        contentDescription = label
                        if (enabled) customActions = buildList {
                            entries.getOrNull(index - 1)?.let { previous ->
                                add(CustomAccessibilityAction(up) { state.moveQueueItem(entry.rowKey, previous.rowKey) })
                            }
                            entries.getOrNull(index + 1)?.let { next ->
                                add(CustomAccessibilityAction(down) { state.moveQueueItem(entry.rowKey, next.rowKey) })
                            }
                        }
                    },
            )
        }
    }
}

@Composable
private fun QueueRow(
    entry: MeloXQueueEntry,
    state: MeloXPlaybackUiState,
    interactive: Boolean,
    onInteract: () -> Unit,
    dragging: Boolean = false,
    body: Modifier = Modifier,
    handle: Modifier? = null,
) {
    val density = LocalDensity.current
    val thumbSize = remember(density) { with(density) { IntSize(48.dp.roundToPx(), 48.dp.roundToPx()) } }
    val lift = animateFloatAsState(if (dragging) 1f else 0f, tween(140), label = "queue-lift")
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = 1f - .018f * lift.value
                scaleY = 1f + .025f * lift.value
                this.shape = shape
                shadowElevation = 8.dp.toPx() * lift.value
            }
            .clip(shape)
            .drawWithContent {
                // Keep the label legible while the underlying row slides past it.
                if (lift.value > 0f) {
                    drawRect(Color.Black.copy(alpha = .78f * lift.value))
                    drawRect(Color.White.copy(alpha = .13f * lift.value))
                }
                drawContent()
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A tap on the grip must never start playback. Keep the old long-press on the song.
        Row(
            modifier = Modifier.weight(1f).then(body)
                .clickable(enabled = interactive) {
                    onInteract()
                    state.queue.indexOfFirst { it.entryId == entry.entryId }
                        .takeIf { it >= 0 }?.let(state::playQueueIndex)
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Artwork(entry.artworkUrl, Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)), targetSizePx = thumbSize)
            Column(Modifier.weight(1f)) {
                Text(entry.title, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.artist, color = Color.White.copy(alpha = .58f), fontSize = 14.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (handle != null) {
            Box(handle, contentAlignment = Alignment.CenterEnd) {
                Canvas(Modifier.size(24.dp)) {
                    val tint = Color.White.copy(alpha = .30f + .55f * lift.value)
                    for (line in -1..1) {
                        val y = center.y + line * 4.5.dp.toPx()
                        drawLine(tint, Offset(3.dp.toPx(), y), Offset(size.width - 3.dp.toPx(), y),
                            strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueModeButton(
    symbol: MeloXSymbol,
    selected: Boolean,
    enabled: Boolean = true,
    hint: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onInteract: () -> Unit = {},
    compact: Boolean = false,
    loading: Boolean = false,
) {
    val buttonHeight = if (compact) 30.dp else 36.dp
    val iconSize = if (compact) 18.dp else 22.dp
    val label = when (symbol) {
        MeloXSymbol.Shuffle -> "随机播放"
        MeloXSymbol.Repeat -> "列表循环"
        MeloXSymbol.RepeatOne -> "单曲循环"
        MeloXSymbol.Infinity -> "无尽播放"
        MeloXSymbol.HeartPulse -> "心动模式"
        MeloXSymbol.AutoMix -> "自动过渡"
        else -> null
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var showHint by remember { mutableStateOf(false) }
    val haptic = meloXHaptic()
    val density = LocalDensity.current
    // 🔴 2026-12-02（静止 60fps 空转根因）：这里原来**无条件**创建 `rememberInfiniteTransition`，
    //   即使 `loading=false` 也每帧更新 4 个按钮 × 60fps = 240 次/s 状态写入，把整个外壳
    //   锁在 60fps 重绘上（meilox 静止 0 帧）。改成**只在 `loading=true` 时才创建**：
    //   `loading` 变 false ⇒ Compose 销毁这个分支 ⇒ InfiniteTransition 停止 ⇒ 不再空转。
    //   `loadingAlpha` 类型变为 `State<Float>?`，消费点（下方 graphicsLayer）用 `?.value ?: 1f`。
    val loadingAlpha: State<Float>? = if (loading) {
        rememberInfiniteTransition(label = "queue-mode-loading").animateFloat(
            initialValue = 1f,
            targetValue = .28f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 620, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "queue-mode-loading-alpha",
        )
    } else {
        null
    }
    // 松手（或按钮被禁用/离开按住态）即收气泡；长按触发时才亮起。
    LaunchedEffect(pressed) {
        if (!pressed) showHint = false
    }
    Box(
        modifier = modifier
            .height(buttonHeight)
            // Isolate just this button: DstOut cuts the glyph out of the capsule, not the backdrop.
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                blendMode = BlendMode.Plus
            }
            .clip(MeloXShapes.capsule)
            .background(Color.White.copy(alpha = if (selected) .45f else .10f))
            .combinedClickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    // 点按钮即交互 ⇒ 唤出底部控件条（此刻它多半是显出的）。
                    onInteract()
                    onClick()
                },
                // 长按只亮气泡，**不**触发切换（松手也不会补发 onClick）。
                onLongClick = {
                    onInteract()
                    showHint = true
                    haptic(HapticFeedbackType.LongPress)
                },
            )
            .semantics {
                this.selected = selected
                if (label != null) contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        val icon = Modifier.size(iconSize).graphicsLayer {
            alpha = loadingAlpha?.value ?: 1f
            if (selected) {
                compositingStrategy = CompositingStrategy.Offscreen
                blendMode = BlendMode.DstOut
            }
        }
        val tint = Color.White.copy(alpha = when {
            selected -> 1f
            enabled || loading -> .8f
            else -> .3f
        })
        // Use the same normalized vector paths as the playback badge. A font glyph can
        // overflow its offscreen layer; this is particularly visible on the selected ∞.
        when (symbol) {
            MeloXSymbol.AutoMix -> Canvas(icon) {
                val d = size.minDimension
                val radius = d * .28f
                val stroke = Stroke(d * .078f, cap = StrokeCap.Round)
                drawCircle(tint, radius, Offset(.367f * d, center.y), style = stroke)
                drawArc(
                    tint, -119f, 238f, false, Offset(.353f * d, center.y - radius),
                    Size(radius * 2, radius * 2), style = stroke,
                )
            }
            MeloXSymbol.HeartPulse -> HeartPulseVectorIcon(icon, tint, null)
            else -> MeloXPlaybackModeGlyph(symbol, iconSize, icon, tint, inkInset = .065f)
        }
        if (showHint) {
            Popup(
                alignment = Alignment.TopStart,
                // 气泡悬在按钮上方，间距 8dp ⇒ offset = -(按钮高 + 8dp)。
                offset = IntOffset(0, with(density) { -(buttonHeight + 8.dp).roundToPx() }),
                onDismissRequest = { showHint = false },
                properties = PopupProperties(focusable = false),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1C1C1E).copy(alpha = 0.88f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        hint,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * 列表顶沿渐隐带高度（**线性**，见 [queueEdgeFade]）。
 *
 * ⚠⚠ **带宽就是被白白吃掉的显示面积**（2026-10-19 用户报障「按钮下面有很大空间 /
 *   进度条上面有很大空间 / 隐藏后底部也有很大空间，白白占位」——三处其实都是
 *   渐隐带本身：带内内容被淡到接近不可见 ⇒ 看起来就是一块空白）。
 *   所以带子只能窄到"软化边缘"的程度，**不许用加宽带去罩半行**。
 *
 * ★ 2026-10-19 四轮：改成歌词页同款**线性**曲线后，同样的带宽看起来"不那么空"——
 *   线性在前半带仍保持 50%~100% 不透明度（三次方只有 12.5%），所以可以给到 24dp
 *   而观感反而比先前 14dp 的三次方更实。顶沿下面是四个模式按钮（不是歌单），
 *   24dp 只负责把"列表从这里开始"这条边化开。
 */
private val QueueListTopFade = 24.dp

/**
 * 列表底沿渐隐带高度（**线性**，自**归零点**往上量，见 [queueEdgeFade]）。
 *
 * ⚠⚠ 同上：带宽 = 白吃的面积。曾放宽到 40dp / 72dp 想罩住半行残段，真机（23:25 截图）
 *   实测就是「进度条上面一大块空白」「隐藏后底部一大块空白」——带内几乎没有可见内容。
 *   根因是当时用的是**三次衰减**：前半带 alpha 就掉到 12.5%，视觉上等于没有内容。
 *
 * ★ 2026-10-19 四轮：换成歌词页的**线性** + **归零点**方案（与 `MeloXIOSLyricsPanel`
 *   的 `MeloXPortraitLyricsFadeBottom = 64.dp` 同一思路）。歌词页底带 64dp 也没被读成
 *   「空白」，因为线性让内容一路保持到末段才溶解。这里取 32dp ≈ 半行，效果 = "下一行
 *   探出来一半、末梢化开"（Apple Music 队列页的观感），而不是"切一刀"或"空一块"。
 */
private val QueueListBottomFade = 32.dp

/**
 * 唤出底部控件条的「向下滑」判定阈值：手指相对按下点**向下**位移超过这个值，
 * 才算一次下拉手势。取 12dp —— 大于系统手势 slop（约 8dp）以防把轻微抖动
 * 当成滑动，又小于正常下拉幅度，手感上就是"一拉就出来"。
 *
 * ⚠ 只认向下：上滑（继续往下看歌单）不唤出。点按同样不唤出 ——
 *   曾用「按下即唤出」，真机上翻歌单时控件条一直在跳出来。
 */
private val QueueRevealDragThreshold = 12.dp
