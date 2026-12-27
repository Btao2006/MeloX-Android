package com.lladlam.melox.ui.account

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.lladlam.melox.R
import com.lladlam.melox.core.provider.bilibili.BilibiliProvider
import com.lladlam.melox.core.provider.bilibili.BilibiliQrLoginClient
import com.lladlam.melox.core.provider.bilibili.BilibiliSessionStore
import com.lladlam.melox.ui.glass.MeloXGlassSegmentedControl
import com.lladlam.melox.ui.glass.MeloXLoginPageScaffold
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.legal.MeloXLegalLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val BiliAccent = Color(0xFFFB7299)

/**
 * B 站登录页（2026-12-17 重写）：
 * - **双 tab**：扫码（默认，ZXing 本地重绘，跟网易一样）+ 网页（原 WebView，手机号/密码/QQ/微信/邮箱全保留）。
 * - 扫码走 [BilibiliQrLoginClient] 的 generate/poll，成功从 poll 的 Set-Cookie 取登录态。
 * - 统一套 [MeloXLoginPageScaffold]：非 Lazy，WebView 不被回收（修网页 tab 闪烁）。
 * - 扫码 tab 带「刷新 / 保存」玻璃按钮（保存复用全站 [QrBitmapSaveButton]）。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BilibiliLoginScreen(onDismiss: () -> Unit, onLoggedIn: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 = 扫码, 1 = 网页
    // 🔴 2026-12-17：WebView 实例提到页面级保存。切 tab 时 BilibiliWebTab 会离开组合，
    //   实例若留在 tab 内部就会被销毁 ⇒ 切回网页 tab 重新加载、白闪、登录中途状态丢失。
    var webView by remember { mutableStateOf<WebView?>(null) }
    DisposableEffect(Unit) {
        onDispose { webView?.stopLoading(); webView?.destroy(); webView = null }
    }

    // 🔴 2026-12-17：改用非 Lazy 的统一外壳 —— WebView 放进 LazyColumn 的 item 会被
    //   滚动/重组回收重建 ⇒ 网页登录闪烁（用户实测）。scaffold 内 Column 不回收。
    MeloXLoginPageScaffold(
        title = stringResource(R.string.account_login_bilibili),
        onNavigateBack = onDismiss,
        scrollable = tab == 0,
    ) {
        MeloXGlassSegmentedControl(
            items = listOf(
                stringResource(R.string.account_tab_scan),
                stringResource(R.string.account_tab_web),
            ),
            selectedIndex = tab,
            onSelected = { tab = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        )
        if (tab == 0) {
            BilibiliQrTab(onLoggedIn = onLoggedIn)
        } else {
            BilibiliWebTab(
                webView = webView,
                onWebViewCreated = { webView = it },
                onDismiss = onDismiss,
                onLoggedIn = onLoggedIn,
            )
        }
        MeloXLegalLinks(
            modifier = Modifier.padding(vertical = 6.dp),
            tint = BiliAccent,
        )
    }
}

/** 扫码 tab：本地重绘二维码 + 轮询登录态 + 刷新/保存。 */
@Composable
private fun BilibiliQrTab(onLoggedIn: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var session by remember { mutableStateOf<BilibiliQrLoginClient.Session?>(null) }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshToken by remember { mutableIntStateOf(0) }
    val waitingText = stringResource(R.string.account_waiting_scan)
    val bilibiliName = stringResource(R.string.account_bilibili)
    val scannedText = stringResource(R.string.account_qr_scanned_confirm, bilibiliName)
    val expiredText = stringResource(R.string.account_qr_expired)
    val qrCreateFailedText = stringResource(R.string.account_qr_create_failed, bilibiliName)
    val loginFailedText = stringResource(R.string.account_login_failed)
    val timeoutText = stringResource(R.string.qishui_qr_timeout)

    LaunchedEffect(refreshToken) {
        session = null
        error = null
        status = ""
        val created = try {
            BilibiliQrLoginClient.create()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: qrCreateFailedText
            return@LaunchedEffect
        }
        session = created
        status = waitingText
        val deadline = android.os.SystemClock.elapsedRealtime() + 180_000L
        var pollDelay = 1_000L
        var fastUntil = 0L
        while (android.os.SystemClock.elapsedRealtime() + pollDelay < deadline) {
            delay(pollDelay)
            pollDelay = 1_000L
            val state = try {
                BilibiliQrLoginClient.poll(created.key)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: loginFailedText
                break
            }
            when (state) {
                BilibiliQrLoginClient.State.Waiting -> status = waitingText
                BilibiliQrLoginClient.State.Scanned -> {
                    status = scannedText
                    if (fastUntil == 0L) fastUntil = android.os.SystemClock.elapsedRealtime() + 8_000L
                    pollDelay = if (android.os.SystemClock.elapsedRealtime() < fastUntil) 600L else 1_000L
                }
                BilibiliQrLoginClient.State.Expired -> {
                    status = expiredText
                    // 过期自动换码，用户不用手点刷新。
                    refreshToken += 1
                    return@LaunchedEffect
                }
                is BilibiliQrLoginClient.State.LoggedIn -> {
                    val ok = withContext(Dispatchers.IO) {
                        val cookie = state.cookie
                        if (BilibiliSessionStore.hasRequiredCookies(cookie)) {
                            // 把扫码拿到的 cookie 也灌进 WebView CookieManager，网页 tab 与
                            // 其它用 WebView 的地方（退出登录等）能立刻看到登录态。
                            CookieManager.getInstance().apply {
                                setAcceptCookie(true)
                                cookie.split(';').forEach { entry ->
                                    val parts = entry.trim().split('=', limit = 2)
                                    if (parts.size == 2) {
                                        listOf("https://www.bilibili.com/", "https://passport.bilibili.com/", "https://api.bilibili.com/")
                                            .forEach { setCookie(it, "${parts[0]}=${parts[1]}") }
                                    }
                                }
                                flush()
                            }
                            runCatching { BilibiliSessionStore.write(context, cookie) }.isSuccess
                        } else false
                    }
                    if (ok) {
                        onLoggedIn()
                    } else {
                        error = loginFailedText
                    }
                    return@LaunchedEffect
                }
            }
        }
        if (error == null) status = timeoutText
    }

    val bitmap = remember(session?.url) {
        session?.url?.let { url ->
            runCatching {
                val matrix = QRCodeWriter().encode(
                    url,
                    BarcodeFormat.QR_CODE,
                    640,
                    640,
                    mapOf(
                        EncodeHintType.MARGIN to 1,
                        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                        EncodeHintType.CHARACTER_SET to "UTF-8",
                    ),
                )
                val pixels = IntArray(640 * 640)
                for (y in 0 until 640) {
                    for (x in 0 until 640) {
                        pixels[y * 640 + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                    }
                }
                Bitmap.createBitmap(pixels, 640, 640, Bitmap.Config.ARGB_8888)
            }.getOrNull()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
            when {
                bitmap != null -> Image(
                    bitmap.asImageBitmap(),
                    stringResource(R.string.account_qr_scan_instruction),
                    Modifier.size(260.dp).clip(RoundedCornerShape(24.dp)).background(Color.White).padding(12.dp),
                )
                error == null -> CircularProgressIndicator(color = BiliAccent)
            }
        }
        Text(
            text = error ?: status,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
        )
        Text(
            text = stringResource(R.string.account_bilibili_qr_hint),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.52f),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QrActionButton(
                onClick = { refreshToken += 1 },
                icon = MeloXSymbol.Refresh,
                label = stringResource(R.string.account_refresh_qr),
                tint = BiliAccent,
                modifier = Modifier.weight(1f),
            )
            QrBitmapSaveButton(
                bitmapProvider = { bitmap },
                fileNamePrefix = "Bilibili",
                tint = BiliAccent,
                enabled = bitmap != null,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 网页 tab：保留原 WebView 全流程（手机号/密码/短信/QQ/微信/邮箱），cookie 轮询登录。 */
@Composable
private fun BilibiliWebTab(
    webView: WebView?,
    onWebViewCreated: (WebView) -> Unit,
    onDismiss: () -> Unit,
    onLoggedIn: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val viewContext = LocalContext.current
    // 复用页面级保存的实例：切回本 tab 时直接挂回同一个 WebView，不重新加载页面。
    var loading by remember { mutableStateOf(webView == null) }
    val view = remember {
        webView ?: WebView(viewContext).also { created ->
            CookieManager.getInstance().let { manager ->
                manager.setAcceptCookie(true)
                manager.setAcceptThirdPartyCookies(created, true)
            }
            created.settings.javaScriptEnabled = true
            created.settings.domStorageEnabled = true
            created.settings.userAgentString = BilibiliProvider.UserAgent
            created.webChromeClient = WebChromeClient()
            created.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) { loading = false }
            }
            created.loadUrl("https://passport.bilibili.com/login")
            onWebViewCreated(created)
        }
    }
    BackHandler { view.takeIf(WebView::canGoBack)?.goBack() ?: onDismiss() }

    LaunchedEffect(view) {
        while (true) {
            CookieManager.getInstance().flush()
            val cookie = collectBilibiliCookies()
            if (BilibiliSessionStore.hasRequiredCookies(cookie)) {
                BilibiliSessionStore.write(context, cookie)
                onLoggedIn()
                return@LaunchedEffect
            }
            delay(600)
        }
    }

    // 进度条是覆盖层，不是 WebView 的兄弟节点：避免槽位变化导致 AndroidView 被当成新节点。
    Box(Modifier.fillMaxWidth().height(520.dp)) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
    }
}

/** 收集 WebView cookie（网页 tab 登录态用）。 */
private fun collectBilibiliCookies(): String {
    val manager = CookieManager.getInstance()
    val values = linkedMapOf<String, String>()
    listOf("https://www.bilibili.com/", "https://passport.bilibili.com/", "https://api.bilibili.com/", "https://bilibili.com/").forEach { url ->
        manager.getCookie(url)?.split(';')?.forEach { item ->
            val parts = item.trim().split('=', limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank()) values[parts[0]] = parts[1]
        }
    }
    return values.toSortedMap().entries.joinToString("; ") { (key, value) -> "$key=$value" }
}
