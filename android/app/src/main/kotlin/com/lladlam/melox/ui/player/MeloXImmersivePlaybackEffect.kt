package com.lladlam.melox.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * 沉浸式播放：`hide()` 真隐藏系统栏（图标消失），[show()] 恢复。
 *
 * [type] 选择隐藏哪些栏（位掩码）：
 * - 竖屏默认 [WindowInsetsCompat.Type.statusBars]（只藏顶栏，底栏保持可见）；
 * - 横屏传 [WindowInsetsCompat.Type.systemBars]（顶栏 + 底部导航小白条都藏）。
 *
 * ⚠ 配套前提：`MeloXTheme` 已把 window 常驻 edge-to-edge
 * （`setDecorFitsSystemWindows(false)`）。fits=true 下 `hide()` 会改变 content frame 高度
 * （status bar 空间让给内容），背景页 `Box(fillMaxSize)` 尺寸随之跳变 = 返回时「抽搐」。
 * edge-to-edge 下 content frame 恒定，`hide()` 只切可见性、不动布局。
 *
 * ⚠ **转屏抽搐修复（2026-09-29）**：原实现把「状态应用」和「离场还原」都塞进同一个
 * `DisposableEffect(enabled, type)`。转横屏时 `enabled`(false→true，因 `|| isLandscape`)
 * 与 `type`(statusBars→systemBars) **同时变化**，触发旧 effect 的
 * `onDispose { controller.show(type) }` —— 旧系统栏被瞬间 `show` 出来、随即被新 effect
 * `hide` 掉 = 用户看到的「抽搐一下」。
 *
 * 拆成两段：
 * 1. `DisposableEffect(Unit)` 只负责**真正离场**（播放页从 composition 移除 / 应用退出）
 *    时还原系统栏；旋转不触发它，因此旋转途中不会 `show` 闪一下。
 * 2. `LaunchedEffect(enabled, type)` 只负责**应用当前状态**（hide/show），无破坏性
 *    `onDispose`。旋转时它只是把 `hide(statusBars)` 升级成 `hide(systemBars)`，
 *    中间不 `show`，所以不闪。
 *
 * 亮色图标用 `SideEffect` 每重组维持，压过 MeloXTheme 默认把图标设成「!darkTheme」
 * 的行为（否则浅色主题下深图标在深色播放器上不可见）。
 */
@Composable
fun MeloXImmersivePlaybackEffect(
    enabled: Boolean,
    type: Int = WindowInsetsCompat.Type.statusBars(),
) {
    val context = LocalContext.current
    val view = LocalView.current

    // 1) 离场还原：仅当 effect 永久离开 composition 时把系统栏全部还原。
    //    旋转(config 变化)不会重跑此 effect，因此旋转途中不会 show 闪一下。
    DisposableEffect(Unit) {
        onDispose {
            val activity = context.findActivity() ?: return@onDispose
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // 2) 状态应用：仅在 enabled / type 变化时重跑，且**没有**会 show 旧栏的 onDispose。
    //    旋转时从 hide(statusBars) 平滑升级到 hide(systemBars)，不闪。
    LaunchedEffect(enabled, type) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(activity.window, view)
        if (enabled) {
            controller.hide(type)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            // Keep the system bars hidden until the collapse transition has
            // settled. Showing them on the first close frame made the page
            // visibly slide down during the mini-player animation (issue #93).
            kotlinx.coroutines.delay(320L)
            controller.show(type)
        }
    }

    // 沉浸播放期间强制亮色图标（深色播放器底）。用 SideEffect 每重组维持，
    // 确保压过 MeloXTheme 的 SideEffect（它在更外层、先执行）。
    if (enabled) {
        SideEffect {
            val activity = context.findActivity() ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }
}

/**
 * ★★ 2026-12-10 十五修：sheet 开/关转场进行中**锁死横竖屏**，防止「转场未结束就转屏」
 *   触发封面错位。
 *
 * 病根：sheet 开/关 morph 期间，封面几何按**转场起点布局**（`hostBounds`）冻结 / 半算。
 *   此刻若系统旋转，`hostBounds` 从竖变横（或反之），封面按旧布局算出的落点被放到
 *   换向后的新尺寸上 ⇒ 封面错位。
 *
 * 做法：`transitioning == true` 时把 Activity 的 `requestedOrientation` **锁死在当前方向**
 *   （竖屏 → PORTRAIT、横屏 → LANDSCAPE），系统旋转请求被忽略 ⇒ `hostBounds` 不变 ⇒ 不错位。
 *   `transitioning == false`（转场落定）→ 恢复 [ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED]
 *   （跟随系统 / 用户转屏）。
 *
 * 兜底：`DisposableEffect` 卸载（离开播放页 / 应用退出）时**无条件**恢复 UNSPECIFIED，
 *   保证不会把整个 app 锁死在一个方向。
 *
 * ⚠ 局限（用户已知情并接受，先上此版实测）：`setRequestedOrientation` 是**请求级**，
 *   分屏 / 画中画 / 折叠屏展开 / 部分厂商 ROM 的系统强制重配置可能绕过它。若真机仍见错位
 *   （撞到绕过场景），再上「几何冻结」兜底（转场中把封面几何用的 hostBounds 冻结在起点尺寸）。
 */
@Composable
fun MeloXSheetTransitionOrientationLock(
    transitioning: Boolean,
    landscape: Boolean,
) {
    val context = LocalContext.current
    // 转场中锁当前方向；转场结束恢复跟随系统。key 用 transitioning，只在起步/落定各跑一次。
    LaunchedEffect(transitioning) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        if (transitioning) {
            activity.requestedOrientation = if (landscape) {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    // 离场兜底：无论因何离开 composition，都解除方向锁，绝不把 app 锁死在一个方向。
    DisposableEffect(Unit) {
        onDispose {
            val activity = context.findActivity() ?: return@onDispose
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
