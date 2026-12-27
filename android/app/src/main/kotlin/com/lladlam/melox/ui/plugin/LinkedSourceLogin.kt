package com.lladlam.melox.ui.plugin

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lladlam.melox.core.account.rememberNeteaseSessionStore
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.plugin.*
import com.lladlam.melox.ui.account.*
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import kotlinx.coroutines.*

/** A legacy link grant is not an independent login grant. Never copy the host session. */
internal fun linkedLoginTarget(state: PluginManager.State): MusicSource? {
    val m = state.manifest
    if (state.status != PluginManager.Status.Enabled || !state.integrityChecked) return null
    val target = LegacyAccountLink.linkTarget(m.sourceId, state.archiveSha256, m.authentication ?: return null) ?: return null
    if (target == MusicSource.Spotify) return target.takeIf { m.loginMethods.isEmpty() || "web:spotifyWeb" in m.loginMethods }
    if (m.loginMethods.isNotEmpty()) return null
    return target.takeIf { it in setOf(MusicSource.Netease, MusicSource.QQMusic, MusicSource.Kuwo,
        MusicSource.Kugou, MusicSource.KugouLite, MusicSource.Bilibili) }
}

@Composable
internal fun LinkedSourceLogin(manager: PluginManager, state: PluginManager.State, target: MusicSource) {
    val context = LocalContext.current.applicationContext
    val id = state.manifest.sourceId
    val policy = requireNotNull(state.manifest.authentication)
    val vault = remember(id) { PluginAccountVault(context, id) }
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var stamp by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val name = target.displayName
    fun inspect(afterLogin: Boolean) {
        if (working) return
        working = true
        failure = null
        scope.launch {
            try {
                val (selected, fingerprint) = withContext(Dispatchers.IO) {
                    vault.sessionStamp() to LegacyAccountLink.grant(context, id, state.archiveSha256, policy)?.fingerprint
                }
                check(manager.plugins.value[id] === state && (!afterLogin || selected == stamp))
                stamp = selected
                if (fingerprint != null) confirm = fingerprint
                else if (!afterLogin) open = true else failure = "未读取到有效的${name}账号，请重新登录。"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failure = "账号或插件已变化，请重试。" }
            finally { working = false }
        }
    }
    MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
        MeloXIosListRow(title = "登录 $name", subtitle = "登录内置账号后，由你确认是否关联此插件", showTopSeparator = false,
            onClick = if (working) null else ({ inspect(false) }))
        failure?.let { MeloXIosListRow(title = it) }
    }
    if (open) Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val close = { open = false }
        val done = { open = false; inspect(true) }
        Surface(Modifier.fillMaxSize()) {
            when (target) {
                MusicSource.Netease -> NeteaseLoginScreen(rememberNeteaseSessionStore(), close, done)
                MusicSource.QQMusic -> QQMusicLoginScreen(close, done)
                MusicSource.Kuwo -> KuwoLoginScreen(close, done)
                MusicSource.Kugou, MusicSource.KugouLite -> KugouLoginScreen(close, done, lite = target == MusicSource.KugouLite)
                MusicSource.Bilibili -> BilibiliLoginScreen(close, done)
                MusicSource.Spotify -> SpotifyLoginScreen(close, done)
                else -> Unit
            }
        }
    }
    confirm?.let { fingerprint ->
        AlertDialog(onDismissRequest = { if (!working) confirm = null }, title = { Text("关联当前${name}账号？") },
            text = { Text("仅允许此插件通过弥乐向 ${policy.domains.joinToString()} 发送授权请求。退出内置账号或更换插件包后需要重新关联。") },
            dismissButton = { TextButton(enabled = !working, onClick = { confirm = null }) { Text("取消") } },
            confirmButton = { TextButton(enabled = !working, onClick = {
                working = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            manager.changeAccount(state) {
                                check(vault.sessionStamp() == stamp)
                                vault.linkLegacy(state.archiveSha256, policy, fingerprint)
                            }
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failure = "关联失败，请重新检查账号。" }
                    finally { confirm = null; working = false }
                }
            }) { Text("关联并使用") } })
    }
}
