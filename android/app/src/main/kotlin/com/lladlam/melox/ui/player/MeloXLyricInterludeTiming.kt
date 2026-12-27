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
        val closing = (positionMs - countdownEndMs).toFloat() / (nextLyricMs - countdownEndMs)
        return 1f - lyricScrollEasing(closing)
    }
    return lyricScrollEasing((positionMs - startMs).toFloat() / motionMs)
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
