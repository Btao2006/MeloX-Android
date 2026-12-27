package com.lladlam.melox.ui.settings

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberKyantLayerBackdrop
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import com.lladlam.melox.R
import com.lladlam.melox.ui.glass.LocalMeloXChromeFrosted
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.bottomGlassSurfaceColor
import com.lladlam.melox.ui.glass.glasmio.LocalGlasmioBackdrop
import com.lladlam.melox.ui.glass.meloXLiquidBottomBar
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import io.github.neoruaa.glasmio.core.DefaultGlassDiffusion
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.GlassColors
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.core.normalizeGlassDiffusion
import io.github.neoruaa.glasmio.glass.DampedDragAnimation
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.NativeControlLensStyle
import io.github.neoruaa.glasmio.glass.NavigationGlassMaterial
import io.github.neoruaa.glasmio.glass.awaitHorizontalControlGesture
import io.github.neoruaa.glasmio.glass.nativeControlLens
import io.github.neoruaa.glasmio.glass.render.backdrops.emptyBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.drawPlainBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 「材质」二级设置页（2026-12-12）。
 *
 * 取代原来外观页里**两个**控件：
 *   ① `SettingsBottomBarMaterial` 分段控件（底栏/迷你栏材质）
 *   ② `SettingsToggleRow(player_frosted_glass)` 毛玻璃开关
 *
 * 页面结构照 glasmio sample `LiquidGlassDemo.kt` 1:1 移植：
 *   · 顶部：两档液态滑块在「毛玻璃 ↔ 液态玻璃」之间切换；
 *   · 选中液态玻璃时，下方展开调节区：
 *       - 概览卡：`LiquidGlassPreviewCard` 完整移植 —— Apple Park 主图 + 三段图文
 *         **可上下滚动**，顶部浮着三个真实液态玻璃控件（实时看扩散度效果）；
 *       - 扩散度滑块：`LiquidGlassDiffusionSliderRow` 完整移植 —— 左清透图标 /
 *         右浑浊图标 + 玻璃拇指滑块（`nativeControlLens` 按压折射放大 + 三段吸附点）。
 *
 * ⚠ A 方案（用户 2026-12-12 拍板）：材质档与「其它玻璃面板」毛玻璃开关合并语义，
 *   写入口在 `MeloXSettingsPreferences.setBottomBarMaterial`，本页只调那一个入口。
 */
