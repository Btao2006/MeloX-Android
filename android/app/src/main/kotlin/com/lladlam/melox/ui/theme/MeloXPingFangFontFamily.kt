package com.lladlam.melox.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily

/**
 * The app-wide family. The system family is the default everywhere; PingFangSC is
 * only used when the user explicitly opts in and the font was provisioned by
 * [MeloXPingFangFont].
 */
val LocalMeloXFontFamily = compositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
fun rememberMeloXFontFamily(context: Context): FontFamily {
    val useSystemFont = com.lladlam.melox.ui.settings.MeloXSettingsRuntime.systemFontEnabled
    val revision = MeloXPingFangFont.revision
    return remember(context, useSystemFont, revision) {
        val family = if (useSystemFont) null else MeloXPingFangFont.fontFamily(context)
        android.util.Log.i("MeloXFont", "ui=" + when {
            useSystemFont -> "system"
            family != null -> "PingFangSC"
            else -> "system-fallback"
        })
        family ?: FontFamily.Default
    }
}
