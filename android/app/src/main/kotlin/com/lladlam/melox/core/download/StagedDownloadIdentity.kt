package com.lladlam.melox.core.download

import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.model.SourceResourceUri
import org.json.JSONArray
import org.json.JSONObject

/** Planning-only. No v1 writer/reader uses these keys. Never use classification as permission to delete. */
internal object StagedDownloadIdentity {
    enum class Role(val wire: String) { Audio("audio"), Lyrics("lyrics"), Partial("partial"), Task("task") }
    data class Key(val source: SourceId, val resource: String, val role: Role) {
        fun encode(): String = "download/v2/" + role.wire + "/" + SourceResourceUri.encode(source, resource)
    }

    fun decode(raw: String): Key? {
        if (!raw.startsWith("download/v2/")) return null
        val rest = raw.removePrefix("download/v2/")
        val role = Role.entries.singleOrNull { it.wire == rest.substringBefore('/') } ?: return null
        val (source, id) = SourceResourceUri.decode(rest.substringAfter('/', "")) ?: return null
        return Key(source, id, role)
    }

    sealed interface Finding {
        data class RecordedLocalAudio(val originalFileName: String) : Finding
        data object NotRecorded : Finding
        data object Ambiguous : Finding
        data object Unverified : Finding
    }

    private val audioName = Regex("[a-f0-9]{64}\\.(mp3|m4a|ogg|audio)")

    // A legacy filename is evidence only from a complete snapshot, never derived from a guessed owner.
    // Derived lyrics/partial files and external URIs need a separate ownership/permission protocol.
    fun inspect(key: Key, index: JSONArray, tasks: JSONArray, complete: Boolean): Finding {
        if (!complete || key.role != Role.Audio || runCatching { key.encode() }.isFailure) return Finding.Unverified
        val wanted = key.source.value to key.resource
        fun alias(id: Pair<String, String>) = id.first + ":" + id.second
        fun identity(row: JSONObject): Pair<String, String>? {
            val s = (row.opt("source") as? String)?.let(SourceId::parse) ?: return null
            val r = row.opt("id") as? String ?: return null
            if (runCatching { SourceResourceUri.encode(s, r) }.isFailure) return null
            return s.value to r
        }
        val paths = mutableListOf<Pair<Pair<String, String>, String>>()
        var targetTasks = 0
        for ((rows, isTask) in listOf(index to false, tasks to true)) {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: return Finding.Unverified
                val id = identity(row) ?: return Finding.Unverified
                if (alias(id) == alias(wanted) && id != wanted) return Finding.Ambiguous
                if (row.has("track") && row.optJSONObject("track")?.let(::identity) != id) return Finding.Unverified
                if (isTask) {
                    if (row.optJSONObject("track") == null) return Finding.Unverified
                    if (id == wanted && ++targetTasks > 1) return Finding.Ambiguous
                } else {
                    val name = row.opt("fileName") as? String ?: return Finding.Unverified
                    if (!audioName.matches(name)) return Finding.Unverified
                    if (id == wanted && row.has("storageUri") && row.opt("storageUri") != "") return Finding.Unverified
                    paths += id to name
                }
            }
        }
        val ours = paths.filter { it.first == wanted }
        if (ours.isEmpty()) return Finding.NotRecorded
        if (ours.size != 1 || paths.count { it.second == ours.single().second } != 1) return Finding.Ambiguous
        return Finding.RecordedLocalAudio(ours.single().second)
    }
}
