package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.provider.bilibili.BilibiliPlaybackAssociation
import org.junit.Assert.*
import org.junit.Test

class ReviewedBilibiliMediaTest {
    private val original = "BV1234567890"
    private val replacement = "BVabcdefghij"
    private val track = MusicTrack(MusicResourceId(MusicSource.Bilibili, "$original:12"), "原歌曲", emptyList(), durationMs = 30_000)
    private val relation = BilibiliPlaybackAssociation(original, 12, replacement, 24, "原歌曲", 230_000, 231_000)

    @Test fun physicalMediaTargetDoesNotReplaceTheLogicalSongIdentity() {
        val pin = ReviewedBilibiliMedia.target(track, relation, true)
        assertEquals("$original:12", track.id.value)
        assertEquals("$replacement:24", pin.id)
        assertEquals(231_000L, pin.durationMs)
        assertTrue(pin.preferOfficial)
        assertEquals(3, pin.json().length())
    }

    @Test fun rejectsUnrelatedOrInvalidPhysicalResourcesAndUsesConsensusIfNecessary() {
        assertThrows(IllegalArgumentException::class.java) { ReviewedBilibiliMedia.target(track, relation.copy(originalCid = 13), false) }
        assertThrows(IllegalStateException::class.java) { ReviewedBilibiliMedia.target(track, relation.copy(replacementBvid = "other"), true) }
        val inferred = ReviewedBilibiliMedia.target(track, relation.copy(replacementCatalogDurationMs = null), false)
        assertEquals(230_000L, inferred.durationMs)
        assertFalse(inferred.preferOfficial)
        assertEquals(track.id.value, ReviewedBilibiliMedia.target(track, null, false).id)
    }
}
