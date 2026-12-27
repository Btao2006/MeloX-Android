package com.lladlam.melox.ui.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloXIOSLyricsInterludeFadeTest {
    private val source = File("src/main/kotlin/com/lladlam/melox/ui/player/MeloXIOSLyricsPanel.kt").readText()

    @Test
    fun interludeUsesNormalAnimatedFocusHandoff() {
        val effect = source.substringAfter(
            "LaunchedEffect(colorHighlightedIndex, activeTimedLineIndexes, activeInterludeIndex, waitingFocus, document)",
        ).substringBefore("val scrollHideThresholdPx")

        assertTrue(effect.contains("lyricInterludeFocusIndex("))
        assertTrue(effect.contains("clockFocus = clockFocus"))
        assertFalse(source.contains("handOffFocusColor(emptySet())"))
        assertFalse(effect.contains("snapTo(0f)"))
    }

    @Test
    fun waitingPresentationDoesNotMaskAnimatedFocus() {
        assertTrue(source.contains("val effectiveFocus = fp"))
        assertFalse(source.contains("lyricsAreWaiting -> 0f"))
    }

    @Test
    fun focusHandoffKeepsSmoothTimingAndReduceMotionBehavior() {
        assertTrue(source.contains("const val FOCUS_COLOR_DURATION_MS = 120"))
        assertTrue(source.contains("if (MeloXSettingsRuntime.lyricReduceMotion) anim.snapTo(target)"))
        assertTrue(source.contains("easing = SourceSmoothStepEasing"))
    }

    @Test
    fun gapAndDotsShareTheFastStartAndSlowFinishInBothDirections() {
        fun gap(ms: Long) = lyricInterludeGapProgress(ms, 1_000L, 6_000L, 6_740L, 740L)

        assertEquals(0f, gap(999L), 0f)
        assertEquals(.578125f, gap(1_185L), 0f)
        assertEquals(.875f, gap(1_370L), 0f)
        assertEquals(1f, gap(1_740L), 0f)
        assertEquals(1f, gap(6_000L), 0f)
        assertEquals(.421875f, gap(6_185L), 0f)
        assertEquals(.125f, gap(6_370L), 0f)
        assertEquals(0f, gap(6_740L), 0f)
        assertTrue(source.contains("easing = LyricScrollEaseOut"))
        assertTrue(source.contains("val opacity = gapProgress.value"))
    }

    @Test
    fun dotProgressStaysBoundedAndFadesDuringClosing() {
        fun dots(ms: Long) = lyricInterludeDotProgress(ms, 1_000L, 6_000L, 6_740L)

        assertEquals(0f, dots(999L), 0f)
        assertEquals(0f, dots(1_000L), 0f)
        assertEquals(.5f, dots(3_500L), 0f)
        assertEquals(1f, dots(6_000L), 0f)
        assertEquals(.421875f, dots(6_185L), 0f)
        assertEquals(.125f, dots(6_370L), 0f)
        assertEquals(0f, dots(6_740L), 0f)
        assertEquals(0f, dots(7_000L), 0f)
    }

    @Test
    fun interludeHandoffDoesNotFallBackToTheStaleColourIndex() {
        assertEquals(
            4,
            lyricInterludeFocusIndex(
                activeInterlude = false,
                waitingFocus = null,
                activeTimedLines = emptySet(),
                clockFocus = 4,
                colourFocus = 3,
            ),
        )
        assertEquals(
            4,
            lyricInterludeFocusIndex(
                activeInterlude = false,
                waitingFocus = null,
                activeTimedLines = setOf(3),
                clockFocus = 4,
                colourFocus = 2,
            ),
        )
        assertEquals(
            4,
            lyricInterludeFocusIndex(
                activeInterlude = true,
                waitingFocus = 4,
                activeTimedLines = emptySet(),
                clockFocus = 3,
                colourFocus = 2,
            ),
        )
    }

    @Test
    fun dotsBrightenInOrderAndKeepBreathing() {
        assertEquals(1f, lyricInterludeDotBrightness(.5f, 0), 0f)
        assertEquals(.5f, lyricInterludeDotBrightness(.5f, 1), 0f)
        assertEquals(0f, lyricInterludeDotBrightness(.5f, 2), 0f)
        assertEquals(1.575f, lyricInterludeBreathingScale(750L, false), .001f)
        assertEquals(.95f, lyricInterludeBreathingScale(2_250L, false), .001f)
        assertEquals(1.575f, lyricInterludeBreathingScale(3_750L, false), .001f)
        assertEquals(1f, lyricInterludeBreathingScale(750L, true), 0f)
    }
}
