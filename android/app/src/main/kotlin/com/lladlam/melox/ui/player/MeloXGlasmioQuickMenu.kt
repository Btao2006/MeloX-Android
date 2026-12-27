package com.lladlam.melox.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lladlam.melox.ui.MeloXUiMotionRuntime
import kotlinx.coroutines.delay
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXSymbolVariant
import com.lladlam.melox.ui.glass.glasmio.LocalGlasmioBackdrop
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import androidx.compose.material3.MaterialTheme
import com.lladlam.melox.ui.glass.LocalPlayerGlasmioBackdrop
import com.lladlam.melox.ui.glass.MeloXGlasmioCaptureWhile
import io.github.neoruaa.glasmio.glass.rememberCrossWindowBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import androidx.compose.ui.graphics.drawscope.scale
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.ProvideGlassMaterialContext
import io.github.neoruaa.glasmio.glass.render.rememberGlassMaterialContext

/**
 * 官方 [GlasmioMenuAnchorState] 的共享通道（2026-11-12 定稿）。
 *
 * 🔴 用户明令「不要自己造动画，只准使用 glasmio 的动画，不准投机取巧」：
 *   ⇒ ⋯ 按钮与菜单共用**同一个库 state**，完全照 demo `MenusDemo` 的接线：
 *       `rememberGlasmioMenuAnchorState()` → 按钮写入 bounds
 *       → `GlasmioMenu(menuAnchorState = state, externalAnchorBounds = state.bounds, anchor = {})`。
 *   定位与展开动画 **100% 由库内部** `LiquidMenuMorphMotion` / `DropdownMorphSpring` 负责，
 *   本文件不写任何 Animatable / spring / scale / blur / 圆角插值。
 *
 * ⛔ 历史踩坑（别再回头）：
 *   · 自己写 Popup + 几何插值/圆角 lerp/blur ⇒ 用户一眼看出「不是 glasmio 动画」；
 *   · 复用设置页 `MeloXPopupGlassMenu`（kyant0 背板）⇒ 播放页没接线退化成纯白板；
 *   · 用 `Modifier.absoluteOffset` 把整个 GlasmioMenu 节点挪到按钮位置 ⇒ 投机取巧；
 *   · 只传 `externalAnchorBounds`、不给 `menuAnchorState` ⇒ 库拿不到 source，动画只剩渐显。
 *
 * ⚠ 同一进程只有一个播放页；state 在 `MeloXIOSNowPlayingSharedHost` 创建一次，
 *   Scene（⋯ 按钮）与 ActionsSheet（菜单）两棵子树各 provide 同一个实例。
 */
val LocalGlasmioActionsAnchor = staticCompositionLocalOf<GlasmioMenuAnchorState?> { null }

/**
 * 🔴 2026-11-16（用户：「背后的按钮下滑+模糊+缩小」= 库原生 source preview）：
 *   ⋯ 按钮 source preview 需要按钮挂 `Modifier.glasmioMenuAnchor` 建立 **portal**
 *   （`LiquidMenuMorphSurface.drawSourceForeground:152` 没有 portal 直接 return，
 *   按钮像素不会被模糊/缩放/下移地吸进菜单）。而 11-12 为修「菜单跳右上角」
 *   去掉了 modifier 的连续 bind，改用点击时手动 bind ⇒ 定位对了但没 portal。
 *
 *   根治：5 枚 ⋯ 按钮**各持独立 anchor**（各自连续 bind 只写自己真实坐标，
 *   互不污染——这正是 11-12 共享单 anchor 时隐藏态覆盖坐标的根因），点击时被点的
 *   那枚通过本 controller 把自己设为「活动 anchor」，菜单侧读 `active` 拿 source+portal。
 *   ⇒ 既有库原生退让效果，又不复发「菜单跳右上角」。
 */
@Stable
class MeloXActionsAnchorController {
    var active by mutableStateOf<GlasmioMenuAnchorState?>(null)
        private set

    fun select(anchor: GlasmioMenuAnchorState) {
        if (active !== anchor) active = anchor
    }
}

