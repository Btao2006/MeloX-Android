package com.lladlam.melox.ui.player

import com.lladlam.melox.core.audio.MeloXNetworkQualityPolicy
import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.audio.MusicQualityRuntime
import com.lladlam.melox.core.audio.NeteaseQualityClient
import com.lladlam.melox.core.audio.PlaybackAudioReport
import com.lladlam.melox.core.audio.resolveDisplayedQuality
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackQualityDisplayTest {
    private val sky = MusicQuality.ImmersiveSurround
    private val standard = MusicQuality.Standard

    @After fun reset() {
        MusicQualityRuntime.selected = standard
        MusicQualityRuntime.clear()
    }

    @Test fun wifiPresetIsNotReplacedByDefaultOrByLateMobileResult() {
        val selected = MeloXNetworkQualityPolicy.resolveEffectiveQuality(true, false, sky, MusicQuality.High, standard)
        MusicQualityRuntime.selected = selected
        val report = PlaybackAudioReport(sky, 2_378_304, "flac")
        MusicQualityRuntime.publish(1, "item", selected, report)
        assertFalse(MusicQualityRuntime.publish(1, "item", MusicQuality.High, PlaybackAudioReport(standard)))
        assertEquals(report, MusicQualityRuntime.state.value.reportFor(1, "item"))
        MusicQualityRuntime.selected = MusicQuality.High
        assertNull(MusicQualityRuntime.state.value.reportFor(1, "item"))
        assertFalse(MusicQualityRuntime.publish(1, "item", sky, report))
    }

    @Test fun repeatedSongEntriesCanReuseAnAnswerWithoutSharingMutableState() {
        MusicQualityRuntime.selected = sky
        val cached = PlaybackAudioReport(sky, 2_378_304, "flac")
        MusicQualityRuntime.publish(7, "a", sky, cached)
        assertNull(MusicQualityRuntime.state.value.reportFor(7, "b"))
        MusicQualityRuntime.publish(7, "b", sky, cached)
        MusicQualityRuntime.publish(7, "b", sky, PlaybackAudioReport(local = true))
        assertEquals(cached, MusicQualityRuntime.state.value.reportFor(7, "a"))
        assertNull(MusicQualityRuntime.state.value.reportFor(7, "b")?.actual)
        assertNull(MusicQualityRuntime.state.value.reportFor(7))
    }

    @Test fun missingLevelStillDisplaysStreamFactsWithoutGuessingQualityOrLayout() {
        val source = JSONObject("""{"br":2378304,"type":"flac"}""")
        val actual = NeteaseQualityClient.resolvedQuality(source, sky)
        assertNull(resolveDisplayedQuality(null, actual, null, sky))
        val track = PlaybackTrackAudio("audio/flac", 44100, 6, -1)
        val details = audioDetails(track, source.getString("type"), source.getInt("br"))
        assertEquals("FLAC · 2378 kbps · 44.1 kHz · 6 channels", details.description { "$it channels" })
        assertEquals("FLAC · 2378 kbps", audioDetails(null, "flac", 2378304).description { error("guessed") })
    }

    @Test fun measuredFormatWinsAndInvalidParametersAreOmitted() {
        val track = PlaybackTrackAudio("audio/mpeg", -1, -1, 128000)
        assertEquals("MP3 · 128 kbps", audioDetails(track, "flac", 256000).description { error("guessed") })
        assertEquals("", audioDetails(null, "null", -1).description { error("guessed") })
        assertEquals(sky, NeteaseQualityClient.resolvedQuality(JSONObject().put("level", " SKY "), sky))
    }
}
