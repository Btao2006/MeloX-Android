package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicPage

/** Split by wire offsets, not by the count of valid rows left after provider filtering. */
internal suspend fun <T> pluginPageWindow(page: Int, size: Int, limit: Int = 100,
    get: suspend (Int, Int) -> MusicPage<T>): MusicPage<T> {
    require(page > 0 && size in 1..200 && limit in 1..100)
    val pieces = (1..4).firstOrNull { size % it == 0 && size / it <= limit }
        ?: throw IllegalArgumentException("unsupported plugin page boundary")
    val width = size / pieces
    val start = (page - 1L) * pieces + 1
    require(start + pieces - 1 <= Int.MAX_VALUE)
    val result = mutableListOf<T>()
    var total: Long? = null
    var more = true
    for (i in 0 until pieces) {
        if (!more) break
        val number = start.toInt() + i
        val part = get(number, width)
        require(part.page == number && part.pageSize == width && part.items.size <= width)
        if (part.total != null) {
            require(total == null || total == part.total) { "目录已变化，请刷新" }
            total = part.total
        }
        result.addAll(part.items)
        more = part.hasMore
    }
    return MusicPage(result, page, size, total, more)
}

/** Reframe capped, positional upstream pages without shifting the caller's absolute offset. */
internal suspend fun <T> cappedPluginPageWindow(page: Int, size: Int, limit: Int,
    get: suspend (Int, Int) -> MusicPage<T>): MusicPage<T> {
    require(page > 0 && size in 1..200 && limit in 1..100)
    val width = minOf(size, limit)
    val start = (page - 1L) * size
    val end = start + size
    val first = start / width + 1
    val last = (end - 1) / width + 1
    require(last <= Int.MAX_VALUE)
    val items = mutableListOf<T>()
    var total: Long? = null
    var more = false
    for (wire in first..last) {
        val part = get(wire.toInt(), width)
        val offset = (wire - 1) * width
        require(part.page == wire.toInt() && part.pageSize == width && part.items.size <= width)
        part.total?.let { count ->
            check(count >= 0 && (total == null || total == count)) { "CONFLICT" }
            total = count
        }
        val count = total
        if (count != null) {
            check((wire == first || count >= offset) &&
                part.items.size.toLong() == (count - offset).coerceIn(0L, width.toLong()) &&
                part.hasMore == (offset + width < count)) { "CONFLICT" }
        } else check(!part.hasMore || part.items.size == width) { "CONFLICT" }
        val skip = (start - offset).coerceAtLeast(0).toInt()
        items += part.items.drop(skip).take(size - items.size)
        more = part.hasMore || offset + part.items.size > end
        if (!part.hasMore) break
    }
    return MusicPage(items, page, size, total, more)
}