/** 把「设置活动 anchor」的能力下发到 ⋯ 按钮（点击时调用）。 */
val LocalActionsAnchorController = staticCompositionLocalOf<MeloXActionsAnchorController?> { null }

/**
 * 🔴 2026-12-11（用户：「三点菜单没有出现」）：
 *   全局单例 controller。`LocalActionsAnchorController` / `LocalGlasmioActionsAnchor`
 *   在本仓**从来没有被 provide 过**（fork、合并前、上游三边都只有定义），于是：
 *     · ⋯ 按钮 `select()` 落空；
 *     · 菜单侧 `LocalGlasmioActionsAnchor.current` 恒为 null。
 *   `MeloXGlasmioQuickMenu` 把 null 直接交给 `GlasmioMenu(menuAnchorState = null,
 *   externalAnchorBounds = null)` ⇒ 库拿不到 source 与定位 rect，Popup 不渲染 ⇒
 *   表现就是「点 ⋯ 完全没反应、屏幕上什么也不出现」。
 *   用单例打通两侧，无需依赖宿主再补 Provide（横竖屏切换时 `select` 的
 *   「最后点击者胜出」语义正是想要的）。
 */
internal val MeloXQuickMenuAnchorController = MeloXActionsAnchorController()

/**
 * 🔴 2026-11-17（用户：「歌名歌手也跟按钮一样下沉缩小」）：
 *   歌名/歌手菜单的「活动 anchor」通道 —— 与 ⋯ 菜单 [LocalActionsAnchorController]
 *   同款机制、独立实例。播放页歌名/歌手文字区（MeloXPlaybackTitleMenu 的
 *   Column）各持独立 anchor 并挂 `glasmioMenuAnchor`（连续 bind 自己的真实坐标 +
 *   录制文字像素 portal）；点击时把自己 `select()` 为活动 anchor。菜单侧
 *   `LocalGlasmioTitleMenuAnchor` 读 active ⇒ 库原生 source preview 把文字
 *   下沉+模糊+缩小地吸进菜单（与 ⋯ 按钮同款退让效果）。
 */
val LocalTitleMenuAnchorController = staticCompositionLocalOf<MeloXActionsAnchorController?> { null }

/**
 * 歌名/歌手菜单的共享 anchor（2026-11-13，任务「点击歌名也换液体动画+同源材质」）。
 * 与 [LocalGlasmioActionsAnchor] 平行的第二根：⋯ 菜单与歌名菜单各持一份 source——
 * 若共用同一个 state，任一菜单展开时会把另一个的锚点/portal 覆盖掉（[…] 已验证：
 * 共享 state 被两枚按钮写会互相污染坐标）。歌名菜单同样走「点击才 bind、隐藏不写」。
 */
val LocalGlasmioTitleMenuAnchor = staticCompositionLocalOf<GlasmioMenuAnchorState?> { null }

/**
 * 🔴 2026-12-11（用户：「歌名菜单按了没反应」）：
 *   与 [MeloXQuickMenuAnchorController] 同因同解。`LocalGlasmioTitleMenuAnchor`
 *   在本仓**从未被 provide**（fork / 合并前 / 上游三边都只有定义、无 provides）⇒
 *   `MeloXPlaybackTitleMenu` 里 `anchorState` 恒为 null ⇒ L260 的
 *   `if (anchorState != null)` 把整棵 `GlasmioMenu` 直接跳过 ⇒ 点歌名只把
 *   `expanded` 置 true，没有任何菜单可组合、可绘制，表现就是「歌名按了一点反应没有」。
 *   这里给一组**独立于 ⋯ 菜单**的单例兜底（共用会互相覆盖锚点/portal，L134-139 已注明）。
 */
internal val MeloXQuickTitleAnchorState = GlasmioMenuAnchorState()
internal val MeloXQuickTitleAnchorController = MeloXActionsAnchorController()

/**
 * 展开/收起动画期间的**命中闸门**时长（毫秒）。
 *
 * ⚠ 这不是动画参数：库的水滴形变入口是 `response = 0.3s / ζ = 0.8` 的弹簧，约 0.6s
 *   收敛；这里只用来决定「什么时候允许点菜单里的行」，与曲线、时长语义无关。
 */
