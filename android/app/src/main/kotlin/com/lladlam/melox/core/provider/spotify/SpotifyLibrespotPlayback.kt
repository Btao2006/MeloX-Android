package com.lladlam.melox.core.provider.spotify

import android.content.Context
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import com.google.protobuf.ByteString
import com.spotify.Authentication
import com.spotify.connectstate.Connect
import com.spotify.metadata.Metadata
import com.lladlam.melox.core.music.model.AudioQualityTier
import xyz.gianlu.librespot.audio.format.AudioQualityPicker
import xyz.gianlu.librespot.core.Session
import xyz.gianlu.librespot.metadata.TrackId

/**
 * Wraps librespot-java for MeloX: Spotify playback over the Access Point.
 *
 * librespot-java is deprecated upstream but still fully functional for the
 * playback path MeloX needs. The session is created lazily on first connect
 * and reused for the lifetime of the process. Credentials are persisted so
 * a reconnect after process death does not require re-OAuth.
 *
 */
class SpotifyLibrespotPlayback private constructor(
    private val context: Context,
    private val clientId: String,
) {
    private val credentialsDir: File = File(context.filesDir, "librespot").apply { mkdirs() }
    private val credentialsFile = File(credentialsDir, "credentials.json")
    private val playbackCacheDir = File(credentialsDir, "tracks").apply { mkdirs() }
    /** Which account the stored librespot credentials belong to. */
    private val accountMarkerFile = File(credentialsDir, "account.id")
    @Volatile private var session: Session? = null
    @Volatile private var sessionAccountId: String? = null
    private val connectionLock = Any()
    private val trackLocks = Array(64) { Any() }

    val isConnected: Boolean get() = session != null

    internal suspend fun connect(expected: SpotifySession): Session = withContext(Dispatchers.IO) {
        require(expected.accountId.isNotBlank() && expected.accessToken.isNotBlank()) { "Spotify 账号未验证" }
        val caller = currentCoroutineContext()
        synchronized(connectionLock) {
            fun verify() {
                caller.ensureActive()
                check(SpotifySessionStore.read(context) == expected) { "Spotify 账号已切换" }
            }
            verify()
            session?.takeIf { sessionAccountId == expected.accountId }?.let { return@synchronized it }
            if (session != null) invalidate()
            val stored = runCatching { accountMarkerFile.readText() }.getOrNull()
            val useStored = credentialsFile.isFile && stored == expected.accountId
            if (!useStored) {
                check(!credentialsFile.exists() || credentialsFile.delete())
                runCatching { playbackCacheDir.listFiles()?.forEach(File::deleteRecursively) }
            }
            val config = Session.Configuration.Builder()
                .setCacheEnabled(true).setCacheDir(credentialsDir)
                .setStoreCredentials(true).setStoredCredentialsFile(credentialsFile).build()
            val builder = Session.Builder(config).setDeviceType(Connect.DeviceType.SMARTPHONE)
                .setDeviceName("MeloX").setDeviceId(deviceId)
            if (useStored) builder.stored(credentialsFile)
            else builder.credentials(Authentication.LoginCredentials.newBuilder()
                .setTyp(Authentication.AuthenticationType.AUTHENTICATION_SPOTIFY_TOKEN)
                .setAuthData(ByteString.copyFromUtf8(expected.accessToken)).build())
            val created = builder.create()
            try {
                verify()
                accountMarkerFile.writeText(expected.accountId)
                session = created
                sessionAccountId = expected.accountId
                created
            } catch (e: Throwable) {
                runCatching { created.close() }
                runCatching { credentialsFile.delete(); accountMarkerFile.delete() }
                throw e
            }
        }
    }

    /** Disconnect and clear the in-memory session. */
    fun disconnect() {
        synchronized(connectionLock) {
            val existing = session ?: return
            session = null
            sessionAccountId = null
            runCatching { existing.close() }
        }
    }

    /**
     * Fully invalidate the playback identity: close the session and delete the
     * stored credentials plus the account scoped audio cache. Used on logout
     * and when the Spotify account changes.
     */
    fun invalidate() {
        synchronized(connectionLock) {
            val existing = session
            session = null
            sessionAccountId = null
            runCatching { existing?.close() }
            runCatching { credentialsFile.delete() }
            runCatching { accountMarkerFile.delete() }
            runCatching { playbackCacheDir.listFiles()?.forEach(File::deleteRecursively) }
        }
    }

    /** Cache hit and publication must both belong to the still-current, authorized connection. */
    internal suspend fun resolveToFile(trackId: String, expected: SpotifySession, requested: AudioQualityTier? = null,
        current: () -> Boolean = { true }): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(trackId.matches(Regex("[A-Za-z0-9]{22}")))
            val caller = currentCoroutineContext()
            val active = synchronized(connectionLock) {
                check(sessionAccountId == expected.accountId && SpotifySessionStore.read(context) == expected)
                checkNotNull(session) { "Spotify session 未连接" }
            }
            fun verify() {
                caller.ensureActive()
                check(current() && session === active && sessionAccountId == expected.accountId && SpotifySessionStore.read(context) == expected) {
                    "Spotify 账号已切换"
                }
            }
            val scopedDir = File(playbackCacheDir, scopedCacheKey(expected.accountId))
            val destination = File(scopedDir, cacheFileName(trackId, requested))
            synchronized(trackLocks[trackId.hashCode() and 63]) {
                synchronized(connectionLock) {
                    verify()
                    if (destination.isFile && destination.length() > 0L) return@runCatching destination
                    check(scopedDir.isDirectory || scopedDir.mkdirs())
                }
                val playableId = TrackId.fromUri("spotify:track:$trackId")
                val loaded = active.contentFeeder().load(playableId,
                    AudioQualityPicker { files ->
                        if (requested == null) files.firstOrNull() else pickFormat(files, requested)
                            ?: throw IOException("没有符合请求音质的 Spotify 音频格式")
                    }, false, null)
                val temporary = File.createTempFile("$trackId.", ".part", scopedDir)
                try {
                    loaded.`in`.stream().use { input ->
                        temporary.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                caller.ensureActive()
                                verify()
                                val count = input.read(buffer)
                                verify()
                                if (count < 0) break
                                if (count > 0) output.write(buffer, 0, count)
                            }
                        }
                    }
                    synchronized(connectionLock) {
                        verify()
                        if (temporary.length() <= 0 || !temporary.renameTo(destination)) throw IOException("cannot publish Spotify audio cache")
                    }
                } finally { temporary.delete() }
                destination
            }
        }
    }

    companion object {
        private var shared: SpotifyLibrespotPlayback? = null
        @Synchronized internal fun get(context: Context, clientId: String): SpotifyLibrespotPlayback {
            shared?.let { if (it.clientId == clientId) return it else it.invalidate() }
            return SpotifyLibrespotPlayback(context.applicationContext, clientId).also { shared = it }
        }
        @Synchronized internal fun clear(context: Context) {
            shared?.invalidate()
            val dir = File(context.applicationContext.filesDir, "librespot")
            runCatching { File(dir, "credentials.json").delete() }
            runCatching { File(dir, "account.id").delete() }
            runCatching { File(dir, "tracks").listFiles()?.forEach(File::deleteRecursively) }
        }
        internal fun cacheFileName(trackId: String, requested: AudioQualityTier?): String {
            require(trackId.matches(Regex("[A-Za-z0-9]{22}")))
            val suffix = if (requested == null) "" else if (requested == AudioQualityTier.Standard) "-standard" else "-high"
            return "$trackId$suffix.audio"
        }

        internal fun pickFormat(files: List<Metadata.AudioFile>, requested: AudioQualityTier): Metadata.AudioFile? {
            val ranks = buildList {
                if (requested != AudioQualityTier.Standard) add(Metadata.AudioFile.Format.OGG_VORBIS_320)
                add(Metadata.AudioFile.Format.OGG_VORBIS_160)
                add(Metadata.AudioFile.Format.OGG_VORBIS_96)
            }
            return ranks.firstNotNullOfOrNull { format -> files.firstOrNull { it.format == format } }
        }

        internal fun scopedCacheKey(accountId: String): String {
            require(accountId.isNotBlank())
            return com.lladlam.melox.core.plugin.PluginPackageTrust.sha256(accountId.toByteArray(Charsets.UTF_8))
        }
    }

    private val deviceId: String by lazy {
        MessageDigest.getInstance("SHA-1")
            .digest("melox:$clientId".toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
