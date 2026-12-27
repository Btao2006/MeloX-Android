package com.lladlam.melox.ui.player

import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lladlam.melox.playback.MeloXAudioReactiveRuntime
import com.lladlam.melox.MeloXAppVisibility
import com.lladlam.melox.ui.MeloXUiMotionRuntime
import com.lladlam.melox.ui.settings.MeloXLyricsRenderingQuality
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

/** Shared saturation math for CPU, GPU and prewarm paths. */
internal fun flowingLightBaseSaturation(userSaturation: Float, pauseScale: Float): Float =
    (userSaturation.coerceIn(0f, 2f) * pauseScale.coerceIn(0f, 1f)).coerceIn(0f, 2f)

internal fun flowingLightSaturationWithBoost(baseSaturation: Float, boost: Float): Float {
    val base = baseSaturation.coerceIn(0f, 2f)
    return (base + (2f - base) * boost.coerceIn(0f, 1f)).coerceIn(0f, 2f)
}

@Composable
internal fun MeloXBlurredArtworkBackdrop(
    artworkUrl: String?,
    modifier: Modifier = Modifier,
    /**
     * 🔧 2026-11-30（K20 实测）：**廉价档**，只给「自动降级到低端背景」这条路径用。
     *
     * 为什么要有它：`Modifier.blur(38.dp)` 是一张全屏离屏层 + 高斯，实测在 Adreno 640
     * 上 90Hz 口径下每帧约 **35ms**（播放页拖进度条：开背景 p50 46ms / 98% janky，
     * 关背景 p50 11ms / 0.77% janky）。也就是说上一版「降级到模糊封面」等于把
     * 流光那 12ms 换成了一张更贵的全屏模糊 —— 交互一样卡。
     *
     * 做法：同一张封面按 **64×64** 取回来，直接双线性放大铺满（去掉 `.blur`）。
     * 38dp 模糊在 1080p 上 sigma ≈ 100px，本来就把结构糊没了 ⇒ 观感是同一类
     * 「色块云」，但只剩一次贴图，实测 p50 回到 11ms 档。
     *
     * ⚠ 只在 [cheap] 为 true 时生效：用户**自己选**「模糊封面」背景时仍走原来的
     *   320px + 38dp 模糊，逐像素不变。
     */
    cheap: Boolean = false,
    /**
     * 遮罩强度倍率（默认 1 = 现有「模糊封面」背景逐像素不变）。
     *
     * ★ 2026-12-09：竖屏沉浸封面要的是**封面色氛围**而不是暗场 —— 参照开源实现
     *   ArchiveTune `ImmersivePlayerScreen` 的 lowerScrim（0 → 3% → 14% → 40%）。
     *   传 0.55 ⇒ 30%×0.55 ≈ 16.5%、底部 48%×0.55 ≈ 26%，整页保住封面饱和度。
     */
    scrimStrength: Float = 1f,
) {
    val context = LocalContext.current
    val artworkModel = remember(context, artworkUrl, cheap) {
        val size = if (cheap) 64 else 320
        ImageRequest.Builder(context).data(artworkUrl).size(size, size).crossfade(220).build()
    }
    // 🔴 2026-11-24 16:0x（对照 meilox `FluidBackground.kt:177-186`）：
    //   无专辑/加载失败时，meilox 在网格位置画**不透明** `Color(0xFF606060)`
    //   —— 原注释：「Match the neutral cover after the texture processor's 0.75
    //   brightness while its first shader is prepared, **without exposing the page
    //   below**」。fork 之前此处只画 30% 黑罩 + 渐变罩 ⇒ 无封面时背景几乎透明、
    //   下层页面透出，与 meilox 的"永远有一块实心中性底"不同源。
    //   ⚠ 文字遮蔽罩（30% 黑 + 竖向渐变）是 fork 自有设计，**保留不动** ⇒ 合成结果
    //     比 meilox 的 0x606060 略暗，但「不透明」这一语义已对齐。
    //   ⚠ 只在完全没有封面时走这支；有封面时逐像素不变。
    if (artworkUrl.isNullOrBlank()) {
        Box(
            modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color(0xFF606060)) },
        ) {
            MeloXBlurredBackdrop(null, Modifier, cheap = cheap, scrimStrength = scrimStrength)
        }
        return
    }
    MeloXBlurredBackdrop(artworkModel, modifier, cheap = cheap, scrimStrength = scrimStrength)
}

/**
 * Shared renderer for the blurred artwork and custom-image backdrops: the
 * same 38dp blur, 18% overscan and Apple-style legibility scrims. Routing the
 * custom image through this renderer keeps lyric contrast identical to the
 * established mode instead of exposing a flatter, brighter background.
 */
@Composable
internal fun MeloXBlurredBackdrop(
    model: Any?,
    modifier: Modifier = Modifier,
    /** 见 [MeloXBlurredArtworkBackdrop] 的 `cheap`：true 时不做全屏高斯，只放大低分辨率图。 */
    cheap: Boolean = false,
    /** 见 [MeloXBlurredArtworkBackdrop] 的 `scrimStrength`：遮罩强度倍率（默认 1 = 原样）。 */
    scrimStrength: Float = 1f,
) {
    androidx.compose.foundation.layout.Box(modifier.fillMaxSize()) {
        // ★★★ 2026-11-06：**回到上游原版**（删掉 2026-11-04 加的 LOD=4 降采样 +
        //   动画期 22dp 降半径）。理由不是「想省事」，是这两笔已经被实测证伪：
        //
        //   · 11-05 严格 A/B（root 静默换包、同协议 5 轮 × 600 帧）：
        //     OPEN 方向更慢 0.5ms、CLOSE 方向更快 0.46ms ⇒ **方向相反、幅度 ±5%**，
        //     即无可测收益。
        //   · 根因：Skia 的 RenderEffect blur 对大 sigma **本来就自动降采样**（这正是
        //     「暂停态无模糊 9.88ms ≈ 播放态 38dp 全屏模糊 9.92ms」的原因），手写 LOD
        //     是重复劳动；省不到时间，却要额外付一次「1/4 光栅化 + 4× 放大」的代价 ——
        //     封面里的文字/发丝这类高频会被折成硬边块，放大后就是肉眼可见的「露馅」。
        //
        //   ⛔ 别再按「像素量 1/16、半径 1/4」的算术把它加回来：这笔账 Skia 已经算过。
        //   ⛔ 也别再把 `relaxed` 那种「动画期降半径」加回来 —— 同样无收益，且动画期
        //     正是背景被放大最多、最容易被看出糊得不均匀的时刻。
        if (cheap) {
            // 廉价档：不挂 RenderEffect，只把 64px 的图双线性铺满（≈ 38dp 模糊的低频结果）。
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.18f; scaleY = 1.18f },
            )
        } else {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.18f; scaleY = 1.18f }
                    .blur(38.dp),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black.copy(alpha = .30f * scrimStrength))
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = .05f * scrimStrength),
                        Color.Black.copy(alpha = .48f * scrimStrength),
                    ),
                ),
            )
        }
    }
}

/**
 * Three slow artwork planes based on Apple Music's lyric background: 120s,
 * 90s and 70s linear rotations. Low quality deliberately keeps one plane to
 * avoid turning a lyric view into three full-screen blur passes.
 */
