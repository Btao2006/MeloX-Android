package com.lladlam.melox.ui.player

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.LegacyLyricCatalogs
import org.junit.Assert.*
import org.junit.Test

class LegacyLyricAutoRoutesTest {
    private val defaults = listOf(LyricAutoSource.Current, LyricAutoSource.AmlL, LyricAutoSource.QQMusic,
        LyricAutoSource.Netease, LyricAutoSource.Kugou)
    private fun source(value: String) = requireNotNull(SourceId.parse(value))

    @Test fun omitOnlyTheCurrentHistoricalCatalogGroup() {
        for (native in MusicSource.entries) {
            val omit = when (native) {
                MusicSource.QQMusic -> LyricAutoSource.QQMusic
                MusicSource.Netease -> LyricAutoSource.Netease
                MusicSource.Kugou, MusicSource.KugouLite -> LyricAutoSource.Kugou
                else -> null
            }
            assertEquals(defaults.filterNot { it == omit }, automaticLyricSourcesFor(native))
        }
        val cases = mapOf("qqmusic" to LyricAutoSource.QQMusic, "netease" to LyricAutoSource.Netease,
            "kugou" to LyricAutoSource.Kugou, "kugou-lite" to LyricAutoSource.Kugou)
        for ((pkg, isolated) in cases) {
            assertEquals(defaults - isolated, automaticLyricSourcesFor(source("plugin:org.melox.$pkg")))
        }
        for (other in listOf("plugin:org.other.qqmusic", "plugin:org.melox.bilibili", "future_source")) {
            assertEquals(defaults, automaticLyricSourcesFor(source(other)))
        }
    }

    @Test fun nativeHasPriorityAndLookupStopsAtFirstRegisteredAlias() {
        val cases = mapOf(
            MusicSource.Kugou to listOf("plugin:org.melox.kugou-lite", "plugin:org.melox.kugou"),
            MusicSource.KugouLite to listOf("plugin:org.melox.kugou-lite", "plugin:org.melox.kugou"),
            MusicSource.QQMusic to listOf("plugin:org.melox.qqmusic"),
            MusicSource.Netease to listOf("plugin:org.melox.netease"),
            MusicSource.Bilibili to listOf("plugin:org.melox.bilibili"),
        )
        for (native in MusicSource.entries) {
            val order = listOf(native.storageValue) + cases[native].orEmpty()
            for (pick in order.indices + listOf(-1)) {
                val calls = mutableListOf<String>()
                val expected = order.getOrNull(pick)
                val actual = LegacyLyricCatalogs.resolve(native) { id ->
                    calls += id.value
                    id.value.takeIf { it == expected }
                }
                assertEquals(expected, actual)
                assertEquals(if (pick >= 0) order.take(pick + 1) else order, calls)
            }
        }
    }

    @Test fun deadlinesAndDedicatedRoutesDoNotBecomeCatalogRequests() {
        assertEquals(6_000L, LyricAutoSource.AmlL.timeoutMs)
        assertEquals(12_000L, LyricAutoSource.QQMusic.timeoutMs)
        assertEquals(8_000L, LyricAutoSource.Current.timeoutMs)
        assertEquals(8_000L, LyricAutoSource.Netease.timeoutMs)
        assertEquals(8_000L, LyricAutoSource.Kugou.timeoutMs)
        assertNull(LyricAutoSource.AmlL.catalog)
        assertNull(LyricAutoSource.Current.catalog)
        assertEquals(MusicSource.QQMusic, LyricAutoSource.QQMusic.catalog?.primary)
        assertEquals(MusicSource.Netease, LyricAutoSource.Netease.catalog?.primary)
        assertEquals(MusicSource.Kugou, LyricAutoSource.Kugou.catalog?.primary)
    }
}
