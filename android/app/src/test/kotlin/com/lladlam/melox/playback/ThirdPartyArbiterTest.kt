package com.lladlam.melox.playback

import com.lladlam.melox.core.music.model.AudioQualityTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自动选源算法的行为契约（2026-10-24）。
 *
 * 用户不再手工挑音源之后，替换出来的歌准不准全看这里，所以每一条拒绝规则都必须有对应的
 * 用例：第三方站点上「歌名歌手一字不差但不是那首歌」的结果远比真正的原版多。
 */
class ThirdPartyArbiterTest {
    private fun request(
        title: String = "说好的幸福呢",
        artist: String = "周杰伦",
        durationMs: Long? = 257_000L,
    ) = CrossProviderFallbackRequest(
        songId = 1L,
        title = title,
        artist = artist,
        durationMs = durationMs,
        quality = AudioQualityTier.High,
    )

    private fun candidate(
        title: String = "【Hi-Res·无损音质】《说好的幸福呢》-周杰伦",
        artist: String = "维登音乐",
        bitrateKbps: Int = 320,
        durationSec: Int? = 257,
        isLossless: Boolean = false,
        sourceId: String = "bilibili",
        metadataVerified: Boolean = true,
        context: String = "",
    ) = ThirdPartyCandidate(
        sourceId = sourceId,
        sourceLabel = sourceId,
        url = "https://example.invalid/stream",
        title = title,
        artist = artist,
        bitrateKbps = bitrateKbps,
        durationSec = durationSec,
        isLossless = isLossless,
        metadataVerified = metadataVerified,
        context = context,
    )

    // ── WBI 签名（B 站现在必须有签名才给数据）──────────────────────────────
    @Test
    fun mixinKeyMatchesBilibiliReference() {
        assertEquals(
            "ea1db124af3c7062474693fa704f4ff8",
            BilibiliPlaybackResolver.mixinKey(
                "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
                "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png",
            ),
        )
    }

    @Test
    fun mixinKeyRejectsMalformedUrls() {
        assertNull(BilibiliPlaybackResolver.mixinKey("short", "x"))
    }

    @Test
    fun wbiSignAppendsSortedSignature() {
        val signed = BilibiliPlaybackResolver.wbiSign(
            mapOf("search_type" to "video", "keyword" to "红尘客栈", "page" to "1"),
            "ea1db124af3c7062474693fa704f4ff8",
            1_700_000_000L,
        )
        assertEquals(
            "keyword=%E7%BA%A2%E5%B0%98%E5%AE%A2%E6%A0%88&page=1&search_type=video" +
                "&wts=1700000000&w_rid=28208d9599b6a59f0056f3435ed5de9c",
            signed,
        )
    }

    /** `!'()*` 必须被剔除，空格必须是 `%20` 而不是 `+`，否则 B 站判签名无效。 */
    @Test
    fun wbiSignStripsIllegalCharactersAndUsesPercent20() {
        val signed = BilibiliPlaybackResolver.wbiSign(
            mapOf("bvid" to "BV1zLKE6iE6y", "a" to " x!y'"),
            "ea1db124af3c7062474693fa704f4ff8",
            1_700_000_000L,
        )
        assertEquals(
            "a=%20xy&bvid=BV1zLKE6iE6y&wts=1700000000&w_rid=c35ad5faec38db099bbf7c48b913bdc1",
            signed,
        )
    }

    @Test
    fun clockDurationParses() {
        assertEquals(257, BilibiliPlaybackResolver.parseClockDuration("4:17"))
        assertEquals(58, BilibiliPlaybackResolver.parseClockDuration("0:58"))
        assertNull(BilibiliPlaybackResolver.parseClockDuration(""))
        assertNull(BilibiliPlaybackResolver.parseClockDuration("abc:def"))
    }

    // ── 准确性：宁可不播，也不能播错 ────────────────────────────────────────
    @Test
    fun accurateOfficialUploadScoresHigh() {
        val accuracy = ThirdPartyArbiter.accuracy(candidate(), request())
        assertTrue("expected a usable accuracy, got $accuracy", accuracy >= ThirdPartyArbiter.MIN_ACCURACY)
    }

