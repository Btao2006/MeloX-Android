package com.lladlam.melox.ui.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloXFontPolicyTest {
    @Test
    fun chineseFontActionsNameTheActualDownload() {
        for (locale in listOf("zh-rCN", "zh-rTW")) {
            val xml = File("i18n/values-$locale/strings.xml").readLines()
            for (key in listOf("off", "download", "downloading", "installed", "remove")) {
                val label = xml.single { it.contains("name=\"settings_general_system_font_$key\"") }
                assertTrue(label, "PingFangSC" in label && "MiSans" !in label)
            }
        }
    }

    @Test
    fun defaultScopeUsesTheSystemFontEverywhere() {
        assertEquals(MeloXFontPolicy.SCOPE_SYSTEM, MeloXFontPolicy.DEFAULT_SCOPE)
        assertTrue(MeloXFontPolicy.usesSystemUiFont(MeloXFontPolicy.DEFAULT_SCOPE))
        assertTrue(MeloXFontPolicy.usesSystemLyricFont(MeloXFontPolicy.DEFAULT_SCOPE))
        assertFalse(MeloXFontPolicy.requiresPingFangSC(MeloXFontPolicy.DEFAULT_SCOPE))
    }

    @Test
    fun unknownScopeFallsBackToTheSystemFont() {
        assertEquals(MeloXFontPolicy.SCOPE_SYSTEM, MeloXFontPolicy.normalize(null))
        assertEquals(MeloXFontPolicy.SCOPE_SYSTEM, MeloXFontPolicy.normalize(""))
        assertEquals(MeloXFontPolicy.SCOPE_SYSTEM, MeloXFontPolicy.normalize("MiLan"))
    }

    @Test
    fun persistedCustomScopeRemainsPingFangSCForUiAndLyrics() {
        // "off" was the persisted MiSans value; retaining it avoids changing existing installs.
        assertEquals("off", MeloXFontPolicy.SCOPE_PINGFANG_SC)
        assertEquals(MeloXFontPolicy.SCOPE_PINGFANG_SC, MeloXFontPolicy.normalize("off"))
        assertFalse(MeloXFontPolicy.usesSystemUiFont(MeloXFontPolicy.SCOPE_PINGFANG_SC))
        assertFalse(MeloXFontPolicy.usesSystemLyricFont(MeloXFontPolicy.SCOPE_PINGFANG_SC))
        assertTrue(MeloXFontPolicy.requiresPingFangSC(MeloXFontPolicy.SCOPE_PINGFANG_SC))
    }

    @Test
    fun systemExceptLyricsScopeNeedsPingFangSCForLyricsOnly() {
        assertTrue(MeloXFontPolicy.usesSystemUiFont(MeloXFontPolicy.SCOPE_SYSTEM_EXCEPT_LYRICS))
        assertFalse(MeloXFontPolicy.usesSystemLyricFont(MeloXFontPolicy.SCOPE_SYSTEM_EXCEPT_LYRICS))
        assertTrue(MeloXFontPolicy.requiresPingFangSC(MeloXFontPolicy.SCOPE_SYSTEM_EXCEPT_LYRICS))
    }

    @Test
    fun sha256HelperMatchesKnownVector() {
        val file = File.createTempFile("melox-font", ".bin")
        try {
            file.writeBytes("abc".toByteArray())
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                MeloXPingFangFont.sha256(file),
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun mdlIsPreferredAndUpstreamFallbackKeepsThePinnedCommit() {
        assertEquals("https://mdl.lladlam.top/font/", MeloXPingFangFont.SourceUrl)
        assertEquals(
            "https://raw.githubusercontent.com/refinec/PingFangSC/ec0d24064c7573bea6416b00d719d4ba5342a452/ttf/",
            MeloXPingFangFont.UpstreamSourceUrl,
        )
        assertEquals(32_789_332L, MeloXPingFangFont.DownloadBytes)
    }
}
