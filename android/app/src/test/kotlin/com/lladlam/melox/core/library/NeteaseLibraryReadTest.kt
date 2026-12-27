package com.lladlam.melox.core.library

import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.network.NeteaseRequestException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class NeteaseLibraryReadTest {
    private val requests = mutableListOf<String>()
    private val missing = """{"code":404,"message":"成功"}"""
    private val songs = """{"code":200,"songs":[{"id":7,"name":"Favorite"}]}"""
    private val recent = """{"code":200,"data":{"list":[{"data":{"id":8,"name":"Recent"}}]}}"""

    private fun client(reply: (String) -> String): NeteaseLibraryClient {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            requests += path
            val body = when (path) {
                "/eapi/user/playlist" -> """{"code":200,"playlist":[{"id":12,"name":"Playlist"}]}"""
                "/eapi/song/like/get" -> """{"code":200,"ids":[7]}"""
                else -> reply(path)
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        return NeteaseLibraryClient({ "MUSIC_U=test" }, http)
    }

    @Test
    fun missingWebRoutesFallBackToMobileReads() = runBlocking {
        val library = client { path ->
            when (path) {
                "/weapi/v3/song/detail", "/weapi/play-record/song/list" -> missing
                "/eapi/v3/song/detail" -> songs
                "/eapi/play-record/song/list" -> recent
                else -> error("Unexpected request: $path")
            }
        }.snapshot(42)
        assertEquals(listOf(7L), library.likedSongs.map { it.id })
        assertEquals(listOf(8L), library.recentSongs.map { it.id })
        assertEquals(6, requests.size)
    }

    @Test
    fun unavailableHistoryKeepsCachedHistoryAndFreshFavorites() = runBlocking {
        val cached = listOf(SearchSong(9, "Cached", "Artist", "Album", artworkUrl = null))
        val library = client { path ->
            when (path) {
                "/weapi/v3/song/detail" -> songs
                "/weapi/play-record/song/list" -> missing
                "/eapi/play-record/song/list" -> throw IOException("offline")
                else -> error("Unexpected request: $path")
            }
        }.snapshot(42, cachedRecentSongs = cached)
        assertEquals(listOf(12L), library.playlists.map { it.id })
        assertEquals(listOf(7L), library.likedSongs.map { it.id })
        assertEquals(cached, library.recentSongs)
    }

    @Test
    fun emptyHistoryFromServerSupersedesCache() = runBlocking {
        val cached = listOf(SearchSong(9, "Cached", "Artist", "Album", artworkUrl = null))
        val library = client { path ->
            if (path == "/weapi/v3/song/detail") songs else """{"code":200,"data":{"list":[]}}"""
        }.snapshot(42, cachedRecentSongs = cached)
        assertEquals(emptyList<SearchSong>(), library.recentSongs)
        assertEquals(4, requests.size)
    }

    @Test
    fun songDetailAuthFailureIsNotRetriedOrTreatedAsEmptyFavorites() {
        val failure = assertThrows(NeteaseRequestException::class.java) {
            runBlocking { client { """{"code":401,"message":"Login required","private":"hidden"}""" }.snapshot(42) }
        }
        assertEquals(401, failure.code)
        assertFalse(failure.message.orEmpty().contains("hidden"))
        assertEquals("/weapi/v3/song/detail", requests.last())
        assertEquals(3, requests.size)
    }

    @Test
    fun cancelledHistoryReadStillCancelsSnapshot() {
        assertThrows(CancellationException::class.java) {
            runBlocking {
                client { path ->
                    if (path == "/weapi/v3/song/detail") songs else throw CancellationException()
                }.snapshot(42)
            }
        }
    }
}
