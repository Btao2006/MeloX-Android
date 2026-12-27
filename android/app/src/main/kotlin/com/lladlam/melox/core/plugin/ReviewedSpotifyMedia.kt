package com.lladlam.melox.core.plugin

import android.content.Context
import android.net.Uri
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.lladlam.melox.core.provider.spotify.*
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Runs only the existing authorized native engine for an explicitly linked Spotify account. */
internal object ReviewedSpotifyMedia {
    val binding = Binding(MusicSource.Spotify, "org.melox.spotify", Regex("[A-Za-z0-9]{22}"),
        ReviewedMigrationPackages.approved(MusicSource.Spotify), "legacy_authorized_media")

    fun trusted(manifest: PluginManifest, digest: String): Boolean = manifest.authentication?.let {
        LegacyAccountLink.approved(manifest.sourceId, digest, it) == MusicSource.Spotify
    } == true

    fun checkReference(track: MusicTrack, reference: JSONObject, method: String) {
        BoundMediaReference.requireLegacy(reference, track.id.value, method)
        require(track.id.sourceId == binding.source && binding.accepts(track.id.value)) { "PERMISSION_DENIED" }
    }

    data class Pin(val session: SpotifySession, val clientId: String, val current: () -> Boolean)

    fun acceptsLinked(session: SpotifySession, token: String, linkedFingerprint: String?, now: Long): Boolean =
        session.accountId.isNotBlank() && session.accessToken.isNotBlank() && session.expiresAtEpochMs > now &&
            session.accessToken == token && linkedFingerprint == PluginPackageTrust.sha256(session.accountId.toByteArray(Charsets.UTF_8))

    fun capture(context: Context, manifest: PluginManifest, digest: String, guard: () -> Boolean): Pin? {
        if (!trusted(manifest, digest)) return null
        binding.initialize(context)
        if (!binding.approved(digest) || !guard()) return null
        val vault = PluginAccountVault(context, manifest.sourceId)
        val lease = vault.lease(digest) ?: return null
        if (lease.policy != manifest.authentication) return null
        val session = SpotifySessionStore.read(context)
        val clientId = SpotifyClientConfig.effective(context)
        if (!acceptsLinked(session, lease.token, lease.linkedFingerprint, System.currentTimeMillis()) || clientId.isBlank()) return null
        fun current() = guard() && binding.approved(digest) && lease.current() &&
            vault.sessionStamp() == lease.selectionStamp && SpotifySessionStore.read(context) == session &&
            SpotifyClientConfig.effective(context) == clientId && session.expiresAtEpochMs > System.currentTimeMillis()
        if (!current()) return null
        return Pin(session, clientId, ::current)
    }

    internal fun exactCacheFile(base: File, file: File, accountId: String, trackId: String, requested: AudioQualityTier): Boolean {
        if (accountId.isBlank() || !binding.accepts(trackId)) return false
        return runCatching {
            val directory = File(base.canonicalFile, "${SpotifyLibrespotPlayback.scopedCacheKey(accountId)}")
            val expected = File(directory, SpotifyLibrespotPlayback.cacheFileName(trackId, requested))
            file.canonicalFile == expected && expected.isFile && expected.length() > 0L
        }.getOrDefault(false)
    }

    suspend fun resolve(context: Context, track: MusicTrack, requested: AudioQualityTier, pin: Pin): PlaybackResolution =
        withContext(Dispatchers.IO) {
            require(track.id.sourceId == binding.source && binding.accepts(track.id.value)) { "INVALID_ARGUMENT" }
            if (track.availability in setOf(TrackAvailability.PreviewOnly, TrackAvailability.Unavailable)) return@withContext PlaybackResolution.Unavailable()
            check(pin.current()) { "CANCELLED" }
            val engine = SpotifyLibrespotPlayback.get(context, pin.clientId)
            val file = try {
                engine.connect(pin.session)
                check(pin.current()) { "CANCELLED" }
                engine.resolveToFile(track.id.value, pin.session, requested, pin.current).getOrThrow()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                check(pin.current()) { "CANCELLED" }
                return@withContext PlaybackResolution.Unavailable("Spotify 原生授权音频不可用")
            }
            val base = File(context.filesDir, "librespot/tracks")
            fun current() = pin.current() && exactCacheFile(base, file, pin.session.accountId, track.id.value, requested)
            check(current()) { "CANCELLED" }
            val facts = SpotifyMediaFacts.read(file)
            check(current()) { "CANCELLED" }
            val tier = facts.tier ?: return@withContext PlaybackResolution.Unavailable("无法确认 Spotify 文件实际音质")
            val format = facts.format ?: return@withContext PlaybackResolution.Unavailable("无法确认 Spotify 文件实际编码")
            if (tier > requested) return@withContext PlaybackResolution.Unavailable("Spotify 文件音质超出请求档位")
            PlaybackResolution.Playable(Uri.fromFile(file).toString(), requestedQuality = requested, actualQuality = tier,
                bitrate = facts.bitrate, format = format, nativeMediaCurrent = ::current, nativeSpotifyFile = file)
        }

    fun authorizedFile(source: SourceId, playable: PlaybackResolution.Playable): File? {
        if (source != binding.source || playable.credentialReference != null || playable.nativeMediaCurrent?.invoke() != true) return null
        return playable.nativeSpotifyFile?.takeIf { Uri.fromFile(it).toString() == playable.url }
    }
}
