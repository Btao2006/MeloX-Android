package com.lladlam.melox.core.provider.netease

import android.content.Context
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.library.NeteaseLibraryClient
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.PlaylistTransfer
import com.lladlam.melox.core.network.NeteaseMusicOperationsClient
import com.lladlam.melox.core.network.NeteaseSearchClient
import okhttp3.OkHttpClient

/** Preserve the old private destination visibility; never rebind mid-transfer or replay a write. */
internal class NeteasePlaylistTransfer(readCookie: () -> String, http: OkHttpClient, context: Context?) : PlaylistTransfer {
    private val initial = readCookie()
    private val stillSame = { NeteaseSessionStore.containsMusicU(initial) && readCookie() == initial }
    override fun current() = stillSame()
    private fun cookie() = initial.also { check(current()) { "网易云账号已变更，请刷新" } }
    private val library = NeteaseLibraryClient(::cookie, http, context)
    private val operations = NeteaseMusicOperationsClient(::cookie, http, context)
    private val search = NeteaseSearchClient(http, ::cookie)

    private fun key(id: MusicResourceId): Long {
        require(id.sourceId.builtIn == MusicSource.Netease)
        return requireNotNull(id.value.toLongOrNull()?.takeIf { it > 0L })
    }
    private fun NeteasePlaylistSummary.summary() = MusicPlaylistSummary(
        MusicResourceId(MusicSource.Netease, id.toString()), name, coverUrl, creatorName, trackCount = trackCount,
    )

    override suspend fun playlists(): List<MusicPlaylistSummary> {
        val profile = search.accountProfile(cookie())
        cookie()
        return library.userPlaylistsBlocking(profile.userId).map { it.summary() }.also { cookie() }
    }
    override suspend fun tracks(playlist: MusicPlaylistSummary): List<MusicTrack> {
        cookie()
        return library.playlistDetail(key(playlist.id)).songs.map { song ->
            MusicTrack(MusicResourceId(MusicSource.Netease, song.id.toString()), song.name,
                song.artists.split(" / ").filter(String::isNotBlank).map { MusicArtistRef(name = it) },
                durationMs = song.durationMs.takeIf { it > 0 })
        }.also { cookie() }
    }
    override suspend fun createDestination(title: String): MusicPlaylistSummary {
        cookie()
        return operations.createPlaylist(title, privatePlaylist = true).summary().also { cookie() }
    }
    override suspend fun append(track: MusicTrack, destination: MusicPlaylistSummary) {
        cookie()
        operations.addSongToPlaylist(key(track.id), key(destination.id))
        cookie()
    }
}
