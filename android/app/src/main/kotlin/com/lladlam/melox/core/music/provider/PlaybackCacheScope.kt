package com.lladlam.melox.core.music.provider

import java.security.MessageDigest

/** Only an opaque invalidation key crosses into the playback registry. It never authorizes media. */
class PlaybackCacheScope private constructor(internal val key: String) {
    companion object {
        fun fromIdentity(identity: String): PlaybackCacheScope {
            val digest = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
            return PlaybackCacheScope(digest.joinToString("") { "%02x".format(it) })
        }
    }
}

/** Adapter owns the native source data; calculate on each lookup so rotation invalidates caches. */
internal fun <T> protectedPlaybackScope(read: (T) -> String): (T) -> PlaybackCacheScope =
    { input -> PlaybackCacheScope.fromIdentity(read(input)) }
