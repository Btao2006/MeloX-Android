package com.lladlam.melox.ui.player

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.lladlam.melox.playback.PlaybackTrackIdentity
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.lyrics.MeloXSharedLyrics
import com.lladlam.melox.ui.state.rememberRetainedPageState

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.lladlam.melox.R
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.audio.MusicQualityPreferences
import com.lladlam.melox.core.download.MeloXDownloadPlaylistRef
import com.lladlam.melox.core.download.MeloXDownloadStore
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.readSourceFavoriteState
import com.lladlam.melox.core.music.provider.MeloXUnifiedFavorites
import com.lladlam.melox.core.network.MeloXCommentRepliesPage
import com.lladlam.melox.core.network.MeloXListenTogetherRoom
import com.lladlam.melox.core.network.MeloXMusicComment
import com.lladlam.melox.core.network.MeloXSearchKind
import com.lladlam.melox.core.network.MeloXUserPlayRecord
import com.lladlam.melox.core.network.MeloXUserPlayRecordPeriod
import com.lladlam.melox.ui.song.MeloXSongDetailActivity
import com.lladlam.melox.ui.song.MeloXSongWikiActivity
import com.lladlam.melox.core.network.MeloXWikiSection
import com.lladlam.melox.core.network.NeteaseMusicOperationsClient
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.core.network.NeteaseSocialExtrasClient
import com.lladlam.melox.playback.MeloXListenTogetherCoordinator
import com.lladlam.melox.playback.PlaybackCommands
import com.lladlam.melox.playback.PlaybackFailureCenter
import com.lladlam.melox.ui.glass.MeloXActionIcon
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.animation.meloXPanelEnter
import com.lladlam.melox.ui.animation.meloXPanelExit
import com.lladlam.melox.ui.glass.glasmio.LocalGlasmioBackdrop
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioActionSheetContent
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SongActionPage {
    Main,
    Sleep,
    AddToPlaylist,
    CreatePlaylist,
    Comments,
    CommentReplies,
    ShareContacts,
    ListeningRank,
    Wiki,
    ListenTogether,
}

