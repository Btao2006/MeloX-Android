package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.lyrics.LyricsDocument

data class LocalTrackRecord(
    val fileKey: String,
    val contentUri: String,
    val displayName: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val mimeType: String?,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val sourceRootUri: String? = null,
    val artworkUri: String? = null,
    val isFavorite: Boolean = false,
    val recognizedNeteaseId: Long? = null,
    val recognizedTitle: String? = null,
    val recognizedArtist: String? = null,
    val recognizedAlbum: String? = null,
    val recognizedArtworkUrl: String? = null,
    val cachedLyrics: LyricsDocument? = null,
) {
    /** The host fallback and the plugin broker query the same offline index, without rewriting IDs. */
    internal fun matchesSearch(keyword: String): Boolean =
        keyword.isEmpty() || listOf(recognizedTitle, recognizedArtist, recognizedAlbum, title, displayName, artist, album)
            .any { it?.contains(keyword, ignoreCase = true) == true }

    internal fun matchesFileSnapshot(other: LocalTrackRecord): Boolean =
        fileKey == other.fileKey && contentUri == other.contentUri && durationMs == other.durationMs &&
            sizeBytes == other.sizeBytes && lastModifiedMs == other.lastModifiedMs
}

internal data class LocalScanSnapshot(val roots: List<LocalScanRoot>, val revision: Long)

/** A missing row is conclusive only for a source that was completely enumerated. */
internal data class LocalScanBatch(val root: String?, val records: List<LocalTrackRecord>, val complete: Boolean)

internal data class LocalScanReport(val records: List<LocalTrackRecord>, val added: Int, val updated: Int,
    val removed: Int, val incompleteSources: Int)

data class LocalScanRoot(
    val uri: String,
    val persistedFlags: Int,
)

data class LocalPlaylist(
    val id: String,
    val name: String,
    val trackKeys: List<String> = emptyList(),
) {
    /** Old cached detail pages have no member token. Never guess which duplicate the user meant. */
    internal fun withoutUniqueTrack(fileKey: String): LocalPlaylist {
        val position = trackKeys.indexOf(fileKey)
        if (position < 0) return this
        check(position == trackKeys.lastIndexOf(fileKey)) { "请刷新本地歌单以按成员移除" }
        return copy(trackKeys = trackKeys.toMutableList().apply { removeAt(position) })
    }

    internal fun withTrack(fileKey: String): LocalPlaylist =
        if (fileKey in trackKeys) this else copy(trackKeys = trackKeys + fileKey)
}
