package com.lladlam.melox.ui.settings

import com.lladlam.melox.ui.theme.MeloXFontPolicy
import com.lladlam.melox.ui.theme.MeloXPingFangFont
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.annotation.StringRes
import androidx.compose.ui.text.font.FontWeight
import com.lladlam.melox.R
import com.lladlam.melox.playback.MeloXPlaybackModePreferences
import io.github.neoruaa.glasmio.core.DefaultGlassDiffusion

enum class MeloXThemeMode { System, Light, Dark }
/** Presentation style for the main Home, Library and Artist pages. */
enum class MeloXPageAppearance { MeloX, Sonify }
enum class MeloXSwipeFullAction { PlayNext, AddToQueue }
enum class MeloXLyricAnnotationDisplayMode { FocusedLine, AllLines }
enum class MeloXLyricsStyle { AppleMusic, SonifyAppleMusic, Eva, TextPV }
enum class MeloXLyricsRenderingQuality { Low, Balanced, High }
enum class MeloXPlayerBackgroundMode { FlowingLight, AppleLyrics, BlurredArtwork, CustomImage }

/** Only the two procedural modes use the flowing-light shader path. */
internal val MeloXPlayerBackgroundMode.usesFlowingBackdrop: Boolean
    get() = this != MeloXPlayerBackgroundMode.BlurredArtwork && this != MeloXPlayerBackgroundMode.CustomImage
enum class MeloXPlayerShell { AppleMusic, Classic }

/**
 * 底栏 / 迷你栏的**材质档**（2026-11-11 用户口径：「设置 → 外观」里的材质切换）。
 *
 * 两档（2026-11-11 21:00 收窄，按用户「实在不行就只保留 iOS27 液态玻璃和安卓 13
 * 以下可用的毛玻璃」）：
 *
 * - [Ios27]   Glasmio 完整光学：背板采样 + 折射 + 色散 + face 矩阵 + 内阴影（当前观感）。
 * - [Frosted] **不依赖 Glasmio / AGSL 折射**的毛玻璃。底栏渲染切回原 MeloX 引擎的
 *             frosted 分支（`meloXChromeFrosted() = true` ⇒ `drawBackdrop` 只做
 *             `blur(8dp)`，不挂 lens / 折射），低端机 / Android 13 以下都可用。
 *             （旧枚举里的 [Liquid] 已停用，值映射到 [Frosted]，见 [MeloXBottomBarMaterial.material]。）
 *
 * 🔴 Ios27 与 Frosted 走**两条不同的渲染实现**：
 *    Ios27 = Glasmio 组件树（融球 / 水珠 / 上滑收缩全保留）；
 *    Frosted = `MeloXBottomChrome` 的**原 MeloX 引擎** + 全局毛玻璃开关（几何 /
 *    水珠仍是 MeloX 版，玻璃只做模糊不折射）。⇐ 这就是「差别很大」的来源，
 *    不共用同一个 glasmio 折射管线。
 *
 * ⚠ 底栏与迷你栏**同源**：迷你栏的玻璃与底栏同档（Ios27 ⇒ Glasmio 面板；
 *   Frosted ⇒ `meloXGlassSurface` 毛玻璃分支），不会出现「底栏毛玻璃、迷你栏还是液态」。
 */
enum class MeloXBottomBarMaterial { Ios27, Liquid, Frosted }

/**
 * ⚠ **旧存档兼容**：`Liquid` 档已停用（用户收窄为两档）。读档 / 运行时一律用
 * [material] 取「实际生效档」—— Liquid 映射到 Frosted（毛玻璃），Ios27/Frosted 原样。
 */
val MeloXBottomBarMaterial.material: MeloXBottomBarMaterial
    get() = if (this == MeloXBottomBarMaterial.Liquid) MeloXBottomBarMaterial.Frosted else this

/**
 * 页面顶部玻璃带（状态栏 + 标题栏那段）的**模糊形态**（2026-12-13）。
 *
 * 🔴 用户口径：「统一软件内所有渐进模糊，全部换成首页那种」+
 *   「把 sonify 的毛玻璃（关液态玻璃）的顶部普通模糊搬过来，应用范围跟现在的渐进模糊一致，
 *   选项放在材质页，跟毛玻璃和液态玻璃滑条一样，放在他们下面」。
 *
 * - [Progressive] **渐进模糊**（首页那套，唯一参照物）：glasmio
 *   `progressiveBlurBackdrop` —— 顶部 42% 高度内满强度（maxRadius 10dp）→ 带底线性衰减到 0，
 *   无 tint 涂层。所有顶栏玻璃带（首页 / 音乐库 / 搜索 / 发现 / 各二级页 / sonify 页）
 *   默认都是它。
 * - [Plain] **普通模糊**（sonify 毛玻璃档原样）：整条 `blur(14dp)` + 70% 页面底色涂层
 *   （`drawPlainBackdrop` + `effects { blur(...) }` + `onDrawSurface { drawRect(tint α.7) }`）。
 *
 * ⚠ 与 [MeloXBottomBarMaterial] 是**两个独立维度**：那个管面板材质（液态镜头 / 毛玻璃），
 *   这个只管顶栏那段模糊的形态。两者互不联动。
 */
enum class MeloXTopBlurStyle { Progressive, Plain }

/**
 * 播放器「展开 / 收回」时长的**五档**（2026-10-29 重划）。
 *
 * ### ⚠⚠ 为什么把「毫秒值」和「显示文案」绑在**同一个枚举**里
 *
 * 设置页显示的是**文字档位**（不再显示 ms 数值），而运行时消费的是**毫秒数**。
 * 这两者一旦分家，就会复现本文件历史上最典型的那个 bug：
 * **「不要实际变，设置显示没变」**（显示 360 / 实际 240）。
 * ⇒ 档位值与档位文案**必须同源**：本枚举是唯一真源，
 *   设置页下拉（`SettingsScreen`）与运行时迁移（`playerTransitionDurationMs`）
 *   都从这里取，任何一档改动都不会出现「文案与数值错位」。
 *
 * ### 分档依据
 *
 * · **460ms 居中为「标准」档**（用户 2026-10-29 拍板：以最新版的 460ms 为中间标准值）。
 * · 五档按**≈1.3× 等比**向下 / 向上展开：`270 / 360 / 460 / 600 / 780`。
 *   等比而非等差，是因为人对**时长**的感知是对数的 —— 等差档位在快端挤成一团、
 *   慢端又拉得太开；等比档位的手感间隔才均匀。
 * · `360` 保留为「快」档：`k=3.56 / α=0.39` 这条 AM 真机拟合曲线下
 *   360ms 的**视觉完成度**已明显高于旧 `k=6 / α=0.15`（用户反馈旧版
 *   「360 特别快」正对应旧曲线：`k=6/α=0.15` 下 90% 视觉完成只在标称 59.5% 处）。
 *   ⇒ 360 现在只比 460 快一档，不再是「快到变形」。
 *
 * ⚠ 顺序即档位顺序（**从快到慢**）—— 设置页下拉直接按本枚举顺序渲染。
 */
enum class MeloXPlayerTransitionDurationTier(
    /** 该档的墙钟时长（毫秒）。已抵消系统动画缩放，由 [meloXPlayerTweenDurationMillis] 落地。 */
    val millis: Int,
    /** 该档在设置页显示的文字（**不再显示 ms 数值**）。 */
    @StringRes val labelRes: Int,
) {
    VeryFast(270, R.string.settings_transition_duration_very_fast),
    Fast(360, R.string.settings_transition_duration_fast),
    Standard(460, R.string.settings_transition_duration_standard),
    Slow(600, R.string.settings_transition_duration_slow),
    VerySlow(780, R.string.settings_transition_duration_very_slow),
    ;

    companion object {
        /**
         * 默认档 = 「标准」档（**460ms**）。
         *
         * 🔴 2026-12-12（用户：「把默认播放速度改成标准，而不是快」）：
         *   默认档从 `Fast`（360ms）改回 `Standard`（460ms）。
         *   ⚠ 作用范围（用户拍板「只改新装默认」）：仅影响**未设置过**的新装设备；
         *     老设备保留已持久化的档位，不做迁移强制拉回。
         *   （v3 迁移只在首次读取时执行一次，老设备标记已为 true ⇒ 不重跑。）
         *
         * 历史（2026-11-21）：曾为对齐 meilox 播放页打开 ≈344ms 而把默认改成
         *   `Fast`（360ms，最接近 344ms 的合法档位）。现按用户口径改回 `Standard`。
         *   5 档（270/360/460/600/780）全部保留，用户仍可在 设置→外观 调整。
         */
        val Default: MeloXPlayerTransitionDurationTier = Standard

        /** 全部档位值（升序），供设置页下拉与迁移归一使用。 */
        val allMillis: List<Int> = entries.map { it.millis }

        /**
         * 把任意毫秒值**吸附**到最近的合法档位。
         *
         * ⚠ 用于「读到非法值」的兜底（**旧档位表**里已不存在的 `240` / `300`，
         *   或用户手改 prefs）：下拉框按**值**匹配选中项（见 `MeloXSettingsDropdown`
         *   的 `items.firstOrNull { it.first == selected }`），值不在集合里
         *   ⇒ 选中项**匹配不到 ⇒ 显示空白**。所以必须先吸附成合法档位。
         *
         * ⚠ 吸附是**就近**（不是向下取整）：旧表残留的 `240 → 270`（差 30）、
         *   `300 → 270`（差 30，比到 `360` 的 60 更近）⇒ 保证老设备残留在
         *   **数值上**最接近的新档位，不会凭空掉一档。
         */
        fun snapToNearest(millis: Int): Int =
            entries.minBy { kotlin.math.abs(it.millis - millis) }.millis
    }
}
enum class MeloXTextPVStyle {
    BlueBold, KineticSplit, BluePlane, CyberGrunge, Geometric, RainCity,
    CyberpunkHUD, EmotionCinema, HystericNight, SpiderWeb, StaggeredText,
    CalmVillain, GirlyClouds, SweetPink, FlyMeToTheMoon, KawaiiPixel,
    CrimeScene, Haruhikage,
    /** Compatibility values kept for installs that used the early Android preview. */
    Dynamic, Minimal, Cyber,
}

val MeloXTextPVStyle.referenceAnimationSpeed: Float
    get() = when (this) {
        MeloXTextPVStyle.StaggeredText -> 3.4f
        MeloXTextPVStyle.GirlyClouds -> 1.5f
        MeloXTextPVStyle.SweetPink, MeloXTextPVStyle.KawaiiPixel -> 1f
        MeloXTextPVStyle.FlyMeToTheMoon -> 3.7f
        MeloXTextPVStyle.CrimeScene -> 2.5f
        MeloXTextPVStyle.Haruhikage -> .8f
        else -> 2f
    }
enum class MeloXVolumeControlMode { System, Player }
enum class MeloXSecondaryLyricMode { Auto, Translation, Romanization, NextLine, Hidden }
enum class MeloXSystemLyricTitleMode { LyricFirst, SongFirst }
enum class MeloXScreenAwakeMode { Disabled, Player, Lyrics, HiddenLyricsInterface }
enum class MeloXLyricsGroupingMode { Word, Character }
enum class MeloXLyricsFontWeight(val composeWeight: FontWeight) {
    Light(FontWeight.Light), Regular(FontWeight.Normal), Medium(FontWeight.Medium),
    SemiBold(FontWeight.SemiBold), Bold(FontWeight.Bold), Heavy(FontWeight.Black),
}

