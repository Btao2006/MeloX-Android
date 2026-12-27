package com.lladlam.melox.ui.settings

import com.lladlam.melox.core.lyrics.MeloXSharedLyrics
import com.lladlam.melox.ui.player.MeloXProviderLyricsLoader
import com.lladlam.melox.ui.player.displayLabel
import com.lladlam.melox.core.network.MeloXNetworkCategory
import com.lladlam.melox.core.network.MeloXNetworkUsage
import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.plugin.PluginUiEntries
import com.lladlam.melox.ui.plugin.hasPluginUiEntries
import android.Manifest
import androidx.compose.foundation.border
import android.graphics.Color as AwtColor
import androidx.compose.foundation.horizontalScroll
import kotlin.math.roundToInt
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.SharedPreferences
import android.app.Activity
import android.media.projection.MediaProjectionManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lladlam.melox.ui.animation.MeloXPageSpec
import com.lladlam.melox.ui.MeloXInterruptiblePage
import com.lladlam.melox.ui.meloXPageRecede
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.content.ContextCompat
import android.app.ActivityManager
import androidx.core.app.NotificationCompat
import coil3.compose.AsyncImage
import com.lladlam.melox.core.network.thumbnailArtwork
import com.lladlam.melox.R
import com.lladlam.melox.BuildConfig
import com.lladlam.melox.core.MeloXVersion
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.diagnostics.MeloXLogExporter
import com.lladlam.melox.core.diagnostics.MeloXLogDeviceInfo
// 🔴 本地定制导入，同步上游前删除。
import com.lladlam.melox.core.provider.bilibili.BilibiliPlaybackAssociationStore
import com.lladlam.melox.core.music.provider.AccountProfileCapability
import com.lladlam.melox.core.music.provider.PlaybackAccountSlot
import com.lladlam.melox.core.music.provider.ProviderAccountProfile
import com.lladlam.melox.core.music.provider.ProviderProfileCache
import com.lladlam.melox.core.music.provider.PlaybackAccountStore
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MeloXUnifiedFavorites
import com.lladlam.melox.core.music.provider.ProviderAccountManager
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.provider.qqmusic.QQMusicSessionStore
import com.lladlam.melox.core.provider.kugou.KugouSessionStore
import com.lladlam.melox.ui.account.QQMusicLoginScreen
import com.lladlam.melox.ui.account.ProviderAccountHomeScreen
import com.lladlam.melox.ui.account.KugouLoginScreen
import com.lladlam.melox.ui.account.MeloXNeteaseLoginActivity
import com.lladlam.melox.ui.account.QishuiLoginScreen
import com.lladlam.melox.ui.account.KuwoLoginScreen
import com.lladlam.melox.ui.account.SpotifyLoginScreen
import com.lladlam.melox.ui.account.BilibiliLoginScreen
import com.lladlam.melox.ui.account.YouTubeLoginScreen
import com.lladlam.melox.ui.account.AppleMusicLoginScreen
import com.lladlam.melox.core.provider.qishui.QishuiSessionStore
import com.lladlam.melox.core.provider.kuwo.KuwoSessionStore
import com.lladlam.melox.core.provider.spotify.SpotifySessionStore
import com.lladlam.melox.core.provider.bilibili.BilibiliSessionStore
import com.lladlam.melox.core.provider.youtubemusic.YouTubeSessionStore
import com.lladlam.melox.core.provider.applemusic.AppleMusicSessionStore
import com.lladlam.melox.playback.ProviderPlaybackQualityRuntime
import com.lladlam.melox.playback.CrossProviderPlaybackPreferences
import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.audio.MusicQualityPreferences
import com.lladlam.melox.core.download.DownloadFolderStorage
import com.lladlam.melox.core.download.MeloXDownloadStore
import com.lladlam.melox.core.network.MeloXMessageContact
import com.lladlam.melox.core.network.MeloXPrivateMessage
import com.lladlam.melox.core.network.NeteaseMusicOperationsClient
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.core.network.MeloXHttpClient
import com.lladlam.melox.core.network.MeloXGitHubRouting
import com.lladlam.melox.core.network.MeloXGitHubSource
import com.lladlam.melox.core.network.parseNeteaseListenTogetherInvitation
import com.lladlam.melox.core.recommendation.LocalAnalysisStage
import com.lladlam.melox.core.recommendation.LocalRecommendationEngine
import com.lladlam.melox.core.recommendation.LocalRecommendationStore
import com.lladlam.melox.core.recognition.SongRecognitionClient
import com.lladlam.melox.core.recognition.SongRecognitionResult
import com.lladlam.melox.core.update.MeloXForcedUpdate
import com.lladlam.melox.core.update.MeloXRelease
import com.lladlam.melox.core.update.MeloXDevCommit
import com.lladlam.melox.core.update.MeloXUpdateClient
import com.lladlam.melox.playback.PlaybackCommands
import com.lladlam.melox.playback.MeloXAutoMixFadeCurve
import com.lladlam.melox.playback.MeloXAutoMixDiagnostics
import com.lladlam.melox.playback.MeloXAutoMixFallback
import com.lladlam.melox.playback.MeloXAutoMixMode
import com.lladlam.melox.playback.MeloXAutoMixSettings
import com.lladlam.melox.playback.MeloXEqualizerController
import com.lladlam.melox.playback.MeloXPlaybackModePreferences
import com.lladlam.melox.playback.MeloXAudioAnalysisPreferences
import com.lladlam.melox.playback.MeloXPlaybackService
import com.lladlam.melox.playback.MeloXMediaCache
import com.lladlam.melox.playback.MeloXListenTogetherCoordinator
import com.lladlam.melox.platform.floating.MeloXFloatingLyricsService
import com.lladlam.melox.platform.floating.MeloXStatusBarLyricsService
import com.lladlam.melox.platform.xiaomi.HyperOsFocusBridge
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.MeloXPinkCat
import com.lladlam.melox.ui.hotStringResource
import com.lladlam.melox.ui.hotText
import com.lladlam.melox.ui.glass.MeloXActionIcon
import com.lladlam.melox.ui.glass.MeloXGlassHeaderScrim
import com.lladlam.melox.ui.glass.meloXScrollEdgeContentFade
import com.lladlam.melox.ui.glass.rememberMeloXHeaderCollapse
import com.lladlam.melox.ui.glass.rememberMeloXHeaderScrollEdge
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import com.lladlam.melox.ui.glass.MeloXGlassTextField
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.glass.MeloXGlassDialog
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.MeloXGlassSegmentedControl
import com.lladlam.melox.ui.glass.MeloXGlassToggle
import com.lladlam.melox.ui.glass.MeloXLiquidSlider
import com.lladlam.melox.ui.glass.MeloXSettingsDropdown
import com.lladlam.melox.ui.glass.MeloXShapes
import com.lladlam.melox.ui.glass.MeloXTypography
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import com.lladlam.melox.ui.glass.MeloXIosTopBar
import com.lladlam.melox.ui.glass.MeloXPinnedListPage
import com.lladlam.melox.ui.layout.rememberMeloXStableStatusBarHeight
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXSymbolVariant
import com.lladlam.melox.ui.glass.MeloXSystemColors
import com.lladlam.melox.ui.glass.meloXContentSurface
import com.lladlam.melox.ui.glass.meloXLiquidButton
import com.lladlam.melox.ui.glass.glasmio.LocalGlasmioBackdrop
import com.lladlam.melox.ui.theme.isMeloXDarkTheme
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import com.lladlam.melox.ui.legal.MELOX_LEGAL_VERSION
import com.lladlam.melox.ui.legal.MeloXLegalDocument
import com.lladlam.melox.ui.legal.MeloXLegalDocumentDialog
import com.lladlam.melox.ui.legal.MeloXLegalLinks
import com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigRuntime
import com.lladlam.melox.lan.MeloXLanPermissions
import com.lladlam.melox.lan.MeloXLanRuntime
import com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigSource
import com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigConsent
import com.lladlam.melox.ui.legal.MeloXCloudControlConsentDialog
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import com.lladlam.melox.ui.theme.MeloXPingFangFont
import com.lladlam.melox.ui.theme.MeloXFontPolicy

// ⚠ 必须 public：`MeloXSettingsDetailActivity.launch(context, route, source)` 是 public 的
//   Activity 入口，签名里出现 internal 类型会直接编译不过（public 函数暴露 internal 类型）。
enum class SettingsRoute(private val fallbackTitle: String, private val titleRes: Int = 0) {
    Playback("播放", R.string.settings_route_playback),
    PlayerAppearance("外观", R.string.settings_route_appearance),
    FullscreenCover("全屏封面", R.string.settings_route_fullscreen_cover),
    Material("材质", R.string.settings_route_material),
    Lyrics("歌词", R.string.settings_route_lyrics),
    SystemPlayback("系统歌词显示", R.string.settings_route_system_playback),
    FloatingLyrics("悬浮窗歌词", R.string.settings_route_floating),
    StatusBarLyrics("状态栏歌词", R.string.settings_route_status_bar),
    RearDisplay("背屏控制", R.string.settings_route_rear),
    Plugins("插件", R.string.settings_ui_plugins),
    ContentFeatures("功能模块", R.string.settings_route_features),
    Recognition("听歌识曲", R.string.settings_route_recognition),
    Messages("私信与站内分享", R.string.settings_route_messages),
    ListenTogether("一起听", R.string.settings_route_listen_together),
    KugouLiteVip("签到领会员", R.string.settings_route_vip),
    Content("内容", R.string.settings_route_content),
    Storage("存储管理", R.string.settings_route_storage),
    NetworkUsage("网络用量", R.string.settings_ui_network),
    PlaylistMigration("歌单迁移", R.string.playlist_migration_title),
    TabLayout("页面与标签栏", R.string.settings_route_tabs),
    General("通用", R.string.settings_route_general),
    RemoteConfig("远程兼容性配置", R.string.settings_route_remote_config),
    About("关于 MeloX", R.string.settings_route_about),
    Legal("隐私政策与免责声明", R.string.settings_route_legal),
    Privacy("隐私与本地算法", R.string.settings_route_privacy),
    Developer("开发者选项", R.string.settings_route_developer),
    Experimental("测试功能尝鲜", R.string.settings_route_experimental),
    DailyHistory("历史日推", R.string.settings_route_daily_history);

    val title: String
        @Composable get() = if (titleRes == 0) fallbackTitle else stringResource(titleRes)
}

private data class SettingsItem(
    val route: SettingsRoute,
    val subtitle: String,
    val symbol: String,
    val keywords: String,
)

private data class SettingsSection(val title: String, val items: List<SettingsItem>)

private val SettingsSections = listOf(
    SettingsSection("应用", listOf(
        SettingsItem(SettingsRoute.General, "语言、主题、启动行为与链接处理", "⚙", "语言 language 歌词语言 lyrics language 简体 繁體 English 日本語 한국어 Türkçe 主题 主题色 accent 浅色 深色 跟随系统 默认页面 剪贴板 分屏 split screen 双栏 底部栏 导航栏 迷你播放器 miniplayer 左下 右下 左边 右边 左上 右上"),
        SettingsItem(SettingsRoute.PlayerAppearance, "背景、封面动画与屏幕常亮", "✦", "模糊 色彩 饱和度 封面 自动锁屏"),
        SettingsItem(SettingsRoute.Content, "地区、歌单信息和发现内容", "▦", "华语 欧美 韩国 日本 播放量 内容"),
        SettingsItem(SettingsRoute.Playback, "音质、播放行为与自动混音", "♫", "高品质 无损 上一首 页面记忆 心动模式 交叉淡化 播放"),
        SettingsItem(SettingsRoute.Lyrics, "翻译、罗马音、逐字与歌词交互", "❞", "Apple Music EVA 文字PV 字体 YRC 翻译 罗马音 歌词"),
        SettingsItem(SettingsRoute.Storage, "空间统计、下载与缓存清理", "▰", "下载 存储 缓存 清理 数据库"),
        SettingsItem(SettingsRoute.NetworkUsage, "流量统计：播放、预下载、下载、歌词、封面", "⇅", "流量 网络 用量 下载 歌词 封面 预下载"),
    )),
    SettingsSection("扩展", listOf(
        SettingsItem(SettingsRoute.Plugins, "浏览插件市场、安装和管理插件", "⊞", "插件 plugin 音源 解析 扩展 导入 SDK"),
        SettingsItem(SettingsRoute.PlaylistMigration, "批量复制歌单到其他音乐源", "⇄", "音乐库 导入 导出 歌单同步 playlist transfer migration"),
        SettingsItem(SettingsRoute.ContentFeatures, "播客、云盘、最近播放等模块", "☷", "播客 广播 云盘 最近播放 下载"),
        SettingsItem(SettingsRoute.Recognition, "麦克风音频指纹与持续识别", "⌁", "听歌识曲 麦克风 指纹 Shazam 持续识别"),
        SettingsItem(SettingsRoute.Messages, "联系人、会话历史与文字私信", "✉", "私信 联系人 会话 分享 网易云"),
        SettingsItem(SettingsRoute.ListenTogether, "创建、加入和管理网易云一起听房间", "◎", "一起听 房间 邀请 同步"),
        SettingsItem(SettingsRoute.KugouLiteVip, "酷狗概念版每日签到与会员领取", "✦", "酷狗 概念版 签到 领取 会员 VIP 畅听"),
        SettingsItem(SettingsRoute.TabLayout, "首页、标签栏与音乐库页面", "▥", "首页 标签栏 排序 推荐 歌单 历史"),
        SettingsItem(SettingsRoute.StatusBarLyrics, "QQ音乐风格状态栏歌词，逐字高亮", "▤", "状态栏歌词 status bar 逐字 karaoke 红色"),
        SettingsItem(SettingsRoute.RearDisplay, "下载实验性小米背屏控制应用", "▣", "小米 背屏 副屏 HyperOS Rear 下载"),
    )),
    SettingsSection("历史", listOf(
        SettingsItem(SettingsRoute.DailyHistory, "自动归档每天查看的每日推荐，可按日期回看", "◷", "历史 日推 每日推荐 归档 日历 回看 记录 history daily archive calendar"),
    )),
    SettingsSection("关于", listOf(
        SettingsItem(SettingsRoute.RemoteConfig, "签名配置状态、平台熔断声明与本地缓存", "⌁", "远程 配置 云控 签名 熔断 兼容 GitHub"),
        SettingsItem(SettingsRoute.About, "版本、项目主页与开源信息", "ⓘ", "GitHub 更新 开源 许可"),
        SettingsItem(SettingsRoute.Legal, "查看隐私政策、免责声明与同意版本", "▤", "隐私 政策 免责声明 法律 条款 数据"),
        SettingsItem(SettingsRoute.Developer, "播放器诊断与迁移状态", "⌘", "BeatNet 节拍 调试 日志"),
        SettingsItem(SettingsRoute.Experimental, "预览尚未稳定的新功能", "✦", "实验 测试 歌词 强绑定"),
    )),
)

/**
 * 设置**主页**（列表 + 搜索）。
 *
 * ⚠⚠ 2026-10-02：详情页**不再**在这里以覆盖层形式推出，改成启动
 * [MeloXSettingsDetailActivity]（真实 Activity）⇒ 整页推入/退回的转场由平台负责。
 * 原先那套（`MeloXInterruptiblePage` + `AnimatedContent` 弹簧位移 + `meloXPageRecede`
 * 让列表页退让 + 自研 `PredictiveBackHandler` + 延后一帧可见）**整块删掉**，原因见
 * `ui/MeloXPageTransitions.kt` 里 `MeloXPageHost` 的说明：应用内重放系统已经做得更好的事，
 * 结果是转场被组合/绘制帧牵连，快速连续打断必然顿挫。
 *
 * ⚠ 深链（原来靠 `initialRouteRequest` 传进来的那些）现在同样直接启动
 * [MeloXSettingsDetailActivity]，见 `MeloXApp` 里 `settingsRouteRequest` 的两个调用点。
 */
@Composable
fun SettingsScreen(
    session: NeteaseSessionStore,
    source: MusicSource = MusicSource.Netease,
    onLogin: () -> Unit,
    onOpenAccount: (() -> Unit)? = null,
    onOpenServices: (() -> Unit)? = null,
    onOpenMessages: (() -> Unit)? = null,
    sourceId: com.lladlam.melox.core.music.model.SourceId = com.lladlam.melox.core.music.model.SourceId.fromBuiltIn(source),
) {
    // ★ 2026-12-16（用户：「设置账户显示的是网易云，改成选择哪个音源就显示哪个」；
    //   口径 B = 显示跟随音源 + 点击按音源分派，无账号的源隐藏）：
    //   · `accountLoginSource` 非空时整页让位给该音源的登录页（与 `ProviderSettingsHub` 同构，
    //     登录页是 fillMaxSize 的整屏组件，塞进滚动 Column 会被约束坏）。
    //   · 各 `SessionStore` 都是同步读 SharedPreferences、**不是可观察状态** ⇒ 登录完/从外部登录页
    //     返回时不会自动重组，靠 `accountRevision` 在 ON_RESUME 时自增强制重读。
    var accountLoginSource by remember { mutableStateOf<MusicSource?>(null) }
    var accountCenterSource by remember { mutableStateOf<MusicSource?>(null) }
    var accountRevision by remember { mutableIntStateOf(0) }
    val accountLifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(accountLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) accountRevision++
        }
        accountLifecycle.addObserver(observer)
        onDispose { accountLifecycle.removeObserver(observer) }
    }
    val accountLoginTarget = accountLoginSource
    // 通用个人中心同样整页让位：它内部是 LazyColumn，塞进设置页的 verticalScroll
    // 会被量到无限最大高度并抛 IllegalStateException（2026-12-16 真机闪退）。
    val accountCenterTarget = accountCenterSource
    if (accountCenterTarget != null) {
        ProviderAccountHomeScreen(
            sourceId = com.lladlam.melox.core.music.model.SourceId.fromBuiltIn(accountCenterTarget),
            onBack = { accountCenterSource = null },
        )
        return
    }
    if (accountLoginTarget != null) {
        SettingsAccountLogin(
            source = accountLoginTarget,
            onDismiss = { accountLoginSource = null },
            onLoggedIn = {
                accountLoginSource = null
                accountRevision++
            },
        )
        return
    }
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    // Section headers are tappable. Persist the collapsed titles in the saved
    // instance state so returning from a detail page does not expand everything.
    var collapsedSections by remember {
        mutableStateOf(MeloXSettingsPreferences.string(context, "settings_collapsed_sections", ""))
    }
    val collapsed = remember(collapsedSections) {
        collapsedSections.split('|').filter(String::isNotBlank).toSet()
    }
    // 设置主页的滚动位置：详情页现在是另一个 Activity，本组合在它盖住期间仍然存活，
    // 退回时列表位置自然保持（`rememberScrollState` 由 `rememberSaveable` 兜底）。
    val rootScrollState = rememberScrollState()

    LaunchedEffect(Unit) {
        MeloXSettingsPreferences.initialize(context)
        collapsedSections = MeloXSettingsPreferences.string(context, "settings_collapsed_sections", "")
    }
    LaunchedEffect(Unit) {
        if (LocalRecommendationStore.isAlgorithmEnabled(context) && LocalRecommendationStore.hasPersonalizationConsent(context)) {
            LocalRecommendationEngine.start(context)
        }
    }
    LaunchedEffect(session.cookie) {
        if (session.isLoggedIn) session.refreshProfile()
    }

    val normalized = search.trim().lowercase()
    val hasPluginExtensions = hasPluginUiEntries(PluginUiSlot.Extensions, normalized)
    val lyricsSearchItems = if (normalized.isBlank()) emptyList() else listOf(
        SettingsItem(SettingsRoute.SystemPlayback, stringResource(R.string.settings_route_system_playback), "▣", "系统歌词显示 通知 锁屏 system lyrics"),
        SettingsItem(SettingsRoute.FloatingLyrics, stringResource(R.string.settings_route_floating), "▤", "悬浮窗歌词 悬浮歌词 floating lyrics"),
    )
    val visibleSections = SettingsSections.mapNotNull { section ->
        val items = if (section.title == "应用") section.items + lyricsSearchItems else section.items
        val filtered = items.filter { item ->
            val supported = when (item.route) {
                SettingsRoute.Messages, SettingsRoute.ListenTogether -> sourceId.builtIn == MusicSource.Netease
                SettingsRoute.KugouLiteVip -> sourceId.builtIn == MusicSource.KugouLite
                else -> true
            }
            supported && (normalized.isBlank() || listOf(item.route.title, item.subtitle, item.keywords)
                .joinToString(" ").lowercase().contains(normalized))
        }
        filtered.takeIf { it.isNotEmpty() || (section.title == "扩展" && hasPluginExtensions) }?.let { SettingsSection(section.title, it) }
    }

    // ⚠ 2026-09-29：状态栏避让必须放在 `verticalScroll` **之后**（即滚动内容的内边距里）。
    //   原来 `.statusBarsPadding()` 打在 `verticalScroll` 之前 ⇒ 滚动视口被压到状态栏下缘
    //   (41dp)，滚上去的内容一律在 y=41dp 被裁掉、**永远进不了状态栏/挖孔区域**。
    //   改成内边距后静止态位置不变（18+41），滚动时头部从状态栏底下穿出。
    val statusBarTop = rememberMeloXStableStatusBarHeight()
    // 🔴 2026-11-15（渐进模糊折叠版）：大标题→小标题断点弹簧 + 顶部渐进模糊玻璃。
    val settingsHeaderCollapse = rememberMeloXHeaderCollapse(rootScrollState)
    val settingsHeaderEdge = rememberMeloXHeaderScrollEdge(rootScrollState)
    // 页面自建 glasmio 录制层：scrim 玻璃采样**页面自身**（不含 scrim 自己），避免自反馈。
    val headerBackdrop = rememberGlasmioLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        // 录制层（官方结构：链上只挂 layerBackdrop + track，fade 在内部子层 ——
        // 同一链会让 Offscreen 与录制互为引用 ⇒ libhwui 渲染树环栈溢出）。
        Box(
            Modifier
                .fillMaxSize()
                .glasmioLayerBackdrop(headerBackdrop)
                .glasmioTrackBackdropPosition(headerBackdrop),
        ) {
        // 🔴 2026-11-16：录制层内不透明实底（官方 GlasmioPageBody 结构）——
        //   模糊采样有实底才真糊，避免「白纱漏东西」。普通 background 不成环。
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        // 前景内容渐隐（录制层内部子层，官方 GlasmioPageBody 结构）。
        Box(
            Modifier
                .fillMaxSize()
                .meloXScrollEdgeContentFade(settingsHeaderEdge, statusBarTop),
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rootScrollState)
                .padding(horizontal = 20.dp)
                // 横屏关分屏：大标题不画，页面整体上移到顶部 tab 胶囊栏下沿。
                .padding(top = com.lladlam.melox.ui.glass.meloXRootPageTopInset(statusBarTop), bottom = MeloXBottomContentClearance),
        ) {
            MeloXIosTopBar(
                title = stringResource(R.string.tab_settings),
                modifier = Modifier.padding(horizontal = 0.dp),
                contentPadding = PaddingValues(horizontal = 0.dp),
                collapseProgress = settingsHeaderCollapse,
            )
        Spacer(Modifier.height(14.dp))
        SettingsSearchField(value = search, onValueChange = { search = it })
        Spacer(Modifier.height(20.dp))

        if (normalized.isBlank() || stringResource(R.string.settings_account_keywords).contains(normalized)) {
            if (sourceId.builtIn == null) com.lladlam.melox.ui.provider.SelectedPluginServicesCard(sourceId, onOpenServices) else SettingsAccountCard(
                source = sourceId.builtIn ?: source,
                revision = accountRevision,
                session = session,
                onLogin = onLogin,
                onLoginForSource = { accountLoginSource = it },
                onOpenAccount = onOpenAccount,
                onOpenServices = onOpenServices,
                onOpenProviderAccount = { accountCenterSource = it },
            )
            Spacer(Modifier.height(24.dp))
        }

        visibleSections.forEach { section ->
            val sectionTitle = stringResource(when (section.title) {
                "应用" -> R.string.settings_section_app
                "扩展" -> R.string.settings_section_more
                "历史" -> R.string.settings_section_history
                else -> R.string.settings_section_about
            })
            // Search results must stay visible even when their section is collapsed.
            val expanded = normalized.isNotBlank() || section.title !in collapsed
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val next = if (section.title in collapsed) collapsed - section.title else collapsed + section.title
                        collapsedSections = next.joinToString("|")
                        MeloXSettingsPreferences.setString(context, "settings_collapsed_sections", collapsedSections)
                    }
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    sectionTitle,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                MeloXSymbolIcon(
                    symbol = MeloXSymbol.ChevronRight,
                    modifier = Modifier.size(18.dp).rotate(if (expanded) 90f else 0f),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.38f),
                )
            }
            if (expanded) {
                if (section.title == "扩展") PluginUiEntries(PluginUiSlot.Extensions, filter = normalized)
                if (section.items.isNotEmpty()) SettingsSectionCard(section) { selected ->
                    if (selected == SettingsRoute.Messages && onOpenMessages != null) {
                        onOpenMessages()
                    } else {
                        // 详情页是**独立 Activity** ⇒ 整页推入转场由平台负责（可连续打断、
                        // 带系统屏幕圆角、支持预测式返回）。见 [MeloXSettingsDetailActivity]。
                        MeloXSettingsDetailActivity.launch(context, selected, source)
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        if (visibleSections.isEmpty() && normalized.isNotBlank()) {
            Text(
                stringResource(R.string.settings_search_empty),
                modifier = Modifier.padding(vertical = 36.dp),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
            )
        }

        if (normalized.isBlank()) {
            SettingsResetCard()
            Spacer(Modifier.height(18.dp))
            if (session.isLoggedIn) {
                SettingsDangerButton(stringResource(R.string.settings_sign_out)) { session.clear() }
            }
        }
        } // 设置滚动 Column 闭合
        } // 前景渐隐内部层 Box 闭合（官方结构）
        } // 页面录制层 Box 闭合（防自反馈）
        // 🔴 2026-11-15（渐进模糊折叠版）：悬浮顶栏（玻璃 scrim + 折叠小标题）。
        MeloXGlassHeaderScrim(
            title = stringResource(R.string.tab_settings),
            backdrop = headerBackdrop,
            collapseProgress = settingsHeaderCollapse,
            blurProgress = settingsHeaderEdge,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun SettingsSearchField(value: String, onValueChange: (String) -> Unit) {
    MeloXGlassTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        leadingContent = {
            MeloXSymbolIcon(
                symbol = MeloXSymbol.Search,
                modifier = Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f),
            )
        },
        placeholder = stringResource(R.string.settings_search_placeholder),
        textStyle = androidx.compose.ui.text.TextStyle(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 16.sp,
            lineHeight = 21.sp,
        ),
    )
}

