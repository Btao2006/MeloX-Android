package com.lladlam.melox.ui.library

import com.lladlam.melox.core.network.originalArtwork
import androidx.compose.runtime.saveable.rememberSaveable
import com.lladlam.melox.playback.PlaybackTrackIdentity
import com.lladlam.melox.ui.player.LocalMeloXPlaybackState
import com.lladlam.melox.ui.theme.meloXAccent
import com.lladlam.melox.ui.state.rememberRetainedPageState

import androidx.compose.material3.TextButton

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import com.lladlam.melox.ui.animation.MeloXMotion
import com.lladlam.melox.ui.animation.MeloXCardExpandFrame
import com.lladlam.melox.ui.animation.MeloXCardExpandWindowShapeCache
import com.lladlam.melox.ui.animation.drawMeloXCardExpandContent
import com.lladlam.melox.ui.animation.meloXCardExpandFrame
import com.lladlam.melox.ui.animation.meloXFallbackVeilAlpha
import com.lladlam.melox.ui.animation.boundsInRootUnclipped
import com.lladlam.melox.ui.animation.MeloXPageBoundsTransform
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import com.lladlam.melox.ui.glass.MeloXNestedPageBus
import com.lladlam.melox.ui.glass.meloXScrollEdgeContentFade
import com.lladlam.melox.ui.glass.MeloXGlassHeaderScrimBlurExtension
import com.lladlam.melox.ui.glass.MeloXGlassHeaderScrimToolbarHeight
import com.lladlam.melox.ui.glass.LocalMeloXBackdrop
import com.lladlam.melox.ui.glass.MeloXTopBlurPlainLift
import com.lladlam.melox.ui.glass.MeloXTopBlurPlainRadiusKyant
import com.lladlam.melox.ui.glass.MeloXTopBlurPlainSaturation
import com.lladlam.melox.ui.glass.MeloXTopBarButtonLift
import com.lladlam.melox.ui.glass.MeloXTopBarButtonSize
import com.lladlam.melox.ui.glass.MeloXTopBlurPlainTintAlpha
import com.lladlam.melox.ui.glass.meloXChromeIconColor
import com.lladlam.melox.ui.glass.meloXTopBarHeight
import com.lladlam.melox.ui.glass.meloXTopFadeBackdrop
import com.lladlam.melox.ui.glass.rememberMeloXHeaderCollapse
import com.lladlam.melox.ui.glass.rememberMeloXHeaderScrollEdge
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition
import io.github.neoruaa.glasmio.glass.render.Backdrop as GlasmioBackdrop
import io.github.neoruaa.glasmio.glass.progressiveBlurBackdrop
// 2026-12-17：⋯ 菜单改 glasmio 级联菜单后，按钮要当锚点（source portal + 展开原点）。
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.icons.GlasmioIconProvider
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.unit.Velocity
import coil3.compose.AsyncImage
import com.lladlam.melox.core.network.thumbnailArtwork
import com.lladlam.melox.R
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.audio.MusicQualityPreferences
import androidx.compose.foundation.layout.heightIn
import com.lladlam.melox.ui.player.displayLabel
import com.lladlam.melox.core.download.MeloXDownloadStore
import com.lladlam.melox.core.download.MeloXDownloadPlaylistRef
import com.lladlam.melox.core.download.MeloXProviderDownloadStore
import com.lladlam.melox.core.download.formatDownloadProgressDetail
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.library.NeteaseLibraryCache
import com.lladlam.melox.core.library.NeteaseLibrarySnapshot
import com.lladlam.melox.core.library.NeteasePlaylistDetail
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.recommendation.LocalRecommendationStore
import com.lladlam.melox.playback.ProviderPlaybackCommands
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicAccountSummary
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.provider.MeloXLegacyUiBridge
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MeloXUnifiedFavorites
import com.lladlam.melox.core.music.provider.loadAllPlaylistTracks
import com.lladlam.melox.core.music.provider.AlbumCapability
import com.lladlam.melox.core.music.provider.ArtistCapability
import com.lladlam.melox.core.music.provider.LibraryCollectionCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.PlaylistSubscribeCapability
import com.lladlam.melox.core.music.provider.PlaylistSyncCapability
import com.lladlam.melox.core.music.provider.PlaylistRemoveMemberCapability
import com.lladlam.melox.core.music.provider.PlaylistReorderCapability
import com.lladlam.melox.playback.MeloXPlaybackService
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import com.lladlam.melox.core.music.provider.LibrarySessionCapability
import com.lladlam.melox.core.music.provider.LibrarySessionReadScope
import com.lladlam.melox.core.music.provider.LocalAggregationCapability
import com.lladlam.melox.core.network.NeteaseFavoriteSync
import com.lladlam.melox.core.network.NeteaseMusicOperationsClient
import com.lladlam.melox.core.network.NeteaseCollectionDetailsClient
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.playback.PlaybackCommands
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.MeloXPlaylistTopChromeHeight
import com.lladlam.melox.ui.MeloXInterruptiblePage
import com.lladlam.melox.ui.layout.LocalMeloXListDetail
import com.lladlam.melox.ui.layout.LocalMeloXInDetailPane
import com.lladlam.melox.ui.layout.rememberMeloXDetailSelection
import com.lladlam.melox.core.music.provider.loadAllMusicPages
import com.lladlam.melox.core.music.provider.loadAllAlbumTracks
import com.lladlam.melox.core.music.provider.loadAllArtistTracks
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import com.lladlam.melox.ui.glass.meloXLiquidBottomBar
import com.lladlam.melox.ui.glass.MeloSfTypefaceCache
import com.lladlam.melox.ui.glass.glasmio.MeloXGlasmioGlassPanel
import com.lladlam.melox.ui.glass.glasmio.MeloXChromeIconButton
import com.lladlam.melox.ui.glass.HeartPulseVectorIcon
import com.lladlam.melox.ui.glass.MeloXActionIcon
import com.lladlam.melox.ui.glass.MeloXInlineIconButton
import com.lladlam.melox.ui.glass.MeloXSwipeAction
import com.lladlam.melox.ui.glass.MeloXSwipeActionRow
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXSymbolVariant
import com.lladlam.melox.ui.glass.MeloXThinProgressBar
import com.lladlam.melox.ui.glass.MeloXShapes
import com.lladlam.melox.ui.glass.MeloXTypography
import com.lladlam.melox.ui.glass.meloXContentSurface
import com.lladlam.melox.ui.glass.MeloXIosTopBar
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.meloXLiquidButton
import com.lladlam.melox.ui.glass.meloXLiquidTabSelection
import com.lladlam.melox.ui.glass.meloXIconDrawingScale
import com.lladlam.melox.ui.player.MeloXFlowingLightBackdrop
import com.lladlam.melox.ui.player.rememberMeloXDisplayCornerPx
import com.lladlam.melox.ui.player.MeloSmoothCornerShape
import com.lladlam.melox.ui.player.MeloXSongActionsOverlay
import com.lladlam.melox.ui.sharing.MeloXNeteaseResourceShareActivity
import com.lladlam.melox.ui.settings.MeloXPageAppearance
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.sonify.library.SonifyLibraryHost
import com.lladlam.melox.ui.meloXEdgeOverscrollHaptic
import com.lladlam.melox.ui.settings.MeloXSwipeFullAction
import com.lladlam.melox.ui.layout.rememberMeloXWindowInfo
import com.lladlam.melox.ui.MeloXUiMotionRuntime
import com.lladlam.melox.ui.MeloXSlideShapeCache
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import com.lladlam.melox.ui.podcast.MeloXPodcastScreen
import com.lladlam.melox.ui.cloud.MeloXCloudMusicScreen
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.roundToInt

// 上游 0.6.2（5b7dcaa）：页面标题改走 StringRes，并新增「专辑 / 艺人」两页
// （仅在该 provider 支持时出现）。
private enum class MeloXLibraryPage(@androidx.annotation.StringRes val titleRes: Int) {
    Songs(R.string.library_page_songs),
    Playlists(R.string.library_page_playlists),
    Albums(R.string.library_browse_albums),
    Artists(R.string.library_browse_artists),
    Podcasts(R.string.library_page_podcasts),
    Cloud(R.string.library_page_cloud),
    History(R.string.library_page_history),
    Downloads(R.string.library_page_downloads);

    /** Mirrors iOS `LibraryView.searchable`: cloud has its own whole-drive search. */
    val supportsLibrarySearch: Boolean
        get() = this == Songs || this == Playlists || this == Albums ||
            this == Artists || this == History
}


@Composable
private fun MeloXLibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .meloXLiquidButton(
                shape = RoundedCornerShape(20.dp),
                surfaceColor = MaterialTheme.colorScheme.onBackground.copy(alpha = .055f),
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (query.isBlank()) {
            Text(
                stringResource(R.string.library_search_hint),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .4f),
            )
        }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            // 占位符走 onSurface，输入文字也必须走，否则深色模式下是黑字
            textStyle = androidx.compose.ui.text.TextStyle(
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
            ),
        )
    }
}

private fun librarySearchMatches(query: String, vararg fields: String?): Boolean =
    query.isBlank() || fields.any { field ->
        field?.contains(query, ignoreCase = true) == true
    }

/**
 * Presentation capability gate only. A page is present when the active source
 * implements the corresponding capability, not because of a source name.
 */
private fun MeloXLibraryPage.isEnabled(source: MusicSource, provider: MusicProvider?): Boolean = when {
    source == MusicSource.Bilibili -> this == MeloXLibraryPage.Playlists || this == MeloXLibraryPage.Downloads
    source == MusicSource.Local -> this == MeloXLibraryPage.Songs || this == MeloXLibraryPage.Playlists
    source != MusicSource.Netease -> when (this) {
        MeloXLibraryPage.Playlists -> true
        MeloXLibraryPage.Albums -> (provider as? LibraryCollectionCapability)?.offersSavedAlbums == true
        MeloXLibraryPage.Artists -> (provider as? LibraryCollectionCapability)?.offersFollowedArtists == true
        else -> false
    }
    this == MeloXLibraryPage.Albums || this == MeloXLibraryPage.Artists -> false
    this == MeloXLibraryPage.Podcasts -> MeloXSettingsRuntime.podcastsEnabled && MeloXSettingsRuntime.podcastsLibraryPlacement
    this == MeloXLibraryPage.History -> MeloXSettingsRuntime.listeningHistoryEnabled
    this == MeloXLibraryPage.Cloud -> MeloXSettingsRuntime.cloudMusicEnabled && MeloXSettingsRuntime.cloudLibraryPlacement
    this == MeloXLibraryPage.Downloads -> MeloXSettingsRuntime.downloadsEnabled && MeloXSettingsRuntime.downloadsLibraryPlacement
    else -> true
}

