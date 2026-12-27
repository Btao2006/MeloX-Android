package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.TrackAvailability
import com.metrolist.innertube.models.AlbumItem
import com.metrolist.innertube.models.PlaylistItem
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.YTItem

/** The native liked-songs collection is readable but is not a regular editable playlist. */
internal const val LIKED_SONGS_PLAYLIST_ID = "LM"

internal fun SongItem.toMusicTrack() = MusicTrack(
    id = MusicResourceId(MusicSource.YouTubeMusic, id),
    title = title,
    artists = artists.map { MusicArtistRef(it.id?.let { id -> MusicResourceId(MusicSource.YouTubeMusic, id) }, it.name) },
    album = album?.let { MusicAlbumRef(MusicResourceId(MusicSource.YouTubeMusic, it.id), it.name) },
    artworkUrl = thumbnail,
    durationMs = duration?.takeIf { it > 0 }?.times(1000L),
    availability = TrackAvailability.Playable,
    providerMetadata = ProviderTrackMetadata.YouTube(videoId = id, setVideoId = setVideoId),
    bestQuality = AudioQualityTier.High,
    bestBitrate = 256_000,
)

internal fun PlaylistItem.toPlaylistSummary() = MusicPlaylistSummary(
    id = MusicResourceId(MusicSource.YouTubeMusic, id),
    title = title,
    artworkUrl = thumbnail,
    creatorName = author?.name,
    trackCount = songCountText?.filter(Char::isDigit)?.toIntOrNull(),
    isEditable = isEditable && id != LIKED_SONGS_PLAYLIST_ID,
)

/** Project a native page before its transport-specific rows reach the home orchestrator. */
internal fun projectYouTubeHomeMedia(items: Sequence<YTItem>, continuation: String?): YouTubeHomeMediaPage {
    val playlists = mutableListOf<MusicPlaylistSummary>()
    val tracks = mutableListOf<MusicTrack>()
    items.forEach { item ->
        when (item) {
            is SongItem -> tracks += item.toMusicTrack()
            is PlaylistItem -> playlists += item.toPlaylistSummary()
            is AlbumItem -> playlists += MusicPlaylistSummary(
                id = MusicResourceId(MusicSource.YouTubeMusic, item.playlistId),
                title = item.title,
                artworkUrl = item.thumbnail,
                creatorName = item.artists?.joinToString(", ") { it.name },
            )
            else -> Unit
        }
    }
    return YouTubeHomeMediaPage(playlists, tracks, continuation)
}
