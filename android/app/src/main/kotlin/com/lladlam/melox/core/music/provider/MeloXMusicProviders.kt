package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.network.MeloXHttpClient
import okhttp3.OkHttpClient

/** Creates provider instances that all read their authentication state locally. */
object MeloXMusicProviders {
    private val dynamicProviders = DynamicMusicProviders()
    // Share live registrations without exposing any legacy provider factories.
    val pluginsOnly = MusicProviderRegistry(
        providers = emptyList(),
        dynamic = dynamicProviders,
        awaitDynamicReady = { com.lladlam.melox.core.plugin.MeloXPlugins.awaitRestored() },
    )

    @Volatile
    private var sharedRegistry: MusicProviderRegistry? = null

    fun create(
        context: Context,
        httpClient: OkHttpClient = MeloXHttpClient.shared,
    ): MusicProviderRegistry {
        val appContext = context.applicationContext
        if (httpClient !== MeloXHttpClient.shared) return buildRegistry(appContext, httpClient)
        return sharedRegistry ?: synchronized(this) {
            sharedRegistry ?: buildRegistry(appContext, httpClient).also { sharedRegistry = it }
        }
    }

    /** Registry reserved for URL resolution and quality probing. */
    fun createPlayback(
        context: Context,
        httpClient: OkHttpClient = MeloXHttpClient.shared,
    ): MusicProviderRegistry = buildRegistry(context.applicationContext, httpClient, forPlayback = true)

    private fun buildRegistry(
        context: Context,
        httpClient: OkHttpClient,
        forPlayback: Boolean = false,
    ): MusicProviderRegistry {
        lateinit var registry: MusicProviderRegistry
        val environment = LegacyProviderEnvironment(context, httpClient, forPlayback) { excluded ->
            registry.compatibilityAlternatives(excluded)
        }
        registry = MusicProviderRegistry(
            providers = emptyList(),
            factories = legacyProviderCatalog.factories(environment),
            dynamic = dynamicProviders,
            awaitDynamicReady = { com.lladlam.melox.core.plugin.MeloXPlugins.awaitRestored() },
            playbackCacheScopes = if (forPlayback) legacyProviderCatalog.playbackCacheScopes(context) else emptyMap(),
        )
        return registry
    }
}
