/*
 * port/glasmio：Glasmio 官方整套液态底栏（Apache-2.0）移植。
 *
 * 用户口径（2026-11-11 最终裁定）：
 *   · 图标 = MeloX 的数值（MeloX 自己的 sf_pro_vf 字形）
 *   · 容器高度 = MeloX 的数值（ChromeExpandedSize=57dp ↔ ChromeCompactSize=46dp）
 *   · 其它一切 = Glasmio 的效果：液态玻璃材质、选中水珠、上滑收缩（胶囊↔圆球 morph）、
 *     按压放大（GlasmioIconButton 的 pressedScale）、靠近融球（BottomNavigationContact SDF 场）。
 *
 * 为什么是「整套」而不是逐块贴 GlassSurface：
 *   Gla 的「靠近融球」不是某一块控件自己的圆角/高光，而是 BottomNavigationContact
 *   把 nav 胶囊与 trailing 圆球注册成两个 member，由 NavigationNativeUnion 在共享
 *   SDF 场里算出的**一条联合轮廓**。逐块拼接永远拿不到这个效果。
 *
 * 图标怎么变成 MeloX 的（关键）：
 *   官方 `GlasmioNavigationBar` 用 `SfIcon(symbol = item.symbol)` 画图标，而 `SfIcon`
 *   的渲染路径是：`LocalGlasmioSymbolTypeface` 给定字体 + codepoint 在该字体里存在 ⇒
 *   原生画该字形；否则才 fallback 到 Material。MeloX 的 `sf_pro_vf.ttf` 与 Glasmio 的
 *   `SfSymbol` 码位 1:1 对得上（house 0x10039E / safari 0x1003AC / music.note.list
 *   0x10046C / gear 0x10035F / magnifyingglass 0x1002AB 全在 MeloX 字体里）。
 *   ⇒ 只把 MeloX 字体喂给 `LocalGlasmioSymbolTypeface`，图标就是 MeloX 原生字形，
 *     嵌在玻璃里、随 morph 同步、不浮，且选中/按压 tint 全由官方接管。
 *   ⚠ 不引 glasmio-scaffold artifact：它的 POM 会拖进 navigation3 1.2 / miuix 0.9.3 /
 *     activity-compose 1.13 / Compose BOM 2026.09，与 MeloX 的矩阵冲突面太大。
 */

package com.lladlam.melox.ui.glass.glasmio

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Density
import io.github.neoruaa.glasmio.glass.liquidContactShape
import io.github.neoruaa.glasmio.glass.LiquidContactCapsule
import io.github.neoruaa.glasmio.glass.LiquidContactShape
import com.lladlam.melox.ui.player.LocalMeloXEmbeddedMiniGlass
import com.lladlam.melox.ui.player.MiniPlayerHeight
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import android.os.Build
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.graphics.lerp as colorLerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lladlam.melox.ui.AppTab
import com.lladlam.melox.ui.glass.MeloSfTypefaceCache
import com.lladlam.melox.ui.glass.bottomBarTone
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.BottomControlContact
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.LocalBottomControlContact
import io.github.neoruaa.glasmio.glass.LocalBottomControlContactMemberActive
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop as GlasmioBackdrop
import io.github.neoruaa.glasmio.icons.GlasmioIconProvider
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import io.github.neoruaa.glasmio.ui.GlasmioTabBar
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────────────────────
// MeloX 原生底栏几何（对齐 MeloXApp.kt 的 ChromeExpandedSize / ChromeCompactSize）
// ─────────────────────────────────────────────────────────────────────────────
// 🔴🔴 2026-11-11 第十三轮（用户：「tab 图标怎么给我一种被纵向拉长的感觉」）——
//   展开高**必须**等于库的 `NavigationBarSurfaceHeight`（62dp），否则整条底栏被
//   纵向拉伸 8.8%。之前写 57dp，根因链是这样的：
//     GlassBottomBar.kt:329  `expandedHeightPx = NavigationBarSurfaceHeight.toPx()`  ← 库内常量 62dp
//     GlassBottomBar.kt:343  `visualSize.height = lerp(expandedHeightPx, compactWidthPx, p)`
//     GlassBottomBar.kt:322  的 `modifier.height(NavigationBarSurfaceHeight)` 只是 preferred
//                            ⇒ 我们父约束给 57dp 时它被 constrain 成 57dp
//     GlassBottomBar.kt:515  `scaleY = visualSize.height / size.height` = 62 / 57 = **1.088**
//     GlassBottomBar.kt:516  `scaleX = fullWidth / fullWidth` = 1.0（宽度没有差）
//   ⇒ 这是**非等比** graphicsLayer，作用于整条底栏（玻璃 + 图标 + 文字），
//     所以每个字形都被纵向拉长约 8.8%。真机截图实测（1440×3168）印证：
//       safari 92×98 (h/w 1.065)｜music.note.list 91×98 (1.077)｜gear 79×86 (1.089)
//     而字体里这三个字形本身 h/w 分别是 1.000 / 0.984 / 0.998 —— 差的那截正是这 8.8%。
//   取 62dp 后：layoutSize.height == visualSize.height == lerp(62, 46, p) 全程相等
//   ⇒ scaleY 恒等于 1，零拉伸。代价是底栏比原来高 5dp（= 库的官方高度，也是
//   glasmio 原版的真实尺寸，观感更接近官方）。
//   ⚠ 不要再用别的办法"压回 57dp"：外层补一层 scaleY = 57/62 虽然能抵消拉伸，
//     但会把玻璃胶囊纵向压扁 8.8%（圆角纵向半径 28.5 → 26），得不偿失。
// 🔴🔴 2026-12-02（用户：「收缩圆对齐 meilox」）：这两个值改成 **internal**，
//   调用方 `MeloXApp` 直接引用它们，⛔ 不要再写字面量。
//   之前 `MeloXApp:2749` 硬编码了 `else 46.dp` 覆盖掉这里的 48 ⇒ 改组件默认值毫无效果
//   （真机几何日志实测 compactSize=46dp）。同一个尺寸在三处各写一份 = 必然对不上。
internal val MeloXNavExpandedHeight = 62.dp
internal val MeloXNavCompactHeight = 48.dp

/**
 * 底栏收缩态的下边距（= meilox `Dimensions.kt:54 NavigationBarBottomMargin`）。
 *
 * 🔴 2026-12-10（用户：「加固迷你栏收缩态与两圆的对齐，别换机就破」）：
 *   这个 8dp 同时是两件事的**同一来源**（对齐 meilox：它俩本来就是一个值）：
 *     · 底栏/迷你栏收缩态整体上移的 chrome 补偿量（历史 11-28 的「上移 8dp」）；
 *     · 迷你栏垂直下沉公式 `MiniPlayerInlineVerticalTravel` 里的 `+ bottomMargin` 项
 *       （`MeiloxMiniPlayerDims.kt`）。
 *   ⇒ 改它一处，chrome 上移与迷你栏下沉同步联动，垂直中心对齐不脱节。
 */
internal val MeloXNavBarBottomMargin = 8.dp

/**
 * 🔴 2026-12-14（用户：「底部 tab 再上移一点」——澄清后指**横屏顶部**那条 tab 胶囊）：
 *   横屏顶部 tab 栏距状态栏栏的上留白（`MeloXApp` 里 `.windowInsetsPadding(stableStatusBarsInsets())`
 *   之后的 `top` padding）。
 *
 * ⛔ **不要改 `MeloXNavBarBottomMargin` 来实现**：那个 8dp 同时驱动底栏/迷你栏收缩态上移补偿
 *   与迷你栏下沉公式（见上），动它会连带底部 chrome 全部上移。顶部 tab 单独一个值。
 *   原 8dp → 2dp（上移 6dp）。
 */
internal val MeloXTopTabBarTopGap = 2.dp

/**
 * 底栏 + 迷你栏的左右基础边距（**唯一来源**）。
 *
 * 🔴🔴 2026-12-02（用户：「展开态还是原来的细长效果」+「我们明显比 meilox 细」）：
 *   12dp → **20dp**，对齐 meilox 的 `BottomBarHorizontalPadding`（`Dimensions.kt:56`）。
 *   实测（iQOO 1440×3168，屏宽 360dp）：改前我方迷你栏占屏宽 92.6%、meilox 87.8%；
 *   两边高度都是 43dp 左右 ⇒ 同样高度下我们更宽，观感就是「细长」。
 *   改后 = 屏宽 − 2×20dp，与 meilox 逐像素同宽。
 * ⚠ 这个值同时是：nav 胶囊的左右边距、迷你栏的父层基础边距、
 *   `MiniPlayerInlineHorizontalPadding` 推导里被减掉的那一份。改它三处一起动。
 *
 * 🔴🔴 2026-12-09（用户拍板）：12dp → 20dp → 16dp → **20dp（当前口径）**。
 *   本值是「底栏左右间距」与「迷你栏宽度」的**同一来源**，二者绑死、天然对齐：
 *     · 底栏胶囊左右边距 = 本值；
 *     · 竖屏内嵌迷你栏玻璃宽 = 屏宽 − 2×本值。
 *   用户要求：**底栏与迷你栏距屏幕左右间距 = 20dp，且两者对齐** ⇒ 共用本值即自动对齐。
 *   ⚠ 历史：12-02 曾定为 20dp；12-09 先改 16dp、随即改回 20dp（用户最终口径）。
 *     底栏与迷你栏永远只改这一个值，不要在两处各写一个数。
 */
