package com.lladlam.melox.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lladlam.melox.R
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.network.MeloXSearchKind
import com.lladlam.melox.core.network.NeteaseUniversalSearchClient
import com.lladlam.melox.playback.MeloXPlaybackModeRuntime
import com.lladlam.melox.playback.PlaybackTrackIdentity
import com.lladlam.melox.ui.collection.MeloXCollectionDetailActivity
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.glasmio.LocalGlasmioBackdrop
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.MaterialTheme
import com.lladlam.melox.ui.glass.LocalPlayerGlasmioBackdrop
import com.lladlam.melox.ui.glass.MeloXGlasmioCaptureWhile
import io.github.neoruaa.glasmio.glass.rememberCrossWindowBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.ProvideGlassMaterialContext
import io.github.neoruaa.glasmio.glass.render.rememberGlassMaterialContext

/** 歌名菜单点击后、菜单完全卸载前的命中闸门（与 ⋯ 菜单同源，见 [MeloXQuickMenuHitGateMs]）。 */
private const val TitleMenuHitGateMs = 620L

/** Player hosts provide this so a title-menu destination can collapse first. */
internal val LocalMeloXPlayerCollapse = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Tap on the now-playing title opens the liquid-glass menu with the same
 * Glasmio morph as the ellipsis menu (artist / album / current queue).
 *
 * 🔴 2026-11-13（用户：「给点击歌名呼出的菜单也添加这个菜单动画，菜单材质也替换成这样」）：
 *   旧的 `Popup + MeloXGlassCard` 是 kyant0 材质 + scale/fade，与 ⋯ 菜单（Glasmio
 *   `GlasmioMenu` 液体形变）不是一套。这里照 ⋯ 的同款接线整体替换：
 *     · 歌名 Column 点击时把窗口 rect bind 进 `LocalGlasmioTitleMenuAnchor`；
 *     · `GlasmioMenu(menuAnchorState, externalAnchorBounds, anchor={})` 由库内部完成
 *       `LiquidMenuMorphMotion`（小圆 → 椭圆膨胀 → 圆角矩形）+ 同源玻璃材质
 *       （背板 = `LocalGlasmioBackdrop.current`，播放页场景）。
 *   ⛔ 不写任何 Animatable/spring/scale/blur —— 用户明令禁止自研动画。
 *   ⚠ 命中闸门与 ⋯ 菜单同源：展开/收起 morph 期间内容层压一块透明拦截，防误触。
 */
