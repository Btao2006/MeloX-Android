package com.lladlam.melox.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.lladlam.melox.ui.settings.LocalSettingsGroupRowIndex
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.window.PopupPositionProvider
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.capsule.ContinuousRoundedRectangle
import com.lladlam.melox.ui.glass.publicdemo.PublicInteractiveHighlight
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences
import com.lladlam.melox.ui.animation.MeloXMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

private const val PopupOvershootScale = 1.15f

/** A long setting menu never grows beyond a small portrait viewport. */
internal fun meloXSettingsMenuHeight(itemCount: Int) =
    (20.dp + 44.dp * itemCount.coerceAtLeast(0)).coerceAtMost(360.dp)
private val PopupOvershootStart = 64.dp
private val PopupOvershootVertical = 32.dp

internal class MeloXPopupPositionProvider(
    private val targetMenuHeightPx: Int,
    private val onDirectionResolved: (Boolean) -> Unit,
) : PopupPositionProvider {
    private var opensAbove: Boolean? = null

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val above = opensAbove ?: run {
            val roomBelow = windowSize.height - anchorBounds.bottom
            val roomAbove = anchorBounds.top
            (roomBelow < targetMenuHeightPx && roomAbove > roomBelow).also {
                opensAbove = it
                onDirectionResolved(it)
            }
        }
        val x = (anchorBounds.right - popupContentSize.width)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = if (above) anchorBounds.bottom - popupContentSize.height else anchorBounds.top
        return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

/**
 * Mei IosPopupButton equivalent. The setting row is stable; only its trailing
 * selected-value capsule is the Popup anchor and morphs into the glass menu.
 */
@Composable
fun <T> MeloXSettingsDropdown(
    title: String,
    selected: T,
    items: List<Pair<T, String>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    grouped: Boolean = false,
    showTopSeparator: Boolean = false,
) {
    val groupRowIndex = LocalSettingsGroupRowIndex.current
    // 行位次是静态的：只在首个组合作业时读计数器。直接 `intValue++` 会在后续重组里
    // 反复写共享状态 → 组内所有行级联重组且计数漂移 → 卡片顶部凭空多出分割线。
    val effectiveSeparator = remember(grouped, showTopSeparator) {
        if (grouped) groupRowIndex.intValue++.let { it > 0 } else showTopSeparator
    }
    val selectedLabel = items.firstOrNull { it.first == selected }?.second.orEmpty()
    val row = @Composable {
        MeloXIosListRow(
            title = title,
            trailing = {
                MeloXPopupSelector(
                    value = selectedLabel,
                    items = items,
                    selected = selected,
                    onSelected = onSelected,
                    enabled = enabled,
                )
            },
            showTopSeparator = effectiveSeparator,
        )
    }
    if (grouped) {
        row()
    } else {
        MeloXIosGroupedList(modifier = modifier, surfaceColor = MaterialTheme.colorScheme.surface) { row() }
    }
}

@Composable
private fun <T> MeloXPopupSelector(
    value: String,
    items: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
    enabled: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    MeloXGlassSelectionMenu(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        items = items.map { (item, label) ->
            MeloXGlassSelectionItem(
                title = label,
                checked = item == selected,
                enabled = enabled,
                onClick = { onSelected(item) },
            )
        },
        anchorEnabled = enabled,
    ) { openMenu ->
        Row(
            Modifier
                .widthIn(max = 168.dp)
                .clickable(
                    enabled = enabled,
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                    onClick = openMenu,
                )
                .padding(horizontal = 2.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                value,
                modifier = Modifier.weight(1f, fill = false),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                style = MeloXTypography.body.inheritAmbientFamily(),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            MeloXSymbolIcon(
                MeloXSymbol.ChevronUpDown,
                Modifier.padding(start = 9.dp),
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                // SF glyphs render at iconSize; a fixed Modifier.size() only
                // constrains the layout box and lets the 24sp ink overflow
                // into the value text.
                iconSize = 13.sp,
            )
        }
    }
}

/** Direct port of Mei's stable overshoot shell + inner glass morph.
 *  2026-11-12：开放给播放页 ⋯ 菜单复用（同一套 glasmio 展开动画），
 *  并允许覆盖菜单宽/高（播放页 264dp + 0.50 屏上限 + 溢出滚动）。 */
@Composable
internal fun MeloXPopupGlassMenu(
    backdrop: Backdrop?,
    progress: Float,
    velocity: Float,
    interactive: Boolean,
    opensAbove: Boolean,
    collapsedSize: IntSize,
    itemCount: Int,
    menuWidth: Dp = 238.dp,
    menuHeightOverride: Dp? = null,
    /** true ⇒ 圆角随进度从「全圆/胶囊」收敛到 34dp（demo Menus 页 Pop-up Button 的液体形变）。 */
    morphShape: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val highlight = remember(scope) { PublicInteractiveHighlight(scope) }
    val childBackdrop = rememberLayerBackdrop()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val geometryProgress = progress.coerceIn(-.04f, 1.06f)
    val visualProgress = progress.coerceIn(0f, 1f)
    // ⚠ `coerceIn` **不过滤 NaN**（`a < min` 与 `a > max` 同时为 false ⇒ 原样返回），
    //   NaN 会一路穿到下面两处：①`lens(refractionHeight / refractionAmount)` 的 AGSL uniform；
    //   ②`Highlight.copy(alpha)` → `HighlightNode` 里 `GraphicsLayer.setAlpha()`。
    //   ①尤其危险：着色器的早退守卫是 `if (-sd >= refractionHeight)`，
    //   与 NaN 比较**恒为 false** ⇒ 守卫永不生效 ⇒ 整片表面每个像素都执行到
    //   `circleMap(1.0 - (-sd) / NaN)` ⇒ `content.eval(NaN 坐标)`（GLSL ES 未定义行为）。
    //   所以这里沿用「源头洗 + 出口兜」：正常数值下 `finiteOrZero()` 恒等，观感零变化。
    val normalizedVelocity = (velocity.finiteOrZero() / 18f).coerceIn(-1f, 1f)
    val pulse = max(sin(PI.toFloat() * visualProgress), abs(normalizedVelocity) * .65f)
        .coerceIn(0f, 1f)
        .finiteOrZero()
    val collapsedWidth = with(density) { collapsedSize.width.toDp() }
    val collapsedHeight = with(density) { collapsedSize.height.toDp() }
val menuHeight = menuHeightOverride ?: meloXSettingsMenuHeight(itemCount)
    val width = lerpDp(collapsedWidth, menuWidth, geometryProgress)
    val height = lerpDp(collapsedHeight, menuHeight, geometryProgress)
    // 🔴 2026-11-12：demo Menus 页 Pop-up Button 的真值 —— 展开起点是贴着按钮的
    //   白色小圆/胶囊，随进度把圆角从「短边一半（全圆）」收敛到 34dp 圆角矩形，
    //   同时 blur 10dp→0 把内容从一团模糊聚焦成清晰菜单。
    val shape = if (morphShape) {
        val minSide = if (width < height) width else height
        ContinuousRoundedRectangle(
            lerpDp(minSide / 2f, 34.dp, visualProgress),
        )
    } else {
        ContinuousRoundedRectangle(34.dp)
    }
    val surface = MaterialTheme.colorScheme.surface

    Box(
        Modifier
            .padding(
                start = PopupOvershootStart,
                top = if (opensAbove) PopupOvershootVertical else 0.dp,
                bottom = if (opensAbove) 0.dp else PopupOvershootVertical,
            )
            .size(width = menuWidth * PopupOvershootScale, height = menuHeight * PopupOvershootScale),
    ) {
        Box(
            Modifier
                .align(if (opensAbove) Alignment.BottomEnd else Alignment.TopEnd)
                .blur(10.dp * (1f - visualProgress), BlurredEdgeTreatment.Unbounded)
                .graphicsLayer {
                    alpha = visualProgress
                    transformOrigin = TransformOrigin(1f, if (opensAbove) 1f else 0f)
                }
                .width(width)
                .height(height)
                .then(
                    if (backdrop != null) Modifier.drawBackdrop(
                        backdrop = backdrop,
                        exportedBackdrop = childBackdrop,
                        shape = { shape },
                        effects = {
                            vibrancy()
                            blur(androidx.compose.ui.util.lerp(3.dp.toPx(), 16.dp.toPx(), visualProgress))
                            lens(
                                refractionHeight = androidx.compose.ui.util.lerp(10.dp.toPx(), 18.dp.toPx(), visualProgress) + 2.dp.toPx() * pulse,
                                refractionAmount = androidx.compose.ui.util.lerp(16.dp.toPx(), 26.dp.toPx(), visualProgress) + 4.dp.toPx() * pulse,
                                depthEffect = pulse > .01f,
                                chromaticAberration = true,
                            )
                        },
                        highlight = { Highlight.Default.copy(alpha = visualProgress * (.46f + .18f * pulse)) },
                        shadow = { Shadow(radius = 15.dp, alpha = .10f) },
                        innerShadow = { InnerShadow(radius = 8.dp, alpha = .10f * visualProgress) },
                        onDrawSurface = { drawRect(surface) },
                    ) else Modifier.meloXContentSurface(shape, surface)
                )
                .then(if (interactive) highlight.modifier else Modifier)
                .then(if (interactive) highlight.gestureModifier else Modifier),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .verticalScroll(rememberScrollState(), enabled = interactive)
                    .padding(10.dp)
                    .graphicsLayer {
                        val contentScale = .92f + .08f * visualProgress
                        scaleX = contentScale
                        scaleY = contentScale
                        transformOrigin = TransformOrigin(1f, if (opensAbove) 1f else 0f)
                    },
                content = content,
            )
        }
    }
}

@Composable
internal fun MeloXPopupMenuItem(title: String, checked: Boolean?, enabled: Boolean, onClick: () -> Unit) {
    val scope = rememberCoroutineScope()
    val highlight = remember(scope) { PublicInteractiveHighlight(scope) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(Color.Black.copy(alpha = .15f * highlight.pressProgress), MeloXShapes.capsule)
            .semantics(mergeDescendants = true) {
                if (!enabled) disabled()
                if (checked == true) selected = true
            }
            .clickable(
                enabled = enabled,
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .then(if (enabled) highlight.modifier else Modifier)
            .then(if (enabled) highlight.gestureModifier else Modifier)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked != null) {
            Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                if (checked) {
                    MeloXSymbolIcon(
                        MeloXSymbol.Check,
                        Modifier.size(17.dp),
                        MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Text(
            title,
            style = MeloXTypography.body.inheritAmbientFamily(),
            modifier = Modifier.weight(1f).padding(start = if (checked != null) 8.dp else 0.dp),
        )
    }
}

@Composable
fun MeloXSettingsDropdown(
    context: android.content.Context,
    title: String,
    prefKey: String,
    default: String,
    items: List<Pair<String, String>>,
    grouped: Boolean = false,
    showTopSeparator: Boolean = false,
) {
    var selected by remember { mutableStateOf(MeloXSettingsPreferences.string(context, prefKey, default)) }
    MeloXSettingsDropdown(title, selected, items, { selected = it; MeloXSettingsPreferences.setString(context, prefKey, it) }, grouped = grouped, showTopSeparator = showTopSeparator)
}
