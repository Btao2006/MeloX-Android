package com.lladlam.melox.ui.player

import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricSyllable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloXLyricSweepTest {
    private val first = SweepSpan(1000, 1400, 0f, 40f)
    private val second = SweepSpan(1400, 1800, 40f, 80f)
    private fun close(expected: Float, actual: Float) = assertEquals(expected, actual, .0001f)

    @Test fun continuousAndReversible() {
        val row = LyricSweep(listOf(second, first), 1, 40f)
        close(.2f, row.mask(1000, 0f))
        close(1f, row.mask(1800, 80f))
        close(40f, row.center(1400))
        close(1f, row.mask(1400, 20f))
        close(.6f, row.mask(1400, 40f))
        close(.2f, row.mask(1400, 60f))
        close(10f, row.center(1200))
        close(10f, row.center(1200))
    }

    @Test fun gapsAndOverlaps() {
        fun next(start: Long, end: Long = 1800) = LyricSweep(listOf(first, second.copy(start, end)), 1, 40f)
        close(40f, next(1700).center(1600))
        close(40f, next(1200).center(1200))
        close(70f, next(1000).center(1400))
        close(1f, next(1200, 1199).mask(1200, 80f))
        close(1f, next(1200, 1200).mask(1201, 80f))
    }

    @Test fun singleAndRtl() {
        val row = LyricSweep(listOf(first), 1, 40f)
        val rtl = LyricSweep(listOf(first.copy(from = 40f, to = 0f)), -1, 40f)
        close(0f, row.center(1100))
        close(40f, row.center(1300))
        for (t in 900L..1500 step 25) close(row.mask(t, 5f), rtl.mask(t, 35f))
    }

    @Test fun visualGroupingKeepsAdjacentGlyphsTogetherAcrossLogicalBidiOrder() {
        val runs = groupLyricSweepRuns(
            listOf(
                // Logical order is intentionally not visual order: the two LTR
                // clusters are adjacent on screen and must share one sweep.
                LyricSweepGlyph(1, 40f, 80f, SweepSpan(1200, 1400, 40f, 80f)),
                LyricSweepGlyph(-1, 80f, 120f, SweepSpan(1000, 1200, 120f, 80f)),
                LyricSweepGlyph(1, 0f, 40f, SweepSpan(1400, 1600, 0f, 40f)),
            ),
        )
        assertEquals(listOf(1, -1), runs.map { it.direction })
        assertEquals(listOf(0f, 80f), runs.map { it.left })
        assertEquals(listOf(80f, 120f), runs.map { it.right })
        assertEquals(2, runs.first().spans.size)
        assertTrue(runs.all { it.spans.isNotEmpty() })
    }

    @Test fun wrapAndRepeatedClusters() {
        val text = "风风é👩‍💻"
        val line = LyricLine(0, 800, text, listOf(LyricSyllable("风", 0, 200), LyricSyllable(text.drop(1), 200, 800)))
        val parts = lyricClusters(line)
        assertEquals(listOf("风", "风", "é", "👩‍💻"), parts.map { it.syllable.text })
        assertEquals(listOf(0, 1, 2, 4), parts.map { it.offset })
        val next = parts.drop(2).map { SweepSpan(it.syllable.startTimeMs, it.syllable.endTimeMs, 0f, 40f) }
        close(.2f, LyricSweep(next, 1, 40f).mask(400, 0f))
        assertTrue(lyricClusters(line.copy(text = "风")).isEmpty())
    }

    @Test fun settings() {
        close(40f, sweepWidth(70f, .4f))
        close(70f, sweepWidth(70f, .7f))
        close(300f, sweepWidth(70f, 3f))
        for (r in listOf(0f, .65f, 1f)) {
            close(.2f, sweepAlpha(0f, r))
            close(1f, sweepAlpha(1f, r))
        }
        assertTrue(sweepAlpha(.5f, 0f) > sweepAlpha(.5f, 1f))
    }

    @Test fun preSweepDistanceFalloff() {
        fun gain(rows: Float) = lyricRowGain(rows * 80f, 80f, 1f, 0f, 1f)
        close(.2912f, gain(1f))
        close(.1768f, gain(2f))
        close(.1404f, gain(3f))
        close(.0624f, gain(20f))
        close(1f, lyricRowGain(240f, 80f, 1f, 1f, 1f))
        close(1f, lyricRowGain(240f, 80f, 0f, 0f, 1f))
    }

    @Test fun unplayedMatchesNextRowDuringFocusAndScrub() {
        for (gain in listOf(1f, .75f, .5f, .2912f)) {
            val floor = lyricUnplayedGain(gain, 1f, 0f)
            close(.2912f, gain * sweepAlpha(0f, .65f, floor))
            close(1f, sweepAlpha(1f, .65f, floor))
        }
        close(.2912f, lyricUnplayedGain(.1f, 1f, 1f))
        close(1f, lyricUnplayedGain(0f, 1f, 0f))
        close(.42f, sweepAlpha(0f, .65f, .42f))
    }
}
