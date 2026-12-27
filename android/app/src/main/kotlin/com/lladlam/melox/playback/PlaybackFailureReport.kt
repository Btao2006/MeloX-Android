package com.lladlam.melox.playback

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 播放失败时，用户到底该看到什么。
 *
 * 之前整条链路只有一句「《歌名》暂无可播放音源」：`NeteaseQualityClient` 把每档音质的
 * 真实结果（code / fee / payed / 是否试听）压成一个 `lastError`，provider 层已经分好的
 * `LoginRequired` / `SubscriptionRequired` / `CopyrightRestricted` 被翻译成中文后又塌缩
 * 成同一句，第三方替换链只回 winner / null、不留失败原因。用户看到的就是「网易云能听，
 * 你这软件听不了」，且问不出为什么。
 *
 * 这里不改任何播放决策（跳过、重试、音质降级顺序全部不动），只做两件事：
 *  1. 把每一层**已经有的**失败语义原样收集下来；
 *  2. 归纳成一句人话 + 一份可复制给开发者的技术明细。
 */
enum class PlaybackFailureKind {
    /** 该音源需要登录（不是「登录态失效」，两者以前被混成一句）。 */
    LOGIN_REQUIRED,

    /** 需要会员 / 订阅权益。 */
    SUBSCRIPTION_REQUIRED,

    /** 需要单独购买数字专辑。 */
    PURCHASE_REQUIRED,

    /** 地区限制。 */
    REGION_RESTRICTED,

    /** 无版权 / 已下架。 */
    COPYRIGHT_RESTRICTED,

    /** 只拿得到试听片段。 */
    PREVIEW_ONLY,

    /** 账号没有所请求音质的权限。 */
    QUALITY_NOT_ALLOWED,

    /** 接口明确表示没有可播放音源。 */
    NO_SOURCE,

    /** 网络 / 超时 / HTTP 异常。 */
    NETWORK,

    /** 直链拿到过但已失效（CDN 403 / EOF / 截断）。 */
    STALE_LINK,

    /** 兜底链本身失败，作为总结条目出现。 */
    THIRD_PARTY_EXHAUSTED,

    /** 该通道本轮没有参与（未启用 / 未导入脚本 / 无匹配元数据）。 */
    NOT_ATTEMPTED,

    UNKNOWN,
}

/**
 * 单条音源或通道的结果。
 *
 * [detail] 是给普通用户读的一句话；[technical] 是排查用的原始字段，按展示顺序排列。
 * 「人话 + 技术字段都显示」是用户 2026-12-04 明确要求的口径。
 */
data class PlaybackChannelOutcome(
    val sourceLabel: String,
    val kind: PlaybackFailureKind,
    val detail: String,
    val technical: List<Pair<String, String>> = emptyList(),
    val attempted: Boolean = true,
)

data class PlaybackFailureReport(
    val title: String,
    val artist: String,
    val platform: String,
    val requestedQuality: String,
    val conclusion: String,
    val advice: String,
    val channels: List<PlaybackChannelOutcome>,
    val technical: List<Pair<String, String>> = emptyList(),
    /**
     * 失败发生时的媒体项 id。
     *
     * 🔴 2026-12-16（用户：「迷你栏封面出现三角形感叹号，明明封面正常显示」）：
     *   报告是进程内单例、`clear()` 此前无人调用 ⇒ 只要失败过一次，之后**每一首正常播放
     *   的歌**的迷你栏封面都会盖上警告角标。带上 mediaId 后，角标只可能出现在
     *   「就是这一首没出声」的画面上，换歌即失效。
     */
    val mediaId: String? = null,
    val occurredAtMs: Long = System.currentTimeMillis(),
) {
    /**
     * 复制给对方的纯文本。不含 URL、Cookie、token 之类的敏感值 —— 只保留状态字段。
     */
    fun toPlainText(): String = buildString {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(occurredAtMs))
        appendLine("MeloX 播放诊断")
        appendLine("时间：$time")
        appendLine("歌曲：$title — $artist")
        appendLine("平台：$platform")
        appendLine("音质设置：$requestedQuality")
        appendLine("结论：$conclusion")
        appendLine("建议：$advice")
        technical.forEach { (key, value) -> appendLine("$key：$value") }
        channels.forEach { channel ->
            appendLine("──────────")
            appendLine("${channel.sourceLabel}（${channel.kind.name}）")
            appendLine("  ${channel.detail}")
            channel.technical.forEach { (key, value) -> appendLine("  $key: $value") }
        }
    }
}

