package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.provider.PinnedCatalogWindow

internal data class YouTubePrivateListScope(val channelRevision: Long, val expired: Boolean, val catalogRevision: Long, val locale: String)

/** Each channel shelf or playlist detail owns an independent page run. */
internal class YouTubePrivateListPages<P : Any>(private val maxPluginWidth: Int = 100) {
    init { require(maxPluginWidth in 1..200) }
    private val routes = PinnedCatalogWindow<YouTubePrivateListScope, P>()

    suspend fun <T : Any> read(shelf: String, page: Int, size: Int, scope: () -> YouTubePrivateListScope,
        selected: () -> P?, native: suspend () -> T, reviewed: suspend (P, () -> Boolean) -> T?): T {
        require(size in 1..1000)
        // Wide native-only pages still belong to their original channel. Encode their actual
        // width in the key without asking the reviewed RPC or changing the native page size.
        val eligible = size <= maxPluginWidth
        return routes.load("$shelf:$size", page, if (eligible) size else 1, scope,
            plugin = { if (eligible) selected() else null }, native = { native() },
            reviewed = { before, plugin -> reviewed(plugin) { scope() == before && selected() == plugin } },
        )
    }
}
