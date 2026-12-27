package com.lladlam.melox.playback

import com.lladlam.melox.core.audio.NeteasePlaybackDetail
import com.lladlam.melox.core.audio.NeteasePrivilege
import com.lladlam.melox.core.audio.NeteaseQualityAttempt
import com.lladlam.melox.core.audio.SongAudioAvailability
import com.lladlam.melox.core.audio.SongAudioResource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网易云原始字段 → 用户可读原因的翻译。
 *
 * 每条都对应一个真实会出现的接口返回形态：无版权、会员、数字专辑、只有试听、纯网络失败。
 * 之前这些全部塌缩成同一句「网易云未返回可播放音源」，用户无法判断该开会员还是换音源。
 */
class NeteaseFailureMapperTest {

    private fun detail(
        privilege: NeteasePrivilege? = null,
        attempts: List<NeteaseQualityAttempt> = emptyList(),
        availability: SongAudioAvailability = SongAudioAvailability.Unknown,
        loggedIn: Boolean = true,
    ) = NeteasePlaybackDetail(
        loggedIn = loggedIn,
        privilege = privilege,
        availability = availability,
        attempts = attempts,
        requestedQuality = "lossless",
    )

    @Test
    fun `negative st is reported as copyright instead of membership`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(privilege = NeteasePrivilege(st = -200, fee = 0)),
        )
        assertEquals(PlaybackFailureKind.COPYRIGHT_RESTRICTED, outcome.kind)
        assertTrue(outcome.detail.contains("没有版权"))
        assertTrue(outcome.technical.any { it.first == "privilege" && it.second.contains("st=-200") })
    }

    @Test
    fun `fee one while logged in is reported as insufficient rights, not a fixed vip tier`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(
                privilege = NeteasePrivilege(st = 0, fee = 1, payed = false),
                attempts = listOf(
                    NeteaseQualityAttempt(level = "lossless", code = -110, fee = 1, hasUrl = false),
                ),
            ),
        )
        assertEquals(PlaybackFailureKind.SUBSCRIPTION_REQUIRED, outcome.kind)
        // 不能写死「黑胶 VIP」：接口只给 fee=1，分不清黑胶/音乐包/SVIP。
        assertTrue(outcome.detail.contains("播放权限"))
        assertTrue(!outcome.detail.contains("黑胶"))
    }

    @Test
    fun `fee one while logged out asks for login first`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(
                privilege = NeteasePrivilege(st = 0, fee = 1),
                loggedIn = false,
            ),
        )
        assertEquals(PlaybackFailureKind.LOGIN_REQUIRED, outcome.kind)
        assertTrue(outcome.detail.contains("登录"))
    }

    @Test
    fun `membership plus preview mentions the thirty second limit`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(
                privilege = NeteasePrivilege(st = 0, fee = 1, payed = false),
                attempts = listOf(
                    NeteaseQualityAttempt(level = "standard", code = 200, fee = 1, hasUrl = true, preview = true),
                ),
            ),
        )
        assertEquals(PlaybackFailureKind.SUBSCRIPTION_REQUIRED, outcome.kind)
        assertTrue(outcome.detail.contains("30 秒试听"))
    }

    @Test
    fun `fee four is digital album purchase`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(privilege = NeteasePrivilege(st = 0, fee = 4, payed = false)),
        )
        assertEquals(PlaybackFailureKind.PURCHASE_REQUIRED, outcome.kind)
        assertTrue(outcome.detail.contains("数字专辑"))
    }

    @Test
    fun `paid album is not reported as purchase required`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(privilege = NeteasePrivilege(st = 0, fee = 4, payed = true)),
        )
        // 已购买还失败时不能再说「需要购买」——那是错误引导。
        assertTrue(outcome.kind != PlaybackFailureKind.PURCHASE_REQUIRED)
    }

    @Test
    fun `free track that only returns a preview is preview only`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(
                privilege = NeteasePrivilege(st = 0, fee = 0),
                attempts = listOf(
                    NeteaseQualityAttempt(level = "standard", code = 200, hasUrl = true, preview = true),
                ),
            ),
        )
        assertEquals(PlaybackFailureKind.PREVIEW_ONLY, outcome.kind)
        assertTrue(outcome.detail.contains("试听"))
    }

    @Test
    fun `attempts without any server code are network failures`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(
                attempts = listOf(
                    NeteaseQualityAttempt(level = "standard", error = "timeout"),
                    NeteaseQualityAttempt(level = "exhigh", error = "HTTP 403"),
                ),
            ),
        )
        assertEquals(PlaybackFailureKind.NETWORK, outcome.kind)
        assertTrue(outcome.detail.contains("timeout") || outcome.detail.contains("403"))
    }

    @Test
    fun `missing detail does not crash and says it is unknown`() {
        val outcome = NeteaseFailureMapper.toOutcome(null)
        assertEquals(PlaybackFailureKind.UNKNOWN, outcome.kind)
        assertTrue(outcome.detail.isNotBlank())
    }

    @Test
    fun `availability is summarised into technical fields`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(
                availability = SongAudioAvailability(
                    standard = SongAudioResource(bitrate = 128_000, sampleRate = 44_100, size = 1L),
                    high = SongAudioResource(bitrate = 320_000, sampleRate = 44_100, size = 1L),
                    isKnown = true,
                ),
            ),
        )
        val availability = outcome.technical.firstOrNull { it.first == "可用音质" }?.second.orEmpty()
        assertTrue(availability.contains("标准"))
        assertTrue(availability.contains("高品质"))
    }

    @Test
    fun `attempt summary keeps raw codes for feedback`() {
        val outcome = NeteaseFailureMapper.toOutcome(
            detail(
                privilege = NeteasePrivilege(st = 0, fee = 1),
                attempts = listOf(
                    NeteaseQualityAttempt(level = "lossless", code = -110, fee = 1, hasUrl = false),
                ),
            ),
        )
        val attemptField = outcome.technical.firstOrNull { it.first == "lossless" }?.second.orEmpty()
        assertTrue(attemptField.contains("code=-110"))
        assertTrue(attemptField.contains("fee=1"))
        assertTrue(attemptField.contains("url=无"))
    }
}
