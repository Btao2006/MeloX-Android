package com.lladlam.melox.core.provider.kugou

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LinkedLibrarySource

import com.lladlam.melox.core.plugin.PluginMusicProvider

internal fun kugouLinkedLibrarySource(lite:Boolean):LinkedLibrarySource=object:LinkedLibrarySource(
    if(lite)MusicSource.KugouLite else MusicSource.Kugou,if(lite)"kugou-lite" else "kugou",50,requirePrivateScope=true) {
    override fun scope(plugin:PluginMusicProvider)=plugin.kugouLibraryScope()
    override fun track(track:MusicTrack):MusicTrack {
        val hash=track.id.value
        require(hash.matches(Regex("[A-Fa-f0-9]{32}")))
        val audio=track.albumTrackId?.toLongOrNull()?.takeIf{it>0}
        val album=track.album?.id?.value
        return track.copy(id=MusicResourceId(source,hash),providerMetadata=ProviderTrackMetadata.Kugou(hash,audio,album),
            album=track.album?.copy(id=album?.let{MusicResourceId(source,it)}),
            artists=track.artists.map{it.copy(id=null)},albumTrackId=null)
    }
}
