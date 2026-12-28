package com.lladlam.melox.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Process
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.LinkedHashMap
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class MeloXAutoMixFrame(
    val timeMs: Long,
    val energy: Float,
    val lowRatio: Float,
    val midRatio: Float,
    val highRatio: Float,
    val novelty: Float,
    val onset: Float,
    val loudnessDb: Float = -120f,
)

data class MeloXAutoMixTrackAnalysis(
    val bpm: Double,
    val confidence: Double,
    val firstAudibleMs: Long,
    val lastAudibleMs: Long,
    val beatTimesMs: LongArray,
    val downbeatTimesMs: LongArray,
    val phraseBoundariesMs: LongArray,
    val frames: List<MeloXAutoMixFrame>,
    val durationMs: Long = lastAudibleMs,
    val blockPowers: FloatArray = floatArrayOf(),
    val silentLeadMs: Long = 0L,
) {
    fun frameAt(timeMs: Long): MeloXAutoMixFrame? {
        if (frames.isEmpty()) return null
        val index = frames.binarySearchBy(timeMs) { it.timeMs }
        return frames[if (index >= 0) index else (-index - 1).coerceIn(0, frames.lastIndex)]
    }

    fun plannerAnalysis(): MeloXAutoMixAnalysis = MeloXAutoMixAnalysis(
        bpm = bpm,
        confidence = confidence,
        firstAudibleMs = firstAudibleMs,
        lastAudibleMs = lastAudibleMs,
    )
}

data class MeloXAutoMixDiagnosticSnapshot(
    val activeAnalyses: Int,
    val completedAnalyses: Int,
    val failedAnalyses: Int,
    val memoryCacheEntries: Int,
    val lastStatus: String,
)

object MeloXAutoMixDiagnostics {
    private val active = java.util.concurrent.atomic.AtomicInteger()
    private val completed = java.util.concurrent.atomic.AtomicInteger()
    private val failed = java.util.concurrent.atomic.AtomicInteger()
    @Volatile private var cacheEntries = 0
    @Volatile private var lastStatus = "尚未开始分析"

    internal fun started(songId: Long) { active.incrementAndGet(); lastStatus = "正在分析歌曲 $songId" }
    internal fun completed(songId: Long, bpm: Double, entries: Int) {
        active.decrementAndGet(); completed.incrementAndGet(); cacheEntries = entries
        lastStatus = "歌曲 $songId 分析完成 · %.1f BPM".format(bpm)
    }
    internal fun cancelled(songId: Long) {
        active.decrementAndGet(); lastStatus = "歌曲 $songId 分析已取消"
    }
    internal fun failed(songId: Long, message: String) {
        active.decrementAndGet(); failed.incrementAndGet(); lastStatus = "歌曲 $songId 分析失败 · $message"
    }
    internal fun cacheHit(songId: Long, entries: Int) { cacheEntries = entries; lastStatus = "歌曲 $songId 命中分析缓存" }
    internal fun cleared() { cacheEntries = 0; lastStatus = "分析缓存已清空" }
    fun snapshot() = MeloXAutoMixDiagnosticSnapshot(active.get(), completed.get(), failed.get(), cacheEntries, lastStatus)
}

