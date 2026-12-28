package com.lladlam.melox.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lladlam.melox.core.plugin.*
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.glass.*
import kotlinx.coroutines.*

private val blue @Composable get() = if (MaterialTheme.colorScheme.background.red > .5f)
    Color(0xff0066d6) else Color(0xff65afff)
private val muted @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = .66f)

@Composable
private fun Heading(text: String) {
    Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Retry(message: String, retry: () -> Unit) {
    MeloXPreferenceGroup {
        MeloXPreferenceRow(message, showTopSeparator = false)
        MeloXInlineAction("重试", Modifier.fillMaxWidth().padding(12.dp), retry)
    }
}

private fun PluginMarket.Entry.action(installed: PluginManager.State?): String = when {
    installed == null -> "获取"
    PluginVersion.compare(version, installed.manifest.version) > 0 -> "更新"
    installed.archiveSha256 == sha256 -> "已安装"
    else -> "已装 " + installed.manifest.version
}

@Composable
internal fun PluginMarketScreen(exit: () -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { MeloXPlugins.get(context) }
    val installed by manager.plugins.collectAsState()
    var entries by remember { mutableStateOf<List<PluginMarket.Entry>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    LaunchedEffect(attempt, selected == null) {
        if (selected != null && entries != null) return@LaunchedEffect
        while (isActive) {
            try {
                entries = withContext(Dispatchers.IO) { PluginMarket.list() }
                failure = null
                if (entries?.none { it.source.value == selected } == true) selected = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failure = PluginErrors.describe(e) }
            delay(15 * 60_000L)
        }
    }
    val current = entries?.find { it.source.value == selected }
    if (current != null) {
        key(current.sha256) { MarketProduct(current, manager, installed[current.source]) { selected = null } }
        return
    }
    BackHandler(onBack = exit)
    val term = query.text.trim()
    val results = entries.orEmpty().filter {
        "${it.name} ${it.slug} ${it.caption}".contains(term, ignoreCase = true)
    }
    val scope = rememberCoroutineScope()
    MeloXPinnedListPage("插件市场", exit, MeloXBottomContentClearance, listState = list) {
        item {
            MeloXLocalFilterField(query, {
                val changed = query.text != it.text
                query = it
                if (changed) scope.launch { list.scrollToItem(0) }
            }, "搜索插件")
        }
        item {
            Column(Modifier.padding(top = 12.dp)) {
                when {
                    failure != null -> Retry("无法加载插件市场 · $failure") { attempt++ }
                    entries == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    results.isEmpty() && term.isBlank() -> MeloXPreferenceHeading("暂无可用插件")
                    results.isEmpty() -> MeloXPreferenceGroup {
                        MeloXPreferenceRow("没有匹配的插件", showTopSeparator = false)
                        MeloXInlineAction("清除搜索", Modifier.fillMaxWidth().padding(12.dp)) {
                            query = TextFieldValue()
                            focus.clearFocus()
                        }
                    }
                    else -> MeloXPreferenceHeading(if (term.isBlank()) "全部插件" else "搜索结果")
                }
            }
        }
        items(results, key = { it.source.value }) { entry ->
            val action = entry.action(installed[entry.source])
            fun open() { focus.clearFocus(); selected = entry.source.value }
            Column(Modifier.fillMaxWidth().clickable { open() }) {
                Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    MarketArtwork(entry, 62.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                        Text(entry.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(entry.caption, fontSize = 13.sp, color = muted)
                    }
                    Box(Modifier.background(blue.copy(alpha = .09f), RoundedCornerShape(50))
                        .widthIn(min = 72.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center) {
                        Text(action, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = blue)
                    }
                }
                HorizontalDivider(Modifier.padding(start = 75.dp), color = muted.copy(alpha = .13f))
            }
        }
    }
}

private data class Review(val bytes: ByteArray, val pkg: PluginArchiveReader.Package, val pinned: String?)

@Composable
private fun MarketProduct(entry: PluginMarket.Entry, manager: PluginManager,
                          installed: PluginManager.State?, back: () -> Unit) {
    var review by remember { mutableStateOf<Review?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler { if (!busy) back() }
    LaunchedEffect(attempt) {
        failure = null
        try {
            review = null
            review = withContext(Dispatchers.IO) {
                val bytes = PluginMarket.download(entry)
                Review(bytes, PluginArchiveReader.inspect(bytes), manager.publisherFingerprint(entry.source))
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failure = PluginErrors.describe(e) }
    }
    val data = review
    val manifest = data?.pkg?.manifest
    val old = installed?.let { it.publisher?.fingerprint ?: "unsigned" } ?: data?.pinned
    val publisher = data?.pkg?.publisher?.fingerprint ?: "unsigned"
    val changed = old != null && old != publisher
    var approved by remember(old, publisher) { mutableStateOf(false) }
    val remove = installed != null && PluginVersion.compare(entry.version, installed.manifest.version) <= 0
    val ready = !busy && (remove || (data != null && (!changed || approved)))
    var confirming by remember(installed?.archiveSha256) { mutableStateOf(false) }
    val buttonColor = if (remove) Color(0xffce2633) else Color(0xff0066d6)
    if (confirming && remove) {
        MeloXAlertDialog(visible = true, title = "卸载${entry.name}？", onDismiss = { confirming = false }) { close ->
            Text("插件将停用并移除。账号、收藏、历史和已下载的音乐会保留。",
                Modifier.padding(vertical = 16.dp), color = muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MeloXGlassButton(onClick = { close { confirming = false } }, modifier = Modifier.weight(1f)) {
                    Text("取消")
                }
                MeloXGlassButton(onClick = {
                    close {
                        confirming = false
                        busy = true
                        failure = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { manager.uninstall(entry.source) }
                                attempt++
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { failure = PluginErrors.describe(e) }
                            finally { busy = false }
                        }
                    }
                }, modifier = Modifier.weight(1f), style = MeloXGlassButtonStyle.Destructive) { Text("确认卸载") }
            }
        }
    }
    MeloXPinnedListPage("插件详情", { if (!busy) back() }, MeloXBottomContentClearance) {
        item {
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                MarketArtwork(entry, 110.dp)
                Column(Modifier.padding(start = 18.dp)) {
                    Heading(entry.name)
                    Text(entry.caption, color = muted, fontSize = 15.sp)
                    Spacer(Modifier.height(10.dp))
                    MeloXGlassButton(enabled = ready, style = MeloXGlassButtonStyle.Bordered,
                        tint = buttonColor, surfaceColor = buttonColor,
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 6.dp),
                        onClick = {
                            if (remove) {
                                confirming = true
                                return@MeloXGlassButton
                            }
                            if (data == null || manifest == null || !ready) return@MeloXGlassButton
                            busy = true
                            failure = null
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        val hash = if (changed && approved) data.pkg.archiveSha256 else null
                                        if (installed == null) manager.installFromUi(data.bytes, hash)
                                        else manager.update(entry.source, data.bytes, approvedManifest = manifest,
                                            approvedPublisherArchive = hash)
                                    }
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { failure = PluginErrors.describe(e) }
                                finally { busy = false }
                            }
                        }) {
                        Text(when {
                            busy -> "处理中…"
                            remove -> "卸载"
                            installed == null -> if (manifest?.isMusicSource == true) "安装并启用" else "确认安装"
                            else -> "确认更新"
                        }, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 15.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("版本" to entry.version, "大小" to "${(entry.bytes+1023)/1024} KB", "类别" to "插件")
                    .forEach { (label, value) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, color = muted, fontSize = 12.sp)
                            Text(value, fontWeight = FontWeight.SemiBold)
                        }
                    }
            }
            HorizontalDivider()
            if (failure != null && data == null) Retry("无法验证插件包 · $failure") { attempt++ }
            else if (failure != null) Text(failure.orEmpty(), color = MaterialTheme.colorScheme.error)
            else if (data == null || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (entry.note.isNotBlank() && entry.note != entry.caption) Text(entry.note, Modifier.padding(top = 14.dp))
            if (installed != null) Text("当前安装版本  ${installed.manifest.version}", Modifier.padding(top = 10.dp), color = muted)
        }
        item { ProjectDescription(entry) }
        if (manifest != null) item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Heading("插件隐私")
                Text("来源  MeloX-Third 插件市场", fontWeight = FontWeight.Medium)
                Text(if (publisher == "unsigned") "插件包校验通过。此插件未签名，无法验证发布者身份，请仅安装可信插件。"
                    else "签名已验证。首次安装前，请通过独立渠道核对发布者指纹。",
                    color = if (publisher == "unsigned") MaterialTheme.colorScheme.error else muted, fontSize = 14.sp)
                if (changed) {
                    Text("发布者密钥已变化\n原指纹  $old\n新指纹  $publisher", color = MaterialTheme.colorScheme.error)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MeloXGlassToggle(checked = approved, onCheckedChange = { if (!busy) approved = it })
                        Text("我已核对并授权发布者变化", Modifier.padding(start = 10.dp))
                    }
                }
                if (installed != null && PluginPermissions.expands(installed.manifest, manifest)) {
                    Text("权限已变化，请核对后更新。旧账号不会自动授权新凭据策略。", color = MaterialTheme.colorScheme.error)
                    PermissionDetails("更新前的权限", PluginPermissions.describe(installed.manifest))
                }
                Heading("请求的权限")
                PermissionSummary(manifest)
                PermissionDetails("技术信息与完整权限",
                    "作者  ${manifest.author ?: "未声明"}\n${manifest.sourceId.value}\nSHA-256  ${entry.sha256}\n" +
                        PluginPermissions.describe(manifest))
            }
        }
    }
}