private data class MeloXMoreAction(
    val title: String,
    val symbol: MeloXSymbol,
    val filled: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun MeloXSongActionsOverlay(
    song: SearchSong,
    queue: List<SearchSong>,
    visible: Boolean,
    onDismiss: () -> Unit,
    playbackState: MeloXPlaybackUiState? = null,
    playerMenu: Boolean = false,
    onNavigateSearch: ((String, MeloXSearchKind) -> Unit)? = null,
    sourcePlaylist: MeloXDownloadPlaylistRef? = null,
    sourceOwnedPlaylistId: Long? = null,
    onSourcePlaylistChanged: (() -> Unit)? = null,
    // ★ 「天际歌词」入口（2026-10-07）。只有平板双栏传得进来，见
    //   [MeloXNowPlayingActionsSheet] 同名声明的注释；为 null 时本行不渲染。
    onShowSkyline: (() -> Unit)? = null,
    // 🔴 2026-11-16（打断动画）：收起动画中点击 ⋯ 按钮 ⇒ 反向重开（库锚点豁免回调），
    //   由宿主把 showActions 重新置 true。
    onReopen: (() -> Unit)? = null,
    onEditPlaylistTrack: (() -> Unit)? = null,
    onCollapsePlayer: (() -> Unit)? = null,
    // 「播放诊断」入口：只有最近一次播放失败时才会出现在菜单里，由宿主负责渲染面板。
    onShowDiagnostics: (() -> Unit)? = null,
) {
    song.providerTrack?.let { track ->
        MeloXProviderSongActionsOverlay(
            state = playbackState,
            identity = track.id,
            track = track,
            visible = visible,
            onDismiss = onDismiss,
            onNavigateSearch = onNavigateSearch,
            onShowSkyline = onShowSkyline,
            onEditPlaylistTrack = onEditPlaylistTrack,
            onShowDiagnostics = onShowDiagnostics,
        )
        return
    }
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val cookieProvider = remember(app) { { NeteaseSessionStore.readCookie(app) } }
    val library = remember(app) { NeteaseLibraryClient(cookieProvider = cookieProvider, context = app) }
    val ops = remember(app) { NeteaseMusicOperationsClient(cookieProvider = cookieProvider, context = app) }
    val social = remember(app) { NeteaseSocialExtrasClient(cookieProvider = cookieProvider, context = app) }
    val account = remember(app) { NeteaseSearchClient(cookieProvider = cookieProvider) }

    val downloads = remember(app) { MeloXDownloadStore.get(app) }
    // 最近一次播放失败。有值且宿主接了这个回调时，菜单里才会出现「播放诊断」——
    // 正常播放时菜单逐项不变，不打扰用户。
    val failureReport by PlaybackFailureCenter.latest.collectAsState()

    var page by rememberSaveable(song.id, visible) { mutableStateOf(SongActionPage.Main) }
    var confirmLyricsUpload by remember(song.id, visible) { mutableStateOf(false) }
    var busy by remember(song.id, visible) { mutableStateOf(false) }
    var message by remember(song.id, visible) { mutableStateOf<String?>(null) }
    // 歌词上传 / 举报等动作的触感出口（`meloXHaptic()` 是既有统一出口，见 `ui/MeloXHaptics.kt`）。
    val haptic = com.lladlam.melox.ui.meloXHaptic()

    fun uploadCurrentLyrics() {
        haptic(HapticFeedbackType.Confirm)
        if (busy) return
        busy = true
        scope.launch {
            val identity = MusicResourceId(MusicSource.Netease, song.id.toString())
            val mediaKey = PlaybackTrackIdentity.encode(identity)
            val document = MeloXProviderLyricsLoader.shownDocument(mediaKey) ?: runCatching {
                MeloXProviderLyricsLoader.load(
                    context = context,
                    mediaId = mediaKey,
                    title = song.name,
                    artist = song.artists,
                    album = song.album,
                    artworkUrl = song.artworkUrl,
                    durationMs = song.durationMs,
                )
            }.getOrNull()
            if (document == null || document.lines.isEmpty()) {
                val feedback = context.getString(R.string.player_lyrics_upload_missing)
                message = feedback
                toast(context, feedback)
                busy = false
                return@launch
            }
            val result = MeloXSharedLyrics.upload(
                context = context,
                title = song.name,
                artist = song.artists,
                album = song.album,
                durationMs = song.durationMs,
                platform = identity.sourceId.value,
                songId = identity.value,
                document = document,
            )
            val feedback = context.getString(result.feedbackRes())
            message = feedback
            toast(context, feedback)
            busy = false
        }
    }
    var liked by remember(song.id, visible) { mutableStateOf<Boolean?>(null) }
    var writablePlaylists by remember(song.id, visible) { mutableStateOf<List<NeteasePlaylistSummary>>(emptyList()) }
    var newPlaylistName by rememberSaveable(song.id, visible) { mutableStateOf("") }
    var newPlaylistPrivate by rememberSaveable(song.id, visible) { mutableStateOf(false) }
    var hotComments by rememberRetainedPageState(song.id, visible) { mutableStateOf<List<MeloXMusicComment>>(emptyList()) }
    var comments by rememberRetainedPageState(song.id, visible) { mutableStateOf<List<MeloXMusicComment>>(emptyList()) }
    var commentsPage by rememberRetainedPageState(song.id, visible) { mutableStateOf<com.lladlam.melox.core.network.MeloXCommentsPage?>(null) }
    var selectedComment by rememberRetainedPageState(song.id, visible) { mutableStateOf<MeloXMusicComment?>(null) }
    var repliesPage by rememberRetainedPageState(song.id, visible) { mutableStateOf<MeloXCommentRepliesPage?>(null) }
    var shareContacts by remember(song.id, visible) { mutableStateOf<List<com.lladlam.melox.core.network.MeloXMessageContact>>(emptyList()) }
    var playRecordPeriod by rememberSaveable(song.id, visible) { mutableStateOf(MeloXUserPlayRecordPeriod.Week) }
    var playRecords by rememberRetainedPageState(song.id, visible) { mutableStateOf<List<MeloXUserPlayRecord>>(emptyList()) }
    var wiki by rememberRetainedPageState(song.id, visible) { mutableStateOf<List<MeloXWikiSection>>(emptyList()) }
    val togetherState by MeloXListenTogetherCoordinator.state(app).collectAsState()
    val listenRoom = togetherState.room
    var invitationText by remember(visible) { mutableStateOf("") }

    val unifiedFavoritesEnabled = MeloXUnifiedFavorites.enabled(app)
    val unifiedFavoritesRevision = MeloXUnifiedFavorites.revision
    LaunchedEffect(visible, song.id, unifiedFavoritesEnabled, unifiedFavoritesRevision) {
        if (!visible) return@LaunchedEffect
        if (unifiedFavoritesEnabled) {
            liked = MeloXUnifiedFavorites.contains(app, MeloXUnifiedFavorites.fromNetease(song))
            return@LaunchedEffect
        }
        runCatching {
            liked = readSourceFavoriteState(app, MusicResourceId(MusicSource.Netease, song.id.toString()))
        }
    }
    LaunchedEffect(visible, playbackState != null) { if (!visible) return@LaunchedEffect; if (playbackState != null) MeloXListenTogetherCoordinator.ensureStarted(app) }

    suspend fun loadOwnedPlaylists() {
        busy = true
        message = null
        runCatching {
            val profile = account.accountProfile()
            withContext(Dispatchers.IO) { library.userPlaylistsBlocking(profile.userId) }
                .filter { it.creatorUserId == profile.userId }
        }.onSuccess { writablePlaylists = it }
            .onFailure { message = it.message ?: context.getString(R.string.player_playlists_failed) }
        busy = false
    }

    suspend fun loadComments(append: Boolean = false) { busy = true; message = null; val current = commentsPage; val offset = if (append) current?.nextOffset ?: comments.size else 0; val before = if (append) current?.beforeTime ?: 0L else 0L; runCatching { social.songComments(song.id, offset, before) }.onSuccess { loaded -> if (append) comments = (comments + loaded.comments).distinctBy(MeloXMusicComment::id) else { hotComments = loaded.hotComments; comments = loaded.comments }; commentsPage = loaded.copy(comments = comments, nextOffset = comments.size) }.onFailure { message = it.message ?: context.getString(R.string.player_comments_failed) }; busy = false }
    suspend fun loadShareContacts() { busy = true; message = null; runCatching { val profile = account.accountProfile(); ops.messageContacts(profile.userId) }.onSuccess { shareContacts = it }.onFailure { message = it.message ?: context.getString(R.string.player_contacts_failed) }; busy = false }

    suspend fun loadReplies(parent: MeloXMusicComment, append: Boolean) {
        busy = true
        message = null
        val current = repliesPage
        val requestTime = if (append) current?.nextTime ?: -1L else -1L
        runCatching { social.songCommentReplies(song.id, parent.id, requestTime) }
            .onSuccess { loaded ->
                repliesPage = if (!append || current == null) {
                    loaded
                } else {
                    loaded.copy(
                        ownerComment = loaded.ownerComment ?: current.ownerComment,
                        replies = (current.replies + loaded.replies).distinctBy(MeloXMusicComment::id),
                        totalCount = maxOf(current.totalCount, loaded.totalCount),
                    )
                }
            }
            .onFailure { message = it.message ?: context.getString(R.string.player_replies_failed) }
        busy = false
    }

    suspend fun loadPlayRecords(period: MeloXUserPlayRecordPeriod) {
        busy = true
        message = null
        playRecordPeriod = period
        runCatching {
            val profile = account.accountProfile()
            social.userPlayRecords(profile.userId, period)
        }.onSuccess { playRecords = it }
            .onFailure { message = it.message ?: context.getString(R.string.player_rank_failed) }
        busy = false
    }

    suspend fun loadWiki() {
        busy = true
        message = null
        runCatching { ops.songWiki(song.id) }
            .onSuccess { wiki = it }
            .onFailure { message = it.message ?: context.getString(R.string.player_wiki_failed) }
        busy = false
    }

    BackHandler(enabled = visible) {
        page = when (page) {
            SongActionPage.CommentReplies -> SongActionPage.Comments
            SongActionPage.Main -> {
                onDismiss()
                SongActionPage.Main
            }
            else -> SongActionPage.Main
        }
    }

    // ★ 2026-11-11（用户口径 · 第二轮）：⋯ **主菜单**改成 Glasmio 的**小菜单**
    //   —— ⋯ 旁弹出的 264dp 液态玻璃下拉卡（`GlasmioMenu`），不再是旧的底部大 sheet。
    //   条目 44dp 紧凑行、模糊/折射/内高光/阴影同源、`DropdownMorphSpring` 弹簧展开收起。
    //   子页（睡眠 / 歌单 / 评论 / 一起听… 内容较重的流程）仍走下方 `GlasmioActionsSheet`
    //   （大号玻璃 sheet）—— 功能、条目、闭包全部保持不变，只是主入口变小菜单。
    val isMainPage = page == SongActionPage.Main
    // 🔴🔴 2026-11-13（「点击一起听整个软件卡住」根因链）：
    //   点「一起听 / 睡眠 / 加歌单 / 评论…」任一子页入口 → `page` 切子页 →
    //   本页下方 `GlasmioActionsSheet`（**Dialog 独立 Window**）的 visible 立即变 true，
    //   而上方 `MeloXGlasmioQuickMenu`（GlasmioMenu **Popup 独立 Window**）因
    //   `visible && isMainPage` 变 false 才**开始**收场（液体 morph ~600ms）。
    //   ⇒ 两个独立 Window + 两份整屏玻璃背板录制/采样在 ~600ms 内**同时**跑，
    //     vivo（GPU 共享、驱动吃紧）上 RenderThread 帧超时 = 整进程 ANR「卡住」。
    //   ⛔ 旧设想「先进子页、后关小菜单」就是双 Window 重叠，不能要。
    //   ⇒ 门控子页 sheet：**小菜单完全收场（Popup 卸载）后才允许弹 Dialog**。
    //     `subPageGate` 由 QuickMenu 的 `onClosed` 回调打开（见下方接线）。
    //   ⚠ 时序（IosMenus.kt 收起分支实证）：`expanded=false` 后 `coroutineScope`
    //     会**等全部收起动画完成**才执行 `release()/popupAlive=false/onClosed`
    //     ⇒ `onClosed` 触发时 Popup 已同步卸载，subPageGate 放行 = 结构上无双窗口。
    var subPageGate by remember(song.id, visible) { mutableStateOf(true) }
    // ⚠⚠ 关闸必须在**入口 onClick 里同步执行**（与 `page = ...` 同帧）：
    //   若等下面的 `LaunchedEffect(page)` 下一帧再关，点子页那一帧 sheet 的
    //   `visible && !isMainPage && subPageGate` 会读到旧值 true ⇒ Dialog 先 attach
    //   一帧、下一帧才 dismiss —— 正是要消除的双 Window 重叠（哪怕一帧）。
    //   openSubPage 关闭上一轮 LaunchedEffect 门控的写法（已废弃）。
    // ⚠⚠ 关闸只作用于「QuickMenu 展开期点子页」这一种场景：此时 QuickMenu 的
    //   Popup 正在收场、必须等它卸载完再让 sheet（Dialog）弹出。
    //   而 sheet 已经显示后的内部跳转（返回主菜单 → 再进子页）⛔ 不能关闸：
    //   那会让 sheet 永远停在 hidden 态不显示。区分条件 = QuickMenu 此刻是否仍
    //   可见（= 主菜单在展示、还没切走）。用「是否来自 QuickMenu 展开态」表达：
    //   只有 `subPageGate` 仍为 true（上一次未关过、说明还在 QuickMenu 会话）
    //   且尚未进入任何子页（`isMainPage`）时才关。
    fun openSubPage(target: SongActionPage) {
        if (isMainPage && subPageGate) {
            // QuickMenu 展开态点子页：先关闸等 Popup 卸载，再切页（无双窗口）。
            subPageGate = false
        }
        // sheet 已显示（isMainPage=false）：QuickMenu 已卸载、gate 早已放行，
        // 子页间/返回后切换属于 sheet 内部导航，不关闸。
        page = target
    }
    // 主页面条目（与旧版逐条一致；顺序：先「移出歌单 / 一起听」，再常规操作）。
    // 🔴 2026-11-17（用户：「歌名菜单跟大菜单有重叠的两个选项从大菜单里去掉」）：
    //   「前往专辑 / 前往歌手」已由歌名菜单（MeloXPlaybackTitleMenu 的「专辑 / 艺人」
    //   两项）承载，大菜单里保留会重复 ⇒ 从大菜单删掉这两项（leading 只剩
    //   移出歌单 / 一起听）。itemCount 随 mainActions.size 自动收缩。
    val videoMenu = playbackState?.coverVideo?.takeIf { playerMenu && it.showMenu }
    var videoAfterClose by remember(videoMenu) { mutableStateOf<VideoMenuAction?>(null) }
    LaunchedEffect(visible) { if (visible) videoAfterClose = null }
    val mainActions: List<MeloXMoreAction> = run {
        val leading = listOfNotNull(
            sourceOwnedPlaylistId?.let { playlistId ->
                MeloXMoreAction(
                    stringResource(R.string.player_remove_from_playlist),
                    MeloXSymbol.Trash,
                ) {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            runCatching { ops.removeSongFromPlaylist(song.id, playlistId) }
                                .onSuccess { onSourcePlaylistChanged?.invoke(); onDismiss() }
                                .onFailure { message = it.message ?: context.getString(R.string.player_remove_song_failed) }
                            busy = false
                        }
                    }
                }
            },
            if (playbackState != null) MeloXMoreAction(
                stringResource(R.string.player_listen_together),
                MeloXSymbol.RadioWaves,
            ) { openSubPage(SongActionPage.ListenTogether) } else null,
        )
        val actions = listOfNotNull(
            onShowSkyline?.let { openSkyline ->
                MeloXMoreAction(stringResource(R.string.player_skyline_lyrics), MeloXSymbol.Lyrics) {
                    openSkyline()
                    onDismiss()
                }
            },
            MeloXMoreAction(stringResource(R.string.player_sleep_timer), MeloXSymbol.Moon) { openSubPage(SongActionPage.Sleep) },
            MeloXMoreAction(stringResource(R.string.player_play_next), MeloXSymbol.Next) {
                if (playbackState == null) PlaybackCommands.playNext(context, song)
                onDismiss()
            },
            MeloXMoreAction(stringResource(R.string.player_add_to_queue), MeloXSymbol.AddToPlaylist) {
                if (playbackState != null) playbackState.addCurrentToQueue() else PlaybackCommands.addToQueue(context, song)
                onDismiss()
            },
            MeloXMoreAction(if (downloads.contains(song.id)) stringResource(R.string.player_delete_download) else stringResource(R.string.player_download_song), if (downloads.contains(song.id)) MeloXSymbol.Trash else MeloXSymbol.Download) {
                if (downloads.contains(song.id)) downloads.remove(song.id) else downloads.start(song, MusicQualityPreferences.read(app), sourcePlaylist)
            },
            MeloXMoreAction(stringResource(R.string.player_add_to_playlist), MeloXSymbol.AddToPlaylist) {
                openSubPage(SongActionPage.AddToPlaylist)
                scope.launch { loadOwnedPlaylists() }
            },
            MeloXMoreAction(if (liked == true) stringResource(R.string.player_unlike) else stringResource(R.string.player_like), MeloXSymbol.Star, filled = liked == true) {
                // ★ 2026-11-29 收藏丢库修复：网易端的写入统一走 NeteaseFavoriteSync
                //   （应用级协程 + 失败补写队列），不再挂在本界面协程上被取消。
                if (unifiedFavoritesEnabled) {
                    // 先翻本地歌单（界面立即可见），再以本地最终状态同步到网易云。
                    liked = MeloXUnifiedFavorites.toggle(app, MeloXUnifiedFavorites.fromNetease(song))
                    com.lladlam.melox.core.network.NeteaseFavoriteSync.submit(
                        cookie = NeteaseSessionStore.readCookie(app),
                        songId = song.id,
                        liked = liked == true,
                        queueOffline = true,
                    )
                    return@MeloXMoreAction
                }
                val desired = liked != true
                liked = desired
                com.lladlam.melox.core.network.NeteaseFavoriteSync.submit(
                    cookie = NeteaseSessionStore.readCookie(app),
                    songId = song.id,
                    liked = desired,
                    queueOffline = true,
                )
            },
            MeloXMoreAction(stringResource(R.string.player_system_share), MeloXSymbol.Share) { shareSong(context, song); onDismiss() },
            MeloXMoreAction(stringResource(R.string.player_share_netease_friends), MeloXSymbol.Mail) { openSubPage(SongActionPage.ShareContacts); scope.launch { loadShareContacts() } },
            MeloXMoreAction(stringResource(R.string.player_share_timeline), MeloXSymbol.Message) {
                if (!busy) {
                    busy = true
                    scope.launch {
                        runCatching { social.shareSongToTimeline(song.id) }
                            .onSuccess { message = context.getString(R.string.player_shared_timeline) }
                            .onFailure { message = it.message ?: context.getString(R.string.player_share_timeline_failed) }
                        busy = false
                    }
                }
            },
            MeloXMoreAction(stringResource(R.string.player_view_comments), MeloXSymbol.Comment) { openSubPage(SongActionPage.Comments); scope.launch { loadComments(false) } },
            MeloXMoreAction(stringResource(R.string.player_not_interested), MeloXSymbol.Xmark) {
                busy = true
                scope.launch {
                    runCatching { ops.markSongNotInterested(song.id) }
                        .onSuccess { message = context.getString(R.string.player_not_interested_done) }
                        .onFailure { message = it.message ?: context.getString(R.string.player_not_interested_failed) }
                    busy = false
                }
            },
            MeloXMoreAction(stringResource(R.string.player_listening_rank), MeloXSymbol.Clock) { openSubPage(SongActionPage.ListeningRank); scope.launch { loadPlayRecords(MeloXUserPlayRecordPeriod.Week) } },
            MeloXMoreAction(stringResource(R.string.song_detail_title), MeloXSymbol.Info) {
                MeloXSongDetailActivity.launch(context, song)
                onDismiss()
            },
            // 🔴🔴 2026-12-16 修「播放页点不开歌曲百科」：
            //   ① 必须先**收起播放页**再打开：百科页走 `startMeloXPage` →
            //      `openMeloXDetailPage` → `detailPaneState.open`，是 **App 内嵌子页**
            //      （不是独立 Activity），不收起就会开在播放页覆盖层**下面**，看起来像没反应。
            //      与子页路径（`SongActionPage.Main` 里那一条）保持完全一致的时序。
            //   ② 非网易云曲目**不再静默**：`MeloXSongWikiActivity.launch` 里
            //      `neteaseWikiSongId(song) ?: return` 会直接返回，这里先 toast 出原因，
            //      让用户知道「为什么点不开」，而不是以为按钮坏了。
            MeloXMoreAction(stringResource(R.string.player_wiki), MeloXSymbol.Book) {
                val wikiId = com.lladlam.melox.ui.song.neteaseWikiSongId(song)
                if (wikiId == null) {
                    onDismiss()
                    val source = song.providerTrack?.id?.sourceId?.builtIn?.displayName
                        ?: com.lladlam.melox.core.music.model.MusicSource.Netease.displayName
                    runCatching {
                        android.widget.Toast.makeText(
                            context,
                            "歌曲百科仅支持网易云曲目（当前：$source）",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                } else {
                    onDismiss()
                    onCollapsePlayer?.invoke()
                    scope.launch {
                        kotlinx.coroutines.delay(320)
                        MeloXSongWikiActivity.launch(context, song)
                    }
                }
            },
            // 只在「刚发生过播放失败」时出现：说清每个平台各自为什么不行。
            if (failureReport != null && onShowDiagnostics != null) {
                MeloXMoreAction("播放诊断", MeloXSymbol.Info) {
                    onShowDiagnostics?.invoke()
                }
            } else null,
        )
        val videoActions = buildList {
            videoMenu?.let { session ->
                if (session.canPlayFull) add(MeloXMoreAction(stringResource(R.string.mv_play), MeloXSymbol.Play) {
                    videoAfterClose = VideoMenuAction.Play
                    onDismiss()
                })
                if (session.canChange) add(MeloXMoreAction(stringResource(R.string.mv_change), MeloXSymbol.Refresh) {
                    videoAfterClose = VideoMenuAction.Change
                    onDismiss()
                })
                add(MeloXMoreAction(stringResource(if (session.static) R.string.mv_resume else R.string.mv_still), MeloXSymbol.Play) {
                    session.toggleStill()
                    onDismiss()
                })
            }
        }
        videoActions + leading + actions
    }
    MeloXGlasmioQuickMenu(
        visible = visible && isMainPage,
        onDismiss = onDismiss,
        itemCount = mainActions.size,
        // 🔴 2026-11-16（打断动画）：收起动画中点中 ⋯ 按钮 ⇒ 反向重开。上抛给宿主
        //   把 showActions 重新置 true，菜单从当前形态立即反向展开（库原生 retarget）。
        onReopen = onReopen,
        // 🔴 2026-11-13（「点击一起听卡死」）：小菜单完全收场（Popup 卸载）后，
        //   子页 sheet（Dialog 独立 Window）才允许弹出 —— 见 `subPageGate` 的说明。
        //   ⚠ `onClosed` 走库的关闭分支（`transitionStarted → onClosed`），收起时也触发，
        //     此时 page 已回 Main，子页 sheet 本来就不该显示，放行无害。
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
                filled = action.filled,
                onClick = action.onClick,
            )
        }
    }
    // 子页仍走大玻璃 sheet（`visible && !isMainPage` ⇒ 主页面时它整块不显示）。
    // 🔴 2026-11-13（「点击一起听卡死」）：sheet 是 Dialog 独立 Window，绝不能与
    //   QuickMenu 的 Popup 同时出现 —— 见 `subPageGate` 说明。这里把可见性再接一层闸：
    //   小菜单未完全卸载（subPageGate=false）时 sheet 不弹，等 onClosed 放行后再弹。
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
            label = "song-action-page",
        ) { target ->
                    val isMainPage = target == SongActionPage.Main
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            // ★ 主页面交给 `GlasmioActionSheetContent`（官方排版：headline 标题 +
                            //   subheadline 副标题 + 自动包一层 GlasmioGroupedList），它自带
                            //   16dp/18dp 内边距 ⇒ 外层这里必须归零，否则双内边距。
                            .padding(
                                horizontal = if (isMainPage) 0.dp else 18.dp,
                                vertical = if (isMainPage) 0.dp else 18.dp,
                            ),
                    ) {
                        if (!isMainPage) {
                            ActionHeader(
                                song,
                                when (target) {
                                    SongActionPage.Main -> stringResource(R.string.player_action_title)
                                    SongActionPage.Sleep -> stringResource(R.string.player_sleep_timer)
                                    SongActionPage.AddToPlaylist -> stringResource(R.string.player_add_to_playlist)
                                    SongActionPage.CreatePlaylist -> stringResource(R.string.player_create_playlist)
                                    SongActionPage.Comments -> stringResource(R.string.player_comments)
                                    SongActionPage.CommentReplies -> stringResource(R.string.player_comment_replies)
                                    SongActionPage.ShareContacts -> stringResource(R.string.player_share_netease_friends)
                                    SongActionPage.ListeningRank -> stringResource(R.string.player_listening_rank)
                                    SongActionPage.Wiki -> stringResource(R.string.player_wiki)
                                    SongActionPage.ListenTogether -> stringResource(R.string.player_listen_together)
                                },
                            )
                        }
                        message?.let {
                            Text(
                                it,
                                color = Color(0xFFFF8A90),
                                fontSize = 12.sp,
                                // 主页面外层内边距已归零 ⇒ 这里自己补上，否则贴着面板边。
                                modifier = Modifier.padding(
                                    horizontal = if (isMainPage) 24.dp else 0.dp,
                                    vertical = 4.dp,
                                ),
                            )
                        }

                        when (target) {
                            SongActionPage.Main -> {
                                // ★ 平板双栏专属：⋯ 里补一条进「天际歌词」的通道（2026-10-07）。
                                //   放**第一条** —— 它切的是"整屏呈现方式"，与下面那一串歌曲操作不是
                                //   一类，混在中间会找不到。`onShowSkyline == null`（手机 / 竖屏）时
                                //   `listOfNotNull` 直接滤掉 ⇒ 那两端的菜单逐像素不变。
                                val actions = listOfNotNull(
                                    onShowSkyline?.let { openSkyline ->
                                        MeloXMoreAction(stringResource(R.string.player_skyline_lyrics), MeloXSymbol.Lyrics) {
                                            openSkyline()
                                            onDismiss()
                                        }
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_sleep_timer), MeloXSymbol.Moon) { page = SongActionPage.Sleep },
                                    MeloXMoreAction(stringResource(R.string.player_play_next), MeloXSymbol.Next) {
                                        if (playbackState == null) PlaybackCommands.playNext(context, song)
                                        onDismiss()
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_add_to_queue), MeloXSymbol.AddToPlaylist) {
                                        if (playbackState != null) playbackState.addCurrentToQueue() else PlaybackCommands.addToQueue(context, song)
                                        onDismiss()
                                    },
                                    MeloXMoreAction(if (downloads.contains(song.id)) stringResource(R.string.player_delete_download) else stringResource(R.string.player_download_song), if (downloads.contains(song.id)) MeloXSymbol.Trash else MeloXSymbol.Download) {
                                        if (downloads.contains(song.id)) downloads.remove(song.id) else downloads.start(song, MusicQualityPreferences.read(app), sourcePlaylist)
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_add_to_playlist), MeloXSymbol.AddToPlaylist) {
                                        page = SongActionPage.AddToPlaylist
                                        scope.launch { loadOwnedPlaylists() }
                                    },
MeloXMoreAction(if (liked == true) stringResource(R.string.player_unlike) else stringResource(R.string.player_like), MeloXSymbol.Star, filled = liked == true) {
                                        val desired = liked != true
                                        // ★ 2026-11-29 收藏丢库修复：网易端的写入统一走
                                        //   NeteaseFavoriteSync（应用级协程 + 队列补写）。
                                        //   以前这里 `scope.launch { runCatching { ops.setSongLiked } }`
                                        //   挂在界面协程上，退后台/关播放页就被取消——界面看着喜欢了，
                                        //   网易云端一条记录都没有，第二天就「被移除」。
                                        if (unifiedFavoritesEnabled) {
                                            // 先翻本地歌单（界面立即可见），再把最终意图交给同步器。
                                            liked = MeloXUnifiedFavorites.toggle(app, MeloXUnifiedFavorites.fromNetease(song))
                                            // ⚠ 本地翻完可能又点了一次，以本地最终状态为准，而不是
                                            //   闭包里的 desired（那样会把用户的第二次点击冲掉）。
                                            val finalDesired = liked == true
                                            com.lladlam.melox.core.network.NeteaseFavoriteSync.submit(
                                                cookie = NeteaseSessionStore.readCookie(app),
                                                songId = song.id,
                                                liked = finalDesired,
                                                queueOffline = true,
                                            )
                                            return@MeloXMoreAction
                                        }
                                        liked = desired
                                        com.lladlam.melox.core.network.NeteaseFavoriteSync.submit(
                                            cookie = NeteaseSessionStore.readCookie(app),
                                            songId = song.id,
                                            liked = desired,
                                            queueOffline = true,
                                        )
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_lyrics_upload), MeloXSymbol.ArrowUp) {
                                        haptic(HapticFeedbackType.Confirm)
                                        confirmLyricsUpload = true
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_lyrics_report), MeloXSymbol.Info) {
                                        haptic(HapticFeedbackType.Confirm)
                                        val identity = MusicResourceId(MusicSource.Netease, song.id.toString())
                                        val ref = MeloXSharedLyrics.refFor(identity.sourceId.value, identity.value)
                                        if (ref == null) {
                                            message = context.getString(R.string.player_lyrics_report_not_shared)
                                        } else if (!busy) {
                                            busy = true
                                            scope.launch {
                                                val reported = MeloXSharedLyrics.report(context, ref, "user report")
                                                val feedback = context.getString(
                                                    if (reported) R.string.player_lyrics_report_done else R.string.player_lyrics_report_failed,
                                                )
                                                message = feedback
                                                toast(context, feedback)
                                                busy = false
                                            }
                                        }
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_lyrics_flag_other), MeloXSymbol.Refresh) {
                                        haptic(HapticFeedbackType.Confirm)
                                        val identity = MusicResourceId(MusicSource.Netease, song.id.toString())
                                        val ref = MeloXSharedLyrics.refFor(identity.sourceId.value, identity.value)
                                        if (ref == null) {
                                            message = context.getString(R.string.player_lyrics_report_not_shared)
                                        } else if (!busy) {
                                            busy = true
                                            scope.launch {
                                                val flagged = MeloXSharedLyrics.flag(context, ref)
                                                if (flagged) MeloXProviderLyricsLoader.invalidateSharedCache()
                                                val feedback = context.getString(
                                                    if (flagged) R.string.player_lyrics_flag_done else R.string.player_lyrics_flag_failed,
                                                )
                                                message = feedback
                                                toast(context, feedback)
                                                busy = false
                                            }
                                        }
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_system_share), MeloXSymbol.Share) { shareSong(context, song); onDismiss() },
                                    MeloXMoreAction(stringResource(R.string.player_share_netease_friends), MeloXSymbol.Mail) { page = SongActionPage.ShareContacts; scope.launch { loadShareContacts() } },
                                    MeloXMoreAction(stringResource(R.string.player_share_timeline), MeloXSymbol.Message) {
                                        if (!busy) {
                                            busy = true
                                            scope.launch {
                                                runCatching { social.shareSongToTimeline(song.id) }
                                                    .onSuccess { message = context.getString(R.string.player_shared_timeline) }
                                                    .onFailure { message = it.message ?: context.getString(R.string.player_share_timeline_failed) }
                                                busy = false
                                            }
                                        }
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_view_comments), MeloXSymbol.Comment) { page = SongActionPage.Comments; scope.launch { loadComments(false) } },
                                    MeloXMoreAction(stringResource(R.string.player_not_interested), MeloXSymbol.Xmark) {
                                        busy = true
                                        scope.launch {
                                            runCatching { ops.markSongNotInterested(song.id) }
                                                .onSuccess { message = context.getString(R.string.player_not_interested_done) }
                                                .onFailure { message = it.message ?: context.getString(R.string.player_not_interested_failed) }
                                            busy = false
                                        }
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_listening_rank), MeloXSymbol.Clock) { page = SongActionPage.ListeningRank; scope.launch { loadPlayRecords(MeloXUserPlayRecordPeriod.Week) } },
                                    MeloXMoreAction(stringResource(R.string.song_detail_title), MeloXSymbol.Info) {
                                        MeloXSongDetailActivity.launch(context, song)
                                        onDismiss()
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_album), MeloXSymbol.MusicNote) {
                                        // Collapse the full player first so the inline album
                                        // page animates over a stable dock/mini-player.
                                        val albumId = song.albumId?.takeIf { it > 0L }
                                        onDismiss()
                                        if (albumId != null) {
                                            onCollapsePlayer?.invoke()
                                            scope.launch {
                                                kotlinx.coroutines.delay(320)
                                                com.lladlam.melox.ui.collection.MeloXCollectionDetailActivity.launchAlbum(
                                                    context,
                                                    com.lladlam.melox.core.network.MeloXAlbumSummary(
                                                        id = albumId,
                                                        name = song.album.ifBlank { song.name },
                                                        artworkUrl = song.artworkUrl,
                                                        artistText = song.artists,
                                                        type = null,
                                                    ),
                                                )
                                            }
                                        }
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_wiki), MeloXSymbol.Book) {
                                        onDismiss()
                                        onCollapsePlayer?.invoke()
                                        scope.launch {
                                            kotlinx.coroutines.delay(320)
                                            MeloXSongWikiActivity.launch(context, song)
                                        }
                                    },
                                )
                                // ★ 2026-11-11：整页条目收进**同一个** Glasmio grouped list。
                                //   旧版是「裸 ActionItem × N + 一张 iOS 分组卡」混排；
                                //   换成官方新菜单后必须是一张卡，否则分隔线与圆角会断开。
                                //   顺序保持旧版：先「移出歌单 / 一起听 / 专辑 / 歌手」，再 actions。
                                val leadingActions = listOfNotNull(
                                    sourceOwnedPlaylistId?.let { playlistId ->
                                        MeloXMoreAction(
                                            stringResource(R.string.player_remove_from_playlist),
                                            MeloXSymbol.Trash,
                                        ) {
                                            if (!busy) {
                                                busy = true
                                                scope.launch {
                                                    runCatching { ops.removeSongFromPlaylist(song.id, playlistId) }
                                                        .onSuccess { onSourcePlaylistChanged?.invoke(); onDismiss() }
                                                        .onFailure { message = it.message ?: context.getString(R.string.player_remove_song_failed) }
                                                    busy = false
                                                }
                                            }
                                        }
                                    },
                                    if (playbackState != null) MeloXMoreAction(
                                        stringResource(R.string.player_listen_together),
                                        MeloXSymbol.RadioWaves,
                                    ) { page = SongActionPage.ListenTogether } else null,
                                    if (song.album.isNotBlank() && onNavigateSearch != null) MeloXMoreAction(
                                        stringResource(R.string.player_go_album, song.album),
                                        MeloXSymbol.Library,
                                    ) {
                                        onDismiss()
                                        onNavigateSearch(song.album, MeloXSearchKind.Albums)
                                    } else null,
                                    if (song.artists.isNotBlank() && onNavigateSearch != null) MeloXMoreAction(
                                        stringResource(R.string.player_go_artist, song.artists),
                                        MeloXSymbol.Person,
                                    ) {
                                        onDismiss()
                                        onNavigateSearch(song.artists.substringBefore(" / "), MeloXSearchKind.Artists)
                                    } else null,
                                )
                                val allActions = leadingActions + actions
                                // ★ 2026-11-11（第二轮）：主页面条目已改由小菜单
                                //   `MeloXGlasmioQuickMenu` 渲染（在 sheet 之外、更早声明）。
                                //   这里位于大 sheet 的 Main 分支，只会在「子页 → 主」回退的那一瞬
                                //   作为 `AnimatedContent` 的离场帧被短暂组合 ⇒ 故意不画列表，
                                //   避免旧版大列表闪一下。`allActions` 仍算出来保证闭包引用不悬空。
                                if (allActions.isEmpty()) Unit
                                // ★ 2026-12-13（上游 0.8.0 歌词共享）：上传确认对话框必须挂在组合树里，
                                //   否则点「分享歌词」只会改状态、不弹窗。放在主列表之后、与 fork 的小菜单渲染并存。
                                MeloXShareLyricsConfirmDialog(
                                    visible = confirmLyricsUpload,
                                    trackTitle = song.name,
                                    onDismiss = { confirmLyricsUpload = false },
                                    onConfirm = {
                                        confirmLyricsUpload = false
                                        uploadCurrentLyrics()
                                    },
                                )
                            }

                            SongActionPage.Sleep -> {
                                val state = playbackState
                                if (state != null) {
                                    listOf(15, 30, 45, 60, 90).forEach { minutes ->
                                        ActionItem(stringResource(R.string.player_sleep_minutes, minutes), "◷") { state.setSleepTimer(minutes); onDismiss() }
                                    }
                                    if (state.sleepTimerEndRealtimeMs > 0L) {
                                        val remainingMinutes = ((state.sleepTimerEndRealtimeMs - System.currentTimeMillis()) / 60_000L)
                                            .coerceAtLeast(1L).toInt()
                                        ActionItem(stringResource(R.string.player_sleep_remaining, remainingMinutes), "◷") {}
                                        ActionItem(
                                            stringResource(
                                                R.string.player_sleep_end_at,
                                                android.text.format.DateFormat.getTimeFormat(context)
                                                    .format(java.util.Date(state.sleepTimerEndRealtimeMs)),
                                            ),
                                            "◷",
                                        ) {}
                                        ActionItem(stringResource(R.string.player_cancel_sleep), "×") { state.cancelSleepTimer(); onDismiss() }
                                    }
                                }
                                ActionItem(stringResource(R.string.player_back), "‹") { page = SongActionPage.Main }
                            }

                            SongActionPage.AddToPlaylist -> {
                                if (busy) LoadingRow(stringResource(R.string.player_loading_playlists))
                                ActionItem(stringResource(R.string.player_new_playlist), "+") {
                                    message = null
                                    page = SongActionPage.CreatePlaylist
                                }
                                writablePlaylists.forEach { playlist ->
                                    Row(
                                        Modifier.fillMaxWidth().height(58.dp).clickable(enabled = !busy) {
                                            busy = true
                                            scope.launch {
                                                runCatching {
                                                    if (playlist.specialType == 5) {
                                                        // 「我喜欢的音乐」必须走 song/like：
                                                        // playlist/manipulate/tracks 写进去的歌，
                                                        // 服务端 like/get 可能读不到（用户实测
                                                        // 660 vs 659，缺的正是这样加的一首）。
                                                        // ★ 2026-11-29：走 NeteaseFavoriteSync，
                                                        //   别让这次写入随 scope 取消而丢失。
                                                        if (unifiedFavoritesEnabled) {
                                                            MeloXUnifiedFavorites.set(
                                                                app,
                                                                MeloXUnifiedFavorites.fromNetease(song),
                                                                true,
                                                            )
                                                        }
                                                        com.lladlam.melox.core.network.NeteaseFavoriteSync.submit(
                                                            cookie = NeteaseSessionStore.readCookie(app),
                                                            songId = song.id,
                                                            liked = true,
                                                            queueOffline = true,
                                                        )
                                                    } else {
                                                        ops.addSongToPlaylist(song.id, playlist.id)
                                                    }
                                                }
                                                    .onSuccess { onDismiss() }
                                                    .onFailure { message = it.message }
                                                busy = false
                                            }
                                        },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AsyncImage(
                                            playlist.coverUrl,
                                            null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(46.dp).padding(2.dp),
                                        )
                                        Spacer(Modifier.size(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(playlist.name, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(stringResource(R.string.player_track_count, playlist.trackCount), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f), fontSize = 12.sp)
                                        }
                                    }
                                }
                                if (!busy && writablePlaylists.isEmpty() && message == null) {
                                    Text(stringResource(R.string.player_no_writable_playlists), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f), modifier = Modifier.padding(12.dp))
                                }
                                ActionItem(stringResource(R.string.player_back), "‹") { page = SongActionPage.Main }
                            }

                            SongActionPage.CreatePlaylist -> {
                                Text(
                                    stringResource(R.string.player_create_playlist),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f), RoundedCornerShape(14.dp))
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (newPlaylistName.isBlank()) {
                                        Text(stringResource(R.string.player_playlist_name), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .42f), fontSize = 16.sp)
                                    }
                                    BasicTextField(
                                        value = newPlaylistName,
                                        onValueChange = { newPlaylistName = it.take(40) },
                                        enabled = !busy,
                                        singleLine = true,
                                        textStyle = androidx.compose.ui.text.TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                ActionItem(
                                    if (newPlaylistPrivate) stringResource(R.string.player_playlist_private) else stringResource(R.string.player_playlist_public),
                                    if (newPlaylistPrivate) "▣" else "◎",
                                ) { newPlaylistPrivate = !newPlaylistPrivate }
                                ActionItem(stringResource(R.string.player_create_and_add), "✓") {
                                    if (!busy && newPlaylistName.isNotBlank()) {
                                        busy = true
                                        message = null
                                        scope.launch {
                                            runCatching {
                                                val created = ops.createPlaylist(newPlaylistName, newPlaylistPrivate)
                                                ops.addSongToPlaylist(song.id, created.id)
                                                created
                                            }.onSuccess {
                                                onSourcePlaylistChanged?.invoke()
                                                onDismiss()
                                            }.onFailure { message = it.message ?: context.getString(R.string.player_playlist_create_failed) }
                                            busy = false
                                        }
                                    }
                                }
                                ActionItem(stringResource(R.string.player_back_to_playlists), "‹") { page = SongActionPage.AddToPlaylist }
                            }

                            SongActionPage.Comments -> {
                                if (busy && comments.isEmpty()) LoadingRow(stringResource(R.string.player_loading_comments))
                                if (hotComments.isNotEmpty()) Text(stringResource(R.string.player_hot_comments), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f), fontSize = 12.sp)
                                LazyColumn(Modifier.fillMaxWidth().height(360.dp)) {
                                    items(hotComments, key = { "hot-${it.id}" }) { c -> Column(Modifier.fillMaxWidth().clickable { selectedComment = c; repliesPage = null; page = SongActionPage.CommentReplies; scope.launch { loadReplies(c, false) } }.padding(vertical = 9.dp)) { CommentRow(c) } }
                                    if (comments.isNotEmpty()) item { Text(stringResource(R.string.player_latest_comments, commentsPage?.totalCount ?: comments.size), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f), fontSize = 12.sp) }
                                    items(comments, key = { "latest-${it.id}" }) { c -> Column(Modifier.fillMaxWidth().clickable { selectedComment = c; repliesPage = null; page = SongActionPage.CommentReplies; scope.launch { loadReplies(c, false) } }.padding(vertical = 9.dp)) { CommentRow(c) } }
                                }
                                if (commentsPage?.hasMore == true) ActionItem(stringResource(R.string.player_load_more_comments), "+") { if (!busy) scope.launch { loadComments(true) } }
                                ActionItem(stringResource(R.string.player_back), "‹") { page = SongActionPage.Main }
                            }
                            SongActionPage.ShareContacts -> {
                                if (busy && shareContacts.isEmpty()) LoadingRow(stringResource(R.string.player_loading_contacts))
                                LazyColumn(Modifier.fillMaxWidth().height(350.dp)) { items(shareContacts, key = { "share-${it.id}" }) { contact -> Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { busy = true; scope.launch { runCatching { social.sendSongToUser(song.id, contact.id) }.onSuccess { message = context.getString(R.string.player_sent_to, contact.name); page = SongActionPage.Main }.onFailure { message = it.message ?: context.getString(R.string.player_send_failed) }; busy = false } }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { AsyncImage(contact.avatarUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp)); Column(Modifier.weight(1f).padding(start = 10.dp)) { Text(contact.name, color = Color.White); if (contact.signature.isNotBlank()) Text(contact.signature, color = Color.White.copy(alpha = .45f), fontSize = 11.sp, maxLines = 1) } } } }
                                ActionItem(stringResource(R.string.player_back), "‹") { page = SongActionPage.Main }
                            }
                            SongActionPage.CommentReplies -> {
                                val parent = selectedComment
                                val replies = repliesPage
                                if (parent != null) {
                                        Text(stringResource(R.string.player_original_comment), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f), fontSize = 12.sp)
                                    CommentRow(replies?.ownerComment ?: parent)
                                }
                                if (busy && replies == null) LoadingRow(stringResource(R.string.player_loading_replies))
                                LazyColumn(Modifier.fillMaxWidth().height(280.dp)) {
                                    items(replies?.replies.orEmpty(), key = { it.id }) { reply -> CommentRow(reply) }
                                }
                                replies?.let {
                                    Text(
                                        if (it.totalCount > 0) stringResource(R.string.player_all_replies, it.totalCount) else stringResource(R.string.player_no_replies),
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f),
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    )
                                    if (it.hasMore && parent != null) {
                                        ActionItem(stringResource(R.string.player_load_more_replies), "+") {
                                            if (!busy) scope.launch { loadReplies(parent, append = true) }
                                        }
                                    }
                                }
                                ActionItem(stringResource(R.string.player_back_to_comments), "‹") { page = SongActionPage.Comments }
                            }

                            SongActionPage.ListeningRank -> {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    RankPeriodButton(
                                        title = stringResource(R.string.player_rank_week),
                                        selected = playRecordPeriod == MeloXUserPlayRecordPeriod.Week,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        if (!busy) scope.launch { loadPlayRecords(MeloXUserPlayRecordPeriod.Week) }
                                    }
                                    RankPeriodButton(
                                        title = stringResource(R.string.player_rank_all_time),
                                        selected = playRecordPeriod == MeloXUserPlayRecordPeriod.AllTime,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        if (!busy) scope.launch { loadPlayRecords(MeloXUserPlayRecordPeriod.AllTime) }
                                    }
                                }
                                if (busy) LoadingRow(stringResource(R.string.player_loading_rank))
                                LazyColumn(Modifier.fillMaxWidth().height(330.dp)) {
                                    items(playRecords, key = { it.song.id }) { record ->
                                        Row(
                                            Modifier.fillMaxWidth().clickable {
                                                val songs = playRecords.map(MeloXUserPlayRecord::song)
                                                PlaybackCommands.playQueue(context, songs, record.song.id)
                                                onDismiss()
                                            }.padding(vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            AsyncImage(
                                                record.song.artworkUrl,
                                                null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(44.dp).padding(2.dp),
                                            )
                                            Spacer(Modifier.size(10.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(record.song.name, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(record.song.artists, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Text(stringResource(R.string.player_play_count, record.playCount), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f), fontSize = 12.sp)
                                        }
                                    }
                                }
                                if (!busy && playRecords.isEmpty() && message == null) {
                                    Text(stringResource(R.string.player_rank_empty), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f), modifier = Modifier.padding(12.dp))
                                }
                                ActionItem(stringResource(R.string.player_back), "‹") { page = SongActionPage.Main }
                            }

                            SongActionPage.Wiki -> {
                                if (busy) LoadingRow(stringResource(R.string.player_loading_wiki))
                                LazyColumn(Modifier.fillMaxWidth().height(360.dp)) {
                                    items(wiki, key = { it.title + it.lines.hashCode() }) { section ->
                                        Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                                            Text(section.title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                            section.lines.forEach { line ->
                                                Text(line, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .70f), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                                            }
                                        }
                                    }
                                }
                                if (!busy && wiki.isEmpty() && message == null) {
                                    Text(stringResource(R.string.player_wiki_empty), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f), modifier = Modifier.padding(12.dp))
                                }
                                ActionItem(stringResource(R.string.player_back), "‹") { page = SongActionPage.Main }
                            }

                            SongActionPage.ListenTogether -> {
                                val room = listenRoom
                                if (room == null) {
                                    Text(
                                        stringResource(R.string.player_listen_together_hint),
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(6.dp, 6.dp, 6.dp, 12.dp),
                                    )
                                    ActionItem(stringResource(R.string.player_listen_together_start), "◎") {
                                        if (!busy) {
                                            busy = true
                                            message = null
                                            scope.launch {
                                                runCatching {
                                                    val created = ops.createListenTogetherRoom()
                                                    val profile = account.accountProfile()
                                                    val ids = queue.map(SearchSong::id).filter { it > 0L }.ifEmpty { listOf(song.id) }
                                                    ops.reportListenTogetherPlaylist(created.id, profile.userId, ids, 1)
                                                    created
                                                }.onSuccess { MeloXListenTogetherCoordinator.adoptRoom(app, it) }.onFailure { message = it.message ?: context.getString(R.string.player_room_create_failed) }
                                                busy = false
                                            }
                                        }
                                    }
                                    BasicTextField(
                                        value = invitationText,
                                        onValueChange = { invitationText = it },
                                        singleLine = true,
                                        // ⚠ 底色是 onSurface 派生的（随主题反色），占位符也走 onSurface；
                                        // 输入文字写死白色 ⇒ 浅色主题下白字压在浅灰胶囊上看不见。
                                        textStyle = androidx.compose.ui.text.TextStyle(
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 14.sp,
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                                        decorationBox = { inner ->
                                            Box(
                                                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)
                                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f), RoundedCornerShape(14.dp))
                                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                            ) {
                                                if (invitationText.isBlank()) {
                                                    Text(stringResource(R.string.player_invite_placeholder), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .38f), fontSize = 14.sp)
                                                }
                                                inner()
                                            }
                                        },
                                    )
                                    ActionItem(stringResource(R.string.player_join_room), "→") {
                                        val parsed = parseListenTogetherInvitation(invitationText)
                                        if (parsed == null) message = context.getString(R.string.player_invite_invalid)
                                        else if (!busy) {
                                            busy = true
                                            message = null
                                            scope.launch {
                                                runCatching { ops.joinListenTogetherRoom(parsed.first, parsed.second) }
                                                    .onSuccess { MeloXListenTogetherCoordinator.adoptRoom(app, it) }
                                                    .onFailure { message = it.message ?: context.getString(R.string.player_join_room_failed) }
                                                busy = false
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        stringResource(R.string.player_room_members, room.id, room.users.size.coerceAtLeast(1)),
                                         color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f),
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(6.dp),
                                    )
                                    room.users.forEach { member ->
                                        Text("• ${member.name}", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
                                    }
                                    Text(
                                        when (togetherState.phase) { MeloXListenTogetherCoordinator.Phase.Reconnecting -> stringResource(R.string.player_reconnecting, togetherState.consecutiveFailures); MeloXListenTogetherCoordinator.Phase.Connected -> stringResource(R.string.player_sync_enabled); MeloXListenTogetherCoordinator.Phase.Idle -> stringResource(R.string.player_restoring_room) },
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f),
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                    ActionItem(stringResource(R.string.player_share_room), "↗") { shareListenTogether(context, song.id, room) }
                                    ActionItem(stringResource(R.string.player_end_room), "×") {
                                        if (!busy) {
                                            busy = true
                                            scope.launch {
                                                runCatching { ops.endListenTogetherRoom(room.id) }
                                                    .onSuccess { MeloXListenTogetherCoordinator.clearRoom(app) }
                                                    .onFailure { message = it.message ?: context.getString(R.string.player_end_room_failed) }
                                                busy = false
                                            }
                                        }
                                    }
                                }
                                if (busy) LoadingRow(stringResource(R.string.player_connecting_together))
                                ActionItem(stringResource(R.string.player_back), "‹") { page = SongActionPage.Main }
                            }
                        }
        }
    }

}

}

