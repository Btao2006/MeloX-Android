package com.lladlam.melox.core.provider.local

import android.content.Context
import android.content.SharedPreferences
import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricQuality
import com.lladlam.melox.core.lyrics.LyricSource
import com.lladlam.melox.core.lyrics.LyricSyllable
import com.lladlam.melox.core.lyrics.LyricTimingKind
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.lyrics.LyricAccompaniment
import com.lladlam.melox.core.lyrics.LyricAgent
import com.lladlam.melox.core.lyrics.LyricAgentAlignment
import org.json.JSONArray
import org.json.JSONObject

/** Local media index shared by the host and plugin broker until the app adopts a database dependency. */
class LocalMusicRepository internal constructor(private val preferences: SharedPreferences) {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences(
        "melox_local_music",
        Context.MODE_PRIVATE,
    ))

    internal fun <T> transaction(action: () -> T): T = synchronized(lock, action)

    /** Monotonic within a live install; never expose it to plugins. Writers hold the shared lock. */
    internal fun indexRevision(): Long = transaction { preferences.getLong("catalog_revision", 0L) }
    private fun indexEdit() = preferences.edit().putLong("catalog_revision", indexRevision() + 1L)

    private fun strictRows(key: String) = StrictLocalIndexRows.objectRows(
        if (preferences.contains(key)) requireNotNull(preferences.getString(key, null)) else null, key)
    internal fun strictIndexTracks() = transaction { strictRows("tracks").map { requireNotNull(decodeTrack(it)) } }
    internal fun strictIndexPlaylists() = transaction { strictRows("playlists").map {
        val keys = it.getJSONArray("trackKeys")
        LocalPlaylist(it.getString("id"), it.getString("name"), List(keys.length()) { i -> keys.getString(i) })
    } }
    internal fun strictIndexRoots() = transaction { strictRows("roots").map {
        LocalScanRoot(it.getString("uri"), it.getInt("flags"))
    } }
    /** CAS under the same lock as every V1 writer. Preserve unedited JSON rows and unknown fields. */
    internal fun rawPlaylistRows(): String {
        check(Thread.holdsLock(lock))
        return (preferences.getString("playlists","[]") ?: error("CONFLICT")).also { require(it.length <= 4 * 1024 * 1024) }
    }
    internal fun commitPlaylistRows(original: String, replacement: String) {
        check(Thread.holdsLock(lock) && rawPlaylistRows() == original) { "CONFLICT" }
        require(replacement.length <= 4 * 1024 * 1024)
        check(indexEdit().putString("playlists",replacement).commit()) { "WRITE_OUTCOME_UNKNOWN" }
    }

    fun tracks(): List<LocalTrackRecord> = transaction {
        readArray("tracks").mapNotNull(::decodeTrack).filterNot { it.contentUri.isBlank() }
    }

    fun replaceTracks(value: List<LocalTrackRecord>) = transaction {
        mergeTracks(tracks().associateBy(LocalTrackRecord::fileKey), value).also(::writeTracks)
    }

    internal fun scanSnapshot() = transaction { LocalScanSnapshot(scanRoots(), preferences.getLong("roots_revision", 0L)) }

    internal fun applyScan(snapshot: LocalScanSnapshot, batches: List<LocalScanBatch>, current: () -> Boolean): LocalScanReport = transaction {
        check(current() && scanSnapshot() == snapshot) { "本地扫描的目录或授权已变化，请重新扫描" }
        val roots = snapshot.roots.map { it.uri }.toSet()
        require(batches.map { it.root }.let { it.toSet() == roots + null && it.size == roots.size + 1 })
        require(batches.all { batch -> batch.records.all { it.sourceRootUri == batch.root } })
        val before = tracks().associateBy(LocalTrackRecord::fileKey)
        val complete = batches.filter { it.complete }.map { it.root }.toSet()
        val found = batches.flatMap { it.records }.distinctBy(LocalTrackRecord::fileKey)
        val observed = found.map { it.fileKey }.toSet()
        val retained = before.values.filter { row -> row.fileKey !in observed && row.sourceRootUri !in complete &&
            (row.sourceRootUri == null || row.sourceRootUri in roots) }
        val merged = mergeTracks(before, found + retained)
        check(current()) { "本地扫描已取消" }
        writeTracks(merged)
        val after = merged.associateBy(LocalTrackRecord::fileKey)
        LocalScanReport(merged, (after.keys - before.keys).size,
            after.count { (key, record) -> before[key]?.let { it != record } == true },
            (before.keys - after.keys).size, batches.count { !it.complete })
    }

    private fun mergeTracks(previous: Map<String, LocalTrackRecord>, value: List<LocalTrackRecord>): List<LocalTrackRecord> {
        val merged = value.map { scanned ->
            val old = previous[scanned.fileKey] ?: return@map scanned
            val unchanged = old.contentUri == scanned.contentUri &&
                (old.sizeBytes <= 0 || scanned.sizeBytes <= 0 || old.sizeBytes == scanned.sizeBytes) &&
                (old.lastModifiedMs <= 0 || scanned.lastModifiedMs <= 0 || old.lastModifiedMs == scanned.lastModifiedMs) &&
                old.durationMs == scanned.durationMs
            val retained = if (unchanged) scanned.copy(
                artworkUri = scanned.artworkUri ?: old.artworkUri,
                recognizedNeteaseId = old.recognizedNeteaseId,
                recognizedTitle = old.recognizedTitle,
                recognizedArtist = old.recognizedArtist,
                recognizedAlbum = old.recognizedAlbum,
                recognizedArtworkUrl = old.recognizedArtworkUrl,
                cachedLyrics = scanned.cachedLyrics ?: old.cachedLyrics,
            ) else scanned
            retained.copy(isFavorite = old.isFavorite)
        }
        return merged
    }

    private fun writeTracks(value: List<LocalTrackRecord>) {
        val array = JSONArray()
        value.distinctBy(LocalTrackRecord::fileKey).forEach { array.put(encodeTrack(it)) }
        indexEdit().putString("tracks", array.toString()).apply()
    }

    fun track(fileKey: String): LocalTrackRecord? = tracks().firstOrNull { it.fileKey == fileKey }

    fun setFavorite(fileKey: String, favorite: Boolean) = transaction {
        val tracks = tracks()
        check(tracks.any { it.fileKey == fileKey }) { "Local track is no longer in the library" }
        writeTracks(tracks.map { if (it.fileKey == fileKey) it.copy(isFavorite = favorite) else it })
    }

    internal fun updateRecognition(expected: LocalTrackRecord, song: com.lladlam.melox.core.model.SearchSong): LocalTrackRecord? = transaction {
        val rows = tracks()
        val current = rows.firstOrNull { it.fileKey == expected.fileKey } ?: return@transaction null
        if (!current.matchesFileSnapshot(expected) || current.recognizedNeteaseId != expected.recognizedNeteaseId) {
            return@transaction null
        }
        val updated = current.copy(
            recognizedNeteaseId = song.id,
            recognizedTitle = song.name,
            recognizedArtist = song.artists,
            recognizedAlbum = song.album,
            recognizedArtworkUrl = song.artworkUrl,
            cachedLyrics = current.cachedLyrics.takeIf { current.recognizedNeteaseId == null || current.recognizedNeteaseId == song.id },
        )
        writeTracks(rows.map { if (it.fileKey == updated.fileKey) updated else it })
        updated
    }

    internal fun updateArtwork(extracted: List<Pair<LocalTrackRecord, String>>) = transaction {
        if (extracted.isEmpty()) return@transaction
        val byKey = extracted.associateBy { it.first.fileKey }
        writeTracks(tracks().map { track ->
            val (expected, artwork) = byKey[track.fileKey] ?: return@map track
            if (track.artworkUri.isNullOrBlank() && track.matchesFileSnapshot(expected)) track.copy(artworkUri = artwork) else track
        })
    }

    internal fun updateLyrics(expected: LocalTrackRecord, lyrics: LyricsDocument): Boolean = transaction {
        val rows = tracks()
        val current = rows.firstOrNull { it.fileKey == expected.fileKey } ?: return@transaction false
        if (!current.matchesFileSnapshot(expected) || current.recognizedNeteaseId != expected.recognizedNeteaseId ||
            current.cachedLyrics != expected.cachedLyrics) return@transaction false
        writeTracks(rows.map { if (it.fileKey == current.fileKey) current.copy(cachedLyrics = lyrics) else it })
        true
    }

    fun playlists(): List<LocalPlaylist> = readArray("playlists").mapNotNull { value ->
        val item = value as? JSONObject ?: return@mapNotNull null
        val id = item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
        val keys = item.optJSONArray("trackKeys")?.let { array ->
            buildList { for (index in 0 until array.length()) add(array.optString(index)) }
        }.orEmpty()
        LocalPlaylist(id, item.optString("name").ifBlank { "本地歌单" }, keys)
    }

    fun savePlaylist(playlist: LocalPlaylist) = transaction {
        val updated = playlists().filterNot { it.id == playlist.id } + playlist
        val array = JSONArray()
        updated.forEach { value ->
            array.put(
                JSONObject()
                    .put("id", value.id)
                    .put("name", value.name)
                    .put("trackKeys", JSONArray(value.trackKeys)),
            )
        }
        indexEdit().putString("playlists", array.toString()).apply()
    }

    fun removePlaylist(id: String) = transaction {
        val array = JSONArray()
        playlists().filterNot { it.id == id }.forEach { value ->
            array.put(
                JSONObject()
                    .put("id", value.id)
                    .put("name", value.name)
                    .put("trackKeys", JSONArray(value.trackKeys)),
            )
        }
        indexEdit().putString("playlists", array.toString()).apply()
    }

    fun scanRoots(): List<LocalScanRoot> = readArray("roots").mapNotNull { value ->
        val item = value as? JSONObject ?: return@mapNotNull null
        val uri = item.optString("uri").takeIf(String::isNotBlank) ?: return@mapNotNull null
        LocalScanRoot(uri, item.optInt("flags", 0))
    }

    fun addScanRoot(root: LocalScanRoot) = transaction {
        val roots = scanRoots().filterNot { it.uri == root.uri } + root
        val array = JSONArray()
        roots.forEach { array.put(JSONObject().put("uri", it.uri).put("flags", it.persistedFlags)) }
        indexEdit().putString("roots", array.toString())
            .putLong("roots_revision", preferences.getLong("roots_revision", 0L) + 1L).apply()
    }

    fun removeScanRoot(uri: String) = transaction {
        val array = JSONArray()
        scanRoots().filterNot { it.uri == uri }.forEach {
            array.put(JSONObject().put("uri", it.uri).put("flags", it.persistedFlags))
        }
        indexEdit().putString("roots", array.toString())
            .putLong("roots_revision", preferences.getLong("roots_revision", 0L) + 1L).apply()
    }

    private fun readArray(key: String): List<Any> {
        val raw = preferences.getString(key, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList { for (index in 0 until array.length()) add(array.opt(index)) }
    }

    private fun encodeTrack(track: LocalTrackRecord) = JSONObject()
        .put("fileKey", track.fileKey)
        .put("contentUri", track.contentUri)
        .put("displayName", track.displayName)
        .put("title", track.title)
        .put("artist", track.artist)
        .put("album", track.album)
        .put("durationMs", track.durationMs)
        .put("mimeType", track.mimeType)
        .put("sizeBytes", track.sizeBytes)
        .put("lastModifiedMs", track.lastModifiedMs)
        .put("sourceRootUri", track.sourceRootUri)
        .put("artworkUri", track.artworkUri)
        .put("isFavorite", track.isFavorite)
        .put("recognizedNeteaseId", track.recognizedNeteaseId)
        .put("recognizedTitle", track.recognizedTitle)
        .put("recognizedArtist", track.recognizedArtist)
        .put("recognizedAlbum", track.recognizedAlbum)
        .put("recognizedArtworkUrl", track.recognizedArtworkUrl)
        .put("cachedLyrics", track.cachedLyrics?.let(LocalLyricsCodec::encodeLyrics))

    private fun decodeTrack(value: Any): LocalTrackRecord? {
        val item = value as? JSONObject ?: return null
        val key = item.optString("fileKey").takeIf(String::isNotBlank) ?: return null
        return LocalTrackRecord(
            fileKey = key,
            contentUri = item.optString("contentUri"),
            displayName = item.optString("displayName"),
            title = item.optString("title"),
            artist = item.optString("artist"),
            album = item.optString("album"),
            durationMs = item.optLong("durationMs"),
            mimeType = item.optString("mimeType").takeIf(String::isNotBlank),
            sizeBytes = item.optLong("sizeBytes"),
            lastModifiedMs = item.optLong("lastModifiedMs"),
            sourceRootUri = item.optString("sourceRootUri").takeIf(String::isNotBlank),
            artworkUri = item.optString("artworkUri").takeIf(String::isNotBlank),
            isFavorite = item.optBoolean("isFavorite"),
            recognizedNeteaseId = item.optLong("recognizedNeteaseId").takeIf { it > 0L },
            recognizedTitle = item.optString("recognizedTitle").takeIf(String::isNotBlank),
            recognizedArtist = item.optString("recognizedArtist").takeIf(String::isNotBlank),
            recognizedAlbum = item.optString("recognizedAlbum").takeIf(String::isNotBlank),
            recognizedArtworkUrl = item.optString("recognizedArtworkUrl").takeIf(String::isNotBlank),
            cachedLyrics = item.optJSONObject("cachedLyrics")?.let(LocalLyricsCodec::decodeLyrics),
        )
    }

    private companion object {
        val lock = Any()
    }
}

