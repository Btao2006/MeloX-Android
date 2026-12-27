package com.lladlam.melox.core.provider.bilibili

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.SourceId

/** Rebind the persisted video/part ID without upgrading its advertised availability or quality. */
internal object BilibiliLegacyCatalogTrack {
    val identity = Regex("(BV[A-Za-z0-9]{10}):([1-9][0-9]{0,15})")

    fun project(track: MusicTrack, source: SourceId): MusicTrack {
        require(track.id.sourceId == source)
        val parts = requireNotNull(identity.matchEntire(track.id.value))
        return track.copy(id = MusicResourceId(MusicSource.Bilibili, track.id.value),
            providerMetadata = ProviderTrackMetadata.Bilibili(parts.groupValues[1], parts.groupValues[2].toLong()))
    }
}
