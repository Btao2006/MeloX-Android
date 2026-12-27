package com.lladlam.melox.playback

import android.util.Log
import com.lladlam.melox.core.music.model.AudioQualityTier
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * One concrete replacement offer for an unplayable track.
 *
 * Every third-party layer (Bilibili, pyncmd-style parsing APIs, LX scripts, the cross-provider
 * official fallback) reduces to exactly this: a URL, how it must be requested, and a description
 * of what is behind it. Keeping one shared shape is what lets the [ThirdPartyArbiter] compare
 * offers coming from completely different services instead of shipping whatever answered first.
 */
internal data class ThirdPartyCandidate(
    /** Stable identity for a channel, e.g. `bilibili`, `pyncmd:netease`, `lx:<scriptId>`. */
    val sourceId: String,
    val sourceLabel: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val title: String,
    val artist: String,
    /** `-1` when the channel does not report a bitrate. */
    val bitrateKbps: Int = -1,
    val durationSec: Int? = null,
    /** True for lossless/hi-res offers; worth more than raw bitrate comparisons. */
    val isLossless: Boolean = false,
    /**
     * Whether [title]/[artist] describe what the channel *actually matched*, as opposed to simply
     * echoing back the request.
     *
     * ⚠ 2026-10-24：LX 脚本和部分解析接口只回一个 URL，不回报它匹配到了什么。早先我们图省事把
     * `request.title` / `request.artist` 填进去，于是「自己跟自己比」恒得高分 —— **用户听到的就是
     * 别的歌**。这类候选现在必须标记为未验证，分数封顶且不参与提前收敛。
     */
    val metadataVerified: Boolean = true,
    /**
     * 是否要求候选的 [artist] 字面出现才能信。
     *
     * pyncmd / LX 默认 true：它们回报了精确匹配到的歌手，这个闸门有意义。
     * B 站必须为 false：它的搜索关键词本身就是「歌名 歌手」，结果已被 B 站按歌手约束过；
     * 而 B 站音乐视频的标题大多只写歌名（上传者≠歌手），字面歌手闸门会把每一条合法结果
     * 全判死。放宽后仍有「时长闸 + 衍生标记闸」挡住错录音，安全。
     */
    val artistRequired: Boolean = true,
    /**
     * 标题与上传者之外的**平台标注文本**：B 站传 `tag`（如 `音乐现场,LIVE,日语现场`）。
     *
     * ⚠ 2026-10-27《チョコレイト・ディスコ》真机事故：现场版被当成录音室原曲播放。
     * 那条视频（BV1WD6DBQEoJ，239s，`放荡的洋羔` 上传）标题只写「Perfume -チョコレイト・ディスコ」，
     * 时长与母带（226.2s）只差 5.7% 落在容差内，标题里一个「现场 / LIVE」都没有 ——
     * 唯一能看出来的地方就是它挂了 `音乐现场` / `LIVE` / `日语现场` 三个 tag。
     * 所以现场版判据必须能读到这一层，见 [LIVE_TAG_MARKERS]。
     *
     * ⚠ 只传 `tag`，**不要**传简介：实测《红尘客栈》正规 4K 修复 MV 的简介里顺带提到
     * 「2007年那场演唱会」，按简介判会误杀合法搬运。
     */
    val context: String = "",
)

/**
 * The ranking engine behind automatic source selection.
 *
 * Replaces the old hand-written, hard-coded "try source A, then B" ladder. Given every offer the
 * enabled layers produced, it answers two questions at once:
 *
 * 1. **Is it actually the same recording?** — title tokens, artist presence, duration agreement,
 *    and a blacklist of the derivatives third-party sites are full of (instrumentals, live takes,
 *    40-second clips). A candidate that fails here is dropped outright, never merely down-ranked.
 * 2. **How good is it?** — bitrate tier plus a lossless bonus, so when several sources really do
 *    hold the original track, the best-sounding one wins automatically.
 *
 * Accuracy deliberately outweighs quality (see [WEIGHT_ACCURACY] vs [WEIGHT_QUALITY]): the failure
 * mode users notice first is hearing the wrong song, not hearing 192k instead of 320k.
 *
 * Weights are plain integers rather than floats — candidates are ranked, never compared to an
 * absolute threshold, and integers keep the ranking stable across JVM runs for the unit tests.
 */
internal object ThirdPartyArbiter {
    private const val WEIGHT_ACCURACY = 3
    private const val WEIGHT_QUALITY = 2
    private const val WEIGHT_TRUST = 1

    /** Below this an offer is considered too different to substitute. */
    internal const val MIN_ACCURACY = 60

    /** Duration disagreement tolerated before the offer is rejected outright. */
    private const val DURATION_TOLERANCE_RATIO = 0.08
    private const val DURATION_TOLERANCE_FLOOR_SEC = 5.0

