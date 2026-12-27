package com.lladlam.melox.core.provider.kugou

import android.content.Context
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.TrackAvailability
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object LegacyKugouSearch {
    const val STANDARD_DIGEST = "6c2886e6b1c61e1800f013a5eb4a3ec61c87b18a2357afd9ac94a9dc50da3695"
    const val LITE_DIGEST = "dff702a2d52804df3318dd3d656b46d82931955da456cd1e107bdff7fa38208b"
    const val STANDARD_GROUPED_DIGEST = "648332b76e0cdc063ed47f7d26116e3d6dded153ce60608fabeb55edc8de5a11"
    const val LITE_GROUPED_DIGEST = "b1fa4e8868a256df0d5b6606fc8a46913b7d333201c2cc7e7bf61f558a7b7605"
    private val hashFormat = Regex("[0-9A-F]{32}")
    val standard = Binding(MusicSource.Kugou, "org.melox.kugou", hashFormat, setOf(STANDARD_GROUPED_DIGEST) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.catalogReads(MusicSource.Kugou), "legacy_guest_search")
    val lite = Binding(MusicSource.KugouLite, "org.melox.kugou-lite", hashFormat, setOf(LITE_GROUPED_DIGEST) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.catalogReads(MusicSource.KugouLite), "legacy_guest_search")

    internal class GuestReader(
        private val context: Context?,
        private val binding: Binding,
        private val session: () -> KugouSession,
    ) {
        private val stamp = KugouSearchSessionStamp()
        private val pages = KugouGuestSearchPages<PluginMusicProvider> { stamp.of(session()) }

        suspend fun search(
            query: String, page: Int, pageSize: Int, native: suspend () -> MusicPage<MusicTrack>,
        ): MusicPage<MusicTrack> {
            val app = context ?: return native()
            val keyword = query.trim()
            if (keyword.isBlank()) return native()
            val safePage = page.coerceAtLeast(1)
            val size = pageSize.coerceIn(1, 50)
            binding.initialize(app)
            return withContext(Dispatchers.IO) {
                fun selected(): PluginMusicProvider? {
                    if (!binding.enabled.value || session().token.isNotBlank()) return null
                    val plugin = MeloXMusicProviders.pluginsOnly[binding.source] as? PluginMusicProvider ?: return null
                    return plugin.takeIf { binding.approved(it.archiveDigest) && it.supports(MusicCapability.Search) }
                }
                pages.read(keyword, safePage, size, ::selected, native) { plugin, sessionCurrent ->
                    fun current() = sessionCurrent() && selected() === plugin && sessionCurrent()
                    try {
                        val result = if (binding === lite) {
                            loadLitePage(safePage, size) { index, limit -> plugin.searchSongs(keyword, index, limit, ::current) }
                        } else plugin.searchSongs(keyword, safePage, size, ::current)
                        if (result == null || (safePage == 1 && result.items.isEmpty()) || !current()) null
                        else result.copy(items = result.items.map { legacyTrack(binding, it) })
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }
    }

    internal suspend fun loadLitePage(
        page: Int, size: Int, fetch: suspend (Int, Int) -> MusicPage<MusicTrack>,
    ): MusicPage<MusicTrack>? {
        require(page > 0 && size in 1..50)
        // The plugin addresses pages by index, so each chunk must divide the legacy window exactly.
        val chunkSize = (minOf(size, 20) downTo 1).first { size % it == 0 }
        val chunks = size / chunkSize
        val last = page.toLong() * chunks
        if (chunks > 5 || last > Int.MAX_VALUE) return null
        val tracks = LinkedHashMap<MusicResourceId, MusicTrack>()
        var total: Long? = null
        var hasMore = false
        for (index in (last.toInt() - chunks + 1)..last.toInt()) {
            val result = fetch(index, chunkSize)
            if (total != null && result.total != null && total != result.total) return null
            total = result.total ?: total
            result.items.forEach { tracks.putIfAbsent(it.id, it) }
            hasMore = result.hasMore
            if (!hasMore) break
        }
        return MusicPage(tracks.values.toList(), page, size, total, hasMore)
    }

    internal fun legacyTrack(binding: Binding, track: MusicTrack): MusicTrack {
        require(track.id.sourceId == binding.source && binding.accepts(track.id.value))
        val audioId = requireNotNull(track.albumTrackId?.toLongOrNull()?.takeIf { it > 0 })
        fun mapId(id: MusicResourceId): MusicResourceId {
            require(id.sourceId == binding.source)
            return MusicResourceId(binding.legacy, id.value)
        }
        return track.copy(
            id = mapId(track.id),
            artists = track.artists.map { it.copy(id = it.id?.let(::mapId)) },
            album = track.album?.let { it.copy(id = it.id?.let(::mapId)) },
            availability = TrackAvailability.Playable,
            providerMetadata = ProviderTrackMetadata.Kugou(track.id.value, audioId, track.album?.id?.value),
            albumTrackId = null,
        )
    }
}
