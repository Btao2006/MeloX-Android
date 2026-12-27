package com.lladlam.melox.core.audio

import android.content.Context
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Android mirror of MeloX/Core/Settings/Playback/MusicQuality.swift. */
enum class MusicQuality(
    val apiLevel: String,
    val title: String,
) {
    Standard("standard", "标准"),
    High("exhigh", "高品质"),
    Lossless("lossless", "无损"),
    HiResolution("hires", "Hi-Res"),
    HighDefinitionSurround("jyeffect", "高清环绕声"),
    ImmersiveSurround("sky", "沉浸环绕声"),
    UltraClearMaster("jymaster", "超清母带"),
    Dolby("dolby", "杜比全景声");

    val requiresImmersiveType: Boolean
        get() = this == ImmersiveSurround

    val playbackFallbacks: List<MusicQuality>
        get() = when (this) {
            Standard -> listOf(Standard)
            High -> listOf(High, Standard)
            Lossless -> listOf(Lossless, High, Standard)
            HiResolution -> listOf(HiResolution, Lossless, High, Standard)
            HighDefinitionSurround -> listOf(HighDefinitionSurround, HiResolution, Lossless, High, Standard)
            ImmersiveSurround -> listOf(
                ImmersiveSurround,
                HighDefinitionSurround,
                HiResolution,
                Lossless,
                High,
                Standard,
            )
            // Dolby and UltraClearMaster share the top tier: each falls back to the other first.
            UltraClearMaster -> listOf(
                UltraClearMaster,
                Dolby,
                ImmersiveSurround,
                HighDefinitionSurround,
                HiResolution,
                Lossless,
                High,
                Standard,
            )
            Dolby -> listOf(
                Dolby,
                UltraClearMaster,
                ImmersiveSurround,
                HighDefinitionSurround,
                HiResolution,
                Lossless,
                High,
                Standard,
            )
        }

    fun playbackCandidates(availability: SongAudioAvailability): List<MusicQuality> =
        playbackFallbacks.filter { availability.supports(it.apiLevel) != false }

    companion object {
        fun fromApiLevel(level: String?): MusicQuality? =
            entries.firstOrNull { it.apiLevel == level }
    }
}

data class SongAudioResource(
    val bitrate: Int?,
    val sampleRate: Int?,
    val size: Long?,
)

data class SongAudioAvailability(
    val standard: SongAudioResource? = null,
    val medium: SongAudioResource? = null,
    val high: SongAudioResource? = null,
    val lossless: SongAudioResource? = null,
    val hiResolution: SongAudioResource? = null,
    val highDefinitionSurround: SongAudioResource? = null,
    val immersiveSurround: SongAudioResource? = null,
    val ultraClearMaster: SongAudioResource? = null,
    val dolby: SongAudioResource? = null,
    /** Privilege flags: hires=4096, dolby=16384, jymaster=65536, surround=131072, immersive=262144 */
    val privilegeFlags: Int = 0,
    val isKnown: Boolean = false,
    val maxQuality: MusicQuality? = null,
) {
    fun supports(apiLevel: String): Boolean? {
        if (!isKnown) return null
        val quality = MusicQuality.fromApiLevel(apiLevel) ?: return false
        if (quality == maxQuality) return true
        val conventionalFallbacks = maxQuality?.playbackFallbacks.orEmpty()
        return when (quality) {
            MusicQuality.Standard -> standard != null || high != null || lossless != null || quality in conventionalFallbacks
            MusicQuality.High -> high != null || quality in conventionalFallbacks
            MusicQuality.Lossless -> lossless != null || quality in conventionalFallbacks
            MusicQuality.HiResolution -> hiResolution.hasValidFields() || privilegeFlags and 0x1000 != 0
            MusicQuality.HighDefinitionSurround -> highDefinitionSurround.hasValidFields() || privilegeFlags and 0x20000 != 0
            MusicQuality.ImmersiveSurround -> immersiveSurround.hasValidFields() || privilegeFlags and 0x40000 != 0
            MusicQuality.UltraClearMaster -> ultraClearMaster.hasValidFields() || privilegeFlags and 0x10000 != 0
            // Song detail can omit Dolby metadata. Let the playback endpoint negotiate it.
            MusicQuality.Dolby -> true.takeIf { dolby.hasValidFields() || privilegeFlags and 0x4000 != 0 }
        }
    }

    companion object {
        val Unknown = SongAudioAvailability()
    }
}

