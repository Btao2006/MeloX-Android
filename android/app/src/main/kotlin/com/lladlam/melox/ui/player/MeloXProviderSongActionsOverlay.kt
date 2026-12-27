package com.lladlam.melox.ui.player

import com.lladlam.melox.core.music.provider.FavoriteStateCapability
import com.lladlam.melox.core.network.NeteaseFavoriteSync
import com.lladlam.melox.core.download.formatDownloadProgressDetail
import com.lladlam.melox.ui.glass.MeloXThinProgressBar
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.lladlam.melox.ui.meloXHaptic
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.plugin.PluginUiEntries
import com.lladlam.melox.R
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.lyrics.MeloXSharedLyrics
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.FavoriteCapability
import com.lladlam.melox.core.music.provider.DownloadCapability
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MeloXUnifiedFavorites
import com.lladlam.melox.core.music.provider.PlaylistSyncCapability
import com.lladlam.melox.core.music.provider.PlaylistWriteCapability
import com.lladlam.melox.core.music.provider.ProviderAccountManager
import com.lladlam.melox.core.music.provider.loadAllMusicPages
import com.lladlam.melox.core.music.provider.MeloXLegacyUiBridge
import com.lladlam.melox.playback.PlaybackCommands
import com.lladlam.melox.playback.PlaybackFailureCenter
import com.lladlam.melox.core.network.MeloXSearchKind
import com.lladlam.melox.core.provider.bilibili.BilibiliLyricOffsetStore
import com.lladlam.melox.core.provider.local.LocalRecognitionCoordinator
import com.lladlam.melox.core.download.MeloXProviderDownloadStore
import com.lladlam.melox.ui.glass.MeloXActionIcon
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.animation.meloXPanelEnter
import com.lladlam.melox.ui.animation.meloXPanelExit
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import com.lladlam.melox.ui.glass.MeloXLiquidSlider
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import com.lladlam.melox.ui.search.MeloXSearchLaunchBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource

private enum class ProviderSongActionPage {
    Main,
    Sleep,
    Playlists,
    LyricOffset,
}

