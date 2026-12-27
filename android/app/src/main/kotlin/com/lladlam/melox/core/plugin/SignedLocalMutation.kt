package com.lladlam.melox.core.plugin

import android.content.Context
import com.lladlam.melox.core.provider.local.LocalMusicRepository
import com.lladlam.melox.core.provider.local.LocalPlaylistMutation
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Inert Local-only signed review. Never registered with the install parser, favorite trial,
 * catalog worker or general V1 bridge. Only a native user's explicit per-action confirmation opens it. */
internal class SignedLocalMutation private constructor(
    private val verified: PluginArchiveReader.SignedMutationPayload, val scope: CatalogScope,
) {
    /** Captured once by the host initiating this exact playlist action, never by inspecting plugin requests. */
    class Action private constructor(val scope: CatalogScope, val installRevision:String, val ownerRevision:String,
        val invocation:String, val intent:String, val wireArgs:String, internal val current:()->Boolean) {
        private val claimed=AtomicBoolean(false)
        internal fun claim() = claimed.compareAndSet(false,true)
        companion object {
            fun capture(scope:CatalogScope,installRevision:String,ownerRevision:String,original:JSONArray,current:()->Boolean):Action {
                require(scope.source=="plugin:org.melox.local" && scope.entry in entries &&
                    scope.capability==entries[scope.entry] && scope.identityPolicy=="localIndexWrite" &&
                    scope.operation=="local.index.mutation.v1" && scope.revision==1)
                require(listOf(installRevision,ownerRevision).all { it.length in 1..256 && it.none(Char::isISOControl) })
                check(current()) { "CANCELLED" }
                val i=LocalPlaylistMutation.trustedIntent(scope.entry,original)
                fun member(k:String):String = i.getJSONObject(k).let { ref->
                    if(ref.has("fileKey")) ref.getString("fileKey") else ref.getString("stamp")+":"+ref.getInt("position")
                }
                // Drop arbitrary title/URI/path metadata from the original track before IPC.
                val args=when(scope.entry) {
                    "createPlaylist" -> listOf(i.getString("name"))
                    "renamePlaylist" -> listOf(i.getString("playlistId"),i.getString("name"))
                    "deletePlaylist" -> listOf(i.getString("playlistId"))
                    "addTrackToPlaylist" -> listOf(JSONObject().put("source",scope.source).put("id",i.getString("fileKey")),i.getString("playlistId"))
                    "removePlaylistMember" -> listOf(i.getString("playlistId"),member("member"))
                    else -> listOf(i.getString("playlistId"),member("member"),member("anchor"),i.getBoolean("before"))
                }
                return Action(scope,installRevision,ownerRevision,UUID.randomUUID().toString(),i.toString(),JSONArray(args).toString(),current)
            }
        }
    }
    /** The exact content to display. No credentials, URL or filesystem data. Immutable across approval. */
    data class Display(val publisher:String,val digest:String,val source:String,val method:String,val ownerRevision:String,
        val installationRevision:String,val invocation:String,val intent:String)
    class Prompt internal constructor(val display:Display,private val action:Action,private val script:String,
        private val backend:LocalPlaylistMutation,private val current:()->Boolean) {
        fun confirmFromNativeGesture(shown:Display):Trial {
            check(shown==display && current()) { "PERMISSION_DENIED" }
            check(action.claim()) { "PERMISSION_DENIED" }
            return Trial(script,action.scope.entry,action.wireArgs,backend,current)
        }
    }
    class Trial internal constructor(val script:String,val entry:String,val wireArgs:String,
        private val backend:LocalPlaylistMutation,private val current:()->Boolean) {
        private var calls=0
        private var sent=false
        private var closed=false
        private var evidence:String?=null
        private val started=AtomicBoolean(false)
        fun bindWorker() { check(started.compareAndSet(false,true)) { "WRITE_OUTCOME_UNKNOWN" } }
        @Synchronized fun onMessage(callId:Int, message:JSONObject):JSONObject {
            check(started.get() && !closed && current()) { "PERMISSION_DENIED" }
            require(callId==calls+1 && callId in 1..2 && fields(message)==setOf("operation","input") &&
                message.opt("operation")=="localMedia.indexMutation") { "PERMISSION_DENIED" }
            val body=message.getJSONObject("input")
            require(body.opt("phase")==if(callId==1) "prepare" else "commit") { "INVALID_ARGUMENT" }
            calls=callId
            if(callId==2) sent=true
            val receipt=backend.exchange(body)
            if(callId==2) evidence=receipt.toString()
            return receipt
        }
        @Synchronized fun finish(workerCompleted:Boolean):JSONObject {
            if(closed) error(if(sent) "WRITE_OUTCOME_UNKNOWN" else "PERMISSION_DENIED")
            closed=true
            if(!sent) error("PERMISSION_DENIED")
            check(workerCompleted && runCatching { current() }.getOrDefault(false) && evidence!=null) { "WRITE_OUTCOME_UNKNOWN" }
            return JSONObject(checkNotNull(evidence))
        }
    }

    fun prompt(context:Context,action:Action,ownerSurfaceCurrent:()->Boolean):Prompt {
        val app=context.applicationContext
        val repo=LocalMusicRepository(app)
        return repo.transaction {
            val os=indexAccess(app,repo)
            require(os.mediaStore || os.roots.isNotEmpty()) { "PERMISSION_DENIED" }
            bind(action,repo,{ ownerSurfaceCurrent() && indexAccess(app,repo)==os },os::permits)
        }
    }
    internal fun bind(action:Action,repository:LocalMusicRepository,grantCurrent:()->Boolean,
        visible:(com.lladlam.melox.core.provider.local.LocalTrackRecord)->Boolean):Prompt {
        require(action.scope==scope && action.current() && grantCurrent()) { "PERMISSION_DENIED" }
        val d=Display(verified.publisher,verified.digest,scope.source,scope.entry,action.ownerRevision,action.installRevision,action.invocation,action.intent)
        val current={ action.current() && grantCurrent() }
        return Prompt(d,action,verified.script,LocalPlaylistMutation(repository,scope.entry,JSONArray(action.wireArgs),current,visible),current)
    }
    companion object {
        internal val entries=mapOf("createPlaylist" to "playlistCreate","renamePlaylist" to "playlistRename",
            "deletePlaylist" to "playlistDelete","addTrackToPlaylist" to "playlistWrite",
            "removePlaylistMember" to "playlistRemoveMember","movePlaylistMember" to "playlistReorder")
        private fun fields(o:JSONObject)=o.keys().asSequence().toSet()
        fun inspect(archive:ByteArray,pinnedPublisher:String,reviewed:CatalogScope):SignedLocalMutation {
            require(pinnedPublisher.matches(Regex("[a-f0-9]{64}")))
            val signed=PluginArchiveReader.inspectMutation(archive)
            require(signed.publisher==pinnedPublisher && signed.digest==reviewed.digest)
            PluginJson.check(signed.manifest,32768)
            val m=JSONObject(signed.manifest)
            require(fields(m)==setOf("id","name","version","entry","apiVersion","capabilities","catalogMutations") &&
                m.opt("id")=="org.melox.local" && m.opt("entry")=="index.js" && m.opt("apiVersion")==2 &&
                (m.opt("name") as? String)?.let {it.isNotBlank() && it.length<=120}==true &&
                (m.opt("version") as? String)?.let {it.length<=80 && PluginVersion.valid(it)}==true)
            val rows=m.getJSONArray("catalogMutations"); require(rows.length() in 1..entries.size)
            val scopes=(0 until rows.length()).map { j->
                val r=rows.getJSONObject(j)
                require(fields(r)==setOf("entry","operation","revision","identityPolicy","capability"))
                val method=r.opt("entry") as? String ?: error("INVALID_ARGUMENT")
                require(method in entries && r.opt("capability")==entries[method] && r.opt("revision")==1 &&
                    r.opt("operation")=="local.index.mutation.v1" && r.opt("identityPolicy")=="localIndexWrite")
                CatalogScope("plugin:org.melox.local",signed.digest,entries.getValue(method),method,
                    "local.index.mutation.v1",1,"localIndexWrite")
            }
            val caps=m.getJSONArray("capabilities")
            val names=(0 until caps.length()).map {caps.opt(it) as? String ?: error("INVALID_ARGUMENT")}
            require(scopes.toSet().size==scopes.size && reviewed in scopes && names.toSet().size==names.size &&
                names.toSet()==scopes.map {it.capability}.toSet()+"localMedia")
            return SignedLocalMutation(signed,reviewed)
        }
    }
}
