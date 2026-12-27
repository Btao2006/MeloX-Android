/*
 * MeloX Backdrop controls
 *
 * Adapted from the LiquidButton and LiquidBottomTabs examples in
 * Kyant0/AndroidLiquidGlass. Upstream is licensed under Apache-2.0.
 * https://github.com/Kyant0/AndroidLiquidGlass
 */
package com.lladlam.melox.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorMatrixColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
// `util.lerp` 是 Float 版本，`graphics.lerp` 是 Color 版本 —— 参数类型不同，可共存。
import androidx.compose.ui.util.lerp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.colorFilter
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.lladlam.melox.BuildConfig
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.glass.publicdemo.PublicInteractiveHighlight
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/** The screen backdrop sampled by all MeloX liquid controls. */
val LocalMeloXBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Glasmio backdrop that records the player scene. Glasmio glass dialogs sample it
 * when provided, so the glass shows the real player pixels instead of a flat color.
 */
val LocalPlayerGlasmioBackdrop =
    staticCompositionLocalOf<io.github.neoruaa.glasmio.glass.render.Backdrop?> { null }

/**
 * 底部 chrome（底栏 / 播放栏 / 搜索键）共用的**暗度标量 d**：0 = 亮式，1 = 暗式。
 *
 * ⚠ **一切深浅相关的取值都必须由这一个标量推出来**：`lerp(亮端点, 暗端点, d)`。
 *   任何一层再自己去读 `isMeloXDarkTheme()`，都会在 d 停在中间态时错位 ——
 *   「阴影已经变暗、高光还是亮的」读起来是涂抹，不是切换。
 *
 * 未显式 Provide 时退化为 0/1（跟随当前主题），既有调用点行为不变。
 * 生产者见 `BottomBarToneSampler.kt`。
 */
val LocalBottomBarTone = staticCompositionLocalOf<Float> { Float.NaN }

/**
 * 底部 chrome 的**亮度采样源图层**（2026-10-19）。
 *
 * 由 `MeloXApp` 用 `rememberGraphicsLayer()` 建、Provide 给底部 chrome 子树；
 * 只有**导航胶囊那一个玻璃面**会把它传进 `meloXLiquidBottomBar(luminanceLayer = …)`，
 * 在 `onDrawBackdrop` 里把「背板内容」顺手录进去。
 *
 * ⚠ **只允许一个消费点**：多个玻璃面（搜索键 / 迷你栏 / 水珠）各自 record 会互相覆盖，
 *   采到的就变成「最后一个画的那个面的背景」，不再是底栏背后的内容。
 *   ⇒ 这也是它写成 CompositionLocal 而不是自动注入的原因 —— 必须在调用点显式点名。
 *
 * 未 Provide 时恒为 null ⇒ 材质侧完全走原路径（零额外绘制）。
 */
val LocalBottomBarLuminanceLayer = staticCompositionLocalOf<GraphicsLayer?> { null }

/** 读取当前暗度；未被 Provide 时退回主题二值。 */
@Composable
internal fun bottomBarTone(): Float {
    val provided = LocalBottomBarTone.current
    return if (provided.isNaN()) (if (isMeloXDarkTheme()) 1f else 0f) else provided
}

// 底栏 / 播放栏 / 搜索键共用的玻璃涂层定义（单一真相源，避免各处漂移）。
// 深色下需要一层 Black 0.10 的 tint 压暗，浅色下是白 0.12 提亮。
//
// 2026-09-25：端点抽成常量。原先这两个函数内部直接 `if (isMeloXDarkTheme())` 返回
// **离散二值**，无法参与「明暗两种样式之间平滑过渡」——必须能从外部喂一个 0~1 的 d。
internal val BottomGlassTintLight = Color.White.copy(alpha = 0.12f)
internal val BottomGlassTintDark = Color.Black.copy(alpha = 0.10f)

@Composable
internal fun bottomLiquidGlassTint(): Color =
    lerp(BottomGlassTintLight, BottomGlassTintDark, bottomBarTone())

/**
 * ⚠ 返回值的 alpha 会被调用方 `.copy(alpha = BOTTOM_GLASS_SURFACE_ALPHA)` **覆盖掉**，
 *   所以这里 0.56 / 0.58 实际不生效、只有**基色**（White vs surface）参与最终观感。
 *   （既有行为，本次不动；记一笔，别误以为它是涂层浓度。）
 */
@Composable
internal fun bottomGlassFallbackColor(): Color {
    val d = bottomBarTone()
    return lerp(
        Color.White.copy(alpha = 0.56f),
        MaterialTheme.colorScheme.surface.copy(alpha = 0.58f),
        d,
    )
}

/**
 * 底栏 / 播放栏 / 搜索键三块玻璃**共用的涂层浓度**（单一真相源）。
 *
 * 2026-09-23：浅色下用户要求「以播放栏的偏浓观感为准」整体加浓。
 * 深浅两档独立取值——浅色需要更实的白纱来压住透出来的亮内容，
 * 深色维持原来的克制浓度即可，故分开写。
 *
 * 2026-09-25（v0.10.2）：**深浅两档同时** 0.26 → **0.52**，用户要求「涂层再加厚一点」。
 *   背景：同日先把 blur 从 8dp 降到 2dp（更透、更少奶油感），玻璃因此变得更"清"；
 *   这一步是把浓度补回来做平衡 —— 但注意**不要再用 blur 去补偿**，两者方向相反会互相抵消
 *   （实测 blur 对遮盖度贡献 ≈ 0：8→24px 仅 26.34%→23.21%）。
 *   ⚠ **低浓度区近似线性，小步长必然无感**。实测两点 (0.20→透出 14.8%)、(0.88→2.05%)
 *     拟合得透出率 T ≈ 0.187·(1−α)^1.04：
 *       0.26 → 13.65%（基准）｜0.34 → 12.11%（**仅降 11%，肉眼不可辨**，故弃用）
 *       0.46 → 9.83%（0.72×）｜**0.52 → 8.69%（0.64×，本次取值）**｜0.60 → 7.19%（0.53×）
 *     ⇒ 以后要"看得出变化"，**步长至少 0.12 起**，别再按 0.08 试探。
 *   ⚠ 深浅共用本常量；若要单独调某一档，得像 `bottomLiquidGlassTint()` 那样拆成两个值。
 *   ⚠ `meloXLiquidBottomBar(tint = …)` 的 `tint` 形参**函数体内从未被消费**，传了也无效 ——
 *     玻璃浓度**只**由 `surfaceColor`（即本常量）决定，别去调 `bottomLiquidGlassTint()`。
 */
internal const val BOTTOM_GLASS_SURFACE_ALPHA = 0.52f


/**
 * 水珠 `lens` 的等比换算系数 = MeloX 水珠高 ÷ kyant0 官方基准水珠高。
 *
 * kyant0 `LiquidBottomTabs` 水珠 56dp、`lens(10dp, 14dp, chromatic=true)`；
 * 旧档水珠 47dp ⇒ 曾写死 `lens(8.4dp, 11.8dp)`（= ×0.839）。
 * MeloX 水珠 = `navHeight(展开 57dp) − 8dp` = **49dp** ⇒ **49/56 = 0.875**。
 *
 * ⚠ `refractionHeight` 是「从水珠轮廓向内取样的深度」。水珠越小，同一条「胶囊边 ↔
 *   边界外背景」分界线在相对尺度上越靠外 —— 照搬 56dp 的绝对值会让折射带相对过深。
 *   改 `DropletHeight`（即 `MeloXApp.kt` 里的 `navHeight - 8.dp`）必须同步改这里。
 *
 * 🔴 2026-10-27 横屏修（用户报「横屏长按指示器折射范围错了、都折射进 tab」）：
 *   本常量只是**竖屏展开态(49dp)的兜底默认值**。真实场景水珠高度会变 ——
 *   横屏 `splitBottomDock` 下 `navHeight = 48dp ⇒ 水珠 = 40dp`（不是 49dp）。
 *   ⇒ 调用方**必须**把实际水珠高度传给 `meloXLiquidTabSelection(dropletHeight=...)`，
 *   由它现算 `dropletHeight/56dp`；否则横屏按 49dp 算 ⇒ 折射带相对过深 ⇒
 *   长按时整条折射带折进 tab 内（只剩被放大的图标内容 = 用户说的「折射到 tab 内」）。
 */
internal const val MeloXDropletLensScale = 49f / 56f

/** 浅色下额外叠的一层白纱浓度（=0 表示不叠），用于整体加浓的 A/B 调档。 */
@Composable
internal fun bottomGlassSurfaceColor(): Color =
    bottomGlassFallbackColor().copy(alpha = BOTTOM_GLASS_SURFACE_ALPHA)

/* ------------------------------------------------------------------------------------------
 * 毛玻璃档的「透明 ↔ 色调」档位 → (blur 半径, 涂层 alpha 倍率)
 *
 * 🔴 2026-12-12（用户：「把毛玻璃底栏的透明度接入设置，不然只有概览区才生效」）
 *   设置页那根滑杆的档位（`glassDiffusion`）以前只喂给概览卡，真正的底栏还写死
 *   8dp + 0.52。这里把档位翻译成两个绘制量，由 `meloXLiquidBottomBar` 的毛玻璃分支
 *   统一取用 ⇒ 底栏 / 迷你栏 / 导航胶囊 / 搜索球全部跟着设置走。
 *
 * ⚠ **两个映射在 d = 0.5（库默认档）时都精确等于旧行为**，所以没动过滑杆的用户
 *   逐像素不变；只有主动往「透明」或「色调」拖才会看出差别。
 * ------------------------------------------------------------------------------------------ */

/** 毛玻璃档 blur 半径：d=0 → 2dp（更清透）… d=.5 → 8dp（原常量）… d=1 → 14dp（更浑浊）。 */
internal fun frostedGlassBlurRadius(diffusion: Float): Dp =
    (8f + (diffusion.coerceIn(0f, 1f) - .5f) * 12f).dp

/**
 * 毛玻璃档涂层 alpha **倍率**：d=0 → 0.62×（更透明）… d=.5 → 1.0×（原样）… d=1 → 1.39×（更实）。
 *
 * 用倍率而不是绝对 alpha：各调用点底色浓度不一样，倍率能保留它们各自的基准，
 * 只按档位整体加浓/减淡。
 */
