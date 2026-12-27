package com.lladlam.melox.core.provider.spotify

import com.lladlam.melox.core.network.singleDispatch
import com.lladlam.melox.core.network.singleUse
import android.content.Context
import com.lladlam.melox.core.music.provider.ProviderAccountProfile
import com.lladlam.melox.core.music.model.MusicAccountSummary
import com.lladlam.melox.core.music.model.MusicAlbumDetail
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistDetail
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.TrackAvailability
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal object SpotifyJsonMapper {
    fun track(value: JSONObject): MusicTrack? {
        val id = value.optString("id").takeIf(String::isNotBlank) ?: return null
        val title = value.optString("name").takeIf(String::isNotBlank) ?: return null
        val albumObject = value.optJSONObject("album")
        val artwork = imageUrl(albumObject?.optJSONArray("images"))
        val album = albumObject?.optString("name")?.takeIf(String::isNotBlank)?.let { name ->
            MusicAlbumRef(
                id = albumObject.optString("id").takeIf(String::isNotBlank)
                    ?.let { MusicResourceId(MusicSource.Spotify, it) },
                name = name,
                artworkUrl = artwork,
            )
        }
        return MusicTrack(
            id = MusicResourceId(MusicSource.Spotify, id),
            title = title,
            artists = artists(value.optJSONArray("artists")),
            album = album,
            artworkUrl = artwork,
            durationMs = value.optLong("duration_ms").takeIf { it > 0L },
            availability = if (value.optBoolean("is_playable", true)) TrackAvailability.Playable
            else TrackAvailability.RegionRestricted,
            providerMetadata = ProviderTrackMetadata.Spotify(
                trackId = id,
                isrc = value.optJSONObject("external_ids")?.optString("isrc")?.takeIf(String::isNotBlank),
            ),
            bestQuality = AudioQualityTier.High,
            bestBitrate = 320_000,
        )
    }

    fun playlist(value: JSONObject): MusicPlaylistSummary? {
        val id = value.optString("id").takeIf(String::isNotBlank) ?: return null
        val title = value.optString("name").takeIf(String::isNotBlank) ?: return null
        val count = value.optJSONObject("items")?.optInt("total")
            ?: value.optJSONObject("tracks")?.optInt("total")
        return MusicPlaylistSummary(
            id = MusicResourceId(MusicSource.Spotify, id),
            title = title,
            artworkUrl = imageUrl(value.optJSONArray("images")),
            creatorName = value.optJSONObject("owner")?.optString("display_name")?.takeIf(String::isNotBlank),
            description = value.optString("description").takeIf(String::isNotBlank),
            trackCount = count?.takeIf { it >= 0 },
        )
    }

    fun album(value: JSONObject): MusicAlbumSummary? {
        val id = value.optString("id").takeIf(String::isNotBlank) ?: return null
        val title = value.optString("name").takeIf(String::isNotBlank) ?: return null
        return MusicAlbumSummary(
            id = MusicResourceId(MusicSource.Spotify, id),
            title = title,
            artworkUrl = imageUrl(value.optJSONArray("images")),
            artists = artists(value.optJSONArray("artists")),
            releaseDate = value.optString("release_date").takeIf(String::isNotBlank),
            trackCount = value.optLong("total_tracks").takeIf { it > 0L },
        )
    }

    fun artist(value: JSONObject): MusicArtistSummary? {
        val id = value.optString("id").takeIf(String::isNotBlank) ?: return null
        val name = value.optString("name").takeIf(String::isNotBlank) ?: return null
        return MusicArtistSummary(
            id = MusicResourceId(MusicSource.Spotify, id),
            name = name,
            artworkUrl = imageUrl(value.optJSONArray("images")),
        )
    }

    fun playlistItem(value: JSONObject): MusicTrack? =
        track(value.optJSONObject("item") ?: value.optJSONObject("track") ?: value)

    private fun artists(values: JSONArray?): List<MusicArtistRef> = values.objects().mapNotNull { value ->
        value.optString("name").takeIf(String::isNotBlank)?.let { name ->
            MusicArtistRef(
                id = value.optString("id").takeIf(String::isNotBlank)
                    ?.let { MusicResourceId(MusicSource.Spotify, it) },
                name = name,
            )
        }
    }

    private fun imageUrl(images: JSONArray?): String? = images?.optJSONObject(0)
        ?.optString("url")?.takeIf(String::isNotBlank)
}

