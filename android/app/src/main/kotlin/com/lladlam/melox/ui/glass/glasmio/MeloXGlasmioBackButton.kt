/*
 * 二级页 / 歌单页顶部的圆形图标按钮 → **双档材质**（液态 glasmio / 毛玻璃 MeloX）。
 *
 * 🔴 2026-12-13（用户：「把一些二级页面的退出键和歌单页顶部的按钮也换成 glasmio 的
 *   液态按钮，但是要预留毛玻璃按钮（切换毛玻璃模式应用这个）」）：
 *   同一个组件按全局材质档位（`MeloXSettingsRuntime.frostedGlassEnabled`）二选一：
 *   · 液态（Ios27，false）⇒ glasmio 官方 `GlasmioIconButton`
 *     （face 矩阵 / mip 模糊 / CASDF 顶高光 / 内阴影，与底栏左圆、搜索框 X 同源）；
 *   · 毛玻璃（Frosted，true）⇒ MeloX 自写玻璃（`meloXLiquidButton`，内部走
 *     `meloXGlassSurface` 的 frosted 分支：blur + 涂层 + `drawMeloXGlassEdge` 描边）
 *     —— 逐像素等于换材质前的 `MeloXGlassIconButton`。
 *   ⇒ 用户切到毛玻璃模式时，这些按钮自动回到毛玻璃外观，不需要改调用点。
 *
 * ⚠⚠ 背板必须是「**录了页面内容**的 glasmio 层背板」，由调用方录好后传进来：
 *   · `MeloXPinnedListPage` 在内容层录（`glasmioLayerBackdrop`）；
 *   · 歌单页在「流光背景 + 图例层」上录（`MeloXPlaylistDetailScreen`）。
 *   原因（2026-12-13 用户第二轮：「没有液态效果」）：设置详情页 `LocalGlasmioBackdrop`
 *   录的是**纯背景色的兄弟层**（为避开 11-14 那次 RenderNode 自包含环而故意这么做的）
 *   ⇒ 玻璃采样到一片纯色，折射/模糊**没有任何可偏移的细节** ⇒ 看起来就是一块半透明圆片。
 *   页面内容层/背景层是按钮所在 Row 的**兄弟节点**，录制内容不包含采样者 ⇒
 *   采样它既拿得到真实液态光学，又不会成环。
 *   ⛔ 不要传 App 根背板：内嵌 pane 时根背板录制内容包含本页自身 ⇒ 重演 11-14 的
 *     SIGSEGV / 栈溢出。
 *
 * ⚠ 图标**不换**（2026-12-13 用户第二轮：「里面的图标不对」）：仍用 MeloX 自己的
 *   `MeloXSymbol` 字形。glasmio 的 `SfIcon` 靠 `LocalGlasmioSymbolTypeface` 取字体，
 *   而二级页没有 provide 这个 local（只有底栏 chrome 有）⇒ 库会回退成 Material 字形，
 *   形状和粗细都变。本次需求只是「换材质」，⛔ 不换图标。
 */
package com.lladlam.melox.ui.glass.glasmio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXTopBarButtonLift
import com.lladlam.melox.ui.glass.MeloXTopBarButtonSize
import com.lladlam.melox.ui.glass.MeloXTopBlurPlainRadiusKyant
import com.lladlam.melox.ui.glass.MeloXTopBlurPlainSaturation
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.meloXLiquidButton
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassDimensions
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.render.Backdrop as GlasmioBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioIconButton

/**
 * 圆形玻璃图标按钮（液态 glasmio / 毛玻璃 MeloX，按全局材质档位自动切换）。
 *
 * @param glassBackdrop 录了页面内容（或背景层）的 glasmio 层背板；**仅液态档使用**。
 * @param size          圆钮直径；默认取库 token `iconButtonSize`（44dp，与搜索框关闭键同档）。
 * @param tint          图标颜色；`Unspecified` ⇒ 跟随 `LocalContentColor`。
 */
