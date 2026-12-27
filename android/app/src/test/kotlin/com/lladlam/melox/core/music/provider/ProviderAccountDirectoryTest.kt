package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicSource
import org.junit.Assert.*
import org.junit.Test

class ProviderAccountDirectoryTest {
    @Test fun resolvesOnlyRequestedSourceAndReadsAreFreshWithoutCreatingPlaybackClients() {
        val calls = mutableListOf<String>()
        var current: String? = "first"
        val directory = ProviderAccountDirectory({ source ->
            calls += "resolve:${source.name}"
            SourceAccountLifecycle(source, { calls += "read"; AccountSummary(current != null,current) }, {
                calls += "clear"; current = null
            })
        })
        assertTrue(calls.isEmpty())
        assertEquals("first",directory.read(MusicSource.Local).accountId)
        current = "second"
        assertEquals("second",directory.read(MusicSource.Local).accountId)
        directory.clear(MusicSource.Local)
        assertFalse(directory.read(MusicSource.Local).loggedIn)
        assertEquals(listOf("resolve:Local","read","resolve:Local","read","resolve:Local","clear","resolve:Local","read"),calls)
    }
    @Test fun suppliedManagementAccountDoesNotTouchDefaultAndNeverRetriesClear() {
        var resolved = 0; var clearCalls = 0
        val directory = ProviderAccountDirectory({ resolved++; SourceAccountLifecycle(it,{ AccountSummary(false) },{}) },
            SourceAccountLifecycle(MusicSource.Netease, { AccountSummary(true,"live-profile") }, { clearCalls++; error("failed") }))
        assertEquals("live-profile",directory.read(MusicSource.Netease).accountId)
        assertThrows(IllegalStateException::class.java) { directory.clear(MusicSource.Netease) }
        assertEquals(1,clearCalls); assertEquals(0,resolved)
        assertFalse(directory.read(MusicSource.Local).loggedIn); assertEquals(1,resolved)
    }
    @Test fun wrongIdentityFailsBeforeEitherCallback() {
        var touched = false
        val directory = ProviderAccountDirectory({ SourceAccountLifecycle(MusicSource.Local, { touched = true; AccountSummary(true) }, { touched = true }) })
        assertThrows(IllegalStateException::class.java) { directory.read(MusicSource.Spotify) }
        assertThrows(IllegalStateException::class.java) { directory.clear(MusicSource.Spotify) }
        assertFalse(touched)
    }
}
