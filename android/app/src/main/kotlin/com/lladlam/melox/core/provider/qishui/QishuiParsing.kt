package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.music.model.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

/** Protocol field mapping adapted from guowenye/qishui-api (MIT, Copyright 2026 arrow). */
internal object QishuiParsing {
    fun objects(array: JSONArray?): List<JSONObject> = (0 until (array?.length() ?: 0)).mapNotNull { array?.optJSONObject(it) }
    fun text(json: JSONObject?, key: String): String = json?.opt(key)?.takeUnless { it == JSONObject.NULL }?.toString().orEmpty()
    private fun id(value: String) = value.takeIf(String::isNotBlank)?.let { MusicResourceId(MusicSource.Qishui, it) }

    /**
     * 字节图片 CDN 的免签名直链。
     *
     * 车机/搜索返回的封面是 `{urls:[luna base], uri:"tos-cn-...", template_prefix, need_complete_url:false}`，
     * 按 `urls[0]+uri` 拼出来是**需要签名的 luna 图床**，一律 400/403。
     * 实测正确格式是 `https://p3.douyinpic.com/aweme/720x720/{uri}.jpeg`（720/1080 可用，
     * 360 会 400）——**不需要任何签名**，和艺人头像同一套规则。
     */
    private fun awemeImageUrl(uri: String): String {
        val clean = uri.trim().trimStart('/')
        // 有的 uri 已带扩展名（如 `ies-music/xxx.jpeg`），别再补一个 `.jpeg`。
        val hasExt = Regex("""\.(jpe?g|png|webp|heic)$""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        return "https://p3.douyinpic.com/aweme/720x720/$clean" + if (hasExt) "" else ".jpeg"
    }

    fun image(value: Any?): String? = when (value) {
        is String -> value.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        is JSONArray -> image(value.opt(0))
        is JSONObject -> image(value.opt("url")) ?: image(value.opt("urls"))?.let { base ->
            // 完整 aweme 直链原样返回；luna 裸 base 改走免签名 aweme 路径。
            if (base.contains("/aweme/")) base else text(value, "uri").takeIf(String::isNotBlank)?.let(::awemeImageUrl)
        } ?: text(value, "uri").takeIf(String::isNotBlank)?.let { uri ->
            if (uri.startsWith("http")) uri else awemeImageUrl(uri)
        }
        else -> null
    }

    fun track(resource: JSONObject): MusicTrack? {
        val entity = resource.optJSONObject("entity") ?: resource
        val track = entity.optJSONObject("track_wrapper")?.optJSONObject("track")
            ?: entity.optJSONObject("track") ?: entity
        val trackId = id(text(track, "id")) ?: return null
        val name = text(track, "name").ifBlank { text(track, "trackName") }
        if (name.isBlank()) return null
        val album = track.optJSONObject("album")
        val artwork = image(album?.opt("url_cover")) ?: image(album?.opt("cover_url"))
        val rawBitrate = listOf("bit_rate", "bitrate", "max_bitrate", "br")
            .map { track.optInt(it, 0) }
            .maxOrNull()
            ?.takeIf { it > 0 }
            ?.let { if (it < 10_000) it * 1_000 else it }
        return MusicTrack(
            id = trackId, title = name,
            artists = objects(track.optJSONArray("artists")).map { artist ->
                MusicArtistRef(id(text(artist, "id")), text(artist, "name").ifBlank {
                    text(artist, "simple_display_name").ifBlank { text(artist.optJSONObject("user_info"), "nickname") }
                })
            }.filter { it.name.isNotBlank() },
            album = album?.let { MusicAlbumRef(id(text(it, "id")), text(it, "name"), artwork) },
            artworkUrl = artwork,
            durationMs = track.optLong("duration", track.optLong("duration_ms", 0)).takeIf { it > 0 },
            availability = if (track.optBoolean("is_playable", true)) {
                TrackAvailability.Playable
            } else {
                TrackAvailability.Unknown
            },
            bestQuality = audioQualityForBitrate(rawBitrate),
            bestBitrate = rawBitrate,
        )
    }

    fun playlist(resource: JSONObject): MusicPlaylistSummary? {
        val entity = resource.optJSONObject("entity") ?: resource
        val playlist = entity.optJSONObject("playlist") ?: entity
        val playlistId = id(text(playlist, "id")) ?: return null
        val title = text(playlist, "title").ifBlank { text(playlist, "name") }
        if (title.isBlank()) return null
        return MusicPlaylistSummary(
            id = playlistId, title = title,
            artworkUrl = image(playlist.opt("url_cover")) ?: image(playlist.opt("cover_url")),
            description = text(playlist, "description").ifBlank { text(playlist, "intro") }.takeIf(String::isNotBlank),
            trackCount = playlist.optInt("count_tracks", playlist.optInt("track_count", -1)).takeIf { it >= 0 },
            isEditable = false,
        )
    }

    fun searchResources(body: JSONObject): List<JSONObject> = objects(body.optJSONArray("result_groups"))
        .flatMap { objects(it.optJSONArray("data")) }
        .ifEmpty { objects(body.optJSONArray("tracks")) }

    data class Audio(val url: String, val bitrate: Int, val format: String?, val durationMs: Long?, val expiresAtMs: Long?, val preview: Boolean, val tier: AudioQualityTier? = null)

    fun audio(body: JSONObject, fullDurationMs: Long?, quality: AudioQualityTier, requireFull: Boolean = false): Audio? {
        val player = body.optJSONObject("track_player") ?: return null
        val model = player.optJSONObject("video_model") ?: runCatching { JSONObject(text(player, "video_model")) }.getOrNull() ?: return null
        val rawList = model.opt("video_list")
        val variants = when (rawList) {
            is JSONArray -> objects(rawList)
            is JSONObject -> rawList.keys().asSequence().mapNotNull { rawList.optJSONObject(it) }.toList()
            else -> emptyList()
        }
        // Only resolve clear audio supplied by the user's current upstream session.
        if (text(model, "spade_a").isNotBlank() || text(player, "spade_a").isNotBlank()) return null
        val candidates = variants.filter { text(it, "spade_a").isBlank() }.mapNotNull { variant ->
            val url = listOf(text(variant, "main_url"), text(variant, "backup_url"))
                .firstOrNull(::isAudioUrl) ?: return@mapNotNull null
            Triple(variant, url, variant.optJSONObject("video_meta")?.optInt("bitrate", 0) ?: 0)
        }.sortedBy { it.third }
        if (requireFull) {
            val duration = carDuration(model.optDouble("video_duration"))
            val expiry = carExpiry(player.optLong("expire_at"), model.optLong("url_expire"))
            if (!matchesFullDuration(duration, fullDurationMs) || carPreview(player) || carPreview(model) ||
                expiry?.let { it <= System.currentTimeMillis() } == true || carEncrypted(player) || carEncrypted(model)) return null
            return candidates.mapNotNull { (entry, url, bitrate) ->
                val meta = entry.optJSONObject("video_meta")
                val format = text(meta, "vtype").takeIf(String::isNotBlank)
                val tier = knownCarQuality(text(meta, "quality")) ?: return@mapNotNull null
                if (carEncrypted(entry) || carPreview(entry) || tier > quality || bitrate <= 0 && format == null) return@mapNotNull null
                Audio(url, bitrate, format, duration, expiry, preview = false, tier = tier)
            }.maxWithOrNull(compareBy<Audio> { requireNotNull(it.tier) }.thenBy { it.bitrate })
        }
        val selected = (if (quality == AudioQualityTier.Standard) candidates.firstOrNull() else candidates.lastOrNull()) ?: return null
        val duration = (model.optDouble("video_duration", 0.0) * 1_000).toLong().takeIf { it > 0 }
        val expiry = player.optLong("expire_at", model.optLong("url_expire", 0)).takeIf { it > 0 }?.let { if (it < 10_000_000_000L) it * 1_000 else it }
        return Audio(selected.second, selected.third, text(selected.first.optJSONObject("video_meta"), "vtype").takeIf(String::isNotBlank),
            duration, expiry, player.optBoolean("is_preview") || (duration != null && fullDurationMs != null && duration + 2_000 < fullDurationMs))
    }

    fun isAudioUrl(value: String): Boolean {
        val url = value.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
            listOf("douyin.com", "qishui.com", "douyinvod.com", "bytedance.com", "bytedance.net", "byted.org", "bytecdn.cn", "bytecdntp.com", "snssdk.com")
                .any { url.host == it || url.host.endsWith(".$it") }
    }

    // ================= 车机开放平台（open.douyin.com/api/luna/v1/platform）实体 =================

    /** /search/ 返回：result_groups[].data[].entity.track（与 luna/pc 的 result_groups 同构）。 */
    fun carSearchTracks(body: JSONObject): List<JSONObject> {
        val groups = objects(body.optJSONArray("result_groups"))
        val trackGroup = groups.firstOrNull { text(it, "id").endsWith("tracks") } ?: groups.firstOrNull()
        val rows = trackGroup?.optJSONArray("data") ?: return emptyList()
        return objects(rows).mapNotNull { it.optJSONObject("entity")?.optJSONObject("track") }
    }

    /**
     * 车机曲目 → MusicTrack。
     * 结构（实测 2026-12-17）：`{id, base_info:{id,name,duration_ms}, related_info:{album_link,artist_links},
     * display_info:{cover_url:{urls,uri,template_prefix}}, commerce_info:{quality_map}}`。
     * ⚠ 封面只给 `uri` 片段（CDN 需完整签名模板），拼出的 URL 可能 400 ⇒ 尽力而为，取不到就占位图。
     */
    fun carTrack(resource: JSONObject): MusicTrack? {
        val track = resource.optJSONObject("track_entity") ?: resource.optJSONObject("entity") ?: resource
        val base = track.optJSONObject("base_info") ?: track
        val id = text(base, "id").ifBlank { text(track, "id") }
        val name = text(base, "name").ifBlank { text(track, "name") }
        if (id.isBlank() || name.isBlank()) return null
        val related = track.optJSONObject("related_info")
        val albumLink = related?.optJSONObject("album_link")
        val display = track.optJSONObject("display_info")
        val cover = image(display?.optJSONObject("cover_url")) ?: image(display?.opt("cover"))
        val artists = objects(related?.optJSONArray("artist_links")).mapNotNull { artist ->
            val artistName = text(artist, "name").ifBlank { text(artist, "simple_display_name") }
            if (artistName.isBlank()) null
            else MusicArtistRef(id(text(artist, "id")), artistName)
        }
        val duration = base.optLong("duration_ms", track.optLong("duration_ms", 0)).takeIf { it > 0 }
        return MusicTrack(
            id = MusicResourceId(MusicSource.Qishui, id),
            title = name,
            artists = artists,
            album = albumLink?.let { MusicAlbumRef(id(text(it, "id")), text(it, "name"), cover) },
            artworkUrl = cover,
            durationMs = duration,
            availability = TrackAvailability.Playable,
            bestQuality = qualityFromMap(track.optJSONObject("commerce_info")?.optJSONObject("quality_map")),
        )
    }

    /**
     * 车机歌单 → MusicPlaylistSummary。结构：`{base_info:{id,title,desc,owner_id,type},
     * display_info:{url_cover}, resource_cnt:{track_cnt}}`（与 `/playlist/detail`、`/me/playlist/` 同构）。
     */
    fun carPlaylist(resource: JSONObject): MusicPlaylistSummary? {
        val playlist = resource.optJSONObject("playlist") ?: resource
        val base = playlist.optJSONObject("base_info") ?: playlist
        val id = text(base, "id").ifBlank { text(playlist, "id") }
        val title = text(base, "title").ifBlank { text(base, "name") }
        if (id.isBlank() || title.isBlank()) return null
        val display = playlist.optJSONObject("display_info")
        val cover = image(display?.optJSONObject("url_cover")) ?: image(display?.opt("cover_url"))
        val count = playlist.optJSONObject("resource_cnt")?.optInt("track_cnt", -1)
            ?: playlist.optInt("count_tracks", -1)
        return MusicPlaylistSummary(
            id = MusicResourceId(MusicSource.Qishui, id),
            title = title,
            artworkUrl = cover,
            description = text(base, "desc").ifBlank { text(playlist, "description") }.takeIf(String::isNotBlank),
            trackCount = count.takeIf { it >= 0 },
            isEditable = false,
        )
    }

    private fun qualityFromMap(map: JSONObject?): AudioQualityTier? {
        if (map == null) return null
        val levels = map.keys().asSequence().map { it.lowercase() }.toList()
        return when {
            "hires" in levels || "hi_res" in levels -> AudioQualityTier.HiResolution
            "lossless" in levels -> AudioQualityTier.Lossless
            "higher" in levels || "highest" in levels || "high" in levels -> AudioQualityTier.High
            "medium" in levels || "standard" in levels -> AudioQualityTier.Standard
            else -> null
        }
    }

    /**
     * 车机 player_info → Audio。结构（对齐 node playback.cjs）：
     * `player_info.{full|preview}.video_model_info.video_model`（可能是 JSON 字符串）→ `video_list[]`，
     * 每项 `{main_url, video_meta:{quality,bitrate}, encrypt_info}`。只取明文、https 且被信任主机的地址。
     */
    fun carAudio(trackEntity: JSONObject, fullDurationMs: Long?, quality: AudioQualityTier): Audio? =
        carCandidates(trackEntity, fullDurationMs, quality).firstOrNull()

    internal fun carCandidates(trackEntity: JSONObject, fullDurationMs: Long?, quality: AudioQualityTier,
        strictMetadata: Boolean = false): List<Audio> {
        val player = trackEntity.optJSONObject("player_info") ?: return emptyList()
        for (variant in listOf("full", "preview")) {
            val entry = player.optJSONObject(variant) ?: continue
            val info = entry.optJSONObject("video_model_info") ?: continue
            val model = info.opt("video_model").let { raw ->
                when (raw) {
                    is JSONObject -> raw
                    is String -> runCatching { JSONObject(raw) }.getOrNull()
                    else -> null
                }
            } ?: continue
            if (carEncrypted(model) || carEncrypted(info)) continue
            val candidates = objects(model.optJSONArray("video_list")).mapNotNull { item ->
                if (carEncrypted(item)) return@mapNotNull null
                val url = text(item, "main_url").takeIf(::isAudioUrl) ?: return@mapNotNull null
                val meta = item.optJSONObject("video_meta")
                val rawQuality = text(meta, "quality")
                val tier = (if (strictMetadata) knownCarQuality(rawQuality) else carQuality(rawQuality)) ?: return@mapNotNull null
                CarVariant(url, tier, meta?.optInt("bitrate", 0) ?: 0,
                    text(meta, "vtype").takeIf(String::isNotBlank))
            }
            if (candidates.isEmpty()) continue
            val rank = { tier: AudioQualityTier -> carQualityRank(tier) }
            val allowed = candidates.filter { rank(it.quality) <= rank(quality) }
            val expiry = carExpiry(info.optLong("expire_at"), model.optLong("url_expire"))
            if (expiry != null && expiry <= System.currentTimeMillis()) continue
            val duration = carDuration(model.optDouble("video_duration"))
            if (strictMetadata && variant == "full" && !matchesFullDuration(duration, fullDurationMs)) continue
            val preview = variant == "preview" || carPreview(entry) || carPreview(info) || carPreview(model) ||
                (duration != null && fullDurationMs != null && duration + 2000 < fullDurationMs)
            val eligible = if (strictMetadata) allowed else allowed.ifEmpty { candidates }
            if (eligible.isEmpty()) continue
            return eligible.sortedWith(compareByDescending<CarVariant> { rank(it.quality) }
                .thenByDescending { it.bitrate }).map { Audio(it.url, it.bitrate, it.format, duration, expiry, preview, it.quality) }
        }
        return emptyList()
    }

    internal fun carEncrypted(item: JSONObject): Boolean {
        val enc = item.optJSONObject("encrypt_info")
        return text(item, "spade_a").isNotBlank() || enc?.optBoolean("encrypt", false) == true || text(enc, "spade_a").isNotBlank() ||
            text(item, "PlayAuth").isNotBlank() || item.optInt("Encrypt", 0) != 0
    }

    /** node playback.cjs：medium→standard, higher→high, highest→high, lossless→lossless, hi_res→hires。 */
    internal fun carDuration(seconds: Double): Long? = seconds.takeIf { it.isFinite() && it > 0 && it <= 86_400 }
        ?.let { (it * 1_000).toLong().takeIf { ms -> ms > 0 } }

    internal fun matchesFullDuration(actual: Long?, expected: Long?): Boolean =
        actual != null && expected != null && expected in 1..86_400_000L && actual in (expected - 2_000)..(expected + 2_000)

    internal fun carExpiry(vararg values: Long): Long? = values.filter { it > 0 }
        .minOfOrNull { if (it < 10_000_000_000L) it * 1_000 else it }

    internal fun carPreview(item: JSONObject): Boolean = item.optBoolean("is_preview") || item.optInt("is_preview") == 1 ||
        item.optBoolean("IsPreview") || item.optInt("IsPreview") == 1

    internal fun carQuality(raw: String?): AudioQualityTier = knownCarQuality(raw) ?: AudioQualityTier.Standard
    internal fun knownCarQuality(raw: String?): AudioQualityTier? = when (raw?.lowercase()) {
        "medium", "standard" -> AudioQualityTier.Standard
        "higher", "highest", "high" -> AudioQualityTier.High
        "lossless" -> AudioQualityTier.Lossless
        "hi_res", "hires" -> AudioQualityTier.HiResolution
        else -> null
    }

    internal fun carQualityRank(tier: AudioQualityTier): Int = when (tier) {
        AudioQualityTier.Standard -> 0
        AudioQualityTier.High -> 1
        AudioQualityTier.Lossless -> 2
        AudioQualityTier.HiResolution, AudioQualityTier.Immersive, AudioQualityTier.Master -> 3
    }

    internal data class CarVariant(val url: String, val quality: AudioQualityTier, val bitrate: Int, val format: String? = null)

    /**
     * KRC（逐字时间轴）→ LRC。车机歌词 `lyric_entity.content` 形如
     * `[16389,3639]<0,421,0>雨<960,421,0>下...`；同一行内音节间隔 > 1.2s 时拆成多条 LRC。
     */
    fun krcToLrc(krc: String): String? {
        if (krc.isBlank()) return null
        if (krc.contains(Regex("""\[\d{1,2}:\d{2}(\.\d{1,3})?]"""))) return krc // 已是 LRC
        val linePattern = Regex("""\[(\d+),(\d+)](.*)""")
        val groupPattern = Regex("""<(\d+),(\d+),\d+>([^<]*)""")
        val out = StringBuilder()
        var emitted = false
        for (raw in krc.lineSequence()) {
            val line = linePattern.find(raw) ?: continue
            val start = line.groupValues[1].toLongOrNull() ?: continue
            val syllables = groupPattern.findAll(line.groupValues[3]).map { g ->
                val off = g.groupValues[1].toLongOrNull() ?: 0L
                val dur = g.groupValues[2].toLongOrNull() ?: 0L
                Triple(start + off, dur, g.groupValues[3])
            }.toList()
            if (syllables.isEmpty()) continue
            var lineTime = syllables[0].first
            var text = StringBuilder()
            var prevEnd = syllables[0].first
            for ((time, dur, word) in syllables) {
                if (text.isNotEmpty() && time - prevEnd > 1_200) {
                    emitLrc(out, lineTime, text.toString()); emitted = true
                    text = StringBuilder(); lineTime = time
                }
                text.append(word)
                prevEnd = time + dur
            }
            if (text.isNotEmpty()) { emitLrc(out, lineTime, text.toString()); emitted = true }
        }
        return if (emitted) out.toString().trimEnd() else null
    }

    private fun emitLrc(out: StringBuilder, ms: Long, text: String) {
        val totalCs = (ms / 10).coerceAtLeast(0)
        val m = totalCs / 6000
        val s = (totalCs % 6000) / 100
        val cs = totalCs % 100
        out.append("[%02d:%02d.%02d]%s\n".format(m, s, cs, text))
    }
}
