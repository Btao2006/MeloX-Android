package com.lladlam.melox.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.lladlam.melox.core.audio.MeloXNetworkQualityPolicy
import com.lladlam.melox.core.audio.MusicQualityRuntime
import org.json.JSONArray
import org.json.JSONObject

internal data class MeloXPersistedQueue(
    val items: List<MediaItem>,
    val index: Int,
    val positionMs: Long,
)

internal data class SavedQueueEntry(val index: Int, val mediaId: String, val entryId: String?)

internal fun selectSavedQueueEntry(
    entries: List<SavedQueueEntry>,
    savedIndex: Int,
    mediaId: String?,
    entryId: String?,
    positionMs: Long,
): Pair<Int, Long> {
    // 同一首歌可多次出现在队列中，优先按条目 ID 对回原位置，兼容旧记录的索引和媒体 ID。
    val exactIndex = if (entryId == null) -1 else entries.indexOfFirst {
        it.entryId == entryId && it.mediaId == mediaId
    }
    val matchingIndex = when {
        exactIndex >= 0 -> exactIndex
        else -> entries.indexOfFirst { it.index == savedIndex && (mediaId == null || it.mediaId == mediaId) }
            .takeIf { it >= 0 }
            ?: entries.indexOfFirst { it.mediaId == mediaId }
    }
    if (matchingIndex >= 0) return matchingIndex to positionMs.coerceAtLeast(0L)
    // 找不到原曲时，从原索引处或之后的可用条目开始，沿用队首作为最后兜底，进度归零。
    return entries.indexOfFirst { it.index >= savedIndex }.coerceAtLeast(0) to 0L
}

internal fun JSONObject.savedQueueField(key: String): String? =
    optString(key).takeUnless { it.isBlank() || it == "null" }

internal object MeloXPlaybackQueueStore {
    private const val PREFS = "melox_playback_queue"
    private const val QUEUE = "queue"
    private const val INDEX = "index"
    private const val POSITION = "position"
    private const val CURRENT_ID = "current_id"
    private const val CURRENT_ENTRY_ID = "current_entry_id"

    fun save(context: Context, player: androidx.media3.common.Player, flush: Boolean = false) {
        // 上游 0.6.2（8b8cf70）：冷启动 restore 流程跑完之前会观察到「空 player」，
        // 此时清库会把用户队列永久删掉 ⇒ 空队列直接返回，不再 remove。
        if (player.mediaItemCount == 0) return
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val array = JSONArray()
        repeat(player.mediaItemCount) { index ->
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            val extras = metadata.extras
            array.put(JSONObject().apply {
                put("id", item.mediaId)
                put("uri", item.localConfiguration?.uri?.toString())
                put("title", metadata.title?.toString().orEmpty())
                put("artist", metadata.artist?.toString().orEmpty())
                put("album", metadata.albumTitle?.toString().orEmpty())
                put("artwork", metadata.artworkUri?.toString())
                put("origin", extras?.getString(PlaybackCommands.QUEUE_ORIGIN_KEY))
                put("originalIndex", extras?.getInt(PlaybackCommands.QUEUE_ORIGINAL_INDEX_KEY, -1) ?: -1)
                put("entryId", extras?.getString(PlaybackCommands.QUEUE_ENTRY_ID_KEY))
                put("durationMs", extras?.getLong(PlaybackTrackIdentity.DurationMsExtra, 0L) ?: 0L)
                put("standardTrack", extras?.getString(PlaybackTrackIdentity.TrackJsonExtra))
                put("source", extras?.getString(PlaybackTrackIdentity.SourceExtra))
                put("resourceId", extras?.getString(PlaybackTrackIdentity.ResourceIdExtra))
            })
        }
        val currentIndex = player.currentMediaItemIndex.coerceIn(0, player.mediaItemCount - 1)
        val currentItem = player.getMediaItemAt(currentIndex)
        val editor = preferences.edit()
            .putString(QUEUE, array.toString())
            .putInt(INDEX, currentIndex)
            .putLong(POSITION, player.currentPosition.coerceAtLeast(0L))
            .putString(CURRENT_ID, currentItem.mediaId)
            .putString(CURRENT_ENTRY_ID, currentItem.mediaMetadata.extras?.getString(PlaybackCommands.QUEUE_ENTRY_ID_KEY))
        if (flush) editor.commit() else editor.apply()
    }