@Composable
internal fun MeloXLyricsArtworkBackdrop(
    artworkUrl: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    planeOverride: Int? = null,
) {
    val context = LocalContext.current
    val appInForeground = MeloXAppVisibility.isForeground
    val quality = MeloXSettingsRuntime.lyricRenderingQuality
    val basePlaneCount = when (quality) {
        MeloXLyricsRenderingQuality.Low -> 1
        MeloXLyricsRenderingQuality.Balanced -> 2
        MeloXLyricsRenderingQuality.High -> 3
    }
    // 每层都是一张全屏模糊离屏层，转场期同时挂满会在 RenderThread 的 Drawing 段
    // 叠出 4ms+（实测总帧 11~27ms，预算 11.07ms）。转场只有 350ms 且画面本身在
    // 快速位移，少一层模糊在观感上分辨不出来，所以转场期降级、落定后立刻复原。
    val planeCount = planeOverride?.coerceIn(1, basePlaneCount) ?: basePlaneCount
    val backgroundFrameRate = MeloXSettingsRuntime.lyricBackgroundFrameRate.coerceIn(15, 60)
    val saturation = if (MeloXSettingsRuntime.lyricReduceMotion) 3.5f else 2.5f
    // 每层的 ColorFilter 现在自带 alpha（见下方 2026-10-23 注释），不再共用同一个。
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val elapsedWhilePlayingMs = remember(artworkUrl) { mutableLongStateOf(0L) }
    val artworkModel = remember(context, artworkUrl) {
        ImageRequest.Builder(context).data(artworkUrl).size(384, 384).crossfade(220).build()
    }

    // The source implementation invalidates its Canvas roughly every 42ms
    // (~24fps). Throttling here is intentional: three blurred planes at 60fps
    // make the lyric page visibly hotter without improving the slow motion.
    // A track change must keep redrawing briefly even while paused: the lyric
    // control surface samples this recorded layer, and a layer that stops
    // drawing keeps the previous track in the blurred controls.
    val settleUntilMs = remember(artworkUrl) { SystemClock.elapsedRealtime() + 1_600L }
    LaunchedEffect(planeCount, artworkUrl, backgroundFrameRate, appInForeground) {
        var previousFrameAt = SystemClock.elapsedRealtime()
        while (true) {
            val now = SystemClock.elapsedRealtime()
            if ((!latestIsPlaying && now >= settleUntilMs) || !appInForeground) {
                previousFrameAt = now
                delay(500L)
                continue
            }
            elapsedWhilePlayingMs.longValue += now - previousFrameAt
            previousFrameAt = now
            delay((1_000L / backgroundFrameRate.toLong()).coerceAtLeast(1L))
        }
    }

    androidx.compose.foundation.layout.Box(modifier.fillMaxSize()) {
        // ★★ 2026-11-04（LOD 降采样）：每层模糊不再按全屏尺寸光栅化，推导见 `BackdropBlurLod`。
        //   单层原来是全屏 4.56M px × sigma≈72px 的高斯（本文件下方注释实测过 ≈4ms Drawing），
        //   High 质量三层就是 12ms ⇒ 必然超 11.07ms 的帧预算。降到 1/4 尺寸后
        //   像素量 1/16、半径 1/4，三层同时挂也进得了预算。
        val lod = backdropBlurLod
        // Compose keeps only one bitmap generation and one set of full-screen
        // blur nodes alive during artwork changes.
        //
        // ⚠⚠⚠ 2026-10-22（GPU 侧，第二批）：**旋转必须待在模糊层的「外面」**。
        //
        //   原来 `AsyncImage.graphicsLayer{scale,rotationZ,alpha}.blur(r)` 是**一个** RenderNode
        //   （Compose 会合并同一 Modifier 链上相邻的 graphicsLayer 与 blur）。而 `rotationZ` 由
        //   `elapsedWhilePlayingMs` 驱动、**每 42ms 变一次**（默认 24fps，见
        //   `lyricBackgroundFrameRate`）⇒ 那个层的 displaylist 每 42ms 失效一次 ⇒
        //   **整张全屏位图重新光栅化 + 重算一次高斯模糊**。本文件第 104~106 行的注释已经
        //   实测过单层成本 ≈ 4ms RenderThread Drawing，而帧预算只有 11.07ms、默认 High
        //   质量是 3 层（`MeloXLyricsRenderingQuality.High`）⇒ 每 42ms 必然攒出一个 12ms 的
        //   超预算帧。这就是「歌词页打开/收起、以及转屏时卡」的 GPU 侧主因（上一批只治了
        //   CPU 侧重组成，动不到这里）。
        //
        //   改法利用高斯模糊的**旋转等变性** `blur(rotate(θ,x)) ≡ rotate(θ,blur(x))`：
        //   把 rotationZ/alpha/translation 提到外层，模糊层的内容从此**恒定**
        //   （只在换歌/换图时变一次），每帧只更新外层矩阵 —— GPU 上退化成一次纹理采样。
        //
        //   ⚠ `scale` 必须**跟着一起提到外层**，不能留内层：内层纹理只有屏幕那么大，
        //     外层旋转 360° 时四角会露空。提到外层后，1.34 倍放大的是「已模糊的屏幕纹理」，
        //     等于把 overscan 补在旋转之后 ⇒ 不露角。
        //     代价是模糊半径被放大 1.34 倍，所以内层半径要除以 1.34 作为补偿：
        //     30dp / 1.34 ≈ 22.4dp、24dp / 1.34 ≈ 17.9dp —— 屏幕上看到的模糊强度**逐像素不变**。
        //     ⛔ 不要图省事把内层半径写回 30dp，那样背景会明显变糊。
        repeat(planeCount) { index ->
            // ★★ 2026-10-23：把每层的 `alpha` 从**外层 graphicsLayer** 搬到**内层 colorFilter**。
            //
            //   实测依据（真机 iQOO 15 / V2505A，dumpsys gfxinfo + atrace）：
            //     歌词页开闭 p50 total=14.7ms（预算 11.07ms@90Hz），GPU p50=6.74ms，
            //     而组合/布局只有 0.05ms ⇒ 瓶颈全在绘制管线，不在重组。
            //     trace 里 RenderThread **每 32~42ms**（正好等于 `lyricBackgroundFrameRate`
            //     的推进周期）就重传一整批纹理，其中含 2 张 `1196x2758` 全屏位图（各 ~13MB），
            //     且每次 image id 都不同 ⇒ **每帧新建 Image 并全屏重传**。
            //
            //   机制：外层 graphicsLayer 同时挂着 `alpha`(.48/.28) 与 `rotationZ`。
            //     · `alpha < 1` 让这一层**必须离屏**（非透明合成）；
            //     · `rotationZ` 每 42ms 变一次 ⇒ 这个全屏离屏层**每 42ms 重新光栅化**，
            //       连里面的高斯模糊一起重做，再整张重传纹理。3 个平面就是 3 份。
            //
            //   改法：高斯与合成都是线性的（`blur(a·x) = a·blur(x)`，
            //     src-over 合成里 `alpha=0.48` 等价于「源 alpha 预乘 0.48」），
            //     所以把 alpha 挪到内层 ColorMatrix 的 alpha 行（只缩 A，不动 RGB），
            //     与外层 alpha 的**逐像素结果完全相同**。
            //     外层于是只剩 scale/rotation/translation 这些**纯变换** ⇒ RenderNode
            //     每帧只更新矩阵，子树 displaylist 与模糊纹理全体复用，不再重光栅化。
            //
            //   ⚠ 逐像素等价的推导：非预乘存储下，(R,G,B,A) 绘制时预乘为 (R·A, G·A, B·A, A)。
            //     只缩 alpha 行 ⇒ (R·0.48A, …, 0.48A) = 0.48 × (R·A, …, A) ⇒ 与整体 alpha 一致。
            //     ⛔ 不要图省事把 RGB 行也乘 0.48，那样会变成 0.48² 双重变暗。
            //   ⚠ `scale = 1.34` 仍必须留在外层（旋转时四角防露空，见上方注释）；
            //     它只是纯变换，超出父边界的部分由外壳的 `clip = true` 裁掉，不产生离屏。
            val planeAlpha = if (index == 0) .48f else .28f
            val planeColorFilter = remember(saturation, planeAlpha) {
                ColorFilter.colorMatrix(
                    ColorMatrix().apply {
                        setToSaturation(saturation)
                        // 4x5 行优先 ⇒ index 18 就是 [3][3]（alpha 输出对 alpha 输入的系数）。
                        // 只缩 alpha 行、不动 RGB，才等价于整体 alpha（见上方推导）。
                        values[18] = planeAlpha
                    },
                )
            }
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.34f
                        scaleY = 1.34f
                        val elapsed = elapsedWhilePlayingMs.longValue.toFloat()
                        val duration = when (index) {
                            0 -> 120_000f
                            1 -> 90_000f
                            else -> 70_000f
                        }
                        val direction = if (index == 0) -1f else 1f
                        rotationZ = direction * (elapsed % duration) / duration * 360f
                        translationX = (index - 1) * 34f
                        translationY = (1 - index) * 22f
                        // ⛔ 这里不要再写 `alpha = …`：那会把这层重新变成离屏，回到
                        //    「每 42ms 全屏重光栅化」的老路（见上方 2026-10-23 注释）。
                    },
            ) {
                // 内层：按 1/LOD 测量并以 r/LOD 模糊，再放大回外层尺寸（见 [backdropBlurLod]）。
                // ⚠ 放大必须挂**这一层**、不能并进外层：外层要保持「只有纯变换」，
                //   模糊纹理才能跨帧复用（见上方 2026-10-23 的整套推导）。
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().backdropBlurLod()) {
                    AsyncImage(
                        model = artworkModel,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = planeColorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(
                                // 外层放大 1.34 倍、本层再放大 lod 倍 ⇒ 内层半径等比例缩小，
                                // 屏幕上的强度不变。
                                (if (quality == MeloXLyricsRenderingQuality.High) 22.4.dp else 17.9.dp) / lod,
                            ),
                    )
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black.copy(alpha = .34f))
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = .52f)),
                ),
            )
        }
    }
}

/**
 * Android renderer for MeloX's artwork-driven Flowing Light background.
 * Palette extraction is identical in shape to ArtworkAccentColorProvider:
 * 160px downsample -> 3x3 cell averages. Android has no SwiftUI MeshGradient
 * equivalent on all supported API levels, so the nine control colors are laid
 * out as overlapping radial fields and then sampled through a time-varying
 * domain warp. The warp is what makes the field flow; the earlier version only
 * moved the field centers and read as breathing rather than motion.
 *
 * Brightness is fixed. When a real beat analysis is available its energy/beat
 * drive the warp speed and amplitude; otherwise the field drifts at a constant
 * speed from the synthetic playback clock.
 */
