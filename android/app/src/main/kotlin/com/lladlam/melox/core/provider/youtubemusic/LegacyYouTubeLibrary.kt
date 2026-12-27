package com.lladlam.melox.core.provider.youtubemusic

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginManifest
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.plugin.PluginPackageTrust
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/** The host binds a single signed-in channel; no cookie, continuation token or channel secret goes to JS. */
internal object LegacyYouTubeLibrary {
    val binding = Binding(MusicSource.YouTubeMusic, "org.melox.youtube-music", Regex("[A-Za-z0-9_-]{1,256}"),
        ReviewedMigrationPackages.approved(MusicSource.YouTubeMusic), "legacy_channel_library")
    private val methods = setOf("accountSummary", "userPlaylists", "savedAlbums", "followedArtists")
    private val video = Regex("[A-Za-z0-9_-]{11}")

    fun isNativeLibraryMethod(manifest: PluginManifest, method: String, privateDetail: Boolean = false): Boolean =
        manifest.sourceId == binding.source && PluginCapability.UserLibrary in manifest.capabilities &&
            (method in methods || privateDetail && method == "playlistDetail" && PluginCapability.Playlists in manifest.capabilities)

    fun playlistId(value: String): String = value.removePrefix("VL").also { require(binding.accepts(it)) }

    fun selected(context: Context, pin: YouTubeSessionStore.CatalogPin): PluginMusicProvider? {
        binding.initialize(context)
        if (!pin.session.isLoggedIn || pin.expired || !binding.enabled.value) return null
        val plugin = MeloXMusicProviders.pluginsOnly[binding.source] as? PluginMusicProvider ?: return null
        return plugin.takeIf { binding.approved(it.archiveDigest) && PluginCapability.UserLibrary in it.manifest.capabilities }
    }

    suspend fun <T : Any> read(context: Context, pin: YouTubeSessionStore.CatalogPin = YouTubeSessionStore.catalogPin(context),
        expected: PluginMusicProvider? = null, action: suspend PluginMusicProvider.(() -> Boolean) -> T?): T? {
        val plugin = selected(context, pin) ?: return null
        if (expected != null && expected !== plugin) return null
        val registry = MeloXMusicProviders.pluginsOnly
        fun current() = registry[binding.source] === plugin && binding.approved(plugin.archiveDigest) &&
            YouTubeSessionStore.current(context, pin)
        check(current()) { "YouTube Music 频道已切换，请刷新" }
        return try {
            plugin.action(::current).also { check(current()) { "YouTube Music 频道已切换，请刷新" } }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            check(current()) { "YouTube Music 频道已切换，请刷新" }
            null
        }
    }

    suspend fun serve(context: Context, manifest: PluginManifest, archive: String, method: String,
        args: JSONArray, current: () -> Boolean): Any {
        binding.initialize(context)
        require(isNativeLibraryMethod(manifest, method, privateDetail = true) && manifest.authentication == null && binding.approved(archive)) { "PERMISSION_DENIED" }
        val pin = YouTubeSessionStore.catalogPin(context)
        val before = pin.session
        check(!pin.expired) { "AUTH_EXPIRED" }
        if (!before.isLoggedIn) {
            if (method == "accountSummary") return JSONObject.NULL
            error("LOGIN_REQUIRED")
        }
        val provider = MeloXMusicProviders.create(context)[MusicSource.YouTubeMusic] as YouTubeMusicProvider
        fun pinned() = current() && binding.approved(archive) && YouTubeSessionStore.current(context, pin)
        fun checkChannel() = check(pinned()) { "CANCELLED" }
        checkChannel()
        val result = if (method == "accountSummary") {
            require(args.length() == 0)
            val name = before.accountName.trim().take(512).ifBlank { "YouTube Music" }
            // ID is opaque and channel-scoped, not a persistent Google identifier.
            JSONObject().put("id", PluginPackageTrust.sha256(YouTubeSessionStore.authFingerprint(context).toByteArray()))
                .put("displayName", name)
        } else if (method == "playlistDetail") {
            require(args.length() == 3)
            val id = args.opt(0) as? String ?: error("INVALID_ARGUMENT")
            require(binding.accepts(id))
            val page = integer(args.get(1), 1..300)
            val size = integer(args.get(2), 1..100)
            val request = MusicPlaylistSummary(MusicResourceId(binding.legacy, id), "YouTube Music")
            playlistPayload(provider.rawPlaylistDetail(request, page, size, pin, ::pinned), page, size, manifest)
        } else {
            require(args.length() == 2)
            val page = integer(args.get(0), 1..100)
            val size = integer(args.get(1), 1..100)
            when (method) {
                "userPlaylists" -> encode(provider.rawUserPlaylists(page, size, pin, ::pinned)) { item -> playlist(item, manifest) }
                "savedAlbums" -> encode(provider.rawAlbums(page, size, pin, ::pinned)) { item -> JSONObject()
                    .put("id", item.id.value).put("title", item.title.take(1024)).put("artworkUrl", art(item.artworkUrl, manifest))
                    .put("releaseDate", item.releaseDate).put("artists", JSONArray(item.artists.take(32).map {
                        JSONObject().put("name", it.name.take(512)).put("id", it.id?.value)
                    })) }
                "followedArtists" -> encode(provider.rawArtists(page, size, pin, ::pinned)) { item -> JSONObject()
                    .put("id", item.id.value).put("name", item.name.take(512)).put("artworkUrl", art(item.artworkUrl, manifest)) }
                else -> error("UNSUPPORTED_OPERATION")
            }
        }
        checkChannel()
        return result
    }
    internal fun integer(value: Any, range: IntRange): Int {
        require(value is Int && value in range) { "INVALID_ARGUMENT" }
        return value
    }
    private fun <T> encode(page: MusicPage<T>, row: (T) -> JSONObject) = JSONObject()
        .put("items", JSONArray(page.items.map(row))).put("page", page.page).put("pageSize", page.pageSize)
        .put("hasMore", page.hasMore).put("total", page.total)

