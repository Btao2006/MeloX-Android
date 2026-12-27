package com.lladlam.melox.ui.plugin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lladlam.melox.R
import com.lladlam.melox.core.account.rememberNeteaseSessionStore
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.core.plugin.*
import com.lladlam.melox.core.plugin.PluginNativeSignIn.Mode
import com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigPolicy
import com.lladlam.melox.ui.account.*
import com.lladlam.melox.ui.glass.*
import kotlinx.coroutines.*
import org.json.JSONObject

private fun defaults(id: String) = when (id) {
    "plugin:org.melox.netease" -> listOf("phone:neteaseSms", "web:neteaseWeb", "qr:neteaseQr")
    "plugin:org.melox.qqmusic" -> listOf("phone:qqSms", "qr:qqQr", "qr:wechatQr")
    "plugin:org.melox.kugou", "plugin:org.melox.kugou-lite" -> listOf("qr:kugouQr")
    "plugin:org.melox.kuwo" -> listOf("phone:kuwoSms")
    "plugin:org.melox.qishui" -> listOf("qr:qishuiCar")
    "plugin:org.melox.youtube-music" -> listOf("web:youtubeWeb")
    else -> emptyList()
}

@Composable
internal fun SourceLogin(manager: PluginManager, state: PluginManager.State): Set<String> = key(state.revision) {
    SourceLoginContent(manager, state)
}

@Composable
private fun SourceLoginContent(manager: PluginManager, state: PluginManager.State): Set<String> {
    val m = state.manifest
    val id = m.sourceId
    val context = LocalContext.current
    val declared = m.loginMethods.ifEmpty { defaults(id.value) }
    val linked = linkedLoginTarget(state)
    if (linked != null) {
        LinkedSourceLogin(manager, state, linked)
        return setOf("login")
    }
    if (m.authentication?.type == "oauth2Pkce") return emptySet<String>()
    val entries = m.contributions.filter { it.slot == PluginUiSlot.PluginDetails }
    val methods = declared.filter { method ->
        when (method) {
            "web:neteaseWeb", "qr:neteaseQr" -> PluginNativeSignIn.allowed(state, Mode.NeteaseSms)
            "phone:neteaseSms" -> PluginNativeSignIn.allowed(state, Mode.NeteaseSms) &&
                MeloXRemoteConfigPolicy.capabilityEnabled(context, "netease_phone_login")
            else -> if (method.startsWith("qr:entry:")) entries.any { method == "qr:entry:${it.id}" }
                else Mode.entries.any { it.wire == method.substringAfter(':') && PluginNativeSignIn.allowed(state, it) }
        }
    }.toMutableList()
    // Unreviewed packages can use their own isolated QR entry only.
    if (methods.isEmpty() && id.value == "plugin:org.melox.netease" && entries.any { it.id == "login" } &&
        (m.loginMethods.isEmpty() || "qr:neteaseQr" in declared)) methods += "qr:entry:login"
    val consumed = methods.filter { it.startsWith("qr:entry:") }.map { it.substringAfterLast(':') }.toMutableSet()
    if (declared.isNotEmpty() && defaults(id.value).isNotEmpty()) consumed += "login"
    if (methods.isEmpty()) {
        if (declared.isNotEmpty() || (m.authentication?.type in setOf("apiToken", "session") && entries.none { it.id == "login" }))
            Text("当前插件版本暂不支持直接登录。请检查插件更新。", Modifier.padding(16.dp))
    } else {
        var show by remember { mutableStateOf(false) }
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
            MeloXIosListRow(title = "登录 ${m.name}", showTopSeparator = false, onClick = { show = true })
        }
        if (show) {
            val close = { show = false }
            val only = methods.singleOrNull()
            if (only != null && only.startsWith("qr:entry:")) {
                PluginUiDialog(manager, id, state, entries.first { it.id == only.substringAfterLast(':') }, null, "", loginPage = true, close = close)
            } else Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Surface(Modifier.fillMaxSize()) {
                    if (id.value == "plugin:org.melox.netease" && methods.none { it.startsWith("qr:entry:") }) {
                        NeteaseSourceLogin(manager, state, methods, close)
                    } else Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
                        TextButton(onClick = close) { Text("‹ 返回") }
                        Text("登录 ${m.name}", style = MaterialTheme.typography.headlineLarge)
                        for (method in methods) key(method) {
                            if (method.startsWith("qr:entry:")) {
                                val entry = entries.first { it.id == method.substringAfterLast(':') }
                                var opened by remember { mutableStateOf(false) }
                                TextButton(onClick = { opened = true }) { Text(entry.title) }
                                if (opened) PluginUiDialog(manager, id, state, entry, null, "", loginPage = true) { opened = false }
                            } else {
                                val wire = method.substringAfter(':')
                                val label = when (wire) {
                                    "qqQr" -> "使用 QQ 扫码登录"
                                    "wechatQr" -> "使用微信扫码登录"
                                    "youtubeWeb" -> "使用网页登录"
                                    "qishuiCar" -> "汽水音乐车机扫码登录"
                                    else -> if (method.startsWith("phone:")) "手机号登录" else "扫码登录"
                                }
                                PluginNativeSignInControl(manager, state, JSONObject().put("value", wire).put("label", label), true) { close() }
                                if (wire == "youtubeWeb") PluginNativeSignInControl(manager, state,
                                    JSONObject().put("value", "youtubeChannel").put("label", "选择频道"), true) { close() }
                            }
                        }
                    }
                }
            }
        }
    }
    return consumed
}