    @Test
    fun instrumentalVersionsAreRejected() {
        assertEquals(
            0,
            ThirdPartyArbiter.accuracy(
                candidate(title = "【周杰伦】说好的幸福呢_纯伴奏", artist = "Lagom-D"),
                request(),
            ),
        )
    }

    @Test
    fun coversAreRejected() {
        assertEquals(
            0,
            ThirdPartyArbiter.accuracy(
                candidate(title = "说好的幸福呢 cover", artist = "某不知名歌手"),
                request(),
            ),
        )
    }

    @Test
    fun livePerformancesAreRejected() {
        assertEquals(
            0,
            ThirdPartyArbiter.accuracy(
                candidate(title = "周杰伦2015跨年《说好的幸福呢》现场版", artist = "welater"),
                request(),
            ),
        )
    }

    /**
     * 「40 秒片段」是用户反馈过的最典型翻车：标题一字不差，只有时长对不上。
     * 这条规则是整个时长闸存在的理由，删掉就会退回之前的问题。
     */
    @Test
    fun shortClipsFailDurationGate() {
        assertEquals(
            0,
            ThirdPartyArbiter.accuracy(
                candidate(title = "说好的幸福呢-周杰伦", durationSec = 40),
                request(durationMs = 257_000L),
            ),
        )
    }

    @Test
    fun durationWithinToleranceStillAccepted() {
        val accuracy = ThirdPartyArbiter.accuracy(
            candidate(title = "说好的幸福呢-周杰伦", durationSec = 260),
            request(durationMs = 257_000L),
        )
        assertTrue(accuracy >= ThirdPartyArbiter.MIN_ACCURACY)
    }

    /**
     * 《红尘客栈》回归（2026-10-24 实测）：App 曾选中 BV1HG4y1d7FL（MV，275.9s
     * = 专辑母带 + 1.9s 片头数字静音垫）而不是 BV1kr421F7uo（Hi-Res，274.1s，与专辑
     * 时间轴零偏移），只因为 MV 码率更高、且旧时长加分被取整抹平 ⇒ 每句歌词都比实际
     * 演唱早约 1.9s。现在时长零偏差的上传必须赢，哪怕对手码率更高、标题带 MV。
     */
    @Test
    fun durationExactUploadBeatsPaddedEdit() {
        val request = request(title = "红尘客栈", artist = "周杰伦", durationMs = 274_000L)
        val paddedMv = candidate(
            title = "【4K60帧】周杰伦 红尘客栈 MV",
            artist = "港台流行音乐",
            bitrateKbps = 321,
            durationSec = 276,
            sourceId = "mv",
        )
        val hires = candidate(
            title = "【Hi-Res】周杰伦 红尘客栈",
            artist = "港台流行音乐",
            bitrateKbps = 196,
            durationSec = 274,
            sourceId = "hires",
        )
        assertEquals("hires", ThirdPartyArbiter.rank(listOf(paddedMv, hires), request)?.sourceId)
    }

    @Test
    fun missingArtistIsRejected() {
        assertEquals(
            0,
            ThirdPartyArbiter.accuracy(candidate(title = "说好的幸福呢（架子鼓动态鼓谱）"), request()),
        )
    }

    // ── 音质：准确之后才是「自动提高音质」在第一现场 ─────────────────────────
    @Test
    fun higherBitrateWinsAmongEquallyAccurateOffers() {
        val lowRecommended = candidate(bitrateKbps = 128, sourceId = "a")
        val highRecommended = candidate(bitrateKbps = 320, sourceId = "b")
        assertEquals(
            "b",
            ThirdPartyArbiter.rank(listOf(lowRecommended, highRecommended), request())?.sourceId,
        )
    }

    @Test
    fun losslessBeatsHighestBitrate() {
        val lossy = candidate(bitrateKbps = 320, isLossless = false, sourceId = "a")
        val lossless = candidate(bitrateKbps = 320, isLossless = true, sourceId = "b")
        assertEquals("b", ThirdPartyArbiter.rank(listOf(lossy, lossless), request())?.sourceId)
    }

