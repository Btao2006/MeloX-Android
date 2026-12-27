package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicTrack

data class CommunityComment(val id: String, val user: String, val avatarUrl: String?, val content: String,
    val likedCount: Long, val timeText: String, val replyCount: Int)
data class CommunityPage(val hotComments: List<CommunityComment>, val comments: List<CommunityComment>,
    val totalCount: Int, val hasMore: Boolean, val nextOffset: Int, val beforeTime: Long)
data class RepliesPage(val owner: CommunityComment?, val replies: List<CommunityComment>, val totalCount: Int,
    val hasMore: Boolean, val nextTime: Long)
data class TrackWikiSection(val title: String, val lines: List<String>)

interface CommunityCapability {
    suspend fun trackComments(id: String, offset: Int, beforeTime: Long, limit: Int, guard: (() -> Boolean)? = null): CommunityPage
    suspend fun commentReplies(id: String, parent: String, time: Long, limit: Int, guard: (() -> Boolean)? = null): RepliesPage
    suspend fun trackWiki(id: String, guard: (() -> Boolean)? = null): List<TrackWikiSection>
}

enum class RecommendationMode { Daily, Explore, Familiar, Heart }
interface RecommendationCapability {
    suspend fun recommendations(mode: RecommendationMode, seed: String, playlist: String, limit: Int,
        guard: (() -> Boolean)? = null): List<MusicTrack>
}

interface LibraryHistoryCapability {
    suspend fun favoriteTrackIds(guard: (() -> Boolean)? = null): List<String>
    suspend fun recentTracks(limit: Int, guard: (() -> Boolean)? = null): List<MusicTrack>
}

data class MusicSubscription(val active: Boolean, val premium: Boolean, val tier: Int, val expiresAtSeconds: Long,
    val freeListen: Boolean)
interface SubscriptionStatusCapability {
    suspend fun subscriptionStatus(guard: (() -> Boolean)? = null): MusicSubscription
}
