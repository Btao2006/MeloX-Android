package com.lladlam.melox.ui.search

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId

/** One decision for loading and rendering submitted song results. The dedicated plugin browser
 * handles its own availability; never turn a missing plugin into a request to a built-in. */
internal enum class SubmittedSongSearchRoute(val showsProviderRows: Boolean) {
    PluginBrowser(false), NeteaseRows(false), CurrentProvider(true), ExactWhitelist(true),
}

internal fun submittedSongSearchRoute(
    current: MusicSource,
    hasPluginSelection: Boolean,
    unified: Boolean,
    whitelist: Set<SourceId>,
    recognizedNeteaseSongLink: Boolean,
): SubmittedSongSearchRoute = when {
    hasPluginSelection -> SubmittedSongSearchRoute.PluginBrowser
    current == MusicSource.Netease && recognizedNeteaseSongLink -> SubmittedSongSearchRoute.NeteaseRows
    unified && whitelist.singleOrNull() != SourceId.fromBuiltIn(current) -> SubmittedSongSearchRoute.ExactWhitelist
    current == MusicSource.Netease -> SubmittedSongSearchRoute.NeteaseRows
    else -> SubmittedSongSearchRoute.CurrentProvider
}