@Composable
private fun PermissionDetails(title: String, value: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起$title" else title, color = blue) }
    if (expanded) SelectionContainer { Text(value, fontSize = 14.sp) }
}

@Composable
private fun PermissionSummary(manifest: PluginManifest) {
    val groups = manifest.capabilities.groupBy {
        when (it.wireName) {
            "authentication","sessionAdapter","subscriptionStatus","privateMessageRead","libraryHistory","userLibrary" -> "账号与个人数据"
            "playlistWrite","playlistCreate","playlistRename","playlistDelete","playlistRemoveMember","playlistReorder","favorites","libraryMutation" -> "修改音乐库"
            "resolver" -> "解析服务"
            else -> "音乐服务"
        }
    }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(22.dp))
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        groups.forEach { (title, permissions) ->
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(permissions.joinToString("、") { capabilityLabels[it.wireName] ?: it.wireName },
                fontSize = 14.sp, color = muted)
        }
        if (manifest.networkDomains.isNotEmpty()) {
            Text("网络访问", fontWeight = FontWeight.SemiBold)
            Text("允许连接 ${manifest.networkDomains.size} 个域名，详见完整权限。", color = muted, fontSize = 14.sp)
        }
    }
}

private val capabilityLabels = mapOf(
    "ui" to "插件界面", "localMedia" to "本地媒体", "search" to "搜索", "playback" to "播放",
    "lyrics" to "歌词", "playlists" to "查看歌单", "playlistWrite" to "添加歌曲", "playlistCreate" to "创建歌单",
    "playlistRename" to "重命名歌单", "playlistDelete" to "删除歌单", "playlistRemoveMember" to "移除歌曲",
    "playlistReorder" to "歌单排序", "catalogSearch" to "搜索曲库", "albums" to "专辑", "artists" to "歌手",
    "rankings" to "排行榜", "homeFeed" to "首页内容", "userLibrary" to "个人音乐库", "favorites" to "管理收藏",
    "favoriteTracksRead" to "读取收藏", "authentication" to "账号认证", "supplementalCatalog" to "扩展曲库",
    "recognitionRanking" to "识曲排序", "lyricLookup" to "查找歌词", "mediaSelection" to "音质选择",
    "libraryMutation" to "编辑音乐库", "privateMessageRead" to "读取私信", "sessionAdapter" to "账号会话",
    "libraryHistory" to "收藏与播放历史", "subscriptionStatus" to "会员状态", "community" to "评论与百科",
    "recommendations" to "个性推荐", "download" to "下载", "resolver" to "跨源解析",
)

@Composable
private fun ProjectDescription(entry: PluginMarket.Entry) {
    var description by remember(entry.commit) { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable(entry.commit) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(entry.commit, retry) {
        description = null
        description = try {
            withContext(Dispatchers.IO) {
                PluginMarket.readme(entry).trim().removePrefix("# MeloX " + entry.name).removePrefix("# " + entry.name)
                    .trim().replace("`", "").replace("**", "")
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { "" }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Heading("说明")
        Spacer(Modifier.height(8.dp))
        val body = description
        when {
            body == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            body.isBlank() -> Retry("暂时无法读取项目 README") { retry++ }
            else -> {
                var clipped by remember(body) { mutableStateOf(false) }
                SelectionContainer {
                    Text(body, fontSize = 15.sp, lineHeight = 22.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 4,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        onTextLayout = { if (!expanded) clipped = it.hasVisualOverflow })
                }
                if (clipped || expanded) {
                    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.align(Alignment.End)) {
                        Text(if (expanded) "收起" else "更多", color = blue)
                    }
                }
            }
        }
        HorizontalDivider()
    }
}
