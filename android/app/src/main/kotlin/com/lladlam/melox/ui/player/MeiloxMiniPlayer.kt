package com.lladlam.melox.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import com.lladlam.melox.ui.player.sheet.LocalMiniPlayerChromeHint
import com.lladlam.melox.ui.player.sheet.LocalMiniPlayerChromeMotion
import com.lladlam.melox.ui.player.sheet.LocalPlayerArtwork
import com.lladlam.melox.ui.player.sheet.LocalPlayerSheet
import com.lladlam.melox.ui.player.sheet.MiniPlayerChromeHint
import com.lladlam.melox.ui.player.sheet.recordPlayerContent
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol

/**
 * meilox `MiniPlayer.kt`（455 行）的 **1:1 适配版**（2026-11-25）。
 *
 * 动画 / 布局 / 控件 / 材质全部逐字来自 meilox 官方源码；只把**业务数据源**
 * 从 meilox 的 `LocalPlayerConnection` 改为 melox 侧显式传入的参数
 * （melox 没有 meilox 那套播放连接层，但 `MeloXPlaybackUiState` 提供了等价字段）。
 *
 * 与 meilox 原版的差异（仅数据层，动画/视觉零改动）：
 *   · `LocalPlayerConnection` → 显式 `isPlaying` / `playbackState` / `canSkipNext` /
 *     `hasError` / `onTogglePlay` / `onRestart` / `onNext` 参数
 *   · `MediaMetadata` → `title: String` / `artist: String` / `artworkUrl: String?`
 *   · `MiniPlayerTrackSwipe`（封面滑动切歌，meilox 业务）→ 简化为静态文字
 *     （melox 无对应切歌手势状态；如需可后续补回）
 *   · `MusicTheme` / `LocalAccentSeedColor` → 用 melox 的 `MaterialTheme`
 *   · `glasmioAdaptiveContent` → 无操作（melox 无侧栏 inset 体系）
 *   · `rememberDeviceInfo().isLandscape` → `LocalConfiguration.orientation`
 *   · `R.string.*` → 直接中文文案
 */
@Composable
fun MeiloxMiniPlayer(
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalGlassBackdrop.current,
    compactProgress: State<Float>,
    title: String,
    artist: String,
    artworkUrl: String?,
    isPlaying: Boolean,
    playbackEnded: Boolean = false,
    canSkipNext: Boolean = true,
    hasError: Boolean = false,
    onClick: () -> Unit,
    onTogglePlay: () -> Unit,
    onRestart: () -> Unit,
    onNext: () -> Unit,
    onCoverBoundsChanged: ((Rect) -> Unit)? = null,
    gestureModifier: Modifier = Modifier,
) {
    // meilox 的 appearance 分支需要 MusicTheme（melox 无）⇒ 统一走主路径。
    MeiloxMiniPlayerContent(
        modifier, backdrop, compactProgress,
        title, artist, artworkUrl, isPlaying, playbackEnded, canSkipNext, hasError,
        onClick, onTogglePlay, onRestart, onNext, onCoverBoundsChanged, gestureModifier,
    )
}

