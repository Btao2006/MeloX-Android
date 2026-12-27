package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.plugin.PluginMusicProvider

/** Private LAN compatibility playback only. No URL, credentials or media request from a plugin
 * can become a host transport grant through this adapter without the caller validating the lease. */
internal class BoundLanPlayback(
    val plugin: PluginMusicProvider,
    val resolution: PlaybackResolution.Playable,
    val generation: Long,
    val current: () -> Boolean,
)
internal fun interface LinkedLanPlaybackAdapter {
    suspend fun bind(context: Context, track: MusicTrack, quality: AudioQualityTier,
        expected: SourceId, registry: MusicProviderRegistry): BoundLanPlayback?
}