internal object LocalLyricsCodec {
    internal fun encodeLyrics(document: LyricsDocument) = JSONObject()
        .put("source", document.source.name)
        .put("quality", document.quality.name)
        .put("pseudoTimingAllowed", document.pseudoTimingAllowed)
        .put("isUnsynchronized", document.isUnsynchronized)
        .put("lines", JSONArray().apply { document.lines.forEach { line ->
            put(JSONObject()
                .put("timeMs", line.timeMs).put("durationMs", line.durationMs).put("text", line.text)
                .put("translation", line.translation).put("romanization", line.romanization)
                .put("adaptTranslation", line.adaptTranslation)
                .put("translationLanguage", line.translationLanguage)
                .put("agent", line.agent?.let(::encodeAgent))
                .put("accompaniment", JSONArray().apply { line.accompaniment.forEach { backing ->
                    put(JSONObject().put("timeMs", backing.timeMs).put("durationMs", backing.durationMs)
                        .put("text", backing.text).put("translation", backing.translation)
                        .put("translationLanguage", backing.translationLanguage)
                        .put("romanization", backing.romanization).put("agent", backing.agent?.let(::encodeAgent))
                        .put("timingKind", backing.timingKind.name)
                        .put("syllables", JSONArray().apply { backing.syllables.forEach { put(encodeSyllable(it)) } }))
                } })
                .put("timingKind", line.timingKind.name)
                .put("syllables", JSONArray().apply { line.syllables.forEach { put(encodeSyllable(it)) } })
                .put("romanizationSyllables", JSONArray().apply { line.romanizationSyllables.forEach { put(encodeSyllable(it)) } }))
        } })