private const val MeloXQuickMenuHitGateMs = 620L

/**
 * ⋯ 按钮「窗口坐标」上报器（保留：仅供日志/兼容；权威定位已交给库 state）。
 *
 * 点击瞬间由被点的那枚按钮写入，避免横竖屏两套 Scene 常驻时隐藏按钮污染坐标。
 */
@Stable
object MeloXActionsAnchorState {
    var bounds by mutableStateOf<Rect?>(null)
    fun update(value: Rect?) { if (bounds != value) bounds = value }
    fun clear() { bounds = null }
}

/**
 * 播放页 ⋯ 菜单外壳 —— 纯库调用，无任何自造动画。
 *
 * 接线形态照 demo `MenusDemo`（按钮在别处，菜单用 `menuAnchorState` +
 * `externalAnchorBounds` + 空 `anchor`）；**动画路径照库默认（morphFromAnchor=true）**：
 * ```kotlin
 * GlasmioMenu(menuAnchorState = state, externalAnchorBounds = state.bounds, anchor = {})
 * ```
 * `morphFromAnchor` **不传（库默认 true）** ⇒ 库内部 `LiquidMenuMorphMotion` 原生液体
 *   形变：由 `externalAnchorBounds`（⋯ 按钮 rect）作为 source，0.54s 小圆 → 0.62s
 *   椭圆膨胀 → 圆角矩形，与 demo 一致（2026-11-12 14:2x 已真机认可）。
 * ⛔ 别再显式设 `morphFromAnchor = false`：那会改走 `DropdownMorphSpring`（scale+fade
 *   弹窗），丢液体形变 —— 已被用户判定「还是不对」。
 * `externalAnchorBounds` = ⋯ 按钮的原始 rect（不做虚拟上移）。材质走播放页 provide 的
 * `LocalGlasmioBackdrop` ⇒ 原生液态玻璃（非白板）。
 */
