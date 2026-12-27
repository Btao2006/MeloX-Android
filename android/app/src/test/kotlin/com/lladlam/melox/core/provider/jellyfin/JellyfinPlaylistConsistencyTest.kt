package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import org.junit.Assert.assertThrows
import org.junit.Test

class JellyfinPlaylistConsistencyTest {
    private val track = MusicTrack(MusicResourceId(MusicSource.Jellyfin, "same-song"), "Fixture", emptyList())
    private val playlist = MusicPlaylistSummary(MusicResourceId(MusicSource.Jellyfin, "playlist"), "Fixture")
    private fun page(member: String, total: Long? = 3, editable: Boolean? = true) =
        MusicPlaylistDetail(playlist.copy(isEditable = editable), listOf(track), total, memberIds = listOf(member))

    @Test fun repeatedSongsCanHaveDifferentMemberIdsAcrossPages() {
        val consistency = JellyfinPlaylistConsistency()
        consistency.checkPage(page("one"))
        consistency.checkPage(page("two"))
    }

    @Test fun repeatedMemberIdsAreAnUnstableOffsetNotARepeatedSong() {
        val consistency = JellyfinPlaylistConsistency()
        consistency.checkPage(page("one"))
        assertThrows(IllegalStateException::class.java) { consistency.checkPage(page("one")) }
    }

    @Test fun missingTotalsDoNotEraseTheKnownTotalAndPermission() {
        val count = JellyfinPlaylistConsistency()
        count.checkPage(page("one"))
        count.checkPage(page("two", total = null, editable = null))
        assertThrows(IllegalStateException::class.java) { count.checkPage(page("three", total = 4)) }

        val permissions = JellyfinPlaylistConsistency()
        permissions.checkPage(page("one"))
        permissions.checkPage(page("two", editable = null))
        assertThrows(IllegalStateException::class.java) { permissions.checkPage(page("three", editable = false)) }
    }
}
