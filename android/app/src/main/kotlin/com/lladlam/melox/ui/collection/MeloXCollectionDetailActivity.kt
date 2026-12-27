package com.lladlam.melox.ui.collection
import com.lladlam.melox.core.network.originalArtwork
import com.lladlam.melox.ui.state.rememberRetainedPageState
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.lladlam.melox.core.network.thumbnailArtwork
import com.lladlam.melox.R
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.audio.MusicQualityPreferences
import com.lladlam.melox.core.download.MeloXActiveDownload
import com.lladlam.melox.core.download.MeloXDownloadStore
import com.lladlam.melox.core.download.MeloXDownloadPlaylistRef
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.network.*
import com.lladlam.melox.playback.PlaybackCommands
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.prepareMeloXPageWindow
import com.lladlam.melox.ui.startMeloXPage
import com.lladlam.melox.ui.glass.MeloXActionIcon
import com.lladlam.melox.ui.glass.meloXLiquidButton
import com.lladlam.melox.ui.library.MeloXBatchDownloadSheet
import com.lladlam.melox.ui.library.MeloXUnifiedAlbumDetailScreen
import com.lladlam.melox.ui.library.MeloXUnifiedPlaylistDetailScreen
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.ui.podcast.MeloXPodcastScreen
import com.lladlam.melox.ui.sharing.MeloXNeteaseResourceShareActivity
import com.lladlam.melox.ui.MeloXPageHost
import com.lladlam.melox.ui.theme.MeloXTheme
import kotlinx.coroutines.launch

class MeloXCollectionDetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        val isProgram = intent.getBooleanExtra(EXTRA_PROGRAM, false)
        val kind = runCatching { MeloXSearchKind.valueOf(intent.getStringExtra(EXTRA_KIND).orEmpty()) }.getOrNull()
        if (id <= 0L || (!isProgram && kind !in setOf(MeloXSearchKind.Albums, MeloXSearchKind.Artists, MeloXSearchKind.Podcasts, MeloXSearchKind.Playlists))) {
            finish()
            return
        }
        prepareMeloXPageWindow()
        val onExit: () -> Unit = ::finish
        setContent {
            MeloXPageHost {
              MeloXTheme {
                MeloXCollectionDetailPage(intent, onExit)
              }
            }
        }
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_PROGRAM = "program"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_COVER = "cover"
        private const val EXTRA_COUNT = "count"
        private const val EXTRA_CREATOR = "creator"
        fun launch(context: Context, item: MeloXSearchMediaItem) = launch(context, item.id, item.kind, item)
        fun launchAlbum(context: Context, a: MeloXAlbumSummary) = launch(context, a.id, MeloXSearchKind.Albums)
        fun launchAlbum(context: Context, id: Long) = launch(context, id, MeloXSearchKind.Albums)
        fun launchArtist(context: Context, id: Long) = launch(context, id, MeloXSearchKind.Artists)
        fun launchPodcast(context: Context, id: Long) = launch(context, id, MeloXSearchKind.Podcasts)
        fun launchPodcastProgram(context: Context, id: Long) {
            val intent = Intent(context, MeloXCollectionDetailActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_PROGRAM, true).apply { if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startMeloXPage(intent)
        }
        private fun launch(context: Context, id: Long, kind: MeloXSearchKind, item: MeloXSearchMediaItem? = null) {
            val intent = Intent(context, MeloXCollectionDetailActivity::class.java)
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_KIND, kind.name)
                .apply {
                    if (item != null && kind == MeloXSearchKind.Artists) {
                        putExtra(EXTRA_NAME, item.title)
                        putExtra(EXTRA_COVER, item.artworkUrl)
                    }
                }
                .apply { if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startMeloXPage(intent)
        }
    }
}

