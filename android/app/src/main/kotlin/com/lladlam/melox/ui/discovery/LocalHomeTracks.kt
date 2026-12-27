package com.lladlam.melox.ui.discovery

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import com.lladlam.melox.core.music.provider.indexedLocalTracks
import kotlinx.coroutines.CancellationException

/** Seed Home from the legacy local index; explicit plugin pages use the same source-bound reader. */
internal suspend fun localHomeTracks(registry: MusicProviderRegistry): List<MusicTrack> = try {
    indexedLocalTracks(registry, SourceId.fromBuiltIn(MusicSource.Local), page = 1, pageSize = 1000)?.items.orEmpty()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    emptyList() // Other Home recommendations do not require a readable local index.
}
