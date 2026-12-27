package com.lladlam.melox.ui.player.meilox

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/**
 * 🔴 2026-11-25 阶段2b：meilox 视觉层需要的 bridge locals。
 *
 * meilox `MiniPlayer.kt` 原文用到 melox 没有的三个符号，这里逐个桥接，
 * **不修改 meilox 的调用写法**（保持在调用点形如 `MusicTheme(...) { }`）：
 *
 *  1. meilox `MusicTheme(seedColor, isDark) { }` → `MeiloxMusicTheme(...)`
 *     meilox 的 MusicTheme 会根据专辑色动态生成整套配色（`ui/theme/MusicTheme.kt`）。
 *     melox 用的是单一 MaterialTheme。这里退化为：只把 `isDark` 用上，
 *     外层保持 melox 的 MaterialTheme 不动 —— 视觉上玻璃材质/图标颜色仍由
 *     glasmio 的 `LocalGlassColors` 决定（见下），不会跳色。
 *
 *  2. meilox `LocalAccentSeedColor: Color?` → 直接给出 `null`
 *     （meilox 该值来自专辑取色；为 null 时 meilox 自己回落到
 *     `defaultGlassColors(appearance).accent`，是合法分支）。
 *
 *  3. meilox `rememberDeviceInfo().isLandscape` → `LocalConfiguration.orientation`
 */

/** meilox `ui/theme/LocalAccentSeedColor` 的桥接（恒 null ⇒ 走 meilox 的回落分支）。 */
val LocalMeiloxAccentSeedColor = staticCompositionLocalOf<Color?> { null }

/**
 * meilox `MusicTheme(seedColor, isDark, content)` 的桥接。
 *
 * ⚠ 刻意**不做**动态取色：melox 的 glass 轨道由 glasmio `LocalGlassColors` 驱动，
 *   meilox 的 `MusicTheme` 会另起一套 `MaterialTheme`，两者叠加会让迷你栏
 *   和底栏出现两套强调色。这里只透传 `isDark` 语义（不影响 melox 主题），
 *   保证 meilox 视觉代码原样运行。
 */
@Composable
fun MeiloxMusicTheme(
    seedColor: Color?,
    isDark: Boolean,
    content: @Composable () -> Unit,
) {
    // melox 侧主题已由外层 MaterialTheme 提供；这里仅作为结构占位，
    // 让 meilox 的 `MusicTheme(...) { }` 调用点可以逐字保留。
    content()
}

/** meilox `ui/component/utils/rememberDeviceInfo().isLandscape` 的桥接。 */
@Composable
fun rememberIsLandscape(): Boolean =
    LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