@Composable
internal fun MaterialSettings(context: Context) {
    val material = MeloXSettingsRuntime.bottomBarMaterial.material
    val liquid = material == MeloXBottomBarMaterial.Ios27
    // 扩散度状态在这里提升：概览卡的 GlassAppearance 与滑块同源，拖动时实时可见。
    var diffusion by remember { mutableFloatStateOf(MeloXSettingsRuntime.glassDiffusion) }

    MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                stringResource(R.string.settings_material),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            MaterialChoiceSlider(
                liquid = liquid,
                onLiquidChange = { nextLiquid ->
                    MeloXSettingsPreferences.setBottomBarMaterial(
                        context,
                        if (nextLiquid) MeloXBottomBarMaterial.Ios27
                        else MeloXBottomBarMaterial.Frosted,
                    )
                },
            )
        }
    }

    // ★ 2026-12-12（用户口径）：概览区在毛玻璃档**不消失**，只把材质换成毛玻璃，
    //   方便直接对比两种材质的观感。
    // ★★ 2026-12-12 第二轮（用户：「给毛玻璃也正常加载模糊调节模块」）：
    //   同一根滑杆在**两档都常驻**，只是驱动的量不同 ——
    //     · 液态档 → `glassDiffusion`（镜头扩散度，原样不动）；
    //     · 毛玻璃档 → 底栏那套毛玻璃的「透明 ↔ 色调」档位：
    //       同时改 blur 半径与涂层 alpha（换算在 `MeloXBackdropComponents` 里，
    //       `frostedGlassBlurRadius` / `frostedGlassAlphaScale`）。
    //   ⛔ 不要改成两套滑杆 / 两个 pref：用户要的是「同一个调节模块，两档都能用」。
    // ★★ 2026-12-12 第三轮（用户：「把毛玻璃底栏的透明度接入设置，不然只有概览区才生效」）：
    //   ⇒ 这里**不再自己算 blur**，只把档位传下去；真正的底栏 / 迷你栏 / 导航胶囊
    //     在 `meloXLiquidBottomBar` 里默认读 `MeloXSettingsRuntime.glassDiffusion`，
    //     所以松手落盘后整机所有毛玻璃面一起变。概览卡传当前值只是为了让拖拽期实时预览。
    // 🔴 2026-12-12（用户：「毛玻璃有时候的效果没有记忆，一退出，就重置了」）
    //   兜底落盘：松手时的 `onCommit` 万一没跑到（手势被父级滚动截走 / 页面被系统回收），
    //   离开本页时再同步写一次。`rememberUpdatedState` 保证 onDispose 里读到的是最新值，
    //   ⛔ 不要直接闭包捕获 `diffusion`（dispose 时拿到的是首次组合的旧值）。
    val latestDiffusion by rememberUpdatedState(diffusion)
    DisposableEffect(Unit) {
        onDispose {
            if (latestDiffusion != MeloXSettingsRuntime.glassDiffusion) {
                MeloXSettingsPreferences.setFloat(
                    context,
                    "player_glass_diffusion",
                    latestDiffusion,
                    sync = true,
                )
            }
        }
    }
    Column {
        Spacer(Modifier.height(12.dp))
        LiquidGlassPreviewCard(diffusion = diffusion, frosted = !liquid)
        Spacer(Modifier.height(12.dp))
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
            LiquidGlassDiffusionSliderRow(
                // 液态档叫 Diffusion（镜头扩散度），毛玻璃档叫 Blur（模糊半径）——
                // 同一个控件、同一个 pref，只是驱动的量不同。
                title = stringResource(
                    if (liquid) R.string.settings_glass_diffusion else R.string.settings_glass_blur,
                ),
                diffusion = diffusion,
                // 拖动期只更新内存状态（概览卡实时变），⛔ 不每帧写 SharedPreferences：
                // 每帧 apply 会让 `MeloXSettingsRuntime` 跟着变 ⇒ 整页（含镜头采样）重算，
                // 用户报的「滑条一直抽搐」就是这么来的。
                onDiffusion = { diffusion = it },
                // 松手 / 点两端图标 / 吸附到默认档时才落盘。
                onCommit = {
                    // sync = true：同步落盘，退出 App 也不丢（见 setFloat 的说明）。
                    MeloXSettingsPreferences.setFloat(
                        context,
                        "player_glass_diffusion",
                        it,
                        sync = true,
                    )
                },
            )
        }
        // 🔴 2026-12-13（用户：「统一软件内所有渐进模糊，全部换成首页那种」+
        //   「把 sonify 的毛玻璃（关液态玻璃）的顶部普通模糊搬过来，应用范围跟现在的
        //   渐进模糊一致，最后选项放在材质页，跟毛玻璃和液态玻璃滑条一样，放在他们下面」）：
        //   第三组 = 顶栏玻璃带的模糊形态。控件与第一组「材质」同款（`GlasmioSegmentedControl`，
        //   浅/深色、轨道、指示块全由 `LocalGlassColors` 决定，⛔ 不自己画）。
        Spacer(Modifier.height(12.dp))
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    stringResource(R.string.settings_top_blur),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                TopBlurStyleSlider(
                    style = MeloXSettingsRuntime.topBlurStyle,
                    onStyleChange = { MeloXSettingsPreferences.setTopBlurStyle(context, it) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/* ------------------------------------------------------------------------------------------
 * 顶栏模糊形态分段控件（渐进模糊 ↔ 普通模糊）
 *
 * 🔴 与 `MaterialChoiceSlider` 同款控件、同一条录制/镜头路径 —— 只是 items 换成
 *   `MeloXTopBlurStyle`。落盘走 `setTopBlurStyle`（同步 commit，见其注释）。
 * ⚠ 两档的**实际渲染**只在 `MeloXProgressiveHeader.meloXTopFadeBackdrop` 一处分派
 *   （glasmio 背板；首页/二级页/sonify 页全走它）。2026-12-13 起 sonify 自写那套
 *   已删除 ⇒ 全工程只有这一份实现，本页只负责写档位，⛔ 不要在这里另写模糊。
 * ------------------------------------------------------------------------------------------ */
@Composable
private fun TopBlurStyleSlider(
    style: MeloXTopBlurStyle,
    onStyleChange: (MeloXTopBlurStyle) -> Unit,
) {
    val progressiveLabel = stringResource(R.string.settings_top_blur_progressive)
    val plainLabel = stringResource(R.string.settings_top_blur_plain)
    GlasmioSegmentedControl(
        items = remember(progressiveLabel, plainLabel) {
            listOf(
                MeloXTopBlurStyle.Progressive to progressiveLabel,
                MeloXTopBlurStyle.Plain to plainLabel,
            )
        },
        selected = style,
        onSelected = onStyleChange,
        modifier = Modifier.fillMaxWidth(),
        height = 40.dp,
    )
}

/* ------------------------------------------------------------------------------------------
 * 两档材质滑块（毛玻璃 ↔ 液态玻璃）
 *
 * 🔴🔴 2026-12-12（用户明令：「切换滑块使用 glasmio 的 segmented control，不要使用其他的。
 *   不要搞错浅色和深色，你现在的版本按住就是深色模式的，反了」）
 *   ⇒ **整块换成库里的 `GlasmioSegmentedControl`**，⛔ 不再自己画轨道/指示块/文字。
 *   之前手写版的问题正是自绘带来的：
 *     · 指示块静止态/按压态两套分支，自己判断 `colors.isDark` 选白或 #636366；
 *     · 没有库内的 label 录制层（`tabsBackdrop`），镜头里没有抬升的文字面；
 *     · 没有 `DampedDragAnimation` 的按压弹簧与速度继承。
 *   官方控件的浅/深色、轨道色、文字色全部由 `LocalGlassColors`（主题根 provide）决定
 *   ⇒ 浅色模式就是浅色，不会出现「浅色里冒出深色」。
 * ------------------------------------------------------------------------------------------ */
@Composable
private fun MaterialChoiceSlider(
    liquid: Boolean,
    onLiquidChange: (Boolean) -> Unit,
) {
    val frostedLabel = stringResource(R.string.settings_bottom_material_frosted)
    val liquidLabel = stringResource(R.string.settings_material_liquid_glass)
    // 🔴🔴 2026-12-12（用户：「一长按，液态水珠材质，出现异常黑色（在深色模式就是白的）」）
    //   指示块走 glasmio 的 **tab 路径**：胶囊体色 = idle 色彩矩阵 · 背板采样
    //   （`NativeControlLens.kt` 里 `body = lensIdleRowN · straight`），**不是** `restingColor`。
    //   浅色矩阵三行都带 -0.2 的负偏移 ⇒ 采样为 0（空背板）时算出来正好是黑；
    //   深色矩阵负偏移只有 -0.07 ⇒ 同一份空采样在深色下反而偏白（用户现象完全对上）。
    //
    //   空采样的来源：库侧读的是 glasmio 自己的 `LocalGlassBackdrop`，而这个页面以前
    //   只 provide 了 MeloX 自封装的 `LocalGlasmioBackdrop` ⇒ 库侧一直是默认空背板。
    //   ⇒ 已在 `MeloXSettingsDetailActivity` 把录好页面底色的那份背板同时 provide 给
    //     `LocalGlassBackdrop` / `LocalBlurBackdrop`，这里直接吃页面背板即可，
    //     ⛔ 不要再套一层小尺寸 `GlasmioBackdropHost`（采样范围反而更小、还会多一层 FBO）。
    GlasmioSegmentedControl(
        items = remember(frostedLabel, liquidLabel) {
            listOf(false to frostedLabel, true to liquidLabel)
        },
        selected = liquid,
        onSelected = onLiquidChange,
        modifier = Modifier.fillMaxWidth(),
        height = 40.dp,
    )
}

/* ------------------------------------------------------------------------------------------
 * 概览卡（移植 glasmio sample `LiquidGlassPreviewCard`）
 *
 * - 照片 + 文字放在 `sampledContent`，三个玻璃控件放在 `overlayContent`；
 *   `GlasmioBackdropHost` 自己录一份背板，玻璃控件采样的就是这张照片
 *   （⛔ 不能把控件放进 `sampledContent`，否则背板会采样到自身）。
 * - 内容**可上下滚动**（Apple Park 主图 + 三段图文），与 sample 一致。
 * - 未搬 sample 的 OakRidge 彩蛋（下拉揭示 Moof / Clarus 卡）：那是 sample 的趣味
 *   交互，不属于本页「调节扩散度时看效果」的职责。
 * ------------------------------------------------------------------------------------------ */
@Composable
private fun LiquidGlassPreviewCard(diffusion: Float, frosted: Boolean) {
    val isDark = isMeloXDarkTheme()
    val glassColors = remember(isDark) { defaultGlassColors(isDark) }
    val cardBackground = if (isDark) Color(0xFF1C1C1E) else Color.White
    val appearance = remember(diffusion, frosted) {
        if (frosted) {
            // 毛玻璃档：采样背板 + 模糊、无折射（同 `MeloxMiniFrostedGlassScope` 口径）。
            GlassAppearance(liquidGlassEnabled = false, reduceTransparency = false)
        } else {
            GlassAppearance(
                liquidGlassEnabled = true,
                reduceTransparency = false,
                glassDiffusion = diffusion,
            )
        }
    }
    val scrollState = rememberScrollState()
    // 🔴🔴 2026-12-12（用户：「不能直接引用底栏的吗，毛玻璃档的底栏」）
    //   毛玻璃档**直接复用底栏那一套**，不再在设置页里另造：
    //     底栏 `Modifier.meloXLiquidBottomBar(...)` 在 `meloXChromeFrosted()` 为 true 时走
    //       `drawBackdrop(backdrop, shape) { blur(8.dp.toPx()) }` + `onDrawSurface { drawRect(surfaceColor) }`
    //     —— 也就是「采样背板 + 8dp 真模糊 + 底栏同款涂层」，这就是底栏毛玻璃档本身。
    //   ⇒ 这里只负责**给它一份概览卡自己的背板**：`rememberLayerBackdrop()` 录下照片 + 文字，
    //     通过 `backdropOverride` 传进去。修饰符顺序要注意：`layerBackdrop` 录的是**自身内容**，
    //     `.background()` 必须写在它**内侧**才录得进去（写在外侧 = 空背板，之前踩过一次）。
    val kyantBackdrop = rememberKyantLayerBackdrop()
    CompositionLocalProvider(
        LocalGlassColors provides glassColors,
        LocalGlassAppearance provides appearance,
        LocalMeloXChromeFrosted provides frosted,
    ) {
        GlasmioBackdropHost(
            modifier = Modifier
                .fillMaxWidth()
                .height(296.dp)
                .clip(ContinuousRoundedRectangle(28.dp))
                .background(cardBackground),
            sampledContent = { _ ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (frosted) Modifier.kyantLayerBackdrop(kyantBackdrop) else Modifier,
                        )
                        .background(cardBackground),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.glass_preview_apple_park),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(232.dp),
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(
                                stringResource(R.string.settings_material_preview_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = glassColors.content,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                stringResource(R.string.settings_material_preview_subtitle),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = glassColors.content,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                stringResource(R.string.settings_material_preview_body),
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                color = glassColors.secondaryContent,
                            )
                            Spacer(Modifier.height(20.dp))
                            AppleParkPreviewSection(
                                title = stringResource(R.string.settings_material_preview_architecture),
                                description = stringResource(R.string.settings_material_preview_architecture_desc),
                                imageResId = R.drawable.glass_preview_architecture,
                                aspectRatio = 1616f / 1080f,
                                contentColor = glassColors.content,
                                secondaryColor = glassColors.secondaryContent,
                            )
                            Spacer(Modifier.height(20.dp))
                            AppleParkPreviewSection(
                                title = stringResource(R.string.settings_material_preview_pond),
                                description = stringResource(R.string.settings_material_preview_pond_desc),
                                imageResId = R.drawable.glass_preview_pond,
                                aspectRatio = 1620f / 1080f,
                                contentColor = glassColors.content,
                                secondaryColor = glassColors.secondaryContent,
                            )
                            Spacer(Modifier.height(20.dp))
                            AppleParkPreviewSection(
                                title = stringResource(R.string.settings_material_preview_rainbow),
                                description = stringResource(R.string.settings_material_preview_rainbow_desc),
                                imageResId = R.drawable.glass_preview_rainbow,
                                aspectRatio = 1614f / 1803f,
                                contentColor = glassColors.content,
                                secondaryColor = glassColors.secondaryContent,
                                scaleCropBleed = true,
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            },
            overlayContent = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PreviewGlassContainer(
                        frosted = frosted,
                        frostedDiffusion = diffusion,
                        kyantBackdrop = kyantBackdrop,
                        shape = Capsule(),
                        modifier = Modifier.height(42.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MeloXSymbolIcon(
                                MeloXSymbol.Share,
                                Modifier.size(18.dp),
                                glassColors.content,
                                iconSize = 18.sp,
                            )
                            MeloXSymbolIcon(
                                MeloXSymbol.Ellipsis,
                                Modifier.size(18.dp),
                                glassColors.content,
                                iconSize = 18.sp,
                            )
                        }
                    }
                    PreviewGlassContainer(
                        frosted = frosted,
                        frostedDiffusion = diffusion,
                        kyantBackdrop = kyantBackdrop,
                        shape = CircleShape,
                        modifier = Modifier.size(42.dp),
                    ) {
                        CopyGlyph(
                            tint = glassColors.content,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    PreviewGlassContainer(
                        frosted = frosted,
                        frostedDiffusion = diffusion,
                        kyantBackdrop = kyantBackdrop,
                        shape = Capsule(),
                        modifier = Modifier.weight(1f).height(42.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MeloXSymbolIcon(
                                MeloXSymbol.Search,
                                Modifier.size(16.dp),
                                glassColors.content,
                                iconSize = 16.sp,
                            )
                            Text(
                                stringResource(R.string.settings_material_preview_search),
                                color = glassColors.content,
                                fontSize = 17.sp,
                            )
                        }
                    }
                }
            },
        )
    }
}

/**
 * 概览卡里的玻璃浮层控件（液态档 / 毛玻璃档两种引擎）。
 *
 * 液态档 = glasmio `GlassSurface`（液态镜头，与改动前一致）。
 *
 * 毛玻璃档 = **直接复用底栏毛玻璃档那一套**：`Modifier.meloXLiquidBottomBar` 在
 *   `meloXChromeFrosted() == true` 时走的分支
 *     `drawBackdrop(backdrop, shape) { blur(8.dp.toPx()) }` + `onDrawSurface { drawRect(surfaceColor) }`
 *   （见 `MeloXBackdropComponents.kt` 里 frosted 分支），背板用调用方传进来的概览卡背板
 *   （照片 + 文字，由 `rememberLayerBackdrop` 录制）。
 *
 * ⛔ 不要在这里另写 drawBackdrop/blur 的参数：底栏的涂层、无 highlight/shadow
 *    都是调过的，各写一套必然和底栏观感不一致（用户 2026-12-12：「不能直接引用底栏的吗」）。
 *    ⇒ 「透明 ↔ 色调」档位只经 `frostedDiffusion` 传给底栏修饰符（默认跟随全局设置），
 *      本页传当前值是为了拖拽期实时预览，其它调用点一个字都不改。
 */
@Composable
private fun PreviewGlassContainer(
    frosted: Boolean,
    frostedDiffusion: Float,
    kyantBackdrop: LayerBackdrop,
    shape: Shape,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit,
) {
    if (frosted) {
        Box(
            modifier.meloXLiquidBottomBar(
                shape = shape,
                tint = Color.Transparent,
                surfaceColor = bottomGlassSurfaceColor(),
                frostedDiffusion = frostedDiffusion,
                backdropOverride = kyantBackdrop,
            ),
            contentAlignment = contentAlignment,
        ) { content() }
    } else {
        GlassSurface(
            modifier = modifier,
            shape = shape,
            material = NavigationGlassMaterial.RegularMedium,
            contentAlignment = contentAlignment,
            onClick = {},
        ) { content() }
    }
}

/** 概览卡内的一段图文（同 sample `AppleParkPreviewSection`）。 */
@Composable
private fun AppleParkPreviewSection(
    title: String,
    description: String,
    imageResId: Int,
    aspectRatio: Float,
    contentColor: Color,
    secondaryColor: Color,
    scaleCropBleed: Boolean = false,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = contentColor,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            description,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            color = secondaryColor,
        )
        Spacer(Modifier.height(10.dp))
        Image(
            painter = painterResource(imageResId),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(ContinuousRoundedRectangle(16.dp))
                .graphicsLayer {
                    if (scaleCropBleed) {
                        scaleX = 1.03f
                        scaleY = 1.03f
                    }
                },
        )
    }
}