/** Process-visible settings used by UI paths that need immediate recomposition. */
object MeloXSettingsRuntime {
    var splitScreenEnabled by mutableStateOf(true)
        internal set
    var splitNavigationPosition by mutableStateOf(MeloXSplitChromePosition.BottomLeft)
        internal set
    var splitMiniPlayerPosition by mutableStateOf(MeloXSplitChromePosition.BottomLeft)
        internal set
    var performanceOverlayEnabled by mutableStateOf(false)
        internal set
    var accentHex by mutableStateOf("")
    var themeMode by mutableStateOf(MeloXThemeMode.System)
        internal set
    var pageAppearance by mutableStateOf(MeloXPageAppearance.MeloX)
        internal set
    var podcastsEnabled by mutableStateOf(true)
        internal set
    var listeningHistoryEnabled by mutableStateOf(true)
        internal set
    var downloadsEnabled by mutableStateOf(true)
        internal set
    var cloudMusicEnabled by mutableStateOf(true)
        internal set
    var podcastsHomePlacement by mutableStateOf(true)
        internal set
    var podcastsTabPlacement by mutableStateOf(false)
        internal set
    var podcastsLibraryPlacement by mutableStateOf(true)
        internal set
    var downloadsHomePlacement by mutableStateOf(false)
        internal set
    var downloadsTabPlacement by mutableStateOf(false)
        internal set
    var downloadsLibraryPlacement by mutableStateOf(true)
        internal set
    var cloudHomePlacement by mutableStateOf(false)
        internal set
    var cloudTabPlacement by mutableStateOf(false)
        internal set
    var cloudLibraryPlacement by mutableStateOf(true)
        internal set
    var flowingBackdropEnabled by mutableStateOf(true)
        internal set
    var flowingLightSpeed by mutableStateOf(1f)
        internal set
    var flowingLightSaturation by mutableStateOf(1f)
        internal set
    var flowingLightBrightness by mutableStateOf(1f)
        internal set
    /**
     * AutoMix boost: while two covers are being cross-faded, ramp the flowing
     * background's saturation and speed up to their maximum (2.00x), then ease
     * them back down once the mix hands off.
     */
    var flowingLightMixBoostEnabled by mutableStateOf(false)
        internal set
    var playerBackgroundMode by mutableStateOf(MeloXPlayerBackgroundMode.FlowingLight)
        internal set
    /** Absolute path of the imported image used by [MeloXPlayerBackgroundMode.CustomImage]. */
    var customBackgroundPath by mutableStateOf<String?>(null)
        internal set
    var playerShell by mutableStateOf(MeloXPlayerShell.AppleMusic)
        internal set
    var artworkMotionEnabled by mutableStateOf(true)
        internal set
    var reduceMotion by mutableStateOf(false)
    // 🔴 2026-12-08 R111：转场时背景页是否**缩小下沉**（默认关）。
    //   关掉时那 5 条逐帧链路整块不挂载：① 页面 `graphicsLayer`（缩放/位移/圆角/clip）
    //   ② 底部 chrome 的 recede 变换层 ③ 背板录制节点的逐帧整屏重录（18.25MB/帧）
    //   ④ 下沉压暗 scrim ⑤ 外层黑色舞台改为只铺一次主题色。
    //   ⚠ 这是**用户可调偏好**。
    var recedeEnabled by mutableStateOf(false)
        internal set
    // ⚠⚠⚠ 2026-10-29：默认值 **360 → 460**（用户拍板「以最新版的 460ms 为中间标准值」，
    //   并把五档重划为 `270/360/460/600/780`，460 居中为「标准」档）。
    //   历史：360 正式默认（2026-10-06 起，v2 迁移把老设备的 240 纠正回 360）。
    //   ⚠ 光改这一行**不够**：`SharedPreferences` 是持久化的，设备里存的旧值会盖住默认值
    //   ⇒ 必须配合 `playerTransitionDurationMs(context)` 里的**一次性 v3 迁移**
    //     （**无条件归一为 460**，只做一次），才能让「设置页显示」与「实际」**同时**立刻变成 460。
    var playerTransitionDurationMs by mutableStateOf(
        MeloXPlayerTransitionDurationTier.Default.millis,
    )
        internal set
    var playerBackgroundIsolationEnabled by mutableStateOf(true)
        internal set
    var frostedGlassEnabled by mutableStateOf(false)
        internal set
    /**
     * 液态玻璃扩散度（`0f` = Clear 清透 / `0.5f` = 库默认 / `1f` = Tinted 浑浊）。
     *
     * ★ 2026-12-12（材质二级页）：滑块值来自 glasmio 的 `DefaultGlassDiffusion` 口径，
     *   由 `toGlasmioAppearance()` 传进 `GlassAppearance.glassDiffusion`，
     *   驱动底栏 / 迷你栏的液态玻璃光学。
     */
    var glassDiffusion by mutableStateOf(DefaultGlassDiffusion)
        internal set
    /** 底栏 / 迷你栏材质档，默认 [MeloXBottomBarMaterial.Ios27]（= port/glasmio 现有观感）。 */
    var bottomBarMaterial by mutableStateOf(MeloXBottomBarMaterial.Ios27)
        internal set
    /**
     * 顶栏玻璃带的模糊形态，默认 [MeloXTopBlurStyle.Progressive]（= 首页那套渐进模糊）。
     *
     * 读它的地方**只有** `MeloXProgressiveHeader.meloXTopFadeBackdrop` 一处
     * （首页 / 二级页 / sonify 页共用同一条 glasmio 渲染管线）。
     * ⚠ 2026-12-13 起 sonify 自写的 32-tap AGSL 与 kyant 普通档已删除 ⇒
     *   不存在「两套等价实现」，改这里的档位即全局生效。
     */
    var topBlurStyle by mutableStateOf(MeloXTopBlurStyle.Progressive)
        internal set
    /**
     * 深色模式下**锁死暗色底栏**：关闭底栏按背后内容自适应翻成浅色的逻辑。
     *
     * ⚠ 只锁深色：浅色模式下自适应（暗背景→暗底栏）照常，不在此开关范围内。
     * 默认开启 —— 用户口径「新增机制，深色模式底栏不自适应变色到浅色底栏」。
     */
    var bottomBarLockDarkInDarkMode by mutableStateOf(true)
        internal set
    var keepScreenOn by mutableStateOf(false)
        internal set
    var screenAwakeMode by mutableStateOf(MeloXScreenAwakeMode.Disabled)
        internal set
    var immersivePlaybackEnabled by mutableStateOf(false)
        internal set
    var bilibiliMvEnabled by mutableStateOf(false)
        internal set
    var bilibiliMvUnmeteredOnly by mutableStateOf(true)
        internal set
    /**
     * 竖屏「全屏封面」（网易云 9.6.40「全屏背景」口径，2026-12-09 逆向，默认**关**）。
     *
     * 开启后竖屏播放页背景层铺一张清晰封面（cover 裁剪至满屏 + 顶部 13.88% / 底部 40%
     * 黑色渐变遮罩），并在播放页落定后让中间的小封面淡出 —— 屏上只有一张封面。
     * 横屏不受影响（横屏仍是既有的沉浸封面一镜到底）。
     * 自定义图片背景（[MeloXPlayerBackgroundMode.CustomImage]）优先级更高，不抢。
     */
    var portraitFullscreenCoverEnabled by mutableStateOf(false)
        internal set
    /**
     * 横屏「全屏封面」总闸（默认**关**，2026-12-12 用户口径）。
     *
     * 横屏原本**无条件**走「沉浸封面一镜到底」（封面长大 + 右侧模糊延伸带 + 换歌交叉淡化），
     * 没有独立开关。开启本项后横屏才走那套沉浸封面；关闭则横屏退回普通封面样式。
     *
     * ⚠ 只管「封面」这套（放大 / 模糊带 / 换歌淡化）。横屏**隐藏系统栏**是另一件事，
     *   由 [immersivePlaybackEnabled] 与横屏强制沉浸共同决定，不随本开关关闭而恢复
     *   （2026-12-12 用户选 B：关封面时系统栏仍隐藏）。
     * 自定义图片背景（[MeloXPlayerBackgroundMode.CustomImage]）优先级更高，不抢。
     */
    var landscapeFullscreenCoverEnabled by mutableStateOf(false)
        internal set
    var showLyricTranslation by mutableStateOf(true)
        internal set
    var automaticLyricSelectionEnabled by mutableStateOf(true)
        internal set
    var lyricStrongBindingEnabled by mutableStateOf(false)
        internal set
    var showLyricRomanization by mutableStateOf(true)
        internal set
    var lyricWordByWordEnabled by mutableStateOf(true)
        internal set
    var lyricPseudoTimingEnabled by mutableStateOf(false)
    var qqBracketBackingVocals by mutableStateOf(false)
        internal set
    var lyricTapSeekEnabled by mutableStateOf(true)
        internal set
    var lyricLongPressShareEnabled by mutableStateOf(true)
        internal set
    var lyricInterludeCountdownEnabled by mutableStateOf(true)
        internal set
    var lyricAutoFollowEnabled by mutableStateOf(true)
        internal set
    var lyricReduceMotion by mutableStateOf(false)
        internal set
    var lyricAdvanceMs by mutableStateOf(0)
        internal set
    var lyricAdvanceAppliesToWordByWord by mutableStateOf(false)
        internal set
    var lyricRefreshRate by mutableStateOf(60)
        internal set
    var lyricBackgroundFrameRate by mutableStateOf(24)
        internal set
    var lyricRenderingQuality by mutableStateOf(MeloXLyricsRenderingQuality.High)
        internal set
    var lyricRomanizationDisplayMode by mutableStateOf(MeloXLyricAnnotationDisplayMode.FocusedLine)
        internal set
    var lyricTranslationDisplayMode by mutableStateOf(MeloXLyricAnnotationDisplayMode.AllLines)
        internal set
    var lyricFollowDelayMs by mutableStateOf(3_000)
        internal set
    var lyricFontScale by mutableStateOf(1f)
        internal set
    var lyricFocusPosition by mutableStateOf(.25f)
        internal set
    var lyricFontWeight by mutableStateOf(MeloXLyricsFontWeight.Heavy)
    var compactPingFangLyrics by mutableStateOf(true)
        internal set
    var lyricLiftMode by mutableStateOf(MeloXLyricsGroupingMode.Character)
        internal set
    var lyricLongToneDetectionMode by mutableStateOf(MeloXLyricsGroupingMode.Character)
        internal set
    var lyricGlowLongTonesOnly by mutableStateOf(true)
        internal set
    var lyricLongToneThresholdMs by mutableStateOf(950)
        internal set
    var lyricSpacingScale by mutableStateOf(1f)
        internal set
    var lyricBlurStrength by mutableStateOf(1f)
        internal set
    var lyricDistanceBlurScale by mutableStateOf(1.05f)
        internal set
    var lyricHiddenInterfaceBlurScale by mutableStateOf(.85f)
        internal set
    var lyricDimAmount by mutableStateOf(1f)
        internal set
    var lyricFocusScale by mutableStateOf(1.02f)
        internal set
    var lyricInactiveOpacity by mutableStateOf(.42f)
        internal set
    var lyricGlowStrength by mutableStateOf(1f)
        internal set
    var lyricGlowEnabled by mutableStateOf(true)
        internal set
    /** 已唱字是否随封面主色（Sonify 的 30% 混色做法）。 */
    var lyricSungCoverTint by mutableStateOf(true)
        internal set
    /** 歌词位置是否做帧内插值（让逐字扫光在两次播放器回调之间也连续推进）。 */
    var lyricSmoothPosition by mutableStateOf(true)
        internal set
    /** 歌词页真 HDR 高光开关（API 34+ 才有意义）。 */
    var lyricHdrEffect by mutableStateOf(false)
        internal set
    /** HDR 强度 0..1，映射到 1..2.2 倍 SDR 白。 */
    var lyricHdrStrength by mutableStateOf(.6f)
        internal set
    var lyricLongToneStrength by mutableStateOf(1f)
        internal set
    var lyricWordBounceEnabled by mutableStateOf(false)
        internal set
    var lyricHighlightGradientWidth by mutableStateOf(.7f)
        internal set
    var lyricHighlightGradientReduction by mutableStateOf(.65f)
        internal set
    var lyricRomanizationFontScale by mutableStateOf(.65f)
        internal set
    var lyricRomanizationOpacity by mutableStateOf(.9f)
        internal set
    var lyricTranslationFontScale by mutableStateOf(.65f)
        internal set
    var lyricTranslationOpacity by mutableStateOf(.9f)
        internal set
    var lyricInterfaceAutoHideDelayMs by mutableStateOf(5_000)
        internal set
    var lyricScrollHideThresholdDp by mutableStateOf(200)
        internal set
    // ★ 2026-12-15（B 方案 · 对齐 meilox）：延迟类默认归 0（meilox 无 per-line delay，错落由刚度差形成）。
    var lyricCascadeDelayMs by mutableStateOf(0f)
        internal set
    var lyricCascadeDelayIncreaseMs by mutableStateOf(0f)
        internal set
    var lyricCascadeFollowingDelayMs by mutableStateOf(0f)
        internal set
    var lyricCascadeCatchUpRatio by mutableStateOf(.97f)
        internal set
    var lyricCascadeChaseSpeedGradient by mutableStateOf(.70f)
        internal set
    // ★ 2026-12-15：默认 740 → 450ms（450ms ⇒ 焦点行刚度 240，= meilox 原值）。
    var lyricCascadeDurationMs by mutableStateOf(450f)
        internal set
    var lyricMinimumScrollDurationMs by mutableStateOf(260f)
        internal set
    var lyricCascadeBounceEnabled by mutableStateOf(true)
        internal set
    var lyricCascadeBounce by mutableStateOf(.26f)
        internal set
    var lyricCascadeBounceGradient by mutableStateOf(.85f)
        internal set
    var lyricScaleBounceEnabled by mutableStateOf(true)
        internal set
    var lyricScaleBounce by mutableStateOf(.32f)
        internal set
    var lyricScaleBounceDurationMs by mutableStateOf(580)
        internal set
    var lyricFocusColorLeadMs by mutableStateOf(0)
        internal set
    // AppleMusic is the historical enum name for 弥乐外观. Ignore legacy style preferences.
    val lyricsStyle = MeloXLyricsStyle.AppleMusic
    /** 歌词翻译语言：`system` 或具体语言标签（zh-Hans/zh-Hant/en/tr…）。 */
    var lyricLanguage by mutableStateOf("system")
        internal set
    var textPVStyle by mutableStateOf(MeloXTextPVStyle.BlueBold)
        internal set
    var textPVMotionIntensity by mutableStateOf(1f)
        internal set
    var textPVAnimationSpeed by mutableStateOf(2f)
        internal set
    var skylineEnabled by mutableStateOf(true)
        internal set
    var skylineShowSongInfo by mutableStateOf(true)
        internal set
    var skylineKeepsScreenAwake by mutableStateOf(true)
        internal set
    var skylineAmbientLines by mutableStateOf(2)
        internal set
    var skylineCurrentFontSize by mutableStateOf(54f)
        internal set
    var skylineCurrentMaximumScale by mutableStateOf(1.1f)
        internal set
    var skylineNextFontSize by mutableStateOf(24f)
        internal set
    var skylineCurrentSpacing by mutableStateOf(14f)
        internal set
    var skylineCurrentWidth by mutableStateOf(.64f)
        internal set
    var skylineNextOpacity by mutableStateOf(.48f)
        internal set
    var skylineAmbientFontSize by mutableStateOf(44f)
        internal set
    var skylineAmbientMaximumCharacters by mutableStateOf(4)
        internal set
    var skylineAmbientMaximumVisibleTexts by mutableStateOf(16)
        internal set
    var skylineAmbientOpacity by mutableStateOf(1f)
        internal set
    var skylineAmbientBlur by mutableStateOf(1f)
        internal set
    var skylineAmbientMaximumTilt by mutableStateOf(8f)
        internal set
    var skylineAmbientDrift by mutableStateOf(1f)
        internal set
    var systemLyricsEnabled by mutableStateOf(false)
        internal set
    var lyricNotificationsEnabled by mutableStateOf(false)
        internal set
    var systemLyricTitleMode by mutableStateOf(MeloXSystemLyricTitleMode.LyricFirst)
        internal set
    var lyricNotificationShowNextLine by mutableStateOf(false)
        internal set
    var lyricNotificationShowProgress by mutableStateOf(true)
        internal set
    var lyricNotificationShowArtwork by mutableStateOf(true)
        internal set
    var lyricNotificationBackgroundOnly by mutableStateOf(false)
        internal set
    var lyricNotificationDismissWhenPaused by mutableStateOf(true)
        internal set
    var lyricNotificationTitleTemplate by mutableStateOf("{lyric}")
        internal set
    var lyricNotificationSubtitleTemplate by mutableStateOf("{song} · {artist}")
        internal set
    var lyricNotificationFallback by mutableStateOf("{song} · {artist}")
        internal set
    var floatingLyricsEnabled by mutableStateOf(false)
        internal set
    var floatingSecondaryMode by mutableStateOf(MeloXSecondaryLyricMode.Auto)
        internal set
    var floatingFontSizeSp by mutableStateOf(18)
        internal set
    var floatingHighContrast by mutableStateOf(true)
        internal set
    /**
     * AutoSync: generate a real word-level timeline locally (ONNX) when a song
     * only has line-timed lyrics. Off by default — it is an experimental path
     * that spends CPU and battery on the current track.
     */
    var autoSyncWordLyricsEnabled by mutableStateOf(false)
        internal set
    var homeTabEnabled by mutableStateOf(true)
        internal set
    var homeQuickActionsEnabled by mutableStateOf(true)
        internal set
    var homePlaylistsEnabled by mutableStateOf(true)
        internal set
    var homeNewSongsEnabled by mutableStateOf(true)
        internal set
    var homeSectionOrder by mutableStateOf(listOf("QuickActions", "Playlists", "NewSongs"))
        internal set
    var exploreTabEnabled by mutableStateOf(true)
        internal set
    var libraryTabEnabled by mutableStateOf(true)
        internal set
    var rememberLastTab by mutableStateOf(true)
    var artworkTapLyrics by mutableStateOf(false)
    var artworkSwipeTracks by mutableStateOf(false)
        internal set
    var disableAutomaticTabBarShrink by mutableStateOf(false)
        internal set
    var tabOrder by mutableStateOf(listOf("Home", "Explore", "Library", "Podcasts", "Downloads", "Cloud", "Settings"))
        internal set
    var defaultTab by mutableStateOf("Home")
        internal set
    var rememberLibraryPage by mutableStateOf(true)
        internal set
    var defaultLibraryPage by mutableStateOf("Songs")
        internal set
    var downloadLyricsEnabled by mutableStateOf(true)
        internal set
    var musicArea by mutableStateOf("全部")
        internal set
    var showPlaylistPlayCount by mutableStateOf(true)
        internal set
    var showHighQualityPlaylists by mutableStateOf(true)
        internal set
    var clipboardLinksEnabled by mutableStateOf(true)
        internal set
    var hapticFeedbackEnabled by mutableStateOf(true)
        internal set
    var swipeFullAction by mutableStateOf(MeloXSwipeFullAction.PlayNext)
        internal set
    var previousRestartsAfterFiveSeconds by mutableStateOf(true)
        internal set
    var startsHeartModeOnLaunch by mutableStateOf(false)
        internal set
    var volumeControlMode by mutableStateOf(MeloXVolumeControlMode.System)
        internal set
    var showVolumeSlider by mutableStateOf(true)
        internal set
    var showPlayerQualityTip by mutableStateOf(true)
        internal set
    private fun readFontScope(context: Context): String {
        val saved = MeloXSettingsPreferences.string(context, "system_font_scope", "")
        if (saved.isNotEmpty()) return MeloXFontPolicy.normalize(saved)
        return if (MeloXPingFangFont.fontFile(context) != null) MeloXFontPolicy.SCOPE_PINGFANG_SC
        else MeloXFontPolicy.DEFAULT_SCOPE
    }
    var systemFontScope by mutableStateOf(MeloXFontPolicy.DEFAULT_SCOPE)
        internal set
    val systemFontEnabled: Boolean get() = MeloXFontPolicy.usesSystemUiFont(systemFontScope)
    val lyricSystemFontEnabled: Boolean get() = MeloXFontPolicy.usesSystemLyricFont(systemFontScope)
    var smartQueueEnabled by mutableStateOf(false)
        internal set
    var transitionUiEnabled by mutableStateOf(false)
        internal set
    var playlistSearchBarHidden by mutableStateOf(false)
        internal set
    var playlistShowArtwork by mutableStateOf(false)
        internal set