internal val MeloXChromeHorizontalMargin = 20.dp
private val MeloXChromeSearchGap = 7.dp
// 🔴 2026-11-13（用户：「迷你栏位置调上一点，现在太靠底栏了，间距跟之前 kyant0 版本一样」）：
//   kyant0 时代 lift = `lerpDp(72.dp, 0.dp)` + 额外 `y = -3.dp - miniLift` ⇒ 落点 75dp。
//   现在 glasmio 分支写 66dp ⇒ 迷你栏比 kyant0 时代低了 9dp（视觉上贴着底栏圆球）。
//   ⇒ 66 → 75dp，垂直手感回到 kyant0 版。
private val MeloXMiniLift = 79.dp
/**
 * 收缩态：迷你栏底边相对 chrome 容器底的静态让位（8dp）。
 *
 * 🔴🔴 2026-11-30（真机逐帧实测，替代上一版的**闭环自反馈**）：
 *   上一版在 `onGloballyPositioned` 里读「迷你栏底 vs 左圆玻璃底」的差值并累加
 *   `bottomAlignPx` 回写 offset。实测它**永不收敛**（4 帧一循环）：
 *     ba: −22.25 → −22.50 → −22.75 → −22.00 → −22.25 …
 *     顶边: −22 → −22 → −22 → −23 → −22 …
 *   原因是 offset 用 `roundToInt()` 量化、而补偿按浮点全量累加，两者在 0.25px
 *   量级上互相追不上；`> 0.2px` 的写入阈值恰好卡在循环振幅内 ⇒ **每帧都写 state**，
 *   每帧重排整段耦合子树（玻璃 + SDF 桥 + 迷你栏），收缩过程中持续掉帧、落定后
 *   仍在抖 —— 就是用户报的「乱弹」。
 *   ⇒ 改回**静态常量**：稳定态实测差 22.25px = 8.09dp（density 2.75），即 8dp，
 *     与 chrome 容器底部那圈 8dp 呼吸一致。零反馈 ⇒ 零振荡。
 */
// 🔴🔴 2026-12-10（mini 搬进 embed 槽后，收缩态垂直对齐重标定）：
//   旧值 8dp 是「sheet-based 迷你栏」的相对让位。搬进 embed 后，迷你栏与两圆
//   都在**同一个** `BoxWithConstraints` 里 `.align(BottomStart/BottomCenter)` 底对齐
//   ⇒ 若再叠 8dp 上抬，收缩态迷你栏中心会比两圆高 8dp（真机实测：迷你栏中心
//   y≈956 vs 圆中心 y≈979，差 23px = 8.4dp，正是这个 lift）。
//   ⇒ 收缩态 lift 归 0：mini 与两圆底对齐、中心同高（差 <1dp），这才是 meilox 的
//   「同一容器结构对齐」。展开态仍用 [MeloXMiniLift]=79dp 抬到 dock 之上。
private val MeloXMiniCompactLift = 0.dp

/**
 * 🔴 2026-11-15（用户：「关闭分屏模式后，迷你栏和底栏连在一起」、
 *   「横屏不分栏只保留一条栏，不要分开、不要搞这么长」）：
 * 横屏 + 关分屏（`!split`）连体模式下，**左侧导航胶囊段**的固定宽度。
 * 5 个 tab（搜索并入）平分 ≈ 60dp/tab；与迷你栏段加起来整条 ≈ 540dp，居中。
 * ⛔ 不再 `maxW − miniWidth` 铺满全屏（用户：「还搞这么长」）。
 */
private val MeloXUnifiedNavWidth = 300.dp

/**
 * 🔴 2026-11-15（用户：「关闭分屏模式后，迷你栏和底栏连在一起」）：
 * 横屏 + 关分屏（`!split`）的**连体模式**下，迷你栏坐在底栏同排右侧的宽度。
 * 240dp 足以放下：封面 40dp + 歌名区 + 控制钮。
 */
private val MeloXUnifiedMiniWidth = 240.dp

/**
 * 融球桥侧的 mini 按压缩放真值持有者（绘制阶段写、绘制阶段读，零重组）。
 * `MeloXIOSMiniPlayer` 的玻璃层每帧写入（与所见玻璃同一个 `miniBarPress.scale` 源）。
 */
internal val MeloXMiniBarPressScaleState = androidx.compose.runtime.mutableFloatStateOf(1f)

/**
 * mini 落位判据：抬起量小于这个值才允许出颈。
 * mini 悬空时与左圆/右圆差一个台阶，任何融合算法都会沿台阶鼓出多余的料。
 * 8dp ≈ 收缩进度最后 12%，正好是 mini 从"还飘着"到"插进两圆之间"的那一小段。
 */

// ─────────────────────────────────────────────────────────────────────────────
// 1. 上滑缩小：官方 UIKit 收缩弹簧（1:1 from GlasmioNavigationScrollState.kt）
// ─────────────────────────────────────────────────────────────────────────────

/** UIKit 恢复值：ζ=.8 / response=.3s；Compose retarget 时保留当前速度。 */
private fun nativeNavigationSpring(response: Float) = spring<Float>(
    dampingRatio = .8f,
    stiffness = ((2.0 * PI / response) * (2.0 * PI / response)).toFloat(),
    visibilityThreshold = .0001f,
)

/**
 * 「上滑缩小」的**唯一弹簧**（液态档与毛玻璃档共用）。
 *
 * 🔴 2026-12-13（用户：「弄底栏的上滑动效…按照液态玻璃模式来对齐」）：
 *   毛玻璃档的老引擎（`MeloXApp` 的 `rawProgress`）原先用 `BottomBarCollapseSpec` /
 *   `BottomBarExpandSpec`（bounce .245 / .300、stiffness 250，过冲 4.6%），
 *   而液态档是 UIKit 的 ζ=.8 / response=.3（过冲 1.5%）⇒ 同一手势两档「弹」的程度不同。
 *   ⇒ 把这条弹簧提成 `internal` 供老引擎直接引用。
 *   ⛔ 不要在 `MeloXApp` 里另写一份 `spring(ζ, stiffness)` —— 两档一旦各写一套，
 *     以后调手感必然只改到一档（本项目已经为此返工多次）。
 */
internal fun meloXGlasmioNavSpring(response: Float = .3f) = nativeNavigationSpring(response)

/**
 * 「上滑缩小」的进度。MeloX 已有 `tabBarMinimizeConnection` 负责判定手势方向
 * （上滑累计 18px → minimized=true，反向 → false），这里只把二值端点接到
 * Glasmio 的原生弹簧上，让胶囊→圆球 morph 用的是官方那条时间曲线。
 */
@Composable
fun rememberMeloXGlasmioCompactProgress(minimized: Boolean): State<Float> =
    animateFloatAsState(
        targetValue = if (minimized) 1f else 0f,
        animationSpec = nativeNavigationSpring(response = .3f),
        label = "GlasmioNavigationCompact",
    )

/**
 * 滚动中 5% 整体缩放提示的**组合期同步直驱**（2026-12-10，对标 meilox `MeiloXNavigationScrollState.kt:271`）。
 *
 * 🔴🔴🔴 2026-12-10（用户：「上拉一点、迷你栏和底栏收缩有延迟不跟手」）——
 *   本函数 2026-11-29 那版把「跟手值 → 弹簧目标」搬到 `snapshotFlow` + `collectLatest` +
 *   `Animatable.animateTo` 的**异步协程链**里，目的是治整树重组（见下方保留的权衡记录）。
 *   但那条链**每一帧**都要走：snapshotFlow 发射 → distinctUntilChanged → collectLatest 取消
 *   上一段 → **协程调度** → animateTo。快滑时 target 逐帧变，每帧都多一拍协程调度延迟 ⇒
 *   弹簧追不上手指，肉眼就是「缩放延迟、不跟手」。meilox 原版是**组合期同步**的
 *   `animateFloatAsState(target = if (interior) state.progress else 0f)`，没有这层协程跳，
 *   target 每帧同步更新 ⇒ 跟手。
 *
 * 改法：恢复组合期同步直驱，但把连续 progress 的读取**隔离进一个专用小 composable**
 *   [GlasmioScrollHintSync] —— 读 `source.value` / `tracking.value` 的作用域只有这个小节点，
 *   滚动帧只重组它，**不会**重跑 `MeloXApp` 的 `SharedTransitionLayout` 内容 lambda 或
 *   chrome 的 `BoxWithConstraints` 子组合（11-29 要治的整树重组依然成立）。
 *   调用方（MeloXApp）持有的是稳定的 `State<Float>` 引用，滚动不触发调用方 body 重组；
 *   消费端（底栏 `glasmioNavigationScrollHint` / 迷你栏 `miniPlayerChromeHint`）都在
 *   **绘制期** `graphicsLayer` 里读它 ⇒ 零重组。
 *
 * 视觉与 11-29 版逐字等价：target / 三档 response 计算一字未改；`animateFloatAsState`
 *   与 `Animatable.animateTo` 换目标时同样**沿用当前速度**（同一条 spring retarget 语义），
 *   只是去掉了协程调度那一拍。
 *
 * @param source 连续的滚动进度（0..1，逐帧变化）；null = 恒 0。
 * @param enabled false ⇒ 提示恒 0（unified 连体模式：没有收缩动作，不需要提示）。
 */
