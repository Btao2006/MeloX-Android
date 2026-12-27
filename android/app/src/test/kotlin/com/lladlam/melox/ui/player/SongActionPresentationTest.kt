package com.lladlam.melox.ui.player

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.legacySongActions
import com.lladlam.melox.core.plugin.PluginTrackLink
import org.junit.Assert.*
import org.junit.Test

class SongActionPresentationTest {
    private fun id(source: MusicSource, value: String) = MusicResourceId(source, value)
    private fun render(identity: MusicResourceId, title: String = "Song", artists: List<String> = listOf("A", "B")) =
        songActionShareText(MusicTrack(identity, title, artists.map { MusicArtistRef(name = it) }), identity, "Untitled")

    @Test fun publicLinksExactlyMatchTheShareSheetForEveryBuiltIn() {
        val expected = mapOf(
            MusicSource.QQMusic to "https://y.qq.com/n/ryqq/songDetail/X",
            MusicSource.AppleMusic to "https://music.apple.com/song/X",
            MusicSource.Bilibili to "https://www.bilibili.com/video/X",
            MusicSource.Spotify to "https://open.spotify.com/track/X",
            MusicSource.YouTubeMusic to "https://music.youtube.com/watch?v=X",
            MusicSource.Qishui to "https://music.douyin.com/qishui/song/X",
            MusicSource.Kugou to null, MusicSource.KugouLite to null, MusicSource.Kuwo to null,
            MusicSource.Netease to null, MusicSource.Jellyfin to null, MusicSource.Local to null,
        )
        assertEquals(MusicSource.entries.toSet(), expected.keys)
        expected.forEach { (source, link) ->
            assertEquals("Song · A / B" + (link?.let { "\n$it" } ?: ""), render(id(source, "X")))
        }
    }

    @Test fun multipartAndTitleFormattingUseTheOriginalActionIdentity() {
        val identity = id(MusicSource.Bilibili, "BVabc:42:9")
        val other = MusicTrack(id(MusicSource.QQMusic, "99"), "", emptyList())
        assertEquals("Untitled\nhttps://www.bilibili.com/video/BVabc", songActionShareText(other, identity, "Untitled"))
        assertEquals("Untitled", render(id(MusicSource.Bilibili, ":23"), "  ", emptyList()))
        assertEquals("Song · 未知歌手", render(id(MusicSource.Local, "content://example/file"), artists = listOf("")))
    }

    @Test fun unregisteredAndDynamicSourcesNeverBorrowABuiltInPublicLink() {
        listOf("future_source", "plugin:org.melox.spotify").forEach { source ->
            val identity = MusicResourceId(requireNotNull(SourceId.parse(source)), "a &/中")
            val text = render(identity, "有 & 无", emptyList())
            assertTrue(text.startsWith("有 & 无\nmelox://plugin-track?"))
            val parsed = PluginTrackLink.parse(text.substringAfter('\n'))
            assertEquals(identity, parsed.id)
            assertEquals("有 & 无", parsed.title)
            assertSame(ProviderTrackMetadata.Empty, songActionFallbackMetadata(identity))
        }
    }

    @Test fun fallbackMetadataIsSpecificToTheHistoricSourceAndConversion() {
        MusicSource.entries.forEach { source ->
            val expected = when (source) {
                MusicSource.Kugou -> ProviderTrackMetadata.Kugou("42")
                MusicSource.Kuwo -> ProviderTrackMetadata.Kuwo(42)
                else -> ProviderTrackMetadata.Empty
            }
            assertEquals(expected, songActionFallbackMetadata(id(source, "42")))
        }
        assertEquals(ProviderTrackMetadata.Kuwo(0), songActionFallbackMetadata(id(MusicSource.Kuwo, "invalid")))
        assertEquals(ProviderTrackMetadata.Empty, songActionFallbackMetadata(id(MusicSource.KugouLite, "hash")))
    }

    @Test fun favoriteControlFallbackPreservesEverySourceAndReadsTheLocalHintOnlyForLocal() {
        val value = "42"
        val rows = mapOf(
            MusicSource.Netease to ProviderTrackMetadata.Netease(42),
            MusicSource.QQMusic to ProviderTrackMetadata.QQMusic("42"),
            MusicSource.Kugou to ProviderTrackMetadata.Kugou("42"),
            MusicSource.KugouLite to ProviderTrackMetadata.Kugou("42"),
            MusicSource.Kuwo to ProviderTrackMetadata.Kuwo(42),
            MusicSource.AppleMusic to ProviderTrackMetadata.AppleMusic("42", "us"),
            MusicSource.Bilibili to ProviderTrackMetadata.Empty,
            MusicSource.Jellyfin to ProviderTrackMetadata.Empty,
            MusicSource.Spotify to ProviderTrackMetadata.Spotify("42"),
            MusicSource.Qishui to ProviderTrackMetadata.Empty,
            MusicSource.YouTubeMusic to ProviderTrackMetadata.YouTube("42"),
            MusicSource.Local to ProviderTrackMetadata.Local("content://test/42", "42"),
        )
        assertEquals(MusicSource.entries.toSet(), rows.keys)
        for ((source, expected) in rows) {
            var hintReads = 0
            val actual = legacySongActions.favoriteMetadata(id(source, value)) { hintReads++; "content://test/42" }
            assertEquals(expected, actual)
            assertEquals(if (source == MusicSource.Local) 1 else 0, hintReads)
        }
        for (source in listOf("plugin:org.melox.local", "future_native")) {
            val key = MusicResourceId(requireNotNull(SourceId.parse(source)), "42")
            assertSame(ProviderTrackMetadata.Empty, legacySongActions.favoriteMetadata(key) { error("not Local") })
        }
    }

    @Test fun favoritesPreserveMalformedIdsAndUseOnlyCallerSuppliedLocalIndexOrUriHint() {
        fun hint(source: MusicSource, key: String): ProviderTrackMetadata =
            legacySongActions.favoriteMetadata(id(source, key)) { error("must not read") }
        assertEquals(ProviderTrackMetadata.Netease(0), hint(MusicSource.Netease, "no-number"))
        assertEquals(ProviderTrackMetadata.Kuwo(0), hint(MusicSource.Kuwo, "9223372036854775808"))
        assertEquals(ProviderTrackMetadata.Bilibili("BV:part", 12), hint(MusicSource.Bilibili, "BV:part:12"))
        assertSame(ProviderTrackMetadata.Empty, hint(MusicSource.Bilibili, "bad:cid"))
        val key = id(MusicSource.Local, "key")
        for (value in listOf(null, "", "content://index/A", "content://item/B")) {
            assertEquals(ProviderTrackMetadata.Local(value.orEmpty(), "key"), legacySongActions.favoriteMetadata(key) { value })
        }
    }
}
