package com.lladlam.melox.core.provider.jellyfin

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class JellyfinFavoriteToggleTest {
    @Test fun toggleWritesOnceAndReturnsConfirmedValue() = runBlocking {
        val writes = mutableListOf<Boolean>()
        assertTrue(toggleJellyfinFavorite({ true }, { false }) { writes += it })
        assertFalse(toggleJellyfinFavorite({ true }, { true }) { writes += it })
        assertEquals(listOf(true, false), writes)
    }

    @Test fun switchingAfterReadPreventsTheWrite() = runBlocking {
        var original = true
        var writes = 0
        val error = runCatching {
            toggleJellyfinFavorite({ original }, { original = false; false }) { writes++ }
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(0, writes)
    }

    @Test fun aLostWriteResponseIsNotRetriedAgainstEitherAccount() = runBlocking {
        val lost = IOException()
        var writes = 0
        val result = runCatching {
            toggleJellyfinFavorite({ true }, { false }) { writes++; throw lost }
        }.exceptionOrNull()
        assertSame(lost, result)
        assertEquals(1, writes)
    }
}
