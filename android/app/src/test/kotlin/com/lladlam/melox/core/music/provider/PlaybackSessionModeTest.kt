package com.lladlam.melox.core.music.provider

import org.junit.Assert.*
import org.junit.Test

class PlaybackSessionModeTest {
    @Test fun selectedReviewedModeChecksOriginalSessionAndExpiryWithoutDowngrade() {
        var identity = "first"; var valid = true
        val mode = pinnedPlaybackMode(identity,{identity},true,true,"unused"){valid} as PlaybackSessionMode.Reviewed
        assertTrue(mode.current()); identity = "next"; assertFalse(mode.current())
        identity = "first"; valid = false; assertFalse(mode.current())
    }
    @Test fun signedInWithoutEligibleMediaNeverBecomesGuest() {
        assertSame(PlaybackSessionMode.Unsupported,pinnedPlaybackMode(1,{1},false,true,"agent"){true})
        var guest = 1
        val mode = pinnedPlaybackMode(guest,{guest},false,false,"guest-agent"){true} as PlaybackSessionMode.Guest
        assertEquals("guest-agent",mode.userAgent); assertTrue(mode.current()); guest++; assertFalse(mode.current())
    }
}