@Composable
fun LibraryScreen(
    session: NeteaseSessionStore,
    onLogin: (() -> Unit)?,
    source: MusicSource = MusicSource.Netease,
    forcedPageName: String? = null,
    playlistBackEnabled: Boolean = true,
    onModalVisibilityChanged: (Boolean) -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
    onOpenPlayer: (() -> Unit)? = null,
) {
    if (forcedPageName == MeloXLibraryPage.Downloads.name) {
        MeloXOfflineDownloadsScreen()
        return
    }
    val appContext = LocalContext.current.applicationContext
    val provider = remember(source, appContext) {
        if (source == MusicSource.Netease) null else MeloXMusicProviders.create(appContext).require(source)
    }
    val revisions = (provider as? LibrarySessionCapability)?.librarySessionRevision
    val revision = revisions?.collectAsState()?.value
    // Reset retained rows, open details and in-flight UI work together on a channel change.
    key(revision?.let { source to it }) {
        LibraryScreenContent(
            session = session,
            onLogin = onLogin,
            source = source,
            forcedPageName = forcedPageName,
            playlistBackEnabled = playlistBackEnabled,
            onModalVisibilityChanged = onModalVisibilityChanged,
            onOpenSettings = onOpenSettings,
            provider = provider,
            libraryRead = LibrarySessionReadScope(revisions, revision),
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LibraryScreenContent(
    session: NeteaseSessionStore,
    onLogin: (() -> Unit)?,
    source: MusicSource,
    forcedPageName: String?,
    playlistBackEnabled: Boolean,
    onModalVisibilityChanged: (Boolean) -> Unit,
    onOpenSettings: (() -> Unit)?,
    provider: MusicProvider?,
    libraryRead: LibrarySessionReadScope,
) {
    val context = LocalContext.current
    val sonifyAppearance = MeloXSettingsRuntime.pageAppearance == MeloXPageAppearance.Sonify
    val window = rememberMeloXWindowInfo()
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val client = remember(appContext) {
        NeteaseLibraryClient(
            context = appContext,
            cookieProvider = { NeteaseSessionStore.readCookie(appContext) },
        )
    }
    val collectionDetails = remember(appContext) {
        NeteaseCollectionDetailsClient(
            cookieProvider = { NeteaseSessionStore.readCookie(appContext) },
        )
    }
    val providerLibrary = provider as? UserLibraryCapability
    val cache = remember(appContext) { NeteaseLibraryCache(appContext) }
    val downloadStore = remember(appContext) { MeloXDownloadStore.get(appContext) }
    val libraryPagePreferenceKey = if (source == MusicSource.Netease) {
        "library_last_page"
    } else {
        "library_last_page_${source.storageValue}"
    }

    val unifiedFavoritesAvailable = MeloXUnifiedFavorites.enabled(appContext)
    val initialLibraryPage = remember(source, forcedPageName, session.isLoggedIn, unifiedFavoritesAvailable) {
        val fallback = if (source == MusicSource.Netease &&
            !session.isLoggedIn &&
            unifiedFavoritesAvailable
        ) {
            MeloXLibraryPage.Playlists
        } else if (source == MusicSource.Netease || source == MusicSource.Local) {
            MeloXLibraryPage.Songs
        } else {
            MeloXLibraryPage.Playlists
        }
        val name = forcedPageName ?: if (MeloXSettingsRuntime.rememberLibraryPage) {
            MeloXSettingsPreferences.string(appContext, libraryPagePreferenceKey, fallback.name)
        } else fallback.name
        runCatching { MeloXLibraryPage.valueOf(name) }
            .getOrDefault(fallback)
            .takeIf { forcedPageName != null || it.isEnabled(source, provider) }
            ?: fallback
    }
    val onDetailSelected = rememberMeloXDetailSelection()
    var selectedPage by rememberSaveable(source, forcedPageName) { mutableStateOf(initialLibraryPage) }
    var librarySearchQuery by rememberSaveable(source) { mutableStateOf("") }
    var selectedPlaylist by rememberRetainedPageState(source, session.cookie) { mutableStateOf<NeteasePlaylistSummary?>(null) }
    var savedAlbums by rememberRetainedPageState(source) { mutableStateOf<List<MusicAlbumSummary>>(emptyList()) }
    var followedArtists by rememberRetainedPageState(source) { mutableStateOf<List<MusicArtistSummary>>(emptyList()) }
    var selectedAlbum by rememberRetainedPageState(source) { mutableStateOf<MusicAlbumSummary?>(null) }
    var selectedArtist by rememberRetainedPageState(source) { mutableStateOf<MusicArtistSummary?>(null) }
    var showLocalRecommendations by rememberSaveable(source) { mutableStateOf(false) }
    var snapshot by rememberRetainedPageState(source, session.cookie) { mutableStateOf<NeteaseLibrarySnapshot?>(null) }
    var providerAccount by rememberRetainedPageState(source) { mutableStateOf<MusicAccountSummary?>(null) }
    var loading by remember(source, session.cookie) { mutableStateOf(source != MusicSource.Netease && snapshot == null) }
    var errorMessage by remember(source, session.cookie) { mutableStateOf<String?>(null) }
    // Bind a row action to the particular native account, source screen and snapshot that offered it.
    val renderedCookie = session.cookie
    val renderedAccountId = session.profile?.userId
    val removalLifetime = remember(source, renderedCookie, renderedAccountId) { java.util.concurrent.atomic.AtomicBoolean(true) }
    DisposableEffect(removalLifetime) { onDispose { removalLifetime.set(false) } }
    fun nativeRemoval(row: NeteasePlaylistSummary): NativePlaylistRemoval? =
        if (renderedCookie.isBlank()) null
        else NativePlaylistRemoval.select(source == MusicSource.Netease, row.id, row.providerPlaylist != null,
            row.isMeloXLocal, snapshot?.likedPlaylistId, row.specialType, renderedAccountId, row.creatorUserId)
    val playlistListState = rememberLazyListState()
    // 本地推荐歌单：readRecommendedTracks() 要反序列化 candidate_tracks +
    // recommendations 两个大 JSON，绝不能写在组合体里（每次重组都跑且在主线程）。
    // 用 produceState 异步加载一次。
    val localRecommendations by produceState(initialValue = emptyList<MusicTrack>(), context, source) {
        value = withContext(Dispatchers.IO) {
            runCatching { LocalRecommendationStore.readRecommendedTracks(context) }.getOrDefault(emptyList())
        }
    }

    suspend fun refreshLibrary() {
        loading = true
        errorMessage = null
        if (source == MusicSource.Netease) {
            if (!session.isLoggedIn) {
                snapshot = NeteaseLibrarySnapshot(emptyList(), emptyList(), emptyList())
                    .withUnifiedFavorites(appContext)
                loading = false
                return
            }
            if (session.profile == null) session.refreshProfile(force = true)
            val userId = session.profile?.userId
            if (userId == null) {
                loading = false
                return
            }
            runCatching { client.snapshot(userId, cachedRecentSongs = snapshot?.recentSongs.orEmpty()) }
                .onSuccess { fresh ->
                    // ⚠⚠ 自动刷新**不许凭空缩小收藏列表**（2026-10-19 用户报障
                    //   「在 MeloX 喜欢的歌曲，过一段时间就被移除」）。
                    //   上一版（2026-10-06）有两处洞，实测都没兜住：
                    //   ① `snapshot = fresh` 写在守卫**之前** ⇒ 即使守卫生效保住了磁盘缓存，
                    //      这一次的屏幕状态也已经被置成「少歌/空」版本 ⇒ 用户当场看到歌消失，
                    //      下次冷启动重新读到缓存才"回来一部分"，表现为「时不时被移除」；
                    //   ② 守卫条件要求 `likedPlaylistId == null` 才算不可信，但会话半失效时
                    //      `/api/user/playlist` 仍会正常返回「我喜欢的音乐」（它是公开数据），
                    //      于是守卫根本不触发，空/残缺的 ids 直接覆盖缓存。
                    //   ⇒ 现在先对账、再同时落到 UI 与磁盘，并用服务端自报的
                    //     `trackCount` 当裁决器（见 [reconcileLikedSongs]）。
                    val trusted = reconcileLikedSongs(fresh, cache.loadSnapshot(userId))
                    snapshot = trusted.withUnifiedFavorites(appContext)
                    cache.saveSnapshot(userId, trusted)
                    runCatching { withContext(Dispatchers.IO) { collectionDetails.savedAlbums() } }
                        .onSuccess { albums ->
                            savedAlbums = albums.map { album ->
                                MusicAlbumSummary(
                                    id = MusicResourceId(MusicSource.Netease, album.id.toString()),
                                    title = album.name,
                                    artworkUrl = album.artworkUrl,
                                    artists = listOf(MusicArtistRef(name = album.artistText)),
                                )
                            }
                        }
                        .onFailure { savedAlbums = emptyList() }
                }
                .onFailure { errorMessage = it.message ?: "音乐库加载失败" }
        } else {
            if (source == MusicSource.Local) {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val tracks = (provider as? LocalAggregationCapability)
                            ?.aggregationTracks(page = 1, pageSize = 200)
                            ?.items
                            ?: error("本地音乐库能力不可用")
                        val localPlaylists = (provider as? com.lladlam.melox.core.music.provider.PlaylistWriteCapability)
                            ?.let { writable ->
                                loadAllMusicPages(key = { it.id }) { page -> writable.writablePlaylists(page, 50) }
                            }.orEmpty()
                        providerAccount = MusicAccountSummary(
                            source = MusicSource.Local,
                            id = "local",
                            displayName = "本地音乐库",
                            subtitle = "本地媒体文件",
                        )
                        snapshot = NeteaseLibrarySnapshot(
                            likedSongs = tracks.map(MeloXLegacyUiBridge::track),
                            playlists = localPlaylists.map(MeloXLegacyUiBridge::playlist),
                            recentSongs = emptyList(),
                            likedPlaylistId = null,
                        ).withUnifiedFavorites(appContext)
                    }
                }.onFailure {
                    providerAccount = null
                    snapshot = null
                    errorMessage = it.message ?: "本地音乐库加载失败"
                }
                loading = false
                return
            }
            val capability = providerLibrary
            if (capability == null) {
                providerAccount = null
                snapshot = null
                errorMessage = "${source.displayName} 当前没有提供个人音乐库能力"
                loading = false
                return
            }
            runCatching {
                libraryRead.read {
                    withContext(Dispatchers.IO) {
                        val account = libraryRead.read { capability.accountSummary() }
                        val playlists = if (account != null && provider is PlaylistCapability) {
                            loadAllMusicPages(key = { it.id }) { page ->
                                libraryRead.read { capability.userPlaylists(page = page, pageSize = 100) }
                            }
                        } else {
                            emptyList()
                        }
                        account to playlists
                    }
                }
            }.onSuccess { (account, playlists) ->
                providerAccount = account
                snapshot = if (account == null) null else {
                    MeloXLegacyUiBridge.library(playlists).withUnifiedFavorites(appContext)
                }
                val collections = provider as? LibraryCollectionCapability
                if (account != null && collections != null) {
                    runCatching {
                        libraryRead.read {
                            withContext(Dispatchers.IO) {
                                val albums = if (collections.offersSavedAlbums) loadAllMusicPages(key = { it.id }) { page ->
                                    libraryRead.read { collections.savedAlbums(page = page, pageSize = 100) }
                                } else emptyList()
                                val artists = if (collections.offersFollowedArtists) loadAllMusicPages(key = { it.id }) { page ->
                                    libraryRead.read { collections.followedArtists(page = page, pageSize = 100) }
                                } else emptyList()
                                albums to artists
                            }
                        }
                    }.onSuccess { (albums, artists) ->
                        savedAlbums = albums
                        followedArtists = artists
                    }.onFailure { failure ->
                        if (failure is CancellationException) {
                            loading = false
                            throw failure
                        }
                    }
                } else {
                    savedAlbums = emptyList()
                    followedArtists = emptyList()
                }
            }.onFailure { failure ->
                if (failure is CancellationException) {
                    loading = false
                    throw failure
                }
                providerAccount = null
                snapshot = null
                errorMessage = failure.message ?: "${source.displayName} 音乐库加载失败"
            }
        }
        loading = false
    }

    LaunchedEffect(source, session.cookie, session.profile?.userId) {
        if (source == MusicSource.Netease) {
            val userId = session.profile?.userId
            if (userId == null) {
                if (MeloXUnifiedFavorites.enabled(appContext)) {
                    snapshot = NeteaseLibrarySnapshot(emptyList(), emptyList(), emptyList())
                        .withUnifiedFavorites(appContext)
                }
                loading = false
                return@LaunchedEffect
            }
            cache.loadSnapshot(userId)?.let { snapshot = it.withUnifiedFavorites(appContext) }
            if (snapshot == null || NeteaseLibraryCache.beginLibraryColdStartRefresh(userId, cache.cacheDir)) {
                refreshLibrary()
            }
        } else if (snapshot == null) {
            refreshLibrary()
        }
    }

    // The app-owned playlist can change from any source's song menu. Refresh
    // the injected Library row and its count without a network round trip.
    val unifiedFavoritesRevision = MeloXUnifiedFavorites.revision
    LaunchedEffect(unifiedFavoritesRevision, source) {
        val base = snapshot ?: if (source == MusicSource.Netease && !session.isLoggedIn) {
            NeteaseLibrarySnapshot(emptyList(), emptyList(), emptyList())
        } else {
            null
        }
        snapshot = base?.withUnifiedFavorites(appContext)
    }

    LaunchedEffect(source, selectedPage) {
        if (forcedPageName == null && MeloXSettingsRuntime.rememberLibraryPage) {
            MeloXSettingsPreferences.setString(appContext, libraryPagePreferenceKey, selectedPage.name)
        }
    }

    LaunchedEffect(
        source,
        MeloXSettingsRuntime.podcastsEnabled,
        MeloXSettingsRuntime.listeningHistoryEnabled,
        MeloXSettingsRuntime.cloudMusicEnabled,
        MeloXSettingsRuntime.downloadsEnabled,
    ) {
        if (forcedPageName == null && !selectedPage.isEnabled(source, provider)) {
            selectedPage = if (source == MusicSource.Netease || source == MusicSource.Local) MeloXLibraryPage.Songs else MeloXLibraryPage.Playlists
        }
    }

    BackHandler(enabled = playlistBackEnabled && selectedPlaylist != null) {
        selectedPlaylist = null
    }
    BackHandler(enabled = selectedAlbum != null) { selectedAlbum = null }
    BackHandler(enabled = selectedArtist != null) { selectedArtist = null }

    if (source == MusicSource.Netease && !session.isLoggedIn && !MeloXUnifiedFavorites.enabled(appContext)) {
        MeloXLibraryLoginUnavailable(onLogin, source)
        return
    }
    if (source != MusicSource.Netease && source != MusicSource.Local && !loading && providerAccount == null && errorMessage == null) {
        MeloXLibraryLoginUnavailable(onLogin, source)
        return
    }
    val splitPlaylistDetail = LocalMeloXListDetail.current && !LocalMeloXInDetailPane.current
    // Keep the outgoing destination alive until the page container disposes it.
    val selection = Triple(selectedPlaylist, selectedAlbum, selectedArtist)
    val detailOpen = selectedPlaylist != null || selectedAlbum != null || selectedArtist != null || showLocalRecommendations
    var retainedSelection by remember { mutableStateOf(selection) }
    var retainedRecommendations by remember { mutableStateOf(showLocalRecommendations) }
    androidx.compose.runtime.SideEffect {
        if (detailOpen) {
            retainedSelection = selection
            retainedRecommendations = showLocalRecommendations
        }
    }
    val (detailPlaylist, detailAlbum, detailArtist) = if (detailOpen) selection else retainedSelection
    val detailRecommendations = if (detailOpen) showLocalRecommendations else retainedRecommendations
    PullToRefreshBox(
        isRefreshing = loading && snapshot != null,
        onRefresh = { scope.launch { refreshLibrary() } },
        modifier = Modifier.fillMaxSize(),
    ) {
      SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
          val sharedScope = this

        AnimatedContent(
            targetState = selectedPlaylist.takeUnless { splitPlaylistDetail },
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (fadeIn(tween(MeloXMotion.ContentEnterMillis, easing = FastOutSlowInEasing)) togetherWith
                    fadeOut(tween(MeloXMotion.ContentExitMillis, easing = FastOutSlowInEasing))).apply {
                    targetContentZIndex = if (targetState != null) 2f else 0f
                }
            },
            contentKey = { playlist -> playlist?.id ?: Long.MIN_VALUE },
            label = "library-playlist-detail-transition",
        ) { targetPlaylist ->
            val playlistTransitionVisibilityScope = this
            if (targetPlaylist != null) {
                MeloXPlaylistDetailScreen(
                    initialPlaylist = targetPlaylist,
                    client = client,
                    onBack = { selectedPlaylist = null },
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = playlistTransitionVisibilityScope,
                    onModalVisibilityChanged = onModalVisibilityChanged,
                    onLibraryChanged = { scope.launch { refreshLibrary() } },
                    likedPlaylistId = snapshot?.likedPlaylistId,
                    onSongLikeChanged = { song, liked ->
                        val current = snapshot ?: return@MeloXPlaylistDetailScreen
                        val updated = current.withSongLiked(song, liked)
                        snapshot = updated
                        session.profile?.userId?.let { userId ->
                            scope.launch { cache.saveSnapshot(userId, updated) }
                        }
                    },
                )
            } else {
                // 2026-11-18 合并上游 0.7.5：页面外观=Sonify 时让位给上游
                //   SonifyLibraryHost（上游 sonify 全量迁移新功能）；其余外观走下方
                //   本地渐进模糊结构（2026-11-15/16 用户验收定稿，勿回退）。
                if (sonifyAppearance) {
                    SonifyLibraryHost(
                        source = source,
                        session = session,
                        snapshot = snapshot,
                        providerAlbums = savedAlbums,
                        providerArtists = followedArtists,
                        loading = loading,
                        errorMessage = errorMessage,
                        onRefresh = { scope.launch { refreshLibrary() } },
                        onOpenSettings = onOpenSettings,
                    )
                    return@AnimatedContent
                }
                // 🔴 2026-11-15（渐进模糊折叠版）：音乐库 = 官方 GlasmioPageBody 同构。
                //   ⚠ 渲染树环禁令（11-15）：fade 必须放录制层内部子层（官方 :320），
                //   不能挂录制链上（Offscreen 与录制互为引用 ⇒ libhwui computeTransformImpl
                //   无限递归 = 500+ 帧栈溢出闪退，已实测）。
                val libraryScrollPx = remember { mutableIntStateOf(0) }
                val libraryHeaderScrollConnection = remember {
                    object : NestedScrollConnection {
                        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                            val delta = consumed.y
                            if (delta != 0f) {
                                libraryScrollPx.intValue =
                                    (libraryScrollPx.intValue - delta.roundToInt()).coerceAtLeast(0)
                            }
                            return Offset.Zero
                        }
                    }
                }
                val libraryHeaderCollapse = rememberMeloXHeaderCollapse({ libraryScrollPx.intValue })
                val libraryHeaderEdge = rememberMeloXHeaderScrollEdge({ libraryScrollPx.intValue })
                val libraryBackdrop = rememberGlasmioLayerBackdrop()
                val libraryStatusBarHeight = rememberMeloXStableStatusBarHeight()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .nestedScroll(libraryHeaderScrollConnection),
                ) {
                    // ── 录制层（官方结构：链上只有 layerBackdrop + trackBackdropPosition）──
                    Box(
                        Modifier
                            .fillMaxSize()
                            .glasmioLayerBackdrop(libraryBackdrop)
                            .glasmioTrackBackdropPosition(libraryBackdrop),
                    ) {
                        // 🔴 2026-11-16（用户：「渐变模糊要真模糊，不是漏东西的白纱」）：
                        //   对齐官方 GlasmioPageBody —— 不透明底色是录制层的**直接子层**，
                        //   采样源有实底才糊得出真模糊（否则 fade 淡化的内容叠透明 = 白纱）。
                        //   普通 background 非 backdrop modifier，不在录制链 ⇒ 不成环。
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                        // ── 前景内容淡出（录制层**内部**子层，渐隐带 = 状态栏 + 62dp）──
                        Box(
                            Modifier
                                .fillMaxSize()
                                .meloXScrollEdgeContentFade(libraryHeaderEdge, libraryStatusBarHeight),
                        ) {
                            // 🔴 2026-11-16（用户：「音乐库上半区固定，不能被上滑」）：
                            //   头部（大标题/分段条/搜索框）不再作固定 Column 头 —— 改为
                            //   LazyListScope 头部 item 注入各列表页，随内容一起滚走；
                            //   顶部只保留 62+34dp 的玻璃 scrim + 折叠小标题（官方结构）。
                            val libraryTitleText = stringResource(R.string.tab_library)
                            val libraryHeaderItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                                // 🔴 2026-11-16（用户：「音乐库状态栏是不透明块，然后不显示东西」）：
                                //   状态栏避让从外层 Column padding 移到这里（列表 header 顶部
                                //   spacer）——外层不再让出状态栏 ⇒ 列表内容滚动时可穿入状态栏
                                //   区域供录制层采样（官方 GlasmioPageBody 结构：避让走内容
                                //   contentPadding，⛔ 不裁录制范围；否则状态栏区域采样为空 =
                                //   不透明背景色块 + 玻璃不显示内容）。
                                item(key = "library-header:statusbar-spacer") {
                                    // 🔴 2026-11-16（用户：「其他四页标题高度不一致，统一成首页的」）：
                                    //   五页统一顶部留白 18dp（首页 LazyColumn contentPadding top=18dp）。
                                    // 横屏关分屏：大标题不画，列表上移到顶部 tab 胶囊栏下沿。
                                    Spacer(Modifier.height(com.lladlam.melox.ui.glass.meloXRootPageTopInset(libraryStatusBarHeight)))
                                }
                                item(key = "library-header:title") {
                                    MeloXIosTopBar(
                                        title = libraryTitleText,
                                        // 大标题随上滑折叠（alpha/scale/blur 绘制期动画）。
                                        collapseProgress = libraryHeaderCollapse,
                                    )
                                }
                                item(key = "library-header:picker") {
                                    MeloXLibrarySegmentedPicker(
                                        selected = selectedPage,
                                        onSelected = { selectedPage = it },
                                        source = source,
                                        forcedPageName = forcedPageName,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    )
                                }
                                if (selectedPage.supportsLibrarySearch) {
                                    item(key = "library-header:search") {
                                        MeloXLibrarySearchField(
                                            query = librarySearchQuery,
                                            onQueryChange = { librarySearchQuery = it },
                                            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
                                        )
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background)
                                    // 🔴 2026-11-16（用户：「音乐库状态栏是不透明块」）：
                                    //   ⛔ 不再 padding(top=statusBar) —— 那会把所有子列表
                                    //   永久压到状态栏之下，录制层在状态栏区域采样不到内容
                                    //   （只有背景色）⇒ 玻璃区域 = 不透明色块。状态栏避让
                                    //   已移进各列表 header 顶部 spacer（见 libraryHeaderItems）。
                                    .padding(horizontal = if (window.supportsTwoPane) window.gutter else 0.dp),
                            ) {

                                if (errorMessage != null && snapshot == null) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = errorMessage.orEmpty(),
                                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                                                textAlign = TextAlign.Center,
                                            )
                                            Text(
                                                text = stringResource(R.string.library_reload),
                                                modifier = Modifier
                                                    .padding(top = 12.dp)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .clickable { scope.launch { refreshLibrary() } }
                                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                } else if (loading && snapshot == null) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                } else {
                                    val data = snapshot ?: NeteaseLibrarySnapshot(emptyList(), emptyList(), emptyList())
                                    val libraryQuery = librarySearchQuery.trim()
                                    val filteredLikedSongs = remember(data.likedSongs, libraryQuery) {
                                        data.likedSongs.filter { song ->
                                            librarySearchMatches(
                                                libraryQuery,
                                                song.name,
                                                song.artists,
                                                song.album,
                                            )
                                        }
                                    }
                                    val filteredRecentSongs = remember(data.recentSongs, libraryQuery) {
                                        data.recentSongs.filter { song ->
                                            librarySearchMatches(
                                                libraryQuery,
                                                song.name,
                                                song.artists,
                                                song.album,
                                            )
                                        }
                                    }
                                    val filteredPlaylists = remember(data.playlists, libraryQuery) {
                                        data.playlists.filter { playlist ->
                                            librarySearchMatches(
                                                libraryQuery,
                                                playlist.name,
                                                playlist.creatorName,
                                                playlist.description,
                                                playlist.providerPlaylist?.description,
                                            )
                                        }
                                    }
                                    val filteredSavedAlbums = remember(savedAlbums, libraryQuery) {
                                        savedAlbums.filter { album ->
                                            librarySearchMatches(
                                                libraryQuery,
                                                album.title,
                                                album.artists.joinToString(" / ") { it.name },
                                            )
                                        }
                                    }
                                    val filteredFollowedArtists = remember(followedArtists, libraryQuery) {
                                        followedArtists.filter { artist ->
                                            librarySearchMatches(
                                                libraryQuery,
                                                artist.name,
                                                artist.description,
                                            )
                                        }
                                    }
                                    when (selectedPage) {
                                        MeloXLibraryPage.Songs -> MeloXLibrarySongsPage(
                                            songs = filteredLikedSongs,
                                            onPlay = { song ->
                                                PlaybackCommands.playQueue(
                                                    context = context,
                                                    songs = filteredLikedSongs,
                                                    selectedSongId = song.id,
                                                    onFailure = { errorMessage = it.message ?: "播放失败" },
                                                )
                                            },
                                            onPlayAll = {
                                                PlaybackCommands.playAll(
                                                    context = context,
                                                    songs = filteredLikedSongs,
                                                    onFailure = { errorMessage = it.message ?: "播放失败" },
                                                )
                                            },
                                            onHeartMode = if (source == MusicSource.Netease) {
                                                {
                                                    val seed = data.likedSongs.randomOrNull()
                                                    val playlistId = data.likedPlaylistId
                                                    if (seed != null && playlistId != null) scope.launch {
                                                        runCatching { client.intelligenceModeSongs(seed.id, playlistId) }
                                                            .onSuccess { songs -> PlaybackCommands.playAll(context, songs, heartMode = true) }
                                                            .onFailure { errorMessage = it.message ?: "无法启动心动模式" }
                                                    }
                                                }
                                            } else null,
                                        
            header = libraryHeaderItems,
)

                                        MeloXLibraryPage.Playlists -> MeloXLibraryPlaylistsPage(
                                            playlists = filteredPlaylists,
                                            localRecommendations = localRecommendations,
                                            onLocalRecommendationsClick = {
                                                onDetailSelected()
                                                selectedPlaylist = null
                                                selectedAlbum = null
                                                selectedArtist = null
                                                showLocalRecommendations = true
                                            },
                                            onPlaylistClick = {
                                                onDetailSelected()
                                                selectedAlbum = null
                                                selectedArtist = null
                                                showLocalRecommendations = false
                                                selectedPlaylist = it
                                            },
                                            canRemovePlaylist = { nativeRemoval(it) != null },
                                            onRemovePlaylist = remove@ { target ->
                                                val action = nativeRemoval(target) ?: return@remove
                                                fun current() = removalLifetime.get() && session.profile?.userId == action.accountId &&
                                                    session.cookie == renderedCookie && snapshot?.playlists?.any { it === target } == true && nativeRemoval(target) != null
                                                scope.launch {
                                                    try {
                                                        withContext(Dispatchers.IO) {
                                                            action.dispatch(::current) { bound ->
                                                                val operations = NeteaseMusicOperationsClient(context = appContext, cookieProvider = {
                                                                    check(current() && NeteaseSessionStore.readCookie(appContext) == renderedCookie) {
                                                                        "账号或歌单已变化，请刷新后重试"
                                                                    }
                                                                    renderedCookie
                                                                })
                                                                if (bound.unsubscribe) operations.setPlaylistSubscribed(bound.playlistId, false)
                                                                else operations.deletePlaylist(bound.playlistId)
                                                            }
                                                        }
                                                        if (current()) refreshLibrary()
                                                    } catch (cancelled: CancellationException) {
                                                        throw cancelled
                                                    } catch (failure: Exception) {
                                                        if (current()) errorMessage = failure.message ?: "删除歌单失败"
                                                    }
                                                }
                                            },
                                            listState = playlistListState,
                                            sharedTransitionScope = sharedScope,
                                            animatedVisibilityScope = playlistTransitionVisibilityScope,
                                        
            header = libraryHeaderItems,
)

                                        MeloXLibraryPage.Podcasts -> MeloXPodcastScreen(
                                            subscriptionsOnly = true,
                                            // 🔴 2026-11-16：外层 Column 不再统一让状态栏
                                            //   （采样区域要能穿入内容）⇒ 播客页自己避让。
                                            applyStatusBarPadding = true,
                                        )

                                        MeloXLibraryPage.Cloud -> Box(
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                        ) {
                                            // 🔴 2026-11-16：外层 Column 不再统一让状态栏 ⇒
                                            //   cloud 嵌入分支用自身 statusBarsPadding 避让。
                                            Box(Modifier.fillMaxSize().statusBarsPadding()) {
                                                MeloXCloudMusicScreen(embedded = true)
                                            }
                                        }

                                        MeloXLibraryPage.History -> MeloXLibrarySongsPage(
                                            songs = filteredRecentSongs,
                                            onPlay = { song ->
                                                PlaybackCommands.playQueue(
                                                    context = context, songs = filteredRecentSongs, selectedSongId = song.id,
                                                    onFailure = { errorMessage = it.message ?: "播放失败" },
                                                )
                                            },
                                            onPlayAll = {
                                                PlaybackCommands.playAll(
                                                    context = context,
                                                    songs = filteredRecentSongs,
                                                    onFailure = { errorMessage = it.message ?: "播放失败" },
                                                )
                                            },
                                        
            header = libraryHeaderItems,
)

                                        MeloXLibraryPage.Downloads -> MeloXLibraryDownloadsPage(downloadStore)

                                        MeloXLibraryPage.Albums -> MeloXLibraryCoverListPage(
                                            rows = filteredSavedAlbums.map { album ->
                                                MeloXLibraryCoverRow(
                                                    key = album.id.value,
                                                    title = album.title,
                                                    subtitle = album.artists.joinToString(" / ") { it.name }
                                                        .ifBlank { album.id.sourceId.displayName },
                                                    artworkUrl = album.artworkUrl,
                                                )
                                            },
                                            emptyRes = R.string.library_no_albums,
                                            onClick = { index ->
                                                onDetailSelected()
                                                selectedPlaylist = null
                                                selectedArtist = null
                                                showLocalRecommendations = false
                                                selectedAlbum = filteredSavedAlbums.getOrNull(index)
                                            },
                                        
            header = libraryHeaderItems,
)

                                        MeloXLibraryPage.Artists -> MeloXLibraryCoverListPage(
                                            rows = filteredFollowedArtists.map { artist ->
                                                MeloXLibraryCoverRow(
                                                    key = artist.id.value,
                                                    title = artist.name,
                                                    subtitle = artist.description?.takeIf { it.isNotBlank() }
                                                        ?: artist.id.sourceId.displayName,
                                                    artworkUrl = artist.artworkUrl,
                                                )
                                            },
                                            emptyRes = R.string.library_no_artists,
                                            onClick = { index ->
                                                onDetailSelected()
                                                selectedPlaylist = null
                                                selectedAlbum = null
                                                showLocalRecommendations = false
                                                selectedArtist = filteredFollowedArtists.getOrNull(index)
                                            },
                                        
            header = libraryHeaderItems,
)
                                    }
                                }
                            }
                        }
                    }
                    // ── 玻璃 overlay（录制层兄弟，盖顶部 statusBar+62dp+34dp）──
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .height(libraryStatusBarHeight + 62.dp + 34.dp),
                    ) {
                        if (libraryHeaderEdge > 0f) {
                            Box(
                                Modifier.fillMaxSize()
                                    // 🔴 2026-11-16（用户：「渐进模糊不对，参考 meilox / glasmio」）：
                                    //   材质 = glasmio 官方渐进模糊（顶部最强→底部归零），
                                    //   渐显仍走 libraryHeaderEdge（跟手连续值）。
                                    .meloXTopFadeBackdrop(
                                        backdrop = libraryBackdrop,
                                        progress = libraryHeaderEdge,
                                        tint = MaterialTheme.colorScheme.background,
                                    ),
                            )
                        }
                        // 折叠小标题：滚动时淡入居中
                        // 🔴 2026-12-13：横屏关分屏 ⇒ 顶部由 tab 胶囊栏接管，这条不画
                        //   （否则上滑后小字压在胶囊栏下方 = 用户看到的「倒影」）。
                        if (!com.lladlam.melox.ui.glass.meloXLandscapeHidesRootTitle()) {
                            Text(
                                text = stringResource(R.string.tab_library),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .graphicsLayer { alpha = libraryHeaderCollapse.coerceIn(0f, 1f) }
                                    .padding(top = libraryStatusBarHeight + 14.dp),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }
      }
    }
    }
    MeloXInterruptiblePage(
        visible = (splitPlaylistDetail && selectedPlaylist != null) || selectedAlbum != null || selectedArtist != null || showLocalRecommendations,
        onBack = {
            when {
                selectedArtist != null -> selectedArtist = null
                selectedAlbum != null -> selectedAlbum = null
                selectedPlaylist != null -> selectedPlaylist = null
                else -> showLocalRecommendations = false
            }
        },
    ) {
        when {
            splitPlaylistDetail && detailPlaylist != null && detailAlbum == null && detailArtist == null -> {
                val playlist = detailPlaylist
                key(playlist.id) {
                SharedTransitionLayout(Modifier.fillMaxSize()) {
                    AnimatedVisibility(visible = true) {
                        MeloXPlaylistDetailScreen(
                            initialPlaylist = playlist,
                            client = client,
                            onBack = { selectedPlaylist = null },
                            sharedTransitionScope = this@SharedTransitionLayout,
                            animatedVisibilityScope = this,
                            onModalVisibilityChanged = onModalVisibilityChanged,
                            onLibraryChanged = { scope.launch { refreshLibrary() } },
                            likedPlaylistId = snapshot?.likedPlaylistId,
                            onSongLikeChanged = { song, liked ->
                                val current = snapshot ?: return@MeloXPlaylistDetailScreen
                                val updated = current.withSongLiked(song, liked)
                                snapshot = updated
                                session.profile?.userId?.let { userId ->
                                    scope.launch { cache.saveSnapshot(userId, updated) }
                                }
                            },
                        )
                    }
                }
                }
            }
            detailAlbum != null -> MeloXUnifiedProviderAlbumDetailScreen(
                album = detailAlbum, onBack = { selectedAlbum = null },
            )
            detailArtist != null -> MeloXProviderArtistDetailScreen(
                artist = detailArtist, onBack = { selectedArtist = null },
            )
            detailRecommendations -> LocalRecommendationPlaylistScreen(onBack = { showLocalRecommendations = false })
        }
    }
}

private enum class MeloXDownloadsPage { Root, Active, Playlists, PlaylistDetail }
private enum class MeloXLocalBrowseMode(val title: String) {
    Songs("歌曲"), Artists("艺术家"), Albums("专辑"), Folders("文件夹")
}

/** Offline records belong to the app, not the last selected or signed-in music service. */
@Composable
internal fun MeloXOfflineDownloadsScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { MeloXDownloadStore.get(context) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        if (onBack == null) MeloXIosTopBar(title = stringResource(R.string.library_page_downloads))
        else DownloadsSubpageHeader(stringResource(R.string.library_page_downloads), onBack)
        Box(Modifier.weight(1f)) {
            MeloXLibraryDownloadsPage(store, insetRoot = false)
        }
    }
}

