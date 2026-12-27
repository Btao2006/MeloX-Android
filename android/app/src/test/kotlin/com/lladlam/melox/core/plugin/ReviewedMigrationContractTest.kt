package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.download.ReviewedMediaRoutes
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.core.provider.kugou.KugouLiteCheckInStore
import com.lladlam.melox.core.provider.qishui.LegacyQishuiLibrary
import com.lladlam.melox.core.provider.qishui.QishuiSession
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ReviewedMigrationContractTest {
    private val source = requireNotNull(SourceId.parse("plugin:org.example.community"))
    private val manifest = PluginManifest(source, "Community", "1.0.0", 1, "index.js",
        setOf(PluginCapability.Community, PluginCapability.Recommendations, PluginCapability.LibraryHistory), emptySet())
    private fun provider(json: String) = PluginMusicProvider(manifest, PluginInvoker { _, _ -> json })
    private val comment = """{"id":"1","user":"User","content":"hi","likedCount":1,"timeText":"","replyCount":0}"""

    @Test fun pagesCheckCursorAndParentIdentity() = runBlocking {
        val json = """{"hotComments":[],"comments":[$comment],"totalCount":8,"nextOffset":5,"beforeTime":0,"hasMore":true}"""
        assertEquals("1", provider(json).trackComments("1", 4, 0, 1).comments.single().id)
        assertTrue(runCatching { provider(json).trackComments("1", 3, 0, 1) }.isFailure)
        val replies = provider("""{"owner":$comment,"replies":[$comment],"totalCount":2,"hasMore":true,"nextTime":7}""")
        assertTrue(runCatching { replies.commentReplies("1", "2", -1, 1) }.isFailure)
        assertTrue(runCatching { replies.commentReplies("1", "1", 7, 1) }.isFailure)
        assertEquals(7L, replies.commentReplies("1", "1", -1, 1).nextTime)
    }
    @Test fun boundedCollectionsAndTypedSubscriptions() {
        assertTrue(runCatching { PluginWireContract.check("favoriteTrackIds", """{"ids":["1","1"]}""") }.isFailure)
        assertTrue(runCatching { PluginWireContract.check("trackWiki", """{"sections":[{"title":"a","lines":[1]}]}""") }.isFailure)
        assertTrue(runCatching { PluginWireContract.check("subscriptionStatus", """{"active":1,"premium":false,"freeListen":true,"tier":0,"expiresAtSeconds":1}""") }.isFailure)
        assertTrue(provider("{}").supports(MusicCapability.PrivateFm))
        assertTrue(provider("{}").supports(MusicCapability.HeartMode))
    }
    @Test fun privateAccountScopesAreNotInterchangeable() {
        val pc = QishuiSession(sessionId = "fixture", userId = "1")
        assertTrue(LegacyQishuiLibrary.eligible(pc))
        assertFalse(LegacyQishuiLibrary.eligible(pc.copy(ticket = "other")))
        assertNotEquals(KugouLiteCheckInStore.key(1, "success"), KugouLiteCheckInStore.key(2, "success"))
        assertNull(LegacyAccountLink.policy(source))
        val qq = SourceId.parse("plugin:org.melox.qqmusic")!!
        val auth = requireNotNull(LegacyAccountLink.policy(qq)).second
        assertNull(LegacyAccountLink.approved(qq, "0".repeat(64), auth))
        assertNull(LegacyAccountLink.approved(qq, "0".repeat(64), auth.copy(domains = setOf("example.com"))))
    }
    @Test fun downloadsPreserveMediaIdentityAndRejectForeignOrPreviewItems() {
        val binding = ReviewedMediaRoutes.bindings.single { it.legacy == MusicSource.QQMusic }
        val row = MusicTrack(MusicResourceId(MusicSource.QQMusic, "Song1"), "Title", listOf(MusicArtistRef(name = "A")),
            providerMetadata = ProviderTrackMetadata.QQMusic("Song1", "Media1"))
        assertEquals("Media1", ReviewedMediaRoutes.mapped(binding, row)?.albumTrackId)
        assertNull(ReviewedMediaRoutes.mapped(binding, row.copy(id = MusicResourceId(MusicSource.Netease, "1"))))
        assertNull(ReviewedMediaRoutes.mapped(binding, row.copy(availability = TrackAvailability.PreviewOnly)))
        assertNull(ReviewedMediaRoutes.mapped(binding, row.copy(providerMetadata = ProviderTrackMetadata.QQMusic("Song2"))))
    }
}
