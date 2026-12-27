package com.lladlam.melox.core.provider.youtubemusic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubePlaylistContinuationTest {
    @Test fun acceptsFullIntermediateAndExactTailOrOutOfRangePage() {
        assertTrue(checkedYouTubePlaylistContinuation(0, 40, 40, 43L, true))
        assertFalse(checkedYouTubePlaylistContinuation(40, 40, 3, 43L, false))
        assertFalse(checkedYouTubePlaylistContinuation(80, 40, 0, 43L, false))
        assertTrue(checkedYouTubePlaylistContinuation(0, 40, 40, null, true))
    }

    @Test fun rejectsPrematureEndAndOverstatedContinuation() {
        assertThrows(IllegalArgumentException::class.java) { checkedYouTubePlaylistContinuation(0, 40, 40, 43L, false) }
        assertThrows(IllegalArgumentException::class.java) { checkedYouTubePlaylistContinuation(0, 40, 40, 40L, true) }
        assertThrows(IllegalArgumentException::class.java) { checkedYouTubePlaylistContinuation(40, 40, 2, 43L, false) }
    }

    @Test fun missingFlagAndShortNonFinalPageAreNotACompleteSnapshot() {
        assertThrows(IllegalArgumentException::class.java) { checkedYouTubePlaylistContinuation(0, 40, 5, null, null) }
        assertThrows(IllegalArgumentException::class.java) { checkedYouTubePlaylistContinuation(0, 40, 5, null, true) }
    }
}
