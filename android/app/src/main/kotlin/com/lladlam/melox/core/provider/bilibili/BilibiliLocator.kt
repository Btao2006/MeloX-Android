package com.lladlam.melox.core.provider.bilibili

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LegacyLocatorCodec
import java.io.IOException

internal val bilibiliLocator = LegacyLocatorCodec(
    sources = setOf(MusicSource.Bilibili),
    decode = { id, _ ->
        val (bvid, cid) = parseBilibiliMediaIdentity(id) ?: throw IOException("Invalid Bilibili track ID")
        ProviderTrackMetadata.Bilibili(bvid, cid)
    },
)
