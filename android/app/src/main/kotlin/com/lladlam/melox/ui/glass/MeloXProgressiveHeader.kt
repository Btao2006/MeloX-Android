package com.lladlam.melox.ui.glass

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.settings.MeloXTopBlurStyle
import io.github.neoruaa.glasmio.glass.progressiveBlurBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.drawPlainBackdrop
import io.github.neoruaa.glasmio.glass.render.effects.blur as backdropBlur
import io.github.neoruaa.glasmio.glass.render.effects.vibrancy as backdropVibrancy
import io.github.neoruaa.glasmio.glass.scrollEdgeContentFade

/**
 * 顶部「大标题→小标题 + 渐进模糊玻璃」套装（2026-11-15，移植 glasmio 原版参数）。
 *
 * 两套进度并行、各司其职：
 *  · **collapseProgress（断点弹簧 0/1）**——驱动标题折叠的**状态**：上滑越过
 *    [EnterBreakpoint] 后一次性 spring 收到折叠态，回落 [ExitBreakpoint] 以下才展开。
 *    滚动期间不跟手 ⇒ 读它的节点（大标题 alpha/scale、小标题 alpha）几乎零重组。
 *  · **scrollEdge（连续 0..1）**——驱动玻璃材质与内容淡出的**连续值**，= scrollOffset/56dp，
 *    不随断点跳动，滚动中每帧只重绘（draw 期）、不重组。
 */
object MeloXHeaderCollapseDefaults {
    val EnterBreakpoint: Dp = 56.dp
    val ExitBreakpoint: Dp = 24.dp
    /** SwiftUI Spring(duration: 0.416, bounce: 0.25) ⇒ damping .75 / stiffness (2π/.416)²。 */
    val Spring: AnimationSpec<Float> = spring(dampingRatio = .75f, stiffness = 228.125f)
}

/** 滞回状态机（纯函数，可单测）。index > 0 ⇒ 已越过首屏，必然折叠。 */
private fun nextCollapsed(
    collapsed: Boolean,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    enterBreakpoint: Float,
    exitBreakpoint: Float,
): Boolean = when {
    firstVisibleItemIndex > 0 -> true
    collapsed -> firstVisibleItemScrollOffset > exitBreakpoint
    else -> firstVisibleItemScrollOffset >= enterBreakpoint
}

/** 连续边沿进度（专供顶栏材质，不随断点跳动）。 */
private fun scrollEdge(index: Int, offset: Int, distancePx: Float): Float =
    if (index > 0) 1f
    else (offset / distancePx.coerceAtLeast(1f)).coerceIn(0f, 1f)

@Composable
private fun rememberMeloXBreakpointCollapse(
    firstVisibleItemIndex: () -> Int,
    firstVisibleItemScrollOffset: () -> Int,
    enterBreakpoint: Dp,
    exitBreakpoint: Dp,
): Float {
    val density = LocalDensity.current
    val enterPx = with(density) { enterBreakpoint.toPx().coerceAtLeast(1f) }
    val exitPx = with(density) { exitBreakpoint.toPx() }.coerceIn(0f, enterPx)
    var collapsed by remember(enterPx, exitPx) {
        mutableStateOf(
            nextCollapsed(false, firstVisibleItemIndex(), firstVisibleItemScrollOffset(), enterPx, exitPx),
        )
    }
    androidx.compose.runtime.LaunchedEffect(enterPx, exitPx) {
        snapshotFlow { firstVisibleItemIndex() to firstVisibleItemScrollOffset() }
            .collect { (index, offset) ->
                val next = nextCollapsed(collapsed, index, offset, enterPx, exitPx)
                if (next != collapsed) collapsed = next
            }
    }
    return animateFloatAsState(
        targetValue = if (collapsed) 1f else 0f,
        animationSpec = MeloXHeaderCollapseDefaults.Spring,
        label = "MeloXHeaderCollapse",
    ).value
}

/** LazyListState 版：首页 / 音乐库子页。 */
@Composable
fun rememberMeloXHeaderCollapse(
    state: LazyListState,
    enterBreakpoint: Dp = MeloXHeaderCollapseDefaults.EnterBreakpoint,
    exitBreakpoint: Dp = MeloXHeaderCollapseDefaults.ExitBreakpoint,
): Float = rememberMeloXBreakpointCollapse(
    firstVisibleItemIndex = { state.firstVisibleItemIndex },
    firstVisibleItemScrollOffset = { state.firstVisibleItemScrollOffset },
    enterBreakpoint = enterBreakpoint,
    exitBreakpoint = exitBreakpoint,
)

