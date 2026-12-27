package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.account.InMemorySharedPreferences
import org.junit.Assert.*
import org.junit.Test

class StrictLocalIndexRowsTest {
    private val one = """{"id":"p","name":"Known","trackKeys":[],"future":{"x":1}}"""
    @Test fun absentAndGenuineEmptySucceedAndUnknownExtensionsAreUntouched() {
        val prefs = InMemorySharedPreferences()
        val r = LocalMusicRepository(prefs)
        assertTrue(r.strictIndexPlaylists().isEmpty())
        prefs.edit().putString("playlists","[]").apply()
        assertTrue(r.strictIndexPlaylists().isEmpty())
        val raw = "[$one]"
        prefs.edit().putString("playlists",raw).apply()
        assertEquals("p",r.strictIndexPlaylists().single().id)
        assertEquals(raw,prefs.getString("playlists",null))
        assertEquals(0L,r.indexRevision())
    }
    @Test fun malformedAndPartialCannotMasqueradeAsValidEmptyOrShortSnapshot() {
        val prefs = InMemorySharedPreferences()
        val r = LocalMusicRepository(prefs)
        for (raw in listOf("not json","[] trailing","[null]","[$one,{}]","[$one,$one]",
                """[{"id":"p","name":"x","trackKeys":"bad"}]""","""[{"id":4,"name":"x","trackKeys":[]}]""")) {
            prefs.edit().putString("playlists",raw).apply()
            assertTrue(raw,runCatching { r.strictIndexPlaylists() }.isFailure)
            assertEquals(raw,prefs.getString("playlists",null))
        }
        prefs.edit().putInt("playlists",27).apply()
        assertTrue(runCatching { r.strictIndexPlaylists() }.isFailure)
        prefs.edit().putString("tracks","[{}]").putString("roots","[4]").apply()
        assertTrue(runCatching { r.strictIndexTracks() }.isFailure)
        assertTrue(runCatching { r.strictIndexRoots() }.isFailure)
    }
    @Test fun sameRepositoryRevisionChangesOnlyForActualWrite() {
        val prefs = InMemorySharedPreferences()
        val reader = LocalMusicRepository(prefs)
        val writer = LocalMusicRepository(prefs)
        val before = reader.indexRevision()
        writer.savePlaylist(LocalPlaylist("p","Original"))
        assertTrue(reader.indexRevision() > before)
        val saved = reader.indexRevision()
        assertEquals("Original",reader.strictIndexPlaylists().single().name)
        assertEquals(saved, reader.indexRevision())
    }
}
