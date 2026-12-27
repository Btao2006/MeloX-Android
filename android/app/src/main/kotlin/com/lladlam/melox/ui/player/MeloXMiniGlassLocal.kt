package com.lladlam.melox.ui.player

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 「迷你栏玻璃是否已内嵌进 sheet 宿主」的**离散**开关。
 *
 * 出处：fork port/glasmio 把 glasmio 光学材质接进迷你栏时新增。原本定义在
 * `MeloXIOSMiniPlayer.kt` 里；2026-11-25 13:4x 按用户要求「否决迷你栏/播放页打开机制、
 * 恢复上游 0.7.5 实现」时，该文件被上游原版整体覆盖 ⇒ 定义一并消失，而
 * `MeloXGlasmioOfficialChrome.kt` 仍在引用它 ⇒ 编译报 Unresolved reference。
 *
 * 语义：true = 迷你栏玻璃已由外层（sheet 宿主）提供，本层不再重复挂材质；
 *       false = 迷你栏自持玻璃。
 *
 * ⚠ 这是**纯 glasmio 渲染层**的开关，与开合状态机无关，故与恢复上游实现不冲突。
 */
internal val LocalMeloXEmbeddedMiniGlass: ProvidableCompositionLocal<Boolean> =
    staticCompositionLocalOf { false }
