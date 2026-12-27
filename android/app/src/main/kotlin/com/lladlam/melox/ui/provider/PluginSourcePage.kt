package com.lladlam.melox.ui.provider

import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.plugin.PluginUiEntries
import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
import com.lladlam.melox.core.music.provider.MusicProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lladlam.melox.R
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MeloXUnifiedFavorites
import com.lladlam.melox.core.music.provider.PluginCatalogSurface
import com.lladlam.melox.playback.ProviderPlaybackCommands
import com.lladlam.melox.ui.search.PluginCatalogBrowser
import com.lladlam.melox.ui.search.ProviderSearchSongResults
import com.lladlam.melox.ui.glass.MeloXIosTopBar
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import com.lladlam.melox.ui.library.MeloXOfflineDownloadsScreen
import com.lladlam.melox.ui.library.MeloXUnifiedPlaylistDetailScreen
import com.lladlam.melox.ui.library.meloxUnifiedFavoritesEntry
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Native tab shell, shared registry, collection navigation and the existing song rows/actions. */
@Composable
internal fun PluginSourcePage(source: SourceId, surface: PluginCatalogSurface, onOpenSettings: () -> Unit = {}, onOpenTool: (String) -> Unit = {}) {
    val context = LocalContext.current
    val registry = remember(context) { MeloXMusicProviders.pluginsOnly }
    val generation by registry.changes.collectAsState()
    val provider = registry[source]
    if (provider == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
            Text(stringResource(R.string.provider_plugin_source_unavailable))
            androidx.compose.material3.TextButton(onClick = { MeloXProviderServicesActivity.launch(context) }) {
                Text(stringResource(R.string.tab_services))
            }
        }
        return
    }
    key(source.value, generation, surface) {
        when (surface) {
            PluginCatalogSurface.Home -> com.lladlam.melox.ui.discovery.ProviderHomeDataScreen(source, onOpenTool, onOpenSettings)
            PluginCatalogSurface.Explore -> com.lladlam.melox.ui.discovery.ProviderExploreDataScreen(source)
            PluginCatalogSurface.Library -> PluginLibrary(source, provider, generation, onOpenSettings)
            PluginCatalogSurface.Search -> Unit
        }
    }
}

@Composable
private fun PluginLibrary(source: SourceId, provider: MusicProvider, generation: Long, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val registry = MeloXMusicProviders.pluginsOnly
    val surface = PluginCatalogSurface.Library
    var error by remember(source, generation) { mutableStateOf<String?>(null) }
    var localPage by rememberSaveable(source.value, surface.name) { mutableStateOf<PluginLibraryUtility?>(null) }
    val inLibrary = surface == PluginCatalogSurface.Library
    val favoritesRevision = if (inLibrary) MeloXUnifiedFavorites.revision else 0
    val favoritesEnabled = remember(context, inLibrary, favoritesRevision) {
        inLibrary && MeloXUnifiedFavorites.enabled(context)
    }
    val showDownloads = inLibrary && MeloXSettingsRuntime.downloadsEnabled && MeloXSettingsRuntime.downloadsLibraryPlacement
    val favorites by produceState<com.lladlam.melox.core.library.NeteasePlaylistSummary?>(null, context, favoritesEnabled, favoritesRevision) {
        value = if (favoritesEnabled) withContext(Dispatchers.IO) { meloxUnifiedFavoritesEntry(context) } else null
    }
    when (localPage) {
        PluginLibraryUtility.Downloads -> if (showDownloads) {
            BackHandler { localPage = null }
            MeloXOfflineDownloadsScreen(onBack = { localPage = null })
            return
        }
        PluginLibraryUtility.Favorites -> if (favoritesEnabled) {
            val playlist = favorites
            if (playlist != null) {
                MeloXUnifiedPlaylistDetailScreen(playlist, onBack = { localPage = null })
            } else {
                BackHandler { localPage = null }
                Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
            }
            return
        }
        null -> Unit
    }
    LaunchedEffect(favoritesEnabled, showDownloads, localPage) {
        if (localPage == PluginLibraryUtility.Favorites && !favoritesEnabled ||
            localPage == PluginLibraryUtility.Downloads && !showDownloads) localPage = null
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        MeloXIosTopBar(title = registry[source]?.displayName ?: source.value)
        val uiSlot = when (surface) {
            PluginCatalogSurface.Explore -> PluginUiSlot.Explore
            PluginCatalogSurface.Library -> PluginUiSlot.Library
            else -> PluginUiSlot.Home
        }
        if (favoritesEnabled || showDownloads) {
            MeloXIosGroupedList(modifier = Modifier.padding(horizontal = 16.dp), surfaceColor = MaterialTheme.colorScheme.surface) {
                if (favoritesEnabled) MeloXIosListRow(
                    title = stringResource(R.string.settings_unified_favorites),
                    onClick = { localPage = PluginLibraryUtility.Favorites },
                    showTopSeparator = false,
                )
                if (showDownloads) MeloXIosListRow(
                    title = stringResource(R.string.library_page_downloads),
                    onClick = { localPage = PluginLibraryUtility.Downloads },
                    showTopSeparator = favoritesEnabled,
                )
            }
        }
        PluginUiEntries(uiSlot, owner = source, groupedRows = true)
        error?.let { Text(it, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error) }
        Box(Modifier.weight(1f)) {
            PluginCatalogBrowser(registry, source.value, "", generation, surface = surface,
                onOpenServices = { MeloXProviderServicesActivity.launch(context) }) { tracks, isPlaylist ->
                ProviderSearchSongResults(values = tracks, failures = emptyList(), showSource = true, locatePlaying = isPlaylist, onPlay = { index ->
                    ProviderPlaybackCommands.playQueueAt(context, tracks, index, onFailure = { error = "播放失败" })
                })
            }
        }
    }
}

private enum class PluginLibraryUtility { Downloads, Favorites }
