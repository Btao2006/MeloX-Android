/*
 * Glasmio 材质接入（port/glasmio 实验分支）
 *
 * 直接调用 Glasmio 的渲染器（早期走 Maven 坐标
 * io.github.neoruaa.glasmio:glasmio-glass:0.1.2，现为本地 AAR
 * `glasmio-glass-0.1.4-melox.aar`，Apache-2.0），不自己复刻光学。
 *
 * 🔴🔴 关键教训（2026-11-10）：最初写了一个「kyant0 Backdrop → Glasmio Backdrop」
 *   的适配器，结果材质变成**灰色降级面**。原因：Glasmio 的完整光学要求背板是
 *   它自己的 `render.BackdropEffectScopeImpl`（`navigationGlassBackgroundResolved`
 *   里 `this as? BackdropEffectScopeImpl`），适配器转不过去 ⇒ **静默退回
 *   fallback 路径**（`drawNavigationGlassMaterial` 那套叠色）⇒ 就是"灰色垃圾"。
 *   ⇒ 必须用 Glasmio 自己的 `rememberLayerBackdrop()` 录制，才能拿到完整管线
 *     （face 矩阵 + mip 金字塔 + CASDF 场）。
 */
package com.lladlam.melox.ui.glass.glasmio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp as colorLerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lladlam.melox.ui.glass.bottomBarTone
import com.lladlam.melox.ui.settings.MeloXBottomBarMaterial
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.settings.material
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassPressHighlight
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.render.Backdrop as GlasmioBackdrop

/**
 * 由 `MeloXApp` 录制并 provide 的 Glasmio 背板（**必须是 Glasmio 自己的
 * `rememberLayerBackdrop()`**，见文件头说明）。null ⇒ 未接线，面板退回静态色。
 */
val LocalGlasmioBackdrop = staticCompositionLocalOf<GlasmioBackdrop?> { null }

/**
 * 「底栏 / 迷你栏材质」三档 → Glasmio 的材质开关。
 *
 * Glasmio 只有两个相关开关，组合出三档：
 *   `usesRefraction = liquidGlassEnabled && !reduceTransparency`
 *   `usesBackdrop   = !reduceTransparency`
 *
 *  ⚠ 底栏（`MeloXGlasmioOfficialChrome`）与迷你栏（`MeloXIOSMiniPlayer`）**都必须**
 *    用这个函数算 appearance —— 两处玻璃同源，任一漏接就会出现「底栏毛玻璃、
 *    迷你栏还是液态」的错位（2026-11-11 自查发现迷你栏原本把 appearance 写死了）。
 *
 * 🔴🔴 2026-11-13（用户：「去掉降采样，都变成白底了」）：恢复**纯三档**映射。
 *   之前并发会话给 Ios27 档加了 `pressure`（转场降压）参数，转场活跃期把
 *   `reduceTransparency=true`（= Glasmio 的「不透明白底」降级档）⇒ 底栏整体变白。
 *   降压机制已整体移除，此函数不再接受 pressure；Ios27 恒为全光学液态。
 */
fun com.lladlam.melox.ui.settings.MeloXBottomBarMaterial.toGlasmioAppearance(): GlassAppearance =
    when (this.material) {
        com.lladlam.melox.ui.settings.MeloXBottomBarMaterial.Ios27 ->
            GlassAppearance(
                liquidGlassEnabled = true,
                reduceTransparency = false,
                // ★ 2026-12-12：材质二级页的「液态玻璃扩散度」滑块。
                //   0f = Clear（清透）/ 0.5f = 库默认 / 1f = Tinted（浑浊）。
                glassDiffusion = MeloXSettingsRuntime.glassDiffusion,
            )
        // Liquid（旧存档）与 Frosted 一律映射到毛玻璃档（见 material 映射）。
        com.lladlam.melox.ui.settings.MeloXBottomBarMaterial.Liquid,
        com.lladlam.melox.ui.settings.MeloXBottomBarMaterial.Frosted ->
            GlassAppearance(liquidGlassEnabled = false, reduceTransparency = true)
    }

