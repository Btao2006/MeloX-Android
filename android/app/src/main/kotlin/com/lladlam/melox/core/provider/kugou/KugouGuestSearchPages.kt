package com.lladlam.melox.core.provider.kugou

import com.lladlam.melox.core.music.provider.PinnedCatalogWindow

/** Keep each edition and query on its first-page route for the observed search session. */
internal class KugouGuestSearchPages<P : Any>(private val sessionStamp: () -> String) {
    private val window = PinnedCatalogWindow<Any, P>()
    private var lastStamp: String? = null
    private var sessionEpoch = Any()

    @Synchronized
    private fun currentEpoch(): Any {
        val current = sessionStamp()
        if (current != lastStamp) {
            lastStamp = current
            sessionEpoch = Any()
        }
        return sessionEpoch
    }

    suspend fun <T : Any> read(
        query: String,
        page: Int,
        size: Int,
        selected: () -> P?,
        native: suspend () -> T,
        reviewed: suspend (P, () -> Boolean) -> T?,
    ): T {
        val expected = currentEpoch()
        fun current() = currentEpoch() === expected
        fun requireCurrent() = check(current()) { "CANCELLED" }
        return window.load(query, page, size,
            account = { requireCurrent(); expected },
            plugin = { requireCurrent(); selected() },
            native = { requireCurrent(); native() },
            reviewed = { _, plugin -> requireCurrent(); reviewed(plugin, ::current) },
        )
    }
}
