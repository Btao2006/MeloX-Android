package com.lladlam.melox.ui.player.meilox

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.lladlam.melox.ui.player.sheet.LocalPlayerSheet
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 🔴 2026-11-25 阶段2b：meilox `MiniPlayerTrackSwipe.kt` **逐字移植**（横滑切歌 + 封面预览）。
 *
 * 来源：`MeiloX-ref/.../player/MiniPlayerTrackSwipe.kt:51-232`
 *
 * 机械替换（不改任何手势几何 / 动画曲线 / 阈值）：
 *  | meilox | 本文件 |
 *  |---|---|
 *  | `connection.player.currentMediaItemIndex` 等 | `connection.trackSwipeView.*` |
 *  | `MediaMetadata.trackRef` 校验 | `MeiloxMediaMetadata.id` 校验（melox 用 mediaId 作稳定标识） |
 *  | `player.seekToPreviousMediaItem()+playWhenReady` | `trackSwipeView.seekToPreviousAndPlay()` |
 *  | `connection.currentMediaItemIndex.first{}`（Flow） | 轮询 `trackSwipeView.currentIndex`（见下） |
 *
 * ⚠ 唯一行为差异（已如实标注）：meilox 用 `currentMediaItemIndex` **Flow** 等待确认，
 *   本适配层是 Compose State，用 `withTimeoutOrNull` + 快照轮询等价实现。
 *   确认窗口 750ms、`tween(180)` settle 曲线与原文一致。
 */

/** meilox `MiniPlayerTrackSwipe.kt:51-56` 逐字。 */
internal fun miniPlayerSwipeDirection(offset: Float, width: Int, velocity: Float): Int = when {
    width <= 0 -> 0
    abs(velocity) >= 500f -> if (velocity < 0f) 1 else -1
    abs(offset) >= width / 2f -> if (offset < 0f) 1 else -1
    else -> 0
}

/** meilox `MiniPlayerTrackSwipe.kt:59-109` 逐字（`PlayerTrackSwipeState`）。 */
internal class MeiloxTrackSwipeState(private val scope: kotlinx.coroutines.CoroutineScope) {
    var fraction by mutableFloatStateOf(0f)
        private set
    var captured by mutableStateOf<List<MeiloxMediaMetadata?>?>(null)
        private set
    private var capturedIndex = -1
    private var settling: Job? = null

    fun begin(connection: MeiloxPlayerConnection, metadata: MeiloxMediaMetadata) {
        settling?.cancel()
        fraction = 0f
        val view = connection.trackSwipeView
        capturedIndex = view.currentIndex
        fun item(index: Int): MeiloxMediaMetadata? {
            if (index == capturedIndex || index !in 0 until view.itemCount) return null
            return view.itemAt(index)
        }
        captured = listOf(item(view.previousIndex()), metadata, item(view.nextIndex()))
    }

    fun drag(fraction: Float) { this.fraction = fraction.coerceIn(-1f, 1f) }

    fun settle(
        connection: MeiloxPlayerConnection,
        direction: Int,
        onConfirmed: () -> Unit = {},
    ) {
        val target = captured?.getOrNull(direction + 1)
        val view = connection.trackSwipeView
        val previousIndex = view.currentIndex
        val targetIndex = if (direction > 0) view.nextIndex() else view.previousIndex()
        // meilox `:86-87`：目标曲目必须与预览到的那首是同一首（用 mediaId 校验）。
        val commit = direction != 0 && target != null && previousIndex == capturedIndex &&
            targetIndex in 0 until view.itemCount && view.itemAt(targetIndex)?.id == target.id
        if (commit) {
            if (direction > 0) {
                connection.seekToNext()
            } else {
                view.seekToPreviousAndPlay()
            }
        }
        // 🔴 2026-12-17：迷你栏离开组合后 `scope` 已 forget，裸 `launch` 会抛
        //   ForgottenCoroutineScopeException（"rememberCoroutineScope left the composition"）。
        //   切歌（上面的 commit）照常生效，只是没有可见的预览要收尾 ⇒ 直接清干净。
        if (!scope.isActive) {
            settling = null
            fraction = 0f
            captured = null
            return
        }
        settling = scope.launch {
            val confirmation = if (commit) async {
                // meilox：`connection.currentMediaItemIndex.first { it != previousIndex }`
                // 适配层用轮询等价实现（Compose State 无 Flow）。
                val switched = withTimeoutOrNull(750) {
                    while (view.currentIndex == previousIndex) {
                        kotlinx.coroutines.delay(16)
                    }
                    true
                }
                if (switched != null) onConfirmed()
            } else null
            animate(fraction, if (commit) -direction.toFloat() else 0f, animationSpec = tween(180)) { value, _ ->
                fraction = value
            }
            confirmation?.await()
            fraction = 0f
            captured = null
        }
    }

    fun dispose() { settling?.cancel() }
}

