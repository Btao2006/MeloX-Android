package com.lladlam.melox.ui.plugin

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.lladlam.melox.core.plugin.PluginErrors
import com.lladlam.melox.core.plugin.PluginManager
import com.lladlam.melox.core.plugin.PluginNativeSignIn
import com.lladlam.melox.core.plugin.PluginNativeSignIn.Mode
import com.lladlam.melox.core.plugin.PluginNativeSignIn.Status
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Everything in this dialog is host-owned. Its inputs are never UiAction arguments. */
@Composable
internal fun PluginNativeSignInControl(manager: PluginManager, installed: PluginManager.State,
    control: org.json.JSONObject, available: Boolean, onSaved: (String) -> Unit) {
    val mode = Mode.entries.firstOrNull { it.wire == control.optString("value") } ?: return
    if (!PluginNativeSignIn.allowed(installed, mode)) return
    val context = LocalContext.current
    if (mode == Mode.NeteaseSms && !com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigPolicy.capabilityEnabled(context, "netease_phone_login")) return
    if (mode == Mode.YouTubeWeb || mode == Mode.YouTubeChannel) {
        YouTubeNativeSignInControl(manager, installed, control, mode, available, onSaved)
        return
    }
    var opened by remember(installed.revision, mode) { mutableStateOf<PluginNativeSignIn?>(null) }
    TextButton(enabled = available && !control.optBoolean("disabled"), onClick = {
        opened = runCatching { PluginNativeSignIn.open(context, manager, installed, mode) }.getOrNull()
    }) { Text(control.getString("label")) }
    if (mode == Mode.QishuiCar) QishuiCarSignOut(manager, installed, available && opened == null) { onSaved("已退出汽水车机账号") }
    opened?.let { engine ->
        NativeSignInDialog(engine, mode, onClose = { opened = null }, onSaved = { opened = null; onSaved("已保存插件账号") })
    }
}

@Composable
private fun QishuiCarSignOut(manager: PluginManager, installed: PluginManager.State, available: Boolean, onSaved: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val store = com.lladlam.melox.core.provider.qishui.QishuiSessionStore
    var session by remember(installed.revision) { mutableStateOf(store.read(context)) }
    var confirming by remember(installed.revision) { mutableStateOf(false) }
    var working by remember(installed.revision) { mutableStateOf(false) }
    var error by remember(installed.revision) { mutableStateOf<String?>(null) }
    if (session.ticket.isNotBlank()) TextButton(enabled = available && !working, onClick = { confirming = true }) { Text("退出车机账号") }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (confirming) AlertDialog(
        onDismissRequest = { if (!working) confirming = false },
        title = { Text("退出汽水车机账号？") },
        text = { Text("此操作撤回弥乐内的车机登录，不清除独立 PC 账号或已完成的下载。") },
        dismissButton = { TextButton(enabled = !working, onClick = { confirming = false }) { Text("取消") } },
        confirmButton = { TextButton(enabled = !working, onClick = {
            val expected = session
            working = true
            error = null
            scope.launch {
                try {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        manager.commitReviewedAccount(installed) {
                            check(PluginNativeSignIn.allowed(installed, Mode.QishuiCar))
                            store.clearCar(context, expected)
                        }
                        store.read(context)
                    }.let { session = it }
                    confirming = false
                    onSaved()
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { confirming = false; error = PluginErrors.describe(e) }
                finally { working = false }
            }
        }) { Text("退出") } },
    )
}