@Composable
private fun MeloXLibraryDownloadsPage(downloads: MeloXDownloadStore, insetRoot: Boolean = true) {
    val context = LocalContext.current
    val providerDownloads = remember(context) { MeloXProviderDownloadStore.get(context) }
    val plugins = remember(context) { com.lladlam.melox.core.plugin.MeloXPlugins.get(context) }
    val installed by plugins.plugins.collectAsState()
    fun displaySource(source: com.lladlam.melox.core.music.model.SourceId) =
        installed[source]?.manifest?.name ?: source.displayName
    var page by rememberSaveable { mutableStateOf(MeloXDownloadsPage.Root) }
    var selectedPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var browseMode by rememberSaveable { mutableStateOf(MeloXLocalBrowseMode.Songs) }
    var browseGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }

    val active = downloads.activeDownloads.values.toList()
    val paused = downloads.pausedDownloads.values.toList()
    val taskCount = active.size + paused.size
    val taskTitle = stringResource(R.string.library_download_tasks)
    val taskSummary = if (active.isEmpty()) {
        stringResource(R.string.library_paused_count, paused.size)
    } else {
        stringResource(R.string.library_download_remaining, formatDownloadSpeed(downloads.aggregateDownloadBytesPerSecond), taskCount)
    }
    val completed = downloads.downloads.toList()
    val providerCompleted = providerDownloads.downloads.toList()
    val providerAttempts = providerDownloads.attempts.toMap()
    val groups = downloads.downloadedPlaylists
    val browseGroups = remember(completed, browseMode) {
        when (browseMode) {
            MeloXLocalBrowseMode.Songs -> emptyMap()
            MeloXLocalBrowseMode.Artists -> completed.groupBy { it.song.artists.ifBlank { context.getString(R.string.library_unknown_artist) } }
            MeloXLocalBrowseMode.Albums -> completed.groupBy { it.song.album.ifBlank { context.getString(R.string.library_unknown_album) } }
            MeloXLocalBrowseMode.Folders -> mapOf("Music/MeloX" to completed)
        }.toSortedMap()
    }
    val visibleCompleted = remember(completed, browseMode, browseGroup, browseGroups) {
        if (browseMode == MeloXLocalBrowseMode.Songs) completed
        else browseGroup?.let { browseGroups[it].orEmpty() }.orEmpty()
    }

    fun exportSelected() {
        if (selectedIds.isEmpty()) return
        if (
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            (context as? Activity)?.let {
                ActivityCompat.requestPermissions(it, arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 4104)
            }
            exportMessage = context.getString(R.string.library_export_permission)
            return
        }
        downloads.exportToMusicLibrary(selectedIds) { result ->
            exportMessage = result.fold(
                onSuccess = { context.getString(R.string.library_exported, it) },
                onFailure = { it.message ?: context.getString(R.string.library_export_failed) },
            )
        }
    }

    BackHandler(enabled = page != MeloXDownloadsPage.Root) {
        page = if (page == MeloXDownloadsPage.PlaylistDetail) MeloXDownloadsPage.Playlists else MeloXDownloadsPage.Root
        if (page != MeloXDownloadsPage.PlaylistDetail) selectedPlaylistId = null
    }

    val split = LocalMeloXListDetail.current && !LocalMeloXInDetailPane.current
    if (page == MeloXDownloadsPage.Root || split) LazyColumn(
  modifier = Modifier.fillMaxSize(),
  contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 146.dp),
  verticalArrangement = Arrangement.spacedBy(4.dp),
         ) {
  // 🔴 2026-11-16：外层 Column 不再统一让状态栏 ⇒ 下载页自己避让（首屏不顶状态栏）。
  if (insetRoot) item { Spacer(Modifier.height(rememberMeloXStableStatusBarHeight())) }
  providerDownloads.taskRecoveryError?.let { message ->
      item { Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
  }
  items(providerAttempts.entries.toList(), key = { "provider-attempt:${it.key}" }) { (key, attempt) ->
      val failure = providerDownloads.downloadErrors[key]
      val running = providerDownloads.activeDownloads[key] == true
      val progress = providerDownloads.progressFor(attempt.track.id)
      val preparingLabel = stringResource(R.string.library_preparing)
      Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
          Text(attempt.track.title, style = MaterialTheme.typography.titleSmall)
          Text(displaySource(attempt.track.id.sourceId), style = MaterialTheme.typography.bodySmall)
          val statusText = when {
              failure != null -> failure
              running && progress != null -> {
                  val pct = progress.fractionCompleted?.let { "${(it * 100).toInt()}%" } ?: preparingLabel
                  "$pct · ${formatDownloadProgressDetail(progress.receivedByteCount, progress.expectedByteCount, progress.bytesPerSecond, preparingLabel)}"
              }
              running -> stringResource(R.string.player_downloading)
              else -> stringResource(R.string.library_finishing_download)
          }
          Text(
              statusText,
              color = if (failure != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (running) {
              MeloXThinProgressBar(
                  fraction = progress?.fractionCompleted,
                  modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
              )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (running) TextButton(onClick = { providerDownloads.cancel(attempt.track.id) }) { Text(stringResource(R.string.action_cancel)) }
              else if (failure != null) {
                  TextButton(onClick = { providerDownloads.retry(attempt.track.id) }) { Text(stringResource(R.string.account_retry)) }
                  TextButton(onClick = { providerDownloads.dismissError(attempt.track.id) }) { Text(stringResource(R.string.provider_remove)) }
              }
          }
      }
  }
  if (taskCount > 0) {
      item {
          DownloadNavigationCard(
              title = taskTitle,
              subtitle = taskSummary,
              onClick = { page = MeloXDownloadsPage.Active },
          )
      }
  }
  if (completed.isNotEmpty()) {
      item {
          Row(
              Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
          ) {
              Text(stringResource(R.string.library_downloaded), fontSize = 20.sp, fontWeight = FontWeight.Bold)
              Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                  if (selecting) {
                      Text(
                          if (selectedIds.size == completed.size) stringResource(R.string.library_deselect_all) else stringResource(R.string.library_select_all),
                          color = MaterialTheme.colorScheme.primary,
                          fontWeight = FontWeight.SemiBold,
                          modifier = Modifier.clickable {
                              selectedIds = if (selectedIds.size == completed.size) emptySet()
                                  else completed.map { it.song.id }.toSet()
                          },
                      )
                      Text(
                          stringResource(R.string.action_cancel),
                          color = MaterialTheme.colorScheme.primary,
                          fontWeight = FontWeight.SemiBold,
                          modifier = Modifier.clickable {
                              selecting = false
                              selectedIds = emptySet()
                          },
                      )
                  } else {
                      Text(
                          stringResource(R.string.library_select),
                          color = MaterialTheme.colorScheme.primary,
                          fontWeight = FontWeight.SemiBold,
                          modifier = Modifier.clickable { selecting = true },
                      )
                      Text(
                          stringResource(R.string.library_play_all),
                          color = MaterialTheme.colorScheme.primary,
                          fontWeight = FontWeight.SemiBold,
                          modifier = Modifier.clickable {
                              PlaybackCommands.playAll(context, downloads.downloadedSongs)
                          },
                      )
                  }
              }
          }
      }
      item {
          Row(
              Modifier.fillMaxWidth().padding(bottom = 8.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
              MeloXLocalBrowseMode.entries.forEach { mode ->
                  Text(
                      mode.title,
                      color = if (browseMode == mode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = .55f),
                      fontWeight = if (browseMode == mode) FontWeight.Bold else FontWeight.Medium,
                      modifier = Modifier
                          .clip(RoundedCornerShape(14.dp))
                          .background(MaterialTheme.colorScheme.onBackground.copy(alpha = if (browseMode == mode) .10f else .04f))
                          .clickable {
                              browseMode = mode
                              browseGroup = null
                              selectedIds = emptySet()
                          }
                          .padding(horizontal = 12.dp, vertical = 7.dp),
                  )
              }
          }
      }
      exportMessage?.let { value ->
          item { Text(value, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp)) }
      }
  if (groups.isNotEmpty()) {
      item {
          DownloadNavigationCard(
              title = stringResource(R.string.library_downloaded_playlists),
              subtitle = stringResource(R.string.library_playlist_groups, groups.size),
              onClick = { page = MeloXDownloadsPage.Playlists },
          )
      }
  }
      if (browseMode != MeloXLocalBrowseMode.Songs && browseGroup == null) {
          items(browseGroups.entries.toList(), key = { "browse-${browseMode.name}-${it.key}" }) { group ->
              DownloadNavigationCard(
                  title = group.key,
                  subtitle = stringResource(R.string.library_song_count, group.value.size),
                  onClick = { browseGroup = group.key },
              )
          }
      } else if (browseMode != MeloXLocalBrowseMode.Songs) {
          item { DownloadsSubpageHeader(browseGroup.orEmpty()) { browseGroup = null } }
      }
      items(visibleCompleted, key = { "download-${it.song.id}" }) { item ->
          val checked = item.song.id in selectedIds
          Row(
              Modifier
                  .fillMaxWidth()
                  .height(62.dp)
                  .clickable {
                      if (selecting) {
                          selectedIds = if (checked) selectedIds - item.song.id else selectedIds + item.song.id
                      } else {
                          PlaybackCommands.playQueue(context, downloads.downloadedSongs, item.song.id)
                      }
                  },
              verticalAlignment = Alignment.CenterVertically,
          ) {
              AsyncImage(
                  model = downloads.localArtworkUri(item.song.id) ?: thumbnailArtwork(item.song.artworkUrl),
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(48.dp).clip(RoundedCornerShape(9.dp)),
              )
              Column(Modifier.weight(1f).padding(start = 12.dp)) {
                  Text(item.song.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                  Text(
                      "${item.song.artists} · ${item.quality?.title ?: stringResource(R.string.player_quality_unknown)}",
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      color = MaterialTheme.colorScheme.onBackground.copy(alpha = .48f),
                      fontSize = 12.sp,
                  )
              }
              if (selecting) {
                  Text(if (checked) "✓" else "○", color = MaterialTheme.colorScheme.primary, fontSize = 20.sp, modifier = Modifier.padding(10.dp))
              } else {
                  Text(stringResource(R.string.provider_delete), color = MaterialTheme.colorScheme.error, modifier = Modifier.clickable { downloads.remove(item.song.id) }.padding(10.dp))
              }
          }
      }
      if (selecting) {
          item {
              val canDelete = selectedIds.isNotEmpty()
              Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  Box(
                      Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(18.dp))
                          .background(MaterialTheme.colorScheme.primary.copy(alpha = if (canDelete) .14f else .05f))
                          .clickable(enabled = canDelete) { exportSelected() },
                      contentAlignment = Alignment.Center,
                  ) {
                      Text(stringResource(R.string.library_export_selected), color = MaterialTheme.colorScheme.primary.copy(alpha = if (canDelete) 1f else .4f), fontWeight = FontWeight.SemiBold)
                  }
                  Box(
                      Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(18.dp))
                          .background(MaterialTheme.colorScheme.error.copy(alpha = if (canDelete) .14f else .05f))
                          .clickable(enabled = canDelete) {
                              downloads.removeMany(selectedIds)
                              selectedIds = emptySet()
                              selecting = false
                          },
                      contentAlignment = Alignment.Center,
                  ) {
                      Text(
                          if (canDelete) stringResource(R.string.library_delete_count, selectedIds.size) else stringResource(R.string.library_select_songs),
                          color = MaterialTheme.colorScheme.error.copy(alpha = if (canDelete) 1f else .4f),
                          fontWeight = FontWeight.SemiBold,
                      )
                  }
              }
          }
      }
  }

  if (providerCompleted.isNotEmpty()) {
      item {
          Text(stringResource(R.string.library_downloaded_other_sources), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
      }
      items(providerCompleted, key = { "provider-download-${it.track.id.sourceId.value}:${it.track.id.value}" }) { item ->
          Row(
              Modifier.fillMaxWidth().height(62.dp).clickable {
                  ProviderPlaybackCommands.playQueue(context, providerCompleted.map { it.track }, item.track.id)
              },
              verticalAlignment = Alignment.CenterVertically,
          ) {
              AsyncImage(
                  model = thumbnailArtwork(item.track.artworkUrl),
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(48.dp).clip(RoundedCornerShape(9.dp)),
              )
              Column(Modifier.weight(1f).padding(start = 12.dp)) {
                  Text(item.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                  Text(
                      "${item.track.artistText} · ${displaySource(item.track.id.sourceId)}",
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      color = MaterialTheme.colorScheme.onBackground.copy(alpha = .48f),
                      fontSize = 12.sp,
                  )
              }
              Text(stringResource(R.string.provider_delete), color = MaterialTheme.colorScheme.error, modifier = Modifier.clickable { providerDownloads.remove(item.track.id) }.padding(10.dp))
          }
      }
  }

  if (taskCount == 0 && completed.isEmpty() && providerCompleted.isEmpty() && providerAttempts.isEmpty()) {
      item {
          Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text(stringResource(R.string.library_none_downloaded), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                  Text(
                      stringResource(R.string.library_download_hint),
                      modifier = Modifier.padding(top = 7.dp),
                      color = MaterialTheme.colorScheme.onBackground.copy(alpha = .48f),
                      fontSize = 13.sp,
                  )
              }
          }
      }
  }
        }

    MeloXInterruptiblePage(
        visible = page != MeloXDownloadsPage.Root,
        onBack = {
            page = if (page == MeloXDownloadsPage.PlaylistDetail) MeloXDownloadsPage.Playlists else MeloXDownloadsPage.Root
        },
    ) {
      Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(
          if (insetRoot) Modifier.statusBarsPadding() else Modifier,
      )) {
       when (page) {
        MeloXDownloadsPage.Root -> Unit
        MeloXDownloadsPage.Active -> LazyColumn(
  modifier = Modifier.fillMaxSize(),
  contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 146.dp),
  verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
  // 🔴 2026-11-16：外层 Column 不再统一让状态栏 ⇒ 下载子页自己避让。
  if (insetRoot) item { Spacer(Modifier.height(rememberMeloXStableStatusBarHeight())) }
  item { DownloadsSubpageHeader(taskTitle) { page = MeloXDownloadsPage.Root } }
  if (taskCount > 0) item {
      Text(
          taskSummary,
          color = MaterialTheme.colorScheme.onBackground.copy(alpha = .52f),
          fontSize = 13.sp,
          modifier = Modifier.padding(bottom = 10.dp),
      )
  }
  items(active, key = { "active-${it.song.id}" }) { item ->
      DownloadTaskRow(item, paused = false, downloads = downloads)
  }
  if (paused.isNotEmpty()) {
      if (active.isNotEmpty()) item {
          Text(
              stringResource(R.string.library_paused),
              fontSize = 15.sp,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
          )
      }
      items(paused, key = { "paused-${it.song.id}" }) { item ->
          DownloadTaskRow(item, paused = true, downloads = downloads)
      }
  }
  if (active.isEmpty() && paused.isEmpty()) {
      item { Text(stringResource(R.string.library_none_active), color = MaterialTheme.colorScheme.onBackground.copy(alpha = .5f), modifier = Modifier.padding(top = 24.dp)) }
  }
        }

        MeloXDownloadsPage.Playlists -> LazyColumn(
  modifier = Modifier.fillMaxSize(),
  contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 146.dp),
  verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
  // 🔴 2026-11-16：外层 Column 不再统一让状态栏 ⇒ 下载子页自己避让。
  if (insetRoot) item { Spacer(Modifier.height(rememberMeloXStableStatusBarHeight())) }
  item { DownloadsSubpageHeader(stringResource(R.string.library_downloaded_playlists)) { page = MeloXDownloadsPage.Root } }
  items(groups, key = { "download-playlist-${it.playlist.id}" }) { group ->
      Row(
          Modifier.fillMaxWidth().height(68.dp).clickable {
              selectedPlaylistId = group.playlist.id
              page = MeloXDownloadsPage.PlaylistDetail
          },
          verticalAlignment = Alignment.CenterVertically,
      ) {
          AsyncImage(
              model = downloads.localPlaylistArtworkUri(group.playlist.id) ?: thumbnailArtwork(group.playlist.artworkUrl),
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)),
          )
          Column(Modifier.weight(1f).padding(start = 12.dp)) {
              Text(group.playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
              Text(stringResource(R.string.library_downloaded_count, group.songs.size), color = MaterialTheme.colorScheme.onBackground.copy(alpha = .48f), fontSize = 12.sp)
          }
          MeloXActionIcon("›", Modifier.size(18.dp), MaterialTheme.colorScheme.onBackground.copy(alpha = .4f))
      }
  }
        }

        MeloXDownloadsPage.PlaylistDetail -> {
  val group = groups.firstOrNull { it.playlist.id == selectedPlaylistId }
  val songs = group?.songs?.map { it.song }.orEmpty()
  LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 146.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
      item { DownloadsSubpageHeader(group?.playlist?.name ?: stringResource(R.string.library_downloaded_playlists)) { page = MeloXDownloadsPage.Playlists } }
      group?.let { existing ->
          item {
              Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                  AsyncImage(
                      model = downloads.localPlaylistArtworkUri(existing.playlist.id) ?: thumbnailArtwork(existing.playlist.artworkUrl),
                      contentDescription = null,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)),
                  )
                  Column(Modifier.weight(1f).padding(start = 12.dp)) {
                      Text(existing.playlist.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                      Text("${songs.size} 首已下载歌曲", color = MaterialTheme.colorScheme.onBackground.copy(alpha = .5f), fontSize = 12.sp)
                  }
                  Text(
                      stringResource(R.string.library_play_all),
                      color = MaterialTheme.colorScheme.primary,
                      fontWeight = FontWeight.SemiBold,
                      modifier = Modifier.clickable {
                          PlaybackCommands.playAll(context, songs)
                      }.padding(8.dp),
                  )
              }
          }
      }
      items(group?.songs.orEmpty(), key = { "playlist-song-${it.song.id}" }) { item ->
          Row(
              Modifier.fillMaxWidth().height(62.dp).clickable {
                  PlaybackCommands.playQueue(context, songs, item.song.id)
              },
              verticalAlignment = Alignment.CenterVertically,
          ) {
              AsyncImage(
                  model = downloads.localArtworkUri(item.song.id) ?: thumbnailArtwork(item.song.artworkUrl),
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(48.dp).clip(RoundedCornerShape(9.dp)),
              )
              Column(Modifier.weight(1f).padding(start = 12.dp)) {
                  Text(item.song.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                  Text(item.song.artists, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .48f), fontSize = 12.sp)
              }
          }
      }
  }
        }
       }
      }
    }
}

@Composable
private fun DownloadTaskRow(
    item: com.lladlam.melox.core.download.MeloXActiveDownload,
    paused: Boolean,
    downloads: MeloXDownloadStore,
) {
    val progress = item.fractionCompleted?.let { "${(it * 100).toInt()}%" }
        ?: stringResource(R.string.library_preparing)
    val speed = if (paused) "" else " · ${formatDownloadSpeed(item.bytesPerSecond)}"
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!item.song.artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = thumbnailArtwork(item.song.artworkUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.padding(end = 12.dp).size(48.dp).clip(RoundedCornerShape(9.dp)),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(item.song.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(
                    "$progress$speed · ${item.quality.displayLabel()}",
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .65f),
                    fontSize = 13.sp,
                )
            }
        }
        MeloXThinProgressBar(
            fraction = item.fractionCompleted,
            paused = paused,
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = {
                if (paused) downloads.resume(item.song.id) else downloads.pause(item.song.id)
            }) {
                Text(stringResource(if (paused) R.string.action_resume else R.string.action_pause))
            }
            TextButton(onClick = { downloads.cancel(item.song.id) }) {
                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun DownloadNavigationCard(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp).heightIn(min = 66.dp)
  .meloXContentSurface(
      shape = MeloXShapes.card,
      surfaceColor = MaterialTheme.colorScheme.onBackground.copy(alpha = .055f),
  )
  .clickable(onClick = onClick)
  .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
  Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
  Text(subtitle, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .48f), fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
        }
        MeloXActionIcon("›", Modifier.size(18.dp), MaterialTheme.colorScheme.onBackground.copy(alpha = .42f))
    }
}

@Composable
private fun DownloadsSubpageHeader(title: String, onBack: () -> Unit) {
    MeloXIosTopBar(
        title = title,
        contentPadding = PaddingValues(horizontal = 0.dp),
        titleStyle = MeloXTypography.title2,
        navigation = {
            // 下载页的二级导航与资料库其它二级页共用 Glasmio 返回按钮。
            // MeloXInlineIconButton 内部已经统一了按钮尺寸和上移量。
            MeloXInlineIconButton(onClick = onBack) {
                MeloXSymbolIcon(
                    MeloXSymbol.ChevronLeft,
                    Modifier.size(28.dp),
                    MaterialTheme.colorScheme.onBackground,
                    iconSize = 24.sp,
                )
            }
        },
    )
}

private fun formatDownloadSpeed(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1024L * 1024L -> "%.1f MB/s".format(bytesPerSecond / (1024.0 * 1024.0))
    bytesPerSecond >= 1024L -> "%.0f KB/s".format(bytesPerSecond / 1024.0)
    bytesPerSecond > 0L -> "$bytesPerSecond B/s"
    else -> "0 KB/s"
}

@Composable
private fun MeloXLibraryLoginUnavailable(
    onLogin: (() -> Unit)?,
    source: MusicSource,
    forcedPageName: String? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // ⚠ 稳定值：可见式 `statusBarsPadding()` 在沉浸切换时会 0↔真实高度跳。
            .padding(top = rememberMeloXStableStatusBarHeight())
            .padding(horizontal = 20.dp),
    ) {
        MeloXIosTopBar(
            title = stringResource(R.string.tab_library),
            contentPadding = PaddingValues(horizontal = 0.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.library_login_required), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (source == MusicSource.Netease) {
                        stringResource(R.string.library_login_netease_body)
                    } else {
                        "请先在设置中登录 ${source.displayName}，登录后可读取该平台提供的音乐库内容。"
                    },
                    modifier = Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.50f),
                    textAlign = TextAlign.Center,
                )
                if (onLogin != null) {
                    MeloXGlassButton(
                        onClick = onLogin,
                        modifier = Modifier.padding(top = 18.dp),
                        style = MeloXGlassButtonStyle.BorderedProminent,
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(
                            if (source == MusicSource.Netease) stringResource(R.string.app_login_netease) else "前往登录 ${source.displayName}",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SonifyLibraryOverview(
    selected: MeloXLibraryPage,
    onSelected: (MeloXLibraryPage) -> Unit,
    source: MusicSource,
    forcedPageName: String? = null,
    likedCount: Int?,
    playlistCount: Int?,
    albumCount: Int?,
    artistCount: Int?,
    recentCount: Int?,
) {
    val pickerContext = LocalContext.current.applicationContext
    val pageProvider = remember(source, pickerContext) {
        if (source == MusicSource.Netease) null
        else runCatching { MeloXMusicProviders.create(pickerContext).require(source) }.getOrNull()
    }
    val pages = MeloXLibraryPage.entries.filter { it.isEnabled(source, pageProvider) || it.name == forcedPageName }
    val counts = mapOf(
        MeloXLibraryPage.Songs to likedCount,
        MeloXLibraryPage.Playlists to playlistCount,
        MeloXLibraryPage.Albums to albumCount,
        MeloXLibraryPage.Artists to artistCount,
        MeloXLibraryPage.History to recentCount,
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(pages, key = { "sonify-library-${it.name}" }) { page ->
            val active = page == selected
            Column(
                modifier = Modifier
                    .width(148.dp)
                    .height(104.dp)
                    .background(
                        if (active) MaterialTheme.colorScheme.primary.copy(alpha = .20f)
                        else MaterialTheme.colorScheme.surface.copy(alpha = .10f),
                        RoundedCornerShape(22.dp),
                    )
                    .clickable { onSelected(page) }
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(page.titleRes),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                counts[page]?.let { count ->
                    Text("$count 首", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f))
                }
            }
        }
    }
}

@Composable
private fun MeloXLibrarySegmentedPicker(
    selected: MeloXLibraryPage,
    onSelected: (MeloXLibraryPage) -> Unit,
    source: MusicSource,
    forcedPageName: String? = null,
    modifier: Modifier = Modifier,
) {
    val pickerContext = LocalContext.current.applicationContext
    val pageProvider = remember(source, pickerContext) {
        if (source == MusicSource.Netease) {
            null
        } else {
            runCatching { MeloXMusicProviders.create(pickerContext).require(source) }.getOrNull()
        }
    }
    val pages = MeloXLibraryPage.entries.filter { it.isEnabled(source, pageProvider) || it.name == forcedPageName }
    val panelShape = MeloXShapes.compact
    val lensShape = RoundedCornerShape(15.dp)
    val panelBackdrop = rememberLayerBackdrop()
    val dark = isMeloXDarkTheme()
    val selectedIndex = pages.indexOf(selected).coerceAtLeast(0)
    val lensPosition by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(
            dampingRatio = 1f,
            stiffness = 460f,
            visibilityThreshold = 0.001f,
        ),
        label = "library-segment-lens-position",
    )
    val panelTint = MaterialTheme.colorScheme.surface.copy(alpha = 0.10f)
    val panelSurface = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.055f)
    val selectionTint = if (dark) {
        Color.White.copy(alpha = 0.22f)
    } else {
        Color.White.copy(alpha = 0.72f)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp),
    ) {
        // port/glasmio：分段条底板换成 Glasmio 原生材质。
        // 🔴🔴 2026-11-15 晚（闪退根治）：**不能**采样 `LocalGlasmioBackdrop.current`
        //   （= App 级 glasmioChromeBackdrop，MeloXApp 底层提供）—— 该背板的录制
        //   节点是**分段条的祖先**、录制内容包含整棵 App 内容树（含分段条自己）
        //   ⇒ 玻璃采样祖先录制层 ⇒ RenderNode 父链成环 ⇒ libhwui
        //   `computeTransformImpl` 无限递归栈溢出（真机闪退，logcat 实锤 500+ 帧）。
        //   官方 demo 的 App 级背板只录壁纸/纯色，绝不含 UI 树；分段条这类页面内
        //   控件必须自含局部 backdrop（下面 alpha(0f) 的隐形捕获层 + 局部
        //   panelBackdrop）或走静态容器色。这里显式 backdrop=null ⇒ 静态底色填充，
        //   无采样、无环。
        MeloXGlasmioGlassPanel(
            shape = panelShape,
            containerColor = panelSurface,
            modifier = Modifier.matchParentSize(),
            backdrop = null,
        )
        val panelWidthPx = constraints.maxWidth

        Row(
            modifier = Modifier
                .fillMaxSize()
                .alpha(0f)
                .layerBackdrop(panelBackdrop)
                .meloXLiquidBottomBar(
                    shape = panelShape,
                    tint = panelTint,
                    surfaceColor = panelSurface,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            pages.forEach { page ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(page.titleRes), fontSize = 13.sp)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth(1f / pages.size)
                .fillMaxHeight()
                .offset {
                    IntOffset(
                        x = (lensPosition * panelWidthPx / pages.size).roundToInt(),
                        y = 0,
                    )
                }
                .padding(horizontal = 1.dp, vertical = 1.dp)
                .meloXLiquidTabSelection(
                    shape = lensShape,
                    selected = true,
                    tint = selectionTint,
                    panelBackdrop = panelBackdrop,
                ),
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            pages.forEach { page ->
                val isSelected = page == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelected(page) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(page.titleRes),
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }
    }
}

@Composable
private fun MeloXLibrarySongsPage(
    songs: List<SearchSong>,
    onPlay: (SearchSong) -> Unit,
    onPlayAll: () -> Unit,
    onHeartMode: (() -> Unit)? = null,
    // 🔴 2026-11-16（用户：「音乐库上半区固定，不能被上滑」）：头部（大标题/分段条/
    //   搜索框）改为**列表头部 item**，随内容一起滚走（官方 glasmio 结构）。
    header: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = null,
) {
    if (songs.isEmpty()) {
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = MeloXBottomContentClearance),
        ) {
            header?.invoke(this)
            item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.library_no_songs),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
                        fontSize = 17.sp,
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = MeloXBottomContentClearance),
    ) {
        header?.invoke(this)
        item {
            MeloXPlayAllRow(onPlayAll)
            onHeartMode?.let { action ->
                Row(
                    Modifier.fillMaxWidth().height(52.dp).clickable(onClick = action).padding(start = 20.dp, end = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    HeartPulseVectorIcon(
                        modifier = Modifier.size(22.dp),
                        color = Color(0xFFFF3B30),
                        contentDescription = "心动模式",
                    )
                    Text("心动模式", fontSize = 17.sp, color = MaterialTheme.colorScheme.onBackground)
                }
            }
            MeloXInsetDivider(leading = 68.dp)
        }
        items(songs, key = { it.id }) { song ->
            MeloXLibraryTrackRow(song = song, onClick = { onPlay(song) })
            MeloXInsetDivider(leading = 68.dp)
        }
    }
}

@Composable
private fun MeloXPlayAllRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MeloXSymbolIcon(
            symbol = MeloXSymbol.Play,
            modifier = Modifier.size(28.dp),
            color = Color(0xFFFF3147),
            variant = MeloXSymbolVariant.Fill,
            iconSize = 28.sp,
        )
        Text(
            text = stringResource(R.string.library_play_all),
            fontSize = 17.sp,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun MeloXLibraryTrackRow(
    song: SearchSong,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp)
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = thumbnailArtwork(song.artworkUrl),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(6.dp)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = song.name,
                fontSize = 17.sp,
                lineHeight = 21.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = song.artists,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.46f),
            )
        }
        if (song.durationMs > 0L) {
            Text(
                text = formatDuration(song.durationMs),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.46f),
            )
        }
    }
}

private data class MeloXLibraryCoverRow(
    val key: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
)

@Composable
private fun MeloXLibraryCoverListPage(
    rows: List<MeloXLibraryCoverRow>,
    @androidx.annotation.StringRes emptyRes: Int,
    onClick: (Int) -> Unit,
    // 🔴 2026-11-16（用户：「音乐库上半区固定，不能被上滑」）：头部随列表滚走。
    header: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = null,
) {
    if (rows.isEmpty()) {
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = MeloXBottomContentClearance),
        ) {
            header?.invoke(this)
            item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(emptyRes),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
                        fontSize = 17.sp,
                    )
                }
            }
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = MeloXBottomContentClearance),
    ) {
        header?.invoke(this)
        items(rows.size, key = { index -> "$index:${rows[index].key}" }) { index ->
            val row = rows[index]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .clickable { onClick(index) }
                    .padding(horizontal = 18.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = thumbnailArtwork(row.artworkUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(
                        row.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (row.subtitle.isNotBlank()) {
                        Text(
                            row.subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.46f),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun MeloXProviderArtistDetailScreen(
    artist: MusicArtistSummary,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val capability = remember(artist.id.sourceId) {
        MeloXMusicProviders.create(context)[artist.id.sourceId] as? ArtistCapability
    }
    var songs by rememberRetainedPageState(artist.id) { mutableStateOf<List<SearchSong>>(emptyList()) }
    var loading by remember(artist.id) { mutableStateOf(songs.isEmpty()) }
    var errorMessage by remember(artist.id) { mutableStateOf<String?>(null) }
    var refreshVersion by rememberSaveable(artist.id) { mutableStateOf(0) }
    var loaded by rememberRetainedPageState(artist.id, refreshVersion) { mutableStateOf(false) }
    LaunchedEffect(artist.id, refreshVersion) {
        if (loaded) { loading = false; return@LaunchedEffect }
        loading = true
        val reader = capability
        if (reader == null) {
            loading = false
            errorMessage = context.getString(R.string.library_capability_missing, artist.id.sourceId.displayName)
            return@LaunchedEffect
        }
        runCatching {
            withContext(Dispatchers.IO) {
                reader.loadAllArtistTracks(artist).tracks.map(MeloXLegacyUiBridge::track)
            }
        }.onSuccess {
            songs = it
            loaded = true
            errorMessage = null
        }.onFailure { failure ->
            errorMessage = failure.message
        }
        loading = false
    }
    if (!loading && errorMessage == null) {
        SharedTransitionLayout(Modifier.fillMaxSize()) {
            AnimatedVisibility(visible = true) {
                MeloXUnifiedSongListDetailScreen(
                    playlist = NeteasePlaylistSummary(
                        id = artist.id.hashCode().toLong(),
                        name = artist.name,
                        coverUrl = artist.artworkUrl,
                        trackCount = songs.size,
                        creatorName = artist.id.sourceId.displayName,
                        description = artist.description,
                    ),
                    songs = songs,
                    onBack = onBack,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this,
                    source = artist.id.sourceId.builtIn,
                    onRefresh = { refreshVersion++ },
                )
            }
        }
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        MeloXIosTopBar(
            title = artist.name,
            contentPadding = PaddingValues(horizontal = 0.dp),
            titleStyle = MeloXTypography.title2,
            navigation = {
                // 错误态也使用资料库统一的 Glasmio 二级顶栏。
                MeloXInlineIconButton(onClick = onBack) {
                    MeloXSymbolIcon(
                        MeloXSymbol.ChevronLeft,
                        Modifier.size(28.dp),
                        MaterialTheme.colorScheme.onBackground,
                        iconSize = 24.sp,
                    )
                }
            },
        )
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(errorMessage.orEmpty(), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f))
                Text(stringResource(R.string.account_retry), Modifier.clickable { refreshVersion++ }.padding(12.dp))
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MeloXLibraryPlaylistsPage(
    playlists: List<NeteasePlaylistSummary>,
    localRecommendations: List<com.lladlam.melox.core.music.model.MusicTrack> = emptyList(),
    onLocalRecommendationsClick: () -> Unit = {},
    onPlaylistClick: (NeteasePlaylistSummary) -> Unit,
    // ★ 收藏的歌单无法删除（2026-10-06 用户报障）：原先本列表行的删除/取消订阅入口
    //   **完全缺失**（只有 clickable 进详情页），而详情页的「更多」浮层里才有取消订阅
    //   ⇒ 用户在收藏列表里根本无从删起。现在给每行加左滑删除，与歌曲行的滑动删除
    //   同一套交互（MeloXSwipeActionRow + Trash），由调用方真正调 API 并刷新列表。
    onRemovePlaylist: (NeteasePlaylistSummary) -> Unit,
    canRemovePlaylist: (NeteasePlaylistSummary) -> Boolean,
    listState: LazyListState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    // 🔴 2026-11-16（用户：「音乐库上半区固定，不能被上滑」）：头部随列表滚走。
    header: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = null,
) {
    if (playlists.isEmpty()) {
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = MeloXBottomContentClearance),
        ) {
            header?.invoke(this)
            item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.library_no_playlists),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
                        fontSize = 17.sp,
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        // 触顶/触底橡胶回弹触感。
        modifier = Modifier.fillMaxSize().meloXEdgeOverscrollHaptic(listState),
        contentPadding = PaddingValues(bottom = MeloXBottomContentClearance),
    ) {
        header?.invoke(this)
        if (localRecommendations.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().height(66.dp).clickable(onClick = onLocalRecommendationsClick).padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AsyncImage(thumbnailArtwork(localRecommendations.firstOrNull()?.artworkUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_for_you_melox), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("本地算法 · ${localRecommendations.size} 首 · 只读", fontSize = 12.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .48f))
                    }
                    MeloXActionIcon("›", Modifier.size(18.dp), MaterialTheme.colorScheme.onBackground.copy(alpha = .4f))
                }
                MeloXInsetDivider(leading = 74.dp)
            }
        }
        item {
            Text(
                text = stringResource(R.string.library_page_playlists),
                modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 6.dp),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.50f),
            )
        }
        items(playlists, key = { it.id }) { playlist ->
            // ★ 左滑露出「删除歌单」（与歌曲行的滑动删除同一套交互）。
            //   收藏列表原本没有任何删除入口，这是「收藏的歌单无法删除」的根因。
            //   系统歌单「我喜欢的音乐」不给入口 —— 网易云不允许删除/取关它，
            //   给了也是点了没反应（2026-10-07）。
            val removable = canRemovePlaylist(playlist)
            MeloXSwipeActionRow(
                startActions = emptyList(),
                endActions = if (removable) {
                    listOf(
                        MeloXSwipeAction(
                            label = "删除歌单",
                            symbol = MeloXSymbol.Trash,
                            color = Color(0xFFFF3B30),
                            onInvoke = { onRemovePlaylist(playlist) },
                        ),
                    )
                } else {
                    emptyList()
                },
                onClick = { onPlaylistClick(playlist) },
                onLongClick = null,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                        .padding(start = 18.dp, end = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val sharedArtworkModifier = with(sharedTransitionScope) {
                        Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState(
                                key = playlistArtworkSharedKey(playlist.id),
                            ),
                            animatedVisibilityScope = animatedVisibilityScope,
                            // ⚠ 必须显式传：默认是渐近弹簧，会「追动靶」并在整页滑入结束的瞬间被硬切
                            //   补齐 —— 用户报的「最后一帧横移调整位置」。见 [MeloXPageBoundsTransform]。
                            boundsTransform = MeloXPageBoundsTransform,
                            // The cover itself must stay in the shared overlay for
                            // the row -> detail flight. The detail screen clips
                            // its settled cover; only the transition uses this
                            // elevated layer.
                            renderInOverlayDuringTransition = true,
                            zIndexInOverlay = 1f,
                        )
                    }

                    AsyncImage(
                        model = thumbnailArtwork(playlist.coverUrl),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = sharedArtworkModifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(6.dp)),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            playlist.name,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${playlist.trackCount} 首歌曲",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
                        )
                    }
                    MeloXActionIcon(
                        "›",
                        Modifier.size(18.dp),
                        MaterialTheme.colorScheme.onBackground.copy(alpha = 0.40f),
                    )
                }
            }
            MeloXInsetDivider(leading = 84.dp)
        }
    }
}