@Composable
private fun SettingsAccountCard(
    source: MusicSource,
    revision: Int,
    session: NeteaseSessionStore,
    onLogin: () -> Unit,
    onLoginForSource: (MusicSource) -> Unit,
    onOpenAccount: (() -> Unit)?,
    onOpenServices: (() -> Unit)?,
    onOpenProviderAccount: (MusicSource) -> Unit,
) {
    val accent = com.lladlam.melox.ui.theme.meloXAccent()
    val context = LocalContext.current.applicationContext
    val cached = remember(source, revision) { ProviderProfileCache.read(context, source) }
    var remoteProfile by remember(source, revision) { mutableStateOf<ProviderAccountProfile?>(null) }
    // 无账号体系的音源（本地音乐 / Jellyfin）⇒ 整张账号卡隐藏，只保留「音乐服务」入口。
    val info = settingsAccountInfo(context, source, session, revision, cached, remoteProfile)
    // 昵称/头像是网络资料：进页面时异步拉一次，落本地缓存供下次同步渲染。
    LaunchedEffect(source, revision, info?.loggedIn) {
        if (info?.loggedIn != true) return@LaunchedEffect
        val target = MeloXMusicProviders.create(context)[
            com.lladlam.melox.core.music.model.SourceId.fromBuiltIn(source)
        ] ?: return@LaunchedEffect
        val loaded = runCatching {
            (target as? AccountProfileCapability)?.accountProfile()
                ?: (target as? UserLibraryCapability)?.accountSummary()?.let {
                    ProviderAccountProfile(it.id, it.displayName, it.avatarUrl)
                }
        }.getOrNull()
        if (loaded != null) {
            ProviderProfileCache.write(context, source, loaded.id, loaded.nickname, loaded.avatarUrl)
            remoteProfile = loaded
        }
    }
    if (info == null) {
        if (onOpenServices == null) return
        Text(
            stringResource(R.string.accessibility_account),
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
        )
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
            MeloXIosListRow(
                title = stringResource(R.string.tab_services),
                leading = { MeloXSymbolIcon(MeloXSymbol.MusicNote, Modifier.size(30.dp), accent) },
                chevronTint = accent,
                onClick = onOpenServices,
                showTopSeparator = false,
            )
        }
        return
    }
    // 点击语义：未登录 ⇒ 进**该音源**的登录页；已登录 ⇒ 网易云进账号页（原行为），
    // 其它音源进「音乐服务」页（那里能退出登录 / 换账号）。
    val notLoggedInClick: () -> Unit = {
        if (source == MusicSource.Netease) onLogin() else onLoginForSource(source)
    }
    val loggedInClick: () -> Unit = {
        if (source == MusicSource.Netease) (onOpenAccount ?: onLogin)() else onOpenProviderAccount(source)
    }
    Text(
        stringResource(R.string.accessibility_account),
        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.48f),
    )
    MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
        when {
            info.loggedIn && source == MusicSource.Netease && session.isRefreshing -> MeloXIosListRow(
                title = stringResource(R.string.settings_account_loading),
                leading = { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = accent) },
                onClick = onOpenServices,
                showTopSeparator = false,
            )
            info.loggedIn && info.nickname != null -> MeloXIosListRow(
                title = info.nickname!!,
                leading = {
                    val avatar = info.avatarUrl
                    if (avatar != null) {
                        AsyncImage(model = avatar, contentDescription = null, modifier = Modifier.size(30.dp).clip(CircleShape))
                    } else {
                        MeloXSymbolIcon(MeloXSymbol.Person, Modifier.size(30.dp), accent, MeloXSymbolVariant.Fill)
                    }
                },
                detail = stringResource(R.string.provider_logged_in),
                chevronTint = accent,
                onClick = loggedInClick,
                showTopSeparator = false,
            )
            info.loggedIn -> MeloXIosListRow(
                title = if (source == MusicSource.Netease) stringResource(R.string.account_netease) else source.displayName,
                leading = { MeloXSymbolIcon(MeloXSymbol.Person, Modifier.size(30.dp), accent, MeloXSymbolVariant.Fill) },
                detail = stringResource(R.string.provider_logged_in),
                chevronTint = accent,
                onClick = loggedInClick,
                showTopSeparator = false,
            )
            else -> MeloXIosListRow(
                title = stringResource(R.string.account_login_service,
                    if (source == MusicSource.Netease) stringResource(R.string.account_netease) else source.displayName),
                leading = { MeloXSymbolIcon(MeloXSymbol.Person, Modifier.size(30.dp), accent, MeloXSymbolVariant.Fill) },
                chevronTint = accent,
                onClick = notLoggedInClick,
                showTopSeparator = false,
            )
        }
        if (onOpenServices != null) {
            MeloXIosListRow(
                title = stringResource(R.string.tab_services),
                leading = { MeloXSymbolIcon(MeloXSymbol.MusicNote, Modifier.size(30.dp), accent) },
                chevronTint = accent,
                onClick = onOpenServices,
                showTopSeparator = true,
            )
        }
    }
}

/** 账号卡状态：null = 该音源没有账号体系（隐藏整卡）。 */
private data class SettingsAccountInfo(
    val loggedIn: Boolean,
    val nickname: String? = null,
    val avatarUrl: String? = null,
    val accountId: String? = null,
)

/**
 * 按当前音源读登录态 + 展示资料。
 *
 * ⚠ 这些 `SessionStore` 都是**同步读 SharedPreferences**、不是可观察状态 ⇒ 用 `revision` 做
 *   `remember` 的 key：页面 ON_RESUME（从登录页/外部 Activity 回来）时自增一次，强制重读。
 *   `remote` 是异步拉到的网络资料，`cached` 是上次落盘的资料；优先 remote，其次 cached，
 *   最后回退各 SessionStore 里本来就有的昵称。
 */
@Composable
private fun settingsAccountInfo(
    context: android.content.Context,
    source: MusicSource,
    session: NeteaseSessionStore,
    revision: Int,
    cached: ProviderProfileCache.Entry?,
    remote: ProviderAccountProfile?,
): SettingsAccountInfo? = when (source) {
    MusicSource.Netease -> remember(session.isLoggedIn, session.profile, revision) {
        if (session.isLoggedIn) {
            SettingsAccountInfo(
                loggedIn = true,
                nickname = session.profile?.nickname,
                avatarUrl = session.profile?.avatarUrl,
                accountId = session.profile?.userId?.toString(),
            )
        } else {
            SettingsAccountInfo(false)
        }
    }
    MusicSource.QQMusic -> remember(revision, cached, remote) {
        QQMusicSessionStore.read(context).let { value ->
            SettingsAccountInfo(
                value.isLoggedIn,
                remote?.nickname ?: cached?.nickname,
                remote?.avatarUrl ?: cached?.avatarUrl,
                accountId = remote?.id ?: cached?.accountId ?: value.uin.takeIf(String::isNotBlank),
            )
        }
    }
    MusicSource.Kugou -> remember(revision) {
        KugouSessionStore.read(context).let { value ->
            SettingsAccountInfo(
                value.isLoggedIn,
                accountId = value.userId.takeIf { it > 0L }?.toString(),
            )
        }
    }
    MusicSource.KugouLite -> remember(revision) {
        KugouSessionStore.readLite(context).let { value ->
            SettingsAccountInfo(
                value.isLoggedIn,
                accountId = value.userId.takeIf { it > 0L }?.toString(),
            )
        }
    }
    MusicSource.Kuwo -> remember(revision, cached, remote) {
        KuwoSessionStore.read(context).let { value ->
            SettingsAccountInfo(
                value.isLoggedIn,
                remote?.nickname ?: cached?.nickname ?: value.nickname.takeIf(String::isNotBlank),
                remote?.avatarUrl ?: cached?.avatarUrl,
                accountId = remote?.id ?: cached?.accountId ?: value.userId.takeIf(String::isNotBlank),
            )
        }
    }
    MusicSource.Qishui -> remember(revision, cached, remote) {
        QishuiSessionStore.read(context).let { value ->
            SettingsAccountInfo(
                value.isLoggedIn,
                remote?.nickname ?: cached?.nickname ?: value.nickname.takeIf(String::isNotBlank),
                remote?.avatarUrl ?: cached?.avatarUrl,
                accountId = remote?.id ?: cached?.accountId ?: value.userId.takeIf(String::isNotBlank),
            )
        }
    }
    MusicSource.Spotify -> remember(revision, cached, remote) {
        SpotifySessionStore.read(context).let { value ->
            SettingsAccountInfo(
                value.isLoggedIn,
                remote?.nickname ?: cached?.nickname,
                remote?.avatarUrl ?: cached?.avatarUrl,
                accountId = remote?.id ?: cached?.accountId ?: value.accountId.takeIf(String::isNotBlank),
            )
        }
    }
    MusicSource.Bilibili -> remember(revision, cached, remote) {
        BilibiliSessionStore.read(context).let { value ->
            SettingsAccountInfo(
                value.isLoggedIn,
                remote?.nickname ?: cached?.nickname,
                remote?.avatarUrl ?: cached?.avatarUrl,
                accountId = remote?.id ?: cached?.accountId ?: value.userId.takeIf(String::isNotBlank),
            )
        }
    }
    MusicSource.YouTubeMusic -> remember(revision, cached, remote) {
        YouTubeSessionStore.read(context).let { value ->
            SettingsAccountInfo(
                value.isLoggedIn,
                remote?.nickname ?: cached?.nickname ?: value.accountName.takeIf(String::isNotBlank),
                remote?.avatarUrl ?: cached?.avatarUrl,
                accountId = remote?.id ?: cached?.accountId ?: value.pageId.takeIf(String::isNotBlank),
            )
        }
    }
    MusicSource.AppleMusic -> remember(revision) {
        AppleMusicSessionStore.read(context).let { value ->
            SettingsAccountInfo(
                value.hasUserAuthorization,
                accountId = value.storefront.uppercase().takeIf(String::isNotBlank),
            )
        }
    }
    MusicSource.Local, MusicSource.Jellyfin -> null
}

/** 账号卡点进登录页时整页让位：各音源登录页都是 fillMaxSize 的整屏组件。 */
@Composable
private fun SettingsAccountLogin(
    source: MusicSource,
    onDismiss: () -> Unit,
    onLoggedIn: () -> Unit,
) {
    when (source) {
        MusicSource.QQMusic -> QQMusicLoginScreen(onDismiss = onDismiss, onLoggedIn = onLoggedIn)
        MusicSource.Kugou -> KugouLoginScreen(lite = false, onDismiss = onDismiss, onLoggedIn = onLoggedIn)
        MusicSource.KugouLite -> KugouLoginScreen(lite = true, onDismiss = onDismiss, onLoggedIn = onLoggedIn)
        MusicSource.Kuwo -> KuwoLoginScreen(onDismiss = onDismiss, onLoggedIn = onLoggedIn)
        MusicSource.Qishui -> QishuiLoginScreen(onDismiss = onDismiss, onLoggedIn = onLoggedIn)
        MusicSource.Spotify -> SpotifyLoginScreen(onDismiss = onDismiss, onLoggedIn = onLoggedIn)
        MusicSource.Bilibili -> BilibiliLoginScreen(onDismiss = onDismiss, onLoggedIn = onLoggedIn)
        MusicSource.YouTubeMusic -> YouTubeLoginScreen(onDismiss = onDismiss, onLoggedIn = onLoggedIn)
        MusicSource.AppleMusic -> AppleMusicLoginScreen(onDismiss = onDismiss, onLoggedIn = onLoggedIn)
        // 网易走 Activity（`onLogin`），其余源没有登录页 ⇒ 兜底直接关掉，避免空白页卡住。
        else -> LaunchedEffect(Unit) { onDismiss() }
    }
}

@Composable
private fun SettingsSectionCard(section: SettingsSection, onOpen: (SettingsRoute) -> Unit) {
    val accent = com.lladlam.melox.ui.theme.meloXAccent()
    MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
        section.items.forEach { item ->
            MeloXIosListRow(
                title = item.route.title,
                leading = {
                    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                        val symbol = when (item.route) {
                            SettingsRoute.NetworkUsage -> MeloXSymbol.RadioWaves
                            SettingsRoute.Plugins -> MeloXSymbol.Apps
                            SettingsRoute.PlaylistMigration -> MeloXSymbol.Switch
                            SettingsRoute.RearDisplay -> MeloXSymbol.Devices
                            else -> null
                        }
                        if (symbol == null) MeloXActionIcon(item.symbol, Modifier.size(22.dp), accent)
                        else MeloXSymbolIcon(symbol, Modifier.size(22.dp), accent, iconSize = 22.sp)
                    }
                },
                chevronTint = accent,
                onClick = { onOpen(item.route) },
                showTopSeparator = item != section.items.first(),
            )
        }
    }
}

@Composable
internal fun SettingsDetailScreen(route: SettingsRoute, source: MusicSource, session: NeteaseSessionStore, onBack: () -> Unit) {
    val context = LocalContext.current
    // 历史日推需要在「日历页」与「全屏歌单详情页」之间整体切换形态；塞进下方
    // item { Column { ... } } 会让详情页的 fillMaxSize + 自带 LazyColumn 拿到无限
    // 高度约束并造成同向嵌套滚动异常，故在此提前分派，其余路由完全不受影响。
    if (route == SettingsRoute.DailyHistory) {
        DailyHistoryRoute(title = route.title, onBack = onBack)
        return
    }
    if (route == SettingsRoute.PlaylistMigration) {
        PlaylistMigrationScreen(onBack)
        return
    }
    var marketOpen by androidx.compose.runtime.saveable.rememberSaveable(route) { mutableStateOf(false) }
    if (route == SettingsRoute.Plugins && marketOpen) {
        PluginMarketScreen { marketOpen = false }
        return
    }
    MeloXPinnedListPage(
        title = route.title,
        onNavigateBack = onBack,
        bottomPadding = MeloXBottomContentClearance,
        // 设置页返回键 = glasmio 材质（2026-12-13 用户要求）。
        glasmioBackButton = true,
    ) {
        item(key = "settings-detail:${route.name}") {
            Column {
                when (route) {
                    SettingsRoute.Playback -> PlaybackSettings(context)
                    SettingsRoute.PlayerAppearance -> PlayerAppearanceSettings(context, source)
                    SettingsRoute.FullscreenCover -> FullscreenCoverSettings(context)
                    SettingsRoute.Material -> MaterialSettings(context)
                    SettingsRoute.Lyrics -> LyricsSettings(context, source)
                    SettingsRoute.SystemPlayback -> SystemPlaybackSettings(context)
                    SettingsRoute.FloatingLyrics -> FloatingLyricsSettings(context)
                    SettingsRoute.StatusBarLyrics -> StatusBarLyricsSettings(context)
                    SettingsRoute.ContentFeatures -> ContentFeatureSettings(context)
                    SettingsRoute.Recognition -> MeloXRecognitionPanel(context)
                    SettingsRoute.Messages -> MessagesSettings(context)
                    SettingsRoute.ListenTogether -> ListenTogetherSettings(context)
                    SettingsRoute.KugouLiteVip -> if (source == MusicSource.KugouLite) KugouLiteVipSettings()
                    SettingsRoute.Content -> ContentSettings(context)
                    SettingsRoute.Storage -> StorageSettings(context)
                    SettingsRoute.NetworkUsage -> NetworkUsageSettings(context)
                    SettingsRoute.TabLayout -> TabLayoutSettings(context)
                    SettingsRoute.General -> GeneralSettings(context)
                    SettingsRoute.RemoteConfig -> RemoteConfigSettings()
                    SettingsRoute.About -> AboutSettings(context)
                    SettingsRoute.RearDisplay -> RearDisplaySettings(context)
                    SettingsRoute.Plugins -> PluginSettings { marketOpen = true }
                    SettingsRoute.Legal -> LegalSettings(context)
                    SettingsRoute.Privacy -> PrivacySettings(context)
                    SettingsRoute.Developer -> DeveloperSettings()
                    SettingsRoute.Experimental -> ExperimentalSettings(context, source, session)
                    else -> {}
                }
            }
        }
    }
}

@Composable
private fun LegalSettings(context: android.content.Context) {
    var selectedDocument by remember { mutableStateOf<MeloXLegalDocument?>(null) }
    var cloudControlEnabled by remember { mutableStateOf(MeloXRemoteConfigConsent.enabled(context)) }
    var showCloudControlConsent by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val consentVersion = remember {
        MeloXSettingsPreferences.string(context, "legal_consent_version")
    }

    SettingsGlassGroup {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.settings_legal_documents), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "当前文本版本：$MELOX_LEGAL_VERSION",
                modifier = Modifier.padding(top = 7.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            Text(
                text = if (consentVersion.isBlank()) {
                    stringResource(R.string.settings_legal_no_consent)
                } else {
                    "已同意版本：$consentVersion"
                },
                modifier = Modifier.padding(top = 3.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f),
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
        MeloXIosListRow(
            title = stringResource(R.string.legal_privacy),
            leading = {
                MeloXSymbolIcon(
                    MeloXSymbol.Info,
                    Modifier.size(24.dp),
                    MeloXSystemColors.Blue,
                )
            },
            onClick = { selectedDocument = MeloXLegalDocument.PrivacyPolicy },
            showTopSeparator = false,
        )
        MeloXIosListRow(
            title = stringResource(R.string.settings_legal_disclaimer),
            leading = {
                MeloXSymbolIcon(
                    MeloXSymbol.Book,
                    Modifier.size(24.dp),
                    MeloXSystemColors.Blue,
                )
            },
            onClick = { selectedDocument = MeloXLegalDocument.Disclaimer },
            showTopSeparator = true,
        )
        MeloXIosListRow(
            title = stringResource(R.string.legal_cloud),
            leading = {
                MeloXSymbolIcon(
                    MeloXSymbol.Info,
                    Modifier.size(24.dp),
                    MeloXSystemColors.Blue,
                )
            },
            onClick = { selectedDocument = MeloXLegalDocument.CloudControlPrivacy },
            showTopSeparator = true,
        )
        MeloXIosListRow(
            title = stringResource(R.string.settings_legal_third_party),
            leading = {
                MeloXSymbolIcon(
                    MeloXSymbol.Book,
                    Modifier.size(24.dp),
                    MeloXSystemColors.Blue,
                )
            },
            onClick = { selectedDocument = MeloXLegalDocument.ThirdPartyMusicSources },
            showTopSeparator = true,
        )
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_legal_remote_toggle),
            value = cloudControlEnabled,
            note = stringResource(R.string.settings_legal_remote_note),
            grouped = true,
        ) { requested ->
            if (requested) {
                showCloudControlConsent = true
            } else {
                MeloXRemoteConfigConsent.reject(context)
                cloudControlEnabled = false
                scope.launch { MeloXRemoteConfigRuntime.clearCache(context) }
            }
        }
    }
    Text(
        stringResource(R.string.settings_legal_remote_footer),
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f),
    )

    selectedDocument?.let { document ->
        MeloXLegalDocumentDialog(
            document = document,
            onDismiss = { selectedDocument = null },
        )
    }
    if (showCloudControlConsent) {
        MeloXCloudControlConsentDialog(
            onReject = { showCloudControlConsent = false },
            onAccept = {
                MeloXRemoteConfigConsent.accept(context)
                MeloXRemoteConfigRuntime.initializeAndRefresh(context, BuildConfig.VERSION_CODE, force = true)
                cloudControlEnabled = true
                showCloudControlConsent = false
            },
        )
    }
}

@Composable
private fun PrivacySettings(context: android.content.Context) {
    var algorithmEnabled by remember { mutableStateOf(LocalRecommendationStore.isAlgorithmEnabled(context)) }
    var consent by remember { mutableStateOf(LocalRecommendationStore.hasPersonalizationConsent(context)) }
    var showPolicy by remember { mutableStateOf(false) }
    var showClearPersonalization by remember { mutableStateOf(false) }
    var secondsLeft by remember { mutableIntStateOf(10) }
    val progress by LocalRecommendationStore.progress

    LaunchedEffect(showPolicy) {
        if (!showPolicy) return@LaunchedEffect
        secondsLeft = 10
        while (secondsLeft > 0) { kotlinx.coroutines.delay(1_000L); secondsLeft-- }
    }

    SettingsGlassGroup {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.settings_privacy_data_title), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.settings_privacy_data_body), modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f), fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsExternalToggleRow(stringResource(R.string.settings_privacy_algorithm), algorithmEnabled, stringResource(R.string.settings_privacy_algorithm_note)) {
            algorithmEnabled = it
            LocalRecommendationStore.setAlgorithmEnabled(context, it)
            if (it && consent) LocalRecommendationEngine.start(context) else if (!it) LocalRecommendationEngine.stop()
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        Text(stringResource(R.string.settings_privacy_personalization), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(if (consent) stringResource(R.string.settings_privacy_consented) else stringResource(R.string.settings_privacy_not_consented), modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f))
        SettingsActionButton(if (consent) stringResource(R.string.settings_privacy_withdraw) else stringResource(R.string.settings_privacy_read_policy)) {
            if (consent) {
                consent = false
                LocalRecommendationStore.clearPersonalization(context)
                LocalRecommendationEngine.stop()
            } else showPolicy = true
        }
        SettingsActionButton(stringResource(R.string.settings_privacy_clear_all)) { showClearPersonalization = true }
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.settings_privacy_status), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (progress.isFullAnalysis) "后台全量分析：${progress.stage} · ${progress.processed}/${progress.total}"
                else "快速更新：${progress.stage}",
                modifier = Modifier.padding(top = 8.dp),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
            )
            Text("模型后端：${progress.modelBackend}", modifier = Modifier.padding(top = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f))
            progress.message?.let { Text(it, modifier = Modifier.padding(top = 5.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f)) }
        }
    }
    SettingsActionButton(stringResource(R.string.settings_privacy_start_full)) {
        if (algorithmEnabled && consent) LocalRecommendationEngine.startFullAnalysis(context)
    }
    MeloXAlertDialog(visible = showPolicy, dismissEnabled = secondsLeft == 0, onDismiss = { if (secondsLeft == 0) showPolicy = false }, title = stringResource(R.string.settings_privacy_policy_title)) {
        Text(stringResource(R.string.settings_privacy_policy_body), modifier = Modifier.padding(top = 10.dp), fontSize = 13.sp, lineHeight = 19.sp)
        Spacer(Modifier.height(16.dp))
        SettingsActionButton(if (secondsLeft > 0) "请阅读后等待 ${secondsLeft} 秒" else stringResource(R.string.legal_agree_enable)) {
            if (secondsLeft == 0) {
                consent = true; showPolicy = false
                LocalRecommendationStore.setPersonalizationConsent(context, true)
                LocalRecommendationStore.setConsentAt(context, System.currentTimeMillis())
                if (algorithmEnabled) LocalRecommendationEngine.start(context)
            }
        }
    }
    MeloXAlertDialog(visible = showClearPersonalization, onDismiss = { showClearPersonalization = false }, title = stringResource(R.string.settings_privacy_clear_title)) {
        Text(stringResource(R.string.settings_privacy_clear_body), modifier = Modifier.padding(top = 10.dp), fontSize = 13.sp, lineHeight = 19.sp)
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { showClearPersonalization = false }
            SettingsDangerButton(stringResource(R.string.settings_privacy_clear_confirm), Modifier.weight(1f)) {
                LocalRecommendationEngine.stop()
                LocalRecommendationStore.clearPersonalization(context)
                consent = false
                showClearPersonalization = false
            }
        }
    }
}

@Composable
private fun SystemPlaybackSettings(context: android.content.Context) {
    var systemLyrics by remember { mutableStateOf(MeloXSettingsRuntime.systemLyricsEnabled) }
    var notifications by remember { mutableStateOf(MeloXSettingsRuntime.lyricNotificationsEnabled) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notifications = granted
        MeloXSettingsPreferences.setBoolean(context, "lyrics_notifications_enabled", granted)
    }

    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_system_lyrics),
            value = systemLyrics,
            note = stringResource(R.string.settings_system_lyrics_note),
            grouped = true,
        ) {
            systemLyrics = it
            MeloXSettingsPreferences.setBoolean(context, "system_lyrics_enabled", it)
        }
        val protocol = remember { HyperOsFocusBridge.protocol(context) }
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_system_title_format),
            selected = MeloXSettingsRuntime.systemLyricTitleMode,
            items = listOf(
                MeloXSystemLyricTitleMode.LyricFirst to stringResource(R.string.settings_system_title_lyric),
                MeloXSystemLyricTitleMode.SongFirst to stringResource(R.string.settings_system_title_song),
            ),
            onSelected = { MeloXSettingsPreferences.setString(context, "system_lyrics_title_mode", it.name) },
            grouped = true,
        )
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_lyric_notification),
            value = notifications,
            note = stringResource(R.string.settings_lyric_notification_note),
            grouped = true,
        ) { enabled ->
            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                notifications = enabled
                MeloXSettingsPreferences.setBoolean(context, "lyrics_notifications_enabled", enabled)
            }
        }
        val hyperIsland = remember { mutableStateOf(MeloXSettingsPreferences.boolean(context, "hyperos_super_island_enabled", false)) }
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_hyperos_island),
            value = hyperIsland.value,
            note = stringResource(R.string.settings_hyperos_island_note),
            grouped = true,
        ) { enabled ->
            hyperIsland.value = enabled
            MeloXSettingsPreferences.setBoolean(context, "hyperos_super_island_enabled", enabled)
            if (!enabled) {
                runCatching { HyperOsFocusBridge.clearSuperIsland(context) }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        val notificationActions = listOf(
            com.lladlam.melox.playback.MeloXNotificationAction.PlayMode to stringResource(R.string.notification_mode_cycle),
            com.lladlam.melox.playback.MeloXNotificationAction.Favorite to stringResource(R.string.notification_action_favorite),
            com.lladlam.melox.playback.MeloXNotificationAction.FloatingLyrics to stringResource(R.string.notification_action_floating_lyrics),
            com.lladlam.melox.playback.MeloXNotificationAction.None to stringResource(R.string.settings_notification_none),
        )
        var leftAction by remember {
            mutableStateOf(
                com.lladlam.melox.playback.MeloXNotificationAction.fromPreference(
                    MeloXSettingsPreferences.string(context, "notification_left_action", "").takeIf { it.isNotBlank() },
                    com.lladlam.melox.playback.MeloXNotificationAction.PlayMode,
                ),
            )
        }
        var rightAction by remember {
            mutableStateOf(
                com.lladlam.melox.playback.MeloXNotificationAction.fromPreference(
                    MeloXSettingsPreferences.string(context, "notification_right_action", "").takeIf { it.isNotBlank() },
                    com.lladlam.melox.playback.MeloXNotificationAction.Favorite,
                ),
            )
        }
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_notification_left_action),
            selected = leftAction,
            items = notificationActions,
            onSelected = {
                leftAction = it
                MeloXSettingsPreferences.setString(context, "notification_left_action", it.name)
            },
            grouped = true,
        )
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_notification_right_action),
            selected = rightAction,
            items = notificationActions,
            onSelected = {
                rightAction = it
                MeloXSettingsPreferences.setString(context, "notification_right_action", it.name)
            },
            grouped = true,
        )
        Text(
            stringResource(R.string.settings_notification_slots_hint),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsToggleRow(context, stringResource(R.string.settings_notify_next_line), "lyrics_notification_next_line", false, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_notify_progress), "lyrics_notification_progress", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_notify_artwork), "lyrics_notification_artwork", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_notify_background_only), "lyrics_notification_background_only", false, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_notify_dismiss_paused), "lyrics_notification_dismiss_paused", true, grouped = true)
    }
    NotificationTemplateField(context, stringResource(R.string.settings_notify_title_template), "lyrics_notification_title_template", "{lyric}")
    NotificationTemplateField(context, stringResource(R.string.settings_notify_subtitle_template), "lyrics_notification_subtitle_template", "{song} · {artist}")
    NotificationTemplateField(context, stringResource(R.string.settings_notify_fallback), "lyrics_notification_fallback", "{song} · {artist}")
    Text(
        stringResource(R.string.settings_notify_variables),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f),
        fontSize = 11.sp,
        modifier = Modifier.padding(bottom = 10.dp),
    )
    SettingsActionButton(stringResource(R.string.settings_notify_test)) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel("melox_lyrics", context.getString(R.string.settings_notify_channel_lyrics), NotificationManager.IMPORTANCE_LOW))
        }
        manager.notify(
            10_043,
            NotificationCompat.Builder(context, "melox_lyrics")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("这是测试歌词")
                .setContentText("MeloX · 通知模板预览")
                .setStyle(NotificationCompat.BigTextStyle().bigText("这是测试歌词\n下一句歌词预览"))
                .setSilent(true)
                .build(),
        )
    }
    Spacer(Modifier.height(10.dp))
    LanSettings(context)
}

