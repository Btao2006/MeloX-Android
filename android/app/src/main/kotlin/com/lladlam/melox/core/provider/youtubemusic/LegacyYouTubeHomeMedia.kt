package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicHomeFeed
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicTrack
import kotlinx.coroutines.CancellationException

internal data class YouTubeHomeMediaPage(
    val playlists: List<MusicPlaylistSummary>,
    val tracks: List<MusicTrack>,
    val continuation: String?,
)

/** Temporary native home fallback, independent of renderer rows and caller orchestration. */
internal class LegacyYouTubeHomeMedia(
    private val prepare: () -> Unit,
    private val load: suspend (String?) -> Result<YouTubeHomeMediaPage>,
) {
    suspend fun read(playlistLimit: Int, trackLimit: Int): MusicHomeFeed {
        prepare()
        var current = load(null).getOrThrow()
        val playlists = linkedMapOf<MusicResourceId, MusicPlaylistSummary>()
        val tracks = linkedMapOf<MusicResourceId, MusicTrack>()
        fun collect(page: YouTubeHomeMediaPage) {
            page.playlists.forEach { playlists.putIfAbsent(it.id, it) }
            page.tracks.forEach { tracks.putIfAbsent(it.id, it) }
        }
        collect(current)

        val visited = mutableSetOf<String>()
        while ((playlists.size < playlistLimit || tracks.size < trackLimit) && visited.size < 8) {
            val cursor = current.continuation ?: break
            if (!visited.add(cursor)) break
            val next = load(cursor)
            next.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            current = next.getOrNull() ?: break
            collect(current)
        }
        return MusicHomeFeed(recommendedPlaylists = playlists.values.toList(), newSongs = tracks.values.toList())
    }
}
