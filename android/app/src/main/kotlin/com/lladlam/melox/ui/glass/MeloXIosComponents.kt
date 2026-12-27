package com.lladlam.melox.ui.glass

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 🔴 2026-12-13（用户：「横屏模式隐藏标题（如居中的首页）」）：
 *
 * 横屏 + **关分屏**（meilox 连体布局：tab 胶囊栏已挪到顶部）时，根页面的**大标题**
 * （首页问候语 / 发现 / 音乐库 / 设置 / 搜索）不再绘制 —— 顶部已由 tab 栏接管，
 * 大标题只会多占一条高度。
 *
 * ⚠ 只作用于**无 navigation 的一级页顶栏**（二级页/登录页有返回键，标题是导航，不动）。
 * ⚠ 竖屏、横屏分屏逐像素不变。
 */
@Composable
fun meloXLandscapeHidesRootTitle(): Boolean {
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    return configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE &&
        !com.lladlam.melox.ui.settings.MeloXSettingsRuntime.splitScreenEnabled
}

/**
 * 根页面顶部留白（列表 `contentPadding.top`）。
 *
 * - 竖屏 / 横屏分屏：`statusBar + 18dp`（原有口径，逐像素不变）。
 * - 横屏关分屏：大标题不画 ⇒ 页面整体上移到顶部 tab 胶囊栏下沿 + 8dp
 *   （= statusBar + 8dp 上边距 + 44dp 栏高 + 8dp 间距）。
 */
@Composable
fun meloXRootPageTopInset(statusBarTop: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    if (meloXLandscapeHidesRootTitle()) statusBarTop + 60.dp else statusBarTop + 18.dp

/** iOS-style large-title/navigation header used by non-player screens. */
@Composable
fun MeloXIosTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    /**
     * 标题字号。默认 [MeloXTypography.largeTitle]（34sp）—— 一级页面用。
     *
     * 深层级页面（如扫码登录）标题较长且不是页面主角，34sp 会显得过大并挤压返回键，
     * 可降到 [MeloXTypography.title2]（22sp）。带默认值，已有调用点不受影响。
     */
    titleStyle: TextStyle = MeloXTypography.largeTitle,
    /**
     * 🔴 2026-11-15（渐进模糊折叠版）：大标题折叠进度 0..1。
     *
     * 非 null 时标题按 glasmio 原版参数做「滚走」动画：alpha 1→0、scale 1→0.96、
     * 以左缘为缩放原点，与顶栏小标题的淡入互补。仅绘制期（graphicsLayer），不触发文字重排版。
     * 为 null = 原行为（逐像素不变）。
     */
    collapseProgress: Float? = null,
) {
    val titleModifier = collapseProgress?.let { collapse ->
        Modifier
            .graphicsLayer {
                val c = collapse.coerceIn(0f, 1f)
                alpha = 1f - c
                val scale = 1f - .04f * c
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, .5f)
            }
            // 🔴 2026-11-16：1:1 对齐 glasmio 官方 IosPinnedListPage.kt:292-294
            //   （用户：「官方 glasmio 就是我想要的感觉」）。官方链顺序：
            //     .blur(6.dp * collapse).offset(y = -10.dp).padding(horizontal, vertical=6.dp)
            //   要点：
            //   ① offset 固定 -10.dp，**不随 collapse 移动** —— 之前写成
            //      -6dp + (-10dp×collapse)，标题在折叠/展开时上下移动 10dp，正是
            //      「下滑回来标题被切了还原一样」的观感来源。
            //   ② padding 必须在 blur **之后（内层）**：blur 要采样到 padding 撑出的
            //      留白，模糊边缘才不会被字形盒子裁掉。之前 padding 在 blur 与 offset
            //      之间、且缺 horizontal，留白被 offset 隔断 ⇒ 裁切。
            //   ⚠ [collapseProgress] 必须是断点弹簧（滚动期间恒 0/1），连续跟手值会
            //      每帧重建 RenderEffect 掉帧。四页调用处均为弹簧版。
            .blur(6.dp * collapse.coerceIn(0f, 1f))
            .offset(y = (-10).dp)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    } ?: Modifier
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding),
    ) {
        if (navigation != null) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    navigation.invoke()
                }
                Text(
                    text = title,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                    style = titleStyle.inheritAmbientFamily(),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
            }
        } else if (meloXLandscapeHidesRootTitle()) {
            // 🔴 2026-12-13：横屏关分屏 ⇒ 大标题整块不画，页面内容上移到顶部 tab 胶囊栏
            //   下面（顶部留白由 [meloXRootPageTopInset] 标定）。竖屏/分屏不变。
            Unit
        } else {
            // 🔴 2026-11-16（用户：「首页的大头像没有跟大标题一样，上滑后自动消失」）：
            //   actions（头像）此前没有挂 collapse 动画 ⇒ 大标题淡出了、头像还满亮
            //   挂在原位。改成与标题**同一根曲线**（alpha 1→0、scale、上移），
            //   上滑越过断点后头像与大标题一起消失（scrim 里的缩小版负责接管）。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .then(
                        if (collapseProgress != null) {
                            Modifier.graphicsLayer {
                                val c = collapseProgress.coerceIn(0f, 1f)
                                alpha = 1f - c
                                val scale = 1f - .04f * c
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin(1f, .5f)
                            }.offset(y = (-10).dp * collapseProgress.coerceIn(0f, 1f))
                        } else {
                            Modifier
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
            }
            Text(
                text = title,
                modifier = titleModifier,
                style = titleStyle.inheritAmbientFamily(),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        subtitle?.let {
            Text(
                text = it,
                style = MeloXTypography.subheadline.inheritAmbientFamily(),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.56f),
            )
        }
    }
}

