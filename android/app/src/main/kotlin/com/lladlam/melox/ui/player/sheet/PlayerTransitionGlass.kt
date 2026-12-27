package com.lladlam.melox.ui.player.sheet

import io.github.neoruaa.glasmio.glass.render.isRuntimeShaderSupported
import android.graphics.RenderEffect
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.RuntimeXfermode
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle
import com.lladlam.melox.ui.glass.bottomBarTone
import com.lladlam.melox.ui.glass.bottomGlassSurfaceColor
import com.lladlam.melox.ui.glass.drawMeloXGlassEdge
import com.lladlam.melox.ui.glass.frostedGlassAlphaScale
import com.lladlam.melox.ui.glass.frostedGlassBlurRadius
import com.lladlam.melox.ui.player.MeloXShellGeom
import com.lladlam.melox.ui.player.sheet.LocalMiniPlayerAppearance
import com.lladlam.melox.ui.settings.MeloXBottomBarMaterial
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassPressHighlight
import io.github.neoruaa.glasmio.glass.clipGlassShape
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.GlassColorSpaceShaderFunctions
import io.github.neoruaa.glasmio.core.defaultGlassColors
import kotlin.math.ceil

/**
 * 转场玻璃的渲染采样率（相对全屏），与 meilox 基线逐字一致。
 *
 * 🔴🔴 2026-12-07 R53：回退 R47 的 0.35 → 0.5。
 *   事实：
 *     · meilox（`MeiloX-latest` HEAD 74063cba）的 `TransitionSampleScale = 0.5f`；
 *     · R47 把它改成 0.35 的唯一依据是「单帧亮度跃升 14.3→9.2」，
 *       该量化口径已被用户明确否定（「meilox 并没有跳，是你的量化算法不够好」）；
 *     · 更低的采样率只会减少材质细节，不能作为消除跳变的依据。
 *   ⇒ 先回到与 meilox 相同的 0.5，再在真机上重新判定。
 *   ⚠ 只影响**转场期**（`active`）的玻璃折射纹理分辨率；形状/圆角/高光轮廓是几何量，
 *     不受影响；展开落定后的播放页与迷你栏玻璃也完全不走这个渲染器 ⇒ 静止观感逐像素不变。
 */
private const val TransitionSampleScale = 0.5f

@Composable
internal fun rememberPlayerTransitionGlassRenderer(
    backdrop: Backdrop,
    active: Boolean,
    isDark: Boolean,
): PlayerTransitionGlassRenderer {
    val material = rememberPlayerSheetGlassMorphRenderer(
        backdrop = backdrop,
        active = active,
        // Use the native control graph, including its main and fill frost passes.
        blurRadius = 5.dp,
        renderScale = TransitionSampleScale,
        isDark = isDark,
    )
    val pressSource = rememberGraphicsLayer()
    val pressResult = rememberGraphicsLayer()
    val preparation = rememberGraphicsLayer()
    return remember(material, pressSource, pressResult, preparation) {
        PlayerTransitionGlassRenderer(material, pressSource, pressResult, preparation)
    }
}

