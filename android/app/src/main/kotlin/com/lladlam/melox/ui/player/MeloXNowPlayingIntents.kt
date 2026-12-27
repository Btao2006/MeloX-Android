package com.lladlam.melox.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 🔴 2026-12-13（用户：「补全那几个 meilox 的按钮」）：
 * 横屏迷你栏上的「更多 / 队列」两枚键需要把**播放页**打开并落到指定状态
 * （meilox `LandscapeMiniPlayer.kt:242/245` 的 `onMoreClick` / `onQueueClick`）。
 *
 * 但播放页的 `page`（封面/歌词/队列）与 `showActions` 都是
 * `MeloXIOSNowPlayingSharedHost` 内部的 `rememberSaveable` 局部状态，
 * 迷你栏在完全不同的组合子树里，没有 CompositionLocal 能直达。
 *
 * ⇒ 用这一个**极小的意图通道**：迷你栏写意图、宿主在组合期消费并清空。
 * 刻意不做成响应式总线（没有订阅者、没有生命周期），避免引入新的状态源。
 */
object MeloXNowPlayingIntents {
    /** 请求切到的播放页；宿主消费后置回 null。 */
    var pendingPage by mutableStateOf<MeloXNowPlayingPage?>(null)
        private set

    /** 请求打开「⋯ 更多」面板；宿主消费后置回 false。 */
    var pendingActions by mutableStateOf(false)
        private set

    fun requestPage(page: MeloXNowPlayingPage) {
        pendingPage = page
    }

    fun requestActions() {
        pendingActions = true
    }

    /** 宿主消费：取出并清空。 */
    fun consumePage(): MeloXNowPlayingPage? {
        val page = pendingPage ?: return null
        pendingPage = null
        return page
    }

    fun consumeActions(): Boolean {
        if (!pendingActions) return false
        pendingActions = false
        return true
    }
}