@Composable
internal fun MeloXFlowingLightBackdrop(
    artworkUrl: String?,
    isPlaying: Boolean,
    mediaId: String? = null,
    modifier: Modifier = Modifier,
    mixOutgoingArtworkUrl: String? = null,
    mixIncomingArtworkUrl: String? = null,
    /**
     * AutoMix cross-fade progress (0 → 1), read lazily because it updates every
     * frame. Its duration comes from the analysed beat grid, so the boost follows
     * the real transition instead of a fixed timer.
     */
    mixProgress: () -> Float = { 0f },
) {
    val context = LocalContext.current
    val appInForeground = MeloXAppVisibility.isForeground
    var targetPalette by remember { mutableStateOf(ArtworkDynamicPalette.Fallback) }
    // AutoMix transition: both covers are on screen, so the background can be
    // pushed to its most saturated / fastest state. The weight follows the real
    // cross-fade progress (whose duration is derived from the beat analysis), so
    // it peaks at the middle of the mix and returns to zero as it completes —
    // no fixed 1.4s/2s timers that would drift from the actual transition.
    val mixingCovers = mixIncomingArtworkUrl != null
    fun mixBoostAt(progress: Float): Float =
        if (mixingCovers && MeloXSettingsRuntime.flowingLightMixBoostEnabled) {
            sin(Math.PI * progress.coerceIn(0f, 1f).toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
    // Keep the user preference as the cache key, but lower only the rendered
    // saturation while paused. The animation is deliberately state-driven so
    // pause/resume cannot produce a one-frame chroma jump.
    val userSaturation = MeloXSettingsRuntime.flowingLightSaturation.coerceIn(0f, 2f)
    val pauseSaturationScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else .75f,
        animationSpec = tween(360),
        label = "flowing-light-pause-saturation",
    )
    val baseSaturation = flowingLightBaseSaturation(userSaturation, pauseSaturationScale)
    val latestBaseSaturation = rememberUpdatedState(baseSaturation)
    val baseSpeed = MeloXSettingsRuntime.flowingLightSpeed.coerceIn(.25f, 2f)
    fun saturationFor(boost: Float): Float {
        // Canvas/GPU draws can run after the composition that created this
        // lambda. Read the animated pause target at draw time so both paths
        // observe the same 25% desaturation ramp.
        return flowingLightSaturationWithBoost(latestBaseSaturation.value, boost)
    }
    fun speedFor(boost: Float) = baseSpeed + (2f - baseSpeed) * boost
    val renderingQuality = MeloXSettingsRuntime.lyricRenderingQuality
    val backgroundFrameRate = MeloXSettingsRuntime.lyricBackgroundFrameRate.coerceIn(15, 60)
    // ★★ 2026-11-30（方案 A+D，见 `MeloXBackdropMotion`）：
    //   这台机器撑不撑得住「主界面 + 全屏流光」由实测帧间隔判定；撑不住就**静态化**。
    //   `animated` 是 Compose 状态 ⇒ 翻转会让下面的 `LaunchedEffect` 重启并进入静态分支。
    val backdropAnimated = MeloXBackdropMotion.animated
    // ⚠ 帧指标监听挂在**背景宿主**（`MeloXPlayerBackgroundLayer`）上，不在这里：
    //   自动降级后宿主会把流光换成静态模糊封面，这条 composable 就不再组合了，
    //   监听若挂在这里，Activity 重建后永远不会被重新挂上。
    val meshWidth = when (renderingQuality) {
        MeloXLyricsRenderingQuality.Low -> 24
        MeloXLyricsRenderingQuality.Balanced -> 32
        MeloXLyricsRenderingQuality.High -> 48
    }
    val meshHeight = meshWidth * 23 / 10
    val gpuShader: MeloXFlowingLightShader? = remember {
        // 「打开就闪退且无日志」的 ColorOS 系机型走 CPU 网格：AGSL 编译失败在部分
        // GPU 驱动上是原生 abort，Kotlin try/catch 拦不住。判定见 MeloXDeviceQuirks
        // （内部已含 API 33 检查）。
        if (com.lladlam.melox.core.diagnostics.MeloXDeviceQuirks.agslFlowLightAllowed()) {
            // Keep this class out of the API < 33 verifier path. The AGSL class
            // directly references android.graphics.RuntimeShader (API 33), and
            // R8 inlining it here used to crash Android 10 during draw.
            runCatching {
                Class.forName("com.lladlam.melox.ui.player.MeloXFlowingLightGpu")
                    .getMethod("create")
                    .invoke(null) as? MeloXFlowingLightShader
            }.onFailure {
                Log.w("MeloXFlowLightGpu", "Unable to load AGSL shader; using CPU mesh", it)
            }.getOrNull()
        } else {
            null
        }
    }
    val gpuBrush = remember(gpuShader) { gpuShader?.brush() }
    val meshBitmaps = remember(meshWidth, meshHeight) {
        List(2) { Bitmap.createBitmap(meshWidth, meshHeight, Bitmap.Config.ARGB_8888) }
    }
    // ⛔ 不要给这两张位图预填任何颜色（哪怕只是「平均色的纯色底」）：全 0 的透明位图
    //   正是「暂停且从未渲染过 ⇒ 背景黑」这条**有意设计**的实现（判据在下方渲染循环的
    //   暂停门 `if (mediaId != null && !sample.isPlaying) continue`）。任何预填都会让
    //   「暂停时打开播放页」显示成一片纯色而非黑 —— 2026-10-25 用户实测报障，已撤回。
    val meshImages = remember(meshBitmaps) { meshBitmaps.map(Bitmap::asImageBitmap) }
    var meshImage by remember(meshImages) { mutableStateOf(meshImages.first()) }
    val currentColors = remember(meshWidth, meshHeight) {
        MutableList(9) { index ->
            ArtworkDynamicPalette.Fallback.cells.getOrElse(index) { ArtworkDynamicPalette.Fallback.average }
        }
    }
    val currentAverage = remember(meshWidth, meshHeight) { arrayOf(ArtworkDynamicPalette.Fallback.average) }
    // 换色过渡的起点快照（跨 `LaunchedEffect` 重启存活，见 `PaletteFadeSeed` 的说明）。
    val paletteFade = remember(meshWidth, meshHeight) { PaletteFadeSeed() }
    val phase = remember(meshWidth, meshHeight) { floatArrayOf(0f) }
    // Live animation state used by both the CPU fallback and the GPU shader.
    // Declared as Compose state so the Canvas can read the latest values on each frame.
    val energy = remember(meshWidth, meshHeight) { mutableFloatStateOf(.18f) }
    val beatPulse = remember(meshWidth, meshHeight) { mutableFloatStateOf(0f) }
    val retained = remember(
        artworkUrl, mixOutgoingArtworkUrl, mixIncomingArtworkUrl,
        meshWidth, meshHeight, MeloXSettingsRuntime.flowingLightSaturation,
        MeloXSettingsRuntime.flowingLightBrightness, MeloXSettingsRuntime.reduceMotion,
    ) {
        MeloXFlowingLightVisualStore.take(
            artworkUrl = artworkUrl,
            mixOutgoingArtworkUrl = mixOutgoingArtworkUrl,
            mixIncomingArtworkUrl = mixIncomingArtworkUrl,
            meshWidth = meshWidth,
            meshHeight = meshHeight,
            saturation = MeloXSettingsRuntime.flowingLightSaturation.coerceIn(0f, 2f),
            brightness = MeloXSettingsRuntime.flowingLightBrightness.coerceIn(.4f, 1.6f),
            reduceMotion = MeloXSettingsRuntime.reduceMotion,
        )
    }
    // ★ 2026-11-29：「本轮（这首歌）是否已经画过至少一帧真实网格」。
    //   与循环内局部 `hasRendered` 的区别：**这个能跨 `LaunchedEffect` 重启存活**
    //   （循环 key 含 `artworkUrl`，换歌就重启）。画布的「跳过重绘」必须以它为门槛，
    //   否则换歌那一下会把背景留在空纹理上（纯黑）。见 Canvas 处注释。
    //   ⚠ key 用 `artworkUrl` ⇒ 换歌立刻回到 false，等新歌真的出过一帧再允许跳过。
    var hasRenderedOnce by remember(artworkUrl) { mutableStateOf(false) }
    // Paint the retained frame before the first animation frame so reopening the
    // player never shows the fallback/blank mesh again.
    // ⚠ key 必须含 `artworkUrl`：`retained` 是 Store 的**快照对象**，同参数下可能复用同一实例，
    //   只靠它做 key 时换歌有漏重置的窗口 ⇒ latch 卡死，新歌的残留快照永远贴不上去。
    var hasRetainedPixels by remember(retained, meshBitmaps, artworkUrl) { mutableStateOf(false) }
    LaunchedEffect(retained, meshBitmaps, meshImages, artworkUrl) {
        if (hasRetainedPixels) return@LaunchedEffect
        val snapshot = retained ?: return@LaunchedEffect
        // ★★ 2026-12-10 冷启动暂停态「背景蓝紫锁死」根因修复：
        //   prewarm 在 `sources.isEmpty()`(url=null) 或取色失败时都会得到 `Fallback`
        //   调色板，并照样 `fillFlowingMeshPixels` 生成一份**蓝紫像素** `publish` 进 store。
        //   本 backdrop 组合时 `store.take()` 命中它 ⇒ 下面会 `setPixels` 上屏，并
        //   `hasRetainedPixels = true` **永久锁存**。之后取色恢复真色，但这片像素已被
        //   Fallback 蓝紫占了先手 ⇒ 背景停在蓝紫（用户：「什么歌都蓝」）。
        //   首版修复用 `&& !artworkUrl.isNullOrBlank()` 有漏洞：竖屏直接进时 `artworkUrl`
        //   常还是 null ⇒ 条件不成立 ⇒ 照样 latch；等 url 到了 effect 虽重启，但
        //   `hasRetainedPixels` 已 true ⇒ 上面 line 510 直接 return，蓝像素锁死。
        //   横竖屏切换会**重建 composition** ⇒ `hasRetainedPixels` 复位 ⇒ 那时 url 已就绪
        //   ⇒ 才好——正是用户「要横竖屏切换才👌」的现象。
        //   ⇒ 修法：**Fallback 调色板快照一律不 latch/不上屏**（它就是"取色失败占位"，
        //     绝不该抢先把蓝紫像素钉上屏；真无封面时 drawBehind 有黑兜底，不需要蓝紫）。
        //     跳过 latch 后取色恢复真色 ⇒ 渲染循环的网格动画正常接管重画 ⇒ 背景正确。
        //     identity 比较（`===`）安全：`combinedWith` 全失败 / prewarm 空 sources 都返回
        //     Fallback 单例，任一真成功才返回独立实例。
        if (snapshot.palette === ArtworkDynamicPalette.Fallback) {
            return@LaunchedEffect
        }
        // Restore the simulation state even for the GPU path. GPU snapshots
        // intentionally omit CPU pixels; returning before this metadata restore
        // made the first reopened frame fall back to the blue placeholder until
        // the live loop published another state.
        targetPalette = snapshot.palette
        currentColors.indices.forEach { index ->
            currentColors[index] = snapshot.colors.getOrElse(index) { snapshot.palette.average }
        }
        currentAverage[0] = snapshot.average
        phase[0] = snapshot.phase
        val pixels = snapshot.pixels
        if (pixels != null) {
            withContext(Dispatchers.Default) {
                val bitmap = meshBitmaps[0]
                if (!bitmap.isRecycled && pixels.size == meshWidth * meshHeight) {
                    bitmap.setPixels(pixels, 0, meshWidth, 0, 0, meshWidth, meshHeight)
                }
            }
            meshImage = meshImages[0]
        }
        hasRetainedPixels = true
        hasRenderedOnce = pixels != null || gpuShader != null
    }

    // Deliberately no recycle() on dispose. The render coroutine runs on a
    // background dispatcher and can still be inside setPixels() when this
    // composable leaves or the mesh size changes; recycling here raced with
    // that write and crashed with "Can't call setPixels() on a recycled
    // bitmap". The two bitmaps are tiny (<= 48x110), so the GC reclaims them.

    LaunchedEffect(context, artworkUrl, mixOutgoingArtworkUrl, mixIncomingArtworkUrl) {
        // Only cover identities key extraction: AutoMix progress updates must not
        // decode artwork on every frame. Keep both decks stable until handoff.
        val sources = listOf(mixOutgoingArtworkUrl ?: artworkUrl, mixIncomingArtworkUrl)
            .filterNotNull().filter(String::isNotBlank).distinct()
        if (sources.isEmpty()) {
            targetPalette = ArtworkDynamicPalette.Fallback
            return@LaunchedEffect
        }
        // ★★ 2026-12-10 冷启动暂停态「背景灰蓝」修复：有界退避重试。
        //   `paletteFor` 内部只重试一次（1s，见该处注释）。冷启动 → 直接点迷你栏 →
        //   暂停态这条路径上，封面 `AsyncImage` 还没加载、Coil 可能仍未就绪 ⇒
        //   `paletteFor` 的两次尝试都撞在同一未就绪窗口上 ⇒ 返回 Fallback 灰蓝。
        //   而本 effect 的 key 是 `artworkUrl`，取色失败后 url 不变 ⇒ **不会重启**，
        //   `targetPalette` 就永久停在 Fallback，直到用户切歌 —— 这正是用户看到的
        //   「背景灰蓝、其他场景正常」（其他场景要么 Coil 已就绪、要么播放中封面
        //   AsyncImage 已把图喂进缓存，第一次就命中）。
        //   ⇒ 外层再加**有界退避重试**：结果仍是 Fallback 就等下一次再取，覆盖
        //     「Coil 就绪 + 磁盘缓存落盘 + 网络」的慢窗口；一旦取到真色立刻返回。
        //   ⚠ 有界：真 404 / 永久坏 URL 重试额度用完即止（共 5 次 / ~6s），不死循环。
        //     换歌时 key 变化会取消本协程 ⇒ 不跨歌泄漏。identity 比较（`!==`）安全：
        //     `combinedWith` 在任一源成功时返回真调色板、全失败时返回 Fallback 单例。
        val retryDelaysMs = longArrayOf(400L, 800L, 1600L, 3200L)
        val instTag = Integer.toHexString(System.identityHashCode(this).let { it } ?: 0) +
            "@${artworkUrl?.takeLast(10)}"
        var combined: ArtworkDynamicPalette? = null
        for (attempt in 0..retryDelaysMs.size) {
            if (attempt > 0) delay(retryDelaysMs[attempt - 1])
            val palettes = coroutineScope {
                sources.map { source -> async { ArtworkDynamicPaletteProvider.paletteFor(context, source) } }.awaitAll()
            }
            combined = palettes.reduceOrNull { outgoing, incoming -> outgoing.combinedWith(incoming) }
            if (combined != null && combined !== ArtworkDynamicPalette.Fallback) break
        }
        val resolved = combined ?: ArtworkDynamicPalette.Fallback
        targetPalette = resolved
        // ★★ 2026-12-10 冷启动竖屏「背景蓝紫锁死」治本修复：
        //   取色从 null-url 的 Fallback（蓝紫 cells）恢复到真色后，绘制层用的 `currentColors`
        //   初值仍是 Fallback 蓝（line 471），而它的 lerp 在暂停态被渲染循环 gate/冻结挡住
        //   没上屏 ⇒ 循环 avg 已是真色、屏幕却停在蓝紫（横竖屏切换重建才好的根因）。
        //   ⇒ 这里在取色协程里直接把绘制色 snap 到真色（含 cells + average），并同步
        //   paletteFade 起点，使后续渲染循环重启时 paletteChanged=false、保持真色不再回落。
        //   snap 只发生在「之前是 Fallback、现在取到真色」这一次，不影响正常换歌的平滑过渡。
        if (resolved !== ArtworkDynamicPalette.Fallback &&
            currentColors[0] == ArtworkDynamicPalette.Fallback.cells.getOrElse(0) { ArtworkDynamicPalette.Fallback.average }
        ) {
            currentColors.indices.forEach { i ->
                currentColors[i] = resolved.cells.getOrElse(i) { resolved.average }
            }
            currentAverage[0] = resolved.average
            paletteFade.colors.indices.forEach { i ->
                paletteFade.colors[i] = currentColors[i]
            }
            paletteFade.average = resolved.average
        }
    }

    // ===== TEMP DIAG 2026-11-29（第四棒）：背景偏暗归因，用完删 =====
    LaunchedEffect(targetPalette, artworkUrl) {
    }

    // ★ 2026-11-30：key 里补 `backdropAnimated`（静态化后必须重启循环）与
    //   亮度/饱和度（静态模式下没有逐帧循环，用户拖滑杆时要能立刻重画一帧）。
    LaunchedEffect(
        isPlaying, artworkUrl, mediaId, renderingQuality, backgroundFrameRate, meshBitmaps,
        targetPalette, appInForeground, backdropAnimated,
        MeloXSettingsRuntime.flowingLightBrightness, MeloXSettingsRuntime.flowingLightSaturation,
        MeloXSettingsRuntime.reduceMotion,
    ) {
        val requestedFrameDelayMs = (1_000L / backgroundFrameRate.toLong()).coerceAtLeast(1L)
        val frameDelayMs = when (renderingQuality) {
            MeloXLyricsRenderingQuality.Low -> requestedFrameDelayMs.coerceAtLeast(50L)
            MeloXLyricsRenderingQuality.Balanced -> requestedFrameDelayMs.coerceAtLeast(33L)
            MeloXLyricsRenderingQuality.High -> requestedFrameDelayMs.coerceAtLeast(16L)
        }
        var writeIndex = 1
        var gpuPublishTick = 0
        val pixels = IntArray(meshWidth * meshHeight)
        val centersX = FloatArray(currentColors.size)
        val centersY = FloatArray(currentColors.size)
        if (MeloXSettingsRuntime.reduceMotion) {
            currentColors.indices.forEach { index ->
                currentColors[index] = targetPalette.cells.getOrElse(index) { targetPalette.average }
            }
            currentAverage[0] = targetPalette.average
            withContext(Dispatchers.Default) {
                fillFlowingMeshPixels(
                    pixels = pixels,
                    meshWidth = meshWidth,
                    meshHeight = meshHeight,
                    colors = currentColors,
                    average = currentAverage[0],
                    phase = phase[0],
                    energy = energy.value,
                    beatPulse = beatPulse.value,
                    reactive = false,
                    saturation = latestBaseSaturation.value,
                    brightness = MeloXSettingsRuntime.flowingLightBrightness.coerceIn(.4f, 1.6f),
                    centersX = centersX,
                    centersY = centersY,
                )
                val bitmap = meshBitmaps[writeIndex]
                if (!bitmap.isRecycled) {
                    bitmap.setPixels(pixels, 0, meshWidth, 0, 0, meshWidth, meshHeight)
                }
            }
            meshImage = meshImages[writeIndex]
            MeloXFlowingLightVisualStore.publish(
                artworkUrl = artworkUrl,
                mixOutgoingArtworkUrl = mixOutgoingArtworkUrl,
                mixIncomingArtworkUrl = mixIncomingArtworkUrl,
                meshWidth = meshWidth,
                meshHeight = meshHeight,
                // The bitmap uses the paused target, while the retained-frame
                // key stays on the user's persistent preference. The key must
                // still match `take()` after process-local pause/reopen; using a
                // hard-coded value here made every reduced-motion frame
                // unreachable when the setting was off.
                saturation = userSaturation,
                brightness = MeloXSettingsRuntime.flowingLightBrightness.coerceIn(.4f, 1.6f),
                reduceMotion = MeloXSettingsRuntime.reduceMotion,
                palette = targetPalette,
                colors = currentColors,
                average = currentAverage[0],
                phase = phase[0],
                energy = energy.value,
                beatPulse = beatPulse.value,
                pixels = pixels,
            )
            awaitCancellation()
        }
        var lastRenderNanos = 0L
        var justUnfroze = false
        // ===== TEMP DIAG 2026-11-29（第四棒）：循环被判据挡在哪一步，用完删 =====
        var dIter = 0
        var dForeground = 0
        var dFrozen = 0
        var dGate = 0
        var dDraw = 0
        var dLastLog = 0L
        // ★★ 2026-11-10 11:57 回归修复（用户报「播放中进播放页整片黑」）：
        //   `hasRendered` = 是否已经出过至少一帧**真实网格**。
        //
        //   冻结的前提是「屏幕上已经有上一帧可以留着」。而冷启动 / 首次组合时
        //   `meshImage` 指向的是 `remember { Bitmap.createBitmap(...) }` 刚造出来、
        //   从没 setPixels 过的 ARGB_8888 —— 全 0 ⇒ 画出来是**透明黑**。
        //   播放页的实际时序是「开始 morph → anySurfaceMotion=true → 背景首次组合」，
        //   于是冻结分支一帧都不放行 ⇒ 整个 morph 期间展示空位图 ⇒ 进播放页整片黑。
        //
        //   ⚠ 这个门槛 **10710b88 就修过一次**（同一 bug：`frozen` 冻在从未绘制的位图上），
        //     当时注释写明「必须保留」。我 11-10 重写冻结分支（anySurfaceMotion/scrollActive）
        //     时把它丢了 ⇒ 复现。⛔ 别再删。
        var hasRendered = false
        // 冻结起点（兜底计）：`anySurfaceMotion` 万一卡在 true，不能把背景永久冻住。
        var frozenStartNanos = 0L
        // ★ 2026-11-29（B）：换色的**起点快照**。`targetPalette` 是本循环的 key ⇒ 目标一变就重启，
        //   所以「本次循环的起点」就是上一轮留在屏幕上的颜色 —— 打断过的过渡也能接着走，不会跳回旧色。
        paletteFade.colors.indices.forEach { index -> paletteFade.colors[index] = currentColors[index] }
        paletteFade.average = currentAverage[0]
        // ★ 2026-11-30：颜色**真的变了**才需要 600ms 过渡。
        //   否则每次循环重启（打开播放页 / 重进歌词页）都要白画 36 帧全屏 ——
        //   静态模式下这笔尤其致命：正好撞在卡片展开的 morph 上（`paletteFading`
        //   会让冻结分支放行，见下方 `paletteFading`）。颜色没变就直接标成「已走完」。
        val paletteChanged = run {
            var delta = 0f
            for (index in 0 until 9) {
                val from = paletteFade.colors.getOrElse(index) { paletteFade.average }
                val to = targetPalette.cells.getOrElse(index) { targetPalette.average }
                delta = maxOf(
                    delta,
                    kotlin.math.abs(from.red - to.red),
                    kotlin.math.abs(from.green - to.green),
                    kotlin.math.abs(from.blue - to.blue),
                )
            }
            delta > .02f
        }
        var paletteFadeStartNanos = 0L
        while (true) {
            // ★★ 2026-11-30（方案 A+D，K20 Pro 实测驱动）：
            //   静态模式下**不再申请帧** —— 首帧画出真实流光、换色的 600ms 过渡走完之后，
            //   循环挂到 `delay(250)` 上（它不会请求 vsync）。让这张全屏层彻底停下来是
            //   K20 上唯一有效的解：四种「画得更便宜」的尝试全部无效（见 `ANALYSIS-k20-perf.md`），
            //   而「不画」直接把 `gpu 18.3ms / record 9.6ms` 那笔账归零。
            //   屏幕上留下的是 `graphicsLayer` 里最后一帧纹理，合成器逐帧复用，不再求值。
            if (!backdropAnimated) {
                val fadingNow = paletteFadeStartNanos != 0L &&
                    System.nanoTime() - paletteFadeStartNanos < PaletteFadeNanos
                if (hasRendered && (!fadingNow || !MeloXAppVisibility.isForeground)) {
                    delay(250L)
                    continue
                }
            }
            val frameNanos = withFrameNanos { it }
            // 换色过渡窗口：采样线程（`MeloXBackdropMotion`）据此过滤过渡期的慢帧，
            // 免得把「换歌 600ms 过渡」误判成「这台机器撑不住」。
            MeloXBackdropMotion.paletteFading = paletteFadeStartNanos != 0L &&
                frameNanos - paletteFadeStartNanos < PaletteFadeNanos
            // ===== TEMP DIAG 2026-11-29（第四棒）：1Hz 心跳，用完删 =====
            dIter++
            if (frameNanos - dLastLog > 1_000_000_000L) {
                dLastLog = frameNanos
            }
            if (!MeloXAppVisibility.isForeground) { dForeground++; continue }
            // ★★ 2026-11-10 用户定案：动画期间背景**完全静止**（不是降频）。
            //   卡片展开 / 迷你栏开合 / 页切 / 转屏期间，位图一帧都不写 ——
            //   把整条渲染预算让给 morph（此前降频到 12fps 仍每 84ms 重写一次，
            //   动画结束瞬间弹回全速正是「790ms 掉帧窗口」的来源）。
            //   ⚠ 关键：冻结期间**同步 lastRenderNanos** ⇒ 动画结束恢复的第一帧
            //     elapsedMs 只算单帧间隔 ⇒ phase / 调色板 / energy 全部从
            //     **冻结前那一帧**继续 ⇒ 无缝续播，无跳变。
            // ★★ 2026-11-10（方案 B）：**列表滚动期间同样冻结**（`scrollActive`）。
            //   滚动时列表在动、背景每 42ms 写一次位图 ⇒ 整页 display list 置脏，
            //   手指拖列表被锁成 24fps 节律（framesF 后半程 40~53ms 一串实证）。
            //   同一冻结分支、同一续播机制 ⇒ 滚动期间背景静止、停滚后从静止帧无缝续播。
            //
            //   ⚠⚠ 但冻结必须过 `hasRendered` 这道硬门槛：没有上一帧可留时冻的是黑屏。
            //     「取一帧 → 冻住 → morph 结束无缝续上」才是正确语义（用户原话）。
            // ★ 2026-11-29（B 的必要条件）：换色过渡期间**不冻结**。
            //   冻结上限是 700ms，比过渡窗口 600ms 还长：若照旧冻结，等放行时进度已经=1，
            //   用户只会看到「一帧跳到新色」，时间曲线等于白做。
            //   ⚠ 只加这一个例外；冻结分支本身、700ms 上限、`shellTransition` 判据全部不动。
            val paletteFading = !MeloXSettingsRuntime.reduceMotion &&
                paletteFadeStartNanos != 0L &&
                frameNanos - paletteFadeStartNanos < PaletteFadeNanos
            val morphActive = MeloXUiMotionRuntime.shellTransition ||
                MeloXUiMotionRuntime.orientationTransition || MeloXUiMotionRuntime.cardExpand
            val frozenNow = morphActive || MeloXUiMotionRuntime.scrollActive
            if (!paletteFading && frozenNow && hasRendered) {
                lastRenderNanos = frameNanos
                justUnfroze = true
                if (morphActive) {
                    if (frozenStartNanos == 0L) frozenStartNanos = frameNanos
                    // 兜底上限**只对 morph 生效**：滚动可以持续数秒，不能被上限打断；
                    // 而 morph 超过 FrozenMaxNanos（700ms，比任何转场都长）说明判据卡住了，
                    // 宁可恢复出帧退化成旧行为，也绝不把用户留在静止画面。
                    if (frameNanos - frozenStartNanos < FrozenMaxNanos) { dFrozen++; continue }
                } else {
                    dFrozen++
                    continue
                }
            }
            frozenStartNanos = 0L
            // ★ 2026-10-22 第二轮：播放页**运动期**把网格出帧降到 ≤15fps。
            //
            //   为什么这不只是"省后台线程"：这张位图是 `playerControlBackdrop` 的**宿主内容**，
            //   而底栏那块「全屏宽 × 279dp」的玻璃正是从它采样。位图每更新一次，背板的那份
            //   录制就脏一次 ⇒ 那一帧要重新录制 + 重做高斯。所以「每帧更新网格」等于
            //   「每帧让全场每块玻璃重做一次模糊」，这才是页间切换 / 转屏里那笔最贵的账。
            //
            //   ⚠ 降档幅度**必须按各自的设置值算**，不能写死毫秒数：见下面 `reliefDelayMs`。
            //   观感上不可辨还因为运动期间人眼锁的是移动中的封面 / 列表行，
            //   而网格本身是缓慢漂移的大色块（`ConstantFlowMotion`）。
            //
            //   ⚠ **不是冻结**：`phase` 仍按真实 `elapsedMs` 累加（见下面第 371 行），
            //     只是少写几次位图 ⇒ 落定后恢复 16ms 也不会跳变。上一轮试过的 `frozen`
            //     方案会跳，原因写在 SharedHost 那段「已撤回」注释里，别再混用。
            // ★ 2026-10-22 第六轮：降档从「写死 66ms」改成「按当前设置翻倍，再夹紧」。
            //
            //   写死 `coerceAtLeast(66)` 的毛病是它表达的是**绝对帧间隔**（帧率不超过 15），
            //   于是收益完全取决于用户把滑条放在哪：
            //     设置 24fps → 41→66ms，只省 38%（默认值，也就是大多数人的实际情况）
            //     设置 60fps → 17→66ms，省 75%
            //   同一个常量在两档设置下差了 2 倍收益 ⇒ 等于这条降档只对高帧率用户有意义。
            //
            //   改成先按设置翻倍、再夹进同一个观感区间：
            //     24fps(41ms) → 82ms(12fps) ｜ 60fps(17ms) → 66ms(15fps) ｜ 15fps(67ms) → 84ms(12fps)
            //   三种设置落到 12~15fps 同一条带上：观感一致、收益一致、不依赖用户选了什么。
            //
            //   ⚠ 夹紧上限是**观感门槛**而不是性能门槛：网格是缓慢漂移的大色块，12fps 与
            //     15fps 在这个位移量下不可辨（15fps 已在真机上被接受）；再往上
            //     100ms(10fps) / 125ms(8fps) 收益更大，但没有实测过，⛔ 别擅自越线。
            val reliefDelayMs = (frameDelayMs * 2).coerceIn(ReliefMinDelayMs, ReliefMaxDelayMs)
            // ★ 2026-11-29：`sample()` 提到节流之前。它只做几次算术，开销可忽略；
            //   而「暂停/未同步」这个判据要用来决定节流档位。见下方 `pausedOrUnsynced`。
            val sample = MeloXAudioReactiveRuntime.sample(mediaId)
            val pausedOrUnsynced = !sample.isPlaying
            val effectiveDelayMs = when {
                MeloXUiMotionRuntime.anySurfaceMotion || MeloXUiMotionRuntime.scrollActive -> reliefDelayMs
                // ★ 2026-10-22 第四轮：回前台**结算窗口**（见 `MeloXUiMotionRuntime`）。
                //   同一条账：位图是 `playerControlBackdrop` 的宿主内容，更新一次就让全场
                //   玻璃重新录制 + 重做高斯。回前台那 1~1.4s 实测 79fps / 掉 45 帧，
                //   这段时间先按 15fps 出网格，窗口一过自动恢复（按 `elapsedRealtime` 自过期，
                //   没有「谁负责清标志」这种慢性病）。
                //   ⚠ 与上面那条一样是**降档不是冻结**：`phase` 照真实 elapsed 累加。
                MeloXUiMotionRuntime.foregroundSettling -> reliefDelayMs
                com.lladlam.melox.playback.MeloXAudioAnalysisLoad.isBusy -> reliefDelayMs
                else -> frameDelayMs
            }
            // 帧间隔节流。⚠ 动画结束**恢复的第一帧**必须放行（`justUnfroze`）：
            //   冻结期间每帧都同步了 `lastRenderNanos`，若不放行，恢复帧会被
            //   `frameDelayMs` 的节流门槛再吞 33~41ms，背景会「停一截才动」——
            //   这正是「衔接跳变」的一种形态。放行后 `elapsedMs` 只算单帧间隔，
            //   相位从冻结前那一帧无缝续播。
            //
            // ★ 2026-11-29：暂停/未同步时**仍然要出帧**（否则背景黑/停在上首歌），
            //   但画面本来静止 ⇒ 用 `PausedFrameDelayMs` 降频，避免每帧全屏重算白耗电。
            //   只画「当前调色板」所需的几帧即可，观感等价于静止。
            // ★ 2026-11-29（B）：过渡窗口内必须按正常节流出帧。
            //   只把插值改成时间曲线还不够 —— 500ms 的暂停档下，600ms 的过渡只能出 2 帧，
            //   观感仍然是「跳一格」。过渡一结束立刻回原来的档位，不改变稳态策略。
            val frameGateMs = when {
                paletteFading -> frameDelayMs
                pausedOrUnsynced -> PausedFrameDelayMs
                else -> effectiveDelayMs
            }
            if (!justUnfroze && lastRenderNanos != 0L &&
                frameNanos - lastRenderNanos < frameGateMs * 1_000_000L
            ) { dGate++; continue }
            justUnfroze = false
            // ⚠ 上限 100f 是**相位补偿**的夹紧（长时间挂起后别一口气补太多），不是帧间隔。
            //   若哪天把 `ReliefMaxDelayMs` 调到 >100，这里必须同步，否则实际帧间隔会被它盖住
            //   （下面 `elapsedMs` 只用于推进 phase，不参与出帧判定，所以不会真的节流 —— 但
            //   调色板混合量会因此偏小）。
            val elapsedMs = if (lastRenderNanos == 0L) frameDelayMs.toFloat()
            else ((frameNanos - lastRenderNanos) / 1_000_000f).coerceIn(1f, 100f)
            lastRenderNanos = frameNanos
            // Pausing must stop the motion, but it no longer discards the frame.
            // The last computed mesh stays on the bitmap (and is retained in
            // MeloXFlowingLightVisualStore), so reopening the player while paused
            // shows the frozen backdrop instead of a blank mesh.
            //
            // Historical note: this used to `continue` for every paused frame,
            // which is why a paused player opened on an empty bitmap. That was
            // the author's original intent for "follow the music", but it also
            // forced a full palette+mesh rebuild on every reopen. Motion still
            // stops here; only the destructive part is gone.
            //
            // 🔴🔴🔴 2026-11-29（用户报「**播放中**打开播放页，背景就是黑的」）：
            //
            //   原来这里是 `if (mediaId != null && !sample.isPlaying) continue`，
            //   即「一帧都不画」。但 `sample()` 在两种情况下都会返回 `isPlaying=false`
            //   的 `Idle`（见 `MeloXAudioReactiveRuntime.sample` L45-46）：
            //     ① `expectedMediaId != mediaId` —— **播放服务还没 publish 这一轮**
            //        （打开播放页的瞬间、刚切歌的瞬间都会命中）；
            //     ② 真的暂停了。
            //   情况 ① 时用户明明在播放，却被当成暂停 ⇒ 循环一帧不画 ⇒ **背景黑**。
            //   （实测：打开播放页后顶部背景带 RGB=(1,1,1) 纯黑。）
            //
            //   ⇒ 「是否继续流动」和「是否出帧」是**两件事**，不能混用一个判据：
            //     · `pausedOrUnsynced` 只决定**相位是否推进**（画面静止，符合原设计）；
            //     · 出帧**永远允许** —— 暂停/未同步时要能把当前调色板画上去。
            //   这样：播放中打开播放页画面在第一帧就是正确的；暂停时静止但颜色正确；
            //   换歌后新色立即生效（不必再靠「放行 3 帧」那种补丁）。
            // Shape follows the music only when a real beat analysis exists.
            // Otherwise the mesh drifts at a constant speed instead of tracking
            // the synthetic playback clock, so its brightness never pulses.
            val reactive = sample.hasAnalysis
            // 「减少动态效果」时不重算调色板（上游 0.6.2 7a5a7ef）。
            val animatePalette = !MeloXSettingsRuntime.reduceMotion
            energy.value += (sample.energy - energy.value) * .18f
            beatPulse.value += (sample.beat - beatPulse.value) * .32f
            val motion = if (reactive) {
                .021f + energy.value.coerceIn(0f, 1f) * .030f + beatPulse.value * .013f
            } else {
                ConstantFlowMotion
            }
            // 用户可调的速度倍率（设置 → 播放器外观 → 流动速度）；
            // 自动混音时按 mixBoost 平滑推到 2.00x，混音结束后再缓回。
            val speed = speedFor(mixBoostAt(mixProgress()))
            // ⚠ 暂停/未同步时**不推进相位**（画面静止），但仍会出帧（见上方 `pausedOrUnsynced` 的说明）。
            if (!pausedOrUnsynced) {
                phase[0] = (phase[0] + motion * speed * elapsedMs / (1_000f / 60f)) % FlowPhasePeriod
            }
            if (animatePalette) {
                // ★★ 2026-11-29（B）：**时间驱动**的换色过渡（用户报「播放中切歌，背景换色一卡一卡」）。
                //
                //   原实现：`paletteBlend = (elapsedMs / 280f).coerceIn(.08f, .45f)`，即「每出**一帧**
                //   混合剩余色差的 8%~45%」。它的平滑度直接等于出帧频率：
                //     · 正常档 41ms → 每帧 14%，约 0.8s 走完，看着是连续的；
                //     · 暂停/未同步档 500ms → 每 0.5s 跳掉 36%，6 步走完 ≈ 3s ⇒ **肉眼就是台阶**。
                //   实测（切歌后 6s）：`draw` 只涨 14 帧 ≈ 2.3fps，正好对上「一卡一卡」。
                //
                //   现在进度只由时间决定：出帧稀疏时丢的是**中间帧**，过渡窗口仍然固定 600ms；
                //   配合上面 `paletteFading` 把窗口内的帧闸放回正常档，才真正连续。
                //   ⚠ 起点用快照（`paletteFade`），不能用「上一版 targetPalette」：打断过的过渡
                //     要从屏幕上真实的颜色接着走，否则会先跳回旧色再过渡。
                if (paletteFadeStartNanos == 0L) {
                    // 颜色没变 ⇒ 直接记成「已走完」，不占过渡窗口（见 `paletteChanged`）。
                    paletteFadeStartNanos = if (paletteChanged) {
                        frameNanos
                    } else {
                        frameNanos - PaletteFadeNanos - 1L
                    }
                }
                val fadeProgress = ((frameNanos - paletteFadeStartNanos) / PaletteFadeNanos.toFloat())
                    .coerceIn(0f, 1f)
                // smoothstep：两端速度为 0，避免起步/收尾出现肉眼可见的「一顿」。
                val paletteBlend = fadeProgress * fadeProgress * (3f - 2f * fadeProgress)
                currentColors.indices.forEach { index ->
                    currentColors[index] = lerpColor(
                        paletteFade.colors.getOrElse(index) { paletteFade.average },
                        targetPalette.cells.getOrElse(index) { targetPalette.average },
                        paletteBlend,
                    )
                }
                currentAverage[0] = lerpColor(paletteFade.average, targetPalette.average, paletteBlend)
                // ===== TEMP DIAG 2026-11-29（第四棒）：证明过渡窗口内的出帧节奏，用完删 =====
                if (fadeProgress < 1f) {
                }
            }
            val renderedBaseSaturation = latestBaseSaturation.value
            val mixBoost = mixBoostAt(mixProgress())
            val saturation = flowingLightSaturationWithBoost(renderedBaseSaturation, mixBoost)
            val brightness = MeloXSettingsRuntime.flowingLightBrightness.coerceIn(.4f, 1.6f)
            if (gpuShader == null) {
                val bitmap = meshBitmaps[writeIndex]
                withContext(Dispatchers.Default) {
                    fillFlowingMeshPixels(
                        pixels = pixels,
                        meshWidth = meshWidth,
                        meshHeight = meshHeight,
                        colors = currentColors,
                        average = currentAverage[0],
                        phase = phase[0],
                        energy = energy.value,
                        beatPulse = beatPulse.value,
                        reactive = reactive,
                        saturation = saturation,
                        brightness = brightness,
                        centersX = centersX,
                        centersY = centersY,
                    )
                    if (!bitmap.isRecycled) {
                        bitmap.setPixels(pixels, 0, meshWidth, 0, 0, meshWidth, meshHeight)
                    }
                }
                // Retain the exact frame just computed. Reopening the player paints
                // this before the animation loop resumes, so the shell transition is
                // not competing with palette extraction + first-frame generation.
                MeloXFlowingLightVisualStore.publish(
                    artworkUrl = artworkUrl,
                    mixOutgoingArtworkUrl = mixOutgoingArtworkUrl,
                    mixIncomingArtworkUrl = mixIncomingArtworkUrl,
                    meshWidth = meshWidth,
                    meshHeight = meshHeight,
                    // Key/retention uses the user's persistent value so the
                    // pause animation and a transient mix boost never invalidate
                    // the cached frame.
                    saturation = userSaturation,
                    brightness = brightness,
                    reduceMotion = MeloXSettingsRuntime.reduceMotion,
                    palette = targetPalette,
                    colors = currentColors,
                    average = currentAverage[0],
                    phase = phase[0],
                    energy = energy.value,
                    beatPulse = beatPulse.value,
                    pixels = pixels,
                )
            } else if (++gpuPublishTick >= 20) {
                // GPU mode still retains the animation state (phase/colors) so a
                // reopen resumes mid-flow; pixels are unnecessary because the
                // shader regenerates them from those uniforms.
                gpuPublishTick = 0
                MeloXFlowingLightVisualStore.publish(
                    artworkUrl = artworkUrl,
                    mixOutgoingArtworkUrl = mixOutgoingArtworkUrl,
                    mixIncomingArtworkUrl = mixIncomingArtworkUrl,
                    meshWidth = meshWidth,
                    meshHeight = meshHeight,
                    saturation = userSaturation,
                    brightness = brightness,
                    reduceMotion = MeloXSettingsRuntime.reduceMotion,
                    palette = targetPalette,
                    colors = currentColors,
                    average = currentAverage[0],
                    phase = phase[0],
                    energy = energy.value,
                    beatPulse = beatPulse.value,
                    pixels = null,
                )
            }
            // The image swap doubles as the draw-invalidation signal for the GPU
            // path; assigning it is cheap compared with the pixel upload.
            meshImage = meshImages[writeIndex]
            dDraw++
            // ★ 见循环开头：只有出过真实网格之后，「冻结」才等于「留住上一帧」而不是黑屏。
            hasRendered = true
            // 同步告诉画布：这轮已经有可复用的真实纹理，morph 期间才允许跳过重绘。
            if (!hasRenderedOnce) hasRenderedOnce = true
            writeIndex = 1 - writeIndex
        }
    }

    // ★★ 2026-11-10 13:1x（用户报「歌单页滚起来还是不丝滑」，实测 GPU p50=4ms / p90=6ms、
    //   Slow issue draw 43 次、16.8% 帧掉到 16.7ms）：
    //   本 Canvas 每次重绘都要把 48×110 的网格位图**用 High 质量上采样铺满全屏**
    //   （1440×3168，约 30 倍放大）。它和列表是同一个 Box 的兄弟节点 ⇒ 列表滚动
    //   使父层 display list 重录时，这条全屏上采样也被**重新执行**，白付一次
    //   GPU 采样。这就是「每帧 4ms GPU、偶尔丢 vsync」的来源。
    //   解法：给它一个**独立图层**（graphicsLayer 创建自己的 RenderNode）⇒ 内容只在
    //   位图真的换帧时重录，滚动时只是把已有纹理合成上去，不再逐帧重采样。
    //   （2026-11-18 合并上游 0.7.5：GPU AGSL shader 路径也在同一独立图层内绘制。）
    // ===== TEMP DIAG 2026-11-29（第四棒）：画布内容 + 「跳过重绘」分支是否真被执行，用完删 =====
    // 🔬 2026-12-04 背景层对齐 meilox `MeshGradientRenderer.draw` 的
    //   `recordedRevision != revision` 门控：内容签名不变就不重录 display list，
    //   只 drawLayer 复用上一帧纹理。op 级实测（同机 K20 / 8 窗） Texture 上传耗时
    //   2007→1059ms（减半）、p90 35→30.8ms、掉帧 11.2%→7.4%，故默认开。
    val meshLayer = rememberGraphicsLayer()
    meshLayer.compositingStrategy =
        androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
    val meshRecordCache = remember { MeshRecordCache() }
    val bgDensity = LocalDensity.current
    val bgLayoutDirection = LocalLayoutDirection.current
    Canvas(modifier = modifier.fillMaxSize().graphicsLayer()) {
        // A Canvas invalidation replaces the display list. Even when simulation is paused,
        // replay the mesh and its contrast gradient instead of replacing both with a flat fill.
        if (!hasRenderedOnce) drawRect(color = targetPalette.average)
        val shader = gpuShader
        val brush = gpuBrush
        if (shader == null || brush == null || MeloXSettingsRuntime.reduceMotion) {
            drawImage(
                image = meshImage,
                dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
                // ★★ 2026-11-10 14:5x：`High`（双三次）→ `Medium`（双线性）。
                //   源图只有 48×110、铺满 1440×3168（约 30 倍放大），且内容是柔和的大色块，
                //   两种滤波在这种放大倍率下肉眼无差；但双三次的采样成本明显更高，
                //   而这块是全屏填充（每帧 GPU 预算 8.3ms 里 GS 的一半）。
                //   ⚠ 回退：把这里改回 FilterQuality.High 即可（或 _revert_perf.ps1）。
                filterQuality = FilterQuality.Medium,
            )
        } else {
            // GPU path: the same math as fillFlowingMeshPixels, evaluated per-pixel
            // by an AGSL shader. No CPU pixel loop, no Bitmap.setPixels upload,
            // no double-buffer swap on the UI thread.
            //
            shader.update(
                canvasWidth = size.width,
                canvasHeight = size.height,
                colors = currentColors,
                average = currentAverage[0],
                phase = phase[0],
                energy = energy.value,
                beatPulse = beatPulse.value,
                saturation = saturationFor(mixBoostAt(mixProgress())),
                brightness = MeloXSettingsRuntime.flowingLightBrightness.coerceIn(.4f, 1.6f),
                meshWidth = meshWidth,
                meshHeight = meshHeight,
            )
            // 🔬 2026-12-04 背景层对齐 meilox `MeshGradientRenderer.draw` 的
            //   `recordedRevision != revision` 门控：内容签名不变就不重录 display list，
            //   只 drawLayer 复用上一帧纹理。op 级实测（同机 K20 / 8 窗） Texture 上传耗时
            //   2007→1059ms（减半）、p90 35→30.8ms、掉帧 11.2%→7.4%，故默认开。
            // meilox 口径：内容签名变才重录 display list，其余帧 drawLayer 复用纹理。
            val signature = meshRecordCache.signature(
                w = size.width, h = size.height,
                phase = phase[0], energy = energy.value, beat = beatPulse.value,
                colors = currentColors, average = currentAverage[0],
                saturation = saturationFor(mixBoostAt(mixProgress())),
                brightness = MeloXSettingsRuntime.flowingLightBrightness.coerceIn(.4f, 1.6f),
                shaderIdentity = System.identityHashCode(shader),
            )
            if (signature != meshRecordCache.lastSignature) {
                meshLayer.record(
                    density = bgDensity,
                    layoutDirection = bgLayoutDirection,
                    size = IntSize(
                        size.width.toInt().coerceAtLeast(1),
                        size.height.toInt().coerceAtLeast(1),
                    ),
                ) { drawRect(brush = brush) }
                meshRecordCache.lastSignature = signature
            }
            drawLayer(meshLayer)
        }

        // MeloX keeps the lower control region darker for white text/controls.
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.Black.copy(alpha = 0.04f),
                    0.52f to Color.Black.copy(alpha = 0.10f),
                    1f to Color.Black.copy(alpha = 0.48f),
                ),
            ),
        )
    }
}

