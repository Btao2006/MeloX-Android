package com.lladlam.melox.core.music

import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.mergeImportedFavorites
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoriteImportMergeTest {
    private fun track(id: String, name: String, source: MusicSource = MusicSource.Jellyfin) =
        MusicTrack(MusicResourceId(source, id), name, listOf(MusicArtistRef(name = "Test artist")), durationMs = 220_000L)

    @Test fun localAdditionsAndExplicitOrderingSurviveRemoteImport() {
        val first = track("1", "Golden morning")
        val second = track("2", "Blue winter")
        val newlyLiked = track("3", "Green ocean")
        val imported = track("4", "Red evening")
        assertEquals(listOf(second, newlyLiked, first, imported),
            mergeImportedFavorites(listOf(first, second), listOf(second, newlyLiked, first), listOf(imported)))
    }

    @Test fun importDoesNotRestoreAnExplicitlyRemovedFavoriteOrAlias() {
        val removed = track("1", "Golden morning")
        val alias = track("2", removed.title, MusicSource.Kuwo)
        val fresh = track("3", "Green ocean")
        assertEquals(listOf(fresh), mergeImportedFavorites(listOf(removed), emptyList(), listOf(removed, alias, fresh)))
    }

    @Test fun importDoesNotSwapAnExistingLocalChoiceToADifferentSource() {
        val original = track("1", "Golden morning", MusicSource.Local)
        val importedAlias = track("2", original.title)
        assertEquals(listOf(original), mergeImportedFavorites(listOf(original), listOf(original), listOf(importedAlias)))
    }
}
