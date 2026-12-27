package com.lladlam.melox.ui.library

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class NativePlaylistRemovalTest {
    private fun row(native: Boolean = true, id: Long = 12, provider: Boolean = false, app: Boolean = false,
        liked: Long? = null, type: Int? = null, uid: Long? = 7, creator: Long? = 7) =
        NativePlaylistRemoval.select(native, id, provider, app, liked, type, uid, creator)

    @Test fun onlyNativeAccountAndOrdinaryNativeRowsCanOfferAction() {
        listOf(row(native = false), row(provider = true), row(id = -44), row(id = 0), row(app = true),
            row(liked = 12), row(type = 5), row(uid = null), row(uid = 0)).forEach { assertNull(it) }
        assertFalse(row()!!.unsubscribe)
        assertFalse(row(creator = null)!!.unsubscribe) // native client still checks the authoritative owner
        assertTrue(row(creator = 8)!!.unsubscribe)
    }
    @Test fun withdrawnActionNeverInvokesAndUnknownOutcomeIsNotRetried() = runBlocking {
        val plan = row()!!
        var calls = 0
        assertTrue(runCatching { plan.dispatch({ false }) { calls++ } }.isFailure)
        assertEquals(0, calls)
        assertTrue(runCatching {
            plan.dispatch({ true }) { assertEquals(12L, it.playlistId); assertEquals(7L, it.accountId); calls++; error("unknown") }
        }.isFailure)
        assertEquals(1, calls)
    }
}