/** LazyGridState 版：发现页。 */
@Composable
fun rememberMeloXHeaderCollapse(
    state: LazyGridState,
    enterBreakpoint: Dp = MeloXHeaderCollapseDefaults.EnterBreakpoint,
    exitBreakpoint: Dp = MeloXHeaderCollapseDefaults.ExitBreakpoint,
): Float = rememberMeloXBreakpointCollapse(
    firstVisibleItemIndex = { state.firstVisibleItemIndex },
    firstVisibleItemScrollOffset = { state.firstVisibleItemScrollOffset },
    enterBreakpoint = enterBreakpoint,
    exitBreakpoint = exitBreakpoint,
)

/** verticalScroll 版：设置页（Column 无 index，offset = scrollState.value）。 */
@Composable
fun rememberMeloXHeaderCollapse(
    state: ScrollState,
    enterBreakpoint: Dp = MeloXHeaderCollapseDefaults.EnterBreakpoint,
    exitBreakpoint: Dp = MeloXHeaderCollapseDefaults.ExitBreakpoint,
): Float = rememberMeloXBreakpointCollapse(
    firstVisibleItemIndex = { 0 },
    firstVisibleItemScrollOffset = { state.value },
    enterBreakpoint = enterBreakpoint,
    exitBreakpoint = exitBreakpoint,
)

/**
 * 外部滚动量驱动版：音乐库（固定头部 + 子页列表，滚动由嵌套连接累积）。
 * [scrollOffsetPx] 返回已累积的滚动像素（0..折叠行程），由宿主 nestedScroll 维护。
 */
@Composable
fun rememberMeloXHeaderCollapse(
    scrollOffsetPx: () -> Int,
    enterBreakpoint: Dp = MeloXHeaderCollapseDefaults.EnterBreakpoint,
    exitBreakpoint: Dp = MeloXHeaderCollapseDefaults.ExitBreakpoint,
): Float = rememberMeloXBreakpointCollapse(
    firstVisibleItemIndex = { 0 },
    firstVisibleItemScrollOffset = scrollOffsetPx,
    enterBreakpoint = enterBreakpoint,
    exitBreakpoint = exitBreakpoint,
)

/** 连续边沿进度（渐变模糊用），LazyListState 版。 */
@Composable
fun rememberMeloXHeaderScrollEdge(
    state: LazyListState,
    distance: Dp = MeloXHeaderCollapseDefaults.EnterBreakpoint,
): Float {
    val density = LocalDensity.current
    val distancePx = with(density) { distance.toPx().coerceAtLeast(1f) }
    return remember(state, distancePx) {
        derivedStateOf { scrollEdge(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, distancePx) }
    }.value
}

/** 连续边沿进度，LazyGridState 版。 */
@Composable
fun rememberMeloXHeaderScrollEdge(
    state: LazyGridState,
    distance: Dp = MeloXHeaderCollapseDefaults.EnterBreakpoint,
): Float {
    val density = LocalDensity.current
    val distancePx = with(density) { distance.toPx().coerceAtLeast(1f) }
    return remember(state, distancePx) {
        derivedStateOf { scrollEdge(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, distancePx) }
    }.value
}

/** 连续边沿进度，verticalScroll 版。 */
@Composable
fun rememberMeloXHeaderScrollEdge(
    state: ScrollState,
    distance: Dp = MeloXHeaderCollapseDefaults.EnterBreakpoint,
): Float {
    val density = LocalDensity.current
    val distancePx = with(density) { distance.toPx().coerceAtLeast(1f) }
    return remember(state, distancePx) {
        derivedStateOf { scrollEdge(0, state.value, distancePx) }
    }.value
}

/** 连续边沿进度，外部滚动量版（音乐库 nestedScroll 累积）。 */
@Composable
fun rememberMeloXHeaderScrollEdge(
    scrollOffsetPx: () -> Int,
    distance: Dp = MeloXHeaderCollapseDefaults.EnterBreakpoint,
): Float {
    val density = LocalDensity.current
    val distancePx = with(density) { distance.toPx().coerceAtLeast(1f) }
    return remember(distancePx) {
        derivedStateOf { scrollEdge(0, scrollOffsetPx(), distancePx) }
    }.value
}

