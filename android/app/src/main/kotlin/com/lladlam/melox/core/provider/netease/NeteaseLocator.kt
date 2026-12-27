package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LegacyLocatorCodec
import java.io.IOException

internal val neteaseLocator = LegacyLocatorCodec(
    sources = setOf(MusicSource.Netease),
    decode = { id, _ -> ProviderTrackMetadata.Netease(id.toLongOrNull() ?: throw IOException("Invalid NetEase track ID: $id")) },
)