@Composable
private fun LanSettings(context: android.content.Context) {
    var enabled by remember { mutableStateOf(MeloXLanRuntime.isEnabled(context)) }
    var port by remember { mutableStateOf(MeloXLanRuntime.port(context)) }
    val lanPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            enabled = true
            MeloXLanRuntime.setEnabled(context, true)
            port = MeloXLanRuntime.port(context)
        }
    }
    var pin by remember { mutableStateOf(MeloXLanRuntime.pin(context)) }
    var trusted by remember { mutableStateOf(MeloXLanRuntime.trustedDevices(context)) }
    var recent by remember { mutableStateOf(MeloXLanRuntime.recentPeers(context)) }
    var showPortDialog by remember { mutableStateOf(false) }
    var portText by remember { mutableStateOf(port.toString()) }
    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_lan),
            value = enabled,
            note = stringResource(R.string.settings_lan_note),
            grouped = true,
        ) { value ->
            if (value && !MeloXLanPermissions.has(context)) {
                enabled = false
                MeloXLanRuntime.setEnabled(context, false)
                lanPermissionLauncher.launch(MeloXLanPermissions.permission())
            } else {
                enabled = value
                MeloXLanRuntime.setEnabled(context, value)
                port = MeloXLanRuntime.port(context)
            }
        }
        MeloXIosListRow(
            title = stringResource(R.string.settings_lan_port),
            subtitle = port.toString(),
            onClick = {
                portText = port.toString()
                showPortDialog = true
            },
            showTopSeparator = true,
        )
        MeloXIosListRow(
            title = stringResource(R.string.settings_lan_pin),
            subtitle = pin,
            trailing = {
                Text(
                    stringResource(R.string.settings_lan_pin_refresh),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable {
                        pin = MeloXLanRuntime.regeneratePin(context)
                    },
                )
            },
            showTopSeparator = true,
        )
        if (trusted.isEmpty()) {
            MeloXIosListRow(
                title = stringResource(R.string.settings_lan_trusted),
                subtitle = stringResource(R.string.settings_lan_no_trusted),
                showTopSeparator = true,
            )
        } else {
            trusted.forEach { device ->
                val id = device.optString("deviceId")
                val name = device.optString("name").ifBlank { device.optString("platform") }
                MeloXIosListRow(
                    title = name.ifBlank { stringResource(R.string.settings_lan_trusted) },
                    subtitle = device.optString("platform"),
                    trailing = {
                        Text(
                            stringResource(R.string.settings_lan_remove_trusted),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable {
                                MeloXLanRuntime.removeTrusted(context, id)
                                trusted = MeloXLanRuntime.trustedDevices(context)
                            },
                        )
                    },
                    showTopSeparator = true,
                )
            }
        }
        val recentToAdd = recent.filter { peer ->
            trusted.none { it.optString("deviceId") == peer.optString("deviceId") }
        }
        if (recentToAdd.isNotEmpty()) {
            MeloXIosListRow(
                title = stringResource(R.string.settings_lan_recent),
                subtitle = null,
                showTopSeparator = true,
            )
            recentToAdd.forEach { peer ->
                val id = peer.optString("deviceId")
                val name = peer.optString("name").ifBlank { peer.optString("platform") }
                val platform = peer.optString("platform")
                MeloXIosListRow(
                    title = name.ifBlank { stringResource(R.string.settings_lan_recent) },
                    subtitle = platform,
                    trailing = {
                        Text(
                            stringResource(R.string.settings_lan_add_trusted),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable {
                                MeloXLanRuntime.trustPeer(context, id, name, platform)
                                trusted = MeloXLanRuntime.trustedDevices(context)
                                recent = MeloXLanRuntime.recentPeers(context)
                            },
                        )
                    },
                    showTopSeparator = true,
                )
            }
        }
    }
    MeloXAlertDialog(visible = showPortDialog, onDismiss = { showPortDialog = false }, title = stringResource(R.string.settings_lan_port)) {
        Text(
            stringResource(R.string.settings_lan_port_note),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .56f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(10.dp))
        MeloXGlassTextField(
            value = portText,
            onValueChange = { value -> portText = value.filter(Char::isDigit).take(5) },
            placeholder = "47831",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) {
                showPortDialog = false
            }
            SettingsActionButton(stringResource(R.string.action_done), Modifier.weight(1f)) {
                val requested = portText.toIntOrNull()
                if (requested != null && requested in 1024..65535) {
                    port = MeloXLanRuntime.setPort(context, requested)
                }
                showPortDialog = false
            }
        }
    }
}

@Composable
private fun ExperimentalSettings(context: android.content.Context, source: MusicSource, session: NeteaseSessionStore) {
    var cliEnabled by remember { mutableStateOf(MeloXSettingsPreferences.boolean(context, "experimental_cli_enabled", false)) }
    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_cli_title),
            value = cliEnabled,
            note = stringResource(R.string.settings_cli_note),
            grouped = true,
        ) { enabled ->
            cliEnabled = enabled
            MeloXSettingsPreferences.setBoolean(context, "experimental_cli_enabled", enabled)
        }
    }
    if (cliEnabled) {
        SettingsInfoCard(stringResource(R.string.settings_cli_usage))
    }
    Spacer(Modifier.height(10.dp))
    var mcpEnabled by remember { mutableStateOf(com.lladlam.melox.platform.mcp.MeloXMcpRuntime.isEnabled(context)) }
    var mcpError by remember { mutableStateOf<String?>(null) }
    var mcpCopied by remember { mutableStateOf(false) }
    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_mcp_title),
            value = mcpEnabled,
            note = stringResource(R.string.settings_mcp_note),
            grouped = true,
        ) { enabled ->
            mcpEnabled = enabled
            mcpCopied = false
            mcpError = com.lladlam.melox.platform.mcp.MeloXMcpRuntime.setEnabled(context, enabled)
        }
    }
    if (mcpEnabled) {
        val endpoint = com.lladlam.melox.platform.mcp.MeloXMcpRuntime.endpoint(context)
        val token = com.lladlam.melox.platform.mcp.MeloXMcpRuntime.token(context)
        SettingsInfoCard(
            stringResource(R.string.settings_mcp_endpoint, endpoint) + "\n" +
                stringResource(R.string.settings_mcp_token, token),
        )
        SettingsActionButton(stringResource(R.string.settings_mcp_copy_token)) {
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            clipboard?.setPrimaryClip(
                android.content.ClipData.newPlainText("MeloX MCP token", token),
            )
            mcpCopied = true
        }
        if (mcpCopied) {
            Text(
                stringResource(R.string.settings_mcp_copied),
                color = MeloXSystemColors.Red,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp),
            )
        }
        mcpError?.let { SettingsInfoCard(stringResource(R.string.settings_mcp_failed, it)) }
    }
    Spacer(Modifier.height(10.dp))
    var playbackEnabled by remember { mutableStateOf(PlaybackAccountStore.isEnabled(context)) }
    var showQQLogin by remember { mutableStateOf(false) }
    var showClearPlaybackConfirmation by remember { mutableStateOf(false) }
    var showClearLyricBindingsConfirmation by remember { mutableStateOf(false) }
    var showClearBilibiliAssociationsConfirmation by remember { mutableStateOf(false) }
    var bilibiliLyricAlignment by remember(source) {
        mutableStateOf(MeloXSettingsPreferences.boolean(context, "bilibili_lyric_audio_alignment", false))
    }
    var bilibiliDirectedTraffic by remember(source) {
        mutableStateOf(
            com.lladlam.melox.core.provider.bilibili.BilibiliDirectedTrafficPolicy.isEnabled(context),
        )
    }
    var refreshRevision by remember { mutableIntStateOf(0) }
    var autoSyncEnabled by remember(source) {
        mutableStateOf(MeloXSettingsRuntime.autoSyncWordLyricsEnabled)
    }
    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = hotStringResource(R.string.settings_autosync_word),
            value = autoSyncEnabled,
            note = hotStringResource(R.string.settings_autosync_word_note),
            grouped = true,
        ) { enabled ->
            autoSyncEnabled = enabled
            MeloXSettingsPreferences.setBoolean(context, "autosync_word_lyrics_enabled", enabled)
        }
    }
    Spacer(Modifier.height(10.dp))
    if (autoSyncEnabled) {
        SettingsGlassGroup { AutoSyncModelPanel(context) }
        Spacer(Modifier.height(10.dp))
    }

    val neteaseLoginLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) refreshRevision++
    }

    if (source == MusicSource.Bilibili) {
        SettingsGlassGroup {
            SettingsExternalToggleRow(
                title = stringResource(R.string.settings_bilibili_align),
                value = bilibiliLyricAlignment,
                grouped = true,
            ) { enabled ->
                bilibiliLyricAlignment = enabled
                MeloXSettingsPreferences.setBoolean(context, "bilibili_lyric_audio_alignment", enabled)
            }
        }
        SettingsInfoCard(stringResource(R.string.settings_bilibili_align_warning))
        Spacer(Modifier.height(10.dp))
        SettingsGlassGroup {
            SettingsExternalToggleRow(
                title = stringResource(R.string.settings_bilibili_directed_traffic),
                value = bilibiliDirectedTraffic,
                note = stringResource(R.string.settings_bilibili_directed_traffic_note),
                grouped = true,
            ) { enabled ->
                bilibiliDirectedTraffic = enabled
                com.lladlam.melox.core.provider.bilibili.BilibiliDirectedTrafficPolicy
                    .setEnabled(context, enabled)
            }
        }
        SettingsInfoCard(stringResource(R.string.settings_bilibili_directed_traffic_warning))
        Spacer(Modifier.height(10.dp))
        SettingsActionButton(stringResource(R.string.settings_bilibili_clear)) { showClearBilibiliAssociationsConfirmation = true }
        Spacer(Modifier.height(10.dp))
    }

    MeloXAlertDialog(visible = showClearBilibiliAssociationsConfirmation, onDismiss = { showClearBilibiliAssociationsConfirmation = false }, title = stringResource(R.string.settings_bilibili_clear_title)) {
        Text(stringResource(R.string.settings_bilibili_clear_body), Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { showClearBilibiliAssociationsConfirmation = false }
            SettingsActionButton(stringResource(R.string.provider_clear), Modifier.weight(1f)) {
                BilibiliPlaybackAssociationStore.clear(context)
                showClearBilibiliAssociationsConfirmation = false
            }
        }
    }

    if (showQQLogin) {
        Dialog(
            onDismissRequest = { showQQLogin = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            QQMusicLoginScreen(
                onDismiss = { showQQLogin = false },
                onLoggedIn = { showQQLogin = false; refreshRevision++ },
                targetSlot = PlaybackAccountSlot.Playback,
            )
        }
    }

    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_playback_second_account),
            value = playbackEnabled,
            grouped = true,
        ) { enabled ->
            playbackEnabled = enabled
            PlaybackAccountStore.setEnabled(context, enabled)
            if (!enabled) ProviderPlaybackQualityRuntime.clear()
        }
    }
    if (playbackEnabled) {
        Spacer(Modifier.height(10.dp))
        SettingsGlassGroup {
            SettingsInfoCard(stringResource(R.string.settings_playback_second_account_note))
        }
        Spacer(Modifier.height(10.dp))

        val neteaseCookie = remember(refreshRevision) { NeteaseSessionStore.readPlaybackCookie(context) }
        val qqLoggedIn = remember(refreshRevision) { QQMusicSessionStore.read(context, playback = true).isLoggedIn }

        SettingsGlassGroup {
            MeloXIosListRow(
                title = stringResource(R.string.account_netease),
                subtitle = if (NeteaseSessionStore.containsMusicU(neteaseCookie)) stringResource(R.string.provider_logged_in) else stringResource(R.string.provider_not_signed_in),
                leading = { MeloXSymbolIcon(MeloXSymbol.MusicNote, Modifier.size(24.dp), MaterialTheme.colorScheme.primary) },
                onClick = { neteaseLoginLauncher.launch(MeloXNeteaseLoginActivity.createIntent(context, PlaybackAccountSlot.Playback)) },
                showTopSeparator = false,
            )
            MeloXIosListRow(
                title = stringResource(R.string.settings_qq_music),
                subtitle = if (qqLoggedIn) stringResource(R.string.provider_logged_in) else stringResource(R.string.provider_not_signed_in),
                leading = { MeloXSymbolIcon(MeloXSymbol.MusicNote, Modifier.size(24.dp), MaterialTheme.colorScheme.primary) },
                onClick = { showQQLogin = true },
            )
            MeloXIosListRow(
                title = stringResource(R.string.settings_apple_music),
                leading = { MeloXSymbolIcon(MeloXSymbol.MusicNote, Modifier.size(24.dp), MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)) },
                onClick = null,
            )
        }
        Spacer(Modifier.height(10.dp))
        SettingsDangerButton(stringResource(R.string.settings_clear_second_accounts)) { showClearPlaybackConfirmation = true }
        MeloXAlertDialog(
            visible = showClearPlaybackConfirmation,
            onDismiss = { showClearPlaybackConfirmation = false },
            title = stringResource(R.string.settings_clear_second_accounts_title),
        ) {
            Text(
                stringResource(R.string.settings_clear_second_accounts_body),
                modifier = Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { showClearPlaybackConfirmation = false }
                SettingsActionButton(stringResource(R.string.provider_clear), Modifier.weight(1f)) {
                    PlaybackAccountStore.clear(context)
                    ProviderPlaybackQualityRuntime.clear()
                    refreshRevision++
                    showClearPlaybackConfirmation = false
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    if (!MeloXSettingsRuntime.automaticLyricSelectionEnabled) {
        SettingsInfoCard(stringResource(R.string.settings_auto_lyrics_required))
        return
    }
    var enabled by remember {
        mutableStateOf(MeloXSettingsPreferences.boolean(context, "experimental_lyric_strong_binding", false))
    }
    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_lyric_binding),
            value = enabled,
            grouped = true,
        ) { value ->
            enabled = value
            MeloXSettingsPreferences.setBoolean(context, "experimental_lyric_strong_binding", value)
            if (!value) com.lladlam.melox.core.lyrics.LyricBindingStore.clear(context)
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingsDangerButton(stringResource(R.string.settings_clear_lyric_bindings)) {
        showClearLyricBindingsConfirmation = true
    }
    MeloXAlertDialog(
        visible = showClearLyricBindingsConfirmation,
        onDismiss = { showClearLyricBindingsConfirmation = false },
        title = stringResource(R.string.settings_clear_lyric_bindings_title),
    ) {
        Text(
            stringResource(R.string.settings_clear_lyric_bindings_body),
            modifier = Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) {
                showClearLyricBindingsConfirmation = false
            }
            SettingsDangerButton(stringResource(R.string.provider_clear), Modifier.weight(1f)) {
                com.lladlam.melox.core.lyrics.LyricBindingStore.clear(context)
                showClearLyricBindingsConfirmation = false
            }
        }
    }
}

@Composable
private fun NotificationTemplateField(
    context: android.content.Context,
    title: String,
    key: String,
    default: String,
) {
    var value by remember(key) { mutableStateOf(MeloXSettingsPreferences.string(context, key, default)) }
    Text(title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f), modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
    MeloXGlassTextField(
        value = value,
        onValueChange = {
            value = it.take(80)
            MeloXSettingsPreferences.setString(context, key, value)
        },
        modifier = Modifier.fillMaxWidth(),
        textStyle = androidx.compose.ui.text.TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
    )
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun FloatingLyricsSettings(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        Text(
            text = stringResource(R.string.settings_floating_requires_android_8),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
        )
        return
    }
    var enabled by remember { mutableStateOf(MeloXSettingsRuntime.floatingLyricsEnabled) }
    var permissionGranted by remember { mutableStateOf(AndroidSettings.canDrawOverlays(context)) }

    fun startFloatingLyrics() {
        MeloXSettingsPreferences.setBoolean(context, "floating_lyrics_enabled", true)
        enabled = true
        ContextCompat.startForegroundService(context, Intent(context, MeloXFloatingLyricsService::class.java))
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        permissionGranted = AndroidSettings.canDrawOverlays(context)
        if (permissionGranted) startFloatingLyrics()
    }

    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_floating_show),
            value = enabled,
            note = stringResource(R.string.settings_floating_show_note),
            grouped = true,
        ) { shouldEnable ->
            if (!shouldEnable) {
                enabled = false
                MeloXSettingsPreferences.setBoolean(context, "floating_lyrics_enabled", false)
                context.stopService(Intent(context, MeloXFloatingLyricsService::class.java))
            } else if (AndroidSettings.canDrawOverlays(context)) {
                permissionGranted = true
                startFloatingLyrics()
            } else {
                overlayPermissionLauncher.launch(
                    Intent(
                        AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            }
        }
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_floating_secondary),
            selected = MeloXSettingsRuntime.floatingSecondaryMode,
            items = listOf(
                MeloXSecondaryLyricMode.Auto to stringResource(R.string.settings_floating_secondary_auto),
                MeloXSecondaryLyricMode.Translation to stringResource(R.string.settings_floating_translation),
                MeloXSecondaryLyricMode.Romanization to stringResource(R.string.settings_floating_romanization),
                MeloXSecondaryLyricMode.NextLine to stringResource(R.string.settings_floating_next_line),
                MeloXSecondaryLyricMode.Hidden to stringResource(R.string.settings_floating_hidden),
            ),
            onSelected = { MeloXSettingsPreferences.setString(context, "floating_lyrics_secondary_mode", it.name) },
            grouped = true,
        )
        LyricsChoiceSetting(
            context,
            stringResource(R.string.settings_floating_font_size),
            "floating_lyrics_font_size",
            18,
            listOf(14, 16, 18, 20, 24, 28),
            grouped = true,
        ) { "$it sp" }
        SettingsToggleRow(context, stringResource(R.string.settings_floating_contrast), "floating_lyrics_high_contrast", true, stringResource(R.string.settings_floating_contrast_note), grouped = true)
    }
}

@Composable
private fun StatusBarLyricsSettings(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        Text(
            text = stringResource(R.string.settings_floating_requires_android_8),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
        )
        return
    }
    var enabled by remember { mutableStateOf(MeloXSettingsPreferences.boolean(context, "status_bar_lyrics_enabled", false)) }
    var permissionGranted by remember { mutableStateOf(AndroidSettings.canDrawOverlays(context)) }
    // Bumped by「恢复默认」so the preference-backed rows below are recreated and
    // re-read their stored values (their `remember` caches would otherwise keep
    // showing the pre-reset numbers).
    var resetNonce by remember { mutableStateOf(0) }

    fun startStatusBarLyrics() {
        MeloXSettingsPreferences.setBoolean(context, "status_bar_lyrics_enabled", true)
        enabled = true
        ContextCompat.startForegroundService(context, Intent(context, MeloXStatusBarLyricsService::class.java))
    }

    // Auto-revive: after an APK update (or a force-stop) the foreground service is
    // killed and START_STICKY does NOT bring it back, so the toggle still reads "on"
    // while no lyric is actually showing — the user had to flip it off/on by hand.
    // Re-start the service on entering this page whenever it's enabled but not running.
    DisposableEffect(Unit) {
        if (enabled && AndroidSettings.canDrawOverlays(context) && !isStatusBarLyricsServiceRunning(context)) {
            startStatusBarLyrics()
        }
        onDispose { }
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        permissionGranted = AndroidSettings.canDrawOverlays(context)
        if (permissionGranted) startStatusBarLyrics()
    }

    // Recreating the whole group on reset keeps every preference-backed row in
    // sync: their `remember` caches would otherwise keep showing pre-reset values.
    key(resetNonce) {
        SettingsGlassGroup {
            SettingsExternalToggleRow(
                title = stringResource(R.string.settings_status_bar_show),
                value = enabled,
                note = stringResource(R.string.settings_status_bar_show_note),
                grouped = true,
            ) { shouldEnable ->
                if (!shouldEnable) {
                    enabled = false
                    MeloXSettingsPreferences.setBoolean(context, "status_bar_lyrics_enabled", false)
                    context.stopService(Intent(context, MeloXStatusBarLyricsService::class.java))
                } else if (AndroidSettings.canDrawOverlays(context)) {
                    permissionGranted = true
                    startStatusBarLyrics()
                } else {
                    overlayPermissionLauncher.launch(
                        Intent(
                            AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                }
            }
            // Font size — live while dragging (service listens for pref change)
            PreferenceFloatSlider(
                context,
                stringResource(R.string.settings_status_bar_font_size),
                "status_bar_lyrics_font_size",
                14f,
                10f..30f,
                20,
                live = true,
            ) { "${it.roundToInt()} sp" }
            // Width (0 = auto/WRAP_CONTENT) — live
            val widthAutoLabel = stringResource(R.string.settings_status_bar_width_auto)
            PreferenceFloatSlider(
                context,
                stringResource(R.string.settings_status_bar_width),
                "status_bar_lyrics_width",
                0f,
                0f..600f,
                60,
                live = true,
            ) { if (it < 1f) widthAutoLabel else "${it.roundToInt()} dp" }
            // Opacity — live
            PreferenceFloatSlider(
                context,
                stringResource(R.string.settings_status_bar_alpha),
                "status_bar_lyrics_alpha",
                1f,
                0.1f..1f,
                0,
                live = true,
            ) { "${(it * 100).roundToInt()}%" }
            // Horizontal position — offset from the alignment anchor; 0 = at the
            // anchor (exactly centred for the default "center" alignment).
            PreferenceFloatSlider(
                context,
                stringResource(R.string.settings_status_bar_x),
                "status_bar_lyrics_x",
                0f,
                -400f..400f,
                0,
                live = true,
            ) { "${it.roundToInt()} dp" }
            // Vertical position — live. Negative values pull the lyric up past
            // the content top, into the status bar / camera-cutout area.
            PreferenceFloatSlider(
                context,
                stringResource(R.string.settings_status_bar_y),
                "status_bar_lyrics_y",
                2f,
                -100f..300f,
                0,
                live = true,
            ) { "${it.roundToInt()} dp" }
            // Alignment
            MeloXSettingsDropdown(
                context = context,
                title = stringResource(R.string.settings_status_bar_align),
                prefKey = "status_bar_lyrics_align",
                default = "center",
                items = listOf(
                    "start" to stringResource(R.string.settings_status_bar_align_left),
                    "center" to stringResource(R.string.settings_status_bar_align_center),
                    "end" to stringResource(R.string.settings_status_bar_align_right),
                ),
                grouped = true,
            )
            // Show the song title instead of a frozen lyric line while paused
            SettingsToggleRow(
                context = context,
                title = stringResource(R.string.settings_status_bar_pause_title),
                key = "status_bar_lyrics_pause_title",
                default = true,
                note = stringResource(R.string.settings_status_bar_pause_title_note),
                grouped = true,
            )
            // Hide the whole overlay after a long pause; reappear on resume
            SettingsToggleRow(
                context = context,
                title = stringResource(R.string.settings_status_bar_hide_on_pause),
                key = "status_bar_lyrics_hide_on_long_pause",
                default = true,
                note = stringResource(R.string.settings_status_bar_hide_on_pause_note),
                grouped = true,
            )
            // Color picker (preset swatches + custom RGB)
            StatusBarLyricsColorRow(context)
            // Transition effect
            MeloXSettingsDropdown(
                context = context,
                title = stringResource(R.string.settings_status_bar_transition),
                prefKey = "status_bar_lyrics_transition",
                default = MeloXStatusBarLyricsService.TRANSITION_FADE,
                items = listOf(
                    MeloXStatusBarLyricsService.TRANSITION_NONE to stringResource(R.string.settings_status_bar_transition_none),
                    MeloXStatusBarLyricsService.TRANSITION_FADE to stringResource(R.string.settings_status_bar_transition_fade),
                    MeloXStatusBarLyricsService.TRANSITION_BLUR to stringResource(R.string.settings_status_bar_transition_blur),
                    MeloXStatusBarLyricsService.TRANSITION_SLIDE_UP to stringResource(R.string.settings_status_bar_transition_slide_up),
                    MeloXStatusBarLyricsService.TRANSITION_SLIDE_DOWN to stringResource(R.string.settings_status_bar_transition_slide_down),
                    MeloXStatusBarLyricsService.TRANSITION_SLIDE_LEFT to stringResource(R.string.settings_status_bar_transition_slide_left),
                    MeloXStatusBarLyricsService.TRANSITION_SLIDE_RIGHT to stringResource(R.string.settings_status_bar_transition_slide_right),
                    MeloXStatusBarLyricsService.TRANSITION_SPRING_UP to stringResource(R.string.settings_status_bar_transition_spring),
                    MeloXStatusBarLyricsService.TRANSITION_SCALE_FADE to stringResource(R.string.settings_status_bar_transition_scale),
                ),
                grouped = true,
            )
            // Restore defaults
            MeloXIosListRow(
                title = stringResource(R.string.settings_status_bar_reset),
                onClick = {
                    MeloXSettingsPreferences.setFloat(context, "status_bar_lyrics_font_size", 14f)
                    MeloXSettingsPreferences.setFloat(context, "status_bar_lyrics_width", 0f)
                    MeloXSettingsPreferences.setFloat(context, "status_bar_lyrics_alpha", 1f)
                    MeloXSettingsPreferences.setFloat(context, "status_bar_lyrics_x", 0f)
                    MeloXSettingsPreferences.setFloat(context, "status_bar_lyrics_y", 2f)
                    MeloXSettingsPreferences.setString(context, "status_bar_lyrics_color", "#FFE53935")
                    MeloXSettingsPreferences.setString(context, "status_bar_lyrics_align", "center")
                    MeloXSettingsPreferences.setString(context, "status_bar_lyrics_transition", MeloXStatusBarLyricsService.TRANSITION_FADE)
                    // Recreate the rows so they display the restored values.
                    resetNonce++
                },
            )
        }
    }
}

/**
 * Best-effort check for whether [MeloXStatusBarLyricsService] is currently alive.
 * `getRunningServices` is deprecated and only reports the caller's own services, but
 * that's exactly what we query for here, and it still works for an app's own foreground
 * service. If the API ever stops reporting it, this returns false — which just means we
 * restart a service that was maybe already up (harmless: startForegroundService is
 * idempotent for an already-running service), never one that stays dead.
 */
private fun isStatusBarLyricsServiceRunning(context: android.content.Context): Boolean {
    val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? ActivityManager
        ?: return false
    @Suppress("DEPRECATION")
    return am.getRunningServices(Int.MAX_VALUE).any {
        it.service.className == MeloXStatusBarLyricsService::class.java.name
    }
}

private val StatusBarLyricPaletteColors = listOf(
    0xFFE53935.toInt(), 0xFFFF6F91.toInt(), 0xFFFB8C00.toInt(), 0xFFFDD835.toInt(),
    0xFF43A047.toInt(), 0xFF26C6DA.toInt(), 0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(),
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(),
)

private fun formatStatusBarLyricColor(color: Int): String =
    String.format(java.util.Locale.ROOT, "#%08X", color)

@Composable
private fun StatusBarLyricsColorRow(context: android.content.Context) {
    val groupRowIndex = LocalSettingsGroupRowIndex.current
    var expanded by remember { mutableStateOf(false) }
    var showTopSeparator by remember { mutableStateOf(false) }
    val color = remember { mutableStateOf(MeloXSettingsPreferences.string(context, "status_bar_lyrics_color", "#FFE53935")) }

    fun persist(value: Int) {
        color.value = formatStatusBarLyricColor(value)
        MeloXSettingsPreferences.setString(context, "status_bar_lyrics_color", color.value)
    }

    MeloXIosListRow(
        title = stringResource(R.string.settings_status_bar_color),
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(runCatching { Color(AwtColor.parseColor(color.value)) }.getOrDefault(Color(0xFFE53935))),
                )
                MeloXSymbolIcon(
                    symbol = MeloXSymbol.ChevronRight,
                    modifier = Modifier.size(18.dp).rotate(if (expanded) 90f else 0f),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.38f),
                )
            }
        },
        showTopSeparator = showTopSeparator,
        onClick = { expanded = !expanded },
    )
    LaunchedEffect(Unit) { showTopSeparator = groupRowIndex.intValue++ > 0 }

    if (expanded) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                StatusBarLyricPaletteColors.forEach { preset ->
                    val selected = runCatching { AwtColor.parseColor(color.value) }.getOrNull() == preset
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(preset))
                            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                            .clickable { persist(preset) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.settings_floating_text_color_custom),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
            )
            var base by remember { mutableStateOf(runCatching { AwtColor.parseColor(color.value) }.getOrDefault(0xFFE53935.toInt())) }
            listOf(
                Triple(stringResource(R.string.settings_floating_color_red), 0xFF0000, { c: Int -> AwtColor.red(c) }),
                Triple(stringResource(R.string.settings_floating_color_green), 0x00FF00, { c: Int -> AwtColor.green(c) }),
                Triple(stringResource(R.string.settings_floating_color_blue), 0x0000FF, { c: Int -> AwtColor.blue(c) }),
            ).forEach { (label, mask, channel) ->
                var channelValue by remember(mask) { mutableStateOf(((base and mask.toInt()) shr (if (mask == 0xFF0000) 16 else if (mask == 0x00FF00) 8 else 0)).toFloat()) }
                SettingsFloatSlider(
                    label,
                    channelValue,
                    0f..255f,
                    255,
                ) { value ->
                    channelValue = value
                    val shifted = if (mask == 0xFF0000) 16 else if (mask == 0x00FF00) 8 else 0
                    base = (base and mask.toInt().inv()) or (value.roundToInt() shl shifted)
                    persist(base or 0xFF000000.toInt())
                }
            }
        }
    }
}


