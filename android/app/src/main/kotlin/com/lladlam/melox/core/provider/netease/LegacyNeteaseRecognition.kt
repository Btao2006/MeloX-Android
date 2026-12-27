package com.lladlam.melox.core.provider.netease

import android.content.Context
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.recognition.SongRecognitionResult
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/** Only the already-received catalog metadata is shared, never PCM or the voice fingerprint. */
internal object LegacyNeteaseRecognition {
    val route = Binding(MusicSource.Netease, "org.melox.netease", Regex("[1-9][0-9]{0,18}"),
        ReviewedMigrationPackages.approved(MusicSource.Netease), "legacy_recognition_ranking")
    suspend fun order(context: Context, rows: List<SongRecognitionResult>): List<SongRecognitionResult> {
        if (rows.size !in 2..32) return rows
        route.initialize(context)
        if (!route.enabled.value) return rows
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[route.source] as? PluginMusicProvider ?: return rows
        if (!route.approved(plugin.archiveDigest) || PluginCapability.RecognitionRanking !in plugin.manifest.capabilities) return rows
        fun current() = registry[route.source] === plugin && route.approved(plugin.archiveDigest)
        val input = rows.mapIndexed { i, row ->
            JSONObject().put("key", i.toString()).put("resultOrder", i)
                .put("durationMs", row.song.durationMs.coerceIn(0L, 86_400_000L))
                .put("startTimeMs", row.startTimeMs.coerceIn(0L, 86_400_000L))
        }
        return try {
            val keys = plugin.recognitionOrder(input, ::current)
            if (current()) com.lladlam.melox.core.music.provider.ReviewedMediaSelection.reorder(rows, keys) else rows
        } catch (e: CancellationException) { throw e } catch (_: Exception) { rows }
    }
}
