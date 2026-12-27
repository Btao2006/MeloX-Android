package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricQuality
import com.lladlam.melox.core.lyrics.LyricSyllable
import com.lladlam.melox.core.lyrics.LyricTimingKind
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Maps only versioned MeloX fields. Platform-specific conversion belongs in the script. */
class PluginMusicProvider(val manifest: PluginManifest, private val runtime: PluginInvoker, internal val archiveDigest: String = "") :
    com.lladlam.melox.core.music.provider.PlaylistTransferDestination, MusicProvider, CommunityCapability, RecommendationCapability, LibraryHistoryCapability, SubscriptionStatusCapability, SearchCapability, PlaybackCapability, LyricsCapability, CatalogSearchCapability,
    PlaylistCatalogCapability, AlbumCapability, ArtistCapability, RankingCatalogCapability, HomeFeedCapability,
    UserLibraryCapability, LibraryCollectionCapability, FavoriteStateCapability, FavoriteToggleCapability, AuthenticationCapability, DownloadCapability,
    FallbackPlaybackCapability, PlaylistWriteCapability, PlaylistCreateCapability, PlaylistRenameCapability, PlaylistDeleteCapability, PlaylistRemoveMemberCapability, PlaylistReorderCapability {
    override val sourceId = manifest.sourceId
    override val displayName = manifest.name
    override val offersSavedAlbums get() = PluginCapability.UserLibrary in manifest.capabilities && "savedAlbums" !in manifest.unsupportedLibraryCollections
    override val offersFollowedArtists get() = PluginCapability.UserLibrary in manifest.capabilities && "followedArtists" !in manifest.unsupportedLibraryCollections
    override val capabilities = manifest.capabilities.mapNotNullTo(mutableSetOf()) {
        // A scoped read from a mixed V1 capability is not a playback, file or mutation grant.
        if (manifest.apiVersion == 2 && it in setOf(PluginCapability.LocalMedia, PluginCapability.Favorites, PluginCapability.PlaylistWrite))
            return@mapNotNullTo null
        when (it) {
            PluginCapability.LocalMedia -> MusicCapability.IndexedLocalLibrary
            PluginCapability.UserInterface, PluginCapability.SessionAdapter, PluginCapability.LibraryMutation, PluginCapability.MediaSelection, PluginCapability.LyricLookup, PluginCapability.SupplementalCatalog, PluginCapability.RecognitionRanking, PluginCapability.PrivateMessageRead -> null
            PluginCapability.Search -> MusicCapability.Search
            PluginCapability.Playback -> MusicCapability.Playback
            PluginCapability.Lyrics -> MusicCapability.Lyrics
            PluginCapability.Playlists -> MusicCapability.Playlists
            PluginCapability.PlaylistWrite -> MusicCapability.PlaylistWrite
            PluginCapability.PlaylistCreate -> MusicCapability.PlaylistCreate
            PluginCapability.PlaylistRename -> MusicCapability.PlaylistRename
            PluginCapability.PlaylistDelete -> MusicCapability.PlaylistDelete
            PluginCapability.PlaylistRemoveMember -> MusicCapability.PlaylistRemoveMember
            PluginCapability.PlaylistReorder -> MusicCapability.PlaylistReorder
            PluginCapability.Albums -> MusicCapability.Albums
            PluginCapability.Artists -> MusicCapability.Artists
            PluginCapability.Rankings -> MusicCapability.Rankings
            PluginCapability.HomeFeed -> MusicCapability.HomeRecommendations
            PluginCapability.UserLibrary -> MusicCapability.Library
            PluginCapability.Favorites -> MusicCapability.Favorites
            // The read-only candidate is not exposed by the music UI or generic Favorites permission.
            PluginCapability.FavoriteTracksRead, PluginCapability.CatalogSearch -> null
            PluginCapability.Authentication -> MusicCapability.Authentication
            PluginCapability.Download -> MusicCapability.Download
            PluginCapability.Resolver -> MusicCapability.Resolver
            PluginCapability.LibraryHistory -> MusicCapability.LibraryHistory
            PluginCapability.SubscriptionStatus -> MusicCapability.SubscriptionStatus
            PluginCapability.Community -> MusicCapability.Comments
            PluginCapability.Recommendations -> MusicCapability.DailyRecommendations
        }
    }.apply {
        if (MusicCapability.DailyRecommendations in this) addAll(listOf(MusicCapability.PrivateFm, MusicCapability.HeartMode))
    }
    internal fun localPlayback(id: String) = (runtime as? PluginRuntime)?.localPlayback(id)
    internal fun lanOrigin() = (runtime as? PluginRuntime)?.lanOrigin()
    private val codec = PluginCatalogCodec(manifest, ::lanOrigin)
    internal fun mediaBroker(use: PluginBrokerUse, expectedAccountScope: String? = null, stillCurrent: () -> Boolean = { true }): PluginHttpBroker =
        (runtime as? PluginRuntime)?.mediaBroker(use, expectedAccountScope, stillCurrent)
            ?: error("plugin runtime not available")
    internal fun kugouLibraryScope(): String? = (runtime as? PluginRuntime)?.kugouLibraryScope()
    internal fun downloadResumeScope(): String? = (runtime as? PluginRuntime)?.downloadResumeScope()
    internal fun requestAuthorizationRefresh() { (runtime as? PluginRuntime)?.requestAuthorizationRefresh() }

    override suspend fun authenticationStatus(): MusicAuthenticationState {
        val result = JSONObject(call(PluginCapability.Authentication, "authenticationStatus"))
        return when (result.getString("type")) {
            "notRequired" -> MusicAuthenticationState.NotRequired
            "signedOut" -> MusicAuthenticationState.SignedOut
            "signedIn" -> MusicAuthenticationState.SignedIn(codec.account(result.getJSONObject("account")))
            "expired" -> MusicAuthenticationState.Expired(codec.optionalText(result, "accountId", 4096))
            else -> error("invalid authentication state")
        }
    }

    private suspend fun call(
        capability: PluginCapability,
        method: String,
        vararg args: Any,
        stillCurrent: (() -> Boolean)? = null,
    ): String {
        require(capability in manifest.capabilities && method in capability.methods &&
            (manifest.apiVersion != 1 || method !in manifest.unsupportedLibraryCollections)) { "UNSUPPORTED_OPERATION" }
        val arguments = JSONArray(args.toList())
        val result = if (runtime is PluginRuntime) runtime.invokeGuarded(method, arguments, stillCurrent, capability = capability)
        else {
            check(stillCurrent == null) { "guarded call requires a published runtime" }
            runtime.invoke(method, arguments)
        }
        PluginWireContract.check(method, result)
        require(result.toByteArray(Charsets.UTF_8).size <= PluginIsolatedService.MAX_BYTES) { "plugin result too large" }
        return result
    }
    override suspend fun favoriteTrackIds(guard: (() -> Boolean)?): List<String> {
        val ids = JSONObject(call(PluginCapability.LibraryHistory, "favoriteTrackIds", stillCurrent = guard)).getJSONArray("ids")
        return List(ids.length()) { ids.getString(it) }
    }
    override suspend fun recentTracks(limit: Int, guard: (() -> Boolean)?): List<MusicTrack> {
        require(limit in 1..100)
        val result = JSONObject(call(PluginCapability.LibraryHistory, "recentTracks", limit, stillCurrent = guard))
        return codec.list(result, "items", limit, codec::track)
    }
    override suspend fun subscriptionStatus(guard: (() -> Boolean)?): MusicSubscription {
        val result = JSONObject(call(PluginCapability.SubscriptionStatus, "subscriptionStatus", stillCurrent = guard))
        return MusicSubscription(result.getBoolean("active"), result.getBoolean("premium"), result.getInt("tier"),
            result.getLong("expiresAtSeconds"), result.getBoolean("freeListen"))
    }

    private fun comment(v: JSONObject) = CommunityComment(v.getString("id"), v.getString("user"),
        PluginArtwork.wrap(manifest, codec.optionalText(v, "avatarUrl"), lanOrigin()), v.getString("content"),
        v.getLong("likedCount"), v.getString("timeText"), v.getInt("replyCount"))

    override suspend fun trackComments(id: String, offset: Int, beforeTime: Long, limit: Int, guard: (() -> Boolean)?): CommunityPage {
        require(id.isNotBlank() && offset >= 0 && beforeTime >= 0 && limit in 1..100)
        val v = JSONObject(call(PluginCapability.Community, "trackComments", id, offset, beforeTime, limit, stillCurrent = guard))
        val comments = codec.list(v, "comments", limit, ::comment)
        require(v.getLong("nextOffset") == offset.toLong() + comments.size)
        val hot = codec.list(v, "hotComments", if (offset == 0) 100 else 0, ::comment)
        return CommunityPage(hot, comments, v.getInt("totalCount"), v.getBoolean("hasMore"), v.getInt("nextOffset"), v.getLong("beforeTime"))
    }

    override suspend fun commentReplies(id: String, parent: String, time: Long, limit: Int, guard: (() -> Boolean)?): RepliesPage {
        require(id.isNotBlank() && parent.isNotBlank() && time >= -1 && limit in 1..100)
        val v = JSONObject(call(PluginCapability.Community, "commentReplies", id, parent, time, limit, stillCurrent = guard))
        val owner = v.optJSONObject("owner")?.let(::comment)
        require(owner == null || owner.id == parent)
        require(!v.getBoolean("hasMore") || v.getLong("nextTime") != time)
        return RepliesPage(owner, codec.list(v, "replies", limit, ::comment), v.getInt("totalCount"), v.getBoolean("hasMore"), v.getLong("nextTime"))
    }

    override suspend fun trackWiki(id: String, guard: (() -> Boolean)?): List<TrackWikiSection> {
        require(id.isNotBlank())
        val v = JSONObject(call(PluginCapability.Community, "trackWiki", id, stillCurrent = guard))
        return codec.list(v, "sections", 64) { section ->
            val lines = section.getJSONArray("lines")
            TrackWikiSection(section.getString("title"), List(lines.length()) { lines.getString(it) })
        }
    }

    override suspend fun recommendations(mode: RecommendationMode, seed: String, playlist: String, limit: Int,
        guard: (() -> Boolean)?): List<MusicTrack> {
        require(limit in 1..100 && (mode != RecommendationMode.Heart || (seed.isNotBlank() && playlist.isNotBlank())))
        val v = JSONObject(call(PluginCapability.Recommendations, "recommendations", mode.name.lowercase(), seed, playlist, limit, stillCurrent = guard))
        return codec.list(v, "items", limit, codec::track)
    }

    internal suspend fun supplementalCatalog(method: String, input: JSONObject, guard: () -> Boolean): JSONObject =
        JSONObject(call(PluginCapability.SupplementalCatalog, method, input, stillCurrent = guard))
    internal fun supplementalTrack(track: JSONObject) = codec.track(track)
    internal fun supplementalArtwork(url: String?) = PluginArtwork.wrap(manifest, url, lanOrigin())

    internal suspend fun lyricLookup(title: String, artist: String, guard: () -> Boolean): List<Pair<String, String?>> {
        val items = JSONObject(call(PluginCapability.LyricLookup, "lyricLookup", title, artist, stillCurrent = guard))
            .getJSONArray("items")
        return List(items.length()) { i -> items.getJSONObject(i).let { it.getString("title") to (it.opt("artist") as? String) } }
    }
    internal suspend fun recognitionOrder(rows: List<JSONObject>, guard: () -> Boolean): List<String> {
        val keys = JSONObject(call(PluginCapability.RecognitionRanking, "recognitionOrder", JSONArray(rows), stillCurrent = guard))
            .getJSONArray("keys")
        return List(keys.length()) { keys.getString(it) }
    }
    internal suspend fun mediaOrder(requested: AudioQualityTier, rows: List<JSONObject>, guard: () -> Boolean): List<String> {
        val result = JSONObject(call(PluginCapability.MediaSelection, "mediaOrder", wire(requested.name),
            JSONArray(rows), stillCurrent = guard)).getJSONArray("keys")
        return List(result.length()) { result.getString(it) }
    }
    internal suspend fun privateMessageRead(input: JSONObject, guard: () -> Boolean): JSONObject =
        JSONObject(call(PluginCapability.PrivateMessageRead, "privateMessageRead", input, stillCurrent = guard))

    internal suspend fun libraryMutation(input: JSONObject, guard: () -> Boolean): JSONObject =
        JSONObject(call(PluginCapability.LibraryMutation, "libraryMutation", input, stillCurrent = guard))

    internal suspend fun sessionTracks(rows: List<JSONObject>, guard: () -> Boolean): List<MusicTrack> {
        require(rows.size in 1..100)
        val result = JSONObject(call(PluginCapability.SessionAdapter, "sessionTracks", JSONArray(rows), stillCurrent = guard))
        return codec.list(result, "items", rows.size, codec::track).also { require(it.size == rows.size) }
    }
    internal suspend fun sessionPlaylists(rows: List<JSONObject>, guard: () -> Boolean): List<MusicPlaylistSummary> {
        require(rows.size in 1..100)
        val result = JSONObject(call(PluginCapability.SessionAdapter, "sessionPlaylists", JSONArray(rows), stillCurrent = guard))
        return codec.list(result, "items", rows.size, codec::playlist).also { require(it.size == rows.size) }
    }
    internal suspend fun sessionLyrics(raw: String, guard: () -> Boolean): String =
        JSONObject(call(PluginCapability.SessionAdapter, "sessionLyrics", raw, stillCurrent = guard)).getString("lrc")
    internal suspend fun sessionFavorite(id: String, favorite: Boolean, guard: () -> Boolean): JSONObject {
        val result = JSONObject(call(PluginCapability.SessionAdapter, "sessionFavorite", id, favorite, stillCurrent = guard))
        require(result.getString("id") == id && result.getBoolean("favorite") == favorite)
        return result
    }

    internal suspend fun reviewedAction(entry: String, control: String, date: String, guard: () -> Boolean): JSONObject {
        require(manifest.contributions.any { it.id == entry })
        val request = JSONObject().put("entry", entry).put("control", control).put("date", date)
        return JSONObject(call(PluginCapability.UserInterface, "uiAction", request, stillCurrent = guard))
    }

    private suspend fun catalogPage(
        capability: PluginCapability, method: String, query: String?, page: Int, size: Int,
        stillCurrent: (() -> Boolean)? = null,
    ): JSONObject {
        require(page > 0 && size in 1..100 && (query == null || query.length <= 1024))
        val raw = if (query == null) call(capability, method, page, size, stillCurrent = stillCurrent)
        else call(capability, method, query, page, size, stillCurrent = stillCurrent)
        return JSONObject(raw)
    }

    override suspend fun playlists(page: Int, pageSize: Int) = playlists(page, pageSize, null)
    internal suspend fun playlists(page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?) = codec.page(
        catalogPage(PluginCapability.Playlists, "playlists", null, page, pageSize, stillCurrent), page, pageSize, codec::playlist)
    override suspend fun writablePlaylists(page: Int, pageSize: Int) = writablePlaylists(page, pageSize, null)
    internal suspend fun writablePlaylists(page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?): MusicPage<MusicPlaylistSummary> {
        suspend fun load(guard: (() -> Boolean)?) = codec.page(
            catalogPage(PluginCapability.PlaylistWrite, "writablePlaylists", null, page, pageSize, guard), page, pageSize
        ) { codec.playlist(it).copy(isEditable = true) }
        if (sourceId != ReviewedQQPlaylistWrite.binding.source) return load(stillCurrent)
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val host = runtime as? PluginRuntime ?: error("UNSUPPORTED_OPERATION")
            val scope = checkNotNull(host.qqPlaylistScope()) { "LOGIN_REQUIRED" }
            fun current() = stillCurrent?.invoke() != false && host.qqPlaylistScope() == scope
            val pageModel = load(::current)
            check(current()) { "CANCELLED" }
            pageModel.copy(items = pageModel.items.map { it.copy(playlistWriteScope = ReviewedQQPlaylistWrite.rowScope(scope, it.id.value)) })
        }
    }
    override fun bindDestination(stillSelected: () -> Boolean): com.lladlam.melox.core.music.provider.TransferWriter? {
        if (!supports(MusicCapability.PlaylistCreate) || !supports(MusicCapability.PlaylistWrite)) return null
        val host = runtime as? PluginRuntime ?: return null
        val sameSession = host.transferWriteSession() ?: return null
        // QQ writable membership is attested by a separate listing; a create response alone
        // does not grant an add-member row scope. Never manufacture one here.
        if (sourceId == ReviewedQQPlaylistWrite.binding.source) return null
        val active = { stillSelected() && sameSession() }
        return com.lladlam.melox.core.music.provider.guardedTransferWriter(active,
            { title -> createPlaylist(title, active) },
            { track, destination -> addTrackToPlaylist(track, destination, active) })
    }

    override suspend fun createPlaylist(name: String): MusicPlaylistSummary = createPlaylist(name, null)

    internal suspend fun createPlaylist(name: String, stillCurrent: (() -> Boolean)?): MusicPlaylistSummary {
        require(name.isNotBlank() && name.codePointCount(0, name.length) <= 4096) { "invalid playlist name" }
        val result = JSONObject(call(PluginCapability.PlaylistCreate, "createPlaylist", name, stillCurrent = stillCurrent))
        return codec.playlist(result).copy(isEditable = true)
    }

    override suspend fun movePlaylistMember(playlist: MusicPlaylistSummary, memberId: String, anchorId: String, before: Boolean) =
        movePlaylistMember(playlist, memberId, anchorId, before, null)

    internal suspend fun movePlaylistMember(
        playlist: MusicPlaylistSummary,
        memberId: String,
        anchorId: String,
        before: Boolean,
        stillCurrent: (() -> Boolean)?,
    ) {
        require(playlist.id.sourceId == sourceId && playlist.isEditable == true) { "playlist is not editable for this source" }
        require(playlist.id.value.toByteArray(Charsets.UTF_8).size <= 4096) { "playlist id too large" }
        require(memberId != anchorId && listOf(memberId, anchorId).all {
            it.isNotBlank() && it.toByteArray(Charsets.UTF_8).size <= 4096
        }) { "invalid playlist member or anchor ID" }
        call(PluginCapability.PlaylistReorder, "movePlaylistMember", playlist.id.value, memberId, anchorId, before, stillCurrent = stillCurrent)
    }

    override suspend fun removePlaylistMember(playlist: MusicPlaylistSummary, memberId: String) =
        removePlaylistMember(playlist, memberId, null)

    internal suspend fun removePlaylistMember(playlist: MusicPlaylistSummary, memberId: String, stillCurrent: (() -> Boolean)?) {
        require(playlist.id.sourceId == sourceId && playlist.isEditable == true) { "playlist is not editable for this source" }
        require(playlist.id.value.toByteArray(Charsets.UTF_8).size <= 4096) { "playlist id too large" }
        require(memberId.isNotBlank() && memberId.toByteArray(Charsets.UTF_8).size <= 4096) { "invalid member id" }
        call(PluginCapability.PlaylistRemoveMember, "removePlaylistMember", playlist.id.value, memberId, stillCurrent = stillCurrent)
    }

    override suspend fun deletePlaylist(playlist: MusicPlaylistSummary) = deletePlaylist(playlist, null)

    internal suspend fun deletePlaylist(playlist: MusicPlaylistSummary, stillCurrent: (() -> Boolean)?) {
        require(playlist.id.sourceId == sourceId && playlist.isEditable == true) { "playlist is not editable for this source" }
        require(playlist.id.value.toByteArray(Charsets.UTF_8).size <= 4096) { "playlist id too large" }
        call(PluginCapability.PlaylistDelete, "deletePlaylist", playlist.id.value, stillCurrent = stillCurrent)
    }

    override suspend fun renamePlaylist(playlist: MusicPlaylistSummary, name: String) = renamePlaylist(playlist, name, null)

    internal suspend fun renamePlaylist(playlist: MusicPlaylistSummary, name: String, stillCurrent: (() -> Boolean)?) {
        require(playlist.id.sourceId == sourceId && playlist.isEditable == true) { "playlist is not editable for this source" }
        require(playlist.id.value.toByteArray(Charsets.UTF_8).size <= 4096) { "playlist id too large" }
        require(name.isNotBlank() && name.codePointCount(0, name.length) <= 4096) { "invalid playlist name" }
        call(PluginCapability.PlaylistRename, "renamePlaylist", playlist.id.value, name, stillCurrent = stillCurrent)
    }

    override suspend fun addTrackToPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) =
        addTrackToPlaylist(track, playlist, null)

    internal suspend fun addTrackToPlaylist(
        track: MusicTrack,
        playlist: MusicPlaylistSummary,
        stillCurrent: (() -> Boolean)?,
    ) {
        checkTrack(track)
        require(playlist.id.sourceId == sourceId && playlist.isEditable == true) { "playlist is not writable for this source" }
        require(playlist.id.value.toByteArray(Charsets.UTF_8).size <= 4096 &&
            track.id.value.toByteArray(Charsets.UTF_8).size <= 4096) { "resource id too large" }
        if (sourceId == ReviewedQQPlaylistWrite.binding.source) {
            val host = runtime as? PluginRuntime ?: error("UNSUPPORTED_OPERATION")
            val scope = checkNotNull(playlist.playlistWriteScope) { "NOT_FOUND" }
            val raw = call(PluginCapability.PlaylistWrite, "addTrackToPlaylist", trackJson(track), playlist.id.value,
                stillCurrent = { stillCurrent?.invoke() != false &&
                    host.qqPlaylistScope()?.let { ReviewedQQPlaylistWrite.rowScope(it, playlist.id.value) } == scope })
            check(raw == "null") { "WRITE_OUTCOME_UNKNOWN" }
        } else call(PluginCapability.PlaylistWrite, "addTrackToPlaylist", trackJson(track), playlist.id.value, stillCurrent = stillCurrent)
    }

    // Only the reviewed guest catalog can opt into the search-only bundle.
    internal fun reviewedCatalogSearchCapability(full: PluginCapability, reviewed: Boolean = true): PluginCapability =
        if (reviewed && full !in manifest.capabilities && manifest.authentication == null)
            PluginCapability.CatalogSearch else full

    internal fun supportsReviewedCatalogSearch(full: PluginCapability): Boolean =
        reviewedCatalogSearchCapability(full) in manifest.capabilities

    override suspend fun searchPlaylists(query: String, page: Int, pageSize: Int) = searchPlaylists(query, page, pageSize, null)
    internal suspend fun searchPlaylists(
        query: String, page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?, searchOnly: Boolean = false,
    ) = codec.page(
        catalogPage(reviewedCatalogSearchCapability(PluginCapability.Playlists, searchOnly && stillCurrent != null),
            "searchPlaylists", query, page, pageSize, stillCurrent), page, pageSize, codec::playlist)
    override suspend fun searchAlbums(query: String, page: Int, pageSize: Int) = searchAlbums(query, page, pageSize, null)
    internal suspend fun searchAlbums(
        query: String, page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?, searchOnly: Boolean = false,
    ) = codec.page(
        catalogPage(reviewedCatalogSearchCapability(PluginCapability.Albums, searchOnly && stillCurrent != null),
            "searchAlbums", query, page, pageSize, stillCurrent), page, pageSize, codec::album)
    override suspend fun searchArtists(query: String, page: Int, pageSize: Int) = searchArtists(query, page, pageSize, null)
    internal suspend fun searchArtists(
        query: String, page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?, searchOnly: Boolean = false,
    ) = codec.page(
        catalogPage(reviewedCatalogSearchCapability(PluginCapability.Artists, searchOnly && stillCurrent != null),
            "searchArtists", query, page, pageSize, stillCurrent), page, pageSize, codec::artist)
    override suspend fun rankings(page: Int, pageSize: Int) = rankings(page, pageSize, null)
    internal suspend fun rankings(page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?) = codec.page(
        catalogPage(PluginCapability.Rankings, "rankings", null, page, pageSize, stillCurrent), page, pageSize, codec::ranking)

    /** One guarded invocation yields both ordinary ranking rows and the optional complete projection. */
    internal suspend fun rankingSnapshot(guard: () -> Boolean): RankingSnapshotDecode {
        val raw = call(PluginCapability.Rankings, "rankings", 1, 100, stillCurrent = guard)
        return codec.rankingSnapshot(raw, 1, 100)
    }

    private suspend fun detail(
        capability: PluginCapability, method: String, id: MusicResourceId, page: Int, size: Int,
        stillCurrent: (() -> Boolean)? = null,
    ): JSONObject {
        require(id.sourceId == sourceId && page > 0 && size in 1..100) { "invalid collection request" }
        return JSONObject(call(capability, method, id.value, page, size, stillCurrent = stillCurrent))
    }
    override suspend fun playlistDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int): MusicPlaylistDetail =
        playlistDetail(playlist, page, pageSize, null)

    internal suspend fun playlistDetail(
        playlist: MusicPlaylistSummary, page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?,
    ): MusicPlaylistDetail {
        val scope = playlist.privateLibraryScope
        val value = if (scope != null) {
            require(runtime is PluginRuntime && playlist.id.sourceId == sourceId && PluginCapability.Playlists in manifest.capabilities)
            check(playlist.privateCollectionId == playlist.id.value) { "NOT_FOUND" }
            val raw = runtime.invokeGuarded("playlistDetail", JSONArray().put(playlist.id.value).put(page).put(pageSize), stillCurrent, scope, PluginCapability.Playlists)
            PluginWireContract.check("playlistDetail", raw)
            JSONObject(raw)
        } else detail(PluginCapability.Playlists, "playlistDetail", playlist.id, page, pageSize, stillCurrent)
        val summary = codec.playlist(value.getJSONObject("summary")).copy(privateLibraryScope = scope, privateCollectionId = playlist.privateCollectionId); require(summary.id == playlist.id)
        val tracks = codec.tracks(value.getJSONObject("tracks"), page, pageSize)
        val memberIds = value.optJSONArray("memberIds")?.let { members ->
            List(members.length()) { index -> members.getString(index) }
        }
        return MusicPlaylistDetail(summary, tracks.items, tracks.total, tracks.hasMore, memberIds, preservesRepeatedTracks = true)
    }
    internal suspend fun reviewedLegacyYouTubeDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int,
        current: () -> Boolean): MusicPlaylistDetail {
        val binding = com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeLibrary.binding
        require(runtime is PluginRuntime && sourceId == binding.source && binding.approved(archiveDigest)) { "PERMISSION_DENIED" }
        val value = detail(PluginCapability.Playlists, "playlistDetail", playlist.id, page, pageSize, current)
        val row = value.getJSONObject("summary")
        val summary = codec.playlist(row).copy(isEditable = row.opt("isEditable") == true)
        require(summary.id == playlist.id)
        val tracks = codec.tracks(value.getJSONObject("tracks"), page, pageSize)
        val members = value.optJSONArray("memberIds")?.let { array -> List(array.length()) { array.getString(it) } }
        return MusicPlaylistDetail(summary, tracks.items, tracks.total, tracks.hasMore, members, preservesRepeatedTracks = true)
    }

    override suspend fun albumDetail(album: MusicAlbumSummary, page: Int, pageSize: Int): MusicAlbumDetail =
        albumDetail(album, page, pageSize, null)

    internal suspend fun albumDetail(album: MusicAlbumSummary, page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?): MusicAlbumDetail {
        val value = detail(PluginCapability.Albums, "albumDetail", album.id, page, pageSize, stillCurrent)
        val summary = codec.album(value.getJSONObject("summary")); require(summary.id == album.id)
        val tracks = codec.tracks(value.getJSONObject("tracks"), page, pageSize)
        return MusicAlbumDetail(summary, tracks.items, tracks.total, tracks.hasMore)
    }
    override suspend fun artistDetail(artist: MusicArtistSummary, page: Int, pageSize: Int): MusicArtistDetail =
        artistDetail(artist, page, pageSize, null)

    internal suspend fun artistDetail(artist: MusicArtistSummary, page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?): MusicArtistDetail {
        val value = detail(PluginCapability.Artists, "artistDetail", artist.id, page, pageSize, stillCurrent)
        val summary = codec.artist(value.getJSONObject("summary")); require(summary.id == artist.id)
        val tracks = codec.tracks(value.getJSONObject("tracks"), page, pageSize)
        return MusicArtistDetail(summary, tracks.items, tracks.total, tracks.hasMore)
    }
    override suspend fun rankingTracks(ranking: MusicRankingSummary, page: Int, pageSize: Int): MusicPage<MusicTrack> =
        rankingTracks(ranking, page, pageSize, null)
    internal suspend fun rankingTracks(ranking: MusicRankingSummary, page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?) = codec.tracks(
        detail(PluginCapability.Rankings, "rankingTracks", ranking.id, page, pageSize, stillCurrent), page, pageSize)
    override suspend fun homeFeed(playlistLimit: Int, newSongLimit: Int, rankingLimit: Int): MusicHomeFeed =
        homeFeed(playlistLimit, newSongLimit, rankingLimit, null)

    internal suspend fun homeFeed(
        playlistLimit: Int, newSongLimit: Int, rankingLimit: Int, stillCurrent: (() -> Boolean)?,
    ): MusicHomeFeed {
        require(playlistLimit in 0..100 && newSongLimit in 0..100 && rankingLimit in 0..100)
        val value = JSONObject(call(PluginCapability.HomeFeed, "homeFeed", playlistLimit, newSongLimit, rankingLimit, stillCurrent = stillCurrent))
        return MusicHomeFeed(codec.list(value, "recommendedPlaylists", playlistLimit, codec::playlist),
            codec.list(value, "newSongs", newSongLimit, codec::track), codec.list(value, "rankings", rankingLimit, codec::ranking))
    }
    override suspend fun accountSummary(): MusicAccountSummary? = accountSummary(null)

    internal suspend fun accountSummary(stillCurrent: (() -> Boolean)?): MusicAccountSummary? {
        val json = call(PluginCapability.UserLibrary, "accountSummary", stillCurrent = stillCurrent)
        return if (json == "null") null else codec.account(JSONObject(json))
    }
    override suspend fun userPlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        userPlaylists(page, pageSize, null)

    internal suspend fun userPlaylists(page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?): MusicPage<MusicPlaylistSummary> {
        suspend fun decode(guard: (() -> Boolean)?) = codec.page(
            catalogPage(PluginCapability.UserLibrary, "userPlaylists", null, page, pageSize, guard), page, pageSize, codec::playlist)
        if ((runtime as? PluginRuntime)?.usesKugouPrivateLibrary() != true) return decode(stillCurrent)
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val scope = checkNotNull(kugouLibraryScope()) { "LOGIN_REQUIRED" }
            fun pinned() = stillCurrent?.invoke() != false && scope == kugouLibraryScope()
            val decoded = codec.page(catalogPage(PluginCapability.UserLibrary, "userPlaylists", null, page, pageSize, ::pinned), page, pageSize) { json ->
                val row = codec.playlist(json)
                val globalId = (json.opt("privateCollectionId") as? String)?.takeIf { it == row.id.value && it.matches(Regex("[A-Za-z0-9_-]{1,128}")) }
                row.copy(privateLibraryScope = scope, privateCollectionId = globalId)
            }
            check(pinned()) { "CANCELLED" }
            decoded
        }
    }
    internal suspend fun reviewedLegacyYouTubePlaylists(page: Int, pageSize: Int, current: () -> Boolean): MusicPage<MusicPlaylistSummary> {
        val binding = com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeLibrary.binding
        require(runtime is PluginRuntime && sourceId == binding.source && binding.approved(archiveDigest)) { "PERMISSION_DENIED" }
        return codec.page(catalogPage(PluginCapability.UserLibrary, "userPlaylists", null, page, pageSize, current), page, pageSize) {
            codec.playlist(it).copy(isEditable = it.opt("isEditable") == true)
        }
    }
    override suspend fun savedAlbums(page: Int, pageSize: Int) = savedAlbums(page, pageSize, null)
    internal suspend fun savedAlbums(page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?) = codec.page(
        catalogPage(PluginCapability.UserLibrary, "savedAlbums", null, page, pageSize, stillCurrent), page, pageSize, codec::album)
    override suspend fun followedArtists(page: Int, pageSize: Int) = followedArtists(page, pageSize, null)
    internal suspend fun followedArtists(page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?) = codec.page(
        catalogPage(PluginCapability.UserLibrary, "followedArtists", null, page, pageSize, stillCurrent), page, pageSize, codec::artist)
    /** Dormant until a reviewed caller supplies its pinned library/account predicate. */
    internal suspend fun favoriteTrackSnapshot(stillCurrent: () -> Boolean): List<MusicTrack> {
        require(PluginCapability.FavoriteTracksRead in manifest.capabilities) { "UNSUPPORTED_OPERATION" }
        return collectPluginFavoriteTracks(sourceId, stillCurrent) { page, size ->
            val value = JSONObject(call(PluginCapability.FavoriteTracksRead, "favoriteTracksPage", page, size,
                stillCurrent = stillCurrent))
            codec.tracks(value, page, size)
        }
    }

    override suspend fun toggleFavorite(track: MusicTrack): Boolean {
        val guard = bindFavoriteInteraction()
        val target = !isFavorite(track, guard)
        setFavorite(track, target, guard)
        return target
    }

    /** Retain the same guard between a dialog read and its later write. */
    internal suspend fun bindFavoriteInteraction(): (() -> Boolean)? {
        if (sourceId != ReviewedQQPlaylistWrite.binding.source) return null
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val host = runtime as? PluginRuntime ?: error("UNSUPPORTED_OPERATION")
            val scope = checkNotNull(host.qqPlaylistScope("isFavorite")) { "LOGIN_REQUIRED" }
            val active: () -> Boolean = {
                host.qqPlaylistScope("isFavorite") == scope && host.qqPlaylistScope("setFavorite") == scope
            }
            active
        }
    }

    override suspend fun isFavorite(track: MusicTrack): Boolean = isFavorite(track, null)

    internal suspend fun isFavorite(track: MusicTrack, stillCurrent: (() -> Boolean)?): Boolean {
        checkTrack(track)
        return when (call(PluginCapability.Favorites, "isFavorite", trackJson(track), stillCurrent = stillCurrent)) {
            "true" -> true; "false" -> false; else -> error("favorite state must be a boolean")
        }
    }
    override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) = setFavorite(track, favorite, null)

    internal suspend fun setFavorite(track: MusicTrack, favorite: Boolean, stillCurrent: (() -> Boolean)?) {
        checkTrack(track)
        val result = call(PluginCapability.Favorites, "setFavorite", trackJson(track), favorite, stillCurrent = stillCurrent)
        require(result == "null") { "write must resolve without a value" }
    }

    override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> =
        searchSongs(query, page, pageSize, null)

    internal suspend fun searchSongs(query: String, page: Int, pageSize: Int, stillCurrent: (() -> Boolean)?): MusicPage<MusicTrack> {
        require(PluginCapability.Search in manifest.capabilities) { "UNSUPPORTED_OPERATION" }
        require(query.length <= 1024 && page > 0 && pageSize in 1..100)
        return codec.tracks(JSONObject(call(PluginCapability.Search, "search", query, page, pageSize, stillCurrent = stillCurrent)), page, pageSize)
    }

    override suspend fun resolvePlayback(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution =
        resolvePlayback(track, quality, null)

    internal suspend fun resolvePlayback(track: MusicTrack, quality: AudioQualityTier, stillCurrent: (() -> Boolean)?): PlaybackResolution =
        resolveAudio(PluginCapability.Playback, "resolvePlayback", track, quality, stillCurrent = stillCurrent)

    override suspend fun resolveDownload(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution =
        resolveDownload(track, quality, null)

    internal suspend fun resolveDownload(track: MusicTrack, quality: AudioQualityTier, stillCurrent: (() -> Boolean)?) =
        resolveAudio(PluginCapability.Download, "resolveDownload", track, quality, stillCurrent = stillCurrent)

    /**
     * Resolver plugins receive metadata from another source. Their audio URL is
     * not restricted to [PluginManifest.networkDomains] because third-party
     * resolvers commonly return short-lived HTTP CDN links; it must still be a
     * progressive HTTP(S) URL with no DRM and no host credential injection.
     */
    override suspend fun resolveFallback(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution =
        resolveAudio(PluginCapability.Resolver, "resolveFallback", track, quality,
            allowForeignTrack = true, allowExternalMedia = true)

    private suspend fun resolveAudio(
        capability: PluginCapability,
        method: String,
        track: MusicTrack,
        quality: AudioQualityTier,
        allowForeignTrack: Boolean = false,
        allowExternalMedia: Boolean = false,
        stillCurrent: (() -> Boolean)? = null,
    ): PlaybackResolution {
        if (!allowForeignTrack) checkTrack(track)
        val host = runtime as? PluginRuntime
        val mediaCurrent = host?.captureNativeMediaSession(method)
        val bilibili = host?.captureBilibiliMedia(method, track)
        val netease = host?.captureNeteaseMedia(method)
        val spotify = host?.captureSpotifyMedia(method, stillCurrent)
        val input = trackJson(track).apply {
            bilibili?.let { put("bilibiliMediaTarget", it.target.json()) }
            netease?.maxQuality?.let { put("neteaseMaxQuality", it) }
            if (spotify != null) put("spotifyNativeMediaAvailable", true)
        }
        val accountBoundMedia = bilibili != null || netease != null || spotify != null
        val current: (() -> Boolean)? = if (accountBoundMedia) ({
            bilibili?.current?.invoke() != false && netease?.current?.invoke() != false && spotify?.current?.invoke() != false &&
                stillCurrent?.invoke() != false
        }) else stillCurrent
        val result = JSONObject(call(capability, method, input, wire(quality.name), stillCurrent = current))
        require(result.opt("type") is String) { "resolution type must be a string" }
        if (sourceId == ReviewedSpotifyMedia.binding.source && method in setOf("resolvePlayback", "resolveDownload")) {
            require(result.opt("type") !in setOf("playable", "preview", "localTrack")) { "PERMISSION_DENIED" }
        }
        return when (result.getString("type")) {
            "nativeAccountMedia" -> {
                if (sourceId == ReviewedSpotifyMedia.binding.source) {
                    ReviewedSpotifyMedia.checkReference(track, result, method)
                    check(host != null && spotify != null && spotify.current()) { "PERMISSION_DENIED" }
                    return host.spotifyMedia(track, quality, spotify)
                }
                ReviewedKugouMedia.checkReference(track, result, method)
                check(host != null && mediaCurrent != null) { "PERMISSION_DENIED" }
                check(mediaCurrent()) { "CANCELLED" }
                host.nativeAccountMedia(track, quality, method == "resolveDownload") {
                    mediaCurrent() && stillCurrent?.invoke() != false
                }
            }
            "localTrack" -> {
                require(method == "resolvePlayback" && PluginCapability.LocalMedia in manifest.capabilities &&
                    result.getString("id") == track.id.value) { "PERMISSION_DENIED" }
                val lease = host?.localPlaybackLease(track.id.value) ?: return PlaybackResolution.Unavailable("本地歌曲已移除或无法读取")
                PlaybackResolution.Playable(lease.first.toString(), requestedQuality = quality, nativeMediaCurrent = lease.second)
            }
            "playable" -> {
                val url = result.getString("url")
                val hasCredentialRef = result.has("credential")
                validateMediaUrl(url, allowExternalMedia, allowMediaSuffix = !hasCredentialRef)
                val rawHeaders = result.optJSONObject("headers")
                require(!result.has("headers") || rawHeaders != null) { "media headers must be an object" }
                require(rawHeaders == null || rawHeaders.length() <= 32) { "too many media headers" }
                val headers = buildMap {
                    rawHeaders?.keys()?.forEach { key ->
                        require(key.matches(Regex("[A-Za-z0-9-]{1,80}")) && key.lowercase(java.util.Locale.ROOT) !in setOf(
                            "host", "connection", "content-length", "transfer-encoding", "proxy-authorization", "proxy-connection", "upgrade", "cookie"
                        )) { "forbidden media header" }
                        require(rawHeaders.opt(key) is String) { "media header must be a string" }
                        val value = rawHeaders.getString(key)
                        require(value.length <= 4096 && '\r' !in value && '\n' !in value) { "invalid media header" }
                        put(key, value)
                    }
                }
                val expires = optionalNumber(result, "expiresAtEpochMs", 9_007_199_254_740_991L)
                require(expires == null || expires > System.currentTimeMillis()) { "expired playback URL" }
                val format = if (result.has("format")) { require(result.opt("format") is String); result.getString("format").also { require(it.length <= 64) } } else null
                PluginMediaFormats.check(url, format, result.has("drm") || result.has("licenseUrl"))
                val actual = result.optString("actualQuality").takeIf { it.isNotEmpty() }?.let { value ->
                    AudioQualityTier.entries.firstOrNull { wire(it.name) == value } ?: error("invalid quality")
                }
                if (netease != null) {
                    val limit = if (netease.maxQuality == "high") minOf(quality, AudioQualityTier.High) else quality
                    require(actual == null && method != "resolveDownload" || actual != null && actual <= limit) { "INVALID_ARGUMENT" }
                    if (method == "resolveDownload") require(format != null) { "INVALID_ARGUMENT" }
                    require(!hasCredentialRef) { "PERMISSION_DENIED" }
                }
                PlaybackResolution.Playable(url, headers, quality, actualQuality = actual,
                    bitrate = optionalNumber(result, "bitrate", Int.MAX_VALUE.toLong())?.toInt(),
                    format = format, expiresAtEpochMs = expires, credentialReference = if (result.has("credential")) {
                        require(!allowExternalMedia) { "resolver media cannot use host credentials" }
                        require(result.opt("credential") == "active" && (manifest.usesLan || manifest.authentication?.type in setOf("apiToken", "oauth2Pkce", "session"))) { "invalid media credential reference" }
                        "active"
                    } else null, nativeMediaCurrent = if (accountBoundMedia) current else null)
            }
            "preview" -> {
                val url = result.getString("url"); validateMediaUrl(url, allowExternalMedia)
                PluginMediaFormats.check(url, drm = result.has("drm") || result.has("licenseUrl"))
                PlaybackResolution.Preview(url, optionalNumber(result, "durationMs", 86_400_000),
                    nativeMediaCurrent = if (accountBoundMedia) current else null)
            }
            "loginRequired" -> PlaybackResolution.LoginRequired
            "subscriptionRequired" -> PlaybackResolution.SubscriptionRequired
            "regionRestricted" -> PlaybackResolution.RegionRestricted
            "copyrightRestricted" -> PlaybackResolution.CopyrightRestricted
            "unavailable" -> PlaybackResolution.Unavailable(result.optString("reason").take(512))
            else -> error("invalid playback resolution")
        }
    }

    override suspend fun lyrics(track: MusicTrack): LyricsDocument = lyrics(track, null)

    internal suspend fun lyrics(track: MusicTrack, stillCurrent: (() -> Boolean)?): LyricsDocument {
        require(PluginCapability.Lyrics in manifest.capabilities) { "UNSUPPORTED_OPERATION" }
        checkTrack(track)
        val result = JSONObject(call(PluginCapability.Lyrics, "lyrics", trackJson(track), stillCurrent = stillCurrent))
        require(!result.has("isUnsynchronized") || result.opt("isUnsynchronized") is Boolean)
        val lines = result.getJSONArray("lines")
        require(lines.length() <= 2000) { "too many lyric lines" }
        val unsynchronized = result.optBoolean("isUnsynchronized", false)
        var previous = -1L
        var syllableCount = 0
        val mapped = (0 until lines.length()).map { index ->
            val line = lines.getJSONObject(index)
            val time = requireNotNull(optionalNumber(line, "timeMs", 86_400_000, minimum = 0))
            require(time in 0..86_400_000 && time >= previous) { "invalid lyric timing" }
            previous = time
            fun lyricText(key: String, owner: JSONObject = line): String? {
                if (!owner.has(key)) return null
                require(owner.opt(key) is String) { "lyric text must be a string" }
                return owner.getString(key).also { require(it.codePointCount(0, it.length) <= 4096) { "lyric text too long" } }
            }
            val text = requireNotNull(lyricText("text"))
            val duration = optionalNumber(line, "durationMs", 86_400_000, minimum = 0)
            val timing = line.optJSONArray("syllables")
            require(!line.has("syllables") || timing != null) { "syllables must be an array" }
            val count = timing?.length() ?: 0
            syllableCount += count
            require(count <= 512 && syllableCount <= 8000 && (!unsynchronized || count == 0)) { "invalid syllable count" }
            var previousStart = time
            val syllables = List(count) { syllableIndex ->
                val word = requireNotNull(timing).getJSONObject(syllableIndex)
                val start = requireNotNull(optionalNumber(word, "startTimeMs", 86_400_000, minimum = previousStart))
                val end = requireNotNull(optionalNumber(word, "endTimeMs", 86_400_000, minimum = start + 1))
                require(duration == null || end <= time + duration) { "syllable exceeds line duration" }
                previousStart = start
                LyricSyllable(requireNotNull(lyricText("text", word)), start, end)
            }
            LyricLine(timeMs = time, text = text, durationMs = duration, syllables = syllables,
                timingKind = if (syllables.isEmpty()) LyricTimingKind.LineSynchronized else LyricTimingKind.Precise,
                translation = lyricText("translation")?.takeIf { it.isNotEmpty() },
                romanization = lyricText("romanization")?.takeIf { it.isNotEmpty() })
        }
        return LyricsDocument(mapped,
            quality = if (syllableCount == 0) LyricQuality.LineSynchronized else LyricQuality.WordSynchronized,
            pseudoTimingAllowed = false, isUnsynchronized = unsynchronized)
    }

    private fun checkTrack(track: MusicTrack) { require(track.id.sourceId == sourceId) { "track belongs to another source" } }
    private fun validateMediaUrl(url: String, allowExternalMedia: Boolean, allowMediaSuffix: Boolean = true) {
        PluginResultValidator.validateUrlSyntax(url)
        val uri = java.net.URI(url)
        if (allowExternalMedia) {
            require(uri.scheme in setOf("http", "https") && uri.port in setOf(-1, 80, 443)) { "resolver media URL is not playable" }
        } else if (manifest.usesLan) {
            require(PluginLan.matches(lanOrigin(), url.toHttpUrl())) { "media permission denied" }
        } else {
            val host = uri.host.orEmpty()
            val allowedHost = if (allowMediaSuffix) {
                PluginPublicDns.matches(host, manifest.networkDomains, manifest.mediaDomainSuffixes)
            } else {
                host in manifest.networkDomains
            }
            require(uri.scheme == "https" && allowedHost && uri.port in setOf(-1, 443)) { "media permission denied" }
        }
    }
    private fun trackJson(track: MusicTrack) = JSONObject().put("id", track.id.value).put("title", track.title)
        .put("source", track.id.sourceId.value)
        .put("artists", JSONArray(track.artists.map { artist -> JSONObject().put("name", artist.name).apply {
            artist.id?.takeIf { it.sourceId == sourceId }?.let { put("id", it.value) }
        } }))
        .apply {
            track.durationMs?.let { put("durationMs", it) }
            track.album?.let { album -> put("album", JSONObject().put("name", album.name).apply {
                album.id?.takeIf { it.sourceId == sourceId }?.let { put("id", it.value) }
            }) }
            put("availability", wire(track.availability.name))
            track.bestQuality?.let { put("bestQuality", wire(it.name)) }
            track.bestBitrate?.let { put("bestBitrate", it) }
            if (track.id.sourceId == sourceId) track.albumTrackId?.let { put("albumTrackId", it) }
            track.isrc?.takeIf(TrackIsrc::isValid)?.let { put("isrc", it) }
        }
    private fun wire(value: String) = value.replaceFirstChar { it.lowercaseChar() }
    private fun optionalNumber(value: JSONObject, key: String, maximum: Long, minimum: Long = 1): Long? {
        if (!value.has(key)) return null
        require(value.opt(key) is Number) { "$key must be a number" }
        val number = value.getDouble(key)
        require(number.isFinite() && number == kotlin.math.floor(number) && number >= minimum && number <= maximum) { "invalid $key" }
        return number.toLong()
    }
}