/** 前景内容淡出（在玻璃录制源之前施加）：顶部随滚动态渐隐，避免内容穿过玻璃带时刺眼。 */
fun Modifier.meloXScrollEdgeContentFade(
    progress: Float,
    statusBarHeight: Dp,
    headerHeight: Dp = statusBarHeight + MeloXGlassHeaderScrimToolbarHeight,
): Modifier = scrollEdgeContentFade(
    progress = progress,
    headerHeight = headerHeight,
    headerTop = statusBarHeight,
)

// 🔴 2026-11-16 四轮（用户：「渐进模糊还是不对，你自己想办法还原吧」）：
//   还原 = glasmio 官方**原样**：`Modifier.progressiveBlurBackdrop(backdrop, progress)`
//   （meilox 的 GlasmioPageBody 就是这么用的），内部：
//     progressiveBackdropBlur(maxRadius=10dp) 默认 **startYFraction=0.42f** →
//     玻璃带顶部 42% 高度内**满强度**高斯模糊，再线性衰减到带底为 0。
//   ⛔ 前几版错在把 startYFraction 改成 0f（顶部一进来就衰减 ⇒ 全程「似糊非糊」，
//     与官方观感完全不同）；也 ⛔ 不要再加 tint/遮罩之类的自创材质。
//   `progress` 仅驱动整体 alpha（滚动 edge 渐显），与官方语义一致。
//
// 🔴 2026-12-13（用户：「统一软件内所有渐进模糊，全部换成首页那种」+
//   「把 sonify 的毛玻璃的顶部普通模糊搬过来…选项放在材质页」）：
//   本函数从「只有渐进模糊」升级为**两档分派**，档位读 `MeloXSettingsRuntime.topBlurStyle`。
//   · Progressive 档 = 上面这段 2026-11-16 的原样，一个参数都不改（首页/库/搜索/发现的参照物）；
//   · Plain 档 = sonify 毛玻璃档原样（14dp 均匀 + 0.7 底色涂层），**不是**自创材质，
//     是用户点名要搬的那条（`SonifyTitle.kt:643` / `ArtistDetail.kt:1111`）。
//   ⚠ `tint` 只被 Plain 档用；Progressive 档仍然无涂层（保持官方观感）。

/**
 * 顶栏玻璃带统一材质（两档见 [MeloXTopBlurStyle]）。`tint` = 页面底色，仅普通档涂层用。
 *
 * 调用方给的 Box 高度是「玻璃带总高」= 状态栏 + 工具栏 + [plainTail]（渐进档要用那截
 * 尾巴把半径衰减到 0）。两档对这段尾巴的处理不同：
 *  · 渐进档：**整条**都画（尾巴里半径收到 0，自然无硬边）；
 *  · 普通档：均匀模糊没有「衰减」这回事，尾巴只会让糊区变长 ⇒ **直接不画**，
 *    带子裁到尾巴顶端结束（= 工具栏底），硬边与 sonify 原版 bar 的底边一致。
 *  ⛔ 不要反过来在整条带子上叠一层淡出（2026-12-13 的错法：范围没变短，只是尾巴变软）。
 */
