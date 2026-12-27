package com.lladlam.melox.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.C
import androidx.media3.common.Player
import com.lladlam.melox.R
import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.audio.MusicQualityRuntime
import com.lladlam.melox.core.audio.resolveDisplayedQuality
import com.lladlam.melox.core.download.MeloXDownloadStore
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.playback.PlaybackTrackIdentity
import com.lladlam.melox.playback.ProviderPlaybackQualityRuntime
import com.lladlam.melox.playback.toCommonTier

/** Only selected input formats count. The output device and the catalog do not describe the stream. */
internal data class PlaybackTrackAudio(
    val mime: String?, val sampleRate: Int, val channels: Int, val averageBitrate: Int,
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun Player.selectedAudio(): PlaybackTrackAudio? {
    if (!isCommandAvailable(Player.COMMAND_GET_TRACKS)) return null
    for (group in currentTracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (index in 0 until group.length) {
            if (!group.isTrackSelected(index)) continue
            val format = group.getTrackFormat(index)
            return PlaybackTrackAudio(format.sampleMimeType, format.sampleRate, format.channelCount, format.averageBitrate)
        }
    }
    return null
}

private fun audioFormat(value: String?): String? = when (value?.trim()?.lowercase()?.removePrefix("audio/")) {
    "flac", "x-flac" -> "FLAC"
    "mp3", "mpeg" -> "MP3"
    "mp4a-latm", "aac" -> "AAC"
    "m4a" -> "M4A"
    "alac" -> "ALAC"
    "ogg" -> "OGG"
    "opus" -> "Opus"
    "vorbis" -> "Vorbis"
    "wav", "x-wav" -> "WAV"
    "ac3" -> "AC-3"
    "eac3", "eac3-joc" -> "E-AC-3"
    else -> null
}

internal data class AudioDetails(val format: String?, val bitrate: Int?, val sampleRate: Int?, val channels: Int?) {
    fun description(channelText: (Int) -> String): String = buildList {
        format?.let { add(it) }
        bitrate?.let { add("${it / 1000} kbps") }
        sampleRate?.let { add("${(it / 1000.0).toString().removeSuffix(".0")} kHz") }
        channels?.let { add(channelText(it)) }
    }.joinToString(" · ")
}

internal fun audioDetails(track: PlaybackTrackAudio?, format: String?, bitrate: Int?) = AudioDetails(
    format = audioFormat(track?.mime) ?: audioFormat(format),
    bitrate = track?.averageBitrate?.takeIf { it >= 1000 } ?: bitrate?.takeIf { it >= 1000 },
    sampleRate = track?.sampleRate?.takeIf { it > 0 },
    channels = track?.channels?.takeIf { it > 0 },
)

internal data class PlaybackQualityDisplay(
    val requested: MusicQuality,
    val actual: MusicQuality?,
    val source: SourceId,
    val fallback: MusicSource?,
    val downloaded: Boolean,
    val details: AudioDetails,
    val chipTitle: String,
)

/** One read-only snapshot for both chips and the dialog; opening the player does not issue another request. */
@Composable
internal fun playbackQualityDisplay(state: MeloXPlaybackUiState): PlaybackQualityDisplay {
    val runtime by MusicQualityRuntime.state.collectAsState()
    val identity = remember(state.mediaId) { state.mediaId?.let(PlaybackTrackIdentity::decode) }
    val source = identity?.sourceId ?: SourceId.fromBuiltIn(MusicSource.Netease)
    val songId = identity?.value?.toLongOrNull()?.takeIf { source.builtIn == MusicSource.Netease }
    val report = runtime.reportFor(songId, state.qualityEntryId)
    val provider = if (identity != null && songId == null) {
        val reports by ProviderPlaybackQualityRuntime.reports.collectAsState()
        reports[identity]?.takeIf { it.requested == runtime.selected.toCommonTier() }
    } else null
    val context = LocalContext.current.applicationContext
    // A download finishing mid-stream should not relabel the stream already playing.
    val downloaded = if (songId != null && report?.local != false) {
        MeloXDownloadStore.get(context).recordFor(songId)
    } else null
    val local = report?.local == true || downloaded != null
    val actual = resolveDisplayedQuality(downloaded?.quality, report?.actual, provider?.actual, downloadedSource = local)
    val details = audioDetails(
        state.trackAudio,
        downloaded?.format ?: report?.format ?: provider?.format,
        downloaded?.bitrate ?: report?.bitrate ?: provider?.bitrate,
    )
    val label = actual?.displayLabel() ?: details.format ?: stringResource(R.string.player_quality_title)
    val chip = report?.fallbackSource?.let { "${it.displayName} · $label" } ?: label
    return PlaybackQualityDisplay(runtime.selected, actual, source, report?.fallbackSource, local, details, chip)
}

@Composable
internal fun MusicQuality.displayLabel(): String = when (this) {
    MusicQuality.Standard -> stringResource(R.string.settings_quality_standard)
    MusicQuality.High -> stringResource(R.string.settings_quality_high)
    MusicQuality.Lossless -> stringResource(R.string.settings_quality_lossless)
    MusicQuality.HiResolution -> stringResource(R.string.settings_quality_hires)
    MusicQuality.HighDefinitionSurround -> stringResource(R.string.settings_quality_surround)
    MusicQuality.ImmersiveSurround -> stringResource(R.string.settings_quality_immersive)
    MusicQuality.UltraClearMaster -> stringResource(R.string.settings_quality_master)
    MusicQuality.Dolby -> "Dolby Atmos"
}
