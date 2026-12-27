package com.lladlam.melox.core.provider.spotify

import com.lladlam.melox.core.music.model.AudioQualityTier
import org.junit.Assert.*
import org.junit.Test

class SpotifyMediaFactsTest {
    @Test fun unknownMetadataDoesNotClaimAnAudioTier() {
        assertNull(SpotifyMediaFacts.fromMetadata("audio/ogg", null).tier)
        assertNull(SpotifyMediaFacts.fromMetadata("application/octet-stream", 320_000).tier)
        assertNull(SpotifyMediaFacts.fromMetadata("audio/ogg", 0).bitrate)
    }

    @Test fun engineOutputUsesItsObservedLossyBitrate() {
        assertEquals(SpotifyMediaFacts("ogg", 160_000, AudioQualityTier.Standard), SpotifyMediaFacts.fromMetadata("audio/ogg", 160_000))
        assertEquals(SpotifyMediaFacts("ogg", 320_000, AudioQualityTier.High), SpotifyMediaFacts.fromMetadata("application/ogg", 320_000))
        assertNotEquals(SpotifyLibrespotPlayback.scopedCacheKey("old-account"), SpotifyLibrespotPlayback.scopedCacheKey("new-account"))
    }
}
