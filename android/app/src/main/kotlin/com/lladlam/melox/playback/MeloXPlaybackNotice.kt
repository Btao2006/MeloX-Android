package com.lladlam.melox.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast

/**
 * 播放链路里唯一的用户可见反馈出口。
 *
 * 之前无音源 / 空列表这些分支只是 `return` 或者写一行 Log，界面上完全没反应，
 * 用户只能以为「点了没用」。这里统一收口成一句短提示。
 * 同一句话在 [THROTTLE_MS] 内不重复弹，避免自动切歌或连续点歌时刷屏。
 */
object MeloXPlaybackNotice {
    private const val TAG = "MeloXPlaybackNotice"
    private const val THROTTLE_MS = 3_000L

    const val EMPTY_QUEUE = "这个列表还没有歌曲"
    const val NO_SOURCE = "没有找到可播放的音源"
    const val THIRD_PARTY_FAILED = "（已尝试第三方音源，仍无可播放源）"
    const val OFFLINE_NO_DOWNLOADS = "离线状态下没有可播放的已下载歌曲"
    const val NETWORK_UNAVAILABLE = "网络不可用，暂时无法播放"
    const val NEED_MEMBERSHIP = "该歌曲需要会员或版权权限"
    const val LOGIN_EXPIRED = "登录状态已失效，请重新登录后再播放"
    const val PLAYBACK_FAILED = "播放失败，请稍后重试"

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastMessage: String? = null

    @Volatile
    private var lastShownAtMs = 0L

    fun show(context: Context, message: String?) {
        val text = message?.takeIf { it.isNotBlank() } ?: return
        val now = SystemClock.elapsedRealtime()
        synchronized(this) {
            if (text == lastMessage && now - lastShownAtMs < THROTTLE_MS) return
            lastMessage = text
            lastShownAtMs = now
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            showNow(context, text)
        } else {
            mainHandler.post { showNow(context, text) }
        }
    }

    private fun showNow(context: Context, text: String) {
        runCatching { Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show() }
            .onFailure { Log.w(TAG, "Unable to show playback notice", it) }
    }

    /**
     * 把播放器抛出的错误翻译成一句用户读得懂的话。
     *
     * 优先读结构化诊断（[PlaybackFailureException] / [PlaybackLoginRequiredException] /
     * 带 detail 的 [com.lladlam.melox.core.audio.NeteasePlaybackUnavailableException]），
     * 因为字符串 `contains` 无法区分「某个平台需要登录」和「登录态失效」，也说不出平台名。
     * 只有拿不到结构化信息时才回落到旧的关键词匹配。
     */
    fun describe(error: Throwable?, offline: Boolean): String {
        val fullChain = messageChain(error)
        if (offline) {
            return if (fullChain.contains("下载")) OFFLINE_NO_DOWNLOADS else NETWORK_UNAVAILABLE
        }
        structuredReason(error)?.let { return it }
        // 第三方失败标记只用于「追加提示」，不得参与「无音源/会员」的分类判定，
        // 否则后缀里的“音源”会抢先命中 NO_SOURCE 而掩盖真实的会员/版权原因。
        val chain = fullChain.replace(com.lladlam.melox.playback.ProviderPlaybackResolver.THIRD_PARTY_FAILED_SUFFIX, "")
        val thirdParty = fullChain.contains(com.lladlam.melox.playback.ProviderPlaybackResolver.THIRD_PARTY_FAILED_SUFFIX)
        val base = when {
            chain.contains("音源") || chain.contains("没有可播放") || chain.contains("版权") -> NO_SOURCE
            chain.contains("会员") || chain.contains("付费") || chain.contains("VIP") ||
                chain.contains("权限") -> NEED_MEMBERSHIP
            chain.contains("登录") || chain.contains("cookie") -> LOGIN_EXPIRED
            else -> PLAYBACK_FAILED
        }
        // 若官方无源且第三方已试过但仍拿不到，追加一句，让用户知道「不是没试过第三方」。
        return if (thirdParty && base != PLAYBACK_FAILED) "$base $THIRD_PARTY_FAILED" else base
    }

    /**
     * 顺着 cause 链找结构化失败信息。
     *
     * 顺序有讲究：`PlaybackFailureException` 里的通道结论最完整，先取它；平台登录问题
     * 必须早于任何字符串判断，否则又会被说成「登录状态已失效」。
     */
    private fun structuredReason(error: Throwable?): String? {
        var cursor = error
        var depth = 0
        while (cursor != null && depth++ < 8) {
            when (cursor) {
                is PlaybackFailureException ->
                    // 这里也是 Toast 出口：只取最主要一条，完整清单在面板里。
                    return PlaybackFailureSummarizer.headline("", cursor.channels)
                is PlaybackLoginRequiredException ->
                    return "${cursor.providerLabel} 需要登录后才能播放"
                is com.lladlam.melox.core.audio.NeteasePlaybackUnavailableException ->
                    cursor.detail?.let { return NeteaseFailureMapper.toOutcome(it).detail }
                else -> Unit
            }
            cursor = cursor.cause
        }
        return null
    }

    private fun messageChain(error: Throwable?): String = buildString {
        var current = error
        var depth = 0
        while (current != null && depth++ < 8) {
            current.message?.takeIf(String::isNotBlank)?.let { append(it).append('\n') }
            current = current.cause
        }
    }
}
