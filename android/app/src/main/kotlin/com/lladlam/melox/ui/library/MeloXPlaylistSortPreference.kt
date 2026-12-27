package com.lladlam.melox.ui.library

import com.lladlam.melox.core.music.model.SourceId

/**
 * Stable preference namespace for the playlist detail sort order.
 *
 * A playlist id is only unique within a music source. Keep the source in the
 * key so a provider collection cannot inherit or overwrite another provider's
 * sort choice; null is the legacy Netease/local namespace.
 */
internal fun meloXPlaylistSortPreferenceKey(sourceId: SourceId?, playlistId: Long): String =
    "library_playlist_sort:${sourceId?.value ?: "netease"}:$playlistId"