@Composable
internal fun rememberGlasmioScrollHint(
    source: State<Float>?,
    /**
     * 手指是否还在屏幕上（= meilox `MeiloXNavigationScrollState.isTracking`）。
     * 只影响弹簧档位；在隔离小 composable 内读取，不给调用方增加逐帧重组。
     */
    tracking: State<Boolean>? = null,
    enabled: Boolean = true,
): State<Float> = GlasmioScrollHintSync(source, tracking, enabled)

/**
 * [rememberGlasmioScrollHint] 的隔离驱动节点：唯一读连续 `source` / `tracking` 的地方。
 * 独立成 @Composable ⇒ 连续 progress 的组合期读取只重组这个小子树，不外溢到调用方。
 */
@Composable
private fun GlasmioScrollHintSync(
    source: State<Float>?,
    tracking: State<Boolean>?,
    enabled: Boolean,
): State<Float> {
    val interiorTarget = source?.value?.coerceIn(0f, 1f)
    // meilox 判据（`MeiloXNavigationScrollState.kt:270`）：progress ∈ (0,1) 才算 interior。
    val interior = interiorTarget != null && enabled && interiorTarget > 0f && interiorTarget < 1f
    val trackingNow = tracking?.value == true
    return animateFloatAsState(
        targetValue = if (interior) interiorTarget else 0f,
        // 🔴 meilox 三档（同文件 :274）：
        //   非 interior → .3；interior + 跟手 → .1；interior + 松手（惯性中）→ .5。
        animationSpec = nativeNavigationSpring(
            response = if (!interior) .3f else if (trackingNow) .1f else .5f,
        ),
        label = "GlasmioScrollHint",
    )
}

/** 滚动中 5% 的整体缩放提示（1:1 from GlasmioNavigationScrollState.kt:274-286）。 */
fun Modifier.glasmioNavigationScrollHint(progress: State<Float>): Modifier =
    glasmioNavigationScrollHint(progress) { TransformOrigin.Center }

