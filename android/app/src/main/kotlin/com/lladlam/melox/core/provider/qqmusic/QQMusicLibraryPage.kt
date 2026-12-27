package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.MusicPage

/** Native fallback already holds the full response. Slice the caller's window, not a 50-row wire page. */
internal fun <T : Any> qqMusicLibraryPage(page: Int, size: Int, count: Int, reportedTotal: Long,
    project: (Int) -> T?): MusicPage<T> {
    val safePage = page.coerceAtLeast(1)
    val safeSize = size.coerceIn(1, 200)
    val from = ((safePage - 1L) * safeSize).coerceAtMost(count.toLong())
    val to = (from + safeSize).coerceAtMost(count.toLong())
    return MusicPage((from.toInt() until to.toInt()).mapNotNull(project), safePage, safeSize,
        reportedTotal.coerceAtLeast(count.toLong()))
}
