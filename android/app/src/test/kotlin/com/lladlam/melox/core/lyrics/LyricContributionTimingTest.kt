package com.lladlam.melox.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricContributionTimingTest {
    private fun fourLines(make: (Int) -> String) = (1..4).joinToString("\n") { make(it * 1000) }

    @Test
    fun providerWordTimingPassesContributionValidation() {
        val yrc = fourLines { "[$it,800]($it,400,0)Test (${it + 400},400,0)word" }
        val qrc = fourLines { "[$it,800]Test ($it,400)word(${it + 400},400)" }
        val krc = fourLines { "[$it,800]<0,400,0>Test <400,400,0>word" }
        val ttml = fourLines {
            val start = it / 1000
            """<p begin="$start.000" end="$start.800"><span begin="$start.000" end="$start.400">Test </span><span begin="$start.400" end="$start.800">word</span></p>"""
        }
        val documents = listOf(
            NeteaseLyricParser.parse(yrc = yrc, lrc = ""),
            QQMusicQrcLyricsParser.parse(qrc),
            KugouKrcLyricsParser.parse(krc),
            TtmlLyricsParser.parse("""<tt xmlns="http://www.w3.org/ns/ttml"><body><div>$ttml</div></body></tt>"""),
        )
        assertEquals(listOf(LyricQuality.WordSynchronized, LyricQuality.WordSynchronized,
            LyricQuality.WordSynchronized, LyricQuality.Authored), documents.map { it.quality })
        documents.map(LyricTimelineProcessor::process).forEach {
            assertTrue(it.isShareable())
            assertEquals(8, it.lines.sumOf { line -> line.contributionSyllables().size })
        }
    }

    @Test
    fun synthesizedLineTimingNeverCountsAsWords() {
        val lrc = fourLines { "[00:0${it / 1000}.00]Test word" }
        val document = NeteaseLyricParser.parse(yrc = "", lrc = lrc).withPseudoTiming()
        assertEquals(LyricQuality.LineSynchronized, document.quality)
        assertTrue(document.lines.all { it.syllables.isNotEmpty() && it.contributionSyllables().isEmpty() })
        assertTrue(document.isShareable()) // Existing line-only policy, with no serialized syllables.
        assertFalse(document.copy(quality = LyricQuality.WordSynchronized).isShareable())
        assertFalse(LrcLyricsParser.parse("One\nTwo\nThree\nFour").isShareable())
    }

    @Test
    fun lineOnlyYrcAndQrcAreNotWordTimed() {
        val lineOnly = fourLines { "[$it,800]Test word" }
        listOf(NeteaseLyricParser.parse(yrc = lineOnly, lrc = ""), QQMusicQrcLyricsParser.parse(lineOnly),
            KugouKrcLyricsParser.parse(lineOnly)).forEach {
            assertEquals(LyricQuality.LineSynchronized, it.quality)
            assertTrue(it.isShareable())
            assertTrue(it.lines.all { line -> line.contributionSyllables().isEmpty() })
        }
    }
}
