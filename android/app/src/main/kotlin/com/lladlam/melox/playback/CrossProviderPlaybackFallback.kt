package com.lladlam.melox.playback

import android.content.Context
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.TrackAvailability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.PlaybackTrackMatcher
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.provider.TrackAggregation
import com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigDefaults
import com.lladlam.melox.core.remoteconfig.MeloXRemoteFallbackConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

object CrossProviderPlaybackPreferences {
    private const val PreferencesName = "melox_playback"
    private const val EnabledKey = "cross_provider_unavailable_fallback"

    /**
     * 无 Context 的进程内镜像。2026-12-17：pyncmd 开关并入这个开关后，本地第三方裁决层
     * （跑在 ExoPlayer 加载线程、手上没有 Context）也要读它，故照搬原 PyncmdApiStore 的
     * 缓存口径 —— 写入时（setEnabled / initialize）同步刷新，两个入口都覆盖。
     */
    @Volatile
    private var enabledCached: Boolean = false

    /** App 首帧后调一次；与 [enabled] / [setEnabled] 一起保持缓存和偏好一致。 */
    fun initialize(context: Context) {
        enabledCached = readStored(context)
    }

    private fun readStored(context: Context): Boolean = context.applicationContext
        .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
        .getBoolean(EnabledKey, false)

    /** 无 Context 可读的门控（裁决层用）；默认 false。 */
    fun isEnabled(): Boolean = enabledCached

    fun enabled(context: Context): Boolean {
        val stored = readStored(context)
        enabledCached = stored
        return stored
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(EnabledKey, enabled)
            .apply()
        enabledCached = enabled
    }
}

internal data class CrossProviderFallbackRequest(
    val songId: Long,
    val title: String,
    val artist: String,
    val durationMs: Long?,
    val quality: AudioQualityTier,
    /** Source that just failed. It is skipped so we never retry the same provider. */
    val source: MusicSource = MusicSource.Netease,
    val resourceId: String = songId.toString(),
)

internal data class CrossProviderFallbackResult(
    val source: MusicSource,
    val resourceId: String,
    val url: String,
    val requestHeaders: Map<String, String>,
    val actualQuality: AudioQualityTier?,
    val expiresAtEpochMs: Long?,
    val nativeMediaCurrent: (() -> Boolean)? = null,
)

