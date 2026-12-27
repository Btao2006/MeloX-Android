package com.lladlam.melox.ui.player

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

/**
 * 横屏沉浸封面的**右缘渐隐**（2026-12-05 v4，用户口径：「封面要铺满左边」）。
 *
 * ## 核心口径
 * 左半区（0 ~ 50% 屏宽）必须读作**一整块实心封面**：
 * - **左边缘实心贴屏**（不做左缘渐隐 —— v3 的 10% 左渐隐让封面左侧发虚，用户判「没铺满左边」）。
 * - **实心区拉到封面宽度的 78%** ⇒ 屏宽约 39% 之前完全清晰；
 * - 只在**右缘最后 22%** 淡进流光（ease-out：前快后缓），右边界完全透明 ⇒ 无切割线。
 *
 * ## 关键约束
 * - 蒙版用 `DstIn` + `CompositingStrategy.Offscreen` ⇒ **只作用于封面自己**，
 *   不会把下层流光一起淡掉。
 * - 用 `Color.Black.copy(alpha = 0f)` 而不是 `Color.Transparent`：保证 RGB 与起点一致，
 *   插值过程不掺其它颜色（避免灰边）。
 * - 渐隐起点随 `progress` 从右边界左移（0 = 完全不淡出、1 = 78% 起的完整渐隐），
 *   跟着 480ms 形变动画一起展开。
 * - API < 31 无 RenderEffect 支持 ⇒ 直接不挂（退化矩形封面，不崩）。
 *
 * @param progress 0 = 无渐隐（竖屏 / 转屏途中）；1 = 完整沉浸渐隐。由 `immersiveP` 驱动。
 * @param solidEnd 完整沉浸时开始淡出的位置（× 自身宽度）。默认 [FADE_SOLID_END]（封面用）；
 *   模糊延伸带传更小值 ⇒ 渐变带更长 ⇒「封面 → 模糊 → 流光」的交接更柔（用户：
 *   「和流光背景的交接还是有点突兀，就像是画了一条竖线一样」）。
 */
internal fun Modifier.meloXImmersiveCoverFade(
    progress: Float,
    solidEnd: Float = FADE_SOLID_END,
    fastPortion: Float = FADE_FAST_PORTION,
    attenuation: () -> Float = { 1f },
): Modifier {
    if (progress <= 0.001f) return this
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    return this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            // 渐隐起点随进度左移：p=0 → 1.0（不淡出）；p=1 → solidEnd（起淡）。
            val p = (progress * attenuation()).coerceIn(0f, 1f)
            if (p <= .001f) return@drawWithContent
            val end = 1f - (1f - solidEnd) * p
            val mid = end + (1f - end) * fastPortion
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Black,
                    end to Color.Black,
                    mid to Color.Black.copy(alpha = 0.55f),
                    1f to Color.Black.copy(alpha = 0f),
                ),
                blendMode = BlendMode.DstIn,
            )
        }
}

/**
 * 完整沉浸时右缘渐隐的起点（× 封面宽度）。
 * - `0.78` ⇒ 前 78% 实心（屏宽约 0~39% 全清晰），最后 22% 淡进流光。
 * - 调小 ⇒ 更早淡出、封面更「虚」；调大 ⇒ 封面更实、过渡带更窄（太接近 1 会读出硬边）。
 */
private const val FADE_SOLID_END = 0.78f

/** 过渡带里「前快后缓」的分界比例（ease-out 形状）。调小 ⇒ 尾巴更长更柔。 */
private const val FADE_FAST_PORTION = 0.45f

