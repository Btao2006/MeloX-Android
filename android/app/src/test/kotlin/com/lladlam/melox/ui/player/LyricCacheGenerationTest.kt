package com.lladlam.melox.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricCacheGenerationTest {
    @Test
    fun clearingCacheRejectsAlreadyRunningWorkForTheSameTrack() {
        val epoch = LyricCacheGeneration()
        val before = epoch.updates.value
        val pending = LyricCacheGeneration.key(before, "track:abc")
        assertTrue(epoch.accepts(pending))

        epoch.advance()
        assertFalse(epoch.isCurrent(before))
        assertFalse(epoch.accepts(pending))

        val fresh = epoch.updates.value
        assertEquals(before + 1, fresh)
        assertTrue(epoch.isCurrent(fresh))
        assertTrue(epoch.accepts(LyricCacheGeneration.key(fresh, "track:abc")))
    }
}
