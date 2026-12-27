package com.lladlam.melox.playback

import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Deduplicates active URL resolutions. Only the current owner may publish a result. */
internal class PlaybackResolutionCache<K, V : Any>(
    private val capacity: Int,
    private val expired: (V) -> Boolean,
    private val waitTimeoutMs: Long,
) {
    private val lock = Any()
    private val values = object : LinkedHashMap<K, V>(capacity, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?) = size > capacity
    }
    private val inFlight = mutableMapOf<K, CompletableFuture<V>>()

    fun cached(key: K): V? = synchronized(lock) {
        val hit = values[key] ?: return@synchronized null
        if (expired(hit)) {
            values.remove(key)
            null
        } else hit
    }

    fun invalidate(matches: (K) -> Boolean): List<V> = synchronized(lock) {
        val removed = values.entries.filter { matches(it.key) }.map { it.value }
        values.keys.removeAll(matches)
        val obsolete = inFlight.filterKeys(matches)
        obsolete.keys.forEach { inFlight.remove(it) }
        obsolete.values.forEach { it.completeExceptionally(invalidated()) }
        removed
    }

    /** fork 新增：按已解析出的直链作废（播放断流自愈用），上游只按 key 作废。 */
    fun invalidateValues(matches: (V) -> Boolean): List<V> = synchronized(lock) {
        val removed = values.entries.filter { matches(it.value) }.map { it.value }
        values.entries.removeAll { matches(it.value) }
        removed
    }

    fun getOrResolve(key: K, resolve: () -> V): V {
        val ticket = CompletableFuture<V>()
        val existing = synchronized(lock) {
            cached(key)?.let { return it }
            inFlight.putIfAbsent(key, ticket)
        }
        if (existing != null) {
            return try {
                existing.get(waitTimeoutMs, TimeUnit.MILLISECONDS)
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("Interrupted while waiting for provider playback", error)
            } catch (error: TimeoutException) {
                // This is the caller's timeout, not the shared request's lifetime.
                throw IOException("Timed out waiting for provider playback", error)
            } catch (error: ExecutionException) {
                throw IOException("Unable to resolve provider playback source", error.cause ?: error)
            }
        }

        try {
            val result = resolve()
            synchronized(lock) {
                if (inFlight[key] !== ticket) throw invalidated()
                values[key] = result
                inFlight.remove(key)
                ticket.complete(result)
            }
            return result
        } catch (error: Throwable) {
            synchronized(lock) {
                if (inFlight[key] === ticket) inFlight.remove(key)
                ticket.completeExceptionally(error)
            }
            throw error
        }
    }

    private fun invalidated() = IOException("Provider playback resolution was invalidated")
}
