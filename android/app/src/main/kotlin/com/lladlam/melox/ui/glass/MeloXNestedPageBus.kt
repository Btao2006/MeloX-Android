package com.lladlam.melox.ui.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * 「当前是否停在带返回键的子页」的全局计数通道。
 *
 * 🔴 2026-12-14（用户：「进入歌单页和其他有返回按钮的界面，顶部 tab 也该隐藏」）：
 *   横屏顶部 tab 栏原先只认 `detailPaneState.pages`（Activity 型子页：设置详情 / 歌曲百科 /
 *   账户 / 消息 / 登录）。但**歌单详情是页面内组件**（`MeloXPlaylistDetailScreen`，被首页、
 *   发现页、搜索页、资料库、分栏详情共同复用），它不进 pages —— 真机日志实测
 *   `pages=0 tab=Home` 时屏幕上已经是歌单页 ⇒ 只靠 pages 判据必然漏。
 *
 * 用法：在详情组件的组合体开头
 * ```
 * DisposableEffect(Unit) { MeloXNestedPageBus.enter(); onDispose { MeloXNestedPageBus.exit() } }
 * ```
 * 读方（`MeloXApp` 的顶部 tab 栏）直接读 [hasNestedPage]。
 *
 * ⚠ 用**计数**而不是布尔：分栏（列表 + 详情）时同一页可能有两个详情实例同时组合，
 *   布尔会被先卸载的那个误关。计数 `>0` 才是真的「还有子页」。
 * ⚠ 读取 `hasNestedPage` 会订阅底层 State（组合期读 depth）⇒ 变化自动触发 tab 栏重组。
 */
internal object MeloXNestedPageBus {
    private var depth by mutableIntStateOf(0)

    val hasNestedPage: Boolean get() = depth > 0

    fun enter() {
        depth += 1
    }

    fun exit() {
        if (depth > 0) depth -= 1
    }
}
