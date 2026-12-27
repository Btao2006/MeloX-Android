package com.lladlam.melox.core.music.provider

import org.junit.Assert.*
import org.junit.Test

class MediaAccountGuardTest {
    @Test fun missingOrUnsupportedLinkedLeaseIsNotGuest() {
        var guest = 0; var acquired = 0
        val fallback = { guest++; { true } }
        assertNull(bindMediaAccountGuard<String>(true,fallback,{ acquired++; null },{ true },null))
        assertEquals(0,acquired)
        assertNull(bindMediaAccountGuard<String>(true,fallback,{ acquired++; null },{ true },{ true }))
        assertEquals(1,acquired); assertEquals(0,guest)
    }
    @Test fun linkedLeaseAndNativeIdentityBothStayLiveAndNeverRebind() {
        var active = true; var native = "a"; var acquires = 0; var reads = 0
        val guard = bindMediaAccountGuard(true,null,{ acquires++; "a" },{ active },{ reads++; it == native })!!
        assertTrue(guard()); native = "b"; assertFalse(guard())
        active = false; native = "a"; assertFalse(guard())
        assertEquals(1,acquires); assertEquals(2,reads)
    }
    @Test fun unlinkedUsesOnlyItsBoundGuard() {
        var bound = 0; var active = true
        val guard = bindMediaAccountGuard<String>(false,{ bound++; { active } },{ error("unexpected lease") },{ error("unexpected reads") },null)!!
        assertTrue(guard()); active=false; assertFalse(guard()); assertEquals(1,bound)
        assertNull(bindMediaAccountGuard<String>(false,null,{ error("unexpected") },{ true },{ true }))
    }
}