    /**
     * Caption fragments that mean "a derivative of the track you asked for".
     *
     * Neither the title nor the artist check can see these — a `_纯伴奏` upload still carries the
     * exact song name — so they have to be matched textually. Sourced from real reply payloads,
     * not guessed.
     */
    private val DERIVATIVE_MARKERS = arrayOf(
        "伴奏", "instrumental", "offvocal", "off vocal", "无人声", "无和声", "纯音乐", "bgm",
        "翻唱", "cover", "remix", "电音", "串烧", "mashup", "试唱", "弹唱", "清唱", "acapella",
        "reaction", "点评", "解析", "教学", "教程", "谱", "扒带", "midi", "吉他", "钢琴",
        "live", "现场", "演唱会", "巡演", "跨年", "饭拍", "直拍",
        "demo", "试听片段", "铃声", "铃声剪辑", "高潮版", "副歌版", "一分钟", "变速", "加速",
        "慢放", "鬼畜", "8d", "环绕", "歌词版", "动态歌词", "歌词字幕",
        // 合集类：这些标题同样「歌手+歌名都齐」，但里面根本不是那一首。
        // 2026-10-24 实测搜索「七里香」能搜到 1798s 循环歌单、10460s 全曲合集。
        "合集", "合辑", "歌单", "循环", "精选", "群星", "联唱", "medley", "playlist",
        "一小时", "小时版", "长时间", "全曲", "连播", "无损音乐合集",
        // 游戏内演奏 / 改编 / 演奏版：2026-10-24 实测「红尘客栈」候选里混进了
        // 「【sky光遇】…」「…DJ慢摇版」「…架子鼓歌曲集」，时长凑巧相近就会顶掉原曲。
        "光遇", "sky studio", "sky光遇", "dj", "慢摇", "舞曲", "蹦迪",
        "演奏", "器乐", "轻音乐", "放松", "助眠", "白噪音", "asmr",
        "翻弹", "指弹", "口琴", "尤克里里", "古筝", "二胡", "小提琴", "萨克斯", "笛子", "葫芦丝",
    )

    /**
     * 原曲搬运的常见标记（官方 / Hi-Res / 无损 / 录音棚）。
     *
     * 2026-10-24 实测：B站搜「青花瓷 周杰伦」时正确版本都带这些词，
     * 而「【日推歌曲】再听一遍青花瓷…」这类推荐号/翻唱标题**不带**。
     * 正向加分把它们顶到前面，比继续往黑名单里堆词更稳、更不容易误杀。
     *
     * ⚠ 2026-10-24 移出 "mv"：MV 是**视频剪辑**，其音频完全可以带片头垫层/剪掉尾奏，
     * 并不保证等于专辑母带。实测《红尘客栈》被选中 BV1HG4y1d7FL（MV，275.9s
     * = 专辑母带 + 1.9s 片头数字静音垫，互相关 +1.90s / 人声频带 +1.92s 双重证实），
     * 而 QQ 逐字歌词按专辑时间轴走 ⇒ 每句都比实际演唱早约 1.9s。同类 Hi-Res 上传
     * BV1kr421F7uo（274.1s）与专辑时间轴零偏移（包络扫描 best_offset = 0.00s，
     * 尖峰 0.198 vs 基线 0.052）。时长精度加分（见 [accuracy] 尾部）现在会优先选中它。
     */
    private val OFFICIAL_MARKERS = arrayOf(
        "官方", "hi-res", "hires", "hi res", "无损", "录音棚", "高音质", "原版",
    )

    /**
     * 只在**平台标注**（[ThirdPartyCandidate.context]，B 站即 `tag`）里算数的现场版标记。
     *
     * ⚠ 2026-10-27《チョコレイト・ディスコ》事故：现场版 BV1WD6DBQEoJ（239s）标题干净、
     * 时长只差 5.7%，被 [accuracy] 判 75 分并赢了真正的官方 MV（60 分）—— 用户听到的是
     * 演唱会录音。它的 `tag` 是 `音乐分享官,音乐现场,LIVE,日语现场,...`，而标题里什么都没有。
     * 同类还有 BV1Pii4BgEJs（234s，`现场,LIVE,日语现场`，Second Tour 2009）。
     *
     * 为什么单独一张表、而不是并进 [DERIVATIVE_MARKERS]：
     *  · 这些词在**标题**里出现时才是「这是现场版」的证据；放进 [DERIVATIVE_MARKERS] 会连
     *    简介一起扫，而简介里顺带提到「演唱会」的合法搬运很多（实测《红尘客栈》4K 修复 MV
     *    的简介就写了「2007年那场演唱会」）。所以只对 [ThirdPartyCandidate.context] 生效。
     *  · `tour` / `dome` 这类英文词在**上传者名**里也可能出现，同样不该误伤标题。
     *
     * ⚠ 刻意**不收** `跨年`：B 站把它当活动 tag 用（`跨年总动员`），实测会误杀《起风了》
     * 的收藏级原版（310s，与母带 325s 差 4.6%）。这条取舍与 [accuracy] 里「宁缺毋滥」
     * 的方向相反 —— 误杀=直接没声音，误放=听到别的版本，前者用户感知更糟，所以 tag
     * 判据只收**明确指向现场演出**的词（`紅白` / `紅白歌合戦` 这种确定是电视直播的除外）。
     */
    private val LIVE_TAG_MARKERS = arrayOf(
        "现场", "現場", "live", "ライブ", "ライヴ", "concert", "演唱会", "演唱會",
        "巡演", "ツアー", "tour", "ドーム", "dome", "武道館", "武道馆", "公演",
        "フェス", "festival", "紅白", "红白", "飯拍", "饭拍", "直拍", "音楽番組",
    )

    /**
     * 拉丁字母标记必须**独立成词**，不能裸 `contains`。
     *
     * ⚠ `Live2D`（Vocaloid / 虚拟歌手 MV 的常见 tag）里就含 `live`；裸 `contains` 会把
     * 这类正常搬运整类判死。`live2d` 在这里因为后面紧跟数字而不算命中，`live` / `perfume live`
     * 仍然命中。CJK / 假名标记不需要这层：它们本身是多字词，`日语现场` 里出现 `现场`
     * 就是想要的结果。
     */
    private val LIVE_TAG_WORD_MARKERS = LIVE_TAG_MARKERS.filter { m -> m.all { it in 'a'..'z' } }
    private val LIVE_TAG_SUBSTRING_MARKERS = LIVE_TAG_MARKERS.filterNot { m -> m.all { it in 'a'..'z' } }

