package com.lladlam.melox.core.music.provider

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MeloXTrackJson
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.rank
import com.lladlam.melox.core.provider.netease.toLegacyNeteaseFavorite
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * App-owned "我喜欢" playlist. It is intentionally independent of every
 * provider account: an item can be added from any source and is persisted with
 * its full [MusicTrack] metadata so playback still works after a restart.
 */
object MeloXUnifiedFavorites {
    const val PlaylistId = UnifiedFavoritesPlaylistId
    /** Stable negative id used by the legacy Library UI, which keys rows by Long. */
    const val LegacyPlaylistId: Long = -0x4D454C4F58L

    private const val PreferencesName = "melox_unified_favorites"
    private const val KeyEnabled = "enabled"
    private const val KeyInitialized = "initialized"
    private const val KeyTracks = "tracks"
    private const val KeyTracksCorruptBackup = "tracks_corrupt_backup"
    private const val DurationToleranceMs = 10_000L

    private val revisionState = mutableIntStateOf(0)
    private val writeLock = Any()
    private val snapshotCache = java.util.WeakHashMap<Context, FavoriteSnapshot>()

    private data class FavoriteSnapshot(
        val raw: String,
        val tracks: List<MusicTrack>,
        val index: FavoriteTrackIndex,
    )

    /** Observable for Compose screens that need to refresh their copy. */
    val revision: Int get() = revisionState.intValue

    data class Failure(val source: MusicSource, val message: String)
    data class Report(val total: Int, val failures: List<Failure>)

    fun enabled(context: Context): Boolean =
        initialized(context) && prefs(context).getBoolean(KeyEnabled, false)

    fun initialized(context: Context): Boolean =
        prefs(context).getBoolean(KeyInitialized, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        if (enabled && !initialized(context)) return
        prefs(context).edit().putBoolean(KeyEnabled, enabled).apply()
        bumpRevision()
    }

    fun playlistSummary(context: Context): MusicPlaylistSummary? {
        if (!enabled(context)) return null
        val tracks = tracks(context)
        return MusicPlaylistSummary(
            id = MusicResourceId(MusicSource.Local, PlaylistId),
            title = "我喜欢",
            artworkUrl = tracks.firstNotNullOfOrNull { it.artworkUrl?.takeIf(String::isNotBlank) },
            creatorName = "弥乐",
            description = "弥乐本地收藏，不依赖任何音源账号",
            trackCount = tracks.size,
            isEditable = false,
        )
    }

    fun tracks(context: Context): List<MusicTrack> = readTracks(context)

    fun contains(context: Context, track: MusicTrack): Boolean =
        readSnapshot(context).index.contains(track)

    /** Toggles one logical song and returns its new favorite state. */
    fun toggle(context: Context, track: MusicTrack): Boolean = synchronized(writeLock) {
        val favorite = !contains(context, track)
        set(context, track, favorite)
        favorite
    }

    fun set(context: Context, track: MusicTrack, favorite: Boolean) = synchronized(writeLock) {
        val current = readTracks(context)
        val updated = if (favorite) {
            val index = current.indexOfFirst { sameSong(it, track) }
            if (index < 0) {
                current + track
            } else {
                current.toMutableList().also { list ->
                    // A later add from another source is an explicit choice:
                    // keep that source, but never downgrade an existing higher
                    // quality copy of the same logical song.
                    val keepExisting = track.id.sourceId != list[index].id.sourceId &&
                        qualityRank(track) < qualityRank(list[index])
                    // Keep the existing higher-quality source intact. Copying only
                    // display fields would pair a new title/art with stale quality.
                    if (!keepExisting) list[index] = track
                }
            }
        } else {
            current.filterNot { sameSong(it, track) }
        }
        writeTracks(context, updated, removed = current.map { it.id }.toSet() - updated.map { it.id }.toSet())
        Unit
    }

    fun remove(context: Context, track: MusicTrack) = set(context, track, false)

    fun reorder(context: Context, track: MusicTrack, newIndex: Int) = synchronized(writeLock) {
        val current = readTracks(context)
        val index = current.indexOfFirst { sameSong(it, track) }
        if (index < 0) return@synchronized
        val updated = current.toMutableList()
        val item = updated.removeAt(index)
        updated.add(newIndex.coerceIn(0, updated.size), item)
        writeTracks(context, updated)
        Unit
    }

