package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicTrack
import kotlin.math.abs

/**
 * Imports can spend time on remote libraries. Keep the local order, source, likes and removals
 * as they exist at commit time, and only append genuinely new remote recommendations.
 */
internal fun mergeImportedFavorites(
    before: List<MusicTrack>,
    current: List<MusicTrack>,
    imported: List<MusicTrack>,
): List<MusicTrack> {
    val currentIndex = FavoriteTrackIndex(current)
    val currentIds = current.map { it.id }.toHashSet()
    val removed = before.filterNot { it.id in currentIds || currentIndex.contains(it) }
    val removedIndex = FavoriteTrackIndex(removed)
    val removedIds = removed.map { it.id }.toHashSet()
    val additions = imported.filterNot { track ->
        track.id in currentIds || track.id in removedIds || currentIndex.contains(track) || removedIndex.contains(track)
    }
    return current + TrackAggregation.aggregate(additions).mapNotNull { it.recommendation?.track }
}

/** Index only narrows candidates; duration matching retains the existing favorite semantics. */
internal class FavoriteTrackIndex(tracks: List<MusicTrack>) {
    private val byKey = tracks.groupBy(TrackAggregation::keyOf)

    fun contains(track: MusicTrack): Boolean {
        val duration = track.durationMs?.takeIf { it > 0L }
        return byKey[TrackAggregation.keyOf(track)].orEmpty().any { candidate ->
            val candidateDuration = candidate.durationMs?.takeIf { it > 0L }
            duration == null || candidateDuration == null || abs(duration - candidateDuration) <= 10_000L
        }
    }
}
