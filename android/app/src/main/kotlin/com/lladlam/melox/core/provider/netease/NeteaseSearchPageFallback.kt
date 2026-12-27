package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.MusicPage

/** A plugin owns its complete result, including absent artwork and empty pages. */
internal suspend fun <T> neteaseSearchPageWithNativeFallback(
    pluginPage: MusicPage<T>?,
    nativeSearch: suspend () -> MusicPage<T>,
    nativeArtwork: suspend (List<T>) -> List<T>,
): MusicPage<T> {
    if (pluginPage != null) return pluginPage
    val nativePage = nativeSearch()
    return nativePage.copy(items = nativeArtwork(nativePage.items))
}
