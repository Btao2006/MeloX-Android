/*
 * Sonify Library hub (GPL-3.0), adapted for MeloX.
 *
 * Upstream: yos/music/player/ui/pages/library/Library.kt (master @ 209e1aa).
 * The original two-section flat list (local music + online music) is kept
 * pixel-for-pixel: ListHeader / SmallLabelItem / LibraryDivider / GroupSpacer,
 * 54dp rows, 18dp leading icon inset, 21dp chevron inset.
 *
 * 🔴 2026-11-18（Apple 外观接入 glasmio 渐进模糊）：外壳从 Sonify `Title`
 * 骨架换成 MeloX 外观四页同构 —— 大标题折叠（MeloXIosTopBar）+ 录制层内实底 +
 * 前景 fade 子层 + 顶部渐进模糊 scrim。`statusBarsPadding` 实心避让移除，
 * 状态栏避让走 contentPadding，滚动内容穿入状态栏区域供录制层采样（官方
 * GlasmioPageBody 结构；否则状态栏区域采样为空 = 不透明色块）。
 */
package com.lladlam.melox.ui.sonify

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lladlam.melox.R
import com.lladlam.melox.ui.glass.MeloXGlassHeaderScrim
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXIosTopBar
import com.lladlam.melox.ui.glass.meloXScrollEdgeContentFade
import com.lladlam.melox.ui.glass.rememberMeloXHeaderCollapse
import com.lladlam.melox.ui.glass.rememberMeloXHeaderScrollEdge
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition

data class SonifyLibraryEntry(
    val label: String,
    val subtitle: String? = null,
    val icon: MeloXSymbol,
    val onClick: () -> Unit,
)

@Composable
fun SonifyLibraryPage(
    localEntries: List<SonifyLibraryEntry>,
    onlineEntries: List<SonifyLibraryEntry>,
    meloxEntries: List<SonifyLibraryEntry> = emptyList(),
    onOpenSettings: () -> Unit = {},
    showLocal: Boolean = SonifySettings.ShowLocalLibrary,
    pluginId: com.lladlam.melox.core.music.model.SourceId? = null,
) {
    val listState = rememberLazyListState()
    // 🔴 2026-11-18（Apple 外观接入 glasmio 渐进模糊）：与 MeloX 外观同构。
    val statusBarTop = rememberMeloXStableStatusBarHeight()
    val headerCollapse = rememberMeloXHeaderCollapse(listState)
    val headerEdge = rememberMeloXHeaderScrollEdge(listState)
    val headerBackdrop = rememberGlasmioLayerBackdrop()
    val pageBackground = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(pageBackground)) {
        // ── 录制层（官方结构：链上只挂 layerBackdrop + track，fade 在内部子层）──
        Box(
            Modifier
                .fillMaxSize()
                .glasmioLayerBackdrop(headerBackdrop)
                .glasmioTrackBackdropPosition(headerBackdrop),
        ) {
            // 录制层内不透明实底（官方 GlasmioPageBody 结构）——模糊采样有实底
            // 才真糊，避免「白纱漏东西」。普通 background 不在录制链 ⇒ 不成环。
            Box(Modifier.fillMaxSize().background(pageBackground))
            // 前景内容渐隐（录制层**内部**子层，渐隐带 = 状态栏 + 62dp）。
            Box(
                Modifier
                    .fillMaxSize()
                    .meloXScrollEdgeContentFade(headerEdge, statusBarTop),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        // 横屏关分屏：大标题不画，列表上移到顶部 tab 胶囊栏下沿。
                        top = com.lladlam.melox.ui.glass.meloXRootPageTopInset(statusBarTop),
                        bottom = 146.dp,
                    ),
                ) {
                    item("LibraryHeader") {
                        MeloXIosTopBar(
                            title = "音乐库",
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            collapseProgress = headerCollapse,
                        )
                    }
                    if (pluginId != null) item("SourceActions") {
                        com.lladlam.melox.ui.plugin.PluginUiEntries(com.lladlam.melox.core.plugin.PluginUiSlot.Library, owner = pluginId, groupedRows = true)
                    }
                    item("LibraryList") {
                        Column(Modifier.fillMaxSize()) {
                            if (meloxEntries.isNotEmpty()) {
                                SonifyListHeader(
                                    content = "弥乐",
                                    horizontalPadding = 20.dp,
                                )
                                meloxEntries.forEachIndexed { index, entry ->
                                    SonifySmallLabelItem(
                                        icon = entry.icon,
                                        label = entry.label,
                                        subtitle = entry.subtitle,
                                        iconTint = Color(0xFFF54047),
                                        onClick = entry.onClick,
                                    )
                                    if (index != meloxEntries.lastIndex) SonifyLibraryDivider()
                                }
                                SonifyGroupSpacer()
                            }
                            // Online music first; downloaded/local music is secondary.
                            SonifyListHeader(
                                content = stringResource(id = R.string.sonify_library_online),
                                horizontalPadding = 20.dp,
                            )
                            onlineEntries.forEachIndexed { index, entry ->
                                SonifySmallLabelItem(
                                    icon = entry.icon,
                                    label = entry.label,
                                    subtitle = entry.subtitle,
                                    iconTint = Color(0xFFF54047),
                                    onClick = entry.onClick,
                                )
                                if (index != onlineEntries.lastIndex) SonifyLibraryDivider()
                            }

                            if (showLocal && localEntries.isNotEmpty()) {
                                SonifyGroupSpacer()
                                SonifyListHeader(
                                    content = stringResource(id = R.string.sonify_library_local),
                                    horizontalPadding = 20.dp,
                                )
                                localEntries.forEachIndexed { index, entry ->
                                    SonifySmallLabelItem(
                                        icon = entry.icon,
                                        label = entry.label,
                                        subtitle = entry.subtitle,
                                        iconTint = Color(0xFFF54047),
                                        onClick = entry.onClick,
                                    )
                                    if (index != localEntries.lastIndex) SonifyLibraryDivider()
                                }
                            }
                        }
                    }
                }
            }
        }
        // 🔴 2026-11-18：悬浮顶栏（渐进模糊玻璃 + 折叠小标题）。
        MeloXGlassHeaderScrim(
            title = "音乐库",
            backdrop = headerBackdrop,
            collapseProgress = headerCollapse,
            blurProgress = headerEdge,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}