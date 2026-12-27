package com.lladlam.melox.core.audio

import java.io.IOException
import java.net.SocketTimeoutException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

class NeteaseQualityClientPolicyTest {
    @Test fun nativeDownloadRequiresTheExactUniqueSongAndSuccessfulRow() {
        val intended = 9007199254740993L
        val response = JSONObject("""{"data":[{"id":17,"code":200},{"id":"9007199254740993","code":200}]}""")
        assertEquals(intended, NeteaseQualityClient.exactDownloadRow(response, intended)?.getLong("id"))
        assertNull(NeteaseQualityClient.exactDownloadRow(response, 18))
        assertNull(NeteaseQualityClient.exactDownloadRow(JSONObject("""{"data":{"id":"9007199254740993","code":403}}"""), intended))
        response.getJSONArray("data").put(JSONObject().put("id", intended).put("code", 200))
        assertNull(NeteaseQualityClient.exactDownloadRow(response, intended))
    }

    @Test
    fun detailMatchesTopLevelPrivilegeBySongIdAndMergesFlags() {
        val availability = NeteaseQualityClient.parseAvailability(
            JSONObject("""{
                "songs":[{"id":1},{"id":2,"hr":null,"privilege":{"flag":4096}}],
                "privileges":[{"id":2,"flag":65536,"playMaxBrLevel":"jymaster"},{"id":1,"flag":260}]
            }"""),
            2,
        )

        assertEquals(MusicQuality.UltraClearMaster, availability.maxQuality)
        assertEquals(65536 or 4096, availability.privilegeFlags)
        assertEquals(MusicQuality.UltraClearMaster, MusicQuality.UltraClearMaster.playbackCandidates(availability).first())
        assertEquals(true, availability.supports("hires"))
    }

    @Test
    fun losslessSongKeepsMasterFallbackAndAllowsDolbyNegotiation() {
        val availability = NeteaseQualityClient.parseAvailability(
            JSONObject("""{
                "songs":[{"id":2734095194,"sq":{"br":985982},"hr":null}],
                "privileges":[{"id":2734095194,"flag":260,"playMaxBrLevel":"lossless","maxBrLevel":"jymaster"}]
            }"""),
            2734095194,
        )

        // Master is not offered for this song, so the peer tier Dolby is tried before Lossless.
        assertEquals(
            listOf(MusicQuality.Dolby, MusicQuality.Lossless, MusicQuality.High, MusicQuality.Standard),
            MusicQuality.UltraClearMaster.playbackCandidates(availability),
        )
        assertEquals(MusicQuality.Dolby, MusicQuality.Dolby.playbackCandidates(availability).first())
        assertEquals(985982, availability.lossless?.bitrate)
    }

    @Test
    fun reportsServerConfirmedDolbyOrItsExplicitFallback() {
        assertEquals(MusicQuality.Dolby, NeteaseQualityClient.resolvedQuality(JSONObject().put("level", "dolby"), MusicQuality.Dolby))
        assertEquals(MusicQuality.Lossless, NeteaseQualityClient.resolvedQuality(JSONObject().put("level", "lossless"), MusicQuality.Dolby))
    }

    @Test
    fun missingServerLevelDoesNotPromoteLossyStreamToRequestedHiRes() {
        val mp3 = JSONObject().put("type", "mp3").put("br", 128_000)
        assertNull(NeteaseQualityClient.resolvedQuality(mp3, MusicQuality.HiResolution))
        assertEquals(MusicQuality.Standard, NeteaseQualityClient.resolvedQuality(mp3.put("level", "standard"), MusicQuality.HiResolution))
    }

    @Test
    fun mixedUnavailableAndTimeoutNeverBecomeTerminalNoSource() {
        listOf(0, 2).forEach { timeoutCandidate ->
            val error = runCatching { fixture(timeoutCandidate).playbackSourceBlocking(42, MusicQuality.Lossless) }.exceptionOrNull()
            assertTrue(error is IOException)
            assertTrue(error?.cause is SocketTimeoutException)
            assertFalse(error is NeteasePlaybackUnavailableException)
        }
    }

    @Test
    fun confirmedUnavailableForAllCandidatesStillAllowsNoSourceFallback() {
        val error = runCatching { fixture(null).playbackSourceBlocking(42, MusicQuality.Lossless) }.exceptionOrNull()
        assertTrue(error is NeteasePlaybackUnavailableException)
    }

    private fun fixture(timeoutCandidate: Int?): NeteaseQualityClient {
        var index = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val detail = request.url.encodedPath.endsWith("/song/detail")
            if (!detail && index++ == timeoutCandidate) throw SocketTimeoutException("fixture: delayed reply")
            val json = if (detail) """{"code":200,"songs":[]}""" else """{"code":200,"data":[{"id":42,"url":null}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(json.toResponseBody("application/json".toMediaType())).build()
        }.build()
        return NeteaseQualityClient(httpClient = client)
    }

    @Test(expected = IOException::class)
    fun unknownLevelIsNotReportedAsDolby() {
        NeteaseQualityClient.resolvedQuality(JSONObject(), MusicQuality.Dolby)
    }

    @Test
    fun anonymousExplicitUnavailableSourceTriggersCrossProviderFallback() {
        val error = NeteaseQualityClient.terminalPlaybackFailure(
            loggedIn = false,
            serverReportedUnavailable = true,
            requestedQuality = MusicQuality.Standard,
            lastError = null,
        )

        assertTrue(error is NeteasePlaybackUnavailableException)
    }

    @Test
    fun anonymousTransportFailureStillUsesOuterUrlFallback() {
        val error = NeteaseQualityClient.terminalPlaybackFailure(
            loggedIn = false,
            serverReportedUnavailable = false,
            requestedQuality = MusicQuality.Standard,
            lastError = null,
        )

        assertNull(error)
    }

    @Test
    fun freeTrialSourceIsNotAcceptedAsFullPlayback() {
        assertTrue(
            NeteaseQualityClient.isPreviewSource(
                JSONObject("""{"freeTrialInfo":{"start":0,"end":30000}}"""),
            ),
        )
    }
}
