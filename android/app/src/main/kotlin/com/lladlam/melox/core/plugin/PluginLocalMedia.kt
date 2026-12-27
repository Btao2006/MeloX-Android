package com.lladlam.melox.core.plugin

import android.content.Context
import android.net.Uri
import com.lladlam.melox.core.music.provider.MeloXUnifiedFavorites
import com.lladlam.melox.core.provider.local.LocalMediaScanner
import com.lladlam.melox.core.provider.local.LocalMusicRepository
import com.lladlam.melox.core.provider.local.LocalPlaylist
import com.lladlam.melox.core.provider.local.LocalPlaylistMembers
import com.lladlam.melox.core.provider.local.LocalRecognitionCoordinator
import com.lladlam.melox.core.provider.local.LocalTrackRecord
import java.util.UUID
import com.lladlam.melox.core.provider.local.localAlbumGroups
import com.lladlam.melox.core.provider.local.LocalFileAccess
import com.lladlam.melox.core.provider.local.LocalScanReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Local scan shortcuts use the existing operation, never a resource menu or arbitrary subpage. */
internal fun localScanPageAllowed(manifest: PluginManifest, request: JSONObject): Boolean {
    val entry = request.opt("entry") as? String ?: return false
    if (request.opt("page") != entry || request.has("scope")) return false
    if (entry == "scan") return true // original local-media UI contract
    val slot = when (entry) {
        "home-scan" -> PluginUiSlot.Home
        "service-scan" -> PluginUiSlot.Services
        else -> return false
    }
    return manifest.sourceId == com.lladlam.melox.core.provider.local.LegacyLocalPlugin.search.source &&
        manifest.contributions.any { it.id == entry && it.slot == slot }
}

internal class PluginLocalMedia(context: Context) : java.io.Closeable {
    private val appContext = context.applicationContext
    private val repository = LocalMusicRepository(appContext)

    private val scanner = LocalMediaScanner(appContext, repository)
    private val scanScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanLock = Any()
    private var work: Job? = null
    private var lastReport: String? = null
    private var scanFailed = false

    fun playbackUri(id: String): Uri? = playbackLease(id)?.first

    fun playbackLease(id: String): Pair<Uri, () -> Boolean>? {
        if (!id.matches(Regex("[a-f0-9]{64}"))) return null
        val row = repository.track(id) ?: return null
        val uri = LocalFileAccess.resolve(appContext, repository, row) ?: return null
        return uri to { LocalFileAccess.permitted(appContext, repository, row) }
    }

    fun isFavorite(id: String): Boolean = repository.track(id)?.isFavorite == true

    fun setFavorite(id: String, favorite: Boolean) = repository.setFavorite(id, favorite)

    fun lyrics(trackId: String): JSONObject {
        val document = repository.track(trackId)?.cachedLyrics
        val lines = JSONArray()
        val result = JSONObject().put("lines", lines)
        if (document == null) return result
        result.put("isUnsynchronized", document.isUnsynchronized)
        var bytes = 0
        var syllableCount = 0
        for (line in document.lines.sortedBy { it.timeMs }.take(2000)) {
            if (line.timeMs !in 0..86_400_000) continue
            val entry = JSONObject().put("timeMs", line.timeMs).put("text", line.text.take(4096))
            val duration = line.durationMs?.takeIf { it in 0..86_400_000 }
            entry.put("durationMs", duration)
            entry.put("translation", line.translation?.take(4096))
            entry.put("romanization", line.romanization?.take(4096))
            if (!document.isUnsynchronized) {
                val timing = line.syllables.asSequence().filter {
                    it.startTimeMs >= line.timeMs && it.endTimeMs > it.startTimeMs &&
                        it.endTimeMs <= 86_400_000 && (duration == null || it.endTimeMs <= line.timeMs + duration)
                }.take(minOf(512, 8000 - syllableCount)).sortedBy { it.startTimeMs }.toList()
                if (timing.isNotEmpty()) {
                    entry.put("syllables", JSONArray(timing.map {
                        JSONObject().put("text", it.text.take(4096)).put("startTimeMs", it.startTimeMs).put("endTimeMs", it.endTimeMs)
                    }))
                    syllableCount += timing.size
                }
            }
            var size = entry.toString().toByteArray(Charsets.UTF_8).size + 1
            if (bytes + size > 120 * 1024) {
                entry.remove("syllables")
                size = entry.toString().toByteArray(Charsets.UTF_8).size + 1
            }
            if (bytes + size > 120 * 1024) break
            bytes += size
            lines.put(entry)
        }
        return result
    }