/**
 * 迷你栏静止态专用：毛玻璃材质档下，给 glasmio `GlassSurface` 的作用域 provide 一个
 * **真毛玻璃** appearance（采样背板 + 模糊、无折射）。
 *
 * 用 scope wrapper 承载 provide ⇒ 调用方把现成的 `GlassSurface(...)` 整体作为 `child` 传进来
 * 即可，⛔ 不动它那 50 行参数、不 fork 调用点（外科式）。
 * ⚠ 必须用 scope wrapper、不能用 `Modifier`：`CompositionLocalProvider` 只对其**组合内容**生效，
 *   包一个 `Modifier`（非 composable）读不到 ⇒ `GlassSurface` 仍走默认液态。
 *
 * 🔴 2026-12-06（用户：「毛玻璃是给想要毛玻璃观感 / 机型不支持折射准备的，别给毛玻璃加折射」
 *   + 「毛玻璃引擎也换成 glasmio，只要毛玻璃效果不变」）：
 *
 *   ### 为什么迷你栏静止态此前一直是液态
 *   `MeiloxMiniPlayer` 的 `GlassSurface` 读 `LocalGlassAppearance`，但它所在的
 *   `collapsedContent` 作用域**从未 provide** ⇒ 落到 glasmio 默认 `GlassAppearance()`
 *   （= 全光学液态）⇒ 用户看到的「毛玻璃模式下迷你栏静止仍液态」。
 *   （毛玻璃映射 `toGlasmioAppearance()` 只在 `MeloXGlasmioOfficialChrome` / 侧栏 provide，
 *     没覆盖迷你栏这个子树。）
 *
 *   ### 为什么不能直接复用 `toGlasmioAppearance()`（毛玻璃档）
 *   那个映射给毛玻璃档的是 `GlassAppearance(liquidGlassEnabled=false, reduceTransparency=true)`。
 *   反编译 glasmio 0.1.4 `GlassSurface` 字节码确认：
 *     · `usesBackdrop = !reduceTransparency`
 *     · `usesRefraction = liquidGlassEnabled && !reduceTransparency`
 *     · `reduceTransparency=true` ⇒ `usesBackdrop=false` ⇒ `navigationGlassBackgroundResolved`
 *       里走 `emptyBackdrop()`（偏移 366）⇒ **整条 backdrop 效果链（含 blur）被跳过** ⇒ 纯色白底。
 *   ⇒ 那个映射在 glasmio 上是「白底」而非毛玻璃（历史踩坑的真因，不是 glasmio 做不了毛玻璃）。
 *
 *   ### 本 wrapper 的正确毛玻璃档
 *   `GlassAppearance(liquidGlassEnabled=false, reduceTransparency=false)`：
 *     · `usesBackdrop = true`  ⇒ 采样背板 + 跑 blur 效果链（blur 恒执行）；
 *     · `usesRefraction = false` ⇒ 不挂 lens / 无折射。
 *   = **采样背板 + 模糊、无折射 = 纯毛玻璃**，正是毛玻璃档该有的观感。
 *   引擎统一到 glasmio（不引 kyant0），`GlassSurface` 的按压 / morph / bounds 全保留，
 *   不动结构 ⇒ 无外层套 Box 的白底 / 偏位风险。
 *
 *   ⚠ 液态档（Ios27）`appearance == null` ⇒ 不 provide ⇒ `GlassSurface` 走 glasmio 默认液态，
 *     与改动前**逐像素相同**，零回归风险。
 *
 *   ⛔ 未装机、未由用户判定通过前，本 wrapper 的观感是「待验证假设」。
 */
@Composable
fun MeloxMiniFrostedGlassScope(
    child: @Composable () -> Unit,
) {
    val appearance = when (MeloXSettingsRuntime.bottomBarMaterial.material) {
        // `.material` 已把旧存档 Liquid 归一成 Frosted（见 MeloXBottomBarMaterial.material），
        // 故运行期只会命中 Frosted / Ios27；⚠ Kotlin 仍要求 when 穷尽 ⇒ Liquid 归到 else（毛玻璃，同口径）。
        MeloXBottomBarMaterial.Frosted,
        MeloXBottomBarMaterial.Liquid,
        -> GlassAppearance(liquidGlassEnabled = false, reduceTransparency = false)
        MeloXBottomBarMaterial.Ios27 -> null
    }
    if (appearance != null) {
        CompositionLocalProvider(LocalGlassAppearance provides appearance) { child() }
    } else {
        child()
    }
}

/**
 * Glasmio 原生材质面板。材质完全由它的 `NavigationMaterialRecipe` 计算：
 * face 矩阵（抬黑场/压白场/提饱和）+ mip 金字塔模糊 + CASDF 顶高光 + 内阴影。
 *
 * [containerColor] 只在「背板未接线」时作为静态兜底底色；接线后容器色完全由
 * Glasmio 自己的 `LocalGlassColors.container` 提供（官方 token），⛔ 不要再传给
 * `GlassSurface.navigationSurfaceColor`（会关掉原生材质，见函数内注释）。
 *
 * ⚠ 需 SDK>=33（RuntimeShader/RenderEffect 光学）。清单已 overrideLibrary，
 *   调用方必须自行做版本闸门。
 */