@Composable
private fun PlaybackSettings(context: android.content.Context) {
    var quality by remember { mutableStateOf(MusicQualityPreferences.read(context)) }
    val qualityOptions = MusicQuality.entries.map { it to it.displayLabel() }
    var volumeMode by remember { mutableStateOf(MeloXSettingsRuntime.volumeControlMode) }
    SettingsGlassGroup {
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_playback_quality),
            selected = quality,
            items = qualityOptions,
            onSelected = { quality = it; PlaybackCommands.changeQuality(context, it) },
            grouped = true,
        )
        var networkQualityEnabled by remember {
            mutableStateOf(com.lladlam.melox.core.audio.MeloXNetworkQualityPolicy.isEnabled(context))
        }
        var wifiQuality by remember {
            mutableStateOf(com.lladlam.melox.core.audio.MeloXNetworkQualityPolicy.wifiQuality(context))
        }
        var mobileQuality by remember {
            mutableStateOf(com.lladlam.melox.core.audio.MeloXNetworkQualityPolicy.mobileQuality(context))
        }
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_network_quality_auto),
            value = networkQualityEnabled,
            note = stringResource(R.string.settings_network_quality_auto_note),
            grouped = true,
        ) { enabled ->
            networkQualityEnabled = enabled
            com.lladlam.melox.core.audio.MeloXNetworkQualityPolicy.setEnabled(context, enabled)
            com.lladlam.melox.playback.MeloXNetworkQualityMonitor.refresh(context)
        }
        if (networkQualityEnabled) {
            MeloXSettingsDropdown(
                title = stringResource(R.string.settings_network_quality_wifi),
                selected = wifiQuality,
                items = qualityOptions,
                onSelected = {
                    wifiQuality = it
                    com.lladlam.melox.core.audio.MeloXNetworkQualityPolicy.setWifiQuality(context, it)
                    com.lladlam.melox.playback.MeloXNetworkQualityMonitor.refresh(context)
                },
                grouped = true,
            )
            MeloXSettingsDropdown(
                title = stringResource(R.string.settings_network_quality_mobile),
                selected = mobileQuality,
                items = qualityOptions,
                onSelected = {
                    mobileQuality = it
                    com.lladlam.melox.core.audio.MeloXNetworkQualityPolicy.setMobileQuality(context, it)
                    com.lladlam.melox.playback.MeloXNetworkQualityMonitor.refresh(context)
                },
                grouped = true,
            )
        }
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_volume_slider),
            selected = volumeMode,
            items = listOf(
                MeloXVolumeControlMode.System to stringResource(R.string.settings_volume_system),
                MeloXVolumeControlMode.Player to stringResource(R.string.settings_volume_player),
            ),
            onSelected = { volumeMode = it; MeloXSettingsPreferences.setString(context, "playback_volume_mode", it.name) },
            grouped = true,
        )
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_allow_other_apps),
            "playback_allow_other_apps",
            false,
            stringResource(R.string.settings_allow_other_apps_note),
            grouped = true,
        )
        SettingsToggleRow(context, stringResource(R.string.settings_remember_player_page), "playback_remember_page", true, grouped = true)
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_save_queue_on_exit),
            "playback_save_queue",
            true,
            stringResource(R.string.settings_save_queue_on_exit_note),
            grouped = true,
        )
        SettingsToggleRow(context, stringResource(R.string.settings_heart_mode_on_launch), "playback_heart_mode_on_launch", false, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_previous_restarts), "playback_previous_restarts", true, grouped = true)
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_cloud_shuffle),
            "playback_cloud_shuffle",
            true,
            stringResource(R.string.settings_cloud_shuffle_note),
            grouped = true,
        )
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_skip_unavailable),
            "playback_skip_unavailable",
            true,
            stringResource(R.string.settings_skip_unavailable_note),
            grouped = true,
        )
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_show_quality_tip),
            "player_show_quality_tip",
            true,
            stringResource(R.string.settings_show_quality_tip_note),
            grouped = true,
        )
    }
    Spacer(Modifier.height(10.dp))
    EqualizerSettings(context)
    Spacer(Modifier.height(10.dp))
    AutoMixSettings(context)
    Spacer(Modifier.height(10.dp))
    AnalysisCacheSettings(context)
}

@Composable
private fun EqualizerSettings(context: android.content.Context) {
    var enabled by remember { mutableStateOf(MeloXSettingsPreferences.boolean(context, "equalizer_enabled", false)) }
    var preset by remember { mutableStateOf(MeloXSettingsPreferences.string(context, "equalizer_preset", "Flat")) }
    var preamp by remember { mutableStateOf(MeloXSettingsPreferences.number(context, "equalizer_preamp_db", 0f)) }
    SettingsExternalToggleRow(stringResource(R.string.settings_equalizer), enabled, stringResource(R.string.settings_equalizer_note)) {
        enabled = it
        MeloXSettingsPreferences.setBoolean(context, "equalizer_enabled", it)
    }
    if (!enabled) return
    Text(stringResource(R.string.settings_eq_presets), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
    Spacer(Modifier.height(8.dp))
    SettingsGlassGroup {
        MeloXEqualizerController.PRESETS.keys.forEach { value ->
            val label = mapOf(
                "Flat" to stringResource(R.string.settings_eq_flat), "Bass" to stringResource(R.string.settings_eq_bass), "Vocal" to stringResource(R.string.settings_eq_vocal), "Treble" to stringResource(R.string.settings_eq_treble),
                "Electronic" to "电子", "Rock" to "摇滚", "Classical" to "古典", "Custom" to stringResource(R.string.settings_eq_custom),
            ).getValue(value)
            SettingsChoiceRow(label, preset == value) {
                preset = value
                MeloXSettingsPreferences.setString(context, "equalizer_preset", value)
            }
        }
    }
    if (preset == "Custom") {
        Spacer(Modifier.height(12.dp))
        listOf("31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz")
            .forEachIndexed { index, label ->
                var gain by remember(index) {
                    mutableStateOf(MeloXSettingsPreferences.number(context, "equalizer_custom_band_$index", 0f))
                }
                SettingsFloatSlider(label, gain, -12f..12f, 47, { value ->
                    val rounded = kotlin.math.round(value * 2f) / 2f
                    if (rounded > 0f) "+%.1f dB".format(rounded) else "%.1f dB".format(rounded)
                }) { value ->
                    gain = kotlin.math.round(value * 2f) / 2f
                    MeloXSettingsPreferences.setFloat(context, "equalizer_custom_band_$index", gain)
                }
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.settings_eq_preamp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
    Spacer(Modifier.height(8.dp))
    SettingsFloatSlider(stringResource(R.string.settings_eq_input_gain), preamp, -12f..12f, 47, { value ->
        val rounded = kotlin.math.round(value * 2f) / 2f
        if (rounded > 0f) "+%.1f dB".format(rounded) else "%.1f dB".format(rounded)
    }) { value ->
        preamp = kotlin.math.round(value * 2f) / 2f
        MeloXSettingsPreferences.setFloat(context, "equalizer_preamp_db", preamp)
    }
}

@Composable
private fun AutoMixSettings(context: android.content.Context) {
    var settings by remember { mutableStateOf(MeloXAutoMixSettings.read(context)) }
    fun refresh() { settings = MeloXAutoMixSettings.read(context) }
    var showSmartQueueIntro by remember { mutableStateOf(false) }

    val legacyAutoMix = remember { MeloXSettingsPreferences.boolean(context, "playback_auto_mix", false) }
    var autoMixEnabled by remember {
        mutableStateOf(MeloXPlaybackModePreferences.autoMix(context) || legacyAutoMix)
    }
    LaunchedEffect(legacyAutoMix) {
        if (legacyAutoMix) {
            MeloXPlaybackModePreferences.setAutoMix(context, true)
            MeloXSettingsPreferences.setBoolean(context, "playback_auto_mix", false)
        }
    }
    SettingsGlassGroup {
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_automix),
            value = autoMixEnabled,
            note = stringResource(R.string.settings_automix_note),
            grouped = true,
        ) {
            autoMixEnabled = it
            MeloXPlaybackModePreferences.setAutoMix(context, it)
        }
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_transition_animation),
            value = MeloXSettingsRuntime.transitionUiEnabled,
            grouped = true,
        ) { enabled ->
            MeloXSettingsPreferences.setBoolean(context, "transition_ui_enabled", enabled)
            MeloXSettingsRuntime.transitionUiEnabled = enabled
        }
    }
    if (autoMixEnabled) {
        Spacer(Modifier.height(10.dp))
        if (settings.mode == MeloXAutoMixMode.Smart) SettingsGlassGroup {
            SettingsExternalToggleRow(
                title = stringResource(R.string.settings_smart_queue),
                value = MeloXSettingsRuntime.smartQueueEnabled,
                grouped = true,
            ) { enabled ->
                if (enabled && !MeloXSettingsPreferences.boolean(context, "smart_queue_intro_shown", false)) {
                    showSmartQueueIntro = true
                } else {
                    MeloXPlaybackModePreferences.setSmartQueue(context, enabled)
                    MeloXSettingsRuntime.smartQueueEnabled = enabled
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SettingsGlassGroup {
            MeloXSettingsDropdown(
            title = stringResource(R.string.settings_automix_mode),
            selected = settings.mode,
            items = listOf(MeloXAutoMixMode.Smart to stringResource(R.string.settings_automix_smart), MeloXAutoMixMode.Fixed to stringResource(R.string.settings_automix_fixed)),
            onSelected = { MeloXPlaybackModePreferences.setAutoMixString(context, "automix_mode", it.name); refresh() },
            grouped = true,
        )
        if (settings.mode == MeloXAutoMixMode.Smart) {
            SettingsExternalToggleRow(stringResource(R.string.settings_skip_quiet_opening), settings.skipQuietOpening, stringResource(R.string.settings_skip_quiet_opening_note), grouped = true) {
                MeloXPlaybackModePreferences.setAutoMixBoolean(context, "automix_skip_quiet_opening", it)
                refresh()
            }
            val limitOptions = listOf(
                -1 to "不限",
                20 to "前 20 首",
                40 to "前 40 首",
                60 to "前 60 首",
                100 to "前 100 首",
            )
            MeloXSettingsDropdown(
                title = "队列分析上限",
                selected = limitOptions.minByOrNull {
                    kotlin.math.abs(settings.smartQueueAnalysisLimit - it.first)
                }?.first ?: 60,
                items = limitOptions,
                onSelected = { MeloXPlaybackModePreferences.setAutoMixInt(context, "automix_smart_queue_analysis_limit", it); refresh() },
                grouped = true,
            )
            SettingsExternalToggleRow(stringResource(R.string.settings_analyze_streaming), settings.analyzeStreaming, stringResource(R.string.settings_analyze_streaming_note), grouped = true) {
                MeloXPlaybackModePreferences.setAutoMixBoolean(context, "automix_analyze_streaming", it)
                refresh()
            }
            MeloXSettingsDropdown(
                title = stringResource(R.string.settings_smart_transition_length),
                selected = settings.transitionBars,
                items = listOf(4, 8, 16).map { it to "$it 小节" },
                onSelected = { MeloXPlaybackModePreferences.setAutoMixInt(context, "automix_transition_bars", it); refresh() },
                grouped = true,
            )
            MeloXSettingsDropdown(
                title = stringResource(R.string.settings_tail_cut),
                selected = settings.tailCutBars,
                items = listOf(0 to stringResource(R.string.settings_tail_keep), 2 to "提前 2 小节", 4 to "提前 4 小节", 8 to "提前 8 小节"),
                onSelected = { MeloXPlaybackModePreferences.setAutoMixInt(context, "automix_tail_cut_bars", it); refresh() },
                grouped = true,
            )
            val defaultConfidence = MeloXAutoMixSettings.DEFAULT_MINIMUM_CONFIDENCE.toFloat()
            val confidenceOptions = listOf(.20f, defaultConfidence, .30f, .42f, .55f, .70f)
            MeloXSettingsDropdown(
                title = stringResource(R.string.settings_min_confidence),
                selected = confidenceOptions.minByOrNull { kotlin.math.abs(settings.minimumConfidence - it) } ?: defaultConfidence,
                items = confidenceOptions.map { it to "${kotlin.math.round(it * 100).toInt()}%" },
                onSelected = { MeloXPlaybackModePreferences.setAutoMixFloat(context, "automix_minimum_confidence", it); refresh() },
                grouped = true,
            )
        }
        val durationOptions = listOf(3_000L, 6_000L, 8_000L, 12_000L, 16_000L, 20_000L)
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_crossfade_duration),
            selected = durationOptions.minByOrNull { kotlin.math.abs(settings.fixedDurationMs - it) } ?: 6_000L,
            items = durationOptions.map { it to "${it / 1_000} 秒" },
            onSelected = { MeloXPlaybackModePreferences.setAutoMixLong(context, "automix_fixed_duration_ms", it); refresh() },
            grouped = true,
        )
        val preloadOptions = listOf(30_000L, 60_000L, 90_000L, 120_000L, 180_000L)
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_preload_lead),
            selected = preloadOptions.minByOrNull { kotlin.math.abs(settings.preloadLeadMs - it) } ?: 60_000L,
            items = preloadOptions.map { it to "${it / 1_000} 秒" },
            onSelected = { MeloXPlaybackModePreferences.setAutoMixLong(context, "automix_preload_lead_ms", it); refresh() },
            grouped = true,
        )
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_fade_curve),
            selected = settings.fadeCurve,
            items = listOf(
                MeloXAutoMixFadeCurve.EqualPower to stringResource(R.string.settings_fade_equal_power),
                MeloXAutoMixFadeCurve.Smooth to stringResource(R.string.settings_fade_smooth),
                MeloXAutoMixFadeCurve.Linear to stringResource(R.string.settings_fade_linear),
            ),
            onSelected = { MeloXPlaybackModePreferences.setAutoMixString(context, "automix_fade_curve", it.name); refresh() },
            grouped = true,
        )
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_analysis_fallback),
            selected = settings.fallback,
            items = listOf(
                MeloXAutoMixFallback.Crossfade to stringResource(R.string.settings_fallback_selected_duration),
                MeloXAutoMixFallback.ShortCrossfade to stringResource(R.string.settings_fallback_short_crossfade),
                MeloXAutoMixFallback.Normal to stringResource(R.string.settings_fallback_normal),
            ),
            onSelected = { MeloXPlaybackModePreferences.setAutoMixString(context, "automix_fallback", it.name); refresh() },
            grouped = true,
        )
        SettingsExternalToggleRow(stringResource(R.string.settings_tempo_matching), settings.tempoMatching, stringResource(R.string.settings_tempo_matching_note), grouped = true) {
            MeloXPlaybackModePreferences.setAutoMixBoolean(context, "automix_tempo_matching", it)
            refresh()
        }
        if (settings.tempoMatching) {
            val adjustmentOptions = listOf(.02f, .05f, .08f, .10f)
            MeloXSettingsDropdown(
                title = stringResource(R.string.settings_max_tempo_adjustment),
                selected = adjustmentOptions.minByOrNull { kotlin.math.abs(settings.maxTempoAdjustment - it) } ?: .05f,
                items = adjustmentOptions.map { it to "${(it * 100).toInt()}%" },
                onSelected = { MeloXPlaybackModePreferences.setAutoMixFloat(context, "automix_max_tempo_adjustment", it); refresh() },
                grouped = true,
            )
        }
    }
    }
    MeloXAlertDialog(visible = showSmartQueueIntro, onDismiss = { showSmartQueueIntro = false }, title = stringResource(R.string.settings_smart_queue)) {
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.settings_smart_queue_intro))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.settings_smart_queue_rules), fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.settings_smart_queue_rule_closest))
        Text(stringResource(R.string.settings_smart_queue_rule_unique))
        Text(stringResource(R.string.settings_smart_queue_rule_background))
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { showSmartQueueIntro = false }
            SettingsActionButton(stringResource(R.string.settings_action_enable), Modifier.weight(1f)) {
                MeloXPlaybackModePreferences.setSmartQueue(context, true)
                MeloXSettingsRuntime.smartQueueEnabled = true
                MeloXSettingsPreferences.setBoolean(context, "smart_queue_intro_shown", true)
                showSmartQueueIntro = false
            }
        }
    }
}

@Composable
private fun AnalysisCacheSettings(context: android.content.Context) {
    var showClearConfirmation by remember { mutableStateOf(false) }
    SettingsGlassGroup {
        SettingsActionButton(stringResource(R.string.settings_clear_analysis_cache)) { showClearConfirmation = true }
    }
    MeloXAlertDialog(visible = showClearConfirmation, onDismiss = { showClearConfirmation = false }, title = "") {
        Text(stringResource(R.string.settings_clear_analysis_cache_confirm))
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { showClearConfirmation = false }
            SettingsActionButton(stringResource(R.string.settings_privacy_clear_confirm), Modifier.weight(1f)) {
                MeloXAudioAnalysisPreferences.clearAll(context)
                showClearConfirmation = false
            }
        }
    }
}

@Composable
private fun FullscreenCoverSettings(context: android.content.Context) {
    // ★ 2026-12-12：「全屏封面」独立二级页 —— 竖屏 / 横屏各自一个独立开关（都默认关）。
    //   竖屏沿用原有 key `player_portrait_fullscreen_cover`；横屏新 key
    //   `player_landscape_fullscreen_cover`。两开关互不影响。
    SettingsGlassGroup {
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_portrait_fullscreen_cover),
            "player_portrait_fullscreen_cover",
            false,
            stringResource(R.string.settings_portrait_fullscreen_cover_note),
            grouped = true,
        )
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_landscape_fullscreen_cover),
            "player_landscape_fullscreen_cover",
            false,
            stringResource(R.string.settings_landscape_fullscreen_cover_note),
            grouped = true,
        )
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsToggleRow(context, stringResource(R.string.mv_cover_title), "bilibili_mv_cover", false, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.mv_unmetered_title), "bilibili_mv_unmetered_only", true, grouped = true)
    }
    val policy = if (MeloXSettingsRuntime.bilibiliMvUnmeteredOnly) R.string.mv_unmetered_note else R.string.mv_metered_note
    Text(stringResource(policy), modifier = Modifier.padding(horizontal = 18.dp).padding(top = 8.dp),
        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(stringResource(R.string.mv_cover_note), modifier = Modifier.padding(horizontal = 18.dp).padding(top = 6.dp),
        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PlayerAppearanceSettings(context: android.content.Context, source: MusicSource) {
    val scope = rememberCoroutineScope()
    // Selecting "custom image" must not persist until an image actually
    // imports; otherwise cancelling the picker leaves an image-less mode.
    val restoreArtworkModeIfCustomImageEmpty: () -> Unit = {
        if (MeloXSettingsRuntime.playerBackgroundMode == MeloXPlayerBackgroundMode.CustomImage &&
            MeloXSettingsRuntime.customBackgroundPath == null
        ) {
            MeloXSettingsPreferences.setString(
                context,
                "player_background_mode",
                MeloXPlayerBackgroundMode.BlurredArtwork.name,
            )
        }
    }
    val pickCustomBackground = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) {
            restoreArtworkModeIfCustomImageEmpty()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                MeloXCustomBackgroundStore.import(context, uri)
            }
            if (imported == null) {
                Toast.makeText(context, R.string.settings_custom_background_failed, Toast.LENGTH_SHORT).show()
                restoreArtworkModeIfCustomImageEmpty()
            } else {
                MeloXSettingsPreferences.setString(context, "player_custom_background_path", imported)
                MeloXSettingsPreferences.setString(
                    context,
                    "player_background_mode",
                    MeloXPlayerBackgroundMode.CustomImage.name,
                )
            }
        }
    }
    val pickCustomBackgroundImage: () -> Unit = {
        pickCustomBackground.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }
    SettingsGlassGroup {
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_page_appearance),
            selected = MeloXSettingsRuntime.pageAppearance,
            items = listOf(
                MeloXPageAppearance.MeloX to stringResource(R.string.settings_page_appearance_melox),
                MeloXPageAppearance.Sonify to stringResource(R.string.settings_page_appearance_sonify),
            ),
            onSelected = {
                MeloXSettingsPreferences.setString(context, "page_appearance", it.name)
            },
            grouped = true,
        )
    }
    Spacer(Modifier.height(18.dp))
    LyricsStringChoiceSetting(
        context,
        stringResource(R.string.settings_player_shell),
        "player_shell",
        MeloXSettingsRuntime.playerShell.name,
        com.lladlam.melox.ui.settings.MeloXPlayerShell.entries.map { it.name },
    ) {
        when (com.lladlam.melox.ui.settings.MeloXPlayerShell.valueOf(it)) {
            com.lladlam.melox.ui.settings.MeloXPlayerShell.AppleMusic -> "Apple Music"
            com.lladlam.melox.ui.settings.MeloXPlayerShell.Classic -> "经典播放器（手机 / 平板 / 横屏）"
        }
    }
    Spacer(Modifier.height(10.dp))
    // ★ 2026-12-12（用户口径）：底栏/迷你栏材质分段控件 + 毛玻璃开关**收进独立
    //   「材质」二级页**（两档液态滑块 + 液态玻璃调节）。外观页只留一行带箭头入口。
    //   ⚠ 这一行自己必须包一层 `SettingsGlassGroup`，否则没有白底卡片（用户 2026-12-12
    //     报「一级设置里的材质选项没有被白条框起来」）。
    SettingsGlassGroup {
        MeloXIosListRow(
            title = stringResource(R.string.settings_route_material),
            chevronTint = com.lladlam.melox.ui.theme.meloXAccent(),
            onClick = { MeloXSettingsDetailActivity.launch(context, SettingsRoute.Material, source) },
            showTopSeparator = false,
        )
    }
    Spacer(Modifier.height(10.dp))
    // ★ 2026-12-06（用户要求「隐藏音量条的功能，放在外观设置，默认显示」）：
    //   从「播放」页移到「外观」页 —— 它影响的是播放页的版面布局，属于外观而非播放行为。
    //   默认 true（显示）；隐藏后播放页控件块用 weight 消化空出的高度（见
    //   MeloXNowPlayingCoreControls 的 Column），进度条/走带位置不动、底部三键仍贴底。
    SettingsToggleRow(
        context,
        stringResource(R.string.settings_show_volume_slider),
        "playback_show_volume_slider",
        true,
        stringResource(R.string.settings_show_volume_slider_note),
    )
    Spacer(Modifier.height(18.dp))
    // 独立的「展开 / 收起动画」分类：与背景、玻璃等外观项并列，
    // 不再混在「播放」页里。
    Text(
        stringResource(R.string.settings_section_transition),
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f),
        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
    )
    // ⚠ 档位值与文案都取自 `MeloXPlayerTransitionDurationTier`（单一真源），
    //   标签必须先在 Composable 作用域取好（label 是普通 (Int) -> String）。
    val transitionDurationLabels = meloXTransitionDurationLabels()
    LyricsChoiceSetting(
        context,
        stringResource(R.string.settings_player_transition_duration),
        // ⚠ 不能直接用裸 getInt：运行时的旧默认迁移在
        //   `playerTransitionDurationMs()` 里，两条路径不同源会导致
        //   「设置显示没变、实际已变」。
        key = MeloXSettingsPreferences.KEY_PLAYER_TRANSITION_DURATION_MS,
        selectedProvider = { MeloXSettingsPreferences.playerTransitionDurationMs(context) },
        values = MeloXPlayerTransitionDurationTier.allMillis,
    ) { ms -> transitionDurationLabels[ms] ?: ms.toString() }
    SettingsGlassGroup {
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_player_background),
            selected = MeloXSettingsRuntime.playerBackgroundMode,
            items = listOf(
                MeloXPlayerBackgroundMode.FlowingLight to stringResource(R.string.settings_bg_flowing_light),
                MeloXPlayerBackgroundMode.AppleLyrics to stringResource(R.string.settings_bg_apple_lyrics),
                MeloXPlayerBackgroundMode.BlurredArtwork to stringResource(R.string.settings_bg_blurred_artwork),
                MeloXPlayerBackgroundMode.CustomImage to stringResource(R.string.settings_bg_custom_image),
            ),
            onSelected = { mode ->
                if (mode == MeloXPlayerBackgroundMode.CustomImage &&
                    MeloXSettingsRuntime.customBackgroundPath == null
                ) {
                    // Persist the mode only after import succeeds (in the
                    // picker callback); cancelling keeps the old background.
                    pickCustomBackgroundImage()
                } else {
                    MeloXSettingsPreferences.setString(context, "player_background_mode", mode.name)
                }
            },
            grouped = true,
        )
        if (MeloXSettingsRuntime.playerBackgroundMode == MeloXPlayerBackgroundMode.CustomImage) {
            val customBackgroundPath = MeloXSettingsRuntime.customBackgroundPath
            MeloXIosListRow(
                title = stringResource(
                    if (customBackgroundPath == null) {
                        R.string.settings_custom_background_pick
                    } else {
                        R.string.settings_custom_background_change
                    },
                ),
                leading = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (customBackgroundPath == null) {
                            MeloXSymbolIcon(
                                MeloXSymbol.Plus,
                                Modifier.size(18.dp),
                                MaterialTheme.colorScheme.onSurface.copy(alpha = .55f),
                            )
                        } else {
                            AsyncImage(
                                model = File(customBackgroundPath),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                },
                onClick = pickCustomBackgroundImage,
            )
            if (customBackgroundPath != null) {
                MeloXIosListRow(
                    title = stringResource(R.string.settings_custom_background_remove),
                    onClick = {
                        MeloXCustomBackgroundStore.delete(context, customBackgroundPath)
                        MeloXSettingsPreferences.setString(context, "player_custom_background_path", "")
                        MeloXSettingsPreferences.setString(
                            context,
                            "player_background_mode",
                            MeloXPlayerBackgroundMode.BlurredArtwork.name,
                        )
                    },
                )
            }
        }
        // 流光背景专属调参：只在「取色流动光影」模式下出现（上游 0.6.2 d9b0714，
        // 标签按本地惯例写死中文，不走 stringResource）。
        if (MeloXSettingsRuntime.playerBackgroundMode == MeloXPlayerBackgroundMode.FlowingLight) {
            PreferenceFloatSlider(
                context,
                stringResource(R.string.settings_flowing_speed),
                "player_flowing_speed",
                1f,
                .25f..2f,
                6,
            ) { "%.2fx".format(it) }
            PreferenceFloatSlider(
                context,
                stringResource(R.string.settings_flowing_saturation),
                "player_flowing_saturation",
                1f,
                0f..2f,
                19,
            ) { "${(it * 100).toInt()}%" }
            PreferenceFloatSlider(
                context,
                stringResource(R.string.settings_flowing_brightness),
                "player_flowing_brightness",
                1f,
                .4f..1.6f,
                11,
            ) { "${(it * 100).toInt()}%" }
            // 自动混音时把饱和度与速度平滑推到 2.00x，混音结束再缓回。
            SettingsToggleRow(
                context,
                stringResource(R.string.settings_flowing_mix_boost),
                "player_flowing_mix_boost",
                false,
                grouped = true,
            )
            // 2026-11-30（方案 A+D，对照 meilox `MeshStaticModeKey`）：撑不住全屏流光的机器
            // 会被自动静态化（只保留换歌 600ms 换色过渡）。关一次再开会清掉自动降级结果、
            // 重新判定，用户随时可以强制回到流动。
            SettingsToggleRow(
                context,
                stringResource(R.string.settings_flowing_animate),
                "player_flowing_animate",
                true,
                grouped = true,
            )
        }
        SettingsToggleRow(context, stringResource(R.string.settings_background_isolation), "player_background_isolation", true, stringResource(R.string.settings_background_isolation_note), grouped = true)
        // ★ 2026-12-12：「全屏封面」从外观页的单个竖屏 toggle 升级为独立二级页
        //   （竖屏 + 横屏各自独立开关）。外观页只留一行带箭头的入口。
        //   ⚠ 这里要用 LocalSettingsGroupRowIndex 手动占位，保持玻璃分组分隔线计数连续。
        val fullscreenCoverGroupIndex = LocalSettingsGroupRowIndex.current
        val fullscreenCoverShowTopSeparator = remember { fullscreenCoverGroupIndex.intValue++.let { it > 0 } }
        MeloXIosListRow(
            title = stringResource(R.string.settings_route_fullscreen_cover),
            chevronTint = com.lladlam.melox.ui.theme.meloXAccent(),
            onClick = { MeloXSettingsDetailActivity.launch(context, SettingsRoute.FullscreenCover, source) },
            showTopSeparator = fullscreenCoverShowTopSeparator,
        )
        // 只显示档位本身（用户要求）：不再带「· 省电 / · 均衡 / · 推荐」这类副文案。
        // 之前那串说明让每个条目变成两行，Glasmio 菜单按 `itemCount × 单行高` 估高度，
        // 最后一项（60 FPS）就会被底板裁掉——「看不见但点得到」。
        LyricsChoiceSetting(context, stringResource(R.string.settings_background_fps), "lyrics_background_frame_rate", 24, listOf(15, 24, 30, 45, 60), grouped = true) { value ->
            "$value FPS"
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsToggleRow(context, stringResource(R.string.settings_reduce_motion), "reduce_motion", false, stringResource(R.string.settings_reduce_motion_note), grouped = true)
        // 🔴 2026-12-08 R111：转场时背景页缩小下沉（默认关）。
        //   关掉后那 5 条逐帧链路整块不挂载（缩放层 / chrome 变换层 / 背板逐帧重录 /
        //   压暗 scrim / 黑色舞台）；打开会恢复 iOS 那套背景后退观感，代价是每帧整屏重录。
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_recede_on_transition),
            "general_recede_enabled",
            false,
            stringResource(R.string.settings_recede_on_transition_note),
            grouped = true,
        )
        SettingsToggleRow(context, stringResource(R.string.settings_artwork_motion), "player_artwork_motion", true, grouped = true)
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_screen_awake_scope),
            selected = MeloXSettingsRuntime.screenAwakeMode,
            items = listOf(
                MeloXScreenAwakeMode.Disabled to stringResource(R.string.settings_skyline_off),
                MeloXScreenAwakeMode.Player to stringResource(R.string.settings_awake_player),
                MeloXScreenAwakeMode.Lyrics to stringResource(R.string.settings_awake_lyrics),
                MeloXScreenAwakeMode.HiddenLyricsInterface to stringResource(R.string.settings_awake_hidden_lyrics),
            ),
            onSelected = { MeloXSettingsPreferences.setString(context, "player_screen_awake_mode", it.name) },
            grouped = true,
        )
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_immersive_playback),
            "immersive_playback",
            false,
            stringResource(R.string.settings_immersive_playback_note),
            grouped = true,
        )
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_bottom_bar_lock_dark),
            "bottom_bar_lock_dark_in_dark_mode",
            true,
            stringResource(R.string.settings_bottom_bar_lock_dark_note),
            grouped = true,
        )
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_library_playlist_search_hidden),
            "library_playlist_search_hidden",
            false,
            stringResource(R.string.settings_library_playlist_search_hidden_note),
            grouped = true,
        )
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_library_playlist_show_artwork),
            "library_playlist_show_artwork",
            false,
            stringResource(R.string.settings_library_playlist_show_artwork_note),
            grouped = true,
        )
    }
}

