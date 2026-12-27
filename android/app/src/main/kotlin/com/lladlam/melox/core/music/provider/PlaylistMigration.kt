package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.model.TrackAvailability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

internal class PlaylistMigration(context: Context, private val registry: MusicProviderRegistry) {
    private val app = context.applicationContext
    private val accounts = ProviderAccountManager(app)
    data class Source(val id: SourceId, val name: String, val signedIn: Boolean)
    data class Result(
        val playlist: String,
        val target: String,
        val copied: Int,
        val unmatched: Int,
        val failed: Boolean,
    )

    fun sources(): List<Source> = providers().filter { provider ->
        provider is PlaylistTransferCapability ||
            (provider is PlaylistCapability && provider.supports(MusicCapability.Playlists) &&
                (provider is UserLibraryCapability && provider.supports(MusicCapability.Library) ||
                    provider.supports(MusicCapability.IndexedLocalLibrary) && provider is PlaylistWriteCapability))
    }.map(::source)

    fun targets(sourceId: SourceId?): List<Source> = providers().filter { provider ->
        provider.sourceId != sourceId && provider is SearchCapability &&
            provider.supports(MusicCapability.Search) &&
            (provider is PlaylistTransferCapability ||
                (provider is PlaylistCreateCapability && provider is PlaylistWriteCapability &&
                    (provider.sourceId.builtIn != null ||
                        provider.supports(MusicCapability.PlaylistCreate) && provider.supports(MusicCapability.PlaylistWrite))))
    }.map(::source)

    private fun providers() = registry.providers + registry.enabledDynamicProviders()

    private fun source(provider: MusicProvider) = Source(
        provider.sourceId, provider.displayName,
        if (provider is PlaylistTransferCapability) provider.transferSignedIn()
        else provider.sourceId.builtIn?.let { accounts.state(it).loggedIn } ?: true,
    )