    private var initialized = false

    private fun loadSplitScreenSettings(context: Context) {
        splitScreenEnabled = MeloXSettingsPreferences.boolean(context, "general_split_screen", true)
        splitNavigationPosition = MeloXSplitChromePosition.fromPreference(
            MeloXSettingsPreferences.string(context, "general_split_navigation_position", "BottomLeft"),
        )
        splitMiniPlayerPosition = MeloXSplitChromePosition.fromPreference(
            MeloXSettingsPreferences.string(context, "general_split_mini_player_position", "BottomLeft"),
        )
    }

    /** Reads only state required to draw the first root frame. The remaining settings load after setContent. */
    fun initializeCritical(context: Context) {
        val app = context.applicationContext
        loadSplitScreenSettings(app)
        accentHex = MeloXSettingsPreferences.string(app, "theme_accent", "")
        themeMode = runCatching {
            MeloXThemeMode.valueOf(MeloXSettingsPreferences.string(app, "theme_mode", MeloXThemeMode.System.name))
        }.getOrDefault(MeloXThemeMode.System)
        homeTabEnabled = MeloXSettingsPreferences.boolean(app, "tab_home", true)
        exploreTabEnabled = MeloXSettingsPreferences.boolean(app, "tab_explore", true)
        libraryTabEnabled = MeloXSettingsPreferences.boolean(app, "tab_library", true)
        podcastsTabPlacement = MeloXSettingsPreferences.boolean(app, "placement_podcasts_tab", false)
        downloadsTabPlacement = MeloXSettingsPreferences.boolean(app, "placement_downloads_tab", false)
        cloudTabPlacement = MeloXSettingsPreferences.boolean(app, "placement_cloud_tab", false)
        rememberLastTab = MeloXSettingsPreferences.boolean(app, "general_remember_tab", true)
        artworkTapLyrics = MeloXSettingsPreferences.boolean(app, "general_artwork_tap_lyrics", false)
        artworkSwipeTracks = MeloXSettingsPreferences.boolean(app, "general_artwork_swipe_tracks", false)
        disableAutomaticTabBarShrink = MeloXSettingsPreferences.boolean(app, "general_disable_auto_tabbar_shrink", false)
        tabOrder = MeloXSettingsPreferences.string(app, "tab_order", "Home,Explore,Library,Podcasts,Downloads,Cloud,Settings")
            .split(',').filter { it in setOf("Home", "Explore", "Library", "Podcasts", "Downloads", "Cloud", "Settings") }.distinct()
            .let { order -> (order + listOf("Home", "Explore", "Library", "Podcasts", "Downloads", "Cloud", "Settings")).distinct() }
        defaultTab = MeloXSettingsPreferences.string(app, "general_default_tab", "Home")
        rememberLibraryPage = MeloXSettingsPreferences.boolean(app, "library_remember_page", true)
        defaultLibraryPage = MeloXSettingsPreferences.string(app, "library_default_page", "Songs")
        clipboardLinksEnabled = MeloXSettingsPreferences.boolean(app, "general_clipboard_links", true)
        systemFontScope = readFontScope(app)
    }

