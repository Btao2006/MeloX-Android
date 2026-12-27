package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.provider.qishui.QishuiParsing
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeMediaBoundaryTest {
    private val source = requireNotNull(SourceId.parse("plugin:org.melox.qishui"))
    private val item = MusicTrack(MusicResourceId(source, "9007199254740993"), "Song", emptyList())
    private fun reference(id: Any = item.id.value) = JSONObject().put("type", "nativeAccountMedia").put("id", id)

    @Test fun nativeMediaRequiresAnExactReferenceAndAReviewedRuntime() = runBlocking {
        ReviewedKugouMedia.checkReference(item, reference(), "resolveDownload")
        for (input in listOf(reference("17"), reference(9007199254740993L), reference().put("url", "https://example.test"))) {
            assertTrue(runCatching { ReviewedKugouMedia.checkReference(item, input, "resolveDownload") }.isFailure)
        }
        assertTrue(runCatching { ReviewedKugouMedia.checkReference(item, reference(), "resolveFallback") }.isFailure)
        val manifest = PluginManifest(source, "Test", "0.2.0", 1, "index.js", setOf(PluginCapability.Playback), emptySet())
        val provider = PluginMusicProvider(manifest, PluginInvoker { _, _ -> reference().toString() })
        assertTrue(runCatching { provider.resolvePlayback(item, AudioQualityTier.Standard) }.isFailure)
        assertFalse(ReviewedQishuiMedia.authorized(manifest, "0".repeat(64)))
    }

    @Test fun ticketAndPcSlotsCannotBothAuthorizeNativePlayback() {
        assertTrue(ReviewedQishuiMedia.acceptsTicket(null, "ticket", "42", 200, 100))
        assertFalse(ReviewedQishuiMedia.acceptsTicket("pc-slot", "ticket", "42", 200, 100))
        assertFalse(ReviewedQishuiMedia.acceptsTicket(null, "ticket", "42", 100, 100))
        assertFalse(ReviewedQishuiMedia.acceptsTicket(null, "ticket", "", 200, 100))
        assertFalse(ReviewedQishuiMedia.acceptsTicket(null, "", "42", 200, 100))
    }

    @Test fun strictFullMediaRequiresKnownQualityAndMatchingDuration() {
        val url = "https://audio.douyinvod.com/fixture.m4a"
        fun model(branch: String, quality: String, duration: Double, expired: Boolean = false) = JSONObject("""{
            "player_info":{"$branch":{"video_model_info":{"expire_at":${if (expired) 1 else 0},"video_model":{
              "video_duration":$duration,"video_list":[{"main_url":"$url","video_meta":{"quality":"$quality","bitrate":128000,"vtype":"m4a"}}]
            }}}}
        }""")
        fun read(track: JSONObject) = QishuiParsing.carCandidates(track, 180_000L, AudioQualityTier.Standard, strictMetadata = true)
        assertEquals(AudioQualityTier.Standard, read(model("full", "medium", 180.0)).single().tier)
        assertTrue(read(model("preview", "medium", 20.0)).single().preview)
        assertTrue(read(model("full", "unknown", 180.0)).isEmpty())
        assertTrue(read(model("full", "medium", 20.0)).isEmpty())
        assertTrue(read(model("full", "medium", 180.0, expired = true)).isEmpty())
        assertTrue(read(model("full", "hires", 180.0)).isEmpty())
        assertFalse(QishuiParsing.matchesFullDuration(null, 180_000L))
    }
}
