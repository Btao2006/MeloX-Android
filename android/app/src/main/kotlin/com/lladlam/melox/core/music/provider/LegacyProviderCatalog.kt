package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import okhttp3.OkHttpClient

/** Composition only. Platform clients, sessions and cache invalidation belong to each legacy adapter. */
internal class LegacyProviderEnvironment(val context: Context, val httpClient: OkHttpClient,
    val forPlayback: Boolean, val alternatives: (MusicSource) -> List<MusicProvider>)

internal class LegacyProviderRegistration(
    val source: MusicSource,
    val construct: LegacyProviderEnvironment.() -> MusicProvider,
    val playbackScope: (Context) -> PlaybackCacheScope,
    val account: (Context) -> SourceAccountLifecycle,
    val reviewedMediaAccount: ((Context) -> ReviewedMediaAccount)? = null,
    val clearPlaybackAccount: ((Context) -> Unit)? = null,
    val linkedLanPlayback: LinkedLanPlaybackAdapter? = null,
    val playbackSessionMode: ((Context) -> PlaybackSessionMode)? = null,
    val indexedFavoriteUri: ((Context, String) -> String?)? = null,
)

internal class LegacyProviderCatalog(registrations: List<LegacyProviderRegistration>) {
    private val entries = registrations.associateBy { it.source }
    init { require(entries.size == registrations.size) { "duplicate compatibility source" } }

    fun account(context: Context, source: MusicSource): SourceAccountLifecycle =
        entries.getValue(source).account(context)

    fun reviewedMediaAccount(context: Context, source: MusicSource) = entries[source]?.reviewedMediaAccount?.invoke(context)

    fun clearPlaybackAccounts(context: Context) {
        entries.values.forEach { it.clearPlaybackAccount?.invoke(context) }
    }

    /** Read a native index hint only for the exact built-in registration; never open the URI. */
    fun indexedFavoriteUri(context: Context, id: MusicResourceId): String? =
        entries[id.sourceId.builtIn]?.indexedFavoriteUri?.invoke(context, id.value)

    fun linkedLanPlayback(source: MusicSource) = entries[source]?.linkedLanPlayback

    fun playbackSessionMode(source: MusicSource) = entries[source]?.playbackSessionMode

    fun factories(env: LegacyProviderEnvironment): Map<MusicSource, () -> MusicProvider> =
        entries.mapValues { (_, registration) -> { registration.construct(env) } }

    fun playbackCacheScopes(context: Context): Map<SourceId, () -> PlaybackCacheScope> = entries.values.associate { registration ->
        SourceId.fromBuiltIn(registration.source) to { registration.playbackScope(context) }
    }
}