    /**
     * Cheap partial write for the resume position. Re-serialising the whole
     * queue (which can be hundreds of KB) on a timer would jank the main
     * thread, so a crash only costs the small window since the last full save.
     */
    fun savePosition(context: Context, index: Int, item: MediaItem, positionMs: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(INDEX, index.coerceAtLeast(0))
            .putLong(POSITION, positionMs.coerceAtLeast(0L))
            .putString(CURRENT_ID, item.mediaId)
            .putString(CURRENT_ENTRY_ID, item.mediaMetadata.extras?.getString(PlaybackCommands.QUEUE_ENTRY_ID_KEY))
            // This is called by the two-second playback monitor. Full queue saves
            // still support a synchronous flush during teardown.
            .apply()
    }

    fun read(context: Context): MeloXPersistedQueue? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(QUEUE, null) ?: return null
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return null
        // A queue saved on mobile may be restored on Wi-Fi (or vice versa).
        val effective = MeloXNetworkQualityPolicy.effectiveQuality(context)
        MusicQualityRuntime.selected = effective
        val entries = mutableListOf<SavedQueueEntry>()
        val items = buildList {
            for (index in 0 until array.length()) {
                val value = array.optJSONObject(index) ?: continue
                val id = value.savedQueueField("id") ?: continue
                val storedUri = value.savedQueueField("uri") ?: continue
                val entryId = value.savedQueueField("entryId") ?: java.util.UUID.randomUUID().toString()
                val extras = Bundle().apply {
                    value.optString("origin").takeIf(String::isNotBlank)?.let {
                        putString(PlaybackCommands.QUEUE_ORIGIN_KEY, it)
                    }
                    putInt(
                        PlaybackCommands.QUEUE_ORIGINAL_INDEX_KEY,
                        value.optInt("originalIndex", -1),
                    )
                    putString(PlaybackCommands.QUEUE_ENTRY_ID_KEY, entryId)
                    putLong(PlaybackTrackIdentity.DurationMsExtra, value.optLong("durationMs", 0L))
                    value.optString("standardTrack").takeIf(String::isNotBlank)?.let { putString(PlaybackTrackIdentity.TrackJsonExtra, it) }
                    value.optString("source").takeIf(String::isNotBlank)?.let { putString(PlaybackTrackIdentity.SourceExtra, it) }
                    value.optString("resourceId").takeIf(String::isNotBlank)?.let { putString(PlaybackTrackIdentity.ResourceIdExtra, it) }
                }
                add(
                    MediaItem.Builder()
                        .setMediaId(id)
                        .setUri(
                            ProviderPlaybackResolver.routeSavedLocalUri(
                                NeteasePlaybackResolver.withQueueSelection(Uri.parse(storedUri), entryId, effective),
                                PlaybackTrackIdentity.decodeWithExtras(
                                    id, extras.getString(PlaybackTrackIdentity.SourceExtra),
                                    extras.getString(PlaybackTrackIdentity.ResourceIdExtra),
                                ),
                            ),
                        )
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(value.optString("title"))
                                .setArtist(value.optString("artist"))
                                .setAlbumTitle(value.optString("album"))
                                .apply { value.optString("artwork").takeIf(String::isNotBlank)?.let { setArtworkUri(Uri.parse(it)) } }
                                .setExtras(extras)
                                .build(),
                        )
                        .build(),
                )
                entries.add(SavedQueueEntry(index, id, entryId))
            }
        }
        if (items.isEmpty()) return null
        val (index, positionMs) = selectSavedQueueEntry(
            entries,
            prefs.getInt(INDEX, 0),
            prefs.getString(CURRENT_ID, null),
            prefs.getString(CURRENT_ENTRY_ID, null),
            prefs.getLong(POSITION, 0L),
        )
        return MeloXPersistedQueue(items, index, positionMs)
    }
}
