package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.favoriteTracksForImport
import com.lladlam.melox.core.music.provider.loadAllAlbumTracks
import com.lladlam.melox.core.music.provider.loadAllArtistTracks
import com.lladlam.melox.core.music.provider.loadAllPlaylistTracks
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Collections
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class JellyfinHttpTest {
    @Test
    fun authorizedHttpLoginAndSubsequentSessionRequestsUseOriginalHost() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests = Collections.synchronizedList(mutableListOf<Triple<String, String?, String?>>())
        server.createContext("/") { exchange ->
            requests.add(Triple(exchange.requestURI.path, exchange.requestHeaders.getFirst("Host"), exchange.requestHeaders.getFirst("X-Emby-Token")))
            exchange.requestBody.readBytes()
            val body = when (exchange.requestURI.path) {
                "/Users/AuthenticateByName" -> """{"User":{"Id":"user","Name":"test"},"AccessToken":"token"}"""
                "/System/Info/Public" -> """{"Id":"server","ServerName":"Jellyfin"}"""
                else -> """{"Items":[]}"""
            }.toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = OkHttpClient.Builder().dns(Dns { listOf(InetAddress.getByName("127.0.0.1")) }).build()
            val url = "http://jellyfin.test:${server.address.port}"
            val session = JellyfinApiClient(base, trustUserServer = true).authenticate(url, "test", "password")
            assertTrue(session.trustUserServer)
            JellyfinApiClient(base).get(session, "/Users/user/Items")
            assertEquals(3, requests.size)
            assertTrue(requests.all { it.second == "jellyfin.test:${server.address.port}" })
            assertEquals("token", requests.last().third)
            assertTrue(runCatching { JellyfinApiClient(base).authenticate(url, "test", "password") }.isFailure)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun rollbackEditsUseMemberIdsWhenTheSameTrackOccursTwice() = runBlocking {
        val calls = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            synchronized(calls) { calls += "${request.method} ${request.url.encodedPath} ${request.url.query.orEmpty()}" }
            val body = if (request.method == "GET") {
                """{"Items":[{"Id":"audio","Name":"Track","PlaylistItemId":"first"},{"Id":"audio","Name":"Track","PlaylistItemId":"second"}]}"""
            } else "{}"
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val session = JellyfinSession("https://jellyfin.test", "fixture", "user")
        val provider = JellyfinProvider({ session }, client)
        val playlist = MusicPlaylistSummary(MusicResourceId(MusicSource.Jellyfin, "playlist"), "Playlist")
        val detail = provider.playlistDetail(playlist, 1, 100)
        assertEquals(listOf("first", "second"), detail.memberIds)
        assertEquals(detail.tracks[0].id, detail.tracks[1].id)
        provider.movePlaylistMember(playlist, "second", "first", before = true)
        provider.removePlaylistMember(playlist, "second")
        assertEquals(listOf(
            "POST /Playlists/playlist/Items/second/Move/0 ",
            "DELETE /Playlists/playlist/Items EntryIds=second&UserId=user",
        ), calls.filterNot { it.startsWith("GET ") })
    }

    @Test
    fun favoriteStateUsesTheSignedInUserAndRejectsMissingState() = runBlocking {
        var body = """{"UserData":{"IsFavorite":true}}"""
        val session = JellyfinSession("https://jellyfin.test", "fixture", "user")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/Users/user/Items/audio", request.url.encodedPath)
            assertEquals("fixture", request.header("X-Emby-Token"))
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val provider = JellyfinProvider({ session }, client)
        val track = MusicTrack(MusicResourceId(MusicSource.Jellyfin, "audio"), "Track", emptyList())
        assertTrue(provider.isFavorite(track))
        body = """{"UserData":{"IsFavorite":false}}"""
        assertFalse(provider.isFavorite(track))
        body = "{}"
        assertTrue(runCatching { provider.isFavorite(track) }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun legacyCollectionsContinueWithoutServerTotals() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val start = requireNotNull(request.url.queryParameter("StartIndex")).toInt()
            val limit = requireNotNull(request.url.queryParameter("Limit")).toInt()
            val items = (start until minOf(start + limit, 101)).joinToString(",") { index ->
                """{"Id":"song-$index","PlaylistItemId":"member-$index"}"""
            }
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body("""{"Items":[$items]}""".toResponseBody()).build()
        }.build()
        val provider = JellyfinProvider({ JellyfinSession("https://jellyfin.test", "fixture", "user") }, client)
        val playlist = MusicPlaylistSummary(MusicResourceId(MusicSource.Jellyfin, "playlist"), "Playlist")
        val detail = provider.loadAllPlaylistTracks(playlist, pageSize = 100)
        assertEquals(101, detail.tracks.size)
        assertEquals("member-100", detail.memberIds?.last())
        val album = MusicAlbumSummary(MusicResourceId(MusicSource.Jellyfin, "album"), "Album")
        assertEquals(101, provider.loadAllAlbumTracks(album).tracks.size)
    }

    @Test
    fun playlistCollectionKeepsLegacyIdsAndDuplicateMembersAcrossPages() = runBlocking {
        val starts = mutableListOf<Int>()
        val session = JellyfinSession("https://jellyfin.test", "fixture", "user")
        val ids = listOf("audio-a", "audio-b", "audio-a")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/Playlists/playlist/Items", request.url.encodedPath)
            assertEquals("user", request.url.queryParameter("UserId"))
            val start = requireNotNull(request.url.queryParameter("StartIndex")).toInt()
            starts += start
            val items = ids.drop(start).take(2).mapIndexed { i, id ->
                """{"Id":"$id","PlaylistItemId":"member-${start + i}"}"""
            }.joinToString(",")
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body("""{"Items":[$items],"TotalRecordCount":3}""".toResponseBody()).build()
        }.build()
        val summary = MusicPlaylistSummary(MusicResourceId(MusicSource.Jellyfin, "playlist"), "Test")
        val result = JellyfinProvider({ session }, client).loadAllPlaylistTracks(summary, pageSize = 2)
        assertEquals(listOf(0, 2), starts)
        assertEquals(ids.map { MusicResourceId(MusicSource.Jellyfin, it) }, result.tracks.map { it.id })
        assertEquals(listOf("member-0", "member-1", "member-2"), result.memberIds)
    }

    @Test
    fun lockScreenToggleDoesNotWriteIfServerSwitchesWhileReading() = runBlocking {
        val calls = mutableListOf<String>()
        val first = JellyfinSession("https://jellyfin.test/proxy-a", "fixture-a", "user")
        var current = first
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            calls += "${request.method} ${request.url.encodedPath}"
            if (request.method == "GET") {
                current = first.copy(serverUrl = "https://jellyfin.test/proxy-b", accessToken = "fixture-b")
            }
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body("""{"UserData":{"IsFavorite":false}}""".toResponseBody()).build()
        }.build()
        val track = MusicTrack(MusicResourceId(MusicSource.Jellyfin, "audio"), "Fixture", emptyList())
        val failure = runCatching { JellyfinProvider({ current }, client).toggleFavorite(track) }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals(listOf("GET /proxy-a/Users/user/Items/audio"), calls)
    }

    @Test
    fun explicitFavoriteImportUsesNativeUserButDoesNotStoreAnInlineCredential() = runBlocking {
        val session = JellyfinSession("https://jellyfin.test/proxy", "fixture-auth", "user")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/proxy/Users/user/Items", request.url.encodedPath)
            assertEquals("fixture-auth", request.header("X-Emby-Token"))
            assertEquals("true", request.url.queryParameter("IsFavorite"))
            assertEquals("true", request.url.queryParameter("EnableUserData"))
            val body = """{"TotalRecordCount":1,"Items":[{"Id":"audio","Name":"Favorite","UserData":{"IsFavorite":true}}]}"""
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val provider: MusicProvider = JellyfinProvider({ session }, client)
        val imported = provider.favoriteTracksForImport().single()
        assertEquals(MusicResourceId(MusicSource.Jellyfin, "audio"), imported.id)
        assertNull(imported.artworkUrl)
        assertFalse(com.lladlam.melox.core.music.model.MeloXTrackJson.encode(imported).toString().contains("fixture-auth"))
    }

    @Test
    fun artistCollectionRejectsSecondPageAfterAccountChangesWithoutQueryingNewAccount() = runBlocking {
        val original = JellyfinSession("https://jellyfin.test", "fixture-a", "user-a")
        var current = original
        val clientCalls = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val offset = requireNotNull(request.url.queryParameter("StartIndex")).toInt()
            clientCalls += request.url.encodedPath + ":" + offset
            if (offset == 2) current = original.copy(accessToken = "fixture-b", userId = "user-b")
            val items = (offset until offset + 2).joinToString(",") { """{"Id":"item-$it","Name":"Fixture"}""" }
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body("""{"Items":[$items],"TotalRecordCount":4}""".toResponseBody()).build()
        }.build()
        val artist = MusicArtistSummary(MusicResourceId(MusicSource.Jellyfin, "artist"), "Fixture")
        val throwable = runCatching {
            JellyfinProvider({ current }, client).loadAllArtistTracks(artist, pageSize = 2)
        }.exceptionOrNull()
        assertTrue(throwable is IllegalStateException)
        assertEquals(listOf("/Users/user-a/Items:0", "/Users/user-a/Items:2"), clientCalls)
    }

}
