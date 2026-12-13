package com.lladlam.melox.ui.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.autosync.AutoSyncCoordinator
import com.lladlam.melox.core.download.MeloXProviderDownloadStore
import com.lladlam.melox.core.download.MeloXDownloadStore
import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricSource
import com.lladlam.melox.core.lyrics.LyricTranslationPolicy
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.lyrics.MeloXLyricPreference
import com.lladlam.melox.core.lyrics.withoutPlaceholderLyrics
import com.lladlam.melox.core.lyrics.MeloXLyricScript
import com.lladlam.melox.core.lyrics.MeloXLyricScriptConverter
import com.lladlam.melox.core.lyrics.MeloXSharedLyrics
import com.lladlam.melox.core.lyrics.LyricTimelineProcessor
import com.lladlam.melox.core.lyrics.AmlldbLyricQuery
import com.lladlam.melox.core.lyrics.AmlldbLyricsClient
import com.lladlam.melox.core.lyrics.BoundLyricSource
import com.lladlam.melox.core.lyrics.LyricBinding
import com.lladlam.melox.core.lyrics.LyricBindingStore
import com.lladlam.melox.core.lyrics.LyricRecognitionStore
import com.lladlam.melox.core.lyrics.RecognizedLyricTrack
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.LyricsCapability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.provider.bilibili.BilibiliLyricAlignment
import com.lladlam.melox.core.provider.bilibili.BilibiliLyricSourceResult
import com.lladlam.melox.core.provider.bilibili.BilibiliTitleCandidate
import com.lladlam.melox.core.provider.bilibili.BilibiliPlaybackAssociation
import com.lladlam.melox.core.provider.bilibili.BilibiliPlaybackAssociationStore
import com.lladlam.melox.core.provider.bilibili.BilibiliProvider
import com.lladlam.melox.core.provider.local.LocalMusicRepository
import com.lladlam.melox.core.provider.local.LegacyLocalPlugin
import com.lladlam.melox.core.recognition.SongRecognitionClient
import com.lladlam.melox.playback.LxUserPlaybackResolver
import com.lladlam.melox.core.network.NeteaseSearchClient
import com.lladlam.melox.playback.PlaybackTrackIdentity
import com.lladlam.melox.playback.LegacyPluginLyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.random.Random
import okhttp3.Request
import java.io.File
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences

/**
 * Single Now Playing lyric data entry point for every visual lyric style.
 *
 * Provider/network work is never performed by the rendering frame loop. The
 * loader owns in-flight work as well as the small LRU cache, so metadata updates
 * cannot cancel and restart the same lyric download/decryption while the renderer
 * is already animating. Apple Music / EVA / TextPV / Skyline all receive the same
 * stable [LyricsDocument] instance for one media identity.
 */
private const val AutomaticSelectionCacheVersion = 7

internal object MeloXProviderLyricsLoader {
    private const val MaxCachedDocuments = 24
    private const val TotalLoadTimeoutMs = 18_000L

    /**
     * 首屏逐字歌词快速等待窗：若当前音源已返回逐行歌词，最多等待 800 ms 看 AMLL/QQ 逐字是否秒回；
     * 超时立即先渲染首屏歌词，迟到的逐字歌词走后台 scheduleLateWordTimingUpgrade 无感热升级。
     */
    private const val AmllWordTimingWindowMs = 800L

    /** 当前音源本身已带逐字歌词时，仅等待 350 ms 看 AMLL 是否秒回，避免拖慢首屏显示。 */
    private const val AmllWordTimingFastWindowMs = 350L

    /** B 站多路并发检索单源首屏超时，防止单路慢源拖垮全部。 */
    private const val BilibiliSourceTimeoutMs = 4_000L

    /**
     * How long a slow, already-running source may still deliver word timing
     * after the first line-timed lyric was shown. QQ QRC routinely needs more
     * than the first-paint window, so the result is applied as a live upgrade.
     */
    private const val LateWordTimingWindowMs = 12_000L

    /**
     * Background budget for upgrading a line-timed document to an authored
     * word-timed AMLL one after the fast window already fell back. Longer than
     * [AmllWordTimingWindowMs] because the user already has lyrics on screen;
     * this only chases the upgrade.
     */
    private const val AmllUpgradeTimeoutMs = 15_000L

    /**
     * A late upgrade may only replace what is on screen while the track is
     * still near its start; swapping the lyric style mid-song would be
     * jarring. Panels enforce this against the live playback position when the
     * [load] upgrade callback fires, since the loader does not track position.
     */
    internal const val AmllUpgradeWindowMs = 30_000L

    /**
     * Guards the late upgrade against mismatched songs: the AMLL document must
     * not describe a very different track than the one it would replace.
     */
    private const val AmllUpgradeMinLineRatio = 0.5
    private val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val inFlight = mutableMapOf<String, Deferred<LyricsDocument>>()
    /** mediaId(encode) -> 当前真正显示给用户的文档；菜单投稿必须用它，而不是重新 load 一份。 */
    private val shownDocuments = java.util.concurrent.ConcurrentHashMap<String, LyricsDocument>()
    private var preloadJob: Job? = null
    private val recognitionInFlight = mutableSetOf<String>()