/** iOS grouped-list container. Rows provide their own inset separators. */
@Composable
fun MeloXIosGroupedList(
    modifier: Modifier = Modifier,
    surfaceColor: Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.045f),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .meloXContentSurface(
                shape = MeloXShapes.largeCard,
                surfaceColor = surfaceColor,
            ),
        content = content,
    )
}

/** Reusable iOS settings/list row with optional leading, detail and trailing content. */
@Composable
fun MeloXIosListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    detail: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    chevronTint: Color = MeloXSystemColors.Red.copy(alpha = 0.88f),
    onClick: (() -> Unit)? = null,
    showTopSeparator: Boolean = true,
    /**
     * 副标题最大行数。默认 2 行（与历史行为一致）；设置页的长说明可传更大的值，
     * 让整段文字换行显示而不是被截断。
     */
    subtitleMaxLines: Int = 2,
) {
    val separator = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val minHeight = if (subtitle == null) 56.dp else 68.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .drawBehind {
                if (showTopSeparator) {
                    drawLine(
                        color = separator,
                        start = androidx.compose.ui.geometry.Offset(16.dp.toPx(), 0f),
                        end = androidx.compose.ui.geometry.Offset(size.width - 16.dp.toPx(), 0f),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            }
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ) else Modifier,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let {
            it()
            Spacer(Modifier.width(12.dp))
        }
        Column(
            Modifier.weight(1f).padding(end = if (trailing != null || detail != null) 8.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MeloXTypography.body.inheritAmbientFamily(), color = MaterialTheme.colorScheme.onBackground)
            subtitle?.let {
                Text(
                    it,
                    style = MeloXTypography.subheadline.inheritAmbientFamily(),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.52f),
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        detail?.let {
            Text(
                it,
                modifier = Modifier.widthIn(max = 128.dp),
                style = MeloXTypography.subheadline.inheritAmbientFamily(),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.52f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
        if (onClick != null && trailing == null) {
            Spacer(Modifier.width(8.dp))
            MeloXSymbolIcon(
                MeloXSymbol.ChevronRight,
                Modifier.size(20.dp),
                chevronTint,
                iconSize = 19.sp,
            )
        }
    }
}

/** iOS-style row-leading system icon, kept separate for consistent tint/geometry. */
@Composable
fun MeloXIosListIcon(
    symbol: MeloXSymbol,
    modifier: Modifier = Modifier.size(24.dp),
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    MeloXSymbolIcon(symbol, modifier, tint, iconSize = 22.sp)
}
