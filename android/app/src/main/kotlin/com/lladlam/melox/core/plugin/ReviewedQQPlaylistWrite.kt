package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.lladlam.melox.core.network.MeloXHttpClient
import com.lladlam.melox.core.provider.qqmusic.LegacyQQFavorite
import com.lladlam.melox.core.provider.qqmusic.QQMusicFavoriteClient
import com.lladlam.melox.core.provider.qqmusic.QQMusicPlaylistWriteBoundary
import com.lladlam.melox.core.provider.qqmusic.QQMusicSession
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Plugin may return only the original song and playlist IDs. The account-local directory never enters JS. */
internal object ReviewedQQPlaylistWrite {
    val binding = Binding(MusicSource.QQMusic, "org.melox.qqmusic", Regex("[1-9][0-9]{0,18}"),
        ReviewedMigrationPackages.approved(MusicSource.QQMusic), "legacy_playlist_append")
    val removal = Binding(MusicSource.QQMusic, "org.melox.qqmusic", Regex("[1-9][0-9]{0,18}"),
        ReviewedMigrationPackages.qqOrdinaryPlaylistRemoval, "legacy_playlist_remove")
    private val favorites = setOf("isFavorite", "setFavorite")
    private val members = setOf("playlistDetail", "removePlaylistMember")
    val methods = setOf("writablePlaylists", "addTrackToPlaylist", "removePlaylistMember") + favorites
    fun gate(method: String) = when (method) {
        in members -> removal
        in favorites -> LegacyQQFavorite.binding
        else -> binding
    }
    fun requiresLinkedAccount(method: String) = method in members
    fun requiresIntent(method: String) = method in setOf("setFavorite", "addTrackToPlaylist", "removePlaylistMember")

    fun trusted(manifest: PluginManifest, archive: String, method: String): Boolean {
        val capability = when (method) {
            in members -> PluginCapability.PlaylistRemoveMember
            in favorites -> PluginCapability.Favorites
            in methods -> PluginCapability.PlaylistWrite
            else -> return false
        }
        return capability in manifest.capabilities && (method != "playlistDetail" || PluginCapability.Playlists in manifest.capabilities) &&
            (method !in members || removal.isTrusted(archive)) && manifest.authentication?.let { LegacyAccountLink.approved(manifest.sourceId, archive, it) == MusicSource.QQMusic } == true
    }

    fun rowScope(accountScope: String, id: String): String = PluginPackageTrust.sha256("$accountScope\n$id".toByteArray())

    internal fun target(source: String, args: JSONArray, intent: JSONObject): Pair<String, String> {
        require(args.length() == 2 && intent.length() == 2) { "INVALID_ARGUMENT" }
        val track = args.getJSONObject(0)
        val mid = track.opt("id") as? String ?: error("INVALID_ARGUMENT")
        val playlist = args.opt(1) as? String ?: error("INVALID_ARGUMENT")
        require(track.opt("source") == source && QQMusicPlaylistWriteBoundary.acceptsTrack(mid) &&
            QQMusicPlaylistWriteBoundary.acceptsPlaylist(playlist) && intent.opt("id") == playlist && intent.opt("song") == mid) { "INVALID_ARGUMENT" }
        return playlist to mid
    }

    internal fun memberTarget(args: JSONArray, intent: JSONObject): Pair<String, String> {
        require(args.length() == 2 && intent.length() == 2) { "INVALID_ARGUMENT" }
        val id = args.opt(0) as? String ?: error("INVALID_ARGUMENT")
        val member = args.opt(1) as? String ?: error("INVALID_ARGUMENT")
        require(QQMusicPlaylistWriteBoundary.acceptsPlaylist(id) && QQMusicPlaylistWriteBoundary.acceptsMember(member) &&
            intent.opt("id") == id && intent.opt("member") == member) { "INVALID_ARGUMENT" }
        return id to member
    }

    // The isolate may decline the proof; it must not pair it with other tracks or invent editability.
    internal fun verifyDetail(raw: String, proof: JSONObject?, args: JSONArray): String {
        val result = JSONObject(raw)
        val summary = result.getJSONObject("summary")
        val claimed = result.optJSONArray("memberIds")
        val tracks = result.getJSONObject("tracks")
        val items = tracks.getJSONArray("items")
        val rows = proof?.getJSONArray("rows")
        val verified = rows != null && rows.length() > 0 && claimed != null &&
            summary.opt("id") == args.opt(0) && tracks.opt("page") == args.opt(1) && tracks.opt("pageSize") == args.opt(2) &&
            tracks.opt("total") == proof?.opt("total") && tracks.opt("hasMore") == proof?.opt("hasMore") &&
            rows.length() == items.length() && rows.length() == claimed.length() && (0 until rows.length()).all { index ->
                val row = rows.getJSONObject(index)
                row.getString("mid") == items.getJSONObject(index).opt("id") && row.getString("member") == claimed.opt(index)
            }
        summary.put("isEditable", verified)
        if (!verified) result.remove("memberIds")
        return result.toString()
    }

