package com.lladlam.melox.ui.player

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lladlam.melox.core.provider.bilibili.BilibiliMv
import com.lladlam.melox.core.provider.bilibili.BilibiliSessionStore
import com.lladlam.melox.core.provider.bilibili.MvChoice
import com.lladlam.melox.playback.PlaybackTrackIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONArray
import org.json.JSONObject

internal fun mvTrackKey(mediaId: String, account: String): String? {
    val track = PlaybackTrackIdentity.decode(mediaId) ?: return null
    return "$account\u0000${track.sourceId.value}\u0000${track.value}".encodeUtf8().sha256().hex()
}

// Only identity and picker labels are durable. No MediaItem, CDN URL, cookie or decoder.
internal data class SavedVideo(
    val selected: MvChoice, val manual: Boolean, val still: Boolean, val alternatives: List<MvChoice>,
) {
    fun encode(): String {
        val items = JSONArray()
        (listOf(selected) + alternatives).distinctBy { it.bvid }.take(11).forEach {
            items.put(JSONObject().put("bv", it.bvid).put("cid", it.cid).put("ms", it.length)
                .put("title", it.title.take(180)).put("author", it.author.take(80)))
        }
        return JSONObject().put("manual", manual).put("still", still).put("items", items).toString()
    }

    companion object {
        private val bv = Regex("BV[A-Za-z0-9]{10}")
        fun decode(text: String?): SavedVideo? {
            if (text == null || text.length > 32_768) return null
            return runCatching {
                val json = JSONObject(text)
                val items = json.getJSONArray("items")
                require(items.length() in 1..11)
                val choices = List(items.length()) { index ->
                    val item = items.getJSONObject(index)
                    val id = item.getString("bv")
                    val cid = item.getLong("cid")
                    val length = item.getLong("ms")
                    require(bv.matches(id) && cid >= 0 && length >= 0)
                    MvChoice(id, cid, item.getString("title"), item.getString("author"), length, null)
                }
                SavedVideo(choices.first(), json.getBoolean("manual"), json.getBoolean("still"), choices.drop(1))
            }.getOrNull()
        }
    }
}

private class VideoHistory(val prefs: SharedPreferences, val key: String, val revision: Long) {
    val saved = SavedVideo.decode(runCatching { prefs.getString(key, null) }.getOrNull())
    private val memoryKey = "$key:$revision"
    fun save(value: SavedVideo) {
        val encoded = value.encode()
        if (runCatching { prefs.getString(key, null) }.getOrNull() != encoded) {
            // Preferences were loaded on IO. apply publishes immediately and writes asynchronously,
            // even if the user closes the player or skips the track on this very frame.
            prefs.edit().putString(key, encoded).apply()
        }
    }

    // Main-thread only. A song change can discard a session, but not a still-valid playurl.
    fun remember(source: BilibiliMv?) {
        if (source == null) recent.remove(memoryKey) else recent[memoryKey] = source
    }
    fun recall(choice: MvChoice): BilibiliMv? = recent[memoryKey]?.takeIf {
        it.bvid == choice.bvid && it.cid == choice.cid && it.reusable(System.currentTimeMillis())
    }

    companion object {
        private val recent = object : LinkedHashMap<String, BilibiliMv>(16, .75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BilibiliMv>?) = size > 16
        }
    }
}

internal enum class VideoMenuAction { Play, Change }

// Owned by the track, not the temporary artwork composition. Only the live surface
// belongs to the foreground cover page; stopping it must not discard the selection.
internal class CoverVideoSession {
    var selected by mutableStateOf<MvChoice?>(null)
        private set
    var manual = false
        private set
    var choices by mutableStateOf(emptyList<MvChoice>())
        private set
    var static by mutableStateOf(false)
        private set
    var source by mutableStateOf<BilibiliMv?>(null)
        private set
    var available by mutableStateOf(false)
    var picking by mutableStateOf(false)
    var full by mutableStateOf(false)
    var attempt by mutableIntStateOf(0)
        private set
    val current get() = selected?.bvid
    val showMenu get() = available && selected != null
    val canChange get() = choices.any { it.bvid != current }
    val canPlayFull get() = showMenu && !static && source?.audio != null
    private var history: VideoHistory? = null
    private var search: Triple<String, String, Long>? = null
    private var searchAt = 0L

    suspend fun restore(app: Context, id: String) {
        val previous = history
        val store = withContext(Dispatchers.IO) {
            val revision = BilibiliSessionStore.revision(app)
            if (previous?.revision == revision) return@withContext previous
            val key = mvTrackKey(id, BilibiliSessionStore.read(app).userId) ?: return@withContext null
            val prefs = app.getSharedPreferences("melox_cover_mv_v1_${key.first()}", Context.MODE_PRIVATE)
            VideoHistory(prefs, key, revision)
        } ?: return
        if (previous === store) return
        history = store
        val saved = store.saved
        selected = saved?.selected
        manual = saved?.manual == true
        static = saved?.still == true
        choices = if (saved == null) emptyList() else listOf(saved.selected) + saved.alternatives
        search = null
        source = saved?.selected?.let(store::recall)
    }

    private fun save() {
        val choice = selected ?: return
        history?.save(SavedVideo(choice, manual, static, choices))
    }

    fun recordSearch(title: String, artist: String, duration: Long, results: List<MvChoice>, now: Long) {
        search = Triple(title, artist, duration)
        searchAt = now
        choices = results
    }

    fun searchFresh(title: String, artist: String, duration: Long, now: Long) =
        search == Triple(title, artist, duration) && now - searchAt in 0L until 180_000L

    fun invalidate() {
        source = null
        history?.remember(null)
    }

    fun retry() {
        attempt++
        invalidate()
        search = null
    }

    fun choose(option: MvChoice) {
        invalidate()
        static = false
        manual = true
        selected = option
        attempt++
        picking = false
        save()
    }

    fun resolved(result: BilibiliMv, candidate: MvChoice) {
        val confirmed = candidate.copy(bvid = result.bvid, cid = result.cid)
        selected = confirmed
        choices = (listOf(confirmed) + choices).distinctBy { it.bvid }
        source = result
        history?.remember(result)
        save()
    }

    fun reusable(now: Long) = source?.takeIf { it.reusable(now) }

    fun toggleStill() {
        static = !static
        save()
    }

    fun afterMenuClosed(action: VideoMenuAction?) {
        if (!showMenu) return
        when (action) {
            VideoMenuAction.Play -> if (canPlayFull) {
                if (reusable(System.currentTimeMillis()) == null) retry()
                full = true
            }
            VideoMenuAction.Change -> if (canChange) picking = true
            null -> Unit
        }
    }
}