    fun initialize(context: Context, force: Boolean = false) {
        if (initialized && !force) return
        initialized = true
        val app = context.applicationContext
        loadSplitScreenSettings(app)
        performanceOverlayEnabled = MeloXSettingsPreferences.boolean(app, "developer_performance_overlay", false)
        accentHex = MeloXSettingsPreferences.string(app, "theme_accent", "")
        themeMode = runCatching {
            MeloXThemeMode.valueOf(MeloXSettingsPreferences.string(app, "theme_mode", MeloXThemeMode.System.name))
        }.getOrDefault(MeloXThemeMode.System)
        pageAppearance = runCatching {
            MeloXPageAppearance.valueOf(MeloXSettingsPreferences.string(app, "page_appearance", MeloXPageAppearance.MeloX.name))
        }.getOrDefault(MeloXPageAppearance.MeloX)
        podcastsEnabled = MeloXSettingsPreferences.boolean(app, "feature_podcasts", true)
        listeningHistoryEnabled = MeloXSettingsPreferences.boolean(app, "feature_history", true)
        downloadsEnabled = MeloXSettingsPreferences.boolean(app, "feature_downloads", true)
        cloudMusicEnabled = MeloXSettingsPreferences.boolean(app, "feature_cloud_music", true)
        podcastsHomePlacement = MeloXSettingsPreferences.boolean(app, "placement_podcasts_home", true)
        podcastsTabPlacement = MeloXSettingsPreferences.boolean(app, "placement_podcasts_tab", false)
        podcastsLibraryPlacement = MeloXSettingsPreferences.boolean(app, "placement_podcasts_library", true)
        downloadsHomePlacement = MeloXSettingsPreferences.boolean(app, "placement_downloads_home", false)
        downloadsTabPlacement = MeloXSettingsPreferences.boolean(app, "placement_downloads_tab", false)
        downloadsLibraryPlacement = MeloXSettingsPreferences.boolean(app, "placement_downloads_library", true)
        cloudHomePlacement = MeloXSettingsPreferences.boolean(app, "placement_cloud_home", false)
        cloudTabPlacement = MeloXSettingsPreferences.boolean(app, "placement_cloud_tab", false)
        cloudLibraryPlacement = MeloXSettingsPreferences.boolean(app, "placement_cloud_library", true)
        val legacyFlowingBackdropEnabled = MeloXSettingsPreferences.boolean(app, "player_flowing_backdrop", true)
        playerBackgroundMode = MeloXSettingsPreferences.string(app, "player_background_mode", "")
            .takeIf { it.isNotBlank() }
            ?.let { value -> runCatching { MeloXPlayerBackgroundMode.valueOf(value) }.getOrNull() }
            ?: if (legacyFlowingBackdropEnabled) {
                MeloXPlayerBackgroundMode.FlowingLight
            } else {
                MeloXPlayerBackgroundMode.BlurredArtwork
            }
        flowingBackdropEnabled = playerBackgroundMode.usesFlowingBackdrop
        flowingLightSpeed = MeloXSettingsPreferences.float(app, "player_flowing_speed", 1f).coerceIn(.25f, 2f)
        flowingLightSaturation = MeloXSettingsPreferences.float(app, "player_flowing_saturation", 1f).coerceIn(0f, 2f)
        flowingLightBrightness = MeloXSettingsPreferences.float(app, "player_flowing_brightness", 1f).coerceIn(.4f, 1.6f)
        flowingLightMixBoostEnabled = MeloXSettingsPreferences.boolean(app, "player_flowing_mix_boost", false)
        // 2026-11-30（方案 A+D）：流光背景「动/静」的运行时判定。读盘 = 用户开关 + 本机
        // 自动降级结果（K20 Pro 这类撑不住「主界面 + 全屏流光」的机器直接静态）。
        com.lladlam.melox.ui.player.MeloXBackdropMotion.load(app)
        customBackgroundPath = MeloXSettingsPreferences.string(app, "player_custom_background_path", "")
            .takeIf { it.isNotBlank() && java.io.File(it).isFile }
        // Interrupted imports can leave orphan files behind; neither of them is
        // referenced by preferences anymore, so clean them once at startup.
        runCatching { MeloXCustomBackgroundStore.prune(app, customBackgroundPath) }
        playerShell = runCatching {
            MeloXPlayerShell.valueOf(MeloXSettingsPreferences.string(app, "player_shell", MeloXPlayerShell.AppleMusic.name))
        }.getOrDefault(MeloXPlayerShell.AppleMusic)
        artworkMotionEnabled = MeloXSettingsPreferences.boolean(app, "player_artwork_motion", true)
        reduceMotion = MeloXSettingsPreferences.boolean(app, "reduce_motion", false)
        recedeEnabled = MeloXSettingsPreferences.boolean(app, "general_recede_enabled", false)
        // ⚠⚠ 2026-10-29：**正式默认 = 460**（档位表重划为 270/360/460/600/780，
        //   460 居中为「标准」档；360 是 2026-10-06~10-29 的正式默认，
        //   240 则是 2026-10-03~10-06 的测试期口径）。
        // ⚠⚠⚠ 默认值迁移（v1 的 360→240、v2 的 240→360、v3 的 360→460）**都不在这里做** ——
        //   本函数只被 `MeloXSettingsRuntime` 读，而设置页走
        //   `MeloXSettingsPreferences.playerTransitionDurationMs(...)`，
        //   两条路径不同源 ⇒ 迁移放这里会导致「显示 / 实际」不一致。
        //   统一走 [playerTransitionDurationMs]（读 + 迁移 + 写回同一处）。
        // ⚠⚠⚠ 必须带 `MeloXSettingsPreferences.` 前缀：本函数在 `MeloXSettingsRuntime`
        //   内部，而 `MeloXSettingsRuntime` 也有同名属性 `playerTransitionDurationMs`
        //   ⇒ 裸写会被解析成**属性自赋值**，编译报 `Unresolved reference`。
        playerTransitionDurationMs =
            MeloXSettingsPreferences.playerTransitionDurationMs(app)
        playerBackgroundIsolationEnabled = MeloXSettingsPreferences.boolean(app, "player_background_isolation", true)
        frostedGlassEnabled = MeloXSettingsPreferences.boolean(app, "player_frosted_glass", false)
        glassDiffusion = MeloXSettingsPreferences.float(
            app,
            "player_glass_diffusion",
            DefaultGlassDiffusion,
        ).coerceIn(0f, 1f)
        bottomBarMaterial = runCatching {
            MeloXBottomBarMaterial.valueOf(
                MeloXSettingsPreferences.string(
                    app,
                    "bottom_bar_material",
                    MeloXBottomBarMaterial.Ios27.name,
                ),
            )
        }.getOrDefault(MeloXBottomBarMaterial.Ios27)
        topBlurStyle = runCatching {
            MeloXTopBlurStyle.valueOf(
                MeloXSettingsPreferences.string(
                    app,
                    "top_blur_style",
                    MeloXTopBlurStyle.Progressive.name,
                ),
            )
        }.getOrDefault(MeloXTopBlurStyle.Progressive)
        bottomBarLockDarkInDarkMode = MeloXSettingsPreferences.boolean(app, "bottom_bar_lock_dark_in_dark_mode", true)
        keepScreenOn = MeloXSettingsPreferences.boolean(app, "player_keep_screen_on", false)
        screenAwakeMode = runCatching {
            MeloXScreenAwakeMode.valueOf(
                MeloXSettingsPreferences.string(
                    app,
                    "player_screen_awake_mode",
                    if (keepScreenOn) MeloXScreenAwakeMode.Player.name else MeloXScreenAwakeMode.Disabled.name,
                ),
            )
        }.getOrDefault(MeloXScreenAwakeMode.Disabled)
        immersivePlaybackEnabled = MeloXSettingsPreferences.boolean(app, "immersive_playback", false)
        bilibiliMvEnabled = MeloXSettingsPreferences.boolean(app, "bilibili_mv_cover", false)
        bilibiliMvUnmeteredOnly = MeloXSettingsPreferences.boolean(app, "bilibili_mv_unmetered_only", true)
        portraitFullscreenCoverEnabled =
            MeloXSettingsPreferences.boolean(app, "player_portrait_fullscreen_cover", false)
        landscapeFullscreenCoverEnabled =
            MeloXSettingsPreferences.boolean(app, "player_landscape_fullscreen_cover", false)
        showPlayerQualityTip = MeloXSettingsPreferences.boolean(app, "player_show_quality_tip", true)
        systemFontScope = readFontScope(app)
        smartQueueEnabled = MeloXPlaybackModePreferences.smartQueue(app)
        transitionUiEnabled = MeloXSettingsPreferences.boolean(app, "transition_ui_enabled", false)
        playlistSearchBarHidden = MeloXSettingsPreferences.boolean(app, "library_playlist_search_hidden", false)
        playlistShowArtwork = MeloXSettingsPreferences.boolean(app, "library_playlist_show_artwork", false)
        showLyricTranslation = MeloXSettingsPreferences.boolean(app, "lyrics_translation", true)
        automaticLyricSelectionEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_auto_select", true)
        lyricStrongBindingEnabled = MeloXSettingsPreferences.boolean(app, "experimental_lyric_strong_binding", false)
        showLyricRomanization = MeloXSettingsPreferences.boolean(app, "lyrics_romanization", false)
        lyricWordByWordEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_word_by_word", true)
        lyricPseudoTimingEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_pseudo_timing", false)
        qqBracketBackingVocals = MeloXSettingsPreferences.boolean(app, "lyrics_qq_bracket_backing", false)
        lyricTapSeekEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_tap_seek", true)
        lyricLongPressShareEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_long_press_share", true)
        lyricInterludeCountdownEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_interlude_countdown", true)
        lyricAutoFollowEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_auto_follow", true)
        lyricReduceMotion = MeloXSettingsPreferences.boolean(app, "lyrics_reduce_motion", false)
        lyricAdvanceMs = MeloXSettingsPreferences.int(app, "lyrics_advance_ms", 0).coerceIn(-5_000, 5_000)
        lyricAdvanceAppliesToWordByWord = MeloXSettingsPreferences.boolean(app, "lyrics_advance_word_by_word", false)
        lyricLanguage = MeloXSettingsPreferences.string(app, "lyric_language", "system")
        lyricRefreshRate = MeloXSettingsPreferences.int(app, "lyrics_refresh_rate", 60)
            .takeIf { it in setOf(30, 60, 90, 120) } ?: 60
        lyricBackgroundFrameRate = MeloXSettingsPreferences.int(app, "lyrics_background_frame_rate", 24)
            .takeIf { it in setOf(15, 24, 30, 45, 60) } ?: 24
        lyricRenderingQuality = runCatching {
            MeloXLyricsRenderingQuality.valueOf(
                MeloXSettingsPreferences.string(
                    app,
                    "lyrics_rendering_quality",
                    MeloXLyricsRenderingQuality.High.name,
                ),
            )
        }.getOrDefault(MeloXLyricsRenderingQuality.High)
        lyricRomanizationDisplayMode = annotationMode(app, "lyrics_romanization_display_mode", MeloXLyricAnnotationDisplayMode.FocusedLine)
        lyricTranslationDisplayMode = annotationMode(app, "lyrics_translation_display_mode", MeloXLyricAnnotationDisplayMode.AllLines)
        lyricFollowDelayMs = MeloXSettingsPreferences.int(app, "lyrics_follow_delay_ms", 3_000).coerceIn(1_000, 8_000)
        lyricFontScale = MeloXSettingsPreferences.float(app, "lyrics_font_scale", 1f).coerceIn(.8f, 1.25f)
        compactPingFangLyrics = MeloXSettingsPreferences.boolean(app, "lyrics_pingfang_compact", true)
        lyricFocusPosition = MeloXSettingsPreferences.float(app, "lyrics_focus_position", .25f).coerceIn(.05f, .8f)
        lyricFontWeight = runCatching {
            MeloXLyricsFontWeight.valueOf(MeloXSettingsPreferences.string(app, "lyrics_font_weight", MeloXLyricsFontWeight.Heavy.name))
        }.getOrDefault(MeloXLyricsFontWeight.Heavy)
        lyricLiftMode = runCatching {
            MeloXLyricsGroupingMode.valueOf(MeloXSettingsPreferences.string(app, "lyrics_lift_mode", MeloXLyricsGroupingMode.Character.name))
        }.getOrDefault(MeloXLyricsGroupingMode.Character)
        lyricLongToneDetectionMode = runCatching {
            MeloXLyricsGroupingMode.valueOf(MeloXSettingsPreferences.string(app, "lyrics_long_tone_detection", MeloXLyricsGroupingMode.Character.name))
        }.getOrDefault(MeloXLyricsGroupingMode.Character)
        lyricGlowLongTonesOnly = MeloXSettingsPreferences.boolean(app, "lyrics_glow_long_tones_only", true)
        lyricLongToneThresholdMs = MeloXSettingsPreferences.int(app, "lyrics_long_tone_threshold_ms", 950).coerceIn(300, 1_500)
        lyricSpacingScale = MeloXSettingsPreferences.float(app, "lyrics_spacing_scale", 1f).coerceIn(.7f, 1.5f)
        lyricBlurStrength = MeloXSettingsPreferences.float(app, "lyrics_blur_strength", 1f).coerceIn(0f, 1.5f)
        lyricDistanceBlurScale = MeloXSettingsPreferences.float(app, "lyrics_distance_blur_scale", 1.05f).coerceIn(0f, 1.5f)
        lyricHiddenInterfaceBlurScale = MeloXSettingsPreferences.float(app, "lyrics_hidden_blur_scale", .85f).coerceIn(0f, 1.5f)
        lyricDimAmount = MeloXSettingsPreferences.float(app, "lyrics_dim_amount", 1f).coerceIn(0f, 1f)
        lyricFocusScale = MeloXSettingsPreferences.float(app, "lyrics_focus_scale", 1.02f).coerceIn(1f, 1.08f)
        lyricInactiveOpacity = MeloXSettingsPreferences.float(app, "lyrics_inactive_opacity", .42f).coerceIn(.15f, .65f)
        lyricGlowStrength = MeloXSettingsPreferences.float(app, "lyrics_glow_strength", 1f).coerceIn(0f, 1.5f)
        // 0.8.0 实测：30% 封面混色会让「已唱字」看起来发灰而不是白，默认关闭。
        lyricSungCoverTint = MeloXSettingsPreferences.boolean(app, "lyrics_sung_cover_tint", false)
        lyricSmoothPosition = MeloXSettingsPreferences.boolean(app, "lyrics_smooth_position", true)
        // HDR 高光暂时砍掉（开关已从设置页移除），读取时一律回到 false。
        lyricHdrEffect = false
        lyricHdrStrength = MeloXSettingsPreferences.float(app, "lyrics_hdr_strength", .6f).coerceIn(0f, 1f)
        lyricGlowEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_glow_enabled", true)
        lyricLongToneStrength = MeloXSettingsPreferences.float(app, "lyrics_long_tone_strength", 1f).coerceIn(0f, 1.5f)
        lyricWordBounceEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_word_bounce_enabled", false)
        lyricHighlightGradientWidth = MeloXSettingsPreferences.float(app, "lyrics_highlight_gradient_width", .7f).coerceIn(.4f, 3f)
        lyricHighlightGradientReduction = MeloXSettingsPreferences.float(app, "lyrics_highlight_gradient_reduction", .65f).coerceIn(0f, 1f)
        lyricRomanizationFontScale = MeloXSettingsPreferences.float(app, "lyrics_romanization_font_scale", .65f).coerceIn(.5f, .8f)
        lyricRomanizationOpacity = MeloXSettingsPreferences.float(app, "lyrics_romanization_opacity", .9f).coerceIn(.4f, .9f)
        lyricTranslationFontScale = MeloXSettingsPreferences.float(app, "lyrics_translation_font_scale", .65f).coerceIn(.5f, .8f)
        lyricTranslationOpacity = MeloXSettingsPreferences.float(app, "lyrics_translation_opacity", .9f).coerceIn(.4f, .9f)
        lyricInterfaceAutoHideDelayMs = MeloXSettingsPreferences.int(app, "lyrics_interface_auto_hide_ms", 5_000).coerceIn(3_000, 15_000)
        lyricScrollHideThresholdDp = MeloXSettingsPreferences.int(app, "lyrics_scroll_hide_threshold_dp", 200).coerceIn(40, 240)
        lyricCascadeDelayMs = MeloXSettingsPreferences.float(app, "lyrics_cascade_delay_ms", 0f).coerceIn(0f, 100f)
        lyricCascadeDelayIncreaseMs = MeloXSettingsPreferences.float(app, "lyrics_cascade_delay_increase_ms", 0f).coerceIn(0f, 100f)
        lyricCascadeFollowingDelayMs = MeloXSettingsPreferences.float(app, "lyrics_cascade_following_delay_ms", 0f).coerceIn(0f, 200f)
        lyricCascadeCatchUpRatio = MeloXSettingsPreferences.float(app, "lyrics_cascade_catch_up_ratio", .97f).coerceIn(.5f, 1f)
        lyricCascadeChaseSpeedGradient = MeloXSettingsPreferences.float(app, "lyrics_cascade_chase_gradient", .70f).coerceIn(0f, 1f)
        lyricCascadeDurationMs = MeloXSettingsPreferences.float(app, "lyrics_cascade_duration_ms", 450f).coerceIn(200f, 1_200f)
        lyricMinimumScrollDurationMs = MeloXSettingsPreferences.float(app, "lyrics_snap_threshold_ms", 260f).coerceIn(50f, 500f)
        lyricCascadeBounceEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_cascade_bounce_enabled", true)
        lyricCascadeBounce = MeloXSettingsPreferences.float(app, "lyrics_cascade_bounce", .26f).coerceIn(0f, .8f)
        lyricCascadeBounceGradient = MeloXSettingsPreferences.float(app, "lyrics_cascade_bounce_gradient", .85f).coerceIn(0f, 1f)
        lyricScaleBounceEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_scale_bounce_enabled", true)
        // ★★ 2026-12-15（用户选 B · 对齐 meilox 曲线）：级联滑块语义已换（时长=T、
        //   延迟默认 0、回弹映射 ζ=1−bounce×0.2）⇒ 旧设备残留的旧数值一次性归一为新
        //   默认档（真机曾见 duration=1110/bounce=.52；1110 在新公式下焦点刚度只剩 39，
        //   比旧版还软）。只做一次，之后照常可调。
        val cascadePrefs = MeloXSettingsPreferences.rawPreferences(app)
        if (!cascadePrefs.getBoolean("lyrics_cascade_meilox_curve_v2", false)) {
            cascadePrefs.edit()
                .putFloat("lyrics_cascade_delay_ms", 0f)
                .putFloat("lyrics_cascade_delay_increase_ms", 0f)
                .putFloat("lyrics_cascade_following_delay_ms", 0f)
                .putFloat("lyrics_cascade_duration_ms", 450f)
                .putFloat("lyrics_cascade_bounce", .26f)
                .putBoolean("lyrics_cascade_meilox_curve_v2", true)
                .apply()
            lyricCascadeDelayMs = 0f
            lyricCascadeDelayIncreaseMs = 0f
            lyricCascadeFollowingDelayMs = 0f
            lyricCascadeDurationMs = 450f
            lyricCascadeBounce = .26f
        }
        lyricScaleBounce = MeloXSettingsPreferences.float(app, "lyrics_scale_bounce", .32f).coerceIn(0f, .5f)
        lyricScaleBounceDurationMs = MeloXSettingsPreferences.int(app, "lyrics_scale_bounce_duration_ms", 580).coerceIn(150, 800)
        lyricFocusColorLeadMs = MeloXSettingsPreferences.int(app, "lyrics_focus_color_lead_ms", 0).coerceIn(-300, 300)
        textPVStyle = runCatching {
            MeloXTextPVStyle.valueOf(MeloXSettingsPreferences.string(app, "lyrics_text_pv_style", MeloXTextPVStyle.BlueBold.name))
        }.getOrDefault(MeloXTextPVStyle.BlueBold)
        textPVMotionIntensity = MeloXSettingsPreferences.float(app, "lyrics_text_pv_motion_intensity", 1f)
            .coerceIn(0f, 2f)
        textPVAnimationSpeed = MeloXSettingsPreferences.float(
            app,
            "lyrics_text_pv_animation_speed",
            textPVStyle.referenceAnimationSpeed,
        ).coerceIn(0f, 4f)
        skylineEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_skyline_enabled", true)
        skylineShowSongInfo = MeloXSettingsPreferences.boolean(app, "lyrics_skyline_song_info", true)
        skylineKeepsScreenAwake = MeloXSettingsPreferences.boolean(app, "lyrics_skyline_keep_awake", true)
        skylineAmbientLines = MeloXSettingsPreferences.int(app, "lyrics_skyline_ambient_lines", 2).coerceIn(0, 4)
        skylineCurrentFontSize = MeloXSettingsPreferences.float(app, "lyrics_skyline_current_font_size", 54f).coerceIn(36f, 84f)
        skylineCurrentMaximumScale = MeloXSettingsPreferences.float(app, "lyrics_skyline_current_max_scale", 1.1f).coerceIn(1f, 1.2f)
        skylineNextFontSize = MeloXSettingsPreferences.float(app, "lyrics_skyline_next_font_size", 24f).coerceIn(14f, 44f)
        skylineCurrentSpacing = MeloXSettingsPreferences.float(app, "lyrics_skyline_current_spacing", 14f).coerceIn(4f, 36f)
        skylineCurrentWidth = MeloXSettingsPreferences.float(app, "lyrics_skyline_current_width", .64f).coerceIn(.4f, .82f)
        skylineNextOpacity = MeloXSettingsPreferences.float(app, "lyrics_skyline_next_opacity", .48f).coerceIn(.2f, .8f)
        skylineAmbientFontSize = MeloXSettingsPreferences.float(app, "lyrics_skyline_ambient_font_size", 44f).coerceIn(24f, 72f)
        skylineAmbientMaximumCharacters = MeloXSettingsPreferences.int(app, "lyrics_skyline_ambient_max_characters", 4).coerceIn(1, 4)
        skylineAmbientMaximumVisibleTexts = MeloXSettingsPreferences.int(app, "lyrics_skyline_ambient_max_visible", 16).coerceIn(4, 24)
        skylineAmbientOpacity = MeloXSettingsPreferences.float(app, "lyrics_skyline_ambient_opacity", 1f).coerceIn(.4f, 1.8f)
        skylineAmbientBlur = MeloXSettingsPreferences.float(app, "lyrics_skyline_ambient_blur", 1f).coerceIn(0f, 2f)
        skylineAmbientMaximumTilt = MeloXSettingsPreferences.float(app, "lyrics_skyline_ambient_max_tilt", 8f).coerceIn(0f, 20f)
        skylineAmbientDrift = MeloXSettingsPreferences.float(app, "lyrics_skyline_ambient_drift", 1f).coerceIn(0f, 2f)
        systemLyricsEnabled = MeloXSettingsPreferences.boolean(app, "system_lyrics_enabled", false)
        lyricNotificationsEnabled = MeloXSettingsPreferences.boolean(app, "lyrics_notifications_enabled", false)
        systemLyricTitleMode = runCatching {
            MeloXSystemLyricTitleMode.valueOf(
                MeloXSettingsPreferences.string(app, "system_lyrics_title_mode", MeloXSystemLyricTitleMode.LyricFirst.name),
            )
        }.getOrDefault(MeloXSystemLyricTitleMode.LyricFirst)
        lyricNotificationShowNextLine = MeloXSettingsPreferences.boolean(app, "lyrics_notification_next_line", false)
        lyricNotificationShowProgress = MeloXSettingsPreferences.boolean(app, "lyrics_notification_progress", true)
        lyricNotificationShowArtwork = MeloXSettingsPreferences.boolean(app, "lyrics_notification_artwork", true)
        lyricNotificationBackgroundOnly = MeloXSettingsPreferences.boolean(app, "lyrics_notification_background_only", false)
        lyricNotificationDismissWhenPaused = MeloXSettingsPreferences.boolean(app, "lyrics_notification_dismiss_paused", true)
        lyricNotificationTitleTemplate = MeloXSettingsPreferences.string(app, "lyrics_notification_title_template", "{lyric}")
        lyricNotificationSubtitleTemplate = MeloXSettingsPreferences.string(app, "lyrics_notification_subtitle_template", "{song} · {artist}")
        lyricNotificationFallback = MeloXSettingsPreferences.string(app, "lyrics_notification_fallback", "{song} · {artist}")
        floatingLyricsEnabled = MeloXSettingsPreferences.boolean(app, "floating_lyrics_enabled", false)
        floatingSecondaryMode = runCatching {
            MeloXSecondaryLyricMode.valueOf(
                MeloXSettingsPreferences.string(app, "floating_lyrics_secondary_mode", MeloXSecondaryLyricMode.Auto.name),
            )
        }.getOrDefault(MeloXSecondaryLyricMode.Auto)
        floatingFontSizeSp = MeloXSettingsPreferences.int(app, "floating_lyrics_font_size", 18).coerceIn(14, 28)
        floatingHighContrast = MeloXSettingsPreferences.boolean(app, "floating_lyrics_high_contrast", true)
        autoSyncWordLyricsEnabled = MeloXSettingsPreferences.boolean(app, "autosync_word_lyrics_enabled", false)
        homeTabEnabled = MeloXSettingsPreferences.boolean(app, "tab_home", true)
        homeQuickActionsEnabled = MeloXSettingsPreferences.boolean(app, "home_quick_actions", true)
        homePlaylistsEnabled = MeloXSettingsPreferences.boolean(app, "home_playlists", true)
        homeNewSongsEnabled = MeloXSettingsPreferences.boolean(app, "home_new_songs", true)
        homeSectionOrder = MeloXSettingsPreferences.string(app, "home_section_order", "QuickActions,Playlists,NewSongs")
            .split(',').filter { it in setOf("QuickActions", "Playlists", "NewSongs") }.distinct()
            .let { order -> (order + listOf("QuickActions", "Playlists", "NewSongs")).distinct() }
        exploreTabEnabled = MeloXSettingsPreferences.boolean(app, "tab_explore", true)
        libraryTabEnabled = MeloXSettingsPreferences.boolean(app, "tab_library", true)
        rememberLastTab = MeloXSettingsPreferences.boolean(app, "general_remember_tab", true)
        artworkTapLyrics = MeloXSettingsPreferences.boolean(app, "general_artwork_tap_lyrics", false)
        artworkSwipeTracks = MeloXSettingsPreferences.boolean(app, "general_artwork_swipe_tracks", false)
        disableAutomaticTabBarShrink = MeloXSettingsPreferences.boolean(app, "general_disable_auto_tabbar_shrink", false)
        tabOrder = MeloXSettingsPreferences.string(app, "tab_order", "Home,Explore,Library,Podcasts,Downloads,Cloud,Settings")
            .split(',').filter { it in setOf("Home", "Explore", "Library", "Podcasts", "Downloads", "Cloud", "Settings") }.distinct()
            .let { order -> (order + listOf("Home", "Explore", "Library", "Podcasts", "Downloads", "Cloud", "Settings")).distinct() }
        defaultTab = MeloXSettingsPreferences.string(app, "general_default_tab", "Home")
        rememberLibraryPage = MeloXSettingsPreferences.boolean(app, "library_remember_page", true)
        defaultLibraryPage = MeloXSettingsPreferences.string(app, "library_default_page", "Songs")
        downloadLyricsEnabled = MeloXSettingsPreferences.boolean(app, "download_lyrics", true)
        musicArea = MeloXSettingsPreferences.string(app, "music_area", "全部")
        showPlaylistPlayCount = MeloXSettingsPreferences.boolean(app, "content_playlist_play_count", true)
        showHighQualityPlaylists = MeloXSettingsPreferences.boolean(app, "content_high_quality_playlist", true)
        clipboardLinksEnabled = MeloXSettingsPreferences.boolean(app, "general_clipboard_links", true)
        hapticFeedbackEnabled = MeloXSettingsPreferences.boolean(app, "general_haptic_feedback", true)
        swipeFullAction = runCatching {
            MeloXSwipeFullAction.valueOf(
                MeloXSettingsPreferences.string(app, "general_swipe_full_action", MeloXSwipeFullAction.PlayNext.name),
            )
        }.getOrDefault(MeloXSwipeFullAction.PlayNext)
        previousRestartsAfterFiveSeconds = MeloXSettingsPreferences.boolean(app, "playback_previous_restarts", true)
        startsHeartModeOnLaunch = MeloXSettingsPreferences.boolean(app, "playback_heart_mode_on_launch", false)
        volumeControlMode = runCatching {
            MeloXVolumeControlMode.valueOf(MeloXSettingsPreferences.string(app, "playback_volume_mode", MeloXVolumeControlMode.System.name))
        }.getOrDefault(MeloXVolumeControlMode.System)
        showVolumeSlider = MeloXSettingsPreferences.boolean(app, "playback_show_volume_slider", true)
    }

