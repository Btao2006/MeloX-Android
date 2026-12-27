package com.lladlam.melox.playback

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Resolves an unplayable track through Bilibili's search + playurl APIs.
 *
 * Bilibili turned out to be the strongest free replacement source available (2026-10-24): it still
 * carries tracks that have been pulled from Netease (Jay Chou being the obvious one), it needs
 * **no login and no user-configured endpoint**, and unlike the pyncmd/GD public instance its
 * `playurl` endpoint actually answers. The cost is the WBI signature — every request must be
 * signed — which turns the lookup into three chained calls:
 *
 * ```
 * nav            -> wbi_img keys -> mixin key (cached 6h)
 * search/type    -> captioned results carrying an m:ss duration
 * view           -> cid for the chosen bvid
 * player/playurl -> dash.audio[], pick the highest bandwidth stream
 * ```
 *
 * The search duration is the lever that makes this layer accurate: it lets us reject 40-second
 * clips, live takes and derivative edits **before spending a request on them**.
 *
 * This layer deliberately does not pick a winner. It hands several scored offers to
 * [ThirdPartyArbiter] so that Bilibili competes with the other channels on equal terms.
 */
class BilibiliPlaybackResolver(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    private data class SearchHit(
        val bvid: String,
        val title: String,
        val author: String,
        val durationSec: Int?,
        /**
         * 平台标注的 tag（`音乐现场,LIVE,日语现场`）。
         *
         * ⚠ 2026-10-27《チョコレイト・ディスコ》事故的关键证据就在这一栏：现场版
         * BV1WD6DBQEoJ 的标题与录音室原版一字不差、时长只差 5.7%，只有 tag 明说了
         * `音乐现场` / `LIVE`。不读它，[ThirdPartyArbiter] 就只能靠猜。
         */
        val tags: String,
    )

    /** Successful resolutions, with a wall-clock stamp so CDN-signed URLs can expire. */
    private val resolved = ConcurrentHashMap<String, Pair<List<ThirdPartyCandidate>, Long>>()

    /**
     * 搜索结果长缓存（key = `normalize(title)|normalize(artist)`）。
     *
     * 搜索是本通道最贵的一步（实测 0.6~1.4s），而**搜索结果本身几乎不变**：bvid、标题、
     * 上传者、时长都是以天/周计的。所以把它和「直链」分成两层：
     *   · 这里 20 分钟 —— 命中就省掉整次 search；
     *   · [resolved] 仍然 3 分钟 —— 直链带签名，必须短 TTL。
     * 只缓存**非空**结果：搜索失败/空结果不落缓存，避免把「这一秒搜不到」固化 20 分钟。
     */
    private val cachedSearches = ConcurrentHashMap<String, Pair<List<SearchHit>, Long>>()

    /** bvid → cid。视频不变则 cid 稳定，进程内可一直复用（省掉 view 接口的 200~400ms）。 */
    private val cachedCids = ConcurrentHashMap<String, Long>()

    /**
     * Failed lookups.
     *
     * ExoPlayer retries a failed data source every few seconds and each retry re-runs the whole
     * fallback chain; without this one greyed-out track would hammer Bilibili's anonymous rate
     * limit inside a minute.
     */
    private val failures = ConcurrentHashMap<String, Long>()

    @Volatile
    private var cachedMixinKey: String? = null

    @Volatile
    private var cachedMixinKeyAtMs = 0L

    /** 设备指纹：B 站匿名 API 的「护身符」，没有它受风控的接口会回 -352/-412（即空结果被静默挡掉）。 */
    @Volatile
    private var cachedBuvid3: String? = null
    private val fingerprintLock = Any()

    /** 只发 HEAD 的探活客户端，用比常规读取短得多的超时。 */
    private val probeHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        httpClient.newBuilder()
            .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private val budgetLock = Any()
    private var budgetWindowStartMs = 0L
    private var budgetUsed = 0

    private fun takeBudget(): Boolean = synchronized(budgetLock) {
        val now = System.currentTimeMillis()
        if (now - budgetWindowStartMs >= BUDGET_WINDOW_MS) {
            budgetWindowStartMs = now
            budgetUsed = 0
        }
        if (budgetUsed >= BUDGET_PER_WINDOW) false else {
            budgetUsed++
            true
        }
    }

    fun cacheIdentity(): String = "bilibili:wbi"

    /**
     * 作废这首歌的解析结果与失败冷却。
     *
     * 触发点：播放中拖进度条 ⇒ ExoPlayer 重开 DataSource ⇒ 上层解析缓存作废后重跑
     * 选源链。若这里的 [resolved] 还留着那条已死的 CDN 直链（TTL 3 分钟），重解析会
     * 原样把它交回去 ⇒ 取流继续 EOF / 403。失败冷却（2 分钟）也必须一起清，否则连
     * 搜索都不会发出去。
     *
     * ⚠ [cachedSearches] / [cachedCids] **不清**：它们是「这首歌唱的是哪个 bvid」这类
     * 元数据，与直链是否过期无关；清了反而让本该 0.5s 的重解析又退回去做整次搜索。
     */
    internal fun invalidate(request: CrossProviderFallbackRequest) {
        val title = request.title.trim()
        val artist = request.artist.trim()
        if (title.isBlank() || artist.isBlank()) return
        val key = "${normalize(title)}|${normalize(primaryArtist(artist))}"
        val droppedResolved = resolved.remove(key) != null
        val droppedFailure = failures.remove(key) != null
        if (droppedResolved || droppedFailure) {
            Log.i(TAG, "bilibili invalidated title=${title.take(40)} resolved=$droppedResolved failure=$droppedFailure")
        }
    }

    /** Returns candidates best-first; empty when nothing acceptable was found. */
    // ⚠ internal：`CrossProviderFallbackRequest` / `ThirdPartyCandidate` 都是 internal 类型，
    //   public 方法暴露 internal 类型编译不过（Kotlin 可见性检查）。同一 module 内调用方照旧可见。
    internal fun resolve(request: CrossProviderFallbackRequest): List<ThirdPartyCandidate> {
        val title = request.title.trim()
        val artist = request.artist.trim()
        if (title.isBlank() || artist.isBlank()) {
            Log.i(TAG, "bilibili skip song=${request.songId}: missing metadata")
            return emptyList()
        }
        val wantArtist = primaryArtist(artist)
        val key = "${normalize(title)}|${normalize(wantArtist)}"

        resolved[key]?.let { (cached, atMs) ->
            if (System.currentTimeMillis() - atMs < RESULT_TTL_MS) return cached
            resolved.remove(key)
        }
        val failedAt = failures[key]
        if (failedAt != null && System.currentTimeMillis() - failedAt < FAILURE_COOLDOWN_MS) {
            Log.i(TAG, "bilibili cooled down title=${title.take(40)}")
            return emptyList()
        }
        if (!takeBudget()) {
            Log.w(TAG, "bilibili budget exhausted title=${title.take(40)}")
            return emptyList()
        }

        val result = try {
            val startedAt = System.nanoTime()
            val found = resolveUncached(key, title, wantArtist, request)
            found
        } catch (error: InterruptedIOException) {
            // 🔴 被协调器截止时间 future.cancel(true) 打断 ≠ 「这首歌找不到」。写 failures 会进
            //   2 分钟冷却，用户重试同一首直接空手 ⇒ 播放错误跳歌（10-24 14:03 风暴放大器，实测）。
            Log.i(TAG, "bilibili interrupted song=${request.songId} (deadline cancel, not poisoning)")
            return emptyList()
        } catch (error: IOException) {
            Log.w(TAG, "bilibili network failed song=${request.songId} detail=${error.message.orEmpty()}")
            emptyList()
        } catch (error: Throwable) {
            if (Thread.currentThread().isInterrupted) {
                Log.i(TAG, "bilibili interrupted song=${request.songId} (not poisoning)")
                return emptyList()
            }
            Log.w(TAG, "bilibili failed song=${request.songId} detail=${error.message.orEmpty()}")
            emptyList()
        }
        if (result.isEmpty()) {
            failures[key] = System.currentTimeMillis()
        } else {
            resolved[key] = result to System.currentTimeMillis()
            failures.remove(key)
        }
        return result
    }

    private fun resolveUncached(
        cacheKey: String,
        title: String,
        artist: String,
        request: CrossProviderFallbackRequest,
    ): List<ThirdPartyCandidate> {
        // ⚠ 不要在这里加 ensureFingerprint()：实测带 buvid3 会触发 B站风控（v_voucher），
        //   反而是裸请求能拿到 result。搜索失败的真因是「带了 cookie」，不是「没带」。
        val mixinKey = mixinKeyFromServer() ?: run {
            Log.w(TAG, "bilibili no wbi key song=${request.songId}")
            return emptyList()
        }
        val cachedHits = cachedSearches[cacheKey]?.let { (cached, atMs) ->
            if (System.currentTimeMillis() - atMs < SEARCH_TTL_MS) {
                cached
            } else {
                cachedSearches.remove(cacheKey)
                null
            }
        }
        val hits = cachedHits ?: search("$title $artist", mixinKey, request.songId.toString())
            .also { found ->
                if (found.isNotEmpty()) recordSearch(cacheKey, found)
            }
        if (hits.isEmpty()) {
            Log.i(TAG, "bilibili no match song=${request.songId} keyword=${title.take(30)}")
            return emptyList()
        }
        if (cachedHits != null) {
            Log.i(TAG, "bilibili search cached song=${request.songId} hits=${hits.size}")
        }

        // Gate on accuracy *before* touching playurl: the search payload already carries everything
        // accuracy needs (caption, uploader, duration), so a wrong hit costs no further requests.
        val provisional = hits
            .map { hit -> hit to ThirdPartyCandidate(
                sourceId = SOURCE_ID,
                sourceLabel = SOURCE_LABEL,
                url = "",
                headers = requestHeaders(),
                title = hit.title,
                artist = hit.author,
                durationSec = hit.durationSec,
                // B 站视频标题大多只写歌名，歌手不在标题/上传者里；搜索已按「歌名 歌手」约束，
                // 且时长/衍生标记闸仍能挡错录音，故不放宽歌手字面闸门。
                artistRequired = false,
                // 平台标注的 tag：现场版判据的唯一可靠来源（见 SearchHit.tags 的 KDoc）。
                context = hit.tags,
            ) }
            .map { (hit, candidate) -> Triple(hit, candidate, ThirdPartyArbiter.accuracy(candidate, request)) }
            .filter { (_, _, accuracy) -> accuracy >= MIN_ACCURACY }
            .sortedByDescending { (_, _, accuracy) -> accuracy }
        Log.i(
            TAG,
            "bilibili search song=${request.songId} total=${hits.size} accurate=${provisional.size} " +
                "expectedMs=${request.durationMs}",
        )
        if (provisional.isEmpty()) return emptyList()

        // view+playurl for every surviving hit **in parallel** with a wall-clock cap.
        //
        // ⚠ 这一层跑在 ExoPlayer 的加载线程上，耗时会直接变成用户看到的 buffering。
        //   串行跑 3 个候选 = 最多 6 次串行请求；并行 + [STREAM_DEADLINE_MS] 之后总耗时
        //   收敛到「最慢那一个」而不是「全部之和」，并且到点就停——宁可少一个备用候选，
        //   也不能让进度条多转半秒。
        val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(STREAM_DEADLINE_MS)
        val pending = provisional.take(MAX_CANDIDATES).map { (hit, candidate, _) ->
            streamExecutor.submit(Callable { hit to audioStreamFor(hit, mixinKey) })
        }
        val results = ArrayList<ThirdPartyCandidate>(MAX_CANDIDATES)
        for ((index, future) in pending.withIndex()) {
            val remaining = deadlineNanos - System.nanoTime()
            if (remaining <= 0) {
                Log.i(TAG, "bilibili deadline hit song=${request.songId} kept=${index}")
                future.cancel(true)
                continue
            }
            val pair = runCatching { future.get(remaining, TimeUnit.NANOSECONDS) }.getOrNull() ?: continue
            val (hit, stream) = pair
            if (stream == null) continue
            val bitrateKbps = (stream.bandwidth / 1000).coerceAtLeast(1)
            Log.i(
                TAG,
                "bilibili resolved song=${request.songId} bvid=${hit.bvid} br=${bitrateKbps}k " +
                    "dur=${hit.durationSec}s lossless=${stream.lossless} mirrors=${stream.urls.size} " +
                    "name=${hit.title.take(40)}",
            )
            results += candidateFor(hit).copy(
                url = stream.urls.first(),
                bitrateKbps = bitrateKbps,
                isLossless = stream.lossless,
            )
        }
        return results
    }

    /** 一条可用音轨：已探活的首选地址 + 同码率的全部镜像。 */
    private data class AudioPick(
        val urls: List<String>,
        val bandwidth: Int,
        val lossless: Boolean,
    )

    /**
     * Fetches a **liveness-checked** stream for one hit.
     *
     * ⚠ 2026-10-24 实测：`playurl` 给出的 `baseUrl` 和 `backupUrl` 会整组 403（548 字节 nginx 页），
     * 而 `playurl` 本身还能成功 —— 也就是说「拿到链接」不等于「能播」。不探活就把它交给
     * ExoPlayer，用户看到的就是卡在 0:00。所以这里按 baseUrl → backupUrl 顺序做一次轻量 HEAD，
     * 只接受 200/206（以及不支持 HEAD 的 405），全都不可用就当这个候选没有。
     */
    private fun audioStreamFor(hit: SearchHit, mixinKey: String): AudioPick? {
        val cid = cidOf(hit.bvid, mixinKey) ?: return null
        val pick = audioStream(hit.bvid, cid, mixinKey) ?: return null
        // upos 标准 CDN 已被排到最前（[isPreferredCdn]）。
        // ⚠ 2026-10-24：串行探活时一个连不上的 PCDN 镜像能吃掉整个 [STREAM_DEADLINE_MS]
        //   （风暴期实测 fan-out 每次都顶满 2.2s，叠加搜索 ~2s 直接撞穿协调器旧的 3.5s 时限）。
        //   改为一次性并发探完前 [MAX_PROBED_MIRRORS] 个镜像，按原顺序取前 2 个活的；
        //   整批有独立上限 [PROBE_BATCH_DEADLINE_MS]，到点未回的按「暂不可用」跳过（不判死）。
        val probeUrls = pick.urls.take(MAX_PROBED_MIRRORS)
        val probeFutures = probeUrls.map { url ->
            url to probeExecutor.submit(Callable { url to probePlayable(url) })
        }
        val batchDeadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PROBE_BATCH_DEADLINE_MS)
        val live = ArrayList<String>(2)
        for ((_, future) in probeFutures) {
            if (live.size >= 2) {
                future.cancel(true)
                continue
            }
            val remaining = batchDeadlineNanos - System.nanoTime()
            if (remaining <= 0) {
                future.cancel(true)
                continue
            }
            val result = runCatching { future.get(remaining, TimeUnit.NANOSECONDS) }.getOrNull() ?: continue
            if (result.second) live += result.first
        }
        if (live.isEmpty()) {
            Log.w(TAG, "bilibili all mirrors dead bvid=${hit.bvid} tried=${probeUrls.size}")
            return null
        }
        Log.i(TAG, "bilibili resolved bvid=${hit.bvid} live=${live.size}/${pick.urls.size} bw=${pick.bandwidth}")
        return pick.copy(urls = live)
    }

    /**
     * 探活：先 HEAD，被拒再退回一个「只读响应头、不读 body」的 GET。
     *
     * 之所以两步：实测有些镜像对 HEAD 回 403，但普通 GET 正常；反过来也有只允许 GET 的。
     * 不读 body 是为了不浪费流量——拿到状态码就关连接。
     */
    private fun probePlayable(url: String): Boolean =
        probeWith(url, head = true) || probeWith(url, head = false)

    private fun probeWith(url: String, head: Boolean): Boolean {
        val builder = Request.Builder().url(url)
        if (head) builder.head()
        // 探活也是打 CDN，必须用 CDN UA（移动端 UA 会 403）。
        cdnHeaders().forEach { (name, value) -> builder.header(name, value) }
        return try {
            probeHttpClient.newCall(builder.build()).execute().use { response ->
                when (response.code) {
                    // 405：某些镜像不支持 HEAD，不能据此判死。
                    in 200..299, 405 -> true
                    else -> false
                }
            }
        } catch (error: IOException) {
            // 网络抖动不能当成「这个镜像坏了」，否则会把唯一可用的地址丢掉。
            Log.w(TAG, "bilibili probe failed head=$head: ${error.javaClass.simpleName}")
            true
        }
    }

    private fun candidateFor(hit: SearchHit): ThirdPartyCandidate = ThirdPartyCandidate(
        sourceId = SOURCE_ID,
        sourceLabel = SOURCE_LABEL,
        url = "",
        // 播放也是打 CDN：必须用 CDN UA，否则 ExoPlayer 取流 403。
        headers = cdnHeaders(),
        title = hit.title,
        artist = hit.author,
        durationSec = hit.durationSec,
        // 见上方：B 站不做歌手字面闸门。
        artistRequired = false,
        context = hit.tags,
    )

    /** Warms the WBI key off the playback thread so the first fallback pays no extra round trip. */
    fun prewarm() {
        runCatching {
            streamExecutor.submit { mixinKeyFromServer() }
        }
    }

    /** API 请求头（search / view / playurl）。 */
    private fun requestHeaders(): Map<String, String> = buildMap {
        put("Referer", REFERER)
        put("User-Agent", USER_AGENT)
        // ⚠ 2026-10-24 真机实测反转：带上 finger/spi 的 buvid3（或 buvid3+buvid4）会让
        //   wbi/search 直接回 `{"data":{"v_voucher":...}}`（风控挑战，无 result）；
        //   不带任何 cookie 反而稳定返回 `numResults=1000, result[...]`。
        //   ⇒ 匿名裸请求才是这台设备/IP 的正确姿势，切勿再补 buvid3。
    }

    /**
     * ⚠ **CDN 专用**请求头（探活 + 交给 ExoPlayer 播放）。
     *
     * 2026-10-24 实测铁证：**同一个** CDN 直链，带移动端 UA 回 **403**，带 `Mozilla/5.0`
     * 回 **200/206**。B站 CDN 会按 UA 做风控 —— `search/view/playurl` 能过 == 音频能下。
     * 所以播放侧必须和 API 侧用不同的 UA，否则「搜得到、探活全死、卡 0:00」。
     */
    private fun cdnHeaders(): Map<String, String> = mapOf(
        "Referer" to REFERER,
        "User-Agent" to CDN_USER_AGENT,
    )

    /**
     * ⚠ 已停用（2026-10-24 真机实测反转）：本机/IP 上带 `buvid3`（或 buvid3+buvid4）反而让
     * wbi/search 回 `v_voucher`（风控挑战、无 result），**不带 cookie 才正常返回结果**。
     * 保留此函数仅作记录；不要重新接回请求头，除非换设备/IP 后重新实测确认。
     */
    @Suppress("unused")
    private fun ensureFingerprint(): String? {
        cachedBuvid3?.let { return it }
        return synchronized(fingerprintLock) {
            cachedBuvid3?.let { return it }
            val body = runCatching {
                httpClient.newCall(
                    Request.Builder().url(FINGERPRINT_URL)
                        .header("User-Agent", USER_AGENT)
                        .header("Referer", REFERER)
                        .build(),
                ).execute().use { if (it.isSuccessful) it.body.string() else null }
            }.getOrNull() ?: return null
            val b3 = runCatching { JSONObject(body) }.getOrNull()
                ?.optJSONObject("data")?.optString("b_3").orEmpty()
                .takeIf { it.isNotBlank() }
            b3?.also {
                cachedBuvid3 = it
                Log.i(TAG, "bilibili fingerprint ok")
            } ?: Log.w(TAG, "bilibili fingerprint failed")
            cachedBuvid3
        }
    }

    private fun mixinKeyFromServer(): String? {
        val now = System.currentTimeMillis()
        cachedMixinKey?.let { if (now - cachedMixinKeyAtMs < MIXIN_KEY_TTL_MS) return it }
        val body = get(NAV_URL) ?: return null
        val payload = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val wbi = payload.optJSONObject("data")?.optJSONObject("wbi_img") ?: return null
        val key = mixinKey(wbi.optString("img_url"), wbi.optString("sub_url")) ?: return null
        cachedMixinKey = key
        cachedMixinKeyAtMs = now
        return key
    }

    private fun search(keyword: String, mixinKey: String, songId: String? = null): List<SearchHit> {
        val query = wbiSign(
            mapOf("search_type" to "video", "keyword" to keyword, "page" to "1"),
            mixinKey,
        )
        val body = get("$SEARCH_URL?$query")
        Log.i(
            TAG,
            "bilibili search resp song=$songId cookie=${if (cachedBuvid3 != null) "yes" else "NO"} " +
                "body=${body?.take(260) ?: "null"}",
        )
        if (body == null) return emptyList()
        val result = runCatching {
            JSONObject(body).optJSONObject("data")?.optJSONArray("result")
        }.getOrNull() ?: return emptyList()
        val hits = ArrayList<SearchHit>(result.length())
        for (i in 0 until result.length()) {
            val item = result.optJSONObject(i) ?: continue
            val bvid = item.optString("bvid")
            if (bvid.isBlank()) continue
            hits += SearchHit(
                bvid = bvid,
                // B站 search 的 title 带高亮标签（如 `<em class="keyword">晴天</em>`），
                // 不剥离会污染 accuracy 的包含/装饰判据，也可能漏到 UI 上。
                title = stripHtml(item.optString("title")),
                author = item.optString("author"),
                durationSec = parseClockDuration(item.optString("duration")),
                tags = item.optString("tag"),
            )
        }
        return hits
    }

    /**
     * bvid → cid，带进程内缓存。
     *
     * `view` 接口每次要 200~400ms，而 cid 是视频的固有属性（不会变）。同一首歌的**重解析**
     * （直链过期 / 拖动进度条触发的重开 / 切回上一首）不必再问一遍。
     */
    private fun cidOf(bvid: String, mixinKey: String): Long? =
        cachedCids[bvid] ?: fetchCid(bvid, mixinKey)?.also { cid ->
            if (cachedCids.size >= MAX_CACHED_CIDS) cachedCids.clear()
            cachedCids[bvid] = cid
        }

    /** 记一条搜索结果，并顺手把过期项清掉（进程可能连续听几小时）。 */
    private fun recordSearch(key: String, hits: List<SearchHit>) {
        val now = System.currentTimeMillis()
        if (cachedSearches.size >= MAX_CACHED_SEARCHES) {
            cachedSearches.entries.removeIf { now - it.value.second >= SEARCH_TTL_MS }
        }
        cachedSearches[key] = hits to now
    }

    private fun fetchCid(bvid: String, mixinKey: String): Long? {
        val query = wbiSign(mapOf("bvid" to bvid), mixinKey)
        val body = get("$VIEW_URL?$query") ?: return null
        return runCatching {
            JSONObject(body).optJSONObject("data")?.optLong("cid")
        }.getOrNull()?.takeIf { it > 0 }
    }

    /** 最高档音轨的地址族（baseUrl 在前，backupUrl 依次在后）。 */
    private fun audioStream(bvid: String, cid: Long, mixinKey: String): AudioPick? {
        val query = wbiSign(
            mapOf(
                "bvid" to bvid,
                "cid" to cid.toString(),
                "fnval" to "16",
                "fnver" to "0",
                "fourk" to "0",
                // B 站校验项：playurl 必须带 web_location，否则即使签名正确也回 -412。
                "web_location" to "1315873",
            ),
            mixinKey,
        )
        val body = get("$PLAY_URL?$query") ?: return null
        val payload = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (payload.optInt("code", 0) != 0) {
            Log.w(TAG, "bilibili playurl rejected bvid=$bvid code=${payload.optInt("code")}")
            return null
        }
        val audio = payload.optJSONObject("data")?.optJSONObject("dash")?.optJSONArray("audio")
            ?: return null
        // ⚠ 2026-10-24 实测：只取「最高码率那一轨」的 baseUrl+backupUrl 会整组踩雷 —— playurl 常把
        //   baseUrl 指到 PCDN（mcdn:8082 / mountaintoys:4483），这些节点在部分网络下 404/000 不可达，
        //   而同一响应里**其他音轨**的 upos 标准 CDN（*.bilivideo.com:443）稳定 200。
        //   ⇒ 汇总「所有音轨的所有镜像」，按 upos 优先 + 码率降序排好，交给探活去挑可用的。
        val entries = ArrayList<Triple<String, Int, Boolean>>() // url, bandwidth, lossless
        var maxBandwidth = 0
        var anyLossless = false
        for (i in 0 until audio.length()) {
            val stream = audio.optJSONObject(i) ?: continue
            val base = stream.optString("baseUrl").takeIf { it.isNotBlank() } ?: continue
            val bandwidth = stream.optInt("bandwidth", 0)
            val lossless = LOSSLESS_CODECS.any { it in stream.optString("codecs").lowercase(Locale.US) }
            if (bandwidth > maxBandwidth) maxBandwidth = bandwidth
            if (lossless) anyLossless = true
            entries += Triple(base, bandwidth, lossless)
            val backups = stream.optJSONArray("backupUrl")
            if (backups != null) {
                for (j in 0 until backups.length()) {
                    backups.optString(j).takeIf { it.isNotBlank() }?.let {
                        entries += Triple(it, bandwidth, lossless)
                    }
                }
            }
        }
        if (entries.isEmpty()) return null
        // 先按码率降序（高音质优先），再**稳定地**把 upos 标准 CDN 提到最前。
        val ordered = entries
            .sortedByDescending { it.second }
            .sortedByDescending { isPreferredCdn(it.first) }
            .map { it.first }
            .distinct()
        return AudioPick(urls = ordered, bandwidth = maxBandwidth, lossless = anyLossless)
    }

    /**
     * 实测可达性：`upos-*.bilivideo.com`（443）稳定 200，而 PCDN（`mcdn...:8082` /
     * `...edge.mountaintoys.cn:4483`）在部分网络下 404/000。只用于**排序**，不排除 PCDN
     * （换网络后 PCDN 也可能最快，仍留作后备）。
     */
    private fun isPreferredCdn(url: String): Boolean =
        url.contains("upos-") || url.contains(".bilivideo.com/")

    private fun get(url: String): String? = try {
        val builder = Request.Builder().url(url)
        requestHeaders().forEach { (name, value) -> builder.header(name, value) }
        httpClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "bilibili http ${response.code} url=${url.take(80)}")
                return@use null
            }
            response.body.string()
        }
    } catch (error: IOException) {
        Log.w(TAG, "bilibili request failed: ${error.javaClass.simpleName}")
        null
    }

    companion object {
        internal const val SOURCE_ID = "bilibili"
        internal const val SOURCE_LABEL = "哔哩哔哩"

        private const val TAG = "MeloXBilibili"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
        /**
         * ⚠ CDN 专用 UA。实测同一 CDN 直链：移动端 UA → 403，`Mozilla/5.0` → 200/206。
         * 别把它和 [USER_AGENT] 合并，两者用途不同（API 请求 vs 音频 CDN 下载）。
         */
        private const val CDN_USER_AGENT = "Mozilla/5.0"
        private const val REFERER = "https://www.bilibili.com/"
        private const val NAV_URL = "https://api.bilibili.com/x/web-interface/nav"
        private const val FINGERPRINT_URL = "https://api.bilibili.com/x/frontend/finger/spi"
        private const val SEARCH_URL = "https://api.bilibili.com/x/web-interface/wbi/search/type"
        private const val VIEW_URL = "https://api.bilibili.com/x/web-interface/wbi/view"
        private const val PLAY_URL = "https://api.bilibili.com/x/player/wbi/playurl"

        private const val CALL_TIMEOUT_SECONDS = 8L
        private const val PROBE_TIMEOUT_SECONDS = 3L
        private const val FAILURE_COOLDOWN_MS = 2 * 60_000L
        private const val MIXIN_KEY_TTL_MS = 6 * 60 * 60_000L
        /**
         * 缓存时长。
         *
         * ⚠ 2026-10-24 实测：B 站直链的有效期远短于 20 分钟 —— 同一组 `baseUrl`/`backupUrl`
         * 在几分钟后整组 403。缓存久了就会把死链交给播放器，表现是「卡在 0:00 无法播放」。
         */
        private const val RESULT_TTL_MS = 3 * 60_000L
        /**
         * 搜索结果缓存时长。
         *
         * 与 [RESULT_TTL_MS] 分成两层：直链必须短（几分钟就 403），但「这首歌在 B 站对应哪个
         * bvid / 多长 / 谁上传」几乎不变。命中就省掉整次 search（实测 0.6~1.4s），
         * 对「同一首重解析」「切回上一首」「拖进度条触发的重开」都直接生效。
         */
        private const val SEARCH_TTL_MS = 20 * 60_000L
        /** 搜索结果 / cid 的进程内上限：够覆盖一整场连续收听，又不至于长会话无限增长。 */
        private const val MAX_CACHED_SEARCHES = 128
        private const val MAX_CACHED_CIDS = 256
        private const val MAX_CANDIDATES = 3
        private const val MIN_ACCURACY = ThirdPartyArbiter.MIN_ACCURACY
        /** Wall-clock cap for the whole view+playurl fan-out（含探活）。 */
        private const val STREAM_DEADLINE_MS = 2200L
        /** 每个候选最多探几个镜像。upos 排在前面，正常情况下探 1~2 个就命中。 */
        private const val MAX_PROBED_MIRRORS = 4
        /**
         * 并行探活整批的上限。HEAD 并发发出，upos 通常 100~400ms 就回；
         * 1.2s 足够覆盖慢镜像，又把 fan-out 牢牢压在 [STREAM_DEADLINE_MS] 之内。
         */
        private const val PROBE_BATCH_DEADLINE_MS = 1200L
        private const val BUDGET_WINDOW_MS = 5 * 60_000L
        private const val BUDGET_PER_WINDOW = 40

        /**
         * Shared fan-out pool. Daemon threads: this leaks nothing past the process, and reusing one
         * pool avoids paying thread start-up on every unplayable track.
         */
        private val streamExecutor: ExecutorService by lazy {
            Executors.newFixedThreadPool(MAX_CANDIDATES) { runnable ->
                Thread(runnable, "melox-bili-stream").apply { isDaemon = true }
            }
        }
        /**
         * 探活专用池。⚠ 不能复用 [streamExecutor]：扇出任务（audioStreamFor）会占满它的
         * 固定线程再提交探活并等待 ⇒ 自己人等自己人，死锁。
         */
        private val probeExecutor: ExecutorService by lazy {
            Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "melox-bili-probe").apply { isDaemon = true }
            }
        }
        private val LOSSLESS_CODECS = arrayOf("flac", "pcm", "dolby", "dts")

        /** Bilibili's published mixin key index table. */
        private val MIXIN_TAB = intArrayOf(
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49,
            33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40, 61,
            26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36,
            20, 34, 44, 52,
        )

        /**
         * Scrambles `img_key + sub_key` into the 32-character mixin key.
         *
         * Bilibili hands out two PNG URLs whose file names are the raw halves.
         */
        internal fun mixinKey(imgUrl: String, subUrl: String): String? {
            val raw = keyPart(imgUrl) + keyPart(subUrl)
            if (raw.length < 64) return null
            return String(CharArray(64) { raw[MIXIN_TAB[it]] }, 0, 32)
        }

        private fun keyPart(url: String): String =
            url.substringBefore('?').substringAfterLast('/').substringBefore('.')

        /**
         * WBI request signature.
         *
         * Add `wts`, strip `!'()*` from every value, sort by key, form-encode with `%20`
         * (a `+` here is rejected by Bilibili), append the mixin key, MD5.
         */
        internal fun wbiSign(
            params: Map<String, String>,
            mixinKey: String,
            nowSeconds: Long = System.currentTimeMillis() / 1000L,
        ): String {
            val withTimestamp = params.toMutableMap()
            withTimestamp["wts"] = nowSeconds.toString()
            val stripped = withTimestamp.mapValues { STRIPPED_CHARS.replace(it.value, "") }
            val query = stripped.toSortedMap().entries.joinToString("&") { (key, value) ->
                "${formEncode(key)}=${formEncode(value)}"
            }
            return "$query&w_rid=${md5(query + mixinKey)}"
        }

        private val STRIPPED_CHARS = Regex("[!'()*]")

        private fun formEncode(value: String): String =
            URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

        private fun md5(value: String): String =
            MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        /** B站 search 的 title 带 `<em class="keyword">` 高亮标签，剥掉再参与匹配。 */
        internal fun stripHtml(raw: String): String = raw
            .replace(Regex("<[^>]*>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .trim()

        /** `4:17` -> 257. Supplied free by search, which is what makes pre-filtering possible. */
        internal fun parseClockDuration(raw: String): Int? {
            val parts = raw.trim().split(":")
            if (parts.size < 2) return null
            val minutes = parts[0].toIntOrNull() ?: return null
            val seconds = parts[1].toIntOrNull() ?: return null
            return (minutes * 60 + seconds).takeIf { it > 0 }
        }

        internal fun normalize(value: String): String = value
            .lowercase(Locale.getDefault())
            .replace(Regex("[\\s\\-_·．.、,，/|｜:：;；!！?？\\u3000]+"), "")
            .replace(Regex("[(（【《“\"'’‘）)】》”]"), "")
            .trim()

        internal fun primaryArtist(value: String): String =
            value.split(Regex("\\s*(?:/|、|，|,|&)\\s*")).firstOrNull { it.isNotBlank() }?.trim().orEmpty()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
