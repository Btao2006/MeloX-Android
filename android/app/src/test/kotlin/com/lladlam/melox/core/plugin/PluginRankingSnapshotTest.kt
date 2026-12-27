package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.SourceId
import java.util.concurrent.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PluginRankingSnapshotTest {
    private val source = requireNotNull(SourceId.parse("plugin:org.example.catalog"))
    private val manifest = PluginManifest(
        source, "Fixture", "1.0.0", 1, "index.js",
        setOf(PluginCapability.Rankings, PluginCapability.PlaylistDelete), setOf("p1.music.126.net"),
    )
    private val codec = PluginCatalogCodec(manifest)
    private val ordinary = """{"items":[{"id":"1108","title":"第一榜","subtitle":"每周更新"},{"id":"1110","title":"第三榜"},{"id":"1111","title":"第四榜"}],"page":1,"pageSize":100,"total":3,"hasMore":false}"""

    private fun payload(vararg rows: JSONObject) = JSONObject().put("version", 1).put("complete", true)
        .put("total", rows.size).put("items", JSONArray(rows.toList()))

    private fun annotated(snapshot: Any) = JSONObject(ordinary).put("rankingSnapshot", snapshot)
    private fun result(snapshot: Any) = codec.rankingSnapshot(annotated(snapshot).toString(), 1, 100)

    private fun row(id: String, title: String) =
        JSONObject().put("ranking", JSONObject().put("id", id).put("title", title))
    private fun chart() =
        row("1108", "第一榜").also { it.getJSONObject("ranking").put("subtitle", "每周更新") }
            .put("playlist", JSONObject().put("id", "1108").put("title", "第一榜")
                .put("artworkUrl", "https://p1.music.126.net/fixture.png").put("creatorId", "120")
                .put("trackCount", 77).put("playCount", 199).put("description", "原榜描述")
                .put("isEditable", true))

    @Test fun oldRankingPagesAreUnchangedEvenWhenTheOptionalSnapshotIsMalformed() {
        val expected = codec.page(JSONObject(ordinary), 1, 100, codec::ranking)
        assertSame(RankingSnapshotDecode.Absent, codec.rankingSnapshot(ordinary, 1, 100))
        for (extension in listOf(JSONObject.NULL, JSONObject().put("version", 2), payload(chart()))) {
            val sample = annotated(extension)
            val raw = sample.toString()
            PluginWireContract.check("rankings", raw)
            assertEquals(expected, codec.page(JSONObject(raw), 1, 100, codec::ranking))
            sample.remove("rankingSnapshot")
            assertEquals(JSONObject(ordinary).toString(), sample.toString())
        }
        assertSame(RankingSnapshotDecode.Invalid, result(JSONObject.NULL))
    }

    @Test fun completeSnapshotKeepsNativeOrderingOpaqueIdsAndReadOnlyMetadata() {
        val named = chart()
        val omittedFromOrdinary = row("1109", "未命名歌单").put("playlist",
            JSONObject().put("id", "1109").put("title", "未命名歌单").put("trackCount", 23).put("playCount", 0))
        val opaque = row("9223372036854775807", "排行榜")
        val complete = result(payload(named, omittedFromOrdinary, opaque, omittedFromOrdinary))
            as RankingSnapshotDecode.Complete
        assertEquals(listOf("1108", "1109", "9223372036854775807", "1109"), complete.items.map { it.ranking.id.value })
        val item = complete.items.first()
        assertEquals(MusicResourceId(source, "1108"), item.ranking.id)
        assertEquals("每周更新", item.ranking.subtitle)
        val projection = requireNotNull(item.playlist)
        assertEquals(item.ranking.id, projection.id)
        assertEquals("原榜描述", projection.description)
        assertEquals(77, projection.trackCount)
        assertEquals(199L, projection.playCount)
        assertEquals("120", projection.creatorId)
        assertEquals("https://p1.music.126.net/fixture.png", PluginArtwork.parse(requireNotNull(projection.artworkUrl)).url)
        assertEquals(false, projection.isEditable)
        assertNull(projection.playlistWriteScope)
        assertNull(projection.privateLibraryScope)
        assertEquals(0L, complete.items[1].playlist?.playCount)
        assertNull(complete.items[1].playlist?.description)
        assertNull(complete.items[2].playlist)
    }

    @Test fun rejectsInvalidSingleRowsWithoutPublishingAPartialList() {
        val missingCount = chart().apply { getJSONObject("playlist").remove("playCount") }
        val misleading = chart().apply { getJSONObject("playlist").put("id", "another") }
        val foreignArtwork = chart().apply { getJSONObject("playlist").put("artworkUrl", "https://unapproved.invalid/x") }
        val unsafeCount = chart().apply { getJSONObject("playlist").put("playCount", 9_007_199_254_740_992L) }
        val wrongTitle = chart().apply { getJSONObject("ranking").put("title", " ") }
        val badPlaylist = chart().put("playlist", JSONObject.NULL)
        for (bad in listOf(missingCount, misleading, foreignArtwork, unsafeCount, wrongTitle, badPlaylist)) {
            assertSame(RankingSnapshotDecode.Invalid, result(payload(chart(), bad)))
        }
    }

    @Test fun rejectsUnsupportedVersionNonFirstPageWrongSizeAndContradictoryTotals() {
        val sample = annotated(payload(chart()))
        assertSame(RankingSnapshotDecode.Invalid, codec.rankingSnapshot(sample.toString(), 1, 2))
        assertSame(RankingSnapshotDecode.Invalid, codec.rankingSnapshot(sample.put("page", 2).toString(), 2, 100))
        assertSame(RankingSnapshotDecode.Invalid, result(payload(chart()).put("total", 2)))
        assertSame(RankingSnapshotDecode.Invalid, result(payload(chart()).put("complete", false)))
        assertSame(RankingSnapshotDecode.Invalid, result(payload(chart()).put("version", 2)))
        val emptyCapabilities = PluginCatalogCodec(manifest.copy(capabilities = emptySet()))
        assertSame(RankingSnapshotDecode.Invalid,
            emptyCapabilities.rankingSnapshot(annotated(payload(chart())).toString(), 1, 100))
    }

    @Test fun enforcesExistingMaximumAndDistinguishesCompleteEmptyFromAbsent() {
        assertEquals(emptyList<RankingSnapshotItem>(), (result(payload()) as RankingSnapshotDecode.Complete).items)
        val safe = payload(*Array(100) { row("1108", "Chart") })
        assertEquals(100, (result(safe) as RankingSnapshotDecode.Complete).items.size)
        val tooMany = payload(*Array(101) { row("1108", "Chart") })
        assertSame(RankingSnapshotDecode.Invalid, result(tooMany))
        val huge = annotated(payload(chart())).put("padding", "x".repeat(128 * 1024))
        assertSame(RankingSnapshotDecode.Invalid, codec.rankingSnapshot(huge.toString(), 1, 100))
        val noRoom = JSONObject(ordinary).put("pageSize", 1).put("items", JSONArray())
            .put("rankingSnapshot", payload(chart(), chart()))
        assertSame(RankingSnapshotDecode.Invalid, codec.rankingSnapshot(noRoom.toString(), 1, 1))
    }

    @Test fun cancellationRemainsVisibleToTheCaller() {
        val cancelled = CancellationException("fixture cancellation")
        val cancelledCodec = PluginCatalogCodec(manifest) { throw cancelled }
        val observed = assertThrows(CancellationException::class.java) {
            cancelledCodec.rankingSnapshot(annotated(payload(chart())).toString(), 1, 100)
        }
        assertSame(cancelled, observed)
    }
}