@Composable
internal fun MeloXPlaybackTitleMenu(
    state: MeloXPlaybackUiState,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    titleSize: TextUnit = 20.sp,
    titleLineHeight: TextUnit = 24.sp,
    artistSize: TextUnit = 18.sp,
    artistLineHeight: TextUnit = 22.sp,
    showHeartModeLabel: Boolean = false,
    horizontalPadding: Dp = 0.dp,
    // 🔴 2026-12-14（Classic 外壳接入）：iOS 外壳的标题画在封面图上 ⇒ 恒白色；
    //   Classic 外壳的标题画在浅色页面底上 ⇒ 必须取 `onSurface`。
    //   默认值保持白色，iOS 三处调用零改动。
    titleColor: Color = Color.White,
    artistColor: Color = titleColor.copy(alpha = .64f),
) {
    val context = LocalContext.current
    val app = context.applicationContext
    // 上游 0.7.5：播放页宿主提供「先收起播放器」回调（详情页跳转前收起，避免两页叠开）。
    val collapsePlayer = LocalMeloXPlayerCollapse.current
    val sheet = com.lladlam.melox.ui.player.sheet.LocalPlayerSheet.current
    val scope = rememberCoroutineScope()
    val client = remember(app) {
        NeteaseUniversalSearchClient(cookieProvider = { NeteaseSessionStore.readCookie(app) }, context = app)
    }
    // 🔴 2026-12-15（用户：「正常是玻璃通透带折射，现在的是白色和灰色不透明」）：
    //   `isMeloXDarkTheme()` 看的是**App 主题**，玩家页是深色封面、App 却是浅色主题
    //   ⇒ 取到浅色玻璃（#F8F8FA@0.64 + 黑字），叠在深色封面上就是一块奶白不透明板。
    //   glasmio demo 的菜单开在深色页 + 深色主题，用的就是暗玻璃；播放页恒深色，
    //   这里固定取暗色板（与歌词/队列等播放页弹层同口径）。
    val glassColors = remember {
        // 🔴 2026-12-15（口径回正）：此前把 container 压到 0.18 是为了补偿
        //   「背板是空图层」——玻璃底下什么都没有，只能靠调容器色硬凑。
        //   现在背板已换成源窗口 PixelCopy 快照（真页面），这个补偿反而破坏了
        //   库的合成比例 ⇒ 回到库的原生配色，不做任何本地覆盖。
        defaultGlassColors(isDark = true)
    }
    // 🔴🔴 2026-12-14（用户：「点击歌名和三点菜单呼出的菜单适配 glasmio 液态材质」）：
    //   原来这里读 `LocalGlasmioBackdrop`（App 根节点那份**底栏 chrome** 录制层）——
    //   它录的是底部胶囊栏那一小片，菜单弹在屏幕中部时采到的是一片空白 ⇒ 真机看到
    //   一块纯白圆角卡片（已截图实证）。
    //   播放页真正录制整屏的是 `LocalPlayerGlasmioBackdrop`（`glasmioPlayerBackdrop`），
    //   播放页内其它玻璃弹层（音质浮层 / 音频输出面板 / SelectionMenu / GlassSheet）
    //   全都优先读它 —— 菜单跟随同一优先级。
    //   另外菜单是 **Popup 独立窗口**，必须 `rememberCrossWindowBackdrop` 做窗口坐标换算，
    //   否则采样矩形整个错位（同 `MeloXGlasmioSelectionMenu:46` 的既有口径）。
    //   `MeloXGlasmioCaptureWhile(expanded)` 负责在菜单打开期间把播放页录制打开 ——
    //   播放页的录制层是按 capture 计数门控挂载的，没人请求时一点都不录。
    val fallbackBackdrop = rememberCanvasBackdrop(MaterialTheme.colorScheme.background)
    // 🔴 2026-12-15（真机实证）：这里**不再自己包 `rememberCrossWindowBackdrop`**。
    //   口径照抄本仓已验证可用的 `MeloXGlasmioPageBackdropHost:102/106`：
    //     · `LocalBlurBackdrop` ← **原始 LayerBackdrop**（`GlasmioMenu` 默认参数读它，
    //       库内部自己用 `rememberStationaryBackdrop` 做窗口换算，只换算一次）；
    //     · `LocalGlassBackdrop` ← `rememberCrossWindowBackdrop(原始层)`（摊平给行高光）。
    //   原来两个 local 都塞「调用点已包过的 CrossWindow」⇒ 坐标被换算了两次，
    //   采样矩形整体偏移 + 低清 ⇒ 真机就是那块阶梯状灰板。
    val rawBackdrop = LocalPlayerGlasmioBackdrop.current ?: fallbackBackdrop
    val crossWindowBackdrop = rememberCrossWindowBackdrop(rawBackdrop)
    // 🔴🔴 2026-12-15（品红探针实证）：录制层跨窗口重放只带出矢量内容（封面/背景模糊层全丢），
    //   玻璃采不到东西只能吐中性灰 ⇒ 优先用源窗口 PixelCopy 拍平的整窗快照。
    val snapshotBackdrop = com.lladlam.melox.ui.glass.rememberPlayerSnapshotBackdrop()
    val glassBackdrop = snapshotBackdrop ?: crossWindowBackdrop
    val blurBackdrop = snapshotBackdrop ?: rawBackdrop
    // 🔴🔴 2026-12-15（真机实证：菜单弹出来了，但歌名/歌手文字原地不动，完全没有 glasmio
    //   那种「文字缩小 + 变淡 + 被吸进菜单」）：**锚点实例对不上**。
    //   · 文字 Column 挂的是 `ownTitleAnchor`（portal 建在这枚上）；
    //   · 菜单侧原来取 `LocalGlasmioTitleMenuAnchor.current ?: MeloXQuickTitleAnchorState`，
    //     而这个 local 在本仓**从来没有被 provide 过** ⇒ 菜单拿到的是单例。
    //   ⇒ 单例上没有 portal、也没被库 `acquire`，于是：
    //       · `LiquidMenuMorphSurface.drawSourceForeground` 首行 `sourcePortal ?: return` 直接返回；
    //       · `Modifier.glasmioMenuAnchor` 里 `if (!state.isLiveSourceHidden || state.portal == null)
    //         drawLayer(...)` 永远不进隐藏分支。
    //     表现就是「菜单长出来，锚点文字纹丝不动」。
    //   ✅ 改成**同一枚实例**：菜单与文字共用 `ownTitleAnchor`。库自己 acquire →
    //     `isLiveSourceHidden = true` ⇒ 活像素让位给 portal，morph 期由库把文字像素
    //     缩小 / 模糊 / 平移进菜单 —— 与 demo 的 `Default ⌄` 完全同一条代码路径，
    //     本文件仍然零动画代码（不写任何 scale / alpha / spring）。
    //   ⚠ 每处调用各自 `remember` 一枚，多套 Scene 常驻互不污染（原来单例的初衷也满足了）。
    // 🔴 2026-11-17（用户：「歌名歌手也跟按钮一样下沉缩小」）：
    //   与 ⋯ 按钮（MeloXCircleIconButton）同款 source preview 接线 ——
    //   每处组合各自 remember 一枚独立 anchor，文字 Column 挂 `glasmioMenuAnchor`：
    //   ① 点击时 bind 自己真实坐标（每处独立 ⇒ 多套 Scene 常驻互不污染）；
    //   ② 录制文字像素建 standalone portal ⇒ 库 LiquidMenuMorphSurface 在 morph 期
    //      把歌名/歌手文字「下沉+模糊+缩小」吸进菜单。
    //   ⚠ 不再经 `titleController` 中转：菜单与文字必须是**同一枚实例**（见上），
    //     中转只会把 source 与 menu 拆到两枚 state 上，反而断掉 portal。
    val ownTitleAnchor = rememberGlasmioMenuAnchorState()
    // 声明成可空只是为了让下面既有的 `anchorState != null` 守卫保持原样（永不为 null）。
    val anchorState: GlasmioMenuAnchorState? = ownTitleAnchor
    val titleAnchorModifier = Modifier.glasmioMenuAnchor(ownTitleAnchor)
    // shader 预热：库在 toolbarGroup!=null 时才自动预热，播放页不在 toolbar 内 ⇒ 显式预热。
    LaunchedEffect(ownTitleAnchor) {
        withContext(Dispatchers.Default) { ownTitleAnchor.prewarmShaders() }
    }
    var expanded by remember { mutableStateOf(false) }
    // 菜单打开期间把播放页录制打开（播放页录制层按 capture 计数门控挂载）。
    MeloXGlasmioCaptureWhile(expanded)
    var anchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // 🔴 2026-11-13（任务 6 的同类问题）：歌名菜单的 `expanded` 是 `remember`（非 saveable），
    //   MainActivity 声明 `configChanges` ⇒ 转屏后组合保留、expanded 仍 true，而 Popup 的
    //   锚点坐标（`anchor`）已按旧朝向布局作废 ⇒ 菜单残留在旧位置。与 ⋯ 菜单同款修法：
    //   观察 orientation，翻转即强制收起（Popup 内部状态，秒归位，无残影）。
    val titleMenuConfiguration = LocalConfiguration.current
    val titleMenuOrient = titleMenuConfiguration.orientation
    LaunchedEffect(titleMenuOrient) {
        if (expanded) expanded = false
    }
    var detail by remember(state.mediaId) { mutableStateOf<SearchSong?>(null) }
    var resolving by remember(state.mediaId) { mutableStateOf(false) }
    var failed by remember(state.mediaId) { mutableStateOf(false) }

    val neteaseId = remember(state.mediaId) {
        PlaybackTrackIdentity.decode(state.mediaId.orEmpty())
            ?.takeIf { it.sourceId.builtIn == com.lladlam.melox.core.music.model.MusicSource.Netease }
            ?.value?.toLongOrNull()
    }

    suspend fun resolvedDetail(): SearchSong? {
        detail?.let { return it }
        val id = neteaseId ?: return null
        resolving = true
        val loaded = runCatching { client.songDetail(id) }.getOrNull()
        detail = loaded
        failed = loaded == null
        resolving = false
        return loaded
    }

    var navigating by remember { mutableStateOf(false) }
    fun openDetail(kind: MeloXSearchKind, close: () -> Unit) {
        if (navigating || !expanded) return
        navigating = true
        val mediaId = state.mediaId
        scope.launch {
            try {
                val song = resolvedDetail() ?: return@launch
                val id = (if (kind == MeloXSearchKind.Artists) song.artistId else song.albumId) ?: return@launch
                if (!expanded || state.mediaId != mediaId) return@launch
                expanded = false
                close()
                // The popup owns a copy of the title until its exit morph releases the anchor.
                androidx.compose.runtime.snapshotFlow {
                    expanded || (!ownTitleAnchor.isAcquired && !ownTitleAnchor.isLiveSourceHidden)
                }.first { it }
                androidx.compose.runtime.withFrameNanos { }
                if (expanded || state.mediaId != mediaId) return@launch
                val open: () -> Unit = {
                    if (kind == MeloXSearchKind.Artists) MeloXCollectionDetailActivity.launchArtist(context, id)
                    else MeloXCollectionDetailActivity.launchAlbum(context, id)
                }
                if (sheet != null) sheet.collapseThenNavigate(open) else {
                    collapsePlayer?.invoke()
                    open()
                }
            } finally {
                navigating = false
            }
        }
    }

    LaunchedEffect(expanded, neteaseId) {
        if (expanded && neteaseId != null && detail == null) resolvedDetail()
    }

    // shader 预热：与 ⋯ 菜单同源（GlasmioMenu 只在 toolbarGroup!=null 时预热，
    // 歌名菜单不在 toolbar 内，须显式预热，否则第一次展开首帧编译卡顿）。
    LaunchedEffect(anchorState) {
        anchorState?.let { withContext(Dispatchers.Default) { it.prewarmShaders() } }
    }

    // 命中闸门（同 ⋯ 菜单）：动画期间内容不可点。
    var interactionArmed by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            kotlinx.coroutines.delay(TitleMenuHitGateMs)
            interactionArmed = true
        } else {
            interactionArmed = false
        }
    }

    val itemCount = 3
    // 🔴🔴 2026-12-15（用户：「歌手菜单的菜单排版，播放列表那一行太小了，相较于其他行」）：
    //   库的 `GlasmioMenu` 在**不传 heightOverride** 时按 `44.dp * itemCount` 估高
    //   （`IosMenus.kt:886` → `paddedMenuHeight(44.dp.roundToPx() * itemCount)`），
    //   而**带副标题**的行实际高 56dp（`menuItemHeight = 44.dp + 12.dp`，`IosMenus.kt:1388`）。
    //   本菜单三行全部带副标题（李荣浩 / 我不难过 / N 首）⇒ 内容 168dp > 容器 152dp，
    //   于是最后一行（前往播放列表）被压扁、副标题被裁掉 —— 观感就是「这一行明显小一号」。
    //   ✅ 按库自己的两个规则把高度算准：行高统一 56dp（库的「带副标题」行高），
    //      容器 = 内容 + 上下各 10dp（`paddedMenuHeight`）。
    //   ⚠ 只用库公开参数（`rowHeight` / `heightOverride`），不写任何动画或自绘几何。
    val titleMenuRowHeight = 56.dp
    val titleMenuHeight = titleMenuRowHeight * itemCount + 20.dp

    // 🔴🔴 2026-12-15（用户：「正常是玻璃通透带折射，现在的是白色和灰色不透明」）：
    //   除了配色/外观，库内部还会读 **`LocalGlassBackdrop` / `LocalBlurBackdrop`**
    //   （行高光、source portal、材质的二次采样都走这两个 local）。
    //   本仓所有能正常出玻璃的弹层（`MeloXGlassSheet:78`、`MeloXGlasmioAlertDialog:108`、
    //   `MeloXGlasmioSelectionMenu:52`）都显式把**跨窗口**背板铺进去；只有这两个播放页菜单
    //   漏了 ⇒ 内部拿走的是 App 级 chrome 录制层（底栏那一小条），采到的是一片中性灰
    //   ⇒ 真机上就是「白/灰不透明卡片」。
    CompositionLocalProvider(
        LocalGlassColors provides glassColors,
        // 🔴 2026-12-15（真机实测：改 container 0.18→0.54 像素只差 1 ⇒ 容器色是死参数）：
        //   面板的观感由 `glassDiffusion`（Clear↔Tinted）决定，它才是模糊/通透的总闸门。
        //   原生默认 0.5 在深色页上把背板糊成中灰（实测 out≈0.126*page+62，对比度被压 8 倍）。
        LocalGlassAppearance provides GlassAppearance(glassDiffusion = 0.15f),
        LocalGlassBackdrop provides glassBackdrop,
        LocalBlurBackdrop provides blurBackdrop,
    ) {
        // 🔴 2026-12-15：与项目内正常出玻璃的 `MeloXGlasmioPageBackdropHost:110` /
        //   `MeloXGlasmioAlertDialog:107` 一比一对齐 —— 材质上下文必须在弹层里铺开。
        val materialContext = rememberGlassMaterialContext(inheritLuminance = false)
        ProvideGlassMaterialContext(materialContext) {

        Box(modifier) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(titleAnchorModifier)
                    .onGloballyPositioned { coordinates: LayoutCoordinates ->
                        anchor = coordinates.boundsInWindow()
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = neteaseId != null || state.queue.isNotEmpty(),
                    ) {
                        // 🔴 与 ⋯ 按钮同款：点击时才把当前窗口 rect bind 进 anchor，
                        //   隐藏态/布局期不写（多枚锚点常驻时互不污染，见 ⋯ 按钮注释）。
                        //   ⚠ 菜单与本 Column 共用同一枚 `ownTitleAnchor` ⇒ bind 进来库就能
                        //     `acquire` 到 source，morph 期文字像素由库吸进菜单。
                        anchor?.let { ownTitleAnchor.bind(null, it) }
                        expanded = true
                    }
                    .padding(horizontal = horizontalPadding),
            ) {
                // 本地一致性：全仓其余 18 处心动模式标签都用 heartModeEnabled（设置一开就显示），
                // 上游此处用 heartModeActive（队列真正生效才显示）。统一取本地语义。
                if (showHeartModeLabel && MeloXPlaybackModeRuntime.heartModeEnabled) {
                    Text("心动模式", color = Color(0xFFFF7BA5), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                val trackTitle = if (state.isInTransition) state.incomingTitle.ifBlank { state.title } else state.title
                Text(
                    text = trackTitle.ifBlank {
                        stringResource(if (state.queue.isEmpty()) R.string.player_idle_title else R.string.player_now_playing)
                    },
                    color = titleColor,
                    fontSize = titleSize,
                    lineHeight = titleLineHeight,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (state.isInTransition) state.incomingArtist else state.artist,
                    color = artistColor,
                    fontSize = artistSize,
                    lineHeight = artistLineHeight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // 🔴🔴 2026-11-13（与 ⋯ 菜单 QuickMenu 完全同款的**常驻组合**）：
            //   ⛔ 不能 `if (expanded) GlasmioMenu(...)` —— 那会在 `expanded=false`
            //   时**直接卸载 Popup**，库内的液滴收场 morph（LiquidMenuMorphMotion
            //   收回动画 + `popupAlive` 延时置 false）根本来不及跑，菜单「啪」一下
            //   消失、也没有「溶回锚点」的过程。QuickMenu 的做法是 GlasmioMenu
            //   **常驻组合、只改 expanded 参数**，库内部完成展开/收场全流程。
            //   这里同样常驻：`popupAlive=false` 时库不弹 Popup；`externalAnchorBounds`
            //   在未展开（未 acquire）时为 null，库走 own-anchor 空闭包分支不弹窗，
            //   均安全。点击歌名时 bind 锚点 → 库 acquire → 弹液滴菜单。
            if (anchorState != null) {
                GlasmioMenu(
                    expanded = com.lladlam.melox.ui.glass.playerGlassReady(expanded),
                    onExpandedChange = { newExpanded ->
                        if (newExpanded) {
                            // 🔴 2026-11-16（打断动画）：收起动画中点中歌名（锚点 rect）
                            //   ⇒ 反向重开。库豁免层回调 true，此刻 Popup 还活着（popupAlive
                            //   =true），isAcquired 也未 release ⇒ 库走「Reopening during
                            //   collapse retains the live contour and every velocity」
                            //   （IosMenus.kt:520）——从当前形态立即反向展开。
                            //   ⛔ 不能只置 expanded=true：收起分支已把 morphSourceBounds
                            //     清空、锚 point 已归零，必须先重新 bind 当前 rect。
                            anchor?.let { anchorState?.bind(null, it) }
                            expanded = true
                        } else {
                            expanded = false
                        }
                    },
                    itemCount = itemCount,
                    // 🔴 2026-12-15：三行都带副标题 ⇒ 必须显式给高度，否则库按 44dp×3 估高，
                    //   最后一行被压扁（见 titleMenuRowHeight 的注释）。
                    heightOverride = titleMenuHeight,
                    // demo MenusDemo 原样：库 state 同时供 source 与 Popup 定位。
                    menuAnchorState = anchorState,
                    externalAnchorBounds = anchorState.bounds,
                    anchor = {},
                    // 🔴🔴 morphFromAnchor 不传 ⇒ 库默认 true ⇒ `LiquidMenuMorphMotion`
                    //   原生液体形变（与 ⋯ 菜单同一套动画），⛔ 别设 false（那会退回
                    //   DropdownMorphSpring 的 scale+fade，用户已否定）。
                ) { menuBackdrop, close ->
                    // 🔴 2026-12-15：照 demo `MenusDemo` 原样——直接把行摆在库的
                    //   ColumnScope 里；尺寸/圆角/滚动由库决定。
                    Column {
                            TitleMenuRow(
                                backdrop = menuBackdrop,
                                rowHeight = titleMenuRowHeight,
                                // 2026-11-17（用户：图标与右边 ⋯ 大菜单同名选项保持一致）
                                symbol = MeloXSymbol.Person,
                                title = stringResource(R.string.player_go_artist_short),
                                subtitle = detail?.artists?.takeIf(String::isNotBlank) ?: state.artist,
                                enabled = neteaseId != null,
                            ) {
                                openDetail(MeloXSearchKind.Artists, close)
                            }
                            TitleMenuRow(
                                backdrop = menuBackdrop,
                                rowHeight = titleMenuRowHeight,
                                // 2026-11-17（用户：图标与右边 ⋯ 大菜单同名选项保持一致）
                                symbol = MeloXSymbol.Library,
                                title = stringResource(R.string.player_go_album_short),
                                subtitle = detail?.album?.takeIf(String::isNotBlank) ?: state.album,
                                enabled = neteaseId != null,
                            ) {
                                openDetail(MeloXSearchKind.Albums, close)
                            }
                            TitleMenuRow(
                                backdrop = menuBackdrop,
                                rowHeight = titleMenuRowHeight,
                                // 2026-11-17（用户：播放列表图标换成队列页同款）。
                                //   原 `MeloXSymbol.Queue` 在本字体包回落 Material `queue_music`
                                //   （斜线+音符），与队列页底部 tab 的「圆点+三横线」
                                //   （SceneGlyphKind.Queue 自绘 = list.bullet 样式）不是同一个形。
                                //   ⇒ 改用 `MeloXSymbol.List`（list.bullet：圆点 + 三条粗圆头横线），
                                //   与队列页图标同款。
                                symbol = MeloXSymbol.List,
                                title = stringResource(R.string.player_go_playlist_short),
                                subtitle = stringResource(R.string.player_queue_count, state.queue.size),
                                enabled = true,
                            ) {
                                expanded = false
                                close()
                                onOpenQueue()
                            }
                            if (failed && !resolving) {
                                Text(
                                    stringResource(R.string.player_title_menu_failed),
                                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                    color = LocalGlassColors.current.secondaryContent,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        if (!interactionArmed) {
                            // 只吃事件、不画内容（与 ⋯ 菜单同款命中闸门）。
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                                    .changes.forEach { it.consume() }
                                            }
                                        }
                                    },
                            )
                        }
                    }
                }
            }
        }
}
}

