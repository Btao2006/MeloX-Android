package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import com.lladlam.melox.core.provider.kugou.kugouLinkedLibrarySource
import com.lladlam.melox.core.provider.kuwo.KuwoLinkedLibrarySource
import com.lladlam.melox.core.provider.qqmusic.QQLinkedLibrarySource

internal abstract class LinkedLibrarySource(val source:MusicSource, suffix:String, private val width:Int,
    val requirePrivateScope:Boolean=false, val allowUnavailableLeaseFallback:Boolean=false,
    val memberProof:((String,Long)->String?)?=null) {
    val binding=Binding(source,"org.melox.$suffix",Regex("[A-Za-z0-9_-]{1,128}"),ReviewedMigrationPackages.approved(source),"legacy_linked_library")
    open fun propagate(error:Exception)=false
    open fun scope(plugin:PluginMusicProvider):String?=null
    abstract fun track(track:MusicTrack):MusicTrack
    open suspend fun detail(row:MusicPlaylistSummary,target:MusicPlaylistSummary,page:Int,size:Int,fetch:suspend(Int,Int)->MusicPlaylistDetail)=
        LinkedPluginLibrary.detailWindow(row,target,page,size,width,fetch)
    open suspend fun playlists(binding:Binding,page:Int,size:Int,fetch:suspend(Int,Int)->MusicPage<MusicPlaylistSummary>):MusicPage<MusicPlaylistSummary> {
        val result=pluginPageWindow(page,size,50,fetch)
        return result.copy(items=result.items.map { row ->
            require(row.id.sourceId==binding.source && binding.accepts(row.id.value))
            row.copy(id=MusicResourceId(source,row.id.value),isEditable=null)
        })
    }
}

internal object LinkedLibrarySources {
    val all=listOf(QQLinkedLibrarySource,KuwoLinkedLibrarySource,kugouLinkedLibrarySource(false),kugouLinkedLibrarySource(true))
    private val bySource=all.associateBy {it.source}.also { require(it.size==all.size) }
    operator fun get(source:MusicSource)=bySource[source]
}
