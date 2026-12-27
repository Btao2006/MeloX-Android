@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.lladlam.melox.ui.player

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.glass.MeloXGlassButton
import android.net.Uri
import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.lladlam.melox.MeloXAppVisibility
import com.lladlam.melox.R
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.network.MeloXHttpClient
import com.lladlam.melox.core.provider.bilibili.*
import com.lladlam.melox.playback.MeloXMediaCache
import com.lladlam.melox.playback.PlaybackTrackIdentity
import com.lladlam.melox.ui.player.sheet.LocalPlayerSheet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.*
import kotlin.math.abs

@Composable
internal fun BilibiliVideoCover(
    state: MeloXPlaybackUiState, open: Boolean, artworkPage: Boolean, pageOpenness: () -> Float,
) {
    val id = state.mediaId ?: return
    val sheet = LocalPlayerSheet.current ?: return
    // Losing isExpanded begins exit, not disposal. Stop immediately in background;
    // otherwise retain only a previously presented frame until its alpha is zero.
    val hasPicture by remember(sheet, id) {
        derivedStateOf { sheet.videoFrame?.let { it.id == id && it.reveal() > 0f } == true }
    }
    if (!MeloXAppVisibility.isForeground || (!open && !hasPicture)) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val listener = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(listener)
        onDispose { lifecycle.removeObserver(listener) }
    }
    if (!resumed) return
    var retry by remember { mutableIntStateOf(0) }
    val access = rememberMvAccess(retry)
    if (access != MvAccess.Allowed) {
        // The metering preference protects matching, cover playback and full MV, including warm reopens.
        val message = when (access) {
            MvAccess.Metered -> R.string.mv_metered
            MvAccess.NotValidated -> R.string.mv_not_validated
            MvAccess.Offline -> R.string.mv_offline
            MvAccess.MonitorFailed -> R.string.mv_network_retry
            MvAccess.Checking, MvAccess.Allowed -> null
        }
        if (open && artworkPage && message != null) {
            MvHint(stringResource(message), retry = if (access == MvAccess.MonitorFailed) ({ retry += 1 }) else null)
        }
        return
    }
    val app = LocalContext.current.applicationContext
    val session = state.coverVideo
    var restored by remember(session) { mutableStateOf(false) }
    LaunchedEffect(session) {
        session.restore(app, id)
        restored = true
    }
    if (!restored) return
    key(session) {
        var mounted by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("") }
        var full by session::full
        var picking by session::picking
        val choices = session.choices
        val showVideo = open && artworkPage && !session.static
        DisposableEffect(session, open, artworkPage) {
            session.available = open && artworkPage
            onDispose {
                session.available = false
                session.picking = false
                session.full = false
            }
        }
        val title = state.title
        val artist = state.artist
        val knownDuration = state.durationMs > 0L
        LaunchedEffect(showVideo, title, artist, knownDuration, session.attempt) {
            status = ""
            if (!showVideo) {
                full = false
                picking = false
                snapshotFlow { hasPicture }.first { !it }
                mounted = false
                return@LaunchedEffect
            }
            val now = System.currentTimeMillis()
            if (session.reusable(now) != null) {
                android.util.Log.i("MeloXMv", "reuse resolved source")
                mounted = true
                return@LaunchedEffect
            }
            mounted = false
            session.invalidate()
            val identity = PlaybackTrackIdentity.decode(id)?.takeIf { it.sourceId.builtIn == MusicSource.Bilibili }?.value
            if (identity == null && !knownDuration) {
                status = "MV …"
                return@LaunchedEffect
            }
            val duration = state.durationMs
            var choice = session.selected
            val search = identity == null && choice == null && !session.searchFresh(title, artist, duration, now)
            if (search) delay(220L) // Debounce only a new search, never a warm reopen.
            status = "MV …"
            val result = try {
                val provider = withContext(Dispatchers.IO) {
                    MeloXMusicProviders.create(app)[MusicSource.Bilibili] as BilibiliProvider
                }
                if (search) {
                    val primary = withContext(Dispatchers.IO) {
                        requireMvNetwork(app)
                        provider.coverChoices(title, artist, duration, false)
                    }
                    val options = if (primary.none { it.score != null }) {
                        delay(250L)
                        val extra = try {
                            withContext(Dispatchers.IO) {
                                requireMvNetwork(app)
                                provider.coverChoices(title, artist, duration, true)
                            }
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) {
                            if (primary.isEmpty()) throw error
                            emptyList() // Keep the first manual choices if the wider search failed.
                        }
                        (primary + extra).distinctBy { it.bvid }.sortedWith(
                            compareByDescending<MvChoice> { it.score }.thenBy { abs(it.length - duration) })
                    } else primary
                    session.recordSearch(title, artist, duration, options, System.currentTimeMillis())
                }
                if (choice == null) choice = session.choices.firstOrNull { it.score != null }
                if (identity == null && choice == null) {
                    status = app.getString(R.string.mv_no_match)
                    return@LaunchedEffect
                }
                val manual = session.manual
                withContext(Dispatchers.IO) {
                    requireMvNetwork(app)
                    provider.coverMv(duration, identity, choice, manual)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) {
                val http = e.message?.takeIf { it.matches(Regex("Bilibili HTTP [0-9]{3}")) }.orEmpty()
                android.util.Log.w("MeloXMv", "resolve ${e.javaClass.simpleName} $http")
                null
            }
            if (state.mediaId != id || state.coverVideo !== session) return@LaunchedEffect
            if (result == null) {
                full = false
                status = "MV ↻"
                return@LaunchedEffect
            }
            session.resolved(result, choice ?: MvChoice(result.bvid, result.cid, title, artist, duration, null))
            if (full && result.audio == null) {
                full = false
                Toast.makeText(app, R.string.mv_unavailable, Toast.LENGTH_SHORT).show()
            }
            status = ""
            mounted = true
        }
        if (showVideo && status.isNotBlank()) {
            if (status == "MV …") MvHint(status)
            else if (session.current == null && choices.isNotEmpty()) MvHint(stringResource(R.string.mv_pick)) { picking = true }
            else MvHint(status) { session.retry() }
        }
        if (choices.isNotEmpty() && (picking || showVideo)) {
            MeloXAlertDialog(visible = picking, title = stringResource(R.string.mv_pick_title),
                maxHeightFraction = .76f, onDismiss = { picking = false }) { close ->
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.filterNot { it.bvid == session.current }.take(10).forEach { option ->
                        MeloXGlassButton(onClick = { close {
                            if (state.coverVideo === session && session.available) {
                                mounted = false
                                session.choose(option)
                            }
                        } }, modifier = Modifier.fillMaxWidth()) {
                            val seconds = option.length / 1000
                            Text("${option.title} · ${option.author} · ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}", maxLines = 2)
                        }
                    }
                }
            }
        }
        val mv = session.source
        if (mounted && mv != null) {
            val failed = {
                mounted = false
                session.invalidate()
                status = "MV ↻"
            }
            if (full && showVideo && mv.audio != null) {
                val exitFull: (Boolean) -> Unit = { error ->
                    full = false
                    if (error) failed() else if (!mv.reusable(System.currentTimeMillis())) session.retry()
                }
                Dialog(onDismissRequest = { exitFull(false) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    MvSurface(state, id, mv, true, true, onClose = exitFull)
                }
            } else {
                MvSurface(state, id, mv, false, showVideo, onClose = { failed() }, pageOpenness = pageOpenness)
            }
        }
    }
}

