package com.lladlam.melox.core.lyrics

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Process-local host contract, not a plugin operation. Only the captured store can commit. */
internal suspend fun <Proposal : Any> commitLyricAssociation(
    current: () -> Boolean,
    propose: suspend () -> Proposal?,
    commit: (Proposal, () -> Boolean) -> Boolean,
): Boolean {
    val context = currentCoroutineContext()
    fun eligible(): Boolean { context.ensureActive(); return current() }
    if (!eligible()) return false
    val result = propose() ?: return false
    if (!eligible()) return false
    // The store invokes eligible again after acquiring its serialization lock.
    return commit(result, ::eligible)
}
