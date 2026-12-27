package com.lladlam.melox.core.provider.bilibili

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun <T> readLyricReplacementCandidates(search: suspend () -> List<T>): List<T> {
    currentCoroutineContext().ensureActive()
    val rows = try {
        search()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }
    // The legacy provider can return from synchronous I/O after the caller is cancelled.
    currentCoroutineContext().ensureActive()
    return rows
}