/**
 * 失败报告的进程内分发点。
 *
 * PlaybackService 与 UI 同进程（manifest 的 service 未声明 `android:process`），所以
 * 单例 StateFlow 足够，不需要改 Binder。只保留**最近一次**失败：播放诊断针对的是
 * 「刚刚那首为什么不出声」，翻历史没有意义，也会让面板在换歌后显示过期内容。
 */
object PlaybackFailureCenter {
    private val _latest = MutableStateFlow<PlaybackFailureReport?>(null)
    val latest: StateFlow<PlaybackFailureReport?> = _latest.asStateFlow()

    /**
     * 最近一份报告**是否已经被「同一首真的出声了」证伪**。
     *
     * 🔴 2026-12-16：迷你栏的封面角标只在 [latest] 非 null 时出现，而报告不随播放成功
     *   清除 ⇒ 一次失败（含已自动跳过/重试成功的）会让角标永久挂在后续每一首正常歌上。
     *   这里单独记一个「已恢复」标记：
     *     · 角标读它（恢复后不再显示）；
     *     · [latest] 本身**保留**，⋯ 菜单里的播放诊断入口仍然能打开刚那次失败的原因
     *       （不砍功能，只是不再误报在正常封面上）。
     */
    private val _recovered = MutableStateFlow(false)
    val recovered: StateFlow<Boolean> = _recovered.asStateFlow()

    /** 最近一次被用户主动关闭的时间，避免同一份报告反复弹面板。 */
    @Volatile
    var dismissedAtMs: Long = 0L
        private set

    fun publish(report: PlaybackFailureReport) {
        _recovered.value = false
        _latest.value = report
    }

    /**
     * 播放器真的出声了。
     *
     * 只有 [mediaId] 与报告所属曲目一致（报告没带 mediaId 时按「可能是当前曲」处理）才置位；
     * 换歌后正常播放不会动到报告，因为那种情况由角标的 mediaId 判据负责。
     */
    fun markPlaying(mediaId: String?) {
        val report = _latest.value ?: return
        if (report.mediaId != null && mediaId != null && report.mediaId != mediaId) return
        if (!_recovered.value) _recovered.value = true
    }

    fun clear() {
        _latest.value = null
        _recovered.value = false
    }

    /**
     * 用户已经看过这次诊断 ⇒ 收起入口。
     *
     * 必须连 [latest] 一起清掉：迷你栏的警告图标读的就是「有没有报告」，
     * 只记时间戳的话图标会一直挂着、点开还是同一条旧信息。
     */
    fun dismiss() {
        dismissedAtMs = System.currentTimeMillis()
        _latest.value = null
        _recovered.value = false
    }
}

/**
 * 把多条通道结果归纳成一句结论 + 一句建议。
 *
 * 纯函数，不碰 Android，单测直接调。
 */
internal object PlaybackFailureSummarizer {

    /**
     * 同一档原因的整体优先级：越靠前越「用户能采取行动」，也越该出现在结论里。
     *
     * 登录排第一是因为它影响整队（其它歌也放不了），用户最容易也最该先修；版权/地区
     * 这类无法行动的原因排在后面，但仍然要出现，否则用户会以为是自己设置错了。
     */
    private val KIND_PRIORITY = listOf(
        PlaybackFailureKind.LOGIN_REQUIRED,
        PlaybackFailureKind.PURCHASE_REQUIRED,
        PlaybackFailureKind.SUBSCRIPTION_REQUIRED,
        PlaybackFailureKind.PREVIEW_ONLY,
        PlaybackFailureKind.COPYRIGHT_RESTRICTED,
        PlaybackFailureKind.REGION_RESTRICTED,
        PlaybackFailureKind.QUALITY_NOT_ALLOWED,
        PlaybackFailureKind.STALE_LINK,
        PlaybackFailureKind.NETWORK,
        PlaybackFailureKind.NO_SOURCE,
        PlaybackFailureKind.THIRD_PARTY_EXHAUSTED,
        PlaybackFailureKind.UNKNOWN,
    )

    /** 结论里最多列几档原因，再多就没人读了；其余留给面板。 */
    private const val MAX_REASONS = 3

