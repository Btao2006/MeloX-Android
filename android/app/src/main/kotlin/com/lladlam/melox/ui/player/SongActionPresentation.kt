package com.lladlam.melox.ui.player

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.provider.legacySongActions
import com.lladlam.melox.core.plugin.PluginTrackLink

/** Data-only song-menu presentation. No provider lookup, account, or playback. */
internal fun songActionFallbackMetadata(identity: MusicResourceId): ProviderTrackMetadata =
    legacySongActions.fallbackMetadata(identity)

internal fun songActionShareText(track: MusicTrack, identity: MusicResourceId, untitled: String): String {
    return buildString {
        append(track.title.ifBlank { untitled })
        if (track.artists.isNotEmpty()) append(" · ").append(track.artistText)
        val link = if (identity.sourceId.builtIn == null) PluginTrackLink.create(identity, track.title)
            else legacySongActions.publicLink(identity)
        link?.let { append('\n').append(it) }
    }
}
