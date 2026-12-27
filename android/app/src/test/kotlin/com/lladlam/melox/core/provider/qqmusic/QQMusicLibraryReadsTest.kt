package com.lladlam.melox.core.provider.qqmusic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class QQMusicLibraryReadsTest {
    private data class Session(val account: String, val revision: Int)
    private val first = Session("fixture-account", 1)
    private val refreshed = first.copy(revision = 2)

    @Test fun aStableLinkedReadWinsEvenWhenThePlaylistIsEmpty() = runBlocking {
        val result = qqMusicLibraryRead(first, { first }, { emptyList<String>() }, { error("unexpected fallback") })
        assertTrue(result.isEmpty())
    }

    @Test fun aMissingLinkedCapabilityUsesTheNativeResultOnce() = runBlocking {
        var calls = 0
        val result = qqMusicLibraryRead(first, { first }, { null }, { ++calls; listOf("same", "same") })
        assertEquals(1, calls)
        assertEquals(listOf("same", "same"), result)
    }

    @Test fun sameAccountNewSessionCannotStartFallbackOrPublishEitherRead() {
        for (point in listOf("before", "linked", "beforeFallback", "fallback")) {
            var state = if (point == "before") refreshed else first
            var fallbackCalls = 0
            assertThrows(IllegalStateException::class.java) {
                runBlocking {
                    qqMusicLibraryRead<Session, String>(first, { state }, {
                        if (point == "linked" || point == "beforeFallback") state = refreshed
                        if (point == "linked") "old" else null
                    }, { ++fallbackCalls; state = refreshed; "old" })
                }
            }
            assertEquals(if (point == "fallback") 1 else 0, fallbackCalls)
        }
    }

    @Test fun cancelledLinkedReadDoesNotEnterNativeFallback() {
        assertThrows(CancellationException::class.java) {
            runBlocking {
                qqMusicLibraryRead(first, { first }, { throw CancellationException() }, { error("unexpected fallback") })
            }
        }
    }
}