@Composable
private fun LyricsSettings(context: android.content.Context, source: MusicSource) {
    var contributed by remember { mutableStateOf(MeloXSharedLyrics.uploadCount(context)) }
    var withdrawMessage by remember { mutableStateOf<String?>(null) }
    var withdrawConfirmVisible by remember { mutableStateOf(false) }
    var quota by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val withdrawScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { quota = MeloXSharedLyrics.dailyLimits(context) }

    // 贡献数卡片（样式对齐「存储管理」页首卡）
    Box(Modifier.fillMaxWidth().meloXContentSurface(MeloXShapes.largeCard).padding(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            MeloXSymbolIcon(MeloXSymbol.Sparkles, Modifier.size(30.dp), MaterialTheme.colorScheme.onSurface)
            Text(
                stringResource(R.string.settings_lyrics_shared_title),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f),
            )
            Text(
                "$contributed",
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.settings_lyrics_shared_note, contributed),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .50f),
            )
        }
    }
    Spacer(Modifier.height(18.dp))
    Text(
        stringResource(R.string.settings_lyrics_quota, quota?.first ?: 20, quota?.second ?: 5),
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f),
    )
    SettingsToggleRow(
        context,
        stringResource(R.string.settings_lyrics_prefer_cloud),
        "shared_lyrics_prefer_cloud",
        false,
        stringResource(R.string.settings_lyrics_prefer_cloud_note),
        grouped = true,
    )
    SettingsActionButton(stringResource(R.string.settings_lyrics_withdraw)) {
        withdrawConfirmVisible = true
    }
    MeloXWithdrawConfirmDialog(
        visible = withdrawConfirmVisible,
        submittedCount = contributed,
        onDismiss = { withdrawConfirmVisible = false },
        onConfirm = {
            withdrawConfirmVisible = false
            withdrawScope.launch {
                val count = MeloXSharedLyrics.withdraw(context)
                withdrawMessage = when {
                    count == null -> context.getString(R.string.settings_lyrics_withdraw_failed)
                    count == 0 -> context.getString(R.string.settings_lyrics_withdraw_empty)
                    else -> context.getString(R.string.settings_lyrics_withdraw_done, count)
                }
                withdrawMessage?.let { text ->
                    android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
                }
                if (count != null) {
                    contributed = MeloXSharedLyrics.uploadCount(context)
                    MeloXProviderLyricsLoader.invalidateSharedCache()
                }
            }
        },
    )
    withdrawMessage?.let { text ->
        Text(
            text,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f),
        )
    }
    // Group 1: 歌词渲染质量-逐字歌词-普通LRC-点击跳转-长按分享-间奏倒计时-自动跟随-手动滚动恢复-减弱动画
    SettingsGlassGroup {
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_lyrics_rendering),
            selected = MeloXSettingsRuntime.lyricRenderingQuality,
            items = listOf(
                MeloXLyricsRenderingQuality.Low to stringResource(R.string.settings_lyrics_quality_low),
                MeloXLyricsRenderingQuality.Balanced to stringResource(R.string.settings_lyrics_quality_balanced),
                MeloXLyricsRenderingQuality.High to stringResource(R.string.settings_lyrics_quality_high),
            ),
            onSelected = { MeloXSettingsPreferences.setString(context, "lyrics_rendering_quality", it.name) },
            grouped = true,
        )
        SettingsRowNote(stringResource(R.string.settings_lyrics_quality_note))
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_auto_select), "lyrics_auto_select", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_word_by_word), "lyrics_word_by_word", true, grouped = true)
        var recognitionEnabled by remember {
            mutableStateOf(MeloXSettingsPreferences.boolean(context, "lyrics_recognition_fallback", false))
        }
        var confirmRecognition by remember { mutableStateOf(false) }
        fun updateRecognition(enabled: Boolean) {
            MeloXSettingsPreferences.setBoolean(context, "lyrics_recognition_fallback", enabled)
            recognitionEnabled = enabled
        }
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_lyrics_recognition_fallback),
            value = recognitionEnabled,
            grouped = true,
        ) { enabled ->
            if (enabled) confirmRecognition = true else updateRecognition(false)
        }
        MeloXAlertDialog(
            visible = confirmRecognition,
            onDismiss = { confirmRecognition = false },
            title = stringResource(R.string.settings_lyrics_recognition_fallback),
        ) {
            Text(stringResource(R.string.settings_lyrics_recognition_fallback_note))
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { confirmRecognition = false }
                SettingsActionButton(stringResource(R.string.settings_action_enable), Modifier.weight(1f)) {
                    confirmRecognition = false
                    updateRecognition(true)
                }
            }
        }
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_pseudo_timing), "lyrics_pseudo_timing", false, stringResource(R.string.settings_lyrics_pseudo_timing_note), grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_qq_bracket_backing), "lyrics_qq_bracket_backing", false, stringResource(R.string.settings_lyrics_qq_bracket_backing_note), grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_tap_seek), "lyrics_tap_seek", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_long_press_share), "lyrics_long_press_share", true, grouped = true)
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_lyrics_sung_tint),
            "lyrics_sung_cover_tint",
            false,
            stringResource(R.string.settings_lyrics_sung_tint_note),
            grouped = true,
        )
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_lyrics_smooth_position),
            "lyrics_smooth_position",
            true,
            stringResource(R.string.settings_lyrics_smooth_position_note),
            grouped = true,
        )
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_interlude), "lyrics_interlude_countdown", true, stringResource(R.string.settings_lyrics_interlude_note), grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_auto_follow), "lyrics_auto_follow", true, grouped = true)
        LyricsChoiceSetting(context, stringResource(R.string.settings_lyrics_follow_delay), "lyrics_follow_delay_ms", 3_000, listOf(1_500, 3_000, 5_000, 8_000), grouped = true) { context.getString(R.string.settings_seconds_float, it / 1_000f) }
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_reduce_motion), "lyrics_reduce_motion", false, stringResource(R.string.settings_lyrics_reduce_motion_note), grouped = true)
    }
    // Group 2: 显示翻译-翻译歌词大小-翻译歌词亮度
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsToggleRow(context, stringResource(R.string.settings_show_translation), "lyrics_translation", true, grouped = true)
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_translation_size), "lyrics_translation_font_scale", .65f, listOf(.5f, .55f, .6f, .65f, .7f, .75f, .8f), grouped = true) { "${(it * 100).toInt()}%" }
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_translation_brightness), "lyrics_translation_opacity", .9f, listOf(.4f, .5f, .6f, .7f, .8f, .9f), grouped = true) { "${(it * 100).toInt()}%" }
        LyricsStringChoiceSetting(
            context, stringResource(R.string.settings_translation_scope), "lyrics_translation_display_mode",
            MeloXLyricAnnotationDisplayMode.AllLines.name, MeloXLyricAnnotationDisplayMode.entries.map { it.name }, grouped = true,
        ) { if (it == MeloXLyricAnnotationDisplayMode.FocusedLine.name) context.getString(R.string.settings_annotation_focused) else context.getString(R.string.settings_annotation_all) }
        SettingsToggleRow(context, stringResource(R.string.settings_show_romanization), "lyrics_romanization", false, grouped = true)
        LyricsStringChoiceSetting(
            context, stringResource(R.string.settings_romanization_scope), "lyrics_romanization_display_mode",
            MeloXLyricAnnotationDisplayMode.FocusedLine.name, MeloXLyricAnnotationDisplayMode.entries.map { it.name }, grouped = true,
        ) { if (it == MeloXLyricAnnotationDisplayMode.FocusedLine.name) context.getString(R.string.settings_annotation_focused) else context.getString(R.string.settings_annotation_all) }
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_romanization_size), "lyrics_romanization_font_scale", .65f, listOf(.5f, .55f, .6f, .65f, .7f, .75f, .8f), grouped = true) { "${(it * 100).toInt()}%" }
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_romanization_brightness), "lyrics_romanization_opacity", .9f, listOf(.4f, .5f, .6f, .7f, .8f, .9f), grouped = true) { "${(it * 100).toInt()}%" }
    }

    // Group 3: 歌词提前量-提前量同时应用于逐字高亮-歌词刷新率-歌词字号-歌词字重-抬升方式
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        LyricsChoiceSetting(context, stringResource(R.string.settings_lyrics_advance), "lyrics_advance_ms", 0, listOf(-1_000, -500, -200, 0, 200, 500, 1_000, 2_000, 5_000), grouped = true) { value ->
            if (value == 0) context.getString(R.string.player_lyric_sync) else if (value > 0) context.getString(R.string.settings_lyrics_ahead_ms, value) else context.getString(R.string.settings_lyrics_behind_ms, -value)
        }
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_advance_words), "lyrics_advance_word_by_word", false, grouped = true)
        LyricsChoiceSetting(context, stringResource(R.string.settings_lyrics_refresh_rate), "lyrics_refresh_rate", 60, listOf(30, 60, 90, 120), grouped = true) { "$it FPS" }
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_lyrics_font_size), "lyrics_font_scale", 1f, listOf(.85f, 1f, 1.12f, 1.25f), grouped = true) { "${(it * 100).toInt()}%" }
        LyricsStringChoiceSetting(
            context, stringResource(R.string.settings_lyrics_font_weight), "lyrics_font_weight", MeloXLyricsFontWeight.Heavy.name,
            MeloXLyricsFontWeight.entries.map { it.name }, grouped = true,
        ) { value ->
            when (MeloXLyricsFontWeight.valueOf(value)) {
                MeloXLyricsFontWeight.Light -> context.getString(R.string.settings_weight_light)
                MeloXLyricsFontWeight.Regular -> context.getString(R.string.settings_weight_regular)
                MeloXLyricsFontWeight.Medium -> context.getString(R.string.settings_weight_medium)
                MeloXLyricsFontWeight.SemiBold -> context.getString(R.string.settings_weight_semibold)
                MeloXLyricsFontWeight.Bold -> context.getString(R.string.settings_weight_bold)
                MeloXLyricsFontWeight.Heavy -> context.getString(R.string.settings_weight_heavy)
            }
        }
        LyricsStringChoiceSetting(
            context, stringResource(R.string.settings_lyrics_lift), "lyrics_lift_mode", MeloXLyricsGroupingMode.Character.name,
            MeloXLyricsGroupingMode.entries.map { it.name }, grouped = true,
        ) { if (it == MeloXLyricsGroupingMode.Word.name) context.getString(R.string.settings_lift_word) else context.getString(R.string.settings_lift_character) }
    }

    // Group 4: 长音识别方式-逐字歌词光效-仅长音显示光晕-逐字光晕-长音延展-长音判定时长-行间距-远近模糊
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        LyricsStringChoiceSetting(
            context, stringResource(R.string.settings_long_tone_detection), "lyrics_long_tone_detection", MeloXLyricsGroupingMode.Character.name,
            MeloXLyricsGroupingMode.entries.map { it.name }, grouped = true,
        ) { if (it == MeloXLyricsGroupingMode.Word.name) context.getString(R.string.settings_detect_word) else context.getString(R.string.settings_detect_character) }
        SettingsToggleRow(context, stringResource(R.string.settings_lyrics_glow), "lyrics_glow_enabled", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_glow_long_tones_only), "lyrics_glow_long_tones_only", true, grouped = true)
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_glow_strength), "lyrics_glow_strength", 1f, listOf(0f, .6f, 1f, 1.4f), grouped = true) { if (it == 0f) context.getString(R.string.settings_skyline_off) else "${(it * 100).toInt()}%" }
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_long_tone_stretch), "lyrics_long_tone_strength", 1f, listOf(0f, .6f, 1f, 1.4f), grouped = true) { if (it == 0f) context.getString(R.string.settings_skyline_off) else "${(it * 100).toInt()}%" }
        LyricsChoiceSetting(context, stringResource(R.string.settings_long_tone_threshold), "lyrics_long_tone_threshold_ms", 950, listOf(300, 500, 700, 950, 1_200, 1_500), grouped = true) { context.getString(R.string.settings_seconds_2f, it / 1000f) }
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_line_spacing), "lyrics_spacing_scale", 1f, listOf(.8f, 1f, 1.2f, 1.4f), grouped = true) { "${(it * 100).toInt()}%" }
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_depth_blur), "lyrics_blur_strength", 1f, listOf(0f, .5f, .8f, 1f), grouped = true) { if (it == 0f) context.getString(R.string.settings_skyline_off) else "${(it * 100).toInt()}%" }
    }

    // Group 5: 当前行放大-未播放文字亮度-控制栏自动隐藏-滚动隐藏UI阈值
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_focus_scale), "lyrics_focus_scale", 1.02f, listOf(1f, 1.02f, 1.04f, 1.08f), grouped = true) { "${(it * 100).toInt()}%" }
        LyricsFloatChoiceSetting(context, stringResource(R.string.settings_inactive_opacity), "lyrics_inactive_opacity", .42f, listOf(.3f, .42f, .5f, .6f), grouped = true) { "${(it * 100).toInt()}%" }
        LyricsChoiceSetting(context, stringResource(R.string.settings_controls_auto_hide), "lyrics_interface_auto_hide_ms", 5_000, (3..15).map { it * 1_000 }, grouped = true) { context.getString(R.string.settings_seconds, it / 1_000) }
        LyricsChoiceSetting(context, stringResource(R.string.settings_scroll_hide_threshold), "lyrics_scroll_hide_threshold_dp", 200, listOf(40, 80, 120, 160, 200, 240), grouped = true) { "$it dp" }
    }

    // Group 6: 启用位移回弹-启用升格回弹-升格回弹时长-焦点回弹时长
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        SettingsToggleRow(context, stringResource(R.string.settings_cascade_bounce_enabled), "lyrics_cascade_bounce_enabled", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_scale_bounce_enabled), "lyrics_scale_bounce_enabled", true, grouped = true)
        LyricsChoiceSetting(context, stringResource(R.string.settings_scale_bounce_duration), "lyrics_scale_bounce_duration_ms", 580, listOf(150, 250, 350, 450, 580, 700, 800), grouped = true) { "${it}ms" }
        LyricsChoiceSetting(context, stringResource(R.string.settings_focus_bounce_duration), "lyrics_focus_color_lead_ms", 0, listOf(-300, -200, -100, -50, 0, 50, 100, 200, 300), grouped = true) { if (it == 0) context.getString(R.string.player_lyric_sync) else "${it}ms" }
    }

    // Group 7: 最大回弹弹性-回弹强度梯度-升格回弹弹性
    Spacer(Modifier.height(10.dp))
    PreferenceFloatSlider(context, stringResource(R.string.settings_max_cascade_bounce), "lyrics_cascade_bounce", .26f, 0f..8f / 10f, 79) { "${(it * 100).toInt()}%" }
    PreferenceFloatSlider(context, stringResource(R.string.settings_bounce_gradient), "lyrics_cascade_bounce_gradient", .85f, 0f..1f, 99) { "${(it * 100).toInt()}%" }
    PreferenceFloatSlider(context, stringResource(R.string.settings_scale_bounce_amount), "lyrics_scale_bounce", .32f, 0f..5f / 10f, 49) { "${(it * 100).toInt()}%" }

    // Group 8: 高光渐变宽度-渐变削减程度
    Spacer(Modifier.height(10.dp))
    PreferenceFloatSlider(context, stringResource(R.string.settings_highlight_width), "lyrics_highlight_gradient_width", .7f, .4f..3f, 25) { context.getString(R.string.settings_char_widths, it) }
    PreferenceFloatSlider(context, stringResource(R.string.settings_gradient_reduction), "lyrics_highlight_gradient_reduction", .65f, 0f..1f, 19) { "${(it * 100).toInt()}%" }

    // Group 9: 焦点垂直位置-默认逐句模糊加强-隐藏UI逐句模糊加强-非焦点歌词变暗
    Spacer(Modifier.height(10.dp))
    PreferenceFloatSlider(context, stringResource(R.string.settings_focus_position), "lyrics_focus_position", .25f, .05f..8f / 10f, 74) { context.getString(R.string.settings_focus_from_top, (it * 100).toInt()) }
    PreferenceFloatSlider(context, stringResource(R.string.settings_distance_blur), "lyrics_distance_blur_scale", 1.05f, 0f..1.5f, 29) { "${(it * 100).toInt()}%" }
    PreferenceFloatSlider(context, stringResource(R.string.settings_hidden_blur), "lyrics_hidden_blur_scale", .85f, 0f..1.5f, 29) { "${(it * 100).toInt()}%" }
    PreferenceFloatSlider(context, stringResource(R.string.settings_dim_amount), "lyrics_dim_amount", 1f, 0f..1f, 49) { "${(it * 100).toInt()}%" }

    // Group 10: 基础拖尾延迟-逐句拖尾增量-后续歌词启动延迟-拖尾追赶节奏-追赶速度梯度-位移收束时长
    Spacer(Modifier.height(10.dp))
    PreferenceFloatSlider(context, stringResource(R.string.settings_cascade_delay), "lyrics_cascade_delay_ms", 0f, 0f..100f, 99) { "${it.toInt()} ms" }
    PreferenceFloatSlider(context, stringResource(R.string.settings_cascade_delay_increase), "lyrics_cascade_delay_increase_ms", 0f, 0f..100f, 99) { context.getString(R.string.settings_ms_per_line, it.toInt()) }
    PreferenceFloatSlider(context, stringResource(R.string.settings_following_delay), "lyrics_cascade_following_delay_ms", 0f, 0f..200f, 199) { "${it.toInt()} ms" }
    PreferenceFloatSlider(context, stringResource(R.string.settings_catch_up_ratio), "lyrics_cascade_catch_up_ratio", .97f, .5f..1f, 49) { "${(it * 100).toInt()}%" }
    PreferenceFloatSlider(context, stringResource(R.string.settings_chase_gradient), "lyrics_cascade_chase_gradient", .70f, 0f..1f, 99) { "${(it * 100).toInt()}%" }
    PreferenceFloatSlider(context, stringResource(R.string.settings_cascade_duration), "lyrics_cascade_duration_ms", 450f, 200f..1_200f, 99) { context.getString(R.string.settings_seconds_2f, it / 1_000f) }

    // Group 11: 最短滚动时长
    Spacer(Modifier.height(10.dp))
    PreferenceFloatSlider(context, stringResource(R.string.settings_minimum_lyric_scroll_duration), "lyrics_snap_threshold_ms", 260f, 50f..500f, 89) { "${it.toInt()} ms" }

    // Group 12: 系统歌词显示、悬浮窗歌词入口
    Spacer(Modifier.height(10.dp))
    MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
        MeloXIosListRow(
            title = stringResource(R.string.settings_route_system_playback),
            chevronTint = com.lladlam.melox.ui.theme.meloXAccent(),
            onClick = { MeloXSettingsDetailActivity.launch(context, SettingsRoute.SystemPlayback, source) },
            showTopSeparator = false,
        )
        MeloXIosListRow(
            title = stringResource(R.string.settings_route_floating),
            chevronTint = com.lladlam.melox.ui.theme.meloXAccent(),
            onClick = { MeloXSettingsDetailActivity.launch(context, SettingsRoute.FloatingLyrics, source) },
            showTopSeparator = true,
        )
    }
}

@Composable
private fun LyricsStringChoiceSetting(
    context: android.content.Context,
    title: String,
    key: String,
    default: String,
    values: List<String>,
    grouped: Boolean = false,
    label: (String) -> String,
) {
    val groupRowIndex = LocalSettingsGroupRowIndex.current
    val showSep = remember(grouped) { if (grouped) groupRowIndex.intValue++.let { it > 0 } else false }
    var selected by remember(key) { mutableStateOf(MeloXSettingsPreferences.string(context, key, default)) }
    MeloXSettingsDropdown(
        title = title,
        selected = selected,
        items = values.map { it to label(it) },
        onSelected = {
            selected = it
            MeloXSettingsPreferences.setString(context, key, it)
        },
        grouped = grouped,
        showTopSeparator = showSep,
    )
    if (!grouped) Spacer(Modifier.height(10.dp))
}

@Composable
private fun LyricsChoiceSetting(
    context: android.content.Context,
    title: String,
    key: String,
    default: Int,
    values: List<Int>,
    grouped: Boolean = false,
    label: (Int) -> String,
) = LyricsChoiceSetting(
    context = context,
    title = title,
    key = key,
    selectedProvider = { MeloXSettingsPreferences.int(context, key, default) },
    values = values,
    grouped = grouped,
    label = label,
)

/**
 * 播放器时长的**文字档位表**：`millis → 显示文案`。
 *
 * ⚠⚠ 2026-10-29：设置页**不再显示 ms 数值**，改用文字档位
 *   （Very fast / Fast / Standard / Slow / Very slow）。
 *
 * ### 为什么单独抽一个函数
 * `stringResource` 是 `@Composable`，**只能在 Composable 作用域里调用**；
 * 而 `LyricsChoiceSetting` 的 `label` 是普通函数类型 `(Int) -> String` ⇒
 * 不能在里面现取文案，必须**先在 Composable 里解析好**再传进去。
 *
 * ### 为什么文案跟着枚举走
 * 档位**数值**与档位**文案**必须同源（同一个 `MeloXPlayerTransitionDurationTier`），
 * 否则就会出现老 bug：「**不要实际变，设置显示没变**」——
 * 数值改了文案没改（或反之）⇒ 显示与实际对不上。
 */
@Composable
private fun meloXTransitionDurationLabels(): Map<Int, String> {
    val labels = LinkedHashMap<Int, String>(MeloXPlayerTransitionDurationTier.entries.size)
    for (tier in MeloXPlayerTransitionDurationTier.entries) {
        labels[tier.millis] = stringResource(tier.labelRes)
    }
    return labels
}

/**
 * `selectedProvider` 重载（2026-10-03）。
 *
 * ⚠ 为什么要它：原先本函数内部固定用 `MeloXSettingsPreferences.int(context, key, default)`
 *   读取选中项，而 `int()` 是**裸 `getInt`、不做任何迁移**。
 *   当某项setting 的默认值需要跨版本迁移时（`player_transition_duration_ms`
 *   默认经历过 `360 → 240`（v1，已废弃）与 `240 → 360`（v2，当前）两轮），
 *   运行时的迁移在别处、设置页这条路径不迁移 ⇒
 *   **「实际时长已变、设置显示没变」**（用户报障原话）。
 *   ⇒ 让调用方注入 `selectedProvider`，把「读到的值」与「显示的值」**锁成同一个来源**。
 */
@Composable
private fun LyricsChoiceSetting(
    context: android.content.Context,
    title: String,
    key: String,
    selectedProvider: () -> Int,
    values: List<Int>,
    grouped: Boolean = false,
    label: (Int) -> String,
) {
    val groupRowIndex = LocalSettingsGroupRowIndex.current
    val effectiveShowTopSeparator = remember(grouped) { if (grouped) groupRowIndex.intValue++.let { it > 0 } else false }
    // ⚠ 不用 remember 缓存：`selectedProvider` 可能每次读取都做一次迁移+写回
    //   （那正是我们要的：进设置页即完成迁移，显示立刻是新值）。
    var selected by remember(key) { mutableStateOf(selectedProvider()) }
    MeloXSettingsDropdown(
        title = title,
        selected = selected,
        items = values.map { it to label(it) },
        onSelected = {
            selected = it
            MeloXSettingsPreferences.setInt(context, key, it)
        },
        grouped = grouped,
        showTopSeparator = effectiveShowTopSeparator,
    )
    if (!grouped) Spacer(Modifier.height(10.dp))
}

@Composable
private fun LyricsFloatChoiceSetting(
    context: android.content.Context,
    title: String,
    key: String,
    default: Float,
    values: List<Float>,
    grouped: Boolean = false,
    label: (Float) -> String,
) {
    val groupRowIndex = LocalSettingsGroupRowIndex.current
    val effectiveShowTopSeparator = remember(grouped) { if (grouped) groupRowIndex.intValue++.let { it > 0 } else false }
    var selected by remember(key) { mutableStateOf(MeloXSettingsPreferences.float(context, key, default)) }
    val selectedValue = values.minByOrNull { kotlin.math.abs(selected - it) } ?: default
    MeloXSettingsDropdown(
        title = title,
        selected = selectedValue,
        items = values.map { it to label(it) },
        onSelected = {
            selected = it
            MeloXSettingsPreferences.setFloat(context, key, it)
        },
        grouped = grouped,
        showTopSeparator = effectiveShowTopSeparator,
    )
    if (!grouped) Spacer(Modifier.height(10.dp))
}

@Composable
private fun SettingsFloatSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    label: (Float) -> String = { "${(it * 100).toInt()}%" },
    onTransientValueChange: ((Float) -> Unit)? = null,
    onValueChange: (Float) -> Unit,
) {
    // Show the value the finger is currently on while dragging; the setting is
    // committed on drag end. Callers that need live application while the finger
    // is still down (overlay position/size) pass [onTransientValueChange].
    var draggingValue by remember { mutableStateOf<Float?>(null) }
    val shownValue = draggingValue ?: value
    Row(
        // Match MeloXIosListRow's 16dp gutter so the label lines up with the
        // neighbouring setting titles.
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
        Text(label(shownValue), Modifier.widthIn(max = 132.dp), fontSize = 13.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f))
    }
    MeloXLiquidSlider(
        value = value,
        onValueChange = onValueChange,
        onTransientValueChange = {
            draggingValue = it
            onTransientValueChange?.invoke(it)
        },
        onValueChangeFinished = { draggingValue = null },
        valueRange = range,
        stepSize = if (steps > 0) (range.endInclusive - range.start) / (steps + 1) else 0f,
        visibilityThreshold = 0.001f,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp),
    )
}

