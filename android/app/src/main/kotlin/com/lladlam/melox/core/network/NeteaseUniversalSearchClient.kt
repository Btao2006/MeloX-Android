package com.lladlam.melox.core.network

import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.provider.netease.LegacyNeteaseSearch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.model.SearchSong
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSource
import okio.source
import org.json.JSONArray
import org.json.JSONObject

enum class MeloXSearchKind(val apiType: Int, val title: String) {
    Songs(1, "歌曲"), Albums(10, "专辑"), Artists(100, "歌手"), Playlists(1000, "歌单"), Podcasts(1009, "播客"), Users(1002, "用户")
}

data class MeloXSearchMediaItem(
    val id: Long,
    val kind: MeloXSearchKind,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val trackCount: Int = 0,
)

data class MeloXPodcastHost(
    val id: Long = 0L,
    val nickname: String = "网易云主播",
    val avatarUrl: String? = null,
)

data class MeloXPodcast(
    val id: Long,
    val name: String,
    val artworkUrl: String? = null,
    val description: String? = null,
    val recommendation: String? = null,
    val categoryId: Long? = null,
    val category: String? = null,
    val programCount: Int = 0,
    val subscriberCount: Long = 0L,
    val playCount: Long = 0L,
    val host: MeloXPodcastHost? = null,
    val subscribed: Boolean = false,
)

data class MeloXPodcastCategory(
    val id: Long,
    val name: String,
    val artworkUrl: String? = null,
)

data class MeloXPodcastProgram(
    val id: Long,
    val name: String,
    val artworkUrl: String? = null,
    val description: String? = null,
    val createTimeMs: Long? = null,
    val durationMs: Long = 0L,
    val listenerCount: Long = 0L,
    val likedCount: Long = 0L,
    val commentCount: Long = 0L,
    val radioId: Long,
    val radioName: String,
    val host: MeloXPodcastHost? = null,
    val playbackSong: SearchSong? = null,
)

data class MeloXPodcastPage<T>(
    val values: List<T>,
    val hasMore: Boolean = false,
    val totalCount: Int = values.size,
)

data class MeloXCloudSong(
    val id: Long,
    val song: SearchSong,
    val fileSize: Long = 0L,
    val bitrate: Int = 0,
    val addTimeMs: Long = 0L,
)

data class MeloXCloudPage(
    val values: List<MeloXCloudSong>,
    val totalCount: Int,
    val usedBytes: Long,
    val maxBytes: Long,
    val hasMore: Boolean,
)

