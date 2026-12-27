/*
 * Copyright 2026 Glasmio contributors
 * App-local player adaptation of Glasmio's pinned retained renderer:
 * https://github.com/NEORUAA/Glasmio/blob/864e958676e38c5416d573c6affeaf4b0279be98/glasmio-glass/src/main/java/io/github/neoruaa/glasmio/glass/GlassMorphRenderer.kt
 * Only this adapter accesses the pinned library's internal rendering helpers.
 * Material-reference changes stay in the app; dependency source is unchanged.
 *
 * Refraction math adapted from AndroidLiquidGlass, Copyright 2025 Kyant.
 * Licensed under the Apache License, Version 2.0.
 * https://www.apache.org/licenses/LICENSE-2.0
 */
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.lladlam.melox.ui.player.sheet

import androidx.annotation.RequiresApi
import io.github.neoruaa.glasmio.glass.render.isRuntimeShaderSupported
import io.github.neoruaa.glasmio.glass.render.internal.withFullHardwareBacking
import io.github.neoruaa.glasmio.glass.*

import io.github.neoruaa.glasmio.core.*
import io.github.neoruaa.glasmio.icons.*
import io.github.neoruaa.glasmio.glass.render.optics.NativeGlassSdfFunctions
import io.github.neoruaa.glasmio.glass.render.optics.NativeGlassRefractionFunctions
import io.github.neoruaa.glasmio.glass.render.optics.NativeGlassSpectralFunctions
import io.github.neoruaa.glasmio.glass.render.optics.CustomGlassChromaticFunctions
import io.github.neoruaa.glasmio.glass.render.BackdropEffectScopeImpl
import io.github.neoruaa.glasmio.glass.render.nativeGlassNeedsColorManagement
import io.github.neoruaa.glasmio.glass.render.nativeGlassDisplayHeadroom
import io.github.neoruaa.glasmio.glass.render.highlight.NativeCasdfHighlightMaskFunctions
import io.github.neoruaa.glasmio.glass.render.highlight.NativeGlassEdgeFunctions
import io.github.neoruaa.glasmio.glass.render.highlight.NativeVibrantColorMatrixBlender
import io.github.neoruaa.glasmio.glass.render.highlight.Highlight
import io.github.neoruaa.glasmio.glass.render.highlight.HighlightStyle

import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.PressHighlightRenderer

// Sample and soft material fields share this scale. Keep moving outlines, optical
// highlights and foreground at native resolution while reducing filter bandwidth.
private const val DefaultGlassRenderScale = 0.5f

@Composable
internal fun rememberPlayerSheetGlassMorphRenderer(
    backdrop: Backdrop,
    active: Boolean,
    blurRadius: Dp = 5.dp,
    renderScale: Float = DefaultGlassRenderScale,
    programs: LiquidMenuShaderPrograms? = null,
    materialPreset: NavigationGlassMaterial? = null,
    isDark: Boolean = false,
    darkFraction: Float = if (isDark) 1f else 0f,
    /**
     * ★ 2026-12-16（用户：「液态玻璃上拉玻璃的材质没有跟随设置的调节，导致迷你栏材质跳变」）：
     * 材质页「扩散度」滑块的值。
     *
     * 本渲染器只读 `appearance` 的 `usesRefraction` / `usesBackdrop` / `reduceTransparency`，
     * 三处 `NavigationMaterialRecipe.resolve(...)` 用的都是库默认扩散度 ⇒ 上拉/下拉转场期的
     * 玻璃材质与滑块**完全脱钩**；落定那一刻换成迷你栏自己的 `GlassSurface`
     * （它按 `appearance.resolvedGlassDiffusion` 解析配方）⇒ 材质突变成滑块档位 = 用户看到的跳变。
     * ⇒ 把扩散度显式传进来喂给 `resolve(...)`，两段用同一个配方，交接零跳变。
     * ⚠ 必须来自 `MeloXSettingsRuntime`（而不是 ambient appearance）：转场层所在作用域
     *   未必被 theme 级 host 的 appearance 覆盖，读设置才是唯一确定的来源。
     */
    glassDiffusion: Float = MeloXSettingsRuntime.glassDiffusion,
): PlayerSheetGlassMorphRenderer {
    val density = LocalDensity.current
    val appearance = LocalGlassAppearance.current
    val view = LocalView.current
    val graphicsContext = LocalGraphicsContext.current
    val source = rememberGraphicsLayer()
    val refracted = rememberGraphicsLayer()
    val material = rememberGraphicsLayer()
    val atlasProducer = rememberGraphicsLayer()
    val atlasBacking = rememberGraphicsLayer()
    val materialDark = materialPreset != null && isDark
    val renderer = remember(backdrop, density, blurRadius, renderScale, source, refracted, material, appearance, programs, materialPreset, materialDark, glassDiffusion) {
        PlayerSheetGlassMorphRenderer(backdrop, density, blurRadius, renderScale, source, refracted, material, appearance, programs, materialPreset, materialDark, glassDiffusion)
    }
    val colorManagement = remember(view) { { nativeGlassNeedsColorManagement(view) } }
    val headroom = remember(view) { { nativeGlassDisplayHeadroom(view) } }
    renderer.presentationDarkFraction = darkFraction.coerceIn(0f, 1f)
    renderer.configureAtlasLayers(atlasProducer, atlasBacking, colorManagement, headroom, graphicsContext)
    DisposableEffect(renderer, active) {
        // Keep shaders/layers across endpoints, but never reuse an old capture when a new
        // transition starts after scrolling, changing pages, or updating the backdrop.
        if (active) renderer.invalidateRecording()
        onDispose { }
    }
    DisposableEffect(renderer) {
        onDispose { renderer.release() }
    }
    return renderer
}