/** 双矩形「复制」图标（同 sample `LiquidGlassGlyph(tinted = false)` 画法）。 */
@Composable
private fun CopyGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val pane = Size(size.width * .62f, size.height * .62f)
        val corner = CornerRadius(size.width * .16f, size.height * .16f)
        val stroke = Stroke(width = 1.4.dp.toPx())
        drawRoundRect(
            color = tint,
            topLeft = Offset(0f, 0f),
            size = pane,
            cornerRadius = corner,
            style = stroke,
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width - pane.width, size.height - pane.height),
            size = pane,
            cornerRadius = corner,
            style = stroke,
        )
    }
}

/* ------------------------------------------------------------------------------------------
 * 扩散度调节行 —— **glasmio sample `LiquidGlassDiffusionSliderRow` / `LiquidGlassDiffusionSlider`
 * 逐段移植**（2026-12-12 用户：「不要使用其他的」）。
 *
 * 与手写版的实质差别（也是「一划就变黑 / 一直抽搐」的两条根因）：
 *   ① 拇指的白色基底由 `onDrawSurface` 画在**同一个** `drawPlainBackdrop` 里；
 *      手写版没画基底 ⇒ 液态镜下只剩背板采样结果，浅色页面上就是一团黑。
 *   ② 按压 / 拖动走库里的 `DampedDragAnimation`（`pressProgress` + 速度继承），
 *      并且拖动全程用 `awaitHorizontalControlGesture` 判方向；手写版用裸 `Animatable`
 *      到指针事件里抢手势 ⇒ 帧间状态抖动（用户看到的「抽搐」）。
 * ------------------------------------------------------------------------------------------ */
