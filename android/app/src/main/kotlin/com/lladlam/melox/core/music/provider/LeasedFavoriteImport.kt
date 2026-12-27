package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicTrack
import kotlinx.coroutines.CancellationException

/** A selection decision is never inferred from an empty page, a missing plugin or a failed read. */
sealed interface FavoriteImportRead {
    object NotSelected : FavoriteImportRead
    object Stale : FavoriteImportRead
    data class Failed(val reason: String) : FavoriteImportRead
    class Ready(val tracks: List<MusicTrack>, val current: () -> Boolean) : FavoriteImportRead
}

interface LeasedFavoriteImports {
    suspend fun selectedFavoriteImport(): FavoriteImportRead
}

internal suspend fun selectFavoriteImport(
    selected: suspend () -> FavoriteImportRead, fallback: suspend () -> List<MusicTrack>,
): FavoriteImportRead.Ready = when (val result = selected()) {
    FavoriteImportRead.NotSelected -> FavoriteImportRead.Ready(fallback()) { true }
    FavoriteImportRead.Stale -> error("收藏来源或账号已切换")
    is FavoriteImportRead.Failed -> error(result.reason)
    is FavoriteImportRead.Ready -> result
}

internal suspend fun readFavoriteLease(
    current: () -> Boolean, read: suspend () -> List<MusicTrack>,
): FavoriteImportRead {
    if (!current()) return FavoriteImportRead.Stale
    return try {
        val rows = read()
        if (current()) FavoriteImportRead.Ready(rows, current) else FavoriteImportRead.Stale
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        if (current()) FavoriteImportRead.Failed("已选插件未能读取收藏") else FavoriteImportRead.Stale
    }
}