// Keep signed URLs out of both MediaItem and CacheDataSource's redirected-URI metadata.
// Only a cache miss hands the real URL to the request; redirects report the stable URI.
private fun BilibiliMv.mediaSource(app: android.content.Context, network: DataSource.Factory, audioTrack: Boolean) = run {
    val key = cacheKey(audioTrack)
    val stable = Uri.parse("melox-mv://stream/$key.m4s")
    val actual = Uri.parse((if (audioTrack) requireNotNull(audio) else video).url)
    val upstream = ResolvingDataSource.Factory(network, object : ResolvingDataSource.Resolver {
        override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
            requireMvNetwork(app)
            return dataSpec.withUri(actual)
        }
        override fun resolveReportedUri(uri: Uri): Uri = stable
    })
    val cache = CacheDataSource.Factory()
        .setCache(MeloXMediaCache.get(app))
        .setUpstreamDataSourceFactory(upstream)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    val item = MediaItem.Builder().setUri(stable).setCustomCacheKey(key).build()
    ProgressiveMediaSource.Factory(cache).createMediaSource(item)
}

@Composable
private fun MvHint(message: String, retry: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize()) {
        Text(message, color = Color.White, modifier = Modifier.align(Alignment.TopEnd)
            .padding(top = 86.dp, end = 18.dp).clip(CircleShape).background(Color.Black.copy(alpha = .48f))
            .then(if (retry != null) Modifier.clickable(onClick = retry) else Modifier)
            .padding(horizontal = 14.dp, vertical = 9.dp))
    }
}