/** Fixed-size source/effect layers shared by the player sheet and home control morphs. */
internal class PlayerSheetGlassMorphRenderer(
    private val backdrop: Backdrop,
    private val density: Density,
    blurRadius: Dp,
    private val renderScale: Float,
    private val source: GraphicsLayer,
    private val refracted: GraphicsLayer,
    private val material: GraphicsLayer,
    private val appearance: GlassAppearance,
    programs: LiquidMenuShaderPrograms? = null,
    private val materialPreset: NavigationGlassMaterial? = null,
    private val materialDark: Boolean = false,
    /** 材质页「扩散度」滑块，见 [rememberPlayerSheetGlassMorphRenderer] 的说明。 */
    private val glassDiffusion: Float = MeloXSettingsRuntime.glassDiffusion,
) {
    // 🔴 2026-12-07（对齐 meilox：AGSL RuntimeShader / 离屏渲染器全部 lazy）：
    //   原为饿汉式 —— 渲染器一构造就编译 `TransitionRefractionShader` / `TransitionHighlightShader`
    //   / `NavigationShadowLiftShader`（+ 建 RenderEffect 链），这发生在**组合期**。
    //   meilox 用 `lazy(NONE)`：只有真正走到绘制分支才编译 ⇒
    //     · 不使用折射的档（毛玻璃 reduceTransparency / 无 backdrop）完全不付这笔编译；
    //     · 液态档的首次编译落在**第一帧 draw**，与 `prepare()` 的热身配合后可提前付掉。
    //   行为等价（首次使用点才分配），仅把一次性成本从构造挪到使用。
    private val sharedPrograms = programs
    private val shaderDelegate = lazy(LazyThreadSafetyMode.NONE) {
        if (isRuntimeShaderSupported() && appearance.usesRefraction) programs?.refraction ?: RuntimeShader(TransitionRefractionShader) else null
    }
    private val shader by shaderDelegate
    private val highlightDelegate = lazy(LazyThreadSafetyMode.NONE) {
        if (isRuntimeShaderSupported()) programs?.highlight ?: RuntimeShader(TransitionHighlightShader) else null
    }
    private val highlight by highlightDelegate
    private val highlightPaint by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = highlight }
    }
    private val highlightBlender: NativeVibrantColorMatrixBlender? =
        if (Build.VERSION.SDK_INT >= 36) NativeVibrantColorMatrixBlender() else null
    private var sampledHighlight: Highlight? = null
    private var sampledHighlightAlpha = Float.NaN
    private val pressLight = PressHighlightRenderer()
    private val innerShadowsDelegate = lazy(LazyThreadSafetyMode.NONE) {
        NavigationInnerShadowRenderer(renderScale = renderScale)
    }
    private val innerShadows by innerShadowsDelegate
    private var nativeRecipe: NavigationMaterialRecipe? = null
    internal var presentationDarkFraction: Float = if (materialDark) 1f else 0f
    private var nativeRecipeDarkFraction = Float.NaN
    private var nativeRecipeDark = materialDark
    private var nativeRecipeTint: Color? = null
    private var nativeRecipeMultiplier = Float.NaN
    private val untintedRecipes = arrayOfNulls<NavigationMaterialRecipe>(10)
    private val dropShadow = NavigationDropShadowRenderer(
        renderScale = minOf(renderScale, 0.5f),
        cacheBlurResult = true,
        shadowRadius = materialPreset?.shadowRadius ?: 15.dp,
        shadowOffsetY = materialPreset?.shadowOffsetY ?: 8.dp,
        shadowAlpha = materialPreset?.let { if (materialDark) it.darkShadowAlpha else it.lightShadowAlpha } ?: 0.02f,
        useNativeProfile = true,
        nativeMaterial = materialPreset,
    )
    private val sourceDropShadowDelegate = lazy(LazyThreadSafetyMode.NONE) {
        NavigationDropShadowRenderer(
            renderScale = 0.5f,
            cacheBlurResult = true,
            useNativeProfile = true,
        )
    }
    private val sourceDropShadow by sourceDropShadowDelegate
    // 对齐 meilox：shadowLift 的 shader + RenderEffect 成对 lazy（见上方 lazy 化说明）。
    private val shadowLift by lazy(LazyThreadSafetyMode.NONE) {
        if (isRuntimeShaderSupported() && appearance.usesBackdrop) {
            RuntimeShader(NavigationShadowLiftShader).let {
                it to RenderEffect.createRuntimeShaderEffect(it, "content")
            }
        } else null
    }
    private val reusableOutlinePath = Path()
    private var materialWidth = 0
    private var materialHeight = 0
    private var recordedViewport: Rect? = null
    private val sourceColorEffect = if (appearance.usesBackdrop) {
        RenderEffect.createColorFilterEffect(
            ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.5f) }),
        )
    } else null
    private var sourceEffectRadius = blurRadius
    private var sourceUsesNativeMaterial = false
    private var sourceUsesNativeFilter = false
    private var sourceEffect = createSourceEffect(blurRadius)
    private val nativeFilterScope: BackdropEffectScopeImpl = MorphNativeFilterScope()
    private var atlasPasses: NativeGlassAtlasPasses? = null
    private var atlasProducer: GraphicsLayer? = null
    private var atlasBacking: GraphicsLayer? = null
    private var atlasInputActive = false
    private var atlasColorManagement: () -> Boolean = { false }
    private var atlasHeadroom: () -> Float = { 1f }

    internal fun configureAtlasLayers(producer: GraphicsLayer, backing: GraphicsLayer, colorManagement: () -> Boolean,
        headroom: () -> Float, graphicsContext: GraphicsContext) {
        if (atlasPasses == null) atlasPasses = NativeGlassAtlasPasses(graphicsContext)
        atlasProducer = producer
        atlasBacking = backing
        atlasColorManagement = colorManagement
        atlasHeadroom = headroom
    }

    private fun createSourceEffect(blurRadius: Dp): androidx.compose.ui.graphics.RenderEffect? {
        if (!appearance.usesBackdrop) return null
        if (sourceUsesNativeFilter) return null
        val color = sourceColorEffect.takeUnless { sourceUsesNativeMaterial }
        val blur = with(density) { blurRadius.toPx() } * renderScale
        return (if (blur > 0f) {
            if (color != null) RenderEffect.createBlurEffect(blur, blur, color, Shader.TileMode.CLAMP)
            else RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        } else color)?.asComposeRenderEffect()
    }

    internal fun drawDropShadow(scope: DrawScope, shape: Shape, bounds: Rect, alpha: Float) {
        val field: NativeGlassFilterField? = if (isRuntimeShaderSupported()) nativeMorphShadowField(shape) else null
        dropShadow.draw(scope, shape, bounds, alpha, field)
    }

    internal fun paintMaterial(scope: DrawScope, isDark: Boolean, material: NavigationGlassMaterial?, alpha: Float) {
        val index = (material?.ordinal ?: 4) * 2 + if (isDark) 1 else 0
        val recipe: NavigationMaterialRecipe = if (presentationDarkFraction > 0f && presentationDarkFraction < 1f)
            NavigationMaterialRecipe.resolve(presentationDarkFraction, material, glassDiffusion = glassDiffusion)
        else untintedRecipes[index]
            ?: NavigationMaterialRecipe.resolve(isDark, material, glassDiffusion = glassDiffusion)
                .also { untintedRecipes[index] = it }
        if (!innerShadows.paintMaterial(scope, recipe, alpha)) {
            scope.drawNavigationGlassMaterial(Color.Transparent, isDark, material = material, alpha = alpha)
        }
    }

    private fun resolveRecipe(isDark: Boolean, tint: Color?, multiplier: Float): NavigationMaterialRecipe {
        if (nativeRecipe == null || nativeRecipeDark != isDark || nativeRecipeDarkFraction != presentationDarkFraction || nativeRecipeTint != tint || nativeRecipeMultiplier != multiplier) {
            nativeRecipe = NavigationMaterialRecipe.resolve(
                presentationDarkFraction,
                materialPreset,
                materialTint = tint,
                alphaMultiplier = multiplier,
                glassDiffusion = glassDiffusion,
            )
            nativeRecipeDarkFraction = presentationDarkFraction
            nativeRecipeDark = isDark
            nativeRecipeTint = tint
            nativeRecipeMultiplier = multiplier
        }
        return requireNotNull(nativeRecipe)
    }

    /** Keep the recorded source and native shader objects while its material frost changes. */
    internal fun updateBlurRadius(blurRadius: Dp) {
        if (sourceEffectRadius == blurRadius) return
        sourceEffectRadius = blurRadius
        sourceEffect = createSourceEffect(blurRadius)
        source.renderEffect = sourceEffect
    }

    fun invalidateRecording() {
        recordedViewport = null
    }

    fun release() {
        // 对齐 meilox：lazy 化后只有**真正初始化过**（或外部传入了 programs）才需要解绑，
        // 否则读 `shader`/`highlight` 反而会把它们实例化一次（release 里编译 shader = 反优化）。
        if (isRuntimeShaderSupported() && (shaderDelegate.isInitialized() || sharedPrograms != null)) {
            shader?.let { bindLiquidMenuField(it, null) }
        }
        if (isRuntimeShaderSupported() && (highlightDelegate.isInitialized() || sharedPrograms != null)) {
            highlight?.let { bindLiquidMenuField(it, null) }
        }
        if (innerShadowsDelegate.isInitialized()) innerShadows.release()
        dropShadow.release()
        if (sourceDropShadowDelegate.isInitialized()) sourceDropShadow.release()
        nativeFilterScope.reset()
        atlasPasses?.release()
        atlasPasses = null
    }

    /**
     * 🔬 2026-12-08 R98（实验）：**只做「背景采样 + 模糊」**，不跑折射 / 高光 / 投影链。
     * 目的：验证「转场期轻材质」能不能既保住玻璃的模糊质感、又把 101ms 的液态折射成本砍掉。
     * ⚠ 观感必须真机判定。
     */
    fun drawBlurredBackdrop(
        scope: DrawScope,
        coordinates: LayoutCoordinates,
        viewport: Rect,
        hostOrigin: Offset,
        path: Path,
        tint: Color,
        blurPx: Float,
        target: GraphicsLayer,
        tintAlpha: Float = 0.16f,
    ) = with(scope) {
        if (viewport.isEmpty || path.isEmpty) return@with
        val bufferSize = IntSize(
            ceil(viewport.width * renderScale).toInt().coerceAtLeast(1),
            ceil(viewport.height * renderScale).toInt().coerceAtLeast(1),
        )
        val root = coordinates.findRootCoordinates()
        target.renderEffect = null
        target.clip = true
        target.record(this@PlayerSheetGlassMorphRenderer.density, layoutDirection, bufferSize) {
            withTransform({
                scale(renderScale, renderScale, Offset.Zero)
                translate(-viewport.left, -viewport.top)
            }) {
                val previousSize = drawContext.size
                drawContext.size = Size(root.size.width.toFloat(), root.size.height.toFloat())
                try {
                    with(backdrop) { drawBackdrop(this@PlayerSheetGlassMorphRenderer.density, root, null) }
                } finally {
                    drawContext.size = previousSize
                }
            }
        }
        target.renderEffect = RenderEffect.createBlurEffect(
            blurPx * renderScale,
            blurPx * renderScale,
            android.graphics.Shader.TileMode.CLAMP,
        ).asComposeRenderEffect()
        // 纹理坐标 = (root - viewport.topLeft) * renderScale；画布坐标 = host 坐标。
        clipPath(path) {
            withTransform({
                translate(-hostOrigin.x, -hostOrigin.y)
                translate(viewport.left, viewport.top)
                scale(1f / renderScale, 1f / renderScale, Offset.Zero)
            }) {
                drawLayer(target)
            }
        }
        drawPath(path, tint.copy(alpha = tintAlpha))
    }

    fun draw(
        scope: DrawScope,
        coordinates: LayoutCoordinates,
        viewport: Rect,
        origin: Offset,
        bounds: Rect,
        radius: Float,
        shape: Shape,
        tint: Color,
        highlightAlpha: Float,
        tintMultiplier: Float = 1.25f,
        refractionHeight: Dp = Dp.Unspecified,
        refractionAmount: Dp = Dp.Unspecified,
        /**
         * 🔬 R105（2026-12-08 用户构想）：折射强度系数 0..1。
         *
         * 只乘在 shader 的两个**位移量**上（`amount` / `outerAmount`）：
         *   · 1f = 原样（满折射，与静态迷你栏 `GlassSurface` 完全一致）；
         *   · 0f = 位移为 0 ⇒ 采样坐标不偏移 ⇒ 玻璃仍是真材质（tint/高光/边缘都在），
         *          但没有背景扭曲。**不是**换成纯色块，所以不会出现材质跳变。
         * 因为它是连续系数，转场里随 progress 线性衰减时不会产生任何硬切。
         */
        refractionStrength: Float = 1f,
        navigationOutline: Boolean = true,
        navigationMaterial: Boolean = false,
        dropShadowAlpha: Float = 0f,
        isDark: Boolean = false,
        sampleScale: Offset = Offset(1f, 1f),
        cornerRadii: Offset? = null,
        lensBounds: Rect? = null,
        secondaryLensBounds: Rect? = null,
        secondaryLensRadii: Offset? = null,
        lensSmoothing: Float = 0f,
        menuField: LiquidMenuFieldTexture? = null,
        pressHighlight: GlassPressHighlight? = null,
        pressHighlightBounds: Rect? = null,
        outlinePath: Path? = null,
        materialTint: Color? = null,
        materialPaint: (DrawScope.() -> Unit)? = null,
        shadowLiftProgress: Float = 1f,
        innerShadowProgress: Float = 1f,
        materialEffect: RenderEffect? = null,
        innerShadowBurnProgress: Float? = null,
        sourceFilterMaterial: NavigationGlassMaterial? = null,
        sourceFilterProgress: Float? = null,
        pressTint: Color? = null,
        pressClear: Boolean? = null,
        pressIsDark: Boolean? = null,
        additionalOptics: Boolean = false,
        sourceNativeMaterial: GlassMaterialSource? = null,
        materialReferenceSize: Size = Size.Unspecified,
        materialScale: Float = 1f,
    ) = with(scope) {
        if (bounds.isEmpty || viewport.isEmpty) return@with
        // A retained control changes its contour without becoming a panel material.
        val referenceSize = materialReferenceSize.takeIf {
            it.width.isFinite() && it.height.isFinite() && it.minDimension > 0f
        }
        val materialExtent = (referenceSize ?: bounds.size).minDimension / scope.density
        val opticalScale = if (referenceSize != null)
            materialScale.takeIf { it.isFinite() && it > 0f } ?: 1f else 1f
        val customOptics = refractionHeight.value.isFinite() || refractionAmount.value.isFinite()
        val nativeBackgroundFilter = isRuntimeShaderSupported() && navigationMaterial && appearance.usesBackdrop
        val usesNativeMaterial = navigationMaterial || materialEffect != null
        if (sourceUsesNativeMaterial != usesNativeMaterial || sourceUsesNativeFilter != nativeBackgroundFilter) {
            sourceUsesNativeMaterial = usesNativeMaterial
            sourceUsesNativeFilter = nativeBackgroundFilter
            sourceEffect = createSourceEffect(sourceEffectRadius)
            recordedViewport = null
        }
        val recipe: NavigationMaterialRecipe? = if (nativeBackgroundFilter && materialPaint == null) {
            val resolved: NavigationMaterialRecipe = resolveRecipe(isDark, materialTint, tintMultiplier)
            if (referenceSize != null) resolved.forMinimumDimension(materialExtent) else resolved
        } else null
        val completeNativeMaterial = nativeBackgroundFilter && !NativeGlassAtlasBackingCopy &&
            atlasProducer != null && atlasBacking != null &&
            (sourceNativeMaterial != null || (recipe != null && materialEffect == null))
        val targetRecipe = if (completeNativeMaterial) (recipe ?: resolveRecipe(isDark, materialTint, tintMultiplier)) else null
        val sourceRecipe = sourceNativeMaterial?.recipe
        val decoupleCompleteShadow = completeNativeMaterial &&
            targetRecipe?.hasTintMatrix() != true && sourceRecipe?.hasTintMatrix() != true
        // A player contour needs no menu/source-material blend. Use the same single
        // atlas/material program as GlassSurface, without packing raw/filtered copies.
        val directNativeMaterial = completeNativeMaterial && referenceSize != null &&
            !customOptics && !additionalOptics && sourceNativeMaterial == null &&
            sourceFilterProgress == null && lensBounds == null && secondaryLensBounds == null &&
            cornerRadii == null && menuField == null && pressHighlight == null
        val recordedLayoutDirection = layoutDirection
        val path = outlinePath ?: reusableOutlinePath.apply {
            rewind()
            when (val outline = shape.createOutline(bounds.size, layoutDirection, this@with)) {
                is Outline.Rectangle -> addRect(outline.rect)
                is Outline.Rounded -> addRoundRect(outline.roundRect)
                is Outline.Generic -> addPath(outline.path)
            }
            translate(bounds.topLeft)
        }
        val sourceOffset = origin - viewport.topLeft
        val effectScale = Offset(sampleScale.x * renderScale, sampleScale.y * renderScale)
        val effectOffset = sourceOffset * renderScale
        // ★ 2026-12-04 修降采样「透错」：
        //   `source` 层的录制尺寸是 `bufferSize = viewport * renderScale`（见上方
        //   `source.record(... size = bufferSize)`）——**不含 sampleScale**。所以 source
        //   纹理空间里，`bounds` 左上角的像素坐标就是 `(sourceOffset + bounds.topLeft) *
        //   renderScale`，**不能再乘 sampleScale**。
        //   原实现多乘了一个 sampleScale（0.5）⇒ 采样原点只走到实际位置的一半 ⇒ 从
        //   source 里裁到的是**另一块区域** ⇒ 面板内容整块错位（用户 12-03 真机判定的
        //   「透错」：深色面板 + 右下角一坨无关亮斑）。
        //   `sampleScale` 只该作用在**输出端**（`outputSize` / `coordinateScale`），
        //   让最终消费纹理变小以省填充率；不该污染 source 采样原点。
        //   ⚠ sampleScale=1f 时本式与旧式数值完全相等 ⇒ 默认路径零影响。
        val effectOrigin = Offset(
            (sourceOffset.x + bounds.left) * renderScale,
            (sourceOffset.y + bounds.top) * renderScale,
        )
        val contourField = referenceSize != null || cornerRadii != null || secondaryLensBounds != null || menuField != null
        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        fun fieldAdapter(scale: Offset, offset: Offset, fieldOrigin: Offset): NativeGlassFilterField {
            val primary = lensBounds ?: bounds
            val secondary = secondaryLensBounds ?: primary
            if (directNativeMaterial) {
                return NativeGlassFilterField(NativeDefaultFieldShader) { program ->
                    program.setFloatUniform("size", bounds.width * scale.x, bounds.height * scale.y)
                    val corner = radius * minOf(scale.x, scale.y)
                    program.setFloatUniform("cornerRadii", corner, corner, corner, corner)
                }
            }
            return NativeGlassFilterField(MorphGlassFieldShader) { program ->
                program.setFloatUniform("nativeFieldOrigin", fieldOrigin.x, fieldOrigin.y)
                program.setFloatUniform("center", offset.x + primary.center.x * scale.x, offset.y + primary.center.y * scale.y)
                program.setFloatUniform("halfSize", primary.width * scale.x * .5f, primary.height * scale.y * .5f)
                program.setFloatUniform("cornerRadii", (cornerRadii?.x ?: radius) * scale.x, (cornerRadii?.y ?: radius) * scale.y)
                program.setFloatUniform("secondaryEnabled", if (secondaryLensBounds == null) 0f else 1f)
                program.setFloatUniform("secondaryCenter", offset.x + secondary.center.x * scale.x, offset.y + secondary.center.y * scale.y)
                program.setFloatUniform("secondaryHalfSize", secondary.width * scale.x * .5f, secondary.height * scale.y * .5f)
                program.setFloatUniform("secondaryRadii", (secondaryLensRadii?.x ?: radius) * scale.x, (secondaryLensRadii?.y ?: radius) * scale.y)
                program.setFloatUniform("smoothing", lensSmoothing * minOf(scale.x, scale.y))
                bindLiquidMenuField(program, menuField, scale, offset)
            }
        }
        val filterField: NativeGlassFilterField? =
            if (isRuntimeShaderSupported() && contourField) fieldAdapter(effectScale, effectOffset, effectOrigin) else null
        val edgeField: NativeGlassFilterField? =
            if (isRuntimeShaderSupported() && contourField) fieldAdapter(Offset(1f, 1f), Offset.Zero, bounds.topLeft) else null
        val progress = sourceFilterProgress?.coerceIn(0f, 1f) ?: 1f
        if (!completeNativeMaterial) {
            if (dropShadowAlpha > 0f) drawDropShadow(this, shape, bounds, dropShadowAlpha)
        } else if (decoupleCompleteShadow) {
            if (sourceRecipe != null && secondaryLensBounds != null && 1f - progress > 0f) {
                val originalExtent = sourceNativeMaterial.minimumDimension.takeIf { it.isFinite() }
                    ?: secondaryLensBounds.size.minDimension / scope.density
                val sourceProfile = navigationNativeShadowProfile(originalExtent, sourceFilterMaterial)
                if (sourceProfile.radius > 0f && sourceProfile.opacity > 0f) {
                    val radii = secondaryLensRadii ?: Offset(radius, radius)
                    val sourceShape = androidx.compose.foundation.shape.RoundedCornerShape(minOf(radii.x, radii.y))
                    val canvas = drawContext.canvas.nativeCanvas
                    val save = canvas.save()
                    try {
                        canvas.clipOutPath(path.asAndroidPath())
                        sourceDropShadow.draw(this, sourceShape, secondaryLensBounds, 1f - progress, null, sourceProfile)
                    } finally {
                        canvas.restoreToCount(save)
                    }
                }
            }
            if (dropShadowAlpha > 0f) {
                val targetProfile = navigationNativeShadowProfile(materialExtent, materialPreset)
                dropShadow.draw(this, shape, bounds, dropShadowAlpha, edgeField, profileOverride = targetProfile)
            }
        }
        if (appearance.usesBackdrop && recordedViewport != viewport) {
            val bufferSize = IntSize(
                ceil(viewport.width * renderScale).toInt(),
                ceil(viewport.height * renderScale).toInt(),
            )
            // The source display list contains the entire page. Its logical size alone
            // does not clip that list: bound both offscreen passes to the capture band.
            source.clip = true
            refracted.clip = true
            source.renderEffect = sourceEffect
            val root = coordinates.findRootCoordinates()
            source.record(
                density = this@PlayerSheetGlassMorphRenderer.density,
                layoutDirection = recordedLayoutDirection,
                size = bufferSize,
            ) {
                withTransform({
                    scale(renderScale, renderScale, Offset.Zero)
                    translate(-viewport.left, -viewport.top)
                }) {
                    // CanvasBackdrop also reads DrawScope.size. Record in root coordinates
                    // so its base fill and every LayerBackdrop cover the same capture band.
                    val previousSize = drawContext.size
                    drawContext.size = Size(root.size.width.toFloat(), root.size.height.toFloat())
                    try {
                        if (backdrop is ViewportBackdrop) {
                            with(backdrop) { drawViewport(this@PlayerSheetGlassMorphRenderer.density, root, viewport) }
                        } else {
                            with(backdrop) { drawBackdrop(this@PlayerSheetGlassMorphRenderer.density, root, null) }
                        }
                    } finally {
                        drawContext.size = previousSize
                    }
                }
            }
            refracted.record(
                density = this@PlayerSheetGlassMorphRenderer.density,
                layoutDirection = recordedLayoutDirection,
                size = bufferSize,
            ) { drawLayer(source) }
            recordedViewport = viewport
        }
        val clearFraction = if (sourceFilterProgress == null) {
            if (materialPreset == NavigationGlassMaterial.Clear) 1f else 0f
        } else if (sourceFilterMaterial == NavigationGlassMaterial.Clear) 1f - sourceFilterProgress else 0f
        val geometry: NavigationGlassGeometryProfile = if (sourceFilterProgress == null)
            navigationGlassGeometryProfile(materialExtent, materialPreset)
        else navigationGlassMorphProfile(materialExtent, sourceFilterMaterial, materialPreset, sourceFilterProgress)
        // 🔬 R105（2026-12-08 用户构想）：**native 路径**的折射强度 = profile 的
        //   `innerAmount` / `outerAmount`（位移量）。乘一个 0..1 的连续系数即可线性削弱：
        //     · 1f = 原样，与静态迷你栏 `GlassSurface` 完全一致；
        //     · 0f = 位移归零，但 blur / 高光 / 边缘 / 阴影 / tint **全部保留**
        //       ⇒ 仍是真材质，不是纯色块，不会出现被否掉的「材质跳变」。
        //   ⚠ 只动这两个 amount，`innerHeight`/`outerHeight`/`captureScale` 不动，
        //     避免折射区域的边界形状变化。
        val refractionStrengthClamped = refractionStrength.coerceIn(0f, 1f)
        val opticsGeometry: NavigationGlassGeometryProfile =
            if (refractionStrengthClamped >= 1f) geometry
            else geometry.copy(
                innerAmount = geometry.innerAmount * refractionStrengthClamped,
                outerAmount = geometry.outerAmount * refractionStrengthClamped,
            )
        val directCompletion: NativeGlassCompletion? = if (directNativeMaterial) {
            NativeGlassCompletion(requireNotNull(recipe), isDark, clearFraction,
                darkFraction = presentationDarkFraction, edgeAlpha = innerShadowProgress,
                shadow = if (decoupleCompleteShadow) null else navigationNativeShadowProfile(materialExtent, materialPreset),
                shadowAlpha = dropShadowAlpha,
                outputSize = Size(bounds.width * sampleScale.x, bounds.height * sampleScale.y),
                outputDensity = scope.density * minOf(sampleScale.x, sampleScale.y) * opticalScale,
                textureScale = renderScale, highlightAlpha = highlightAlpha.coerceIn(0f, 1f))
        } else null
        val lensHeight = if (refractionHeight.value.isFinite()) with(scope) { refractionHeight.toPx() } else geometry.innerHeight * scope.density
        val lensAmount = if (refractionAmount.value.isFinite()) with(scope) { refractionAmount.toPx() } else geometry.innerAmount * scope.density
        val nativeBackgroundEffect = if (nativeBackgroundFilter) {
            val transformScale = minOf(sampleScale.x, sampleScale.y)
            (nativeFilterScope as MorphNativeFilterScope).configure(this, shape,
                Size(bounds.width * sampleScale.x * renderScale, bounds.height * sampleScale.y * renderScale),
                scope.density * transformScale * renderScale * opticalScale)
            nativeFilterScope.colorManagedNativeGlass = atlasColorManagement()
            nativeFilterScope.nativeGlassHeadroom = atlasHeadroom()
            nativeFilterScope.nativeGlassHardwareRendering = drawContext.canvas.nativeCanvas.isHardwareAccelerated
            nativeFilterScope.apply {
                nativeNavigationGlassFilter(
                    profile = opticsGeometry,
                    isDark = isDark,
                    darkFraction = presentationDarkFraction,
                    blurRadius = with(scope) { sourceEffectRadius.toPx() } * transformScale * renderScale * opticalScale,
                    // 🔬 R105c：强度归零后**同时关掉折射 pass**——否则位移虽为 0，
                    //   native 滤镜仍在执行整条折射链，帧率拿不到收益（实测 A/B 无差）。
                    //   `strength ≤ 0.02` 时视觉上已无折射 ⇒ 切 pass 不会产生可见跳变。
                    refractionEnabled = appearance.usesRefraction &&
                        (!customOptics || additionalOptics) &&
                        refractionStrengthClamped > 0.02f,
                    clear = sourceFilterProgress == null && materialPreset == NavigationGlassMaterial.Clear,
                    sourceOrigin = effectOrigin,
                    sourceSize = Size(viewport.width * renderScale, viewport.height * renderScale),
                    useAtlas = DefaultNativeGlassAtlas && atlasProducer != null && (!NativeGlassAtlasBackingCopy || atlasBacking != null),
                    field = filterField,
                    fillFraction = if (sourceFilterProgress != null && sourceFilterMaterial == NavigationGlassMaterial.Clear)
                        sourceFilterProgress else 1f,
                    outerOpacityMultiplier = if (sourceFilterProgress != null && sourceFilterMaterial == NavigationGlassMaterial.Clear)
                        sourceFilterProgress else 1f,
                    completion = directCompletion,
                )
            }
            nativeFilterScope.renderEffect?.asAndroidRenderEffect()
        } else null
        val mipAtlas: NativeGlassMipAtlas? =
            if (nativeBackgroundFilter) nativeFilterScope.materializedMipAtlas else null
        // 2026-12-03：glasmio-glass 已换成 meilox 的 fork 源码树（Glasmio-full）重编，
        //   `NativeGlassTwoRateOpticalStage` / `materializedOpticalStage` / `recordTwoRatePyramid`
        //   / `drawTwoRateConsumerInputs` 全部可用 ⇒ 解除 2026-11-25 的恒降级，启用双速率光学阶段。
        val opticalStage: NativeGlassTwoRateOpticalStage? =
            if (nativeBackgroundFilter) nativeFilterScope.materializedOpticalStage else null
        val atlasEffects = nativeFilterScope.materializedInputEffects.takeIf { nativeBackgroundFilter }.orEmpty()
        val passes: NativeGlassAtlasPasses? = atlasPasses
        val backing = atlasBacking
        var directConsumerSize = IntSize.Zero
        if ((mipAtlas != null || atlasEffects.isNotEmpty()) && passes != null && (!NativeGlassAtlasBackingCopy || backing != null)) {
            val atlasSize = requireNotNull(nativeFilterScope.effectTextureSize)
            val producer = if (mipAtlas != null && opticalStage != null) {
                passes.recordTwoRatePyramid(mipAtlas, opticalStage,
                    record = { layer, extent, draw ->
                        layer.record(density = this@PlayerSheetGlassMorphRenderer.density,
                            layoutDirection = recordedLayoutDirection, size = extent, block = draw)
                    }, sourceBlock = { drawLayer(source) },
                    sourceLayer = source, recordingScope = this)
                null
            } else if (mipAtlas != null) passes.recordPyramid(mipAtlas,
                record = { layer, extent, draw ->
                    layer.record(density = this@PlayerSheetGlassMorphRenderer.density,
                        layoutDirection = recordedLayoutDirection, size = extent, block = draw)
                }, sourceBlock = { drawLayer(source) },
                sourceLayer = source, recordingScope = this) else {
                var previous = source
                for (pass in passes.layers(atlasEffects)) {
                    val input = previous
                    pass.record(density = this@PlayerSheetGlassMorphRenderer.density,
                        layoutDirection = recordedLayoutDirection, size = atlasSize) { drawLayer(input) }
                    previous = pass
                }
                previous
            }
            if (NativeGlassAtlasBackingCopy && backing != null) {
                backing.clip = true
                backing.compositingStrategy = CompositingStrategy.Offscreen
                backing.renderEffect = null
                backing.record(density = this@PlayerSheetGlassMorphRenderer.density,
                    layoutDirection = recordedLayoutDirection, size = atlasSize) { drawLayer(requireNotNull(producer)) }
                refracted.record(density = this@PlayerSheetGlassMorphRenderer.density,
                    layoutDirection = recordedLayoutDirection, size = atlasSize) { drawLayer(backing) }
                directConsumerSize = atlasSize
            } else {
                val hardware = drawContext.canvas.nativeCanvas.isHardwareAccelerated
                val consumerSize = if (directNativeMaterial) {
                    val outputSize = requireNotNull(nativeFilterScope.materialOutputSize)
                    IntSize(maxOf(atlasSize.width, outputSize.width), maxOf(atlasSize.height, outputSize.height))
                } else atlasSize
                directConsumerSize = consumerSize
                // 降级点 ②（已恢复）：two-rate 启用时 consumer 也要走 withFullHardwareBacking。
                val finalInputSize = if (hardware && directNativeMaterial && Build.VERSION.SDK_INT >= 36 &&
                    ((mipAtlas != null && mipAtlas.textureStages.isNotEmpty()) || opticalStage != null)) {
                    consumerSize.withFullHardwareBacking()
                } else consumerSize
                refracted.record(density = this@PlayerSheetGlassMorphRenderer.density,
                    layoutDirection = recordedLayoutDirection, size = finalInputSize) {
                    if (opticalStage != null) passes.drawTwoRateConsumerInputs(this, opticalStage)
                    else drawLayer(requireNotNull(producer))
                }
            }
            atlasInputActive = true
        } else if (atlasInputActive) {
            refracted.record(density = this@PlayerSheetGlassMorphRenderer.density,
                layoutDirection = recordedLayoutDirection,
                size = IntSize(ceil(viewport.width * renderScale).toInt(), ceil(viewport.height * renderScale).toInt())) {
                drawLayer(source)
            }
            atlasInputActive = false
        }
        if (directNativeMaterial) {
            refracted.renderEffect = nativeBackgroundEffect?.asComposeRenderEffect()
            val outputOrigin = nativeFilterScope.materialOutputOrigin
            val clipW = (if (directConsumerSize.width > 0) directConsumerSize.width else refracted.size.width).toFloat()
            val clipH = (if (directConsumerSize.height > 0) directConsumerSize.height else refracted.size.height).toFloat()
            withTransform({
                translate(bounds.left - outputOrigin.x / sampleScale.x, bounds.top - outputOrigin.y / sampleScale.y)
                scale(1f / sampleScale.x, 1f / sampleScale.y, Offset.Zero)
            }) {
                clipRect(0f, 0f, clipW, clipH) {
                    drawLayer(refracted)
                }
            }
            return@with
        }
        // 对齐 meilox：delegated property 不能 smart-cast ⇒ 取局部引用再判空。
        // 只有真正需要折射（native 滤镜关闭 / 自定义光学）时才触碰 `shader`（lazy 首次实例化）。
        val shader: RuntimeShader? =
            if (!nativeBackgroundFilter || customOptics) this@PlayerSheetGlassMorphRenderer.shader else null
        val refractionEffect = if (isRuntimeShaderSupported() && shader != null) {
            val opticalBounds = lensBounds ?: bounds
            val sampleBounds = Rect(
                sourceOffset.x + opticalBounds.left * sampleScale.x,
                sourceOffset.y + opticalBounds.top * sampleScale.y,
                sourceOffset.x + opticalBounds.right * sampleScale.x,
                sourceOffset.y + opticalBounds.bottom * sampleScale.y,
            )
            shader.setFloatUniform("center", sampleBounds.center.x * renderScale, sampleBounds.center.y * renderScale)
            shader.setFloatUniform("halfSize", sampleBounds.width * renderScale / 2f, sampleBounds.height * renderScale / 2f)
            shader.setFloatUniform("radius", radius * minOf(sampleScale.x, sampleScale.y) * renderScale)
            shader.setFloatUniform("ellipticalCorners", if (cornerRadii != null) 1f else 0f)
            shader.setFloatUniform("cornerRadii",
                (cornerRadii?.x ?: radius) * sampleScale.x * renderScale,
                (cornerRadii?.y ?: radius) * sampleScale.y * renderScale,
            )
            shader.setFloatUniform("secondaryEnabled", if (secondaryLensBounds != null) 1f else 0f)
            val secondary = secondaryLensBounds ?: opticalBounds
            shader.setFloatUniform("secondaryCenter",
                (sourceOffset.x + secondary.center.x * sampleScale.x) * renderScale,
                (sourceOffset.y + secondary.center.y * sampleScale.y) * renderScale,
            )
            shader.setFloatUniform("secondaryHalfSize", secondary.width * sampleScale.x * renderScale / 2f, secondary.height * sampleScale.y * renderScale / 2f)
            shader.setFloatUniform("secondaryRadii", (secondaryLensRadii?.x ?: radius) * sampleScale.x * renderScale, (secondaryLensRadii?.y ?: radius) * sampleScale.y * renderScale)
            shader.setFloatUniform("smoothing", lensSmoothing * minOf(sampleScale.x, sampleScale.y) * renderScale)
            bindLiquidMenuField(shader, menuField,
                coordinateScale = Offset(sampleScale.x * renderScale, sampleScale.y * renderScale),
                coordinateOffset = sourceOffset * renderScale,
            )
            shader.setFloatUniform("sampleExtent", ceil(viewport.width * renderScale), ceil(viewport.height * renderScale))
            shader.setFloatUniform("drawingBounds",
                (sourceOffset.x + bounds.left * sampleScale.x) * renderScale - 1f,
                (sourceOffset.y + bounds.top * sampleScale.y) * renderScale - 1f,
                (sourceOffset.x + bounds.right * sampleScale.x) * renderScale + 1f,
                (sourceOffset.y + bounds.bottom * sampleScale.y) * renderScale + 1f,
            )
            shader.setFloatUniform("height", lensHeight * renderScale)
            // 🔬 R105：折射强度系数只作用于**位移量**。strength=0 时采样不偏移 ⇒
            //   材质（tint/高光/边缘/阴影）全部保留，只是没有背景扭曲。
            val strength = refractionStrength.coerceIn(0f, 1f)
            shader.setFloatUniform("amount", -lensAmount * renderScale * strength)
            shader.setFloatUniform("outerHeight", if (customOptics) 0f else geometry.outerHeight * scope.density * renderScale)
            shader.setFloatUniform("outerAmount", if (customOptics) 0f else geometry.outerAmount * scope.density * renderScale * strength)
            shader.setFloatUniform("refractionOpacity", .6f)
            shader.setFloatUniform("refractionEdgeWidth", scope.density * renderScale)
            shader.setFloatUniform("chromatic", if (customOptics) 1f else 0f)
            RenderEffect.createRuntimeShaderEffect(shader, "content")
        } else null
        val liftProgress = shadowLiftProgress.coerceIn(0f, 1f)
        val opticalEffect = if (nativeBackgroundEffect != null && refractionEffect != null)
            RenderEffect.createChainEffect(refractionEffect, nativeBackgroundEffect) else nativeBackgroundEffect ?: refractionEffect
        val shadowLiftPair =
            if (!usesNativeMaterial && navigationMaterial && !isDark) shadowLift else null
        val sampledEffect = if (isRuntimeShaderSupported() && shadowLiftPair != null && liftProgress > 0f) {
            shadowLiftPair.first.setFloatUniform("suppression", 1f - liftProgress)
            if (opticalEffect != null) RenderEffect.createChainEffect(shadowLiftPair.second, opticalEffect)
            else shadowLiftPair.second
        } else opticalEffect
        val highlightOpacity = highlightAlpha.coerceIn(0f, 1f)
        if (sampledHighlightAlpha != highlightOpacity) {
            sampledHighlight = Highlight(alpha = highlightOpacity, style = HighlightStyle.Default())
            sampledHighlightAlpha = highlightOpacity
        }
        val colorEffect = if (completeNativeMaterial) null else if (isRuntimeShaderSupported() && Build.VERSION.SDK_INT < 36 && nativeBackgroundFilter) {
            val edge = innerShadows.materialEffect(recipe ?: resolveRecipe(isDark, materialTint, tintMultiplier),
                alpha = if (materialEffect == null) 1f else 0f,
                minimumDimension = materialExtent,
                shape = shape, size = nativeFilterScope.size, density = nativeFilterScope,
                layoutDirection = layoutDirection, origin = effectOrigin, field = filterField,
                clearFraction = clearFraction, highlight = sampledHighlight,
                highlightClearFraction = clearFraction)
            if (materialEffect != null) RenderEffect.createChainEffect(edge, materialEffect) else edge
        } else materialEffect
        refracted.renderEffect = (if (colorEffect != null && sampledEffect != null)
            RenderEffect.createChainEffect(colorEffect, sampledEffect) else colorEffect ?: sampledEffect)?.asComposeRenderEffect()

        if (navigationOutline && !navigationMaterial) {
            val sideExpansion = 1.4.dp.toPx()
            withTransform({
                scale((bounds.width + sideExpansion) / bounds.width, 1f, bounds.center)
            }) {
                drawPath(path, Color(0xFF3F3F3F).copy(alpha = GlassBoxShadowAlpha))
            }
            drawPath(path, Color(0xFF6E6E6E).copy(alpha = GlassBoxShadowAlpha), style = Stroke(0.65.dp.toPx()))
        }
        // 对齐 meilox：completeNativeMaterial 时跳过高光（native material 自带边缘光学，
        // 再叠一层 highlight 是纯 GPU 开销）。同时避免触碰 lazy 的 `highlight`。
        val activeHighlight = if (!completeNativeMaterial) highlight else null
        if (isRuntimeShaderSupported() && activeHighlight != null) {
            val opticalHighlightBounds = lensBounds ?: bounds
            activeHighlight.setFloatUniform("center", opticalHighlightBounds.center.x, opticalHighlightBounds.center.y)
            activeHighlight.setFloatUniform("halfSize", opticalHighlightBounds.width / 2f, opticalHighlightBounds.height / 2f)
            activeHighlight.setFloatUniform("radius", radius)
            activeHighlight.setFloatUniform("ellipticalCorners", if (cornerRadii != null) 1f else 0f)
            activeHighlight.setFloatUniform("cornerRadii", cornerRadii?.x ?: radius, cornerRadii?.y ?: radius)
            activeHighlight.setFloatUniform("secondaryEnabled", if (secondaryLensBounds != null) 1f else 0f)
            val secondaryHighlight = secondaryLensBounds ?: opticalHighlightBounds
            activeHighlight.setFloatUniform("secondaryCenter", secondaryHighlight.center.x, secondaryHighlight.center.y)
            activeHighlight.setFloatUniform("secondaryHalfSize", secondaryHighlight.width / 2f, secondaryHighlight.height / 2f)
            activeHighlight.setFloatUniform("secondaryRadii", secondaryLensRadii?.x ?: radius, secondaryLensRadii?.y ?: radius)
            activeHighlight.setFloatUniform("smoothing", lensSmoothing)
            bindLiquidMenuField(activeHighlight, menuField)
            activeHighlight.setFloatUniform("opacity", highlightOpacity)
            activeHighlight.setFloatUniform("angle", 0f)
            activeHighlight.setFloatUniform("curvature", .75f)
            activeHighlight.setFloatUniform("height", scope.density)
        }
        // This rectangle anchors the light field; only the moving glass outline clips it.
        val lightBounds = pressHighlightBounds ?: bounds
        val glow = pressHighlight?.takeIf { it.glowProgress > 0f }
        val glowTint = pressTint ?: recipe?.tint
        val glowClear = pressClear ?: ((sourceFilterMaterial ?: materialPreset) == NavigationGlassMaterial.Clear)
        val glowDark = pressIsDark ?: isDark
        if (isRuntimeShaderSupported() && completeNativeMaterial) {
            fun Offset.sampled() = Offset(x * sampleScale.x, y * sampleScale.y)
            fun Size.sampled() = Size(width * sampleScale.x, height * sampleScale.y)
            // Materialize the explicit transition optics at their original texture raster.
            // Raw L0 remains in a separate region for the native exterior completion branch.
            val base = IntSize(ceil(viewport.width * renderScale).toInt(), ceil(viewport.height * renderScale).toInt())
            material.clip = true
            material.compositingStrategy = CompositingStrategy.Offscreen
            material.renderEffect = null
            material.record(this@PlayerSheetGlassMorphRenderer.density, recordedLayoutDirection, base) { drawLayer(refracted) }
            val sourceShadow: NativeGlassSourceShadow? = if (!decoupleCompleteShadow && sourceRecipe != null &&
                secondaryLensBounds != null && progress < 1f) {
                val originalExtent = sourceNativeMaterial.minimumDimension.takeIf { it.isFinite() }
                    ?: secondaryLensBounds.size.minDimension / scope.density
                NativeGlassSourceShadow(navigationNativeShadowProfile(originalExtent, sourceFilterMaterial),
                    Rect((secondaryLensBounds.topLeft - bounds.topLeft).sampled(), secondaryLensBounds.size.sampled()),
                    Offset((secondaryLensRadii?.x ?: radius) * sampleScale.x,
                        (secondaryLensRadii?.y ?: radius) * sampleScale.y), 1f - progress)
            } else null
            val resolvedTargetRecipe: NavigationMaterialRecipe = requireNotNull(targetRecipe)
            val completion: NativeGlassCompletion = NativeGlassCompletion(resolvedTargetRecipe, isDark, clearFraction, darkFraction = presentationDarkFraction,
                materialAlpha = if (sourceRecipe != null) progress else 1f,
                edgeAlpha = innerShadowProgress,
                shadow = if (decoupleCompleteShadow) null else navigationNativeShadowProfile(materialExtent, materialPreset),
                shadowAlpha = dropShadowAlpha,
                sourceRecipe = sourceRecipe, sourceAlpha = if (sourceRecipe != null) 1f - progress else 0f,
                outputSize = Size(bounds.width * sampleScale.x, bounds.height * sampleScale.y),
                outputDensity = scope.density * minOf(sampleScale.x, sampleScale.y) * opticalScale,
                textureScale = renderScale, highlightAlpha = highlightOpacity, sourceShadow = sourceShadow)
            val outLogical = requireNotNull(completion.outputSize)
            val outDensity = requireNotNull(completion.outputDensity)
            val tintGuard = if (resolvedTargetRecipe.hasTintMatrix() || sourceRecipe?.hasTintMatrix() == true)
                10f * outDensity + 1.5f else 0f
            val shadowRadius = max(completion.shadow?.radius ?: 0f, sourceShadow?.profile?.radius ?: 0f)
            val outGuard = ceil(max(max(.5333333333333333f * outDensity + 1f, tintGuard),
                navigationShadowSupport(shadowRadius, outDensity)))
            val targetOutW = ceil(outLogical.width + outGuard * 2f).toInt()
            val targetOutH = ceil(outLogical.height + outGuard * 2f).toInt()
            val sampleMinX = effectOrigin.x - outGuard * renderScale - 2f
            val sampleMinY = effectOrigin.y - outGuard * renderScale - 2f
            val sampleMaxX = effectOrigin.x + (outLogical.width + outGuard) * renderScale + 2f
            val sampleMaxY = effectOrigin.y + (outLogical.height + outGuard) * renderScale + 2f
            val cropLeft = floor(sampleMinX).toInt().coerceIn(0, (base.width - 1).coerceAtLeast(0))
            val cropTop = floor(sampleMinY).toInt().coerceIn(0, (base.height - 1).coerceAtLeast(0))
            val cropRight = ceil(sampleMaxX).toInt().coerceIn(cropLeft + 1, base.width)
            val cropBottom = ceil(sampleMaxY).toInt().coerceIn(cropTop + 1, base.height)
            val cropBase = IntSize(cropRight - cropLeft, cropBottom - cropTop)
            val cropOrigin = Offset(cropLeft.toFloat(), cropTop.toFloat())
            val cw = cropBase.width
            val ch = cropBase.height
            // Match meilox's packed completion layout: retain raw and filtered
            // full-resolution regions and choose the smaller horizontal/vertical atlas.
            val horizOptRect = IntRect(cw + 2, 0, cw * 2 + 2, ch)
            val vertOptRect = IntRect(0, ch + 2, cw, ch * 2 + 2)
            val horizArea = maxOf(horizOptRect.right, targetOutW).toLong() * maxOf(ch, targetOutH)
            val vertArea = maxOf(cw, targetOutW).toLong() * maxOf(vertOptRect.bottom, targetOutH)
            val optRect = if (horizArea <= vertArea) horizOptRect else vertOptRect
            val storageSize = IntSize(maxOf(cw, optRect.right), maxOf(ch, optRect.bottom))
            val shiftedOrigin = effectOrigin - cropOrigin
            val completedEffect = nativeFilterScope.completeNativeFilteredGlass(cropBase, null, isDark,
                materialPreset, 1f, origin = shiftedOrigin, field = filterField, completion = completion,
                filteredIsNativeRaw = true, opticalRect = optRect, storageSize = storageSize)
            val outputOrigin = nativeFilterScope.materialOutputOrigin
            val outputSize = requireNotNull(nativeFilterScope.materialOutputSize)
            val packedSize = IntSize(maxOf(storageSize.width, outputSize.width), maxOf(storageSize.height, outputSize.height))
            val finalInputSize = if (Build.VERSION.SDK_INT >= 36 && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                packedSize.withFullHardwareBacking()
            } else packedSize
            val completed = requireNotNull(atlasBacking)
            completed.clip = true
            completed.compositingStrategy = CompositingStrategy.Offscreen
            completed.renderEffect = (if (isRuntimeShaderSupported() && Build.VERSION.SDK_INT < 36 && glow != null) {
                val sourceBounds = Rect(outputOrigin + (lightBounds.topLeft - bounds.topLeft).sampled(),
                    lightBounds.size.sampled())
                RenderEffect.createChainEffect(pressLight.effect(glow.glowProgress,
                    sourceBounds.topLeft + Offset(sourceBounds.width * glow.position.x, sourceBounds.height * glow.position.y),
                    sourceBounds, scope.density * minOf(sampleScale.x, sampleScale.y), glowDark, glowTint, glowClear,
                    glow.dissipationProgress), completedEffect)
            } else completedEffect).asComposeRenderEffect()
            completed.record(this@PlayerSheetGlassMorphRenderer.density, recordedLayoutDirection, finalInputSize) {
                clipRect(0f, 0f, cw.toFloat(), ch.toFloat()) {
                    withTransform({ translate(-cropOrigin.x, -cropOrigin.y) }) {
                        drawLayer(source)
                    }
                }
                // The completion shader addresses this same optical rectangle.
                withTransform({ translate(optRect.left.toFloat(), optRect.top.toFloat()) }) {
                    clipRect(0f, 0f, cw.toFloat(), ch.toFloat()) {
                        withTransform({ translate(-cropOrigin.x, -cropOrigin.y) }) {
                            drawLayer(material)
                        }
                    }
                }
            }
            withTransform({
                translate(bounds.left - outputOrigin.x / sampleScale.x, bounds.top - outputOrigin.y / sampleScale.y)
                scale(1f / sampleScale.x, 1f / sampleScale.y, Offset.Zero)
            }) {
                // Keep both sampled regions available while bounding the filter's otherwise
                // unbounded output; this is a consumer rectangle, never a shape clip.
                clipRect(0f, 0f, packedSize.width.toFloat(), packedSize.height.toFloat()) { drawLayer(completed) }
            }
            if (Build.VERSION.SDK_INT >= 36 && glow != null) {
                clipGlassShape(bounds, radius, shape, path) {
                    inset(bounds.left, bounds.top, size.width - bounds.right, size.height - bounds.bottom) {
                        val sourceBounds = lightBounds.translate(-bounds.topLeft)
                        pressLight.draw(this, glow.glowProgress,
                            sourceBounds.topLeft + Offset(sourceBounds.width * glow.position.x, sourceBounds.height * glow.position.y),
                            sourceBounds = sourceBounds, clampPosition = pressHighlightBounds == null,
                            isDark = glowDark, tint = glowTint, clear = glowClear, dissipationProgress = glow.dissipationProgress)
                    }
                }
            }
            return@with
        }
        val useNavigationMaterial = nativeBackgroundFilter
        var materialOrigin = Offset.Zero
        if (useNavigationMaterial) {
            val nativeSize = size
            // The material has no filter of its own. Its guarded source/effect layers
            // keep the full optical capture; only the final compositing target is cropped.
            // Integer texel origins preserve the original raster and bilinear sample grid.
            materialOrigin = Offset(
                floor((sourceOffset.x + bounds.left) * renderScale) - 1f,
                floor((sourceOffset.y + bounds.top) * renderScale) - 1f,
            )
            // Reserve the stable endpoint host on the first frame, avoiding repeated
            // allocations while the opening droplet grows through the size buckets.
            val requiredWidth = maxOf(
                (ceil((sourceOffset.x + bounds.right) * renderScale) + 1f - materialOrigin.x).toInt(),
                ceil(nativeSize.width * renderScale).toInt() + 3,
            )
            val requiredHeight = maxOf(
                (ceil((sourceOffset.y + bounds.bottom) * renderScale) + 1f - materialOrigin.y).toInt(),
                ceil(nativeSize.height * renderScale).toInt() + 3,
            )
            materialWidth = maxOf(materialWidth, (requiredWidth + 63) / 64 * 64)
            materialHeight = maxOf(materialHeight, (requiredHeight + 63) / 64 * 64)
            val bufferSize = IntSize(materialWidth, materialHeight)
            material.clip = true
            material.compositingStrategy = CompositingStrategy.Offscreen
            material.record(
                density = this@PlayerSheetGlassMorphRenderer.density,
                layoutDirection = recordedLayoutDirection,
                size = bufferSize,
            ) {
                // Material pixels map to (local + sourceOffset) * renderScale - origin.
                withTransform({
                    translate(-materialOrigin.x, -materialOrigin.y)
                    scale(renderScale, renderScale, Offset.Zero)
                    translate(sourceOffset.x, sourceOffset.y)
                }) {
                    val previousSize = drawContext.size
                    drawContext.size = nativeSize
                    try {
                        withTransform({
                            scale(1f / sampleScale.x, 1f / sampleScale.y, Offset.Zero)
                            translate(-sourceOffset.x, -sourceOffset.y)
                            scale(1f / renderScale, 1f / renderScale, Offset.Zero)
                        }) { drawLayer(refracted) }
                        inset(bounds.left, bounds.top, size.width - bounds.right, size.height - bounds.bottom) {
                            if (materialPaint != null) materialPaint()
                            else if (recipe == null) drawNavigationGlassMaterial(tint, isDark, tintMultiplier, materialPreset, materialTint)
                        }
                        if (recipe != null) {
                            innerShadows.drawMaterial(this, shape, recipe, bounds, isDark, alpha = innerShadowProgress,
                                field = edgeField, clearFraction = clearFraction)
                        } else innerShadows.drawEdges(this, shape, bounds, isDark, alpha = innerShadowProgress,
                            field = edgeField, clearFraction = clearFraction)
                    } finally {
                        drawContext.size = previousSize
                    }
                }
            }
            material.renderEffect = if (isRuntimeShaderSupported() && Build.VERSION.SDK_INT < 36 && glow != null) {
                val sourceBounds = Rect(
                    (lightBounds.topLeft + sourceOffset) * renderScale - materialOrigin,
                    lightBounds.size * renderScale,
                )
                pressLight.effect(
                    glow.glowProgress,
                    sourceBounds.topLeft + Offset(sourceBounds.width * glow.position.x, sourceBounds.height * glow.position.y),
                    sourceBounds, scope.density * renderScale, glowDark, glowTint, glowClear,
                    glow.dissipationProgress,
                ).asComposeRenderEffect()
            } else null
        } else {
            clipGlassShape(bounds, radius, shape, path) {
                if (appearance.usesBackdrop) {
                    withTransform({
                        scale(1f / sampleScale.x, 1f / sampleScale.y, Offset.Zero)
                        translate(-sourceOffset.x, -sourceOffset.y)
                        scale(1f / renderScale, 1f / renderScale, Offset.Zero)
                    }) { drawLayer(refracted) }
                }
                if (materialPaint != null) {
                    inset(bounds.left, bounds.top, size.width - bounds.right, size.height - bounds.bottom) {
                        materialPaint()
                    }
                } else {
                    drawRect(
                        tint.copy(
                            alpha = if (appearance.reduceTransparency) 1f
                                else (tint.alpha * tintMultiplier).coerceIn(0f, 1f),
                        ),
                        topLeft = bounds.topLeft,
                        size = bounds.size,
                    )
                }
            }
        }
        clipGlassShape(bounds, radius, shape, path) {
            if (useNavigationMaterial) {
                withTransform({
                    translate(
                        materialOrigin.x / renderScale - sourceOffset.x,
                        materialOrigin.y / renderScale - sourceOffset.y,
                    )
                    scale(1f / renderScale, 1f / renderScale, Offset.Zero)
                }) { drawLayer(material) }
            }
            if (Build.VERSION.SDK_INT >= 36 && highlightOpacity > 0f) {
                val canvas = drawContext.canvas.nativeCanvas
                val blender = highlightBlender
                if (canvas.isHardwareAccelerated && blender != null) {
                    blender.prepareHighlight(clearFraction)
                    highlightPaint.xfermode = blender.shader
                    canvas.drawPath(path.asAndroidPath(), highlightPaint)
                }
            }
            if (Build.VERSION.SDK_INT >= 36 && glow != null) {
                inset(bounds.left, bounds.top, size.width - bounds.right, size.height - bounds.bottom) {
                    val source = lightBounds.translate(-bounds.topLeft)
                    pressLight.draw(
                        this,
                        glow.glowProgress,
                        source.topLeft + Offset(
                            source.width * glow.position.x,
                            source.height * glow.position.y,
                        ),
                        sourceBounds = source,
                        clampPosition = pressHighlightBounds == null,
                        isDark = glowDark,
                        tint = glowTint,
                        clear = glowClear,
                        dissipationProgress = glow.dissipationProgress,
                    )
                }
            }
        }
    }

}

