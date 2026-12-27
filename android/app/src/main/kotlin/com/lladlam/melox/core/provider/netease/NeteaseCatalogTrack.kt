package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.SourceId

/** Map provider-neutral search results directly, not through the lossy single-artist legacy UI row. */
internal fun legacyNeteaseCatalogTrack(track: MusicTrack, pluginSource: SourceId, accepts: (String) -> Boolean): MusicTrack {
    fun id(resource: MusicResourceId): MusicResourceId {
        require(resource.sourceId == pluginSource && accepts(resource.value))
        val numeric = requireNotNull(resource.value.toLongOrNull()?.takeIf { it > 0 })
        return MusicResourceId(MusicSource.Netease, numeric.toString())
    }
    val songId = id(track.id)
    return MusicTrack(
        id = songId,
        title = track.title,
        artists = track.artists.map { it.copy(id = it.id?.let(::id)) },
        album = track.album?.let { it.copy(id = it.id?.let(::id)) },
        artworkUrl = track.artworkUrl,
        durationMs = track.durationMs,
        availability = track.availability,
        providerMetadata = ProviderTrackMetadata.Netease(songId.value.toLong()),
        bestQuality = track.bestQuality,
        bestBitrate = track.bestBitrate,
        isrc = track.isrc,
    )
}