/**
 * ⋯ 菜单的 Glasmio 玻璃外壳（iOS 26/27 modal sheet）。
 *
 * ⚠ 必须在这里注入 `LocalGlassColors` / `LocalGlassAppearance`：
 *   `GlasmioBottomSheet` 与 `GlasmioGroupedList` / `GlasmioListRow` 的配色全部读
 *   `LocalGlassColors.current`，而播放页这棵子树**不在**底栏的 Glasmio 主题范围内
 *   （`MeloXGlasmioOfficialChrome` 的 CompositionLocalProvider 只包住底栏本身）。
 * ⚠ 背板：优先用 App 级 Glasmio 录制背板（`LocalGlasmioBackdrop`，由 MeloXApp 根节点
 *   provide）；拿不到时退回 `LocalBlurBackdrop`（正是 `GlasmioBottomSheet` 的默认值）。
 */
@Composable
internal fun GlasmioActionsSheet(
    onDismiss: () -> Unit,
    title: String,
    visible: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isDark = isMeloXDarkTheme()
    val glassColors = remember(isDark) { defaultGlassColors(isDark) }
    // 🔴🔴 `GlasmioBottomSheet` 内部是 `Dialog`（`usePlatformDefaultWidth=false`，独立 window）。
    //   `LocalGlassBackdrop` / `LocalBlurBackdrop` 的默认值都是 **error(...)**（不是空背板），
    //   所以「不传 backdrop」或「传 null 后回退到 LocalBlurBackdrop」都会在组合期直接抛异常。
    //   ⇒ 必须永远传一个非空 Backdrop：有 App 级录制背板就用它，没有就现场建一个空层
    //     （空层只出玻璃底色，不采样内容，但绝不抛）。
    //   ⚠ **不要再自己包 `rememberCrossWindowBackdrop`**：`GlasmioSheetSurface` 内部
    //     已经包过了（IosOverlays.kt:「Modal sheet surfaces render in a separate dialog
    //     window … sample it with window-space coordinates」），外面再包一层是纯冗余。
    val backdrop = LocalGlasmioBackdrop.current ?: rememberLayerBackdrop()
    CompositionLocalProvider(
        LocalGlassColors provides glassColors,
        LocalGlassAppearance provides GlassAppearance(),
    ) {
        GlasmioBottomSheet(
            onDismissRequest = onDismiss,
            // ★ 常驻挂载 + `visible` 驱动：Glasmio 的 sheet 有自己的隐藏动画
            //   （`sheetState.hide()` → `presented=false` → 自动从树上摘掉 Dialog）。
            //   ⛔ 不要用 `if (visible)` 包住整个调用 —— 那样一点关闭就瞬间消失、
            //   看不到官方的退场 spring（「展开细节」的一半在这里）。
            visible = visible,
            skipPartiallyExpanded = true,
            fitContent = true,
            backdrop = backdrop,
            title = title,
        ) {
            content()
        }
    }
}