    private val LIVE_TAG_ASCII_REGEX = Regex(
        "(?<![a-z0-9])(?:" + LIVE_TAG_WORD_MARKERS.joinToString("|") + ")(?![a-z0-9])",
    )

    /**
     * 请求的歌名本身就说明是现场版（「… Live」「… 现场版」「… Tour 2018」）。
     *
     * 这种情况下 tag 里的 `现场` / `LIVE` 不是缺陷，而是**吻合**。不豁免的话，用户从
     * 演唱会专辑里点一首歌会永远找不到源 —— 这是本次修复最容易引入的反向回归。
     * 判据只看请求标题：它来自平台元数据，比第三方站点标题可信。
     */
    private fun looksLikeLiveRequest(normalizedTitle: String): Boolean =
        LIVE_TAG_SUBSTRING_MARKERS.any { normalizedTitle.contains(it) } ||
            LIVE_TAG_ASCII_REGEX.containsMatchIn(normalizedTitle)

    /** 「现场版」剥掉标记词后残留的装饰字（`现场版` → `版`）。 */
    private val LIVE_SUFFIX_CHARS = charArrayOf('版', '的', '·', '-')

    /**
     * 去掉歌名里的现场版后缀，留下**可用来比对的核心歌名**。
     *
     * 现场版请求（「チョコレイト・ディスコ (Live)」）拿到的第三方候选标题一定只写核心歌名，
     * 直接拿整串去 `contains` 必然落空 ⇒ 豁免了 tag 闸门也照样匹配不上。所以比对前先剥掉
     * 标记词，再把残留的「版」这类后缀字剔掉。
     */
    private fun stripLiveMarkers(normalizedTitle: String): String {
        var core = normalizedTitle
        LIVE_TAG_SUBSTRING_MARKERS.forEach { core = core.replace(it, "") }
        core = LIVE_TAG_ASCII_REGEX.replace(core, "")
        return core.trim(*LIVE_SUFFIX_CHARS)
    }

    /**
     * 没有原曲时长时，标题里除「歌名+歌手」之外最多允许残留多少字符。
     *
     * B 站正常标题的装饰（`【4K Hi-Res】`、`-`、`丨`）大约残留 6~10 字符；
     * 而「周杰伦全部歌曲合集 100 首」这类会残留几十个字符 —— 用这个上限替代时长闸。
     */
    private const val NO_DURATION_MAX_DECORATION = 14

    /** 单/双字歌名在 `contains` 下极易误中（「枫」命中「枫叶」），没有时长参照时要求独立成词。 */
    private const val SHORT_TITLE_LENGTH = 2

    private val CJK_UNIFIED_IDEOGRAPHS = 0x4E00..0x9FFF
    private val CJK_EXTENSION_A = 0x3400..0x4DBF

    /** 未验证通道的分数上限：能单独出场（LX-only 用户仍可播），但永远赢不了已验证的同分候选。 */
    private const val UNVERIFIED_ACCURACY_CAP = 65

    fun rank(
        candidates: List<ThirdPartyCandidate>,
        request: CrossProviderFallbackRequest,
        trustScore: (String) -> Int = { 50 },
    ): ThirdPartyCandidate? = candidates
        .map { candidate -> candidate to score(candidate, request, trustScore(candidate.sourceId)) }
        .filter { (candidate, total) ->
            val accuracy = accuracy(candidate, request)
            total > 0 && accuracy >= MIN_ACCURACY
        }
        // 同分时**已验证**的一方优先：LX / 只回 URL 的解析接口不能凭「自己跟自己比」的分数
        // 压过真正报出匹配内容（且通过时长校验）的候选。
        .maxWithOrNull(
            compareBy<Pair<ThirdPartyCandidate, Int>> { (_, total) -> total }
                .thenBy { (candidate, _) -> if (candidate.metadataVerified) 1 else 0 },
        )
        ?.first

    /** Total score. Exposed for tests so the weighting can be asserted, not just the winner. */
    internal fun score(
        candidate: ThirdPartyCandidate,
        request: CrossProviderFallbackRequest,
        trust: Int,
    ): Int = (accuracy(candidate, request) * WEIGHT_ACCURACY) +
        (qualityScore(candidate) * WEIGHT_QUALITY) +
        (trust.coerceIn(0, 100) * WEIGHT_TRUST)

