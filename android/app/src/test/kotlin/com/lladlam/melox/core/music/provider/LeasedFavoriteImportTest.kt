package com.lladlam.melox.core.music.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LeasedFavoriteImportTest {
    @Test fun onlyAnExplicitUnselectedResultPermitsNativeReads() = runBlocking {
        var calls = 0
        for (result in listOf(FavoriteImportRead.NotSelected, FavoriteImportRead.Stale,
                FavoriteImportRead.Failed("missing"), FavoriteImportRead.Ready(emptyList()) { true })) {
            val outcome = runCatching { selectFavoriteImport({ result }) { calls++; emptyList() } }
            assertEquals(result == FavoriteImportRead.NotSelected || result is FavoriteImportRead.Ready, outcome.isSuccess)
        }
        assertEquals(1, calls)
    }

    @Test fun rechecksDuringPagingAndRetainsGuardForDelayedStorage() = runBlocking {
        var same = true
        val first = readFavoriteLease({ same }) { emptyList() } as FavoriteImportRead.Ready
        assertTrue(first.current())
        val next = readFavoriteLease({ same }) { same = false; emptyList() }
        assertSame(FavoriteImportRead.Stale, next)
        assertFalse(first.current())
    }

    @Test fun preservesCancellationAndDoesNotMisreportExceptionsAsEmptyFavorites() = runBlocking {
        val cancel = CancellationException("cancel")
        assertSame(cancel, runCatching { readFavoriteLease({ true }) { throw cancel } }.exceptionOrNull())
        assertTrue(readFavoriteLease({ true }) { error("broken") } is FavoriteImportRead.Failed)
    }
}
