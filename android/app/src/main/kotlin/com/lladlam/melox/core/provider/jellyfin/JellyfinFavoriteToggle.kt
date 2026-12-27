package com.lladlam.melox.core.provider.jellyfin

/** Never use a favorite state read from one account as a write on a different account. */
internal suspend fun toggleJellyfinFavorite(
    current: () -> Boolean,
    read: suspend () -> Boolean,
    write: suspend (Boolean) -> Unit,
): Boolean {
    check(current()) { "Jellyfin 会话已切换" }
    val target = !read()
    check(current()) { "Jellyfin 会话已切换" }
    write(target)
    check(current()) { "Jellyfin 会话已切换，请刷新确认收藏结果" }
    return target
}