/** 换色过渡时长（时间驱动，见渲染循环里的 `paletteFadeStartNanos`）。 */
private const val PaletteFadeNanos = 600_000_000L

/**
 * 换色过渡的**起点快照**（2026-11-29 B）。
 *
 * 为什么需要它：过渡进度改成按时间算之后，必须有一个「从哪一版颜色开始」的基准。
 * 这个基准不能取 `targetPalette` 的上一版 —— 它只在 `LaunchedEffect` 重启时才变，
 * 而重启那一刻屏幕上显示的其实是**半途**的颜色（上一次过渡被打断）。
 * 取「当前显示值」（`currentColors / currentAverage`）才是视觉连续的。
 *
 * 这类值必须 `remember` 在循环外：`targetPalette` 是渲染循环的 key，换歌就重启。
 */
private class PaletteFadeSeed {
    val colors: MutableList<Color> = MutableList(9) { ArtworkDynamicPalette.Fallback.average }
    var average: Color = ArtworkDynamicPalette.Fallback.average
}

private fun lerpColor(from: Color, to: Color, amount: Float): Color = Color(
    red = from.red + (to.red - from.red) * amount,
    green = from.green + (to.green - from.green) * amount,
    blue = from.blue + (to.blue - from.blue) * amount,
    alpha = 1f,
)