/** Search routes mirrored from upstream MeloX SearchView/NeteaseAPI. */
class NeteaseUniversalSearchClient(
    private val cookieProvider: () -> String,
    private val httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
    context: android.content.Context? = null,
) {
    // 设备身份由进程级单例提供（2026-11-30）：修复前每个实例各自随机、每次启动换新。
    private val deviceId: String get() = NeteaseDeviceIdentity.deviceId
    private val migration = com.lladlam.melox.core.provider.netease.LegacyNeteaseCommunity(context, cookieProvider)
    private val writes by lazy { NeteaseAuthenticatedEapi(cookieProvider, httpClient) }
    private val weapi by lazy { NeteaseAuthenticatedWeapi(cookieProvider, httpClient) }
    private val cloudUploadClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(300, TimeUnit.SECONDS)
            .callTimeout(360, TimeUnit.SECONDS)
            .build().singleDispatch()
    }

    suspend fun searchMedia(keywords: String, kind: MeloXSearchKind, limit: Int = 30): List<MeloXSearchMediaItem> = withContext(Dispatchers.IO) {
        if (kind == MeloXSearchKind.Songs) return@withContext emptyList()
        val query = keywords.trim()
        if (query.isEmpty()) return@withContext emptyList()
        val response = eapi(
            "/api/search/get",
            JSONObject().put("s", query).put("type", kind.apiType).put("limit", limit.coerceIn(1, 50)).put("offset", 0),
        )
        val result = response.optJSONObject("result") ?: return@withContext emptyList()
        val values = when (kind) {
            MeloXSearchKind.Albums -> result.optJSONArray("albums")
            MeloXSearchKind.Artists -> result.optJSONArray("artists")
            MeloXSearchKind.Playlists -> result.optJSONArray("playlists")
            MeloXSearchKind.Podcasts -> result.optJSONArray("djRadios") ?: result.optJSONArray("radios")
            MeloXSearchKind.Users -> result.optJSONArray("userprofiles") ?: result.optJSONArray("userProfiles")
            else -> null
        } ?: JSONArray()
        buildList {
            for (i in 0 until values.length()) {
                val value = values.optJSONObject(i) ?: continue
                val id = if (kind == MeloXSearchKind.Users) value.optLong("userId", -1L) else value.optLong("id", -1L)
                if (id <= 0L) continue
                when (kind) {
                    MeloXSearchKind.Albums -> add(MeloXSearchMediaItem(
                        id, kind,
                        value.optString("name").ifBlank { "未命名专辑" },
                        value.optJSONObject("artist")?.optString("name").orEmpty(),
                        secure(value.optString("picUrl").takeIf(String::isNotBlank)),
                        value.optInt("size", 0),
                    ))
                    MeloXSearchKind.Artists -> add(MeloXSearchMediaItem(
                        id, kind,
                        value.optString("name").ifBlank { "未知歌手" },
                        buildList {
                            val aliases = value.optJSONArray("alias") ?: JSONArray()
                            for (j in 0 until aliases.length()) aliases.optString(j).takeIf(String::isNotBlank)?.let(::add)
                        }.joinToString(" / "),
                        secure(value.optString("picUrl").takeIf(String::isNotBlank) ?: value.optString("img1v1Url").takeIf(String::isNotBlank)),
                    ))
                    MeloXSearchKind.Playlists -> add(MeloXSearchMediaItem(
                        id, kind,
                        value.optString("name").ifBlank { "未命名歌单" },
                        value.optJSONObject("creator")?.optString("nickname").orEmpty(),
                        secure(value.optString("coverImgUrl").takeIf(String::isNotBlank) ?: value.optString("picUrl").takeIf(String::isNotBlank)),
                        value.optInt("trackCount", 0),
                    ))
                    MeloXSearchKind.Podcasts -> add(MeloXSearchMediaItem(id, kind, value.optString("name").ifBlank { "未命名播客" }, value.optJSONObject("dj")?.optString("nickname").orEmpty(), secure(value.optString("picUrl").takeIf(String::isNotBlank)), value.optInt("programCount", 0)))
                    MeloXSearchKind.Users -> add(MeloXSearchMediaItem(value.optLong("userId", id), kind, value.optString("nickname").ifBlank { "网易云用户" }, value.optString("signature"), secure(value.optString("avatarUrl").takeIf(String::isNotBlank))))
                    else -> Unit
                }
            }
        }
    }

    suspend fun uploadCloudSong(
        context: Context,
        uri: Uri,
        onProgress: (sentBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        val cookie = cookieProvider()
        if (!NeteaseSessionStore.containsMusicU(cookie)) throw IOException("请先登录网易云音乐")
        fun current() = cookieProvider() == cookie
        val resolver = context.contentResolver
        val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }?.takeIf(String::isNotBlank) ?: "music.mp3"
        val extension = displayName.substringAfterLast('.', "mp3")
            .lowercase()
            .filter(Char::isLetterOrDigit)
            .take(8)
            .ifBlank { "mp3" }
        val stem = displayName.substringBeforeLast('.').filterNot(Char::isWhitespace).replace('.', '_').ifBlank { "music" }
        val temporary = java.io.File.createTempFile("melox-cloud-", ".$extension", context.cacheDir)
        try {
            resolver.openInputStream(uri)?.use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            }
                ?: throw IOException("无法读取所选音频文件")
            if (temporary.length() <= 0L) throw IOException("所选音频文件为空")
            val md5 = MessageDigest.getInstance("MD5").let { digest ->
                temporary.inputStream().use { input ->
                    val buffer = ByteArray(1_048_576)
                    while (true) {
                        val count = input.read(buffer)
                        if (count <= 0) break
                        digest.update(buffer, 0, count)
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            // Match iOS CloudUploadFile.prepare: missing or malformed tags are
            // not an upload failure, they simply fall back to file metadata.
            val metadata = MediaMetadataRetriever()
            val extractedMetadata = runCatching {
                metadata.setDataSource(temporary.absolutePath)
                Triple(
                    metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                    metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                )
            }.getOrNull()
            runCatching { metadata.release() }
            val cloudFilename = cleanCloudMetadata(displayName, "music.$extension", 255)
            val cloudTitle = cleanCloudMetadata(
                extractedMetadata?.first?.takeIf(String::isNotBlank) ?: displayName.substringBeforeLast('.'),
                stem,
                200,
            )
            val cloudArtist = cleanCloudMetadata(
                extractedMetadata?.second?.takeIf(String::isNotBlank) ?: "未知艺术家",
                "未知艺术家",
                200,
            )
            val cloudAlbum = cleanCloudMetadata(
                extractedMetadata?.third?.takeIf(String::isNotBlank) ?: "未知专辑",
                "未知专辑",
                200,
            )
            val bitrate = 999_000
            val check = try {
                writes.post(
                    "/api/cloud/upload/check",
                    JSONObject().put("bitrate", bitrate.toString()).put("ext", "").put("length", temporary.length())
                        .put("md5", md5).put("songId", "0").put("version", 1), expected = cookie, current = ::current,
                )
            } catch (error: IOException) {
                throw IOException("云盘上传检查失败：${error.message}", error)
            }
            val songId = check.optString("songId").toLongOrNull() ?: check.optLong("songId", 0L)
            val tokenData = JSONObject()
                .put("ext", extension).put("filename", stem).put("local", false)
                .put("nos_product", 3).put("type", "audio").put("md5", md5)
            val metadataToken = try {
                writes.post("/api/nos/token/alloc", JSONObject(tokenData.toString()).put("bucket", ""), expected = cookie, current = ::current)
                    .optJSONObject("result")
                    ?: throw IOException("网易云未返回云盘资源令牌")
            } catch (error: IOException) {
                throw IOException("云盘资源令牌申请失败：${error.message}", error)
            }
            val resourceId = metadataToken.optString("resourceId")
                .takeIf(String::isNotBlank)
                ?: throw IOException("云盘资源令牌缺少 resourceId")
            val needUpload = check.optBoolean("needUpload", false) ||
                check.optString("needUpload").equals("true", ignoreCase = true) ||
                check.optInt("needUpload", 0) != 0
            if (needUpload) {
                val bucket = "jd-musicrep-privatecloud-audio-public"
                // NOS transfer tokens are issued via WEAPI.  The EAPI token
                // above is only for cloud metadata; using it for the upload
                // host works intermittently and leaves most uploads rejected.
                val uploadTokenRequest = JSONObject(tokenData.toString()).put("bucket", bucket)
                val uploadTokenResponse = try {
                    weapi.postMutation("/api/nos/token/alloc", uploadTokenRequest, cookie, ::current)
                } catch (e: NeteaseRequestException) {
                    if (e.code != 400 || !current()) throw e
                    writes.post("/api/nos/token/alloc", uploadTokenRequest, expected = cookie, current = ::current)
                }
                val uploadToken = uploadTokenResponse.optJSONObject("result")
                    ?: throw IOException("网易云未返回 NOS 上传令牌")
                val lbsRequest = Request.Builder().url("https://wanproxy.127.net/lbs?version=1.0&bucketname=$bucket").get().build()
                val uploadHost = cloudUploadClient.newCall(lbsRequest).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("云盘上传节点请求失败：HTTP ${response.code}")
                    val hosts = JSONObject(response.body.string()).optJSONArray("upload") ?: JSONArray()
                    (0 until hosts.length()).asSequence().mapNotNull { index -> cloudUploadOrigin(hosts.optString(index)) }
                        .firstOrNull() ?: throw IOException("网易云没有返回受信任的 HTTPS 上传节点")
                }
                val objectKey = uploadToken.optString("objectKey").takeIf(String::isNotBlank)
                    ?: throw IOException("NOS 上传令牌缺少 objectKey")
                val token = uploadToken.optString("token").takeIf(String::isNotBlank)
                    ?: throw IOException("NOS 上传令牌缺少 token")
                // iOS NeteaseDirectClient uploadToNOS percent-encodes the whole
                // path-like object key (slashes included) and always sends
                // audio/mpeg, independent of the local container type.
                val encodedKey = encodeCloudNosObjectKey(objectKey)
                val uploadUrl = "${uploadHost.trimEnd('/')}/$bucket/$encodedKey?offset=0&complete=true&version=1.0"
                val totalBytes = temporary.length()
                val requestBody = CountingRequestBody(
                    temporary,
                    "audio/mpeg".toMediaType(),
                ) { sent -> onProgress(sent, totalBytes) }
                val uploadRequest = Request.Builder().url(uploadUrl)
                    .header("x-nos-token", token)
                    .header("Content-MD5", md5)
                    .header("Content-Type", "audio/mpeg")
                    .header("Content-Length", temporary.length().toString())
                    .header(RetryInterceptor.NO_RETRY_HEADER, "true")
                    .post(requestBody.singleUse())
                    .build()
                check(current()) { "网易云账号已切换" }
                cloudUploadClient.newCall(uploadRequest).execute().use { response ->
                    if (!response.isSuccessful) {
                        val detail = response.body.string().trim().take(500)
                        throw IOException(
                            "NOS 音频上传失败：HTTP ${response.code}" +
                                detail.takeIf(String::isNotBlank)?.let { "，$it" }.orEmpty(),
                        )
                    }
                }
            }
            val payload = JSONObject().put("md5", md5).put("songid", songId)
                .put("filename", cloudFilename).put("song", cloudTitle).put("album", cloudAlbum)
                .put("artist", cloudArtist).put("bitrate", bitrate.toString())
                .put("resourceId", resourceId)
            val submittedInfo = writes.post("/api/upload/cloud/info/v2", payload, expected = cookie, current = ::current)
            val publishedSongId = submittedInfo.optString("songId").toLongOrNull()
                ?: submittedInfo.optLong("songId", songId)
            try {
                require(publishedSongId > 0)
                val plan = migration.mutation(JSONObject().put("action", "cloudPublish").put("song", publishedSongId.toString()),
                    "cloudPublish", JSONObject().put("songid", publishedSongId))
                writes.post("/api/cloud/pub/v2", plan.payload, expected = cookie, current = plan.current)
                check(plan.current() && current())
            } catch (error: IOException) {
                throw IOException("云盘歌曲发布失败：${error.message}", error)
            }
        } finally {
            runCatching { temporary.delete() }
        }
    }

    suspend fun songDetail(songId: Long): SearchSong? = withContext(Dispatchers.IO) {
        val arr = JSONArray().put(JSONObject().put("id", songId))
        val result = eapi("/api/v3/song/detail", JSONObject().put("c", arr.toString()))
        parseSong(result.optJSONArray("songs")?.optJSONObject(0))
    }

    suspend fun cloudSongs(limit: Int = 200, offset: Int = 0): MeloXCloudPage = withContext(Dispatchers.IO) {
        migration.supplemental("cloudTracks", "cloud", null, offset.coerceAtLeast(0), limit.coerceIn(1, 200), privateRead = true) { root ->
            MeloXCloudPage(root.rows().map { row ->
                MeloXCloudSong(row.positiveId(), LegacyNeteaseSearch.legacySong(supplementalTrack(row.getJSONObject("track"))),
                    row.getLong("fileSize"), row.getInt("bitrate"), row.getLong("addedAt"))
            }, root.getInt("total"), root.getLong("usedBytes"), root.getLong("maxBytes"), root.getBoolean("hasMore"))
        }?.let { return@withContext it }
        if (!NeteaseSessionStore.containsMusicU(cookieProvider())) throw IOException("请先登录网易云音乐")
        val response = eapi(
            "/api/v1/cloud/get",
            JSONObject().put("limit", limit.coerceIn(1, 200)).put("offset", offset.coerceAtLeast(0)),
        )
        val data = response.optJSONArray("data") ?: JSONArray()
        val values = buildList {
            for (index in 0 until data.length()) {
                val value = data.optJSONObject(index) ?: continue
                val simple = value.optJSONObject("simpleSong")
                val parsed = parseSong(simple) ?: continue
                add(
                    MeloXCloudSong(
                        id = value.optLong("songId", parsed.id),
                        song = parsed,
                        fileSize = value.optLong("fileSize", 0L),
                        bitrate = value.optInt("bitrate", 0),
                        addTimeMs = value.optLong("addTime", 0L),
                    ),
                )
            }
        }
        val total = response.optInt("count", offset + values.size)
        MeloXCloudPage(
            values = values,
            totalCount = total,
            usedBytes = response.optLong("size", 0L),
            maxBytes = response.optLong("maxSize", 0L),
            hasMore = response.optBoolean("hasMore", offset + values.size < total),
        )
    }

    suspend fun deleteCloudSong(songId: Long) = withContext(Dispatchers.IO) {
        require(songId > 0)
        val before = cookieProvider()
        val plan = migration.mutation(JSONObject().put("action", "cloudDelete").put("song", songId.toString()),
            "cloudDelete", JSONObject().put("songIds", "[$songId]"))
        val ids = JSONArray(plan.payload.getString("songIds"))
        writes.post("/api/cloud/del", JSONObject().put("songIds", ids), expected = before, current = plan.current)
        check(plan.current())
        Unit
    }

    suspend fun podcastCategories(): List<MeloXPodcastCategory> = withContext(Dispatchers.IO) {
        migration.supplemental("podcastCategories", "categories", null, 0, 100) { root ->
            root.rows().map { row -> MeloXPodcastCategory(row.positiveId(), row.getString("title"), image(row)) }
        }?.let { return@withContext it }
        val values = eapi("/api/djradio/category/get", JSONObject()).optJSONArray("categories") ?: JSONArray()
        buildList {
            for (index in 0 until values.length()) {
                val value = values.optJSONObject(index) ?: continue
                val id = value.optLong("id", -1L)
                if (id <= 0L) continue
                add(
                    MeloXPodcastCategory(
                        id = id,
                        name = value.optString("name").ifBlank { "播客" },
                        artworkUrl = secure(
                            value.optString("pic96x96Url").takeIf(String::isNotBlank)
                                ?: value.optString("pic56x56Url").takeIf(String::isNotBlank),
                        ),
                    ),
                )
            }
        }
    }

    suspend fun featuredPodcasts(): List<MeloXPodcast> = withContext(Dispatchers.IO) {
        podcastPage("featured", null, 0, 100)?.values?.let { return@withContext it }
        parsePodcasts(eapi("/api/djradio/recommend/v1", JSONObject()).optJSONArray("djRadios"))
    }

    suspend fun personalizedPodcasts(limit: Int = 12): List<MeloXPodcast> = withContext(Dispatchers.IO) {
        podcastPage("personalized", null, 0, limit.coerceIn(1, 50))?.values?.let { return@withContext it }
        parsePodcasts(
            eapi("/api/djradio/personalize/rcmd", JSONObject().put("limit", limit.coerceIn(1, 50)))
                .optJSONArray("data"),
        )
    }

    suspend fun podcastsByCategory(
        categoryId: Long,
        offset: Int = 0,
        limit: Int = 30,
    ): MeloXPodcastPage<MeloXPodcast> = withContext(Dispatchers.IO) {
        podcastPage("category", categoryId, offset.coerceAtLeast(0), limit.coerceIn(1, 50))?.let { return@withContext it }
        val response = eapi(
            "/api/djradio/hot",
            JSONObject()
                .put("cateId", categoryId)
                .put("limit", limit.coerceIn(1, 50))
                .put("offset", offset.coerceAtLeast(0)),
        )
        val values = parsePodcasts(response.optJSONArray("djRadios"))
        val total = response.optInt("count", offset + values.size)
        MeloXPodcastPage(
            values = values,
            hasMore = if (response.has("hasMore")) response.optBoolean("hasMore") else offset + values.size < total,
            totalCount = total,
        )
    }

    suspend fun podcastDetail(id: Long): MeloXPodcast? = withContext(Dispatchers.IO) {
        podcastPage("detail", id, 0, 1)?.values?.singleOrNull()?.let { return@withContext it }
        val response = eapi("/api/djradio/v2/get", JSONObject().put("id", id))
        parsePodcast(response.optJSONObject("data") ?: response.optJSONObject("djRadio"))
    }

    suspend fun podcastPrograms(
        radioId: Long,
        offset: Int = 0,
        limit: Int = 30,
        ascending: Boolean = false,
    ): MeloXPodcastPage<MeloXPodcastProgram> = withContext(Dispatchers.IO) {
        episodePage("episodes", radioId, offset.coerceAtLeast(0), limit.coerceIn(1, 50), ascending)?.let { return@withContext it }
        val response = eapi(
            "/api/dj/program/byradio",
            JSONObject()
                .put("radioId", radioId)
                .put("limit", limit.coerceIn(1, 50))
                .put("offset", offset.coerceAtLeast(0))
                .put("asc", ascending),
        )
        val source = response.optJSONArray("programs") ?: JSONArray()
        val values = buildList {
            for (index in 0 until source.length()) parsePodcastProgram(source.optJSONObject(index))?.let(::add)
        }
        val total = response.optInt("count", offset + values.size)
        MeloXPodcastPage(
            values = values,
            hasMore = if (response.has("more")) response.optBoolean("more") else offset + values.size < total,
            totalCount = total,
        )
    }

    suspend fun podcastProgramDetail(programId: Long): MeloXPodcastProgram? = withContext(Dispatchers.IO) {
        episodePage("episode", programId, 0, 1, false)?.values?.singleOrNull()?.let { return@withContext it }
        val response = eapi("/api/dj/program/detail", JSONObject().put("id", programId))
        parsePodcastProgram(response.optJSONObject("program") ?: response.optJSONObject("data"))
    }

    suspend fun subscribedPodcasts(offset: Int = 0, limit: Int = 50): MeloXPodcastPage<MeloXPodcast> =
        withContext(Dispatchers.IO) {
            podcastPage("subscriptions", null, offset.coerceAtLeast(0), limit.coerceIn(1, 100))?.let { return@withContext it }
            val response = eapi(
                "/api/djradio/get/subed",
                JSONObject()
                    .put("limit", limit.coerceIn(1, 100))
                    .put("offset", offset.coerceAtLeast(0))
                    .put("total", true),
            )
            val values = parsePodcasts(response.optJSONArray("djRadios")).map { it.copy(subscribed = true) }
            val total = response.optInt("count", offset + values.size)
            MeloXPodcastPage(
                values = values,
                hasMore = if (response.has("hasMore")) response.optBoolean("hasMore") else offset + values.size < total,
                totalCount = total,
            )
        }

    suspend fun setPodcastSubscribed(id: Long, subscribed: Boolean) = withContext(Dispatchers.IO) {
        require(id > 0)
        val before = cookieProvider()
        val action = if (subscribed) "podcastSubscribe" else "podcastUnsubscribe"
        val plan = migration.mutation(JSONObject().put("action", action).put("playlist", id.toString()),
            action, JSONObject().put("id", id))
        writes.post(if (subscribed) "/api/djradio/sub" else "/api/djradio/unsub", plan.payload,
            expected = before, current = plan.current)
        check(plan.current())
        Unit
    }

    suspend fun collectionSongs(item: MeloXSearchMediaItem): List<SearchSong> = withContext(Dispatchers.IO) {
        val values = when (item.kind) {
            MeloXSearchKind.Albums -> eapi("/api/v1/album/${item.id}", JSONObject()).optJSONArray("songs")
            MeloXSearchKind.Artists -> eapi("/api/v1/artist/${item.id}", JSONObject()).optJSONArray("hotSongs")
            MeloXSearchKind.Users -> JSONArray()
            MeloXSearchKind.Podcasts -> {
                val response = eapi(
                    "/api/dj/program/byradio",
                    JSONObject().put("radioId", item.id).put("limit", 100).put("offset", 0).put("asc", false),
                )
                val programs = response.optJSONArray("programs") ?: JSONArray()
                return@withContext buildList {
                    for (i in 0 until programs.length()) {
                        val program = programs.optJSONObject(i) ?: continue
                        parseSong(program.optJSONObject("mainSong"))?.let(::add)
                    }
                }
            }
            else -> JSONArray()
        } ?: JSONArray()
        buildList {
            for (i in 0 until values.length()) parseSong(values.optJSONObject(i))?.let(::add)
        }
    }

    private fun parseSong(value: JSONObject?): SearchSong? {
        value ?: return null
        val id = value.optLong("id", -1L)
        if (id <= 0L) return null
        val artistArray = value.optJSONArray("ar") ?: value.optJSONArray("artists") ?: JSONArray()
        val artists = buildList {
            for (i in 0 until artistArray.length()) artistArray.optJSONObject(i)?.optString("name")?.takeIf(String::isNotBlank)?.let(::add)
        }.joinToString(" / ")
        val artistId = if (artistArray.length() > 0) artistArray.optJSONObject(0)?.optLong("id")?.takeIf { it > 0 } else null
        val album = value.optJSONObject("al") ?: value.optJSONObject("album")
        val albumId = album?.optLong("id")?.takeIf { it > 0 }
        return SearchSong(
            id = id,
            name = value.optString("name").ifBlank { "未知歌曲" },
            artists = artists.ifBlank { "未知歌手" },
            album = album?.optString("name").orEmpty(),
            albumId = albumId,
            artistId = artistId,
            artworkUrl = secure(album?.optString("picUrl")?.takeIf(String::isNotBlank) ?: album?.optString("blurPicUrl")?.takeIf(String::isNotBlank)),
            durationMs = value.optLong("dt", value.optLong("duration", 0L)).coerceAtLeast(0L),
        )
    }

    private fun JSONObject.rows(): List<JSONObject> = getJSONArray("items").let { a ->
        List(a.length()) { a.getJSONObject(it) }.also { rows -> require(rows.distinctBy { it.positiveId() }.size == rows.size) }
    }
    private fun JSONObject.positiveId(key: String = "id") = (get(key) as String).toLong().also { require(it > 0) }
    private fun JSONObject.string(key: String) = opt(key) as? String
    private fun PluginMusicProvider.image(value: JSONObject) = supplementalArtwork(value.string("artworkUrl"))
    private fun PluginMusicProvider.presenter(value: JSONObject) = value.optJSONObject("host")?.let { row ->
        MeloXPodcastHost(row.positiveId(), row.getString("title"), image(row))
    }
    private suspend fun podcastPage(mode: String, id: Long?, offset: Int, size: Int) =
        migration.supplemental("podcasts", mode, id, offset, size, privateRead = mode == "subscriptions") { root ->
            val rows = root.rows().map { row ->
                val key = row.positiveId()
                require(mode != "detail" || key == id)
                require(mode != "subscriptions" || row.getBoolean("subscribed"))
                MeloXPodcast(key, row.getString("title"), image(row), row.string("description"), row.string("recommendation"),
                    row.string("categoryId")?.toLong()?.also { require(it > 0) }, row.string("category"), row.getInt("episodeCount"),
                    row.getLong("subscribers"), row.getLong("playCount"), presenter(row), row.getBoolean("subscribed"))
            }
            MeloXPodcastPage(rows, root.getBoolean("hasMore"), root.getInt("total"))
        }
    private suspend fun episodePage(mode: String, id: Long, offset: Int, size: Int, ascending: Boolean) =
        migration.supplemental("podcastEpisodes", mode, id, offset, size, ascending) { root ->
            val rows = root.rows().map { row ->
                val key = row.positiveId()
                val parent = row.positiveId("podcastId")
                require(if (mode == "episode") key == id else parent == id)
                MeloXPodcastProgram(key, row.getString("title"), image(row), row.string("description"),
                    row.getLong("createdAt").takeIf { it > 0 }, row.getLong("durationMs"), row.getLong("listenerCount"),
                    row.getLong("likedCount"), row.getLong("commentCount"), parent, row.getString("podcastTitle"), presenter(row),
                    row.optJSONObject("track")?.let { LegacyNeteaseSearch.legacySong(supplementalTrack(it)) })
            }
            MeloXPodcastPage(rows, root.getBoolean("hasMore"), root.getInt("total"))
        }

    private fun parsePodcasts(values: JSONArray?): List<MeloXPodcast> {
        val source = values ?: JSONArray()
        return buildList {
            for (index in 0 until source.length()) parsePodcast(source.optJSONObject(index))?.let(::add)
        }
    }

    private fun parsePodcast(value: JSONObject?): MeloXPodcast? {
        value ?: return null
        val id = value.optLong("id", -1L)
        if (id <= 0L) return null
        val host = parsePodcastHost(value.optJSONObject("dj"))
        return MeloXPodcast(
            id = id,
            name = value.optString("name").ifBlank { "未知播客" },
            artworkUrl = secure(value.optString("picUrl").takeIf(String::isNotBlank)),
            description = value.optString("desc").takeIf(String::isNotBlank),
            recommendation = value.optString("rcmdText").takeIf(String::isNotBlank)
                ?: value.optString("rcmdtext").takeIf(String::isNotBlank),
            categoryId = value.optLong("categoryId", 0L).takeIf { it > 0L },
            category = value.optString("category").takeIf(String::isNotBlank),
            programCount = value.optInt("programCount", 0),
            subscriberCount = value.optLong("subCount", 0L),
            playCount = value.optLong("playCount", 0L),
            host = host,
            subscribed = value.optBoolean("subed", false),
        )
    }

    private fun parsePodcastHost(value: JSONObject?): MeloXPodcastHost? {
        value ?: return null
        return MeloXPodcastHost(
            id = value.optLong("userId", 0L),
            nickname = value.optString("nickname").ifBlank { "网易云主播" },
            avatarUrl = secure(value.optString("avatarUrl").takeIf(String::isNotBlank)),
        )
    }

    private fun parsePodcastProgram(value: JSONObject?): MeloXPodcastProgram? {
        value ?: return null
        val id = value.optLong("id", -1L)
        if (id <= 0L) return null
        val radio = value.optJSONObject("radio") ?: JSONObject()
        val host = parsePodcastHost(value.optJSONObject("dj"))
        val radioName = radio.optString("name").ifBlank { "未知播客" }
        val cover = secure(
            value.optString("coverUrl").takeIf(String::isNotBlank)
                ?: radio.optString("picUrl").takeIf(String::isNotBlank),
        )
        val parsedMainSong = parseSong(value.optJSONObject("mainSong"))
        val resolvedDuration = value.optLong("duration", 0L).takeIf { it > 0L }
            ?: parsedMainSong?.durationMs.orEmptyDuration()
        val mainSong = parsedMainSong?.copy(
            name = value.optString("name").ifBlank { "未知节目" },
            artists = host?.nickname ?: radioName,
            album = radioName,
            artworkUrl = cover,
            durationMs = resolvedDuration,
        )
        return MeloXPodcastProgram(
            id = id,
            name = value.optString("name").ifBlank { "未知节目" },
            artworkUrl = cover,
            description = value.optString("description").takeIf(String::isNotBlank),
            createTimeMs = value.optLong("createTime", 0L).takeIf { it > 0L },
            durationMs = resolvedDuration,
            listenerCount = value.optLong("listenerCount", 0L),
            likedCount = value.optLong("likedCount", 0L),
            commentCount = value.optLong("commentCount", 0L),
            radioId = radio.optLong("id", 0L),
            radioName = radioName,
            host = host,
            playbackSong = mainSong,
        )
    }

    private fun Long?.orEmptyDuration(): Long = this ?: 0L

    private fun eapi(uri: String, data: JSONObject): JSONObject {
        val now = System.currentTimeMillis()
        val cookieHeader = cookieProvider()
        val cookies = NeteaseSessionStore.parseCookie(cookieHeader)
        val authenticated = NeteaseSessionStore.containsMusicU(cookieHeader)
        val header = if (authenticated) authenticatedHeader(cookies, now) else JSONObject()
            .put("os", NeteaseDeviceIdentity.OS).put("appver", NeteaseDeviceIdentity.APP_VERSION)
            .put("osver", NeteaseDeviceIdentity.OS_VERSION)
            .put("buildver", NeteaseDeviceIdentity.BUILD_VERSION).put("channel", NeteaseDeviceIdentity.CHANNEL)
            .put("requestId", "${now}_0000").put("__csrf", "")
        val requestData = JSONObject(data.toString()).put("header", header).put("e_r", false)
        val json = requestData.toString()
        val digest = md5Hex("nobody${uri}use${json}md5forencrypt")
        val encrypted = "$uri-36cd479b6b5-$json-36cd479b6b5-$digest"
        val params = aes(encrypted.toByteArray(Charsets.UTF_8), "e82ckenh8dichen8".toByteArray()).toHex()
        val builder = Request.Builder()
            .url("https://interface.music.163.com${uri.replace("/api/", "/eapi/")}")
            .header("Accept", "*/*")
            .header("User-Agent", NeteaseDeviceIdentity.USER_AGENT)
        if (authenticated) builder.header("Cookie", encodedCookie(header))
        val request = builder.post(FormBody.Builder().add("params", params).build()).build()
        httpClient.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) throw IOException("网易云请求失败：HTTP ${response.code}")
            if (body.isBlank()) throw IOException("网易云返回了空响应")
            val result = JSONObject(body)
            val code = result.optInt("code", response.code)
            if (code !in 200..299) throw IOException(result.optString("message").ifBlank { result.optString("msg") }.ifBlank { "请求失败（$code）" })
            return result
        }
    }

    private fun authenticatedHeader(cookies: Map<String, String>, now: Long) = JSONObject()
        .put("osver", cookies["osver"] ?: NeteaseDeviceIdentity.OS_VERSION)
        .put("deviceId", cookies["deviceId"] ?: deviceId)
        .put("os", cookies["os"] ?: NeteaseDeviceIdentity.OS)
        .put("appver", cookies["appver"] ?: NeteaseDeviceIdentity.APP_VERSION)
        .put("versioncode", cookies["versioncode"] ?: NeteaseDeviceIdentity.VERSION_CODE)
        .put("mobilename", cookies["mobilename"] ?: "")
        .put("buildver", cookies["buildver"] ?: NeteaseDeviceIdentity.BUILD_VERSION)
        .put("resolution", cookies["resolution"] ?: NeteaseDeviceIdentity.RESOLUTION)
        .put("__csrf", cookies["__csrf"] ?: "")
        .put("channel", cookies["channel"] ?: NeteaseDeviceIdentity.CHANNEL)
        .put("requestId", "${now}_${randomDigits(4)}")
        .apply { cookies["MUSIC_U"]?.takeIf(String::isNotBlank)?.let { put("MUSIC_U", it) } }

    private fun encodedCookie(values: JSONObject): String = buildList {
        val it = values.keys(); while (it.hasNext()) add(it.next())
    }.sorted().joinToString("; ") { key -> "${enc(key)}=${enc(values.optString(key))}" }

    private fun enc(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
    private fun cleanCloudMetadata(value: String, fallback: String, maxLength: Int): String =
        value
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxLength)
            .ifBlank { fallback }
    private fun secure(url: String?): String? = url?.let { if (it.startsWith("http://", true)) "https://${it.substringAfter("://")}" else it }
    private fun randomDigits(n: Int) = buildString(n) { repeat(n) { append(('0'.code + SecureRandom().nextInt(10)).toChar()) } }
    private fun md5Hex(v: String) = MessageDigest.getInstance("MD5").digest(v.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun aes(data: ByteArray, key: ByteArray): ByteArray = Cipher.getInstance("AES/ECB/PKCS5Padding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")); doFinal(data) }
    private fun ByteArray.toHex() = joinToString("") { "%02X".format(it) }
}