@Composable
private fun MeiloxMiniPlayerContent(
    modifier: Modifier,
    backdrop: Backdrop,
    compactProgress: State<Float>,
    title: String,
    artist: String,
    artworkUrl: String?,
    isPlaying: Boolean,
    playbackEnded: Boolean,
    canSkipNext: Boolean,
    hasError: Boolean,
    onClick: () -> Unit,
    onTogglePlay: () -> Unit,
    onRestart: () -> Unit,
    onNext: () -> Unit,
    onCoverBoundsChanged: ((Rect) -> Unit)?,
    gestureModifier: Modifier,
) {
    // meilox 横屏分支用 LandscapeMiniPlayer（依赖 meilox R/偏好）。
    // melox 侧横屏仍走现有的 MeloXIOSMiniPlayer；本 1:1 版只服务竖屏 sheet 三槽。
    val isLandscape = LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    if (isLandscape) return

    val sheet = LocalPlayerSheet.current
    val chromeMotion = LocalMiniPlayerChromeMotion.current
    val horizontalProgress = chromeMotion?.horizontalProgress ?: compactProgress
    val verticalProgress = chromeMotion?.verticalProgress ?: compactProgress
    val contentProgress = chromeMotion?.contentProgress ?: compactProgress
    val chromeHint = LocalMiniPlayerChromeHint.current
    val sheetTransitioning by remember(sheet) {
        derivedStateOf { sheet?.isTransitioning == true }
    }
    var nextClickCount by remember { mutableIntStateOf(0) }
    val playPauseDescription = if (isPlaying) "暂停" else "播放"
    val nextDescription = "下一首"
    val showNextButton by remember(compactProgress) {
        derivedStateOf { 1f - compactProgress.value.coerceIn(0f, 1f) > 0.001f }
    }
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .compactMiniPlayerHeight(verticalProgress)
            .compactMiniPlayerHorizontalPadding(horizontalProgress)
            .miniPlayerChromeHint(chromeHint)
            .then(gestureModifier)
            .testTag("MeiloXMiniPlayerSurface")
            .onGloballyPositioned {
                // 走 `reportMiniBounds`：同一次调用里刷新 sourceContainer 兜底缓存，
                // 避免收敛期测量空窗导致转场玻璃整层消失（见 PlayerSheetLayers 说明）。
                sheet?.reportMiniBounds(
                    Rect(
                        it.localToRoot(Offset.Zero),
                        it.localToRoot(Offset(it.size.width.toFloat(), it.size.height.toFloat())),
                    ),
                )
            },
        backdrop = backdrop,
        shape = Capsule(),
        onVisualBoundsChanged = { bounds, light -> sheet?.updateMiniPressHighlight(bounds, light) },
        cancelPressFeedback = sheetTransitioning,
        pressHighlight = remember(sheet) { { sheet?.collapsedPressHighlight } },
        morphProgress = contentProgress,
        morphVerticalTravel = MiniPlayerInlineVerticalTravel,
        style = GlassSurfaceStyle.Navigation,
        onClick = {
            sheet?.prepareTransition()
            sheet?.releasePressHighlight()
            onClick()
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { sheet?.miniLayoutCoordinates = it }
                .padding(horizontal = 4.dp)
                .onGloballyPositioned {
                    sheet?.miniContentCoordinates = it
                    sheet?.miniLayoutBounds(it)?.let { bounds -> sheet.miniContentBounds = bounds }
                }
                .then(
                    if (sheet != null) {
                        Modifier.recordPlayerContent(sheet, sheet.miniContent, warmWhileVisible = true) {
                            !sheet.isTransitioning
                        }
                    } else Modifier,
                ),
        ) {
            Box(Modifier.weight(1f)) {
                MeiloxMiniMediaInfo(
                    title = title,
                    artist = artist,
                    artworkUrl = artworkUrl,
                    hasError = hasError,
                    onCoverBoundsChanged = onCoverBoundsChanged,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }

            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                Row(
                    modifier = Modifier.offset(x = (-4).dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        modifier = Modifier.size(40.dp).semantics { contentDescription = playPauseDescription },
                        onClick = { if (playbackEnded) onRestart() else onTogglePlay() },
                    ) {
                        AppleMusicPlayPauseMotionContent(
                            systemName = when {
                                playbackEnded -> "arrow.clockwise"
                                isPlaying -> "pause.fill"
                                else -> "play.fill"
                            },
                            modifier = Modifier.size(22.dp),
                        ) { icon ->
                            SfIcon(
                                systemName = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                size = when (icon) {
                                    "pause.fill" -> 18.dp
                                    "play.fill" -> 16.dp
                                    else -> 22.dp
                                },
                                modifier = if (icon == "play.fill") Modifier.offset(x = 1.dp) else Modifier,
                                weight = FontWeight.SemiBold,
                            )
                        }
                    }

                    if (showNextButton) {
                        Box(
                            modifier = Modifier
                                .compactNextButtonWidth(compactProgress)
                                .graphicsLayer {
                                    val nextVisibility = 1f - compactProgress.value.coerceIn(0f, 1f)
                                    alpha = nextVisibility
                                    val scale = 0.82f + 0.18f * nextVisibility
                                    scaleX = scale
                                    scaleY = scale
                                    clip = true
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            IconButton(
                                modifier = Modifier.size(40.dp).semantics { contentDescription = nextDescription },
                                enabled = canSkipNext,
                                onClick = { nextClickCount++; onNext() },
                            ) {
                                AppleMusicSkipIcon(
                                    forward = true,
                                    clickCount = nextClickCount,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    size = 26.dp,
                                    weight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MeiloxMiniMediaInfo(
    title: String,
    artist: String,
    artworkUrl: String?,
    hasError: Boolean,
    modifier: Modifier = Modifier,
    onCoverBoundsChanged: ((Rect) -> Unit)? = null,
) {
    val sheet = LocalPlayerSheet.current
    androidx.compose.runtime.SideEffect { sheet?.miniArtworkCornerRadius = MiniPlayerArtworkCornerRadius }
    val marqueeEnabled by remember(sheet) {
        derivedStateOf { sheet == null || sheet.state.isCollapsed }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.padding(start = 4.dp)) {
        Box(modifier = Modifier.padding(4.dp)) {
            Spacer(modifier = Modifier.size(28.dp))
            val artwork = LocalPlayerArtwork.current
            AnimatedContent(
                targetState = artworkUrl,
                transitionSpec = {
                    (fadeIn(tween(400)) + scaleIn(initialScale = 0.92f, animationSpec = tween(400)))
                        .togetherWith(fadeOut(tween(400)))
                },
                label = "MiniCoverTransition",
                modifier = Modifier.size(28.dp)
                    .onGloballyPositioned { coordinates ->
                        val bounds = coordinates.boundsInRoot()
                        sheet?.miniArtworkCoordinates = coordinates
                        sheet?.miniLayoutBounds(coordinates)?.let { layoutBounds ->
                            sheet.miniArtworkBounds = layoutBounds
                        }
                        onCoverBoundsChanged?.invoke(bounds)
                    }
                    .drawWithContent { if (sheet?.sharesArtwork != true) drawContent() }
                    .clip(ContinuousRoundedRectangle(MiniPlayerArtworkCornerRadius)),
            ) { _ ->
                if (artwork != null) Image(
                    painter = artwork.second,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = hasError,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Box(
                    Modifier.size(28.dp).background(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = ContinuousRoundedRectangle(MiniPlayerArtworkCornerRadius),
                    ),
                ) {
                    SfIcon(
                        symbol = SfSymbol.Warning,
                        contentDescription = "播放错误",
                        tint = MaterialTheme.colorScheme.error,
                        size = 22.dp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }

        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy((-1).dp)) {
            AppleMusicMarqueeText(
                text = title,
                style = LocalTextStyle.current.copy(
                    fontSize = 13.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                edgeWidth = if (marqueeEnabled) 8.dp else 0.dp,
                enabled = marqueeEnabled,
            )
            AppleMusicMarqueeText(
                text = artist,
                style = LocalTextStyle.current.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurface,
                edgeWidth = if (marqueeEnabled) 8.dp else 0.dp,
                enabled = marqueeEnabled,
            )
        }
    }
}

private fun Modifier.compactMiniPlayerHorizontalPadding(progress: State<Float>): Modifier =
    this.padding(horizontal = MiniPlayerInlineHorizontalPadding * progress.value.coerceIn(0f, 1f))

private fun Modifier.compactMiniPlayerHeight(progress: State<Float>): Modifier =
    this.height(MiniPlayerInlineHeight * progress.value.coerceIn(0f, 1f) +
        MiniPlayerHeight * (1f - progress.value.coerceIn(0f, 1f)))

private fun Modifier.compactNextButtonWidth(progress: State<Float>): Modifier =
    this.size(40.dp * (1f - 0.18f * progress.value.coerceIn(0f, 1f)))

private fun Modifier.miniPlayerChromeHint(hint: MiniPlayerChromeHint?): Modifier = this