@Composable
private fun MvSurface(
    state: MeloXPlaybackUiState, id: String, mv: BilibiliMv, full: Boolean, visible: Boolean,
    onClose: (failed: Boolean) -> Unit, pageOpenness: () -> Float = { 1f },
) {
    val app = LocalContext.current.applicationContext
    val player = remember(mv, full) { ExoPlayer.Builder(app).build() }
    val close by rememberUpdatedState(onClose)
    var firstFrame by remember(player) { mutableStateOf(false) }
    var aspect by remember(player) { mutableFloatStateOf(16f / 9f) }
    var aligned by remember(player) { mutableStateOf(false) }
    var ready by remember(player) { mutableStateOf(false) }
    var failed by remember(player) { mutableStateOf(false) }
    var playing by remember(player) { mutableStateOf(false) }
    var resumeSong by remember(player) { mutableStateOf<(() -> Unit)?>(null) }
    val opacity = remember(player) { Animatable(0f) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.height > 0 && videoSize.width > 0) {
                    val ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                    if (ratio.isFinite() && ratio > 0f) aspect = ratio
                }
            }
            override fun onRenderedFirstFrame() { firstFrame = true; android.util.Log.i("MeloXMv", "first frame full=$full") }
            override fun onPlayerError(error: PlaybackException) { android.util.Log.w("MeloXMv", error.errorCodeName); failed = true }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(playbackState: Int) {
                ready = playbackState == Player.STATE_READY
                if (!ready && !full) aligned = false
                if (full && playbackState == Player.STATE_ENDED) close(false)
            }
        }
        player.addListener(listener)
        try {
            val network = OkHttpDataSource.Factory(MeloXHttpClient.thirdPartyAndMedia)
                .setDefaultRequestProperties(mapOf("Referer" to "https://www.bilibili.com/video/${mv.bvid}",
                    "User-Agent" to BilibiliProvider.UserAgent))
            val video = mv.mediaSource(app, network, audioTrack = false)
            // No audio request, decoder, session or audio focus for the silent cover.
            player.volume = 0f
            if (full) {
                val audio = mv.mediaSource(app, network, audioTrack = true)
                player.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
                player.setHandleAudioBecomingNoisy(true)
                player.setMediaSource(MergingMediaSource(video, audio))
            } else player.setMediaSource(video, state.coverClock().first)
            player.prepare()
        } catch (_: Exception) { failed = true }
        onDispose {
            player.removeListener(listener)
            player.release()
            if (MeloXAppVisibility.isForeground) resumeSong?.invoke()
        }
    }
    LaunchedEffect(player, failed, visible) {
        if (failed) {
            if (full) Toast.makeText(app, R.string.mv_unavailable, Toast.LENGTH_SHORT).show()
            close(true)
        } else {
            if (!visible) return@LaunchedEffect
            delay(14_000L)
            if (!firstFrame || !aligned) { android.util.Log.w("MeloXMv", "sync timeout frame=$firstFrame"); failed = true }
        }
    }
    LaunchedEffect(player, visible) {
        if (!visible) {
            player.pause()
            aligned = false
            return@LaunchedEffect
        }
        if (full) {
            while (player.playbackState != Player.STATE_READY) delay(50L)
            resumeSong = state.pauseForFullMv(id) ?: run { failed = true; return@LaunchedEffect }
            player.volume = 1f
            player.play()
            aligned = true
            return@LaunchedEffect
        }
        while (isActive) {
            val (time, running) = state.coverClock()
            if (player.playbackState == Player.STATE_ENDED && time + 450L < player.currentPosition) {
                player.seekTo(time) // Song restarted or user scrubbed back after a shorter video ended.
            } else if (player.playbackState == Player.STATE_READY) {
                if (abs(player.currentPosition - time) > if (aligned) 450L else 240L) {
                    aligned = false
                    player.seekTo(time)
                } else aligned = firstFrame
            }
            if (player.playWhenReady != running) player.playWhenReady = running
            delay(if (aligned) 240L else 80L)
        }
    }
    val showPicture = videoReadyToShow(visible, ready, firstFrame, aligned)
    LaunchedEffect(player, showPicture) {
        opacity.animateTo(if (showPicture) 1f else 0f, tween(if (showPicture) 280 else 210))
    }
    Box(Modifier.fillMaxSize().clipToBounds().then(if (full) Modifier.background(Color.Black) else Modifier)) {
        val picture = if (full) {
            Modifier.fillMaxSize().graphicsLayer {
                alpha = opacity.value
                val ratio = aspect * size.height / size.width.coerceAtLeast(1f)
                scaleX = minOf(1f, ratio)
                scaleY = minOf(1f, 1f / ratio.coerceAtLeast(.01f))
            }
        } else Modifier.fillMaxSize().videoArtwork(id, state.artworkUrl, aspect, { opacity.value }, pageOpenness)
        AndroidView(
            factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
            modifier = picture,
            update = { it.keepScreenOn = full && playing },
        )
        if (full) {
            if (!aligned) CircularProgressIndicator(Modifier.align(Alignment.Center))
            Text("×", color = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(20.dp)
                .clickable { close(false) }.padding(16.dp))
            Row(Modifier.align(Alignment.BottomCenter).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (playing) "Ⅱ" else "▶", color = Color.White, modifier = Modifier.clickable(enabled = aligned) {
                    if (player.playWhenReady) player.pause() else player.play()
                }.padding(16.dp))
                var progress by remember { mutableFloatStateOf(0f) }
                var dragging by remember { mutableStateOf(false) }
                LaunchedEffect(player) {
                    while (isActive) {
                        if (!dragging && player.duration > 0) progress = (player.currentPosition.toFloat() / player.duration).coerceIn(0f, 1f)
                        delay(300L)
                    }
                }
                Slider(progress, { dragging = true; progress = it }, enabled = aligned, onValueChangeFinished = {
                    if (player.duration > 0) player.seekTo((player.duration * progress).toLong())
                    dragging = false
                })
            }
        }
    }
}