@Composable
private fun LiquidGlassDiffusionSliderRow(
    title: String,
    diffusion: Float,
    onDiffusion: (Float) -> Unit,
    onCommit: (Float) -> Unit,
) {
    val colors = LocalGlassColors.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface

    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                title,
                fontSize = 13.sp,
                color = onSurface.copy(alpha = .48f),
            )
            Text(
                diffusionLabel(diffusion),
                fontSize = 13.sp,
                color = onSurface.copy(alpha = .58f),
            )
        }
        val row: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DiffusionEdgeButton(
                    tinted = false,
                    tint = colors.secondaryContent,
                    onClick = {
                        onDiffusion(0f)
                        onCommit(0f)
                    },
                )
                LiquidGlassDiffusionSlider(
                    value = diffusion,
                    onValueChange = onDiffusion,
                    onValueChangeEnd = onCommit,
                    modifier = Modifier.weight(1f),
                )
                DiffusionEdgeButton(
                    tinted = true,
                    tint = colors.secondaryContent,
                    onClick = {
                        onDiffusion(1f)
                        onCommit(1f)
                    },
                )
            }
        }
        // 同材质段控：拇指的液态镜采样的是页面背板（Activity 已把录好底色的
        // `LocalGlassBackdrop` provide 下来），⛔ 不再套小尺寸 host，否则采样区反而为空。
        row()
    }
}