    fun search(input: JSONObject): JSONObject {
        val query = input.opt("query") as? String ?: error("INVALID_ARGUMENT")
        val page = input.opt("page") as? Number ?: error("INVALID_ARGUMENT")
        val size = input.opt("pageSize") as? Number ?: error("INVALID_ARGUMENT")
        require(query.length <= 1024 && page.toDouble() == page.toInt().toDouble() && page.toInt() > 0 &&
            size.toDouble() == size.toInt().toDouble() && size.toInt() in 1..100) { "INVALID_ARGUMENT" }
        val keyword = query.trim()
        val records = repository.tracks().filter { it.matchesSearch(keyword) }
        return page(records, page.toInt(), size.toInt(), ::track)
    }

    fun albums(method: String, args: JSONArray): JSONObject {
        val grouped = localAlbumGroups(repository.tracks()) { title ->
            PluginPackageTrust.sha256("album:$title".toByteArray(Charsets.UTF_8))
        }

        return when (method) {
            "searchAlbums" -> {
                val query = args.getString(0).trim()
                val page = args.getInt(1)
                val size = args.getInt(2)
                val matched = grouped.filter { group ->
                    query.isEmpty() || group.title.contains(query, ignoreCase = true) ||
                        group.artists.any { it.contains(query, ignoreCase = true) }
                }
                page(matched, page, size) { group ->
                    albumSummary(group.id, group.title, group.tracks, group.artists)
                }
            }
            "albumDetail" -> {
                val id = args.getString(0)
                val page = args.getInt(1)
                val size = args.getInt(2)
                val target = grouped.firstOrNull { it.accepts(id) } ?: error("NOT_FOUND")
                // Echo the requested historical identity; the wire codec checks for exact equality.
                JSONObject()
                    .put("summary", albumSummary(id, target.title, target.tracks, target.artists))
                    .put("tracks", page(target.tracks, page, size, ::track))
            }
            else -> error("UNSUPPORTED_OPERATION")
        }
    }

    fun artists(method: String, args: JSONArray): JSONObject {
        val tracks = repository.tracks()
        val byArtist = linkedMapOf<String, MutableList<LocalTrackRecord>>()
        tracks.forEach { record ->
            val rawArtist = (record.recognizedArtist ?: record.artist).trim().ifBlank { "未知歌手" }
            rawArtist.split(Regex("\\s*(?:/|、|&|,|;|；)\\s*"))
                .map(String::trim)
                .filter(String::isNotEmpty)
                .ifEmpty { listOf("未知歌手") }
                .forEach { name ->
                    byArtist.getOrPut(name) { mutableListOf() }.add(record)
                }
        }
        val entries = byArtist.entries.map { (name, records) ->
            Triple(PluginPackageTrust.sha256("artist:$name".toByteArray(Charsets.UTF_8)), name, records)
        }.sortedBy { it.second.lowercase() }

        return when (method) {
            "searchArtists" -> {
                val query = args.getString(0).trim()
                val page = args.getInt(1)
                val size = args.getInt(2)
                val matched = entries.filter { (_, name, _) ->
                    query.isEmpty() || name.contains(query, ignoreCase = true)
                }
                page(matched, page, size) { (id, name, records) ->
                    artistSummary(id, name, records)
                }
            }
            "artistDetail" -> {
                val id = args.getString(0)
                val page = args.getInt(1)
                val size = args.getInt(2)
                val target = entries.firstOrNull { it.first == id } ?: error("NOT_FOUND")
                JSONObject()
                    .put("summary", artistSummary(target.first, target.second, target.third))
                    .put("tracks", page(target.third, page, size, ::track))
            }
            else -> error("UNSUPPORTED_OPERATION")
        }
    }