@Composable
private fun TitleMenuRow(
    symbol: MeloXSymbol,
    title: String,
    subtitle: String,
    enabled: Boolean,
    backdrop: Backdrop,
    rowHeight: Dp,
    onClick: () -> Unit,
) {
    // 🔴 2026-12-14（用户：「材质和功能特性都没对上」）：这一行原来也是自绘 Row
    //   （自己的 44dp、自己的 10% 白按压、自己的 › 箭头），跟库的菜单行没有任何关系。
    //   ⇒ 换成库的 `GlasmioMenuItem`：行高/图标列/勾选列/按压拖拽/副标题排版
    //     全部走库，两个菜单从此与 demo `MenusDemo` 同源。
    val colors = LocalGlassColors.current
    GlasmioMenuItem(
        title = title,
        subtitle = subtitle.ifBlank { null },
        onClick = onClick,
        backdrop = backdrop,
        enabled = enabled,
        // 🔴 2026-12-15：统一行高，保证三行排版完全一致（库默认按有无副标题给 44/56dp）。
        rowHeight = rowHeight,
        icon = {
            MeloXSymbolIcon(
                symbol,
                Modifier.size(20.dp),
                colors.content,
                iconSize = 19.sp,
            )
        },
        trailing = { Text("›", color = colors.secondaryContent, fontSize = 20.sp) },
    )
}