@Composable
private fun LocalRecommendationPlaylistScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    // readRecommendedTracks() 是 JSON 反序列化重活，别直接写在组合体里
    // （每次重组都会跑，且在主线程）→ 用 produceState 异步加载。
    val tracks by produceState(initialValue = emptyList<MusicTrack>(), context) {
        value = withContext(Dispatchers.IO) {
            runCatching { LocalRecommendationStore.readRecommendedTracks(context) }.getOrDefault(emptyList())
        }
    }
    // ⚠ 稳定值：可见式 `statusBarsPadding()` 在沉浸切换时会 0↔真实高度跳。
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = rememberMeloXStableStatusBarHeight()),
    ) {
        MeloXPlaylistToolbar(
            foreground = MaterialTheme.colorScheme.onBackground,
            onBack = onBack,
            showMore = false,
            onMore = {},
        )
        Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
            Text(stringResource(R.string.home_for_you_melox), fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("本地规则与轻量模型生成 · 只读内部歌单 · ${tracks.size} 首", modifier = Modifier.padding(top = 5.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .54f))
        }
        if (tracks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无达到相似度阈值的推荐歌曲\n请继续播放、收藏或完成歌曲后重新分析", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .55f))
            }
            return
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = MeloXBottomContentClearance)) {
            itemsIndexed(tracks, key = { _, track -> "local-recommendation-${track.id.sourceId.value}-${track.id.value}" }) { index, track ->
                Row(Modifier.fillMaxWidth().clickable { ProviderPlaybackCommands.playQueue(context, tracks, track.id) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${index + 1}", Modifier.width(38.dp), color = MaterialTheme.colorScheme.onBackground.copy(alpha = .45f), textAlign = TextAlign.Center)
                    AsyncImage(thumbnailArtwork(track.artworkUrl), null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text("${track.artistText} · ${track.id.sourceId.displayName}", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .5f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MeloXInsetDivider(leading: androidx.compose.ui.unit.Dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = leading, end = 18.dp),
        thickness = 0.6.dp,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
    )
}

/** Canonical playlist detail used by Library, Home, Explore, Search and account entry points. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun MeloXUnifiedSongListDetailScreen(
    playlist: NeteasePlaylistSummary,
    songs: List<SearchSong>,
    onBack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    artworkSharedKey: String? = null,
    source: MusicSource? = null,
    onRefresh: (() -> Unit)? = null,
    // 2026-12-16：AM 外观资料库的「点封面 → 详情页」卡片展开（见 MeloXUnifiedPlaylistDetailScreen 同名参数）。
    cardExpandCorner: Dp? = null,
    cardExpandProgress: () -> Float = { 1f },
    cardExpandStartBounds: Rect? = null,
    onExpandArtworkReady: (() -> Unit)? = null,
    // 降级路径（返回时封面已滚出可见区）开关，透传给详情页，见其同名参数说明。
    onExpandFallbackChanged: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    val client = remember(context) {
        NeteaseLibraryClient(cookieProvider = { NeteaseSessionStore.readCookie(context) }, context = context.applicationContext)
    }
    val content: @Composable (SharedTransitionScope, AnimatedVisibilityScope) -> Unit = { shared, visibility ->
      MeloXPlaylistDetailScreen(
        initialPlaylist = playlist,
        client = client,
        onBack = onBack,
        sharedTransitionScope = shared,
        animatedVisibilityScope = visibility,
        onModalVisibilityChanged = {},
        providedSongs = songs,
        providedSource = source,
        onRefreshProvidedSongs = onRefresh,
        artworkSharedKey = artworkSharedKey,
        cardExpandCorner = cardExpandCorner,
        cardExpandProgress = cardExpandProgress,
        cardExpandStartBounds = cardExpandStartBounds,
        onExpandArtworkReady = onExpandArtworkReady,
        onExpandFallbackChanged = onExpandFallbackChanged,
    )
    }
    if (!LocalMeloXListDetail.current && sharedTransitionScope != null && animatedVisibilityScope != null) {
        content(sharedTransitionScope, animatedVisibilityScope)
    } else {
        SharedTransitionLayout(Modifier.fillMaxSize()) {
            AnimatedVisibility(visible = true) { content(this@SharedTransitionLayout, this) }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun MeloXUnifiedPlaylistDetailScreen(
    playlist: NeteasePlaylistSummary,
    onBack: () -> Unit,
    onModalVisibilityChanged: (Boolean) -> Unit = {},
    // 入口页（首页/发现页/搜索）若要把列表卡片封面一镜到底地接到详情 hero，
    // 就把自己顶层 SharedTransitionLayout 的作用域与配对 key 传进来；
    // 不传则保持「自建作用域 + 淡入」的原有行为。
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    artworkSharedKey: String? = null,
    // 首页「卡片展开成全屏」：非 null 时详情根自己按 graphicsLayer 从卡片矩形放大到整屏。
    // 只有首页 host 会传，其余入口保持 null ⇒ 老行为。
    cardExpandCorner: Dp? = null,
    // 展开进度 0→1（首页 host 的 animateFloatAsState）。只在 layer 更新阶段被读取，不参与组合。
    cardExpandProgress: () -> Float = { 1f },
    // 源卡封面的屏幕矩形（root 坐标）：展开动画的起点。
    cardExpandStartBounds: Rect? = null,
    // hero 封面位图就绪回调（首页「卡片展开」入口）：透传给详情页，见其同名参数说明。
    onExpandArtworkReady: (() -> Unit)? = null,
    // 降级路径（返回时封面已滚出可见区）开关，透传给详情页，见其同名参数说明。
    onExpandFallbackChanged: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    val client = remember(context) {    NeteaseLibraryClient(cookieProvider = { NeteaseSessionStore.readCookie(context) }, context = context.applicationContext)
    }
    if (!LocalMeloXListDetail.current && sharedTransitionScope != null && animatedVisibilityScope != null) {
        MeloXPlaylistDetailScreen(
            initialPlaylist = playlist,
            client = client,
            onBack = onBack,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            onModalVisibilityChanged = onModalVisibilityChanged,
            artworkSharedKey = artworkSharedKey,
            cardExpandCorner = cardExpandCorner,
            cardExpandProgress = cardExpandProgress,
            cardExpandStartBounds = cardExpandStartBounds,
            onExpandArtworkReady = onExpandArtworkReady,
        onExpandFallbackChanged = onExpandFallbackChanged,
        )
    } else {
        SharedTransitionLayout(Modifier.fillMaxSize()) {
            AnimatedVisibility(visible = true) {
                MeloXPlaylistDetailScreen(
                    initialPlaylist = playlist,
                    client = client,
                    onBack = onBack,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this,
                    onModalVisibilityChanged = onModalVisibilityChanged,
                    artworkSharedKey = artworkSharedKey,
                    cardExpandCorner = cardExpandCorner,
                    cardExpandProgress = cardExpandProgress,
                    cardExpandStartBounds = cardExpandStartBounds,
                    onExpandArtworkReady = onExpandArtworkReady,
        onExpandFallbackChanged = onExpandFallbackChanged,
                )
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun MeloXUnifiedAlbumDetailScreen(
    albumId: Long,
    onBack: () -> Unit,
    onModalVisibilityChanged: (Boolean) -> Unit = {},
    // 2026-12-16：AM 外观资料库「收藏专辑」列表的卡片展开（见 MeloXUnifiedPlaylistDetailScreen）。
    cardExpandCorner: Dp? = null,
    cardExpandProgress: () -> Float = { 1f },
    cardExpandStartBounds: Rect? = null,
    onExpandArtworkReady: (() -> Unit)? = null,
    // 降级路径（返回时封面已滚出可见区）开关，透传给详情页，见其同名参数说明。
    onExpandFallbackChanged: ((Boolean) -> Unit)? = null,
) {
    val placeholder = remember(albumId) {
        NeteasePlaylistSummary(
            id = albumId,
            name = "专辑",
            coverUrl = null,
            trackCount = 0,
            creatorName = "网易云音乐",
        )
    }
    val context = LocalContext.current.applicationContext
    val client = remember(context) {
        NeteaseLibraryClient(cookieProvider = { NeteaseSessionStore.readCookie(context) }, context = context.applicationContext)
    }
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = true) {
            MeloXPlaylistDetailScreen(
                initialPlaylist = placeholder,
                client = client,
                onBack = onBack,
                sharedTransitionScope = this@SharedTransitionLayout,
                animatedVisibilityScope = this,
                onModalVisibilityChanged = onModalVisibilityChanged,
                albumId = albumId,
                cardExpandCorner = cardExpandCorner,
                cardExpandProgress = cardExpandProgress,
                cardExpandStartBounds = cardExpandStartBounds,
                onExpandArtworkReady = onExpandArtworkReady,
        onExpandFallbackChanged = onExpandFallbackChanged,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun MeloXUnifiedProviderAlbumDetailScreen(
    album: MusicAlbumSummary,
    onBack: () -> Unit,
    // 与 MeloXUnifiedPlaylistDetailScreen 同款：入口页（搜索页等）若要把结果卡片
    // 封面一镜到底接到详情 hero，就把自己顶层的 SharedTransitionLayout 作用域与
    // 配对 key 传进来；不传则维持「自建作用域 + 淡入」。
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    artworkSharedKey: String? = null,
) {
    val legacyId = remember(album.id) {
        album.id.toString().hashCode().toLong().let { value -> if (value >= 0L) -value - 1L else value }
    }
    val placeholder = remember(album, legacyId) {
        NeteasePlaylistSummary(
            id = legacyId,
            name = album.title,
            coverUrl = album.artworkUrl,
            trackCount = album.trackCount?.toInt() ?: 0,
            creatorName = album.artists.joinToString(" / ") { it.name },
        )
    }
    val context = LocalContext.current.applicationContext
    val client = remember(context) {
        NeteaseLibraryClient(cookieProvider = { NeteaseSessionStore.readCookie(context) }, context = context.applicationContext)
    }
    if (!LocalMeloXListDetail.current && sharedTransitionScope != null && animatedVisibilityScope != null) {
        MeloXPlaylistDetailScreen(
            initialPlaylist = placeholder,
            client = client,
            onBack = onBack,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            onModalVisibilityChanged = {},
            providerAlbum = album,
            artworkSharedKey = artworkSharedKey,
        )
    } else {
        SharedTransitionLayout(Modifier.fillMaxSize()) {
            AnimatedVisibility(visible = true) {
                MeloXPlaylistDetailScreen(
                    initialPlaylist = placeholder,
                    client = client,
                    onBack = onBack,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this,
                    onModalVisibilityChanged = {},
                    providerAlbum = album,
                    artworkSharedKey = artworkSharedKey,
                )
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MeloXPlaylistDetailScreen(
    initialPlaylist: NeteasePlaylistSummary,
    client: NeteaseLibraryClient,
    onBack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onModalVisibilityChanged: (Boolean) -> Unit,
    onSongLikeChanged: (SearchSong, Boolean) -> Unit = { _, _ -> },
    // ★ 取消收藏成功后回调，让资料库列表刷新（该歌单应从收藏列表消失）。
    onLibraryChanged: () -> Unit = {},
    albumId: Long? = null,
    providerAlbum: MusicAlbumSummary? = null,
    providedSongs: List<SearchSong>? = null,
    providedSource: MusicSource? = null,
    onRefreshProvidedSongs: (() -> Unit)? = null,
    /**
     * 网易云系统歌单「我喜欢的音乐」的 id（来自资料库快照 `likedPlaylistId`）。
     * 它既不能删除也不能取消订阅，详情页据此隐藏收藏按钮。（2026-10-07）
     */
    likedPlaylistId: Long? = null,
    // 由入口页（首页/发现页/搜索）指定的共享元素 key，用于把列表卡片
    // 的封面一镜到底地 morph 到详情 hero。null 时退回本页默认 key。
    artworkSharedKey: String? = null,
    /**
     * **「卡片展开成全屏」入口（首页专属，2026-11-08）**：非 null 时，本页根容器
     * 不再是「从右侧滑入的一页」，而是**自己用 `graphicsLayer` 从卡片矩形放大到整屏**。
     *
     * 传入值只是**起始圆角 + 启用开关**（常量，例如 14dp）；动画中的实时圆角由
     * [cardExpandProgress] 提供、在 layer 更新阶段读取 —— 本页不会因为圆角每帧重组。
     *
     * **圆角三段（用户 2026-11-08 定，按 `cardExpandProgress` 的 e 判）**：
     * ① e ∈ [0, ½)：本值（元素原本的圆角）线性放大到**系统屏幕圆角**（`rememberMeloXDisplayCornerPx`）；
     * ② e ∈ [½, 1)：保持系统屏幕圆角继续展开；
     * ③ e == 1：铺平动画结束那一帧**立即直角**（0，无过渡、无延迟），停留期恒定。
     *
     * 默认 null ⇒ 本页行为与改动前逐像素一致（资料库/搜索/发现/独立 Activity 全走老路径）。
     */
    cardExpandCorner: Dp? = null,
    /**
     * 展开进度 0→1（首页 host 的 `animateFloatAsState`，与 `meloXPageCornerSpec()`
     * 同一条 tween）。**只在 `graphicsLayer` 的 block 里读**，不参与组合。
     */
    cardExpandProgress: () -> Float = { 1f },
    /**
     * 源卡封面在 root 坐标系里的矩形 —— 展开动画的起点。
     * 与 [cardExpandCorner] 同时非 null 才会启用整页 morph。
     */
    cardExpandStartBounds: Rect? = null,
    /**
     * hero 封面位图就绪的回调（首页「卡片展开」入口用）。
     * 详情页把它转给 hero 的 `AsyncImage`：加载成功/失败都会回调一次，
     * host 收到之后才让 [cardExpandProgress] 从 0 开始走 —— 否则开头几帧窗口里是占位灰块。
     */
    onExpandArtworkReady: (() -> Unit)? = null,
    /**
     * 降级路径开关（2026-12-16 用户定案）：
     * 返回时**封面已经滚出可见区**，就不再做「封面收回源卡」，
     * 改走「整页缩小 → 交叉淡化 → 露出源卡」。
     * host 收到 `true` 时应当**立刻把源卡封面放出来**（否则淡化期间那块是空的，
     * 只能等动画结束才 pop 出来，用户看到的又是一次「闪」）。
     */
    onExpandFallbackChanged: ((Boolean) -> Unit)? = null,
) {
    // 🔴 2026-12-14（用户：「进入歌单页和其他有返回按钮的界面，顶部 tab 也该隐藏」）：
    //   歌单详情是**页面内组件**（首页 / 发现页 / 搜索页 / 资料库 / 分栏详情共用本函数），
    //   不进 `detailPaneState.pages`（真机日志实测 `pages=0` 时屏幕已是歌单页）⇒
    //   横屏顶部 tab 栏要靠这条计数通道才知道「有带返回键的子页」。
    //   所有入口最终都走本函数 ⇒ 挂一处即全覆盖；用计数以兼容分栏时两个详情并存。
    DisposableEffect(Unit) {
        MeloXNestedPageBus.enter()
        onDispose { MeloXNestedPageBus.exit() }
    }
    val context = LocalContext.current
    val detailWindow = rememberMeloXWindowInfo()
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val cache = remember(appContext) { NeteaseLibraryCache(appContext) }
    val accountClient = remember(appContext) {
        NeteaseSearchClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) })
    }
    val operationsClient = remember(appContext) {
        NeteaseMusicOperationsClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) }, context = appContext.applicationContext)
    }
    val albumClient = remember(appContext) {
        NeteaseCollectionDetailsClient(cookieProvider = { NeteaseSessionStore.readCookie(appContext) })
    }
    val providerAlbumCapability = remember(providerAlbum?.id?.sourceId, appContext) {
        providerAlbum?.let { backing ->
            MeloXMusicProviders.create(appContext)[backing.id.sourceId] as? AlbumCapability
        }
    }
    val providerPlaylist = initialPlaylist.providerPlaylist
    val providerSyncCandidate = remember(providerPlaylist?.id?.sourceId, initialPlaylist.isMeloXLocal, appContext) {
        providerPlaylist?.takeUnless { initialPlaylist.isMeloXLocal }?.let { backing ->
            MeloXMusicProviders.create(appContext)[backing.id.sourceId] as? PlaylistSyncCapability
        }
    }
    val providerMemberOnly = remember(providerPlaylist?.id?.sourceId, appContext) {
        providerPlaylist?.let { backing ->
            val provider = MeloXMusicProviders.create(appContext)[backing.id.sourceId]
            (provider as? PlaylistRemoveMemberCapability)?.takeIf {
                provider !is PlaylistSyncCapability && provider?.supports(MusicCapability.PlaylistRemoveMember) == true
            }
        }
    }
    val providerPlaylistCapability = remember(providerPlaylist?.id?.sourceId, initialPlaylist.isMeloXLocal, appContext) {
        providerPlaylist?.takeUnless { initialPlaylist.isMeloXLocal }?.let { backing ->
            MeloXMusicProviders.create(appContext)[backing.id.sourceId] as? PlaylistCapability
        }
    }
    // ★ 收藏/订阅第三方歌单能力（2026-12-18 接入 Spotify/AppleMusic/YouTubeMusic）。
    //   仅 provider 歌单适用（专辑收藏语义不同，仍走网易云路径）；null = 无此能力 ⇒ 不显示收藏按钮。
    val providerSubscribeCapability = remember(providerPlaylist?.id?.sourceId, appContext) {
        providerPlaylist?.let { backing ->
            MeloXMusicProviders.create(appContext)[backing.id.sourceId] as? PlaylistSubscribeCapability
        }
    }
    val isProviderPlaylist = providerPlaylist != null
    val isAlbum = albumId != null || providerAlbum != null
    val collectionSource = providerPlaylist?.id?.sourceId?.builtIn ?: providerAlbum?.id?.sourceId?.builtIn ?: providedSource
        ?: providedSongs?.firstOrNull()?.providerTrack?.id?.sourceId?.builtIn
    val collectionSourceId = providerPlaylist?.id?.sourceId ?: providerAlbum?.id?.sourceId ?:
        providedSource?.let(com.lladlam.melox.core.music.model.SourceId::fromBuiltIn)
        ?: providedSongs?.firstOrNull()?.providerTrack?.id?.sourceId
    val isProviderCollection = isProviderPlaylist || providerAlbum != null || collectionSource != null
    val canDownloadCollection = remember(collectionSourceId, initialPlaylist.isMeloXLocal) {
        initialPlaylist.isMeloXLocal || collectionSourceId == null ||
            MeloXProviderDownloadStore.canDownload(MeloXMusicProviders.create(appContext), collectionSourceId)
    }
    var detail by rememberRetainedPageState(initialPlaylist.id, collectionSourceId) { mutableStateOf<NeteasePlaylistDetail?>(null) }
    var detailLoaded by rememberRetainedPageState(initialPlaylist.id, collectionSourceId) { mutableStateOf(false) }
    val providerSync = providerSyncCandidate.takeUnless {
        (detail?.summary?.providerPlaylist ?: providerPlaylist)?.isEditable == false
    }
    var loading by remember(initialPlaylist.id) { mutableStateOf(detail == null) }
    val pagedBilibiliPlaylist = providerPlaylist?.id?.sourceId?.builtIn == MusicSource.Bilibili && providedSongs == null
    var providerPage by rememberRetainedPageState(initialPlaylist.id) { mutableStateOf(1) }
    var providerHasMore by rememberRetainedPageState(initialPlaylist.id) { mutableStateOf(false) }
    var providerLoadingMore by remember(initialPlaylist.id) { mutableStateOf(false) }
    var providerPageError by remember(initialPlaylist.id) { mutableStateOf<String?>(null) }
    var providerLoadGeneration by remember(initialPlaylist.id) { mutableStateOf(0) }
    var errorMessage by remember(initialPlaylist.id) { mutableStateOf<String?>(null) }
    var searchQuery by rememberSaveable(initialPlaylist.id) { mutableStateOf("") }
    var showPlaylistActions by remember(initialPlaylist.id) { mutableStateOf(false) }
    // 🔴 2026-12-17（用户：「给歌单页的 3 点菜单也装上 glasmio 的菜单，展开动效参考
    //   cascading menu」）：⋯ 菜单从 Material3 底部弹层换成库的 `GlasmioCascadingMenu`。
    //   菜单要「从按钮长出来」⇒ 需要按钮的**窗口矩形**（展开原点）+ 按钮自己的
    //   `GlasmioMenuAnchorState`（库的 source portal，按钮像素被吸进菜单）。
    //   两者都挂在 `MeloXPlaylistToolbar` 的那枚 ⋯ 上，此处持有、同时交给菜单侧。
    val moreMenuAnchor = rememberGlasmioMenuAnchorState()
    var moreAnchorBounds by remember(initialPlaylist.id) { mutableStateOf<Rect?>(null) }
    // 菜单首开不卡：AGSL shader 编译放到后台，在用户点 ⋯ 之前就建好
    // （与播放页歌名菜单同一口径；⛔ 不要放在点击路径上，会卡那一帧）。
    LaunchedEffect(moreMenuAnchor) {
        withContext(Dispatchers.Default) { moreMenuAnchor.prewarmShaders() }
    }
    var showBatchDownload by remember(initialPlaylist.id) { mutableStateOf(false) }
    var selectedTrackAction by rememberRetainedPageState(initialPlaylist.id) { mutableStateOf<SearchSong?>(null) }
    var showProviderRename by remember(initialPlaylist.id) { mutableStateOf(false) }
    var providerSyncTrack by remember(initialPlaylist.id) { mutableStateOf<SearchSong?>(null) }
    var providerSyncBusy by remember(initialPlaylist.id) { mutableStateOf(false) }
    var providerSyncError by remember(initialPlaylist.id) { mutableStateOf<String?>(null) }
    var isSaved by remember(initialPlaylist.id) { mutableStateOf<Boolean?>(null) }
    // ★ provider 歌单收藏态（2026-12-18）：由 PlaylistSubscribeCapability 异步查得。
    //   null = 状态未知/无能力 ⇒ 不显示收藏按钮（与网易云 isSaved 同口径）。
    var providerSaved by remember(initialPlaylist.id) { mutableStateOf<Boolean?>(null) }
    // ★ 自创歌单标记（2026-10-09）：由 userPlaylists 查询结果确定，不依赖
    //   displayed.creatorUserId —— 从列表/首页进入详情时该字段常为 null，
    //   导致自创歌单取消收藏被误判成「退订别人的歌单」，走了无效的
    //   setPlaylistSubscribed(false) ⇒ 「收藏生效了，取消删除却不行」。
    var isOwnedPlaylist by remember(initialPlaylist.id) { mutableStateOf<Boolean?>(null) }
    var currentUserId by remember(initialPlaylist.id) { mutableStateOf<Long?>(null) }
    var savingPlaylist by remember(initialPlaylist.id) { mutableStateOf(false) }
    var palette by remember(initialPlaylist.coverUrl) { mutableStateOf(MeloXDetailPalette.LightFallback) }
    // Coil can decode the hero after the detail data is already on screen. A
    // separate revision makes that event an immediate palette retry instead of
    // waiting for the URL to change or for a page recreation.
    var artworkReadyRevision by remember(initialPlaylist.id) { mutableIntStateOf(0) }
    // Apple Music keeps the playlist sort per collection, not in the temporary
    // composition state. Include the provider namespace so equal numeric IDs from
    // two services never overwrite one another, and use the same key after a
    // process restart.
    val sortPreferenceKey = remember(initialPlaylist.id, collectionSourceId) {
        meloXPlaylistSortPreferenceKey(collectionSourceId, initialPlaylist.id)
    }
    var sortMode by rememberSaveable(sortPreferenceKey) {
        mutableStateOf(
            runCatching {
                MeloXPlaylistSortMode.valueOf(
                    MeloXSettingsPreferences.string(
                        context,
                        sortPreferenceKey,
                        MeloXPlaylistSortMode.Original.name,
                    ),
                )
            }.getOrDefault(MeloXPlaylistSortMode.Original),
        )
    }

    DisposableEffect(showPlaylistActions, showBatchDownload, selectedTrackAction, showProviderRename, providerSyncTrack) {
        val visible = showProviderRename || providerSyncTrack != null ||
            showPlaylistActions || showBatchDownload || selectedTrackAction != null
        onModalVisibilityChanged(visible)
        onDispose {
            if (visible) onModalVisibilityChanged(false)
        }
    }

    suspend fun refreshSavedState() {
        if (isAlbum) return
        if (initialPlaylist.isMeloXLocal) {
            isSaved = null
            isOwnedPlaylist = false
            return
        }
        if (isProviderCollection) {
            // ★ 2026-12-18：provider 歌单若有收藏能力，则查真实收藏态；否则不显示按钮。
            isSaved = null
            if (providerPlaylist != null && providerSubscribeCapability != null) {
                runCatching {
                    providerSubscribeCapability.isPlaylistSubscribed(providerPlaylist)
                }.onSuccess { providerSaved = it }
                    .onFailure { providerSaved = null }
            } else {
                providerSaved = null
            }
            return
        }
        // ⚠ 系统歌单「我喜欢的音乐」既不能删除也不能取消订阅 —— 网易云的
        //   `/api/playlist/subscribe` 与 `/api/playlist/delete` 对它都是无效操作，
        //   此前点了毫无反应。这里直接不给按钮（isSaved = null ⇒ showSaveAction = false）。
        if (likedPlaylistId != null && initialPlaylist.id == likedPlaylistId) {
            isSaved = null
            return
        }
        val cookie = NeteaseSessionStore.readCookie(appContext)
        if (!NeteaseSessionStore.containsMusicU(cookie)) {
            isSaved = null
            return
        }
        runCatching {
            val profile = accountClient.accountProfile(cookie)
            currentUserId = profile.userId
            val playlists = withContext(Dispatchers.IO) {
                client.userPlaylistsBlocking(profile.userId)
            }
            val saved = playlists.any { it.id == initialPlaylist.id }
            // ⚠ 收藏的别人歌单也会出现在 /api/user/playlist 返回里，
            //   不能只凭「在列表里」判自创 ⇒ 必须核对创建者就是当前用户（2026-10-09）。
            //   否则收藏的别人歌单取消收藏会误走 deletePlaylist ⇒ 网易云拒绝「无权操作歌单」。
            val owned = playlists.any { it.id == initialPlaylist.id && it.creatorUserId == profile.userId }
            saved to owned
        }.onSuccess { (saved, owned) ->
            isSaved = saved
            isOwnedPlaylist = owned
        }
    }

    suspend fun refreshPlaylist() {
        detailLoaded = false
        providerLoadGeneration++
        providerHasMore = false
        providerPageError = null
        loading = true
        errorMessage = null
        if (initialPlaylist.isMeloXLocal) {
            try {
                val unified = withContext(Dispatchers.IO) {
                    MeloXUnifiedFavorites.tracks(appContext).map(MeloXLegacyUiBridge::track)
                }
                detail = NeteasePlaylistDetail(initialPlaylist.copy(trackCount = unified.size), unified)
                detailLoaded = true
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { errorMessage = context.getString(R.string.library_playlist_failed) }
            finally { loading = false }
            return
        }
        if (providedSongs != null) {
            detail = NeteasePlaylistDetail(summary = initialPlaylist, songs = providedSongs)
            detailLoaded = true
            // ⚠ 不在此清 isSaved（2026-10-06）：收藏态由**另一个** LaunchedEffect 的
            //   refreshSavedState() 异步查得。若这里写 isSaved = null，而 refreshPlaylist
            //   又后于它完成，就会把已查到的收藏态覆盖成 null ⇒ ✓ 按钮退回「＋」⇒
            //   再点是「再收藏一次」，收藏/取消收藏再也切不动（用户报的「再点一次勾应取消收藏」）。
            //   providedSongs 只提供歌曲列表，与收藏态无关，本来就不该碰它。
            loading = false
            return
        }
        if (providerAlbum != null) {
            val capability = providerAlbumCapability
            if (capability == null) {
                errorMessage = "${providerAlbum.id.sourceId.displayName} 当前不提供专辑详情能力"
                loading = false
                return
            }
            runCatching {
                withContext(Dispatchers.IO) { capability.loadAllAlbumTracks(providerAlbum) }
            }.onSuccess { album ->
                detail = NeteasePlaylistDetail(
                    summary = initialPlaylist.copy(
                        name = album.summary.title,
                        coverUrl = album.summary.artworkUrl,
                        trackCount = album.tracks.size,
                        creatorName = album.summary.artists.joinToString(" / ") { it.name },
                    ),
                    songs = album.tracks.map(MeloXLegacyUiBridge::track),
                )
            }.onFailure { errorMessage = it.message ?: "专辑加载失败" }
        } else if (albumId != null) {
            runCatching { albumClient.albumDetail(albumId) }
                .onSuccess { album ->
                    detail = NeteasePlaylistDetail(
                        summary = NeteasePlaylistSummary(
                            id = album.album.id,
                            name = album.album.name,
                            coverUrl = album.album.artworkUrl,
                            trackCount = album.songs.size,
                            creatorName = album.album.artistText,
                            description = listOfNotNull(
                                album.album.releaseDate?.let { context.getString(R.string.album_release_date_label, it) },
                                album.description,
                            ).joinToString("\n").takeIf(String::isNotBlank),
                        ),
                        songs = album.songs,
                    )
                    isSaved = album.subscribed
                }
                .onFailure { errorMessage = it.message ?: "专辑加载失败" }
        } else if (providerPlaylist != null) {
            val capability = providerPlaylistCapability
            if (capability == null) {
                errorMessage = "${providerPlaylist.id.sourceId.displayName} 当前不提供歌单详情能力"
                loading = false
                return
            }
            runCatching {
                withContext(Dispatchers.IO) {
                    if (pagedBilibiliPlaylist) capability.playlistDetail(providerPlaylist, page = 1, pageSize = 20)
                    else capability.loadAllPlaylistTracks(providerPlaylist, pageSize = 200)
                }
            }.onSuccess { providerDetail ->
                detail = MeloXLegacyUiBridge.playlistDetail(providerDetail)
                if (pagedBilibiliPlaylist) {
                    providerPage = 1
                    providerHasMore = providerDetail.hasMore ?: (providerDetail.tracks.size.toLong() < (providerDetail.total ?: 0L))
                }
            }.onFailure { errorMessage = it.message ?: "歌单加载失败" }
        } else {
            // Render the summary + first 100 tracks as soon as playlist/detail
            // returns, then fill the remaining track ids in parallel. Large
            // playlists used to keep the spinner until every 100-id batch
            // finished serially.
            val fast = runCatching {
                withContext(Dispatchers.IO) { client.playlistDetailFastBlocking(initialPlaylist.id) }
            }.getOrNull()
            if (fast != null) {
                detail = fast
                loading = false
            }
            runCatching { client.playlistDetail(initialPlaylist.id) }
                .onSuccess { fresh ->
                    // 同一道护栏：补齐失败的 id 不许把歌从列表里抹掉（见 [reconcilePlaylistDetail]）。
                    val trusted = reconcilePlaylistDetail(fresh, cache.loadPlaylistDetail(initialPlaylist.id))
                    detail = trusted
                    cache.savePlaylistDetail(initialPlaylist.id, trusted)
                }
                .onFailure { errorMessage = it.message ?: "歌单加载失败" }
        }
        detailLoaded = detail != null && errorMessage == null
        loading = false
    }

    suspend fun loadNextProviderPage() {
        val playlist = providerPlaylist ?: return
        val capability = providerPlaylistCapability ?: return
        if (!pagedBilibiliPlaylist || loading || providerLoadingMore || !providerHasMore) return
        val generation = providerLoadGeneration
        providerLoadingMore = true
        providerPageError = null
        try {
            val nextPage = providerPage + 1
            val next = withContext(Dispatchers.IO) { capability.playlistDetail(playlist, page = nextPage, pageSize = 20) }
            if (generation != providerLoadGeneration) return
            val mapped = MeloXLegacyUiBridge.playlistDetail(next)
            val merged = (detail?.songs.orEmpty() + mapped.songs).distinctBy { it.id }
            detail = mapped.copy(songs = merged)
            providerPage = nextPage
            providerHasMore = next.hasMore ?: next.tracks.isNotEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (generation == providerLoadGeneration) providerPageError = error.message ?: "下一页加载失败"
        } finally {
            providerLoadingMore = false
        }
    }

    val favoritesRevision = if (initialPlaylist.isMeloXLocal) MeloXUnifiedFavorites.revision else null
    LaunchedEffect(initialPlaylist.id, providerPlaylist?.id, providedSongs, favoritesRevision) {
        if (initialPlaylist.isMeloXLocal) {
            refreshPlaylist()
            return@LaunchedEffect
        }
        // Supplied lists (daily recommendations, charts, radar) are already loaded.
        // Their synthetic IDs have no disk cache and must never pass through the
        // process-wide network refresh gate: it suppresses the second open/restore.
        if (providedSongs != null) {
            // ⚠ 2026-10-18：外部已提供歌曲（每日推荐/热歌榜/私人雷达等一次性列表）必须
            //   直接采用，不走缓存/冷启动刷新。两个原因：
            //   ① 这里的 playlist 是「假歌单」（id 为负，由标题哈希生成），远端没有
            //      详情可拉；
            //   ② `refreshedPlaylists` 是进程内静态 Set——同 id 第二次进入时
            //      beginPlaylistColdStartRefresh 直接返回 false ⇒ refreshPlaylist
            //      不被调用 ⇒ loading 永远停在 true ⇒ 一直转圈（用户报「歌曲加载不出来」）。
            detail = NeteasePlaylistDetail(summary = initialPlaylist, songs = providedSongs)
            loading = false
        } else if (isAlbum || providerPlaylist != null) {
            if (detail == null || !detailLoaded) refreshPlaylist()
        } else {
            if (detail == null) cache.loadPlaylistDetail(initialPlaylist.id)?.let {
                detail = it
                detailLoaded = true
            }
            loading = detail == null
            if (detail == null || !detailLoaded || NeteaseLibraryCache.beginPlaylistColdStartRefresh(initialPlaylist.id, cache.cacheDir)) {
                refreshPlaylist()
            }
        }
    }

    LaunchedEffect(initialPlaylist.id, isProviderPlaylist) {
        refreshSavedState()
    }

    val displayed = detail?.summary ?: initialPlaylist
    suspend fun removeProviderPlaylistSong(sync: PlaylistSyncCapability, playlist: MusicPlaylistSummary, song: SearchSong) {
        if (sync is PlaylistRemoveMemberCapability && (song.playlistMemberId != null || !sync.allowsUniqueTrackRemovalWithoutMembers)) {
            sync.removePlaylistMember(playlist, requireNotNull(song.playlistMemberId))
        } else {
            sync.removeTrackFromPlaylist(requireNotNull(song.providerTrack), playlist)
        }
    }
    // 只有网易云本源歌单才可能走服务端「云端随机」；专辑/第三方源保留本地随机。
    val cloudPlaylistId = if (isAlbum || providerPlaylist != null) {
        null
    } else {
        displayed.id.takeIf { it > 0L }
    }
    val songs = detail?.songs.orEmpty()
    val ownedPlaylistId = displayed.id.takeIf {
        !isAlbum &&
        displayed.creatorUserId != null && displayed.creatorUserId == currentUserId
    }

    LaunchedEffect(displayed.coverUrl, artworkReadyRevision) {
        palette = MeloXDetailPaletteProvider.paletteFor(context, displayed.coverUrl)
    }

    val foreground = if (palette.prefersDarkAppearance) Color.White else Color.Black
    // 🔴 2026-12-14：状态栏图标跟**页面**深浅（不是系统主题）——与顶栏圆钮同一判断，
    //   否则深色封面的歌单页会出现「黑状态栏 + 白圆钮」。
    com.lladlam.melox.ui.theme.MeloXPageStatusBarIcons(palette.prefersDarkAppearance)
    val secondary = foreground.copy(alpha = 0.48f)
    val orderedSongs = remember(songs, sortMode) {
        when (sortMode) {
            MeloXPlaylistSortMode.Original -> songs
            MeloXPlaylistSortMode.Title -> songs.sortedBy { it.name.lowercase() }
            MeloXPlaylistSortMode.Artist -> songs.sortedWith(compareBy({ it.artists.lowercase() }, { it.name.lowercase() }))
            MeloXPlaylistSortMode.Album -> songs.sortedWith(compareBy({ it.album.lowercase() }, { it.name.lowercase() }))
        }
    }
    val filteredSongs = remember(orderedSongs, searchQuery) {
        val query = searchQuery.trim().lowercase()
        if (query.isEmpty()) orderedSongs else orderedSongs.filter { song ->
            song.name.lowercase().contains(query) ||
                song.artists.lowercase().contains(query) ||
                song.album.lowercase().contains(query)
        }
    }

    val playback = LocalMeloXPlaybackState.current
    val currentTrack = playback?.mediaId?.let(PlaybackTrackIdentity::decode)
    fun findCurrent(rows: List<SearchSong>): Int {
        val target = currentTrack ?: return -1
        fun matches(song: SearchSong): Boolean = (song.providerTrack?.id ?: MusicResourceId(MusicSource.Netease, song.id.toString())) == target
        val original = playback?.originalQueueIndex ?: -1
        return original.takeIf { rows.getOrNull(it)?.let(::matches) == true } ?: rows.indexOfFirst(::matches)
    }
    val currentIndex = remember(filteredSongs, currentTrack, playback?.originalQueueIndex) { findCurrent(filteredSongs) }
    val currentUnfilteredIndex = if (currentIndex < 0) remember(orderedSongs, currentTrack, playback?.originalQueueIndex) { findCurrent(orderedSongs) } else -1
    val gridState = rememberLazyGridState()
    var locateRequested by remember(initialPlaylist.id) { mutableStateOf(false) }
    LaunchedEffect(locateRequested, currentIndex) {
        if (locateRequested && currentIndex >= 0) {
            // The grid starts with the full-width playlist hero.
            gridState.scrollToItem(currentIndex + 1)
            locateRequested = false
        }
    }

    // ==========================================
    // 1. 下拉懸停搜索欄：核心物理阻力與動畫狀態
    // ==========================================
    val density = LocalDensity.current
    val searchBarMaxHeightPx = with(density) { 64.dp.toPx() }
    val searchOffset = remember { Animatable(0f) }

    val searchScrollConnection = remember(searchBarMaxHeightPx) {
        object : NestedScrollConnection {
            // 新增：追蹤手勢狀態，實現「硬停頓 (Hard Stop)」
            private var lastEventTime = 0L
            private var hasScrolledListInGesture = false

            private fun checkResetGesture() {
                val now = System.currentTimeMillis()
                // 如果距離上次接收到滑動事件超過 200 毫秒 (手指鬆開重新按下)，重置手勢狀態
                if (now - lastEventTime > 200L) {
                    hasScrolledListInGesture = false
                }
                lastEventTime = now
            }

            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                checkResetGesture()

                // 1. 手指上滑時：絕對優先收起搜索欄
                if (available.y < 0 && searchOffset.value > 0f) {
                    val currentOffset = searchOffset.value
                    val newVal = currentOffset + available.y // available.y 是負數

                    if (newVal >= 0f) {
                        scope.launch { searchOffset.snapTo(newVal) }
                        return Offset(0f, available.y)
                    } else {
                        scope.launch { searchOffset.snapTo(0f) }
                        return Offset(0f, -currentOffset)
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                checkResetGesture()

                // 核心攔截邏輯：只要這個手勢曾經讓列表滾動過 (consumed.y != 0)，就立刻標記
                if (consumed.y != 0f) {
                    hasScrolledListInGesture = true
                }

                // 2. 下拉拉出搜尋欄：必須滿足「非慣性滑動」且「本次手勢完全沒有滾動過列表」
                if (available.y > 0 && !source.toString().contains("Fling")) {
                    if (!hasScrolledListInGesture) {
                        val currentOffset = searchOffset.value

                        if (currentOffset < searchBarMaxHeightPx) {
                            val effectiveDrag = available.y * 0.5f
                            val newVal = currentOffset + effectiveDrag

                            if (newVal <= searchBarMaxHeightPx) {
                                scope.launch { searchOffset.snapTo(newVal) }
                                return Offset(0f, available.y)
                            } else {
                                scope.launch { searchOffset.snapTo(searchBarMaxHeightPx) }
                                val consumedActualDrag = (searchBarMaxHeightPx - currentOffset) / 0.5f
                                return Offset(0f, consumedActualDrag)
                            }
                        }
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (searchOffset.value > 0f && searchOffset.value < searchBarMaxHeightPx) {
                    if (searchOffset.value > searchBarMaxHeightPx / 2 || available.y > 500f) {
                        searchOffset.animateTo(searchBarMaxHeightPx, tween(250))
                    } else {
                        searchOffset.animateTo(0f, tween(250))
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    // Intercept the system / predictive back gesture so leaving the detail
    // returns to the previous screen instead of falling through to the OS
    // (which would drop the user to the launcher). Modal overlays declared
    // later in this composable register their own BackHandler and still win
    // while open, so this only fires when no sheet is showing.
    BackHandler(onBack = onBack)

    // ── 卡片展开 · 目标端（只有首页入口会走到这里）──────────────────────
    // ⚠ 默认 cardExpandCorner == null ⇒ cardExpandModifier 是空的 Modifier，
    //   本页布局与改动前完全一致（资料库/搜索/发现/独立 Activity 零影响）。
    //
    // ⚠⚠ **不要再用 `sharedBounds` 做这个动效**。实测（iQOO 15 / Compose 1.11）
    //   目标端 `clipInOverlayDuringTransition.getClipPath` **一次都不会被调用**（logcat 全空）
    //   ⇒ 圆角全程退化成直角；且 `sharedBounds` 对「两端内容不同」会做 alpha 交叉淡化
    //   ⇒ 展开中途整页半透明、能看到底下一整页首页。
    //   现在是 `drawWithContent`（内容门控）+ `graphicsLayer`（硬件 outline 窗口裁剪 +
    //   封面锚点等比变换）：零重组、零重测、几何全部由 [meloXCardExpandFrame] 按进度算。
    val expandProgressState = rememberUpdatedState(cardExpandProgress)
    val expandStartBounds = cardExpandStartBounds
    val expandCorner = cardExpandCorner
    // 系统屏幕圆角（px，iQOO 15 = 184px = 46dp）—— 展开过半后圆角切换成它。
    // ⚠ 只在首页入口（cardExpandCorner != null）才取值：其余入口的轮询/重组成本为零。
    //   取值本身不会让动画掉帧 —— `MeloXInterruptiblePage` 的 `meloXPageSlideGeometry`
    //   对同一页已经在读同一个值，这条重组是既有开销，不是本次新增。
    val displayCornerPx = if (expandCorner != null) rememberMeloXDisplayCornerPx() else 0f
    // 窗口裁剪 Shape 的逐帧缓存（`graphicsLayer` 内部用，2026-11-10 迁移）：
    // corner/smoothing/位置/尺寸量化后复用同一个 Shape 实例，RenderNode 判定 outline
    // 未变 ⇒ 复用已有 mask / 硬件裁剪状态。
    val expandShapeCache = remember { MeloXCardExpandWindowShapeCache() }
    // 逐帧几何：绘制门控与图层更新**各持一个实例**（同帧内两处独立计算，互不覆盖）。
    // ⚠ 复用而不是每帧 new：这两段分别在绘制与图层更新阶段跑，在那里分配对象等于每帧喂 GC。
    val expandClipFrame = remember { MeloXCardExpandFrame() }
    // 本页封面（hero）在根坐标系里的矩形，由 hero 自己 `boundsInRoot()` 回报。
    // 展开动画的「起点对齐」全靠它：e=0 时页面要缩到「封面正好压在源卡封面上」。
    var expandHeroBounds by remember { mutableStateOf(Rect.Zero) }
    // 🔴 hero 矩形**只采样一次**（2026-11-09 定案）。见 `onArtworkBounds` 处的长注释：
    //   `positionInRoot()` 会把本页根 `graphicsLayer` 的缩放算进祖先变换，所以在变换生效
    //   之后再量，拿回来的是「已经被缩放过的 hero」—— 而按本页公式它恒等于当前窗口矩形，
    //   于是 scale ≡ 1、offset ≡ 0，窗口里露出的是整页原尺寸内容（标题/播放按钮），
    //   不是封面。这个死循环只调公式是调不出来的，必须在**第一次（变换还是恒等）**采样后冻结。
    var heroBoundsFixed by remember { mutableStateOf(false) }
    // hero 的封面位图是否已经可以画。false 期间**不画本页**（屏幕上是原样保留的源卡），
    // 否则会先闪一块占位灰。见 [drawMeloXCardExpandContent] 的 KDoc。
    var heroArtworkReady by remember { mutableStateOf(false) }
    // 封面此刻是否还在可见区（决定返回时走「封面收回源卡」还是「整页缩小 + 交叉淡化」）。
    // 判据用**滚动量**而不是 hero 矩形：hero 矩形冻结在滚动前的位置，永远「看起来在顶部」。
    //   · `firstVisibleItemIndex > 0` ⇒ 已经滚过含封面的那一段；
    //   · 同一 item 内滚动超过封面高度 ⇒ 封面整块滚出屏幕。
    // ⚠ 只在 layer 阶段读 `gridState`，不进组合：滚动时不会因此重组整页。
    fun heroStillVisible(): Boolean {
        if (expandHeroBounds.width <= 1f) return true
        if (gridState.firstVisibleItemIndex > 0) return false
        return gridState.firstVisibleItemScrollOffset <= expandHeroBounds.height
    }
    // 就绪即放行 host 的展开进度。用 effect 而不是在回调里直接 invoke：
    // 同一个歌单被再次打开时详情子树可能被复用（`heroArtworkReady` 已经是 true、
    // AsyncImage 不会重新发一次 success）—— 这时也要立刻放行，不能干等 host 的保底超时。
    LaunchedEffect(cardExpandCorner, heroArtworkReady) {
        if (cardExpandCorner != null && heroArtworkReady) onExpandArtworkReady?.invoke()
    }
    // 卡片展开 morph 期间让流光背景**降档**（`MeloXUiMotionRuntime.cardExpand`）。
    // 背景在本页是 `isPlaying = false` + `mediaId = null` ⇒ 一直按设置帧率漂移，
    // 每 33~41ms 写一次网格位图 ⇒ 那一帧整页 display list 置脏、重录一次；
    // 正好和 morph 的全屏裁剪撞在同一帧，实测就是那几次 32 / 41ms 的尖峰。
    // ⚠ 用 `derivedStateOf` 把「逐帧进度」收敛成一个布尔：直接读进度会让整页每帧重组。
    // ⚠ 只**降档**、不冻结：冻结后相位要靠真实 elapsed 追回，落定那一帧会跳
    //   （`MeloXFlowingLightBackdrop` 里「已撤回 frozen 方案」那段注释）。
    val expanding by remember(expandCorner) {
        derivedStateOf {
            if (expandCorner == null) {
                false
            } else {
                val e = expandProgressState.value()
                e > 0.001f && e < 0.999f
            }
        }
    }
    LaunchedEffect(expanding) { MeloXUiMotionRuntime.cardExpand = expanding }
    // 本次返回是否走降级路径（封面不在可见区）。
    // ⚠ 与 `expanding` 分开：`expanding` 只表达「动画在跑」，这里表达「动画怎么跑」。
    val expandFallback by remember(expandCorner) {
        derivedStateOf {
            if (expandCorner == null) {
                false
            } else {
                val e = expandProgressState.value()
                e > 0.001f && e < 0.999f && !heroStillVisible()
            }
        }
    }
    LaunchedEffect(expandFallback) { onExpandFallbackChanged?.invoke(expandFallback) }
    // ⚠ 必须复位：页面被移出组合时协程不会跑完，漏了就是「背景永久降频」这类慢性病
    //   （`MeloXUiMotionRuntime` 类注释里的第三条硬约束）。
    DisposableEffect(Unit) { onDispose { MeloXUiMotionRuntime.cardExpand = false } }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    // 几何在**绘制**与**图层更新**两个阶段各算一次（同一套公式、两个实例，互不覆盖）。
    val expandLayerFrame = remember { MeloXCardExpandFrame() }
    // 降级收回（封面滚走）的「歌单主题色渐隐」遮罩：与页面垫底逐字同一个色阶，
    // 所以 e→0 时页面看起来就是「化成了歌单自己的底色」。动画期间零重建。
    val fallbackVeilBrush = remember(palette.background) {
        Brush.verticalGradient(
            listOf(palette.background, paletteFallbackDarken(palette.background)),
        )
    }
    val cardExpandModifier =
        if (expandStartBounds != null && expandCorner != null) {
            Modifier
                .onGloballyPositioned {
                    rootOrigin = it.positionInRoot()
                    rootSize = it.size
                }
                // ── 「从源卡矩形长到整屏」的窗口 + 等比缩放的整页 ──────────────────
                //   ⚠ 不做整页 alpha 淡入淡出（2026-11-08 撤掉）：`alpha = e/0.15` 会让返回的
                //      最后 15% 变成「页面边缩边淡出、底下卡片再淡入」= 一次交叉淡化，读起来
                //      就不是「收回那张卡」。现在页面**全程不透明**，两端的连续性完全靠几何：
                //      e=0 那一帧窗口正好等于源卡封面矩形、里面正好是封面 ⇒ 首帧即卡片、
                //      末帧即卡片（用户 2026-11-08 要求「从那个地方展开，又收回到那个地方去」）。
                //   ⚠⚠ 也不做分轴缩放（旧的 scaleX/scaleY 各自 lerp 会把页面压成源卡的宽扁
                //      比例 ⇒「被压缩的歌单页面放大」）。整页只有**一个**等比倍数。
                //
                // ── 2026-11-10：窗口裁剪迁到 `graphicsLayer.shape`；2026-12-17 起
                //    `drawWithContent`（内容门控 + 降级主题色遮罩）移到外层裁剪层**里面**
                //    （见下方内层之前那段），遮罩才会跟窗口轮廓一起被裁剪、被 `contentAlpha`
                //    一起淡出。
                // ── 2026-11-10 迁移：窗口裁剪拆成**独立的外层** `graphicsLayer`。
                //   ⚠⚠ 裁剪与变换**不能**放在同一个 graphicsLayer 里：RenderNode 的
                //   `shape` outline 在本地坐标裁剪后，**整个裁剪结果（含窗口轮廓）**会被
                //   本层的 scale/translate 一起变换 ⇒ 中段「可见窗口 = win*scale + offset」，
                //   窗口被放大平移、和内容一起动 —— 用户实测「打开动画变了」（11-10 01:00）。
                //   旧实现（clipPath 在 drawWithContent，页面坐标）窗口是**固定的观察窗**，
                //   只有内容穿过它。所以要两层：
                //     外层：纯裁剪（无变换）⇒ outline 就是页面坐标的窗口，零换算；
                //     内层：纯变换（scale/translate）⇒ 内容放大平移，穿过外层观察窗。
                //   这样与迁移前逐像素一致，同时保留 RenderNode 硬件 outline
                //   （不掉回 SW Path Mask）。
                //
                // ⚠ 两层 `graphicsLayer` **都必须保留**：它们把整页包进 RenderNode，
                //   让 `drawWithContent` 的 `drawContent()` 只画 layer，而不是每帧重跑
                //   整页 Compose 绘制逻辑 —— 11-08 把变换从 canvas 矩阵搬走后
                //   「1079 帧零掉帧」的根因。动画期间只改 RenderNode 的几个属性。
                .graphicsLayer {
                    // 外层：**只负责窗口裁剪**。本层不带任何变换 ⇒ outline 直接用页面
                    // 坐标的窗口输出（`meloXCardExpandFrame` 的输出），零换算。
                    val f = meloXCardExpandFrame(
                        out = expandClipFrame,
                        e = expandProgressState.value().coerceIn(0f, 1f),
                        start = expandStartBounds,
                        rootOrigin = rootOrigin,
                        rootSize = rootSize,
                        hero = expandHeroBounds,
                        heroArtworkReady = heroArtworkReady,
                        // 封面滚出可见区 ⇒ 走「整页缩小 + 交叉淡化」降级路径。
                        heroVisible = heroStillVisible(),
                        startCornerPx = expandCorner.toPx(),
                        midCornerPx = displayCornerPx,
                    )
                    // 降级路径（封面不在可见区）靠这一条做交叉淡化；正常路径恒为 1f。
                    // ⚠ 无条件写：本 layer 持久，残留 alpha 会让页面一直半透明。
                    alpha = if (f.settled) 1f else f.contentAlpha
                    if (f.settled) {
                        // ⚠ 无条件复位：本 layer 是持久的，上一次展开留下的 clip/shape
                        //   不显式清掉，落定后页面会一直带着窗口圆角（背景页同款坑）。
                        //   ⚠ `GraphicsLayerScope.shape` 是**非空** `Shape` —— 复位必须
                        //   用 RectangleShape（无圆角矩形 outline = 不裁），不能赋 null。
                        clip = false
                        shape = RectangleShape
                    } else {
                        // 封面未就绪（`!visible`）时窗口也不画（内容已由 drawWithContent
                        // 门控），shape 恒等矩形即可。
                        //   ⚠ ❌不要在这里 new shape：每帧新建 outline ⇒ RenderNode 每帧
                        //   重建裁剪（背景页踩过）。永远走 `expandShapeCache`（6 维量化，
                        //   量化命中时复用同一个 Shape/Outline 实例，RenderNode 视为未变）。
                        clip = f.visible
                        shape = expandShapeCache.shapeFor(
                            cornerPx = f.cornerPx,
                            smoothing = f.smoothing,
                            left = f.winLeft,
                            top = f.winTop,
                            width = f.winWidth,
                            height = f.winHeight,
                        )
                    }
                }
                // ── 内容门控 + 降级收回的「歌单主题色渐隐」遮罩（绘制期，零重组）──────
                //   2026-12-17：本层在外层 `graphicsLayer`（裁剪 + alpha）**里面** ⇒
                //   `drawRect` 画的主题色遮罩同样被窗口轮廓裁掉、跟着窗口一起淡出；
                //   坐标就是页面局部坐标（`frame.winLeft/winTop/...` 无需换算）。
                .drawWithContent {
                    val frame = meloXCardExpandFrame(
                        out = expandClipFrame,
                        e = expandProgressState.value().coerceIn(0f, 1f),
                        start = expandStartBounds,
                        rootOrigin = rootOrigin,
                        rootSize = rootSize,
                        hero = expandHeroBounds,
                        heroArtworkReady = heroArtworkReady,
                        // 封面滚出可见区 ⇒ 走降级收回（内容裁切 + 主题色渐隐 + 源卡接回）。
                        heroVisible = heroStillVisible(),
                        startCornerPx = expandCorner.toPx(),
                        midCornerPx = displayCornerPx,
                    )
                    drawMeloXCardExpandContent(frame)
                    // 降级收回：页内容按歌单主题色渐隐淡化（与页面垫底同一个色阶）。
                    if (!frame.settled && frame.fallback && frame.visible) {
                        val veil = meloXFallbackVeilAlpha(expandProgressState.value().coerceIn(0f, 1f))
                        if (veil > 0.001f) {
                            drawRect(
                                brush = fallbackVeilBrush,
                                topLeft = Offset(frame.winLeft, frame.winTop),
                                size = Size(frame.winWidth, frame.winHeight),
                                alpha = veil,
                            )
                        }
                    }
                }
                .graphicsLayer {
                    // 内层：**只负责等比变换**（封面锚点缩放 + 位移）。
                    // ⚠ pivot 必须钉在 (0,0)：`meloXCardExpandFrame` 的 offset 是按
                    //   「p 画在 p*scale + offset」推的，默认中心 pivot 会让封面整体飘走。
                    val f = meloXCardExpandFrame(
                        out = expandLayerFrame,
                        e = expandProgressState.value().coerceIn(0f, 1f),
                        start = expandStartBounds,
                        rootOrigin = rootOrigin,
                        rootSize = rootSize,
                        hero = expandHeroBounds,
                        heroArtworkReady = heroArtworkReady,
                        // 封面滚出可见区 ⇒ 走「整页缩小 + 交叉淡化」降级路径。
                        heroVisible = heroStillVisible(),
                        startCornerPx = expandCorner.toPx(),
                        midCornerPx = displayCornerPx,
                    )
                    if (f.settled) {
                        scaleX = 1f
                        scaleY = 1f
                        translationX = 0f
                        translationY = 0f
                    } else {
                        // 封面未就绪（`!visible`）时窗口也不画，这里保持恒等即可。
                        transformOrigin = TransformOrigin(0f, 0f)
                        // 降级路径两轴不同（窗口往源卡形状变形），常规路径两轴相等。
                        scaleX = f.scaleX
                        scaleY = f.scaleY
                        translationX = f.offsetX
                        translationY = f.offsetY
                    }
                }
        } else {
            Modifier
        }

    // 🔴 2026-12-13（用户：「歌单页顶部的按钮也换成 glasmio 的液态按钮，但是要预留
    //   毛玻璃按钮」）：顶部工具栏（返回 / 分享 / 更多）与 hero 的随机圆钮走
    //   `MeloXChromeIconButton` 双档材质。液态档需要一份 glasmio 背板 —— 下面把它
    //   挂在「流光背景 + 图例层」这个 Box 上：它是工具栏 Column 的**兄弟节点**，
    //   录制内容不包含采样者 ⇒ 有真实光学、不成环（同 `MeloXPinnedListPage` 的口径）。
    //   ⚠ 不录列表内容：歌单列表长、滚动频繁，整份录制会拖滚动帧率；流光自带全屏
    //     色彩渐变，玻璃采到的层次已经够用。
    //   毛玻璃档不录、按钮自动退回 MeloX 自写玻璃 ⇒ 零额外开销。
    val liquidChrome = !MeloXSettingsRuntime.frostedGlassEnabled
    // 🔴 2026-12-13 自引用环修复：录制层拆成两份（不动功能、不砍材质）。
    //   · chromeBackdrop：只录「流光 + 图例层」，给 hero 随机圆钮 + 工具栏按钮采样；
    //     采样者在录制层**外** ⇒ 无环。
    //   · chromeBandBackdrop：录「流光 + 图例层 + 列表」，只给顶部悬浮玻璃带采样；
    //     玻璃带也在录制层**外** ⇒ 无环。
    //   ⛔ 不能让 hero 圆钮采「含列表」那份：hero 在列表里，就会采到它自己所在的
    //      RenderNode ⇒ prepareTreeImpl 无限递归 ⇒ 512 帧栈溢出（iQOO tombstone）。
    val chromeBackdrop = rememberGlasmioLayerBackdrop()
    val chromeBandBackdrop = rememberGlasmioLayerBackdrop()
    // 🔴 2026-12-13（用户：「材质选择了毛玻璃，返回按钮的模糊度好像没有跟随」）：
    //   毛玻璃档的圆钮（`MeloXGlassCircleButton` → `meloXLiquidButton` →
    //   `meloXGlassSurface` 的 frosted 分支）采的是 **kyant** 的 `LocalMeloXBackdrop`。
    //   本页只录过 glasmio、从来没录 kyant ⇒ 圆钮落到 App 根那份「纯底色空 Box」背板
    //   ⇒ 采到一片纯色，糊出来等于没糊（看着就是一块半透明圆片）。
    //   ⇒ 与 `MeloXPinnedListPage` 同构：内容层同时录一份 kyant 背板。
    val chromePageBackdrop = rememberLayerBackdrop()

    // 🔴 2026-12-13（用户：「现在歌单也无法整页上滑，加上整页上滑，然后顶部模糊也对应加上，
    //   小标题分两行」）：本页顶栏不再是「列表上方一块固定黑区」，而是与首页/艺人页同构的
    //   悬浮玻璃带：列表能滚到带子**下面**，带子按 hero 滚出的比例渐显。
    //   ⚠ 用**稳定**的状态栏高度（沉浸切换时不吃可见值，页面不跳）。
    val statusBarHeight = rememberMeloXStableStatusBarHeight()
    // 工具栏行高按档位取（普通档 54 / 渐进档 62），与带底同心。
    val chromeBarHeight = meloXTopBarHeight()
    // 顶栏总高 = 工具栏（+ 隐藏式搜索抽屉预留区）。
    // 🔴 2026-12-13（用户：「搜索框应该跟背后的页一样跟着上滑，而不是固定」）：
    //   常驻搜索框已移进列表（作为第 0 项，随内容滚走）⇒ 固定 chrome 只剩工具栏，
    //   `chromeHeight == chromeBarHeight` ⇒ 玻璃带高度与首页/艺人页/二级页**逐字一致**
    //   （状态栏 + 62 + 34），普通档/渐进档的观感也自动统一。
    //   隐藏式搜索栏（`playlistSearchBarHidden`）是下拉抽屉，仍占用原来那 122dp 的
    //   列表留白，行为不变。
    val chromeHeight = chromeBarHeight + if (MeloXSettingsRuntime.playlistSearchBarHidden) {
        MeloXPlaylistTopChromeHeight
    } else {
        0.dp
    }
    // 🔴 2026-12-13：hero（列表第 0 项）滚出多少 ⇒ 小标题与玻璃带渐显多少。
    //   渐入距离对齐 `MeloXPinnedListPage` 的 collapseProgress：**56dp 走完 0..1**。
    //   ⚠ 定义提前到录制层之前：A 方案的顶部内容淡出要用它当 progress。
    val collapseDistancePx = with(density) { 56.dp.toPx() }
    val titleCollapse by remember(gridState, collapseDistancePx) {
        derivedStateOf {
            if (gridState.firstVisibleItemIndex > 0) return@derivedStateOf 1f
            (gridState.firstVisibleItemScrollOffset / collapseDistancePx).coerceIn(0f, 1f)
        }
    }
    // 详情页根：窗口裁剪 + 封面锚点等比缩放都在 `cardExpandModifier` 里（见上）。
    // ⚠ 不再有「根浮层飞行卡」：封面由本页自己的 hero 提供，缩放/位移后正好落在窗口里。
    //   之前那张独立浮层会和页面里真实的 hero **同时可见** ⇒ 两张封面叠着滑动，一眼穿帮
    //   （2026-11-09 第二版用户「露馅了」的直接来源）。
    Box(Modifier.fillMaxSize()) {
    PullToRefreshBox(
        isRefreshing = loading && detail != null,
        onRefresh = { scope.launch { refreshPlaylist() } },
        modifier = cardExpandModifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // 🔴 2026-12-13 自引用环修复：录制层拆两份。
        //   外层这份录「流光 + 图例层 + 列表」，只给顶部悬浮玻璃带采样（玻璃带在
        //   本层外 ⇒ 无环）；内层那份只录「流光 + 图例层」，给圆钮采样（圆钮在列表
        //   里、也在内层录制层外 ⇒ 无环）。
        Box(
            Modifier.fillMaxSize()
                .glasmioLayerBackdrop(chromeBandBackdrop)
                .glasmioTrackBackdropPosition(chromeBandBackdrop),
        ) {
        // 🔴 2026-12-14 三层结构对齐 MeiloX 的 `GlasmioPageBody`：
        //   · 背景（实底 + 流光 + 图例层）在 fade **外** ⇒ 永远完整、不被擦；
        //   · 只有列表在 fade **内** ⇒ 滚动后顶栏糊的是「底色 + 完整流光（封面色）
        //     + 25% 列表」，即正常透色，而不是被洗成一片白纱。
        //   MeiloX 的做法（`CommonSongListScreen.kt:258`）就是把这个封面驱动背景
        //   当 `backgroundBrush` 传进 `GlasmioPageBody`，背景盒在 fade 盒之前。
        //   ⚠ 实底用 `Color.Black`：本页外层就是黑底（`PullToRefreshBox` 的
        //     `.background(Color.Black)`），白实底正是「白纱」的另一半来源。
        Box(Modifier.fillMaxSize().background(Color.Black))
        // 内层：只录流光 + 图例层，圆钮采样源 —— 不含列表，hero 不在其中 ⇒ 无环。
        //   ⚠ 必须在 fade **外**：被 fade 擦掉 75% 的流光 = 白纱的来源。
        Box(
            Modifier.fillMaxSize()
                // kyant 那份**恒录**：毛玻璃档的圆钮要采它（液态档不读，但多一份录制
                // 只是多一层采样源，不影响液态档的 glasmio 管线）。
                .layerBackdrop(chromePageBackdrop)
                .glasmioLayerBackdrop(chromeBackdrop)
                .glasmioTrackBackdropPosition(chromeBackdrop),
        ) {
            // Keep the exact MeloX artwork-driven background renderer for every source.
            //
            // 🔴 2026-12-16（K20 实测 / 参考 meilox 的「整页轻量」）：**卡片展开动画期间**
            //   背景换成一层调色板渐变，动画落定后立刻换回流光。
            //   依据（K20 / 90Hz / debug 包 / gfxinfo framestats，每项 4 轮取中位数）：
            //     · 降级前：tot 79.0 / rt 36.0 / ui 4.0 / issue 20.8
            //     · 降级后：tot 28.9 / rt 22.0 / ui 0.5 / issue 4.8   （issue -77%）
            //     · 4 轮数据逐位一致（28.9/22.0/0.5/4.8）⇒ 不是抖动。
            //   为什么有效：流光每帧写一张**全屏网格位图**，整页 display list 因此置脏、
            //   要重录一遍（这正是 issue 20.8ms 的主体）。而动画期间画面本来就在整体缩放、
            //   0.35s 后又要恢复，这段里它的漂移完全看不出来。
            //   观感无损：动画开始那一帧取的就是当前 palette（同一个取色源），
            //   落定后从**同一张封面**继续漂移，观感是「一直就在那儿」。
            //   ⚠ 只降级、不改 palette；`expanding` 已在别处驱动 `cardExpand` 冻结。
            // 🔴 2026-12-16（用户：「点开歌单，背景会闪一下」）：**不能再 if/else 二选一**。
            //   旧写法在动画落定时把渐变换成流光 —— 而流光是异步网格位图，
            //   重新挂载的头 1~2 帧还没画出来 ⇒ 露出一帧黑底，读起来就是「闪一下」。
            //   现在改成：**渐变常驻垫底** + **流光永不卸载、只压 alpha**。
            //     · 动画期间 `alpha = 0`：RenderNode alpha 为 0 时 hwui 直接跳过绘制，
            //       display list 也不再重录 ⇒ 省掉的钱（issue 20.8→4.8ms）照样省下来；
            //     · 落定后 alpha 回升到 1：**同一个 RenderNode、同一份 display list**，
            //       上一帧画面原样还在 ⇒ 不存在「重新解码 / 黑一帧」。
            //   渐变垫底还有第二个好处：流光本身不是全不透明，垫一层调色板底
            //   就不会在它淡入途中透出黑色。
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        // 上浅下深：与流光常见的「上亮下暗」走向一致，切换时最不跳。
                        Brush.verticalGradient(
                            listOf(
                                palette.background,
                                paletteFallbackDarken(palette.background),
                            ),
                        ),
                    ),
            )
            // 动画期间快速压掉（80ms：起手看不出），落定后稍慢回升（220ms）——
            // 回升这 220ms 正是「渐变 → 流光」的交叉淡化，肉眼是渐变过渡，不是硬切。
            val backdropAlpha by animateFloatAsState(
                targetValue = if (expanding) 0f else 1f,
                animationSpec = tween(if (expanding) 80 else 220),
                label = "detail-backdrop-alpha",
            )
            MeloXFlowingLightBackdrop(
                artworkUrl = displayed.coverUrl,
                isPlaying = false,
                modifier = Modifier
                    .fillMaxSize()
                    // 只在 layer 阶段读 ⇒ 逐帧 alpha 变化不会触发重组。
                    .graphicsLayer { alpha = backdropAlpha },
            )
            // The animated backdrop can drift darker or lighter than the source
            // artwork used by the palette sampler. Add Apple's legibility layer so
            // the chosen foreground remains readable throughout that motion.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (palette.prefersDarkAppearance) {
                            Color.Black.copy(alpha = 0.26f)
                        } else {
                            Color.White.copy(alpha = 0.46f)
                        },
                    ),
            )
        } // 内层「只录流光 + 图例层」结束；以下列表只在外层录制层里，不进圆钮采样源
        // 前景内容淡出：只有**列表**在 fade 内（MeiloX 同构）。
        //   `scrollEdgeContentFade` 是 DST_IN 遮罩：状态栏处内容只剩 25%、到
        //   `headerHeight`（默认 状态栏+62dp，与首页/设置页一致）恢复 100%。
        //   ⛔ 不要把背景/流光包进来（2026-12-14 之前就是那样 ⇒ 白纱），
        //   ⛔ 也不要传 headerHeight = 带全高（白纱比首页多拖 34dp）。
        Box(
            Modifier
                .fillMaxSize()
                .meloXScrollEdgeContentFade(titleCollapse, statusBarHeight),
        ) {
            // 2. 原始的歌曲列表：利用 zIndex(0f) 放在底层，满铺全屏幕，滑动时内容自然穿透到悬浮层底部
            // ⚠ 2026-11-10（方案 B）：列表滚动期间冻结流光背景（`scrollActive`）。
            //   state 从这里提出，滚动观察器挂在组合区 —— 滚动时背景位图一帧不写，
            //   整页 display list 不被 42ms 节律置脏 ⇒ 拖列表不再被锁成 24fps 表现。
            MeloXUiMotionRuntime.observeScrollForBackdropNudge(gridState)
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (detailWindow.supportsTwoPane) 2 else 1),
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(0f)
                    .let {
                        if (MeloXSettingsRuntime.playlistSearchBarHidden) {
                            it.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                              .drawWithContent {
                                  drawContent()
                                  val topFadePx = chromeHeight.toPx() - searchOffset.value
                                  val fadeFraction = (topFadePx / size.height).coerceIn(0f, 1f)
                                  drawRect(
                                      brush = Brush.verticalGradient(
                                          0.0f to Color.Transparent,
                                          fadeFraction to Color.Black,
                                          1.0f to Color.Black
                                      ),
                                      blendMode = BlendMode.DstIn
                                  )
                              }
                              .layout { measurable, constraints ->
                                  val searchBarMaxPx = 64.dp.toPx()
                                  val extraHeight = searchBarMaxPx.roundToInt()
                                  val collapseAmount = (searchBarMaxPx - searchOffset.value).roundToInt()
                                  val placeable = measurable.measure(
                                      constraints.copy(
                                          minHeight = constraints.minHeight + extraHeight,
                                          maxHeight = constraints.maxHeight + extraHeight
                                      )
                                  )
                                  layout(placeable.width, placeable.height - extraHeight) {
                                      placeable.place(0, -collapseAmount)
                                  }
                              }
                        } else {
                            // 🔴 2026-12-13（用户：「现在歌单也无法整页上滑」）：
                            //   这里原来是 `.padding(top = 122.dp)` —— 列表被整体下推，
                            //   绘制区从顶栏底开始 ⇒ hero 永远滚不到顶栏下面，观感就是
                            //   「上半部分固定」。改由 contentPadding.top 让出顶栏高度：
                            //   首帧位置不变，但内容可以整页滚到玻璃带底下。
                            it
                        }
                    },
                state = gridState,
                contentPadding = PaddingValues(
                    start = if (detailWindow.supportsTwoPane) detailWindow.gutter else 0.dp,
                    end = if (detailWindow.supportsTwoPane) detailWindow.gutter else 0.dp,
                    top = statusBarHeight + chromeHeight,
                    bottom = MeloXBottomContentClearance + if (MeloXSettingsRuntime.playlistSearchBarHidden) 64.dp else 0.dp,
                ),
            ) {
                // 🔴 2026-12-13（用户：「搜索框应该跟背后的页一样跟着上滑，而不是固定」）：
                //   搜索框从固定顶栏搬进列表、作为第 0 项 ⇒ 它跟着内容一起滚出屏幕，
                //   滚到玻璃带下面时被糊住（与首页搜索框同观感）；腾出的 64dp 空间由
                //   列表自己回收，玻璃带高度也因此回到工具栏口径。
                //   隐藏式搜索栏（`playlistSearchBarHidden`）仍是顶栏下拉抽屉，这里不插。
                if (!MeloXSettingsRuntime.playlistSearchBarHidden) {
                    item(key = "playlist-search", span = { GridItemSpan(maxLineSpan) }) {
                        MeloXPlaylistSearchField(
                            isAlbum = isAlbum,
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            foreground = foreground,
                            // 与搬走前逐像素一致：上下 10dp + 框高 44dp = 64dp。
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    MeloXStandardPlaylistHero(
                        playlist = displayed,
                        tracks = filteredSongs,
                        foreground = foreground,
                        secondary = secondary,
                        sourceLabel = providerAlbum?.id?.sourceId?.displayName
                            ?: displayed.providerPlaylist?.id?.sourceId?.displayName
                            ?: stringResource(R.string.share_netease),
                        onPlay = {
                            PlaybackCommands.playAll(
                                context = context,
                                songs = filteredSongs,
                                onFailure = { errorMessage = it.message ?: "播放失败" },
                                playlistId = cloudPlaylistId,
                            )
                        },
                        onShuffle = {
                            PlaybackCommands.playAll(
                                context = context,
                                songs = filteredSongs,
                                shuffle = true,
                                onFailure = { errorMessage = it.message ?: "播放失败" },
                                playlistId = cloudPlaylistId,
                            )
                        },
                        isSaved = if (isProviderCollection) providerSaved == true else isSaved == true,
                        // ★ 收藏态未知（isSaved == null）时**不显示**收藏/取消收藏钮（2026-10-06）。
                        //   原式 `!isProviderCollection && (!isAlbum || isSaved != null)` 对网易云歌单
                        //   恒为 true（isAlbum=false ⇒ !isAlbum=true），于是状态还没查回来就先把
                        //   按钮画出来，且画的是「＋ 未收藏」；点它走 `desired = isSaved != true`，
                        //   null 时 desired=true ⇒ 执行的是**再收藏一次** ⇒ 用户点「删除」却变成收藏，
                        //   表现为「收藏的歌单无法删除」。改成 null 时不渲染，等真实状态到位再显示。
                        //   ★ 2026-12-18：provider 歌单同理 —— 有收藏能力且状态已查到才显示。
                        showSaveAction = if (isProviderCollection) {
                            providerSubscribeCapability != null && providerSaved != null
                        } else {
                            isSaved != null
                        },
                        onToggleSaved = {
                            if (!savingPlaylist) {
                                // ★ provider 歌单收藏（2026-12-18）：走 PlaylistSubscribeCapability。
                                //   乐观更新 + 失败回滚 + Toast，与网易云路径同口径。
                                if (isProviderCollection && providerPlaylist != null && providerSubscribeCapability != null) {
                                    val desired = providerSaved != true
                                    savingPlaylist = true
                                    providerSaved = desired
                                    scope.launch {
                                        try {
                                            withTimeout(15_000) {
                                                providerSubscribeCapability.setPlaylistSubscribed(providerPlaylist, desired)
                                            }
                                        } catch (error: Exception) {
                                            providerSaved = !desired
                                            val message = if (error is TimeoutCancellationException) {
                                                "歌单收藏操作超时，请重试"
                                            } else {
                                                error.message ?: "歌单收藏操作失败"
                                            }
                                            errorMessage = message
                                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                        } finally {
                                            savingPlaylist = false
                                        }
                                    }
                                } else if (!isProviderPlaylist) {
                                val desired = isSaved != true
                                savingPlaylist = true
                                // ★ 乐观更新：点击立即切换按钮状态（✓ ↔ ＋），不再「点了没反应」。
                                //   失败时回滚并 Toast 报错（2026-10-09）。
                                isSaved = desired
                                scope.launch {
                                    try {
                                        // ★ 自创歌单的「取消收藏」= 删除歌单（2026-10-07）：
                                        //   `/api/playlist/subscribe t=2` 是「取消订阅**别人的**歌单」，
                                        //   对自己创建的歌单是无效操作 ⇒ 必须走 `/api/playlist/delete`。
                                        //   isOwnedPlaylist 由 userPlaylists 查询确定，creatorUserId 仅兜底
                                        //   （从列表/首页进入详情时 creatorUserId 常为 null，会误判成退订）。
                                        val isOwnPlaylist = !desired &&
                                            (isOwnedPlaylist == true ||
                                                (currentUserId != null && displayed.creatorUserId == currentUserId))
                                        // 超时保护：eapi 在网络黑洞时可能长时间不返回，此前 savingPlaylist
                                        // 无 finally 保护，一旦挂起就永久 true ⇒ 之后所有点击都被
                                        // !savingPlaylist 挡掉，表现为「点不动，没有任何反应」。
                                        withTimeout(15_000) {
                                            if (isAlbum) {
                                                albumClient.setAlbumSubscribed(displayed.id, desired)
                                            } else if (isOwnPlaylist) {
                                                operationsClient.deletePlaylist(displayed.id)
                                            } else {
                                                operationsClient.setPlaylistSubscribed(displayed.id, desired)
                                            }
                                        }
                                        if (isOwnPlaylist) {
                                            // 歌单已不存在，回资料库并刷新列表。
                                            onLibraryChanged()
                                            onBack()
                                        } else {
                                            // isSaved 已乐观更新，无需重复赋值。
                                            // 取消收藏后该歌单应从收藏列表消失 ⇒ 顺带刷新资料库。
                                            if (!desired) onLibraryChanged()
                                        }
                                    } catch (error: Exception) {
                                        // 失败：回滚乐观更新 + 可见提示。errorMessage 只在歌单为空时
                                        // 展示，有歌曲内容时用户看不到，必须 Toast 兜底。
                                        isSaved = !desired
                                        val message = if (error is TimeoutCancellationException) {
                                            if (isAlbum) "专辑收藏操作超时，请重试" else "歌单收藏操作超时，请重试"
                                        } else {
                                            error.message ?: if (isAlbum) "专辑收藏操作失败" else "歌单收藏操作失败"
                                        }
                                        errorMessage = message
                                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                    } finally {
                                        savingPlaylist = false
                                    }
                                }
                            }
                            }
                        },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        // 卡片展开入口（首页）：整页已经在做 graphicsLayer 缩放，
                        // hero 只当详情页内部一张普通图 —— ⛔ 再挂 sharedElement
                        // 就是两条动效叠加（用户明确要求「替换，不是叠加」）。
                        artworkSharedKey =
                            if (cardExpandCorner != null) null
                            else artworkSharedKey ?: playlistArtworkSharedKey(displayed.id),
                        // 首页卡片展开：回报本页封面的真实位置，展开动画用它把
                        // 「e=0 那一帧」对齐到源卡封面上（见 cardExpandModifier）。
                        //
                        // 🔴🔴 **只在「变换还是恒等」时采样一次，之后永久冻结**（2026-11-09 定案）。
                        //   `boundsInRootUnclipped()` 走 `positionInRoot()`，而本页根上的
                        //   `graphicsLayer` 缩放**会被算进祖先变换**（Compose 的 `localToRoot`
                        //   会应用 layer 矩阵）⇒ 变换生效后量到的是「已经被缩放过的 hero」。
                        //   而按本页公式，缩放后封面正好铺满窗口 ⇒ 量回来的矩形**恒等于当前
                        //   窗口矩形**，于是 `scale = max(aW/hW, aH/hH) ≡ 1`、`offset ≡ 0`：
                        //   窗口原地不动、页面按原尺寸露出来 —— 窗口里看到的是「歌单标题 /
                        //   83 首歌曲 / 播放按钮」那一块，而不是封面。这是自洽的死循环，
                        //   只调公式永远调不出来。
                        //   ⚠ 光用 `e ≈ 0` 做门不够（实测过）：第一次量到 hero 之后变换就不再
                        //   是恒等，而 host 的进度还停在 0，于是后续几次「e = 0」的读数全带污染
                        //   （实测 hero.left 依次 231 → 112 → 223.8 → 118.7 → 217.5 才稳）。
                        //   所以**只认第一次有效读数**：那一刻 `expandHeroBounds` 还是 Zero ⇒
                        //   几何函数提前返回 ⇒ 变换是恒等 ⇒ 这次读数是干净的。
                        onArtworkBounds = if (cardExpandCorner != null) {
                            { rect ->
                                if (!heroBoundsFixed && rect.width > 1f && rect.height > 1f) {
                                    expandHeroBounds = rect
                                    heroBoundsFixed = true
                                }
                            }
                        } else {
                            null
                        },
                        // 位图就绪 → 本页可以画了；放行 host 的那一下由下面的 LaunchedEffect 发。
                        onArtworkReady = {
                            artworkReadyRevision++
                            if (cardExpandCorner != null) heroArtworkReady = true
                        },
                        // 液态档：hero 的随机圆钮也走 glasmio 材质；毛玻璃档传 null ⇒ 原样。
                        chromeBackdrop = if (liquidChrome) chromeBackdrop else null,
                    )
                }

                when {
                    loading && songs.isEmpty() -> item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = foreground)
                        }
                    }
                    errorMessage != null && songs.isEmpty() -> item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                errorMessage.orEmpty(),
                                color = secondary,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                stringResource(R.string.account_retry),
                                modifier = Modifier
                                    .padding(top = 12.dp)
                                    .clickable {
                                        scope.launch {
                                            refreshPlaylist()
                                        }
                                    }
                                    .padding(8.dp),
                                color = foreground,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    filteredSongs.isEmpty() && !providerHasMore -> item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(stringResource(R.string.library_no_songs), color = secondary)
                        }
                    }
                    else -> gridItemsIndexed(
                        items = filteredSongs,
                        key = { index, song -> "playlist-track-$index-${song.id}" },
                    ) { index, song ->
                        MeloXPlaylistTrackRow(
                            song = song,
                            index = index,
                            foreground = foreground,
                            showMore = true,
                            isAlbum = isAlbum,
                            isCurrent = !isAlbum && index == currentIndex,
                            onClick = {
                                PlaybackCommands.playQueue(
                                    context = context,
                                    songs = filteredSongs,
                                    selectedSongId = song.id,
                                    selectedOccurrence = index,
                                    onFailure = { errorMessage = it.message ?: "播放失败" },
                                    playlistId = cloudPlaylistId,
                                )
                            },
                            onMore = {
                                selectedTrackAction = song
                            },
                            onPlayNext = { PlaybackCommands.playNext(context, song) },
                            onPlayLast = { PlaybackCommands.addToQueue(context, song) },
                            // 上游 0.6.2（5b7dcaa）：优先走 provider 自己的增删能力，
                            // 不支持的 provider 才回落到网易云操作 / 收藏。
                            endAction = run {
                                val sync = providerSync
                                val playlist = displayed.providerPlaylist
                                val member = song.playlistMemberId
                                val memberOnly = providerMemberOnly?.takeIf { playlist?.isEditable == true && member != null }
                                val canRemove = song.providerTrack != null &&
                                    (sync !is PlaylistRemoveMemberCapability || sync.allowsUniqueTrackRemovalWithoutMembers || member != null)
                                if (initialPlaylist.isMeloXLocal && song.providerTrack != null) {
                                    MeloXSwipeAction(context.getString(R.string.library_remove_song), MeloXSymbol.Trash, Color(0xFFFF3B30)) {
                                        MeloXUnifiedFavorites.remove(appContext, requireNotNull(song.providerTrack))
                                    }
                                } else if (playlist != null && canRemove && (sync != null || memberOnly != null)) {
                                    MeloXSwipeAction(context.getString(R.string.library_remove_song), MeloXSymbol.Trash, Color(0xFFFF3B30)) {
                                        if (!providerSyncBusy) {
                                            providerSyncBusy = true
                                            scope.launch {
                                                try {
                                                    withContext(Dispatchers.IO) {
                                                        if (memberOnly != null) memberOnly.removePlaylistMember(playlist, requireNotNull(member))
                                                        else removeProviderPlaylistSong(requireNotNull(sync), playlist, song)
                                                    }
                                                    refreshPlaylist()
                                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                                catch (failure: Exception) {
                                                    if (memberOnly != null) {
                                                        detail = detail?.let { previous ->
                                                            previous.copy(summary = previous.summary.copy(providerPlaylist = playlist.copy(isEditable = false)),
                                                                songs = previous.songs.map { it.copy(playlistMemberId = null) })
                                                        }
                                                        errorMessage = com.lladlam.melox.core.plugin.PluginErrors.describe(failure)
                                                    } else errorMessage = failure.message ?: context.getString(R.string.library_remove_failed)
                                                } finally { providerSyncBusy = false }
                                            }
                                        }
                                    }
                                } else if (isProviderCollection) {
                                    null
                                } else if (ownedPlaylistId != null) {
                                    MeloXSwipeAction(context.getString(R.string.library_remove_song), MeloXSymbol.Trash, Color(0xFFFF3B30)) {
                                        scope.launch {
                                            runCatching { operationsClient.removeSongFromPlaylist(song.id, ownedPlaylistId) }
                                                .onSuccess { refreshPlaylist() }
                                                .onFailure { errorMessage = it.message ?: context.getString(R.string.library_remove_failed) }
                                        }
                                    }
                                } else {
                                    MeloXSwipeAction(context.getString(R.string.artist_add_library), MeloXSymbol.Heart, Color(0xFFFF3B30)) {
                                        // ★ 2026-11-29 收藏丢库修复：网易端写入走 NeteaseFavoriteSync
                                        //   （应用级协程 + 补写队列），不再随本界面 scope 取消而丢失。
                                        com.lladlam.melox.core.network.NeteaseFavoriteSync.submit(
                                            cookie = NeteaseSessionStore.readCookie(appContext),
                                            songId = song.id,
                                            liked = true,
                                            queueOffline = true,
                                        )
                                        // 本地缓存立即反映「已收藏」，无需等网络结果。
                                        currentUserId?.let { userId ->
                                            scope.launch {
                                                cache.loadSnapshot(userId)?.let { cached ->
                                                    cache.saveSnapshot(userId, cached.withSongLiked(song, true))
                                                }
                                            }
                                        }
                                        onSongLikeChanged(song, true)
                                    }
                                }
                            },
                        )
                        if (song.id != filteredSongs.lastOrNull()?.id) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 66.dp, end = 20.dp),
                                thickness = 0.6.dp,
                                color = foreground.copy(alpha = 0.12f),
                            )
                        }
                    }
                }
                if (pagedBilibiliPlaylist && providerHasMore && !loading) {
                    item(key = "provider-playlist-next-page", span = { GridItemSpan(maxLineSpan) }) {
                        LaunchedEffect(providerPage) {
                            if (providerPageError == null) loadNextProviderPage()
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (providerLoadingMore) CircularProgressIndicator(color = foreground)
                            providerPageError?.let { message ->
                                Text(message, color = secondary, textAlign = TextAlign.Center)
                                Text("重试加载下一页", color = foreground,
                                    modifier = Modifier.clickable { scope.launch { loadNextProviderPage() } }.padding(8.dp))
                            }
                        }
                    }
                }
            }
        }
        } // fade Box（顶部内容淡出）结束
        // 🔴 2026-12-13（用户：「顶部模糊也对应加上」）：悬浮玻璃带 —— 采样录制层
        //   （流光 + 列表），所以列表滚到带子下面时糊的是**真实内容**，不是一块死色。
        //   ⚠ 采样者必须在录制层**外**（否则 RenderNode 自包含环 ⇒ 黑块）。
        //   高度 = 状态栏 + 顶栏 + 尾巴；普通档由 `meloXTopFadeBackdrop` 把尾巴裁掉。
        // 🔴 2026-12-13（用户：「我都叫你跟其他页的统一，你现在弄得模糊、高度都不对，
        //   太靠上了，跟设置页统一啊」）：带高**恒按渐进档口径 62dp** + 34dp 尾巴，
        //   普通档由 `meloXTopFadeBackdrop` 内部上收 8dp 裁到 54dp ——
        //   与 `MeloXPinnedListPage` 逐字一致。
        //   ⛔ 不要用 `chromeHeight` / `meloXTopBarHeight()`：普通档那 54dp 是**内容行**
        //     高，拿它当带高基准会先矮 8dp、再被内部上收 8dp ⇒ 带底再抬高 8dp，
        //     观感就是「带子又矮又靠上」（用户这次报的正是这个）。
        if (titleCollapse > 0f) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(
                        statusBarHeight + MeloXGlassHeaderScrimToolbarHeight +
                            MeloXGlassHeaderScrimBlurExtension
                    )
                    .align(Alignment.TopCenter)
                    .meloXTopFadeBackdrop(
                        // 玻璃带采「含列表」那份（列表滚到带子下面时糊的是真实内容）；
                        // 玻璃带自身在录制层外 ⇒ 无自引用环。
                        backdrop = chromeBandBackdrop,
                        progress = titleCollapse,
                        // 🔴 2026-12-13（用户：「有模糊没涂层，很奇怪，不能套用同样的数值吗」）：
                        //   这里原来写死 `Color.Black` —— 全 App 唯一一处不跟主题底色。
                        //   首页 / 设置页 / 歌曲库页 / 发现页一律传 `colorScheme.background`
                        //   ⇒ 浅色主题下它们糊出来是一片浅底（像有涂层），本页糊出来是
                        //   一团黑（像没涂层）。改成同一个来源，普通档涂层观感才对得上。
                        tint = MaterialTheme.colorScheme.background,
                        // 与其他页同口径：尾巴就是 `MeloXGlassHeaderScrimBlurExtension`(34dp)，
                        // 普通档由 `meloXTopFadeBackdrop` 内部再上收 8dp 裁短。
                        // ⛔ 不要再减 `MeloXTopBlurPlainLift`（那是 122dp 时代为了把带底
                        //   压到搜索框下方才减的；现在顶栏只剩工具栏，减了会短 8dp）。
                        plainTail = MeloXGlassHeaderScrimBlurExtension,
                    ),
            )
        }

            // 1. 顶部悬浮层：利用 zIndex(1f) 确保 Toolbar 和搜索栏永远盖在列表最上方
            // 圆钮在毛玻璃档读 `LocalMeloXBackdrop` ⇒ 必须 provide 本页那份 kyant 录制。
            CompositionLocalProvider(LocalMeloXBackdrop provides chromePageBackdrop) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // 状态栏内边距由顶栏自己吃（外层 Box 已不再整体下推）⇒ 列表才能滚到它下面。
                    .padding(top = statusBarHeight)
                    .zIndex(1f)
            ) {
                MeloXPlaylistToolbar(
                    foreground = foreground,
                    smallTitle = displayed.name,
                    smallSubtitle = displayed.creatorName.takeIf(String::isNotBlank)
                        ?: if (isAlbum) "专辑" else "歌单",
                    smallTitleProgress = titleCollapse,
                    barHeight = chromeBarHeight,
                    onLocateCurrent = if (!isAlbum && (currentIndex >= 0 || currentUnfilteredIndex >= 0)) {
                        { if (currentIndex < 0) searchQuery = ""; locateRequested = true }
                    } else null,
                    // ★ 2026-12-13（适配上游 0.8.0）：三连击工具栏空白区回到列表最上面。
                    onScrollToTop = { scope.launch { gridState.animateScrollToItem(0) } },
                    onBack = onBack,
                    showMore = true,
                    // 2026-12-17：⋯ 既是按钮，也是级联菜单的锚点（见 `moreMenuAnchor` 注释）。
                    moreMenuAnchor = moreMenuAnchor,
                    onMoreAnchorBounds = { moreAnchorBounds = it },
                    onMore = {
                        showPlaylistActions = true
                    },
                    chromeBackdrop = if (liquidChrome) chromeBackdrop else null,
                )

                if (MeloXSettingsRuntime.playlistSearchBarHidden) {
                    // 【隐藏式搜索栏】：利用动态 Height 实现完全折叠与展开
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(with(density) { searchOffset.value.toDp() })
                            .clipToBounds(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        MeloXPlaylistSearchField(
                            isAlbum = isAlbum,
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            foreground = foreground,
                            modifier = Modifier
                                .padding(start = 18.dp, end = 18.dp, bottom = 10.dp)
                                .height(44.dp)
                        )
                    }
                } else {
                    // 🔴 2026-12-13：常驻搜索框已移进列表（见 LazyVerticalGrid 第 0 项），
                    //   顶栏 Column 只剩工具栏 ⇒ 玻璃带高度回到工具栏口径。
                }
            } // 悬浮层 Column 结束
            } // CompositionLocalProvider（毛玻璃档圆钮的背板）结束



        val sync = providerSync
        val backingPlaylist = displayed.providerPlaylist
        if (sync != null && backingPlaylist != null && (showProviderRename || providerSyncTrack != null)) {
            val track = providerSyncTrack
            val memberSync = (sync as? PlaylistReorderCapability)?.takeUnless {
                it.allowsTrackReorderWithoutMembers && filteredSongs.none { row -> row.playlistMemberId != null }
            }
            val index = track?.let { selected ->
                filteredSongs.indexOfFirst { row ->
                    if (memberSync != null) {
                        selected.playlistMemberId != null && selected.playlistMemberId == row.playlistMemberId
                    } else row.id == selected.id
                }
            } ?: -1
            val canReorder = sortMode == MeloXPlaylistSortMode.Original && searchQuery.isBlank()
            fun canMoveTo(destination: Int) = canReorder && index >= 0 && destination in filteredSongs.indices &&
                (memberSync == null || filteredSongs[destination].playlistMemberId != null)
            val mutatePlaylist: (suspend () -> Unit) -> Unit = { block ->
                if (!providerSyncBusy) {
                    providerSyncBusy = true
                    providerSyncError = null
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { block() } }
                            .onSuccess {
                                showProviderRename = false
                                providerSyncTrack = null
                                refreshPlaylist()
                            }
                            .onFailure { providerSyncError = it.message }
                        providerSyncBusy = false
                    }
                }
            }
            fun moveTrackTo(destination: Int, before: Boolean) {
                if (!canMoveTo(destination)) return
                if (memberSync != null) {
                    val memberId = track?.playlistMemberId ?: return
                    val anchorId = filteredSongs[destination].playlistMemberId ?: return
                    mutatePlaylist { memberSync.movePlaylistMember(backingPlaylist, memberId, anchorId, before) }
                } else {
                    val current = track?.providerTrack ?: return
                    mutatePlaylist { sync.reorderPlaylistTrack(backingPlaylist, current, destination) }
                }
            }
            MeloXProviderPlaylistSyncSheet(
                title = displayed.name,
                trackName = track?.name,
                canRename = track == null,
                canDelete = track == null && sync.canDeletePlaylists,
                onDelete = {
                    if (!providerSyncBusy) {
                        providerSyncBusy = true
                        providerSyncError = null
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { sync.deletePlaylist(backingPlaylist) } }
                                .onSuccess {
                                    showProviderRename = false
                                    onBack()
                                }
                                .onFailure { providerSyncError = it.message }
                            providerSyncBusy = false
                        }
                    }
                },
                canRemove = track?.providerTrack != null &&
                    (sync !is PlaylistRemoveMemberCapability || sync.allowsUniqueTrackRemovalWithoutMembers || track.playlistMemberId != null),
                canMoveUp = canMoveTo(index - 1),
                canMoveDown = canMoveTo(index + 1),
                busy = providerSyncBusy,
                error = providerSyncError,
                onRename = { name -> mutatePlaylist { sync.renamePlaylist(backingPlaylist, name) } },
                onRemove = {
                    if (track != null) mutatePlaylist { removeProviderPlaylistSong(sync, backingPlaylist, track) }
                },
                onMoveUp = { moveTrackTo(index - 1, before = true) },
                onMoveDown = { moveTrackTo(index + 1, before = false) },
                onDismiss = {
                    showProviderRename = false
                    providerSyncTrack = null
                    providerSyncError = null
                },
            )
        }

        run {
            // 🔴 2026-12-17（用户：「给歌单页的 3 点菜单也装上 glasmio 的菜单，展开动效
            //   参考 cascading menu」）：原 `MeloXPlaylistActionsOverlay`（Material3 底部
            //   弹层）换成库的级联菜单 —— 从 ⋯ 按钮液体形变长出来，「排序」是二级级联项。
            MeloXPlaylistCascadingMenu(
                playlist = displayed,
                visible = showPlaylistActions,
                anchorBounds = moreAnchorBounds,
                menuAnchorState = moreMenuAnchor,
                onDismiss = { showPlaylistActions = false },
                onRefresh = { if (onRefreshProvidedSongs != null) onRefreshProvidedSongs() else scope.launch { refreshPlaylist() } },
                onBatchDownload = { showBatchDownload = true },
                onAnalyzePlaylist = {
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, MeloXPlaybackService::class.java).apply {
                            action = MeloXPlaybackService.ACTION_ANALYZE_PLAYLIST
                            putExtra(
                                MeloXPlaybackService.EXTRA_ANALYSIS_SOURCE,
                                MusicSource.Netease.storageValue,
                            )
                            putExtra(
                                MeloXPlaybackService.EXTRA_ANALYSIS_PLAYLIST_ID,
                                displayed.id.toString(),
                            )
                        },
                    )
                },
                sortMode = sortMode,
                onSortModeChanged = {
                    sortMode = it
                    // Commit immediately: leaving the detail page or process
                    // death must not lose the choice just made in the menu.
                    MeloXSettingsPreferences.setString(context, sortPreferenceKey, it.name)
                },
                providerCollection = isProviderCollection,
                canDownload = canDownloadCollection,
                onEdit = if (providerSync != null && !isAlbum) ({ showProviderRename = true }) else null,
                onShare = {
                    if (providerAlbum != null) {
                        shareProviderAlbum(context, providerAlbum)
                    } else if (isAlbum) {
                        MeloXNeteaseResourceShareActivity.launch(
                            context, "album", displayed.id, displayed.name,
                            "https://music.163.com/album?id=${displayed.id}",
                        )
                    } else {
                        sharePlaylistFromDetail(context, displayed, collectionSource)
                    }
                },
                playlistManagement = !isAlbum,
            )
            MeloXBatchDownloadSheet(
                songs = songs,
                sourcePlaylist = MeloXDownloadPlaylistRef(
                    id = displayed.id,
                    name = displayed.name,
                    artworkUrl = displayed.coverUrl,
                ),
                visible = showBatchDownload,
                onDismiss = { showBatchDownload = false },
            )
            val actionSong = selectedTrackAction
            if (actionSong != null) {
                MeloXSongActionsOverlay(
                    song = actionSong,
                    queue = songs,
                    visible = true,
                    onDismiss = { selectedTrackAction = null },
                    sourcePlaylist = MeloXDownloadPlaylistRef(
                        id = displayed.id,
                        name = displayed.name,
                        artworkUrl = displayed.coverUrl,
                    ),
                    sourceOwnedPlaylistId = ownedPlaylistId,
                    onEditPlaylistTrack = if (providerSync != null) ({ providerSyncTrack = actionSong }) else null,
                    onSourcePlaylistChanged = {
                        selectedTrackAction = null
                        scope.launch { refreshPlaylist() }
                    },
                )
            }
        }
    }
    }
}

