package com.lladlam.melox.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloXPendingSeekTest {
    @Test fun durationSurvivesBufferingAndUsesTheNewDeck() {
        assertEquals(184000L, stableSongDuration(null, Long.MIN_VALUE, 184000, 0))
        assertEquals(243690L, stableSongDuration(243690, 184000, 184000, 0))
        assertEquals(187500L, stableSongDuration(null, 0, 0, 187500))
        assertEquals(0L, stableSongDuration(null, -1, 0, -1))
    }

    private val seek = MeloXPendingSeek("song", targetMs = 90_000L, requestedRealtimeMs = 1_000L)

    @Test
    fun stalePreSeekPositionIsIgnoredRightAfterSeek() {
        val r = resolveSeekAwarePositionMs(seek, "song", 30_000L, 1_300L)
        assertEquals(90_000L, r.positionMs)
        assertFalse(r.settled)
    }

    @Test
    fun positionNearTargetSettlesTheSeek() {
        val r = resolveSeekAwarePositionMs(seek, "song", 90_400L, 1_500L)
        assertEquals(90_400L, r.positionMs)
        assertTrue(r.settled)
    }

    @Test
    fun timeoutFallsBackToReportedPosition() {
        val r = resolveSeekAwarePositionMs(seek, "song", 30_000L, 1_000L + MeloXSeekSettleTimeoutMs)
        assertEquals(30_000L, r.positionMs)
        assertTrue(r.settled)
    }

    @Test
    fun shortSeekDoesNotSnapBackToPreSeekPosition() {
        val shortSeek = MeloXPendingSeek("song", targetMs = 31_000L, requestedRealtimeMs = 1_000L)
        val r = resolveSeekAwarePositionMs(shortSeek, "song", 30_000L, 1_100L)
        assertEquals(31_000L, r.positionMs)
        assertFalse(r.settled)
    }

    @Test
    fun trackChangeOrNoSeekUsesReportedPosition() {
        assertEquals(MeloXResolvedPosition(5_000L, true), resolveSeekAwarePositionMs(seek, "other", 5_000L, 1_100L))
        assertEquals(MeloXResolvedPosition(0L, true), resolveSeekAwarePositionMs(null, "song", -3L, 1_100L))
    }
}
