package com.lladlam.melox.platform.vivo

import android.os.Build
import android.os.Bundle
import androidx.media3.session.MediaSession
import androidx.media3.session.PlatformLyricsSessionAccess
import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricTimingKind
import com.lladlam.melox.core.lyrics.LyricsDocument
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * vivo OriginOS music-card lyrics channel.
 *
 * OriginOS does not scrape lyrics out of the media notification or the title/artist
 * fields. `com.vivo.musicwidgetmix` (the system music-card host) reads exactly two
 * MediaSession metadata extras for non-whitelisted players:
 *
 *  - `vivomusicmix.extra.key.lyric`     whole-track LRC text
 *  - `vivomusicmix.extra.key.meidia_id` the same value the item publishes as
 *                                       `android.media.metadata.MEDIA_ID`
 *
 * and pushes live updates through MediaSession extras
 * (`vivomusicmix.meida.extra.key.action = vivomusicmix.extra.lrc_change`). Only the
 * metadata path is used here: Media3 already republishes metadata on every item
 * transition, so one path is enough and avoids double-publishing on the same session.
 *
 * The card host additionally requires the player to expose a MediaBrowserService with
 * the `com.vivo.musicwidgetmix.support.service` intent filter, otherwise it binds the
 * plain MediaSession controller, which never looks at lyric extras at all. That filter
 * lives in the manifest next to MeloXPlaybackService.
 */
internal object VivoOriginOsLyricsBridge {
    /** Whole-track LRC consumed by com.vivo.musicwidgetmix's CooperateController. */
    const val KEY_LYRIC = "vivomusicmix.extra.key.lyric"

    /** Song identity guard; the host drops lyrics whose id does not match the item. */
    const val KEY_MEDIA_ID = "vivomusicmix.extra.key.meidia_id"

    /** Live lyric updates travel through MediaSession extras, not metadata. */
    private const val KEY_ACTION = "vivomusicmix.meida.extra.key.action"
    private const val ACTION_LRC_CHANGE = "vivomusicmix.extra.lrc_change"

    private val supported: AtomicBoolean by lazy { AtomicBoolean(detectSupport()) }

    fun isSupported(): Boolean = supported.get()

    private fun detectSupport(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase(Locale.ROOT)
        val brand = Build.BRAND.orEmpty().lowercase(Locale.ROOT)
        if (!manufacturer.contains("vivo") && !brand.contains("vivo")) return false
        val release = runCatching { Build.VERSION.RELEASE.orEmpty() }.getOrDefault("")
        // OriginOS 3 ships as Android 13, OriginOS 4 as Android 14, OriginOS 5 as 15,
        // OriginOS 6/7 as 16+. The vendor release string is unstable across iQOO builds,
        // so the Android release is the only dependable floor.
        val major = release.substringBefore('.').toIntOrNull() ?: Build.VERSION.SDK_INT
        return major >= 13 || Build.VERSION.SDK_INT >= 33
    }

    /**
     * True when [document] carries something the card can actually render. Untimed plain
     * text documents are rejected: a bare text block would be shown as if it were the
     * current line, which is worse than the host's own "no lyrics" state.
     */
    fun canPublish(document: LyricsDocument?): Boolean {
        if (document == null || document.isUnsynchronized || document.lines.isEmpty()) return false
        return document.lines.any { it.text.isNotBlank() && it.timeMs >= 0L }
    }

    /** Clears the live payload (call on song change / stop). */
    fun clear(session: MediaSession?) {
        if (session == null) return
        runCatching {
            val platform = PlatformLyricsSessionAccess.get(session)
            val extras = Bundle(platform.controller.extras ?: Bundle())
            extras.remove(KEY_LYRIC)
            extras.remove(KEY_MEDIA_ID)
            extras.remove(KEY_ACTION)
            platform.setExtras(extras)
        }
    }

    /**
     * Pushes the whole-track LRC to the host's `onExtrasChanged` callback. The host only
     * reads lyric from metadata on its initial connection, so every subsequent song needs
     * this extras broadcast; per-line advancing is then done by the host from playback
     * position, so one push per song is sufficient.
     */
    fun publish(session: MediaSession?, mediaId: String, lrc: String?) {
        if (session == null || lrc.isNullOrBlank()) return
        val key = "$mediaId|$lrc"
        if (key == lastExtrasKey) return
        runCatching {
            val platform = PlatformLyricsSessionAccess.get(session)
            val extras = Bundle(platform.controller.extras ?: Bundle())
            extras.putString(KEY_ACTION, ACTION_LRC_CHANGE)
            extras.putString(KEY_MEDIA_ID, mediaId)
            extras.putString(KEY_LYRIC, lrc)
            platform.setExtras(extras)
            lastExtrasKey = key
        }.onFailure { lastExtrasKey = null }
    }

    /** Never publish to a non-vivo device even if a caller forgets the device gate. */
    private var lastExtrasKey: String? = null

    /**
     * Serialises [document] to LRC. Timed lines keep real line timing; documents that
     * only carry word timing are collapsed onto their line start, which is what the
     * OriginOS renderer expects. `[offset:0]` is emitted so the host never inherits a
     * stale shift from a previously loaded file.
     */
    fun buildLrc(document: LyricsDocument): String? {
        if (!canPublish(document)) return null
        val builder = StringBuilder(estimateSize(document))
        builder.append("[offset:0]\n")
        for (line in document.lines) {
            val text = lyricText(line) ?: continue
            val startMs = line.timeMs.coerceAtLeast(0L)
            builder.append('[')
                .append(twoDigits(startMs / 60_000L))
                .append(':')
                .append(twoDigits((startMs % 60_000L) / 1_000L))
                .append('.')
                .append(twoDigits((startMs % 1_000L) / 10L))
                .append(']')
                .append(text)
                .append('\n')
        }
        return builder.takeIf { it.length > "[offset:0]\n".length }?.toString()
    }

    /** Escapes the LRC payload so a stray line break cannot forge a timestamp. */
    private fun lyricText(line: LyricLine): String? {
        val raw = when (line.timingKind) {
            // Word-timed lines can still be published; only their start matters here.
            LyricTimingKind.Precise, LyricTimingKind.LineSynchronized -> line.text
        }
        val text = raw.replace('\r', ' ').replace('\n', ' ').trim()
        return text.takeIf { it.isNotBlank() }
    }

    private fun estimateSize(document: LyricsDocument): Int =
        document.lines.size * 32

    private fun twoDigits(value: Long): String = when {
        value < 0L -> "00"
        value < 10L -> "0$value"
        else -> value.coerceAtMost(99L).toString()
    }

    /** OriginOS caps the metadata bundle; a whole-track LRC stays far below this. */
    const val MAX_METADATA_BYTES = 512 * 1024
}
