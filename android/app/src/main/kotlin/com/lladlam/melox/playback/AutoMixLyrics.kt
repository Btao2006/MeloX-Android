package com.lladlam.melox.playback

import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.lyrics.LyricSyllable

private val mixCredit = Regex("""^(?:(?:作词|作曲|编曲|制作人|混音|母带|词|曲|lyrics by|composed by|produced by|arranged by)\s*[:：].*|纯音乐(?:[，, ]*请欣赏)?|暂无歌词|此歌曲为没有填词的纯音乐[，, ]*请您欣赏|instrumental|no lyrics)[。.!！]?$""", RegexOption.IGNORE_CASE)

internal fun LyricsDocument.mixBounds(): Pair<Long, Long>? = mixIntervals().let {
    if (it.isEmpty()) null else it.first().first to it.last().last
}

internal fun LyricsDocument.mixIntervals(): List<LongRange> {
    val intervals = mutableListOf<LongRange>()
    if (isUnsynchronized) return emptyList()
    fun include(text: String, start: Long, duration: Long?, words: List<LyricSyllable>) {
        if (text.isBlank() || start < 0 || mixCredit.matches(text.trim().trim('[', ']', '【', '】'))) return
        val timed = words.filter { it.text.isNotBlank() && it.startTimeMs >= 0 && it.endTimeMs > it.startTimeMs }
        val begin = timed.minOfOrNull { it.startTimeMs } ?: start
        val lineEnd = duration?.takeIf { it > 0 && it <= Long.MAX_VALUE - start }?.let { start + it }
        val end = lineEnd?.coerceAtMost(start.coerceAtMost(Long.MAX_VALUE - 6500) + 6500L) ?: 0L
        if (timed.isNotEmpty()) timed.forEach { intervals += it.startTimeMs..it.endTimeMs }
        else intervals += begin..(if (end > begin) end else begin.coerceAtMost(Long.MAX_VALUE - 3000L) + 3000L)
    }
    for (line in lines) {
        include(line.text, line.timeMs, line.durationMs, line.syllables)
        for (part in line.accompaniment) include(part.text, part.timeMs, part.durationMs, part.syllables)
    }
    val merged = mutableListOf<LongRange>()
    for (range in intervals.sortedBy { it.first }) {
        val prev = merged.lastOrNull()
        if (prev == null || range.first - prev.last > 90) merged += range
        else merged[merged.lastIndex] = prev.first..maxOf(prev.last, range.last)
    }
    return merged
}

// Only the planner sees these bounds. Never edit the user's lyric timeline.
internal fun List<LongRange>.mixWithin(track: MeloXAutoMixTrackAnalysis): List<LongRange> = mapNotNull { span ->
    if (span.first !in 0 until track.durationMs || span.isEmpty()) return@mapNotNull null
    if (span.last <= track.durationMs) return@mapNotNull span
    // A line running beyond EOF is not evidence of singing throughout a quiet tail.
    val end = minOf(track.durationMs, track.lastAudibleMs + 150, span.first + 3500)
    if (end <= span.first) null else span.first..end
}
