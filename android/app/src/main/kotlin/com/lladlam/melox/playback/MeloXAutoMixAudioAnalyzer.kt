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
        diagnostic: (String) -> Unit = {},
    ): MeloXAutoMixPlan? {
        val confidence = min(outgoing.confidence, incoming.confidence)
        if (!confidence.isFinite()) { diagnostic("INVALID_CONFIDENCE"); return null }
        if (outgoing.frames.isEmpty() || incoming.frames.isEmpty()) { diagnostic("NO_FRAMES"); return null }
        val firstLine = firstLineMs?.takeIf { it in 0 until incoming.durationMs }
        val lastLine = lastLineEndMs?.coerceIn(0L, outgoing.durationMs.coerceAtLeast(0L))
        // Hard invariant: beats and lyrics can never authorize a seek past the intro.
        val entry = if (!settings.skipQuietOpening) 0L else min(
            incoming.silentLeadMs.coerceIn(0L, 2_000L), ((firstLine ?: Long.MAX_VALUE) - 250L).coerceAtLeast(0L),
        )
        val firstVoice = firstLine?.minus(entry)
        val earlyLine = firstVoice != null && firstVoice <= 3_000L
        if (confidence < settings.minimumConfidence || !outgoing.bpm.isFinite() || outgoing.bpm <= 0 ||
            !incoming.bpm.isFinite() || incoming.bpm <= 0
        ) return AcousticTransition(settings, outgoing, incoming, entry, firstVoice, lastLine, earlyLine)
            .plan(diagnostic) { start, duration ->
                .30 * (1 - boundaryStrength(outgoing, start)) +
                    .40 * overlapPenalty(start, entry, duration, 1f, 1f, outgoing, incoming)
            }
        val rates = tempoRates(outgoing.bpm, incoming.bpm, settings)
        val outgoingBeatMs = 60_000.0 / outgoing.bpm
        val incomingBeatMs = 60_000.0 / rates.alignedIncomingBpm
        val requestedDurationMs = (settings.transitionBars * 4 * (outgoingBeatMs + incomingBeatMs) / 2.0).toLong()
        val tailBudget = (settings.tailCutBars * 4 * outgoingBeatMs).toLong().coerceAtLeast(0L)
        val quietTail = (outgoing.durationMs - max(outgoing.lastAudibleMs, lastLine ?: 0L) - 250L).coerceAtLeast(0L)
        val end = outgoing.durationMs - max(MeloXAutoMixPlanner.HANDOFF_GUARD_MS, min(tailBudget, quietTail))
        val outSpeed = (1.0 + rates.outgoingEnd) / 2
        val inSpeed = (1.0 + rates.incomingStart) / 2
        val head = incoming.frameAt(entry + 1_000) ?: return null
        val tail = outgoing.frameAt(end - 2_000) ?: return null
        val tempoGap = abs(outgoing.bpm / rates.alignedIncomingBpm - 1.0)
        val cap = when {
            earlyLine -> 2_500L
            tempoGap > .12 || min(head.midRatio, tail.midRatio) > .58f -> 4_000L
            min(head.energy, tail.energy) < .10f -> 5_000L
            min(head.lowRatio, tail.lowRatio) > .38f && tempoGap < .06 && confidence > .5 -> 12_000L
            else -> 7_000L
        }
        val minimum = MeloXAutoMixPlanner.MIN_DURATION_MS
        val vocalLimit = firstVoice?.let { max(minimum, ((it - 200) / inSpeed).toLong()) } ?: cap
        val tailLimit = lastLine?.let { max(minimum, ((end - it) / outSpeed).toLong()) } ?: cap
        val limit = minOf(requestedDurationMs, cap, vocalLimit, tailLimit,
            ((incoming.durationMs - entry - 500) / inSpeed).toLong(), ((end - 500) / outSpeed).toLong())
        if (limit < minimum) return null
        val target = end - (limit * outSpeed).toLong()
        val latest = end - (max(minimum, limit * 2 / 3) * outSpeed).toLong()
        // Vary duration instead of moving the exit or skipping forward on the new deck.
        val starts = linkedSetOf(target)
        for (grid in listOf(outgoing.beatTimesMs, outgoing.downbeatTimesMs, outgoing.phraseBoundariesMs)) {
            grid.filterTo(starts) { it in target..latest }
        }
        val firstBeat = incoming.beatTimesMs.firstOrNull { it >= entry && it - entry <= incomingBeatMs * 2 }
        fun aligned(start: Long): Double {
            val phase = (firstBeat?.minus(entry) ?: 0L) / rates.incomingStart
            val beatTime = start + phase.toLong()
            fun near(grid: LongArray): Boolean {
                val index = grid.binarySearch(beatTime)
                if (index >= 0) return true
                val insert = -index - 1
                return (insert > 0 && beatTime - grid[insert - 1] <= 80) ||
                    (insert < grid.size && grid[insert] - beatTime <= 80)
            }
            return when {
                near(outgoing.phraseBoundariesMs) -> 0.0
                near(outgoing.downbeatTimesMs) -> .30
                near(outgoing.beatTimesMs) -> .65
                else -> 1.0
            }
        }
        if (firstBeat != null) {
            val phase = ((firstBeat - entry) / rates.incomingStart).toLong()
            outgoing.beatTimesMs.forEach { if (it - phase in target..latest) starts += it - phase }
        }
        fun length(start: Long) = ((end - start) / outSpeed).toLong().coerceIn(minimum, limit)
        val start = starts.minByOrNull { t ->
            val duration = length(t)
            val timing = (limit - duration).toDouble() / limit
            val overlap = overlapPenalty(t, entry, duration, rates.outgoingEnd, rates.incomingStart, outgoing, incoming)
            0.30 * timing + .22 * aligned(t) + .18 * (1 - boundaryStrength(outgoing, t)) +
                .10 * contourPenalty(outgoing, t) + .20 * overlap
        } ?: return null
        val duration = length(start)
        return MeloXAutoMixPlan(
            durationMs = duration,
            outgoingStartMs = start,
            incomingStartMs = entry,
            outgoingEndRate = rates.outgoingEnd,
            incomingStartRate = rates.incomingStart,
            usedSmartAnalysis = true,
            profile = AutoMixProfile.forPair(outgoing, incoming,
                start + contentOffset(duration, 1f, rates.outgoingEnd, .5),
                entry + contentOffset(duration, rates.incomingStart, 1f, .5), earlyLine),
        )
    }

    private fun overlapPenalty(
        outgoingStart: Long,
        incomingStart: Long,
        durationMs: Long,
        outgoingRate: Float,
        incomingRate: Float,
        outgoing: MeloXAutoMixTrackAnalysis,
        incoming: MeloXAutoMixTrackAnalysis,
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
            val gains = MeloXAutoMixEnvelope.gains(progress, MeloXAutoMixFadeCurve.EqualPower)
            val combined = outgoingFrame.energy * gains.outgoing + incomingFrame.energy * gains.incoming
            val expected = outgoingReference + (incomingReference - outgoingReference) * progress
            continuity += abs(combined - expected).coerceAtMost(1.0)
            lowCrowding += min(
                outgoingFrame.lowRatio * gains.outgoing,
                incomingFrame.lowRatio * gains.incoming,
            )
            midCrowding += min(
                max(outgoingFrame.midRatio - .3f, 0f) * outgoingFrame.energy * gains.outgoing,
                max(incomingFrame.midRatio - .3f, 0f) * incomingFrame.energy * gains.incoming,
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
        if (abs(incomingStart - 1.0) > settings.maxTempoAdjustment) {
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
