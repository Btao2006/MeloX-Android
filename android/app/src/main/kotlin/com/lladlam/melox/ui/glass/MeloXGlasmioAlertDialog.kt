package com.lladlam.melox.ui.glass

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.lladlam.melox.ui.glass.publicdemo.PublicInteractiveHighlight
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.rememberCrossWindowBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import kotlin.math.exp

/** A dialog action shared by the Glasmio path (API 31+) and the legacy glass path. */
data class MeloXAlertButton(
    val label: String,
    val onClick: () -> Unit,
    val cancel: Boolean = false,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val closeOnClick: Boolean = cancel,
)

// Match Glasmio 0.1.6's entrance spring. Its exit already animates the opacity and scrim.
private const val AlertMotionMillis = 404
private val AlertMotionEasing = Easing { fraction ->
    if (fraction >= 1f) 1f else {
        val position = 22.854984466344746 * AlertMotionMillis / 1000.0 * fraction
        (1.0 - (1.0 + position) * exp(-position)).toFloat()
    }
}

@RequiresApi(Build.VERSION_CODES.S)
@Composable
internal fun MeloXGlasmioAlertDialogImpl(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    buttons: List<MeloXAlertButton>,
    dismissEnabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(close: (() -> Unit) -> Unit) -> Unit,
) {
    val dark = isMeloXDarkTheme()
    val accent = MaterialTheme.colorScheme.primary
    val colors = remember(dark, accent) { defaultGlassColors(isDark = dark, accent = accent) }
    val fallbackBackdrop = rememberCanvasBackdrop(MaterialTheme.colorScheme.background)
    // ⚠ 弹窗是**独立窗口**：普通 LayerBackdrop 的局部坐标无法映射过去，
    //   必须经 rememberCrossWindowBackdrop 换算成屏幕坐标，否则玻璃采不到像素。
    val rawBackdrop = LocalPlayerGlasmioBackdrop.current ?: fallbackBackdrop
    val crossWindowBackdrop = rememberCrossWindowBackdrop(rawBackdrop)
    // 🔴 2026-12-18（照抄 MeloXPlaybackTitleMenu:174-184 已验证口径）：
    //   录制层跨窗口重放只带出矢量内容，封面图/背景模糊层全丢 ⇒ 玻璃没东西可采只能吐中性灰。
    //   ⇒ 优先用源窗口 PixelCopy 拍平的整窗快照（封面、模糊、文字全在里面）当背板；
    //     快照还没到位（首帧）先退回跨窗口层，到位后下一帧自动切到快照。
    val backdrop = rememberPlayerSnapshotBackdrop() ?: crossWindowBackdrop

    var closeAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val currentDismiss by rememberUpdatedState(onDismiss)
    val shown = playerGlassReady(visible) && closeAction == null
    MeloXGlasmioCaptureWhile(visible || closeAction != null)
    val close: (() -> Unit) -> Unit = { action ->
        if (visible && closeAction == null) closeAction = action
    }
    val exitScale = remember { Animatable(1f) }
    var wasShown by remember { mutableStateOf(false) }
    LaunchedEffect(shown) {
        if (shown) {
            exitScale.snapTo(1f)
            wasShown = true
        } else if (wasShown) {
            exitScale.animateTo(1.2f, tween(AlertMotionMillis, easing = AlertMotionEasing))
            // Allow Glasmio's opacity and scrim to finish on the same frame.
            withFrameNanos { }
            wasShown = false
            closeAction?.invoke()
            closeAction = null
        }
    }

    // ⚠ 这里**不要**再套一层 rememberGlassMaterialContext / ProvideGlassMaterialContext：
    //   GlasmioAlertDialog → AlertSurface 内部已经自己创建并 Provide 了一份材质上下文，
    //   外层再套一层只是多录一份 luminance 采样，没有收益（2026-12-17 清理）。
    CompositionLocalProvider(LocalGlassColors provides colors, LocalDialogGlass provides backdrop) {
        GlasmioBackdropProvider(backdrop) {
            GlasmioAlertDialog(
                visible = shown,
                onDismissRequest = {
                    if (dismissEnabled) close { currentDismiss() }
                },
                title = title,
                buttons = emptyList(),
                // 🔴 2026-12-18 裁切修复：**不再加外层固定 clip**。之前 `.clip(34dp)` 是
                //   固定矩形，而弹窗可拖动（库内 InteractiveHighlight 拖动手势，offset 作用在
                //   navigationGlassBackground 的 layerBlock / 最内层）——拖动时玻璃内容位移，
                //   被外层固定 clip 硬裁，表现为「被固定在一个范围内、移动被裁切而不是真的动」。
                //   去掉外层 clip 后：材质完成后玻璃是 34dp 圆角 SDF（自带圆角，无需外部裁剪）；
                //   材质未完成瞬间（首帧，opacity≈0 淡入）矩形 SDF 溢出被透明掩盖，且快照
                //   backdrop 让材质很快完成。缩放（exitScale）用 graphicsLayer，静止时 scale=1 等价。
                modifier = modifier.graphicsLayer {
                    scaleX = exitScale.value
                    scaleY = exitScale.value
                },
                content = {
                    content(close)
                    if (buttons.isNotEmpty()) {
                        AlertActions(buttons, shown) { button ->
                            if (button.closeOnClick) close(button.onClick)
                            else if (closeAction == null) button.onClick()
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun AlertActions(buttons: List<MeloXAlertButton>, shown: Boolean, click: (MeloXAlertButton) -> Unit) {
    val gap = Arrangement.spacedBy(8.dp)
    if (buttons.size > 2) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = gap) {
            buttons.forEach { AlertAction(it, shown, Modifier.fillMaxWidth(), click) }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            buttons.forEach { AlertAction(it, shown, Modifier.weight(1f), click) }
        }
    }
}

@Composable
private fun AlertAction(button: MeloXAlertButton, shown: Boolean, modifier: Modifier, click: (MeloXAlertButton) -> Unit) {
    val enabled = shown && button.enabled
    val action = { if (enabled) click(button) }
    val label: @Composable () -> Unit = {
        Text(button.label, style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
                button.destructive -> MaterialTheme.colorScheme.error
                button.cancel -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.primary
            }, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    MeloXGlassButton(onClick = action, modifier = modifier, enabled = enabled) { label() }
}

// Do not use the host window's raw backdrop in a popup.
internal val LocalDialogGlass = androidx.compose.runtime.compositionLocalOf<Backdrop?> { null }

@RequiresApi(Build.VERSION_CODES.S)
@Composable
internal fun DialogGlassButton(
    backdrop: Backdrop, onClick: () -> Unit, modifier: Modifier, enabled: Boolean,
    surface: androidx.compose.ui.graphics.Color,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val motion = if (enabled) {
        val scope = rememberCoroutineScope()
        val press = remember(scope) { PublicInteractiveHighlight(scope) }
        Modifier.then(press.gestureModifier)
            .pointerInput(Unit) {
                // Cancel the native click once a drag wins, even on a return to the start.
                awaitEachGesture {
                    val down = awaitFirstDown(false, PointerEventPass.Initial)
                    var dragged = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (event.changes.size > 1 || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            dragged = true
                        }
                        if (dragged) change.consume()
                        if (!change.pressed) break
                    }
                }
            }
            .graphicsLayer {
                val delta = press.offset
                val resistance = 0.32f / (1f + delta.getDistance() / 36.dp.toPx())
                translationX = delta.x * resistance
                translationY = delta.y * resistance
                scaleX = 1f + 0.035f * press.pressProgress
                scaleY = 1f + 0.065f * press.pressProgress
            }
    } else Modifier
    GlasmioButton(
        onClick = onClick, backdrop = backdrop, modifier = modifier.then(motion), enabled = enabled,
        style = io.github.neoruaa.glasmio.glass.GlassSurfaceStyle.Navigation,
        navigationSurfaceColor = surface.takeUnless { it == androidx.compose.ui.graphics.Color.Unspecified || it == androidx.compose.ui.graphics.Color.Transparent },
        content = content,
    )
}

/**
 * Unified alert dialog: Glasmio on API 31+, custom glass on API 24-30.
 *
 * Use the content callback to close before running an action that removes the dialog.
 * A stable call site can also close by passing `visible = false`.
 *
 * The title is always passed here, not written into [content]. A blank title
 * draws no title row on the legacy path, but Glasmio still reserves an empty
 * headline row, so only pass a blank title when the dialog has no heading.
 */
@Composable
fun MeloXAlertDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    maxHeightFraction: Float? = null,
    buttons: List<MeloXAlertButton> = emptyList(),
    dismissEnabled: Boolean = true,
    content: @Composable ColumnScope.(close: (() -> Unit) -> Unit) -> Unit = {},
) {
    val useGlasmio = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    if (useGlasmio) {
        MeloXGlasmioAlertDialogImpl(
            visible = visible,
            onDismiss = onDismiss,
            title = title,
            buttons = buttons,
            dismissEnabled = dismissEnabled,
            modifier = modifier,
            content = content,
        )
    } else {
        MeloXGlassDialog(
            visible = visible,
            onDismiss = { if (dismissEnabled) onDismiss() },
            modifier = modifier,
            maxHeightFraction = maxHeightFraction,
            content = {
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                content { it() }
                if (buttons.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    AlertActions(buttons, visible) { it.onClick() }
                }
            },
        )
    }
}