/** meilox `MiniPlayerTrackSwipe.kt:112-232` 逐字（原函数名 `MiniPlayerTrackSwipe`）。 */
@Composable
internal fun MeiloxMiniPlayerTrackSwipe(
    metadata: MeiloxMediaMetadata,
    modifier: Modifier = Modifier,
    edgeInset: Dp = 8.dp,
    consumeMovement: Boolean = false,
    enabled: Boolean = true,
    pageWidth: Int = 0,
    content: @Composable (MeiloxMediaMetadata, Boolean) -> Unit,
) {
    val connection = LocalMeiloxPlayerConnection.current ?: return
    var width by remember { mutableIntStateOf(0) }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val sheet = LocalPlayerSheet.current
    DisposableEffect(sheet) {
        onDispose { sheet?.metadataSwipeActive = false }
    }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentContent by rememberUpdatedState(content)
    val currentMetadata by rememberUpdatedState(metadata)
    val localMotion = remember(scope) { MeiloxTrackSwipeState(scope) }
    val motion = if (consumeMovement) sheet?.trackSwipe ?: localMotion else localMotion
    val swipeWidth = pageWidth.takeIf { it > 0 } ?: width
    val offset = motion.fraction * swipeWidth
    val captured = motion.captured
    DisposableEffect(localMotion) { onDispose { localMotion.dispose() } }
    fun settle(direction: Int, velocitySwitch: Boolean = false) {
        motion.settle(connection, direction) {
            if (velocitySwitch) haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        }
    }
    Box(modifier.layout { measurable, constraints ->
        // The marquee already extends its leading fade 8dp toward the artwork.
        // Keep that physical viewport while retaining the original text baseline.
        val inset = edgeInset.roundToPx()
        val placeable = measurable.measure(constraints.offset(horizontal = inset))
        layout(constraints.constrainWidth(placeable.width - inset), placeable.height) {
            placeable.placeRelative(-inset, 0)
        }
    }.graphicsLayer {
        clip = true
        compositingStrategy = if (captured != null) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithCache {
        val edge = (edgeInset.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(0.5f)
        val mask = Brush.horizontalGradient(
            0f to Color.Transparent, edge to Color.Black,
            1f - edge to Color.Black, 1f to Color.Transparent,
        )
        onDrawWithContent {
            drawContent()
            if (captured != null && edge > 0f) drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }.onSizeChanged { width = it.width }
        .onGloballyPositioned { coordinates = it }
        .pointerInput(connection, sheet, edgeInset, consumeMovement, enabled, swipeWidth) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!enabled) return@awaitEachGesture
                fun rootPosition(position: Offset) = coordinates?.takeIf { it.isAttached }
                    ?.localToRoot(position) ?: position
                val origin = rootPosition(down.position)
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, origin)
                var horizontal = false
                var finished = false
                var thresholdReached = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val position = rootPosition(change.position)
                        tracker.addPosition(change.uptimeMillis, position)
                        if (!change.pressed) {
                            if (horizontal) {
                                // Consume release only. Native glass keeps observing movement,
                                // while its click must not expand the player after a swipe.
                                change.consume()
                                val velocity = tracker.calculateVelocity().x
                                settle(miniPlayerSwipeDirection(motion.fraction * swipeWidth, swipeWidth, velocity), abs(velocity) >= 500f)
                                finished = true
                            }
                            break
                        }
                        if (change.isConsumed) break
                        val distance = position - origin
                        if (!horizontal) {
                            if (abs(distance.y) > viewConfiguration.touchSlop && abs(distance.y) >= abs(distance.x)) break
                            if (abs(distance.x) <= viewConfiguration.touchSlop) continue
                            horizontal = true
                            sheet?.metadataSwipeActive = true
                            motion.begin(connection, currentMetadata)
                        }
                        if (consumeMovement) change.consume()
                        motion.drag(distance.x / swipeWidth.coerceAtLeast(1))
                        val direction = if (motion.fraction < 0f) 1 else -1
                        val reached = width > 0 && abs(motion.fraction) >= 0.5f && motion.captured?.getOrNull(direction + 1) != null
                        if (reached && !thresholdReached) {
                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        }
                        thresholdReached = reached
                    }
                } finally {
                    sheet?.metadataSwipeActive = false
                    if (horizontal && !finished) settle(0)
                }
            }
        }) {
        val items = captured
        if (items == null) {
            Column(Modifier.fillMaxWidth().padding(start = edgeInset)) { currentContent(metadata, true) }
        } else {
            // The center page owns measurement; neighbors share exactly its width.
            items.forEachIndexed { index, item ->
                if (item != null) Column(
                    (if (index == 1) Modifier.fillMaxWidth() else Modifier.matchParentSize())
                        .align(Alignment.CenterStart)
                        .absoluteOffset { IntOffset((offset + (index - 1) * swipeWidth).roundToInt(), 0) }
                        .padding(start = edgeInset),
                ) {
                    currentContent(item, false)
                }
            }
        }
    }
}
