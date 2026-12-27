package com.lladlam.melox.core.plugin

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.lladlam.melox.core.provider.kugou.*
import com.lladlam.melox.core.network.MeloXHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Signing, device registration and entitlement remain in the existing native transport.
 * The reviewed worker can only request that transport for the exact resource it was given. */
internal object ReviewedKugouMedia {
    private val hash = Regex("[A-Fa-f0-9]{32}")
    private val number = Regex("[1-9][0-9]{0,18}")
    private val mediaHeaders = setOf("referer", "user-agent", "accept", "accept-encoding")
    fun source(manifest: PluginManifest, digest: String): MusicSource? {
        val policy = manifest.authentication ?: return null
        return LegacyAccountLink.approved(manifest.sourceId, digest, policy)?.takeIf {
            it in setOf(MusicSource.Kugou, MusicSource.KugouLite) && digest in ReviewedMigrationPackages.approved(it)
        }
    }
    internal fun checkReference(original: MusicTrack, reference: org.json.JSONObject, method: String) {
        BoundMediaReference.requireLegacy(reference, original.id.value, method)
        val returnedId = original.id.value
        require(hash.matches(returnedId) || returnedId.matches(Regex("[1-9][0-9]{0,31}"))) { "PERMISSION_DENIED" }
    }
    private fun matches(lease: PluginAccountVault.Lease, session: KugouSession): Boolean = session.isLoggedIn &&
        lease.fields["userid"] == session.userId.toString() && lease.fields["token"] == session.token &&
        lease.fields["mid"] == session.mid && lease.fields["dfid"] == session.dfid.ifBlank { "-" }

    suspend fun resolve(context: Context, manifest: PluginManifest, archive: String, track: MusicTrack,
        quality: AudioQualityTier, download: Boolean, guard: () -> Boolean,
        allowUrl: (String) -> Boolean): PlaybackResolution = withContext(Dispatchers.IO) {
        val source = source(manifest, archive) ?: error("PERMISSION_DENIED")
        val lite = source == MusicSource.KugouLite
        require(track.id.sourceId == manifest.sourceId && hash.matches(track.id.value))
        if (track.availability in setOf(TrackAvailability.Unavailable, TrackAvailability.PreviewOnly)) return@withContext PlaybackResolution.Unavailable()
        val vault = PluginAccountVault(context, manifest.sourceId)
        val lease = vault.lease(archive) ?: return@withContext PlaybackResolution.LoginRequired
        require(lease.policy == manifest.authentication && lease.current()) { "AUTH_EXPIRED" }
        val vaultStamp = lease.selectionStamp
        val legacy = if (lite) KugouSessionStore.readLite(context) else KugouSessionStore.read(context)
        val uid = lease.fields["userid"]?.toLongOrNull()?.takeIf { it > 0 } ?: error("AUTH_EXPIRED")
        val token = lease.fields["token"]?.takeIf(String::isNotBlank) ?: error("AUTH_EXPIRED")
        val mid = lease.fields["mid"] ?: error("AUTH_EXPIRED")
        val dfid = lease.fields["dfid"] ?: error("AUTH_EXPIRED")
        val seed = if (lease.linkedFingerprint != null) {
            check(matches(lease, legacy)) { "AUTH_EXPIRED" }
            legacy
        } else legacy.copy(userId = uid, token = token, mid = mid, dfid = dfid, vipToken = "", vipType = 0,
            auth = "", vipActive = false, vipExpiresAtEpochSeconds = 0L, superVip = false, freeListenEligible = false)
        fun current() = guard() && vault.sessionStamp() == vaultStamp && lease.current() &&
            lease.expiresAt?.let { it > System.currentTimeMillis() } != false
        var working = seed
        fun session(): KugouSession { check(current()) { "CANCELLED" }; return working }
        val meta = (track.providerMetadata as? ProviderTrackMetadata.Kugou)?.also {
            require(it.hash.equals(track.id.value, ignoreCase = true))
        }
        val album = meta?.albumId ?: track.album?.id?.takeIf { it.sourceId == manifest.sourceId }?.value
        val member = meta?.albumAudioId ?: track.albumTrackId?.takeIf(number::matches)?.toLongOrNull()
        val input = track.copy(id = MusicResourceId(source, track.id.value), providerMetadata = ProviderTrackMetadata.Kugou(
            track.id.value, member?.takeIf { it > 0 }, album?.takeIf(number::matches)))
        val transport = MeloXHttpClient.shared.newBuilder().followRedirects(false).followSslRedirects(false).build()
        val result = if (lite) {
            KugouLiteApiClient(::session, httpClient = transport, persistAuth = { working = working.copy(auth = it) },
                persistDfid = { working = working.copy(dfid = it) }).resolvePlayback(input, quality, requireAuthorized = true)
        } else KugouApiClient(::session, httpClient = transport).resolvePlayback(input, quality, requireAuthorized = true)
        check(current()) { "CANCELLED" }
        when (result) {
            is PlaybackResolution.Playable -> {
                if (result.requestedQuality != quality || result.credentialReference != null || result.actualQuality == null ||
                    result.actualQuality.ordinal > quality.ordinal || result.expiresAtEpochMs?.let { it <= System.currentTimeMillis() } == true ||
                    !allowUrl(result.url)) return@withContext PlaybackResolution.Unavailable()
                result.copy(requestHeaders = result.requestHeaders.filterKeys { it.lowercase(java.util.Locale.ROOT) in mediaHeaders },
                    nativeMediaCurrent = { current() && result.expiresAtEpochMs?.let { it > System.currentTimeMillis() } != false })
            }
            is PlaybackResolution.Preview -> if (!download && allowUrl(result.url))
                result.copy(requestHeaders = result.requestHeaders.filterKeys { it.lowercase(java.util.Locale.ROOT) in mediaHeaders },
                    nativeMediaCurrent = ::current)
                else PlaybackResolution.Unavailable()
            else -> result
        }
    }
}
