package com.lladlam.melox.playback

import kotlin.math.*

/** Estimate power, not post-mixer LUFS. Never compare a normalized frame to K power. */
internal class MixContinuity(private val a: MeloXAutoMixTrackAnalysis, private val b: MeloXAutoMixTrackAnalysis) {
    private val metered = a.blockPowers.size >= 4 && b.blockPowers.size >= 4
    private fun power(track: MeloXAutoMixTrackAnalysis, ms: Long, frame: MeloXAutoMixFrame?): Double {
        if (!metered) return (frame?.energy?.toDouble() ?: 0.0).coerceIn(0.0,1.0).let { it*it }
        val data = track.blockPowers
        val i = (ms / 100).toInt().coerceIn(0,data.lastIndex)
        var sum = 0.0
        val begin = max(0,i-1)
        val end = min(data.lastIndex,i+1)
        for (j in begin..end) sum += data[j]
        return if (sum.isFinite()) max(0.0,sum/(end-begin+1)) else 0.0
    }
    private fun band(f: MeloXAutoMixFrame?, eq: MeloXAutoMixEqualizerEnvelope.Gains?): Double {
        if (f == null || eq == null || eq.isFlat) return 1.0
        val sum = f.lowRatio + f.midRatio + f.highRatio
        if (!sum.isFinite() || sum < .01) return 1.0
        // Peaking filters cover only part of each analysis band.
        return .5 + .5 * (f.lowRatio*10.0.pow(eq.low/10) + f.midRatio*10.0.pow(eq.mid/10) +
            f.highRatio*10.0.pow(eq.high/10))/sum
    }
    fun levels(x: Long, y: Long, gains: MeloXAutoMixEnvelope.Gains, profile: AutoMixProfile?, p: Double): MeloXAutoMixEnvelope.Gains {
        val l = a.frameAt(x)
        val r = b.frameAt(y)
        val eq = profile?.eq(p)
        val left = sqrt(power(a,x,l)*band(l,eq?.first))*gains.outgoing
        val right = sqrt(power(b,y,r)*band(r,eq?.second))*gains.incoming
        val ref = maxOf(left,right,if (metered) .001 else .015)
        return MeloXAutoMixEnvelope.Gains((left/ref).toFloat(),(right/ref).toFloat())
    }
    data class Result(val cost: Double, val overlap: Long, val hole: Long, val dip: Double,
                      val slope: Double, val up: LongArray, val down: LongArray,
                      val firstShared: Long = -1, val longestShared: Long = 0) {
        override fun toString() = "estimatedOverlapMs=$overlap lowRunMs=$hole dipDb10=${(dip*10).toInt()} maxGainPerSec100=${(slope*100).toInt()} firstSharedMs=$firstShared longestSharedMs=$longestShared inMs=${up.joinToString()} outMs=${down.joinToString()}"
    }
    fun evaluate(start: Long, entry: Long, duration: Long, outRate: Float, inRate: Float,
                 profile: AutoMixProfile?, curve: MeloXAutoMixFadeCurve, coarse: Boolean = false): Result {
        val up = LongArray(5) { -1 }
        val down = LongArray(5) { -1 }
        val marks = floatArrayOf(.10f,.25f,.50f,.70f,.90f)
        var t = 0L
        var prev = MeloXAutoMixEnvelope.Gains(1f,0f)
        var overlap = 0L
        var firstShared = -1L
        var sharedRun = 0L
        var longestShared = 0L
        var run = 0L
        var hole = 0L
        var slope = 0.0
        var dip = 0.0
        var loss = 0.0
        val floor = if (metered) 1e-6 else .000225
        while (t < duration) {
            val nearWord = profile != null && (abs(t-profile.firstMs)<350 || abs(t-profile.lastMs)<350)
            val dt = min(duration-t, if (coarse) 350L else if (nearWord || t<1500 || duration-t<1500) 25L else 100L)
            t += dt
            val p = t.toDouble()/duration
            val g = profile?.gains(p,curve) ?: MeloXAutoMixEnvelope.gains(p,curve)
            for (i in marks.indices) {
                if (up[i]<0 && g.incoming>=marks[i]) up[i]=t
                if (down[i]<0 && g.outgoing<=marks[i]) down[i]=t
            }
            slope = max(slope,1000.0*max(abs(g.incoming-prev.incoming),abs(g.outgoing-prev.outgoing))/dt)
            prev=g
            val x=start+MeloXAutoMixEnvelope.contentDuration(duration,1f,outRate,p).toLong()
            val y=entry+MeloXAutoMixEnvelope.contentDuration(duration,inRate,1f,p).toLong()
            val l=a.frameAt(x)
            val r=b.frameAt(y)
            val rawL=power(a,x,l)
            val rawR=power(b,y,r)
            val eq=profile?.eq(p)
            val left=rawL*band(l,eq?.first)*g.outgoing*g.outgoing
            val right=rawR*band(r,eq?.second)*g.incoming*g.incoming
            val ref=max(rawL,rawR)
            if (min(left,right) > max(floor,.018*ref)) {
                overlap += dt
                sharedRun += dt
                // A transient alone must not earn an early-entry bonus.
                if (sharedRun >= 300 && firstShared < 0) firstShared = t - sharedRun
                longestShared = max(longestShared, sharedRun)
            } else sharedRun = 0
            // Respect different master levels: a quiet outgoing master at t=0 is
            // not a hole relative to an incoming master that has not faded in yet.
            val target = rawL*(1-p) + rawR*p
            val db=10*log10((target+floor)/(left+right+floor))
            dip=max(dip,db)
            run=if (db>6 || left+right<floor) run+dt else 0L
            hole=max(hole,run)
            loss+=dt*(max(0.0,db-3.0)+max(0.0,-db-1.0))
        }
        val fraction = overlap.toDouble()/duration
        val cost=.04*loss/duration + .26*min(2.0,hole/1000.0) +
            1.25*max(0.0,.23-fraction) + .14*max(0.0,1-overlap/1200.0) * min(1.0,duration/4500.0) +
            .19*max(0.0,.43-overlap.toDouble()/duration) + .24*max(0.0,slope-max(.80,2400.0/duration))
        return Result(cost,overlap,hole,dip,slope,up,down,firstShared,longestShared)
    }

