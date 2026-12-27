package com.lladlam.melox.ui.library

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lladlam.melox.R
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.network.NeteaseMusicOperationsClient
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.ui.glass.LocalPlayerGlasmioBackdrop
import com.lladlam.melox.ui.glass.MeloXGlasmioCaptureWhile
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXSymbolVariant
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.rememberCrossWindowBackdrop
import io.github.neoruaa.glasmio.glass.render.ProvideGlassMaterialContext
import io.github.neoruaa.glasmio.glass.render.rememberGlassMaterialContext
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenu
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenuItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * 歌单页 ⋯ 的 glasmio 级联菜单（2026-12-17）。
 *
 * 🔴 用户要求：「给歌单页的 3 点菜单也装上 glasmio 的菜单，展开动效参考 cascading menu」。
 *   原来这里是 `MeloXPlaylistActionsOverlay` —— Material3 的 `ModalBottomSheet`（从底部整片
 *   升起），跟播放页 ⋯ 那套 glasmio 液体菜单完全是两种东西。
 *   ⇒ 换成库的 [GlasmioCascadingMenu]：**动画 100% 由库负责**，
 *     · 展开 = 从 ⋯ 按钮的 `anchorBounds` 液体形变长出来（`morphFromAnchor` 库默认 true）；
 *     · 「排序」是菜单里的**二级项**，点开时向右级联展开（geometry spring ζ=0.85/0.40s，
 *       chevron 90° 旋转，父层内容压暗到 0.5）—— 这就是用户要的 cascading 动效。
 *   ⛔ 本文件不写任何 Animatable / spring / scale / 圆角插值（用户明令禁止自研动画）。
 *
 * 背板口径与 `MeloXGlasmioSelectionMenu` / `MeloXGlasmioQuickMenu` 一致：
 * 菜单是 Popup（独立窗口），必须把**跨窗口**背板铺进 `LocalGlassBackdrop` /
 * `LocalBlurBackdrop`，否则库内部拿到的是 App 根那份「底栏 chrome」录制层 ⇒ 采到一片
 * 中性灰（真机表现就是一块白/灰不透明卡片）。本页还额外优先用源窗口 `PixelCopy` 快照
 * （见 `MeloXPlayerGlassSnapshot` 的真机实证：跨窗口重放 display list 会丢掉封面图与
 * 背景模糊层），没有快照时才退回录制层。
 */