    /**
     * How certain we are this is the requested recording, 0–100.
     *
     * Built from four independent signals so that no single fuzzy check can carry a bad match:
     *
     * - **derivative markers** — instant zero, they mean something else entirely;
     * - **duration** — also capable of zeroing the score. This is the strongest single signal: a
     *   `_40秒` clip or a slowed-down "8D" edit keeps the original title verbatim but cannot fake
     *   its length;
     * - **title** — full coverage of the requested tokens, with a bonus when the caption is nothing
     *   *but* those tokens (undecorated official uploads);
     * - **artist** — must appear in the caption or the uploader name, otherwise it is somebody
     *   else's rendition.
     */
    internal fun accuracy(candidate: ThirdPartyCandidate, request: CrossProviderFallbackRequest): Int {
        // 未验证通道：它没告诉我们匹配到了什么，分数只能封顶。
        if (!candidate.metadataVerified) return UNVERIFIED_ACCURACY_CAP

        val title = normalize(stripHtml(candidate.title))
        val artistChannel = normalize(stripHtml(candidate.artist))
        val wantedTitle = normalize(request.title)
        val wantedArtist = normalize(primaryArtist(request.artist))
        if (wantedTitle.isBlank() || wantedArtist.isBlank()) return 0

        // ⚠ 现场版请求：「チョコレイト・ディスコ (Live)」这类歌名比对的应当是核心歌名，
        //   第三方候选标题永远只写核心歌名（见 [stripLiveMarkers]）。
        //   剥完若为空（歌名本身就叫「Live」这类极端情形），退回原歌名，不能让整首歌无源。
        val liveRequest = looksLikeLiveRequest(wantedTitle)
        val compareTitle = if (liveRequest) {
            stripLiveMarkers(wantedTitle).ifBlank { wantedTitle }
        } else {
            wantedTitle
        }

        val haystack = title + artistChannel
        if (DERIVATIVE_MARKERS.any { haystack.contains(it) }) return 0

        // ⚠ 2026-10-27：标题里看不出来的现场版。见 [LIVE_TAG_MARKERS] 的 KDoc
        //   （《チョコレイト・ディスコ》事故：标题干净、时长差 5.7%，只有 tag 说了实话）。
        // ⚠ 反向豁免：用户点的**本来就是现场版**时（歌名里写着 Live / 现场 / ツアー），
        //   tag 里的「现场」不再是缺陷 —— 否则「播放演唱会专辑里的这首歌」会永远无源。
        if (candidate.context.isNotBlank() && !liveRequest) {
            val context = normalize(stripHtml(candidate.context))
            if (LIVE_TAG_SUBSTRING_MARKERS.any { context.contains(it) } ||
                LIVE_TAG_ASCII_REGEX.containsMatchIn(context)
            ) {
                return 0
            }
        }

        val expectedSec = request.durationMs?.takeIf { it > 0 }?.div(1000.0)
        val candidateSec = candidate.durationSec?.takeIf { it > 0 }?.toDouble()
        if (expectedSec != null && candidateSec != null) {
            val tolerance = maxOf(DURATION_TOLERANCE_FLOOR_SEC, expectedSec * DURATION_TOLERANCE_RATIO)
            val delta = abs(candidateSec - expectedSec)
            if (delta > tolerance) return 0
        }

        var value = 0
        value += when {
            title == compareTitle -> 55
            title.contains(compareTitle) -> 40
            tokenCoverage(title, compareTitle) >= TOKEN_COVERAGE_THRESHOLD -> 25
            else -> return 0
        }
        val artistHit = title.contains(wantedArtist) || artistChannel.contains(wantedArtist)
        if (candidate.artistRequired) {
            if (!artistHit) return 0
            value += 20
        } else if (artistHit) {
            value += 20
        } else {
            // ⚠ 2026-10-24：B站候选若 title 与上传者**都不含歌手名**，几乎都是翻唱/改编
            //   （实测「红尘客栈 | Pearjieun」会被当成原曲选中，播出来是别人唱的）。
            //   实测正确搬运版本的标题都带「周杰伦」，所以这里不放行，宁缺毋滥。
            return 0
        }
        // 正向：原曲搬运标记（MV / 官方 / Hi-Res / 无损 / 录音棚）加分，
        // 让正确版本压过「【日推歌曲】再听一遍青花瓷…」这类推荐号/翻唱。
        if (OFFICIAL_MARKERS.any { haystack.contains(it) }) value += 15
        // Nothing else in the caption besides the artist overlap => untouched original upload.
        val residual = title.remove(compareTitle).remove(wantedArtist)

        // ⚠ 2026-10-24：时长缺失时闸门等于没有，只靠「歌名包含 + 歌手包含」= 60 分就能过，
        // 于是合集 / 别的版本 / 循环歌单全都能冒充原曲 —— 用户反馈的「匹配错误」正是这个。
        // 没有长度参照时改用「装饰残留」当代理判据：残留过多（如「周杰伦全部歌曲合集 100 首」）
        // 即判死；残留很少（就是「晴天」本身）则放行。
        // 🔧 2026-10-24 修正：旧逻辑对单/双字歌名（晴天/夜曲/枫）直接 return 0，
        // 等于把周杰伦大量 2 字歌永久挡在门外；硬拒已去掉，改为「独立成词」判据（见下）。
        if (expectedSec == null) {
            if (residual.length > NO_DURATION_MAX_DECORATION) return 0
            // 单/双字歌名的 contains 误中：「枫叶情歌」「红枫」都算包含「枫」。有时长时由
            // 时长闸（±8%）拦这种错配；没有时长参照时，要求歌名在候选标题里**独立成词** ——
            // 剥掉歌手名后，歌名前后不能再挨着汉字，否则它只是某个更长词的一段。
            // 既拦「周杰伦 枫叶情歌」，也不挡「【4K】枫-周杰伦」这类干净搬运。
            if (compareTitle.length <= SHORT_TITLE_LENGTH &&
                !isWordDelimited(title.remove(wantedArtist), compareTitle)
            ) {
                return 0
            }
        }

        if (residual.length <= 2) value += 15
        // Rewarded last and least: only meaningful once everything else already agreed.
        // ⚠ 2026-10-24：旧写法按比例算 `10*(1-delta/expected)` 再转 Int，任何落在时长
        // 容差（max(5s, 8%)）内的候选都被截断成同一个 +9 —— 于是带 1.9s 片头垫层的 MV
        // 上传仅凭 321k vs 196k 的码率分（weight 2 ⇒ 30 分）就压过时长零偏差的 Hi-Res
        // 上传，用户听到的歌词整体早 1.9s。改为按**绝对**偏差分档，让亚秒级一致真正值钱：
        // 档差 12 × WEIGHT_ACCURACY(3) = 36 > 常见码率档差 15 × WEIGHT_QUALITY(2) = 30。
        if (expectedSec != null && candidateSec != null) {
            val deltaSec = abs(candidateSec - expectedSec)
            value += when {
                deltaSec <= DURATION_EXACT_SEC -> DURATION_EXACT_BONUS
                deltaSec <= DURATION_CLOSE_SEC -> DURATION_CLOSE_BONUS
                else -> 0
            }
        }
        return value.coerceIn(0, 100)
    }

