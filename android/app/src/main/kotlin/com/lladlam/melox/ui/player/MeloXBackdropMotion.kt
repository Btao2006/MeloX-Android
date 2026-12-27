package com.lladlam.melox.ui.player

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.provider.Settings
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lladlam.melox.MeloXAppVisibility
import com.lladlam.melox.ui.MeloXUiMotionRuntime

/**
 * 流光背景「该不该动」的运行时判定（2026-11-30，方案 A+D）。
 *
 * ## 为什么需要它
 *
 * K20 Pro（骁龙 855 / Adreno 640 / 60Hz）实测：播放页静止时 janky 100%、p50 34ms；
 * 把背景整块关掉后降到 15.8%、p50 25。帧阶段分解显示背景单项吃掉约 12ms GPU + 9ms record，
 * trace 里主线程 `postAndWait` 14.1ms、`dequeueBuffer` 7.6ms ⇒ 图形 buffer 队列拥塞。
 *
 * 四种「把背景画得更便宜」的尝试（布局降采样 / shader 常数移到 CPU / 离屏图层
 * `record+drawLayer` / 强制 CPU 位图路径）**全部无效**，已回滚。结论：
 * **只要这块全屏层每帧重绘一次，这台机器就超出 16.67ms 预算**，微观优化救不回来。
 *
 * ## 做法（对照 meilox `MeshGradientRenderer.staticMode`）
 *
 * meilox 把静态模式做成用户开关（`MeshStaticModeKey`），静态时 `needsAnimation=false`。
 * 这里同一口径，但默认**按实测帧耗时自动判定**：
 *
 *  · 用 `Window.addOnFrameMetricsAvailableListener` 读 `FrameMetrics.TOTAL_DURATION`
 *    —— 和 `dumpsys gfxinfo` 的 p50 是同一个口径（K20 上就是 32~34ms）；
 *  · 中位数持续超过「1.65 个 vsync」且绝对值 > 24ms ⇒ 判本机撑不住「主界面 + 全屏流光」，
 *    [autoStatic] 置位并**持久化**（下次启动直接静态，不再先动两秒）；
 *  · 换歌仍有 600ms 换色过渡（`PaletteFadeSeed`），静态 ≠ 死板；
 *  · 设置开关 `player_flowing_animate` 可强制关掉动画；关一次再开会清掉自动降级结果、
 *    重新判定（低端机的后悔药）。
 *
 * ⚠⚠ 为什么不用「`withFrameNanos` 的帧间隔」判定：实测过，**测不出来**。
 *   App 掉帧时主线程仍然每个 vsync 拿到回调（`postAndWait` 只等 ~14ms），
 *   帧间隔中位数还是 16.7ms，而真实帧耗时是 32ms ⇒ 判据永远不触发。
 *   必须读 FrameMetrics 的 TOTAL_DURATION。
 *
 * ⚠ 采样只在**稳态**计：前台、无转场（`anySurfaceMotion`）、无列表滚动（`scrollActive`）、
 *   不在换色过渡窗口（[paletteFading]）。转场/滚动的慢帧不算，避免误判。
 */
object MeloXBackdropMotion {
    private const val PREFS_NAME = "melox_backdrop_motion"
    private const val KEY_AUTO_STATIC = "auto_static"

    /** 采样窗口（帧）。60Hz 下约 0.5s，32ms 节奏下约 1s。 */
    private const val WINDOW_SAMPLES = 30

    /** 前多少帧不参与判定（页面刚组合、首帧解码、着色器首次编译都会慢）。 */
    private const val WARMUP_SAMPLES = 45

    /**
     * 一帧占几个 vsync 才判「撑不住」。
     * K20 实测 32~34ms / 16.67ms = 1.9~2.0；健康 60Hz = 0.6~0.9；120Hz 动画期 ≈ 1.0。
     */
    private const val MISSED_VSYNC_RATIO = 1.65f

    /** 用户在设置里开关的「背景流动动画」；false ⇒ 永远静态。 */
    var userEnabled by mutableStateOf(true)
        private set

    /**
     * 废弃：**不再自动降级**（2026-11-30 用户明令「不要根据机型匹配静态封面，要用户自行选择」）。
     * 保留字段只为兼容内部引用，恒为 false。
     */
    var autoStatic by mutableStateOf(false)
        private set

    /** 当前是否应该让背景逐帧流动。Compose 状态 ⇒ 翻转会重启渲染循环。 */
    val animated: Boolean get() = userEnabled && !autoStatic

    /** 换色过渡窗口（由光流循环逐帧写入，供采样线程过滤）。 */
    @Volatile
    var paletteFading: Boolean = false

    /**
     * 播放页开合进度（0=收起，1=展开）。由 `MeloXPlayerBackgroundLayer` 注入。
     *
     * 为什么采样要看它：背景层是**常驻**的（迷你栏态 alpha=0 也在组合），
     * 所以首页上那点偶发慢帧（列表图片解码、首屏布局）也会被算进窗口。
     * 只在这层**真的可见**时判定，才不会把「首页某两秒抖了一下」当成
     * 「这台机器撑不住流光」。
     */
    @Volatile
    internal var sheetProgress: () -> Float = { 1f }