    private fun annotationMode(
        context: Context,
        key: String,
        default: MeloXLyricAnnotationDisplayMode,
    ): MeloXLyricAnnotationDisplayMode = runCatching {
        MeloXLyricAnnotationDisplayMode.valueOf(
            MeloXSettingsPreferences.string(context, key, default.name),
        )
    }.getOrDefault(default)
}

object MeloXSettingsPreferences {
    private const val NAME = "melox_app_settings"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /**
     * Expose the raw [SharedPreferences] so callers can register an
     * [android.content.SharedPreferences.OnSharedPreferenceChangeListener] — e.g. the
     * floating-lyrics settings block restarts its overlay service when an appearance key
     * changes, and a listener (rather than passive re-read on recomposition) is the only
     * reliable trigger because slider writes don't recompose the parent composable.
     */
    fun rawPreferences(context: Context) = prefs(context)

    internal fun registerChangeListener(context: Context, listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).registerOnSharedPreferenceChangeListener(listener)

    internal fun unregisterChangeListener(context: Context, listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)

    fun initialize(context: Context) = MeloXSettingsRuntime.initialize(context)

    fun initializeCritical(context: Context) = MeloXSettingsRuntime.initializeCritical(context)

    fun boolean(context: Context, key: String, default: Boolean = false): Boolean =
        prefs(context).getBoolean(key, default)

