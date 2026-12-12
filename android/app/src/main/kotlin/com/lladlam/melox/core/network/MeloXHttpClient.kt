package com.lladlam.melox.core.network

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.Cache
import okhttp3.OkHttpClient

/** One process-wide connection pool, dispatcher and bounded HTTP cache. */
object MeloXHttpClient {
    private val base = OkHttpClient.Builder()
        .addInterceptor(MeloXUsageInterceptor())
        .addInterceptor(RetryInterceptor())
        // 上游 0.6.1（0cc0d0f）：显式超时，避免某个请求把整条链路拖死。
        .callTimeout(20, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var client: OkHttpClient = base

    val shared: OkHttpClient
        get() = client

    /** For user-installed source scripts and media only; never shares account cookies. */
    val thirdPartyAndMedia: OkHttpClient by lazy {
        RestrictedHttpClient.create(
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build(),
        )
    }

    fun initialize(context: Context) {
        if (client.cache != null) return
        synchronized(this) {
            if (client.cache != null) return
            val directory = File(context.applicationContext.cacheDir, "melox_http")
            MeloXNetworkUsage.initialize(context.applicationContext)
        client = base.newBuilder()
                .cache(Cache(directory, HTTP_CACHE_BYTES))
                .build()
        }
    }

    fun clearCache() {
        client.cache?.evictAll()
    }

    private const val HTTP_CACHE_BYTES = 64L * 1024L * 1024L
}