    suspend fun playlists(source: SourceId): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val lifetimes = registry.providerLifetimes()
        val provider = registry.require(source)
        fun current() = lifetimes.unchanged(source, registry.providerLifetimes()) && registry[source] === provider
        if (provider is PlaylistTransferCapability) return@withContext provider.bindTransfer().playlists()
            .also { rows -> check(current() && rows.all { it.id.sourceId == source }) }
        val playlists = linkedMapOf<MusicResourceId, MusicPlaylistSummary>()
        var page = 1
        do {
            val result = if (provider is UserLibraryCapability) provider.userPlaylists(page++, PageSize)
                else (provider as PlaylistWriteCapability).writablePlaylists(page++, PageSize)
            check(current() && result.items.all { it.id.sourceId == source })
            val before = playlists.size
            result.items.forEach { playlists[it.id] = it }
            check(!result.hasMore || playlists.size > before) { "Playlist pagination did not advance" }
        } while (result.hasMore)
        playlists.values.toList()
    }

    suspend fun migrate(
        source: SourceId,
        playlists: List<MusicPlaylistSummary>,
        targets: List<Source>,
        onResult: suspend (Result) -> Unit,
    ) = withContext(Dispatchers.IO) {
        require(targets.all { it.id != source })
        val lifetimes = registry.providerLifetimes()
        fun unchanged(id: SourceId) = lifetimes.unchanged(id, registry.providerLifetimes())
        val sourceProvider = registry[source]
        val sourceTransfer = (sourceProvider as? PlaylistTransferCapability)?.bindTransfer()
        val destinations = targets.associate { target -> target.id to registry[target.id]?.let { provider ->
            val stillSelected = { unchanged(target.id) && registry[target.id] === provider }
            val writer = attempt { (provider as? PlaylistTransferCapability)?.bindTransfer() ?:
                (provider as? PlaylistTransferDestination)?.bindDestination(stillSelected) }
            provider to writer
        } }
        for (playlist in playlists.distinctBy { it.id }) {
            currentCoroutineContext().ensureActive()
            fun sourceCurrent() = sourceProvider != null && unchanged(source) && registry[source] === sourceProvider &&
                sourceTransfer?.current() != false && playlist.id.sourceId == source
            val tracks = sourceProvider?.let { provider -> attempt {
                check(sourceCurrent())
                (sourceTransfer?.tracks(playlist) ?: tracks(provider, playlist)).also { check(sourceCurrent()) }
            } }
            for (target in targets.distinctBy { it.id }) {
                currentCoroutineContext().ensureActive()
                var copied = 0
                var unmatched = 0
                val completed = tracks != null && attempt {
                    val (provider, writer) = checkNotNull(destinations[target.id])
                    val transfer = checkNotNull(writer) { "目标不支持绑定账号的歌单迁移" }
                    fun current() = sourceCurrent() && unchanged(target.id) && registry[target.id] === provider && transfer.current()
                    check(current())
                    val search = provider as SearchCapability
                    val matched = mutableMapOf<MusicResourceId, MusicTrack?>()
                    val destination = transfer.createDestination(playlist.title)
                    check(current())
                    require(destination.id.sourceId == target.id)
                    for (track in tracks) {
                        currentCoroutineContext().ensureActive()
                        check(current())
                        val key = track.id
                        if (key !in matched) {
                            val query = if (provider.supports(MusicCapability.IndexedLocalLibrary)) track.title
                                else "${track.title} ${track.artists.firstOrNull()?.name.orEmpty()}".trim()
                            matched[key] = migrationMatch(
                                track, search.searchSongs(query, pageSize = 20).items.filter { it.id.sourceId == target.id },
                            )
                        }
                        check(current())
                        val match = matched[key]
                        if (match == null) {
                            unmatched++
                            continue
                        }
                        currentCoroutineContext().ensureActive()
                        check(current())
                        transfer.append(match, destination)
                        check(current())
                        copied++
                    }
                    true
                } == true
                onResult(Result(playlist.title, target.name, copied, unmatched, failed = !completed))
            }
        }
    }

    private suspend fun tracks(provider: MusicProvider, playlist: MusicPlaylistSummary): List<MusicTrack> {
        val reader = provider as PlaylistCapability
        val tracks = mutableListOf<MusicTrack>()
        val seenPages = hashSetOf<List<MusicResourceId>>()
        var page = 1
        do {
            check(registry[provider.sourceId] === provider)
            currentCoroutineContext().ensureActive()
            val result = reader.playlistDetail(playlist, page++, PageSize)
            val more = result.hasMore ?: result.total?.let { tracks.size + result.tracks.size < it }
                ?: (result.tracks.size == PageSize)
            check(!more || (result.tracks.isNotEmpty() && seenPages.add(result.tracks.map { it.id }))) {
                "Playlist track pagination did not advance"
            }
            tracks.addAll(result.tracks)
        } while (more)
        return tracks
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val PageSize = 50
    }
}

internal fun migrationMatch(track: MusicTrack, candidates: List<MusicTrack>): MusicTrack? {
    val title = TrackAggregation.normalize(track.title)
    val artist = track.artists.firstOrNull()?.name?.let(TrackAggregation::normalizeArtist)
    val duration = track.durationMs?.takeIf { it > 0 }
    val isrc = track.isrc?.takeIf(String::isNotBlank)
    return candidates.asSequence()
        .filter { it.availability == TrackAvailability.Playable || it.availability == TrackAvailability.Unknown }
        .mapNotNull { candidate ->
            val candidateIsrc = candidate.isrc?.takeIf(String::isNotBlank)
            if (isrc != null && candidateIsrc != null) {
                return@mapNotNull if (isrc.equals(candidateIsrc, ignoreCase = true)) candidate to 0L else null
            }
            val candidateArtist = candidate.artists.firstOrNull()?.name?.let(TrackAggregation::normalizeArtist)
            if (title.isBlank() || artist.isNullOrBlank() || TrackAggregation.normalize(candidate.title) != title ||
                candidateArtist != artist) return@mapNotNull null
            val candidateDuration = candidate.durationMs?.takeIf { it > 0 }
            val delta = if (duration != null && candidateDuration != null) abs(duration - candidateDuration) else 3_001L
            if (delta > 3_000L && candidateDuration != null && duration != null) null else candidate to (delta + 1)
        }
        .minByOrNull { it.second }?.first
}
