package com.lladlam.melox.ui.library

/** A presentation ID from another provider must never become a native playlist mutation target. */
internal class NativePlaylistRemoval private constructor(
    val playlistId: Long,
    val accountId: Long,
    val unsubscribe: Boolean,
) {
    suspend fun dispatch(stillCurrent: () -> Boolean, send: suspend (NativePlaylistRemoval) -> Unit) {
        check(stillCurrent()) { "账号或歌单已变化，请刷新后重试" }
        send(this) // Never retry a mutation, including an unknown outcome.
    }

    companion object {
        fun select(
            nativeSource: Boolean, rowId: Long, providerBacked: Boolean, appOwned: Boolean,
            likedPlaylistId: Long?, specialType: Int?, accountId: Long?, creatorId: Long?,
        ): NativePlaylistRemoval? {
            if (!nativeSource || providerBacked || appOwned || rowId <= 0 || rowId == likedPlaylistId ||
                specialType == 5 || accountId == null || accountId <= 0) return null
            // The existing native delete path independently proves ownership and ordinary playlist type.
            return NativePlaylistRemoval(rowId, accountId, creatorId != null && creatorId != accountId)
        }
    }
}
