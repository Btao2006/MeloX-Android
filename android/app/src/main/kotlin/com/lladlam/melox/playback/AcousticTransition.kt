package com.lladlam.melox.playback

import kotlin.math.max
import kotlin.math.min

/** Per-pair, off the playback thread. Never infer silence from missing blocks or lyric gaps. */
internal class AcousticTransition(
    private val settings: MeloXAutoMixSettings,
    private val out: MeloXAutoMixTrackAnalysis,
    private val next: MeloXAutoMixTrackAnalysis,
    private val entry: Long,
    private val firstVoice: Long?,
    private val lastLine: Long?,
    private val earlyLine: Boolean,
) {
    private val reasons = linkedMapOf<String, Int>()
    private fun note(reason: String) { reasons[reason] = (reasons[reason] ?: 0) + 1 }
    private val minimum = MeloXAutoMixPlanner.MIN_DURATION_MS
    private val guard = MeloXAutoMixPlanner.HANDOFF_GUARD_MS

    // Same conservative 2s/bar ceiling as ordinary crossfade, not an uncertain BPM.
    // Require an unbroken quiet suffix, plus independent FFT and lyric bounds.
    private fun measuredEnd(): Long {
        val normal = out.durationMs - guard
        val power = out.blockPowers
        val budget = settings.tailCutBars.coerceIn(0, 8) * 2_000L
        if (budget <= guard || power.isEmpty() || power.size * 100L < out.durationMs - 100) return normal
        var boundary = power.size
        while (boundary > 0 && power[boundary - 1] in 0f..1e-6f &&
            boundary * 100L > out.durationMs - budget - 300) boundary--
        if (boundary == 0) return normal
        val protected = maxOf(boundary * 100L, out.lastAudibleMs, lastLine ?: 0L) + 250
        return max(out.durationMs - budget, protected).coerceAtMost(normal)
    }

    private enum class Evidence { NONE, RMS, LEVEL, FULL }

    private fun probe(track: MeloXAutoMixTrackAnalysis, t: Long, side: String): Evidence {
        val blocks = track.blockPowers
        val legacy = blocks.isEmpty()
        if (legacy) note("${side}_NO_POWER_DATA")
        else if (t < 200 || t / 100 + 2 >= blocks.size) {
            note("${side}_INSUFFICIENT_COVERAGE")
            return Evidence.NONE
        }
        var validEnergy = 0
        var signal = 0
        var spectrum = 0
        // A single silent 20ms frame (e.g. a drum rest) must not veto a whole fade.
        for (i in -2..2) {
            val time = t + i * 100L
            val frame = track.frameAt(time) ?: continue
            if (kotlin.math.abs(frame.timeMs - time) > 250 || !frame.energy.isFinite() || frame.energy < 0f) continue
            validEnergy++
            if (frame.energy == 0f) continue
            if (legacy) {
                if (frame.loudnessDb !in -55f..0f) continue
            } else {
                val p = blocks[(time / 100).toInt()]
                if (!p.isFinite() || p <= 1e-6f) continue
            }
            signal++
            if (frame.lowRatio in 0f..1f && frame.midRatio in 0f..1f && frame.highRatio in 0f..1f &&
                frame.lowRatio + frame.midRatio + frame.highRatio > 0f) spectrum++
        }
        if (signal < 3 || (!legacy && blocks.mixLevel(t)?.isFinite() != true)) {
            note(if (validEnergy < 3) "${side}_INVALID_ENERGY" else "QUIET_$side")
            return Evidence.NONE
        }
        if (legacy) return Evidence.RMS
        if (spectrum < 3) {
            note("${side}_INVALID_SPECTRUM")
            return Evidence.LEVEL
        }
        return Evidence.FULL
    }

    fun plan(diagnostic: (String) -> Unit, score: (Long, Long) -> Double): MeloXAutoMixPlan? {
        if (settings.fallback == MeloXAutoMixFallback.Normal) {
            diagnostic("NORMAL_SELECTED")
            return null
        }
        val end = measuredEnd()
        val cap = when {
            earlyLine -> 2_500L
            settings.fallback == MeloXAutoMixFallback.ShortCrossfade -> 3_000L
            else -> min(4_000L, settings.fixedDurationMs)
        }
        val limit = minOf(cap, end - 500, next.durationMs - entry - 500,
            firstVoice?.let { max(minimum, it - 200) } ?: cap,
            lastLine?.let { max(minimum, end - it) } ?: cap)
        var best = Evidence.NONE
        var bestScore = Double.POSITIVE_INFINITY
        var duration = 0L
        var count = 0
        var candidate = limit
        while (candidate >= minimum) {
            count++
            val a = probe(out, end - candidate + candidate / 2, "OUTRO")
            val b = probe(next, entry + candidate / 2, "INTRO")
            val tier = minOf(a, b)
            val ceiling = when (tier) {
                Evidence.FULL -> limit
                Evidence.LEVEL -> min(limit, 3_000L)
                Evidence.RMS -> min(limit, 2_000L)
                Evidence.NONE -> 0L
            }
            if (tier >= best && candidate <= ceiling) {
                val penalty = if (tier == Evidence.FULL) score(end - candidate, candidate) else 0.0
                val cost = .30 * (ceiling - candidate) / ceiling + if (penalty.isFinite()) penalty else 1.0
                if (tier > best || cost < bestScore) {
                    best = tier
                    duration = candidate
                    bestScore = cost
                }
            }
            if (candidate == minimum) break
            candidate = max(minimum, candidate - 100L)
        }
        val mode = when (best) {
            Evidence.FULL -> "acoustic"
            Evidence.LEVEL -> "level"
            Evidence.RMS -> "short-rms"
            Evidence.NONE -> if (count == 0) "TOO_SHORT" else "NO_VALID_CANDIDATE"
        }
        diagnostic("$mode candidates=$count end=$end lastAudible=${out.lastAudibleMs} lastLine=$lastLine " +
            "entry=$entry firstVoice=$firstVoice blocks=${out.blockPowers.size}/${next.blockPowers.size} reasons=$reasons")
        if (best == Evidence.NONE) return null
        val start = end - duration
        val profile = when (best) {
            Evidence.RMS -> null // No K powers: use a bounded ordinary envelope, never estimate EQ or dB trim.
            else -> AutoMixProfile.forPair(out, next, start + duration / 2, entry + duration / 2, earlyLine,
                useBands = best == Evidence.FULL)
        }
        return MeloXAutoMixPlan(durationMs = duration, outgoingStartMs = start, incomingStartMs = entry,
            usedSmartAnalysis = best != Evidence.RMS, beatIndependent = true, profile = profile, analysisMode = mode)
    }
}