/**
 * 横屏沉浸封面的**右侧模糊延伸带**（2026-12-05，用户口径：
 * 「am 原版更像是右边还有模糊封面延伸带，而不是直接渐变」）。
 *
 * ## 观感目标（AM 口径）
 * 封面右缘 → **一段同源模糊的封面**（像封面被拉长、虚化地延伸出去）→ 再淡进流光。
 * 三层颜色同源同色相 ⇒ 读作「封面自己化开」，而不是「一张图边上贴了条渐变」。
 *
 * ## 实现
 * - 位置：屏幕最左（`Alignment.CenterStart`），高度 = 屏幕高（与封面同高、上下贴边）。
 * - 宽度：屏幕高 × [BLUR_BAND_WIDTH_RATIO]（1.25 ⇒ 450dp ≈ 屏宽 57%，屏幕中间偏右）。
 * - 内容：同源封面 `ContentScale.Crop` + 高斯 [BLUR_BAND_RADIUS]（28dp）。
 * - 右缘：**长渐变**（从 [BLUR_BAND_FADE_START] 42% 就起淡，261dp 过渡带）——
 *   用户实测「和流光背景的交接还是有点突兀，就像是画了一条竖线一样」⇒
 *   原来只淡最后 22%（99dp），在可见区（封面右缘之外约 90dp）里读作硬边。
 *   现在整个可见区都在渐变中，没有「从这里开始淡」的起点线。
 * - 微压暗 [BLUR_BAND_DIM_ALPHA]：模糊带比流光略暗，交界处不会出现亮度台阶。
 *
 * ## 性能
 * 这是背景层新增的**一层**全屏（450×360dp）高斯模糊（≈ +3~4ms/帧，仅横屏沉浸态）。
 * 与现有 `MeloXBlurredArtworkBackdrop` 同量级；若真机掉帧再降 `BLUR_BAND_RADIUS`。
 *
 * ⚠ 必须在**背景层**（封面 Box 之外）绘制：封面 Box 有 `clip`（圆角），子元素伸出会被裁。
 */
@Composable
internal fun MeloXImmersiveCoverBlurBand(
    artworkUrl: String?,
    modifier: Modifier = Modifier,
) {
    if (artworkUrl.isNullOrBlank()) return
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    Box(
        modifier = modifier
            .fillMaxHeight()
            // ★★ 关键（2026-12-05 修「封面右边有竖线感」）：
            //   容器宽度 = **封面宽度**（屏高 = 正方形），与封面本体**同一 Crop 几何**；
            //   再用 `scaleX = 1.25` 横向拉伸到 1.25 倍宽度做「延伸」。
            //   ⚠ 旧版直接用 450dp 宽的容器 ⇒ `ContentScale.Crop` 的宽高比是 1.25:1，
            //     而封面是 1:1 ⇒ 同一横向位置显示的是原图**不同区域** ⇒
            //     封面右缘渐隐露出的模糊带颜色对不上 ⇒ 读作一条色差竖线。
            //   拉伸导致的形变在 28dp 高斯下不可见，但颜色/位置与封面严格同源。
            .width(screenHeightDp)
            .graphicsLayer {
                scaleX = BLUR_BAND_WIDTH_RATIO
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .meloXImmersiveCoverFade(
                progress = 1f,
                solidEnd = BLUR_BAND_FADE_START,
                fastPortion = 0.42f,
            ),
    ) {
        AsyncImage(
            model = artworkUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(BLUR_BAND_RADIUS),
        )
        // 微压暗：让模糊带比流光略暗，避免交界处出现「亮度台阶」被读成一条线。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = BLUR_BAND_DIM_ALPHA)),
        )
    }
}

/** 模糊延伸带宽度（× 屏幕高）。1.25 ⇒ 450dp ≈ 屏宽 57%（屏幕中间偏右一点）。
 *  调大 ⇒ 延伸更远；调小 ⇒ 更贴近封面宽度。 */
private const val BLUR_BAND_WIDTH_RATIO = 1.25f

/** 延伸带右缘开始淡出的位置（× 自身宽度）。0.42 ⇒ 261dp 的超长过渡带（求「无竖线」）。 */
private const val BLUR_BAND_FADE_START = 0.42f

/** 延伸带整体压暗量（叠一层半透明黑）。0.08 ⇒ 略暗于流光，消除亮度台阶。 */
private const val BLUR_BAND_DIM_ALPHA = 0.08f

/** 延伸带高斯半径。调大 ⇒ 更糊（更像纯氛围）；调小 ⇒ 能看出封面纹理。 */
private val BLUR_BAND_RADIUS = 28.dp

