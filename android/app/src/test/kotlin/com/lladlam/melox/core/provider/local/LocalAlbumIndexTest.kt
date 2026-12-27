package com.lladlam.melox.core.provider.local

import org.junit.Assert.*
import org.junit.Test

class LocalAlbumIndexTest {
    private fun track(key: String, album: String) = LocalTrackRecord(key, "content://test/$key",
        "file.mp3", "Song", "Artist", album, 1000, null, 3, 0)

    @Test fun scanOrderDoesNotInvalidateOldCaseSensitiveAlbumIds() {
        val a = track("old-a", " Dawn ")
        val b = track("old-b", "ignored").copy(recognizedAlbum = "dawn")
        val id: (String) -> String = { "historical:$it" }
        val before = localAlbumGroups(listOf(a, b), id).single()
        val after = localAlbumGroups(listOf(b, a), id).single()
        assertEquals(before.id, after.id)
        for (group in listOf(before, after)) {
            assertTrue(group.accepts(id("Dawn")))
            assertTrue(group.accepts(id("dawn")))
            assertFalse(group.accepts(id("ignored")))
        }
        assertEquals(listOf("old-b", "old-a"), after.tracks.map { it.fileKey })
    }

    @Test fun albumAliasesCannotCrossGroupsOrIntroduceEmptyAlbums() {
        val groups = localAlbumGroups(listOf(track("a", "Zulu"), track("b", "Beta"), track("c", "  "))) { it }
        assertEquals(listOf("Beta", "Zulu"), groups.map { it.id })
        assertFalse(groups.first().accepts(groups.last().id))
        assertEquals(listOf("Artist"), groups.first().artists)
    }
}