/** 两端图标：清透 = 双线框；浑浊 = 实心块（同 sample `LiquidGlassGlyph`）。 */
@Composable
private fun DiffusionEdgeButton(
    tinted: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val w = size.width
            val h = size.height
            val pane = Size(w * .66f, h * .66f)
            val corner = CornerRadius(w * .18f, h * .18f)
            val stroke = Stroke(width = 1.5.dp.toPx())
            val backTopLeft = Offset(0f, 0f)
            val frontTopLeft = Offset(w - pane.width, h - pane.height)
            if (tinted) {
                drawRoundRect(tint.copy(alpha = .45f), backTopLeft, pane, corner)
                drawRoundRect(tint.copy(alpha = .88f), frontTopLeft, pane, corner)
            } else {
                drawRoundRect(tint.copy(alpha = .55f), backTopLeft, pane, corner, style = stroke)
                drawRoundRect(tint, frontTopLeft, pane, corner, style = stroke)
            }
        }
    }
}

/** 松手吸附：贴近库默认档（0.5）就精确吸到 0.5，同 sample `snapGlassDiffusionDetent`。 */
private fun snapGlassDiffusionDetent(value: Float): Float {
    val clamped = normalizeGlassDiffusion(value)
    return if (abs(clamped - DefaultGlassDiffusion) < .02f) DefaultGlassDiffusion else clamped
}

