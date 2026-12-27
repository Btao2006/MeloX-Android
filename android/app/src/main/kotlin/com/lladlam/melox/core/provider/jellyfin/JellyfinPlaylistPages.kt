package com.lladlam.melox.core.provider.jellyfin

/**
 * Collect from a single transport; discard a stale plugin prefix before restarting on native.
 * Only publish the result once the read finishes against the original legacy session.
 */
internal suspend fun <P, T : Any> readJellyfinScopedPages(
    sessionCurrent: () -> Boolean,
    collect: suspend (suspend (Int) -> P) -> T,
    reviewed: suspend (suspend (suspend (Int) -> P) -> T) -> T?,
    native: suspend (Int) -> P,
): T {
    fun guard() = check(sessionCurrent()) { "Jellyfin 会话已切换，请刷新" }
    suspend fun collectChecked(load: suspend (Int) -> P): T {
        guard()
        return collect { page ->
            guard()
            load(page).also { guard() }
        }.also { guard() }
    }
    guard()
    val result = reviewed(::collectChecked)
    guard()
    return result ?: collectChecked(native)
}
