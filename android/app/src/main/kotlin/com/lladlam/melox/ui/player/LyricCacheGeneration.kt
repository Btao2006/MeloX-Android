package com.lladlam.melox.ui.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Epoch attached to lyric work before it leaves the player thread. */
internal class LyricCacheGeneration {
    private val mutable = MutableStateFlow(0L)
    val updates = mutable.asStateFlow()

    fun advance() {
        val next = mutable.value + 1
        mutable.value = next
    }

    fun isCurrent(generation: Long) = generation == mutable.value

    fun accepts(key: String) = key.startsWith("${mutable.value}:")

    companion object {
        fun key(generation: Long, original: String) = "$generation:$original"
    }
}
