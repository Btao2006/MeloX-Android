package com.lladlam.melox.core.plugin

import android.content.Context
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.provider.bilibili.BilibiliDirectedTrafficPolicy
import com.lladlam.melox.core.provider.bilibili.BilibiliPlaybackAssociation
import com.lladlam.melox.core.provider.bilibili.BilibiliPlaybackAssociationStore
import com.lladlam.melox.core.provider.bilibili.BilibiliProvider
import org.json.JSONObject

/** Keeps the original song identity intact; the reviewed worker gets only a validated physical media target. */
internal object ReviewedBilibiliMedia {
    private val identity = Regex("BV[A-Za-z0-9]{10}:[1-9][0-9]{0,15}")
    private fun identityOf(value: String) = value.takeIf(identity::matches)?.let { BilibiliProvider.parseIdentity(it) }

    fun trusted(manifest: PluginManifest, digest: String): Boolean = manifest.authentication?.let {
        LegacyAccountLink.approved(manifest.sourceId, digest, it) == MusicSource.Bilibili
    } == true

    data class Target(val id: String, val durationMs: Long?, val preferOfficial: Boolean) {
        fun json() = JSONObject().put("id", id).put("durationMs", durationMs).put("preferOfficial", preferOfficial)
    }
    data class Pin(val target: Target, val current: () -> Boolean)

    fun target(track: MusicTrack, association: BilibiliPlaybackAssociation?, preferOfficial: Boolean): Target {
        val (bvid, cid) = identityOf(track.id.value) ?: error("INVALID_ARGUMENT")
        val metadata = track.providerMetadata as? ProviderTrackMetadata.Bilibili
        require(metadata == null || metadata.bvid == bvid && metadata.cid == cid) { "INVALID_ARGUMENT" }
        if (association == null) return Target(track.id.value, track.durationMs?.takeIf { it in 1L..86_400_000L }, preferOfficial)
        require(association.originalBvid == bvid && association.originalCid == cid &&
            association.algorithmVersion == BilibiliPlaybackAssociationStore.AlgorithmVersion) { "CONFLICT" }
        val id = "${association.replacementBvid}:${association.replacementCid}"
        check(identityOf(id) != null) { "CONFLICT" }
        val duration = association.replacementCatalogDurationMs?.takeIf { it in 1L..86_400_000L }
            ?: association.consensusDurationMs.takeIf { it in 1L..86_400_000L }
        return Target(id, duration, preferOfficial)
    }

    fun pin(context: Context, track: MusicTrack, guard: () -> Boolean): Pin {
        val (bvid, cid) = identityOf(track.id.value) ?: error("INVALID_ARGUMENT")
        val revision = BilibiliPlaybackAssociationStore.revision(context)
        val association = BilibiliPlaybackAssociationStore.read(context, bvid, cid)
        val preferOfficial = BilibiliDirectedTrafficPolicy.isActive(context)
        fun current() = guard() && BilibiliDirectedTrafficPolicy.isActive(context) == preferOfficial &&
            BilibiliPlaybackAssociationStore.revision(context) == revision
        check(current()) { "CANCELLED" }
        return Pin(target(track, association, preferOfficial), ::current)
    }
}
