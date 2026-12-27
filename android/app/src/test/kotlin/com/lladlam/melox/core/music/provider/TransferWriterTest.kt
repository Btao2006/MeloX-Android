package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TransferWriterTest {
    private val playlist = MusicPlaylistSummary(MusicResourceId(MusicSource.Local, "p"), "test")
    private val track = MusicTrack(MusicResourceId(MusicSource.Local, "t"), "test", emptyList())

    @Test fun identityChangeStopsBeforeCreateOrAppendOnSameProviderInstance() = runBlocking {
        var selected = "A"
        val writes = mutableListOf<String>()
        val writer = guardedTransferWriter({ selected == "A" },
            { writes += "create"; playlist }, { _, _ -> writes += "append" })
        writer.createDestination("test")
        selected = "B"
        assertTrue(runCatching { writer.append(track, playlist) }.isFailure)
        assertTrue(runCatching { writer.createDestination("other") }.isFailure)
        assertEquals(listOf("create"), writes)
    }

    @Test fun ambiguousCreationIsNotRepeatedAfterLosingLeaseDuringDispatch() = runBlocking {
        var same = true
        var sent = 0
        val writer = guardedTransferWriter({ same }, { sent++; same = false; playlist },
            { _, _ -> fail("append after uncertain create") })
        assertTrue(runCatching { writer.createDestination("test") }.isFailure)
        assertEquals(1, sent)
    }
}