internal fun frostedGlassAlphaScale(diffusion: Float): Float =
    1f + (diffusion.coerceIn(0f, 1f) - .5f) * .77f

/**
 * Glasmio 中性导航材质的 **face 矩阵**，复刻 iOS 27 的 Regular 配方
 * （`NavigationMaterialRenderer.kt:322-333` 的 `endpoint_navigationMaterialFaceRaw`）。
 *
 * ### 为什么必须是颜色矩阵，而不是「再叠几层色」
 * Glasmio 底栏不是「背板 + 半透明白纱」，而是**对采样背板本身做色调重映射**：
 * ```
 * lum = dot(c, (0.2126, 0.7152, 0.0722))
 * c   = lum*(white-black) + black + (c-lum)*saturation
 * c   = mix(c, white, faceFillAlpha)
 * ```
 * Regular 浅色：`saturation 1.2 / black 0.4 / white 1.03 / 白 fill 20%`。
 * 语义是「暗部抬到 0.4、白场压到 1.03、饱和提到 1.2」——背板内容**仍然透得出来**
 * （这就是通透感），只是被拉亮拉平，而不是被盖死。
 *
 * MeloX 现状 `drawRect(surfaceColor @0.52)` 是**覆盖**：背板被白纱直接盖住，
 * 所以看上去永远是「一层涂层」，无论怎么调 alpha 都不会有 Glasmio 的层次。
 *
 * ### 矩阵推导
 * 设 `k = white - black`、`s = saturation`，每通道：
 * `out = s*C + (k - s)*lum + black`，其中 `lum = .2126R + .7152G + .0722B`。
 * 故 `(k-s)*lum` 展开成三个亮度权重系数；最后乘 `(1 - fillA)` 并把 `fillA`
 * 加到偏移位（等价 `mix(c, white, fillA)`）。
 *
 * ⚠ 深色配方（`1.3 / .125 / 1.125 / fill 0`）在 Glasmio 里还有 `luminanceRollOff`
 *   压亮，本移植**未含**该非线性项 ⇒ 深色观感会略亮于 Glasmio，属已知偏差。
 */
private fun glasmioFaceMatrix(tone: Float): ColorMatrix {
    val t = tone.coerceIn(0f, 1f)
    val s = lerp(1.2f, 1.3f, t)
    val black = lerp(0.4f, 0.125f, t)
    val white = lerp(1.03f, 1.125f, t)
    val fill = lerp(0.2f, 0f, t)
    val k = white - black
    val m = k - s
    val wr = 0.2126f
    val wg = 0.7152f
    val wb = 0.0722f
    val a = 1f - fill
    val offset = black * a + fill
    return ColorMatrix(
        floatArrayOf(
            (s + m * wr) * a, (m * wg) * a, (m * wb) * a, 0f, offset,
            (m * wr) * a, (s + m * wg) * a, (m * wb) * a, 0f, offset,
            (m * wr) * a, (m * wg) * a, (s + m * wb) * a, 0f, offset,
            0f, 0f, 0f, 1f, 0f,
        )
    )
}

/** Shared interaction state for a liquid surface and the content that rides on it. */
class MeloXLiquidInteraction internal constructor(
    internal val highlight: PublicInteractiveHighlight,
)

@Composable
fun rememberMeloXLiquidInteraction(
    /**
     * 见 `PublicInteractiveHighlight.softwareFocusGlow`。
     * 默认 false = 保持上游行为；迷你栏传 true（低版本没有 AGSL 时用纯 Compose
     * 径向渐变复刻手指光斑，照样跟随手指移动）。
     */
    softwareFocusGlow: Boolean = false,
    /**
     * 见 `PublicInteractiveHighlight.focusGlowRadiusRatio`。
     *
     * 默认 1.5 = 上游口径（宿主是 200×48dp 胶囊时「渐变环」正好落在按钮内）。
     * ⚠ **宿主小就要调小**：40dp 圆钮沿用 1.5 时平顶半径(30dp) > 按钮半对角(28.3dp)
     *   ⇒ 整个按钮都在平顶里，手指怎么动观感都不变（= 用户报的「不跟随」）。
     *   迷你栏那颗 40dp 圆钮传 0.5（见 `MINI_FOCUS_GLOW_RADIUS_RATIO`）。
     */
    focusGlowRadiusRatio: Float = 1.5f,
    /**
     * 见 `PublicInteractiveHighlight.allowPointerGlowOverflow`。
     *
     * 默认 false = 上游口径（光斑被节点矩形限制、面板提亮是整块矩形）。
     * 迷你栏传 true：调用点同时要把 `press.highlight.modifier` 放在
     * `clip(CircleShape)` **之前**，光斑才能真的画出圆钮之外。
     */
    allowPointerGlowOverflow: Boolean = false,
    /**
     * 见 `PublicInteractiveHighlight.focusGlowPlateau`。
     *
     * 默认 0.5 = 上游（宿主是 200×48dp 胶囊 ⇒ 平顶覆盖整颗胶囊）。
     * 小宿主必须调小，否则亮核只占按钮中心一小块（用户：「只有一小团」）。
     */
    focusGlowPlateau: Float = 0.5f,
    /** 光斑纵向压缩（1 = 正圆）。见 `PublicInteractiveHighlight.focusGlowSquash`。 */
    focusGlowSquash: Float = 1f,
    /** 面板提亮峰值（上游 0.08）。小宿主面积小，需要更亮才等效。 */
    panelGlowAlpha: Float = 0.08f,
    /** 手指光斑峰值（上游 0.15）。同上。 */
    focusGlowAlpha: Float = 0.15f,
): MeloXLiquidInteraction {
    val animationScope = rememberCoroutineScope()
    return remember(
        animationScope,
        softwareFocusGlow,
        focusGlowRadiusRatio,
        allowPointerGlowOverflow,
        focusGlowPlateau,
        focusGlowSquash,
        panelGlowAlpha,
        focusGlowAlpha,
    ) {
        MeloXLiquidInteraction(
            PublicInteractiveHighlight(
                animationScope,
                panelGlowAlpha = panelGlowAlpha,
                focusGlowAlpha = focusGlowAlpha,
                softwareFocusGlow = softwareFocusGlow,
                focusGlowRadiusRatio = focusGlowRadiusRatio,
                allowPointerGlowOverflow = allowPointerGlowOverflow,
                focusGlowPlateau = focusGlowPlateau,
                focusGlowSquash = focusGlowSquash,
            ),
        )
    }
}

/**
 * Official LiquidButton-style glass, generalized so existing MeloX controls
 * keep their exact iOS-derived size, shape and content.
 */
@Composable
fun Modifier.meloXLiquidButton(
    shape: Shape,
    material: MeloXGlassMaterial = MeloXGlassMaterial.Regular,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    blurRadius: Dp? = null,
    lensRadius: Dp? = null,
    refractionHeight: Dp? = null,
    interaction: MeloXLiquidInteraction? = null,
    /** -1 = 默认边缘高光；0 = 关闭边缘高光（白环）。 */
    edgeHighlightAlpha: Float = -1f,
    /** 毛玻璃档专用模糊半径（液态档仍用 `spec.blurRadius`）。见 `meloXGlassSurface`。 */
    frostedBlurRadius: Dp? = null,
    /** 毛玻璃档专用提饱和倍数（1f = 不处理）。见 `meloXGlassSurface`。 */
    frostedSaturation: Float = 1f,
): Modifier {
    val baseSpec = MeloXGlassSpec.forMaterial(material)
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = interaction?.highlight ?: remember(animationScope) {
        PublicInteractiveHighlight(animationScope)
    }
    return meloXGlassSurface(
        shape = shape,
        material = material,
        enabled = enabled,
        tint = tint,
        surfaceColor = surfaceColor,
        spec = baseSpec.copy(
            blurRadius = blurRadius ?: baseSpec.blurRadius,
            lensRadius = lensRadius ?: baseSpec.lensRadius,
            refractionHeight = refractionHeight ?: baseSpec.refractionHeight,
            // Apple reserves the clear variant for visually rich media.
            // Regular controls use blur/vibrancy without the lens distortion.
            useLens = true,
        ),
        pressProgress = if (enabled) interactiveHighlight.pressProgress else 0f,
        dragOffset = if (enabled) interactiveHighlight.offset else Offset.Zero,
        edgeHighlightAlpha = edgeHighlightAlpha,
        frostedBlurRadius = frostedBlurRadius,
        frostedSaturation = frostedSaturation,
    ).then(if (enabled && !meloXChromeFrosted()) interactiveHighlight.modifier else Modifier)
        .then(if (enabled && !meloXChromeFrosted()) interactiveHighlight.gestureModifier else Modifier)
}

/** Applies the same optical press/drag transform to content placed over liquid glass. */
fun Modifier.meloXLiquidContentTransform(interaction: MeloXLiquidInteraction): Modifier =
    graphicsLayer {
        val controlHeight = size.height.coerceAtLeast(1f)
        val dragOffset = interaction.highlight.offset
        val pressProgress = safeProgress(interaction.highlight.pressProgress)
        val baseScale = (1f + (4.dp.toPx() / controlHeight) * pressProgress).finiteOrZero()
        val maxOffset = size.minDimension.coerceAtLeast(1f)
        translationX = (maxOffset * tanh(0.05f * dragOffset.x.finiteOrZero() / maxOffset)).finiteOrZero()
        translationY = (maxOffset * tanh(0.05f * dragOffset.y.finiteOrZero() / maxOffset)).finiteOrZero()
        val maxDragScale = 4.dp.toPx() / controlHeight
        val angle = atan2(dragOffset.y.finiteOrZero(), dragOffset.x.finiteOrZero())
        scaleX = baseScale + maxDragScale * abs(cos(angle) * dragOffset.x.finiteOrZero() / size.maxDimension.coerceAtLeast(1f)) *
            (size.width / controlHeight).fastCoerceAtMost(1f)
        scaleY = baseScale + maxDragScale * abs(sin(angle) * dragOffset.y.finiteOrZero() / size.maxDimension.coerceAtLeast(1f)) *
            (controlHeight / size.width.coerceAtLeast(1f)).fastCoerceAtMost(1f)
    }

