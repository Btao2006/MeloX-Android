package com.lladlam.melox.ui.player

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeloXFlowingLightVisualStoreTest {
    private val palette = ArtworkDynamicPalette(
        cells = List(9) { Color(0xFF204060) },
        average = Color(0xFF204060),
        luma = .22f,
    )

    @Test fun pauseDesaturatesExactlyTheRenderedBaseAndMixBoostUsesTheSameRange() {
        assertEquals(.75f, flowingLightBaseSaturation(1f, .75f))
        assertEquals(1f, flowingLightBaseSaturation(1f, 1f))
        assertEquals(1.5f, flowingLightBaseSaturation(2f, .75f))
        assertEquals(2f, flowingLightBaseSaturation(2f, 1.5f))
        assertEquals(2f, flowingLightSaturationWithBoost(.75f, 1f))
        assertEquals(2f, flowingLightSaturationWithBoost(1.5f, 1f))
    }

    @Test fun fallbackPublishDoesNotCreateOrReplaceAVisualFrame() {
        MeloXFlowingLightVisualStore.clear()
        MeloXFlowingLightVisualStore.publish(
            artworkUrl = "cover",
            mixOutgoingArtworkUrl = null,
            mixIncomingArtworkUrl = null,
            meshWidth = 2,
            meshHeight = 2,
            saturation = 1f,
            brightness = 1f,
            reduceMotion = false,
            palette = ArtworkDynamicPalette.Fallback,
            colors = ArtworkDynamicPalette.Fallback.cells,
            average = ArtworkDynamicPalette.Fallback.average,
            phase = 0f,
            energy = .18f,
            beatPulse = 0f,
            pixels = IntArray(4),
        )
        assertNull(take("cover"))

        MeloXFlowingLightVisualStore.publish(
            artworkUrl = "cover",
            mixOutgoingArtworkUrl = null,
            mixIncomingArtworkUrl = null,
            meshWidth = 2,
            meshHeight = 2,
            saturation = 1f,
            brightness = 1f,
            reduceMotion = false,
            palette = palette,
            colors = palette.cells,
            average = palette.average,
            phase = .5f,
            energy = .3f,
            beatPulse = .1f,
            pixels = intArrayOf(1, 2, 3, 4),
        )
        MeloXFlowingLightVisualStore.publish(
            artworkUrl = "cover",
            mixOutgoingArtworkUrl = null,
            mixIncomingArtworkUrl = null,
            meshWidth = 2,
            meshHeight = 2,
            saturation = 1f,
            brightness = 1f,
            reduceMotion = false,
            palette = ArtworkDynamicPalette.Fallback,
            colors = ArtworkDynamicPalette.Fallback.cells,
            average = ArtworkDynamicPalette.Fallback.average,
            phase = 0f,
            energy = .18f,
            beatPulse = 0f,
            pixels = IntArray(4),
        )

        val retained = take("cover")
        assertEquals(palette, retained?.palette)
        assertEquals(.5f, retained?.phase)
        assertEquals(listOf(1, 2, 3, 4).toIntArray().toList(), retained?.pixels?.toList())
        MeloXFlowingLightVisualStore.clear()
    }

    @Test fun gpuSnapshotRetainsSimulationMetadataWithoutCpuPixels() {
        MeloXFlowingLightVisualStore.clear()
        MeloXFlowingLightVisualStore.publish(
            artworkUrl = "gpu-cover",
            mixOutgoingArtworkUrl = null,
            mixIncomingArtworkUrl = null,
            meshWidth = 2,
            meshHeight = 2,
            saturation = 1f,
            brightness = 1f,
            reduceMotion = false,
            palette = palette,
            colors = palette.cells,
            average = palette.average,
            phase = .75f,
            energy = .4f,
            beatPulse = .2f,
            pixels = null,
        )
        val snapshot = take("gpu-cover")
        assertEquals(.75f, snapshot?.phase)
        assertEquals(.4f, snapshot?.energy)
        assertNull(snapshot?.pixels)
        MeloXFlowingLightVisualStore.clear()
    }

    @Test fun reduceMotionIsPartOfTheRetainedFrameIdentity() {
        MeloXFlowingLightVisualStore.clear()
        MeloXFlowingLightVisualStore.publish(
            artworkUrl = "cover",
            mixOutgoingArtworkUrl = null,
            mixIncomingArtworkUrl = null,
            meshWidth = 2,
            meshHeight = 2,
            saturation = 1f,
            brightness = 1f,
            reduceMotion = true,
            palette = palette,
            colors = palette.cells,
            average = palette.average,
            phase = 0f,
            energy = .18f,
            beatPulse = 0f,
            pixels = IntArray(4) { 7 },
        )

        assertNull(take("cover", reduceMotion = false))
        assertEquals(7, take("cover", reduceMotion = true)?.pixels?.first())
        MeloXFlowingLightVisualStore.clear()
    }

    private fun take(url: String, reduceMotion: Boolean = false): MeloXFlowingLightVisualStore.Snapshot? =
        MeloXFlowingLightVisualStore.take(
            artworkUrl = url,
            mixOutgoingArtworkUrl = null,
            mixIncomingArtworkUrl = null,
            meshWidth = 2,
            meshHeight = 2,
            saturation = 1f,
            brightness = 1f,
            reduceMotion = reduceMotion,
        )
}
