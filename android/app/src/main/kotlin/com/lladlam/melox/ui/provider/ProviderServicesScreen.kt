package com.lladlam.melox.ui.provider

import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.plugin.PluginUiEntries
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.lladlam.melox.R
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicServiceSources
import com.lladlam.melox.core.plugin.MeloXPlugins
import com.lladlam.melox.core.plugin.PluginErrors
import com.lladlam.melox.core.plugin.PluginManager
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.ui.settings.MeloXSettingsDetailActivity
import com.lladlam.melox.ui.settings.SettingsRoute
import com.lladlam.melox.core.music.provider.MusicProviderSelectionStore
import com.lladlam.melox.core.provider.netease.neteaseManagementAccount
import com.lladlam.melox.core.music.provider.ProviderAccountManager
import com.lladlam.melox.core.music.provider.ThirdPartyMusicSourceConsentStore
import com.lladlam.melox.core.provider.lxuser.LxUserSourceStore
import com.lladlam.melox.core.provider.jellyfin.JellyfinApiClient
import com.lladlam.melox.core.provider.jellyfin.JellyfinSessionStore
import com.lladlam.melox.core.provider.local.LocalMediaScanner
import com.lladlam.melox.core.provider.local.LocalMusicRepository
import com.lladlam.melox.core.provider.local.LocalScanRoot
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.account.KugouLoginScreen
import com.lladlam.melox.ui.account.KuwoLoginScreen
import com.lladlam.melox.ui.account.QQMusicLoginScreen
import com.lladlam.melox.ui.account.AppleMusicLoginScreen
import com.lladlam.melox.ui.account.BilibiliLoginScreen
import com.lladlam.melox.ui.account.SpotifyLoginScreen
import com.lladlam.melox.ui.account.YouTubeLoginScreen
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.glass.MeloXGlassToggle
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import com.lladlam.melox.ui.glass.MeloXIosTopBar
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXSystemColors
import com.lladlam.melox.ui.glass.MeloXGlassTextField
import com.lladlam.melox.ui.legal.MeloXLegalDocument
import com.lladlam.melox.ui.legal.MeloXLegalDocumentDialog
import com.lladlam.melox.ui.legal.MeloXThirdPartyMusicSourceConsentDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ServicesAccountAction { Logout, Switch }

