package com.lladlam.melox.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.*

/** The independent three-band AutoMix EQ used by MeloX iOS. */
internal object MeloXAutoMixEqualizerEnvelope {
    data class Gains(val low: Double, val mid: Double, val high: Double) {
        val isFlat: Boolean get() = low == 0.0 && mid == 0.0 && high == 0.0
        companion object { val Flat = Gains(0.0, 0.0, 0.0) }
    }

    fun gains(progress: Double): Pair<Gains, Gains> {
        val bassSwap = smoothStep((progress - .24) / .52)
        val exit = smoothStep((progress - .5) / .5)
        val entry = smoothStep(progress / .48)
        val outgoing = if (bassSwap == 0.0) Gains.Flat else Gains(-12 * bassSwap, 0.0 - 3.5 * exit, 0.0 - 1.5 * exit)
        val incoming = if (bassSwap == 1.0) Gains.Flat else Gains(-12 * (1 - bassSwap), 0.0 - 2.5 * (1 - entry), entry - 1)
        return outgoing to incoming
    }

    private fun smoothStep(value: Double): Double {
        val p = value.coerceIn(0.0, 1.0)
        return p * p * (3 - 2 * p)
    }
}

/** A PCM insert on each deck, independent of Android's session-based user EQ. */
@UnstableApi
internal class MeloXAutoMixEqualizerProcessor : BaseAudioProcessor() {
    @Volatile var meter: MixPcmMeter? = null
    @Volatile var gains = MeloXAutoMixEqualizerEnvelope.Gains.Flat
    private val bands = arrayOf(PeakingBand(120.0), PeakingBand(1_500.0), PeakingBand(7_000.0))
    private var appliedGains = MeloXAutoMixEqualizerEnvelope.Gains.Flat
    private var resetHistoryOnFlush = true

    fun markStreamBoundary() {
        resetHistoryOnFlush = true
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        // Media3 also flushes this pipeline when changing Sonic speed on continuous PCM.
        if (resetHistoryOnFlush) {
            bands.forEach { it.reset(inputAudioFormat.channelCount.coerceAtLeast(0)) }
            appliedGains = MeloXAutoMixEqualizerEnvelope.Gains.Flat
            resetHistoryOnFlush = false
        }
    }

    override fun onReset() {
        markStreamBoundary()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Media3 can call us with its shared empty buffer before the first PCM frame.
        // BaseAudioProcessor initially uses that same buffer as its output storage.
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val target = gains
        if (!target.isFlat) {
            if (target != appliedGains) {
                bands[0].configure(inputAudioFormat.sampleRate, target.low)
                bands[1].configure(inputAudioFormat.sampleRate, target.mid)
                bands[2].configure(inputAudioFormat.sampleRate, target.high)
            }
            val channels = inputAudioFormat.channelCount
            while (inputBuffer.remaining() >= channels * 2) {
                for (channel in 0 until channels) {
                    var sample = inputBuffer.getShort().toDouble()
                    for (band in bands) sample = band.filter(sample, channel)
                    output.putShort(sample.roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
        } else if (appliedGains != target) {
            bands.forEach { it.reset(inputAudioFormat.channelCount) }
        }
        appliedGains = target
        output.put(inputBuffer)
        output.flip()
        meter?.offer(output,inputAudioFormat.sampleRate,inputAudioFormat.channelCount)
    }

    private class PeakingBand(private val frequency: Double) {
        private var z1 = DoubleArray(0)
        private var z2 = DoubleArray(0)
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0

        fun reset(channels: Int) {
            z1 = DoubleArray(channels)
            z2 = DoubleArray(channels)
        }

        fun configure(sampleRate: Int, gain: Double) {
            val omega = 2 * PI * min(frequency / sampleRate, .45)
            val alpha = sin(omega) * sinh(ln(2.0) / 2 * 1.4 * omega / sin(omega))
            val amplitude = 10.0.pow(gain / 40)
            val a0 = 1 + alpha / amplitude
            b0 = (1 + alpha * amplitude) / a0
            b1 = -2 * cos(omega) / a0
            b2 = (1 - alpha * amplitude) / a0
            a1 = b1
            a2 = (1 - alpha / amplitude) / a0
        }

        fun filter(input: Double, channel: Int): Double {
            val output = b0 * input + z1[channel]
            z1[channel] = b1 * input - a1 * output + z2[channel]
            z2[channel] = b2 * input - a2 * output
            return output
        }
    }
}
