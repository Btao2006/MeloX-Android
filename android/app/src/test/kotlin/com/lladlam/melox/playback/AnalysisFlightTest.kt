package com.lladlam.melox.playback

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AnalysisFlightTest {
    @Test fun cancelledOutgoingBDoesNotCancelIncomingBOrDeleteItsFile() = runBlocking {
        val files = AnalysisFiles()
        val path = File.createTempFile("analysis", ".media")
        val decode = AnalysisFlight<String, String>()
        val owner = async(start = UNDISPATCHED) {
            files.acquire(path) { path.writeText("B") }.use {
                decode.run("B") { awaitCancellation() }
            }
        }
        var retries = 0
        val waiters = List(2) {
            async(start = UNDISPATCHED) {
                files.acquire(path) { error("duplicate download") }.use { lease ->
                    decode.run("B") {
                        retries++
                        kotlinx.coroutines.yield()
                        lease.file.readText()
                    }
                }
            }
        }
        owner.cancelAndJoin()
        assertTrue(owner.isCancelled)
        waiters.forEach { assertEquals("B", it.await()) }
        assertEquals(1, retries)
        assertFalse(path.exists())
    }

    @Test fun waiterCancellationLeavesOwnerAndOtherWaiterAlone() = runBlocking {
        val flight = AnalysisFlight<String, Int>()
        val gate = CompletableDeferred<Int>()
        val owner = async(start = UNDISPATCHED) { flight.run("B") { gate.await() } }
        val first = async(start = UNDISPATCHED) { flight.run("B") { error("unexpected") } }
        val second = async(start = UNDISPATCHED) { flight.run("B") { error("unexpected") } }
        first.cancelAndJoin()
        gate.complete(7)
        assertTrue(first.isCancelled)
        assertEquals(7, owner.await())
        assertEquals(7, second.await())
    }

    @Test fun ordinaryFailureSharedWithoutRetryAndNextCallFresh() = runBlocking {
        val flight = AnalysisFlight<String, Int>()
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val jobs = List(2) { async(start = UNDISPATCHED) {
            runCatching { flight.run("B") { calls++; gate.await(); throw IOException() } }.exceptionOrNull()
        } }
        gate.complete(Unit)
        jobs.forEach { assertTrue(it.await() is IOException) }
        assertEquals(1, calls)
        assertEquals(8, flight.run("B") { 8 })
    }

    @Test fun cancelledWriterRelinquishesFileBeforeNewWriter() = runBlocking {
        val files = AnalysisFiles()
        val path = File.createTempFile("analysis", ".media")
        val owner = async(start = UNDISPATCHED) { files.acquire(path) { awaitCancellation() } }
        val next = async(start = UNDISPATCHED) { files.acquire(path) { path.writeText("fresh") } }
        owner.cancelAndJoin()
        next.await().use { assertEquals("fresh", it.file.readText()) }
        assertFalse(path.exists())
    }
}
