package com.lladlam.melox.core.music

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.FavoriteCapability
import com.lladlam.melox.core.music.provider.FavoriteStateCapability
import com.lladlam.melox.core.music.provider.FavoriteToggleCapability
import com.lladlam.melox.core.music.provider.toggleSystemControlFavorite
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FavoriteSystemToggleTest {
    private val track = MusicTrack(MusicResourceId(MusicSource.Jellyfin, "fixture"), "Track", emptyList())

    @Test fun scopedSuccessWithFalseIsRemovalAndDoesNotInvokeLegacyWrites() = runBlocking {
        var calls = 0
        val source = object : FavoriteToggleCapability, FavoriteStateCapability {
            override suspend fun toggleFavorite(track: MusicTrack): Boolean {
                assertEquals(this@FavoriteSystemToggleTest.track, track)
                calls++
                return false
            }
            override suspend fun isFavorite(track: MusicTrack): Boolean = error("Unexpected unscoped read")
            override suspend fun setFavorite(track: MusicTrack, favorite: Boolean): Unit = error("Unexpected unscoped write")
        }
        assertFalse(source.toggleSystemControlFavorite(track) { error("Unexpected metadata fallback") })
        assertEquals(1, calls)
    }

    @Test fun uncertainScopedWriteIsNotReissued() = runBlocking {
        val lost = IOException("Synthetic response loss")
        var unscopedWrites = 0
        val source = object : FavoriteToggleCapability {
            override suspend fun toggleFavorite(track: MusicTrack): Boolean = throw lost
            override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) { unscopedWrites++ }
        }
        val failure = runCatching { source.toggleSystemControlFavorite(track) { false } }.exceptionOrNull()
        assertSame(lost, failure)
        assertEquals(0, unscopedWrites)
    }

    @Test fun legacyReadableSourceUsesLiveStateInsteadOfMetadataAndWritesOnce() = runBlocking {
        val calls = mutableListOf<String>()
        val source = object : FavoriteStateCapability {
            override suspend fun isFavorite(track: MusicTrack): Boolean { calls += "read"; return true }
            override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) { calls += "write:$favorite" }
        }
        assertFalse(source.toggleSystemControlFavorite(track) { error("Unexpected metadata read") })
        assertEquals(listOf("read", "write:false"), calls)
    }

    @Test fun legacyWriteOnlySourceStillUsesQueueMetadata() = runBlocking {
        val writes = mutableListOf<Boolean>()
        val source = object : FavoriteCapability {
            override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) { writes += favorite }
        }
        assertTrue(source.toggleSystemControlFavorite(track) { false })
        assertFalse(source.toggleSystemControlFavorite(track) { true })
        assertEquals(listOf(true, false), writes)
    }
}
