package com.lladlam.melox.playback

import android.content.Context
import android.util.Log
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.provider.pyncmd.PyncmdApiStore
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

internal data class PyncmdPlaybackResult(
    val url: String,
    val source: String,
    val bitrate: Int,
    /**
     * What the parsing API actually matched, not what we asked for.
     *
     * Needed so [ThirdPartyArbiter] can judge this offer on the same evidence as every other
     * channel — echoing back our own request would score a perfect match by construction.
     */
    val matchedTitle: String = "",
    val matchedArtist: String = "",
    /** Real duration derived from `Content-Length`; null when the CDN refused to report size. */
    val durationSec: Int? = null,
)

/**
 * 「这个源现在不可用」——非 2xx 或 IO 失败。抛出来是为了让上层封源后换下一个源，
 * 而不是当成「这首歌搜不到」按标题冷却。
 */
internal class SourceUnavailableException(val source: String, detail: String) :
    IOException("pyncmd source $source unavailable ($detail)")

/**
 * Resolves an unplayable track through a user-configured parsing API in the pyncmd / GD Studio
 * shape (`types=search` then `types=url`).
 *
 * This is the same "replace the greyed-out song with the same song from another service" idea the
 * UnblockNeteaseMusic ecosystem uses, kept behind the third-party consent gate. It never runs for a
 * track the official provider could already play.
 */
