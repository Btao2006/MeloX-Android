package com.lladlam.melox.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.lladlam.melox.ui.glass.glasmio.MeloXGlasmioBackButton
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.lladlam.melox.ui.meloXEdgeOverscrollHaptic

@Composable
fun MeloXPinnedListPage(
    title: String,
    onNavigateBack: () -> Unit,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    subtitle: String? = null,
    horizontalPadding: Dp = 20.dp,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    actions: (@Composable RowScope.() -> Unit)? = null,
    /**
     * 返回键走 **glasmio 双档材质**（见 `MeloXGlasmioBackButton` / `MeloXChromeIconButton`）。
     *
     * 🔴 2026-12-13（用户：「把所有设置页的返回键换成 glasmio 的返回键材质」→
     *   「把一些二级页面的退出键和歌单页顶部的按钮也换成 glasmio 的液态按钮，
     *   但是要预留毛玻璃按钮」）：
     *   · 液态档（`frostedGlassEnabled == false`）⇒ glasmio 官方 `GlasmioIconButton`；
     *   · 毛玻璃档（`true`）⇒ 自动退回 MeloX 自写玻璃 `MeloXGlassIconButton`
     *     （与换材质前逐像素一致），并**跳过** glasmio 背板录制 ⇒ 零额外开销。
     *   默认 true：凡用本容器的二级页（设置 / 每日历史 / 账号 / 歌曲详情 / 歌曲维基 /
     *   下载进度 / 汽水登录 / 播客 / 发现详情）统一材质。
     */
    glasmioBackButton: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    val collapseDistancePx = with(LocalDensity.current) { 56.dp.toPx() }
    val collapseProgress by remember(listState, collapseDistancePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / collapseDistancePx).coerceIn(0f, 1f)
        }
    }
    val pageBackdrop = rememberLayerBackdrop()
    // 🔴 2026-12-13（用户：「没有液态效果」）：设置页返回键原来采样
    //   `LocalGlasmioBackdrop`，那是 `MeloXSettingsDetailPage` 录的**纯背景色兄弟层**
    //   （为避开 11-14 的 RenderNode 自包含环）⇒ 玻璃采到一片纯色，没有可折射的细节
    //   ⇒ 只剩半透明圆片。这里在**内容层**另录一份 glasmio 背板：内容层是工具栏
    //   （返回键所在 Row）的兄弟节点，录制内容不包含采样者 ⇒ 既有真实液态光学、
    //   又不成环。与 kyant 的 `pageBackdrop` 同一套结构，只是引擎换成 glasmio 的。
    val glassBackdrop = rememberGlasmioLayerBackdrop()
    // 🔴 2026-12-13：毛玻璃档不需要 glasmio 背板（按钮退回 MeloX 自写玻璃，读
    //   `LocalMeloXBackdrop`）⇒ 只在**液态档**录制，毛玻璃用户零额外开销。
    //   ⚠ 2026-12-13 晚（「统一所有渐进模糊」）：**顶栏玻璃带**改用 glasmio 背板
    //   （见下方 `meloXTopFadeBackdrop`），⇒ 这份录制不再能按档位跳过，两档都要录。
    //   代价 = 毛玻璃档多一份整页录制；换来的是 9 个二级页顶栏与首页同一材质。
    val useGlasmioBackButton = glasmioBackButton && !MeloXSettingsRuntime.frostedGlassEnabled
    val background = MaterialTheme.colorScheme.background
    // ⚠ 用**稳定**值（不随系统栏隐/显变化）。手动读 `WindowInsets.statusBars.asPaddingValues()`
    //   **不受** `Modifier.consumeWindowInsets` 约束：沉浸 `hide()` 时归 0、退出 `show()` 时弹回
    //   真实高度 ⇒ 内容顶部 padding 跳变 =「退出时页面下移」。见 rememberMeloXStableStatusBarHeight。
    val statusBarHeight = rememberMeloXStableStatusBarHeight()
    // 玻璃带总高恒按渐进档口径（62 + 34 尾巴）—— 普通档靠 `meloXTopFadeBackdrop`
    // 内部再上收 8dp 裁短，不在这里改带高（否则裁剪量会跟着一起变，带子又变矮）。
    val toolbarHeight = statusBarHeight + MeloXGlassHeaderScrimToolbarHeight
    // 内容（圆钮 / 小标题）所在行高按**档位**取：普通档 54dp ⇒ 居中位置自动上移 4dp，
    // 与上收后的带底严格同心（用户：「记得小标题也对应调整」）。
    val barHeight = meloXTopBarHeight()

    Box(modifier.fillMaxSize().background(background)) {
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
                .glasmioLayerBackdrop(glassBackdrop)
                .glasmioTrackBackdropPosition(glassBackdrop),
        ) {
            // 🔴 2026-12-13：glasmio 的玻璃必须采到「底色 + 内容」。库自己的
            //   `GlasmioBackdropHost` 就是把底色作为**录制层的子节点**（见
            //   `MeloXSettingsDetailActivity` 的注释：「底色必须作为子节点放进录制层里，
            //   不是录制层外面的 .background()」）。录制层里没有底色 ⇒ 空区采样到的是
            //   **透明** ⇒ 玻璃发黑。⇒ 恒补一层底色（顶栏玻璃带也吃这份录制）。
            //   ⚠ kyant 的 `pageBackdrop` 与它录同一份内容，多这一层底色对工具栏观感
            //     无差别（底色模糊后还是底色）。
            Box(Modifier.fillMaxSize().background(background))
            LazyColumn(
                state = listState,
                // 触顶/触底橡胶回弹触感：列表到头、手指继续推时给一下轻 tick。
                modifier = Modifier.fillMaxSize().meloXEdgeOverscrollHaptic(listState),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    top = statusBarHeight + barHeight + 12.dp,
                    end = horizontalPadding,
                    bottom = bottomPadding,
                ),
                verticalArrangement = verticalArrangement,
            ) {
                item(key = "large-title:$title") {
                    Text(
                        title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = 1f - collapseProgress
                                val scale = 1f - .04f * collapseProgress
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin(0f, .5f)
                            }
                            // ⚠ 这里原来有一句 `.blur(6.dp * collapseProgress)`，2026-10-19 删掉：
                            //   ① `collapseProgress` 是随滚动每帧变化的 derivedStateOf ⇒ 在**组合期**
                            //      读它会让本节点（以及工具栏那颗标题）每帧重组；
                            //   ② `Modifier.blur` 的半径每帧变 ⇒ 每帧重建 `BlurEffect` RenderEffect
                            //      并重做一次离屏模糊 —— 文本节点做这件事尤其贵。
                            //   两者叠加 = 滚动时稳定掉帧，正是用户报的「动画偶尔顿挫」。
                            //   视觉上这个模糊本就只在折叠中段可见（alpha 已降到 0.5 以下），
                            //   iOS 的大标题折叠也只做 alpha + scale，观感更锐利。
                            .offset(y = (-8).dp)
                            .padding(vertical = 8.dp),
                        style = MeloXTypography.largeTitle.inheritAmbientFamily(),
                        fontWeight = FontWeight.Bold,
                    )
                }
                content()
            }
        }
        // 🔴 2026-12-13（用户：「统一软件内所有渐进模糊，全部换成首页那种」）：
        //   这里原来是**自写 AGSL**（均匀 blur(10dp) + `TopFadeShader` 底部渐变遮罩
        //   混 0.76 底色）—— 它跟首页那套 glasmio 渐进模糊不是一回事（均匀糊 vs
        //   半径随 Y 衰减），正是「二级页顶栏与首页不一致」的来源。
        //   ⇒ 改调统一入口 `meloXTopFadeBackdrop`，背板换成本页录的那份 glasmio 背板：
        //     · 渐进档 = 首页原样（顶部 42% 满强度 → 带底归零，无 tint）；
        //     · 普通档 = sonify 原样（14dp 均匀 + 0.7 底色涂层）。
        //   ⚠ 静止态（collapseProgress == 0）不再绘制 —— 与 `MeloXGlassHeaderScrim`
        //     的 `if (blur > 0f)` 同口径（原来静止态常驻一层 0.76 底色遮罩）。
        Box(
            Modifier
                .fillMaxWidth()
                // 🔴 2026-12-13（用户：「模糊高度…还没有跟其他页统一」）：尾巴原来写死
                //   38dp，而首页/库/发现/艺人页都是 `MeloXGlassHeaderScrimBlurExtension`
                //   （34dp）⇒ 渐进档的衰减带比别人长 4dp。这里改用同一个常量，
                //   全 App 玻璃带 = 状态栏 + 62 + 34。
                .height(toolbarHeight + MeloXGlassHeaderScrimBlurExtension)
                .align(Alignment.TopCenter)
                .then(
                    if (collapseProgress > 0f) {
                        Modifier.meloXTopFadeBackdrop(
                            backdrop = glassBackdrop,
                            progress = collapseProgress,
                            tint = background,
                            // 本页玻璃带 = toolbarHeight + 38dp，那 38dp 是给渐进档
                            // 半径衰减用的尾巴；普通档不需要 ⇒ 裁掉（见 meloXTopFadeBackdrop）。
                            plainTail = MeloXGlassHeaderScrimBlurExtension,
                        )
                    } else {
                        Modifier
                    },
                ),
        )
        CompositionLocalProvider(LocalMeloXBackdrop provides pageBackdrop) {
            Row(
                // ⚠ 与内容 padding 用**同一个**稳定值（不是 `statusBarsPadding()`），
                //   否则工具栏吃可见值、内容吃稳定值 ⇒ 沉浸切换时两者错位、工具栏上下跳。
                Modifier.fillMaxWidth().padding(top = statusBarHeight).height(barHeight).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 液态档走 glasmio 原生图标按钮材质（与底栏左圆 / 搜索框 X 同源）；
                // 毛玻璃档（useGlasmioBackButton=false）自动退回 MeloX 自写玻璃按钮
                // —— 与换材质前逐像素一致。背板 = 本页内容层录的那份（有真实内容可折射）。
                if (useGlasmioBackButton) {
                    MeloXGlasmioBackButton(
                        onClick = onNavigateBack,
                        backdrop = glassBackdrop,
                    )
                } else {
                    // 🔴 2026-12-14（用户：「所有返回按钮…调小一点，然后上移一点点」）：
                    //   毛玻璃档这颗是旧组件（默认 modifier = size(44dp)）⇒ 显式覆盖成
                    //   顶栏统一规格 40dp + 上移 2dp，与液态档 `MeloXGlasmioBackButton` 齐。
                    MeloXGlassIconButton(
                        MeloXSymbol.ChevronLeft,
                        onNavigateBack,
                        modifier = Modifier
                            .size(com.lladlam.melox.ui.glass.MeloXTopBarButtonSize)
                            .offset(y = -com.lladlam.melox.ui.glass.MeloXTopBarButtonLift),
                        contentDescription = "返回",
                    )
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        title,
                        // ⚠ 同大标题：原来的 `.blur(8.dp * (1f - collapseProgress))` 已删。
                        //   它在组合期读每帧变化的 `collapseProgress`，且半径每帧变 ⇒
                        //   每帧重建 RenderEffect + 离屏模糊。这里 alpha/scale 本来就已经
                        //   完成「模糊淡入 → 清晰就位」的观感，去掉 blur 后滚动不再掉帧。
                        modifier = Modifier.graphicsLayer {
                            alpha = collapseProgress
                            val scale = .92f + .08f * collapseProgress
                            scaleX = scale
                            scaleY = scale
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    subtitle?.takeIf(String::isNotBlank)?.let {
                        Text(
                            it,
                            modifier = Modifier.graphicsLayer { alpha = collapseProgress },
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = .56f),
                        )
                    }
                }
                if (actions == null) {
                    Spacer(Modifier.size(44.dp))
                } else {
                    Row(content = actions)
                }
            }
        }
    }
}
