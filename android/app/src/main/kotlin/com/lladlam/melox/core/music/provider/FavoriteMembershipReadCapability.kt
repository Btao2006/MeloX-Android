package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.music.model.MusicResourceId

/** State lookup alone does not grant write access or require full song metadata. */
interface FavoriteMembershipReadCapability {
    suspend fun containsFavoriteTrack(id: MusicResourceId): Boolean
}

internal suspend fun readSourceFavoriteState(context: Context, id: MusicResourceId): Boolean {
    val provider = MeloXMusicProviders.create(context)[id.sourceId] as? FavoriteMembershipReadCapability
        ?: error("该音源当前不提供收藏状态读取")
    return provider.containsFavoriteTrack(id)
}
