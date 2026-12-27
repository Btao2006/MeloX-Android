package com.lladlam.melox.core.provider.applemusic

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LegacyLocatorCodec
import com.lladlam.melox.core.music.provider.locatorWriter

internal val applemusicLocator = LegacyLocatorCodec(
    sources = setOf(MusicSource.AppleMusic),
    decode = { id, query -> ProviderTrackMetadata.AppleMusic(id, query("appleStorefront").orEmpty().ifBlank { "us" }, query("applePreviewUrl")?.takeIf(String::isNotBlank)) },
    writer = locatorWriter<ProviderTrackMetadata.AppleMusic> { row, _, add ->
        add("appleStorefront",row.storefront); row.previewUrl?.takeIf(String::isNotBlank)?.let { add("applePreviewUrl",it) }
    },
)
