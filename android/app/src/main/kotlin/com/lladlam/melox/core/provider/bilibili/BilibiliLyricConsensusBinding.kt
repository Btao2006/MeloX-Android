package com.lladlam.melox.core.provider.bilibili

import android.content.Context
import com.lladlam.melox.core.lyrics.commitLyricAssociation
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import com.lladlam.melox.core.music.provider.searchFirstTrackPage
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider

/** No playlist/file/transport access. Evidence may propose only a same-source physical identity.
 * The app-owned association store remains the sole writer and owns its original key format. */
internal fun interface BilibiliLyricConsensusBinding {
    suspend fun verify(canonical: BilibiliTitleCandidate, observations: List<BilibiliLyricSourceResult>): Boolean
}

internal fun bindBilibiliLyricConsensus(context: Context, registry: MusicProviderRegistry, id: MusicResourceId,
    duration: Long, optInStillEnabled: () -> Boolean): BilibiliLyricConsensusBinding? {
    if (!optInStillEnabled() || duration <= 0L) return null
    val source = id.sourceId
    val builtIn = source.builtIn == MusicSource.Bilibili
    if (!builtIn && source != LegacyBilibiliLyricLookup.route.source) return null
    val original = parseBilibiliMediaIdentity(id.value) ?: return null
    val provider = registry[source] ?: return null
    if (provider.sourceId != source || (!builtIn && provider !is PluginMusicProvider)) return null
    val app = context.applicationContext
    val generation = registry.generation
    val authRevision = BilibiliSessionStore.revision(app)
    val storeRevision = BilibiliPlaybackAssociationStore.revision(app)
    val vault = if (builtIn) null else PluginAccountVault(app, source)
    val account = vault?.sessionStamp()
    fun current() = optInStillEnabled() && registry.generation == generation && registry[source] === provider &&
        BilibiliSessionStore.revision(app) == authRevision && vault?.sessionStamp() == account &&
        BilibiliPlaybackAssociationStore.revision(app) == storeRevision
    return BilibiliLyricConsensusBinding { term, observations ->
        val consensus = BilibiliLyricAlignment.consensus(observations)
        if (consensus == null || !BilibiliLyricAlignment.audioClearlyMismatches(duration, consensus))
            return@BilibiliLyricConsensusBinding false
        commitLyricAssociation(::current, propose = {
            val query = listOfNotNull(term.title, term.artist).filter(String::isNotBlank).joinToString(" ")
            val rows = readLyricReplacementCandidates { provider.searchFirstTrackPage(query, pageSize = 20) }
            val track = BilibiliLyricAlignment.selectReplacement(rows, id, term.title, term.artist, consensus)?.track
                ?: return@commitLyricAssociation null
            if (track.id.sourceId != source || track.id == id) return@commitLyricAssociation null
            val physical = parseBilibiliMediaIdentity(track.id.value) ?: return@commitLyricAssociation null
            BilibiliPlaybackAssociation(original.first, original.second, physical.first, physical.second,
                term.title, consensus, track.durationMs)
        }, commit = { proposal, guard -> BilibiliPlaybackAssociationStore.writeIfCurrent(app,proposal,guard) })
    }
}
