package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.MusicTrack
import org.json.JSONObject

/** A partial or ambiguous server response is not a complete local import. */
internal suspend fun readJellyfinFavoritePages(
    current: () -> Boolean,
    fetch: suspend (Map<String, String>) -> JSONObject,
    toTrack: (JSONObject) -> MusicTrack,
): List<MusicTrack> {
    val size = 100
    val tracks = mutableListOf<MusicTrack>()
    val ids = hashSetOf<String>()
    var total: Long? = null
    for (page in 0 until 100) {
        check(current()) { "Jellyfin 会话已切换，请重新迁移" }
        val body = fetch(mapOf(
            "IncludeItemTypes" to "Audio",
            "Recursive" to "true",
            "IsFavorite" to "true",
            "EnableUserData" to "true",
            "EnableTotalRecordCount" to "true",
            "SortBy" to "SortName",
            "StartIndex" to (page * size).toString(),
            "Limit" to size.toString(),
        ))
        check(current()) { "Jellyfin 会话已切换，请重新迁移" }
        val returnedTotal = (body.opt("TotalRecordCount") as? Number)?.toLong()
        require(returnedTotal == null || returnedTotal >= 0) { "Jellyfin 收藏列表无效" }
        require(total == null || returnedTotal == null || total == returnedTotal) { "Jellyfin 收藏已变化，请重新迁移" }
        total = returnedTotal ?: total
        val items = body.getJSONArray("Items")
        require(items.length() <= size) { "Jellyfin 收藏分页无效" }
        for (index in 0 until items.length()) {
            val item = items.getJSONObject(index)
            val id = item.getString("Id")
            require(id.isNotBlank() && ids.add(id) && item.optJSONObject("UserData")?.opt("IsFavorite") == true) {
                "Jellyfin 收藏列表包含重复或未经确认的记录"
            }
            tracks += toTrack(item)
        }
        check(current()) { "Jellyfin 会话已切换，请重新迁移" }
        val expected = total
        if (expected != null) {
            require(tracks.size.toLong() <= expected) { "Jellyfin 收藏已变化，请重新迁移" }
            if (tracks.size.toLong() == expected) return tracks
            require(items.length() == size) { "Jellyfin 收藏分页不完整" }
        } else if (items.length() < size) return tracks
    }
    error("Jellyfin 收藏超过本次迁移上限，没有写入部分结果")
}
