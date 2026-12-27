package com.lladlam.melox.core.provider.local

import org.junit.Assert.*
import org.junit.Test

class LocalPlaylistMembersTest {
    @Test fun duplicateAndMissingRowsKeepTheirOriginalPositions() {
        val playlist = LocalPlaylist("legacy", "Songs", listOf("a", "offline", "a", "b"))
        val snapshot = LocalPlaylistMembers(playlist)
        assertNotEquals(snapshot.id(0), snapshot.id(2))
        assertEquals(2, snapshot.position(snapshot.id(2)))
        assertEquals(3, snapshot.position("b"))
        assertTrue(runCatching { snapshot.position("a") }.isFailure)
        val reordered = LocalPlaylistMembers(playlist.copy(trackKeys = listOf("b", "offline", "a", "a")))
        assertTrue(runCatching { reordered.position(snapshot.id(2)) }.isFailure)
        val another = LocalPlaylistMembers(playlist.copy(id = "foreign"))
        assertTrue(runCatching { another.position(snapshot.id(2)) }.isFailure)
    }
}
