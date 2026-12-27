package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.TrackIsrc
import org.json.JSONArray
import org.json.JSONObject

/** Structural API-v1 boundary, shared by every Provider method before model mapping.
 * Unknown fields are ignored for forward compatibility; present optional fields must have their
 * declared type (null is not absence). Network/account/media policy is checked separately.
 */
internal object PluginWireContract {
    fun check(method: String, raw: String) {
        PluginJson.check(raw)
        when (method) {
            "isFavorite" -> { require(raw.trim() in setOf("true", "false")); return }
            "setFavorite", "addTrackToPlaylist", "renamePlaylist", "deletePlaylist", "removePlaylistMember", "movePlaylistMember" -> { require(raw.trim() == "null"); return }
            "accountSummary" -> if (raw.trim() == "null") return
        }
        val value = JSONObject(raw)
        when (method) {
            "trackComments" -> {
                array(value, "hotComments", 0, 100, ::comment)
                array(value, "comments", 0, 100, ::comment)
                val next = number(value, "nextOffset", 0, Int.MAX_VALUE.toLong())
                number(value, "totalCount", next, Int.MAX_VALUE.toLong())
                number(value, "beforeTime"); boolean(value, "hasMore")
                require(!value.getBoolean("hasMore") || value.getJSONArray("comments").length() > 0)
            }
            "commentReplies" -> {
                optional(value, "owner") { comment(value.getJSONObject(it)) }
                array(value, "replies", 0, 100, ::comment)
                val n = value.getJSONArray("replies").length()
                number(value, "totalCount", n.toLong(), Int.MAX_VALUE.toLong()); boolean(value, "hasMore")
                val cursor = number(value, "nextTime", -1)
                require(!value.getBoolean("hasMore") || (n > 0 && cursor > 0))
            }
            "trackWiki" -> array(value, "sections", 0, 64) { section ->
                text(section, "title", 512)
                val lines = section.getJSONArray("lines")
                require(lines.length() in 1..128)
                for (i in 0 until lines.length()) {
                    val line = lines.get(i)
                    require(line is String && line.isNotBlank() && line.length <= 4096)
                }
            }
            "subscriptionStatus" -> {
                boolean(value, "active"); boolean(value, "premium"); boolean(value, "freeListen")
                number(value, "tier", 0, Int.MAX_VALUE.toLong()); number(value, "expiresAtSeconds", 0, 253402300799L)
            }
            "favoriteTrackIds" -> {
                val ids = value.getJSONArray("ids")
                require(ids.length() <= 10000)
                val seen = mutableSetOf<String>()
                for (i in 0 until ids.length()) {
                    val item = ids.get(i)
                    require(item is String && item.isNotBlank() && item.toByteArray().size <= 4096 && seen.add(item))
                }
            }
            "sessionPlaylists" -> array(value, "items", 0, 100, ::playlist)
            "cloudTracks" -> {
                supplementalPage(value)
                number(value, "usedBytes"); number(value, "maxBytes")
                array(value, "items", 0, 200) { item ->
                    id(item); number(item, "fileSize"); number(item, "bitrate", 0, Int.MAX_VALUE.toLong())
                    number(item, "addedAt"); track(item.getJSONObject("track"))
                }
            }
            "podcastCategories" -> {
                supplementalPage(value)
                array(value, "items", 0, 100) { id(it); text(it, "title", 1024); image(it) }
            }
            "podcasts", "podcastEpisodes" -> {
                supplementalPage(value)
                array(value, "items", 0, 100) { item ->
                    id(item); text(item, "title", 1024); image(item)
                    optional(item, "description") { text(item, it, 4096) }
                    optional(item, "host") { key ->
                        val host = item.getJSONObject(key); id(host); text(host, "title", 1024); image(host)
                    }
                    if (method == "podcastEpisodes") {
                        id(item, "podcastId"); text(item, "podcastTitle", 1024)
                        number(item, "durationMs", 0, 86_400_000)
                        number(item, "createdAt"); number(item, "listenerCount"); number(item, "likedCount"); number(item, "commentCount")
                        optional(item, "track") { track(item.getJSONObject(it)) }
                    } else {
                        optional(item, "categoryId") { id(item, it) }
                        optional(item, "category") { text(item, it, 1024) }
                        optional(item, "recommendation") { text(item, it, 4096) }
                        number(item, "episodeCount", 0, Int.MAX_VALUE.toLong()); number(item, "subscribers"); number(item, "playCount")
                        boolean(item, "subscribed")
                    }
                }
            }
            "lyricLookup" -> array(value, "items", 0, 24) { row ->
                text(row, "title", 512)
                optional(row, "artist") { text(row, it, 512) }
            }
            "mediaOrder", "recognitionOrder" -> {
                val keys = value.getJSONArray("keys")
                require(keys.length() in 1..(if (method == "recognitionOrder") 32 else 128))
                val unique = mutableSetOf<String>()
                for (i in 0 until keys.length()) {
                    val k = keys.get(i)
                    require(k is String && k.matches(Regex("[0-9]{1,3}")) && unique.add(k))
                }
            }
            "privateMessageRead" -> {
                require(value.length() == 2 && text(value, "operation", 64) in setOf("contacts", "conversations", "history"))
                text(value, "payload", 4096)
            }
            "libraryMutation" -> { text(value, "operation", 64); text(value, "payload", 4096) }
            "sessionLyrics" -> text(value, "lrc", 24000, blank = true)
            "sessionFavorite" -> {
                id(value); boolean(value, "favorite"); text(value, "operation", 64); text(value, "payload", 4096)
            }
            "sessionTracks", "recentTracks", "recommendations" -> array(value, "items", 0, 100, ::track)
            "search", "rankingTracks" -> page(value, ::track)
            "favoriteTracksPage" -> {
                page(value, ::track)
                number(value, "page", 1, 100)
            }
            "playlists", "searchPlaylists", "userPlaylists", "writablePlaylists" -> page(value, ::playlist)
            "searchAlbums", "savedAlbums" -> page(value, ::album)
            "searchArtists", "followedArtists" -> page(value, ::artist)
            "rankings" -> page(value, ::ranking)
            "playlistDetail" -> {
                playlist(value.getJSONObject("summary"))
                val tracks = value.getJSONObject("tracks")
                page(tracks, ::track)
                optional(value, "memberIds") { key ->
                    val members = value.getJSONArray(key)
                    require(members.length() == tracks.getJSONArray("items").length()) { "playlist member count mismatch" }
                    val seen = hashSetOf<String>()
                    for (index in 0 until members.length()) {
                        val member = members.opt(index) as? String ?: error("invalid playlist member ID")
                        require(member.isNotBlank() && member.toByteArray(Charsets.UTF_8).size <= 4096 && seen.add(member)) {
                            "invalid or duplicate playlist member ID"
                        }
                    }
                }
            }
            "albumDetail" -> { album(value.getJSONObject("summary")); page(value.getJSONObject("tracks"), ::track) }
            "artistDetail" -> { artist(value.getJSONObject("summary")); page(value.getJSONObject("tracks"), ::track) }
            "homeFeed" -> {
                array(value, "recommendedPlaylists", 0, 100, ::playlist)
                array(value, "newSongs", 0, 100, ::track)
                array(value, "rankings", 0, 100, ::ranking)
            }
            "uiPage" -> {
                PluginUiContract.page(value)
                optional(value, "tracks") { array(value, it, 0, 30, ::track) }
            }
            "uiAction" -> PluginUiContract.action(value)
            "createPlaylist" -> playlist(value)
            "accountSummary" -> account(value)
            "authenticationStatus" -> when (text(value, "type", 32)) {
                "notRequired", "signedOut" -> Unit
                "signedIn" -> account(value.getJSONObject("account"))
                "expired" -> optional(value, "accountId") { id(value, it) }
                else -> error("invalid authentication state")
            }
            "resolvePlayback", "resolveDownload", "resolveFallback" -> resolution(value)
            "lyrics" -> {
                optional(value, "isUnsynchronized") { boolean(value, it) }
                var previous = -1L
                array(value, "lines", 0, 2000) { line ->
                    val time = number(line, "timeMs", 0, 86_400_000)
                    require(time >= previous) { "lyrics must be ordered" }; previous = time
                    text(line, "text", 4096, blank = true)
                    optional(line, "durationMs") { number(line, it, 0, 86_400_000) }
                    listOf("translation", "romanization").forEach { key -> optional(line, key) { text(line, it, 4096, blank = true) } }
                    optional(line, "syllables") { key ->
                        val syllables = line.getJSONArray(key)
                        require(syllables.length() <= 512) { "too many syllables" }
                        for (sIndex in 0 until syllables.length()) {
                            val syllable = syllables.getJSONObject(sIndex)
                            text(syllable, "text", 4096, blank = true)
                            number(syllable, "startTimeMs", 0, 86_400_000)
                            number(syllable, "endTimeMs", 1, 86_400_000)
                        }
                    }
                }
            }
            else -> error("unsupported plugin contract method")
        }
    }

