package com.lladlam.melox.ui.player

import kotlin.math.PI
import kotlin.math.sin

private const val BreathPeriodMs = 3_000L

internal fun lyricInterludeGapProgress(
    positionMs: Long,
    startMs: Long,
    countdownEndMs: Long,
    nextLyricMs: Long,
    motionMs: Long,
): Float {
    if (positionMs < startMs || positionMs >= nextLyricMs) return 0f
    if (motionMs == 0L) return 1f
    if (positionMs >= countdownEndMs) {
        val closingDuration = (nextLyricMs - countdownEndMs).coerceAtLeast(1L)
        val closing = (positionMs - countdownEndMs).toFloat() / closingDuration
        return 1f - lyricScrollEasing(closing)
    }
    return lyricScrollEasing((positionMs - startMs).toFloat() / motionMs.coerceAtLeast(1L))
}

/**
 * Colour phase for the three interlude dots.
 *
 * The opening phase follows the gap as it grows. During closing, use the same
 * cubic fade as the gap itself, but in reverse; deriving this from elapsed /
 * opening duration would keep the phase above 1 and clamp every dot to white.
 */
internal fun lyricInterludeDotProgress(
    positionMs: Long,
    startMs: Long,
    countdownEndMs: Long,
    nextLyricMs: Long,
): Float {
    if (positionMs <= startMs) return 0f
    if (positionMs >= nextLyricMs) return 0f

    val openingDuration = (countdownEndMs - startMs).coerceAtLeast(1L)
    if (positionMs < countdownEndMs) {
        return ((positionMs - startMs).toFloat() / openingDuration).coerceIn(0f, 1f)
    }

    // lyricInterludeGapProgress owns the closing easing. Pass a valid opening
    // duration because its closing branch does not otherwise depend on it.
    return lyricInterludeGapProgress(
        positionMs = positionMs,
        startMs = startMs,
        countdownEndMs = countdownEndMs,
        nextLyricMs = nextLyricMs,
        motionMs = openingDuration,
    ).coerceIn(0f, 1f)
}

/**
 * Select the lyric row to keep bright while an interlude ends.
 *
 * The interlude clock and the line-index clock are separate coroutines. At the
 * exact handoff the former can clear [activeInterlude] one frame before
 * [activeTimedLines] is published. Prefer a fresh clock-derived index in that
 * gap instead of briefly targeting the old colour index (which made the first
 * line dim and then brighten again).
 */
internal fun lyricInterludeFocusIndex(
    activeInterlude: Boolean,
    waitingFocus: Int?,
    activeTimedLines: Set<Int>,
    clockFocus: Int?,
    colourFocus: Int?,
): Int? = when {
    activeInterlude && waitingFocus != null -> waitingFocus
    // The display clock is the freshest source at the exact interlude boundary;
    // the event-driven timed set may still contain the preceding row for one
    // turn of its coroutine.
    clockFocus != null -> clockFocus
    activeTimedLines.isNotEmpty() -> activeTimedLines.minOrNull()
    else -> colourFocus
}

internal fun lyricInterludeDotBrightness(progress: Float, index: Int): Float {
    val phase = (progress * 3f - index).coerceIn(0f, 1f)
    return phase * phase * (3f - 2f * phase)
}

internal fun lyricInterludeBreathingScale(elapsedMs: Long, reduceMotion: Boolean): Float {
    if (reduceMotion) return 1f
    val phase = (elapsedMs % BreathPeriodMs).toDouble() / BreathPeriodMs
    // Keep the trough at .95, raise the old 1.05 maximum by 50%.
    return .95f + .625f * (.5f + .5f * sin(phase * 2.0 * PI).toFloat())
}