@Composable
private fun PreferenceFloatSlider(
    context: android.content.Context,
    title: String,
    key: String,
    default: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    live: Boolean = false,
    label: (Float) -> String,
) {
    var value by remember(key) { mutableStateOf(MeloXSettingsPreferences.float(context, key, default)) }
    SettingsFloatSlider(
        title = title,
        value = value,
        range = range,
        steps = steps,
        label = label,
        onTransientValueChange = if (live) {
            { pending ->
                // Write on every drag sample so the overlay follows the finger
                // instead of jumping only when the gesture ends.
                MeloXSettingsPreferences.setFloat(context, key, pending)
            }
        } else null,
    ) {
        value = it
        MeloXSettingsPreferences.setFloat(context, key, it)
    }
}

@Composable
private fun ContentFeatureSettings(context: android.content.Context) {
    SettingsGlassGroup {
        SettingsToggleRow(context, stringResource(R.string.settings_tabs_podcasts), "feature_podcasts", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_feature_history), "feature_history", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_tabs_downloads), "feature_downloads", true, stringResource(R.string.settings_feature_downloads_note), grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_feature_cloud), "feature_cloud_music", true, stringResource(R.string.settings_feature_cloud_note), grouped = true)
    }
}

@Composable
private fun MessagesSettings(context: android.content.Context) {
    val ops = remember(context) {
        NeteaseMusicOperationsClient(cookieProvider = { NeteaseSessionStore.readCookie(context) }, context = context.applicationContext)
    }
    val account = remember(context) {
        NeteaseSearchClient(cookieProvider = { NeteaseSessionStore.readCookie(context) })
    }
    val scope = rememberCoroutineScope()
    var contacts by remember { mutableStateOf<List<MeloXMessageContact>>(emptyList()) }
    var selected by remember { mutableStateOf<MeloXMessageContact?>(null) }
    var messages by remember { mutableStateOf<List<MeloXPrivateMessage>>(emptyList()) }
    var currentUserId by remember { mutableStateOf(0L) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(selected?.id, reload) {
        busy = true
        error = null
        runCatching {
            val profile = account.accountProfile()
            currentUserId = profile.userId
            val contact = selected
            if (contact == null) {
                val recent = ops.privateMessageConversations(profile.userId)
                val follows = ops.messageContacts(profile.userId)
                contacts = (recent + follows).filter { it.id != profile.userId }.distinctBy(MeloXMessageContact::id)
            } else {
                messages = ops.privateMessageHistory(contact.id, expectedOwner = contact.accountOwnerId ?: currentUserId)
            }
        }.onFailure { error = it.message ?: "私信读取失败" }
        busy = false
    }

    if (selected == null) {
        Text(stringResource(R.string.settings_messages_contacts), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
        Spacer(Modifier.height(8.dp))
        if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(10.dp))
            Text(stringResource(R.string.settings_messages_loading), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
        LazyColumn(Modifier.fillMaxWidth().height(440.dp)) {
            items(contacts.take(100), key = MeloXMessageContact::id) { contact ->
                Row(
                    Modifier.fillMaxWidth().clickable { selected = contact }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(contact.avatarUrl, null, Modifier.size(42.dp).clip(CircleShape))
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(contact.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        if (contact.signature.isNotBlank()) Text(contact.signature, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .45f))
                    }
                    MeloXActionIcon("›", Modifier.size(18.dp), MaterialTheme.colorScheme.onSurface.copy(alpha = .3f))
                }
            }
        }
        return
    }

    val contact = selected!!
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SettingsRoundButton("‹") { selected = null; messages = emptyList(); draft = "" }
        Spacer(Modifier.size(12.dp))
        AsyncImage(contact.avatarUrl, null, Modifier.size(38.dp).clip(CircleShape))
        Spacer(Modifier.size(10.dp))
        Text(contact.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.settings_messages_refresh), Modifier.clickable { reload++ }.padding(8.dp), color = MaterialTheme.colorScheme.primary)
    }
    Spacer(Modifier.height(14.dp))
    if (busy && messages.isEmpty()) CircularProgressIndicator(Modifier.size(24.dp))
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
    LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
        items(messages.takeLast(60), key = MeloXPrivateMessage::id) { message ->
            val outgoing = message.fromUserId == currentUserId
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                if (outgoing) Spacer(Modifier.weight(.2f))
                Text(
                    message.text,
                    modifier = Modifier.background(
                        if (outgoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = .08f),
                        RoundedCornerShape(16.dp),
                    ).padding(horizontal = 12.dp, vertical = 9.dp).weight(.8f, fill = false),
                    color = if (outgoing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                    fontSize = 14.sp,
                )
                if (!outgoing) Spacer(Modifier.weight(.2f))
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.onBackground.copy(alpha = .06f), RoundedCornerShape(22.dp)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            textStyle = androidx.compose.ui.text.TextStyle(color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            decorationBox = { inner ->
                Box {
                    if (draft.isBlank()) Text(stringResource(R.string.settings_messages_compose), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .38f))
                    inner()
                }
            },
        )
        Text(
            if (busy) "…" else stringResource(R.string.settings_messages_send),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(enabled = !busy && draft.isNotBlank()) {
                val text = draft.trim()
                busy = true
                val owner = contact.accountOwnerId ?: currentUserId
                scope.launch {
                    try {
                        ops.sendPrivateText(text, contact.id, owner)
                        draft = ""
                        messages = ops.privateMessageHistory(contact.id, expectedOwner = owner)
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { error = e.message ?: "发送失败" }
                    finally { busy = false }
                }
            }.padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun ContentSettings(context: android.content.Context) {
    var area by remember { mutableStateOf(MeloXSettingsRuntime.musicArea) }
    var crossProviderFallback by remember {
        mutableStateOf(CrossProviderPlaybackPreferences.enabled(context))
    }
    var showCrossProviderFallbackNotice by remember { mutableStateOf(false) }
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val accountManager = remember(app) { ProviderAccountManager(app) }
    val providers = remember(app) { MeloXMusicProviders.create(app) }
    val migrationCandidates = remember(app) {
        accountManager.allStates().filter { state ->
            state.loggedIn &&
                state.source != MusicSource.Bilibili && (
                state.source == MusicSource.Netease ||
                    state.source == MusicSource.Local ||
                    providers[state.source] is UserLibraryCapability
                )
        }
    }
    var unifiedFavoritesEnabled by remember { mutableStateOf(MeloXUnifiedFavorites.enabled(app)) }
    var showUnifiedFavoritesSetup by remember { mutableStateOf(false) }
    var unifiedFavoritesBusy by remember { mutableStateOf(false) }
    var unifiedFavoritesNotice by remember { mutableStateOf<String?>(null) }
    var selectedMigrationSources by remember { mutableStateOf<Set<MusicSource>>(emptySet()) }
    val unifiedFavoritesRevision = MeloXUnifiedFavorites.revision
    val unifiedFavoritesCount = remember(unifiedFavoritesEnabled, unifiedFavoritesRevision) {
        if (unifiedFavoritesEnabled) MeloXUnifiedFavorites.tracks(app).size else 0
    }
    SettingsGlassGroup {
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_content_area),
            selected = area,
            items = listOf(
                "全部" to stringResource(R.string.settings_content_area_all),
                "华语" to stringResource(R.string.settings_content_area_chinese),
                "欧美" to stringResource(R.string.settings_content_area_western),
                "日本" to stringResource(R.string.settings_content_area_japan),
                "韩国" to stringResource(R.string.settings_content_area_korea),
            ),
            onSelected = { area = it; MeloXSettingsPreferences.setString(context, "music_area", it) },
            grouped = true,
        )
        SettingsToggleRow(context, stringResource(R.string.settings_content_hq_playlists), "content_high_quality_playlist", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_content_play_count), "content_playlist_play_count", true, grouped = true)
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_content_cross_provider),
            value = crossProviderFallback,
            grouped = true,
        ) { enabled ->
            if (enabled) {
                showCrossProviderFallbackNotice = true
            } else {
                crossProviderFallback = false
                CrossProviderPlaybackPreferences.setEnabled(context, false)
            }
        }
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_unified_favorites),
            value = unifiedFavoritesEnabled,
            note = stringResource(R.string.settings_unified_favorites_note),
            grouped = true,
        ) { enabled ->
            when {
                !enabled -> {
                    unifiedFavoritesEnabled = false
                    MeloXUnifiedFavorites.setEnabled(app, false)
                }
                MeloXUnifiedFavorites.initialized(app) -> {
                    unifiedFavoritesEnabled = true
                    MeloXUnifiedFavorites.setEnabled(app, true)
                }
                else -> {
                    selectedMigrationSources = migrationCandidates.map { it.source }.filterNot { it == MusicSource.Jellyfin }.toSet()
                    unifiedFavoritesNotice = null
                    showUnifiedFavoritesSetup = true
                }
            }
        }
    }
    if (unifiedFavoritesEnabled) {
        Spacer(Modifier.height(10.dp))
        SettingsInfoCard("弥乐「我喜欢」已启用 · $unifiedFavoritesCount 首。所有音源的爱心操作都会写入这个本地歌单。")
    }
    unifiedFavoritesNotice?.let {
        Spacer(Modifier.height(10.dp))
        SettingsInfoCard(it)
    }
    if (crossProviderFallback) {
        Spacer(Modifier.height(10.dp))
        SettingsInfoCard(
            stringResource(R.string.settings_content_cross_provider_active),
        )
    }
    MeloXAlertDialog(
        visible = showCrossProviderFallbackNotice,
        onDismiss = { showCrossProviderFallbackNotice = false },
        title = stringResource(R.string.settings_content_cross_provider_title),
    ) {
        Text(
            text = stringResource(R.string.settings_content_cross_provider_body),
            modifier = Modifier.padding(top = 10.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Text(
            text = stringResource(R.string.settings_content_cross_provider_match),
            modifier = Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Text(
            text = stringResource(R.string.settings_content_cross_provider_terms),
            modifier = Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .56f),
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
        MeloXLegalLinks(modifier = Modifier.padding(top = 6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) {
                showCrossProviderFallbackNotice = false
            }
            SettingsActionButton(stringResource(R.string.settings_content_cross_provider_enable), Modifier.weight(1f)) {
                crossProviderFallback = true
                CrossProviderPlaybackPreferences.setEnabled(context, true)
                showCrossProviderFallbackNotice = false
            }
        }
    }
    MeloXAlertDialog(
        visible = showUnifiedFavoritesSetup,
        dismissEnabled = !unifiedFavoritesBusy,
        onDismiss = { if (!unifiedFavoritesBusy) showUnifiedFavoritesSetup = false },
        title = "创建弥乐「我喜欢」",
    ) {
        Text(
            text = "选择要迁移收藏的音乐源。创建后会得到一个只存在于弥乐内的「我喜欢」歌单；之后任意音源的歌曲都可以在本地收藏到这里。",
            modifier = Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState())
                .padding(top = 6.dp),
        ) {
            if (migrationCandidates.isEmpty()) {
                Text(
                    "当前没有已登录且可读取收藏的音乐源；也可以先创建空歌单，之后手动收藏。",
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
            migrationCandidates.forEach { state ->
                SettingsChoiceRow(
                    title = state.source.displayName,
                    selected = state.source in selectedMigrationSources,
                    onClick = {
                        selectedMigrationSources = if (state.source in selectedMigrationSources) {
                            selectedMigrationSources - state.source
                        } else {
                            selectedMigrationSources + state.source
                        }
                    },
                )
            }
        }
        if (unifiedFavoritesBusy) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("正在读取并整理收藏…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) {
                if (!unifiedFavoritesBusy) showUnifiedFavoritesSetup = false
            }
            SettingsActionButton(
                if (unifiedFavoritesBusy) "迁移中…" else "创建并迁移",
                Modifier.weight(1f),
            ) {
                if (unifiedFavoritesBusy) return@SettingsActionButton
                unifiedFavoritesBusy = true
                scope.launch {
                    runCatching {
                        MeloXUnifiedFavorites.initialize(app, selectedMigrationSources)
                    }.onSuccess { report ->
                        unifiedFavoritesEnabled = true
                        showUnifiedFavoritesSetup = false
                        unifiedFavoritesNotice = buildString {
                            append("已创建「我喜欢」，共 ${report.total} 首")
                            if (report.failures.isNotEmpty()) {
                                append("。未迁移：")
                                append(report.failures.joinToString("；") { failure ->
                                    "${failure.source.displayName}：${failure.message}"
                                })
                            }
                        }
                    }.onFailure { failure ->
                        showUnifiedFavoritesSetup = false
                        unifiedFavoritesNotice = failure.message ?: "创建「我喜欢」失败"
                    }
                    unifiedFavoritesBusy = false
                }
            }
        }
    }
}

@Composable
private fun ListenTogetherSettings(context: android.content.Context) {
    val app = context.applicationContext
    val state by MeloXListenTogetherCoordinator.state(app).collectAsState()
    val room = state.room
    val scope = rememberCoroutineScope()
    val ops = remember(app) {
        NeteaseMusicOperationsClient(cookieProvider = { NeteaseSessionStore.readCookie(app) }, context = app.applicationContext)
    }
    var invitation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    SettingsInfoCard(stringResource(R.string.settings_listen_info))
    Spacer(Modifier.height(12.dp))
    if (room == null) {
        SettingsActionButton(stringResource(R.string.settings_listen_start)) {
            if (!busy) {
                busy = true
                message = null
                scope.launch {
                    runCatching { ops.createListenTogetherRoom() }
                        .onSuccess { MeloXListenTogetherCoordinator.adoptRoom(app, it) }
                        .onFailure { message = it.message ?: "创建房间失败" }
                    busy = false
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        MeloXGlassTextField(
            value = invitation,
            onValueChange = { invitation = it },
            placeholder = stringResource(R.string.settings_listen_paste),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        SettingsActionButton(stringResource(R.string.settings_listen_join)) {
            val parsed = parseNeteaseListenTogetherInvitation(invitation)
            if (parsed == null) {
                message = "邀请链接缺少房间或邀请人信息"
            } else if (!busy) {
                busy = true
                message = null
                scope.launch {
                    runCatching { ops.joinListenTogetherRoom(parsed.roomId, parsed.inviterId) }
                        .onSuccess { MeloXListenTogetherCoordinator.adoptRoom(app, it) }
                        .onFailure { message = it.message ?: "加入房间失败" }
                    busy = false
                }
            }
        }
    } else {
        SettingsGlassGroup {
            MeloXIosListRow(stringResource(R.string.settings_listen_room), detail = room.id, showTopSeparator = false)
            MeloXIosListRow(stringResource(R.string.settings_listen_members), detail = "${room.users.size.coerceAtLeast(1)} 人")
            room.users.forEach { user -> MeloXIosListRow(user.name) }
            MeloXIosListRow(
                stringResource(R.string.settings_listen_connection),
                detail = when (state.phase) {
                    MeloXListenTogetherCoordinator.Phase.Connected -> stringResource(R.string.settings_listen_synced)
                    MeloXListenTogetherCoordinator.Phase.Reconnecting -> stringResource(R.string.settings_listen_reconnecting)
                    MeloXListenTogetherCoordinator.Phase.Idle -> stringResource(R.string.settings_listen_resuming)
                },
            )
            MeloXIosListRow(
                title = stringResource(R.string.settings_listen_solo),
                leading = { MeloXSymbolIcon(MeloXSymbol.Person, Modifier.size(24.dp), MeloXSystemColors.Red) },
                trailing = {
                    MeloXGlassToggle(
                        checked = state.solo,
                        onCheckedChange = { MeloXListenTogetherCoordinator.setSolo(app, it) },
                    )
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        SettingsActionButton(stringResource(R.string.settings_listen_share)) {
            val inviter = room.users.firstOrNull()?.id ?: room.creatorId
            val url = "https://music.163.com/listen-together/share/?roomId=${room.id}&inviterId=$inviter"
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url),
                    "分享一起听邀请",
                ),
            )
        }
        Spacer(Modifier.height(10.dp))
        SettingsDangerButton(stringResource(R.string.settings_listen_end)) {
            if (!busy) {
                busy = true
                scope.launch {
                    runCatching { ops.endListenTogetherRoom(room.id) }
                        .onSuccess { MeloXListenTogetherCoordinator.clearRoom(app) }
                        .onFailure { message = it.message ?: "退出房间失败" }
                    busy = false
                }
            }
        }
    }
    if (busy) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        }
    }
    (message ?: state.lastError)?.let {
        Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun StorageSettings(context: android.content.Context) {
    var usage by remember { mutableStateOf(MeloXStorageUsage()) }
    var loading by remember { mutableStateOf(true) }
    var maintenanceMessage by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val downloads = remember(context) { MeloXDownloadStore.get(context) }
    suspend fun refresh() {
        loading = true
        usage = withContext(Dispatchers.IO) {
            val stats = StatFs(context.filesDir.path)
            MeloXStorageUsage(
                downloads = downloads.totalByteCount,
                networkCache = listOf("melox_http", "image_cache", "coil3_disk_cache")
                    .sumOf { context.cacheDir.resolve(it).treeByteCount() },
                playbackCache = context.cacheDir.resolve("melox_media").treeByteCount(),
                temporary = context.cacheDir.resolve("automix_analysis").treeByteCount(),
                localData = listOf(
                    context.filesDir.resolve("automix_analysis_index.json"),
                    context.filesDir.resolve("automix_analysis"),
                    context.filesDir.resolve("netease_library_cache"),
                ).sumOf { it.treeByteCount() },
                deviceTotal = stats.totalBytes,
                deviceAvailable = stats.availableBytes,
            )
        }
        loading = false
    }
    LaunchedEffect(downloads.totalByteCount) { refresh() }

    var autoCache by remember { mutableStateOf(MeloXSettingsPreferences.boolean(context, "downloads_auto_cache", false)) }
    var selectedDownloadFolder by remember { mutableStateOf(MeloXSettingsPreferences.string(context, DownloadFolderStorage.preferenceKey)) }
    val downloadFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            MeloXSettingsPreferences.setString(context, DownloadFolderStorage.preferenceKey, uri.toString())
            selectedDownloadFolder = uri.toString()
        }.onFailure { maintenanceMessage = it.message ?: context.getString(R.string.settings_download_folder_failed) }
    }

    val deviceUsed = (usage.deviceTotal - usage.deviceAvailable).coerceAtLeast(0L)
    val deviceFraction = if (usage.deviceTotal > 0L) deviceUsed.toFloat() / usage.deviceTotal else 0f
    Box(Modifier.fillMaxWidth().meloXContentSurface(MeloXShapes.largeCard).padding(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            MeloXSymbolIcon(MeloXSymbol.Storage, Modifier.size(30.dp), MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.settings_storage_managed), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
            Text(if (loading) stringResource(R.string.settings_storage_calculating) else formatBytes(usage.managed), fontSize = 34.sp, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(
                progress = { deviceFraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            )
            Text(
                stringResource(R.string.settings_storage_device, formatBytes(deviceUsed), formatBytes(usage.deviceAvailable)),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .50f),
            )
            Text(
                stringResource(R.string.settings_storage_reclaimable, formatBytes(usage.reclaimable)),
                fontSize = 12.sp,
            )
        }
    }
    Spacer(Modifier.height(18.dp))
    Text(stringResource(R.string.settings_storage_items), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
    Spacer(Modifier.height(8.dp))
    SettingsGlassGroup {
        StorageUsageRow(MeloXSymbol.Download, stringResource(R.string.settings_storage_downloads), usage.downloads, false)
        StorageUsageRow(MeloXSymbol.Apps, stringResource(R.string.settings_storage_network), usage.networkCache, true)
        StorageUsageRow(MeloXSymbol.AutoMix, stringResource(R.string.settings_storage_playback), usage.playbackCache, true)
        StorageUsageRow(MeloXSymbol.RadioWaves, stringResource(R.string.settings_storage_temporary), usage.temporary, true)
        StorageUsageRow(MeloXSymbol.Storage, stringResource(R.string.settings_storage_local), usage.localData, true)
    }
    Spacer(Modifier.height(14.dp))
    var playbackCacheLimit by remember {
        mutableStateOf(MeloXMediaCache.limitBytes(context))
    }
    Text(stringResource(R.string.settings_storage_playback_limit), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
    Spacer(Modifier.height(8.dp))
    SettingsGlassGroup {
        listOf(256L, 512L, 1024L, 2048L).forEach { megabytes ->
            val bytes = megabytes * 1024L * 1024L
            val label = if (megabytes >= 1024L) "${megabytes / 1024L} GB" else "$megabytes MB"
            SettingsChoiceRow(label, playbackCacheLimit == bytes) {
                playbackCacheLimit = bytes
                MeloXSettingsPreferences.setLong(context, "playback_cache_limit_bytes", bytes)
                maintenanceMessage = "播放缓存上限已设为 $label，下次启动生效"
            }
        }
    }
    Text(
        stringResource(R.string.settings_storage_playback_limit_note),
        modifier = Modifier.padding(top = 6.dp),
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .50f),
    )
    Spacer(Modifier.height(18.dp))
    Text(stringResource(R.string.settings_storage_cleanup), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
    Spacer(Modifier.height(8.dp))
    SettingsGlassGroup {
        StorageActionRow(MeloXSymbol.Trash, stringResource(R.string.settings_storage_clear_all), false) { confirmation = "all_cache" }
        StorageActionRow(MeloXSymbol.Apps, stringResource(R.string.settings_storage_clear_network), true) { confirmation = "network_cache" }
        StorageActionRow(MeloXSymbol.AutoMix, stringResource(R.string.settings_storage_clear_playback), true) { confirmation = "playback_cache" }
    }
    Spacer(Modifier.height(18.dp))

    SettingsGlassGroup {
        StorageActionRow(MeloXSymbol.Storage, stringResource(R.string.settings_download_folder), true) {
            try {
                downloadFolderLauncher.launch(selectedDownloadFolder.takeIf(String::isNotBlank)?.let(Uri::parse))
            } catch (_: android.content.ActivityNotFoundException) {
                maintenanceMessage = context.getString(R.string.settings_file_picker_unavailable)
            }
        }
        Text(
            selectedDownloadFolder.takeIf(String::isNotBlank)?.let { uri ->
                runCatching { android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(uri)).substringAfter(':') }.getOrNull()?.takeIf(String::isNotBlank)
            } ?: stringResource(R.string.settings_download_folder_default),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f), fontSize = 12.sp,
        )
        if (selectedDownloadFolder.isNotBlank()) {
            StorageActionRow(MeloXSymbol.Xmark, stringResource(R.string.settings_download_folder_reset), true) {
                selectedDownloadFolder = ""
                MeloXSettingsPreferences.setString(context, DownloadFolderStorage.preferenceKey, "")
            }
        }
        SettingsToggleRow(context, stringResource(R.string.settings_storage_download_lyrics), "download_lyrics", true, stringResource(R.string.settings_storage_download_lyrics_note), grouped = true)
        SettingsExternalToggleRow(stringResource(R.string.settings_storage_auto_cache), autoCache, stringResource(R.string.settings_storage_auto_cache_note), grouped = true) {
            autoCache = it
            MeloXSettingsPreferences.setBoolean(context, "downloads_auto_cache", it)
        }
    }
    if (autoCache) {
        LyricsChoiceSetting(context, stringResource(R.string.settings_storage_threshold), "downloads_auto_cache_threshold", 3, listOf(2, 3, 5, 8, 10)) { "$it 次" }
        var cacheQuality by remember { mutableStateOf(MeloXSettingsPreferences.string(context, "downloads_auto_cache_quality", MusicQuality.Standard.name)) }
        Text(stringResource(R.string.settings_storage_auto_quality), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
        Spacer(Modifier.height(8.dp))
        SettingsGlassGroup {
            MusicQuality.entries.forEach { value ->
                SettingsChoiceRow(value.displayLabel(), cacheQuality == value.name) {
                    cacheQuality = value.name
                    MeloXSettingsPreferences.setString(context, "downloads_auto_cache_quality", value.name)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SettingsActionButton(stringResource(R.string.settings_storage_reset_stats)) { downloads.resetAutomaticCacheHistory() }
    }
    Spacer(Modifier.height(10.dp))

    if (downloads.activeDownloads.isNotEmpty() || downloads.pausedDownloads.isNotEmpty()) {
        Text(stringResource(R.string.settings_storage_downloading), modifier = Modifier.padding(top=10.dp,bottom=8.dp), fontWeight=FontWeight.SemiBold)
        SettingsGlassGroup {
            downloads.activeDownloads.values.forEach { active ->
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(active.song.name, maxLines=1, overflow=TextOverflow.Ellipsis)
                        DownloadQualityLabel(active.quality, active.fractionCompleted?.let { (it * 100).toInt() })
                    }
                    Text(stringResource(R.string.action_pause), color=MaterialTheme.colorScheme.primary, modifier=Modifier.clickable { downloads.pause(active.song.id) }.padding(8.dp))
                    Text(stringResource(R.string.action_cancel), color=MaterialTheme.colorScheme.error, modifier=Modifier.clickable { downloads.cancel(active.song.id) }.padding(8.dp))
                }
            }
            downloads.pausedDownloads.values.forEach { paused ->
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(paused.song.name, maxLines=1, overflow=TextOverflow.Ellipsis)
                        DownloadQualityLabel(paused.quality, paused.fractionCompleted?.let { (it * 100).toInt() })
                    }
                    Text(stringResource(R.string.action_resume), color=MaterialTheme.colorScheme.primary, modifier=Modifier.clickable { downloads.resume(paused.song.id) }.padding(8.dp))
                    Text(stringResource(R.string.action_cancel), color=MaterialTheme.colorScheme.error, modifier=Modifier.clickable { downloads.cancel(paused.song.id) }.padding(8.dp))
                }
            }
        }
    }

    if (downloads.downloads.isNotEmpty() || downloads.activeDownloads.isNotEmpty() || downloads.pausedDownloads.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        SettingsDangerButton(stringResource(R.string.settings_storage_delete_all)) { confirmation = "downloads" }
    }
    downloads.errorMessage?.let { Text(it, color=MaterialTheme.colorScheme.error, fontSize=12.sp, modifier=Modifier.padding(top=10.dp)) }
    maintenanceMessage?.let { Text(it, color=MaterialTheme.colorScheme.primary, fontSize=12.sp, modifier=Modifier.padding(top=10.dp)) }
    Spacer(Modifier.height(14.dp))
    SettingsActionButton(stringResource(R.string.settings_storage_repair)) {
        if (downloads.activeDownloads.isNotEmpty()) {
            maintenanceMessage = context.getString(R.string.storage_repair_wait)
            return@SettingsActionButton
        }
        downloads.repairStorage { result ->
            maintenanceMessage = result.fold(
                onSuccess = {
                    context.getString(R.string.settings_storage_repair_done, it.missingRecordsRemoved,
                        it.orphanFilesRemoved, formatBytes(it.recoveredBytes))
                },
                onFailure = { context.getString(R.string.settings_storage_repair_failed) },
            )
            scope.launch { refresh() }
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingsActionButton(stringResource(R.string.settings_storage_clear_temp)) {
        confirmation = "temporary"
    }
    confirmation?.let { action ->
        val (title, message) = when (action) {
            "downloads" -> stringResource(R.string.settings_storage_delete_all) to stringResource(R.string.storage_remove_downloads_body)
            "all_cache" -> stringResource(R.string.settings_storage_confirm_all_title) to stringResource(R.string.settings_storage_confirm_all_body)
            "network_cache" -> stringResource(R.string.settings_storage_confirm_network_title) to stringResource(R.string.settings_storage_confirm_network_body)
            "playback_cache" -> stringResource(R.string.settings_storage_confirm_playback_title) to stringResource(R.string.settings_storage_confirm_playback_body)
            else -> stringResource(R.string.settings_storage_confirm_temp_title) to stringResource(R.string.settings_storage_confirm_temp_body)
        }
        MeloXAlertDialog(visible = true, onDismiss = { confirmation = null }, title = title) { close ->
            Text(message, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f))
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { close { confirmation = null } }
                if (action == "downloads") {
                    SettingsDangerButton(stringResource(R.string.provider_delete), Modifier.weight(1f)) {
                        close {
                            confirmation = null
                            downloads.removeAll()
                            maintenanceMessage = null
                        }
                    }
                } else SettingsActionButton(stringResource(R.string.settings_storage_clear), Modifier.weight(1f)) {
                    close {
                        confirmation = null
                        scope.launch {
                            maintenanceMessage = try {
                                withContext(Dispatchers.IO) {
                                    if (action == "all_cache" || action == "network_cache") {
                                        MeloXHttpClient.clearCache()
                                        val images = coil3.SingletonImageLoader.get(context.applicationContext)
                                        images.diskCache?.clear()
                                        images.memoryCache?.clear()
                                    }
                                    if (action == "all_cache" || action == "playback_cache") MeloXMediaCache.clear(context)
                                    if (action == "temporary" || action == "all_cache") {
                                        val temp = context.cacheDir.resolve("automix_analysis")
                                        check(!temp.exists() || temp.deleteRecursively())
                                    }
                                }
                                context.getString(R.string.settings_storage_cleared)
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                context.getString(R.string.storage_cleanup_failed)
                            }
                            refresh()
                        }
                    }
                }
            }
        }
    }
}

private data class MeloXStorageUsage(
    val downloads: Long = 0L,
    val networkCache: Long = 0L,
    val playbackCache: Long = 0L,
    val temporary: Long = 0L,
    val localData: Long = 0L,
    val deviceTotal: Long = 0L,
    val deviceAvailable: Long = 0L,
) {
    val managed: Long get() = downloads + networkCache + playbackCache + temporary + localData
    val reclaimable: Long get() = networkCache + playbackCache + temporary
}

@Composable
private fun NetworkUsageSettings(context: android.content.Context) {
    var today by remember { mutableStateOf<Map<MeloXNetworkCategory, Long>>(emptyMap()) }
    var total by remember { mutableStateOf<Map<MeloXNetworkCategory, Long>>(emptyMap()) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val labels = listOf(
        MeloXNetworkCategory.Playback to (stringResource(R.string.settings_ui_play) to MeloXSymbol.MusicNote),
        MeloXNetworkCategory.Prefetch to (stringResource(R.string.settings_ui_prefetch) to MeloXSymbol.ArrowDown),
        MeloXNetworkCategory.Download to (stringResource(R.string.settings_ui_download) to MeloXSymbol.Download),
        MeloXNetworkCategory.Lyrics to (stringResource(R.string.settings_ui_lyrics) to MeloXSymbol.Quote),
        MeloXNetworkCategory.Artwork to (stringResource(R.string.settings_ui_art) to MeloXSymbol.Sparkles),
        MeloXNetworkCategory.Other to (stringResource(R.string.settings_ui_other) to MeloXSymbol.Devices),
    )

    fun refresh() {
        scope.launch {
            val (todayStats, totalStats) = withContext(Dispatchers.IO) {
                MeloXNetworkUsage.flush()
                MeloXNetworkUsage.today(context) to MeloXNetworkUsage.total(context)
            }
            today = todayStats
            total = totalStats
        }
    }
    LaunchedEffect(Unit) { refresh() }

    val todayTotal = today.values.sum()
    val allTimeTotal = total.values.sum()
    Box(Modifier.fillMaxWidth().meloXContentSurface(MeloXShapes.largeCard).padding(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            MeloXSymbolIcon(MeloXSymbol.RadioWaves, Modifier.size(30.dp), MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.settings_ui_today), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
            Text(formatBytes(todayTotal), fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_ui_all, formatBytes(allTimeTotal)),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .50f),
            )
            Text(
                stringResource(R.string.settings_ui_note),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .50f),
            )
        }
    }
    Spacer(Modifier.height(18.dp))
    Text(stringResource(R.string.settings_ui_details), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
    Spacer(Modifier.height(8.dp))
    SettingsGlassGroup {
        labels.forEachIndexed { index, (category, meta) ->
            StorageUsageRow(
                meta.second,
                meta.first,
                today[category] ?: 0L,
                index > 0,
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    Text(stringResource(R.string.settings_ui_total), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
    Spacer(Modifier.height(8.dp))
    SettingsGlassGroup {
        labels.forEachIndexed { index, (category, meta) ->
            StorageUsageRow(
                meta.second,
                meta.first,
                total[category] ?: 0L,
                index > 0,
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    SettingsActionButton(stringResource(R.string.settings_ui_refresh)) { refresh() }
    SettingsActionButton(stringResource(R.string.settings_ui_reset)) {
        MeloXNetworkUsage.reset(context)
        message = context.getString(R.string.settings_ui_cleared)
        refresh()
    }
    message?.let { text ->
        Text(
            text,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f),
        )
    }
}

@Composable
private fun StorageUsageRow(symbol: MeloXSymbol, title: String, bytes: Long, showSeparator: Boolean) {
    MeloXIosListRow(
        title = title,
        detail = formatBytes(bytes),
        leading = { MeloXSymbolIcon(symbol, Modifier.size(22.dp), MeloXSystemColors.Red) },
        showTopSeparator = showSeparator,
    )
}

@Composable
private fun StorageActionRow(symbol: MeloXSymbol, title: String, showSeparator: Boolean, onClick: () -> Unit) {
    MeloXIosListRow(
        title = title,
        leading = { MeloXSymbolIcon(symbol, Modifier.size(22.dp), MeloXSystemColors.Red) },
        onClick = onClick,
        showTopSeparator = showSeparator,
    )
}

private fun java.io.File.treeByteCount(): Long = when {
    isFile -> length()
    isDirectory -> listFiles()?.sumOf { it.treeByteCount() } ?: 0L
    else -> 0L
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
private fun SettingsOrderButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MeloXActionIcon(
            text,
            Modifier.size(18.dp),
            MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else .25f),
        )
    }
}

@Composable
private fun TabLayoutSettings(context: android.content.Context) {
    SettingsGlassGroup {
        SettingsToggleRow(context, stringResource(R.string.settings_tabs_home), "tab_home", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_tabs_explore), "tab_explore", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_tabs_library), "tab_library", true, grouped = true)
    }
    listOf(
        Triple(stringResource(R.string.settings_tabs_podcasts), "podcasts", MeloXSettingsRuntime.podcastsEnabled),
        Triple(stringResource(R.string.settings_tabs_downloads), "downloads", MeloXSettingsRuntime.downloadsEnabled),
        Triple(stringResource(R.string.settings_tabs_cloud), "cloud", MeloXSettingsRuntime.cloudMusicEnabled),
    ).forEach { (title, key, enabled) ->
        Spacer(Modifier.height(10.dp))
        SettingsGlassGroup {
            Text(title, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
            SettingsToggleRow(context, stringResource(R.string.settings_tabs_home_shortcut), "placement_${key}_home", key == "podcasts", if (enabled) null else stringResource(R.string.settings_tabs_enable_first, title), grouped = true)
            SettingsToggleRow(context, stringResource(R.string.settings_tabs_library_page), "placement_${key}_library", true, grouped = true)
            SettingsToggleRow(context, stringResource(R.string.settings_tabs_own_tab), "placement_${key}_tab", false, grouped = true)
        }
    }
    Spacer(Modifier.height(10.dp))
    var order by remember { mutableStateOf(MeloXSettingsRuntime.tabOrder) }
    SettingsGlassGroup {
        Text(stringResource(R.string.settings_tabs_order), modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
        order.forEachIndexed { index, page ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(when (page) { "Home" -> stringResource(R.string.settings_tabs_home); "Explore" -> stringResource(R.string.settings_tabs_explore); "Library" -> stringResource(R.string.settings_tabs_library); "Podcasts" -> stringResource(R.string.settings_tabs_podcasts); "Downloads" -> stringResource(R.string.settings_tabs_downloads); "Cloud" -> stringResource(R.string.settings_tabs_cloud); else -> stringResource(R.string.settings_tabs_settings) }, Modifier.weight(1f))
                SettingsOrderButton("↑", index > 0) {
                    order = order.toMutableList().apply { add(index - 1, removeAt(index)) }
                    MeloXSettingsPreferences.setString(context, "tab_order", order.joinToString(","))
                }
                SettingsOrderButton("↓", index < order.lastIndex) {
                    order = order.toMutableList().apply { add(index + 1, removeAt(index)) }
                    MeloXSettingsPreferences.setString(context, "tab_order", order.joinToString(","))
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    var homeOrder by remember { mutableStateOf(MeloXSettingsRuntime.homeSectionOrder) }
    SettingsGlassGroup {
        Text(stringResource(R.string.settings_tabs_home_sections), modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .48f))
        SettingsToggleRow(context, stringResource(R.string.settings_tabs_shortcuts), "home_quick_actions", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_tabs_playlists), "home_playlists", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_tabs_new_songs), "home_new_songs", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_tabs_remember_library), "library_remember_page", true, grouped = true)
        homeOrder.forEachIndexed { index, section ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(when (section) { "QuickActions" -> stringResource(R.string.settings_tabs_shortcuts); "Playlists" -> stringResource(R.string.settings_tabs_playlists); else -> stringResource(R.string.settings_tabs_new_songs) }, Modifier.weight(1f))
                SettingsOrderButton("↑", index > 0) {
                    homeOrder = homeOrder.toMutableList().apply { add(index - 1, removeAt(index)) }
                    MeloXSettingsPreferences.setString(context, "home_section_order", homeOrder.joinToString(","))
                }
                SettingsOrderButton("↓", index < homeOrder.lastIndex) {
                    homeOrder = homeOrder.toMutableList().apply { add(index + 1, removeAt(index)) }
                    MeloXSettingsPreferences.setString(context, "home_section_order", homeOrder.joinToString(","))
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    var libraryPage by remember { mutableStateOf(MeloXSettingsRuntime.defaultLibraryPage) }
    SettingsGlassGroup {
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_tabs_default_library),
            selected = libraryPage,
            items = listOf("Songs" to stringResource(R.string.settings_tabs_songs), "Playlists" to stringResource(R.string.settings_tabs_playlist_page), "Podcasts" to stringResource(R.string.settings_tabs_podcasts), "Cloud" to stringResource(R.string.settings_tabs_cloud), "History" to stringResource(R.string.settings_feature_history), "Downloads" to stringResource(R.string.settings_tabs_downloads))
                .filter { (value, _) ->
                    (value != "Podcasts" || MeloXSettingsRuntime.podcastsEnabled) &&
                        (value != "Podcasts" || MeloXSettingsRuntime.podcastsLibraryPlacement) &&
                        (value != "Cloud" || MeloXSettingsRuntime.cloudMusicEnabled) &&
                        (value != "Cloud" || MeloXSettingsRuntime.cloudLibraryPlacement) &&
                        (value != "History" || MeloXSettingsRuntime.listeningHistoryEnabled) &&
                        (value != "Downloads" || MeloXSettingsRuntime.downloadsEnabled) &&
                        (value != "Downloads" || MeloXSettingsRuntime.downloadsLibraryPlacement)
                },
            onSelected = { libraryPage = it; MeloXSettingsPreferences.setString(context, "library_default_page", it) },
            grouped = true,
        )
        Text(stringResource(R.string.settings_tabs_search_note), modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f))
    }
}

@Composable
private fun GeneralSettings(context: android.content.Context) {
    var theme by remember { mutableStateOf(MeloXSettingsRuntime.themeMode) }
    var swipeFullAction by remember { mutableStateOf(MeloXSettingsRuntime.swipeFullAction) }
    var fontScope by remember { mutableStateOf(MeloXSettingsRuntime.systemFontScope) }
    var lyricLanguage by remember { mutableStateOf(MeloXSettingsRuntime.lyricLanguage) }
    // 下载状态放在 MeloXPingFangFont 里：31 MB 的传输不会因为切走设置页而被取消。
    val pingFangInstalled = remember(MeloXPingFangFont.revision) { MeloXPingFangFont.fontFile(context) != null }
    val pingFangDownloading = MeloXPingFangFont.running
    val pingFangProgressBytes = MeloXPingFangFont.progressBytes
    val pingFangError = MeloXPingFangFont.failure
    val pingFangSource = MeloXPingFangFont.lastSource

    fun startPingFangDownload() = MeloXPingFangFont.startDownload(context)
    SettingsGlassGroup {
        if (Build.VERSION.SDK_INT >= 33) {
            val localeManager = context.getSystemService(android.app.LocaleManager::class.java)
            val selectedLanguage = localeManager.applicationLocales.toLanguageTags()
            MeloXSettingsDropdown(
                title = stringResource(R.string.settings_general_language),
                selected = selectedLanguage,
                items = listOf(
                    "" to stringResource(R.string.settings_general_language_system),
                    "zh-Hans" to "简体中文",
                    "zh-Hant" to "繁體中文",
                    "en" to "English",
                    "ja" to "日本語",
                    "tr" to "Türkçe",
                ),
                onSelected = { localeManager.applicationLocales = android.os.LocaleList.forLanguageTags(it) },
                grouped = true,
            )
        } else {
            MeloXIosListRow(
                title = stringResource(R.string.settings_general_language),
                subtitle = stringResource(R.string.settings_general_language_legacy),
                onClick = { context.startActivity(Intent(AndroidSettings.ACTION_LOCALE_SETTINGS)) },
                showTopSeparator = false,
            )
        }
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_lyrics_language),
            selected = lyricLanguage,
            items = listOf(
                "system" to stringResource(R.string.settings_lyrics_language_system),
                "zh-Hans" to stringResource(R.string.settings_lyrics_language_zh_hans),
                "zh-Hant" to stringResource(R.string.settings_lyrics_language_zh_hant),
                "en" to stringResource(R.string.settings_lyrics_language_en),
                "ja" to stringResource(R.string.settings_lyrics_language_ja),
                "ko" to stringResource(R.string.settings_lyrics_language_ko),
                "tr" to stringResource(R.string.settings_lyrics_language_tr),
            ),
            onSelected = {
                lyricLanguage = it
                MeloXSettingsPreferences.setString(context, "lyric_language", it)
            },
            grouped = true,
        )
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_general_theme),
            selected = theme,
            items = listOf(
                MeloXThemeMode.System to stringResource(R.string.settings_general_theme_system),
                MeloXThemeMode.Light to stringResource(R.string.settings_general_theme_light),
                MeloXThemeMode.Dark to stringResource(R.string.settings_general_theme_dark),
            ),
            onSelected = { theme = it; MeloXSettingsPreferences.setString(context, "theme_mode", it.name) },
            grouped = true,
        )
        MeloXAccentSettings(context)
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_split_screen),
            "general_split_screen",
            true,
            stringResource(R.string.settings_split_screen_hint),
            grouped = true,
        )
        if (MeloXSettingsRuntime.splitScreenEnabled) {
            val positions = listOf(
                MeloXSplitChromePosition.BottomLeft to stringResource(R.string.settings_position_bottom_left),
                MeloXSplitChromePosition.BottomRight to stringResource(R.string.settings_position_bottom_right),
                MeloXSplitChromePosition.Left to stringResource(R.string.settings_position_left),
                MeloXSplitChromePosition.Right to stringResource(R.string.settings_position_right),
                MeloXSplitChromePosition.TopLeft to stringResource(R.string.settings_position_top_left),
                MeloXSplitChromePosition.TopRight to stringResource(R.string.settings_position_top_right),
            )
            MeloXSettingsDropdown(
                title = stringResource(R.string.settings_split_navigation_position),
                selected = MeloXSettingsRuntime.splitNavigationPosition,
                items = positions,
                onSelected = { MeloXSettingsPreferences.setString(context, "general_split_navigation_position", it.name) },
                grouped = true,
            )
            MeloXSettingsDropdown(
                title = stringResource(R.string.settings_split_mini_player_position),
                selected = MeloXSettingsRuntime.splitMiniPlayerPosition,
                items = positions,
                onSelected = { MeloXSettingsPreferences.setString(context, "general_split_mini_player_position", it.name) },
                grouped = true,
            )
        }
        var defaultTab by remember { mutableStateOf(MeloXSettingsRuntime.defaultTab) }
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_general_launch),
            selected = defaultTab,
            items = listOf(
                "Home" to stringResource(R.string.settings_tabs_home),
                "Explore" to stringResource(R.string.settings_tabs_explore),
                "Library" to stringResource(R.string.settings_tabs_library),
                "Settings" to stringResource(R.string.settings_tabs_settings),
            ),
            onSelected = {
                defaultTab = it
                MeloXSettingsPreferences.setString(context, "general_default_tab", it)
                MeloXSettingsPreferences.setString(context, "general_last_tab", it)
            },
            grouped = true,
        )
        SettingsToggleRow(context, stringResource(R.string.settings_general_remember_tab), "general_remember_tab", true, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_artwork_tap_lyrics), "general_artwork_tap_lyrics", false, grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_artwork_swipe_tracks), "general_artwork_swipe_tracks", false, grouped = true)
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_general_swipe),
            selected = swipeFullAction,
            items = listOf(
                MeloXSwipeFullAction.PlayNext to stringResource(R.string.settings_general_play_next),
                MeloXSwipeFullAction.AddToQueue to stringResource(R.string.settings_general_add_queue),
            ),
            onSelected = {
                swipeFullAction = it
                MeloXSettingsPreferences.setString(context, "general_swipe_full_action", it.name)
            },
            grouped = true,
        )
        SettingsToggleRow(context, stringResource(R.string.settings_general_clipboard), "general_clipboard_links", true, stringResource(R.string.settings_general_clipboard_note), grouped = true)
        SettingsToggleRow(context, stringResource(R.string.settings_general_haptics), "general_haptic_feedback", true, grouped = true)
        MeloXSettingsDropdown(
            title = stringResource(R.string.settings_general_system_font),
            selected = fontScope,
            items = listOf(
                MeloXFontPolicy.SCOPE_PINGFANG_SC to stringResource(R.string.settings_general_system_font_off),
                MeloXFontPolicy.SCOPE_SYSTEM_EXCEPT_LYRICS to stringResource(R.string.settings_general_system_font_non_lyrics),
                MeloXFontPolicy.SCOPE_SYSTEM to stringResource(R.string.settings_general_system_font_all),
            ),
            onSelected = {
                fontScope = it
                MeloXSettingsPreferences.setString(context, "system_font_scope", it)
                if (MeloXFontPolicy.requiresPingFangSC(it) && !pingFangInstalled) startPingFangDownload()
            },
            grouped = true,
        )
        if (MeloXFontPolicy.requiresPingFangSC(fontScope)) {
            SettingsToggleRow(
                context, stringResource(R.string.settings_pingfang_lyrics_compact), "lyrics_pingfang_compact", true,
                stringResource(R.string.settings_pingfang_lyrics_compact_note), grouped = true,
            )
            Text(
                stringResource(R.string.settings_general_system_font_note),
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f),
            )
            if (pingFangInstalled) {
                Text(
                    stringResource(R.string.settings_general_system_font_installed),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f),
                )
                SettingsActionButton(stringResource(R.string.settings_general_system_font_remove)) {
                    MeloXPingFangFont.delete(context)
                }
            } else {
                SettingsActionButton(
                    if (pingFangDownloading) {
                        stringResource(R.string.settings_general_system_font_downloading)
                    } else {
                        stringResource(R.string.settings_general_system_font_download)
                    },
                ) { startPingFangDownload() }
            }
            if (pingFangDownloading) {
                val percent = ((pingFangProgressBytes * 100L) / MeloXPingFangFont.DownloadBytes).coerceIn(0L, 100L)
                Text(
                    if (pingFangSource != null) "$percent% · $pingFangSource" else "$percent%",
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f),
                )
            }
            pingFangError?.let { error ->
                Text(
                    error,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        SettingsToggleRow(
            context,
            stringResource(R.string.settings_general_tabbar),
            "general_disable_auto_tabbar_shrink",
            false,
            stringResource(R.string.settings_general_tabbar_note),
            grouped = true,
        )
    }
}

