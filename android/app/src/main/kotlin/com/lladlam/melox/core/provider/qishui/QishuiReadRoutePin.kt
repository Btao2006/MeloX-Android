package com.lladlam.melox.core.provider.qishui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Native car and PC page tokens are not interchangeable even under the same active account. */
internal class QishuiReadRoutePin<K, S>(private val session: () -> S, private val revision: () -> Long) {
    private enum class Route { Car, Pc }
    private data class Read<S>(val session: S, val revision: Long, val route: Route)
    private val states = LinkedHashMap<K, Read<S>>(16, .75f, true)
    private val lock = Mutex()

    suspend fun <T : Any> read(
        key: K,
        page: Int,
        expected: S,
        hasCar: Boolean,
        canFallbackToPc: Boolean,
        allowColdPcPage: Boolean = false,
        acceptCarFirstPage: (T) -> Boolean = { true },
        car: suspend (() -> Boolean) -> T,
        pc: suspend () -> T,
    ): T = lock.withLock {
        require(page >= 1)
        val generation = revision()
        fun current() = session() == expected && revision() == generation
        fun guard() = check(current()) { "汽水音乐账号已变更，请从第一页刷新" }
        fun remember(route: Route) {
            states[key] = Read(expected, generation, route)
            if (states.size > 16) states.remove(states.keys.first())
        }

        guard()
        if (page > 1) {
            val selected = states[key]
            if (selected == null && !hasCar && allowColdPcPage) return@withLock pc().also { guard() }
            check(selected != null && selected.session == expected && selected.revision == generation) {
                "汽水音乐分页已失效，请从第一页刷新"
            }
            return@withLock when (selected.route) {
                Route.Car -> car(::current)
                Route.Pc -> pc()
            }.also { guard() }
        }

        states.remove(key)
        if (hasCar) {
            try {
                val result = car(::current)
                guard()
                if (acceptCarFirstPage(result) || !canFallbackToPc) {
                    remember(Route.Car)
                    return@withLock result
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                guard()
                if (!canFallbackToPc) throw failure
            }
        }
        guard()
        pc().also { guard(); remember(Route.Pc) }
    }
}