    private fun encodeSyllable(value: LyricSyllable) = JSONObject()
        .put("text", value.text).put("startTimeMs", value.startTimeMs).put("endTimeMs", value.endTimeMs)

    internal fun decodeLyrics(value: JSONObject): LyricsDocument = LyricsDocument(
        lines = buildList {
            val lines = value.optJSONArray("lines") ?: return@buildList
            for (index in 0 until lines.length()) {
                val line = lines.optJSONObject(index) ?: continue
                add(LyricLine(
                    timeMs = line.optLong("timeMs"),
                    durationMs = line.optLong("durationMs").takeIf { !line.isNull("durationMs") },
                    text = line.optString("text"),
                    translation = line.optString("translation").takeIf(String::isNotBlank),
                    romanization = line.optString("romanization").takeIf(String::isNotBlank),
                    adaptTranslation = line.optBoolean("adaptTranslation", false),
                    translationLanguage = line.optString("translationLanguage").takeIf(String::isNotBlank),
                    agent = line.optJSONObject("agent")?.let(::decodeAgent),
                    accompaniment = buildList {
                        val backing = line.optJSONArray("accompaniment") ?: return@buildList
                        for (backingIndex in 0 until backing.length()) {
                            val item = backing.optJSONObject(backingIndex) ?: continue
                            add(LyricAccompaniment(
                                timeMs = item.optLong("timeMs"),
                                durationMs = item.optLong("durationMs").takeIf { !item.isNull("durationMs") },
                                text = item.optString("text"),
                                translation = item.optString("translation").takeIf(String::isNotBlank),
                                translationLanguage = item.optString("translationLanguage").takeIf(String::isNotBlank),
                                romanization = item.optString("romanization").takeIf(String::isNotBlank),
                                agent = item.optJSONObject("agent")?.let(::decodeAgent),
                                syllables = decodeSyllables(item.optJSONArray("syllables")),
                                timingKind = runCatching { LyricTimingKind.valueOf(item.optString("timingKind")) }
                                    .getOrDefault(LyricTimingKind.Precise),
                            ))
                        }
                    },
                    timingKind = runCatching { LyricTimingKind.valueOf(line.optString("timingKind")) }.getOrDefault(LyricTimingKind.Precise),
                    syllables = decodeSyllables(line.optJSONArray("syllables")),
                    romanizationSyllables = decodeSyllables(line.optJSONArray("romanizationSyllables")),
                ))
            }
        },
        source = runCatching { LyricSource.valueOf(value.optString("source")) }.getOrDefault(LyricSource.Local),
        quality = runCatching { LyricQuality.valueOf(value.optString("quality")) }.getOrDefault(LyricQuality.Fallback),
        pseudoTimingAllowed = value.optBoolean("pseudoTimingAllowed", true),
        isUnsynchronized = value.optBoolean("isUnsynchronized", false),
    )

    private fun decodeSyllables(array: JSONArray?): List<LyricSyllable> = buildList {
        if (array == null) return@buildList
        for (index in 0 until array.length()) {
            val value = array.optJSONObject(index) ?: continue
            add(LyricSyllable(value.optString("text"), value.optLong("startTimeMs"), value.optLong("endTimeMs")))
        }
    }

    private fun encodeAgent(agent: LyricAgent) = JSONObject()
        .put("id", agent.id).put("name", agent.name).put("alignment", agent.alignment.name)

    private fun decodeAgent(value: JSONObject) = LyricAgent(
        value.optString("id"), value.optString("name"),
        runCatching { LyricAgentAlignment.valueOf(value.optString("alignment")) }.getOrDefault(LyricAgentAlignment.Normal),
    )
}