/**
 * NOS object keys are path-like. iOS percent-encodes the complete key (slashes
 * included) before appending it to the upload host, so keep the same wire form
 * instead of escaping only `/`.
 */
internal fun cloudUploadOrigin(raw: String): String? {
    val url = raw.toHttpUrlOrNull() ?: return null
    if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty() ||
        url.encodedPath != "/" || url.query != null || url.fragment != null) return null
    val markers = listOf(".127.net", ".126.net", ".163.com", ".netease.com")
    if (!markers.any(url.host::endsWith) || !url.host.substringBefore('.').matches(Regex("(?:nos|wanproxy)[a-z0-9-]*"))) return null
    return url.toString()
}

internal fun encodeCloudNosObjectKey(objectKey: String): String =
    URLEncoder.encode(objectKey, Charsets.UTF_8.name()).replace("+", "%20")

/**
 * Streams a request body while reporting byte progress. Progress is emitted
 * at most every 64 KiB so the cloud-drive UI can show a live percentage
 * without recomposing on every buffer.
 */
internal class CountingRequestBody(
    private val file: java.io.File,
    private val contentType: okhttp3.MediaType?,
    private val onProgress: (Long) -> Unit,
) : RequestBody() {
    override fun contentType() = contentType
    override fun contentLength(): Long = file.length()

    override fun writeTo(sink: BufferedSink) {
        val total = contentLength()
        val streaming = object : ForwardingSource(file.source()) {
            private var sent = 0L
            private var lastNotified = 0L
            override fun read(sink2: Buffer, byteCount: Long): Long {
                val read = super.read(sink2, byteCount)
                if (read > 0) {
                    sent += read
                    if (sent - lastNotified >= 64L * 1024L || (total > 0 && sent >= total)) {
                        lastNotified = sent
                        runCatching { onProgress(sent) }
                    }
                }
                return read
            }
        }
        sink.writeAll(streaming)
    }
}
