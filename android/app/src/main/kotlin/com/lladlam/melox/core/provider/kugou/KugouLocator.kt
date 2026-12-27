package com.lladlam.melox.core.provider.kugou

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LegacyLocatorCodec
import com.lladlam.melox.core.music.provider.locatorWriter

internal val kugouLocator = LegacyLocatorCodec(
    sources = setOf(MusicSource.Kugou, MusicSource.KugouLite),
    decode = { id, query -> ProviderTrackMetadata.Kugou(id, query("kgAlbumAudioId")?.toLongOrNull(), query("kgAlbumId")?.takeIf(String::isNotBlank)) },
    writer = locatorWriter<ProviderTrackMetadata.Kugou> { row, _, add ->
        row.albumAudioId?.let { add("kgAlbumAudioId",it.toString()) }; row.albumId?.takeIf(String::isNotBlank)?.let { add("kgAlbumId",it) }
    },
)
