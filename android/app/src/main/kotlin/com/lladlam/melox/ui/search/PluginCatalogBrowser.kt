package com.lladlam.melox.ui.search

import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.plugin.PluginUiEntries
import androidx.compose.runtime.saveable.rememberSaveable
import com.lladlam.melox.ui.state.rememberRetainedPageState

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.core.plugin.PluginErrors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import com.lladlam.melox.R
import com.lladlam.melox.ui.glass.MeloXAlertButton
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.library.MeloXProviderPlaylistSyncSheet

/** Source-neutral collection navigation inside the existing Search screen. */
@Composable
internal fun PluginCatalogBrowser(
    registry: MusicProviderRegistry,
    sourceValue: String,
    query: String,
    generation: Long,
    surface: PluginCatalogSurface = PluginCatalogSurface.Search,
    fixedSection: String? = null,
    header: (@Composable () -> Unit)? = null,
    onOpenServices: (() -> Unit)? = null,
    trackContent: @Composable (List<MusicTrack>, Boolean) -> Unit,
) {
    val provider = SourceId.parse(sourceValue)?.let { registry[it] }
    key(sourceValue, generation, surface, fixedSection) {
        PluginCatalogContent(registry, sourceValue, query.trim(), generation, surface, fixedSection, provider, header, onOpenServices, trackContent)
    }
}

