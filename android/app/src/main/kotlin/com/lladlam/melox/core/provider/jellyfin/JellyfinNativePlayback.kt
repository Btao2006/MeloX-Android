package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.model.rank

/** Bind the authenticated fallback stream to the legacy session that produced it. */
internal fun resolveJellyfinNativePlayback(
    track: MusicTrack,
    quality: AudioQualityTier,
    session: JellyfinSession,
    current: () -> Boolean,
): PlaybackResolution.Playable {
    check(current()) { "Jellyfin 会话已切换" }
    val bitrateCap = when (quality) {
        AudioQualityTier.Standard -> 128_000
        AudioQualityTier.High -> 320_000
        else -> null
    }
    val url = buildString {
        append("${session.baseUrl}/Audio/${track.id.value}/universal")
        if (bitrateCap != null) append("?MaxStreamingBitrate=$bitrateCap")
    }
    return PlaybackResolution.Playable(
        url = url,
        requestHeaders = mapOf("X-Emby-Token" to session.accessToken),
        requestedQuality = quality,
        actualQuality = listOfNotNull(track.bestQuality, quality).minBy { it.rank() },
        format = "audio",
        nativeMediaCurrent = current,
    )
}
