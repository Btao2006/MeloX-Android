package com.lladlam.melox.core.music.provider

/** Source-local adapter supplies a decision bound to a native session; never a cookie or media grant. */
internal sealed interface PlaybackSessionMode {
    class Reviewed(val current: () -> Boolean) : PlaybackSessionMode
    class Guest(val userAgent: String, val current: () -> Boolean) : PlaybackSessionMode
    data object Unsupported : PlaybackSessionMode
}

internal fun <T> pinnedPlaybackMode(snapshot: T, live: () -> T, reviewed: Boolean, signedIn: Boolean,
    guestAgent: String, valid: (T) -> Boolean): PlaybackSessionMode {
    val current = { live() == snapshot && valid(snapshot) }
    return when {
        reviewed -> PlaybackSessionMode.Reviewed(current)
        signedIn -> PlaybackSessionMode.Unsupported
        else -> PlaybackSessionMode.Guest(guestAgent,current)
    }
}
