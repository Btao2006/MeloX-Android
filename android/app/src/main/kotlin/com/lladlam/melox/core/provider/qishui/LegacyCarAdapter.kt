package com.lladlam.melox.core.provider.qishui

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.lladlam.melox.core.plugin.*
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/** The signed transport owns the ticket. Only projected metadata goes to the offline worker. */
internal class LegacyCarAdapter(private val context: Context?, private val session: () -> QishuiSession) {
    companion object {
        private fun binding(key: String) = Binding(MusicSource.Qishui, "org.melox.qishui", Regex("[1-9][0-9]{0,31}"),
            ReviewedMigrationPackages.approved(MusicSource.Qishui), key)
        val catalog = binding("legacy_car_metadata")
        val lyrics = binding("legacy_car_lyrics")
        val favorites = binding("legacy_car_favorites")

        internal fun fixedFavorite(id: String, favorite: Boolean): Pair<String, JSONObject> {
            require(favorites.accepts(id)) { "INVALID_ARGUMENT" }
            val body = JSONObject().put("media", JSONArray().put(JSONObject().put("id", id).put("type", "track")))
            if (favorite) body.put("scene", "").put("collect_action", 1)
            return (if (favorite) "/media/collect/" else "/media/cancel/collect/") to body
        }

        internal fun validate(plan: JSONObject, id: String, favorite: Boolean): Pair<String, JSONObject> {
            require(plan.length() == 4 && favorites.accepts(id) && plan.get("id") == id && plan.get("favorite") == favorite)
            val op = if (favorite) "collect" else "cancelCollect"
            require(plan.get("operation") == op)
            val raw = plan.get("payload") as String
            PluginJson.check(raw, 4096)
            val payload = JSONObject(raw)
            val allowed = if (favorite) setOf("media", "scene", "collect_action") else setOf("media")
            require(payload.keys().asSequence().toSet() == allowed)
            val refs = payload.getJSONArray("media")
            require(refs.length() == 1)
            val ref = refs.getJSONObject(0)
            require(ref.length() == 2 && ref.get("id") == id && ref.get("type") == "track")
            if (favorite) require(payload.get("scene") == "" && payload.get("collect_action") == 1)
            return fixedFavorite(id, favorite)
        }
    }

    private suspend fun <T> adapt(binding: Binding, action: suspend PluginMusicProvider.(() -> Boolean) -> T): T? {
        val app = context ?: return null
        binding.initialize(app)
        if (!binding.enabled.value) return null
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[binding.source] as? PluginMusicProvider ?: return null
        if (!binding.approved(plugin.archiveDigest) || PluginCapability.SessionAdapter !in plugin.manifest.capabilities) return null
        val before = session()
        fun current() = session() == before && registry[binding.source] === plugin && binding.approved(plugin.archiveDigest)
        return try { plugin.action(::current).also { check(current()) } }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            check(current()) { "账号或插件已切换" }
            if (binding === favorites) throw e
            null
        }
    }

    suspend fun convertLyrics(raw: String): String? {
        if (raw.length > 24000) return null
        return adapt(lyrics) { guard -> sessionLyrics(raw, guard).takeIf(String::isNotBlank) }
    }

    suspend fun plan(id: String, favorite: Boolean) = adapt(favorites) { guard ->
        validate(sessionFavorite(id, favorite, guard), id, favorite)
        guard
    }

    private fun JSONObject.only(vararg names: String) = JSONObject().also { out ->
        for (name in names) if (has(name) && !isNull(name)) out.put(name, get(name))
    }
    private fun JSONObject.idText() = QishuiParsing.text(this, "id")
    private fun JSONObject.base() = optJSONObject("base_info") ?: this
    private fun JSONObject.display() = optJSONObject("display_info")
    private fun JSONObject.trackEntity() = optJSONObject("track_entity") ?: optJSONObject("entity") ?: this
    private fun JSONObject.listEntity() = optJSONObject("playlist") ?: this
    private fun projectTrack(row: JSONObject): JSONObject {
        val t = row.trackEntity()
        val related = t.optJSONObject("related_info")
        val artists = QishuiParsing.objects(related?.optJSONArray("artist_links")).take(32).map {
            it.only("name", "simple_display_name").put("id", it.idText())
        }
        val album = related?.optJSONObject("album_link")?.let { it.only("name").put("id", it.idText()) }
        val levels = JSONObject()
        t.optJSONObject("commerce_info")?.optJSONObject("quality_map")?.keys()?.forEach { levels.put(it, true) }
        return t.only("name", "duration_ms").put("id", t.idText())
            .put("base_info", t.base().only("name", "duration_ms").put("id", t.base().idText().ifBlank { t.idText() }))
            .put("related_info", JSONObject().put("artist_links", JSONArray(artists)).put("album_link", album))
            .put("commerce_info", JSONObject().put("quality_map", levels))
    }
    suspend fun tracks(rows: List<JSONObject>) = adapt(catalog) { guard ->
        rows.chunked(40).flatMap { batch ->
            val projected = batch.map(::projectTrack)
            sessionTracks(projected, guard).mapIndexed { index, item ->
                require(item.id.value == projected[index].base().idText())
                val display = batch[index].trackEntity().display()
                val cover = QishuiParsing.image(display?.opt("cover_url")) ?: QishuiParsing.image(display?.opt("cover"))
                LegacyQishuiSearch.legacyTrack(item).copy(artworkUrl = cover, album = item.album?.copy(
                    id = item.album?.id?.let { MusicResourceId(MusicSource.Qishui, it.value) }, artworkUrl = cover))
            }
        }
    }
    suspend fun playlists(rows: List<JSONObject>) = adapt(catalog) { guard ->
        rows.chunked(40).flatMap { batch ->
            val projected = batch.map { row ->
                val p = row.listEntity()
                val base = p.base().only("name", "title", "desc", "type")
                    .put("id", p.base().idText().ifBlank { p.idText() })
                p.only("count_tracks", "description").put("base_info", base)
                    .put("resource_cnt", p.optJSONObject("resource_cnt")?.only("track_cnt"))
            }
            sessionPlaylists(projected, guard).mapIndexed { index, item ->
                require(item.id.value == projected[index].base().idText() && catalog.accepts(item.id.value))
                require(item.creatorId == null)
                val entity = batch[index].listEntity()
                val display = entity.display()
                val owner = QishuiParsing.text(entity.base(), "owner_id").ifBlank { QishuiParsing.text(entity, "owner_id") }
                item.copy(id = MusicResourceId(MusicSource.Qishui, item.id.value), isEditable = false,
                    creatorId = owner.takeIf(String::isNotBlank),
                    artworkUrl = QishuiParsing.image(display?.opt("url_cover")) ?: QishuiParsing.image(display?.opt("cover_url")))
            }
        }
    }
}
