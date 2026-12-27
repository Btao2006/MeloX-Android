package com.lladlam.melox.core.provider.kuwo

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.LinkedLibrarySource

import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import com.lladlam.melox.core.plugin.PluginErrors

internal object KuwoLinkedLibrarySource:LinkedLibrarySource(MusicSource.Kuwo,"kuwo",100,allowUnavailableLeaseFallback=true) {
    override fun propagate(error:Exception)=PluginErrors.code(error)=="RATE_LIMITED"
    override suspend fun playlists(binding:Binding,page:Int,size:Int,fetch:suspend(Int,Int)->MusicPage<MusicPlaylistSummary>)=
        readKuwoLinkedPlaylists(binding.source,binding::accepts,page,size,fetch)
    override suspend fun detail(row:MusicPlaylistSummary,target:MusicPlaylistSummary,page:Int,size:Int,fetch:suspend(Int,Int)->MusicPlaylistDetail)=
        readKuwoLinkedPlaylistDetail(row,target,page,size,fetch)
    override fun track(track:MusicTrack):MusicTrack {
        val mid=requireNotNull(track.id.value.toLongOrNull()?.takeIf{it>0})
        return track.copy(id=MusicResourceId(source,track.id.value),providerMetadata=ProviderTrackMetadata.Kuwo(mid),
            album=track.album?.copy(id=null),artists=track.artists.map{it.copy(id=null)})
    }
}