    private fun comment(v: JSONObject) {
        id(v); text(v, "user", 512); image(v, "avatarUrl"); text(v, "content", 4096)
        number(v, "likedCount"); text(v, "timeText", 128, blank = true)
        number(v, "replyCount", 0, Int.MAX_VALUE.toLong())
    }
    private fun track(v: JSONObject) {
        id(v); text(v, "title", 1024)
        array(v, "artists", 1, 32, ::artistRef)
        optional(v, "album") { val a = v.getJSONObject(it); text(a, "name", 1024); optional(a, "id") { key -> id(a, key) }; image(a) }
        image(v)
        optional(v, "albumTrackId") { id(v, it) }
        optional(v, "isrc") { require(v.opt(it) is String && TrackIsrc.isValid(v.getString(it))) }
        optional(v, "durationMs") { number(v, it, 0, 86_400_000) }
        optional(v, "availability") { enum(v, it, setOf("unknown", "playable", "previewOnly", "loginRequired", "subscriptionRequired", "regionRestricted", "copyrightRestricted", "unavailable")) }
        optional(v, "bestQuality") { enum(v, it, qualities) }
        optional(v, "bestBitrate") { number(v, it, 1, Int.MAX_VALUE.toLong()) }
    }
    private fun artistRef(v: JSONObject) { text(v, "name", 512); optional(v, "id") { id(v, it) } }
    private fun playlist(v: JSONObject) {
        id(v); text(v, "title", 4096); image(v)
        optional(v, "privateCollectionId") { key ->
            id(v, key)
            require(v.opt(key) == v.opt("id")) { "private playlist identity mismatch" }
        }
        listOf("creatorName", "description").forEach { key -> optional(v, key) { text(v, it, 4096) } }
        optional(v, "trackCount") { number(v, it, 0, Int.MAX_VALUE.toLong()) }
        optional(v, "playCount") { number(v, it) }
        optional(v, "isEditable") { boolean(v, it) }
        optional(v, "creatorId") { id(v, it) }
        optional(v, "collectionType") { number(v, it, 0, Int.MAX_VALUE.toLong()) }
        optional(v, "isSubscribed") { boolean(v, it) }
    }
    private fun album(v: JSONObject) {
        id(v); text(v, "title", 4096); image(v)
        optional(v, "artists") { array(v, it, 0, 32, ::artistRef) }
        optional(v, "trackCount") { number(v, it) }; optional(v, "releaseDate") { text(v, it, 80) }
    }
    private fun artist(v: JSONObject) {
        id(v); text(v, "name", 512); image(v)
        optional(v, "description") { text(v, it, 4096) }
        listOf("songCount", "albumCount").forEach { key -> optional(v, key) { number(v, it) } }
    }
    /** The standard rankings validation intentionally ignores this optional response member. */
    internal fun checkRankingSnapshot(value: JSONObject, requestedSize: Int): JSONArray {
        require(requestedSize in 1..100)
        number(value, "version", 1, 1)
        require(value.opt("complete") == true)
        val total = number(value, "total", 0, requestedSize.toLong())
        val items = value.getJSONArray("items")
        require(items.length().toLong() == total)
        for (index in 0 until items.length()) {
            val item = items.getJSONObject(index)
            val chart = item.getJSONObject("ranking")
            ranking(chart)
            optional(item, "playlist") { key ->
                val projection = item.getJSONObject(key)
                playlist(projection)
                require(chart.getString("id") == projection.getString("id"))
                number(projection, "trackCount", 0, Int.MAX_VALUE.toLong())
                number(projection, "playCount")
            }
        }
        return items
    }

