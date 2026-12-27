package com.lladlam.melox.core.music.provider

import android.content.SharedPreferences
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId

/** Old native/plugin preference keys are two views of one whitelist. Normalize the union only:
 * a plugin-only list is not an empty list and must never acquire a legacy account by default. */
internal class UnifiedSourcePreferences(
    private val prefs: SharedPreferences,
    private val selected: () -> SourceId,
) {
    private companion object {
        const val Enabled = "unified_enabled"
        const val Fallback = "automatic_source_fallback"
        const val Natives = "unified_sources"
        const val Plugins = "unified_plugin_sources"
        val lock = Any()
    }

    fun enabled(): Boolean = prefs.getBoolean(Enabled, false)
    fun automaticFallbackEnabled(): Boolean = enabled() && prefs.getBoolean(Fallback, false)

    fun setEnabled(on: Boolean) = synchronized(lock) {
        val edit = prefs.edit().putBoolean(Enabled, on)
        // Don't override an existing explicit list (including a plugin-only legacy list).
        if (on && storedIds().isEmpty()) writeIds(edit, normalize(emptySet()))
        if (!on) edit.putBoolean(Fallback, false)
        edit.apply()
    }

    fun setAutomaticFallbackEnabled(on: Boolean) = synchronized(lock) {
        prefs.edit().putBoolean(Fallback, on && enabled()).apply()
    }

    private fun normalize(ids: Set<SourceId>): Set<SourceId> = ids.ifEmpty {
        val current = selected()
        // A hidden built-in continues to follow the legacy picker default; a custom ID never does.
        setOf(if (current.builtIn?.catalogPolicy?.visibleInPicker == false) SourceId.fromBuiltIn(MusicSource.Netease) else current)
    }

    fun sourceIds(): Set<SourceId> = synchronized(lock) { normalize(storedIds()) }

    private fun storedIds(): Set<SourceId> {
        val ids = linkedSetOf<SourceId>()
        for (raw in prefs.getStringSet(Natives, null).orEmpty()) {
            SourceId.parse(raw)?.takeIf { it.builtIn?.catalogPolicy?.visibleInPicker == true }?.let(ids::add)
        }
        for (raw in prefs.getStringSet(Plugins, null).orEmpty()) {
            SourceId.parse(raw)?.takeIf { it.builtIn == null }?.let(ids::add)
        }
        return ids
    }

    private fun writeIds(editor: SharedPreferences.Editor, ids: Set<SourceId>) {
        editor.putStringSet(Natives, ids.filter { it.builtIn != null }.mapTo(linkedSetOf()) { it.value })
            .putStringSet(Plugins, ids.filter { it.builtIn == null }.mapTo(linkedSetOf()) { it.value })
    }

    private fun save(ids: Set<SourceId>): Set<SourceId> = normalize(ids).also {
        val edit = prefs.edit()
        writeIds(edit, it)
        edit.apply()
    }

    fun setNativeSources(sources: Set<MusicSource>) {
        synchronized(lock) {
            val ids = sourceIds().filterTo(linkedSetOf()) { it.builtIn == null }
            sources.filter { it.catalogPolicy.visibleInPicker }.mapTo(ids, SourceId::fromBuiltIn)
            save(ids)
        }
    }

    fun setNativeEnabled(source: MusicSource, on: Boolean): Set<SourceId> = synchronized(lock) {
        val ids = sourceIds().toMutableSet()
        val id = SourceId.fromBuiltIn(source)
        if (on && source.catalogPolicy.visibleInPicker) ids.add(id) else ids.remove(id)
        save(ids)
    }

    fun setPluginEnabled(source: SourceId, on: Boolean) {
        require(source.builtIn == null)
        synchronized(lock) {
            val ids = sourceIds().toMutableSet()
            if (on) {
                require(source in ids || ids.count { it.builtIn == null } < 32)
                ids.add(source)
            } else ids.remove(source)
            save(ids)
        }
    }
}
