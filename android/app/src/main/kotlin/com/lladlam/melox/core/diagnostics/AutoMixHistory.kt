package com.lladlam.melox.core.diagnostics

/** Separate bounded process history; never store lyrics, provider URLs or credentials. */
internal object AutoMixHistory {
    private val events = ArrayDeque<String>()
    @Synchronized fun record(event: String) {
        if (events.size >= 96) events.removeFirst()
        events.addLast("${System.currentTimeMillis()} ${event.take(2600)}")
    }
    @Synchronized fun snapshot(): String = events.joinToString("\n")
}
