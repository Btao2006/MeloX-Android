package com.lladlam.melox.ui.player

import androidx.compose.ui.unit.dp
import com.lladlam.melox.ui.glass.glasmio.MeloXNavCompactHeight

/**
 * # 迷你栏尺寸常量
 *
 * ## 与 meilox 的对应关系（含一处**结构性差异**，务必先读）
 *
 * meilox（`MeiloX-ref .../MiniPlayer.kt:98-116`）的收缩内边距公式是：
 * ```
 * horizontalPadding = BottomBarHorizontalPadding + (Inline − BottomBar) × progress
 * ```
 * 其中 `BottomBarHorizontalPadding` 与**底栏自己的水平边距是同一个值**（20dp），
 * 所以"展开态迷你栏 == 底栏宽度"天然成立（digest 记作"天然对齐的关键"）。
 *
 * 本项目（melox）的拓扑不同：
 * ```
 * 迷你栏外层固定带 Modifier.padding(horizontal = MeloXChromeHorizontalMargin)
 *   ↑ 这份边距就是底栏自己的 MeloXChromeHorizontalMargin（MeloXGlasmioOfficialChrome.kt，
 *     现 16dp，与底栏同一个值、永久同源）
 * ⇒ 基础边距已经由**外层**提供，组件内 BottomBarHorizontalPadding 必须为 0，
 *   否则会叠加成 2×margin、迷你栏比底栏窄。
 * ```
 * 因此本项目等价公式为（margin = MeloXChromeHorizontalMargin）：
 * ```
 * 总边距 = margin(外层) + Inline × progress
 *   progress=0 ⇒ margin dp   ⇒ 宽度 360−2×margin == 底栏 ✓
 *   progress=1 ⇒ margin + 69 ⇒ 收缩态（两侧圆-栏间距随 margin 平移不变）✓
 * ```
 *
 * ## 收缩态宽度与两侧间距的推导（真机探针实测锚定）
 *
 * ```
 * 屏宽                    = 360dp（1440px @ density 4）
 * 收缩态圆钮直径          = CompactBottomControlSize = 48dp（glasmio GlassBottomBar.kt:124）
 * 左圆钮占据              = 12 .. 60dp
 * 右圆钮占据              = 300 .. 348dp
 *
 * 探针实测（adb logcat -s MXWIDTH，p=1.0）：
 *   parent=336dp  pad=54.50dp  child(placeable)=227dp  W(layout)=336dp
 * ⇒ 玻璃宽度 = 336 − 2·pad，且
 *   gapLeft  = (12 + pad) − 60 = pad − 48
 *   gapRight = 300 − (12 + 336 − pad) = pad − 48
 * ⇒ **两侧间距恒等**（同一个 pad 决定，结构性对称），且 gap = pad − 48
 * ```
 * 目标 [MiniPlayerCompactGap] = 10dp（2026-12-10 用户口径："到两边圆严格 10dp，两边相等"）
 * ⇒ `Inline = 48 + 10 = 58dp` ⇒ 玻璃 204dp、两侧间距各 10dp。
 *
 * ⚠ 历史教训：182/196/224/304/336 那一串值全是"看截图估宽度再反推 padding"，
 *   被背景干扰的像素测量误导过多次。**间距与 padding 的线性关系才是唯一依据**。
 */

/**
 * 展开态**组件内**水平内边距。
 *
 * ⚠ 必须为 0：基础 12dp 由外层 `Modifier.padding(horizontal = 12.dp)` 提供
 *   （= 底栏 `MeloXChromeHorizontalMargin`）。改成非 0 会叠加、迷你栏比底栏窄。
 */
internal val BottomBarHorizontalPadding = 0.dp

/**
 * 展开态迷你栏高度 = **44dp**（meilox `Dimensions.kt:58` 原值）。
 *
 * 🔴 2026-11-30 12:5x（用户：「迷你收缩的回弹动画没有以前的感觉了，去找 meilox 修」）：
 *   之前这里是 48dp、且 [MiniPlayerInlineHeight] 也写成 48dp ⇒ 插值两端相同，
 *   收缩时**高度完全不变化**，meilox 那个「44 → 圆钮直径」的膨胀就没有了。
 *   现在恢复 meilox 口径：展开 44dp → 收缩 [MiniPlayerInlineHeight]。
 */
internal val MiniPlayerHeight = 44.dp