/** Constant angular speed (radians per 60 Hz frame) when no beat analysis exists. */
private const val ConstantFlowMotion = .032f

/**
 * 2026-11-30（K20 Pro 实测）：流光背景的 **AGSL 求值分辨率降采样倍率**。
 *
 * 背景本身是柔和的大色块，用 1/3 分辨率求值再双线性放大，肉眼几乎无差；
 * 但 shader 成本按面积平方下降（1/3 → 约 1/9）。K20 Pro（骁龙 855）实测：
 * 全分辨率 `gpu` 18.3ms/帧（100% jank），是本机三页卡顿的主因。
 *
 * 传 1f 可退回「全分辨率」旧行为，便于对比。
 */
private const val BackdropDownsample = 3f


/**
 * morph 冻结的硬上限（纳秒）。比任何转场（350~480ms）都长，正常使用永不触发；
 * 只用于「`anySurfaceMotion` 万一卡在 true」时不让背景永久静止。
 *
 * ⚠ **只作用于 morph，不作用于滚动**：滚动可以持续数秒，不能被上限打断。
 */
private const val FrozenMaxNanos = 700_000_000L

/**
 * 暂停 / 未同步（`sample().isPlaying == false`）时的出帧间隔。
 *
 * 暂停时画面本来静止，但**仍必须出帧**：否则「播放中打开播放页」会在
 * `MeloXAudioReactiveRuntime` 还没 publish 到当轮时被判成暂停 ⇒ 一帧不画 ⇒ **背景黑**；
 * 暂停换歌时也会停在上首歌的颜色上。
 * 500ms（2fps）足够把「当前调色板」画上去，又不会持续烧 GPU。
 */
