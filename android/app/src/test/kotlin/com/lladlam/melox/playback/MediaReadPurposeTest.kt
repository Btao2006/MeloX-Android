package com.lladlam.melox.playback

import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.music.model.AudioQualityTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaReadPurposeTest {
    @Test fun analysisNeverReadsQueueOrGlobalQuality() {
        val analysis = MediaReadPurpose.Analysis
        assertEquals(MusicQuality.Standard, analysis.neteaseQuality { error("read playback quality") })
        assertEquals(AudioQualityTier.Standard, analysis.providerQuality { error("read provider runtime") })
        assertFalse(analysis.publishesQuality)
    }

    @Test fun playbackAndItsPrefetchKeepEverySelectedTierAcrossAnalysis() {
        for (purpose in listOf(MediaReadPurpose.Playback, MediaReadPurpose.Prefetch)) {
            for (quality in MusicQuality.entries) {
                assertEquals(quality, purpose.neteaseQuality { quality })
                assertEquals(MusicQuality.Standard, MediaReadPurpose.Analysis.neteaseQuality { quality })
                assertEquals(quality, purpose.neteaseQuality { quality })
            }
            for (tier in AudioQualityTier.entries) {
                assertEquals(tier, purpose.providerQuality { tier })
                assertEquals(AudioQualityTier.Standard, MediaReadPurpose.Analysis.providerQuality { tier })
                assertEquals(tier, purpose.providerQuality { tier })
            }
        }
        assertTrue(MediaReadPurpose.Playback.publishesQuality)
        assertFalse(MediaReadPurpose.Prefetch.publishesQuality)
    }
}
