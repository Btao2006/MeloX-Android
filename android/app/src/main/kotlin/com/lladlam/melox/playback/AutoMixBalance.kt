package com.lladlam.melox.playback

import kotlin.math.*

/** Wall-clock blend budget. Preloading, user bars, file bounds and the outgoing guard still win. */
internal fun mixBudget(requested: Long, preload: Long, quietTrim: Long, uncertain: Boolean,
                       measured: Boolean): Long {
    val horizon = if (uncertain && !measured) 7_000L else 32_000L
    return minOf(requested, horizon, (preload - quietTrim - 1200L).coerceAtLeast(0))
}

// For a metered pair, let an earlier musical boundary compete beyond the usual
// preferred window. Only the part with continuous shared energy earns this extension.
internal fun MixWindow.blendTiming(duration: Long, target: Double, limit: Long, measured: Boolean): Double {
    if (!measured || this == MixWindow.VocalSafe || this == MixWindow.Crossfade || limit <= high) {
        return timing(duration,target)
    }
    val top = min(limit, when (this) {
        MixWindow.Beat, MixWindow.Phrase -> 32_000L
        MixWindow.Outro -> 30_000L
        else -> 25_000L
    })
    val relaxed = min(top.toDouble(), target + (top-high)*.8)
    return .25 * abs(duration-relaxed)/relaxed + .5 * max(0.0,duration-top.toDouble())/top +
        .06 * max(0.0,low-duration.toDouble())/low
}

internal fun MixContinuity.Result.seamPenalty(duration: Long): Double {
    val thin = (1 - overlap / (duration * .30)).coerceIn(0.0,1.0)
    return min(1.0,hole/700.0) * min(1.0,max(0.0,dip-4)/5) * (.15 + .35*thin)
}

/** Equivalent quality should buy more *audible* mixing, not more time at zero gain.
 * No reward for padding a window with silence, weak runs or a supported duet. */
internal fun MixContinuity.Result.blendCost(duration: Long, risk: MixVoices.Risk): Double {
    val seam = seamPenalty(duration)
    if (firstShared < 0 || overlap < 300 || longestShared < 300) return seam
    val support = min(1.0, overlap / (duration*.32))
    val room = (1 - risk.supportedMs/650).coerceIn(0.0,1.0)
    val clarity = (1 - (risk.openingLoss + risk.bodyLoss + risk.tailLoss)/480).coerceIn(0.0,1.0)
    val reliable = support * room * clarity * (1 - min(1.0,hole/900.0))
    // Keep valuing a long, continuous shared section after the first five
    // seconds. Capped at .14: a musically unsafe candidate cannot buy admission.
    val sustained = .14 * ((min(overlap,longestShared*2) - 4000) / 7500.0).coerceIn(0.0,1.0)
    val useful = .13*min(1.0,overlap/5000.0) + .085*min(1.0,overlap/13000.0) +
        .045*min(1.0,longestShared/7000.0) + sustained
    val late = max(0.0,firstShared - min(2100.0,duration*.22))
    return seam + .08*min(1.0,late/3500) - reliable*useful
}

/** Keep the original (unscaled) pulse threshold: an aligned grid is not a drum detector. */
internal class MixBeatStats {
    private var weak = 0
    private var drifted = 0
    private var unaligned = 0
    private var eligible = 0
    fun record(pulse: Double, drift: Double, alignment: Double) {
        when {
            pulse < .39 -> weak++
            drift >= .25 -> drifted++
            alignment >= 1 -> unaligned++
            else -> eligible++
        }
    }
    override fun toString() = "beatPass=$eligible beatWeak=$weak beatDrift=$drifted beatOffGrid=$unaligned"
}

// Aim one scheduler tick at the actual entry instead of waiting for the next
// regular 250 ms (or screen-off 2000 ms) poll. Never start a deck before plan time.
internal fun mixWakeDelay(regular: Long, until: Long): Long =
    if (until <= 0) regular else min(regular, max(12L,until-6))

// Lyrics have their own handoff. A louder instrumental must not take the lyric
// panel from the outgoing singer, including short rests before the final word.
internal fun mixLyricsMayLead(oldSinging: Boolean, freshSinging: Boolean, untilLast: Long?,
                              untilFirst: Long?, outgoingGain: Float): Boolean {
    if (outgoingGain < .14f || untilLast == null || untilLast <= 0L) return true
    if (oldSinging) return false
    if (freshSinging || (untilFirst != null && untilFirst in 0L..200L)) return true
    return untilLast > 6000L && (untilFirst == null || untilFirst < untilLast)
}
