package com.lladlam.melox.core.provider.local

import android.content.Context
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback
import kotlinx.coroutines.CancellationException

internal object LegacyLocalPlugin {
    internal const val CURRENT_ARCHIVE = "d78fc9b9b4d9fe1a71c9270a1dee36914a7fff64dd0b3e4df2cd6c8e2537f9e6"
    private const val PREVIOUS_ARCHIVE = "9c202f6067cbae34766baece64bf4d91950c28fda4e5139280780a990d0b63e3"
    val search = binding("legacy_search")
    val favorites = binding("legacy_favorites")
    val playlists = binding("legacy_playlists")
    val lyrics = binding("legacy_lyrics")
    internal fun supportsBackgroundScan(source: com.lladlam.melox.core.music.model.SourceId, archive: String): Boolean =
        source == search.source && archive in com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Local)

    private fun binding(suffix: String) = LegacyPluginPlayback.Binding(
        MusicSource.Local, "org.melox.local", Regex("[0-9a-f]{64}"), setOf(PREVIOUS_ARCHIVE, CURRENT_ARCHIVE) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Local),
        preferenceSuffix = suffix,
    )

    fun provider(context: Context, binding: LegacyPluginPlayback.Binding, capability: MusicCapability): PluginMusicProvider? {
        binding.initialize(context)
        if (!binding.enabled.value) return null
        val provider = MeloXMusicProviders.pluginsOnly[binding.source] as? PluginMusicProvider ?: return null
        return provider.takeIf { binding.approved(it.archiveDigest) && it.supports(capability) }
    }

    suspend fun <T> readOrFallback(read: suspend () -> T): T? = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    /** Restore fields outside the V1 lyric contract only when the whole wire document matches. */
    fun restoreLyricMetadata(wire: LyricsDocument, original: LyricsDocument): LyricsDocument? {
        if (wire.isUnsynchronized != original.isUnsynchronized || wire.lines.size != original.lines.size) return null
        val lines = wire.lines.zip(original.lines) { decoded, cached ->
            if (decoded.timeMs != cached.timeMs || decoded.durationMs != cached.durationMs ||
                decoded.text != cached.text || decoded.syllables != cached.syllables ||
                decoded.translation.orEmpty() != cached.translation.orEmpty() ||
                decoded.romanization.orEmpty() != cached.romanization.orEmpty()) return null
            decoded.copy(
                translation = cached.translation,
                translationLanguage = cached.translationLanguage,
                romanization = cached.romanization,
                romanizationSyllables = cached.romanizationSyllables,
                adaptTranslation = cached.adaptTranslation,
                agent = cached.agent,
                timingKind = cached.timingKind,
                accompaniment = cached.accompaniment,
            )
        }
        return original.copy(lines = lines)
    }

    /** Translate the old absolute window into bounded plugin requests, including unaligned pages. */
    suspend fun searchPage(
        page: Int,
        size: Int,
        fetch: suspend (Int, Int) -> MusicPage<MusicTrack>,
    ): MusicPage<MusicResourceId> = window(page, size, fetch) { track ->
        check(track.id.sourceId == search.source && search.accepts(track.id.value))
        track.id
    }

    suspend fun <T, R> window(
        page: Int,
        size: Int,
        fetch: suspend (Int, Int) -> MusicPage<T>,
        distinct: Boolean = true,
        map: (T) -> R,
    ): MusicPage<R> {
        require(page > 0 && size in 1..1000)
        val offset = (page.toLong() - 1) * size
        val chunk = minOf(size, 50)
        val first = offset / chunk + 1
        val last = (offset + size - 1) / chunk + 1
        require(last <= Int.MAX_VALUE)
        val items = ArrayList<R>()
        val seen = HashSet<R>()
        var total: Long? = null
        for (current in first..last) {
            val response = fetch(current.toInt(), chunk)
            val count = requireNotNull(response.total)
            check(count >= 0 && (total == null || total == count))
            total = count
            val start = (current - 1) * chunk
            check(response.items.size.toLong() == (count - start).coerceIn(0, chunk.toLong()))
            check(response.hasMore == (start + response.items.size < count))
            val skip = (offset - start).coerceAtLeast(0).toInt()
            for (item in response.items.drop(skip).take(size - items.size)) {
                val value = map(item)
                check(!distinct || seen.add(value))
                items += value
            }
            if (!response.hasMore) break
        }
        return MusicPage(items, page, size, requireNotNull(total))
    }
}
