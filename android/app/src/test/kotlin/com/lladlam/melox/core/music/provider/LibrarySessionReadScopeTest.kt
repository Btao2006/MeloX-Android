package com.lladlam.melox.core.music.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySessionReadScopeTest {
    @Test
    fun unchangedSessionAndProvidersWithoutRevisionCanRead() = runBlocking {
        val active = MutableStateFlow(3L)
        assertEquals(listOf("current rows"), LibrarySessionReadScope(active, 3L).read { listOf("current rows") })
        assertEquals(listOf("legacy rows"), LibrarySessionReadScope(null, null).read { listOf("legacy rows") })
    }

    @Test
    fun stalePageDoesNotStartReadForNewChannel() = runBlocking {
        val active = MutableStateFlow(2L)
        val old = LibrarySessionReadScope(active, 1L)
        var dispatched = false
        val result = runCatching { old.read { dispatched = true } }
        assertFalse(dispatched)
        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test
    fun lateOldChannelRowsCannotPublishIntoNewChannel() = runBlocking {
        val active = MutableStateFlow(1L)
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val old = async {
            runCatching {
                LibrarySessionReadScope(active, 1L).read {
                    started.complete(Unit)
                    finish.await()
                    listOf("old account")
                }
            }
        }
        started.await()
        active.value = 2L
        val current = LibrarySessionReadScope(active, 2L).read { listOf("new account") }
        finish.complete(Unit)
        assertTrue(old.await().exceptionOrNull() is CancellationException)
        assertEquals(listOf("new account"), current)
    }

    @Test
    fun staleErrorsAreDiscardedButCurrentFailureAndCancellationArePreserved() = runBlocking {
        val active = MutableStateFlow(1L)
        val scope = LibrarySessionReadScope(active, 1L)
        val failure = IllegalStateException("offline")
        val cancelled = CancellationException("provider cancelled")
        assertSame(failure, runCatching { scope.read { throw failure } }.exceptionOrNull())
        assertSame(cancelled, runCatching { scope.read { throw cancelled } }.exceptionOrNull())
        val former = runCatching { scope.read { active.value = 2L; throw failure } }
        assertTrue(former.exceptionOrNull() is CancellationException)
    }
}
