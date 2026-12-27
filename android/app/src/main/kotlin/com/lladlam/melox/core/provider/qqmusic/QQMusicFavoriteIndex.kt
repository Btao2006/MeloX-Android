package com.lladlam.melox.core.provider.qqmusic

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The old and independent players must not reuse a completed scan after either writer sends. */
internal class QQMusicFavoriteIndex {
    private data class Entry(val ids: Set<String>, val epoch: Long, val time: Long)
    private val epochs = AtomicLong()
    private val writes = Mutex()
    private val entries = LinkedHashMap<String, Entry>(4, 0.75f, true)

    fun readEpoch(): Long = epochs.get()
    fun isCurrent(epoch: Long): Boolean = epoch % 2L == 0L && epoch == epochs.get()

    @Synchronized fun snapshot(key: String, epoch: Long, now: Long): Set<String>? = entries[key]
        ?.takeIf { isCurrent(epoch) && it.epoch == epoch && now - it.time in 0L..90_000L }?.ids

    @Synchronized fun publish(key: String, epoch: Long, now: Long, ids: Set<String>) {
        if (!isCurrent(epoch)) return
        entries[key] = Entry(ids.toSet(), epoch, now)
        if (entries.size > 4) entries.remove(entries.keys.first())
    }

    suspend fun <T> write(current: () -> Boolean, send: () -> T): T = writes.withLock {
        check(current()) { "CANCELLED" }
        epochs.incrementAndGet()
        try { send() } finally { epochs.incrementAndGet() }
    }
}
