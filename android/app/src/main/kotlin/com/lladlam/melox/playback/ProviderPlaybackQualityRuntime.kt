package com.lladlam.melox.playback

import com.lladlam.melox.core.audio.MusicQualityRuntime
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicResourceId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Only a playback open publishes provider results, never a speculative URL lookup. */
object ProviderPlaybackQualityRuntime {
    internal data class QualityRecord(
        val requested: AudioQualityTier,
        val actual: AudioQualityTier?,
        val bitrate: Int?,
        val format: String?,
    )

    private val current = MutableStateFlow<Map<MusicResourceId, QualityRecord>>(emptyMap())
    internal val reports = current.asStateFlow()

    @Synchronized
    fun recordActual(
        id: MusicResourceId,
        requested: AudioQualityTier,
        actual: AudioQualityTier?,
        bitrate: Int? = null,
        format: String? = null,
    ) {
        if (requested != MusicQualityRuntime.selected.toCommonTier()) return
        val record = QualityRecord(requested, actual, bitrate, format)
        if (current.value[id] == record) return
        val next = LinkedHashMap(current.value)
        next.remove(id)
        next[id] = record
        if (next.size > 96) next.remove(next.keys.first())
        current.value = next
    }

    fun actualFor(id: MusicResourceId?): AudioQualityTier? = id?.let { current.value[it] }
        ?.takeIf { it.requested == MusicQualityRuntime.selected.toCommonTier() }?.actual

    @Synchronized
    fun clear(id: MusicResourceId? = null) {
        current.value = if (id == null) emptyMap() else current.value - id
    }
}
