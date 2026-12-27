package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicSource

/** Local management account only. No credentials, network client or playback-session controls. */
internal data class AccountSummary(val loggedIn: Boolean, val accountId: String? = null)
internal class SourceAccountLifecycle(val source: MusicSource, val read: () -> AccountSummary, val clear: () -> Unit)

/** Factories are lazy. A selected override stands alone; its failure never clears another session. */
internal class ProviderAccountDirectory(
    private val resolve: (MusicSource) -> SourceAccountLifecycle,
    private val override: SourceAccountLifecycle? = null,
) {
    private fun selected(source: MusicSource): SourceAccountLifecycle =
        (override?.takeIf { it.source == source } ?: resolve(source)).also { check(it.source == source) }
    fun read(source: MusicSource) = selected(source).read()
    fun clear(source: MusicSource) = selected(source).clear()
}
