package com.lladlam.melox.core.provider.bilibili

import android.content.Context
import com.lladlam.melox.core.lyrics.rankedLyricCatalogLookup
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.orCompatibility
import com.lladlam.melox.core.music.provider.reviewedCapabilityRead
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding

/** A plugin can produce search terms, never media associations or changes to the active queue. */
internal object LegacyBilibiliLyricLookup {
    val route = Binding(MusicSource.Bilibili, "org.melox.bilibili", Regex("BV[A-Za-z0-9]{10}:[1-9][0-9]{0,15}"),
        ReviewedMigrationPackages.approved(MusicSource.Bilibili), "legacy_lyric_lookup")
    /** Only narrow caller-supplied catalog search is available. No media resolution, write or account lookup. */
    suspend fun catalogMatch(search: SearchCapability, terms: List<BilibiliTitleCandidate>): MusicTrack? =
        rankedLyricCatalogLookup(terms, { term ->
            val query = listOfNotNull(term.title, term.artist).filter(String::isNotBlank).joinToString(" ")
            search.searchSongs(query, 1, 12).items
        }) { term, row ->
            if (!BilibiliLyricAlignment.isSafeCatalogMatch(row, term)) null else {
                val exact = BilibiliLyricAlignment.normalize(row.title) == BilibiliLyricAlignment.normalize(term.title)
                (if (exact) 100 else 50) + if (row.artists.isNotEmpty()) 10 else 0
            }
        }

    suspend fun terms(context: Context, id: MusicResourceId, title: String, artist: String): List<BilibiliTitleCandidate> {
        fun compatibility() = BilibiliLyricAlignment.extractTitleCandidates(title, artist)
        if (id.sourceId.builtIn != route.legacy && id.sourceId != route.source) return emptyList()
        return reviewedCapabilityRead(context, route, PluginCapability.LyricLookup) { current ->
            require(title.length in 1..1024 && artist.length <= 512 && route.accepts(id.value))
            lyricLookup(title, artist, current).map { (t, a) -> BilibiliTitleCandidate(t, a) }
                .filter { BilibiliLyricAlignment.normalize(it.title).isNotBlank() }
        }.orCompatibility { compatibility() }
    }
}