/** Reuse the standard native material graph over a morph's viewport-coordinate source. */
private class MorphNativeFilterScope : BackdropEffectScopeImpl() {
    // Keep meilox's actual runtime choice: its app-owned renderer also disables this
    // optional stage. The packed optical layout above is active on every supported path.
    override val supportsTwoRateNativeOpticalStage: Boolean get() = true
    override val supportsNativeGlassHardwareLinearSampling: Boolean get() = true
    override var shape: Shape = RectangleShape

    fun configure(scope: DrawScope, shape: Shape, size: Size, density: Float) {
        this.shape = shape
        this.size = size
        this.density = density
        fontScale = scope.fontScale
        layoutDirection = scope.layoutDirection
    }
}

private const val LiquidMorphFieldShader = NativeGlassSdfFunctions + """
uniform shader smoothedField;
uniform float smoothedFieldEnabled;
uniform float2 fieldCoordinateScale;
uniform float2 fieldCoordinateOffset;
uniform float fieldDistanceScale;
uniform float2 fieldGradientScale;
uniform float2 fieldExtent;
// QuartzCore supercircle_sdf_sampler (24A434, 0x1c39c8dd0).
// Oversized radii are intentional during overrounding; the native builder's
// curvature terms handle them before the two fields are combined.
float3 roundedFieldGradient(float2 point, float2 origin, float2 extent, float2 radii) {
    // Match GlassSurface's boundary normal, including along straight edges.
    return nativeGlassRoundedField(point - origin, extent, radii, 0.0);
}
float3 liquidAnalyticFieldGradient(float2 point) {
    float3 a = roundedFieldGradient(point, center, halfSize, cornerRadii);
    if (secondaryEnabled < 0.5) return a;
    float3 b = roundedFieldGradient(point, secondaryCenter, secondaryHalfSize, secondaryRadii);
    // QuartzCore SDFUnion, iOS 24A434, 0x1c39e27d0: only opposing
    // unit gradients widen the polynomial union between the two skins.
    float k = smoothing * clamp(0.5 - 0.5 * dot(a.yz, b.yz), 0.0, 1.0);
    if (k <= 0.000001) return a.x < b.x ? a : b;
    float h = clamp(0.5 + 0.5 * (a.x - b.x) / k, 0.0, 1.0);
    return float3(mix(a.x, b.x, h) - k * h * (1.0 - h), mix(a.yz, b.yz, h));
}
float3 liquidFieldGradient(float2 point) {
    if (smoothedFieldEnabled > 0.5) {
        float2 pixel = point * fieldCoordinateScale + fieldCoordinateOffset;
        // The Gaussian grid covers a narrow skin band. Clamping its exterior distance
        // would extend the native key strip across the remaining consumer rectangle.
        if (pixel.x >= 0.5 && pixel.y >= 0.5 &&
            pixel.x <= fieldExtent.x - 0.5 && pixel.y <= fieldExtent.y - 0.5) {
            float3 field = smoothedField.eval(pixel).rgb;
            return field * float3(fieldDistanceScale, fieldGradientScale);
        }
    }
    return liquidAnalyticFieldGradient(point);
}

"""

