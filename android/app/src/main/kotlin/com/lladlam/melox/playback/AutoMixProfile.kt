package com.lladlam.melox.playback

import kotlin.math.*

/** Frozen for one handoff; tempo integration deliberately stays on the original clock. */
data class AutoMixProfile(
    val center: Double,
    val differenceDb: Double,
    val bass: Double,
    val mid: Double,
    val treble: Double,
    val tailMix: Double = 0.0,
    val lowCenter: Double = center,
    val highCenter: Double = center,
    val spanMs: Long = 0,
    val entryLift: Double = 0.0,
    val release: Double = 0.0,
    val firstMs: Long = -1,
    val lastMs: Long = -1,
    val protectWords: Boolean = false,
) {
    fun time(progress: Double): Double = warp(progress, center)

    private fun warp(progress: Double, center: Double): Double {
        val p = progress.coerceIn(0.0, 1.0)
        val a = p * (1 - center)
        return a / (a + (1 - p) * center)
    }

    fun gains(progress: Double, curve: MeloXAutoMixFadeCurve): MeloXAutoMixEnvelope.Gains {
        val u = time(progress)
        val base = if (spanMs == 0L) MeloXAutoMixEnvelope.gains(u, curve) else {
            // Independent pickup and release. The short pickup is only a fraction of the
            // incoming deck; the body still fades across the entire musical window.
            val p = progress.coerceIn(0.0, 1.0)
            val attack = when {
                protectWords && firstMs in 0..180 -> 535.0
                protectWords && firstMs in 181..750 -> 670.0
                else -> 980.0
            }
            val pickup = smooth(p * spanMs / attack)
            val body = MeloXAutoMixEnvelope.gains(warp(p, center - release), curve).incoming
            // Give long instrumental blends an audible shoulder well before the body
            // reaches its centre. Keep bass out of this initial high/mid introduction.
            val shoulder = if (protectWords && spanMs >= 6000 && (firstMs < 0 || firstMs > 1800)) {
                val amount = if (lastMs > 0) .145 else .205
                amount * smooth(p * spanMs / min(2350.0, spanMs * .20))
            } else 0.0
            val early = max(entryLift * pickup, shoulder)
            val right = body + early * (1 - body)
            val fading = MeloXAutoMixEnvelope.gains(warp(p, center + tailMix * .15), curve).outgoing
            // A continuous lower envelope, not an instantaneous boost at the word.
            val hold = if (protectWords && lastMs > 0) .66 * smooth((1-p)*spanMs/1250.0) else 0.0
            val left = max(fading.toDouble(), hold * (1-smooth((p*spanMs-lastMs)/1450.0)))
            val norm = max(1.0, hypot(left.toDouble(), right))
            MeloXAutoMixEnvelope.Gains((left / norm).toFloat(), (right / norm).toFloat())
        }
        val overlap = 4 * u * (1 - u)
        val trim = 10.0.pow(-min(4.0, abs(differenceDb) * .35) * overlap / 20).toFloat()
        return if (differenceDb > 0) base.copy(outgoing = base.outgoing * trim)
        else base.copy(incoming = base.incoming * trim)
    }

    private fun smooth(value: Double): Double {
        val x = value.coerceIn(0.0, 1.0)
        return x*x*(3-2*x)
    }

    internal fun eq(progress: Double): Pair<MeloXAutoMixEqualizerEnvelope.Gains, MeloXAutoMixEqualizerEnvelope.Gains> {
        val ms = progress * spanMs
        fun focus(anchor: Long) = if (anchor < 0) 0.0 else smooth(1 - abs(ms - anchor) / 1450.0)
        val old = focus(lastMs)
        val fresh = focus(firstMs)
        val l = smooth((warp(progress, lowCenter) - .24) / .52)
        val m = smooth((time(progress) - .22) / .56)
        val h = smooth(warp(progress, highCenter) / (if (protectWords) .71 else .85))
        // During the outgoing word release, leave the old consonants in front of
        // the new backing track; return continuously to flat by the endpoint.
        val backingDuck = if (protectWords) 2.8 else 1.0
        return MeloXAutoMixEqualizerEnvelope.Gains(-12*l*bass, -(4*m*(1-.80*old) + 1.5*fresh*(1-old)*smooth(ms/650))*mid, -1.5*h*treble) to
            MeloXAutoMixEqualizerEnvelope.Gains(-12*(1-l)*bass, -(2.5*(1-m)*(1-.90*fresh) + backingDuck*old*(1-fresh)*smooth((spanMs-ms)/650))*mid, -(1-h)*treble)
    }

    companion object {
        internal fun forPair(
            out: MeloXAutoMixTrackAnalysis, next: MeloXAutoMixTrackAnalysis,
            outCenter: Long, nextCenter: Long, earlyLine: Boolean, useBands: Boolean = true,
        ): AutoMixProfile {
            val a = out.blockPowers.mixLevel(outCenter)
            val b = next.blockPowers.mixLevel(nextCenter)
            val delta = if (a != null && b != null && abs(a - b) >= 1) (a - b).coerceIn(-12.0, 12.0) else 0.0
            val center = (.5 - delta * .009).coerceIn(.40, .60)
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