    fun string(context: Context, key: String, default: String = ""): String =
        prefs(context).getString(key, default) ?: default

    fun int(context: Context, key: String, default: Int = 0): Int =
        prefs(context).getInt(key, default)

    /**
     * 读取 `player_transition_duration_ms`，并做**一次性**的旧默认迁移。
     *
     * ### ⚠⚠ 迁移史（三次**方向相反**，别搞混）
     * · **v1**（2026-10-03，**已废弃**）：默认 `360 → 240`，一次性标记键
     *   `..._migrated_v1`。当时口径是「对齐 Apple Music 参考 ~200ms」。
     * · **v2**（2026-10-06，**已废弃**）：确认 **240 只是测试期口径**，正式默认回到 **360**
     *   → 把老设备里残留的 240 纠正回 360，标记键 `..._migrated_v2`。
     * · **v3**（2026-10-29，**当前**）：用户拍板「以**最新版**的 **460ms** 为**中间标准值**，
     *   重新划分五个档位」⇒ 档位表重划为 `270/360/460/600/780`（460 居中），
     *   正式默认 `360 → 460`，标记键 `..._migrated_v3`。
     *   ⚠⚠ **必须用新键**：老设备的 v1 / v2 标记都已是 `true`，复用旧键会让纠正**永不执行**
     *     （正是「改了默认值但设备上没变」的经典坑）。
     *
     * ⚠⚠⚠ 为什么迁移必须落在**这个被两边共用的读取函数**上：
     *   设置页那项走 `selectedProvider = { playerTransitionDurationMs(context) }`
     *   （见 `SettingsScreen` 的「播放器展开/收回时长」），而运行时
     *   `MeloXSettingsRuntime.load()` 也调本函数 ⇒ 只有在这里迁移，
     *   「**显示 == 实际**」才成立。只在 `load()` 里迁 ⇒ 设置页仍显示旧值
     *   （历史报障原文：「**不要实际变，设置显示没变**」）。
     *
     * ⚠ v3 迁移是**无条件归一为 460**（不是「只把某个旧值改成 460」）：用户要的是
     *   「默认值**和设置显示**都回到 460」，而持久化值会盖住默认值，设备上还可能残留
     *   旧档位表里的 `240/300/360/600` ⇒ 只有无条件归一才能让设置页**立刻**显示 460。
     *   **只做一次**，之后 `270/360/460/600/780` 五档全部自由可调、正常持久化。
     *
     * ⚠⚠ **返回值一律吸附到合法档位**（`snapToNearest`）：下拉框按**值**匹配选中项，
     *   值不在档位集合里 ⇒ 选中项匹配不到 ⇒ **显示空白**。所以老设备残留的
     *   `240/300/600` 必须先吸附成 `270/360/600` 之一再返回。
     */
    fun playerTransitionDurationMs(context: Context): Int {
        val store = prefs(context)
        val migrated = store.getBoolean(KEY_PLAYER_TRANSITION_DURATION_MIGRATED_V3, false)
        if (!migrated) {
            // ⚠⚠ 2026-10-29（用户口径：「以**最新版**的 **460ms** 为**中间标准值**，
            //   重新划分五个档位」）：
            //   这是**档位表重划**（不只是默认值纠正），所以这里**无条件**归一到
            //   新默认档 460（= `MeloXPlayerTransitionDurationTier.Default.millis`），
            //   而不是「只把某个旧值改成 460」——
            //   · 用户要的是「**设置显示**也立刻是 460」，只改默认值 / 只挑某个旧值改
            //     都盖不住持久化值（设备上可能残留旧档位表的 240/300/360/600）；
            //   · **只做一次**（v3 标记），此后 270/360/460/600/780 五档全部自由可调、
            //     正常持久化，用户选什么就是什么。
            //   ⚠ 无存储值的新装设备走同一个分支 ⇒ 同样得到 460（正式默认）。
            val defaultMillis = MeloXPlayerTransitionDurationTier.Default.millis
            store.edit()
                .putInt(KEY_PLAYER_TRANSITION_DURATION_MS, defaultMillis)
                .putBoolean(KEY_PLAYER_TRANSITION_DURATION_MIGRATED_V3, true)
                .apply()
            return defaultMillis
        }
        val stored = store.getInt(
            KEY_PLAYER_TRANSITION_DURATION_MS,
            MeloXPlayerTransitionDurationTier.Default.millis,
        )
        // ⚠ 兜底：旧档位表的 240/300 在新表里**不存在** ⇒ 必须吸附，否则设置页显示空白。
        return MeloXPlayerTransitionDurationTier.snapToNearest(stored)
    }

    const val KEY_PLAYER_TRANSITION_DURATION_MS = "player_transition_duration_ms"

    /**
     * v3 一次性标记：「档位表重划（240/300/360/460/600 → 270/360/460/600/780）」+
     * 正式默认 `360 → 460`。
     *
     * ⚠ 用**独立键**（不复用 v1 / v2 的 `..._migrated_v1` / `_v2`）—— 老设备那些标记
     *   已为 true，复用会导致纠正永不执行。
     * ⚠ 也不能用「值等于某个旧档就算没选过」的判据单独做：那会让**用户手动选的那个档**
     *   每次读取都被拉回 460（该档位不可持久化）。所以照样只在首读时做一次。
     */
    private const val KEY_PLAYER_TRANSITION_DURATION_MIGRATED_V3 =
        "player_transition_duration_ms__migrated_v3"

    fun float(context: Context, key: String, default: Float = 0f): Float =
        prefs(context).getFloat(key, default)

    fun number(context: Context, key: String, default: Float = 0f): Float =
        when (val value = prefs(context).all[key]) {
            is Float -> value
            is Int -> value.toFloat()
            is Long -> value.toFloat()
            is Double -> value.toFloat()
            else -> default
        }

    fun long(context: Context, key: String, default: Long = 0L): Long =
        prefs(context).getLong(key, default)

    fun setLong(context: Context, key: String, value: Long) {
        prefs(context).edit().putLong(key, value).apply()
    }

    fun setBoolean(context: Context, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(key, value).apply()
        if (key == "lyrics_auto_select" && !value) {
            prefs(context).edit().putBoolean("experimental_lyric_strong_binding", false).apply()
            MeloXSettingsRuntime.lyricStrongBindingEnabled = false
            com.lladlam.melox.core.lyrics.LyricBindingStore.clear(context)
        }
        if (key == "experimental_lyric_strong_binding" && !value) {
            com.lladlam.melox.core.lyrics.LyricBindingStore.clear(context)
        }
        when (key) {
            "general_split_screen" -> MeloXSettingsRuntime.splitScreenEnabled = value
            "developer_performance_overlay" -> MeloXSettingsRuntime.performanceOverlayEnabled = value
            "feature_podcasts" -> MeloXSettingsRuntime.podcastsEnabled = value
            "feature_history" -> MeloXSettingsRuntime.listeningHistoryEnabled = value
            "feature_downloads" -> MeloXSettingsRuntime.downloadsEnabled = value
            "feature_cloud_music" -> MeloXSettingsRuntime.cloudMusicEnabled = value
            "placement_podcasts_home" -> MeloXSettingsRuntime.podcastsHomePlacement = value
            "placement_podcasts_tab" -> MeloXSettingsRuntime.podcastsTabPlacement = value
            "placement_podcasts_library" -> MeloXSettingsRuntime.podcastsLibraryPlacement = value
            "placement_downloads_home" -> MeloXSettingsRuntime.downloadsHomePlacement = value
            "placement_downloads_tab" -> MeloXSettingsRuntime.downloadsTabPlacement = value
            "placement_downloads_library" -> MeloXSettingsRuntime.downloadsLibraryPlacement = value
            "placement_cloud_home" -> MeloXSettingsRuntime.cloudHomePlacement = value
            "placement_cloud_tab" -> MeloXSettingsRuntime.cloudTabPlacement = value
            "placement_cloud_library" -> MeloXSettingsRuntime.cloudLibraryPlacement = value
            "player_flowing_backdrop" -> MeloXSettingsRuntime.flowingBackdropEnabled = value
            "player_artwork_motion" -> MeloXSettingsRuntime.artworkMotionEnabled = value
            "player_flowing_mix_boost" -> MeloXSettingsRuntime.flowingLightMixBoostEnabled = value
            // 关→开一次 = 清掉自动降级结果、重新开始判定（低端机的「后悔药」）。
            "player_flowing_animate" -> com.lladlam.melox.ui.player.MeloXBackdropMotion
                .setUserEnabled(value)
            "reduce_motion" -> MeloXSettingsRuntime.reduceMotion = value
            "general_recede_enabled" -> MeloXSettingsRuntime.recedeEnabled = value
            "player_background_isolation" -> MeloXSettingsRuntime.playerBackgroundIsolationEnabled = value
            "player_frosted_glass" -> MeloXSettingsRuntime.frostedGlassEnabled = value
            "bottom_bar_lock_dark_in_dark_mode" -> MeloXSettingsRuntime.bottomBarLockDarkInDarkMode = value
            "player_keep_screen_on" -> MeloXSettingsRuntime.keepScreenOn = value
            "lyrics_translation" -> MeloXSettingsRuntime.showLyricTranslation = value
            "lyrics_pingfang_compact" -> MeloXSettingsRuntime.compactPingFangLyrics = value
            "lyrics_auto_select" -> MeloXSettingsRuntime.automaticLyricSelectionEnabled = value
            "experimental_lyric_strong_binding" -> MeloXSettingsRuntime.lyricStrongBindingEnabled = value
            "lyrics_romanization" -> MeloXSettingsRuntime.showLyricRomanization = value
            "lyrics_word_by_word" -> MeloXSettingsRuntime.lyricWordByWordEnabled = value
            "lyrics_pseudo_timing" -> MeloXSettingsRuntime.lyricPseudoTimingEnabled = value
            "lyrics_qq_bracket_backing" -> MeloXSettingsRuntime.qqBracketBackingVocals = value
            "lyrics_tap_seek" -> MeloXSettingsRuntime.lyricTapSeekEnabled = value
            "lyrics_long_press_share" -> MeloXSettingsRuntime.lyricLongPressShareEnabled = value
            "lyrics_interlude_countdown" -> MeloXSettingsRuntime.lyricInterludeCountdownEnabled = value
            "lyrics_auto_follow" -> MeloXSettingsRuntime.lyricAutoFollowEnabled = value
            "lyrics_reduce_motion" -> MeloXSettingsRuntime.lyricReduceMotion = value
            "lyrics_glow_long_tones_only" -> MeloXSettingsRuntime.lyricGlowLongTonesOnly = value
            "lyrics_glow_enabled" -> MeloXSettingsRuntime.lyricGlowEnabled = value
            "lyrics_word_bounce_enabled" -> MeloXSettingsRuntime.lyricWordBounceEnabled = value
            "lyrics_cascade_bounce_enabled" -> MeloXSettingsRuntime.lyricCascadeBounceEnabled = value
            "lyrics_scale_bounce_enabled" -> MeloXSettingsRuntime.lyricScaleBounceEnabled = value
            "lyrics_advance_word_by_word" -> MeloXSettingsRuntime.lyricAdvanceAppliesToWordByWord = value
            "lyrics_skyline_enabled" -> MeloXSettingsRuntime.skylineEnabled = value
            "lyrics_skyline_song_info" -> MeloXSettingsRuntime.skylineShowSongInfo = value
            "lyrics_skyline_keep_awake" -> MeloXSettingsRuntime.skylineKeepsScreenAwake = value
            "system_lyrics_enabled" -> MeloXSettingsRuntime.systemLyricsEnabled = value
            "lyrics_notifications_enabled" -> MeloXSettingsRuntime.lyricNotificationsEnabled = value
            "lyrics_notification_next_line" -> MeloXSettingsRuntime.lyricNotificationShowNextLine = value
            "lyrics_notification_progress" -> MeloXSettingsRuntime.lyricNotificationShowProgress = value
            "lyrics_notification_artwork" -> MeloXSettingsRuntime.lyricNotificationShowArtwork = value
            "lyrics_notification_background_only" -> MeloXSettingsRuntime.lyricNotificationBackgroundOnly = value
            "lyrics_notification_dismiss_paused" -> MeloXSettingsRuntime.lyricNotificationDismissWhenPaused = value
            "floating_lyrics_enabled" -> MeloXSettingsRuntime.floatingLyricsEnabled = value
            "floating_lyrics_high_contrast" -> MeloXSettingsRuntime.floatingHighContrast = value
            "autosync_word_lyrics_enabled" -> MeloXSettingsRuntime.autoSyncWordLyricsEnabled = value
            "tab_home" -> MeloXSettingsRuntime.homeTabEnabled = value
            "home_quick_actions" -> MeloXSettingsRuntime.homeQuickActionsEnabled = value
            "home_playlists" -> MeloXSettingsRuntime.homePlaylistsEnabled = value
            "home_new_songs" -> MeloXSettingsRuntime.homeNewSongsEnabled = value
            "tab_explore" -> MeloXSettingsRuntime.exploreTabEnabled = value
            "tab_library" -> MeloXSettingsRuntime.libraryTabEnabled = value
            "general_remember_tab" -> MeloXSettingsRuntime.rememberLastTab = value
            "general_artwork_tap_lyrics" -> MeloXSettingsRuntime.artworkTapLyrics = value
            "general_artwork_swipe_tracks" -> MeloXSettingsRuntime.artworkSwipeTracks = value
            "general_disable_auto_tabbar_shrink" -> MeloXSettingsRuntime.disableAutomaticTabBarShrink = value
            "library_remember_page" -> MeloXSettingsRuntime.rememberLibraryPage = value
            "download_lyrics" -> MeloXSettingsRuntime.downloadLyricsEnabled = value
            "content_playlist_play_count" -> MeloXSettingsRuntime.showPlaylistPlayCount = value
            "content_high_quality_playlist" -> MeloXSettingsRuntime.showHighQualityPlaylists = value
            "general_clipboard_links" -> MeloXSettingsRuntime.clipboardLinksEnabled = value
            "general_haptic_feedback" -> MeloXSettingsRuntime.hapticFeedbackEnabled = value
            "playback_previous_restarts" -> MeloXSettingsRuntime.previousRestartsAfterFiveSeconds = value
            "playback_heart_mode_on_launch" -> MeloXSettingsRuntime.startsHeartModeOnLaunch = value
            "immersive_playback" -> MeloXSettingsRuntime.immersivePlaybackEnabled = value
            "bilibili_mv_cover" -> MeloXSettingsRuntime.bilibiliMvEnabled = value
            "bilibili_mv_unmetered_only" -> MeloXSettingsRuntime.bilibiliMvUnmeteredOnly = value
            "player_portrait_fullscreen_cover" -> MeloXSettingsRuntime.portraitFullscreenCoverEnabled = value
            "player_landscape_fullscreen_cover" -> MeloXSettingsRuntime.landscapeFullscreenCoverEnabled = value
            "player_show_quality_tip" -> MeloXSettingsRuntime.showPlayerQualityTip = value
            "playback_show_volume_slider" -> MeloXSettingsRuntime.showVolumeSlider = value
            "library_playlist_search_hidden" -> MeloXSettingsRuntime.playlistSearchBarHidden = value
            "library_playlist_show_artwork" -> MeloXSettingsRuntime.playlistShowArtwork = value

        }
    }

