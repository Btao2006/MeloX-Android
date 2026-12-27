package com.lladlam.melox.core.lyrics

/** Display-only grapheme timing keeps its line-synchronized kind. Never serialize it. */
internal fun LyricLine.contributionSyllables(): List<LyricSyllable> =
    if (timingKind != LyricTimingKind.Precise) emptyList() else syllables.filter {
        it.text.isNotEmpty() && it.startTimeMs >= 0L && it.endTimeMs > it.startTimeMs
    }

internal fun LyricsDocument.isShareable(): Boolean {
    if (isUnsynchronized) return false
    val voiced = lines.filter { it.text.isNotBlank() }
    if (voiced.size < 4) return false
    return when (quality) {
        LyricQuality.Authored, LyricQuality.WordSynchronized ->
            voiced.sumOf { it.contributionSyllables().size } >= voiced.size
        LyricQuality.LineSynchronized -> true
        LyricQuality.Fallback -> false
    }
}
