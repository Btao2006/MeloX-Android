package com.lladlam.melox.playback

import androidx.media3.common.Player
import com.lladlam.melox.core.diagnostics.AutoMixHistory
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricSyllable
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloXAutoMixTest {
    private val savedThreshold = MeloXAutoMixSettings(minimumConfidence = .42, skipQuietOpening = false)
    private fun measuredTrack() = analysis(60_000, 150.0, false).copy(
        confidence = .303, blockPowers = FloatArray(600) { .01f })

    @Test fun continuousQuietOutroMovesHandoffButNeverSkipsIntro() {
        // Original pair's durations and confidence; synthetic 5.9s silent suffix, not a real recording.
        val out = analysis(368_000, 79.6, false).copy(confidence = .502, lastAudibleMs = 362_100,
            blockPowers = FloatArray(3680) { if (it < 3621) .01f else 0f })
        val next = measuredTrack().copy(silentLeadMs = 2_000)
        val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(savedThreshold, out, next, lastLineEndMs = 301_710))
        assertEquals(362_350L, plan.outgoingStartMs + plan.durationMs)
        assertEquals(0L, plan.incomingStartMs)
        assertEquals("acoustic", plan.analysisMode)
        assertEquals(1f, plan.outgoingEndRate)
        val bounded = requireNotNull(MeloXAutoMixTransitionScorer.plan(savedThreshold.copy(tailCutBars = 2), out, next))
        assertTrue(bounded.outgoingStartMs + bounded.durationMs >= 364_000L)
        assertEquals(null, MeloXAutoMixTransitionScorer.plan(savedThreshold.copy(tailCutBars = 0), out, next))
        assertEquals(null, MeloXAutoMixTransitionScorer.plan(savedThreshold, out, next, lastLineEndMs = 367_000))
    }

    @Test fun quietBreakDoesNotCutAnAudibleCoda() {
        val a = measuredTrack().copy(lastAudibleMs = 50_000,
            blockPowers = FloatArray(600) { if (it in 500..559) 0f else .01f })
        val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(savedThreshold, a, measuredTrack()))
        assertEquals(59_300L, plan.outgoingStartMs + plan.durationMs)
    }

    @Test fun isolatedSilentFrameDoesNotRejectMinimumLengthMix() {
        val a = measuredTrack()
        // BeatNet emits every 20 ms. frameAt(750) rounds up to the 760 ms frame.
        val b = a.copy(frames = (0L until a.durationMs step 20L).map { time ->
            val frame = requireNotNull(a.frameAt(time))
            frame.copy(timeMs = time, energy = if (time == 760L) 0f else frame.energy)
        })
        assertEquals(0f, requireNotNull(b.frameAt(750)).energy)
        val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(savedThreshold, a, b, firstLineMs = 1_200))
        assertEquals(1_500L, plan.durationMs)
        assertEquals(0L, plan.incomingStartMs)
        val silent = b.copy(frames = b.frames.map { if (it.timeMs < 1_000L) it.copy(energy = 0f) else it })
        assertEquals(null, MeloXAutoMixTransitionScorer.plan(savedThreshold, a, silent, firstLineMs = 1_200))
    }

    @Test fun missingSpectrumUsesLevelWithFlatEq() {
        val a = measuredTrack()
        val b = a.copy(blockPowers = FloatArray(600) { .001f }, frames = a.frames.map { it.copy(midRatio = Float.NaN) })
        val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(savedThreshold, a, b))
        assertEquals("level", plan.analysisMode)
        assertTrue(plan.durationMs in 1500L..3000L)
        val profile = requireNotNull(plan.profile)
        assertTrue(profile.differenceDb > 9 && profile.eq(.5).first.isFlat && profile.eq(.5).second.isFlat)
    }

    @Test fun oldCacheNeedsRealFrameRmsAndNeverClaimsSmartEq() {
        val a = measuredTrack()
        val old = a.copy(blockPowers = floatArrayOf(), frames = a.frames.map { it.copy(loudnessDb = -22f) })
        val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(savedThreshold, old, a))
        assertEquals("short-rms", plan.analysisMode)
        assertTrue(!plan.usedSmartAnalysis && plan.profile == null && plan.durationMs in 1500L..2000L)
        assertEquals(null, MeloXAutoMixTransitionScorer.plan(savedThreshold, a.copy(blockPowers = floatArrayOf()), a))
        assertEquals(null, MeloXAutoMixTransitionScorer.plan(savedThreshold, old.copy(blockPowers = FloatArray(600)), a))
    }

    @Test fun rejectionReportsSideAndFailureWithoutGuessingSilenceFromMissingData() {
        val a = measuredTrack()
        fun rejected(out: MeloXAutoMixTrackAnalysis, next: MeloXAutoMixTrackAnalysis, reason: String) {
            var log = ""
            assertEquals(null, MeloXAutoMixTransitionScorer.plan(savedThreshold, out, next) { log = it })
            assertTrue(log, "NO_VALID_CANDIDATE" in log && reason in log && "blocks=" in log)
        }
        rejected(a.copy(blockPowers = FloatArray(300) { .01f }), a, "OUTRO_INSUFFICIENT_COVERAGE")
        rejected(a, a.copy(blockPowers = FloatArray(600)), "QUIET_INTRO")
        rejected(a.copy(blockPowers = floatArrayOf()), a, "OUTRO_NO_POWER_DATA")
        rejected(a, a.copy(frames = a.frames.map { it.copy(energy = Float.NaN) }), "INTRO_INVALID_ENERGY")
    }

    @Test fun deckFadePreservesLiveMasterMuteDuckAndCancel() {
        val a = AutoMixDeckGain()
        val b = AutoMixDeckGain()
        assertEquals(.8f, a.rendererVolume(.8f))
        assertEquals(0f, b.envelopeGain(0f))
        assertEquals(0f, b.rendererVolume(.8f))
        assertEquals(.2f, a.envelopeGain(.25f))
        assertEquals(.4f, b.envelopeGain(.5f))
        assertEquals(.1f, a.rendererVolume(.4f))
        assertEquals(.2f, b.rendererVolume(.4f))
        assertEquals(0f, b.rendererVolume(0f))
        assertEquals(0f, b.envelopeGain(1f))
        assertEquals(.4f, a.envelopeGain(1f))
        assertEquals(.4f, b.rendererVolume(.4f))
        assertEquals(0f, b.envelopeGain(Float.NaN))
    }

    @Test
    fun periodicOnsetsProduceConfidentTempo() {
        val frameRate = 21.533203125
        val signal = List(640) { index ->
            when (index % 11) {
                0 -> 1.0
                1, 10 -> 0.45
                else -> 0.03
            }
        }

        val (bpm, confidence) = MeloXAutoMixAudioAnalyzer.estimateTempoSignal(signal, frameRate)

        assertTrue(bpm in 110.0..125.0)
        assertTrue("confidence=$confidence", confidence > .42)
    }

    @Test
    fun nonPeriodicActivityDoesNotGainConfidenceFromDensityAlone() {
        val frameRate = 21.533203125
        var state = 0x12345678
        val signal = List(640) {
            state = state * 1103515245 + 12345
            ((state ushr 8) and 0xffff) / 65535.0
        }

        val (_, confidence) = MeloXAutoMixAudioAnalyzer.estimateTempoSignal(signal, frameRate)

        assertTrue("confidence=$confidence", confidence < .42)
    }

    @Test
    fun transportCommandsHaveDistinctTransitionBehavior() {
        assertEquals(
            MeloXAutoMixTransportAction.PauseAndCancel,
            transportAction(Player.COMMAND_PLAY_PAUSE),
        )
        assertEquals(
            MeloXAutoMixTransportAction.CancelThenAllow,
            transportAction(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM),
        )
        assertEquals(
            MeloXAutoMixTransportAction.CancelThenAllow,
            transportAction(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
        )
        assertEquals(
            MeloXAutoMixTransportAction.ContinueOnIncoming,
            transportAction(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM),
        )
    }

    @Test
    fun nextBeforeTransitionStartsCancelsPreparedDeckAndUsesNormalSkip() {
        assertEquals(
            MeloXAutoMixTransportAction.CancelThenAllow,
            MeloXAutoMixTransportPolicy.action(
                command = Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                hasPreparedMix = true,
                transitionStarted = false,
                playWhenReady = true,
            ),
        )
    }

    private fun transportAction(command: Int) = MeloXAutoMixTransportPolicy.action(
        command = command,
        hasPreparedMix = true,
        transitionStarted = true,
        playWhenReady = true,
    )

    @Test
    fun equalPowerEnvelopeKeepsMidpointPowerConstant() {
        val gains = MeloXAutoMixEnvelope.gains(.5, MeloXAutoMixFadeCurve.EqualPower)
        assertEquals((sqrt(.5)).toFloat(), gains.outgoing, .001f)
        assertEquals((sqrt(.5)).toFloat(), gains.incoming, .001f)
    }

    @Test
    fun fallbackCrossfadeHonorsTailCut() {
        val plan = MeloXAutoMixPlanner.plan(
            settings = MeloXAutoMixSettings(
                fallback = MeloXAutoMixFallback.Crossfade,
                fixedDurationMs = 8_000L,
                tailCutBars = 4,
            ),
            outgoingRemainingMs = 20_000L,
        )
        assertEquals(8_000L, plan.durationMs)
        assertEquals(8_000L, plan.outgoingEndOffsetMs)
    }

    @Test
    fun fixedCrossfadeStartsAtRequestedRemainingTime() {
        val plan = MeloXAutoMixPlanner.plan(
            settings = MeloXAutoMixSettings(mode = MeloXAutoMixMode.Fixed, fixedDurationMs = 8_000L),
            outgoingRemainingMs = 7_980L,
        )
        assertEquals(7_980L, plan.durationMs)
        assertTrue(7_980L <= plan.durationMs + plan.outgoingEndOffsetMs)
    }

    @Test
    fun smartScorerProducesPhraseAlignedBoundedPlan() {
        val outgoing = analysis(durationMs = 180_000L, bpm = 120.0, rising = false)
        val incoming = analysis(durationMs = 180_000L, bpm = 122.0, rising = true)
        val plan = MeloXAutoMixTransitionScorer.plan(MeloXAutoMixSettings(), outgoing, incoming)

        requireNotNull(plan)
        assertTrue(plan.usedSmartAnalysis)
        assertTrue(plan.durationMs in 3_000L..32_000L)
        assertTrue(plan.outgoingStartMs > 90_000L)
        assertEquals(0L, plan.incomingStartMs)
        assertTrue(plan.outgoingStartRate in .90f..1.10f)
        assertEquals(120f / 122, plan.incomingStartRate, .0001f)
        assertEquals(122f / 120, plan.outgoingEndRate, .0001f)
    }

    @Test
    fun defaultConfidenceAcceptsLoggedBeatNetPairButStillRejectsWeakerPair() {
        val settings = MeloXAutoMixSettings()
        val outgoing = analysis(218_250L, 135.2, rising = false).copy(confidence = .293)
        val incoming = analysis(115_449L, 136.4, rising = true).copy(confidence = .238)
        val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(settings, outgoing, incoming))

        assertTrue(plan.usedSmartAnalysis)
        assertEquals((135.2 / 136.4).toFloat(), plan.incomingStartRate, .0001f)
        assertEquals(null, MeloXAutoMixTransitionScorer.plan(settings, outgoing, incoming.copy(confidence = .229)))
        assertEquals(null, MeloXAutoMixTransitionScorer.plan(settings.copy(minimumConfidence = .42), outgoing, incoming))
    }

    @Test
    fun audioReactivePulsePeaksOnBeatAndFallsOutsideWindow() {
        val beats = longArrayOf(1_000L, 2_000L)
        assertEquals(1f, MeloXAudioReactiveRuntime.pulseAt(beats, 1_000L, 200L), .001f)
        assertEquals(.5f, MeloXAudioReactiveRuntime.pulseAt(beats, 1_100L, 200L), .001f)
        assertEquals(0f, MeloXAudioReactiveRuntime.pulseAt(beats, 1_300L, 200L), .001f)
    }

    @Test
    fun audioReactivePulseUsesNearestEventOnEitherSide() {
        val beats = longArrayOf(1_000L, 2_000L)
        assertEquals(.75f, MeloXAudioReactiveRuntime.pulseAt(beats, 1_950L, 200L), .001f)
        assertEquals(0f, MeloXAudioReactiveRuntime.pulseAt(longArrayOf(), 1_000L, 200L), .001f)
    }

    @Test
    fun equalizerAcceptsEmptyPipelineInputBeforeFirstPcmFrame() {
        val processor = MeloXAutoMixEqualizerProcessor()
        val empty = androidx.media3.common.audio.AudioProcessor.EMPTY_BUFFER
        processor.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(44_100, 2,
            androidx.media3.common.C.ENCODING_PCM_16BIT))
        processor.flush(androidx.media3.common.audio.AudioProcessor.StreamMetadata.DEFAULT)
        processor.queueInput(empty)
        assertEquals(0, processor.getOutput().remaining())

        val pcm = java.nio.ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder())
        pcm.putShort(1_234).putShort((-1_234).toShort()).flip()
        processor.queueInput(pcm)
        val output = processor.getOutput()
        assertEquals(0, pcm.remaining())
        assertEquals(1_234, output.short.toInt())
        assertEquals(-1_234, output.short.toInt())
    }

    @Test
    fun equalizerPreservesHistoryAcrossSpeedFlushAndClearsItAtStreamBoundary() {
        val format = androidx.media3.common.audio.AudioProcessor.AudioFormat(48_000, 1,
            androidx.media3.common.C.ENCODING_PCM_16BIT)
        val metadata = androidx.media3.common.audio.AudioProcessor.StreamMetadata.DEFAULT
        val processor = MeloXAutoMixEqualizerProcessor()
        processor.configure(format)
        processor.flush(metadata)
        processor.gains = MeloXAutoMixEqualizerEnvelope.Gains(-12.0, 0.0, 0.0)

        fun process(sample: Short): Int {
            val pcm = java.nio.ByteBuffer.allocateDirect(2).order(java.nio.ByteOrder.nativeOrder())
            pcm.putShort(sample).flip()
            processor.queueInput(pcm)
            return processor.getOutput().short.toInt()
        }

        process(24_000)
        processor.queueEndOfStream()
        processor.flush(metadata)
        assertTrue(process(0) != 0)
        processor.markStreamBoundary()
        processor.flush(metadata)
        assertEquals(0, process(0))
    }

    @Test
    fun equalizerUsesThreeBandEnvelope() {
        val flat = MeloXAutoMixEqualizerEnvelope.Gains.Flat
        assertEquals(flat, MeloXAutoMixEqualizerEnvelope.gains(0.0).first)
        assertEquals(MeloXAutoMixEqualizerEnvelope.Gains(-12.0, -2.5, -1.0),
            MeloXAutoMixEqualizerEnvelope.gains(0.0).second)
        assertEquals(MeloXAutoMixEqualizerEnvelope.Gains(-12.0, -3.5, -1.5),
            MeloXAutoMixEqualizerEnvelope.gains(1.0).first)
        assertEquals(flat, MeloXAutoMixEqualizerEnvelope.gains(1.0).second)
    }

    @Test
    fun playbackPositionAccountsForBothDecksChangingTempo() {
        val duration = 16_000L
        for ((start, end) in listOf(1f to 1.08f, .925f to 1f)) {
            val position = MeloXAutoMixEnvelope.contentDuration(duration, start, end, .3).toLong()
            assertEquals(.3, MeloXAutoMixEnvelope.progress(position, duration, start, end), .0001)
        }
    }

    @Test
    fun beatNetRefinesBeatsAndUsesDownbeatActivations() {
        val beat = FloatArray(1600) { .01f }
        val downbeat = FloatArray(1600) { .01f }
        for (index in 0 until 63) {
            val nominal = 10 + index * 25
            beat[nominal] = .65f
            beat[nominal + if (index % 3 == 0) 1 else 0] = .99f
            if (index % 4 == 1) downbeat[nominal + if (index % 3 == 0) 1 else 0] = .99f
        }
        val result = MeloXBeatNet.decode(beat, downbeat)
        assertEquals(120.0, result.bpm, .001)
        assertTrue(result.confidence > .42)
        assertEquals(11, result.beats.first())
        assertEquals(35, result.downbeats.first())
    }

    @Test
    fun lateBeatAndLegacyEnergyDoNotSkipMusic() {
        val track = analysis(180_000, 120.0, true)
        val late = track.copy(firstAudibleMs = 27_000, beatTimesMs = longArrayOf(27_000),
            phraseBoundariesMs = longArrayOf(32_000), downbeatTimesMs = longArrayOf(32_000))
        for (enabled in listOf(true, false)) {
            val settings = MeloXAutoMixSettings(skipQuietOpening = enabled)
            val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(settings, track, late))
            assertEquals(0L, plan.incomingStartMs)
            assertEquals(0.0, requireNotNull(plan.profile).differenceDb, 0.0)
            assertTrue(plan.durationMs <= 7_000)
            val silence = requireNotNull(MeloXAutoMixTransitionScorer.plan(settings, track, late.copy(silentLeadMs = 18_000)))
            assertEquals(if (enabled) 2_000L else 0L, silence.incomingStartMs)
        }
    }

    @Test
    fun meterRetainsQuietAudioAndCapsDigitalSilence() {
        fun intro(ms: Int): Long {
            val meter = AutoMixMeter(48_000, 2)
            repeat(48 * ms) { meter.add(0, 0f); meter.add(1, 0f) }
            meter.add(0, 0f)
            meter.add(1, .0001f)
            return meter.skipMs()
        }
        assertEquals(0L, intro(0))
        assertEquals(880L, intro(1_000))
        assertEquals(2_000L, intro(4_000))
        assertEquals(null, FloatArray(30).mixLevel(1_500))
    }

    @Test
    fun kPowerDoesNotCancelOppositeStereoChannels() {
        for (rate in listOf(44_100, 48_000)) {
            val meter = AutoMixMeter(rate, 2)
            repeat(rate * 3) {
                val x = (.1 * kotlin.math.sin(2 * kotlin.math.PI * 1000 * it / rate)).toFloat()
                meter.add(0, x)
                meter.add(1, -x)
            }
            assertEquals(30, meter.powers().size)
            assertEquals(-20.0, requireNotNull(meter.powers().mixLevel(1_500)), .15)
        }
    }

    @Test
    fun vocalHintsShortenOverlapWithoutMovingToFirstLyric() {
        val track = analysis(180_000, 120.0, true)
        val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(MeloXAutoMixSettings(),
            track.copy(lastAudibleMs = 160_000), track.copy(silentLeadMs = 1_000), 100, 179_000))
        assertEquals(0L, plan.incomingStartMs)
        assertTrue(plan.durationMs in 1_500L..2_500L)
        assertTrue(plan.outgoingStartMs + plan.durationMs >= 179_000)
        assertTrue(requireNotNull(plan.profile).center < .5)
    }

    @Test
    fun phraseBoundaryChangesStartButNotExit() {
        val track = analysis(180_000, 120.0, false).copy(phraseBoundariesMs = longArrayOf(173_000))
        val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(MeloXAutoMixSettings(), track, track))
        assertEquals(173_000L, plan.outgoingStartMs)
        assertEquals(179_300L, plan.outgoingStartMs + plan.durationMs)
    }

    @Test
    fun asymmetricProfileSharesClockWithEqAndOnlyAttenuates() {
        val quiet = analysis(60_000, 120.0, false).copy(blockPowers = FloatArray(600) { .001f })
        val loud = quiet.copy(blockPowers = FloatArray(600) { .01f })
        val softBass = quiet.copy(frames = quiet.frames.map { it.copy(lowRatio = .02f) })
        val adapted = AutoMixProfile.forPair(loud, quiet, 55_000, 3_000, false)
        val reverse = AutoMixProfile.forPair(quiet, loud, 55_000, 3_000, false)
        assertTrue(adapted.center < .5 && reverse.center > .5)
        assertEquals(.5, adapted.time(adapted.center), .00001)
        val thin = AutoMixProfile.forPair(loud, softBass, 55_000, 3_000, false)
        assertTrue(adapted.eq(0.0).second.low < thin.eq(0.0).second.low)
        for (profile in listOf(adapted, reverse)) {
            assertTrue(profile.eq(0.0).first.isFlat && profile.eq(1.0).second.isFlat)
            for (curve in MeloXAutoMixFadeCurve.entries) {
                assertEquals(1f, profile.gains(0.0, curve).outgoing, .00001f)
                assertEquals(1f, profile.gains(1.0, curve).incoming, .00001f)
                for (i in 0..100) {
                    val p = i / 100.0
                    val base = MeloXAutoMixEnvelope.gains(profile.time(p), curve)
                    val actual = profile.gains(p, curve)
                    assertTrue(actual.outgoing in 0f..base.outgoing && actual.incoming in 0f..base.incoming)
                }
            }
        }
    }

    @Test fun loggedPairUsesMeasuredAudioWithoutBeatGridAtSavedThreshold() {
        val default = MeloXAutoMixSettings.readConfidence { key, value ->
            assertEquals("automix_minimum_confidence", key)
            value
        }
        assertEquals(.23, default, 0.0)
        val saved = MeloXAutoMixSettings.readConfidence { _, _ -> .42f }
        assertEquals(.42, saved, 0.0)
        val settings = MeloXAutoMixSettings(minimumConfidence = saved)
        val out = analysis(60_000, 150.0, false).copy(confidence = .303, blockPowers = FloatArray(600) { .01f })
        val next = analysis(60_000, 107.4, true).copy(confidence = .349, blockPowers = FloatArray(600) { .001f })
        val plan = requireNotNull(MeloXAutoMixTransitionScorer.plan(settings, out, next))
        assertTrue(plan.beatIndependent && plan.usedSmartAnalysis)
        assertTrue(plan.durationMs in 1500L..4000L)
        assertEquals(0L, plan.incomingStartMs)
        assertEquals(60_000 - MeloXAutoMixPlanner.HANDOFF_GUARD_MS, plan.outgoingStartMs + plan.durationMs)
        assertEquals(1f, plan.incomingStartRate)
        assertEquals(1f, plan.outgoingEndRate)
        val profile = requireNotNull(plan.profile)
        assertTrue(profile.differenceDb > 9 && profile.center < .5 && profile.mid > 0)
        assertEquals(plan, MeloXAutoMixTransitionScorer.plan(settings, out.copy(bpm = 109.0, beatTimesMs = longArrayOf()), next))
        val grid = requireNotNull(MeloXAutoMixTransitionScorer.plan(settings.copy(minimumConfidence = default), out, next))
        assertTrue(!grid.beatIndependent && grid.incomingStartRate == 1f && grid.outgoingEndRate == 1f)
        assertEquals(null, MeloXAutoMixTransitionScorer.plan(settings, out, next.copy(blockPowers = FloatArray(600))))
        assertEquals(null, MeloXAutoMixTransitionScorer.plan(settings.copy(fallback = MeloXAutoMixFallback.Normal), out, next))
        val short = requireNotNull(MeloXAutoMixTransitionScorer.plan(settings.copy(fallback = MeloXAutoMixFallback.ShortCrossfade),
            out, next.copy(silentLeadMs = 25_000), firstLineMs = 2_200))
        assertTrue(short.durationMs <= 2500 && short.incomingStartMs == 1950L)
    }

    private fun analysis(durationMs: Long, bpm: Double, rising: Boolean): MeloXAutoMixTrackAnalysis {
        val frames = (0L..durationMs step 250L).map { time ->
            val normalized = time.toFloat() / durationMs
            val energy = if (rising) .22f + normalized * .48f else .70f - normalized * .38f
            MeloXAutoMixFrame(
                timeMs = time,
                energy = energy,
                lowRatio = .32f,
                midRatio = .48f,
                highRatio = .20f,
                novelty = if (time % 2_000L == 0L) .85f else .10f,
                onset = if (time % 500L == 0L) .76f else .08f,
            )
        }
        val beats = (0L..durationMs step 500L).toList().toLongArray()
        return MeloXAutoMixTrackAnalysis(
            bpm = bpm,
            confidence = .82,
            firstAudibleMs = 0L,
            lastAudibleMs = durationMs,
            beatTimesMs = beats,
            downbeatTimesMs = beats.filterIndexed { index, _ -> index % 4 == 0 }.toLongArray(),
            phraseBoundariesMs = beats.filterIndexed { index, _ -> index % 16 == 0 }.toLongArray(),
            frames = frames,
        )
    }

    @Test fun sameAnchorCanProduceFiveIndependentProfiles() {
        val options = mixChoices(AutoMixProfile(.6, 0.0, .9, .2, .1), 12000, null, null,
            .5, .2, .85, .05, .0, true)
        assertEquals(setOf(AutoMixStrategy.Energy, AutoMixStrategy.EQ, AutoMixStrategy.Beat,
            AutoMixStrategy.Phrase, AutoMixStrategy.Outro), options.map { it.strategy }.toSet())
        assertEquals(5, options.map { it.profile }.distinct().size)
        assertEquals(16000.0, MixWindow.EQ.target(24000, 0.0, .265), .01)
        assertTrue(MixWindow.EQ.target(24000, 1.0, .265) > MixWindow.Beat.target(24000, 1.0, .265))
    }

    @Test fun delayedIncomingReachesUnityBeforeHandoffWithoutStep() {
        var previous = 0.0
        var gain = 0f
        val profile = AutoMixProfile(.5695, -12.0, .79, .07, .02)
        for (t in (0L..1991L step 20) + 1991L) {
            val p = MeloXAutoMixEnvelope.handoffProgress(previous, t / 1991.0,
                (t - 184).coerceAtLeast(0) / 1991.0, 1991 - t, 1991)
            val next = profile.gains(p, MeloXAutoMixFadeCurve.EqualPower).incoming
            assertTrue(p >= previous && next - gain < .05f)
            previous = p
            gain = next
        }
        assertEquals(1f, gain, .00001f)
        assertEquals(.2, MeloXAutoMixEnvelope.handoffProgress(.2, .4, .2, 5000, 8000), .0001)
    }

    @Test fun lyricBoundsUseWordEndsAndIgnoreUntimedText() {
        val doc = LyricsDocument(listOf(LyricLine(0, text = " "), LyricLine(1200, 1800, "a",
            syllables = listOf(LyricSyllable("a", 1200, 3300)))))
        assertEquals(1200L to 3300L, doc.mixBounds())
        assertEquals(null, doc.copy(isUnsynchronized = true).mixBounds())
        assertEquals(null, LyricsDocument(emptyList()).mixBounds())
    }

    @Test fun separateHistoryIsBoundedAndKeepsLatestDecision() {
        repeat(120) { AutoMixHistory.record("test-$it") }
        val lines = AutoMixHistory.snapshot().lines()
        assertEquals(96, lines.size)
        assertTrue(lines.first().endsWith("test-24") && lines.last().endsWith("test-119"))
    }

    @Test fun stalledDeckCannotPullGainAheadOfPlayback() {
        assertEquals(0.0, MeloXAutoMixEnvelope.handoffProgress(0.0, .95, 0.0, 50, 1991), .00001)
    }

    @Test fun accompanimentExtendsMeasuredVoiceRange() {
        val doc = LyricsDocument(listOf(LyricLine(1000, 500, "a", accompaniment = listOf(
            com.lladlam.melox.core.lyrics.LyricAccompaniment(800, 2800, "b")))))
        assertEquals(800L to 3600L, doc.mixBounds())
    }
    @Test fun intervalsPreserveWordGapsAndMergeBacking() {
        val d = LyricsDocument(listOf(LyricLine(0, 9000, "a b", syllables=listOf(
            LyricSyllable("a", 400, 1100), LyricSyllable("b", 5000, 5800)),
            accompaniment=listOf(com.lladlam.melox.core.lyrics.LyricAccompaniment(900, 900, "c")))))
        assertEquals(listOf(400L..1800L, 5000L..5800L), d.mixIntervals())
    }

    @Test fun gapIsNotDuetAndSustainedDuetCostsMore() {
        val a=analysis(60000,120.0,false)
        fun risk(next: LongRange) = MixVoices(a, a, listOf(50000L..52000L, 58000L..59500L),
            listOf(next), MeloXAutoMixFadeCurve.EqualPower).risk(50000,0,10000,1f,1f,null)
        assertEquals(0L,risk(2500L..7200L).simultaneousMs)
        assertTrue(risk(0L..10000L).cost > risk(1800L..2300L).cost)
    }

    @Test fun earlyVocalPreservesTailAndNormalizesPowerForEveryCurve() {
        val options = mixChoices(AutoMixProfile(.5,0.0,.9,.8,.5),19065,0,343,.3,.5,.9,.01,0.0,true)
        assertTrue(options.any { it.strategy == AutoMixStrategy.Outro })
        for ((_,profile) in options) for (curve in MeloXAutoMixFadeCurve.entries) {
            assertTrue(profile.gains(343.0/19065,curve).incoming in .09f.. .18f)
            assertTrue(profile.gains(1000.0/19065,curve).incoming in .35f.. .48f)
            assertTrue(profile.gains(.40,curve).outgoing > .04f)
            assertEquals(1f,profile.gains(1.0,curve).incoming)
            assertEquals(1f,profile.gains(0.0,curve).outgoing)
            for (i in 0..100) {
                val (l,r) = profile.gains(i/100.0,curve)
                assertTrue(l*l+r*r <= 1.00001f)
            }
            assertTrue(profile.eq(.05).second.low < profile.eq(.05).second.mid)
        }
    }

    @Test fun earlyEntryDoesNotExcludeOtherFamilies() {
        val families = mixChoices(AutoMixProfile(.5,0.0,.95,.8,.9),17000,8500,3000,.3,.5,.9,.01,0.0,true)
        assertEquals(6, families.map { it.strategy }.distinct().size)
    }

    @Test fun leadFollowsSingingNotJustElapsedTime() {
        val latch=MixLeadLatch()
        val g=MeloXAutoMixEnvelope.Gains(.60f,.65f)
        assertTrue(!latch.update(78,.01,g,false,true))
        assertTrue(!latch.update(800,.2,g,false,true))
        assertTrue(!latch.update(1000,.3,g,true,true))
        assertTrue(!latch.update(1250,.4,g,false,true))
        assertTrue(latch.update(1550,.5,g,false,true))
        assertTrue(latch.update(3000,.95,g,true,false))
    }

    @Test fun continuousHoleAndIdleTailLoseToRealOverlap() {
        val t=measuredTrack()
        val p=AutoMixProfile(.5,0.0,.7,.6,.5,spanMs=16000)
        fun measure(a:MeloXAutoMixTrackAnalysis,b:MeloXAutoMixTrackAnalysis,profile:AutoMixProfile)=
            MixContinuity(a,b).evaluate(44000,0,16000,1f,1f,profile,MeloXAutoMixFadeCurve.EqualPower)
        val healthy=measure(t,t,p)
        val silent=t.copy(blockPowers=FloatArray(600))
        val hole=measure(silent,silent,p)
        assertTrue(hole.hole==16000L && hole.overlap==0L && hole.cost>healthy.cost)
        val tail=t.copy(blockPowers=FloatArray(600){if(it>490) .000001f else .01f})
        val late=measure(tail,t,p.copy(center=.88))
        val normal=measure(tail,t,p)
        assertTrue(late.cost>normal.cost && late.hole>normal.hole)
    }
    @Test fun ignoreCreditsButKeepRealZeroTimeLine() {
        val d=LyricsDocument(listOf(LyricLine(0,5000,"纯音乐，请欣赏"), LyricLine(5000,400,"作曲：A")))
        assertTrue(d.mixIntervals().isEmpty())
        assertEquals(0L to 5000L,LyricsDocument(listOf(LyricLine(0,5000,"A"))).mixBounds())
    }
    @Test fun pickupNeverRunsAheadOfDelayedClock() {
        for (d in listOf(1500L,8000L,20531L)) {
            var prev=0.0
            var gain=0f
            val profile=mixChoices(AutoMixProfile(.5,0.0,.8,.8,.5),d,0,600,.706,.676,.06,.7,.8,false).first().profile
            for(ms in 0L..d+25 step 25) {
                prev=MeloXAutoMixEnvelope.handoffProgress(prev,(ms+100.0)/d,((ms-200.0)/d).coerceAtLeast(0.0),d-ms-100,d)
                val next=profile.gains(prev,MeloXAutoMixFadeCurve.EqualPower).incoming
                if(ms<=200) assertEquals(0f,next)
                assertTrue(next-gain<.11f)
                gain=next
            }
            assertEquals(1f,gain)
        }
    }
    @Test fun rejectMeasuredEmptyDipRegardlessOfStrategyReward() {
        val bad=MixContinuity.Result(.01,0,775,11.7,1.01,LongArray(5),LongArray(5))
        assertEquals("empty-dip",bad.reject(2740,MixEdges(),false))
        assertEquals("empty-dip",bad.reject(2740,MixEdges(),true))
        assertEquals(null,bad.copy(overlap=4050,hole=0,dip=1.9).reject(9213,MixEdges(),false))
    }
    @Test fun clipInvalidTailsWithoutReplacingWholeSong() {
        val track=measuredTrack().copy(lastAudibleMs=58000)
        assertEquals(listOf(56000L..58150L),listOf(56000L..64300L,61000L..67000L).mixWithin(track))
        assertEquals(7500L,LyricsDocument(listOf(LyricLine(1000,34000,"line"))).mixBounds()?.second)
    }
    @Test fun budgetDoesNotBuryMeasuredLateIntroOrOutrunPreload() {
        assertEquals(32000L,mixBudget(53570,180000,700,true,true))
        assertEquals(7000L,mixBudget(53570,180000,700,true,false))
        assertEquals(21800L,mixBudget(53570,30000,7000,false,true))
        assertEquals(8000L,mixBudget(8000,90000,0,false,true))
        assertEquals(71L,mixWakeDelay(2000,77))
        assertEquals(250L,mixWakeDelay(250,2500))
        assertEquals(12L,mixWakeDelay(2000,5))
    }

    @Test fun longEntranceIsAudibleEarlierButStartsAtZero() {
        val v5 = AutoMixProfile(.6,0.0,1.0,.4,.1,spanMs=19850,firstMs=17920,lastMs=15040)
        val v6 = v5.protected()
        for (curve in MeloXAutoMixFadeCurve.entries) {
            val early = 2000.0/19850
            assertTrue(v6.gains(early,curve).incoming > v5.gains(early,curve).incoming+.09f)
            assertEquals(0f,v6.gains(0.0,curve).incoming)
            assertEquals(1f,v6.gains(1.0,curve).incoming)
            assertTrue(v6.eq(early).second.low < v6.eq(early).second.high)
            assertTrue(v6.eq(15040.0/19850).second.mid < v5.eq(15040.0/19850).second.mid)
        }
    }

    @Test fun loggedFallbackCannotSlipBetweenTwoDipThresholds() {
        val bad = MixContinuity.Result(.1,575,725,9.7,.4,LongArray(5),LongArray(5))
        assertEquals("thin-dip",bad.reject(5000,MixEdges(),false))
        assertTrue(bad.seamPenalty(5000) > .25)
        val brief = bad.copy(hole=100,dip=7.1,overlap=10550)
        assertEquals(null,brief.reject(19590,MixEdges(),false))
    }

    @Test fun longerActualOverlapCanWinCloseScoreButSilentPaddingCannot() {
        val short = MixContinuity.Result(.0,1100,0,3.2,.96,LongArray(5),LongArray(5),350,850)
        val long = short.copy(overlap=3825,dip=3.0,firstShared=450,longestShared=3050)
        val risk = MixVoices.Risk()
        assertTrue(.462 + long.blendCost(7270,risk) < .426 + short.blendCost(3930,risk))
        assertTrue(short.blendCost(18000,risk) >= short.blendCost(3930,risk))
        assertTrue(long.blendCost(7270,MixVoices.Risk(supportedMs=900.0)) >= 0.0)
    }

    @Test fun ordinaryFadeMustBeatNaturalSeam() {
        val a = measuredTrack()
        val gap = a.copy(blockPowers=FloatArray(600) { if (it>575) 0f else .01f })
        assertTrue(MixContinuity(gap,a).naturalCost() > MixContinuity(a,a).naturalCost())
        val b = a.copy(blockPowers=FloatArray(600) { if (it<35) 0f else .01f })
        val s = MeloXAutoMixSettings(fixedDurationMs=5000)
        val voices = MixVoices(gap,b,emptyList(),emptyList(),s.fadeCurve)
        var log = ""
        val p = MixContinuity(gap,b).backup(s,setOf(59300),0,16000,voices) { log=it }
        assertTrue(log, !p.performsTransition && log.contains("naturalCost=") && log.contains("checked=5"))
    }

    @Test fun firstSyllableIsAWindowNotAnInstant() {
        val a = measuredTrack()
        val c = MeloXAutoMixFadeCurve.EqualPower
        val voice = MixVoices(a,a,emptyList(),listOf(0L..1400L),c)
        val base = AutoMixProfile(.5,0.0,.8,.6,.3,spanMs=5000,firstMs=0)
        fun risk(p: AutoMixProfile) = voice.risk(53000,0,5000,1f,1f,p)
        assertEquals(0f,base.protected().gains(0.0,c).incoming)
        assertTrue(risk(base.protected()).openingLoss < risk(base).openingLoss)
        assertTrue(risk(base.protected()).bodyLoss < risk(base).bodyLoss)
        val unsupported = MixVoices.Risk(1600,601.0,13.0,0.0,99.0)
        assertEquals(null,unsupported.veto(3643))
        assertEquals("covered-entry",unsupported.copy(supportedMs=850.0).veto(3643))
    }

    @Test fun oldLyricsStayUntilLastWordEvenWhenNewBackingLeads() {
        assertTrue(!mixLyricsMayLead(true,false,4446,7631,.75f))
        assertTrue(!mixLyricsMayLead(false,false,4446,7631,.75f))
        assertTrue(mixLyricsMayLead(false,false,0,3190,.55f))
        assertTrue(mixLyricsMayLead(false,true,300,0,.55f))
        assertTrue(mixLyricsMayLead(true,false,800,300,.03f))
    }

    @Test fun meterDoesNotConsumePcmOrInferSilenceFromStaleDecks() {
        val p = java.nio.ByteBuffer.allocateDirect(4410*2).order(java.nio.ByteOrder.nativeOrder())
        repeat(2205) { p.putShort(16384).putShort((-16384).toShort()) }
        p.flip()
        val m = MixRunMeter()
        assertEquals(null,m.old.recent(0))
        m.old.offer(p,44100,2)
        m.fresh.offer(p,44100,2)
        assertEquals(0,p.position())
        assertEquals(.25,requireNotNull(m.old.recent(0)),.00001)
        val g = MeloXAutoMixEnvelope.Gains(.7f,.7f)
        m.update(0,0,.0,g)
        m.update(40,40,.2,g)
        m.discontinuity()
        m.update(12500,40,.2,g)
        m.update(12540,80,.3,g)
        m.underrun(63)
        val s = m.summary(900)
        assertTrue(s,s.contains("pcmCoverageMs=40 ") && s.contains("pcmProxyMs=40 "))
        assertTrue(s,s.contains("underruns=1 ") && s.contains("maxTickMs=40 ") && s.contains("pcmQuietRunMs=0 "))
        assertEquals(null,m.old.recent(12550))
    }
}