    fun setInt(context: Context, key: String, value: Int) {
        // ⚠ 时长档位：写盘前就**吸附到合法档位**（而非写原值、只在运行时吸附）——
        //   否则「持久化值」与「运行时值」会不一致，下一次冷启动读取时又会被吸附
        //   （值虽然一样，但写盘值非法 ⇒ 设置页下拉匹配不到 ⇒ 显示空白）。
        val effective = if (key == KEY_PLAYER_TRANSITION_DURATION_MS) {
            MeloXPlayerTransitionDurationTier.snapToNearest(value)
        } else {
            value
        }
        prefs(context).edit().putInt(key, effective).apply()
        when (key) {
            "lyrics_advance_ms" -> MeloXSettingsRuntime.lyricAdvanceMs = value.coerceIn(-5_000, 5_000)
            "lyrics_follow_delay_ms" -> MeloXSettingsRuntime.lyricFollowDelayMs = value.coerceIn(1_000, 8_000)
            "lyrics_refresh_rate" -> MeloXSettingsRuntime.lyricRefreshRate =
                value.takeIf { it in setOf(30, 60, 90, 120) } ?: 60
            "lyrics_background_frame_rate" -> MeloXSettingsRuntime.lyricBackgroundFrameRate =
                value.takeIf { it in setOf(15, 24, 30, 45, 60) } ?: 24
            // ⚠ 写盘值已在 `setInt` 入口**吸附到合法档位**（而非 `coerceIn`）：
            //   非法值 ⇒ 设置页下拉匹配不到选中项 ⇒ 显示**空白**。
            "player_transition_duration_ms" -> MeloXSettingsRuntime.playerTransitionDurationMs =
                effective
            "lyrics_long_tone_threshold_ms" -> MeloXSettingsRuntime.lyricLongToneThresholdMs = value.coerceIn(300, 1_500)
            "lyrics_interface_auto_hide_ms" -> MeloXSettingsRuntime.lyricInterfaceAutoHideDelayMs = value.coerceIn(3_000, 15_000)
            "lyrics_scroll_hide_threshold_dp" -> MeloXSettingsRuntime.lyricScrollHideThresholdDp = value.coerceIn(40, 240)
            "lyrics_scale_bounce_duration_ms" -> MeloXSettingsRuntime.lyricScaleBounceDurationMs = value.coerceIn(150, 800)
            "lyrics_focus_color_lead_ms" -> MeloXSettingsRuntime.lyricFocusColorLeadMs = value.coerceIn(-300, 300)
            "lyrics_skyline_ambient_lines" -> MeloXSettingsRuntime.skylineAmbientLines = value.coerceIn(0, 4)
            "lyrics_skyline_ambient_max_characters" -> MeloXSettingsRuntime.skylineAmbientMaximumCharacters = value.coerceIn(1, 4)
            "lyrics_skyline_ambient_max_visible" -> MeloXSettingsRuntime.skylineAmbientMaximumVisibleTexts = value.coerceIn(4, 24)
            "floating_lyrics_font_size" -> MeloXSettingsRuntime.floatingFontSizeSp = value.coerceIn(14, 28)
        }
    }

    /**
     * 写 Float 偏好。
     *
     * [sync] = true 时用 `commit()`（同步落盘）而不是 `apply()`。
     *
     * 🔴 2026-12-12（用户：「毛玻璃有时候的效果没有记忆，一退出，就重置了」）
     *   `apply()` 只是把改动排进异步队列，真正写盘在后台线程。OriginOS 这类系统
     *   会**直接杀进程**（不给 onStop 的 `QueuedWork.waitToFinish()` 收尾机会）⇒
     *   用户「调完滑杆马上退 App」那一次，队列还没落地就随进程一起没了 ⇒
     *   下次启动读到旧值 = 用户看到的「有时候记得、有时候重置」。
     *   ⇒ 材质相关的键（扩散度 / 材质档）必须**同步**写：一次几毫秒的 XML 落盘，
     *     只在松手/切档时发生，对交互没有任何可感影响，换来的是「退出也不丢」。
     */
    fun setFloat(context: Context, key: String, value: Float, sync: Boolean = false) {
        val editor = prefs(context).edit().putFloat(key, value)
        if (sync) editor.commit() else editor.apply()
        when (key) {
            "player_glass_diffusion" -> MeloXSettingsRuntime.glassDiffusion = value.coerceIn(0f, 1f)
            "lyrics_font_scale" -> MeloXSettingsRuntime.lyricFontScale = value.coerceIn(.8f, 1.25f)
            "lyrics_focus_position" -> MeloXSettingsRuntime.lyricFocusPosition = value.coerceIn(.05f, .8f)
            "lyrics_spacing_scale" -> MeloXSettingsRuntime.lyricSpacingScale = value.coerceIn(.7f, 1.5f)
            "lyrics_blur_strength" -> MeloXSettingsRuntime.lyricBlurStrength = value.coerceIn(0f, 1.5f)
            "lyrics_distance_blur_scale" -> MeloXSettingsRuntime.lyricDistanceBlurScale = value.coerceIn(0f, 1.5f)
            "lyrics_hidden_blur_scale" -> MeloXSettingsRuntime.lyricHiddenInterfaceBlurScale = value.coerceIn(0f, 1.5f)
            "lyrics_dim_amount" -> MeloXSettingsRuntime.lyricDimAmount = value.coerceIn(0f, 1f)
            "lyrics_focus_scale" -> MeloXSettingsRuntime.lyricFocusScale = value.coerceIn(1f, 1.08f)
            "lyrics_inactive_opacity" -> MeloXSettingsRuntime.lyricInactiveOpacity = value.coerceIn(.15f, .65f)
            "lyrics_glow_strength" -> MeloXSettingsRuntime.lyricGlowStrength = value.coerceIn(0f, 1.5f)
            "lyrics_sung_cover_tint" -> MeloXSettingsRuntime.lyricSungCoverTint = value > 0f
            "lyrics_smooth_position" -> MeloXSettingsRuntime.lyricSmoothPosition = value > 0f
            "lyrics_hdr_effect" -> MeloXSettingsRuntime.lyricHdrEffect = value > 0f
            "lyrics_hdr_strength" -> MeloXSettingsRuntime.lyricHdrStrength = value.coerceIn(0f, 1f)
            "lyrics_long_tone_strength" -> MeloXSettingsRuntime.lyricLongToneStrength = value.coerceIn(0f, 1.5f)
            "lyrics_highlight_gradient_width" -> MeloXSettingsRuntime.lyricHighlightGradientWidth = value.coerceIn(.4f, 3f)
            "lyrics_highlight_gradient_reduction" -> MeloXSettingsRuntime.lyricHighlightGradientReduction = value.coerceIn(0f, 1f)
            "lyrics_romanization_font_scale" -> MeloXSettingsRuntime.lyricRomanizationFontScale = value.coerceIn(.5f, .8f)
            "lyrics_romanization_opacity" -> MeloXSettingsRuntime.lyricRomanizationOpacity = value.coerceIn(.4f, .9f)
            "lyrics_translation_font_scale" -> MeloXSettingsRuntime.lyricTranslationFontScale = value.coerceIn(.5f, .8f)
            "lyrics_translation_opacity" -> MeloXSettingsRuntime.lyricTranslationOpacity = value.coerceIn(.4f, .9f)
            "lyrics_cascade_delay_ms" -> MeloXSettingsRuntime.lyricCascadeDelayMs = value.coerceIn(0f, 100f)
            "lyrics_cascade_delay_increase_ms" -> MeloXSettingsRuntime.lyricCascadeDelayIncreaseMs = value.coerceIn(0f, 100f)
            "lyrics_cascade_following_delay_ms" -> MeloXSettingsRuntime.lyricCascadeFollowingDelayMs = value.coerceIn(0f, 200f)
            "lyrics_cascade_catch_up_ratio" -> MeloXSettingsRuntime.lyricCascadeCatchUpRatio = value.coerceIn(.5f, 1f)
            "lyrics_cascade_chase_gradient" -> MeloXSettingsRuntime.lyricCascadeChaseSpeedGradient = value.coerceIn(0f, 1f)
            "lyrics_cascade_duration_ms" -> MeloXSettingsRuntime.lyricCascadeDurationMs = value.coerceIn(200f, 1_200f)
            "lyrics_snap_threshold_ms" -> MeloXSettingsRuntime.lyricMinimumScrollDurationMs = value.coerceIn(50f, 500f)
            "lyrics_cascade_bounce" -> MeloXSettingsRuntime.lyricCascadeBounce = value.coerceIn(0f, .8f)
            "lyrics_cascade_bounce_gradient" -> MeloXSettingsRuntime.lyricCascadeBounceGradient = value.coerceIn(0f, 1f)
            "lyrics_scale_bounce" -> MeloXSettingsRuntime.lyricScaleBounce = value.coerceIn(0f, .5f)
            "lyrics_skyline_current_font_size" -> MeloXSettingsRuntime.skylineCurrentFontSize = value.coerceIn(36f, 84f)
            "lyrics_skyline_current_max_scale" -> MeloXSettingsRuntime.skylineCurrentMaximumScale = value.coerceIn(1f, 1.2f)
            "lyrics_skyline_next_font_size" -> MeloXSettingsRuntime.skylineNextFontSize = value.coerceIn(14f, 44f)
            "lyrics_skyline_current_spacing" -> MeloXSettingsRuntime.skylineCurrentSpacing = value.coerceIn(4f, 36f)
            "lyrics_skyline_current_width" -> MeloXSettingsRuntime.skylineCurrentWidth = value.coerceIn(.4f, .82f)
            "lyrics_skyline_next_opacity" -> MeloXSettingsRuntime.skylineNextOpacity = value.coerceIn(.2f, .8f)
            "lyrics_skyline_ambient_font_size" -> MeloXSettingsRuntime.skylineAmbientFontSize = value.coerceIn(24f, 72f)
            "lyrics_skyline_ambient_opacity" -> MeloXSettingsRuntime.skylineAmbientOpacity = value.coerceIn(.4f, 1.8f)
            "lyrics_skyline_ambient_blur" -> MeloXSettingsRuntime.skylineAmbientBlur = value.coerceIn(0f, 2f)
            "lyrics_skyline_ambient_max_tilt" -> MeloXSettingsRuntime.skylineAmbientMaximumTilt = value.coerceIn(0f, 20f)
            "lyrics_skyline_ambient_drift" -> MeloXSettingsRuntime.skylineAmbientDrift = value.coerceIn(0f, 2f)
            "lyrics_text_pv_motion_intensity" -> MeloXSettingsRuntime.textPVMotionIntensity = value.coerceIn(0f, 2f)
            "lyrics_text_pv_animation_speed" -> MeloXSettingsRuntime.textPVAnimationSpeed = value.coerceIn(0f, 4f)
            "player_flowing_speed" -> MeloXSettingsRuntime.flowingLightSpeed = value.coerceIn(.25f, 2f)
            "player_flowing_saturation" -> MeloXSettingsRuntime.flowingLightSaturation = value.coerceIn(0f, 2f)
            "player_flowing_brightness" -> MeloXSettingsRuntime.flowingLightBrightness = value.coerceIn(.4f, 1.6f)
        }
    }

