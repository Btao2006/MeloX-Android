package com.lladlam.melox.core.provider.local

import org.junit.Assert.*
import org.junit.Test

class LocalIndexSearchTest {
    private val old = LocalTrackRecord("old-file-key", "content://private/media/27", "demo.flac", "Untitled",
        "录音者", "Field recordings", 3000, "audio/flac", 42, 10)
    private val recognized = old.copy(recognizedTitle = "First Light", recognizedArtist = "晨星",
        recognizedAlbum = "Dawn")

    @Test fun recognizedAndImportedMetadataFindTheSameLegacyRecord() {
        for (term in listOf("LIGHT", "晨星", "dawn", "Demo.Flac", "untitled", "录音", "Field")) {
            assertEquals(listOf(old.fileKey), listOf(recognized).filter { it.matchesSearch(term) }.map { it.fileKey })
        }
    }

    @Test fun missingRecognitionNeedsNoNetworkAndDoesNotSearchPrivateIdentifiers() {
        assertTrue(old.matchesSearch(""))
        assertTrue(old.matchesSearch("demo"))
        assertFalse(old.matchesSearch("Dawn"))
        assertFalse(old.matchesSearch("private/media"))
        assertFalse(old.matchesSearch("old-file-key"))
    }
}
