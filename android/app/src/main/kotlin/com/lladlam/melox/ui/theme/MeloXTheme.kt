package com.lladlam.melox.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import androidx.compose.ui.platform.LocalConfiguration
import com.lladlam.melox.ui.glass.MeloXGlasmioPageBackdropHost
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lladlam.melox.ui.player.MeloSmoothCornerShape
import com.lladlam.melox.R
import com.lladlam.melox.core.remoteconfig.MeloXHotStyles
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.settings.MeloXThemeMode
import com.lladlam.melox.ui.glass.MeloXTypography as GlassTypography

import androidx.core.view.WindowCompat

// ⚠ 2026-09-25：由 `private` 放开到 `internal` —— 底部 chrome 需要在**这两套真实
//   配色**之间插值（`lerpColorScheme`），而不是再造一组近似色。
internal val LightColors = lightColorScheme(
    primary = Color(0xFF007AFF),
    error = Color(0xFFFF3B30),
    background = Color(0xFFF7F7FA),
    surface = Color(0xFFFDFDFE),
    onPrimary = Color.White,
    onBackground = Color(0xFF17171A),
    onSurface = Color(0xFF17171A),
    surfaceVariant = Color(0xFFE9E9EE),
    onSurfaceVariant = Color(0xFF5D5D66),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF0A84FF),
    error = Color(0xFFFF453A),
    background = Color.Black,
    surface = Color(0xFF151518),
    onPrimary = Color.White,
    onBackground = Color(0xFFF5F5F7),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF252529),
    onSurfaceVariant = Color(0xFFB8B8C0),
)

// SF Pro cannot be redistributed in an Android app. Use Android's licensed
// system sans family as one app-wide typeface, including its CJK fallbacks,
// while retaining MeloX's iOS-derived sizes, weights, and line heights.
private val MeloXTypography = Typography().let { base ->
    // System family is the global default; the optional PingFangSC family is applied
    // through [LocalMeloXFontFamily] once the user provisions it.
    val family = androidx.compose.ui.text.font.FontFamily.Default
    Typography(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family),
        headlineLarge = GlassTypography.largeTitle,
        headlineMedium = GlassTypography.title2,
        headlineSmall = GlassTypography.headline,
        bodyLarge = GlassTypography.body,
        bodyMedium = GlassTypography.subheadline,
        bodySmall = GlassTypography.caption,
    )
}

private val MeloXShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/**
 * In-app MeloX brand logo（`ic_launcher_foreground`）——唯一来源，让所有 logo
 * （欢迎页 / 闪屏 / 播放页占位）都是同一个「应用图标风格」圆角矩形。
 *
 * ⚠⚠ 2026-10-25 修正：PNG 本体是 432×432，**可见红块只占中心 288×288**（四周各 72px
 * 透明边距 = 自适应图标前景的标准留白，像素实测）。所以 `Modifier.size(X).clip(shape)`
 * 裁的是**盒子**的角 —— 红块缩在中心 2/3 里，**根本碰不到裁切**，看上去仍是直角
 * （上一版就是这么失效的：源码改了、APK 也装了，视觉上什么都没变）。
 *
 * ⇒ 正确做法：整图仍按盒子大小画，但把**内容盒**（盒子的 2/3）拿出来裁圆角 ——
 * 内容被放大到贴满内容盒，clip 才真正裁到红块的直角。logo 的显示尺寸不变。
 */

/** PNG 可见内容占其边长的比例（288/432 = 2/3）。 */
private const val MeloXBrandLogoContentFraction = 288f / 432f

/**
 * 内容盒的圆角：用项目统一的**平滑圆角**（Lamé 超椭圆、连续曲率）替代正圆弧。
 *
 * 正圆弧的曲率在切点从 1/R 跳到 0（G2 不连续），肉眼读成「直线突然拐」的硬边；
 * 超椭圆 n=2.5 的切点曲率连续 → 0，过渡是「长出来」的，跟系统圆角/播放页外壳一致的手感。
 * 半径按可见边长的 **20%** 给（比旧版 25% 收敛，圆角不再过大），任何尺寸下比例一致。
 * `MeloSmoothCornerShape` 内部做了尺寸补偿，可见外切深 = 同半径正圆弧，所以 20% 即
 * 等价于一个 20% 的 `RoundedCornerShape` 的观感尺寸。
 */
internal val MeloXBrandLogoShape: Shape = object : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radiusPx = 0.20f * size.width.coerceAtMost(size.height)
        return MeloSmoothCornerShape(radiusPx).createOutline(size, layoutDirection, density)
    }
}

@Composable
internal fun MeloXBrandLogo(boxSize: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(boxSize), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(boxSize * MeloXBrandLogoContentFraction)
                .clip(MeloXBrandLogoShape),
            contentAlignment = Alignment.Center,
        ) {
            // 整图放大到 boxSize（= 内容盒的 1.5 倍）居中，内容正好贴满内容盒。
            // ⚠ 必须 requiredSize：`size()` 会被内容盒的约束压回 69.33dp（红块又缩回
            //   中心 2/3，等于没修）；requiredSize 才让整图真正溢出、由 clip 裁出圆角。
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.requiredSize(boxSize),
            )
        }
    }
}

