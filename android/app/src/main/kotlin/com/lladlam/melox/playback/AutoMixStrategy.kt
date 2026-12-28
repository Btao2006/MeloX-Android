package com.lladlam.melox.playback

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Primary musical objective. Loudness compensation and vocal protection can coexist with any mix. */
enum class AutoMixStrategy { Beat, Phrase, EQ, Energy, Outro, VocalSafe, Crossfade }

internal data class MixChoice(val strategy: AutoMixStrategy, val profile: AutoMixProfile, val penalty: Double)

/** Times are wall-clock offsets in the candidate, not source timestamps. */
internal fun mixChoices(
    base: AutoMixProfile, duration: Long, voiceOutUntil: Long?, voiceInFrom: Long?,
    drop: Double, rise: Double, pulse: Double, drift: Double, alignment: Double, phrase: Boolean, voiceLimited: Boolean = false,
): List<MixChoice> {
    val outgoingVoice = voiceOutUntil?.coerceIn(0L, duration) ?: 0L
    val incomingVoice = voiceInFrom?.coerceIn(0L, duration) ?: duration
    val conflict = max(0L, outgoingVoice - incomingVoice)
    val crowd = maxOf(base.mid, base.bass, base.treble)
    val strategies = buildList {
        if (conflict > 0 || voiceLimited) add(AutoMixStrategy.VocalSafe)

        if (drop > .10 && rise > .035) add(AutoMixStrategy.Outro)
        if (crowd >= .87) add(AutoMixStrategy.EQ)
        if (pulse >= .39 && drift < .25 && alignment < 1) add(AutoMixStrategy.Beat)
        if (phrase) add(AutoMixStrategy.Phrase)
        add(AutoMixStrategy.Energy)
    }
    return strategies.map { strategy ->
        val target = when (strategy) {
            AutoMixStrategy.Outro -> base.center + (rise - drop) * .30
            AutoMixStrategy.Beat -> .5
            AutoMixStrategy.Phrase -> .5 + (base.center - .5) * .5
            else -> base.center
        }
        // Timed words do not set the deck clock. Small, slew-limited pickup only.
        val early = voiceInFrom != null && incomingVoice < duration * .40
        val center = target.coerceIn(.39, .60) - if (early) .018 else 0.0
        val adjusted = if (strategy == AutoMixStrategy.EQ) base.copy(center = center,
            bass = min(1.0, 1.25 * base.bass), mid = min(1.0, 1.25 * base.mid),
            treble = min(1.0, 1.25 * base.treble)) else base.copy(center = center)
        val tail = when (strategy) {
            AutoMixStrategy.Outro -> .38
            AutoMixStrategy.VocalSafe -> .26
            AutoMixStrategy.Energy -> .22
            else -> .15
        }
        val profile = adjusted.copy(spanMs = duration, tailMix = tail,
            entryLift = if (!early) 0.0 else (if (conflict > 0) .14 else .39) *
                (1 - incomingVoice / (duration * .40)) * min(1.0, duration / 3500.0),
            release = when (strategy) {
                AutoMixStrategy.Outro -> (.04 + drop * .06).coerceIn(.04, .095)
                AutoMixStrategy.Energy -> .055
                AutoMixStrategy.EQ -> .045
                else -> .02
            },
            firstMs = voiceInFrom?.takeIf { it in 0L until duration } ?: -1L,
            lastMs = voiceOutUntil?.takeIf { it in 1L..duration } ?: -1L,
            lowCenter = if (strategy == AutoMixStrategy.Beat) .50 else (.35 * center + .28).coerceIn(.25, .64),
            highCenter = min(.40, center * .72),
            mid = if (early && adjusted.mid > 0) max(.65, adjusted.mid) else adjusted.mid)
        val fit = when (strategy) {
            AutoMixStrategy.Beat -> -.17 * pulse * (1 - drift) * min(1.0, duration / 12000.0)
            AutoMixStrategy.Phrase -> -.06
            AutoMixStrategy.Outro -> -.155 * min(1.0, drop + rise)
            AutoMixStrategy.EQ -> -.11 * crowd
            AutoMixStrategy.Energy -> .08 * abs(drop - rise)
            AutoMixStrategy.VocalSafe -> if (conflict > 0) -.045 else .045
            AutoMixStrategy.Crossfade -> 0.0
        }
        MixChoice(strategy, profile, fit)
    }
}

// Soft preferences, never floors: media length, vocal clearance and bar budget win.
internal enum class MixWindow(val low: Long, val high: Long, val rhythm: Double) {
    Beat(8000, 24000, 1.0), Phrase(8000, 24000, .55), EQ(5000, 16000, .22),
    Energy(6000, 16000, .32), Outro(6000, 20000, .15), VocalSafe(1500, 8000, .10),
    Crossfade(3000, 6000, 0.0);

    fun target(limit: Long, strength: Double, residual: Double): Double {
        val pressure = rhythm * strength * (residual / .12).coerceIn(0.0, 1.0)
        return min(limit.toDouble(), high - (high - low) * pressure)
    }

    fun timing(duration: Long, target: Double): Double =
        .29 * abs(duration - target) / target + .65 * max(0.0, duration - high.toDouble()) / high +
        .06 * max(0.0, min(low.toDouble(), target) - duration) / min(low.toDouble(), target)
}

internal val AutoMixStrategy.window get() = MixWindow.valueOf(name)

// Conservative interval between last outgoing and first incoming timed lyric.
// Neither a lone lyric nor excess midrange establishes simultaneous singing.
internal fun vocalWindow(outroMs: Long?, introMs: Long?, budget: Long): Long {
    if (outroMs == null || introMs == null) return budget
    return (max(0L, outroMs) + max(0L, introMs) - 200L)
        .coerceAtLeast(MeloXAutoMixPlanner.MIN_DURATION_MS).coerceAtMost(budget)
}
