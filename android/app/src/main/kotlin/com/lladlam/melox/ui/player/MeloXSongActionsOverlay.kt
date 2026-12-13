package com.lladlam.melox.ui.player

import androidx.compose.runtime.saveable.rememberSaveable
import com.lladlam.melox.playback.PlaybackTrackIdentity
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.lyrics.MeloXSharedLyrics
import com.lladlam.melox.core.lyrics.isShareable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.lladlam.melox.ui.meloXHaptic
import com.lladlam.melox.ui.meloXSelectionHaptic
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
import com.lladlam.melox.core.download.formatDownloadProgressDetail
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicSource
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
import com.lladlam.melox.core.network.NeteaseFavoriteSync
import com.lladlam.melox.core.network.NeteaseMusicOperationsClient
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.core.network.NeteaseSocialExtrasClient
import com.lladlam.melox.playback.MeloXListenTogetherCoordinator
import com.lladlam.melox.playback.PlaybackCommands
import com.lladlam.melox.ui.glass.MeloXActionIcon
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXThinProgressBar
import com.lladlam.melox.ui.animation.meloXPanelEnter
import com.lladlam.melox.ui.animation.meloXPanelExit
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
    val subtitle: String? = null,
    val progressFraction: Float? = null,
    val showProgress: Boolean = false,
    val paused: Boolean = false,
    val trailing: (@Composable () -> Unit)? = null,
    val onClick: () -> Unit,
)