    @Test
    fun accuracyOutweighsQuality() {
        // quality 90 但漏wanting artist ⇒ 必须输给准确度稍低但正确的候选。
        val wrong = candidate(title = "说好的幸福呢 cover", bitrateKbps = 320, sourceId = "a")
        val right = candidate(bitrateKbps = 128, sourceId = "b")
        assertEquals(
            "b",
            ThirdPartyArbiter.rank(listOf(wrong, right), request())?.sourceId,
        )
    }

    @Test
    fun nothingSurvivesWithNoAcceptableOffer() {
        assertNull(
            ThirdPartyArbiter.rank(
                listOf(
                    candidate(title = "说好的幸福呢_纯伴奏"),
                    candidate(title = "说好的幸福呢 Live", durationSec = 300),
                ),
                request(),
            ),
        )
    }

    @Test
    fun qualityTiersAreOrdered() {
        assertTrue(ThirdPartyArbiter.qualityScore(candidate(bitrateKbps = 320)) >
            ThirdPartyArbiter.qualityScore(candidate(bitrateKbps = 192)))
        assertTrue(ThirdPartyArbiter.qualityScore(candidate(isLossless = true)) >=
            ThirdPartyArbiter.qualityScore(candidate(bitrateKbps = 320)))
        // 未知码率不能因为未知就被当成最优。
        assertTrue(ThirdPartyArbiter.qualityScore(candidate(bitrateKbps = -1)) <
            ThirdPartyArbiter.qualityScore(candidate(bitrateKbps = 256)))
    }

    // ── 通道健康度：用户不再手选之后替 MenloX 排序的依据 ─────────────────────
    @Test
    fun healthierSourceRanksFirst() {
        val tracker = SourceHealthTracker()
        repeat(5) { tracker.recordFailure("pyncmd") }
        repeat(5) { tracker.recordSuccess("bilibili", 320) }
        assertEquals(listOf("bilibili", "pyncmd"), tracker.rank(listOf("pyncmd", "bilibili")))
    }

    @Test
    fun unknownSourcesStartNeutral() {
        val tracker = SourceHealthTracker()
        assertEquals(50, tracker.trustScore("brand-new"))
        assertEquals(-1, tracker.meanBitrate("brand-new"))
    }

    @Test
    fun repeatedSuccessRaisesTrust() {
        val tracker = SourceHealthTracker()
        repeat(10) { tracker.recordSuccess("bilibili", 320) }
        assertTrue(tracker.trustScore("bilibili") > 50)
        assertEquals(320, tracker.meanBitrate("bilibili"))
    }

    @Test
    fun htmlMarkupInSearchResultIsIgnored() {
        // B 站的搜索结果会用 <em class="keyword"> 包住命中的关键词。
        val accuracy = ThirdPartyArbiter.accuracy(
            candidate(title = "<em class=\"keyword\">说好的幸福呢</em>-<em class=\"keyword\">周杰伦</em>"),
            request(),
        )
        assertTrue(accuracy >= ThirdPartyArbiter.MIN_ACCURACY)
    }

    @Test
    fun missingExpectedDurationDoesNotBlockMatch() {
        val accuracy = ThirdPartyArbiter.accuracy(candidate(durationSec = 257), request(durationMs = null))
        assertTrue(accuracy >= ThirdPartyArbiter.MIN_ACCURACY)
    }

    @Test
    fun emptyMetadataIsNeverMatched() {
        assertEquals(0, ThirdPartyArbiter.accuracy(candidate(), request(title = " ", artist = " ")))
        assertNotNull(ThirdPartyArbiter.rank(emptyList(), request()) == null)
    }

    @Test
    fun scoreIsDeterministic() {
        val offer = candidate()
        val first = ThirdPartyArbiter.score(offer, request(), 50)
        val second = ThirdPartyArbiter.score(offer, request(), 50)
        assertEquals(first, second)
        assertFalse(first == 0)
    }

    // ── 2026-10-24 真机反馈「匹配错误 / 无法播放」后的加固 ────────────────────