class CrossProviderPlaybackFallbackResolver(
    private val enabledProvider: () -> Boolean,
    private val registryProvider: () -> MusicProviderRegistry?,
    private val cacheIdentityProvider: () -> String = { "" },
    private val eventLogger: (String) -> Unit = {},
    private val fallbackConfigProvider: () -> MeloXRemoteFallbackConfig = {
        MeloXRemoteConfigDefaults.Config.fallback
    },
    /**
     * A single slow provider must not consume the whole fallback budget.
     * YouTube Music, for example, can take almost the complete 6 s budget to
     * fail; the next provider then resolves just as the outer timeout expires
     * and the successful URL is discarded.
     */
    private val perProviderTimeoutMs: Long = 2_000L,
) {
    fun cacheIdentity(): String = if (enabledProvider()) {
        val fallback = fallbackConfigProvider()
        "enabled:${fallback.order.joinToString(",")}:${fallback.disabledProviders.sorted().joinToString(",")}:" +
            "${fallback.timeoutMs}:${cacheIdentityProvider()}"
    } else {
        "disabled"
    }

    internal fun resolve(request: CrossProviderFallbackRequest): CrossProviderFallbackResult? {
        if (!enabledProvider() || request.title.isBlank() || request.artist.isBlank()) {
            eventLogger("skipped song=${request.songId}: disabled or missing metadata")
            return null
        }
        val fallbackConfig = fallbackConfigProvider()
        if (!fallbackConfig.enabled) {
            eventLogger("skipped song=${request.songId}: remotely disabled")
            return null
        }
        val order = fallbackConfig.order.withIndex().associate { (index, source) -> source to index }
        val providers = registryProvider()?.providers.orEmpty()
            .filter(::isEligibleFallbackProvider)
            .filterNot { it.source == request.source }
            .filterNot { it.source.storageValue in fallbackConfig.disabledProviders }
            .sortedBy { order[it.source.storageValue] ?: Int.MAX_VALUE }
        if (providers.isEmpty()) {
            eventLogger("skipped song=${request.songId}: no eligible providers")
            return null
        }

        val artists = splitArtists(request.artist)
        val primaryArtist = artists.firstOrNull() ?: return null
        val sourceTrack = MusicTrack(
            id = MusicResourceId(request.source, request.resourceId),
            title = request.title,
            artists = artists.map { MusicArtistRef(name = it) },
            durationMs = request.durationMs?.takeIf { it > 0L },
            availability = TrackAvailability.Unavailable,
            providerMetadata = providerMetadata(request),
        )
        val query = "${request.title} $primaryArtist"

        return runBlocking(Dispatchers.IO) {
            val resolved = withTimeoutOrNull(fallbackConfig.timeoutMs.toLong()) {
                // Sequential by design: the configured order is the priority.
                // Searching every provider in parallel would let a lower-priority
                // source win on a tie and would waste mobile data.
                val providerTimeout = perProviderTimeoutMs.coerceAtLeast(1L)
                for (provider in providers) {
                    val search = provider as SearchCapability
                    val candidates = try {
                        withTimeoutOrNull(providerTimeout) {
                            search.searchSongs(query, page = 1, pageSize = 10).items
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        eventLogger(
                            "search ${provider.source.storageValue} failed: ${errorLabel(error)}",
                        )
                        continue
                    }
                    if (candidates == null) {
                        eventLogger(
                            "search ${provider.source.storageValue} timed out after ${providerTimeout}ms",
                        )
                        continue
                    }
                    eventLogger("search ${provider.source.storageValue}: ${candidates.size} candidates")
                    val ranked: List<MusicTrack> = if (provider.source == MusicSource.Bilibili) {
                        // B站标题常是 UP 主自拟格式，走合进来的本地 accuracy 判据
                        // （含 tag 现场版识别 + 时长精度分档），而不是通用严格匹配。
                        rankBilibiliMatches(request, candidates)
                    } else {
                        PlaybackTrackMatcher.rank(sourceTrack, candidates, excludedSource = MusicSource.Spotify).let { matches ->
                            if (sourceTrack.durationMs != null) {
                                matches
                            } else {
                                // 没有时长时不能靠时长消歧，只接受歌手名单完全一致的结果。
                                matches.filter { artistSet(sourceTrack) == artistSet(it.candidate) }
                            }
                        }.map { it.candidate }
                    }
                    eventLogger("strict matches ${provider.source.storageValue} song=${request.songId}: ${ranked.size}")
                    for (match in ranked) {
                        val playback = provider as PlaybackCapability
                        val qualities = playbackQualityCandidates(request.quality)
                        var lastQuality: AudioQualityTier? = null
                        var lastResolution: PlaybackResolution? = null
                        val resolution = try {
                            // A provider may have no full URL at the requested
                            // lossless/master tier but still have a complete
                            // standard track. Try lower tiers before declaring
                            // the match unusable; previews are never accepted.
                            withTimeoutOrNull(providerTimeout * 2) {
                                for (candidateQuality in qualities) {
                                    lastQuality = candidateQuality
                                    val attempt = playback.resolvePlayback(match, candidateQuality)
                                    if (attempt is PlaybackResolution.Playable && attempt.nativeMediaCurrent?.invoke() != false) {
                                        return@withTimeoutOrNull attempt
                                    }
                                    lastResolution = attempt
                                }
                                lastResolution
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Throwable) {
                            eventLogger(
                                "playback ${provider.source.storageValue} failed: ${errorLabel(error)}",
                            )
                            continue
                        }
                        if (resolution == null) {
                            eventLogger(
                                "playback ${provider.source.storageValue} timed out after ${providerTimeout * 2}ms",
                            )
                            continue
                        }
                        if (resolution is PlaybackResolution.Playable && resolution.nativeMediaCurrent?.invoke() != false) {
                            eventLogger("resolved song=${request.songId} via ${provider.source.storageValue}")
                            return@withTimeoutOrNull CrossProviderFallbackResult(
                                source = provider.source,
                                resourceId = match.id.value,
                                url = resolution.url,
                                requestHeaders = resolution.requestHeaders,
                                actualQuality = resolution.actualQuality,
                                expiresAtEpochMs = resolution.expiresAtEpochMs,
                                nativeMediaCurrent = resolution.nativeMediaCurrent,
                            )
                        }
                        eventLogger(
                            "playback ${provider.source.storageValue} rejected: " +
                                resolution.javaClass.simpleName +
                                (lastQuality?.let { " at ${it.name}" } ?: ""),
                        )
                    }
                }
                null
            }
            if (resolved == null) eventLogger("unresolved or timed out song=${request.songId}")
            resolved
        }
    }

    private fun playbackQualityCandidates(requested: AudioQualityTier): List<AudioQualityTier> =
        when (requested) {
            AudioQualityTier.Standard -> listOf(AudioQualityTier.Standard)
            AudioQualityTier.High -> listOf(AudioQualityTier.High, AudioQualityTier.Standard)
            AudioQualityTier.Lossless -> listOf(
                AudioQualityTier.Lossless,
                AudioQualityTier.High,
                AudioQualityTier.Standard,
            )
            AudioQualityTier.HiResolution,
            AudioQualityTier.Immersive,
            AudioQualityTier.Master,
            -> listOf(requested, AudioQualityTier.High, AudioQualityTier.Standard)
        }.distinct()

    private fun errorLabel(error: Throwable): String {
        val detail = error.message
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(160)
            ?.takeIf(String::isNotBlank)
        return error.javaClass.simpleName + (detail?.let { ": $it" } ?: "")
    }

    private fun isEligibleFallbackProvider(provider: MusicProvider): Boolean =
        provider.sourceId.builtIn in EligibleSources && provider is SearchCapability && provider is PlaybackCapability

    private fun providerMetadata(request: CrossProviderFallbackRequest): ProviderTrackMetadata = when (request.source) {
        MusicSource.Netease -> ProviderTrackMetadata.Netease(request.songId)
        MusicSource.QQMusic -> ProviderTrackMetadata.QQMusic(request.resourceId)
        MusicSource.Kugou, MusicSource.KugouLite -> ProviderTrackMetadata.Kugou(request.resourceId)
        MusicSource.Kuwo -> ProviderTrackMetadata.Kuwo(request.songId)
        else -> ProviderTrackMetadata.Empty
    }

    /**
     * 2026-12-17：本地 B站匹配算法合进跨平台链 —— 直接复用 [ThirdPartyArbiter.accuracy]，
     * 两条链从此用**同一份**判据，不再各自维护一套会漂移的规则。
     *
     * 本地判据比原先上游这套强在：
     *  · 现场版：读平台 tag（[ProviderTrackMetadata.Bilibili.tag]）。标题一字不差、
     *    时长只差 5.7% 的现场录音也能判死；
     *  · 时长精度分档：≤0.5s / ≤1.5s 真加分，亚秒级一致才压得过码率差；
     *  · 中点归一化（·/・/•）、单双字歌名独立成词、无时长时的装饰残留护栏；
     *  · 更大的二创词表 + 官方搬运正向标记。
     * 上游的 [MusicTrack] 带齐了 title / 上传者 / 时长 / tag，足够喂给 accuracy。
     *
     * [request] 就是跨平台兜底这一步的原始请求，audio quality 不参与 accuracy，无需另造。
     */
    private fun rankBilibiliMatches(
        request: CrossProviderFallbackRequest,
        candidates: List<MusicTrack>,
    ): List<MusicTrack> {
        // ⚠ 2026-12-18：本地 accuracy 只拿「主歌手」比，而网易云的 artist 串可能把 feat. 歌手
        //   排在前面（`电音联盟 / 兰音Reine`），B站标题又常把 `(feat. …)` 挂在歌名后面。
        //   直接把原始 request 喂进去会两处同时落空 → 合作曲 / feat 曲在 B站 被整类漏掉。
        //   ⇒ 对「每个挂名歌手 × 去掉括号片段的歌名」各算一次 accuracy 取最高分，等价于旧上游
        //   「任一歌手匹配上传者 + 括号前歌名可命中」的能力，但复用的是本地这套强判据。
        val titleVariants = listOf(
            request.title,
            PARENTHETICAL_SEGMENT.replace(request.title, " ").trim(),
        ).filter { it.isNotBlank() }.distinct()
        val artistVariants = request.artist
            .split(ARTIST_SEPARATOR)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf(request.artist) }
        val requests = artistVariants.flatMap { artist ->
            titleVariants.map { title -> request.copy(title = title, artist = artist) }
        }
        return candidates.mapNotNull { candidate ->
            val adapted = ThirdPartyCandidate(
                sourceId = BilibiliPlaybackResolver.SOURCE_ID,
                sourceLabel = "哔哩哔哩",
                url = "",
                title = candidate.title,
                artist = candidate.artistText,
                durationSec = candidate.durationMs?.takeIf { it > 0 }?.div(1000)?.toInt(),
                // B站口径：标题或上传者里得出现歌手，但不强制歌手字面出现（见 accuracy 的注释）。
                artistRequired = false,
                // 现场版判据的唯一可靠来源，由 BilibiliProvider.mapTrack 从搜索 JSON 带进来。
                context = (candidate.providerMetadata as? ProviderTrackMetadata.Bilibili)?.tag.orEmpty(),
            )
            val best = requests.maxOfOrNull { ThirdPartyArbiter.accuracy(adapted, it) } ?: 0
            best.takeIf { it >= ThirdPartyArbiter.MIN_ACCURACY }?.to(candidate)
        }.sortedByDescending { it.first }.map { it.second }
    }

    /** 歌名里 `(feat. X)` / `（…）` / `【…】` / `『…』` 这类片段 —— 括号内容不算歌名。 */
    private val PARENTHETICAL_SEGMENT = Regex("[（(\\[【『][^）)\\]】』]*[）)\\]】』]")

    private val ARTIST_SEPARATOR = Regex("\\s*(?:/|、|，|,|&)\\s*")

    private fun artistSet(track: MusicTrack): Set<String> = track.artists
        .map { TrackAggregation.normalizeArtist(it.name) }
        .filter(String::isNotBlank)
        .toSet()

    companion object {
        /**
         * Sources that can return a complete, directly playable audio URL.
         *
         * Public providers decide internally whether to use the signed-in session
         * or the anonymous endpoint; inclusion here never requires the user to be
         * logged in. Jellyfin is the exception: it only participates when the user
         * has configured their own server, and is ordered last.
         */
        val EligibleSources = setOf(
            MusicSource.Netease,
            MusicSource.QQMusic,
            MusicSource.KugouLite,
            MusicSource.Qishui,
            MusicSource.Kuwo,
            MusicSource.Bilibili,
            MusicSource.YouTubeMusic,
            MusicSource.Jellyfin,
        )

        internal fun splitArtists(value: String): List<String> = value
            .split(Regex("\\s*(?:/|、|，|,)\\s*"))
            .map(String::trim)
            .filter(String::isNotBlank)
    }
}
