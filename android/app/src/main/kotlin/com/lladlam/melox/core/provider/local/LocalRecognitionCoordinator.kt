package com.lladlam.melox.core.provider.local

import android.content.Context
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.core.lyrics.AmlldbLyricsClient
import com.lladlam.melox.core.recognition.SongRecognitionClient
import kotlin.math.abs
import kotlinx.coroutines.CancellationException

data class LocalRecognitionOutcome(
    val local: LocalTrackRecord,
    val matched: SearchSong?,
)

class LocalRecognitionCoordinator(
    context: Context,
    private val repository: LocalMusicRepository = LocalMusicRepository(context),
    private val allowPluginRanking: Boolean = true,
) {
    private val appContext = context.applicationContext

    suspend fun recognize(fileKey: String): LocalRecognitionOutcome {
        val local = repository.track(fileKey) ?: error("本地歌曲记录不存在")
        val uri = LocalFileAccess.resolve(appContext, repository, local) ?: error("本地歌曲当前不可读取")
        fun verifyPermission() = check(LocalFileAccess.permitted(appContext, repository, local)) { "本地音乐权限已撤回" }
        val recognition = SongRecognitionClient(appContext, allowPluginRanking = allowPluginRanking)
        val result = try {
            val segmentLengthMs = 9_000L
            val lastStartMs = (local.durationMs - segmentLengthMs).coerceAtLeast(0L)
            val starts = listOf(
                (local.durationMs - segmentLengthMs).coerceAtLeast(0L) / 2L,
                0L,
                lastStartMs,
            ).distinct()
            var lastFailure: Throwable? = null
            var matched: com.lladlam.melox.core.recognition.SongRecognitionResult? = null
            for (startMs in starts) {
                verifyPermission()
                try {
                    matched = recognition.recognizeLocal(uri, local.durationMs, startMs)
                        .firstOrNull()
                    if (matched != null) break
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    lastFailure = failure
                }
            }
            if (matched == null && starts.isNotEmpty() && lastFailure != null) throw lastFailure
            matched
        } finally {
            recognition.close()
        }
        verifyPermission()
        val matched = result?.song?.let { recognized ->
            val candidates = NeteaseSearchClient(cookieProvider = { "" }).searchSongs(
                "${recognized.name} ${recognized.artists}",
                limit = 20,
            )
            candidates
                .filter { candidate ->
                    candidate.name.equals(recognized.name, ignoreCase = true) &&
                        candidate.artists.split(" / ").any { it.equals(recognized.artists, ignoreCase = true) } &&
                        (local.durationMs <= 0L || candidate.durationMs <= 0L || abs(candidate.durationMs - local.durationMs) <= 8_000L)
                }
                .minByOrNull { candidate ->
                    if (local.durationMs > 0L && candidate.durationMs > 0L) abs(candidate.durationMs - local.durationMs) else Long.MAX_VALUE
                }
                ?: candidates.firstOrNull()
        }
        val enriched = matched?.let {
            NeteaseSearchClient(cookieProvider = { "" }).ensureArtwork(it)
        }
        verifyPermission()
        val saved = enriched?.let { repository.updateRecognition(local, it) }
        if (saved != null && enriched != null && saved.cachedLyrics == null) {
            val lyrics = try {
                AmlldbLyricsClient().lyrics(enriched.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            lyrics?.takeIf { it.lines.isNotEmpty() }?.let { repository.updateLyrics(saved, it) }
        }
        val current = repository.track(fileKey) ?: local
        return LocalRecognitionOutcome(current, enriched.takeIf {
            saved != null && current.matchesFileSnapshot(saved) && current.recognizedNeteaseId == saved.recognizedNeteaseId
        })
    }
}
