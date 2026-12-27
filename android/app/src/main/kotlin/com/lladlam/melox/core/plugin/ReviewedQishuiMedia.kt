package com.lladlam.melox.core.plugin

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.provider.qishui.QishuiApiClient
import com.lladlam.melox.core.provider.qishui.QishuiCarClient
import com.lladlam.melox.core.provider.qishui.QishuiSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Car credentials remain in the native account. PC cookie slots never authorize the car transport. */
internal object ReviewedQishuiMedia {
    fun authorized(manifest: PluginManifest, digest: String): Boolean = manifest.authentication?.let {
        LegacyAccountLink.approved(manifest.sourceId, digest, it) == MusicSource.Qishui &&
            PluginCapability.SessionAdapter in manifest.capabilities
    } == true

    internal fun acceptsTicket(selected: String?, ticket: String, userId: String, expiresAt: Long, now: Long): Boolean =
        selected.isNullOrBlank() && ticket.isNotBlank() && userId.isNotBlank() && (expiresAt == 0L || expiresAt > now)

    fun activeSession(context: Context, selected: String?) = if (!selected.isNullOrBlank()) null else
        QishuiSessionStore.read(context).takeIf { acceptsTicket(selected, it.ticket, it.userId, it.ticketExpiresAt, System.currentTimeMillis()) }

    /** Persistent task ownership, not an authorization grant. Never expose credential material. */
    fun taskIdentity(context: Context, manifest: PluginManifest, digest: String, selected: String?): String? {
        if (!selected.isNullOrBlank() || !authorized(manifest, digest)) return null
        val s = QishuiSessionStore.read(context)
        if (s.ticket.isBlank()) return null
        return PluginPackageTrust.sha256("${s.userId}\n${s.ticket}\n${s.ticketExpiresAt}\n${s.carDeviceId}".toByteArray())
    }

    suspend fun resolve(context: Context, manifest: PluginManifest, digest: String, track: MusicTrack,
        quality: AudioQualityTier, download: Boolean, guard: () -> Boolean, allowUrl: (String) -> Boolean): PlaybackResolution =
        withContext(Dispatchers.IO) {
            require(authorized(manifest, digest) && track.id.sourceId == manifest.sourceId &&
                track.id.value.matches(Regex("[1-9][0-9]{0,31}"))) { "PERMISSION_DENIED" }
            if (track.availability in setOf(TrackAvailability.PreviewOnly, TrackAvailability.Unavailable))
                return@withContext PlaybackResolution.Unavailable()
            val vault = PluginAccountVault(context, manifest.sourceId)
            val before = activeSession(context, vault.selected()) ?: return@withContext PlaybackResolution.LoginRequired
            fun current() = guard() && activeSession(context, vault.selected()) == before
            check(current()) { "CANCELLED" }
            fun session() = before.also { check(current()) { "CANCELLED" } }
            val transport = com.lladlam.melox.core.network.MeloXHttpClient.shared.newBuilder()
                .followRedirects(false).followSslRedirects(false).build()
            val client = QishuiCarClient(::session, { before.carDeviceId }, httpClient = transport, context = context)
            val builtIn = track.copy(id = MusicResourceId(MusicSource.Qishui, track.id.value))
            val audio = client.audio(builtIn, quality, strictMetadata = true) ?: return@withContext PlaybackResolution.Unavailable()
            check(current()) { "CANCELLED" }
            if (!allowUrl(audio.url) || audio.expiresAtMs?.let { it <= System.currentTimeMillis() } == true)
                return@withContext PlaybackResolution.Unavailable()
            val headers = mapOf("Referer" to "https://www.douyin.com/", "User-Agent" to QishuiApiClient.WebAgent)
            fun mediaCurrent() = current() && audio.expiresAtMs?.let { it > System.currentTimeMillis() } != false
            if (audio.preview) return@withContext if (download) PlaybackResolution.Unavailable()
                else PlaybackResolution.Preview(audio.url, audio.durationMs, headers, ::mediaCurrent)
            val tier = audio.tier ?: return@withContext PlaybackResolution.Unavailable()
            if (tier > quality || (audio.bitrate <= 0 && audio.format.isNullOrBlank())) return@withContext PlaybackResolution.Unavailable()
            PlaybackResolution.Playable(audio.url, headers, quality, tier, audio.bitrate.takeIf { it > 0 }, audio.format, audio.expiresAtMs, nativeMediaCurrent = ::mediaCurrent)
        }
}
