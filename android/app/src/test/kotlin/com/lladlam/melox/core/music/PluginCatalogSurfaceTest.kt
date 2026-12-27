package com.lladlam.melox.core.music

import com.lladlam.melox.core.music.provider.PluginCatalogSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginCatalogSurfaceTest {
    @Test fun tabsOrderOnlyTheirOwnDeclaredSections() {
        val all = setOf("songs", "playlists", "albums", "artists", "home", "rankings", "library", "savedAlbums", "followedArtists")
        assertEquals(listOf("songs", "playlists", "albums", "artists"), PluginCatalogSurface.Search.sections(all))
        assertEquals(listOf("home", "playlists", "rankings"), PluginCatalogSurface.Home.sections(all))
        assertEquals(listOf("rankings", "playlists", "home"), PluginCatalogSurface.Explore.sections(all))
        assertEquals(listOf("library", "savedAlbums", "followedArtists"), PluginCatalogSurface.Library.sections(all))
    }

    @Test fun aSearchOnlyPluginDoesNotSendBlankSearchFromOtherTabs() {
        val publicSearch = setOf("songs")
        assertTrue(PluginCatalogSurface.Home.sections(publicSearch).isEmpty())
        assertTrue(PluginCatalogSurface.Explore.sections(publicSearch).isEmpty())
        assertTrue(PluginCatalogSurface.Library.sections(publicSearch).isEmpty())
        assertEquals(listOf("localTracks", "localPlaylists"), PluginCatalogSurface.Library.sections(
            publicSearch + setOf("localTracks", "localPlaylists", "playlists"),
        ))
    }
}