/** Shared material entry point for all Native Component-style controls. */
@Composable
fun Modifier.meloXGlassSurface(
    shape: Shape,
    material: MeloXGlassMaterial = MeloXGlassMaterial.Regular,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    pressProgress: Float = 0f,
    dragOffset: Offset = Offset.Zero,
    spec: MeloXGlassSpec = MeloXGlassSpec.forMaterial(material),
    /** -1 = 默认边缘高光；0 = 关闭边缘高光（白环）。 */
    edgeHighlightAlpha: Float = -1f,
    /**
     * **毛玻璃档专用**的模糊半径覆盖（液态档仍读 `spec.blurRadius`）。
     *
     * 🔴 2026-12-13（用户：「材质选择了毛玻璃，返回按钮的模糊度好像没有跟随」）：
     *   顶栏的普通档是 `MeloXTopBlurPlainRadius`（11dp）+ `MeloXTopBlurPlainSaturation`
     *   （2.1 倍），而玻璃控件的 `spec.blurRadius` 只有 2dp —— 那是给**液态档**配的
     *   （液态靠 lens 折射出质感，糊度只需一点）。切到毛玻璃档后没有 lens，
     *   只剩 2dp 糊 ⇒ 按钮几乎是一块实心圆片，与顶栏那种糊明显不是一套。
     *   ⇒ 毛玻璃档单独给半径，不污染 `spec`（否则液态档也会被糊成 11dp）。
     *   null = 用 `spec.blurRadius`（既有控件零变化）。
     */
    frostedBlurRadius: Dp? = null,
    /**
     * **毛玻璃档专用**的提饱和倍数（`colorControls` 的 saturation 通道，1f = 不处理）。
     *
     * 均匀高斯会把邻近色平均掉，chroma 随之下降；顶栏普通档用
     * `MeloXTopBlurPlainSaturation` 把色度往外扩回来，控件要跟它同口径才不像另一套。
     * ⚠ kyant 的 `vibrancy()` 是**固定 1.5** 的矩阵，没法传倍数 ⇒ 用 `colorControls`
     *   只走 saturation（brightness 0、contrast 1 不改变明暗）。
     */
    frostedSaturation: Float = 1f,
): Modifier {
    val backdrop = meloXGlassBackdrop()
    val alphaScale = if (enabled) 1f else 0.48f
    // ⚠ 按压全程一律走清洗后的 p（欠阻尼弹簧会过冲出 [0,1]，见 safeProgress 注释）。
    val p = safeProgress(pressProgress)
    val isPlain = surfaceColor == Color.Transparent && tint == Color.Unspecified
    val dark = isMeloXDarkTheme()
    if (isPlain) return this
    if (backdrop == null) {
        // Keep explicit translucency intact. The previous fallback raised a
        // 5% white tint to 72%, turning every regular glass field into a solid
        // gray slab when no sampled backdrop was available.
        val defaultAlpha = if (dark) 0.84f else 0.88f
        val tintAlphaFloor = if (dark) 0.18f else 0.22f
        val stableSurface = when {
            surfaceColor != Color.Unspecified -> surfaceColor.copy(
                alpha = surfaceColor.alpha * alphaScale,
            )
            tint == Color.Unspecified -> MaterialTheme.colorScheme.surface.copy(alpha = defaultAlpha * alphaScale)
            else -> tint.copy(alpha = maxOf(tint.alpha, tintAlphaFloor) * alphaScale)
        }
        return background(stableSurface, shape)
    }
    if (meloXChromeFrosted()) {
        // 描边要跟着明暗过渡走 ⇒ 组合期读一次（onDrawSurface 是绘制 lambda，调不了 @Composable）。
        val frostTone = bottomBarTone()
        return drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                // 先提色再糊（与顶栏普通档同序：`backdropVibrancy` 在 `backdropBlur` 之前）。
                if (frostedSaturation != 1f) colorControls(0f, 1f, frostedSaturation)
                blur((frostedBlurRadius ?: spec.blurRadius).toPx())
            },
            highlight = null,
            shadow = null,
            innerShadow = null,
            onDrawSurface = {
                if (tint != Color.Unspecified) drawRect(tint.copy(alpha = tint.alpha * alphaScale))
                if (surfaceColor != Color.Unspecified) drawRect(surfaceColor.copy(alpha = surfaceColor.alpha * alphaScale))
                // ★ 2026-12-12（用户：「有些地方还是没有描边」）：毛玻璃档的**所有**
                //   `meloXGlassSurface` 面（导航胶囊 / 搜索球 / 侧栏 / 各种玻璃面板）
                //   都补上轮廓。液态档靠 `Highlight` 给出边缘，毛玻璃档这里是 null ⇒
                //   不加就完全没有轮廓。配方与底栏同一份（`drawMeloXGlassEdge`）。
                drawMeloXGlassEdge(shape, frostTone)
            },
        )
    }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(spec.blurRadius.toPx())
            if (spec.useLens) {
                lens(
                    spec.lensRadius.toPx(),
                    spec.refractionHeight.toPx(),
                    depthEffect = p > 0.01f,
                    chromaticAberration = false,
                )
            }
        },
        highlight = {
            Highlight.Default.copy(
                alpha = if (edgeHighlightAlpha >= 0f) edgeHighlightAlpha
                else ((if (dark) 0.32f else 0.48f) + 0.30f * p)
                    .coerceAtMost(1f),
            )
        },
        shadow = {
            Shadow(
                radius = 24.dp,
                color = Color.Black.copy(alpha = 0.12f),
                alpha = (0.08f + 0.22f * p) * if (enabled) 1f else 0.35f,
            )
        },
        innerShadow = {
            InnerShadow(
                radius = 4.dp + 8.dp * p,
                color = Color.Black.copy(alpha = 0.12f),
                alpha = (0.10f + 0.30f * p) * if (enabled) 1f else 0.35f,
            )
        },
        layerBlock = {
            val controlHeight = size.height.coerceAtLeast(1f)
            val scale = (1f + (4.dp.toPx() / controlHeight) * p).finiteOrZero()
            val maxOffset = size.minDimension.coerceAtLeast(1f)
            translationX = (maxOffset * tanh(0.05f * dragOffset.x.finiteOrZero() / maxOffset)).finiteOrZero()
            translationY = (maxOffset * tanh(0.05f * dragOffset.y.finiteOrZero() / maxOffset)).finiteOrZero()
            val maxDragScale = 4.dp.toPx() / controlHeight
            val angle = atan2(dragOffset.y.finiteOrZero(), dragOffset.x.finiteOrZero())
            scaleX = scale + maxDragScale * abs(cos(angle) * dragOffset.x.finiteOrZero() / size.maxDimension.coerceAtLeast(1f)) *
                (size.width / controlHeight).fastCoerceAtMost(1f)
            scaleY = scale + maxDragScale * abs(sin(angle) * dragOffset.y.finiteOrZero() / size.maxDimension.coerceAtLeast(1f)) *
                (controlHeight / size.width.coerceAtLeast(1f)).fastCoerceAtMost(1f)
        },
        onDrawSurface = {
            drawRect(
                Color.White.copy(alpha = if (dark) 0.045f else 0.12f),
                blendMode = BlendMode.Screen,
            )
            if (p > 0.001f) {
                drawRect(Color.White.copy(alpha = 0.08f * p), blendMode = BlendMode.Plus)
            }
            if (tint != Color.Unspecified && tint.alpha > 0.001f) {
                drawRect(tint.copy(alpha = tint.alpha * alphaScale), blendMode = BlendMode.Hue)
                drawRect(tint.copy(alpha = tint.alpha * 0.75f * alphaScale))
            }
            if (surfaceColor != Color.Unspecified) {
                drawRect(surfaceColor.copy(alpha = surfaceColor.alpha * alphaScale))
            }
        },
    )
}

/**
 * Plain background blur. Unlike Liquid Glass this applies no lens, refraction
 * or vibrancy; it only blurs the recorded scene and optionally lays a tint.
 */
@Composable
fun Modifier.meloXBackdropBlur(
    shape: Shape,
    blurRadius: Dp = 20.dp,
    surfaceColor: Color = Color.Transparent,
): Modifier {
    // ★ 2026-10-23：半径 0 时**根本不进背板采样管道**。
    //   `drawBackdrop(effects = { blur(0.dp) })` 并不等于「什么都不做」：它仍要把背板
    //   录成一层、再 `toImageBitmap()` 读回来才能施加 RenderEffect —— 每次一套
    //   `HardwareRenderer` + `ImageReader` + GPU 上下文（真机实测 8.6ms/次，最坏 90ms，
    //   而且和主窗口抢同一块 GPU）。转屏时 `orientationAnimating` 本来就把这块面板的
    //   半径压到 0dp（见 `MeloXIOSNowPlayingScene` 控件条处注释），也就是**意图上**已经
    //   关掉了高斯，但这段管道照跑 ⇒ 意图没兑现，转屏最重的那几帧全砸在这里。
    //   半径 0 时「模糊 0 的背板 + tint」与「不画背板、只铺 surfaceColor」逐像素等价
    //   （背板自己已经在更下层画过了），所以这是零观感改动。
    if (blurRadius <= 0.dp) return background(surfaceColor, shape)
    val backdrop = meloXGlassBackdrop()
    if (backdrop == null) return background(surfaceColor, shape)
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = { blur(blurRadius.toPx()) },
        highlight = null,
        shadow = null,
        innerShadow = null,
        onDrawSurface = {
            if (surfaceColor != Color.Transparent) drawRect(surfaceColor)
        },
    )
}

/**
 * Standard content-layer material. Apple explicitly separates this from
 * Liquid Glass: lists, settings groups and content cards should provide
 * distinction without becoming another floating functional layer.
 */
@Composable
fun Modifier.meloXContentSurface(
    shape: Shape,
    surfaceColor: Color = Color.Unspecified,
): Modifier {
    val color = if (surfaceColor == Color.Unspecified) {
        MaterialTheme.colorScheme.surface
    } else {
        surfaceColor
    }
    return background(color, shape)
}

