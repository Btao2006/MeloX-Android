package com.lladlam.melox.core.music.provider

import android.content.Context
import android.content.SharedPreferences
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId

/**
 * Provider selection is local-only. Cross-provider aggregation is deliberately
 * opt-in and defaults to disabled. Even after the global experiment switch is
 * enabled, the source whitelist defaults to the current provider only; MeloX
 * never silently fans a request out to every installed provider.
 */
object MusicProviderSelectionStore {
    private val selectionRevision = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val changes: kotlinx.coroutines.flow.StateFlow<Long> = selectionRevision
    private const val PreferencesName = "melox_music_providers"
    private const val KeySelectedSource = "selected_source"
    private const val KeySelectedSourceId = "selected_source_id"

    private fun preferences(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    fun selectedSourceId(context: Context): SourceId = selectedSourceId(preferences(context))

    private fun selectedSourceId(preferences: SharedPreferences): SourceId =
        preferences.getString(KeySelectedSourceId, null)?.let(SourceId::parse)
            ?: SourceId.fromBuiltIn(selectedSource(preferences))

    internal fun unifiedPreferences(preferences: SharedPreferences) =
        UnifiedSourcePreferences(preferences) { selectedSourceId(preferences) }

    private fun unified(context: Context) = unifiedPreferences(preferences(context))

    fun setSelectedSourceId(context: Context, source: SourceId) {
        source.builtIn?.let { setSelectedSource(context, it); return }
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE).edit()
            .putString(KeySelectedSourceId, source.value).apply()
        selectionRevision.value = selectionRevision.value + 1
    }
    fun unifiedSourceIds(context: Context): Set<SourceId> = unified(context).sourceIds()

    fun setUnifiedPluginEnabled(context: Context, source: SourceId, enabled: Boolean) {
        unified(context).setPluginEnabled(source, enabled)
    }

    /** Keep optional providers visible so their setup/login screen is reachable. */
    fun visibleSources(): List<MusicSource> =
        MusicSource.entries.filter { it.catalogPolicy.visibleInPicker }

    fun selectedSource(context: Context): MusicSource = selectedSource(preferences(context))

    private fun selectedSource(preferences: SharedPreferences): MusicSource {
        // SourceId is the authoritative selection. Older installs/test migrations
        // can leave the legacy field behind; reading one at startup and the other
        // on resume silently switches providers and discards source-keyed pages.
        val stored = SourceId.parse(preferences.getString(KeySelectedSourceId, null).orEmpty())?.builtIn
            ?: MusicSource.fromStorageValue(preferences.getString(KeySelectedSource, null))
        return stored
            .takeIf { it in visibleSources() }
            ?: MusicSource.Netease
    }

    fun setSelectedSource(context: Context, source: MusicSource) {
        context.applicationContext
            .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit()
            .putString(KeySelectedSource, source.storageValue)
            .putString(KeySelectedSourceId, source.storageValue)
            .apply()
        selectionRevision.value = selectionRevision.value + 1
    }

    fun unifiedEnabled(context: Context): Boolean = unified(context).enabled()

    fun setUnifiedEnabled(context: Context, enabled: Boolean) = unified(context).setEnabled(enabled)

    fun automaticFallbackEnabled(context: Context): Boolean = unified(context).automaticFallbackEnabled()

    fun setAutomaticFallbackEnabled(context: Context, enabled: Boolean) =
        unified(context).setAutomaticFallbackEnabled(enabled)

    /** Native-only view for old settings screens, never a default source for a plugin selection. */
    fun unifiedSources(context: Context): Set<MusicSource> =
        unifiedSourceIds(context).mapNotNullTo(linkedSetOf()) { it.builtIn }

    fun setUnifiedSources(context: Context, sources: Set<MusicSource>) =
        unified(context).setNativeSources(sources)

    fun setUnifiedSourceEnabled(context: Context, source: MusicSource, enabled: Boolean): Set<MusicSource> =
        unified(context).setNativeEnabled(source, enabled).mapNotNullTo(linkedSetOf()) { it.builtIn }
}
