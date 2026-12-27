package com.lladlam.melox.ui.player

import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricSyllable
import java.text.BreakIterator
import java.util.Locale

internal data class SweepSpan(val start: Long, val end: Long, val from: Float, val to: Float)

/** One directional run of a visual line. Geometry is independent of playback and artwork. */
internal class LyricSweep(spans: List<SweepSpan>, val direction: Int, val width: Float) {
    private val windows = spans.sortedBy { it.start }

    init {
        require(windows.isNotEmpty() && width > 0 && (direction == 1 || direction == -1))
    }

    val startTime get() = windows.first().start
    val endTime get() = maxOf(windows.last().start, windows.last().end)

    fun center(time: Long): Float {
        if (time <= windows.first().start) return -direction * Float.POSITIVE_INFINITY
        var low = 0
        var high = windows.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (windows[mid].start <= time) low = mid + 1 else high = mid
        }
        val span = windows[low - 1]
        if (low == windows.size && time >= span.end) return direction * Float.POSITIVE_INFINITY
        val a = span.from - if (low == 1) direction * width / 2 else 0f
        val b = span.to + if (low == windows.size) direction * width / 2 else 0f
        if (time >= span.end) return b
        return a + (b - a) * ((time - span.start).toFloat() / (span.end - span.start))
    }

    fun mask(time: Long, x: Float, reduction: Float = .65f): Float =
        sweepAlpha((.5f + direction * (center(time) - x) / width).coerceIn(0f, 1f), reduction)
}

internal fun sweepWidth(em: Float, setting: Float) = (em * setting.coerceIn(.4f, 3f) / .7f).coerceAtLeast(1f)

// Sampled by the cached shader. Larger reduction attenuates the middle, not the endpoints.
internal fun sweepAlpha(p: Float, reduction: Float) = .2f + .8f * p * (1f - (reduction - .65f) * (1f - p))

internal data class SweepCluster(val offset: Int, val limit: Int, val sourceIndex: Int, val syllable: LyricSyllable)

/** Supplement older Android character iterators that split ZWJ sequences and skin tones. */
internal fun lyricBoundaries(text: String): List<Int> = buildList {
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
    add(0)
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        if (end == text.length || (text[end - 1] != '\u200d' && text[end] != '\u200d' &&
                text.codePointAt(end) !in 0x1f3fb..0x1f3ff && !text[end].isLowSurrogate())) add(end)
        end = iterator.next()
    }
}

/** Split before wrapping (also for ruby), never restart a syllable on the next line. */
internal fun lyricClusters(line: LyricLine): List<SweepCluster> {
    val text = line.text
    val boundaries = lyricBoundaries(text)
    var cursor = 0
    return buildList {
        for ((sourceIndex, s) in line.syllables.withIndex()) {
            if (s.text.isEmpty()) continue
            val start = text.indexOf(s.text, cursor)
            if (start < 0) return emptyList()
            cursor = start + s.text.length
            val first = boundaries.binarySearch(start)
            val last = boundaries.binarySearch(cursor)
            if (first < 0 || last < 0) return emptyList()
            val duration = (s.endTimeMs - s.startTimeMs).coerceAtLeast(0)
            fun edge(i: Int) = s.startTimeMs + duration * (i - first) / (last - first)
            for (i in first until last) {
                val a = boundaries[i]
                val b = boundaries[i + 1]
                add(SweepCluster(a, b, sourceIndex, LyricSyllable(text.substring(a, b), edge(i), edge(i + 1))))
            }
        }
    }
}
