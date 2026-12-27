package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.provider.cappedPluginPageWindow

/** The reviewed QQ search release caps each request at 20, even on an unaligned client window. */
internal suspend fun <T> qqMusicCatalogWindow(page: Int, size: Int,
    fetch: suspend (Int, Int) -> MusicPage<T>): MusicPage<T> =
    cappedPluginPageWindow(page, size, limit = 20, get = fetch)