private fun SongAudioResource?.hasValidFields(): Boolean =
    this != null && (bitrate != null || sampleRate != null || size != null)

object MusicQualityPreferences {
    private const val PREFERENCES_NAME = "melox_playback"
    private const val KEY_QUALITY = "music_quality"

    fun read(context: Context): MusicQuality {
        val raw = context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString(KEY_QUALITY, null)
        return MusicQuality.fromApiLevel(raw) ?: MusicQuality.Standard
    }

    fun write(context: Context, quality: MusicQuality) {
        context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_QUALITY, quality.apiLevel)
            .apply()
    }
}

/** Facts from one resolved source, never a preference or an inferred tier. No URL or account data. */
internal data class PlaybackAudioReport(
    val actual: MusicQuality? = null,
    val bitrate: Int? = null,
    val format: String? = null,
    val fallbackSource: MusicSource? = null,
    val local: Boolean = false,
)

internal data class PlaybackQualityState(
    val selected: MusicQuality = MusicQuality.Standard,
    internal val reports: Map<Pair<Long, String?>, PlaybackAudioReport> = emptyMap(),
) {
    fun reportFor(songId: Long?, entryId: String? = null): PlaybackAudioReport? =
        songId?.let { reports[it to entryId] }
}

/** The selected tier and reports change atomically. UI consumers only observe this state. */
object MusicQualityRuntime {
    private const val MAX_REPORTS = 96
    private val current = MutableStateFlow(PlaybackQualityState())
    internal val state = current.asStateFlow()

    var selected: MusicQuality
        get() = current.value.selected
        @Synchronized set(value) {
            if (selected != value) current.value = PlaybackQualityState(selected = value)
        }

    /** Only the playback data source publishes, including when it consumes a prefetched result. */
    @Synchronized
    internal fun publish(songId: Long, entryId: String?, requested: MusicQuality, report: PlaybackAudioReport): Boolean {
        val before = current.value
        if (requested != before.selected) return false
        val key = songId to entryId
        if (before.reports[key] == report) return true
        val next = LinkedHashMap(before.reports)
        next.remove(key)
        next[key] = report
        if (next.size > MAX_REPORTS) next.remove(next.keys.first())
        current.value = before.copy(reports = next)
        return true
    }

    fun recordActual(
        songId: Long,
        requested: MusicQuality,
        actual: MusicQuality?,
        bitrate: Int? = null,
        format: String? = null,
    ) {
        publish(songId, null, requested, PlaybackAudioReport(actual, bitrate, format))
    }

    fun actualFor(songId: Long?): MusicQuality? = state.value.reportFor(songId)?.actual
    fun actualIsUnknown(songId: Long?): Boolean = state.value.reportFor(songId)?.let { it.actual == null } == true
    fun bitrateFor(songId: Long?): Int? = state.value.reportFor(songId)?.bitrate
    fun formatFor(songId: Long?): String? = state.value.reportFor(songId)?.format

    @Synchronized
    fun clear(songId: Long? = null) {
        val before = current.value
        val next = if (songId == null) emptyMap() else before.reports.filterKeys { it.first != songId }
        current.value = before.copy(reports = next)
    }
}

/** Never turn a requested tier, bitrate, or file extension into a confirmed quality. */
fun resolveDisplayedQuality(
    downloaded: MusicQuality?,
    actualFor: MusicQuality?,
    providerActual: AudioQualityTier?,
    @Suppress("UNUSED_PARAMETER") selected: MusicQuality? = null,
    actualUnknown: Boolean = false,
    downloadedSource: Boolean = downloaded != null,
): MusicQuality? = when {
    downloadedSource -> downloaded
    actualUnknown -> null
    else -> actualFor ?: providerActual?.toDisplayedMusicQuality()
}

private fun AudioQualityTier.toDisplayedMusicQuality(): MusicQuality = when (this) {
    AudioQualityTier.Standard -> MusicQuality.Standard
    AudioQualityTier.High -> MusicQuality.High
    AudioQualityTier.Lossless -> MusicQuality.Lossless
    AudioQualityTier.HiResolution -> MusicQuality.HiResolution
    AudioQualityTier.Immersive -> MusicQuality.ImmersiveSurround
    AudioQualityTier.Master -> MusicQuality.UltraClearMaster
}
