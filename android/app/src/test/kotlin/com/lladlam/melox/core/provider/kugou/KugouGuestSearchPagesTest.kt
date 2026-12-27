package com.lladlam.melox.core.provider.kugou

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class KugouGuestSearchPagesTest {
    @Test fun continuationCannotSilentlyAppendAnotherPluginOrNativeResults() = runBlocking {
        var selection: String? = "original"
        var nativeReads = 0
        var malformed = false
        val pages = KugouGuestSearchPages<String> { "guest" }
        suspend fun read(page: Int) = pages.read("song", page, 30, { selection },
            native = { nativeReads++; "native" }, reviewed = { pin, _ -> "$pin:$page".takeUnless { malformed } })

        assertEquals("original:1", read(1))
        malformed = true
        assertEquals("CONFLICT", runCatching { read(2) }.exceptionOrNull()?.message)
        malformed = false
        selection = null
        assertEquals("CONFLICT", runCatching { read(2) }.exceptionOrNull()?.message)
        selection = "replacement"
        assertEquals("CONFLICT", runCatching { read(2) }.exceptionOrNull()?.message)
        assertEquals(0, nativeReads)
        assertEquals("replacement:1", read(1))
        assertEquals("replacement:2", read(2))
    }

    @Test fun firstPageFallbackRemainsNativeUntilExplicitRefresh() = runBlocking {
        var selection: String? = null
        val pages = KugouGuestSearchPages<String> { "guest" }
        suspend fun read(page: Int) = pages.read("song", page, 30, { selection },
            native = { "native" }, reviewed = { _, _ -> "plugin" })

        assertEquals("native", read(1))
        selection = "enabled"
        assertEquals("native", read(2))
        assertEquals("plugin", read(1))
        assertEquals("plugin", read(2))
    }

    @Test fun editionsAndQueriesDoNotSharePins() = runBlocking {
        val standard = KugouGuestSearchPages<String> { "guest" }
        val lite = KugouGuestSearchPages<String> { "guest" }
        suspend fun read(window: KugouGuestSearchPages<String>, q: String, page: Int, selection: String?) =
            window.read(q, page, 30, { selection }, native = { "native" }, reviewed = { pin, _ -> pin })

        assertEquals("plugin", read(standard, "song", 1, "plugin"))
        assertEquals("native", read(lite, "song", 2, null))
        assertEquals("native", read(standard, "other", 1, null))
        assertEquals("plugin", read(standard, "song", 2, "plugin"))
    }

    @Test fun inactivePluginCannotAppendNativeResultsFromAnotherSessionUntilRefresh() = runBlocking {
        var scope = "anonymous"
        val calls = mutableListOf<String>()
        val pages = KugouGuestSearchPages<String> { scope }
        suspend fun read(page: Int) = pages.read("song", page, 25, { null },
            native = { "$scope:$page".also(calls::add) },
            reviewed = { _, _ -> error("plugin is inactive") })

        assertEquals("anonymous:1", read(1))
        assertEquals("anonymous:2", read(2))
        scope = "signed-in"
        assertEquals("CONFLICT", runCatching { read(3) }.exceptionOrNull()?.message)
        assertEquals(listOf("anonymous:1", "anonymous:2"), calls)
        assertEquals("signed-in:1", read(1))
        assertEquals("signed-in:2", read(2))
    }

    @Test fun staleNativeCompletionNeverBecomesAUsablePin() = runBlocking {
        var scope = "first"
        val pages = KugouGuestSearchPages<String> { scope }
        var calls = 0
        suspend fun read(page: Int) = pages.read("song", page, 25, { null },
            native = {
                calls++
                if (calls == 1) {
                    scope = "after switch"
                    "stale"
                } else "fresh"
            }, reviewed = { _, _ -> error("plugin is inactive") })

        assertEquals("CANCELLED", runCatching { read(1) }.exceptionOrNull()?.message)
        assertEquals(1, calls)
        assertEquals("fresh", read(1))
        assertEquals("fresh", read(2))
    }

    @Test fun observedAccountRoundTripDuringPluginReadRejectsOldResultAndNeverFallsBack() = runBlocking {
        var scope = "first"
        val pages = KugouGuestSearchPages<String> { scope }
        var native = 0
        val error = runCatching {
            pages.read("song", 1, 25, { "approved-plugin" },
                native = { native++; "native" },
                reviewed = { pin, current ->
                    assertEquals("approved-plugin", pin)
                    assertTrue(current())
                    scope = "intermediate"
                    assertFalse(current())
                    scope = "first"
                    assertFalse(current())
                    "stale"
                })
        }.exceptionOrNull()
        assertEquals("CANCELLED", error?.message)
        assertEquals(0, native)
    }

    @Test fun switchDuringSelectionNeverStartsEitherRead() = runBlocking {
        var scope = "first"
        val pages = KugouGuestSearchPages<String> { scope }
        var native = 0
        var reviewed = 0
        val error = runCatching {
            pages.read("song", 1, 25, { scope = "other"; "approved-plugin" },
                native = { native++; "native" },
                reviewed = { _, _ -> reviewed++; "plugin" },
            )
        }.exceptionOrNull()
        assertEquals("CANCELLED", error?.message)
        assertEquals(0, native)
        assertEquals(0, reviewed)
    }

    @Test fun coroutineCancellationEscapesWithoutNativeFallback() = runBlocking {
        val pages = KugouGuestSearchPages<String> { "guest" }
        val cancelled = CancellationException("fixture cancellation")
        val error = runCatching {
            pages.read("song", 1, 25, { "approved-plugin" },
                native = { error("cancellation must not fall back") },
                reviewed = { _, _ -> throw cancelled },
            )
        }.exceptionOrNull()
        assertSame(cancelled, error)
    }

    @Test fun unsupportedLiteWidthsAndOverflowMakeNoWireReadsAndPinNative() = runBlocking {
        fun slices(size: Int): List<Pair<Int, Int>> = (minOf(20, size) downTo 1)
            .first { size % it == 0 }.let { wireWidth ->
                (1..(size / wireWidth)).map { it to wireWidth }
            }

        val noLegacyWindow = setOf(23, 29, 31, 37, 41, 43, 46, 47, 49)
        for (width in 1..50) {
            val calls = mutableListOf<Pair<Int, Int>>()
            val result = LegacyKugouSearch.loadLitePage(1, width) { wire, wireWidth ->
                calls += wire to wireWidth
                MusicPage(emptyList(), wire, wireWidth, null, true)
            }
            if (width in noLegacyWindow) {
                assertNull("width $width", result)
                assertTrue("width $width made wire reads", calls.isEmpty())
            } else {
                assertNotNull("width $width", result)
                assertEquals(slices(width), calls)
            }
        }
        assertNull(LegacyKugouSearch.loadLitePage(Int.MAX_VALUE, 50) { _, _ ->
            error("overflowed wire page must not reach the provider")
        })

        val pages = KugouGuestSearchPages<String> { "anonymous" }
        val traces = mutableListOf<String>()
        suspend fun read(page: Int) = pages.read("grouped", page, 31, { "reviewed-lite" },
            native = { MusicPage(listOf(liteTrack('F', "40")), page, 31, 90, true).also { traces += "native:$page" } },
            reviewed = { _, _ ->
                traces += "reviewed:$page"
                LegacyKugouSearch.loadLitePage(page, 31) { _, _ ->
                    error("unrepresentable window must not reach the provider")
                }
            })
        assertEquals("F".repeat(32), read(1).items.single().id.value)
        assertEquals("F".repeat(32), read(2).items.single().id.value)
        assertEquals(listOf("reviewed:1", "native:1", "native:2"), traces)
    }

    @Test fun shortGroupedChunksKeepFirstFileHashIdentityAndTrustWireTermination() = runBlocking {
        val calls = mutableListOf<Pair<Int, Int>>()
        val result = requireNotNull(LegacyKugouSearch.loadLitePage(2, 25) { wire, width ->
            calls += wire to width
            val (rows, more) = when (wire) {
                6 -> listOf(liteTrack('A', "101"), liteTrack('B', "201")) to true
                7 -> listOf(liteTrack('A', "102"), liteTrack('C', "301")) to true
                8 -> emptyList<MusicTrack>() to false
                else -> error("definitive last response must end the read")
            }
            // Group expansion/filtering is allowed to produce fewer tracks than a wire page.
            MusicPage(rows, wire, width, total = null, hasMore = more)
        })
        assertEquals(listOf(6 to 5, 7 to 5, 8 to 5), calls)
        assertEquals(listOf("A", "B", "C").map { it.repeat(32) }, result.items.map { it.id.value })
        val adapted = result.items.map { LegacyKugouSearch.legacyTrack(LegacyKugouSearch.lite, it) }
        assertEquals(listOf(101L, 201L, 301L),
            adapted.map { (it.providerMetadata as ProviderTrackMetadata.Kugou).albumAudioId })
        assertEquals(2, result.page)
        assertEquals(25, result.pageSize)
        assertNull(result.total)
        assertFalse(result.hasMore)
    }

    @Test fun changedTotalAllowsOnlyFirstPageFallbackAndNeverSplicesContinuation() = runBlocking {
        suspend fun trace(driftAt: Int): List<String> {
            val pages = KugouGuestSearchPages<String> { "anonymous" }
            val calls = mutableListOf<String>()
            suspend fun read(page: Int) = pages.read("grouped", page, 25, { "reviewed-lite" },
                native = { MusicPage(listOf(liteTrack('F', "40")), page, 25, 200, true).also { calls += "native:$page" } },
                reviewed = { _, _ ->
                    LegacyKugouSearch.loadLitePage(page, 25) { wire, width ->
                        calls += "wire:$wire/$width"
                        MusicPage(listOf(liteTrack('A', "101")), wire, width,
                            if (wire == driftAt) 201L else 200L, true)
                    }
                })
            assertTrue(read(1).hasMore)
            if (driftAt == 2) assertEquals("F".repeat(32), read(2).items.single().id.value)
            else assertEquals("CONFLICT", runCatching { read(2) }.exceptionOrNull()?.message)
            return calls
        }
        assertEquals(listOf("wire:1/5", "wire:2/5", "native:1", "native:2"), trace(driftAt = 2))
        assertEquals(listOf("wire:1/5", "wire:2/5", "wire:3/5", "wire:4/5", "wire:5/5",
            "wire:6/5", "wire:7/5"), trace(driftAt = 7))
    }

    private fun liteTrack(hash: Char, albumTrackId: String) = MusicTrack(
        MusicResourceId(LegacyKugouSearch.lite.source, hash.toString().repeat(32)), "Song", emptyList(),
        albumTrackId = albumTrackId,
    )
}