@Composable
internal fun MeloXCollectionDetailPage(intent: Intent, onBack: () -> Unit) {
    val id = intent.getLongExtra("id", -1L)
    if (id <= 0L) return
    val kind = runCatching { MeloXSearchKind.valueOf(intent.getStringExtra("kind").orEmpty()) }.getOrNull()
    when {
        intent.getBooleanExtra("program", false) -> PodcastProgramScreen(id, onBack)
        kind == MeloXSearchKind.Albums -> MeloXUnifiedAlbumDetailScreen(id, onBack)
        kind == MeloXSearchKind.Artists -> MeloXArtistDetailScreen(id, onBack,
            intent.getStringExtra("name"), intent.getStringExtra("cover"))
        kind == MeloXSearchKind.Playlists -> MeloXUnifiedPlaylistDetailScreen(
            playlist = NeteasePlaylistSummary(
                id = id,
                name = intent.getStringExtra("name").orEmpty().ifBlank { "歌单" },
                coverUrl = intent.getStringExtra("cover"),
                trackCount = intent.getIntExtra("count", 0),
                creatorName = intent.getStringExtra("creator").orEmpty(),
            ),
            onBack = onBack,
        )
        kind == MeloXSearchKind.Podcasts -> MeloXPodcastScreen(initialPodcastId = id, onExit = onBack, bottomPadding = 32.dp)
    }
}
@Composable private fun Header(title: String, onBack: () -> Unit) = Row(Modifier.fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(com.lladlam.melox.ui.glass.MeloXTopBarButtonSize).offset(y = -com.lladlam.melox.ui.glass.MeloXTopBarButtonLift).meloXLiquidButton(shape = CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) { MeloXActionIcon("‹", Modifier.size(20.dp), MaterialTheme.colorScheme.onSurface) }; Spacer(Modifier.width(12.dp)); Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
@Composable
private fun AlbumScreen(id: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val client = remember(app) { NeteaseCollectionDetailsClient(cookieProvider = { NeteaseSessionStore.readCookie(app) }) }
    val downloads = remember(app) { MeloXDownloadStore.get(app) }
    val scope = rememberCoroutineScope()
    var detail by remember(id) { mutableStateOf<MeloXAlbumDetail?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var query by remember(id) { mutableStateOf("") }
    var subscribed by remember(id) { mutableStateOf<Boolean?>(null) }
    var showBatchDownload by remember(id) { mutableStateOf(false) }

    LaunchedEffect(id) {
        runCatching { client.albumDetail(id) }
            .onSuccess { detail = it; subscribed = it.subscribed }
            .onFailure { error = it.message ?: context.getString(R.string.artist_album_failed) }
        loading = false
    }
    val songs = detail?.songs.orEmpty()
    val filtered = remember(songs, query) {
        val normalized = query.trim().lowercase()
        if (normalized.isBlank()) songs else songs.filter {
            it.name.lowercase().contains(normalized) || it.artists.lowercase().contains(normalized)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, MeloXBottomContentClearance),
    ) {
        item { Header(detail?.album?.name ?: stringResource(R.string.artist_album), onBack) }
        detail?.let { value ->
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AsyncImage(originalArtwork(value.album.artworkUrl), value.album.name, contentScale = ContentScale.Crop, modifier = Modifier.size(210.dp).clip(RoundedCornerShape(16.dp)))
                    Text(value.album.name, Modifier.padding(top = 15.dp), fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Text(value.album.artistText, Modifier.padding(top = 5.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                    value.album.releaseDate?.let {
                        Text("发行日期：$it", Modifier.padding(top = 3.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .45f), fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Action(stringResource(R.string.artist_play)) { songs.firstOrNull()?.let { PlaybackCommands.playQueue(context, songs, it.id) } }
                        Action(stringResource(R.string.artist_shuffle)) { songs.shuffled().let { queue -> queue.firstOrNull()?.let { PlaybackCommands.playQueue(context, queue, it.id) } } }
                        subscribed?.let { state ->
                            Action(if (state) stringResource(R.string.artist_saved) else stringResource(R.string.artist_save)) {
                                val target = !state
                                scope.launch {
                                    runCatching { client.setAlbumSubscribed(id, target) }
                                        .onSuccess { subscribed = target }
                                        .onFailure { error = it.message }
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Action(stringResource(R.string.artist_batch_download)) { showBatchDownload = true }
                        Action(stringResource(R.string.artist_share)) { MeloXNeteaseResourceShareActivity.launch(context, "album", id, value.album.name, "https://music.163.com/album?id=$id") }
                    }
                    value.description?.let { Text(it, Modifier.fillMaxWidth().padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f), fontSize = 13.sp) }
                }
            }
        }
        item {
            BasicTextField(
                query,
                { query = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().meloXLiquidButton(shape = RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
                textStyle = androidx.compose.ui.text.TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                decorationBox = { inner -> if (query.isBlank()) Text(stringResource(R.string.artist_search_in_album), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .4f)); inner() },
            )
        }
        if (loading) item { Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        items(filtered, key = { "album-${it.id}" }) { song ->
            val downloaded = downloads.contains(song.id)
            val active = downloads.activeDownloads[song.id]
            Track(
                song = song,
                onPlay = { PlaybackCommands.playQueue(context, songs, song.id) },
                downloaded = downloaded,
                activeDownload = active,
                onDownload = {
                    when {
                        active != null -> downloads.cancel(song.id)
                        !downloaded -> downloads.start(song, MusicQualityPreferences.read(app))
                    }
                },
            )
        }
    }
    MeloXBatchDownloadSheet(
        songs = songs,
        sourcePlaylist = detail?.album?.let { album -> MeloXDownloadPlaylistRef(album.id, album.name, album.artworkUrl) },
        visible = showBatchDownload,
        onDismiss = { showBatchDownload = false },
    )
}
@Composable private fun PodcastProgramScreen(id: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val client = remember(app) { NeteaseUniversalSearchClient(cookieProvider = { NeteaseSessionStore.readCookie(app) }, context = app) }
    var program by rememberRetainedPageState(id) { mutableStateOf<MeloXPodcastProgram?>(null) }
    var loading by remember(id) { mutableStateOf(program == null) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        if (program != null) return@LaunchedEffect
        runCatching { client.podcastProgramDetail(id) }
            .onSuccess { program = it ?: run { error = context.getString(R.string.artist_program_missing); null } }
            .onFailure { error = it.message ?: context.getString(R.string.artist_program_failed) }
        loading = false
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, MeloXBottomContentClearance)) {
        item { Header(program?.name ?: stringResource(R.string.artist_podcast_episode), onBack) }
        program?.let { value ->
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                     AsyncImage(thumbnailArtwork(value.artworkUrl), value.name, contentScale = ContentScale.Crop, modifier = Modifier
                        .size(210.dp).clip(RoundedCornerShape(18.dp)))
                    Text(value.name, Modifier.padding(top = 14.dp), fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Text(value.radioName, Modifier.padding(top = 5.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                    value.playbackSong?.let { song -> Action(stringResource(R.string.artist_play_episode)) { PlaybackCommands.playQueue(context, listOf(song), song.id) } }
                    value.description?.let { Text(it, Modifier.fillMaxWidth().padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f)) }
                    Action(stringResource(R.string.artist_view_podcast)) { MeloXCollectionDetailActivity.launchPodcast(context, value.radioId) }
                }
            }
        }
        if (loading) item { CircularProgressIndicator() }
        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
    }
}
@Composable private fun PodcastScreen(id: Long, onBack: () -> Unit) { val context = LocalContext.current; val app = context.applicationContext; val client = remember(app) { NeteaseUniversalSearchClient(cookieProvider = { NeteaseSessionStore.readCookie(app) }, context = app) }; val scope = rememberCoroutineScope(); var podcast by remember(id) { mutableStateOf<MeloXPodcast?>(null) }; var programs by remember(id) { mutableStateOf<List<MeloXPodcastProgram>>(emptyList()) }; var loading by remember(id) { mutableStateOf(true) }; var error by remember(id) { mutableStateOf<String?>(null) }; var subscribed by remember(id) { mutableStateOf(false) }; val podcastFallback = stringResource(R.string.artist_podcast); val playLabel = stringResource(R.string.artist_play); val subscribedLabel = stringResource(R.string.artist_subscribed); val subscribeLabel = stringResource(R.string.artist_subscribe); LaunchedEffect(id) { runCatching { client.podcastDetail(id) to client.podcastPrograms(id, limit = 100).values }.onSuccess { (p, list) -> podcast = p; subscribed = p?.subscribed == true; programs = list }.onFailure { error = it.message ?: context.getString(R.string.artist_podcast_failed) }; loading = false }; BackHandler(onBack = onBack); val playable = programs.mapNotNull(MeloXPodcastProgram::playbackSong); LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, MeloXBottomContentClearance)) { item { Header(podcast?.name ?: podcastFallback, onBack) }; podcast?.let { p -> item { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { AsyncImage(p.artworkUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(190.dp).clip(RoundedCornerShape(18.dp))); Text(p.name, Modifier.padding(top = 12.dp), fontSize = 23.sp, fontWeight = FontWeight.Bold); Row { Action(playLabel) { playable.firstOrNull()?.let { PlaybackCommands.playQueue(context, playable, it.id) } }; Action(if (subscribed) subscribedLabel else subscribeLabel) { scope.launch { runCatching { client.setPodcastSubscribed(id, !subscribed) }.onSuccess { subscribed = !subscribed }.onFailure { error = it.message } } } }; p.description?.let { Text(it, Modifier.padding(top = 10.dp)) } } } }; if (loading) item { CircularProgressIndicator() }; error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }; items(programs, key = { "program-${it.id}" }) { pr -> pr.playbackSong?.let { song -> Track(song, { PlaybackCommands.playQueue(context, playable, song.id) }) } ?: Text(pr.name) } } }
@Composable
private fun Track(
    song: SearchSong,
    onPlay: () -> Unit,
    downloaded: Boolean = false,
    activeDownload: MeloXActiveDownload? = null,
    onDownload: (() -> Unit)? = null,
) = Row(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    AsyncImage(thumbnailArtwork(song.artworkUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
    Column(Modifier.weight(1f).padding(start = 10.dp)) { Text(song.name, maxLines = 1); Text(song.artists, fontSize = 12.sp) }
    onDownload?.let { click ->
        when {
            activeDownload != null -> {
                val fraction = activeDownload.fractionCompleted
                Box(
                    Modifier.size(28.dp).clickable(onClick = click),
                    contentAlignment = Alignment.Center,
                ) {
                    if (fraction != null) {
                        CircularProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            downloaded -> MeloXActionIcon("✓", Modifier.size(20.dp).padding(2.dp), MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
            else -> MeloXActionIcon("↓", Modifier.size(20.dp).clickable(onClick = click).padding(2.dp), MaterialTheme.colorScheme.primary)
        }
    }
}
@Composable private fun Action(title: String, onClick: () -> Unit) = Box(Modifier.padding(6.dp).meloXLiquidButton(shape = RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
