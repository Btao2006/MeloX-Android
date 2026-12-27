package com.lladlam.melox.ui.player.meilox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.lladlam.melox.ui.player.MeloXPlaybackUiState

/**
 * 🔴 2026-11-25 阶段2a：meilox 迷你栏/播放页的**数据适配器**。
 *
 * 背景（三份调研一致结论，见记忆 `melox-full-port-blueprint-2026-11-25`）：
 *   meilox 的 `PlayerConnection`（437 行）深绑 meilox 自己的
 *   `MusicService`（MediaLibraryService + 双 ExoPlayer `StableDeckPlayer`）+ 14 个
 *   Hilt 注入仓库 + Room + DataStore + 自研音源栈，**不可能整体搬**。
 *
 *   但 meilox 的**视觉层**（MiniPlayer / BottomSheet / PlayerSheetRenderer /
 *   AppleMusic 控件）对连接层的需求其实只有 8 个成员。本文件就是把这 8 个成员
 *   从 melox 的 `MeloXPlaybackUiState`（MediaController 架构）映射出来。
 *
 * 设计红线：
 *   1. **绝不改写 meilox 视觉代码**。meilox 源码逐字搬入，只把
 *      `LocalPlayerConnection.current` 的类型换成这里定义的接口。
 *   2. 术语对齐 meilox：
 *      - `playbackState` 用 media3 `Player.STATE_*` 语义（meilox `MiniPlayer.kt:298`
 *        用 `STATE_ENDED` 判定播完）。
 *      - `error` 用 meilox 的「有错即非 null」语义。
 *      - `isPlaying` 用**播放意图**口径（playWhenReady），不是 melox 的 UI 抑制口径，
 *        否则 meilox 迷你栏的播/暂停图标会在缓冲时闪。
 *   3. 每个映射都在注释里写明 meilox 的消费点，方便逐条对照验收。
 */
interface MeiloxPlayerConnection {
    /** meilox `MiniPlayer.kt:221` `playbackState.collectAsState()` → 判定 STATE_ENDED。 */
    val playbackState: State<Int>

    /** meilox `MiniPlayer.kt:220` → 播放/暂停图标。 */
    val isPlaying: State<Boolean>

    /** meilox `MiniPlayer.kt:222` → `MiniMediaInfo` 错误角标（`MiniPlayer.kt:412-433`）。 */
    val error: State<Boolean>

    /** meilox `MiniPlayer.kt:223` → 标题/歌手/封面。 */
    val mediaMetadata: State<MeiloxMediaMetadata?>

    /** meilox `MiniPlayer.kt:224` → 下一首按钮 enabled（`MiniPlayer.kt:345`）。 */
    val canSkipNext: State<Boolean>

    /**
     * 🔴 2026-12-13（用户：「补全那几个 meilox 的按钮」）：
     * meilox `LandscapeMiniPlayer.kt:73` `connection.canSkipPrevious.collectAsState()`
     * → 横屏迷你栏「上一首」按钮 enabled。
     * melox 原版判据（`MeloXPlayerUi.kt` 播放页同款）= `hasPrevious || repeatMode == ALL`。
     */
    val canSkipPrevious: State<Boolean>

    /**
     * meilox `LandscapeMiniPlayer.kt:77` `shuffleModeEnabled.collectAsState()`
     * → 随机按钮的选中态（关闭时图标 alpha 0.5）。
     */
    val shuffleEnabled: State<Boolean>

    /** meilox `LandscapeMiniPlayer.kt:81` `repeatMode`（media3 三态常量）→ 循环图标。 */
    val repeatMode: State<Int>

    /** meilox `LandscapeMiniPlayer.kt:138` `connection.seekToPrevious()`。 */
    fun seekToPrevious()

    /** meilox `LandscapeMiniPlayer.kt:136` `setShuffleModeEnabled(!shuffle)`。 */
    fun toggleShuffle()

    /** meilox `LandscapeMiniPlayer.kt:179-186` 三态循环：OFF → ALL → ONE → OFF。 */
    fun cycleRepeatMode()

    /** meilox `MiniPlayer.kt:348` `seekToNext()`。 */
    fun seekToNext()

    /** meilox `MiniPlayer.kt:299-302` 重播（`seekTo(0,0)` + `playWhenReady=true`）。 */
    fun restart()

    /** meilox `MiniPlayer.kt:302` `togglePlayPause()`。 */
    fun togglePlayPause()

