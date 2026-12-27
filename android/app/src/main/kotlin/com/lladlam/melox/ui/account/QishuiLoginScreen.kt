package com.lladlam.melox.ui.account

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lladlam.melox.R
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.ProviderProfileCache
import com.lladlam.melox.core.provider.qishui.QishuiCarAuth
import com.lladlam.melox.core.provider.qishui.QishuiCarAuth.CarQrStatus
import com.lladlam.melox.core.provider.qishui.QishuiSessionStore
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.MeloXPinnedListPage
import com.lladlam.melox.ui.legal.MeloXLegalLinks
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * 汽水音乐登录页。
 *
 * 🔴🔴 2026-12-17 换了登录通道：原来走 `passport/web/get_qrcode`（二维码内容写死指向
 *    `bff-pc.qishui.com/ucenter_web/app/sdk-next`，该页 404）——抖音扫了没反应、汽水扫只到
 *    `scanned`、PC 轮询一律 `error 7`/`2156`，真机与 PC 侧逐跳验证均确认平台侧已废。
 *    现在改用**抖音开放平台车机 OAuth** 出码（`open.douyin.com/oauth/get_qrcode`），
 *    抖音/汽水都能扫并确认（两轮真机实测 confirmed）。见 [QishuiCarAuth]。
 */
@Composable
fun QishuiLoginScreen(onDismiss: () -> Unit, onLoggedIn: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val carAuth = remember { QishuiCarAuth() }
    var refresh by remember { mutableIntStateOf(0) }
    var qr by remember { mutableStateOf<QishuiCarAuth.CarQr?>(null) }
    val loadingText = stringResource(R.string.qishui_qr_loading)
    val instruction = stringResource(R.string.qishui_qr_scan_instruction)
    var status by remember { mutableStateOf(loadingText) }
    var error by remember { mutableStateOf<String?>(null) }
    val latestOnLoggedIn by rememberUpdatedState(onLoggedIn)
    BackHandler(onBack = onDismiss)

    LaunchedEffect(refresh) {
        // 刷新时保留旧图，等新码生成再替换，避免二维码区域塌陷导致整页弹跳。
        error = null
        status = loadingText
        try {
            val guard = carAuth.createGuard()
            val created = carAuth.createQr()
            qr = created
            status = instruction
            val deviceId = QishuiSessionStore.carDeviceId(context)
            val opening = QishuiSessionStore.read(context)
            val deadline = android.os.SystemClock.elapsedRealtime() + 300_000
            var pollDelay = 2_500L
            while (android.os.SystemClock.elapsedRealtime() + pollDelay < deadline) {
                delay(pollDelay)
                val state = carAuth.checkQr(created.token)
                when (state.status) {
                    CarQrStatus.Confirmed -> {
                        status = context.getString(R.string.qishui_qr_confirmed)
                        val credential = carAuth.exchange(state.authCode, guard, deviceId)
                        val identity = runCatching { carAuth.profile(credential, deviceId) }.getOrNull()
                        coroutineContext.ensureActive()
                        val savedUserId = identity?.id?.takeIf(String::isNotBlank) ?: credential.openId
                        val savedNickname = identity?.nickname.orEmpty()
                        val savedAvatar = identity?.avatarUrl.orEmpty()
                        QishuiSessionStore.saveTicket(
                            context = context,
                            ticket = credential.ticket,
                            guardKey = credential.privateKeyB64,
                            guardCert = credential.guardCert,
                            guardTsSign = credential.guardTsSign,
                            accessCode = credential.accessCode,
                            expiresAt = credential.expiresAt,
                            userId = savedUserId,
                            nickname = savedNickname,
                            avatarUrl = savedAvatar,
                            expected = opening,
                        )
                        // 账号卡（设置页/账号中心）读的是这张缓存，登录时拿到资料就写入，别丢头像。
                        if (savedNickname.isNotBlank()) {
                            ProviderProfileCache.write(
                                context = context,
                                source = MusicSource.Qishui,
                                accountId = savedUserId,
                                nickname = savedNickname,
                                avatarUrl = savedAvatar.ifBlank { null },
                            )
                        }
                        latestOnLoggedIn()
                        return@LaunchedEffect
                    }
                    CarQrStatus.Scanned -> {
                        status = context.getString(R.string.qishui_qr_scanned)
                        pollDelay = 1_500L
                    }
                    CarQrStatus.Expired -> {
                        status = context.getString(R.string.qishui_qr_expired)
                        return@LaunchedEffect
                    }
                    CarQrStatus.Refused -> {
                        error = context.getString(R.string.qishui_qr_refused)
                        return@LaunchedEffect
                    }
                    CarQrStatus.Waiting -> {
                        status = instruction
                        pollDelay = 2_500L
                    }
                }
            }
            status = context.getString(R.string.qishui_qr_timeout)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: context.getString(R.string.qishui_login_failed)
        }
    }
    val bitmap = remember(qr) {
        qr?.pngBase64?.let { value ->
            runCatching { Base64.decode(value, Base64.DEFAULT) }.getOrNull()?.let { bytes ->
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }
    }
    MeloXPinnedListPage(title = stringResource(R.string.qishui_login_title), onNavigateBack = onDismiss, bottomPadding = MeloXBottomContentClearance) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text(stringResource(R.string.qishui_account_title), style = MaterialTheme.typography.titleLarge)
                Box(
                    Modifier
                        .size(264.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                        .background(androidx.compose.ui.graphics.Color.White)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        Image(bitmap.asImageBitmap(), stringResource(R.string.qishui_qr_content_description), Modifier.size(240.dp))
                    } else {
                        CircularProgressIndicator(color = androidx.compose.ui.graphics.Color(0xFF20C573))
                    }
                }
                Text(error ?: status, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f))
                Text(
                    stringResource(R.string.qishui_qr_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MeloXGlassButton(onClick = { refresh++ }, style = MeloXGlassButtonStyle.BorderedProminent, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.qishui_refresh_qr)) }
                    QrBitmapSaveButton(
                        bitmapProvider = { bitmap },
                        fileNamePrefix = "Qishui",
                        tint = androidx.compose.ui.graphics.Color(0xFF20C573),
                        enabled = bitmap != null,
                        modifier = Modifier.weight(1f),
                    )
                }
                MeloXLegalLinks()
            }
        }
    }
}
