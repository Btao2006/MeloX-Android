package com.lladlam.melox.core.provider.kuwo

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.cappedPluginPageWindow

internal suspend fun readKuwoLinkedPlaylists(
    plugin: SourceId,
    acceptsId: (String) -> Boolean,
    page: Int,
    size: Int,
    fetch: suspend (Int, Int) -> MusicPage<MusicPlaylistSummary>,
): MusicPage<MusicPlaylistSummary> {
    val window = cappedPluginPageWindow(page, size, 100, fetch)
    return window.copy(items = window.items.map { row ->
        require(row.id.sourceId == plugin && acceptsId(row.id.value))
        row.copy(id = MusicResourceId(MusicSource.Kuwo, row.id.value), isEditable = null)
    })
}
