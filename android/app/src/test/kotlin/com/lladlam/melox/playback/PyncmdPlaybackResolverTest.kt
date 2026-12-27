package com.lladlam.melox.playback

import android.app.Application
import com.lladlam.melox.core.provider.pyncmd.PyncmdApiStore
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PyncmdPlaybackResolverTest {
    @Test
    fun bitrateLadderStepsDownFromCeiling() {
        assertEquals(listOf(999, 740, 320), PyncmdPlaybackResolver.bitrateLadder(999))
        assertEquals(listOf(320, 192, 128), PyncmdPlaybackResolver.bitrateLadder(320))
        assertEquals(listOf(128), PyncmdPlaybackResolver.bitrateLadder(128))
    }

    @Test
    fun bitrateLadderNeverComesBackEmpty() {
        //  A ceiling below the API's lowest rung must still try that rung, not give up.
        assertEquals(listOf(128), PyncmdPlaybackResolver.bitrateLadder(64))
        assertEquals(listOf(128), PyncmdPlaybackResolver.bitrateLadder(0))
        assertEquals(listOf(128), PyncmdPlaybackResolver.bitrateLadder(-1))
    }

    @Test
    fun primaryArtistSplitsOnSeparators() {
        assertEquals("周杰伦", PyncmdPlaybackResolver.primaryArtist("周杰伦/费玉清"))
        assertEquals("周杰伦", PyncmdPlaybackResolver.primaryArtist("周杰伦、费玉清"))
        assertEquals("A", PyncmdPlaybackResolver.primaryArtist("A, B"))
        assertEquals("A", PyncmdPlaybackResolver.primaryArtist("A & B"))
        assertEquals("", PyncmdPlaybackResolver.primaryArtist("   "))
    }

    @Test
    fun variantLabelsAreRejected() {
        assertTrue(PyncmdPlaybackResolver.isVariantLabel("晴天(深情版)"))
        assertTrue(PyncmdPlaybackResolver.isVariantLabel("晴天 Live"))
        assertTrue(PyncmdPlaybackResolver.isVariantLabel("晴天 (Cover: Someone)"))
        assertTrue(PyncmdPlaybackResolver.isVariantLabel("晴天 伴奏"))
        assertTrue(PyncmdPlaybackResolver.isVariantLabel("稻香(治愈版)"))
        assertTrue(PyncmdPlaybackResolver.isVariantLabel("红尘客栈·特别版(红尘客栈风似刀骤雨落宿命敲)"))
        assertTrue(PyncmdPlaybackResolver.isVariantLabel("红尘客栈(40秒)"))
        assertFalse(PyncmdPlaybackResolver.isVariantLabel("晴天"))
        assertFalse(PyncmdPlaybackResolver.isVariantLabel("稻香"))
        assertFalse(PyncmdPlaybackResolver.isVariantLabel("兰亭序"))
    }

    @Test
    fun normalizeStripsPunctuationAndSpacing() {
        assertEquals("晴天", PyncmdPlaybackResolver.normalize("晴天 "))
        assertEquals("晴天live", PyncmdPlaybackResolver.normalize("晴天 (Live)"))
        assertEquals("hyrule", PyncmdPlaybackResolver.normalize("HYRULE"))
        assertEquals("asilikeit", PyncmdPlaybackResolver.normalize("a si  like it"))
        assertEquals("", PyncmdPlaybackResolver.normalize("·•，。！？"))
    }

    @Test
    fun acceptsExactTitleAndArtist() {
        assertTrue(
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "晴天",
                candidateArtists = listOf("周杰伦"),
                wantedTitle = PyncmdPlaybackResolver.normalize("晴天"),
                primaryArtist = PyncmdPlaybackResolver.normalize("周杰伦"),
            ),
        )
    }

    /**
     * 2026-10-23 真机实测：请求这三首时接口只返回「XX版」，早先的 `startsWith` 前缀匹配把它们
     * 全放过去了 ⇒ 用户听到另一版录音、UI 却显示原曲名。改成全等后必须一律拒绝。
     * 数据来源：`music-api.gdstudio.xyz/api.php?types=search&source=netease`
     */
    @Test
    fun rejectsRealWorldVariantOnlyMatches() {
        val qingheng = PyncmdPlaybackResolver.normalize("红尘客栈")
        val jay = PyncmdPlaybackResolver.normalize("周杰伦")
        assertFalse(
            "红尘客栈·特别版 曾被误接受（id=2734402261）",
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "红尘客栈·特别版(红尘客栈风似刀骤雨落宿命敲)",
                candidateArtists = listOf("周杰伦./沈幼楚"),
                wantedTitle = qingheng,
                primaryArtist = jay,
            ),
        )
        assertFalse(
            "稻香(治愈版) 曾被误接受（id=3381542797）",
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "稻香(治愈版)",
                candidateArtists = listOf("周杰伦./街道办GDC/欧阳耀莹."),
                wantedTitle = PyncmdPlaybackResolver.normalize("稻香"),
                primaryArtist = jay,
            ),
        )
        // 同一批候选里唯一的正确项必须仍然通过
        assertTrue(
            "兰亭序 是唯一正确匹配（id=3359847162），不能被一起误杀",
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "兰亭序",
                candidateArtists = listOf("周杰伦./阿图表妹"),
                wantedTitle = PyncmdPlaybackResolver.normalize("兰亭序"),
                primaryArtist = jay,
            ),
        )
    }

    @Test
    fun rejectsCoverByDifferentArtist() {
        //  2026-10-23 实测：netease 源搜「晴天 周杰伦」，前十条全是翻唱/深情版。
        assertFalse(
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "晴天(深情版)",
                candidateArtists = listOf("Lucky小爱"),
                wantedTitle = PyncmdPlaybackResolver.normalize("晴天"),
                primaryArtist = PyncmdPlaybackResolver.normalize("周杰伦"),
            ),
        )
        assertFalse(
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "晴天",
                candidateArtists = listOf("Jay"),
                wantedTitle = PyncmdPlaybackResolver.normalize("晴天"),
                primaryArtist = PyncmdPlaybackResolver.normalize("周杰伦"),
            ),
        )
        // 歌名全等但歌手不符的也要拒绝（原版不在源里，剩下的全是翻唱）
        assertFalse(
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "晴天",
                candidateArtists = listOf("梦里啥都有"),
                wantedTitle = PyncmdPlaybackResolver.normalize("晴天"),
                primaryArtist = PyncmdPlaybackResolver.normalize("周杰伦"),
            ),
        )
    }

    @Test
    fun acceptsDuetWhenPrimaryArtistIsCredited() {
        //  对唱/合唱里主歌手只是署名之一，靠 contains 命中
        assertTrue(
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "千里之外",
                candidateArtists = listOf("周杰伦", "费玉清"),
                wantedTitle = PyncmdPlaybackResolver.normalize("千里之外"),
                primaryArtist = PyncmdPlaybackResolver.normalize("周杰伦"),
            ),
        )
    }

    @Test
    fun rejectsDifferentSongAndMissingArtist() {
        assertFalse(
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "稻香",
                candidateArtists = listOf("周杰伦"),
                wantedTitle = PyncmdPlaybackResolver.normalize("晴天"),
                primaryArtist = PyncmdPlaybackResolver.normalize("周杰伦"),
            ),
        )
        assertFalse(
            PyncmdPlaybackResolver.isAcceptableMatch(
                candidateName = "晴天",
                candidateArtists = listOf("周杰伦"),
                wantedTitle = PyncmdPlaybackResolver.normalize("晴天"),
                primaryArtist = "",
            ),
        )
    }

    @Test
    fun storeDefaultsAndClamps() {
        //  PyncmdApiStore 的可用集合必须与解析端点的文档一致。
        assertTrue(PyncmdApiStore.AvailableSources.contains("migu"))
        assertTrue(PyncmdApiStore.AvailableSources.contains("netease"))
        assertTrue(PyncmdApiStore.AvailableBitrates.contains(999))
        assertEquals(PyncmdApiStore.DefaultBaseUrl, "https://music-api.gdstudio.xyz/api.php")
    }

    // ── 多源顺序回退（2026-10-24 用户反馈「怎么一直找不到歌替换」）────────────
    // 之前只查设置里那一个源，而用户选的源往往整源没有目标曲库。

    @Test
    fun sourceOrderStartsWithTheConfiguredSource() {
        assertEquals("netease", PyncmdPlaybackResolver.sourceOrder("netease").first())
        assertEquals("migu", PyncmdPlaybackResolver.sourceOrder("migu").first())
        assertEquals(PyncmdApiStore.DefaultSource, PyncmdPlaybackResolver.sourceOrder("").first())
    }

    @Test
    fun sourceOrderCoversEveryAvailableSourceWithoutDuplicates() {
        val order = PyncmdPlaybackResolver.sourceOrder("netease")
        assertEquals("不能有重复源", order.size, order.distinct().size)
        PyncmdApiStore.AvailableSources.forEach { source ->
            assertTrue("$source 必须出现在回退序列里", source in order)
        }
    }

    @Test
    fun fallsThroughToAnotherSourceWhenTheConfiguredOneHasNoResult() {
        val client = multiSourceClient(results = mapOf("migu" to listOf("yes")))
        val resolver = PyncmdPlaybackResolver(Application(), client)
        val result = resolver.resolveUncached(
            base = "https://api.test/api.php",
            source = "migu",
            ceiling = 128,
            title = "说好的幸福呢",
            artist = "周杰伦",
            songId = 7L,
            expectedDurationMs = null,
        )
        assertNotNull("咪咕源有结果就必须命中", result)
        assertEquals("migu", result?.source)
    }

    /**
     * `results` 里没列到的源返回空数组（= 源是通的、只是没有这首歌），
     * 所以这条用例验证的是「换源」而不是「封源」。
     */
    private fun multiSourceClient(results: Map<String, List<String>>): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                val response = if (url.host == "api.test") {
                    val source = url.queryParameter("source").orEmpty()
                    val ids = results[source].orEmpty()
                    val json = if (url.queryParameter("types") == "search") {
                        ids.joinToString(prefix = "[", postfix = "]") { id ->
                            """{"id":"$id","name":"说好的幸福呢","artist":["周杰伦"]}"""
                        }
                    } else {
                        val id = url.queryParameter("id").orEmpty()
                        """{"url":"https://cdn.test/$id.mp3"}"""
                    }
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(json.toResponseBody())
                        .build()
                } else {
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Length", "1000")
                        .body(ByteArray(0).toResponseBody())
                        .build()
                }
                response
            }
            .build()

    // ── 时长闸（2026-10-24 用户反馈「识别不准、时长都不对」）──────────────────
    // 接口搜索结果里没有任何时长字段，只有拿到直链后用 Content-Length 反算才能二次校验。

    @Test
    fun mediaDurationUsesByteCountAndBitrate() {
        //  320kbps × 4:00 = 9,600,000 字节
        assertEquals(240_000L, PyncmdPlaybackResolver.mediaDurationMs(9_600_000L, 320))
        // 往返一致：同一组参数按字节数公式反推，应回到原始时长
        assertEquals(240_000L, PyncmdPlaybackResolver.mediaDurationMs(240_000L * 320L / 8L, 320))
        assertEquals(0L, PyncmdPlaybackResolver.mediaDurationMs(1_000L, 0))
    }

    @Test
    fun durationGateAcceptsDriftButRejectsAnotherRecording() {
        assertTrue("重编码差几百毫秒不该被打掉", PyncmdPlaybackResolver.isDurationPlausible(241_000L, 240_000L, 320))
        assertTrue("不同平台母带差 7% 仍在容差内", PyncmdPlaybackResolver.isDurationPlausible(258_000L, 240_000L, 320))
        assertFalse("40 秒试听片段必须拒绝", PyncmdPlaybackResolver.isDurationPlausible(40_000L, 240_000L, 320))
        assertFalse("现场版长一两分钟必须拒绝", PyncmdPlaybackResolver.isDurationPlausible(330_000L, 240_000L, 320))
        assertTrue("短歌别被按比例压到极小的容差里", PyncmdPlaybackResolver.isDurationPlausible(62_000L, 60_000L, 320))
    }

    @Test
    fun durationGateAcceptsTheRightRecording() {
        val result = resolveAgainstFakeApi(durations = mapOf("ok" to 240_000L), expectedDurationMs = 240_000L)
        assertNotNull("4:00 对 4:00 必须放行", result)
        assertEquals("https://cdn.test/ok.320.mp3", result?.url)
    }

    @Test
    fun durationGateSkipsPreviewAndFallsThrough() {
        val result = resolveAgainstFakeApi(
            durations = mapOf("preview" to 40_000L, "ok" to 241_000L),
            expectedDurationMs = 240_000L,
        )
        assertNotNull("应跳过 40 秒版本、落到下一个候选", result)
        assertEquals("https://cdn.test/ok.320.mp3", result?.url)
    }

    @Test
    fun durationGateRejectsWhenEveryCandidateIsAnotherRecording() {
        val result = resolveAgainstFakeApi(
            durations = mapOf("preview" to 40_000L, "live" to 330_000L),
            expectedDurationMs = 240_000L,
        )
        assertNull(result)
    }

    @Test
    fun durationGatePassesWhenLengthIsHidden() {
        val result = resolveAgainstFakeApi(
            durations = mapOf("ok" to 240_000L),
            expectedDurationMs = 240_000L,
            exposesContentLength = false,
        )
        assertNotNull("拿不到长度时保持旧行为，不能反而把能播的歌拒了", result)
    }

    @Test
    fun probeIsSkippedWithoutAnExpectedDuration() {
        val result = resolveAgainstFakeApi(durations = mapOf("preview" to 40_000L), expectedDurationMs = null)
        assertNotNull("官方没给时长就不做时长校验", result)
    }

    /**
     * 用注入的 OkHttp 拦截器假装一整套 pyncmd：`api.test` 出搜索/取链，
     * `cdn.test` 出音频并按 [durations] 反算 Content-Length。
     */
    private fun resolveAgainstFakeApi(
        durations: Map<String, Long>,
        expectedDurationMs: Long?,
        exposesContentLength: Boolean = true,
    ): PyncmdPlaybackResult? {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                val response = if (url.host == "api.test") {
                    val json = if (url.queryParameter("types") == "search") {
                        durations.keys.joinToString(prefix = "[", postfix = "]") { id ->
                            """{"id":"$id","name":"晴天","artist":["周杰伦"]}"""
                        }
                    } else {
                        val id = url.queryParameter("id").orEmpty()
                        val br = url.queryParameter("br").orEmpty()
                        """{"url":"https://cdn.test/$id.$br.mp3"}"""
                    }
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(json.toResponseBody())
                        .build()
                } else {
                    val parts = url.pathSegments.firstOrNull().orEmpty().split('.')
                    val id = parts.getOrNull(0).orEmpty()
                    val br = parts.getOrNull(1)?.toIntOrNull() ?: 320
                    val bytes = (durations[id] ?: 0L) * br / 8L
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .apply { if (exposesContentLength) header("Content-Length", bytes.toString()) }
                        .body(ByteArray(0).toResponseBody(null))
                        .build()
                }
                response
            }
            .build()
        val resolver = PyncmdPlaybackResolver(Application(), client)
        return resolver.resolveUncached(
            base = "https://api.test/api.php",
            source = "netease",
            ceiling = 320,
            title = "晴天",
            artist = "周杰伦",
            songId = 1L,
            expectedDurationMs = expectedDurationMs,
        )
    }
}