@Composable
internal fun MeloXGlasmioQuickMenu(
    visible: Boolean,
    onDismiss: () -> Unit,
    itemCount: Int,
    modifier: Modifier = Modifier,
    /**
     * 菜单完全收场（Popup 卸载）后的回调。2026-11-13（「点击一起听整个软件卡住」）：
     *   ⋯ 菜单的 GlasmioMenu 走 `Popup`（收场 morph ~600ms），而切到子页时
     *   `GlasmioActionsSheet` 的 `Dialog` **同帧**弹出 ⇒ 两个独立 Window + 两个整屏
     *   glass 背板录制/采样同时跑 ⇒ vivo 上帧超时 = ANR。调用方（MeloXSongActionsOverlay）
     *   用它把子页 sheet 门控在「小菜单完全收起之后」，从结构上消除双 Window 重叠。
     */
    onClosed: (() -> Unit)? = null,
    /**
     * 🔴 2026-11-16（「打断动画」链路）：库新增锚点矩形豁免后，收起动画期间
     *   点击 ⋯ 按钮本身会回调 `onExpandedChange(true)`（反向重开，保留当前
     *   轮廓与速度）。app 侧不能让这个 true 被吞掉 ⇒ 上抛给宿主，把
     *   `showActions` 重新置 true，菜单从当前形态立即反向展开。
     */
    onReopen: (() -> Unit)? = null,
    // 🔴 2026-12-14（用户：「材质和功能特性都没对上」）：库的 content 首参是**行内采样背板**
    //   （`LayerBackdrop`），`GlasmioMenuItem(backdrop = ...)` 靠它做行高光/折射。
    //   原来这里直接 `{ _, close -> }` 丢掉了 ⇒ 行只是普通 Row/Text，与库材质无关。
    content: @Composable ColumnScope.(Backdrop, close: () -> Unit) -> Unit,
) {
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
    // 🔴🔴 2026-12-14（用户：「三点菜单呼出的菜单适配 glasmio 液态材质」）：
    //   原来这里读 `LocalGlasmioBackdrop` —— 那是 App 根节点的**底栏 chrome** 录制层，
    //   只录了底部胶囊栏那一小片。菜单弹在屏幕中部 ⇒ 采样矩形落在录制层之外 ⇒
    //   真机看到一块纯白圆角卡片（已截图实证，与歌名菜单同一个病根）。
    //   ⇒ 改读播放页自己的整屏录制层 `LocalPlayerGlasmioBackdrop`（音质浮层 /
    //     音频输出面板 / SelectionMenu / GlassSheet 全都用它，同一优先级）。
    //   + `rememberCrossWindowBackdrop`：菜单是 Popup 独立窗口，不做窗口坐标换算
    //     采样矩形会整体错位（口径同 `MeloXGlasmioSelectionMenu:46`）。
    //   + `MeloXGlasmioCaptureWhile(visible)`：播放页录制层按 capture 计数门控挂载，
    //     菜单打开期间必须有人请求，否则这一帧根本没录。
    MeloXGlasmioCaptureWhile(visible)
    val fallbackBackdrop = rememberCanvasBackdrop(MaterialTheme.colorScheme.background)
    // 🔴🔴 2026-12-15（口径修正）：照抄本仓**已验证能出玻璃**的
    //   `MeloXGlasmioPageBackdropHost:110` 三行 provide：
    //     LocalGlassBackdrop ← rememberCrossWindowBackdrop(原始层)
    //     LocalBlurBackdrop  ← 原始层（库内部 `GlasmioMenu` 会自己再包一次
    //                          rememberSettledBackdrop→rememberStationaryBackdrop 做窗口换算）
    //   之前两个 local 都喂「已包过的 CrossWindow」⇒ 坐标被换算两次、采样矩形偏移且低清，
    //   真机表现为面板内出现阶梯状残影 + 整块偏灰（红色探针实验已证实采样链路是通的）。
    val rawBackdrop = LocalPlayerGlasmioBackdrop.current ?: fallbackBackdrop
    val crossWindowBackdrop = rememberCrossWindowBackdrop(rawBackdrop)
    // 🔴🔴 2026-12-15（真机品红探针实证后的最终口径）：
    //   整屏录制层跨窗口重放**只带出矢量内容**，封面图与背景流光/模糊层全丢（图层近乎全透明）
    //   ⇒ 玻璃采到的是一片空白，材质只能吐一块中性灰（换封面/换背景，灰值都不动）。
    //   源窗口里 `PixelCopy` 拍平的整窗快照则包含一切合成结果 ⇒ 优先用它当背板。
    //   快照没就绪（弹出首帧）时才退回录制层。
    val snapshotBackdrop = com.lladlam.melox.ui.glass.rememberPlayerSnapshotBackdrop()
    val glassBackdrop = snapshotBackdrop ?: crossWindowBackdrop
    val blurBackdrop = snapshotBackdrop ?: rawBackdrop
    val anchorState = LocalGlasmioActionsAnchor.current
        ?: MeloXQuickMenuAnchorController.active
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    // 🔴 2026-11-12（用户：「菜单位置应该上移，但起点还是要当前的菜单键」）：
    //   ⛔ 试过把 `externalAnchorBounds` 虚拟上移 120dp ⇒ 展开原点跟着跑到右上角，
    //     用户实测否决。非 morph 分支的 transformOrigin 固定在菜单角落，无法与
    //     source 分离 ⇒ 只能让锚点不偏移，起点精确落回 ⋯ 按钮。
    //   ⇒ 「上移」改由**缩短菜单高度**实现：0.35 屏 ≈ 6 项，底部收回、不再压住
    //     播放控制区；多出的项继续 verticalScroll（用户：「设置项太多，多的下滑」）。
    // 🔴 2026-11-12（用户：「横屏菜单显示 4 项」）：横屏短边高度小、0.35 屏装不下全部
    //   条目 ⇒ 把横屏首屏限定为**恰好 4 项**、余项滚动；竖屏维持 0.35 屏上限不动。
    val isLandscape = screenWidthDp > screenHeightDp
    val shownItems = if (isLandscape) {
        itemCount.coerceAtLeast(1).coerceAtMost(4)
    } else {
        itemCount.coerceAtLeast(1)
    }
    val naturalHeight = 20.dp + 44.dp * shownItems
    val maxHeight = (screenHeightDp * 0.35f).dp
    // 横屏：条目已限 4 项 ⇒ 直接取自然高度（保证恰好 4 项完整可见，不因 0.35 屏进一步
    //   压缩少一格）；竖屏维持 0.35 屏上限逻辑。
    val heightOverride = if (isLandscape) {
        naturalHeight
    } else if (naturalHeight > maxHeight) {
        maxHeight
    } else {
        naturalHeight
    }

    // 🔴 2026-11-12（用户：「你设定动画过程中不能点击到菜单内容」）：
    //   库的命中区是**最终几何**（水滴形变只改绘制，不改 layout），所以展开/收起途中
    //   手指落在菜单上会直接点中某一行 —— 用户实测就是这样误触了「前往专辑」。
    //   ⇒ 动画期间在内容层压一块只吃事件、不画东西的遮罩：Initial 阶段 consume 掉
    //     所有指针事件，行既收不到点击、也不出按压高亮；遮罩本身不产生任何动效。
    //   ⚠ 时长只作**命中闸门**，与动画曲线无关（库入口是 response=0.3s /
    //     ζ=0.8 的弹簧，约 0.6s 收敛，取 620ms）。⛔ 别把它当成动画参数去调。
    // 🔴 2026-12-11（用户：「三点菜单没有出现」）：真机日志显示 `expanded` 在置 true 后的
    //   ~21ms 就被库回调成 false ⇒ `onDismiss()` 立刻把 showActions 复位，菜单一闪都没有。
    //   成因是打开菜单的那次触摸的 up 事件在 Popup 建立后被库判成「点击外部」。
    //   ⇒ 记录打开时刻，220ms 内的关闭回调视为同一次触摸的余波，直接忽略。
    // ⚠ `LaunchedEffect` 来不及：库在展开后 ~5ms 就回调 false，此时副作用还没跑、
    //   `openedAt` 仍是 0 ⇒ 防抖算出的 age 是天文数字、直接放行关闭。
    //   改用 `remember(visible)`：在**组合期同步**取时刻，零延迟。
    var openedAt by remember(visible) {
        mutableStateOf(if (visible) android.os.SystemClock.uptimeMillis() else 0L)
    }
    var interactionArmed by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            delay(MeloXQuickMenuHitGateMs)
            interactionArmed = true
        } else {
            // 收起动画同样不该能点（此时行还在屏幕上）
            interactionArmed = false
        }
    }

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

        Box(modifier.fillMaxSize()) {
            GlasmioMenu(
                expanded = com.lladlam.melox.ui.glass.playerGlassReady(visible),
                onExpandedChange = { newExpanded ->
                    if (newExpanded) {
                        // 🔴 2026-11-16（打断动画）：收起动画中点中锚点按钮 ⇒ 反向重开
                        //   （库豁免层回调 true）。⛔ 不能吞掉 —— 否则菜单停在收起中，
                        //   `showActions` 也还是 false，什么都不会发生。
                        onReopen?.invoke()
                    } else {
                        // 220ms 内 = 打开那一下触摸的残余 up，忽略了事（见 openedAt 注释）。
                        val age = android.os.SystemClock.uptimeMillis() - openedAt
                        if (openedAt == 0L || age > 220L) onDismiss()
                    }
                },
                // 🔴 2026-11-13（「点击一起听卡死」）：`GlasmioMenu` 收场调用 `sourceAnchor.release()`
                //   + `popupAlive = false` 后走 `onClosed?.invoke()`（见 IosMenus.kt 关闭分支）。
                //   透传给调用方，用于把子页 sheet 门控在「小菜单完全卸载之后」。
                onClosed = onClosed,
                itemCount = itemCount.coerceAtLeast(1),
                // 🔴🔴 2026-12-15（用户发录屏：「不要自研，这个在 glasmio 里本来就有的」）：
                //   上一版这里被改成 `menuAnchorState = null`（为让菜单玻璃走原生光学），
                //   代价就是**把按钮缩小吸进菜单的动效一起关掉了** —— 本文件 L83/L91/L141
                //   早就写明：只给 `externalAnchorBounds` 不给 `menuAnchorState`
                //   ⇒ 库拿不到 source ⇒ 动画只剩渐显。
                //   而那个「按钮缩小 / 模糊 / 下移被吸进菜单」是库的
                //   `LiquidMenuMorphSurface.drawSourceForeground` 做的：
                //   `glasmioMenuAnchor` 建立 portal ⇒ 按钮像素作为 source 参与液体形变。
                //   ⇒ 恢复把锚点交给库。定位仍由 externalAnchorBounds（⋯ 按钮 rect）负责。
                //   ⚠ 玻璃退化问题（平涂分支）另行处理：它由 source 是否「自带玻璃背景」
                //     决定，与 source preview 不是同一条开关。
                menuAnchorState = LocalGlasmioActionsAnchor.current
                    ?: MeloXQuickMenuAnchorController.active,
                externalAnchorBounds = anchorState?.bounds,
                anchor = {},
                // 恢复「只显示部分、多的下滑」：库按这个高度开 Popup，content 内滚动。
                heightOverride = heightOverride,
                // 🔴🔴🔴 2026-11-12（真机认可的 final 形态）：**morphFromAnchor 不传 ⇒ 库默认
                //   true** ⇒ 库内部 `LiquidMenuMorphMotion` 原生液体形变：由 externalAnchorBounds
                //   （⋯ 按钮 rect）做 source，小圆 → 椭圆膨胀 → 圆角矩形，与 demo 一致。
                //   ⛔ 别设 `morphFromAnchor = false`（那是 DropdownMorphSpring scale+fade 弹窗，
                //     丢了液体形变，用户判定「还是不对」）。
                //   ⛔ 不要自己写任何 Animatable/scale/blur —— 用户明令禁止。
            ) { menuBackdrop, close ->
                // 🔴🔴 2026-12-15（用户：「三点菜单…拖拽 q 弹动效没有生效」）：
                //   真机日志实证：`menuPanelDrag` 拿到了手势（`acquire=true`），但**一次
                //   `move` 都没发生** ⇒ 手指一动就被 `isConsumed` 挡掉，循环直接 break。
                //   消费方就是这层 `verticalScroll`：它的 `Scrollable` 在 Main pass 就吃掉
                //   移动事件，而库的 `menuPanelDrag` 在 Final pass 读事件，看到 consumed 即退出。
                //   ⇒ **竖屏去掉滚动容器**，行直接摆在库的 ColumnScope 里（与 demo 一致）：
                //   竖屏 `heightOverride` 已按全部条目算足（见上方 naturalHeight），不会溢出，
                //   于是手指移动不再被消费，拖拽选择（选中胶囊弹簧跟手 + 面板弹性形变）成立。
                //   ⚠ **横屏例外**：横屏被限成 4 项、余项必须能滚（`shownItems` 的注释），
                //   所以横屏保留滚动容器 —— 库的设计就是「溢出的列表优先」，此时拖动=滚动。
                // 🔴🔴 2026-12-15 晚（用户：「无法上下滑展示更多选项」）：上面「竖屏干脆不要滚动」
                //   是错的 —— 条目多到超过 0.35 屏上限时（或不同机型 dp 高度不同）就真的滑不动。
                //   效果：内容装得下 ⇒ 滚动关闭 ⇒ 拖动=拖拽选择；真的装不下 ⇒ 滚动开启 ⇒ 拖动=滚动。
                // 🔴🔴 2026-12-15 晚第三修（用户：「无法上下滑展示更多选项」→
                //   「想要的效果是在最上面下滑和最下面上滑触发 q 弹，其他位置随便」）：
                //   最终口径 = **永远可滚**（不然条目一多就滑不动），并给列表挂
                //   `OverscrollEffect`：滚到顶继续下拉 / 滚到底继续上拉 ⇒ 内容弹性拉伸后回弹
                //   （实现见 `MeloXMenuOverscroll.kt`，用的是 Compose 官方接口）。
                //   ⚠ 代价：列表可滚时拖动会被 Scrollable 消费 ⇒ 行间拖拽选择只在
                //     「内容装得下」时生效 —— 这正是用户说的「其他位置随便」。
                // 🔴 2026-12-15（用户：「还是恢复原来的布局」）：回到库的原始布局 ——
                //   0.35 屏上限 + 始终可滚（条目多时上下滑看更多）。
                //   ⚠ 已知取舍：列表可滚 ⇒ 手指移动被 Scrollable 在 Main pass 消费 ⇒
                //   库的 `menuPanelDrag`（Final pass）退出 ⇒ 整块面板的弹性形变不会触发。
                // 🔴🔴 2026-12-15（用户：「到顶和底部拖不动了，为什么不能触发 q 弹形变，
                //   水平也不行吗」）：列表照旧可滚，但把「滚到边界后的残余位移」
                //   通过 `glasmioMenuOverscroll()` 喂给库的面板形变（库补丁，见
                //   MenuDragTargets.kt / MenuPanelMotion.kt）⇒ 到顶下拉、到底上拉、左右拉，
                //   整块菜单玻璃都会弹性拉伸，松手弹回。布局、滚动行为、缓动曲线都没改。
                // ⛔ 2026-12-15：**不要再加「装得下就直接摆 content」的分支** ——
                //   实测那个分支会让 ⋯ 按钮只亮不弹菜单（回归，已回退）。
                // 2026-12-18：glasmio 升 v0.1.7（官方版）——移除 prerelease 补丁 API
                // `glasmioMenuOverscroll()`（官方 IosMenus 明确禁用菜单 overscroll）。
                // 菜单照常弹出/滚动，仅不再有滚到边界时整块玻璃的 q 弹拉伸。
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    content(menuBackdrop, close)
                }
                if (!interactionArmed) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent(PointerEventPass.Initial)
                                            .changes.forEach { it.consume() }
                                    }
                                }
                            },
                    )
                }
            }

            // ── ⋯ 菜单首开 GPU 管线预热（2026-11-12，修「第一次展开巨卡、第二次就顺」）──
            //   本组件常驻组合 ⇒ 预热在「进播放页之后、用户点 ⋯ 之前」的空档跑一次。
            //   时机让路：等按钮侧 prewarmShaders() 建好 shaderPrograms（@Volatile 非
            //   Compose 态 ⇒ 轮询），再等页面入场动画收尾，最后固定画 4 帧。
            var menuPipelineWarm by remember { mutableStateOf(false) }
            LaunchedEffect(anchorState) {
                val anchor = anchorState ?: return@LaunchedEffect
                var waited = 0
                while (anchor.shaderPrograms == null && waited < 2_000) { delay(50); waited += 50 }
                waited = 0
                while (MeloXUiMotionRuntime.anyPlayerMotion && waited < 1_500) { delay(100); waited += 100 }
                delay(450)
                if (anchor.shaderPrograms != null) {
                    menuPipelineWarm = true
                    repeat(4) { withFrameNanos { } }
                    menuPipelineWarm = false
                }
            }
            if (menuPipelineWarm) MeloXGlasmioMenuPipelineWarm(anchorState)
        }
    
        }
}
}

