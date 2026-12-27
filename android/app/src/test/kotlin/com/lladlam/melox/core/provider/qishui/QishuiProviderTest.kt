package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.music.model.*
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QishuiProviderTest {
    private val trackId = "7079108541549643812"
    private val trackJson = """{"id":"$trackId","name":"测试歌曲","duration":297240,"artists":[{"id":"a1","name":"歌手"}],"album":{"id":"b1","name":"专辑","url_cover":{"urls":["https://example.com/"],"uri":"cover.jpg"}}}"""
    private val session = QishuiSession(sessionId = "session-test", userId = "u1", nickname = "用户", deviceId = "1234567890123456", installId = "2345678901234567")
    private fun client(body: (Request) -> String) = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body(chain.request()).toResponseBody()).build()
    }.build()

    private fun seo(duration: Double = 30.0, encrypted: Boolean = false): JSONObject = JSONObject().put("seo_track", JSONObject().put("track", JSONObject(trackJson)))
        .put("track_player", JSONObject().put("expire_at", 1793000000L).put("video_model", JSONObject()
            .put("video_duration", duration).apply { if (encrypted) put("spade_a", "encrypted") }
            .put("video_list", org.json.JSONArray("""[{"main_url":"https://audio.douyinvod.com/test.m4a","video_meta":{"bitrate":128000,"vtype":"m4a"}}]""")).toString()))

    @Test fun unwrapsSearchFeedWithoutLosingLongIdsOrMilliseconds() {
        val resource = JSONObject("""{"entity":{"track_wrapper":{"track":$trackJson}}}""")
        val track = checkNotNull(QishuiParsing.track(resource))
        assertEquals(MusicResourceId(MusicSource.Qishui, trackId), track.id)
        assertEquals(297240L, track.durationMs)
        assertEquals("歌手", track.artistText)
        assertEquals("https://p3.douyinpic.com/aweme/720x720/cover.jpg", track.artworkUrl)
    }

    @Test fun h5PreviewIsNeverAdvertisedAsFullPlayback() = runBlocking {
        val track = checkNotNull(QishuiParsing.track(JSONObject(trackJson)))
        val result = QishuiProvider({ session }, client { seo().toString() }).resolvePlayback(track, AudioQualityTier.High)
        assertTrue(result is PlaybackResolution.Preview)
        assertEquals(30000L, (result as PlaybackResolution.Preview).durationMs)
    }

    @Test fun fullPlaybackDoesNotForwardSessionToCdn() = runBlocking {
        val provider = QishuiProvider({ session }, client { request ->
            when {
                request.url.encodedPath.endsWith("/client/token/get/") -> {
                    assertNull(request.header("Cookie"))
                    """{"client_token":"test-client-token"}"""
                }
                request.url.host == "open.douyin.com" -> {
                    // 车机通道优先探测：无可用播放信息 ⇒ 回退到 luna/pc。
                    assertNull(request.header("Cookie"))
                    """{"data":{"media_list":[]}}"""
                }
                else -> {
                    assertEquals("sessionid=session-test", request.header("Cookie"))
                    assertEquals("/luna/media-player", request.url.encodedPath)
                    val buffer = okio.Buffer()
                    request.body!!.writeTo(buffer)
                    assertEquals(trackId, JSONObject(buffer.readUtf8()).getString("media_id"))
                    JSONObject().put("player_infos", org.json.JSONArray().put(
                        seo(297.24).getJSONObject("track_player").put("media_id", trackId),
                    )).toString()
                }
            }
        })
        val result = provider.resolvePlayback(checkNotNull(QishuiParsing.track(JSONObject(trackJson))), AudioQualityTier.Lossless)
        assertTrue(result is PlaybackResolution.Playable)
        result as PlaybackResolution.Playable
        assertNull(result.requestHeaders["Cookie"])
        assertEquals(AudioQualityTier.Standard, result.actualQuality)
        assertEquals(1793000000000L, result.expiresAtEpochMs)
    }

    @Test fun encryptedOrUntrustedAudioIsNotResolved() {
        assertNull(QishuiParsing.audio(seo(encrypted = true), 297240L, AudioQualityTier.Standard))
        assertFalse(QishuiParsing.isAudioUrl("https://douyinvod.com.attacker.invalid/a.m4a"))
        assertFalse(QishuiParsing.isAudioUrl("http://audio.douyinvod.com/a.m4a"))
        assertFalse(QishuiParsing.isAudioUrl("https://user:secret@audio.douyinvod.com/a.m4a"))
    }

    @Test fun searchUsesOpaqueUpstreamCursorAndPreservesAllResults() = runBlocking {
        val api = QishuiApiClient({ session }, client { request ->
            val cursor = request.url.queryParameter("cursor")
            assertTrue(cursor == "0" || cursor == "next-token")
            """{"result_groups":[{"data":[{"entity":{"track":$trackJson}}]}],"has_more":${cursor == "0"},"next_cursor":"next-token"}"""
        })
        val first = api.search("测试", 1, 30)
        assertEquals(trackId, first.items.single().id.value)
        assertTrue(first.hasMore)
        assertFalse(api.search("测试", 2, 30).hasMore)
    }

    @Test fun fallbackDoesNotSwitchTransportHalfwayThroughSearch() = runBlocking {
        val anonymous = QishuiSession()
        val paths = mutableListOf<String>()
        val provider = QishuiProvider({ anonymous }, client { request ->
            val path = request.url.encodedPath
            paths += path
            when {
                path.endsWith("/client/token/get/") -> """{"client_token":"test-client"}"""
                path.endsWith("/search/") -> {
                    val body = okio.Buffer().also { request.body!!.writeTo(it) }
                    val cursor = JSONObject(body.readUtf8()).getString("cursor")
                    if (cursor != "0") throw java.io.IOException("car continuation failed")
                    """{"data":{"result_groups":[{"id":"tracks","has_more":true,"data":[{"entity":{"track":{"base_info":{"id":"$trackId","name":"测试歌曲"}}}}]}]}}"""
                }
                else -> error("must not switch a car continuation to PC")
            }
        })
        assertEquals(trackId, provider.searchSongs("汽水", 1, 30).items.single().id.value)
        assertTrue(runCatching { provider.searchSongs("汽水", 2, 30) }.exceptionOrNull() is java.io.IOException)
        assertEquals(2, paths.count { it.endsWith("/search/") })
        assertFalse(paths.any { it.endsWith("/luna/pc/search/track") })
    }

    @Test fun anonymousLibraryRequiresLogin() {
        val api = QishuiApiClient({ QishuiSession() }, client { fail("Must not send signed-out library request"); "{}" })
        assertThrows(java.io.IOException::class.java) { runBlocking { api.userPlaylists(1, 30) } }
    }

    @Test fun storageIdentityRoundTrips() {
        assertEquals(MusicSource.Qishui, MusicSource.fromStorageValue("qishui"))
        assertNotEquals(MusicResourceId(MusicSource.Netease, trackId), MusicResourceId(MusicSource.Qishui, trackId))
    }

    @Test fun qrFlowKeepsCreationCookiesAndExtractsOnlyTheConfirmedSession() = runBlocking {
        var polls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            val body = when (request.url.encodedPath) {
                "/passport/web/get_qrcode/" -> {
                    assertNull(request.header("Cookie"))
                    assertEquals("2345678901234567", request.url.queryParameter("iid"))
                    response.addHeader("Set-Cookie", "passport_csrf_token=initial; Path=/; Secure")
                    """{"data":{"token":"poll-token","is_frontier":false,"qrcode_index_url":"https://bff-pc.qishui.com/ucenter_web/app/sdk-next?token=scan%2Btoken"}}"""
                }
                "/passport/web/check_qrconnect/" -> {
                    assertEquals("2345678901234567", request.url.queryParameter("iid"))
                    assertNull(request.header("x-tt-passport-csrf-token"))
                    val form = request.body as okhttp3.FormBody
                    val fields = (0 until form.size).associate { form.name(it) to form.value(it) }
                    assertEquals("poll-token", fields["token"])
                    assertEquals("true", fields["is_frontier"])
                    if (++polls == 1) {
                        assertEquals("passport_csrf_token=initial", request.header("Cookie"))
                        response.addHeader("Set-Cookie", "passport_csrf_token=rotated; Path=/; Secure")
                        """{"data":{"status":"scanned"}}"""
                    } else {
                        assertEquals("passport_csrf_token=rotated", request.header("Cookie"))
                        """{"data":{"status":3,"redirect_url":"https://api.qishui.com/passport/callback"}}"""
                    }
                }
                "/passport/callback" -> {
                    assertEquals("GET", request.method)
                    assertEquals("passport_csrf_token=rotated", request.header("Cookie"))
                    response.addHeader("Set-Cookie", "sessionid_ss=confirmed-session; Path=/; Secure")
                    "<html>Signed in</html>"
                }
                "/luna/pc/me" -> {
                    assertEquals("passport_csrf_token=rotated; sessionid_ss=confirmed-session", request.header("Cookie"))
                    """{"my_info":{"id":"new-user","nickname":"New User"}}"""
                }
                else -> error("Unexpected request path")
            }
            response.body(body.toResponseBody()).build()
        }.build()
        val api = QishuiApiClient({ session }, client)
        val qr = api.createQr("")
        assertEquals("https://bff-pc.qishui.com/ucenter_web/app/sdk-next?token=scan%2Btoken", qr.link)
        val scanned = api.pollQr(qr)
        assertEquals(QishuiApiClient.QrStatus.Scanned, scanned.status)
        assertNull(scanned.session)
        val authorized = api.pollQr(qr)
        assertEquals(QishuiApiClient.QrStatus.Confirmed, authorized.status)
        val newSession = checkNotNull(authorized.session)
        assertEquals("confirmed-session", newSession.sessionId)
        assertEquals("new-user", api.profile(newSession)?.id)
    }

    @Test fun scanLoginUrlReturnsTheServerQrIndexVerbatim() {
        val index = "https://bff-pc.qishui.com/ucenter_web/app/sdk-next?next_url=x&qr_source_aid=386088&token=abc_123&uc_sdk=scan-auth"
        assertEquals(index, scanLoginUrl(index, "Pixel 8"))
        assertNull(scanLoginUrl("https://example.com/without-token", "Pixel"))
        assertNull(scanLoginUrl("", "Pixel"))
    }

    @Test fun qrConfirmationKeepsFullPassportCookieAndAcceptsRedirect() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val creating = chain.request().url.encodedPath.endsWith("get_qrcode/")
            if (creating) {
                assertNull(chain.request().header("Cookie"))
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .addHeader("Set-Cookie", "sessionid=qr-session; Path=/; Domain=.douyin.com")
                    .addHeader("Set-Cookie", "passport_csrf_token=csrf-token; Path=/")
                    .body("""{"data":{"token":"qr-token","qrcode_index_url":"https://bff-pc.qishui.com/ucenter_web/app/sdk-next?token=qr-token"}}""".toResponseBody())
                    .build()
            } else {
                val cookie = chain.request().header("Cookie").orEmpty()
                assertTrue(cookie.contains("sessionid=qr-session"))
                assertTrue(cookie.contains("passport_csrf_token=csrf-token"))
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(302).message("Found")
                    .addHeader("Location", "https://api.qishui.com/")
                    .addHeader("Set-Cookie", "sessionid=confirmed-session; Path=/")
                    .addHeader("Set-Cookie", "sid_tt=tt-session; Path=/")
                    .body("".toResponseBody())
                    .build()
            }
        }.build()
        val api = QishuiApiClient({ QishuiSession() }, client)
        val qr = api.createQr("MeloX")
        val authorized = checkNotNull(api.pollQr(qr).session)
        assertEquals("confirmed-session", authorized.sessionId)
        assertTrue(authorized.cookie.contains("sessionid=confirmed-session"))
        assertTrue(authorized.cookie.contains("sid_tt=tt-session"))
    }

    @Test fun qrVerificationAndRateLimitDoNotSignIn() = runBlocking {
        var polls = 0
        val api = QishuiApiClient({ session }, client { request ->
            if (request.url.encodedPath.endsWith("get_qrcode/")) {
                """{"data":{"token":"qr-token","qrcode_index_url":"https://bff-pc.qishui.com/ucenter_web/app/sdk-next?token=qr-token"}}"""
            } else {
                val code = if (++polls == 1) 7 else 2046
                """{"data":{"status":"3","error_code":$code}}"""
            }
        })
        val qr = api.createQr("MeloX")
        val limited = api.pollQr(qr)
        assertEquals(QishuiApiClient.QrStatus.RateLimited, limited.status)
        assertNull(limited.session)
        val verification = api.pollQr(qr)
        assertEquals(QishuiApiClient.QrStatus.VerificationRequired, verification.status)
        assertNull(verification.session)
    }

    @Test fun qrConfirmationRejectsCallbacksOutsideTheApiOrigin() {
        val api = QishuiApiClient({ session }, client { request ->
            when (request.url.encodedPath) {
                "/passport/web/get_qrcode/" ->
                    """{"data":{"token":"qr-token","qrcode_index_url":"https://bff-pc.qishui.com/ucenter_web/app/sdk-next?token=qr-token"}}"""
                "/passport/web/check_qrconnect/" ->
                    """{"data":{"status":"confirmed","redirect_url":"https://api.qishui.com.example.org/callback"}}"""
                else -> error("Must not send a callback request")
            }
        })
        assertThrows(java.io.IOException::class.java) {
            runBlocking { api.pollQr(api.createQr("MeloX")) }
        }
    }
}
