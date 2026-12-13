package com.lladlam.melox.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lladlam.melox.R
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import kotlinx.coroutines.delay

/**
 * 撤回投稿的二次确认（液态玻璃弹窗）。
 *
 * 「撤回」会真的从共享库里删数据，而且**不可撤销**，所以：
 *  · 必须第二次点击；
 *  · 确认按钮前 5 秒是禁用的，按钮上显示倒计时（防止手滑连点）；
 *  · 取消随时可用。
 */
@Composable
internal fun MeloXWithdrawConfirmDialog(
    visible: Boolean,
    submittedCount: Int,
    countdownSeconds: Int = 5,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    var remaining by remember(visible) { mutableIntStateOf(countdownSeconds) }
    LaunchedEffect(visible) {
        remaining = countdownSeconds
        if (!visible) return@LaunchedEffect
        while (remaining > 0) {
            delay(1_000)
            remaining -= 1
        }
    }

    MeloXAlertDialog(
        visible = visible,
        onDismiss = onDismiss,
        title = stringResource(R.string.settings_lyrics_withdraw_confirm_title),
    ) { close ->
        Text(
            stringResource(R.string.settings_lyrics_withdraw_confirm_body, submittedCount),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MeloXGlassButton(
                { close(onDismiss) },
                Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 11.dp),
            ) {
                Text(stringResource(R.string.share_lyrics_confirm_cancel))
            }
            MeloXGlassButton(
                { if (remaining == 0) close(onConfirm) },
                Modifier.weight(1f),
                enabled = remaining == 0,
                style = MeloXGlassButtonStyle.BorderedProminent,
                contentPadding = PaddingValues(vertical = 11.dp),
            ) {
                Text(
                    if (remaining > 0) {
                        stringResource(R.string.settings_lyrics_withdraw_confirm_wait, remaining)
                    } else {
                        stringResource(R.string.settings_lyrics_withdraw_confirm_ok)
                    },
                )
            }
        }
    }
}
