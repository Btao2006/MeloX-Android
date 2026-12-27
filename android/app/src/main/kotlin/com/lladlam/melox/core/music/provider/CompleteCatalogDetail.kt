package com.lladlam.melox.core.music.provider

internal data class CatalogDetailSlice<S, T>(val summary: S, val items: List<T>, val total: Long?, val hasMore: Boolean)
internal data class CompleteCatalogDetail<S, T>(val summary: S, val items: List<T>)

/** Full-list legacy clients must not publish a plugin prefix as a complete collection. */
internal suspend fun <S : Any, T> completeCatalogDetail(
    width: Int = 100, maxPages: Int = 20, fetch: suspend (Int, Int) -> CatalogDetailSlice<S, T>,
): CompleteCatalogDetail<S, T> {
    require(width in 1..100 && maxPages in 1..20)
    var summary: S? = null
    var total: Long? = null
    val items = mutableListOf<T>()
    for (page in 1..maxPages) {
        val part = fetch(page, width)
        if (summary == null) summary = part.summary
        require(part.items.size <= width && (!part.hasMore || part.items.size == width)) { "目录分页不完整" }
        part.total?.let {
            require(it >= 0 && (total == null || it == total)) { "目录已变化，请刷新" }
            total = it
        }
        items += part.items
        total?.let { require(if (part.hasMore) items.size.toLong() < it else items.size.toLong() == it) { "目录总数不一致" } }
        if (!part.hasMore) {
            require(items.isNotEmpty()) // retain existing empty-result native fallback
            return CompleteCatalogDetail(requireNotNull(summary), items)
        }
    }
    error("目录分页超出限制")
}
