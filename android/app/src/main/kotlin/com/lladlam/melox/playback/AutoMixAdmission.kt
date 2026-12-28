package com.lladlam.melox.playback

import kotlin.math.*

// A negative gain here means the word lies outside the overlap, not that it was muted.
internal data class MixEdges(val first: Double = -1.0, val last: Double = -1.0,
                             val firstWeight: Double = 0.0, val lastWeight: Double = 0.0) {
    val penalty get() = max(0.0, .42-first)*firstWeight + max(0.0,.52-last)*lastWeight*1.4
    val firstPct get() = if (first < 0) -1 else (100*first).toInt()
    val lastPct get() = if (last < 0) -1 else (100*last).toInt()
    override fun toString() = "firstPct=$firstPct lastPct=$lastPct"
}

internal fun MixContinuity.Result.reject(duration: Long, edges: MixEdges, conflict: Boolean): String? = when {
    !cost.isFinite() -> "invalid"
    hole >= 450 && overlap < min(500L,duration/8) -> "empty-dip"
    hole >= 950 && dip >= 9 -> "deep-dip"
    hole >= 450 && dip >= 8.0 && overlap < duration * .20 -> "thin-dip"
    hole >= 1600 -> "silence"
    overlap < min(180L,duration/16) && !conflict -> "no-overlap"
    !conflict && edges.lastWeight >= .6 && edges.last in 0.0..0.14 -> "lost-tail"
    slope > max(1.35,2400.0/duration) -> "abrupt"
    else -> null
}

internal fun MixContinuity.Result.summary(duration: Long, edges: MixEdges) =
    "$duration/$overlap/$hole/${(dip*10).toInt()}/${edges.firstPct}/${edges.lastPct}"

internal fun AutoMixProfile.protected(): AutoMixProfile {
    val clear = lastMs < 0 || firstMs < 0 || lastMs <= firstMs
    val lift = when {
        firstMs in 0..750 && clear && spanMs >= 2500 -> max(entryLift, .41)
        firstMs in 751..1650 && clear && spanMs >= 4000 -> max(entryLift,.39)
        // Accelerate the first syllable gently, without a non-zero first sample.
        firstMs in 0..350 -> max(entryLift, if (clear) .31 else .22)
        else -> entryLift
    }
    return copy(protectWords = true, entryLift = lift)
}

// A non-null zero plan prevents the service from blindly retrying a rejected fade.
internal fun MixContinuity.backup(settings: MeloXAutoMixSettings, exits: Set<Long>, entry: Long,
                                  limit: Long, voices: MixVoices, log: (String) -> Unit): MeloXAutoMixPlan {
    val natural = MeloXAutoMixPlan(0,0,analysisMode="natural")
    val cap = when (settings.fallback) {
        MeloXAutoMixFallback.Normal -> return natural
        MeloXAutoMixFallback.ShortCrossfade -> 3000L
        else -> settings.fixedDurationMs.coerceIn(3000,6000)
    }
    var best = natural
    val naturalCost = naturalCost()
    var score = naturalCost
    var detail = "natural"
    var tested = 0
    val rejected = linkedMapOf<String, Int>()
    for (end in exits) for (d in minOf(limit,end-500,cap) downTo minOf(3000L,limit) step 500L) {
        if (d < 1500) continue
        val q = evaluate(end-d,entry,d,1f,1f,null,settings.fadeCurve)
        val edges = voices.edges(end-d,entry,d,1f,1f,null)
        val risk = voices.risk(end-d,entry,d,1f,1f,null)
        tested++
        val reason = q.reject(d,edges,risk.supportedMs>120) ?: risk.veto(d)
        val cost = q.cost + edges.penalty + risk.cost + q.seamPenalty(d)
        if (reason != null || !cost.isFinite() || cost >= naturalCost) {
            val why = reason ?: "natural-better"
            rejected[why] = 1 + (rejected[why] ?: 0)
            continue
        }
        if (cost >= score) continue
        score = cost
        best = MeloXAutoMixPlan(d,entry,end-d,beatIndependent=true,analysisMode="checked-crossfade",estimatedOverlapMs=q.overlap)
        detail = q.summary(d,edges)
    }
    log("qualityFallback=$detail naturalCost=$naturalCost bestCost=$score checked=$tested excluded=$rejected")
    return best
}
