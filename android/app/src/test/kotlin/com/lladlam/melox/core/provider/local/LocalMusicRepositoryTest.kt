package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.account.InMemorySharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LocalMusicRepositoryTest {
    @Test fun favoriteChangesSurviveScansAndAreVisibleAcrossRepositories() {
        val preferences = InMemorySharedPreferences()
        val scanner = LocalMusicRepository(preferences)
        val plugin = LocalMusicRepository(preferences)
        val record = LocalTrackRecord("song", "content://local/song", "song", "Song", "Artist", "Album",
            1000, null, 0, 0)
        scanner.replaceTracks(listOf(record))
        plugin.setFavorite(record.fileKey, true)
        scanner.replaceTracks(listOf(record.copy(title = "Scanned again")))
        assertTrue(scanner.tracks().single().isFavorite)
        assertEquals("Scanned again", plugin.tracks().single().title)
        scanner.setFavorite(record.fileKey, false)
        assertFalse(plugin.tracks().single().isFavorite)
    }

    @Test fun rescanRetainsEnrichmentUntilKnownFileMetadataChanges() {
        val repository = LocalMusicRepository(InMemorySharedPreferences())
        val track = LocalTrackRecord("song", "content://local/song", "song", "Song", "Artist", "Album",
            1000, null, 0, 0, artworkUri = "file:///cached.jpg", isFavorite = true,
            recognizedNeteaseId = 42, recognizedTitle = "Matched Song")
        val lyrics = com.lladlam.melox.core.lyrics.LyricsDocument(
            listOf(com.lladlam.melox.core.lyrics.LyricLine(timeMs = 100, text = "Line")),
        )
        repository.replaceTracks(listOf(track))
        repository.updateLyrics(track, lyrics)
        val scanned = track.copy(sizeBytes = 1024, lastModifiedMs = 1000, artworkUri = null,
            isFavorite = false, recognizedNeteaseId = null, recognizedTitle = null)
        val retained = repository.replaceTracks(listOf(scanned)).single()
        assertEquals(track.artworkUri, retained.artworkUri)
        assertEquals(track.recognizedNeteaseId, retained.recognizedNeteaseId)
        assertEquals(lyrics.lines, retained.cachedLyrics?.lines)
        assertTrue(retained.isFavorite)

        val replaced = repository.replaceTracks(listOf(scanned.copy(lastModifiedMs = 2000))).single()
        assertEquals(null, replaced.artworkUri)
        assertEquals(null, replaced.recognizedNeteaseId)
        assertEquals(null, replaced.cachedLyrics)
        assertTrue(replaced.isFavorite)
    }

    @Test fun lateEnrichmentCannotOverwriteReplacementOrNewMatch() {
        val repository = LocalMusicRepository(InMemorySharedPreferences())
        val track = LocalTrackRecord("song", "content://local/song", "song", "Song", "Artist", "Album",
            1000, null, 1024, 1000, recognizedNeteaseId = 42)
        val lyrics = com.lladlam.melox.core.lyrics.LyricsDocument(emptyList())
        val song = com.lladlam.melox.core.model.SearchSong(43, "Matched", "Artist", "Album", artworkUrl = null)
        repository.replaceTracks(listOf(track))
        val newMatch = requireNotNull(repository.updateRecognition(track, song))
        assertFalse(repository.updateLyrics(track, lyrics))
        assertEquals(null, repository.updateRecognition(track, song))
        assertTrue(repository.updateLyrics(newMatch, lyrics))

        val replacement = track.copy(lastModifiedMs = 2000, recognizedNeteaseId = null)
        repository.replaceTracks(listOf(replacement))
        repository.updateArtwork(listOf(newMatch to "file:///old.jpg"))
        assertFalse(repository.updateLyrics(newMatch, lyrics))
        assertEquals(null, repository.updateRecognition(newMatch, song))
        assertEquals(replacement, repository.track(track.fileKey))
    }

    @Test fun unavailableSourcesKeepOfflineFavoritesAndPlaylistMembers() {
        val repository = LocalMusicRepository(InMemorySharedPreferences())
        val root = LocalScanRoot("content://external/tree/music", 1)
        repository.addScanRoot(root)
        val device = LocalTrackRecord("store", "content://media/audio/1", "store", "Device", "Artist", "Album",
            1000, null, 0, 0, isFavorite = true)
        val offline = device.copy(fileKey = "offline", contentUri = "content://external/tree/music/document/music:2",
            sourceRootUri = root.uri, recognizedNeteaseId = 21)
        repository.replaceTracks(listOf(device, offline))
        repository.savePlaylist(LocalPlaylist("old", "Old", listOf("store", "offline")))
        val report = repository.applyScan(repository.scanSnapshot(), listOf(
            LocalScanBatch(null, listOf(device.copy(isFavorite = false)), true),
            LocalScanBatch(root.uri, emptyList(), false),
        )) { true }
        assertEquals(0, report.added)
        assertEquals(0, report.updated)
        assertEquals(0, report.removed)
        assertEquals(1, report.incompleteSources)
        assertEquals(offline, repository.track("offline"))
        assertTrue(requireNotNull(repository.track("store")).isFavorite)
        assertEquals(listOf("store", "offline"), repository.playlists().single().trackKeys)
        val recovered = repository.applyScan(repository.scanSnapshot(), listOf(
            LocalScanBatch(null, emptyList(), false), LocalScanBatch(root.uri, listOf(offline.copy(title = "Recovered")), true),
        )) { true }
        assertEquals(1, recovered.updated)
        assertEquals(0, recovered.removed)
        assertEquals(21L, repository.track("offline")?.recognizedNeteaseId)
    }

    @Test fun aRevokedOrRegrantedFolderCannotCommitAnOldScan() {
        val repository = LocalMusicRepository(InMemorySharedPreferences())
        val root = LocalScanRoot("content://external/tree/music", 1)
        repository.addScanRoot(root)
        val snapshot = repository.scanSnapshot()
        repository.removeScanRoot(root.uri)
        repository.addScanRoot(root)
        val batches = listOf(LocalScanBatch(null, emptyList(), true), LocalScanBatch(root.uri, emptyList(), true))
        assertTrue(runCatching { repository.applyScan(snapshot, batches) { true } }.isFailure)
        assertTrue(runCatching { repository.applyScan(repository.scanSnapshot(), batches) { false } }.isFailure)
        assertEquals(0, repository.applyScan(repository.scanSnapshot(), batches) { true }.removed)
    }

    @Test fun appendingKeepsExistingDuplicateMembersAndIsIdempotent() {
        val original = LocalPlaylist("list", "Playlist", listOf("a", "a", "b"))
        assertEquals(original, original.withTrack("a"))
        val updated = original.withTrack("c")
        assertEquals(listOf("a", "a", "b", "c"), updated.trackKeys)
        assertEquals(updated, updated.withTrack("c"))
    }

    @Test fun bothPlaylistWritersKeepTheirChanges() {
        val preferences = InMemorySharedPreferences()
        val first = LocalMusicRepository(preferences)
        val second = LocalMusicRepository(preferences)
        first.savePlaylist(LocalPlaylist("list", "Playlist"))
        val barrier = CyclicBarrier(2)
        val workers = Executors.newFixedThreadPool(2)
        try {
            listOf(first to "a", second to "b").map { (repository, key) ->
                workers.submit(Callable {
                    barrier.await(5, TimeUnit.SECONDS)
                    repository.transaction {
                        val playlist = repository.playlists().single()
                        repository.savePlaylist(playlist.copy(trackKeys = playlist.trackKeys + key))
                    }
                })
            }.forEach { it.get(5, TimeUnit.SECONDS) }
            assertEquals(setOf("a", "b"), first.playlists().single().trackKeys.toSet())
        } finally {
            workers.shutdownNow()
        }
    }
}
