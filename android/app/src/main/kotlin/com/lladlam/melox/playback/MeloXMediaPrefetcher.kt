package com.lladlam.melox.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Fills the playback cache and materializes the same bytes for native analysis. */
@OptIn(UnstableApi::class)
internal class MeloXMediaPrefetcher(
    private val analysisDirectory: File,
    private val prefetchSources: ResolvedMediaSources,
    private val analysisSources: ResolvedMediaSources,
) {
    init {
        analysisDirectory.mkdirs()
        files.clearIdle(analysisDirectory)
    }

    suspend fun cache(mediaItem: MediaItem, allowed: () -> Boolean) {
        currentCoroutineContext().ensureActive()
        if (!allowed() || bypassMediaCache(dataSpec(mediaItem).uri)) return
        // 2026-10-24：不再走 CacheWriter —— 它只接受 CacheDataSource，而缓存修复后这条链的
        // 入口会先解析资源，再为普通流和受账号保护的流选路。直接读穿整条链即可：内层
        // CacheDataSource 会把读到的字节按「解析后的直链」写进缓存，与播放路径同一键，
        // 语义与 CacheWriter 等价（CacheWriter 本身也只是打开数据源读穿）。
        val source = prefetchSources.createDataSource()
        try {
            source.open(dataSpec(mediaItem))
            val buffer = ByteArray(128 * 1024)
            var budget = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                if (budget <= 0) {
                    if (!allowed()) return
                    budget = 512 * 1024
                }
                val read = source.read(buffer, 0, buffer.size)
                if (read <= 0) break
                budget -= read
            }
        } finally {
            source.close()
        }
    }

    suspend fun materialize(mediaItem: MediaItem): AnalysisFile {
        val target = analysisFile(mediaItem)
        return files.acquire(target) { download(mediaItem, target) }
    }

    private suspend fun download(mediaItem: MediaItem, target: File) {
        val temporary = File.createTempFile("${target.name}.", ".part", target.parentFile)
        val source = analysisSources.createDataSource()
        try {
            try {
                source.open(dataSpec(mediaItem))
                temporary.outputStream().buffered().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = source.read(buffer, 0, buffer.size)
                        if (read == C.RESULT_END_OF_INPUT) break
                        if (read > 0) output.write(buffer, 0, read)
                    }
                }
            } finally {
                source.close()
            }
            check(temporary.length() > 0L) { "AutoMix: cached source is empty" }
            if (!temporary.renameTo(target)) {
                target.delete()
                check(temporary.renameTo(target)) { "AutoMix: unable to publish cached analysis source" }
            }
        } finally {
            temporary.delete()
        }
    }

    fun clearAnalysisFiles() {
        files.clearIdle(analysisDirectory)
    }

    private fun dataSpec(mediaItem: MediaItem): DataSpec {
        val configuration = requireNotNull(mediaItem.localConfiguration) {
            "AutoMix: media item has no local configuration"
        }
        val uri = NeteasePlaybackResolver.withQueueSelection(configuration.uri, entryId = null)
        return DataSpec.Builder()
            .setUri(uri)
            .setKey(configuration.customCacheKey ?: uri.toString())
            .setFlags(DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION)
            .build()
    }

    private fun analysisFile(mediaItem: MediaItem): File {
        val configuration = requireNotNull(mediaItem.localConfiguration)
        val uri = NeteasePlaybackResolver.withQueueSelection(configuration.uri, entryId = null)
        val identity = "analysis:standard|${mediaItem.mediaId}|$uri|${configuration.customCacheKey.orEmpty()}"
        return File(analysisDirectory, "${identity.hashCode().toUInt().toString(16)}.media")
    }

    private companion object {
        val files = AnalysisFiles()
    }
}
