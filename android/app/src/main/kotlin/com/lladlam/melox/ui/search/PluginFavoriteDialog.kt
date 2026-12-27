package com.lladlam.melox.ui.search

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.ui.glass.MeloXAlertButton
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun PluginFavoriteDialog(provider: PluginMusicProvider, track: MusicTrack, dismiss: () -> Unit) {
    key(provider, track.id) { PluginFavoriteContent(provider, track, dismiss) }
}

@Composable
private fun PluginFavoriteContent(provider: PluginMusicProvider, track: MusicTrack, dismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var favorite by remember(track.id) { mutableStateOf<Boolean?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var interaction by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var loadedSession by remember { mutableStateOf(false) }
    suspend fun readState() {
        busy = true
        try {
            if (!loadedSession) {
                interaction = provider.bindFavoriteInteraction()
                loadedSession = true
            }
            favorite = provider.isFavorite(track, interaction)
            error = null
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            favorite = null
            error = com.lladlam.melox.core.plugin.PluginErrors.describe(failure)
        } finally { busy = false }
    }
    LaunchedEffect(provider, track.id) { readState() }
    MeloXAlertDialog(
        visible = true,
        onDismiss = dismiss,
        title = track.title,
        buttons = listOf(
            MeloXAlertButton(label = "关闭", onClick = dismiss, cancel = true),
            MeloXAlertButton(
                label = when (favorite) { true -> "取消音源收藏"; false -> "收藏到音源"; null -> "刷新收藏状态" },
                onClick = {
                    val previous = favorite
                    busy = true
                    scope.launch {
                        if (previous == null) readState() else {
                            try {
                                provider.setFavorite(track, !previous, interaction)
                                favorite = !previous
                                error = null
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (failure: Exception) {
                                // Re-read before offering another mutation after a lost receipt or account change.
                                favorite = null
                                error = com.lladlam.melox.core.plugin.PluginErrors.describe(failure)
                            } finally { busy = false }
                        }
                    }
                },
                enabled = !busy && (favorite != null || error != null),
            ),
        ),
    ) {
        Text(error ?: favorite?.let { if (it) "已收藏到 ${provider.displayName}" else "尚未收藏到 ${provider.displayName}" } ?: "正在读取收藏状态…")
    }
}
