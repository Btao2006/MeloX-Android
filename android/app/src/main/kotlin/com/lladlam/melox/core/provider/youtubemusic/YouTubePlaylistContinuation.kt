package com.lladlam.melox.core.provider.youtubemusic

/** Validate the positional window before attaching any track or private playlist-member ID. */
internal fun checkedYouTubePlaylistContinuation(offset: Long, width: Int, rows: Int, total: Long?, more: Boolean?): Boolean {
    val hasMore = requireNotNull(more) { "YouTube Music 歌单分页缺少后续状态" }
    require(offset >= 0 && width > 0 && rows in 0..width && (!hasMore || rows == width))
    if (total != null) {
        require(total >= 0 && rows.toLong() == (total - offset).coerceIn(0L, width.toLong())) { "YouTube Music 歌单数量不一致，请刷新" }
        require(hasMore == (total - offset > rows)) { "YouTube Music 歌单分页已变化，请刷新" }
    }
    return hasMore
}