@Composable
fun MeloXSongActionsOverlay(
    song: SearchSong,
    queue: List<SearchSong>,
    visible: Boolean,
    onDismiss: () -> Unit,
    playbackState: MeloXPlaybackUiState? = null,
    onNavigateSearch: ((String, MeloXSearchKind) -> Unit)? = null,
    sourcePlaylist: MeloXDownloadPlaylistRef? = null,
    sourceOwnedPlaylistId: Long? = null,
    onSourcePlaylistChanged: (() -> Unit)? = null,
    // ★ 「天际歌词」入口（2026-10-07）。只有平板双栏传得进来，见
    //   [MeloXNowPlayingActionsSheet] 同名声明的注释；为 null 时本行不渲染。
    onShowSkyline: (() -> Unit)? = null,
    onEditPlaylistTrack: (() -> Unit)? = null,
    onCollapsePlayer: (() -> Unit)? = null,
    onAnimationActiveChanged: (Boolean) -> Unit = {},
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
            onAnimationActiveChanged = onAnimationActiveChanged,
        )
        return
    }
    val context = LocalContext.current
    val haptic = meloXHaptic()
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val cookieProvider = remember(app) { { NeteaseSessionStore.readCookie(app) } }
    val library = remember(app) { NeteaseLibraryClient(cookieProvider = cookieProvider) }
    val ops = remember(app) { NeteaseMusicOperationsClient(cookieProvider = cookieProvider) }
    val social = remember(app) { NeteaseSocialExtrasClient(cookieProvider = cookieProvider) }
    val account = remember(app) { NeteaseSearchClient(cookieProvider = cookieProvider) }

    val downloads = remember(app) { MeloXDownloadStore.get(app) }

    var page by rememberSaveable(song.id, visible) { mutableStateOf(SongActionPage.Main) }
    var confirmLyricsUpload by remember(song.id, visible) { mutableStateOf(false) }
    var busy by remember(song.id, visible) { mutableStateOf(false) }
    var message by remember(song.id, visible) { mutableStateOf<String?>(null) }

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
            val reason = when {
                document == null -> R.string.player_lyrics_upload_failed
                document.source == com.lladlam.melox.core.lyrics.LyricSource.Shared -> R.string.player_lyrics_already_shared
                !document.isShareable() -> R.string.player_lyrics_upload_line_only
                else -> null
            }
            if (reason != null) {
                val feedback = context.getString(reason)
                message = feedback
                toast(context, feedback)
                busy = false
                return@launch
            }
            val uploaded = MeloXSharedLyrics.upload(
                context = context,
                title = song.name,
                artist = song.artists,
                album = song.album,
                durationMs = song.durationMs,
                platform = identity.sourceId.value,
                songId = identity.value,
                document = document!!,
            )
            val feedback = context.getString(
                if (uploaded) R.string.player_lyrics_upload_done else R.string.player_lyrics_upload_failed,
            )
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
            val profile = account.accountProfile()
            val ids = withContext(Dispatchers.IO) { library.likedSongIdsBlocking(profile.userId) }
            liked = song.id in ids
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

    MeloXGlassSongActionsContainer(
        visible = visible,
        inPlayer = playbackState != null,
        compactAnchored = page == SongActionPage.Main,
        onDismiss = onDismiss,
        onAnimationActiveChanged = onAnimationActiveChanged,
    ) {
        val compactMenu = playbackState != null && page == SongActionPage.Main
        AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        meloXPanelEnter() togetherWith meloXPanelExit()
                    },
            modifier = Modifier.fillMaxWidth(),
            label = "song-action-page",
        ) { target ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(
                                horizontal = if (compactMenu) 14.dp else 18.dp,
                                vertical = if (compactMenu) 14.dp else 18.dp,
                            ),
                    ) {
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
                        (message ?: downloads.errorMessage)?.let {
                            Text(
                                it,
                                color = Color(0xFFFF8A90),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }

                        when (target) {
                            SongActionPage.Main -> {
                                if (!compactMenu) {
                                    Text(stringResource(R.string.player_more_actions), Modifier.padding(bottom = 10.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                }
                                val activeDownload = downloads.activeDownloads[song.id]
                                val pausedDownload = downloads.pausedDownloads[song.id]
                                val downloaded = downloads.contains(song.id)
                                val preparingText = stringResource(R.string.library_preparing)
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
                                    when {
                                        downloaded -> MeloXMoreAction(
                                            title = stringResource(R.string.player_delete_download),
                                            symbol = MeloXSymbol.Trash,
                                        ) { downloads.remove(song.id) }
                                        activeDownload != null -> MeloXMoreAction(
                                            title = activeDownload.fractionCompleted?.let { fraction ->
                                                "正在下载 ${(fraction * 100).toInt()}%"
                                            } ?: stringResource(R.string.player_downloading),
                                            symbol = MeloXSymbol.Download,
                                            subtitle = formatDownloadProgressDetail(
                                                activeDownload.receivedByteCount,
                                                activeDownload.expectedByteCount,
                                                activeDownload.bytesPerSecond,
                                                preparingText,
                                            ),
                                            progressFraction = activeDownload.fractionCompleted,
                                            showProgress = true,
                                            trailing = {
                                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        stringResource(R.string.action_pause),
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        modifier = Modifier.clickable { downloads.pause(song.id) }.padding(vertical = 4.dp),
                                                    )
                                                    Text(
                                                        stringResource(R.string.action_cancel),
                                                        color = Color(0xFFFF6B72),
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        modifier = Modifier.clickable { downloads.cancel(song.id) }.padding(vertical = 4.dp),
                                                    )
                                                }
                                            },
                                        ) { downloads.pause(song.id) }
                                        pausedDownload != null -> MeloXMoreAction(
                                            title = pausedDownload.fractionCompleted?.let { fraction ->
                                                "已暂停 · ${(fraction * 100).toInt()}%"
                                            } ?: stringResource(R.string.library_paused),
                                            symbol = MeloXSymbol.Download,
                                            subtitle = formatDownloadProgressDetail(
                                                pausedDownload.receivedByteCount,
                                                pausedDownload.expectedByteCount,
                                                0L,
                                                preparingText,
                                            ) + " · 点击恢复",
                                            progressFraction = pausedDownload.fractionCompleted,
                                            showProgress = true,
                                            paused = true,
                                            trailing = {
                                                Text(
                                                    stringResource(R.string.action_cancel),
                                                    color = Color(0xFFFF6B72),
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.clickable { downloads.cancel(song.id) }.padding(vertical = 4.dp),
                                                )
                                            },
                                        ) { downloads.resume(song.id) }
                                        else -> MeloXMoreAction(
                                            title = stringResource(R.string.player_download_song),
                                            symbol = MeloXSymbol.Download,
                                        ) {
                                            message = null
                                            downloads.start(song, MusicQualityPreferences.read(app), sourcePlaylist)
                                        }
                                    },
                                    MeloXMoreAction(stringResource(R.string.player_add_to_playlist), MeloXSymbol.AddToPlaylist) {
                                        page = SongActionPage.AddToPlaylist
                                        scope.launch { loadOwnedPlaylists() }
                                    },
                                    MeloXMoreAction(if (liked == true) stringResource(R.string.player_unlike) else stringResource(R.string.player_like), MeloXSymbol.Heart) {
                                        haptic(HapticFeedbackType.Confirm)
                                        val desired = liked != true
                                        if (unifiedFavoritesEnabled) {
                                            // 本地歌单与网易云必须同时改：只写本地的话，下一次
                                            // 资料库刷新（以 /api/song/like/get 为准）会把歌丢掉。
                                            // ⚠ 用 toggle 之后的**最终状态**，不要用闭包里的旧 desired。
                                            liked = MeloXUnifiedFavorites.toggle(app, MeloXUnifiedFavorites.fromNetease(song))
                                            NeteaseFavoriteSync.submit(app, song.id, liked == true)
                                            return@MeloXMoreAction
                                        }
                                        busy = true
                                        liked = desired
                                        NeteaseFavoriteSync.submit(app, song.id, desired) { result ->
                                            scope.launch {
                                                result.onFailure { message = it.message }
                                                busy = false
                                            }
                                        }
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
                                sourceOwnedPlaylistId?.let { playlistId ->
                                    ActionItem(stringResource(R.string.player_remove_from_playlist), "−") {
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
                                }
                                if (playbackState != null) {
                                    ActionItem(stringResource(R.string.player_listen_together), "◎") { page = SongActionPage.ListenTogether }
                                }
                                if (song.album.isNotBlank() && onNavigateSearch != null) {
                                    ActionItem(stringResource(R.string.player_go_album, song.album), "▣") { onDismiss(); onNavigateSearch(song.album, MeloXSearchKind.Albums) }
                                }
                                if (song.artists.isNotBlank() && onNavigateSearch != null) {
                                    ActionItem(stringResource(R.string.player_go_artist, song.artists), "♬") { onDismiss(); onNavigateSearch(song.artists.substringBefore(" / "), MeloXSearchKind.Artists) }
                                }
                                MeloXShareLyricsConfirmDialog(
                                    visible = confirmLyricsUpload,
                                    trackTitle = song.name,
                                    onDismiss = { confirmLyricsUpload = false },
                                    onConfirm = {
                                        confirmLyricsUpload = false
                                        uploadCurrentLyrics()
                                    },
                                )
                                MeloXIosGroupedList(surfaceColor = if (playbackState != null) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerHigh) {
                                    actions.forEachIndexed { index, action ->
                                        Column {
                                            MeloXIosListRow(
                                                title = action.title,
                                                subtitle = action.subtitle,
                                                leading = { MeloXSymbolIcon(action.symbol, Modifier.size(22.dp), MaterialTheme.colorScheme.onSurface, iconSize = 21.sp) },
                                                trailing = action.trailing,
                                                showTopSeparator = index > 0,
                                                onClick = {
                                                    meloXSelectionHaptic(haptic)
                                                    action.onClick()
                                                },
                                            )
                                            if (action.showProgress) {
                                                MeloXThinProgressBar(
                                                    fraction = action.progressFraction,
                                                    paused = action.paused,
                                                    modifier = Modifier.padding(start = 50.dp, end = 16.dp, bottom = 10.dp),
                                                )
                                            }
                                        }
                                    }
                                }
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
                                            if (playlist.specialType == 5) {
                                                // 「我喜欢的音乐」必须走 song/like：
                                                // playlist/manipulate/tracks 写进去的歌，
                                                // 服务端 like/get 可能读不到（用户实测
                                                // 660 vs 659，缺的正是这样加的一首）。
                                                if (unifiedFavoritesEnabled) {
                                                    MeloXUnifiedFavorites.set(
                                                        app,
                                                        MeloXUnifiedFavorites.fromNetease(song),
                                                        true,
                                                    )
                                                }
                                                NeteaseFavoriteSync.submit(app, song.id, true) { result ->
                                                    scope.launch {
                                                        result.onSuccess { onDismiss() }
                                                            .onFailure { message = it.message }
                                                        busy = false
                                                    }
                                                }
                                            } else {
                                                scope.launch {
                                                    runCatching { ops.addSongToPlaylist(song.id, playlist.id) }
                                                        .onSuccess { onDismiss() }
                                                        .onFailure { message = it.message }
                                                    busy = false
                                                }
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
                                LazyColumn(Modifier.fillMaxWidth().height(350.dp)) { items(shareContacts, key = { "share-${it.id}" }) { contact -> Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { busy = true; scope.launch { runCatching { social.sendSongToUser(song.id, contact.id) }.onSuccess { message = context.getString(R.string.player_sent_to, contact.name); page = SongActionPage.Main }.onFailure { message = it.message ?: context.getString(R.string.player_send_failed) }; busy = false } }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { AsyncImage(contact.avatarUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp)); Column(Modifier.weight(1f).padding(start = 10.dp)) { Text(contact.name, color = MaterialTheme.colorScheme.onSurface); if (contact.signature.isNotBlank()) Text(contact.signature, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f), fontSize = 11.sp, maxLines = 1) } } } }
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
    val haptic = meloXHaptic()
    Row(
        Modifier.fillMaxWidth().height(46.dp).clickable(onClick = {
            meloXSelectionHaptic(haptic)
            onClick()
        }).padding(horizontal = 6.dp),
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