@RequiresApi(Build.VERSION_CODES.S)
@Composable
internal fun MeloXPlaylistCascadingMenu(
    playlist: NeteasePlaylistSummary,
    visible: Boolean,
    /** ⋯ 按钮的窗口矩形：菜单从这里长出来。null ⇒ 还没测量到，不渲染（否则库拿不到 source）。 */
    anchorBounds: Rect?,
    /** ⋯ 按钮的锚点：给库做 source preview（按钮像素被吸进菜单）。 */
    menuAnchorState: GlasmioMenuAnchorState?,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onBatchDownload: () -> Unit,
    onAnalyzePlaylist: () -> Unit,
    sortMode: MeloXPlaylistSortMode,
    onSortModeChanged: (MeloXPlaylistSortMode) -> Unit,
    providerCollection: Boolean,
    canDownload: Boolean,
    onShare: () -> Unit,
    onEdit: (() -> Unit)? = null,
    playlistManagement: Boolean = true,
) {
    if (!visible) return
    val bounds = anchorBounds ?: return
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val client = remember(app) { NeteaseLibraryClient(cookieProvider = { NeteaseSessionStore.readCookie(app) }, context = app.applicationContext) }
    val operations = remember(app) { NeteaseMusicOperationsClient(cookieProvider = { NeteaseSessionStore.readCookie(app) }, context = app.applicationContext) }
    val account = remember(app) { NeteaseSearchClient(cookieProvider = { NeteaseSessionStore.readCookie(app) }) }
    var subscribed by remember(playlist.id) { mutableStateOf<Boolean?>(null) }
    var busy by remember(playlist.id) { mutableStateOf(false) }

    // 与弹层同一条判定：只有「自己的网易云歌单」才问订阅状态。
    LaunchedEffect(playlist.id) {
        if (providerCollection || !playlistManagement) return@LaunchedEffect
        runCatching {
            val profile = account.accountProfile()
            withContext(Dispatchers.IO) { client.userPlaylistsBlocking(profile.userId) }.any { it.id == playlist.id }
        }.onSuccess { subscribed = it }
    }

    // ── 背板：先拍一张源窗口整窗快照，没有才退回跨窗口录制层 ──
    MeloXGlasmioCaptureWhile(true)
    val feed = com.lladlam.melox.ui.glass.rememberPlayerGlassFeed(active = true)
    val fallbackBackdrop = rememberCanvasBackdrop(MaterialTheme.colorScheme.background)
    val rawBackdrop = LocalPlayerGlasmioBackdrop.current ?: fallbackBackdrop
    val crossWindowBackdrop = rememberCrossWindowBackdrop(rawBackdrop)
    val snapshotBackdrop = com.lladlam.melox.ui.glass.rememberPlayerSnapshotBackdrop(feed)
    val glassBackdrop = snapshotBackdrop ?: crossWindowBackdrop
    val blurBackdrop = snapshotBackdrop ?: rawBackdrop
    if (!com.lladlam.melox.ui.glass.playerGlassReady(true, feed)) return

    val colors = LocalGlassColors.current
    fun symbol(symbol: MeloXSymbol, destructive: Boolean = false): @Composable () -> Unit = {
        MeloXSymbolIcon(
            symbol,
            Modifier.size(20.dp),
            if (destructive) colors.destructive else colors.content,
            variant = MeloXSymbolVariant.Regular,
            iconSize = 19.sp,
        )
    }

    val items = buildList {
        add(
            GlasmioCascadingMenuItem(
                title = stringResource(R.string.playlist_share),
                checked = null,
                icon = symbol(MeloXSymbol.Share),
                onClick = onShare,
            ),
        )
        if (canDownload) {
            add(
                GlasmioCascadingMenuItem(
                    title = stringResource(R.string.playlist_batch_download),
                    checked = null,
                    icon = symbol(MeloXSymbol.Download),
                    onClick = onBatchDownload,
                ),
            )
        }
        if (!providerCollection && playlistManagement) {
            add(
                GlasmioCascadingMenuItem(
                    title = stringResource(R.string.playlist_analyze),
                    checked = null,
                    icon = symbol(MeloXSymbol.Refresh),
                    onClick = onAnalyzePlaylist,
                ),
            )
        }
        onEdit?.let { edit ->
            add(
                GlasmioCascadingMenuItem(
                    title = stringResource(R.string.playlist_actions),
                    checked = null,
                    icon = symbol(MeloXSymbol.Ellipsis),
                    onClick = edit,
                ),
            )
        }
        if (!providerCollection && playlistManagement) {
            add(
                GlasmioCascadingMenuItem(
                    title = stringResource(
                        if (subscribed == true) R.string.playlist_unsubscribe else R.string.playlist_subscribe,
                    ),
                    checked = null,
                    enabled = !busy,
                    icon = symbol(if (subscribed == true) MeloXSymbol.Check else MeloXSymbol.Plus),
                    // 菜单点任一叶子行都会**先收起菜单**（库 `close(action)` → 收场动画 →
                    // `onClosed` 才回调 onClick）⇒ 异步状态没法再画在菜单里。
                    // 与 `MeloXSongActionsOverlay` / 本页其它异步动作同口径：失败用 Toast。
                    onClick = {
                        if (busy) return@GlasmioCascadingMenuItem
                        val desired = subscribed != true
                        busy = true
                        scope.launch {
                            try {
                                withTimeout(15_000) { operations.setPlaylistSubscribed(playlist.id, desired) }
                                subscribed = desired
                            } catch (error: Exception) {
                                val text = if (error is TimeoutCancellationException) {
                                    "操作超时，请重试"
                                } else {
                                    error.message ?: "订阅操作失败"
                                }
                                android.widget.Toast.makeText(
                                    context,
                                    text,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            } finally {
                                busy = false
                            }
                        }
                    },
                ),
            )
        }
        add(
            GlasmioCascadingMenuItem(
                title = stringResource(R.string.action_refresh),
                checked = null,
                icon = symbol(MeloXSymbol.Refresh),
                onClick = onRefresh,
            ),
        )
        add(
            GlasmioCascadingMenuItem(
                title = stringResource(R.string.playlist_sort, stringResource(sortMode.titleRes)),
                checked = null,
                icon = symbol(MeloXSymbol.ArrowDown),
                children = MeloXPlaylistSortMode.entries.map { candidate ->
                    GlasmioCascadingMenuItem(
                        title = stringResource(candidate.titleRes),
                        checked = candidate == sortMode,
                        onClick = { onSortModeChanged(candidate) },
                    )
                },
            ),
        )
    }

    CompositionLocalProvider(
        LocalGlassBackdrop provides glassBackdrop,
        LocalBlurBackdrop provides blurBackdrop,
    ) {
        val materialContext = rememberGlassMaterialContext(inheritLuminance = false)
        ProvideGlassMaterialContext(materialContext) {
            GlasmioCascadingMenu(
                anchorBounds = bounds,
                items = items,
                title = playlist.name,
                expandedDescription = "已展开",
                collapsedDescription = "已收起",
                onDismiss = onDismiss,
                backdrop = LocalBlurBackdrop.current,
                menuAnchorState = menuAnchorState,
                // 图标色由本文件给（content / destructive），不让库统一染强调色。
                useAccentIcons = false,
            )
        }
    }
}
