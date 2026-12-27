package com.lladlam.melox.core.provider.kugou

import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject

class KugouPlaylistClient(
    private val sessionProvider: () -> KugouSession,
    httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
    private val source: MusicSource = MusicSource.Kugou,
) {
    private val requests = KugouRequestClient(sessionProvider, httpClient)

    suspend fun detail(
        playlist: MusicPlaylistSummary,
        page: Int = 1,
        pageSize: Int = 100,
        expected: KugouSession = sessionProvider(),
    ): MusicPlaylistDetail = withContext(Dispatchers.IO) {
        require(playlist.id.source == source)
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(1, 200)
        val session = expected
        val coroutine = currentCoroutineContext()
        fun current() {
            coroutine.ensureActive()
            check(sessionProvider() == expected) { "酷狗账号已切换，请刷新" }
        }
        current()

        val accountBound = playlist.privateLibraryScope != null
        val detail = if (accountBound) {
            check(expected.isLoggedIn) { "LOGIN_REQUIRED" }
            check(playlist.privateCollectionId == playlist.id.value) { "NOT_FOUND" }
            playlistInfo(playlist.id.value, session).also {
                com.lladlam.melox.core.plugin.ReviewedKugouLibrary.verifyAccount(it, session.userId)
                com.lladlam.melox.core.plugin.ReviewedKugouLibrary.matchSummary(it, playlist.id.value)
            }
        } else runCatching { playlistInfo(playlist.id.value, session) }
            .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else null }
        current()

        // The wire endpoint accepts at most 50 tracks. Translate the logical page to
        // its exact wire range; do not re-read from page 1 or mistake a partial wire
        // response for the end of a 200-track logical page.
        val wirePageSize = 50
        val firstWireIndex = (safePage - 1L) * safeSize
        require(firstWireIndex + safeSize <= Int.MAX_VALUE) { "INVALID_ARGUMENT" }
        val wireStartPage = (firstWireIndex / wirePageSize).toInt() + 1
        val wireEndExclusive = (firstWireIndex + safeSize + wirePageSize - 1) / wirePageSize
        val wireEndPage = wireEndExclusive.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val tracks = ArrayList<MusicTrack>(safeSize)
        var total: Long? = null
        var hasMore = false
        for (pageNumber in wireStartPage..wireEndPage) {
            current()
            val offset = (pageNumber - 1L) * wirePageSize
            val songsResponse = playlistFiles(playlist.id.value, offset, expected)
            current()
            val batch = if (accountBound) {
                com.lladlam.melox.core.plugin.ReviewedKugouLibrary.verifyAccount(songsResponse, session.userId)
                com.lladlam.melox.core.plugin.ReviewedKugouLibrary.files(songsResponse, playlist.id.value)
            } else null
            val pageRows = batch?.rows ?: flattenObjects(songsResponse)
            val decoded = pageRows.mapNotNull(::parseTrack)
            val pageTracks = if (accountBound) decoded.also { check(it.size == pageRows.size) { "酷狗歌单分页不完整" } }
                else decoded.distinctBy { it.id.value }
            val found = batch?.total ?: if (accountBound) null else
                findFirstLong(songsResponse, "total", "total_count", "count", "filesize").takeIf { it >= 0 }
            if (found != null) {
                if (accountBound) check(total == null || total == found) { "酷狗歌单已变化，请刷新" }
                total = found
            }
            val reported = total
            if (accountBound && reported != null) check(pageTracks.size.toLong() == (reported - offset).coerceIn(0L, wirePageSize.toLong())) {
                "酷狗歌单分页不完整"
            }
            val shift = (firstWireIndex - offset).coerceAtLeast(0).toInt()
            tracks += pageTracks.drop(shift).take(safeSize - tracks.size)
            val end = firstWireIndex + safeSize
            hasMore = if (reported != null) reported > end else pageTracks.size >= wirePageSize || offset + pageTracks.size > end
            if (pageTracks.size < wirePageSize || reported != null && offset + wirePageSize >= reported) break
        }
        current()
        val summary = detail
            ?.let(::flattenObjects)
            ?.mapNotNull(::parseSummary)
            ?.firstOrNull { it.id == playlist.id }
            ?.copy(privateLibraryScope = playlist.privateLibraryScope, privateCollectionId = playlist.privateCollectionId)
            ?: playlist
        MusicPlaylistDetail(summary, if (accountBound) tracks else tracks.distinctBy { it.id }, total,
            hasMore, preservesRepeatedTracks = accountBound)
    }

    internal fun playlistInfo(id: String, expected: KugouSession): JSONObject = requests.post(
        path = "/v3/get_list_info",
        body = JSONObject().put("data", JSONArray().put(JSONObject().put("global_collection_id", id)))
            .put("userid", expected.userId).put("token", expected.token),
        headers = mapOf("x-router" to "pubsongs.kugou.com"), expected = expected,
    )

    internal fun playlistFiles(id: String, offset: Long, expected: KugouSession): JSONObject = requests.get(
        path = "/pubsongs/v2/get_other_list_file_nofilt",
        params = mapOf("area_code" to "1", "begin_idx" to offset.toString(), "plat" to "1", "type" to "1", "mode" to "1",
            "personal_switch" to "1", "extend_fields" to "abtags,hot_cmt,popularization", "pagesize" to "50", "global_collection_id" to id),
        expected = expected,
    )

    private fun parseSummary(item: JSONObject): MusicPlaylistSummary? {
        if (firstString(item, "hash", "Hash", "FileHash").isNotBlank()) return null
        val id = firstString(item, "global_collection_id", "global_specialid", "specialid", "special_id")
            .ifBlank {
                firstLong(item, "global_collection_id", "global_specialid", "specialid", "special_id")
                    .takeIf { it > 0 }?.toString().orEmpty()
            }
        if (id.isBlank()) return null
        val title = firstString(item, "specialname", "special_name", "listname", "name", "title")
        if (title.isBlank()) return null
        return MusicPlaylistSummary(
            id = MusicResourceId(source, id),
            title = title,
            artworkUrl = kugouArtworkUrl(item),
            creatorName = firstString(item, "nickname", "username", "author_name").takeIf(String::isNotBlank),
            description = firstString(item, "intro", "description", "desc").takeIf(String::isNotBlank),
            trackCount = firstLong(item, "song_count", "songcount", "song_num", "count").takeIf { it >= 0 }?.toInt(),
            playCount = firstLong(item, "play_count", "playcount", "heat").takeIf { it >= 0 },
        )
    }

    private fun parseTrack(item: JSONObject): MusicTrack? {
        val hash = kugouFirstString(item, "FileHash", "Hash", "hash", "filehash").uppercase()
        if (hash.isBlank()) return null
        val (title, singer) = recoverKugouTrackText(
            kugouFirstString(item, "SongName", "songname", "AudioName", "audio_name", "FileName", "filename", "name"),
            kugouSingerName(item, "SingerName", "singername", "author_name", "AuthorName"),
        )
        if (title.isBlank()) return null
        val albumName = kugouFirstString(item, "AlbumName", "album_name", "albumname")
        val albumId = kugouFirstString(item, "AlbumID", "album_id", "albumid").takeIf(String::isNotBlank)
        val albumAudioId = kugouFirstLong(item, "album_audio_id", "MixSongID", "mixsongid", "AlbumAudioID", "Audioid", "audio_id")
            .takeIf { it > 0 }
        val artwork = kugouArtworkUrl(item)
        val artists = singer
            .split(Regex("\\s*(?:、|/|&|,|;|；)\\s*"))
            .map(String::trim)
            .filter(String::isNotBlank)
            .ifEmpty { listOf("未知歌手") }
            .map { MusicArtistRef(name = it) }
        return MusicTrack(
            id = MusicResourceId(source, hash),
            title = title,
            artists = artists,
            album = albumName.takeIf(String::isNotBlank)?.let {
                MusicAlbumRef(
                    id = albumId?.let { value -> MusicResourceId(source, value) },
                    name = it,
                    artworkUrl = artwork,
                )
            },
            artworkUrl = artwork,
            durationMs = kugouFirstLong(item, "Duration", "duration", "time_length").takeIf { it > 0 }?.let { if (it > 100_000L) it else it * 1_000L },
            providerMetadata = ProviderTrackMetadata.Kugou(
                hash = hash,
                albumAudioId = albumAudioId,
                albumId = albumId,
            ),
        )
    }

    private fun flattenObjects(root: Any?): List<JSONObject> = buildList {
        fun visit(value: Any?) {
            when (value) {
                is JSONObject -> {
                    add(value)
                    val keys = value.keys()
                    while (keys.hasNext()) visit(value.opt(keys.next()))
                }
                is JSONArray -> for (index in 0 until value.length()) visit(value.opt(index))
            }
        }
        visit(root)
    }

    private fun findFirstLong(root: Any?, vararg keys: String): Long {
        flattenObjects(root).forEach { value ->
            val found = firstLong(value, *keys)
            if (found >= 0) return found
        }
        return -1L
    }

    private fun firstString(value: JSONObject, vararg keys: String): String =
        keys.asSequence().map(value::optString).firstOrNull(String::isNotBlank).orEmpty()

    private fun firstLong(value: JSONObject, vararg keys: String): Long =
        keys.asSequence().mapNotNull { key ->
            when (val raw = value.opt(key)) {
                is Number -> raw.toLong()
                is String -> raw.toLongOrNull()
                else -> null
            }
        }.firstOrNull() ?: -1L

}
