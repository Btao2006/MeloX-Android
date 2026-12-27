package com.lladlam.melox.core.provider.qqmusic

/** Do not display or retry a private read after the captured QQ session has been replaced. */
internal suspend fun <S, T : Any> qqMusicLibraryRead(expected: S, current: () -> S,
    linked: suspend () -> T?, fallback: suspend () -> T): T {
    fun requireCurrent() = check(current() == expected) { "QQ 音乐账号已切换，请刷新" }
    requireCurrent()
    val result = linked()
    requireCurrent()
    if (result != null) return result
    return fallback().also { requireCurrent() }
}
