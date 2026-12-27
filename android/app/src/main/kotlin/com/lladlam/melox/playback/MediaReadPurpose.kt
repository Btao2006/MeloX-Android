package com.lladlam.melox.playback

import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.music.model.AudioQualityTier

/** Purpose travels with the source, never in a signed URL or a global mutable setting. */
internal enum class MediaReadPurpose {
    Playback, Prefetch, Analysis;

    val publishesQuality: Boolean get() = this == Playback

    inline fun neteaseQuality(playback: () -> MusicQuality): MusicQuality =
        if (this == Analysis) MusicQuality.Standard else playback()

    inline fun providerQuality(playback: () -> AudioQualityTier): AudioQualityTier =
        if (this == Analysis) AudioQualityTier.Standard else playback()
}
