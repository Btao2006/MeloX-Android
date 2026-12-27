package com.lladlam.melox.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.lladlam.melox.ui.glass.glasmio.MeloXGlasmioBackButton
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition

/**
 * 登录页统一外壳（2026-12-17）。
 *
 * 和设置页 `MeloXPinnedListPage` 是**同一套**返回键 / 状态栏 / 标题语义，但内容用
 * **Column（非 LazyColumn）** —— 因为 WebView / 二维码不能放进会被回收的 Lazy item：
 * B 站网页 tab 闪烁、切 tab 重建 WebView 就是 LazyColumn 回收导致的。
 *
 * 统一点：
 * 1. 返回键：液态档走 glasmio 官方圆钮 `MeloXGlasmioBackButton`，毛玻璃档退回自写玻璃键；
 * 2. 标题真正居中（左右各留等同返回键宽的 Spacer，不是靠 SpaceBetween 挤）；
 * 3. 状态栏高度用 `rememberMeloXStableStatusBarHeight()`（稳定值，沉浸切换不跳）；
 * 4. 录制 glasmio 背板供返回键采样（底色作为录制层子节点，避免采到透明发黑）。
 *
 * @param scrollable 内容是否可滚动。B 站网页 tab 传 false（WebView 自己处理滚动，避免嵌套）。
 */
@Composable
fun MeloXLoginPageScaffold(
    title: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val pageBackdrop = rememberLayerBackdrop()
    val glassBackdrop = rememberGlasmioLayerBackdrop()
    val useGlasmio = !MeloXSettingsRuntime.frostedGlassEnabled
    val statusBarHeight = rememberMeloXStableStatusBarHeight()
    val barHeight = meloXTopBarHeight()
    val background = MaterialTheme.colorScheme.background

    Box(modifier.fillMaxSize().background(background)) {
        // 🔴 2026-12-17 修「B 站网页闪烁」（60fps 录屏逐帧实证：网页区整块变空白 1 帧后恢复）：
        //   录制层**只放纯底色**，内容层（WebView / 二维码）移到录制层之外。
        //   原来把 content 一起录进 backdrop ⇒ 每次录制时 WebView 的 surface 不同步进录制层，
        //   偶发单帧空白 ⇒ 用户看到的闪烁。
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
                .glasmioLayerBackdrop(glassBackdrop)
                .glasmioTrackBackdropPosition(glassBackdrop),
        ) {
            Box(Modifier.fillMaxSize().background(background))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusBarHeight + barHeight + 12.dp)
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = contentPadding),
            content = content,
        )

        // 顶栏浮在内容之上，不参与滚动 ⇒ 标题不顶状态栏、不随点击跳动。
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = statusBarHeight)
                .height(barHeight)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (useGlasmio) {
                MeloXGlasmioBackButton(onClick = onNavigateBack, backdrop = glassBackdrop)
            } else {
                MeloXGlassIconButton(
                    symbol = MeloXSymbol.ChevronLeft,
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .size(MeloXTopBarButtonSize)
                        .offset(y = -MeloXTopBarButtonLift),
                    contentDescription = "返回",
                )
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    title,
                    fontSize = 17.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(Modifier.size(MeloXTopBarButtonSize))
        }
    }
}
