package com.lladlam.melox.core.music.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow

/** Optional invalidation for retained private library views. A revision contains no account data. */
interface LibrarySessionCapability {
    /** Must change whenever a different account or profile's library may be returned. */
    val librarySessionRevision: StateFlow<Long>
}

/** Ties an asynchronous UI read to the revision for which its UI state was created. */
internal class LibrarySessionReadScope(
    private val revisions: StateFlow<Long>?,
    private val expected: Long?,
) {
    suspend fun <T> read(load: suspend () -> T): T {
        ensureCurrent()
        val result = try {
            load()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ensureCurrent()
            throw failure
        }
        ensureCurrent()
        return result
    }

    private suspend fun ensureCurrent() {
        currentCoroutineContext().ensureActive()
        if (revisions?.value != expected) throw CancellationException("Music library session changed")
    }
}