// ============================================================================
// 竖屏沉浸封面 —— v3：清晰封面本体（由封面 section 变形承担）+ 底部延伸带（本文件）
// （2026-12-09 三次修正。用户给真实效果图：网易云「心动」页 = **完整 1:1 封面贴顶、
//   下面同色延伸渐隐**，并判 v1/v2 为「强行铺满屏幕 / 低清 / 不是全部展现封面」）
//
// ⚠ v1（播客页 `music.biz.voice.player.immersive`）与 v2（歌曲页
//   `PlayerCustomBackgroundView` 的整屏模糊铺满）都错在同一件事：**让背景层独自
//   承担封面**。网易云的清晰封面本体是它自己那一层视图，模糊只用于**延伸与氛围**。
//   ⇒ 本文件只负责「封面底边往下那一段延伸」；清晰封面本体由封面 section 自己
//     变形承担（`portraitImmersiveP` → 满宽 1:1、贴顶、圆角 0），见
//     `MeloXIOSNowPlayingSharedHost` 的竖屏沉浸几何。
// ============================================================================

/**
 * 竖屏沉浸封面的**底部延伸带**（网易云「全屏背景」里封面下方那段同色渐隐）。
 *
 * ## 它解决什么
 * 清晰封面（满宽 1:1、贴顶）底边是**硬边** —— 直接接背景会读成「贴了一张图」。
 * 这段延伸带用**同一张封面**（同一 `ContentScale.Crop` 几何、纵向拉伸 + 高斯）铺到
 * 封面底边之下，再渐隐进背景 ⇒ 读作「封面自己化开」。
 * 与横屏右侧那条模糊延伸带（[MeloXImmersiveCoverBlurBand]）同源同构。
 *
 * ## 几何（必须与封面本体严格对齐）
 * - 容器：满宽 × (`封面边长` + [MELT_TAIL_HEIGHT])，贴背景层顶边。
 *   封面本体在屏幕坐标里也是从 y=0 起、边长 = 屏宽 ⇒ 底边 = 屏宽。
 * - 图像：1:1 铺满宽度（与封面同一 `ContentScale.Crop` 几何），再纵向拉伸
 *   (`total / edge`) 到整条延伸带 ⇒ 横向逐像素同源，纵向拉伸在 26dp 高斯下不可见。
 * - 横向 [MELT_OVERSCAN] 过扫：`Modifier.blur` 的 RenderEffect 会被 layer 边界裁断，
 *   过扫后被裁的那圈落在屏幕外 ⇒ 左右边缘不会出现「发虚 / 发暗」的竖边。
 * - 纵向渐隐：封面底边**上方** [MELT_FADE_LEAD] 就开始淡（那一段被封面盖住看不见），
 *   到底边下方 [MELT_FADE_LENGTH] 完全透明 ⇒ 交界处不是「从这里开始淡」的一条线。
 *
 * ## 性能
 * 一层（屏宽 × ~570dp）高斯，与横屏延伸带同量级；只在沉浸态挂载。
 *
 * @param artworkUrl 当前封面 URL（与封面本体同一首，切歌时 `crossfade(400)` 跟随）。
 */
@Composable
internal fun MeloXPortraitCoverMelt(
    artworkUrl: String?,
    modifier: Modifier = Modifier,
) {
    if (artworkUrl.isNullOrBlank()) return
    val context = LocalContext.current
    // 512px 取样够用：整条带子最终 26dp 高斯，细节全被抹平；crossfade 400ms 让切歌时
    // 延伸带跟着旧图淡进新图（与封面的 420ms 过渡同向）。
    val model = remember(context, artworkUrl) {
        ImageRequest.Builder(context)
            .data(artworkUrl)
            .size(512, 512)
            .crossfade(400)
            .build()
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val edge = maxWidth
        if (edge.value <= 1f) return@BoxWithConstraints
        val total = edge + MELT_TAIL_HEIGHT
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(total)
                // 镜像副本高度 = 屏宽（> 容器高度），会向下溢出 ⇒ 必须裁在本条带子里。
                .clipToBounds()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    val h = size.height.coerceAtLeast(1f)
                    val solid = (edge - MELT_FADE_LEAD).toPx() / h
                    val end = (edge + MELT_FADE_LENGTH).toPx() / h
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Black,
                            solid.coerceIn(0f, 1f) to Color.Black,
                            end.coerceIn(0f, 1f) to Color.Black.copy(alpha = 0f),
                            1f to Color.Black.copy(alpha = 0f),
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            // ★★ 镜像副本（对齐 ArchiveTune `ImmersivePlayerScreen` 的手法）：
            //   顶边**对准封面底边**、`scaleY = -1` 纯纵向翻转 ⇒ 接缝那一行显示的就是封面
            //   最后一行像素（横向逐列对齐），比「纵向拉伸」更不可能出现色差/错位。
            //   横向过扫把 blur 的 layer 边界裁断推到屏幕外。
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset(y = edge)
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer {
                        scaleX = MELT_OVERSCAN
                        // ★ 纯纵向镜像（不旋转）：横向逐列对齐 ⇒ 接缝不出现左右错位。
                        scaleY = -MELT_OVERSCAN
                        // ★ 翻转轴钉在**底边**：节点底边永远停在封面底边那条线上
                        //   ⇒ 接缝显示的是封面最后一行像素（若用默认中心轴，接缝会错开
                        //   0.08×边长，内容对不上）。
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .blur(MELT_BLUR_RADIUS),
            )
        }
    }
}

