package com.lladlam.melox.platform.xiaomi

import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Locale

/**
 * MIUI / HyperOS status-bar lyric channel.
 *
 * MIUI SystemUI (`com.android.systemui.statusbar.lyrics.MiuiStatusBarLyricManager`)
 * renders status-bar lyrics and accepts them through the in-system broadcast
 * `liming.lyric` with an `action=lyric` / `lyric=<text>` pair. The receiver is registered
 * with `RECEIVER_EXPORTED`, so a third-party player can post into it.
 *
 * Two gates apply on the system side and both are outside this app's control:
 *  - `Settings.System.system_statusbar_lyric` must be non-zero,
 *  - the ROM must actually ship that manager (stock MIUI 14 does not; the Redmi K20 Pro
 *    image does).
 *
 * Because a broadcast cannot be observed, publishing is fire-and-forget and silently
 * inactive when the system switch is off.
 */
internal object MiuiStatusBarLyricBridge {
    private const val ACTION_LYRIC = "liming.lyric"
    private const val EXTRA_ACTION = "action"
    private const val EXTRA_LYRIC = "lyric"
    private const val SETTING_SYSTEM_STATUSBAR_LYRIC = "system_statusbar_lyric"

    /** SystemUI deduplicates consecutive identical lines, so only the text matters. */
    @Volatile
    private var lastPublished: String? = null

    fun isSupported(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase(Locale.ROOT)
        return listOf("xiaomi", "redmi", "poco", "blackshark").any { manufacturer.contains(it) }
    }

    /** Mirrors the SystemUI switch so the bridge does not broadcast into a disabled receiver. */
    fun isEnabled(context: Context): Boolean = runCatching {
        android.provider.Settings.System.getInt(
            context.contentResolver,
            SETTING_SYSTEM_STATUSBAR_LYRIC,
            0,
        ) != 0
    }.getOrDefault(false)

    fun publish(context: Context, line: String) {
        if (!isSupported()) return
        val text = line.replace('\n', ' ').trim()
        if (text.isBlank()) return
        if (!isEnabled(context)) return
        synchronized(this) {
            if (text == lastPublished) return
            lastPublished = text
        }
        val intent = Intent(ACTION_LYRIC).apply {
            putExtra(EXTRA_ACTION, EXTRA_LYRIC)
            putExtra(EXTRA_LYRIC, text)
            // The receiver list is system-owned; no component restriction is possible.
            addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY)
        }
        runCatching { context.applicationContext.sendBroadcast(intent) }
    }

    fun clear(context: Context) {
        if (!isSupported()) return
        synchronized(this) { lastPublished = null }
        if (!isEnabled(context)) return
        val intent = Intent(ACTION_LYRIC).apply {
            putExtra(EXTRA_ACTION, EXTRA_LYRIC)
            putExtra(EXTRA_LYRIC, "")
            addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY)
        }
        runCatching { context.applicationContext.sendBroadcast(intent) }
    }
}
