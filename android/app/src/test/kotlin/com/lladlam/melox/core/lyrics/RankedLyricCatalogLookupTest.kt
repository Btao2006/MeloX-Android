package com.lladlam.melox.core.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RankedLyricCatalogLookupTest {
    @Test fun sourceOrderSafetyScoreAndFirstTieRemainStable() = runBlocking {
        val seen = mutableListOf<Int>()
        val row = rankedLyricCatalogLookup(listOf(0,1,2,3),{ term ->
            seen += term
            when (term) { 0 -> error("catalog unavailable"); 1 -> listOf("unsafe"); else -> listOf("low","first","tied") }
        }) { _, r -> when(r) { "unsafe" -> null; "low" -> 0; else -> 1 } }
        assertEquals("first",row); assertEquals(listOf(0,1,2),seen)
    }
    @Test fun cancellationNeverQueriesAnotherCatalogTerm() {
        var calls = 0
        assertThrows(CancellationException::class.java) { runBlocking {
            rankedLyricCatalogLookup<Int,String>(listOf(1,2),{ calls++; throw CancellationException() }) { _,_ -> 1 }
        } }
        assertEquals(1,calls)
    }
    @Test fun recognitionKeyKeepsLettersAndNumbersIncludingCjk() {
        assertEquals("晴天live2026", lyricCatalogTextKey(" 晴天 (LIVE!) 2026 🎵"))
    }
}
