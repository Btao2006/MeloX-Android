package com.lladlam.melox.playback

import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic A/B inputs only. Timing, BPM and contour deltas are numeric traces;
 * neither audio, word contents, exact word intervals nor real level blocks are replayed. */
class AutoMixEarlierEntryTest {
    private data class Case(val bpm: Double, val next: Double, val end: Long, val last: Long,
                            val first: Long, val anchor: Long, val pulse: Float, val drop: Double,
                            val rise: Double, val confidence: Double)

    private val cases = listOf(
        Case(81.9706,127.3448,227990,221058,569,3930,.0744f,.8264,.0996,.2633),
        Case(127.3448,79.5666,227610,207116,15551,12110,.1468f,.2932,.139,.2633),
        Case(79.5666,130.4348,362470,301710,588,10390,.1215f,.9632,.3008,.3126),
        Case(130.4348,150.0,203830,203209,300,1500,.0837f,.242,.0773,.3032),
        Case(150.0,107.4299,152740,150460,2210,4500,.1186f,.823,.4496,.3032),
        // The checked fallback had no contour summary: use an explicit quiet-tail/intro fixture.
        Case(107.4299,124.8572,183830,153375,16920,5000,.05f,.8,.35,.2528),
        Case(124.8572,104.7791,240370,235560,17920,19850,.1515f,.2418,.7842,.2528),
        Case(104.7791,105.3851,202270,194379,2093,9650,.0626f,.966,.66,.2761),
        Case(105.3851,80.7152,180350,169558,16707,19590,.1125f,.9196,.1427,.2761),
        Case(80.7152,130.9966,185643,184343,0,3643,.0766f,.5874,.5036,.2992),
    )

    private fun track(c: Case, next: Boolean, quiet: Boolean): MeloXAutoMixTrackAnalysis {
        val tempo = if (next) c.next else c.bpm
        val length = if (next) 228000L else c.end+700
        val beats = LongArray((length*tempo/60000).toInt()) { (it*60000/tempo).toLong() }
        fun level(t: Long): Float {
            val x = if (next) t else c.end-t
            val delta = if (next) c.rise else c.drop
            if (quiet && x < (if (next) 3100L else 2200L)) return 0f
            return (.085 + delta*(x.toDouble()/c.anchor).coerceIn(0.0,1.0)).coerceAtMost(.98).toFloat()
        }
        val frames = (0L..length step 100L).map { t ->
            MeloXAutoMixFrame(t,level(t),.41f,.42f,.17f,if (t%2000 == 0L) .7f else .12f,c.pulse)
        }
        return MeloXAutoMixTrackAnalysis(tempo,c.confidence,if (quiet && next) 3100L else 0L,
            if (next) length else c.end-250,beats,beats.filterIndexed { i,_ -> i%4==0 }.toLongArray(),
            beats.filterIndexed { i,_ -> i%16==0 }.toLongArray(),frames,length,
            FloatArray((length/100).toInt()) { val s = level(it*100L); .025f*s*s })
    }

    @Test fun tenTimingFixturesKeepEntryAndGuard() {
        val settings = MeloXAutoMixSettings(transitionBars=16,fixedDurationMs=5000)
        cases.forEachIndexed { i,c ->
            val a = track(c,false,i==5)
            val b = track(c,true,i==5)
            val old = listOf(c.last-5000..c.last)
            val fresh = listOf(c.first..c.first+5000)
            val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(settings,a,b,c.first,c.last,old,fresh))
            assertTrue(plan.incomingStartMs == 0L)
            if (!plan.performsTransition) {
                println("AB ${i+1} natural 0 0 0 0 0 0")
                return@forEachIndexed
            }
            val dur = plan.durationMs
            val end = plan.outgoingStartMs + MeloXAutoMixEnvelope.contentDuration(dur,1f,plan.outgoingEndRate).toLong()
            assertTrue(end <= c.end+1 && dur in 1500L..32000L)
            val q = MixContinuity(a,b).evaluate(plan.outgoingStartMs,0,dur,plan.outgoingEndRate,
                plan.incomingStartRate,plan.profile,settings.fadeCurve)
            val risk = MixVoices(a,b,old,fresh,settings.fadeCurve).risk(plan.outgoingStartMs,0,
                dur,plan.outgoingEndRate,plan.incomingStartRate,plan.profile)
            println("AB ${i+1} ${plan.strategy} $dur ${q.overlap} ${q.hole} ${(q.dip*10).toInt()} ${risk.exposedMs.toInt()} ${q.up[0]}")
            assertTrue(q.cost.isFinite() && q.up[0] >= 0)
        }
    }
}
