package com.lladlam.melox.playback

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider

/** This is a scheduling hint, never a file lease or Android media permission check. */
internal fun canAttemptOfflineAutoMix(
    hasLocalAudio: Boolean,
    sourceId: () -> SourceId?,
    provider: (SourceId) -> MusicProvider?,
): Boolean {
    if (hasLocalAudio) return true
    val source = sourceId() ?: return false
    if (source.builtIn != null) return source.builtIn == MusicSource.Local
    val selected = provider(source) ?: return false
    return selected.sourceId == source && selected.supports(MusicCapability.IndexedLocalLibrary)
}