/** 延伸带在封面底边之下还要铺多高。180dp ⇒ 渐隐走完（140dp）后仍有 40dp 余量。 */
private val MELT_TAIL_HEIGHT = 180.dp

/** 渐隐起点 = 封面底边**上方**这么多（被封面盖住）⇒ 交界处不出现「起淡线」。 */
private val MELT_FADE_LEAD = 24.dp

/** 渐隐长度（从封面底边算起）。140dp ≈ 竖屏 16% 屏高，接近网易云截图比例。 */
private val MELT_FADE_LENGTH = 140.dp

/** 延伸带高斯半径。与横屏 `BLUR_BAND_RADIUS`（28dp）同档，两方向观感一致。 */
internal val MELT_BLUR_RADIUS = 26.dp

/** 横向过扫。16% ⇒ 每侧 8%（1080p 上 ~43px）落在屏幕外，遮住 blur 的 layer 边界裁断。 */
private const val MELT_OVERSCAN = 1.16f

/**
 * 竖屏沉浸封面的**底边自渐隐**（对齐 ArchiveTune `ImmersivePlayerScreen` 的 `stageFadeMask`）。
 *
 * ## 为什么必须有
 * 封面本体是硬边的：即使下面垫了镜像延伸带，`y = 封面底边` 那一行仍然会读作
 * 「一张图到这里结束了」。让封面**自己在底部化开**（最后 [COVER_FADE_HEIGHT] 淡到 0），
 * 延伸带从下面接上来 ⇒ 整屏读作「同一张图一直延续下去」。
 *
 * ## 口径
 * - 不遮内容：从底部 [COVER_FADE_START]（≈ 底边往上 74dp）才开始淡，上面 81% 完全不透明。
 * - `progress` 随 `portraitImmersiveGeomP` 长出来 ⇒ 形变途中不会突然出现一条渐变。
 * - `DstIn` 只作用于封面自己（`CompositingStrategy.Offscreen`），不吃背景。
 * - API < 31 无 RenderEffect 不需要，但 DstIn 是普通绘制 ⇒ 全版本可用，不设门槛。
 */
internal fun Modifier.meloXPortraitCoverEdgeFade(progress: Float): Modifier =
    if (progress <= 0.001f) this else meloXPortraitCoverEdgeFade { progress }

// The moving image uses the same edge mask as the resident cover. Read progress at draw time.
internal fun Modifier.meloXPortraitCoverEdgeFade(progress: () -> Float): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            drawCoverVerticalFade(progress())
        }

// The sharp video and the full-screen still use identical edge falloffs.
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCoverVerticalFade(progress: Float) {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.001f) return
    val topEnd = COVER_TOP_FADE_END * p
    val bottomStart = 1f - (1f - COVER_FADE_START) * p
    // ⚠ 只有一层 Offscreen + 一次 drawRect（上下用同一段渐变描述）：
    //   叠两个 graphicsLayer{Offscreen} 会多一次离屏合成，静态封面不值得。
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0f),
            topEnd to Color.Black,
            bottomStart to Color.Black,
            1f to Color.Black.copy(alpha = 0f),
        ),
        blendMode = BlendMode.DstIn,
    )
}

/** 沉浸落定态：封面从自身高度的 81% 处开始淡出（最后 ~74dp 化开）。 */
private const val COVER_FADE_START = 0.81f

/** 沉浸落定态：封面顶部 12%（≈43dp）从透明淡入。 */
private const val COVER_TOP_FADE_END = 0.12f
