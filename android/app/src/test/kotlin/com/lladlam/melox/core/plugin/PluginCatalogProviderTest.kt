package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.toggleSystemControlFavorite
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PluginCatalogProviderTest {
    private val source = SourceId.parse("plugin:org.example.catalog")!!
    private val track = """{"id":"track/1","title":"Test","artists":[{"name":"Author"}]}"""
    private fun page(item: String) = """{"items":[$item],"page":1,"pageSize":30,"total":1,"hasMore":false}"""
    private fun provider(capabilities: Set<PluginCapability> = PluginCapability.entries.toSet(), invoke: suspend (String) -> String): PluginMusicProvider =
        PluginMusicProvider(PluginManifest(source, "Catalog", "1.0.0", 1, "index.js", capabilities, setOf("example.com")),
            PluginInvoker { method, _ -> invoke(method) })

    @Test fun excludedLibraryReadNeverInvokesThePluginButItsSiblingStillWorks() = runBlocking {
        val manifest = PluginManifest(source, "Test", "1.0.0", 1, "index.js", setOf(PluginCapability.UserLibrary),
            emptySet(), unsupportedLibraryCollections = setOf("savedAlbums"))
        val calls = mutableListOf<String>()
        val plugin = PluginMusicProvider(manifest, PluginInvoker { method, _ ->
            calls += method
            """{"items":[],"page":1,"pageSize":50,"total":0,"hasMore":false}"""
        })
        assertFalse(plugin.offersSavedAlbums)
        assertTrue(plugin.offersFollowedArtists)
        assertEquals("UNSUPPORTED_OPERATION", runCatching { plugin.savedAlbums() }.exceptionOrNull()?.message)
        assertTrue(plugin.followedArtists().items.isEmpty())
        assertEquals(listOf("followedArtists"), calls)
    }

    @Test fun catalogDetailsAndPagesKeepPluginIdentityAndTotals() = runBlocking {
        val playlist = """{"id":"p","title":"Playlist","trackCount":1}"""
        val album = """{"id":"a","title":"Album","artists":[{"id":"artist","name":"Author"}]}"""
        val artist = """{"id":"artist","name":"Author"}"""
        val ranking = """{"id":"r","title":"Ranking"}"""
        val plugin = provider { method -> when (method) {
            "playlists", "searchPlaylists", "userPlaylists" -> page(playlist)
            "searchAlbums", "savedAlbums" -> page(album)
            "searchArtists", "followedArtists" -> page(artist)
            "rankings" -> page(ranking)
            "playlistDetail" -> """{"summary":$playlist,"tracks":${page(track)}}"""
            "albumDetail" -> """{"summary":$album,"tracks":${page(track)}}"""
            "artistDetail" -> """{"summary":$artist,"tracks":${page(track)}}"""
            "rankingTracks", "search" -> page(track)
            "homeFeed" -> """{"recommendedPlaylists":[$playlist],"newSongs":[$track],"rankings":[$ranking]}"""
            "accountSummary" -> """{"id":"account","displayName":"User"}"""
            else -> error(method)
        } }
        val p = plugin.playlists(1, 30).items.single()
        val a = plugin.searchAlbums("", 1, 30).items.single()
        val ar = plugin.searchArtists("", 1, 30).items.single()
        val r = plugin.rankings(1, 30).items.single()
        assertEquals(source, p.id.sourceId)
        assertEquals(source, a.artists.single().id?.sourceId)
        assertEquals(source, plugin.playlistDetail(p, 1, 30).tracks.single().id.sourceId)
        assertEquals(1L, plugin.albumDetail(a, 1, 30).totalTracks)
        assertEquals(1L, plugin.artistDetail(ar, 1, 30).totalTracks)
        assertEquals(1L, plugin.rankingTracks(r, 1, 30).total)
        assertEquals(1L, plugin.searchSongs("test", 1, 30).total)
        assertEquals(source, plugin.accountSummary()?.sourceId)
        assertEquals(p.id, plugin.userPlaylists(1, 30).items.single().id)
        assertEquals(a.id, plugin.savedAlbums(1, 30).items.single().id)
        assertEquals(ar.id, plugin.followedArtists(1, 30).items.single().id)
        assertEquals(p.id, plugin.homeFeed(1, 1, 1).recommendedPlaylists.single().id)
    }

    @Test fun reviewedTypedSearchDoesNotAdvertiseFullCatalog() = runBlocking {
        val candidate = provider(setOf(PluginCapability.Search, PluginCapability.Lyrics, PluginCapability.CatalogSearch)) {
            throw AssertionError("unreviewed or undeclared script method: $it")
        }
        val old = provider(setOf(PluginCapability.Search, PluginCapability.Lyrics)) { error(it) }
        val existing = provider(setOf(PluginCapability.Playlists, PluginCapability.Albums, PluginCapability.Artists)) { error(it) }
        listOf(PluginCapability.Playlists, PluginCapability.Albums, PluginCapability.Artists).forEach { cap ->
            assertTrue(candidate.supportsReviewedCatalogSearch(cap))
            assertEquals(PluginCapability.CatalogSearch, candidate.reviewedCatalogSearchCapability(cap))
            assertEquals(cap, candidate.reviewedCatalogSearchCapability(cap, reviewed = false))
            assertFalse(old.supportsReviewedCatalogSearch(cap))
            assertTrue(existing.supportsReviewedCatalogSearch(cap))
            assertEquals(cap, existing.reviewedCatalogSearchCapability(cap))
        }
        val row = MusicResourceId(source, "fixture")
        assertTrue(runCatching { candidate.searchAlbums("fixture", 1, 10) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { candidate.playlists(1, 10) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { candidate.playlistDetail(MusicPlaylistSummary(row, "Fixture"), 1, 10) }
            .exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { candidate.albumDetail(MusicAlbumSummary(row, "Fixture"), 1, 10) }
            .exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { candidate.artistDetail(MusicArtistSummary(row, "Fixture"), 1, 10) }
            .exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun syntheticPluginToggleUsesOneReadAndOneWriteAndKeepsTheCapabilityGate() = runBlocking {
        val track = MusicTrack(MusicResourceId(source, "track/1"), "Fixture", emptyList())
        val calls = mutableListOf<String>()
        val enabled = PluginMusicProvider(
            PluginManifest(source, "Fixture", "1.0.0", 1, "index.js", setOf(PluginCapability.Favorites), emptySet()),
            PluginInvoker { method, args ->
                calls += method
                assertEquals(track.id.value, args.getJSONObject(0).getString("id"))
                when (method) {
                    "isFavorite" -> "true"
                    "setFavorite" -> { assertFalse(args.getBoolean(1)); "null" }
                    else -> error(method)
                }
            },
        )
        assertFalse(enabled.toggleSystemControlFavorite(track) { error("Unexpected metadata fallback") })
        assertEquals(listOf("isFavorite", "setFavorite"), calls)
        val denied = provider(emptySet()) { error("Undeclared Favorites invoked the plugin") }
        assertTrue(runCatching { denied.toggleSystemControlFavorite(track) { false } }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun missingCapabilityNeverInvokesScriptAndCrossSourceInputIsRejected() = runBlocking {
        var calls = 0
        val plugin = provider(emptySet()) { calls++; "null" }
        try { plugin.playlists(1, 30); fail("unsupported operation succeeded") } catch (_: IllegalArgumentException) { }
        assertEquals(0, calls)
        val full = provider { calls++; "null" }
        val foreign = MusicTrack(MusicResourceId(MusicSource.Netease, "1"), "Test", emptyList())
        try { full.setFavorite(foreign, true); fail("foreign track accepted") } catch (_: IllegalArgumentException) { }
        assertEquals(0, calls)
    }

    @Test fun playlistWriteUsesOnlySourceLocalWritablePlaylists() = runBlocking {
        val calls = mutableListOf<String>()
        val manifest = PluginManifest(source, "Catalog", "1.0.0", 1, "index.js",
            setOf(PluginCapability.PlaylistWrite), emptySet())
        val plugin = PluginMusicProvider(manifest, PluginInvoker { method, args ->
            calls.add(method)
            when (method) {
                "writablePlaylists" -> page("""{"id":"folder/playlist:1","title":"Playlist"}""")
                "addTrackToPlaylist" -> {
                    assertEquals("track/1", args.getJSONObject(0).getString("id"))
                    assertEquals("folder/playlist:1", args.getString(1))
                    "null"
                }
                else -> error(method)
            }
        })
        val playlist = plugin.writablePlaylists(1, 30).items.single()
        val song = MusicTrack(MusicResourceId(source, "track/1"), "Test", listOf(MusicArtistRef(name = "Author")))
        assertEquals(source, playlist.id.sourceId)
        assertEquals(true, playlist.isEditable)
        plugin.addTrackToPlaylist(song, playlist)

        val foreignId = MusicResourceId(MusicSource.Netease, playlist.id.value)
        assertTrue(runCatching { plugin.addTrackToPlaylist(song, playlist.copy(id = foreignId)) }.isFailure)
        assertTrue(runCatching { plugin.addTrackToPlaylist(song, playlist.copy(isEditable = false)) }.isFailure)
        assertTrue(runCatching { plugin.addTrackToPlaylist(song.copy(id = foreignId), playlist) }.isFailure)
        val readOnly = provider(setOf(PluginCapability.Playlists)) { throw AssertionError("unexpected script call") }
        assertTrue(runCatching { readOnly.addTrackToPlaylist(song, playlist) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(listOf("writablePlaylists", "addTrackToPlaylist"), calls)
    }

    @Test fun playlistCreationKeepsSourceIdentityAndRequiresDeclaration() = runBlocking {
        val name = "My Playlist"
        val manifest = PluginManifest(source, "Catalog", "1.0.0", 1, "index.js",
            setOf(PluginCapability.PlaylistCreate), emptySet())
        val plugin = PluginMusicProvider(manifest, PluginInvoker { method, args ->
            assertEquals("createPlaylist", method)
            assertEquals(name, args.getString(0))
            """{"id":"new/playlist","title":"My Playlist"}"""
        })
        val result = plugin.createPlaylist(name)
        assertEquals(MusicResourceId(source, "new/playlist"), result.id)
        assertEquals(true, result.isEditable)
        assertTrue(runCatching { plugin.createPlaylist(" ") }.exceptionOrNull() is IllegalArgumentException)
        val readOnly = provider(emptySet()) { throw AssertionError("unexpected script call") }
        assertTrue(runCatching { readOnly.createPlaylist(name) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun playlistRenameRequiresAnEditablePlaylistFromTheSameSource() = runBlocking {
        val editable = """{"id":"playlist/1","title":"Before","isEditable":true}"""
        var writes = 0
        val plugin = provider(setOf(PluginCapability.Playlists, PluginCapability.PlaylistRename)) { method ->
            when (method) {
                "playlists" -> page(editable)
                "renamePlaylist" -> { writes++; "null" }
                else -> error(method)
            }
        }
        val playlist = plugin.playlists(1, 30).items.single()
        assertEquals(true, playlist.isEditable)
        plugin.renamePlaylist(playlist, "After")
        assertTrue(runCatching { plugin.renamePlaylist(playlist.copy(isEditable = false), "After") }.isFailure)
        assertTrue(runCatching { plugin.renamePlaylist(playlist.copy(id = MusicResourceId(MusicSource.Netease, "1")), "After") }.isFailure)
        assertTrue(runCatching { plugin.renamePlaylist(playlist, " ") }.isFailure)
        assertEquals(1, writes)
        val reader = provider(setOf(PluginCapability.Playlists)) { page(editable) }
        assertEquals(false, reader.playlists(1, 30).items.single().isEditable)
    }

    @Test fun playlistDeleteChecksDeclarationAndIdentity() = runBlocking {
        val item = """{"id":"owned/1","title":"Playlist","isEditable":true}"""
        val manifest = PluginManifest(source, "Catalog", "1.0.0", 1, "index.js",
            setOf(PluginCapability.Playlists, PluginCapability.PlaylistDelete), emptySet())
        var deletes = 0
        val plugin = PluginMusicProvider(manifest, PluginInvoker { method, args ->
            when (method) {
                "playlists" -> page(item)
                "deletePlaylist" -> {
                    assertEquals("owned/1", args.getString(0))
                    deletes++
                    "null"
                }
                else -> error(method)
            }
        })
        val playlist = plugin.playlists(1, 30).items.single()
        plugin.deletePlaylist(playlist)
        assertTrue(runCatching { plugin.deletePlaylist(playlist.copy(isEditable = false)) }.isFailure)
        assertTrue(runCatching { plugin.deletePlaylist(playlist.copy(id = MusicResourceId(MusicSource.Netease, "owned/1"))) }.isFailure)
        assertEquals(1, deletes)
    }

    @Test fun playlistDetailDistinguishesRepeatedTracks() = runBlocking {
        val summary = MusicPlaylistSummary(MusicResourceId(source, "p"), "Playlist")
        var members = """["member/1","member/2"]"""
        val plugin = provider { method ->
            assertEquals("playlistDetail", method)
            """{"summary":{"id":"p","title":"Playlist"},"tracks":${page("$track,$track")},"memberIds":$members}"""
        }
        val result = plugin.playlistDetail(summary, 1, 30)
        assertEquals(result.tracks.first().id, result.tracks.last().id)
        assertEquals(listOf("member/1", "member/2"), result.memberIds)
        members = """["member/1","member/1"]"""
        assertTrue(runCatching { plugin.playlistDetail(summary, 1, 30) }.isFailure)
        members = """["member/1"]"""
        assertTrue(runCatching { plugin.playlistDetail(summary, 1, 30) }.isFailure)
    }

    @Test fun removesOnlyTheSelectedPlaylistMember() = runBlocking {
        val manifest = PluginManifest(source, "Catalog", "1.0.0", 1, "index.js",
            setOf(PluginCapability.PlaylistRemoveMember), emptySet())
        var calls = 0
        val plugin = PluginMusicProvider(manifest, PluginInvoker { method, args ->
            assertEquals("removePlaylistMember", method)
            assertEquals("playlist/1", args.getString(0))
            assertEquals("member/2", args.getString(1))
            calls++
            "null"
        })
        val playlist = MusicPlaylistSummary(MusicResourceId(source, "playlist/1"), "Playlist", isEditable = true)
        plugin.removePlaylistMember(playlist, "member/2")
        assertTrue(runCatching { plugin.removePlaylistMember(playlist, " ") }.isFailure)
        assertTrue(runCatching { plugin.removePlaylistMember(playlist.copy(isEditable = false), "member/2") }.isFailure)
        assertEquals(1, calls)
    }

    @Test fun playlistReorderUsesDistinctMemberIds() = runBlocking {
        val manifest = PluginManifest(source, "Catalog", "1.0.0", 1, "index.js",
            setOf(PluginCapability.PlaylistReorder), emptySet())
        val plugin = PluginMusicProvider(manifest, PluginInvoker { method, args ->
            assertEquals("movePlaylistMember", method)
            assertEquals("playlist/1", args.getString(0))
            assertEquals("member/2", args.getString(1))
            assertEquals("member/1", args.getString(2))
            assertTrue(args.getBoolean(3))
            "null"
        })
        val playlist = MusicPlaylistSummary(MusicResourceId(source, "playlist/1"), "Playlist", isEditable = true)
        plugin.movePlaylistMember(playlist, "member/2", "member/1", true)
        assertTrue(runCatching { plugin.movePlaylistMember(playlist, "member/1", "member/1", true) }.isFailure)
    }

    @Test fun favoritesRequireBooleanStateAndVoidAcknowledgement() = runBlocking {
        var favorite = false
        val plugin = provider { method -> when (method) {
            "isFavorite" -> favorite.toString()
            "setFavorite" -> { favorite = true; "null" }
            else -> error(method)
        } }
        val input = MusicTrack(MusicResourceId(source, "1"), "Test", emptyList())
        assertFalse(plugin.isFavorite(input)); plugin.setFavorite(input, true); assertTrue(plugin.isFavorite(input))
        val invalid = provider { "\"true\"" }
        try { invalid.isFavorite(input); fail("coerced favorite state") } catch (_: IllegalArgumentException) { }
    }
}