@Composable
private fun PluginCatalogContent(
    registry: MusicProviderRegistry,
    sourceValue: String,
    query: String,
    generation: Long,
    surface: PluginCatalogSurface,
    fixedSection: String?,
    provider: MusicProvider?,
    header: (@Composable () -> Unit)?,
    onOpenServices: (() -> Unit)?,
    trackContent: @Composable (List<MusicTrack>, Boolean) -> Unit,
) {
    var section by rememberSaveable(sourceValue, generation, surface, query) { mutableStateOf("") }
    var collection by rememberRetainedPageState(sourceValue, generation, surface, section, query) { mutableStateOf<Any?>(null) }
    // Page is session-local. Restoring a counter without a live cursor can emit the wrong window.
    var page by remember(section, query, collection) { mutableIntStateOf(1) }
    var revision by rememberSaveable(sourceValue, generation, surface) { mutableIntStateOf(0) }
    val resultKey = listOf(sourceValue, generation, surface, query, section, collection, page, revision)
    var rows by remember(resultKey) { mutableStateOf<List<Any>>(emptyList()) }
    var tracks by remember(resultKey) { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var hasMore by remember(resultKey) { mutableStateOf(false) }
    var loading by remember(resultKey) { mutableStateOf(false) }
    var error by remember(resultKey) { mutableStateOf<String?>(null) }
    var needsAccount by remember(resultKey) { mutableStateOf(false) }
    var accountName by remember(resultKey) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var editablePlaylist by remember(resultKey) { mutableStateOf<MusicPlaylistSummary?>(null) }
    var members by remember(resultKey) { mutableStateOf<List<Pair<String, MusicTrack>>>(emptyList()) }
    var reorderOpen by remember(collection, page) { mutableStateOf(false) }
    var reorderError by remember(collection, page) { mutableStateOf<String?>(null) }
    var removeOpen by remember(collection, page) { mutableStateOf(false) }
    var removeError by remember(collection, page) { mutableStateOf<String?>(null) }
    var removeNeedsRefresh by remember(collection, page, revision) { mutableStateOf(false) }
    var deleteOpen by remember(collection, page) { mutableStateOf(false) }
    var deleteError by remember(collection, page) { mutableStateOf<String?>(null) }
    var renameOpen by remember(collection, page) { mutableStateOf(false) }
    var mutationBusy by remember { mutableStateOf(false) }
    var renameError by remember(collection, page) { mutableStateOf<String?>(null) }
    val search = (provider as? SearchCapability)?.takeIf { provider.supports(MusicCapability.Search) }
    val catalogSearch = provider as? CatalogSearchCapability
    val playlists = (provider as? PlaylistCatalogCapability)?.takeIf { provider.supports(MusicCapability.Playlists) }
    val albums = (provider as? AlbumCapability)?.takeIf { provider.supports(MusicCapability.Albums) }
    val artists = (provider as? ArtistCapability)?.takeIf { provider.supports(MusicCapability.Artists) }
    val rankings = (provider as? RankingCatalogCapability)?.takeIf { provider.supports(MusicCapability.Rankings) }
    val home = (provider as? HomeFeedCapability)?.takeIf { provider.supports(MusicCapability.HomeRecommendations) }
    val library = (provider as? UserLibraryCapability)?.takeIf { provider.supports(MusicCapability.Library) }
    val collections = (provider as? LibraryCollectionCapability)?.takeIf { provider.supports(MusicCapability.Library) }
    var createOpen by remember(section, collection) { mutableStateOf(false) }
    var createName by remember(section, collection) { mutableStateOf("") }
    var createError by remember(section, collection) { mutableStateOf<String?>(null) }
    val create = (provider as? PlaylistCreateCapability)?.takeIf { provider.supports(MusicCapability.PlaylistCreate) }
    val rename = (provider as? PlaylistRenameCapability)?.takeIf { provider.supports(MusicCapability.PlaylistRename) }
    val delete = (provider as? PlaylistDeleteCapability)?.takeIf { provider.supports(MusicCapability.PlaylistDelete) }
    val remove = (provider as? PlaylistRemoveMemberCapability)?.takeIf { provider.supports(MusicCapability.PlaylistRemoveMember) }
    val reorder = (provider as? PlaylistReorderCapability)?.takeIf { provider.supports(MusicCapability.PlaylistReorder) }
    val localMedia = provider?.supports(MusicCapability.IndexedLocalLibrary) == true
    val labels = buildMap {
        if (search != null) put("songs", "歌曲")
        if (playlists != null && (surface != PluginCatalogSurface.Search || catalogSearch != null)) put("playlists", "歌单")
        if (albums != null && catalogSearch != null) put("albums", "专辑")
        if (artists != null && catalogSearch != null) put("artists", "歌手")
        if (rankings != null) put("rankings", "榜单")
        if (home != null) put("home", "推荐")
        if (provider?.supports(MusicCapability.DailyRecommendations) == true) put("daily", "每日推荐")
        if (library != null) put("library", "我的歌单")
        if (localMedia && search != null) put("localTracks", "本地歌曲")
        if (localMedia && playlists != null) put("localPlaylists", "本地歌单")
        if (collections?.offersSavedAlbums == true) put("savedAlbums", "收藏专辑")
        if (collections?.offersFollowedArtists == true) put("followedArtists", "关注歌手")
    }
    val sections = surface.sections(labels.keys).filter { fixedSection == null || it == fixedSection }
    LaunchedEffect(sections) {
        if (section !in sections) section = sections.firstOrNull().orEmpty()
    }
    val searchIdle = surface == PluginCatalogSurface.Search && query.isBlank()
    LaunchedEffect(resultKey) {
        if (provider == null || searchIdle || section !in sections) return@LaunchedEffect
        loading = true
        try {
            delay(250)
            val size = 30
            fun <T> apply(result: MusicPage<T>) {
                hasMore = result.hasMore
                val values = result.items
                if (values.all { it is MusicTrack }) tracks = values.filterIsInstance<MusicTrack>()
                else rows = values.filterNotNull()
            }
            when (val selected = collection) {
                is MusicPlaylistSummary -> requireNotNull(provider as? PlaylistCapability).playlistDetail(selected, page, size).let {
                    members = it.memberIds?.zip(it.tracks).orEmpty()
                    editablePlaylist = it.summary.takeIf { summary -> summary.isEditable == true }
                    tracks = it.tracks; hasMore = it.hasMore ?: (it.total?.let { total -> page.toLong() * size < total } ?: (tracks.size == size))
                }
                is MusicAlbumSummary -> requireNotNull(provider as? AlbumCapability).albumDetail(selected, page, size).let {
                    tracks = it.tracks; hasMore = it.hasMore ?: (it.totalTracks?.let { total -> page.toLong() * size < total } ?: (tracks.size == size))
                }
                is MusicArtistSummary -> requireNotNull(provider as? ArtistCapability).artistDetail(selected, page, size).let {
                    tracks = it.tracks; hasMore = it.hasMore ?: (it.totalTracks?.let { total -> page.toLong() * size < total } ?: (tracks.size == size))
                }
                is MusicRankingSummary -> apply(requireNotNull(provider as? RankingCapability).rankingTracks(selected, page, size))
                else -> when (section) {
                    "songs" -> if (query.isNotBlank()) apply(requireNotNull(search).searchSongs(query.trim(), page, size))
                    "localTracks" -> apply(requireNotNull(indexedLocalTracks(registry, provider.sourceId, page, size)))
                    "localPlaylists" -> apply(requireNotNull(playlists).playlists(page, size))
                    "playlists" -> apply(if (surface != PluginCatalogSurface.Search) requireNotNull(playlists).playlists(page, size) else requireNotNull(catalogSearch).searchPlaylists(query.trim(), page, size))
                    "albums" -> apply(requireNotNull(catalogSearch).searchAlbums(query.trim(), page, size))
                    "artists" -> apply(requireNotNull(catalogSearch).searchArtists(query.trim(), page, size))
                    "rankings" -> apply(requireNotNull(rankings).rankings(page, size))
                    "home" -> requireNotNull(home).homeFeed(30, 30, 30).let { rows = it.recommendedPlaylists + it.rankings; tracks = it.newSongs }
                    "library" -> { accountName = requireNotNull(library).accountSummary()?.displayName; apply(requireNotNull(library).userPlaylists(page, size)) }
                    "daily" -> tracks = (provider as RecommendationCapability).recommendations(RecommendationMode.Daily, "", "", 50)
                    "savedAlbums" -> apply(requireNotNull(collections).savedAlbums(page, size))
                    "followedArtists" -> apply(requireNotNull(collections).followedArtists(page, size))
                }
            }
            if (registry.generation != generation || registry[provider.sourceId] !== provider) {
                rows = emptyList(); tracks = emptyList(); error = "音源状态已变化"
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            accountName = null
            error = PluginErrors.describe(failure)
            needsAccount = PluginErrors.code(failure) == "LOGIN_REQUIRED"
        }
        finally { loading = false }
    }
    Column(Modifier.fillMaxSize()) {
        header?.invoke()
        if (provider == null || sections.isEmpty() || searchIdle) {
            Text(stringResource(when {
                provider == null -> R.string.provider_plugin_source_unavailable
                sections.isEmpty() -> R.string.provider_plugin_tab_unsupported
                else -> R.string.provider_plugin_search_prompt
            }), Modifier.padding(20.dp))
            if (provider == null && onOpenServices != null) {
                TextButton(onClick = onOpenServices) { Text(stringResource(R.string.tab_services)) }
            }
            return@Column
        }
        if (sections.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
            items(sections, key = { it }) { key ->
                val label = labels.getValue(key)
                TextButton(enabled = !mutationBusy, onClick = { section = key }) { Text(if (section == key) "✓ $label" else label) }
            }
        }
        when (val selected = collection) {
            is MusicPlaylistSummary -> PluginUiEntries(PluginUiSlot.Playlist, resource = selected.id, compact = true)
            is MusicAlbumSummary -> PluginUiEntries(PluginUiSlot.Album, resource = selected.id, compact = true)
            is MusicArtistSummary -> PluginUiEntries(PluginUiSlot.Artist, resource = selected.id, compact = true)
        }
        androidx.activity.compose.BackHandler(enabled = collection != null && !mutationBusy) { collection = null }
        if (collection != null) TextButton(enabled = !mutationBusy, onClick = { collection = null }) { Text("返回列表") }
        if (section in setOf("library", "localPlaylists") && collection == null && provider != null && create != null) {
            TextButton(enabled = !mutationBusy, onClick = {
                createName = ""
                createError = null
                createOpen = true
            }) { Text(stringResource(R.string.player_create_playlist)) }
            MeloXAlertDialog(
                visible = createOpen,
                dismissEnabled = !mutationBusy,
                onDismiss = { if (!mutationBusy) createOpen = false },
                title = stringResource(R.string.player_new_playlist),
                buttons = listOf(
                    MeloXAlertButton(
                        label = stringResource(R.string.action_cancel),
                        onClick = { createOpen = false },
                        cancel = true,
                        enabled = !mutationBusy,
                    ),
                    MeloXAlertButton(
                        label = stringResource(R.string.player_create_playlist),
                        onClick = {
                            if (!mutationBusy && registry[provider.sourceId] === provider) {
                                val name = createName.trim()
                                mutationBusy = true
                                createError = null
                                scope.launch {
                                    try {
                                        create.createPlaylist(name)
                                        createOpen = false
                                        page = 1
                                        revision++
                                    } catch (cancelled: CancellationException) { throw cancelled }
                                    catch (failure: Exception) { createError = PluginErrors.describe(failure) }
                                    finally { mutationBusy = false }
                                }
                            }
                        },
                        enabled = !mutationBusy && createName.isNotBlank(),
                    ),
                ),
            ) {
                Column {
                    OutlinedTextField(
                        value = createName,
                        onValueChange = { createName = it },
                        enabled = !mutationBusy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.player_playlist_name)) },
                    )
                    createError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        val playlist = editablePlaylist
        if (playlist != null && provider != null && !loading && error == null) {
            if (rename != null) TextButton(onClick = { renameError = null; renameOpen = true }) {
                Text(stringResource(R.string.player_rename_playlist))
            }
            if (delete != null) {
                TextButton(enabled = !mutationBusy, onClick = { deleteError = null; deleteOpen = true }) {
                    Text(stringResource(R.string.player_delete_playlist))
                }
                MeloXAlertDialog(
                    visible = deleteOpen,
                    dismissEnabled = !mutationBusy,
                    onDismiss = { if (!mutationBusy) deleteOpen = false },
                    title = stringResource(R.string.player_delete_playlist),
                    buttons = listOf(
                        MeloXAlertButton(
                            label = stringResource(R.string.action_cancel),
                            onClick = { deleteOpen = false },
                            cancel = true,
                            enabled = !mutationBusy,
                        ),
                        MeloXAlertButton(
                            label = stringResource(R.string.player_delete_playlist),
                            onClick = {
                                if (!mutationBusy && registry[provider.sourceId] === provider) {
                                    mutationBusy = true
                                    deleteError = null
                                    scope.launch {
                                        try {
                                            delete.deletePlaylist(playlist)
                                            if ((collection as? MusicPlaylistSummary)?.id == playlist.id) collection = null
                                            revision++
                                        } catch (cancelled: CancellationException) { throw cancelled }
                                        catch (failure: Exception) { deleteError = PluginErrors.describe(failure) }
                                        finally { mutationBusy = false }
                                    }
                                }
                            },
                            enabled = !mutationBusy,
                        ),
                    ),
                ) {
                    Text(deleteError ?: playlist.title)
                }
            }
            if (remove != null && members.isNotEmpty()) {
                TextButton(enabled = !mutationBusy, onClick = { if (!removeNeedsRefresh) removeError = null; removeOpen = true }) {
                    Text(stringResource(R.string.player_remove_from_playlist))
                }
                MeloXAlertDialog(
                    visible = removeOpen,
                    dismissEnabled = !mutationBusy,
                    onDismiss = { if (!mutationBusy) removeOpen = false },
                    title = stringResource(R.string.player_remove_from_playlist),
                    buttons = listOf(
                        MeloXAlertButton(
                            label = stringResource(R.string.action_cancel),
                            onClick = { removeOpen = false },
                            cancel = true,
                            enabled = !mutationBusy,
                        ),
                    ),
                ) {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        removeError?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                        if (removeNeedsRefresh) item {
                            TextButton(onClick = { removeOpen = false; revision++ }) { Text(stringResource(R.string.action_refresh)) }
                        }
                        items(members, key = { it.first }) { (memberId, track) ->
                            TextButton(enabled = !mutationBusy && !removeNeedsRefresh, onClick = {
                                if (!mutationBusy && !removeNeedsRefresh && registry[provider.sourceId] === provider) {
                                    mutationBusy = true
                                    removeError = null
                                    scope.launch {
                                        try {
                                            remove.removePlaylistMember(playlist, memberId)
                                            removeOpen = false
                                            if (members.size == 1 && page > 1 && !hasMore) page--
                                            revision++
                                        } catch (cancelled: CancellationException) { throw cancelled }
                                        catch (failure: Exception) {
                                            removeError = PluginErrors.describe(failure)
                                            removeNeedsRefresh = PluginErrors.code(failure) in setOf("WRITE_OUTCOME_UNKNOWN", "CONFLICT")
                                        }
                                        finally { mutationBusy = false }
                                    }
                                }
                            }) { Text(track.title) }
                        }
                    }
                }
            }
            if (reorder != null && members.size > 1) {
                TextButton(enabled = !mutationBusy, onClick = { reorderError = null; reorderOpen = true }) {
                    Text(stringResource(R.string.plugin_playlist_reorder))
                }
                MeloXAlertDialog(
                    visible = reorderOpen,
                    dismissEnabled = !mutationBusy,
                    onDismiss = { if (!mutationBusy) reorderOpen = false },
                    title = stringResource(R.string.plugin_playlist_reorder),
                    buttons = listOf(
                        MeloXAlertButton(
                            label = stringResource(R.string.action_cancel),
                            onClick = { reorderOpen = false },
                            cancel = true,
                            enabled = !mutationBusy,
                        ),
                    ),
                ) {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        reorderError?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                        itemsIndexed(members, key = { _, member -> member.first }) { index, (memberId, track) ->
                            fun move(offset: Int) {
                                val anchorId = members.getOrNull(index + offset)?.first ?: return
                                if (mutationBusy || registry[provider.sourceId] !== provider) return
                                mutationBusy = true
                                reorderError = null
                                scope.launch {
                                    try {
                                        reorder.movePlaylistMember(playlist, memberId, anchorId, before = offset < 0)
                                        reorderOpen = false
                                        revision++
                                    } catch (cancelled: CancellationException) { throw cancelled }
                                    catch (failure: Exception) { reorderError = PluginErrors.describe(failure) }
                                    finally { mutationBusy = false }
                                }
                            }
                            Column {
                                Text(track.title)
                                Row {
                                    TextButton(enabled = !mutationBusy && index > 0, onClick = { move(-1) }) {
                                        Text(stringResource(R.string.player_move_up))
                                    }
                                    TextButton(enabled = !mutationBusy && index < members.lastIndex, onClick = { move(1) }) {
                                        Text(stringResource(R.string.player_move_down))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (renameOpen && rename != null) MeloXProviderPlaylistSyncSheet(
                title = playlist.title, trackName = null, canRename = true, canDelete = false,
                canRemove = false, canMoveUp = false, canMoveDown = false,
                busy = mutationBusy, error = renameError,
                onRename = { name ->
                    if (!mutationBusy && registry[provider.sourceId] === provider) {
                        mutationBusy = true
                        renameError = null
                        scope.launch {
                            try {
                                rename.renamePlaylist(playlist, name)
                                renameOpen = false
                                revision++
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (failure: Exception) { renameError = PluginErrors.describe(failure) }
                            finally { mutationBusy = false }
                        }
                    }
                },
                onDelete = {}, onRemove = {}, onMoveUp = {}, onMoveDown = {},
                onDismiss = { if (!mutationBusy) renameOpen = false },
            )
        }
        accountName?.let { Text(it, Modifier.padding(horizontal = 20.dp)) }
        if (surface == PluginCatalogSurface.Library && section in sections) {
            TextButton(enabled = !mutationBusy && !loading, onClick = { page = 1; revision++ }) {
                Text(stringResource(R.string.action_refresh))
            }
        }
        if (page > 1 || hasMore) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = page > 1 && !loading && !mutationBusy, onClick = { page-- }) { Text("上一页") }
            Text("第 $page 页", Modifier.padding(12.dp))
            TextButton(enabled = hasMore && !loading && !mutationBusy, onClick = { page++ }) { Text("下一页") }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error) }
        if (needsAccount && onOpenServices != null) {
            TextButton(onClick = onOpenServices) { Text(stringResource(R.string.tab_services)) }
        }
        if (rows.isNotEmpty()) LazyColumn(Modifier.weight(if (tracks.isEmpty()) 1f else .45f)) {
            items(rows) { value ->
                val title = when (value) {
                        is MusicPlaylistSummary -> "歌单 · ${value.title}"
                        is MusicAlbumSummary -> "专辑 · ${value.title}"
                        is MusicArtistSummary -> "歌手 · ${value.name}"
                        is MusicRankingSummary -> "榜单 · ${value.title}"
                        else -> ""
                }
                val artwork = when (value) {
                    is MusicPlaylistSummary -> value.artworkUrl
                    is MusicAlbumSummary -> value.artworkUrl
                    is MusicArtistSummary -> value.artworkUrl
                    is MusicRankingSummary -> value.artworkUrl
                    else -> null
                }
                com.lladlam.melox.ui.glass.MeloXIosListRow(title = title, onClick = if (mutationBusy) null else ({ collection = value }), leading = {
                    if (artwork != null) coil3.compose.AsyncImage(model = artwork, contentDescription = null, modifier = Modifier.size(44.dp))
                })
            }
        }
        if (!loading && error == null && rows.isEmpty() && tracks.isEmpty()) Text("暂无内容", Modifier.padding(20.dp))
        if (tracks.isNotEmpty()) Box(Modifier.weight(1f)) { trackContent(tracks, collection is MusicPlaylistSummary) }
    }
}