    /** Maps a bitrate to a 0–100 desirability, treating unknown bitrates neutrally. */
    internal fun qualityScore(candidate: ThirdPartyCandidate): Int {
        if (candidate.isLossless) return 100
        return when (candidate.bitrateKbps) {
            -1 -> 40
            in 0 until 128 -> 25
            in 128 until 192 -> 50
            in 192 until 256 -> 65
            in 256 until 320 -> 80
            else -> 90
        }
    }

    /** Fraction of the requested title's character tokens present in the candidate caption. */
    private fun tokenCoverage(haystack: String, needle: String): Double {
        if (needle.isEmpty()) return 0.0
        var present = 0
        for (char in needle.toSet()) {
            if (char in haystack) present++
        }
        return present.toDouble() / needle.toSet().size
    }

    /**
     * [needle] 是否在 [haystack] 里独立成词：至少有一处出现，且该处前后字符都不是汉字。
     *
     * 单/双字歌名没有时长参照时的唯一护栏 —— 「枫」要能命中「【4K】枫-周杰伦」
     * （前后是 ASCII 装饰/串尾），但不能命中「枫叶情歌」（后面紧跟汉字，是更长的词）。
     */
    private fun isWordDelimited(haystack: String, needle: String): Boolean {
        if (needle.isEmpty()) return false
        var index = haystack.indexOf(needle)
        while (index >= 0) {
            val before = haystack.getOrNull(index - 1)
            val after = haystack.getOrNull(index + needle.length)
            if (!before.isCjkIdeograph() && !after.isCjkIdeograph()) return true
            index = haystack.indexOf(needle, index + 1)
        }
        return false
    }

    private fun Char?.isCjkIdeograph(): Boolean =
        this != null && (code in CJK_UNIFIED_IDEOGRAPHS || code in CJK_EXTENSION_A)

    private fun String.remove(fragment: String): String = replace(fragment, "")

    private fun stripHtml(raw: String): String = raw.replace(Regex("<[^>]*>"), "")

    /**
     * 折叠大小写与「无意义的排版符号」，让 `チョコレイト・ディスコ` 与 `チョコレイト·ディスコ` 等价。
     *
     * ⚠ 2026-10-27 实测（B 站真实搜索 `チョコレイト・ディスコ Perfume`）：
     *   · 标题用 `·`（U+00B7 MIDDLE DOT）的 BV1KA411x7nb 只拿 60 分，
     *   · 用 `・`（U+30FB KATAKANA MIDDLE DOT）的 BV19A411E7Jx 拿 75 分，
     * 两者是同一份官方 MV 的不同写法。歌名里带中点的日文歌极多（Perfume / 東方 /
     * 各类「A・B」曲名），不折叠就等于给同一首歌按标题写法随机打折。
     *
     * 折叠范围只含**不承载语义**的符号：中点各变体、波浪号、音乐记号（♪♫）。
     * ⚠ 不折叠 `ー`（U+30FC，长音符）：它是假名的一部分，`コーラ` 与 `コラ` 不是同一个词。
     */
    internal fun normalize(value: String): String = value
        .lowercase(Locale.getDefault())
        .replace(Regex("[\\s\\-_·．.、,，/|｜:：;；!！?？\\u3000\\u30FB\\uFF65\\u2022\\u2027\\u22C5\\u301C\\uFF5E~\\u266A\\u266B\\u2669-\\u266F]+"), "")
        .replace(Regex("[(（【《「『〈“\"'’‘）)】》」』〉”]"), "")
        .trim()

    internal fun primaryArtist(value: String): String =
        value.split(Regex("\\s*(?:/|、|，|,|&)\\s*")).firstOrNull { it.isNotBlank() }?.trim().orEmpty()

    private const val TOKEN_COVERAGE_THRESHOLD = 0.8

    /** 时长偏差 ≤0.5s：同一母带（B 站上传容器/编码误差的正常量级）。 */
    private const val DURATION_EXACT_SEC = 0.5

    /** ≤1.5s：仍可能是同一录音的轻微剪辑，给一半分；再大就不算同一份音频。 */
    private const val DURATION_CLOSE_SEC = 1.5

    private const val DURATION_EXACT_BONUS = 12

    private const val DURATION_CLOSE_BONUS = 6
}

/**
 * Runs every third-party channel and lets [ThirdPartyArbiter] pick the winner.
 *
 * Shared by both playback entry points (the Netease legacy path and the provider track path) so
 * that "which source wins" is decided once, in one place, with one health ledger.
 */
