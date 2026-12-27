package com.lladlam.melox.core.provider.netease

/** Bind legacy and plugin library reads to the session that started the operation. */
internal suspend fun <T> withNeteaseLibrarySession(
    readCookie: () -> String,
    readLibrary: suspend (currentCookie: () -> String) -> T,
): T {
    val original = readCookie()
    fun currentCookie(): String {
        check(readCookie() == original) { "网易云账号已变更，请刷新音乐库" }
        return original
    }
    val value = readLibrary(::currentCookie)
    currentCookie()
    return value
}
