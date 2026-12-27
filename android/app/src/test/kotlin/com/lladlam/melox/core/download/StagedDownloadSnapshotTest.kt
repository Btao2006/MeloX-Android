package com.lladlam.melox.core.download

import com.lladlam.melox.core.music.model.SourceId
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class StagedDownloadSnapshotTest {
    private val key = StagedDownloadIdentity.Key(SourceId.parse("plugin:org.example.one")!!,"x",StagedDownloadIdentity.Role.Audio)
    private val name = "1".repeat(64) + ".ogg"
    private val index = """[ {"source":"plugin:org.example.one","id":"x","fileName":"$name","future":{"v":3}} ]"""
    private val task = JSONObject("""{"source":"plugin:org.example.one","id":"x","track":{"source":"plugin:org.example.one","id":"x","title":"T"},"state":"pending","quality":"Standard","revision":"00000000-0000-0000-0000-000000000001"}""")
    @Test fun capturedTaskDoesNotResumeAndCapturedNameDoesNotRetarget() {
        val raw = JSONArray().put(task).toString()
        val obs = requireNotNull(StagedDownloadSnapshot.observe(key,index,raw))
        assertEquals(raw,obs.originalTasks); assertEquals(index,obs.originalIndex)
        assertTrue(obs.unknownTaskOrdinals.isEmpty())
        assertEquals(StagedDownloadIdentity.Finding.RecordedLocalAudio(name), obs.findingWithinCopies)
        val canceled = requireNotNull(StagedDownloadSnapshot.observe(key,index,"[]"))
        assertNotEquals(canceled.taskFingerprint, obs.taskFingerprint); assertEquals(canceled.indexFingerprint, obs.indexFingerprint)
    }
    @Test fun olderReaderCannotDropFutureOrMismatchedRows() {
        val raw = JSONArray().put(task).put(JSONObject(task.toString()).put("state","future")).put("opaque").toString()
        val obs = requireNotNull(StagedDownloadSnapshot.observe(key,index,raw))
        assertEquals(raw,obs.originalTasks); assertEquals(listOf(1,2),obs.unknownTaskOrdinals)
        assertEquals(StagedDownloadIdentity.Finding.Unverified,obs.findingWithinCopies)
    }
    @Test fun aliasedPendingOwnerAndInvalidExportsAreNotCertified() {
        task.put("source","plugin").put("id","org.example.one:x")
        task.getJSONObject("track").put("source","plugin").put("id","org.example.one:x")
        assertEquals(StagedDownloadIdentity.Finding.Ambiguous,StagedDownloadSnapshot.observe(key,index,JSONArray().put(task).toString())?.findingWithinCopies)
        assertNull(StagedDownloadSnapshot.observe(key,index,"not JSON"))
        assertNull(StagedDownloadSnapshot.observe(key,index,JSONArray().apply { repeat(101) { put(task) } }.toString()))
    }
}