/**
 * 玻璃面板的**轮廓描边**（液态档 / 毛玻璃档共用，单一真相源）。
 *
 * ### 为什么必须沿「形状轮廓」描边，而不是沿矩形边界
 * 旧实现是 `drawRect(brush, style = Stroke(w))` —— 画的是**层的矩形边界**，而
 * `drawBackdrop` 会把整个节点按 `shape` 裁掉（`clip = true; shape`）。胶囊两端的
 * 圆头区域里，矩形的左/右两条边**整段落在形状之外**，被裁得一点不剩 ⇒
 * 「直边有边、两头没边」。这就是用户 2026-12-12 说的「有些地方还是没有描边」。
 * 换成 `shape.createOutline()` + `drawOutline()` 后，笔画是**沿轮廓走的闭合路径**，
 * 圆头 / 圆角 / squircle 全都连续。
 *
 * ### 配方照搬 Sonify 的 iOS 27 双层描边
 * 参考 `Sonify-ref/Sonify-master/app/src/main/java/yos/music/player/ui/widgets/liquid/Ios27GlassEdge.kt`
 * （`Modifier.ios27GlassEdge`）。它不是「一道渐变」，而是**两层**：
 *   ① **内倒角**：`BlendMode.Plus`（加法）的白色羽化边，上缘强、下缘弱、中段透明
 *      ⇒ 左右两侧中段自然不着色，只在上/下缘发亮，所以「通透加亮」而不是「死白」；
 *   ② **外圈暗环**：整圈连续的一道 `SrcOver`。Sonify 用「黑 0.18 + ColorBurn 灰」
 *      保证在任意背景上都压得出深色轮廓；本文件按明暗取色（浅 → 黑环 / 深 → 白环），
 *      因为纯 ColorBurn 在深色背景上会把边缘压成纯黑、反而看不见。
 * 两层缺一不可：只有亮边会「飘」，只有暗边会「脏」。
 *
 * ⚠ 宽度是**裁前**值：层的裁剪会吃掉外侧一半，所以 `rimHalf` 取 0.36dp（与 Sonify
 *   的 `rimHalfPx` 同值）⇒ 实际可见 0.36dp。⛔ 不要为了「更明显」直接翻倍，
 *   那会把内倒角挤进内容区。
 * ⚠ 绘制顺序必须是「先倒角、后暗环」：暗环是半透明的，最后画才压得住倒角溢出的那圈。
 *
 * @param shape 必须与该玻璃面材质层用的形状**完全一致**（轮廓按它求）。
 * @param tone  0 = 浅色 … 1 = 深色（`bottomBarTone()`，随主题过渡连续取值）。
 */
private fun DrawScope.drawMeloXGlassEdge(shape: Shape, tone: Float) {
    if (size.minDimension <= 0f) return
    drawMeloXGlassEdge(
        outline = shape.createOutline(size, layoutDirection, this),
        extent = size.minDimension,
        tone = tone,
        alpha = 1f,
        top = 0f,
        bottom = size.height,
    )
}

/**
 * 描边的**显式轮廓**版本。
 *
 * 与上面那个 `(shape, tone)` 重载是**同一份配方**，区别只在于几何从哪来：
 *   · 静态玻璃面（底栏 / 迷你栏 / 搜索球）的 `DrawScope.size` 就是玻璃面本身，
 *     可以直接按 `shape` 求轮廓、按 `0..height` 求渐变；
 *   · 转场层（`PlayerTransitionGlass`）的玻璃面只是宿主画布里的一块区域，
 *     `DrawScope.size` 是整屏 ⇒ 轮廓必须由调用方传进来，渐变也必须按**玻璃面的上下缘**
 *     求，否则内倒角会画在屏幕顶端而不是迷你栏顶边。
 *
 * [alpha] 是整条描边的统一强度，三层同时线性缩放（`lerp` 对 alpha 是线性的，
 * 所以「先缩放端点再插值」与「插值后缩放」等价）。
 * 转场期用它把描边从 0 连续抬到 1：落定帧 `alpha = 1` 时与静态迷你栏**逐像素同源**。
 *
 * ⚠ 与已被撤销的 R60 不是一回事：R60 淡的是**整个转场玻璃层的绘制 alpha**（真机上
 *   「玻璃直接消失一瞬」），这里只淡**描边这一圈**，玻璃本体（模糊 + 涂层）不参与。
 */
internal fun DrawScope.drawMeloXGlassEdge(
    outline: Outline,
    extent: Float,
    tone: Float,
    alpha: Float,
    top: Float,
    bottom: Float,
) {
    if (extent <= 0f || alpha <= 0.001f) return
    val minHalf = extent / 2f
    val rimHalf = 0.36f.dp.toPx().coerceAtLeast(1f).coerceAtMost(minHalf)
    val bevelHalf = (rimHalf + 0.55f.dp.toPx()).coerceAtMost(minHalf)

    // ① 内倒角：加法白，上缘强 / 中段透明 / 下缘弱（左右中段自然不着色）。
    drawOutline(
        outline = outline,
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = lerp(0.26f, 0.20f, tone) * alpha),
            0.42f to Color.Transparent,
            0.58f to Color.Transparent,
            1f to Color.White.copy(alpha = lerp(0.15f, 0.10f, tone) * alpha),
            startY = top,
            endY = bottom,
        ),
        style = Stroke(width = bevelHalf * 2f),
        blendMode = BlendMode.Plus,
    )
    // ② 外圈暗环：整圈连续（含两端圆头）。
    drawOutline(
        outline = outline,
        color = lerp(
            Color.Black.copy(alpha = 0.20f * alpha),
            Color.White.copy(alpha = 0.18f * alpha),
            tone,
        ),
        style = Stroke(width = rimHalf * 2f),
        blendMode = BlendMode.SrcOver,
    )
    // ③ Sonify 外圈的第二笔：`ColorBurn` 灰。只叠在浅色侧 —— ColorBurn 在深色背景上
    //    会把边缘直接压成纯黑（等于没有边），深色档由 ② 的白环负责。
    //    这一笔是「轮廓硬不硬」的关键：SrcOver 黑只做减法，ColorBurn 会把亮面压到
    //    接近中性灰，边缘在任何底色上都读得出来。
    if (tone < 0.98f) {
        drawOutline(
            outline = outline,
            color = Color(0.70f, 0.70f, 0.70f, 0.95f * (1f - tone) * alpha),
            style = Stroke(width = rimHalf * 2f),
            blendMode = BlendMode.ColorBurn,
        )
    }
}

/** Official LiquidBottomTabs-style outer panel.
 *
 * [exportedBackdrop] re-exports this panel's own rendered glass as a
 * [LayerBackdrop]. Nested controls (e.g. the moving selection capsule) can then
 * sample the panel *without* re-rendering a second copy of the same glass —
 * kyant0 records the panel body once, per frame, instead of twice.
 */
