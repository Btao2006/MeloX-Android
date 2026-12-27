package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.plugin.PluginPackageTrust

/** Member IDs refer to positions in one exact playlist snapshot, not to file identities. */
internal class LocalPlaylistMembers(private val playlist: LocalPlaylist) {
    internal val stamp = PluginPackageTrust.sha256(buildString {
        append(playlist.id.length).append(':').append(playlist.id)
        playlist.trackKeys.forEach { append(it.length).append(':').append(it) }
    }.toByteArray(Charsets.UTF_8))

    fun id(position: Int): String {
        require(position in playlist.trackKeys.indices)
        return "$stamp:$position"
    }

    fun position(member: String): Int {
        if (':' in member) {
            val index = member.substringAfter(':').toIntOrNull() ?: error("INVALID_ARGUMENT")
            check(index in playlist.trackKeys.indices && member == id(index)) { "CONFLICT" }
            return index
        }
        // Previously published clients used file keys. An ambiguous key must never remove all repeats.
        check(playlist.trackKeys.count { it == member } == 1) { "CONFLICT" }
        return playlist.trackKeys.indexOf(member)
    }
}