internal class PlayerTransitionGlassRenderer(
    val material: PlayerSheetGlassMorphRenderer,
    private val pressSource: GraphicsLayer,
    private val pressResult: GraphicsLayer,
    private val preparation: GraphicsLayer,
) {
    private var preparedViewport: Rect? = null
    private var preparedSourceSize = Size.Unspecified
    private var preparedDark: Boolean? = null
    /**
     * 🔴🔴🔴 2026-11-29（用户：「某一次第一次打开三个页面的其中之一，都会非常卡顿，
     *   第二次以后就会有改善」）
     *
     *   **一次性成本**，与页面无关 —— 所以播放页 / 歌词 / 队列第一次打开全都卡。
     *
     *   [prepare] 只把绘制指令录进一个 `GraphicsLayer`（注释原话：
     *   「Build the retained **CPU** effect graph … without drawing its pixels」）。
     *   而本层的玻璃材质是 AGSL `RuntimeShader` ⇒ **GPU 程序要到第一次真正 `draw()`
     *   的那一帧才编译**，同时还要首次分配投影/离屏管线。那一刻就是用户感觉到的顿挫。
     *   第二次打开时程序已缓存 ⇒ 顺滑。这正是「第二次以后有改善」的机制。
     *
     *   ⇒ 收缩态（迷你栏）空闲时，用 **1/255 alpha 真正画一次**，把这次编译提前付掉。
     *     1/255 在 8-bit 合成里只有 1 个色阶，配合本层上方 `warmupLift` 的既有先例
     *     （`MeloXIOSNowPlayingScene` 同样手法）肉眼不可辨。
     *   ⚠ 只做一次（`warmed` latch）。重复做纯亏。
     *   ⚠ 故意让前几帧先画干净再预热（[warmupCountdown]），避免把停顿推到迷你栏首帧。
     */
    private var warmed = false
    private var warmupCountdown = 2
    private val path = Path()
    private var pathBounds: Rect? = null
    private var pathShape: Shape? = null
    private var pathDensity = 0f
    private var pathLayoutDirection: LayoutDirection? = null
    private val light = if (isRuntimeShaderSupported()) RuntimeShader(PlayerPressFieldShader + """
half4 main(float2 p) { return half4(playerPressMask(p), 0.0, 1.0); }
""") else null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = light }
    private val blender = if (Build.VERSION.SDK_INT >= 36) PlayerPressBlender() else null
    private val sampledLight = if (isRuntimeShaderSupported() && Build.VERSION.SDK_INT < 36) RuntimeShader(
        GlassColorSpaceShaderFunctions + PlayerPressFieldShader + PlayerPressTransferShader + """
uniform shader content;
uniform float glowGain;
half4 main(float2 p) {
    half4 target = half4(glassWorkingToNativeGammaPremul(float4(content.eval(p))));
    half4 result = playerApplyPressGlow(target, playerPressMask(p), glowGain);
    return half4(glassNativeGammaToWorkingPremul(float4(result)));
}
""") else null

    init {
        val c = PlayerPressGlowCoefficients
        if (isRuntimeShaderSupported()) {
            for (program in listOfNotNull(light, sampledLight)) {
                program.setFloatUniform("pressPolynomialLow", c[0], c[1], c[2], c[3])
                program.setFloatUniform("pressPolynomialHigh", c[4], c[5], c[6], c[7])
                program.setFloatUniform("pressPolynomialLast", c[8])
            }
        }
    }

    /** Build the retained CPU effect graph before opening without drawing its pixels. */
    fun prepare(
        scope: DrawScope,
        viewport: Rect,
        sourceSize: Size,
        isDark: Boolean,
        draw: DrawScope.() -> Unit,
    ) {
        if (preparedViewport == viewport && preparedSourceSize == sourceSize && preparedDark == isDark) return
        preparation.record(scope, scope.layoutDirection,
            IntSize(ceil(scope.size.width).toInt(), ceil(scope.size.height).toInt()), draw)
        preparedViewport = viewport
        preparedSourceSize = sourceSize
        preparedDark = isDark
    }

    /**
     * 收缩态空闲时的一次性预热：用 1/255 alpha 走完整的真实绘制路径，
     * 强制 AGSL 程序 + 投影 + 离屏管线完成首次 GPU 编译。
     *
     * 为什么要 `saveLayer` 而不是直接改 paint alpha：玻璃材质的 alpha 来自它自己的
     * shader/colorFilter，逐处改会侵入材质实现；`saveLayer(alpha≈0)` 在合成层统一
     * 压到 1 个色阶，**绘制内容与真实转场那次逐字节相同** ⇒ 编译的程序也就是同一个。
     *
     * @return true 表示本次已完成预热（调用方据此跳过后续帧）。
     */
    fun warmUpOnce(scope: DrawScope, bounds: Rect, draw: DrawScope.() -> Unit): Boolean {
        if (warmed) return false
        if (warmupCountdown > 0) {
            warmupCountdown--
            return false
        }
        // ⚠ `bounds` 必须非空且有限：`saveLayer(0,0,0,0,paint)` 在部分实现上会
        //    直接返回 0（失败），既白做一次也拿不到有效 checkpoint。
        if (!bounds.width.isFinite() || !bounds.height.isFinite() ||
            bounds.width <= 0f || bounds.height <= 0f
        ) {
            return false
        }
        val native = scope.drawContext.canvas.nativeCanvas
        // 🔴 2026-11-29（实测归因，见 verify/REPORT-mini-open-smoothness.md）：
        //   alpha 取 1 时**预热整层被 HWUI 当全透明跳过**，内容不执行 ⇒ AGSL 管线没编译，
        //   于是 ~290ms 的首次编译照样落在第一次打开的那一帧（trace 实测
        //   `CreateGraphicsPipeline-CompileAfterCacheMiss` 290.28ms）。提到 4/255（≈1.6%）
        //   后该编译在收缩态就付掉：同一流程 trace 里 >40ms 的编译条目 0 条。
        val layerPaint = Paint().apply { alpha = 4 }
        // ⚠ `saveLayer` 返回 0 == 失败（Android 文档：invalid args / OOM 时返回 0）。
        //    **绝不能**把 0 交给 `restoreToCount(0)` —— 那会一路弹到画布最底层，
        //    把宿主 Activity 的保存栈整段弹掉（花屏 / 崩溃）。所以 0 直接放弃，
        //    并且置 `warmed = true` 避免每帧重试一次必然失败的 saveLayer。
        val checkpoint = runCatching {
            native.saveLayer(bounds.left, bounds.top, bounds.right, bounds.bottom, layerPaint)
        }.getOrNull() ?: 0
        if (checkpoint <= 0) {
            warmed = true
            return false
        }
        try {
            with(scope) { draw() }
        } finally {
            runCatching { native.restoreToCount(checkpoint) }
        }
        warmed = true
        return true
    }

    fun outline(scope: DrawScope, bounds: Rect, shape: Shape): Path {
        if (pathBounds != bounds || pathShape != shape || pathDensity != scope.density ||
            pathLayoutDirection != scope.layoutDirection) {
            path.rewind()
            when (val outline = shape.createOutline(bounds.size, scope.layoutDirection, scope)) {
                is Outline.Rectangle -> path.addRect(outline.rect)
                is Outline.Rounded -> path.addRoundRect(outline.roundRect)
                is Outline.Generic -> path.addPath(outline.path)
            }
            path.translate(bounds.topLeft)
            pathBounds = bounds
            pathShape = shape
            pathDensity = scope.density
            pathLayoutDirection = scope.layoutDirection
        }
        return path
    }

    fun drawWithPressLight(
        scope: DrawScope,
        highlight: GlassPressHighlight,
        source: Rect,
        sourceLayoutSize: Size = source.size,
        bounds: Rect,
        radius: Float,
        shape: Shape,
        isDark: Boolean,
        outlinePath: Path? = null,
        drawMaterial: DrawScope.() -> Unit,
    ) = with(scope) {
        if (!isRuntimeShaderSupported() || light == null || highlight.glowProgress <= 0f ||
            source.isEmpty || sourceLayoutSize.isEmpty()) {
            drawMaterial()
            return@with
        }
        val nominalExtent = sourceLayoutSize.minDimension
        val compact = sourceLayoutSize.maxDimension / density < 120f
        val flex = if (compact) 0f else ((nominalExtent / density - 44f) / 116f).coerceIn(0f, 1f)
        val opacity = highlight.glowProgress.coerceIn(0f, 1f)
        val expansion = 1f + 3f * highlight.dissipationProgress.coerceIn(0f, 1f)
        val lightRadius = minOf(nominalExtent * 0.75f, 80f * density) * expansion
        val gain = if (isDark) 4f else 1f / 0.6f
        val program = sampledLight ?: light
        program.setFloatUniform("sourceBounds", source.left, source.top, source.right, source.bottom)
        program.setFloatUniform("position", source.left + source.width * highlight.position.x,
            source.top + source.height * highlight.position.y)
        program.setFloatUniform("lightRadius", lightRadius * source.width / sourceLayoutSize.width,
            lightRadius * source.height / sourceLayoutSize.height)
        program.setFloatUniform("washRadius", source.size.minDimension * 1.5f)
        program.setFloatUniform("pressOpacity", opacity * (1f - flex),
            opacity * if (compact) 1f else 0.3f - 0.1f * flex)
        val path = outlinePath ?: outline(this, bounds, shape)
        if (Build.VERSION.SDK_INT >= 36) {
            drawMaterial()
            if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) return@with
            val transfer = checkNotNull(blender)
            transfer.shader.setFloatUniform("glowGain", gain)
            paint.xfermode = transfer.shader
            clipGlassShape(bounds, radius, shape, path) {
                drawContext.canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
            }
        } else {
            // Older HWUI samples the same material transfer. Keep the shadow outside
            // the contour unfiltered and composite each material pixel only once.
            val bufferSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())
            pressSource.record(this, layoutDirection, bufferSize, drawMaterial)
            val sampled = checkNotNull(sampledLight)
            sampled.setFloatUniform("glowGain", gain)
            pressResult.renderEffect = RenderEffect.createRuntimeShaderEffect(sampled, "content")
                .asComposeRenderEffect()
            pressResult.record(this, layoutDirection, bufferSize) { drawLayer(pressSource) }
            clipPath(path, ClipOp.Difference) { drawLayer(pressSource) }
            clipGlassShape(bounds, radius, shape, path) { drawLayer(pressResult) }
        }
    }

    @RequiresApi(36)
    private class PlayerPressBlender {
        val shader = RuntimeXfermode(GlassColorSpaceShaderFunctions + PlayerPressTransferShader + """
uniform float glowGain;
half4 main(half4 source, half4 destination) {
    if (source.r <= 0.0 && source.g <= 0.0) return destination;
    half4 target = half4(glassWorkingToNativeGammaPremul(float4(destination)));
    half4 result = playerApplyPressGlow(target, float2(source.r, source.g), glowGain);
    return half4(glassNativeGammaToWorkingPremul(float4(result)));
}
""")
    }
}

