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

    private fun stableOverlap(start: Long, duration: Long): Boolean = (1..3).all { step ->
        val t = duration * step / 4
        val a = start + t
        val b = entry + t
        val left = out.blockPowers.mixLevel(a) ?: return@all false
        val right = next.blockPowers.mixLevel(b) ?: return@all false
        kotlin.math.abs(left - right) <= 6.0 && probe(out, a, "OUTRO") == Evidence.FULL &&
            probe(next, b, "INTRO") == Evidence.FULL
    }

    fun plan(diagnostic: (String) -> Unit, voices: MixVoices, score: (Long, Long, AutoMixProfile?) -> Double): MeloXAutoMixPlan? {
        if (settings.fallback == MeloXAutoMixFallback.Normal) {
            diagnostic("NORMAL_SELECTED")
            return null
        }
        val measured = measuredEnd()
        var end = measured
        val cap = when {
            settings.fallback == MeloXAutoMixFallback.ShortCrossfade -> if (earlyLine) 2_500L else 3_000L
            else -> min(20_000L, settings.fixedDurationMs)
        }

        // Do not accept a silent opening merely because a longer candidate moves the midpoint.
        if (earlyLine && firstVoice != null && firstVoice <= 1500 &&
            probe(next, entry + minimum / 2, "INTRO") == Evidence.NONE) {
            diagnostic("QUIET_INTRO entry=$entry reasons=$reasons")
            return null
        }
        var best = Evidence.NONE
        var chosen: MixChoice? = null
        fun energy(track: MeloXAutoMixTrackAnalysis, at: Long) = track.frameAt(at)?.energy?.toDouble() ?: 0.0
        var bestScore = Double.POSITIVE_INFINITY
        var duration = 0L
        var count = 0
        val exits = linkedSetOf(measured)
        if (lastLine != null && measured-lastLine < 3500 && out.durationMs-guard-measured >= 800)
            exits.add(min(out.durationMs-guard,measured+1600))
        for (exit in exits) {
            val limit = minOf(cap,exit-500,next.durationMs-entry-500)
            val outro = lastLine?.let { (exit-it).coerceAtLeast(0L) }
            var candidate = limit
            while (candidate >= minimum) {
                count++
                val a = probe(out, exit - candidate + candidate / 2, "OUTRO")
                val b = probe(next, entry + candidate / 2, "INTRO")
                val tier = minOf(a, b)
                val ceiling = when (tier) {
                    // Without a reliable grid, extend only when both sides have measured
                    // signal and compatible levels throughout the central overlap.
                    Evidence.FULL -> if (candidate > 4_000 && !stableOverlap(exit - candidate, candidate)) {
                        min(limit, 4_000L)
                    } else limit
                    Evidence.LEVEL -> min(limit, 3_000L)
                    Evidence.RMS -> min(limit, 2_000L)
                    Evidence.NONE -> 0L
                }
                if (tier >= best && candidate <= ceiling) {
                    val start = exit - candidate
                    val options = if (tier == Evidence.RMS) listOf(null) else mixChoices(
                        AutoMixProfile.forPair(out, next, start + candidate / 2, entry + candidate / 2, earlyLine,
                            useBands = tier == Evidence.FULL), candidate, outro?.let { candidate - it }, firstVoice,
                        energy(out, start) - energy(out, exit), energy(next, entry + candidate) - energy(next, entry),
                        pulse = 0.0, drift = 0.0, alignment = 1.0, phrase = false,
                        voiceLimited = vocalWindow(outro, firstVoice, cap) < cap)
                    for (raw in options) {
                        val choice = raw?.copy(profile = raw.profile.protected())
                        val window = choice?.strategy?.window ?: MixWindow.Crossfade
                        val penalty = score(start, candidate, choice?.profile)
                        if (!penalty.isFinite()) { note("QUALITY"); continue }
                        val cost = window.timing(candidate, window.target(if (choice?.strategy == AutoMixStrategy.VocalSafe) vocalWindow(outro, firstVoice, ceiling) else ceiling, 0.0, 0.0)) +
                            (choice?.penalty ?: 0.0) + penalty + .02*(exit-measured)/1000
                        if (tier > best || cost < bestScore) {
                            end = exit
                            best = tier
                            chosen = choice
                            duration = candidate
                            bestScore = cost
                        }
                    }
                }
                if (candidate == minimum) break
                candidate = max(minimum, candidate - 100L)
            }
        }
        val mode = when (best) {
            Evidence.FULL -> "acoustic"
            Evidence.LEVEL -> "level"
            Evidence.RMS -> "short-rms"
            Evidence.NONE -> if (count == 0) "TOO_SHORT" else "NO_VALID_CANDIDATE"
        }
        val quality = if (best == Evidence.NONE) null else MixContinuity(out,next).evaluate(
            end-duration,entry,duration,1f,1f,chosen?.profile,settings.fadeCurve)
        val edges = if (best == Evidence.NONE) null else voices.edges(end-duration,entry,duration,1f,1f,chosen?.profile)
        val risk = if (best == Evidence.NONE) null else voices.risk(end-duration,entry,duration,1f,1f,chosen?.profile)
        diagnostic("$mode candidates=$count strategy=${chosen?.strategy ?: AutoMixStrategy.Crossfade} selected=$duration end=$end lastAudible=${out.lastAudibleMs} lastLine=$lastLine " +
            "entry=$entry firstVoice=$firstVoice blocks=${out.blockPowers.size}/${next.blockPowers.size} reasons=$reasons $edges $quality windowRisk=${risk?.summary()}")
        if (best == Evidence.NONE) {
            if ("QUALITY" !in reasons) return null
            return MixContinuity(out,next).backup(settings,exits,entry,
                min(cap,next.durationMs-entry-500),voices,diagnostic)
        }
        val start = end - duration
        val choice = chosen
        return MeloXAutoMixPlan(durationMs = duration, outgoingStartMs = start, incomingStartMs = entry,
            usedSmartAnalysis = best != Evidence.RMS, beatIndependent = true, profile = choice?.profile, analysisMode = mode,
            estimatedOverlapMs = quality?.overlap ?: -1L,
            strategy = choice?.strategy ?: AutoMixStrategy.Crossfade)
    }
}
