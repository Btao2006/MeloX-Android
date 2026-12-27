package com.lladlam.melox.core.plugin

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

class PluginMarketOnlineTest {
    @Test fun verifyPublishedPackages() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("marketOnline") == "true")
        runBlocking(Dispatchers.IO) {
            val entries = PluginMarket.list()
            check(entries.isNotEmpty())
            for (entry in entries) {
                val archive = PluginMarket.download(entry)
                check(runCatching { PluginMarket.verify(entry, archive.copyOf(archive.size - 1)) }.isFailure)
                check(runCatching { PluginMarket.verify(entry.copy(name = "mismatch"), archive) }.isFailure)
                println("MARKET PASS ${entry.source.value} ${entry.version} ${archive.size}")
            }
        }
    }
}