fun Modifier.meloXTopFadeBackdrop(
    backdrop: Backdrop,
    progress: Float = 1f,
    maxRadius: Dp = MeloXTopBlurProgressiveRadius,
    tint: Color,
    /** 调用方 Box 高度里属于「模糊尾巴」的长度；普通档把它整段裁掉。 */
    plainTail: Dp = MeloXGlassHeaderScrimBlurExtension,
): Modifier {
    // 🔴 2026-12-14 十修：普通档按主题取两套数值。深色 backdrop 是往黑压、
    //   浅色是往白提，同一套 radius/saturation 在两种主题下观感差得很远
    //   （实测：深色色晕峰值 sat 0.29 但绝对幅度仅 R−G=14；浅色 sat 0.18、B−R=40）。
    //   `tint` 就是页面底色，亮度 < .5 即深色主题。
    val darkTint = tint.luminance() < .5f
    return when (MeloXSettingsRuntime.topBlurStyle) {
    MeloXTopBlurStyle.Progressive ->
        progressiveBlurBackdrop(backdrop = backdrop, progress = progress, maxRadius = maxRadius)

    // 🔴 2026-12-13 三修（用户：「我叫你缩短距离，你怎么加一层延伸带，有 sonify 给参考
    //   都弄不好吗」）：普通档 = **sonify 原样，只是带子短**。
    //   sonify 的普通模糊就是「与 bar 等高的均匀高斯 + 0.7 底色，底边一刀切」——
    //   没有任何淡出尾巴。所以这里唯一要做的事是把绘制高度从「状态栏+工具栏+尾巴」
    //   缩到「状态栏+工具栏」：靠 [plainClipShape] 把 shape 的 outline 裁短即可，
    //   backdrop 效果、涂层、graphicsLayer 的 clip 全都跟着这个 shape 走。
    MeloXTopBlurStyle.Plain ->
        drawPlainBackdrop(
            backdrop = backdrop,
            // 带底 = 节点高 − 尾巴 − [MeloXTopBlurPlainLift]（普通档整体上收 8dp）。
            shape = { MeloXPlainClipShape(plainTail + MeloXTopBlurPlainLift) },
            effects = {
                val radius = if (darkTint) MeloXTopBlurPlainRadiusDark else MeloXTopBlurPlainRadiusLight
                backdropBlur(radius.toPx())
                // 🔴 2026-12-13 五修（用户：「不够，想要那种背景饱和度更强的效果」）：
                //   均匀高斯把颜色糊成一片，chroma 会被邻近色平均掉 ⇒ 观感发灰、发闷。
                //   `vibrancy` 在 Rec.709 亮度上做 chroma 扩张（blur 之后跑，先糊再提色），
                //   背景的色相饱和度回来，才是「毛玻璃透出彩色背景」而不是「白墙」。
                backdropVibrancy(
                    if (darkTint) MeloXTopBlurPlainSaturationDark else MeloXTopBlurPlainSaturationLight,
                )
            },
            // 渐显（滚动跟手 0..1）在普通档整层 alpha 上做，与渐进档 `progress` 同语义。
            layerBlock = { alpha = progress.coerceIn(0f, 1f) },
            onDrawSurface = {
                val bandHeight = (size.height - (plainTail + MeloXTopBlurPlainLift).toPx())
                    .coerceAtLeast(0f)
                drawRect(
                    color = tint,
                    alpha = MeloXTopBlurPlainTintAlpha,
                    topLeft = Offset.Zero,
                    size = Size(size.width, bandHeight),
                )
                // 🔴 2026-12-13（用户：「sonify 的分隔线也加上，不过分隔线要比它细」）：
                //   sonify 毛玻璃档在 bar 底压了一条 1dp、12% 黑/白的发丝线
                //   （`Title.kt:1443` `!BarBlurEffect` 分支）；这里同位置同透明度，只是**细一半**
                //   （0.5dp）。颜色按涂层色亮度取反 ⇒ 浅色主题黑线、深色主题白线，与 sonify 的
                //   `Black withNight White` 等价，但不依赖主题判断。
                val hair = MeloXTopBlurPlainDividerHeight.toPx()
                if (bandHeight >= hair) {
                    drawRect(
                        color = if (tint.luminance() < .5f) Color.White else Color.Black,
                        alpha = MeloXTopBlurPlainDividerAlpha,
                        topLeft = Offset(0f, bandHeight - hair),
                        size = Size(size.width, hair),
                    )
                }
            },
        )
    }
}

/**
 * 普通档的裁剪形状：矩形，高度 = 本节点高度 − [inset]（底部这一截不参与绘制）。
 * 与 `RectangleShape` 等价，只是底部短一截 ⇒ 玻璃带与顶栏条等高。
 *
 * ⚠ data class：两套背板的 `ShapeProvider` 都用 `_shape != shape` 判断要不要重算 outline，
 *   而每次 `createOutline` 都会新建一个实例 —— 不实现 equals 的话 outline 每帧重算。
 */
internal data class MeloXPlainClipShape(private val inset: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(
            Rect(0f, 0f, size.width, (size.height - with(density) { inset.toPx() }).coerceAtLeast(0f)),
        )
}

/**
 * 顶栏模糊两档的**共享常量** —— glasmio 与 kyant 两套背板引擎各写一份等价实现，
 * 但数值只能从这里取，否则「统一」会变成两套观感。
 */
internal val MeloXTopBlurProgressiveRadius = 10.dp

