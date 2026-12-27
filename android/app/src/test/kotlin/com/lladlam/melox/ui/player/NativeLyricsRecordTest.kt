package com.lladlam.melox.ui.player

import com.lladlam.melox.core.music.model.*
import org.junit.Assert.*
import org.junit.Test

class NativeLyricsRecordTest {
    @Test fun nativeLocalUsesTheOriginalIndexKeyAndPreservesMissingRecords() {
        val seen = mutableListOf<String>()
        val id = MusicResourceId(MusicSource.Local, "synthetic-key")
        assertEquals("fixture", readNativeLyricsRecord(id) { seen += it; "fixture" })
        assertEquals(listOf("synthetic-key"), seen)
        assertNull(readNativeLyricsRecord<String>(id) { null })
    }

    @Test fun pluginAndOtherSourceKeysNeverReachNativeIndex() {
        val sources = listOf("plugin:org.melox.local", "plugin:org.example.other", "future_source")
            .map { requireNotNull(SourceId.parse(it)) } +
            MusicSource.entries.filterNot { it == MusicSource.Local }.map { SourceId.fromBuiltIn(it) }
        for (source in sources) {
            val id = MusicResourceId(source, "synthetic-key")
            assertNull(readNativeLyricsRecord<String>(id) { error("unexpected native index lookup") })
        }
    }
}
