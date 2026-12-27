package com.lladlam.melox.ui.player

import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricSyllable
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.max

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
internal fun sweepAlpha(p: Float, reduction: Float, unplayed: Float = .2f) =
    unplayed + (1f - unplayed) * p * (1f - (reduction - .65f) * (1f - p))

internal data class SweepCluster(val offset: Int, val limit: Int, val sourceIndex: Int, val syllable: LyricSyllable)

/** A shaped glyph cluster in physical (not logical) order. */
internal data class LyricSweepGlyph(
    val direction: Int,
    val left: Float,
    val right: Float,
    val span: SweepSpan,
)

/** Direction runs are merged after sorting by their physical x position. */
internal class LyricSweepRun(
    val direction: Int,
    val spans: MutableList<SweepSpan> = mutableListOf(),
) {
    val left get() = spans.minOf { minOf(it.from, it.to) }
    val right get() = spans.maxOf { maxOf(it.from, it.to) }
}

/**
 * Group shaped clusters in visual order. Bidi resolution can make logical
 * iteration alternate directions even when two glyphs are physically adjacent;
 * grouping before the sort would split their sweep and restart the gradient.
 */
internal fun groupLyricSweepRuns(glyphs: List<LyricSweepGlyph>): List<LyricSweepRun> {
    val runs = mutableListOf<LyricSweepRun>()
    glyphs.sortedWith(compareBy<LyricSweepGlyph> { it.left }.thenBy { it.right }).forEach { glyph ->
        val run = runs.lastOrNull()?.takeIf { it.direction == glyph.direction }
            ?: LyricSweepRun(glyph.direction).also(runs::add)
        run.spans += glyph.span
    }
    return runs
}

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

// Match the pre-sweep row model. The outer row already applies this gain once.
internal fun lyricRowGain(distance: Float, stride: Float, dim: Float, focus: Float, visible: Float): Float =
    (sourceDistanceOpacity(distance, stride, dim, focus) * sourceEmphasis(focus, dim) * visible).coerceIn(0f, 1f)

internal fun lyricUnplayedGain(rowGain: Float, dim: Float, scrub: Float): Float {
    val following = lyricRowGain(1f, 1f, dim, 0f, 1f)
    val relative = (following / rowGain.coerceAtLeast(.001f)).coerceIn(0f, 1f)
    return relative + (following - relative) * scrub
}

private fun sourceDistanceOpacity(
    distancePx: Float,
    lyricStridePx: Float,
    dimAmount: Float,
    focusProgress: Float,
): Float {
    val lineDistance = distancePx / lyricStridePx
    val base = when {
        lineDistance <= 1f -> 1f - lineDistance * 0.44f
        lineDistance <= 2f -> 0.56f - (lineDistance - 1f) * 0.22f
        else -> max(0.12f, 0.34f - (lineDistance - 2f) * 0.07f)
    }
    val distanceOpacity = 1f - (1f - base) * dimAmount
    return distanceOpacity + (1f - distanceOpacity) * focusProgress.coerceIn(0f, 1f)
}

internal fun sourceEmphasis(focusProgress: Float, dimAmount: Float): Float {
    val unfocused = 1f - (1f - 0.52f) * dimAmount
    return unfocused + (1f - unfocused) * focusProgress.coerceIn(0f, 1f)
}