/*
 * Press matrices and circular Gaussian adapted from Glasmio, Copyright 2026
 * Glasmio contributors. Licensed under the Apache License, Version 2.0.
 * https://www.apache.org/licenses/LICENSE-2.0
 * Keep the native transfer at takeover; only soften the wash outside the source.
 */
private const val PlayerPressFieldShader = """
uniform float4 sourceBounds;
uniform float2 position;
uniform float2 lightRadius;
uniform float washRadius;
uniform float2 pressOpacity;
uniform float4 pressPolynomialLow;
uniform float4 pressPolynomialHigh;
uniform float pressPolynomialLast;
float2 playerPressMask(float2 p) {
    float2 outside = max(max(sourceBounds.xy - p, p - sourceBounds.zw), 0.0);
    float wash = 1.0 - smoothstep(0.0, max(washRadius, 0.0001), length(outside));
    float x = min(length((p - position) / max(lightRadius, float2(0.0001))), 5.0);
    float q = x * x;
    float integral = pressPolynomialLast;
    integral = integral * q + pressPolynomialHigh.w;
    integral = integral * q + pressPolynomialHigh.z;
    integral = integral * q + pressPolynomialHigh.y;
    integral = integral * q + pressPolynomialHigh.x;
    integral = integral * q + pressPolynomialLow.w;
    integral = integral * q + pressPolynomialLow.z;
    integral = integral * q + pressPolynomialLow.y;
    integral = integral * q + pressPolynomialLow.x;
    return pressOpacity * float2(wash, clamp(exp(-0.5 * q) * integral, 0.0, 1.0));
}
"""

private const val PlayerPressTransferShader = """
float4 playerPressTransfer(float4 target, float3 transformed, float opacity) {
    float alpha = clamp(target.a, 0.0, 1.0);
    float4 source = float4(transformed * alpha, alpha) * opacity;
    return source + target * (1.0 - source.a);
}
half4 playerApplyPressGlow(half4 target, float2 opacity, float gain) {
    float4 result = float4(target);
    float3 color = result.rgb / max(result.a, 0.000001);
    float3 large = float3(
        dot(float3(1.1575000286, -0.1430999935, -0.0143999998), color),
        dot(float3(-0.0425000004, 1.0569999218, -0.0144999996), color),
        dot(float3(-0.0425999984, -0.1429999918, 1.1855999231), color)) + float3(.0499999970);
    result = playerPressTransfer(result, large, opacity.x);
    color = result.rgb / max(result.a, 0.000001);
    float3 small = float3(
        dot(float3(1.3937, -0.3577, -0.0360), color),
        dot(float3(-0.1063, 1.1424, -0.0361), color),
        dot(float3(-0.1064, -0.3575, 1.4639), color)) * gain;
    return half4(playerPressTransfer(result, small, opacity.y));
}
"""

