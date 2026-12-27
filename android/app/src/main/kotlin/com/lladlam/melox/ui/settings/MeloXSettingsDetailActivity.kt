package com.lladlam.melox.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lladlam.melox.core.account.rememberNeteaseSessionStore
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.ui.MeloXPageHost
import com.lladlam.melox.ui.finishMeloXPage
import com.lladlam.melox.ui.glass.LocalMeloXBackdrop
import com.lladlam.melox.ui.glass.glasmio.LocalGlasmioBackdrop
import com.lladlam.melox.ui.prepareMeloXPageWindow
import com.lladlam.melox.ui.startMeloXPage
import com.lladlam.melox.ui.theme.MeloXTheme
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop as glasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition as glasmioTrackBackdropPosition

/**
 * **设置详情页 —— 一个真实 Activity。**
 *
 * ### 为什么是 Activity 而不是应用内覆盖层（2026-10-02 重构）
 * 用户点名要 Orange（`com.baron.orange`）设置页那种 push/pop 手感：顺滑、可连续打断、
 * 带系统屏幕圆角、支持预测式返回。逆向那份 APK 后确认那套手感是**零 App 代码的系统
 * Activity 转场**（全包没有 `res/anim*`、没有 `overrideActivityTransition`、主题也没覆盖
 * `windowAnimationStyle`）—— 也就是 WindowManager 在驱动窗口的位置与速度。
 *
 * 原来这里是 `SettingsScreen` 里的一个覆盖层（`MeloXInterruptiblePage` + `AnimatedContent`
 * 弹簧位移 + `meloXPageRecede` 让列表页左移 1/3 + 自研 `PredictiveBackHandler`）。那套写法
 * 结构性地做不到「零顿挫」：Compose 动画挂在组合/绘制帧上，被打断时位置与速度不能双连续。
 * 改成独立 Activity 后，推入 / 退回 / 打断 / 预测式返回**全部**由平台负责。
 *
 * ### 约定
 * - 主题走 `Theme.MeloX.Page`（**不透明**窗口）—— 半透明窗口在系统里拿不到那套原生转场。
 * - **不要**给这里加 `overridePendingTransition` / `ActivityOptions.makeCustomAnimation`，
 *   也不要在主题里加 `windowAnimationStyle`。
 * - `prepareMeloXPageWindow()` 必须在 `setContent` 之前：它按 App 真实配色设窗口底色，
 *   避免转场第一帧闪一次错色。
 *
 * @see com.lladlam.melox.ui.MeloXPageHost
 * @see com.lladlam.melox.ui.startMeloXPage
 */
class MeloXSettingsDetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val route = intent.getStringExtra(EXTRA_ROUTE)
            ?.let { name -> SettingsRoute.entries.firstOrNull { it.name == name } }
            ?: run { finish(); return }
        enableEdgeToEdge()
        prepareMeloXPageWindow()
        setContent {
            MeloXPageHost {
                MeloXTheme {
                    // ⚠ 玻璃背板（2026-10-08 修复）：这里也是**独立 compose 树**，与
                    //   MeloXNeteaseLoginActivity 同构 —— 之前没人 provide
                    //   `LocalMeloXBackdrop` ⇒ 子页里所有 `MeloXGlassToggle` /
                    //   玻璃控件经 `meloXGlassBackdrop()` 拿到 null，全部走
                    //   无玻璃 else 分支 ⇒ 长按永远没有液态效果（真机探针实证）。
                    //   模式对齐 NeteaseLogin：稳定源层（纯背景色）+ provider 包裹内容。
                    val pageBackdrop = rememberLayerBackdrop()
                    // ★ 2026-11-11：另建一份 **Glasmio 自己的**背板并 provide。
                    //   段控（`GlasmioSegmentedControl`）在「按下」时打开折射去采样背板，
                    //   拿不到真实录制就会采到纯黑（浅色模式长按整段发黑的根因）。
                    //   ⚠ Glasmio 的 Backdrop 与 kyant0 的不是同一份实现（拿不到
                    //     `BackdropEffectScopeImpl` 会静默退灰），所以必须各自录一份。
                    val glasmioBackdrop = rememberGlasmioLayerBackdrop()
                    Box(Modifier.fillMaxSize()) {
                        // 🔴🔴 2026-12-12 真机截图实证（材质页长按发黑）：
                        //   `layerBackdrop` 录的是**自身内容**（`LayerBackdropNode.draw()`
                        //   里就是 `drawContent()`）。修饰符是**由外到内**应用的，所以
                        //   `.background(...)` 写在 `.layerBackdrop(...)` **之前** = 画在录制层
                        //   **外面** ⇒ 录到的是一张空图层 ⇒ lens 采样为空（透明黑）⇒
                        //   glasmio 的 tab 路径用 idle 矩阵（浅色三行都带 -0.2 负偏移）算出
                        //   **纯黑**。这也是「浅色黑 / 深色偏白」这一对现象的同一个来源。
                        //   ⇒ 底色必须作为**子节点**放进录制层里（库自己的 `BackdropHost`
                        //     就是这个结构：`Box(layerBackdrop(...)) { 内容 }`）。
                        Box(
                            Modifier
                                .fillMaxSize()
                                .layerBackdrop(pageBackdrop)
                                .glasmioLayerBackdrop(glasmioBackdrop)
                                .glasmioTrackBackdropPosition(glasmioBackdrop),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background),
                            )
                        }
                        CompositionLocalProvider(
                            LocalMeloXBackdrop provides pageBackdrop,
                            LocalGlasmioBackdrop provides glasmioBackdrop,
                            // 🔴🔴 2026-12-12（材质页长按发黑）：
                            //   glasmio 库的玻璃/lens 读的是 **它自己**的
                            //   `LocalGlassBackdrop` / `LocalBlurBackdrop`，而本页之前只
                            //   provide 了 MeloX 自封装的 `LocalGlasmioBackdrop` ⇒ 库侧
                            //   拿到的是默认空背板 ⇒ lens 采样为 0 ⇒ 浅色 idle 矩阵
                            //   （三行都带 -0.2 负偏移）算出来就是**纯黑**；
                            //   深色矩阵负偏移仅 -0.07 所以深色下反而偏白（用户现象完全对上）。
                            //   ⇒ 把已经录好页面底色的那份背板同时 provide 给库侧。
                            LocalGlassBackdrop provides glasmioBackdrop,
                            LocalBlurBackdrop provides glasmioBackdrop,
                        ) {
                            MeloXSettingsDetailPage(intent, ::finishMeloXPage)
                        }
                    }
                }
            }
        }
    }

    /**
     * Android 17 在「Activity 重建 + 有挂起结果」时，框架会拿 null Intent 调
     * `ActivityThread.deliverResultsIfNeeded` 并抛 NPE（真机日志：
     * `fail in deliverResultsIfNeeded ... Bundle.getString(...) on a null object`）。
     * 这里给 setResult 一个非空 Intent 把这条路径堵掉；返回码仍是 CANCELED，
     * 调用方（都是 startActivity，不取结果）行为不变。
     */
    override fun finish() {
        runCatching { setResult(RESULT_CANCELED, Intent()) }
        super.finish()
    }

    companion object {
        private const val EXTRA_ROUTE = "settings_route"
        private const val EXTRA_SOURCE = "settings_source"

        /** 由 [SettingsScreen] 的列表项点击调用。 */
        fun launch(context: Context, route: SettingsRoute, source: MusicSource) =
            launch(context, route.name, source)

        /**
         * 深链入口：`route` 用 [SettingsRoute] 的枚举名。名字不认识时**什么都不做**
         * （不要启动一个立刻 `finish()` 的空 Activity —— 那会闪一下）。
         */
        fun launch(context: Context, route: String, source: MusicSource) {
            if (SettingsRoute.entries.none { it.name == route }) return
            context.startMeloXPage(
                Intent(context, MeloXSettingsDetailActivity::class.java)
                    .putExtra(EXTRA_ROUTE, route)
                    .putExtra(EXTRA_SOURCE, source.name)
                    .apply { if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
            )
        }
    }
}