/**
 * 🔴 2026-11-12（修「进播放页第一次点 ⋯ 展开巨卡、第二次就顺」）—— 纯绘制预热，不是动画。
 *
 * 实测（V2505A / gfxinfo + screenrecord 逐帧）：第一次展开 9 次 missed-vsync、p99=61ms、
 * 收尾帧 ~160ms 冻结；第二次展开 0 missed、p99=48ms ⇒ 差额全是「首次绘制才编译」的一次性
 * GPU 管线。展开动画每一帧走的是 portal 形变 + DECAL 模糊链（LiquidMenuMorphSurface 内
 * `RenderEffect.createRuntimeShaderEffect(portal, "content")`，portalBlur>0 时再链一层
 * `createBlurEffect(..., DECAL)`）。库自带的 prewarmShaders() 只建 RuntimeShader 对象
 * （AGSL 源编译），管线的「首次 draw 特化」仍落在用户眼前第一次展开的帧里。
 *
 * 这里用库**公开的** anchorState.shaderPrograms（与菜单运行时同一组对象）以 alpha=0.01
 * 真画几帧，把首绘编译提前到入场空档。与 MeloXGlassPipelinePrewarm 同一先例：
 * alpha 不能写 0f（全透明 layer 会被 Skia quick-reject），0.01 肉眼不可辨。
 * ⛔ 本块不产生任何动效：静态 4 帧后即摘除；菜单动画语义 100% 仍由库负责。
 */
