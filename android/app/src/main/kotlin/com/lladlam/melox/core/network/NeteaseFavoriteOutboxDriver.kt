package com.lladlam.melox.core.network

import android.content.Context
import com.lladlam.melox.MeloXAppVisibility
import com.lladlam.melox.core.account.NeteaseSessionStore
import kotlinx.coroutines.*

/** snapshotFlow emits the current foreground state on subscription. One collector, one pass per wake. */
object NeteaseFavoriteOutboxDriver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun start(context: Context) {
        val app = context.applicationContext
        scope.launch {
            MeloXAppVisibility.foregroundStateFlow.collect { foreground ->
                if (!foreground) return@collect
                try {
                    val owner = NeteaseFavoriteOutbox.owner(NeteaseSessionStore.readCookie(app)) ?: return@collect
                    val batch = NeteaseFavoriteOutbox.journal?.select(owner, false)?.take(6).orEmpty()
                    for (item in batch) {
                        if (!MeloXAppVisibility.isForeground) break
                        if (NeteaseFavoriteSync.resume(item).isFailure) break
                        delay(400)
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { /* leave unreadable journal intact */ }
            }
        }
    }
}
