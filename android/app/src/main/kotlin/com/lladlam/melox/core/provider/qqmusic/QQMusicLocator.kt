package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LegacyLocatorCodec
import com.lladlam.melox.core.music.provider.locatorWriter

internal val qqmusicLocator = LegacyLocatorCodec(
    sources = setOf(MusicSource.QQMusic),
    decode = { id, query -> ProviderTrackMetadata.QQMusic(id, query("qqMediaMid")?.takeIf(String::isNotBlank), query("qqNumericId")?.toLongOrNull()) },
    writer = locatorWriter<ProviderTrackMetadata.QQMusic> { row, _, add ->
        row.mediaMid?.takeIf(String::isNotBlank)?.let { add("qqMediaMid", it) }; row.numericSongId?.let { add("qqNumericId", it.toString()) }
    },
)
