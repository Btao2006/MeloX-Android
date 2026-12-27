package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LinkedLibrarySource

internal object QQLinkedLibrarySource:LinkedLibrarySource(MusicSource.QQMusic,"qqmusic",30,
    memberProof=QQMusicPlaylistWriteBoundary::snapshotKey) {
    override fun track(track:MusicTrack)=LegacyQQMusicCatalog.legacyTrack(track)
}
