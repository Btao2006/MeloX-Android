package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.MusicPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseSearchPagesTest {
    @Test fun latePluginDoesNotTakeOverAnExistingNativePageRun() = runBlocking {
        var slot: String? = null
        val route = NeteaseSearchPages<String, String>({ slot }) { _, _, _, _, _ -> error("unexpected plugin search") }
        val native = MusicPage(listOf("native"), 1, 25)
        assertEquals(native, route.load("q", 1, 25) { native })
        slot = "new"
        assertEquals(native.copy(page = 2), route.load("q", 2, 25) { native.copy(page = 2) })
    }

    @Test fun pluginWindowKeepsEmptyPageAndItsOwnWidth() = runBlocking {
        val calls = mutableListOf<Pair<Int, Int>>()
        val route = NeteaseSearchPages<String, Int>({ "stable" }) { _, _, index, size, current ->
            assertTrue(current())
            calls += index to size
            MusicPage(emptyList(), index, size)
        }
        for (page in 1..2) {
            val result = route.load("q", page, 25) { error("unexpected native search") }
            assertTrue(result.items.isEmpty())
            assertEquals(20, result.pageSize)
        }
        assertEquals(listOf(1 to 20, 2 to 20), calls)
    }

    @Test fun pluginOrAccountChangeRequiresPageOne() {
        for (replacement in listOf("new-slot", null)) {
            var slot: String? = "first-slot"
            val route = NeteaseSearchPages<String, Int>({ slot }) { _, _, page, size, _ ->
                MusicPage(listOf(1), page, size)
            }
            runBlocking {
                route.load("q", 1, 25) { error("unexpected native search") }
                slot = replacement
                assertThrows(IllegalStateException::class.java) {
                    runBlocking { route.load("q", 2, 25) { throw AssertionError("cross-provider fallback") } }
                }
            }
        }
    }

    @Test fun initialPluginFailureFallsBackButCancellationNeverDoes() {
        var cancel = false
        val route = NeteaseSearchPages<String, Int>({ "plugin" }) { _, _, _, _, _ ->
            if (cancel) throw CancellationException("cancel")
            else error("offline")
        }
        runBlocking {
            val native = MusicPage(listOf(7), 1, 25)
            assertEquals(native, route.load("q", 1, 25) { native })
        }
        cancel = true
        assertThrows(CancellationException::class.java) {
            runBlocking { route.load("q", 1, 25) { throw AssertionError("cancelled native search") } }
        }
    }

    @Test fun pluginContinuationFailureDoesNotFetchANativeContinuation() {
        val route = NeteaseSearchPages<String, Int>({ "plugin" }) { _, _, page, size, _ ->
            if (page > 1) throw java.io.IOException("offline")
            MusicPage(listOf(1), page, size)
        }
        assertThrows(java.io.IOException::class.java) {
            runBlocking {
                route.load("q", 1, 25) { throw AssertionError("cross-provider fallback") }
                route.load("q", 2, 25) { throw AssertionError("cross-provider fallback") }
            }
        }
    }
}