    fun conclusion(
        title: String,
        channels: List<PlaybackChannelOutcome>,
        maxReasons: Int = MAX_REASONS,
    ): String {
        val attempted = channels.filter { it.attempted && it.kind != PlaybackFailureKind.NOT_ATTEMPTED }
        val prefix = title.takeIf(String::isNotBlank)?.let { "《$it》" }.orEmpty()
        if (attempted.isEmpty()) {
            return if (channels.isEmpty()) {
                "${prefix}没有可尝试的音源"
            } else {
                "${prefix}没有可尝试的音源（${channels.joinToString("、") { it.sourceLabel }} 均未参与）"
            }
        }

        // 按 kind 聚合来源标签：「网易云、酷狗 需要会员」比拆成两句更好读。
        val byKind = LinkedHashMap<PlaybackFailureKind, MutableList<String>>()
        attempted.forEach { outcome ->
            byKind.getOrPut(outcome.kind) { mutableListOf() }.add(outcome.sourceLabel)
        }
        val ordered = byKind.entries
            .sortedBy { entry -> KIND_PRIORITY.indexOf(entry.key).let { if (it < 0) Int.MAX_VALUE else it } }
            .take(maxReasons)

        val reasons = ordered.joinToString("；") { (kind, labels) -> phrase(kind, labels.distinct()) }
        return "${prefix}${reasons}"
    }

    /**
     * Toast 专用：只保留最该知道的那一条原因。
     *
     * 面板能承载三条，Toast 不能 —— 长歌名 + 三个平台名 + 入口提示会被直接截断，
     * 用户反而看不到最关键的那句。完整清单在面板里。
     */
    fun headline(title: String, channels: List<PlaybackChannelOutcome>): String =
        conclusion(title, channels, maxReasons = 1)

    fun advice(channels: List<PlaybackChannelOutcome>): String {
        val kinds = channels.filter { it.attempted }.map { it.kind }.toSet()
        return when {
            PlaybackFailureKind.LOGIN_REQUIRED in kinds ->
                "先在「设置 → 音源账号」登录对应平台，登录后再播放这首"
            PlaybackFailureKind.PURCHASE_REQUIRED in kinds ->
                "这首要单独购买数字专辑，会员不能代替；也可以换一个音源试试"
            PlaybackFailureKind.SUBSCRIPTION_REQUIRED in kinds ->
                "开通对应平台会员后重试；如果已经是会员，先确认登录状态是否还有效"
            PlaybackFailureKind.PREVIEW_ONLY in kinds ->
                "平台只提供试听片段；换一个音源通常能听完整版"
            PlaybackFailureKind.COPYRIGHT_RESTRICTED in kinds ->
                "这个平台已经下架或没有版权；换一个音源试试"
            PlaybackFailureKind.REGION_RESTRICTED in kinds ->
                "平台按地区限制了这首；换一个音源试试"
            PlaybackFailureKind.QUALITY_NOT_ALLOWED in kinds ->
                "把音质设置调低一档再试（如「较高」或「标准」）"
            PlaybackFailureKind.STALE_LINK in kinds ->
                "播放链接已失效，已自动重试；仍失败时重新点一次这首歌通常即可"
            PlaybackFailureKind.NETWORK in kinds ->
                "检查网络后重试；如果一直失败，复制诊断信息反馈"
            PlaybackFailureKind.THIRD_PARTY_EXHAUSTED in kinds ->
                "内置音源和第三方都没有找到；可以确认设置里的第三方解析是否开启"
            else -> "可复制诊断信息反馈给开发者"
        }
    }

    private fun phrase(kind: PlaybackFailureKind, labels: List<String>): String {
        // Toast 只有两行：平台多于两个时折叠，否则一句结论会先把屏幕占满。
        val who = when {
            labels.size <= 2 -> labels.joinToString("、")
            else -> "${labels.take(2).joinToString("、")} 等 ${labels.size} 个音源"
        }
        return when (kind) {
            PlaybackFailureKind.LOGIN_REQUIRED -> "$who 未登录"
            PlaybackFailureKind.SUBSCRIPTION_REQUIRED -> "$who 会员权限不足"
            PlaybackFailureKind.PURCHASE_REQUIRED -> "$who 需要购买数字专辑"
            PlaybackFailureKind.REGION_RESTRICTED -> "$who 按地区限制播放"
            PlaybackFailureKind.COPYRIGHT_RESTRICTED -> "$who 已下架或无版权"
            PlaybackFailureKind.PREVIEW_ONLY -> "$who 只提供试听片段"
            PlaybackFailureKind.QUALITY_NOT_ALLOWED -> "$who 没有该音质权限"
            PlaybackFailureKind.NO_SOURCE -> "$who 没有提供可播放资源"
            PlaybackFailureKind.NETWORK -> "$who 请求失败（网络或接口异常）"
            PlaybackFailureKind.STALE_LINK -> "$who 播放链接已失效"
            PlaybackFailureKind.THIRD_PARTY_EXHAUSTED -> "第三方也都没有找到"
            PlaybackFailureKind.NOT_ATTEMPTED -> "$who 未参与"
            PlaybackFailureKind.UNKNOWN -> "$who 无法播放"
        }
    }
}

