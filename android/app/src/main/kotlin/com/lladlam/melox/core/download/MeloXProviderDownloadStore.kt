package com.lladlam.melox.core.download

import android.content.Context
import com.lladlam.melox.core.provider.jellyfin.LegacyJellyfinSearch
import com.lladlam.melox.core.provider.jellyfin.JellyfinSessionStore
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.DownloadCapability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.plugin.PluginMediaFormats
import com.lladlam.melox.core.remoteconfig.MeloXRemoteConfigPolicy
import com.lladlam.melox.playback.ProviderPlaybackRuntime
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class MeloXProviderDownloadedSong(
    val track: MusicTrack,
    val quality: AudioQualityTier,
    val fileName: String,
    val byteCount: Long,
    val format: String? = null,
    val bitrate: Int? = null,
    val downloadedAt: Long,
    val storageUri: String? = null,
    internal val readOnlyLegacyLyricsName: String? = null,
)

data class MeloXProviderActiveDownload(
    val track: MusicTrack,
    val quality: AudioQualityTier,
    val receivedByteCount: Long = 0L,
    val expectedByteCount: Long? = null,
    val bytesPerSecond: Long = 0L,
) {
    val fractionCompleted: Float?
        get() = computeDownloadFraction(receivedByteCount, expectedByteCount)
}

/** Persistent download store for provider-native IDs. Legacy NetEase downloads stay untouched. */
class MeloXProviderDownloadStore private constructor(context: Context) {
    private val app = context.applicationContext
    private val directory = File(app.filesDir, "melox_provider_downloads").apply { mkdirs() }
    private val metadata = ProviderDownloadFiles(directory)
    private val taskStore = ProviderDownloadTaskStore(directory)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val downloadSlots = kotlinx.coroutines.sync.Semaphore(2)
    private val recordsByKey = ConcurrentHashMap<String, MeloXProviderDownloadedSong>()
    private val indexLock = Any()
    private val removedIndexKeys = ConcurrentHashMap.newKeySet<String>()
    private val dismissedTaskRevisions = ConcurrentHashMap.newKeySet<String>()
    private val restoreReady = kotlinx.coroutines.CompletableDeferred<Unit>()

    val downloads = mutableStateListOf<MeloXProviderDownloadedSong>()
    val activeDownloads = mutableStateMapOf<String, Boolean>()
    val activeProgress = mutableStateMapOf<String, MeloXProviderActiveDownload>()
    val downloadErrors = mutableStateMapOf<String, String>()
    data class Attempt(val track: MusicTrack, val quality: AudioQualityTier, val revision: String = java.util.UUID.randomUUID().toString(),
        val accountScope: String? = null)
    /** Durable retry descriptions; resolved download URLs and credentials are never saved here. */
    val attempts = mutableStateMapOf<String, Attempt>()
    var taskRecoveryError by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set

    // Only remember a failed *actual* SAF probe for this exact record. No resolver IO in UI lookups.
    private val unreadableDocument = ConcurrentHashMap<String,String>()
    private fun settleRetry(task: ProviderDownloadTaskStore.Task, record: MeloXProviderDownloadedSong) =
        taskStore.settleIfReadable(task, record.fileName, record.storageUri) {
            record.storageUri?.let { uri ->
                val readable = Uri.parse(uri).takeIf { it.scheme == "content" }?.let { DownloadFolderStorage.exists(app,it) } == true
                val idKey = key(task.track.id)
                if (readable) unreadableDocument.remove(idKey,uri) else unreadableDocument[idKey] = uri
                readable
            } ?: File(directory,record.fileName).isFile
        }