private const val MorphGlassFieldShader = """
uniform float2 nativeFieldOrigin;
uniform float2 center;
uniform float2 halfSize;
uniform float2 cornerRadii;
uniform float secondaryEnabled;
uniform float2 secondaryCenter;
uniform float2 secondaryHalfSize;
uniform float2 secondaryRadii;
uniform float smoothing;
$LiquidMorphFieldShader
float3 navigationGlassField(float2 point) { return liquidFieldGradient(point + nativeFieldOrigin); }
float navigationGlassShadowDistance(float2 point) { return liquidAnalyticFieldGradient(point + nativeFieldOrigin).x; }
"""

/** A contour's conservative capture bounds are not its physical shadow silhouette. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun nativeMorphShadowField(shape: Shape): NativeGlassFilterField? {
    val contour = shape as? LiquidMenuContour ?: return null
    return NativeGlassFilterField(MorphGlassFieldShader) { shader ->
        val primary = contour.incoming
        val secondary = contour.outgoing ?: primary
        shader.setFloatUniform("nativeFieldOrigin", 0f, 0f)
        shader.setFloatUniform("center", primary.center.x, primary.center.y)
        shader.setFloatUniform("halfSize", primary.width * .5f, primary.height * .5f)
        shader.setFloatUniform("cornerRadii", contour.incomingRadii.x, contour.incomingRadii.y)
        shader.setFloatUniform("secondaryEnabled", if (contour.outgoing == null) 0f else 1f)
        shader.setFloatUniform("secondaryCenter", secondary.center.x, secondary.center.y)
        shader.setFloatUniform("secondaryHalfSize", secondary.width * .5f, secondary.height * .5f)
        shader.setFloatUniform("secondaryRadii", contour.outgoingRadii.x, contour.outgoingRadii.y)
        shader.setFloatUniform("smoothing", contour.smoothing)
        // Exterior shadows need an unbounded distance field beyond the skin's sampled band.
        bindLiquidMenuField(shader, null)
    }
}

private const val TransitionRefractionShader = NativeGlassRefractionFunctions + """
uniform shader content;
uniform float2 sampleExtent;
uniform float4 drawingBounds;
uniform float2 center;
uniform float2 halfSize;
uniform float radius;
uniform float2 cornerRadii;
uniform float ellipticalCorners;
uniform float secondaryEnabled;
uniform float2 secondaryCenter;
uniform float2 secondaryHalfSize;
uniform float2 secondaryRadii;
uniform float smoothing;
uniform float height;
uniform float amount;
uniform float outerHeight;
uniform float outerAmount;
uniform float refractionOpacity;
uniform float refractionEdgeWidth;
uniform float chromatic;

float2 safeNormal(float2 v) { return v / max(length(v), 0.0001); }

$LiquidMorphFieldShader

half4 sampleContent(float2 coord) {
    return content.eval(clamp(coord, float2(0.5), sampleExtent - float2(0.5)));
}
half4 nativeGlassSample(float2 coord, float blurRadius) { return sampleContent(coord); }
""" + NativeGlassSpectralFunctions + CustomGlassChromaticFunctions + """

half4 main(float2 coord) {
    if (ellipticalCorners > 0.5 && (coord.x < drawingBounds.x || coord.y < drawingBounds.y ||
        coord.x > drawingBounds.z || coord.y > drawingBounds.w)) return half4(0.0);
    if (height <= 0.0 || amount == 0.0) return sampleContent(coord);
    float2 p = coord - center;
    float3 liquid = nativeGlassRoundedField(p, halfSize, float2(radius), 0.0);
    if (ellipticalCorners > 0.5) {
        liquid = liquidFieldGradient(coord);
    }
    float sd = liquid.x;
    if (secondaryEnabled < 0.5 && (abs(p.x) > halfSize.x + 1.0 || abs(p.y) > halfSize.y + 1.0)) return half4(0.0);
    if (-sd >= max(height, outerHeight)) return sampleContent(coord);
    float d = nativeGlassDisplacement(sd, 1.0 / height, amount);
    float2 grad = liquid.yz;
    float2 refracted = coord + d * grad;
    half4 result = sampleContent(refracted);
    if (chromatic > 0.5) result = nativeGlassAberrate(refracted,
        customGlassChromaticVector(d * grad, p, halfSize), 0.0);
    if (outerHeight > 0.0 && outerAmount != 0.0 && refractionOpacity > 0.0) {
        float outerDistance = nativeGlassDisplacement(sd, 1.0 / outerHeight, outerAmount);
        half4 outer = sampleContent(coord + outerDistance * grad);
        result = mix(result, outer, half(nativeGlassRefractionWeight(sd, -refractionEdgeWidth, 0.0, refractionOpacity)));
    }
    return result;
}
"""

// The same native CASDF strip used by live surfaces, evaluated on the retained contour.
private const val TransitionHighlightShader = """
uniform float2 center;
uniform float2 halfSize;
uniform float radius;
uniform float2 cornerRadii;
uniform float ellipticalCorners;
uniform float secondaryEnabled;
uniform float2 secondaryCenter;
uniform float2 secondaryHalfSize;
uniform float2 secondaryRadii;
uniform float smoothing;
uniform float opacity;
uniform float angle;
uniform float curvature;
uniform float height;
$LiquidMorphFieldShader
""" + NativeGlassEdgeFunctions + NativeCasdfHighlightMaskFunctions + """
half4 main(float2 coord) {
    float3 field = ellipticalCorners > .5 ? liquidFieldGradient(coord)
        : nativeGlassRoundedField(coord - center, halfSize, float2(radius), 0.0);
    float mask = nativeCasdfHighlightCoverage(field.x, field.yz, height, angle, curvature) * opacity;
    return half4(0.0, 0.0, 0.0, mask);
}
"""
