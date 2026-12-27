package com.lladlam.melox.core.download

import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.SourceResourceUri

/** Keep playlist members separate in playback, but enqueue each actual audio file at most once. */
internal sealed interface BatchDownloadTarget {
    val id: MusicResourceId
    val key: String get() = SourceResourceUri.encode(id.sourceId, id.value)

    data class Legacy(val song: SearchSong) : BatchDownloadTarget {
        override val id = MusicResourceId(MusicSource.Netease, song.id.toString())
    }

    data class Provider(val track: MusicTrack) : BatchDownloadTarget {
        override val id = track.id
    }

    companion object {
        fun forSong(song: SearchSong, quality: MusicQuality): BatchDownloadTarget? {
            val track = song.providerTrack ?: return song.takeIf { it.id > 0 }?.let(::Legacy)
            if (track.id.sourceId.builtIn == MusicSource.Netease && quality == MusicQuality.Dolby) {
                val number = track.id.value.toLongOrNull()?.takeIf { it > 0 && it.toString() == track.id.value } ?: return null
                return Legacy(song.copy(id = number, providerTrack = null))
            }
            return Provider(track)
        }
    }
}
