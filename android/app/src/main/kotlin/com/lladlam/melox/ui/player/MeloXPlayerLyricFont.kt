package com.lladlam.melox.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.theme.MeloXPingFangFont

internal data class PlayerLyricFont(val family: FontFamily?, val scale: Float) {
    fun weight(fallback: FontWeight): FontWeight = if (family == null) fallback else FontWeight.Medium
}

@Composable
internal fun rememberPlayerLyricFont(): PlayerLyricFont {
    val context = LocalContext.current
    val useSystem = MeloXSettingsRuntime.lyricSystemFontEnabled
    val family = remember(context, useSystem, MeloXPingFangFont.revision) {
        if (useSystem) null else MeloXPingFangFont.fontFamily(context)
    }
    val compact = MeloXSettingsRuntime.compactPingFangLyrics
    return remember(family, compact) { PlayerLyricFont(family, if (family != null && compact) .85f else 1f) }
}