/** Decodes playback PCM and runs the same 32-second BeatNet analysis as MeloX iOS. */
class MeloXAutoMixAudioAnalyzer(private val context: Context) {
    private val persistentStore = MeloXAudioAnalysisStore(context)
    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, MeloXAutoMixTrackAnalysis>(MAX_CACHE_ENTRIES, .75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, MeloXAutoMixTrackAnalysis>?,
        ): Boolean = size > MAX_CACHE_ENTRIES
    }
    private val inFlight = AnalysisFlight<String, MeloXAutoMixTrackAnalysis>()
    // Allow the outgoing and incoming analysis to progress together while
    // preventing unrelated visual analysis from spawning an unbounded decoder set.
    private val decodePermits = Semaphore(2)

    private val beatNet = MeloXBeatNet(context)

    suspend fun analyze(
        songId: Long,
        uri: Uri,
        windowStartMs: Long = 0L,
        windowDurationMs: Long = Long.MAX_VALUE,
    ): MeloXAutoMixTrackAnalysis =
        withContext(Dispatchers.IO) {
            val key = "$songId|$uri|$windowStartMs|$windowDurationMs"
            val persistentKey = "$ANALYSIS_VERSION|$songId|$windowStartMs|$windowDurationMs"
            if (MeloXAudioAnalysisPreferences.persistentEnabled(context)) {
                persistentStore.get(persistentKey)?.let {
                    MeloXAutoMixDiagnostics.cacheHit(songId, cacheSize())
                    return@withContext it
                }
            }
            cached(key)?.let {
                MeloXAutoMixDiagnostics.cacheHit(songId, cacheSize())
                return@withContext it
            }
            inFlight.run(key) {
                MeloXAutoMixDiagnostics.started(songId)
                try {
                    val result = decodePermits.withPermit {
                        cached(key) ?: decode(uri, windowStartMs, windowDurationMs).also {
                            putCached(key, it)
                            if (MeloXAudioAnalysisPreferences.persistentEnabled(context)) {
                                persistentStore.put(persistentKey, it)
                            }
                        }
                    }
                    MeloXAutoMixDiagnostics.completed(songId, result.bpm, cacheSize())
                    result
                } catch (error: CancellationException) {
                    MeloXAutoMixDiagnostics.cancelled(songId)
                    throw error
                } catch (error: Throwable) {
                    MeloXAutoMixDiagnostics.failed(songId, error.message ?: error::class.java.simpleName)
                    throw error
                }
            }
        }

    fun hasPersistentAnalysis(songId: Long): Boolean {
        if (!MeloXAudioAnalysisPreferences.persistentEnabled(context)) return false
        return persistentStore.get("$ANALYSIS_VERSION|$songId|0|30000") != null &&
            persistentStore.get("$ANALYSIS_VERSION|$songId|-30000|30000") != null
    }

    fun hasPersistentFullAnalysis(songId: Long): Boolean = persistentFullAnalysis(songId) != null

    /**
     * 已持久化的整曲分析（0..MAX 窗口）。返回非空时调用方无需再下载/解码音源，
     * 直接复用即可。
     */
    fun persistentFullAnalysis(songId: Long): MeloXAutoMixTrackAnalysis? {
        if (!MeloXAudioAnalysisPreferences.persistentEnabled(context)) return null
        return persistentStore.get("$ANALYSIS_VERSION|$songId|0|${Long.MAX_VALUE}")
    }

    fun clear() {
        synchronized(cacheLock) { cache.clear() }
        MeloXAutoMixDiagnostics.cleared()
    }

    private fun cacheSize(): Int = synchronized(cacheLock) { cache.size }

    private fun cached(key: String): MeloXAutoMixTrackAnalysis? =
        synchronized(cacheLock) { cache[key] }

    private fun putCached(key: String, analysis: MeloXAutoMixTrackAnalysis) {
        synchronized(cacheLock) { cache[key] = analysis }
    }

    private suspend fun decode(
        uri: Uri,
        requestedStartMs: Long,
        requestedDurationMs: Long,
    ): MeloXAutoMixTrackAnalysis {
        val threadId = Process.myTid()
        val previousPriority = Process.getThreadPriority(threadId)
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var decodedBuffers = 0
        try {
            if (uri.scheme == "http" || uri.scheme == "https") {
                extractor.setDataSource(
                    uri.toString(),
                    mapOf(
                        "User-Agent" to "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36",
                        "Referer" to "https://music.163.com/",
                    ),
                )
            } else {
                extractor.setDataSource(context, uri, null)
            }

            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("AutoMix: source has no audio track")
            extractor.selectTrack(track)
            val inputFormat = extractor.getTrackFormat(track)
            val sourceDurationMs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
                .coerceAtLeast(0L) / 1_000L
            val requestedAbsoluteStartMs = if (requestedStartMs < 0L) {
                sourceDurationMs + requestedStartMs
            } else {
                requestedStartMs
            }
            val startMs = requestedAbsoluteStartMs.coerceIn(0L, sourceDurationMs)
            val endMs = if (requestedDurationMs == Long.MAX_VALUE) {
                sourceDurationMs
            } else {
                (startMs + requestedDurationMs).coerceAtMost(sourceDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE)
            }
            if (startMs > 0L) {
                extractor.seekTo(startMs * 1_000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: error("AutoMix: audio MIME is unavailable")
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val accumulator = FeatureAccumulator(timelineOffsetMs = startMs, beatNet::predict)
            val info = MediaCodec.BufferInfo()
            var inputEnded = false
            var outputEnded = false
            var outputFormat = inputFormat
            while (!outputEnded) {
                // MediaCodec work is native and may otherwise keep running
                // after the planner is cancelled at the transition boundary.
                // Releasing it before the standby ExoPlayer starts avoids a
                // short-lived three-decoder spike on constrained devices.
                currentCoroutineContext().ensureActive()
                if (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inputIndex) ?: continue
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEnded = true
                        } else if (endMs > 0L && extractor.sampleTime >= endMs * 1_000L) {
                            decoder.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                extractor.sampleTime,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEnded = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                when (val outputIndex = decoder.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> outputFormat = decoder.outputFormat
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    else -> if (outputIndex >= 0) {
                        decoder.getOutputBuffer(outputIndex)?.let { buffer ->
                            if (info.size > 0) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                accumulator.consume(
                                    buffer.slice().order(ByteOrder.nativeOrder()),
                                    sampleRate = outputFormat.intOr(
                                        MediaFormat.KEY_SAMPLE_RATE,
                                        inputFormat.intOr(MediaFormat.KEY_SAMPLE_RATE, 44_100),
                                    ),
                                    channelCount = outputFormat.intOr(
                                        MediaFormat.KEY_CHANNEL_COUNT,
                                        inputFormat.intOr(MediaFormat.KEY_CHANNEL_COUNT, 2),
                                    ),
                                    pcmEncoding = outputFormat.intOr(
                                        MediaFormat.KEY_PCM_ENCODING,
                                        AudioFormat.ENCODING_PCM_16BIT,
                                    ),
                                )
                            }
                        }
                        outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        decoder.releaseOutputBuffer(outputIndex, false)
                        decodedBuffers += 1
                        if (decodedBuffers % 12 == 0) Thread.yield()
                    }
                }
            }
            return accumulator.finish()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
            runCatching { Process.setThreadPriority(previousPriority) }
        }
    }

    private fun MediaFormat.intOr(key: String, fallback: Int): Int =
        if (containsKey(key)) getInteger(key) else fallback

    private class FeatureAccumulator(
        private val timelineOffsetMs: Long,
        private val predict: (FloatArray) -> FloatArray,
    ) {
        private val samples = FloatArray(MeloXBeatNet.SAMPLES)
        private val segments = ArrayList<MeloXBeatNet.Segment>()
        private var count = 0
        private var meter: AutoMixMeter? = null
        private var meterDisabled = false
        private var sourcePhase = 0
        private var totalSamples = 0L
        private var segmentStartMs = timelineOffsetMs

        fun consume(buffer: ByteBuffer, sampleRate: Int, channelCount: Int, pcmEncoding: Int) {
            val channels = channelCount.coerceAtLeast(1)
            val bytesPerSample = when (pcmEncoding) {
                AudioFormat.ENCODING_PCM_FLOAT -> 4
                AudioFormat.ENCODING_PCM_8BIT -> 1
                else -> 2
            }
            // Only complete, time-aligned mono/stereo PCM has a known channel layout.
            if (!meterDisabled && (timelineOffsetMs != 0L || channels !in 1..2 || sampleRate < 8_000 ||
                    pcmEncoding !in intArrayOf(AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_8BIT, AudioFormat.ENCODING_PCM_16BIT) ||
                    meter?.let { it.rate != sampleRate || it.channels != channels } == true)) {
                meterDisabled = true
                meter = null
            }
            if (!meterDisabled && meter == null) meter = AutoMixMeter(sampleRate, channels)
            val activeMeter = meter
            val frameBytes = bytesPerSample * channels
            while (buffer.remaining() >= frameBytes) {
                var mono = 0f
                repeat(channels) {
                    val sample = when (pcmEncoding) {
                        AudioFormat.ENCODING_PCM_FLOAT -> buffer.getFloat().coerceIn(-1f, 1f)
                        AudioFormat.ENCODING_PCM_8BIT -> ((buffer.get().toInt() and 0xff) - 128) / 128f
                        else -> buffer.getShort() / 32768f
                    }
                    val finite = if (sample.isFinite()) sample else 0f
                    activeMeter?.add(it, finite)
                    mono += finite
                }
                mono /= channels
                sourcePhase += MeloXBeatNet.SAMPLE_RATE
                while (sourcePhase >= sampleRate) {
                    sourcePhase -= sampleRate
                    append(mono)
                }
            }
        }

        private fun append(sample: Float) {
            samples[count++] = sample
            totalSamples++
            if (count == samples.size) processSegment()
        }

        private fun processSegment() {
            segments += MeloXBeatNet.analyze(samples, count, segmentStartMs, predict)
            segmentStartMs = timelineOffsetMs + totalSamples * 1000 / MeloXBeatNet.SAMPLE_RATE
            count = 0
        }

        fun finish(): MeloXAutoMixTrackAnalysis {
            if (count > 0) processSegment()
            val frames = segments.flatMap { it.frames }
            require(frames.isNotEmpty()) { "AutoMix: decoded audio is empty" }
            val durationMs = timelineOffsetMs + totalSamples * 1000 / MeloXBeatNet.SAMPLE_RATE
            val beats = segments.flatMap { it.beats.asIterable() }.toLongArray()
            val downbeats = segments.flatMap { it.downbeats.asIterable() }.toLongArray()
            val first = frames.firstOrNull { it.energy >= .035f }?.timeMs ?: timelineOffsetMs
            val last = frames.lastOrNull { it.energy >= .035f }?.let { min(it.timeMs + 20, durationMs) } ?: durationMs
            val bpmWeight = segments.sumOf { it.frames.size * (.25 + it.confidence * .75) }
            return MeloXAutoMixTrackAnalysis(
                bpm = segments.sumOf { it.bpm * it.frames.size * (.25 + it.confidence * .75) } / bpmWeight,
                confidence = segments.sumOf { it.confidence * it.frames.size } / frames.size,
                firstAudibleMs = first,
                lastAudibleMs = last,
                beatTimesMs = beats,
                downbeatTimesMs = downbeats,
                phraseBoundariesMs = downbeats.filterIndexed { index, _ -> index % 4 == 0 }.toLongArray(),
                frames = frames,
                durationMs = durationMs,
                blockPowers = meter?.powers() ?: floatArrayOf(),
                silentLeadMs = meter?.skipMs() ?: 0L,
            )
        }
    }

    companion object {
        private const val CODEC_TIMEOUT_US = 10_000L
        private const val MIN_ANALYSIS_FRAMES = 32
        private const val MAX_CACHE_ENTRIES = 1
        private const val ANALYSIS_VERSION = "v3-beatnet"

        internal fun estimateTempoSignal(signal: List<Double>, frameRate: Double): Pair<Double, Double> {
            if (signal.size < MIN_ANALYSIS_FRAMES) return 120.0 to 0.0
            val mean = signal.average()
            val centered = signal.map { it - mean }
            val minLag = (frameRate * 60.0 / 190.0).toInt().coerceAtLeast(2)
            val maxLag = (frameRate * 60.0 / 65.0).toInt().coerceAtMost(centered.size / 2)
            if (maxLag < minLag) return 120.0 to 0.0
            val scores = ArrayList<Pair<Int, Double>>()
            for (lag in minLag..maxLag) {
                var score = 0.0
                var currentEnergy = 0.0
                var delayedEnergy = 0.0
                for (index in lag until centered.size) {
                    val current = centered[index]
                    val delayed = centered[index - lag]
                    score += current * delayed
                    currentEnergy += current * current
                    delayedEnergy += delayed * delayed
                }
                val normalization = kotlin.math.sqrt(currentEnergy * delayedEnergy)
                scores += lag to if (normalization > 1e-12) score / normalization else 0.0
            }
            val ranked = scores.sortedByDescending { it.second }
            val best = ranked.firstOrNull() ?: return 120.0 to 0.0
            var bpm = 60.0 * frameRate / best.first
            while (bpm < 80.0) bpm *= 2.0
            while (bpm > 170.0) bpm /= 2.0
            val background = scores.map(Pair<Int, Double>::second).sorted().let { it[it.size / 2] }
            val peak = best.second.coerceIn(0.0, 1.0)
            val prominence = if (peak > background) {
                ((peak - background) / (1.0 - background).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
            } else 0.0
            val confidence = (peak * .70 + prominence * .30).coerceIn(0.0, 1.0)
            return bpm to confidence
        }

        internal fun fft(real: FloatArray, imaginary: FloatArray) {
            val size = real.size
            var target = 0
            for (index in 1 until size) {
                var bit = size shr 1
                while (target and bit != 0) {
                    target = target xor bit
                    bit = bit shr 1
                }
                target = target xor bit
                if (index < target) {
                    val realTemp = real[index]
                    real[index] = real[target]
                    real[target] = realTemp
                    val imaginaryTemp = imaginary[index]
                    imaginary[index] = imaginary[target]
                    imaginary[target] = imaginaryTemp
                }
            }
            var length = 2
            while (length <= size) {
                val angle = -2.0 * PI / length
                val wLengthReal = cos(angle).toFloat()
                val wLengthImaginary = sin(angle).toFloat()
                var start = 0
                while (start < size) {
                    var wReal = 1f
                    var wImaginary = 0f
                    for (offset in 0 until length / 2) {
                        val even = start + offset
                        val odd = even + length / 2
                        val oddReal = real[odd] * wReal - imaginary[odd] * wImaginary
                        val oddImaginary = real[odd] * wImaginary + imaginary[odd] * wReal
                        real[odd] = real[even] - oddReal
                        imaginary[odd] = imaginary[even] - oddImaginary
                        real[even] += oddReal
                        imaginary[even] += oddImaginary
                        val nextReal = wReal * wLengthReal - wImaginary * wLengthImaginary
                        wImaginary = wReal * wLengthImaginary + wImaginary * wLengthReal
                        wReal = nextReal
                    }
                    start += length
                }
                length = length shl 1
            }
        }
    }
}

/** Scores phrase-aligned pairs using energy continuity and spectral crowding. */
object MeloXAutoMixTransitionScorer {
    fun plan(
        settings: MeloXAutoMixSettings,
        outgoing: MeloXAutoMixTrackAnalysis,
        incoming: MeloXAutoMixTrackAnalysis,
        firstLineMs: Long? = null,
        lastLineEndMs: Long? = null,
        outIntervals: List<LongRange> = emptyList(),
        inIntervals: List<LongRange> = emptyList(),
        diagnostic: (String) -> Unit = {},
    ): MeloXAutoMixPlan? {
        val confidence = min(outgoing.confidence, incoming.confidence)
        if (!confidence.isFinite()) { diagnostic("INVALID_CONFIDENCE"); return null }
        if (outgoing.frames.isEmpty() || incoming.frames.isEmpty()) { diagnostic("NO_FRAMES"); return null }
        val firstLine = firstLineMs?.takeIf { it in 0 until incoming.durationMs }
        val bounded = outIntervals.mixWithin(outgoing)
        val lastLine = if (outIntervals.isNotEmpty()) bounded.lastOrNull()?.last else
            lastLineEndMs?.takeIf { it in 0L..outgoing.durationMs }
        val outgoingLines = bounded.ifEmpty { lastLine?.let { listOf(0L..it) }.orEmpty() }
        val incomingLines = inIntervals.mixWithin(incoming).ifEmpty { firstLine?.let { listOf(it..incoming.durationMs) }.orEmpty() }
        val continuity = MixContinuity(outgoing, incoming)
        val voices = MixVoices(outgoing, incoming, outgoingLines, incomingLines, settings.fadeCurve)
        // Hard invariant: beats and lyrics can never authorize a seek past the intro.
        val entry = if (!settings.skipQuietOpening) 0L else min(
            incoming.silentLeadMs.coerceIn(0L, 2_000L), ((firstLine ?: Long.MAX_VALUE) - 250L).coerceAtLeast(0L),
        )
        val firstVoice = firstLine?.minus(entry)
        val earlyLine = firstVoice != null && firstVoice <= 3_000L
        if (confidence < settings.minimumConfidence || !outgoing.bpm.isFinite() || outgoing.bpm <= 0 ||
            !incoming.bpm.isFinite() || incoming.bpm <= 0
        ) return AcousticTransition(settings, outgoing, incoming, entry, firstVoice, lastLine, earlyLine)
            .plan(diagnostic, voices) { start, duration, profile ->
                val q = continuity.evaluate(start,entry,duration,1f,1f,profile,settings.fadeCurve)
                val edges = voices.edges(start,entry,duration,1f,1f,profile)
                val risk = voices.risk(start,entry,duration,1f,1f,profile)
                if (q.reject(duration,edges,risk.supportedMs > 120) != null || risk.veto(duration) != null) Double.POSITIVE_INFINITY
                else q.cost + q.blendCost(duration,risk) + edges.penalty + risk.cost +
                .30 * (1 - boundaryStrength(outgoing, start)) +
                    .40 * overlapPenalty(start, entry, duration, 1f, 1f, outgoing, incoming, profile, settings.fadeCurve)
            }
        val rates = tempoRates(outgoing.bpm, incoming.bpm, settings)
        val outgoingBeatMs = 60_000.0 / outgoing.bpm
        val incomingBeatMs = 60_000.0 / rates.alignedIncomingBpm
        val requestedDurationMs = (settings.transitionBars * 4 * (outgoingBeatMs + incomingBeatMs) / 2.0).toLong()
        val tailBudget = (settings.tailCutBars * 4 * outgoingBeatMs).toLong().coerceAtLeast(0L)
        val quietTail = (outgoing.durationMs - max(outgoing.lastAudibleMs, lastLine ?: 0L) - 250L).coerceAtLeast(0L)
        val normalEnd = outgoing.durationMs - max(MeloXAutoMixPlanner.HANDOFF_GUARD_MS, min(tailBudget, quietTail))
        val minimum = MeloXAutoMixPlanner.MIN_DURATION_MS
        val firstBeat = incoming.beatTimesMs.firstOrNull { it >= entry && it - entry <= incomingBeatMs * 2 }
        // Search whole phrases down to short overlaps. Only media bounds and the
        // user's bar budget constrain the window; a single FFT frame cannot veto it.
        val uncertainOpening = firstBeat == null && (incoming.firstAudibleMs > entry + 2000L ||
            incoming.frames.none { it.timeMs in entry..(entry + 2000L) && it.energy > .025f })
        val metered = outgoing.blockPowers.size >= 4 && incoming.blockPowers.size >= 4 &&
            outgoing.blockPowers.size * 100L >= normalEnd - 100 &&
            incoming.blockPowers.size * 100L >= min(incoming.durationMs,entry + 34_000L) - 100
        val budget = mixBudget(requestedDurationMs, settings.preloadLeadMs,
            outgoing.durationMs - normalEnd, uncertainOpening, metered)
        fun balance(q: MixContinuity.Result, duration: Long, risk: MixVoices.Risk): Double {
            // Legacy cache entries without metered powers cannot reliably distinguish
            // gain overlap from audible overlap. Keep their musical anchors dominant.
            // Continuous short-window cost. Never create a scoring cliff that
            // rewards a candidate for crossing a duet-evidence threshold.
            val short = if (budget >= 5500) .24 * (1 - duration / 4800.0).coerceIn(0.0,1.0) else 0.0
            return short + if (metered) q.blendCost(duration,risk) else q.seamPenalty(duration)
        }
        val beatStats = MixBeatStats()
        val leaderRisks = mutableMapOf<AutoMixStrategy, String>()
        val gap = abs(outgoing.bpm / rates.alignedIncomingBpm - 1)
        val natural = TempoRates(rates.alignedIncomingBpm, 1f, 1f)
        var best: MeloXAutoMixPlan? = null
        var bestCost = Double.POSITIVE_INFINITY
        var report = ""
        val leaders = mutableMapOf<AutoMixStrategy, Pair<Double, String>>()
        val rejected = mutableMapOf<String,Int>()
        data class Trial(val plan: MeloXAutoMixPlan, val baseCost: Double, val coarse: Double, val info: () -> String)
        val trials = mutableListOf<Trial>()
        val exits = linkedSetOf(normalEnd)
        // Retain a little of an otherwise trimmed quiet tail when it creates room for a pickup.
        val lastExit = outgoing.durationMs - MeloXAutoMixPlanner.HANDOFF_GUARD_MS
        if (lastExit - normalEnd >= 800 && lastLine != null && normalEnd-lastLine<3500) {
            exits.add(min(lastExit, normalEnd + 1050))
            exits.add(min(lastExit, normalEnd + 2200))
        }
        // Only shorten a measured, fading low-energy tail. Never cut a solo or a timed line.
        val floor = maxOf(normalEnd - 6000, outgoing.durationMs - tailBudget, (lastLine ?: 0L) + 250)
        outgoing.phraseBoundariesMs.lastOrNull { it in floor..(normalEnd - 500) }?.let { boundary ->
            val tail = outgoing.frames.filter { it.timeMs in boundary..normalEnd }
            if (tail.size >= (normalEnd-boundary)/40 && tail.all { it.energy < .14 && it.novelty < .35 } &&
                meanEnergy(outgoing,boundary,400) > meanEnergy(outgoing,normalEnd-400,400)) exits.add(boundary)
        }
        val entries = linkedSetOf(entry)
        if (earlyLine && entry > 80L) entries.add(max(0L,entry - 400))
        for (end in exits) for (entry in entries) {
            val firstVoice = firstLine?.minus(entry)
            for (speed in if (firstBeat == null) setOf(natural) else setOf(rates, natural)) {
                val outSpeed = (1.0 + speed.outgoingEnd) / 2
                val inSpeed = (1.0 + speed.incomingStart) / 2
                val intro = firstVoice?.let { (it / inSpeed).toLong() }
                val outro = lastLine?.let { ((end - it) / outSpeed).toLong().coerceAtLeast(0L) }
                val limit = minOf(budget, ((incoming.durationMs - entry - 500) / inSpeed).toLong(),
                    ((end - 500) / outSpeed).toLong())
                if (limit < minimum) continue
                val earliest = end - (limit * outSpeed).toLong()
                val latest = end - (minimum * outSpeed).toLong()
                val phase = ((firstBeat?.minus(entry) ?: 0L) / speed.incomingStart).toLong()
                val phraseOffset = incoming.phraseBoundariesMs.firstOrNull { it >= entry && it - entry <= budget }
                    ?.let { ((it - entry) / inSpeed).toLong() }
                val safe = vocalWindow(outro, intro, limit)
                val starts = linkedSetOf(earliest, latest, end - (safe * outSpeed).toLong())
                // Align actual energy shoulders, not just file ends or the first lyric.
                val pickup = max(0L, incoming.firstAudibleMs-entry)
                val fade = min(end,outgoing.lastAudibleMs)
                for (shared in listOf(1800L,3600L,6000L,9000L,12500L,16500L,21000L,26000L,30000L)) {
                    val point = fade - ((pickup/inSpeed + shared)*outSpeed).toLong()
                    if (point in earliest..latest) starts.add(point)
                }
                for (delta in listOf(-300L, 200L, 500L, 1000L)) {
                    if (safe + delta in minimum..limit) starts += end - ((safe + delta) * outSpeed).toLong()
                }
                for (line in outgoingLines.takeLast(16)) {
                    for (point in listOf(line.first, line.last)) {
                        val anchor = point - ((intro ?: 0L) * outSpeed).toLong()
                        if (anchor in earliest..latest) starts.add(anchor)
                    }
                }
                // Long windows need their own anchors even when the beat list is dense.
                for (bars in listOf(2,4,6,8,10,12,14,16)) {
                    val point = end - (bars * 4 * outgoingBeatMs).toLong()
                    if (point in earliest..latest) starts += point
                }
                for (i in 1..12) starts += earliest + (latest - earliest) * i / 13
                for (grid in listOf(outgoing.phraseBoundariesMs, outgoing.downbeatTimesMs, outgoing.beatTimesMs)) {
                    for (beat in grid) {
                        if (grid === outgoing.phraseBoundariesMs && phraseOffset != null &&
                            beat - phraseOffset in earliest..latest) starts += beat - phraseOffset
                        if (beat in earliest..latest) starts += beat
                        if (beat - phase in earliest..latest) starts += beat - phase
                        if (starts.size >= 256) break
                    }
                }
                // Integrate both actual speed ramps: clipping a rate can leave residual drift.
                val residual = abs(outgoing.bpm * outSpeed / (rates.alignedIncomingBpm * inSpeed) - 1)
                val stretch = max(abs(speed.outgoingEnd - 1.0), abs(speed.incomingStart - 1.0))
                // Explicitly seed the preferred windows in addition to beat and phrase anchors.
                for (window in MixWindow.entries) {
                    for (ms in listOf(window.low, (window.low + window.high) / 2, window.high)) {
                        if (ms in minimum..limit) starts += end - (ms * outSpeed).toLong()
                    }
                }
                for (start in starts) {
                    val duration = ((end - start) / outSpeed).toLong().coerceIn(minimum, limit)
                    val base = AutoMixProfile.forPair(outgoing, incoming,
                        start + contentOffset(duration, 1f, speed.outgoingEnd, .5),
                        entry + contentOffset(duration, speed.incomingStart, 1f, .5), earlyLine)
                    val phrase = phraseOffset != null && phraseOffset < duration &&
                        near(outgoing.phraseBoundariesMs, start + phraseOffset)
                    val alignment = when {
                        phrase -> 0.0
                        near(outgoing.phraseBoundariesMs, start + phase) -> 0.0
                        near(outgoing.downbeatTimesMs, start + phase) -> .55
                        near(outgoing.beatTimesMs, start + phase) -> .78
                        else -> 1.0
                    }
                    val drift = min(1.0, duration * residual / outgoingBeatMs)
                    val drop = meanEnergy(outgoing, start, 800) - meanEnergy(outgoing, end - 800, 800)
                    val rise = meanEnergy(incoming, entry + (duration * inSpeed).toLong() - 800, 800) -
                        meanEnergy(incoming, entry, 800)
                    fun pulse(track: MeloXAutoMixTrackAnalysis, from: Long, to: Long): Double {
                        var sum = 0.0
                        var beats = 0
                        for (beat in track.beatTimesMs) {
                            if (beat < from) continue
                            if (beat > to) break
                            fun onset(ms: Long) = track.frameAt(ms)?.onset?.toDouble()
                                ?.takeIf { it.isFinite() }?.coerceIn(0.0,1.0) ?: 0.0
                            val direct = onset(beat)
                            // BeatNet and the 20 ms spectral grid may differ by a frame or two.
                            sum += .55*direct + .45*maxOf(direct,onset(max(from,beat-40)),onset(min(to,beat+40)))
                            beats++
                        }
                        return if (beats < 4) 0.0 else (sum / beats).coerceIn(0.0, 1.0)
                    }
                    val strength = min(pulse(outgoing, start, end), pulse(incoming, entry, entry + (duration * inSpeed).toLong()))
                    // A good start alone does not guarantee synchrony: compare actual beat positions
                    // near the audible crossover, using the same integrated clocks as playback.
                    val lock = beatLock(outgoing, incoming, start, entry, duration, speed, outgoingBeatMs)
                    // Reward a real reduction of tempo error only when there are audible transients.
                    if (stretch > .03 && strength < .30 && lock < .45) continue
                    val correction = (gap - residual).coerceIn(0.0, .12) * strength * (1.0 + lock)
                    val phraseAnchor = if (phraseOffset == null && alignment == 0.0) .07 else 0.0
                    fun time(ms: Long, a: Float, b: Float): Long = when {
                        ms < 0L -> -1L
                        ms > MeloXAutoMixEnvelope.contentDuration(duration,a,b) -> duration+1
                        else -> (duration * MeloXAutoMixEnvelope.progress(ms,duration,a,b)).toLong()
                    }
                    beatStats.record(strength * lock,drift,alignment)
                    val alternatives = mixChoices(base, duration, lastLine?.let { time(it-start,1f,speed.outgoingEnd) },
                        firstVoice?.let { time(it,speed.incomingStart,1f) },
                        drop, rise, strength * lock, drift, alignment, phrase,
                        voiceLimited = vocalWindow(outro, intro, budget) < budget)
                    val common = .12 * (1 - boundaryStrength(outgoing, start)) + .08 * contourPenalty(outgoing, start) +
                        (.35 + 4.0 * max(0.0, .45 - strength) + 1.5 * max(0.0, .42 - lock) + 1.8 * max(0.0, .38 - confidence)) * stretch +
                        .02 * abs(normalEnd - end) / 1000.0
                    // Compare a longer backing release against the normal contour for an early lead.
                    val contours = if (firstVoice != null && firstVoice < duration * .48) alternatives +
                        alternatives.map { it.copy(profile = it.profile.copy(
                            tailMix = min(.55, it.profile.tailMix + .15),
                            lowCenter = max(.18, it.profile.lowCenter - .09)), penalty = it.penalty + .008) }
                    else alternatives
                    for (raw in contours) {
                        val choice = raw.copy(profile = raw.profile.protected())
                        val window = choice.strategy.window
                        val preferred = window.target(if (choice.strategy == AutoMixStrategy.VocalSafe) safe else limit, strength, residual)
                        val sync = max(window.rhythm, strength)
                        val overlap = overlapPenalty(start, entry, duration, speed.outgoingEnd, speed.incomingStart,
                            outgoing, incoming, choice.profile, settings.fadeCurve)
                        val cost = common - correction - phraseAnchor + choice.penalty + window.blendTiming(duration, preferred, limit, metered) + .85 * overlap +
                            (.06 + .33 * sync) * alignment + strength * window.rhythm * (.22 * drift + .12 * (1 - lock))
                        if (!cost.isFinite()) continue
                        val plan = MeloXAutoMixPlan(durationMs = duration, outgoingStartMs = start, incomingStartMs = entry,
                            outgoingEndRate = speed.outgoingEnd, incomingStartRate = speed.incomingStart,
                            usedSmartAnalysis = true, profile = choice.profile, strategy = choice.strategy)
                        val risk = voices.risk(start, entry, duration, speed.outgoingEnd, speed.incomingStart, choice.profile, 400)
                        val q = continuity.evaluate(start,entry,duration,speed.outgoingEnd,speed.incomingStart,
                            choice.profile,settings.fadeCurve,coarse=true)
                        val edges = voices.edges(start,entry,duration,speed.outgoingEnd,speed.incomingStart,choice.profile)
                        val coarse = cost + risk.cost + edges.penalty + q.cost + balance(q,duration,risk)
                        trials += Trial(plan, cost, coarse) {
                            "strategy=${choice.strategy} start=$start entry=$entry end=$end firstVoice=$firstVoice safe=$safe pulse=$strength lock=$lock drop=$drop rise=$rise limit=$limit target=${preferred.toLong()} residual=$residual alignment=$alignment overlap=$overlap"
                        }
                    }
                }
            }
        }
        // Keep both long and short solutions from each family, then replay at 100 ms resolution.
        var refined = 0
        for (group in trials.groupBy { it.plan.strategy to it.plan.durationMs / 4000 }.values) {
            val ranked = group.sortedBy { it.coarse }
            val diverse = ranked.distinctBy { t -> with(t.plan) {
                incomingStartMs to (outgoingStartMs + MeloXAutoMixEnvelope.contentDuration(durationMs,1f,outgoingEndRate).toLong())
            } }.take(12) // Keep alternate exits without making device analysis unbounded.

            // Keep an early contender in each bucket even if rough 350 ms samples
            // miss a word or the start of its shared run.
            val early = ranked.minByOrNull { it.plan.outgoingStartMs }
            for (trial in (ranked.take(4) + diverse + listOfNotNull(early)).distinct()) {
                refined++
                val p = trial.plan
                val risk = voices.risk(p.outgoingStartMs, p.incomingStartMs, p.durationMs,
                    p.outgoingEndRate, p.incomingStartRate, p.profile)
                val quality = continuity.evaluate(p.outgoingStartMs,p.incomingStartMs,p.durationMs,
                    p.outgoingEndRate,p.incomingStartRate,p.profile,settings.fadeCurve)
                val edges = voices.edges(p.outgoingStartMs,p.incomingStartMs,p.durationMs,p.outgoingEndRate,p.incomingStartRate,p.profile)
                val reason = quality.reject(p.durationMs,edges,risk.supportedMs > 120) ?: risk.veto(p.durationMs)
                if (reason != null) {
                    rejected[reason] = 1 + (rejected[reason] ?: 0)
                    continue
                }
                val preference = balance(quality,p.durationMs,risk)
                val cost = trial.baseCost + risk.cost + quality.cost + edges.penalty + preference
                if (cost < (leaders[p.strategy]?.first ?: Double.POSITIVE_INFINITY)) {
                    leaders[p.strategy] = cost to quality.summary(p.durationMs,edges)
                    leaderRisks[p.strategy] = risk.summary()
                }
                if (cost >= bestCost || !cost.isFinite()) continue
                bestCost = cost
                best = p.copy(estimatedOverlapMs = quality.overlap)
                report = trial.info() + " $edges $quality low=${p.profile?.lowCenter} mid=${p.profile?.center} high=${p.profile?.highCenter} tail=${p.profile?.tailMix} concurrentMs=${risk.simultaneousMs} exposedMs=${risk.exposedMs.toInt()} maskedMs=${risk.lostMs.toInt()} windowRisk=${risk.summary()} balance=$preference cost=$cost"
            }
        }
        if (best == null && refined > 0) {
            best = continuity.backup(settings,exits,entry,min(budget,incoming.durationMs-entry-500),voices,diagnostic)
        }
        diagnostic("grid candidates=${trials.size} refined=$refined bpm=${outgoing.bpm}/${incoming.bpm} gap=$gap confidence=$confidence " +
            "requested=$requestedDurationMs lastLine=$lastLine exits=$exits " +
            "selected=${best?.durationMs} $report rejected=$rejected leadersMsCost=$leaders leaderRisks=$leaderRisks $beatStats budgetMs=$budget")
        return best
    }

    private fun beatLock(
        out: MeloXAutoMixTrackAnalysis, next: MeloXAutoMixTrackAnalysis, start: Long, entry: Long,
        duration: Long, speed: TempoRates, period: Double,
    ): Double {
        val grid = out.beatTimesMs
        var count = 0
        var score = 0.0
        val from = entry + contentOffset(duration, speed.incomingStart, 1f, .25)
        val to = entry + contentOffset(duration, speed.incomingStart, 1f, .75)
        for (beat in next.beatTimesMs) {
            if (beat < from) continue
            if (beat > to) break
            val progress = MeloXAutoMixEnvelope.progress(beat - entry, duration, speed.incomingStart, 1f)
            val expected = start + contentOffset(duration, 1f, speed.outgoingEnd, progress)
            val idx = grid.binarySearch(expected)
            val delta = if (idx >= 0) 0L else min(
                grid.getOrNull(-idx - 1)?.minus(expected) ?: Long.MAX_VALUE,
                grid.getOrNull(-idx - 2)?.let { expected - it } ?: Long.MAX_VALUE,
            )
            score += (1 - delta / min(120.0, period * .25)).coerceIn(0.0, 1.0)
            count++
        }
        return if (count < 2) 0.0 else score / count
    }

    private fun near(grid: LongArray, time: Long): Boolean {
        val index = grid.binarySearch(time)
        if (index >= 0) return true
        val insert = -index - 1
        return (insert > 0 && time - grid[insert - 1] <= 80) ||
            (insert < grid.size && grid[insert] - time <= 80)
    }

    private fun overlapPenalty(
        outgoingStart: Long,
        incomingStart: Long,
        durationMs: Long,
        outgoingRate: Float,
        incomingRate: Float,
        outgoing: MeloXAutoMixTrackAnalysis,
        incoming: MeloXAutoMixTrackAnalysis,
        profile: AutoMixProfile? = null,
        curve: MeloXAutoMixFadeCurve = MeloXAutoMixFadeCurve.EqualPower,
    ): Double {
        val sampleCount = 16
        val outgoingReference = meanEnergy(outgoing, outgoingStart, 1_000L)
        val incomingEnd = incomingStart + contentOffset(durationMs, incomingRate, 1f, 1.0)
        val incomingReference = meanEnergy(incoming, max(incomingEnd - 1_000L, incomingStart), 1_000L)
        var continuity = 0.0
        var lowCrowding = 0.0
        var midCrowding = 0.0
        var spectralMismatch = 0.0
        var loudnessMismatch = 0.0
        for (sample in 0..sampleCount) {
            val progress = sample.toDouble() / sampleCount
            val outgoingTime = outgoingStart + contentOffset(durationMs, 1f, outgoingRate, progress)
            val incomingTime = incomingStart + contentOffset(durationMs, incomingRate, 1f, progress)
            val outgoingFrame = outgoing.frameAt(outgoingTime) ?: continue
            val incomingFrame = incoming.frameAt(incomingTime) ?: continue
            val gains = profile?.gains(progress, curve) ?: MeloXAutoMixEnvelope.gains(progress, curve)
            val combined = outgoingFrame.energy * gains.outgoing + incomingFrame.energy * gains.incoming
            val expected = outgoingReference + (incomingReference - outgoingReference) * progress
            continuity += abs(combined - expected).coerceAtMost(1.0)
            // Approximate band-center attenuation using the same per-deck EQ as playback.
            val bands = profile?.eq(progress)
            fun scale(db: Double?) = if (db == null || db == 0.0) 1.0 else 10.0.pow(db / 20.0)
            if (!outgoingFrame.midRatio.isFinite() || !incomingFrame.midRatio.isFinite() ||
                !outgoingFrame.lowRatio.isFinite() || !incomingFrame.lowRatio.isFinite() ||
                !outgoingFrame.highRatio.isFinite() || !incomingFrame.highRatio.isFinite()) continue
            lowCrowding += min(
                outgoingFrame.lowRatio * gains.outgoing * scale(bands?.first?.low),
                incomingFrame.lowRatio * gains.incoming * scale(bands?.second?.low),
            )
            midCrowding += min(
                max(outgoingFrame.midRatio - .3f, 0f) * outgoingFrame.energy * gains.outgoing * scale(bands?.first?.mid),
                max(incomingFrame.midRatio - .3f, 0f) * incomingFrame.energy * gains.incoming * scale(bands?.second?.mid),
            )
            loudnessMismatch += (abs(outgoingFrame.loudnessDb - incomingFrame.loudnessDb) / 18.0)
                .coerceAtMost(1.0) * min(gains.outgoing, gains.incoming)
            spectralMismatch += (
                abs(outgoingFrame.lowRatio - incomingFrame.lowRatio) +
                    abs(outgoingFrame.midRatio - incomingFrame.midRatio) +
                    abs(outgoingFrame.highRatio - incomingFrame.highRatio)
                ) * min(gains.outgoing, gains.incoming)
        }
        val divisor = (sampleCount + 1).toDouble()
        return (continuity / divisor * .36 + lowCrowding / divisor * .22 +
            midCrowding / divisor * .17 + spectralMismatch / divisor * .10 + loudnessMismatch / divisor * .15).coerceIn(0.0, 1.0)
    }

    private fun contentOffset(durationMs: Long, startRate: Float, endRate: Float, progress: Double): Long =
        MeloXAutoMixEnvelope.contentDuration(durationMs, startRate, endRate, progress).toLong()

    private fun meanEnergy(analysis: MeloXAutoMixTrackAnalysis, startMs: Long, durationMs: Long): Double {
        val samples = (durationMs / 100L).toInt().coerceAtLeast(1)
        return (0..samples).sumOf { (analysis.frameAt(startMs + durationMs * it / samples)?.energy ?: 0f).toDouble() } / (samples + 1)
    }

    private fun boundaryStrength(analysis: MeloXAutoMixTrackAnalysis, timeMs: Long): Double {
        val novelty = (-800L..800L step 100L).maxOf {
            analysis.frameAt((timeMs + it).coerceAtLeast(0L))?.novelty ?: 0f
        }
        val before = meanEnergy(analysis, (timeMs - 1_500L).coerceAtLeast(0L), 1_500L)
        val after = meanEnergy(analysis, timeMs, 1_500L)
        return (novelty * .75 + abs(after - before) * .25).coerceAtMost(1.0)
    }

    private fun contourPenalty(analysis: MeloXAutoMixTrackAnalysis, timeMs: Long): Double =
        (meanEnergy(analysis, timeMs, 2_000L) - meanEnergy(analysis, (timeMs - 2_000L).coerceAtLeast(0L), 2_000L))
            .coerceIn(0.0, 1.0)

    private fun tempoRates(outgoingBpm: Double, incomingBpm: Double, settings: MeloXAutoMixSettings): TempoRates {
        val alignedIncoming = listOf(incomingBpm / 2, incomingBpm, incomingBpm * 2)
            .minBy { abs(it - outgoingBpm) }
        if (!settings.tempoMatching) return TempoRates(alignedIncoming, 1f, 1f)
        val incomingStart = outgoingBpm / alignedIncoming
        // Try partial correction within both deck limits; avoid chasing unrelated tempi.
        if (abs(incomingStart - 1.0) > min(.20, 2 * settings.maxTempoAdjustment)) {
            return TempoRates(alignedIncoming, 1f, 1f)
        }
        return TempoRates(
            alignedIncomingBpm = alignedIncoming,
            outgoingEnd = (alignedIncoming / outgoingBpm).coerceIn(1.0 - settings.maxTempoAdjustment, 1.0 + settings.maxTempoAdjustment).toFloat(),
            incomingStart = incomingStart.coerceIn(1.0 - settings.maxTempoAdjustment, 1.0 + settings.maxTempoAdjustment).toFloat(),
        )
    }

    private data class TempoRates(
        val alignedIncomingBpm: Double,
        val outgoingEnd: Float,
        val incomingStart: Float,
    )
}