    /**
     * LX 脚本只回 URL、不回报匹配到了什么，早先我们把 request 的歌名歌手填进去 ⇒
     * 「自己跟自己比」恒得高分，于是永远抢赢 B 站，用户听到别的歌。现在必须封顶。
     */
    @Test
    fun unverifiedChannelsAreCappedAndAlwaysLoseToVerified() {
        val unverified = candidate(sourceId = "lx:user_api", metadataVerified = false, bitrateKbps = 999)
        val verified = candidate(sourceId = "bilibili", metadataVerified = true, bitrateKbps = 320)
        assertEquals(
            65,
            ThirdPartyArbiter.accuracy(unverified, request()),
        )
        assertEquals(
            "bilibili",
            ThirdPartyArbiter.rank(listOf(unverified, verified), request())?.sourceId,
        )
    }

    /** 没有原曲时长时，合集/歌单这类「装饰很长」的标题必须被拒，不能只靠包含关系。 */
    @Test
    fun collectionsAreRejectedWhenDurationIsUnknown() {
        val accuracy = ThirdPartyArbiter.accuracy(
            candidate(title = "【周杰伦】全部歌曲无损合集 100首 連続再生", durationSec = null),
            request(durationMs = null),
        )
        assertEquals(0, accuracy)
    }

    @Test
    fun loopPlaylistsAreRejectedByMarkers() {
        assertEquals(
            0,
            ThirdPartyArbiter.accuracy(
                candidate(title = "【循环歌单】周杰伦 说好的幸福呢 一小时无损", durationSec = 3600),
                request(),
            ),
        )
    }

    /** 正常 B 站标题的装饰很短，没有时长参照时仍应接受。 */
    @Test
    fun normalDecorationSurvivesWithoutDuration() {
        val accuracy = ThirdPartyArbiter.accuracy(
            candidate(title = "【4K Hi-Res】说好的幸福呢-周杰伦", durationSec = null),
            request(durationMs = null),
        )
        assertTrue("expected >=60 but was $accuracy", accuracy >= ThirdPartyArbiter.MIN_ACCURACY)
    }

    /**
     * 单字歌名（「枫」）在 `contains` 下极易误中（「枫叶情歌」「红枫」都算包含「枫」）。
     * 没有时长参照时不硬拒整类（那会把周杰伦大量 2 字歌永久挡在门外），但要求歌名
     * **独立成词**：剥掉歌手名后，歌名前后不能再挨着汉字。
     */
    @Test
    fun singleCharacterTitlesMustBeWordDelimitedWithoutDuration() {
        val noDuration = request(title = "枫", artist = "周杰伦", durationMs = null)
        // 「枫叶情歌」：歌名后面紧跟汉字 ⇒ 是更长的词，不是《枫》。
        assertEquals(
            0,
            ThirdPartyArbiter.accuracy(candidate(title = "周杰伦 枫叶情歌", durationSec = null), noDuration),
        )
        // 「红枫」：前面紧跟汉字，同理。
        assertEquals(
            0,
            ThirdPartyArbiter.accuracy(candidate(title = "红枫", artist = "周杰伦", durationSec = null), noDuration),
        )
        // 干净的搬运标题（歌名独立成词）没有时长参照也放行。
        assertTrue(
            ThirdPartyArbiter.accuracy(candidate(title = "周杰伦《枫》", durationSec = null), noDuration) >=
                ThirdPartyArbiter.MIN_ACCURACY,
        )
        assertTrue(
            ThirdPartyArbiter.accuracy(candidate(title = "【4K Hi-Res】枫-周杰伦", durationSec = null), noDuration) >=
                ThirdPartyArbiter.MIN_ACCURACY,
        )
        // 有时长参照时由时长闸把关，不再重复收紧。
        val withDuration = request(title = "枫", artist = "周杰伦", durationMs = 277_000L)
        assertTrue(
            ThirdPartyArbiter.accuracy(candidate(title = "周杰伦《枫》", durationSec = 277), withDuration) >=
                ThirdPartyArbiter.MIN_ACCURACY,
        )
    }

    // ── 2026-10-27《チョコレイト・ディスコ》现场版事故 ───────────────────────

    private fun chocoRequest(durationMs: Long? = 226_213L) =
        request(title = "チョコレイト・ディスコ", artist = "Perfume", durationMs = durationMs)