    private fun clean(value: String?, limit: Int) = value?.trim()?.take(limit)?.takeIf(String::isNotBlank)
    private fun art(value: String?, manifest: PluginManifest) = value?.takeIf {
        it.length <= 4096 && runCatching { com.lladlam.melox.core.plugin.PluginArtwork.wrap(manifest, it) }.isSuccess
    }

    private fun playlist(item: MusicPlaylistSummary, manifest: PluginManifest) = JSONObject()
        .put("id", item.id.value).put("title", clean(item.title, 512) ?: "YouTube Music")
        .put("artworkUrl", art(item.artworkUrl, manifest)).put("creatorName", clean(item.creatorName, 512))
        .put("description", clean(item.description, 4096)).put("trackCount", item.trackCount).put("isEditable", item.isEditable == true)

    private fun playlistPayload(detail: MusicPlaylistDetail, page: Int, size: Int, manifest: PluginManifest): JSONObject {
        val tracks = encode(MusicPage(detail.tracks, page, size, detail.total, requireNotNull(detail.hasMore))) { track ->
            require(video.matches(track.id.value))
            val compact = size > 50
            JSONObject().put("id", track.id.value).put("title", clean(track.title, if (compact) 160 else 512) ?: "未知歌曲")
                .put("artists", JSONArray(track.artists.take(if (compact) 2 else 8).map { artist ->
                    JSONObject().put("name", clean(artist.name, if (compact) 64 else 120) ?: "未知艺人")
                        .put("id", artist.id?.value?.takeIf(binding::accepts))
                }.ifEmpty { listOf(JSONObject().put("name", "未知艺人")) }))
                .put("album", track.album?.takeUnless { compact }?.let { album -> JSONObject().put("name", clean(album.name, 256) ?: "未知专辑")
                    .put("id", album.id?.value?.takeIf(binding::accepts)) })
                .put("artworkUrl", art(track.artworkUrl, manifest)?.takeIf { !compact || it.length <= 300 }).put("durationMs", track.durationMs?.takeIf { it in 1..86_400_000 })
                .put("availability", "playable")
        }
        return JSONObject().put("summary", playlist(detail.summary, manifest)).put("tracks", tracks).apply {
            val tokens = detail.tracks.map { (it.providerMetadata as? ProviderTrackMetadata.YouTube)?.setVideoId }
            if (detail.summary.isEditable == true && tokens.all { it != null && it.length in 1..1024 && it.none(Char::isISOControl) } &&
                tokens.distinct().size == tokens.size) put("memberIds", JSONArray(tokens))
        }
    }

    /** The isolated worker never sees set-video IDs. The original response remains available only to the host. */
    fun workerProjection(method: String, result: Any): Any = if (method == "playlistDetail" && result is JSONObject)
        JSONObject(result.toString()).apply { remove("memberIds") } else result

    fun pluginId(id: MusicResourceId): MusicResourceId {
        require(id.sourceId.builtIn == binding.legacy && binding.accepts(id.value))
        return MusicResourceId(binding.source, id.value)
    }

    internal suspend fun detailWindow(row: MusicPlaylistSummary, target: MusicPlaylistSummary, page: Int, size: Int,
        fetch: suspend (Int, Int) -> MusicPlaylistDetail): MusicPlaylistDetail {
        require(page > 0 && size in 1..200)
        val width = size.coerceAtMost(40)
        val start = (page - 1L) * size
        val end = start + size
        val first = start / width + 1
        val last = (end - 1) / width + 1
        require(last <= 300)
        val tracks = mutableListOf<MusicTrack>()
        var total: Long? = null
        var more = false
        var summary = row
        for (index in first..last) {
            val detail = fetch(index.toInt(), width)
            require(detail.summary.id == target.id && detail.tracks.size <= width)
            require(total == null || detail.total == null || total == detail.total) { "YouTube Music 歌单已变化，请刷新" }
            total = detail.total ?: total
            if (index == first) summary = detail.summary.copy(id = row.id, artworkUrl = detail.summary.artworkUrl ?: row.artworkUrl)
            else require(summary.isEditable == detail.summary.isEditable)
            val at = (index - 1) * width
            val begin = (start - at).coerceAtLeast(0).toInt()
            val hasFollowing = checkedYouTubePlaylistContinuation(at, width, detail.tracks.size, total, detail.hasMore)
            tracks += detail.tracks.drop(begin).take(size - tracks.size).mapIndexed { offset, track ->
                val id = legacy(track.id)
                track.copy(id = id, artists = track.artists.map { it.copy(id = it.id?.let(::legacy)) },
                    album = track.album?.let { it.copy(id = it.id?.let(::legacy)) },
                    providerMetadata = ProviderTrackMetadata.YouTube(id.value, detail.memberIds?.get(begin + offset)))
            }
            more = hasFollowing || at + detail.tracks.size > end
            if (!hasFollowing) break
        }
        // Keep editable identifiers in native track metadata. Legacy stores use that field, not a bare video ID.
        return MusicPlaylistDetail(summary, tracks, total, more, preservesRepeatedTracks = true)
    }

    fun legacy(id: MusicResourceId): MusicResourceId {
        require(id.sourceId == binding.source && binding.accepts(id.value))
        return MusicResourceId(binding.legacy, id.value)
    }
}