/**
 * 普通档：整条均匀模糊半径。
 *
 * 🔴 2026-12-13 四修（用户：「普通模糊调通透一点」）：sonify 原样 14dp ⇒ 12dp。
 * 🔴 2026-12-13 八修（用户：「普通档再通透一点」）：12dp ⇒ 11dp。
 *   均匀模糊的「厚」主要来自半径，再收一档后底下的色块和形状轮廓更清楚。
 * 🔴 2026-12-14 九修（用户：「普通模糊还是不够通透，sonify 的普通模糊就比较通透，
 *   参考他的数值」）⇒ **16dp 是错的口径**，之前几轮全在拿错尺子调。
 *
 *   两套引擎的半径语义不同：
 *   · sonify / kyant backdrop（`com.kyant.backdrop.effects.blur`）——
 *     effects 跑在 **0.38 倍降采样**缓冲上（`BackdropEffectScopeImpl.downsampleScale`），
 *     且 `blur()` 内又乘 `DOWNSAMPLE_SCALE = 0.42f`
 *     ⇒ 上屏后的等效扩散 = 名义半径 × 0.42。`TitleBarFrostedBlurDp = 14.dp`
 *     的真实糊度只有 **≈5.9dp**。
 *   · glasmio（`effects/blur.kt` + `drawPlainBackdrop` 的 `samplingScale`）——
 *     默认 `FullResolutionSampling = 1f`，`BlurEffect(radius, radius)` 直接吃 px
 *     ⇒ 传 16dp 就是 16dp 的实打实糊度，比 sonify 厚 **2.7 倍**。
 *
 *   所以「sonify 更通透」不是涂层淡，是**糊度差了近 3 倍**。这里取 sonify 的
 *   等效值：14 × 0.42 ≈ 5.9 ⇒ **6dp**。
 *   ⚠ 以后想「再糊一点」按 6dp 起量，⛔ 不要回到 14~16dp，那是另一套口径。
 */
internal val MeloXTopBlurPlainRadiusLight = 8.dp

/**
 * 普通档：**深色主题**的模糊半径。
 *
 * 🔴 2026-12-14 十修（用户补了 iOS 深色设置页截图，要求按实测拟合）：
 *   深色下 iOS 的色晕过渡带明显更宽 —— 实测 `Screenshot_20261214_174028.jpg`
 *   顶栏里那个红图标（原始宽 98px @3x），模糊后边缘过渡到归零用了 **74px**，
 *   而浅色那张（`Screenshot_20261214_112433.jpg`）蓝块只有 **40px**。
 *   74px @3x = 24.7pt ⇒ 单高斯 σ ≈ 12.3dp。
 *
 *   为什么深色要更糊：iOS 深色 backdrop 是**往黑压**，不是往白提。压暗会把
 *   弱色信号直接吃掉（实测深色色晕峰值只有 R−G = 14，而浅色 B−R = 40），
 *   所以它必须用更大半径把能量摊得更开、让色度以更低峰值覆盖更大面积，
 *   否则色晕在暗底上会整块消失。
 *
 *   ⚠ 浅色 8dp / 深色 12dp 是两套独立数值，不要用一个数硬套两种主题。
 */
internal val MeloXTopBlurPlainRadiusDark = 12.dp

/** 浅色基准（供 kyant 口径的圆钮折算；深色圆钮沿用同一观感）。 */
internal val MeloXTopBlurPlainRadius = MeloXTopBlurPlainRadiusLight

/**
 * 普通档：页面底色涂层不透明度。
 *
 * 🔴 2026-12-13 四修（用户：「普通模糊调通透一点」）：sonify 原样 0.7 ⇒ 0.5。
 * 🔴 2026-12-13 五修（用户：「不够，想要那种背景饱和度更强的效果」）：0.5 ⇒ 0.4。
 * 🔴 2026-12-13 八修（用户：「普通档再通透一点」）：0.4 ⇒ 0.35。
 *   涂层是叠在背景上的页面底色，α 越高越像实体色块；0.35 基本就是
 *   「仍能压住滚动文字对比度」的底线了。
 *   ⚠ 再往下（< .3）浅色主题下白字会明显发虚。
 * 🔴 2026-12-14 九修：保持 .15 不动。sonify 的 .7 看着更通透是**糊度**的功劳，
 *   不是涂层 —— 我们的涂层本来就比它淡 4 倍多，抬高只会更闷。
 */
internal const val MeloXTopBlurPlainTintAlpha = .15f

/**
 * 普通档：背景饱和度倍数（1 = 原色）。
 *
 * 🔴 2026-12-13 五修（用户：「不够，想要那种背景饱和度更强的效果」）：
 *   均匀高斯把邻近色平均掉，chroma 会掉；`vibrancy` 在 Rec.709 亮度上把
 *   色度向外扩 [MeloXTopBlurPlainSaturation] 倍，观感才对得上 iOS 那种
 *   「透出鲜艳背景」的毛玻璃。2.1 是明显但不至于出色带的档位。
 * 🔴 2026-12-14 九修：2.1 ⇒ 1.5。2.1 是给「16dp 厚糊把颜色平均掉」补色用的；
 *   半径收到 6dp 后色度本来就保住了，再乘 2.1 会出色带（sonify 那条路根本没有
 *   vibrancy）。1.5 只做轻微提亮，对齐 sonify 的「原色透出」。
 */
