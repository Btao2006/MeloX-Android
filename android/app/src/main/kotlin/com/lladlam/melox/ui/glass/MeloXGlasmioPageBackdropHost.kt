package com.lladlam.melox.ui.glass

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.rememberCrossWindowBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.ProvideGlassMaterialContext
import io.github.neoruaa.glasmio.glass.render.rememberGlassMaterialContext
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Dp
import io.github.neoruaa.glasmio.glass.render.backdrops.conditionalLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop

/**
 * Counts the Glasmio glass surfaces that currently need the page picture.
 * The page is only recorded while at least one of them is showing, so normal
 * browsing pays no extra draw cost.
 */
@Stable
class MeloXGlasmioCaptureRequests {
    var count by mutableIntStateOf(0)
}

val LocalMeloXGlasmioCaptureRequests = staticCompositionLocalOf<MeloXGlasmioCaptureRequests?> { null }

/** Keeps the page behind the glass recorded while [active] is true. */
@Composable
fun MeloXGlasmioCaptureWhile(active: Boolean) {
    val requests = LocalMeloXGlasmioCaptureRequests.current ?: return
    DisposableEffect(requests, active) {
        if (active) requests.count += 1
        onDispose { if (active) requests.count -= 1 }
    }
}

/**
 * Root host: records the page content (never the dialog window itself) into a
 * Glasmio layer backdrop and publishes it, so every Glasmio dialog, menu and
 * panel samples the real page underneath instead of a flat colour.
 *
 * A host already provided by an inner scene (the now-playing player) wins.
 */
@RequiresApi(Build.VERSION_CODES.S)
@Composable
internal fun MeloXGlasmioPageBackdropHost(content: @Composable () -> Unit) {
    if (LocalPlayerGlasmioBackdrop.current != null) {
        content()
        return
    }
    val requests = remember { MeloXGlasmioCaptureRequests() }
    val backdrop = rememberLayerBackdrop(rememberGraphicsLayer())
    // 冷启后第一次开弹窗时，图层里还没有任何画面 ⇒ 头一帧会是空的。
    // 进页面先录两帧当「底片」，之后每次打开都至少有上一帧可采。
    var warmingUp by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        warmingUp = false
    }
    // 手指在屏幕上时顺手录一帧：页面内那些 Glasmio 控件（开关 / 输入框）平时
    // 只需要一张「够新」的底片，不值得为它们常驻逐帧录制整页。
    var touching by remember { mutableStateOf(false) }
    val capturing = requests.count > 0 || warmingUp || touching
    val dark = isMeloXDarkTheme()
    val accent = MaterialTheme.colorScheme.primary
    val glassColors = remember(dark, accent) { defaultGlassColors(isDark = dark, accent = accent) }
    // 🔴 2026-12-16（用户：「液态玻璃模式的迷你栏材质强度没有跟随设置的滑块设置」）：
    //   这里原来写死 `GlassAppearance(liquidGlassEnabled = true)` ⇒ 扩散度恒为库默认值，
    //   材质页那根滑块（`glassDiffusion`，液态档叫「扩散度」）根本到不了迷你栏。
    //   为什么是这里：迷你栏（`MeiloxMiniPlayer` 的 `GlassSurface`）挂在 `collapsedContent`，
    //   **不在**底栏 chrome 的 appearance 作用域内（那里才 provide `toGlasmioAppearance()`）
    //   ⇒ 它读到的就是本文件这一份。同一份还被转场玻璃（`PlayerTransitionGlass`）
    //   与页面内的 glasmio 控件（开关 / 输入框）读到 ⇒ 三者一起跟随，落定交接不跳变。
    //   ⚠ 只补 `glassDiffusion`，**不动 `liquidGlassEnabled = true`**：后者恒 true 是刻意的
    //     （毛玻璃档下页面内控件不该降级成白底），⛔ 不要换成 `toGlasmioAppearance()`。
    val diffusion = MeloXSettingsRuntime.glassDiffusion
    val glassAppearance = remember(diffusion) {
        GlassAppearance(liquidGlassEnabled = true, glassDiffusion = diffusion)
    }
    val captureFrame = rememberGlasmioLiveFrame(capturing)
    CompositionLocalProvider(
        LocalPlayerGlasmioBackdrop provides backdrop,
        LocalMeloXGlasmioCaptureRequests provides requests,
        // 页面内的 Glasmio 控件（GlasmioSwitch / GlasmioTextField …）读的是这两个，
        // 缺一个就会抛 “Blur glass must be hosted by the app backdrop provider”。
        // ⚠ 但**不能把正在录制的那块图层直接给控件采样**：同一帧里对同一个 RenderNode
        //   既写又读，HWUI 会在渲染阶段崩（日志里连 Java 栈都没有）。
        //   `rememberCrossWindowBackdrop` 会先把画面摊平到一块独立图层再让玻璃读取，
        //   同窗口下坐标本来就是 1:1，正好也把「写读同层」这件事隔开。
        LocalGlassBackdrop provides rememberCrossWindowBackdrop(backdrop),
        // ⚠ BottomSheet / Menu / Overlay 这些「弹层类」读的是 LocalBlurBackdrop，
        //   它的默认值就是抛 `Blur glass must be hosted by the app backdrop provider`。
        //   少 provide 这一个，一开弹层就闪退。
        LocalBlurBackdrop provides backdrop,
        LocalGlassColors provides glassColors,
        LocalGlassAppearance provides glassAppearance,
    ) {
        ProvideGlassMaterialContext(rememberGlassMaterialContext(inheritLuminance = false)) {
        Box(
            // ⚠ trackBackdropPosition 不是装饰：弹窗 / 弹出菜单是**独立窗口**，
            //   Glasmio 只能靠这里登记的 LayoutCoordinates + 屏幕坐标去换算采样位置。
            //   少了它，玻璃在弹窗里采不到任何像素（表现就是「一片灰」）。
            modifier = Modifier
                .conditionalLayerBackdrop(backdrop, capturing, Dp.Unspecified, false)
                .trackBackdropPosition(backdrop, captureFrame)
                // 只观察、不消费：任何触摸都会把录制打开，抬手就停。
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.any { it.pressed }
                            if (pressed != touching) touching = pressed
                        }
                    }
                },
            propagateMinConstraints = true,
        ) { content() }
        }
    }
}

/**
 * 帧号：录制期间每帧 +1。
 *
 * ⚠ 跨窗口采样器（`rememberCrossWindowBackdrop`）**只在这个帧号变化时才重新取图**。
 * 少了它，弹窗里会一直显示打开那一刻的画面（页面在动也不跟），
 * 也就是「能看到页面但停住不动」。
 */
@Composable
fun rememberGlasmioLiveFrame(active: Boolean): androidx.compose.runtime.State<Int> {
    val frame = remember { mutableIntStateOf(0) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            frame.intValue += 1
        }
    }
    return frame
}