    /**
     * 真机事故现场：用户点了录音室原曲，听到的是 2008 年武道馆演唱会录音。
     *
     * 选中项 BV1WD6DBQEoJ 的**标题干净得看不出任何异常**（`Perfume -チョコレイト・ディスコ`），
     * 时长 239s 与母带 226.2s 只差 5.7%（在 ±8% 容差内），于是旧算法给它 75 分，
     * 反而压过了真正的官方 MV（60 分）。唯一说了实话的是平台 tag。
     */
    @Test
    fun liveTakeHiddenInTagsIsRejected() {
        val liveTake = candidate(
            title = "Perfume -チョコレイト・ディスコ",
            artist = "放荡的洋羔",
            bitrateKbps = 320,
            durationSec = 239,
            context = "音乐分享官,音乐现场,LIVE,日语现场,Perfume,チョコレイト・ディスコ",
        )
        assertEquals(0, ThirdPartyArbiter.accuracy(liveTake, chocoRequest()))
    }

    /** 同一现场版的另一种挂法（`现场,LIVE,日语现场`，Second Tour 2009，234s）也必须被拒。 */
    @Test
    fun secondLiveUploadWithJapaneseTagsIsRejected() {
        val liveTake = candidate(
            title = "Perfume –チョコレイト・ディスコ",
            artist = "放荡的洋羔",
            durationSec = 234,
            context = "现场,LIVE,日语现场,Perfume,チョコレイト・ディスコ",
        )
        assertEquals(0, ThirdPartyArbiter.accuracy(liveTake, chocoRequest()))
    }

    /**
     * 修复的**正向**一侧：tag 干净的录音室搬运必须留下来，否则等于用「宁可没声音」换准确率。
     * `环球音乐中国` 上传的 BV19A411E7Jx（232s，`Perfume,MV,日本音乐,...`）是正确版本。
     */
    @Test
    fun studioUploadWithCleanTagsStillWins() {
        val studio = candidate(
            title = "チョコレイト・ディスコ - Perfume",
            artist = "环球音乐中国",
            bitrateKbps = 192,
            durationSec = 232,
            context = "Perfume,MV,日本音乐,チョコレイト・ディスコ,电子音乐",
        )
        val accuracy = ThirdPartyArbiter.accuracy(studio, chocoRequest())
        assertTrue("studio upload must survive, was $accuracy", accuracy >= ThirdPartyArbiter.MIN_ACCURACY)
    }

    /** 端到端：现场版与录音室版同场竞争时，录音室版必须赢（即便现场版码率更高）。 */
    @Test
    fun studioUploadBeatsLiveTakeWithHigherBitrate() {
        val liveTake = candidate(
            title = "Perfume -チョコレイト・ディスコ",
            artist = "放荡的洋羔",
            bitrateKbps = 320,
            durationSec = 239,
            sourceId = "live",
            context = "音乐分享官,音乐现场,LIVE,日语现场,Perfume,チョコレイト・ディスコ",
        )
        val studio = candidate(
            title = "チョコレイト・ディスコ - Perfume",
            artist = "环球音乐中国",
            bitrateKbps = 192,
            durationSec = 232,
            sourceId = "studio",
            context = "Perfume,MV,日本音乐,チョコレイト・ディスコ,电子音乐",
        )
        assertEquals("studio", ThirdPartyArbiter.rank(listOf(liveTake, studio), chocoRequest())?.sourceId)
    }

    /**
     * `Live2D` 是 Vocaloid / 虚拟歌手 MV 的常见 tag，含 `live` 但不是现场版。
     * 裸 `contains("live")` 会把这类正常搬运整类判死，所以拉丁标记必须独立成词。
     */
    @Test
    fun live2dTagIsNotTreatedAsLivePerformance() {
        val accuracy = ThirdPartyArbiter.accuracy(
            candidate(
                title = "说好的幸福呢-周杰伦",
                context = "Live2D,Vocaloid,周杰伦,说好的幸福呢",
            ),
            request(),
        )
        assertTrue("Live2D must not be read as a live take, was $accuracy", accuracy >= ThirdPartyArbiter.MIN_ACCURACY)
    }

