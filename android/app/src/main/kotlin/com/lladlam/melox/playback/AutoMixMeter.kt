package com.lladlam.melox.playback

import java.nio.ByteBuffer
import kotlin.math.*

/** One writer (the deck's PCM processor). The consumer sees only a recent
 * post-EQ mean square. Do not retain buffers, allocate per frame, or touch the
 * reader position. Media3 can decode ahead, so this is not a speaker meter. */
internal class MixPcmMeter {
    private var sum = 0.0
    private var count = 0
    @Volatile private var power = 0.0
    @Volatile private var sequence = 0L
    private var seen = 0L
    private var receivedAt = -1L

    fun offer(buffer: ByteBuffer, sampleRate: Int, channels: Int) {
        if (channels <= 0 || sampleRate <= 0) return
        val end = buffer.limit() - 1
        var i = buffer.position()
        var total = 0.0
        while (i < end) {
            val sample = buffer.getShort(i).toDouble()
            total += sample * sample
            i += 2
        }
        count += (i - buffer.position()) / 2
        sum += total
        if (count >= max(1,sampleRate * channels / 25)) {
            power = sum / count / (32768.0 * 32768.0)
            sequence++
            count = 0
            sum = 0.0
        }
    }

    fun recent(now: Long): Double? {
        val current = sequence
        if (current != seen) {
            seen = current
            receivedAt = now
        }
        return if (receivedAt < 0 || now - receivedAt > 180) null else power
    }
}

/** Per-transition summaries. Eight buckets keep the history bounded irrespective of duration. */
internal class MixRunMeter {
    val old = MixPcmMeter()
    val fresh = MixPcmMeter()
    private val weight = LongArray(8)
    private val left = DoubleArray(8)
    private val right = DoubleArray(8)
    private var previous = MeloXAutoMixEnvelope.Gains(1f,0f)
    private var lastAt = -1L
    private var largestStep = 0f
    private var shared = 0L
    private var firstShared = -1L
    private var covered = 0L
    private var quiet = 0L
    private var quietRun = 0L
    private var underruns = 0
    private var maxFeedGap = 0L
    private var maxTick = 0L
    private var lastPosition = -1L
    private var hold = 0L
    private var maxHold = 0L

    fun underrun(gap: Long) {
        underruns++
        maxFeedGap = max(maxFeedGap,gap)
    }

    fun discontinuity() {
        lastAt = -1
        lastPosition = -1
        quietRun = 0
        hold = 0
    }

    fun update(now: Long, position: Long, progress: Double, gains: MeloXAutoMixEnvelope.Gains) {
        largestStep = maxOf(largestStep, abs(gains.outgoing-previous.outgoing), abs(gains.incoming-previous.incoming))
        previous = gains
        val dt = if (lastAt < 0) 0L else now-lastAt
        lastAt = now
        maxTick = max(maxTick, dt)
        hold = if (lastPosition == position) hold + dt else 0
        maxHold = max(maxHold,hold)
        lastPosition = position
        val a = old.recent(now)
        val b = fresh.recent(now)
        if (a == null || b == null || dt !in 1L..150L) {
            quietRun = 0
            return
        }
        val l = a*gains.outgoing*gains.outgoing
        val r = b*gains.incoming*gains.incoming
        val bin = (progress * 8).toInt().coerceIn(0,7)
        weight[bin] += dt
        left[bin] += dt*l
        right[bin] += dt*r
        covered += dt
        if (min(l,r) > max(1e-6,.018*max(a,b))) {
            shared += dt
            if (firstShared < 0) firstShared = position
        }
        quietRun = if (l+r < 1e-6) quietRun + dt else 0L
        quiet = max(quiet,quietRun)
    }

    fun summary(expected: Long): String {
        fun db(total: Double, ms: Long) = (10*log10(max(1e-10,total/ms))).roundToInt()
        val bands = weight.indices.joinToString(",") { i ->
            val t = weight[i]
            if (t == 0L) "na" else "${db(left[i],t)}/${db(right[i],t)}"
        }
        return "expectedSharedMs=$expected pcmProxyMs=$shared pcmCoverageMs=$covered firstPcmMs=$firstShared " +
            "pcmQuietRunMs=$quiet levelDbFS=$bands maxGainStep10000=${(largestStep*10000).roundToInt()} " +
            "underruns=$underruns maxFeedMs=$maxFeedGap maxTickMs=$maxTick clockHoldMs=$maxHold"
    }
}