@Composable
private fun LiquidGlassDiffusionSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeEnd: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val appearance = LocalGlassAppearance.current
    val backdrop = LocalGlassBackdrop.current
    val light = !colors.isDark
    val track = (if (light) {
        Color(0xFF787878).copy(alpha = .20f)
    } else {
        Color(0xFF787880).copy(alpha = .36f)
    }).let {
        if (appearance.reduceTransparency) it.compositeOver(colors.elevatedBackground) else it
    }
    val detentColor = colors.secondaryContent.copy(alpha = .65f)
    val trackBackdrop = rememberLayerBackdrop()
    val currentValue by rememberUpdatedState(normalizeGlassDiffusion(value))
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    var dragValue by remember { mutableFloatStateOf(normalizeGlassDiffusion(value)) }
    var dragging by remember { mutableStateOf(false) }
    val displayedValue = if (dragging) dragValue else currentValue
    val updateValue by rememberUpdatedState<(Float) -> Unit> { next ->
        val target = snapGlassDiffusionDetent(next)
        val previous = if (dragging) dragValue else currentValue
        if (dragging) dragValue = target
        if (target != previous) currentOnValueChange(target)
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val trackWidth = constraints.maxWidth
        val thumbWidthPx = with(density) { 37.dp.toPx() }
        val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val scope = rememberCoroutineScope()
        val animation = remember(scope) {
            DampedDragAnimation(
                animationScope = scope,
                initialValue = currentValue,
                valueRange = 0f..1f,
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 1.5f,
                onDragStarted = {},
                onDragStopped = {},
                onDrag = { _, _ -> },
                lensStyle = NativeControlLensStyle.SliderThumb,
            )
        }
        val updateFromPosition by rememberUpdatedState<(Float) -> Unit> { x ->
            val fraction = ((x - thumbWidthPx / 2f) /
                (trackWidth - thumbWidthPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
            updateValue(if (ltr) fraction else 1f - fraction)
        }
        val thumbBackdrop = rememberCombinedBackdrop(backdrop, trackBackdrop)
        val thumbGlassModifier = remember(
            thumbBackdrop,
            animation,
            appearance,
            colors.isDark,
            colors.accent,
        ) {
            Modifier.drawPlainBackdrop(
                backdrop = if (appearance.usesRefraction) thumbBackdrop else emptyBackdrop(),
                shape = { Capsule() },
                effects = {
                    if (appearance.usesRefraction) {
                        nativeControlLens(
                            style = NativeControlLensStyle.SliderThumb,
                            liftProgress = animation.pressProgress,
                            isDark = colors.isDark,
                            tint = colors.accent,
                        )
                    }
                },
                onDrawSurface = {
                    if (!appearance.usesRefraction) {
                        drawRect(Color.White)
                        drawRoundRect(
                            color = Color.Black.copy(alpha = .12f),
                            cornerRadius = CornerRadius(size.height / 2f),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                },
            )
        }

        // 轨道下的三个吸附点（0 / 0.5 / 1），同 sample。
        Canvas(Modifier.fillMaxSize()) {
            val dotRadius = 1.5.dp.toPx()
            val dotY = size.height * .5f + 11.dp.toPx()
            val travel = (size.width - thumbWidthPx).coerceAtLeast(0f)
            listOf(0f, .5f, 1f).forEach { detent ->
                val f = if (ltr) detent else 1f - detent
                drawCircle(
                    color = detentColor,
                    radius = dotRadius,
                    center = Offset(thumbWidthPx * .5f + travel * f, dotY),
                )
            }
        }

        Box(
            Modifier
                .then(
                    if (appearance.usesRefraction) {
                        Modifier.layerBackdrop(trackBackdrop, reuseContent = true)
                    } else {
                        Modifier
                    },
                )
                .fillMaxWidth(),
        ) {
            Box(
                Modifier
                    .clip(Capsule())
                    .background(track)
                    .height(6.dp)
                    .fillMaxWidth(),
            )
        }

        Box(
            Modifier
                .graphicsLayer {
                    translationX = (trackWidth - size.width).coerceAtLeast(0f) *
                        displayedValue * if (ltr) 1f else -1f
                }
                .size(width = 37.dp, height = 24.dp)
                .layout { measurable, constraints ->
                    val restingW = constraints.maxWidth
                    val restingH = constraints.maxHeight
                    val progress = if (appearance.usesRefraction) animation.pressProgress else 0f
                    val width = (restingW * (1f + .55f * progress)).roundToInt().coerceAtLeast(1)
                    val height = (restingH * (1f + .55f * progress)).roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(restingW, restingH) {
                        placeable.place((restingW - width) / 2, (restingH - height) / 2)
                    }
                }
                .then(thumbGlassModifier),
        )

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(animation) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        animation.press()
                        try {
                            awaitHorizontalControlGesture(
                                down,
                                onTap = { up -> updateFromPosition(up.position.x) },
                                onDrag = { _, position, _ ->
                                    if (!dragging) {
                                        dragValue = currentValue
                                        dragging = true
                                    }
                                    updateFromPosition(position.x)
                                },
                            )
                        } finally {
                            val wasDragging = dragging
                            dragging = false
                            animation.release()
                            onValueChangeEnd(if (wasDragging) dragValue else currentValue)
                        }
                    }
                },
        )
    }
}

/** 扩散度文字：默认 / 清透 / 浑浊 / 百分比（同 sample `glassDiffusionLabel`）。 */
@Composable
private fun diffusionLabel(value: Float): String {
    val default = stringResource(R.string.settings_glass_diffusion_default)
    val clear = stringResource(R.string.settings_glass_diffusion_clear)
    val tinted = stringResource(R.string.settings_glass_diffusion_tinted)
    val d = normalizeGlassDiffusion(value)
    return when {
        abs(d - DefaultGlassDiffusion) < .025f -> default
        d <= .15f -> clear
        d >= .85f -> tinted
        else -> "${(d * 100f).roundToInt()}%"
    }
}
