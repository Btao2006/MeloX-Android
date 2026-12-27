package com.lladlam.melox.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import com.lladlam.melox.ui.player.meilox.miniCoverPainter
import com.lladlam.melox.ui.player.sheet.ResolvedPlayerCover
import com.lladlam.melox.core.provider.bilibili.BilibiliMv
import com.lladlam.melox.core.provider.bilibili.MvChoice
import com.lladlam.melox.core.provider.bilibili.MvStream
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloXVideoArtworkTest {
    @Test fun wideVideoUsesTheWholeWidthAndRestoresTheStill() {
        assertEquals(900f, 1600f * (1f - 2f * videoInset(16f / 9f)), .01f)
        assertEquals(900f, 1200f * (1f - 2f * videoInset(4f / 3f)), .01f)
        assertEquals(0f, videoInset(1f), 0f)
        assertEquals(0f, videoInset(Float.NaN), 0f)
    }

    private val first = MvChoice("BV1234567890", 0, "第一版", "作者", 183000L, null)
    private val second = first.copy(bvid = "BV123456789a", title = "第二版")
    private val stream = MvStream("https://test.bilivideo.com/1.m4s?token=temporary", "64:avc")

    @Test fun menuRequiresAnActiveSelectionAndAnAlternativeForChange() {
        val session = CoverVideoSession()
        session.available = true
        assertFalse(session.showMenu)
        session.choose(first)
        assertTrue(session.showMenu)
        assertFalse(session.canChange)
        assertFalse(session.canPlayFull)
        session.resolved(BilibiliMv(first.bvid, 13L, stream, null), first)
        assertFalse(session.canPlayFull)
        session.recordSearch("title", "artist", first.length, listOf(first, second), 0L)
        session.resolved(BilibiliMv(first.bvid, 13L, stream, stream), first)
        assertTrue(session.canPlayFull)
        assertTrue(session.canChange)
        session.afterMenuClosed(null)
        assertFalse(session.full)
        session.afterMenuClosed(VideoMenuAction.Play)
        assertTrue(session.full)
        session.full = false
        session.toggleStill()
        assertTrue(session.showMenu)
        assertFalse(session.canPlayFull)
        session.afterMenuClosed(VideoMenuAction.Change)
        assertTrue(session.picking)
        session.choose(second)
        assertFalse(session.picking)
        assertFalse(session.static)
        assertNull(session.source)
        session.available = false
        assertFalse(session.showMenu)
        session.afterMenuClosed(VideoMenuAction.Change)
        assertFalse(session.picking)
    }

    @Test fun closeReopenReusesStreamAndExpiryDoesNotDiscardChoice() {
        val session = CoverVideoSession()
        val resolved = BilibiliMv(first.bvid, 18L, stream, stream, 10_000L)
        session.available = true
        session.choose(first)
        session.resolved(resolved, first)
        session.available = false
        session.available = true
        assertSame(resolved, session.reusable(99_999L))
        assertNull(session.reusable(100_000L))
        session.invalidate()
        assertNull(session.reusable(40_000L))
        assertEquals(first.copy(cid = 18L), session.selected)
        assertTrue(session.manual)
    }

    @Test fun savedVersionIsScopedBoundedAndContainsNoPlaybackResource() {
        assertEquals(mvTrackKey("234", "u"), mvTrackKey("melox:netease:234", "u"))
        assertNotEquals(mvTrackKey("234", "u"), mvTrackKey("melox:qq_music:234", "u"))
        assertNotEquals(mvTrackKey("234", "u"), mvTrackKey("234", "v"))
        assertNull(mvTrackKey("unknown", "u"))
        val choice = first.copy(cid = 42L)
        val saved = SavedVideo(choice, manual = true, still = true, alternatives = listOf(second))
        val value = saved.encode()
        assertEquals(saved, SavedVideo.decode(value))
        assertFalse(value.contains("http") || value.contains("token"))
        assertNull(SavedVideo.decode(value.replace(first.bvid, "invalid")))
        assertNull(SavedVideo.decode("{"))
        val many = List(30) { first.copy(bvid = "BV" + it.toString().padStart(10, '0')) }
        assertEquals(10, SavedVideo.decode(saved.copy(alternatives = many).encode())?.alternatives?.size)
    }

    @Test fun unresolvedSearchIsBoundToMetadataAndExplicitRetryDropsIt() {
        val session = CoverVideoSession()
        session.recordSearch("t", "a", first.length, listOf(first, second), 100L)
        assertTrue(session.searchFresh("t", "a", first.length, 200L))
        assertFalse(session.searchFresh("t", "a", first.length, 180100L))
        assertFalse(session.searchFresh("t", "b", first.length, 250L))
        session.retry()
        assertFalse(session.searchFresh("t", "a", first.length, 220L))
    }

    @Test fun miniOnlyUsesTheCurrentDecodedCoverUntilItsOwnThumbnailLoads() {
        val small = ColorPainter(Color.Blue)
        val original = ColorPainter(Color.Red)
        val detail = ResolvedPlayerCover("same", original) { 1f }
        assertNull(miniCoverPainter("same", null, null))
        assertNull(miniCoverPainter("different", null, detail))
        assertSame(original, miniCoverPainter("same", null, detail))
        assertSame(small, miniCoverPainter("same", small, detail))
    }

    @Test fun waitForAnAlignedFirstFrameAndFadeOutDuringBuffering() {
        assertTrue(videoReadyToShow(true, true, true, true))
        assertFalse(videoReadyToShow(false, true, true, true))
        assertFalse(videoReadyToShow(true, false, true, true))
        assertFalse(videoReadyToShow(true, true, false, true))
        assertFalse(videoReadyToShow(true, true, true, false))
    }

    @Test fun fadeAndRatioUseOneReversibleProgressAndCannotReachMini() {
        val inset = videoInset(16f / 9f)
        fun visibleHeight(reveal: Float, open: Float) = 1f - 2f * inset * videoPresence(reveal, open)
        assertEquals(1f, visibleHeight(0f, 1f), 0f)
        assertEquals(9f / 16f, visibleHeight(1f, 1f), .0001f)
        assertEquals(1f, visibleHeight(1f, .5f), 0f)
        assertEquals(0f, videoPresence(1f, 0f), 0f)
        assertEquals(.5f, videoPresence(.5f, 1f), 0f)
        for (step in 0..99) {
            val p = step / 100f
            assertTrue(visibleHeight(p, 1f) >= visibleHeight(p + .01f, 1f))
            assertTrue(visibleHeight(1f, p) >= visibleHeight(1f, p + .01f))
            assertTrue(videoPresence(p, .8f) <= p)
        }
    }
}
