package com.lladlam.melox.playback

import kotlin.math.*

/** Linear K-weighted power in 100 ms blocks, before BeatNet downmix/resampling. */
internal class AutoMixMeter(val rate: Int, val channels: Int) {
    private val shelf = Array(channels) { Stage(rate, true) }
    private val highPass = Array(channels) { Stage(rate, false) }
    private val blocks = ArrayList<Float>()
    private var samples = 0L
    private var count = 0
    private var power = 0.0
    private var firstSignal = -1L

    fun add(channel: Int, sample: Float) {
        // Require near digital silence on *both* channels, not a low mono RMS.
        if (firstSignal < 0 && abs(sample) >= 1f / 32768) firstSignal = samples
        val weighted = highPass[channel].process(shelf[channel].process(sample.toDouble()))
        power += weighted * weighted
        if (channel != channels - 1) return
        samples++
        count++
        if (samples * 10 >= (blocks.size + 1L) * rate) {
            blocks.add((power / count).toFloat())
            count = 0
            power = 0.0
        }
    }

    fun powers() = blocks.toFloatArray()
    fun skipMs(): Long = if (firstSignal < 0) 0 else (firstSignal * 1000 / rate - 120).coerceIn(0, 2_000)

    // BS.1770 pre-filter and RLB high pass, bilinear coefficients at source rate.
    private class Stage(rate: Int, shelf: Boolean) {
        private val k = tan(PI * (if (shelf) 1681.974450955533 else 38.13547087602444) / rate)
        private val q = if (shelf) .7071752369554196 else .5003270373238773
        private val h = 10.0.pow(3.999843853973347 / 20)
        private val b = h.pow(.4996667741545416)
        private val d = 1 + k / q + k * k
        private val b0 = if (shelf) (h + b * k / q + k * k) / d else 1.0
        private val b1 = if (shelf) 2 * (k * k - h) / d else -2.0
        private val b2 = if (shelf) (h - b * k / q + k * k) / d else 1.0
        private val a1 = 2 * (k * k - 1) / d
        private val a2 = (1 - k / q + k * k) / d
        private var x = 0.0
        private var y = 0.0
        fun process(input: Double): Double {
            val output = b0 * input + x
            x = b1 * input - a1 * output + y
            y = b2 * input - a2 * output
            return output
        }
    }
}

/** Compare local short-term and momentary windows. Missing/quiet data never causes boosting. */
internal fun FloatArray.mixLevel(centerMs: Long): Double? {
    if (size < 4) return null
    fun level(length: Int): Double {
        val n = min(size, length)
        val start = (centerMs / 100 - n / 2).coerceIn(0, (size - n).toLong()).toInt()
        var sum = 0.0
        for (i in start until start + n) sum += this[i]
        return -.691 + 10 * log10(max(1e-12, sum / n))
    }
    val short = level(30)
    if (!short.isFinite() || short < -60) return null
    return short + .25 * (level(4) - short).coerceIn(-6.0, 6.0)
}