@Composable
private fun NeteaseSourceLogin(manager: PluginManager, state: PluginManager.State, methods: List<String>, close: () -> Unit) {
    val context = LocalContext.current
    val session = rememberNeteaseSessionStore()
    val vault = remember { PluginAccountVault(context, state.manifest.sourceId) }
    val stamp = remember { vault.sessionStamp() }
    val scope = rememberCoroutineScope()
    var method by remember { mutableStateOf(methods.first()) }
    var pending by remember { mutableStateOf<Pair<String, String>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val back = { if (method == methods.first()) close() else method = methods.first() }
    val accept: suspend (String) -> Result<Unit> = { raw ->
        try {
            val token = checkNotNull(PluginNativeSignIn.neteaseToken(raw))
            val profile = NeteaseSearchClient().accountProfile("MUSIC_U=$token")
            check(profile.userId > 0 && manager.plugins.value[state.manifest.sourceId] === state)
            currentCoroutineContext().ensureActive()
            pending = profile.userId.toString() to token
            Result.success(Unit)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { Result.failure(IllegalStateException("网易云音乐账号验证失败")) }
    }
    val candidate = pending
    if (candidate != null) {
        Column(Modifier.safeDrawingPadding().padding(24.dp)) {
            Text("使用网易云音乐账号 ${candidate.first} 登录？", style = MaterialTheme.typography.headlineSmall)
            Text("仅用于此插件，不会替换原音乐源或播放账号。")
            failure?.let { Text(it) }
            Button(enabled = !saving, onClick = {
                saving = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            manager.commitReviewedAccount(state) {
                                check(PluginNativeSignIn.allowed(state, Mode.NeteaseSms) && vault.sessionStamp() == stamp)
                                vault.importTokenAndActivate("网易云音乐 · ${candidate.first}", candidate.second,
                                    requireNotNull(state.manifest.authentication), candidate.first)
                            }
                        }
                        close()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failure = "账号或插件已变化，请重新登录。" }
                    finally { saving = false }
                }
            }) { Text("确认登录") }
            TextButton(enabled = !saving, onClick = close) { Text("取消") }
        }
    } else when (method) {
        "phone:neteaseSms" -> {
            val engine = remember { PluginNativeSignIn.open(context, manager, state, Mode.NeteaseSms) }
            DisposableEffect(engine) { onDispose { engine.close() } }
            MeloXPhoneCodeLoginScreen(serviceName = stringResource(R.string.account_netease), brandColor = Color(0xFFE60026),
                description = stringResource(R.string.account_netease_phone_desc), onClose = close,
                onSendCode = { _, phone -> runCatching { engine.requestSms(phone); Unit } },
                onSubmitCode = { _, _, code -> runCatching { engine.verifySms(code); engine.confirm(); close() } },
                onWebLogin = if ("web:neteaseWeb" in methods) ({ method = "web:neteaseWeb" }) else null,
                onQrLogin = if ("qr:neteaseQr" in methods) ({ method = "qr:neteaseQr" }) else null)
        }
        "web:neteaseWeb" -> Column(Modifier.fillMaxSize()) {
            if ("qr:neteaseQr" in methods) TextButton(onClick = { method = "qr:neteaseQr" }) { Text("扫码登录") }
            NeteaseLoginScreen(session, back, {}, pluginWeb = accept)
        }
        "qr:neteaseQr" -> NeteaseQrLoginScreen(session, back, {}, pluginQr = accept)
    }
}
