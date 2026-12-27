package com.lladlam.melox.ui

import androidx.compose.ui.unit.dp

/**
 * Scroll clearance for the floating mini-player and tab/search chrome.
 *
 * The chrome deliberately draws over the scene so that Backdrop can sample the
 * content below it. Lists therefore reserve their clearance as trailing scroll
 * space instead of shrinking the whole scene or painting an opaque bottom bar.
 */
// Expanded chrome includes the mini-player, so keep enough trailing space for
// both the player and the floating tab/search controls.
val MeloXBottomContentClearance = 156.dp

/**
 * 歌单 / 专辑详情顶栏里**工具栏以下**那截（搜索区）的高度：搜索框 44dp + 上下 10dp。
 *
 * 顶栏总高 = [meloXTopBarHeight]（54 / 62dp）+ 本值；列表的 `contentPadding.top`
 * 与悬浮玻璃带的高度都读这两个值，所以列表能整页滚到带子下面、首帧位置也不变。
 */
val MeloXPlaylistTopChromeHeight = 64.dp
