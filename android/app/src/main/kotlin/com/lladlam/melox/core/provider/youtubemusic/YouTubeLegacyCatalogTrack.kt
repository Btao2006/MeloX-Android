package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.SourceId

private val legacyYouTubeBrowseId = Regex("[A-Za-z0-9_-]{1,160}")

/** Mapping a catalog identity does not confer playback rights or a particular audio tier. */
internal fun legacyYouTubeCatalogTrack(track: MusicTrack, pluginSource: SourceId, acceptsVideo: (String) -> Boolean): MusicTrack {
    require(track.id.sourceId == pluginSource && acceptsVideo(track.id.value))
    fun legacy(id: MusicResourceId): MusicResourceId {
        require(id.sourceId == pluginSource && legacyYouTubeBrowseId.matches(id.value))
        return MusicResourceId(MusicSource.YouTubeMusic, id.value)
    }
    return track.copy(
        id = legacy(track.id),
        artists = track.artists.map { it.copy(id = it.id?.let(::legacy)) },
        album = track.album?.let { it.copy(id = it.id?.let(::legacy)) },
        providerMetadata = ProviderTrackMetadata.YouTube(videoId = track.id.value),
    )
}