private const val PausedFrameDelayMs = 500L

/**
 * 全屏背景高斯模糊的降采样倍率（LOD）。
 *
 * 背景模糊的离屏表面原来等于整块屏幕（本机 1440×3168 ≈ 4.56M px），半径 38dp @640dpi
 * 对应 sigma=152px —— 这是播放页 / 歌词页 RenderThread Drawing 段最贵的一笔。
 *
 * 高斯的**尺度等变**允许「降采样 → 小半径模糊 → 放大」：`blur_r(I)` 与
 * `upsample_s(blur_{r/s}(downsample_s(I)))` 在 s ≪ r 时肉眼不可分辨。背景本就糊成色块，
 * 细节不存在 ⇒ LOD=4 时像素量降到 1/16、半径降到 1/4，采样量按面积×半径算降约两个数量级。
 *
 * ⚠ 视觉安全边界：LOD 只有在 `r/s` 仍远大于 1 时成立。最薄的用例是歌词页背景的
 *   17.9dp@High（≈72px sigma，LOD=4 ⇒ 18px）—— 仍远大于 1，安全。
 * ⚠ 想加大到 8 之前先拿诊断包 A/B：`8 → 8px sigma` 已接近可见的方块化。
 */
private const val BackdropBlurLod = 4

/**
 * 实际生效的 LOD 倍率：API < 31 时 `Modifier.blur` 是空操作，降采样只会变成马赛克，
 * 因此直接退化成 1（保持原路径）。
 */
