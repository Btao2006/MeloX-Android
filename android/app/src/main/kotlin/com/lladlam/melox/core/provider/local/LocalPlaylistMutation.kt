package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.music.provider.UnifiedFavoritesPlaylistId
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One host-created, user-authorized invocation. Not registered in the V1 bridge.
 * No path, URI, token, file contents, complete member list or repository epoch crosses the bridge. */
internal class LocalPlaylistMutation(
    private val repository: LocalMusicRepository, method: String, original: JSONArray,
    private val active: () -> Boolean, private val visible: (LocalTrackRecord) -> Boolean,
    private val clock: () -> Long = System::nanoTime,
) {
    private val intent = trustedIntent(method, original)
    private val lease = UUID.randomUUID().toString()
    private val generation = UUID.randomUUID().toString()
    private val opened = clock()
    private val boundEpoch = repository.indexRevision()
    private var revision: Long? = null
    private var consumed = false

    @Synchronized fun exchange(request: JSONObject): JSONObject {
        check(!consumed) { "CANCELLED" }
        val phase = request.opt("phase")
        val prepare = phase == "prepare"
        if (!prepare) { check(phase == "commit") { "INVALID_ARGUMENT" }; consumed = true }
        // A commit attempted during cancellation/revocation cannot be replayed after a regrant.
        check(active() && clock() - opened in 0L..30_000_000_000L) { "CANCELLED" }
        require(fields(request) == if (prepare) setOf("phase","intent") else setOf("phase","intent","lease","generation")) { "INVALID_ARGUMENT" }
        check(equal(intent,request.opt("intent"))) { "PERMISSION_DENIED" }
        if (!prepare) check(request.opt("lease") == lease && request.opt("generation") == generation) { "CONFLICT" }
        return repository.transaction {
            val epoch = repository.indexRevision()
            check(epoch == boundEpoch && (if (prepare) revision == null else revision == epoch)) { "CONFLICT" }
            check(active() && clock() - opened in 0L..30_000_000_000L) { "CANCELLED" }
            val raw = repository.rawPlaylistRows()
            // The V1 typed reader intentionally tolerates malformed rows. It cannot authorize edits.
            repository.strictIndexPlaylists()
            repository.strictIndexRoots()
            val indexed = repository.strictIndexTracks()
            val rows = JSONArray(raw)
            val listId = intent.opt("playlistId") as? String
            var where = -1
            val ids = HashSet<String>()
            for (i in 0 until rows.length()) {
                val id = rows.optJSONObject(i)?.opt("id") as? String ?: error("CONFLICT")
                check(ids.add(id)) { "CONFLICT" }
                if (listId == id) where = i
            }
            check(listId == null || where >= 0) { "NOT_FOUND" }
            val row = if (where >= 0) rows.getJSONObject(where) else null
            val keys = row?.let {
                val arr = it.optJSONArray("trackKeys") ?: error("CONFLICT")
                (0 until arr.length()).map { j -> arr.opt(j) as? String ?: error("CONFLICT") }
            }.orEmpty()
            val positions = mutableListOf<Int>()
            val members = if (row != null) LocalPlaylistMembers(LocalPlaylist(listId!!, row.getString("name"), keys)) else null
            val requiredKeys = mutableSetOf<String>()
            for (field in listOf("member","anchor")) intent.optJSONObject(field)?.let { ref ->
                val at = members!!.position(ref.opt("fileKey") as? String ?: (ref.getString("stamp") + ":" + ref.getInt("position")))
                check(at !in positions) { "CONFLICT" }
                positions += at
                requiredKeys += keys[at]
            }
            (intent.opt("fileKey") as? String)?.let(requiredKeys::add)
            val affected = if (requiredKeys.isEmpty()) emptyList() else indexed
                .filter { it.fileKey in requiredKeys }
            fun current() = active() && clock() - opened in 0L..30_000_000_000L &&
                affected.size == requiredKeys.size && affected.map { it.fileKey }.toSet() == requiredKeys && affected.all(visible)
            check(current()) { "PERMISSION_DENIED" }
            val result = JSONObject().put("lease",lease).put("generation",generation)
            if (prepare) {
                revision = epoch
                if (positions.isNotEmpty()) result.put("memberStamp",members!!.stamp).put("memberCount",keys.size).put("positions",JSONArray(positions))
                return@transaction result
            }
            val operation = intent.getString("method")
            val name = intent.opt("name") as? String
            result.put("committed",true).put("method",operation)
            if (listId != null) result.put("playlistId",listId)
            val changed: Boolean = when (operation) {
                "createPlaylist" -> {
                    val id = UUID.randomUUID().toString()
                    check(id !in ids)
                    rows.put(JSONObject().put("id",id).put("name",name).put("trackKeys",JSONArray()))
                    result.put("created",JSONObject().put("id",id).put("name",name).put("count",0)); true
                }
                "renamePlaylist" -> (row!!.getString("name") != name).also { if (it) row.put("name",name) }
                "deletePlaylist" -> { rows.remove(where); true }
                "addTrackToPlaylist" -> {
                    val key = intent.getString("fileKey")
                    (key !in keys).also { if (it) row!!.put("trackKeys",JSONArray(keys + key)) }
                }
                "removePlaylistMember" -> { row!!.getJSONArray("trackKeys").remove(positions.single()); true }
                "movePlaylistMember" -> {
                    val (from,anchor) = positions
                    val to = anchor - (if (from < anchor) 1 else 0) + (if (intent.getBoolean("before")) 0 else 1)
                    (from != to).also { if (it) row!!.put("trackKeys",JSONArray(keys.toMutableList().apply { add(to,removeAt(from)) })) }
                }
                else -> error("UNSUPPORTED_OPERATION")
            }
            check(current()) { "CANCELLED" }
            if (changed) {
                try { repository.commitPlaylistRows(raw,rows.toString()) }
                catch (e: Exception) { throw IllegalStateException("WRITE_OUTCOME_UNKNOWN",e) }
                check(runCatching { current() }.getOrDefault(false)) { "WRITE_OUTCOME_UNKNOWN" }
            }
            result
        }
    }

    companion object {
        private val hash = Regex("[a-f0-9]{64}")
        private fun fields(v: JSONObject) = v.keys().asSequence().toSet()
        private fun equal(a: Any?, b: Any?): Boolean = if (a is JSONObject && b is JSONObject)
            fields(a) == fields(b) && fields(a).all { equal(a.opt(it),b.opt(it)) }
            else a == b
        internal fun trustedIntent(method: String, args: JSONArray): JSONObject {
            val counts = mapOf("createPlaylist" to 1,"renamePlaylist" to 2,"deletePlaylist" to 1,
                "addTrackToPlaylist" to 2,"removePlaylistMember" to 2,"movePlaylistMember" to 4)
            require(counts[method] == args.length()) { "UNSUPPORTED_OPERATION" }
            fun str(i:Int) = args.opt(i) as? String ?: error("INVALID_ARGUMENT")
            fun member(value:String): JSONObject {
                if (hash.matches(value)) return JSONObject().put("fileKey",value)
                val stamp = value.substringBefore(':')
                val pos = value.substringAfter(':',"").toIntOrNull() ?: error("INVALID_ARGUMENT")
                require(pos >= 0 && hash.matches(stamp) && value == "$stamp:$pos") { "INVALID_ARGUMENT" }
                return JSONObject().put("stamp",stamp).put("position",pos)
            }
            return JSONObject().put("method",method).apply {
                if (method != "createPlaylist") put("playlistId",str(if (method == "addTrackToPlaylist") 1 else 0).also {
                    require(it != UnifiedFavoritesPlaylistId && it.matches(Regex("[a-zA-Z0-9_-]{1,128}"))) { "PERMISSION_DENIED" }
                })
                if (method == "createPlaylist" || method == "renamePlaylist") put("name",str(args.length()-1).trim().also {
                    require(it.isNotEmpty() && it.length <= 4096 && it.none { c -> c.code < 32 }) { "INVALID_ARGUMENT" }
                })
                if (method == "addTrackToPlaylist") {
                    val track = args.getJSONObject(0)
                    require(listOf("source","sourceId").all { !track.has(it) || track.opt(it) in setOf("local","org.melox.local","plugin:org.melox.local") })
                    put("fileKey",(track.opt("id") as? String)?.takeIf(hash::matches) ?: error("INVALID_ARGUMENT"))
                }
                if (method in setOf("removePlaylistMember","movePlaylistMember")) put("member",member(str(1)))
                if (method == "movePlaylistMember") put("anchor",member(str(2))).put("before",args.opt(3) as? Boolean ?: error("INVALID_ARGUMENT"))
            }
        }
    }
}
