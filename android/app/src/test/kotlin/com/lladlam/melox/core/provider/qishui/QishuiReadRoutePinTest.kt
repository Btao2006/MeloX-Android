package com.lladlam.melox.core.provider.qishui

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class QishuiReadRoutePinTest {
    @Test fun firstPagePcFallbackDoesNotRetryCarOnNextPage() = runBlocking {
        val routes = QishuiReadRoutePin<String, String>({ "A" }, { 1L })
        val calls = mutableListOf<String>()
        suspend fun load(page: Int) = routes.read("playlist", page, "A", hasCar = true, canFallbackToPc = true,
            car = {
                calls += "car-$page"
                if (page == 1) throw IOException("Fixture unavailable")
                "car-$page"
            },
            pc = { calls += "pc-$page"; "pc-$page" },
        )
        assertEquals("pc-1", load(1))
        assertEquals("pc-2", load(2))
        assertEquals(listOf("car-1", "pc-1", "pc-2"), calls)
    }

    @Test fun subsequentCarFailureDoesNotMixPcRows() = runBlocking {
        val routes = QishuiReadRoutePin<String, String>({ "A" }, { 1L })
        var pcCalls = 0
        val failure = IOException("Fixture connection dropped")
        suspend fun load(page: Int) = routes.read("playlist", page, "A", hasCar = true, canFallbackToPc = true,
            car = { if (page == 2) throw failure else "car-$page" },
            pc = { pcCalls++; "pc-$page" },
        )
        assertEquals("car-1", load(1))
        assertSame(failure, runCatching { load(2) }.exceptionOrNull())
        assertEquals(0, pcCalls)
    }

    @Test fun accountOrDeviceChangeDoesNotReuseAReadRoute() = runBlocking {
        var account = "A"
        var revision = 1L
        var calls = 0
        val routes = QishuiReadRoutePin<String, String>({ account }, { revision })
        suspend fun load(key: String, page: Int) = routes.read(key, page, account, hasCar = true, canFallbackToPc = true,
            car = { calls++; "car-$page" }, pc = { calls++; "pc-$page" },
        )
        load("library", 1)
        revision++
        assertTrue(runCatching { load("library", 2) }.exceptionOrNull() is IllegalStateException)
        load("playlist", 1)
        account = "B"
        assertTrue(runCatching { load("playlist", 2) }.exceptionOrNull() is IllegalStateException)
        assertEquals(2, calls)
    }

    @Test fun carOnlyFailureAndCancelledReadDoNotFallThroughToPc() = runBlocking {
        val routes = QishuiReadRoutePin<String, String>({ "A" }, { 1L })
        val fixtureFailure = IOException()
        val cancelled = CancellationException()
        for ((failure, fallback) in listOf(fixtureFailure to false, cancelled to true)) {
            val observed = runCatching {
                routes.read("library", 1, "A", hasCar = true, canFallbackToPc = fallback,
                    car = { throw failure }, pc = { error("Must not attempt the other route") })
            }.exceptionOrNull()
            assertSame(failure, observed)
        }
    }

    @Test fun lackOfCarAccountRetainsOldPcListDirectPageRead() = runBlocking {
        val routes = QishuiReadRoutePin<String, String>({ "A" }, { 1L })
        assertEquals("pc-2", routes.read("library", 2, "A", hasCar = false, canFallbackToPc = true,
            allowColdPcPage = true, car = { error("Must not attempt car") }, pc = { "pc-2" }))
    }
}
