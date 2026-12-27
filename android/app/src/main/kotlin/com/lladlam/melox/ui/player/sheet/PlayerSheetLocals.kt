package com.lladlam.melox.ui.player.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.painter.Painter

/**
 * meilox 播放页 sheet 用到的三个**业务侧 CompositionLocal**。
 *
 * 出处（meilox 官方源码，逐字定义）：
 *   · `LocalMiniPlayerAppearance` ← `player/MiniPlayer.kt:96`
 *       `internal val LocalMiniPlayerAppearance = staticCompositionLocalOf<Boolean?> { null }`
 *     语义：强制迷你栏材质的明暗（null = 跟随 `LocalGlassColors.isDark`）。
 *     `PlayerSheetRenderer.BottomSheet` 用它决定转场玻璃的 `isDark`。
 *   · `LocalPlayerArtwork` ← `player/Player.kt:67`
 *       `internal val LocalPlayerArtwork = staticCompositionLocalOf<Pair<String, Painter>?> { null }`
 *     语义：当前封面（id + Painter），供 sheet 的封面 overlay 取图。
 *   · `AutoMixIncomingArtwork` ← `player/AutoMixArtwork.kt:61`
 *     语义：AutoMix「下一首封面提前淡入」的装饰层。
 *
 * 为什么单独抽一个文件：移植 `PlayerSheetRenderer.kt`（meilox 970 行）时，
 *   melox 侧没有这三个符号。前两个是纯 CompositionLocal，直接逐字搬；第三个
 *   依赖 meilox 的 AutoMix 业务（melox 无此功能），这里给**空实现**保证编译，
 *   视觉效果为零 —— 将来要做 AutoMix 再替换。
 */

/** 迷你栏材质明暗覆盖（null = 跟随系统玻璃配色）。meilox `MiniPlayer.kt:96` 逐字。 */
internal val LocalMiniPlayerAppearance = staticCompositionLocalOf<Boolean?> { null }

/** Only recompose artwork readers when the thumbnail finishes, not the whole player. */
internal val LocalPlayerArtwork = compositionLocalOf<Pair<String, Painter>?> { null }

/**
 * AutoMix「下一首封面提前淡入」装饰层 —— **空实现**。
 *
 * meilox 原实现见 `AutoMixArtwork.kt`；melox 没有 AutoMix 功能，
 * 因此这里什么都不画（仅保留调用点，使 `PlayerSheetRenderer` 逐字可编译）。
 * @param progress 取 sheet 当前运动进度（meilox 用它做淡入），此处不使用。
 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.AutoMixIncomingArtwork(
    progress: () -> Float,
) {
    // 空实现：melox 无 AutoMix。
}