@Composable
fun Modifier.meloXLiquidBottomBar(
    shape: Shape,
    tint: Color,
    surfaceColor: Color,
    pressProgress: Float = 0f,
    /**
     * 折射**内深**（从轮廓向内多深参与折射）。与 [lensRadius] 是两个独立量：
     *   · `lensRadius`   → 折射球面的曲率 ⇒ 决定**液态强度**（弯折有多狠）；
     *   · `refractionHeight` → 折射**作用带有多厚** ⇒ 只决定「边缘那一圈」的宽度。
     *
     * 🔴 2026-11-02（第十六轮，本轮真因）：**这个参数此前被写死成等于 `lensRadius`**，
     *   形参注释里还写着「仅为兼容既有调用点保留，不再参与 lens」。
     *
     *   ### 为什么这一条解释了全部症状
     *   迷你栏竖屏只有 **48dp 高**，而 `lens(r, r)` 把内深也设成 **24dp**
     *   ⇒ 24dp ≥ 半高 24dp ⇒ **整个表面都在折射**，没有一圈平直区。
     *   于是四个角的球面在条的中心相遇，一整块玻璃退化成一颗「凸透镜」：
     *     · 四个角被弯折成一圈，那圈采的是**未模糊的原始背板**（kyant 的 lens
     *       在 shader 里 `content.eval()` 原始内容，绕过了 blur）⇒ 背景一动它就变
     *       ⇒ 用户看到的「四个角有动态背景颜色的弧在闪」；
     *     · 处处贴边采样 ⇒ AGSL 大量 miss + clamp ⇒ 那几十帧极贵（「非常卡顿」）。
     *   ⇒ 把内深与强度**解耦**：`radius` 保持官方 24dp（液态强度一分不减），
     *     内深由调用方给（迷你栏 8dp）⇒ 折射只发生在边缘一圈宽 8dp 的带子里，
     *     中间 32dp 是平直区，直接显示**已模糊**的内容 ⇒ 弧变窄 + 闪大减 + GPU 变便宜。
     *
     *   ⚠ 默认值 **24dp** 是刻意保留的：既有点一律不传此参数 ⇒ 仍是 `lens(24, 24)`，
     *     与本参数接入前**逐字等价**（nav 胶囊 / 搜索球 / 水珠零影响）。
     */
    refractionHeight: Dp = 24.dp,
    /**
     * 是否启用透镜折射（`lens`）。默认 true，与既有行为完全一致。
     *
     * ⚠⚠ 为什么需要这个开关（2026-10-31）：kyant 的 `lens` 有一条硬性类型检查 ——
     *   **只接受 `RoundedRectangularShape` / `CornerBasedShape`**，其余形状直接抛
     *   `UnsupportedOperationException: Only RoundedRectangularShape or CornerBasedShape
     *   is supported in lens effects.`，且抛在 **draw 阶段** ⇒ **主线程崩溃**。
     *
     *   迷你播放器玻璃层与外壳要用**同一个** squircle `MeloSmoothCornerShape`
     *   （普通 `: Shape`，不是 `CornerBasedShape`）才能让两层轮廓逐点重合、消除
     *   收回末尾那条 1~3px 的背景色接缝；此时必须关掉 lens，否则一展开就崩。
     *   （`MeloSmoothCornerShape` 不能改成 `CornerBasedShape`：fillMaxSize + morph
     *     拉伸会在测量阶段抛 `LookaheadDelegate has not been measured yet`。）
     */
    lensEnabled: Boolean = true,
    /**
     * 透镜折射半径。默认 24dp（= kyant0 官方面板值，既有调用点行为不变）。
     *
     * 🔴 2026-11-02 新增，修「收缩态（迷你栏与底栏两个圆球同一行）四角出现
     *   动态背景色弧线并闪烁 + 明显卡顿」。
     *
     *   ### 根因
     *   `lens` 的折射半径若**接近形状自身的圆角/半高**，圆角处会被 5× 折射链
     *   放大成一圈（同文件 L645 段已记录过这个同源故障：把它照搬到 40dp 圆盘上
     *   就是"圆周被放大弯折成一圈 + 白环"）。
     *
     *   迷你栏在竖屏有两档高度（`MeloXIOSMiniPlayer` 的 `miniHeight`）：
     *     · 展开态（在底栏上方）→ 236dp，半高 118dp ≫ 24dp ⇒ 安全；
     *     · 收缩态（与两个圆球同一行）→ **48dp，半高正好 24dp == lens 半径**
     *       ⇒ 四个圆角各被弯折出一圈，采到的正是邻域里**逐帧流动的动态背景**，
     *       所以是"四个角有背景色的弧在闪"。
     *   ⇒ 半径必须**随形状高度收缩**，不能写死 24dp。调用方按高度算好传进来。
     *
     *   ⚠ 只动半径、不动 lens 本身：稳态折射一点不少（大纲要的液态折射保留），
     *     而且半径小于半高后既不再弯折，也把 AGSL 的采样环带缩掉一大半
     *     （收缩态那几十帧的 GPU 开销主要就在这里）。
     */
    lensRadius: Dp = 24.dp,
    /**
     * 液态折射的**瞬时强度系数**（0..1），**在绘制期求值**。
     *
     * 🔴 2026-11-03 新增。用户口径：「播放页打开/关闭动画期间，迷你栏出现的阶段都是
     *   完全完整液态玻璃 —— 能不能在动画期间降低液态甚至关掉，只在**肉眼可识别**的
     *   阶段（= 转场落定之后）用完整液态，切换要平滑。」
     *
     *   ### 为什么可以「平滑」而不用布尔开关
     *   反编译 `io.github.kyant0:backdrop:2.0.0` 的 `LensKt` 实测：AGSL 源里
     *   `refractionHeight` / `refractionAmount` / `cornerRadii` 全是 **uniform**，
     *   而且配套有 `RuntimeShaderCache.obtainRuntimeShader(源码, key)`（按源码字符串缓存）。
     *   ⇒ 折射参数**逐帧改只是 `setFloatUniform`**，不触发 AGSL 重编译、不新建 shader。
     *   所以「强度」可以像任何 Float 一样连续插值 —— 这是本参数成立的前提。
     *   ⛔ 别把它改成 `Boolean`：二分开关在 48dp 小面上仍能被肉眼抓到一帧硬切。
     *
     *   ### 强度 → 半径的映射
     *   传 `s` 时实际调用 `lens(lensRadius × s, lensRadius × s)`：
     *     · `s = 1` ⇒ 与不传本参数**逐字等价**（官方 24dp，液态一分不减）；
     *     · `s → 0` ⇒ 折射半径趋零 ⇒ 球面收成一点，液态观感连续消失；
     *     · `s ≤ 0.002` ⇒ **整条 `lens` 不挂**（此时半径 < 0.05dp，肉眼零差异），
     *       顺带把那几十帧的 AGSL 折射链整段省掉。
     *   ⚠ 半径只会**变小**，不会超过形状半高 ⇒ 不会引出「圆角被弯折成一圈」那条旧故障
     *     （见 [lensRadius] 的整段说明）。
     *
     *   ### 谁在用
     *   只有迷你播放栏传它（转场期降级）。nav 胶囊 / 搜索球 / 水珠一律不传 ⇒ `null`
     *   ⇒ 恒 `1f` ⇒ 与本参数出现之前**逐字等价**。
     *
     *   ⚠ 必须是 `() -> Float` 而不是 `Float`：绘制期读 ⇒ 逐帧变化**不触发重组**
     *     （本函数的 `effects` lambda 在 draw 阶段执行）。传值会把
     *     `MeloXIOSMiniPlayer` 那上千行按帧重组。
     */
    liquidScale: (() -> Float)? = null,
    /**
     * 本面板 blur 半径。默认 `2.dp`（本项目 2026-09-25 用户拍板的「更透、更少奶油感」
     * 值，偏离 kyant0 官方的 8dp；既有调用点行为不变）。
     *
     * 🔴 2026-11-02 新增，配合 `lensRadius` 一起修「收缩态迷你栏四角随背景闪」。
     *
     *   ### 为什么提高 blur 比「提高 surfaceColor 不透明度」正确
     *   闪烁的能量完全来自**透出的背板内容帧间变化**。压它有两条路：
     *     · 提高 `surfaceColor` 的 alpha ⇒ 透光变少，但**液态折射一起被压死**
     *       （折射位移虽与 alpha 无关，可见性却线性依赖透光量）。用户口径：
     *       「静态的液态效果直接丢失了，不值得」—— 已实测否决这条路。
     *     · 提高 blur ⇒ 透光量一分不减（**通透和折射全部保留**），只是把透进来的
     *       内容糊得更狠。滚动一帧位移约 20px，2dp(≈6px) 完全糊不住，
     *       4dp(≈12px) 起才真正开始吃掉帧间差异。
     *   ⇒ 默认值不变（导航胶囊 / 搜索球 / 水珠零影响），只由需要的调用方抬高。
     *
     *   ⚠ 有一条既有约束：**面板 blur 必须 ≥ 捕获层 blur**。抬高只会更安全。
     *   ⚠ 历史上「极端折射诊断」遗留 2dp 时曾出现「指示器颜色混乱」，那是
     *     **配合写死 24dp 的 lens** 才成立的组合；抬高 blur 是朝官方 8dp 方向走，
     *     不会重现那条故障。
     */
    blurRadius: Dp = 2.dp,
    /**
     * **毛玻璃档**（`meloXChromeFrosted() == true`）的「透明 ↔ 色调」档位，0..1。
     *
     * `null`（默认）= **跟随全局「材质」设置**（`MeloXSettingsRuntime.glassDiffusion`），
     * 也就是设置页那根滑杆；传值 = 本面临时用这个档位（只有设置页的实时预览需要）。
     *
     * 🔴 2026-12-12 第二轮（用户：「把毛玻璃底栏的透明度接入设置，不然只有概览区才生效」）
     *   之前只有设置页概览卡把档位当参数传进来 ⇒ 真正的底栏 / 迷你栏 / 导航胶囊
     *   全都还写死 8dp + 0.52 涂层，滑杆只改预览，等于没接线。
     *   现在改成：**档位来自全局设置，所有毛玻璃面共用一份**，预览只是把拖拽中的临时值覆盖进来。
     *
     *   ### 档位 → 两个量（缺一不可，Apple 的 Clear/Tinted 就是同时动这两样）
     *   · blur 半径：`8dp + (d - .5) × 12` ⇒ d=0 → 2dp（更清透）、.5 → 8dp（原常量）、1 → 14dp；
     *   · 涂层 alpha **倍率**：`1 + (d - .5) × .77` ⇒ d=0 → 0.62×、.5 → 1.0×、1 → 1.39×。
     *     用**倍率**而不是绝对 alpha，是为了尊重各调用点自己的底色。
     *   ⚠ 两个映射在 **d = 0.5 时都精确等于旧行为**（8dp / 1.0×）⇒ 老用户没动过滑杆时
     *     逐像素不变，只有主动调过才看得出差别。
     *   ⛔ 别在设置页里另写一份 `drawBackdrop + blur`：底栏的涂层 / 无 highlight /
     *      无 shadow 都是调过的，各写一套必然和底栏观感不一致。
     */
    frostedDiffusion: Float? = null,
    exportedBackdrop: LayerBackdrop? = null,
    /**
     * 显式指定本面要采样的背板；null = 照旧走 `meloXGlassBackdrop()`（读
     * [LocalMeloXBackdrop]，含硬件加速/遮挡门控）。
     *
     * 🔴 2026-11-02 新增，修「收缩态迷你栏在下沉末段底色从专辑橙跳成主页深灰」。
     *
     *   ### 为什么「同一份背板」比「把播放页背景淡掉」正确
     *   换色的本质是**采样对象换了**：迷你栏真实节点在底栏子树里，`LocalMeloXBackdrop`
     *   被 `MeloXApp` 显式 provide 成 `bottomChromeBackdrop`（录制的是主页 recede 页）；
     *   而转场期这一份是渲进**共享元素 overlay** 的副本，overlay 是 `SharedTransitionLayout`
     *   下的独立 subcomposition，拿到的是外层那个 `pageBackdrop`（/ 或宿主侧背板）
     *   ⇒ 两者**根本不是同一个 Backdrop 对象**，转场一结束就换源，一帧内 ΔR≈86。
     *
     *   ⇒ 之前那版修法是「让播放页背景在末段淡出，使换源前的画面提前变主页」，用户判
     *     「这种显隐对观感的牺牲太大了」—— 对，因为它拿整页的观感去补一个**对象不统一**
     *     的缺陷。本参数走另一条路：**把同一个 Backdrop 对象直接喂进来**，于是
     *     overlay 副本与稳态节点逐帧采同一份内容，「换源」这个事件在结构上不存在，
     *     播放页一个像素都不用淡。
     *
     *   ⚠ 必须由**调用方组合期一次性传入**（不是绘制期回读）：overlay 副本与真实节点
     *     是同一次 composable 调用的两个渲染位置，参数天然一致 ⇒ 两侧严格同源。
     *   ⚠ 传 null 时行为与本参数出现之前**逐字相同**，既有调用点（nav 胶囊 / 搜索键 /
     *     水珠…）一律不受影响。
     */
    backdropOverride: Backdrop? = null,
    /**
     * 亮度采样源图层（2026-10-19，见 [LocalBottomBarLuminanceLayer]）。
     *
     * 传非 null 时，本面在画背板的那一笔里**顺手**把背板内容录一份到该图层
     * （`onDrawBackdrop` ⇒ 零 PixelCopy、零窗口截屏）。录的是**背板原始内容**，
     * 不含本面自己的 vibrancy / 涂层 / 高光，所以采样器拿到的就是「底栏背后是什么」。
     *
     * ⚠ 只能有一个面传它（现在只有导航胶囊），否则会互相覆盖。
     */
    luminanceLayer: GraphicsLayer? = null,
    /**
     * 是否叠加 **Glasmio 中性导航材质的填充链**（`#F8F8` Luminosity → `#444` Plus
     * → container），替代目前的单层 `drawRect(surfaceColor)`。
     *
     * 默认 **true**（port/glasmio 全量移植）：nav 胶囊 / 搜索键 / 迷你栏 / 侧栏 /
     * 资料库分段条全部走同一套 Glasmio face 材质，避免面板之间观感不一致。
     *
     * 传 false 可退回旧的 `vibrancy + 0.52 白纱` 组合（保留作 A/B 与回退）。
     */
    glasmioFills: Boolean = true,
): Modifier {
    // ⚠ 显式背板优先（overlay 副本与稳态节点同源，见 `backdropOverride` 的说明）；
    //   但仍要过硬件加速判定：不可用时必须走下面的不透明回落，否则软件渲染下
    //   `drawBackdrop` 白跑甚至崩。
    val backdrop = if (backdropOverride != null && meloXGlassAvailable()) {
        backdropOverride
    } else {
        meloXGlassBackdrop()
    }
    if (backdrop == null) {
        // Flatten the requested translucent material over the current page
        // color. Raising a dark tint to a fixed 48% made light segmented
        // controls look charcoal instead of iOS's subtle neutral fill.
        val stableSurface = surfaceColor.compositeOver(MaterialTheme.colorScheme.background)
        return background(stableSurface, shape)
    }
    if (meloXChromeFrosted()) {
        // 档位：调用方显式给了就用它（设置页拖拽中的实时预览），否则跟随全局「材质」设置。
        val d = frostedDiffusion ?: MeloXSettingsRuntime.glassDiffusion
        val frostBlur = frostedGlassBlurRadius(d)
        val frostAlpha = (surfaceColor.alpha * frostedGlassAlphaScale(d)).coerceIn(0f, 1f)
        // 描边要跟着明暗过渡走 ⇒ 在**组合期**读一次（`bottomBarTone()` 是 @Composable，
        // 而 onDrawSurface 是绘制 lambda，里面不能调它）。
        val frostTone = bottomBarTone()
        return drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = { blur(frostBlur.toPx()) },
            highlight = null,
            shadow = null,
            innerShadow = null,
            exportedBackdrop = exportedBackdrop,
            onDrawBackdrop = { drawBackdrop ->
                drawBackdrop()
                luminanceLayer?.recordLuminanceSource(this, layoutDirection, size) {
                    drawBackdrop()
                }
            },
            onDrawSurface = {
                drawRect(surfaceColor.copy(alpha = frostAlpha))
                // ★ 2026-12-12（用户：「毛玻璃状态的下底栏没有描边，轮廓不明显」）：
                //   毛玻璃档没有 lens / Highlight / InnerShadow / Shadow，轮廓只剩模糊本身的
                //   明暗差 ⇒ 浅色页面上底栏和背景糊成一片。这里补上液态档那一圈 1dp 描边，
                //   调的是**同一个** `drawMeloXGlassEdge`（液态分支也用它），两档观感才对得上。
                //   ⚠ 描边强度不随 `frostAlpha` 缩放：它是轮廓，不是涂层；调淡会让
                //     「更透明」档位反而失去边界。
                //   ⚠ 沿轮廓描边（不是沿矩形边界）：胶囊两头的圆头也有边，
                //     详见 `drawMeloXGlassEdge` 的说明。
                drawMeloXGlassEdge(shape, frostTone)
            },
        )
    }
    // ⚠ **藏在函数内部的第二处深浅分支，也必须同一个 d**（原先直接读
    //   `isMeloXDarkTheme()`）。它外部看不见，是最容易漏的一处 —— 漏了的结果就是
    //   涂层已经在过渡、高光还停在旧档，观感上是「切换了一半」。
    val tone = bottomBarTone()
    val p = safeProgress(pressProgress)
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            // ── Glasmio face 矩阵（port/glasmio）──────────────────────────────
            // 替代 vibrancy()：vibrancy 是固定 saturation 1.5 的矩阵，只提饱和；
            // Glasmio 的 face 同时做「抬黑场 0.4 + 压白场 1.03 + 提饱和 1.2 +
            // 白 fill 20%」—— 背板一直可见但被拉平拉亮，这才是液态玻璃的根源。
            // 见 glasmioFaceMatrix 的推导。
            if (glasmioFills) {
                colorFilter(ColorMatrixColorFilter(glasmioFaceMatrix(tone)))
            } else {
                vibrancy()
            }
            // ── 逐项照搬 kyant0 官方 `LiquidBottomTabs` 面板层（2026-09-25）────────
            //   官方源 `app/src/commonMain/.../components/LiquidBottomTabs.kt` 第 1 层：
            //     effects = { vibrancy(); blur(8f.dp.toPx()); lens(24f.dp.toPx(), 24f.dp.toPx()) }
            //     onDrawSurface = { drawRect(containerColor) }
            // ── blur = 2dp（2026-09-25 **用户拍板**，偏离官方 8dp）──────────────────
            //   官方 kyant0 `LiquidBottomTabs` 面板层 = vibrancy + blur(8dp) + lens(24,24)。
            //   历史故障：本项目曾在「极端折射诊断」期间把 blur 写成 2dp 并遗留，真机症状
            //     「指示器颜色和水珠折射都很混乱」—— 成因是锐利的页面内容穿进 lens，
            //     被 5× 放大链撕成碎片。
            //   本次用户**明确要求**偏离官方值（观感：更少奶油感、更透），且**面板与捕获层
            //     同步取值**，以维持下面这条约束。
            //   取值沿革：8dp(官方) → 2dp → 3dp → 2.5dp → **2dp**（2026-09-25 回调：2.5dp 偏糊，回到更透的 2dp）。
            //   ⚠ 不变约束：面板 blur 必须 ≥ 捕获层 blur（现二者相等，均为 2dp）。
            //   ⚠ 若真机再现「指示器 / 折射混乱」，**第一嫌疑就是本行的低 blur** ——
            //     排查第一步应是把它改回 8dp 验一次，别先去动 lens。
            //   ★ 2026-11-02：改为可配 `blurRadius`（默认仍是 2dp ⇒ 既有调用点逐字不变）。
            //     收缩态迷你栏传 4dp，把「透进来的滚动内容」糊掉一档，从而压住
            //     四角那圈随背景变色的闪 —— 只动模糊、不动透光量 ⇒ 液态折射全部保留。
            //
            // 🔴🔴 2026-11-10（Glasmio 移植；用户口径「似透未透，但不是粗暴加涂层」）
            //   这句话直接给出了物理机制：**背景必须先糊成色晕**，否则"半透明白"
            //   永远是"一层膜盖在看得清的文字上"= 涂层感；而把 alpha 调高又变白块。
            //   本项目 blur 长期是 2dp（2026-09-25「更透、更少奶油感」），那是为了
            //   "看清背景"—— 与"似透未透"正好相反。⇒ glasmio 分支改 18dp：
            //   细节被抹成色块，只剩明暗与色调，此时 60% 透光才呈现"隐约有东西"。
            //   ⚠ 这是本次唯一新增的重项（HWUI blur 随半径超线性增长）。若掉帧
            //     先降到 12dp（仍远糊于 2dp），⛔ 不要用降 alpha 去补偿。
            if (glasmioFills) blur(18.dp.toPx()) else blur(blurRadius.toPx())
            // ⚠ squircle（`MeloSmoothCornerShape : Shape`）不满足 kyant lens 的类型检查
            //   ⇒ 调用方必须传 `lensEnabled = false`。默认 true，既有调用点行为不变。
            // ⚠ 半径必须 < 形状半高（见 `lensRadius` 的说明），否则圆角被放大弯折成一圈。
            // ⚠ 2026-11-02（第十六轮）：曾把第二参数接成 `refractionHeight`（10dp）以消除
            //   48dp 薄条上「上下折射在中轴相遇」的缝。实测用户判定「毁了迷你栏的常态观感」
            //   ⇒ **回退**，两个参数仍取同一个值（= 官方面板的写法）。
            // ★ 2026-11-03：强度系数在**绘制期**读（`liquidScale` 是 provider）。
            //   与 `pressProgress` 那条「不能喂逐帧值」的教训不冲突：这里的读者是 draw 阶段的
            //   `effects` lambda，不是组合期的常量计算 ⇒ 只让图层失效，不重组。
            if (lensEnabled) {
                val scale = liquidScale?.invoke()?.coerceIn(0f, 1f) ?: 1f
                // 半径 < 0.05dp 时肉眼已零差异 ⇒ 整条 lens 不挂，省掉折射链。
                if (scale > 0.002f) {
                    val r = (lensRadius * scale).toPx().coerceAtLeast(0.05f)
                    lens(r, r)
                }
            }
        },
        highlight = {
            Highlight.Default.copy(
                alpha = (lerp(0.48f, 0.32f, tone) + 0.30f * p).coerceAtMost(1f)
            )
        },
        shadow = {
            Shadow(
                radius = 24.dp,
                color = Color.Black.copy(alpha = 0.12f),
                // 🔴 2026-11-10：静息 0.08 → 0.16。Glasmio 的胶囊有一层可见的
                //   柔和投影把它从页面"抬起来"，这是"玻璃成型"的第三个特征
                //   （前两个是亮面 + 细边框）。按压时再叠 0.22。
                alpha = if (glasmioFills) 0.16f + 0.22f * p else 0.08f + 0.22f * p,
            )
        },
        innerShadow = {
            InnerShadow(
                radius = 4.dp + 8.dp * p,
                color = Color.Black.copy(alpha = 0.12f),
                alpha = 0.10f + 0.30f * p,
            )
        },
        layerBlock = {
            val scale = (1f + 16.dp.toPx() / size.width.coerceAtLeast(1f) * p).finiteOrZero()
            scaleX = scale
            scaleY = scale
        },
        exportedBackdrop = exportedBackdrop,
        // ★ 亮度采样源（2026-10-19）：在**画背板的那一笔里**顺手录一份。
        //   背板 `drawBackdrop()` 本来就要执行一次，这里只是把它重复记录进一个
        //   等比缩小的 GraphicsLayer —— CPU 侧只多记一条绘制指令，GPU 侧多一次
        //   小尺寸 drawLayer（96px 宽），换掉原来每 120ms 一次的 `PixelCopy`
        //   （RenderThread 同步等 GPU，实测单次 3~16ms）。
        //   ⚠ 录到的**不含** effects（vibrancy/blur/lens 是加在 kyant0 自己那层
        //     `renderEffect` 上的），所以是纯净的背景内容 ⇒ 采样器不再需要
        //     「避开自己玻璃」的那套补偿，也不会再有自反馈翻转。
        onDrawBackdrop = { drawBackdrop ->
            drawBackdrop()
            luminanceLayer?.recordLuminanceSource(this, layoutDirection, size) {
                drawBackdrop()
            }
        },
        onDrawSurface = {
            if (glasmioFills) {
                // 🔴🔴 2026-11-10 定稿（用户点破：「你对比也没用，背景都不一样」）
                //   反复用 Glasmio demo 截图的像素反推 alpha 是**方法论错误**：
                //   demo 的页面背景是白的，低透光看起来就白；我们的页面是彩色
                //   卡片，同样的低透光只会把杂色混进来 ⇒ 发灰发脏。
                //   ⇒ 只移植**与背景无关**的三个特征：
                //     ① 明亮的近中性面（浅 0.90 / 深 0.72）
                //     ② 清晰的细边框（下面那条 1dp stroke）
                //     ③ 柔和投影（交给 kyant0 Shadow，见下方 shadow 参数）
                //   透光留 10%/28%，只为了让 face 矩阵对背板的作用仍能察觉。
                val base = if (tone > 0.5f) {
                    androidx.compose.ui.graphics.lerp(
                        surfaceColor,
                        Color.White,
                        0.05f * ((tone - 0.5f) * 2f),
                    )
                } else {
                    surfaceColor
                }
                val solid = base.copy(
                    alpha = lerp(0.90f, 0.72f, tone).coerceIn(0f, 1f)
                )
                drawRect(solid)
                // ② 细边框：Glasmio 的胶囊有一圈**暗色**轮廓（不是亮边），
                //    这是它看起来"成型"的关键。顶部保留一道极细高光。
                //    ★ 2026-12-12：抽成 `drawMeloXGlassEdge`，毛玻璃档复用同一份配方
                //      （原先这段内联在这里，毛玻璃档拿不到 ⇒ 两档描边不一致）。
                drawMeloXGlassEdge(shape, tone)
            } else {
                drawRect(surfaceColor)
            }
        },
    )
}

