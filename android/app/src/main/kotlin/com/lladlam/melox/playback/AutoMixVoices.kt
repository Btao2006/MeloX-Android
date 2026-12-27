package com.lladlam.melox.playback

import kotlin.math.*

/** Timed text is evidence, not a stem detector. Use each deck's integrated media clock. */
internal class MixVoices(private val out: MeloXAutoMixTrackAnalysis, private val next: MeloXAutoMixTrackAnalysis,
    private val a: List<LongRange>, private val b: List<LongRange>, private val curve: MeloXAutoMixFadeCurve) {
    data class Risk(val simultaneousMs: Long = 0, val exposedMs: Double = 0.0, val lostMs: Double = 0.0,
                    val supportedMs: Double = 0.0, val openingLoss: Double = 0.0,
                    val bodyLoss: Double = 0.0, val tailLoss: Double = 0.0) {
        val cost get() = exposedMs / 1600 + lostMs / 1800 + openingLoss / 1050 + bodyLoss / 1700 + tailLoss / 1600
        fun veto(duration: Long): String? = when {
            // Keep a last-resort minimum blend for two unavoidable, supported
            // voices. Longer candidates must earn their extra exposure.
            duration <= MeloXAutoMixPlanner.MIN_DURATION_MS -> null
            supportedMs > 600 && exposedMs > 900 -> "duet"
            supportedMs > 390 && exposedMs > 500 && openingLoss > 55 -> "covered-entry"
            else -> null
        }
        fun summary() = "${supportedMs.toInt()}/${exposedMs.toInt()}/${lostMs.toInt()}/${openingLoss.toInt()}/${bodyLoss.toInt()}/${tailLoss.toInt()}"
    }
    fun edges(start: Long, entry: Long, duration: Long, outRate: Float, inRate: Float,
              profile: AutoMixProfile?): MixEdges {
        fun strength(track: MeloXAutoMixTrackAnalysis, at: Long): Double {
            val f = track.frameAt(at) ?: return 0.0
            if (!f.midRatio.isFinite() || !f.energy.isFinite()) return .45
            return sqrt((f.energy*5.0).coerceIn(0.0,1.0)*(f.midRatio*2.5).coerceIn(0.0,1.0))
        }
        fun gains(p: Double) = profile?.gains(p,curve) ?: MeloXAutoMixEnvelope.gains(p,curve)
        val first = b.firstOrNull()?.first?.takeIf { it >= entry && it-entry < MeloXAutoMixEnvelope.contentDuration(duration,inRate,1f) }
        val last = a.lastOrNull()?.last?.takeIf { it > start }
        val r = first?.let { gains(MeloXAutoMixEnvelope.progress(it-entry,duration,inRate,1f)).incoming.toDouble() }
        val l = last?.let { gains(MeloXAutoMixEnvelope.progress(it-start,duration,1f,outRate)).outgoing.toDouble() }
        return MixEdges(r ?: -1.0,l ?: -1.0,
            // A zero-time onset always starts at zero gain. Its audible pickup
            // is scored by the opening/body windows, not a constant penalty.
            first?.takeIf { it > entry }?.let { strength(next,it+80) } ?: 0.0,
            last?.let { strength(out,it-120) } ?: 0.0)
    }
    fun risk(start: Long, entry: Long, duration: Long, outRate: Float, inRate: Float,
             profile: AutoMixProfile?, step: Long = 100L): Risk {
        if ((a.isEmpty() || start >= a.last().last) &&
            (b.isEmpty() || entry + duration * 1.15 < b.first().first)) return Risk()
        var exposed = 0.0
        var lost = 0.0
        var overlap = 0L
        var supported = 0.0
        val first = b.firstOrNull()?.first
        val last = a.lastOrNull()?.last
        var openingLoss = 0.0
        var bodyLoss = 0.0
        var tailLoss = 0.0
        var t = 0L
        while (t < duration) {
            val dt = min(if (step <= 100 && t < 850) 50L else step, duration - t)
            val p = (t + dt * .5) / duration
            t += dt
            val x = start + MeloXAutoMixEnvelope.contentDuration(duration, 1f, outRate, p).toLong()
            val y = entry + MeloXAutoMixEnvelope.contentDuration(duration, inRate, 1f, p).toLong()
            val leftVoice = a.singing(x)
            val rightVoice = b.singing(y)
            if (!leftVoice && !rightVoice) continue
            if (leftVoice && rightVoice) overlap += dt
            val gains = profile?.gains(p, curve) ?: MeloXAutoMixEnvelope.gains(p, curve)
            val eq = profile?.eq(p)
            fun presence(f: MeloXAutoMixFrame?): Double {
                if (f == null || !f.midRatio.isFinite() || !f.energy.isFinite()) return 0.0
                return sqrt((f.energy * 4.0).coerceIn(0.0,1.0) * (f.midRatio * 2.0).coerceIn(0.0,1.0))
            }
            val left = if (leftVoice) presence(out.frameAt(x)) else 0.0
            val right = if (rightVoice) presence(next.frameAt(y)) else 0.0
            supported += dt * min(left,right)
            val l = gains.outgoing * 10.0.pow((eq?.first?.mid ?: 0.0) / 20)
            val r = gains.incoming * 10.0.pow((eq?.second?.mid ?: 0.0) / 20)
            exposed += dt * min(left*l, right*r) * 2 * (1 - abs(l-r)*.5)
            lost += dt * (left * max(0.0,.48-l) + right * max(0.0,.48-r))
            // Score the audible window, not just the zero-gain instant at t=0.
            // Matching mid-band energy can mask a word even without a second lyric.
            if (first != null && rightVoice && y-first in 0L..799L) {
                val backing = presence(out.frameAt(x)) * l
                val miss = dt * right * max(0.0,.38 + .23*backing - r)
                if (y-first < 300) openingLoss += miss else bodyLoss += miss
            }
            if (last != null && leftVoice && last-x in 0L..799L) {
                val backing = presence(next.frameAt(y)) * r
                tailLoss += dt * left * max(0.0,.48 + .28*backing - l)
            }
        }
        return Risk(overlap, exposed, lost, supported, openingLoss, bodyLoss, tailLoss)
    }
}

internal fun List<LongRange>.singing(t: Long) = binarySearch { when {
        t < it.first -> 1
        t > it.last -> -1
        else -> 0
    } } >= 0
