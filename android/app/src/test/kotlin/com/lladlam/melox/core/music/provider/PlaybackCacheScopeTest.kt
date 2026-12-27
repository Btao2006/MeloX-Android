package com.lladlam.melox.core.music.provider

import org.junit.Assert.*
import org.junit.Test

class PlaybackCacheScopeTest {
    @Test fun stableHistoricalKeyAndLazyRotation() {
        var current = ""; var reads = 0
        val adapter = protectedPlaybackScope<Unit> { reads++; current }
        assertEquals(0,reads)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",adapter(Unit).key)
        current = "abc"
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",adapter(Unit).key)
        assertEquals(2,reads)
    }
}