@Composable
private fun ActionHeader(song: SearchSong, title: String) {
    val foreground = MaterialTheme.colorScheme.onSurface
    Text(title, color = foreground.copy(alpha = .58f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Text(
        song.name,
        color = foreground,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 3.dp, bottom = 10.dp),
    )
}

@Composable
private fun ActionItem(title: String, symbol: String, onClick: () -> Unit) {
    val foreground = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().height(46.dp).clickable(onClick = onClick).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            MeloXActionIcon(
                token = symbol,
                modifier = Modifier.size(20.dp),
                color = foreground.copy(alpha = 0.86f),
            )
        }
        Text(title, color = foreground, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun CommentRow(comment: MeloXMusicComment) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 6.dp)) {
        Text(comment.user, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Text(comment.content, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .9f), fontSize = 14.sp, modifier = Modifier.padding(top = 3.dp))
        if (comment.timeText.isNotBlank() || comment.likedCount > 0L) {
            Text(
                listOf(comment.timeText.takeIf(String::isNotBlank), "♡ ${comment.likedCount}").filterNotNull().joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .42f),
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun RankPeriodButton(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (selected) .18f else .07f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (selected) 1f else .6f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun LoadingRow(text: String) {
    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
        Spacer(Modifier.size(10.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
    }
}

private fun shareSong(context: Context, song: SearchSong) {
    val url = "https://music.163.com/song?id=${song.id}"
    runCatching {
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${song.name} - ${song.artists}\n$url"),
                context.getString(R.string.player_share_song),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun parseListenTogetherInvitation(value: String): Pair<String, String>? =
    com.lladlam.melox.core.network.parseNeteaseListenTogetherInvitation(value)
        ?.let { it.roomId to it.inviterId }

private fun shareListenTogether(context: Context, songId: Long, room: MeloXListenTogetherRoom) {
    val inviter = room.creatorId.ifBlank { room.users.firstOrNull()?.id.orEmpty() }
    val url = "https://st.music.163.com/listen-together/share/?songId=$songId&roomId=${Uri.encode(room.id)}&inviterId=${Uri.encode(inviter)}"
    runCatching {
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url),
                context.getString(R.string.player_share_together_invite),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** 歌词相关操作的统一反馈：菜单关闭后也要看得见。 */
private fun toast(context: android.content.Context, text: String) {
    android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
}
