package com.lladlam.melox.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource

/** Route on the original identity, then resolve before either byte source sees a DataSpec. */
@OptIn(UnstableApi::class)
internal class ResolvedMediaSources(
    private val cached: DataSource.Factory,
    private val uncached: DataSource.Factory,
    internal val resolver: ResolvingDataSource.Resolver,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = PluginCacheRoutingDataSource(this)

    fun createRoute(guarded: Boolean): DataSource = (if (guarded) uncached else cached).createDataSource()

    companion object {
        fun create(cache: Cache, upstream: DataSource.Factory, resolver: ResolvingDataSource.Resolver) =
            ResolvedMediaSources(
                CacheDataSource.Factory()
                    .setCache(cache)
                    .setUpstreamDataSourceFactory(upstream)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR),
                upstream,
                resolver,
            )
    }
}
