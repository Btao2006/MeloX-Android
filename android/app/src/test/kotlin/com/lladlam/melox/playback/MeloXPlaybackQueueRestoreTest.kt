package com.lladlam.melox.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import org.json.JSONObject

class MeloXPlaybackQueueRestoreTest {
    @Test
    fun unusableQueueFieldsAreIgnoredBeforeRestoring() {
        val value = JSONObject("""{"uri":null,"id":" ","entryId":"null","valid":"melox://song/7"}""")
        for (key in listOf("absent", "uri", "id", "entryId")) assertEquals(null, value.savedQueueField(key))
        assertEquals("melox://song/7", value.savedQueueField("valid"))
    }

    private val entries = listOf(
        SavedQueueEntry(0, "a", "first-a"),
        SavedQueueEntry(2, "b", "first-b"),
        SavedQueueEntry(3, "a", "second-a"),
    )

    @Test
    fun savedEntryWinsOverAnOldIndexAndKeepsPosition() {
        assertEquals(2 to 4200L, selectSavedQueueEntry(entries, 0, "a", "second-a", 4200L))
    }

    @Test
    fun legacySnapshotPrefersTheIndexedCopyOfTheSong() {
        assertEquals(2 to 4200L, selectSavedQueueEntry(entries, 3, "a", null, 4200L))
    }

    @Test
    fun missingSongStartsTheNextUsableEntryFromTheBeginning() {
        assertEquals(1 to 0L, selectSavedQueueEntry(entries, 1, "missing", null, 4200L))
    }
}
