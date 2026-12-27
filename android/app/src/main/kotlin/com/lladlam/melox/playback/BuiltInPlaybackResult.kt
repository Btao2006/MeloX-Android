package com.lladlam.melox.playback

import com.lladlam.melox.core.audio.MeloXPlaybackUnavailableException
import com.lladlam.melox.core.audio.NeteasePlaybackUnavailableException
import com.lladlam.melox.core.music.model.PlaybackResolution

/**
 * Some built-in providers throw a terminal no-source exception instead of
 * returning Unavailable. Normalize only that documented outcome, otherwise the
 * existing fallback stage is never reached (notably for provider NetEase URIs).
 * Authentication, network and cancellation exceptions still propagate unchanged.
 *
 * [onCause] 只是把被「归一化」掉的那个原始异常交给调用方做诊断。以前这里把带
 * `NeteasePlaybackDetail` 的异常直接换成 `SubscriptionRequired`，于是「无版权」「只有试听」
 * 在 provider 路径上全部显示成「需要会员」——原因在归一化时丢了。
 */
internal suspend fun builtInPlaybackResult(
    fallbackEnabled: Boolean = true,
    onCause: ((Throwable) -> Unit)? = null,
    resolve: suspend () -> PlaybackResolution,
): PlaybackResolution = try {
    resolve()
} catch (error: NeteasePlaybackUnavailableException) {
    onCause?.invoke(error)
    if (!fallbackEnabled) throw error
    // Same membership/rights classification as upstream's legacy NetEase resolver.
    PlaybackResolution.SubscriptionRequired
} catch (error: MeloXPlaybackUnavailableException) {
    onCause?.invoke(error)
    if (!fallbackEnabled) throw error
    PlaybackResolution.Unavailable(error.message)
}