/**
 * 采集过程中的可变容器。
 *
 * 解析链路上有并发（预取与当前播放可能同时解析不同歌），所以每条解析自己持有一个
 * collector，绝不往全局单例里写半成品 —— 否则 A 歌的失败原因可能挂到 B 歌的诊断上。
 */
internal class PlaybackFailureCollector {
    private val outcomes = CopyOnWriteArrayList<PlaybackChannelOutcome>()
    private val technical = CopyOnWriteArrayList<Pair<String, String>>()

    fun add(outcome: PlaybackChannelOutcome) {
        outcomes += outcome
    }

    fun addAll(list: Collection<PlaybackChannelOutcome>) {
        outcomes += list
    }

    fun technical(key: String, value: String?) {
        if (value.isNullOrBlank()) return
        technical += key to value
    }

    fun snapshotOutcomes(): List<PlaybackChannelOutcome> = outcomes.toList()

    fun snapshotTechnical(): List<Pair<String, String>> = technical.toList()
}

/**
 * 带结构化诊断的「不可播放」。
 *
 * 继承 [com.lladlam.melox.core.audio.MeloXPlaybackUnavailableException]，所以现有的
 * 「向前跳过 / 15s 失败冷却 / 重试无意义」语义**完全不变** —— 只是多带了一份原因清单。
 */
class PlaybackFailureException(
    message: String,
    val channels: List<PlaybackChannelOutcome>,
    val technical: List<Pair<String, String>> = emptyList(),
    cause: Throwable? = null,
) : com.lladlam.melox.core.audio.MeloXPlaybackUnavailableException(message, cause)

/**
 * 「某个平台需要登录」——必须和「登录态失效」分开。
 *
 * 以前 `ProviderPlaybackResolver` 把这种情况抛成普通 `IOException("QQ音乐 需要登录后播放")`，
 * 而 `MeloXPlaybackNotice.describe()` 只做字符串 `contains("登录")`，于是用户看到的是
 * 「登录状态已失效，请重新登录后再播放」——平台名丢了，而且他可能本来就在别的平台登录着。
 *
 * 继承 `IOException` 而非 `MeloXPlaybackUnavailableException`：登录态是全局的，缺了它整队
 * 都播不了，不能逐首跳过（否则会把队列清空），这个语义必须保留。
 */
class PlaybackLoginRequiredException(
    val providerLabel: String,
    message: String,
    cause: Throwable? = null,
) : java.io.IOException(message, cause)

/**
 * 把 [com.lladlam.melox.core.audio.NeteasePlaybackDetail] 翻译成用户能读的通道结果。
 *
 * 只做翻译，不判断「该不该播」——播放决策仍由原来的链路负责。
 */
internal object NeteaseFailureMapper {

    fun toOutcome(detail: com.lladlam.melox.core.audio.NeteasePlaybackDetail?): PlaybackChannelOutcome {
        if (detail == null) {
            return PlaybackChannelOutcome(
                sourceLabel = "网易云",
                kind = PlaybackFailureKind.UNKNOWN,
                detail = "解析失败，未取得接口详情",
            )
        }
        val kind = classify(detail)
        return PlaybackChannelOutcome(
            sourceLabel = "网易云",
            kind = kind,
            detail = describe(detail, kind),
            technical = technicalOf(detail),
        )
    }

    /**
     * 分类优先级：
     *  1. `st < 0` 是最硬的「资源已不可用」，先于一切付费判断；
     *  2. `fee=4` 数字专辑、`fee=1` 会员，各自给出可行动的结论；
     *  3. **未登录 + 会员歌 ⇒ 先报登录**：让用户先做对第一步，登录后若仍失败再看会员；
     *  4. 服务端只给试听（`freeTrialInfo` 非空）说明有版权但无完整播放权；
     *  5. 其余按「接口明确没源」或「网络失败」收尾。
     */
    private fun classify(detail: com.lladlam.melox.core.audio.NeteasePlaybackDetail): PlaybackFailureKind {
        val privilege = detail.privilege
        val attempts = detail.attempts
        val preview = attempts.any { it.preview }
        val st = privilege?.st
        val fee = privilege?.fee
        val payed = privilege?.payed
        return when {
            st != null && st < 0 -> PlaybackFailureKind.COPYRIGHT_RESTRICTED
            fee == 4 && payed != true -> PlaybackFailureKind.PURCHASE_REQUIRED
            fee == 1 && !detail.loggedIn -> PlaybackFailureKind.LOGIN_REQUIRED
            fee == 1 -> PlaybackFailureKind.SUBSCRIPTION_REQUIRED
            preview -> PlaybackFailureKind.PREVIEW_ONLY
            attempts.isNotEmpty() && attempts.all { it.error != null && it.code == null && !it.hasUrl } ->
                PlaybackFailureKind.NETWORK
            else -> PlaybackFailureKind.NO_SOURCE
        }
    }

