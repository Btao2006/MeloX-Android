package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.provider.PinnedCatalogWindow
import kotlinx.coroutines.CancellationException

/** The native catalog and the plugin can have different orders and effective page widths. */
internal class NeteaseSearchPages<P : Any, T>(
    private val selected: () -> P?,
    private val pluginSearch: suspend (P, String, Int, Int, () -> Boolean) -> MusicPage<T>,
) {
    private val origins = PinnedCatalogWindow<Unit, P>()

    suspend fun load(query: String, page: Int, pageSize: Int, native: suspend () -> MusicPage<T>): MusicPage<T> =
        origins.load(query, page, pageSize.coerceIn(1, 30), { Unit }, selected,
            native = { native() },
            reviewed = { _, pin ->
                try {
                    pluginSearch(pin, query, page, pageSize.coerceIn(1, 20)) { selected() == pin }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (page != 1) throw failure
                    null
                }
            },
        )
}
