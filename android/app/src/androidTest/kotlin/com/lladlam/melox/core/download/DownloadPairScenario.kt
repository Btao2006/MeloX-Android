package com.lladlam.melox.core.download

import com.lladlam.melox.core.music.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** All paths under a caller-owned empty fixture; never obtain the application store or a resolver. */
internal object DownloadPairScenario {
    fun checkIn(empty: File) {
        require(empty.isDirectory && empty.list()?.isEmpty() == true)
        val files = ProviderDownloadFiles(empty)
        val store = ProviderDownloadTaskStore(empty)
        val track = MusicTrack(MusicResourceId(MusicSource.Local,"row"),"Synthetic",emptyList())
        val task = ProviderDownloadTaskStore.Task(track,AudioQualityTier.Standard,UUID.randomUUID().toString())
        val name = "0".repeat(64) + ".audio"
        val uri = "content://synthetic/item"
        val missing = files.generation()
        check(missing == ProviderDownloadFiles.Generation("[]","[]") && empty.list()?.isEmpty() == true)
        store.save(task)
        files.update(ProviderDownloadFiles.Part.Index) { JSONArray().put(JSONObject().put("source","local").put("id","row")
            .put("fileName",name).put("storageUri",uri).put("futureField","keep")) }
        val before = files.generation()
        check(!store.settleIfReadable(task,name,uri) { false })
        check(before == files.generation() && task.revision == store.load().single().revision)
        val next = before.copy(tasks = "[]")
        check(files.stage(before,null,next))
        check(files.staged(before) == next && files.generation() == before)
        check(!files.stage(before,null,next))
        files.update(ProviderDownloadFiles.Part.Tasks) { it.put("unknown-retry") }
        check(!files.ifCurrent(before) { error("stale operation executed") })
        check(files.staged(before) == null && runCatching { files.staged(files.generation()) }.isFailure)
        check(store.settleIfReadable(task,name,uri) { true })
        check(files.generation().index == before.index && files.rows(ProviderDownloadFiles.Part.Tasks).getString(0) == "unknown-retry")
        store.save(task)
        var unlinks = 0
        check(runCatching { store.removeRecorded(track.id,name,uri,task.revision) { unlinks++; false } }.isFailure)
        val requested = files.rows(ProviderDownloadFiles.Part.Index).getJSONObject(0)
        check(requested.getString(ProviderDownloadTaskStore.DELETE_FIELD) == "requested" && requested.getString("futureField") == "keep")
        check(store.load().single().revision == task.revision)
        check(!store.settleIfReadable(task,name,uri) { true })
        check(runCatching { store.removeRecorded(track.id,name,uri,"stale") { error("stale deletion") } }.isFailure)
        // Simulate a process exit after confirmed unlink but before retry and index cleanup.
        files.update(ProviderDownloadFiles.Part.Index) { it.getJSONObject(0).put(ProviderDownloadTaskStore.DELETE_FIELD,"mediaRemoved"); it }
        store.removeRecorded(track.id,name,uri,task.revision) { error("already-removed file must not be deleted twice") }
        check(unlinks == 1 && files.rows(ProviderDownloadFiles.Part.Index).length() == 0)
        check(store.load().isEmpty() && files.rows(ProviderDownloadFiles.Part.Tasks).getString(0) == "unknown-retry")
    }
}
