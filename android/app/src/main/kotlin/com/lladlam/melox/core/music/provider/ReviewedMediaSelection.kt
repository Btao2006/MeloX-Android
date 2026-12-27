package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/** Only rank already-authorized options. No media URLs, track IDs, session data or file paths. */
internal object ReviewedMediaSelection {
    data class Choice(val tier: AudioQualityTier? = null, val bitrate: Int = 0, val codec: String = "",
        val score: Int = 0, val priority: Int = 0) {
        fun project(index: Int) = JSONObject().put("key", index.toString())
            .put("tier", tier?.name?.replaceFirstChar { it.lowercaseChar() }.orEmpty())
            .put("bitrate", bitrate.coerceAtLeast(0)).put("score", score).put("priority", priority)
            .put("codec", codec.takeIf { it.matches(Regex("[a-zA-Z0-9_-]{1,32}")) }.orEmpty())
    }
    private fun route(source: MusicSource, suffix: String) = Binding(source, "org.melox.$suffix",
        Regex("[0-9]{1,3}"), ReviewedMigrationPackages.approved(source), "legacy_media_selection")
    val routes = listOf(route(MusicSource.Kugou, "kugou"), route(MusicSource.KugouLite, "kugou-lite"),
        route(MusicSource.Spotify, "spotify"), route(MusicSource.Qishui, "qishui"),
        route(MusicSource.YouTubeMusic, "youtube-music"), route(MusicSource.Kuwo, "kuwo"))

    internal fun <T> reorder(items: List<T>, keys: List<String>): List<T> {
        require(keys.size == items.size && keys.toSet() == items.indices.map { it.toString() }.toSet())
        return keys.map { items[it.toInt()] }
    }
    suspend fun <T> order(context: Context?, source: MusicSource, requested: AudioQualityTier,
        items: List<T>, sameSession: () -> Boolean, describe: (T) -> Choice): List<T> {
        val app = context ?: return items
        if (items.size !in 2..128) return items
        val route = routes.single { it.legacy == source }
        route.initialize(app)
        if (!route.enabled.value) return items
        val registry = MeloXMusicProviders.create(app)
        val plugin = registry[route.source] as? PluginMusicProvider ?: return items
        if (!route.approved(plugin.archiveDigest) || PluginCapability.MediaSelection !in plugin.manifest.capabilities) return items
        fun current() = sameSession() && registry[route.source] === plugin && route.approved(plugin.archiveDigest)
        check(current()) { "账号或插件已变更" }
        val result = try {
            val rows = items.mapIndexed { i, item -> describe(item).project(i) }
            reorder(items, plugin.mediaOrder(requested, rows, ::current))
        } catch (e: CancellationException) { throw e } catch (_: Exception) { items }
        check(current()) { "账号或插件已变更" }
        return result
    }
}
