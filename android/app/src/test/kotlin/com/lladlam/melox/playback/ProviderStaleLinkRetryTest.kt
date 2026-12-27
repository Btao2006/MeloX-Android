package com.lladlam.melox.playback

import com.lladlam.melox.core.audio.MeloXPlaybackUnavailableException
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 拖动进度条导致「无音源 / 卡死」的判据回归。
 *
 * 事故链（2026-10-24 真机）：第三方替换音源的 CDN 直链失效 → 拖进度条让 ExoPlayer
 * 重开 DataSource → 取流 EOF / 403 → 默认策略拿**同一条**死链重试 3 次 → 报
 * `onPlayerError` → 播放器停在错误态（用户看到「无法继续播放」）。
 *
 * 修法有两半，各自靠一个判据：
 *  · [hasStaleLinkCause] / [isStaleLinkHttpCode]：这算不算「直链死了」。只有它成立才值得
 *    作废缓存、重新解析出一条新直链；
 *  · [hasPlaybackUnavailableCause]：这是不是「解析链本身拿不到音源」。那种情况该跳歌，
 *    不能当成死链反复重解析（每轮选源链最长 5s）。
 *
 * 注意：`InvalidResponseCodeException` 的构造需要 `DataSpec`，而单元测试里
 * `Uri.parse()` 恒为 null（`unitTests.isReturnDefaultValues`），所以「哪些状态码算死链」
 * 这段策略被抽成纯函数 [isStaleLinkHttpCode] 单独覆盖。
 */
class ProviderStaleLinkRetryTest {
    @Test
    fun truncatedBodyIsTreatedAsStaleLink() {
        assertTrue(hasStaleLinkCause(EOFException()))
        // 真机上 EOF 是被 Source error 包了好几层才冒出来的。
        assertTrue(hasStaleLinkCause(IOException("Source error", RuntimeException(EOFException()))))
    }

    @Test
    fun expiredCdnStatusCodesAreStaleButTransientServerErrorsAreNot() {
        listOf(403, 404, 410, 416).forEach { code ->
            assertTrue("HTTP $code 应视为直链失效", isStaleLinkHttpCode(code))
        }
        listOf(500, 502, 503, 504, 429, 200).forEach { code ->
            assertFalse("HTTP $code 不该触发重解析", isStaleLinkHttpCode(code))
        }
    }

    @Test
    fun transientNetworkFailuresAreNotStaleLinks() {
        assertFalse(hasStaleLinkCause(null))
        assertFalse(hasStaleLinkCause(IOException("connection reset by peer")))
        assertFalse(hasStaleLinkCause(SocketTimeoutException("timeout")))
        // 解析失败（IOException）但没有任何死链证据时也不能重解析。
        assertFalse(hasStaleLinkCause(MeloXPlaybackUnavailableException("no source")))
    }

    @Test
    fun unavailableSourceIsNotConfusedWithStaleLink() {
        val unavailable = MeloXPlaybackUnavailableException(
            "当前歌曲需要对应会员权益，已尝试第三方音源仍无可播放源",
        )
        assertTrue(hasPlaybackUnavailableCause(unavailable))
        assertTrue(hasPlaybackUnavailableCause(IOException("wrapped", unavailable)))
        assertFalse(hasPlaybackUnavailableCause(EOFException()))
        assertFalse(hasPlaybackUnavailableCause(null))
    }

    @Test
    fun staleLinkDetectionIsDeepEnoughForExoErrorChains() {
        // ExoPlayer 的错误链实测深度 3~4（PlaybackException → Exo → Source → EOF）。
        var error: Throwable = EOFException()
        repeat(4) { error = IOException("layer $it", error) }
        assertTrue(hasStaleLinkCause(error))
    }
}
