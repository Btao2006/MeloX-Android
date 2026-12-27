package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import org.junit.Assert.*
import org.junit.Test

class JellyfinNativePlaybackTest {
    private val session = JellyfinSession("https://jellyfin.test/proxy/", "fixture", "user")
    private val track = MusicTrack(MusicResourceId(MusicSource.Jellyfin, "audio"), "Fixture", emptyList())

    @Test fun nativeStreamKeepsLegacyIdAndDoesNotCarryOverIntoAnotherSession() {
        var marker = 1
        val expected = marker
        val result = resolveJellyfinNativePlayback(track, AudioQualityTier.Standard, session) { marker == expected }
        assertEquals("https://jellyfin.test/proxy/Audio/audio/universal?MaxStreamingBitrate=128000", result.url)
        assertEquals(mapOf("X-Emby-Token" to "fixture"), result.requestHeaders)
        assertTrue(result.nativeMediaCurrent!!.invoke())
        marker++
        assertFalse(result.nativeMediaCurrent.invoke())
        assertEquals(MusicResourceId(MusicSource.Jellyfin, "audio"), track.id)
    }

    @Test fun switchesBeforeResolutionDoNotReturnAStaleMediaRequest() {
        assertThrows(IllegalStateException::class.java) {
            resolveJellyfinNativePlayback(track, AudioQualityTier.Standard, session) { false }
        }
    }

    @Test fun preservingLosslessDoesNotRequestServerTranscodingCap() {
        val result = resolveJellyfinNativePlayback(track, AudioQualityTier.Lossless, session) { true }
        assertEquals("https://jellyfin.test/proxy/Audio/audio/universal", result.url)
        assertEquals(AudioQualityTier.Lossless, result.actualQuality)
    }
}
