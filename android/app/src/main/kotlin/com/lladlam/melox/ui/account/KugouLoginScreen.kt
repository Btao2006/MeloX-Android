package com.lladlam.melox.ui.account

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lladlam.melox.R
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.lladlam.melox.core.provider.kugou.KugouLiteApiClient
import com.lladlam.melox.core.provider.kugou.KugouLoginClient
import com.lladlam.melox.core.provider.kugou.KugouPlatform
import com.lladlam.melox.core.provider.kugou.KugouQrLoginSession
import com.lladlam.melox.core.provider.kugou.KugouQrLoginState
import com.lladlam.melox.core.provider.kugou.KugouSessionStore
import com.lladlam.melox.core.music.provider.PlaybackAccountSlot
import com.lladlam.melox.ui.glass.MeloXLoginPageScaffold
import com.lladlam.melox.ui.glass.meloXLiquidButton
import com.lladlam.melox.ui.legal.MeloXLegalLinks
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

@Composable
fun KugouLoginScreen(
    onDismiss: () -> Unit,
    onLoggedIn: () -> Unit,
    targetSlot: PlaybackAccountSlot = PlaybackAccountSlot.Main,
    lite: Boolean = false,
) {
    val activityContext = LocalContext.current
    val context = activityContext.applicationContext
    val client = remember(lite) {
        KugouLoginClient(
            sessionProvider = {
                if (lite) KugouSessionStore.readLite(context) else KugouSessionStore.read(context)
            },
            platform = if (lite) KugouPlatform.Lite else KugouPlatform.Standard,
        )
    }
    var qrSession by remember { mutableStateOf<KugouQrLoginSession?>(null) }
    var stateText by remember { mutableStateOf(activityContext.getString(R.string.account_kugou_generating)) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshToken by remember { mutableStateOf(0) }

    BackHandler(onBack = onDismiss)

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // 🔴 2026-12-16（用户：「其他酷狗、汽水等平台登录有类似问题吗」）：和 QQ 同一个病。
    //   切到酷狗 App 扫码 ⇒ 本页 PAUSED ⇒ 效果取消；回来时旧逻辑无条件 `createQrSession()`
    //   换一张新码 ⇒ 刚扫的那张作废 ⇒ 必须挂小窗才能登录。
    //   ⇒ 用 `${refreshToken}` 记住这张码是谁生成的：切后台回来沿用同一张码并立刻查一次；
    //     只有点「刷新二维码」或码过期才换码。
    var qrSessionKey by remember { mutableStateOf(-1) }
    LaunchedEffect(refreshToken, resumed) {
        if (!resumed) return@LaunchedEffect
        error = null
        // 扫码确认的窗口很短：首次看到 Scanned 后 8 秒内把间隔从 1.5s 压到 700ms，
        // 超时退回 1.5s（请求量与整张码生命期内原本的轮询同量级，不额外加风控风险）。
        var fastPollUntil = 0L
        sessionLoop@ while (true) {
            val reusable = qrSession?.takeIf { qrSessionKey == refreshToken }
            val created = if (reusable != null) {
                reusable
            } else {
                stateText = activityContext.getString(R.string.account_kugou_generating)
                val fresh = runCatching { client.createQrSession() }
                    .onFailure { error = it.message ?: activityContext.getString(R.string.account_kugou_qr_failed) }
                    .getOrNull() ?: return@LaunchedEffect
                qrSession = fresh
                qrSessionKey = refreshToken
                fastPollUntil = 0L
                stateText = activityContext.getString(R.string.account_kugou_scan)
                fresh
            }

            while (true) {
                delay(
                    if (fastPollUntil > 0L && android.os.SystemClock.uptimeMillis() < fastPollUntil) 700L
                    else 1_500L
                )
                val state = runCatching { client.checkQrSession(created.key) }
                    .onFailure { error = it.message ?: activityContext.getString(R.string.account_kugou_status_failed) }
                    .getOrNull() ?: continue
                when (state) {
                    KugouQrLoginState.Waiting -> stateText = activityContext.getString(R.string.account_waiting_scan)
                    KugouQrLoginState.Scanned -> {
                        stateText = activityContext.getString(R.string.account_kugou_scanned)
                        if (fastPollUntil == 0L) {
                            fastPollUntil = android.os.SystemClock.uptimeMillis() + 8_000L
                        }
                    }
                    KugouQrLoginState.Expired -> {
                        // 码过期就自动换一张（与 QQ 同口径）；⛔ 不要 return，否则复用期间过期
                        // 会把用户卡在「已过期」上，只能手动点刷新。
                        qrSession = null
                        stateText = activityContext.getString(R.string.account_qr_expired)
                        delay(250)
                        continue@sessionLoop
                    }
                is KugouQrLoginState.Authorized -> {
                    if (lite) {
                        KugouSessionStore.updateLiteLogin(
                            context = context,
                            token = state.token,
                            userId = state.userId,
                            vipToken = state.vipToken,
                            vipType = state.vipType,
                        )
                        // Fetch the account auth and concept-VIP state once so the
                        // first song can use the authorized URL path immediately.
                        runCatching {
                            KugouLiteApiClient(
                                sessionProvider = { KugouSessionStore.readLite(context) },
                                persistAuth = { auth ->
                                    KugouSessionStore.updateLiteEntitlements(context, auth = auth)
                                },
                                persistVip = { vip ->
                                    KugouSessionStore.updateLiteEntitlements(
                                        context = context,
                                        vipType = vip.vipType,
                                        vipExpiresAtEpochSeconds = vip.expiresAtEpochSeconds,
                                        superVip = vip.superVip,
                                        vipActive = vip.isVip,
                                        freeListenEligible = vip.freeListen,
                                    )
                                },
                            ).vipStatus(force = true)
                        }
                    } else {
                        KugouSessionStore.updateLogin(
                            context = context,
                            token = state.token,
                            userId = state.userId,
                            vipToken = state.vipToken,
                            vipType = state.vipType,
                            playback = targetSlot == PlaybackAccountSlot.Playback,
                        )
                    }
                    stateText = activityContext.getString(R.string.account_login_success)
                    onLoggedIn()
                    return@LaunchedEffect
                }
                is KugouQrLoginState.Unknown -> stateText = activityContext.getString(R.string.account_kugou_waiting_status, state.status)
            }
            }
        }
    }

    // 🔴 2026-12-17：统一登录页外壳 —— 液态返回键 + 稳定状态栏 + 标题居中。
    MeloXLoginPageScaffold(
        title = stringResource(if (lite) R.string.account_login_kugou_lite else R.string.account_login_kugou),
        onNavigateBack = onDismiss,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val currentQr = qrSession
                if (currentQr == null) {
                    CircularProgressIndicator()
                } else {
                    val bitmap = remember(currentQr.qrContentUrl) {
                        createQrBitmap(currentQr.qrContentUrl, 720)
                    }
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.account_kugou_qr),
                        modifier = Modifier
                            .size(260.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.White)
                            .padding(12.dp),
                    )
                    Spacer(Modifier.size(14.dp))
                    // 2026-12-17：扫码已支持切后台复用同码 ⇒ 补齐「保存到相册」（全站共用实现）。
                    QrBitmapSaveButton(
                        bitmapProvider = { currentQr?.qrContentUrl?.let { createQrBitmap(it, 720) } },
                        fileNamePrefix = if (lite) "KugouLite" else "Kugou",
                        tint = Color(0xFFFF3147),
                        modifier = Modifier.fillMaxWidth(0.62f),
                    )
                }
                Spacer(Modifier.size(22.dp))
                Text(
                    text = stateText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = stringResource(R.string.account_credentials_local),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.52f),
                    textAlign = TextAlign.Center,
                )
                error?.let { message ->
                    Spacer(Modifier.size(14.dp))
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
                if (stateText == activityContext.getString(R.string.account_qr_expired) || error != null) {
                    Spacer(Modifier.size(18.dp))
                    Text(
                        text = stringResource(R.string.account_regenerate),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .meloXLiquidButton(
                                shape = RoundedCornerShape(20.dp),
                                surfaceColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                            )
                            .clickable {
                                qrSession = null
                                error = null
                                refreshToken += 1
                            }
                            .padding(horizontal = 20.dp, vertical = 11.dp),
                    )
                }
            }
        }
        MeloXLegalLinks(
            modifier = Modifier.padding(vertical = 6.dp),
            tint = Color(0xFF16A9FF),
        )
    }
}

private fun createQrBitmap(content: String, size: Int): Bitmap {
    val matrix = QRCodeWriter().encode(
        content,
        BarcodeFormat.QR_CODE,
        size,
        size,
        mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        ),
    )
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        for (x in 0 until size) {
            pixels[y * size + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}