class PyncmdPlaybackResolver(
    context: Context,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    private val appContext = context.applicationContext

    /** Successful resolutions, keyed by the search terms plus the configured endpoint identity. */
    private val resolved = ConcurrentHashMap<String, PyncmdPlaybackResult>()

    /**
     * Failed lookups, keyed like [resolved], valued by the failure timestamp.
     *
     * ExoPlayer retries a failed data source every few seconds and each retry re-runs the whole
     * fallback chain, so without this a single unplayable track hammers the API: 2026-10-23 真机
     * 实测同一首 4 分钟内跑了 20 轮（每轮 1 次 LX + 2 次 pyncmd），而公共实例限流 50 次/5 分钟。
     */
    private val failures = ConcurrentHashMap<String, Long>()
    private val inFlight = ConcurrentHashMap<String, CompletableFuture<PyncmdPlaybackResult?>>()

    /**
     * 多源并行的线程池。按需扩缩 + 回收空闲线程（守护线程，不拖进程退出）。
     *
     * 不能用 [Executors.newFixedThreadPool]：一次解析要同时跑 7 个源，池被占满后
     * 后续请求全部排队 ⇒ 排队的就是「用户选的源」。缓存池 + `cancel(true)` 足够
     * 把僵尸 HTTP 任务打断（每个请求都有 4s socket 超时兜底）。
     */
    private val sourceExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "melox-pyncmd-source").apply { isDaemon = true }
    }

    /**
     * 「这个接口某个源彻底不可用」的黑名单，key = `$base|$source`，值 = 失败时刻。
     *
     * 2026-10-24 实测：GD 公共实例上 `source=kuwo|migu|qq|tencent` 直接 400
     * `Value of source is not supported`，`kugou` 也长期超时。多源回退每首歌都要轮一遍，
     * 没有这张表就会把 50 次/5 分钟的限流打满。硬失败（非 2xx / IO）才记名，
     * 「源可用但这首歌搜不到」只走 [failures] 的按标题冷却，不封源。
     */
    private val brokenSources = ConcurrentHashMap<String, Long>()

    /**
     * 每 5 分钟窗口的请求配额。公共实例限流 ~50 次/5 分钟，而多源回退会把**每首歌**的成本
     * 放大到 N 个源；ExoPlayer 又会每隔几秒重试一次 ⇒ 队列连续跳曲时很容易瞬间打满。
     * 配额用尽就停止连环换源，宁可少试几个源也不能触发限流。
     */
    private val budgetLock = Any()
    private var budgetWindowStartMs = 0L
    private var budgetUsed = 0

    private fun takeSearchBudget(): Boolean = synchronized(budgetLock) {
        val now = System.currentTimeMillis()
        if (now - budgetWindowStartMs >= BUDGET_WINDOW_MS) {
            budgetWindowStartMs = now
            budgetUsed = 0
        }
        if (budgetUsed >= SEARCH_BUDGET_PER_WINDOW) false else {
            budgetUsed++
            true
        }
    }

    /**
     * 时长探测专用：只发 HEAD / 单字节 Range，不需要拉完整个样本，所以用远小于常规读取的超时。
     * 由注入的 client 派生，单测里可以整套替换。
     */
    private val probeHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        httpClient.newBuilder()
            .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    fun cacheIdentity(): String {
        val base = PyncmdApiStore.baseUrl(appContext)
        val source = PyncmdApiStore.source(appContext)
        val bitrate = PyncmdApiStore.bitrate(appContext)
        return "pyncmd:$base|$source|$bitrate"
    }

    /**
     * 作废这首歌在**所有源 / 所有接口地址**下的解析结果与失败冷却。
     *
     * ⚠ pyncmd 的 [resolved] 没有 TTL —— 一条直链会被一直复用下去，而第三方 CDN 的
     * 直链带签名、几小时后必然失效。播放中拖进度条会让 ExoPlayer 重开 DataSource，
     * 上层作废 LRU 之后重跑选源链；若这里还留着旧结果，重解析会把同一条死链交回去，
     * 取流继续 EOF（用户看到「一拖就无音源、无法继续播放」）。
     * 失败冷却（2 分钟）也一起清，否则重解析连搜索都不会发。
     */
    internal fun invalidate(request: CrossProviderFallbackRequest) {
        val title = normalize(request.title.trim())
        val artist = normalize(primaryArtist(request.artist.trim()))
        if (title.isBlank() || artist.isBlank()) return
        val needle = "|$title|$artist|"
        val droppedResolved = resolved.keys.removeIf { it.contains(needle) }
        val droppedFailure = failures.keys.removeIf { it.contains(needle) }
        if (droppedResolved || droppedFailure) {
            Log.i(
                TAG,
                "pyncmd invalidated title=${request.title.take(40)} resolved=$droppedResolved failure=$droppedFailure",
            )
        }
    }

    internal fun resolve(request: CrossProviderFallbackRequest): PyncmdPlaybackResult? {
        val title = request.title.trim()
        val artist = request.artist.trim()
        if (title.isBlank() || artist.isBlank()) {
            Log.i(TAG, "pyncmd skip song=${request.songId}: missing metadata")
            return null
        }
        val base = PyncmdApiStore.baseUrl(appContext)
        val ceiling = PyncmdApiStore.bitrate(appContext)
        // 多源回退：用户选的源排第一，之后按 SOURCE_FALLBACK_ORDER 依次补位
        // （周杰伦已从网易云下架、GD 公共实例的其他源又全不支持 ⇒ 单源永远找不到歌）。
        // 硬失败的源记进 [brokenSources] 跳过。
        val ordered = sourceOrder(PyncmdApiStore.source(appContext))
        // ── 多源并行（2026-10-24）────────────────────────────────────────────
        // 之前是**串行**回退：第 1 个源 4s 超时才轮到第 2 个，第 3 个根本轮不到。
        // 协调器整体只有 5s 预算（DEADLINE_MS），串行 7 源 × 4s = 28s，
        // 慢源（GD types=url 实测 20s+ 挂死）直接把用户选的源拖成「超时」。
        // 并行后所有可用源的等待重叠：墙钟 ≈ 最快的那个成功源（实测 migu ~300ms）。
        // 成功即 cancel 掉其他 Future，避免白打请求。
        val startedAtNanos = System.nanoTime()
        val deadlineNanos = startedAtNanos + TimeUnit.MILLISECONDS.toNanos(TOTAL_BUDGET_MS)
        val pending = ArrayList<Pair<String, Future<PyncmdPlaybackResult?>>>(ordered.size)
        var budgetExhausted = false
        for (source in ordered) {
            val brokenAt = brokenSources["$base|$source"]
            if (brokenAt != null && System.currentTimeMillis() - brokenAt < SOURCE_COOLDOWN_MS) continue
            if (!takeSearchBudget()) {
                Log.w(TAG, "pyncmd search budget exhausted title=${title.take(40)}")
                budgetExhausted = true
                break
            }
            pending += source to sourceExecutor.submit(Callable {
                try {
                    resolveSingleSource(base, source, ceiling, title, artist, request)
                } catch (_: SourceUnavailableException) {
                    null
                }
            })
        }
        // 收集：轮询到点为止，谁先成功取谁；到点带着已找到的结果返回，慢源留给下次。
        while (pending.isNotEmpty() && System.nanoTime() < deadlineNanos) {
            var progress = false
            val survivors = ArrayList<Pair<String, Future<PyncmdPlaybackResult?>>>(pending.size)
            for ((source, future) in pending) {
                if (future.isDone) {
                    val result = try {
                        future.get()
                    } catch (error: SourceUnavailableException) {
                        Log.w(TAG, "pyncmd source down source=$source detail=${error.message.orEmpty()}")
                        brokenSources["$base|$source"] = System.currentTimeMillis()
                        null
                    } catch (error: Exception) {
                        Log.w(TAG, "pyncmd source failed source=$source detail=${error.message.orEmpty()}")
                        null
                    }
                    if (result != null) {
                        pending.forEach { (_, other) -> other.cancel(true) }
                        return result
                    }
                    continue
                }
                progress = true
                survivors += source to future
            }
            if (!progress) break
            Thread.sleep(40L)
        }
        pending.forEach { (_, future) -> future.cancel(true) }
        if (pending.isNotEmpty()) {
        }
        return null
    }

    private fun resolveSingleSource(
        base: String,
        source: String,
        ceiling: Int,
        title: String,
        artist: String,
        request: CrossProviderFallbackRequest,
    ): PyncmdPlaybackResult? {
        // ⚠ key 必须含 base 与 source：换接口地址或换源后旧的成败缓存都要失效，
        // 否则用户改了配置仍拿到旧结论。
        val key = "$base|$source|${normalize(title)}|${normalize(primaryArtist(artist))}|$ceiling"
        resolved[key]?.let { return it }
        val recentFailure = failures[key]
        if (recentFailure != null && System.currentTimeMillis() - recentFailure < FAILURE_COOLDOWN_MS) {
            Log.i(TAG, "pyncmd cooled down source=$source title=${title.take(40)}")
            return null
        }

        val pending = CompletableFuture<PyncmdPlaybackResult?>()
        val existing = inFlight.putIfAbsent(key, pending)
        if (existing != null) {
            return runCatching { existing.get(CALL_TIMEOUT_SECONDS * 2L, TimeUnit.SECONDS) }.getOrNull()
        }
        return try {
            val result = resolveUncached(base, source, ceiling, title, artist, request.songId, request.durationMs)
            if (result != null) {
                resolved[key] = result
                failures.remove(key)
            } else {
                failures[key] = System.currentTimeMillis()
            }
            pending.complete(result)
            result
        } catch (error: Throwable) {
            // 源整体不可用（400/超时）不该按标题进冷却，交给上层换源。
            if (error is SourceUnavailableException) {
                inFlight.remove(key, pending)
                throw error
            }
            failures[key] = System.currentTimeMillis()
            pending.completeExceptionally(error)
            null
        } finally {
            inFlight.remove(key, pending)
        }
    }

    /**
     * @param expectedDurationMs 官方那首歌的时长。解析接口的搜索结果里没有任何时长字段，
     *   有了它才能在取到链接后反算真实时长做二次校验。
     */
    internal fun resolveUncached(
        base: String,
        source: String,
        ceiling: Int,
        title: String,
        artist: String,
        songId: Long,
        expectedDurationMs: Long?,
    ): PyncmdPlaybackResult? {
        val candidates = search(base, source, title, artist)
        if (candidates.isEmpty()) {
            Log.i(TAG, "pyncmd no match song=$songId source=$source title=${title.take(40)}")
            return null
        }
        Log.i(TAG, "pyncmd matched song=$songId source=$source candidates=${candidates.size}")
        for (bitrate in bitrateLadder(ceiling)) {
            for (candidate in candidates) {
                val url = fetchUrl(base, source, candidate.id, bitrate) ?: continue
                // ── 时长闸（2026-10-24 用户反馈「时长都不对」）────────────────────
                // 标题全等挡不住「同一首标题的不同录音」：接口里大量结果是 40 秒片段、
                // 现场版、重新编曲版，歌名歌手一字不差却差几十秒甚至几分钟。
                // 取到直链后用 Content-Length 反算真实时长，跟官方原曲对不上就换下一个候选。
                val actualMs = if (expectedDurationMs != null && expectedDurationMs > 0L) {
                    probeAudioLengthBytes(url)?.let { mediaDurationMs(it, bitrate) }
                } else {
                    null
                }
                if (actualMs != null && !isDurationPlausible(actualMs, expectedDurationMs!!, bitrate)) {
                    Log.w(
                        TAG,
                        "pyncmd duration rejected song=$songId id=${candidate.id} br=$bitrate " +
                            "actual=${actualMs}ms expected=${expectedDurationMs}ms name=${candidate.name.take(40)}",
                    )
                    continue
                }
                if (actualMs == null && expectedDurationMs != null) {
                    Log.i(TAG, "pyncmd duration unverified song=$songId id=${candidate.id} br=$bitrate")
                }
                Log.i(
                    TAG,
                    "pyncmd resolved song=$songId source=$source id=${candidate.id} br=$bitrate " +
                        "durationMs=$actualMs name=${candidate.name.take(40)}",
                )
                return PyncmdPlaybackResult(
                    url = url,
                    source = source,
                    bitrate = bitrate,
                    matchedTitle = candidate.name,
                    matchedArtist = candidate.artists.firstOrNull().orEmpty(),
                    durationSec = actualMs?.takeIf { it > 0 }?.div(1000L)?.toInt(),
                )
            }
        }
        Log.i(TAG, "pyncmd no url song=$songId source=$source candidates=${candidates.size}")
        return null
    }

    /**
     * 真实音频字节数：先 HEAD 取 `Content-Length`，不支持 HEAD 的 CDN 再退到
     * `Range: bytes=0-0` 从 `Content-Range` 里读总数。都拿不到返回 null（调用方放行）。
     */
    private fun probeAudioLengthBytes(url: String): Long? = headLength(url) ?: rangedLength(url)

    private fun headLength(url: String): Long? {
        val response = runCatching {
            probeHttpClient.newCall(
                Request.Builder().url(url).head().header("User-Agent", USER_AGENT).build(),
            ).execute()
        }.getOrNull() ?: return null
        return response.use {
            if (!it.isSuccessful) return@use null
            it.header("Content-Length")?.toLongOrNull()?.takeIf { length -> length > 0 }
        }
    }

    private fun rangedLength(url: String): Long? {
        val response = runCatching {
            probeHttpClient.newCall(
                Request.Builder().url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Range", "bytes=0-0")
                    .build(),
            ).execute()
        }.getOrNull() ?: return null
        return response.use {
            if (!it.isSuccessful) return@use null
            it.header("Content-Range")?.substringAfterLast('/', "")?.toLongOrNull()
                ?.takeIf { total -> total > 0 }
                ?: it.header("Content-Length")?.toLongOrNull()?.takeIf { length -> length > 0 }
        }
    }

    private fun search(base: String, source: String, title: String, artist: String): List<Candidate> {
        val keyword = "$title $artist"
        val url = buildString {
            append(base)
            append(if (base.contains('?')) '&' else '?')
            append("types=search&source=").append(source)
            append("&name=").append(encode(keyword))
            append("&count=").append(SEARCH_COUNT)
            append("&pages=1")
        }
        val body = getOrThrow(url, source)
        val array = runCatching { JSONArray(body) }.getOrNull() ?: runCatching {
            JSONObject(body).optJSONArray("data") ?: JSONObject(body).optJSONArray("songs")
        }.getOrNull() ?: return emptyList()
        val primary = normalize(primaryArtist(artist))
        val wanted = normalize(title)
        return (0 until array.length()).asSequence()
            .mapNotNull { index -> array.optJSONObject(index)?.toCandidateOrNull() }
            .filter { candidate ->
                isAcceptableMatch(candidate.name, candidate.artists, wanted, primary)
            }
            .take(MAX_CANDIDATES)
            .toList()
    }

    /** Returns the bitrate the API actually served, or null when it refused this quality. */
    private fun fetchUrl(base: String, source: String, id: String, bitrate: Int): String? {
        val url = buildString {
            append(base)
            append(if (base.contains('?')) '&' else '?')
            append("types=url&source=").append(source)
            append("&id=").append(id)
            append("&br=").append(bitrate)
        }
        val body = get(url) ?: return null
        val json = runCatching { JSONObject(body) }.getOrNull()
        val candidate = when {
            json != null -> json.optString("url").takeIf { it.startsWith("http://") || it.startsWith("https://") }
            body.trimStart().startsWith("http") -> body.trim().lines().firstOrNull()
                ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            else -> null
        }
        return candidate
    }

    private fun requestFor(url: String): Request = Request.Builder()
        .url(url)
        .header("User-Agent", USER_AGENT)
        .header("Referer", "https://music.gdstudio.xyz/")
        .build()

    private fun get(url: String): String? = try {
        httpClient.newCall(requestFor(url)).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "pyncmd http ${response.code}")
                return null
            }
            response.body.string()
        }
    } catch (error: IOException) {
        Log.w(TAG, "pyncmd request failed: ${error.javaClass.simpleName}")
        null
    }

    /**
     * 给搜索用的严格版本：除了 2xx 以外的结果、以及 IO 失败，都算「这个源现在不可用」，
     * 抛给 [resolve] 去封源（[brokenSources]）并换下一个源。
     * 「源是通的、只是没有这首歌」不会走到这里。
     */
    private fun getOrThrow(url: String, source: String): String = try {
        httpClient.newCall(requestFor(url)).execute().use { response ->
            if (!response.isSuccessful) throw SourceUnavailableException(source, "http ${response.code}")
            response.body.string()
        }
    } catch (error: IOException) {
        if (error is SourceUnavailableException) throw error
        throw SourceUnavailableException(source, error.javaClass.simpleName)
    }

    private fun JSONObject.toCandidateOrNull(): Candidate? {
        val id = optString("id").ifBlank { optString("url_id") }.ifBlank { return null }
        val name = optString("name").ifBlank { return null }
        val artists = mutableListOf<String>()
        val artistArray: JSONArray? = optJSONArray("artist")
        if (artistArray != null) {
            for (index in 0 until artistArray.length()) {
                artistArray.optString(index).takeIf(String::isNotBlank)?.let(artists::add)
            }
        }
        optString("artist").takeIf(String::isNotBlank)?.let(artists::add)
        return Candidate(id = id, name = name, artists = artists)
    }

    private data class Candidate(val id: String, val name: String, val artists: List<String>)

    companion object {
        private const val TAG = "MeloXPyncmd"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
        private const val CALL_TIMEOUT_SECONDS = 4L
        private const val PROBE_TIMEOUT_SECONDS = 5L
        /**
         * 多源回退的总预算。
         *
         * 实测公共实例上 `types=url` 端点会 20s+ 不返回、部分源直接 400。串行试满 7 个源
         * 会把协调器的 5s 全吃掉，而 B 站往往早就出结果了 —— 用户感受到的就是「多等两秒」。
         * 2.5s 足够覆盖 2~3 个正常源的往返；剩下的留给下一次（[brokenSources] 会把硬失败
         * 的源封 15 分钟，下一轮不会再试）。
         */
        private const val TOTAL_BUDGET_MS = 2500L
        private const val SEARCH_COUNT = 10
        private const val MAX_CANDIDATES = 5

        /**
         * 换源次序。用户自己选的源永远排第一，之后按这张表补位。
         *
         * 顺序依据：咪咕/酷狗/酷我这几个是 UnblockNeteaseMusic 生态里实际能出链接的主力，
         * 用户也在 2026-10-23 明确要求把咪咕、B站排前面；netease 放最后是因为
         * 它既是默认值又最容易整源缺失曲库（周杰伦已下架）。
         */
        private val SOURCE_FALLBACK_ORDER = listOf("migu", "kugou", "kuwo", "bilibili", "tencent", "joox", "netease")

        /** 单个源被判定不可用后的封禁时长。取 15 分钟：够长挡住重复探测，又不至于永久失效。 */
        private const val SOURCE_COOLDOWN_MS = 15 * 60_000L

        /** 见 [takeSearchBudget]：搜索类请求的 5 分钟窗口配额。 */
        private const val BUDGET_WINDOW_MS = 5 * 60_000L
        private const val SEARCH_BUDGET_PER_WINDOW = 24

        /**
         * 失败冷却。ExoPlayer 对解析失败会每隔几秒重试一次，没有冷却就会把限流打爆。
         * 取 2 分钟：长到足以覆盖连续重试，短到不至于让用户改设置后等太久。
         */
        private const val FAILURE_COOLDOWN_MS = 120_000L

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        /**
         * Requested ceiling first, then step down so a 128k-only song still plays.
         * At most three rungs: the public API rate-limits to ~50 requests per 5 minutes.
         * A ceiling below the API's lowest rung still yields that rung instead of giving up.
         */
        /**
         * 由字节数反算时长（毫秒）。CBR 有损精确到秒级：
         * `时长(ms) = 字节数 × 8 / 码率(kbps)`（kbps 已经是 1000 bit/s，单位刚好约掉一千倍）。
         * 无损档用标称值估算，误差更大，所以下面给它的容差也更宽。
         */
        fun mediaDurationMs(contentLengthBytes: Long, bitrateKbps: Int): Long =
            if (bitrateKbps <= 0) 0L else contentLengthBytes * 8L / bitrateKbps

        /**
         * 时长闸。挡的是「歌名歌手一字不差、录音却是另一版」：40 秒片段、现场版、重制版。
         * 容差取两者较大值，短歌不至于被几帧误差打掉；无损档另给 18% 的估算误差。
         */
        fun isDurationPlausible(actualMs: Long, expectedMs: Long, bitrateKbps: Int): Boolean {
            if (expectedMs <= 0L || actualMs <= 0L) return true
            val ratio = if (bitrateKbps >= 740) 0.18 else 0.10
            val allowed = maxOf(3_000L, (expectedMs * ratio).toLong())
            return kotlin.math.abs(actualMs - expectedMs) <= allowed
        }

        fun sourceOrder(primarySource: String): List<String> {
            val primary = primarySource.trim().lowercase(Locale.ROOT).ifBlank { PyncmdApiStore.DefaultSource }
            return (listOf(primary) + SOURCE_FALLBACK_ORDER)
                .filter { it.isNotBlank() }
                .distinct()
                .filter { it in PyncmdApiStore.AvailableSources || it == primary }
        }

        fun bitrateLadder(ceiling: Int): List<Int> {
            val within = PyncmdApiStore.AvailableBitrates
                .filter { it <= ceiling }
                .sortedDescending()
                .take(3)
            return within.ifEmpty { listOf(PyncmdApiStore.AvailableBitrates.min()) }
        }

        fun primaryArtist(value: String): String =
            value.split(Regex("\\s*(?:/|、|，|,|&)\\s*")).firstOrNull { it.isNotBlank() }?.trim().orEmpty()

        /**
         * Strict match used to pick a replacement. The API returns no duration, so the title and
         * the primary artist are the only discriminators left.
         *
         * ⚠ 2026-10-23 真机实测：该接口的 netease 源里大量歌曲**只有上传者发的「XX版」**
         * （原版因版权不在源里），例如请求「红尘客栈」只返回
         * `红尘客栈·特别版(红尘客栈风似刀骤雨落宿命敲)`、请求「稻香」只返回 `稻香(治愈版)`。
         * 早先用 `name.startsWith(wanted)` 做前缀匹配，把这些全放过去了 ⇒ 用户听到的是
         * 另一版录音，UI 却显示原曲名。因此这里要求**归一化后全等**，宁可匹配不上也不播错歌。
         *
         * @param wantedTitle normalized requested title
         * @param primaryArtist normalized requested primary artist
         */
        fun isAcceptableMatch(
            candidateName: String,
            candidateArtists: List<String>,
            wantedTitle: String,
            primaryArtist: String,
        ): Boolean {
            if (wantedTitle.isEmpty() || primaryArtist.isEmpty()) return false
            val name = normalize(candidateName)
            if (name != wantedTitle) return false
            // 用户点的本身就是 Live/伴奏版时，不因为变体标记而拒绝
            if (isVariantLabel(candidateName) && !isVariantLabel(wantedTitle)) return false
            return candidateArtists.any { artistName ->
                val normalized = normalize(artistName)
                normalized.isNotEmpty() && (normalized == primaryArtist || normalized.contains(primaryArtist))
            }
        }

        /**
         * Reject the labels that turn an original into a different recording. The API returns no
         * duration, so the title is the only discriminator left.
         *
         * 2026-10-23 实测该接口 netease 源的高频变体后缀，按观测补齐；宁可漏匹配也不播错版本。
         */
        fun isVariantLabel(name: String): Boolean {
            val lower = name.lowercase(Locale.ROOT)
            return VARIANT_MARKERS.any { lower.contains(it) }
        }

        private val VARIANT_MARKERS = listOf(
            "live", "翻唱", "cover", "伴奏", "inst", "instrumental", "remix", "demo",
            "试听", "preview", "片段", "剪辑", "变速", "降调", "升调", "dj", "串烧",
            "深情版", "治愈版", "正式版", "特别版", "完整版", "官方版", "录音室版",
            "钢琴版", "女声版", "男声版", "吉他版", "弦乐版", "交响版", "清唱版",
            "慢速版", "加速版", "现场版", "对唱版", "合唱版", "混音版", "弹鼓版",
            "40秒", "30秒", "60秒", "1分钟", "beat", "acoustic", "unplugged",
        )

        fun normalize(value: String): String = value
            .lowercase(Locale.ROOT)
            .replace(Regex("[\\s\\p{Punct}·•，。！？、（）()\\[\\]【】]"), "")
    }
}

private fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

/** Maps the bitrate a parsing API reported onto the tier the UI shows. */
internal fun Int.toAudioQualityTier(): AudioQualityTier = when {
    this >= 740 -> AudioQualityTier.Lossless
    this >= 320 -> AudioQualityTier.High
    this >= 192 -> AudioQualityTier.Standard
    else -> AudioQualityTier.Standard
}
