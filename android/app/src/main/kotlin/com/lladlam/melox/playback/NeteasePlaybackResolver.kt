package com.lladlam.melox.playback

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.audio.MusicQualityRuntime
import com.lladlam.melox.core.audio.PlaybackAudioReport
import com.lladlam.melox.core.audio.MeloXPlaybackUnavailableException
import com.lladlam.melox.core.audio.NeteaseQualityClient
import com.lladlam.melox.core.audio.NeteasePlaybackUnavailableException
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.core.music.provider.PlaybackAccountStore
import java.io.IOException
import java.util.LinkedHashMap
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class NeteasePlaybackResolver(
    private val cookieProvider: () -> String = { "" },
    @Suppress("UNUSED_PARAMETER")
    private val client: NeteaseSearchClient = NeteaseSearchClient(cookieProvider = cookieProvider),
    private val localSourceProvider: (Long) -> Uri? = { null },
    private val providerLocalSourceProvider: (MusicResourceId) -> Uri? = { null },
    private val crossProviderFallback: CrossProviderPlaybackFallbackResolver? = null,
    private val lxUserPlayback: LxUserPlaybackResolver? = null,
    private val pyncmdPlayback: PyncmdPlaybackResolver? = null,
    private val providerPlaybackEnabled: (com.lladlam.melox.core.music.model.MusicSource) -> Boolean = { true },
    private val thirdPartySourcesEnabled: () -> Boolean = { true },
    /** 本地 fork 的「第三方只用于会员/版权兜底」开关（透传给 provider 音轨解析器的前置层）。 */
    private val thirdPartyOnlyForMembership: () -> Boolean = { false },
    private val thirdPartyResolver: ThirdPartyPlaybackResolver? = null,
    /** 只拿到试听片段时的提示回调（透传给 provider 音轨解析器，由播放服务弹 toast）。 */
    private val previewOnlyNotice: ((MusicTrack) -> Unit)? = null,
) : ResolvingDataSource.Resolver {
    private data class ResolveKey(
        val songId: Long,
        val quality: MusicQuality,
        val cookieHeader: String,
        val fallbackIdentity: String,
        val metadataIdentity: String,
    )
    private data class ResolvedRequest(
        val uri: Uri,
        val headers: Map<String, String> = emptyMap(),
        val expiresAtEpochMs: Long? = null,
        val cacheIdentity: String = "netease",
        val report: PlaybackAudioReport,
        /**
         * 第三方通道胜出时的原始请求。
         *
         * 老路径（`melox://song/...`）的第三方直链**没有 TTL**，会一直被复用；CDN 直链
         * 几分钟后失效，于是每次 seek 重开 DataSource 都拿同一条死链。取流失败时要靠它
         * 把 B 站 / pyncmd 通道层的解析结果与失败冷却一起清掉。
         */
        val thirdPartyRequest: CrossProviderFallbackRequest? = null,
        val nativeMediaCurrent: (() -> Boolean)? = null,
    )
    private data class RecentFailure(val error: Throwable, val atMs: Long)

    private val cacheLock = Any()
    private val resolvedUris = object : LinkedHashMap<ResolveKey, ResolvedRequest>(MAX_RESOLVED_URIS, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ResolveKey, ResolvedRequest>?): Boolean =
            size > MAX_RESOLVED_URIS
    }
    private val inFlight = ConcurrentHashMap<ResolveKey, CompletableFuture<ResolvedRequest>>()

    /**
     * 「音源不可用」短期冷却表。
     *
     * ExoPlayer 在数据源解析失败后会**反复重试**，而每次重试都会重跑整条降级链
     * （官方 → 跨平台兜底，含多处十几秒超时）。2026-09-30 真机实测：
     * 同一首歌 22 秒内跑了两轮完整兜底，播放器一直停在 `STATE_BUFFERING`，
     * 用户看到的就是「进度条一直转、没有任何提示」。
     *
     * 把这类失败记住 [FAILURE_COOLDOWN_MS]，重试时立刻抛出，让 `onPlayerError`
     * 尽快触发（从而给出跳过/提示），而不是让用户干等。
     * 只记「音源不可用」语义的异常；网络抖动等仍走正常重试。
     */
    private val recentFailures = object : LinkedHashMap<ResolveKey, RecentFailure>(MAX_RESOLVED_URIS, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ResolveKey, RecentFailure>?): Boolean =
            size > MAX_RESOLVED_URIS
    }

    private val qualityClient = NeteaseQualityClient(cookieProvider = cookieProvider)

    /** 第三方裁决的共享协调器：通道排序 + 打分统一在 [ThirdPartyFallbackCoordinator] 里完成。 */
    private val thirdPartyCoordinator = ThirdPartyFallbackCoordinator(
        lxUserPlayback = lxUserPlayback,
        pyncmdPlayback = pyncmdPlayback,
        logTag = TAG,
    )

    /**
     * 上游 0.7.0 的统一兜底链：跨平台官方严格全曲匹配 → 已配置的第三方解析器（CHKSZ / LX）。
     *
     * 本地裁决层（[thirdPartyCoordinator]）先跑，这一层是第二级：这样既保住 fork 的
     * 「第三方优先于跨平台官方」优先级，又让上游新增的 CHKSZ 通道仍然可达。
     */
    private val fallbackChain = PlaybackFallbackChain(crossProviderFallback, thirdPartyResolver)

    @Volatile
    private var providerDelegate: ProviderPlaybackResolver? = null

    /**
     * Resolves the same source used by ExoPlayer for offline analysis. Keeping
     * this path in the resolver guarantees that AutoMix never analyses a
     * different quality (or a stale anonymous URL) from the playing deck.
     */
    fun resolveSongUri(
        songId: Long,
        quality: MusicQuality = MusicQualityRuntime.selected,
    ): Uri = resolveSongRequest(songId, quality, fallbackRequest = null).uri

    /**
     * 播放取流失败（EOF / 403 / 截断）时作废这条直链的解析结果。
     *
     * 两条解析路径各有一套 LRU，`melox://song/...`（老路径，第三方替换音源最常走这条）
     * 与 `melox://track/...`（provider 音轨）都要清：不作废的话 ExoPlayer 重开
     * DataSource 拿回的还是同一条死链，重试三次全灭 ⇒ 用户看到「一拖进度条就无法继续播放」。
     * 通道层（B 站 / pyncmd）缓存与失败冷却由各自的 `invalidate(request)` 负责。
     */
    fun invalidateCachedLink(url: String) {
        val legacy = synchronized(cacheLock) {
            val key = resolvedUris.entries.firstOrNull { it.value.uri.toString() == url }?.key
            if (key == null) {
                null
            } else {
                recentFailures.remove(key)
                resolvedUris.remove(key)
            }
        }
        if (legacy != null) {
            Log.i(TAG, "Invalidate stale link song=${legacy.uri.lastPathSegment} thirdParty=${legacy.thirdPartyRequest != null}")
            legacy.thirdPartyRequest?.let(thirdPartyCoordinator::invalidate)
        }
        providerDelegate?.invalidateResolvedUrl(url)
    }

    /**
     * 按媒体项 URI 作废解析结果 —— 播放器原地重开前只有 `melox://...` 这一个线索。
     *
     * 老路径按 songId 把**所有**质量的条目一起清（同一首歌的 URL 只可能在同一条链上失效），
     * provider 音轨按解析 key 精确清。
     */
    fun invalidateMediaLink(uri: Uri) {
        if (ProviderPlaybackResolver.isProviderTrackUri(uri)) {
            providerDelegate?.invalidateTrack(uri)
            return
        }
        val songId = uri.lastPathSegment?.toLongOrNull() ?: return
        val removed = synchronized(cacheLock) {
            val keys = resolvedUris.entries.filter { it.key.songId == songId }.map { it.key }
            recentFailures.keys.removeIf { it.songId == songId }
            keys.mapNotNull { key -> resolvedUris.remove(key) }
        }
        removed.forEach { removedRequest ->
            removedRequest.thirdPartyRequest?.let(thirdPartyCoordinator::invalidate)
        }
        if (removed.isNotEmpty()) {
            Log.i(TAG, "Invalidate stale link by song=$songId entries=${removed.size}")
        }
    }

    private fun resolveSongRequest(
        songId: Long,
        quality: MusicQuality,
        fallbackRequest: CrossProviderFallbackRequest?,
        cookieHeader: String = cookieProvider(),
    ): ResolvedRequest {
        localSourceProvider(songId)?.let { return ResolvedRequest(it, report = PlaybackAudioReport(local = true)) }
        val key = resolveKey(songId, quality, cookieHeader, fallbackRequest)
        cached(key)?.let { return it }
        recentFailure(key)?.let { throw it }
        val pending = CompletableFuture<ResolvedRequest>()
        val existing = inFlight.putIfAbsent(key, pending)
        if (existing != null) {
            if (existing.isCompletedExceptionally) {
                inFlight.remove(key, existing)
            } else {
                return runCatching { existing.get(20L, TimeUnit.SECONDS) }
                    .getOrElse { throw IOException("Unable to resolve playback source", it.cause ?: it) }
            }
        }
        return try {
            val resolved = try {
                val source = qualityClient.playbackSourceBlocking(
                    songId = songId,
                    requestedQuality = quality,
                )
                ResolvedRequest(
                    uri = Uri.parse(source.url),
                    report = PlaybackAudioReport(source.quality, source.bitrate, source.format),
                    expiresAtEpochMs = System.currentTimeMillis() + DEFAULT_NETEASE_URL_TTL_MS,
                )
            } catch (error: NeteasePlaybackUnavailableException) {
                // ── 音源替换链（2026-10-23 用户要求调整优先级）─────────────────────
                // ① LX 音源脚本（用户自行导入；一个都没导入时整层直接跳过）
                // ② 用户配置的解析接口（pyncmd / GD Studio 形态）——默认生效的那层
                // ③ 跨平台官方兜底（B站 → QQ音乐 → 酷狗 → 酷我）
                // 2026-10-24：设置里不再提供「MeloX 轻音源」内置入口，所以绝大多数形态下
                // 实际是 ② ③ 两层在工作，① 只在用户自己导入了脚本后才参与。
                // 把第三方源提到官方跨平台之前的依据：真机实测 QQ音乐对周杰伦整批返回
                // 104003「无播放权限」，官方那层在这个曲库上零产出；而咪咕能出 320k 原曲。
                // 每条第三方通道这次的结论；失败时随异常一起带给 UI。纯观测，不影响选源。
                val thirdPartyOutcomes = mutableListOf<PlaybackChannelOutcome>()
                val thirdParty = thirdPartyFallback(fallbackRequest) { thirdPartyOutcomes += it }
                if (thirdParty != null) {
                    thirdParty
                } else {
                    // 上游 0.7.0 的统一兜底链（跨平台官方严格匹配 → 已配置的第三方解析器
                    // CHKSZ / LX）。它排在本地裁决层之后：本地通道优先（上面的优先级决定），
                    // 上游新增的 CHKSZ 通道靠这一层才可达。
                    val fallbackOutcomes = mutableListOf<PlaybackChannelOutcome>()
                    val track = fallbackTrack(songId, fallbackRequest)
                    val fallback = track?.let {
                        fallbackChain.resolve(it, quality.toCommonTier(), membershipFailure = true) { diagnostics ->
                            fallbackOutcomes += diagnostics
                        }
                    }
                    if (fallback == null) throw withDiagnostics(error, thirdPartyOutcomes + fallbackOutcomes)
                    val tier = fallback.crossProvider?.actualQuality ?: fallback.thirdParty?.actualQuality
                    ResolvedRequest(
                        uri = Uri.parse(fallback.url),
                        report = PlaybackAudioReport(
                            actual = tier?.toMusicQuality(quality),
                            fallbackSource = fallback.crossProvider?.source,
                        ),
                        headers = fallback.requestHeaders,
                        expiresAtEpochMs = fallback.expiresAtEpochMs,
                        cacheIdentity = fallback.cacheIdentity,
                        nativeMediaCurrent = fallback.crossProvider?.nativeMediaCurrent,
                    )
                }
            }
            synchronized(cacheLock) {
                recentFailures.remove(key)
                resolvedUris[key] = resolved
            }
            pending.complete(resolved)
            resolved
        } catch (error: Throwable) {
            if (error.blocksPlaybackSource()) {
                synchronized(cacheLock) {
                    recentFailures[key] = RecentFailure(error, System.currentTimeMillis())
                }
            }
            pending.completeExceptionally(error)
            throw error
        } finally {
            inFlight.remove(key, pending)
        }
    }

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec = resolveDataSpec(dataSpec, MediaReadPurpose.Playback)

    internal fun resolveDataSpec(dataSpec: DataSpec, purpose: MediaReadPurpose): DataSpec {
        val uri = dataSpec.uri
        if (ProviderPlaybackResolver.isProviderTrackUri(uri)) {
            val delegate = providerDelegate()
                ?: throw IOException("MeloX provider playback runtime is not initialized")
            return delegate.resolveDataSpec(dataSpec, purpose)
        }
        if (uri.scheme != MELOX_SCHEME || uri.host != SONG_HOST) {
            return dataSpec
        }

        val songId = uri.lastPathSegment?.toLongOrNull()
            ?: throw IOException("Invalid MeloX song URI: $uri")
        val requestedQuality = purpose.neteaseQuality {
            MusicQuality.fromApiLevel(uri.getQueryParameter(QUALITY_QUERY)) ?: MusicQualityRuntime.selected
        }
        val currentCookieHeader = cookieProvider()
        val fallbackRequest = fallbackRequest(uri, songId, requestedQuality)
        if (usesReviewedPlayback() && providerPlaybackEnabled(MusicSource.Netease)) {
            localSourceProvider(songId)?.let { return dataSpec.withUri(it) }
            val track = MusicTrack(MusicResourceId(MusicSource.Netease, songId.toString()), uri.getQueryParameter(TITLE_QUERY).orEmpty(), emptyList(),
                durationMs = uri.getQueryParameter(DURATION_QUERY)?.toLongOrNull(),
                providerMetadata = ProviderTrackMetadata.Netease(songId))
            providerDelegate()?.resolveReviewedMedia(dataSpec, track, requestedQuality.toCommonTier(), purpose) { audio ->
                MusicQualityRuntime.publish(songId, uri.getQueryParameter(ENTRY_QUERY), requestedQuality,
                    PlaybackAudioReport(audio.actualQuality?.toMusicQuality(requestedQuality), audio.bitrate, audio.format))
            }?.let { return it }
        }
        val resolved = resolveSongRequest(songId, requestedQuality, fallbackRequest, currentCookieHeader)
        resolved.nativeMediaCurrent?.let { NativeMediaRequest(it).verify() }
        Log.i(TAG, "Audio route: purpose=$purpose song=$songId requested=${requestedQuality.apiLevel} actual=${resolved.report.actual?.apiLevel}")
        // The cache and in-flight future hold immutable facts. Binding them to a queue entry
        // happens here, not when a download, AutoMix analysis or explicit prefetch resolves.
        if (purpose.publishesQuality) {
            val accepted = MusicQualityRuntime.publish(
                songId, uri.getQueryParameter(ENTRY_QUERY), requestedQuality, resolved.report,
            )
            if (!accepted) Log.i(TAG, "Stale audio result ignored: song=$songId requested=${requestedQuality.apiLevel}")
        }
        if (resolved.report.local) return dataSpec.withUri(resolved.uri)
        val cacheKey = playbackCacheKey(
            songId = songId,
            quality = requestedQuality,
            cookieHeader = currentCookieHeader,
            sourceIdentity = "${resolved.cacheIdentity}:${fallbackCacheIdentity()}",
        )

        return dataSpec.buildUpon()
            .setUri(resolved.uri)
            .setHttpRequestHeaders(dataSpec.httpRequestHeaders + resolved.headers)
            .setKey(cacheKey)
            .setCustomData(resolved.nativeMediaCurrent?.let(::NativeMediaRequest))
            .build()
    }

    override fun resolveReportedUri(uri: Uri): Uri {
        if (ProviderPlaybackResolver.isProviderTrackUri(uri)) {
            return providerDelegate()?.resolveReportedUri(uri) ?: uri
        }
        if (uri.scheme != MELOX_SCHEME || uri.host != SONG_HOST) return uri
        val songId = uri.lastPathSegment?.toLongOrNull() ?: return uri
        localSourceProvider(songId)?.let { return it }
        if (usesReviewedPlayback()) return uri
        val requestedQuality = MusicQuality.fromApiLevel(uri.getQueryParameter(QUALITY_QUERY))
            ?: MusicQualityRuntime.selected
        val currentCookieHeader = cookieProvider()
        val fallbackRequest = fallbackRequest(uri, songId, requestedQuality)
        return cached(resolveKey(songId, requestedQuality, currentCookieHeader, fallbackRequest))?.uri ?: uri
    }

    fun prefetch(uri: Uri) {
        if (ProviderPlaybackResolver.isProviderTrackUri(uri)) {
            providerDelegate()?.prefetch(uri)
            return
        }
        if (uri.scheme != MELOX_SCHEME || uri.host != SONG_HOST) return
        val songId = uri.lastPathSegment?.toLongOrNull() ?: return
        val quality = MusicQuality.fromApiLevel(uri.getQueryParameter(QUALITY_QUERY))
            ?: MusicQualityRuntime.selected
        if (!usesReviewedPlayback()) resolveSongRequest(songId, quality, fallbackRequest(uri, songId, quality))
    }

    /** 作废指定曲目的已缓存播放直链与失败冷却，供中途断流/过期自愈重连时强制拉取新链接。 */
    fun invalidate(uri: Uri?) {
        uri ?: return
        if (ProviderPlaybackResolver.isProviderTrackUri(uri)) {
            providerDelegate()?.invalidate(uri)
            return
        }
        if (uri.scheme != MELOX_SCHEME || uri.host != SONG_HOST) return
        val songId = uri.lastPathSegment?.toLongOrNull() ?: return
        synchronized(cacheLock) {
            resolvedUris.keys.removeAll { it.songId == songId }
            recentFailures.keys.removeAll { it.songId == songId }
        }
        inFlight.keys.removeAll { it.songId == songId }
        Log.i(TAG, "Invalidated cached playback URL for song=$songId")
    }

    private fun resolveKey(
        songId: Long,
        quality: MusicQuality,
        cookieHeader: String,
        fallbackRequest: CrossProviderFallbackRequest?,
    ) = ResolveKey(
        songId = songId,
        quality = quality,
        cookieHeader = cookieHeader,
        fallbackIdentity = fallbackCacheIdentity(),
        metadataIdentity = fallbackRequest?.let {
            "${it.title}\u001f${it.artist}\u001f${it.durationMs.orZero()}"
        }.orEmpty(),
    )

    private fun fallbackRequest(
        uri: Uri,
        songId: Long,
        quality: MusicQuality,
    ): CrossProviderFallbackRequest? {
        val title = uri.getQueryParameter(TITLE_QUERY)?.takeIf(String::isNotBlank) ?: return null
        val artist = uri.getQueryParameter(ARTIST_QUERY)?.takeIf(String::isNotBlank) ?: return null
        return CrossProviderFallbackRequest(
            songId = songId,
            title = title,
            artist = artist,
            durationMs = uri.getQueryParameter(DURATION_QUERY)?.toLongOrNull()?.takeIf { it > 0L },
            quality = quality.toCommonTier(),
        )
    }

    private fun cached(key: ResolveKey): ResolvedRequest? = synchronized(cacheLock) {
        resolvedUris[key]?.also { cached ->
            if (cached.expiresAtEpochMs?.let { System.currentTimeMillis() >= it } == true || cached.nativeMediaCurrent?.invoke() == false) {
                resolvedUris.remove(key)
                return@synchronized null
            }
        }
    }

    /**
     * 官方音源不可用时的第三方替换链。仅由 [resolveSongRequest] 的官方失败分支调用，
     * 所以正常歌曲永远走官方，不受影响。
     *
     * **不再依赖用户选择顺序**（2026-10-24）。所有可用通道各自产出候选（「在哪一帧找到了同一首歌
     * 的哪个版本」），由 [ThirdPartyArbiter] 统一按「准确性优先、其次音质、最后通道历史可靠度」
     * 打分裁决 —— 用户不需要知道该选哪个源，也拿不到机会成本：只要某个源里有更好的版本，就会赢。
     *
     * 通道顺序由 [SourceHealthTracker] 动态排（成率高、Historically 平均码率高的先跑），并且：
     * - 有总时限 [THIRD_PARTY_DEADLINE_MS]，到点就用当前最好的候选，绝不把 buffering 拉长；
     * - 已经拿到足够好的候选（时长吻合 + 256k 以上）就提前收敛，不再打扰其他源。
     *
     * ⚠ LX 未导入脚本时整层直接返回空（见 LxUserPlaybackResolver.resolveUncached），开销为零。
     */
    private fun thirdPartyFallback(
        request: CrossProviderFallbackRequest?,
        onDiagnostics: (List<PlaybackChannelOutcome>) -> Unit = {},
    ): ResolvedRequest? {
        if (request == null || !thirdPartySourcesEnabled()) {
            onDiagnostics(
                listOf(
                    PlaybackChannelOutcome(
                        sourceLabel = "第三方替换",
                        kind = PlaybackFailureKind.NOT_ATTEMPTED,
                        detail = if (request == null) {
                            "缺少歌名或歌手信息，无法在第三方搜索"
                        } else {
                            "第三方音源开关已关闭"
                        },
                        attempted = false,
                    ),
                ),
            )
            return null
        }
        val winner = thirdPartyCoordinator.resolve(request, onDiagnostics = onDiagnostics) ?: return null

        return ResolvedRequest(
            uri = Uri.parse(winner.url),
            // A bitrate alone does not confirm a service-specific quality level.
            report = PlaybackAudioReport(bitrate = winner.bitrateKbps.takeIf { it in 1..2_000_000 }?.times(1000)),
            headers = winner.headers,
            cacheIdentity = "tp:${winner.sourceId}",
            thirdPartyRequest = request,
        )
    }

    /**
     * 给「官方拿不到 + 第三方也没有」的最终异常补上原因清单。
     *
     * 类型换成 [PlaybackFailureException]（仍是 `MeloXPlaybackUnavailableException` 子类），
     * 所以跳过 / 15s 冷却 / 「重试无意义」的既有判定全部保持原样。
     */
    private fun withDiagnostics(
        error: NeteasePlaybackUnavailableException,
        thirdPartyOutcomes: List<PlaybackChannelOutcome>,
    ): PlaybackFailureException {
        val channels = buildList {
            add(NeteaseFailureMapper.toOutcome(error.detail))
            addAll(thirdPartyOutcomes)
            if (thirdPartyOutcomes.any { it.attempted }) {
                add(
                    PlaybackChannelOutcome(
                        sourceLabel = "第三方替换",
                        kind = PlaybackFailureKind.THIRD_PARTY_EXHAUSTED,
                        detail = "已尝试，仍没有取得可播放链接",
                    ),
                )
            } else {
                add(
                    PlaybackChannelOutcome(
                        sourceLabel = "跨平台兜底",
                        kind = PlaybackFailureKind.NOT_ATTEMPTED,
                        detail = "没有参与（开关关闭或缺少歌名/歌手）",
                        attempted = false,
                    ),
                )
            }
        }
        return PlaybackFailureException(
            message = error.message ?: "无法播放",
            channels = channels,
            cause = error,
        )
    }

    /**
     * 兜底链的身份串。换脚本、换解析接口地址/音源都会改变它，从而让已缓存的解析结果失效，
     * 避免用户改了配置后仍拿到旧链接。
     *
     * 2026-10-25：除本地通道（[thirdPartyCoordinator]）与跨平台兜底外，把上游 0.7.0 的
     * 第三方解析器（CHKSZ / LX）也纳入 —— 换 CHKSZ key 同样必须让旧直链失效。
     */
    private fun fallbackCacheIdentity(): String = listOfNotNull(
        crossProviderFallback?.cacheIdentity(),
        thirdPartyCoordinator.cacheIdentity(),
        thirdPartyResolver?.cacheIdentity(),
    ).joinToString("|")

    /**
     * Third-party stage for a legacy NetEase song（上游 0.7.0 的兜底链入口）。CHKSZ resolves by
     * song ID; LX scripts use their own source selection and may also match by metadata.
     */
    private fun fallbackTrack(
        songId: Long,
        request: CrossProviderFallbackRequest?,
    ): MusicTrack? {
        return MusicTrack(
            id = MusicResourceId(MusicSource.Netease, songId.toString()),
            title = request?.title.orEmpty(),
            artists = request?.artist.orEmpty()
                .let(CrossProviderPlaybackFallbackResolver::splitArtists)
                .map { MusicArtistRef(name = it) },
            durationMs = request?.durationMs,
            providerMetadata = ProviderTrackMetadata.Netease(songId),
        )
    }

    /** 命中冷却期内的失败则原样抛出；过期则清除。 */
    private fun recentFailure(key: ResolveKey): Throwable? = synchronized(cacheLock) {
        val recent = recentFailures[key] ?: return@synchronized null
        if (System.currentTimeMillis() - recent.atMs > FAILURE_COOLDOWN_MS) {
            recentFailures.remove(key)
            return@synchronized null
        }
        Log.i(TAG, "Resolve skipped (recent source failure) song=${key.songId} quality=${key.quality}")
        recent.error
    }

    private fun providerDelegate(): ProviderPlaybackResolver? {
        providerDelegate?.let { return it }
        val registry = ProviderPlaybackRuntime.registryOrNull() ?: return null
        return synchronized(this) {
            providerDelegate ?: ProviderPlaybackResolver(
                neteaseResolver = this,
                providers = registry,
                localSourceProvider = providerLocalSourceProvider,
                authKeyProvider = ProviderPlaybackRuntime::authKey,
                providerPlaybackEnabled = providerPlaybackEnabled,
                lxUserPlayback = lxUserPlayback,
                pyncmdPlayback = pyncmdPlayback,
                thirdPartySourcesEnabled = thirdPartySourcesEnabled,
                thirdPartyOnlyForMembership = thirdPartyOnlyForMembership,
                crossProviderFallback = crossProviderFallback,
                thirdPartyResolver = thirdPartyResolver,
                previewOnlyNotice = previewOnlyNotice,
            ).also { providerDelegate = it }
        }
    }

    companion object {
        private const val MELOX_SCHEME = "melox"
        private const val SONG_HOST = "song"
        private const val QUALITY_QUERY = "quality"
        private const val ENTRY_QUERY = "entryId"
        private const val TITLE_QUERY = "title"
        private const val ARTIST_QUERY = "artist"
        private const val DURATION_QUERY = "durationMs"
        private const val TAG = "MeloXNeteaseResolver"
        private const val MAX_RESOLVED_URIS = 96
        private const val PLAYBACK_CACHE_VERSION = 3

        /** 「音源不可用」失败的冷却时长：重试期间不重复跑整条降级链。 */
        private const val FAILURE_COOLDOWN_MS = 15_000L

        internal fun usesReviewedPlayback(): Boolean = ProviderPlaybackRuntime.legacyPlugin(
            com.lladlam.melox.core.music.model.SourceId.fromBuiltIn(MusicSource.Netease)) != null

        fun isSongUri(uri: Uri): Boolean = uri.scheme == MELOX_SCHEME && uri.host == SONG_HOST

        /** 网易云标准播放链接安全有效期（12 分钟），防止旧链接在中途 Range 续读时 403 断流。 */
        private const val DEFAULT_NETEASE_URL_TTL_MS = 12 * 60 * 1000L

        private fun playbackCacheKey(
            songId: Long,
            quality: MusicQuality,
            cookieHeader: String,
            sourceIdentity: String,
        ): String =
            "netease:v$PLAYBACK_CACHE_VERSION:$songId:${quality.apiLevel}:" +
                "${cookieHeader.hashCode().toUInt().toString(16)}:${sourceIdentity.hashCode().toUInt().toString(16)}"

        /** Only local MeloX song URIs carry queue identity. Never rewrite a provider/file or signed URL. */
        internal fun withQueueSelection(uri: Uri, entryId: String?, quality: MusicQuality? = null): Uri {
            if (!isSongUri(uri)) return uri
            return uri.buildUpon().clearQuery().apply {
                for (name in uri.queryParameterNames) {
                    if (name == ENTRY_QUERY || (quality != null && name == QUALITY_QUERY)) continue
                    uri.getQueryParameters(name).forEach { appendQueryParameter(name, it) }
                }
                quality?.let { appendQueryParameter(QUALITY_QUERY, it.apiLevel) }
                entryId?.let { appendQueryParameter(ENTRY_QUERY, it) }
            }.build()
        }

        fun uriForSong(
            songId: Long,
            quality: MusicQuality = MusicQualityRuntime.selected,
            title: String? = null,
            artist: String? = null,
            durationMs: Long? = null,
            entryId: String? = null,
        ): Uri = Uri.Builder()
            .scheme(MELOX_SCHEME)
            .authority(SONG_HOST)
            .appendPath(songId.toString())
            .appendQueryParameter(QUALITY_QUERY, quality.apiLevel)
            .apply {
                title?.takeIf(String::isNotBlank)?.let { appendQueryParameter(TITLE_QUERY, it) }
                artist?.takeIf(String::isNotBlank)?.let { appendQueryParameter(ARTIST_QUERY, it) }
                durationMs?.takeIf { it > 0L }?.let { appendQueryParameter(DURATION_QUERY, it.toString()) }
                entryId?.let { appendQueryParameter(ENTRY_QUERY, it) }
            }
            .build()
    }
}

private fun Long?.orZero(): Long = this ?: 0L

/**
 * 该异常是否表示「音源本身不可用」（网易云无版权/会员/地区限制，或降级链也没拿到链接），
 * 而不是网络抖动。只有这类失败才值得记入冷却表。
 */
private fun Throwable.blocksPlaybackSource(): Boolean {
    var cursor: Throwable? = this
    var depth = 0
    while (cursor != null && depth++ < 8) {
        if (cursor is NeteasePlaybackUnavailableException || cursor is MeloXPlaybackUnavailableException) return true
        cursor = cursor.cause
    }
    return false
}

private fun AudioQualityTier.toMusicQuality(requested: MusicQuality): MusicQuality = when (this) {
    AudioQualityTier.Standard -> MusicQuality.Standard
    AudioQualityTier.High -> MusicQuality.High
    AudioQualityTier.Lossless -> MusicQuality.Lossless
    AudioQualityTier.HiResolution -> MusicQuality.HiResolution
    AudioQualityTier.Immersive -> requested.takeIf {
        it == MusicQuality.HighDefinitionSurround || it == MusicQuality.ImmersiveSurround
    } ?: MusicQuality.ImmersiveSurround
    AudioQualityTier.Master -> MusicQuality.UltraClearMaster
}
