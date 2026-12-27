package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LegacyLocatorCodec
import com.lladlam.melox.core.music.provider.locatorWriter

internal val localLocator = LegacyLocatorCodec(
    sources = setOf(MusicSource.Local),
    decode = { id, query -> ProviderTrackMetadata.Local(query("localContentUri").orEmpty(), id) },
    writer = locatorWriter<ProviderTrackMetadata.Local> { row, _, add -> add("localContentUri",row.contentUri) },
)