    private fun describe(
        detail: com.lladlam.melox.core.audio.NeteasePlaybackDetail,
        kind: PlaybackFailureKind,
    ): String {
        val previewHint = if (detail.attempts.any { it.preview }) "（接口只返回 30 秒试听）" else ""
        val availabilityHint = detail.availability
            ?.takeIf { it.isKnown }
            ?.let { "；可用音质：${it.summary()}" }
            .orEmpty()
        return when (kind) {
            PlaybackFailureKind.LOGIN_REQUIRED ->
                "这首是会员歌曲，当前未登录；登录后再播放$previewHint"
            // ⚠ 不写「需要黑胶 VIP」：接口只给 fee=1，无法区分黑胶 / 音乐包 / SVIP。
            //    写死一个具体会员名会把「会员等级不足」和「压根没会员」混为一谈。
            PlaybackFailureKind.SUBSCRIPTION_REQUIRED ->
                "当前账号没有这首的完整播放权限$previewHint；会员等级不足、数字专辑未购买或登录已失效都可能"
            PlaybackFailureKind.COPYRIGHT_RESTRICTED ->
                "网易云已下架或没有版权（privilege.st=${detail.privilege?.st}）"
            PlaybackFailureKind.PURCHASE_REQUIRED ->
                "需要单独购买数字专辑，会员不能代替$previewHint"
            PlaybackFailureKind.PREVIEW_ONLY ->
                "网易云只提供 30 秒试听片段"
            PlaybackFailureKind.NETWORK -> {
                val reason = detail.attempts.mapNotNull { it.error }.distinct().take(2).joinToString("；")
                if (reason.isBlank()) "网易云接口请求失败" else "网易云接口请求失败：$reason"
            }
            PlaybackFailureKind.NO_SOURCE ->
                "网易云没有返回可播放资源$availabilityHint"
            else -> "网易云无法播放$availabilityHint"
        }
    }

    private fun technicalOf(detail: com.lladlam.melox.core.audio.NeteasePlaybackDetail): List<Pair<String, String>> =
        buildList {
            add("已登录" to if (detail.loggedIn) "是" else "否")
            detail.requestedQuality?.let { add("请求音质" to it) }
            detail.privilege?.let { privilege ->
                add(
                    "privilege" to listOfNotNull(
                        privilege.st?.let { "st=$it" },
                        privilege.fee?.let { "fee=$it" },
                        privilege.payed?.let { "payed=$it" },
                        privilege.pl?.let { "pl=$it" },
                        privilege.maxbr?.let { "maxbr=$it" },
                    ).joinToString(" "),
                )
            }
            detail.availability?.takeIf { it.isKnown }?.let { add("可用音质" to it.summary()) }
            if (detail.attempts.isEmpty()) {
                add("候选档位" to "无（接口未返回任何受支持音质）")
            } else {
                detail.attempts.forEach { attempt ->
                    add(attempt.level to attempt.summary())
                }
            }
        }

    private fun com.lladlam.melox.core.audio.NeteaseQualityAttempt.summary(): String = buildString {
        append("code=").append(code?.toString() ?: "-")
        append(" fee=").append(fee?.toString() ?: "-")
        payed?.let { append(" payed=").append(it) }
        append(" url=").append(if (hasUrl) "有" else "无")
        if (preview) append(" 试听")
        bitrate?.let { append(' ').append(it / 1000).append('k') }
        error?.takeIf(String::isNotBlank)?.let { append(" | ").append(it) }
    }

    private fun com.lladlam.melox.core.audio.SongAudioAvailability.summary(): String {
        val parts = buildList<String> {
            standard?.let { add("标准${it.kbps()}") }
            medium?.let { add("较高${it.kbps()}") }
            high?.let { add("高品质${it.kbps()}") }
            lossless?.let { add("无损${it.kbps()}") }
            hiResolution?.let { add("HiRes${it.kbps()}") }
            highDefinitionSurround?.let { add("高清环绕") }
            immersiveSurround?.let { add("沉浸环绕") }
            ultraClearMaster?.let { add("超清母带") }
        }
        return if (parts.isEmpty()) "无" else parts.joinToString(" · ")
    }

    private fun com.lladlam.melox.core.audio.SongAudioResource.kbps(): String =
        bitrate?.takeIf { it > 0 }?.let { " ${it / 1000}k" }.orEmpty()
}