/** Keep the approved motion and fixed source clarity under the growing glass contour. */
@Composable
internal fun PlayerTransitionGlass(
    layers: PlayerSheetLayers,
    renderer: PlayerTransitionGlassRenderer,
    expandedCornerRadius: Float,
    active: Boolean = true,
    // ✅ 2026-12-07 R81：`unifiedGlassOwner` 已撤销（用户：「退回去吧，退回之前跳变但是完整的版本」）。
    //   R77–R80 的统一玻璃来源虽然消掉了交接跳变，但带来两个无法接受的副作用：
    //     · 上拉/下拉时玻璃进度与文字不同步；
    //     · 用力下拉的额外下沉只作用于文字与控件，玻璃不跟随。
    //   ⇒ 回到 meilox 同构：本层只在 `active` 期绘制，稳态玻璃由迷你栏自己的 `GlassSurface` 负责。
) {
    val appearance = LocalMiniPlayerAppearance.current
    val colors = appearance?.let { defaultGlassColors(it) } ?: LocalGlassColors.current
    // 描边色档（0 浅 … 1 深）。必须在**组合期**读：`bottomBarTone()` 读的是
    // `LocalBottomBarTone`（CompositionLocal），绘制 lambda 里调不了。
    // 与静态迷你栏同一个取法 ⇒ 值恒等：本层和迷你栏都在 sheet 子树里
    // （`MeloXApp.kt:2615`，在 `LocalBottomBarTone` 的 provide 块之外），
    // 两边都回落到「主题二值」，不会一边黑环一边白环。
    val edgeTone = bottomBarTone()
    val recording = remember(renderer) { SheetGlassCoordinates() }
    // R98 轻量材质档（mode=3）的离屏目标；默认 0 时完全不参与绘制。
    val blurOnlyLayer = rememberGraphicsLayer()
    // 「开下沉」= 设置页「转场时背景缩小下沉」（`MeloXSettingsRuntime.recedeEnabled`，默认关）。
    //   ⚠ 与 `MeloXApp.recedeFraction` 的三个条件**逐条对齐**：用户开关 + 减少动态。
    //     少任何一条，就会出现「设置里没开下沉，这里却已经停画」。
    val recedeActive = MeloXSettingsRuntime.recedeEnabled &&
        !MeloXSettingsRuntime.reduceMotion
    val sinkScrimSurface = bottomGlassSurfaceColor()
    val sinkScrimAlpha = (sinkScrimSurface.alpha *
        frostedGlassAlphaScale(MeloXSettingsRuntime.glassDiffusion)).coerceIn(0f, 1f)
    // 毛玻璃档转场期的背板模糊半径 —— **跟随设置页「材质 → 毛玻璃」滑杆**（2026-12-14）。
    //   原来写死 16dp，跟滑杆完全脱钩：滑杆只改静态迷你栏，一上拉就切成 16dp
    //   ⇒ 上拉期与静态是两个强度，落定那帧还会收紧。
    //   现在直接用静态迷你栏的**同一个函数**（`MeloXBackdropComponents.kt:196`）：
    //     8dp + (d - .5) × 12   ⇒   d=0 → 2dp / d=.5 → 8dp / d=1 → 14dp
    //   ⇒ 滑杆动多少上拉期就动多少；起手/落定两帧半径与静态迷你栏完全相等，交接零跳变。
    //   ⚠ 必须在**组合期**读（`glassDiffusion` 是 `mutableStateOf`，绘制 lambda 里读不到更新）。
    val miniFrostTransitionBlur = frostedGlassBlurRadius(MeloXSettingsRuntime.glassDiffusion)
    // 🔴 R113（2026-12-08 用户定：撤掉）：R112 的 `blurOnlyLayer` 预热已删除。
    //   实测（开下沉 + ramp_end=0.95，冷态/热态各 7 vs 7，含 tap 前帧的公平窗口）
    //   预热开/关 lost 均值 18.7 vs 16.7（冷）/ 7.4 vs 7.3（热），>100ms 尖峰无差异
    //   ⇒ 收益为 0；而它要在启动后稳态白付一次全屏离屏绘制。R112 当时读到的
    //   「尖峰率 83%→33%」是统计口径假象（漏掉 tap 前帧→首帧的空档），已作废。
    //   ⚠ `blurOnlyLayer` 保留：mode3 轻量路径仍在用。
    // ✅ 2026-12-07 R81：R76 的 `outerDim`（Canvas 外层 Multiply 压暗）已删除 ——
    //   它只为「统一玻璃来源」的稳态亮度服务；统一来源撤销后不再需要。
    // ★★ 2026-12-03（**B 路：转场期玻璃的轻量替代**）
    //   实测依据（K20，同机同操作，见 memory/2026-12-03）：
    //     · 完整玻璃（现状）：flush p90 8.43ms / 尖峰 1 帧 / max 30-36ms
    //     · 整层不画：p90 2.78ms / 尖峰 0 帧
    //   ⇒ **转场期这条玻璃管线就是那 1-4 帧尖峰的主因**，而且它只在 ~350ms 里存在
    //     （t≥440ms 后每帧恒定 1.5-2.5ms 满 60fps）。
    //   🔴 R104（2026-12-08 用户明令）：**默认 0 = 完整折射**。用户口径：
    //   「不画玻璃先放着，我要的是像 meilox 一样保留玻璃折射下，从其他地方优化打开流畅度」。
    // 🔬 R105（2026-12-08 用户构想，默认开）：折射强度随展开进度**连续**衰减。
    //   p = 0（完全收起）→ 1f；p → 0.95 → 0f；反向拖动时自动回升。
    //   ⛔ 绝不能改成 `if (p > x) 关折射` 的硬切。
    val refractionRampEnd = 0.95f
    // 🔴🔴 2026-12-07 R72（用户：「怎么才能跟 meilox 一样完美」→「做」）：
    //   **删除 R64–R71 期间为「统一玻璃来源 / 稳态亮度标定」自创的全部开关。**
    //   真机取证（K20 跑 meilox 2.0.0 本身，同脚本同手势，`mxreal`）：
    //     · meilox 收起在同一个「整块变化」指标上**同样有 4–5 帧**（122694 px 全变，
    //       mean 38–46）—— 它是 `playerMiniContentAlpha` 的内容渐显，不是我引入的缺陷。
    //       ⇒ 之前用它判「跳变」的结论全部作废。
    //     · 结构逐项对照 meilox 原文后，本文件与 meilox 的**唯一实质差异**只有两处：
    //       ① `!active` 时也绘制（unifiedGlassOwner）+ 最后 12% `saveLayerAlpha` 淡出；
    //       ② R56 的 `nearMiniHeight` 矩形吸附 + `!active` 用 `miniBounds` 而非 `sourceContainer`。
    //   ⇒ 全部删掉，恢复 meilox 的恒定输出：`if (active) draw() else prepare()`。
    //   稳态材质随之自然回到迷你栏自己的 `GlassSurface`（与底栏同源），
    //   不再需要用「压暗系数」去凑亮度。
    // 🔴🔴 2026-12-06 R27（用户：「切到毛玻璃模式，然后上拉转场时，展开的也要是毛玻璃，
    //   而不是液态玻璃（版本现状）」「你可以尽情改造毛玻璃，只要还是毛玻璃效果」）
    //
    //   现状（改造前）：本层**恒走 Glasmio 液态玻璃** —— AGSL 折射 + backdrop 采样。
    //   两个原因叠加：
    //     ① `LocalGlassAppearance` 默认值就是液态（`liquidGlassEnabled=true`），
    //        而本层作用域从未 provide 过毛玻璃档（只在底栏/chrome 子树 provide）；
    //     ② `PlayerSheetGlassMorphRenderer` 内部只读了 `appearance.reduceTransparency`，
    //        没有 `usesRefraction` 分支 ⇒ 即使 provide 毛玻璃档也不会降级。
    //   ⇒ 用户看到的「毛玻璃模式下转场仍是液态」。
    //
    //   改造：毛玻璃档（Frosted / 旧存档 Liquid）下，转场期**整条液态管线不跑**，
    //   只画一层雾面 tint；模糊由内容层的 `Modifier.blur` 提供
    //   （见 `PlayerSheetRenderer` 的 content Box）⇒ 模糊内容 + 半透明色 = 毛玻璃。
    //   ⚠ Ios27（液态）档完全不受影响，仍走原管线，逐像素不变。
    val frostedTransition = run {
        val m = MeloXSettingsRuntime.bottomBarMaterial
        m == MeloXBottomBarMaterial.Frosted || m == MeloXBottomBarMaterial.Liquid
    }
    // 🔴 2026-12-07 R43（用户：「先恢复转场的液态玻璃，现在还是普通透明，跟 glasmio 明显不是一个材质」）：
    //   液态档（Ios27）不走 lite，走完整折射管线；非液态档保留轻量转场。
    val liquidTransitionLite = MeloXSettingsRuntime.bottomBarMaterial != MeloXBottomBarMaterial.Ios27
    // ⛔⛔ 2026-12-07 R60 **淡出方案已撤销**（用户真机判定：「交接时有一瞬玻璃直接消失」）。
    //   R60 曾在最后 0.6% 进度把本层 alpha 1→0；稳态对比显示两层几乎同像素（mean=0.39），
    //   但真机可见的是**玻璃本身消失一瞬**——因为下层迷你栏玻璃在那一瞬还没完成换手，
    //   alpha 衰减把「没有玻璃」这段空档露了出来。⇒ 上层淡出这条路彻底封死，不再尝试。
    //   ⛔ 2026-11-27 23:5x **收尾交叉淡化已撤销**（用户：「交接感太明显了」）。
    //   试过在收起末段把本层绘制 alpha 从 1 淡到 0、同时让底栏迷你栏从 0 淡到 1。
    //   实测两层同时可见会产生**双影 + 亮度叠加**，持续几百毫秒，比硬切更显眼。
    //   ⇒ 恢复 meilox 原样的硬切（`active` 翻 false 时立即停画，交给底栏真玻璃）。
    //   收尾那一瞬的质感变化源于两条不同玻璃管线，meilox 同样存在；要根除只能统一
    //   玻璃来源（会推翻"迷你栏用底栏原生玻璃"的既定口径）。
    Canvas(
        Modifier.fillMaxSize()
            .graphicsLayer {
                // Do not keep the transition renderer at full blur until the last frame.
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                alpha = if (active) 1f - miniGlassHandoff(layers.motionProgress) else 1f
            }
            .onGloballyPositioned { recording.coordinates = it },
    ) {
        val coordinates = recording.coordinates ?: return@Canvas
        if (active) layers.updateTransitionFrame()
        val p = if (active) layers.motionProgress else 0f
        if (playerBackgroundAlpha(p) >= 1f) return@Canvas
        // 🔴 2026-12-07 R65（用户：「收尾阶段能看到迷你栏收缩跳变，比如顶边突然往下跳」）：
        //   统一玻璃后，收缩稳态的玻璃矩形**必须直接取 `layers.miniBounds`**
        //   （= 迷你栏 `onGloballyPositioned` 上报的真实矩形），不能再用 `sourceContainer`：
        //   `sourceContainer` 是"最后一次有效测量"的兜底缓存，在收敛末尾可能比真实迷你栏
        //   高 1~4px 或滞后一帧，稳态下就会与迷你栏内容错位 ⇒ 顶边看起来"往下跳"。
        //   active 期仍用 `containerBounds`（面板在移动，必须跟随）。
        // 🔴🔴 2026-12-07 R79（真机逐帧物证）：落定帧 `bounds` **换来源**造成的整块跳。
        //   证据（v1 录制，分区域差分）：空白玻璃区与内容区变化同量级（f116 空白 55.4 / 文字 56.5）
        //   ⇒ 变的是整块玻璃，不是内容；逐帧图显示玻璃从「整条宽」突然收成「窄胶囊」，
        //     之后才随迷你栏宽度动画逐渐变宽。
        //   机制：`active` 期用 `containerBounds`（sheet 外壳），稳态用 `miniBounds`（迷你栏节点）。
        //     落定那一刻两者**不相等**（外壳宽度与迷你栏的 `horizontalProgress` 动画不同步）
        //     ⇒ 玻璃矩形当场跳一次 ⇒ 折射纹理整块重采样 = 用户看到的「材质跳」。
        //   修法：统一模式下，尾段（p 0.10→0）把 `bounds` 从 `containerBounds` **连续插值**到
        //     `miniBounds`（smoothstep），落定时正好等于稳态矩形 ⇒ 交接处零差值。
        //     p ≥ 0.10 与展开方向完全不受影响。
        val rawBounds = (if (active) layers.containerBounds else layers.sourceContainer)
            .translate(-layers.hostBounds.topLeft)
        // 🔴🔴 2026-12-07 R56（真机逐帧差分定案，客观证据）：
        //   收起尾段转场玻璃的矩形与静态迷你栏**不是同一个矩形**：
        //     转场层 bounds=[32,1943,1047,2065]（1015×122）
        //     静态迷你栏 mini=[33,1944,1047,2065]（1014×121）
        //   ⇒ 位置差 1px、尺寸差 1px。玻璃的折射/采样是按**矩形**算的（`materialReferenceSize`
        //     + `materialScale` 都吃这个矩形），1px 的尺寸差会让玻璃里透出的背景整体
        //     缩偏移一点点 ⇒ 交接帧面板内部出现**沿背景特征边缘的等高线状差异**
        //     （真机 60fps 逐帧差分：交接帧 8804 px 变化、最大 ΔRGB=138，且差分图是波纹状）。
        //   这解释了「背景越复杂越明显」——纯色背景没有特征边缘可错位。
        //   R48 当时只换了**形状**没对齐**矩形**，所以没修好。
        //   修法：高度已收敛到迷你栏附近（≤ +4px）时，绘制矩形直接吸附到
        //   `layers.miniBounds`（= 静态层真实矩形），形状同步用 `Capsule()`。
        //   ⇒ 最后几帧与落定态**逐像素同源**；在此之前仍用原矩形，主段观感不变。
        val bounds = rawBounds
        val radius = layers.containerCornerRadius(expandedCornerRadius).coerceIn(0f, bounds.size.minDimension / 2f)
        // 🔬 2026-12-07 临时诊断：日志在 `materialRefSize` 之后统一打印（需要 ref 值）。
        // Exercise both material and press-effect setup during the invisible preparation.
        val pressHighlight = if (active) layers.transitionPressHighlight else GlassPressHighlight(1f)
        // 🔴 2026-12-07 R48（用户：「迷你栏的左右两个端点范围变化最明显」）：
        //   转场玻璃的轮廓恒为 `ContinuousRoundedRectangle`（kyant 的**连续曲率**
        //   圆角矩形 / squircle），而落定后接管的迷你栏玻璃是 `Capsule()`（**正圆**端）。
        //   整个尾部（p 0.114→0）轮廓半径恒为 60px，而胶囊端半径 = 高/2；
        //   两者在左右两个圆端的曲率剖面不同 ⇒ 交接帧轮廓换成正圆 = 端点「弹一下」。
        //   修法：当外壳高度已收敛到迷你栏高度附近（≤ +4px）时，轮廓改用 `Capsule()`，
        //   让最后几帧的剪影与落定态**逐像素同源**。此时两种形状差异已 <1px，
        //   切换本身不可见；而在它之前（高度差更大的尾部）仍保留原 squircle 轮廓，
        //   外观与改动前完全一致。
        // 🔴 2026-12-07 R56：尾段（矩形已吸附到 miniBounds）形状同步用 `Capsule()`
        //   —— 静态迷你栏的 GlassSurface 就是 `shape = Capsule()`（MeiloxMiniPlayer.kt:672）。
        //   之前 R48 只切形状不对齐矩形无效；现在两者一起对齐。
        val shape: Shape = ContinuousRoundedRectangle(radius.toDp())
        val outline = renderer.outline(this, bounds, shape)
        // 🔴🔴 2026-12-13（用户：「毛玻璃模式下，一上拉迷你栏，背景就变透明，有办法给他叠
        //   模糊，让他跟静态的迷你栏无违和感吗」）：
        //
        //   ### 之前为什么上拉期看着是「透明」的
        //   两件事叠加（读码结论，待真机确认）：
        //     ① 迷你栏自己的毛玻璃（`meloXLiquidBottomBar`，blur 16dp）在转场期**不画** ——
        //        `PlayerSheetRenderer.kt` 的 `recordPlayerContent(layers, layers.miniHost) {
        //        !active && !expanded }`：`active` 期它降级成纯录制源。
        //     ② 本层（毛玻璃档）当时**只画一层 0.30 淡雾**，不采样背板、不模糊。
        //        设计上模糊交给内容层的 `Modifier.blur(38dp)`，但那是**播放页内容**，
        //        上拉刚开始时内容还是透明的 ⇒ 模糊没落到迷你栏这块区域。
        //   ⇒ 上拉那一段 = 「原始首页 + 一层 30% 淡雾」= 用户看到的透明感。
        //
        //   ### 现在
        //   直接复用 `drawBlurredBackdrop`（采样背板 → `RenderEffect.createBlurEffect`
        //   真高斯模糊 → 按 outline 裁剪 → 叠 tint），半径取**静态迷你栏同款 16dp**
        //   （`MeiloxMiniPlayer` 毛玻璃档的 `frostBlur`）⇒ 上拉期与静态迷你栏同一材质，
        //   落定交接时半径一致、不跳。
        //   tint 包络（0.30 主段恒定 + 收尾渐隐）**原样不动**，R39 的落定渐变语义不变。
        //   ⚠ 仍然不跑液态玻璃管线（无折射 / 无 AGSL / 无离屏 effect 链）——
        //     只多了一次背板采样 + 模糊，且只在毛玻璃档 + 转场期。
        //   ⛔ 液态档（Ios27）一行都不碰，逐像素不变。
        // 🔬🔬 2026-12-13 实验（用户：「sonify那个不画玻璃的机制，然后跟静态完美交接过渡的
        //   机制，不要移植错了」＋「我说的下沉是**背景页缩小下沉**」）—— 下沉期间移植
        //   Sonify 的降压，**毛玻璃档专用**。
        //
        //   ### 移植的是 Sonify 的哪一条（`MainActivity.kt`，逐条核对过）
        //   它的「不画玻璃 + 完美交接」是**三件事合起来**，不是"运动期保留模糊"：
        //     ① 运动期停画玻璃（:2102-2121 / :2224-2241）：`onDrawBackdrop` 直接 return
        //        （不采样背板），`onDrawSurface` 整段不画（不画涂层）。
        //     ② 改铺一层同源纯色接管颜色（:2296-2328）：
        //        `drawOutline(shellShape, scrimColorProvider() @ bottomScrimAlpha × fillAlpha)`。
        //        原文注释：「若没有这层接管颜色，迷你条会从 85% 表面色跳到模糊内容透底
        //        再跳回 —— 这就是静止态与动画态色差的来源」。
        //     ③ 进出各一个包络：进 `snapTo(1)` 打满、出 `tween(200ms)` 淡出。
        //   ⇒ 模糊是**被牺牲掉的**，靠「颜色同源」把跳变补回来。
        //
        //   ### 门控：这一条我第一版接错了，记一笔
        //   ⛔ 第一版接的是 `layers.sinkRunning`（迷你栏那根下沉弹簧，只在
        //     「上拉迷你栏→中途下拉→松手」触发）—— 那是**另一个功能**，与背景页下沉无关。
        //     后果正是用户报的两条：设置里没开下沉时也停画（弹簧照跑）；
        //     而真正下沉的**打开动画**反而拿不到。
        //   ✅ 现在接背景页下沉本身：
        //     `recedeActive`（= 设置开关 `MeloXSettingsRuntime.recedeEnabled` + 非减少动态，
        //       与 `MeloXApp.recedeFraction` 逐条对齐）
        //     ＋ `bgSinkProgress > 0`（背景真的离开了原位）。
        //     进度取 `MeloXShellGeom.visualFraction`（= `recedeMasterFraction` 的同一个数据源；
        //     NaN = 无宿主 ⇒ 退回本层的 `p`）。
        //   ⇒ 打开（0→1）与关闭（1→0）两个方向都生效；收缩稳态（0）与「没开下沉」都不生效。
        //
        //   ### 为什么这段值得停画
        //   背景页在下沉 ⇒ 背板每帧都在变，而本层每帧都要付一次**全屏 0.5× 采样 +
        //   高斯 + path 裁剪**（`drawBlurredBackdrop`，`PlayerSheetGlassMorphRenderer.kt:313`）。
        //   用户口径：「下沉没那么贵，贵的是玻璃录到下沉」。停掉后改铺与静态迷你栏
        //   **同一个函数、同一个算式**算出的纯色：
        //     颜色 = `bottomGlassSurfaceColor()`、alpha = `0.52 × frostedGlassAlphaScale(d)`
        //   ⇒ 起手帧 / 落定帧的颜色与浓度都和静态迷你栏**相等**，交接处零色阶；
        //     代价是这段时间没有模糊（Sonify 换性能的同一笔交易）。
        //   描边同步补齐：静态这一档画的是同一圈 `drawMeloXGlassEdge`，alpha 取 1
        //   （= 静态强度），否则一下沉那圈边就凭空消失。
        //
        //   ⚠ **与 Sonify ③ 的有意差异**：不做 200ms 淡出尾段。Sonify 的纯色是
        //     `Modifier.drawBehind`（画在内容**之下**）；本层画在 `collapsedContent`
        //     之上，只在 `active` 期由重放 Canvas（`PlayerSheetRenderer.kt:1564`）把
        //     文字盖在上面 —— `active` 一结束文字就回到本层**下面**，此时再铺 0.52
        //     会把文字洗掉 200ms。⇒ 只做 ①②。
        //   ⛔ 液态档（Ios27）不经过这里：`frostedTransition` 为假，逐像素不变。
        //   ⚠ 必须带 `active`：稳态展开时 `active=false` 而 `visualFraction=1`，
        //     少了这一条会在落定后继续往迷你栏矩形里铺一块纯色（错位色块）。
        val bgSinkRaw = MeloXShellGeom.visualFraction
        val bgSinkProgress = if (bgSinkRaw.isNaN()) p else bgSinkRaw
        if (frostedTransition && recedeActive && active &&
            bgSinkProgress > 0.001f
        ) {
            drawPath(outline, sinkScrimSurface.copy(alpha = sinkScrimAlpha))
            if (bounds.size.minDimension > 0f) {
                // 与静态同款三笔描边；必须 `clipPath`（理由见下方毛玻璃分支的同一段注释）。
                clipPath(outline) {
                    drawMeloXGlassEdge(
                        outline = Outline.Generic(outline),
                        extent = bounds.size.minDimension,
                        tone = edgeTone,
                        alpha = 1f,
                        top = bounds.top,
                        bottom = bounds.bottom,
                    )
                }
            }
            return@Canvas
        }
        if (active && frostedTransition) {
            // 🔴 2026-12-06 R38（用户「转场偏高透、和落定跳变」）：
            //   雾面 tint 从 0.55 降到 0.30 —— 0.55 偏亮偏透，是「glasmio 高透」观感的主因。
            //   模糊一律交给内容层的 38dp blur（已对齐落定），本层只补一层淡雾保住玻璃体感，
            //   不再自己发亮 ⇒ 转场期与落定后（38dp 模糊封面）质感连续、切换不跳变。
            //
            // 🔴 2026-12-06 R39（用户「落定跳变改成丝滑渐变」）：
            //   原来 tint 恒定 0.30，到落定帧（p≈0.99）瞬间消失、背景模糊封面瞬间接管
            //   ⇒ 一帧内硬切 = 跳变。现在让 tint 随进度**渐隐**：收尾段（p 0.7→0.99）
            //   alpha 从 0.30 平滑降到 0，与背景模糊封面的渐入（easeInCubic(p/0.99)）
            //   交叉 ⇒ 渐隐接渐入，消除硬切跳变。p≤0.7 前仍恒 0.30，转场主段观感不变。
            val fadeT = ((p - 0.70f) / (0.99f - 0.70f)).coerceIn(0f, 1f)
            // 🔴 2026-12-07 R42 回滚 R41：R40+R41 用户判定「没解决跳变，还把液态玻璃上拉变透明」。
            //   回滚到 R39 基线（tint 仅落定渐隐，无收起收尾淡出）。
            val tintAlpha = 0.30f * (1f - fadeT)
            // 🔴 2026-12-13：淡雾 → 真毛玻璃（背板采样 + 高斯模糊 + 同包络 tint）。
            //   `drawBlurredBackdrop` 内部最后就是 `drawPath(path, tint.copy(alpha = tintAlpha))`
            //   ⇒ tint 的观感与改动前逐像素一致，只是底下多了一层模糊的背板。
            //   ⚠ 采样倍率沿用渲染器自己的 `renderScale`（0.5，与 meilox 一致），
            //     半径是**最终坐标下的视觉半径**（内部按 renderScale 折算到离屏层）。
            //   🔴 2026-12-14：半径不再写死，跟随设置页「材质 → 毛玻璃」滑杆
            //     （`miniFrostTransitionBlur`，与静态迷你栏同一个函数）⇒ 上拉期强度
            //     随滑杆联动，起手/落定两帧半径与静态完全相等。
            renderer.material.drawBlurredBackdrop(
                scope = this,
                coordinates = coordinates,
                viewport = Rect(coordinates.positionInRoot(), size),
                hostOrigin = layers.hostBounds.topLeft,
                path = outline,
                tint = colors.container,
                blurPx = miniFrostTransitionBlur.toPx(),
                target = blurOnlyLayer,
                tintAlpha = tintAlpha,
            )
            // 🔴 2026-12-13（用户：「解决描边交接就行，其他的再议」）：
            //   静态迷你栏毛玻璃档带一圈**三笔描边**（`drawMeloXGlassEdge`：加法内倒角 +
            //   SrcOver 暗环 + ColorBurn 灰，见 `MeloXBackdropComponents.kt` 该函数文档），
            //   而本分支此前**一笔都不画** ⇒ 起手/落定那一帧描边「0 → 满」硬切。
            //   这和「上拉变透明」是同一个交接帧，只是换了症状。
            //
            //   现在用**同一份配方**画，强度按 p 收放：
            //     · p → 0（收起落定）：`alpha = 1` ⇒ 与静态迷你栏**逐像素同源**，交接零差值；
            //     · p 0.30 → 0.50：平滑收到 0（窗口直接取 Sonify `edgeFade =
            //       smoothStep(0.30f, 0.50f, progress)`，`MainActivity.kt:986`）
            //       ⇒ 转场主段不会挂着一整圈「大圆角描边」，p ≥ 0.5 与改动前一致（无描边）。
            //   ⚠ 与已被撤销的 R60 不是一回事：R60 淡的是**整个转场玻璃层的绘制 alpha**
            //     （真机判定「玻璃直接消失一瞬」），这里只淡**描边这一圈**，玻璃本体
            //     （模糊 + 涂层）一点没动。
            val edgeFadeT = ((p - 0.30f) / 0.20f).coerceIn(0f, 1f)
            val edgeAlpha = 1f - edgeFadeT * edgeFadeT * (3f - 2f * edgeFadeT)
            if (edgeAlpha > 0.001f && bounds.size.minDimension > 0f) {
                // ⚠ 必须 `clipPath`：静态那圈描边画在 `drawBackdrop` 的 shape 裁剪里，
                //   外侧一半被吃掉（可见 0.36dp）。本层 Canvas 没有裁剪，不包一层
                //   会变成 0.72dp ⇒ 交接帧描边突然变粗。
                clipPath(outline) {
                    drawMeloXGlassEdge(
                        outline = Outline.Generic(outline),
                        extent = bounds.size.minDimension,
                        tone = edgeTone,
                        alpha = edgeAlpha,
                        top = bounds.top,
                        bottom = bounds.bottom,
                    )
                }
            }
            return@Canvas
        }
        // 🔬 2026-12-06 R28 液态档轻量转场：
        //   转场期跳过逐帧 AGSL 折射 + backdrop 重采样，只画 tint + outline 高光。
        //   落定后（active=false）恢复完整液态管线，稳态逐像素不变。
        if (active && liquidTransitionLite) {
            drawPath(outline, colors.container.copy(alpha = 0.72f))
            // 折射高光轮廓：让转场期仍有一圈玻璃边缘感，不是纯色块。
            drawPath(
                outline,
                color = colors.container.copy(alpha = 0.9f),
                style = Stroke(width = 1.dp.toPx()),
            )
            return@Canvas
        }
        val viewport = Rect(coordinates.positionInRoot(), size)
        val sourceSize = layers.transitionPressLayoutSize
        // ✅ 2026-11-28 01:1x **恢复 meilox 逐字口径**：折射参考 = `sourceSize`
        //   （= `transitionPressLayoutSize` = `(frozenContainer ?: sourceContainer).size`）。
        //   之前两次尝试都错在"想用参数去对齐静态"，而真正的病根是
        //   **`frozenContainer` 被清空的时机**：
        //     · `updateFrozenBounds()` 只在 `!isTransitioning` 分支清它；
        //     · 我加的 `settling` latch 把这个清空点拖到弹簧完全停住之后
        //       ⇒ 整个收敛期参考仍是「按下时的偏大矩形」⇒ 折射范围偏大
        //       ⇒ 收尾最后一帧才切到静态口径 = 跳变。
        //   meilox 的 `isTransitioning` 在收敛中段（0.5dp 容差内）就翻 false，
        //   `frozenContainer` 提前清空 ⇒ 尾部几帧参考已等于迷你栏尺寸 ⇒ 不跳。
        //   ⇒ 本文件保持 meilox 原样（`materialReferenceSize = sourceSize`），
        //     并把 latch 从状态机里撤掉（见 `GlasmioBottomSheetState` 的说明）。
        // 🔴 2026-12-07 R57（R56 实测：突变 4263→3697 px，只降 13%，不够）：
        //   矩形/形状对齐不是主因。真凶是**材质参考尺寸**：
        //   折射纹理是按 `materialReferenceSize` 归一化后再乘 `materialScale` 铺开的，
        //   转场层用 `sourceSize`（`transitionPressLayoutSize`，尾部 1015×122），
        //   而静态迷你栏的 `GlassSurface` 用**自己的矩形**（1014×121）当参考
        //   ⇒ 同一张底图被按两个略不同的尺寸归一化 ⇒ 纹理细节整体错位一点点
        //   ⇒ 在背景特征边缘产生等高线状差异（真机逐帧差分已证：变化全在面板内部，
        //     上下阴影带 / 左右外扩区**变化为 0**）。
        //   修法（R57 尝试）：尾段把参考尺寸也吸附到 `miniBounds.size`。
        // 🔴🔴 2026-12-07 R58（**撤销 R57**，用户真机判定 R57 出现新症状）：
        //   用户原话：「还是跳，具体效果是两边的内容往中间缩了一下」。
        //   机制上 R57 必然造成这个现象：渲染器里
        //     `materialExtent = materialReferenceSize.minDimension / density`
        //     `opticalScale  = materialScale`（本文件按 `sourceContainer.minDimension /
        //      materialRefSize.minDimension` 计算）
        //   ⇒ 参考尺寸在最后几帧突然从 `sourceSize` 切到 `miniBounds.size`，
        //     光学范围与缩放同时跳变 ⇒ 玻璃里透出的内容整体「缩一下」。
        //   这正是用户描述的「两边内容往中间缩」，且只在 R57 之后出现 ⇒ 判定 R57 有害，撤回。
        val source = if (active)
            layers.transitionPressHighlightBounds.translate(-layers.hostBounds.topLeft) else bounds
    val refractionRamp = (1f - p / refractionRampEnd).coerceIn(0f, 1f)
        val materialOnly: DrawScope.() -> Unit = {
            renderer.material.draw(
                scope = this,
                coordinates = coordinates,
                viewport = viewport,
                origin = viewport.topLeft,
                bounds = bounds,
                radius = radius,
                shape = shape,
                outlinePath = outline,
                tint = colors.container,
                navigationMaterial = true,
                // 🔴 2026-12-07 R48：投影尾部收零（见 `playerTransitionShadowAlpha` 的推导）。
                //   旧口径 `1f - playerBackgroundAlpha(p)` 在 p→0 时回到满强度，
                //   与落定后迷你栏自己的投影**叠加**，转场层一停画就整份消失 = 端点跳变。
                // 🔴 2026-12-07 R55：恢复 meilox 原文（`dropShadowAlpha = 1f - playerBackgroundAlpha(p)`）。
                //   R48 的 `playerTransitionShadowAlpha` 在 p→0 时把投影收到 0，依据是已被用户
                //   否掉的亮度量化。meilox 在 p→0 时投影是**满强度 1.0**，而底栏迷你栏自己也有
                //   投影 ⇒ meilox 是「1.0 → 1.0」连续交接；fork 是「0.1 → 1.0」突增
                //   （p=0.0455 时 fork 投影仅 0.10，差 0.9 强度）⇒ 端点跳变。
                dropShadowAlpha = 1f - playerBackgroundAlpha(p),
                isDark = colors.isDark,
                highlightAlpha = 1f,
                materialReferenceSize = sourceSize,
                materialScale = layers.sourceContainer.size.minDimension /
                    sourceSize.minDimension.coerceAtLeast(1f),
                refractionStrength = refractionRamp,
                sampleScale = Offset(1f, 1f),
            )
        }
        // 🔬 R106（用户「做吧」）：折射归零后**整条切到轻量路径**（采样+模糊+tint），
        //   跳过 native 折射链（filter 配置 / mip atlas / optical stage / RenderEffect 合成）。
        val lightweightRamp = active && refractionRamp <= 0.02f
        val draw: DrawScope.() -> Unit = when {
            lightweightRamp -> {
                {
                    renderer.material.drawBlurredBackdrop(
                        scope = this,
                        coordinates = coordinates,
                        viewport = viewport,
                        hostOrigin = layers.hostBounds.topLeft,
                        path = outline,
                        tint = colors.container,
                        blurPx = 5.dp.toPx(),
                        target = blurOnlyLayer,
                    )
                }
            }
            else -> {
                {
                    renderer.drawWithPressLight(
                        scope = this,
                        highlight = pressHighlight,
                        source = source,
                        sourceLayoutSize = sourceSize,
                        bounds = bounds,
                        radius = radius,
                        shape = shape,
                        isDark = colors.isDark,
                        outlinePath = outline,
                        drawMaterial = materialOnly,
                    )
                }
            }
        }
        // ✅ 2026-12-07 R72：恢复 meilox 原文（`PlayerTransitionGlass.kt:331-332`）
        //   —— `if (active) draw() else prepare/warmUpOnce`。
        //   转场期全程恒定输出：**无淡出、无压暗、无任何按 p 变化的 alpha**。
        //   落定帧由迷你栏自己的 `GlassSurface` 在同一矩形、同一位置接管，
        //   两者都是 navigation 材质 ⇒ 交接口径与 meilox 相同。
        if (active) {
            draw()
        } else {
            renderer.prepare(this, viewport, sourceSize, colors.isDark, draw)
            // 2026-11-29：收缩态空闲时**真正画一次**（1/255 alpha），把 AGSL 程序 /
            // 投影 / 离屏管线的首次 GPU 编译提前付掉 —— 否则这笔一次性成本会全部
            // 落在「第一次打开播放页」的那一帧上（用户：「三个页面第一次打开都非常卡」）。
            renderer.warmUpOnce(this, bounds, draw)
            // 🔴 R113：R112 的「轻量路径预热」已删除（收益 0，见上方说明）。
        }
    }
}

private class SheetGlassCoordinates {
    var coordinates: LayoutCoordinates? = null
}