    private fun ranking(v: JSONObject) {
        id(v); text(v, "title", 4096); image(v); optional(v, "subtitle") { text(v, it, 4096) }
        optional(v, "previewTracks") { array(v, it, 0, 3, ::track) }
    }
    private fun account(v: JSONObject) {
        id(v); text(v, "displayName", 512); image(v, "avatarUrl")
        optional(v, "subtitle") { text(v, it, 4096) }
    }
    private fun supplementalPage(v: JSONObject) {
        val offset = number(v, "offset", 0, Int.MAX_VALUE.toLong())
        val limit = number(v, "limit", 1, 200)
        val count = v.getJSONArray("items").length()
        number(v, "total", count.toLong(), Int.MAX_VALUE.toLong())
        boolean(v, "hasMore")
        require(count <= limit && (!v.getBoolean("hasMore") || count > 0 && offset + limit <= Int.MAX_VALUE))
    }
    private fun page(v: JSONObject, decode: (JSONObject) -> Unit) {
        number(v, "page", 1, Int.MAX_VALUE.toLong())
        val size = number(v, "pageSize", 1, 100).toInt()
        boolean(v, "hasMore"); optional(v, "total") { number(v, it) }
        array(v, "items", 0, size, decode)
    }
    private fun resolution(v: JSONObject) {
        when (text(v, "type", 32)) {
            "playable" -> {
                val url = text(v, "url", 4096)
                optional(v, "actualQuality") { enum(v, it, qualities) }
                optional(v, "bitrate") { number(v, it, 1, Int.MAX_VALUE.toLong()) }
                optional(v, "expiresAtEpochMs") { number(v, it, 1) }
                optional(v, "credential") { require(text(v, it, 16) == "active") }
                val format = if (v.has("format")) text(v, "format", 64, blank = true) else null
                PluginMediaFormats.check(url, format, v.has("drm") || v.has("licenseUrl"))
                optional(v, "headers") {
                    val headers = v.getJSONObject(it); require(headers.length() <= 32)
                    headers.keys().forEach { key ->
                        require(key.matches(Regex("[A-Za-z0-9-]{1,80}")))
                        val header = text(headers, key, 4096, blank = true)
                        require('\r' !in header && '\n' !in header)
                    }
                }
            }
            "localTrack" -> id(v, "id")
            "nativeAccountMedia" -> { require(v.length() == 2); id(v, "id") }
            "preview" -> {
                val url = text(v, "url", 4096)
                optional(v, "durationMs") { number(v, it, 1, 86_400_000) }
                PluginMediaFormats.check(url, drm = v.has("drm") || v.has("licenseUrl"))
            }
            "loginRequired", "subscriptionRequired", "regionRestricted", "copyrightRestricted" -> Unit
            "unavailable" -> optional(v, "reason") { text(v, it, 512, blank = true) }
            else -> error("invalid resolution type")
        }
    }
    private val qualities = setOf("standard", "high", "lossless", "hiResolution", "immersive", "master")
    private fun enum(v: JSONObject, key: String, values: Set<String>) { require(text(v, key, 128) in values) { "invalid $key" } }
    private fun image(v: JSONObject, key: String = "artworkUrl") { optional(v, key) { text(v, it, 4096, blank = true) } }
    private fun id(v: JSONObject, key: String = "id") { require(text(v, key, 4096).toByteArray(Charsets.UTF_8).size <= 4096) { "resource ID too large" } }
    private fun text(v: JSONObject, key: String, max: Int, blank: Boolean = false): String {
        require(v.opt(key) is String) { "$key must be a string" }
        return v.getString(key).also { require((blank || it.isNotBlank()) && it.codePointCount(0, it.length) <= max) { "invalid $key" } }
    }
    private fun number(v: JSONObject, key: String, min: Long = 0, max: Long = 9_007_199_254_740_991): Long {
        require(v.opt(key) is Number) { "$key must be a number" }
        val n = v.getDouble(key)
        require(n.isFinite() && n == kotlin.math.floor(n) && n >= min && n <= max) { "invalid $key" }
        return n.toLong()
    }
    private fun boolean(v: JSONObject, key: String) { require(v.opt(key) is Boolean) { "$key must be boolean" } }
    private fun optional(v: JSONObject, key: String, check: (String) -> Unit) { if (v.has(key)) check(key) }
    private fun array(v: JSONObject, key: String, min: Int, max: Int, decode: (JSONObject) -> Unit) {
        val values: JSONArray = v.getJSONArray(key); require(values.length() in min..max) { "invalid $key size" }
        for (i in 0 until values.length()) decode(values.getJSONObject(i))
    }
}