@Composable
fun MeloXRecognitionPanel(context: android.content.Context) {
    val client = remember(context) { SongRecognitionClient(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var duration by remember {
        mutableStateOf(MeloXSettingsPreferences.string(context, "recognition_duration", "6").toIntOrNull() ?: 6)
    }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(context.getString(R.string.settings_recognition_ready)) }
    var error by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<SongRecognitionResult>>(emptyList()) }
    var recognitionJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(client) {
        onDispose {
            recognitionJob?.cancel()
            client.close()
        }
    }

    fun startCapture() {
        recognitionJob?.cancel()
        recognitionJob = scope.launch {
            working = true
            error = null
            if (duration != 0) results = emptyList()
            try {
                if (duration == 0) {
                    status = context.getString(R.string.settings_recognition_continuous)
                    while (isActive) {
                        val found = client.recognize(9)
                        if (found.isNotEmpty()) {
                            results = (found + results).distinctBy { it.song.id }.take(100)
                        }
                    }
                } else {
                    status = context.getString(R.string.settings_recognition_listening, duration)
                    val found = client.recognize(duration)
                    results = found
                    status = context.getString(if (found.isEmpty()) R.string.settings_recognition_none else R.string.settings_recognition_done)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                status = context.getString(if (results.isEmpty()) R.string.settings_recognition_stopped else R.string.settings_recognition_stopped_kept)
            } catch (failure: Throwable) {
                error = failure.message ?: context.getString(R.string.settings_recognition_failed)
                status = context.getString(R.string.settings_recognition_incomplete)
            } finally {
                working = false
            }
        }
    }

    var pendingProjection by remember { mutableStateOf(false) }
    fun startSystemCapture(resultCode: Int, data: android.content.Intent) {
        recognitionJob?.cancel()
        recognitionJob = scope.launch {
            working = true
            error = null
            results = emptyList()
            status = "正在捕获系统播放音频…"
            try {
                val found = client.recognizePlayback(resultCode, data, duration)
                results = found
                status = if (found.isEmpty()) "没有识别到歌曲，请重试" else "识别完成"
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                status = "已停止"
            } catch (failure: Throwable) {
                error = failure.message ?: "系统音频识别失败"
                status = "无法完成识别"
            } finally {
                working = false
            }
        }
    }
    val projectionManager = remember(context) {
        context.getSystemService(MediaProjectionManager::class.java)
    }
    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            startSystemCapture(result.resultCode, data)
        } else {
            error = "没有获得屏幕录制授权"
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            error = context.getString(R.string.settings_recognition_mic_denied)
            pendingProjection = false
        } else if (pendingProjection) {
            pendingProjection = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && projectionManager != null) {
                projectionLauncher.launch(projectionManager.createScreenCaptureIntent())
            } else {
                error = "系统音频识别需要 Android 10 或更高版本"
            }
        } else {
            startCapture()
        }
    }

    Spacer(Modifier.height(14.dp))
    SettingsGlassGroup {
        listOf(3 to stringResource(R.string.settings_recognition_seconds_fast), 6 to stringResource(R.string.settings_recognition_seconds_recommended), 9 to stringResource(R.string.settings_recognition_seconds_noisy)).forEach { (value, title) ->
            SettingsChoiceRow(title, duration == value) {
                if (!working) {
                    duration = value
                    MeloXSettingsPreferences.setString(context, "recognition_duration", value.toString())
                }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    SettingsActionButton(if (working) stringResource(R.string.settings_recognition_stop) else stringResource(R.string.settings_recognition_start)) {
        if (working) {
            recognitionJob?.cancel()
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startCapture()
        } else {
            pendingProjection = false
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    Spacer(Modifier.height(8.dp))
    SettingsActionButton(stringResource(R.string.settings_recognition_system_audio)) {
        if (working) {
            recognitionJob?.cancel()
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || projectionManager == null) {
            error = "系统音频识别需要 Android 10 或更高版本"
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            projectionLauncher.launch(projectionManager.createScreenCaptureIntent())
        } else {
            pendingProjection = true
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    Text(
        stringResource(R.string.settings_recognition_system_audio_note),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f),
        fontSize = 12.sp,
    )
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (working) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(10.dp))
        }
        Text(status, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f), fontSize = 13.sp)
    }
    error?.let { message ->
        Text(message, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
    }
    if (results.isNotEmpty()) {
        Text(stringResource(R.string.settings_recognition_results), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        SettingsGlassGroup {
            Column {
                results.forEach { result ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            PlaybackCommands.playQueue(
                                context = context,
                                songs = results.map { it.song },
                                selectedSongId = result.song.id,
                                startPositionMs = result.startTimeMs,
                            )
                        }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(thumbnailArtwork(result.song.artworkUrl), null, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(9.dp)))
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(result.song.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text(result.song.artists, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f))
                        }
                        if (result.startTimeMs > 0L) Text("${result.startTimeMs / 1000}s", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .42f))
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteConfigSettings() {
    val context = LocalContext.current.applicationContext
    val status by MeloXRemoteConfigRuntime.status.collectAsState()
    val scope = rememberCoroutineScope()
    val githubRouting = remember { MeloXGitHubRouting(context) }
    val consentEnabled = MeloXRemoteConfigConsent.enabled(context)
    val source = if (!consentEnabled) {
        stringResource(R.string.settings_remote_declined)
    } else when (status.source) {
        MeloXRemoteConfigSource.BuiltIn -> stringResource(R.string.settings_remote_builtin)
        MeloXRemoteConfigSource.VerifiedRemote -> stringResource(R.string.settings_remote_verified)
        MeloXRemoteConfigSource.VersionInapplicable -> stringResource(R.string.settings_remote_inapplicable)
    }
    SettingsGlassGroup {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(source, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_remote_summary),
                modifier = Modifier.padding(top = 7.dp),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f),
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    SettingsGlassGroup {
        RemoteConfigStatusLine(stringResource(R.string.settings_remote_version), status.config.configVersion.toString())
        val coverState by com.lladlam.melox.core.remoteconfig.SeasonalCovers.status.collectAsState()
        RemoteConfigStatusLine("节日开屏", if (consentEnabled) coverState else "云控未授权")
        RemoteConfigStatusLine(
            stringResource(R.string.settings_remote_access),
            githubRouting.effectiveRoute()?.takeIf { githubRouting.selectedSource() == MeloXGitHubSource.Auto }
                ?.let { "${it.source.label}（${it.latencyMs}ms）" }
                ?: if (githubRouting.selectedSource() == MeloXGitHubSource.Auto) stringResource(R.string.settings_about_source_auto) else githubRouting.selectedSource().label,
        )
        RemoteConfigStatusLine(stringResource(R.string.settings_remote_key), status.keyId ?: stringResource(R.string.settings_remote_builtin_key))
        RemoteConfigStatusLine(stringResource(R.string.settings_remote_last_check), formatRemoteConfigTime(status.lastCheckedAtEpochMs))
        RemoteConfigStatusLine(stringResource(R.string.settings_remote_last_update), formatRemoteConfigTime(status.lastUpdatedAtEpochMs))
        RemoteConfigStatusLine(
            stringResource(R.string.settings_remote_breakers),
            status.config.disabledCapabilities.takeIf(Set<String>::isNotEmpty)?.joinToString("、") ?: stringResource(R.string.settings_remote_none),
        )
        RemoteConfigStatusLine(stringResource(R.string.settings_remote_fallback_order), status.config.fallback.order.joinToString(" → "))
        RemoteConfigStatusLine(stringResource(R.string.settings_remote_timeout), "${status.config.fallback.timeoutMs} ms")
        RemoteConfigStatusLine(stringResource(R.string.settings_ui_hot), hotUpdateSummary())
    }
    status.error?.let { error ->
        Spacer(Modifier.height(12.dp))
        SettingsInfoCard(stringResource(R.string.settings_remote_check_failed, error))
    }
    Spacer(Modifier.height(12.dp))
    SettingsActionButton(
        when {
            !consentEnabled -> stringResource(R.string.settings_remote_enable_first)
            status.refreshing -> stringResource(R.string.settings_about_checking)
            else -> stringResource(R.string.settings_remote_check)
        },
    ) {
        if (consentEnabled && !status.refreshing) {
            scope.launch { MeloXRemoteConfigRuntime.refresh(force = true) }
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingsDangerButton(stringResource(R.string.settings_remote_clear)) {
        scope.launch { MeloXRemoteConfigRuntime.clearCache(context) }
    }
}

/**
 * Compact view of what the signed hot-update channel currently contributes, so
 * a maintainer can confirm a payload landed without digging through logs.
 */
@Composable
private fun hotUpdateSummary(): String {
    val text by com.lladlam.melox.core.remoteconfig.MeloXHotStrings.overrides.collectAsState()
    val colors by com.lladlam.melox.core.remoteconfig.MeloXHotStyles.colors.collectAsState()
    val scripts by com.lladlam.melox.core.remoteconfig.MeloXHotScripts.scripts.collectAsState()
    val rules by com.lladlam.melox.core.remoteconfig.MeloXHotRules.rules.collectAsState()
    val neteaseStrategy = com.lladlam.melox.core.remoteconfig.MeloXHotStrategies.value("netease_playback")
    val strings = text.values.sumOf { it.size }
    val suffixes = rules.searchTitleStripSuffixes.size
    val summary = stringResource(
        R.string.settings_ui_summary, strings, colors.size, scripts.size, suffixes, neteaseStrategy,
    )
    return if (strings + colors.size + scripts.size + suffixes == 0 && neteaseStrategy == "v1") {
        summary + " · " + stringResource(R.string.settings_ui_defaults)
    } else summary
}

@Composable
private fun RemoteConfigStatusLine(title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f))
        Text(value, modifier = Modifier.weight(1.4f), textAlign = TextAlign.End, fontSize = 13.sp)
    }
}

@Composable
private fun formatRemoteConfigTime(value: Long): String = if (value <= 0L) {
    stringResource(R.string.settings_remote_not_yet)
} else {
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(value))
}

@Composable
private fun AboutSettings(context: android.content.Context) {
    val githubRouting = remember { MeloXGitHubRouting(context) }
    val updateClient = remember { MeloXUpdateClient(context, routing = githubRouting) }
    val remoteConfigStatus by MeloXRemoteConfigRuntime.status.collectAsState()
    val forceSecurityUpdates = remoteConfigStatus.source == MeloXRemoteConfigSource.VerifiedRemote &&
        MeloXRemoteConfigConsent.enabled(context) &&
        remoteConfigStatus.config.securityUpdate.enabled
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var exportingLogs by remember { mutableStateOf(false) }
    var showLogExportInfo by remember { mutableStateOf(false) }
    // ★ 2026-11-30：网易云设备标识一旦被风控拉黑就会一直是它，留一个手动重置入口。
    var showResetDeviceId by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<MeloXRelease?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastVersionTapAt by remember { mutableStateOf(0L) }
    var showCatEgg by remember { mutableStateOf(false) }
    var showReleaseNotes by remember { mutableStateOf(false) }
    var showLogViewer by remember { mutableStateOf(false) }
    var logViewerLoading by remember { mutableStateOf(false) }
    var logViewerText by remember { mutableStateOf<String?>(null) }
    var downloadSource by remember { mutableStateOf(githubRouting.selectedSource()) }
    val exportLogsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri == null) {
            exportingLogs = false
        } else {
            scope.launch {
                runCatching {
                    MeloXLogExporter.exportRecentLogs(context, uri)
                }.onSuccess { result ->
                    updateStatus = "已导出 MeloX 当前进程日志（${result.lineCount} 行）"
                }.onFailure { error ->
                    updateStatus = error.message ?: "日志导出失败"
                }
                exportingLogs = false
            }
        }
    }
    Box(
        modifier = Modifier.pointerInput(Unit) {
            var distance = 0f
            detectVerticalDragGestures(
                onDragStart = { distance = 0f },
                onVerticalDrag = { _, dragAmount ->
                    distance += dragAmount
                    if (distance > 180f) {
                        showCatEgg = true
                        distance = 0f
                    }
                },
            )
        },
    ) {
        SettingsGlassGroup {
            Column(Modifier.padding(18.dp)) {
            Text("MeloX Android", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_about_version, MeloXVersion.display),
                modifier = Modifier
                    .padding(top = 7.dp)
                    .clickable {
                        val now = System.currentTimeMillis()
                        versionTapCount = if (now - lastVersionTapAt < 2_000L) versionTapCount + 1 else 1
                        lastVersionTapAt = now
                        if (versionTapCount >= 7) {
                            showCatEgg = true
                            versionTapCount = 0
                        }
                    },
                color = MaterialTheme.colorScheme.onSurface.copy(alpha=.62f),
            )
            Text(hotText("about.maintainer", stringResource(R.string.settings_about_maintainer)), modifier = Modifier.padding(top=14.dp), fontWeight=FontWeight.SemiBold)
            Text(hotText("about.upstream", stringResource(R.string.settings_about_upstream)), modifier = Modifier.padding(top=5.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha=.58f))
            Text(
                "Sonify",
                modifier = Modifier.padding(top = 14.dp),
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(R.string.settings_about_sonify),
                modifier = Modifier.padding(top = 5.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f),
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingsGlassGroup {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.settings_about_sponsors_title),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            listOf(
                stringResource(R.string.settings_about_sponsor_26d40) to stringResource(R.string.settings_about_sponsor_amount_50),
                stringResource(R.string.settings_about_sponsor_aec4c) to stringResource(R.string.settings_about_sponsor_amount_6),
                stringResource(R.string.settings_about_sponsor_bai) to stringResource(R.string.settings_about_sponsor_amount_5),
                stringResource(R.string.settings_about_sponsor_zhongmo) to stringResource(R.string.settings_about_sponsor_amount_8_88),
                stringResource(R.string.settings_about_sponsor_361ef) to stringResource(R.string.settings_about_sponsor_amount_20),
                stringResource(R.string.settings_about_sponsor_f8b67) to stringResource(R.string.settings_about_sponsor_amount_12_24),
                stringResource(R.string.settings_about_sponsor_qingfeng) to stringResource(R.string.settings_about_sponsor_amount_18),
            ).forEach { (name, amount) ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f))
                    Text(amount, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f), fontSize = 13.sp)
                }
            }
            Text(
                stringResource(R.string.settings_about_sponsors_note),
                modifier = Modifier.padding(top = 12.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .46f),
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
    }
    if (showCatEgg) {
        MeloXGlassDialog(visible = true, onDismiss = { showCatEgg = false }) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                MeloXPinkCat()
                Text(hotText("about.cat_title", stringResource(R.string.settings_about_cat_title)), style = MaterialTheme.typography.titleLarge)
                Text(hotText("about.cat_body", stringResource(R.string.settings_about_cat_body)), modifier = Modifier.padding(top = 7.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f))
                MeloXGlassButton(
                    onClick = { showCatEgg = false },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    style = MeloXGlassButtonStyle.BorderedProminent,
                ) { Text(stringResource(R.string.settings_about_cat_accept)) }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    SettingsToggleRow(context, stringResource(R.string.settings_about_auto_update), "update_auto_check", true, stringResource(R.string.settings_about_auto_update_note))
    Spacer(Modifier.height(10.dp))
    MeloXSettingsDropdown(
        title = stringResource(R.string.settings_about_github_source),
        selected = downloadSource,
        items = listOf(
            MeloXGitHubSource.Auto to stringResource(R.string.settings_about_source_auto),
            MeloXGitHubSource.GitHubDoh to stringResource(R.string.settings_about_source_doh),
            MeloXGitHubSource.GhFast to stringResource(R.string.settings_about_source_ghfast),
            MeloXGitHubSource.GhProxy to stringResource(R.string.settings_about_source_ghproxy),
            MeloXGitHubSource.GhProxyOrg to stringResource(R.string.settings_about_source_ghproxy_org),
        ),
        onSelected = {
            downloadSource = it
            githubRouting.selectSource(it)
        },
    )
    Text(
        githubRouting.effectiveRoute()?.takeIf { downloadSource == MeloXGitHubSource.Auto }?.let {
            "自动测速当前选择 ${it.source.label}（${it.latencyMs}ms）；更新检查、APK 下载与已授权的签名配置共用此源。"
        } ?: stringResource(R.string.settings_about_source_auto_note),
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f),
    )
    SettingsActionButton(if (checking) stringResource(R.string.settings_about_checking) else stringResource(R.string.settings_about_check_update)) {
        if (!checking) scope.launch {
            checking = true
            runCatching { updateClient.latestStableRelease(forceSourceBenchmark = true) }
                .onSuccess {
                    if (updateClient.isNewerThanInstalled(it.version) &&
                        forceSecurityUpdates && it.securityCritical
                    ) {
                        release = null
                        MeloXForcedUpdate.require(it)
                        updateStatus = "发现安全更新 ${it.version}，必须安装完整 APK"
                    } else {
                        release = it
                        updateStatus = if (updateClient.isNewerThanInstalled(it.version)) {
                            "发现新版本 ${it.version}：${it.name}"
                        } else {
                            "当前已是最新版本（${MeloXVersion.display}）"
                        }
                    }
                }
                .onFailure { updateStatus = it.message ?: "更新检查失败" }
            checking = false
        }
    }
    val currentCommit = BuildConfig.GIT_SHA.take(7)
    if (currentCommit.isNotBlank()) {
        Spacer(Modifier.height(10.dp))
        Spacer(Modifier.height(10.dp))
        Text(
            text = "当前构建 commit $currentCommit（开发版）",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .42f),
        )
    }
    var devCommit by remember { mutableStateOf<MeloXDevCommit?>(null) }
    SettingsActionButton(stringResource(R.string.settings_about_check_dev)) {
        if (!checking) scope.launch {
            checking = true
            runCatching { updateClient.latestDevCommit() }
                .onSuccess { latest ->
                    devCommit = latest
                    updateStatus = if (latest.sha == BuildConfig.GIT_SHA) {
                        "已经是最新提交 ${latest.sha.take(7)}"
                    } else {
                        "main 有新提交 ${latest.sha.take(7)}：${latest.message}"
                    }
                }
                .onFailure { updateStatus = it.message ?: "检查最新提交失败" }
            checking = false
        }
    }
    devCommit?.takeIf { it.sha != BuildConfig.GIT_SHA }?.let { latest ->
        Spacer(Modifier.height(10.dp))
        SettingsActionButton(stringResource(R.string.settings_about_download_dev)) {
            scope.launch {
                val target = runCatching { updateClient.devBuildUrl() }.getOrNull()
                    ?: "https://github.com/MeloX-Third/MeloX-Android/actions/workflows/build.yml"
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                    .onFailure { updateStatus = it.message ?: "无法打开下载页" }
            }
        }
        Text(
            text = "新提交 ${latest.sha.take(7)}（${latest.author}）：${latest.message}",
            modifier = Modifier.padding(top = 8.dp),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f),
        )
    }
    updateStatus?.let { message ->
        Spacer(Modifier.height(10.dp))
        Text(message, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f))
    }
    release?.takeIf { updateClient.isNewerThanInstalled(it.version) }?.let { available ->
        Spacer(Modifier.height(10.dp))
        var deltaPatch by remember(available.version, forceSecurityUpdates) {
            mutableStateOf<com.lladlam.melox.core.remoteconfig.MeloXRemoteUpdatePatch?>(null)
        }
        LaunchedEffect(available.version, forceSecurityUpdates) {
            if (forceSecurityUpdates && available.securityCritical) {
                deltaPatch = null
                return@LaunchedEffect
            }
            deltaPatch = withContext(Dispatchers.IO) {
                val patch = com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigRuntime.status.value
                    .config.updatePatches.firstOrNull { it.toVersion == available.version }
                    ?: return@withContext null
                val installed = com.lladlam.melox.core.update.MeloXApkDelta.installedApkSha256(context)
                    ?: return@withContext null
                patch.takeIf { it.fromApkSha256.equals(installed, ignoreCase = true) }
            }
        }
        deltaPatch?.let { patch ->
            SettingsActionButton(
                "增量更新 ${available.version}（约 %.0f MB）".format(patch.patchBytes / 1024.0 / 1024.0),
            ) {
                scope.launch {
                    updateStatus = "正在下载增量补丁…"
                    val patchFile = updateClient.downloadPatch(context, patch)
                    if (patchFile == null) {
                        updateStatus = "增量补丁下载失败，可用整包下载"
                        return@launch
                    }
                    updateStatus = "正在重建安装包…"
                    val apk = withContext(Dispatchers.IO) {
                        com.lladlam.melox.core.update.MeloXApkDelta.reconstruct(
                            context = context,
                            patch = patchFile,
                            expectedApkSha256 = patch.apkSha256,
                            versionName = available.version,
                        )
                    }
                    if (apk == null) {
                        updateStatus = "增量重建校验失败，请用整包下载"
                        return@launch
                    }
                    updateStatus = if (com.lladlam.melox.core.update.MeloXApkDelta.launchInstaller(context, apk)) {
                        "已打开系统安装器"
                    } else {
                        "无法打开安装器，请用整包下载"
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        SettingsActionButton(if (available.apkUrl != null) "下载 ${available.version} APK" else "打开 ${available.version} 发布页") {
            scope.launch {
                val target = runCatching { updateClient.downloadUrl(available) }.getOrNull() ?: available.pageUrl
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                    .onFailure { updateStatus = it.message ?: "无法打开下载链接" }
            }
        }
        if (available.notes.isNotBlank()) {
            Text(available.notes.take(700), modifier = Modifier.padding(top = 10.dp), fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f))
        }
    }
    Spacer(Modifier.height(14.dp))
    Spacer(Modifier.height(10.dp))
    SettingsActionButton(stringResource(R.string.settings_about_restore_player)) {
        MeloXSettingsPreferences.resetRecommendedPlayerSettings(context)
        updateStatus = "已恢复推荐播放器、歌词与 AutoMix 配置"
    }
    Spacer(Modifier.height(14.dp))
    SettingsGlassGroup {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.settings_about_licenses_title), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "MeloX 主体：GNU GPLv3\n" +
                    "qier222/YesPlayMusic：网易云接口与播放器实现参考（MIT）\n" +
                    "jayfunc/BetterLyrics：逐字歌词渲染、光效与动效参考\n" +
                    "WXRIW/Lyricify-Lyrics-Helper：QQ 匿名搜索与歌词协议、纯音乐占位识别、网易云 YRC、Lyricify Lines / Syllable 格式参考（Apache-2.0）\n" +
                    "https://github.com/WXRIW/Lyricify-Lyrics-Helper\n" +
                    "megadonkatsu/YTRear：实验性独立背屏应用 MeloX Rear 的源码来源，上游未声明许可证\n" +
                    "https://github.com/megadonkatsu/YTRear\n" +
                    "neteasecloudmusicapienhanced/api-enhanced：听歌识曲与音频指纹运行时\n" +
                    "DanteAlighieri13210914/pv-tool：文字 PV 原始实现（Non-Commercial License）\n" +
                     "mjhydri/BeatNet：自动混音节拍/重拍/速度分析（CC BY 4.0）\n" +
                     "NEORUAA/MeiloX：基于 Mei 的仿 Apple Music 网易云音乐客户端，提供 UI 参考\n" +
                     "lladlam/Square：Spotify 与 YouTube Music 双后端架构参考\n" +
                     "YouTube Music：基于 Square 架构，使用 vendored Metrolist InnerTube（GPL-3.0）与 NewPipeExtractor\n" +
                     "Spotify：参考 Square Spotify backend，使用 librespot-java（Apache-2.0）\n" +
                     "MakcRe/KuGouMusicApi：酷狗概念版协议、签名与每日 VIP 领取／升级接口参考（MIT）\n" +
                     "guowenye/qishui-api：汽水音乐接口、扫码登录、目录、歌词与播放字段参考（MIT）\n" +
                     "MoeKoeMusic/MoeKoeMusic：概念版桌面账号与签到流程参考（GPL-2.0）\n" +
                     "MoeKoeMusic/MoeKoeMusic-mobile：移动端签到流程与结果处理参考（GPL-2.0）；MoeKoe 项目仅作行为参考，未复制代码或界面资源\n" +
                     "lladlam/MeloX-AutoSync：本地逐字歌词对齐与发音映射参考\n" +
                     "Microsoft ONNX Runtime：本地歌词对齐推理（MIT）\n" +
                     "AndroidX / Jetpack Compose / Media3：界面、生命周期与播放基础（Apache-2.0）\n" +
                     "Jellyfin androidx-media：预编译 Media3 FFmpeg 音频解码器，受影响 Android 8.1 设备的 FLAC 软件解码回退（GPL-3.0）\n" +
                     "Coil / OkHttp / kotlinx.coroutines：封面加载、网络与协程（Apache-2.0）\n" +
                     "HarlonWang/quickjs-wrapper：LX Music 兼容音源脚本隔离运行时（各组件保留原许可证）\n" +
                     "ZXing：二维码生成（Apache-2.0）\n" +
                     "Shizuku：可选的免 Root HyperOS 兼容接入（Apache-2.0）\n" +
                     "vivo OriginOS：自动尝试原子岛通知适配，不提供单独开关\n" +
                     "thlucas1/SpotifyWebApiPython：Spotify Web API 客户端，提供 Spotify API 参考\n" +
                    "bromothymolb/bilibili-api-zoku：Bilibili API 调用整合项目，提供 Bilibili API 参考\n" +
                    "Kyant0 AndroidLiquidGlass / Backdrop：Android 液态玻璃渲染基础",
                modifier = Modifier.padding(top = 10.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
                fontSize = 13.sp,
                lineHeight = 20.sp,
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    SettingsActionButton(stringResource(R.string.settings_about_release_notes)) {
        showReleaseNotes = true
    }
    Spacer(Modifier.height(10.dp))
    SettingsActionButton(stringResource(R.string.settings_about_github)) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/MeloX-Third/MeloX-Android"))) }
    }
    Spacer(Modifier.height(10.dp))
    SettingsActionButton(stringResource(R.string.settings_about_ios)) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/youshen2/MeloX"))) }
    }
    Spacer(Modifier.height(10.dp))
    SettingsActionButton(stringResource(R.string.settings_about_upstream_licenses)) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/youshen2/MeloX/blob/main/MeloX/Features/Legal/ProjectLicensesView.swift"))) }
    }
    Spacer(Modifier.height(10.dp))
    SettingsActionButton(stringResource(R.string.settings_about_qq_group)) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://qm.qq.com/q/wbhFQxj7mo"))) }
    }
    Spacer(Modifier.height(10.dp))
    SettingsActionButton(stringResource(R.string.settings_about_sponsor)) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ifdian.net/a/lladlam"))) }
    }
    Spacer(Modifier.height(10.dp))