    private val cache = object : LinkedHashMap<String, LyricsDocument>(MaxCachedDocuments, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsDocument>?): Boolean =
            size > MaxCachedDocuments
    }

    /** 投稿被撤回 / 版本被下架后，本机内存缓存必须失效，否则会继续显示旧歌词。 */
    fun invalidateSharedCache() {
        synchronized(lock) {
            cache.clear()
            inFlight.clear()
            shownDocuments.clear()
        }
    }

    /** 屏幕上的那份歌词（可能来自 AMLL/QQ 逐字升级）；没有记录返回 null。 */
    fun shownDocument(mediaId: String): LyricsDocument? = shownDocuments[mediaId]

    private fun cached(key: String): LyricsDocument? = synchronized(lock) { cache[key] }

    private fun remember(key: String, document: LyricsDocument): LyricsDocument = synchronized(lock) {
        cache[key] = document
        document
    }

    /**
     * @param onUpgrade optional callback invoked later with a higher-quality
     *   document for the same track (today: a line-timed current-provider lyric
     *   upgraded to an authored word-timed AMLL one). Callers that can refresh
     *   their state should pass it; the fast return value is unaffected.
     */
    suspend fun load(
        context: Context,
        state: MeloXPlaybackUiState,
        onUpgrade: ((LyricsDocument) -> Unit)? = null,
    ): LyricsDocument = load(
        context = context,
        mediaId = state.mediaId,
        title = state.title,
        artist = state.artist,
        album = state.album,
        artworkUrl = state.artworkUrl,
        durationMs = state.durationMs,
        onUpgrade = onUpgrade,
    )

    internal suspend fun loadForDownload(context: Context, track: MusicTrack): LyricsDocument =
        loadTrack(context, track.id, track.title, track.artistText, track.album?.name.orEmpty(),
            track.artworkUrl, track.durationMs ?: 0L, forDownload = true)

    /**
     * Value-based variant used by system lyrics and the floating overlay. It
     * shares the exact provider matching, fallbacks and cache with the in-app
     * lyrics panel so every source gets identical lyrics.
     */
    suspend fun load(
        context: Context,
        mediaId: String?,
        title: String,
        artist: String,
        album: String,
        artworkUrl: String?,
        durationMs: Long,
        onUpgrade: ((LyricsDocument) -> Unit)? = null,
    ): LyricsDocument {
        val resourceId = mediaId?.let(PlaybackTrackIdentity::decode) ?: return LyricsDocument(emptyList())
        return loadTrack(context, resourceId, title, artist, album, artworkUrl, durationMs, onUpgrade)
    }

    private suspend fun loadTrack(
        context: Context,
        resourceId: MusicResourceId,
        title: String,
        artist: String,
        album: String,
        artworkUrl: String?,
        durationMs: Long,
        onUpgrade: ((LyricsDocument) -> Unit)? = null,
        forDownload: Boolean = false,
    ): LyricsDocument {
        val appContext = context.applicationContext
        // Every source — built-in or plugin — now flows through the same cached
        // pipeline below, so translation policy, script conversion and AutoSync
        // scheduling apply uniformly.
        val localRecord = if (isLocalSource(resourceId.sourceId)) {
            LocalMusicRepository(appContext).track(resourceId.value)
        } else null
        // Local has no independent online lyric catalog. Always use the common
        // AMLL -> QQ -> NetEase -> persisted-local chain, even when automatic
        // selection is disabled for ordinary provider tracks.
        val auto = MeloXSettingsRuntime.automaticLyricSelectionEnabled ||
            isLocalSource(resourceId.sourceId)
        val bilibiliAlignment = isBilibiliSource(resourceId.sourceId) &&
            MeloXSettingsPreferences.boolean(appContext, "bilibili_lyric_audio_alignment", false)
        val binding = if (auto && MeloXSettingsRuntime.lyricStrongBindingEnabled) {
            LyricBindingStore.read(appContext, resourceId)
        } else null
        val preference = requestedLyricPreference()
        val legacyScope = legacyLyricsCacheSuffix(appContext, resourceId, binding)
        val cacheKey = lyricCacheKey(
            resourceId = resourceId,
            title = title,
            artist = artist,
            durationMs = durationMs,
            automaticSelection = auto,
            bilibiliAlignment = bilibiliAlignment,
            binding = binding,
            preference = preference,
        ) + legacyScope
        // Snapshot Compose/player state before handing work to the IO scope. This
        // avoids reading rapidly changing snapshot state from the worker thread.
        val snapshot = LyricTrackSnapshot(
            resourceId = resourceId,
            title = localRecord?.recognizedTitle ?: localRecord?.title ?: title,
            artist = localRecord?.recognizedArtist ?: localRecord?.artist ?: artist,
            album = localRecord?.recognizedAlbum ?: localRecord?.album ?: album,
            artworkUrl = localRecord?.recognizedArtworkUrl ?: localRecord?.artworkUri ?: artworkUrl,
            durationMs = durationMs,
            automaticSelection = auto,
            bilibiliAlignment = bilibiliAlignment,
            binding = binding,
            preference = preference,
            legacyScope = legacyScope,
        )
        return loadSnapshot(appContext, cacheKey, snapshot, onUpgrade, forDownload)
    }

    fun preloadQueue(context: Context, state: MeloXPlaybackUiState, count: Int = 2) {
        val appContext = context.applicationContext
        val automaticSelectionEnabled = MeloXSettingsRuntime.automaticLyricSelectionEnabled
        val bilibiliAlignment = MeloXSettingsPreferences.boolean(appContext, "bilibili_lyric_audio_alignment", false)
        val snapshots = state.queue
            .drop((state.currentIndex + 1).coerceAtLeast(0))
            .take(count.coerceIn(0, 4))
            .mapNotNull { entry ->
                val resourceId = PlaybackTrackIdentity.decode(entry.mediaId) ?: return@mapNotNull null
                val automaticSelection = automaticSelectionEnabled || isLocalSource(resourceId.sourceId)
                // Bilibili matching can issue several catalog requests. Do not
                // preload it without the active decoder duration.
                if (isBilibiliSource(resourceId.sourceId) && entry.durationMs <= 0L) return@mapNotNull null
                val binding = if (automaticSelection && MeloXSettingsRuntime.lyricStrongBindingEnabled) {
                    LyricBindingStore.read(appContext, resourceId)
                } else null
                LyricTrackSnapshot(
                    resourceId = resourceId,
                    title = entry.title,
                    artist = entry.artist,
                    album = "",
                    artworkUrl = entry.artworkUrl,
                    durationMs = entry.durationMs,
                    automaticSelection = automaticSelection,
                    bilibiliAlignment = isBilibiliSource(resourceId.sourceId) && bilibiliAlignment,
                    binding = binding,
                    legacyScope = legacyLyricsCacheSuffix(appContext, resourceId, binding),
                )
            }
            .distinctBy { "${it.resourceId.sourceId.value}:${it.resourceId.value}" }
        preloadJob?.cancel()
        if (snapshots.isEmpty()) return
        preloadJob = workerScope.launch {
            for (snapshot in snapshots) {
                val cacheKey = snapshot.cacheKey()
                if (cached(cacheKey) == null) {
                    runCatching { loadSnapshot(appContext, cacheKey, snapshot) }
                }
            }
        }
    }

    private suspend fun loadSnapshot(
        appContext: Context,
        cacheKey: String,
        snapshot: LyricTrackSnapshot,
        onUpgrade: ((LyricsDocument) -> Unit)? = null,
        forDownload: Boolean = false,
    ): LyricsDocument {
        if (!forDownload && !com.lladlam.melox.core.network.MeloXNetworkAvailability.isOnline(appContext)) {
            val local = withContext(Dispatchers.IO) { downloadedLyrics(appContext, snapshot.resourceId) }
            if (local != null) return scripted(local)
        }
        fun display(document: LyricsDocument) = if (forDownload) document else scripted(document)
        cached(cacheKey)?.let { hit ->
            if (onUpgrade != null) {
                scheduleCachedUpgrade(appContext, cacheKey, snapshot, hit, onUpgrade)
            }
            // ★ 缓存命中这条短路以前直接 return，导致「屏幕上显示的那份文档」没被登记，
            //   菜单投稿只好重新 load()，于是拿到的是 provider 的逐行版而不是 AMLL 逐字版。
            val shown = display(hit)
            shownDocuments[com.lladlam.melox.playback.PlaybackTrackIdentity.encode(snapshot.resourceId)] = shown
            return shown
        }
        val deferred = synchronized(lock) {
            cache[cacheKey]?.let {
                val shown = display(it)
                shownDocuments[com.lladlam.melox.playback.PlaybackTrackIdentity.encode(snapshot.resourceId)] = shown
                return shown
            }
            inFlight[cacheKey] ?: workerScope.async {
                LyricTimelineProcessor.process(loadDocument(appContext, snapshot, onUpgrade).withoutPlaceholderLyrics()).also { document ->
                    if (document.lines.isNotEmpty() && snapshot.legacyScope ==
                        legacyLyricsCacheSuffix(appContext, snapshot.resourceId, snapshot.binding)) {
                        remember(cacheKey, document)
                    }
                }
            }.also { created ->
                inFlight[cacheKey] = created
                created.invokeOnCompletion {
                    synchronized(lock) {
                        if (inFlight[cacheKey] === created) inFlight.remove(cacheKey)
                    }
                }
            }
        }
        val document = withTimeoutOrNull(TotalLoadTimeoutMs) { deferred.await() } ?: run {
            deferred.cancel()
            synchronized(lock) {
                if (inFlight[cacheKey] === deferred) inFlight.remove(cacheKey)
            }
            Log.w("MeloXLyricsAuto", "Lyrics load timed out for $cacheKey")
            throw java.io.IOException("歌词加载超时")
        }
        if (document.lines.isEmpty() && onUpgrade != null &&
            MeloXSettingsPreferences.boolean(appContext, "lyrics_recognition_fallback", false)
        ) {
            scheduleRecognitionFallback(appContext, cacheKey, snapshot, onUpgrade)
        }
        if (onUpgrade != null) {
            val trackKey = "${snapshot.resourceId.sourceId.value}:${snapshot.resourceId.value}"
            // A timeline generated on an earlier visit is reused with no model
            // work at all; generation only starts when nothing is stored.
            val stored = runCatching {
                AutoSyncCoordinator.applyStored(appContext, document, trackKey)
            }.getOrNull()
            val amllJob = scheduleWordTimingUpgrade(appContext, cacheKey, snapshot, stored ?: document, onUpgrade)
            if (stored != null) {
                remember(cacheKey, stored)
            } else {
                scheduleAutoSyncUpgrade(appContext, cacheKey, trackKey, document, amllJob, onUpgrade)
            }
            val upgraded = scripted(stored ?: document)
            shownDocuments[com.lladlam.melox.playback.PlaybackTrackIdentity.encode(snapshot.resourceId)] = upgraded
            if (!forDownload) {
                // 共享库走「异步升级」：provider 的结果先显示，云端命中后再原地替换，
                // 任何一次查询失败/超时都不会拖慢首屏。
                scheduleSharedUpgrade(appContext, cacheKey, snapshot, stored ?: document, onUpgrade)
                uploadSharedLyrics(appContext, snapshot, upgraded)
            }
            return upgraded
        }
        val finalDocument = display(document)
        shownDocuments[com.lladlam.melox.playback.PlaybackTrackIdentity.encode(snapshot.resourceId)] = finalDocument
        if (!forDownload) uploadSharedLyrics(appContext, snapshot, finalDocument)
        return finalDocument
    }

    /** 把本次解析到的高质量逐字歌词匿名投稿到共享库（云控允许时才真的发）。 */
    private fun uploadSharedLyrics(appContext: Context, snapshot: LyricTrackSnapshot, document: LyricsDocument) {
        if (document.lines.isEmpty()) return
        if (document.source == LyricSource.Shared) return
        workerScope.launch {
            runCatching {
                MeloXSharedLyrics.upload(
                    context = appContext,
                    title = snapshot.title,
                    artist = snapshot.artist,
                    album = snapshot.album,
                    durationMs = snapshot.durationMs,
                    platform = snapshot.resourceId.sourceId.value,
                    songId = snapshot.resourceId.value,
                    document = document,
                )
            }
        }
    }

    /**
     * Generates a real word-level timeline locally when the provider only gave
     * line timing, then hands it to [onUpgrade] exactly like the AMLL path.
     *
     * Authored AMLL timing always wins: this waits for [amllJob] first and
     * re-checks the cache, so a successful AMLL upgrade always suppresses
     * generation. Every failure (no model, no cached audio, infeasible
     * alignment) simply leaves the line-timed document on screen.
     */
    /**
     * Last-resort lyrics lookup: when every provider/search returned nothing,
     * sample two random 3-second windows while the track is playing, run the
     * NetEase fingerprint recognizer, then use the recognized NetEase id to
     * fetch lyrics. This is intentionally asynchronous: the empty lyric page
     * is shown immediately, and [onUpgrade] supplies the result when ready.
     */
    private suspend fun scheduleRecognitionFallback(
        appContext: Context,
        cacheKey: String,
        snapshot: LyricTrackSnapshot,
        onUpgrade: (LyricsDocument) -> Unit,
    ) {
        val trackKey = "${snapshot.resourceId.sourceId.value}:${snapshot.resourceId.value}"
        synchronized(lock) {
            if (!recognitionInFlight.add(trackKey)) return
        }
        workerScope.launch {
            var tempFile: File? = null
            try {
                val stored = LyricRecognitionStore.read(appContext, snapshot.resourceId)
                val storedDurationMismatch = stored != null &&
                    stored.durationMs > 0L &&
                    snapshot.durationMs > 0L &&
                    abs(stored.durationMs - snapshot.durationMs) >
                        maxOf(30_000L, snapshot.durationMs / 5L)
                if (stored != null && autoSyncIsCurrent(trackKey)) {
                    Log.i(
                        "MeloXLyricsRecognition",
                        "persisted id=${stored.neteaseId} name=${stored.title} artist=${stored.artists} " +
                            "duration=${stored.durationMs} audio=${snapshot.durationMs} mismatch=$storedDurationMismatch",
                    )
                    val storedDocument = if (storedDurationMismatch) null else resolveRecognizedLyrics(
                        appContext,
                        stored.toSearchSong(),
                        snapshot,
                    )
                    if (storedDocument != null) {
                        val processed = LyricTimelineProcessor.process(storedDocument)
                            .withoutPlaceholderLyrics()
                            .copy(recognitionFallback = true)
                        if (processed.lines.size > 2) {
                            remember(cacheKey, processed)
                            Log.i(
                                "MeloXLyricsRecognition",
                                "applied persisted lyrics lines=${processed.lines.size}",
                            )
                            withContext(Dispatchers.Main.immediate) { onUpgrade(scripted(processed)) }
                            return@launch
                        }
                    }
                }
                val prepared = prepareRecognitionAudio(appContext, snapshot)
                    ?: return@launch
                val uri = prepared.uri
                tempFile = prepared.file
                val audioDurationMs = prepared.durationMs.coerceAtLeast(snapshot.durationMs)
                Log.i("MeloXLyricsRecognition", "decoded audio duration=${audioDurationMs}ms")
                val client = SongRecognitionClient(appContext)
                val recognized = mutableListOf<SearchSong>()
                try {
                    // Two independent random 3-second windows from the actual
                    // audio file. Nothing is recorded through the microphone.
                    repeat(2) { attempt ->
                        if (autoSyncIsCurrent(trackKey).not()) return@launch
                        val maxStart = (audioDurationMs - 3_000L).coerceAtLeast(0L)
                        val start = if (maxStart > 0L) Random.nextLong(0L, maxStart + 1L) else 0L
                        Log.i(
                            "MeloXLyricsRecognition",
                            "segment ${attempt + 1} start=${start}ms duration=3000ms",
                        )
                        val threeSecond = runCatching {
                            client.recognizeLocalAt(uri, audioDurationMs, start, seconds = 3)
                        }
                            .onFailure { Log.w("MeloXLyricsRecognition", "segment ${attempt + 1} 3s failed: ${it.message}") }
                            .getOrDefault(emptyList())
                        Log.i(
                            "MeloXLyricsRecognition",
                            "segment ${attempt + 1} 3s results=${threeSecond.size} " +
                                threeSecond.joinToString { "${it.song.name}/${it.song.id}" },
                        )
                        if (threeSecond.isNotEmpty()) {
                            threeSecond.mapTo(recognized) { it.song }
                        } else {
                            // Covers/remixes often need more than a 3-second
                            // fingerprint. Retry the same window with 9 seconds.
                            val nineStart = start.coerceAtMost((snapshot.durationMs - 9_000L).coerceAtLeast(0L))
                            val nineSecond = runCatching {
                                client.recognizeLocalAt(uri, snapshot.durationMs, nineStart, seconds = 9)
                            }
                                .onFailure { Log.w("MeloXLyricsRecognition", "segment ${attempt + 1} 9s failed: ${it.message}") }
                                .getOrDefault(emptyList())
                            Log.i(
                                "MeloXLyricsRecognition",
                                "segment ${attempt + 1} 9s fallback results=${nineSecond.size} " +
                                    nineSecond.joinToString { "${it.song.name}/${it.song.id}" },
                            )
                            nineSecond.mapTo(recognized) { it.song }
                        }
                    }
                } finally {
                    client.close()
                }
                val song = recognized
                    .groupingBy { it.id }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key
                    ?.let { id -> recognized.firstOrNull { it.id == id } }
                    ?: return@launch
                Log.i(
                    "MeloXLyricsRecognition",
                    "recognized id=${song.id} name=${song.name} artist=${song.artists}",
                )
                LyricRecognitionStore.write(
                    appContext,
                    snapshot.resourceId,
                    RecognizedLyricTrack(
                        neteaseId = song.id,
                        title = song.name,
                        artists = song.artists,
                        album = song.album,
                        artworkUrl = song.artworkUrl,
                        durationMs = song.durationMs,
                    ),
                )
                val document = resolveRecognizedLyrics(appContext, song, snapshot)
                    ?: return@launch
                val processed = LyricTimelineProcessor.process(document)
                    .withoutPlaceholderLyrics()
                    .copy(recognitionFallback = true)
                if (processed.lines.isEmpty()) return@launch
                if (autoSyncIsCurrent(trackKey).not()) return@launch
                remember(cacheKey, processed)
                Log.i(
                    "MeloXLyricsRecognition",
                    "applied recognized lyrics lines=${processed.lines.size}",
                )
                withContext(Dispatchers.Main.immediate) { onUpgrade(scripted(processed)) }
            } finally {
                tempFile?.delete()
                synchronized(lock) { recognitionInFlight.remove(trackKey) }
            }
        }
    }

    private suspend fun autoSyncIsCurrent(trackKey: String): Boolean =
        com.lladlam.melox.core.autosync.AutoSyncPlaybackBridge.isCurrentTrack?.invoke(trackKey) != false

    /**
     * Local tracks are already files. Streaming tracks are resolved through the
     * active provider and downloaded once to a temporary cache file so both
     * random segments come from the exact same audio.
     */
    private data class PreparedRecognitionAudio(
        val uri: Uri,
        val file: File?,
        val durationMs: Long,
    )

    private suspend fun prepareRecognitionAudio(
        appContext: Context,
        snapshot: LyricTrackSnapshot,
    ): PreparedRecognitionAudio? {
        if (isLocalSource(snapshot.resourceId.sourceId)) {
            val record = LocalMusicRepository(appContext).track(snapshot.resourceId.value) ?: return null
            val uri = Uri.parse(record.contentUri)
            return PreparedRecognitionAudio(
                uri = uri,
                file = null,
                durationMs = mediaDurationMs(appContext, uri).takeIf { it > 0L } ?: record.durationMs,
            )
        }
        val provider = MeloXMusicProviders.create(appContext)[snapshot.resourceId.sourceId]
            as? PlaybackCapability ?: return null
        val track = MusicTrack(
            id = snapshot.resourceId,
            title = snapshot.title,
            artists = listOf(MusicArtistRef(name = snapshot.artist.ifBlank { "未知歌手" })),
            album = snapshot.album.takeIf(String::isNotBlank)?.let { MusicAlbumRef(name = it, artworkUrl = snapshot.artworkUrl) },
            artworkUrl = snapshot.artworkUrl,
            durationMs = snapshot.durationMs.takeIf { it > 0L },
        )
        val resolution = runCatching {
            provider.resolvePlayback(track, AudioQualityTier.Standard)
        }.getOrNull() ?: return null
        val url = when (resolution) {
            is PlaybackResolution.Playable -> resolution.url to resolution.requestHeaders
            is PlaybackResolution.Preview -> resolution.url to emptyMap()
            else -> return null
        }
        val file = File.createTempFile("melox-lyric-recognition-", ".audio", appContext.cacheDir)
        val request = Request.Builder().url(url.first).apply {
            url.second.forEach { (name, value) -> header(name, value) }
        }.get().build()
        val downloaded = runCatching {
            com.lladlam.melox.core.network.MeloXHttpClient.shared.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("audio HTTP ${response.code}")
                val body = response.body ?: error("audio response body empty")
                body.byteStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
                }
            }
            file
        }.onFailure {
            file.delete()
            Log.w("MeloXLyricsRecognition", "audio download failed: ${it.message}")
        }.getOrNull() ?: return null
        val uri = Uri.fromFile(downloaded)
        Log.i("MeloXLyricsRecognition", "audio file=${downloaded.length()} bytes")
        return PreparedRecognitionAudio(
            uri = uri,
            file = downloaded,
            durationMs = mediaDurationMs(appContext, uri).takeIf { it > 0L } ?: snapshot.durationMs,
        )
    }

    private fun mediaDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private suspend fun resolveRecognizedLyrics(
        appContext: Context,
        song: SearchSong,
        snapshot: LyricTrackSnapshot,
    ): LyricsDocument? {
        val registry = MeloXMusicProviders.create(appContext)
        val amllDocument = runCatching {
            AmlldbLyricsClient().lyrics(song.id, snapshot.preference)
        }.onFailure {
            Log.w("MeloXLyricsRecognition", "AMLL lookup failed: ${it.message}")
        }.getOrNull()?.takeIf { it.lines.isNotEmpty() }
        val qqDocument = runCatching {
            val qq = resolveCatalogProvider(registry, MusicSource.QQMusic) ?: return@runCatching null
            val search = qq as? SearchCapability
            val lyrics = qq as? LyricsCapability
            if (search == null || lyrics == null) return@runCatching null
            val query = listOf(song.name, song.artists)
                .filter(String::isNotBlank)
                .joinToString(" ")
            val requestedTitle = BilibiliLyricAlignment.normalize(song.name)
            val requestedArtist = BilibiliLyricAlignment.normalize(song.artists)
            val matches = search.searchSongs(query, 1, 12).items
            val track = matches.firstOrNull { candidate ->
                val title = BilibiliLyricAlignment.normalize(candidate.title)
                val artist = BilibiliLyricAlignment.normalize(candidate.artistText)
                requestedTitle.isNotBlank() &&
                    (title.contains(requestedTitle) || requestedTitle.contains(title)) &&
                    (requestedArtist.isBlank() ||
                        artist.contains(requestedArtist) ||
                        requestedArtist.contains(artist))
            } ?: matches.firstOrNull { candidate ->
                BilibiliLyricAlignment.normalize(candidate.title).contains(requestedTitle)
            }
            Log.i(
                "MeloXLyricsRecognition",
                "QQ query=$query matches=${matches.size} selected=${track?.title}",
            )
            track?.let { lyrics.lyrics(it).takeIf { doc -> doc.lines.isNotEmpty() } }
        }.onFailure {
            Log.w("MeloXLyricsRecognition", "QQ lookup failed: ${it.message}")
        }.getOrNull()
        val neteaseDocument = runCatching {
            val provider = resolveCatalogProvider(registry, MusicSource.Netease) ?: return@runCatching null
            val track = song.asNeteaseTrack().let { t -> t.copy(id = MusicResourceId(provider.sourceId, t.id.value)) }
            (provider as? LyricsCapability)?.lyrics(track)
        }.onFailure {
            Log.w("MeloXLyricsRecognition", "NetEase lookup failed: ${it.message}")
        }.getOrNull()?.takeIf { it.lines.isNotEmpty() }
        val selectedDocument = selectAutomaticLyrics(
            listOfNotNull(
                amllDocument?.let { AutoLyricCandidate(0, it) },
                qqDocument?.let { AutoLyricCandidate(1, it) },
                neteaseDocument?.let { AutoLyricCandidate(2, it) },
            ),
        ) ?: return null
        Log.i(
            "MeloXLyricsRecognition",
            "sources amll=${amllDocument?.lines?.size ?: 0} " +
                "qq=${qqDocument?.lines?.size ?: 0} " +
                "netease=${neteaseDocument?.lines?.size ?: 0} " +
                "selected=${selectedDocument.source.name}",
        )
        return selectedDocument
    }

    private fun SearchSong.asNeteaseTrack(): MusicTrack = MusicTrack(
        id = MusicResourceId(MusicSource.Netease, id.toString()),
        title = name,
        artists = listOf(MusicArtistRef(name = artists)),
        album = album.takeIf(String::isNotBlank)?.let { MusicAlbumRef(name = it, artworkUrl = artworkUrl) },
        artworkUrl = artworkUrl,
        durationMs = durationMs.takeIf { it > 0L },
    )

    private fun scheduleAutoSyncUpgrade(
        appContext: Context,
        cacheKey: String,
        trackKey: String,
        document: LyricsDocument,
        amllJob: Job?,
        onUpgrade: (LyricsDocument) -> Unit,
    ) {
        if (!MeloXSettingsRuntime.autoSyncWordLyricsEnabled) return
        if (document.lines.isEmpty() || hasWordTiming(document)) return
        workerScope.launch {
            amllJob?.join()
            if (!MeloXSettingsRuntime.autoSyncWordLyricsEnabled) return@launch
            // AMLL may have won the race while we waited.
            if (hasWordTiming(cached(cacheKey) ?: document)) return@launch
            val upgraded = runCatching {
                AutoSyncCoordinator.generate(appContext, document, trackKey)
            }.onFailure { Log.w("MeloXLyricsAuto", "autoSync failed for $trackKey", it) }
                .getOrNull() ?: return@launch
            // An authored upgrade or a song change may have arrived during inference.
            if (hasWordTiming(cached(cacheKey) ?: document)) return@launch
            if (com.lladlam.melox.core.autosync.AutoSyncPlaybackBridge.isCurrentTrack?.invoke(trackKey) == false) return@launch
            remember(cacheKey, upgraded)
            Log.d(
                "MeloXLyricsAuto",
                "autoSync applied lines=${upgraded.lines.size} " +
                    "wordLines=${upgraded.lines.count { it.syllables.isNotEmpty() }}",
            )
            withContext(Dispatchers.Main.immediate) { onUpgrade(scripted(upgraded)) }
        }
    }

    /**
     * AutoSync pass for a document that is already in memory.
     *
     * A stored timeline is handed to [onUpgrade] immediately; otherwise
     * generation is started (after the AMLL chase, which always wins). A
     * document that already carries word timing is left untouched.
     */
    /** Preloading only caches the fast document; the first real screen still chases AMLL. */
    private fun scheduleCachedUpgrade(
        appContext: Context,
        cacheKey: String,
        snapshot: LyricTrackSnapshot,
        document: LyricsDocument,
        onUpgrade: (LyricsDocument) -> Unit,
    ) {
        val trackKey = "${snapshot.resourceId.sourceId.value}:${snapshot.resourceId.value}"
        val stored = runCatching { AutoSyncCoordinator.applyStored(appContext, document, trackKey) }.getOrNull()
        if (stored != null) {
            remember(cacheKey, stored)
            workerScope.launch {
                withContext(Dispatchers.Main.immediate) { onUpgrade(scripted(stored)) }
            }
            return
        }
        val amllJob = scheduleWordTimingUpgrade(appContext, cacheKey, snapshot, document, onUpgrade)
        scheduleAutoSyncUpgrade(appContext, cacheKey, trackKey, document, amllJob, onUpgrade)
        // A cached document may be line-timed simply because the first fetch
        // arrived before QQ QRC did. Re-resolve once in the background so the
        // word-by-word timeline can still replace it.
        if (!hasWordTiming(document) && snapshot.automaticSelection) {
            workerScope.launch {
                runCatching { loadAutomatic(appContext, snapshot, onUpgrade) }
                    .onFailure { Log.d("MeloXLyricsAuto", "cached word-timing chase failed: ${it.message}") }
            }
        }
    }

    private fun scheduleAutoSyncIfNeeded(
        appContext: Context,
        cacheKey: String,
        trackKey: String,
        document: LyricsDocument,
        onUpgrade: (LyricsDocument) -> Unit,
    ) {
        if (document.lines.isEmpty() || hasWordTiming(document)) return
        val stored = runCatching {
            AutoSyncCoordinator.applyStored(appContext, document, trackKey)
        }.getOrNull()
        if (stored != null) {
            remember(cacheKey, stored)
            workerScope.launch {
                withContext(Dispatchers.Main.immediate) { onUpgrade(scripted(stored)) }
            }
            return
        }
        scheduleAutoSyncUpgrade(appContext, cacheKey, trackKey, document, null, onUpgrade)
    }

    /**
     * Chases an authored word-timed AMLL document in the background when the
     * fast path settled for a line-timed one. On success the better document is
     * cached for the track and handed to [onUpgrade] on the main thread so UI
     * state can be updated directly. Every guard lives inside the coroutine so
     * a cancelled or mismatched upgrade simply does nothing.
     */
    private fun scheduleWordTimingUpgrade(
        appContext: Context,
        cacheKey: String,
        snapshot: LyricTrackSnapshot,
        current: LyricsDocument,
        onUpgrade: (LyricsDocument) -> Unit,
    ): Job? {
        // Nothing to chase when the on-screen document already comes from AMLL
        // (it is the target), when the track has no lyrics at all, or when
        // automatic selection is off (an explicit choice is final). A
        // non-AMLL word-timed document is still worth upgrading: authored AMLL
        // timing is generally more precise than provider word timing.
        if (current.lines.isEmpty() ||
            current.source == LyricSource.AmlL ||
            !snapshot.automaticSelection
        ) {
            return null
        }
        return workerScope.launch {
            val upgraded = runCatching {
                withTimeoutOrNull(AmllUpgradeTimeoutMs) {
                    loadMatchedSource(appContext, snapshot, LyricAutoSource.AmlL)
                }
            }.getOrNull()?.takeIf { resolved ->
                resolved.document.lines.isNotEmpty() && hasWordTiming(resolved.document)
            } ?: return@launch

            if (!isUpgradeCompatible(current, upgraded.document)) {
                Log.d(
                    "MeloXLyricsAuto",
                    "amllUpgrade discarded lines=${upgraded.document.lines.size} " +
                        "currentLines=${current.lines.size}",
                )
                return@launch
            }

            val withTranslations = LyricTranslationPolicy.mergeAvailableTranslations(
                upgraded.document, current, snapshot.preference,
            )
            val processed = LyricTimelineProcessor.process(withTranslations)
            remember(cacheKey, processed)
            Log.d(
                "MeloXLyricsAuto",
                "amllUpgrade applied lines=${processed.lines.size} " +
                    "wordLines=${processed.lines.count { it.syllables.isNotEmpty() }}",
            )
            withContext(Dispatchers.Main.immediate) { onUpgrade(scripted(processed)) }
        }
    }

    /**
     * 共享库的「异步升级」：不阻塞首屏，命中且质量更高时替换屏幕上的歌词。
     * 只有自动匹配才参与（用户手动绑定的源是最终选择）。
     */
    private fun scheduleSharedUpgrade(
        appContext: Context,
        cacheKey: String,
        snapshot: LyricTrackSnapshot,
        current: LyricsDocument,
        onUpgrade: (LyricsDocument) -> Unit,
    ): Job? {
        if (!snapshot.automaticSelection || snapshot.durationMs <= 0L) return null
        if (current.source == LyricSource.Shared) return null
        return workerScope.launch {
            val cloud = runCatching {
                MeloXSharedLyrics.lookup(
                    context = appContext,
                    title = snapshot.title,
                    artist = snapshot.artist,
                    durationMs = snapshot.durationMs,
                    platform = snapshot.resourceId.sourceId.value,
                    songId = snapshot.resourceId.value,
                )
            }.getOrNull()?.takeIf { it.lines.isNotEmpty() } ?: return@launch

            val latest = cached(cacheKey) ?: current
            if (latest.source == LyricSource.Shared) return@launch
            if (!isUpgradeCompatible(latest, cloud)) {
                Log.d("MeloXSharedLyrics", "shared upgrade discarded lines=${cloud.lines.size} currentLines=${latest.lines.size}")
                return@launch
            }
            // 「优先使用共享逐字」开启时，只要云端有这首歌就用它（除非本地已经是共享库版本）；
            // 关闭时维持原策略：只有质量更高才替换。
            val preferCloud = runCatching {
                MeloXSettingsPreferences.boolean(appContext, "shared_lyrics_prefer_cloud", false)
            }.getOrDefault(false)
            if (!preferCloud && latest.lines.isNotEmpty() && lyricQualityScore(cloud) <= lyricQualityScore(latest)) {
                Log.d("MeloXSharedLyrics", "shared upgrade not better, keep current")
                return@launch
            }
            val merged = LyricTranslationPolicy.mergeAvailableTranslations(cloud, latest, snapshot.preference)
            val processed = LyricTimelineProcessor.process(merged)
            remember(cacheKey, processed)
            Log.d("MeloXSharedLyrics", "shared upgrade applied lines=${processed.lines.size}")
            withContext(Dispatchers.Main.immediate) { onUpgrade(scripted(processed)) }
        }
    }

    /**
     * Rejects an upgrade that looks like a different song. Line counts are the
     * cheapest stable signal: a ratio beyond [AmllUpgradeMinLineRatio] is
     * treated as a bad match rather than a legitimate timing upgrade.
     */
    private fun isUpgradeCompatible(current: LyricsDocument, upgraded: LyricsDocument): Boolean {
        if (current.lines.isEmpty()) return true
        val ratio = upgraded.lines.size.toDouble() / current.lines.size.toDouble()
        return ratio >= AmllUpgradeMinLineRatio && ratio <= (1.0 / AmllUpgradeMinLineRatio)
    }
    private fun scripted(document: LyricsDocument): LyricsDocument =
        applyLyricTranslationPreference(document, requestedLyricPreference())

    private suspend fun loadDocument(
        appContext: Context,
        snapshot: LyricTrackSnapshot,
        onUpgrade: ((LyricsDocument) -> Unit)? = null,
    ): LyricsDocument {
        if (isBilibiliSource(snapshot.resourceId.sourceId)) {
            val policy = bilibiliLyricLoadPolicy(
                automaticSelection = snapshot.automaticSelection,
                alignmentEnabled = snapshot.bilibiliAlignment,
                durationMs = snapshot.durationMs,
            )
            if (policy.loadMatchedLyrics) return loadBilibiliMatched(appContext, snapshot)
            if (snapshot.automaticSelection) return LyricsDocument(emptyList())
        }
        if (snapshot.automaticSelection) {
            snapshot.binding?.let { binding ->
                val bound = loadBinding(appContext, binding, snapshot.preference).withoutPlaceholderLyrics()
                // Bindings created by the former source-first algorithm may
                // point at line-timed NetEase lyrics. Do not let such a stale
                // binding suppress a newly available QRC/YRC word timeline.
                if (hasWordTiming(bound)) return bound
            }
            return loadAutomatic(appContext, snapshot, onUpgrade)
        }
        return loadCurrentProvider(appContext, snapshot)
    }

    private suspend fun loadBilibiliMatched(
        appContext: Context,
        snapshot: LyricTrackSnapshot,
    ): LyricsDocument = coroutineScope {
        if (snapshot.durationMs <= 0L) return@coroutineScope LyricsDocument(emptyList())
        val titleCandidates = BilibiliLyricAlignment.extractTitleCandidates(snapshot.title, snapshot.artist)
        Log.i(
            "MeloXBilibiliLyrics",
            "start id=${snapshot.resourceId.value} duration=${snapshot.durationMs} " +
                "candidates=${titleCandidates.joinToString(" | ") { candidate ->
                    candidate.title + candidate.artist?.let { " / $it" }.orEmpty()
                }}",
        )
        if (titleCandidates.isEmpty()) return@coroutineScope LyricsDocument(emptyList())
        val focusedCandidates = titleCandidates.take(3)
        val registry = MeloXMusicProviders.create(appContext)
        val neteaseProvider = resolveCatalogProvider(registry, MusicSource.Netease)
        val qqProvider = resolveCatalogProvider(registry, MusicSource.QQMusic)
        val neteaseSearch = neteaseProvider as? SearchCapability
        val neteaseLyrics = neteaseProvider as? LyricsCapability
        val qqSearch = qqProvider as? SearchCapability
        val qqLyrics = qqProvider as? LyricsCapability
        if ((neteaseSearch == null || neteaseLyrics == null) && (qqSearch == null || qqLyrics == null)) {
            return@coroutineScope LyricsDocument(emptyList())
        }

        val qqResult = async {
            if (qqSearch == null || qqLyrics == null) return@async null
            val track = findBilibiliLyricCatalogTrack(qqSearch, focusedCandidates) ?: return@async null
            runCatching { qqLyrics.lyrics(track) }
                .onFailure { Log.w("MeloXBilibiliLyrics", "QQ primary lyric request failed: ${it.message}") }
                .getOrNull()?.takeIf { it.lines.isNotEmpty() }
                ?.let { BilibiliLyricSourceResult("qq", it, track) }
        }
        val neteaseTrackResult = async {
            if (neteaseSearch == null) return@async null
            findBilibiliLyricCatalogTrack(neteaseSearch, focusedCandidates)
        }
        val neteasePrimaryResult = async {
            if (neteaseLyrics == null) return@async null
            val track = neteaseTrackResult.await() ?: return@async null
            runCatching { neteaseLyrics.lyrics(track) }
                .onFailure { Log.w("MeloXBilibiliLyrics", "NetEase primary lyric failed: ${it.message}") }
                .getOrNull()?.takeIf { it.lines.isNotEmpty() }
                ?.let { BilibiliLyricSourceResult("netease", it, track) }
        }
        val amllResult = async {
            val track = neteaseTrackResult.await() ?: return@async null
            val id = track.id.value.toLongOrNull() ?: return@async null
            runCatching { AmlldbLyricsClient().lyrics(id, snapshot.preference) }
                .onFailure { Log.w("MeloXBilibiliLyrics", "AMLL primary lyric failed: ${it.message}") }
                .getOrNull()?.takeIf { it.lines.isNotEmpty() }
                ?.let { BilibiliLyricSourceResult("amll", it, track) }
        }
        val qq = withTimeoutOrNull(BilibiliSourceTimeoutMs) { qqResult.await() }
        val amll = withTimeoutOrNull(BilibiliSourceTimeoutMs) { amllResult.await() }
        val neteasePrimary = withTimeoutOrNull(BilibiliSourceTimeoutMs) { neteasePrimaryResult.await() }
        val primaryResults = listOfNotNull(amll, qq, neteasePrimary)
        val primaryDocument = selectAutomaticLyrics(
            primaryResults.mapIndexed { priority, result -> AutoLyricCandidate(priority, result.document) },
        )
        val primary = primaryResults.firstOrNull { it.document === primaryDocument || it.document == primaryDocument }
        Log.i(
            "MeloXBilibiliLyrics",
            "primary=${primary?.source ?: "none"} lines=${primary?.document?.lines?.size ?: 0}",
        )
        if (primary == null || primary.document.lines.size <= 1) {
            return@coroutineScope primary?.document ?: LyricsDocument(emptyList())
        }
        val primaryDuration = BilibiliLyricAlignment.effectiveDuration(primary.document)
        val primaryMismatch = primaryDuration != null &&
            BilibiliLyricAlignment.audioClearlyMismatches(snapshot.durationMs, primaryDuration.durationMs)
        Log.i(
            "MeloXBilibiliLyrics",
            "primaryDuration=${primaryDuration?.durationMs} confidence=${primaryDuration?.confidence} " +
                "audio=${snapshot.durationMs} mismatch=$primaryMismatch",
        )
        if (primaryDuration != null &&
            !primaryMismatch
        ) return@coroutineScope primary.document

        // Once AMLL/QQ proves the audio duration is wrong, use the standardized
        // catalog identity for one NetEase match. Only now is NetEase lyric data
        // enabled, and all three timelines are compared before any association.
        val identityTrack = qq?.catalogTrack ?: primary.catalogTrack
        val canonicalCandidate = BilibiliTitleCandidate(
            title = identityTrack.title,
            artist = identityTrack.artistText.takeUnless { it == "未知歌手" },
        )
        val initiallyMatchedNetease = neteaseTrackResult.await()
        val neteaseTrack = initiallyMatchedNetease
            ?.takeIf { BilibiliLyricAlignment.isSafeCatalogMatch(it, canonicalCandidate) }
            ?: neteaseSearch?.let { findBilibiliLyricCatalogTrack(it, listOf(canonicalCandidate)) }
        val neteaseResult = async {
            if (neteaseLyrics == null) return@async null
            val track = neteaseTrack ?: return@async null
            runCatching { neteaseLyrics.lyrics(track) }
                .onFailure { Log.w("MeloXBilibiliLyrics", "NetEase verification lyric failed: ${it.message}") }
                .getOrNull()?.takeIf { it.lines.isNotEmpty() }
                ?.let { BilibiliLyricSourceResult("netease", it, track) }
        }
        val verificationAmllResult = async {
            val track = neteaseTrack ?: return@async null
            val id = track.id.value.toLongOrNull() ?: return@async null
            runCatching { AmlldbLyricsClient().lyrics(id, snapshot.preference) }
                .onFailure { Log.w("MeloXBilibiliLyrics", "AMLL verification lyric failed: ${it.message}") }
                .getOrNull()?.takeIf { it.lines.isNotEmpty() }
                ?.let { BilibiliLyricSourceResult("amll", it, track) }
        }
        val netease = neteaseResult.await()
        val verificationAmll = amll ?: verificationAmllResult.await()
        val results = listOfNotNull(
            verificationAmll,
            qq,
            netease,
        ).distinctBy(BilibiliLyricSourceResult::source)
        val selectedLyrics = selectAutomaticLyrics(
            results.ifEmpty { listOf(primary) }
                .mapIndexed { priority, result -> AutoLyricCandidate(priority, result.document) },
        ) ?: LyricsDocument(emptyList())
        val consensusDuration = BilibiliLyricAlignment.consensus(results)
        Log.i(
            "MeloXBilibiliLyrics",
            "verification=${results.joinToString { result ->
                val duration = BilibiliLyricAlignment.effectiveDuration(result.document)
                "${result.source}:${duration?.durationMs ?: "none"}:${duration?.confidence ?: "none"}"
            }} consensus=$consensusDuration " +
                "audio=${snapshot.durationMs} selectedLines=${selectedLyrics.lines.size}",
        )
        if (consensusDuration != null &&
            bilibiliLyricLoadPolicy(
                snapshot.automaticSelection,
                snapshot.bilibiliAlignment,
                snapshot.durationMs,
            ).saveReplacementAssociation &&
            BilibiliLyricAlignment.audioClearlyMismatches(snapshot.durationMs, consensusDuration)
        ) {
            val original = BilibiliProvider.parseIdentity(snapshot.resourceId.value)
            val canonical = canonicalCandidate
            val bilibiliProvider = registry[snapshot.resourceId.sourceId]
            if (original != null && bilibiliProvider != null) {
                val query = listOf(canonical.title, canonical.artist).filterNotNull().filter(String::isNotBlank).joinToString(" ")
                val candidates = runCatching {
                    (bilibiliProvider as? BilibiliProvider)?.searchReplacementCandidates(query, 20)
                        ?: (bilibiliProvider as? SearchCapability)?.searchSongs(query, 1, 20)?.items
                        ?: emptyList()
                }.getOrDefault(emptyList())
                BilibiliLyricAlignment.selectReplacement(
                    candidates = candidates,
                    originalIdentity = snapshot.resourceId.value,
                    title = canonical.title,
                    artist = canonical.artist,
                    consensusDurationMs = consensusDuration,
                )?.track?.let { replacement ->
                    BilibiliProvider.parseIdentity(replacement.id.value)?.let { physical ->
                        val changed = BilibiliPlaybackAssociationStore.writeIfChanged(
                            appContext,
                            BilibiliPlaybackAssociation(
                                originalBvid = original.first,
                                originalCid = original.second,
                                replacementBvid = physical.first,
                                replacementCid = physical.second,
                                title = canonical.title,
                                consensusDurationMs = consensusDuration,
                                replacementCatalogDurationMs = replacement.durationMs,
                            ),
                        )
                        if (changed) {
                            Log.i(
                                "MeloXBilibiliLyrics",
                                "Saved replacement association for ${snapshot.resourceId.value}; it will apply on the next source open",
                            )
                        }
                    }
                }
            }
        }
        selectedLyrics
    }

    private suspend fun findBilibiliLyricCatalogTrack(
        search: SearchCapability,
        candidates: List<com.lladlam.melox.core.provider.bilibili.BilibiliTitleCandidate>,
    ): MusicTrack? {
        for (candidate in candidates) {
            val query = listOf(candidate.title, candidate.artist).filterNotNull().filter(String::isNotBlank).joinToString(" ")
            val rawMatches = runCatching { search.searchSongs(query, 1, 12).items }
                .onFailure {
                    Log.w("MeloXBilibiliLyrics", "catalog search failed query=$query error=${it.message}")
                }
                .getOrDefault(emptyList())
            val matches = rawMatches
                .filter { BilibiliLyricAlignment.isSafeCatalogMatch(it, candidate) }
            Log.i(
                "MeloXBilibiliLyrics",
                "catalog query=$query raw=${rawMatches.size} safe=${matches.size} " +
                    "top=${rawMatches.take(3).joinToString(" | ") { it.title }}",
            )
            val best = matches.maxByOrNull { track ->
                val exact = BilibiliLyricAlignment.normalize(track.title) == BilibiliLyricAlignment.normalize(candidate.title)
                (if (exact) 100 else 50) + if (track.artists.isNotEmpty()) 10 else 0
            }
            if (best != null) return best
        }
        return null
    }

    private suspend fun loadAutomatic(
        appContext: Context,
        snapshot: LyricTrackSnapshot,
        onUpgrade: ((LyricsDocument) -> Unit)? = null,
    ): LyricsDocument {
        val orderedSources = automaticLyricSourcesFor(snapshot.resourceId.sourceId)
        // Every source is started together. The current provider still supplies
        // the fast line-timed fallback, but it must not suppress a better
        // word-timed lyric from another provider. AMLL word timing has absolute
        // priority; otherwise word-timed providers beat line-only lyrics.
        //
        // The jobs run on the loader's own scope rather than the caller's: the
        // lyric clients use blocking OkHttp calls that ignore coroutine
        // cancellation, so a structured scope would still wait for the losing
        // sources to finish and defeat the early return.
        val jobs = orderedSources.associateWith { source ->
            workerScope.async { resolveAutomaticSource(appContext, snapshot, source) }
        }
        jobs[LyricAutoSource.Current]?.let { current ->
            val currentResolved = current.await()
            if (currentResolved.document.lines.isNotEmpty()) {
                // If the current source has only line timing, briefly let all
                // cross-source candidates finish so QQ QRC / NetEase YRC can
                // beat it. If it already has word timing, only AMLL can outrank
                // it. Line-timed AMLL never displaces the current document.
                val betterTimed = if (hasWordTiming(currentResolved.document)) {
                    firstWordTimedCandidate(
                        jobs,
                        orderedSources.filter { it == LyricAutoSource.AmlL },
                        windowMs = AmllWordTimingFastWindowMs,
                    )
                } else {
                    firstWordTimedCandidate(
                        jobs,
                        orderedSources.filter { it != LyricAutoSource.Current },
                        windowMs = AmllWordTimingWindowMs,
                    )
                }
                val selectedSource = betterTimed?.first ?: LyricAutoSource.Current
                val selected = betterTimed?.second ?: AutoLyricCandidate(
                    priority = 0,
                    document = currentResolved.document,
                    binding = currentResolved.binding,
                )
                // A line-timed current lyric paints immediately, but a slower
                // source may still deliver the real word-by-word (QRC) timeline.
                // Keep those jobs alive and upgrade in place instead of waiting
                // 2s and then discarding them.
                val canUpgradeLater = onUpgrade != null && !hasWordTiming(selected.document)
                if (canUpgradeLater) {
                    scheduleLateWordTimingUpgrade(appContext, snapshot, jobs, selectedSource, selected.document, onUpgrade!!)
                } else {
                    jobs.forEach { (source, job) ->
                        if (source != selectedSource) job.cancel()
                    }
                }
                Log.i(
                    "MeloXLyricsAuto",
                    "selectedAutomatic source=${selected.document.source} " +
                        "lines=${selected.document.lines.size} " +
                        "wordLines=${selected.document.lines.count { it.syllables.isNotEmpty() }} " +
                        "replacedCurrent=${selected.document != currentResolved.document}",
                )
                return rememberBinding(
                    appContext,
                    snapshot,
                    selected.binding,
                    combineAvailableTranslations(
                        selected = selected.document,
                        jobs = jobs,
                        skipped = selectedSource,
                        preference = snapshot.preference,
                    ),
                )
            }
        }
        val selected = awaitAutomaticLyricCandidates(
            orderedSources
                .filter { it != LyricAutoSource.Current }
                .mapIndexed { index, source ->
                    workerScope.async {
                        val resolved = jobs.getValue(source).await()
                        AutoLyricCandidate(index + 1, resolved.document, resolved.binding)
                    }
                },
        )
        Log.i(
            "MeloXLyricsAuto",
            "selectedPriority=${selected?.priority} lines=${selected?.document?.lines?.size ?: 0} " +
                "wordLines=${selected?.document?.lines?.count { it.syllables.isNotEmpty() } ?: 0}",
        )
        return selected?.let {
            rememberBinding(
                appContext,
                snapshot,
                it.binding,
                combineAvailableTranslations(
                    selected = it.document,
                    jobs = jobs,
                    skipped = null,
                    preference = snapshot.preference,
                ),
            )
        } ?: LyricsDocument(emptyList())
    }

    /**
     * Delivers a word-by-word timeline that arrives after the first (line-timed)
     * lyric was already shown. This is what makes QQ QRC usable: its request does
     * a cross-provider search plus several profile attempts and routinely exceeds
     * the 2 s first-paint window.
     */
    private fun scheduleLateWordTimingUpgrade(
        appContext: Context,
        snapshot: LyricTrackSnapshot,
        jobs: Map<LyricAutoSource, Deferred<ResolvedLyrics>>,
        selectedSource: LyricAutoSource,
        selected: LyricsDocument,
        onUpgrade: (LyricsDocument) -> Unit,
    ) {
        val watchers = jobs.filterKeys { it != selectedSource }.values
        if (watchers.isEmpty()) return
        workerScope.launch {
            val resolved = withTimeoutOrNull(LateWordTimingWindowMs) {
                // They already run in parallel; awaiting in order waits for the
                // slowest one, not the sum.
                watchers.map { job -> runCatching { job.await() }.getOrNull() }
            }.orEmpty()
            val best = selectAutomaticLyricCandidate(
                resolved.mapIndexedNotNull { index, value ->
                    val document = value?.document ?: return@mapIndexedNotNull null
                    if (document.lines.isEmpty() || !hasWordTiming(document)) return@mapIndexedNotNull null
                    AutoLyricCandidate(index, document, value.binding)
                },
            ) ?: return@launch
            if (!hasWordTiming(best.document) || best.document == selected) return@launch
            val withTranslations = LyricTranslationPolicy.mergeAvailableTranslations(
                best.document, selected, snapshot.preference,
            )
            if (snapshot.legacyScope != legacyLyricsCacheSuffix(appContext, snapshot.resourceId, snapshot.binding)) return@launch
            remember(snapshot.cacheKey(), withTranslations)
            Log.i(
                "MeloXLyricsAuto",
                "lateWordTimingUpgrade source=${best.document.source} " +
                    "wordLines=${best.document.lines.count { it.syllables.isNotEmpty() }}",
            )
            withContext(Dispatchers.Main.immediate) { onUpgrade(scripted(withTranslations)) }
        }
    }

    /** Fills eligible gaps from completed candidates while keeping the selected timing. */
    private suspend fun combineAvailableTranslations(
        selected: LyricsDocument,
        jobs: Map<LyricAutoSource, Deferred<ResolvedLyrics>>,
        skipped: LyricAutoSource?,
        preference: MeloXLyricPreference,
    ): LyricsDocument {
        val filtered = LyricTranslationPolicy.filterTranslations(selected, preference)
        fun needsTranslation(line: LyricLine) = LyricTranslationPolicy.needsTranslation(line.text, preference)
        if (filtered.lines.none { it.translation.isNullOrBlank() && needsTranslation(it) }) return filtered

        // Word-timed candidates first, then source priority.
        val ordered = jobs.entries
            .filter { (_, job) -> job.isCompleted }
            .mapNotNull { entry ->
                val document = runCatching { entry.value.await().document }.getOrNull()
                    ?: return@mapNotNull null
                if (document.lines.isEmpty()) return@mapNotNull null
                Triple(entry.key, document, hasWordTiming(document))
            }
            .filterNot { it.first == skipped }
            .sortedWith(compareByDescending<Triple<LyricAutoSource, LyricsDocument, Boolean>> { it.third })

        var merged = filtered
        for ((_, document, _) in ordered) {
            merged = LyricTranslationPolicy.mergeAvailableTranslations(merged, document, preference)
        }
        if (merged != filtered) {
            Log.i("MeloXLyricsAuto", "combined translation lines=${merged.lines.count { !it.translation.isNullOrBlank() }}")
            return merged
        }
        if (ordered.isNotEmpty()) {
            Log.i(
                "MeloXLyricsAuto",
                "translation merge skipped selectedLines=${selected.lines.size} alternatives=${ordered.size}",
            )
        }
        return filtered
    }

    /**
     * Waits up to the fast word-timing window for the requested already-running
     * provider jobs. The jobs complete in any order; selection is made only
     * after the window or all candidates settle, so AMLL can outrank a faster
     * QQ response. Completed results survive a window timeout.
     */
    private suspend fun firstWordTimedCandidate(
        jobs: Map<LyricAutoSource, Deferred<ResolvedLyrics>>,
        sources: List<LyricAutoSource>,
        windowMs: Long = AmllWordTimingWindowMs,
    ): Pair<LyricAutoSource, AutoLyricCandidate>? {
        val candidates = mutableListOf<Pair<LyricAutoSource, AutoLyricCandidate>>()
        val availableSources = sources.filter { jobs[it] != null }
        if (availableSources.isEmpty()) return null
        val topPrioritySource = availableSources.first()
        val completed = Channel<Pair<LyricAutoSource, ResolvedLyrics>>(Channel.UNLIMITED)
        availableSources.forEach { source ->
            workerScope.launch {
                runCatching { jobs.getValue(source).await() }
                    .getOrNull()
                    ?.let { completed.trySend(source to it) }
            }
        }
        try {
            withTimeoutOrNull(windowMs) {
                for (i in 0 until availableSources.size) {
                    val (source, resolved) = completed.receive()
                    if (hasWordTiming(resolved.document)) {
                        candidates += source to AutoLyricCandidate(
                            priority = sources.indexOf(source),
                            document = resolved.document,
                            binding = resolved.binding,
                        )
                        // 最高优先级来源（AMLL）已命中逐字歌词，立刻结束等待不再拖慢首屏。
                        if (source == topPrioritySource) break
                    }
                }
            }
        } finally {
            completed.close()
        }
        val selected = selectAutomaticLyricCandidate(candidates.map { it.second })
            ?: return null
        return candidates.first { it.second == selected }
    }

    private suspend fun resolveAutomaticSource(
        appContext: Context,
        snapshot: LyricTrackSnapshot,
        source: LyricAutoSource,
    ): ResolvedLyrics {
        val startedAt = SystemClock.elapsedRealtime()
        val timeoutMs = when (source) {
            LyricAutoSource.AmlL -> 6_000L
            LyricAutoSource.QQMusic -> 12_000L
            LyricAutoSource.Netease,
            LyricAutoSource.Kugou,
            LyricAutoSource.Current -> 8_000L
        }
        val resolved = runCatching {
            withTimeoutOrNull(timeoutMs) { loadMatchedSource(appContext, snapshot, source) }
        }.getOrNull()?.let { it.copy(document = it.document.withoutPlaceholderLyrics()) }
            ?: ResolvedLyrics(LyricsDocument(emptyList()), null)
        Log.i(
            "MeloXLyricsAuto",
            "track=${snapshot.resourceId.sourceId.value}:${snapshot.resourceId.value} " +
                "source=$source elapsed=${SystemClock.elapsedRealtime() - startedAt}ms " +
                "lines=${resolved.document.lines.size} " +
                "wordLines=${resolved.document.lines.count { it.syllables.isNotEmpty() }} " +
                "translationLines=${resolved.document.lines.count { !it.translation.isNullOrBlank() }} " +
                "timeout=${resolved.document.lines.isEmpty() && SystemClock.elapsedRealtime() - startedAt >= timeoutMs}",
        )
        return resolved
    }

    private fun rememberBinding(
        appContext: Context,
        snapshot: LyricTrackSnapshot,
        binding: LyricBinding?,
        document: LyricsDocument,
    ): LyricsDocument {
        if (MeloXSettingsRuntime.lyricStrongBindingEnabled) {
            binding?.let { LyricBindingStore.write(appContext, snapshot.resourceId, it) }
        }
        return document
    }

    private suspend fun loadMatchedSource(
        appContext: Context,
        snapshot: LyricTrackSnapshot,
        source: LyricAutoSource,
    ): ResolvedLyrics {
        if (source == LyricAutoSource.AmlL) {
            val query = amlldbQuery(appContext, snapshot)
                ?: findMatchedNeteaseTrack(appContext, snapshot)?.id?.value?.toLongOrNull()
                    ?.let(AmlldbLyricQuery::Netease)
                ?: return ResolvedLyrics.Empty
            val document = runCatching { AmlldbLyricsClient().lyrics(query, snapshot.preference) }
                .getOrDefault(LyricsDocument(emptyList()))
            return ResolvedLyrics(
                document,
                document.takeIf { it.lines.isNotEmpty() }?.let {
                    LyricBinding(BoundLyricSource.AmlL, resourceValue = query.bindingValue(), title = snapshot.title, artist = snapshot.artist, durationMs = snapshot.durationMs)
                },
            )
        }
        if (source == LyricAutoSource.Current) {
            val document = loadCurrentProvider(appContext, snapshot)
            return ResolvedLyrics(document, document.takeIf { it.lines.isNotEmpty() }?.let {
                LyricBinding(BoundLyricSource.Provider, snapshot.resourceId.sourceId.builtIn, snapshot.resourceId.value, snapshot.title, snapshot.artist, snapshot.durationMs,
                    providerSourceId = snapshot.resourceId.sourceId)
            })
        }
        val musicSource = when (source) {
            LyricAutoSource.QQMusic -> MusicSource.QQMusic
            LyricAutoSource.Netease -> MusicSource.Netease
            LyricAutoSource.Kugou -> MusicSource.Kugou
            LyricAutoSource.Current -> return ResolvedLyrics.Empty // Handled above, including dynamic sources.
        }
        val registry = MeloXMusicProviders.create(appContext)
        val provider = resolveCatalogProvider(registry, musicSource) ?: return ResolvedLyrics.Empty
        if (provider.sourceId == snapshot.resourceId.sourceId || musicSource == snapshot.resourceId.sourceId.builtIn) {
            val document = loadCurrentProvider(appContext, snapshot)
            return ResolvedLyrics(document, document.takeIf { it.lines.isNotEmpty() }?.let {
                LyricBinding(BoundLyricSource.Provider, snapshot.resourceId.sourceId.builtIn, snapshot.resourceId.value, snapshot.title, snapshot.artist, snapshot.durationMs,
                    providerSourceId = snapshot.resourceId.sourceId)
            })
        }
        val search = provider as? SearchCapability ?: return ResolvedLyrics.Empty
        val lyrics = provider as? LyricsCapability ?: return ResolvedLyrics.Empty
        val queries = buildList {
            val clean = snapshot.title.replace(Regex("[（(].*?[）)]"), "").trim()
            if (clean.isNotBlank()) add(clean)
            add(snapshot.title)
            snapshot.artist.substringBefore(" /").takeIf(String::isNotBlank)?.let { artist ->
                add("$clean $artist".trim())
            }
        }.distinct()
        for (query in queries) {
            val results = runCatching { search.searchSongs(query, 1, 10).items }.getOrDefault(emptyList())
            val match = crossProviderLyricMatches(snapshot, results)
                .maxByOrNull { candidate -> trackMatchScore(snapshot, candidate) }
                ?: continue
            val document = loadLegacyPluginLyrics(appContext, match)
                ?: runCatching { lyrics.lyrics(match) }.getOrNull()
            if (document != null && document.lines.isNotEmpty()) {
                return ResolvedLyrics(
                    document,
                    LyricBinding(BoundLyricSource.Provider, musicSource, match.id.value, match.title, match.artistText, match.durationMs ?: snapshot.durationMs,
                        providerSourceId = provider.sourceId),
                )
            }
        }
        return ResolvedLyrics.Empty
    }

    private suspend fun loadBinding(appContext: Context, binding: LyricBinding, preference: MeloXLyricPreference): LyricsDocument {
        if (binding.source == BoundLyricSource.AmlL) {
            val query = amlldbQuery(binding.resourceValue) ?: return LyricsDocument(emptyList())
            return runCatching { AmlldbLyricsClient().lyrics(query, preference) }
                .getOrDefault(LyricsDocument(emptyList()))
        }
        val providerSource = binding.providerSourceId ?: return LyricsDocument(emptyList())
        val provider = MeloXMusicProviders.create(appContext)[providerSource] ?: return LyricsDocument(emptyList())
        val lyrics = provider as? LyricsCapability ?: return LyricsDocument(emptyList())
        val track = MusicTrack(
            id = MusicResourceId(providerSource, binding.resourceValue),
            title = binding.title,
            artists = binding.artist.split(Regex("\\s*(?:、|/|&|,|;|；)\\s*")).filter(String::isNotBlank).map { MusicArtistRef(name = it) },
            durationMs = binding.durationMs.takeIf { it > 0L },
        )
        loadLegacyPluginLyrics(appContext, track)?.let { return it }
        return runCatching { lyrics.lyrics(track) }.getOrDefault(LyricsDocument(emptyList()))
    }

    private fun amlldbQuery(resourceValue: String): AmlldbLyricQuery? {
        resourceValue.toLongOrNull()?.let { return AmlldbLyricQuery.Netease(it) }
        val separator = resourceValue.indexOf(':')
        if (separator <= 0) return null
        val value = resourceValue.substring(separator + 1).takeIf(String::isNotBlank) ?: return null
        return when (resourceValue.substring(0, separator)) {
            "qq" -> AmlldbLyricQuery.QQ(value)
            "spotify" -> AmlldbLyricQuery.Spotify(value)
            "apple" -> AmlldbLyricQuery.AppleMusic(value)
            else -> null
        }
    }

    private fun amlldbQuery(appContext: Context, snapshot: LyricTrackSnapshot): AmlldbLyricQuery? {
        val id = snapshot.resourceId
        return when {
            id.sourceId.builtIn == MusicSource.Netease || id.sourceId.value == "plugin:org.melox.netease" ->
                id.value.toLongOrNull()?.let(AmlldbLyricQuery::Netease)
            id.sourceId.builtIn == MusicSource.QQMusic || id.sourceId.value == "plugin:org.melox.qqmusic" ->
                id.value.takeIf(String::isNotBlank)?.let(AmlldbLyricQuery::QQ)
            id.sourceId.builtIn == MusicSource.Spotify || id.sourceId.value == "plugin:org.melox.spotify" ->
                id.value.takeIf(String::isNotBlank)?.let(AmlldbLyricQuery::Spotify)
            id.sourceId.builtIn == MusicSource.AppleMusic ->
                id.value.takeIf(String::isNotBlank)?.let(AmlldbLyricQuery::AppleMusic)
            isLocalSource(id.sourceId) -> LocalMusicRepository(appContext).track(id.value)
                ?.recognizedNeteaseId
                ?.let(AmlldbLyricQuery::Netease)
            else -> null
        }
    }

    private suspend fun findMatchedNeteaseTrack(appContext: Context, snapshot: LyricTrackSnapshot): MusicTrack? {
        val provider = resolveCatalogProvider(MeloXMusicProviders.create(appContext), MusicSource.Netease) ?: return null
        val search = provider as? SearchCapability ?: return null
        val queries = listOf(snapshot.title, "${snapshot.title} ${snapshot.artist.substringBefore(" /")}").distinct()
        for (query in queries) {
            val results = runCatching { search.searchSongs(query, 1, 10).items }.getOrDefault(emptyList())
            val match = crossProviderLyricMatches(snapshot, results)
                .maxByOrNull { trackMatchScore(snapshot, it) }
            if (match != null) return match
        }
        return null
    }

    /**
     * Provider APIs occasionally report a different duration for the same
     * master (intros/outros, gapless metadata). Prefer a duration-safe match,
     * but keep an exact title/artist/version match as a second pass so a Kugou
     * track can still reach the Apple/AMLL catalogue when only its duration
     * metadata differs. Live/remix/instrumental versions remain rejected by
     * [isSafeCrossProviderLyricMatch]'s version check.
     */
    private fun crossProviderLyricMatches(
        snapshot: LyricTrackSnapshot,
        candidates: List<MusicTrack>,
    ): List<MusicTrack> {
        val strict = candidates.filter {
            isSafeCrossProviderLyricMatch(snapshot.title, snapshot.artist, snapshot.durationMs, it)
        }
        if (strict.isNotEmpty()) return strict
        val relaxed = candidates.filter {
            isSafeCrossProviderLyricMatch(
                snapshot.title,
                snapshot.artist,
                snapshot.durationMs,
                it,
                checkDuration = false,
            )
        }
        if (relaxed.isNotEmpty()) {
            Log.d(
                "MeloXLyricsAuto",
                "cross-provider duration mismatch accepted source=${snapshot.resourceId.sourceId.value} " +
                    "title=${snapshot.title.take(40)} duration=${snapshot.durationMs} candidates=${relaxed.size}",
            )
        }
        return relaxed
    }

    private fun downloadedLyrics(context: Context, id: MusicResourceId): LyricsDocument? =
        (if (id.sourceId.builtIn == MusicSource.Netease) {
            id.value.toLongOrNull()?.let { MeloXDownloadStore.get(context).localLyrics(it) }
        } else null) ?: MeloXProviderDownloadStore.get(context).localLyrics(id)

    private suspend fun loadCurrentProvider(
        appContext: Context,
        snapshot: LyricTrackSnapshot,
    ): LyricsDocument {
        val resourceId = snapshot.resourceId
        val neteaseSongId = if (resourceId.sourceId.builtIn == MusicSource.Netease) {
            resourceId.value.toLongOrNull() ?: return LyricsDocument(emptyList())
        } else null
        downloadedLyrics(appContext, resourceId)?.let { return it }

        val artistRefs = snapshot.artist
            .split(Regex("\\s*(?:、|/|&|,|;|；)\\s*"))
            .map(String::trim)
            .filter(String::isNotBlank)
            .ifEmpty { listOf("未知歌手") }
            .map { MusicArtistRef(name = it) }
        val album = snapshot.album.takeIf(String::isNotBlank)?.let {
            MusicAlbumRef(
                name = it,
                artworkUrl = snapshot.artworkUrl,
            )
        }
        val track = MusicTrack(
            id = resourceId,
            title = snapshot.title.ifBlank { "未知歌曲" },
            artists = artistRefs,
            album = album,
            artworkUrl = snapshot.artworkUrl,
            durationMs = snapshot.durationMs.takeIf { it > 0L },
        )
        if (neteaseSongId != null) {
            return loadLegacyPluginLyrics(appContext, track) ?: NeteaseSearchClient(
                cookieProvider = { NeteaseSessionStore.readCookie(appContext) },
            ).lyrics(neteaseSongId)
        }
        val provider = MeloXMusicProviders.create(appContext)[resourceId.sourceId]
        val lyricCapability = provider as? LyricsCapability ?: return LyricsDocument(emptyList())
        // LX V5 sources may provide lyrics even when the native provider does
        // not. Try the user-source action before native provider fallbacks.
        runCatching { LxUserPlaybackResolver(appContext).resolveLyrics(track) }
            .getOrNull()
            ?.takeIf { it.lines.isNotEmpty() }
            ?.let { return it }
        return loadLegacyPluginLyrics(appContext, track) ?: lyricCapability.lyrics(track)
    }

    private suspend fun loadLegacyPluginLyrics(context: Context, track: MusicTrack): LyricsDocument? {
        val plugin = LegacyPluginLyrics.provider(context, track.id) ?: return null
        return try {
            val mapped = track.copy(id = MusicResourceId(plugin.sourceId, track.id.value))
            val stillCurrent = { LegacyPluginLyrics.provider(context, track.id) === plugin }
            plugin.lyrics(mapped, stillCurrent).withoutPlaceholderLyrics()
                .takeIf { it.lines.isNotEmpty() && stillCurrent() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun legacyLyricsCacheSuffix(context: Context, resource: MusicResourceId, binding: LyricBinding?): String {
        val current = if (isLocalSource(resource.sourceId) && LegacyLocalPlugin.lyrics.accepts(resource.value)) {
            LegacyLocalPlugin.provider(context, LegacyLocalPlugin.lyrics, MusicCapability.Lyrics)?.archiveDigest.orEmpty()
        } else LegacyPluginLyrics.provider(context, resource)?.archiveDigest.orEmpty()
        val bound = binding?.providerSourceId?.let { source ->
            LegacyPluginLyrics.provider(context, MusicResourceId(source, binding.resourceValue))?.archiveDigest
        }.orEmpty()
        return if (current.isEmpty() && bound.isEmpty()) "" else ":legacy-lyrics:$current:$bound"
    }

    private fun trackMatchScore(snapshot: LyricTrackSnapshot, candidate: MusicTrack): Int {
        val artist = normalizeLyricMatchText(snapshot.artist)
        val candidateArtist = normalizeLyricMatchText(candidate.artistText)
        return 100 +
            (if (artist.isNotBlank() && (candidateArtist.contains(artist) || artist.contains(candidateArtist))) 25 else 0) -
            (if (snapshot.durationMs > 0L) {
                (candidate.durationMs?.let { kotlin.math.abs(snapshot.durationMs - it) } ?: 0L) / 1_000L
            } else 0L).toInt()
    }

    private data class LyricTrackSnapshot(
        val resourceId: MusicResourceId,
        val title: String,
        val artist: String,
        val album: String,
        val artworkUrl: String?,
        val durationMs: Long,
        val automaticSelection: Boolean,
        val bilibiliAlignment: Boolean,
        val binding: LyricBinding?,
        val preference: MeloXLyricPreference = requestedLyricPreference(),
        val legacyScope: String = "",
    ) {
        fun cacheKey(): String = lyricCacheKey(
            resourceId = resourceId,
            title = title,
            artist = artist,
            durationMs = durationMs,
            automaticSelection = automaticSelection,
            bilibiliAlignment = bilibiliAlignment,
            binding = binding,
            preference = preference,
        ) + legacyScope
    }

    private data class ResolvedLyrics(val document: LyricsDocument, val binding: LyricBinding?) {
        companion object { val Empty = ResolvedLyrics(LyricsDocument(emptyList()), null) }
    }
}

internal data class AutoLyricCandidate(val priority: Int, val document: LyricsDocument, val binding: LyricBinding? = null)

internal fun requestedLyricPreference(): MeloXLyricPreference =
    MeloXLyricPreference.fromSetting(MeloXSettingsRuntime.lyricLanguage)

internal fun applyLyricTranslationPreference(document: LyricsDocument, preference: MeloXLyricPreference): LyricsDocument =
    MeloXLyricScriptConverter.convert(LyricTranslationPolicy.filterTranslations(document, preference), preference.script)

internal enum class LyricAutoSource { AmlL, QQMusic, Netease, Kugou, Current }

internal fun automaticLyricSourcesFor(sourceId: com.lladlam.melox.core.music.model.SourceId): List<LyricAutoSource> = when {
    sourceId.builtIn != null -> automaticLyricSourcesFor(sourceId.builtIn!!)
    sourceId.value == "plugin:org.melox.qqmusic" -> automaticLyricSourcesFor(MusicSource.QQMusic)
    sourceId.value == "plugin:org.melox.netease" -> automaticLyricSourcesFor(MusicSource.Netease)
    sourceId.value == "plugin:org.melox.kugou" || sourceId.value == "plugin:org.melox.kugou-lite" -> automaticLyricSourcesFor(MusicSource.Kugou)
    else -> listOf(LyricAutoSource.Current, LyricAutoSource.AmlL, LyricAutoSource.QQMusic, LyricAutoSource.Netease, LyricAutoSource.Kugou)
}

internal fun automaticLyricSourcesFor(source: MusicSource): List<LyricAutoSource> = buildList {
    // The current provider's own lyrics are always preferred; the other
    // platforms are only consulted when it has none.
    add(LyricAutoSource.Current)
    add(LyricAutoSource.AmlL)
    if (source == MusicSource.QQMusic) {
        add(LyricAutoSource.Netease)
    } else {
        add(LyricAutoSource.QQMusic)
        if (source != MusicSource.Netease) add(LyricAutoSource.Netease)
    }
    if (source != MusicSource.Kugou && source != MusicSource.KugouLite) add(LyricAutoSource.Kugou)
}.distinct()

internal fun selectAutomaticLyrics(candidates: List<AutoLyricCandidate>): LyricsDocument? =
    selectAutomaticLyricCandidate(candidates)?.document

/**
 * Collects every already-started candidate before deciding.
 *
 * Waiting is deliberately separated from selection so the ordering rules stay a pure
 * function: a fast line-timed LRC must not win against a QQ QRC that simply needs
 * longer, and each source enforces its own timeout inside [resolveAutomaticSource].
 */
internal suspend fun awaitAutomaticLyricCandidates(
    candidates: List<Deferred<AutoLyricCandidate>>,
): AutoLyricCandidate? = selectAutomaticLyricCandidate(candidates.map { it.await() })

internal fun selectAutomaticLyricCandidate(candidates: List<AutoLyricCandidate>): AutoLyricCandidate? {
    // Placeholder documents ("此歌曲为没有填词的纯音乐") must never win over real
    // lyrics, and must not be reported as an instrumental claim either.
    val available = candidates.map { it.copy(document = it.document.withoutPlaceholderLyrics()) }
    // This runs over the cross-platform fallback candidates only: the current
    // provider is resolved first and short-circuits before reaching here.
    // AMLL has absolute priority only for authored word timing; line-timed AMLL
    // must not suppress ordinary provider fallbacks. Within each timing class,
    // preserve the source order selected by automaticLyricSourcesFor().
    available.firstOrNull {
        it.document.source == com.lladlam.melox.core.lyrics.LyricSource.AmlL &&
            it.document.lines.isNotEmpty() &&
            hasWordTiming(it.document)
    }?.let { return it }
    // Authored AMLL is the highest-quality word-timed source. Other genuine
    // word-timed provider lyrics outrank any line-only document; among equal
    // timing classes, preserve the source order selected by the caller.
    available.asSequence()
        .filter { it.document.lines.isNotEmpty() && hasWordTiming(it.document) }
        .minByOrNull(AutoLyricCandidate::priority)
        ?.let { return it }
    return available
        .asSequence()
        .filterNot { it.document.source == com.lladlam.melox.core.lyrics.LyricSource.AmlL }
        .filter { it.document.lines.isNotEmpty() }
        // Plain text has no playback clock: prefer anything with a real timeline
        // before falling back to it, then keep the caller's source order.
        .minWithOrNull(compareBy<AutoLyricCandidate> { it.document.isUnsynchronized }.thenBy { it.priority })
}

private fun hasWordTiming(document: LyricsDocument): Boolean =
    document.lines.any { line -> line.syllables.isNotEmpty() }

internal fun lyricQualityScore(document: LyricsDocument): Int =
    document.lines.count { it.syllables.isNotEmpty() } * 100 +
        document.lines.count { !it.translation.isNullOrBlank() } * 10 +
        document.lines.count { !it.romanization.isNullOrBlank() } * 5 +
        document.lines.size

internal enum class LyricTrackVersion { Original, Live, Dj, Remix, Instrumental }

internal data class LyricTitleIdentity(
    val baseTitle: String,
    val version: LyricTrackVersion,
    val versionLabel: String,
)

internal fun lyricTitleIdentity(title: String): LyricTitleIdentity {
    val normalized = title.lowercase()
    val version = when {
        Regex("(?:^|[^a-z])dj(?:[^a-z]|$)|电音|舞曲").containsMatchIn(normalized) -> LyricTrackVersion.Dj
        Regex("remix|重混|混音版").containsMatchIn(normalized) -> LyricTrackVersion.Remix
        Regex("live|现场|演唱会|音乐节").containsMatchIn(normalized) -> LyricTrackVersion.Live
        Regex("instrumental|伴奏|纯音乐|off vocal|karaoke").containsMatchIn(normalized) -> LyricTrackVersion.Instrumental
        else -> LyricTrackVersion.Original
    }
    val versionPattern = Regex(
        "(?i)(?:[（(【\\[]?\\s*(?:dj(?:\\s+version)?|[^）)】\\]]*remix|live|现场版?|演唱会版?|音乐节版?|instrumental|伴奏版?|纯音乐|off\\s*vocal|karaoke)\\s*[）)】\\]]?)",
    )
    val base = normalizeLyricMatchText(title.replace(versionPattern, ""))
    val label = normalizeLyricMatchText(title).removePrefix(base)
    return LyricTitleIdentity(base, version, label)
}

internal fun isSafeCrossProviderLyricMatch(
    targetTitle: String,
    targetArtist: String,
    targetDurationMs: Long,
    candidate: MusicTrack,
    checkDuration: Boolean = true,
): Boolean {
    val target = lyricTitleIdentity(withoutFeaturedArtistSuffix(targetTitle, targetArtist))
    val other = lyricTitleIdentity(withoutFeaturedArtistSuffix(candidate.title, candidate.artistText))
    if (target.baseTitle.isBlank() || target.baseTitle != other.baseTitle) return false
    if (target.version != other.version) return false
    if (target.version != LyricTrackVersion.Original && target.versionLabel != other.versionLabel) return false
    if (checkDuration && targetDurationMs > 0L) {
        val candidateDuration = candidate.durationMs ?: return false
        // Tolerances come from the signed rules so cross-provider matching can be
        // tightened or loosened without an APK.
        val hotRules = com.lladlam.melox.core.remoteconfig.MeloXHotRules.current
        val toleranceMs = if (target.version == LyricTrackVersion.Original) {
            hotRules.lyricMatchOriginalToleranceMs
        } else {
            hotRules.lyricMatchVersionToleranceMs
        }
        if (kotlin.math.abs(targetDurationMs - candidateDuration) > toleranceMs) return false
    }
    val targetArtistKey = normalizeLyricMatchText(targetArtist.substringBefore(" /"))
    val candidateArtistKey = normalizeLyricMatchText(candidate.artistText)
    return targetArtistKey.isBlank() || candidateArtistKey.contains(targetArtistKey) || targetArtistKey.contains(candidateArtistKey)
}

private fun withoutFeaturedArtistSuffix(title: String, artist: String): String {
    val suffix = Regex("(?i)\\s+(?:feat\\.?|ft\\.?)\\s*(.+?)\\s*$").find(title) ?: return title
    val featured = normalizeLyricMatchText(suffix.groupValues[1])
    // Strip only an actual artist credit, never an arbitrary version label.
    if (featured.isBlank() || !normalizeLyricMatchText(artist).contains(featured)) return title
    return title.substring(0, suffix.range.first).trim()
}

internal fun normalizeLyricMatchText(value: String): String = value.lowercase()
    .replace(Regex("[^\\p{L}\\p{N}]"), "")

internal fun lyricCacheKey(
    resourceId: MusicResourceId,
    title: String,
    artist: String,
    durationMs: Long,
    automaticSelection: Boolean,
    bilibiliAlignment: Boolean = false,
    binding: LyricBinding? = null,
    preference: MeloXLyricPreference = requestedLyricPreference(),
): String = buildString {
    append(if (automaticSelection) "auto-v$AutomaticSelectionCacheVersion" else "provider")
    append(':').append(resourceId.sourceId.value).append(':').append(resourceId.value)
    if (automaticSelection) {
        append(":title:").append(normalizeLyricMatchText(title))
        append(":artist:").append(normalizeLyricMatchText(artist))
        append(":duration:").append(
            durationMs.takeIf { it > 0L }?.let { ((it + 500L) / 1_000L) * 1_000L } ?: "unknown",
        )
    }
    if (isBilibiliSource(resourceId.sourceId)) append(":alignment:").append(bilibiliAlignment)
    binding?.let { append(":bound:").append(it.stableKey()) }
    append(":translation-v4:").append(preference.cacheKey())
}

private fun isLocalSource(sourceId: com.lladlam.melox.core.music.model.SourceId): Boolean =
    sourceId.builtIn == MusicSource.Local || sourceId.value == "plugin:org.melox.local"

private fun isBilibiliSource(sourceId: com.lladlam.melox.core.music.model.SourceId): Boolean =
    sourceId.builtIn == MusicSource.Bilibili || sourceId.value == "plugin:org.melox.bilibili"

private fun resolveCatalogProvider(
    registry: com.lladlam.melox.core.music.provider.MusicProviderRegistry,
    source: MusicSource,
): com.lladlam.melox.core.music.provider.MusicProvider? {
    val pluginCandidates = when (source) {
        MusicSource.Netease -> listOf("plugin:org.melox.netease")
        MusicSource.QQMusic -> listOf("plugin:org.melox.qqmusic")
        MusicSource.Kugou, MusicSource.KugouLite -> listOf("plugin:org.melox.kugou-lite", "plugin:org.melox.kugou")
        MusicSource.Bilibili -> listOf("plugin:org.melox.bilibili")
        else -> emptyList()
    }
    return registry[com.lladlam.melox.core.music.model.SourceId.fromBuiltIn(source)]
        ?: pluginCandidates.asSequence().mapNotNull { id ->
            com.lladlam.melox.core.music.model.SourceId.parse(id)?.let { registry[it] }
        }.firstOrNull()
}

internal data class BilibiliLyricLoadPolicy(
    val loadMatchedLyrics: Boolean,
    val saveReplacementAssociation: Boolean,
)

internal fun bilibiliLyricLoadPolicy(
    automaticSelection: Boolean,
    alignmentEnabled: Boolean,
    durationMs: Long,
): BilibiliLyricLoadPolicy = BilibiliLyricLoadPolicy(
    loadMatchedLyrics = automaticSelection && durationMs > 0L,
    saveReplacementAssociation = automaticSelection && alignmentEnabled && durationMs > 0L,
)