@Composable
private fun NativeSignInDialog(engine: PluginNativeSignIn, mode: Mode, onClose: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val browser = androidx.compose.ui.platform.LocalUriHandler.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(engine, lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); engine.close() }
    }
    var view by remember(engine) { mutableStateOf(PluginNativeSignIn.View(Status.Idle)) }
    var error by remember(engine) { mutableStateOf<String?>(null) }
    var working by remember(engine) { mutableStateOf(false) }
    var phone by remember(engine) { mutableStateOf("") }
    var code by remember(engine) { mutableStateOf("") }
    var cooldown by remember(engine) { mutableStateOf(0) }
    LaunchedEffect(cooldown > 0) {
        while (cooldown > 0) { delay(1000); cooldown-- }
    }
    fun action(block: suspend () -> Unit) {
        if (working) return
        working = true
        error = null
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = PluginErrors.describe(e) }
            finally { working = false }
        }
    }
    val qrPending = !mode.usesSms && view.status in setOf(Status.Waiting, Status.Scanned)
    LaunchedEffect(engine, qrPending) {
        if (!qrPending) return@LaunchedEffect
        while (view.status in setOf(Status.Waiting, Status.Scanned)) {
            delay(if (view.status == Status.Scanned) 1600 else 2800)
            snapshotFlow { resumed && !working }.first { it }
            try { view = engine.poll() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                view = PluginNativeSignIn.View(Status.Rejected)
                error = PluginErrors.describe(e)
            }
        }
    }
    LaunchedEffect(engine) { if (!mode.usesSms) action { view = engine.begin() } }
    Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = onClose) { Text("‹ 返回") }
                Text(when (mode) {
                    Mode.QQ -> "QQ 扫码登录"
                    Mode.WeChat -> "微信扫码登录 QQ 音乐"
                    Mode.Kugou -> "酷狗扫码登录"
                    Mode.Kuwo -> "酷我短信登录"
                    Mode.QQSms -> "QQ 音乐短信登录"
                    Mode.NeteaseSms -> "网易云音乐短信登录"
                    Mode.QishuiCar -> "汽水音乐车机扫码"
                    Mode.YouTubeWeb, Mode.YouTubeChannel -> error("not a QR or SMS login")
                }, style = MaterialTheme.typography.headlineLarge)
                Text(if (mode == Mode.QishuiCar) "保存后切换到宿主车机账号。原 PC 账号保留，可手动重新选择；插件不会收到车机票据或私钥。"
                    else "只添加插件账号，不替换旧音源或独立播放账号。")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                when {
                    view.status == Status.Ready -> Button(enabled = !working, onClick = { action { engine.confirm(); onSaved() } }) {
                        Text(if (mode == Mode.QishuiCar) "保存并切换车机账号" else "保存并切换插件账号")
                    }
                    mode.usesSms -> {
                        if (view.status == Status.SecurityCheck) {
                            Text("QQ 音乐要求安全验证。请在官方页面完成验证，返回后重新申请验证码。")
                            TextButton(enabled = !working, onClick = { action {
                                val url = engine.takeSecurityCheck()
                                view = PluginNativeSignIn.View(Status.Idle)
                                browser.openUri(url)
                            } }) { Text("打开 QQ 官方验证页") }
                        }
                        val awaiting = view.status == Status.Waiting
                        OutlinedTextField(phone, { phone = it.filter { c -> c in '0'..'9' }.take(15) }, enabled = !working && !awaiting,
                            label = { Text("手机号") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                        TextButton(enabled = !working && (if (mode == Mode.QQSms || mode == Mode.NeteaseSms) phone.length == 11 && phone.startsWith("1") else phone.length >= 5) && cooldown == 0, onClick = {
                            cooldown = 60
                            action { view = engine.requestSms(phone) }
                        }) { Text(if (cooldown > 0) "${cooldown} 秒后可重发" else "发送验证码") }
                        if (awaiting) {
                            OutlinedTextField(code, { code = it.filter { c -> c in '0'..'9' }.take(8) }, enabled = !working,
                                label = { Text("短信验证码") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                visualTransformation = PasswordVisualTransformation())
                            Button(enabled = !working && code.length >= 4, onClick = {
                                val entered = code
                                code = ""
                                action {
                                    try { view = engine.verifySms(entered) }
                                    catch (e: Exception) { view = PluginNativeSignIn.View(Status.Idle); throw e }
                                }
                            }) { Text("验证") }
                        }
                    }
                    qrPending -> {
                        Text(if (view.status == Status.Scanned) "已扫码，请在官方客户端确认" else "请用官方客户端扫码")
                        Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                            view.image?.let { NativeQr(it) }
                        }
                        Button(enabled = !working, onClick = { action { view = engine.begin() } }) { Text("刷新二维码") }
                    }
                    else -> {
                        if (view.status == Status.Expired) Text("二维码已过期")
                        Button(enabled = !working, onClick = { action { view = engine.begin() } }) { Text("生成二维码") }
                    }
                }
                TextButton(onClick = onClose) { Text("取消") }
            }
        }
    }
}

@Composable
private fun NativeQr(data: PluginNativeSignIn.Image) {
    when (data) {
        is PluginNativeSignIn.Image.Encoded -> {
            val bitmap = remember(data) {
                val bounds = BitmapFactory.Options().also { it.inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data.bytes, 0, data.bytes.size, bounds)
                if (bounds.outWidth in 1..1024 && bounds.outHeight in 1..1024)
                    BitmapFactory.decodeByteArray(data.bytes, 0, data.bytes.size)?.asImageBitmap()
                else null
            }
            bitmap?.let { Image(it, "登录二维码", Modifier.size(288.dp)) }
        }
        is PluginNativeSignIn.Image.Text -> {
            val matrix = remember(data.value) { runCatching { QRCodeWriter().encode(data.value, BarcodeFormat.QR_CODE, 0, 0) }.getOrNull() }
            if (matrix != null) Canvas(Modifier.size(288.dp)) {
                drawRect(Color.White)
                val unit = size.width / matrix.width
                repeat(matrix.height) { y -> repeat(matrix.width) { x ->
                    if (matrix[x, y]) drawRect(Color.Black, Offset(x * unit, y * unit), Size(unit + .3f, unit + .3f))
                } }
            }
        }
    }
}

