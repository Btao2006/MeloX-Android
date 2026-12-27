package com.lladlam.melox.ui.settings

import com.lladlam.melox.ui.glass.MeloXTaskProgress
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lladlam.melox.R
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.PlaylistMigration
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.MeloXGlassSelectionItem
import com.lladlam.melox.ui.glass.MeloXGlassSelectionMenu
import com.lladlam.melox.ui.glass.MeloXGlassToggle
import com.lladlam.melox.ui.glass.MeloXPreferenceGroup
import com.lladlam.melox.ui.glass.MeloXPreferenceRow
import com.lladlam.melox.ui.glass.MeloXPinnedListPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

@Composable
internal fun PlaylistMigrationScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val registry = remember(app) { MeloXMusicProviders.create(app) }
    val migration = remember(registry) { PlaylistMigration(app, registry) }
    val providerGeneration by registry.changes.collectAsState()
    val sources = remember(migration, providerGeneration) { migration.sources().sortedByDescending { it.signedIn } }
    var source by remember { mutableStateOf<SourceId?>(null) }
    val targets = remember(migration, source, providerGeneration) {
        migration.targets(source).sortedByDescending { it.signedIn }
    }
    var menuOpen by remember { mutableStateOf(false) }
    var playlists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var selectedPlaylists by remember { mutableStateOf<Set<MusicResourceId>>(emptySet()) }
    var selectedTargets by remember { mutableStateOf<Set<SourceId>>(emptySet()) }
    var loadFailed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var results by remember { mutableStateOf<List<PlaylistMigration.Result>>(emptyList()) }
    var task by remember { mutableStateOf<Job?>(null) }
    var total by remember { mutableStateOf(0) }
    var stopped by remember { mutableStateOf(false) }
    val running = task != null
    val availableTargets = targets.filter { it.signedIn && it.id in selectedTargets }

    LaunchedEffect(source, refresh) {
        val id = source ?: return@LaunchedEffect
        loading = true
        loadFailed = false
        playlists = emptyList()
        selectedPlaylists = emptySet()
        try {
            playlists = migration.playlists(id).distinctBy { it.id }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        } finally {
            loading = false
        }
    }

    BackHandler(enabled = running) {}
    MeloXPinnedListPage(
        title = stringResource(R.string.playlist_migration_title),
        onNavigateBack = { if (!running) onBack() },
        bottomPadding = MeloXBottomContentClearance,
        actions = if (!running) null else {
            {
                MeloXGlassButton(onClick = { task?.cancel(); stopped = true }, enabled = !stopped) {
                    Text(stringResource(R.string.playlist_migration_stop))
                }
            }
        },
    ) {
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.playlist_migration_explanation), style = MaterialTheme.typography.bodyMedium)
                MeloXGlassSelectionMenu(
                    expanded = menuOpen,
                    onExpandedChange = { menuOpen = it && !running },
                    items = sources.map { option ->
                        MeloXGlassSelectionItem(
                            title = if (option.signedIn) option.name else stringResource(R.string.playlist_migration_signed_out, option.name),
                            checked = option.id == source,
                            enabled = option.signedIn,
                            onClick = {
                                if (source != option.id) {
                                    source = option.id
                                    results = emptyList()
                                    stopped = false
                                    selectedTargets = emptySet()
                                    selectedPlaylists = emptySet()
                                    playlists = emptyList()
                                    loadFailed = false
                                    loading = true
                                }
                            },
                        )
                    },
                    anchorEnabled = !running && sources.isNotEmpty(),
                    legacyHideAnchor = false,
                ) { open ->
                    val signedIn = sources.any { it.signedIn }
                    MeloXPreferenceGroup {
                        MeloXPreferenceRow(
                            title = sources.firstOrNull { it.id == source }?.name
                                ?: stringResource(R.string.playlist_migration_source),
                            subtitle = if (signedIn) null else stringResource(R.string.playlist_migration_login_required),
                            onClick = if (signedIn && !running) open else null,
                            showTopSeparator = false,
                        )
                    }
                }
                if (source != null) {
                    Text(stringResource(R.string.playlist_migration_targets), style = MaterialTheme.typography.titleMedium)
                    MeloXPreferenceGroup {
                        targets.forEachIndexed { index, target ->
                            MeloXPreferenceRow(
                                title = target.name,
                                subtitle = if (target.signedIn) null else stringResource(R.string.playlist_migration_login_required),
                                subtitleMaxLines = 4,
                                trailing = {
                                    MeloXGlassToggle(target.id in selectedTargets, { selected ->
                                        selectedTargets = if (selected) selectedTargets + target.id else selectedTargets - target.id
                                    }, enabled = !running && target.signedIn)
                                },
                                showTopSeparator = index > 0,
                            )
                        }
                    }
                    Text(stringResource(R.string.playlist_migration_playlists), style = MaterialTheme.typography.titleMedium)
                    val listMessage = when {
                        loading -> R.string.playlist_migration_loading
                        loadFailed -> R.string.playlist_migration_load_failed
                        playlists.isEmpty() -> R.string.playlist_migration_empty
                        else -> null
                    }
                    listMessage?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
                    if (loadFailed) {
                        MeloXGlassButton(onClick = { refresh++ }) { Text(stringResource(R.string.playlist_migration_retry)) }
                    }
                    if (playlists.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            MeloXGlassButton(
                                onClick = { selectedPlaylists = playlists.map { it.id }.toSet() },
                                enabled = !running && selectedPlaylists.size != playlists.size,
                            ) { Text(stringResource(R.string.playlist_migration_select_all)) }
                            MeloXGlassButton(onClick = { selectedPlaylists = emptySet() }, enabled = !running && selectedPlaylists.isNotEmpty()) {
                                Text(stringResource(R.string.playlist_migration_clear))
                            }
                        }
                    }
                }
            }
        }
        items(playlists, key = { "playlist:${it.id.sourceId.value}:${it.id.value}" }) { playlist ->
            MeloXPreferenceRow(
                title = playlist.title,
                subtitle = playlist.trackCount?.let { stringResource(R.string.playlist_migration_track_count, it) },
                trailing = {
                    MeloXGlassToggle(playlist.id in selectedPlaylists, { selected ->
                        selectedPlaylists = if (selected) selectedPlaylists + playlist.id else selectedPlaylists - playlist.id
                    }, enabled = !running)
                },
            )
        }
        if (source != null) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (running) {
                    Text(stringResource(R.string.playlist_migration_progress, results.size, total))
                    MeloXTaskProgress(if (total > 0) results.size.toFloat() / total else null)
                } else {
                    if (stopped) Text(stringResource(R.string.playlist_migration_stopped))
                    MeloXGlassButton(
                        onClick = {
                            val origin = source ?: return@MeloXGlassButton
                            val selection = playlists.filter { it.id in selectedPlaylists }
                            results = emptyList()
                            stopped = false
                            total = selection.size * availableTargets.size
                            task = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                try {
                                    migration.migrate(origin, selection, availableTargets) { result ->
                                        withContext(Dispatchers.Main.immediate) { results = results + result }
                                    }
                                } finally {
                                    task = null
                                    selectedPlaylists = emptySet()
                                }
                            }
                        },
                        enabled = selectedPlaylists.isNotEmpty() && availableTargets.isNotEmpty(),
                        style = MeloXGlassButtonStyle.BorderedProminent,
                    ) { Text(stringResource(R.string.playlist_migration_start)) }
                }
            }
        }
        items(results) { result ->
            MeloXPreferenceRow(
                title = stringResource(R.string.playlist_migration_result_title, result.playlist, result.target),
                subtitle = stringResource(
                    if (result.failed) R.string.playlist_migration_result_failed else R.string.playlist_migration_result,
                    result.copied, result.unmatched,
                ),
                subtitleMaxLines = 3,
            )
        }
    }
}
