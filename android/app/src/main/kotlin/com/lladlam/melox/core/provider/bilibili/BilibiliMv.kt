package com.lladlam.melox.core.provider.bilibili

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.ByteString.Companion.encodeUtf8
import kotlin.math.abs

// Never persist the expiring CDN links or put them in the audio queue.
internal class BilibiliMv(
    val bvid: String, val cid: Long, val video: MvStream, val audio: MvStream?,
    private val fetchedAt: Long = System.currentTimeMillis(),
) {
    private val validUntil = minOf(video.expiry(fetchedAt), audio?.expiry(fetchedAt) ?: Long.MAX_VALUE)
    fun reusable(now: Long) = now >= fetchedAt && now < validUntil

    // A refreshed signature or CDN host doesn't change the media bytes. A different
    // part, representation, codec, track or media path must never reuse those spans.
    fun cacheKey(audioTrack: Boolean): String {
        val stream = if (audioTrack) requireNotNull(audio) else video
        val kind = if (audioTrack) "audio" else "video"
        val resource = "${stream.format}:${stream.url.toHttpUrl().encodedPath}".encodeUtf8().sha256().hex()
        return "melox-mv-v1:$bvid:$cid:$kind:$resource"
    }
}

internal class MvStream(val url: String, val format: String) {
    fun expiry(now: Long): Long {
        val uri = url.toHttpUrl()
        // Do not give an explicitly expired/near-expiry link a new fallback lifetime.
        val seconds = listOf("deadline", "expires").mapNotNull { uri.queryParameter(it)?.toLongOrNull() }
            .minOrNull() ?: return BilibiliApiCache.playbackExpiry(url, now)
        return if (seconds in 1..Long.MAX_VALUE / 1000) seconds * 1000 - 30_000L else 0L
    }
}

internal fun mvCdnUrl(value: String): String? {
    val url = value.toHttpUrlOrNull() ?: return null
    return value.takeIf { url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
        BilibiliDirectedTrafficPolicy.isOfficialCdnHost(url.host) }
}

internal data class MvChoice(val bvid: String, val cid: Long, val title: String, val author: String, val length: Long, val score: Int?)

internal fun mvDuration(raw: String): Long? {
    val parts = raw.trim().split(':')
    if (parts.size !in 1..3) return null
    var seconds = 0L
    for ((index, part) in parts.withIndex()) {
        val n = part.toLongOrNull() ?: return null
        if (n !in 0..86400 || (index > 0 && n >= 60)) return null
        seconds = seconds * 60 + n
    }
    return (seconds * 1000).takeIf { it > 0 }
}

private fun String.normalizedMvName() = java.text.Normalizer.normalize(this, java.text.Normalizer.Form.NFKC).lowercase().filter { it.isLetterOrDigit() }
internal fun mvArtist(artist: String) = artist.split("/", "、", ",", "，", " & ", " feat. ", " • ", " · ", ";", "；").first().trim()
internal fun mvTitle(title: String) = title.replace(Regex("""(?i)\s*[（(](?:feat\.?\s+[^)）]+|official (?:music video|mv)|[^)）]*主题曲)[)）]$"""), "").trim()
internal fun mvTolerance(duration: Long) = (duration / 40).coerceIn(2_000L, 6_000L)
private val wrongVersion = Regex("翻唱|混剪|演唱会|现场|伴奏|纯音乐|剪辑|合集|加速|降调|慢速|\\b(live|cover|remix|nightcore|instrumental)\\b", RegexOption.IGNORE_CASE)

internal fun mvMatchScore(title: String, artist: String, duration: Long, candidate: String, length: Long, author: String = ""): Int? {
    if (duration <= 0 || length <= 0 || abs(duration - length) > mvTolerance(duration) || wrongVersion.containsMatchIn(candidate)) return null
    val song = mvTitle(title).normalizedMvName()
    val singer = mvArtist(artist).normalizedMvName()
    val text = candidate.normalizedMvName()
    if (song.isEmpty() || singer.isEmpty() || !text.contains(song)) return null
    val artistChannel = author.normalizedMvName().removeSuffix("官方").removeSuffix("official") == singer
    if (!text.contains(singer) && !artistChannel) return null
    val official = artistChannel || text.contains("官方") || (text.contains("official") && !text.contains("unofficial"))
    val delta = abs(duration - length)
    if (!official && delta > 2_000L) return null
    val mv = text.contains("mv") || text.contains("musicvideo") || text.contains("音乐录像带") ||
        (official && (text.contains("video") || text.contains("影像")))
    val visual = listOf("visualizer", "lyricvideo", "lyricsvideo", "动态歌词", "歌词版", "动态封面", "动画版", "pv").any(text::contains)
    if (!mv && !(delta <= 2_000L && (visual || artistChannel))) return null
    return (if (mv) 10000 else 0) + (if (official) 6500 else 0) - delta.toInt()
}
