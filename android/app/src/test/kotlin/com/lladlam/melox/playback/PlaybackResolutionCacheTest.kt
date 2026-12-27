package com.lladlam.melox.playback

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackResolutionCacheTest {
    @Test
    fun aWaitingCallerCannotRetireTheSharedResolution() {
        val cache = PlaybackResolutionCache<String, String>(4, { false }, waitTimeoutMs = 25)
        val executor = Executors.newSingleThreadExecutor()
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val calls = AtomicInteger()
        try {
            val first = executor.submit<String> {
                cache.getOrResolve("track") {
                    calls.incrementAndGet()
                    entered.countDown()
                    check(finish.await(5, TimeUnit.SECONDS))
                    "original"
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            repeat(2) {
                assertThrows(IOException::class.java) {
                    cache.getOrResolve("track") { calls.incrementAndGet(); "duplicate" }
                }
            }
            assertEquals(1, calls.get())
            finish.countDown()
            assertEquals("original", first.get(5, TimeUnit.SECONDS))
            assertEquals("original", cache.getOrResolve("track") { error("unexpected fetch") })
        } finally {
            finish.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun invalidatedOwnerCannotOverwriteAFreshResolution() {
        val cache = PlaybackResolutionCache<String, String>(4, { false }, waitTimeoutMs = 100)
        val executor = Executors.newSingleThreadExecutor()
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        try {
            cache.getOrResolve("other") { "untouched" }
            val obsolete = executor.submit {
                assertThrows(IOException::class.java) {
                    cache.getOrResolve("track") {
                        entered.countDown()
                        check(finish.await(5, TimeUnit.SECONDS))
                        "stale"
                    }
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            cache.invalidate { it == "track" }
            assertNull(cache.cached("track"))
            assertEquals("fresh", cache.getOrResolve("track") { "fresh" })
            finish.countDown()
            obsolete.get(5, TimeUnit.SECONDS)
            assertEquals("fresh", cache.cached("track"))
            assertEquals("untouched", cache.cached("other"))
        } finally {
            finish.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun ownerFailureReleasesTheKeyAndExpiredValuesAreRefetched() {
        var expire = false
        val cache = PlaybackResolutionCache<String, String>(4, { it == "first" && expire }, waitTimeoutMs = 100)
        assertThrows(IOException::class.java) {
            cache.getOrResolve("track") { throw IOException("offline") }
        }
        assertNull(cache.cached("track"))
        assertEquals("first", cache.getOrResolve("track") { "first" })
        expire = true
        assertEquals("second", cache.getOrResolve("track") { "second" })
    }
}