/**
 * 播放页三键「选中态玻璃圆盘」材质（2026-10-01）。
 *
 * ⚠ **绝不能复用 `meloXLiquidBottomBar`** —— 那个材质是为底栏**胶囊**调的，带
 *   `lens(24dp, 24dp)` + `Highlight.Default` + `InnerShadow(4dp)` + `Shadow(24dp)`。
 *   照搬到 40dp 的小圆盘上，真机症状正是「一个圆里有白环加图标」：
 *   ① `lens(24dp, 24dp)` 的折射半径接近圆盘半径，圆周被放大弯折成一圈；
 *   ② `Highlight.Default` 沿圆形边缘再补一圈亮环 ⇒ 那道「白环」；
 *   ③ `InnerShadow` 默认 offset `(0, radius)` 在顶沿压出暗带。
 *
 *   所以这里只要 **vibrancy + blur 的纯模糊玻璃**，无任何边缘装饰；
 *   中间的图标由 `DST_OUT` 镂空（见 `ScenePageButton`）。
 */
@Composable
fun Modifier.meloXScenePageDisc(
    surfaceColor: Color,
    holePath: Path? = null,
): Modifier {
    val backdrop = meloXGlassBackdrop()
    if (backdrop == null) {
        // 无 backdrop 时保持与播放页底色协调的半透明磨砂圆，不再压成实白。
        return background(surfaceColor, CircleShape)
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = { CircleShape },
        effects = {
            vibrancy()
            blur(16.dp.toPx())
        },
        highlight = null,
        shadow = null,
        innerShadow = null,
        onDrawSurface = {
            // ★ 选中态「镂空图标」。
            //   🔴🔴 2026-11-21（用户：「安卓12不支持镂空吗」查证后确诊）：
            //     原实现 `clipPath(holePath, ClipOp.Difference)` 在硬件加速 (HWUI) 下对
            //     任意曲线 Path 的裁剪**只保证矩形可靠**，非矩形 region-op 各 GPU 驱动
            //     差异极大，Android 12 那代驱动常退化（clamp 成包围盒 / 整段失效）⇒
            //     白盘该留洞却实心。fork 其它镂空层（歌词/队列/天际歌词）与 meilox
            //     主流做法均用 BlendMode，故改走 `BlendMode.DstOut`：先画白纱，
            //     再按 holePath 形状把 alpha 擦成透明 → 露出其下 backdrop（专辑封面），
            //     硬件加速下对任意 Path 可靠、且洞边缘抗锯齿更自然。
            //     前提已满足：drawBackdrop 的 onDrawSurface 在独立 Offscreen 层内执行
            //     （glasmio DrawBackdropModifier `CompositingStrategy.Offscreen`），
            //     DstOut 只擦本层不污染底层 ⇒ 无额外离屏代价、不增图层。
            drawRect(surfaceColor)
            if (holePath != null) {
                drawPath(holePath, Color.Black, blendMode = BlendMode.DstOut)
            }
        },
    )
}