/**
 * Injects the app-owned favorites playlist at the top of Library → Playlists.
 * It is backed by [MeloXUnifiedFavorites] and is shown even when no provider is
 * logged in, so the local-only playlist never disappears with an account.
 */
private fun NeteaseLibrarySnapshot.withUnifiedFavorites(context: Context): NeteaseLibrarySnapshot {
    val local = meloxUnifiedFavoritesEntry(context)
    return copy(playlists = listOfNotNull(local) + playlists.filterNot { it.isMeloXLocal })
}

internal fun meloxUnifiedFavoritesEntry(context: Context): NeteasePlaylistSummary? =
    MeloXUnifiedFavorites.playlistSummary(context)?.let(MeloXLegacyUiBridge::unifiedFavorites)

private fun NeteaseLibrarySnapshot.withSongLiked(song: SearchSong, liked: Boolean): NeteaseLibrarySnapshot =
    copy(
        likedSongs = if (liked) {
            listOf(song) + likedSongs.filterNot { it.id == song.id }
        } else {
            likedSongs.filterNot { it.id == song.id }
        },
    )

/**
 * 把「刚拉到的快照」与本机上次缓存对账，**禁止自动刷新无故缩小收藏列表**。
 *
 * 背景（2026-10-19 用户报障「在 MeloX 喜欢的歌曲，过一段时间就被移除」）：
 * 收藏列表只有两个数据源 —— `/api/song/like/get`（id 列表）与
 * `/api/v3/song/detail`（元数据）。两者都是网络读取，任何一次「少返回」都会被
 * 当成「用户取消了收藏」而**永久写进缓存**，于是歌就真的没了（下次刷新拿的是被
 * 污染的缓存基准，越滚越小）。
 *
 * 判据只看一件事：**服务端自己报的曲目数**。
 * 「我喜欢的音乐」歌单的 `trackCount` 由 `/api/user/playlist` 一并返回，和 ids 两次
 * 请求互不依赖。若它 ≥ 本次拿到的歌曲数，说明列表本应有这么多，是**本次快照残缺**，
 * 就保留缓存里缺失的那些；只有当服务端也认为「确实变少了」（`trackCount` ≤ 本次条数），
 * 才接受缩小 —— 这样「在别处取消收藏」照样能生效，不会留下幽灵。
 *
 * @param fresh 本次网络快照。
 * @param cached 本机上次成功落盘的快照（拿不到时为 null）。
 */
