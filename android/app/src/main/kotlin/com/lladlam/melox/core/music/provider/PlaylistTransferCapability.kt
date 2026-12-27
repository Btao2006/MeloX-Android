package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicTrack

/** Optional account-bound transfer semantics for compatibility providers. Ordinary plugins use
 * their already declared playlist/read/write capabilities; this does not grant any new methods. */
interface PlaylistTransferCapability {
    fun transferSignedIn(): Boolean
    fun bindTransfer(): PlaylistTransfer
}

/** A writer is obtained once before any destination is created. Missing means fail closed. */
interface PlaylistTransferDestination {
    fun bindDestination(stillSelected: () -> Boolean): TransferWriter?
}

interface TransferWriter {
    fun current(): Boolean
    suspend fun createDestination(title: String): MusicPlaylistSummary
    suspend fun append(track: MusicTrack, destination: MusicPlaylistSummary)
}

internal fun guardedTransferWriter(active: () -> Boolean,
    create: suspend (String) -> MusicPlaylistSummary,
    add: suspend (MusicTrack, MusicPlaylistSummary) -> Unit): TransferWriter = object : TransferWriter {
    override fun current() = active()
    override suspend fun createDestination(title: String): MusicPlaylistSummary {
        check(current()) { "目标账号已切换" }
        return create(title).also { check(current()) { "创建结果待确认，请刷新" } }
    }
    override suspend fun append(track: MusicTrack, destination: MusicPlaylistSummary) {
        check(current()) { "目标账号已切换" }
        add(track, destination)
        check(current()) { "写入结果待确认，请刷新" }
    }
}

interface PlaylistTransfer : TransferWriter {
    suspend fun playlists(): List<MusicPlaylistSummary>
    suspend fun tracks(playlist: MusicPlaylistSummary): List<MusicTrack>
}
