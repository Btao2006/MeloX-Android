package com.lladlam.melox.core.lyrics

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ConfirmedLyricAssociationTest {
    @Test fun staleAtLookupOrInsideStoreNeverWrites() = runBlocking {
        var reads = 0; var writes = 0; var live = false
        suspend fun attempt(dropDuringSearch: Boolean, dropAtLock: Boolean) = commitLyricAssociation(
            current = { live }, propose = { reads++; if (dropDuringSearch) live=false; "proposal" },
            commit = { _, current -> if (dropAtLock) live=false; current().also { if(it) writes++ } })
        assertFalse(attempt(false,false)); assertEquals(0,reads)
        live=true; assertFalse(attempt(true,false)); live=true; assertFalse(attempt(false,true))
        assertEquals(0,writes); live=true; assertTrue(attempt(false,false)); assertEquals(1,writes)
    }
    @Test fun cancellationAfterSynchronousLookupAndAtStoreIsNotAnEmptySuccess() = runBlocking {
        var writes = 0
        for (cancelInStore in listOf(false,true)) {
            val task = launch {
                val job = currentCoroutineContext()[Job]!!
                commitLyricAssociation({ true }, { if (!cancelInStore) job.cancel(); "proposal" }) { _, current ->
                    if (cancelInStore) job.cancel()
                    current().also { if (it) writes++ }
                }
            }
            task.join(); assertTrue(task.isCancelled)
        }
        assertEquals(0,writes)
    }
}
