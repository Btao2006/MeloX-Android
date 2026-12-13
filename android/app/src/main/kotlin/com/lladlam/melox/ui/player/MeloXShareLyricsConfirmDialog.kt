package com.lladlam.melox.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lladlam.melox.R
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import androidx.compose.ui.res.stringResource

/**
 * 投稿前的确认弹窗（走现有液态玻璃弹窗）。
 *
 * 共享库是公开的，上传前必须让用户明确知道"要传什么、传去哪、能不能撤回"。
 */
@Composable
internal fun MeloXShareLyricsConfirmDialog(
    visible: Boolean,
    trackTitle: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    MeloXAlertDialog(
        visible = visible,
        onDismiss = onDismiss,
        title = stringResource(R.string.share_lyrics_confirm_title),
    ) { close ->
        Text(
            stringResource(R.string.share_lyrics_confirm_body),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
        )
        if (trackTitle.isNotBlank()) {
            Text(
                trackTitle,
                modifier = Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MeloXGlassButton({ close(onDismiss) }, Modifier.weight(1f), contentPadding = PaddingValues(vertical = 11.dp)) {
                Text(stringResource(R.string.share_lyrics_confirm_cancel))
            }
            MeloXGlassButton(
                { close(onConfirm) },
                Modifier.weight(1f),
                style = MeloXGlassButtonStyle.BorderedProminent,
                contentPadding = PaddingValues(vertical = 11.dp),
            ) {
                Text(stringResource(R.string.share_lyrics_confirm_ok))
            }
        }
    }
}