    /**
     * meilox `MiniPlayerTrackSwipe` 横滑切歌需要的**播放列表只读视图**。
     *
     * meilox 原实现直接摸 `connection.player`（media3 `Player`）拿
     * `currentMediaItemIndex / previousMediaItemIndex / nextMediaItemIndex /
     * mediaItemCount / getMediaItemAt(i)`。melox 的 `MeloXPlaybackUiState`
     * 把 controller 设为 private，这里只暴露横滑真正需要的那几个量，
     * **不暴露可变 Player**（避免适配层被当成后门写状态）。
     */
    val trackSwipeView: MeiloxTrackSwipeView
}

/**
 * 横滑切歌所需的播放列表只读快照。
 * 字段一一对应 meilox `MiniPlayerTrackSwipe.kt:71-76,84-87` 的用法。
 */
interface MeiloxTrackSwipeView {
    /** media3 `Player.currentMediaItemIndex`。 */
    val currentIndex: Int
    /** 列表长度（media3 `mediaItemCount`）。 */
    val itemCount: Int
    /** 指定索引的曲目；超出范围或不可得时 null。 */
    fun itemAt(index: Int): MeiloxMediaMetadata?
    /** 上一首索引（media3 `previousMediaItemIndex`）。 */
    fun previousIndex(): Int
    /** 下一首索引（media3 `nextMediaItemIndex`）。 */
    fun nextIndex(): Int
    /** meilox `player.seekToPreviousMediaItem(); player.playWhenReady = true`。 */
    fun seekToPreviousAndPlay()
}

/**
 * meilox `data class MediaMetadata`（`data/model/MediaMetadata.kt:27-42`）的**最小子集**。
 *
 * 只保留迷你栏真正读的字段：`coverUrl`（封面）、`title`、`artists`。
 * meilox 原类还有 id/duration/album/explicit/tns/isPodcast/isLocal/trackRef/isrc/
 * recordingVersion，全部深绑 meilox 音源栈（`TrackRefCodec`/`ProviderIds`），
 * 迷你栏一个都没用到，故不搬。
 *
 * `artists` 沿用 meilox 的 `List<Artist>` 形状（`MiniPlayer.kt` 用
 * `artists.joinToString` 逻辑），这里只取 name。
 */
data class MeiloxMediaMetadata(
    val title: String,
    val coverUrl: String,
    val artists: List<String>,
    /** 稳定标识（melox `mediaId`）。用于横滑「目标是否仍是同一首」的校验。 */
    val id: String = "",
)

/** meilox `LocalPlayerConnection`（`ui/local/LocalPlayerConnection.kt:6`）的等价物。 */
val LocalMeiloxPlayerConnection = staticCompositionLocalOf<MeiloxPlayerConnection?> { null }

/**
 * 把 melox 的 `MeloXPlaybackUiState` 适配成 meilox 视觉层认识的连接对象。
 *
 * ⚠ 刻意做成 `@Composable` + `remember`：适配器持有 Compose `State`，
 *   每帧只更新被读到的字段，不产生整树重组（避免历史上的卡死问题）。
 */
