package com.lladlam.melox.ui.settings

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import androidx.compose.ui.res.stringResource
import com.lladlam.melox.R

import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.plugin.PluginUiEntries
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import com.lladlam.melox.core.plugin.PluginLan
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MusicProviderSelectionStore
import com.lladlam.melox.core.plugin.MeloXPlugins
import com.lladlam.melox.core.plugin.PluginArchiveReader
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginErrors
import com.lladlam.melox.core.plugin.PluginManager
import com.lladlam.melox.core.plugin.PluginManifest
import com.lladlam.melox.core.plugin.PluginPermissions
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.MeloXGlassToggle
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings uses the same lifecycle owner and dynamic directory as search and playback. */
@Composable
internal fun PluginSettings(openMarket: () -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { MeloXPlugins.get(context) }
    val plugins by manager.plugins.collectAsState()
    val damaged by manager.damagedPackages.collectAsState()
    val recoveryError by manager.recoveryError.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var catalogOpen by remember { mutableStateOf(false) }
    var catalogArchive by remember { mutableStateOf<ByteArray?>(null) }
    var pendingArchive by remember { mutableStateOf<ByteArray?>(null) }
    var pendingManifest by remember { mutableStateOf<PluginManifest?>(null) }
    var pendingPackage by remember { mutableStateOf<PluginArchiveReader.Package?>(null) }
    var publisherChangeApproved by remember { mutableStateOf(false) }
    var rememberedPublisher by remember { mutableStateOf<String?>(null) }
    var cleanPrivateData by remember { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<SourceId?>(null) }
    var diagnostics by remember { mutableStateOf<List<String>?>(null) }
    var diagnosticSource by remember { mutableStateOf<SourceId?>(null) }
    var selectedPluginId by remember { mutableStateOf<SourceId?>(null) }

    fun perform(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = PluginErrors.describe(failure)
            } finally {
                busy = false
            }
        }
    }

    suspend fun reviewArchive(archive: ByteArray) {
        val parsed = PluginArchiveReader.inspect(archive)
        if (parsed.manifest.apiVersion == 2) {
            withContext(Dispatchers.Main.immediate) { catalogArchive=archive;catalogOpen=true }
            return
        }
        val remembered = manager.publisherFingerprint(parsed.manifest.sourceId)
        withContext(Dispatchers.Main.immediate) {
            pendingArchive = archive
            pendingManifest = parsed.manifest
            pendingPackage = parsed
            publisherChangeApproved = false
            rememberedPublisher = remembered
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform {
            val archive = context.contentResolver.openInputStream(uri)?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= 4 * 1024 * 1024) { "插件包不能超过 4 MiB" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: error("无法读取插件包")
            reviewArchive(archive)
        }
    }

    if(catalogOpen) ReviewedCatalogSettings(manager,catalogArchive) { catalogOpen=false;catalogArchive=null }
    pendingManifest?.let { manifest ->
        val previous = plugins[manifest.sourceId]?.manifest
        val previousPublisher = plugins[manifest.sourceId]?.let { it.publisher?.fingerprint ?: "unsigned" }
            ?: rememberedPublisher
        val newPublisher = pendingPackage?.publisher?.fingerprint ?: "unsigned"
        val changedPublisher = previousPublisher != null && previousPublisher != newPublisher
        MeloXAlertDialog(
            visible = true,
            dismissEnabled = !busy,
            onDismiss = {
                if (!busy) {
                    pendingManifest = null
                    pendingArchive = null
                    pendingPackage = null
                }
            },
            title = if (manifest.apiVersion == 2) "查看只读协议申请" else if (previous == null) "安装 ${manifest.name}" else "更新 ${manifest.name}",
            maxHeightFraction = .92f,
        ) { close ->
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "${manifest.sourceId.value}\n${previous?.version?.let { "$it → " }.orEmpty()}${manifest.version}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "作者：${manifest.author ?: "未声明"}\n来源：${manifest.homepage ?: "本地导入，发布者身份未验证"}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "包 SHA-256：${pendingPackage?.archiveSha256}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
                Text(
                    if (newPublisher != "unsigned") {
                        "已验证包签名，公钥指纹：$newPublisher\n首次信任请通过独立渠道核对指纹；签名不代表插件安全。"
                    } else {
                        "无签名社区插件：无法验证发布者身份，仅从可信渠道安装。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (newPublisher == "unsigned") MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
                )
                if (changedPublisher) {
                    Text(
                        "发布者密钥变化\n原：$previousPublisher\n新：$newPublisher",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MeloXGlassToggle(
                            checked = publisherChangeApproved,
                            onCheckedChange = { publisherChangeApproved = it },
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("我已核对并授权发布者变化", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (previous != null && PluginPermissions.expands(previous, manifest)) {
                    Text(
                        "权限发生变化，请核对后确认。旧账号不会自动授权新凭据策略。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        "原权限\n${PluginPermissions.describe(previous)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text("本次权限", style = MaterialTheme.typography.bodySmall)
                Text(PluginPermissions.describe(manifest), style = MaterialTheme.typography.bodySmall)
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MeloXGlassButton(
                    onClick = {
                        close {
                            pendingManifest = null
                            pendingArchive = null
                            pendingPackage = null
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    style = MeloXGlassButtonStyle.Plain,
                ) { Text("取消") }
                MeloXGlassButton(
                    onClick = {
                        close {
                            val archive = pendingArchive
                            if (archive != null && manifest.apiVersion == 1) {
                                val approvedHash = if (changedPublisher && publisherChangeApproved) {
                                    pendingPackage?.archiveSha256
                                } else null
                                pendingManifest = null
                                pendingArchive = null
                                pendingPackage = null
                                perform {
                                    if (previous == null) manager.installFromUi(archive, approvedHash)
                                    else manager.update(manifest.sourceId, archive, approvedManifest = manifest,
                                        approvedPublisherArchive = approvedHash)
                                }
                            }
                        }
                    },
                    enabled = manifest.apiVersion == 1 && !busy && (!changedPublisher || publisherChangeApproved),
                    modifier = Modifier.weight(1f),
                    style = MeloXGlassButtonStyle.BorderedProminent,
                ) { Text(if (manifest.apiVersion == 2) "未开放安装" else if (previous == null) (if (manifest.isMusicSource) "安装并启用" else "确认安装") else "确认更新") }
            }
        }
    }

    pendingRemoval?.let { id ->
        MeloXAlertDialog(
            visible = true,
            dismissEnabled = !busy,
            onDismiss = { if (!busy) pendingRemoval = null },
            title = "卸载插件？",
        ) { close ->
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(id.value, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "将停用并删除插件包。收藏、历史、下载与发布者信任记录保留；插件媒体和图片没有共享缓存。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "可清除新版中该插件的全部普通存储，以及旧版当前可识别账号的存储。旧版已删除账号留下的无归属哈希文件无法可靠识别，会保留以免误删其他来源。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("同时清除插件凭据与普通存储", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall)
                    MeloXGlassToggle(checked = cleanPrivateData, onCheckedChange = { cleanPrivateData = it })
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MeloXGlassButton(
                    onClick = { close { pendingRemoval = null } },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    style = MeloXGlassButtonStyle.Plain,
                ) { Text("取消") }
                MeloXGlassButton(
                    onClick = {
                        close {
                            val clean = cleanPrivateData
                            pendingRemoval = null
                            perform {
                                // Clear private data first: if it fails, the plugin remains
                                // installed and the user can retry from the same entry.
                                if (clean) {
                                    val vault = com.lladlam.melox.core.plugin.PluginAccountVault(context, id)
                                    val accounts = vault.accounts().map { it.id }
                                    com.lladlam.melox.core.plugin.PluginStorage.clear(context, id, accounts)
                                    vault.clear()
                                    PluginLan.clearOrigin(context, id)
                                }
                                manager.uninstall(id)
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    style = MeloXGlassButtonStyle.Destructive,
                ) { Text("卸载") }
            }
        }
    }

    diagnostics?.let { lines ->
        MeloXAlertDialog(
            visible = true,
            onDismiss = { diagnostics = null },
            title = "插件诊断",
            maxHeightFraction = .85f,
        ) { close ->
            SelectionContainer(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 10.dp),
            ) {
                Text(
                    lines.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MeloXGlassButton(
                    onClick = {
                        diagnosticSource?.let { source ->
                            perform {
                                manager.clearDiagnostics(source)
                                val refreshed = manager.diagnostics(source)
                                withContext(Dispatchers.Main.immediate) { diagnostics = refreshed }
                            }
                        }
                    },
                    enabled = !busy && diagnosticSource != null,
                    modifier = Modifier.weight(1f),
                    style = MeloXGlassButtonStyle.Plain,
                ) { Text("清除记录") }
                MeloXGlassButton(
                    onClick = { close { diagnostics = null } },
                    modifier = Modifier.weight(1f),
                    style = MeloXGlassButtonStyle.Bordered,
                ) { Text("关闭") }
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
            MeloXIosListRow(
                title = "插件市场",
                subtitle = "从 MeloX-Third 下载插件",
                detail = "浏览",
                onClick = if (busy) null else openMarket,
                showTopSeparator = false,
            )
            MeloXIosListRow(
                title = stringResource(R.string.settings_ui_import),
                detail = if (busy) stringResource(R.string.settings_ui_busy) else stringResource(R.string.settings_ui_choose),
                onClick = if (busy) null else ({
                    try {
                        importer.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                    } catch (_: android.content.ActivityNotFoundException) {
                        error = context.getString(R.string.settings_file_picker_unavailable)
                    }
                }),
                showTopSeparator = true,
            )
            MeloXIosListRow(title="管理只读插件（V2）", detail="审核 / 会话 / 已保存的禁用包",
                onClick=if(busy)null else ({catalogArchive=null;catalogOpen=true}),showTopSeparator=true)
            val legacy=plugins.values.filter{it.manifest.apiVersion!=2}
            if (legacy.isEmpty()) {
                MeloXIosListRow(
                    title = stringResource(R.string.settings_ui_empty),
                    showTopSeparator = true,
                )
            } else {
                legacy.sortedBy { it.manifest.sourceId.value }.forEach { plugin ->
                    MeloXIosListRow(
                        title = plugin.manifest.name,
                        onClick = { selectedPluginId = plugin.manifest.sourceId },
                        showTopSeparator = true,
                    )
                }
            }
        }
        if (busy) {
            LinearProgressIndicator(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        error?.let {
            Text(
                it,
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        recoveryError?.let { message ->
            Spacer(Modifier.height(12.dp))
            MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
                MeloXIosListRow(
                    title = "启用状态恢复失败",
                    showTopSeparator = false,
                )
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(message, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    MeloXGlassButton(
                        onClick = { perform { manager.resetEnabledState() } },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        style = MeloXGlassButtonStyle.Bordered,
                    ) { Text("重置启用状态（保留插件包和数据）") }
                }
            }
        }
        damaged.forEach { item ->
            Spacer(Modifier.height(12.dp))
            MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
                MeloXIosListRow(
                    title = if (item.storageKey?.endsWith(".transaction") == true) {
                        "插件更新恢复失败"
                    } else "已隔离损坏包",
                    showTopSeparator = false,
                )
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${item.storageKey}\n${item.error}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (item.storageKey?.endsWith(".transaction") != true) {
                        MeloXGlassButton(
                            onClick = {
                                item.storageKey?.let { key -> perform { manager.dismissDamaged(key) } }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            style = MeloXGlassButtonStyle.Plain,
                        ) { Text("删除隔离副本") }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    val selectedPlugin = selectedPluginId?.let { plugins[it] }
    if (selectedPlugin != null) {
        PluginDetailDialog(
            plugin = selectedPlugin,
            manager = manager,
            busy = busy,
            onDismiss = { selectedPluginId = null },
            onToggleEnabled = {
                perform {
                    if (selectedPlugin.status == PluginManager.Status.Enabled) {
                        manager.disable(selectedPlugin.manifest.sourceId)
                    } else {
                        manager.enable(selectedPlugin.manifest.sourceId)
                    }
                }
            },
            onDiagnostics = {
                perform {
                    val lines = manager.diagnostics(selectedPlugin.manifest.sourceId)
                    withContext(Dispatchers.Main.immediate) {
                        diagnosticSource = selectedPlugin.manifest.sourceId
                        diagnostics = lines
                    }
                }
            },
            onUninstall = {
                selectedPluginId = null
                cleanPrivateData = false
                pendingRemoval = selectedPlugin.manifest.sourceId
            },
        )
    }
}

@Composable
private fun PluginDetailDialog(
    plugin: PluginManager.State,
    manager: PluginManager,
    busy: Boolean,
    onDismiss: () -> Unit,
    onToggleEnabled: () -> Unit,
    onDiagnostics: () -> Unit,
    onUninstall: () -> Unit,
) {
    val context = LocalContext.current
    val manifest = plugin.manifest
    val compatibility = com.lladlam.melox.playback.LegacyPluginPlayback.forPlugin(manifest.sourceId)
    compatibility?.initialize(context)
    val statusText = when (plugin.status) {
        PluginManager.Status.Enabled -> "已启用"
        PluginManager.Status.Disabled -> "已禁用"
        PluginManager.Status.Failed -> "启用失败"
    }
    var aggregate by remember(manifest.sourceId) {
        mutableStateOf(manifest.sourceId in MusicProviderSelectionStore.unifiedSourceIds(context))
    }
    MeloXAlertDialog(
        visible = true,
        dismissEnabled = !busy,
        onDismiss = { if (!busy) onDismiss() },
        title = manifest.name,
        maxHeightFraction = .92f,
    ) { close ->
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            MeloXIosListRow(
                title = "状态",
                detail = statusText,
                showTopSeparator = false,
            )
            MeloXIosListRow(
                title = "版本",
                detail = manifest.version,
                showTopSeparator = true,
            )
            MeloXIosListRow(
                title = "用途",
                detail = when {
                    manifest.isMusicSource -> "音乐源"
                    PluginCapability.Resolver in manifest.capabilities -> "回退解析"
                    else -> "扩展"
                },
                showTopSeparator = true,
            )
            if (PluginCapability.Search in manifest.capabilities) {
                MeloXIosListRow(
                    title = "跨来源搜索",
                    trailing = {
                        MeloXGlassToggle(
                            checked = aggregate,
                            onCheckedChange = { enabled ->
                                MusicProviderSelectionStore.setUnifiedPluginEnabled(context, manifest.sourceId, enabled)
                                aggregate = manifest.sourceId in MusicProviderSelectionStore.unifiedSourceIds(context)
                            },
                            enabled = !busy,
                        )
                    },
                    showTopSeparator = true,
                )
            }
            if (compatibility != null &&
                compatibility.isTrusted(plugin.archiveSha256) && plugin.status == PluginManager.Status.Enabled) {
                val useForLegacy by compatibility.enabled.collectAsState()
                MeloXIosListRow(
                    title = "用插件播放旧${compatibility.legacy.displayName}记录",
                    subtitle = "已有下载优先，开关可随时关闭",
                    trailing = {
                        MeloXGlassToggle(checked = useForLegacy, enabled = !busy,
                            onCheckedChange = { compatibility.setEnabled(context, it) })
                    },
                    showTopSeparator = true,
                )
            }
            val catalogBindings = listOf(
                com.lladlam.melox.core.provider.netease.LegacyNeteaseCommunity.community to "用插件读取网易云评论、楼中楼和歌曲百科",
                com.lladlam.melox.core.provider.netease.LegacyNeteaseCommunity.library to "用关联账号插件读取网易云歌单、收藏与最近播放",
                com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeMutation.route to "用 YouTube Music 插件处理喜欢、订阅和歌单编辑",
                com.lladlam.melox.core.plugin.ReviewedQQPlaylistWrite.binding to "用同账号 QQ 插件向确认归属的歌单追加歌曲（不改动收藏目录）",
                com.lladlam.melox.core.plugin.ReviewedQQPlaylistWrite.removal to "允许同账号 QQ 插件移除已确认唯一的普通歌单曲目",
                com.lladlam.melox.core.provider.qqmusic.LegacyQQFavorite.binding to "用关联插件处理 QQ 音乐喜欢与取消喜欢",
                com.lladlam.melox.core.provider.netease.LegacyNeteaseCommunity.edits to "用关联插件处理网易云收藏、歌单编辑与订阅（离线生成操作）",
                com.lladlam.melox.core.provider.netease.LegacyNeteaseCommunity.messages to "用关联插件生成网易云私信读取请求（正文不交给插件）",
                com.lladlam.melox.core.provider.netease.LegacyNeteaseCommunity.supplemental to "用插件读取网易云云盘、播客订阅和节目详情",
                com.lladlam.melox.core.provider.netease.LegacyNeteaseRecognition.route to "用插件排序网易云识曲候选（不传录音或指纹）",
                com.lladlam.melox.core.provider.netease.LegacyNeteaseCommunity.charts to "用插件读取网易云排行榜目录",
                com.lladlam.melox.core.provider.netease.LegacyNeteaseCommunity.radio to "用关联账号插件读取每日推荐、私人 FM 和心动模式",
                com.lladlam.melox.core.plugin.ReviewedSpotifyMedia.binding to "允许受审核的 Spotify 插件使用当前关联账号播放和下载（使用宿主授权引擎）",
                com.lladlam.melox.core.provider.spotify.LegacySpotifyLibrary.favoriteImport to "从已验收的 Spotify 插件导入当前账号收藏",
                com.lladlam.melox.core.provider.spotify.LegacySpotifyLibrary.library to "用同一 Spotify 账号的插件读取个人歌单、已保存专辑和关注歌手",
                com.lladlam.melox.core.provider.spotify.LegacySpotifyLibrary.members to "用同一 Spotify 账号的插件按快照排序、取消关注歌单",
                com.lladlam.melox.core.provider.spotify.LegacySpotifyLibrary.edits to "用同一 Spotify 账号的插件创建、改名和追加可编辑歌单",
                com.lladlam.melox.core.provider.spotify.LegacySpotifyFavorites.binding to "用插件同步同一 Spotify 账号的收藏",
                com.lladlam.melox.core.provider.spotify.LegacySpotifyDetails.binding to "用插件读取同一 Spotify 账号的歌单、专辑和艺人详情",
                com.lladlam.melox.core.provider.spotify.LegacySpotifySearch.catalog to "用插件搜索同一 Spotify 账号的歌单、专辑和艺人",
                com.lladlam.melox.core.provider.spotify.LegacySpotifySearch.binding to "用插件搜索同一 Spotify 账号的歌曲",
                com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeSearch.binding to "用插件搜索 YouTube Music 游客歌曲",
                com.lladlam.melox.core.provider.qishui.LegacyQishuiPlaylist.binding to "用插件读取汽水音乐游客歌单",
                com.lladlam.melox.core.provider.qishui.LegacyQishuiHome.binding to "用插件读取汽水音乐游客推荐",
                com.lladlam.melox.core.provider.qishui.LegacyQishuiSearch.binding to "用插件搜索汽水音乐游客内容",
                ReviewedMigrationPackages.qq to "用插件读取 QQ 音乐游客歌曲、首页推荐、详情与排行",
                com.lladlam.melox.core.plugin.ReviewedQishuiSearch.binding to "允许受审核汽水插件搜索匿名车机歌曲（保留旧歌曲 ID）",
                com.lladlam.melox.core.provider.qishui.LegacyCarAdapter.catalog to "用插件离线转换汽水车机搜索和歌单数据（不传凭据）",
                com.lladlam.melox.core.provider.qishui.LegacyCarAdapter.lyrics to "允许受审核插件读取匿名车机歌词并转换逐字格式",
                com.lladlam.melox.core.provider.qishui.LegacyCarAdapter.favorites to "用受审核插件读取或更改当前汽水车机账号的收藏（不传票据）",
                com.lladlam.melox.core.plugin.ReviewedQishuiLibrary.binding to "允许插件读取当前汽水车机账号资料与歌单（包含旧歌单入口；不传票据）",
                com.lladlam.melox.core.provider.qishui.LegacyQishuiLibrary.binding to "用同账号插件读取汽水 PC 资料与歌单（不替代车机）",
                ReviewedMigrationPackages.standard to "用插件读取旧酷狗游客目录和榜单",
                com.lladlam.melox.core.provider.kugou.LegacyLiteReward.route to "用已关联的概念版账号查询会员权益、处理签到与奖励",
                ReviewedMigrationPackages.lite to "用插件读取酷狗概念版游客目录和榜单",
                com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeLibrary.binding to "允许插件读取当前 YouTube Music 频道的资料、歌单、专辑和艺人",
                ReviewedMigrationPackages.youtube to "用插件读取 YouTube Music 游客目录",
                ReviewedMigrationPackages.jellyfinDelete to "允许插件删除旧 Jellyfin 歌单",
                com.lladlam.melox.core.provider.kugou.LegacyKugouSearch.standard to "用插件搜索旧酷狗游客内容",
                com.lladlam.melox.core.provider.kugou.LegacyKugouSearch.lite to "用插件搜索酷狗概念版游客内容",
                com.lladlam.melox.core.provider.bilibili.LegacyBilibiliSearch.binding to "用插件搜索 B 站游客内容",
                com.lladlam.melox.core.provider.bilibili.LegacyBilibiliSearch.library to "用插件读取旧 B 站收藏夹",
                com.lladlam.melox.core.provider.jellyfin.LegacyJellyfinSearch.binding to "用插件读取旧 Jellyfin 曲库和歌单",
                com.lladlam.melox.core.provider.jellyfin.LegacyJellyfinSearch.favorites to "用插件读写旧 Jellyfin 收藏",
                com.lladlam.melox.core.provider.jellyfin.LegacyJellyfinSearch.playlistWrites to "用插件编辑旧 Jellyfin 歌单",
                com.lladlam.melox.core.provider.jellyfin.LegacyJellyfinSearch.downloads to "用同一 Jellyfin 曲库的插件解析旧歌曲下载",
                com.lladlam.melox.core.provider.jellyfin.LegacyJellyfinSearch.lyrics to "用同一 Jellyfin 曲库的插件读取旧歌曲歌词",
                com.lladlam.melox.core.provider.qqmusic.LegacyQQMusicCatalog.binding to "用插件搜索 QQ 音乐歌单、专辑和歌手",
                com.lladlam.melox.core.provider.kuwo.KuwoProvider.legacySearch to "用插件搜索酷我歌曲",
                com.lladlam.melox.core.provider.netease.LegacyNeteaseSearch.binding to "用插件搜索网易云歌曲",
                com.lladlam.melox.core.provider.local.LegacyLocalPlugin.search to "用插件搜索和浏览本地歌曲",
                com.lladlam.melox.core.provider.local.LegacyLocalPlugin.favorites to "用插件读写本地歌曲收藏",
                com.lladlam.melox.core.provider.local.LegacyLocalPlugin.playlists to "用插件浏览和编辑本地歌单",
                com.lladlam.melox.core.provider.local.LegacyLocalPlugin.lyrics to "用插件读取本地缓存歌词",
            )
            val downloads = com.lladlam.melox.core.download.ReviewedMediaRoutes.bindings.map {
                it to "用插件下载旧${it.legacy.displayName}歌曲（保留原下载记录）"
            }
            val privateLibraries = com.lladlam.melox.core.music.provider.LinkedPluginLibrary.routes.map {
                val scope = if (it.legacy in setOf(MusicSource.QQMusic, MusicSource.Kuwo)) "账号资料、个人歌单与歌曲" else "个人歌单"
                it to "用已关联的${it.legacy.displayName}账号读取$scope"
            }
            val writers = com.lladlam.melox.core.provider.kugou.LegacyKugouWriter.routes.map {
                it to "用已关联的${it.legacy.displayName}账号读取可写歌单并追加歌曲"
            }
            val selectors = com.lladlam.melox.core.music.provider.ReviewedMediaSelection.routes.map {
                it to "用${it.legacy.displayName}插件选择已授权的播放候选（不传媒体地址）"
            }
            val lyricLookups = listOf(com.lladlam.melox.core.provider.bilibili.LegacyBilibiliLyricLookup.route to
                "用插件提取 B 站选集歌词检索词（保留原关联和对齐规则）")
            for ((binding, title) in catalogBindings + downloads + privateLibraries + writers + selectors + lyricLookups) {
                if (manifest.sourceId != binding.source || !binding.isTrusted(plugin.archiveSha256) ||
                    plugin.status != PluginManager.Status.Enabled) continue
                binding.initialize(context)
                val enabled by binding.enabled.collectAsState()
                MeloXIosListRow(
                    title = title,
                    trailing = {
                        MeloXGlassToggle(checked = enabled, enabled = !busy,
                            onCheckedChange = { binding.setEnabled(context, it) })
                    },
                    showTopSeparator = true,
                )
            }
            val lyricCompatibility = com.lladlam.melox.playback.LegacyPluginLyrics.forPlugin(manifest.sourceId)
            if (lyricCompatibility != null && lyricCompatibility.isTrusted(plugin.archiveSha256) &&
                plugin.status == PluginManager.Status.Enabled) {
                lyricCompatibility.initialize(context)
                val enabled by lyricCompatibility.enabled.collectAsState()
                MeloXIosListRow(
                    title = "用插件读取旧${lyricCompatibility.legacy.displayName}记录的歌词",
                    trailing = {
                        MeloXGlassToggle(checked = enabled, enabled = !busy,
                            onCheckedChange = { lyricCompatibility.setEnabled(context, it) })
                    },
                    showTopSeparator = true,
                )
            }
            if (manifest.usesLan) PluginLanSettings(manifest, manager, busy)
            if (!manifest.isMusicSource) PluginUiEntries(PluginUiSlot.PluginDetails, owner = manifest.sourceId, compact = true)
            plugin.error?.let { error ->
                MeloXIosListRow(
                    title = "运行状态",
                    detail = PluginErrors.message(error),
                    showTopSeparator = true,
                )
            }
            PluginDetailSection("插件 ID", manifest.sourceId.value)
            PluginDetailSection("作者", manifest.author ?: "未声明")
            PluginDetailSection("来源", manifest.homepage ?: "本地导入")
            PluginDetailSection("发布者", if (plugin.publisher != null) "已签名" else "未签名")
            plugin.publisher?.let { publisher ->
                PluginDetailSection("发布者指纹", publisher.fingerprint)
            }
            PluginDetailSection("包完整性", if (plugin.integrityChecked) "已验证" else "未验证")
            PluginDetailSection("SHA-256", plugin.archiveSha256, monospace = true)
            PluginDetailSection("权限", PluginPermissions.describe(manifest))
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MeloXGlassButton(
                        onClick = onDiagnostics,
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        style = MeloXGlassButtonStyle.Plain,
                    ) { Text("诊断") }
                    MeloXGlassButton(
                        onClick = onToggleEnabled,
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        style = MeloXGlassButtonStyle.Bordered,
                    ) { Text(if (plugin.status == PluginManager.Status.Enabled) "禁用" else "启用") }
                }
                MeloXGlassButton(
                    onClick = { close(onUninstall) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    style = MeloXGlassButtonStyle.Destructive,
                ) { Text("卸载插件") }
            }
            if (!manifest.isMusicSource) PluginAccounts(plugin, manager)
            else Text("请前往「音乐服务 → 音乐源」使用此音源和管理账号。")
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
        ) {
            MeloXGlassButton(
                onClick = { close(onDismiss) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                style = MeloXGlassButtonStyle.Bordered,
            ) { Text("关闭") }
        }
    }
}

@Composable
private fun PluginDetailSection(
    title: String,
    value: String,
    monospace: Boolean = false,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}


@Composable
internal fun PluginLanSettings(manifest: PluginManifest, manager: PluginManager, busy: Boolean) {
    val context = LocalContext.current
    val lan = remember(context, manifest) { PluginLan(context, manifest) }
    var saved by remember(lan) { mutableStateOf(lan.origin()?.toString().orEmpty()) }
    var address by remember(lan) { mutableStateOf(saved) }
    var saving by remember(lan) { mutableStateOf(false) }
    var error by remember(lan) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    OutlinedTextField(address, { address = it.take(256) }, label = { Text("NAS 地址") },
        placeholder = { Text("http://192.168.1.10:5666") }, enabled = !busy && !saving, singleLine = true)
    Text("仅授权此插件连接所填地址。使用 HTTP 时会话通过局域网明文传输。")
    fun save(value: String?) {
        saving = true
        error = null
        scope.launch {
            try {
                saved = withContext(Dispatchers.IO) {
                    manager.changeAccount(manifest.sourceId, manifest) { lan.save(value) }
                    lan.origin()?.toString().orEmpty()
                }
                address = saved
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = if (value != null && runCatching { PluginLan.parse(value) }.isFailure)
                    "请输入带 http:// 或 https:// 的私网 IPv4 地址和端口" else PluginErrors.describe(failure)
            } finally {
                saving = false
            }
        }
    }
    Row {
        TextButton(onClick = { save(address) }, enabled = !busy && !saving && address.isNotBlank() && address != saved) { Text("授权连接") }
        TextButton(onClick = { save(null) }, enabled = !busy && !saving && saved.isNotEmpty()) { Text("撤销授权") }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