internal const val MeloXTopBlurPlainSaturationLight = 1.15f

/**
 * 普通档：**深色主题**的背景饱和度倍数。
 *
 * 🔴 2026-12-14 十修（按 iOS 深色截图实测）：取 **1.0**（= 不做饱和度增强）。
 *
 *   依据是浅色那张的对照实验：iOS 未模糊图标的峰值饱和度是 0.68–0.70，
 *   而顶栏模糊区里只剩 **0.181**（`Screenshot_20261214_112433.jpg` 蓝块，
 *   RGB 212/230/252）。如果 iOS 真做了 vibrancy，峰值不可能掉这么多 ——
 *   它是靠「摊薄 + 提亮」让淡色可见，没有放大器。
 *
 *   深色更要命：压暗本身就会**抬高饱和度比值**（max 掉得比 min 少）。
 *   实测深色色晕峰值 sat = 0.29，比浅色的 0.18 还高 —— 而它的绝对幅度
 *   只有 R−G = 14。此时再乘 1.5 会把 0.29 拉到 0.44，暗底上立刻变成脏红色块。
 */
internal const val MeloXTopBlurPlainSaturationDark = 1f

/** 浅色基准（保持旧名，调用方与圆钮不受影响）。 */
internal const val MeloXTopBlurPlainSaturation = MeloXTopBlurPlainSaturationLight

/**
 * 普通档：带底发丝线（分隔线）。
 *
 * 🔴 2026-12-13（用户：「sonify 的分隔线也加上，不过分隔线要比它细」）：
 *   sonify 原版是 1dp / 12% 黑或白（`Title.kt` 的 `!BarBlurEffect` 分支）。
 *   这里同位置同透明度，高度取一半 = 0.5dp。
 *   ⛔ 只在普通档画；渐进档底部本来就收到 0，再加一条线会破掉渐隐。
 */
internal val MeloXTopBlurPlainDividerHeight = .5.dp
internal const val MeloXTopBlurPlainDividerAlpha = .12f

/**
 * kyant backdrop 的模糊折算系数（`DOWNSAMPLE_SCALE`，见 sonify
 * `com.kyant.backdrop.BackdropEffectScope.kt:12`）。
 *
 * ⚠ 工程里两套引擎并存：顶栏玻璃带走 **glasmio**（全分辨率，半径 = 像素），
 * 圆钮 / 底栏 / 迷你条走 **kyant**（0.38 降采样 + 半径 ×0.42）。
 * 同一个「观感糊度」在两套引擎里要用不同数字，否则圆钮会明显比顶栏清晰或更糊。
 */
internal const val MeloXKyantBlurScale = .42f

/**
 * 顶栏圆钮（kyant 引擎）用的普通档半径 —— 由 glasmio 口径的
 * [MeloXTopBlurPlainRadius] 折算，保证圆钮与它身后的玻璃带糊度一致。
 * `6dp / 0.42 ≈ 14.3dp`（kyant 名义值，上屏等效仍是 6dp）。
 */
internal val MeloXTopBlurPlainRadiusKyant = MeloXTopBlurPlainRadius / MeloXKyantBlurScale

internal val MeloXGlassHeaderScrimToolbarHeight = 62.dp
internal val MeloXGlassHeaderScrimBlurExtension = 34.dp

/**
 * 顶栏圆钮（返回 / 更多）的直径。
 *
 * 🔴 2026-12-14（用户：「所有返回按钮和歌单菜单按钮调小一点」）：库 token
 *   `iconButtonSize` 是 44dp，顶栏沿用后观感偏大 ⇒ 统一收到 40dp。
 *   ⚠ 只用于**顶栏**圆钮；hero 里的 54dp 随机/收藏、搜索框关闭键不取这个值。
 */
internal val MeloXTopBarButtonSize = 40.dp

/**
 * 顶栏圆钮相对垂直居中的**上移量**。
 *
 * 🔴 2026-12-14（用户：「然后上移一点点」）：44→40 之后圆钮上边缘下缩、视觉重心
 *   偏低，整体上提 2dp 才跟标题基线齐平。
 *   ⚠ 用按钮自身 offset 实现，⛔ 不要改 Row 的 padding —— 那会把标题一起带上去。
 */
