package com.lladlam.melox.core.diagnostics

import android.os.Build

/**
 * 厂商相关的渲染能力例外表。
 *
 * 背景：AGSL（`RuntimeShader`）与各家 GPU 驱动的组合在部分 OEM 上是**原生 abort**
 * （Kotlin `try/catch` 接不住，进程直接没了，所以也拿不到 Java 栈）。ColorOS 17
 * （Android 16/17）上有用户反馈「打开就闪退、无日志」，而我们的 AGSL 流动光效正是
 * 启动后第一帧就会编译 shader 的路径之一。
 *
 * 这里只做一件事：**把已知会原生崩的厂商从 AGSL / 背板 shader 路径上摘出去**，
 * 让它们走早已写好的 CPU 网格 / 实心回落。观感几乎一致，但不会再碰驱动。
 */
object MeloXDeviceQuirks {
    private val manufacturer = Build.MANUFACTURER.lowercase()
    private val brand = Build.BRAND.lowercase()

    /** OPPO / OnePlus / realme（ColorOS、OxygenOS、realme UI 同源）。 */
    val colorOsFamily: Boolean = listOf("oppo", "oneplus", "realme", "oplus", "cph")
        .any { manufacturer.contains(it) || brand.contains(it) }

    /**
     * 是否可以创建 AGSL 流动光效 shader。
     *
     * 关闭时 [com.lladlam.melox.ui.player.MeloXFlowingLightBackdrop] 会自动退到 CPU
     * 网格实现（视觉一致，只是多占一点 CPU）。
     */
    fun agslFlowLightAllowed(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (colorOsFamily) return false
        return true
    }

    /** 诊断用：导出日志时把判定结果一并带上。 */
    fun describe(): String =
        "manufacturer=${Build.MANUFACTURER} brand=${Build.BRAND} colorOsFamily=$colorOsFamily " +
            "agslFlowLight=${agslFlowLightAllowed()}"
}
