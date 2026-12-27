package com.lladlam.melox.core.plugin

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.*
import java.io.Closeable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import org.json.JSONArray
import org.json.JSONObject

/** Fresh isolated JS context per call. Global JS state is deliberately not persistent. */
fun interface PluginInvoker {
    suspend fun invoke(method: String, args: JSONArray): String
}

class PluginRuntime(context: Context, private val plugin: PluginArchiveReader.Package) : Closeable, PluginInvoker {
    // A new runtime is dormant while its archive is being inspected. Only PluginManager
    // publishes its installation. The checker does not take the lifecycle lock: update()
    // can be holding that lock while preparing a different runtime on the worker gate.
    private val publication = AtomicReference<(() -> Boolean)?>(null)
    @Volatile private var catalogAdmission: PluginCatalogAdmission? = null
    internal fun publishInstallation(archive: String, admission: PluginCatalogAdmission? = null, current: () -> Boolean) {
        require(archive == plugin.archiveSha256)
        check(publication.compareAndSet(null, current)) { "runtime already published" }
        catalogAdmission = admission
    }
    private fun published() = !closed.get() && publication.get()?.invoke() == true
    private fun publishedV1() = plugin.manifest.apiVersion == 1 && published()
    private val app = context.applicationContext
    private val lan = PluginLan(app, plugin.manifest)
    private val qishuiSearch by lazy { ReviewedQishuiSearch(app, plugin.manifest, plugin.archiveSha256) }
    private val qishuiLyrics by lazy { ReviewedQishuiLyrics(app, plugin.manifest, plugin.archiveSha256) }
    private val qishuiLibrary by lazy { ReviewedQishuiLibrary(app, plugin.manifest, plugin.archiveSha256) { publishedV1() } }
    private val localMediaDelegate = lazy { PluginLocalMedia(app) }
    private val localMedia by localMediaDelegate
    internal fun localPlayback(id: String) = if (publishedV1() && PluginCapability.LocalMedia in plugin.manifest.capabilities) localMedia.playbackUri(id) else null
    internal fun localPlaybackLease(id: String): Pair<android.net.Uri, () -> Boolean>? {
        if (!publishedV1() || PluginCapability.LocalMedia !in plugin.manifest.capabilities) return null
        val (uri, current) = localMedia.playbackLease(id) ?: return null
        return uri to { publishedV1() && current() }
    }
    internal suspend fun captureSpotifyMedia(method: String, stillCurrent: (() -> Boolean)?): ReviewedSpotifyMedia.Pin? {
        if (!publishedV1() || method !in setOf("resolvePlayback", "resolveDownload") || plugin.manifest.sourceId != ReviewedSpotifyMedia.binding.source ||
            !ReviewedSpotifyMedia.trusted(plugin.manifest, plugin.archiveSha256)) return null
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            val gate = ReviewedSpotifyMedia.binding
            gate.initialize(app)
            if (!gate.approved(plugin.archiveSha256)) return@withContext null
            if (stillCurrent == null) accounts?.prepareLinkedAccount(plugin.archiveSha256, plugin.manifest.authentication) {
                publishedV1() && gate.approved(plugin.archiveSha256)
            }
            ReviewedSpotifyMedia.capture(app, plugin.manifest, plugin.archiveSha256) {
                publishedV1() && stillCurrent?.invoke() != false
            }
        }
    }

    internal suspend fun spotifyMedia(track: com.lladlam.melox.core.music.model.MusicTrack,
        quality: com.lladlam.melox.core.music.model.AudioQualityTier, pin: ReviewedSpotifyMedia.Pin) =
        ReviewedSpotifyMedia.resolve(app, track, quality, pin)

    internal data class NeteaseMediaPin(val maxQuality: String?, val current: () -> Boolean)

    internal suspend fun captureNeteaseMedia(method: String): NeteaseMediaPin? {
        if (!publishedV1() || method !in setOf("resolvePlayback", "resolveDownload") || plugin.manifest.sourceId.value != "plugin:org.melox.netease") return null
        val policy = plugin.manifest.authentication ?: return null
        if (LegacyAccountLink.approved(plugin.manifest.sourceId, plugin.archiveSha256, policy) !=
            com.lladlam.melox.core.music.model.MusicSource.Netease) return null
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            val vault = checkNotNull(accounts)
            val stamp = vault.sessionStamp()
            val lease = vault.lease(plugin.archiveSha256)
            if (!stamp?.substringBefore('\n').isNullOrBlank()) {
                check(lease != null && lease.policy == policy && lease.selectionStamp == stamp && lease.current()) { "LOGIN_REQUIRED" }
            }
            val compat = com.lladlam.melox.core.remoteconfig.MeloXHotStrategies.neteaseCompatMode()
            fun current() = publishedV1() && vault.sessionStamp() == stamp && lease?.current?.invoke() != false &&
                lease?.expiresAt?.let { it > System.currentTimeMillis() } != false &&
                com.lladlam.melox.core.remoteconfig.MeloXHotStrategies.neteaseCompatMode() == compat
            check(current()) { "CANCELLED" }
            NeteaseMediaPin("high".takeIf { compat }, ::current)
        }
    }

    internal suspend fun captureBilibiliMedia(method: String, track: com.lladlam.melox.core.music.model.MusicTrack): ReviewedBilibiliMedia.Pin? {
        if (!publishedV1() || method !in setOf("resolvePlayback", "resolveDownload") || !ReviewedBilibiliMedia.trusted(plugin.manifest, plugin.archiveSha256)) return null
        require(track.id.sourceId == plugin.manifest.sourceId) { "INVALID_ARGUMENT" }
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            val stamp = accounts?.sessionStamp()
            val lease = accounts?.lease(plugin.archiveSha256)
            if (!stamp?.substringBefore('\n').isNullOrBlank()) {
                check(lease != null && lease.selectionStamp == stamp && lease.policy == plugin.manifest.authentication) { "LOGIN_REQUIRED" }
            }
            ReviewedBilibiliMedia.pin(app, track) {
                publishedV1() && accounts?.sessionStamp() == stamp && lease?.current?.invoke() != false &&
                    lease?.expiresAt?.let { it > System.currentTimeMillis() } != false
            }
        }
    }

    internal suspend fun captureNativeMediaSession(method: String): (() -> Boolean)? {
        if (!publishedV1() || method !in setOf("resolvePlayback", "resolveDownload")) return null
        val car = ReviewedQishuiMedia.authorized(plugin.manifest, plugin.archiveSha256)
        if (!car && ReviewedKugouMedia.source(plugin.manifest, plugin.archiveSha256) == null) return null
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            val stamp = accounts?.sessionStamp()
            val ticket = if (car) ReviewedQishuiMedia.activeSession(app, accounts?.selected()) else null
            val kugou = if (car) null else accounts?.lease(plugin.archiveSha256)
            val guard: () -> Boolean = {
                publishedV1() && accounts?.sessionStamp() == stamp &&
                    (if (car) ticket != null && ReviewedQishuiMedia.activeSession(app, accounts?.selected()) == ticket
                    else kugou != null && kugou.current() && kugou.expiresAt?.let { it > System.currentTimeMillis() } != false)
            }
            guard
        }
    }
    internal suspend fun nativeAccountMedia(track: com.lladlam.melox.core.music.model.MusicTrack,
        quality: com.lladlam.melox.core.music.model.AudioQualityTier, download: Boolean, current: (() -> Boolean)?):
        com.lladlam.melox.core.music.model.PlaybackResolution {
        fun active() = publishedV1() && current?.invoke() != false
        fun allowUrl(uri: String) = runCatching {
            PluginMediaFormats.check(uri)
            PluginHttpBroker(plugin.manifest, use = if (download) PluginBrokerUse.Download else PluginBrokerUse.Playback).use { it.authorizeMediaUrl(uri) }
        }.isSuccess
        return if (ReviewedQishuiMedia.authorized(plugin.manifest, plugin.archiveSha256)) {
            ReviewedQishuiMedia.resolve(app, plugin.manifest, plugin.archiveSha256, track, quality, download, ::active, ::allowUrl)
        } else ReviewedKugouMedia.resolve(app, plugin.manifest, plugin.archiveSha256, track, quality, download, ::active, ::allowUrl)
    }
    internal fun lanOrigin() = lan.origin()
    private val closed = AtomicBoolean()
    private val active = AtomicReference<PluginHttpBroker?>()
    private val interruptCall = AtomicReference<(() -> Unit)?>(null)
    private val refreshRequested = AtomicBoolean()
    private val pendingAccountRefresh = AtomicBoolean()
    // Ephemeral login cookie jar kept strictly in host memory for interactive UI login handshakes.
    private val loginJar = LinkedHashMap<String, String>()
    private val loginJarLock = loginJar
    private var pendingLogin: String? = null
    private var loginJarCreatedAt = 0L

    private val media = java.util.Collections.newSetFromMap(java.util.WeakHashMap<PluginHttpBroker, Boolean>())
    private val accounts = if (plugin.manifest.authentication?.type in setOf("apiToken", "oauth2Pkce", "session")) PluginAccountVault(app, plugin.manifest.sourceId) else null
    data class LogEntry(val level: String, val message: String)
    private val logEntries = java.util.concurrent.ConcurrentLinkedDeque<LogEntry>()
    private val diagnostics = PluginDiagnostics(app, plugin.manifest.sourceId)
    fun logs(): List<LogEntry> = logEntries.toList()
    internal fun clearLogs() = logEntries.clear()
    internal fun consumeAccountRefresh(): Boolean = pendingAccountRefresh.getAndSet(false)
    internal fun requestAuthorizationRefresh() {
        if (!closed.get() && plugin.manifest.authentication?.type == "oauth2Pkce") refreshRequested.set(true)
    }
    internal fun qqPlaylistScope(method: String = "addTrackToPlaylist"): String? {
        val gate = ReviewedQQPlaylistWrite.gate(method)
        if (closed.get() || !ReviewedQQPlaylistWrite.trusted(plugin.manifest, plugin.archiveSha256, method)) return null
        gate.initialize(app)
        if (!gate.approved(plugin.archiveSha256)) return null
        val vault = accounts ?: return null
        val lease = runCatching { vault.lease(plugin.archiveSha256) }.getOrNull() ?: return null
        val stamp = lease.selectionStamp ?: return null
        if (lease.policy != plugin.manifest.authentication ||
            (ReviewedQQPlaylistWrite.requiresLinkedAccount(method) && lease.linkedFingerprint == null) || vault.sessionStamp() != stamp || !lease.current() ||
            lease.expiresAt?.let { it <= System.currentTimeMillis() } == true) return null
        return PluginPackageTrust.sha256(listOf(plugin.manifest.sourceId.value, plugin.archiveSha256, stamp,
            lease.fields["uin"].orEmpty(), lease.fields["qm_keyst"].orEmpty()).joinToString("\u0000").toByteArray())
    }

    /** A generic playlist transfer cannot substitute a store/anonymous login for a bound
     * upstream identity. Each invocation also uses this lease as its broker guard. */
    internal fun transferWriteSession(): (() -> Boolean)? {
        if (closed.get() || plugin.archiveSha256.isBlank()) return null
        val policy = plugin.manifest.authentication
        val vault = accounts
        val expected = vault?.sessionStamp()
        val lease = vault?.lease(plugin.archiveSha256)
        val local = PluginCapability.LocalMedia in plugin.manifest.capabilities &&
            plugin.manifest.networkDomains.isEmpty() && !plugin.manifest.usesLan && policy == null
        val lanStamp = if (plugin.manifest.usesLan) lan.stamp() else null
        val origin = lanStamp?.first
        val lanToken = origin?.let(lan::credentialValue)
        if (plugin.manifest.usesLan && (origin == null || lanStamp?.second.isNullOrBlank() || lanToken.isNullOrBlank())) return null
        if (!local && !plugin.manifest.usesLan && policy == null) return null
        if (policy != null && (lease == null || lease.policy != policy || expected.isNullOrBlank() ||
                lease.selectionStamp != expected)) return null
        fun active() = !closed.get() && vault?.sessionStamp() == expected && lease?.current?.invoke() != false &&
            lease?.expiresAt?.let { it > System.currentTimeMillis() } != false &&
            (lanStamp == null || lan.stamp() == lanStamp && origin != null && lan.credentialValue(origin) == lanToken)
        return (::active).takeIf { active() }
    }

    internal fun usesKugouPrivateLibrary(): Boolean = ReviewedKugouMedia.source(plugin.manifest, plugin.archiveSha256) != null &&
        PluginCapability.Playlists in plugin.manifest.capabilities && PluginCapability.UserLibrary in plugin.manifest.capabilities

    internal fun kugouLibraryScope(): String? {
        if (closed.get() || !usesKugouPrivateLibrary()) return null
        val vault = accounts ?: return null
        val lease = runCatching { vault.lease(plugin.archiveSha256) }.getOrNull() ?: return null
        val stamp = lease.selectionStamp ?: return null
        if (lease.policy != plugin.manifest.authentication || lease.expiresAt?.let { it <= System.currentTimeMillis() } == true ||
            !lease.current() || vault.sessionStamp() != stamp) return null
        return PluginPackageTrust.sha256(listOf(plugin.manifest.sourceId.value, plugin.archiveSha256, stamp,
            lease.fields["userid"].orEmpty(), lease.fields["token"].orEmpty(), lease.fields["mid"].orEmpty(), lease.fields["dfid"].orEmpty())
            .joinToString("\u0000").toByteArray())
    }

    internal fun downloadResumeScope(): String? {
        if (closed.get() || plugin.archiveSha256.isEmpty()) return null
        val car = ReviewedQishuiMedia.taskIdentity(app, plugin.manifest, plugin.archiveSha256, accounts?.selected())
        return PluginPackageTrust.sha256((plugin.manifest.sourceId.value + "\n" + plugin.archiveSha256 + "\n" +
            accounts?.sessionStamp().orEmpty() + (car?.let { "\ncar:$it" } ?: "") +
            (if (plugin.manifest.usesLan) lan.stamp().toString() else "")).toByteArray(Charsets.UTF_8))
    }
    internal fun mediaBroker(use: PluginBrokerUse, expectedAccountScope: String? = null, stillCurrent: () -> Boolean = { true }): PluginHttpBroker {
        check(publishedV1()) { "legacy media runtime unavailable" }
        require(use in setOf(PluginBrokerUse.Playback, PluginBrokerUse.Download, PluginBrokerUse.Artwork))
        // Public artwork is anonymous: do not even open a credential lease.
        if (use == PluginBrokerUse.Artwork && !plugin.manifest.usesLan) {
            return trackBroker(PluginHttpBroker(plugin.manifest, use = use) { published() && stillCurrent() })
        }
        val scopeVault = if (expectedAccountScope != null) accounts ?: PluginAccountVault(app, plugin.manifest.sourceId) else accounts
        val selected = scopeVault?.sessionStamp()
        if (expectedAccountScope != null) {
            val scope = PluginPackageTrust.sha256((plugin.manifest.sourceId.value + "\n" + selected?.substringBefore('\n').orEmpty()).toByteArray(Charsets.UTF_8))
            check(scope == expectedAccountScope) { "DOWNLOAD_ACCOUNT_CHANGED" }
        }
        val lease = runCatching { accounts?.lease(plugin.archiveSha256) }.getOrNull()
        check(scopeVault?.sessionStamp() == selected) { "DOWNLOAD_ACCOUNT_CHANGED" }
        val lanStamp = if (plugin.manifest.usesLan) lan.stamp() else null
        val origin = lanStamp?.first
        val lanCredential = origin?.let { runCatching { lan.credentialValue(it) }.getOrNull() }
        check(stillCurrent()) { "CANCELLED" }
        val broker = PluginHttpBroker(plugin.manifest, lease, origin, lanCredential, null, use) {
            published() && lease?.current?.invoke() != false && scopeVault?.sessionStamp() == selected && (lanStamp == null || lan.stamp() == lanStamp) && stillCurrent()
        }
        return trackBroker(broker)
    }

    private fun trackBroker(broker: PluginHttpBroker): PluginHttpBroker {
        synchronized(media) {
            if (!published()) { broker.close(); error("CANCELLED") }
            media.add(broker)
        }
        return broker
    }

    suspend fun invoke(method: String): String = invoke(method, JSONArray())
    override suspend fun invoke(method: String, args: JSONArray): String = invokeGuarded(method, args)

    // The gate also serializes plugin UI actions that can change the LAN profile.
    internal suspend fun invokeGuarded(method: String, args: JSONArray, stillCurrent: (() -> Boolean)? = null,
        kugouScope: String? = null, capability: PluginCapability? = null): String {
        val validation = method == "__validate"
        fun current() = (if (validation) !closed.get() else published()) && stillCurrent?.invoke() != false
        val dispatch = PluginDispatch.capture(plugin, method, args, capability, ::current)
        if (plugin.manifest.apiVersion != 1) {
            require(plugin.manifest.apiVersion == 2)
            // A separate catalog dispatcher cannot fall through to V1 account preparation, refresh or IPC.
            val catalog = if (validation) null else checkNotNull(catalogAdmission) { "PERMISSION_DENIED" }.open(plugin, dispatch)
            return runInterruptible(Dispatchers.IO) {
                withWorkerGate { PluginCatalogWorker.run(app, plugin.script, dispatch, catalog, interruptCall) }
            }
        }
        if (!validation && stillCurrent == null && kugouScope == null && accounts != null) {
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                accounts.prepareLinkedAccount(plugin.archiveSha256, plugin.manifest.authentication) { current() }
            }
        }
        return runInterruptible(Dispatchers.IO) {
            gate.lockInterruptibly()
            val started = android.os.SystemClock.elapsedRealtime()
            var outcome = "OK"
            try {
                check(!closed.get()) { "plugin runtime is closed" }
                check(current()) { "CANCELLED" }
                invokeBlocking(dispatch, stillCurrent, kugouScope).also { check(current()) { "CANCELLED" } }
            } catch (failure: Throwable) {
                outcome = PluginErrors.code(failure)
                throw failure
            } finally {
                try { runCatching { diagnostics.record(method, outcome, android.os.SystemClock.elapsedRealtime() - started) } }
                finally { gate.unlock() }
            }
        }
    }

    private fun activeLoginJar(method: String): MutableMap<String, String>? {
        if (method !in setOf("uiPage", "uiAction")) return null
        if (plugin.manifest.authentication?.type !in setOf("apiToken", "session")) return null
        synchronized(loginJarLock) {
            val now = System.currentTimeMillis()
            if (now - loginJarCreatedAt !in 0L..600_000L) {
                loginJar.clear()
                pendingLogin = null
            }
            if (loginJar.isEmpty() && pendingLogin == null) loginJarCreatedAt = now
            return loginJar
        }
    }

    private fun clearJar() {
        synchronized(loginJarLock) {
            loginJar.clear()
            pendingLogin = null
            loginJarCreatedAt = System.currentTimeMillis()
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun invokeBlocking(dispatch: PluginDispatch, stillCurrent: (() -> Boolean)?, kugouScope: String?): String {
        val method = dispatch.method
        val args = dispatch.arguments()
        val operationCurrent = dispatch::isCurrent
        require(plugin.script.toByteArray(Charsets.UTF_8).size <= PluginIsolatedService.MAX_BYTES) { "script too large" }
        val validating = dispatch.validating
        val invocationAccounts = if (validating) null else accounts
        val offline = method in PluginCapability.SessionAdapter.methods || method in PluginCapability.LibraryMutation.methods ||
            method in PluginCapability.MediaSelection.methods || method in PluginCapability.LyricLookup.methods ||
            method in PluginCapability.RecognitionRanking.methods || method in PluginCapability.PrivateMessageRead.methods
        if (offline) require(stillCurrent != null) { "PERMISSION_DENIED" }
        var selectedSession = invocationAccounts?.sessionStamp()
        val youtubeBinding = com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeLibrary.binding
        val youtubePin = if (!validating && plugin.manifest.sourceId == youtubeBinding.source) {
            youtubeBinding.initialize(app)
            com.lladlam.melox.core.provider.youtubemusic.YouTubeSessionStore.catalogPin(app)
        } else null
        val youtubePrivateDetail = method == "playlistDetail" && youtubePin?.session?.isLoggedIn == true &&
            plugin.manifest.authentication == null && youtubeBinding.approved(plugin.archiveSha256)
        val youtubeLibrary = com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeLibrary
            .isNativeLibraryMethod(plugin.manifest, method, youtubePrivateDetail)
        val carLibraryPin = if (method in ReviewedQishuiLibrary.methods && plugin.manifest.sourceId == ReviewedQishuiLibrary.binding.source)
            qishuiLibrary.pin(method) else null
        if (plugin.manifest.sourceId == ReviewedQishuiLibrary.binding.source && method in ReviewedQishuiLibrary.favoriteMethods) {
            check(carLibraryPin != null) { "LOGIN_REQUIRED" }
        }
        val carLyrics = method == "lyrics" && plugin.manifest.sourceId == ReviewedQishuiLyrics.binding.source && qishuiLyrics.approved()
        val reviewedCarSearch = method == "search" && plugin.manifest.sourceId == ReviewedQishuiSearch.binding.source && qishuiSearch.trusted()
        val carSearch = reviewedCarSearch && qishuiSearch.approved()
        val carSearchRevision = if (reviewedCarSearch) com.lladlam.melox.core.provider.qishui.QishuiSessionStore.carRevision() else null
        if (carSearchRevision != null) qishuiSearch.start(args, carSearch, selectedSession, carSearchRevision)
        fun carSearchCurrent() = carSearchRevision != null && (!carSearch || qishuiSearch.approved()) &&
            com.lladlam.melox.core.provider.qishui.QishuiSessionStore.carRevision() == carSearchRevision
        val kugouPrivate = kugouScope?.let { scope ->
            check(method == "playlistDetail" && scope == kugouLibraryScope()) { "CANCELLED" }
            ReviewedKugouLibrary.request(args)
        }
        val qqSource = plugin.manifest.sourceId == ReviewedQQPlaylistWrite.binding.source
        val qqWrite = qqSource && method in ReviewedQQPlaylistWrite.methods
        val qqDetail = qqSource && method == "playlistDetail"
        val qqScope = when {
            qqWrite -> checkNotNull(qqPlaylistScope(method)) { "LOGIN_REQUIRED" }
            qqDetail -> qqPlaylistScope(method)
            else -> null
        }
        val nativeLibrary = youtubeLibrary || carLibraryPin != null
        fun libraryCurrent() = when {
            carLibraryPin != null -> qishuiLibrary.pin(method) == carLibraryPin
            youtubeLibrary && youtubePin != null -> com.lladlam.melox.core.provider.youtubemusic.YouTubeSessionStore.current(app, youtubePin)
            else -> true
        }
        val nativeLibraryResult = AtomicReference<String?>()
        val selectedAccount = selectedSession?.substringBefore('\n')?.takeIf(String::isNotEmpty)
        val storage = PluginStorage(app, plugin.manifest.sourceId, selectedAccount)
        var lease = if (offline || carLyrics || carSearch) null else runCatching { invocationAccounts?.lease(plugin.archiveSha256) }.getOrNull()
        if (kugouPrivate != null) check(lease != null && lease.selectionStamp == selectedSession && lease.current()) { "LOGIN_REQUIRED" }
        val currentLease = lease
        val forceRefresh = !validating && !offline && !carLyrics && !carSearch && refreshRequested.getAndSet(false)
        if (method != "__validate" && currentLease != null && currentLease.policy == plugin.manifest.authentication &&
            plugin.manifest.authentication?.type == "oauth2Pkce" &&
            (forceRefresh || currentLease.expiresAt?.let { it <= System.currentTimeMillis() + 30_000 } == true)) {
            PluginHttpBroker(plugin.manifest, currentLease, use = PluginBrokerUse.OAuthRefresh) { operationCurrent() && invocationAccounts?.sessionStamp() == selectedSession }.use { refreshBroker ->
                active.set(refreshBroker)
                try {
                    val tokens = PluginOAuth.refresh(plugin.manifest, currentLease, refreshBroker)
                    lease = invocationAccounts?.replaceTokens(currentLease, tokens)
                    selectedSession = lease?.selectionStamp
                } catch (_: Exception) {
                    // Retain the expired account for reauthorization; credential requests fail explicitly.
                } finally { active.compareAndSet(refreshBroker, null) }
            }
        }
        if (method == "authenticationStatus" && plugin.manifest.authentication != null) {
            check(operationCurrent() && invocationAccounts?.sessionStamp() == selectedSession) { "CANCELLED" }
            if (selectedAccount == null && carLibraryPin == null) return JSONObject().put("type", "signedOut").toString()
            if (carLibraryPin == null) {
                val usable = lease?.let { it.policy == plugin.manifest.authentication &&
                    (it.expiresAt == null || it.expiresAt > System.currentTimeMillis()) } == true
                if (!usable) return JSONObject().put("type", "expired").put("accountId", selectedAccount).toString()
            }
        }
        val lanStamp = if (!validating && plugin.manifest.usesLan) lan.stamp() else null
        val origin = lanStamp?.first
        val lanCredential = origin?.let { runCatching { lan.credentialValue(it) }.getOrNull() }
        check(stillCurrent?.invoke() != false) { "CANCELLED" }
        val handlerThread = HandlerThread("melox-plugin-ipc").apply { start() }
        val http = Executors.newSingleThreadExecutor()
        val sessionJar = activeLoginJar(method)
        val sessionTokenAtStart = selectedSession
        val use = when {
            validating -> PluginBrokerUse.Validation
            method == "resolvePlayback" || method == "resolveDownload" -> PluginBrokerUse.ResolvingHttp
            else -> PluginBrokerUse.Http
        }
        val broker = PluginHttpBroker(plugin.manifest, lease, origin, lanCredential, sessionJar, use) {
            operationCurrent() && currentLease?.current?.invoke() != false && (pendingAccountRefresh.get() || invocationAccounts?.sessionStamp() == sessionTokenAtStart) &&
                (lanStamp == null || lan.stamp() == lanStamp) && (!carLyrics || qishuiLyrics.approved()) && stillCurrent?.invoke() != false
        }
        active.set(broker)
        val done = CountDownLatch(1)
        val result = AtomicReference<String?>()
        val failure = AtomicReference<Exception?>()
        val remote = AtomicReference<Messenger?>()
        val invocationId = java.util.UUID.randomUUID().toString()
        val workerUid = java.util.concurrent.atomic.AtomicInteger(-1)
        val hostCalls = java.util.concurrent.atomic.AtomicInteger()
        var hostLogCount = 0
        val seenCalls = mutableSetOf<Int>()
        val accepting = AtomicBoolean(true)
        var durationProbes = 0
        var localPlaylistDispatched = false
        var localCatalogDispatched = false
        var localScanDispatched = false
        var nativeLibraryDispatched = false
        var nativeLyricsDispatched = false
        var nativeSearchDispatched = false
        val kugouPrivateDispatched = AtomicBoolean(false)
        val qqWriteDispatched = AtomicBoolean(false)
        val qqWriteResult = AtomicReference<String?>()
        val qqMemberProof = AtomicReference<JSONObject?>()
        val reply = Messenger(Handler(handlerThread.looper) { message ->
            try {
            if (!accepting.get() || !PluginIpcPolicy.validToken(invocationId, message.data.getString("invocation")) ||
                message.sendingUid < 0 || message.sendingUid == android.os.Process.myUid()) return@Handler true
            workerUid.compareAndSet(-1, message.sendingUid)
            if (workerUid.get() != message.sendingUid) return@Handler true
            when (message.what) {
                PluginIsolatedService.RESULT -> {
                    accepting.set(false)
                    val json = message.data.getString("json")
                    val error = message.data.getString("error")
                    if (error != null) failure.set(IllegalStateException(PluginIpcPolicy.errorCode(error)))
                    else if (json == null || json.toByteArray(Charsets.UTF_8).size > PluginIsolatedService.MAX_BYTES)
                        failure.set(IllegalStateException("INVALID_PLUGIN_RESULT"))
                    else result.set(json)
                    done.countDown()
                }
                PluginIsolatedService.HTTP_REQUEST -> {
                    val id = message.arg1
                    val request = message.data.getString("json").orEmpty()
                    if (!PluginIpcPolicy.validHostCall(id, hostCalls.incrementAndGet(), request.toByteArray(Charsets.UTF_8).size) || !seenCalls.add(id)) {
                        accepting.set(false); failure.set(IllegalStateException("PLUGIN_HOST_CALL_LIMIT")); done.countDown()
                        return@Handler true
                    }
                    if (!http.isShutdown) runCatching { http.execute {
                        val response = try {
                            check(accepting.get() && operationCurrent() &&
                                (pendingAccountRefresh.get() || invocationAccounts?.sessionStamp() == selectedSession)) { "plugin session revoked" }
                            require(!validating && !offline) { "PERMISSION_DENIED" }
                            PluginJson.check(request, 48 * 1024)
                            val input = JSONObject(request)
                            require(input.opt("operation") is String) { "invalid host operation" }
                            val operation = input.getString("operation")
                            val value: Any = if (nativeLibrary) {
                                val carWrite = carLibraryPin != null && method == "setFavorite"
                                val expectedOperation = if (carWrite) {
                                    operation == "nativeCatalog.favorite" && input.length() == 2 && input.optJSONObject("plan") != null
                                } else operation == "nativeCatalog.library" && input.length() == 1
                                require(!nativeLibraryDispatched && expectedOperation) { "PERMISSION_DENIED" }
                                nativeLibraryDispatched = true
                                fun current() = accepting.get() && operationCurrent() && libraryCurrent() && stillCurrent?.invoke() != false
                                runBlocking {
                                    kotlinx.coroutines.withTimeout(10_000) {
                                        if (carLibraryPin != null) qishuiLibrary.serve(carLibraryPin, method, args, input.optJSONObject("plan"), ::current)
                                        else com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeLibrary.serve(app,
                                            plugin.manifest, plugin.archiveSha256, method, args, ::current)
                                    }
                                }.let { response ->
                                    val worker = if (youtubePrivateDetail) com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeLibrary
                                        .workerProjection(method, response as JSONObject) else response
                                    nativeLibraryResult.set(if (youtubePrivateDetail && stillCurrent == null) worker.toString() else response.toString())
                                    worker
                                }
                            } else if (qqWrite) {
                                val writing = ReviewedQQPlaylistWrite.requiresIntent(method)
                                val intent = input.optJSONObject("plan")
                                require(operation == "nativeCatalog.qqOwnedPlaylist" && input.length() == (if (writing) 2 else 1) &&
                                    (!writing || intent != null) && qqWriteDispatched.compareAndSet(false, true)) { "PERMISSION_DENIED" }
                                fun current() = accepting.get() && operationCurrent() && invocationAccounts?.sessionStamp() == sessionTokenAtStart &&
                                    qqPlaylistScope(method) == qqScope && stillCurrent?.invoke() != false
                                runBlocking {
                                    kotlinx.coroutines.withTimeout(10_000) {
                                        ReviewedQQPlaylistWrite.serve(plugin.manifest, plugin.archiveSha256, method, args, intent,
                                            checkNotNull(currentLease) { "LOGIN_REQUIRED" }, checkNotNull(qqScope), ::current)
                                    }
                                }.also { qqWriteResult.set(it.toString()) }
                            } else if (operation == "nativeCatalog.qqOwnedMembers") {
                                require(qqDetail && qqScope != null && input.length() == 1 &&
                                    qqWriteDispatched.compareAndSet(false, true)) { "PERMISSION_DENIED" }
                                fun current() = accepting.get() && operationCurrent() && invocationAccounts?.sessionStamp() == sessionTokenAtStart &&
                                    qqPlaylistScope(method) == qqScope && stillCurrent?.invoke() != false
                                val scope = checkNotNull(qqScope)
                                val proof = runBlocking {
                                    kotlinx.coroutines.withTimeoutOrNull(8_000) {
                                        ReviewedQQPlaylistWrite.serve(plugin.manifest, plugin.archiveSha256, method, args, null,
                                            checkNotNull(currentLease) { "LOGIN_REQUIRED" }, scope, ::current)
                                    }
                                }
                                check(current()) { "CANCELLED" }
                                qqMemberProof.set(proof as? JSONObject)
                                proof ?: JSONObject.NULL
                            } else if (kugouPrivate != null) {
                                require(operation == "nativeCatalog.kugouPlaylist" && input.length() == 1 &&
                                    kugouPrivateDispatched.compareAndSet(false, true)) { "PERMISSION_DENIED" }
                                fun current() = accepting.get() && operationCurrent() && invocationAccounts?.sessionStamp() == sessionTokenAtStart &&
                                    kugouLibraryScope() == kugouScope && stillCurrent?.invoke() != false
                                runBlocking {
                                    kotlinx.coroutines.withTimeout(10_000) {
                                        ReviewedKugouLibrary.read(app, plugin.manifest, plugin.archiveSha256, kugouPrivate,
                                            requireNotNull(currentLease), ::current)
                                    }
                                }
                            } else if (carSearch) {
                                require(operation == "nativeCatalog.qishuiSearch" && input.length() == 1 && !nativeSearchDispatched) { "PERMISSION_DENIED" }
                                nativeSearchDispatched = true
                                fun current() = accepting.get() && operationCurrent() && invocationAccounts?.sessionStamp() == sessionTokenAtStart &&
                                    carSearchCurrent() && stillCurrent?.invoke() != false
                                runBlocking {
                                    kotlinx.coroutines.withTimeout(10_000) {
                                        qishuiSearch.run(args, sessionTokenAtStart to requireNotNull(carSearchRevision), ::current)
                                    }
                                }
                            } else if (operation == "nativeCatalog.qishuiLyrics") {
                                require(carLyrics && input.length() == 1 && !nativeLyricsDispatched) { "PERMISSION_DENIED" }
                                nativeLyricsDispatched = true
                                fun current() = accepting.get() && operationCurrent() && invocationAccounts?.sessionStamp() == sessionTokenAtStart &&
                                    qishuiLyrics.approved() && stillCurrent?.invoke() != false
                                runBlocking {
                                    kotlinx.coroutines.withTimeout(10_000) { qishuiLyrics.raw(args, ::current) }
                                } ?: JSONObject.NULL
                            } else if (operation == "http") JSONObject(broker.request(input.getJSONObject("request").toString()))
                                else if (operation == "localMedia.search") {
                                    require(method == "search" && PluginCapability.LocalMedia in plugin.manifest.capabilities) { "PERMISSION_DENIED" }
                                    localMedia.search(input)
                                } else if (operation == "localMedia.lyrics") {
                                    require(method == "lyrics" && PluginCapability.LocalMedia in plugin.manifest.capabilities) { "PERMISSION_DENIED" }
                                    val requestedTrack = args.getJSONObject(0).getString("id")
                                    require(input.opt("id") == requestedTrack) { "PERMISSION_DENIED" }
                                    localMedia.lyrics(requestedTrack)
                                } else if (operation == "localMedia.isFavorite" || operation == "localMedia.setFavorite") {
                                    require(PluginCapability.LocalMedia in plugin.manifest.capabilities &&
                                        operation == "localMedia.$method") { "PERMISSION_DENIED" }
                                    val requestedTrack = args.getJSONObject(0).getString("id")
                                    require(input.opt("id") == requestedTrack) { "PERMISSION_DENIED" }
                                    if (method == "isFavorite") localMedia.isFavorite(requestedTrack)
                                    else {
                                        val favorite = args.get(1) as Boolean
                                        require(input.opt("favorite") == favorite) { "PERMISSION_DENIED" }
                                        localMedia.setFavorite(requestedTrack, favorite)
                                        JSONObject.NULL
                                    }
                                } else if (operation == "localMedia.playlist") {
                                    require(PluginCapability.LocalMedia in plugin.manifest.capabilities &&
                                        method in PluginLocalMedia.playlistMethods && !localPlaylistDispatched) { "PERMISSION_DENIED" }
                                    localPlaylistDispatched = true
                                    localMedia.playlists(method, args)
                                } else if (operation == "localMedia.albums") {
                                    require(PluginCapability.LocalMedia in plugin.manifest.capabilities &&
                                        method in PluginLocalMedia.albumMethods && !localCatalogDispatched) { "PERMISSION_DENIED" }
                                    localCatalogDispatched = true
                                    localMedia.albums(method, args)
                                } else if (operation == "localMedia.artists") {
                                    require(PluginCapability.LocalMedia in plugin.manifest.capabilities &&
                                        method in PluginLocalMedia.artistMethods && !localCatalogDispatched) { "PERMISSION_DENIED" }
                                    localCatalogDispatched = true
                                    localMedia.artists(method, args)
                                } else if (operation in setOf("localMedia.scan", "localMedia.scanStart", "localMedia.scanStatus")) {
                                    val requestScope = args.optJSONObject(0) ?: error("PERMISSION_DENIED")
                                    val scanPage = localScanPageAllowed(plugin.manifest, requestScope)
                                    val scanAction = method == "uiAction" && requestScope.optString("control") == "do_scan"
                                    require(PluginCapability.LocalMedia in plugin.manifest.capabilities && scanPage && input.length() == 1 &&
                                        !localScanDispatched && (if (operation == "localMedia.scanStatus") method == "uiPage" else scanAction)) {
                                        "PERMISSION_DENIED"
                                    }
                                    localScanDispatched = true
                                    if (operation != "localMedia.scan") require(com.lladlam.melox.core.provider.local.LegacyLocalPlugin
                                        .supportsBackgroundScan(plugin.manifest.sourceId, plugin.archiveSha256)) { "PERMISSION_DENIED" }
                                    when (operation) {
                                        "localMedia.scanStart" -> localMedia.startScan { published() }
                                        "localMedia.scanStatus" -> localMedia.scanStatus()
                                        else -> runBlocking { localMedia.scan { accepting.get() && operationCurrent() && stillCurrent?.invoke() != false } }
                                    }
                                } else if (operation == "localMedia.recognize") {
                                    require(PluginCapability.LocalMedia in plugin.manifest.capabilities &&
                                        method == "uiAction") { "PERMISSION_DENIED" }
                                    val scope = args.getJSONObject(0).optJSONObject("scope")
                                    require(scope?.optString("type") == "track" && input.opt("id") == scope.optString("id")) { "PERMISSION_DENIED" }
                                    runBlocking { localMedia.recognize(scope.getString("id")) }
                                } else if (operation == "media.durationMs") {
                                    require((method == "resolvePlayback" || method == "resolveDownload") && ++durationProbes <= 2) { "PERMISSION_DENIED" }
                                    val url = input.opt("url") as? String ?: error("INVALID_ARGUMENT")
                                    PluginResultValidator.validateUrlSyntax(url)
                                    PluginMediaFormats.check(url)
                                    broker.authorizeMediaUrl(url)
                                    com.lladlam.melox.core.audio.MediaStreamDurationProbe(app, broker.mediaClient())
                                        .durationMs(url, emptyMap(), timeoutMs = 1_500L) ?: JSONObject.NULL
                                } else if (operation.startsWith("lan.")) {
                                    require(plugin.manifest.usesLan)
                                    when (operation) {
                                        "lan.origin" -> origin?.toString() ?: JSONObject.NULL
                                        "lan.signedIn" -> origin?.let { runCatching { lan.credentialValue(it) != null }.getOrDefault(false) } ?: false
                                        "lan.sha256" -> {
                                            require(method == "uiAction")
                                            PluginPackageTrust.sha256(input.getString("value").toByteArray(Charsets.UTF_8))
                                        }
                                        "lan.signIn" -> {
                                            require(method == "uiAction")
                                            lan.signIn(requireNotNull(origin), input.getString("value")); JSONObject.NULL
                                        }
                                        "lan.signOut" -> {
                                            require(method == "uiAction" && lan.stamp() == lanStamp)
                                            lan.signOut(); JSONObject.NULL
                                        }
                                        else -> error("unsupported LAN operation")
                                    }
                                } else if (operation.startsWith("auth.")) {
                                    val auth = plugin.manifest.authentication ?: error("PERMISSION_DENIED")
                                    require(auth.type in setOf("apiToken", "session")) { "PERMISSION_DENIED" }
                                    when (operation) {
                                        "auth.pendingLogin" -> {
                                            require(sessionJar != null) { "PERMISSION_DENIED" }
                                            synchronized(loginJarLock) { pendingLogin ?: JSONObject.NULL }
                                        }
                                        "auth.setPendingLogin" -> {
                                            require(method == "uiAction" && sessionJar != null) { "PERMISSION_DENIED" }
                                            val state = input.opt("state") as? String ?: error("INVALID_ARGUMENT")
                                            require(state.toByteArray().size in 1..4096) { "INVALID_ARGUMENT" }
                                            synchronized(loginJarLock) { check(operationCurrent()); pendingLogin = state }
                                            JSONObject.NULL
                                        }
                                        "auth.loginReady" -> {
                                            require(method == "uiAction" && auth.type == "apiToken" && auth.header.equals("Cookie", true))
                                            synchronized(loginJarLock) { !loginJar[auth.prefix.removeSuffix("=")].isNullOrBlank() }
                                        }
                                        "auth.clearJar" -> {
                                            require(method in setOf("uiPage", "uiAction")) { "PERMISSION_DENIED" }
                                            clearJar()
                                            JSONObject.NULL
                                        }
                                        "auth.signOut" -> {
                                            require(method == "uiAction") { "PERMISSION_DENIED" }
                                            invocationAccounts?.activate(null)
                                            clearJar()
                                            pendingAccountRefresh.set(true)
                                            JSONObject.NULL
                                        }
                                        "auth.commitSession" -> {
                                            require(method == "uiAction") { "PERMISSION_DENIED" }
                                            val spec = input.getJSONObject("spec")
                                            val displayName = (spec.opt("displayName") as? String)?.trim()
                                                ?.takeIf { it.isNotEmpty() && it.length <= 120 } ?: error("INVALID_ARGUMENT")
                                            val accountId = (spec.opt("accountId") as? String)?.trim()?.takeIf { it.isNotEmpty() }
                                            val vault = requireNotNull(accounts)
                                            val collected = linkedMapOf<String, String>()
                                            spec.optJSONObject("fields")?.let { obj ->
                                                obj.keys().forEach { k ->
                                                    val v = obj.opt(k)
                                                    require(v is String) { "INVALID_ARGUMENT" }
                                                    collected[k] = v
                                                }
                                            }
                                            spec.optJSONObject("jarFields")?.let { mapping ->
                                                val jar = synchronized(loginJarLock) { loginJar.toMap() }
                                                mapping.keys().forEach { targetField ->
                                                    val cookieName = mapping.opt(targetField) as? String ?: error("INVALID_ARGUMENT")
                                                    val cookieVal = jar[cookieName]
                                                    if (cookieVal != null) collected[targetField] = cookieVal
                                                }
                                            }
                                            if (auth.type == "apiToken") {
                                                val tokenVal = collected["token"] ?: collected.values.firstOrNull { it.isNotEmpty() }
                                                    ?: error("AUTH_EXPIRED")
                                                vault.importTokenAndActivate(displayName, tokenVal, auth, accountId)
                                            } else {
                                                vault.importSessionAndActivate(displayName, collected, auth, accountId)
                                            }
                                            clearJar()
                                            pendingAccountRefresh.set(true)
                                            JSONObject.NULL
                                        }
                                        else -> error("unsupported auth operation")
                                    }
                                } else {
                                    require(input.opt("key") is String && (operation != "storage.set" || input.opt("value") is String)) { "invalid storage model" }
                                    storage.execute(operation, input.getString("key"), if (operation == "storage.set") input.getString("value") else null)
                                }
                            JSONObject().put("ok", true).put("value", value).toString().also { json ->
                                require(json.toByteArray(Charsets.UTF_8).size <= PluginIsolatedService.MAX_BYTES) {
                                    "host response exceeds IPC limit"
                                }
                            }
                        } catch (error: Exception) {
                            val code = PluginErrors.code(error).takeIf { it in PluginIpcPolicy.remoteErrors } ?: "NETWORK_REQUEST_FAILED"
                            JSONObject().put("ok", false).put("error", code).toString()
                        }
                        runCatching { remote.get()?.send(Message.obtain(null, PluginIsolatedService.HTTP_RESULT).apply {
                            arg1 = id
                            data = Bundle().apply { putString("json", response) }
                            data.putString("invocation", invocationId)
                        }) }
                    } }
                }
                PluginIsolatedService.LOG -> {
                    val level = message.data.getString("level").orEmpty()
                    if (++hostLogCount <= 32 && level in setOf("info", "warn", "error")) {
                        logEntries.add(LogEntry(level, if (plugin.manifest.authentication != null) "认证插件日志内容已隐藏" else "插件日志事件（内容未保留）"))
                        while (logEntries.size > 100) logEntries.pollFirst()
                    }
                }
            }
            } catch (_: Exception) {
                accepting.set(false)
                failure.set(IllegalStateException("INVALID_PLUGIN_IPC"))
                done.countDown()
            }
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                try {
                    val messenger = Messenger(binder)
                    remote.set(messenger)
                    check(operationCurrent()) { "CANCELLED" }
                    messenger.send(Message.obtain(null, PluginIsolatedService.INVOKE).apply {
                        replyTo = reply
                        data = Bundle().apply {
                            putString("script", plugin.script)
                            putString("method", method)
                            putString("args", args.toString())
                            putString("invocation", invocationId)
                            putBoolean("qishuiLyrics", carLyrics)
                            putBoolean("qishuiSearch", carSearch)
                            putBoolean("kugouPlaylist", kugouPrivate != null)
                            putBoolean("qqOwnedMembers", qqDetail && qqScope != null)
                            putBoolean("localBackgroundScan", PluginCapability.LocalMedia in plugin.manifest.capabilities &&
                                com.lladlam.melox.core.provider.local.LegacyLocalPlugin.supportsBackgroundScan(plugin.manifest.sourceId, plugin.archiveSha256))
                            val carAccount = if (lease == null && (carLibraryPin != null || method in setOf("resolvePlayback", "resolveDownload") &&
                                ReviewedQishuiMedia.authorized(plugin.manifest, plugin.archiveSha256) &&
                                ReviewedQishuiMedia.activeSession(app, invocationAccounts?.selected()) != null)) {
                                JSONObject().put("id", "qishui-car").put("displayName", "汽水车机").toString()
                            } else null
                            val youtubeAccount = if (youtubePrivateDetail) JSONObject().put("id", "youtube-channel")
                                .put("displayName", "YouTube Music").toString() else null
                            putString("account", lease?.account?.let {
                                JSONObject().put("id", it.id).put("displayName", it.displayName)
                                    .apply { it.accountId?.let { ext -> put("accountId", ext) } }.toString()
                            } ?: carAccount ?: youtubeAccount ?: "null")
                        }
                    })
                } catch (error: Exception) { failure.set(error); done.countDown() }
            }
            override fun onServiceDisconnected(name: ComponentName) {
                failure.set(IllegalStateException("plugin worker disconnected")); done.countDown()
            }
            override fun onNullBinding(name: ComponentName) {
                failure.set(IllegalStateException("plugin worker refused binding")); done.countDown()
            }
            override fun onBindingDied(name: ComponentName) {
                failure.set(IllegalStateException("plugin worker binding died")); done.countDown()
            }
        }
        var bound = false
        val cancel: () -> Unit = {
            accepting.set(false)
            failure.compareAndSet(null, IllegalStateException("CANCELLED"))
            done.countDown()
            runCatching { remote.get()?.send(Message.obtain(null, PluginIsolatedService.CANCEL).apply {
                data = Bundle().apply { putString("invocation", invocationId) }
            }) }
            Unit
        }
        interruptCall.set(cancel)
        try {
            check(operationCurrent()) { "CANCELLED" }
            bound = app.bindService(Intent(app, PluginIsolatedService::class.java), connection, Context.BIND_AUTO_CREATE)
            check(bound) { "cannot bind isolated plugin worker" }
            check(done.await(12, TimeUnit.SECONDS)) { "plugin call timed out" }
            check(operationCurrent()) { "plugin runtime is closed" }
            check(currentLease?.current?.invoke() != false) { "plugin linked account changed" }
            check(pendingAccountRefresh.get() || invocationAccounts?.sessionStamp() == selectedSession) { "plugin account changed" }
            check(stillCurrent?.invoke() != false) { "CANCELLED" }
            failure.get()?.let { throw it }
            val payload = (result.get() ?: error("plugin returned no result")).also { PluginJson.check(it) }
            if (carLyrics) check(qishuiLyrics.approved()) { "CANCELLED" }
            if (carSearchRevision != null) {
                check(carSearchCurrent()) { "CANCELLED" }
                qishuiSearch.finish(args, carSearch, selectedSession, carSearchRevision)
            }
            if (kugouPrivate != null) check(kugouPrivateDispatched.get() && kugouLibraryScope() == kugouScope) { "CANCELLED" }
            if (qqWrite) {
                check(qqPlaylistScope(method) == qqScope) { "CANCELLED" }
                return checkNotNull(qqWriteResult.get()) { "PERMISSION_DENIED" }.also { PluginJson.check(it) }
            }
            if (qqDetail) {
                if (qqScope != null) check(qqPlaylistScope(method) == qqScope) { "CANCELLED" }
                return ReviewedQQPlaylistWrite.verifyDetail(payload, qqMemberProof.get(), args).also { PluginJson.check(it) }
            }
            if (!nativeLibrary) return payload
            check(libraryCurrent() && (!youtubeLibrary ||
                com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeLibrary.binding.approved(plugin.archiveSha256))) { "CANCELLED" }
            // Account rows and editability are facts from the native response, not worker assertions.
            return requireNotNull(nativeLibraryResult.get()) { "PERMISSION_DENIED" }.also { PluginJson.check(it) }
        } finally {
            interruptCall.compareAndSet(cancel, null)
            accepting.set(false)
            if (bound) runCatching { app.unbindService(connection) }
            broker.close()
            active.compareAndSet(broker, null)
            http.shutdownNow()
            handlerThread.quitSafely()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        if (localMediaDelegate.isInitialized()) localMedia.close()
        clearJar()
        interruptCall.getAndSet(null)?.invoke()
        active.getAndSet(null)?.let { runCatching { it.close() } }
        val brokers = synchronized(media) { media.toList().also { media.clear() } }
        brokers.forEach { runCatching { it.close() } }
    }

    companion object {
        private val gate = ReentrantLock(true)

        internal fun <T> withWorkerGate(action: () -> T): T {
            gate.lockInterruptibly()
            try { return action() } finally { gate.unlock() }
        }
    }
}