/** Shared by the standalone page and the adaptive detail pane. */
@Composable
internal fun MeloXSettingsDetailPage(
    intent: Intent,
    onBack: () -> Unit,
    session: NeteaseSessionStore = rememberNeteaseSessionStore(),
) {
    // 🔴🔴 2026-11-14 崩溃修复（用户：「横屏点外观闪退」，RenderThread 栈溢出
    //   SIGSEGV、512 帧全在 `computeTransformImpl` 无限递归 = 渲染树成环）：
    //   内嵌详情 pane（横屏 list-detail）时，MainActivity 的 `LocalGlasmioBackdrop`
    //   （录制节点 = 外层 recede Box，录制内容**包含整个页面含本 pane**）顺着
    //   CompositionLocal 传进来 ⇒ 本页玻璃控件（GlasmioSegmentedControl / 玻璃开关
    //   / 液态滑杆）采样它 = **录制内容包含采样者自身** ⇒ RenderNode 自包含环。
    //   竖屏开独立 Activity 不崩，是因为 Activity 自己录了一份**纯背景兄弟层**
    //   （L81-95，录制节点在内容之外、采到的只有背景色）。
    //   ⇒ 内嵌版与独立版同构：本页自己录纯背景兄弟层再 provide，玻璃控件采到的
    //   只有背景纯色，结构上不存在成环路径；`LocalGlassAppearance` 不降级 ⇒
    //   液态玻璃材质（折射轨道等）完整保留。
    val pageBackdrop = rememberLayerBackdrop()
    val glasmioBackdrop = rememberGlasmioLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        // 同上（Activity 版）：底色是**录制层的子节点**，不是录制层外面的 `.background()`。
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
                .glasmioLayerBackdrop(glasmioBackdrop)
                .glasmioTrackBackdropPosition(glasmioBackdrop),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            )
        }
        CompositionLocalProvider(
            LocalMeloXBackdrop provides pageBackdrop,
            LocalGlasmioBackdrop provides glasmioBackdrop,
            // 🔴🔴 2026-12-13 横屏闪退修复（用户：「横屏点击材质设置就闪退」）：
            //   内嵌 pane 分支（`MeloXListDetailLayout:479` 直接调本函数）**没有**外层
            //   Activity 那圈 provider ⇒ glasmio 库的 `LocalGlassBackdrop` 拿到默认实现，
            //   其 getter 是 `error("Glass controls must be hosted by GlasmioBackdropHost
            //   or GlasmioBackdropProvider")` ⇒ 材质页的切换滑块
            //   （`GlasmioSegmentedControl`）一读 local 就抛 IllegalStateException：
            //     at GlasmioSegmentedControl(GlassControls.kt:1009)
            //     at MaterialChoiceSlider(MeloXMaterialSettingsPage.kt:244)
            //   竖屏开独立 Activity 不崩，是因为那一层已经把这两个 key provide 出去了。
            //   ⇒ 两个 key 必须 provide 在**本函数内**，内嵌 / 独立两条路才同构。
            //   ⚠ 背板用本页自己那份「纯背景兄弟层」，⛔ 不能传外层的录制背板：
            //     内嵌时外层录制内容包含本 pane 自身 ⇒ RenderNode 自包含环
            //     （2026-11-14 那次的 SIGSEGV / 栈溢出就是这么来的，见函数头注释）。
            LocalGlassBackdrop provides glasmioBackdrop,
            LocalBlurBackdrop provides glasmioBackdrop,
        ) {
            val routeName = intent.getStringExtra("settings_route")
            val route = routeName?.let { name -> SettingsRoute.entries.firstOrNull { it.name == name } }
            if (route != null) {
                val source = intent.getStringExtra("settings_source")
                    ?.let { runCatching { MusicSource.valueOf(it) }.getOrNull() } ?: MusicSource.Netease
                SettingsDetailScreen(route, source, session, onBack)
            }
        }
    }
}