private fun reconcileLikedSongs(
    fresh: NeteaseLibrarySnapshot,
    cached: NeteaseLibrarySnapshot?,
): NeteaseLibrarySnapshot {
    val cachedSongs = cached?.likedSongs.orEmpty()
    // 没有基准，或本次没变少 ⇒ 直接信本次结果（正常路径零改动）。
    if (cachedSongs.isEmpty() || fresh.likedSongs.size >= cachedSongs.size) return fresh
    // 「我喜欢的音乐」是 specialType == 5 的系统歌单，比靠 playlists 列表顺序取
    // firstOrNull() 稳：顺序一旦变化就取错歌单，trackCount 判据随之全错，可能把
    // 缓存里的歌误判为「已移除」。先按 specialType 定位，找不到再退回 likedPlaylistId。
    val likedPlaylist = fresh.playlists.firstOrNull { it.specialType == 5 }
        ?: fresh.playlists.firstOrNull { it.id == fresh.likedPlaylistId }
    val serverCount = likedPlaylist?.trackCount
    // serverCount == null：连「我喜欢的音乐」都没解析到 ⇒ 本次快照不可信，宁可保留
    // 缓存里的歌（与之前一致：null 时不截断）。serverCount <= 本次条数：服务端自认
    // 完整 ⇒ 信本次，不回灌。
    if (serverCount != null && serverCount <= fresh.likedSongs.size) return fresh
    val present = fresh.likedSongs.mapTo(HashSet(fresh.likedSongs.size)) { it.id }
    val missing = cachedSongs.filterNot { it.id in present }
    if (missing.isEmpty()) return fresh
    return fresh.copy(likedSongs = fresh.likedSongs + missing)
}

