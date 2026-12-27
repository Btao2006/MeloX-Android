package com.lladlam.melox.core.provider.local

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import org.json.JSONArray
import org.json.JSONObject
import java.io.StringReader

/** Read-only V2/mutation boundary. Never "repair" a partially readable library. */
internal object StrictLocalIndexRows {
    private val fileKey = Regex("[0-9a-f]{64}")
    private val playlistId = Regex("[a-zA-Z0-9_-]{1,128}")

    fun objectRows(raw: String?, table: String): List<JSONObject> {
        if (raw == null) return emptyList()
        JsonReader(StringReader(raw)).use {
            it.strictness = Strictness.STRICT
            require(it.peek() == JsonToken.BEGIN_ARRAY)
            validate(it, 0)
            require(it.peek() == JsonToken.END_DOCUMENT)
        }
        val array = JSONArray(raw)
        val seen = mutableSetOf<String>()
        return List(array.length()) { index ->
            val row = array.getJSONObject(index)
            fun string(k: String) = row.get(k) as String
            fun optional(k: String) { if (!row.isNull(k)) string(k) }
            fun integer(k: String) { val n = row.get(k); require(n is Int || n is Long) }
            val id = when (table) {
                "tracks" -> {
                    val id = string("fileKey")
                    require(fileKey.matches(id) && string("contentUri").startsWith("content://"))
                    listOf("displayName","title","artist","album").forEach { string(it) }
                    listOf("durationMs","sizeBytes","lastModifiedMs").forEach(::integer)
                    listOf("sourceRootUri","recognizedTitle","recognizedArtist","recognizedAlbum").forEach(::optional)
                    if (!row.isNull("sourceRootUri")) require(string("sourceRootUri").startsWith("content://"))
                    id
                }
                "playlists" -> {
                    val id = string("id"); require(playlistId.matches(id))
                    require(string("name").isNotBlank())
                    val keys = row.getJSONArray("trackKeys")
                    for (i in 0 until keys.length()) require(fileKey.matches(keys.get(i) as String))
                    id
                }
                "roots" -> {
                    val uri = string("uri"); require(uri.startsWith("content://"))
                    integer("flags"); uri
                }
                else -> error("invalid local table")
            }
            require(seen.add(id)) { "duplicate local index identity" }; row
        }
    }

    private fun validate(r: JsonReader, depth: Int) {
        require(depth <= 64)
        when (r.peek()) {
            JsonToken.BEGIN_ARRAY -> { r.beginArray(); while (r.hasNext()) validate(r, depth + 1); r.endArray() }
            JsonToken.BEGIN_OBJECT -> {
                r.beginObject(); val names = mutableSetOf<String>()
                while (r.hasNext()) { require(names.add(r.nextName())); validate(r, depth + 1) }
                r.endObject()
            }
            JsonToken.STRING, JsonToken.NUMBER -> r.nextString()
            JsonToken.BOOLEAN -> r.nextBoolean()
            JsonToken.NULL -> r.nextNull()
            else -> error("invalid local index JSON")
        }
    }
}
