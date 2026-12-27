package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.provider.kugou.KugouLinkedIdentity
import android.content.Context
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.network.MeloXHttpClient
import com.lladlam.melox.core.provider.kugou.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Fixed private transport. Credential and identity checks run in the host; positional track decoding is done by the plugin. */
internal object ReviewedKugouLibrary {
    private val idPattern = Regex("[A-Za-z0-9_-]{1,128}")
    private val numeric = Regex("[1-9][0-9]{0,18}")
    private val fileHash = Regex("[A-Fa-f0-9]{32}")
    private val artHosts = setOf("img.kugou.com", "imge.kugou.com", "imgess.kugou.com")
    private const val wireSize = 50L

    data class Request(val id: String, val page: Int, val size: Int) {
        val start: Long = (page - 1L) * size
        val end: Long = start + size
        val firstWire: Long = start - start % wireSize
    }

    fun request(args: JSONArray): Request {
        require(args.length() == 3) { "INVALID_ARGUMENT" }
        val id = args.opt(0) as? String ?: error("INVALID_ARGUMENT")
        val page = args.opt(1) as? Int ?: error("INVALID_ARGUMENT")
        val size = args.opt(2) as? Int ?: error("INVALID_ARGUMENT")
        require(idPattern.matches(id) && page > 0 && size in 1..100) { "INVALID_ARGUMENT" }
        return Request(id, page, size).also { require(it.end <= Int.MAX_VALUE) { "INVALID_ARGUMENT" } }
    }

    private fun resource(row: JSONObject, vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        when (val value = row.opt(key)) {
            is String, is Int, is Long -> value.toString().takeIf(idPattern::matches)
            else -> null
        }
    }
    private fun value(row: JSONObject, vararg keys: String, limit: Int = 1024): String? = keys.firstNotNullOfOrNull { key ->
        (row.opt(key) as? String)?.trim()?.take(limit)?.takeIf(String::isNotBlank)
    }

    private fun cover(row: JSONObject, manifest: PluginManifest): String? = kugouArtworkUrl(row)?.takeIf { url ->
        runCatching {
            val parsed = java.net.URI(url)
            parsed.host in artHosts && parsed.rawQuery == null && parsed.rawFragment == null && !PluginArtwork.wrap(manifest, url).isNullOrEmpty()
        }.getOrDefault(false)
    }

    private fun objects(value: JSONArray): List<JSONObject> = List(value.length()) { value.optJSONObject(it) ?: error("CONFLICT") }
    private fun envelope(root: JSONObject) = root.optJSONObject("data") ?: root

    fun matchSummary(root: JSONObject, id: String): JSONObject {
        val data = envelope(root)
        val items = root.optJSONArray("data") ?: data.optJSONArray("list") ?: data.optJSONArray("info")
            ?: data.optJSONArray("items") ?: data.optJSONArray("data")
        val rows = items?.let(::objects) ?: listOf(data)
        return rows.singleOrNull { resource(it, "global_collection_id", "global_specialid") == id } ?: error("NOT_FOUND")
    }

    data class Batch(val rows: List<JSONObject>, val total: Long?)
    fun files(root: JSONObject, id: String): Batch {
        val data = envelope(root)
        resource(data, "global_collection_id", "global_specialid")?.let { check(it == id) { "CONFLICT" } }
        val rows = root.optJSONArray("data") ?: listOf("info", "list", "files", "items", "songs", "data")
            .firstNotNullOfOrNull(data::optJSONArray) ?: error("CONFLICT")
        check(rows.length() <= wireSize) { "CONFLICT" }
        val total = listOf("total", "total_count", "totalnum", "total_num").firstNotNullOfOrNull { key ->
            (data.opt(key) ?: root.opt(key))?.toString()?.toLongOrNull()?.takeIf { it >= 0 }
        }
        return Batch(objects(rows), total)
    }