@Composable
fun MeloXTheme(
    darkTheme: Boolean = when (MeloXSettingsRuntime.themeMode) {
        MeloXThemeMode.System -> isSystemInDarkTheme()
        MeloXThemeMode.Light -> false
        MeloXThemeMode.Dark -> true
    },
    content: @Composable () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val view = LocalView.current
    val fontFamily = rememberMeloXFontFamily(context)
    val hotColors by MeloXHotStyles.colors.collectAsState()
    val baseScheme = if (darkTheme) DarkColors else LightColors
    val customAccent = parseMeloXAccent(MeloXSettingsRuntime.accentHex)
    val colorScheme = remember(baseScheme, hotColors, darkTheme, customAccent) {
        val scheme = baseScheme.withHotOverrides(hotColors, darkTheme)
        if (customAccent == null) scheme else {
            val primary = accessibleMeloXAccent(customAccent, scheme.surface)
            scheme.copy(primary = primary, onPrimary = if (primary.luminance() > .179f) Color.Black else Color.White)
        }
    }
    SideEffect {
        context.findActivity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }
    }
    // 🔴🔴🔴 2026-11-26 02:2x（对齐 meilox — 研究实证的根修）：
    //   melox **从未在根部 provide `LocalGlassColors`**（全项目仅 7 处局部 provide，
    //   见 SettingsScreen / SongActionsOverlay / OfficialChrome / GlasmioGlass /
    //   PlaybackTitleMenu / QuickMenu / MeiloxMiniPlayer）。
    //   而 glasmio 库该 local 的默认值恰是**浅色**：
    //     `isDark=false, container=Color.White, content=Color.Black, groupedBackground=0xFFF2F2F7`
    //   ⇒ 任何没落在那 7 个局部作用域内的玻璃消费者（**迷你栏玻璃、PlayerTransitionGlass**）
    //     永远按浅色渲染 ⇒ 用户实测「底栏会随主题切深色、迷你栏不会」。
    //
    //   对应 meilox 的做法：`MainActivity.kt:629-632 / 653-662`
    //     `LocalGlassColors provides defaultGlassColors(effectiveDark, primary)`
    //   ⇒ 这里在主题根上同步，`darkTheme` 一变全 App 玻璃跟着切。
    CompositionLocalProvider(
        LocalMeloXFontFamily provides fontFamily,
        io.github.neoruaa.glasmio.core.LocalGlassColors provides
            io.github.neoruaa.glasmio.core.defaultGlassColors(darkTheme, baseScheme.primary),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MeloXTypography.copyWithFamily(fontFamily),
            shapes = MeloXShapes,
        ) {
            // ⚠ 录制层必须在 Surface **外面**：Surface 自己画页面底色，
            //   Box 若包在 Surface 内容里，录到的画面在无内容处是透明的，
            //   玻璃采样出来就是「一片空」。这里让 Surface 整个成为被录制的子节点。
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MeloXGlasmioPageBackdropHost {
                    MeloXPageSurface(content)
                }
            } else {
                MeloXPageSurface(content)
            }
        }
    }
}

@Composable
private fun MeloXPageSurface(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        content = content,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Typography.copyWithFamily(family: FontFamily): Typography = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

/**
 * Returns the app's effective appearance rather than the device appearance.
 * Custom glass surfaces must follow an explicit Light/Dark override too.
 */
@Composable
fun isMeloXDarkTheme(): Boolean =
    MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * **App 主题**的深浅（设置里的 浅色 / 深色 / 跟随系统），与当前页面套的那层 scheme 无关。
 *
 * 🔴 2026-12-16（用户：「统一一下那些返回键和相关图标的颜色，浅色模式是黑色，深色模式是浅色」）：
 *   歌单 / 专辑 / 艺人详情页会在页面内按**封面取色**再套一层 `MeloXTheme`
 *   （`palette.prefersDarkAppearance`）⇒ 浅色主题 + 深封面时，页面里的
 *   `MaterialTheme.colorScheme.onSurface` / [isMeloXDarkTheme] 都已经是「深」，
 *   返回键与相关图标永远是白的 —— 用户报的正是这个。
 *   顶栏图标要用**App 级**判据，不能用页面级 scheme。
 *   ⚠ 与 `Activity.prepareMeloXPageWindow` 同一口径（ThemeMode 覆盖 + 系统 uiMode）。
 */
@Composable
fun meloXAppAppearanceIsDark(): Boolean {
    val systemDark = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    return when (MeloXSettingsRuntime.themeMode) {
        MeloXThemeMode.Dark -> true
        MeloXThemeMode.Light -> false
        MeloXThemeMode.System -> systemDark
    }
}

/**
 * 让状态栏图标跟随**页面**深浅，而不是系统主题。
 *
 * 🔴 2026-12-14（用户：「按钮里的图标颜色要统一好，分深浅色模式，不要同时出现黑和白」）：
 *   根部的 [MeloXTheme] 只在 `darkTheme` 变化时设一次 `isAppearanceLightStatusBars`
 *   （跟**系统主题**）。但详情页（歌单 / 专辑 / 艺人）的底色来自封面取色，跟系统主题
 *   是两件独立的事 —— 浅色主题 + 深色封面时，顶栏已经是深色、圆钮已经转白，状态栏
 *   却还是黑图标 ⇒ 一条深色带上「黑（状态栏）+ 白（圆钮）」并存，时间/电量基本看不清。
 *
 * 用法：在详情页根部调一次，传页面自己的深浅。离开页面时**自动还原**成进入前的值，
 * 所以不会把白图标带回家首页。
 *
 * @param prefersDarkAppearance 深色页面 ⇒ 状态栏图标转白。
 */
@Composable
fun MeloXPageStatusBarIcons(prefersDarkAppearance: Boolean) {
    val view = LocalView.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val window = remember(context) { context.findActivity()?.window } ?: return
    DisposableEffect(window, view, prefersDarkAppearance) {
        val controller = WindowCompat.getInsetsController(window, view)
        val previous = controller.isAppearanceLightStatusBars
        controller.isAppearanceLightStatusBars = !prefersDarkAppearance
        onDispose { controller.isAppearanceLightStatusBars = previous }
    }
}