@Composable
private fun YouTubeNativeSignInControl(manager: PluginManager, installed: PluginManager.State,
    control: org.json.JSONObject, mode: Mode, available: Boolean, onSaved: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    var show by remember(installed.revision, mode) { mutableStateOf(false) }
    val store = com.lladlam.melox.core.provider.youtubemusic.YouTubeSessionStore
    val revision by store.revision.collectAsState()
    val expired by store.expired.collectAsState()
    val pin = remember(revision, expired) { store.catalogPin(context) }
    val confirmed = remember(installed.revision) { mutableStateOf<com.lladlam.melox.core.provider.youtubemusic.YouTubeSessionStore.CatalogPin?>(null) }
    val scope = rememberCoroutineScope()
    var signingOut by remember(installed.revision) { mutableStateOf(false) }
    var message by remember(installed.revision) { mutableStateOf<String?>(null) }
    if (mode == Mode.YouTubeChannel) {
        Text(when {
            !pin.session.isLoggedIn -> "未登录宿主 YouTube Music 账号"
            pin.expired -> "登录已过期，请重新登录"
            else -> "当前频道：${pin.session.accountName.ifBlank { "YouTube Music" }}"
        })
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (pin.session.isLoggedIn) TextButton(enabled = available && !signingOut, onClick = { confirmed.value = pin }) {
            Text("退出宿主 YouTube Music 账号")
        }
        confirmed.value?.let { candidate ->
            AlertDialog(onDismissRequest = { if (!signingOut) confirmed.value = null }, title = { Text("退出 YouTube Music？") },
                text = { Text("这会退出宿主当前账号及频道，旧歌单、播放历史和已下载文件不会删除。") },
                dismissButton = { TextButton(enabled = !signingOut, onClick = { confirmed.value = null }) { Text("取消") } },
                confirmButton = { TextButton(enabled = !signingOut, onClick = {
                    signingOut = true
                    message = null
                    scope.launch {
                        try {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                manager.commitReviewedAccount(installed) {
                                    check(PluginNativeSignIn.allowed(installed, mode)) { "PERMISSION_DENIED" }
                                    store.clearIfCurrent(context, candidate)
                                }
                            }
                            confirmed.value = null
                            onSaved("已退出宿主 YouTube Music 账号")
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (failure: Exception) {
                            confirmed.value = null
                            message = PluginErrors.describe(failure)
                        } finally { signingOut = false }
                    }
                }) { Text("退出") } })
        }
    }
    TextButton(enabled = available && !signingOut && !control.optBoolean("disabled") &&
        (mode == Mode.YouTubeWeb || pin.session.isLoggedIn && !pin.expired),
        onClick = { show = true }) { Text(control.getString("label")) }
    if (!show) return
    Dialog(onDismissRequest = { show = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().heightIn(max = 680.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp)) {
                Text("YouTube Music 使用宿主账号。确认后将切换当前原生频道，插件不会收到 Cookie 或登录输入。")
                TextButton(onClick = { show = false }) { Text("关闭") }
                if (mode == Mode.YouTubeWeb) com.lladlam.melox.ui.account.YouTubeLoginScreen(
                    onDismiss = { show = false }, onLoggedIn = { show = false; onSaved("已保存宿主 YouTube Music 账号") },
                    onCommit = { expected, beforeRevision, candidate ->
                        manager.commitReviewedAccount(installed) {
                            check(PluginNativeSignIn.allowed(installed, mode))
                            com.lladlam.melox.core.provider.youtubemusic.YouTubeSessionStore.replaceVerified(context, expected, beforeRevision, candidate)
                        }
                    },
                ) else com.lladlam.melox.ui.provider.YouTubeAccountControls(
                    onRelogin = { show = false },
                    allowRelogin = false,
                    commitChannelChange = { change ->
                        manager.commitReviewedAccount(installed) {
                            check(PluginNativeSignIn.allowed(installed, mode))
                            change()
                        }
                    },
                    onChannelChanged = { show = false; onSaved("已切换当前频道") },
                )
            }
        }
    }
}
