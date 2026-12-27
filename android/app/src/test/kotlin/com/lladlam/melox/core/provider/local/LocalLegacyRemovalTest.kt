package com.lladlam.melox.core.provider.local

import org.junit.Assert.*
import org.junit.Test

class LocalLegacyRemovalTest {
    private val old = LocalPlaylist("local-1", "Old playlist", listOf("a", "missing", "b", "a"))

    @Test fun bareFileKeyCannotRemoveRepeatedMembers() {
        assertThrows(IllegalStateException::class.java) { old.withoutUniqueTrack("a") }
        assertEquals(listOf("a", "missing", "b", "a"), old.trackKeys)
    }

    @Test fun removingUniqueTrackKeepsOfflineAndDuplicateEntriesInOrder() {
        val updated = old.withoutUniqueTrack("b")
        assertEquals(old.copy(trackKeys = listOf("a", "missing", "a")), updated)
        assertSame(updated, updated.withoutUniqueTrack("b"))
    }
}