    suspend fun scan(current: () -> Boolean): JSONObject = scanJson(scanner.scanReport(current))

    fun startScan(current: () -> Boolean): JSONObject = synchronized(scanLock) {
        check(current()) { "CANCELLED" }
        if (work?.isActive == true) return@synchronized scanStatus()
        lastReport = null
        scanFailed = false
        work = scanScope.launch {
            try {
                val report = scanner.scanReport(current)
                synchronized(scanLock) { if (current()) lastReport = scanJson(report).toString() }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { synchronized(scanLock) { scanFailed = true } }
        }
        JSONObject().put("state", "running")
    }

    fun scanStatus(): JSONObject = synchronized(scanLock) {
        when {
            work?.isActive == true -> JSONObject().put("state", "running")
            scanFailed -> JSONObject().put("state", "failed")
            lastReport != null -> JSONObject(requireNotNull(lastReport)).put("state", "complete")
            else -> JSONObject().put("state", "idle")
        }
    }

    private fun scanJson(report: LocalScanReport) = JSONObject().put("total", report.records.size)
        .put("added", report.added).put("updated", report.updated).put("removed", report.removed)
        .put("incompleteSources", report.incompleteSources)

    override fun close() { scanScope.cancel() }

    suspend fun recognize(trackId: String): JSONObject {
        val outcome = LocalRecognitionCoordinator(appContext, repository, allowPluginRanking = false).recognize(trackId)
        val matched = outcome.matched
        return JSONObject()
            .put("matched", matched != null)
            .apply {
                if (matched != null) {
                    put("title", matched.name)
                    put("artists", matched.artists)
                    if (matched.album.isNotBlank()) put("album", matched.album)
                }
            }
    }

    fun playlists(method: String, args: JSONArray): Any = repository.transaction {
        val playlists = repository.playlists().filter { it.id != MeloXUnifiedFavorites.PlaylistId }
        fun lookup(index: Int = 0): LocalPlaylist = playlists.firstOrNull { it.id == args.getString(index) } ?: error("NOT_FOUND")
        fun name(index: Int): String = args.getString(index).trim().also { require(it.isNotEmpty() && it.length <= 4096) }
        when (method) {
            "playlists", "writablePlaylists" -> page(playlists, args.getInt(0), args.getInt(1), ::summary)
            "searchPlaylists" -> page(playlists.filter { it.name.contains(args.getString(0).trim(), ignoreCase = true) }, args.getInt(1), args.getInt(2), ::summary)
            "playlistDetail" -> {
                val playlist = lookup()
                val indexed = repository.tracks().associateBy { it.fileKey }
                val members = playlist.trackKeys.mapIndexedNotNull { position, key -> indexed[key]?.let { position to it } }
                val number = args.getInt(1)
                val size = args.getInt(2)
                val tracks = page(members, number, size) { track(it.second) }
                val offset = ((number - 1L) * size).coerceAtMost(members.size.toLong()).toInt()
                val identity = LocalPlaylistMembers(playlist)
                val memberIds = JSONArray(members.drop(offset).take(size).map { identity.id(it.first) })
                JSONObject().put("summary", summary(playlist).put("trackCount", members.size)).put("tracks", tracks).put("memberIds", memberIds)
            }
            "createPlaylist" -> LocalPlaylist(UUID.randomUUID().toString(), name(0)).also(repository::savePlaylist).let(::summary)
            "renamePlaylist" -> lookup().let { repository.savePlaylist(it.copy(name = name(1))); JSONObject.NULL }
            "deletePlaylist" -> lookup().let { repository.removePlaylist(it.id); JSONObject.NULL }
            "addTrackToPlaylist" -> {
                val playlist = lookup(1)
                val id = args.getJSONObject(0).getString("id")
                require(repository.track(id) != null) { "NOT_FOUND" }
                if (id !in playlist.trackKeys) repository.savePlaylist(playlist.withTrack(id))
                JSONObject.NULL
            }
            "removePlaylistMember" -> lookup().let {
                val at = LocalPlaylistMembers(it).position(args.getString(1))
                repository.savePlaylist(it.copy(trackKeys = it.trackKeys.toMutableList().apply { removeAt(at) }))
                JSONObject.NULL
            }
            "movePlaylistMember" -> lookup().let {
                val identity = LocalPlaylistMembers(it)
                val from = identity.position(args.getString(1))
                val anchor = identity.position(args.getString(2))
                require(from != anchor) { "INVALID_ARGUMENT" }
                val destination = anchor - (if (from < anchor) 1 else 0) + (if (args.getBoolean(3)) 0 else 1)
                if (destination != from) {
                    val keys = it.trackKeys.toMutableList()
                    val moved = keys.removeAt(from)
                    keys.add(destination, moved)
                    repository.savePlaylist(it.copy(trackKeys = keys))
                }
                JSONObject.NULL
            }
            else -> error("UNSUPPORTED_OPERATION")
        }
    }

    private fun albumSummary(id: String, title: String, records: List<LocalTrackRecord>, artists: List<String>): JSONObject =
        JSONObject().put("id", id)
            .put("title", title.take(4096))
            .put("trackCount", records.size)
            .apply {
                if (artists.isNotEmpty()) {
                    put("artists", JSONArray(artists.map { JSONObject().put("name", it.take(512)) }))
                }
            }

    private fun artistSummary(id: String, name: String, records: List<LocalTrackRecord>): JSONObject {
        val albumCount = records.mapNotNull { (it.recognizedAlbum ?: it.album).trim().takeIf(String::isNotEmpty) }.distinct().size
        return JSONObject().put("id", id)
            .put("name", name.take(512))
            .put("songCount", records.size)
            .apply { if (albumCount > 0) put("albumCount", albumCount) }
    }

    private fun summary(playlist: LocalPlaylist): JSONObject = JSONObject().put("id", playlist.id)
        .put("title", playlist.name.take(4096)).put("trackCount", playlist.trackKeys.size).put("isEditable", true)

    private fun track(record: LocalTrackRecord): JSONObject =
        JSONObject().put("id", record.fileKey)
            .put("title", (record.recognizedTitle ?: record.title).ifBlank { record.displayName }.ifBlank { "未知歌曲" }.take(512))
            .put("artists", JSONArray().put(JSONObject().put("name", (record.recognizedArtist ?: record.artist).ifBlank { "未知歌手" }.take(256))))
            .apply {
                (record.recognizedAlbum ?: record.album).takeIf(String::isNotBlank)?.let { put("album", JSONObject().put("name", it.take(256))) }
                record.durationMs.takeIf { it in 1..86_400_000 }?.let { put("durationMs", it) }
            }

    private fun <T> page(records: List<T>, page: Int, size: Int, encode: (T) -> JSONObject): JSONObject {
        require(page > 0 && size in 1..100)
        val offset = ((page.toLong() - 1) * size).coerceAtMost(records.size.toLong()).toInt()
        val items = records.drop(offset).take(size).map(encode)
        return JSONObject().put("items", JSONArray(items)).put("page", page).put("pageSize", size)
            .put("total", records.size).put("hasMore", offset + items.size < records.size)
    }

    companion object {
        val playlistMethods = setOf("playlists", "writablePlaylists", "searchPlaylists", "playlistDetail", "createPlaylist",
            "renamePlaylist", "deletePlaylist", "addTrackToPlaylist", "removePlaylistMember", "movePlaylistMember")
        val albumMethods = setOf("searchAlbums", "albumDetail")
        val artistMethods = setOf("searchArtists", "artistDetail")
    }
}