@Composable
fun rememberMeiloxPlayerConnection(state: MeloXPlaybackUiState): MeiloxPlayerConnection {
    // melox 没有公开 playbackState/error/player，只能在适配层自行推导。
    val context = LocalContext.current

    val playbackStateState = remember(state) {
        derivedStateOf {
            // meilox 语义：STATE_ENDED 表示队列播完。
            // melox `MeloXPlaybackUiState` 没有暴露 Player 的 playbackState，
            // 但有 `isPlaying` + `mediaId` + `durationMs/positionMs`。
            // 播完判据：有媒体、未在播、且进度已到末尾（容差 1s）。
            val hasMedia = state.mediaId != null
            when {
                !hasMedia -> Player.STATE_IDLE
                !state.isPlaying && state.durationMs > 0L &&
                    state.positionMs >= state.durationMs - 1_000L -> Player.STATE_ENDED
                state.durationMs > 0L -> Player.STATE_READY
                else -> Player.STATE_BUFFERING
            }
        }
    }

    val isPlayingState = remember(state) {
        derivedStateOf { state.isPlaying }
    }

    val errorState = remember(state) {
        derivedStateOf {
            // melox 侧没有把 Player.PlaybackException 暴露到 UI state，
            // 只能以「有媒体但算不出时长/进度」作为弱信号。
            // 保守起见恒 false：宁可不显示错误角标，也不误报（meilox 只在真错误时显示）。
            false
        }
    }

    val metadataState = remember(state) {
        derivedStateOf {
            val mediaId = state.mediaId ?: return@derivedStateOf null
            MeiloxMediaMetadata(
                title = state.title,
                coverUrl = state.artworkUrl ?: "",
                artists = listOfNotNull(state.artist.takeIf { it.isNotBlank() }),
                id = mediaId,
            )
        }
    }

    // 🔴🔴 2026-11-26 11:2x（真机实测：迷你栏 next 图标淡成 0.26、且不可点）
    //   根因：这里原来只判 `state.hasNext`（= `player.hasNextMediaItem()`），
    //   单曲 / 在线推荐流末尾 / 本地单文件时恒为 false。
    //   而 melox 原版迷你栏与播放页的判据都是
    //     `state.hasNext || state.repeatMode != 0`（见 `MeloXIOSMiniPlayer.kt:1085,1439`）
    //   ⇒ 循环模式下仍可跳。这里对齐原版口径。
    val canSkipNextState = remember(state) {
        derivedStateOf { state.hasNext || state.repeatMode != 0 }
    }

    // 🔴 2026-12-13：横屏迷你栏「上一首」enabled —— 与播放页同一口径
    //   （`MeloXPlayerUi.kt` 播放页传的是 `hasPrevious || repeatMode == REPEAT_MODE_ALL`）。
    val canSkipPreviousState = remember(state) {
        derivedStateOf { state.hasPrevious || state.repeatMode == Player.REPEAT_MODE_ALL }
    }

    val shuffleEnabledState = remember(state) {
        derivedStateOf { state.shuffleEnabled }
    }

    val repeatModeState = remember(state) {
        derivedStateOf { state.repeatMode }
    }

    return remember(
        state, playbackStateState, isPlayingState, errorState, metadataState,
        canSkipNextState, canSkipPreviousState, shuffleEnabledState, repeatModeState,
    ) {
        object : MeiloxPlayerConnection {
            override val playbackState: State<Int> get() = playbackStateState
            override val isPlaying: State<Boolean> get() = isPlayingState
            override val error: State<Boolean> get() = errorState
            override val mediaMetadata: State<MeiloxMediaMetadata?> get() = metadataState
            override val canSkipNext: State<Boolean> get() = canSkipNextState
            override val canSkipPrevious: State<Boolean> get() = canSkipPreviousState
            override val shuffleEnabled: State<Boolean> get() = shuffleEnabledState
            override val repeatMode: State<Int> get() = repeatModeState

            override fun seekToPrevious() = state.previous()

            override fun toggleShuffle() = state.toggleShuffle()

            override fun cycleRepeatMode() = state.cycleRepeatMode()

            override fun seekToNext() = state.next()

            override fun restart() {
                // meilox `MiniPlayer.kt:299-302`：
                //   player.seekTo(0, 0); player.playWhenReady = true; player.togglePlayPause()
                // melox 的 `seekTo` 已 clamp，`togglePlayPause` 用播放意图口径。
                // 语义等价：回到开头并确保处于播放态。
                state.seekTo(0L)
                if (!state.isPlaying) state.togglePlayPause()
            }

            override fun togglePlayPause() = state.togglePlayPause()

            override val trackSwipeView: MeiloxTrackSwipeView = object : MeiloxTrackSwipeView {
                // meilox `MiniPlayerTrackSwipe.kt:71` `player.currentMediaItemIndex`
                override val currentIndex: Int
                    get() = state.currentIndex

                // meilox `:73` `player.mediaItemCount`
                override val itemCount: Int
                    get() = state.queue.size

                // meilox `:74` `player.getMediaItemAt(index).metadata`
                override fun itemAt(index: Int): MeiloxMediaMetadata? =
                    state.queue.getOrNull(index)?.let { entry ->
                        MeiloxMediaMetadata(
                            title = entry.title,
                            coverUrl = entry.artworkUrl ?: "",
                            artists = listOfNotNull(entry.artist.takeIf { it.isNotBlank() }),
                            id = entry.mediaId,
                        )
                    }

                // meilox `:76,85` `player.previousMediaItemIndex`
                override fun previousIndex(): Int =
                    if (state.currentIndex > 0) state.currentIndex - 1 else -1

                // meilox `:76,85` `player.nextMediaItemIndex`
                override fun nextIndex(): Int =
                    if (state.currentIndex in 0 until state.queue.size - 1) {
                        state.currentIndex + 1
                    } else {
                        -1
                    }

                // meilox `:90-91` `player.seekToPreviousMediaItem(); player.playWhenReady = true`
                override fun seekToPreviousAndPlay() = state.previous()
            }
        }
    }
}