SettingsActionButton(stringResource(R.string.settings_about_view_logs)) {
        if (!logViewerLoading && !showLogViewer) {
            showLogViewer = true
            logViewerLoading = true
            logViewerText = null
            scope.launch {
                logViewerText = withContext(Dispatchers.IO) {
                    runCatching { MeloXLogExporter.previewRecentLogs(context) }
                        .getOrElse { error -> context.getString(R.string.settings_about_export_failed) + "：${error.message}" }
                }
                logViewerLoading = false
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingsActionButton(if (exportingLogs) stringResource(R.string.settings_about_exporting) else stringResource(R.string.settings_about_export)) {
        if (!exportingLogs) showLogExportInfo = true
    }
    Spacer(Modifier.height(10.dp))
    SettingsActionButton("重置网易云设备标识") {
        showResetDeviceId = true
    }

    if (showResetDeviceId) {
        MeloXGlassDialog(
            visible = true,
            onDismiss = { showResetDeviceId = false },
        ) {
            Text("重置网易云设备标识", style = MaterialTheme.typography.titleMedium)
            Text(
                "下次请求会以一台全新的设备身份出现。用于设备标识被网易云风控标记后换一个身份。\n\n" +
                    "代价：这台设备在服务端的历史记录会断开，可能需要重新登录网易云。",
                modifier = Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .64f),
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .045f))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val current = com.lladlam.melox.core.network.NeteaseDeviceIdentity.peekDeviceId()
                Text("当前 deviceId：${current ?: "尚未生成"}", fontSize = 12.sp)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { showResetDeviceId = false }
                SettingsActionButton("确认重置", Modifier.weight(1f)) {
                    com.lladlam.melox.core.network.NeteaseDeviceIdentity.reset()
                    showResetDeviceId = false
                    updateStatus = "已重置网易云设备标识，下次请求生效"
                }
            }
        }
    }

    MeloXAlertDialog(
        visible = showLogExportInfo,
        onDismiss = { showLogExportInfo = false },
        title = stringResource(R.string.settings_about_export),
    ) {
        val deviceInfo: MeloXLogDeviceInfo = MeloXLogExporter.collectDeviceInfo(context)
        Text(
            stringResource(R.string.settings_about_export_body),
            modifier = Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .64f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .045f))
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Android 版本：${deviceInfo.androidVersion}", fontSize = 13.sp)
            Text("手机型号：${deviceInfo.phoneModel}", fontSize = 13.sp)
            Text("系统版本：${deviceInfo.systemVersion}", fontSize = 13.sp)
            Text(
                "已登录音乐源：${deviceInfo.loggedMusicSources.takeIf { it.isNotEmpty() }?.joinToString("、") ?: "无"}",
                fontSize = 13.sp,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { showLogExportInfo = false }
            SettingsActionButton(stringResource(R.string.settings_about_choose_location), Modifier.weight(1f)) {
                showLogExportInfo = false
                exportingLogs = true
                exportLogsLauncher.launch("MeloX-logs-${System.currentTimeMillis()}.txt")
            }
        }
    }
    MeloXAlertDialog(visible = showReleaseNotes, onDismiss = { showReleaseNotes = false }, title = stringResource(R.string.settings_release_notes_title)) {
        val notes = remember { MeloXReleaseNotesCatalog.current() }
        Text(
            stringResource(R.string.settings_release_notes_version, notes.version),
            modifier = Modifier.padding(top = 6.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f),
            fontSize = 13.sp,
        )
        Column(
            Modifier
                .padding(top = 12.dp)
                .height(320.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            notes.entries.forEach { entry ->
                Text(
                    "• $entry",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
        }
        SettingsActionButton(stringResource(R.string.action_done), Modifier.fillMaxWidth().padding(top = 12.dp)) {
            showReleaseNotes = false
        }
    }
    MeloXAlertDialog(visible = showLogViewer, onDismiss = { showLogViewer = false }, title = stringResource(R.string.settings_about_logs_title)) {
        if (logViewerLoading) {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.settings_about_exporting), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
            }
        } else {
            Column(
                Modifier
                    .padding(top = 12.dp)
                    .height(360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    logViewerText.orEmpty(),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                )
            }
        }
        SettingsActionButton(stringResource(R.string.action_done), Modifier.fillMaxWidth().padding(top = 12.dp)) {
            showLogViewer = false
        }
    }
}

@Composable
private fun RearDisplaySettings(context: android.content.Context) {
    var error by remember { mutableStateOf<String?>(null) }
    SettingsGlassGroup {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.settings_rear_experiment), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.settings_rear_note),
                modifier = Modifier.padding(top = 10.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
                fontSize = 13.sp,
                lineHeight = 20.sp,
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    fun open(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure { error = context.getString(R.string.settings_rear_error) }
    }
    SettingsActionButton(stringResource(R.string.settings_rear_download)) {
        open("https://github.com/lladlam/YTRear/releases/download/melox-rear-v0.1.0/MeloX-Rear-0.1.0-debug.apk")
    }
    Spacer(Modifier.height(10.dp))
    SettingsActionButton(stringResource(R.string.settings_rear_release)) {
        open("https://github.com/lladlam/YTRear/releases")
    }
    error?.let { Text(it, modifier = Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun DeveloperSettings() {
    val context = LocalContext.current
    var diagnosticsVisible by remember {
        mutableStateOf(BuildConfig.DEBUG && MeloXSettingsPreferences.boolean(context, "developer_automix_diagnostics", false))
    }
    var diagnostics by remember { mutableStateOf(MeloXAutoMixDiagnostics.snapshot()) }
    if (BuildConfig.DEBUG) {
        SettingsToggleRow(
            context = context,
            title = stringResource(R.string.settings_dev_overlay),
            key = "developer_performance_overlay",
            default = false,
            note = stringResource(R.string.settings_dev_overlay_note),
        )
        SettingsExternalToggleRow(
            title = stringResource(R.string.settings_dev_automix),
            value = diagnosticsVisible,
            note = stringResource(R.string.settings_dev_automix_note),
        ) {
            diagnosticsVisible = it
            MeloXSettingsPreferences.setBoolean(context, "developer_automix_diagnostics", it)
        }
        if (diagnosticsVisible) {
            Spacer(Modifier.height(8.dp))
            SettingsActionButton(stringResource(R.string.settings_dev_refresh)) { diagnostics = MeloXAutoMixDiagnostics.snapshot() }
            Spacer(Modifier.height(10.dp))
        }
    }
    Spacer(Modifier.height(10.dp))
}

private val LocalSettingsGroupedRows = staticCompositionLocalOf { false }
internal val LocalSettingsGroupRowIndex = staticCompositionLocalOf { mutableIntStateOf(0) }

@Composable
private fun DownloadQualityLabel(quality: MusicQuality, percent: Int?) {
    val label = quality.displayLabel()
    Text(
        text = if (percent == null) label else "$percent% · $label",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun SettingsRowNote(note: String?) {
    if (note.isNullOrBlank()) return
    Text(
        note,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingsToggleRow(
    context: android.content.Context,
    title: String,
    key: String,
    default: Boolean,
    note: String? = null,
    grouped: Boolean = false,
    showTopSeparator: Boolean = false,
) {
    var value by remember(key) { mutableStateOf(MeloXSettingsPreferences.boolean(context, key, default)) }
    val groupRowIndex = LocalSettingsGroupRowIndex.current
    val effectiveShowTopSeparator = remember(grouped, showTopSeparator) {
        when {
            showTopSeparator -> true
            grouped -> groupRowIndex.intValue++.let { it > 0 }
            else -> false
        }
    }
    @Composable fun row() {
        MeloXIosListRow(
            title = title,
            trailing = {
                MeloXGlassToggle(checked = value, onCheckedChange = {
                    value = it
                    MeloXSettingsPreferences.setBoolean(context, key, it)
                })
            },
            showTopSeparator = effectiveShowTopSeparator,
        )
    }
    if (grouped || LocalSettingsGroupedRows.current) row() else {
        SettingsGlassGroup { row() }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SettingsExternalToggleRow(
    title: String,
    value: Boolean,
    note: String? = null,
    grouped: Boolean = false,
    onValueChange: (Boolean) -> Unit,
) {
    val groupRowIndex = LocalSettingsGroupRowIndex.current
    val effectiveShowTopSeparator = remember(grouped) { if (grouped) groupRowIndex.intValue++.let { it > 0 } else false }
    val row = @Composable {
        MeloXIosListRow(
            title = title,
            trailing = { MeloXGlassToggle(checked = value, onCheckedChange = onValueChange) },
            showTopSeparator = effectiveShowTopSeparator,
        )
    }
    if (grouped) {
        row()
    } else {
        SettingsGlassGroup { row() }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SettingsChoiceRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), fontSize = 16.sp)
        if (selected) Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SettingsGlassGroup(content: @Composable ColumnScope.() -> Unit) {
    val rowIndex = remember { mutableIntStateOf(0) }
    rowIndex.intValue = 0
    CompositionLocalProvider(LocalSettingsGroupRowIndex provides rowIndex) {
        MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface, content = content)
    }
}

@Composable
private fun SettingsInfoCard(value: String) {
    SettingsGlassGroup {
        Text(
            value,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f),
        )
    }
}

@Composable
private fun SettingsActionButton(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (com.lladlam.melox.ui.glass.LocalDialogGlass.current != null) {
        MeloXGlassButton(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
        return
    }
    Box(
        modifier.fillMaxWidth().heightIn(min = 50.dp).meloXLiquidButton(
            shape = RoundedCornerShape(25.dp),
            surfaceColor = MaterialTheme.colorScheme.onBackground.copy(alpha = .06f),
        ).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(title, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
}

@Composable
private fun SettingsRoundButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).meloXLiquidButton(shape = CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { MeloXActionIcon(text, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurface) }
}

@Composable
private fun SettingsResetCard() {
    val context = LocalContext.current
    var showConfirmation by remember { mutableStateOf(false) }
    SettingsDangerButton(stringResource(R.string.settings_reset_player)) { showConfirmation = true }
    MeloXAlertDialog(visible = showConfirmation, onDismiss = { showConfirmation = false }, title = stringResource(R.string.settings_reset_player_confirm_title)) {
        Text(stringResource(R.string.settings_reset_player_confirm_body), Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsActionButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { showConfirmation = false }
            SettingsActionButton(stringResource(R.string.settings_reset_player_confirm_action), Modifier.weight(1f)) {
                // Only player/lyrics/AutoMix preferences are reset. Accounts,
                // downloads, legal consent and saved app-wide settings stay.
                MeloXSettingsPreferences.resetRecommendedPlayerSettings(context)
                MeloXPlaybackModePreferences.reset(context)
                PlaybackCommands.changeQuality(context, MusicQuality.Standard)
                showConfirmation = false
            }
        }
    }
}

@Composable
private fun SettingsDangerButton(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val background = MaterialTheme.colorScheme.surface
    val dark = background.luminance() < .18f
    Box(
        modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(27.dp))
            .background(background).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, color = if (dark) Color(0xFFFF8079) else Color(0xFFB42318),
            fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
