package com.lladlam.melox.ui.discovery

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloXHomeFullBleedTest {
    @Test
    fun homeViewportIsFullWidthAndInsetsIndividualBlocks() {
        val source = File("src/main/kotlin/com/lladlam/melox/ui/discovery/MeloXDiscoveryScreens.kt").readText()

        assertFalse(source.contains(".widthIn(max = window.maxContentWidth)"))
        assertTrue(source.contains("top = com.lladlam.melox.ui.glass.meloXRootPageTopInset(statusBarTop) -"))
        assertTrue(source.contains("if (sonifyAppearance) 8.dp else 0.dp"))
        assertTrue(source.contains("bottom = 146.dp"))
        assertTrue(source.contains("contentPadding = PaddingValues(horizontal = 20.dp)"))
        assertTrue(source.contains("SectionTitle(block.title, block.trailing, Modifier.padding(horizontal = if (sonifyAppearance) 24.dp else 20.dp), large = sonifyAppearance)"))
    }
}