// 🔴 2026-11-17：第三方 ⋯ 主页面也改液态小菜单，行数据与网易云 MeloXMoreAction 同构。
private data class ProviderMoreAction(
    val title: String,
    val symbol: MeloXSymbol,
    val enabled: Boolean = true,
    val filled: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Actions valid for non-NetEase provider tracks. Remote writes only appear when
 * the active provider exposes an explicit capability backed by a real platform
 * API. QQ uses FavoriteCapability; Kugou uses PlaylistWriteCapability.
 */
@Composable
internal fun MeloXProviderSongActionsOverlay(
    state: MeloXPlaybackUiState?,
    identity: MusicResourceId,
    // 插件 UI 插槽：歌曲菜单默认 SongMenu；播放器 ⋯ 菜单由宿主传 PlayerMenu。
    pluginSlot: PluginUiSlot = PluginUiSlot.SongMenu,
    visible: Boolean,
    onDismiss: () -> Unit,
    onNavigateSearch: ((String, MeloXSearchKind) -> Unit)? = null,
    onLocalMetadataChanged: () -> Unit = {},
    // ★ 「天际歌词」入口（2026-10-07）。只有平板双栏传得进来，见
    //   [MeloXNowPlayingActionsSheet] 同名声明的注释；为 null 时本行不渲染。
    onShowSkyline: (() -> Unit)? = null,
    track: MusicTrack? = null,
    onEditPlaylistTrack: (() -> Unit)? = null,
    // 🔴 2026-11-17（打断动画）：收起动画中点击 ⋯ 按钮 ⇒ 反向重开（库锚点豁免回调），
    //   与网易云 MeloXSongActionsOverlay 同源，由宿主把 showActions 重新置 true。
    onReopen: (() -> Unit)? = null,
    // 「播放诊断」入口：只在最近一次播放失败时出现，由宿主渲染面板。
    onShowDiagnostics: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val registry = remember(context) { MeloXMusicProviders.create(context) }
    val generation by registry.changes.collectAsState()
    // 最近一次播放失败；正常播放时菜单逐项不变。
    val failureReport by PlaybackFailureCenter.latest.collectAsState()
    val provider = remember(identity.sourceId, generation) { registry[identity.sourceId] }
    val favoriteCapability = (provider as? FavoriteCapability)?.takeIf {
        identity.sourceId.builtIn != null || provider.supports(com.lladlam.melox.core.music.provider.MusicCapability.Favorites)
    }
    val downloadCapability = (provider as? DownloadCapability)?.takeIf {
        identity.sourceId.builtIn != null || provider.supports(com.lladlam.melox.core.music.provider.MusicCapability.Download)
    }
    val downloadStore = remember { MeloXProviderDownloadStore.get(context) }
    val playlistWriteCapability = provider as? PlaylistWriteCapability
    val playlistSyncCapability = provider as? PlaylistSyncCapability
    val accountManager = remember { ProviderAccountManager(context) }
    val providerLoggedIn = remember(identity.sourceId, visible, generation) {
        identity.sourceId.builtIn?.let { accountManager.state(it).loggedIn } ?: (provider != null)
    }
    val actionTrack = remember(identity, track, state?.title, state?.artist, state?.album, state?.durationMs) {
        track ?: MusicTrack(
            id = identity,
            title = state?.title.orEmpty().ifBlank { "未知歌曲" },
            artists = listOf(
                MusicArtistRef(name = state?.artist.orEmpty().ifBlank { "未知歌手" }),
            ),
            album = state?.album?.takeIf(String::isNotBlank)?.let { com.lladlam.melox.core.music.model.MusicAlbumRef(name = it) },
            artworkUrl = state?.artworkUrl,
            durationMs = state?.durationMs?.takeIf { it > 0L },
            providerMetadata = songActionFallbackMetadata(identity),
        )
    }

    val unifiedFavoritesEnabled = MeloXUnifiedFavorites.enabled(context)
    val unifiedFavoritesRevision = MeloXUnifiedFavorites.revision
    var page by androidx.compose.runtime.saveable.rememberSaveable(identity, visible) { mutableStateOf(ProviderSongActionPage.Main) }
    var favoriteKnownState by remember(identity) { mutableStateOf<Boolean?>(null) }
    var favoriteWorking by remember(identity) { mutableStateOf(false) }
    var writablePlaylists by remember(identity, provider) { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var showCreatePlaylist by remember(identity, provider, visible, page) { mutableStateOf(false) }
    var newPlaylistName by androidx.compose.runtime.saveable.rememberSaveable(identity, visible, page) { mutableStateOf("") }
    var playlistsLoading by remember(identity, provider) { mutableStateOf(false) }
    var playlistWriteWorking by remember(identity, provider) { mutableStateOf(false) }
    var confirmLyricsUpload by remember(identity) { mutableStateOf(false) }
    var actionStatus by remember(identity) { mutableStateOf<String?>(null) }
    var actionError by remember(identity) { mutableStateOf<String?>(null) }
    var recognitionWorking by remember(identity) { mutableStateOf(false) }
    var nativeFavoriteOpen by remember(identity, visible) { mutableStateOf(false) }
    // 歌词投稿等动作的触感出口（`meloXHaptic()` 是既有统一出口，见 `ui/MeloXHaptics.kt`）。
    val haptic = meloXHaptic()
    val canDownload = com.lladlam.melox.core.download.MeloXProviderDownloadStore.canDownload(registry, identity.sourceId)
    if (nativeFavoriteOpen && provider is com.lladlam.melox.core.plugin.PluginMusicProvider && favoriteCapability != null) {
        com.lladlam.melox.ui.search.PluginFavoriteDialog(provider, actionTrack) { nativeFavoriteOpen = false }
    }
    // 投稿前先确认（共享库是公开的）；确认后再解析并上传。
    fun uploadCurrentLyrics() {
        haptic(HapticFeedbackType.Confirm)
        actionStatus = null
        actionError = null
        scope.launch {
            val duration = actionTrack.durationMs ?: 0L
            val mediaKey = com.lladlam.melox.playback.PlaybackTrackIdentity.encode(identity)
            val document = MeloXProviderLyricsLoader.shownDocument(mediaKey) ?: runCatching {
                MeloXProviderLyricsLoader.load(
                    context = context,
                    mediaId = mediaKey,
                    title = actionTrack.title,
                    artist = actionTrack.artistText,
                    album = actionTrack.album?.name.orEmpty(),
                    artworkUrl = actionTrack.artworkUrl,
                    durationMs = duration,
                )
            }.getOrNull()
            if (document == null || document.lines.isEmpty()) {
                val feedback = context.getString(R.string.player_lyrics_upload_missing)
                actionError = feedback
                toast(context, feedback)
                return@launch
            }
            val result = MeloXSharedLyrics.upload(
                context = context,
                title = actionTrack.title,
                artist = actionTrack.artistText,
                album = actionTrack.album?.name.orEmpty(),
                durationMs = duration,
                platform = identity.sourceId.value,
                songId = identity.value,
                document = document,
            )
            val feedback = context.getString(result.feedbackRes())
            if (result == MeloXSharedLyrics.UploadResult.Accepted) actionStatus = feedback else actionError = feedback
            toast(context, feedback)
        }
    }

    val downloaded = downloadStore.isDownloaded(identity)
    val downloading = downloadStore.isDownloading(identity)
    val bilibiliOffsetState = if (identity.sourceId.builtIn == MusicSource.Bilibili) {
        BilibiliLyricOffsetStore.state(context, identity.value)
    } else null

    LaunchedEffect(identity, visible, unifiedFavoritesEnabled, unifiedFavoritesRevision) {
        if (visible && unifiedFavoritesEnabled) {
            favoriteKnownState = MeloXUnifiedFavorites.contains(context, actionTrack)
        }
        if (visible && !unifiedFavoritesEnabled && favoriteCapability is com.lladlam.melox.core.music.provider.FavoriteStateCapability) {
            try { favoriteKnownState = favoriteCapability.isFavorite(actionTrack) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) { actionError = failure.message }
        }
    }

    BackHandler(enabled = visible) {
        if (page == ProviderSongActionPage.Main) onDismiss() else page = ProviderSongActionPage.Main
    }

    // 🔴 2026-11-17：主页面改成 ⋯ 旁的液态小菜单（与网易云 MeloXSongActionsOverlay 同源）。
    //   子页（睡眠 / 歌单 / 歌词偏移）仍走大 sheet，用 subPageGate 门控在
    //   小菜单 Popup 完全卸载后才弹 Dialog，杜绝双 Window 同时录制导致的卡死。
    val isMainPage = page == ProviderSongActionPage.Main
    var subPageGate by remember(identity, visible) { mutableStateOf(true) }
    fun openSubPage(target: ProviderSongActionPage) {
        if (isMainPage && subPageGate) subPageGate = false
        page = target
    }

    // 主页面条目（与旧 Main 分支逐条对应；token→MeloXSymbol；喜爱/音源收藏状态换 Star；
    //   去掉「前往专辑 / 前往歌手」——歌名菜单已承载）。
    val videoMenu = state?.coverVideo?.takeIf { pluginSlot == PluginUiSlot.PlayerMenu }?.takeIf { it.showMenu }
    var videoAfterClose by remember(videoMenu) { mutableStateOf<VideoMenuAction?>(null) }
    LaunchedEffect(visible) { if (visible) videoAfterClose = null }
    val mainActions: List<ProviderMoreAction> = buildList {
        videoMenu?.let { session ->
            if (session.canPlayFull) add(ProviderMoreAction(stringResource(R.string.mv_play), MeloXSymbol.Play) {
                videoAfterClose = VideoMenuAction.Play
                onDismiss()
            })
            if (session.canChange) add(ProviderMoreAction(stringResource(R.string.mv_change), MeloXSymbol.Refresh) {
                videoAfterClose = VideoMenuAction.Change
                onDismiss()
            })
            add(ProviderMoreAction(stringResource(if (session.static) R.string.mv_resume else R.string.mv_still), MeloXSymbol.Play) {
                session.toggleStill()
                onDismiss()
            })
        }
        onShowSkyline?.let { openSkyline ->
            add(ProviderMoreAction(stringResource(R.string.player_skyline_lyrics), MeloXSymbol.Lyrics) {
                openSkyline()
                onDismiss()
            })
        }
        if (identity.sourceId.builtIn == MusicSource.Local) {
            add(ProviderMoreAction(
                title = if (recognitionWorking) stringResource(R.string.player_recognizing) else stringResource(R.string.player_recognize),
                symbol = MeloXSymbol.Sparkles,
                enabled = !recognitionWorking,
            ) {
                recognitionWorking = true
                actionStatus = null
                actionError = null
                scope.launch {
                    runCatching {
                        LocalRecognitionCoordinator(context).recognize(identity.value)
                    }.onSuccess { outcome ->
                        actionStatus = outcome.matched?.let {
                            context.getString(R.string.player_matched, it.name, it.artists)
                        } ?: context.getString(R.string.player_no_match)
                        onLocalMetadataChanged()
                    }.onFailure {
                        actionError = it.message ?: context.getString(R.string.player_recognize_failed)
                    }
                    recognitionWorking = false
                }
            })
        }
        if (favoriteCapability != null || unifiedFavoritesEnabled) {
            if (provider is com.lladlam.melox.core.plugin.PluginMusicProvider) {
                if (favoriteCapability != null) {
                    add(ProviderMoreAction("音源收藏状态", MeloXSymbol.Star) { nativeFavoriteOpen = true })
                }
            }
            add(ProviderMoreAction(
                title = when {
                    !unifiedFavoritesEnabled && !providerLoggedIn ->
                        stringResource(R.string.player_login_for_favorites, identity.sourceId.displayName)
                    favoriteWorking -> stringResource(R.string.player_updating_favorites)
                    favoriteKnownState == true -> stringResource(R.string.player_remove_favorite)
                    else -> stringResource(R.string.player_add_favorite)
                },
                symbol = MeloXSymbol.Star,
                enabled = (unifiedFavoritesEnabled || providerLoggedIn) && !favoriteWorking,
                filled = favoriteKnownState == true,
            ) {
                val targetFavorite = favoriteKnownState != true
                if (unifiedFavoritesEnabled) {
                    favoriteKnownState = MeloXUnifiedFavorites.toggle(context, actionTrack)
                    // ★ 2026-11-29 收藏丢库修复：网易端的镜像写入走 NeteaseFavoriteSync
                    //   （应用级协程 + 失败补写队列）。以前是 `scope.launch { runCatching { ... } }`
                    //   挂在界面协程上，关掉玻璃播放页/退后台就被取消 ⇒ 本地歌单有、网易云没有，
                    //   第二天以服务端为准刷新时这首歌就消失。
                    val neteaseId = if (identity.sourceId.builtIn == MusicSource.Netease) {
                        identity.value.toLongOrNull()
                    } else null
                    if (neteaseId != null) {
                        com.lladlam.melox.core.network.NeteaseFavoriteSync.submit(
                            cookie = com.lladlam.melox.core.account.NeteaseSessionStore.readCookie(context),
                            songId = neteaseId,
                            liked = favoriteKnownState == true,
                            queueOffline = true,
                        )
                    }
                    actionStatus = if (favoriteKnownState == true) {
                        context.getString(R.string.player_added_favorite, "弥乐「我喜欢」")
                    } else {
                        context.getString(R.string.player_removed_favorite, "弥乐「我喜欢」")
                    }
                    return@ProviderMoreAction
                }
                val capability = favoriteCapability ?: return@ProviderMoreAction
                favoriteWorking = true
                actionStatus = null
                actionError = null
                scope.launch {
                    runCatching {
                        capability.setFavorite(actionTrack, targetFavorite)
                    }.onSuccess {
                        favoriteKnownState = targetFavorite
                        actionStatus = if (targetFavorite) {
                            context.getString(R.string.player_added_favorite, identity.sourceId.displayName)
                        } else {
                            context.getString(R.string.player_removed_favorite, identity.sourceId.displayName)
                        }
                    }.onFailure { failure ->
                        actionError = failure.message ?: context.getString(R.string.player_favorite_failed)
                    }
                    favoriteWorking = false
                }
            })
        }
        if (downloadCapability != null) {
            add(ProviderMoreAction(
                title = when {
                    downloaded -> stringResource(R.string.player_delete_download)
                    downloading -> stringResource(R.string.player_downloading)
                    else -> stringResource(R.string.player_download_local)
                },
                symbol = if (downloaded) MeloXSymbol.Trash else MeloXSymbol.Download,
                enabled = !downloading,
            ) {
                if (downloaded) downloadStore.remove(identity) else {
                    downloadStore.start(actionTrack)
                    actionStatus = context.getString(R.string.player_download_queued, identity.sourceId.displayName)
                }
            })
        }
        if (playlistWriteCapability != null) {
            add(ProviderMoreAction(
                title = if (providerLoggedIn) stringResource(R.string.player_add_to_playlist) else stringResource(R.string.player_login_for_playlist, identity.sourceId.displayName),
                symbol = MeloXSymbol.AddToPlaylist,
                enabled = providerLoggedIn && !playlistsLoading,
            ) {
                openSubPage(ProviderSongActionPage.Playlists)
                playlistsLoading = true
                actionStatus = null
                actionError = null
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            loadAllMusicPages(key = { it.id }) { page ->
                                playlistWriteCapability.writablePlaylists(page = page, pageSize = 50)
                            }
                        }
                    }.onSuccess { playlists ->
                        writablePlaylists = playlists
                        if (playlists.isEmpty()) actionError = context.getString(R.string.player_no_user_playlists)
                    }.onFailure { failure ->
                        writablePlaylists = emptyList()
                        actionError = failure.message ?: context.getString(R.string.player_writable_playlists_failed)
                    }
                    playlistsLoading = false
                }
            })
        }
        if (state != null) {
            add(ProviderMoreAction(stringResource(R.string.player_sleep_timer), MeloXSymbol.Moon) {
                openSubPage(ProviderSongActionPage.Sleep)
            })
        }
        add(ProviderMoreAction(stringResource(R.string.player_play_next), MeloXSymbol.Next) {
            PlaybackCommands.playNext(context, MeloXLegacyUiBridge.track(actionTrack))
            onDismiss()
        })
        add(ProviderMoreAction(stringResource(R.string.player_add_to_queue), MeloXSymbol.AddToPlaylist) {
            PlaybackCommands.addToQueue(context, MeloXLegacyUiBridge.track(actionTrack))
            onDismiss()
        })
        add(ProviderMoreAction(stringResource(R.string.player_system_share), MeloXSymbol.Share) {
            shareProviderSong(context, actionTrack, identity)
            onDismiss()
        })
        onEditPlaylistTrack?.let { edit ->
            add(ProviderMoreAction(stringResource(R.string.playlist_actions), MeloXSymbol.MoreVertical) {
                onDismiss()
                edit()
            })
        }
        if (identity.sourceId.builtIn == MusicSource.Bilibili) {
            add(ProviderMoreAction(stringResource(R.string.player_lyric_offset), MeloXSymbol.Clock) {
                openSubPage(ProviderSongActionPage.LyricOffset)
            })
        }
        // 只在「刚发生过播放失败」时出现：说清这个平台（以及兜底链）各自为什么不行。
        if (failureReport != null && onShowDiagnostics != null) {
            add(ProviderMoreAction("播放诊断", MeloXSymbol.Info) {
                onShowDiagnostics?.invoke()
            })
        }
    }

    MeloXGlasmioQuickMenu(
        visible = visible && isMainPage,
        onDismiss = onDismiss,
        itemCount = mainActions.size,
        onReopen = onReopen,
        onClosed = {
            subPageGate = true
            videoMenu?.afterMenuClosed(videoAfterClose)
            videoAfterClose = null
        },
    ) { menuBackdrop, _ ->
        mainActions.forEach { action ->
            MeloXQuickMenuRow(
                backdrop = menuBackdrop,
                title = action.title,
                symbol = action.symbol,
                enabled = action.enabled,
                filled = action.filled,
                onClick = action.onClick,
            )
        }
        // 插件向本菜单注册的条目。`itemCount` 仍按 mainActions 计（与 actionStatus 同策），
        // 避免 morph 目标高度因插件数量变化而跳变。
        PluginUiEntries(pluginSlot, resource = identity, compact = true)
        // 主页异步操作（收藏 / 下载 / 识别）的反馈：不占 itemCount（避免 morph 高度跳变），
        // 有内容时追加在滚动区末尾，保证 error 不丢（原大 sheet 里本就显示在这里）。
        if (actionStatus != null || actionError != null) {
            ProviderActionStatus(actionStatus, actionError)
        }
        if (downloadCapability != null) {
            downloadStore.errorFor(identity)?.let {
                Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            }
        }
    }

    // 子页（睡眠 / 选歌单 / 歌词偏移）仍走大玻璃 sheet，门控见 subPageGate 说明。
    GlasmioActionsSheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.player_more_actions),
        visible = visible && !isMainPage && subPageGate,
    ) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                meloXPanelEnter() togetherWith meloXPanelExit()
            },
            modifier = Modifier.fillMaxWidth(),
            label = "provider-song-action-page",
        ) { target ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ProviderActionHeader(
                    track = actionTrack,
                    subtitle = when (target) {
                        ProviderSongActionPage.Main -> stringResource(R.string.player_source_actions, identity.sourceId.displayName)
                        ProviderSongActionPage.Sleep -> stringResource(R.string.player_sleep_timer)
                        ProviderSongActionPage.Playlists -> stringResource(R.string.player_choose_playlist)
                        ProviderSongActionPage.LyricOffset -> stringResource(R.string.player_lyric_offset)
                    },
                )

                GlasmioGroupedList {
                    when (target) {
                        ProviderSongActionPage.Main -> {
                            // ★ 平板双栏专属：⋯ 里补一条进「天际歌词」的通道（2026-10-07）。
                            //   放**第一条**（与 `MeloXSongActionsOverlay` 同位置）—— 它切的是
                            //   "整屏呈现方式"，与下面那一串歌曲操作不是一类。`onShowSkyline`
                            //   为 null（手机 / 竖屏）时整行不渲染，旧菜单逐像素不变。
                            onShowSkyline?.let { openSkyline ->
                                ProviderActionItem(stringResource(R.string.player_skyline_lyrics), "☰") {
                                    openSkyline()
                                    onDismiss()
                                }
                            }
                            if (identity.sourceId.builtIn == MusicSource.Local ||
                                (provider is com.lladlam.melox.core.plugin.PluginMusicProvider &&
                                    com.lladlam.melox.core.plugin.PluginCapability.LocalMedia in provider.manifest.capabilities)) {
                                ProviderActionItem(
                                    title = if (recognitionWorking) stringResource(R.string.player_recognizing) else stringResource(R.string.player_recognize),
                                    symbol = "⌁",
                                    enabled = !recognitionWorking,
                                ) {
                                    recognitionWorking = true
                                    actionStatus = null
                                    actionError = null
                                    scope.launch {
                                        runCatching {
                                            LocalRecognitionCoordinator(context).recognize(identity.value)
                                        }.onSuccess { outcome ->
                                            actionStatus = outcome.matched?.let {
                                                context.getString(R.string.player_matched, it.name, it.artists)
                                            } ?: context.getString(R.string.player_no_match)
                                            onLocalMetadataChanged()
                                        }.onFailure {
                                            actionError = it.message ?: context.getString(R.string.player_recognize_failed)
                                        }
                                        recognitionWorking = false
                                    }
                                }
                            }
                            if ((actionTrack.durationMs ?: 0L) > 0L) {
                                ProviderActionItem(stringResource(R.string.player_lyrics_upload), "⤒") {
                                    haptic(HapticFeedbackType.Confirm)
                                    confirmLyricsUpload = true
                                }
                                ProviderActionItem(stringResource(R.string.player_lyrics_report), "⚑") {
                                    haptic(HapticFeedbackType.Confirm)
                                    actionStatus = null
                                    actionError = null
                                    val ref = MeloXSharedLyrics.refFor(identity.sourceId.value, identity.value)
                                    if (ref == null) {
                                        actionError = context.getString(R.string.player_lyrics_report_not_shared)
                                    } else {
                                        scope.launch {
                                            val reported = MeloXSharedLyrics.report(context, ref, "user report")
                                            val feedback = context.getString(
                                                if (reported) R.string.player_lyrics_report_done
                                                else R.string.player_lyrics_report_failed,
                                            )
                                            if (reported) actionStatus = feedback else actionError = feedback
                                            toast(context, feedback)
                                        }
                                    }
                                }
                                ProviderActionItem(stringResource(R.string.player_lyrics_flag_other), "⇄") {
                                    haptic(HapticFeedbackType.Confirm)
                                    actionStatus = null
                                    actionError = null
                                    val ref = MeloXSharedLyrics.refFor(identity.sourceId.value, identity.value)
                                    if (ref == null) {
                                        actionError = context.getString(R.string.player_lyrics_report_not_shared)
                                    } else {
                                        scope.launch {
                                            val flagged = MeloXSharedLyrics.flag(context, ref)
                                            if (flagged) MeloXProviderLyricsLoader.invalidateSharedCache()
                                            val feedback = context.getString(
                                                if (flagged) R.string.player_lyrics_flag_done
                                                else R.string.player_lyrics_flag_failed,
                                            )
                                            if (flagged) actionStatus = feedback else actionError = feedback
                                            toast(context, feedback)
                                        }
                                    }
                                }
                                MeloXShareLyricsConfirmDialog(
                                    visible = confirmLyricsUpload,
                                    trackTitle = actionTrack.title,
                                    onDismiss = { confirmLyricsUpload = false },
                                    onConfirm = {
                                        confirmLyricsUpload = false
                                        uploadCurrentLyrics()
                                    },
                                )
                            }
                            if (favoriteCapability != null || unifiedFavoritesEnabled) {
                                if (provider is com.lladlam.melox.core.plugin.PluginMusicProvider) {
                                    if (favoriteCapability != null) ProviderActionItem("音源收藏状态", "♡") { nativeFavoriteOpen = true }
                                }
                                ProviderActionItem(
                                    title = when {
                                        !unifiedFavoritesEnabled && !providerLoggedIn ->
                                            stringResource(R.string.player_login_for_favorites, identity.sourceId.displayName)
                                        favoriteWorking -> stringResource(R.string.player_updating_favorites)
                                        favoriteKnownState == true -> stringResource(R.string.player_remove_favorite)
                                        else -> stringResource(R.string.player_add_favorite)
                                    },
                                    symbol = if (favoriteKnownState == true) "♥" else "♡",
                                    enabled = !favoriteWorking && (unifiedFavoritesEnabled ||
                                        (providerLoggedIn && (favoriteCapability !is FavoriteStateCapability || favoriteKnownState != null))),
                                ) {
                                    haptic(HapticFeedbackType.Confirm)
                                    val targetFavorite = favoriteKnownState != true
                                    if (unifiedFavoritesEnabled) {
                                        favoriteKnownState = MeloXUnifiedFavorites.toggle(context, actionTrack)
                                        favoriteWorking = true
                                        actionError = null
                                        // Mirror into the owning provider as well. NetEase's
                                        // library refresh reads /api/song/like/get, so a
                                        // local-only write disappeared on the next refresh.
                                        if (identity.sourceId.builtIn == MusicSource.Netease) {
                                            // 统一走应用级写库：退到后台/关面板都不会取消，
                                            // 失败还会进补写队列。
                                            NeteaseFavoriteSync.submit(
                                                context,
                                                identity.value.toLong(),
                                                favoriteKnownState == true,
                                            ) {
                                                scope.launch { favoriteWorking = false }
                                            }
                                        } else {
                                            favoriteWorking = false
                                        }
                                        actionStatus = if (favoriteKnownState == true) {
                                            context.getString(R.string.player_added_favorite, "弥乐「我喜欢」")
                                        } else {
                                            context.getString(R.string.player_removed_favorite, "弥乐「我喜欢」")
                                        }
                                        return@ProviderActionItem
                                    }
                                    val capability = favoriteCapability ?: return@ProviderActionItem
                                    favoriteWorking = true
                                    actionStatus = null
                                    actionError = null
                                    scope.launch {
                                        runCatching {
                                            capability.setFavorite(actionTrack, targetFavorite)
                                        }.onSuccess {
                                            favoriteKnownState = targetFavorite
                                            actionStatus = if (targetFavorite) {
                                                context.getString(R.string.player_added_favorite, identity.sourceId.displayName)
                                            } else {
                                                context.getString(R.string.player_removed_favorite, identity.sourceId.displayName)
                                            }
                                        }.onFailure { failure ->
                                            actionError = failure.message ?: context.getString(R.string.player_favorite_failed)
                                        }
                                        favoriteWorking = false
                                    }
                                }
                            }

                            if (canDownload || downloaded || downloading) {
                                downloadStore.errorFor(identity)?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
                                val activeProgress = downloadStore.progressFor(identity)
                                val preparingText = stringResource(R.string.library_preparing)
                                val downloadTitle = when {
                                    downloaded -> stringResource(R.string.player_delete_download)
                                    downloading -> activeProgress?.fractionCompleted?.let { fraction ->
                                        "正在下载 ${(fraction * 100).toInt()}%"
                                    } ?: stringResource(R.string.player_downloading)
                                    else -> stringResource(R.string.player_download_local)
                                }
                                val downloadSubtitle = if (downloading && activeProgress != null) {
                                    formatDownloadProgressDetail(
                                        activeProgress.receivedByteCount,
                                        activeProgress.expectedByteCount,
                                        activeProgress.bytesPerSecond,
                                        preparingText,
                                    )
                                } else {
                                    null
                                }
                                val cancelTrailing: (@Composable () -> Unit)? = if (downloading) {
                                    {
                                        Text(
                                            stringResource(R.string.action_cancel),
                                            color = Color(0xFFFF6B72),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.clickable { downloadStore.cancel(identity) }.padding(vertical = 4.dp),
                                        )
                                    }
                                } else {
                                    null
                                }
                                ProviderActionItem(
                                    title = downloadTitle,
                                    subtitle = downloadSubtitle,
                                    symbol = if (downloaded) "✓" else "↓",
                                    enabled = !downloading,
                                    trailing = cancelTrailing,
                                ) {
                                    if (downloaded) downloadStore.remove(identity) else {
                                        downloadStore.start(actionTrack)
                                        actionStatus = context.getString(R.string.player_download_queued, identity.sourceId.displayName)
                                    }
                                }
                                if (downloading) {
                                    MeloXThinProgressBar(
                                        fraction = activeProgress?.fractionCompleted,
                                        modifier = Modifier.padding(start = 50.dp, end = 16.dp, bottom = 10.dp),
                                    )
                                }
                            }

                            if (playlistWriteCapability != null) {
                                ProviderActionItem(
                                    title = if (providerLoggedIn) stringResource(R.string.player_add_to_playlist) else stringResource(R.string.player_login_for_playlist, identity.sourceId.displayName),
                                    symbol = "＋",
                                    enabled = providerLoggedIn && !playlistsLoading,
                                ) {
                                    if (playlistsLoading || registry[identity.sourceId] !== provider) return@ProviderActionItem
                                    page = ProviderSongActionPage.Playlists
                                    playlistsLoading = true
                                    actionStatus = null
                                    actionError = null
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                loadAllMusicPages(key = { it.id }, allowEmptyPages = true) { page ->
                                                    playlistWriteCapability.writablePlaylists(page = page, pageSize = 50)
                                                }
                                            }
                                        }.onSuccess { playlists ->
                                            if (registry[identity.sourceId] === provider) {
                                                writablePlaylists = playlists
                                                if (playlists.isEmpty()) actionError = context.getString(R.string.player_no_user_playlists)
                                            }
                                        }.onFailure { failure ->
                                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                                            if (registry[identity.sourceId] === provider) {
                                                writablePlaylists = emptyList()
                                                actionError = failure.message ?: context.getString(R.string.player_writable_playlists_failed)
                                            }
                                        }
                                        playlistsLoading = false
                                    }
                                }
                            }

                            if (state != null) ProviderActionItem(stringResource(R.string.player_sleep_timer), "◷") { page = ProviderSongActionPage.Sleep }
                            if (identity.sourceId.builtIn != null || downloaded ||
                                provider?.supports(com.lladlam.melox.core.music.provider.MusicCapability.Playback) == true) {
                                ProviderActionItem(stringResource(R.string.player_play_next), "▷") {
                                    PlaybackCommands.playNext(context, MeloXLegacyUiBridge.track(actionTrack))
                                    onDismiss()
                                }
                                ProviderActionItem(stringResource(R.string.player_add_to_queue), "+") {
                                    PlaybackCommands.addToQueue(context, MeloXLegacyUiBridge.track(actionTrack))
                                    onDismiss()
                                }
                            }
                            ProviderActionItem(stringResource(R.string.player_system_share), "↗") {
                                shareProviderSong(context, actionTrack, identity)
                                onDismiss()
                            }
                            onEditPlaylistTrack?.let { edit ->
                                ProviderActionItem(stringResource(R.string.playlist_actions), "•••") { onDismiss(); edit() }
                            }
                            if (identity.sourceId.builtIn != MusicSource.Bilibili && !actionTrack.album?.name.isNullOrBlank() && onNavigateSearch != null) {
                                ProviderActionItem(stringResource(R.string.player_go_album, actionTrack.album!!.name), "▣") {
                                    val target = actionTrack.album.name
                                    MeloXSearchLaunchBus.post(target, MeloXSearchKind.Albums)
                                    onDismiss()
                                    onNavigateSearch(target, MeloXSearchKind.Albums)
                                }
                            }
                            if (identity.sourceId.builtIn != MusicSource.Bilibili && actionTrack.artists.isNotEmpty() && onNavigateSearch != null) {
                                ProviderActionItem(stringResource(R.string.player_go_artist, actionTrack.artistText), "♬") {
                                    val target = actionTrack.artists.first().name
                                    MeloXSearchLaunchBus.post(target, MeloXSearchKind.Artists)
                                    onDismiss()
                                    onNavigateSearch(target, MeloXSearchKind.Artists)
                                }
                            }

                        }
                        ProviderSongActionPage.Sleep -> {
                            listOf(15, 30, 45, 60, 90).forEach { minutes ->
                                ProviderActionItem(stringResource(R.string.player_sleep_minutes, minutes), "◷") {
                                    state?.setSleepTimer(minutes)
                                    onDismiss()
                                }
                            }
                            if (state != null && state.sleepTimerEndRealtimeMs > 0L) {
                                val remainingMinutes = ((state.sleepTimerEndRealtimeMs - System.currentTimeMillis()) / 60_000L)
                                    .coerceAtLeast(1L).toInt()
                                ProviderActionItem(
                                    stringResource(R.string.player_sleep_remaining, remainingMinutes),
                                    "◷",
                                ) {}
                                ProviderActionItem(
                                    stringResource(
                                        R.string.player_sleep_end_at,
                                        android.text.format.DateFormat.getTimeFormat(context)
                                            .format(java.util.Date(state.sleepTimerEndRealtimeMs)),
                                    ),
                                    "◷",
                                ) {}
                                ProviderActionItem(stringResource(R.string.player_cancel_sleep), "×") {
                                    state.cancelSleepTimer()
                                    onDismiss()
                                }
                            }
                            ProviderActionItem(stringResource(R.string.player_back), "‹") { page = ProviderSongActionPage.Main }
                        }

                        ProviderSongActionPage.Playlists -> {
                            if (playlistSyncCapability != null && providerLoggedIn) {
                                ProviderActionItem(
                                    title = stringResource(R.string.player_new_playlist),
                                    symbol = "＋",
                                    enabled = !playlistWriteWorking,
                                ) {
                                    newPlaylistName = ""
                                    showCreatePlaylist = true
                                }
                            }
                            when {
                                playlistsLoading -> ProviderActionItem(stringResource(R.string.player_loading_writable), "…", enabled = false) {}
                                writablePlaylists.isEmpty() -> ProviderActionItem(stringResource(R.string.player_no_writable), "—", enabled = false) {}
                                else -> writablePlaylists.forEach { playlist ->
                                    ProviderActionItem(
                                        title = playlist.title,
                                        symbol = "▣",
                                        enabled = !playlistWriteWorking,
                                    ) {
                                        val capability = playlistWriteCapability ?: return@ProviderActionItem
                                        playlistWriteWorking = true
                                        actionError = null
                                        actionStatus = null
                                        scope.launch {
                                            runCatching {
                                                capability.addTrackToPlaylist(actionTrack, playlist)
                                            }.onSuccess {
                                                actionStatus = context.getString(R.string.player_added_to_playlist, playlist.title)
                                                page = ProviderSongActionPage.Main
                                            }.onFailure { failure ->
                                                actionError = failure.message ?: context.getString(R.string.player_add_playlist_failed)
                                            }
                                            playlistWriteWorking = false
                                        }
                                    }
                                }
                            }
                            ProviderActionItem(stringResource(R.string.player_back), "‹") { page = ProviderSongActionPage.Main }
                        }

                        ProviderSongActionPage.LyricOffset,
                        ProviderSongActionPage.Main -> Unit
                    }
                    // ★ 2026-12-12（上游 b145355c）：主菜单页直接给 Bilibili 歌词偏移入口，
                    //   不必再翻进「歌词偏移」子页。逻辑与子页那份完全一致（同一 store）。
                    if (target == ProviderSongActionPage.Main && identity.sourceId.builtIn == MusicSource.Bilibili) {
                        val persistedOffset = bilibiliOffsetState?.value ?: 0
                        var displayedOffset by remember(identity.value, persistedOffset) {
                            mutableIntStateOf(persistedOffset)
                        }
                        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.player_lyric_offset), fontWeight = FontWeight.SemiBold)
                                Text(
                                    when {
                                        displayedOffset == 0 -> stringResource(R.string.player_lyric_sync)
                                        displayedOffset > 0 -> stringResource(R.string.player_lyric_ahead, displayedOffset)
                                        else -> stringResource(R.string.player_lyric_behind, displayedOffset)
                                    },
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
                                    fontSize = 12.sp,
                                )
                            }
                            MeloXLiquidSlider(
                                value = displayedOffset.toFloat(),
                                onTransientValueChange = { raw ->
                                    displayedOffset = raw.toInt()
                                },
                                onValueChange = { quantized ->
                                    displayedOffset = quantized.toInt()
                                    BilibiliLyricOffsetStore.write(context, identity.value, quantized.toInt())
                                },
                                valueRange = -5_000f..5_000f,
                                stepSize = 100f,
                                visibilityThreshold = 1f,
                                contentDescription = stringResource(R.string.player_lyric_offset),
                            )
                        }
                    }
                }

                if (target == ProviderSongActionPage.LyricOffset && identity.sourceId.builtIn == MusicSource.Bilibili) {
                    val persistedOffset = bilibiliOffsetState?.value ?: 0
                    var displayedOffset by remember(identity.value, persistedOffset) {
                        mutableIntStateOf(persistedOffset)
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.player_lyric_offset), fontWeight = FontWeight.SemiBold)
                            Text(
                                when {
                                    displayedOffset == 0 -> stringResource(R.string.player_lyric_sync)
                                    displayedOffset > 0 -> stringResource(R.string.player_lyric_ahead, displayedOffset)
                                    else -> stringResource(R.string.player_lyric_behind, displayedOffset)
                                },
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
                                fontSize = 12.sp,
                            )
                        }
                        MeloXLiquidSlider(
                            value = displayedOffset.toFloat(),
                            onTransientValueChange = { raw ->
                                displayedOffset = raw.toInt()
                            },
                            onValueChange = { quantized ->
                                displayedOffset = quantized.toInt()
                                BilibiliLyricOffsetStore.write(context, identity.value, quantized.toInt())
                            },
                            valueRange = -5_000f..5_000f,
                            stepSize = 100f,
                            visibilityThreshold = 1f,
                            contentDescription = stringResource(R.string.player_lyric_offset),
                        )
                    }
                    ProviderActionItem(stringResource(R.string.player_back), "‹") { page = ProviderSongActionPage.Main }
                }

                ProviderActionStatus(actionStatus, actionError)
                if (showCreatePlaylist) {
                    AlertDialog(
                        onDismissRequest = { if (!playlistWriteWorking) showCreatePlaylist = false },
                        title = { Text(stringResource(R.string.player_new_playlist)) },
                        text = {
                            OutlinedTextField(
                                value = newPlaylistName,
                                onValueChange = { newPlaylistName = it },
                                singleLine = true,
                                label = { Text(stringResource(R.string.player_playlist_name)) },
                            )
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !playlistWriteWorking,
                                onClick = {
                                    if (playlistWriteWorking) return@TextButton
                                    val sync = playlistSyncCapability ?: return@TextButton
                                    val write = playlistWriteCapability ?: return@TextButton
                                    val name = newPlaylistName.trim().ifBlank {
                                        context.getString(R.string.player_new_playlist)
                                    }
                                    playlistWriteWorking = true
                                    actionError = null
                                    actionStatus = null
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                val created = sync.createPlaylist(name)
                                                write.addTrackToPlaylist(actionTrack, created)
                                                created
                                            }
                                        }.onSuccess { created ->
                                            showCreatePlaylist = false
                                            actionStatus = context.getString(R.string.player_added_to_playlist, created.title)
                                            page = ProviderSongActionPage.Main
                                        }.onFailure { failure ->
                                            actionError = failure.message ?: context.getString(R.string.player_playlist_create_failed)
                                        }
                                        playlistWriteWorking = false
                                    }
                                },
                            ) {
                                Text(stringResource(R.string.player_create_and_add))
                            }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !playlistWriteWorking,
                                onClick = { showCreatePlaylist = false },
                            ) {
                                Text(stringResource(android.R.string.cancel))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderActionStatus(
    status: String?,
    error: String?,
) {
    status?.let { message ->
        Text(
            message,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f),
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
    error?.let { message ->
        Text(
            message,
            color = Color(0xFFFF8A80),
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ProviderActionHeader(
    track: MusicTrack,
    subtitle: String,
) {
    val foreground = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = track.artworkUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(52.dp),
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                track.title.ifBlank { stringResource(R.string.player_now_playing) },
                color = foreground,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artistText,
                color = foreground.copy(alpha = 0.58f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                color = foreground.copy(alpha = 0.38f),
                fontSize = 10.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ProviderActionItem(
    title: String,
    symbol: String,
    /** 可选副标题（如「下载中 42%」）。 */
    subtitle: String? = null,
    enabled: Boolean = true,
    /** 行尾附加操作（如下载进度里的「取消」）。 */
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    // ★ 2026-11-11：与网易云那条 ⋯ 菜单统一成 Glasmio 新菜单的行样式。
    GlasmioListRow(
        title = title,
        subtitle = subtitle,
        leading = {
            MeloXActionIcon(
                token = symbol,
                color = LocalGlassColors.current.content.copy(alpha = if (enabled) .86f else .38f),
                enabled = enabled,
                modifier = Modifier.size(22.dp),
            )
        },
        trailing = trailing,
        enabled = enabled,
        showTopSeparator = true,
        showDisclosure = false,
        onClick = if (enabled) onClick else null,
    )
}

private fun shareProviderSong(
    context: Context,
    track: MusicTrack,
    identity: MusicResourceId,
) {
    val text = songActionShareText(track, identity, context.getString(R.string.player_now_playing))
    val intent = Intent.createChooser(
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        },
        context.getString(R.string.player_share_song),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

/** 菜单里的歌词操作即使面板被关掉也要看得见结果：统一用 Toast。 */
private fun toast(context: android.content.Context, text: String) {
    android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
}
