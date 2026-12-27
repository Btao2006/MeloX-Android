package com.lladlam.melox.ui.search

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import org.junit.Assert.*
import org.junit.Test

class SubmittedSongSearchRouteTest {
    private val ne = SourceId.fromBuiltIn(MusicSource.Netease)
    private val qq = SourceId.fromBuiltIn(MusicSource.QQMusic)
    private val plugin = requireNotNull(SourceId.parse("plugin:org.example.music"))
    private fun route(current: MusicSource, scope: Set<SourceId>, on: Boolean = true, selectedPlugin: Boolean = false, link: Boolean = false) =
        submittedSongSearchRoute(current, selectedPlugin, on, scope, link)

    @Test fun nativeNeteaseSingleCurrentLoadsAndRendersNativeRows() {
        val result = route(MusicSource.Netease, setOf(ne))
        assertEquals(SubmittedSongSearchRoute.NeteaseRows, result)
        assertFalse(result.showsProviderRows)
        assertEquals(result, route(MusicSource.Netease, setOf(qq, plugin), on = false))
        assertEquals(result, route(MusicSource.Netease, setOf(qq, plugin), link = true))
    }
    @Test fun oneDifferentNativeOrPluginUsesOnlyTheExplicitSetWithoutCurrentFallback() {
        for (scope in listOf(emptySet(), setOf(plugin), setOf(ne), setOf(plugin, qq))) {
            val result = route(MusicSource.QQMusic, scope)
            assertEquals(SubmittedSongSearchRoute.ExactWhitelist, result)
            assertTrue(result.showsProviderRows)
        }
        assertEquals(SubmittedSongSearchRoute.CurrentProvider, route(MusicSource.QQMusic, setOf(qq)))
        assertEquals(SubmittedSongSearchRoute.CurrentProvider, route(MusicSource.QQMusic, setOf(plugin), on = false))
        assertEquals(SubmittedSongSearchRoute.ExactWhitelist, route(MusicSource.Netease, setOf(plugin)))
    }
    @Test fun selectedPluginAlwaysUsesItsOwnBrowserIncludingWhenItIsUnavailable() {
        for (on in listOf(true, false)) for (scope in listOf(emptySet(), setOf(qq), setOf(plugin, ne))) {
            assertEquals(SubmittedSongSearchRoute.PluginBrowser,
                route(MusicSource.Netease, scope, on, selectedPlugin = true, link = true))
        }
    }
}