/** 水珠的「捕获层」（= 官方 `LiquidBottomTabs` 的隐形第 2 层）。
 *
 * ⚠ **它和可见面板不是同一种材质，绝不能复用 `meloXLiquidBottomBar`。**
 *
 * 官方 `netease_module/kyant0/.../components/LiquidBottomTabs.kt` L195-228（第 2 层）:
 * ```
 * vibrancy() + blur(8dp) + lens(24dp * p, 24dp * p)      // H、A 都乘 pressProgress
 * highlight = Highlight.Default.copy(alpha = p)          // 也乘 p
 * onDrawSurface = drawRect(containerColor)               // 只有一层半透明白纱
 * // ← 没有 shadow、没有 innerShadow
 * ```
 * 隐形捕获层同样：`lens(H*p, A*p)`、`highlight × p`、`drawRect(containerColor)`，
 * **同样没有 shadow / innerShadow**。
 *
 * 而 `meloXLiquidBottomBar` 是**面板材质**，三处都不一样：
 * ① `lens(24dp, 24dp)` **不乘 p** —— 面板恒折（对面板是对的）；
 * ② 带 `Shadow(24dp, dy≈4dp)`；
 * ③ 带 `InnerShadow(4dp + 8dp·p)`，而 `InnerShadow` 的默认 offset 是
 *    `DpOffset(0, radius)`（`shadow/InnerShadow.kt`）⇒ **这条暗带只压顶沿**。
 *
 * 复用面板材质当捕获层的三个后果（正是「只有下沿对 / 折射的是胶囊内容」的根因）：
 * - **①恒折的 lens 先把「页面在胶囊边界处的弯折」吃掉了**。水珠的 lens 折到的是
 *   一份**已经被折过**的图，页面的边界结构消失，只剩图标/文字这种高对比硬结构
 *   ⇒ 读成「折射的是胶囊的内容」，而不是「折射背景」。
 * - **③顶沿暗带（≈+13% 黑）正压在水珠顶沿最需要对比的 0~7dp 折叠区**，下沿没有
 *   ⇒ 上沿糊、下沿清楚，「只有下面是正确的折射」。
 * - ②把一圈外阴影烘进捕获层，水珠边缘会出现重复唇线。
 *
 * ⇒ 捕获层必须是「**静息时只是一扇干净的通光窗（背景直接透出来），按压时才开折**」。
 * 口径与面板对齐（同一组 H/A、同一 blur），唯一区别就是**乘 p** 且**不带 shadow/InnerShadow**。
 */
@Composable
fun Modifier.meloXLiquidCaptureLayer(
    shape: Shape,
    surfaceColor: Color,
    pressProgress: Float,
    refractionHeight: Dp = 10.dp,
    refractionAmount: Dp = 28.dp,
    /**
     * `lens` 深度相对「竖屏展开态胶囊(高 49dp)」的换算系数。
     *
     * 🔴 2026-10-27 横屏修：默认 1f = 竖屏展开态逐像素不变。横屏 `splitBottomDock`
     *   下胶囊高 40dp ⇒ 传 `40/49 ≈ 0.816`，让折射深度与竖屏**同比例**，
     *   而不是把 24dp 的绝对值硬套到更矮的胶囊上（那样相对过深 ⇒ 折进 tab 内）。
     */
    lensScale: Float = 1f,
): Modifier {
    val backdrop = meloXGlassBackdrop() ?: return this
    val p = safeProgress(pressProgress)
    if (meloXChromeFrosted()) {
        return drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = { blur(8.dp.toPx()) },
            highlight = null,
            shadow = null,
            innerShadow = null,
            onDrawSurface = { drawRect(surfaceColor) },
        )
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            // ── 逐项照搬 kyant0 官方 `LiquidBottomTabs` 捕获层（2026-09-25）────────
            //   官方源 `app/src/commonMain/.../components/LiquidBottomTabs.kt` 第 2 层：
            //     effects = { val p = pressProgress
            //                 vibrancy(); blur(8f.dp.toPx()); lens(24dp * p, 24dp * p) }
            //     highlight = { Highlight.Default.copy(alpha = p) }
            //     onDrawSurface = { drawRect(containerColor) }
            //     // ← 没有 shadow、没有 innerShadow
            //   ⚠ blur 固定 2dp —— **必须与面板同值**（面板已同步改 2dp），
            //     以满足「面板 blur ≥ 捕获层 blur」。
            //     ⚠ 改一处就必须改另一处：二者一旦不等，就会重现历史上的折射混乱。
            blur(2.dp.toPx())
            // ⚠ **静息（p≈0）必须整段跳过 lens，不能传 lens(0, 0)**。
            //   AGSL 里：`if (-sd >= refractionHeight) return content.eval(coord);`
            //   refractionHeight = 0 时，形状内部（sd ≤ 0）全部提前返回 —— 但**抗锯齿边缘
            //   那些 sd > 0 的像素会落入下一行**：
            //     `float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;`
            //   ⇒ 除以 0 ⇒ ±Inf ⇒ `sqrt(1 - Inf²)` ⇒ NaN ⇒ `content.eval(NaN)`，
            //   GLSL ES 下采样 NaN 坐标行为未定义（Adreno 上碰巧无害，Mali/老驱动可能花屏
            //   甚至触发 GPU fault）。
            //   跳过 lens 的输出与「提前返回」逐像素相同 —— 折痕本来就只在按压时出现。
            if (p > 0.001f) {
                // 🔴 2026-10-27 横屏修：乘 `lensScale`（按实际胶囊高度换算），竖屏=1f 不变。
                val lp = (p * lensScale).coerceIn(0f, 2f)
                lens(24.dp.toPx() * lp, 24.dp.toPx() * lp)
            }
        },
        highlight = { Highlight.Default.copy(alpha = p) },
        // 捕获层没有这两个 —— 见上面注释 ②③。
        shadow = null,
        innerShadow = null,
        onDrawSurface = { drawRect(surfaceColor) },
    )
}