    /**
     * 写「底栏 / 迷你栏材质」。
     *
     * ★ 2026-12-12（材质二级页，A 方案 —— 用户拍板）：
     *   材质档与「其它玻璃面板」的毛玻璃开关**合并语义**：
     *   · 选液态玻璃（Ios27）⇒ `player_frosted_glass = false`，全 App 面板回液态；
     *   · 选毛玻璃（Frosted）⇒ `player_frosted_glass = true`，滑杆 / 浮层 / 列表卡
     *     / 迷你栏等其它玻璃面板一起走毛玻璃。
     *   ⇒ 不会再出现「底栏毛玻璃、别处液态」的混搭，符合用户「删掉那个独立开关」的口径。
     *
     * ⚠ 历史（2026-11-11）：此前两者是**独立**作用域，注释明确「不联动」。
     *   2026-12-12 用户要求把两个开关删掉、收进材质二级页 ⇒ 合并（A 方案）。
     */
    fun setBottomBarMaterial(context: Context, material: MeloXBottomBarMaterial) {
        val frosted = material.material != MeloXBottomBarMaterial.Ios27
        // 🔴 2026-12-12（用户：「毛玻璃有时候的效果没有记忆，一退出，就重置了」）
        //   两个键**必须原子 + 同步**写：
        //   · 原子：原来是 `setString` + `setBoolean` 两次独立 `apply()`，进程被杀可能
        //     只落地一半 ⇒ `bottom_bar_material=Frosted` 但 `player_frosted_glass=false`
        //     ⇒ 底栏毛玻璃、其它面板液态，或者反过来（正是「有时候」的那种不确定观感）。
        //   · 同步：`apply()` 的异步队列会被 OriginOS 杀进程清掉 ⇒ 退出即回液态档。
        prefs(context).edit()
            .putString("bottom_bar_material", material.name)
            .putBoolean("player_frosted_glass", frosted)
            .commit()
        MeloXSettingsRuntime.bottomBarMaterial = material
        MeloXSettingsRuntime.frostedGlassEnabled = frosted
    }

    /**
     * 写「顶栏玻璃带的模糊形态」。
     *
     * ⚠ 同步 `commit()`：与材质档同一条教训 —— OriginOS 会直接杀进程，`apply()`
     *   的异步队列跟着没了 ⇒ 用户「切完选项马上退 App」那一次读回旧值。
     *   这个写入只在点分段控件时发生一次，几毫秒落盘，交互上无感。
     */
    fun setTopBlurStyle(context: Context, style: MeloXTopBlurStyle) {
        prefs(context).edit().putString("top_blur_style", style.name).commit()
        MeloXSettingsRuntime.topBlurStyle = style
    }

    fun setString(context: Context, key: String, value: String) {
        prefs(context).edit().putString(key, value).apply()
        when (key) {
            "bottom_bar_material" -> MeloXSettingsRuntime.bottomBarMaterial = runCatching {
                MeloXBottomBarMaterial.valueOf(value)
            }.getOrDefault(MeloXBottomBarMaterial.Ios27)
            "top_blur_style" -> MeloXSettingsRuntime.topBlurStyle = runCatching {
                MeloXTopBlurStyle.valueOf(value)
            }.getOrDefault(MeloXTopBlurStyle.Progressive)
            "general_split_navigation_position" -> MeloXSettingsRuntime.splitNavigationPosition = MeloXSplitChromePosition.fromPreference(value)
            "general_split_mini_player_position" -> MeloXSettingsRuntime.splitMiniPlayerPosition = MeloXSplitChromePosition.fromPreference(value)
            "theme_accent" -> MeloXSettingsRuntime.accentHex = value
            "theme_mode" -> MeloXSettingsRuntime.themeMode = runCatching {
                MeloXThemeMode.valueOf(value)
            }.getOrDefault(MeloXThemeMode.System)
            "page_appearance" -> MeloXSettingsRuntime.pageAppearance = runCatching {
                MeloXPageAppearance.valueOf(value)
            }.getOrDefault(MeloXPageAppearance.MeloX)
            "music_area" -> MeloXSettingsRuntime.musicArea = value
            "tab_order" -> MeloXSettingsRuntime.tabOrder = value.split(',')
                .filter { it in setOf("Home", "Explore", "Library", "Podcasts", "Downloads", "Cloud", "Settings") }.distinct()
                .let { order -> (order + listOf("Home", "Explore", "Library", "Podcasts", "Downloads", "Cloud", "Settings")).distinct() }
            "home_section_order" -> MeloXSettingsRuntime.homeSectionOrder = value.split(',')
                .filter { it in setOf("QuickActions", "Playlists", "NewSongs") }.distinct()
                .let { order -> (order + listOf("QuickActions", "Playlists", "NewSongs")).distinct() }
            "general_default_tab" -> MeloXSettingsRuntime.defaultTab = value
            "system_font_scope" -> MeloXSettingsRuntime.systemFontScope = value
            "general_swipe_full_action" -> MeloXSettingsRuntime.swipeFullAction = runCatching {
                MeloXSwipeFullAction.valueOf(value)
            }.getOrDefault(MeloXSwipeFullAction.PlayNext)
            "library_default_page" -> MeloXSettingsRuntime.defaultLibraryPage = value
            "lyrics_romanization_display_mode" -> MeloXSettingsRuntime.lyricRomanizationDisplayMode = runCatching {
                MeloXLyricAnnotationDisplayMode.valueOf(value)
            }.getOrDefault(MeloXLyricAnnotationDisplayMode.FocusedLine)
            "lyrics_translation_display_mode" -> MeloXSettingsRuntime.lyricTranslationDisplayMode = runCatching {
                MeloXLyricAnnotationDisplayMode.valueOf(value)
            }.getOrDefault(MeloXLyricAnnotationDisplayMode.AllLines)
            "lyrics_rendering_quality" -> MeloXSettingsRuntime.lyricRenderingQuality = runCatching {
                MeloXLyricsRenderingQuality.valueOf(value)
            }.getOrDefault(MeloXLyricsRenderingQuality.High)
            "lyric_language" -> MeloXSettingsRuntime.lyricLanguage = value
            "player_background_mode" -> {
                MeloXSettingsRuntime.playerBackgroundMode = runCatching {
                    MeloXPlayerBackgroundMode.valueOf(value)
                }.getOrDefault(MeloXPlayerBackgroundMode.FlowingLight)
                MeloXSettingsRuntime.flowingBackdropEnabled =
                    MeloXSettingsRuntime.playerBackgroundMode.usesFlowingBackdrop
            }
            "player_custom_background_path" -> MeloXSettingsRuntime.customBackgroundPath =
                value.takeIf { it.isNotBlank() }
            "player_shell" -> MeloXSettingsRuntime.playerShell = runCatching {
                MeloXPlayerShell.valueOf(value)
            }.getOrDefault(MeloXPlayerShell.AppleMusic)
            "lyrics_text_pv_style" -> {
                MeloXSettingsRuntime.textPVStyle = runCatching {
                    MeloXTextPVStyle.valueOf(value)
                }.getOrDefault(MeloXTextPVStyle.BlueBold)
                setFloat(
                    context,
                    "lyrics_text_pv_animation_speed",
                    MeloXSettingsRuntime.textPVStyle.referenceAnimationSpeed,
                )
            }
            "lyrics_font_weight" -> MeloXSettingsRuntime.lyricFontWeight = runCatching {
                MeloXLyricsFontWeight.valueOf(value)
            }.getOrDefault(MeloXLyricsFontWeight.Heavy)
            "lyrics_lift_mode" -> MeloXSettingsRuntime.lyricLiftMode = runCatching {
                MeloXLyricsGroupingMode.valueOf(value)
            }.getOrDefault(MeloXLyricsGroupingMode.Character)
            "lyrics_long_tone_detection" -> MeloXSettingsRuntime.lyricLongToneDetectionMode = runCatching {
                MeloXLyricsGroupingMode.valueOf(value)
            }.getOrDefault(MeloXLyricsGroupingMode.Character)
            "system_lyrics_title_mode" -> MeloXSettingsRuntime.systemLyricTitleMode = runCatching {
                MeloXSystemLyricTitleMode.valueOf(value)
            }.getOrDefault(MeloXSystemLyricTitleMode.LyricFirst)
            "lyrics_notification_title_template" -> MeloXSettingsRuntime.lyricNotificationTitleTemplate = value
            "lyrics_notification_subtitle_template" -> MeloXSettingsRuntime.lyricNotificationSubtitleTemplate = value
            "lyrics_notification_fallback" -> MeloXSettingsRuntime.lyricNotificationFallback = value
            "floating_lyrics_secondary_mode" -> MeloXSettingsRuntime.floatingSecondaryMode = runCatching {
                MeloXSecondaryLyricMode.valueOf(value)
            }.getOrDefault(MeloXSecondaryLyricMode.Auto)
            "playback_volume_mode" -> MeloXSettingsRuntime.volumeControlMode = runCatching {
                MeloXVolumeControlMode.valueOf(value)
            }.getOrDefault(MeloXVolumeControlMode.System)
            "player_screen_awake_mode" -> MeloXSettingsRuntime.screenAwakeMode = runCatching {
                MeloXScreenAwakeMode.valueOf(value)
            }.getOrDefault(MeloXScreenAwakeMode.Disabled)
        }
    }

    fun reset(context: Context) {
        prefs(context).edit().clear().apply()
        MeloXSettingsRuntime.initialize(context, force = true)
    }

    fun resetRecommendedPlayerSettings(context: Context) {
        prefs(context).edit()
            .remove("player_background_mode")
            .remove("player_shell")
            .remove("player_flowing_backdrop")
            .remove("player_artwork_motion")
            .remove("player_background_isolation")
            .remove("player_frosted_glass")
            .remove(KEY_PLAYER_TRANSITION_DURATION_MS)
            // ⚠ 2026-10-06：连**迁移标记**一起清掉，否则「恢复默认」后标记仍在
            //   ⇒ 迁移逻辑不再跑。清掉后下次读取走首读分支 ⇒ 回到**正式默认**。
            //   ⚠ 当前生效的是 **v3** 标记（档位表重划 270/360/460/600/780，
            //     默认 460）；v2 标记已废弃，一并清掉以免残留。
            .remove(KEY_PLAYER_TRANSITION_DURATION_MIGRATED_V3)
            .remove("page_appearance")
            .remove("lyrics_style")
            .remove("lyrics_rendering_quality")
            .remove("lyrics_text_pv_style")
            .remove("lyrics_text_pv_motion_intensity")
            .remove("lyrics_text_pv_animation_speed")
            .apply()
        MeloXPlaybackModePreferences.reset(context)
        MeloXSettingsRuntime.initialize(context.applicationContext, force = true)
    }
}