/**
 * 收缩态高度 = **圆钮直径**（引用真源 [MeloXNavCompactHeight]，= 48dp）。
 *
 * 🔴 2026-12-10（用户：「加固迷你栏收缩态与两圆的对齐，别换机就破」）：
 *   照 meilox `Dimensions.kt:60`：`MiniPlayerInlineHeight = CompactBottomControlSize`
 *   —— **引用圆钮直径真源，不写死 48dp**。⇒ 收缩态迷你栏高度**严格 == 圆钮直径**，
 *   改圆钮尺寸（`MeloXNavCompactHeight`）时迷你栏高度自动联动，换机/换尺寸都不破对齐。
 *
 * 🔴 2026-11-30 12:5x（用户：「迷你收缩的回弹动画没有以前的感觉了，去找 meilox 修」）：
 *   之前 [MiniPlayerHeight] 与本值都写成 48dp ⇒ 插值两端相同，收缩时**高度完全不变化**，
 *   meilox 那个「44 → 圆钮直径」的膨胀就没有了。现恢复 meilox 口径：展开 44dp → 收缩本值。
 *   ⚠ [MiniPlayerHeight] 与本值的差值（4dp）**是动画本体**，别抹成 0（抹平后回弹没膨胀感）。
 */
internal val MiniPlayerInlineHeight = MeloXNavCompactHeight

/** 收缩态迷你栏与每个圆钮之间的目标间距（2026-12-10 用户指定严格 10dp，两边相等）。 */
internal val MiniPlayerCompactGap = 10.dp

/** 收缩态圆钮直径（引用真源 [MeloXNavCompactHeight]，= glasmio `CompactBottomControlSize`）。 */
private val CompactButtonDiameter = MeloXNavCompactHeight

/**
 * 收缩态迷你栏**在父层 [MeloXChromeHorizontalMargin] 基础边距之上**追加的内缩量。
 *
 * 🔴 2026-12-10（用户：「收缩态迷你栏拉长，到两边圆的间距严格 10dp」）：
 *   由探针恒等式 `gap = pad − CompactButtonDiameter`（见本文件头部推导，:46），
 *   要 gap = [MiniPlayerCompactGap] = 10dp ⇒ pad = 48 + 10 = **58dp**。
 *   即 `MiniPlayerInlineHorizontalPadding = CompactButtonDiameter + MiniPlayerCompactGap`。
 *
 *   ⚠ 这**推翻了** 12-02「照抄 meilox 语义」的 `(62+48)/2 + 14 = 69dp`（gap=21dp，与
 *     meilox 一致）。用户明确要 10dp 而非 meilox 的 21dp，故改为直接锚定目标 gap。
 *   收缩态玻璃宽 = 360 − 2×margin(20) − 2×58 = 204dp（改前 244dp），两侧各缩进、贴近圆。
 *   展开态不受影响：内缩由 `lerp(0, 本值, progress)` 收到 0 ⇒ 玻璃宽 = 屏宽 − 2×margin。
 */
internal val MiniPlayerInlineHorizontalPadding =
    CompactButtonDiameter + MiniPlayerCompactGap

/**
 * 收缩态垂直下沉量 = **63dp**（meilox `MiniPlayerInlineVerticalTravel` 真值，真机已验证对齐）。
 *
 * 🔴🔴🔴 2026-12-10（用户真机扫值定案：sink=63 严格对齐两圆）：
 *   之前照 meilox `Dimensions.kt:63-64` 的公式**代入本地常量**算：
 *   ```
 *   62/2 + 8 + 44 − 48/2 = 31 + 8 + 44 − 24 = 59dp   ← 实际算出来是 59，注释却写 63（算错）
 *   ```
 *   59 ≠ meilox 的 63 ⇒ 收缩态迷你栏比两圆**高 4dp（偏上）**，正是用户反复报的「收缩态又偏上」。
 *   根因：meilox 公式里的 `NavigationBarSurfaceHeight`（=70dp）与我们 `MeloXNavExpandedHeight`（=62dp）
 *   **不是同一个量**，直接代入不成立。
 *   ⇒ 真机标定：**63dp 严格对齐**，与本值直接写死一致。
 *   ⚠ 本常量同时作 `GlassSurface` 的 `morphVerticalTravel`，两处消费同一 63dp。
 */
internal val MiniPlayerInlineVerticalTravel = 63.dp

internal val MiniPlayerArtworkCornerRadius = 5.dp
