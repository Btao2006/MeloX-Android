package com.lladlam.melox.core.network

import org.junit.Assert.*
import org.junit.Test

class FavoriteJournalTest {
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)
    private var disk = "[]"
    private fun open() = FavoriteJournal({ disk }, { disk = it; true })

    @Test fun processDeathBeforeDispatchCanResumeButUnknownOutcomeCannot() {
        val item = FavoriteIntent(a, 81, true)
        open().put(item)
        assertEquals(listOf(item), open().select(a, false))
        open().dispatch(item)
        assertTrue(open().select(a, false).isEmpty())
        assertTrue(runCatching { open().dispatch(item) }.isFailure)
        val pending = open().select(a, true)
        open().reconcile(pending, emptySet())
        assertEquals(pending, open().select(a, true))
        open().reconcile(pending, setOf(81L))
        assertTrue(open().select(a, true).isEmpty())
    }
    @Test fun lateCompletionAndStaleSnapshotDoNotEraseAbaOrOtherLogin() {
        val store = open()
        val first = FavoriteIntent(a, 7, false)
        val other = FavoriteIntent(b, 7, true)
        store.put(first); store.dispatch(first); store.put(other)
        val before = store.select(a, true)
        store.put(FavoriteIntent(a, 7, true))
        val last = FavoriteIntent(a, 7, false)
        store.put(last); store.dispatch(last)
        store.clear(before.toSet()); store.reconcile(before, setOf(8L))
        assertEquals(listOf(last.copy(pending = true)), open().select(a, true))
        assertEquals(listOf(other), open().select(b, false))
    }
    @Test fun uncertainPersistenceAndLegacyRowsCannotAuthorizeDispatch() {
        val item = FavoriteIntent(a, 1, true)
        open().put(item)
        assertTrue(runCatching { FavoriteJournal({ disk }, { false }).dispatch(item) }.isFailure)
        disk = """[{"id":1,"liked":true}]"""
        assertTrue(runCatching { open().dispatch(item) }.isFailure)
        assertTrue(isNonIdempotentNeteaseApi("/api/playlist/unsubscribe"))
        assertFalse(isNonIdempotentNeteaseApi("/api/song/like/get"))
    }
}
