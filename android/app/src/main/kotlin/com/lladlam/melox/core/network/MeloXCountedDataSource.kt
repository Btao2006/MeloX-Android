package com.lladlam.melox.core.network

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * 包住 media3 的 [DataSource] 计流量。
 *
 *  · 播放：`category = Playback`，每次 `read()` 都记到 Playback（除非外层标了 scope）；
 *  · 预下载：`scopeOnly = true`，自己不计数，只把读取期间的线程标成 Prefetch，
 *    让里层真正的 HTTP DataSource 归到 Prefetch —— 这样同一份字节不会被算两次。
 */
class MeloXCountedDataSourceFactory(
    private val delegate: DataSource.Factory,
    private val category: MeloXNetworkCategory,
    private val scopeOnly: Boolean = false,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = Counted(delegate.createDataSource(), category, scopeOnly)

    private class Counted(
        private val delegate: DataSource,
        private val category: MeloXNetworkCategory,
        private val scopeOnly: Boolean,
    ) : DataSource {
        override fun addTransferListener(transferListener: TransferListener) {
            delegate.addTransferListener(transferListener)
        }

        @Throws(IOException::class)
        override fun open(dataSpec: DataSpec): Long = delegate.open(dataSpec)

        @Throws(IOException::class)
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (scopeOnly) {
                return MeloXNetworkUsage.withScope(category) { delegate.read(buffer, offset, length) }
            }
            val read = delegate.read(buffer, offset, length)
            if (read > 0) {
                MeloXNetworkUsage.record(MeloXNetworkUsage.currentScope() ?: category, read.toLong())
            }
            return read
        }

        override fun getUri(): Uri? = delegate.uri

        @Throws(IOException::class)
        override fun close() = delegate.close()

        override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders
    }
}
