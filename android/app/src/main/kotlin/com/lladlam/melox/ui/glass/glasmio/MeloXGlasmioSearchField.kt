package com.lladlam.melox.ui.glass.glasmio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.LocalGlassDimensions
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioIconButton

/**
 * 对齐 glasmio `GlasmioSearchBar` 的搜索框 —— 结构/材质 1:1（非激活 = 分段控件底色胶囊，
 * 激活 = [GlassSurface] 导航玻璃；尾部关闭键 300ms 横向展开）。
 *
 * 唯一的差异：**框内右侧加一个清除按钮**（用户：「给搜索框右边加一个 x，用来清空输入内容，
 * 仅在有文字时出现；点击搜索后不隐藏」）。glasmio 原版没有这个按钮，而它的
 * `GlasmioEditableTextField` 是 internal（app 模块拿不到），所以这里用 [BasicTextField]
 * 复刻同一套排版 / 字体 / 颜色 / 键盘行为，玻璃材质仍全部走 glasmio。
 *
 * 🔴 清除按钮的显隐只由 `query.text` 决定，与 `active` 无关 —— 提交搜索后输入框仍有文字，
 * 按钮必须留着（不能跟着关闭键一起收）。
 */
@Composable
fun MeloXGlasmioSearchField(
    query: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    active: Boolean,
    onActiveChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    placeholder: String,
    closeContentDescription: String,
    modifier: Modifier = Modifier,
    onSearch: (String) -> Unit = {},
    backdrop: Backdrop = LocalGlassBackdrop.current,
    style: GlassSurfaceStyle = GlassSurfaceStyle.Navigation,
    controlHeight: Dp = LocalGlassDimensions.current.controlHeight,
    searchIconSize: Dp = 22.dp,
    focusRequester: FocusRequester = remember { FocusRequester() },
    enabled: Boolean = true,
    /**
     * 右侧圆形关闭键是否显示。
     *
     * 默认跟随 [active]（glasmio 原版行为）；搜索页传
     * `searchActive || query.isNotBlank()` ⇒ **提交搜索后关闭键不消失**
     * （用户：「我要搜索后右边的圆 × 按钮一直存在，而不是搜索完就消失」）。
     */
    showCloseButton: Boolean = active,
    /**
     * 玻璃材质的驱动开关（与交互态的 [active] 解耦）。
     *
     * glasmio 原版只有「激活中」才画液态玻璃，提交搜索后回落到 `segmentedControlBackground`
     * 半透明轨道色 —— 结果页的搜索框因此看起来像"材质没加载"（用户实际反馈）。
     * 传 `true` 时不论是否聚焦都保持导航玻璃材质。
     */
    materialActive: Boolean = active,
    /**
     * 🔴 2026-12-12（用户：「点击搜索框，框先变灰再变回液态」）：
     *   true ⇒ 跳过材质 0→1 淡入，出场即液态。二级固定条是新组合出来的框，
     *   若走默认淡入会先显示纯色胶囊 300ms，看着像"变灰"。
     */
    materialInstant: Boolean = false,
    /**
     * 🔴 2026-12-11（用户：「搜索圆拉伸成搜索框」）：底栏那颗球 → 整条搜索框的展开进度。
     *   = 0 时这条框**还只有球那么大**，此时放大镜必须**居中**（和球里那颗一致），
     *   否则"球消失、冒出一根小框"的错觉就出来了；随进度增长放大镜滑到左边正常位置。
     */
    morphProgress: Float = 1f,
    clearContentDescription: String = closeContentDescription,
) {
    val colors = LocalGlassColors.current
    val focusManager = LocalFocusManager.current
    var hasFocus by remember { mutableStateOf(false) }
    val transitionProgress by animateFloatAsState(
        targetValue = if (materialActive && enabled) 1f else 0f,
        animationSpec = tween(GlassSearchTransitionMillis, easing = FastOutSlowInEasing),
        label = "meloxSearchMaterial",
    )
    // 二级框出场即液态：跳过 0→1 淡入，避免先显示纯色胶囊的"变灰"帧。
    val effectiveTransitionProgress = if (materialInstant && materialActive && enabled) 1f else transitionProgress

    Row(
        modifier = modifier.height(controlHeight).graphicsLayer { alpha = if (enabled) 1f else 0.45f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(controlHeight)
                .clickable(enabled = enabled, interactionSource = null, indication = null) {
                    onActiveChange(true)
                    focusRequester.requestFocus()
                },
        ) {
            // 非激活：glasmio 分段控件底色胶囊（纯色，不采样背景）。
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = 1f - effectiveTransitionProgress }
                    .background(colors.segmentedControlBackground, Capsule()),
            )
            // 激活：glasmio 导航玻璃（默认材质，不做 reduceTransparency 降级）。
            if (effectiveTransitionProgress > 0f) {
                GlassSurface(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = effectiveTransitionProgress },
                    backdrop = backdrop,
                    shape = Capsule(),
                    style = style,
                ) {}
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // p=0 ⇒ 框还只有球那么大：放大镜居中，和那颗球一模一样。
                // p=1 ⇒ 常规搜索框：放大镜贴在左内边距。
                val p = morphProgress.coerceIn(0f, 1f)
                val centered = ((maxWidth - searchIconSize) / 2).coerceAtLeast(0.dp)
                val startPad = centered + (11.dp - centered) * p
                // 🔴 2026-12-11（用户：「搜索框回去时，搜索二字立起来了」）：
                //   框收紧成球的过程中，输入区宽度趋近 0，占位文字「搜索」会被挤成
                //   「搜 / 索」上下两行 —— 就是那颗球里"立起来"的两个字。文字必须随
                //   进度先退场（球里只留放大镜）；占位符同时禁掉换行兜底。
                val textAlpha = ((p - 0.28f) / 0.30f).coerceIn(0f, 1f)
                // 🔴 2026-12-11（用户：「搜索框和搜索圆的交接不是很好，参考 glasmio」）：
                //   球的图标（28dp / ss16 / 18sp，与底栏那颗球逐像素同款）与长开后的
                //   常规放大镜交叉淡入 —— 交接那一帧图标不变形、不跳字号。
                val ballIconAlpha = (1f - p / 0.34f).coerceIn(0f, 1f)
                val barIconAlpha = ((p - 0.12f) / 0.30f).coerceIn(0f, 1f)
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(start = startPad, end = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(searchIconSize), contentAlignment = Alignment.Center) {
                        // 球态图标：与底栏 FloatingNavigationControl 里的搜索球完全同款。
                        SfIcon(
                            symbol = SfSymbol.Search,
                            contentDescription = null,
                            tint = colors.content,
                            size = 28.dp,
                            fontSize = 18.sp,
                            weight = FontWeight.Medium,
                            fitGlyphToBounds = false,
                            modifier = Modifier.graphicsLayer { alpha = ballIconAlpha },
                        )
                        // 框态图标：常规 22dp 放大镜。
                        SfIcon(
                            systemName = "magnifyingglass",
                            contentDescription = null,
                            size = searchIconSize,
                            tint = colors.content,
                            weight = FontWeight.Medium,
                            modifier = Modifier.graphicsLayer { alpha = barIconAlpha },
                        )
                    }
                Spacer(Modifier.width(4.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        // 框收紧时文字先退场（否则「搜索」会被挤成竖排两字）。
                        .graphicsLayer { alpha = textAlpha }
                        .focusRequester(focusRequester)
                        .onFocusChanged { state ->
                            hasFocus = state.isFocused
                            if (enabled && state.isFocused && !active) onActiveChange(true)
                        },
                    singleLine = true,
                    textStyle = IosTypography.body.copy(
                        color = colors.content,
                        fontWeight = FontWeight.Medium,
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (enabled) onSearch(query.text) }),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.text.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    style = IosTypography.body,
                                    color = colors.tertiaryContent,
                                    fontWeight = FontWeight.Medium,
                                    // 兜底：绝不换行。宽度再小也只是省略，不会竖排。
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                // 清除按钮：只有有文字才出现（与 active 无关，提交后保留）。
                // 🔴 用户三条微调：① 圆钮缩小 + 左移（贴近文字）；② x 加粗 + 圆角线；
                //   ③ 圆钮加透明度降对比。x 用 Canvas 画两条 StrokeCap.Round 线，
                //   端点距圆心严格相等 ⇒ 同心圆对称；SfIcon 字体图标做不到圆角线，故弃用。
                if (query.text.isNotEmpty()) {
                    // 同心圆对称：清除钮紧贴文字左缘（去掉间距），圆心与 x 严格同心；
                    // BasicTextField 为 weight(1f) 会自动让出宽度，不会与文字重叠。
                    Box(
                        Modifier
                            .size(19.dp)
                            .graphicsLayer { alpha = textAlpha }
                            .clip(CircleShape)
                            .background(colors.content.copy(alpha = 0.82f))
                            .clickable(interactionSource = null, indication = null) {
                                onQueryChange(TextFieldValue(""))
                            }
                            .semantics { contentDescription = clearContentDescription },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(19.dp)) {
                            val c = center
                            val r = 3.4.dp.toPx()
                            val w = 1.9.dp.toPx()
                            drawLine(colors.groupedBackground, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), strokeWidth = w, cap = StrokeCap.Round)
                            drawLine(colors.groupedBackground, Offset(c.x + r, c.y - r), Offset(c.x - r, c.y + r), strokeWidth = w, cap = StrokeCap.Round)
                        }
                    }
                }
                }
            }
        }

        // 🔴 2026-12-12 X 圆进出：宽度平滑 + 圆本身淡出缩放，两者分开。
        //   ⛔ AnimatedVisibility 的 shrink/expand 用矩形窗口裁剪 ⇒ 圆被切三边；
        //      fadeOut+scaleOut 不改宽度 ⇒ 退出结束那帧宽度骤降 ⇒ 输入框跳变。
        //   ✅ 这里宽度用 animateDpAsState 平滑收缩（输入框跟着平滑变宽，不跳），
        //      圆本身用 alpha+scale 淡出（绘制期，无矩形裁剪，不被切）。
        val closeVisible = showCloseButton && enabled
        val closeWidth by animateDpAsState(
            targetValue = if (closeVisible) 12.dp + controlHeight else 0.dp,
            animationSpec = tween(GlassSearchTransitionMillis, easing = FastOutSlowInEasing),
            label = "closeWidth",
        )
        val closeAlpha by animateFloatAsState(
            targetValue = if (closeVisible) 1f else 0f,
            animationSpec = tween(GlassSearchTransitionMillis),
            label = "closeAlpha",
        )
        if (closeWidth > 0.dp) {
            Row(
                Modifier.width(closeWidth),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier
                        .size(controlHeight)
                        .graphicsLayer {
                            alpha = closeAlpha
                            val s = 0.8f + 0.2f * closeAlpha
                            scaleX = s
                            scaleY = s
                        },
                ) {
                    GlasmioIconButton(
                        onClick = onClose,
                        modifier = Modifier.size(controlHeight),
                        backdrop = backdrop,
                        style = style,
                    ) {
                        // 关闭键的 x：放大 + 圆角粗线（SfIcon 字体图标做不到圆角线，改 Canvas）。
                        // 两条线端点距圆心严格相等 ⇒ 同心对称；线条 StrokeCap.Round ⇒ 圆角。
                        Canvas(
                            Modifier
                                .fillMaxSize()
                                .semantics { contentDescription = closeContentDescription },
                        ) {
                            val c = center
                            val r = 7.dp.toPx()
                            val w = 2.6.dp.toPx()
                            drawLine(colors.content, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), strokeWidth = w, cap = StrokeCap.Round)
                            drawLine(colors.content, Offset(c.x + r, c.y - r), Offset(c.x - r, c.y + r), strokeWidth = w, cap = StrokeCap.Round)
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(active, enabled) {
        if (active && enabled) focusRequester.requestFocus()
        else if (hasFocus) focusManager.clearFocus()
    }
    BackHandler(enabled = active && enabled, onBack = onClose)
}

private const val GlassSearchTransitionMillis = 300