    private var appContext: Context? = null

    private val window = FloatArray(WINDOW_SAMPLES)
    private var windowCount = 0
    private var windowIndex = 0
    private var samplesSinceWarmup = 0

    private var attachedWindow: Window? = null
    private var frameListener: Window.OnFrameMetricsAvailableListener? = null
    private var handlerThread: HandlerThread? = null
    private var refreshRateHz = 60f
    private var degrading = false
    private val mainHandler = Handler(android.os.Looper.getMainLooper())

    internal fun load(context: Context) {
        val app = context.applicationContext
        appContext = app
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        // 🔴 2026-11-30：旧版本会把 `autoStatic` 写盘并长期生效，等于按机型替用户
        //   锁死了背景样式。这里一次性清掉，交回用户选择（设置 → 播放页背景）。
        if (prefs.getBoolean(KEY_AUTO_STATIC, false)) {
            prefs.edit().remove(KEY_AUTO_STATIC).apply()
        }
        autoStatic = false
        userEnabled = com.lladlam.melox.ui.settings.MeloXSettingsPreferences
            .boolean(app, "player_flowing_animate", true)
        degrading = false
        resetSampling()
    }

    /** 设置页开关：写盘由调用方负责；这里只管运行时状态 + 重新武装自动判定。 */
    internal fun setUserEnabled(enabled: Boolean, resetAuto: Boolean = true) {
        userEnabled = enabled
        if (enabled && resetAuto && autoStatic) {
            autoStatic = false
            appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ?.edit()?.remove(KEY_AUTO_STATIC)?.apply()
        }
        degrading = false
        resetSampling()
    }

    /**
     * 挂到当前窗口的帧指标监听（Activity 重建后 Window 会换，重新挂）。
     * 已经在同一个 Window 上就什么都不做。
     */
    internal fun attach(window: Window?, refreshRate: Float) {
        if (window == null || window === attachedWindow) return
        detach()
        refreshRateHz = refreshRate.takeIf { it > 1f } ?: 60f
        val thread = HandlerThread("MeloXBackdropMotion").apply { start() }
        handlerThread = thread
        val handler = Handler(thread.looper)
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            onFrame(metrics.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000f)
        }
        runCatching {
            window.addOnFrameMetricsAvailableListener(listener, handler)
            attachedWindow = window
            frameListener = listener
        }.onFailure {
            thread.quitSafely()
            handlerThread = null
        }
    }

    internal fun detach() {
        val window = attachedWindow
        val listener = frameListener
        if (window != null && listener != null) {
            runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
        }
        attachedWindow = null
        frameListener = null
        handlerThread?.quitSafely()
        handlerThread = null
        resetSampling()
    }

    private fun resetSampling() {
        windowCount = 0
        windowIndex = 0
        samplesSinceWarmup = 0
    }

    /** 由帧指标回调线程调用。 */
    private fun onFrame(totalMs: Float) {
        if (!animated) {
            resetSampling()
            return
        }
        if (!MeloXAppVisibility.isForeground ||
            sheetProgress() < .05f ||
            MeloXUiMotionRuntime.anySurfaceMotion ||
            MeloXUiMotionRuntime.scrollActive ||
            paletteFading
        ) {
            // 转场 / 滚动 / 换色窗口 / 后台：不代表稳态，整段丢弃。
            resetSampling()
            return
        }
        if (totalMs <= 0f || totalMs > 200f) return

        window[windowIndex] = totalMs
        windowIndex = (windowIndex + 1) % WINDOW_SAMPLES
        if (windowCount < WINDOW_SAMPLES) windowCount++
        samplesSinceWarmup++
        if (samplesSinceWarmup < WARMUP_SAMPLES || windowCount < WINDOW_SAMPLES) return
        samplesSinceWarmup = 0

        val sorted = window.copyOf()
        sorted.sort()
        val median = sorted[sorted.size / 2]
        val periodMs = 1_000f / refreshRateHz.coerceIn(30f, 165f)
        val thresholdMs = (periodMs * MISSED_VSYNC_RATIO).coerceAtLeast(24f)
        // 🔴🔴 2026-11-30 15:2x（用户明令：「不要根据机型匹配静态封面，要用户自行选择」）：
        //   ⛔ 这里原本会按实测帧耗时自动把 `autoStatic` 置 true（并持久化），
        //      等于**按机型/性能替用户决定背景长什么样**。
        //   现在只**记录**判定结果供诊断，绝不自动切换背景：
        //     用户要静态模糊，就去 设置 → 外观 → 播放页背景 选「模糊封面」；
        //     选「流光」就是要流光，机器慢也照跑，不偷偷换掉。
        if (median > thresholdMs && !degrading) {
            degrading = true
        }
    }

    /** 供诊断/测试读当前判定结果。 */
    internal fun debugSnapshot(): String =
        "user=$userEnabled auto=$autoStatic animated=$animated"
}
