package com.lladlam.melox.playback

import android.net.Uri
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.legacyLocatorCatalog

/** Historic locator payload. Parsing a locator grants no session, stream or filesystem access. */
internal object LegacyTrackLocator {
    private const val MeloXScheme = "melox"
    private const val ProviderTrackHost = "track"
    private const val QualityQuery = "qualityTier"
    private const val TrackTitleQuery = "trackTitle"
    private const val TrackArtistsQuery = "trackArtists"
    private const val TrackDurationQuery = "trackDurationMs"

    fun decode(uri: Uri, id: MusicResourceId): ProviderTrackMetadata =
        legacyLocatorCatalog.decode(id, uri::getQueryParameter)

    fun uriForTrack(
        track: MusicTrack,
        quality: AudioQualityTier,
    ): Uri = Uri.Builder()
        .scheme(MeloXScheme)
        .authority(ProviderTrackHost)
        .appendPath(track.id.sourceId.value)
        .appendPath(track.id.value)
        .appendQueryParameter(QualityQuery, quality.name)
        .appendQueryParameter(TrackTitleQuery, track.title)
        .appendQueryParameter(TrackArtistsQuery, track.artists.joinToString("\u001f") { it.name })
        .apply { track.durationMs?.let { appendQueryParameter(TrackDurationQuery, it.toString()) } }
        .apply { if (track.id.sourceId.builtIn == null) appendQueryParameter("standardTrack",
            com.lladlam.melox.core.music.model.MeloXTrackJson.encode(track).toString()) }
        .apply { legacyLocatorCatalog.encode(track) { name, value -> appendQueryParameter(name, value) } }
        .build()
}
