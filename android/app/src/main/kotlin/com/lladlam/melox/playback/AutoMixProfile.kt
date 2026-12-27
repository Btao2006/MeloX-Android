package com.lladlam.melox.playback

import kotlin.math.*

/** Frozen for one handoff; tempo integration deliberately stays on the original clock. */
data class AutoMixProfile(
    val center: Double,
    val differenceDb: Double,
    val bass: Double,
    val mid: Double,
    val treble: Double,
) {
    fun time(progress: Double): Double {
        val p = progress.coerceIn(0.0, 1.0)
        val a = p * (1 - center)
        return a / (a + (1 - p) * center)
    }

    fun gains(progress: Double, curve: MeloXAutoMixFadeCurve): MeloXAutoMixEnvelope.Gains {
        val u = time(progress)
        val base = MeloXAutoMixEnvelope.gains(u, curve)
        val overlap = 4 * u * (1 - u)
        val trim = 10.0.pow(-min(4.0, abs(differenceDb) * .35) * overlap / 20).toFloat()
        return if (differenceDb > 0) base.copy(outgoing = base.outgoing * trim)
        else base.copy(incoming = base.incoming * trim)
    }

    internal fun eq(progress: Double): Pair<MeloXAutoMixEqualizerEnvelope.Gains, MeloXAutoMixEqualizerEnvelope.Gains> {
        val (out, next) = MeloXAutoMixEqualizerEnvelope.gains(time(progress))
        fun scale(g: MeloXAutoMixEqualizerEnvelope.Gains) = MeloXAutoMixEqualizerEnvelope.Gains(
            g.low * bass, g.mid * mid, g.high * treble,
        )
        return scale(out) to scale(next)
    }

    companion object {
        internal fun forPair(
            out: MeloXAutoMixTrackAnalysis, next: MeloXAutoMixTrackAnalysis,
            outCenter: Long, nextCenter: Long, earlyLine: Boolean, useBands: Boolean = true,
        ): AutoMixProfile {
            val a = out.blockPowers.mixLevel(outCenter)
            val b = next.blockPowers.mixLevel(nextCenter)
            val delta = if (a != null && b != null && abs(a - b) >= 1) (a - b).coerceIn(-12.0, 12.0) else 0.0
            val center = (.5 - delta * .014 - if (earlyLine) .12 else 0.0).coerceIn(.30, if (earlyLine) .42 else .70)
            if (!useBands) return AutoMixProfile(center, delta, 0.0, 0.0, 0.0)
            fun crowd(band: (MeloXAutoMixFrame) -> Float): Double {
                fun mean(track: MeloXAutoMixTrackAnalysis, centerMs: Long) = (-5..5).sumOf { step ->
                    val frame = track.frameAt(centerMs + 150L * step)
                    if (frame == null || !frame.energy.isFinite() || frame.energy < .025f || !band(frame).isFinite()) 0.0 else band(frame).toDouble().coerceIn(0.0, 1.0)
                } / 11
                return min(mean(out, outCenter), mean(next, nextCenter))
            }
            return AutoMixProfile(
                center, delta,
                (crowd { it.lowRatio } / .45).coerceIn(0.0, 1.0),
                (crowd { it.midRatio } / .65).coerceIn(0.0, 1.0),
                (crowd { it.highRatio } / .35).coerceIn(0.0, 1.0),
            )
        }
    }
}
