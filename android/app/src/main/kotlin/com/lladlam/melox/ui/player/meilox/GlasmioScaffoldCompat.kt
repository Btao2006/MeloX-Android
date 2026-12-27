package com.lladlam.melox.ui.player.meilox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer

/**
 * 🔴 2026-11-25 阶段2b：`glasmio-scaffold` 两个 API 的本地移植。
 *
 * 为什么需要：meilox `MiniPlayer.kt:92-93` import 了 `glasmio-scaffold` 的
 * `glasmioNavigationScrollHint` / `glasmioAdaptiveContent`。melox 因为
 * **不能引入 glasmio-scaffold artifact**（它会把 Compose 从 1.11.3 拖到 1.12.1，
 * 真机验证过 1.12.1 的 `SeekableTransitionState` 会让播放页卡死，见
 * `app/build.gradle.kts:557-562` 的说明），所以这两个函数在 melox 里不存在。
 *
 * 处理方式：**从 GlasmioBuild 源码逐字复制实现**（不是降级，行为完全一致），
 * 保证 meilox 视觉代码的调用点可以原样保留。
 *
 * 出处：
 *   · `GlasmioBuild/glasmio-scaffold/src/main/java/io/github/neoruaa/glasmio/scaffold/GlasmioAdaptiveNavigation.kt:147-149`
 *   · `GlasmioBuild/glasmio-scaffold/src/main/java/io/github/neoruaa/glasmio/scaffold/GlasmioNavigationScrollState.kt:274-286`
 */

/**
 * `GlasmioAdaptiveNavigation.kt:149` 逐字：
 * `windowInsetsPadding(LocalGlasmioSidebarInsets.current)`
 *
 * melox 没有侧栏（`LocalGlasmioSidebarInsets` 恒为零），因此这里等价于 `Modifier`。
 * 保留同名函数是为了让 meilox 的调用点不用改。
 */
@Composable
fun Modifier.glasmioAdaptiveContent(): Modifier = this

/** `GlasmioNavigationScrollState.kt:274-275` 逐字：默认 pivot 为 `TransformOrigin.Center`。 */
fun Modifier.glasmioNavigationScrollHint(progress: State<Float>): Modifier =
    glasmioNavigationScrollHint(progress) { TransformOrigin.Center }

/** `GlasmioNavigationScrollState.kt:278-286` 逐字：`scale = 1 - .05f * progress`。 */
fun Modifier.glasmioNavigationScrollHint(
    progress: State<Float>,
    pivot: GraphicsLayerScope.() -> TransformOrigin,
): Modifier = graphicsLayer {
    val scale = 1f - .05f * progress.value
    scaleX = scale
    scaleY = scale
    transformOrigin = pivot()
}
