package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.account.InMemorySharedPreferences
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class LocalPlaylistMutationTest {
    private val prefs = InMemorySharedPreferences()
    private val repo = LocalMusicRepository(prefs)
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)
    private val c = "c".repeat(64)
    private var live = true
    private var visible = true
    private var now = 10L
    init {
        repo.replaceTracks(listOf(a,b,c).map { LocalTrackRecord(it,"content://media/$it",it,it,"A","",1000,null,0,0) })
        repo.savePlaylist(LocalPlaylist("list","Old",listOf(a,b,a)))
    }
    private fun bind(method:String,args:List<Any>) = LocalPlaylistMutation(repo,method,JSONArray(args),{live},{visible},{now})
    private fun prep(intent:JSONObject) = JSONObject().put("phase","prepare").put("intent",intent)
    private fun commit(intent:JSONObject, report:JSONObject) = JSONObject().put("phase","commit").put("intent",intent)
        .put("lease",report.getString("lease")).put("generation",report.getString("generation"))
    private fun intent(method:String,vararg fields:Pair<String,Any>) = JSONObject().put("method",method).apply { fields.forEach { put(it.first,it.second) } }
    private fun write(method:String,args:List<Any>,i:JSONObject):JSONObject {
        val port = bind(method,args); val before = prefs.all
        val report = port.exchange(prep(i)); assertEquals(before,prefs.all)
        return port.exchange(commit(i,report)).also {
            assertTrue(it.getBoolean("committed")); assertEquals(report.getString("generation"),it.getString("generation"))
            assertTrue(runCatching { port.exchange(commit(i,report)) }.isFailure)
        }
    }
    @Test fun sixMetadataWritesKeepOriginalOccurrenceAndNeverTouchTrackRecords() {
        val original = prefs.getString("tracks",null)
        val stamp = LocalPlaylistMembers(repo.playlists().single()).stamp
        val member = JSONObject().put("stamp",stamp).put("position",2)
        write("movePlaylistMember",listOf("list","$stamp:2",b,true),intent("movePlaylistMember","playlistId" to "list","member" to member,
            "anchor" to JSONObject().put("fileKey",b),"before" to true))
        assertEquals(listOf(a,a,b),repo.playlists().single().trackKeys)
        val s = LocalPlaylistMembers(repo.playlists().single()).stamp
        write("removePlaylistMember",listOf("list","$s:0"),intent("removePlaylistMember","playlistId" to "list","member" to JSONObject().put("stamp",s).put("position",0)))
        write("addTrackToPlaylist",listOf(JSONObject().put("id",c).put("source","plugin:org.melox.local"),"list"),intent("addTrackToPlaylist","playlistId" to "list","fileKey" to c))
        write("renamePlaylist",listOf("list"," New "),intent("renamePlaylist","playlistId" to "list","name" to "New"))
        assertEquals(LocalPlaylist("list","New",listOf(a,b,c)),repo.playlists().single())
        val created = write("createPlaylist",listOf("Empty"),intent("createPlaylist","name" to "Empty")).getJSONObject("created")
        assertEquals(0,created.getInt("count"))
        write("deletePlaylist",listOf(created.getString("id")),intent("deletePlaylist","playlistId" to created.getString("id")))
        assertEquals("list",repo.playlists().single().id)
        assertEquals(original,prefs.getString("tracks",null))
    }
    @Test fun competingRepositorySameFinalValueStillInvalidatesAndSharedLockSerializesDoubleCommit() {
        val i=intent("renamePlaylist","playlistId" to "list","name" to "New")
        val p=bind("renamePlaylist",listOf("list","New")); val proof=p.exchange(prep(i))
        val other=LocalMusicRepository(prefs); val saved=other.playlists().single()
        other.savePlaylist(saved.copy(name="Temp"));other.savePlaylist(saved)
        assertTrue(runCatching { p.exchange(commit(i,proof)) }.isFailure)
        val q=bind("renamePlaylist",listOf("list","New"));val r=q.exchange(prep(i))
        val pool=Executors.newFixedThreadPool(2)
        try {
            val outcomes=(1..2).map { pool.submit(Callable { runCatching { q.exchange(commit(i,r)) }.isSuccess }) }.map { it.get() }
            assertEquals(1,outcomes.count { it })
        } finally { pool.shutdownNow() }
    }
    @Test fun unchangedLegacyFieldsSurviveAndTamperStalePermissionExpiryRejected() {
        val before=JSONArray(prefs.getString("playlists",null));before.getJSONObject(0).put("future",JSONObject().put("keep",true))
        prefs.edit().putString("playlists",before.toString()).commit()
        val i=intent("renamePlaylist","playlistId" to "list","name" to "New")
        val p=bind("renamePlaylist",listOf("list","New"))
        assertTrue(runCatching { p.exchange(prep(JSONObject(i.toString()).put("endpoint","arbitrary"))) }.isFailure)
        val report=p.exchange(prep(i));now+=31_000_000_000
        assertTrue(runCatching { p.exchange(commit(i,report)) }.isFailure)
        write("renamePlaylist",listOf("list","New"),i)
        assertTrue(JSONArray(prefs.getString("playlists",null)).getJSONObject(0).getJSONObject("future").getBoolean("keep"))
        val add=intent("addTrackToPlaylist","playlistId" to "list","fileKey" to c)
        val p2=bind("addTrackToPlaylist",listOf(JSONObject().put("id",c),"list"));val report2=p2.exchange(prep(add))
        visible=false;assertTrue(runCatching { p2.exchange(commit(add,report2)) }.isFailure)
        visible=true;assertTrue(runCatching { p2.exchange(commit(add,report2)) }.isFailure)
        assertTrue(runCatching { bind("deletePlaylist",listOf("melox_unified_favorites")) }.isFailure)
        assertTrue(runCatching { bind("addTrackToPlaylist",listOf(JSONObject().put("id",c).put("source","plugin:org.other.local"),"list")) }.isFailure)
        val cancelled=bind("deletePlaylist",listOf("list")); val del=intent("deletePlaylist","playlistId" to "list")
        val receipt=cancelled.exchange(prep(del)); live=false
        assertTrue(runCatching { cancelled.exchange(commit(del,receipt)) }.isFailure)
        live=true;assertTrue(runCatching { cancelled.exchange(commit(del,receipt)) }.isFailure)
        val dup=bind("removePlaylistMember",listOf("list",a))
        assertTrue(runCatching { dup.exchange(prep(intent("removePlaylistMember","playlistId" to "list","member" to JSONObject().put("fileKey",a)))) }.isFailure)
    }
    @Test fun ambiguousDurabilityConsumesLeaseAndNeverRetries() {
        val failing = object : SharedPreferences by prefs {
            override fun edit(): SharedPreferences.Editor {
                val e=prefs.edit()
                return object : SharedPreferences.Editor by e {
                    override fun putLong(k:String?,v:Long) = apply { e.putLong(k,v) }
                    override fun putString(k:String?,v:String?) = apply { e.putString(k,v) }
                    override fun commit():Boolean { e.commit();return false }
                }
            }
        }
        val p=LocalPlaylistMutation(LocalMusicRepository(failing),"deletePlaylist",JSONArray().put("list"),{true},{true})
        val i=intent("deletePlaylist","playlistId" to "list");val ready=p.exchange(prep(i))
        assertEquals("WRITE_OUTCOME_UNKNOWN",runCatching { p.exchange(commit(i,ready)) }.exceptionOrNull()?.message)
        assertTrue(runCatching { p.exchange(commit(i,ready)) }.isFailure)
    }

    @Test fun corruptSiblingOrTargetOrPrebindEpochChangesDoNotAuthorizePartialWrites() {
        val i=intent("deletePlaylist","playlistId" to "list")
        val p=bind("deletePlaylist",listOf("list"));repo.savePlaylist(repo.playlists().single())
        assertTrue(runCatching { p.exchange(prep(i)) }.isFailure)
        for ((key,broken) in listOf("playlists" to "[", "tracks" to "[{}]", "roots" to "[false]")) {
            val original=prefs.getString(key,null)
            prefs.edit().putString(key,broken).commit()
            val q=bind("deletePlaylist",listOf("list"))
            assertTrue(runCatching { q.exchange(prep(i)) }.isFailure)
            assertEquals(broken,prefs.getString(key,null))
            prefs.edit().putString(key,original).commit()
        }
    }
}