internal class ThirdPartyFallbackCoordinator(
    private val lxUserPlayback: LxUserPlaybackResolver?,
    private val pyncmdPlayback: PyncmdPlaybackResolver?,
    private val logTag: String = "MeloXThirdParty",
) {
    private val sourceHealth = SourceHealthTracker()

    // 2026-12-17：B站本地通道已移除，只走跨平台链（用合进来的 accuracy 判据）。
    fun cacheIdentity(): String = listOfNotNull(
        lxUserPlayback?.cacheIdentity(),
        pyncmdPlayback?.cacheIdentity(),
    ).joinToString("|")

    /**
     * 直链失效时把**通道层**缓存一并作废。
     *
     * 上层（`ProviderPlaybackResolver`）的 LRU 只是第一层。如果 B 站 / pyncmd 自己的
     * `resolved` 缓存还留着那条死链（B 站 TTL 3 分钟，pyncmd 干脆没有 TTL），重解析会
     * 立刻拿回同一个 URL，取流继续 EOF —— 等于没修。失败冷却（2 分钟）同理要清掉，
     * 否则重解析连搜索都不会发。
     */
    fun invalidate(request: CrossProviderFallbackRequest) {
        pyncmdPlayback?.invalidate(request)
    }

    /**
     * @return the winning offer, or null when no channel produced anything acceptable.
     *
     * ⚠ 跑在 ExoPlayer 的加载线程上，所以这里有三道速度护栏：
     *  1. 远程通道**并行**跑，总耗时由「最慢那一个」决定而不是累加；
     *  2. [DEADLINE_MS] 硬上限，到点就用已经收到的候选；
     *  3. 已拿到「够好且已验证」的候选就提前收敛，不再等同速率的通道。
     */
    fun resolve(
        request: CrossProviderFallbackRequest,
        onFailure: (String, Throwable) -> Unit = { channel, error ->
            Log.w(logTag, "Third-party $channel failed detail=${error.message.orEmpty()}")
        },
        /**
         * 每条通道这次到底发生了什么，只在「最后没拿到 winner」时有意义。
         *
         * 纯观测：不参与选源、不影响提前收敛、不改变任何超时行为。存在的理由见
         * [PlaybackFailureReport] —— 以前用户只能看到一句「暂无可播放音源」。
         */
        onDiagnostics: (List<PlaybackChannelOutcome>) -> Unit = {},
    ): ThirdPartyCandidate? {
        // ★ 2026-12-17（用户口径）：pyncmd 开关已并入「不可用资源从其他平台获取」。
        //    这个开关关闭时，本地裁决层（pyncmd / LX）**整层不参与** ⇒ 回到上游策略。
        //    B站已不在本地层（只走跨平台链那一条，用合进来的 accuracy 判据）。
        if (!CrossProviderPlaybackPreferences.isEnabled()) {
            onDiagnostics(
                listOf(
                    PlaybackChannelOutcome(
                        sourceLabel = "第三方替换",
                        kind = PlaybackFailureKind.NOT_ATTEMPTED,
                        detail = "跨平台资源开关已关闭，本地裁决层未参与",
                        attempted = false,
                    ),
                ),
            )
            return null
        }
        val diagnostics = LinkedHashMap<String, PlaybackChannelOutcome>()
        val startedAtNanos = System.nanoTime()
        val offers = ArrayList<ThirdPartyCandidate>(4)

        // ① LX 与远程通道**同时**起跑。
        //    旧写法在调用线程上先把 LX 跑完，再提交远程通道 —— 只要用户导入的脚本要跑
        //    一段真实解析，这段时间就是纯串行叠加（而它本来可以和 B 站搜索完全重叠）。
        //    这不改变「谁赢」：LX 候选是未验证的（metadataVerified=false，分数封顶 65），
        //    最终仍由 ThirdPartyArbiter 按「准确性 > 音质 > 通道可靠度」裁决。
        val pending = ArrayList<Pair<String, Future<List<ThirdPartyCandidate>>>>(REMOTE_CHANNELS.size + 1)
        if (lxUserPlayback != null) {
            pending += LX_CHANNEL to remoteExecutor.submit(Callable { collectLx(request, onFailure) })
        } else {
            diagnostics[LX_CHANNEL] = PlaybackChannelOutcome(
                sourceLabel = channelLabel(LX_CHANNEL),
                kind = PlaybackFailureKind.NOT_ATTEMPTED,
                detail = "未导入任何音源脚本",
                attempted = false,
            )
        }
        // ② 远程通道并行。此前是串行 + 2.5s 总预算，B 站（nav+搜索+并行取流）一慢就把 pyncmd
        //    的预算吃光，两边都空手 ⇒ 用户看到「无法播放」。并行后两边的网络等待重叠。
        val channels = sourceHealth.rank(REMOTE_CHANNELS)
        channels.forEach { channel ->
            if (!isChannelAvailable(channel)) {
                diagnostics[channel] = PlaybackChannelOutcome(
                    sourceLabel = channelLabel(channel),
                    kind = PlaybackFailureKind.NOT_ATTEMPTED,
                    detail = "未启用",
                    attempted = false,
                )
            } else {
                pending += channel to remoteExecutor.submit(Callable { collect(channel, request, onFailure) })
            }
        }
        // 收集循环（2026-10-24 重写）。旧写法按排名顺序逐个 `future.get(剩余时间)`，三个坑：
        //   ① 排名靠前的慢通道（pyncmd 的 types=url 端点实测 20s+ 超时）把剩余时间全耗在
        //      自己身上，排名靠后但**已经出结果**的快通道（B站）到点被取消 ⇒ 结果白白丢弃；
        //   ② get 超时后不 cancel，任务还占着 2 线程的 remoteExecutor ⇒ 下次解析提交排队，
        //      延迟滚雪球（10-24 14:03 实测的 19 秒失败风暴 + 一次 Source error 跳歌就是这么来的）；
        //   ③ 到点即取消，而 B站最坏情况 = 搜索 ~2s + 取流扇出上限 2.2s ≈ 4.2s，永远赶不上 3.5s。
        // 新写法：轮询 + 谁先完成先收谁 + 提前收敛 + 超时/收敛即 cancel。
        while (pending.isNotEmpty()) {
            val finished = pending.filter { it.second.isDone }
            if (finished.isEmpty()) {
                val remaining = DEADLINE_MS - elapsedMillis(startedAtNanos)
                if (remaining <= 0) {
                    pending.forEach { (channel, future) ->
                        future.cancel(true)
                        diagnostics[channel] = PlaybackChannelOutcome(
                            sourceLabel = channelLabel(channel),
                            kind = PlaybackFailureKind.NETWORK,
                            detail = "超过 ${DEADLINE_MS}ms 未返回，已取消",
                        )
                    }
                    break
                }
                // 睡一小片再查：让已出结果的通道在下一轮被收走，不被慢通道拖住。
                runCatching {
                    pending.first().second.get(minOf(remaining, POLL_SLICE_MS), TimeUnit.MILLISECONDS)
                }
                continue
            }
            finished.forEach { pair ->
                pending.remove(pair)
                val channelOffers = runCatching { pair.second.get() }
                    .onFailure { onFailure(pair.first, it) }
                    .getOrDefault(emptyList())
                diagnostics[pair.first] = if (channelOffers.isEmpty()) {
                    PlaybackChannelOutcome(
                        sourceLabel = channelLabel(pair.first),
                        kind = PlaybackFailureKind.NO_SOURCE,
                        detail = "没有匹配到这首歌",
                    )
                } else {
                    PlaybackChannelOutcome(
                        sourceLabel = channelLabel(pair.first),
                        kind = PlaybackFailureKind.UNKNOWN,
                        detail = "找到 ${channelOffers.size} 条候选，等待裁决",
                    )
                }
                offers += channelOffers
            }
            // 提前收敛：已经拿到「已验证 + 够准 + 音质够好」的候选时，不再等同速率的慢通道。
            if (hasStrongOffer(offers, request)) {
                pending.forEach { (_, future) -> future.cancel(true) }
                break
            }
        }

        val winner = ThirdPartyArbiter.rank(offers, request) { sourceHealth.trustScore(it) }
        if (winner == null) {
            offers.map { it.sourceId }.toSet().forEach(sourceHealth::recordFailure)
            if (offers.isNotEmpty()) {
                diagnostics["arbiter"] = PlaybackChannelOutcome(
                    sourceLabel = "第三方裁决",
                    kind = PlaybackFailureKind.NO_SOURCE,
                    detail = "${offers.size} 条候选均未通过准确性校验（可能不是同一首歌）",
                )
            }
            Log.i(logTag, "Third-party unresolved song=${request.songId} offers=${offers.size}")
            onDiagnostics(diagnostics.values.toList())
            return null
        }
        sourceHealth.recordSuccess(winner.sourceId, winner.bitrateKbps)
        return winner
    }

    private fun collectLx(
        request: CrossProviderFallbackRequest,
        onFailure: (String, Throwable) -> Unit,
    ): List<ThirdPartyCandidate> {
        val lx = runCatching {
            lxUserPlayback?.resolve(
                songId = request.songId,
                title = request.title,
                artist = request.artist,
                durationMs = request.durationMs,
                quality = request.quality,
            )
        }.onFailure { onFailure("lx", it) }.getOrNull() ?: return emptyList()
        return listOf(
            ThirdPartyCandidate(
                sourceId = "lx:${lx.sourceId}",
                sourceLabel = "LX",
                url = lx.url,
                headers = lx.requestHeaders,
                title = request.title,
                artist = request.artist,
                // LX 脚本不回报实际码率；按请求的档位估一个公平值，避免被「未知即中性」拖低。
                bitrateKbps = requestedTierBitrate(request.quality),
                isLossless = request.quality in LOSSLESS_TIERS,
                // 🔴 脚本只回 URL，不回报它到底匹配到了哪一首 ⇒ 不能算已验证。
                metadataVerified = false,
            ),
        )
    }

    private fun collect(
        channel: String,
        request: CrossProviderFallbackRequest,
        onFailure: (String, Throwable) -> Unit,
    ): List<ThirdPartyCandidate> = when (channel) {
        PYMCMD_CHANNEL -> runCatching { pyncmdPlayback?.resolve(request) }
            .onFailure { onFailure("pyncmd", it) }
            .getOrNull()
            ?.let { result ->
                listOf(
                    ThirdPartyCandidate(
                        sourceId = "pyncmd:${result.source}",
                        sourceLabel = result.source,
                        url = result.url,
                        // 不回落成 request.title：那样等于自己跟自己比，恒得高分。
                        title = result.matchedTitle,
                        artist = result.matchedArtist,
                        bitrateKbps = result.bitrate,
                        durationSec = result.durationSec,
                        isLossless = result.bitrate >= LOSSLESS_BITRATE,
                        metadataVerified = result.matchedTitle.isNotBlank(),
                    ),
                )
            }
            .orEmpty()
        else -> emptyList()
    }

    /** 已经有一个**已验证**且时长吻合、256k 以上的候选时，再问别的源收益极小。 */
    private fun hasStrongOffer(
        offers: List<ThirdPartyCandidate>,
        request: CrossProviderFallbackRequest,
    ): Boolean = offers.any {
        it.metadataVerified &&
            ThirdPartyArbiter.accuracy(it, request) >= EARLY_SETTLE_ACCURACY &&
            ThirdPartyArbiter.qualityScore(it) >= EARLY_SETTLE_QUALITY
    }

    /** 该通道是否配置了对应的解析器；未配置时不该被记成「搜了但没找到」。 */
    private fun isChannelAvailable(channel: String): Boolean = when (channel) {
        PYMCMD_CHANNEL -> pyncmdPlayback != null
        else -> false
    }

    private fun channelLabel(channel: String): String = when (channel) {
        LX_CHANNEL -> "LX 脚本"
        PYMCMD_CHANNEL -> "解析接口"
        else -> channel
    }

    private fun elapsedMillis(startedAtNanos: Long): Long = (System.nanoTime() - startedAtNanos) / 1_000_000L

    companion object {
        /**
         * 兜底决策的总时限。并行之后它只约束「最慢那个通道」，不再是各通道之和。
         *
         * ⚠ 2026-10-24：3500 → 5000。B站最坏情况 = 搜索 ~2s + 取流扇出上限 2.2s ≈ 4.2s；
         * 3.5s 会把「即将成功」的候选整组砍掉（14:03 风暴期 9 连失败 + 一次播放跳歌全是这么来的）。
         * pyncmd 的 types=url 端点 20s+ 超时，到 5s 一样被取消，不改变结局。
         */
        private const val DEADLINE_MS = 5000L
        /** 收集循环的轮询片长：已出结果的通道最多被这一片延迟收走。 */
        private const val POLL_SLICE_MS = 100L
        /** 参与自动排序的远程通道。LX 不参与排序，但它与远程通道**并行**跑。B站只走跨平台链。 */
        private val REMOTE_CHANNELS = listOf(PYMCMD_CHANNEL)
        private const val PYMCMD_CHANNEL = "pyncmd"
        /** LX 脚本通道的日志/健康账本身份。 */
        private const val LX_CHANNEL = "lx"
        /**
         * 提前收敛门槛。2026-10-24 下调（85/80 → 80/65）：B站已验证搬运 offer 实测
         * accuracy 84~85、码率 178~330k，旧门槛在 190~228k 的主流结果上几乎永不触发；
         * 而公共 pyncmd 实例对下架曲目（周杰伦）永远 no-match，干等它纯亏延迟。
         * ≥80 + ≥192k 才收敛，仍然挡住低质/存疑候选。
         */
        private const val EARLY_SETTLE_ACCURACY = 80
        private const val EARLY_SETTLE_QUALITY = 65

        /**
         * 远程通道的并行池。
         *
         * ⚠ 2026-10-24：原来的 `newFixedThreadPool(2)` 会**饿死**通道。被截止时间
         * `future.cancel(true)` 打断的 HTTP 调用不一定立刻退出（OkHttp 在 socket 读上
         * 不保证响应中断），旧任务的线程就一直占着；后面的解析（预取 / 当前曲 / seek
         * 重开 DataSource）提交上来只能排队 —— 实测 B 站那一路连 search 日志都打不出来，
         * 5s 到点空手 ⇒ 抛出不可播放异常 ⇒ 用户听到「无音源」并跳歌。
         * 改成按需扩缩的池：提交即可执行，空闲 60s 自动回收。每次 resolve 最多提交
         * 2 个任务，仍然是守护线程，不会拖住进程退出。
         */
        private val remoteExecutor: ExecutorService by lazy {
            Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "melox-tp-channel").apply { isDaemon = true }
            }
        }
        private const val LOSSLESS_BITRATE = 900

        private val LOSSLESS_TIERS = setOf(
            AudioQualityTier.Lossless,
            AudioQualityTier.HiResolution,
            AudioQualityTier.Master,
            AudioQualityTier.Immersive,
        )

        private fun requestedTierBitrate(tier: AudioQualityTier): Int = when (tier) {
            AudioQualityTier.Standard -> 128
            AudioQualityTier.High -> 320
            AudioQualityTier.Lossless -> 900
            AudioQualityTier.HiResolution -> 999
            AudioQualityTier.Immersive -> 999
            AudioQualityTier.Master -> 999
        }
    }
}