@Composable
fun MeloXChromeIconButton(
    onClick: () -> Unit,
    glassBackdrop: GlasmioBackdrop,
    modifier: Modifier = Modifier,
    // 🔴 2026-12-14：顶栏圆钮统一 40dp（库 token 44dp 偏大）+ 上移 2dp。
    size: Dp = MeloXTopBarButtonSize,
    tint: Color = Color.Unspecified,
    content: @Composable BoxScope.() -> Unit,
) {
    // 上移走按钮自身 offset（不影响同行标题/其他元素）。
    val contentWithTint: @Composable BoxScope.() -> Unit = {
        CompositionLocalProvider(
            LocalContentColor provides if (tint == Color.Unspecified) LocalContentColor.current else tint,
        ) {
            content()
        }
    }
    if (MeloXSettingsRuntime.frostedGlassEnabled) {
        // 毛玻璃档：MeloX 自写玻璃。`meloXGlassSurface` 的 frosted 分支会忽略 lens、
        // 只做 blur + 涂层 + 轮廓描边 ⇒ 与换材质前的 `MeloXGlassIconButton` 一致。
        //
        // 🔴 2026-12-13（用户：「材质选择了毛玻璃，返回按钮的模糊度好像没有跟随」）：
        //   原来这里只传 shape / lensRadius，糊度吃的是 `spec.blurRadius` = **2dp** ——
        //   那是给液态档配的（液态靠 lens 折射出质感，糊度只需一点）。毛玻璃档没有
        //   lens，2dp 糊在视觉上等于「没糊」⇒ 圆钮像一块实心圆片，而顶栏普通档是
        //   11dp + 2.1 倍提饱和，两者不是一套。
        //   ⇒ 毛玻璃档显式传顶栏那组常量（`frostedBlurRadius` / `frostedSaturation`），
        //     只影响 frosted 分支 —— 液态档仍是 2dp + lens，观感零变化。
        Box(
            modifier = modifier
                .size(size)
                .offset(y = -MeloXTopBarButtonLift)
                .meloXLiquidButton(
                    shape = CircleShape,
                    lensRadius = 11.dp,
                    refractionHeight = 18.dp,
                    frostedBlurRadius = MeloXTopBlurPlainRadiusKyant,
                    frostedSaturation = MeloXTopBlurPlainSaturation,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
            content = contentWithTint,
        )
    } else {
        // 🔴 2026-12-13：二级页/歌单页**没有** provide `LocalGlassAppearance`
        //   （只有底栏 chrome、材质页等少数作用域有）⇒ 库会用默认
        //   `GlassAppearance(liquidGlassEnabled = false)` ⇒ `usesRefraction = false`
        //   ⇒ **没有折射/液态光学**，只剩一层模糊。这里按底栏同源口径补上
        //   （`bottomBarMaterial.toGlasmioAppearance()`，Ios27 ⇒ 全光学液态）。
        CompositionLocalProvider(
            LocalGlassAppearance provides MeloXSettingsRuntime.bottomBarMaterial.toGlasmioAppearance(),
        ) {
            GlasmioIconButton(
                onClick = onClick,
                modifier = modifier.size(size).offset(y = -MeloXTopBarButtonLift),
                backdrop = glassBackdrop,
                style = GlassSurfaceStyle.Navigation,
                content = contentWithTint,
            )
        }
    }
}

/**
 * 返回键（`ChevronLeft`）—— [MeloXChromeIconButton] 的专用封装。
 *
 * @param backdrop 录了页面内容的 glasmio 层背板（见上方 ⚠⚠）。
 * @param size     圆钮直径；默认取库 token `iconButtonSize`（与搜索框关闭键同档）。
 */
@Composable
fun MeloXGlasmioBackButton(
    onClick: () -> Unit,
    backdrop: GlasmioBackdrop,
    modifier: Modifier = Modifier,
    contentDescription: String = "返回",
    // 🔴 2026-12-14：与顶栏统一 40dp（不再取库 token 44dp）。
    size: Dp = MeloXTopBarButtonSize,
) {
    MeloXChromeIconButton(
        onClick = onClick,
        glassBackdrop = backdrop,
        modifier = modifier,
        size = size,
        // 🔴 2026-12-16（用户：「浅色模式是黑色，深色模式是浅色」）：不能用页面级
        //   `MaterialTheme.colorScheme.onSurface` —— 详情页按封面取色套了深色 scheme，
        //   浅色主题下也是白的。统一走 **App 级**判据。
        tint = if (com.lladlam.melox.ui.theme.meloXAppAppearanceIsDark()) {
            Color.White
        } else {
            Color.Black
        },
    ) {
        // 🔴 2026-12-13（用户：「里面的图标不对」）：**图标仍用 MeloX 自己的字形**
        //   （`MeloXSymbol.ChevronLeft` = sf_pro 字体的 chevron.left，与换材质前那颗
        //   逐像素一致）。⛔ 不要换成 glasmio 的 `SfSymbol.ChevronBack`（见文件头 ⚠）。
        MeloXSymbolIcon(
            symbol = MeloXSymbol.ChevronLeft,
            modifier = Modifier.size(24.dp),
            color = LocalContentColor.current,
            contentDescription = contentDescription,
        )
    }
}
