package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.TrackAvailability

internal fun LocalTrackRecord.toMusicTrack(): MusicTrack = MusicTrack(
    id = MusicResourceId(MusicSource.Local, fileKey),
    title = recognizedTitle ?: title.ifBlank { displayName },
    artists = listOf(MusicArtistRef(name = recognizedArtist ?: artist.ifBlank { "未知歌手" })),
    album = (recognizedAlbum ?: album).takeIf(String::isNotBlank)?.let { MusicAlbumRef(name = it, artworkUrl = recognizedArtworkUrl ?: artworkUri) },
    artworkUrl = recognizedArtworkUrl ?: artworkUri,
    durationMs = durationMs.takeIf { it > 0L },
    availability = TrackAvailability.Playable,
    providerMetadata = ProviderTrackMetadata.Local(contentUri = contentUri, fileKey = fileKey),
)

/** Snapshot the same saved favorites; playback still validates the local file when it is used. */
internal fun indexedLocalFavoriteTracks(records: List<LocalTrackRecord>): List<MusicTrack> =
    records.filter(LocalTrackRecord::isFavorite).map(LocalTrackRecord::toMusicTrack)