private val backdropBlurLod: Int
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BackdropBlurLod else 1

/**
 * 让**内部带 `Modifier.blur` 的子树**只在 1/[backdropBlurLod] 的尺寸上测量 / 光栅化，
 * 再用一个纯缩放层放大回原来的布局尺寸。
 *
 * 为什么不是 `graphicsLayer { scaleX = 4f }`：那是绘制期矩阵，节点仍按原尺寸光栅化，
 * 模糊照样跑在全屏像素上，一分不省。真正省钱的只有「**测量**出来就是小尺寸」。
 *
 * 为什么不是 `BoxWithConstraints`：子组合要等布局阶段才发生，背景会晚一帧出现
 * （打开播放页时闪一下空底）。测量期修饰符是同步组合的，没有这个代价。
 *
 * ⚠ 本修饰符必须挂在**模糊的外面**（`Modifier.fillMaxSize().backdropBlurLod(){ 内容 .blur(r) }`），
 *   写反了模糊就还在全尺寸上做。
 * ⚠ 需求无界约束（如放进可滚动容器）时直接退化成普通测量，避免除零 / 异常。
 */
private fun Modifier.backdropBlurLod(): Modifier {
    val lod = backdropBlurLod
    if (lod <= 1) return this
    return layout { measurable, constraints ->
        if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        } else {
            val width = (constraints.maxWidth / lod).coerceAtLeast(1)
            val height = (constraints.maxHeight / lod).coerceAtLeast(1)
            val placeable = measurable.measure(Constraints.fixed(width, height))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.placeWithLayer(0, 0) {
                    scaleX = lod.toFloat()
                    scaleY = lod.toFloat()
                    // 从左上角放大，才能正好铺回原来的矩形。
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            }
        }
    }
}

