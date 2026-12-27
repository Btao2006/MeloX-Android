package com.lladlam.melox.ui.discovery

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onGloballyPositioned
import com.lladlam.melox.ui.animation.boundsInRootUnclipped
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.lladlam.melox.core.network.thumbnailArtwork
import com.lladlam.melox.R
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.animation.meloXPageEnter
import com.lladlam.melox.ui.animation.meloXPageExit
import com.lladlam.melox.ui.glass.MeloXGlassHeaderScrim
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXIosTopBar
import com.lladlam.melox.ui.glass.meloXScrollEdgeContentFade
import com.lladlam.melox.ui.glass.rememberMeloXHeaderCollapse
import com.lladlam.melox.ui.glass.rememberMeloXHeaderScrollEdge
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Apple Music "New" feed: every discovery category is a section with a
 * horizontal rail of large editorial cards and a chevron that opens the full
 * category grid.
 */
@Composable
internal fun SonifyExploreFeed(
    categories: List<String>,
    plugin: com.lladlam.melox.core.music.model.SourceId? = null,
    load: suspend (String) -> List<DiscoveryCollection>,
    onCollection: (DiscoveryCollection) -> Unit,
    // 2026-12-16：AM 外观「点卡片 -> 详情页」卡片展开（与首页 / 资料库同一套）。
    sourceArtworkHiddenKey: String? = null,
    onCardBounds: ((DiscoveryCollection, Rect) -> Unit)? = null,
) {
    val data = remember { mutableStateMapOf<String, List<DiscoveryCollection>>() }
    val loading = remember { mutableStateMapOf<String, Boolean>() }
    val errors = remember { mutableStateMapOf<String, String?>() }
    val scope = rememberCoroutineScope()
    var moreCategory by rememberSaveable { mutableStateOf<String?>(null) }

    // 分类卡片和「查看更多」共用加载状态。切换页面时可复用同一分类的请求和结果。
    fun requestCategory(category: String) {
        if (data.containsKey(category) || loading[category] == true) return
        loading[category] = true
        errors.remove(category)
        scope.launch {
            try {
                data[category] = load(category).distinctBy { it.key }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                errors[category] = failure.message ?: "加载失败"
            } finally {
                loading[category] = false
            }
        }
    }

    BackHandler(enabled = moreCategory != null) { moreCategory = null }
    val pageBackground = MaterialTheme.colorScheme.background
    // 🔴 2026-11-18（Apple 外观接入 glasmio 渐进模糊）：feed 主列表与 MeloX 外观
    //   四页同构 —— `statusBarsPadding()` 移除外层，状态栏避让走 contentPadding，
    //   内容滚动时可穿入状态栏区域供录制层采样；顶部渐进模糊 scrim 悬浮。
    val feedListState = rememberLazyListState()
    val feedStatusBarTop = rememberMeloXStableStatusBarHeight()
    val feedCollapse = rememberMeloXHeaderCollapse(feedListState)
    val feedEdge = rememberMeloXHeaderScrollEdge(feedListState)
    val feedBackdrop = rememberGlasmioLayerBackdrop()
    AnimatedContent(
        targetState = moreCategory,
        transitionSpec = {
            if (targetState != null) {
                (meloXPageEnter(veilColor = pageBackground) togetherWith
                    meloXPageExit(toRight = false)).using(null)
            } else {
                (meloXPageEnter(fromRight = false, veilColor = pageBackground) togetherWith
                    meloXPageExit(toRight = true)).using(null)
            }
        },
        label = "SonifyExplorePage",
    ) { selectedCategory ->
        if (selectedCategory != null) {
            SonifyExploreCategoryPage(
                category = selectedCategory,
                items = data[selectedCategory].orEmpty(),
                loading = loading[selectedCategory] == true,
                error = errors[selectedCategory],
                onBack = { moreCategory = null },
                onCollection = onCollection,
                onLoad = { requestCategory(selectedCategory) },
            )
        } else {
            Box(Modifier.fillMaxSize().background(pageBackground)) {
                // ── 录制层（官方结构：链上只挂 layerBackdrop + track）──
                Box(
                    Modifier
                        .fillMaxSize()
                        .glasmioLayerBackdrop(feedBackdrop)
                        .glasmioTrackBackdropPosition(feedBackdrop),
                ) {
                    // 录制层内不透明实底（官方 GlasmioPageBody 结构）。
                    Box(Modifier.fillMaxSize().background(pageBackground))
                    // 前景内容渐隐（录制层**内部**子层，渐隐带 = 状态栏 + 62dp）。
                    Box(
                        Modifier
                            .fillMaxSize()
                            .meloXScrollEdgeContentFade(feedEdge, feedStatusBarTop),
                    ) {
                        LazyColumn(
                            state = feedListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                top = feedStatusBarTop + 18.dp,
                                bottom = MeloXBottomContentClearance + 90.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(26.dp),
                        ) {
                            item("ExploreTitle") {
                                MeloXIosTopBar(
                                    title = "新发现",
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    collapseProgress = feedCollapse,
                                )
                            }
                            if (plugin != null) item("extensions") {
                                com.lladlam.melox.ui.plugin.PluginUiEntries(com.lladlam.melox.core.plugin.PluginUiSlot.Explore, owner = plugin, groupedRows = true)
                                if (categories.isEmpty()) Text("此音源未提供发现内容", Modifier.padding(20.dp))
                            }
                            categories.forEach { category ->
                                item("section-$category") {
                                    ExploreCategorySection(
                                        category = category,
                                        items = data[category],
                                        loading = loading[category] == true,
                                        error = errors[category],
                                        onCollection = onCollection,
                                        sourceArtworkHiddenKey = sourceArtworkHiddenKey,
                                        onCardBounds = onCardBounds,
                                        onMore = { moreCategory = category },
                                        onLoad = { requestCategory(category) },
                                    )
                                }
                            }
                        }
                    }
                }
                // 🔴 2026-11-18：悬浮顶栏（渐进模糊玻璃 + 折叠小标题）。
                MeloXGlassHeaderScrim(
                    title = "新发现",
                    backdrop = feedBackdrop,
                    collapseProgress = feedCollapse,
                    blurProgress = feedEdge,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }
}


@Composable
private fun ExploreCategorySection(
    category: String,
    items: List<DiscoveryCollection>?,
    loading: Boolean,
    error: String?,
    onCollection: (DiscoveryCollection) -> Unit,
    onMore: () -> Unit,
    onLoad: () -> Unit,
    // 2026-12-16：卡片展开（见 ExploreHeroCard 同名参数）。
    sourceArtworkHiddenKey: String? = null,
    onCardBounds: ((DiscoveryCollection, Rect) -> Unit)? = null,
) {
    LaunchedEffect(category) { onLoad() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).clickable(onClick = onMore),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            category.removeSuffix("歌单"),
            fontSize = 23.sp,
            lineHeight = 27.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        MeloXSymbolIcon(
            symbol = MeloXSymbol.ChevronRight,
            modifier = Modifier.height(20.dp).width(20.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .35f),
        )
    }
    Spacer(Modifier.height(10.dp))
    when {
        !items.isNullOrEmpty() -> {
            val pager = rememberPagerState(pageCount = { items.size })
            val screenWidth = LocalConfiguration.current.screenWidthDp.dp
            val factor = if (category == "推荐歌单") .90f else (1f / 3f)
            val cardWidth = ((screenWidth - 40.dp) * factor).coerceAtLeast(60.dp)
            val compact = factor < .5f
            HorizontalPager(
                state = pager,
                pageSize = PageSize.Fixed(cardWidth),
                contentPadding = PaddingValues(horizontal = 20.dp),
                pageSpacing = 12.dp,
                key = { items[it].key },
            ) { page ->
                val playlist = items[page]
                val collection = remember(playlist) { playlist }
                ExploreHeroCard(
                    playlist = playlist,
                    category = category,
                    cardWidth = cardWidth,
                    compact = compact,
                    onCollection = onCollection,
                    hideArtwork = sourceArtworkHiddenKey != null &&
                        collection.key == sourceArtworkHiddenKey,
                    onCardBounds = onCardBounds?.let { cb -> { rect -> cb(collection, rect) } },
                )
            }
        }
        loading -> Box(
            Modifier.fillMaxWidth().height(180.dp),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f)) }
        error != null -> Text("$error · 点击重试", Modifier.clickable { onLoad() }.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        else -> Text("暂无内容", Modifier.padding(horizontal = 20.dp))
    }
}

@Composable
private fun ExploreHeroCard(
    playlist: DiscoveryCollection,
    category: String,
    cardWidth: androidx.compose.ui.unit.Dp,
    compact: Boolean,
    onCollection: (DiscoveryCollection) -> Unit,
    // 2026-12-16：AM 外观「点卡片 -> 详情页」卡片展开（与首页 / 资料库同一套几何）。
    //   卡片把**整卡矩形**报给 host 当展开起点；`hideArtwork` 期间不画封面
    //   （窗口里已有一份，否则屏幕上两份同样的图）。
    //   ⚠ 发现页的卡是 300:356 的长方卡（不是方封面）⇒ 起点矩形用**整卡**尺寸；
    //     `meloXCardExpandFrame` 的窗口本来就是「源卡矩形 → 整屏」的 lerp，
    //     hero 那一侧由详情页自己回报 ⇒ 公式不用改。
    hideArtwork: Boolean = false,
    onCardBounds: ((Rect) -> Unit)? = null,
) {
    var cardBounds by remember(playlist.key) { mutableStateOf(Rect.Zero) }
    Box(
        Modifier
            .width(cardWidth)
            .aspectRatio(300f / 356f)
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (onCardBounds != null) {
                    // 每次布局后刷新（与首页卡同一口径）：点击时直接取，不受 exit 动画影响。
                    Modifier.onGloballyPositioned { cardBounds = it.boundsInRootUnclipped() }
                } else {
                    Modifier
                },
            )
            .clickable {
                onCardBounds?.invoke(cardBounds)
                onCollection(playlist)
            },
    ) {
        AsyncImage(
            model = thumbnailArtwork(playlist.artworkUrl),
            contentDescription = playlist.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (hideArtwork) 0f else 1f },
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.35f to Color.Transparent,
                    1f to Color.Black.copy(alpha = .92f),
                ),
            ),
        )
        Column(
            Modifier.align(Alignment.BottomStart).padding(if (compact) 8.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 4.dp),
        ) {
            Text(
                category.removeSuffix("歌单").uppercase(),
                color = Color.White.copy(alpha = .68f),
                fontSize = if (compact) 7.sp else 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = .6.sp,
            )
            Text(
                playlist.title,
                color = Color.White,
                fontSize = if (compact) 12.sp else 21.sp,
                lineHeight = if (compact) 14.sp else 25.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SonifyExploreCategoryPage(
    category: String,
    items: List<DiscoveryCollection>,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onCollection: (DiscoveryCollection) -> Unit,
    onLoad: () -> Unit,
) {
    LaunchedEffect(category) { onLoad() }
    // 🔴 2026-11-18（Apple 外观接入 glasmio 渐进模糊）：分类子页与 feed 同构。
    //   返回行 + 大标题移入网格头部（随内容滚走），顶部留玻璃 scrim（折叠后
    //   小标题 + 返回键淡入）。状态栏避让走 contentPadding，滚动内容穿入状态栏
    //   区域供录制层采样（官方 GlasmioPageBody 结构，否则状态栏 = 不透明色块）。
    val gridState = rememberLazyGridState()
    val gridStatusBarTop = rememberMeloXStableStatusBarHeight()
    val gridCollapse = rememberMeloXHeaderCollapse(gridState)
    val gridEdge = rememberMeloXHeaderScrollEdge(gridState)
    val gridBackdrop = rememberGlasmioLayerBackdrop()
    val pageBackground = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(pageBackground)) {
        // ── 录制层（官方结构：链上只挂 layerBackdrop + track）──
        Box(
            Modifier
                .fillMaxSize()
                .glasmioLayerBackdrop(gridBackdrop)
                .glasmioTrackBackdropPosition(gridBackdrop),
        ) {
            Box(Modifier.fillMaxSize().background(pageBackground))
            Box(
                Modifier
                    .fillMaxSize()
                    .meloXScrollEdgeContentFade(gridEdge, gridStatusBarTop),
            ) {
                if (items.isEmpty() && loading) {
                    Column(Modifier.fillMaxSize()) {
                        // 空态/加载态也提供返回入口（grid 头部返回键只在有数据时存在）。
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, top = gridStatusBarTop, end = 20.dp)
                                .height(56.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(42.dp).clickable(onClick = onBack),
                                contentAlignment = Alignment.Center,
                            ) {
                                MeloXSymbolIcon(
                                    MeloXSymbol.ChevronLeft,
                                    Modifier.size(22.dp),
                                    MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Box(Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (items.isEmpty()) {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, top = gridStatusBarTop, end = 20.dp)
                                .height(56.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(42.dp).clickable(onClick = onBack),
                                contentAlignment = Alignment.Center,
                            ) {
                                MeloXSymbolIcon(
                                    MeloXSymbol.ChevronLeft,
                                    Modifier.size(22.dp),
                                    MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Box(Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                            Text(
                                error ?: "暂无内容",
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f),
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            top = gridStatusBarTop + 18.dp,
                            end = 20.dp,
                            bottom = MeloXBottomContentClearance,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        item(key = "category-header", span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(42.dp).clickable(onClick = onBack),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    MeloXSymbolIcon(
                                        MeloXSymbol.ChevronLeft,
                                        Modifier.size(22.dp),
                                        MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    category.removeSuffix("歌单"),
                                    // 大标题折叠动画（与 MeloXIosTopBar 同款参数：
                                    // alpha 1→0、scale 1→0.96、blur 6dp、上移 10dp）。
                                    modifier = Modifier
                                        .graphicsLayer {
                                            val c = gridCollapse.coerceIn(0f, 1f)
                                            alpha = 1f - c
                                            val scale = 1f - .04f * c
                                            scaleX = scale
                                            scaleY = scale
                                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f)
                                        }
                                        .blur(6.dp * gridCollapse.coerceIn(0f, 1f))
                                        .offset(y = (-10).dp)
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        items(items, key = { it.key }) { playlist ->
                            Column(
                                Modifier.clickable { onCollection(playlist) },
                            ) {
                                AsyncImage(
                                    model = thumbnailArtwork(playlist.artworkUrl),
                                    contentDescription = playlist.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)),
                                )
                                Text(
                                    playlist.title,
                                    modifier = Modifier.padding(top = 6.dp),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    playlist.creatorName,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
        // 🔴 2026-11-18：悬浮顶栏（渐进模糊玻璃 + 折叠小标题 + 返回键淡入）。
        MeloXGlassHeaderScrim(
            title = category.removeSuffix("歌单"),
            backdrop = gridBackdrop,
            collapseProgress = gridCollapse,
            blurProgress = gridEdge,
            modifier = Modifier.align(Alignment.TopCenter),
            navigation = {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    MeloXSymbolIcon(
                        MeloXSymbol.ChevronLeft,
                        Modifier.size(20.dp),
                        MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
        )
    }
}
