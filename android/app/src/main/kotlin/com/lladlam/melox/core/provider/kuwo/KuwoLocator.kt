package com.lladlam.melox.core.provider.kuwo

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LegacyLocatorCodec
import java.io.IOException

internal val kuwoLocator = LegacyLocatorCodec(
    sources = setOf(MusicSource.Kuwo),
    decode = { id, _ -> ProviderTrackMetadata.Kuwo(id.toLongOrNull() ?: throw IOException("Invalid Kuwo track ID: $id")) },
)