@Composable
private fun MeloXGlasmioMenuPipelineWarm(anchor: GlasmioMenuAnchorState?) {
    val programs = anchor?.shaderPrograms ?: return
    if (android.os.Build.VERSION.SDK_INT < 33) return
    Row(
        Modifier
            .graphicsLayer { alpha = 0.01f }
            .size(24.dp),
    ) {
        // ① portal 形变 + DECAL 模糊链 —— morph 期每一帧的绘制路径。
        Box(
            Modifier
                .size(12.dp)
                .background(Color.White)
                .graphicsLayer {
                    renderEffect = android.graphics.RenderEffect.createChainEffect(
                        android.graphics.RenderEffect.createRuntimeShaderEffect(
                            programs.portal, "content",
                        ),
                        android.graphics.RenderEffect.createBlurEffect(
                            4f, 4f, android.graphics.Shader.TileMode.DECAL,
                        ),
                    ).asComposeRenderEffect()
                },
        )
        // ② CLAMP 模糊 —— content 退出形变时的 createBlurEffect(blur, blur, CLAMP)。
        Box(
            Modifier
                .size(12.dp)
                .background(Color.White)
                .graphicsLayer {
                    renderEffect = android.graphics.RenderEffect.createBlurEffect(
                        4f, 4f, android.graphics.Shader.TileMode.CLAMP,
                    ).asComposeRenderEffect()
                },
        )
    }
}

