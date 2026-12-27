package com.lladlam.melox.playback

import java.io.Closeable
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Only a cancelled producer relinquishes ownership. Ordinary failures fan out once. */
internal class AnalysisFlight<K : Any, V : Any> {
    private val running = ConcurrentHashMap<K, CompletableDeferred<Result<V>?>>()

    suspend fun run(key: K, produce: suspend () -> V): V {
        val context = currentCoroutineContext()
        while (true) {
            context.ensureActive()
            val pending = CompletableDeferred<Result<V>?>()
            val existing = running.putIfAbsent(key, pending)
            if (existing != null) {
                val result = existing.await() ?: continue
                context.ensureActive()
                return result.getOrThrow()
            }
            val result = runCatching { produce() }
            // Unlink before waking waiters so they cannot rejoin a cancelled owner.
            running.remove(key, pending)
            pending.complete(result.takeUnless { it.exceptionOrNull() is CancellationException })
            return result.getOrThrow()
        }
    }
}

internal class AnalysisFile(val file: File, private val release: () -> Unit) : Closeable {
    private var closed = false
    @Synchronized override fun close() {
        if (!closed) {
            closed = true
            release()
        }
    }
}

/** Pin before waiting, including while a cancelled decoder is releasing the same source. */
internal class AnalysisFiles {
    private class Slot {
        var users = 0
        @Volatile var ready = false
        val writes = AnalysisFlight<File, Unit>()
    }
    private val slots = mutableMapOf<File, Slot>()

    suspend fun acquire(target: File, write: suspend () -> Unit): AnalysisFile {
        val slot = synchronized(slots) { slots.getOrPut(target) { Slot() }.also { it.users++ } }
        val lease = AnalysisFile(target) {
            synchronized(slots) {
                if (--slot.users == 0) {
                    slots.remove(target)
                    target.delete()
                }
            }
        }
        try {
            slot.writes.run(target) {
                if (!slot.ready) {
                    write()
                    slot.ready = true
                }
            }
            currentCoroutineContext().ensureActive()
            return lease
        } catch (error: Throwable) {
            lease.close()
            throw error
        }
    }

    fun clearIdle(directory: File) = synchronized(slots) {
        if (slots.isEmpty()) directory.listFiles()?.forEach(File::delete)
    }
}
