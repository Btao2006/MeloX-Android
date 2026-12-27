package com.lladlam.melox.playback

/** Both updates run on the renderer looper. Renderer volume already includes audio-focus ducking. */
internal class AutoMixDeckGain {
    private var renderer = 1f
    private var envelope = 1f

    fun rendererVolume(volume: Float): Float {
        renderer = volume.safeGain()
        return renderer * envelope
    }

    fun envelopeGain(gain: Float): Float {
        envelope = gain.safeGain()
        return renderer * envelope
    }

    private fun Float.safeGain() = if (isFinite()) coerceIn(0f, 1f) else 0f
}