@Composable
fun ProviderServicesScreen(
    currentSource: MusicSource,
    onSourceSelected: (MusicSource) -> Unit,
    neteaseSession: NeteaseSessionStore,
    onNeteaseLogin: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val sourceRevision by MusicProviderSelectionStore.changes.collectAsState()
    val selectedId = remember(context, sourceRevision) { MusicProviderSelectionStore.selectedSourceId(context) }
    val registry = remember(context) { MeloXMusicProviders.create(context) }
    val registryRevision by registry.changes.collectAsState()
    val pluginManager = remember(context) { MeloXPlugins.get(context) }
    val installedPlugins by pluginManager.plugins.collectAsState()
    val pluginSources = remember(registry, registryRevision, installedPlugins) {
        val registered = registry.enabledDynamicProviders().filterIsInstance<PluginMusicProvider>().mapTo(mutableSetOf()) { it.sourceId }
        MusicServiceSources.pluginEntries(installedPlugins, registered)
    }
    var inspectedSource by rememberSaveable { mutableStateOf<String?>(null) }
    var enablingSource by remember { mutableStateOf<SourceId?>(null) }
    var pluginError by remember { mutableStateOf<Pair<SourceId, String>?>(null) }
    val inspectedId = inspectedSource?.let(SourceId::parse)
    val pluginPanel = pluginSources.firstOrNull { it.id == inspectedId }
        ?: pluginSources.firstOrNull { it.id == selectedId }
    val showNativeAccount = selectedId.builtIn != null && pluginPanel == null
    val accountManager = remember(neteaseSession) {
        ProviderAccountManager(context, neteaseManagementAccount(context, neteaseSession))
    }
    var showQQLogin by remember(currentSource) { mutableStateOf(false) }
    var showQishuiLogin by remember(currentSource) { mutableStateOf(false) }
    var showKugouLiteLogin by remember(currentSource) { mutableStateOf(false) }
    var showKuwoLogin by remember(currentSource) { mutableStateOf(false) }
    var showAppleMusicLogin by remember(currentSource) { mutableStateOf(false) }
    var showBilibiliLogin by remember(currentSource) { mutableStateOf(false) }
    var showSpotifyLogin by remember(currentSource) { mutableStateOf(false) }
    var showYouTubeLogin by remember(currentSource) { mutableStateOf(false) }
    var loginRevision by remember(currentSource) { mutableStateOf(0) }
    var pendingAction by remember { mutableStateOf<Pair<MusicSource, ServicesAccountAction>?>(null) }
    var unifiedEnabled by remember { mutableStateOf(MusicProviderSelectionStore.unifiedEnabled(context)) }
    var unifiedIds by remember(selectedId) { mutableStateOf(MusicProviderSelectionStore.unifiedSourceIds(context)) }
    var thirdPartySourcesEnabled by remember { mutableStateOf(ThirdPartyMusicSourceConsentStore.enabled(context)) }
    var membershipFallbackOnly by remember { mutableStateOf(ThirdPartyMusicSourceConsentStore.membershipFallbackOnly(context)) }
    var showThirdPartySourceConsent by remember { mutableStateOf(false) }
    var showThirdPartySourceAgreement by remember { mutableStateOf(false) }
    var lxSources by remember { mutableStateOf(LxUserSourceStore.list(context)) }
    var showLxImportDialog by remember { mutableStateOf(false) }
    var lxImportUrl by remember { mutableStateOf("") }
    var lxImportError by remember { mutableStateOf<String?>(null) }
    var showJellyfinDialog by remember { mutableStateOf(false) }
    var jellyfinServerUrl by remember { mutableStateOf(JellyfinSessionStore.read(context).serverUrl) }
    var jellyfinUsername by remember { mutableStateOf(JellyfinSessionStore.read(context).userName) }
    var jellyfinPassword by remember { mutableStateOf("") }
    var jellyfinError by remember { mutableStateOf<String?>(null) }
    var jellyfinBusy by remember { mutableStateOf(false) }
    var jellyfinTrustServer by remember { mutableStateOf(false) }
    val localRepository = remember(context) { LocalMusicRepository(context) }
    var localTrackCount by remember { mutableStateOf(0) }
    var localScanRoots by remember { mutableStateOf(emptyList<LocalScanRoot>()) }
    var localStateRevision by remember { mutableIntStateOf(0) }
    var localScanBusy by remember { mutableStateOf(false) }
    var localScanMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun selectPlugin(id: SourceId): Boolean {
        val state = pluginManager.plugins.value[id] ?: return false
        val provider = registry[id] as? PluginMusicProvider ?: return false
        if (!state.manifest.isMusicSource || state.status != PluginManager.Status.Enabled ||
            state.manifest != provider.manifest) return false
        MusicProviderSelectionStore.setSelectedSourceId(context, id)
        return true
    }
    fun enablePlugin(id: SourceId) {
        if (enablingSource != null) return
        enablingSource = id
        pluginError = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { pluginManager.enable(id) }
                if (inspectedSource == id.value && selectPlugin(id)) inspectedSource = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                pluginError = id to PluginErrors.describe(failure)
            } finally {
                enablingSource = null
            }
        }
    }
    val localScanner = remember(context) { LocalMediaScanner(context, localRepository) }
    fun scanLocalMusic() {
        if (localScanBusy) return
        localScanBusy = true
        localScanMessage = null
        scope.launch {
            try {
                val report = localScanner.scanReport()
                localTrackCount = report.records.size
                localScanMessage = if (report.incompleteSources == 0) context.getString(R.string.provider_scanned_count, report.records.size)
                    else "已索引 ${report.records.size} 首；${report.incompleteSources} 个来源暂不可读，已保留原记录"
                localStateRevision++
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) { localScanMessage = failure.message ?: context.getString(R.string.provider_scan_failed) }
            finally { localScanBusy = false }
        }
    }
    LaunchedEffect(localStateRevision) {
        val snapshot = withContext(Dispatchers.IO) {
            localRepository.tracks().size to localRepository.scanRoots()
        }
        localTrackCount = snapshot.first
        localScanRoots = snapshot.second
    }
    val localPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) scanLocalMusic() else localScanMessage = context.getString(R.string.provider_audio_permission)
    }
    val localTreeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val saved = runCatching {
            val flags = persistableTreeFlags(context, uri)
            localRepository.addScanRoot(LocalScanRoot(uri.toString(), flags))
        }.onFailure { localScanMessage = it.message ?: context.getString(R.string.provider_folder_auth_failed) }
        if (saved.isSuccess) scanLocalMusic()
    }
    fun requestLocalScan() {
        if (Build.VERSION.SDK_INT >= 33) {
            localPermissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            localPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    val lxFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val failures = mutableListOf<String>()
            var imported = 0
            uris.forEachIndexed { index, uri ->
                runCatching {
                    val script = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error(context.getString(R.string.provider_source_unreadable))
                    }
                    withContext(Dispatchers.IO) { LxUserSourceStore.import(context, script) }
                }.onSuccess {
                    imported++
                }.onFailure {
                    failures += context.getString(R.string.provider_file_import_failed, index + 1, it.message ?: context.getString(R.string.provider_import_generic_failed))
                }
            }
            lxSources = LxUserSourceStore.list(context)
            lxImportError = when {
                failures.isEmpty() -> context.getString(R.string.provider_imported_count, imported)
                imported > 0 -> context.getString(R.string.provider_imported_partial, imported, failures.size, failures.joinToString("\n"))
                else -> failures.joinToString("\n")
            }
            showLxImportDialog = true
        }
    }

    if (showQishuiLogin && currentSource == MusicSource.Qishui) {
        com.lladlam.melox.ui.account.QishuiLoginScreen(
            onDismiss = { showQishuiLogin = false },
            onLoggedIn = { showQishuiLogin = false; loginRevision++ },
        )
        return
    }
    if (showQQLogin && currentSource == MusicSource.QQMusic) {
        QQMusicLoginScreen(
            onDismiss = { showQQLogin = false },
            onLoggedIn = { showQQLogin = false; loginRevision++ },
        )
        return
    }
    if (showKugouLiteLogin && currentSource == MusicSource.KugouLite) {
        KugouLoginScreen(
            lite = true,
            onDismiss = { showKugouLiteLogin = false },
            onLoggedIn = { showKugouLiteLogin = false; loginRevision++ },
        )
        return
    }
    if (showKuwoLogin && currentSource == MusicSource.Kuwo) {
        KuwoLoginScreen(
            onDismiss = { showKuwoLogin = false },
            onLoggedIn = { showKuwoLogin = false; loginRevision++ },
        )
        return
    }
    if (showAppleMusicLogin && currentSource == MusicSource.AppleMusic) {
        AppleMusicLoginScreen(
            onDismiss = { showAppleMusicLogin = false },
            onLoggedIn = { showAppleMusicLogin = false; loginRevision++ },
        )
        return
    }
    if (showBilibiliLogin && currentSource == MusicSource.Bilibili) {
        BilibiliLoginScreen(
            onDismiss = { showBilibiliLogin = false },
            onLoggedIn = { showBilibiliLogin = false; loginRevision++ },
        )
        return
    }
    if (showSpotifyLogin && currentSource == MusicSource.Spotify) {
        SpotifyLoginScreen(
            onDismiss = { showSpotifyLogin = false },
            onLoggedIn = { showSpotifyLogin = false; loginRevision++ },
        )
        return
    }
    if (showYouTubeLogin && currentSource == MusicSource.YouTubeMusic) {
        YouTubeLoginScreen(
            onDismiss = { showYouTubeLogin = false },
            onLoggedIn = { showYouTubeLogin = false; loginRevision++ },
        )
        return
    }

    val currentAccount = remember(loginRevision, currentSource) {
        accountManager.state(currentSource)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 18.dp, bottom = MeloXBottomContentClearance),
    ) {
        MeloXIosTopBar(
            title = stringResource(R.string.provider_music_services),
            contentPadding = PaddingValues(horizontal = 0.dp),
            navigation = {
                Box(
                    Modifier
                        .size(44.dp)
                        .clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    MeloXSymbolIcon(MeloXSymbol.ChevronLeft, Modifier.size(28.dp), MaterialTheme.colorScheme.onBackground, iconSize = 24.sp)
                }
            },
        )
        Spacer(Modifier.size(26.dp))

        ServicesSectionLabel(stringResource(R.string.provider_sources))
        val builtInSources = MusicProviderSelectionStore.visibleSources()
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
            builtInSources.forEachIndexed { index, source ->
                MusicServiceSourceRow(
                    title = source.displayName,
                    selected = source == selectedId.builtIn,
                    showTopSeparator = index > 0,
                    onClick = {
                        inspectedSource = null
                        onSourceSelected(source)
                    },
                )
            }
            pluginSources.forEachIndexed { index, source ->
                MusicServiceSourceRow(
                    title = source.plugin.manifest.name,
                    subtitle = PluginServiceStatus(source),
                    selected = source.canSelect && source.id == selectedId,
                    showTopSeparator = builtInSources.isNotEmpty() || index > 0,
                    onClick = {
                        inspectedSource = if (source.canSelect && selectPlugin(source.id)) null else source.id.value
                    },
                )
            }
        }
        Spacer(Modifier.size(24.dp))
        if (pluginPanel != null) {
            ServicesSectionLabel(stringResource(if (pluginPanel.canSelect) R.string.provider_current_account else R.string.provider_plugin_setup))
            PluginMusicServiceControls(
                entry = pluginPanel,
                manager = pluginManager,
                busy = enablingSource != null,
                error = pluginError?.takeIf { it.first == pluginPanel.id }?.second,
                onEnable = { enablePlugin(pluginPanel.id) },
            )
        } else if (selectedId.builtIn == null) {
            MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
                MeloXIosListRow(
                    title = stringResource(R.string.provider_plugin_source_unavailable),
                    subtitle = selectedId.value,
                    showTopSeparator = false,
                )
            }
        }
        if (showNativeAccount) {
            ServicesSectionLabel(stringResource(R.string.provider_current_account))
            MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
                MeloXIosListRow(
                    title = currentSource.displayName,
                    subtitle = when {
                        currentSource == MusicSource.Local -> stringResource(R.string.provider_local_no_login)
                        currentAccount.loggedIn && !currentAccount.accountId.isNullOrBlank() -> stringResource(R.string.provider_logged_in_id, currentAccount.accountId!!)
                        currentAccount.loggedIn -> stringResource(R.string.provider_logged_in)
                        else -> stringResource(R.string.provider_logged_out_tap)
                    },
                    leading = { MeloXSymbolIcon(MeloXSymbol.Person, Modifier.size(25.dp), MeloXSystemColors.Red) },
                    onClick = if (currentAccount.loggedIn) null else {
                        {
                            when (currentSource) {
                                MusicSource.Netease -> onNeteaseLogin()
                                MusicSource.QQMusic -> showQQLogin = true
                                MusicSource.Qishui -> showQishuiLogin = true
                                MusicSource.Kugou -> Unit // Retired source; retained only for stored identities.
                                MusicSource.KugouLite -> showKugouLiteLogin = true
                                MusicSource.Kuwo -> showKuwoLogin = true
                                MusicSource.AppleMusic -> showAppleMusicLogin = true
                                MusicSource.Bilibili -> showBilibiliLogin = true
                                MusicSource.Spotify -> showSpotifyLogin = true
                                MusicSource.YouTubeMusic -> showYouTubeLogin = true
                                MusicSource.Jellyfin -> { jellyfinError = null; showJellyfinDialog = true }
                                MusicSource.Local -> Unit
                            }
                        }
                    },
                    showTopSeparator = false,
                )
                if (currentAccount.loggedIn) {
                    MeloXIosListRow(
                        title = stringResource(R.string.provider_switch_account),
                        subtitle = stringResource(R.string.provider_switch_relogin_subtitle),
                        leading = { MeloXSymbolIcon(MeloXSymbol.Refresh, Modifier.size(24.dp), MeloXSystemColors.Red) },
                        onClick = { pendingAction = currentSource to ServicesAccountAction.Switch },
                    )
                    MeloXIosListRow(
                        title = stringResource(R.string.provider_logout_title, currentSource.displayName),
                        subtitle = stringResource(R.string.provider_logout_this),
                        leading = { MeloXSymbolIcon(MeloXSymbol.Xmark, Modifier.size(24.dp), MeloXSystemColors.Red) },
                        onClick = { pendingAction = currentSource to ServicesAccountAction.Logout },
                    )
                }
            }
        }

        Spacer(Modifier.size(24.dp))
        if (showNativeAccount && currentSource == MusicSource.YouTubeMusic && currentAccount.loggedIn) {
            YouTubeAccountControls(onRelogin = { showYouTubeLogin = true })
            Spacer(Modifier.size(24.dp))
        }
        if (showNativeAccount && currentSource == MusicSource.Local) {
            ServicesSectionLabel(stringResource(R.string.provider_local_library))
            MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
                MeloXIosListRow(
                    title = if (localScanBusy) stringResource(R.string.provider_scanning_local) else stringResource(R.string.provider_scan_device),
                    subtitle = stringResource(R.string.provider_scan_subtitle, localTrackCount),
                    leading = { MeloXSymbolIcon(MeloXSymbol.Search, Modifier.size(24.dp), MeloXSystemColors.Red) },
                    onClick = { requestLocalScan() },
                    showTopSeparator = false,
                )
                MeloXIosListRow(
                    title = stringResource(R.string.provider_add_folder),
                    leading = { MeloXSymbolIcon(MeloXSymbol.Storage, Modifier.size(24.dp), MeloXSystemColors.Red) },
                    onClick = { localTreeLauncher.launch(null) },
                    showTopSeparator = true,
                )
                localScanMessage?.let { message ->
                    MeloXIosListRow(
                        title = message,
                        leading = { Spacer(Modifier.width(25.dp)) },
                        onClick = null,
                        showTopSeparator = true,
                    )
                }
                localScanRoots.forEach { root ->
                    MeloXIosListRow(
                        title = stringResource(R.string.provider_authorized_folder),
                        subtitle = root.uri,
                        leading = { Spacer(Modifier.width(25.dp)) },
                        detail = stringResource(R.string.provider_remove),
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { localRepository.removeScanRoot(root.uri) }
                                runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(root.uri), root.persistedFlags) }
                                localStateRevision++
                                scanLocalMusic()
                            }
                        },
                        showTopSeparator = true,
                    )
                }
            }
            Spacer(Modifier.size(24.dp))
        }
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
            MeloXIosListRow(
                title = stringResource(R.string.provider_plugin_manage),
                onClick = { MeloXSettingsDetailActivity.launch(context, SettingsRoute.Plugins, currentSource) },
                showTopSeparator = false,
            )
        }
        installedPlugins.values.filter { !it.manifest.isMusicSource }.forEach { state ->
            PluginUiEntries(PluginUiSlot.Services, owner = state.manifest.sourceId, groupedRows = true)
        }
        Spacer(Modifier.size(24.dp))
        ServicesSectionLabel(stringResource(R.string.provider_third_party))
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
            MeloXIosListRow(
                title = "Jellyfin",
                subtitle = if (accountManager.state(MusicSource.Jellyfin).loggedIn) stringResource(R.string.provider_jellyfin_connected) else stringResource(R.string.provider_jellyfin_connect_hint),
                leading = { MeloXSymbolIcon(MeloXSymbol.Devices, Modifier.size(24.dp), MeloXSystemColors.Red) },
                onClick = { jellyfinError = null; showJellyfinDialog = true },
                showTopSeparator = false,
            )
            MeloXIosListRow(
                title = stringResource(R.string.provider_enable_third_party),
                subtitle = stringResource(R.string.provider_third_party_consent_hint),
                leading = { MeloXSymbolIcon(MeloXSymbol.Info, Modifier.size(24.dp), MeloXSystemColors.Red) },
                trailing = {
                    MeloXGlassToggle(
                        checked = thirdPartySourcesEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) showThirdPartySourceConsent = true
                            else {
                                ThirdPartyMusicSourceConsentStore.reject(context)
                                thirdPartySourcesEnabled = false
                            }
                        },
                    )
                },
                showTopSeparator = true,
            )
            if (thirdPartySourcesEnabled) {
                MeloXIosListRow(
                    title = stringResource(R.string.provider_membership_fallback),
                    subtitle = stringResource(R.string.provider_membership_fallback_subtitle),
                    leading = { Spacer(Modifier.width(25.dp)) },
                    trailing = {
                        MeloXGlassToggle(
                            checked = membershipFallbackOnly,
                            onCheckedChange = {
                                membershipFallbackOnly = it
                                ThirdPartyMusicSourceConsentStore.setMembershipFallbackOnly(context, it)
                            },
                        )
                    },
                    showTopSeparator = false,
                )
                ResolverSettingsRows()
                MeloXIosListRow(
                    title = stringResource(R.string.provider_view_third_party_terms),
                    subtitle = stringResource(R.string.provider_third_party_terms_subtitle),
                    leading = { Spacer(Modifier.width(25.dp)) },
                    onClick = { showThirdPartySourceAgreement = true },
                )
            }
        }

        if (thirdPartySourcesEnabled) {
            Spacer(Modifier.size(24.dp))
            ServicesSectionLabel(stringResource(R.string.provider_added_sources))
            MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
                MeloXIosListRow(
                    title = stringResource(R.string.provider_add_source),
                    subtitle = stringResource(R.string.provider_add_source_subtitle),
                    leading = { MeloXSymbolIcon(MeloXSymbol.Plus, Modifier.size(24.dp), MeloXSystemColors.Red) },
                    onClick = { showLxImportDialog = true; lxImportError = null },
                    showTopSeparator = false,
                )
                lxSources.forEach { source ->
                    MeloXIosListRow(
                        title = source.metadata.name ?: source.id,
                        subtitle = listOfNotNull(
                            source.metadata.version?.let { "v$it" },
                            source.metadata.author,
                            source.metadata.expirationTime?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.provider_expires, it) },
                        ).joinToString(" · "),
                        detail = stringResource(R.string.provider_delete),
                        leading = { Spacer(Modifier.width(25.dp)) },
                        onClick = {
                            LxUserSourceStore.remove(context, source.id)
                            lxSources = LxUserSourceStore.list(context)
                        },
                    )
                }
            }
        }

        Spacer(Modifier.size(24.dp))
        ServicesSectionLabel(stringResource(R.string.provider_cross_search))
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
            MeloXIosListRow(
                title = stringResource(R.string.provider_unified_title),
                subtitle = stringResource(R.string.provider_unified_subtitle),
                leading = { MeloXSymbolIcon(MeloXSymbol.Apps, Modifier.size(24.dp), MeloXSystemColors.Red) },
                trailing = {
                    MeloXGlassToggle(
                        checked = unifiedEnabled,
                        onCheckedChange = {
                            unifiedEnabled = it
                            MusicProviderSelectionStore.setUnifiedEnabled(context, it)
                            unifiedIds = MusicProviderSelectionStore.unifiedSourceIds(context)
                        },
                    )
                },
                showTopSeparator = false,
            )
            if (unifiedEnabled) {
                MusicProviderSelectionStore.visibleSources().forEach { source ->
                    val account = accountManager.state(source)
                    MeloXIosListRow(
                        title = source.displayName,
                        subtitle = if (account.loggedIn) stringResource(R.string.provider_unified_participates) else stringResource(R.string.provider_unified_skipped),
                        detail = if (SourceId.fromBuiltIn(source) in unifiedIds) stringResource(R.string.provider_enabled) else "",
                        leading = { Spacer(Modifier.width(25.dp)) },
                        onClick = {
                            MusicProviderSelectionStore.setUnifiedSourceEnabled(
                                context, source, SourceId.fromBuiltIn(source) !in unifiedIds,
                            )
                            unifiedIds = MusicProviderSelectionStore.unifiedSourceIds(context)
                        },
                    )
                }
                pluginSources.filter { it.canSearch }.forEach { source ->
                    val isEnabled = source.id in unifiedIds
                    MeloXIosListRow(
                        title = source.plugin.manifest.name,
                        subtitle = stringResource(R.string.provider_plugin_source),
                        detail = if (isEnabled) stringResource(R.string.provider_enabled) else "",
                        leading = { Spacer(Modifier.width(25.dp)) },
                        onClick = {
                            try {
                                MusicProviderSelectionStore.setUnifiedPluginEnabled(context, source.id, !isEnabled)
                                unifiedIds = MusicProviderSelectionStore.unifiedSourceIds(context)
                                pluginError = null
                            } catch (failure: Exception) {
                                pluginError = source.id to PluginErrors.describe(failure)
                            }
                        },
                    )
                    pluginError?.takeIf { it.first == source.id && pluginPanel?.id != source.id }?.let {
                        MeloXIosListRow(title = it.second)
                    }
                }
            }
        }
    }

    pendingAction?.let { (source, action) ->
        val isLogout = action == ServicesAccountAction.Logout
        MeloXAlertDialog(
            visible = true,
            onDismiss = { pendingAction = null },
            title = if (isLogout) stringResource(R.string.provider_logout_confirm, source.displayName) else stringResource(R.string.provider_switch_confirm, source.displayName),
        ) { close ->
            Text(
                if (isLogout) stringResource(R.string.provider_logout_short_body) else stringResource(R.string.provider_switch_short_body),
                modifier = Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
            )
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MeloXGlassButton(onClick = { close { pendingAction = null } }, modifier = Modifier.weight(1f), style = MeloXGlassButtonStyle.Plain) { Text(stringResource(R.string.action_cancel)) }
                MeloXGlassButton(
                    onClick = {
                        close {
                            if (isLogout) accountManager.logout(source) else accountManager.prepareAccountSwitch(source)
                            loginRevision++
                            pendingAction = null
                            if (!isLogout) {
                                when (source) {
                                    MusicSource.Netease -> onNeteaseLogin()
                                    MusicSource.QQMusic -> showQQLogin = true
                                    MusicSource.Qishui -> showQishuiLogin = true
                                    MusicSource.Kugou -> Unit
                                    MusicSource.KugouLite -> showKugouLiteLogin = true
                                    MusicSource.Kuwo -> showKuwoLogin = true
                                    MusicSource.AppleMusic -> showAppleMusicLogin = true
                                    MusicSource.Bilibili -> showBilibiliLogin = true
                                    MusicSource.Spotify -> showSpotifyLogin = true
                                    MusicSource.YouTubeMusic -> showYouTubeLogin = true
                                    MusicSource.Jellyfin -> {
                                        jellyfinError = null
                                        jellyfinPassword = ""
                                        showJellyfinDialog = true
                                    }
                                    MusicSource.Local -> Unit
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    style = if (isLogout) MeloXGlassButtonStyle.Destructive else MeloXGlassButtonStyle.BorderedProminent,
                ) { Text(if (isLogout) stringResource(R.string.provider_logout) else stringResource(R.string.provider_continue)) }
            }
        }
    }

    if (showThirdPartySourceConsent) {
        MeloXThirdPartyMusicSourceConsentDialog(
            onReject = { showThirdPartySourceConsent = false },
            onAccept = {
                ThirdPartyMusicSourceConsentStore.accept(context)
                thirdPartySourcesEnabled = true
                showThirdPartySourceConsent = false
            },
        )
    }
    if (showThirdPartySourceAgreement) {
        MeloXLegalDocumentDialog(
            document = MeloXLegalDocument.ThirdPartyMusicSources,
            onDismiss = { showThirdPartySourceAgreement = false },
        )
    }
    MeloXAlertDialog(visible = showLxImportDialog, onDismiss = { showLxImportDialog = false }, title = stringResource(R.string.provider_import_lx)) {
        Text(
            stringResource(R.string.provider_import_lx_hint),
            modifier = Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        MeloXGlassButton(
            // Android file providers often label .js as application/javascript,
            // octet-stream, or provide no MIME type at all.
            onClick = { lxFileLauncher.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            style = MeloXGlassButtonStyle.BorderedProminent,
        ) { Text(stringResource(R.string.provider_import_local)) }
        MeloXGlassTextField(
            value = lxImportUrl,
            onValueChange = { lxImportUrl = it },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            placeholder = "https://.../source.js",
            singleLine = true,
        )
        lxImportError?.let {
            Text(it, modifier = Modifier.padding(top = 7.dp), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MeloXGlassButton(
                onClick = { showLxImportDialog = false },
                modifier = Modifier.weight(1f),
                style = MeloXGlassButtonStyle.Plain,
            ) { Text(stringResource(R.string.action_cancel)) }
            MeloXGlassButton(
                onClick = {
                    val url = lxImportUrl.trim()
                    scope.launch {
                        runCatching {
                            require(url.startsWith("https://") || url.startsWith("http://")) { context.getString(R.string.provider_invalid_http) }
                            val script = withContext(Dispatchers.IO) {
                                val request = okhttp3.Request.Builder().url(url).build()
                                val client = com.lladlam.melox.core.network.MeloXHttpClient.thirdPartyAndMedia
                                    .newBuilder().callTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build()
                                client.newCall(request).execute().use { response ->
                                    if (!response.isSuccessful) error(context.getString(R.string.provider_download_failed, response.code))
                                    require(response.body.contentLength() <= LxUserSourceStore.MaxScriptBytes &&
                                        !response.body.source().request(LxUserSourceStore.MaxScriptBytes + 1)) {
                                        "音乐源脚本过大（最大 9 MB）"
                                    }
                                    response.body.string()
                                }
                            }
                            withContext(Dispatchers.IO) { LxUserSourceStore.import(context, script) }
                        }.onSuccess {
                            lxSources = LxUserSourceStore.list(context)
                            lxImportUrl = ""
                            showLxImportDialog = false
                        }.onFailure { lxImportError = it.message ?: context.getString(R.string.provider_import_failed) }
                    }
                },
                modifier = Modifier.weight(1f),
                style = MeloXGlassButtonStyle.BorderedProminent,
            ) { Text(stringResource(R.string.provider_import)) }
        }
    }
    MeloXAlertDialog(visible = showJellyfinDialog, dismissEnabled = !jellyfinBusy, onDismiss = { if (!jellyfinBusy) showJellyfinDialog = false }, title = stringResource(R.string.provider_connect_jellyfin)) {
        Text(stringResource(R.string.provider_jellyfin_hint), modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f), fontSize = 13.sp, lineHeight = 19.sp)
        MeloXGlassTextField(jellyfinServerUrl, { jellyfinServerUrl = it }, Modifier.fillMaxWidth().padding(top = 12.dp), placeholder = "https://music.example.com", singleLine = true)
        MeloXGlassTextField(jellyfinUsername, { jellyfinUsername = it }, Modifier.fillMaxWidth().padding(top = 10.dp), placeholder = stringResource(R.string.provider_username), singleLine = true)
        MeloXGlassTextField(jellyfinPassword, { jellyfinPassword = it }, Modifier.fillMaxWidth().padding(top = 10.dp), placeholder = stringResource(R.string.provider_password), singleLine = true)
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp).clickable { jellyfinTrustServer = !jellyfinTrustServer },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MeloXGlassToggle(checked = jellyfinTrustServer, onCheckedChange = { jellyfinTrustServer = it })
            Text(
                stringResource(R.string.provider_jellyfin_insecure),
                modifier = Modifier.padding(start = 10.dp).weight(1f),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        jellyfinError?.let { Text(it, Modifier.padding(top = 7.dp), color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MeloXGlassButton(onClick = { JellyfinSessionStore.clear(context); showJellyfinDialog = false }, modifier = Modifier.weight(1f), style = MeloXGlassButtonStyle.Plain) { Text(stringResource(R.string.provider_logout)) }
            MeloXGlassButton(
                onClick = {
                    // Only one connection attempt at a time, and the
                    // credentials are captured here: editing the fields
                    // while the request runs must not change (or let an
                    // older response overwrite) the stored session.
                    if (jellyfinBusy) return@MeloXGlassButton
                    jellyfinBusy = true
                    val requestUrl = jellyfinServerUrl.trim()
                    val requestUser = jellyfinUsername.trim()
                    val requestPassword = jellyfinPassword
                    val requestTrust = jellyfinTrustServer
                    scope.launch {
                        runCatching {
                            require(requestUrl.startsWith("http://") || requestUrl.startsWith("https://")) { context.getString(R.string.provider_invalid_server) }
                            require(requestUser.isNotBlank()) { context.getString(R.string.provider_username_required) }
                            withContext(Dispatchers.IO) {
                                JellyfinApiClient(
                                    com.lladlam.melox.core.network.MeloXHttpClient.shared,
                                    trustUserServer = requestTrust,
                                ).authenticate(requestUrl, requestUser, requestPassword)
                                    .also { JellyfinSessionStore.write(context, it) }
                            }
                        }.onSuccess { jellyfinPassword = ""; jellyfinBusy = false; loginRevision++; showJellyfinDialog = false }
                            .onFailure { jellyfinBusy = false; jellyfinError = it.message ?: context.getString(R.string.provider_jellyfin_failed) }
                    }
                },
                modifier = Modifier.weight(1f), style = MeloXGlassButtonStyle.BorderedProminent,
            ) { Text(if (jellyfinBusy) stringResource(R.string.provider_connecting) else stringResource(R.string.provider_connect)) }
        }
    }
}

private fun persistableTreeFlags(context: Context, uri: Uri): Int {
    val resolver = context.contentResolver
    val readWrite = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    val readOnly = Intent.FLAG_GRANT_READ_URI_PERMISSION
    return runCatching {
        resolver.takePersistableUriPermission(uri, readWrite)
        readWrite
    }.getOrElse {
        resolver.takePersistableUriPermission(uri, readOnly)
        readOnly
    }
}

@Composable
private fun ServicesSectionLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = .48f),
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun MusicServiceSourceRow(
    title: String,
    selected: Boolean,
    showTopSeparator: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
) {
    MeloXIosListRow(
        title = title,
        subtitle = subtitle,
        leading = {
            MeloXSymbolIcon(MeloXSymbol.MusicNote, Modifier.size(25.dp),
                if (selected) MeloXSystemColors.Red else MaterialTheme.colorScheme.onSurface.copy(alpha = .70f))
        },
        trailing = if (selected) {
            { MeloXSymbolIcon(MeloXSymbol.Check, Modifier.size(21.dp), MeloXSystemColors.Red) }
        } else null,
        onClick = onClick,
        showTopSeparator = showTopSeparator,
    )
}
