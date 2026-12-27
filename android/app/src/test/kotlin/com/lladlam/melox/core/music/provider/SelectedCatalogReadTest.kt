package com.lladlam.melox.core.music.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SelectedCatalogReadTest {
    @Test fun selectedNullEmptyFailedAndStaleNeverTriggerCompatibilityRead() = runBlocking {
        var native = 0
        val fallback: suspend () -> String? = { native++; "native" }
        assertNull(selectedCatalogRead<String?>({ true }) { null }.orCompatibility(fallback))
        assertEquals("", selectedCatalogRead({ true }) { "" }.orCompatibility(fallback))
        assertTrue(runCatching { SelectedCatalogRead.Failed.orCompatibility(fallback) }.isFailure)
        assertTrue(runCatching { SelectedCatalogRead.Stale.orCompatibility(fallback) }.isFailure)
        assertEquals(0, native)
        assertEquals("native", SelectedCatalogRead.NotSelected.orCompatibility(fallback))
        assertEquals(1, native)
    }

    @Test fun cancellationEscapesAndLateAccountChangeDropsData() = runBlocking {
        val cancel = CancellationException("cancel")
        assertSame(cancel, runCatching { selectedCatalogRead({ true }) { throw cancel } }.exceptionOrNull())
        var current = true
        assertSame(SelectedCatalogRead.Stale, selectedCatalogRead({ current }) { current = false; 1 })
        assertSame(SelectedCatalogRead.Failed, selectedCatalogRead({ true }) { error("fixture failure") })
    }
}