@Composable
fun MeloXGlasmioGlassPanel(
    shape: Shape,
    containerColor: Color,
    modifier: Modifier = Modifier,
    backdrop: GlasmioBackdrop? = LocalGlasmioBackdrop.current,
    frostRadius: Dp? = null,
    /** 材质档算出来的开关；默认是 Glasmio 自己的默认值（= iOS 27 全光学）。 */
    appearance: GlassAppearance = GlassAppearance(),
    /** 非 null ⇒ 跳过整套原生光学（face/mip/CASDF 高光/折射），只留一次半透明色填充。 */
    navigationSurfaceColor: Color? = null,
    contentAlignment: Alignment = Alignment.Center,
    // ── ★★★ 2026-11-22（用户：「meilox 是有按压缩放和左右跟随移动的，你也加上，
    //        参考 meilox 实现，不然容易出 bug」）── GlassSurface 的**按压缩放/左右跟随**四件套。
    //
    //   meilox 原文（`MiniPlayer.kt:249-253`、`LandscapeMiniPlayer.kt:115-116`）：
    //     onVisualBoundsChanged = { bounds, light -> sheet?.updateMiniPressHighlight(bounds, light) }
    //     cancelPressFeedback  = transitioning / sheetTransitioning
    //     pressHighlight       = { sheet?.collapsedPressHighlight }
    //     morphProgress        = contentProgress
    //     morphVerticalTravel  = MiniPlayerInlineVerticalTravel
    //
    //   ⛔ 这四个参数**必须走库内部的 `DampedDragAnimation`**，不要自己拿 `graphicsLayer`
    //     写缩放（历史教训：自写的 sx/sy 与稳态不一致 ⇒ 文字偏 7px、按钮偏 6px，
    //     方向相反 = 1.3% 缩放差，就是用户反复报的「一动位置就不一样」）。
    //     库内部版自带：press 弹簧 / 释放弹簧 / 速度继承 / 左右跟手 value 通道，
    //     并且**和玻璃是同一个节点** ⇒ 玻璃、文字、按钮不可能各走各的。
    /** 转场期 = true ⇒ 取消按压反馈（meilox `cancelPressFeedback`）。 */
    cancelPressFeedback: Boolean = false,
    /** 按压高亮的外部接管源（转场期用 collapse 收缩值）。null ⇒ 库内部自管。 */
    pressHighlight: (() -> GlassPressHighlight?)? = null,
    /** 形态进度：驱动迷你栏内容随容器让位的缩放。null ⇒ 不参与 morph。 */
    morphProgress: State<Float>? = null,
    /** morph 期的纵向行程（dp）。meilox `MiniPlayerInlineVerticalTravel`。 */
    morphVerticalTravel: Dp = 0.dp,
    /** 玻璃视觉包围盒回调（供外部把 press 高光坐标喂给 sheet）。 */
    onVisualBoundsChanged: ((Rect, GlassPressHighlight) -> Unit)? = null,
    /**
     * ★★★ 2026-11-23（对齐 meilox `MiniPlayer.kt:255`）：**点击入口**。
     *
     * GlassSurface 只有在 `onClick != null` 时才挂内部手势
     * （`interactiveHighlight.gestureModifier`），而按压缩放/左右跟随
     * （`applyGlassDragScale`）恰恰由这份 `pressProgress/offset` 驱动 ——
     * **不挂 onClick 就没有按压缩放**。meilox 的迷你栏就是
     * `GlassSurface(onClick = { sheet.prepareTransition(); onClick() })`，
     * 点击与按压同源，按压反馈作用于「玻璃 + content slot 内容」同一节点。
     */
    onClick: (() -> Unit)? = null,
    /** 同 GlassSurface：`enabled=false` 时无点击/按压。默认 true。 */
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit = {},
) {
    // 🔴🔴 2026-11-11：Glasmio 的材质配方由它自己的 CompositionLocal 决定：
    //   LocalGlassColors（container token / 明暗档）、LocalGlassAppearance（是否采样背板）、
    //   LocalGlassBackdrop + LocalBlurBackdrop（GlasmioBackdropProvider 提供，默认值会直接
    //   error("Glass controls must be hosted by ...")）。缺任何一个 ⇒ 走叠色降级或崩溃。
    //   ⇒ 这里按 Glasmio 官方 GlasmioNavigationScaffold 的做法补齐整套环境。
    // 🔴 2026-11-15（恢复底栏变色）：与 `MeloXGlasmioOfficialChrome` 同源修复 ——
    //   迷你栏玻璃颜色原本只吃系统主题，不随 `bottomBarTone`（背景采样明暗）变。
    //   ⇒ 亮/暗两套 GlassColors 之间按 tone 插值（未 Provide 时退回系统主题二值）。
    val isDark = isMeloXDarkTheme()
    val tone = bottomBarTone()
    val glassColors = remember(isDark, tone) {
        val light = defaultGlassColors(false)
        val dark = defaultGlassColors(true)
        val d = tone.coerceIn(0f, 1f)
        if (d <= 0f) light else if (d >= 1f) dark else light.copy(
            isDark = dark.isDark,
            accent = colorLerp(light.accent, dark.accent, d),
            content = colorLerp(light.content, dark.content, d),
            secondaryContent = colorLerp(light.secondaryContent, dark.secondaryContent, d),
            container = colorLerp(light.container, dark.container, d),
            prominentContainer = colorLerp(light.prominentContainer, dark.prominentContainer, d),
            subtleStroke = colorLerp(light.subtleStroke, dark.subtleStroke, d),
            groupedBackground = colorLerp(light.groupedBackground, dark.groupedBackground, d),
            elevatedBackground = colorLerp(light.elevatedBackground, dark.elevatedBackground, d),
            separator = colorLerp(light.separator, dark.separator, d),
            tertiaryContent = colorLerp(light.tertiaryContent, dark.tertiaryContent, d),
            destructive = colorLerp(light.destructive, dark.destructive, d),
        )
    }
    CompositionLocalProvider(
        LocalGlassColors provides glassColors,
        LocalGlassAppearance provides appearance,
    ) {
        Box(modifier = modifier, contentAlignment = contentAlignment) {
            if (backdrop != null) {
                GlasmioBackdropProvider(backdrop) {
                    GlassSurface(
                        modifier = Modifier.matchParentSize(),
                        // 🔴 官方底栏（GlasmioNavigationScaffold / BottomNavigationContact）
                        //   **不传** navigationSurfaceColor。GlassSurface 内部：
                        //     navigationMaterial = (material != null || emphasis == Prominent ||
                        //       navigationSurfaceColor == null) && sampleBackdrop && usesBackdrop
                        //   传非 null ⇒ navigationMaterial = false ⇒ 整套原生光学
                        //   （face 矩阵 + mip 金字塔 + CASDF 边缘高光 + 折射）被跳过，
                        //   只剩 sourceMaterialPaint 里的一次 drawRect(半透明色) ——
                        //   就是「灰/白涂层、没有 gla 那种感觉」的根因。
                        //   容器色改由 LocalGlassColors.container 提供（官方 token：
                        //   浅 #F8F8FA@0.64 / 深 #1C1C1E@0.54）。
                        backdrop = backdrop,
                        shape = shape,
                        style = GlassSurfaceStyle.Navigation,
                        emphasis = GlassEmphasis.Regular,
                        material = null,
                        frostRadius = frostRadius,
                        navigationSurfaceColor = navigationSurfaceColor,
                        // ★★★ 2026-11-22：meilox 的**按压缩放 + 左右跟随**四件套（见参数 KDoc）。
                        //   ⛔ 只在调用方显式给了才传（用 if/else 保持默认重载），
                        //     避免把 `null` 当成"覆盖默认值"改变其它调用点的行为。
                        onVisualBoundsChanged = if (onVisualBoundsChanged != null) {
                            { bounds: Rect, light: GlassPressHighlight ->
                                onVisualBoundsChanged(bounds, light)
                            }
                        } else null,
                        cancelPressFeedback = cancelPressFeedback,
                        pressHighlight = pressHighlight,
                        morphProgress = morphProgress,
                        morphVerticalTravel = morphVerticalTravel,
                        // ★★★ 2026-11-23（对齐 meilox）：点击 + 可用性透传。
                        //   `onClick != null` ⇒ GlassSurface 挂上手势与内部按压动画
                        //   （`applyGlassDragScale`），玻璃与 content 同节点缩放。
                        onClick = onClick,
                        enabled = enabled,
                        // 🔴🔴 2026-11-22（用户：「你根本没有采用 meilox 的方案」）——
                        //   **内容放进 GlassSurface 的 content slot**（meilox `MiniPlayer.kt:260`
                        //   的 Row 就是 GlassSurface 的尾参）。GlassSurface 的按压缩放
                        //   `applyGlassDragScale` 作用于**它这一层**的 graphicsLayer ⇒
                        //   玻璃与 content slot 里的内容**一起缩放/跟手**，天然同步。
                        //   ⛔ 之前的 `content()` 在外层 Box（GlassSurface 之外）⇒
                        //   只有玻璃缩放、内容不动 —— 用户看到的「文字控件左右移回归，
                        //   玻璃不跟随」。
                        content = content,
                    )
                }
            } else {
                // 未接线时给一个中性底，避免完全透明（调试期能看见位置）。
                Box(
                    Modifier
                        .matchParentSize()
                        .background(color = containerColor, shape = shape)
                ) {
                    content()
                }
            }
        }
    }
}