/**
 * Rolling health ledger per source, used to order the channels without asking the user to.
 *
 * A channel that keeps failing (or keeps answering cash, only with 128k leftovers) sinks; one that
 * consistently delivers accurate, high-bitrate replacements floats to the front. The ledger is
 * deliberately **in-memory and process-local**: it only has to survive one listening session, and
 * persisting a per-source reputation across reboots would make a temporary outage of a healthy
 * provider look permanent.
 */
internal class SourceHealthTracker {
    private data class Stats(
        @Volatile var success: Int = 0,
        @Volatile var failure: Int = 0,
        @Volatile var bitrateSum: Long = 0,
    )

    private val stats = ConcurrentHashMap<String, Stats>()

    fun recordSuccess(sourceId: String, bitrateKbps: Int) {
        val entry = stats.computeIfAbsent(sourceId) { Stats() }
        entry.success++
        if (bitrateKbps > 0) entry.bitrateSum += bitrateKbps.toLong()
    }

    fun recordFailure(sourceId: String) {
        stats.computeIfAbsent(sourceId) { Stats() }.failure++
    }

    /** Laplace-smoothed success rate lifted to a 0–100 scale. Unknown channels start neutral at 50. */
    fun trustScore(sourceId: String): Int {
        val entry = stats[sourceId] ?: return 50
        val total = entry.success + entry.failure
        if (total == 0) return 50
        return ((entry.success + 1.0) / (total + 2.0) * 100.0).toInt()
    }

    /** Mean bitrate we have historically got out of this channel, or `-1` when unknown. */
    fun meanBitrate(sourceId: String): Int {
        val entry = stats[sourceId] ?: return -1
        if (entry.success == 0) return -1
        return (entry.bitrateSum / entry.success).toInt()
    }

    /**
     * Orders channels best-first.
     *
     * Ties break deterministically by id so the same pair of healthy channels always resolves in
     * the same order — makes logs readable and keeps behaviour reproducible.
     */
    fun rank(ids: List<String>): List<String> = ids
        .map { id -> id to (trustScore(id) * 10 + meanBitrate(id).coerceAtLeast(0) / 32) }
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
        .map { it.first }
}