class SpotifyApiClient(
    context: Context,
    private val clientId: String,
    private val httpClient: OkHttpClient,
) {
    private val appContext = context.applicationContext
    private val oauth = SpotifyOAuth(appContext, clientId, httpClient)
    private val writes by lazy { httpClient.singleDispatch() }
    internal suspend fun ensureFresh(expected: SpotifySession): SpotifySession {
        check(SpotifySessionStore.read(appContext) == expected) { "Spotify 账号已更换" }
        if (!expected.isLoggedIn) throw IOException("请先登录 Spotify")
        if (!expected.needsRefresh()) return expected
        val result = refresh(expected)
        check(result.accountId == expected.accountId && SpotifySessionStore.read(appContext) == result) { "Spotify 账号已更换" }
        return result
    }

    private suspend fun verifiedProfile(initial: SpotifySession = SpotifySessionStore.read(appContext)): Pair<JSONObject, SpotifySession> =
        withContext(Dispatchers.IO) {
            val expected = ensureFresh(initial)
            var verified: SpotifySession? = null
            val profile = request("GET", "me", expectedSession = expected) { responseSession, root ->
                val id = root.optString("id").takeIf(String::isNotBlank) ?: throw IOException("Spotify 账号响应缺少 id")
                SpotifySessionStore.acceptVerifiedAccount(appContext, responseSession, id)
                verified = responseSession.copy(accountId = id)
            }
            val scope = checkNotNull(verified)
            check(SpotifySessionStore.read(appContext) == scope) { "Spotify 账号已更换" }
            profile to scope
        }

    internal suspend fun verifiedPlaybackSession(initial: SpotifySession): SpotifySession =
        if (initial.accountId.isNotBlank()) ensureFresh(initial) else verifiedProfile(initial).second

    suspend fun accountSummary(): MusicAccountSummary = withContext(Dispatchers.IO) {
        val root = verifiedProfile().first
        val id = root.getString("id")
        MusicAccountSummary(
            source = MusicSource.Spotify,
            id = id,
            displayName = root.optString("display_name").ifBlank { id },
            avatarUrl = root.optJSONArray("images")?.optJSONObject(0)?.optString("url")?.takeIf(String::isNotBlank),
            subtitle = root.optString("product").takeIf(String::isNotBlank),
        )
    }

    suspend fun accountProfile(): ProviderAccountProfile = withContext(Dispatchers.IO) {
        val root = verifiedProfile().first
        val id = root.getString("id")
        ProviderAccountProfile(
            id = id,
            nickname = root.optString("display_name").ifBlank { id },
            avatarUrl = root.optJSONArray("images")?.optJSONObject(0)?.optString("url")
                ?.takeIf(String::isNotBlank),
            followers = root.optJSONObject("followers")?.optInt("total", -1)?.takeIf { it >= 0 },
        )
    }

    suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> =
        search(query, page, pageSize, "track", "tracks", SpotifyJsonMapper::track)

    suspend fun searchPlaylists(query: String, page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        search(query, page, pageSize, "playlist", "playlists", SpotifyJsonMapper::playlist)

    suspend fun searchAlbums(query: String, page: Int, pageSize: Int): MusicPage<MusicAlbumSummary> =
        search(query, page, pageSize, "album", "albums", SpotifyJsonMapper::album)

    suspend fun searchArtists(query: String, page: Int, pageSize: Int): MusicPage<MusicArtistSummary> =
        search(query, page, pageSize, "artist", "artists", SpotifyJsonMapper::artist)

    suspend fun userPlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val result = pageItems("me/playlists", page, pageSize, SpotifyJsonMapper::playlist)
        spotifyLibraryWithLikedSongs(MusicPage(result.items, page.coerceAtLeast(1), pageSize.coerceAtLeast(1), result.total))
    }

    suspend fun writablePlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val accountId = accountSummary().id
        val requested = pageSize.coerceIn(1, 50)
        var offset = 0
        val writable = mutableListOf<MusicPlaylistSummary>()
        do {
            val root = get("me/playlists", mapOf("limit" to "50", "offset" to offset.toString()))
            val chunk = root.optJSONArray("items").objects()
            writable += chunk.filter { item ->
                item.optBoolean("collaborative") || item.optJSONObject("owner")?.optString("id") == accountId
            }.mapNotNull(SpotifyJsonMapper::playlist)
            offset += chunk.size
            val total = root.optLong("total").coerceAtLeast(0L)
        } while (chunk.isNotEmpty() && offset < total)
        val from = ((page.coerceAtLeast(1) - 1) * requested).coerceAtMost(writable.size)
        val items = writable.drop(from).take(requested)
        MusicPage(items, page.coerceAtLeast(1), requested, writable.size.toLong())
    }

    suspend fun playlistDetail(
        playlist: MusicPlaylistSummary,
        page: Int,
        pageSize: Int,
    ): MusicPlaylistDetail = withContext(Dispatchers.IO) {
        if (playlist.id.value == LikedSongsPlaylistId) {
            val result = pageItems("me/tracks", page, pageSize, SpotifyJsonMapper::playlistItem)
            return@withContext MusicPlaylistDetail(spotifyLikedSongsPlaylist(), result.items, result.total)
        }
        val root = get("playlists/${playlist.id.value}")
        val summary = SpotifyJsonMapper.playlist(root) ?: playlist
        val result = pageItems("playlists/${playlist.id.value}/items", page, pageSize, SpotifyJsonMapper::playlistItem)
        MusicPlaylistDetail(summary, result.items, result.total)
    }

    suspend fun albumDetail(album: MusicAlbumSummary, page: Int, pageSize: Int): MusicAlbumDetail =
        withContext(Dispatchers.IO) {
            val root = get("albums/${album.id.value}")
            val summary = SpotifyJsonMapper.album(root) ?: album
            val result = pageItems("albums/${album.id.value}/tracks", page, pageSize) { value ->
                SpotifyJsonMapper.track(value.apply {
                    if (!has("album")) put("album", JSONObject().put("id", album.id.value)
                        .put("name", summary.title).put("images", root.optJSONArray("images")))
                })
            }
            MusicAlbumDetail(summary, result.items, result.total)
        }

    suspend fun artistDetail(artist: MusicArtistSummary, page: Int, pageSize: Int): MusicArtistDetail =
        withContext(Dispatchers.IO) {
            val summary = SpotifyJsonMapper.artist(get("artists/${artist.id.value}")) ?: artist
            val tracks = get("artists/${artist.id.value}/top-tracks")
                .optJSONArray("tracks").objects().mapNotNull(SpotifyJsonMapper::track)
            val size = pageSize.coerceAtLeast(1)
            val offset = (page.coerceAtLeast(1) - 1) * size
            MusicArtistDetail(summary, tracks.drop(offset).take(size), tracks.size.toLong())
        }

    suspend fun setFavorite(track: MusicTrack, favorite: Boolean) = withContext(Dispatchers.IO) {
        require(track.id.source == MusicSource.Spotify) { "只能收藏 Spotify 曲目" }
        request(
            if (favorite) "PUT" else "DELETE",
            "me/library",
            query = mapOf("uris" to "spotify:track:${track.id.value}"),
        )
        Unit
    }

    suspend fun addTrackToPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary, expected: SpotifySession? = null) = withContext(Dispatchers.IO) {
        require(track.id.source == MusicSource.Spotify && playlist.id.source == MusicSource.Spotify) {
            "只能将 Spotify 曲目添加到 Spotify 歌单"
        }
        val body = JSONObject().put("uris", JSONArray().put("spotify:track:${track.id.value}"))
        request("POST", "playlists/${playlist.id.value}/items", body, expectedSession = expected)
        Unit
    }

    suspend fun savedAlbums(page: Int, pageSize: Int): MusicPage<MusicAlbumSummary> = withContext(Dispatchers.IO) {
        val result = pageItems("me/albums", page, pageSize) { SpotifyJsonMapper.album(it.optJSONObject("album") ?: it) }
        MusicPage(result.items, page, pageSize, result.total)
    }

    private var followedArtistsCursor: String? = null

    suspend fun followedArtists(page: Int, pageSize: Int): MusicPage<MusicArtistSummary> = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        if (safePage == 1) followedArtistsCursor = null
        // Spotify's following endpoint uses `after`, not numeric offsets. Walk the
        // cursor chain to the requested page rather than returning a fake empty page.
        repeat((safePage - 1).coerceAtMost(1_000)) {
            if (followedArtistsCursor == null) return@withContext MusicPage(emptyList(), safePage, pageSize, 0)
            readFollowedArtistsPage(pageSize)
        }
        val root = readFollowedArtistsPage(pageSize)
        val items = root.optJSONArray("items").objects().mapNotNull(SpotifyJsonMapper::artist)
        MusicPage(
            items,
            safePage,
            pageSize,
            root.optLong("total").takeIf { it >= 0L },
            hasMore = followedArtistsCursor != null,
        )
    }

    private suspend fun readFollowedArtistsPage(pageSize: Int): JSONObject {
        val root = get(
            "me/following",
            mapOf("type" to "artist", "limit" to pageSize.coerceIn(1, 50).toString()) +
                followedArtistsCursor?.let { mapOf("after" to it) }.orEmpty(),
        ).optJSONObject("artists") ?: JSONObject()
        followedArtistsCursor = root.optJSONObject("cursors")?.optString("after")?.takeIf(String::isNotBlank)
        return root
    }

    suspend fun createPlaylist(name: String, expected: SpotifySession? = null): MusicPlaylistSummary = withContext(Dispatchers.IO) {
        val created = request("POST", "me/playlists", JSONObject().put("name", name.ifBlank { "New playlist" }), expectedSession = expected)
        SpotifyJsonMapper.playlist(created)
            ?: MusicPlaylistSummary(MusicResourceId(MusicSource.Spotify, created.optString("id")), name)
    }

    suspend fun renamePlaylist(playlist: MusicPlaylistSummary, name: String) = withContext(Dispatchers.IO) {
        request("PUT", "playlists/${playlist.id.value}", JSONObject().put("name", name))
        Unit
    }

    suspend fun deletePlaylist(playlist: MusicPlaylistSummary) = withContext(Dispatchers.IO) {
        if (playlist.id.value == LikedSongsPlaylistId) error("喜欢的歌曲不能删除")
        request("DELETE", "playlists/${playlist.id.value}/followers")
        Unit
    }

    /**
     * Follow (true) / unfollow (false) a playlist for the current account.
     * Spotify models "收藏歌单" as following the playlist resource.
     */
    suspend fun setPlaylistSubscribed(playlist: MusicPlaylistSummary, subscribed: Boolean) =
        withContext(Dispatchers.IO) {
            require(playlist.id.source == MusicSource.Spotify) { "只能收藏 Spotify 歌单" }
            request(
                if (subscribed) "PUT" else "DELETE",
                "playlists/${playlist.id.value}/followers",
            )
            Unit
        }

    /** Whether the current account follows this playlist. */
    suspend fun isPlaylistSubscribed(playlist: MusicPlaylistSummary): Boolean =
        withContext(Dispatchers.IO) {
            require(playlist.id.source == MusicSource.Spotify) { "只能查询 Spotify 歌单" }
            val root = get(
                "playlists/${playlist.id.value}/followers/contains",
                mapOf("ids" to playlist.id.value),
            )
            val ids = root.optJSONArray("ids")
            ids?.length() == 1 && ids.optBoolean(0, false)
        }

    private data class Position(val index: Int, val size: Int, val snapshot: String, val account: String)

    // Old records do not carry a member ID. Resolve only an unambiguous occurrence;
    // use raw positions and reject hidden/local rows rather than shifting the destination.
    private suspend fun uniquePosition(track: MusicTrack, playlist: MusicPlaylistSummary): Position {
        val path = "playlists/${playlist.id.value}"
        val valid = Regex("[A-Za-z0-9]{22}")
        require(valid.matches(playlist.id.value) && valid.matches(track.id.value))
        val account = SpotifySessionStore.read(appContext).accountId
        require(account.isNotBlank())
        suspend fun snapshot(): String {
            val item = get(path, mapOf("fields" to "id,owner(id),collaborative,snapshot_id"))
            check(item.getString("id") == playlist.id.value && (item.optBoolean("collaborative") ||
                item.getJSONObject("owner").getString("id") == account)) { "歌单不可编辑" }
            return item.getString("snapshot_id").also { require(it.isNotBlank()) }
        }
        val version = snapshot()
        var offset = 0
        var found = -1
        var total = -1
        do {
            val page = get("$path/items", mapOf("limit" to "50", "offset" to offset.toString(),
                "fields" to "items(item(id,name,type,is_local),track(id,name,type,is_local)),total,offset"))
            if (total < 0) total = page.getInt("total")
            check(total in 1..10000 && total == page.getInt("total") && page.getInt("offset") == offset)
            val items = page.getJSONArray("items")
            check(items.length() in 1..minOf(50, total - offset))
            for (i in 0 until items.length()) {
                val row = items.getJSONObject(i)
                val item = row.optJSONObject("item") ?: row.getJSONObject("track")
                check(item.getString("type") == "track" && !item.optBoolean("is_local") &&
                    valid.matches(item.getString("id")) && item.getString("name").isNotBlank()) { "歌单含不可定位项目，请刷新" }
                if (item.getString("id") == track.id.value) {
                    check(found < 0) { "存在重复曲目，请使用带成员位置的歌单" }
                    found = offset + i
                }
            }
            offset += items.length()
        } while (offset < total)
        check(found >= 0 && snapshot() == version && SpotifySessionStore.read(appContext).accountId == account) { "歌单已变更，请刷新" }
        return Position(found, total, version, account)
    }

    suspend fun removeTrackFromPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) = withContext(Dispatchers.IO) {
        val member = uniquePosition(track, playlist)
        val entry = JSONObject().put("uri", "spotify:track:${track.id.value}").put("positions", JSONArray().put(member.index))
        val body = JSONObject().put("tracks", JSONArray().put(entry)).put("snapshot_id", member.snapshot)
        val updated = request("DELETE", "playlists/${playlist.id.value}/tracks", body, expectedAccount = member.account)
        check(updated.getString("snapshot_id").let { it.isNotBlank() && it != member.snapshot }) { "结果待确认，请刷新" }
    }

    suspend fun reorderPlaylistTrack(playlist: MusicPlaylistSummary, track: MusicTrack, newIndex: Int) =
        withContext(Dispatchers.IO) {
            val member = uniquePosition(track, playlist)
            require(newIndex in 0 until member.size)
            if (newIndex == member.index) return@withContext
            val insertBefore = if (newIndex > member.index) newIndex + 1 else newIndex
            request("PUT", "playlists/${playlist.id.value}/items",
                JSONObject().put("range_start", member.index).put("insert_before", insertBefore)
                    .put("range_length", 1).put("snapshot_id", member.snapshot), expectedAccount = member.account)
            Unit
        }

    private suspend fun <T> search(
        query: String,
        page: Int,
        pageSize: Int,
        type: String,
        container: String,
        mapper: (JSONObject) -> T?,
    ): MusicPage<T> = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceAtLeast(1)
        var offset = (safePage - 1) * safeSize
        var remaining = safeSize
        var total: Long? = null
        val items = mutableListOf<T>()
        while (remaining > 0 && offset <= MaximumSearchOffset) {
            val limit = remaining.coerceAtMost(MaximumSearchLimit)
            val root = get("search", mapOf(
                "q" to query.trim(),
                "type" to type,
                "market" to "from_token",
                "limit" to limit.toString(),
                "offset" to offset.toString(),
            )).optJSONObject(container) ?: JSONObject()
            total = root.optLong("total").takeIf { it >= 0L } ?: total
            val chunk = root.optJSONArray("items").objects()
            items += chunk.mapNotNull(mapper)
            if (chunk.size < limit) break
            offset += chunk.size
            remaining -= chunk.size
        }
        MusicPage(
            items,
            safePage,
            safeSize,
            total,
        )
    }

    private suspend fun <T> pageItems(
        path: String,
        page: Int,
        pageSize: Int,
        mapper: (JSONObject) -> T?,
    ): PageResult<T> {
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceAtLeast(1)
        var offset = (safePage - 1) * safeSize
        var remaining = safeSize
        var total: Long? = null
        val items = mutableListOf<T>()
        while (remaining > 0) {
            val limit = remaining.coerceAtMost(50)
            val root = get(path, mapOf("limit" to limit.toString(), "offset" to offset.toString()))
            total = root.optLong("total").takeIf { it >= 0L } ?: total
            val chunk = root.optJSONArray("items").objects()
            items += chunk.mapNotNull(mapper)
            if (chunk.size < limit) break
            remaining -= chunk.size
            offset += chunk.size
        }
        return PageResult(items, total)
    }

    private suspend fun get(path: String, query: Map<String, String> = emptyMap()): JSONObject =
        request("GET", path, query = query)

    private suspend fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        query: Map<String, String> = emptyMap(),
        retried: Boolean = false,
        expectedAccount: String? = null,
        expectedSession: SpotifySession? = null,
        checkedResponse: ((SpotifySession, JSONObject) -> Unit)? = null,
    ): JSONObject {
        var session = SpotifySessionStore.read(appContext)
        check(expectedSession == null || session == expectedSession) { "Spotify 账号已更换" }
        if (!session.isLoggedIn) throw IOException("请先登录 Spotify")
        if (session.needsRefresh()) session = ensureFresh(session)
        check((expectedAccount == null || session.accountId == expectedAccount) && SpotifySessionStore.read(appContext) == session) { "Spotify 账号已更换" }
        val url = apiUrl(path, query)
        val reading = method == "GET" || method == "HEAD"
        val requestBody = if (reading) null else (body?.toString()?.toRequestBody(JsonMediaType)
            ?: "".toRequestBody()).singleUse()
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("Accept", "application/json")
            .apply {
                if (method != "GET" && method != "HEAD") {
                    header(com.lladlam.melox.core.network.RetryInterceptor.NO_RETRY_HEADER, "true")
                }
            }
            .method(method, requestBody.takeIf { method != "GET" })
            .build()
        check(SpotifySessionStore.read(appContext) == session) { "Spotify 账号已更换" }
        (if (reading) httpClient else writes).newCall(request).execute().use { response ->
            val responseBody = response.body.string()
            if (response.code == 401 && !retried && method == "GET") {
                val next = refresh(session)
                return request(method, path, body, query, retried = true, expectedAccount = session.accountId,
                    expectedSession = next, checkedResponse = checkedResponse)
            }
            if (response.code == 429) {
                val retryAfter = response.header("Retry-After")?.let { value ->
                    value.toLongOrNull()?.let { "，请在 $it 秒后重试" } ?: "，请稍后重试（Retry-After: $value）"
                }.orEmpty()
                throw IOException("Spotify API 请求过于频繁$retryAfter")
            }
            if (!response.isSuccessful) {
                val apiMessage = runCatching {
                    JSONObject(responseBody).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf(String::isNotBlank)
                throw IOException("Spotify API ${response.code}: ${apiMessage ?: "请求失败"}")
            }
            check(SpotifySessionStore.read(appContext) == session) { "Spotify 账号已更换，请刷新" }
            val result = if (responseBody.isBlank()) JSONObject() else JSONObject(responseBody)
            checkedResponse?.invoke(session, result)
            return result
        }
    }

    private suspend fun refresh(expected: SpotifySession): SpotifySession = refreshMutex.withLock {
        val current = SpotifySessionStore.read(appContext)
        if (current != expected) {
            check(current.accountId.isNotBlank() && current.accountId == expected.accountId &&
                !current.needsRefresh() && current.isLoggedIn) { "Spotify 账号已更换" }
            return@withLock current
        }
        if (clientId.isBlank()) throw IOException("未配置 Spotify Client ID；请先配置 OAuth 客户端")
        oauth.refresh(current)
    }

    private fun apiUrl(path: String, query: Map<String, String>): HttpUrl = ApiBase.toHttpUrl().newBuilder()
        .addPathSegments(path.trim('/'))
        .apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }
        .build()

    private data class PageResult<T>(val items: List<T>, val total: Long?)

    private companion object {
        val refreshMutex = Mutex()
        const val ApiBase = "https://api.spotify.com/v1/"
        const val LikedSongsPlaylistId = "liked-songs"
        const val MaximumSearchLimit = 10
        const val MaximumSearchOffset = 1_000
        val JsonMediaType = "application/json; charset=utf-8".toMediaType()
    }
}

private fun JSONArray?.objects(): List<JSONObject> = buildList {
    if (this@objects == null) return@buildList
    for (index in 0 until length()) optJSONObject(index)?.let(::add)
}
