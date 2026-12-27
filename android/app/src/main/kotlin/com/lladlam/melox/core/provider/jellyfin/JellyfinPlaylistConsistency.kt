package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.MusicPlaylistDetail

/**
 * The playlist may be edited on another device while it is being fetched.
 * An overlapping membership or changing count cannot produce a trustworthy queue.
 * Repeated songs with distinct playlist membership IDs are normal.
 */
internal class JellyfinPlaylistConsistency {
    private var total: Long? = null
    private var editable: Boolean? = null
    private val members = hashSetOf<String>()

    fun checkPage(page: MusicPlaylistDetail) {
        val pageTotal = page.total
        val pageEditable = page.summary.isEditable
        check(pageTotal == null || total == null || total == pageTotal) { "Jellyfin 歌单已变化，请刷新" }
        check(pageEditable == null || editable == null || editable == pageEditable) { "Jellyfin 歌单权限已变化，请刷新" }
        total = pageTotal ?: total
        editable = pageEditable ?: editable
        page.memberIds?.forEach {
            check(members.add(it)) { "Jellyfin 歌单成员已变化，请刷新" }
        }
    }
}
