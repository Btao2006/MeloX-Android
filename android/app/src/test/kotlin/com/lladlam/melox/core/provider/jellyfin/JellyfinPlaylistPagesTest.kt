package com.lladlam.melox.core.provider.jellyfin

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class JellyfinPlaylistPagesTest {
    private class PluginUnavailable : Exception()

    @Test fun losingPluginOnSecondPageRestartsFromPageOne() = runBlocking {
        val calls = mutableListOf<String>()
        val result = readJellyfinScopedPages<String, List<String>>(
            sessionCurrent = { true }, collect = { read -> listOf(read(1), read(2)) },
            reviewed = { collect ->
                try {
                    collect { page ->
                        calls += "plugin:$page"
                        if (page == 2) throw PluginUnavailable()
                        "plugin-only"
                    }
                } catch (_: PluginUnavailable) { null }
            },
            native = { page -> calls += "native:$page"; "native-$page" },
        )
        assertEquals(listOf("native-1", "native-2"), result)
        assertEquals(listOf("plugin:1", "plugin:2", "native:1", "native:2"), calls)
    }

    @Test fun switchBetweenNativePagesRejectsCollectionBeforeReadingNextPage() = runBlocking {
        var sameSession = true
        val calls = mutableListOf<Int>()
        val failure = runCatching {
            readJellyfinScopedPages<Int, List<Int>>(
                sessionCurrent = { sameSession }, reviewed = { null },
                collect = { read ->
                    val first = read(1)
                    sameSession = false
                    listOf(first, read(2))
                },
                native = { calls += it; it },
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals(listOf(1), calls)
    }

    @Test fun switchDuringPluginReadCannotFallBackToOtherLibrary() = runBlocking {
        var sameSession = true
        val calls = mutableListOf<Int>()
        val failure = runCatching {
            readJellyfinScopedPages<Int, Int>(
                sessionCurrent = { sameSession }, collect = { it(1) },
                reviewed = { collect ->
                    // The actual reviewed read discards a result when its session guard expires.
                    try { collect { sameSession = false; 1 } } catch (_: IllegalStateException) { null }
                },
                native = { calls += it; it },
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertTrue(calls.isEmpty())
    }

    @Test fun freshReadCanUseReinstalledPlugin() = runBlocking {
        var enabled = false
        var selections = 0
        suspend fun readAll() = readJellyfinScopedPages<String, List<String>>(
            sessionCurrent = { true }, collect = { read -> listOf(read(1), read(2)) },
            reviewed = { collect ->
                selections++
                if (enabled) collect { "plugin-$it" } else null
            },
            native = { "native-$it" },
        )
        assertEquals(listOf("native-1", "native-2"), readAll())
        enabled = true
        assertEquals(listOf("plugin-1", "plugin-2"), readAll())
        assertEquals(2, selections)
    }

    @Test fun cancellationIsNotRetriedOnTheOtherTransport() = runBlocking {
        val cancelled = CancellationException()
        val failure = runCatching {
            readJellyfinScopedPages<Int, Int>(
                sessionCurrent = { true }, collect = { it(1) },
                reviewed = { throw cancelled }, native = { error("unexpected retry") },
            )
        }.exceptionOrNull()
        assertSame(cancelled, failure)
    }
}