    fun retry(id: MusicResourceId) {
        val idKey = key(id)
        val attempt = attempts[idKey] ?: return
        val record = recordsByKey[idKey]
        if (record?.storageUri == null) { start(attempt.track, attempt.quality, attempt.accountScope); return }
        // The retry button can re-check a restored SAF grant; it must not replace the user's document.
        scope.launch {
            val cleared = withContext(Dispatchers.IO) {
                runCatching { settleRetry(ProviderDownloadTaskStore.Task(attempt.track,attempt.quality,attempt.revision),record) }.getOrDefault(false)
            }
            if (cleared && attempts[idKey]?.revision == attempt.revision) {
                attempts.remove(idKey); downloadErrors.remove(idKey)
            }
        }
    }
    fun cancel(id: MusicResourceId) { jobs[key(id)]?.cancel() }
    fun dismissError(id: MusicResourceId) {
        val idKey = key(id)
        if (jobs.containsKey(idKey)) return
        val attempt = attempts.remove(idKey)
        attempt?.let { dismissedTaskRevisions.add(it.revision) }
        downloadErrors.remove(idKey)
        if (attempt != null) {
            val cleanup = scope.launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try { taskStore.remove(id, attempt.revision); clearPartialFiles(idKey) }
                catch (_: Exception) { withContext(Dispatchers.Main.immediate) {
                    if (attempts[idKey] == null) attempts[idKey] = attempt
                    downloadErrors[idKey] = com.lladlam.melox.core.plugin.PluginErrors.message("PERSISTENCE_FAILED")
                } }
                finally { jobs.remove(idKey) }
            }
            jobs[idKey] = cleanup
            cleanup.start()
        }
    }

    init {
        scope.launch {
            val restored = withContext(Dispatchers.IO) { readIndex() }
            restored.forEach { record ->
                val idKey = key(record.track.id)
                if (recordsByKey.putIfAbsent(idKey, record) == null) downloads += record
            }
            try {
                val savedTasks = withContext(Dispatchers.IO) { taskStore.load() }
                for (task in savedTasks) {
                    val idKey = key(task.track.id)
                    val record = recordsByKey[idKey]
                    val confirmed = record != null && withContext(Dispatchers.IO) {
                        settleRetry(task,record)
                    }
                    if (!confirmed && idKey !in attempts && idKey !in removedIndexKeys && task.revision !in dismissedTaskRevisions) {
                        attempts[idKey] = Attempt(task.track, task.quality, task.revision, task.accountScope)
                        downloadErrors[idKey] = if (record?.storageUri != null) "外部文件尚未确认可读；已保留重试记录。请恢复文件夹授权后重试。"
                            else com.lladlam.melox.core.plugin.PluginErrors.message(task.errorCode ?: "DOWNLOAD_INTERRUPTED")
                    }
                }
            } catch (_: Exception) {
                taskRecoveryError = "下载任务无法恢复，原任务文件已保留。请检查存储空间后重启应用。"
            }
        }.invokeOnCompletion { restoreReady.complete(Unit) }
    }

    fun isDownloaded(id: MusicResourceId): Boolean = recordsByKey[key(id)]?.let { record ->
        record.storageUri?.let { unreadableDocument[key(id)] != it } ?: File(directory,record.fileName).isFile
    } == true

    fun isDownloading(id: MusicResourceId): Boolean = activeDownloads[key(id)] == true
    fun progressFor(id: MusicResourceId): MeloXProviderActiveDownload? = activeProgress[key(id)]
    fun errorFor(id: MusicResourceId): String? = downloadErrors[key(id)]
    val aggregateDownloadBytesPerSecond: Long
        get() = activeProgress.values.sumOf { it.bytesPerSecond }

    fun recordFor(id: MusicResourceId): MeloXProviderDownloadedSong? = recordsByKey[key(id)]

    fun remove(id: MusicResourceId) {
        val idKey = key(id)
        if (!removedIndexKeys.add(idKey)) return
        scope.launch {
            try {
                restoreReady.await()
                jobs[idKey]?.cancel()
                jobs[idKey]?.join()
                val record = recordsByKey[idKey]
                val attempt = attempts[idKey]
                withContext(Dispatchers.IO) {
                    synchronized(indexLock) {
                        if (record != null) {
                            taskStore.removeRecorded(id,record.fileName,record.storageUri,attempt?.revision) {
                                record.storageUri?.let { DownloadFolderStorage.deleteConfirmed(app,Uri.parse(it)) }
                                    ?: File(directory, record.fileName).delete()
                            }
                        } else {
                            val rows = readRawIndex()
                            check((0 until rows.length()).none { rows.optJSONObject(it)?.let(ProviderDownloadIndexCodec::identity) == idKey })
                            if (attempt != null) taskStore.remove(id,attempt.revision)
                        }
                    }
                    // Derived sidecars are best effort, never a reason to drop an unconfirmed audio index.
                    if (record != null) lyricsFile(id).delete()
                    clearPartialFiles(idKey)
                }
                recordsByKey.remove(idKey)
                unreadableDocument.remove(idKey)
                downloads.removeAll { key(it.track.id) == idKey }
                if (attempt != null && attempts[idKey]?.revision == attempt.revision) attempts.remove(idKey)
                downloadErrors.remove(idKey)
            } catch (_: Exception) {
                taskRecoveryError = "无法确认下载文件的唯一归属或完成清理，请检查存储后重试。"
            } finally { removedIndexKeys.remove(idKey) }
        }
    }

    fun localPlaybackUri(id: MusicResourceId): Uri? = recordsByKey[key(id)]?.let { record ->
        if (record.storageUri != null) record.storageUri.takeUnless { unreadableDocument[key(id)] == it }?.let(Uri::parse)
        else File(directory, record.fileName).takeIf(File::isFile)?.let(Uri::fromFile)
    }

    fun start(track: MusicTrack, quality: AudioQualityTier = AudioQualityTier.Standard) = start(track, quality, null)

    private fun start(track: MusicTrack, quality: AudioQualityTier, expectedAccountScope: String?) {
        if (!restoreReady.isCompleted) {
            scope.launch { restoreReady.await(); start(track,quality,expectedAccountScope) }
            return
        }
        val idKey = key(track.id)
        // An unreadable recorded document is not playable, but it still owns this ID.
        if (idKey in removedIndexKeys || recordsByKey.containsKey(idKey) || jobs.containsKey(idKey)) return
        if (completedDownloadsBytes() >= MAX_COMPLETED_DOWNLOAD_BYTES) {
            downloadErrors[idKey] = "下载存储已满，请先删除部分下载"
            return
        }
        val attempt = Attempt(track, quality, accountScope = expectedAccountScope)
        attempts[idKey] = attempt
        activeDownloads[idKey] = true
        activeProgress[idKey] = MeloXProviderActiveDownload(track, quality)
        downloadErrors.remove(idKey)
        val folder = DownloadFolderStorage.selected(app)
        val entered = java.util.concurrent.atomic.AtomicBoolean()
        val downloadJob = scope.launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
            entered.set(true)
            var acquired = false
            var saved = false
            var publishedUri: Uri? = null
            var publishedRecord: MeloXProviderDownloadedSong? = null
            var ownedOutput: File? = null
            var indexCommitted = false
            var accountScope = expectedAccountScope
            try {
                restoreReady.await()
                if (isDownloaded(track.id)) {
                    withContext(Dispatchers.Main.immediate) { attempts.remove(idKey) }
                    return@launch
                }
                val currentAccountScope = downloadAccountScope(track.id)
                accountScope = expectedAccountScope ?: currentAccountScope
                taskStore.save(ProviderDownloadTaskStore.Task(track, quality, attempt.revision, accountScope = accountScope))
                saved = true
                withContext(Dispatchers.Main.immediate) { attempts[idKey] = attempt.copy(accountScope = accountScope) }
                check(expectedAccountScope == null || expectedAccountScope == currentAccountScope) { "DOWNLOAD_ACCOUNT_CHANGED" }
                ProviderPlaybackRuntime.initialize(app)
                val registry = requireNotNull(ProviderPlaybackRuntime.registryOrNull())
                val provider = registry[track.id.sourceId] ?: error("SOURCE_UNAVAILABLE")
                check(canDownload(registry, track.id.sourceId)) { "UNSUPPORTED_OPERATION" }
                track.id.sourceId.builtIn?.let {
                    check(MeloXRemoteConfigPolicy.providerPlaybackEnabled(app, it)) { "SOURCE_UNAVAILABLE" }
                }
                downloadSlots.acquire()
                acquired = true
                val (playable, destination, current) = resolveAndDownload(track, quality, provider, accountScope)
                ownedOutput = destination
                check(current() && downloadAccountScope(track.id) == accountScope) { "DOWNLOAD_ACCOUNT_CHANGED" }
                check(completedDownloadsBytes() + destination.length() <= MAX_COMPLETED_DOWNLOAD_BYTES) {
                    "下载存储已满，请先删除部分下载"
                }
                val lyrics = lyricsFile(track.id)
                if (MeloXSettingsPreferences.boolean(app, "download_lyrics", true)) {
                    DownloadedLyrics.save(app, track, lyrics)
                } else {
                    lyrics.delete()
                }
                check(current() && downloadAccountScope(track.id) == accountScope) { "DOWNLOAD_ACCOUNT_CHANGED" }
                val fileName = destination.name
                val completedBytes = destination.length()
                val owner = kotlinx.coroutines.currentCoroutineContext()[Job]!!
                if (folder != null) {
                    publishedUri = DownloadFolderStorage.publish(
                        app, folder, destination, "${track.title} - ${track.artistText}.${destination.extension}",
                    ) {
                        owner.ensureActive()
                        check(current()) { "DOWNLOAD_ACCOUNT_CHANGED" }
                    }
                }
                val record = MeloXProviderDownloadedSong(
                    track = track,
                    quality = playable.actualQuality ?: quality,
                    fileName = fileName,
                    byteCount = completedBytes,
                    format = playable.format,
                    bitrate = playable.bitrate,
                    downloadedAt = System.currentTimeMillis(),
                    storageUri = publishedUri?.toString(),
                )
                if (publishedUri != null && !DownloadFolderStorage.exists(app, publishedUri!!)) error("下载文件无法从所选文件夹读取")
                // Once publication begins, finish (or roll back) the durable index before
                // cancellation cleanup decides whether the promoted audio file is committed.
                withContext(kotlinx.coroutines.NonCancellable) {
                    check(current() && downloadAccountScope(track.id) == accountScope) { "DOWNLOAD_ACCOUNT_CHANGED" }
                    withContext(Dispatchers.Main.immediate) {
                        owner.ensureActive()
                        publishedRecord = record
                        check(idKey !in removedIndexKeys) { "DOWNLOAD_INTERRUPTED" }
                        recordsByKey[idKey] = record
                        downloads.removeAll { key(it.track.id) == idKey }
                        downloads += record
                    }
                    writeIndex(record)
                    indexCommitted = true
                    if (publishedUri != null) destination.delete()
                }
                val removed = runCatching { taskStore.remove(track.id, attempt.revision) }.isSuccess
                if (!removed) withContext(Dispatchers.Main.immediate) { taskRecoveryError = "下载已保存，但任务记录清理失败；下次启动会重新核对。" }
                withContext(Dispatchers.Main.immediate) { if (attempts[idKey]?.revision == attempt.revision) attempts.remove(idKey) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable) {
                    clearPartialFiles(idKey)
                    if (!indexCommitted) withContext(Dispatchers.Main.immediate) {
                        publishedRecord?.let { record ->
                            if (recordsByKey.remove(idKey, record)) downloads.removeAll { key(it.track.id) == idKey }
                        }
                    }
                    if (!indexCommitted) ownedOutput?.let { discardUncommittedOutput(it, idKey) }
                    if (!indexCommitted) publishedUri?.let { DownloadFolderStorage.delete(app, it) }
                    val removed = runCatching { taskStore.remove(track.id, attempt.revision) }.isSuccess
                    withContext(Dispatchers.Main.immediate) {
                        if (removed) { attempts.remove(idKey); downloadErrors.remove(idKey) }
                        else downloadErrors[idKey] = com.lladlam.melox.core.plugin.PluginErrors.message("PERSISTENCE_FAILED")
                    }
                }
                throw cancelled
            }
            catch (failure: Exception) {
                if (!indexCommitted) withContext(Dispatchers.Main.immediate) {
                    publishedRecord?.let { record ->
                        if (recordsByKey.remove(idKey, record)) downloads.removeAll { key(it.track.id) == idKey }
                    }
                }
                if (!indexCommitted) ownedOutput?.let { discardUncommittedOutput(it, idKey) }
                val code = if (saved) com.lladlam.melox.core.plugin.PluginErrors.code(failure) else "PERSISTENCE_FAILED"
                val persisted = runCatching { taskStore.save(ProviderDownloadTaskStore.Task(track, quality, attempt.revision, code, accountScope)) }.isSuccess
                withContext(Dispatchers.Main.immediate) {
                    downloadErrors[idKey] = com.lladlam.melox.core.plugin.PluginErrors.message(if (persisted) code else "PERSISTENCE_FAILED")
                }
            } finally {
                if (!indexCommitted) publishedUri?.let { DownloadFolderStorage.delete(app, it) }
                if (acquired) downloadSlots.release()
                if (idKey in removedIndexKeys) clearPartialFiles(idKey)
            }
        }
        jobs[idKey] = downloadJob
        downloadJob.invokeOnCompletion {
            // Completion handlers also run if cancellation wins before the lazy body starts.
            scope.launch(Dispatchers.Main.immediate) {
                if (!entered.get()) {
                    try {
                        restoreReady.await()
                        withContext(Dispatchers.IO) {
                            // The new revision may never have reached disk. The resource slot
                            // stays occupied during cleanup, so no later retry can be removed.
                            taskStore.remove(track.id, attempt.revision)
                            clearPartialFiles(idKey)
                        }
                        if (attempts[idKey]?.revision == attempt.revision) attempts.remove(idKey)
                    } catch (_: Exception) {
                        downloadErrors[idKey] = com.lladlam.melox.core.plugin.PluginErrors.message("PERSISTENCE_FAILED")
                    }
                }
                if (jobs.remove(idKey, downloadJob)) {
                    activeDownloads.remove(idKey)
                    activeProgress.remove(idKey)
                }
            }
        }
        downloadJob.start()
    }

    private fun clearPartialFiles(idKey: String) {
        for (extension in listOf("mp3", "m4a", "ogg", "audio")) PluginDownloadTransfer.clear(File(directory, "${digest(idKey)}.$extension"))
    }

    private fun discardUncommittedOutput(file: File, key: String) {
        // No directory sweep. Only the actual output of this operation can be discarded.
        if (runCatching { ProviderDownloadIndexCodec.unclaimed(readRawIndex(), key, file.name) }.getOrDefault(false)) {
            file.delete()
        }
    }

    private data class ReceivedAudio(
        val playable: PlaybackResolution.Playable,
        val file: File,
        val current: () -> Boolean,
    )

    private suspend fun resolveAndDownload(track: MusicTrack, quality: AudioQualityTier,
        provider: MusicProvider, accountScope: String?): ReceivedAudio {
        var retried = false
        var nativeJellyfinOnly = false
        while (true) {
            check(downloadAccountScope(track.id) == accountScope) { "DOWNLOAD_ACCOUNT_CHANGED" }
            val jellyfin = track.id.sourceId.builtIn == MusicSource.Jellyfin
            val snapshot = if (jellyfin) JellyfinSessionStore.snapshot(app) else null
            var route: ReviewedDownloadRoute? = null
            val resolution = kotlinx.coroutines.withTimeoutOrNull(30_000L) {
                route = if (jellyfin) {
                    if (nativeJellyfinOnly) null else LegacyJellyfinSearch.resolveDownload(app, track, quality)
                } else ReviewedMediaRoutes.resolve(app, track, quality)
                route?.resolution ?: when {
                    provider is PluginMusicProvider -> {
                        check(provider.supports(MusicCapability.Download)) { "UNSUPPORTED_OPERATION" }
                        provider.resolveDownload(track, quality)
                    }
                    provider is DownloadCapability -> provider.resolveDownload(track, quality)
                    provider is PlaybackCapability -> provider.resolvePlayback(track, quality)
                    else -> error("UNSUPPORTED_OPERATION")
                }
            } ?: error("NETWORK_REQUEST_FAILED")
            check(downloadAccountScope(track.id) == accountScope) { "DOWNLOAD_ACCOUNT_CHANGED" }
            val playable = when (resolution) {
                is PlaybackResolution.Playable -> resolution
                PlaybackResolution.LoginRequired -> error("LOGIN_REQUIRED")
                is PlaybackResolution.Preview, PlaybackResolution.SubscriptionRequired,
                PlaybackResolution.CopyrightRestricted, PlaybackResolution.RegionRestricted -> error("DOWNLOAD_FULL_TRACK_UNAVAILABLE")
                is PlaybackResolution.Unavailable -> error("DOWNLOAD_FAILED")
            }
            check(track.availability != com.lladlam.melox.core.music.model.TrackAvailability.PreviewOnly) {
                "DOWNLOAD_FULL_TRACK_UNAVAILABLE"
            }
            val selected = route
            val transport = selected?.provider ?: provider
            val current = {
                (!jellyfin || JellyfinSessionStore.snapshot(app) == snapshot) && selected?.current?.invoke() != false &&
                    playable.nativeMediaCurrent?.invoke() != false &&
                    (playable.nativeMediaCurrent == null || downloadAccountScope(track.id) == accountScope)
            }
            val destination = File(directory, "${digest(key(track.id))}.${extensionFor(playable.format)}")
            check(!destination.exists() && ProviderDownloadIndexCodec.unclaimed(readRawIndex(),key(track.id),destination.name)) {
                "PERSISTENCE_FAILED"
            }
            val job = kotlinx.coroutines.currentCoroutineContext()[Job]!!
            val idKey = key(track.id)
            val startedAt = SystemClock.elapsedRealtime()
            val onProgress: (Long, Long?) -> Unit = { received, expected ->
                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
                val speed = if (received > 0L) received * 1_000L / elapsed else 0L
                scope.launch(Dispatchers.Main.immediate) {
                    if (jobs[idKey] === job && activeDownloads[idKey] == true) {
                        activeProgress[idKey] = MeloXProviderActiveDownload(
                            track = track,
                            quality = quality,
                            receivedByteCount = received,
                            expectedByteCount = expected,
                            bytesPerSecond = speed,
                        )
                    }
                }
            }
            try {
                check(current() && downloadAccountScope(track.id) == accountScope) { "DOWNLOAD_ACCOUNT_CHANGED" }
                kotlinx.coroutines.runInterruptible {
                    // Keep the legacy file/index key. Only the selected plugin may open its credentialed URL.
                    download(track.id, playable, destination, transport, quality,
                        if (selected == null && playable.nativeMediaCurrent == null) accountScope else null, { job.isActive && current() }, onProgress)
                }
                check(current()) { "DOWNLOAD_ACCOUNT_CHANGED" }
                return ReceivedAudio(playable, destination, current)
            } catch (failure: Exception) {
                job.ensureActive()
                if (jellyfin && shouldRestartJellyfinDownload(
                        failure, nativeJellyfinOnly, selected?.current,
                        sameSession = { JellyfinSessionStore.snapshot(app) == snapshot && downloadAccountScope(track.id) == accountScope },
                    )) {
                    // A transfer may have promoted the file just before its route expired.
                    // Nothing has been added to the offline index yet; discard only this attempt.
                    PluginDownloadTransfer.clear(destination)
                    check(!destination.exists() || destination.delete()) { "PERSISTENCE_FAILED" }
                    nativeJellyfinOnly = true
                    continue
                }
                val rejected = failure as? PluginDownloadTransfer.AccessRejected ?: throw failure
                val plugin = provider as? com.lladlam.melox.core.plugin.PluginMusicProvider ?: throw rejected
                if (retried || plugin.manifest.authentication?.type != "oauth2Pkce" || playable.credentialReference != "active") throw rejected
                plugin.requestAuthorizationRefresh()
                retried = true
            }
        }
    }

    private fun downloadAccountScope(id: MusicResourceId): String? = if (id.sourceId.builtIn == MusicSource.Jellyfin) {
        digest(id.sourceId.value + "\n" + JellyfinSessionStore.snapshot(app).orEmpty())
    } else if (id.sourceId.builtIn != null) ReviewedMediaRoutes.taskScope(app, requireNotNull(id.sourceId.builtIn)) else {
        val selected = com.lladlam.melox.core.plugin.PluginAccountVault(app, id.sourceId).selected()
        val plugin = MeloXMusicProviders.pluginsOnly[id.sourceId] as? PluginMusicProvider
        val nativeScope = plugin?.let { com.lladlam.melox.core.plugin.ReviewedQishuiMedia.taskIdentity(
            app, it.manifest, it.archiveDigest, selected) }
        val spotifyScope = if (plugin != null && plugin.sourceId == com.lladlam.melox.core.plugin.ReviewedSpotifyMedia.binding.source) {
            val legacyAccount = com.lladlam.melox.core.provider.spotify.SpotifySessionStore.read(app).accountId
            "\nspotify:$legacyAccount:${plugin.archiveDigest}"
        } else ""
        digest(id.sourceId.value + "\n" + selected.orEmpty() + (nativeScope?.let { "\ncar:$it" } ?: "") + spotifyScope)
    }

    private fun download(
        id: MusicResourceId,
        resolution: PlaybackResolution.Playable,
        destination: File,
        provider: MusicProvider,
        quality: AudioQualityTier,
        accountScope: String?,
        isActive: () -> Boolean,
        onProgress: (Long, Long?) -> Unit,
    ) {
        val uri = Uri.parse(resolution.url)
        val plugin = provider as? PluginMusicProvider
        val registry = MeloXMusicProviders.pluginsOnly
        val generation = registry.generation
        val active = {
            isActive() && (plugin == null || (registry.generation == generation && registry[provider.sourceId] === provider))
        }
        if (uri.scheme == "content" || uri.scheme == "file") {
            val spotifyFile = if (resolution.nativeSpotifyFile != null && uri.scheme == "file" && plugin != null)
                com.lladlam.melox.core.plugin.ReviewedSpotifyMedia.authorizedFile(plugin.sourceId, resolution) else null
            check(plugin == null || spotifyFile != null || (uri.scheme == "content" && plugin.localPlayback(id.value) == uri)) { "PERMISSION_DENIED" }
            check(active()) { "CANCELLED" }
            val input = spotifyFile?.inputStream() ?: app.contentResolver.openInputStream(uri) ?: error("NOT_FOUND")
            input.use {
                destination.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var received = 0L
                    onProgress(0L, null)
                    while (true) {
                        check(active() && !Thread.currentThread().isInterrupted) { "CANCELLED" }
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        check(received <= MAX_COMPLETED_DOWNLOAD_BYTES) { "DOWNLOAD_FAILED" }
                        output.write(buffer, 0, count)
                    }
                    check(received > 0) { "DOWNLOAD_FAILED" }
                    onProgress(received, received)
                }
            }
            return
        }
        PluginMediaFormats.check(resolution.url, resolution.format)
        val request = Request.Builder().url(resolution.url).apply {
            resolution.requestHeaders.forEach(::header)
        }.build()
        val broker = plugin?.mediaBroker(com.lladlam.melox.core.plugin.PluginBrokerUse.Download, accountScope, stillCurrent = active)
        try {
            broker?.authorizeMediaUrl(resolution.url)
            val client = broker?.mediaClient(resolution.credentialReference == "active")
                ?: com.lladlam.melox.core.network.MeloXHttpClient.thirdPartyAndMedia
            PluginDownloadTransfer.run(client, request, destination,
                scope = { plugin?.downloadResumeScope()?.let { digest(it + ":" + quality.name) } },
                active = active,
                discard = { !active() },
                onProgress = onProgress)
        } finally {
            broker?.close()
        }
    }

    internal fun localLyrics(id: MusicResourceId): LyricsDocument? {
        if (!isDownloaded(id)) return null
        return DownloadedLyrics.read(lyricsFile(id)) ?: recordsByKey[key(id)]?.readOnlyLegacyLyricsName?.let {
            DownloadedLyrics.read(File(directory, it))
        }
    }

    private fun lyricsFile(id: MusicResourceId) = File(directory, "${digest(key(id))}.lyrics.json")

    private fun readIndex(): List<MeloXProviderDownloadedSong> = runCatching {
        // A corrupt/oversize retry store disables legacy lyric lookup, not completed audio.
        val pair = synchronized(indexLock) { runCatching { metadata.generation() }.getOrNull() }
        val array = if (pair == null) readRawIndex() else JSONArray(pair.index)
        val legacyOwners = pair?.let { runCatching {
            ProviderDownloadIndexCodec.legacyLyricOwners(array, JSONArray(it.tasks))
        }.getOrNull() }.orEmpty()
        buildList {
            for (index in 0 until array.length()) {
                try {
                val json = array.getJSONObject(index)
                val source = com.lladlam.melox.core.music.model.SourceId.parse(json.optString("source")) ?: continue
                val id = json.optString("id").takeIf(String::isNotBlank) ?: continue
                val fileName = json.optString("fileName").takeIf(String::isNotBlank) ?: continue
                if (!fileName.matches(Regex("[a-f0-9]{64}\\.(mp3|m4a|ogg|audio)"))) continue
                val track = json.optJSONObject("track")?.let { com.lladlam.melox.core.music.model.MeloXTrackJson.decode(it) } ?: MusicTrack(
                    id = MusicResourceId(source, id),
                    title = json.optString("title", "未知歌曲"),
                    artists = json.optString("artists").split(" / ").filter(String::isNotBlank)
                        .map { name -> MusicArtistRef(name = name) },
                    album = json.optString("album").takeIf(String::isNotBlank)
                        ?.let { name -> MusicAlbumRef(name = name) },
                    artworkUrl = json.optString("artworkUrl").takeIf(String::isNotBlank),
                    durationMs = json.optLong("durationMs").takeIf { it > 0L },
                    providerMetadata = if (source.builtIn == MusicSource.Spotify) {
                        ProviderTrackMetadata.Spotify(id)
                    } else ProviderTrackMetadata.Empty,
                )
                if (track.id != MusicResourceId(source, id)) continue
                val storageUri = json.optString("storageUri").takeIf(String::isNotBlank)
                val file = File(directory, fileName)
                if (storageUri != null || file.isFile || json.has(ProviderDownloadTaskStore.DELETE_FIELD)) add(
                    MeloXProviderDownloadedSong(
                        track = track,
                        quality = AudioQualityTier.entries.firstOrNull { it.name == json.optString("quality") }
                            ?: AudioQualityTier.Standard,
                        fileName = fileName,
                        byteCount = if (storageUri != null) json.optLong("byteCount", 0L) else file.length(),
                        format = json.optString("format").takeIf(String::isNotBlank),
                        bitrate = json.optInt("bitrate").takeIf { it > 0 },
                        downloadedAt = json.optLong("downloadedAt"),
                        storageUri = storageUri,
                        readOnlyLegacyLyricsName = legacyOwners[key(track.id)]?.takeIf { fileName.substringBefore('.') == digest(it) }
                            ?.let { "${digest(it)}.lyrics.json" },
                    ),
                )
                } catch (_: Exception) { /* Preserve opaque row in readRawIndex; other records remain usable. */ }
            }
        }
    }.getOrDefault(emptyList())

    private fun writeIndex(record: MeloXProviderDownloadedSong) = synchronized(indexLock) {
        val array = JSONArray()
        run {
            val track = record.track
            array.put(JSONObject().apply {
                put("source", track.id.sourceId.value)
                put("id", track.id.value)
                put("track", com.lladlam.melox.core.music.model.MeloXTrackJson.encode(track))
                put("title", track.title)
                put("artists", track.artistText)
                put("album", track.album?.name.orEmpty())
                put("artworkUrl", track.artworkUrl.orEmpty())
                put("durationMs", track.durationMs ?: 0L)
                put("quality", record.quality.name)
                put("fileName", record.fileName)
                put("storageUri", record.storageUri.orEmpty())
                put("byteCount", record.byteCount)
                put("format", record.format.orEmpty())
                put("bitrate", record.bitrate ?: 0)
                put("downloadedAt", record.downloadedAt)
            })
        }
        metadata.update(ProviderDownloadFiles.Part.Index) { previous ->
            check(ProviderDownloadIndexCodec.unclaimed(previous,key(record.track.id),record.fileName)) { "PERSISTENCE_FAILED" }
            ProviderDownloadIndexCodec.merge(previous, array, emptySet())
        }
    }

    private fun readRawIndex(): JSONArray = metadata.rows(ProviderDownloadFiles.Part.Index)

    private fun completedDownloadsBytes(): Long = recordsByKey.values.sumOf { it.byteCount }

    private fun extensionFor(format: String?): String = when (format?.lowercase()) {
        "mp3" -> "mp3"
        "m4a", "mp4" -> "m4a"
        "opus", "ogg" -> "ogg"
        else -> "audio"
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun key(id: MusicResourceId): String = ProviderDownloadIndexCodec.key(id.sourceId.value, id.value)

    companion object {
        /** Host-level cap for completed downloads; plugins cannot raise it. */
        private const val MAX_COMPLETED_DOWNLOAD_BYTES = 8L * 1024L * 1024L * 1024L
        internal fun canDownload(registry: MusicProviderRegistry, source: SourceId): Boolean {
            if (source.builtIn == MusicSource.AppleMusic) return false
            val provider = registry[source] ?: return source.builtIn == MusicSource.Kugou
            return if (provider is PluginMusicProvider) provider.supports(MusicCapability.Download)
            else provider is DownloadCapability || (provider is PlaybackCapability && provider.supports(MusicCapability.Playback))
        }

        @Volatile private var instance: MeloXProviderDownloadStore? = null

        fun get(context: Context): MeloXProviderDownloadStore =
            instance ?: synchronized(this) {
                instance ?: MeloXProviderDownloadStore(context).also { instance = it }
            }
    }
}
