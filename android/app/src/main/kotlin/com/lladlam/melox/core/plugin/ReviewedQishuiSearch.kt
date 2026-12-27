package com.lladlam.melox.core.plugin

import android.content.Context
import android.os.SystemClock
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.lladlam.melox.core.network.MeloXHttpClient
import com.lladlam.melox.core.provider.qishui.QishuiCarClient
import com.lladlam.melox.core.provider.qishui.QishuiGuestSearchWindow
import com.lladlam.melox.core.provider.qishui.QishuiParsing
import com.lladlam.melox.core.provider.qishui.QishuiSession
import com.lladlam.melox.core.provider.qishui.QishuiSessionStore
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

/** A fixed anonymous transport. Only an allowlisted projection of public track fields crosses the worker boundary. */
internal class ReviewedQishuiSearch(private val context: Context, private val manifest: PluginManifest, private val digest: String) {
    data class Request(val query: String, val page: Int, val size: Int)

    companion object {
        val binding = Binding(MusicSource.Qishui, "org.melox.qishui", Regex("[1-9][0-9]{0,31}"),
            ReviewedMigrationPackages.approved(MusicSource.Qishui), "legacy_car_search")
        private val artwork = Regex("https://p3\\.douyinpic\\.com/aweme/(?:720x720|1080x1080)/[A-Za-z0-9/_~.%-]{1,512}")
        private val tiers = setOf("hires", "hi_res", "lossless", "higher", "highest", "high", "medium", "standard")

        fun request(args: JSONArray): Request {
            require(args.length() == 3) { "INVALID_ARGUMENT" }
            val query = args.get(0) as? String ?: error("INVALID_ARGUMENT")
            val page = args.get(1) as? Int ?: error("INVALID_ARGUMENT")
            val size = args.get(2) as? Int ?: error("INVALID_ARGUMENT")
            require(query.length <= 1024 && page in 1..500 && size in 1..100) { "INVALID_ARGUMENT" }
            return Request(query.trim(), page, size)
        }

        private fun id(value: Any?): String? = when (value) {
            is String, is Int, is Long -> value.toString().takeIf(binding::accepts)
            else -> null
        }
        private fun name(row: JSONObject?, key: String, bound: Int): String? =
            (row?.opt(key) as? String)?.trim()?.take(bound)?.takeIf(String::isNotBlank)

        fun project(body: JSONObject, allowArt: Boolean): QishuiGuestSearchWindow.Batch {
            val groups = body.optJSONArray("result_groups") ?: throw IOException("汽水未返回搜索结果")
            if (groups.length() == 0) return QishuiGuestSearchWindow.Batch(0, emptyList(), false)
            val buckets = QishuiParsing.objects(groups)
            val group = buckets.firstOrNull { QishuiParsing.text(it, "id").endsWith("tracks") } ?: buckets.singleOrNull()
                ?: return QishuiGuestSearchWindow.Batch(0, emptyList(), false)
            val rows = group.optJSONArray("data") ?: throw IOException("汽水未返回歌曲列表")
            if (rows.length() > 120) throw IOException("汽水搜索批次过长")
            val more = when (group.opt("has_more")) {
                true, 1, 1L -> true
                false, 0, 0L -> false
                else -> if (rows.length() == 0) false else throw IOException("汽水未声明搜索分页状态")
            }
            val projected = QishuiParsing.objects(rows).mapNotNull { row ->
                val track = row.optJSONObject("entity")?.optJSONObject("track") ?: return@mapNotNull null
                val base = track.optJSONObject("base_info") ?: track
                val trackId = id(base.opt("id")) ?: id(track.opt("id")) ?: return@mapNotNull null
                if (id(track.opt("id"))?.let { it != trackId } == true) return@mapNotNull null
                val title = name(base, "name", 1024) ?: name(track, "name", 1024) ?: return@mapNotNull null
                val duration = base.optLong("duration_ms", track.optLong("duration_ms", 0)).takeIf { it in 1L..86_400_000L }
                val related = track.optJSONObject("related_info")
                val artists = QishuiParsing.objects(related?.optJSONArray("artist_links")).take(16).mapNotNull artistRow@ { artist ->
                    val artistName = name(artist, "name", 512) ?: name(artist, "simple_display_name", 512) ?: return@artistRow null
                    JSONObject().put("name", artistName).put("id", id(artist.opt("id")))
                }
                val album = related?.optJSONObject("album_link")?.let { album ->
                    name(album, "name", 1024)?.let { JSONObject().put("name", it).put("id", id(album.opt("id"))) }
                }
                val quality = track.optJSONObject("commerce_info")?.optJSONObject("quality_map")
                val keys = quality?.keys()?.asSequence()?.map { it.lowercase() }?.filter { it in tiers }?.distinct()?.toList().orEmpty()
                val display = track.optJSONObject("display_info")
                val cover = if (allowArt) (QishuiParsing.image(display?.opt("cover_url")) ?: QishuiParsing.image(display?.opt("cover")))
                    ?.takeIf(artwork::matches) else null
                JSONObject().put("id", trackId).put("name", title).put("duration_ms", duration)
                    .put("artists", JSONArray(artists)).put("album", album).put("qualityKeys", JSONArray(keys)).put("artworkUrl", cover)
            }
            if (rows.length() > 0 && projected.isEmpty()) throw IOException("汽水没有返回可识别的歌曲")
            return QishuiGuestSearchWindow.Batch(rows.length(), projected, more)
        }
    }

    fun trusted(): Boolean = manifest.sourceId == binding.source && binding.isTrusted(digest) && PluginCapability.Search in manifest.capabilities

    fun approved(): Boolean {
        binding.initialize(context)
        return trusted() && binding.approved(digest)
    }

    // Accessed only under the provider runtime gate, not from the HTTP executor.
    private data class Route(val car: Boolean, val stamp: String?, val revision: Long)
    private val routes = LinkedHashMap<Pair<String, Int>, Route>(8, 0.75f, true)

    fun start(args: JSONArray, car: Boolean, stamp: String?, revision: Long) {
        val request = request(args)
        if (request.query.isEmpty()) return
        val key = request.query to request.size
        if (request.page == 1) routes.remove(key)
        else check(routes[key] == Route(car, stamp, revision)) { "NOT_FOUND" }
    }

    fun finish(args: JSONArray, car: Boolean, stamp: String?, revision: Long) {
        val request = request(args)
        if (request.page != 1 || request.query.isEmpty()) return
        routes[request.query to request.size] = Route(car, stamp, revision)
        if (routes.size > 8) routes.remove(routes.keys.first())
    }

    private val guest by lazy { QishuiSession(carDeviceId = QishuiSessionStore.carDeviceId(context)) }
    private val client by lazy {
        val fixed = MeloXHttpClient.shared.newBuilder().followRedirects(false).followSslRedirects(false).build()
        QishuiCarClient({ guest }, { guest.carDeviceId }, fixed)
    }
    private val window = QishuiGuestSearchWindow(SystemClock::elapsedRealtime)

    suspend fun run(args: JSONArray, scope: Pair<String?, Long>, current: () -> Boolean): JSONObject {
        val (query, index, size) = request(args)
        check(current()) { "CANCELLED" }
        if (query.isEmpty()) return JSONObject().put("rows", JSONArray()).put("hasMore", false)
        val page = window.page(scope, query, index, size, current) { offset, searchId ->
            project(client.searchReply(query, offset, searchId, guest, current), "p3.douyinpic.com" in manifest.networkDomains)
        }
        return JSONObject().put("rows", JSONArray(page.rows)).put("hasMore", page.more)
    }
}