/**
 * 小菜单里的紧凑行：44dp 高、20dp 图标槽 + 12dp 间距 + 16sp 标题，按压出胶囊高光。
 * 与 gla `GlasmioMenuItem` 的尺寸/内边距一致，但图标用 MeloX 自己的 SF 字形。
 */
@Composable
internal fun MeloXQuickMenuRow(
    title: String,
    symbol: MeloXSymbol,
    onClick: () -> Unit,
    // 🔴🔴 2026-12-14（用户：「材质和功能特性都没对上」）：
    //   这一行原来是**自绘 Row** —— 44dp 写死、按压高亮是 `Color.Black 16%`、
    //   没有任何玻璃采样，所以它跟库的液态菜单没有任何材质关系，功能也缺
    //   （没有按压拖拽选择 `menuDragTarget`、没有勾选列、没有 destructive token、
    //     没有副标题与 SF 图标位）。
    //   ⇒ 直接换成库的 `GlasmioMenuItem`：行高/内边距/图标列/勾选列/按压拉伸/
    //     破坏性配色全部由库决定，与 demo `MenusDemo` 逐字一致。
    //   `backdrop` 必须是菜单 content 给的那一份（行级采样），不是外层整页背板。
    backdrop: Backdrop,
    destructive: Boolean = false,
    enabled: Boolean = true,
    filled: Boolean = false,
) {
    val colors = LocalGlassColors.current
    GlasmioMenuItem(
        title = title,
        onClick = onClick,
        backdrop = backdrop,
        destructive = destructive,
        enabled = enabled,
        icon = {
            MeloXSymbolIcon(
                symbol,
                Modifier.size(20.dp),
                if (destructive) colors.destructive else colors.content,
                variant = if (filled) MeloXSymbolVariant.Fill else MeloXSymbolVariant.Regular,
                iconSize = 19.sp,
            )
        },
    )
}