/**
 * 运动期放宽后的帧间隔**下限**（66ms ≈ 15fps）。
 *
 * 只有在用户把设置调高时才会碰到它：60fps 的 `frameDelayMs * 2` 只有 33ms，被抬到这里。
 * 换句话说它是「高帧率设置的收益上限点」，对默认 24fps 不起作用。
 */
private const val ReliefMinDelayMs = 66L

/**
 * 运动期放宽后的帧间隔**上限**（84ms ≈ 12fps）。
 *
 * ⚠ 这是**观感门槛**，不是性能门槛。网格是缓慢漂移的大色块，12fps 与 15fps 在这个位移量下
 * 不可辨（15fps 已获真机接受）；100ms(10fps) / 125ms(8fps) 收益更大但从未实测，
 * 改这里之前先拿诊断包 A/B 一次，别凭感觉往上推。
 */
private const val ReliefMaxDelayMs = 84L

/**
 * Phase wrap point. Every time-varying term below multiplies the phase by a
 * multiple of a quarter turn, so wrapping at four full turns (8π) is exact and
 * the warp stays continuous instead of jumping when the phase rolls over.
 */
private const val FlowPhasePeriod = 25.132742f

/**
 * Base amplitude of the domain warp, in normalised screen units. The warp
 * displaces the sampling coordinate so the whole colour field advects, which
 * is what the previous symmetric radial fields could not do.
 */
private const val FlowWarpStrength = .15f

/**
 * Per-source travel frequencies. All are multiples of a quarter turn so the
 * 8π phase wrap in [fillFlowingMeshPixels] stays continuous. Different values
 * keep the nine colours from sweeping the field in lockstep.
 */
private val RoamFrequencyX = floatArrayOf(.50f, .25f, .75f, .50f, .25f, .75f, .50f, .25f, .75f)
private val RoamFrequencyY = floatArrayOf(.25f, .75f, .50f, .75f, .50f, .25f, .50f, .25f, .75f)

internal fun fillFlowingMeshPixels(
    pixels: IntArray,
    meshWidth: Int,
    meshHeight: Int,
    colors: List<Color>,
    average: Color,
    phase: Float,
    energy: Float,
    beatPulse: Float,
    reactive: Boolean,
    saturation: Float,
    brightness: Float,
    centersX: FloatArray,
    centersY: FloatArray,
) {
    // Only a real beat analysis is allowed to shape the flow. With no analysis
    // the warp and the source orbit keep a fixed size while `phase` advances at
    // a constant speed, so the structure stays steady. Brightness is never
    // modulated here: only the field moves.
    val drive = if (reactive) 1f else 0f
    val energyDrive = energy.coerceIn(0f, 1f) * drive
    val beatDrive = beatPulse * drive
    // Kernels are sharper than before so the nine artwork colours actually read
    // as regions; a near-uniform field would swallow any warp.
    val radiusNormalized = (0.45f + energyDrive * .07f + beatDrive * .03f).coerceAtLeast(.01f)
    // Each colour source roams across the whole background on its own slow path
    // instead of orbiting its artwork cell, so the palette keeps visiting new
    // places. Frequencies are quarter-turn multiples so the 8π phase wrap stays
    // seamless (see FlowPhasePeriod).
    for (index in colors.indices) {
        val freqX = RoamFrequencyX[index]
        val freqY = RoamFrequencyY[index]
        centersX[index] = .5f + .3f * sin(phase * freqX + index * 1.7f)
        centersY[index] = .5f + .3f * cos(phase * freqY + index * .9f)
    }
    val maxDimension = maxOf(meshWidth, meshHeight).toFloat()
    val widthScale = meshWidth / maxDimension
    val heightScale = meshHeight / maxDimension
    val baseWeight = .16f
    val warp = FlowWarpStrength + energyDrive * .05f + beatDrive * .02f
    val t = phase
    var pixelIndex = 0
    for (yIndex in 0 until meshHeight) {
        val v = yIndex.toFloat() / (meshHeight - 1).coerceAtLeast(1).toFloat()
        for (xIndex in 0 until meshWidth) {
            val u = xIndex.toFloat() / (meshWidth - 1).coerceAtLeast(1).toFloat()
            // Two octaves of a slow curl-like field. Advancing `t` advects the
            // field, so the colours visibly flow instead of breathing in place.
            // Time multipliers are kept to multiples of a quarter turn so the
            // 8π phase wrap above is seamless (see FlowPhasePeriod).
            val warpX = sin(v * 3.1f + t) * cos(u * 2.3f - t * .75f) +
                .5f * sin((u + v) * 4.9f - t * 1.25f)
            val warpY = cos(u * 2.9f - t) * sin(v * 2.6f + t * .5f) +
                .5f * cos((u - v) * 5.4f + t)
            var sampleU = u + warp * warpX
            var sampleV = v + warp * warpY
            // A finer second pass gives the edges a marbled rather than a rigid
            // look.
            sampleU += warp * .28f * sin(sampleV * 6.7f - t * 1.5f)
            sampleV += warp * .28f * cos(sampleU * 7.1f + t * 1.5f)
            var totalWeight = baseWeight
            var red = average.red * baseWeight
            var green = average.green * baseWeight
            var blue = average.blue * baseWeight
            for (colorIndex in colors.indices) {
                val dx = (sampleU - centersX[colorIndex]) * widthScale / radiusNormalized
                val dy = (sampleV - centersY[colorIndex]) * heightScale / radiusNormalized
                val distanceSquared = dx * dx + dy * dy
                val falloff = 1f / (1f + distanceSquared * 4.5f)
                val weight = falloff * falloff
                val color = colors[colorIndex]
                totalWeight += weight
                red += color.red * weight
                green += color.green * weight
                blue += color.blue * weight
            }
            var r = red / totalWeight
            var g = green / totalWeight
            var b = blue / totalWeight
            // User colour controls. Intensity scales the chroma around the
            // pixel's own luminance so it never changes brightness; brightness
            // is the separate, explicit multiplier.
            if (saturation != 1f) {
                val luminance = r * .2126f + g * .7152f + b * .0722f
                r = luminance + (r - luminance) * saturation
                g = luminance + (g - luminance) * saturation
                b = luminance + (b - luminance) * saturation
            }
            if (brightness != 1f) {
                r *= brightness
                g *= brightness
                b *= brightness
            }
            pixels[pixelIndex++] = (0xFF shl 24) or
                ((r.coerceIn(0f, 1f) * 255f).toInt() shl 16) or
                ((g.coerceIn(0f, 1f) * 255f).toInt() shl 8) or
                (b.coerceIn(0f, 1f) * 255f).toInt()
        }
    }
}

/**
 * 🔬 2026-12-04：背景 mesh 的「内容签名」缓存（对齐 meilox
 * `MeshGradientRenderer` 的 `recordedRevision != revision` 口径）。
 *
 * 目的：流光背景的内容签名不变时，跳过 `meshLayer.record()`，直接 `drawLayer`
 * 复用上一帧纹理 —— 合成阶段只是把已有纹理贴上去，不再做全屏 AGSL 求值/上采样。
 * op 级实测（K20 / 8 窗）：Texture 上传耗时 2007→1059ms、p90 35→30.8ms、
 * 掉帧 11.2%→7.4%。
 */
private class MeshRecordCache {
    var lastSignature: Int = Int.MIN_VALUE

    fun signature(
        w: Float, h: Float,
        phase: Float, energy: Float, beat: Float,
        colors: List<Color>, average: Color,
        saturation: Float, brightness: Float,
        shaderIdentity: Int,
    ): Int {
        var hash = shaderIdentity
        hash = 31 * hash + w.toRawBits()
        hash = 31 * hash + h.toRawBits()
        hash = 31 * hash + phase.toRawBits()
        hash = 31 * hash + energy.toRawBits()
        hash = 31 * hash + beat.toRawBits()
        hash = 31 * hash + saturation.toRawBits()
        hash = 31 * hash + brightness.toRawBits()
        hash = 31 * hash + average.toArgb()
        for (c in colors) hash = 31 * hash + c.toArgb()
        return hash
    }
}