/**
 * 歌单详情版的同一道护栏：`/api/v6/playlist/detail` 拿到 `trackIds` 后还要按批补
 * `song/detail`，任何一个 id 解析失败都会被 `mapNotNull` 静默丢掉。用在「我喜欢的音乐」
 * 这类用户天天看的大列表上，丢了就等于「歌被移除」⇒ 用缓存的详情把缺口补回来。
 *
 * 判据同样只有 `trackCount`：服务端认为还有更多（`trackCount > 本次条数`）才补。
 */
private fun reconcilePlaylistDetail(
    fresh: NeteasePlaylistDetail,
    cached: NeteasePlaylistDetail?,
): NeteasePlaylistDetail {
    val cachedSongs = cached?.songs.orEmpty()
    if (cachedSongs.isEmpty() || fresh.songs.size >= cachedSongs.size) return fresh
    if (fresh.summary.trackCount <= fresh.songs.size) return fresh
    val present = fresh.songs.mapTo(HashSet(fresh.songs.size)) { it.id }
    val missing = cachedSongs.filterNot { it.id in present }
    if (missing.isEmpty()) return fresh
    return fresh.copy(songs = fresh.songs + missing)
}

/**
 * 双击 / 三连击计数（适配上游 0.8.0）。
 *
 * 计数在**最后一次抬手后的 doubleTapTimeout** 内结束后统一派发：三连击不会先跑一次
 * 双击（否则列表会先跳到正在播放、再弹回顶部）。
 */
private fun Modifier.meloXMultiTapGesture(
    onDoubleTap: (() -> Unit)?,
    onTripleTap: (() -> Unit)?,
): Modifier = if (onDoubleTap == null && onTripleTap == null) {
    this
} else {
    // key 用 Unit：手势计数器不能因为重组（lambda 每次都是新实例）被重置。
    pointerInput(Unit) {
        awaitEachGesture {
            var taps = 0
            var pendingDown = false
            while (true) {
                if (!pendingDown) {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                }
                val up = waitForUpOrCancellation()
                pendingDown = false
                if (up == null || up.isConsumed) break
                taps++
                if (taps >= 3) break
                pendingDown = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                    !awaitFirstDown(requireUnconsumed = false).isConsumed
                } ?: false
                if (!pendingDown) break
            }
            when {
                taps >= 3 -> onTripleTap?.invoke()
                taps == 2 -> onDoubleTap?.invoke()
            }
        }
    }
}

