package com.lladlam.melox.core.music.provider

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keep a private playlist run on its initial source. A replacement account or plugin requires page one. */
internal class PinnedCatalogWindow<S : Any, P : Any> {
    private data class Route<S, P>(val account: S, val plugin: P?)
    private val routes = LinkedHashMap<Pair<String?, Int>, Route<S, P>>(16, 0.75f, true)
    private val lock = Mutex()
    private var servedReviewed = false

    suspend fun <T : Any> load(id: String?, page: Int, size: Int, account: () -> S, plugin: () -> P?,
        native: suspend (S) -> T, reviewed: suspend (S, P) -> T?): T = lock.withLock {
        require(page > 0 && size in 1..200) { "INVALID_ARGUMENT" }
        val before = account()
        val key = id to size
        fun pin(value: P?) {
            routes[key] = Route(before, value)
            if (routes.size > 32) routes.remove(routes.keys.first())
        }
        fun current() = check(account() == before) { "CANCELLED" }
        suspend fun old() = native(before).also { current() }
        if (page > 1) {
            val route = routes[key]
            if (route == null) {
                check(!servedReviewed && plugin() == null) { "CONFLICT" }
                return@withLock old()
            }
            check(route.account == before) { "CONFLICT" }
            if (route.plugin == null) return@withLock old()
            val selected = route.plugin
            check(plugin() == selected) { "CONFLICT" }
            val result = reviewed(before, selected) ?: error("CONFLICT")
            current()
            check(plugin() == selected) { "CONFLICT" }
            return@withLock result
        }
        routes.remove(key)
        val selected = plugin()
        if (selected != null) {
            val result = reviewed(before, selected)
            current()
            check(plugin() == selected) { "CANCELLED" }
            if (result != null) {
                servedReviewed = true
                pin(selected)
                return@withLock result
            }
        }
        old().also { pin(null) }
    }
}