    // Natural playback keeps the real file tail and starts the following file at zero.
    // Estimate only the seam: gap length and level discontinuity in neighbouring blocks.
    // Do not treat missing block coverage as silence.
    fun naturalCost(): Double {
        if (!metered || a.blockPowers.size * 100L < a.durationMs - 100 ||
            b.blockPowers.size * 100L < min(4000L,b.durationMs) - 100) return .48
        fun edge(data: FloatArray, backwards: Boolean): Pair<Int,Double>? {
            var gap = 0
            var level = 0.0
            var n = 0
            for (i in 0 until min(data.size,40)) {
                val p = data[if (backwards) data.lastIndex-i else i].toDouble()
                if (!p.isFinite() || p < 0) return null
                if (n == 0 && p <= 1e-6) { gap += 100; continue }
                level += p
                if (++n == 4) break
            }
            return gap to (level / max(1,n))
        }
        val l = edge(a.blockPowers,true) ?: return .48
        val r = edge(b.blockPowers,false) ?: return .48
        val jump = abs(10*log10((l.second+1e-6)/(r.second+1e-6)))
        return .29 + .20*min(1.0,(l.first+r.first)/1600.0) + .16*min(1.0,jump/12) +
            .08*min(1.0,min(l.second,r.second)/.002)
    }
}

internal class MixLeadLatch {
    private var since = -1L
    fun update(ms: Long, p: Double, level: MeloXAutoMixEnvelope.Gains, old: Boolean, fresh: Boolean): Boolean {
        if (p >= .93) return true
        val margin = if (old && !fresh) .20 else if (fresh && !old) .025 else .09
        if (p < .10 || level.incoming < .20 || level.incoming < level.outgoing + margin) {
            since = -1L
            return false
        }
        if (since < 0) since=ms
        return ms-since >= 280L
    }
}