internal val MeloXTopBarButtonLift = 2.dp

/**
 * 顶栏圆钮 / 折叠标题 / 播放键的**图标颜色唯一来源**。
 *
 * 🔴 2026-12-14（用户：「按钮里的图标颜色要统一好，分深浅色模式，不要同时出现黑和白」）：
 *   之前同一个顶栏上有四套取色 —— 「更多」硬编码 `Color.Black`；返回 / 随机取
 *   `colorScheme.onSurface`（跟**系统主题**）；艺人页返回取封面色 `contentColor`
 *   （跟**封面亮度**）；毛玻璃档又跟封面调色板。于是「浅色主题 + 深色封面」的
 *   歌单页上出现黑图标压深底，而艺人页是白的 ⇒ 一屏黑白并存、还看不清。
 *
 * 规则：**跟页面的深浅走，不跟系统主题**。
 * 详情页底色来自封面/头像取色，跟系统主题是两件独立的事 —— 浅色主题 + 深色封面时
 * 页面本身就是深色，图标必须转白。
 *
 * @param prefersDarkAppearance 页面自己的深浅。歌单/专辑传
 *        `MeloXDetailPalette.prefersDarkAppearance`；艺人页传
 *        `accent.luminance() <= .179f`（与 `ArtistArtworkColors.content` 同一阈值）。
 */
internal fun meloXChromeIconColor(prefersDarkAppearance: Boolean): Color =
    if (prefersDarkAppearance) Color.White else Color.Black

/**
 * 普通档：带底相对工具栏底**上移**的距离。
 *
 * 🔴 2026-12-13 九修（用户：「普通模糊还是太下了点，往上一点，记得小标题也对应调整」）：
 *   上一轮把 sonify 的 bar 从 54dp 统一到 62dp 后，普通档的糊区底边跟着落到状态栏 + 62 ——
 *   比用户熟悉的原版（状态栏 + 54）低了 8dp，观感「整块往下压」。
 *   ⇒ 普通档带底回收到状态栏 + 54（= 62 − 8）；渐进档**不动**（它的衰减要靠整条带子
 *     归一化，收短会让衰减变急）。
 *   ⚠ 内容（圆钮 + 小标题）必须跟着上移同样的量，否则会贴在带底下沿 ——
 *     见 [meloXTopBarHeight]：各页顶栏 Row 高度按档位取，居中即自动对齐新带底。
 */
internal val MeloXTopBlurPlainLift = 8.dp

/**
 * 普通档的工具栏高度 = 62 − 8 = 54dp。
 * ⚠ 字面值写死：顶层 val 若反向引用 [MeloXGlassHeaderScrimToolbarHeight]，初始化顺序
 *   可能先取到 0f（2026-12-13 已踩过一次）。
 */
internal val MeloXTopBlurPlainBarHeight = 54.dp

/**
 * **当前档位**下的工具栏高度 —— 顶栏内容 Row 与玻璃带都读这一个值：
 * · 渐进档 = [MeloXGlassHeaderScrimToolbarHeight]（62dp）；
 * · 普通档 = [MeloXTopBlurPlainBarHeight]（54dp，带底上移 8dp 后的高度）。
 * Row 变矮 ⇒ 垂直居中的圆钮 / 小标题自动上移 4dp，与带底严格同心。
 */
@Composable
internal fun meloXTopBarHeight(): Dp =
    if (MeloXSettingsRuntime.topBlurStyle == MeloXTopBlurStyle.Plain) {
        MeloXTopBlurPlainBarHeight
    } else {
        MeloXGlassHeaderScrimToolbarHeight
    }

/**
 * 悬浮顶栏：渐进模糊玻璃 + 折叠后的小标题 + 宿主 actions。
 *
 *  · 玻璃层：采样 [backdrop]（**必须由页面自建、包住页面内容** —— 若用宿主整树录制，
 *    玻璃自身也在录制树内 ⇒ 自反馈叠影）。模糊强度 = [blurProgress]（连续），
 *    顶部最强、向下渐弱到 0，同 glasmio 原版。
 *  · 小标题：[collapseProgress] 弹簧驱动 alpha/scale 淡入（0.92→1），与列表里滚走的大标题互补。
 */