    internal fun favoriteTarget(source: String, method: String, args: JSONArray, intent: JSONObject?): Pair<String, Boolean?> {
        val write = method == "setFavorite"
        require(method in favorites && args.length() == (if (write) 2 else 1)) { "INVALID_ARGUMENT" }
        val track = args.getJSONObject(0)
        val mid = track.opt("id") as? String ?: error("INVALID_ARGUMENT")
        require(track.opt("source") == source && QQMusicPlaylistWriteBoundary.acceptsTrack(mid)) { "INVALID_ARGUMENT" }
        if (!write) {
            require(intent == null) { "INVALID_ARGUMENT" }
            return mid to null
        }
        val value = args.opt(1) as? Boolean ?: error("INVALID_ARGUMENT")
        require(intent != null && intent.length() == 2 && intent.opt("song") == mid && intent.opt("favorite") == value) { "INVALID_ARGUMENT" }
        return mid to value
    }

    suspend fun serve(manifest: PluginManifest, archive: String, method: String, args: JSONArray, intent: JSONObject?,
        lease: PluginAccountVault.Lease, scope: String, current: () -> Boolean): Any = withContext(Dispatchers.IO) {
        val selectedGate = gate(method)
        require(trusted(manifest, archive, method) && selectedGate.approved(archive) && lease.source == manifest.sourceId &&
            lease.policy == manifest.authentication && (!requiresLinkedAccount(method) || lease.linkedFingerprint != null) &&
            LegacyAccountLink.validFields(lease.source, lease.fields)) { "PERMISSION_DENIED" }
        val uin = lease.fields.getValue("uin")
        val key = lease.fields.getValue("qm_keyst")
        val session = QQMusicSession("uin=$uin; qqmusic_uin=$uin; qm_keyst=$key", uin, key)
        fun active() = current() && selectedGate.approved(archive) && lease.current() &&
            lease.expiresAt?.let { it > System.currentTimeMillis() } != false
        check(active()) { "CANCELLED" }
        // This host client has no Context and cannot re-enter an offline plugin while holding the isolate gate.
        val client = QQMusicFavoriteClient({ session }, MeloXHttpClient.shared)
        val result = when (method) {
            "writablePlaylists" -> {
                require(intent == null && args.length() == 2) { "INVALID_ARGUMENT" }
                val page = (args.opt(0) as? Int)?.takeIf { it > 0 } ?: error("INVALID_ARGUMENT")
                val size = (args.opt(1) as? Int)?.takeIf { it in 1..100 } ?: error("INVALID_ARGUMENT")
                val rows = client.ownedDirectories(session, ::active)
                val offset = ((page - 1L) * size).coerceAtMost(rows.size.toLong()).toInt()
                val items = rows.drop(offset).take(size).map { row ->
                    JSONObject().put("id", row.directory.publicId).put("title", row.title)
                        .put("trackCount", row.count).put("isEditable", true)
                }
                JSONObject().put("page", page).put("pageSize", size).put("total", rows.size)
                    .put("hasMore", offset + items.size < rows.size).put("items", JSONArray(items))
            }
            "addTrackToPlaylist" -> {
                val (playlist, mid) = target(manifest.sourceId.value, args, requireNotNull(intent))
                client.appendToOwnedDirectory(session, playlist, mid, ::active)
                JSONObject.NULL
            }
            "playlistDetail" -> {
                require(intent == null && args.length() == 3) { "INVALID_ARGUMENT" }
                val id = (args.opt(0) as? String)?.takeIf(QQMusicPlaylistWriteBoundary::acceptsPlaylist) ?: error("INVALID_ARGUMENT")
                val page = (args.opt(1) as? Int)?.takeIf { it > 0 } ?: error("INVALID_ARGUMENT")
                val size = (args.opt(2) as? Int)?.takeIf { it in 1..100 } ?: error("INVALID_ARGUMENT")
                val width = minOf(size, 30)
                val start = (page - 1L) * width
                val snapshot = if (start < QQMusicPlaylistWriteBoundary.MAX_MEMBERS) client.ownedMembers(session, id, ::active) else null
                val tokens = snapshot?.tokens(scope)
                if (snapshot == null || tokens == null || start >= snapshot.rows.size) JSONObject.NULL else {
                    val end = minOf(start.toInt() + width, snapshot.rows.size)
                    val rows = (start.toInt() until end).map { index ->
                        JSONObject().put("mid", snapshot.rows[index].mid).put("member", tokens[index])
                    }
                    JSONObject().put("total", snapshot.rows.size).put("hasMore", end < snapshot.rows.size).put("rows", JSONArray(rows))
                }
            }
            "removePlaylistMember" -> {
                val (playlist, member) = memberTarget(args, requireNotNull(intent))
                client.removeOwnedMember(session, playlist, member, scope, ::active)
                JSONObject.NULL
            }
            "isFavorite", "setFavorite" -> {
                val (mid, favorite) = favoriteTarget(manifest.sourceId.value, method, args, intent)
                if (favorite == null) client.isFavoriteStrict(session, mid, ::active) else {
                    client.setFavoriteStrict(session, mid, favorite, ::active)
                    JSONObject.NULL
                }
            }
            else -> error("PERMISSION_DENIED")
        }
        check(active()) { "CANCELLED" }
        result
    }
}
