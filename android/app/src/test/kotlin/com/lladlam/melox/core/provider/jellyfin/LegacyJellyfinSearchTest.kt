package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test

class LegacyJellyfinSearchTest {
    @Test fun officialUpgradePreservesExistingRoutesAndEnablesOnlyItsOwnLyricRoute() {
        val older = "d4ad98bcd0f98bcee9605facf899b2c8b28a9be19838aa8cb2978bb9e59bb71f"
        val release = "8db3db14eab3fe17e108b978a0c55990141a6793d06ea643cfa43b071e344b4f"
        val unknown = "0".repeat(64)
        val migration = LegacyJellyfinSearch
        for (route in listOf(migration.binding, migration.favorites, migration.playlistWrites, migration.playback)) {
            assertTrue(route.isTrusted(older))
            assertTrue(route.isTrusted(release))
            assertFalse(route.isTrusted(unknown))
        }
        assertTrue(migration.lyrics.isTrusted(release))
        assertTrue(migration.downloads.isTrusted(release))
        assertFalse(migration.downloads.isTrusted(older))
        assertFalse(migration.downloads.isTrusted(unknown))
        assertFalse(migration.downloads.approved(release))
        assertFalse(migration.lyrics.isTrusted(older))
        assertFalse(migration.lyrics.isTrusted(unknown))
        assertFalse(migration.lyrics.approved(release))
        assertTrue(migration.hasExplicitFavoriteState(release))
        assertTrue(migration.hasExplicitFavoriteState(older))
        assertFalse(migration.hasExplicitFavoriteState(unknown))
    }

    @Test fun lyricsCacheChangesWhenEitherSessionOriginOrPackageChanges() {
        fun fingerprint(legacy: String? = "legacy-1", archive: String? = "archive-1", origin: String? = "http://192.168.1.42/", account: String? = "lease-1") =
            LegacyJellyfinSearch.lyricsScopeFingerprint(legacy, archive, origin, account)
        assertEquals(fingerprint(), fingerprint())
        assertEquals(6, setOf(fingerprint(), fingerprint(legacy = "legacy-2"), fingerprint(archive = "archive-2"),
            fingerprint(origin = "http://192.168.1.43/"), fingerprint(account = "lease-2"), fingerprint(account = null)).size)
        assertFalse(fingerprint(legacy = "x", archive = "yz") == fingerprint(legacy = "xy", archive = "z"))
    }

    @Test fun oldLyricsAreEmptyWithoutAnApprovedPluginAndKeepTheLegacyId() = runBlocking {
        val provider = JellyfinProvider({ error("looked up a session without a plugin context") }, OkHttpClient())
        val id = MusicResourceId(MusicSource.Jellyfin, "item-1")
        assertEquals(id, LegacyJellyfinSearch.legacyId(LegacyJellyfinSearch.pluginId(id)))
        assertTrue(provider.lyrics(MusicTrack(id, "Title", emptyList())).lines.isEmpty())
        assertTrue(provider.lyrics(MusicTrack(MusicResourceId(MusicSource.Netease, "123"), "Wrong source", emptyList())).lines.isEmpty())
    }

    @Test fun matchesOnlyTheSameServerPathAndAccount() {
        val session = JellyfinSession("http://192.168.1.42:8096/media/", "fixture", "user1")
        assertTrue(LegacyJellyfinSearch.sameLibrary(session, "user1", "http://192.168.1.42:8096/media"))
        assertFalse(LegacyJellyfinSearch.sameLibrary(session, "user2", session.baseUrl))
        assertFalse(LegacyJellyfinSearch.sameLibrary(session, "user1", "http://192.168.1.42:8096/other"))
        assertFalse(LegacyJellyfinSearch.sameLibrary(session, "user1", "http://192.168.1.43:8096/media"))
        assertFalse(LegacyJellyfinSearch.sameLibrary(session.copy(accessToken = ""), "user1", session.baseUrl))
    }

    @Test fun playlistDetailKeepsTheOriginalPageOffset() {
        assertEquals(LegacyJellyfinSearch.DetailWindow(5..6, 100, 0, 200), LegacyJellyfinSearch.detailWindow(3, 200))
        assertEquals(LegacyJellyfinSearch.DetailWindow(2..2, 80, 0, 80), LegacyJellyfinSearch.detailWindow(2, 80))
        assertEquals(LegacyJellyfinSearch.DetailWindow(2..3, 100, 7, 107), LegacyJellyfinSearch.detailWindow(2, 107))
        assertEquals(LegacyJellyfinSearch.DetailWindow(2..4, 100, 99, 199), LegacyJellyfinSearch.detailWindow(2, 199))
        assertThrows(IllegalArgumentException::class.java) { LegacyJellyfinSearch.detailWindow(Int.MAX_VALUE, 200) }
    }

    @Test fun fallsBackOnlyBeforeDispatch() = runBlocking {
        var attempts = 0
        val send: suspend () -> Unit = { attempts++ }
        assertFalse(LegacyJellyfinSearch.dispatchWrite({ false }, send))
        assertFalse(LegacyJellyfinSearch.dispatchWrite({ error("account unavailable") }, send))
        assertEquals(0, attempts)
        assertTrue(LegacyJellyfinSearch.dispatchWrite({ true }, send))
        assertEquals(1, attempts)
    }

    @Test fun propagatesUncertainWriteAndCancellation() {
        val failure = java.io.IOException("response lost")
        val cancellation = CancellationException()
        assertSame(failure, assertThrows(java.io.IOException::class.java) {
            runBlocking { LegacyJellyfinSearch.dispatchWrite({ true }) { throw failure } }
        })
        assertSame(cancellation, assertThrows(CancellationException::class.java) {
            runBlocking { LegacyJellyfinSearch.dispatchWrite({ throw cancellation }) { error("dispatched") } }
        })
    }
}
