package com.lladlam.melox.core.provider.bilibili

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

class BilibiliLyricReplacementCandidatesTest {
    @Test fun cancelledLegacySearchCannotReachPersistence() = runBlocking {
        var saved = false
        launch {
            val rows = readLyricReplacementCandidates {
                currentCoroutineContext().cancel()
                listOf("valid row")
            }
            if (rows.isNotEmpty()) saved = true
        }.join()
        assertFalse(saved)
    }

    @Test fun providerCancellationIsPropagated() = runBlocking {
        val cancelled = CancellationException("cancelled")
        val actual = runCatching { readLyricReplacementCandidates<String> { throw cancelled } }
        assertSame(cancelled, actual.exceptionOrNull())
    }

    @Test fun ordinaryFailureRemainsEmptyAndActiveRowsKeepTheirOrder() = runBlocking {
        assertEquals(emptyList<String>(), readLyricReplacementCandidates<String> { throw IOException("offline") })
        val rows = listOf("b", "a")
        assertSame(rows, readLyricReplacementCandidates { rows })
    }
}
