package com.lladlam.melox.playback

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.lladlam.melox.core.network.MeloXCountedDataSourceFactory
import com.lladlam.melox.core.network.MeloXNetworkCategory
import com.lladlam.melox.core.network.MeloXNetworkUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolvedMediaSourcesTest {
    private class Probe(val readAction: () -> Int = { -1 }) : DataSource {
        override fun open(dataSpec: DataSpec) = 0L
        override fun read(buffer: ByteArray, offset: Int, length: Int) = readAction()
        override fun getUri(): Uri? = null
        override fun close() = Unit
        override fun addTransferListener(transferListener: TransferListener) = Unit
    }

    @Test fun routingFactoryDoesNotCreateOrOpenInputsUntilNeeded() {
        val created = mutableListOf<String>()
        val sources = ResolvedMediaSources(
            DataSource.Factory { created += "cache"; Probe() },
            DataSource.Factory { created += "direct"; Probe() },
        ) { it }
        assertTrue(sources.createDataSource() is PluginCacheRoutingDataSource)
        assertTrue(created.isEmpty())
        assertTrue(sources.createRoute(guarded = false) is Probe)
        assertEquals(listOf("cache"), created)
        assertTrue(sources.createRoute(guarded = true) is Probe)
        assertEquals(listOf("cache", "direct"), created)
    }

    @Test fun anAccountBoundResultBypassesCacheAndAReadRevokedInFlightIsDiscarded() {
        var current = true
        val request = NativeMediaRequest { current }
        assertTrue(bypassResolvedMediaCache(request))
        assertTrue(!bypassResolvedMediaCache(null))
        assertEquals(1, request.checked { 1 })
        assertTrue(runCatching { request.checked { current = false; 1 } }.exceptionOrNull() is java.io.IOException)
        assertTrue(runCatching { request.checked { error("must not read") } }.exceptionOrNull() is java.io.IOException)
    }

    @Test fun prefetchScopeIsLimitedToUpstreamReads() {
        val reads = mutableListOf<MeloXNetworkCategory?>()
        val factory = MeloXCountedDataSourceFactory(
            DataSource.Factory { Probe { reads += MeloXNetworkUsage.currentScope(); 1 } },
            MeloXNetworkCategory.Prefetch, scopeOnly = true,
        )
        val source = factory.createDataSource()
        assertNull(MeloXNetworkUsage.currentScope())
        assertEquals(1, source.read(ByteArray(1), 0, 1))
        assertEquals(listOf(MeloXNetworkCategory.Prefetch), reads)
        assertNull(MeloXNetworkUsage.currentScope())
    }
}