@Composable
fun MeloXGlassHeaderScrim(
    title: String,
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    collapseProgress: Float,
    blurProgress: Float,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
    /**
     * 左侧导航（返回键等）。与右侧 actions 同款动画：折叠后随小标题同步淡入缩小。
     * 默认 null = 原行为不变（现有四页无 navigation）。
     */
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val statusBarHeight = rememberMeloXStableStatusBarHeight()
    val progress = collapseProgress.coerceIn(0f, 1f)
    val blur = blurProgress.coerceIn(0f, 1f)
    // 🔴 2026-12-13（用户：「上滑后…音乐库位置还是有首页的倒影，根本没删掉小标题」）：
    //   横屏关分屏 ⇒ 顶部由 tab 胶囊栏接管，根页面的**折叠小标题**同样不画
    //   （大标题已在 `MeloXIosTopBar` 里整块跳过）。否则上滑后这条居中 17sp 小字
    //   正好压在胶囊栏下方，就是用户看到的「倒影」。
    //   ⚠ 只对**无 navigation 的一级页**生效（二级页小标题是导航，保留）。
    val hideCollapsedTitle = navigation == null && meloXLandscapeHidesRootTitle()
    Box(
        modifier
            .fillMaxWidth()
            .height(
                statusBarHeight + MeloXGlassHeaderScrimToolbarHeight + MeloXGlassHeaderScrimBlurExtension,
            ),
    ) {
        if (blur > 0f) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(statusBarHeight + MeloXGlassHeaderScrimToolbarHeight + MeloXGlassHeaderScrimBlurExtension)
                    // 🔴 2026-11-16（用户：「渐进模糊不对，参考 meilox / glasmio」）：
                    //   材质 = glasmio 官方渐进模糊（顶部最强→底部归零，纯高斯无 tint），
                    //   渐显仍走 blurProgress（滚动到才出现，展开态不盖标题）。
                    .meloXTopFadeBackdrop(
                        backdrop = backdrop,
                        progress = blur,
                        // 普通模糊档的涂层色 = 页面底色（渐进档忽略此参数）。
                        tint = MaterialTheme.colorScheme.background,
                    ),
            )
        }
        // 🔴 2026-11-15 晚五轮（用户：「头像在上滑的时候，放在标题右边（完全上滑
        //   看不到原来的，和标题一起出现一个缩小版的）」）：
        //   标题行容器（状态栏之下、高 = 工具栏）。标题**绝对居中**（屏幕中心），
        //   actions（头像）**固定居右** —— 头像宽度完全不参与标题定位。
        //   ⛔ 不能用 Row { Box(fillMaxSize) + actions }：fillMaxSize 占满整行会把
        //      actions 挤出屏幕右侧（22:41 实机「头像没跟标题一起出现」的根因）。
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = statusBarHeight)
                .height(MeloXGlassHeaderScrimToolbarHeight),
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
                    .graphicsLayer {
                        val p = progress.coerceIn(0f, 1f)
                        alpha = p
                        val scale = 1f - 0.28f * p
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                navigation?.invoke()
            }
            if (!hideCollapsedTitle) {
                Text(
                    text = title,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer {
                            alpha = progress.coerceIn(0f, 1f)
                            val scale = .92f + .08f * progress.coerceIn(0f, 1f)
                            scaleX = scale
                            scaleY = scale
                        }
                        // glasmio 原版：小标题由「弹簧断点」驱动（滚动静止期恒 0/1，
                        // blur 半径不变、不重建 RenderEffect；只在一越断点的 ~0.4s
                        // 弹簧动画里变化一次）⇒ 无掉帧风险。
                        .blur(8.dp * (1f - progress.coerceIn(0f, 1f))),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 20.dp)
                    .graphicsLayer {
                        // 🔴 2026-11-15 晚五轮（用户：「头像在上滑的时候，放在标题右边
                        //   （完全上滑看不到原来的，和标题一起出现一个缩小版的）」）：
                        //   头像随折叠**与标题同步淡入**（alpha=p：折叠前不可见，
                        //   折叠后可见），同时从原大缩到 0.72 倍（缩放原点贴右缘，
                        //   「往右收」）⇒ 完全上滑后只看得到小标题右侧的缩小版头像。
                        //   ⚠ 方向：p 增大 = alpha 升、尺寸降（1→0.72）；⛔ 不是
                        //   `scale=0.7+0.3p`（折叠后反而原大）也不是 alpha=1
                        //   （折叠前就与列表大版头像重叠 = 上一个版本的 bug）。
                        val p = progress.coerceIn(0f, 1f)
                        alpha = p
                        val scale = 1f - 0.28f * p
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
                    },
                content = actions,
            )
        }
    }
}