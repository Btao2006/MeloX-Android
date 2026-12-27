package com.lladlam.melox.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lladlam.melox.R
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.ui.glass.MeloXAlertButton
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.meloXHaptic
import com.lladlam.melox.ui.meloXSelectionHaptic

/** Reports the active audio quality; changing the preference belongs to Settings. */
@Composable
internal fun MeloXQualitySelectionOverlay(
    state: MeloXPlaybackUiState,
    visible: Boolean,
    onDismiss: () -> Unit,
    onOpenPlaybackSettings: () -> Unit,
) {
    val display = playbackQualityDisplay(state)
    val context = LocalContext.current
    val sourceLabel = when {
        display.downloaded -> stringResource(R.string.player_quality_downloaded)
        display.fallback != null -> stringResource(R.string.player_quality_actual_source, display.fallback.displayName)
        display.source.builtIn != MusicSource.Netease -> stringResource(R.string.player_quality_source, display.source.displayName)
        else -> stringResource(R.string.player_quality_current_playback)
    }
    val details = display.details.description { context.getString(R.string.player_quality_channels_count, it) }

    val haptic = meloXHaptic()
    // The shared action row samples the dialog's cross-window backdrop.
    MeloXAlertDialog(
        visible = visible,
        onDismiss = onDismiss,
        title = stringResource(R.string.player_quality_title),
        buttons = listOf(
            MeloXAlertButton(
                label = stringResource(R.string.player_quality_settings),
                cancel = true,
                closeOnClick = false,
                onClick = {
                    meloXSelectionHaptic(haptic)
                    // 先同步关掉浮层状态，再跳转设置。走 close{} 会等退场动画结束才跳转，
                    // 期间宿主仍视为「音质浮层可见」，回到播放器时浮层会被重新弹出。
                    onDismiss()
                    onOpenPlaybackSettings()
                },
            ),
            MeloXAlertButton(
                label = stringResource(R.string.player_quality_confirm),
                closeOnClick = false,
                onClick = {
                    meloXSelectionHaptic(haptic)
                    onDismiss()
                },
            ),
        ),
    ) { _ ->
        val foreground = LocalContentColor.current
        Column(Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = stringResource(
                    R.string.player_quality_current,
                    display.actual?.title ?: stringResource(R.string.player_quality_unreported),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = foreground,
            )
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = foreground.copy(alpha = 0.8f),
                )
            }
            if (!display.downloaded && display.actual != display.requested) {
                Text(
                    text = stringResource(R.string.player_quality_requested, display.requested.title),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = foreground.copy(alpha = 0.7f),
                )
            }
            Text(
                text = sourceLabel,
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = foreground.copy(alpha = 0.7f),
            )
        }
    }
}