fun Modifier.glasmioNavigationScrollHint(
    progress: State<Float>,
    pivot: androidx.compose.ui.graphics.GraphicsLayerScope.() -> TransformOrigin,
): Modifier = graphicsLayer {
    val scale = 1f - .05f * progress.value
    scaleX = scale
    scaleY = scale
    transformOrigin = pivot()
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. 靠近融球：官方 WithTrailingItem + FloatingNavigationControl
//    （1:1 from GlasmioFloatingSearch.kt:339-525，几何换成 MeloX 尺寸）
// ─────────────────────────────────────────────────────────────────────────────

/**
 * 一个 nav 胶囊 + 一颗独立 trailing 圆球，同处 [BottomNavigationContact] 的
 * 共享 SDF 场里。两块玻璃靠近时由 NavigationNativeUnion 合成**一条**液态轮廓。
 *
 * 🔴 2026-11-15（MeloX fork）：[trailingItem] 可为 null —— 连体模式（`unified`）下
 *   搜索并入胶囊成普通 tab，不渲染独立浮球（`showTrailing=false`），nav 占满整宽。
 */
@Composable
private fun <T> GlasmioNavigationBarWithTrailingItem(
    items: List<GlasmioTabItem<T>>,
    trailingItem: GlasmioTabItem<T>?,
    selectedKey: T,
    onSelected: (T) -> Unit,
    onExpand: () -> Unit,
    compactProgress: State<Float>,
    modifier: Modifier = Modifier,
    compactSize: Dp = MeloXNavCompactHeight,
    /** 展开态高度。默认 [MeloXNavExpandedHeight]=62dp；横屏 dock 档传 48dp
     *  （= 与迷你栏同高），整条几何链（morph / compactInset / 搜索球 / 融球）等比缩放。 */
    expandedHeight: Dp = MeloXNavExpandedHeight,
    backdrop: GlasmioBackdrop = LocalGlassBackdrop.current,
    onItemBoundsChanged: ((T, Rect) -> Unit)? = null,
    // ★ 2026-11-11 第十八轮：把官方接触场对象向外提 —— members[i].capsule() 是 public，
    //   返回的胶囊 bounds **已含按压形变**（GlassSurface 的 visualBounds 用的是与
    //   applyGlassDragScale 完全相同的数学）。融球桥直接消费这两个活胶囊，
    ///  不再自造任何几何。
    onContactExposed: ((BottomControlContact?) -> Unit)? = null,
    // 🔴 2026-11-14（MeloX fork）：搜索态收缩占位点击 → 宿主接管（回首页）。
    //   见库 `GlasmioNavigationBar.onCompactPlaceholderClick` 的 kdoc：
    //   只有「!hasSelection（= 当前在搜索页）且收缩中」才回调，普通 tab 收缩点击
    //   仍是 onExpand（展开胶囊），两不相扰。
    onCompactPlaceholderClick: (() -> Unit)? = null,
    /** 收缩态胶囊里显示的自定义图标（库 `compactItem` 透传；MeloX 当前不传 ⇒ 库原行为）。 */
    compactItem: GlasmioTabItem<T>? = null,
    /**
     * 🔴 2026-11-14（MeloX fork）：**搜索态收缩占位图标**（= 收缩圆球里显示的那颗，
     *   以及展开态它常驻所在的那颗）。见库 `GlasmioNavigationBar.placeholderItem` kdoc。
     *
     * ⚠ 与 `compactItem` 的区别：`compactItem` 只是「收缩态显示什么」；`placeholderItem`
     *   让该图标**从展开态就常驻**（Morphing 那颗始终在线、从 tab 位置滑到圆球）——
     *   消除「收缩一启动凭空长出一颗新图标」的**生成感**（用户原话）。
     */
    placeholderItem: GlasmioTabItem<T>? = null,
    // 🔴 2026-11-15（unified 一条栏）：透传到库 `GlasmioNavigationBar` —— 迷你播放器
    //   内容作为同一块玻璃的尾部面板（右段固定宽），tab 区在左，无第二块玻璃。
    trailingPanel: (@Composable () -> Unit)? = null,
    trailingPanelWidth: Dp = Dp.Unspecified,
    noDrag: Boolean = false,
    /** 🔴🔴 2026-11-15：unified 一条栏 ⇒ 修 tab 空白/错位（见库 kdoc）。 */
    plainTabs: Boolean = false,
    /**
     * 🔴 2026-12-12（用户：「横屏的底栏的 tab 文字被裁切了，修复方法可以是隐藏文字，
     *   只留图标，然后图标调整好位置」）：透传库 `GlasmioNavigationBar.showLabels`。
     *   dock 档（48dp 高）传 false ⇒ 文字位折叠为 0 高、图标在槽内垂直居中。
     */
    showLabels: Boolean = true,
) {
    require(items.isNotEmpty()) { "At least one main navigation item is required." }
    require(trailingItem == null || items.none { it.key == trailingItem.key }) {
        "The trailing item key must be unique."
    }
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    BottomNavigationContact(
        backdrop = backdrop,
        modifier = modifier,
    ) {
        onContactExposed?.invoke(LocalBottomControlContact.current)
        Layout(
            modifier = Modifier.weight(1f),
            content = {
                GlasmioNavigationBar(
                    items = items,
                    selectedKey = selectedKey,
                    onSelected = onSelected,
                    onExpand = onExpand,
                    compactProgress = compactProgress,
                    compactSize = compactSize,
                    expandedHeight = expandedHeight,
                    backdrop = backdrop,
                    modifier = Modifier.zIndex(1f),
                    // 🔴 2026-11-14（MeloX fork）：搜索态收缩占位点击 → 宿主接管。
                    onCompactPlaceholderClick = onCompactPlaceholderClick,
                    // 🔴 2026-11-14：搜索页收缩态显示**放大镜**（不是首页房子），
                    //   与展开态语义一致；其它页面传 null ⇒ 库原行为（当前 tab 图标）。
                    compactItem = compactItem,
                    // 🔴 2026-11-14（用户：「收缩的房子跟展开的底栏的房子不一样，
                    //   有生成感」）：搜索态占位图标常驻（消除生成感）。
                    placeholderItem = placeholderItem,
                    // 🔴 2026-12-15 glasmio 0.1.7：`GlassBottomBar` 变成多重重载（T 泛型 + 非泛型
                    //   并存）⇒ 不写参数类型的 lambda 推不出 `T`。显式标注 `T` / `Rect`。
                    onItemBoundsChanged = { key: T, bounds: Rect ->
                        onItemBoundsChanged?.invoke(key, bounds)
                    },
                    // 🔴 2026-11-15（unified 一条栏）：迷你播放器内容作为同一块玻璃的
                    //   尾部面板（右段固定宽），tab 区在左，无第二块玻璃、无拼缝。
                    trailingPanel = trailingPanel,
                    trailingPanelWidth = trailingPanelWidth,
                    noDrag = noDrag,
                    plainTabs = plainTabs,
                    showLabels = showLabels,
                )
                // 🔴 2026-11-15（连体模式）：trailingItem=null ⇒ 不渲染独立搜索球
                //   （搜索已并入 items 成普通 tab），nav 胶囊即整条主玻璃。
                if (trailingItem != null) {
                    CompositionLocalProvider(LocalBottomControlContactMemberActive provides { true }) {
                        FloatingNavigationControl(
                            compactProgress = compactProgress,
                            onClick = { onSelected(trailingItem.key) },
                            backdrop = backdrop,
                            compactSize = compactSize,
                            expandedHeight = expandedHeight,
                            modifier = Modifier.zIndex(2f),
                            itemSelected = trailingItem.key == selectedKey,
                            itemContentDescription = trailingItem.contentDescription,
                            onBoundsChanged = { bounds -> onItemBoundsChanged?.invoke(trailingItem.key, bounds) },
                        ) {
                            // 🔴 2026-11-14（用户：「把搜索图标的放大镜应用 glasmio 的」，
                            //   后指正：「是要 demo 里的搜索键里的放大镜图标」）：
                            //   demo 的 `GlasmioFloatingSearchButton`（glasmio-scaffold）里搜索键
                            //   是 `SfIcon(SfSymbol.Search, size=CompactBottomControlIconSize
                            //   =28.dp, fontSize=18.sp, weight=Medium,
                            //   fontFeatureSettings="'ss16' 1", fitGlyphToBounds=false)`。
                            //   旧实现 `GlasmioIcon` 默认 fitGlyphToBounds=true + fontFeatureSettings
                            //   走默认 ⇒ 字形/变体与 demo 不同。这里逐字 1:1 复刻 demo：
                            //   · `'ss16' 1` = SF 的搜索放大镜变体字形（瘦身柄+圆头）；
                            //   · fitGlyphToBounds=false = 保留字体原生 ink，不按槽位缩放；
                            //   · 18sp / Medium = demo 的导航图标字级。
                            //   tint 沿用「选中红 / 未选中 content」（MeloX 语义，demo 恒 content）。
                            SfIcon(
                                symbol = SfSymbol.Search,
                                contentDescription = trailingItem.contentDescription,
                                tint = LocalGlassColors.current.let {
                                    if (trailingItem.key == selectedKey) it.accent else it.content
                                },
                                size = 28.dp,
                                fontSize = 18.sp,
                                weight = FontWeight.Medium,
                                fontFeatureSettings = "'ss16' 1",
                                fitGlyphToBounds = false,
                            )
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val progress = compactProgress.value.coerceIn(0f, 1f)
            // 高度 = 展开↔收缩（横屏 dock 档两值相同 ⇒ 高度恒定，与迷你栏同高）。
            val height = lerp(expandedHeight, compactSize, progress).roundToPx()
            val auxiliaryWidth = height
            val gap = MeloXChromeSearchGap.roundToPx()
            val mainWidth = if (trailingItem != null) {
                (width - auxiliaryWidth - gap).coerceAtLeast(1)
            } else width
            val main = measurables[0].measure(Constraints.fixed(mainWidth, height))
            // 🔴 2026-11-15（连体模式）：trailingItem=null ⇒ 没有第二个子项（搜索球），
            //   nav 胶囊占满整宽。
            val auxiliary = if (trailingItem != null && measurables.size > 1) {
                measurables[1].measure(Constraints.fixed(auxiliaryWidth, height))
            } else null
            // 🔴🔴 2026-11-11（用户报「缩小时左圆太靠内」）：
            //   官方 nav bar 在收缩态自己做了 `translationX = compactInset` 的正向位移
            //   （GlassBottomBar.kt `commonTransform`），而
            //     compactInset = (expandedHeight − compactSize) / 2
            //   其中 expandedHeight 是库内自己的常量 62dp（默认），不是我们传的展开高
            //   （库侧已参数化，见 GlassBottomBar.kt `expandedHeight`）。
            //   竖屏展开 62dp ⇒ 库按 (62−46)/2 = 8dp 往右推，这里反向抵消；
            //   横屏 dock 48dp ⇒ (48−48)/2 = 0，天然无位移。
            val compactInsetPx = (expandedHeight.value - compactSize.value) / 2f * density
            // ⚠ NaN 闸门（2026-11-27）：`progress` 是外部喂进来的收缩进度，
            //   一旦上游某帧给出 NaN（模拟器 x86_64 + arm64 转译下首帧实测出现），
            //   `roundToInt()` 会抛 `IllegalArgumentException: Cannot round NaN value`，
            //   而这个 layout 结果会进入命中测试（HitPathTracker）⇒ 整屏崩。
            //   这里连同 `compactInsetPx` 一起兜底：非有限值一律当作「无位移」。
            val safeProgress = if (progress.isFinite()) progress else 0f
            val insetShift = if (compactInsetPx.isFinite()) {
                (compactInsetPx * safeProgress).roundToInt()
            } else {
                0
            }
            layout(width, height) {
                main.place(
                    if (isLtr) -insetShift else width - mainWidth + insetShift,
                    0,
                )
                auxiliary?.place(
                    if (isLtr) width - auxiliaryWidth else 0,
                    0,
                )
            }
        }
    }
}

/** trailing 圆球本体，注册成接触场的第二个 member（1:1 from GlasmioFloatingSearch.kt:481）。 */
@Composable
private fun FloatingNavigationControl(
    compactProgress: State<Float>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: GlasmioBackdrop,
    compactSize: Dp = MeloXNavCompactHeight,
    /** 展开态高度，与 [GlasmioNavigationBarWithTrailingItem.expandedHeight] 同源。 */
    expandedHeight: Dp = MeloXNavExpandedHeight,
    itemSelected: Boolean? = null,
    itemContentDescription: String? = null,
    onBoundsChanged: ((Rect) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val contact = LocalBottomControlContact.current
    Box(
        modifier.size(expandedHeight)
            .then(contact?.takeIf { it.capturesLensSource.value }?.neighborRecordingModifier ?: Modifier)
            .then(if (itemSelected != null) Modifier.clearAndSetSemantics {
                role = Role.Tab
                selected = itemSelected
                itemContentDescription?.let { contentDescription = it }
                onClick { onClick(); true }
            } else Modifier),
        // 🔴🔴🔴 2026-12-09（用户：「收缩时两圆要和底栏外边缘对齐——左圆靠左边缘、
        //   搜索/缩小圆靠右边缘，底栏左右边缘 == 两个圆的左右外边缘」）：
        //   Box 尺寸恒 = expandedHeight（62dp），内部 GlasmioIconButton 从 62dp 缩到
        //   compactSize（48dp）。原来 contentAlignment=Center ⇒ 收缩圆在盒子里居中，
        //   右边缘比展开态底栏右边缘内缩 (62−48)/2=7dp，正是用户看到的「不对齐」。
        //   ⇒ 改 CenterEnd：收缩圆贴盒子右侧（= 展开态底栏右边缘），展开态 62dp 占满盒子
        //   不受影响。左圆在 GlasmioNavigationBarWithTrailingItem 里已有 -insetShift
        //   抵消库内 translationX=compactInset，左边缘本就贴齐，保持不动。
        contentAlignment = Alignment.CenterEnd,
    ) {
        val progress = compactProgress.value
        val controlSize = expandedHeight -
            (expandedHeight - compactSize) * progress
        GlasmioIconButton(
            onClick = onClick,
            backdrop = backdrop,
            style = GlassSurfaceStyle.Navigation,
            nativeNavigationFlex = true,
            modifier = Modifier.size(controlSize)
                .onGloballyPositioned { coordinates ->
                    onBoundsChanged?.invoke(coordinates.boundsInWindow())
                },
            morphProgress = compactProgress,
            morphCaptureWidth = expandedHeight,
        ) {
            content()
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. MeloX 接线：tab → 官方 item（中文标题 + MeloX 字体字形）
// ─────────────────────────────────────────────────────────────────────────────

/** 与 MeloXSymbol.sfSymbolName 一一对应；码位选 MeloX 字体里确实存在的那些。 */
private fun AppTab.glasmioSfSymbol(): SfSymbol = when (this) {
    AppTab.Home -> SfSymbol.House               // 0x10039E ✓
    AppTab.Explore -> SfSymbol.Safari          // 0x1003AC ✓
    AppTab.Library -> SfSymbol.MusicNoteList   // 0x10046C ✓
    AppTab.Podcasts -> SfSymbol.RadioWaves     // 0x100319 ✓
    AppTab.Downloads -> SfSymbol.Download      // 0x100078 ✓
    AppTab.Cloud -> SfSymbol.Cloud             // 0x10030B ✓
    AppTab.Settings -> SfSymbol.Settings       // 0x10035F = "gear" ✓
    AppTab.Search -> SfSymbol.Search           // 0x1002AB ✓
}

/** 标题用 MeloX 的中文本地化字符串。 */
@Composable
private fun meloXGlasmioTabItems(tabs: List<AppTab>): List<GlasmioTabItem<AppTab>> =
    tabs.filter { it != AppTab.Search }.map { tab ->
        GlasmioTabItem(
            key = tab,
            label = stringResource(tab.titleRes),
            symbol = tab.glasmioSfSymbol(),
        )
    }

@Composable
private fun MeloXEmbeddedMiniGlassOff(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMeloXEmbeddedMiniGlass provides true) { content() }
}

/**
 * 横屏「关闭分屏」的**顶部 tab 栏** —— meilox `MainActivity.kt:1573-1608` 同构。
 *
 * 用户 2026-12-13：「关闭分屏模式的底栏，样式参考 meilox」。
 * meilox 横屏不画底部导航（`showsBottomNavigation = … && !isLandscape`），
 * tab 走顶部 `GlasmioTabBar`（iPad 风格顶部标签栏）：
 * ```
 * topBarPreferredWidth = min(560.dp, GlasmioTabBarDefaults.preferredWidth(tabs, showsSidebar = true))
 * modifier = Modifier.widthIn(max = min(560.dp, availableWidth))
 * ```
 * 本组件只负责「宽度上限 + 搜索键语义」：
 *  · [GlasmioTabBar] 自己把搜索作为**尾部可选动作**（`searchKey` 必须不在 items 里，
 *    `meloXGlasmioTabItems` 已过滤掉 `AppTab.Search`）；
 *  · 高度 44dp / 内容内边距 4dp / 指示器 36dp 全部用库默认值，与 meilox 同源。
 *
 * ⚠ 侧栏开关（meilox 的 `onSidebarToggle`）不传：MeloX 没有 adaptive sidebar 体系，
 *   传了会出现一个点不出效果的按钮。
 */
@Composable
internal fun MeloXTopTabBar(
    selectedTab: AppTab,
    visibleRootTabs: List<AppTab>,
    onSelect: (AppTab) -> Unit,
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop =
        io.github.neoruaa.glasmio.glass.LocalGlassBackdrop.current,
    modifier: Modifier = Modifier,
    onSearchBoundsChanged: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
) {
    val items = meloXGlasmioTabItems(visibleRootTabs)
    val searchLabel = stringResource(AppTab.Search.titleRes)
    // 🔴 2026-12-13（用户：「顶部 tab 的颜色跟强调色绑定，而不是固定蓝色」）：
    //   库 `GlasmioTabBar.kt:372-380` 的选中态（tab 文字 / 搜索图标）取
    //   `GlassColors.accent`；而根主题（`MeloXTheme.kt:214`）provide 的是
    //   `defaultGlassColors(darkTheme, baseScheme.primary)` —— `baseScheme.primary`
    //   是 iOS 蓝（0xFF007AFF / 0xFF0A84FF）⇒ 选中态永远是蓝色，不跟设置里的强调色走。
    //   ⇒ 只在本组件作用域内把 accent 换成 `meloXAccent()`（= 设置里的强调色），
    //     底栏胶囊 / 其余玻璃消费者不受影响（它们各自的 accent 语义不变）。
    //   `base.copy` 而不是 `defaultGlassColors(isDark, accent)`：保留父级已 provide 的
    //   tone 插值（container / content / isDark 等），只替换 accent 一个字段。
    val baseGlassColors = io.github.neoruaa.glasmio.core.LocalGlassColors.current
    val accent = com.lladlam.melox.ui.theme.meloXAccent()
    val glassColors = remember(baseGlassColors, accent) {
        if (baseGlassColors.accent == accent) baseGlassColors else baseGlassColors.copy(accent = accent)
    }
    CompositionLocalProvider(
        io.github.neoruaa.glasmio.core.LocalGlassColors provides glassColors,
    ) {
        GlasmioTabBar(
            items = items,
            selectedKey = selectedTab,
            onSelected = onSelect,
            // 重复点击同一 tab：与底部栏同语义（维持展开态），不做额外动作。
            onReselect = { onSelect(it) },
            onSearchClick = { onSelect(AppTab.Search) },
            searchKey = AppTab.Search,
            searchLabel = searchLabel,
            modifier = modifier.widthIn(max = MeloXTopTabBarMaxWidth),
            backdrop = backdrop,
            onSearchBoundsChanged = onSearchBoundsChanged,
        )
    }
}

/** meilox 顶部 tab 栏的宽度上限（`minOf(560.dp, availableWidth)`）。 */
private val MeloXTopTabBarMaxWidth = 560.dp

/**
 * port/glasmio 的底部 chrome 总入口。
 */
@Composable
fun MeloXGlasmioOfficialChrome(
    selectedTab: AppTab,
    visibleRootTabs: List<AppTab>,
    onSelect: (AppTab) -> Unit,
    onExpand: () -> Unit,
    minimized: Boolean,
    /** ★ 2026-11-11（port/glasmio #4）：连续收缩进度 State（0→1 跟随滚动距离）。
     *  null ⇒ 退回布尔弹簧。直接驱动 morph ⇒ "滑多少缩多少"。 */
    compactProgress: State<Float>? = null,
    /** 🔴🔴 2026-11-21（迷你栏落位曲线对标 meilox）：**迷你栏落位**专用进度
     *  （`MeloXMiniPlayerChromeMotion.verticalProgress` 两段弹簧：横向先缩 → 50ms 延迟 →
     *  纵向后缩，中间 ζ=.72/.36 → 终态 ζ=.76/.42，与底栏脱钩 ⇒ meilox 手感）。
     *  只驱动迷你栏 `-miniLift`（75dp→0）；底栏胶囊 morph 仍吃 [compactProgress]
     *  （ζ=.8/response=.3 单弹簧）。null ⇒ 退回 [compactProgress]（= 2026-11-21 之前
     *  迷你栏与底栏同源单弹簧的旧行为）。 */
    miniLiftProgress: State<Float>? = null,
    /** 🔴🔴 2026-11-21（迷你栏三通道对齐 meilox）：迷你栏**横向切片**专用进度
     *  （`MeloXMiniPlayerChromeMotion.horizontalProgress`：收缩时**先走**、展开时**延迟 50ms
     *  后开** 的两段弹簧）。
     *  只驱动迷你栏切片层的 `-width` / `offset.x`（横收/张开）；**内容**的横向内边距
     *  已由 miniPlayer 自己吃同一通道 ⇒ 切片与内容同拍，不再「壳先缩完、内容还在缩」。
     *  null ⇒ 退回 [compactProgress]（单弹簧立即横收，= 2026-11-21 之前行为）。 */
    miniHProgress: State<Float>? = null,
    /** 🔴🔴 2026-11-21（迷你栏三通道对齐 meilox）：迷你栏**高度**专用进度
     *  （`MeloXMiniPlayerChromeMotion.verticalProgress` — 与 [miniLiftProgress] 同通道：
     *  收缩时横向先缩 → 50ms 延迟 → 纵向后缩）。
     *  只驱动迷你栏切片层 `-height`（meilox `compactMiniPlayerHeight(verticalProgress)`
     *  同口径：高度随纵向收缩到 [compactSize]）；内容高度已由 miniPlayer 自己吃
     *  同一通道 ⇒ 切片与内容同拍。null ⇒ 退回 [compactProgress]。 */
    miniVProgress: State<Float>? = null,
    hasMedia: Boolean,
    backdrop: GlasmioBackdrop?,
    onNavBounds: (Rect) -> Unit,
    onSearchBounds: (Rect) -> Unit,
    miniPlayer: @Composable (compactProgress: Float) -> Unit,
    scrollHintProgress: State<Float>? = null,
    modifier: Modifier = Modifier,
    // 🔴 2026-11-14（用户：「横屏都走 glasmio」）：横屏分栏摆位由外层
    //   `MeloXPositionedChrome` 负责，本组件只渲染 nav 胶囊 + 搜索球（含接触场）。
    //   · `embedMini = false`：迷你栏不内嵌（外层独立摆位），本组件只画 nav 胶囊 + 搜索球。
    //   · `embedMini = true`（默认）：竖屏/同边原行为，迷你栏内嵌、lift 收缩。
    embedMini: Boolean = true,
    /**
     * 🔴 2026-12-12（用户：「横屏的底栏的 tab 文字被裁切了，修复方法可以是隐藏文字，
     *   只留图标，然后图标调整好位置」）：false ⇒ tab 只画图标、文字位折叠为 0 高，
     *   图标在槽内垂直居中（库 `GlasmioNavigationBar.showLabels`）。
     *   dock 档 48dp 高：内容区 40dp = 图标 20 + 3 + 文字 12 + 5 恰好卡满 ⇒ 真机字号
     *   metrics 略大即被裁成半截字。默认 true ⇒ 竖屏/分栏逐像素不变。
     */
    showLabels: Boolean = true,
    /**
     * 收缩态尺寸（圆球直径 / 胶囊收缩宽高）。默认 [MeloXNavCompactHeight]=48dp（= meilox）。
     * 横屏 dock 档与 [expandedHeight] 同取 48dp ⇒ 展开/收缩同高（与迷你栏对齐）。
     */
    compactSize: Dp = MeloXNavCompactHeight,
    /**
     * 展开态高度。默认 [MeloXNavExpandedHeight]=62dp（竖屏官方）。
     * 🔴 2026-11-15（用户：「横屏底栏高度缩到跟迷你栏一样，且跟迷你栏对齐，
     *   液态参数也跟着调整」）：横屏 dock 档传 48dp（= 迷你栏
     *   [MeloXMiniPlayerHeight]），库内 `GlasmioNavigationBar` 的整条液态链
     *   （morph 高度 / compactInset / flexHeight / hidden source）与搜索球
     *   全部以它为基准等比缩放，液态玻璃不畸变；`compactSize` 同步取 48dp
     *   ⇒ 展开/收缩同高，与迷你栏底边对齐。
     */
    expandedHeight: Dp = MeloXNavExpandedHeight,
    // 🔴 2026-11-14（MeloX fork）：搜索态收缩占位点击 → 宿主管（「点占位 Home 回首页」）。
    //   由 `MeloXBottomChrome` 传入；null 时维持库默认（收缩点击 = 只展开）。
    onCompactPlaceholderClick: (() -> Unit)? = null,
    /**
     * 🔴 2026-11-14（MeloX fork）：**搜索态收缩占位图标**（用户口径：收缩圆球里那颗
     *   **首页图标**，且必须与展开态的 Home **同一颗**、无生成感）。
     *
     * 搜索态（`selectedTab == AppTab.Search`）时传 `items.first()`（首页 tab）。库侧
     * `placeholderItem` 让这颗图标**从展开态就常驻** —— 收起时它从 Home 位置滑进圆球，
     * 而不是收缩瞬间凭空长出一颗新图标。仅搜索态传；其它页面 null ⇒ 正常选中语义。
     */
    placeholderItem: GlasmioTabItem<*>? = null,
    /**
     * 🔴 2026-11-15（MeloX fork，用户：「关闭分屏模式后，迷你栏和底栏连在一起，
     *   底栏的搜索键也不独立了，也连在一起，高度按分屏模式那个算」）：
     * **统一连体模式** —— 横屏 + 关分屏（`!split`）专用：
     * · 搜索键从独立浮球**并入胶囊**成普通 tab（`trailingItem = null`，nav 占满左段）；
     * · 迷你栏坐下排**右侧**、紧贴胶囊，与胶囊同属一块玻璃（库的 trailingPanel）
     *   ⇒ 「迷你栏 + 胶囊 + 搜索 tab」连成一条液态玻璃；
     * · 高度随 [expandedHeight]/[compactSize]（调用方传 48dp = 分屏档高度）。
     * 竖屏 / 分屏模式不传 ⇒ 默认 false，逐像素不变。
     */
    unified: Boolean = false,
    /** united 模式下迷你栏在底栏右侧的宽度（竖起后由 miniPlayer 自己限高）。 */
    unifiedMiniWidth: Dp = MeloXUnifiedMiniWidth,
    // 🔴 2026-11-15（unified 一条栏）：透传到库 `GlasmioNavigationBar` —— 迷你播放器
    //   内容作为**同一块玻璃**的尾部面板（右段固定宽），tab 区在左，无第二块玻璃。
    trailingPanel: (@Composable () -> Unit)? = null,
    trailingPanelWidth: Dp = Dp.Unspecified,
    noDrag: Boolean = false,
) {
    val isDark = isMeloXDarkTheme()
    // 🔴 2026-11-15（恢复底栏变色）：glasmio 材质原本只吃系统主题（`defaultGlassColors(isDark)`），
    //   不随 `bottomBarTone`（背景采样明暗）变 ⇒ 换 glasmio 后「底栏自动深浅」彻底失效。
    //   ⇒ 亮/暗两套 GlassColors 之间按 tone 插值（tone 由 `BottomBarToneSampler` 提供，
    //   未 Provide 时退回系统主题二值 ⇒ 与旧行为一致），其余语义色同步 lerp。
    //   ⚠ `GlassColors` 是 @Immutable data class，逐帧重建 1 个对象 + ~13 次 Color.lerp，
    //     成本可忽略；remember 键只挂 tone（值变才重建）。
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
    // 🔴🔴 2026-11-11 第十二轮（用户：「上滑缩小的感觉还是跟 glasmio 不一样」）——
    //   手感 1:1 复刻 `GlasmioNavigationScrollState` 的**双时钟**模型，别再混用：
    //   · **morph 端点时钟**：Glasmio 的胶囊↔圆球只由**布尔** `isCompact` 驱动，
    //     走 ζ.8 / response.3 的 UIKit 弹簧（有极小过冲 = 那种"脆"的落位感）。
    //     之前我把它接到「连续 progress 的跟手弹簧」⇒ 目标一直在漂、弹簧永远追不上
    //     ⇒ 变成拖沓的滞后跟随，这就是手感不像的直接原因。
    //   · **跟手提示时钟**：Glasmio 拖拽中另开一条 response=.1 的弹簧，
    //     把连续 progress 映射成**整体 5% 缩放**（`glasmioNavigationScrollHint`）。
    //     这条才是用户说的「慢慢滑就慢慢缩」——它跟手、且不改几何端点。
    //     之前 `scrollHintProgress` 从未接线 ⇒ 恒 0 ⇒ 连续反馈整段缺失。
    // 🔴🔴 2026-11-15（unified 一条栏，用户：「上滑不缩小」）：unified 下收缩**钉死 0**
    //   —— minimized 恒 false ⇒ morph 弹簧目标恒 0，胶囊永不缩成球、5% 跟手缩放也停。
    val continuousCompact = rememberMeloXGlasmioCompactProgress(minimized && !unified)
    // 🔴🔴 2026-12-01：恢复「垂直中心固定」（用户明确口径：大搜索/小搜索的垂直中心
    //   始终同高，底栏同理）。展开 62dp、收缩 48dp 均贴底边 ⇒ 中心差 (62−48)/2 = 7dp；
    //   给整块 chrome 加 -7dp×compact 把收缩态抬 7dp ⇒ 两态中心同高。
    //   ⚠ 之前误判它导致「圆跑上去」——真因是同时用了 TransformOrigin.Center
    //     （绕屏幕中心缩放，底部圆上带）；hint 已改成 meilox 的 nav pivot，
    //     不再绕屏幕中心，补偿可以安全恢复。
    // 中心对齐补偿 = (展开高 − 收缩圆直径)/2：展开 62 / 收缩 48 ⇒ 7dp。
    // 🔴🔴 2026-12-01（踩过坑）：必须用**实参** [expandedHeight] / [compactSize]，
    //   ⛔ 不能用模块级 [MeloXNavExpandedHeight]/[MeloXNavCompactHeight] —— 调用方
    //   （`MeloXApp` 的 `ChromeExpandedSize`/`ChromeCompactSize`）会显式传自己的值，
    //   模块常量只是默认值。用常量算 ⇒ 实参一旦不同源，补偿就按错的差值抬，中心对不上。
    val chromeDensity = LocalDensity.current
    val bottomBarCenterLiftPx = with(chromeDensity) {
        ((expandedHeight - compactSize) / 2).toPx()
    }
    // 🔴🔴 2026-11-29（对齐 meilox 单一 hint 时钟）——
    //   meilox 只有一根 `scrollHintProgress`（`MeiloXNavigationScrollState.scrollHintAnimation`），
    //   底栏与迷你栏**共用**它。这里不再自建弹簧：直接消费宿主传进来的、已经带弹簧的 State
    //   （MeloXApp 里的 `rememberGlasmioScrollHint`），否则会叠两根弹簧、两件东西不同拍。
    //   unified 连体模式仍然恒 0（没有收缩动作）。
    val zeroHint = remember { mutableFloatStateOf(0f) }
    val hintProgress: State<Float> =
        if (unified) zeroHint else (scrollHintProgress ?: compactProgress ?: zeroHint)
    // 🔴 2026-11-15（unified 连体）：搜索并入 items 成**普通第 5 tab**（不渲染独立浮球），
    //   trailingItem = null ⇒ `GlasmioNavigationBarWithTrailingItem` 只画一条主玻璃。
    //   ⚠ 搜索 tab 的选中态由 `selectedTab == AppTab.Search` 驱动（与旧浮球同语义）。
    val items = if (unified) {
        meloXGlasmioTabItems(visibleRootTabs) + remember {
            GlasmioTabItem(AppTab.Search, "搜索", SfSymbol.Search)
        }
    } else meloXGlasmioTabItems(visibleRootTabs)
    val trailingItem = if (unified) {
        null
    } else remember { GlasmioTabItem(AppTab.Search, "搜索", SfSymbol.Search) }
    // ★ MeloX 自己的 SF 字体喂给 LocalGlasmioSymbolTypeface ⇒ 官方 SfIcon 画出 MeloX 字形。
    // ⚠ LocalContext 是 CompositionLocal，只能在 @Composable 作用域读；remember 的计算
    //   lambda 标了 @DisallowComposableCalls，故先在外层取值再传入。
    val ctx = LocalContext.current
    // 🔴 2026-11-11：必须用**品牌合并字体**（不是裸 sf_pro_vf）——
    //   裸字体里 house/gear 码位存在，SfIcon 就会画 Apple 原版字形，
    //   MeloX 认可的那两个矢量永远进不来。详见 `obtainBrandMerged()`。
    val meloxTypeface = remember(ctx) { MeloSfTypefaceCache.obtainBrandMerged(ctx) }

    // 🔴🔴 2026-12-01（用户：「自制融球桥本来就是失败产物，删去也无所谓」）：
    //   原本这里捕获三样东西喂融球桥 —— 官方接触场对象（`navContact`）、
    //   迷你栏局部矩形（`miniLocalRect`）、chrome 容器窗口原点（`chromeOriginInWindow`）。
    //   桥删除后三者全部无消费者，一并移除。顺带省掉每帧一次 `localToRoot` 布局回调。

    CompositionLocalProvider(
        LocalGlassColors provides glassColors,
        // ★ 2026-11-11：材质档 → Glasmio 材质开关（折射 / 背板采样）。
        //   ⚠ 迷你栏（MeloXIOSMiniPlayer）也读同一档，两边必须同源。
        //   🔴 2026-11-13（用户：「去掉降采样，都变成白底了」）：降采样机制已整体
        //   移除，材质恒按用户选择的三档映射，不再有转场期切白底的路径。
        LocalGlassAppearance provides MeloXSettingsRuntime.bottomBarMaterial.toGlasmioAppearance(),
    ) {
        GlasmioIconProvider(symbolTypeface = meloxTypeface) {
            if (backdrop == null) return@GlasmioIconProvider
            GlasmioBackdropProvider(backdrop) {
                BoxWithConstraints(
                    modifier
                        .fillMaxWidth()
                        // 🔴🔥 2026-11-15 晚（用户：「底栏异常过度抬高」）：**删除**组件内
                        //   的 navigationBarsPadding —— 它是可见 inset（沉浸时归 0，会让底栏
                        //   沉到小白条，即 15:44 修的 bug），且调用方已各自挂
                        //   `stableNavigationBarsPadding()`（2121/2203 分支）⇒ 原来的写法是
                        //   **双份 inset 叠加**：竖屏导航条 15dp × 2 + 8dp = 底栏被抬高 38dp
                        //   （「异常过度抬高」）。inset 统一由调用方负责，这里只留 8dp 呼吸。
                        .padding(bottom = 8.dp)
                        // 🔴🔴 2026-12-01（照抄 meilox）：hint 缩放**从整块 chrome 移到
                        //   nav bar / mini player 各自挂载**，用各自的 pivotFromTop。
                        //   meilox `AnimatedBottomNavigationRow` (MainActivity.kt:2129)
                        //   把 hint 挂在 nav bar 自己身上、分母=nav 高度(62dp)；
                        //   挂在整块全屏 chrome 上会让分母变成屏幕高度 ⇒ 支点全错。
                        //   见下方 `GlasmioNavigationBarWithTrailingItem` 的 modifier。
                        // 🔴 2026-12-01：中心对齐补偿（展开/收缩垂直中心同高）——
                        //   圆贴底边、展开 62dp/收缩 48dp 中心差 (62−48)/2 = 7dp，
                        //   收缩时整体上抬该差值，两态圆心才同高。
                        .offset {
                            IntOffset(
                                0,
                                -(bottomBarCenterLiftPx * continuousCompact.value.coerceIn(0f, 1f)).roundToInt(),
                            )
                        },
                ) {
                    val maxW = maxWidth
                    // 🔴🔴 2026-11-29（用户：收缩「还是不流畅」，且明令**不许改动画**）——
                    //   这一段原本在组合期逐帧读 `continuousCompact` / `miniHProgress` /
                    //   `miniVProgress` / `miniLiftProgress` 四个 Animatable 状态 ⇒ 收缩的
                    //   ~0.4s 里整条 chrome（`BoxWithConstraints` 子组合 + 库的玻璃导航条 +
                    //   trailingPanel）每帧重组一次。真机 gfxinfo 对照（同一次上滑手势）：
                    //     触发收缩：Slow-UI 23、掉帧 25%（首测）/11.7%（复测）、中位 22/16ms
                    //     不触发收缩的对照：Slow-UI 2、掉帧 2.3%、中位 9ms
                    //   ⇒ 慢在 **UI 线程**，不是 GPU。所以把这段整体下移到
                    //   [ChromeBottomCoupled] 子组合：逐帧量只在小节点里读，父级 chrome
                    //   不再重组。⚠ 只改「在哪里读」，数值 / 曲线 / 时序 / 几何逐字未变。
                    ChromeBottomCoupled(
                        compactSize = compactSize,
                        progress = continuousCompact,
                        hintProgress = hintProgress,
                        vertical = miniVProgress,
                        lift = miniLiftProgress,
                        hasMedia = hasMedia,
                        embedMini = embedMini,
                        unified = unified,
                        miniPlayer = miniPlayer,
                    )

                    // 边距换回 MeloX 的 12dp（官方 sample 用 20dp）。
                    // 🔴 2026-11-15（unified 连体一条栏）：nav 胶囊固定
                    //   [MeloXUnifiedNavWidth]=300dp、迷你栏 [MeloXUnifiedMiniWidth]=240dp，
                    //   两段 0 gap 紧贴、整条居中（`barLeft` 与迷你栏段的 `barLeft` 同源）。
                    //   ⚠ 右侧 padding 在 unified 下归 0：胶囊右缘 = barLeft+300dp，
                    //   迷你栏左缘 = barLeft+300dp ⇒ 0 gap，桥 alwaysNeck 常态出颈（一条玻璃）。
                    Box(
                        Modifier
                            .align(if (unified) Alignment.BottomStart else Alignment.BottomCenter)
                            .then(
                                if (unified) {
                                    // 🔴🔴 2026-11-15 第二轮（用户：「有这么多位置，你偏偏要拿
                                    //   5 个 tab 占用一整栏」）：整条宽度**跟随内容** ——
                                    //   有媒体 = 导航 300dp + 迷你面板 240dp（同一块玻璃）；
                                    //   无媒体 = **只有导航区**（tab 紧凑排布，不铺长条）。
                                    val unifiedBarWidth = if (hasMedia) {
                                        MeloXUnifiedNavWidth + unifiedMiniWidth
                                    } else MeloXUnifiedNavWidth
                                    val barLeft = (maxW - unifiedBarWidth) / 2f
                                    // 🔴🔴 2026-12-13（用户：「横屏切竖屏底栏消失」）：
                                    //   ⛔ 这里原来写 `.width(unifiedBarWidth)` —— 把**容器宽度**
                                    //   钉死成内容宽。本项目的玻璃契约里这是头号地雷：容器一旦
                                    //   不是「满宽」，`recordingSignature` 取不到 ⇒ `drawBackdrop`
                                    //   整块跳过 ⇒ **玻璃不画、只剩图标浮在内容上**（用户看到
                                    //   的就是"底栏消失"）。真机 ROTDBG 已抓到转屏那一帧
                                    //   `split=false + unified=true` 的非法组合，正好踩中它。
                                    //   ⇒ 改回满宽容器，用 `padding` 收窄内容（padding 只缩
                                    //   内容约束、容器仍是满宽 ⇒ 采样正常），视觉与原来等价：
                                    //   barLeft 左侧留白 + 右侧补足剩余，内容区仍居中同宽。
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = barLeft.coerceAtLeast(0.dp),
                                            end = (maxW - unifiedBarWidth - barLeft)
                                                .coerceAtLeast(0.dp),
                                        )
                                } else Modifier.fillMaxWidth(),
                            )
                            .padding(
                                start = MeloXChromeHorizontalMargin,
                                end = if (unified) 0.dp else MeloXChromeHorizontalMargin,
                            )
                            // 🔴🔴 2026-12-01 照抄 meilox（MainActivity.kt:2129）：
                            //   `hint` 挂在 nav bar 自己的包裹层，支点 = 组件内 9dp。
                            //   meilox 公式：navPivot = SurfaceHeight(62) + margin(8)
                            //                − chromeReservation(122)/2 = 9dp。
                            //   ⚠ unified（横屏一条栏）无收缩动作，hint 恒 0，跳过。
                            .then(
                                if (unified) Modifier else Modifier.glasmioNavigationScrollHint(hintProgress) {
                                    TransformOrigin(
                                        0.5f,
                                        if (size.height > 0f) {
                                            (9f.dp.toPx() / size.height).coerceIn(0f, 1f)
                                        } else 0.5f,
                                    )
                                },
                            )
                            .onGloballyPositioned {
                                onNavBounds(it.boundsInWindow())
                            },
                    ) {
                        GlasmioNavigationBarWithTrailingItem(
                            items = items,
                            trailingItem = trailingItem,
                            selectedKey = selectedTab,
                            onSelected = onSelect,
                            onExpand = onExpand,
                            compactProgress = continuousCompact,
                            compactSize = compactSize,
                            expandedHeight = expandedHeight,
                            // 🔴 2026-12-12：dock 档只留图标（见参数 kdoc）。
                            showLabels = showLabels,
                            backdrop = backdrop,
                            onItemBoundsChanged = { key: AppTab, bounds: Rect ->
                                if (key == AppTab.Search) onSearchBounds(bounds)
                            },
                    onCompactPlaceholderClick = onCompactPlaceholderClick,
                    // 🔴🔴 2026-11-15（unified 一条栏）：迷你播放器内容**同一块玻璃尾部面板**。
                    //   App 层 `miniPlayer` lambda 原样塞进库的 `trailingPanel`（右段 240dp，
                    //   玻璃整条）—— 不是第二块玻璃，无拼缝无桥。mini bar 内部 glass 层
                    //   在这里用 CompositionLocal 关闭（否则叠两层玻璃 = 两个栏）。
                    trailingPanel = if (unified && hasMedia) {
                        { MeloXEmbeddedMiniGlassOff { miniPlayer(0f) } }
                    } else trailingPanel,
                    trailingPanelWidth = if (unified) unifiedMiniWidth else trailingPanelWidth,
                    // 🔴🔴 2026-11-15：横屏 chrome 一律全部 tab 走 FullTabContent 正常绘制。
                    //   ⚠ 不只 unified：上一版用 `unified` 判空漏掉了分栏/旋屏路径，
                    //   实测 dump 里选中项仍被隐藏（「首页」MISSING）⇒ 空白+错位复现。
                    // 🔴🔴 2026-11-15 晚（用户：「竖屏左圆上滑缩小后不显示图标、
                    //   搜索页时底栏还显示首页 tab 是红色」）：**只能对 unified（真·一条栏）
                    //   开** —— plainTabs 会同时关掉「收缩 Morphing 图标」与「搜索态占位
                    //   Home（白图标 + 非红色）」两条竖屏必需逻辑。横屏统一 chrome 的
                    //   空白错位根因是「选中 tab 隐藏 + 副本错位」两者都要面板存在才成立
                    //   （trailingPanel 引入后 tab 几何才与副本基准脱钩）⇒ 判据取
                    //   `trailingPanel != null`（= unified && hasMedia），竖屏/分栏/无面板
                    //   全部保持库原行为，逐像素不变。
                    plainTabs = trailingPanelWidth != Dp.Unspecified,
                    // 🔴🔴 2026-11-15（用户：「水珠指示器不能长按，不能滑动」）：
                    //   ⛔ 不许在 unified 下强制 `noDrag=true` —— 那是把整条手势层
                    //   （滑动选 tab、长按按压反馈、水珠跟手）全关掉。
                    //   上滑不缩小已由 `rememberMeloXGlasmioCompactProgress(minimized && !unified)`
                    //   钉死（morph 恒 0），与手势层无关，手势必须保留。
                    noDrag = noDrag,
                            // ⛔ 2026-11-14（用户两次纠正最终定版）：**不传 compactItem**。
                            //   搜索页收缩时左侧圆必须显示**首页图标**（= `selectedItem`
                            //   回落 `items[0]`），**不是**放大镜 —— 用户口径：
                            //   「搜索页时，收缩底栏，左边圆的图标会变成放大镜，
                            //     并没有变成首页图标」。
                            //   搜索态 `hasSelection=false` ⇒ `selectedIconColorFilter=null`
                            //   ⇒ 图标回落 `contentColor`（白）= 用户要的「白色首页」。
                            //   点击回首页由 `onCompactPlaceholderClick` 负责（白图标=占位）。
                            // 🔴 2026-11-14（用户：「收缩的房子跟展开的底栏的房子不一样，
                            //   有生成感」）：搜索态把 Home 声明为 `placeholderItem` ⇒
                            //   库侧让这颗图标**从展开态就常驻**（同一颗从 Home 位置滑进圆球），
                            //   消除「收缩瞬间凭空长出一颗新图标」的生成感。仅搜索态传。
                            // ⚠ 16:5x 恢复：15:3x 一度置 null 做对分实验，结论是「首页点不了」
                            //   与 placeholderItem **无关**（真因在库 drag 层 selectedIndexState
                            //   被 effective 替换，已修库）。恢复常驻。
                            placeholderItem = if (selectedTab == AppTab.Search) items.firstOrNull() else null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
// ⛔⛔ 这里曾经有一整套「迷你栏 ↔ 两圆」自制融球桥（三体 SDF + 颈 Path 缓存 +
//   接触场胶囊换算），2026-12-01 由用户判定为失败产物、整体删除。留结论防止重试：
//   · 根因（库的限制）：`BottomControlContact.createSurface()` 只取前两个 member，
//     第三个直接 `return null`；`NavigationNativeUnion`（native .so）与
//     `contactCapsulePath` 都是 internal/private ⇒ 第三块玻璃只能自己补。
//   · 试过三条路：① 整条轮廓画在三块下面 ⇒ 本体区叠两层容器色（用户看到"多了一个连起来的组件"）；
//     ② 用 `MeloXGlasmioGlassPanel` 画缝 ⇒ 它按矩形 SDF + 四角圆角算光学，细缝被点亮成亮条；
//     ③ 只填缝里那一段（与缝求交后 drawPath）⇒ 唯一能看的方案，但落定收缩态会在迷你栏背后
//     留下一片**浅色矩形**盖住歌词（用户报的"白块"），A/B 关桥截图确认 100% 来自它。
//   ⇒ ⛔ 不要再恢复；要液体感请在库层面解决，不要再在应用层补画。

/**
 * 底部「迷你栏」这一整段（2026-11-29 从主 chrome 体里拆出来）。
 *
 * 🔴 为什么拆：这里要读 `continuousCompact` / `horizontal` / `vertical` / `lift`
 *   这些**逐帧变化**的 Animatable 状态。以前这些读发生在
 *   `MeloXGlasmioOfficialChrome` 的主体里 ⇒ 收缩动画的 ~0.4s 内，整条 chrome
 *   （含 `BoxWithConstraints` 这个 SubcomposeLayout 与库里的玻璃导航条）每帧重组一次，
 *   真机 gfxinfo 实测 Slow-UI 帧 23、掉帧 25%（对照仅 2 / 2.3%）。
 *   拆成子组合后：每帧只重组这个小节点，nav 玻璃 / 搜索球 / trailingPanel 全部跳过。
 *
 * ⚠ 只改「在哪里读状态」，布局顺序、几何公式、`compactProgress` 门控、z 序全部逐字未变。
 */
@Composable
private fun BoxScope.ChromeBottomCoupled(
    compactSize: Dp,
    progress: State<Float>,
    hintProgress: State<Float>,
    vertical: State<Float>?,
    lift: State<Float>?,
    hasMedia: Boolean,
    embedMini: Boolean,
    unified: Boolean,
    miniPlayer: @Composable (Float) -> Unit,
) {
    val pRaw = progress.value
    val p = pRaw.coerceIn(0f, 1f)
    // 🔴 2026-11-13（用户：「迷你栏上下收缩移动加跟底栏收缩同源的回弹动画」）：
    //   lift 用**未夹取**的原始弹簧值（过冲语义与胶囊同相位）。
    val liftSpring = lift?.value ?: pRaw
    val miniLiftP = lerp(MeloXMiniLift, MeloXMiniCompactLift, liftSpring)

    // 🔴🔴 2026-12-01（用户：「左圆和收缩态迷你栏中间有异常白块，融球残留，删除」）：
    //   融球桥在落定收缩态画出的色块盖住迷你栏背后的歌词（浅色矩形），
    //   A/B 验证（关桥前后真机截图）确认白块**完全来自这里**。
    //   用户定调「自制融球桥本来就是失败产物」⇒ 调用 + 全部喂料（接触场胶囊换算、
    //   窗口原点偏移、迷你栏矩形回写）+ 桥函数本体（三体 SDF / 颈 Path 缓存）已整体删除。
    //   ⛔ 不要再恢复（会带回白块）。

    // ── 内嵌迷你栏（unified 由 trailingPanel 承载，这里不画）──
    if (hasMedia && embedMini && !unified) {
        // 仅用于「透明死区」高度（= 迷你栏高度），不参与迷你栏自身尺寸。
        val vSpring = vertical?.value ?: p
        val miniHeight = lerp(MiniPlayerHeight, compactSize, vSpring)
        // 🔴🔴 2026-12-02（用户：「能不能改成 meilox 的语义」）：**尺寸只由迷你栏自己决定**。
        //   meilox（`MiniPlayer.kt:234-235`）父层只给「全宽 + 底部对齐 + 落位」，高宽全由
        //   迷你栏自己的两个 lerp 修饰符算：
        //     · `compactMiniPlayerHeight(verticalProgress)`          = lerp(44, 48, v)
        //     · `compactMiniPlayerHorizontalPadding(horizontalProgress)` = lerp(0, 81, h)
        //   之前这里还额外用 `.width/.height/.offset(x)` 摆了一遍槽 ⇒ **两个主人**：
        //   槽吃 `miniVProgress`、玻璃吃自己的 `verticalProgress`，两边一旦不是同一个实例，
        //   玻璃就被槽裁掉一截（用户：「我们的迷你栏比 meilox 细」）。
        //   ⛔ 不要再在这里写 width/height/横向 offset —— 要调尺寸去改迷你栏的那两个修饰符。
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                // 🔴 基础边距由父层提供（= 底栏同一个 `MeloXChromeHorizontalMargin`），
                //   迷你栏组件内只负责「收缩态追加内缩」。展开态内缩为 0 ⇒ 玻璃宽
                //   = 屏宽 − 2×12dp，与底栏等宽。
                //   ⛔ 少了这一行，展开态会变成贴屏幕两侧的通栏（2026-12-02 踩过）。
                .padding(horizontal = MeloXChromeHorizontalMargin)
                .offset { IntOffset(0, -miniLiftP.roundToPx()) }
                // 迷你栏在两个圆的层级之下会被盖住 ⇒ zIndex(3f)。
                .zIndex(3f)
        ) {
            miniPlayer(p)
        }
        // 全宽透明死区：接住「迷你栏顶 → chrome 底」空白处的点击，高度跟随 lift。
        // ⚠ 这里的 `miniHeight` **只用于死区高度**，不参与迷你栏尺寸（它自己算）。
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(miniLiftP + miniHeight)
                .pointerInput(Unit) { detectTapGestures { } },
        )
    }
}

