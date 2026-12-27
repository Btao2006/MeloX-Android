package com.lladlam.melox.ui.library

import com.lladlam.melox.core.account.InMemorySharedPreferences
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MeloXPlaylistSortPreferenceTest {
    private val qq = SourceId.fromBuiltIn(MusicSource.QQMusic)
    private val plugin = requireNotNull(SourceId.parse("plugin:org.example.music"))

    @Test fun sourceAndPlaylistIdBothPartitionTheStoredChoice() {
        val prefs = InMemorySharedPreferences()
        val qqKey = meloXPlaylistSortPreferenceKey(qq, 42L)
        val pluginKey = meloXPlaylistSortPreferenceKey(plugin, 42L)
        val otherPlaylistKey = meloXPlaylistSortPreferenceKey(qq, 43L)

        prefs.edit()
            .putString(qqKey, "Title")
            .putString(pluginKey, "Artist")
            .apply()

        assertNotEquals(qqKey, pluginKey)
        assertNotEquals(qqKey, otherPlaylistKey)
        assertEquals("Title", prefs.getString(qqKey, null))
        assertEquals("Artist", prefs.getString(pluginKey, null))
        assertEquals(MeloXPlaylistSortMode.Title, MeloXPlaylistSortMode.valueOf(prefs.getString(qqKey, "Original")!!))
        assertEquals(MeloXPlaylistSortMode.Artist, MeloXPlaylistSortMode.valueOf(prefs.getString(pluginKey, "Original")!!))
        assertEquals(null, prefs.getString(otherPlaylistKey, null))
    }

    @Test fun missingSourceUsesTheNeteaseCompatibilityNamespace() {
        assertEquals(
            meloXPlaylistSortPreferenceKey(SourceId.fromBuiltIn(MusicSource.Netease), 42L),
            meloXPlaylistSortPreferenceKey(null, 42L),
        )
        assertEquals("library_playlist_sort:netease:42", meloXPlaylistSortPreferenceKey(null, 42L))
    }
}
