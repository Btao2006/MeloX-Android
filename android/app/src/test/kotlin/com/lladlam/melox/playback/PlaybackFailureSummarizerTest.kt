package com.lladlam.melox.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 失败结论归纳的回归测试。
 *
 * 用户 2026-12-04 的要求是「不要一笔带过」：同一句「暂无可播放音源」必须拆成能看懂
 * 具体原因的话。这里逐条覆盖最常出现的组合，防止后续改动把结论重新合并回笼统文案。
 */
class PlaybackFailureSummarizerTest {

    private fun channel(
        label: String,
        kind: PlaybackFailureKind,
        attempted: Boolean = true,
    ) = PlaybackChannelOutcome(
        sourceLabel = label,
        kind = kind,
        detail = "detail-$label",
        attempted = attempted,
    )

    @Test
    fun `single subscription failure names the platform and the requirement`() {
        val text = PlaybackFailureSummarizer.conclusion(
            title = "七里香",
            channels = listOf(channel("网易云", PlaybackFailureKind.SUBSCRIPTION_REQUIRED)),
        )
        assertEquals("《七里香》网易云 会员权限不足", text)
    }

    @Test
    fun `different platforms keep their own reasons instead of collapsing into one sentence`() {
        val text = PlaybackFailureSummarizer.conclusion(
            title = "七里香",
            channels = listOf(
                channel("网易云", PlaybackFailureKind.SUBSCRIPTION_REQUIRED),
                channel("QQ音乐", PlaybackFailureKind.COPYRIGHT_RESTRICTED),
                channel("酷狗", PlaybackFailureKind.REGION_RESTRICTED),
            ),
        )
        // 三种原因各说各的，平台名必须在。
        assertTrue(text.contains("网易云 会员权限不足"))
        assertTrue(text.contains("QQ音乐 已下架或无版权"))
        assertTrue(text.contains("酷狗 按地区限制播放"))
        assertFalse(text.contains("暂无可播放音源"))
    }

    @Test
    fun `headline keeps only the most important reason for the toast`() {
        val channels = listOf(
            channel("网易云", PlaybackFailureKind.SUBSCRIPTION_REQUIRED),
            channel("QQ音乐", PlaybackFailureKind.COPYRIGHT_RESTRICTED),
            channel("酷狗", PlaybackFailureKind.REGION_RESTRICTED),
        )
        val headline = PlaybackFailureSummarizer.headline("七里香", channels)
        assertEquals("《七里香》网易云 会员权限不足", headline)
        // 完整结论仍然保留三条，给面板用。
        assertTrue(PlaybackFailureSummarizer.conclusion("七里香", channels).contains("；"))
    }

    @Test
    fun `same kind on several platforms is merged into one clause`() {
        val text = PlaybackFailureSummarizer.conclusion(
            title = "晴天",
            channels = listOf(
                channel("网易云", PlaybackFailureKind.COPYRIGHT_RESTRICTED),
                channel("酷我", PlaybackFailureKind.COPYRIGHT_RESTRICTED),
            ),
        )
        assertEquals("《晴天》网易云、酷我 已下架或无版权", text)
    }

    @Test
    fun `many platforms with the same reason are folded instead of listed forever`() {
        val text = PlaybackFailureSummarizer.conclusion(
            title = "晴天",
            channels = listOf(
                channel("网易云", PlaybackFailureKind.COPYRIGHT_RESTRICTED),
                channel("QQ音乐", PlaybackFailureKind.COPYRIGHT_RESTRICTED),
                channel("酷狗", PlaybackFailureKind.COPYRIGHT_RESTRICTED),
                channel("酷我", PlaybackFailureKind.COPYRIGHT_RESTRICTED),
            ),
        )
        assertEquals("《晴天》网易云、QQ音乐 等 4 个音源 已下架或无版权", text)
    }

    @Test
    fun `login failure outranks every other reason because it affects the whole queue`() {
        val text = PlaybackFailureSummarizer.conclusion(
            title = "晴天",
            channels = listOf(
                channel("网易云", PlaybackFailureKind.COPYRIGHT_RESTRICTED),
                channel("QQ音乐", PlaybackFailureKind.LOGIN_REQUIRED),
            ),
        )
        assertTrue("登录原因必须最先出现", text.indexOf("未登录") < text.indexOf("无版权"))
    }

    @Test
    fun `preview only is reported as preview instead of no source`() {
        val text = PlaybackFailureSummarizer.conclusion(
            title = "晴天",
            channels = listOf(channel("网易云", PlaybackFailureKind.PREVIEW_ONLY)),
        )
        assertEquals("《晴天》网易云 只提供试听片段", text)
    }

    @Test
    fun `no attempted channel says so explicitly`() {
        val text = PlaybackFailureSummarizer.conclusion(
            title = "晴天",
            channels = listOf(
                channel("LX脚本", PlaybackFailureKind.NOT_ATTEMPTED, attempted = false),
                channel("解析接口", PlaybackFailureKind.NOT_ATTEMPTED, attempted = false),
            ),
        )
        assertTrue(text.contains("没有可尝试的音源"))
        assertTrue(text.contains("LX脚本"))
    }

    @Test
    fun `empty channel list does not produce a dangling sentence`() {
        assertEquals(
            "《晴天》没有可尝试的音源",
            PlaybackFailureSummarizer.conclusion("晴天", emptyList()),
        )
    }

    @Test
    fun `third party exhaustion appears when the fallback chain also failed`() {
        val text = PlaybackFailureSummarizer.conclusion(
            title = "晴天",
            channels = listOf(
                channel("网易云", PlaybackFailureKind.SUBSCRIPTION_REQUIRED),
                channel("第三方", PlaybackFailureKind.THIRD_PARTY_EXHAUSTED),
            ),
        )
        assertTrue(text.contains("网易云 会员权限不足"))
        assertTrue(text.contains("第三方也都没有找到"))
    }

    @Test
    fun `advice matches the most actionable reason`() {
        assertEquals(
            "先在「设置 → 音源账号」登录对应平台，登录后再播放这首",
            PlaybackFailureSummarizer.advice(listOf(channel("QQ音乐", PlaybackFailureKind.LOGIN_REQUIRED))),
        )
        assertTrue(
            PlaybackFailureSummarizer.advice(listOf(channel("网易云", PlaybackFailureKind.PREVIEW_ONLY)))
                .contains("只提供试听片段"),
        )
    }

    @Test
    fun `plain text carries human conclusion and raw fields for feedback`() {
        val report = PlaybackFailureReport(
            title = "七里香",
            artist = "周杰伦",
            platform = "网易云",
            requestedQuality = "无损",
            conclusion = "《七里香》网易云 需要会员",
            advice = "开通对应平台会员后重试",
            channels = listOf(
                PlaybackChannelOutcome(
                    sourceLabel = "网易云",
                    kind = PlaybackFailureKind.SUBSCRIPTION_REQUIRED,
                    detail = "需要黑胶 VIP",
                    technical = listOf("code" to "-110", "fee" to "1"),
                ),
            ),
            technical = listOf("登录" to "是"),
            occurredAtMs = 0L,
        )
        val text = report.toPlainText()
        assertTrue(text.contains("MeloX 播放诊断"))
        assertTrue(text.contains("《七里香》网易云 需要会员"))
        assertTrue(text.contains("code: -110"))
        assertTrue(text.contains("fee: 1"))
        // 诊断是给开发者看的，绝不能把凭据写进去。
        assertFalse(text.contains("MUSIC_U"))
    }
}