    /**
     * Creates the playlist and migrates favorites from [sources]. Failures are
     * reported per source; successfully loaded sources are still kept.
     */
    suspend fun initialize(context: Context, sources: Set<MusicSource>): Report {
        val report = withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val existing = readTracks(app)
            val snapshots = mutableListOf<Pair<MusicSource, FavoriteImportRead.Ready>>()
            val failures = mutableListOf<Failure>()
            for (source in sources) {
                runCatching { loadFavorites(app, source) }
                    .onSuccess { snapshots += source to it }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        failures += Failure(source, error.message ?: "${source.displayName} 收藏读取失败")
                    }
            }
            synchronized(writeLock) {
                // If a lease expires while metadata is merged/encoded, discard that source
                // and rebuild. Each retry removes at least one result, including empty snapshots.
                val pending = snapshots.toMutableList()
                var merged: List<MusicTrack>
                while (true) {
                    val stale = mutableSetOf<MusicSource>()
                    merged = mergeImportedFavorites(existing, readTracks(app), pending.flatMap { it.second.tracks })
                    val written = writeTracks(app, merged, notify = false, beforePersist = {
                        pending.filterNot { it.second.current() }.mapTo(stale) { it.first }
                        stale.isEmpty()
                    })
                    if (written) break
                    pending.removeAll { it.first in stale }
                    stale.forEach { failures += Failure(it, "收藏来源或账号已切换") }
                }
                prefs(app).edit()
                    .putBoolean(KeyInitialized, true)
                    .putBoolean(KeyEnabled, true)
                    .apply()
                Report(merged.size, failures)
            }
        }
        bumpRevision()
        return report
    }

    fun fromNetease(song: SearchSong): MusicTrack = song.toLegacyNeteaseFavorite()

    private suspend fun loadFavorites(context: Context, source: MusicSource): FavoriteImportRead.Ready {
        val provider = MeloXMusicProviders.create(context)[source] ?: error("${source.displayName} 当前不可用")
        return selectFavoriteImport(
            { (provider as? LeasedFavoriteImports)?.selectedFavoriteImport() ?: FavoriteImportRead.NotSelected },
            { provider.favoriteTracksForImport() },
        )
    }

    private fun sameSong(left: MusicTrack, right: MusicTrack): Boolean {
        if (TrackAggregation.keyOf(left) != TrackAggregation.keyOf(right)) return false
        val leftDuration = left.durationMs?.takeIf { it > 0L }
        val rightDuration = right.durationMs?.takeIf { it > 0L }
        return leftDuration == null || rightDuration == null ||
            abs(leftDuration - rightDuration) <= DurationToleranceMs
    }

    private fun qualityRank(track: MusicTrack): Int =
        (track.bestQuality ?: AudioQualityTier.Standard).rank()

    private fun readTracks(context: Context): List<MusicTrack> = readSnapshot(context).tracks

    private fun readSnapshot(context: Context): FavoriteSnapshot = synchronized(writeLock) {
        val appContext = context.applicationContext
        val raw = prefs(appContext).getString(KeyTracks, null).orEmpty()
        snapshotCache[appContext]?.takeIf { it.raw == raw }?.let { return@synchronized it }
        val array = if (raw.isBlank()) JSONArray() else runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val tracks = buildList {
            for (index in 0 until array.length()) {
                val value = array.optJSONObject(index) ?: continue
                MeloXTrackJson.decode(value)?.let(::add)
            }
        }
        FavoriteSnapshot(raw, tracks, FavoriteTrackIndex(tracks)).also { snapshotCache[appContext] = it }
    }

    private fun writeTracks(context: Context, tracks: List<MusicTrack>, notify: Boolean = true, removed: Set<MusicResourceId> = emptySet(),
                            beforePersist: () -> Boolean = { true }): Boolean {
        synchronized(writeLock) {
            val raw = prefs(context).getString(KeyTracks, null).orEmpty()
            // A corrupt payload must never crash a favorite toggle, and must not be
            // silently destroyed either: keep a recoverable copy before starting over.
            val previous = if (raw.isBlank()) {
                JSONArray()
            } else {
                runCatching { JSONArray(raw) }.getOrElse {
                    prefs(context).edit().putString(KeyTracksCorruptBackup, raw).apply()
                    JSONArray()
                }
            }
            val array = mergeFavoriteRecords(previous, tracks, removed)
            val editor = prefs(context).edit().putString(KeyTracks, array.toString())
            if (!beforePersist()) return false
            editor.apply()
            snapshotCache.remove(context.applicationContext)
        }
        if (notify) bumpRevision()
        return true
    }

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    private fun bumpRevision() {
        revisionState.intValue++
    }
}

/** Keep entries this version cannot decode when a known favorite is edited. */
internal fun mergeFavoriteRecords(previous: JSONArray, tracks: List<MusicTrack>, removed: Set<MusicResourceId> = emptySet()): JSONArray {
    val result = JSONArray()
    val oldRecords = (0 until previous.length()).mapNotNull { index ->
        previous.optJSONObject(index)?.let { record -> MeloXTrackJson.decode(record)?.let { it.id to record } }
    }.toMap()
    val retained = tracks.distinctBy { it.id }
    val retainedIds = retained.map { it.id }.toSet()
    retained.forEach { track ->
        val encoded = MeloXTrackJson.encode(track)
        oldRecords[track.id]?.let { old ->
            // Preserve opaque top-level extension data, but don't resurrect removed standard fields.
            MeloXTrackJson.copyUnknownTrackFields(old, encoded)
            val metadata = old.optJSONObject("metadata")
            if (track.providerMetadata == ProviderTrackMetadata.Empty && metadata?.optString("type") !in setOf(null, "empty")) {
                encoded.put("metadata", metadata)
            }
        }
        result.put(encoded)
    }
    for (index in 0 until previous.length()) {
        val entry = previous.opt(index)
        val decoded = (entry as? org.json.JSONObject)?.let(MeloXTrackJson::decode)
        if (decoded == null || decoded.id.sourceId.builtIn == null && decoded.id !in retainedIds && decoded.id !in removed) {
            result.put(entry)
        }
    }
    return result
}