    /**
     * 简介里提到「演唱会」不算证据。
     *
     * 实测《红尘客栈》正规 4K 修复 MV 的简介写着「2007年那场演唱会里…」，把简介并入判据会
     * 直接误杀合法搬运。所以现场判据只吃 [ThirdPartyCandidate.context]（B 站 `tag`）。
     */
    @Test
    fun concertMentionInDescriptionIsNotLiveEvidence() {
        val accuracy = ThirdPartyArbiter.accuracy(
            candidate(
                title = "【4K/HDR/BD】周杰伦 红尘客栈 MV 2160P 修复版",
                artist = "周杰伦",
                durationSec = 277,
                // 简介不进 context —— 这里用干净的 tag 模拟「简介有演唱会、tag 没有」。
                context = "华语MV,4K修复,修复版,高音质,周杰伦,修复,MV,4K,红尘客栈",
            ),
            request(title = "红尘客栈", artist = "周杰伦", durationMs = 274_000L),
        )
        assertTrue("clean tags must survive, was $accuracy", accuracy >= ThirdPartyArbiter.MIN_ACCURACY)
    }

    /**
     * 日文中点写法不同不该影响得分。
     *
     * 实测同一份官方 MV：标题写 `チョコレイト·ディスコ`（U+00B7）得 60 分，
     * 写 `チョコレイト・ディスコ`（U+30FB）得 75 分。两者必须等价。
     */
    @Test
    fun japaneseMiddleDotVariantsScoreEqually() {
        val katakanaDot = candidate(title = "チョコレイト・ディスコ - Perfume", artist = "环球音乐中国", durationSec = 232)
        val latinDot = candidate(title = "チョコレイト·ディスコ - Perfume", artist = "环球音乐中国", durationSec = 232)
        val withoutDot = candidate(title = "チョコレイトディスコ - Perfume", artist = "环球音乐中国", durationSec = 232)
        val expected = ThirdPartyArbiter.accuracy(katakanaDot, chocoRequest())
        assertEquals(expected, ThirdPartyArbiter.accuracy(latinDot, chocoRequest()))
        assertEquals(expected, ThirdPartyArbiter.accuracy(withoutDot, chocoRequest()))
    }

    /** 长音符 `ー` 承载语义（`コーラ` ≠ `コラ`），折叠时不能被一起吃掉。 */
    @Test
    fun longVowelMarkIsNotFoldedAway() {
        assertEquals("チョコレイトディスコ", ThirdPartyArbiter.normalize("チョコレイト・ディスコ"))
        assertTrue(ThirdPartyArbiter.normalize("コーラ").contains('ー'))
        assertEquals(0, ThirdPartyArbiter.accuracy(candidate(title = "コラ - Perfume"), request(title = "コーラ", artist = "Perfume")))
    }

    /**
     * 反向回归：用户点的**本来就是现场版**时，tag 里的 `现场` 是吻合而不是缺陷。
     *
     * 不豁免的话，「播放演唱会专辑里的这首歌」会永远无源 —— 比听到别的版本更糟。
     */
    @Test
    fun liveRequestAcceptsLiveTaggedCandidate() {
        val liveRequest = request(title = "チョコレイト・ディスコ (Live)", artist = "Perfume", durationMs = 239_000L)
        val liveTake = candidate(
            title = "Perfume -チョコレイト・ディスコ",
            artist = "放荡的洋羔",
            durationSec = 239,
            context = "音乐分享官,音乐现场,LIVE,日语现场,Perfume,チョコレイト・ディスコ",
        )
        assertTrue(
            "a live request must still find a live source, was ${ThirdPartyArbiter.accuracy(liveTake, liveRequest)}",
            ThirdPartyArbiter.accuracy(liveTake, liveRequest) >= ThirdPartyArbiter.MIN_ACCURACY,
        )
    }

    /** 同一豁免也要覆盖中文歌名里的「现场版」。 */
    @Test
    fun chineseLiveRequestAcceptsLiveTaggedCandidate() {
        val liveRequest = request(title = "说好的幸福呢 现场版", artist = "周杰伦", durationMs = 300_000L)
        val liveTake = candidate(
            title = "说好的幸福呢-周杰伦",
            artist = "welater",
            durationSec = 300,
            context = "音乐现场,LIVE,周杰伦",
        )
        assertTrue(
            ThirdPartyArbiter.accuracy(liveTake, liveRequest) >= ThirdPartyArbiter.MIN_ACCURACY,
        )
    }
}
