package com.lladlam.melox.core.provider.spotify

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LegacyLocatorCodec
import com.lladlam.melox.core.music.provider.locatorWriter

internal val spotifyLocator = LegacyLocatorCodec(
    sources = setOf(MusicSource.Spotify),
    decode = { id, query -> ProviderTrackMetadata.Spotify(id, query("spotifyIsrc")?.takeIf(String::isNotBlank)) },
    writer = locatorWriter<ProviderTrackMetadata.Spotify> { row, track, add ->
        add("spotifyTitle",track.title); add("spotifyArtists",track.artists.joinToString("\u001f") { it.name })
        track.durationMs?.let { add("spotifyDurationMs",it.toString()) }; row.isrc?.takeIf(String::isNotBlank)?.let { add("spotifyIsrc",it) }
    },
)