    private fun track(row: JSONObject, manifest: PluginManifest): JSONObject {
        val hash = value(row, "FileHash", "Hash", "hash", "filehash", "audio_hash", limit = 128)
        require(hash != null && fileHash.matches(hash)) { "CONFLICT" }
        val title = value(row, "SongName", "songname", "AudioName", "audio_name", "FileName", "filename", "name") ?: error("CONFLICT")
        val singer = kugouSingerName(row, "SingerName", "singername", "author_name", "AuthorName").take(1024)
        val albumId = resource(row, "AlbumID", "album_id", "albumid")?.takeIf(numeric::matches)
        val albumAudio = resource(row, "album_audio_id", "MixSongID", "mixsongid", "AlbumAudioID", "Audioid", "audio_id")?.takeIf(numeric::matches)
        val duration = kugouFirstLong(row, "Duration", "duration", "time_length").takeIf { it in 1L..86_400_000L }
        return JSONObject().put("FileHash", hash).put("SongName", title).put("SingerName", singer)
            .put("AlbumName", value(row, "AlbumName", "album_name", "albumname"))
            .put("AlbumID", albumId).put("album_audio_id", albumAudio).put("Duration", duration)
            .put("artworkUrl", cover(row, manifest))
    }

    fun verifyAccount(root: JSONObject, uid: Long) {
        for (model in listOf(root, envelope(root))) {
            for (field in listOf("userid", "user_id")) {
                if (model.has(field) && !model.isNull(field)) check(resource(model, field) == uid.toString()) { "AUTH_EXPIRED" }
            }
        }
    }

    suspend fun read(context: Context, manifest: PluginManifest, digest: String, request: Request,
        lease: PluginAccountVault.Lease, guard: () -> Boolean): JSONObject = withContext(Dispatchers.IO) {
        val source = ReviewedKugouMedia.source(manifest, digest) ?: error("PERMISSION_DENIED")
        check(lease.policy == manifest.authentication && lease.source == manifest.sourceId &&
            PluginCapability.Playlists in manifest.capabilities && PluginCapability.UserLibrary in manifest.capabilities) { "AUTH_EXPIRED" }
        val uid = lease.fields["userid"]?.toLongOrNull()?.takeIf { it > 0 } ?: error("AUTH_EXPIRED")
        val seed = if (source == MusicSource.KugouLite) KugouSessionStore.readLite(context) else KugouSessionStore.read(context)
        val linked = lease.linkedFingerprint != null
        if (linked) check(KugouLinkedIdentity.matchesKugouGrant(source, seed, lease.fields)) { "AUTH_EXPIRED" }
        val session = if (linked) seed else seed.copy(userId = uid, token = lease.fields["token"] ?: error("AUTH_EXPIRED"),
            mid = lease.fields["mid"] ?: error("AUTH_EXPIRED"), dfid = lease.fields["dfid"] ?: error("AUTH_EXPIRED"),
            auth = "", vipToken = "", vipType = 0, vipActive = false, superVip = false, vipExpiresAtEpochSeconds = 0L, freeListenEligible = false)
        val coroutine = currentCoroutineContext()
        fun pinned(): KugouSession {
            coroutine.ensureActive()
            check(guard() && lease.current() && lease.expiresAt?.let { it > System.currentTimeMillis() } != false) { "CANCELLED" }
            return session
        }
        val transport = MeloXHttpClient.shared.newBuilder().followRedirects(false).followSslRedirects(false).build()
        val client = KugouPlaylistClient(::pinned, transport, source)
        val root = client.playlistInfo(request.id, pinned())
        pinned()
        verifyAccount(root, uid)
        val row = matchSummary(root, request.id)
        val title = value(row, "specialname", "special_name", "listname", "list_name", "name", "title") ?: error("NOT_FOUND")
        val summary = JSONObject().put("id", request.id).put("title", title).put("artworkUrl", cover(row, manifest))
        val windows = JSONArray()
        var total: Long? = null
        var from = request.firstWire
        while (from < request.end) {
            val reply = client.playlistFiles(request.id, from, pinned())
            pinned()
            verifyAccount(reply, uid)
            val batch = files(reply, request.id)
            if (batch.total != null) {
                check(total == null || total == batch.total) { "CONFLICT" }
                total = batch.total
            }
            val limit = total
            if (limit != null) check(batch.rows.size.toLong() == (limit - from).coerceIn(0, wireSize)) { "CONFLICT" }
            windows.put(JSONObject().put("offset", from).put("rows", JSONArray(batch.rows.map { track(it, manifest) })))
            if (batch.rows.size < wireSize || limit != null && from + wireSize >= limit) break
            from += wireSize
        }
        pinned()
        JSONObject().put("summary", summary).put("windows", windows).put("total", total)
    }
}