@Composable
private fun MeloXPlaylistToolbar(
    foreground: Color,
    onBack: () -> Unit,
    showMore: Boolean = true,
    onMore: () -> Unit,
    // 🔴 2026-12-13（用户：「小标题分两行，第一行歌单名（如果超长就可滚动），第二行创建人」）：
    //   折叠后出现在按钮行中间的标题。第一行超长走 `basicMarquee` 横向滚动，第二行创建人。
    smallTitle: String? = null,
    smallSubtitle: String? = null,
    /** 0 = 完全透明（hero 还在），1 = 完全显示（hero 已滚出）。 */
    smallTitleProgress: Float = 1f,
    /** 按钮行高：按顶栏档位取，保证圆钮与带底同心。 */
    barHeight: Dp = 58.dp,
    onLocateCurrent: (() -> Unit)? = null,
    // ★ 2026-12-13（适配上游 0.8.0）：三连击顶部空白区的动作（回到列表最上面）。
    //   上游把原来那枚「定位正在播放」文字按钮改成手势：双击定位、三连击回顶。
    onScrollToTop: (() -> Unit)? = null,
    // 🔴 2026-12-13：液态档的 glasmio 背板（录了流光 + 图例层）。null ⇒ 退回
    //   MeloX 自写玻璃圆钮（毛玻璃档 / 极端兜底），与换材质前一致。
    chromeBackdrop: GlasmioBackdrop? = null,
    // 🔴 2026-12-17（用户：「给歌单页的 3 点菜单也装上 glasmio 的菜单」）：
    //   ⋯ 按钮同时是 glasmio 级联菜单的**锚点**：
    //     · `glasmioMenuAnchor` 给按钮建立 source portal ⇒ 按钮像素被模糊/缩小吸进菜单
    //       （库 `LiquidMenuMorphSurface.drawSourceForeground`，不是自研）；
    //     · `onMoreAnchorBounds` 把按钮真实窗口矩形上报给菜单 ⇒ 菜单从这枚按钮长出来。
    //   两枚参数都由详情页持有，与菜单侧共用**同一个** state。
    moreMenuAnchor: GlasmioMenuAnchorState? = null,
    onMoreAnchorBounds: ((Rect) -> Unit)? = null,
) {
    // 🔴🔴 2026-12-15（用户：「歌单页的怎么还是浅色模式是白的，浅色模式应该是黑的」）：
    //   上一版把这里统一成 [meloXChromeIconColor]（参数 = **封面调色板**的深浅）⇒ 浅色主题下
    //   遇到深封面，顶栏返回键 / 更多 / 随机**仍然是白的**，与其它详情页（跟主题走）不统一。
    //   现在顶栏与 hero 圆钮的**图标**统一跟**主题**：浅色黑 / 深色浅。
    //   `foreground` 继续服务 hero 上的文字与玻璃容器（它们贴在封面上，必须跟封面深浅）。
    // ⚠ 2026-12-16 修正：本页按封面取色套了一层深色 scheme，`MaterialTheme.colorScheme
    //   .onSurface` 在浅色主题下也是白的（红米实测返回键仍白）⇒ 必须用 **App 级**判据。
    val chromeTint = if (com.lladlam.melox.ui.theme.meloXAppAppearanceIsDark()) {
        Color.White
    } else {
        Color.Black
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            // 🔴 2026-12-13（用户：「按钮被你搞得奇形怪状，然后点不了了」）：
            //   原来是 `.padding(vertical = 7.dp)` —— 普通档 barHeight = 54dp 时
            //   内容区只剩 40dp < 44dp 的圆钮 ⇒ 圆被压成椭圆、可点区被父裁剪 ⇒
            //   「形状怪 + 点不动」。去掉垂直内边距，圆钮由 CenterVertically 居中，
            //   普通档上下自然留 5dp、渐进档 9dp。
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (chromeBackdrop != null) {
            MeloXChromeIconButton(
                onClick = onBack,
                glassBackdrop = chromeBackdrop,
                size = MeloXTopBarButtonSize,
                tint = chromeTint,
            ) {
                MeloXBackGlyph(Modifier.size(22.dp), chromeTint)
            }
        } else {
            MeloXGlassCircleButton(
                foreground = foreground,
                size = MeloXTopBarButtonSize,
                lift = MeloXTopBarButtonLift,
                onClick = onBack,
            ) {
                MeloXBackGlyph(Modifier.size(22.dp), chromeTint)
            }
        }

        // ★ 2026-12-13（适配上游 0.8.0）：顶部空白区双击定位到正在播放、三连击回到列表最上面。
        //   原先这里是一个「定位正在播放」文字按钮，只在有正在播放曲目时才出现，还占掉
        //   分享 / 更多左边的整块宽度；改成手势后按钮行只剩两枚圆钮，标题区也干净了。
        //   ⚠ 手势只挂在**空白区**，不挂整条 toolbar：否则会和返回 / 分享 / 更多抢手势。
        //   ⚠ `rememberUpdatedState`：手势计数器用 `pointerInput(Unit)` 常驻（不能因重组
        //     重置），lambda 每次重组都是新实例 ⇒ 必须经 State 读最新那份。
        val locateAction = rememberUpdatedState(onLocateCurrent)
        val topAction = rememberUpdatedState(onScrollToTop)
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .meloXMultiTapGesture(
                    onDoubleTap = { locateAction.value?.invoke() },
                    onTripleTap = { topAction.value?.invoke() },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // 折叠小标题：两行（歌单名 / 创建人）。只在 hero 滚出后才渐显，避免与
            // 页面里的大标题同时出现。⛔ 不用 `AnimatedVisibility`：这里要的是
            // 跟手透明度，不是入场动画。
            if (smallTitle != null && smallTitleProgress > 0f) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .graphicsLayer { alpha = smallTitleProgress },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = smallTitle,
                        // 超长时自动横向滚动（未溢出则静止）。
                        modifier = Modifier.fillMaxWidth().basicMarquee(),
                        color = chromeTint,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    if (!smallSubtitle.isNullOrBlank()) {
                        Text(
                            text = smallSubtitle,
                            modifier = Modifier.fillMaxWidth(),
                            color = chromeTint.copy(alpha = .62f),
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // 🔴 2026-12-13（用户：「把歌单页的分享按钮去掉，只保留更多图标，且这个图标
        //   换成 glasmio 的液态和图标，图标颜色是黑色」）：
        //   · 分享按钮整颗删掉 —— 页面内的分享入口仍在 hero / 更多菜单里；
        //   · 更多按钮不再用「•••」文字，改用 glasmio 的 `SfIcon(SfSymbol.Ellipsis)`
        //     （与底栏、搜索框同一条渲染路径：字形来自 MeloX 品牌合并字体，经
        //     `GlasmioIconProvider` 注入；⛔ 不 provide 会回退 Material 字形）；
        //   · 图标颜色固定黑色（用户指定），不再跟封面色/红色。
        if (showMore) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 🔴 2026-12-17：⋯ 按钮挂锚点。
                //   ⚠ 只认**非退化**矩形：按下瞬间库的 source preview 会把按钮缩到 0，
                //     此刻读到的 0×0 会把菜单顶到屏幕左上角（播放页踩过同一个坑）。
                val moreAnchorModifier = if (moreMenuAnchor != null) {
                    Modifier
                        .glasmioMenuAnchor(moreMenuAnchor)
                        .onGloballyPositioned { coords ->
                            val anchor = coords.boundsInWindow()
                            if (anchor.width > 1f && anchor.height > 1f) onMoreAnchorBounds?.invoke(anchor)
                        }
                } else {
                    Modifier
                }
                if (chromeBackdrop != null) {
                    MeloXChromeIconButton(
                        onClick = onMore,
                        glassBackdrop = chromeBackdrop,
                        modifier = moreAnchorModifier,
                        size = MeloXTopBarButtonSize,
                        tint = chromeTint,
                    ) {
                        MeloXMoreGlyph(chromeTint)
                    }
                } else {
                    MeloXGlassCircleButton(
                        foreground = foreground,
                        size = MeloXTopBarButtonSize,
                        lift = MeloXTopBarButtonLift,
                        modifier = moreAnchorModifier,
                        onClick = onMore,
                    ) {
                        MeloXMoreGlyph(chromeTint)
                    }
                }
            }
        }
    }
}

/**
 * 「更多」图标 —— glasmio 官方 `SfIcon(SfSymbol.Ellipsis)`。
 *
 * 🔴 2026-12-13（用户：「这个图标换成 glasmio 的液态和图标，图标颜色是黑色」）：
 *   原来是一段「•••」`Text`（红色、13.5sp、加粗 + 字距）—— 三个点的形状/间距/粗细
 *   都跟底栏那套 glasmio 图标不是一家。
 *   `SfIcon` 的字形靠 `LocalGlasmioSymbolTypeface` 取字体，歌单页作用域没有 provide
 *   ⇒ 必须用 [GlasmioIconProvider] 注入**品牌合并字体**（与底栏同源），否则库会回退
 *   成 Material 字形，形状和粗细都变。
 *   颜色固定**黑色**（用户指定）—— ⛔ 不读 `LocalContentColor`：毛玻璃档的
 *   `MeloXGlassCircleButton` 不 provide contentColor，会拿到主题 onBackground
 *   （深色主题下是白）⇒ 两档颜色不一致。
 *
 * 🔴 2026-12-14（用户：「按钮里的图标颜色要统一好，分深浅色模式，不要同时出现黑和白」）：
 *   上面那条「固定黑色」被推翻 —— 深色封面的歌单页上，黑色「更多」压在深色玻璃带上
 *   几乎看不见，而同排的返回键是白的 ⇒ 一屏黑白并存。现在颜色由调用方传入
 *   （[meloXChromeIconColor] 的结果），与返回 / 随机 / 折叠标题同一个来源。
 *   ⛔ 仍然不读 `LocalContentColor`（理由同上：毛玻璃档没 provide，两档会不一致）。
 */
@Composable
private fun MeloXMoreGlyph(tint: Color) {
    val ctx = LocalContext.current
    val symbolTypeface = remember(ctx) { MeloSfTypefaceCache.obtainBrandMerged(ctx) }
    GlasmioIconProvider(symbolTypeface = symbolTypeface) {
        SfIcon(
            symbol = SfSymbol.Ellipsis,
            contentDescription = null,
            tint = tint,
            size = 22.dp,
            weight = FontWeight.Medium,
        )
    }
}

@Composable
private fun MeloXPlaylistSearchField(
    isAlbum: Boolean,
    value: String,
    onValueChange: (String) -> Unit,
    foreground: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(glassColor(foreground)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MeloXSearchGlyph(
            modifier = Modifier
                .padding(start = 14.dp)
                .size(20.dp),
            color = foreground,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    stringResource(if (isAlbum) R.string.artist_search_in_album else R.string.library_search_in_playlist),
                    color = foreground.copy(alpha = 0.46f),
                    fontSize = 17.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = foreground,
                    fontSize = 17.sp,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MeloXStandardPlaylistHero(
    playlist: NeteasePlaylistSummary,
    tracks: List<SearchSong>,
    foreground: Color,
    secondary: Color,
    sourceLabel: String,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    isSaved: Boolean,
    showSaveAction: Boolean,
    onToggleSaved: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    // 调用方可覆盖共享元素 key：首页/发现页的卡片与这里配对的 key
    // 必须带 collection 前缀，否则同一首页里两个 block 含同一歌单时
    // 同一作用域内会出现重复 key。
    // null ⇒ 不挂共享元素（首页「卡片展开成全屏」入口：整页已经在做等比缩放，
    //         这里再飞一次封面就是两条动效叠加）。
    artworkSharedKey: String? = null,
    // 首页「卡片展开」入口专用：把封面在**根坐标系**里的矩形回报给上层。
    //
    // 用途：展开动画要保证「e=0 那一帧，本页的封面正好压在源卡封面的位置上」——
    // 只有拿到封面的真实位置，页面才能既不缩放变形、又从封面原地长出来。
    // 其它入口传 null ⇒ 这条回调不存在，零开销。
    onArtworkBounds: ((Rect) -> Unit)? = null,
    // 首页「卡片展开」入口专用：封面**位图真的可以画了**（加载成功，或彻底失败）时回调一次。
    //
    // 为什么需要：详情页是点开才组合的，hero 的 `AsyncImage` 要走一次异步解码。
    // 展开动画要是先开跑，开头那几帧窗口里画的是**占位灰块**（源卡已被盖住），
    // 读起来就是「卡片先变成一块灰、再长出页面」——用户 2026-11-08 报「不是从那个地方展开」。
    // 拿到这个信号之前：host 不推进度、本页也不画 ⇒ 屏幕上原样保留源卡，等图就位再原地长出来。
    onArtworkReady: (() -> Unit)? = null,
    // 🔴 2026-12-13：液态档的 glasmio 背板（录了流光 + 图例层）。null ⇒ 随机圆钮
    //   退回 MeloX 自写玻璃（毛玻璃档 / 极端兜底）。
    chromeBackdrop: GlasmioBackdrop? = null,
) {
    // 🔴 2026-12-15：hero 圆钮（随机 / 收藏）的图标与顶栏同一来源 —— 跟**主题**，
    //   浅色黑 / 深色浅；`foreground` 只负责 hero 文字与玻璃容器色。
    // ⚠ 2026-12-16 修正：本页按封面取色套了一层深色 scheme，`MaterialTheme.colorScheme
    //   .onSurface` 在浅色主题下也是白的（红米实测返回键仍白）⇒ 必须用 **App 级**判据。
    val chromeTint = if (com.lladlam.melox.ui.theme.meloXAppAppearanceIsDark()) {
        Color.White
    } else {
        Color.Black
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val artworkSize = minOf(maxWidth * 0.68f, 300.dp)
        var descriptionExpanded by remember(playlist.id) { mutableStateOf(false) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 26.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val sharedArtworkModifier = if (artworkSharedKey != null) {
                with(sharedTransitionScope) {
                    Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(
                            key = artworkSharedKey,
                        ),
                        animatedVisibilityScope = animatedVisibilityScope,
                        // ⚠ 必须显式传：默认是渐近弹簧，会「追动靶」并在整页滑入结束的瞬间被硬切
                        //   补齐 —— 用户报的「最后一帧横移调整位置」。见 [MeloXPageBoundsTransform]。
                        boundsTransform = MeloXPageBoundsTransform,
                        renderInOverlayDuringTransition = true,
                        zIndexInOverlay = 1f,
                    )
                }
            } else {
                Modifier
            }

            // 阴影必须留在 sharedElement 修饰链之外。写在 sharedElement 之后的
            // elevation 会被当作元素内容一起画进过渡 overlay，返回时在封面四周
            // 留下一圈黑色投影（浅色背景上混成暗框）。外层 Box 承担阴影，
            // 静态观感不变，共享元素只剩图片本身。
            Box(
                modifier = Modifier
                    .size(artworkSize)
                    .let {
                        if (onArtworkBounds != null) {
                            it.onGloballyPositioned { p -> onArtworkBounds(p.boundsInRootUnclipped()) }
                        } else {
                            it
                        }
                    }
                    .shadow(
                        elevation = 12.dp,
                        shape = RoundedCornerShape(12.dp),
                        // clip=true keeps the platform shadow on the rounded
                        // outline instead of the rectangular layer bounds.
                        clip = true,
                        ambientColor = Color.Black.copy(alpha = 0.12f),
                        spotColor = Color.Black.copy(alpha = 0.12f),
                    ),
            ) {
                AsyncImage(
                    model = originalArtwork(playlist.coverUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    // 位图就绪（成功/失败都算）→ 通知上层可以开始展开动画。
                    onSuccess = { onArtworkReady?.invoke() },
                    onError = { onArtworkReady?.invoke() },
                    modifier = sharedArtworkModifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp)),
                )
            }

            Text(
                text = playlist.name,
                modifier = Modifier.padding(top = 24.dp, start = 24.dp, end = 24.dp),
                color = foreground,
                fontSize = 22.sp,
                lineHeight = 27.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = playlist.creatorName.ifBlank { sourceLabel },
                modifier = Modifier.padding(top = 8.dp),
                color = foreground,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            val count = playlist.trackCount.takeIf { it > 0 } ?: tracks.size
            val plays = if (MeloXSettingsRuntime.showPlaylistPlayCount && playlist.playCount > 0) {
                stringResource(R.string.library_play_count_suffix, compactPlayCount(playlist.playCount))
            } else ""
            Text(
                text = stringResource(R.string.player_track_count, count) + plays,
                modifier = Modifier.padding(top = 7.dp),
                color = secondary,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )

            Row(
                modifier = Modifier.padding(top = 17.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (chromeBackdrop != null) {
                    MeloXChromeIconButton(
                        onClick = { if (tracks.isNotEmpty()) onShuffle() },
                        glassBackdrop = chromeBackdrop,
                        size = 54.dp,
                        // 🔴 2026-12-15：与顶栏同口径（跟主题，不跟封面调色板）。
                        tint = chromeTint,
                    ) {
                        MeloXSymbolIcon(
                            symbol = MeloXSymbol.Shuffle,
                            modifier = Modifier.size(26.dp),
                            color = foreground,
                            iconSize = 22.sp,
                        )
                    }
                } else {
                    MeloXGlassCircleButton(
                        foreground = foreground,
                        size = 54.dp,
                        enabled = tracks.isNotEmpty(),
                        onClick = onShuffle,
                    ) {
                        MeloXSymbolIcon(
                            symbol = MeloXSymbol.Shuffle,
                            modifier = Modifier.size(26.dp),
                            color = foreground,
                            iconSize = 22.sp,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(140.dp)
                        .height(50.dp)
                        .meloXLiquidButton(
                            shape = RoundedCornerShape(25.dp),
                            enabled = tracks.isNotEmpty(),
                            tint = if (foreground == Color.White) Color.White else Color.Black,
                            surfaceColor = if (foreground == Color.White) {
                                Color.White.copy(alpha = 0.82f)
                            } else {
                                Color.Black.copy(alpha = 0.82f)
                            },
                            lensRadius = 12.dp,
                            refractionHeight = 20.dp,
                        )
                        .clickable(enabled = tracks.isNotEmpty(), onClick = onPlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        MeloXSymbolIcon(
                            symbol = MeloXSymbol.Play,
                            modifier = Modifier.size(19.dp),
                            color = if (foreground == Color.White) Color.Black else Color.White,
                            variant = MeloXSymbolVariant.Fill,
                            iconSize = 19.sp,
                        )
                        Text(
                            stringResource(R.string.action_play),
                            color = if (foreground == Color.White) Color.Black else Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                if (showSaveAction) {
                    if (chromeBackdrop != null) {
                        // 🔴 2026-12-18：与左侧随机图标同口径 —— 液态档用 glasmio 玻璃钮，
                        //   毛玻璃档退回自写玻璃圆钮（材质选择一致）。
                        MeloXChromeIconButton(
                            onClick = onToggleSaved,
                            glassBackdrop = chromeBackdrop,
                            size = 54.dp,
                            tint = chromeTint,
                        ) {
                            if (isSaved) MeloXCheckGlyph(Modifier.size(24.dp), foreground)
                            else MeloXPlusGlyph(Modifier.size(26.dp), foreground)
                        }
                    } else {
                        MeloXGlassCircleButton(
                            foreground = foreground,
                            size = 54.dp,
                            onClick = onToggleSaved,
                        ) {
                            if (isSaved) MeloXCheckGlyph(Modifier.size(24.dp), foreground)
                            else MeloXPlusGlyph(Modifier.size(26.dp), foreground)
                        }
                    }
                }
            }

            playlist.description
                ?.takeUnless { description ->
                    description.isBlank() || description.equals("null", ignoreCase = true)
                }
                ?.let { description ->
                    Text(
                        text = description,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 24.dp)
                            .clickable { descriptionExpanded = !descriptionExpanded },
                        color = secondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        maxLines = if (descriptionExpanded) 12 else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
        }
    }
}

@Composable
private fun MeloXPlaylistTrackRow(
    song: SearchSong,
    index: Int,
    foreground: Color,
    showMore: Boolean = true,
    isAlbum: Boolean = false,
    isCurrent: Boolean = false,
    onClick: () -> Unit,
    onMore: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayLast: () -> Unit,
    endAction: MeloXSwipeAction?,
) {
    val titleColor = if (isCurrent) meloXAccent(if (foreground == Color.White) Color.Black else Color.White) else foreground
    MeloXSwipeActionRow(
        startActions = listOf(
            MeloXSwipeAction(stringResource(R.string.player_play_next), MeloXSymbol.Next, Color(0xFF8E5AF7), onPlayNext),
            MeloXSwipeAction(stringResource(R.string.artist_play_later), MeloXSymbol.Queue, Color(0xFFFF9F0A), onPlayLast),
        ),
        endActions = listOfNotNull(endAction),
        startFullSwipeActionIndex = if (MeloXSettingsRuntime.swipeFullAction == MeloXSwipeFullAction.AddToQueue) 1 else 0,
        onClick = onClick,
        onLongClick = if (showMore) onMore else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 【核心逻辑分流】
            if (isAlbum || !MeloXSettingsRuntime.playlistShowArtwork) {
                // ➔ 分支 1：如果是专辑或用户关闭了歌单封面，完美还原以前的“大数字 + 歌曲名”排版
                Text(
                    text = "${index + 1}",
                    modifier = Modifier.width(40.dp),
                    color = foreground.copy(alpha = 0.48f),
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Text(
                    text = song.name,
                    modifier = Modifier.weight(1f),
                    color = titleColor,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                // ➔ 分支 2：如果是歌单，采用“封面 + 歌名/歌手”的现代排版
                AsyncImage(
                    model = thumbnailArtwork(song.artworkUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = song.name,
                        color = titleColor,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        maxLines = 1, // 性能优化：强制单行
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = song.artists,
                        color = foreground.copy(alpha = 0.48f),
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        maxLines = 1, // 性能优化：强制单行
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MeloXGlassCircleButton(
    foreground: Color,
    size: Dp,
    enabled: Boolean = true,
    /** 额外上移量（顶栏圆钮传 [MeloXTopBarButtonLift]；hero 里的 54dp 不传）。 */
    lift: Dp = 0.dp,
    // 2026-12-17：⋯ 圆钮要把 glasmio 菜单锚点挂在按钮节点上（见 `MeloXPlaylistToolbar`）。
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(size)
            .offset(y = -lift)
            .meloXLiquidButton(
                shape = CircleShape,
                enabled = enabled,
                // 🔴 2026-12-13（用户：「材质选择了毛玻璃，返回按钮的模糊度好像没有跟随」）：
                //   涂层从 0.48 收到顶栏普通档的 0.35，并显式传毛玻璃档的糊度 / 饱和
                //   （默认吃 `spec.blurRadius` = 2dp —— 毛玻璃档没有 lens 撑场面 ⇒ 等于没糊）。
                surfaceColor = glassColor(foreground).copy(alpha = MeloXTopBlurPlainTintAlpha),
                lensRadius = 11.dp,
                refractionHeight = 18.dp,
                frostedBlurRadius = MeloXTopBlurPlainRadiusKyant,
                frostedSaturation = MeloXTopBlurPlainSaturation,
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

private fun glassColor(foreground: Color): Color =
    if (foreground == Color.White) Color.Black.copy(alpha = 0.22f)
    else Color.White.copy(alpha = 0.64f)

@Composable
private fun MeloXPlayGlyph(modifier: Modifier, color: Color) {
    Canvas(modifier.meloXIconDrawingScale()) {
        val path = Path().apply {
            moveTo(size.width * 0.24f, size.height * 0.12f)
            lineTo(size.width * 0.86f, size.height * 0.50f)
            lineTo(size.width * 0.24f, size.height * 0.88f)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
private fun MeloXPlusGlyph(modifier: Modifier, color: Color) {
    Canvas(modifier.meloXIconDrawingScale()) {
        val stroke = size.minDimension * 0.11f
        val half = size.width * 0.30f
        drawLine(color, Offset(center.x - half, center.y), Offset(center.x + half, center.y), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(center.x, center.y - half), Offset(center.x, center.y + half), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
private fun MeloXCheckGlyph(modifier: Modifier, color: Color) {
    Canvas(modifier.meloXIconDrawingScale()) {
        val stroke = size.minDimension * 0.13f
        val p = Path().apply {
            moveTo(size.width * 0.22f, size.height * 0.53f)
            lineTo(size.width * 0.44f, size.height * 0.75f)
            lineTo(size.width * 0.80f, size.height * 0.25f)
        }
        drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun MeloXBackGlyph(modifier: Modifier, color: Color) {
    Canvas(modifier.meloXIconDrawingScale()) {
        val stroke = size.minDimension * 0.14f
        val p = Path().apply {
            moveTo(size.width * 0.67f, size.height * 0.14f)
            lineTo(size.width * 0.32f, size.height * 0.50f)
            lineTo(size.width * 0.67f, size.height * 0.86f)
        }
        drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}

@Composable
private fun MeloXSearchGlyph(modifier: Modifier, color: Color) {
    Canvas(modifier.meloXIconDrawingScale()) {
        val stroke = size.minDimension * 0.11f
        drawCircle(
            color = color,
            radius = size.minDimension * 0.30f,
            center = Offset(size.width * 0.42f, size.height * 0.40f),
            style = Stroke(width = stroke),
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.62f, size.height * 0.61f),
            end = Offset(size.width * 0.86f, size.height * 0.85f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun MeloXShareGlyph(modifier: Modifier, color: Color) {
    Canvas(modifier.meloXIconDrawingScale()) {
        val stroke = size.minDimension * 0.09f
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.20f, size.height * 0.40f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.60f, size.height * 0.50f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.08f),
            style = Stroke(width = stroke),
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.50f, size.height * 0.63f),
            end = Offset(size.width * 0.50f, size.height * 0.12f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        val arrow = Path().apply {
            moveTo(size.width * 0.34f, size.height * 0.28f)
            lineTo(size.width * 0.50f, size.height * 0.11f)
            lineTo(size.width * 0.66f, size.height * 0.28f)
        }
        drawPath(arrow, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}

@Composable
private fun MeloXShuffleGlyph(modifier: Modifier, color: Color) {
    Canvas(modifier.meloXIconDrawingScale()) {
        val stroke = size.minDimension * 0.095f
        val top = Path().apply {
            moveTo(size.width * 0.10f, size.height * 0.28f)
            cubicTo(
                size.width * 0.34f, size.height * 0.28f,
                size.width * 0.54f, size.height * 0.72f,
                size.width * 0.78f, size.height * 0.72f,
            )
        }
        val bottom = Path().apply {
            moveTo(size.width * 0.10f, size.height * 0.72f)
            cubicTo(
                size.width * 0.34f, size.height * 0.72f,
                size.width * 0.54f, size.height * 0.28f,
                size.width * 0.78f, size.height * 0.28f,
            )
        }
        drawPath(top, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        drawPath(bottom, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        val a1 = Path().apply {
            moveTo(size.width * 0.70f, size.height * 0.17f)
            lineTo(size.width * 0.89f, size.height * 0.28f)
            lineTo(size.width * 0.70f, size.height * 0.39f)
        }
        val a2 = Path().apply {
            moveTo(size.width * 0.70f, size.height * 0.61f)
            lineTo(size.width * 0.89f, size.height * 0.72f)
            lineTo(size.width * 0.70f, size.height * 0.83f)
        }
        drawPath(a1, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        drawPath(a2, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}

private fun playlistArtworkSharedKey(playlistId: Long): String =
    "library-playlist-artwork-$playlistId"

private fun formatDuration(milliseconds: Long): String {
    val totalSeconds = milliseconds.coerceAtLeast(0L) / 1_000L
    return "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

@Composable
private fun compactPlayCount(value: Long): String {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return android.icu.text.CompactDecimalFormat.getInstance(
        locale, android.icu.text.CompactDecimalFormat.CompactStyle.SHORT
    ).format(value)
}

internal fun sharePlaylistFromDetail(context: android.content.Context, playlist: NeteasePlaylistSummary, source: MusicSource? = null) {
    val providerPlaylist = playlist.providerPlaylist
    if (providerPlaylist == null && source == null) {
        com.lladlam.melox.ui.sharing.MeloXNeteaseResourceShareActivity.launch(
            context = context,
            type = "playlist",
            id = playlist.id,
            title = playlist.name,
            url = "https://music.163.com/playlist?id=${playlist.id}",
        )
        return
    }

    val text = buildString {
        append(providerPlaylist?.title ?: playlist.name)
        val creator = providerPlaylist?.creatorName ?: playlist.creatorName
        if (creator.isNotBlank()) append(" · ").append(creator)
        append('\n').append(providerPlaylist?.id?.sourceId?.displayName ?: source?.displayName.orEmpty())
    }
    val intent = android.content.Intent.createChooser(
        android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, text)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        },
        "分享歌单",
    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun shareProviderAlbum(context: android.content.Context, album: MusicAlbumSummary) {
    val text = buildString {
        append(album.title)
        val artists = album.artists.joinToString(" / ") { it.name }
        if (artists.isNotBlank()) append(" · ").append(artists)
        append('\n').append(album.id.sourceId.displayName)
    }
    val intent = android.content.Intent.createChooser(
        android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, text)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        },
        "分享专辑",
    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

/**
 * 动画期间背景降级用的「下半段色」。
 *
 * 只把亮度压一档、色相不动：与 [MeloXDetailPalette.background] 组成竖向渐变，
 * 观感接近流光常见的上亮下暗，切换回流光时不跳。
 */
private fun paletteFallbackDarken(color: Color): Color {
    val t = if (color.luminance() > 0.5f) 0.18f else 0.30f
    return Color(color.red * (1f - t), color.green * (1f - t), color.blue * (1f - t), color.alpha)
}
