package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.provider.lanMediaReadGuard
import com.lladlam.melox.core.music.provider.BoundLanPlayback
import com.lladlam.melox.core.music.provider.LinkedLanPlaybackAdapter
import com.lladlam.melox.core.music.provider.MusicCapability

/** Native server identity, approved archive, LAN stamp and selected account are pinned together.
 * No other account or server is considered if any part changes. */
internal val jellyfinLinkedPlayback = LinkedLanPlaybackAdapter { context, track, quality, expected, registry ->
    val route = LegacyJellyfinSearch.playback
    if (track.id.sourceId.builtIn != MusicSource.Jellyfin || expected != route.source || !route.accepts(track.id.value))
        return@LinkedLanPlaybackAdapter null
    val snapshot = JellyfinSessionStore.snapshot(context)
    val legacy = JellyfinSessionStore.decode(snapshot)
    val item = track.copy(id = LegacyJellyfinSearch.pluginId(track.id))
    LegacyJellyfinSearch.readScoped(context, route, { legacy }, MusicCapability.Playback,
        sessionCurrent = { JellyfinSessionStore.snapshot(context) == snapshot }) { plugin, stillCurrent ->
        val generation = registry.generation
        val current = lanMediaReadGuard(plugin, generation, { registry.generation }, { registry[expected] }, stillCurrent)
        if (!current()) return@readScoped null
        val audio = plugin.resolvePlayback(item,quality,current) as? PlaybackResolution.Playable ?: return@readScoped null
        if (audio.credentialReference != "active" || !current()) return@readScoped null
        BoundLanPlayback(plugin,audio,generation,current)
    }
}