/**
 * Moving/selected tab lens used inside the bottom panel.
 *
 */
@Composable
fun Modifier.meloXLiquidTabSelection(
    shape: Shape,
    selected: Boolean,
    tint: Color,
    panelBackdrop: Backdrop? = null,
    pressProgress: Float = 0f,
    /**
     * 水珠**实际高度**。传了就按它现算 `lens` 换算系数（[dropletHeight]/56dp），
     * 不传则退回竖屏常数 [MeloXDropletLensScale]。
     *
     * 🔴 2026-10-27 横屏修（根因）：`lens` 深度必须与该水珠高度成正比。竖屏展开 49dp
     *   → 49/56=0.875；横屏 `splitBottomDock` 水珠仅 40dp → 若仍按 0.875 算，折射带
     *   相对过深、长按时整条折进 tab 内。⇒ 由调用方（`MeloXApp.kt`）把真实 `dropletHeight`
     *   传进来，横屏自动变 40/56≈0.714，与竖屏观感一致。
     */
    dropletHeight: Dp? = null,
    /**
     * 折射**深度/位移**的额外衰减系数（默认 1f = 照常）。
     *
     * 🔴 2026-11-07 横屏修（用户报「横屏小底栏按住 tab 的水珠折射范围过大，
     * 垂直方向同时折到了图标和文字」）：横屏 `splitBottomDock` 下水珠仅 40dp 高，
     * 且 `compactMetrics` 把图标+文字挤得更满更密 —— 即便折射深度已按
     * `40/56` 等比换算（比例与竖屏一致），同样的相对深度在**矮而满**的水珠里
     * 也更容易刮到图标下方的文字行。⇒ 由调用方（`MeloXApp.kt`）在横屏档传
     * `lensDepthScale < 1`，把折射带收窄到只碰图标、不再折进文字。
     *
     * ⚠ 只该在「水珠比竖屏矮/内容更满」的档位用；竖屏展开态保持 1f 逐像素不变。
     */
    lensDepthScale: Float = 1f,
    // 按压放大走的层内缩放（= 官方 `LiquidBottomTabs` 水珠的 layerBlock）。
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
    if (!selected) return this
    val backdrop = meloXGlassBackdrop()
    val surfaceColor = tint
    if (backdrop == null) {
        return background(surfaceColor.copy(alpha = maxOf(surfaceColor.alpha, 0.36f)), shape)
    }
    if (meloXChromeFrosted()) {
        return drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = { blur(8.dp.toPx()) },
            highlight = null,
            shadow = null,
            innerShadow = null,
            onDrawSurface = { drawRect(surfaceColor) },
        )
    }
    // ── 水珠材质：**逐项照搬 kyant0 官方 `LiquidBottomTabs`**（2026-09-25 用户拍板）──
    //   官方源（kmp 分支）`app/src/commonMain/.../components/LiquidBottomTabs.kt` 第 3 层：
    //     effects = { val p = pressProgress
    //                 lens(10dp * p, 14dp * p, chromaticAberration = true) }
    //     highlight   = { Highlight.Default.copy(alpha = p) }
    //     shadow      = { Shadow(alpha = p) }                  // ← 默认 offset，不自定义
    //     innerShadow = { InnerShadow(radius = 8dp * p, alpha = p) }  // ← 默认 offset
    //     onDrawSurface = { drawRect(Black/White 0.1f, alpha = 1f - p)
    //                       drawRect(Black 0.03f * p) }
    //   历史教训：本项目曾在这些值上做「自标定」（H/A 由边界内缩量 d 反推、
    //   Shadow/InnerShadow 强制 offset=(0,0) 等），结果是把视觉效果推出了官方
    //   已验证的区间，真机表现为「指示器颜色与折射都混乱」。**不再自创公式。**
    //
    //   ⚠ **折痕成立的唯一几何前提（2026-09-25 真机实测补充）**：
    //     `refractionHeight = 10dp·p` 是**从水珠轮廓向内**取样的深度。它要读到一条边，
    //     就必须有「至少一部分取样落在水珠轮廓**外**的真实背景上」。官方之所以成立，
    //     是因为**官方水珠不做缩放**（`scaleX/scaleY` 恒 1，见 MeloXApp.kt 的长注释）⇒
    //     水珠轮廓恒等于 Layer 2 胶囊轮廓 ⇒ 折射带天然横跨「内=着色胶囊 / 外=真实背景」。
    //     **一旦水珠被放大 s**，轮廓就离开胶囊边界 `dropletHeight·(s−1)/2`；当该值 ≥ 10dp
    //     （本项目 `dropletHeight = 51dp`、`s = 1.393` ⇒ 溢出 10.0dp）时，整个折射带
    //     全落在胶囊内部，只剩被放大的着色内容 —— 折痕归零。
    //     ⇒ 调 `lens` 参数**救不回**缩放造成的溢出，唯一办法是不缩放。
    val selectionBackdrop = rememberCombinedBackdrop(backdrop, panelBackdrop ?: backdrop)
    // 水珠 / 选中指示器同样由同一个 d 驱动。指示器色是黑白（不是 accent 蓝）：
    // 暗式翻成白、亮式是黑 —— 端点与 `MeloXApp.kt` 的 `selectionTint` 口径一致。
    val tone = bottomBarTone()
    val p = safeProgress(pressProgress)
    return drawBackdrop(
        backdrop = selectionBackdrop,
        shape = { shape },
        effects = {
            // ── 水珠 lens：按水珠高度**等比换算** ──────────────────────
            //   kyant0 官方水珠高 56dp，`lens(10dp, 14dp, chromatic=true)`。
            //   旧档水珠 47dp ⇒ 系数 47/56 ≈ 0.839 ⇒ `lens(8.4dp, 11.8dp)`（曾写死）。
            //   MeloX 水珠 = `navHeight − 8dp`（展开 49dp）⇒ 系数 49/56 = 0.875
            //     ⇒ 8.75dp / 12.25dp。
            //   ⚠ 之所以要换算：`refractionHeight` 是**从轮廓向内取样的深度**，水滴越小、
            //     同一条边界线在相对尺度上越"靠外"，照搬 56dp 的绝对值会让折射带相对过深。
            //   本函数拿不到水珠高度（modifier 里无 size）—— 🔴 2026-10-27 横屏修：
            //   **改为由调用方把真实 `dropletHeight` 传进来现算**（横屏水珠 40dp 时
            //   必须是 40/56，而非竖屏的 49/56；否则折射带相对过深、长按时折进 tab 内）。
            //   未传（其它调用点/旧路径）才退回竖屏常数。
            val dropletLensScale = dropletHeight
                ?.let { (it.value / 56f).coerceIn(0.5f, 1.2f) }
                ?: MeloXDropletLensScale
            // ⚠ 同 `meloXLiquidCaptureLayer`：静息（p≈0）**整段跳过**，不传 lens(0, 0)。
            //   这里还是带色散的 `RefractionWithDispersion` shader（uniform 更多），
            //   除零产生的 NaN 波及面比普通 lens 更大。跳过后的输出与原「提前返回」一致。
            if (p > 0.001f) {
                // ⚠ 2026-11-07：乘 `lensDepthScale`（横屏矮水珠时收紧折射带，默认 1f 不变）。
                val depthScale = (p * dropletLensScale * lensDepthScale).coerceIn(0f, 2f)
                lens(
                    refractionHeight = 10.dp.toPx() * depthScale,
                    refractionAmount = 14.dp.toPx() * depthScale,
                    chromaticAberration = true,
                )
            }
        },
        // ── 静息态视觉（2026-10-02 终版：换回 kyant0 官方方案）──────────────────
        //
        //   09-25 的 restRim/shadow/innerShadow 静息下限、10-02 的纵向受光渐变、
        //   被否决的霜化模糊——全部撤销。水珠三项**逐字回到官方**：
        //     highlight/shadow/innerShadow 一律 ×p ⇒ 静息 p=0 全零，
        //     onDrawSurface 只剩涂层淡出 + 官方 0.03f·p 黑纱。
        //   静息层次感不再由水珠自身叠加提供；若需调浓度，走胶囊 L2 涂层，别动这三项。
        highlight = { Highlight.Default.copy(alpha = p) },
        shadow = { Shadow(alpha = p) },
        innerShadow = { InnerShadow(radius = 8.dp * p, alpha = p) },
        // ⚠ 调用方注入的是一段**裸变换 lambda**（本项目的调用点里含 `velocity` 除法、
        //   弹簧 scale 等）。这些值最终写进 HWUI `RenderNode` 的变换矩阵：一旦是
        //   NaN / ±Inf，矩阵不可逆、绘制行为未定义 —— 这是「能跑玻璃的机型上因为
        //   **自身数值**出问题」的典型入口。
        //   在**唯一的写出口**统一清洗；正常值恒等，观感零变化。
        layerBlock = layerBlock?.let { userBlock ->
            {
                userBlock(this)
                scaleX = scaleX.finiteOrZero()
                scaleY = scaleY.finiteOrZero()
                translationX = translationX.finiteOrZero()
                translationY = translationY.finiteOrZero()
                alpha = alpha.finiteOrZero()
            }
        },
        onDrawSurface = {
            // 官方口径：静息时选中涂层平涂、按压淡出 + 官方 0.03f·p 黑纱。
            // （2026-10-02「涂料下沉」试验过把 tint 搬进捕获层、真机无差异，已回退——
            //   tint 仍画在这里，即采样图之上；红内容的明度上限 = 1−a，见 MeloXApp.kt。）
            drawRect(surfaceColor, alpha = 1f - p)
            drawRect(Color.Black.copy(alpha = 0.03f * p))
        },
    )
}
