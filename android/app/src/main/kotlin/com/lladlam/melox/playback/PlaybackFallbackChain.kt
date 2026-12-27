package com.lladlam.melox.playback

import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicTrack

internal data class PlaybackFallbackResolution(
    val url: String,
    val requestHeaders: Map<String, String>,
    val expiresAtEpochMs: Long?,
    val cacheIdentity: String,
    val crossProvider: CrossProviderFallbackResult?,
    val thirdParty: ThirdPartyTrack?,
)

/**
 * Pure ordering for the two fallback stages. Keeping it separate from Media3
 * makes the documented order testable without Android's Uri implementation:
 *
 * 1. cross-provider strict full-audio match,
 * 2. configured third-party resolvers.
 */
internal class PlaybackFallbackChain(
    private val crossProvider: CrossProviderPlaybackFallbackResolver?,
    private val thirdParty: ThirdPartyPlaybackResolver?,
) {
    fun cacheIdentity(): String =
        "${crossProvider?.cacheIdentity().orEmpty()}:${thirdParty?.cacheIdentity().orEmpty()}"

    fun resolve(
        track: MusicTrack,
        quality: AudioQualityTier,
        membershipFailure: Boolean,
        /**
         * 两级兜底都失败时，把「跨平台严格匹配」和「已配置的解析器」各自为什么没结果
         * 交给调用方。纯观测：不改变顺序、不影响返回 null 的条件。
         */
        onDiagnostics: (List<PlaybackChannelOutcome>) -> Unit = {},
    ): PlaybackFallbackResolution? {
        // Plugin transport and permissions never fall through into built-in/LX resolvers.
        val builtInSource = track.id.sourceId.builtIn ?: return null
        var crossError: Throwable? = null
        val cross = runCatching {
            crossProvider?.resolve(
                CrossProviderFallbackRequest(
                    songId = track.id.value.toLongOrNull() ?: 0L,
                    title = track.title,
                    artist = track.artistText,
                    durationMs = track.durationMs,
                    quality = quality,
                    source = builtInSource,
                    resourceId = track.id.value,
                ),
            )
        }.onFailure { crossError = it }.getOrNull()
        if (cross != null) {
            return PlaybackFallbackResolution(
                url = cross.url,
                requestHeaders = cross.requestHeaders,
                expiresAtEpochMs = cross.expiresAtEpochMs,
                cacheIdentity = "${cross.source.storageValue}:${cross.resourceId}",
                crossProvider = cross,
                thirdParty = null,
            )
        }
        var thirdError: Throwable? = null
        val third = runCatching {
            thirdParty?.resolve(track, quality, membershipFailure)
        }.onFailure { thirdError = it }.getOrNull()
        if (third == null) {
            onDiagnostics(
                failureDiagnostics(
                    crossAttempted = crossProvider != null,
                    crossError = crossError,
                    thirdAttempted = thirdParty != null,
                    thirdError = thirdError,
                ),
            )
            return null
        }
        return PlaybackFallbackResolution(
            url = third.url,
            requestHeaders = third.requestHeaders,
            expiresAtEpochMs = third.expiresAtEpochMs ?: third.configuredResolverExpiry(),
            cacheIdentity = "third:${third.sourceLabel}",
            crossProvider = null,
            thirdParty = third,
        )
    }

    private fun failureDiagnostics(
        crossAttempted: Boolean,
        crossError: Throwable?,
        thirdAttempted: Boolean,
        thirdError: Throwable?,
    ): List<PlaybackChannelOutcome> = listOf(
        PlaybackChannelOutcome(
            sourceLabel = "跨平台匹配",
            kind = if (crossError != null) PlaybackFailureKind.NETWORK else PlaybackFailureKind.NO_SOURCE,
            detail = crossError?.let { "解析失败：${it.message?.take(100) ?: it.javaClass.simpleName}" }
                ?: "没有找到严格匹配的全曲",
            attempted = crossAttempted,
        ),
        PlaybackChannelOutcome(
            sourceLabel = "配置的解析器",
            kind = if (thirdError != null) PlaybackFailureKind.NETWORK else PlaybackFailureKind.NO_SOURCE,
            detail = thirdError?.let { "解析失败：${it.message?.take(100) ?: it.javaClass.simpleName}" }
                ?: "没有返回可播放链接",
            attempted = thirdAttempted,
        ),
    )
}
